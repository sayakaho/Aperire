package com.dollchestra.aperire.data.remote.transfer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.IBinder
import android.util.Log
import com.dollchestra.aperire.MainActivity
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.library.CloudTransferSnapshot
import com.dollchestra.aperire.domain.library.CloudTransferStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 云端书籍双向传输后台前台服务（`dataSync`），负责长任务后台保活与系统通知栏进度同步。
 */
class CloudTransferForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var transferManager: CloudTransferManager
    private lateinit var notificationManager: NotificationManager
    private var stateObserverJob: Job? = null
    private var lastNotifyMillis = 0L

    override fun onCreate() {
        super.onCreate()
        transferManager = AppDataRegistry.cloudTransferManager(applicationContext)
        notificationManager = getSystemService(NotificationManager::class.java)
        ensureNotificationChannel()

        stateObserverJob = serviceScope.launch {
            transferManager.snapshot.collect { snapshot ->
                if (!snapshot.isForegroundServiceActive) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else {
                    val now = System.currentTimeMillis()
                    if (now - lastNotifyMillis >= NOTIFICATION_THROTTLE_MS || lastNotifyMillis == 0L) {
                        lastNotifyMillis = now
                        postForegroundNotification(snapshot)
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE_ALL -> transferManager.pauseAll()
            ACTION_CANCEL_ALL -> transferManager.cancelAllActive()
            else -> {
                val snapshot = transferManager.snapshot.value
                if (snapshot.isForegroundServiceActive) {
                    lastNotifyMillis = System.currentTimeMillis()
                    postForegroundNotification(snapshot)
                } else {
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "dataSync foreground service timeout reached; pausing active cloud transfers")
        transferManager.pauseAll()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stateObserverJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun postForegroundNotification(snapshot: CloudTransferSnapshot) {
        val notification = buildNotification(snapshot)
        runCatching {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        }.onFailure { t ->
            Log.w(TAG, "Unable to elevate cloud transfer service to foreground, posting notification directly", t)
            runCatching { notificationManager.notify(NOTIFICATION_ID, notification) }
        }
    }

    private fun buildNotification(snapshot: CloudTransferSnapshot): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_CLOUD_TRANSFERS, true)
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_pause),
            getString(R.string.cloud_transfers_action_pause_all),
            serviceActionIntent(ACTION_PAUSE_ALL, 1)
        ).build()

        val cancelAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
            getString(R.string.cloud_transfers_action_cancel_all),
            serviceActionIntent(ACTION_CANCEL_ALL, 2)
        ).build()

        val runningCount = snapshot.runningTasks.size
        val batchTotal = snapshot.activeBatchTasks.size.coerceAtLeast(runningCount)
        val batchDone = snapshot.activeBatchTasks.count {
            it.status == CloudTransferStatus.Completed
        }
        val currentBookName = snapshot.runningTasks.firstOrNull()?.displayTitle.orEmpty()

        val activeTypeCount = listOf(
            snapshot.hasRunningDownloads,
            snapshot.hasRunningUploads,
            snapshot.hasRunningLocalImports,
        ).count { it }
        val titleRes = when {
            activeTypeCount > 1 -> R.string.cloud_transfers_notification_title_transferring
            snapshot.hasRunningUploads -> R.string.cloud_transfers_notification_title_uploading
            snapshot.hasRunningLocalImports -> R.string.cloud_transfers_notification_title_importing
            else -> R.string.cloud_transfers_notification_title_downloading
        }
        val title = getString(titleRes, batchDone, batchTotal)
        val text = when {
            currentBookName.isNotBlank() -> currentBookName
            snapshot.hasRunningUploads && activeTypeCount == 1 ->
                getString(R.string.cloud_transfers_status_uploading)
            snapshot.hasRunningLocalImports && activeTypeCount == 1 ->
                getString(R.string.cloud_transfers_status_importing)
            else -> getString(R.string.cloud_transfers_status_downloading)
        }

        val progress = snapshot.overallProgress
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(pauseAction)
            .addAction(cancelAction)

        if (progress != null) {
            builder.setProgress(100, (progress * 100f).roundToInt().coerceIn(0, 100), false)
        } else {
            builder.setProgress(0, 0, true)
        }

        return builder.build()
    }

    private fun serviceActionIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, CloudTransferForegroundService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun ensureNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.cloud_transfers_notification_channel),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        notificationManager.createNotificationChannel(channel)
    }

    companion object {
        private const val TAG = "CloudTransferFgService"
        private const val CHANNEL_ID = "aperire_cloud_book_transfers"
        private const val NOTIFICATION_ID = 4207
        private const val NOTIFICATION_THROTTLE_MS = 350L

        const val EXTRA_OPEN_CLOUD_TRANSFERS = "extra_open_cloud_transfers"
        private const val ACTION_PAUSE_ALL = "com.dollchestra.aperire.cloud_transfer.PAUSE_ALL"
        private const val ACTION_CANCEL_ALL = "com.dollchestra.aperire.cloud_transfer.CANCEL_ALL"

        fun start(context: Context) {
            val intent = Intent(context.applicationContext, CloudTransferForegroundService::class.java)
            runCatching {
                context.applicationContext.startForegroundService(intent)
            }.onFailure { t ->
                Log.w(TAG, "Failed to start CloudTransferForegroundService", t)
            }
        }
    }
}
