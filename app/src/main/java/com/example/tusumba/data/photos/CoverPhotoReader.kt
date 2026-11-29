package com.example.tusumba.data.photos

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody

class InvalidCoverPhotoException : IOException("Invalid cover photo")

class CoverPhoto(val bytes: ByteArray, val mimeType: String) {
    fun multipartFile(): MultipartBody.Part {
        val extension = when (mimeType) {
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            else -> "webp"
        }
        return MultipartBody.Part.createFormData(
            "file", "cover.$extension", bytes.toRequestBody(mimeType.toMediaType()),
        )
    }
}

class CoverPhotoReader @Inject constructor(@ApplicationContext private val context: Context) {
    suspend fun read(uri: Uri): CoverPhoto = withContext(Dispatchers.IO) {
        val bytes = try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                while (output.size() <= MaxBytes) {
                    val count = input.read(buffer, 0, minOf(buffer.size, MaxBytes + 1 - output.size()))
                    if (count == -1) break
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            } ?: throw InvalidCoverPhotoException()
        } catch (_: SecurityException) {
            throw InvalidCoverPhotoException()
        }
        validate(bytes)
    }

    internal fun validate(bytes: ByteArray): CoverPhoto {
        if (bytes.isEmpty() || bytes.size > MaxBytes) throw InvalidCoverPhotoException()
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val mime = bounds.outMimeType
        if (mime !in setOf("image/jpeg", "image/png", "image/webp") || bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw InvalidCoverPhotoException()
        }
        return CoverPhoto(bytes, requireNotNull(mime))
    }

    companion object {
        const val MaxBytes = 5 * 1024 * 1024
    }
}
