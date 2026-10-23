package com.dollchestra.aperire.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.preferences.AppearanceSettingsStore
import com.dollchestra.aperire.domain.model.settings.AppearanceSettings
import com.dollchestra.aperire.domain.model.settings.ColorSpecVersion
import com.dollchestra.aperire.domain.model.settings.DarkModePreference
import com.dollchestra.aperire.domain.model.settings.PaletteStylePreference
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 外观与主题设置页面的 ViewModel。
 */
class AppearanceSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val appearanceStore = AppearanceSettingsStore(application)

    val settings: StateFlow<AppearanceSettings> = appearanceStore.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppearanceSettings()
    )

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
}
