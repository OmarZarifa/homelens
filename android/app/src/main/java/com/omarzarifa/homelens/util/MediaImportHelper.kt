package com.omarzarifa.homelens.util

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.omarzarifa.homelens.HomeLensApp
import com.omarzarifa.homelens.camera.PhotoStorageManager
import com.omarzarifa.homelens.worker.UploadScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

object MediaImportHelper {
    /**
     * Copies user-selected images from Gallery or Files into pending_uploads
     * and queues them for lossless SHA-256 verified upload into [category].
     *
     * Original files on the phone are never modified or deleted.
     */
    suspend fun importMediaUris(
        context: Context,
        uris: List<Uri>,
        category: String,
    ): Int = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) return@withContext 0
        val repository = (context.applicationContext as HomeLensApp).repository
        val prefs = repository.preferences.getAppPreferences()
        val pendingDir = PhotoStorageManager(context).pendingDir()
        val targetCategory = category.ifBlank { "عام" }
        var enqueuedCount = 0

        for ((index, uri) in uris.withIndex()) {
            val rawName = resolveDisplayName(context, uri)
                ?: "IMPORT_${System.currentTimeMillis()}_${index}.jpg"
            val safeName = rawName.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            val targetCopy = File(pendingDir, "IMPORT_${System.currentTimeMillis()}_${index}_${safeName}")

            val copiedOk = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(targetCopy).use { output ->
                        input.copyTo(output)
                    }
                } != null && targetCopy.length() > 0L
            }.getOrDefault(false)

            if (copiedOk) {
                val mime = context.contentResolver.getType(uri).orEmpty()
                val lowerName = safeName.lowercase()
                val isVideo = mime.startsWith("video/") ||
                    lowerName.endsWith(".mp4") ||
                    lowerName.endsWith(".mov") ||
                    lowerName.endsWith(".mkv") ||
                    lowerName.endsWith(".webm") ||
                    lowerName.endsWith(".3gp")
                val capturedIso = OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
                repository.enqueueCapturedPhoto(
                    file = targetCopy,
                    category = targetCategory,
                    capturedAtIso = capturedIso,
                    mediaType = if (isVideo) "video" else "photo",
                )
                enqueuedCount++
            } else {
                targetCopy.delete()
            }
        }

        if (enqueuedCount > 0) {
            UploadScheduler.enqueueImmediate(context, prefs.wifiOnly)
        }
        enqueuedCount
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()
    }
}
