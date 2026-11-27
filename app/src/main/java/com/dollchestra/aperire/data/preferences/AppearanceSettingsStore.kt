package com.dollchestra.aperire.data.preferences

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.ContrastLevelPreference
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import com.dollchestra.aperire.domain.system.resolveSpecVersion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

private const val DATA_STORE_NAME = "appearance_settings"
private val Context.appearanceDataStore by preferencesDataStore(name = DATA_STORE_NAME)

/**
 * 应用全局外观与主题偏好持久化数据源，支持深色模式、种子色及冷启动 SharedPreferences 镜像防白屏闪烁。
 */
class AppearanceSettingsStore(context: Context) {
    private val context: Context = context.applicationContext
    private val cacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private object Keys {
        val DARK_MODE = stringPreferencesKey(KEY_DARK_MODE)
        val AMOLED_DARK = booleanPreferencesKey(KEY_AMOLED_DARK)
        val SEED_COLOR_HEX = stringPreferencesKey(KEY_SEED_COLOR_HEX)
        val TERTIARY_SEED_COLOR_HEX = stringPreferencesKey(KEY_TERTIARY_SEED_COLOR_HEX)
        val PALETTE_STYLE = stringPreferencesKey(KEY_PALETTE_STYLE)
        val SPEC_VERSION = stringPreferencesKey(KEY_SPEC_VERSION)
        val CONTRAST_LEVEL = stringPreferencesKey(KEY_CONTRAST_LEVEL)
    }

    val settingsFlow: Flow<AppearanceSettings> = context.appearanceDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            preferences.toAppearanceSettings()
        }
        .distinctUntilChanged()

    val settingsState: StateFlow<AppearanceSettings> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        settingsFlow.stateIn(
            scope = cacheScope,
            started = SharingStarted.Eagerly,
            initialValue = getInitialSettingsSync(context)
        )
    }

    fun warmup() {
        settingsState
    }

    private fun Preferences.toAppearanceSettings(): AppearanceSettings {
        return parseAppearanceSettings(
            darkModeName = this[Keys.DARK_MODE],
            amoledDark = this[Keys.AMOLED_DARK] ?: AppearanceSettings.DEFAULT.amoledDark,
            seedColorHex = this[Keys.SEED_COLOR_HEX],
            tertiarySeedColorHex = this[Keys.TERTIARY_SEED_COLOR_HEX],
            paletteStyleName = this[Keys.PALETTE_STYLE],
            specVersionName = this[Keys.SPEC_VERSION],
            contrastLevelName = this[Keys.CONTRAST_LEVEL],
        )
    }

    /**
     * 在互斥临界区内串行提交配置变更并同步刷新冷启动 SharedPreferences 镜像，避免并发写入失序造成首帧闪回。
     */
    private suspend fun editAndMirror(block: suspend (MutablePreferences) -> Boolean) {
        writeMutex.withLock {
            var changed = false
            val committed = context.appearanceDataStore.edit { preferences ->
                changed = false
                changed = block(preferences)
            }
            if (changed) {
                withContext(NonCancellable + Dispatchers.IO) {
                    saveSettingsSync(context, committed.toAppearanceSettings())
                }
            }
        }
    }

    suspend fun updateSettings(settings: AppearanceSettings) {
        val normalizedTertiary = settings.tertiarySeedColorHex?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedSettings = settings.copy(tertiarySeedColorHex = normalizedTertiary).normalized()
        editAndMirror { preferences ->
            if (preferences.toAppearanceSettings() == normalizedSettings) {
                return@editAndMirror false
            }
            preferences[Keys.DARK_MODE] = normalizedSettings.darkMode.name
            preferences[Keys.AMOLED_DARK] = normalizedSettings.amoledDark
            preferences[Keys.SEED_COLOR_HEX] = normalizedSettings.seedColorHex
            if (normalizedTertiary == null) {
                preferences.remove(Keys.TERTIARY_SEED_COLOR_HEX)
            } else {
                preferences[Keys.TERTIARY_SEED_COLOR_HEX] = normalizedTertiary
            }
            preferences[Keys.PALETTE_STYLE] = normalizedSettings.paletteStyle.name
            preferences[Keys.SPEC_VERSION] = normalizedSettings.specVersion.name
            preferences[Keys.CONTRAST_LEVEL] = normalizedSettings.contrastLevel.name
            true
        }
    }

    suspend fun updateDarkMode(mode: DarkModePreference) {
        editAndMirror { preferences ->
            if (preferences[Keys.DARK_MODE] == mode.name) return@editAndMirror false
            preferences[Keys.DARK_MODE] = mode.name
            true
        }
    }

    suspend fun updateAmoledDark(enabled: Boolean) {
        editAndMirror { preferences ->
            if (preferences[Keys.AMOLED_DARK] == enabled) return@editAndMirror false
            preferences[Keys.AMOLED_DARK] = enabled
            true
        }
    }

    suspend fun updateSeedColor(hex: String) {
        val trimmed = hex.trim()
        if (trimmed.isEmpty()) return
        editAndMirror { preferences ->
            if (preferences[Keys.SEED_COLOR_HEX] == trimmed) return@editAndMirror false
            preferences[Keys.SEED_COLOR_HEX] = trimmed
            true
        }
    }

    suspend fun updateTertiarySeedColor(hex: String?) {
        val normalized = hex?.trim()?.takeIf { it.isNotEmpty() }
        editAndMirror { preferences ->
            if (preferences[Keys.TERTIARY_SEED_COLOR_HEX] == normalized) return@editAndMirror false
            if (normalized == null) {
                preferences.remove(Keys.TERTIARY_SEED_COLOR_HEX)
            } else {
                preferences[Keys.TERTIARY_SEED_COLOR_HEX] = normalized
            }
            true
        }
    }

    suspend fun updatePaletteStyle(style: PaletteStylePreference) {
        editAndMirror { preferences ->
            val currentStyle = preferences[Keys.PALETTE_STYLE].toEnumOrDefault(AppearanceSettings.DEFAULT.paletteStyle)
            val currentSpec = preferences[Keys.SPEC_VERSION].toEnumOrDefault(AppearanceSettings.DEFAULT.specVersion)
            val resolvedSpec = style.resolveSpecVersion(currentSpec)
            if (currentStyle == style && preferences[Keys.SPEC_VERSION] == resolvedSpec.name) {
                return@editAndMirror false
            }
            preferences[Keys.PALETTE_STYLE] = style.name
            preferences[Keys.SPEC_VERSION] = resolvedSpec.name
            true
        }
    }

    suspend fun updateSpecVersion(version: ColorSpecVersion) {
        editAndMirror { preferences ->
            val currentSpec = preferences[Keys.SPEC_VERSION].toEnumOrDefault(AppearanceSettings.DEFAULT.specVersion)
            val currentStyle = preferences[Keys.PALETTE_STYLE].toEnumOrDefault(AppearanceSettings.DEFAULT.paletteStyle)
            val resolvedStyle = version.resolvePaletteStyle(currentStyle)
            if (currentSpec == version && preferences[Keys.PALETTE_STYLE] == resolvedStyle.name) {
                return@editAndMirror false
            }
            preferences[Keys.SPEC_VERSION] = version.name
            preferences[Keys.PALETTE_STYLE] = resolvedStyle.name
            true
        }
    }

    suspend fun updateContrastLevel(level: ContrastLevelPreference) {
        editAndMirror { preferences ->
            if (preferences[Keys.CONTRAST_LEVEL] == level.name) return@editAndMirror false
            preferences[Keys.CONTRAST_LEVEL] = level.name
            true
        }
    }

    companion object {
        private const val TAG = "AppearanceSettingsStore"
        private val writeMutex = Mutex()
        private const val SYNC_PREFS_NAME = "appearance_settings_sync"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_AMOLED_DARK = "amoled_dark"
        private const val KEY_SEED_COLOR_HEX = "seed_color_hex"
        private const val KEY_TERTIARY_SEED_COLOR_HEX = "tertiary_seed_color_hex"
        private const val KEY_PALETTE_STYLE = "palette_style"
        private const val KEY_SPEC_VERSION = "spec_version"
        private const val KEY_CONTRAST_LEVEL = "contrast_level"

        /**
         * 触发 Android SharedPreferences 底层异步磁盘读取，抢占 Application 到首帧的间隔窗口。
         */
        fun preloadSyncMirror(context: Context) {
            context.applicationContext.getSharedPreferences(SYNC_PREFS_NAME, Context.MODE_PRIVATE)
        }

        /**
         * 同步读取冷启动首帧所需的外观设置镜像，供首帧无阻塞读取防闪烁。
         */
        fun getInitialSettingsSync(context: Context): AppearanceSettings {
            val prefs = context.getSharedPreferences(SYNC_PREFS_NAME, Context.MODE_PRIVATE)
            return parseAppearanceSettings(
                darkModeName = prefs.getString(KEY_DARK_MODE, null),
                amoledDark = prefs.getBoolean(KEY_AMOLED_DARK, AppearanceSettings.DEFAULT.amoledDark),
                seedColorHex = prefs.getString(KEY_SEED_COLOR_HEX, null),
                tertiarySeedColorHex = prefs.getString(KEY_TERTIARY_SEED_COLOR_HEX, null),
                paletteStyleName = prefs.getString(KEY_PALETTE_STYLE, null),
                specVersionName = prefs.getString(KEY_SPEC_VERSION, null),
                contrastLevelName = prefs.getString(KEY_CONTRAST_LEVEL, null),
            )
        }

        private fun parseAppearanceSettings(
            darkModeName: String?,
            amoledDark: Boolean,
            seedColorHex: String?,
            tertiarySeedColorHex: String?,
            paletteStyleName: String?,
            specVersionName: String?,
            contrastLevelName: String?,
        ): AppearanceSettings {
            val default = AppearanceSettings.DEFAULT
            return AppearanceSettings(
                darkMode = darkModeName.toEnumOrDefault(default.darkMode),
                amoledDark = amoledDark,
                seedColorHex = seedColorHex ?: default.seedColorHex,
                tertiarySeedColorHex = tertiarySeedColorHex?.trim()?.takeIf { it.isNotEmpty() },
                paletteStyle = paletteStyleName.toEnumOrDefault(default.paletteStyle),
                specVersion = specVersionName.toEnumOrDefault(default.specVersion),
                contrastLevel = contrastLevelName.toEnumOrDefault(default.contrastLevel),
            ).normalized()
        }

        private fun saveSettingsSync(context: Context, settings: AppearanceSettings) {
            val editor = context.getSharedPreferences(SYNC_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_DARK_MODE, settings.darkMode.name)
                .putBoolean(KEY_AMOLED_DARK, settings.amoledDark)
                .putString(KEY_SEED_COLOR_HEX, settings.seedColorHex)
                .putString(KEY_PALETTE_STYLE, settings.paletteStyle.name)
                .putString(KEY_SPEC_VERSION, settings.specVersion.name)
                .putString(KEY_CONTRAST_LEVEL, settings.contrastLevel.name)
            val normalizedTertiary = settings.tertiarySeedColorHex?.trim()?.takeIf { it.isNotEmpty() }
            if (normalizedTertiary == null) {
                editor.remove(KEY_TERTIARY_SEED_COLOR_HEX)
            } else {
                editor.putString(KEY_TERTIARY_SEED_COLOR_HEX, normalizedTertiary)
            }
            val committed = editor.commit()
            if (!committed) {
                Log.w(TAG, "Failed to commit appearance cold-boot mirror synchronously")
            }
        }
    }
}

internal inline fun <reified T : Enum<T>> String?.toEnumOrDefault(default: T): T {
    if (this == null) return default
    return try {
        enumValueOf<T>(this)
    } catch (_: IllegalArgumentException) {
        default
    }
}

internal inline fun <reified T : Enum<T>> String?.toEnumOrNull(): T? {
    if (this == null) return null
    return try {
        enumValueOf<T>(this)
    } catch (_: IllegalArgumentException) {
        null
    }
}
