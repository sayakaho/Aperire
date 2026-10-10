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
import com.dollchestra.aperire.domain.model.AppearanceSettings
import com.dollchestra.aperire.domain.model.ColorSpecVersion
import com.dollchestra.aperire.domain.model.DarkModePreference
import com.dollchestra.aperire.domain.model.PaletteStylePreference
import com.dollchestra.aperire.domain.model.SYSTEM_DYNAMIC_COLOR_HEX
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme

/**
 * 四分区色彩模型（上半1/2 Primary，左下1/4 Secondary，右下1/4 Tertiary，外层/中心 Container）
 */
data class FourZoneColors(
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val container: Color
)

/**
 * 将偏好风格映射为 material-kolor 的 PaletteStyle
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
 * HEX 颜色安全解析器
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
 * 获取系统动态壁纸的四分区配色方案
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
 * 根据种子色和调色盘风格生成四分区配色方案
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
 * 根据外观设置动态计算并记忆 ColorScheme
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

        val baseScheme = dynamicColorScheme(
            seedColor = seedColor,
            isDark = isDark,
            isAmoled = isAmoled,
            style = style,
            isExtendedFidelity = isExtended
        )

        // 将全局画布底色（surface / background）降阶映射为沉静低对比的 surfaceContainer，
        // 浮岛卡片与列表条目使用 surfaceBright，形成通透醒目的现代 MD3E 层级。
        // AMOLED 纯黑模式下维持纯黑基底以兼顾省电与极致对比度。
        if (isAmoled) {
            baseScheme
        } else {
            baseScheme.copy(
                surface = baseScheme.surfaceContainer,
                background = baseScheme.surfaceContainer
            )
        }
    }
}
