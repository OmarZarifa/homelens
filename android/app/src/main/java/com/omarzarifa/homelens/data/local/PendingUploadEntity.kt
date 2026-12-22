package com.omarzarifa.homelens.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

object UploadStatus {
    const val PENDING = "PENDING"
    const val UPLOADING = "UPLOADING"
    const val UPLOADED = "UPLOADED"
    const val FAILED = "FAILED"
}

@Entity(tableName = "pending_uploads")
data class PendingUploadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val localPath: String,
    val originalFilename: String,
    val category: String,
    val mediaType: String = "photo",
    val sha256: String,
    val fileSize: Long,
    val capturedAtIso: String,
    val status: String = UploadStatus.PENDING,
    val retryCount: Int = 0,
    val errorMessage: String? = null,
    val storedPathOnServer: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
)
