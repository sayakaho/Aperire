package com.dollchestra.aperire.ui.theme

import android.content.Context
import android.graphics.Typeface
import androidx.annotation.StringRes
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.CustomFontItem

private var cachedTitleFontFamily: FontFamily? = null

/**
 * 获取带 CJK 自定义降级回退的西文与中文字体组合族。
 *
 * 优先采用 Lora 衬线字体展示西文/数字，自动回退到思源宋体粗体展示汉字。
 */
fun getTitleFontFamily(context: Context): FontFamily {
    cachedTitleFontFamily?.let { return it }
    val loraFont = android.graphics.fonts.Font.Builder(context.resources, R.font.lora_bold).build()
    val cjkFont = android.graphics.fonts.Font.Builder(context.resources, R.font.source_han_serif_bold).build()
    val loraFamily = android.graphics.fonts.FontFamily.Builder(loraFont).build()
    val cjkFamily = android.graphics.fonts.FontFamily.Builder(cjkFont).build()
    val typeface = Typeface.CustomFallbackBuilder(loraFamily)
        .addCustomFallback(cjkFamily)
        .build()
    val family = FontFamily(typeface)
    cachedTitleFontFamily = family
    return family
}

/**
 * Material 3 Expressive (MD3E) 全局排版文字规范体系。
 */
val ExpressiveTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.25).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 34.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 32.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 28.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.15.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.25.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    )
)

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
