package com.example.profiles.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import java.time.LocalDate

@Entity(tableName = "person_groups")
data class GroupEntity(
    @PrimaryKey val id: String,
    val name: String,
    val isDefault: Boolean
)

@Entity(tableName = "field_defs")
data class FieldDefEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String,
    val builtInKey: String?,
    val deletable: Boolean,
    val position: Int
)

/** Group -> persons: one-to-many. Deleting a group first moves its people to "No group". */
@Entity(
    tableName = "persons",
    foreignKeys = [ForeignKey(entity = GroupEntity::class, parentColumns = ["id"], childColumns = ["groupId"])],
    indices = [Index("groupId")]
)
data class PersonEntity(
    @PrimaryKey val id: String,
    val firstName: String,
    val surname: String,
    val birthDate: LocalDate,
    val groupId: String,
    val met: String,
    val subtitle: String,
    val phone: String,
    val telegram: String,
    val instagram: String,
    val otherMedia: String,
    val photo: String?
)

@Entity(
    tableName = "field_values",
    primaryKeys = ["personId", "fieldId"],
    foreignKeys = [
        ForeignKey(PersonEntity::class, ["id"], ["personId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(FieldDefEntity::class, ["id"], ["fieldId"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index("fieldId")]
)
data class FieldValueEntity(
    val personId: String,
    val fieldId: String,
    val value: String
)

data class PersonWithValues(
    @Embedded val person: PersonEntity,
    @Relation(parentColumn = "id", entityColumn = "personId")
    val values: List<FieldValueEntity>
)

@Entity(tableName = "history", indices = [Index("timestamp")])
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val personId: String?,
    val personName: String,
    val type: String,
    val timestamp: Long,
    val before: String?,
    val after: String?,
    val revertedAt: Long? = null
)

@Entity(tableName = "reminders", primaryKeys = ["personId", "birthday", "daysBefore"])
data class ReminderEntity(
    val personId: String,
    val birthday: LocalDate,
    val daysBefore: Int,
    val sentAt: Long,
    val title: String,
    val text: String
)

@Entity(tableName = "pending_changes")
data class PendingChangeEntity(
    @PrimaryKey val id: String,
    val createdAt: Long,
    val ops: String
)

@Entity(tableName = "server_profile")
data class ServerProfileEntity(
    @PrimaryKey val id: Int = 0,
    val email: String,
    val displayName: String,
    val createdAt: String?,
    val persons: Int,
    val groups: Int,
    val fields: Int,
    val updatedAt: String?,
    val fetchedAt: Long
)
