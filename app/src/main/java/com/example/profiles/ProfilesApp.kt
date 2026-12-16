package com.example.profiles

import android.app.Application
import android.content.Context
import com.example.profiles.data.AuthRepository
import com.example.profiles.data.PhotoStorage
import com.example.profiles.data.Prefs
import com.example.profiles.data.ProfilesRepository
import com.example.profiles.data.Session
import com.example.profiles.data.SyncRepository
import com.example.profiles.data.accounts.AccountsDb
import com.example.profiles.data.accounts.AccountsRepository
import com.example.profiles.data.local.AppDb
import com.example.profiles.data.remote.RemoteDataSource
import com.example.profiles.domain.DataSet
import com.example.profiles.domain.MergeResult
import com.example.profiles.notifications.BirthdayWorker
import com.example.profiles.notifications.NotificationHelper
import com.example.profiles.sync.SyncManager
import com.example.profiles.sync.SyncWorker
import com.example.profiles.utils.LocaleHelper
import com.example.profiles.utils.Messenger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Everything that belongs to the signed-in guest or account. Replaced as a whole on login/logout. */
class SessionData(
    val session: Session,
    val db: AppDb,
    val repository: ProfilesRepository,
    val scope: CoroutineScope,
    val syncManager: SyncManager?          // null for the guest
) {
    val accountId: Long? get() = (session as? Session.Account)?.accountId
}

/**
 * A merge waiting for the Merge screen: [local] is added into the target data that [loadTarget] returns.
 * [apply] saves the result.
 */
class MergeRequest(
    val local: DataSet,
    val loadTarget: suspend () -> DataSet?,
    val apply: suspend (MergeResult) -> Unit
)

/** Manual dependency container: one instance of each shared object for the whole app. */
class ProfilesApp : Application() {

    lateinit var prefs: Prefs; private set
    lateinit var accounts: AccountsRepository; private set
    lateinit var remote: RemoteDataSource; private set
    lateinit var auth: AuthRepository; private set
    lateinit var photos: PhotoStorage; private set
    val messenger = Messenger()

    /** Work that must finish even if the screen that started it closes (logout, Undo, merge). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _data = MutableStateFlow<SessionData?>(null)
    val data: StateFlow<SessionData?> = _data.asStateFlow()

    @Volatile var pendingMerge: MergeRequest? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        accounts = AccountsRepository(AccountsDb.create(this).accountDao())
        remote = RemoteDataSource { prefs.serverUrl.value }
        auth = AuthRepository(accounts, remote)
        photos = PhotoStorage(this)

        NotificationHelper.createChannels(localizedContext())
        BirthdayWorker.schedule(this)

        // the session survives restarts: reopen whoever was signed in
        val saved = prefs.session
        val stillExists = saved !is Session.Account || accounts.getBlocking(saved.accountId) != null
        _data.value = if (stillExists) saved?.let(::open) else null
    }

    /** The signed-in session. Screens inside the main graph always have one. */
    val current: SessionData get() = _data.value ?: error("No session")

    /** Context in the language chosen in Settings (for notifications). */
    fun localizedContext(): Context = LocaleHelper.wrap(this, prefs.language.value)

    /**
     * Switches to another guest/account (null = nobody, the Welcome screen).
     * The old database is closed a moment later, after the old screens have stopped using it.
     * With [deleteOldGuest] the old guest's data is deleted.
     */
    fun switchTo(session: Session?, deleteOldGuest: Boolean = false) {
        val old = _data.value
        prefs.session = session
        if (session !is Session.Account) SyncWorker.cancel(this)
        _data.value = session?.let(::open)

        old?.let {
            it.scope.cancel()
            appScope.launch {
                delay(1_500)
                it.db.close()
                if (deleteOldGuest && it.session == Session.Guest && _data.value?.session != Session.Guest) {
                    deleteDatabase(Session.Guest.dbName)
                }
            }
        }
        BirthdayWorker.runNow(this)
    }

    private fun open(session: Session): SessionData {
        val db = AppDb.create(this, session.dbName)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        if (session !is Session.Account) {
            return SessionData(session, db, ProfilesRepository(db) { false }, scope, null)
        }

        val id = session.accountId
        // changes are queued for the server only while sync is on
        val syncOn = accounts.observe(id).map { it?.syncEnabled == true }
            .stateIn(scope, SharingStarted.Eagerly, accounts.getBlocking(id)?.syncEnabled == true)
        val repository = ProfilesRepository(db) { syncOn.value }
        val syncRepository = SyncRepository(id, remote, accounts, repository, photos, prefs.deviceId)
        val manager = SyncManager(this, scope, id, accounts, repository, syncRepository, messenger)
        return SessionData(session, db, repository, scope, manager)
    }
}
