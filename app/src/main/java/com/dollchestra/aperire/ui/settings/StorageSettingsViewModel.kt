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
import com.dollchestra.aperire.domain.system.BackupSnapshotSummary
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.domain.system.StorageBreakdown
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class StorageSettingsUiState(
    val storageBreakdown: StorageBreakdown = StorageBreakdown(),
    val storageCategories: List<StorageCategoryItem> = defaultStorageCategories(),
    val isCalculatingStorage: Boolean = false,
    val isExporting: Boolean = false,
    val isRestoring: Boolean = false,
    val isCleaningCache: Boolean = false,
    val isCleaningCovers: Boolean = false,
    val exportScope: DataScopeOptions = DataScopeOptions.ALL,
    val pendingRestoreJson: String? = null,
    val pendingRestoreSummary: BackupSnapshotSummary? = null,
    val restoreScope: DataScopeOptions = DataScopeOptions.ALL,
    val userMessage: UiMessage? = null
)

/**
 * 本地物理存储分析与数据备份恢复状态机。
 */
class StorageSettingsViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val storageInspector = AppDataRegistry.storageInspector(application)
    private val syncCoordinator = AppDataRegistry.syncCoordinator(application)
    private val bookRepository = AppDataRegistry.bookRepository(application)

    private val _uiState = MutableStateFlow(StorageSettingsUiState())
    val uiState: StateFlow<StorageSettingsUiState> = _uiState.asStateFlow()

    init {
        refreshStorage()
    }

    fun refreshStorage() {
        viewModelScope.launch {
            _uiState.update { it.copy(isCalculatingStorage = true) }
            val breakdown = storageInspector.queryStorageBreakdown()
            _uiState.update {
                it.copy(
                    storageBreakdown = breakdown,
                    storageCategories = breakdown.toStorageCategories(),
                    isCalculatingStorage = false
                )
            }
        }
    }

    fun updateExportScope(scope: DataScopeOptions) {
        _uiState.update { it.copy(exportScope = scope) }
    }

    fun updateRestoreScope(scope: DataScopeOptions) {
        _uiState.update { it.copy(restoreScope = scope) }
    }

    fun exportBackup(uri: Uri, context: Context) {
        if (_uiState.value.isExporting) return
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            runCatching {
                val payload = syncCoordinator.buildSnapshotPayload(_uiState.value.exportScope)
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(payload.toByteArray(Charsets.UTF_8))
                } ?: error("Failed to open output stream")
            }.onSuccess {
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        userMessage = UiMessage(R.string.data_backup_export_success)
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        userMessage = UiMessage(R.string.data_backup_export_failed, err.localizedMessage)
                    )
                }
            }
        }
    }

    fun prepareRestore(uri: Uri, context: Context) {
        viewModelScope.launch {
            val jsonContent = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.getOrNull()

            if (jsonContent.isNullOrBlank()) {
                _uiState.update { it.copy(userMessage = UiMessage(R.string.data_backup_invalid_file)) }
                return@launch
            }

            val summary = runCatching {
                syncCoordinator.parseSnapshotSummary(jsonContent)
            }.getOrNull()

            if (summary == null) {
                _uiState.update { it.copy(userMessage = UiMessage(R.string.data_backup_invalid_file)) }
            } else {
                _uiState.update {
                    it.copy(
                        pendingRestoreJson = jsonContent,
                        pendingRestoreSummary = summary,
                        restoreScope = DataScopeOptions.ALL
                    )
                }
            }
        }
    }

    fun confirmRestore() {
        val json = _uiState.value.pendingRestoreJson ?: return
        val scope = _uiState.value.restoreScope
        if (_uiState.value.isRestoring) return

        viewModelScope.launch {
            _uiState.update { it.copy(isRestoring = true) }
            runCatching {
                syncCoordinator.restoreLocalSnapshot(json, scope)
            }.onSuccess {
                _uiState.update {
                    it.copy(
                        isRestoring = false,
                        pendingRestoreJson = null,
                        pendingRestoreSummary = null,
                        userMessage = UiMessage(R.string.data_backup_restore_success)
                    )
                }
                refreshStorage()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isRestoring = false,
                        userMessage = UiMessage(R.string.data_backup_restore_failed, err.localizedMessage)
                    )
                }
            }
        }
    }

    fun cancelRestore() {
        _uiState.update {
            it.copy(
                pendingRestoreJson = null,
                pendingRestoreSummary = null
            )
        }
    }

    fun clearCache() {
        if (_uiState.value.isCleaningCache) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCleaningCache = true) }
            val freedBytes = storageInspector.clearTemporaryCache()
            val freedMb = (freedBytes / (1024 * 1024)).coerceAtLeast(0)
            _uiState.update {
                it.copy(
                    isCleaningCache = false,
                    userMessage = UiMessage(R.string.data_backup_cache_cleared, "${freedMb}MB")
                )
            }
            refreshStorage()
        }
    }

    fun cleanOrphanCovers() {
        if (_uiState.value.isCleaningCovers) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCleaningCovers = true) }
            val activeUuids = bookRepository.getAllBooks().first().map { it.bookUuid }.toSet()
            val deletedCount = storageInspector.cleanOrphanCovers(activeUuids)
            val msg = if (deletedCount > 0) {
                UiMessage(R.string.data_backup_orphan_covers_cleaned, deletedCount.toString())
            } else {
                UiMessage(R.string.data_backup_no_orphan_covers)
            }
            _uiState.update {
                it.copy(
                    isCleaningCovers = false,
                    userMessage = msg
                )
            }
            refreshStorage()
        }
    }

    fun clearUserMessage() {
        _uiState.update { it.copy(userMessage = null) }
    }

    private fun StorageBreakdown.toStorageCategories(): List<StorageCategoryItem> = listOf(
        StorageCategoryItem(
            id = "books",
            nameRes = R.string.storage_category_books,
            bytes = bookBytes,
            color = Color(0xFF6B9B62),
            icon = Icons.AutoMirrored.Filled.MenuBook
        ),
        StorageCategoryItem(
            id = "covers",
            nameRes = R.string.storage_category_covers,
            bytes = coverBytes,
            color = Color(0xFF5A8E94),
            icon = Icons.Default.Image
        ),
        StorageCategoryItem(
            id = "records",
            nameRes = R.string.storage_category_records,
            bytes = databaseBytes,
            color = Color(0xFF546F52),
            icon = Icons.Default.Bookmark
        ),
        StorageCategoryItem(
            id = "app_data",
            nameRes = R.string.storage_category_app_data,
            bytes = cacheBytes,
            color = Color(0xFF7A8673),
            icon = Icons.Default.Settings
        )
    )
}
