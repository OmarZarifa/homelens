package com.omarzarifa.homelens.camera

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class PhotoStorageManager(private val context: Context) {
    private val fileStampFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS")

    fun pendingDir(): File {
        val dir = File(context.filesDir, "pending_uploads")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        val nomedia = File(dir, ".nomedia")
        if (!nomedia.exists()) {
            runCatching { nomedia.createNewFile() }
        }
        return dir
    }

    fun createCaptureFile(): File {
        val stamp = LocalDateTime.now().format(fileStampFormatter)
        return File(pendingDir(), "IMG_${stamp}.jpg")
    }

    fun createVideoCaptureFile(): File {
        val stamp = LocalDateTime.now().format(fileStampFormatter)
        return File(pendingDir(), "VID_${stamp}.mp4")
    }

    fun createFileProviderUri(file: File): Uri {
        val authority = "${context.packageName}.fileprovider"
        return FileProvider.getUriForFile(context, authority, file)
    }

    fun cleanupEmptyFile(file: File?) {
        if (file != null && file.exists() && file.length() == 0L) {
            file.delete()
        }
    }
}
