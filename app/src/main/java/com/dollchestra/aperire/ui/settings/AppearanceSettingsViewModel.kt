package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.preferences.AppearanceSettingsStore
import com.dollchestra.aperire.domain.system.AppLanguage
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale

class AppearanceSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val appearanceStore = AppDataRegistry.appearanceSettingsStore(application)

    val settings: StateFlow<AppearanceSettings> = appearanceStore.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppearanceSettingsStore.getInitialSettingsSync(application)
    )

    private val _currentLanguage = MutableStateFlow(getCurrentAppLanguage(application))
    val currentLanguage: StateFlow<AppLanguage> = _currentLanguage.asStateFlow()

    fun setDarkMode(mode: DarkModePreference) {
        viewModelScope.launch {
            appearanceStore.updateDarkMode(mode)
        }
    }

    fun setAmoledDark(enabled: Boolean) {
        viewModelScope.launch {
            appearanceStore.updateAmoledDark(enabled)
        }
    }

    fun setSeedColor(hex: String) {
        viewModelScope.launch {
            appearanceStore.updateSeedColor(hex)
        }
    }

    fun setPaletteStyle(style: PaletteStylePreference) {
        viewModelScope.launch {
            appearanceStore.updatePaletteStyle(style)
        }
    }

    fun setSpecVersion(version: ColorSpecVersion) {
        viewModelScope.launch {
            appearanceStore.updateSpecVersion(version)
        }
    }

    fun setLanguage(language: AppLanguage) {
        _currentLanguage.value = language
        applyAppLanguage(getApplication(), language)
    }
}

internal fun getCurrentAppLanguage(context: Context): AppLanguage {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val localeManager = context.getSystemService(LocaleManager::class.java)
        val tags = localeManager?.applicationLocales?.toLanguageTags()
        return AppLanguage.fromTag(tags)
    }
    return AppLanguage.System
}

internal fun applyAppLanguage(context: Context, language: AppLanguage) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val localeManager = context.getSystemService(LocaleManager::class.java)
        localeManager?.applicationLocales = if (language.tag.isEmpty()) {
            LocaleList.getEmptyLocaleList()
        } else {
            LocaleList.forLanguageTags(language.tag)
        }
    } else {
        val locale = if (language.tag.isEmpty()) {
            Locale.getDefault()
        } else {
            Locale.forLanguageTag(language.tag)
        }
        val resources = context.resources
        val config = resources.configuration
        config.setLocale(locale)
        @Suppress("DEPRECATION")
        resources.updateConfiguration(config, resources.displayMetrics)
    }
}
