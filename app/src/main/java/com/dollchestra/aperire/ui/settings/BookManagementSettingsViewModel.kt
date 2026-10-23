package com.dollchestra.aperire.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.repository.RepositoryProvider
import com.dollchestra.aperire.domain.model.settings.BookManagementSettings
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 书籍管理与存储设置页面的 ViewModel。
 */
class BookManagementSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val ingestionPipeline = RepositoryProvider.bookIngestionPipeline(application)
    private val settingsStore = RepositoryProvider.bookManagementSettingsStore(application)

    val settings: StateFlow<BookManagementSettings> = settingsStore.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = BookManagementSettings()
    )

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _scanMessageEvent = MutableSharedFlow<String>()
    val scanMessageEvent: SharedFlow<String> = _scanMessageEvent.asSharedFlow()

    fun addScanDirectory(path: String) {
        viewModelScope.launch {
            settingsStore.addScanDirectory(path)
        }
    }

    fun removeScanDirectory(path: String) {
        viewModelScope.launch {
            settingsStore.removeScanDirectory(path)
        }
    }

    fun addExcludedDirectory(path: String) {
        viewModelScope.launch {
            settingsStore.addExcludedDirectory(path)
        }
    }

    fun removeExcludedDirectory(path: String) {
        viewModelScope.launch {
            settingsStore.removeExcludedDirectory(path)
        }
    }

    fun toggleExtension(ext: String) {
        viewModelScope.launch {
            settingsStore.toggleSupportedExtension(ext)
        }
    }

    fun setMinFileSizeKb(sizeKb: Int) {
        viewModelScope.launch {
            settingsStore.updateMinFileSizeKb(sizeKb)
        }
    }

    fun setAutoScanOnLaunch(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateAutoScanOnLaunch(enabled)
        }
    }

    fun setSingleFileDirectImport(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateSingleFileDirectImport(enabled)
        }
    }

    /**
     * 手动触发全量目录扫描与新书自动入库任务。
     */
    fun triggerScanNow() {
        if (_isScanning.value) return
        viewModelScope.launch {
            _isScanning.value = true
            try {
                val currentSettings = settingsStore.settingsFlow.first()
                val count = ingestionPipeline.scanAndImport(currentSettings)
                val now = System.currentTimeMillis()
                settingsStore.updateLastScanTimestamp(now)
                _scanMessageEvent.emit("SCAN_COMPLETED:$count")
            } catch (_: SecurityException) {
                _scanMessageEvent.emit("SCAN_PERMISSION_REVOKED")
            } finally {
                _isScanning.value = false
            }
        }
    }
}
