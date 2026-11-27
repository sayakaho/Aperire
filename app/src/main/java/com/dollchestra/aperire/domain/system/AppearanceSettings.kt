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

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        Light -> false
        Dark -> true
        System -> systemDark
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
    Spec2026;

    fun supportedPaletteStyles(): List<PaletteStylePreference> = when (this) {
        Spec2021,
        Spec2025 -> NON_CMF_PALETTE_STYLES
        Spec2026 -> CMF_ONLY_PALETTE_STYLES
    }

    fun resolvePaletteStyle(preferred: PaletteStylePreference): PaletteStylePreference {
        val supported = supportedPaletteStyles()
        return if (preferred in supported) preferred else supported.first()
    }

    private companion object {
        val NON_CMF_PALETTE_STYLES = PaletteStylePreference.entries.filter { it != PaletteStylePreference.Cmf }
        val CMF_ONLY_PALETTE_STYLES = listOf(PaletteStylePreference.Cmf)
    }
}

fun PaletteStylePreference.resolveSpecVersion(preferred: ColorSpecVersion): ColorSpecVersion = when {
    this == PaletteStylePreference.Cmf -> ColorSpecVersion.Spec2026
    preferred == ColorSpecVersion.Spec2026 -> ColorSpecVersion.Spec2025
    else -> preferred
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
    fun isDark(systemDark: Boolean): Boolean = darkMode.isDark(systemDark)

    fun normalized(): AppearanceSettings {
        val resolvedSpec = paletteStyle.resolveSpecVersion(specVersion)
        val resolvedStyle = resolvedSpec.resolvePaletteStyle(paletteStyle)
        return if (resolvedSpec == specVersion && resolvedStyle == paletteStyle) {
            this
        } else {
            copy(specVersion = resolvedSpec, paletteStyle = resolvedStyle)
        }
    }

    companion object {
        val DEFAULT = AppearanceSettings()
    }
}
