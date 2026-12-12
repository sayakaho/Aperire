package com.dollchestra.aperire.data.storage

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.dollchestra.aperire.data.AppDataRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.io.IOException

private const val TAG = "LocalAutoBackupWorker"
private const val MAX_RETRY_ATTEMPTS = 3

class LocalAutoBackupWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val settingsStore = AppDataRegistry.localBackupSettingsStore(applicationContext)
        val manager = AppDataRegistry.localAutoBackupManager(applicationContext)

        val settings = settingsStore.settingsFlow.first()
        if (!settings.autoBackupEnabled || !settings.hasDirectory) {
            return Result.success()
        }

        return try {
            manager.runBackupNow().fold(
                onSuccess = { Result.success() },
                onFailure = { error ->
                    Log.w(TAG, "Scheduled local auto-backup failed", error)
                    if (error is IOException && runAttemptCount < MAX_RETRY_ATTEMPTS) {
                        Result.retry()
                    } else {
                        Result.failure()
                    }
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Scheduled local auto-backup threw unexpected error", e)
            if (e is IOException && runAttemptCount < MAX_RETRY_ATTEMPTS) {
                Result.retry()
            } else {
                Result.failure()
            }
        }
    }
}
