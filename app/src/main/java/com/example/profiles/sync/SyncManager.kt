package com.example.profiles.sync

import android.content.Context
import com.example.profiles.R
import com.example.profiles.data.ProfilesRepository
import com.example.profiles.data.SyncRepository
import com.example.profiles.data.accounts.AccountsRepository
import com.example.profiles.data.remote.ApiResult
import com.example.profiles.domain.SyncMode
import com.example.profiles.notifications.NotificationHelper
import com.example.profiles.utils.Messenger
import com.example.profiles.utils.UiMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class SyncAvailability { GUEST, LOCAL_ONLY, ENABLED }

sealed interface SyncError {
    data object ServerDown : SyncError
    data object NeedsSignIn : SyncError
    data class Http(val code: Int, val message: String?) : SyncError
    data class Failure(val message: String?) : SyncError
}

fun ApiResult<*>.toSyncError(): SyncError? = when (this) {
    is ApiResult.Success -> null
    is ApiResult.Unreachable -> SyncError.ServerDown
    is ApiResult.Unauthorized -> SyncError.NeedsSignIn
    is ApiResult.HttpError -> SyncError.Http(code, message)
    is ApiResult.Failure -> SyncError.Failure(error.message)
}

/** What the sync button and the Account screen show. */
data class SyncState(
    val availability: SyncAvailability = SyncAvailability.GUEST,
    val mode: SyncMode = SyncMode.MANUAL,
    val syncing: Boolean = false,
    val pending: Int = 0,
    val serverHasChanges: Boolean = false,
    val error: SyncError? = null,
    val lastSyncAt: Long? = null
)

/**
 * Decides when to sync, for one account.
 *  - Local changes are pushed about 10 s after the last change (both modes).
 *  - Always: server changes are pulled automatically (app open, every 30 s on screen, background job).
 *  - Manual: server changes are only detected (icon + notification); the user pulls with the sync button.
 * Pushing always comes before pulling, so a pull never overwrites unsent changes.
 * Every sync reports its result as a snackbar: user syncs always, automatic ones only news.
 */
@OptIn(FlowPreview::class)
class SyncManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val accountId: Long,
    private val accounts: AccountsRepository,
    private val repo: ProfilesRepository,
    val sync: SyncRepository,
    private val messenger: Messenger
) {
    private val mutex = Mutex()
    private val syncing = MutableStateFlow(false)
    private val error = MutableStateFlow<SyncError?>(null)
    private val serverHasChanges = MutableStateFlow(false)
    private var serverRevision = 0
    private var lastAutoError: SyncError? = null

    /** Who started a sync: the user (always reports the result) or the app (reports only news). */
    private enum class Trigger { USER, AUTO }

    /** What one sync did. */
    private data class Outcome(val error: SyncError? = null, val sent: Int = 0, val received: Boolean = false)

    val state: StateFlow<SyncState> = combine(
        accounts.observe(accountId), repo.observePendingCount(), syncing, error, serverHasChanges
    ) { account, pending, running, err, changes ->
        val enabled = account?.syncEnabled == true
        SyncState(
            availability = if (enabled) SyncAvailability.ENABLED else SyncAvailability.LOCAL_ONLY,
            mode = account?.syncMode ?: SyncMode.MANUAL,
            syncing = running,
            pending = pending,
            serverHasChanges = enabled && changes,
            error = when {
                !enabled -> null
                !account!!.hasServerSession -> SyncError.NeedsSignIn
                else -> err
            },
            lastSyncAt = account?.lastSyncAt
        )
    }.stateIn(scope, SharingStarted.Eagerly, SyncState(availability = SyncAvailability.LOCAL_ONLY))

    init {
        // push ~10 s after the last local change
        scope.launch {
            repo.observePendingCount().debounce(PUSH_DELAY_MS).collect { if (it > 0) run(pull = false, Trigger.AUTO) }
        }
        // keep the background job in line with the settings
        scope.launch {
            accounts.observe(accountId)
                .map { a -> (a?.syncEnabled == true) to (a?.syncMode ?: SyncMode.MANUAL) }
                .distinctUntilChanged()
                .collect { (enabled, mode) -> SyncWorker.schedule(context, enabled, mode) }
        }
    }

    /** Sync button, Pull button. */
    fun requestSync() {
        scope.launch { run(pull = true, Trigger.USER) }
    }

    /** For flows that wait for the result (logout, merge); they show their own messages. */
    suspend fun syncNow(): SyncError? = run(pull = true, trigger = null)

    /** App on screen (on start and every 30 s). */
    fun onForeground() {
        scope.launch {
            val mode = accounts.get(accountId)?.syncMode
            run(pull = mode == SyncMode.ALWAYS.name, Trigger.AUTO)
        }
    }

    /** The background job. false = try again later. */
    suspend fun backgroundRun(lastAttempt: Boolean): Boolean {
        val account = accounts.get(accountId) ?: return true
        if (!account.syncEnabled) return true
        return when (run(pull = account.syncMode == SyncMode.ALWAYS.name, Trigger.AUTO)) {
            null -> {
                if (serverHasChanges.value && serverRevision > account.notifiedRevision) {
                    NotificationHelper.showServerChanges(localized())
                    accounts.edit(accountId) { it.copy(notifiedRevision = serverRevision) }
                }
                true
            }
            SyncError.NeedsSignIn -> true          // nothing to do until the user signs in
            else -> {
                if (lastAttempt && repo.pendingCount() > 0) NotificationHelper.showBackupFailed(localized())
                false
            }
        }
    }

    /** One sync, then its result as a snackbar ([trigger] null = no message). Returns the error, if any. */
    private suspend fun run(pull: Boolean, trigger: Trigger?): SyncError? {
        val outcome = mutex.withLock { runLocked(pull) } ?: return null
        report(outcome, trigger)
        return outcome.error
    }

    /** Initial upload if needed, push, check the server, pull if allowed. null = sync is off. */
    private suspend fun runLocked(pull: Boolean): Outcome? {
        val account = accounts.get(accountId) ?: return null
        if (!account.syncEnabled) return null
        if (account.serverToken == null) return Outcome(error = SyncError.NeedsSignIn)

        syncing.value = true
        try {
            var sent = 0
            if (account.needsInitialUpload) {
                val r = sync.uploadAll()
                r.toSyncError()?.let { return fail(it) }
                sent++
            }

            when (val r = sync.push()) {
                is ApiResult.Success -> sent += r.data
                else -> return fail(r.toSyncError()!!, sent)
            }

            val status = sync.status()
            if (status !is ApiResult.Success) return fail(status.toSyncError()!!, sent)
            serverRevision = status.data

            // a phone that just signed in always gets the server's data, in either mode
            val firstPull = accounts.get(accountId)?.lastRevision == 0
            var received = false
            if (sync.hasForeignChanges(serverRevision) && (pull || firstPull)) {
                when (val r = sync.pull()) {
                    is ApiResult.Success -> received = r.data
                    else -> return fail(r.toSyncError()!!, sent)
                }
            }
            serverHasChanges.value = sync.hasForeignChanges(serverRevision)
            error.value = null
            return Outcome(sent = sent, received = received)
        } finally {
            syncing.value = false
        }
    }

    private fun fail(e: SyncError, sent: Int = 0): Outcome {
        error.value = e
        return Outcome(error = e, sent = sent)
    }

    private fun report(outcome: Outcome, trigger: Trigger?) {
        val message = when (trigger) {
            null -> null
            Trigger.USER -> when {
                outcome.error != null -> errorMessage(outcome.error)
                outcome.received -> UiMessage(R.string.msg_sync_received)
                outcome.sent > 0 -> UiMessage(R.string.msg_sync_sent)
                serverHasChanges.value -> UiMessage(R.string.msg_sync_server_has_changes)
                else -> UiMessage(R.string.msg_sync_up_to_date)
            }
            // automatic: only news, and each error once (not every 30 s)
            Trigger.AUTO -> when {
                outcome.error != null -> errorMessage(outcome.error).takeIf { outcome.error != lastAutoError }
                outcome.received -> UiMessage(R.string.msg_sync_received)
                outcome.sent > 0 -> UiMessage(R.string.msg_sync_sent)
                else -> null
            }.also { lastAutoError = outcome.error }
        }
        message?.let(messenger::show)
    }

    private fun errorMessage(e: SyncError): UiMessage = when (e) {
        SyncError.ServerDown -> UiMessage(R.string.sync_server_down)
        SyncError.NeedsSignIn -> UiMessage(R.string.sync_needs_sign_in)
        is SyncError.Http -> UiMessage(R.string.sync_http_error, listOf(e.code, e.message.orEmpty()))
        is SyncError.Failure -> UiMessage(R.string.sync_failed, listOf(e.message.orEmpty()))
    }

    private fun localized() = (context.applicationContext as com.example.profiles.ProfilesApp).localizedContext()

    private companion object {
        const val PUSH_DELAY_MS = 10_000L
    }
}