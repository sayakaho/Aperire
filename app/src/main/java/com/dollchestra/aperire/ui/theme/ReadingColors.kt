package com.dollchestra.aperire.ui.theme

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.model.ReaderThemeItem
import com.dollchestra.aperire.domain.model.ReadingSettings
import com.dollchestra.aperire.domain.model.ReadingThemePreset

/**
 * 阅读器正文渲染专用色彩方案。
 *
 * 独立于全局 Material 3 动态色彩体系，专职负责纸张背景、文字排版、状态栏遮罩与页脚色阶。
 *
 * @property background 正文纸张背景色 [Color]
 * @property onBackground 正文主文本颜色 [Color]
 * @property surface 状态栏与卡片微表面背景色 [Color]
 * @property onSurface 次级弱化文本颜色 [Color]
 * @property isDark 当前主题是否为暗色模式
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
 *
 * @property id 主题唯一字符串标识
 * @property nameRes 本地化主题名称字符串资源 ID
 * @property lightBgHex 浅色模式背景色十六进制串
 * @property lightTextHex 浅色模式文本前景色十六进制串
 * @property darkBgHex 暗色模式背景色十六进制串
 * @property darkTextHex 暗色模式文本前景色十六进制串
 */
data class BuiltInReaderTheme(
    val id: String,
    @get:StringRes val nameRes: Int,
    val lightBgHex: String,
    val lightTextHex: String,
    val darkBgHex: String,
    val darkTextHex: String
) {
    /**
     * 将内置模板转换为领域层持久化主题模型。
     *
     * @param name 当前语言环境下的主题显示名称
     * @return 转换后的 [ReaderThemeItem]
     */
    fun toReaderThemeItem(name: String): ReaderThemeItem =
        ReaderThemeItem(id, name, true, lightBgHex, lightTextHex, darkBgHex, darkTextHex)

    /**
     * 根据明暗模式将当前内置主题模板解析为 [ReadingColors] 运行时模型。
     *
     * @param isDark 是否应用暗色配置
     * @return 对应的 [ReadingColors] 运行时色彩方案
     */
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
val BuiltInReaderThemes: List<BuiltInReaderTheme>
    get() = listOf(
        BuiltInReaderTheme("paper", R.string.theme_paper, "#F9F9FA", "#18191B", "#000000", "#ADADAD"),
        BuiltInReaderTheme("wheat", R.string.theme_wheat, "#F5EEDC", "#382B1E", "#181512", "#C8BEB0"),
        BuiltInReaderTheme("grass", R.string.theme_grass, "#EBF3EA", "#1E2D20", "#121913", "#B8C7B9"),
        BuiltInReaderTheme("deep_sea", R.string.theme_deep_sea, "#EEF3F8", "#1B2735", "#0E1724", "#96A9BC"),
        BuiltInReaderTheme("sunset", R.string.theme_sunset, "#FBF0E6", "#3D2618", "#1B1410", "#D1BAA8")
    )

/**
 * 供 Compose UI 快速获取带当前语言本地化名称的内置主题列表。
 *
 * @return 带有本地化标题的内置主题列表 [ReaderThemeItem]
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
 *
 * @param isDark 是否按暗色模式解析
 * @return 组装完成的 [ReadingColors] 实例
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
 *
 * @param isDark 是否按暗色模式解析
 * @return 匹配的 [ReadingColors]
 */
fun ReadingThemePreset.toColors(isDark: Boolean = false): ReadingColors {
    val theme = BuiltInReaderThemes.find { it.id == this.id } ?: BuiltInReaderThemes[1]
    return theme.toReadingColors(isDark)
}

/**
 * 从阅读器偏好与系统深色模式状态中解析当前应生效的 [ReadingColors]。
 *
 * 优先匹配自定义主题，其次回退至内置预设主题。
 *
 * @param isSystemInDark 当前宿主系统是否正处于深色模式
 * @return 解析得到的当前活跃阅读色彩模型 [ReadingColors]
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
