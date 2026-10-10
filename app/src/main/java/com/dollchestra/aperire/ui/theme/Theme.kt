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