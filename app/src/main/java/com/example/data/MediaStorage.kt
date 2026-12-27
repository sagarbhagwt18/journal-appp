package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class StoredMediaInfo(
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val localPath: String,
)

class MediaStorage(private val context: Context) {

    private fun userMediaDir(userId: String): File {
        val dir = File(context.filesDir, "journal_media/$userId")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    suspend fun copyFromUri(
        userId: String,
        sourceUri: Uri,
        fallbackName: String,
        fallbackMime: String,
    ): Result<StoredMediaInfo> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            var displayName = fallbackName
            var sizeHint = 0L
            resolver.query(sourceUri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0) {
                            cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                        }
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            sizeHint = cursor.getLong(sizeIdx)
                        }
                    }
                }
            val mimeType = resolver.getType(sourceUri) ?: fallbackMime
            val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(80)
            val destFile = File(userMediaDir(userId), "${UUID.randomUUID().toString().take(8)}_$safeName")
            resolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext Result.failure(IllegalStateException("Unable to read selected file"))

            val actualSize = if (destFile.length() > 0L) destFile.length() else sizeHint
            Result.success(
                StoredMediaInfo(
                    fileName = displayName.take(250),
                    mimeType = mimeType.take(140),
                    sizeBytes = actualSize,
                    localPath = destFile.absolutePath,
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteFile(localPath: String) = withContext(Dispatchers.IO) {
        try {
            val f = File(localPath)
            if (f.exists() && f.canonicalPath.startsWith(context.filesDir.canonicalPath)) {
                f.delete()
            }
        } catch (_: Exception) {
            // Safe cleanup ignore
        }
    }

    suspend fun clearUserMedia(userId: String) = withContext(Dispatchers.IO) {
        try {
            val dir = File(context.filesDir, "journal_media/$userId")
            if (dir.exists()) dir.deleteRecursively()
        } catch (_: Exception) {
        }
    }

    suspend fun writeUserMediaFile(userId: String, fileName: String, bytes: ByteArray): String =
        withContext(Dispatchers.IO) {
            val safe = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(100)
            val dest = File(userMediaDir(userId), safe)
            dest.writeBytes(bytes)
            dest.absolutePath
        }

    fun getCacheBytes(userId: String): Long {
        val dir = File(context.filesDir, "journal_media/$userId")
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun openAttachment(localPath: String, mimeType: String): Result<Unit> {
        return try {
            val file = File(localPath)
            if (!file.exists()) {
                return Result.failure(IllegalStateException("File not found on this device."))
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format("%.1f KB", kb)
        val mb = kb / 1024.0
        return String.format("%.1f MB", mb)
    }
}
