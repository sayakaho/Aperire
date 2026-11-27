package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.net.Uri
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
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val BYTES_PER_MIB = 1024L * 1024L

sealed interface StorageUiEvent {
    data class ShowSnackbar(@param:StringRes val messageRes: Int, val arg: String? = null) : StorageUiEvent
    data class ShowPluralSnackbar(@param:PluralsRes val messageRes: Int, val quantity: Int) : StorageUiEvent
}

sealed interface StorageOperationState {
    data object Idle : StorageOperationState
    data object CalculatingStorage : StorageOperationState
    data object AutoBackupRunning : StorageOperationState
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
        storageInspector = AppDataRegistry.storageInspector(application),
        cloudSyncRepository = AppDataRegistry.cloudSyncRepository(application),
        localBackupSettingsStore = AppDataRegistry.localBackupSettingsStore(application),
        localAutoBackupManager = AppDataRegistry.localAutoBackupManager(application)
    )

    private val scope: CoroutineScope = coroutineScope ?: viewModelScope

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

    private fun emitPluralMessage(@PluralsRes resId: Int, quantity: Int) {
        _events.trySend(StorageUiEvent.ShowPluralSnackbar(resId, quantity))
    }

    fun refreshStorage(): Job? {
        tryTransitionFromIdle(StorageOperationState.CalculatingStorage) ?: return null
        return scope.launch {
            try {
                executeStorageCalculation()
            } finally {
                resetCalculatingToIdle()
            }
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
                _uiState.update { current ->
                    current.copy(operation = StorageOperationState.Idle)
                }
                emitMessage(R.string.data_backup_export_success)
            } catch (e: CancellationException) {
                throw e
            } catch (err: Exception) {
                _uiState.update { current ->
                    current.copy(operation = StorageOperationState.Idle)
                }
                emitMessage(R.string.data_backup_export_failed, err.describe())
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
    }

    fun prepareRestore(uri: Uri): Job? {
        tryTransitionFromIdle(StorageOperationState.PreparingRestore) ?: return null
        return scope.launch {
            try {
                val snapshot = cloudSyncRepository.readSnapshot(uri)
                if (snapshot == null) {
                    _uiState.update { current ->
                        current.copy(operation = StorageOperationState.Idle)
                    }
                    emitMessage(R.string.data_backup_invalid_file)
                } else {
                    val (json, summary) = snapshot
                    _uiState.update { current ->
                        current.copy(
                            operation = StorageOperationState.AwaitingRestoreConfirmation(
                                json = json,
                                summary = summary,
                                scope = DataScopeOptions.ALL
                            )
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update { current ->
                    current.copy(operation = StorageOperationState.Idle)
                }
                emitMessage(R.string.data_backup_invalid_file)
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
    }

    fun confirmRestore(): Job? {
        val awaiting = tryStartRestore() ?: return null
        return scope.launch {
            var restoreSucceeded = false
            try {
                cloudSyncRepository.restoreLocalSnapshot(awaiting.json, awaiting.scope)
                _uiState.update { current ->
                    current.copy(operation = StorageOperationState.CalculatingStorage)
                }
                emitMessage(R.string.data_backup_restore_success)
                restoreSucceeded = true
            } catch (e: CancellationException) {
                throw e
            } catch (err: Exception) {
                _uiState.update { current ->
                    current.copy(operation = awaiting)
                }
                emitMessage(R.string.data_backup_restore_failed, err.describe())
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
        return scope.launch {
            var cleared = false
            try {
                val freedBytes = storageInspector.clearTemporaryCache()
                val freedMb = (freedBytes / BYTES_PER_MIB).coerceAtLeast(0L)
                _uiState.update { current ->
                    current.copy(operation = StorageOperationState.CalculatingStorage)
                }
                emitMessage(R.string.data_backup_cache_cleared, freedMb.toString())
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
    }

    fun cleanOrphanCovers(): Job? {
        tryTransitionFromIdle(StorageOperationState.CleaningCovers) ?: return null
        return scope.launch {
            var cleaned = false
            try {
                val deletedCount = storageInspector.cleanOrphanCovers()
                _uiState.update { current ->
                    current.copy(operation = StorageOperationState.CalculatingStorage)
                }
                if (deletedCount > 0) {
                    emitPluralMessage(R.plurals.data_backup_orphan_covers_cleaned, deletedCount)
                } else {
                    emitMessage(R.string.data_backup_no_orphan_covers)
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
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        scope.launch {
            localBackupSettingsStore.updateAutoBackupEnabled(enabled)
            localAutoBackupManager.syncWorkSchedule()
        }
    }

    fun setAutoBackupDirectory(uri: Uri) {
        scope.launch {
            val granted = localAutoBackupManager.takePersistableDirectoryPermission(uri)
            if (!granted) {
                emitMessage(R.string.data_backup_auto_folder_permission_error)
                return@launch
            }
            val previousUriString = localBackupSettingsStore.settingsState.value.directoryUri
            if (previousUriString.isNotBlank() && previousUriString != uri.toString()) {
                runCatching {
                    localAutoBackupManager.releasePersistableDirectoryPermission(previousUriString.toUri())
                }
            }
            val displayName = withContext(Dispatchers.IO) {
                localAutoBackupManager.resolveDirectoryDisplayName(uri)
            }
            localBackupSettingsStore.updateDirectory(uri.toString(), displayName)
            localAutoBackupManager.syncWorkSchedule()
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
                _uiState.update { current ->
                    if (current.operation is StorageOperationState.AutoBackupRunning) {
                        current.copy(operation = StorageOperationState.Idle)
                    } else {
                        current
                    }
                }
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
                json = awaiting.json,
                summary = awaiting.summary,
                scope = awaiting.scope
            )
        )
        return if (_uiState.compareAndSet(current, next)) awaiting else null
    }
}

private fun Throwable.describe(): String =
    localizedMessage?.takeIf { it.isNotBlank() }
        ?: message?.takeIf { it.isNotBlank() }
        ?: javaClass.simpleName
