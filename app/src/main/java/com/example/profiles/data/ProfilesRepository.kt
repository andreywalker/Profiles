package com.example.profiles.data

import androidx.room.withTransaction
import com.example.profiles.data.local.AppDb
import com.example.profiles.data.local.FieldValueEntity
import com.example.profiles.data.local.HistoryEntity
import com.example.profiles.data.local.PendingChangeEntity
import com.example.profiles.data.local.ReminderEntity
import com.example.profiles.data.local.ServerProfileEntity
import com.example.profiles.data.local.toDomain
import com.example.profiles.data.local.toEntity
import com.example.profiles.data.local.valueEntities
import com.example.profiles.data.remote.OpDto
import com.example.profiles.data.remote.decodeOps
import com.example.profiles.data.remote.encodeOps
import com.example.profiles.data.remote.personFromJson
import com.example.profiles.data.remote.toDto
import com.example.profiles.data.remote.toJson
import com.example.profiles.domain.BuiltIn
import com.example.profiles.domain.ChangeOp
import com.example.profiles.domain.DataSet
import com.example.profiles.domain.FieldDef
import com.example.profiles.domain.FieldType
import com.example.profiles.domain.Group
import com.example.profiles.domain.HistoryEntry
import com.example.profiles.domain.HistoryType
import com.example.profiles.domain.Person
import com.example.profiles.domain.RecordKind
import com.example.profiles.domain.Reminder
import com.example.profiles.domain.ServerProfile
import com.example.profiles.domain.newId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

data class DeletedGroup(val group: Group, val memberIds: List<String>)
data class DeletedField(val field: FieldDef, val values: List<FieldValueEntity>)
data class PendingChange(val id: String, val createdAt: Long, val ops: List<OpDto>)

/**
 * All local data of one session (guest or account). The single place that writes to the database.
 *
 * When sync is on, every user action also saves its changes as one pending block in the same
 * transaction, so a change is never saved without being queued for the server (or the reverse).
 */
class ProfilesRepository(
    private val db: AppDb,
    private val recordChanges: () -> Boolean
) {
    private val dao = db.profilesDao()
    private val historyDao = db.historyDao()
    private val reminderDao = db.reminderDao()
    private val syncDao = db.syncDao()

    // ---- reading ----

    fun observeGroups(): Flow<List<Group>> = dao.observeGroups().map { list -> list.map { it.toDomain() } }
    fun observeFields(): Flow<List<FieldDef>> = dao.observeFields().map { list -> list.map { it.toDomain() } }
    fun observePeople(): Flow<List<Person>> = dao.observePeople().map { list -> list.map { it.toDomain() } }
    fun observePerson(id: String): Flow<Person?> = dao.observePerson(id).map { it?.toDomain() }

    suspend fun getPerson(id: String): Person? = dao.getPerson(id)?.toDomain()
    suspend fun getPeople(): List<Person> = dao.getPeople().map { it.toDomain() }
    suspend fun getFields(): List<FieldDef> = dao.getFields().map { it.toDomain() }
    suspend fun getGroups(): List<Group> = dao.getGroups().map { it.toDomain() }

    suspend fun readAll(): DataSet = db.withTransaction {
        DataSet(getGroups(), getFields(), getPeople())
    }

    // ---- people ----

    suspend fun savePerson(person: Person) = db.withTransaction {
        val before = getPerson(person.id)
        writePerson(person)
        addHistory(if (before == null) HistoryType.CREATED else HistoryType.UPDATED, person.fullName, person.id, before, person)
        record(listOf(ChangeOp.UpsertPerson(getPerson(person.id)!!)))
    }

    /** Returns the deleted person, for Undo. */
    suspend fun deletePerson(id: String): Person? = db.withTransaction {
        val before = getPerson(id) ?: return@withTransaction null
        dao.deletePerson(id)
        addHistory(HistoryType.DELETED, before.fullName, id, before, null)
        record(listOf(ChangeOp.Delete(RecordKind.PERSON, id)))
        before
    }

    /** Undo of a deletion: the person comes back and the deletion is marked as reverted in History. */
    suspend fun restorePerson(person: Person) = db.withTransaction {
        writePerson(sanitize(person))
        historyDao.lastDeletion(person.id)?.let { historyDao.markReverted(it.id, System.currentTimeMillis()) }
        record(listOf(ChangeOp.UpsertPerson(getPerson(person.id)!!)))
    }

    private suspend fun writePerson(person: Person) {
        dao.upsertPerson(person.toEntity())
        dao.deleteValuesOf(person.id)
        dao.insertValues(person.valueEntities())
    }

    /** Group and fields that no longer exist are dropped (used when restoring an old snapshot). */
    private suspend fun sanitize(person: Person): Person {
        val groupId = if (dao.getGroup(person.groupId) != null) person.groupId else BuiltIn.NO_GROUP_ID
        val fieldIds = dao.getFields().map { it.id }.toSet()
        return person.copy(groupId = groupId, values = person.values.filterKeys { it in fieldIds })
    }

    // ---- groups ----

    suspend fun addGroup(name: String): Group = db.withTransaction {
        val group = Group(newId(), name.trim())
        dao.upsertGroup(group.toEntity())
        record(listOf(ChangeOp.UpsertGroup(group)))
        group
    }

    suspend fun renameGroup(group: Group, name: String) = db.withTransaction {
        val renamed = group.copy(name = name.trim())
        dao.upsertGroup(renamed.toEntity())
        record(listOf(ChangeOp.UpsertGroup(renamed)))
    }

    /** People of the group move to "No group". Returns what Undo needs. */
    suspend fun deleteGroup(group: Group): DeletedGroup? = db.withTransaction {
        if (group.isDefault) return@withTransaction null
        val members = dao.memberIds(group.id)
        dao.moveMembers(group.id, BuiltIn.NO_GROUP_ID)
        dao.deleteGroup(group.id)
        record(listOf(ChangeOp.Delete(RecordKind.GROUP, group.id)) + upsertsOf(members))
        DeletedGroup(group, members)
    }

    suspend fun restoreGroup(deleted: DeletedGroup) = db.withTransaction {
        dao.upsertGroup(deleted.group.toEntity())
        val stillThere = dao.getPeopleByIds(deleted.memberIds)
            .filter { it.person.groupId == BuiltIn.NO_GROUP_ID }
            .map { it.person.id }
        dao.moveToGroup(stillThere, deleted.group.id)
        record(listOf(ChangeOp.UpsertGroup(deleted.group)) + upsertsOf(stillThere))
    }

    // ---- custom fields ----
    suspend fun addField(name: String, type: FieldType): FieldDef = db.withTransaction {
        val field = FieldDef(newId(), name.trim(), type, position = dao.maxFieldPosition() + 1)
        dao.upsertField(field.toEntity())
        record(listOf(ChangeOp.UpsertField(field)))
        field
    }

    suspend fun renameField(field: FieldDef, name: String) = db.withTransaction {
        val renamed = field.copy(name = name.trim(), builtInKey = null)   // a renamed built-in shows its new name
        dao.upsertField(renamed.toEntity())
        record(listOf(ChangeOp.UpsertField(renamed)))
    }

    /** Facts can't be deleted. Values of the field are deleted with it (cascade). */
    suspend fun deleteField(field: FieldDef): DeletedField? = db.withTransaction {
        if (!field.deletable) return@withTransaction null
        val values = dao.valuesOfField(field.id)
        dao.deleteField(field.id)
        record(listOf(ChangeOp.Delete(RecordKind.FIELD, field.id)) + upsertsOf(values.map { it.personId }))
        DeletedField(field, values)
    }

    suspend fun restoreField(deleted: DeletedField) = db.withTransaction {
        dao.upsertField(deleted.field.toEntity())
        val existing = dao.getPeopleByIds(deleted.values.map { it.personId }).map { it.person.id }.toSet()
        dao.insertValues(deleted.values.filter { it.personId in existing })
        record(listOf(ChangeOp.UpsertField(deleted.field)) + upsertsOf(existing.toList()))
    }

    private suspend fun upsertsOf(personIds: List<String>): List<ChangeOp> =
        if (personIds.isEmpty()) emptyList()
        else dao.getPeopleByIds(personIds).map { ChangeOp.UpsertPerson(it.toDomain()) }

    // ---- history ----

    fun observeHistory(since: Long): Flow<List<HistoryEntry>> =
        historyDao.observe(since).map { list ->
            list.map {
                HistoryEntry(
                    id = it.id,
                    personId = it.personId,
                    personName = it.personName,
                    type = HistoryType.valueOf(it.type),
                    timestamp = it.timestamp,
                    before = personFromJson(it.before),
                    after = personFromJson(it.after),
                    revertedAt = it.revertedAt
                )
            }
        }

    suspend fun purgeHistory(before: Long) = historyDao.purge(before)

    /** Undoes one history entry: a creation is deleted, an edit or a deletion is restored. */
    suspend fun revert(entryId: Long): Boolean = db.withTransaction {
        val entry = historyDao.get(entryId) ?: return@withTransaction false
        if (entry.revertedAt != null || entry.personId == null) return@withTransaction false
        val before = personFromJson(entry.before)
        when (HistoryType.valueOf(entry.type)) {
            HistoryType.CREATED -> {
                dao.deletePerson(entry.personId)
                record(listOf(ChangeOp.Delete(RecordKind.PERSON, entry.personId)))
            }
            HistoryType.UPDATED, HistoryType.DELETED -> {
                val person = sanitize(before ?: return@withTransaction false)
                writePerson(person)
                record(listOf(ChangeOp.UpsertPerson(getPerson(person.id)!!)))
            }
            HistoryType.SYNCED -> return@withTransaction false
        }
        historyDao.markReverted(entryId, System.currentTimeMillis())
        true
    }

    private suspend fun addHistory(type: HistoryType, name: String, personId: String?, before: Person?, after: Person?) {
        historyDao.insert(
            HistoryEntity(
                personId = personId,
                personName = name,
                type = type.name,
                timestamp = System.currentTimeMillis(),
                before = before?.toJson(),
                after = after?.toJson()
            )
        )
    }

    // ---- reminders ----

    fun observeReminders(): Flow<List<Reminder>> = reminderDao.observeAll().map { list -> list.map { it.toDomain() } }

    /** false when this reminder was already sent. */
    suspend fun logReminder(personId: String, birthday: LocalDate, daysBefore: Int, title: String, text: String): Boolean =
        reminderDao.insert(
            ReminderEntity(personId, birthday, daysBefore, System.currentTimeMillis(), title, text)
        ) != -1L

    // ---- sync ----

    private suspend fun record(ops: List<ChangeOp>, force: Boolean = false) {
        if (ops.isEmpty() || !(force || recordChanges())) return
        syncDao.insertPending(PendingChangeEntity(newId(), System.currentTimeMillis(), encodeOps(ops.map { it.toDto() })))
    }

    suspend fun recordForced(ops: List<ChangeOp>) = record(ops, force = true)

    /** Saves a merge result; its changes are queued for the server if sync is on. */
    suspend fun applyMerge(data: DataSet, ops: List<ChangeOp>) = db.withTransaction {
        replaceAll(data, historyEntry = false)
        record(ops)
    }

    fun observePendingCount(): Flow<Int> = syncDao.observePendingCount()
    suspend fun pendingCount(): Int = syncDao.pendingCount()
    suspend fun getPending(): List<PendingChange> =
        syncDao.getPending().map { PendingChange(it.id, it.createdAt, decodeOps(it.ops)) }
    suspend fun deletePending(ids: List<String>) = syncDao.deletePending(ids)
    suspend fun clearPending() = syncDao.clearPending()

    /**
     * Replaces all data, e.g. with the server's copy. With [onlyIfNothingPending] nothing is replaced
     * when the user changed something meanwhile (returns false); the next sync sends it first.
     */
    suspend fun replaceAll(data: DataSet, historyEntry: Boolean, onlyIfNothingPending: Boolean = false): Boolean =
        db.withTransaction {
            if (onlyIfNothingPending && syncDao.pendingCount() > 0) return@withTransaction false
            val groups = data.groups.toMutableList()
            if (groups.none { it.isDefault }) groups += Group(BuiltIn.NO_GROUP_ID, "No group", true)
            val defaultId = groups.first { it.isDefault }.id
            val groupIds = groups.map { it.id }.toSet()
            val fieldIds = data.fields.map { it.id }.toSet()

            dao.clearValues(); dao.clearPersons(); dao.clearFields(); dao.clearGroups()
            dao.upsertGroups(groups.map { it.toEntity() })
            dao.upsertFields(data.fields.map { it.toEntity() })
            data.persons.forEach { p ->
                writePerson(
                    p.copy(
                        groupId = if (p.groupId in groupIds) p.groupId else defaultId,
                        values = p.values.filterKeys { it in fieldIds }
                    )
                )
            }
            if (historyEntry) addHistory(HistoryType.SYNCED, "", null, null, null)
            true
        }

    suspend fun photos(): List<String> = dao.photos()

    // ---- cached server profile ----

    fun observeServerProfile(): Flow<ServerProfile?> = syncDao.observeProfile().map { it?.toDomain() }
    suspend fun saveServerProfile(profile: ServerProfileEntity) = syncDao.saveProfile(profile)
}
