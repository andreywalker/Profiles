package com.example.profiles.data

import com.example.profiles.data.accounts.AccountsRepository
import com.example.profiles.data.local.ServerProfileEntity
import com.example.profiles.data.local.parseOffset
import com.example.profiles.data.remote.ApiResult
import com.example.profiles.data.remote.BlockDto
import com.example.profiles.data.remote.MissingPhotosRequest
import com.example.profiles.data.remote.ProfilesApi
import com.example.profiles.data.remote.PushRequest
import com.example.profiles.data.remote.RemoteDataSource
import com.example.profiles.data.remote.map
import com.example.profiles.data.remote.photoHash
import com.example.profiles.data.remote.toDto
import com.example.profiles.data.remote.toRemoteData
import com.example.profiles.domain.DataSet
import com.example.profiles.domain.RemoteData
import com.example.profiles.domain.ServerProfile
import com.example.profiles.domain.allUpserts
import com.example.profiles.domain.newId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okio.BufferedSink
import retrofit2.Response

/**
 * Talks to the server for one account: sends queued changes, gets the server's copy, and caches the profile.
 * The server holds the main copy; it applies each block whole, ordered by the time of its last change.
 */
class SyncRepository(
    private val accountId: Long,
    private val remote: RemoteDataSource,
    private val accounts: AccountsRepository,
    private val repo: ProfilesRepository,
    private val photos: PhotoStorage,
    private val deviceId: String
) {

    /** An authorized call. A 401 means the session ended: the token is dropped, the user signs in again. */
    private suspend fun <T> authed(request: suspend ProfilesApi.(String) -> Response<T>): ApiResult<T> {
        val token = accounts.get(accountId)?.serverToken ?: return ApiResult.Unauthorized
        val result = remote.call { request(RemoteDataSource.bearer(token)) }
        if (result is ApiResult.Unauthorized) accounts.edit(accountId) { it.copy(serverToken = null) }
        return result
    }

    suspend fun health(): Boolean = remote.call { health() } is ApiResult.Success

    suspend fun status(): ApiResult<Int> = authed { status(it) }.map { it.revision }

    /** Server revision -> does the server have changes made elsewhere? */
    suspend fun hasForeignChanges(serverRevision: Int): Boolean =
        serverRevision > (accounts.get(accountId)?.lastRevision ?: 0)

    /**
     * Sends every queued block (photos first). Returns how many blocks were sent.
     * Changes from other phones are detected afterwards with [hasForeignChanges].
     */
    suspend fun push(): ApiResult<Int> {
        val pending = repo.getPending()
        if (pending.isEmpty()) return ApiResult.Success(0)

        val upload = uploadPhotos(pending.flatMap { c -> c.ops.mapNotNull { it.photoHash() } }.distinct())
        if (upload !is ApiResult.Success) return upload.map { 0 }

        for (chunk in pending.chunked(MAX_BLOCKS)) {
            val blocks = chunk.map { BlockDto(it.id, deviceId, it.createdAt, it.ops) }
            when (val r = authed { push(it, PushRequest(blocks)) }) {
                is ApiResult.Success -> {
                    repo.deletePending(chunk.map { it.id })
                    val known = accounts.get(accountId)?.lastRevision ?: 0
                    // the revision grows by one per accepted block; if it grew more, another phone pushed too,
                    // and lastRevision stays behind so the next status check shows "server has changes"
                    val onlyOurs = r.data.revision - r.data.accepted == known
                    accounts.edit(accountId) {
                        if (onlyOurs) it.copy(lastRevision = r.data.revision, lastSyncAt = now()) else it.copy(lastSyncAt = now())
                    }
                }
                else -> return r.map { 0 }
            }
        }
        return ApiResult.Success(pending.size)
    }

    /** Uploads all local data as one block. Used when the server has nothing yet. */
    suspend fun uploadAll(): ApiResult<Unit> {
        val data = repo.readAll()
        val upload = uploadPhotos(data.persons.mapNotNull { it.photo }.distinct())
        if (upload !is ApiResult.Success) return upload.map { }
        val block = BlockDto(newId(), deviceId, now(), data.allUpserts().map { it.toDto() })
        return authed { push(it, PushRequest(listOf(block))) }.map { response ->
            repo.clearPending()
            accounts.edit(accountId) {
                it.copy(lastRevision = response.revision, needsInitialUpload = false, lastSyncAt = now())
            }
        }
    }

    /** The whole server copy (for merging and the Server data screen). */
    suspend fun fetchRemote(): ApiResult<RemoteData> = authed { pull(it, null) }.map { it.toRemoteData() }

    /**
     * Replaces local data with the server's copy, if it changed since the last pull.
     * Skipped (Success(false)) when there are unsent local changes; they are sent first next time.
     */
    suspend fun pull(): ApiResult<Boolean> {
        val since = accounts.get(accountId)?.lastRevision ?: 0
        val response = when (val r = authed { pull(it, since) }) {
            is ApiResult.Success -> r.data
            else -> return r.map { false }
        }
        if (!response.changed) return ApiResult.Success(false)
        val remoteData = response.toRemoteData()
        val download = downloadPhotos(remoteData.data)
        if (download !is ApiResult.Success) return download.map { false }
        val replaced = repo.replaceAll(remoteData.data, historyEntry = since > 0, onlyIfNothingPending = true)
        if (replaced) {
            accounts.edit(accountId) { it.copy(lastRevision = remoteData.revision, lastSyncAt = now()) }
        }
        return ApiResult.Success(replaced)
    }

    /** GET /me, cached in Room. The Account screen shows the cache, so it works offline too. */
    suspend fun refreshProfile(): ApiResult<ServerProfile> = authed { me(it) }.map { me ->
        val entity = ServerProfileEntity(
            email = me.user.email,
            displayName = me.user.displayName,
            createdAt = me.user.createdAt,
            persons = me.backup?.persons ?: 0,
            groups = me.backup?.groups ?: 0,
            fields = me.backup?.fields ?: 0,
            updatedAt = me.backup?.updatedAt,
            fetchedAt = now()
        )
        repo.saveServerProfile(entity)
        ServerProfile(
            entity.email, entity.displayName, entity.createdAt?.let(::parseOffset),
            entity.persons, entity.groups, entity.fields, entity.updatedAt?.let(::parseOffset), entity.fetchedAt
        )
    }

    private suspend fun uploadPhotos(hashes: List<String>): ApiResult<Unit> {
        if (hashes.isEmpty()) return ApiResult.Success(Unit)
        val missing = when (val r = authed { missingPhotos(it, MissingPhotosRequest(hashes)) }) {
            is ApiResult.Success -> r.data.missing
            else -> return r.map { }
        }
        for (hash in missing) {
            val bytes = withContext(Dispatchers.IO) { photos.read(hash) } ?: continue
            val r = authed { uploadPhoto(it, hash, jpegBody(bytes)) }
            if (r !is ApiResult.Success) return r.map { }
        }
        return ApiResult.Success(Unit)
    }

    private suspend fun downloadPhotos(data: DataSet): ApiResult<Unit> {
        val needed = data.persons.mapNotNull { it.photo }.distinct().filterNot { photos.has(it) }
        for (hash in needed) {
            when (val r = authed { downloadPhoto(it, hash) }) {
                is ApiResult.Success -> withContext(Dispatchers.IO) {
                    val bytes = r.data.use { it.bytes() }
                    if (PhotoStorage.sha256(bytes) == hash) photos.write(hash, bytes)
                }
                is ApiResult.HttpError -> Unit       // photo missing on the server: show the default avatar
                else -> return r.map { }
            }
        }
        return ApiResult.Success(Unit)
    }

    /** The photo's bytes as an HTTP body with Content-Type image/jpeg. */
    private fun jpegBody(bytes: ByteArray) = object : RequestBody() {
        override fun contentType() = JPEG
        override fun contentLength() = bytes.size.toLong()
        override fun writeTo(sink: BufferedSink) {
            sink.write(bytes)
        }
    }

    private fun now() = System.currentTimeMillis()

    private companion object {
        const val MAX_BLOCKS = 400
        val JPEG = "image/jpeg".toMediaType()
    }
}