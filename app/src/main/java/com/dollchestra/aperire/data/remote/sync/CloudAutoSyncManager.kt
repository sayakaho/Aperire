package com.dollchestra.aperire.data.remote.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.dollchestra.aperire.data.preferences.SyncSettingsStore
import com.dollchestra.aperire.domain.system.SyncSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

private const val TAG = "CloudAutoSyncManager"
private const val CLOUD_SYNC_WORK_NAME = "aperire_cloud_auto_sync"
private const val FOREGROUND_PULL_COOLDOWN_MS = 5 * 60_000L
private const val READER_EXIT_SYNC_DEBOUNCE_MS = 1_500L

/**
 * 统筹云端自动同步的生命周期触发（启动拉取、退出阅读防抖同步）与 WorkManager 后台周期调度。
 */
class CloudAutoSyncManager(
    context: Context,
    private val syncSettingsStore: SyncSettingsStore,
    private val cloudSyncRepository: CloudSyncRepository
) {
    private val appContext: Context = context.applicationContext
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var lastForegroundPullElapsedMs: Long = -FOREGROUND_PULL_COOLDOWN_MS
    private var foregroundPullJob: Job? = null
    private var readerExitSyncJob: Job? = null

    fun requestPullOnForeground() {
        if (foregroundPullJob?.isActive == true) return
        foregroundPullJob = appScope.launch {
            try {
                val settings = syncSettingsStore.settingsFlow.first()
                if (!settings.autoSyncEnabled || !settings.autoSyncOnAppStart) return@launch
                if (!settings.autoSyncScope.hasAnySelected && !settings.syncBookFiles) return@launch
                if (!isNetworkEligible(settings.autoSyncWifiOnly)) return@launch
                if (cloudSyncRepository.resolveActiveService() == null) return@launch

                val now = SystemClock.elapsedRealtime()
                if (now - lastForegroundPullElapsedMs < FOREGROUND_PULL_COOLDOWN_MS) return@launch

                cloudSyncRepository.pullActive(useAutoSyncScope = true)
                    .onSuccess {
                        lastForegroundPullElapsedMs = SystemClock.elapsedRealtime()
                    }
                    .onFailure { error ->
                        Log.w(TAG, "Foreground auto-pull failed", error)
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Foreground auto-pull aborted", e)
            }
        }
    }

    fun requestSyncAfterReading() {
        readerExitSyncJob?.cancel()
        readerExitSyncJob = appScope.launch {
            try {
                delay(READER_EXIT_SYNC_DEBOUNCE_MS)
                val settings = syncSettingsStore.settingsFlow.first()
                if (!settings.autoSyncEnabled || !settings.autoSyncOnExitReader) return@launch
                if (!settings.autoSyncScope.hasAnySelected && !settings.syncBookFiles) return@launch
                if (!isNetworkEligible(settings.autoSyncWifiOnly)) return@launch

                cloudSyncRepository.syncActiveBidirectional(useAutoSyncScope = true)
                    .onFailure { error ->
                        Log.w(TAG, "Post-reading auto-sync failed", error)
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Post-reading auto-sync aborted", e)
            }
        }
    }

    suspend fun syncWorkSchedule(settingsOverride: SyncSettings? = null) {
        val settings = settingsOverride ?: syncSettingsStore.settingsFlow.first()
        val hasService = cloudSyncRepository.resolveActiveService() != null
        val workManager = WorkManager.getInstance(appContext)
        if (!settings.autoSyncEnabled || !hasService) {
            workManager.cancelUniqueWork(CLOUD_SYNC_WORK_NAME)
            return
        }

        val networkType = if (settings.autoSyncWifiOnly) {
            NetworkType.UNMETERED
        } else {
            NetworkType.CONNECTED
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(networkType)
            .build()
        val request = PeriodicWorkRequestBuilder<CloudSyncWorker>(
            settings.autoSyncInterval.hours,
            TimeUnit.HOURS
        )
            .setConstraints(constraints)
            .build()

        workManager.enqueueUniquePeriodicWork(
            CLOUD_SYNC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun isNetworkEligible(wifiOnly: Boolean): Boolean {
        val manager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        if (!wifiOnly) return true
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
}
