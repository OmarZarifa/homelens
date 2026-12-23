package com.omarzarifa.homelens.camera

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.omarzarifa.homelens.data.repository.HomeLensRepository
import com.omarzarifa.homelens.worker.UploadScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object PixelCameraSyncManager {

    fun requiredMediaPermission(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    fun hasReadMediaPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            requiredMediaPermission(),
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun openStockCameraApp(context: Context): Boolean {
        val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /**
     * Copies any new DCIM camera photos into the app's private pending_uploads folder
     * and enqueues them for lossless SHA-256 verified upload.
     *
     * Original photos in DCIM/Camera are never modified or deleted.
     */
    suspend fun scanAndEnqueueNewPhotos(
        context: Context,
        repository: HomeLensRepository,
    ): Int = withContext(Dispatchers.IO) {
        val prefs = repository.preferences.getAppPreferences()
        if (!prefs.pixelAutoSyncEnabled) return@withContext 0
        if (!hasReadMediaPermission(context)) return@withContext 0

        val lastTs = prefs.lastSyncedCameraTimestampSec
        if (lastTs <= 0L) {
            repository.preferences.setLastSyncedCameraTimestampSec(System.currentTimeMillis() / 1000L)
            return@withContext 0
        }

        val storageManager = PhotoStorageManager(context)
        val pendingDir = storageManager.pendingDir()

        val projection = mutableListOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.DATE_TAKEN,
        )
        val hasRelativePath = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        if (hasRelativePath) {
            projection.add(MediaStore.Images.Media.RELATIVE_PATH)
        }

        val selection = "${MediaStore.Images.Media.DATE_ADDED} > ?"
        val selectionArgs = arrayOf(lastTs.toString())
        val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} ASC"

        var newestTs = lastTs
        var enqueuedCount = 0

        context.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection.toTypedArray(),
            selection,
            selectionArgs,
            sortOrder,
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val addedIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            val takenIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
            val relIdx = if (hasRelativePath) {
                cursor.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
            } else {
                -1
            }

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idIdx)
                val displayName = cursor.getString(nameIdx) ?: "IMG_${id}.jpg"
                val addedSec = cursor.getLong(addedIdx)
                val takenMs = cursor.getLong(takenIdx)
                val relativePath = if (relIdx >= 0) cursor.getString(relIdx).orEmpty() else ""

                // Only sync camera photos (ignore screenshots, WhatsApp, downloads, etc.)
                if (hasRelativePath && !relativePath.startsWith("DCIM/", ignoreCase = true)) {
                    continue
                }

                val contentUri = ContentUris.withAppendedId(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    id,
                )

                val targetCopy = File(pendingDir, "SYNC_${id}_${displayName}")
                val copiedOk = runCatching {
                    context.contentResolver.openInputStream(contentUri)?.use { input ->
                        FileOutputStream(targetCopy).use { output ->
                            input.copyTo(output)
                        }
                    } != null && targetCopy.length() > 0L
                }.getOrDefault(false)

                if (copiedOk) {
                    val instant = if (takenMs > 0L) {
                        Instant.ofEpochMilli(takenMs)
                    } else {
                        Instant.ofEpochSecond(addedSec)
                    }
                    val capturedIso = instant
                        .atZone(ZoneId.systemDefault())
                        .toOffsetDateTime()
                        .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

                    repository.enqueueCapturedPhoto(
                        file = targetCopy,
                        category = prefs.selectedCategory,
                        capturedAtIso = capturedIso,
                    )
                    enqueuedCount++
                } else {
                    targetCopy.delete()
                }

                if (addedSec > newestTs) {
                    newestTs = addedSec
                }
            }
        }

        if (newestTs > lastTs) {
            repository.preferences.setLastSyncedCameraTimestampSec(newestTs)
        }

        if (enqueuedCount > 0) {
            UploadScheduler.enqueueImmediate(context, prefs.wifiOnly)
        }

        enqueuedCount
    }
}
