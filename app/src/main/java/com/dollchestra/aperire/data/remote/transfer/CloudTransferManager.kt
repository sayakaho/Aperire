package com.dollchestra.aperire.data.remote.transfer

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.extension.repo.ExtensionDownloadExecutor
import com.dollchestra.aperire.data.preferences.GoogleAccountStore
import com.dollchestra.aperire.data.preferences.OneDriveAccountStore
import com.dollchestra.aperire.data.preferences.S3ConfigStore
import com.dollchestra.aperire.data.preferences.WebDavConfigStore
import com.dollchestra.aperire.data.remote.google.GoogleAuthManager
import com.dollchestra.aperire.data.remote.google.GoogleDriveClient
import com.dollchestra.aperire.data.remote.onedrive.OneDriveAuthManager
import com.dollchestra.aperire.data.remote.onedrive.OneDriveClient
import com.dollchestra.aperire.data.remote.s3.S3Client
import com.dollchestra.aperire.data.remote.webdav.WebDavClient
import com.dollchestra.aperire.data.repository.BookLibraryService
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.CategoryRepository
import com.dollchestra.aperire.data.repository.ImportBookRequest
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.StoragePermissionRevokedException
import com.dollchestra.aperire.domain.extension.ExtensionDownloadRequest
import com.dollchestra.aperire.domain.library.CloudDownloadRequest
import com.dollchestra.aperire.domain.library.CloudImportSource
import com.dollchestra.aperire.domain.library.CloudTransferDirection
import com.dollchestra.aperire.domain.library.CloudTransferSnapshot
import com.dollchestra.aperire.domain.library.CloudTransferStatus
import com.dollchestra.aperire.domain.library.CloudTransferTask
import com.dollchestra.aperire.domain.library.CloudUploadDestination
import com.dollchestra.aperire.domain.library.CloudUploadRequest
import com.dollchestra.aperire.domain.library.LocalImportRequest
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
import com.dollchestra.aperire.data.remote.GoogleAuthResolutionRequiredException
import com.dollchestra.aperire.data.remote.RemoteAuthException
import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.remote.RemoteHttpException

private val ILLEGAL_UPLOAD_FILENAME_CHARS = Regex("""[/\\:*?"<>|\r\n]""")

/**
 * 应用级双向云端书籍传输调度中枢（下载导入与本地书籍上传）。
 *
 * 限制 2 路并发流式传输：
 * - 下载任务支持 `.part` 断点续传，完成后立即移交 [BookLibraryService] 解析入库并绑定分类；
 * - 上传任务直接流式上传至用户选定 WebDAV / Google Drive 目录，完成后调用 [BookRepository.bindCloudSource]
 *   将本地书关联为云盘来源并刷新 [CloudDirectoryScanner] 缓存；
 * - 队列通过 [CloudTransferQueueStore] 原子持久化，并在存在活跃任务时联动 [CloudTransferForegroundService] 保活。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CloudTransferManager(
    context: Context,
    private val bookRepository: BookRepository,
    private val bookLibraryService: BookLibraryService,
    private val categoryRepository: CategoryRepository,
    private val webDavConfigStore: WebDavConfigStore,
    private val googleAccountStore: GoogleAccountStore,
    private val googleAuthManager: GoogleAuthManager,
    private val cloudDirectoryScanner: CloudDirectoryScanner? = null,
    private val webDavClient: WebDavClient = WebDavClient(),
    private val googleDriveClient: GoogleDriveClient = GoogleDriveClient(),
    private val queueStore: CloudTransferQueueStore = CloudTransferQueueStore(context),
    private val onForegroundNeededChanged: (Boolean) -> Unit = { needed ->
        if (needed) CloudTransferForegroundService.start(context)
    },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val oneDriveAccountStore: OneDriveAccountStore? = null,
    private val oneDriveAuthManager: OneDriveAuthManager? = null,
    private val oneDriveClient: OneDriveClient = OneDriveClient(),
    private val s3ConfigStore: S3ConfigStore? = null,
    private val s3Client: S3Client = S3Client(),
    private val extensionDownloadExecutor: ExtensionDownloadExecutor? = null,
) {
    companion object {
        private const val TAG = "CloudTransferManager"
        private const val MAX_CONCURRENT_TRANSFERS = 2
        private const val LOCAL_IMPORT_MICRO_BATCH_SIZE = 16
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
    private val transferSemaphore = Semaphore(MAX_CONCURRENT_TRANSFERS)
    private val stateLock = Any()

    private val tasksById = LinkedHashMap<String, CloudTransferTask>()
    private val activeJobs = HashMap<String, Job>()
    private var localImportDrainJob: Job? = null
    private val pausedTaskIds = HashSet<String>()
    private val activeBatchTaskIds = LinkedHashSet<String>()
    private var batchCompletionToken = 0L
    private var acknowledgedCompletionToken = 0L
    private var hasUnacknowledgedErrors = false
    private var lastForegroundNeeded = false
    private var lastProgressPersistMillis = 0L

    private val _snapshot = MutableStateFlow(CloudTransferSnapshot())
    val snapshot: StateFlow<CloudTransferSnapshot> = _snapshot.asStateFlow()

    private val _pendingGoogleAuthScopes = MutableStateFlow<List<String>?>(null)
    val pendingGoogleAuthScopes: StateFlow<List<String>?> = _pendingGoogleAuthScopes.asStateFlow()

    init {
        scope.launch(persistDispatcher) {
            restorePersistedState()
        }
    }

    fun consumePendingGoogleAuthScopes() {
        _pendingGoogleAuthScopes.value = null
    }

    private fun restorePersistedState() {
        runCatching { File(appContext.cacheDir, LEGACY_CACHE_DIR).deleteRecursively() }
        val loaded = queueStore.load()
        val reconciled = queueStore.reconcileForColdStart(loaded)
        if (reconciled.tasks.isEmpty()) return

        val shouldResave = reconciled != loaded
        synchronized(stateLock) {
            val preExisting = LinkedHashMap(tasksById)
            tasksById.clear()
            for (task in reconciled.tasks) {
                if (task.taskId !in preExisting) {
                    tasksById[task.taskId] = task
                    if (task.status == CloudTransferStatus.Paused) {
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

    fun enqueueExtensionDownload(request: ExtensionDownloadRequest): String {
        val toLaunch: String?
        val resultTaskId: String
        val now = System.currentTimeMillis()
        val canonicalKey = request.spec.canonicalKey

        synchronized(stateLock) {
            resetCompletedBatchIfIdleLocked()

            val existingUnfinished = tasksById.values.firstOrNull {
                it.direction == CloudTransferDirection.Download &&
                    it.extensionDownload?.canonicalKey == canonicalKey &&
                    it.status.isUnfinished
            }
            if (existingUnfinished != null) {
                resultTaskId = existingUnfinished.taskId
                if (existingUnfinished.status == CloudTransferStatus.Paused) {
                    pausedTaskIds.remove(existingUnfinished.taskId)
                    tasksById[existingUnfinished.taskId] = existingUnfinished.copy(
                        status = CloudTransferStatus.Queued,
                        extensionDownload = request.spec,
                        targetCategoryIds = request.targetCategoryIds.distinct(),
                        bookId = request.existingBookId ?: existingUnfinished.bookId,
                        errorMessage = null,
                        updatedAtMillis = now,
                    )
                    activeBatchTaskIds.add(existingUnfinished.taskId)
                    toLaunch = existingUnfinished.taskId
                } else {
                    toLaunch = null
                }
            } else {
                val taskId = UUID.randomUUID().toString()
                val safeTitle = request.displayTitle.trim().ifBlank { request.spec.remoteWorkId }
                val task = CloudTransferTask(
                    taskId = taskId,
                    direction = CloudTransferDirection.Download,
                    fileName = "$safeTitle.epub",
                    displayTitle = safeTitle,
                    extensionDownload = request.spec,
                    bookId = request.existingBookId,
                    targetCategoryIds = request.targetCategoryIds.distinct(),
                    status = CloudTransferStatus.Queued,
                    createdAtMillis = now,
                    updatedAtMillis = now,
                )
                tasksById[taskId] = task
                activeBatchTaskIds.add(taskId)
                resultTaskId = taskId
                toLaunch = taskId
            }

            clearErrorFlagIfNoFailedLocked()
            publishLocked()
        }

        toLaunch?.let(::launchTaskWorker)
        return resultTaskId
    }

    fun enqueueDownloads(requests: List<CloudDownloadRequest>) {
        if (requests.isEmpty()) return
        val toLaunch = mutableListOf<String>()
        val now = System.currentTimeMillis()

        synchronized(stateLock) {
            resetCompletedBatchIfIdleLocked()

            for (request in requests) {
                val existingUnfinished = tasksById.values.firstOrNull {
                    it.direction == CloudTransferDirection.Download &&
                        it.source?.canonicalUri == request.source.canonicalUri &&
                        it.status.isUnfinished
                }
                if (existingUnfinished != null) {
                    if (existingUnfinished.status == CloudTransferStatus.Paused) {
                        pausedTaskIds.remove(existingUnfinished.taskId)
                        tasksById[existingUnfinished.taskId] = existingUnfinished.copy(
                            status = CloudTransferStatus.Queued,
                            targetCategoryIds = request.targetCategoryIds.distinct(),
                            errorMessage = null,
                            updatedAtMillis = now
                        )
                        activeBatchTaskIds.add(existingUnfinished.taskId)
                        toLaunch.add(existingUnfinished.taskId)
                    }
                    continue
                }

                val existingRetryable = tasksById.values.lastOrNull {
                    it.direction == CloudTransferDirection.Download &&
                        it.source?.canonicalUri == request.source.canonicalUri &&
                        (it.status == CloudTransferStatus.Failed || it.status == CloudTransferStatus.Cancelled)
                }
                if (existingRetryable != null) {
                    pausedTaskIds.remove(existingRetryable.taskId)
                    val partFile = partFileFor(existingRetryable.taskId)
                    val diskBytes = if (partFile.isFile) partFile.length().coerceAtLeast(0L) else 0L
                    tasksById[existingRetryable.taskId] = existingRetryable.copy(
                        totalBytes = request.fileSize.takeIf { it > 0L } ?: existingRetryable.totalBytes,
                        transferredBytes = diskBytes,
                        status = CloudTransferStatus.Queued,
                        targetCategoryIds = request.targetCategoryIds.distinct(),
                        errorMessage = null,
                        updatedAtMillis = now
                    )
                    activeBatchTaskIds.add(existingRetryable.taskId)
                    toLaunch.add(existingRetryable.taskId)
                    clearErrorFlagIfNoFailedLocked()
                    continue
                }

                val taskId = UUID.randomUUID().toString()
                val task = CloudTransferTask(
                    taskId = taskId,
                    direction = CloudTransferDirection.Download,
                    fileName = request.fileName,
                    displayTitle = request.displayTitle.ifBlank {
                        request.fileName.substringBeforeLast('.', request.fileName)
                    },
                    serviceType = request.source.serviceType,
                    source = request.source,
                    totalBytes = request.fileSize.takeIf { it > 0L } ?: -1L,
                    transferredBytes = 0L,
                    status = CloudTransferStatus.Queued,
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

    fun enqueueUploads(requests: List<CloudUploadRequest>): Int {
        if (requests.isEmpty()) return 0
        val toLaunch = mutableListOf<String>()
        val now = System.currentTimeMillis()
        var acceptedCount = 0

        synchronized(stateLock) {
            resetCompletedBatchIfIdleLocked()

            for (request in requests) {
                val safeFileName = sanitizeUploadFileName(request.fileName, request.displayTitle)
                val existingUnfinished = tasksById.values.firstOrNull {
                    it.direction == CloudTransferDirection.Upload &&
                        it.bookId == request.bookId &&
                        it.status.isUnfinished
                }
                if (existingUnfinished != null) {
                    if (existingUnfinished.status == CloudTransferStatus.Paused) {
                        pausedTaskIds.remove(existingUnfinished.taskId)
                        tasksById[existingUnfinished.taskId] = existingUnfinished.copy(
                            fileName = safeFileName,
                            displayTitle = request.displayTitle.ifBlank { existingUnfinished.displayTitle },
                            serviceType = request.destination.serviceType,
                            uploadDestination = request.destination,
                            localFileUri = request.localFileUri,
                            totalBytes = request.fileSize.takeIf { it > 0L } ?: existingUnfinished.totalBytes,
                            transferredBytes = 0L,
                            status = CloudTransferStatus.Queued,
                            errorMessage = null,
                            updatedAtMillis = now
                        )
                        activeBatchTaskIds.add(existingUnfinished.taskId)
                        toLaunch.add(existingUnfinished.taskId)
                        acceptedCount += 1
                    }
                    continue
                }

                val existingRetryable = tasksById.values.lastOrNull {
                    it.direction == CloudTransferDirection.Upload &&
                        it.bookId == request.bookId &&
                        (it.status == CloudTransferStatus.Failed || it.status == CloudTransferStatus.Cancelled)
                }
                if (existingRetryable != null) {
                    pausedTaskIds.remove(existingRetryable.taskId)
                    tasksById[existingRetryable.taskId] = existingRetryable.copy(
                        fileName = safeFileName,
                        displayTitle = request.displayTitle.ifBlank { existingRetryable.displayTitle },
                        serviceType = request.destination.serviceType,
                        source = null,
                        uploadDestination = request.destination,
                        localFileUri = request.localFileUri,
                        totalBytes = request.fileSize.takeIf { it > 0L } ?: existingRetryable.totalBytes,
                        transferredBytes = 0L,
                        status = CloudTransferStatus.Queued,
                        errorMessage = null,
                        updatedAtMillis = now
                    )
                    activeBatchTaskIds.add(existingRetryable.taskId)
                    toLaunch.add(existingRetryable.taskId)
                    clearErrorFlagIfNoFailedLocked()
                    acceptedCount += 1
                    continue
                }

                val taskId = UUID.randomUUID().toString()
                val task = CloudTransferTask(
                    taskId = taskId,
                    direction = CloudTransferDirection.Upload,
                    fileName = safeFileName,
                    displayTitle = request.displayTitle.ifBlank {
                        safeFileName.substringBeforeLast('.', safeFileName)
                    },
                    serviceType = request.destination.serviceType,
                    uploadDestination = request.destination,
                    bookId = request.bookId,
                    localFileUri = request.localFileUri,
                    totalBytes = request.fileSize.takeIf { it > 0L } ?: -1L,
                    transferredBytes = 0L,
                    status = CloudTransferStatus.Queued,
                    createdAtMillis = now,
                    updatedAtMillis = now,
                )
                tasksById[taskId] = task
                activeBatchTaskIds.add(taskId)
                toLaunch.add(taskId)
                acceptedCount += 1
            }
            publishLocked()
        }

        toLaunch.forEach(::launchTaskWorker)
        return acceptedCount
    }

    fun enqueueLocalImports(requests: List<LocalImportRequest>): Int {
        if (requests.isEmpty()) return 0
        val now = System.currentTimeMillis()
        var acceptedCount = 0

        synchronized(stateLock) {
            resetCompletedBatchIfIdleLocked()

            for (request in requests) {
                val existingUnfinished = tasksById.values.firstOrNull {
                    it.direction == CloudTransferDirection.LocalImport &&
                        it.localFileUri == request.uriString &&
                        it.status.isUnfinished
                }
                if (existingUnfinished != null && existingUnfinished.status != CloudTransferStatus.Paused) {
                    continue
                }
                val reusable = existingUnfinished ?: tasksById.values.lastOrNull {
                    it.direction == CloudTransferDirection.LocalImport &&
                        it.localFileUri == request.uriString &&
                        (it.status == CloudTransferStatus.Failed || it.status == CloudTransferStatus.Cancelled)
                }
                if (reusable != null) {
                    val wasRetryable = reusable.status != CloudTransferStatus.Paused
                    pausedTaskIds.remove(reusable.taskId)
                    tasksById[reusable.taskId] = reusable.copy(
                        fileName = request.fileName,
                        displayTitle = request.displayTitle.ifBlank { reusable.displayTitle },
                        knownLastModified = request.knownLastModified.takeIf { it > 0L }
                            ?: reusable.knownLastModified,
                        isReference = request.isReference,
                        totalBytes = request.fileSize.takeIf { it > 0L } ?: reusable.totalBytes,
                        transferredBytes = 0L,
                        status = CloudTransferStatus.Queued,
                        targetCategoryIds = request.targetCategoryIds.distinct(),
                        errorMessage = null,
                        updatedAtMillis = now
                    )
                    activeBatchTaskIds.add(reusable.taskId)
                    if (wasRetryable) clearErrorFlagIfNoFailedLocked()
                    acceptedCount += 1
                    continue
                }

                val taskId = UUID.randomUUID().toString()
                val task = CloudTransferTask(
                    taskId = taskId,
                    direction = CloudTransferDirection.LocalImport,
                    fileName = request.fileName,
                    displayTitle = request.displayTitle.ifBlank {
                        request.fileName.substringBeforeLast('.', request.fileName)
                    },
                    serviceType = null,
                    localFileUri = request.uriString,
                    knownLastModified = request.knownLastModified,
                    isReference = request.isReference,
                    totalBytes = request.fileSize.takeIf { it > 0L } ?: -1L,
                    transferredBytes = 0L,
                    status = CloudTransferStatus.Queued,
                    targetCategoryIds = request.targetCategoryIds.distinct(),
                    createdAtMillis = now,
                    updatedAtMillis = now,
                )
                tasksById[taskId] = task
                activeBatchTaskIds.add(taskId)
                acceptedCount += 1
            }
            publishLocked()
        }

        if (acceptedCount > 0) {
            ensureLocalImportDrainRunning()
        }
        return acceptedCount
    }

    fun pauseTask(taskId: String) {
        val jobToCancel: Job?
        synchronized(stateLock) {
            val current = tasksById[taskId] ?: return
            if (current.status != CloudTransferStatus.Queued &&
                current.status != CloudTransferStatus.Downloading &&
                current.status != CloudTransferStatus.Uploading
            ) {
                return
            }
            pausedTaskIds.add(taskId)
            tasksById[taskId] = current.copy(
                status = CloudTransferStatus.Paused,
                transferredBytes = if (current.direction == CloudTransferDirection.Download) {
                    current.transferredBytes
                } else {
                    0L
                },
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
                if (task.status == CloudTransferStatus.Queued ||
                    task.status == CloudTransferStatus.Downloading ||
                    task.status == CloudTransferStatus.Uploading
                ) {
                    pausedTaskIds.add(taskId)
                    tasksById[taskId] = task.copy(
                        status = CloudTransferStatus.Paused,
                        transferredBytes = if (task.direction == CloudTransferDirection.Download) {
                            task.transferredBytes
                        } else {
                            0L
                        },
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
            if (current.status != CloudTransferStatus.Paused) return
            pausedTaskIds.remove(taskId)
            tasksById[taskId] = current.copy(
                status = CloudTransferStatus.Queued,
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
                if (task.status == CloudTransferStatus.Paused) {
                    pausedTaskIds.remove(taskId)
                    tasksById[taskId] = task.copy(
                        status = CloudTransferStatus.Queued,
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
        val shouldDeletePart: Boolean
        synchronized(stateLock) {
            val current = tasksById[taskId] ?: return
            if (!current.status.isUnfinished) return
            pausedTaskIds.remove(taskId)
            shouldDeletePart = current.direction == CloudTransferDirection.Download
            tasksById[taskId] = current.copy(
                status = CloudTransferStatus.Cancelled,
                errorMessage = null,
                updatedAtMillis = System.currentTimeMillis()
            )
            jobToCancel = activeJobs.remove(taskId)
            reconcileBatchCompletionLocked()
            publishLocked()
        }
        jobToCancel?.cancel()
        if (shouldDeletePart) partFileFor(taskId).delete()
    }

    fun cancelAllActive() {
        val jobsToCancel = mutableListOf<Job>()
        val cancelledDownloadIds = mutableListOf<String>()
        val now = System.currentTimeMillis()
        synchronized(stateLock) {
            for ((taskId, task) in tasksById) {
                if (task.status.isUnfinished) {
                    pausedTaskIds.remove(taskId)
                    tasksById[taskId] = task.copy(
                        status = CloudTransferStatus.Cancelled,
                        errorMessage = null,
                        updatedAtMillis = now
                    )
                    activeJobs.remove(taskId)?.let(jobsToCancel::add)
                    if (task.direction == CloudTransferDirection.Download) {
                        cancelledDownloadIds.add(taskId)
                    }
                }
            }
            reconcileBatchCompletionLocked()
            localImportDrainJob?.let {
                jobsToCancel.add(it)
                localImportDrainJob = null
            }
            publishLocked()
        }
        jobsToCancel.forEach { it.cancel() }
        cancelledDownloadIds.forEach { partFileFor(it).delete() }
    }

    fun retryTask(taskId: String) {
        val shouldLaunch = synchronized(stateLock) {
            val current = tasksById[taskId] ?: return
            if (current.status != CloudTransferStatus.Failed && current.status != CloudTransferStatus.Cancelled) {
                return
            }
            resetCompletedBatchIfIdleLocked()
            pausedTaskIds.remove(taskId)
            tasksById[taskId] = current.copy(
                status = CloudTransferStatus.Queued,
                transferredBytes = if (current.direction == CloudTransferDirection.Download) {
                    current.transferredBytes
                } else {
                    0L
                },
                errorMessage = null,
                updatedAtMillis = System.currentTimeMillis()
            )
            activeBatchTaskIds.add(taskId)
            clearErrorFlagIfNoFailedLocked()
            publishLocked()
            true
        }
        if (shouldLaunch) launchTaskWorker(taskId)
    }

    fun retryAllFailed() {
        val toLaunch = mutableListOf<String>()
        val now = System.currentTimeMillis()
        synchronized(stateLock) {
            resetCompletedBatchIfIdleLocked()
            for ((taskId, task) in tasksById) {
                if (task.status == CloudTransferStatus.Failed) {
                    pausedTaskIds.remove(taskId)
                    tasksById[taskId] = task.copy(
                        status = CloudTransferStatus.Queued,
                        transferredBytes = if (task.direction == CloudTransferDirection.Download) {
                            task.transferredBytes
                        } else {
                            0L
                        },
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
        val shouldDeletePart: Boolean
        synchronized(stateLock) {
            val current = tasksById[taskId] ?: return
            if (current.status.isUnfinished) return
            shouldDeletePart = current.direction == CloudTransferDirection.Download
            tasksById.remove(taskId)
            activeBatchTaskIds.remove(taskId)
            clearErrorFlagIfNoFailedLocked()
            if (activeBatchTaskIds.none { tasksById[it]?.status == CloudTransferStatus.Completed }) {
                acknowledgedCompletionToken = batchCompletionToken
            }
            publishLocked()
        }
        if (shouldDeletePart) partFileFor(taskId).delete()
    }

    fun clearCompleted() {
        val removedDownloadIds = mutableListOf<String>()
        synchronized(stateLock) {
            val iterator = tasksById.entries.iterator()
            while (iterator.hasNext()) {
                val (id, task) = iterator.next()
                if (task.status == CloudTransferStatus.Completed || task.status == CloudTransferStatus.Cancelled) {
                    iterator.remove()
                    activeBatchTaskIds.remove(id)
                    if (task.direction == CloudTransferDirection.Download) {
                        removedDownloadIds.add(id)
                    }
                }
            }
            acknowledgedCompletionToken = batchCompletionToken
            publishLocked()
        }
        removedDownloadIds.forEach { partFileFor(it).delete() }
    }

    fun clearFailed() {
        val removedDownloadIds = mutableListOf<String>()
        synchronized(stateLock) {
            val iterator = tasksById.entries.iterator()
            while (iterator.hasNext()) {
                val (id, task) = iterator.next()
                if (task.status == CloudTransferStatus.Failed) {
                    iterator.remove()
                    activeBatchTaskIds.remove(id)
                    if (task.direction == CloudTransferDirection.Download) {
                        removedDownloadIds.add(id)
                    }
                }
            }
            hasUnacknowledgedErrors = false
            publishLocked()
        }
        removedDownloadIds.forEach { partFileFor(it).delete() }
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

    private fun resetCompletedBatchIfIdleLocked() {
        val hadUnfinished = tasksById.values.any { it.status.isUnfinished }
        if (!hadUnfinished) {
            activeBatchTaskIds.clear()
            acknowledgedCompletionToken = batchCompletionToken
        }
    }

    private fun clearErrorFlagIfNoFailedLocked() {
        if (tasksById.values.none { it.status == CloudTransferStatus.Failed }) {
            hasUnacknowledgedErrors = false
        }
    }

    private fun launchTaskWorker(taskId: String) {
        val direction = synchronized(stateLock) { tasksById[taskId]?.direction } ?: return
        if (direction == CloudTransferDirection.LocalImport) {
            ensureLocalImportDrainRunning()
            return
        }
        val job = scope.launch {
            when (direction) {
                CloudTransferDirection.Download -> {
                    val isExtension = synchronized(stateLock) {
                        tasksById[taskId]?.extensionDownload != null
                    }
                    if (isExtension) {
                        executeExtensionDownloadTask(taskId)
                    } else {
                        executeDownloadTask(taskId)
                    }
                }
                CloudTransferDirection.Upload -> executeUploadTask(taskId)
                CloudTransferDirection.LocalImport -> Unit
            }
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

    private fun ensureLocalImportDrainRunning() {
        synchronized(stateLock) {
            if (localImportDrainJob?.isActive == true) return
            var launchedJob: Job? = null
            launchedJob = scope.launch {
                try {
                    drainLocalImportQueue()
                } finally {
                    synchronized(stateLock) {
                        if (localImportDrainJob === launchedJob) {
                            localImportDrainJob = null
                        }
                    }
                }
            }
            localImportDrainJob = launchedJob
        }
    }

    private suspend fun drainLocalImportQueue() {
        while (true) {
            val batch = synchronized(stateLock) { claimNextLocalImportBatchLocked() } ?: return
            if (batch.isEmpty()) continue

            val categoryIds = batch.first().targetCategoryIds
            val isReference = batch.first().isReference
            val requests = batch.map { task ->
                ImportBookRequest(
                    uri = requireNotNull(task.localFileUri).toUri(),
                    displayName = task.fileName,
                    knownLastModified = task.knownLastModified
                )
            }

            try {
                val results = bookLibraryService.importBooksBatchResilient(
                    requests = requests,
                    categoryIds = categoryIds,
                    isReference = isReference
                )
                applyLocalImportBatchResults(batch, results)
            } catch (ce: CancellationException) {
                batch.forEach { task -> handleTaskCancellation(task.taskId, partFile = null) }
                throw ce
            } catch (e: Exception) {
                failLocalImportBatch(batch, e)
            }
        }
    }

    private fun claimNextLocalImportBatchLocked(): List<CloudTransferTask>? {
        val anchor = tasksById.values.firstOrNull {
            it.direction == CloudTransferDirection.LocalImport &&
                it.status == CloudTransferStatus.Queued
        }
        if (anchor == null) {
            localImportDrainJob = null
            return null
        }

        val now = System.currentTimeMillis()
        val selected = ArrayList<CloudTransferTask>(LOCAL_IMPORT_MICRO_BATCH_SIZE)
        var hasStateChanges = false
        for (candidate in tasksById.values) {
            if (selected.size >= LOCAL_IMPORT_MICRO_BATCH_SIZE) break
            if (!matchesLocalBatchAnchor(candidate, anchor)) continue

            if (candidate.localFileUri.isNullOrBlank()) {
                tasksById[candidate.taskId] = candidate.copy(
                    status = CloudTransferStatus.Failed,
                    errorMessage = "Missing local file URI",
                    updatedAtMillis = now
                )
                hasUnacknowledgedErrors = true
                hasStateChanges = true
                continue
            }

            val updated = candidate.copy(
                status = CloudTransferStatus.Importing,
                updatedAtMillis = now
            )
            tasksById[candidate.taskId] = updated
            selected.add(updated)
            hasStateChanges = true
        }
        if (hasStateChanges) {
            reconcileBatchCompletionLocked()
            publishLocked(PersistMode.Throttled)
        }
        return selected
    }

    private fun matchesLocalBatchAnchor(
        candidate: CloudTransferTask,
        anchor: CloudTransferTask
    ): Boolean = candidate.direction == CloudTransferDirection.LocalImport &&
        candidate.status == CloudTransferStatus.Queued &&
        candidate.targetCategoryIds == anchor.targetCategoryIds &&
        candidate.isReference == anchor.isReference

    private fun applyLocalImportBatchResults(
        batch: List<CloudTransferTask>,
        results: List<Result<Long>>
    ) {
        val now = System.currentTimeMillis()
        synchronized(stateLock) {
            batch.forEachIndexed { index, task ->
                val current = tasksById[task.taskId] ?: return@forEachIndexed
                if (current.status != CloudTransferStatus.Importing) return@forEachIndexed
                results[index].fold(
                    onSuccess = { bookId ->
                        tasksById[task.taskId] = current.copy(
                            status = CloudTransferStatus.Completed,
                            bookId = bookId,
                            transferredBytes = current.totalBytes.coerceAtLeast(0L),
                            errorMessage = null,
                            updatedAtMillis = now
                        )
                    },
                    onFailure = { error ->
                        tasksById[task.taskId] = current.copy(
                            status = CloudTransferStatus.Failed,
                            errorMessage = formatLocalImportError(task.taskId, error),
                            updatedAtMillis = now
                        )
                        hasUnacknowledgedErrors = true
                    }
                )
            }
            reconcileBatchCompletionLocked()
            val batchSettled = tasksById.values.none { it.status.isUnfinished }
            publishLocked(if (batchSettled) PersistMode.Immediate else PersistMode.Throttled)
        }
    }

    private fun failLocalImportBatch(batch: List<CloudTransferTask>, error: Exception) {
        val now = System.currentTimeMillis()
        val message = formatLocalImportError("batch(${batch.size})", error)
        synchronized(stateLock) {
            batch.forEach { task ->
                val current = tasksById[task.taskId] ?: return@forEach
                if (current.status == CloudTransferStatus.Importing) {
                    tasksById[task.taskId] = current.copy(
                        status = CloudTransferStatus.Failed,
                        errorMessage = message,
                        updatedAtMillis = now
                    )
                }
            }
            hasUnacknowledgedErrors = true
            reconcileBatchCompletionLocked()
            publishLocked()
        }
    }

    private fun formatLocalImportError(taskId: String, error: Throwable): String = when (error) {
        is SecurityException,
        is StoragePermissionRevokedException -> {
            Log.w(TAG, "Local book import permission revoked for task $taskId", error)
            appContext.getString(R.string.cloud_transfers_error_permission_expired)
        }
        else -> {
            Log.w(TAG, "Local book import failed for task $taskId", error)
            error.message ?: error.javaClass.simpleName
        }
    }

    private suspend fun executeDownloadTask(taskId: String) {
        val partFile = partFileFor(taskId)
        try {
            transferSemaphore.withPermit {
                val task = synchronized(stateLock) {
                    val current = tasksById[taskId] ?: return@withPermit
                    if (current.status != CloudTransferStatus.Queued) return@withPermit
                    val updated = current.copy(
                        status = CloudTransferStatus.Downloading,
                        updatedAtMillis = System.currentTimeMillis()
                    )
                    tasksById[taskId] = updated
                    publishLocked()
                    updated
                }

                val source = task.source ?: run {
                    markTaskFailed(taskId, "Missing download source")
                    return@withPermit
                }

                val alreadyDownloaded = task.totalBytes > 0L &&
                    partFile.isFile &&
                    partFile.length() == task.totalBytes
                if (!alreadyDownloaded) {
                    val downloadResult = performDownload(source, partFile) { downloaded, total ->
                        updateProgress(taskId, CloudTransferStatus.Downloading, downloaded, total)
                    }

                    if (downloadResult.isFailure) {
                        val error = downloadResult.exceptionOrNull()
                        if (error is CancellationException) throw error
                        if (error is GoogleAuthResolutionRequiredException) {
                            _pendingGoogleAuthScopes.value = error.requiredScopes
                        }
                        markTaskFailed(taskId, error?.message ?: "Download failed")
                        return@withPermit
                    }
                }
            }

            val importTask = synchronized(stateLock) {
                val current = tasksById[taskId] ?: return
                if (current.status != CloudTransferStatus.Downloading) return
                val updated = current.copy(
                    status = CloudTransferStatus.Importing,
                    transferredBytes = current.totalBytes.coerceAtLeast(current.transferredBytes),
                    updatedAtMillis = System.currentTimeMillis()
                )
                tasksById[taskId] = updated
                publishLocked()
                updated
            }

            val source = importTask.source ?: return
            val bookId = try {
                bookLibraryService.importBook(
                    uri = Uri.fromFile(partFile),
                    displayName = importTask.fileName,
                    categoryIds = importTask.targetCategoryIds,
                    sourceUri = source.canonicalUri,
                    sourceDisplayPath = source.displayPath,
                    isReference = false,
                    consumeSourceFile = true
                )
            } finally {
                if (partFile.exists()) partFile.delete()
            }

            synchronized(stateLock) {
                val current = tasksById[taskId] ?: return
                tasksById[taskId] = current.copy(
                    status = CloudTransferStatus.Completed,
                    bookId = bookId,
                    transferredBytes = current.totalBytes.coerceAtLeast(current.transferredBytes),
                    errorMessage = null,
                    updatedAtMillis = System.currentTimeMillis()
                )
                activeJobs.remove(taskId)
                reconcileBatchCompletionLocked()
                publishLocked()
            }
        } catch (ce: CancellationException) {
            handleTaskCancellation(taskId, partFile)
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Cloud book download failed for task $taskId", e)
            partFile.delete()
            markTaskFailed(taskId, e.message ?: e.javaClass.simpleName)
        }
    }

    private suspend fun executeExtensionDownloadTask(taskId: String) {
        try {
            val executor = extensionDownloadExecutor ?: run {
                markTaskFailed(taskId, "Extension download executor is unavailable")
                return
            }

            val bookId = transferSemaphore.withPermit {
                val task = synchronized(stateLock) {
                    val current = tasksById[taskId] ?: return@withPermit null
                    if (current.status != CloudTransferStatus.Queued) return@withPermit null
                    val updated = current.copy(
                        status = CloudTransferStatus.Downloading,
                        updatedAtMillis = System.currentTimeMillis(),
                    )
                    tasksById[taskId] = updated
                    publishLocked()
                    updated
                }

                val spec = task.extensionDownload ?: run {
                    markTaskFailed(taskId, "Missing extension download spec")
                    return@withPermit null
                }

                executor.executeDownload(
                    spec = spec,
                    targetCategoryIds = task.targetCategoryIds,
                    existingBookId = task.bookId,
                ) { progress ->
                    val targetStatus = if (progress.isBuildingEpub) {
                        CloudTransferStatus.Importing
                    } else {
                        CloudTransferStatus.Downloading
                    }
                    synchronized(stateLock) {
                        val current = tasksById[taskId] ?: return@synchronized
                        if (current.status != CloudTransferStatus.Downloading &&
                            current.status != CloudTransferStatus.Importing
                        ) {
                            return@synchronized
                        }
                        tasksById[taskId] = current.copy(
                            status = targetStatus,
                            completedUnits = progress.completedChapters,
                            totalUnits = progress.totalChapters,
                            updatedAtMillis = System.currentTimeMillis(),
                        )
                        publishLocked(
                            if (progress.isBuildingEpub) PersistMode.Immediate else PersistMode.Throttled
                        )
                    }
                }
            } ?: return

            synchronized(stateLock) {
                val current = tasksById[taskId] ?: return
                tasksById[taskId] = current.copy(
                    status = CloudTransferStatus.Completed,
                    bookId = bookId,
                    completedUnits = current.totalUnits.coerceAtLeast(current.completedUnits),
                    errorMessage = null,
                    updatedAtMillis = System.currentTimeMillis(),
                )
                activeJobs.remove(taskId)
                reconcileBatchCompletionLocked()
                publishLocked()
            }
        } catch (ce: CancellationException) {
            handleTaskCancellation(taskId, partFile = null)
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Extension book download failed for task $taskId", e)
            markTaskFailed(taskId, e.message ?: e.javaClass.simpleName)
        }
    }

    private suspend fun executeUploadTask(taskId: String) {
        try {
            val uploadedSource = transferSemaphore.withPermit {
                val task = synchronized(stateLock) {
                    val current = tasksById[taskId] ?: return@withPermit null
                    if (current.status != CloudTransferStatus.Queued) return@withPermit null
                    val updated = current.copy(
                        status = CloudTransferStatus.Uploading,
                        transferredBytes = 0L,
                        updatedAtMillis = System.currentTimeMillis()
                    )
                    tasksById[taskId] = updated
                    publishLocked()
                    updated
                }

                val destination = task.uploadDestination ?: run {
                    markTaskFailed(taskId, "Missing upload destination")
                    return@withPermit null
                }

                val resolvedBook = task.bookId?.let { bookRepository.getBook(it) }
                val localFileUri = task.localFileUri?.takeIf { it.isNotBlank() }
                    ?: resolvedBook?.fileUri?.takeIf { it.isNotBlank() }
                    ?: run {
                        markTaskFailed(taskId, "Local book file is unavailable")
                        return@withPermit null
                    }

                val probedSize = BookStorageHelper.probeFile(appContext, localFileUri)?.size
                    ?: task.totalBytes.takeIf { it > 0L }
                    ?: resolvedBook?.fileSize?.takeIf { it > 0L }
                    ?: -1L

                if (probedSize > 0L && probedSize != task.totalBytes) {
                    updateProgress(taskId, CloudTransferStatus.Uploading, 0L, probedSize)
                }

                val uploadResult = performUpload(
                    destination = destination,
                    fileName = task.fileName,
                    localFileUri = localFileUri,
                    contentLength = probedSize
                ) { uploaded, total ->
                    updateProgress(taskId, CloudTransferStatus.Uploading, uploaded, total)
                }

                if (uploadResult.isFailure) {
                    val error = uploadResult.exceptionOrNull()
                    if (error is CancellationException) throw error
                    if (error is GoogleAuthResolutionRequiredException) {
                        _pendingGoogleAuthScopes.value = error.requiredScopes
                    }
                    markTaskFailed(taskId, error?.message ?: "Upload failed")
                    return@withPermit null
                }

                uploadResult.getOrNull()
            } ?: return

            val finishedTask = synchronized(stateLock) { tasksById[taskId] } ?: return
            if (finishedTask.status != CloudTransferStatus.Uploading) return

            finishedTask.bookId?.let { localBookId ->
                bookRepository.bindCloudSource(
                    bookId = localBookId,
                    sourceUri = uploadedSource.canonicalUri,
                    sourceDisplayPath = uploadedSource.displayPath
                )
            }
            cloudDirectoryScanner?.invalidateCache()

            synchronized(stateLock) {
                val current = tasksById[taskId] ?: return
                tasksById[taskId] = current.copy(
                    status = CloudTransferStatus.Completed,
                    source = uploadedSource,
                    transferredBytes = current.totalBytes.coerceAtLeast(current.transferredBytes),
                    errorMessage = null,
                    updatedAtMillis = System.currentTimeMillis()
                )
                activeJobs.remove(taskId)
                reconcileBatchCompletionLocked()
                publishLocked()
            }
        } catch (ce: CancellationException) {
            handleTaskCancellation(taskId, partFile = null)
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Cloud book upload failed for task $taskId", e)
            markTaskFailed(taskId, e.message ?: e.javaClass.simpleName)
        }
    }

    private fun handleTaskCancellation(taskId: String, partFile: File?) {
        val isPaused = synchronized(stateLock) {
            activeJobs.remove(taskId)
            val paused = taskId in pausedTaskIds
            if (!paused) {
                val current = tasksById[taskId]
                if (current != null && current.status.isRunning) {
                    tasksById[taskId] = current.copy(
                        status = CloudTransferStatus.Cancelled,
                        updatedAtMillis = System.currentTimeMillis()
                    )
                }
                reconcileBatchCompletionLocked()
            }
            publishLocked()
            paused
        }
        if (!isPaused) {
            partFile?.delete()
        }
    }

    private suspend fun performDownload(
        source: CloudImportSource,
        partFile: File,
        onProgress: (Long, Long) -> Unit,
    ): Result<Unit> = when (source.serviceType) {
        CloudServiceType.WebDAV -> {
            val config = webDavConfigStore.configFlow.first()
            if (!config.isValid) {
                Result.failure(RemoteBodyException("WebDAV is not configured"))
            } else {
                webDavClient.downloadAbsoluteFileWithProgress(
                    config = config,
                    pathFromBase = source.remoteIdOrPath,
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
                withGoogleTokenRetry(googleAuthManager::getDriveBrowseAccessToken) { accessToken ->
                    googleDriveClient.downloadDriveFileWithProgress(
                        accessToken = accessToken,
                        fileId = source.remoteIdOrPath,
                        targetFile = partFile,
                        resumeFromExisting = true,
                        deletePartialOnCancel = false,
                        onProgress = onProgress
                    )
                }
            }
        }
        CloudServiceType.OneDrive -> {
            val store = oneDriveAccountStore
            val auth = oneDriveAuthManager
            if (store == null || auth == null || !store.profileFlow.first().isConfigured) {
                Result.failure(RemoteBodyException("OneDrive account is not connected"))
            } else {
                withOneDriveTokenRetry(auth) { accessToken ->
                    oneDriveClient.downloadDriveFileWithProgress(
                        accessToken = accessToken,
                        itemId = source.remoteIdOrPath,
                        targetFile = partFile,
                        resumeFromExisting = true,
                        deletePartialOnCancel = false,
                        onProgress = onProgress
                    )
                }
            }
        }
        CloudServiceType.S3 -> {
            val config = s3ConfigStore?.configFlow?.first()
            if (config == null || !config.isValid) {
                Result.failure(RemoteBodyException("S3 is not configured"))
            } else {
                s3Client.downloadAbsoluteFileWithProgress(
                    config = config,
                    objectKey = source.remoteIdOrPath,
                    targetFile = partFile,
                    resumeFromExisting = true,
                    deletePartialOnCancel = false,
                    onProgress = onProgress
                )
            }
        }
    }

    private suspend fun performUpload(
        destination: CloudUploadDestination,
        fileName: String,
        localFileUri: String,
        contentLength: Long,
        onProgress: (Long, Long) -> Unit,
    ): Result<CloudImportSource> = when (destination.serviceType) {
        CloudServiceType.WebDAV -> {
            val config = webDavConfigStore.configFlow.first()
            if (!config.isValid) {
                Result.failure(RemoteBodyException("WebDAV is not configured"))
            } else {
                val pathSegments = buildList {
                    destination.parentRemoteIdOrPath
                        .split('/')
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .let(::addAll)
                    destination.relativeSubdirectories
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .let(::addAll)
                    add(fileName)
                }
                val remotePath = "/${pathSegments.joinToString("/")}"
                webDavClient.uploadAbsoluteFileWithProgress(
                    config = config,
                    pathFromBase = remotePath,
                    contentLength = contentLength,
                    inputStreamProvider = { BookStorageHelper.openInputStream(appContext, localFileUri) },
                    onProgress = onProgress
                ).map {
                    CloudImportSource(
                        serviceType = CloudServiceType.WebDAV,
                        remoteIdOrPath = remotePath,
                        displayPath = destination.resolveDisplayPath(fileName)
                    )
                }
            }
        }
        CloudServiceType.GoogleDrive -> performGoogleDriveUpload(
            destination = destination,
            fileName = fileName,
            localFileUri = localFileUri,
            contentLength = contentLength,
            onProgress = onProgress
        )
        CloudServiceType.OneDrive -> {
            val auth = oneDriveAuthManager
            val profile = oneDriveAccountStore?.profileFlow?.first()?.takeIf { it.isConfigured }
            if (auth == null || profile == null) {
                Result.failure(RemoteBodyException("OneDrive account is not connected"))
            } else {
                withOneDriveTokenRetry(auth) { accessToken ->
                    val rootParentId = destination.parentRemoteIdOrPath.ifBlank {
                        OneDriveClient.DRIVE_ROOT_FOLDER_ID
                    }
                    val targetFolderResult = oneDriveClient.ensureDriveFolderPath(
                        accessToken = accessToken,
                        rootParentFolderId = rootParentId,
                        relativeSubdirectories = destination.relativeSubdirectories,
                        cacheNamespace = profile.accountFingerprint
                    )
                    if (targetFolderResult.isFailure) {
                        Result.failure(requireNotNull(targetFolderResult.exceptionOrNull()))
                    } else {
                        oneDriveClient.uploadDriveFileWithProgress(
                            accessToken = accessToken,
                            parentFolderId = targetFolderResult.getOrThrow(),
                            fileName = fileName,
                            contentLength = contentLength,
                            inputStreamProvider = { BookStorageHelper.openInputStream(appContext, localFileUri) },
                            onProgress = onProgress
                        ).onFailure { err ->
                            if ((err as? RemoteHttpException)?.statusCode == 404 &&
                                destination.relativeSubdirectories.isNotEmpty()
                            ) {
                                oneDriveClient.invalidateFolderCache(profile.accountFingerprint)
                            }
                        }.map { uploadedItemId ->
                            CloudImportSource(
                                serviceType = CloudServiceType.OneDrive,
                                remoteIdOrPath = uploadedItemId,
                                displayPath = destination.resolveDisplayPath(fileName)
                            )
                        }
                    }
                }
            }
        }
        CloudServiceType.S3 -> {
            val config = s3ConfigStore?.configFlow?.first()
            if (config == null || !config.isValid) {
                Result.failure(RemoteBodyException("S3 is not configured"))
            } else {
                val pathSegments = buildList {
                    destination.parentRemoteIdOrPath
                        .split('/')
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .let(::addAll)
                    destination.relativeSubdirectories
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .let(::addAll)
                    add(fileName)
                }
                val remotePath = "/${pathSegments.joinToString("/")}"
                s3Client.uploadAbsoluteFileWithProgress(
                    config = config,
                    objectKey = remotePath,
                    contentLength = contentLength,
                    inputStreamProvider = { BookStorageHelper.openInputStream(appContext, localFileUri) },
                    onProgress = onProgress
                ).map {
                    CloudImportSource(
                        serviceType = CloudServiceType.S3,
                        remoteIdOrPath = remotePath,
                        displayPath = destination.resolveDisplayPath(fileName)
                    )
                }
            }
        }
    }

    private suspend fun performGoogleDriveUpload(
        destination: CloudUploadDestination,
        fileName: String,
        localFileUri: String,
        contentLength: Long,
        onProgress: (Long, Long) -> Unit,
    ): Result<CloudImportSource> {
        val profile = googleAccountStore.profileFlow.first()
        if (!profile.isConfigured) {
            return Result.failure(RemoteBodyException("Google account is not connected"))
        }
        val cacheNamespace = profile.email.trim().lowercase()
        val rawParentId = destination.parentRemoteIdOrPath
        val needsAppLibraryRoot = rawParentId == GoogleDriveClient.APP_LIBRARY_ROOT_SENTINEL_ID ||
            (!googleAuthManager.isDriveReadOnlyEnabled &&
                (rawParentId.isBlank() || rawParentId == GoogleDriveClient.DRIVE_ROOT_FOLDER_ID))
        return withGoogleTokenRetry(googleAuthManager::getDriveWriteAccessToken) { accessToken ->
            val rootParentId = if (needsAppLibraryRoot) {
                googleDriveClient.ensureAppLibraryRootFolderId(
                    accessToken = accessToken,
                    cacheNamespace = cacheNamespace
                ).getOrElse { return@withGoogleTokenRetry Result.failure(it) }
            } else {
                rawParentId.ifBlank { GoogleDriveClient.DRIVE_ROOT_FOLDER_ID }
            }
            val targetFolderId = googleDriveClient.ensureDriveFolderPath(
                accessToken = accessToken,
                rootParentFolderId = rootParentId,
                relativeSubdirectories = destination.relativeSubdirectories,
                cacheNamespace = cacheNamespace
            ).getOrElse { return@withGoogleTokenRetry Result.failure(it) }
            googleDriveClient.uploadDriveFileWithProgress(
                accessToken = accessToken,
                parentFolderId = targetFolderId,
                fileName = fileName,
                contentLength = contentLength,
                inputStreamProvider = { BookStorageHelper.openInputStream(appContext, localFileUri) },
                onProgress = onProgress
            ).onFailure { err ->
                if ((err as? RemoteHttpException)?.statusCode == 404 &&
                    (needsAppLibraryRoot || destination.relativeSubdirectories.isNotEmpty())
                ) {
                    googleDriveClient.invalidateFolderCache(cacheNamespace)
                }
            }.map { uploadedFileId ->
                CloudImportSource(
                    serviceType = CloudServiceType.GoogleDrive,
                    remoteIdOrPath = uploadedFileId,
                    displayPath = destination.resolveDisplayPath(fileName)
                )
            }
        }
    }

    private suspend fun <T> withGoogleTokenRetry(
        acquireToken: suspend (forceRefresh: Boolean) -> Result<String>,
        block: suspend (accessToken: String) -> Result<T>
    ): Result<T> {
        val token = acquireToken(false).getOrElse { return Result.failure(it) }
        val first = block(token)
        if (first.isFailure && first.exceptionOrNull() is RemoteAuthException) {
            val refreshed = acquireToken(true).getOrElse { return Result.failure(it) }
            return block(refreshed)
        }
        return first
    }

    private suspend fun <T> withOneDriveTokenRetry(
        auth: OneDriveAuthManager,
        block: suspend (accessToken: String) -> Result<T>
    ): Result<T> {
        val token = auth.getAccessToken(forceRefresh = false).getOrElse { return Result.failure(it) }
        val first = block(token)
        if (first.isFailure && first.exceptionOrNull() is RemoteAuthException) {
            val refreshed = auth.getAccessToken(forceRefresh = true).getOrElse { return first }
            return block(refreshed)
        }
        return first
    }

    private fun updateProgress(
        taskId: String,
        expectedStatus: CloudTransferStatus,
        transferredBytes: Long,
        totalBytes: Long
    ) {
        synchronized(stateLock) {
            val current = tasksById[taskId] ?: return
            if (current.status != expectedStatus) return
            val resolvedTotal = if (totalBytes > 0L) totalBytes else current.totalBytes
            if (current.transferredBytes == transferredBytes && current.totalBytes == resolvedTotal) return
            tasksById[taskId] = current.copy(
                transferredBytes = transferredBytes,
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
                status = CloudTransferStatus.Failed,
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
        val hasFailed = batch.any { it.status == CloudTransferStatus.Failed }
        val hasCompleted = batch.any { it.status == CloudTransferStatus.Completed }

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

internal fun sanitizeUploadFileName(rawFileName: String, fallbackTitle: String): String {
    val cleaned = rawFileName.replace(ILLEGAL_UPLOAD_FILENAME_CHARS, "_").trim()
    if (cleaned.isNotEmpty()) return cleaned
    val fallback = fallbackTitle.replace(ILLEGAL_UPLOAD_FILENAME_CHARS, "_").trim()
    return if (fallback.isNotEmpty()) fallback else "book"
}
