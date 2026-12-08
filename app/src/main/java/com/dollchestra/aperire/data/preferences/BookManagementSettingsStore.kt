package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.CloudScanDirectory
import com.dollchestra.aperire.domain.library.DiscoverTabVisibility
import com.dollchestra.aperire.domain.library.ImportSortBy
import com.dollchestra.aperire.domain.library.ImportSortOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException

private const val DATA_STORE_NAME = "book_management_settings"
private val Context.bookManagementDataStore by preferencesDataStore(name = DATA_STORE_NAME)

/**
 * 书籍导入与目录扫描管理偏好持久化数据源，管理 SAF 扫描路径、排除黑名单与支持格式。
 */
class BookManagementSettingsStore(context: Context) {
    private val context: Context = context.applicationContext
    private val cacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val json = Json { ignoreUnknownKeys = true }

    private object Keys {
        val SCAN_DIRECTORIES = stringPreferencesKey("scan_directories")
        val CLOUD_SCAN_DIRECTORIES = stringPreferencesKey("cloud_scan_directories")
        val EXCLUDED_DIRECTORIES = stringPreferencesKey("excluded_directories")
        val SUPPORTED_EXTENSIONS = stringSetPreferencesKey("supported_extensions")
        val MIN_FILE_SIZE_KB = intPreferencesKey("min_file_size_kb")
        val AUTO_SYNC_ON_LAUNCH = booleanPreferencesKey("auto_sync_on_launch")
        val SYNC_CLOUD_ON_REFRESH = booleanPreferencesKey("sync_cloud_on_refresh")
        val SINGLE_FILE_DIRECT_IMPORT = booleanPreferencesKey("single_file_direct_import")
        val IMPORT_GROUP_BY_DIRECTORY = booleanPreferencesKey("import_group_by_directory")
        val IMPORT_SORT_BY = stringPreferencesKey("import_sort_by")
        val IMPORT_SORT_ORDER = stringPreferencesKey("import_sort_order")
        val HIDE_IMPORTED_BOOKS = booleanPreferencesKey("hide_imported_books")
        val DISCOVER_TAB_VISIBILITY = stringPreferencesKey("discover_tab_visibility")
    }

    private fun parseCloudDirectories(raw: String?): List<CloudScanDirectory> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<CloudScanDirectory>>(raw) }.getOrDefault(emptyList())
    }

    private fun parsePaths(raw: String?): List<String> {
        if (raw.isNullOrEmpty()) return emptyList()
        return raw.split("\n").filter { it.isNotBlank() }
    }

    private fun sanitizePath(path: String): String = path.replace("\n", "").replace("\r", "").trim()

    private suspend fun addPath(key: Preferences.Key<String>, path: String) {
        val sanitized = sanitizePath(path)
        if (sanitized.isEmpty()) return
        context.bookManagementDataStore.edit { preferences ->
            val current = parsePaths(preferences[key])
            if (!current.contains(sanitized)) {
                preferences[key] = (current + sanitized).joinToString("\n")
            }
        }
    }

    private suspend fun removePath(key: Preferences.Key<String>, path: String) {
        val sanitized = sanitizePath(path)
        if (sanitized.isEmpty()) return
        context.bookManagementDataStore.edit { preferences ->
            val current = parsePaths(preferences[key])
            if (current.contains(sanitized)) {
                preferences[key] = current.filter { it != sanitized }.joinToString("\n")
            }
        }
    }

    private suspend fun <T> updateKey(key: Preferences.Key<T>, value: T) {
        context.bookManagementDataStore.edit { preferences ->
            if (preferences[key] == value) return@edit
            preferences[key] = value
        }
    }

    val settingsFlow: Flow<BookManagementSettings> = context.bookManagementDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            val scanDirectories = parsePaths(preferences[Keys.SCAN_DIRECTORIES])
            val cloudScanDirectories = parseCloudDirectories(preferences[Keys.CLOUD_SCAN_DIRECTORIES])
            val excludedDirectories = parsePaths(preferences[Keys.EXCLUDED_DIRECTORIES])
            val supportedExts = preferences[Keys.SUPPORTED_EXTENSIONS].orEmpty().ifEmpty { BookFormat.DEFAULT_EXTENSIONS }
            val minFileSizeKb = preferences[Keys.MIN_FILE_SIZE_KB] ?: BookManagementSettings.DEFAULT.minFileSizeKb
            val autoSyncOnLaunch = preferences[Keys.AUTO_SYNC_ON_LAUNCH] ?: BookManagementSettings.DEFAULT.autoSyncOnLaunch
            val syncCloudOnRefresh = preferences[Keys.SYNC_CLOUD_ON_REFRESH] ?: BookManagementSettings.DEFAULT.syncCloudOnRefresh
            val singleFileDirectImport = preferences[Keys.SINGLE_FILE_DIRECT_IMPORT] ?: BookManagementSettings.DEFAULT.singleFileDirectImport
            val importGroupByDirectory = preferences[Keys.IMPORT_GROUP_BY_DIRECTORY] ?: BookManagementSettings.DEFAULT.importGroupByDirectory
            val importSortBy = preferences[Keys.IMPORT_SORT_BY]?.let { runCatching { ImportSortBy.valueOf(it) }.getOrNull() } ?: BookManagementSettings.DEFAULT.importSortBy
            val importSortOrder = preferences[Keys.IMPORT_SORT_ORDER]?.let { runCatching { ImportSortOrder.valueOf(it) }.getOrNull() } ?: BookManagementSettings.DEFAULT.importSortOrder
            val hideImportedBooks = preferences[Keys.HIDE_IMPORTED_BOOKS] ?: BookManagementSettings.DEFAULT.hideImportedBooks
            val discoverTabVisibility = preferences[Keys.DISCOVER_TAB_VISIBILITY]
                ?.let { runCatching { DiscoverTabVisibility.valueOf(it) }.getOrNull() }
                ?: BookManagementSettings.DEFAULT.discoverTabVisibility

            BookManagementSettings(
                scanDirectories = scanDirectories,
                cloudScanDirectories = cloudScanDirectories,
                excludedDirectories = excludedDirectories,
                supportedExtensions = supportedExts,
                minFileSizeKb = minFileSizeKb,
                autoSyncOnLaunch = autoSyncOnLaunch,
                syncCloudOnRefresh = syncCloudOnRefresh,
                singleFileDirectImport = singleFileDirectImport,
                importGroupByDirectory = importGroupByDirectory,
                importSortBy = importSortBy,
                importSortOrder = importSortOrder,
                hideImportedBooks = hideImportedBooks,
                discoverTabVisibility = discoverTabVisibility,
            )
        }
        .distinctUntilChanged()

    val settingsState: StateFlow<BookManagementSettings> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        settingsFlow.stateIn(
            scope = cacheScope,
            started = SharingStarted.Eagerly,
            initialValue = BookManagementSettings.DEFAULT
        )
    }

    fun warmup() {
        settingsState
    }

    suspend fun addScanDirectory(path: String) = addPath(Keys.SCAN_DIRECTORIES, path)

    suspend fun removeScanDirectory(path: String) = removePath(Keys.SCAN_DIRECTORIES, path)

    suspend fun addCloudScanDirectory(directory: CloudScanDirectory) {
        context.bookManagementDataStore.edit { preferences ->
            val current = parseCloudDirectories(preferences[Keys.CLOUD_SCAN_DIRECTORIES])
            val exists = current.any {
                it.serviceType == directory.serviceType && it.remotePathOrId == directory.remotePathOrId
            }
            if (!exists) {
                preferences[Keys.CLOUD_SCAN_DIRECTORIES] = json.encodeToString(current + directory)
            }
        }
    }

    suspend fun removeCloudScanDirectory(directoryId: String) {
        if (directoryId.isBlank()) return
        context.bookManagementDataStore.edit { preferences ->
            val current = parseCloudDirectories(preferences[Keys.CLOUD_SCAN_DIRECTORIES])
            val next = current.filterNot { it.id == directoryId }
            if (next.size != current.size) {
                preferences[Keys.CLOUD_SCAN_DIRECTORIES] = json.encodeToString(next)
            }
        }
    }

    suspend fun addExcludedDirectory(path: String) = addPath(Keys.EXCLUDED_DIRECTORIES, path)

    suspend fun removeExcludedDirectory(path: String) = removePath(Keys.EXCLUDED_DIRECTORIES, path)

    /**
     * 切换指定文件扩展名的扫描过滤开关，至少保留一个扩展名防止扫描器空转。
     */
    suspend fun toggleSupportedExtension(ext: String) {
        val normalized = ext.trim().lowercase()
        if (normalized.isEmpty()) return
        context.bookManagementDataStore.edit { preferences ->
            val current = preferences[Keys.SUPPORTED_EXTENSIONS].orEmpty().ifEmpty { BookFormat.DEFAULT_EXTENSIONS }
            if (current.contains(normalized)) {
                if (current.size <= 1) return@edit
                preferences[Keys.SUPPORTED_EXTENSIONS] = current - normalized
            } else {
                preferences[Keys.SUPPORTED_EXTENSIONS] = current + normalized
            }
        }
    }

    suspend fun updateMinFileSizeKb(sizeKb: Int) = updateKey(Keys.MIN_FILE_SIZE_KB, sizeKb.coerceAtLeast(0))

    suspend fun updateAutoSyncOnLaunch(enabled: Boolean) = updateKey(Keys.AUTO_SYNC_ON_LAUNCH, enabled)

    suspend fun updateSyncCloudOnRefresh(enabled: Boolean) = updateKey(Keys.SYNC_CLOUD_ON_REFRESH, enabled)

    suspend fun updateSingleFileDirectImport(enabled: Boolean) = updateKey(Keys.SINGLE_FILE_DIRECT_IMPORT, enabled)

    suspend fun updateImportGroupByDirectory(enabled: Boolean) = updateKey(Keys.IMPORT_GROUP_BY_DIRECTORY, enabled)

    suspend fun updateImportSortBy(sortBy: ImportSortBy) = updateKey(Keys.IMPORT_SORT_BY, sortBy.name)

    suspend fun updateImportSortOrder(order: ImportSortOrder) = updateKey(Keys.IMPORT_SORT_ORDER, order.name)

    suspend fun updateHideImportedBooks(enabled: Boolean) = updateKey(Keys.HIDE_IMPORTED_BOOKS, enabled)

    suspend fun updateDiscoverTabVisibility(visibility: DiscoverTabVisibility) =
        updateKey(Keys.DISCOVER_TAB_VISIBILITY, visibility.name)

    /**
     * 写入跨设备通用的便携书籍管理偏好，仅同步通用项，排除设备强绑定的本地 SAF 路径。
     */
    suspend fun updatePortableSettings(settings: BookManagementSettings) {
        val target = settings.toPortableSnapshot()
        context.bookManagementDataStore.edit { preferences ->
            if (preferences.toPortableSnapshot() == target) {
                return@edit
            }
            preferences[Keys.SUPPORTED_EXTENSIONS] = target.supportedExtensions
            preferences[Keys.MIN_FILE_SIZE_KB] = target.minFileSizeKb
            preferences[Keys.AUTO_SYNC_ON_LAUNCH] = target.autoSyncOnLaunch
            preferences[Keys.SYNC_CLOUD_ON_REFRESH] = target.syncCloudOnRefresh
            preferences[Keys.SINGLE_FILE_DIRECT_IMPORT] = target.singleFileDirectImport
            preferences[Keys.IMPORT_GROUP_BY_DIRECTORY] = target.importGroupByDirectory
            preferences[Keys.IMPORT_SORT_BY] = target.importSortBy.name
            preferences[Keys.IMPORT_SORT_ORDER] = target.importSortOrder.name
            preferences[Keys.HIDE_IMPORTED_BOOKS] = target.hideImportedBooks
            preferences[Keys.DISCOVER_TAB_VISIBILITY] = target.discoverTabVisibility.name
        }
    }

    private fun Preferences.toPortableSnapshot(): PortableBookManagementSnapshot {
        val defaults = BookManagementSettings.DEFAULT
        return PortableBookManagementSnapshot(
            supportedExtensions = this[Keys.SUPPORTED_EXTENSIONS].orEmpty().ifEmpty { BookFormat.DEFAULT_EXTENSIONS },
            minFileSizeKb = this[Keys.MIN_FILE_SIZE_KB] ?: defaults.minFileSizeKb,
            autoSyncOnLaunch = this[Keys.AUTO_SYNC_ON_LAUNCH] ?: defaults.autoSyncOnLaunch,
            syncCloudOnRefresh = this[Keys.SYNC_CLOUD_ON_REFRESH] ?: defaults.syncCloudOnRefresh,
            singleFileDirectImport = this[Keys.SINGLE_FILE_DIRECT_IMPORT] ?: defaults.singleFileDirectImport,
            importGroupByDirectory = this[Keys.IMPORT_GROUP_BY_DIRECTORY] ?: defaults.importGroupByDirectory,
            importSortBy = parseEnumOrDefault(this[Keys.IMPORT_SORT_BY], defaults.importSortBy),
            importSortOrder = parseEnumOrDefault(this[Keys.IMPORT_SORT_ORDER], defaults.importSortOrder),
            hideImportedBooks = this[Keys.HIDE_IMPORTED_BOOKS] ?: defaults.hideImportedBooks,
            discoverTabVisibility = parseEnumOrDefault(this[Keys.DISCOVER_TAB_VISIBILITY], defaults.discoverTabVisibility),
        )
    }

    private fun BookManagementSettings.toPortableSnapshot(): PortableBookManagementSnapshot =
        PortableBookManagementSnapshot(
            supportedExtensions = supportedExtensions.ifEmpty { BookFormat.DEFAULT_EXTENSIONS },
            minFileSizeKb = minFileSizeKb,
            autoSyncOnLaunch = autoSyncOnLaunch,
            syncCloudOnRefresh = syncCloudOnRefresh,
            singleFileDirectImport = singleFileDirectImport,
            importGroupByDirectory = importGroupByDirectory,
            importSortBy = importSortBy,
            importSortOrder = importSortOrder,
            hideImportedBooks = hideImportedBooks,
            discoverTabVisibility = discoverTabVisibility,
        )

    private inline fun <reified T : Enum<T>> parseEnumOrDefault(raw: String?, default: T): T =
        raw?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: default

    suspend fun resetToDefaults() {
        context.bookManagementDataStore.edit { it.clear() }
    }
}

private data class PortableBookManagementSnapshot(
    val supportedExtensions: Set<String>,
    val minFileSizeKb: Int,
    val autoSyncOnLaunch: Boolean,
    val syncCloudOnRefresh: Boolean,
    val singleFileDirectImport: Boolean,
    val importGroupByDirectory: Boolean,
    val importSortBy: ImportSortBy,
    val importSortOrder: ImportSortOrder,
    val hideImportedBooks: Boolean,
    val discoverTabVisibility: DiscoverTabVisibility,
)
