package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.system.AutoBackupInterval
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.domain.system.LocalBackupSettings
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
import java.io.IOException

private const val DATA_STORE_NAME = "local_backup_settings"
private val Context.localBackupSettingsDataStore by preferencesDataStore(name = DATA_STORE_NAME)

class LocalBackupSettingsStore(context: Context) {
    private val context: Context = context.applicationContext
    private val cacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private object Keys {
        val AUTO_BACKUP_ENABLED = booleanPreferencesKey("auto_backup_enabled")
        val DIRECTORY_URI = stringPreferencesKey("auto_backup_directory_uri")
        val DIRECTORY_DISPLAY_NAME = stringPreferencesKey("auto_backup_directory_name")
        val INTERVAL = stringPreferencesKey("auto_backup_interval")
        val MAX_RETAINED_BACKUPS = intPreferencesKey("auto_backup_max_retained")
        val LAST_AUTO_BACKUP_TIME = longPreferencesKey("last_auto_backup_time")

        val SCOPE_PROGRESS = booleanPreferencesKey("auto_backup_scope_progress")
        val SCOPE_ANNOTATIONS = booleanPreferencesKey("auto_backup_scope_annotations")
        val SCOPE_CATEGORIES = booleanPreferencesKey("auto_backup_scope_categories")
        val SCOPE_HISTORY = booleanPreferencesKey("auto_backup_scope_history")
        val SCOPE_COVERS = booleanPreferencesKey("auto_backup_scope_covers")
        val SCOPE_SETTINGS = booleanPreferencesKey("auto_backup_scope_settings")
    }

    private suspend fun <T> updateKey(key: Preferences.Key<T>, value: T) {
        context.localBackupSettingsDataStore.edit { prefs ->
            if (prefs[key] == value) return@edit
            prefs[key] = value
        }
    }

    val settingsFlow: Flow<LocalBackupSettings> = context.localBackupSettingsDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            val scope = DataScopeOptions(
                readingProgress = prefs[Keys.SCOPE_PROGRESS] ?: LocalBackupSettings.DEFAULT.scope.readingProgress,
                annotations = prefs[Keys.SCOPE_ANNOTATIONS] ?: LocalBackupSettings.DEFAULT.scope.annotations,
                categories = prefs[Keys.SCOPE_CATEGORIES] ?: LocalBackupSettings.DEFAULT.scope.categories,
                readingHistory = prefs[Keys.SCOPE_HISTORY] ?: LocalBackupSettings.DEFAULT.scope.readingHistory,
                includeCovers = prefs[Keys.SCOPE_COVERS] ?: LocalBackupSettings.DEFAULT.scope.includeCovers,
                settings = prefs[Keys.SCOPE_SETTINGS] ?: LocalBackupSettings.DEFAULT.scope.settings
            )
            LocalBackupSettings(
                autoBackupEnabled = prefs[Keys.AUTO_BACKUP_ENABLED] ?: LocalBackupSettings.DEFAULT.autoBackupEnabled,
                directoryUri = prefs[Keys.DIRECTORY_URI] ?: LocalBackupSettings.DEFAULT.directoryUri,
                directoryDisplayName = prefs[Keys.DIRECTORY_DISPLAY_NAME] ?: LocalBackupSettings.DEFAULT.directoryDisplayName,
                interval = prefs[Keys.INTERVAL]?.let { raw ->
                    runCatching { AutoBackupInterval.valueOf(raw) }.getOrNull()
                } ?: LocalBackupSettings.DEFAULT.interval,
                maxRetainedBackups = (prefs[Keys.MAX_RETAINED_BACKUPS] ?: LocalBackupSettings.DEFAULT.maxRetainedBackups)
                    .coerceAtLeast(1),
                scope = scope,
                lastAutoBackupTime = prefs[Keys.LAST_AUTO_BACKUP_TIME] ?: 0L
            )
        }
        .distinctUntilChanged()

    val settingsState: StateFlow<LocalBackupSettings> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        settingsFlow.stateIn(
            scope = cacheScope,
            started = SharingStarted.Eagerly,
            initialValue = LocalBackupSettings.DEFAULT
        )
    }

    fun warmup() {
        settingsState
    }

    suspend fun updateAutoBackupEnabled(enabled: Boolean) = updateKey(Keys.AUTO_BACKUP_ENABLED, enabled)

    suspend fun updateDirectory(uri: String, displayName: String) {
        context.localBackupSettingsDataStore.edit { prefs ->
            if (prefs[Keys.DIRECTORY_URI] == uri && prefs[Keys.DIRECTORY_DISPLAY_NAME] == displayName) {
                return@edit
            }
            prefs[Keys.DIRECTORY_URI] = uri
            prefs[Keys.DIRECTORY_DISPLAY_NAME] = displayName
        }
    }

    suspend fun updateInterval(interval: AutoBackupInterval) = updateKey(Keys.INTERVAL, interval.name)

    suspend fun updateMaxRetainedBackups(count: Int) =
        updateKey(Keys.MAX_RETAINED_BACKUPS, count.coerceAtLeast(1))

    suspend fun updateScope(scope: DataScopeOptions) {
        context.localBackupSettingsDataStore.edit { prefs ->
            val current = readScope(prefs)
            if (current == scope) return@edit
            prefs[Keys.SCOPE_PROGRESS] = scope.readingProgress
            prefs[Keys.SCOPE_ANNOTATIONS] = scope.annotations
            prefs[Keys.SCOPE_CATEGORIES] = scope.categories
            prefs[Keys.SCOPE_HISTORY] = scope.readingHistory
            prefs[Keys.SCOPE_COVERS] = scope.includeCovers
            prefs[Keys.SCOPE_SETTINGS] = scope.settings
        }
    }

    private fun readScope(prefs: Preferences): DataScopeOptions = DataScopeOptions(
        readingProgress = prefs[Keys.SCOPE_PROGRESS] ?: LocalBackupSettings.DEFAULT.scope.readingProgress,
        annotations = prefs[Keys.SCOPE_ANNOTATIONS] ?: LocalBackupSettings.DEFAULT.scope.annotations,
        categories = prefs[Keys.SCOPE_CATEGORIES] ?: LocalBackupSettings.DEFAULT.scope.categories,
        readingHistory = prefs[Keys.SCOPE_HISTORY] ?: LocalBackupSettings.DEFAULT.scope.readingHistory,
        includeCovers = prefs[Keys.SCOPE_COVERS] ?: LocalBackupSettings.DEFAULT.scope.includeCovers,
        settings = prefs[Keys.SCOPE_SETTINGS] ?: LocalBackupSettings.DEFAULT.scope.settings
    )

    suspend fun recordAutoBackup(time: Long = System.currentTimeMillis()) =
        updateKey(Keys.LAST_AUTO_BACKUP_TIME, time)
}
