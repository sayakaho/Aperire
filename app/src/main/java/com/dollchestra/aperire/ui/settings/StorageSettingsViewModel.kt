package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.system.AutoBackupInterval
import com.dollchestra.aperire.domain.system.BackupSnapshotSummary
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.domain.system.LocalBackupSettings
import com.dollchestra.aperire.domain.system.StorageBreakdown
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val BYTES_PER_MIB = 1024L * 1024L

private val BooksCategoryColor = Color(0xFF6B9B62)
private val CoversCategoryColor = Color(0xFF5A8E94)
private val RecordsCategoryColor = Color(0xFF546F52)
private val AppDataCategoryColor = Color(0xFF7A8673)

private const val CATEGORY_ID_BOOKS = "books"
private const val CATEGORY_ID_COVERS = "covers"
private const val CATEGORY_ID_RECORDS = "records"
private const val CATEGORY_ID_APP_DATA = "app_data"

/**
 * 存储设置页面的互斥操作阶段状态机，同一时刻仅允许处于单一业务阶段。
 */
sealed interface StorageOperationState {
    data object Idle : StorageOperationState
    data object CalculatingStorage : StorageOperationState
    data object PreparingRestore : StorageOperationState
    data class AwaitingRestoreConfirmation(
        val json: String,
        val summary: BackupSnapshotSummary,
        val scope: DataScopeOptions = DataScopeOptions.ALL
    ) : StorageOperationState
    data object Exporting : StorageOperationState
    data class Restoring(
        val json: String,
        val summary: BackupSnapshotSummary,
        val scope: DataScopeOptions
    ) : StorageOperationState
    data object CleaningCache : StorageOperationState
    data object CleaningCovers : StorageOperationState
}

data class StorageSettingsUiState(
    val storageBreakdown: StorageBreakdown = StorageBreakdown(),
    val storageCategories: List<StorageCategoryItem> = defaultStorageCategories(),
    val operation: StorageOperationState = StorageOperationState.Idle,
    val exportScope: DataScopeOptions = DataScopeOptions.ALL,
    val userMessage: UiMessage? = null
) {
    val isIdle: Boolean
        get() = operation is StorageOperationState.Idle
}

internal data class PreparedBackupSnapshot(
    val json: String,
    val summary: BackupSnapshotSummary
)

/**
 * 协调存储统计、备份导出、快照恢复与空间治理的原子互斥状态机。
 */
internal class StorageSettingsCoordinator(
    private val scope: CoroutineScope,
    private val queryStorageBreakdown: suspend () -> StorageBreakdown,
    private val restoreSnapshot: suspend (json: String, scope: DataScopeOptions) -> Unit,
    private val clearTemporaryCache: suspend () -> Long,
    private val cleanOrphanCoversTask: suspend () -> Int
) {
    private val _uiState = MutableStateFlow(StorageSettingsUiState())
    val uiState: StateFlow<StorageSettingsUiState> = _uiState.asStateFlow()

    fun refreshStorage(): Job? {
        tryTransitionFromIdle(StorageOperationState.CalculatingStorage) ?: return null
        val job = scope.launch {
            executeStorageCalculation()
        }
        job.invokeOnCompletion { cause ->
            if (cause != null) {
                resetCalculatingToIdle()
            }
        }
        return job
    }

    fun updateExportScope(scope: DataScopeOptions) {
        _uiState.update { it.copy(exportScope = scope) }
    }

    fun updateRestoreScope(scope: DataScopeOptions) {
        _uiState.update { current ->
            val op = current.operation
            if (op is StorageOperationState.AwaitingRestoreConfirmation) {
                current.copy(operation = op.copy(scope = scope))
            } else {
                current
            }
        }
    }

    fun exportBackup(exportAction: suspend (DataScopeOptions) -> Unit): Job? {
        val startState = tryTransitionFromIdle(StorageOperationState.Exporting) ?: return null
        val job = scope.launch {
            try {
                exportAction(startState.exportScope)
                _uiState.update { current ->
                    current.copy(
                        operation = if (current.operation is StorageOperationState.Exporting) {
                            StorageOperationState.Idle
                        } else {
                            current.operation
                        },
                        userMessage = UiMessage(R.string.data_backup_export_success)
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (err: Exception) {
                _uiState.update { current ->
                    current.copy(
                        operation = if (current.operation is StorageOperationState.Exporting) {
                            StorageOperationState.Idle
                        } else {
                            current.operation
                        },
                        userMessage = UiMessage(R.string.data_backup_export_failed, err.describe())
                    )
                }
            } finally {
                _uiState.update { current ->
                    if (current.operation is StorageOperationState.Exporting) {
                        current.copy(operation = StorageOperationState.Idle)
                    } else {
                        current
                    }
                }
            }
        }
        job.invokeOnCompletion { cause ->
            if (cause != null) {
                _uiState.update { current ->
                    if (current.operation is StorageOperationState.Exporting) {
                        current.copy(operation = StorageOperationState.Idle)
                    } else {
                        current
                    }
                }
            }
        }
        return job
    }

    fun prepareRestore(loadSnapshot: suspend () -> PreparedBackupSnapshot?): Job? {
        tryTransitionFromIdle(StorageOperationState.PreparingRestore) ?: return null
        val job = scope.launch {
            try {
                val prepared = loadSnapshot()
                if (prepared == null) {
                    _uiState.update { current ->
                        current.copy(
                            operation = if (current.operation is StorageOperationState.PreparingRestore) {
                                StorageOperationState.Idle
                            } else {
                                current.operation
                            },
                            userMessage = UiMessage(R.string.data_backup_invalid_file)
                        )
                    }
                } else {
                    _uiState.update { current ->
                        current.copy(
                            operation = StorageOperationState.AwaitingRestoreConfirmation(
                                json = prepared.json,
                                summary = prepared.summary,
                                scope = DataScopeOptions.ALL
                            )
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update { current ->
                    current.copy(
                        operation = if (current.operation is StorageOperationState.PreparingRestore) {
                            StorageOperationState.Idle
                        } else {
                            current.operation
                        },
                        userMessage = UiMessage(R.string.data_backup_invalid_file)
                    )
                }
            } finally {
                _uiState.update { current ->
                    if (current.operation is StorageOperationState.PreparingRestore) {
                        current.copy(operation = StorageOperationState.Idle)
                    } else {
                        current
                    }
                }
            }
        }
        job.invokeOnCompletion { cause ->
            if (cause != null) {
                _uiState.update { current ->
                    if (current.operation is StorageOperationState.PreparingRestore) {
                        current.copy(operation = StorageOperationState.Idle)
                    } else {
                        current
                    }
                }
            }
        }
        return job
    }

    fun confirmRestore(): Job? {
        val awaiting = tryStartRestore() ?: return null
        val job = scope.launch {
            var restoreSucceeded = false
            try {
                restoreSnapshot(awaiting.json, awaiting.scope)
                _uiState.update { current ->
                    current.copy(
                        operation = StorageOperationState.CalculatingStorage,
                        userMessage = UiMessage(R.string.data_backup_restore_success)
                    )
                }
                restoreSucceeded = true
            } catch (e: CancellationException) {
                throw e
            } catch (err: Exception) {
                _uiState.update { current ->
                    current.copy(
                        operation = awaiting,
                        userMessage = UiMessage(R.string.data_backup_restore_failed, err.describe())
                    )
                }
            } finally {
                if (!restoreSucceeded) {
                    _uiState.update { current ->
                        if (current.operation is StorageOperationState.Restoring) {
                            current.copy(operation = awaiting)
                        } else {
                            current
                        }
                    }
                }
            }
            if (restoreSucceeded) {
                executeStorageCalculation()
            }
        }
        job.invokeOnCompletion { cause ->
            if (cause != null) {
                _uiState.update { current ->
                    when (current.operation) {
                        is StorageOperationState.Restoring -> current.copy(operation = awaiting)
                        is StorageOperationState.CalculatingStorage -> current.copy(operation = StorageOperationState.Idle)
                        else -> current
                    }
                }
            }
        }
        return job
    }

    fun cancelRestore() {
        _uiState.update { current ->
            if (current.operation is StorageOperationState.AwaitingRestoreConfirmation) {
                current.copy(operation = StorageOperationState.Idle)
            } else {
                current
            }
        }
    }

    fun clearCache(): Job? {
        tryTransitionFromIdle(StorageOperationState.CleaningCache) ?: return null
        val job = scope.launch {
            var cleared = false
            try {
                val freedBytes = clearTemporaryCache()
                val freedMb = (freedBytes / BYTES_PER_MIB).coerceAtLeast(0L)
                _uiState.update { current ->
                    current.copy(
                        operation = StorageOperationState.CalculatingStorage,
                        userMessage = UiMessage(R.string.data_backup_cache_cleared, "${freedMb}MB")
                    )
                }
                cleared = true
            } finally {
                if (!cleared) {
                    _uiState.update { current ->
                        if (current.operation is StorageOperationState.CleaningCache) {
                            current.copy(operation = StorageOperationState.Idle)
                        } else {
                            current
                        }
                    }
                }
            }
            if (cleared) {
                executeStorageCalculation()
            }
        }
        job.invokeOnCompletion { cause ->
            if (cause != null) {
                _uiState.update { current ->
                    when (current.operation) {
                        is StorageOperationState.CleaningCache,
                        is StorageOperationState.CalculatingStorage -> current.copy(operation = StorageOperationState.Idle)
                        else -> current
                    }
                }
            }
        }
        return job
    }

    fun cleanOrphanCovers(): Job? {
        tryTransitionFromIdle(StorageOperationState.CleaningCovers) ?: return null
        val job = scope.launch {
            var cleaned = false
            try {
                val deletedCount = cleanOrphanCoversTask()
                val msg = if (deletedCount > 0) {
                    UiMessage(R.string.data_backup_orphan_covers_cleaned, deletedCount.toString())
                } else {
                    UiMessage(R.string.data_backup_no_orphan_covers)
                }
                _uiState.update { current ->
                    current.copy(
                        operation = StorageOperationState.CalculatingStorage,
                        userMessage = msg
                    )
                }
                cleaned = true
            } finally {
                if (!cleaned) {
                    _uiState.update { current ->
                        if (current.operation is StorageOperationState.CleaningCovers) {
                            current.copy(operation = StorageOperationState.Idle)
                        } else {
                            current
                        }
                    }
                }
            }
            if (cleaned) {
                executeStorageCalculation()
            }
        }
        job.invokeOnCompletion { cause ->
            if (cause != null) {
                _uiState.update { current ->
                    when (current.operation) {
                        is StorageOperationState.CleaningCovers,
                        is StorageOperationState.CalculatingStorage -> current.copy(operation = StorageOperationState.Idle)
                        else -> current
                    }
                }
            }
        }
        return job
    }

    fun clearUserMessage() {
        _uiState.update { it.copy(userMessage = null) }
    }

    private suspend fun executeStorageCalculation() {
        try {
            val breakdown = queryStorageBreakdown()
            _uiState.update { current ->
                current.copy(
                    storageBreakdown = breakdown,
                    storageCategories = breakdown.toStorageCategories(),
                    operation = if (current.operation is StorageOperationState.CalculatingStorage) {
                        StorageOperationState.Idle
                    } else {
                        current.operation
                    }
                )
            }
        } finally {
            resetCalculatingToIdle()
        }
    }

    private fun resetCalculatingToIdle() {
        _uiState.update { current ->
            if (current.operation is StorageOperationState.CalculatingStorage) {
                current.copy(operation = StorageOperationState.Idle)
            } else {
                current
            }
        }
    }

    private fun tryTransitionFromIdle(target: StorageOperationState): StorageSettingsUiState? {
        while (true) {
            val current = _uiState.value
            if (current.operation !is StorageOperationState.Idle) return null
            val next = current.copy(operation = target)
            if (_uiState.compareAndSet(current, next)) return current
        }
    }

    private fun tryStartRestore(): StorageOperationState.AwaitingRestoreConfirmation? {
        while (true) {
            val current = _uiState.value
            val awaiting = current.operation as? StorageOperationState.AwaitingRestoreConfirmation ?: return null
            val next = current.copy(
                operation = StorageOperationState.Restoring(
                    json = awaiting.json,
                    summary = awaiting.summary,
                    scope = awaiting.scope
                )
            )
            if (_uiState.compareAndSet(current, next)) return awaiting
        }
    }
}

/**
 * 本地物理存储分析与数据备份恢复 ViewModel。
 */
class StorageSettingsViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val storageInspector = AppDataRegistry.storageInspector(application)
    private val cloudSyncRepository = AppDataRegistry.cloudSyncRepository(application)
    private val bookRepository = AppDataRegistry.bookRepository(application)
    private val localBackupSettingsStore = AppDataRegistry.localBackupSettingsStore(application)
    private val localAutoBackupManager = AppDataRegistry.localAutoBackupManager(application)

    private val _isAutoBackupRunning = MutableStateFlow(false)
    val isAutoBackupRunning: StateFlow<Boolean> = _isAutoBackupRunning.asStateFlow()

    private val _autoBackupMessage = MutableStateFlow<UiMessage?>(null)
    val autoBackupMessage: StateFlow<UiMessage?> = _autoBackupMessage.asStateFlow()

    val localBackupSettings: StateFlow<LocalBackupSettings> = localBackupSettingsStore.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = LocalBackupSettings.DEFAULT
        )

    private val coordinator = StorageSettingsCoordinator(
        scope = viewModelScope,
        queryStorageBreakdown = storageInspector::queryStorageBreakdown,
        restoreSnapshot = cloudSyncRepository::restoreLocalSnapshot,
        clearTemporaryCache = storageInspector::clearTemporaryCache,
        cleanOrphanCoversTask = {
            val books = bookRepository.getAllBooks().first()
            val activeUuids = books.mapNotNull { it.bookUuid.takeIf(String::isNotBlank) }.toSet()
            val activeCoverFileNames = books.mapNotNull {
                it.coverPath?.substringAfterLast('/')?.takeIf(String::isNotEmpty)
            }.toSet()
            storageInspector.cleanOrphanCovers(activeUuids, activeCoverFileNames)
        }
    )

    val uiState: StateFlow<StorageSettingsUiState> = coordinator.uiState

    init {
        refreshStorage()
    }

    fun refreshStorage() {
        coordinator.refreshStorage()
    }

    fun updateExportScope(scope: DataScopeOptions) {
        coordinator.updateExportScope(scope)
    }

    fun updateRestoreScope(scope: DataScopeOptions) {
        coordinator.updateRestoreScope(scope)
    }

    fun exportBackup(uri: Uri, context: Context) {
        val contentResolver = (context.applicationContext ?: context).contentResolver
        coordinator.exportBackup { exportScope ->
            val payload = cloudSyncRepository.buildLocalSnapshotPayload(exportScope)
            withContext(Dispatchers.IO) {
                contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(payload.toByteArray(Charsets.UTF_8))
                } ?: error("Failed to open output stream")
            }
        }
    }

    fun prepareRestore(uri: Uri, context: Context) {
        val contentResolver = (context.applicationContext ?: context).contentResolver
        coordinator.prepareRestore {
            withContext(Dispatchers.IO) {
                val jsonContent = contentResolver.openInputStream(uri)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                if (jsonContent.isNullOrBlank()) {
                    null
                } else {
                    val summary = cloudSyncRepository.parseSnapshotSummary(jsonContent)
                    PreparedBackupSnapshot(json = jsonContent, summary = summary)
                }
            }
        }
    }

    fun confirmRestore() {
        coordinator.confirmRestore()
    }

    fun cancelRestore() {
        coordinator.cancelRestore()
    }

    fun clearCache() {
        coordinator.clearCache()
    }

    fun cleanOrphanCovers() {
        coordinator.cleanOrphanCovers()
    }

    fun clearUserMessage() {
        coordinator.clearUserMessage()
    }

    fun clearAutoBackupMessage() {
        _autoBackupMessage.value = null
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        viewModelScope.launch {
            localBackupSettingsStore.updateAutoBackupEnabled(enabled)
            localAutoBackupManager.syncWorkSchedule()
        }
    }

    fun setAutoBackupDirectory(uri: Uri) {
        viewModelScope.launch {
            val displayName = withContext(Dispatchers.IO) {
                localAutoBackupManager.resolveDirectoryDisplayName(uri)
            }
            localBackupSettingsStore.updateDirectory(uri.toString(), displayName)
            localAutoBackupManager.syncWorkSchedule()
        }
    }

    fun onAutoBackupDirectoryPermissionFailed() {
        _autoBackupMessage.value = UiMessage(R.string.data_backup_auto_folder_permission_error)
    }

    fun setAutoBackupInterval(interval: AutoBackupInterval) {
        viewModelScope.launch {
            localBackupSettingsStore.updateInterval(interval)
            localAutoBackupManager.syncWorkSchedule()
        }
    }

    fun setAutoBackupRetention(count: Int) {
        viewModelScope.launch {
            localBackupSettingsStore.updateMaxRetainedBackups(count)
        }
    }

    fun setAutoBackupScope(scope: DataScopeOptions) {
        viewModelScope.launch {
            localBackupSettingsStore.updateScope(scope)
        }
    }

    fun runAutoBackupNow() {
        if (!_isAutoBackupRunning.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                localAutoBackupManager.runBackupNow()
                    .onSuccess { fileName ->
                        _autoBackupMessage.value = UiMessage(R.string.data_backup_auto_run_success, fileName)
                    }
                    .onFailure { err ->
                        if (err is CancellationException) throw err
                        _autoBackupMessage.value = UiMessage(R.string.data_backup_auto_run_failed, err.describe())
                    }
            } finally {
                _isAutoBackupRunning.value = false
            }
        }
    }
}

private fun Throwable.describe(): String =
    localizedMessage?.takeIf { it.isNotBlank() }
        ?: message?.takeIf { it.isNotBlank() }
        ?: javaClass.simpleName

private fun StorageBreakdown.toStorageCategories(): List<StorageCategoryItem> = listOf(
    StorageCategoryItem(
        id = CATEGORY_ID_BOOKS,
        nameRes = R.string.storage_category_books,
        bytes = bookBytes,
        color = BooksCategoryColor,
        icon = Icons.AutoMirrored.Filled.MenuBook
    ),
    StorageCategoryItem(
        id = CATEGORY_ID_COVERS,
        nameRes = R.string.storage_category_covers,
        bytes = coverBytes,
        color = CoversCategoryColor,
        icon = Icons.Default.Image
    ),
    StorageCategoryItem(
        id = CATEGORY_ID_RECORDS,
        nameRes = R.string.storage_category_records,
        bytes = databaseBytes,
        color = RecordsCategoryColor,
        icon = Icons.Default.Bookmark
    ),
    StorageCategoryItem(
        id = CATEGORY_ID_APP_DATA,
        nameRes = R.string.storage_category_app_data,
        bytes = cacheBytes,
        color = AppDataCategoryColor,
        icon = Icons.Default.Settings
    )
)
