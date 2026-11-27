package com.dollchestra.aperire.ui.designsystem.theme

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.materialkolor.material3.ktx.animateColorScheme

/**
 * Aperire 应用程序顶级主题根容器。
 *
 * 聚合动态 Material 3 [ColorScheme]、[MotionScheme.expressive] 物理动效规范、
 * 中西文融合排版体系 [ExpressiveTypography] 与 [ExpressiveShapes] 形状规范。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AperireTheme(
    appearanceSettings: AppearanceSettings = AppearanceSettings(),
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val targetColorScheme = rememberAppColorScheme(settings = appearanceSettings)
    val colorScheme = animateColorScheme(
        colorScheme = targetColorScheme,
        animationSpec = { MotionTokens.smoothPlacement() },
    )
    val accentColors = rememberAppAccentColors(settings = appearanceSettings)

    val titleFontFamily = remember(context) { getTitleFontFamily(context) }
    val typography = remember(titleFontFamily) {
        ExpressiveTypography.copy(
            headlineLarge = ExpressiveTypography.headlineLarge.copy(fontFamily = titleFontFamily),
            headlineMedium = ExpressiveTypography.headlineMedium.copy(fontFamily = titleFontFamily),
            headlineSmall = ExpressiveTypography.headlineSmall.copy(fontFamily = titleFontFamily),
            titleLarge = ExpressiveTypography.titleLarge.copy(fontFamily = titleFontFamily),
        )
    }

    CompositionLocalProvider(LocalExpressiveAccentColors provides accentColors) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            typography = typography,
            shapes = ExpressiveShapes,
            content = content,
        )
    }
}
