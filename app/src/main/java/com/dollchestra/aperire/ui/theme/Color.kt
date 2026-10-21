package com.dollchestra.aperire.ui.theme

import androidx.compose.ui.graphics.Color
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 预设动态主题种子色数据模型。
 *
 * Material 3 Expressive 动态色彩引擎仅需单一种子色，
 * 即可依托 HCT 色彩空间算法与指定调色板风格动态推导完整的色阶。
 *
 * @property name 种子色英文语义标识名称
 * @property color 种子色 [Color] 实例
 * @property hex 十六进制颜色字符串（如 "#2E6B47"）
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
 * 将 Compose [Color] 转换为大写 `#RRGGBB` 格式十六进制字符串。
 *
 * @return 格式化后的十六进制颜色字符串（如 "#2E6B47"）
 */
fun Color.toHex(): String {
    val r = (red * 255).roundToInt().coerceIn(0, 255)
    val g = (green * 255).roundToInt().coerceIn(0, 255)
    val b = (blue * 255).roundToInt().coerceIn(0, 255)
    return String.format(Locale.US, "#%02X%02X%02X", r, g, b)
}
