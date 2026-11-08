package com.dollchestra.aperire.ui.components.readersettings

import android.content.Context
import android.graphics.Typeface
import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.CustomFontItem
import com.dollchestra.aperire.domain.reader.ReaderThemeItem
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.ReadingThemePreset
import com.dollchestra.aperire.ui.designsystem.theme.parseHexColor

// =============================================================================
// 阅读器纸张与排版色彩体系 (Reading Colors)
// =============================================================================

/**
 * 阅读器正文渲染专用色彩方案。
 *
 * 独立于全局 Material 3 动态色彩体系，专职负责纸张背景、文字排版、状态栏遮罩与页脚色阶。
 */
@Immutable
data class ReadingColors(
    val background: Color,
    val onBackground: Color,
    val surface: Color,
    val onSurface: Color,
    val isDark: Boolean
)

/**
 * 内置阅读器主题模板规范定义（单一事实源 SSOT）。
 */
data class BuiltInReaderTheme(
    val id: String,
    @get:StringRes val nameRes: Int,
    val lightBgHex: String,
    val lightTextHex: String,
    val darkBgHex: String,
    val darkTextHex: String
) {
    /** 将内置模板转换为领域层持久化主题模型。 */
    fun toReaderThemeItem(name: String): ReaderThemeItem =
        ReaderThemeItem(id, name, true, lightBgHex, lightTextHex, darkBgHex, darkTextHex)

    /** 根据明暗模式将当前内置主题模板解析为 [ReadingColors] 运行时模型。 */
    fun toReadingColors(isDark: Boolean): ReadingColors {
        val bgHex = if (isDark) darkBgHex else lightBgHex
        val fgHex = if (isDark) darkTextHex else lightTextHex

        val bg = parseHexColor(bgHex)
        val fg = parseHexColor(fgHex)

        val surface = if (isDark) {
            Color(
                red = (bg.red + 0.05f).coerceAtMost(1f),
                green = (bg.green + 0.05f).coerceAtMost(1f),
                blue = (bg.blue + 0.05f).coerceAtMost(1f),
                alpha = 1f
            )
        } else {
            Color(
                red = (bg.red - 0.05f).coerceAtLeast(0f),
                green = (bg.green - 0.05f).coerceAtLeast(0f),
                blue = (bg.blue - 0.05f).coerceAtLeast(0f),
                alpha = 1f
            )
        }
        val onSurface = Color(
            red = (fg.red * 0.7f + bg.red * 0.3f),
            green = (fg.green * 0.7f + bg.green * 0.3f),
            blue = (fg.blue * 0.7f + bg.blue * 0.3f),
            alpha = 1f
        )

        return ReadingColors(
            background = bg,
            onBackground = fg,
            surface = surface,
            onSurface = onSurface,
            isDark = isDark
        )
    }
}

/**
 * 官方 5 大经典内置阅读器预设主题单一事实源（纸张 Paper、麦芒 Wheat、初草 Grass、深海 Deep Sea、落日 Sunset）。
 */
val BuiltInReaderThemes: List<BuiltInReaderTheme> = listOf(
    BuiltInReaderTheme("paper", R.string.theme_paper, "#F9F9FA", "#18191B", "#000000", "#ADADAD"),
    BuiltInReaderTheme("wheat", R.string.theme_wheat, "#F5EEDC", "#382B1E", "#181512", "#C8BEB0"),
    BuiltInReaderTheme("grass", R.string.theme_grass, "#EBF3EA", "#1E2D20", "#121913", "#B8C7B9"),
    BuiltInReaderTheme("deep_sea", R.string.theme_deep_sea, "#EEF3F8", "#1B2735", "#0E1724", "#96A9BC"),
    BuiltInReaderTheme("sunset", R.string.theme_sunset, "#FBF0E6", "#3D2618", "#1B1410", "#D1BAA8")
)

/**
 * 供 Compose UI 快速获取带当前语言本地化名称的内置主题列表。
 */
@Composable
fun rememberBuiltInReaderThemes(): List<ReaderThemeItem> {
    val resources = LocalContext.current.resources
    return remember(resources) {
        BuiltInReaderThemes.map { it.toReaderThemeItem(resources.getString(it.nameRes)) }
    }
}

/**
 * 将领域层通用主题配置项根据当前明暗状态解析为完整的 [ReadingColors] 运行时模型。
 */
fun ReaderThemeItem.toReadingColors(isDark: Boolean): ReadingColors {
    val bgHex = if (isDark) darkBgHex else lightBgHex
    val fgHex = if (isDark) darkTextHex else lightTextHex

    val bg = parseHexColor(bgHex)
    val fg = parseHexColor(fgHex)

    val surface = if (isDark) {
        Color(
            red = (bg.red + 0.05f).coerceAtMost(1f),
            green = (bg.green + 0.05f).coerceAtMost(1f),
            blue = (bg.blue + 0.05f).coerceAtMost(1f),
            alpha = 1f
        )
    } else {
        Color(
            red = (bg.red - 0.05f).coerceAtLeast(0f),
            green = (bg.green - 0.05f).coerceAtLeast(0f),
            blue = (bg.blue - 0.05f).coerceAtLeast(0f),
            alpha = 1f
        )
    }
    val onSurface = Color(
        red = (fg.red * 0.7f + bg.red * 0.3f),
        green = (fg.green * 0.7f + bg.green * 0.3f),
        blue = (fg.blue * 0.7f + bg.blue * 0.3f),
        alpha = 1f
    )

    return ReadingColors(
        background = bg,
        onBackground = fg,
        surface = surface,
        onSurface = onSurface,
        isDark = isDark
    )
}

/**
 * 将预设枚举转换为 [ReadingColors] 运行时模型（以 [BuiltInReaderThemes] 为单一事实源）。
 */
fun ReadingThemePreset.toColors(isDark: Boolean = false): ReadingColors {
    val theme = BuiltInReaderThemes.find { it.id == this.id } ?: BuiltInReaderThemes[1]
    return theme.toReadingColors(isDark)
}

/**
 * 从阅读器偏好与系统深色模式状态中解析当前应生效的 [ReadingColors]。
 */
fun ReadingSettings.resolveColors(isSystemInDark: Boolean): ReadingColors {
    val isDark = if (themeFollowSystem) isSystemInDark else themeManualDarkMode
    val customTheme = customThemes.find { it.id.equals(selectedThemeId, ignoreCase = true) }
    if (customTheme != null) {
        return customTheme.toReadingColors(isDark)
    }
    val builtIn = BuiltInReaderThemes.find { it.id.equals(selectedThemeId, ignoreCase = true) }
        ?: (BuiltInReaderThemes.find { it.id == themePreset.id } ?: BuiltInReaderThemes[1])
    return builtIn.toReadingColors(isDark)
}

/** 全局阅读色彩方案 CompositionLocal，默认使用麦芒小麦色（Wheat）。 */
val LocalReadingColors = staticCompositionLocalOf { ReadingThemePreset.Wheat.toColors(isDark = false) }

/**
 * 阅读器专属色彩上下文提供器（基于阅读设置动态解析）。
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

// =============================================================================
// 阅读器正文字体体系 (Reader Typography)
// =============================================================================

/**
 * 阅读器内置字体选项数据规范模型。
 */
data class ReaderFontOption(
    val id: String,
    @get:StringRes val titleRes: Int,
    @get:StringRes val descRes: Int? = null,
    val fontFamily: FontFamily
)

/** 内置默认系统字体选项列表。 */
val DefaultReaderFontOptions: List<ReaderFontOption> = listOf(
    ReaderFontOption("system", R.string.reader_settings_font_system, R.string.reader_font_settings_font_sans_desc, FontFamily.Default),
    ReaderFontOption("serif", R.string.reader_font_settings_font_serif, R.string.reader_font_settings_font_serif_desc, FontFamily.Serif)
)

/**
 * 将偏好配置项中的字体 ID 安全转换为对应的 Compose [FontFamily]。
 */
fun String?.toReaderFontFamily(): FontFamily = when (this) {
    "serif", "noto_serif" -> FontFamily.Serif
    "noto_sans" -> FontFamily.SansSerif
    "kaiti" -> FontFamily.Cursive
    else -> FontFamily.Default
}

/**
 * 统一解析阅读器字体族，优先匹配本地导入字体，其次匹配内置选项与通用回退。
 */
fun resolveReaderFontFamily(
    context: Context,
    fontPreset: String,
    customFonts: List<CustomFontItem>
): FontFamily {
    val custom = customFonts.find { it.id == fontPreset }
    if (custom != null) {
        val file = context.filesDir.resolve("fonts").resolve(custom.fileName)
        if (file.exists()) {
            runCatching {
                val typeface = Typeface.createFromFile(file)
                FontFamily(typeface)
            }.getOrNull()?.let { return it }
        }
    }
    return DefaultReaderFontOptions.find { it.id == fontPreset }?.fontFamily
        ?: fontPreset.toReaderFontFamily()
}
