package com.dollchestra.aperire.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.preferences.AppearanceSettingsStore
import com.dollchestra.aperire.data.repository.RepositoryProvider
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AppearanceSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val appearanceStore = RepositoryProvider.appearanceSettingsStore(application)

    val settings: StateFlow<AppearanceSettings> = appearanceStore.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppearanceSettingsStore.getInitialSettingsSync(application)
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
