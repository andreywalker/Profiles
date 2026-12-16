package com.example.profiles.data.remote

import com.example.profiles.data.local.parseOffset
import com.example.profiles.domain.BuiltIn
import com.example.profiles.domain.ChangeOp
import com.example.profiles.domain.DataSet
import com.example.profiles.domain.FieldDef
import com.example.profiles.domain.FieldType
import com.example.profiles.domain.Group
import com.example.profiles.domain.Person
import com.example.profiles.domain.RecordKind
import com.example.profiles.domain.RemoteData
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.time.LocalDate

val apiGson: Gson = Gson()

fun Group.toDto() = GroupDto(id, name, isDefault)
fun FieldDef.toDto() = FieldDto(id, name, type.name, builtInKey, deletable, position)
fun Person.toDto() = PersonDto(
    id, firstName, surname, birthDate.toString(), groupId, met, subtitle,
    phone, telegram, instagram, otherMedia, photo, values
)

fun GroupDto.toDomain(): Group? {
    val id = id ?: return null
    return Group(id, name.orEmpty(), isDefault == true)
}

fun FieldDto.toDomain(): FieldDef? {
    val id = id ?: return null
    return FieldDef(
        id = id,
        name = name.orEmpty(),
        type = runCatching { FieldType.valueOf(type ?: "TEXT") }.getOrDefault(FieldType.TEXT),
        builtInKey = builtInKey,
        deletable = deletable ?: true,
        position = position ?: 0
    )
}

fun PersonDto.toDomain(): Person? {
    val id = id ?: return null
    val date = birthDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
    return Person(
        id = id,
        firstName = firstName.orEmpty(),
        surname = surname.orEmpty(),
        birthDate = date,
        groupId = groupId ?: BuiltIn.NO_GROUP_ID,
        met = met.orEmpty(),
        subtitle = subtitle.orEmpty(),
        phone = phone.orEmpty(),
        telegram = telegram.orEmpty(),
        instagram = instagram.orEmpty(),
        otherMedia = otherMedia.orEmpty(),
        photo = photo,
        values = values.orEmpty()
    )
}

fun PullResponse.toRemoteData() = RemoteData(
    revision = revision,
    updatedAt = updatedAt?.let(::parseOffset),
    data = DataSet(
        groups = groups.orEmpty().mapNotNull { it.toDomain() },
        fields = fields.orEmpty().mapNotNull { it.toDomain() },
        persons = persons.orEmpty().mapNotNull { it.toDomain() }
    )
)

fun ChangeOp.toDto(): OpDto = when (this) {
    is ChangeOp.UpsertGroup -> OpDto("upsert", RecordKind.GROUP.wire, group.id, apiGson.toJsonTree(group.toDto()))
    is ChangeOp.UpsertField -> OpDto("upsert", RecordKind.FIELD.wire, field.id, apiGson.toJsonTree(field.toDto()))
    is ChangeOp.UpsertPerson -> OpDto("upsert", RecordKind.PERSON.wire, person.id, apiGson.toJsonTree(person.toDto()))
    is ChangeOp.Delete -> OpDto("delete", kind.wire, id)
}

/** Photo hash of a person upsert, to upload the photo before the change. */
fun OpDto.photoHash(): String? =
    if (op == "upsert" && kind == RecordKind.PERSON.wire)
        data?.takeIf { it.isJsonObject }?.asJsonObject?.get("photo")?.takeIf { it.isJsonPrimitive }?.asString
    else null

fun encodeOps(ops: List<OpDto>): String = apiGson.toJson(ops)

fun decodeOps(json: String): List<OpDto> =
    apiGson.fromJson(json, object : TypeToken<List<OpDto>>() {}.type)

/** History snapshots use the same JSON as the server. */
fun Person.toJson(): String = apiGson.toJson(toDto())
fun personFromJson(json: String?): Person? =
    json?.let { runCatching { apiGson.fromJson(it, PersonDto::class.java).toDomain() }.getOrNull() }
