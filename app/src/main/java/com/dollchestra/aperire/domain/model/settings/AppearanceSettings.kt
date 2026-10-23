package com.dollchestra.aperire.domain.model.settings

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
 * Material 3 调色盘风格（专有技术术语，保持英文原文）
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
    Content
}

/**
 * Color Spec 规范版本代际（专有技术术语，保持 Spec2021 / Spec2025 原文）
 */
@Serializable
enum class ColorSpecVersion {
    Spec2021,
    Spec2025
}

/**
 * 外观全局配置
 */
@Serializable
data class AppearanceSettings(
    val darkMode: DarkModePreference = DarkModePreference.System,
    val amoledDark: Boolean = false,
    val seedColorHex: String = SYSTEM_DYNAMIC_COLOR_HEX,
    val paletteStyle: PaletteStylePreference = PaletteStylePreference.TonalSpot,
    val specVersion: ColorSpecVersion = ColorSpecVersion.Spec2025
)
