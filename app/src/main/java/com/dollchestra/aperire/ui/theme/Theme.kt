package com.dollchestra.aperire.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.dollchestra.aperire.domain.model.AppearanceSettings
import com.dollchestra.aperire.domain.model.ReadingSettings
import com.dollchestra.aperire.domain.model.ReadingThemePreset

/**
 * Aperire 应用程序顶级主题根容器。
 *
 * 聚合动态 Material 3 [ColorScheme]、中西文融合排版体系 [ExpressiveTypography]
 * 与 [ExpressiveShapes] 形状规范，注入至 [MaterialTheme]。
 *
 * @param appearanceSettings 当前生效的外观偏好配置 [AppearanceSettings]
 * @param content 子级 Composable 视图内容
 */
@Composable
fun AperireTheme(
    appearanceSettings: AppearanceSettings = AppearanceSettings(),
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = rememberAppColorScheme(settings = appearanceSettings)

    val titleFontFamily = remember(context) { getTitleFontFamily(context) }
    val typography = remember(titleFontFamily) {
        ExpressiveTypography.copy(
            headlineLarge = ExpressiveTypography.headlineLarge.copy(fontFamily = titleFontFamily),
            headlineMedium = ExpressiveTypography.headlineMedium.copy(fontFamily = titleFontFamily),
            headlineSmall = ExpressiveTypography.headlineSmall.copy(fontFamily = titleFontFamily),
            titleLarge = ExpressiveTypography.titleLarge.copy(fontFamily = titleFontFamily),
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        shapes = ExpressiveShapes,
        content = content
    )
}

/**
 * 阅读器专属色彩上下文提供器（基于阅读设置动态解析）。
 *
 * 将解析出的 [ReadingColors] 绑定至 [LocalReadingColors] CompositionLocal。
 *
 * @param settings 当前生效的阅读器设置项 [ReadingSettings]
 * @param content 作用域内的阅读器子视图内容
 */
@Composable
fun ReadingThemeProvider(
    settings: ReadingSettings,
    content: @Composable () -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val readingColors = remember(settings, isDark) {
        settings.resolveColors(isDark)
    }
    CompositionLocalProvider(LocalReadingColors provides readingColors) {
        content()
    }
}

/**
 * 阅读器专属色彩上下文提供器（基于固定主题枚举解析）。
 *
 * @param preset 目标预设阅读主题枚举 [ReadingThemePreset]
 * @param content 作用域内的阅读器子视图内容
 */
@Composable
fun ReadingThemeProvider(
    preset: ReadingThemePreset,
    content: @Composable () -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val readingColors = remember(preset, isDark) {
        preset.toColors(isDark)
    }
    CompositionLocalProvider(LocalReadingColors provides readingColors) {
        content()
    }
}