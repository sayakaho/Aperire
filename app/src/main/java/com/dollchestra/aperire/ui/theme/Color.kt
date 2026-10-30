package com.dollchestra.aperire.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.ktx.harmonize
import com.materialkolor.palettes.TonalPalette
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 预设动态主题种子色数据模型。
 *
 * Material 3 Expressive 动态色彩引擎仅需单一种子色，
 * 即可依托 HCT 色彩空间算法与指定调色板风格动态推导完整的色阶。
 */
data class SeedColorPreset(
    val name: String,
    val color: Color,
    val hex: String
)

/**
 * Material 3 Expressive 8 大官方精选预设种子色集合。
 */
val DefaultSeedColorPresets = listOf(
    SeedColorPreset("Green", Color(0xFF2E6B47), "#2E6B47"),
    SeedColorPreset("Coral", Color(0xFF9C4146), "#9C4146"),
    SeedColorPreset("Pink", Color(0xFF8C4A60), "#8C4A60"),
    SeedColorPreset("Purple", Color(0xFF6750A4), "#6750A4"),
    SeedColorPreset("Cyan", Color(0xFF00677F), "#00677F"),
    SeedColorPreset("Amber", Color(0xFF8A5100), "#8A5100"),
    SeedColorPreset("Blue", Color(0xFF2B5B9E), "#2B5B9E"),
    SeedColorPreset("Teal", Color(0xFF006A60), "#006A60")
)

/**
 * 满足 Material 3 Expressive 图标底座容器与前景符号对比度规范的双色对。
 *
 * 浅色模式锚定 Tone 90 (容器) 与 Tone 20~30 (前景)，深色模式锚定 Tone 30 (容器) 与 Tone 90 (前景)。
 */
data class ExpressiveAccentPair(
    val container: Color,
    val onContainer: Color
)

/**
 * 跨色相环均匀分布的多彩强调角色定义。
 *
 * 支持开箱即用的标准 M3 Tonal 配对，亦支持依托 [Color.harmonize] 与种子色发生动态微调。
 */
enum class ExpressiveAccent(
    val baseColor: Color,
    val lightPair: ExpressiveAccentPair,
    val darkPair: ExpressiveAccentPair
) {
    Blue(
        baseColor = Color(0xFF005AC1),
        lightPair = ExpressiveAccentPair(container = Color(0xFFD7E3FF), onContainer = Color(0xFF005AC1)),
        darkPair = ExpressiveAccentPair(container = Color(0xFF004A77), onContainer = Color(0xFFC2E7FF))
    ),
    Green(
        baseColor = Color(0xFF2E6B47),
        lightPair = ExpressiveAccentPair(container = Color(0xFFCBEFD0), onContainer = Color(0xFF042106)),
        darkPair = ExpressiveAccentPair(container = Color(0xFF324F34), onContainer = Color(0xFFCBEFD0))
    ),
    Amber(
        baseColor = Color(0xFF8A5100),
        lightPair = ExpressiveAccentPair(container = Color(0xFFFFDEAC), onContainer = Color(0xFF281900)),
        darkPair = ExpressiveAccentPair(container = Color(0xFF6E4E13), onContainer = Color(0xFFFFDEAC))
    ),
    Coral(
        baseColor = Color(0xFF9C4146),
        lightPair = ExpressiveAccentPair(container = Color(0xFFFFD8E4), onContainer = Color(0xFF631835)),
        darkPair = ExpressiveAccentPair(container = Color(0xFF7D5260), onContainer = Color(0xFFFFD8E4))
    ),
    Purple(
        baseColor = Color(0xFF6750A4),
        lightPair = ExpressiveAccentPair(container = Color(0xFFFFD8EC), onContainer = Color(0xFF631B4B)),
        darkPair = ExpressiveAccentPair(container = Color(0xFF633B48), onContainer = Color(0xFFFFD8EC))
    ),
    Teal(
        baseColor = Color(0xFF006A60),
        lightPair = ExpressiveAccentPair(container = Color(0xFFCCE8EA), onContainer = Color(0xFF004F58)),
        darkPair = ExpressiveAccentPair(container = Color(0xFF004F58), onContainer = Color(0xFF88FAFF))
    ),
    Cyan(
        baseColor = Color(0xFF00677F),
        lightPair = ExpressiveAccentPair(container = Color(0xFFACEFEE), onContainer = Color(0xFF002022)),
        darkPair = ExpressiveAccentPair(container = Color(0xFF004D61), onContainer = Color(0xFFACEFEE))
    ),
    Slate(
        baseColor = Color(0xFF3E4C63),
        lightPair = ExpressiveAccentPair(container = Color(0xFFD7E3FF), onContainer = Color(0xFF253347)),
        darkPair = ExpressiveAccentPair(container = Color(0xFF3E4C63), onContainer = Color(0xFFD7E3FF))
    ),
    Neutral(
        baseColor = Color(0xFF44474F),
        lightPair = ExpressiveAccentPair(container = Color(0xFFEFF1F7), onContainer = Color(0xFF44474F)),
        darkPair = ExpressiveAccentPair(container = Color(0xFF3F474D), onContainer = Color(0xFFDEE3EB))
    );

    /**
     * 解析该强调角色的双色对。
     * 若传入 [seedColor]，则通过 HCT 调和算法向主题色微偏转；否则直接返回经过视觉校准的标准固定配对。
     */
    fun resolve(isDark: Boolean, seedColor: Color? = null): ExpressiveAccentPair {
        if (seedColor == null) {
            return if (isDark) darkPair else lightPair
        }
        val harmonized = baseColor.harmonize(seedColor)
        val palette = TonalPalette.fromInt(harmonized.toArgb())
        return if (isDark) {
            ExpressiveAccentPair(
                container = Color(palette.tone(30)),
                onContainer = Color(palette.tone(90))
            )
        } else {
            ExpressiveAccentPair(
                container = Color(palette.tone(90)),
                onContainer = Color(palette.tone(20))
            )
        }
    }
}

/**
 * 全套 Material 3 Expressive 强调色彩集合。
 */
@Immutable
data class ExpressiveAccentColors(
    val blue: ExpressiveAccentPair,
    val green: ExpressiveAccentPair,
    val amber: ExpressiveAccentPair,
    val coral: ExpressiveAccentPair,
    val purple: ExpressiveAccentPair,
    val teal: ExpressiveAccentPair,
    val cyan: ExpressiveAccentPair,
    val slate: ExpressiveAccentPair,
    val neutral: ExpressiveAccentPair
) {
    operator fun get(accent: ExpressiveAccent): ExpressiveAccentPair = when (accent) {
        ExpressiveAccent.Blue -> blue
        ExpressiveAccent.Green -> green
        ExpressiveAccent.Amber -> amber
        ExpressiveAccent.Coral -> coral
        ExpressiveAccent.Purple -> purple
        ExpressiveAccent.Teal -> teal
        ExpressiveAccent.Cyan -> cyan
        ExpressiveAccent.Slate -> slate
        ExpressiveAccent.Neutral -> neutral
    }

    companion object {
        fun from(isDark: Boolean, seedColor: Color? = null): ExpressiveAccentColors = ExpressiveAccentColors(
            blue = ExpressiveAccent.Blue.resolve(isDark, seedColor),
            green = ExpressiveAccent.Green.resolve(isDark, seedColor),
            amber = ExpressiveAccent.Amber.resolve(isDark, seedColor),
            coral = ExpressiveAccent.Coral.resolve(isDark, seedColor),
            purple = ExpressiveAccent.Purple.resolve(isDark, seedColor),
            teal = ExpressiveAccent.Teal.resolve(isDark, seedColor),
            cyan = ExpressiveAccent.Cyan.resolve(isDark, seedColor),
            slate = ExpressiveAccent.Slate.resolve(isDark, seedColor),
            neutral = ExpressiveAccent.Neutral.resolve(isDark, seedColor)
        )
    }
}

/**
 * 全局强调色彩上下文 CompositionLocal。
 */
val LocalExpressiveAccentColors = staticCompositionLocalOf {
    ExpressiveAccentColors.from(isDark = false)
}

/**
 * 伴随 [MaterialTheme] 注入的强调色彩集合只读扩展。
 */
val MaterialTheme.accentColors: ExpressiveAccentColors
    @Composable
    @ReadOnlyComposable
    get() = LocalExpressiveAccentColors.current

/**
 * 响应当前主题明暗与可选种子色上下文的便捷获取函数。
 */
@Composable
fun ExpressiveAccent.color(seedColor: Color? = null): ExpressiveAccentPair {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return remember(this, isDark, seedColor) {
        resolve(isDark = isDark, seedColor = seedColor)
    }
}

/**
 * 将 Compose [Color] 转换为大写 `#RRGGBB` 格式十六进制字符串。
 */
fun Color.toHex(): String {
    val r = (red * 255).roundToInt().coerceIn(0, 255)
    val g = (green * 255).roundToInt().coerceIn(0, 255)
    val b = (blue * 255).roundToInt().coerceIn(0, 255)
    return String.format(Locale.US, "#%02X%02X%02X", r, g, b)
}
