package com.example.profiles.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfilesDao {

    // groups: "No group" last
    @Query("SELECT * FROM person_groups ORDER BY isDefault, name COLLATE NOCASE")
    fun observeGroups(): Flow<List<GroupEntity>>

    @Query("SELECT * FROM person_groups")
    suspend fun getGroups(): List<GroupEntity>

    @Query("SELECT * FROM person_groups WHERE id = :id")
    suspend fun getGroup(id: String): GroupEntity?

    @Upsert suspend fun upsertGroup(group: GroupEntity)
    @Upsert suspend fun upsertGroups(groups: List<GroupEntity>)

    @Query("DELETE FROM person_groups WHERE id = :id AND isDefault = 0")
    suspend fun deleteGroup(id: String)

    @Query("SELECT id FROM persons WHERE groupId = :groupId")
    suspend fun memberIds(groupId: String): List<String>

    @Query("UPDATE persons SET groupId = :to WHERE groupId = :from")
    suspend fun moveMembers(from: String, to: String)

    @Query("UPDATE persons SET groupId = :to WHERE id IN (:ids)")
    suspend fun moveToGroup(ids: List<String>, to: String)

    // field definitions: Facts (not deletable) last
    @Query("SELECT * FROM field_defs ORDER BY deletable DESC, position")
    fun observeFields(): Flow<List<FieldDefEntity>>

    @Query("SELECT * FROM field_defs ORDER BY deletable DESC, position")
    suspend fun getFields(): List<FieldDefEntity>

    @Query("SELECT * FROM field_defs WHERE id = :id")
    suspend fun getField(id: String): FieldDefEntity?

    @Query("SELECT COALESCE(MAX(position), -1) FROM field_defs")
    suspend fun maxFieldPosition(): Int

    @Upsert suspend fun upsertField(field: FieldDefEntity)
    @Upsert suspend fun upsertFields(fields: List<FieldDefEntity>)

    @Query("DELETE FROM field_defs WHERE id = :id AND deletable = 1")
    suspend fun deleteField(id: String)

    @Query("SELECT * FROM field_values WHERE fieldId = :fieldId")
    suspend fun valuesOfField(fieldId: String): List<FieldValueEntity>

    // persons
    @Transaction
    @Query("SELECT * FROM persons ORDER BY firstName COLLATE NOCASE, surname COLLATE NOCASE")
    fun observePeople(): Flow<List<PersonWithValues>>

    @Transaction
    @Query("SELECT * FROM persons ORDER BY firstName COLLATE NOCASE, surname COLLATE NOCASE")
    suspend fun getPeople(): List<PersonWithValues>

    @Transaction
    @Query("SELECT * FROM persons WHERE id = :id")
    fun observePerson(id: String): Flow<PersonWithValues?>

    @Transaction
    @Query("SELECT * FROM persons WHERE id = :id")
    suspend fun getPerson(id: String): PersonWithValues?

    @Transaction
    @Query("SELECT * FROM persons WHERE id IN (:ids)")
    suspend fun getPeopleByIds(ids: List<String>): List<PersonWithValues>

    @Upsert suspend fun upsertPerson(person: PersonEntity)
    @Upsert suspend fun upsertPersons(persons: List<PersonEntity>)

    @Query("DELETE FROM persons WHERE id = :id")
    suspend fun deletePerson(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertValues(values: List<FieldValueEntity>)

    @Query("DELETE FROM field_values WHERE personId = :personId")
    suspend fun deleteValuesOf(personId: String)

    @Query("SELECT DISTINCT photo FROM persons WHERE photo IS NOT NULL")
    suspend fun photos(): List<String>

    // replacing everything (pull from the server, merge)
    @Query("DELETE FROM field_values") suspend fun clearValues()
    @Query("DELETE FROM persons") suspend fun clearPersons()
    @Query("DELETE FROM field_defs") suspend fun clearFields()
    @Query("DELETE FROM person_groups") suspend fun clearGroups()
}

@Dao
interface HistoryDao {
    @Insert suspend fun insert(entry: HistoryEntity): Long

    @Query("SELECT * FROM history WHERE timestamp >= :since ORDER BY timestamp DESC, id DESC")
    fun observe(since: Long): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history WHERE id = :id")
    suspend fun get(id: Long): HistoryEntity?

    @Query("UPDATE history SET revertedAt = :time WHERE id = :id")
    suspend fun markReverted(id: Long, time: Long)

    @Query("SELECT * FROM history WHERE personId = :personId AND type = 'DELETED' AND revertedAt IS NULL ORDER BY id DESC LIMIT 1")
    suspend fun lastDeletion(personId: String): HistoryEntity?

    @Query("DELETE FROM history WHERE timestamp < :before")
    suspend fun purge(before: Long)
}

@Dao
interface ReminderDao {
    /** -1 when this reminder was already sent. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(reminder: ReminderEntity): Long

    @Query("SELECT * FROM reminders ORDER BY sentAt DESC")
    fun observeAll(): Flow<List<ReminderEntity>>
}

@Dao
interface SyncDao {
    @Insert suspend fun insertPending(change: PendingChangeEntity)

    @Query("SELECT * FROM pending_changes ORDER BY createdAt")
    suspend fun getPending(): List<PendingChangeEntity>

    @Query("SELECT COUNT(*) FROM pending_changes")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM pending_changes")
    suspend fun pendingCount(): Int

    @Query("DELETE FROM pending_changes WHERE id IN (:ids)")
    suspend fun deletePending(ids: List<String>)

    @Query("DELETE FROM pending_changes")
    suspend fun clearPending()

    @Upsert suspend fun saveProfile(profile: ServerProfileEntity)

    @Query("SELECT * FROM server_profile WHERE id = 0")
    fun observeProfile(): Flow<ServerProfileEntity?>
}
