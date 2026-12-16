package com.example.profiles.data.remote

import com.google.gson.JsonElement
import com.google.gson.annotations.SerializedName

/*
 * Network DTOs: exactly the JSON the server sends and receives (see docs/API.md of the backend).
 * Fields the server may leave out are nullable.
 */

data class ErrorDto(val error: String?)

data class RegisterRequest(
    val email: String,
    @SerializedName("display_name") val displayName: String,
    val password: String
)

data class LoginRequest(val email: String, val password: String)

data class UserDto(
    val id: Long,
    val email: String,
    @SerializedName("display_name") val displayName: String,
    @SerializedName("created_at") val createdAt: String?
)

data class AuthResponse(val token: String, val user: UserDto)

data class BackupDto(
    val revision: Int,
    @SerializedName("updated_at") val updatedAt: String?,
    val persons: Int,
    val groups: Int,
    val fields: Int
)

data class MeResponse(val user: UserDto, val backup: BackupDto?)

data class StatusDto(val revision: Int, @SerializedName("updated_at") val updatedAt: String?)

data class GroupDto(
    val id: String? = null,
    val name: String?,
    @SerializedName("is_default") val isDefault: Boolean?
)

data class FieldDto(
    val id: String? = null,
    val name: String?,
    val type: String?,
    @SerializedName("built_in_key") val builtInKey: String?,
    val deletable: Boolean?,
    val position: Int?
)

data class PersonDto(
    val id: String? = null,
    @SerializedName("first_name") val firstName: String?,
    val surname: String?,
    @SerializedName("birth_date") val birthDate: String?,
    @SerializedName("group_id") val groupId: String?,
    val met: String?,
    val subtitle: String?,
    val phone: String?,
    val telegram: String?,
    val instagram: String?,
    @SerializedName("other_media") val otherMedia: String?,
    val photo: String?,
    val values: Map<String, String>?
)

/** "upsert" with the whole record in data, or "delete". */
data class OpDto(val op: String, val kind: String, val id: String, val data: JsonElement? = null)

data class BlockDto(
    val id: String,
    @SerializedName("device_id") val deviceId: String,
    @SerializedName("last_change_at") val lastChangeAt: Long,
    val ops: List<OpDto>
)

data class PushRequest(val blocks: List<BlockDto>)

data class PushResponse(
    val revision: Int,
    @SerializedName("updated_at") val updatedAt: String?,
    val accepted: Int
)

data class PullResponse(
    val revision: Int,
    @SerializedName("updated_at") val updatedAt: String?,
    val changed: Boolean,
    val groups: List<GroupDto>?,
    val fields: List<FieldDto>?,
    val persons: List<PersonDto>?
)

data class MissingPhotosRequest(val hashes: List<String>)
data class MissingPhotosResponse(val missing: List<String>)
