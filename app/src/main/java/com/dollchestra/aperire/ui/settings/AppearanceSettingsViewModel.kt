package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import android.util.Log
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.system.AppLanguage
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.ContrastLevelPreference
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale

class AppearanceSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val appearanceStore = AppDataRegistry.appearanceSettingsStore(application)

    val settings: StateFlow<AppearanceSettings> = appearanceStore.settingsState

    private val _currentLanguage = MutableStateFlow(cachedAppLanguage ?: AppLanguage.System)
    val currentLanguage: StateFlow<AppLanguage> = _currentLanguage.asStateFlow()

    init {
        if (cachedAppLanguage == null) {
            viewModelScope.launch {
                val resolved = withContext(Dispatchers.IO) {
                    getCurrentAppLanguage(application)
                }
                cachedAppLanguage = resolved
                _currentLanguage.value = resolved
            }
        }
    }

    fun setDarkMode(mode: DarkModePreference) =
        updateAppearance("darkMode") { appearanceStore.updateDarkMode(mode) }

    fun setAmoledDark(enabled: Boolean) =
        updateAppearance("amoledDark") { appearanceStore.updateAmoledDark(enabled) }

    fun setSeedColor(hex: String) =
        updateAppearance("seedColor") { appearanceStore.updateSeedColor(hex) }

    fun setTertiarySeedColor(hex: String?) =
        updateAppearance("tertiarySeedColor") { appearanceStore.updateTertiarySeedColor(hex) }

    fun setPaletteStyle(style: PaletteStylePreference) =
        updateAppearance("paletteStyle") { appearanceStore.updatePaletteStyle(style) }

    fun setSpecVersion(version: ColorSpecVersion) =
        updateAppearance("specVersion") { appearanceStore.updateSpecVersion(version) }

    fun setContrastLevel(level: ContrastLevelPreference) =
        updateAppearance("contrastLevel") { appearanceStore.updateContrastLevel(level) }

    fun setLanguage(language: AppLanguage) {
        cachedAppLanguage = language
        _currentLanguage.value = language
        applyAppLanguage(getApplication(), language)
    }

    private fun updateAppearance(field: String, block: suspend () -> Unit) {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                block()
            } catch (e: IOException) {
                Log.w(TAG, "Failed to update appearance setting: $field", e)
            }
        }
    }

    private companion object {
        const val TAG = "AppearanceSettingsVM"
    }
}

private const val LANGUAGE_PREFS_NAME = "app_language_settings"
private const val KEY_APP_LANGUAGE = "app_language_tag"

@Volatile
private var cachedAppLanguage: AppLanguage? = null

internal fun warmupCurrentAppLanguage(context: Context) {
    if (cachedAppLanguage == null) {
        cachedAppLanguage = getCurrentAppLanguage(context.applicationContext)
    }
}

internal fun getCurrentAppLanguage(context: Context): AppLanguage {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val localeManager = context.getSystemService(LocaleManager::class.java)
        if (localeManager != null) {
            return AppLanguage.fromTag(localeManager.applicationLocales.toLanguageTags())
        }
    }
    val prefs = context.getSharedPreferences(LANGUAGE_PREFS_NAME, Context.MODE_PRIVATE)
    return AppLanguage.fromTag(prefs.getString(KEY_APP_LANGUAGE, null))
}

internal fun applyAppLanguage(context: Context, language: AppLanguage) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val localeManager = context.getSystemService(LocaleManager::class.java)
        localeManager?.applicationLocales = if (language.tag.isEmpty()) {
            LocaleList.getEmptyLocaleList()
        } else {
            LocaleList.forLanguageTags(language.tag)
        }
        return
    }

    context.getSharedPreferences(LANGUAGE_PREFS_NAME, Context.MODE_PRIVATE)
        .edit {
            putString(KEY_APP_LANGUAGE, language.tag)
        }
    val locale = if (language.tag.isEmpty()) Locale.getDefault() else Locale.forLanguageTag(language.tag)
    val res = context.resources
    val config = res.configuration
    config.setLocale(locale)
    @Suppress("DEPRECATION")
    res.updateConfiguration(config, res.displayMetrics)
}
