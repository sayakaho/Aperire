package com.dollchestra.aperire.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.datastore.AppearanceSettingsStore
import com.dollchestra.aperire.domain.model.AppearanceSettings
import com.dollchestra.aperire.domain.model.ColorSpecVersion
import com.dollchestra.aperire.domain.model.DarkModePreference
import com.dollchestra.aperire.domain.model.PaletteStylePreference
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 外观与主题设置页面的 ViewModel。
 *
 * 职责与业务边界：
 * - 响应式管理暗色主题偏好（跟随系统/浅色/深色）、纯黑 AMOLED 模式；
 * - 管理全局动态配色种子色（Seed Color）、调色板算法风格（[PaletteStylePreference]）与规范版本（[ColorSpecVersion]）；
 * - 不负责书架排版或阅读器内部主题样式（分别由 BookshelfSettingsStore 与 ReadingSettingsStore 负责）。
 *
 * 生命周期与托管约束：
 * - 依附于 [AppearanceSettingsRoute] 页面条目导航栈托管，随设置界面退出自动清理作用域。
 *
 * 并发与线程安全模型：
 * - 所有写盘操作调度在 `viewModelScope` 中，底层 DataStore 保证原子读写与并发安全性；
 * - 向上暴露只读 [StateFlow]。
 */
class AppearanceSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val appearanceStore = AppearanceSettingsStore(application)

    val settings: StateFlow<AppearanceSettings> = appearanceStore.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppearanceSettings()
    )

    /**
     * 更新暗色模式偏好。
     *
     * @param mode 目标暗色偏好 [DarkModePreference]
     */
    fun setDarkMode(mode: DarkModePreference) {
        viewModelScope.launch {
            appearanceStore.updateDarkMode(mode)
        }
    }

    /**
     * 更新是否开启纯黑 AMOLED 深色背景。
     *
     * @param enabled 是否开启
     */
    fun setAmoledDark(enabled: Boolean) {
        viewModelScope.launch {
            appearanceStore.updateAmoledDark(enabled)
        }
    }

    /**
     * 更新全局动态取色种子色（HEX 编码）。
     *
     * @param hex 颜色 HEX 字符串（如 "#6750A4"）
     */
    fun setSeedColor(hex: String) {
        viewModelScope.launch {
            appearanceStore.updateSeedColor(hex)
        }
    }

    /**
     * 更新动态调色板风格算法偏好。
     *
     * @param style 调色板风格枚举 [PaletteStylePreference]
     */
    fun setPaletteStyle(style: PaletteStylePreference) {
        viewModelScope.launch {
            appearanceStore.updatePaletteStyle(style)
        }
    }

    /**
     * 更新 Material 3 调色板规范版本。
     *
     * @param version 调色板版本枚举 [ColorSpecVersion]
     */
    fun setSpecVersion(version: ColorSpecVersion) {
        viewModelScope.launch {
            appearanceStore.updateSpecVersion(version)
        }
    }
}
