package com.omarzarifa.homelens.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.omarzarifa.homelens.HomeLensApp
import com.omarzarifa.homelens.data.repository.UploadOutcome

class UploadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repository = (applicationContext as HomeLensApp).repository
        val pending = repository.getActionableUploads()
        if (pending.isEmpty()) {
            return Result.success()
        }

        var shouldRetry = false
        for (item in pending) {
            when (repository.uploadSingleItem(item)) {
                is UploadOutcome.VerifiedAndDeleted -> Unit
                is UploadOutcome.AuthError -> return Result.failure()
                is UploadOutcome.RetryableError -> shouldRetry = true
            }
        }

        return if (shouldRetry) Result.retry() else Result.success()
    }
}
