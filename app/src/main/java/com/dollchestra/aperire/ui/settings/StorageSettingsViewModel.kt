package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.preferences.LocalBackupSettingsStore
import com.dollchestra.aperire.data.remote.sync.CloudSyncRepository
import com.dollchestra.aperire.data.storage.LocalAutoBackupManager
import com.dollchestra.aperire.data.storage.StorageInspector
import com.dollchestra.aperire.domain.book.formatFileSize
import com.dollchestra.aperire.domain.system.AutoBackupInterval
import com.dollchestra.aperire.domain.system.BackupSnapshotSummary
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.domain.system.LocalBackupSettings
import com.dollchestra.aperire.domain.system.StorageBreakdown
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface StorageUiEvent {
    data class ShowSnackbar(@param:StringRes val messageRes: Int, val arg: String? = null) : StorageUiEvent
    data class ShowPluralSnackbar(
        @param:PluralsRes val messageRes: Int,
        val quantity: Int,
        val arg: String? = null,
    ) : StorageUiEvent
}

sealed interface StorageOperationState {
    data object Idle : StorageOperationState
    data object CalculatingStorage : StorageOperationState
    data object AutoBackupRunning : StorageOperationState
    data object PreparingRestore : StorageOperationState
    data class AwaitingRestoreConfirmation(
        val uri: Uri,
        val summary: BackupSnapshotSummary,
        val scope: DataScopeOptions = DataScopeOptions.ALL
    ) : StorageOperationState
    data object Exporting : StorageOperationState
    data class Restoring(
        val uri: Uri,
        val summary: BackupSnapshotSummary,
        val scope: DataScopeOptions
    ) : StorageOperationState
    data object CleaningCache : StorageOperationState
    data object CleaningOnlineCache : StorageOperationState
    data object CleaningCovers : StorageOperationState
}

data class StorageSettingsUiState(
    val storageBreakdown: StorageBreakdown = StorageBreakdown(),
    val operation: StorageOperationState = StorageOperationState.Idle,
    val exportScope: DataScopeOptions = DataScopeOptions.ALL
) {
    val isIdle: Boolean
        get() = operation is StorageOperationState.Idle

    val isAutoBackupRunning: Boolean
        get() = operation is StorageOperationState.AutoBackupRunning
}

class StorageSettingsViewModel(
    application: Application,
    private val storageInspector: StorageInspector = AppDataRegistry.storageInspector(application),
    private val cloudSyncRepository: CloudSyncRepository = AppDataRegistry.cloudSyncRepository(application),
    private val localBackupSettingsStore: LocalBackupSettingsStore = AppDataRegistry.localBackupSettingsStore(application),
    private val localAutoBackupManager: LocalAutoBackupManager = AppDataRegistry.localAutoBackupManager(application),
    coroutineScope: CoroutineScope? = null,
    autoRefresh: Boolean = true
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        autoRefresh = true
    )

    private val scope: CoroutineScope = coroutineScope ?: viewModelScope
    private val autoBackupDirMutex = Mutex()

    private val _uiState = MutableStateFlow(StorageSettingsUiState())
    val uiState: StateFlow<StorageSettingsUiState> = _uiState.asStateFlow()

    private val _events = Channel<StorageUiEvent>(Channel.BUFFERED)
    val events: Flow<StorageUiEvent> = _events.receiveAsFlow()

    val localBackupSettings: StateFlow<LocalBackupSettings> = localBackupSettingsStore.settingsState

    init {
        if (autoRefresh) {
            refreshStorage()
        }
    }

    private fun emitMessage(@StringRes resId: Int, arg: String? = null) {
        _events.trySend(StorageUiEvent.ShowSnackbar(resId, arg))
    }

    private fun emitPluralMessage(@PluralsRes resId: Int, quantity: Int, arg: String? = null) {
        _events.trySend(StorageUiEvent.ShowPluralSnackbar(resId, quantity, arg))
    }

    fun refreshStorage(): Job? {
        tryTransitionFromIdle(StorageOperationState.CalculatingStorage) ?: return null
        return scope.launch {
            executeStorageCalculation()
        }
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

    fun exportBackup(uri: Uri): Job? {
        val startState = tryTransitionFromIdle(StorageOperationState.Exporting) ?: return null
        return scope.launch {
            try {
                cloudSyncRepository.exportBackup(uri, startState.exportScope)
                resetOperationIf<StorageOperationState.Exporting>()
                emitMessage(R.string.data_backup_export_success)
            } catch (e: CancellationException) {
                throw e
            } catch (err: Exception) {
                resetOperationIf<StorageOperationState.Exporting>()
                emitMessage(R.string.data_backup_export_failed, err.describe())
            } finally {
                resetOperationIf<StorageOperationState.Exporting>()
            }
        }
    }

    fun prepareRestore(uri: Uri): Job? {
        tryTransitionFromIdle(StorageOperationState.PreparingRestore) ?: return null
        return scope.launch {
            try {
                val summary = cloudSyncRepository.readBackupSummary(uri)
                if (summary == null) {
                    resetOperationIf<StorageOperationState.PreparingRestore>()
                    emitMessage(R.string.data_backup_invalid_file)
                } else {
                    _uiState.update { current ->
                        current.copy(
                            operation = StorageOperationState.AwaitingRestoreConfirmation(
                                uri = uri,
                                summary = summary,
                                scope = DataScopeOptions.ALL
                            )
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                resetOperationIf<StorageOperationState.PreparingRestore>()
                emitMessage(R.string.data_backup_invalid_file)
            } finally {
                resetOperationIf<StorageOperationState.PreparingRestore>()
            }
        }
    }

    fun confirmRestore(): Job? {
        val awaiting = tryStartRestore() ?: return null
        return scope.launch {
            var restoreSucceeded = false
            try {
                val result = cloudSyncRepository.restoreLocalBackup(awaiting.uri, awaiting.scope)
                _uiState.update { current ->
                    current.copy(operation = StorageOperationState.CalculatingStorage)
                }
                when {
                    result.restoredBookCount > 0 ->
                        emitPluralMessage(R.plurals.data_backup_restore_success_books, result.restoredBookCount)
                    else ->
                        emitMessage(R.string.data_backup_restore_success)
                }
                restoreSucceeded = true
            } catch (e: CancellationException) {
                throw e
            } catch (err: Exception) {
                resetOperationIf<StorageOperationState.Restoring>(target = awaiting)
                emitMessage(R.string.data_backup_restore_failed, err.describe())
            } finally {
                if (!restoreSucceeded) {
                    resetOperationIf<StorageOperationState.Restoring>(target = awaiting)
                }
            }
            if (restoreSucceeded) {
                executeStorageCalculation()
            }
        }
    }

    fun cancelRestore() {
        resetOperationIf<StorageOperationState.AwaitingRestoreConfirmation>()
    }

    fun clearCache(): Job? = runCleanupAndRefresh(
        operation = StorageOperationState.CleaningCache,
        failureLogMessage = "Failed to clear temporary cache",
    ) {
        val freedBytes = storageInspector.clearTemporaryCache()
        if (freedBytes > 0L) {
            StorageUiEvent.ShowSnackbar(R.string.data_backup_cache_cleared, freedBytes.formatFileSize())
        } else {
            StorageUiEvent.ShowSnackbar(R.string.data_backup_cache_already_empty)
        }
    }

    fun clearOnlineCache(): Job? = runCleanupAndRefresh(
        operation = StorageOperationState.CleaningOnlineCache,
        failureLogMessage = "Failed to clear online reading cache",
    ) {
        val freedBytes = storageInspector.clearOnlineReadingCache()
        if (freedBytes > 0L) {
            StorageUiEvent.ShowSnackbar(R.string.data_backup_online_cache_cleared, freedBytes.formatFileSize())
        } else {
            StorageUiEvent.ShowSnackbar(R.string.data_backup_online_cache_already_empty)
        }
    }

    fun cleanOrphanCovers(): Job? = runCleanupAndRefresh(
        operation = StorageOperationState.CleaningCovers,
        failureLogMessage = "Failed to clean orphan covers",
    ) {
        val result = storageInspector.cleanOrphanCovers()
        if (result.deletedCount > 0) {
            StorageUiEvent.ShowPluralSnackbar(
                messageRes = R.plurals.data_backup_orphan_covers_cleaned,
                quantity = result.deletedCount,
                arg = result.freedBytes.formatFileSize(),
            )
        } else {
            StorageUiEvent.ShowSnackbar(R.string.data_backup_no_orphan_covers)
        }
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        scope.launch {
            localBackupSettingsStore.updateAutoBackupEnabled(enabled)
            localAutoBackupManager.syncWorkSchedule()
        }
    }

    fun setAutoBackupDirectory(uri: Uri) {
        scope.launch {
            autoBackupDirMutex.withLock {
                val granted = withContext(Dispatchers.IO) {
                    localAutoBackupManager.takePersistableDirectoryPermission(uri)
                }
                if (!granted) {
                    emitMessage(R.string.data_backup_auto_folder_permission_error)
                    return@withLock
                }
                val previousUriString = localBackupSettingsStore.settingsFlow.first().directoryUri
                val displayName = withContext(Dispatchers.IO) {
                    if (previousUriString.isNotBlank() && previousUriString != uri.toString()) {
                        try {
                            localAutoBackupManager.releasePersistableDirectoryPermission(previousUriString.toUri())
                        } catch (e: SecurityException) {
                            Log.w(TAG, "Failed to release previous auto-backup directory permission", e)
                        }
                    }
                    localAutoBackupManager.resolveDirectoryDisplayName(uri)
                }
                localBackupSettingsStore.updateDirectory(uri.toString(), displayName)
                localAutoBackupManager.syncWorkSchedule()
            }
        }
    }

    fun setAutoBackupInterval(interval: AutoBackupInterval) {
        scope.launch {
            localBackupSettingsStore.updateInterval(interval)
            localAutoBackupManager.syncWorkSchedule()
        }
    }

    fun setAutoBackupRetention(count: Int) {
        scope.launch {
            localBackupSettingsStore.updateMaxRetainedBackups(count)
        }
    }

    fun setAutoBackupScope(scope: DataScopeOptions) {
        this.scope.launch {
            localBackupSettingsStore.updateScope(scope)
        }
    }

    fun runAutoBackupNow(): Job? {
        tryTransitionFromIdle(StorageOperationState.AutoBackupRunning) ?: return null
        return this.scope.launch {
            try {
                localAutoBackupManager.runBackupNow()
                    .onSuccess { fileName ->
                        emitMessage(R.string.data_backup_auto_run_success, fileName)
                    }
                    .onFailure { err ->
                        if (err is CancellationException) throw err
                        emitMessage(R.string.data_backup_auto_run_failed, err.describe())
                    }
            } finally {
                resetOperationIf<StorageOperationState.AutoBackupRunning>()
            }
        }
    }

    private fun runCleanupAndRefresh(
        operation: StorageOperationState,
        failureLogMessage: String,
        action: suspend () -> StorageUiEvent,
    ): Job? {
        tryTransitionFromIdle(operation) ?: return null
        return scope.launch {
            var succeeded = false
            try {
                val event = action()
                _uiState.update { current ->
                    current.copy(operation = StorageOperationState.CalculatingStorage)
                }
                _events.trySend(event)
                succeeded = true
            } catch (e: CancellationException) {
                throw e
            } catch (err: Exception) {
                Log.w(TAG, failureLogMessage, err)
                resetExactOperation(operation)
                emitMessage(R.string.data_backup_storage_operation_failed, err.describe())
            } finally {
                if (!succeeded) {
                    resetExactOperation(operation)
                }
            }
            if (succeeded) {
                executeStorageCalculation()
            }
        }
    }

    private suspend fun executeStorageCalculation() {
        try {
            val breakdown = storageInspector.queryStorageBreakdown()
            _uiState.update { current ->
                current.copy(
                    storageBreakdown = breakdown,
                    operation = if (current.operation is StorageOperationState.CalculatingStorage) {
                        StorageOperationState.Idle
                    } else {
                        current.operation
                    }
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (err: Exception) {
            Log.w(TAG, "Failed to query storage breakdown", err)
            resetOperationIf<StorageOperationState.CalculatingStorage>()
            emitMessage(R.string.data_backup_storage_operation_failed, err.describe())
        } finally {
            resetOperationIf<StorageOperationState.CalculatingStorage>()
        }
    }

    private fun resetExactOperation(
        expected: StorageOperationState,
        target: StorageOperationState = StorageOperationState.Idle,
    ) {
        _uiState.update { current ->
            if (current.operation == expected) {
                current.copy(operation = target)
            } else {
                current
            }
        }
    }

    private inline fun <reified T : StorageOperationState> resetOperationIf(
        target: StorageOperationState = StorageOperationState.Idle
    ) {
        _uiState.update { current ->
            if (current.operation is T) {
                current.copy(operation = target)
            } else {
                current
            }
        }
    }

    private fun tryTransitionFromIdle(target: StorageOperationState): StorageSettingsUiState? {
        val current = _uiState.value
        if (current.operation !is StorageOperationState.Idle) return null
        val next = current.copy(operation = target)
        return if (_uiState.compareAndSet(current, next)) current else null
    }

    private fun tryStartRestore(): StorageOperationState.AwaitingRestoreConfirmation? {
        val current = _uiState.value
        val awaiting = current.operation as? StorageOperationState.AwaitingRestoreConfirmation ?: return null
        val next = current.copy(
            operation = StorageOperationState.Restoring(
                uri = awaiting.uri,
                summary = awaiting.summary,
                scope = awaiting.scope
            )
        )
        return if (_uiState.compareAndSet(current, next)) awaiting else null
    }

    private companion object {
        const val TAG = "StorageSettingsVM"
    }
}
