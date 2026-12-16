package com.example.profiles.data.accounts

import com.example.profiles.domain.Account
import com.example.profiles.domain.SyncMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class AccountsRepository(private val dao: AccountDao) {

    private val lock = Mutex()

    fun observe(id: Long): Flow<Account?> = dao.observe(id).map { it?.toDomain() }
    suspend fun get(id: Long): AccountEntity? = dao.get(id)
    fun getBlocking(id: Long): AccountEntity? = dao.getBlocking(id)
    suspend fun byEmail(email: String): AccountEntity? = dao.byEmail(email.trim().lowercase())
    suspend fun insert(account: AccountEntity): Long = dao.insert(account)

    /** Read-modify-write of one account, never interleaved with another edit. */
    suspend fun edit(id: Long, change: (AccountEntity) -> AccountEntity) {
        lock.withLock { dao.get(id)?.let { dao.update(change(it)) } }
    }
}

fun AccountEntity.toDomain() = Account(
    id = id,
    email = email,
    displayName = displayName,
    createdAt = createdAt,
    hasServerSession = serverToken != null,
    syncEnabled = syncEnabled,
    syncMode = runCatching { SyncMode.valueOf(syncMode) }.getOrDefault(SyncMode.MANUAL),
    lastRevision = lastRevision,
    lastSyncAt = lastSyncAt
)
