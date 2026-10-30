package com.dollchestra.aperire.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import com.dollchestra.aperire.domain.system.SYSTEM_DYNAMIC_COLOR_HEX
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme

/**
 * 四分区色彩预览模型。
 *
 * 对应色盘 Swatch 几何度量：上半 180° 为 Primary，左下 90° 为 Secondary，右下 90° 为 Tertiary，外层容器为 Container。
 */
data class FourZoneColors(
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val container: Color
)

/**
 * 将领域层调色盘风格偏好转换为 `material-kolor` 库的底层 [PaletteStyle]。
 */
fun PaletteStylePreference.toMaterialKolorStyle(): PaletteStyle = when (this) {
    PaletteStylePreference.TonalSpot -> PaletteStyle.TonalSpot
    PaletteStylePreference.Neutral -> PaletteStyle.Neutral
    PaletteStylePreference.Vibrant -> PaletteStyle.Vibrant
    PaletteStylePreference.Expressive -> PaletteStyle.Expressive
    PaletteStylePreference.Rainbow -> PaletteStyle.Rainbow
    PaletteStylePreference.FruitSalad -> PaletteStyle.FruitSalad
    PaletteStylePreference.Monochrome -> PaletteStyle.Monochrome
    PaletteStylePreference.Fidelity -> PaletteStyle.Fidelity
    PaletteStylePreference.Content -> PaletteStyle.Content
}

/**
 * 十六进制颜色字符串安全解析器。
 *
 * 支持 6 位（`#RRGGBB`）与 8 位（`#AARRGGBB`）格式解析，解析失败时返回兜底颜色。
 */
fun parseHexColor(hex: String, fallback: Color = Color(0xFF2E6B47)): Color {
    val cleanHex = hex.trim().removePrefix("#")
    if (cleanHex.length != 6 && cleanHex.length != 8) return fallback
    val colorLong = cleanHex.toLongOrNull(16) ?: return fallback
    return if (cleanHex.length == 6) {
        Color(colorLong or 0xFF000000L)
    } else {
        Color(colorLong)
    }
}

/**
 * 提取当前系统 Monet 动态壁纸配色的四分区色彩快照。
 *
 * 在 Android 12+（API 31+）上读取真实系统动态浅色方案，低版本采用预设绿意色盘兜底。
 */
fun getSystemDynamicSwatch(context: Context): FourZoneColors {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val scheme = dynamicLightColorScheme(context)
        FourZoneColors(
            primary = scheme.primary,
            secondary = scheme.secondary,
            tertiary = scheme.tertiary,
            container = scheme.surfaceContainer
        )
    } else {
        FourZoneColors(
            primary = Color(0xFF2E6B47),
            secondary = Color(0xFF526350),
            tertiary = Color(0xFF386568),
            container = Color(0xFFD6E8D5)
        )
    }
}

/**
 * 根据指定种子色和调色盘风格动态计算并预览四分区配色方案。
 */
fun previewColorsForStyle(seed: Color, style: PaletteStylePreference): FourZoneColors {
    val scheme = dynamicColorScheme(
        seedColor = seed,
        isDark = false,
        isAmoled = false,
        style = style.toMaterialKolorStyle()
    )
    return FourZoneColors(
        primary = scheme.primary,
        secondary = scheme.secondary,
        tertiary = scheme.tertiary,
        container = scheme.surfaceContainer
    )
}

/**
 * 根据外观设置动态计算并记忆 Material 3 [ColorScheme]。
 *
 * 结合深浅模式偏好、AMOLED 纯黑开关、壁纸/自定义种子色及色彩规范版本，实时推导全局色彩体系。
 */
@Composable
fun rememberAppColorScheme(
    settings: AppearanceSettings,
    systemInDark: Boolean = isSystemInDarkTheme()
): ColorScheme {
    val context = LocalContext.current

    val isDark = when (settings.darkMode) {
        DarkModePreference.System -> systemInDark
        DarkModePreference.Light -> false
        DarkModePreference.Dark -> true
    }

    return remember(settings, isDark, context) {
        val isAmoled = isDark && settings.amoledDark
        val isSystemDynamic = settings.seedColorHex == SYSTEM_DYNAMIC_COLOR_HEX

        val seedColor = if (isSystemDynamic) {
            getSystemDynamicSwatch(context).primary
        } else {
            parseHexColor(settings.seedColorHex)
        }
        val style = settings.paletteStyle.toMaterialKolorStyle()
        val isExtended = settings.specVersion == ColorSpecVersion.Spec2025

        dynamicColorScheme(
            seedColor = seedColor,
            isDark = isDark,
            isAmoled = isAmoled,
            style = style,
            isExtendedFidelity = isExtended
        )
    }
}

/**
 * 根据外观设置动态计算并记忆 [ExpressiveAccentColors]。
 */
@Composable
fun rememberAppAccentColors(
    settings: AppearanceSettings,
    systemInDark: Boolean = isSystemInDarkTheme()
): ExpressiveAccentColors {
    val context = LocalContext.current

    val isDark = when (settings.darkMode) {
        DarkModePreference.System -> systemInDark
        DarkModePreference.Light -> false
        DarkModePreference.Dark -> true
    }

    return remember(settings, isDark, context) {
        val isSystemDynamic = settings.seedColorHex == SYSTEM_DYNAMIC_COLOR_HEX
        val seedColor = if (isSystemDynamic) {
            getSystemDynamicSwatch(context).primary
        } else {
            parseHexColor(settings.seedColorHex)
        }
        ExpressiveAccentColors.from(isDark = isDark, seedColor = seedColor)
    }
}
