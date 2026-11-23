package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.system.CloudServiceType
import kotlinx.serialization.Serializable

/**
 * 云端待导入文件的规范化远端来源定位信息。
 */
@Serializable
data class CloudImportSource(
    val serviceType: CloudServiceType,
    val remoteIdOrPath: String,
    val displayPath: String,
) {
    val canonicalUri: String
        get() = when (serviceType) {
            CloudServiceType.WebDAV -> "webdav://${remoteIdOrPath.trimStart('/')}"
            CloudServiceType.GoogleDrive -> "gdrive://$remoteIdOrPath"
        }
}

/**
 * 单本云端导入任务的下载请求。
 */
data class CloudDownloadRequest(
    val fileName: String,
    val displayTitle: String,
    val source: CloudImportSource,
    val fileSize: Long = -1L,
    val targetCategoryIds: List<Long> = emptyList(),
)

/**
 * 云端下载与入库任务生命周期状态。
 */
@Serializable
enum class CloudDownloadStatus {
    Queued,
    Downloading,
    Importing,
    Paused,
    Completed,
    Failed,
    Cancelled;

    val isRunning: Boolean
        get() = this == Queued || this == Downloading || this == Importing

    val isUnfinished: Boolean
        get() = isRunning || this == Paused

    val isTerminal: Boolean
        get() = this == Completed || this == Failed || this == Cancelled
}

/**
 * 单本云端下载并导入任务的实时快照。
 */
@Serializable
data class CloudDownloadTask(
    val taskId: String,
    val fileName: String,
    val displayTitle: String,
    val source: CloudImportSource,
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val status: CloudDownloadStatus = CloudDownloadStatus.Queued,
    val targetCategoryIds: List<Long> = emptyList(),
    val importedBookId: Long? = null,
    val errorMessage: String? = null,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
) {
    val progress: Float?
        get() = when (status) {
            CloudDownloadStatus.Completed,
            CloudDownloadStatus.Importing -> 1f
            CloudDownloadStatus.Downloading,
            CloudDownloadStatus.Paused -> {
                if (totalBytes > 0L) {
                    (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                } else {
                    null
                }
            }
            CloudDownloadStatus.Queued,
            CloudDownloadStatus.Failed,
            CloudDownloadStatus.Cancelled -> null
        }
}

/**
 * 主界面 TopAppBar 全局下载指示图标视觉状态。
 */
enum class CloudTopBarIndicatorState {
    Hidden,
    Downloading,
    Paused,
    Completed,
    CompletedWithErrors,
}

/**
 * 应用级云端导入传输队列全局只读快照。
 */
data class CloudTransferSnapshot(
    val tasks: List<CloudDownloadTask> = emptyList(),
    val activeBatchTaskIds: Set<String> = emptySet(),
    val batchCompletionToken: Long = 0L,
    val acknowledgedCompletionToken: Long = 0L,
    val hasUnacknowledgedErrors: Boolean = false,
) {
    val runningTasks: List<CloudDownloadTask>
        get() = tasks.filter { it.status.isRunning }

    val pausedTasks: List<CloudDownloadTask>
        get() = tasks.filter { it.status == CloudDownloadStatus.Paused }

    val failedTasks: List<CloudDownloadTask>
        get() = tasks.filter { it.status == CloudDownloadStatus.Failed }

    val completedTasks: List<CloudDownloadTask>
        get() = tasks.filter { it.status == CloudDownloadStatus.Completed }

    val cancelledTasks: List<CloudDownloadTask>
        get() = tasks.filter { it.status == CloudDownloadStatus.Cancelled }

    val isAnyRunning: Boolean
        get() = runningTasks.isNotEmpty()

    val isAnyPaused: Boolean
        get() = pausedTasks.isNotEmpty()

    val isForegroundServiceActive: Boolean
        get() = isAnyRunning

    val activeBatchTasks: List<CloudDownloadTask>
        get() = if (activeBatchTaskIds.isEmpty()) {
            tasks.filter { it.status.isUnfinished }
        } else {
            tasks.filter { it.taskId in activeBatchTaskIds }
        }

    val batchTotalBytes: Long
        get() {
            val batch = activeBatchTasks.filter { it.status != CloudDownloadStatus.Cancelled }
            if (batch.isEmpty() || batch.any { it.totalBytes <= 0L }) return -1L
            return batch.sumOf { it.totalBytes }
        }

    val batchDownloadedBytes: Long
        get() {
            val batch = activeBatchTasks.filter { it.status != CloudDownloadStatus.Cancelled }
            if (batch.isEmpty()) return 0L
            return batch.sumOf { task ->
                when (task.status) {
                    CloudDownloadStatus.Completed,
                    CloudDownloadStatus.Importing -> task.totalBytes.coerceAtLeast(task.downloadedBytes)
                    else -> task.downloadedBytes.coerceAtLeast(0L)
                }
            }
        }

    /**
     * 当前批次整体进度（0f..1f），与 [batchDownloadedBytes] / [batchTotalBytes] 严格对齐；
     * 若无确定字节且全为连接/未知长度态则返回 null 触发不确定动画。
     */
    val overallProgress: Float?
        get() {
            val batch = activeBatchTasks.filter { it.status != CloudDownloadStatus.Cancelled }
            if (batch.isEmpty()) return null
            if (batch.all { it.totalBytes > 0L }) {
                val total = batch.sumOf { it.totalBytes }.coerceAtLeast(1L)
                val done = batch.sumOf { task ->
                    when (task.status) {
                        CloudDownloadStatus.Completed,
                        CloudDownloadStatus.Importing -> task.totalBytes
                        else -> task.downloadedBytes.coerceIn(0L, task.totalBytes)
                    }
                }
                return (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            }
            val hasDeterminateSignal = batch.any {
                it.status == CloudDownloadStatus.Completed ||
                    it.status == CloudDownloadStatus.Importing ||
                    it.progress != null
            }
            if (!hasDeterminateSignal) return null
            val sum = batch.sumOf { task ->
                when (task.status) {
                    CloudDownloadStatus.Completed,
                    CloudDownloadStatus.Importing -> 1.0
                    CloudDownloadStatus.Downloading,
                    CloudDownloadStatus.Paused -> (task.progress ?: 0f).toDouble()
                    CloudDownloadStatus.Failed -> {
                        if (task.totalBytes > 0L) {
                            (task.downloadedBytes.toDouble() / task.totalBytes.toDouble()).coerceIn(0.0, 1.0)
                        } else {
                            0.0
                        }
                    }
                    CloudDownloadStatus.Queued,
                    CloudDownloadStatus.Cancelled -> 0.0
                }
            }
            return (sum / batch.size.toDouble()).toFloat().coerceIn(0f, 1f)
        }

    val indicatorState: CloudTopBarIndicatorState
        get() = when {
            isAnyRunning -> CloudTopBarIndicatorState.Downloading
            isAnyPaused -> CloudTopBarIndicatorState.Paused
            hasUnacknowledgedErrors && failedTasks.isNotEmpty() -> CloudTopBarIndicatorState.CompletedWithErrors
            batchCompletionToken > acknowledgedCompletionToken -> CloudTopBarIndicatorState.Completed
            else -> CloudTopBarIndicatorState.Hidden
        }
}
