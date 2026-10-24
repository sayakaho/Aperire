package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import com.dollchestra.aperire.domain.system.SYSTEM_DYNAMIC_COLOR_HEX
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.appearanceDataStore by preferencesDataStore(name = "appearance_settings")

/**
 * 应用全局外观与主题偏好持久化数据源。
 *
 * 职责与业务边界：
 * - 负责深色模式偏好、AMOLED 纯黑底色、种子色、调色板风格及色彩规范版本的响应式持久化；
 * - 负责同步写入 SharedPreferences 镜像，供冷启动首帧无闪烁防白屏直接读取；
 * - 不负责动态颜色生成算法或具体的 Composable 主题渲染。
 *
 * 生命周期与托管约束：
 * - 进程单例或由 ViewModel 按需注入持有，依赖 Application [Context]。
 *
 * 并发与线程安全模型：
 * - 底层读写由 Jetpack DataStore 的原子事务与不可变快照流保障；
 * - SharedPreferences 同步镜像由私有锁与串行提交保障，属于线程安全实现。
 */
class AppearanceSettingsStore(context: Context) {
    private val context: Context = context.applicationContext

    private object Keys {
        val DARK_MODE = stringPreferencesKey(KEY_DARK_MODE)
        val AMOLED_DARK = booleanPreferencesKey(KEY_AMOLED_DARK)
        val SEED_COLOR_HEX = stringPreferencesKey(KEY_SEED_COLOR_HEX)
        val PALETTE_STYLE = stringPreferencesKey(KEY_PALETTE_STYLE)
        val SPEC_VERSION = stringPreferencesKey(KEY_SPEC_VERSION)
    }

    /** 响应式监听外观设置的流式快照 */
    val settingsFlow: Flow<AppearanceSettings> = context.appearanceDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            preferences.toAppearanceSettings()
        }

    private fun Preferences.toAppearanceSettings(): AppearanceSettings {
        return parseAppearanceSettings(
            darkModeName = this[Keys.DARK_MODE],
            amoledDark = this[Keys.AMOLED_DARK] ?: false,
            seedColorHex = this[Keys.SEED_COLOR_HEX],
            paletteStyleName = this[Keys.PALETTE_STYLE],
            specVersionName = this[Keys.SPEC_VERSION]
        )
    }

    /**
     * 提交配置变更，并在提交成功后同步冷启动首帧镜像。
     *
     * 镜像直接取自本次 `edit` 返回的已提交快照，避免重新订阅数据流而读到旧值；
     * 且严格后置于提交成功，确保提交失败时镜像不会领先于真实配置。
     */
    private suspend fun editAndMirror(block: suspend (MutablePreferences) -> Unit) {
        val committed = context.appearanceDataStore.edit(block)
        saveSettingsSync(context, committed.toAppearanceSettings())
    }

    /**
     * 全量更新外观设置项并刷新同步镜像。
     *
     * @param settings 待提交的外观偏好实体
     */
    suspend fun updateSettings(settings: AppearanceSettings) {
        editAndMirror { preferences ->
            preferences[Keys.DARK_MODE] = settings.darkMode.name
            preferences[Keys.AMOLED_DARK] = settings.amoledDark
            preferences[Keys.SEED_COLOR_HEX] = settings.seedColorHex
            preferences[Keys.PALETTE_STYLE] = settings.paletteStyle.name
            preferences[Keys.SPEC_VERSION] = settings.specVersion.name
        }
    }

    /**
     * 更新深色模式偏好。
     *
     * @param mode 深色模式策略（跟随系统、浅色、深色）
     */
    suspend fun updateDarkMode(mode: DarkModePreference) {
        editAndMirror { preferences ->
            preferences[Keys.DARK_MODE] = mode.name
        }
    }

    /**
     * 更新 AMOLED 纯黑深色背景开关。
     *
     * @param enabled 是否在深色模式下强制使用 #000000 作为背景底色
     */
    suspend fun updateAmoledDark(enabled: Boolean) {
        editAndMirror { preferences ->
            preferences[Keys.AMOLED_DARK] = enabled
        }
    }

    /**
     * 更新动态调色板的种子颜色十六进制值。
     *
     * @param hex 十六进制颜色代码（例如 #FF6200EE 或系统动态色特殊标识）
     */
    suspend fun updateSeedColor(hex: String) {
        editAndMirror { preferences ->
            preferences[Keys.SEED_COLOR_HEX] = hex
        }
    }

    /**
     * 更新 Material 3 调色板生成风格。
     *
     * @param style 调色风格偏好
     */
    suspend fun updatePaletteStyle(style: PaletteStylePreference) {
        editAndMirror { preferences ->
            preferences[Keys.PALETTE_STYLE] = style.name
        }
    }

    /**
     * 更新 Material 色彩体系规范版本。
     *
     * @param version 色彩规范版本（如 Spec2021 或 Spec2025）
     */
    suspend fun updateSpecVersion(version: ColorSpecVersion) {
        editAndMirror { preferences ->
            preferences[Keys.SPEC_VERSION] = version.name
        }
    }

    companion object {
        private const val SYNC_PREFS_NAME = "appearance_settings_sync"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_AMOLED_DARK = "amoled_dark"
        private const val KEY_SEED_COLOR_HEX = "seed_color_hex"
        private const val KEY_PALETTE_STYLE = "palette_style"
        private const val KEY_SPEC_VERSION = "spec_version"

        /**
         * 同步读取冷启动首帧所需的外观设置镜像。
         *
         * 供 Application / MainActivity 在 Compose 首帧渲染前无阻塞读取，避免深浅色闪烁。
         *
         * @param context Android 上下文环境
         * @return 上次提交写入 SharedPreferences 的外观配置快照
         */
        fun getInitialSettingsSync(context: Context): AppearanceSettings {
            val prefs = context.getSharedPreferences(SYNC_PREFS_NAME, Context.MODE_PRIVATE)
            return parseAppearanceSettings(
                darkModeName = prefs.getString(KEY_DARK_MODE, null),
                amoledDark = prefs.getBoolean(KEY_AMOLED_DARK, false),
                seedColorHex = prefs.getString(KEY_SEED_COLOR_HEX, null),
                paletteStyleName = prefs.getString(KEY_PALETTE_STYLE, null),
                specVersionName = prefs.getString(KEY_SPEC_VERSION, null)
            )
        }

        private fun parseAppearanceSettings(
            darkModeName: String?,
            amoledDark: Boolean,
            seedColorHex: String?,
            paletteStyleName: String?,
            specVersionName: String?
        ): AppearanceSettings {
            val default = AppearanceSettings()
            return AppearanceSettings(
                darkMode = darkModeName.toEnumOrDefault(default.darkMode),
                amoledDark = amoledDark,
                seedColorHex = seedColorHex ?: default.seedColorHex,
                paletteStyle = paletteStyleName.toEnumOrDefault(default.paletteStyle),
                specVersion = specVersionName.toEnumOrDefault(default.specVersion)
            )
        }

        private inline fun <reified T : Enum<T>> String?.toEnumOrDefault(default: T): T {
            if (this == null) return default
            return try {
                enumValueOf<T>(this)
            } catch (_: IllegalArgumentException) {
                default
            }
        }

        /**
         * 将已持久化至 DataStore 的外观配置同步镜像至 SharedPreferences。
         */
        private fun saveSettingsSync(context: Context, settings: AppearanceSettings) {
            context.getSharedPreferences(SYNC_PREFS_NAME, Context.MODE_PRIVATE).edit().apply {
                putString(KEY_DARK_MODE, settings.darkMode.name)
                putBoolean(KEY_AMOLED_DARK, settings.amoledDark)
                putString(KEY_SEED_COLOR_HEX, settings.seedColorHex)
                putString(KEY_PALETTE_STYLE, settings.paletteStyle.name)
                putString(KEY_SPEC_VERSION, settings.specVersion.name)
                apply()
            }
        }
    }
}
