package com.dollchestra.aperire.ui.designsystem.theme

import android.content.Context
import android.graphics.Typeface
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R

private val titleFontFamilyLock = Any()

@Volatile
private var cachedTitleFontFamily: FontFamily? = null

/**
 * 带 CJK 降级回退的西文与中文字体组合族：优先 Lora 衬线展示西文/数字，自动回退到思源宋体粗体展示汉字。
 */
fun getTitleFontFamily(context: Context): FontFamily {
    cachedTitleFontFamily?.let { return it }
    return synchronized(titleFontFamilyLock) {
        cachedTitleFontFamily ?: run {
            val resources = (context.applicationContext ?: context).resources
            val loraFont = android.graphics.fonts.Font.Builder(resources, R.font.lora_bold).build()
            val cjkFont = android.graphics.fonts.Font.Builder(resources, R.font.source_han_serif_bold).build()
            val loraFamily = android.graphics.fonts.FontFamily.Builder(loraFont).build()
            val cjkFamily = android.graphics.fonts.FontFamily.Builder(cjkFont).build()
            val typeface = Typeface.CustomFallbackBuilder(loraFamily)
                .addCustomFallback(cjkFamily)
                .build()
            FontFamily(typeface).also { cachedTitleFontFamily = it }
        }
    }
}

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
