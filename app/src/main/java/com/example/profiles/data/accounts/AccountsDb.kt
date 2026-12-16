package com.example.profiles.data.accounts

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Accounts created or signed in on this phone. The sync settings live here,
 * so they are per phone (another phone with the same account has its own).
 */
@Entity(tableName = "accounts", indices = [Index(value = ["email"], unique = true)])
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val email: String,
    val displayName: String,
    val passwordHash: String,           // PBKDF2, lets the user sign in offline
    val createdAt: Long,
    val serverToken: String? = null,    // null: not signed in to the server (local only, logged out, or expired)
    val syncEnabled: Boolean = false,
    val syncMode: String = "MANUAL",
    val lastRevision: Int = 0,          // server revision the local data matches
    val needsInitialUpload: Boolean = false,
    val notifiedRevision: Int = 0,      // last revision a "server has changes" notification was shown for
    val lastSyncAt: Long? = null
)

@Dao
interface AccountDao {
    @Insert suspend fun insert(account: AccountEntity): Long
    @Update suspend fun update(account: AccountEntity)

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun get(id: Long): AccountEntity?

    @Query("SELECT * FROM accounts WHERE id = :id")
    fun getBlocking(id: Long): AccountEntity?

    @Query("SELECT * FROM accounts WHERE email = :email")
    suspend fun byEmail(email: String): AccountEntity?

    @Query("SELECT * FROM accounts WHERE id = :id")
    fun observe(id: Long): Flow<AccountEntity?>
}

@Database(entities = [AccountEntity::class], version = 1, exportSchema = true)
abstract class AccountsDb : RoomDatabase() {
    abstract fun accountDao(): AccountDao

    companion object {
        fun create(context: Context): AccountsDb =
            Room.databaseBuilder(context.applicationContext, AccountsDb::class.java, "accounts.db")
                .allowMainThreadQueries()   // only for the one tiny read when a session opens
                .build()
    }
}
