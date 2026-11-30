package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.system.DeveloperSettings
import java.io.IOException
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

private const val DATA_STORE_NAME = "developer_settings"
private val Context.developerSettingsDataStore by preferencesDataStore(name = DATA_STORE_NAME)

class DeveloperSettingsStore(context: Context) {
    private val context: Context = context.applicationContext
    private val cacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private object Keys {
        val VERBOSE_LOGGING_ENABLED = booleanPreferencesKey("verbose_logging_enabled")
        val WEBVIEW_DEBUGGING_ENABLED = booleanPreferencesKey("webview_debugging_enabled")
        val READER_DEBUG_HUD_ENABLED = booleanPreferencesKey("reader_debug_hud_enabled")
        val DISABLE_WEBVIEW_PREWARM = booleanPreferencesKey("disable_webview_prewarm")
        val SHOW_BOOK_PARSE_DIAGNOSTICS = booleanPreferencesKey("show_book_parse_diagnostics")
        val EXPANDED_CHAPTER_PRELOAD = booleanPreferencesKey("expanded_chapter_preload")
    }

    private suspend fun <T> updateKey(key: Preferences.Key<T>, value: T) {
        context.developerSettingsDataStore.edit { prefs ->
            if (prefs[key] == value) return@edit
            prefs[key] = value
        }
    }

    val settingsFlow: Flow<DeveloperSettings> = context.developerSettingsDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            DeveloperSettings(
                verboseLoggingEnabled = prefs[Keys.VERBOSE_LOGGING_ENABLED]
                    ?: DeveloperSettings.DEFAULT.verboseLoggingEnabled,
                webViewDebuggingEnabled = prefs[Keys.WEBVIEW_DEBUGGING_ENABLED]
                    ?: DeveloperSettings.DEFAULT.webViewDebuggingEnabled,
                readerDebugHudEnabled = prefs[Keys.READER_DEBUG_HUD_ENABLED]
                    ?: DeveloperSettings.DEFAULT.readerDebugHudEnabled,
                disableWebViewPrewarm = prefs[Keys.DISABLE_WEBVIEW_PREWARM]
                    ?: DeveloperSettings.DEFAULT.disableWebViewPrewarm,
                showBookParseDiagnostics = prefs[Keys.SHOW_BOOK_PARSE_DIAGNOSTICS]
                    ?: DeveloperSettings.DEFAULT.showBookParseDiagnostics,
                expandedChapterPreload = prefs[Keys.EXPANDED_CHAPTER_PRELOAD]
                    ?: DeveloperSettings.DEFAULT.expandedChapterPreload,
            )
        }
        .distinctUntilChanged()

    val settingsState: StateFlow<DeveloperSettings> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        settingsFlow.stateIn(
            scope = cacheScope,
            started = SharingStarted.Eagerly,
            initialValue = DeveloperSettings.DEFAULT,
        )
    }

    fun warmup() {
        settingsState
    }

    suspend fun updateVerboseLoggingEnabled(enabled: Boolean) =
        updateKey(Keys.VERBOSE_LOGGING_ENABLED, enabled)

    suspend fun updateWebViewDebuggingEnabled(enabled: Boolean) =
        updateKey(Keys.WEBVIEW_DEBUGGING_ENABLED, enabled)

    suspend fun updateReaderDebugHudEnabled(enabled: Boolean) =
        updateKey(Keys.READER_DEBUG_HUD_ENABLED, enabled)

    suspend fun updateDisableWebViewPrewarm(disabled: Boolean) =
        updateKey(Keys.DISABLE_WEBVIEW_PREWARM, disabled)

    suspend fun updateShowBookParseDiagnostics(enabled: Boolean) =
        updateKey(Keys.SHOW_BOOK_PARSE_DIAGNOSTICS, enabled)

    suspend fun updateExpandedChapterPreload(enabled: Boolean) =
        updateKey(Keys.EXPANDED_CHAPTER_PRELOAD, enabled)
}
