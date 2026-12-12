package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.extension.ExtensionDownloadSpec
import com.dollchestra.aperire.domain.system.CloudServiceType
import kotlinx.serialization.Serializable

/**
 * 云端文件传输方向。
 */
@Serializable
enum class CloudTransferDirection {
    Download,
    Upload,
    LocalImport;
}

/**
 * 云端远端文件规范化来源定位信息。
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
            CloudServiceType.S3 -> "s3://${remoteIdOrPath.trimStart('/')}"
            CloudServiceType.GoogleDrive -> "gdrive://$remoteIdOrPath"
            CloudServiceType.OneDrive -> "onedrive://$remoteIdOrPath"
        }
}

/**
 * 本地书籍上传至用户可见云盘的目标目录定位信息。
 */
@Serializable
data class CloudUploadDestination(
    val serviceType: CloudServiceType,
    val parentRemoteIdOrPath: String,
    val directoryDisplayPath: String,
    val relativeSubdirectories: List<String> = emptyList(),
) {
    fun resolveDisplayDirectory(): String {
        val cleanSubs = relativeSubdirectories.map { it.trim() }.filter { it.isNotEmpty() }
        return when (serviceType) {
            CloudServiceType.WebDAV,
            CloudServiceType.S3 -> {
                val base = directoryDisplayPath.trim().trimEnd('/')
                val prefix = if (base.isEmpty() || base == "/") "" else base
                if (cleanSubs.isEmpty()) {
                    if (prefix.isEmpty()) "/" else prefix
                } else {
                    "$prefix/${cleanSubs.joinToString("/")}"
                }
            }
            CloudServiceType.GoogleDrive,
            CloudServiceType.OneDrive -> {
                val base = directoryDisplayPath.trim().trimEnd('/')
                if (cleanSubs.isEmpty()) {
                    base
                } else if (base.isEmpty()) {
                    cleanSubs.joinToString(" / ")
                } else {
                    "$base / ${cleanSubs.joinToString(" / ")}"
                }
            }
        }
    }

    fun resolveDisplayPath(fileName: String): String {
        val cleanName = fileName.trim().trimStart('/')
        val dirPath = resolveDisplayDirectory()
        return when (serviceType) {
            CloudServiceType.WebDAV,
            CloudServiceType.S3 -> {
                if (dirPath.isEmpty() || dirPath == "/") "/$cleanName" else "${dirPath.trimEnd('/')}/$cleanName"
            }
            CloudServiceType.GoogleDrive,
            CloudServiceType.OneDrive -> {
                if (dirPath.isEmpty()) cleanName else "$dirPath / $cleanName"
            }
        }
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
 * 单本本地书籍上传至云盘的传输请求。
 */
data class CloudUploadRequest(
    val bookId: Long,
    val fileName: String,
    val displayTitle: String,
    val localFileUri: String,
    val fileSize: Long = -1L,
    val destination: CloudUploadDestination,
)

data class LocalImportRequest(
    val uriString: String,
    val fileName: String,
    val displayTitle: String,
    val fileSize: Long = -1L,
    val knownLastModified: Long = 0L,
    val targetCategoryIds: List<Long> = emptyList(),
    val isReference: Boolean = true,
)

/**
 * 双向云端传输任务生命周期状态。
 */
@Serializable
enum class CloudTransferStatus {
    Queued,
    Downloading,
    Uploading,
    Importing,
    Paused,
    Completed,
    Failed,
    Cancelled;

    val isRunning: Boolean
        get() = this == Queued || this == Downloading || this == Uploading || this == Importing

    val isUnfinished: Boolean
        get() = isRunning || this == Paused

    val isTerminal: Boolean
        get() = this == Completed || this == Failed || this == Cancelled
}

/**
 * 单条云端下载或上传任务的实时快照。
 */
@Serializable
data class CloudTransferTask(
    val taskId: String,
    val direction: CloudTransferDirection = CloudTransferDirection.Download,
    val fileName: String,
    val displayTitle: String,
    val serviceType: CloudServiceType? = null,
    val source: CloudImportSource? = null,
    val extensionDownload: ExtensionDownloadSpec? = null,
    val uploadDestination: CloudUploadDestination? = null,
    val bookId: Long? = null,
    val localFileUri: String? = null,
    val knownLastModified: Long = 0L,
    val isReference: Boolean = true,
    val targetCategoryIds: List<Long> = emptyList(),
    val totalBytes: Long = -1L,
    val transferredBytes: Long = 0L,
    val totalUnits: Int = -1,
    val completedUnits: Int = 0,
    val status: CloudTransferStatus = CloudTransferStatus.Queued,
    val errorMessage: String? = null,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
) {
    val isUnitProgress: Boolean
        get() = totalUnits > 0

    val progress: Float?
        get() = when (status) {
            CloudTransferStatus.Completed -> 1f
            CloudTransferStatus.Importing -> if (direction == CloudTransferDirection.LocalImport) null else 1f
            CloudTransferStatus.Downloading,
            CloudTransferStatus.Uploading -> {
                when {
                    totalUnits > 0 -> (completedUnits.toFloat() / totalUnits.toFloat()).coerceIn(0f, 1f)
                    totalBytes > 0L -> (transferredBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                    else -> null
                }
            }
            CloudTransferStatus.Paused -> {
                when {
                    direction == CloudTransferDirection.LocalImport -> 0f
                    totalUnits > 0 -> (completedUnits.toFloat() / totalUnits.toFloat()).coerceIn(0f, 1f)
                    totalBytes > 0L -> (transferredBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                    else -> null
                }
            }
            CloudTransferStatus.Queued,
            CloudTransferStatus.Failed,
            CloudTransferStatus.Cancelled -> null
        }

    val remoteDisplayPath: String?
        get() = source?.displayPath
            ?: extensionDownload?.remoteUrl
            ?: uploadDestination?.resolveDisplayPath(fileName)
}

enum class CloudTopBarIndicatorState {
    Hidden,
    Downloading,
    Uploading,
    Importing,
    Bidirectional,
    Paused,
    Completed,
    CompletedWithErrors,
}

/**
 * 应用级双向云端传输队列全局只读快照。
 */
data class CloudTransferSnapshot(
    val tasks: List<CloudTransferTask> = emptyList(),
    val activeBatchTaskIds: Set<String> = emptySet(),
    val batchCompletionToken: Long = 0L,
    val acknowledgedCompletionToken: Long = 0L,
    val hasUnacknowledgedErrors: Boolean = false,
) {
    val runningTasks: List<CloudTransferTask>
        get() = tasks.filter { it.status.isRunning }

    val pausedTasks: List<CloudTransferTask>
        get() = tasks.filter { it.status == CloudTransferStatus.Paused }

    val failedTasks: List<CloudTransferTask>
        get() = tasks.filter { it.status == CloudTransferStatus.Failed }

    val completedTasks: List<CloudTransferTask>
        get() = tasks.filter { it.status == CloudTransferStatus.Completed }

    val cancelledTasks: List<CloudTransferTask>
        get() = tasks.filter { it.status == CloudTransferStatus.Cancelled }

    val downloadTasks: List<CloudTransferTask>
        get() = tasks.filter { it.direction == CloudTransferDirection.Download }

    val uploadTasks: List<CloudTransferTask>
        get() = tasks.filter { it.direction == CloudTransferDirection.Upload }

    val localImportTasks: List<CloudTransferTask>
        get() = tasks.filter { it.direction == CloudTransferDirection.LocalImport }

    val isAnyRunning: Boolean
        get() = runningTasks.isNotEmpty()

    val isAnyPaused: Boolean
        get() = pausedTasks.isNotEmpty()

    val isForegroundServiceActive: Boolean
        get() = isAnyRunning

    val hasRunningDownloads: Boolean
        get() = runningTasks.any { it.direction == CloudTransferDirection.Download }

    val hasRunningUploads: Boolean
        get() = runningTasks.any { it.direction == CloudTransferDirection.Upload }

    val hasRunningLocalImports: Boolean
        get() = runningTasks.any { it.direction == CloudTransferDirection.LocalImport }

    val activeBatchTasks: List<CloudTransferTask>
        get() = if (activeBatchTaskIds.isEmpty()) {
            tasks.filter { it.status.isUnfinished }
        } else {
            tasks.filter { it.taskId in activeBatchTaskIds }
        }

    val batchTotalBytes: Long
        get() {
            val batch = activeBatchTasks.filter { it.status != CloudTransferStatus.Cancelled }
            if (batch.isEmpty() || batch.any { it.totalBytes <= 0L }) return -1L
            return batch.sumOf { it.totalBytes }
        }

    val batchTransferredBytes: Long
        get() {
            val batch = activeBatchTasks.filter { it.status != CloudTransferStatus.Cancelled }
            if (batch.isEmpty()) return 0L
            return batch.sumOf { task ->
                when (task.status) {
                    CloudTransferStatus.Completed -> task.totalBytes.coerceAtLeast(task.transferredBytes)
                    CloudTransferStatus.Importing -> if (task.direction == CloudTransferDirection.LocalImport) {
                        0L
                    } else {
                        task.totalBytes.coerceAtLeast(task.transferredBytes)
                    }
                    else -> task.transferredBytes.coerceAtLeast(0L)
                }
            }
        }

    /**
     * 当前批次整体进度（0f..1f），与 [batchTransferredBytes] / [batchTotalBytes] 严格对齐；
     * 若无确定字节且全为连接/未知长度态（或纯本地导入尚未完成首本）则返回 null 触发不确定动画。
     */
    val overallProgress: Float?
        get() {
            val batch = activeBatchTasks.filter { it.status != CloudTransferStatus.Cancelled }
            if (batch.isEmpty()) return null
            if (batch.all { it.totalBytes > 0L && !it.isUnitProgress }) {
                val total = batch.sumOf { it.totalBytes }.coerceAtLeast(1L)
                val done = batch.sumOf { task ->
                    when (task.status) {
                        CloudTransferStatus.Completed -> task.totalBytes
                        CloudTransferStatus.Importing -> if (task.direction == CloudTransferDirection.LocalImport) {
                            0L
                        } else {
                            task.totalBytes
                        }
                        else -> task.transferredBytes.coerceIn(0L, task.totalBytes)
                    }
                }
                if (done == 0L && isAnyRunning && batch.all { it.direction == CloudTransferDirection.LocalImport }) {
                    return null
                }
                return (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            }
            val hasDeterminateSignal = batch.any {
                it.status == CloudTransferStatus.Completed ||
                    (it.status == CloudTransferStatus.Importing && it.direction != CloudTransferDirection.LocalImport) ||
                    (it.direction != CloudTransferDirection.LocalImport && it.progress != null)
            }
            if (!hasDeterminateSignal) return null
            val sum = batch.sumOf { task ->
                when (task.status) {
                    CloudTransferStatus.Completed -> 1.0
                    CloudTransferStatus.Importing -> if (task.direction == CloudTransferDirection.LocalImport) 0.0 else 1.0
                    CloudTransferStatus.Downloading,
                    CloudTransferStatus.Uploading,
                    CloudTransferStatus.Paused -> (task.progress ?: 0f).toDouble()
                    CloudTransferStatus.Failed -> {
                        when {
                            task.totalUnits > 0 ->
                                (task.completedUnits.toDouble() / task.totalUnits.toDouble()).coerceIn(0.0, 1.0)
                            task.totalBytes > 0L ->
                                (task.transferredBytes.toDouble() / task.totalBytes.toDouble()).coerceIn(0.0, 1.0)
                            else -> 0.0
                        }
                    }
                    CloudTransferStatus.Queued,
                    CloudTransferStatus.Cancelled -> 0.0
                }
            }
            return (sum / batch.size.toDouble()).toFloat().coerceIn(0f, 1f)
        }

    val indicatorState: CloudTopBarIndicatorState
        get() = when {
            isAnyRunning -> when {
                hasRunningUploads && (hasRunningDownloads || hasRunningLocalImports) ->
                    CloudTopBarIndicatorState.Bidirectional
                hasRunningUploads -> CloudTopBarIndicatorState.Uploading
                hasRunningDownloads -> CloudTopBarIndicatorState.Downloading
                else -> CloudTopBarIndicatorState.Importing
            }
            isAnyPaused -> CloudTopBarIndicatorState.Paused
            hasUnacknowledgedErrors && failedTasks.isNotEmpty() -> CloudTopBarIndicatorState.CompletedWithErrors
            batchCompletionToken > acknowledgedCompletionToken -> CloudTopBarIndicatorState.Completed
            else -> CloudTopBarIndicatorState.Hidden
        }

    /**
     * 提取当前处于排队或上传中状态的本地书籍上传进度映射（`null` 表示不确定进度）。
     */
    fun activeUploadProgressByBookId(): Map<Long, Float?> {
        if (tasks.isEmpty()) return emptyMap()
        val result = HashMap<Long, Float?>()
        for (task in tasks) {
            val isActiveUpload = task.direction == CloudTransferDirection.Upload &&
                (task.status == CloudTransferStatus.Queued || task.status == CloudTransferStatus.Uploading)
            val bookId = if (isActiveUpload) task.bookId else null
            if (bookId != null) {
                val existing = result[bookId]
                val candidate = if (task.status == CloudTransferStatus.Uploading) task.progress else null
                if (!result.containsKey(bookId) || (existing == null && candidate != null)) {
                    result[bookId] = candidate
                }
            }
        }
        return result
    }
}
