package com.example.profiles.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.profiles.MergeRequest
import com.example.profiles.ProfilesApp
import com.example.profiles.R
import com.example.profiles.data.AuthError
import com.example.profiles.data.AuthOutcome
import com.example.profiles.data.Session
import com.example.profiles.data.remote.ApiResult
import com.example.profiles.domain.Account
import com.example.profiles.domain.ServerProfile
import com.example.profiles.domain.SyncMode
import com.example.profiles.sync.SyncState
import com.example.profiles.utils.UiMessage
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AccountDialog {
    LOGOUT_GUEST, LOGOUT_LOCAL, LOGOUT_SYNCED, LOGOUT_UNSYNCED, LOGOUT_CONFIRM_UNSAVED,
    PASSWORD_ENABLE, PASSWORD_RECONNECT, DISABLE_SYNC
}

/** Things this screen controls itself. */
data class AccountLocalState(
    val serverReachable: Boolean? = null,
    val checkedAt: Long? = null,
    val refreshing: Boolean = false,
    val working: Boolean = false,
    val dialog: AccountDialog? = null,
    val passwordError: AuthError? = null
)

data class AccountUiState(
    val isGuest: Boolean,
    val account: Account? = null,
    val profile: ServerProfile? = null,
    val sync: SyncState = SyncState(),
    val local: AccountLocalState = AccountLocalState()
)

/**
 * Profile screen: the user's info from the server (cached in Room, refreshed on every visit),
 * server availability, backup settings and logout.
 */
class AccountViewModel(private val app: ProfilesApp) : ViewModel() {

    private val session = app.current
    private val accountId = session.accountId
    private val repo = session.repository
    private val manager = session.syncManager
    private val local = MutableStateFlow(AccountLocalState())

    private val _openMerge = Channel<Unit>(Channel.BUFFERED)
    val openMerge = _openMerge.receiveAsFlow()

    val state: StateFlow<AccountUiState> = combine(
        accountId?.let { app.accounts.observe(it) } ?: flowOf(null),
        if (accountId != null) repo.observeServerProfile() else flowOf(null),
        manager?.state ?: flowOf(SyncState()),
        local
    ) { account, profile, sync, l ->
        AccountUiState(accountId == null, account, profile, sync, l)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountUiState(isGuest = accountId == null))

    init {
        refresh()
    }

    /** Server availability + fresh profile from the server; the cached one is shown meanwhile. */
    fun refresh() {
        val id = accountId ?: return
        val sync = manager?.sync ?: return
        local.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            val reachable = sync.health()
            local.update { it.copy(serverReachable = reachable, checkedAt = System.currentTimeMillis()) }
            val account = app.accounts.get(id)
            if (reachable && account?.serverToken != null) {
                sync.refreshProfile()
                manager?.onForeground()
            }
            local.update { it.copy(refreshing = false) }
        }
    }

    // ---- backup on/off ----

    fun setSyncEnabled(on: Boolean) {
        val account = state.value.account ?: return
        when {
            !on -> local.update { it.copy(dialog = AccountDialog.DISABLE_SYNC) }
            !account.hasServerSession -> local.update { it.copy(dialog = AccountDialog.PASSWORD_ENABLE, passwordError = null) }
            else -> startEnableSync()
        }
    }

    fun confirmDisableSync() {
        val id = accountId ?: return
        closeDialog()
        viewModelScope.launch {
            app.accounts.edit(id) { it.copy(syncEnabled = false, needsInitialUpload = false) }
            repo.clearPending()
        }
    }

    fun reconnect() = local.update { it.copy(dialog = AccountDialog.PASSWORD_RECONNECT, passwordError = null) }

    fun submitPassword(password: String) {
        val id = accountId ?: return
        val enabling = local.value.dialog == AccountDialog.PASSWORD_ENABLE
        local.update { it.copy(working = true, passwordError = null) }
        viewModelScope.launch {
            when (val r = app.auth.connect(id, password)) {
                is AuthOutcome.Failed -> local.update { it.copy(working = false, passwordError = r.error) }
                is AuthOutcome.Ok -> {
                    local.update { it.copy(working = false, dialog = null) }
                    if (enabling) startEnableSync() else manager?.requestSync()
                    refresh()
                }
            }
        }
    }

    /**
     * Turning backup on: an empty server gets everything; an empty phone gets the server's data;
     * when both have data, the Merge screen lets the user decide what matches what.
     */
    private fun startEnableSync() {
        val id = accountId ?: return
        val sync = manager?.sync ?: return
        local.update { it.copy(working = true) }
        viewModelScope.launch {
            val status = sync.status()
            local.update { it.copy(working = false) }
            if (status !is ApiResult.Success) {
                app.messenger.show(UiMessage(R.string.msg_server_unreachable))
                return@launch
            }
            val localData = repo.readAll()
            when {
                status.data == 0 -> {
                    app.accounts.edit(id) { it.copy(syncEnabled = true, needsInitialUpload = true, lastRevision = 0) }
                    manager?.requestSync()
                }
                localData.isEffectivelyEmpty() -> {
                    app.accounts.edit(id) { it.copy(syncEnabled = true, needsInitialUpload = false, lastRevision = 0) }
                    manager?.requestSync()
                }
                else -> {
                    var revision = 0
                    app.pendingMerge = MergeRequest(
                        local = localData,
                        loadTarget = {
                            (sync.fetchRemote() as? ApiResult.Success)?.data?.let { revision = it.revision; it.data }
                        },
                        apply = { result ->
                            repo.replaceAll(result.data, historyEntry = false)
                            repo.clearPending()
                            app.accounts.edit(id) {
                                it.copy(syncEnabled = true, needsInitialUpload = false, lastRevision = revision)
                            }
                            repo.recordForced(result.ops)
                            manager?.requestSync()
                        }
                    )
                    _openMerge.send(Unit)
                }
            }
        }
    }

    fun setMode(mode: SyncMode) {
        val id = accountId ?: return
        viewModelScope.launch { app.accounts.edit(id) { it.copy(syncMode = mode.name) } }
    }

    fun syncNow() { manager?.requestSync() }

    // ---- logout ----

    fun logout() {
        val account = state.value.account
        val dialog = when {
            account == null -> AccountDialog.LOGOUT_GUEST
            !account.syncEnabled -> AccountDialog.LOGOUT_LOCAL
            state.value.sync.pending > 0 -> AccountDialog.LOGOUT_UNSYNCED
            else -> AccountDialog.LOGOUT_SYNCED
        }
        local.update { it.copy(dialog = dialog) }
    }

    fun confirmLogout() = doLogout()

    /** "Not backed up" → Sync: log out only if everything got through. */
    fun logoutAfterSync() {
        local.update { it.copy(working = true) }
        viewModelScope.launch {
            manager?.syncNow()
            if (repo.pendingCount() == 0) {
                doLogout()
            } else {
                local.update { it.copy(working = false, dialog = null) }
                app.messenger.show(UiMessage(R.string.msg_logout_sync_failed))
            }
        }
    }

    fun logoutWithoutSync() = local.update { it.copy(dialog = AccountDialog.LOGOUT_CONFIRM_UNSAVED) }

    private fun doLogout() {
        val id = accountId
        app.switchTo(null, deleteOldGuest = session.session == Session.Guest)
        if (id != null) app.appScope.launch { app.auth.logOutFromServer(id) }
    }

    fun closeDialog() = local.update { it.copy(dialog = null, working = false, passwordError = null) }

    companion object {
        val Factory = viewModelFactory { initializer { AccountViewModel(this[APPLICATION_KEY] as ProfilesApp) } }
    }
}
