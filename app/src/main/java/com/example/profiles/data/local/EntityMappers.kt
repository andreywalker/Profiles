package com.example.profiles.data.local

import com.example.profiles.domain.FieldDef
import com.example.profiles.domain.FieldType
import com.example.profiles.domain.Group
import com.example.profiles.domain.Person
import com.example.profiles.domain.Reminder
import com.example.profiles.domain.ServerProfile
import java.time.Instant

fun GroupEntity.toDomain() = Group(id, name, isDefault)
fun Group.toEntity() = GroupEntity(id, name, isDefault)

fun FieldDefEntity.toDomain() = FieldDef(
    id = id,
    name = name,
    type = runCatching { FieldType.valueOf(type) }.getOrDefault(FieldType.TEXT),
    builtInKey = builtInKey,
    deletable = deletable,
    position = position
)

fun FieldDef.toEntity() = FieldDefEntity(id, name, type.name, builtInKey, deletable, position)

fun PersonWithValues.toDomain() = Person(
    id = person.id,
    firstName = person.firstName,
    surname = person.surname,
    birthDate = person.birthDate,
    groupId = person.groupId,
    met = person.met,
    subtitle = person.subtitle,
    phone = person.phone,
    telegram = person.telegram,
    instagram = person.instagram,
    otherMedia = person.otherMedia,
    photo = person.photo,
    values = values.associate { it.fieldId to it.value }
)

fun Person.toEntity() = PersonEntity(
    id, firstName.trim(), surname.trim(), birthDate, groupId, met.trim(), subtitle.trim(),
    phone.trim(), telegram.trim(), instagram.trim(), otherMedia.trim(), photo
)

fun Person.valueEntities(): List<FieldValueEntity> =
    values.filterValues { it.isNotBlank() }.map { (fieldId, value) -> FieldValueEntity(id, fieldId, value.trim()) }

fun ReminderEntity.toDomain() = Reminder(personId, birthday, daysBefore, sentAt, title, text)

fun ServerProfileEntity.toDomain() = ServerProfile(
    email = email,
    displayName = displayName,
    memberSince = createdAt?.let { runCatching { Instant.parse(it) }.getOrNull() ?: parseOffset(it) },
    persons = persons,
    groups = groups,
    fields = fields,
    updatedAt = updatedAt?.let { runCatching { Instant.parse(it) }.getOrNull() ?: parseOffset(it) },
    fetchedAt = fetchedAt
)

/** The server sends times like 2026-12-13T10:00:00.123456+00:00. */
fun parseOffset(s: String): Instant? =
    runCatching { java.time.OffsetDateTime.parse(s).toInstant() }.getOrNull()
