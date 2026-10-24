package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.system.SyncSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

private const val DATA_STORE_NAME = "sync_settings"
private val Context.syncSettingsDataStore by preferencesDataStore(name = DATA_STORE_NAME)

/**
 * 远程云端与局域网数据同步范围偏好持久化数据源，管理各业务领域的双向同步策略与传输开关。
 */
class SyncSettingsStore(context: Context) {
    private val context: Context = context.applicationContext

    private object Keys {
        val SYNC_READING_PROGRESS = booleanPreferencesKey("sync_reading_progress")
        val SYNC_ANNOTATIONS = booleanPreferencesKey("sync_annotations")
        val SYNC_CATEGORIES = booleanPreferencesKey("sync_categories")
        val SYNC_HISTORY = booleanPreferencesKey("sync_history")
        val SYNC_SETTINGS = booleanPreferencesKey("sync_settings")
        val SYNC_BOOK_FILES = booleanPreferencesKey("sync_book_files")
        val SYNC_BOOK_FILES_WIFI_ONLY = booleanPreferencesKey("sync_book_files_wifi_only")
    }

    private suspend fun <T> updateKey(key: Preferences.Key<T>, value: T) {
        context.syncSettingsDataStore.edit { prefs ->
            if (prefs[key] == value) return@edit
            prefs[key] = value
        }
    }

    val settingsFlow: Flow<SyncSettings> = context.syncSettingsDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            SyncSettings(
                syncReadingProgress = prefs[Keys.SYNC_READING_PROGRESS] ?: SyncSettings.DEFAULT.syncReadingProgress,
                syncAnnotations = prefs[Keys.SYNC_ANNOTATIONS] ?: SyncSettings.DEFAULT.syncAnnotations,
                syncCategories = prefs[Keys.SYNC_CATEGORIES] ?: SyncSettings.DEFAULT.syncCategories,
                syncHistory = prefs[Keys.SYNC_HISTORY] ?: SyncSettings.DEFAULT.syncHistory,
                syncSettings = prefs[Keys.SYNC_SETTINGS] ?: SyncSettings.DEFAULT.syncSettings,
                syncBookFiles = prefs[Keys.SYNC_BOOK_FILES] ?: SyncSettings.DEFAULT.syncBookFiles,
                syncBookFilesWifiOnly = prefs[Keys.SYNC_BOOK_FILES_WIFI_ONLY] ?: SyncSettings.DEFAULT.syncBookFilesWifiOnly
            )
        }
        .distinctUntilChanged()

    suspend fun updateSettings(settings: SyncSettings) {
        context.syncSettingsDataStore.edit { prefs ->
            if (prefs[Keys.SYNC_READING_PROGRESS] == settings.syncReadingProgress &&
                prefs[Keys.SYNC_ANNOTATIONS] == settings.syncAnnotations &&
                prefs[Keys.SYNC_CATEGORIES] == settings.syncCategories &&
                prefs[Keys.SYNC_HISTORY] == settings.syncHistory &&
                prefs[Keys.SYNC_SETTINGS] == settings.syncSettings &&
                prefs[Keys.SYNC_BOOK_FILES] == settings.syncBookFiles &&
                prefs[Keys.SYNC_BOOK_FILES_WIFI_ONLY] == settings.syncBookFilesWifiOnly
            ) {
                return@edit
            }
            prefs[Keys.SYNC_READING_PROGRESS] = settings.syncReadingProgress
            prefs[Keys.SYNC_ANNOTATIONS] = settings.syncAnnotations
            prefs[Keys.SYNC_CATEGORIES] = settings.syncCategories
            prefs[Keys.SYNC_HISTORY] = settings.syncHistory
            prefs[Keys.SYNC_SETTINGS] = settings.syncSettings
            prefs[Keys.SYNC_BOOK_FILES] = settings.syncBookFiles
            prefs[Keys.SYNC_BOOK_FILES_WIFI_ONLY] = settings.syncBookFilesWifiOnly
        }
    }

    suspend fun updateSyncReadingProgress(enabled: Boolean) = updateKey(Keys.SYNC_READING_PROGRESS, enabled)

    suspend fun updateSyncAnnotations(enabled: Boolean) = updateKey(Keys.SYNC_ANNOTATIONS, enabled)

    suspend fun updateSyncCategories(enabled: Boolean) = updateKey(Keys.SYNC_CATEGORIES, enabled)

    suspend fun updateSyncHistory(enabled: Boolean) = updateKey(Keys.SYNC_HISTORY, enabled)

    suspend fun updateSyncSettings(enabled: Boolean) = updateKey(Keys.SYNC_SETTINGS, enabled)

    suspend fun updateSyncBookFiles(enabled: Boolean) = updateKey(Keys.SYNC_BOOK_FILES, enabled)

    suspend fun updateSyncBookFilesWifiOnly(enabled: Boolean) = updateKey(Keys.SYNC_BOOK_FILES_WIFI_ONLY, enabled)
}
