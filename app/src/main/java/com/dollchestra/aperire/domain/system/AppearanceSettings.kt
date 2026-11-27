package com.dollchestra.aperire.domain.system

import kotlinx.serialization.Serializable

const val SYSTEM_DYNAMIC_COLOR_HEX = "SYSTEM"

/**
 * 明暗主题偏好
 */
@Serializable
enum class DarkModePreference {
    System,
    Light,
    Dark;

    fun next(): DarkModePreference = when (this) {
        System -> Light
        Light -> Dark
        Dark -> System
    }
}

/**
 * Material 3 调色盘风格
 */
@Serializable
enum class PaletteStylePreference {
    TonalSpot,
    Neutral,
    Vibrant,
    Expressive,
    Rainbow,
    FruitSalad,
    Monochrome,
    Fidelity,
    Content,
    Cmf
}

/**
 * Color Spec 规范版本代际
 */
@Serializable
enum class ColorSpecVersion {
    Spec2021,
    Spec2025,
    Spec2026
}

/**
 * 动态配色对比度级别
 */
@Serializable
enum class ContrastLevelPreference {
    Default,
    Medium,
    High
}

/**
 * 界面应用语言偏好
 */
@Serializable
enum class AppLanguage(val tag: String) {
    System(""),
    English("en"),
    SimplifiedChinese("zh-Hans"),
    Japanese("ja");

    companion object {
        fun fromTag(tag: String?): AppLanguage {
            if (tag.isNullOrBlank()) return System
            return entries.find { it.tag.equals(tag, ignoreCase = true) }
                ?: if (tag.startsWith("zh", ignoreCase = true)) SimplifiedChinese
                else if (tag.startsWith("ja", ignoreCase = true)) Japanese
                else if (tag.startsWith("en", ignoreCase = true)) English
                else System
        }
    }
}

/**
 * 外观全局配置
 */
@Serializable
data class AppearanceSettings(
    val darkMode: DarkModePreference = DarkModePreference.System,
    val amoledDark: Boolean = false,
    val seedColorHex: String = SYSTEM_DYNAMIC_COLOR_HEX,
    val tertiarySeedColorHex: String? = null,
    val paletteStyle: PaletteStylePreference = PaletteStylePreference.TonalSpot,
    val specVersion: ColorSpecVersion = ColorSpecVersion.Spec2025,
    val contrastLevel: ContrastLevelPreference = ContrastLevelPreference.Default,
) {
    fun isDark(systemDark: Boolean): Boolean = when (darkMode) {
        DarkModePreference.Light -> false
        DarkModePreference.Dark -> true
        DarkModePreference.System -> systemDark
    }

    companion object {
        val DEFAULT = AppearanceSettings()
    }
}
