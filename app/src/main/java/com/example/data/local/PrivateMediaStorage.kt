package com.example.data.local

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.core.security.RedactedLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class StoredMediaResult(
    val localPath: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long
)

/**
 * Stores all sent and received media strictly in private app internal storage
 * (`filesDir/boom_media/`) unless the user explicitly exports an item to the public gallery.
 */
class PrivateMediaStorage(private val context: Context) {

    val mediaRootDir: File
        get() = File(context.filesDir, "boom_media").apply { if (!exists()) mkdirs() }

    suspend fun importFromUri(uri: Uri, compressImage: Boolean = true): StoredMediaResult =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val mimeType = resolver.getType(uri) ?: "application/octet-stream"
            val rawName = queryDisplayName(uri) ?: "boom_${UUID.randomUUID().toString().take(8)}"
            val safeName = rawName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val targetFile = File(mediaRootDir, "${System.currentTimeMillis()}_$safeName")

            if (compressImage && mimeType.startsWith("image/") && !mimeType.contains("gif")) {
                val compressed = compressImageUri(uri)
                if (compressed != null) {
                    FileOutputStream(targetFile).use { it.write(compressed) }
                    return@withContext StoredMediaResult(
                        localPath = targetFile.absolutePath,
                        fileName = safeName,
                        mimeType = "image/jpeg",
                        sizeBytes = targetFile.length()
                    )
                }
            }

            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(targetFile).use { output ->
                    input.copyTo(output, bufferSize = 16 * 1024)
                }
            } ?: error("Unable to open selected file")

            StoredMediaResult(
                localPath = targetFile.absolutePath,
                fileName = safeName,
                mimeType = mimeType,
                sizeBytes = targetFile.length()
            )
        }

    fun createVoiceRecordingFile(): File {
        return File(mediaRootDir, "voice_${System.currentTimeMillis()}.m4a")
    }

    fun writeRawBytes(fileName: String, bytes: ByteArray): File {
        val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val out = File(mediaRootDir, safeName)
        FileOutputStream(out).use { it.write(bytes) }
        return out
    }

    fun deleteFile(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        return try {
            File(path).delete()
        } catch (e: Exception) {
            RedactedLogger.w("MediaStorage", "Failed deleting private media file")
            false
        }
    }

    fun getShareableUri(localPath: String): Uri? {
        val file = File(localPath)
        if (!file.exists()) return null
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    suspend fun saveToPublicGallery(localPath: String, mimeType: String, displayName: String): Boolean =
        withContext(Dispatchers.IO) {
            val source = File(localPath)
            if (!source.exists()) return@withContext false
            try {
                val collection = when {
                    mimeType.startsWith("image/") -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    mimeType.startsWith("video/") -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI
                }
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val rel = when {
                            mimeType.startsWith("image/") -> "${Environment.DIRECTORY_PICTURES}/BOOM"
                            mimeType.startsWith("video/") -> "${Environment.DIRECTORY_MOVIES}/BOOM"
                            else -> "${Environment.DIRECTORY_DOWNLOADS}/BOOM"
                        }
                        put(MediaStore.MediaColumns.RELATIVE_PATH, rel)
                    }
                }
                val destUri = context.contentResolver.insert(collection, values) ?: return@withContext false
                context.contentResolver.openOutputStream(destUri)?.use { out ->
                    source.inputStream().use { inp -> inp.copyTo(out) }
                }
                true
            } catch (e: Exception) {
                RedactedLogger.e("MediaStorage", "Failed exporting media to public gallery", e)
                false
            }
        }

    fun listAllFiles(): List<File> = mediaRootDir.listFiles()?.toList() ?: emptyList()

    fun wipeAllMedia() {
        mediaRootDir.listFiles()?.forEach { it.delete() }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }

    private fun compressImageUri(uri: Uri): ByteArray? {
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, boundsOpts)
            }
            val maxDim = 1600
            var sampleSize = 1
            while (boundsOpts.outWidth / sampleSize > maxDim || boundsOpts.outHeight / sampleSize > maxDim) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return null
            val baos = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 82, baos)
            bitmap.recycle()
            baos.toByteArray()
        } catch (e: Exception) {
            RedactedLogger.w("MediaStorage", "Image compression skipped")
            null
        }
    }
}
