package com.example.profiles.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest

/**
 * Profile photos in app storage, compressed to at most 512 px (JPEG 75) and named by
 * the sha256 of their bytes. The same photo is stored once and has the same name on
 * every phone and on the server, so it is uploaded only once.
 */
class PhotoStorage(context: Context) {

    private val dir = File(context.filesDir, "photos").apply { mkdirs() }

    fun file(hash: String) = File(dir, "$hash.jpg")
    fun has(hash: String) = file(hash).exists()
    fun read(hash: String): ByteArray? = file(hash).takeIf { it.exists() }?.readBytes()

    fun write(hash: String, bytes: ByteArray) {
        if (has(hash)) return
        val tmp = File(dir, "$hash.tmp")
        tmp.writeBytes(bytes)
        tmp.renameTo(file(hash))
    }

    /** Compresses a picked image and returns its hash, or null if it can't be read. */
    suspend fun save(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val stream = resolver.openInputStream(uri) ?: return@withContext null
        stream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_SIZE && bounds.outHeight / (sample * 2) >= MAX_SIZE) sample *= 2

        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return@withContext null

        val scale = MAX_SIZE.toFloat() / maxOf(decoded.width, decoded.height)
        val bitmap = if (scale < 1f) {
            Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt(), (decoded.height * scale).toInt(), true)
        } else decoded

        val bytes = ByteArrayOutputStream().use {
            bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, it)
            it.toByteArray()
        }
        val hash = sha256(bytes)
        write(hash, bytes)
        hash
    }

    companion object {
        const val MAX_SIZE = 512
        const val QUALITY = 75

        fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
