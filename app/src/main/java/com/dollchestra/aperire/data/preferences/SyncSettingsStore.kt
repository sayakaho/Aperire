package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.model.settings.SyncSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.syncSettingsDataStore by preferencesDataStore(name = "sync_settings")

/**
 * 远程云端与局域网数据同步范围偏好持久化数据源。
 *
 * 职责与业务边界：
 * - 负责配置哪些数据领域（阅读进度、书签高亮批注、分类结构、阅读历史会话、通用偏好、原始书籍文件）纳入云端双向同步；
 * - 负责管理大文件书籍原始包是否仅在 Wi-Fi 网络下允许同步传输；
 * - 不负责具体的网络请求（由 GoogleDriveClient / WebDavClient 负责）或数据冲突合并（由 SyncCoordinator 负责）。
 *
 * 生命周期与托管约束：
 * - 由全局单例提供者或 ViewModel 依赖持有，生命周期跟随 Application [Context]。
 *
 * 并发与线程安全模型：
 * - 依托 DataStore 内部原子快照与写互斥锁保障并发一致性，支持线程安全调用。
 */
class SyncSettingsStore(private val context: Context) {

    private object Keys {
        val SYNC_READING_PROGRESS = booleanPreferencesKey("sync_reading_progress")
        val SYNC_ANNOTATIONS = booleanPreferencesKey("sync_annotations")
        val SYNC_CATEGORIES = booleanPreferencesKey("sync_categories")
        val SYNC_HISTORY = booleanPreferencesKey("sync_history")
        val SYNC_SETTINGS = booleanPreferencesKey("sync_settings")
        val SYNC_BOOK_FILES = booleanPreferencesKey("sync_book_files")
        val SYNC_BOOK_FILES_WIFI_ONLY = booleanPreferencesKey("sync_book_files_wifi_only")
    }

    /** 响应式监听当前同步配置项的快照流 */
    val settingsFlow: Flow<SyncSettings> = context.syncSettingsDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            SyncSettings(
                syncReadingProgress = prefs[Keys.SYNC_READING_PROGRESS] ?: true,
                syncAnnotations = prefs[Keys.SYNC_ANNOTATIONS] ?: true,
                syncCategories = prefs[Keys.SYNC_CATEGORIES] ?: true,
                syncHistory = prefs[Keys.SYNC_HISTORY] ?: true,
                syncSettings = prefs[Keys.SYNC_SETTINGS] ?: false,
                syncBookFiles = prefs[Keys.SYNC_BOOK_FILES] ?: false,
                syncBookFilesWifiOnly = prefs[Keys.SYNC_BOOK_FILES_WIFI_ONLY] ?: true
            )
        }

    /**
     * 更新阅读进度同步开关。
     *
     * @param enabled 是否同步阅读进度
     */
    suspend fun updateSyncReadingProgress(enabled: Boolean) {
        context.syncSettingsDataStore.edit { prefs ->
            prefs[Keys.SYNC_READING_PROGRESS] = enabled
        }
    }

    /**
     * 更新书签与高亮批注同步开关。
     *
     * @param enabled 是否同步批注数据
     */
    suspend fun updateSyncAnnotations(enabled: Boolean) {
        context.syncSettingsDataStore.edit { prefs ->
            prefs[Keys.SYNC_ANNOTATIONS] = enabled
        }
    }

    /**
     * 更新书架自定义分类结构同步开关。
     *
     * @param enabled 是否同步分类结构
     */
    suspend fun updateSyncCategories(enabled: Boolean) {
        context.syncSettingsDataStore.edit { prefs ->
            prefs[Keys.SYNC_CATEGORIES] = enabled
        }
    }

    /**
     * 更新阅读历史会话记录同步开关。
     *
     * @param enabled 是否同步历史会话
     */
    suspend fun updateSyncHistory(enabled: Boolean) {
        context.syncSettingsDataStore.edit { prefs ->
            prefs[Keys.SYNC_HISTORY] = enabled
        }
    }

    /**
     * 更新阅读与排版偏好设置同步开关。
     *
     * @param enabled 是否同步偏好配置
     */
    suspend fun updateSyncSettings(enabled: Boolean) {
        context.syncSettingsDataStore.edit { prefs ->
            prefs[Keys.SYNC_SETTINGS] = enabled
        }
    }

    /**
     * 更新原始书籍二进制文件同步开关。
     *
     * @param enabled 是否同步图书本体文件
     */
    suspend fun updateSyncBookFiles(enabled: Boolean) {
        context.syncSettingsDataStore.edit { prefs ->
            prefs[Keys.SYNC_BOOK_FILES] = enabled
        }
    }

    /**
     * 更新书籍二进制文件是否仅在 Wi-Fi 下允许同步。
     *
     * @param enabled 是否限制 Wi-Fi 同步
     */
    suspend fun updateSyncBookFilesWifiOnly(enabled: Boolean) {
        context.syncSettingsDataStore.edit { prefs ->
            prefs[Keys.SYNC_BOOK_FILES_WIFI_ONLY] = enabled
        }
    }
}
