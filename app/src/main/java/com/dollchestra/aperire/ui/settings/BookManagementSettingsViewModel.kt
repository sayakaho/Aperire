package com.dollchestra.aperire.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.repository.RepositoryProvider
import com.dollchestra.aperire.domain.model.BookManagementSettings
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
 *
 * 职责与业务边界：
 * - 响应式管理扫描目录列表、黑名单排除目录、支持格式拓展名筛选；
 * - 配置最小过滤文件大小（KB）、启动自动扫描以及单文件直接导入开关；
 * - 驱动“立即扫描”任务并向外派发扫描结果或权限失效事件（[scanMessageEvent]）；
 * - 不负责书架分类视图或阅读器内部渲染。
 *
 * 生命周期与托管约束：
 * - 依附于 [BookManagementSettingsRoute] 页面条目导航栈托管。
 *
 * 并发与线程安全模型：
 * - 在 `viewModelScope` 协程内调度，扫描入库任务在后台执行，扫描进度与结果通过只读 Flow 派发。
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

    /**
     * 添加扫描目录路径（支持 URI 字符串或绝对路径）。
     *
     * @param path 目标目录路径
     */
    fun addScanDirectory(path: String) {
        viewModelScope.launch {
            settingsStore.addScanDirectory(path)
        }
    }

    /**
     * 移除指定的扫描目录。
     *
     * @param path 待移除的目录路径
     */
    fun removeScanDirectory(path: String) {
        viewModelScope.launch {
            settingsStore.removeScanDirectory(path)
        }
    }

    /**
     * 添加排除目录（黑名单）。
     *
     * @param path 目标排除路径
     */
    fun addExcludedDirectory(path: String) {
        viewModelScope.launch {
            settingsStore.addExcludedDirectory(path)
        }
    }

    /**
     * 移除排除目录。
     *
     * @param path 待移除的排除路径
     */
    fun removeExcludedDirectory(path: String) {
        viewModelScope.launch {
            settingsStore.removeExcludedDirectory(path)
        }
    }

    /**
     * 切换指定格式扩展名的支持状态（如 epub / txt）。
     *
     * @param ext 目标扩展名
     */
    fun toggleExtension(ext: String) {
        viewModelScope.launch {
            settingsStore.toggleSupportedExtension(ext)
        }
    }

    /**
     * 更新扫描过滤的最小文件大小阈值（单位：KB）。
     *
     * @param sizeKb 最小文件大小
     */
    fun setMinFileSizeKb(sizeKb: Int) {
        viewModelScope.launch {
            settingsStore.updateMinFileSizeKb(sizeKb)
        }
    }

    /**
     * 更新应用冷启动时是否自动扫描配置目录。
     *
     * @param enabled 是否开启
     */
    fun setAutoScanOnLaunch(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateAutoScanOnLaunch(enabled)
        }
    }

    /**
     * 更新通过外部文件管理器选择单个文件时是否直接跳过确认底栏极速入库。
     *
     * @param enabled 是否开启
     */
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
