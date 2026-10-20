package com.dollchestra.aperire.data.datastore

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.model.BookFormat
import com.dollchestra.aperire.domain.model.BookManagementSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.bookManagementDataStore by preferencesDataStore(name = "book_management_settings")

class BookManagementSettingsStore(private val context: Context) {

    private object Keys {
        val SCAN_DIRECTORIES = stringPreferencesKey("scan_directories")
        val EXCLUDED_DIRECTORIES = stringPreferencesKey("excluded_directories")
        val SUPPORTED_EXTENSIONS = stringSetPreferencesKey("supported_extensions")
        val MIN_FILE_SIZE_KB = intPreferencesKey("min_file_size_kb")
        val AUTO_SCAN_ON_LAUNCH = booleanPreferencesKey("auto_scan_on_launch")
        val SINGLE_FILE_DIRECT_IMPORT = booleanPreferencesKey("single_file_direct_import")
        val LAST_SCAN_TIMESTAMP = longPreferencesKey("last_scan_timestamp")
    }

    val settingsFlow: Flow<BookManagementSettings> = context.bookManagementDataStore.data.map { preferences ->
        val scanDirsStr = preferences[Keys.SCAN_DIRECTORIES]
        val scanDirectories = if (scanDirsStr.isNullOrEmpty()) {
            emptyList()
        } else {
            scanDirsStr.split("\n").filter { it.isNotBlank() }
        }

        val excludedDirsStr = preferences[Keys.EXCLUDED_DIRECTORIES]
        val excludedDirectories = if (excludedDirsStr.isNullOrEmpty()) {
            emptyList()
        } else {
            excludedDirsStr.split("\n").filter { it.isNotBlank() }
        }

        val supportedExts = preferences[Keys.SUPPORTED_EXTENSIONS] ?: BookFormat.DEFAULT_EXTENSIONS
        val minFileSizeKb = preferences[Keys.MIN_FILE_SIZE_KB] ?: 0
        val autoScanOnLaunch = preferences[Keys.AUTO_SCAN_ON_LAUNCH] ?: true
        val singleFileDirectImport = preferences[Keys.SINGLE_FILE_DIRECT_IMPORT] ?: true
        val lastScanTimestamp = preferences[Keys.LAST_SCAN_TIMESTAMP] ?: 0L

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

    suspend fun addScanDirectory(path: String) {
        context.bookManagementDataStore.edit { preferences ->
            val current = preferences[Keys.SCAN_DIRECTORIES]?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()
            if (!current.contains(path)) {
                preferences[Keys.SCAN_DIRECTORIES] = (current + path).joinToString("\n")
            }
        }
    }

    suspend fun removeScanDirectory(path: String) {
        context.bookManagementDataStore.edit { preferences ->
            val current = preferences[Keys.SCAN_DIRECTORIES]?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()
            preferences[Keys.SCAN_DIRECTORIES] = current.filter { it != path }.joinToString("\n")
        }
    }

    suspend fun addExcludedDirectory(path: String) {
        context.bookManagementDataStore.edit { preferences ->
            val current = preferences[Keys.EXCLUDED_DIRECTORIES]?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()
            if (!current.contains(path)) {
                preferences[Keys.EXCLUDED_DIRECTORIES] = (current + path).joinToString("\n")
            }
        }
    }

    suspend fun removeExcludedDirectory(path: String) {
        context.bookManagementDataStore.edit { preferences ->
            val current = preferences[Keys.EXCLUDED_DIRECTORIES]?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()
            preferences[Keys.EXCLUDED_DIRECTORIES] = current.filter { it != path }.joinToString("\n")
        }
    }

    suspend fun toggleSupportedExtension(ext: String) {
        context.bookManagementDataStore.edit { preferences ->
            val current = preferences[Keys.SUPPORTED_EXTENSIONS] ?: BookFormat.DEFAULT_EXTENSIONS
            val updated = if (current.contains(ext)) {
                // 保证至少选中一个扩展名
                if (current.size > 1) current - ext else current
            } else {
                current + ext
            }
            preferences[Keys.SUPPORTED_EXTENSIONS] = updated
        }
    }

    suspend fun updateMinFileSizeKb(sizeKb: Int) {
        context.bookManagementDataStore.edit { preferences ->
            preferences[Keys.MIN_FILE_SIZE_KB] = sizeKb
        }
    }

    suspend fun updateAutoScanOnLaunch(enabled: Boolean) {
        context.bookManagementDataStore.edit { preferences ->
            preferences[Keys.AUTO_SCAN_ON_LAUNCH] = enabled
        }
    }

    suspend fun updateSingleFileDirectImport(enabled: Boolean) {
        context.bookManagementDataStore.edit { preferences ->
            preferences[Keys.SINGLE_FILE_DIRECT_IMPORT] = enabled
        }
    }

    suspend fun updateLastScanTimestamp(timestamp: Long) {
        context.bookManagementDataStore.edit { preferences ->
            preferences[Keys.LAST_SCAN_TIMESTAMP] = timestamp
        }
    }

    /**
     * 更新跨设备通用的书籍管理偏好（不同步设备强耦合的本地扫描目录 URI）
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
