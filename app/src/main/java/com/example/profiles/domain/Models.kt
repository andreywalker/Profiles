package com.example.profiles.domain

import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/*
 * Domain models: what the UI and the app logic work with.
 * Room entities (data/local) and network DTOs (data/remote) are mapped to and from these.
 */

fun newId(): String = UUID.randomUUID().toString()

/** Records every phone creates with the same ids, so they match across phones without mapping. */
object BuiltIn {
    const val NO_GROUP_ID = "00000000-0000-4000-8000-000000000001"
    const val FAVORITE_COLOR_ID = "00000000-0000-4000-8000-000000000002"
    const val WISHLIST_ID = "00000000-0000-4000-8000-000000000003"
    const val FACTS_ID = "00000000-0000-4000-8000-000000000004"

    const val KEY_FAVORITE_COLOR = "favorite_color"
    const val KEY_WISHLIST = "wishlist"
    const val KEY_FACTS = "facts"
}

/** Only TEXT for now; new types (NUMBER, DATE, YES_NO) can be added without changing the tables. */
enum class FieldType { TEXT }

data class Group(val id: String, val name: String, val isDefault: Boolean = false)

data class FieldDef(
    val id: String,
    val name: String,
    val type: FieldType = FieldType.TEXT,
    val builtInKey: String? = null,
    val deletable: Boolean = true,
    val position: Int = 0
)

data class Person(
    val id: String,
    val firstName: String,
    val surname: String,
    val birthDate: LocalDate,
    val groupId: String,
    val met: String = "",
    val subtitle: String = "",
    val phone: String = "",
    val telegram: String = "",
    val instagram: String = "",
    val otherMedia: String = "",
    val photo: String? = null,                 // sha256 of the compressed JPEG
    val values: Map<String, String> = emptyMap() // field id -> value
) {
    val fullName: String get() = listOf(firstName, surname).filter { it.isNotBlank() }.joinToString(" ")
}

/** All user data of one account (or of the guest). */
data class DataSet(
    val groups: List<Group> = emptyList(),
    val fields: List<FieldDef> = emptyList(),
    val persons: List<Person> = emptyList()
) {
    /** Nothing the user made: no people, only the built-in group and fields. */
    fun isEffectivelyEmpty(): Boolean =
        persons.isEmpty() && groups.all { it.isDefault } && fields.all { it.builtInKey != null }
}

enum class RecordKind(val wire: String) {
    GROUP("group"), FIELD("field"), PERSON("person");

    companion object {
        fun fromWire(s: String): RecordKind? = entries.find { it.wire == s }
    }
}

/** One change of one record. A user action produces a list of these (a "block"). */
sealed interface ChangeOp {
    data class UpsertGroup(val group: Group) : ChangeOp
    data class UpsertField(val field: FieldDef) : ChangeOp
    data class UpsertPerson(val person: Person) : ChangeOp
    data class Delete(val kind: RecordKind, val id: String) : ChangeOp
}

fun DataSet.allUpserts(): List<ChangeOp> =
    groups.map { ChangeOp.UpsertGroup(it) } +
        fields.map { ChangeOp.UpsertField(it) } +
        persons.map { ChangeOp.UpsertPerson(it) }

enum class HistoryType { CREATED, UPDATED, DELETED, SYNCED }

data class HistoryEntry(
    val id: Long,
    val personId: String?,
    val personName: String,
    val type: HistoryType,
    val timestamp: Long,
    val before: Person?,
    val after: Person?,
    val revertedAt: Long?
)

data class Reminder(
    val personId: String,
    val birthday: LocalDate,
    val daysBefore: Int,
    val sentAt: Long,
    val title: String,
    val text: String
)

enum class SyncMode { MANUAL, ALWAYS }

/** An account registered on this phone. */
data class Account(
    val id: Long,
    val email: String,
    val displayName: String,
    val createdAt: Long,
    val hasServerSession: Boolean,
    val syncEnabled: Boolean,
    val syncMode: SyncMode,
    val lastRevision: Int,
    val lastSyncAt: Long?
)

/** The user's info as the server returned it last time (cached in Room). */
data class ServerProfile(
    val email: String,
    val displayName: String,
    val memberSince: Instant?,
    val persons: Int,
    val groups: Int,
    val fields: Int,
    val updatedAt: Instant?,
    val fetchedAt: Long
)

data class RemoteData(val revision: Int, val updatedAt: Instant?, val data: DataSet)
