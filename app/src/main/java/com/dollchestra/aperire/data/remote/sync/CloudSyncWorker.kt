package com.dollchestra.aperire.data.remote.sync

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.remote.RemoteHttpException
import com.dollchestra.aperire.data.remote.RemoteNetworkException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

private const val TAG = "CloudSyncWorker"
private const val MAX_RETRY_ATTEMPTS = 3

class CloudSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val syncSettingsStore = AppDataRegistry.syncSettingsStore(applicationContext)
        val cloudSyncRepository = AppDataRegistry.cloudSyncRepository(applicationContext)
        val autoSyncManager = AppDataRegistry.cloudAutoSyncManager(applicationContext)

        val settings = syncSettingsStore.settingsFlow.first()
        if (!settings.autoSyncEnabled) {
            return Result.success()
        }
        if (!settings.autoSyncScope.hasAnySelected && !settings.syncBookFiles) {
            return Result.success()
        }
        if (!autoSyncManager.isNetworkEligible(settings.autoSyncWifiOnly)) {
            return Result.retry()
        }

        return try {
            val outcome = cloudSyncRepository.syncActiveBidirectional(useAutoSyncScope = true)
            outcome.fold(
                onSuccess = { Result.success() },
                onFailure = { error ->
                    Log.w(TAG, "Scheduled cloud sync failed", error)
                    val isTransient = error is RemoteNetworkException ||
                        (error is RemoteHttpException && error.statusCode >= 500)
                    if (isTransient && runAttemptCount < MAX_RETRY_ATTEMPTS) {
                        Result.retry()
                    } else {
                        Result.failure()
                    }
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Scheduled cloud sync threw unexpected error", e)
            if (runAttemptCount < MAX_RETRY_ATTEMPTS) Result.retry() else Result.failure()
        }
    }
}
