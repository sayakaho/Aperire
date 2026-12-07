package com.dollchestra.aperire.data.remote.transfer

import android.content.Context
import android.util.Log
import com.dollchestra.aperire.domain.library.CloudTransferDirection
import com.dollchestra.aperire.domain.library.CloudTransferStatus
import com.dollchestra.aperire.domain.library.CloudTransferTask
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream

@Serializable
internal data class PersistedCloudQueueState(
    val tasks: List<CloudTransferTask> = emptyList(),
    val activeBatchTaskIds: List<String> = emptyList(),
    val hasUnacknowledgedErrors: Boolean = false,
)

/**
 * 双向云端传输队列状态与下载断点分片目录持久化存储。
 *
 * 将队列快照原子落盘至 `filesDir/cloud_transfers/queue_state.json`，
 * 并将未完成下载任务的 `.part` 断点文件独立存放在 `filesDir/cloud_transfers/parts/`，避免被系统缓存回收。
 */
class CloudTransferQueueStore internal constructor(
    private val baseDir: File,
) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, BASE_DIR_NAME))

    companion object {
        private const val TAG = "CloudTransferQueueStore"
        private const val BASE_DIR_NAME = "cloud_transfers"
        private const val PARTS_DIR_NAME = "parts"
        private const val STATE_FILE_NAME = "queue_state.json"
        private const val TEMP_STATE_FILE_NAME = "queue_state.json.tmp"
        internal const val MAX_PERSISTED_TERMINAL_TASKS = 100
    }

    private val ioLock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val partsDir: File
        get() = File(baseDir, PARTS_DIR_NAME)

    private val stateFile: File
        get() = File(baseDir, STATE_FILE_NAME)

    private val tempStateFile: File
        get() = File(baseDir, TEMP_STATE_FILE_NAME)

    fun partFileFor(taskId: String): File = File(partsDir, "$taskId.part")

    internal fun load(): PersistedCloudQueueState = synchronized(ioLock) {
        if (tempStateFile.isFile) {
            tempStateFile.delete()
        }
        val file = stateFile
        if (!file.isFile || file.length() <= 0L) {
            return PersistedCloudQueueState()
        }
        return runCatching {
            val raw = file.readText(Charsets.UTF_8)
            json.decodeFromString<PersistedCloudQueueState>(raw)
        }.onFailure { t ->
            Log.w(TAG, "Failed to parse persisted cloud transfer queue, starting fresh", t)
        }.getOrDefault(PersistedCloudQueueState())
    }

    internal fun save(state: PersistedCloudQueueState) = synchronized(ioLock) {
        val prunedTasks = pruneTerminalTasks(state.tasks)
        val validIds = prunedTasks.mapTo(HashSet(prunedTasks.size)) { it.taskId }
        val normalized = state.copy(
            tasks = prunedTasks,
            activeBatchTaskIds = state.activeBatchTaskIds.filter { it in validIds }
        )

        runCatching {
            baseDir.mkdirs()
            val payload = json.encodeToString(normalized)
            val tmp = tempStateFile
            FileOutputStream(tmp).use { fos ->
                fos.write(payload.toByteArray(Charsets.UTF_8))
                fos.flush()
                runCatching { fos.fd.sync() }
            }
            val target = stateFile
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }.onFailure { t ->
            Log.w(TAG, "Failed to persist cloud transfer queue state", t)
        }
    }

    internal fun cleanupOrphanPartFiles(keepTaskIds: Set<String>) {
        synchronized(ioLock) {
            val dir = partsDir
            if (!dir.isDirectory) return
            dir.listFiles()?.forEach { file ->
                if (file.isFile && file.name.endsWith(".part")) {
                    val id = file.name.removeSuffix(".part")
                    if (id !in keepTaskIds) {
                        file.delete()
                    }
                }
            }
        }
    }

    /**
     * 将持久化快照校准为冷启动可恢复状态：
     * - 进程中断前处于运行态的任务收敛为 [CloudTransferStatus.Paused]；
     * - 下载任务以磁盘真实 `.part` 大小校准已传输字节；上传任务重置已传输字节以便恢复时完整重传。
     */
    internal fun reconcileForColdStart(raw: PersistedCloudQueueState): PersistedCloudQueueState {
        if (raw.tasks.isEmpty()) {
            cleanupOrphanPartFiles(emptySet())
            return PersistedCloudQueueState()
        }

        val reconciledTasks = raw.tasks.map { task ->
            when (task.direction) {
                CloudTransferDirection.Upload,
                CloudTransferDirection.LocalImport -> {
                    when {
                        task.status.isRunning || task.status == CloudTransferStatus.Paused -> {
                            task.copy(
                                status = CloudTransferStatus.Paused,
                                transferredBytes = 0L
                            )
                        }
                        task.status == CloudTransferStatus.Failed -> {
                            task.copy(transferredBytes = 0L)
                        }
                        else -> task
                    }
                }
                CloudTransferDirection.Download -> {
                    val partFile = partFileFor(task.taskId)
                    val diskBytes = if (partFile.isFile) partFile.length().coerceAtLeast(0L) else 0L
                    when {
                        task.status.isRunning || task.status == CloudTransferStatus.Paused -> {
                            val calibratedBytes = if (task.totalBytes > 0L) {
                                diskBytes.coerceAtMost(task.totalBytes)
                            } else {
                                diskBytes
                            }
                            task.copy(
                                status = CloudTransferStatus.Paused,
                                transferredBytes = calibratedBytes
                            )
                        }
                        task.status == CloudTransferStatus.Failed -> {
                            task.copy(transferredBytes = diskBytes)
                        }
                        else -> task
                    }
                }
            }
        }

        val keepPartIds = reconciledTasks
            .asSequence()
            .filter {
                it.direction == CloudTransferDirection.Download &&
                    (it.status == CloudTransferStatus.Paused || it.status == CloudTransferStatus.Failed)
            }
            .map { it.taskId }
            .toSet()
        cleanupOrphanPartFiles(keepPartIds)

        val hasFailed = reconciledTasks.any { it.status == CloudTransferStatus.Failed }
        val validBatchIds = reconciledTasks.mapTo(HashSet(reconciledTasks.size)) { it.taskId }
        val restoredBatchIds = raw.activeBatchTaskIds.filter { it in validBatchIds }.ifEmpty {
            reconciledTasks.filter { it.status == CloudTransferStatus.Paused }.map { it.taskId }
        }

        return PersistedCloudQueueState(
            tasks = reconciledTasks,
            activeBatchTaskIds = restoredBatchIds,
            hasUnacknowledgedErrors = raw.hasUnacknowledgedErrors && hasFailed
        )
    }

    private fun pruneTerminalTasks(tasks: List<CloudTransferTask>): List<CloudTransferTask> {
        val terminalCount = tasks.count {
            it.status == CloudTransferStatus.Completed || it.status == CloudTransferStatus.Cancelled
        }
        if (terminalCount <= MAX_PERSISTED_TERMINAL_TASKS) return tasks
        var toDrop = terminalCount - MAX_PERSISTED_TERMINAL_TASKS
        return tasks.filter { task ->
            val isDroppable = task.status == CloudTransferStatus.Completed ||
                task.status == CloudTransferStatus.Cancelled
            if (isDroppable && toDrop > 0) {
                toDrop -= 1
                false
            } else {
                true
            }
        }
    }
}
