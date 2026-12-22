package com.omarzarifa.homelens.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PendingUploadDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: PendingUploadEntity): Long

    @Query("SELECT * FROM pending_uploads WHERE status IN ('PENDING', 'FAILED') ORDER BY createdAtMs ASC")
    suspend fun getActionableUploads(): List<PendingUploadEntity>

    @Query("SELECT * FROM pending_uploads ORDER BY createdAtMs DESC LIMIT 100")
    fun observeAll(): Flow<List<PendingUploadEntity>>

    @Query("SELECT COUNT(*) FROM pending_uploads WHERE status IN ('PENDING', 'UPLOADING', 'FAILED')")
    fun observePendingCount(): Flow<Int>

    @Query("UPDATE pending_uploads SET status = :status, errorMessage = :errorMessage WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String, errorMessage: String? = null)

    @Query("UPDATE pending_uploads SET category = :category WHERE id = :id AND status != 'UPLOADED'")
    suspend fun updateCategory(id: Long, category: String)

    @Query(
        """
        UPDATE pending_uploads
        SET status = 'FAILED', retryCount = retryCount + 1, errorMessage = :errorMessage
        WHERE id = :id
        """
    )
    suspend fun markFailed(id: Long, errorMessage: String)

    @Query(
        """
        UPDATE pending_uploads
        SET status = 'UPLOADED', storedPathOnServer = :storedPath, errorMessage = NULL
        WHERE id = :id
        """
    )
    suspend fun markUploaded(id: Long, storedPath: String)

    @Query("DELETE FROM pending_uploads WHERE status = 'UPLOADED'")
    suspend fun clearUploadedHistory()

    @Query("DELETE FROM pending_uploads WHERE id = :id")
    suspend fun deleteById(id: Long)
}
