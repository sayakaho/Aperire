package com.dollchestra.aperire.data.remote

import android.content.Context
import android.net.Uri
import android.util.Log
import com.dollchestra.aperire.data.preferences.GoogleAccountStore
import com.dollchestra.aperire.data.preferences.WebDavConfigStore
import com.dollchestra.aperire.data.remote.google.GoogleAuthManager
import com.dollchestra.aperire.data.remote.google.GoogleDriveClient
import com.dollchestra.aperire.data.remote.webdav.WebDavClient
import com.dollchestra.aperire.data.repository.BookLibraryService
import com.dollchestra.aperire.data.repository.CategoryRepository
import com.dollchestra.aperire.domain.library.CloudDownloadRequest
import com.dollchestra.aperire.domain.library.CloudDownloadStatus
import com.dollchestra.aperire.domain.library.CloudDownloadTask
import com.dollchestra.aperire.domain.library.CloudTransferSnapshot
import com.dollchestra.aperire.domain.system.CloudServiceType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.UUID

/**
 * 应用级云端书籍下载与入库队列调度中枢。
 *
 * 限制 2 路并发流式下载，单本下载完成后立即移交 [BookLibraryService] 解析入沙盒并绑定目标分类，
 * 支持单任务/全局暂停（保留 `filesDir` 下的 `.part` 断点文件）、恢复续传、取消（清理残留文件）与失败重试；
 * 队列状态通过 [CloudImportQueueStore] 原子落盘，进程重启后中断任务自动收敛为暂停态并按磁盘字节校准进度，
 * 并在存在活跃传输任务时联动 [CloudImportForegroundService] 保持后台运行。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CloudImportTransferManager(
    context: Context,
    private val bookLibraryService: BookLibraryService,
    private val categoryRepository: CategoryRepository,
    private val webDavConfigStore: WebDavConfigStore,
    private val googleAccountStore: GoogleAccountStore,
    private val googleAuthManager: GoogleAuthManager,
    private val webDavClient: WebDavClient = WebDavClient(),
    private val googleDriveClient: GoogleDriveClient = GoogleDriveClient(),
    private val queueStore: CloudImportQueueStore = CloudImportQueueStore(context),
    private val onForegroundNeededChanged: (Boolean) -> Unit = { needed ->
        if (needed) CloudImportForegroundService.start(context)
    },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    companion object {
        private const val TAG = "CloudImportTransferMgr"
        private const val MAX_CONCURRENT_DOWNLOADS = 2
        private const val LEGACY_CACHE_DIR = "cloud_imports"
        private const val PROGRESS_PERSIST_INTERVAL_MS = 800L
    }

    private enum class PersistMode {
        None,
        Throttled,
        Immediate,
    }

    private val appContext = context.applicationContext
    private val persistDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val downloadSemaphore = Semaphore(MAX_CONCURRENT_DOWNLOADS)
    private val stateLock = Any()

    private val tasksById = LinkedHashMap<String, CloudDownloadTask>()
    private val activeJobs = HashMap<String, Job>()
    private val pausedTaskIds = HashSet<String>()
    private val activeBatchTaskIds = LinkedHashSet<String>()
    private var batchCompletionToken = 0L
    private var acknowledgedCompletionToken = 0L
    private var hasUnacknowledgedErrors = false
    private var lastForegroundNeeded = false
    private var lastProgressPersistMillis = 0L

    private val _snapshot = MutableStateFlow(CloudTransferSnapshot())
    val snapshot: StateFlow<CloudTransferSnapshot> = _snapshot.asStateFlow()

    init {
        scope.launch(persistDispatcher) {
            restorePersistedState()
        }
    }

    private fun restorePersistedState() {
        runCatching { File(appContext.cacheDir, LEGACY_CACHE_DIR).deleteRecursively() }
        val loaded = queueStore.load()
        val reconciled = queueStore.reconcileForColdStart(loaded)
        if (reconciled.tasks.isEmpty()) return

        var shouldResave = reconciled != loaded
        synchronized(stateLock) {
            // 若在恢复完成前已有新任务入队，将历史任务置于既有新任务之前，绝不覆盖新任务
            val preExisting = LinkedHashMap(tasksById)
            tasksById.clear()
            for (task in reconciled.tasks) {
                if (task.taskId !in preExisting) {
                    tasksById[task.taskId] = task
                    if (task.status == CloudDownloadStatus.Paused) {
                        pausedTaskIds.add(task.taskId)
                    }
                }
            }
            for ((id, task) in preExisting) {
                tasksById[id] = task
            }
            if (activeBatchTaskIds.isEmpty()) {
                activeBatchTaskIds.addAll(reconciled.activeBatchTaskIds)
            }
            if (reconciled.hasUnacknowledgedErrors) {
                hasUnacknowledgedErrors = true
            }
            publishLocked(if (shouldResave) PersistMode.Immediate else PersistMode.None)
        }
    }

    fun enqueue(requests: List<CloudDownloadRequest>) {
        if (requests.isEmpty()) return
        val toLaunch = mutableListOf<String>()
        val now = System.currentTimeMillis()

        synchronized(stateLock) {
            val hadUnfinished = tasksById.values.any { it.status.isUnfinished }
            if (!hadUnfinished) {
                activeBatchTaskIds.clear()
                acknowledgedCompletionToken = batchCompletionToken
            }

            for (request in requests) {
                val existingUnfinished = tasksById.values.firstOrNull {
                    it.source.canonicalUri == request.source.canonicalUri && it.status.isUnfinished
                }
                if (existingUnfinished != null) {
                    if (existingUnfinished.status == CloudDownloadStatus.Paused) {
                        pausedTaskIds.remove(existingUnfinished.taskId)
                        tasksById[existingUnfinished.taskId] = existingUnfinished.copy(
                            status = CloudDownloadStatus.Queued,
                            targetCategoryIds = request.targetCategoryIds.distinct(),
                            errorMessage = null,
                            updatedAtMillis = now
                        )
                        activeBatchTaskIds.add(existingUnfinished.taskId)
                        toLaunch.add(existingUnfinished.taskId)
                    }
                    continue
                }

                // 若队列中已有同源的失败/取消历史记录，原地重置复用该任务，避免下载页产生同名重复条目
                val existingRetryable = tasksById.values.lastOrNull {
                    it.source.canonicalUri == request.source.canonicalUri &&
                        (it.status == CloudDownloadStatus.Failed || it.status == CloudDownloadStatus.Cancelled)
                }
                if (existingRetryable != null) {
                    pausedTaskIds.remove(existingRetryable.taskId)
                    val partFile = partFileFor(existingRetryable.taskId)
                    val diskBytes = if (partFile.isFile) partFile.length().coerceAtLeast(0L) else 0L
                    tasksById[existingRetryable.taskId] = existingRetryable.copy(
                        totalBytes = request.fileSize.takeIf { it > 0L } ?: existingRetryable.totalBytes,
                        downloadedBytes = diskBytes,
                        status = CloudDownloadStatus.Queued,
                        targetCategoryIds = request.targetCategoryIds.distinct(),
                        errorMessage = null,
                        updatedAtMillis = now
                    )
                    activeBatchTaskIds.add(existingRetryable.taskId)
                    toLaunch.add(existingRetryable.taskId)
                    if (tasksById.values.none { it.status == CloudDownloadStatus.Failed }) {
                        hasUnacknowledgedErrors = false
                    }
                    continue
                }

                val taskId = UUID.randomUUID().toString()
                val task = CloudDownloadTask(
                    taskId = taskId,
                    fileName = request.fileName,
                    displayTitle = request.displayTitle.ifBlank { request.fileName.substringBeforeLast('.', request.fileName) },
                    source = request.source,
                    totalBytes = request.fileSize.takeIf { it > 0L } ?: -1L,
                    downloadedBytes = 0L,
                    status = CloudDownloadStatus.Queued,
                    targetCategoryIds = request.targetCategoryIds.distinct(),
                    createdAtMillis = now,
                    updatedAtMillis = now,
                )
                tasksById[taskId] = task
                activeBatchTaskIds.add(taskId)
                toLaunch.add(taskId)
            }
            publishLocked()
        }

        toLaunch.forEach(::launchTaskWorker)
    }

    fun pauseTask(taskId: String) {
        val jobToCancel: Job?
        synchronized(stateLock) {
            val current = tasksById[taskId] ?: return
            if (current.status != CloudDownloadStatus.Queued && current.status != CloudDownloadStatus.Downloading) {
                return
            }
            pausedTaskIds.add(taskId)
            tasksById[taskId] = current.copy(
                status = CloudDownloadStatus.Paused,
                updatedAtMillis = System.currentTimeMillis()
            )
            jobToCancel = activeJobs.remove(taskId)
            publishLocked()
        }
        jobToCancel?.cancel()
    }

    fun pauseAll() {
        val jobsToCancel = mutableListOf<Job>()
        val now = System.currentTimeMillis()
        synchronized(stateLock) {
            for ((taskId, task) in tasksById) {
                if (task.status == CloudDownloadStatus.Queued || task.status == CloudDownloadStatus.Downloading) {
                    pausedTaskIds.add(taskId)
                    tasksById[taskId] = task.copy(
                        status = CloudDownloadStatus.Paused,
                        updatedAtMillis = now
                    )
                    activeJobs.remove(taskId)?.let(jobsToCancel::add)
                }
            }
            publishLocked()
        }
        jobsToCancel.forEach { it.cancel() }
    }

    fun resumeTask(taskId: String) {
        val shouldLaunch = synchronized(stateLock) {
            val current = tasksById[taskId] ?: return
            if (current.status != CloudDownloadStatus.Paused) return
            pausedTaskIds.remove(taskId)
            tasksById[taskId] = current.copy(
                status = CloudDownloadStatus.Queued,
                errorMessage = null,
                updatedAtMillis = System.currentTimeMillis()
            )
            activeBatchTaskIds.add(taskId)
            publishLocked()
            true
        }
        if (shouldLaunch) launchTaskWorker(taskId)
    }

    fun resumeAll() {
        val toLaunch = mutableListOf<String>()
        val now = System.currentTimeMillis()
        synchronized(stateLock) {
            for ((taskId, task) in tasksById) {
                if (task.status == CloudDownloadStatus.Paused) {
                    pausedTaskIds.remove(taskId)
                    tasksById[taskId] = task.copy(
                        status = CloudDownloadStatus.Queued,
                        errorMessage = null,
                        updatedAtMillis = now
                    )
                    activeBatchTaskIds.add(taskId)
                    toLaunch.add(taskId)
                }
            }
            publishLocked()
        }
        toLaunch.forEach(::launchTaskWorker)
    }

    fun cancelTask(taskId: String) {
        val jobToCancel: Job?
        synchronized(stateLock) {
            val current = tasksById[taskId] ?: return
            if (!current.status.isUnfinished) return
            pausedTaskIds.remove(taskId)
            tasksById[taskId] = current.copy(
                status = CloudDownloadStatus.Cancelled,
                errorMessage = null,
                updatedAtMillis = System.currentTimeMillis()
            )
            jobToCancel = activeJobs.remove(taskId)
            reconcileBatchCompletionLocked()
            publishLocked()
        }
        jobToCancel?.cancel()
        partFileFor(taskId).delete()
    }

    fun cancelAllActive() {
        val jobsToCancel = mutableListOf<Job>()
        val cancelledIds = mutableListOf<String>()
        val now = System.currentTimeMillis()
        synchronized(stateLock) {
            for ((taskId, task) in tasksById) {
                if (task.status.isUnfinished) {
                    pausedTaskIds.remove(taskId)
                    tasksById[taskId] = task.copy(
                        status = CloudDownloadStatus.Cancelled,
                        errorMessage = null,
                        updatedAtMillis = now
                    )
                    activeJobs.remove(taskId)?.let(jobsToCancel::add)
                    cancelledIds.add(taskId)
                }
            }
            reconcileBatchCompletionLocked()
            publishLocked()
        }
        jobsToCancel.forEach { it.cancel() }
        cancelledIds.forEach { partFileFor(it).delete() }
    }

    fun retryTask(taskId: String) {
        val shouldLaunch = synchronized(stateLock) {
            val current = tasksById[taskId] ?: return
            if (current.status != CloudDownloadStatus.Failed && current.status != CloudDownloadStatus.Cancelled) {
                return
            }
            val hadUnfinished = tasksById.values.any { it.status.isUnfinished }
            if (!hadUnfinished) {
                activeBatchTaskIds.clear()
                acknowledgedCompletionToken = batchCompletionToken
            }
            pausedTaskIds.remove(taskId)
            tasksById[taskId] = current.copy(
                status = CloudDownloadStatus.Queued,
                errorMessage = null,
                updatedAtMillis = System.currentTimeMillis()
            )
            activeBatchTaskIds.add(taskId)
            if (tasksById.values.none { it.status == CloudDownloadStatus.Failed }) {
                hasUnacknowledgedErrors = false
            }
            publishLocked()
            true
        }
        if (shouldLaunch) launchTaskWorker(taskId)
    }

    fun retryAllFailed() {
        val toLaunch = mutableListOf<String>()
        val now = System.currentTimeMillis()
        synchronized(stateLock) {
            val hadUnfinished = tasksById.values.any { it.status.isUnfinished }
            if (!hadUnfinished) {
                activeBatchTaskIds.clear()
                acknowledgedCompletionToken = batchCompletionToken
            }
            for ((taskId, task) in tasksById) {
                if (task.status == CloudDownloadStatus.Failed) {
                    pausedTaskIds.remove(taskId)
                    tasksById[taskId] = task.copy(
                        status = CloudDownloadStatus.Queued,
                        errorMessage = null,
                        updatedAtMillis = now
                    )
                    activeBatchTaskIds.add(taskId)
                    toLaunch.add(taskId)
                }
            }
            hasUnacknowledgedErrors = false
            publishLocked()
        }
        toLaunch.forEach(::launchTaskWorker)
    }

    fun removeTask(taskId: String) {
        synchronized(stateLock) {
            val current = tasksById[taskId] ?: return
            if (current.status.isUnfinished) return
            tasksById.remove(taskId)
            activeBatchTaskIds.remove(taskId)
            if (tasksById.values.none { it.status == CloudDownloadStatus.Failed }) {
                hasUnacknowledgedErrors = false
            }
            if (activeBatchTaskIds.none { tasksById[it]?.status == CloudDownloadStatus.Completed }) {
                acknowledgedCompletionToken = batchCompletionToken
            }
            publishLocked()
        }
        partFileFor(taskId).delete()
    }

    fun clearCompleted() {
        val removedIds = mutableListOf<String>()
        synchronized(stateLock) {
            val iterator = tasksById.entries.iterator()
            while (iterator.hasNext()) {
                val (id, task) = iterator.next()
                if (task.status == CloudDownloadStatus.Completed || task.status == CloudDownloadStatus.Cancelled) {
                    iterator.remove()
                    activeBatchTaskIds.remove(id)
                    removedIds.add(id)
                }
            }
            acknowledgedCompletionToken = batchCompletionToken
            publishLocked()
        }
        removedIds.forEach { partFileFor(it).delete() }
    }

    fun clearFailed() {
        val removedIds = mutableListOf<String>()
        synchronized(stateLock) {
            val iterator = tasksById.entries.iterator()
            while (iterator.hasNext()) {
                val (id, task) = iterator.next()
                if (task.status == CloudDownloadStatus.Failed) {
                    iterator.remove()
                    activeBatchTaskIds.remove(id)
                    removedIds.add(id)
                }
            }
            hasUnacknowledgedErrors = false
            publishLocked()
        }
        removedIds.forEach { partFileFor(it).delete() }
    }

    fun acknowledgeErrors() {
        synchronized(stateLock) {
            if (!hasUnacknowledgedErrors) return
            hasUnacknowledgedErrors = false
            publishLocked()
        }
    }

    fun acknowledgeCompletion(token: Long) {
        synchronized(stateLock) {
            val target = token.coerceAtMost(batchCompletionToken)
            if (target <= acknowledgedCompletionToken) return
            acknowledgedCompletionToken = target
            publishLocked(PersistMode.None)
        }
    }

    private fun launchTaskWorker(taskId: String) {
        val job = scope.launch {
            executeTask(taskId)
        }
        synchronized(stateLock) {
            val task = tasksById[taskId]
            if (task != null && task.status.isRunning) {
                activeJobs[taskId] = job
            } else {
                job.cancel()
            }
        }
    }

    private suspend fun executeTask(taskId: String) {
        val partFile = partFileFor(taskId)
        try {
            downloadSemaphore.withPermit {
                val task = synchronized(stateLock) {
                    val current = tasksById[taskId] ?: return@withPermit
                    if (current.status != CloudDownloadStatus.Queued) return@withPermit
                    val updated = current.copy(
                        status = CloudDownloadStatus.Downloading,
                        updatedAtMillis = System.currentTimeMillis()
                    )
                    tasksById[taskId] = updated
                    publishLocked()
                    updated
                }

                val alreadyDownloaded = task.totalBytes > 0L &&
                    partFile.isFile &&
                    partFile.length() == task.totalBytes
                if (!alreadyDownloaded) {
                    val downloadResult = performDownload(task, partFile) { downloaded, total ->
                        updateProgress(taskId, downloaded, total)
                    }

                    if (downloadResult.isFailure) {
                        val error = downloadResult.exceptionOrNull()
                        if (error is CancellationException) throw error
                        markTaskFailed(taskId, error?.message ?: "Download failed")
                        return@withPermit
                    }
                }
            }

            // 下载完成，立即切入本地解析入库阶段
            val importTask = synchronized(stateLock) {
                val current = tasksById[taskId] ?: return
                if (current.status != CloudDownloadStatus.Downloading) return
                val updated = current.copy(
                    status = CloudDownloadStatus.Importing,
                    downloadedBytes = current.totalBytes.coerceAtLeast(current.downloadedBytes),
                    updatedAtMillis = System.currentTimeMillis()
                )
                tasksById[taskId] = updated
                publishLocked()
                updated
            }

            val bookId = try {
                val importedId = bookLibraryService.importBook(
                    uri = Uri.fromFile(partFile),
                    displayName = importTask.fileName,
                    sourceUri = importTask.source.canonicalUri,
                    sourceDisplayPath = importTask.source.displayPath,
                    isReference = false
                )
                if (importTask.targetCategoryIds.isNotEmpty()) {
                    categoryRepository.setBookCategories(importedId, importTask.targetCategoryIds)
                }
                importedId
            } finally {
                partFile.delete()
            }

            synchronized(stateLock) {
                val current = tasksById[taskId] ?: return
                tasksById[taskId] = current.copy(
                    status = CloudDownloadStatus.Completed,
                    importedBookId = bookId,
                    downloadedBytes = current.totalBytes.coerceAtLeast(current.downloadedBytes),
                    errorMessage = null,
                    updatedAtMillis = System.currentTimeMillis()
                )
                activeJobs.remove(taskId)
                reconcileBatchCompletionLocked()
                publishLocked()
            }
        } catch (ce: CancellationException) {
            val isPaused = synchronized(stateLock) {
                activeJobs.remove(taskId)
                val paused = taskId in pausedTaskIds
                if (!paused) {
                    val current = tasksById[taskId]
                    if (current != null && current.status.isRunning) {
                        tasksById[taskId] = current.copy(
                            status = CloudDownloadStatus.Cancelled,
                            updatedAtMillis = System.currentTimeMillis()
                        )
                    }
                    reconcileBatchCompletionLocked()
                }
                publishLocked()
                paused
            }
            if (!isPaused) {
                partFile.delete()
            }
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Cloud book import failed for task $taskId", e)
            partFile.delete()
            markTaskFailed(taskId, e.message ?: e.javaClass.simpleName)
        }
    }

    private suspend fun performDownload(
        task: CloudDownloadTask,
        partFile: File,
        onProgress: (Long, Long) -> Unit,
    ): Result<Unit> = when (task.source.serviceType) {
        CloudServiceType.WebDAV -> {
            val config = webDavConfigStore.configFlow.first()
            if (!config.isValid) {
                Result.failure(RemoteBodyException("WebDAV is not configured"))
            } else {
                webDavClient.downloadAbsoluteFileWithProgress(
                    config = config,
                    pathFromBase = task.source.remoteIdOrPath,
                    targetFile = partFile,
                    resumeFromExisting = true,
                    deletePartialOnCancel = false,
                    onProgress = onProgress
                )
            }
        }
        CloudServiceType.GoogleDrive -> {
            val profile = googleAccountStore.profileFlow.first()
            if (!profile.isConfigured) {
                Result.failure(RemoteBodyException("Google account is not connected"))
            } else {
                val tokenResult = googleAuthManager.getDriveReadOnlyAccessToken(profile.email)
                if (tokenResult.isFailure) {
                    Result.failure(requireNotNull(tokenResult.exceptionOrNull()))
                } else {
                    googleDriveClient.downloadDriveFileWithProgress(
                        accessToken = tokenResult.getOrThrow(),
                        fileId = task.source.remoteIdOrPath,
                        targetFile = partFile,
                        resumeFromExisting = true,
                        deletePartialOnCancel = false,
                        onProgress = onProgress
                    )
                }
            }
        }
    }

    private fun updateProgress(taskId: String, downloadedBytes: Long, totalBytes: Long) {
        synchronized(stateLock) {
            val current = tasksById[taskId] ?: return
            if (current.status != CloudDownloadStatus.Downloading) return
            val resolvedTotal = if (totalBytes > 0L) totalBytes else current.totalBytes
            if (current.downloadedBytes == downloadedBytes && current.totalBytes == resolvedTotal) return
            tasksById[taskId] = current.copy(
                downloadedBytes = downloadedBytes,
                totalBytes = resolvedTotal,
                updatedAtMillis = System.currentTimeMillis()
            )
            publishLocked(PersistMode.Throttled)
        }
    }

    private fun markTaskFailed(taskId: String, message: String) {
        synchronized(stateLock) {
            val current = tasksById[taskId] ?: return
            activeJobs.remove(taskId)
            pausedTaskIds.remove(taskId)
            tasksById[taskId] = current.copy(
                status = CloudDownloadStatus.Failed,
                errorMessage = message,
                updatedAtMillis = System.currentTimeMillis()
            )
            hasUnacknowledgedErrors = true
            reconcileBatchCompletionLocked()
            publishLocked()
        }
    }

    private fun reconcileBatchCompletionLocked() {
        val anyUnfinished = tasksById.values.any { it.status.isUnfinished }
        if (anyUnfinished) return

        val batch = activeBatchTaskIds.mapNotNull { tasksById[it] }
        val hasFailed = batch.any { it.status == CloudDownloadStatus.Failed }
        val hasCompleted = batch.any { it.status == CloudDownloadStatus.Completed }

        if (hasFailed) {
            hasUnacknowledgedErrors = true
        } else if (hasCompleted) {
            batchCompletionToken += 1L
        } else {
            activeBatchTaskIds.clear()
        }
    }

    private fun publishLocked(persistMode: PersistMode = PersistMode.Immediate) {
        val orderedTasks = tasksById.values.toList().asReversed()
        val nextSnapshot = CloudTransferSnapshot(
            tasks = orderedTasks,
            activeBatchTaskIds = activeBatchTaskIds.toSet(),
            batchCompletionToken = batchCompletionToken,
            acknowledgedCompletionToken = acknowledgedCompletionToken,
            hasUnacknowledgedErrors = hasUnacknowledgedErrors,
        )
        _snapshot.value = nextSnapshot

        val shouldPersist = when (persistMode) {
            PersistMode.None -> false
            PersistMode.Immediate -> true
            PersistMode.Throttled -> {
                val now = System.currentTimeMillis()
                if (now - lastProgressPersistMillis >= PROGRESS_PERSIST_INTERVAL_MS) {
                    lastProgressPersistMillis = now
                    true
                } else {
                    false
                }
            }
        }
        if (shouldPersist) {
            if (persistMode == PersistMode.Immediate) {
                lastProgressPersistMillis = System.currentTimeMillis()
            }
            val persistedState = PersistedCloudQueueState(
                tasks = tasksById.values.toList(),
                activeBatchTaskIds = activeBatchTaskIds.toList(),
                hasUnacknowledgedErrors = hasUnacknowledgedErrors,
            )
            scope.launch(persistDispatcher) {
                queueStore.save(persistedState)
            }
        }

        val fgNeeded = nextSnapshot.isForegroundServiceActive
        if (fgNeeded != lastForegroundNeeded) {
            lastForegroundNeeded = fgNeeded
            runCatching { onForegroundNeededChanged(fgNeeded) }
                .onFailure { Log.w(TAG, "Foreground service notification callback failed", it) }
        }
    }

    private fun partFileFor(taskId: String): File = queueStore.partFileFor(taskId)
}
