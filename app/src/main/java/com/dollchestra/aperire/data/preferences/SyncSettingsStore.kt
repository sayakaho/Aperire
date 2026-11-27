package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.system.AutoSyncInterval
import com.dollchestra.aperire.domain.system.DataScopeOptions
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
        val AUTO_SYNC_ENABLED = booleanPreferencesKey("auto_sync_enabled")
        val AUTO_SYNC_ON_APP_START = booleanPreferencesKey("auto_sync_on_app_start")
        val AUTO_SYNC_ON_EXIT_READER = booleanPreferencesKey("auto_sync_on_exit_reader")
        val AUTO_SYNC_WIFI_ONLY = booleanPreferencesKey("auto_sync_wifi_only")
        val AUTO_SYNC_INTERVAL = stringPreferencesKey("auto_sync_interval")
        val AUTO_SYNC_SCOPE_PROGRESS = booleanPreferencesKey("auto_sync_scope_progress")
        val AUTO_SYNC_SCOPE_ANNOTATIONS = booleanPreferencesKey("auto_sync_scope_annotations")
        val AUTO_SYNC_SCOPE_CATEGORIES = booleanPreferencesKey("auto_sync_scope_categories")
        val AUTO_SYNC_SCOPE_HISTORY = booleanPreferencesKey("auto_sync_scope_history")
        val AUTO_SYNC_SCOPE_SETTINGS = booleanPreferencesKey("auto_sync_scope_settings")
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
            val defaultAutoScope = SyncSettings.DEFAULT_AUTO_SYNC_SCOPE
            val autoSyncScope = DataScopeOptions(
                readingProgress = prefs[Keys.AUTO_SYNC_SCOPE_PROGRESS] ?: defaultAutoScope.readingProgress,
                annotations = prefs[Keys.AUTO_SYNC_SCOPE_ANNOTATIONS] ?: defaultAutoScope.annotations,
                categories = prefs[Keys.AUTO_SYNC_SCOPE_CATEGORIES] ?: defaultAutoScope.categories,
                readingHistory = prefs[Keys.AUTO_SYNC_SCOPE_HISTORY] ?: defaultAutoScope.readingHistory,
                settings = prefs[Keys.AUTO_SYNC_SCOPE_SETTINGS] ?: defaultAutoScope.settings
            )
            SyncSettings(
                syncReadingProgress = prefs[Keys.SYNC_READING_PROGRESS] ?: SyncSettings.DEFAULT.syncReadingProgress,
                syncAnnotations = prefs[Keys.SYNC_ANNOTATIONS] ?: SyncSettings.DEFAULT.syncAnnotations,
                syncCategories = prefs[Keys.SYNC_CATEGORIES] ?: SyncSettings.DEFAULT.syncCategories,
                syncHistory = prefs[Keys.SYNC_HISTORY] ?: SyncSettings.DEFAULT.syncHistory,
                syncSettings = prefs[Keys.SYNC_SETTINGS] ?: SyncSettings.DEFAULT.syncSettings,
                autoSyncEnabled = prefs[Keys.AUTO_SYNC_ENABLED] ?: SyncSettings.DEFAULT.autoSyncEnabled,
                autoSyncOnAppStart = prefs[Keys.AUTO_SYNC_ON_APP_START] ?: SyncSettings.DEFAULT.autoSyncOnAppStart,
                autoSyncOnExitReader = prefs[Keys.AUTO_SYNC_ON_EXIT_READER] ?: SyncSettings.DEFAULT.autoSyncOnExitReader,
                autoSyncWifiOnly = prefs[Keys.AUTO_SYNC_WIFI_ONLY] ?: SyncSettings.DEFAULT.autoSyncWifiOnly,
                autoSyncInterval = prefs[Keys.AUTO_SYNC_INTERVAL]?.let { raw ->
                    runCatching { AutoSyncInterval.valueOf(raw) }.getOrNull()
                } ?: SyncSettings.DEFAULT.autoSyncInterval,
                autoSyncScope = autoSyncScope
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
                prefs[Keys.AUTO_SYNC_ENABLED] == settings.autoSyncEnabled &&
                prefs[Keys.AUTO_SYNC_ON_APP_START] == settings.autoSyncOnAppStart &&
                prefs[Keys.AUTO_SYNC_ON_EXIT_READER] == settings.autoSyncOnExitReader &&
                prefs[Keys.AUTO_SYNC_WIFI_ONLY] == settings.autoSyncWifiOnly &&
                prefs[Keys.AUTO_SYNC_INTERVAL] == settings.autoSyncInterval.name &&
                prefs[Keys.AUTO_SYNC_SCOPE_PROGRESS] == settings.autoSyncScope.readingProgress &&
                prefs[Keys.AUTO_SYNC_SCOPE_ANNOTATIONS] == settings.autoSyncScope.annotations &&
                prefs[Keys.AUTO_SYNC_SCOPE_CATEGORIES] == settings.autoSyncScope.categories &&
                prefs[Keys.AUTO_SYNC_SCOPE_HISTORY] == settings.autoSyncScope.readingHistory &&
                prefs[Keys.AUTO_SYNC_SCOPE_SETTINGS] == settings.autoSyncScope.settings
            ) {
                return@edit
            }
            prefs[Keys.SYNC_READING_PROGRESS] = settings.syncReadingProgress
            prefs[Keys.SYNC_ANNOTATIONS] = settings.syncAnnotations
            prefs[Keys.SYNC_CATEGORIES] = settings.syncCategories
            prefs[Keys.SYNC_HISTORY] = settings.syncHistory
            prefs[Keys.SYNC_SETTINGS] = settings.syncSettings
            prefs[Keys.AUTO_SYNC_ENABLED] = settings.autoSyncEnabled
            prefs[Keys.AUTO_SYNC_ON_APP_START] = settings.autoSyncOnAppStart
            prefs[Keys.AUTO_SYNC_ON_EXIT_READER] = settings.autoSyncOnExitReader
            prefs[Keys.AUTO_SYNC_WIFI_ONLY] = settings.autoSyncWifiOnly
            prefs[Keys.AUTO_SYNC_INTERVAL] = settings.autoSyncInterval.name
            prefs[Keys.AUTO_SYNC_SCOPE_PROGRESS] = settings.autoSyncScope.readingProgress
            prefs[Keys.AUTO_SYNC_SCOPE_ANNOTATIONS] = settings.autoSyncScope.annotations
            prefs[Keys.AUTO_SYNC_SCOPE_CATEGORIES] = settings.autoSyncScope.categories
            prefs[Keys.AUTO_SYNC_SCOPE_HISTORY] = settings.autoSyncScope.readingHistory
            prefs[Keys.AUTO_SYNC_SCOPE_SETTINGS] = settings.autoSyncScope.settings
        }
    }

    suspend fun updateAutoSyncEnabled(enabled: Boolean) = updateKey(Keys.AUTO_SYNC_ENABLED, enabled)

    suspend fun updateAutoSyncOnAppStart(enabled: Boolean) = updateKey(Keys.AUTO_SYNC_ON_APP_START, enabled)

    suspend fun updateAutoSyncOnExitReader(enabled: Boolean) = updateKey(Keys.AUTO_SYNC_ON_EXIT_READER, enabled)

    suspend fun updateAutoSyncWifiOnly(enabled: Boolean) = updateKey(Keys.AUTO_SYNC_WIFI_ONLY, enabled)

    suspend fun updateAutoSyncInterval(interval: AutoSyncInterval) = updateKey(Keys.AUTO_SYNC_INTERVAL, interval.name)

    suspend fun updateManualSyncScope(scope: DataScopeOptions) {
        context.syncSettingsDataStore.edit { prefs ->
            val current = DataScopeOptions(
                readingProgress = prefs[Keys.SYNC_READING_PROGRESS] ?: SyncSettings.DEFAULT.syncReadingProgress,
                annotations = prefs[Keys.SYNC_ANNOTATIONS] ?: SyncSettings.DEFAULT.syncAnnotations,
                categories = prefs[Keys.SYNC_CATEGORIES] ?: SyncSettings.DEFAULT.syncCategories,
                readingHistory = prefs[Keys.SYNC_HISTORY] ?: SyncSettings.DEFAULT.syncHistory,
                settings = prefs[Keys.SYNC_SETTINGS] ?: SyncSettings.DEFAULT.syncSettings,
            )
            if (current == scope) return@edit
            prefs[Keys.SYNC_READING_PROGRESS] = scope.readingProgress
            prefs[Keys.SYNC_ANNOTATIONS] = scope.annotations
            prefs[Keys.SYNC_CATEGORIES] = scope.categories
            prefs[Keys.SYNC_HISTORY] = scope.readingHistory
            prefs[Keys.SYNC_SETTINGS] = scope.settings
        }
    }

    suspend fun updateAutoSyncScope(scope: DataScopeOptions) {
        context.syncSettingsDataStore.edit { prefs ->
            if (prefs[Keys.AUTO_SYNC_SCOPE_PROGRESS] == scope.readingProgress &&
                prefs[Keys.AUTO_SYNC_SCOPE_ANNOTATIONS] == scope.annotations &&
                prefs[Keys.AUTO_SYNC_SCOPE_CATEGORIES] == scope.categories &&
                prefs[Keys.AUTO_SYNC_SCOPE_HISTORY] == scope.readingHistory &&
                prefs[Keys.AUTO_SYNC_SCOPE_SETTINGS] == scope.settings
            ) {
                return@edit
            }
            prefs[Keys.AUTO_SYNC_SCOPE_PROGRESS] = scope.readingProgress
            prefs[Keys.AUTO_SYNC_SCOPE_ANNOTATIONS] = scope.annotations
            prefs[Keys.AUTO_SYNC_SCOPE_CATEGORIES] = scope.categories
            prefs[Keys.AUTO_SYNC_SCOPE_HISTORY] = scope.readingHistory
            prefs[Keys.AUTO_SYNC_SCOPE_SETTINGS] = scope.settings
        }
    }
}
