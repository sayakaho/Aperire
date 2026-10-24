package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.library.BookManagementSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.bookManagementDataStore by preferencesDataStore(name = "book_management_settings")

/**
 * 书籍导入与目录扫描管理偏好持久化数据源。
 *
 * 职责与业务边界：
 * - 负责管理 SAF 授权扫描目录路径列表、排除路径黑名单、过滤文件大小阈值与支持扩展名集合；
 * - 负责启动自扫开关、单文件原位导入偏好与最近扫描完成物理时间戳的持久化；
 * - 不负责遍历 SAF 目录树（由 BookScanner 负责）或书籍沙盒化与实体解析（由 BookIngestionPipeline 负责）。
 *
 * 生命周期与托管约束：
 * - 由应用全局依赖注入容器或 ViewModel 持有，生命周期绑定 Application [Context]。
 *
 * 并发与线程安全模型：
 * - 依托 DataStore 事务保障读写线程安全，内部列表序列化采用原子换行符分隔。
 */
class BookManagementSettingsStore(context: Context) {
    private val context: Context = context.applicationContext

    private object Keys {
        val SCAN_DIRECTORIES = stringPreferencesKey("scan_directories")
        val EXCLUDED_DIRECTORIES = stringPreferencesKey("excluded_directories")
        val SUPPORTED_EXTENSIONS = stringSetPreferencesKey("supported_extensions")
        val MIN_FILE_SIZE_KB = intPreferencesKey("min_file_size_kb")
        val AUTO_SCAN_ON_LAUNCH = booleanPreferencesKey("auto_scan_on_launch")
        val SINGLE_FILE_DIRECT_IMPORT = booleanPreferencesKey("single_file_direct_import")
        val LAST_SCAN_TIMESTAMP = longPreferencesKey("last_scan_timestamp")
    }

    private fun parsePaths(raw: String?): List<String> {
        if (raw.isNullOrEmpty()) return emptyList()
        return raw.split("\n").filter { it.isNotBlank() }
    }

    private fun serializePaths(paths: List<String>): String = paths.joinToString("\n")

    /** 响应式监听书籍管理偏好的流式快照 */
    val settingsFlow: Flow<BookManagementSettings> = context.bookManagementDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            val default = BookManagementSettings()
            val scanDirectories = parsePaths(preferences[Keys.SCAN_DIRECTORIES])
            val excludedDirectories = parsePaths(preferences[Keys.EXCLUDED_DIRECTORIES])
            val supportedExts = preferences[Keys.SUPPORTED_EXTENSIONS] ?: default.supportedExtensions
            val minFileSizeKb = preferences[Keys.MIN_FILE_SIZE_KB] ?: default.minFileSizeKb
            val autoScanOnLaunch = preferences[Keys.AUTO_SCAN_ON_LAUNCH] ?: default.autoScanOnLaunch
            val singleFileDirectImport = preferences[Keys.SINGLE_FILE_DIRECT_IMPORT] ?: default.singleFileDirectImport
            val lastScanTimestamp = preferences[Keys.LAST_SCAN_TIMESTAMP] ?: default.lastScanTimestamp

            BookManagementSettings(
                scanDirectories = scanDirectories,
                excludedDirectories = excludedDirectories,
                supportedExtensions = supportedExts,
                minFileSizeKb = minFileSizeKb,
                autoScanOnLaunch = autoScanOnLaunch,
                singleFileDirectImport = singleFileDirectImport,
                lastScanTimestamp = lastScanTimestamp
            )
        }

    /**
     * 向扫描白名单中新增 SAF 目录路径。
     *
     * @param path 待新增的目录 URI 字符串
     */
    suspend fun addScanDirectory(path: String) {
        val trimmed = path.trim()
        if (trimmed.isEmpty()) return
        context.bookManagementDataStore.edit { preferences ->
            val current = parsePaths(preferences[Keys.SCAN_DIRECTORIES])
            if (!current.contains(trimmed)) {
                preferences[Keys.SCAN_DIRECTORIES] = serializePaths(current + trimmed)
            }
        }
    }

    /**
     * 从扫描白名单中移除指定的 SAF 目录路径。
     *
     * @param path 待移除的目录 URI 字符串
     */
    suspend fun removeScanDirectory(path: String) {
        val trimmed = path.trim()
        if (trimmed.isEmpty()) return
        context.bookManagementDataStore.edit { preferences ->
            val current = parsePaths(preferences[Keys.SCAN_DIRECTORIES])
            if (current.contains(trimmed)) {
                preferences[Keys.SCAN_DIRECTORIES] = serializePaths(current.filter { it != trimmed })
            }
        }
    }

    /**
     * 向排除黑名单中新增子目录路径。
     *
     * @param path 待排除的子目录 URI 或相对路径
     */
    suspend fun addExcludedDirectory(path: String) {
        val trimmed = path.trim()
        if (trimmed.isEmpty()) return
        context.bookManagementDataStore.edit { preferences ->
            val current = parsePaths(preferences[Keys.EXCLUDED_DIRECTORIES])
            if (!current.contains(trimmed)) {
                preferences[Keys.EXCLUDED_DIRECTORIES] = serializePaths(current + trimmed)
            }
        }
    }

    /**
     * 从排除黑名单中移除指定的子目录路径。
     *
     * @param path 待取消排除的子目录路径
     */
    suspend fun removeExcludedDirectory(path: String) {
        val trimmed = path.trim()
        if (trimmed.isEmpty()) return
        context.bookManagementDataStore.edit { preferences ->
            val current = parsePaths(preferences[Keys.EXCLUDED_DIRECTORIES])
            if (current.contains(trimmed)) {
                preferences[Keys.EXCLUDED_DIRECTORIES] = serializePaths(current.filter { it != trimmed })
            }
        }
    }

    /**
     * 切换指定文件扩展名的扫描过滤开关。
     *
     * 内部保证至少保留一个启用的文件扩展名，避免扫描器空转。
     *
     * @param ext 待切换的文件后缀（如 "epub"、"txt"）
     */
    suspend fun toggleSupportedExtension(ext: String) {
        context.bookManagementDataStore.edit { preferences ->
            val current = preferences[Keys.SUPPORTED_EXTENSIONS] ?: BookFormat.DEFAULT_EXTENSIONS
            val updated = if (current.contains(ext)) {
                if (current.size > 1) current - ext else current
            } else {
                current + ext
            }
            preferences[Keys.SUPPORTED_EXTENSIONS] = updated
        }
    }

    /**
     * 更新扫描时允许纳入的书籍最小文件尺寸阈值。
     *
     * @param sizeKb 最小文件大小（单位 KB）
     */
    suspend fun updateMinFileSizeKb(sizeKb: Int) {
        context.bookManagementDataStore.edit { preferences ->
            preferences[Keys.MIN_FILE_SIZE_KB] = sizeKb
        }
    }

    /**
     * 更新应用冷启动时是否自动触发静默扫描。
     *
     * @param enabled 是否开启冷启动自动扫描
     */
    suspend fun updateAutoScanOnLaunch(enabled: Boolean) {
        context.bookManagementDataStore.edit { preferences ->
            preferences[Keys.AUTO_SCAN_ON_LAUNCH] = enabled
        }
    }

    /**
     * 更新外部单文件选择导入时的原位沙盒化偏好。
     *
     * @param enabled 是否开启单文件直接导入
     */
    suspend fun updateSingleFileDirectImport(enabled: Boolean) {
        context.bookManagementDataStore.edit { preferences ->
            preferences[Keys.SINGLE_FILE_DIRECT_IMPORT] = enabled
        }
    }

    /**
     * 更新最近一次全量目录扫描完成的物理毫秒时间戳。
     *
     * @param timestamp 物理毫秒时间戳
     */
    suspend fun updateLastScanTimestamp(timestamp: Long) {
        context.bookManagementDataStore.edit { preferences ->
            preferences[Keys.LAST_SCAN_TIMESTAMP] = timestamp
        }
    }

    /**
     * 写入跨设备通用的便携书籍管理偏好。
     *
     * 仅同步后缀过滤、大小阈值与导入开关，严格不同步设备强绑定的本地 SAF 路径。
     *
     * @param settings 待同步的书籍管理配置快照
     */
    suspend fun updatePortableSettings(settings: BookManagementSettings) {
        context.bookManagementDataStore.edit { preferences ->
            preferences[Keys.SUPPORTED_EXTENSIONS] = settings.supportedExtensions.ifEmpty { BookFormat.DEFAULT_EXTENSIONS }
            preferences[Keys.MIN_FILE_SIZE_KB] = settings.minFileSizeKb
            preferences[Keys.AUTO_SCAN_ON_LAUNCH] = settings.autoScanOnLaunch
            preferences[Keys.SINGLE_FILE_DIRECT_IMPORT] = settings.singleFileDirectImport
        }
    }
}
