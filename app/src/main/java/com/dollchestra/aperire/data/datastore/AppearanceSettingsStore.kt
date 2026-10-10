package com.dollchestra.aperire.data.datastore

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.model.AppearanceSettings
import com.dollchestra.aperire.domain.model.ColorSpecVersion
import com.dollchestra.aperire.domain.model.DarkModePreference
import com.dollchestra.aperire.domain.model.PaletteStylePreference
import com.dollchestra.aperire.domain.model.SYSTEM_DYNAMIC_COLOR_HEX
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.appearanceDataStore by preferencesDataStore(name = "appearance_settings")

class AppearanceSettingsStore(private val context: Context) {

    private object Keys {
        val DARK_MODE = stringPreferencesKey("dark_mode")
        val AMOLED_DARK = booleanPreferencesKey("amoled_dark")
        val SEED_COLOR_HEX = stringPreferencesKey("seed_color_hex")
        val PALETTE_STYLE = stringPreferencesKey("palette_style")
        val SPEC_VERSION = stringPreferencesKey("spec_version")
    }

    val settingsFlow: Flow<AppearanceSettings> = context.appearanceDataStore.data.map { preferences ->
        val darkModeName = preferences[Keys.DARK_MODE] ?: DarkModePreference.System.name
        val amoledDark = preferences[Keys.AMOLED_DARK] ?: false
        val seedColorHex = preferences[Keys.SEED_COLOR_HEX] ?: SYSTEM_DYNAMIC_COLOR_HEX
        val paletteStyleName = preferences[Keys.PALETTE_STYLE] ?: PaletteStylePreference.TonalSpot.name
        val specVersionName = preferences[Keys.SPEC_VERSION] ?: ColorSpecVersion.Spec2025.name

        val settings = AppearanceSettings(
            darkMode = runCatching { DarkModePreference.valueOf(darkModeName) }.getOrDefault(DarkModePreference.System),
            amoledDark = amoledDark,
            seedColorHex = seedColorHex,
            paletteStyle = runCatching { PaletteStylePreference.valueOf(paletteStyleName) }.getOrDefault(PaletteStylePreference.TonalSpot),
            specVersion = runCatching { ColorSpecVersion.valueOf(specVersionName) }.getOrDefault(ColorSpecVersion.Spec2025)
        )
        saveSettingsSync(context, settings)
        settings
    }

    suspend fun updateSettings(settings: AppearanceSettings) {
        saveSettingsSync(context, settings)
        context.appearanceDataStore.edit { preferences ->
            preferences[Keys.DARK_MODE] = settings.darkMode.name
            preferences[Keys.AMOLED_DARK] = settings.amoledDark
            preferences[Keys.SEED_COLOR_HEX] = settings.seedColorHex
            preferences[Keys.PALETTE_STYLE] = settings.paletteStyle.name
            preferences[Keys.SPEC_VERSION] = settings.specVersion.name
        }
    }

    suspend fun updateDarkMode(mode: DarkModePreference) {
        context.appearanceDataStore.edit { preferences ->
            preferences[Keys.DARK_MODE] = mode.name
        }
    }

    suspend fun updateAmoledDark(enabled: Boolean) {
        context.appearanceDataStore.edit { preferences ->
            preferences[Keys.AMOLED_DARK] = enabled
        }
    }

    suspend fun updateSeedColor(hex: String) {
        context.appearanceDataStore.edit { preferences ->
            preferences[Keys.SEED_COLOR_HEX] = hex
        }
    }

    suspend fun updatePaletteStyle(style: PaletteStylePreference) {
        context.appearanceDataStore.edit { preferences ->
            preferences[Keys.PALETTE_STYLE] = style.name
        }
    }

    suspend fun updateSpecVersion(version: ColorSpecVersion) {
        context.appearanceDataStore.edit { preferences ->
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

        fun getInitialSettingsSync(context: Context): AppearanceSettings {
            val prefs = context.getSharedPreferences(SYNC_PREFS_NAME, Context.MODE_PRIVATE)
            val darkModeName = prefs.getString(KEY_DARK_MODE, DarkModePreference.System.name)
            val amoledDark = prefs.getBoolean(KEY_AMOLED_DARK, false)
            val seedColorHex = prefs.getString(KEY_SEED_COLOR_HEX, SYSTEM_DYNAMIC_COLOR_HEX) ?: SYSTEM_DYNAMIC_COLOR_HEX
            val paletteStyleName = prefs.getString(KEY_PALETTE_STYLE, PaletteStylePreference.TonalSpot.name)
            val specVersionName = prefs.getString(KEY_SPEC_VERSION, ColorSpecVersion.Spec2025.name)

            return AppearanceSettings(
                darkMode = runCatching { DarkModePreference.valueOf(darkModeName ?: "") }.getOrDefault(DarkModePreference.System),
                amoledDark = amoledDark,
                seedColorHex = seedColorHex,
                paletteStyle = runCatching { PaletteStylePreference.valueOf(paletteStyleName ?: "") }.getOrDefault(PaletteStylePreference.TonalSpot),
                specVersion = runCatching { ColorSpecVersion.valueOf(specVersionName ?: "") }.getOrDefault(ColorSpecVersion.Spec2025)
            )
        }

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
