package com.dollchestra.aperire.ui.reader

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.Font as PlatformFont
import android.graphics.fonts.FontFamily as PlatformFontFamily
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
import com.dollchestra.aperire.data.storage.ReaderResourceStorage
import com.dollchestra.aperire.domain.reader.CustomFontItem
import com.dollchestra.aperire.domain.reader.ReaderThemeItem
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.theme.parseHexColor

private const val SURFACE_LIGHTNESS_OFFSET = 0.05f
private const val ON_SURFACE_FG_RATIO = 0.7f
private const val ON_SURFACE_BG_RATIO = 0.3f

@Immutable
data class ReadingColors(
    val background: Color,
    val onBackground: Color,
    val surface: Color,
    val onSurface: Color,
    val isDark: Boolean
)

data class BuiltInReaderTheme(
    val id: String,
    @get:StringRes val nameRes: Int,
    val lightBgHex: String,
    val lightTextHex: String,
    val darkBgHex: String,
    val darkTextHex: String
) {
    fun toReaderThemeItem(name: String): ReaderThemeItem =
        ReaderThemeItem(id, name, true, lightBgHex, lightTextHex, darkBgHex, darkTextHex)

    fun toReadingColors(isDark: Boolean): ReadingColors =
        computeReadingColors(if (isDark) darkBgHex else lightBgHex, if (isDark) darkTextHex else lightTextHex, isDark)
}

val BuiltInReaderThemes: List<BuiltInReaderTheme> = listOf(
    BuiltInReaderTheme("paper", R.string.theme_paper, "#F9F9FA", "#18191B", "#000000", "#ADADAD"),
    BuiltInReaderTheme(ReadingSettings.DEFAULT_THEME_ID, R.string.theme_wheat, "#F5EEDC", "#382B1E", "#181512", "#C8BEB0"),
    BuiltInReaderTheme("grass", R.string.theme_grass, "#EBF3EA", "#1E2D20", "#121913", "#B8C7B9"),
    BuiltInReaderTheme("deep_sea", R.string.theme_deep_sea, "#EEF3F8", "#1B2735", "#0E1724", "#96A9BC"),
    BuiltInReaderTheme("sunset", R.string.theme_sunset, "#FBF0E6", "#3D2618", "#1B1410", "#D1BAA8")
)

val LocalReadingColors = staticCompositionLocalOf { defaultBuiltInTheme().toReadingColors(isDark = false) }

data class ReaderFontOption(
    val id: String,
    @get:StringRes val titleRes: Int,
    @get:StringRes val descRes: Int? = null,
    val fontFamily: FontFamily
)

val DefaultReaderFontOptions: List<ReaderFontOption> = listOf(
    ReaderFontOption("system", R.string.reader_settings_font_system, R.string.reader_font_settings_font_sans_desc, FontFamily.Default),
    ReaderFontOption("serif", R.string.reader_font_settings_font_serif, R.string.reader_font_settings_font_serif_desc, FontFamily.Serif)
)

@Composable
fun rememberBuiltInReaderThemes(): List<ReaderThemeItem> {
    val resources = LocalContext.current.resources
    return remember(resources) {
        BuiltInReaderThemes.map { it.toReaderThemeItem(resources.getString(it.nameRes)) }
    }
}

@Composable
fun ReadingThemeProvider(
    settings: ReadingSettings,
    content: @Composable () -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val readingColors = remember(
        settings.selectedThemeId,
        settings.customThemes,
        settings.themeMode,
        isDark
    ) {
        settings.resolveColors(isDark)
    }
    CompositionLocalProvider(LocalReadingColors provides readingColors) {
        content()
    }
}

fun ReadingSettings.resolveColors(isSystemInDark: Boolean): ReadingColors {
    val isDark = when (themeMode) {
        DarkModePreference.System -> isSystemInDark
        DarkModePreference.Light -> false
        DarkModePreference.Dark -> true
    }
    val customTheme = customThemes.find { it.id.equals(selectedThemeId, ignoreCase = true) }
    if (customTheme != null) {
        return customTheme.toReadingColors(isDark)
    }
    val builtIn = BuiltInReaderThemes.find { it.id.equals(selectedThemeId, ignoreCase = true) }
        ?: defaultBuiltInTheme()
    return builtIn.toReadingColors(isDark)
}

fun ReaderThemeItem.toReadingColors(isDark: Boolean): ReadingColors =
    computeReadingColors(if (isDark) darkBgHex else lightBgHex, if (isDark) darkTextHex else lightTextHex, isDark)

fun String?.toReaderFontFamily(): FontFamily = when (this) {
    "serif", "noto_serif" -> FontFamily.Serif
    "noto_sans" -> FontFamily.SansSerif
    "kaiti" -> FontFamily.Cursive
    else -> FontFamily.Default
}

@Volatile
private var activeCustomFontFamily: Pair<String, FontFamily>? = null

fun evictReaderFontFamilyCache(fileName: String? = null) {
    if (fileName == null || activeCustomFontFamily?.first?.contains(fileName) == true) {
        activeCustomFontFamily = null
    }
}

fun resolveReaderFontFamily(
    context: Context,
    fontPreset: String,
    customFonts: List<CustomFontItem>,
    fallbackFontPresets: List<String> = emptyList()
): FontFamily {
    val orderedPresets = buildList {
        add(fontPreset)
        for (preset in fallbackFontPresets) {
            if (preset.isNotBlank() && preset !in this) {
                add(preset)
            }
        }
    }

    val customFiles = orderedPresets.mapNotNull { preset ->
        customFonts.find { it.id == preset }
            ?.let { ReaderResourceStorage.resolveFontFile(context, it.fileName) }
            ?.takeIf { it.exists() }
    }

    if (customFiles.isNotEmpty()) {
        val systemFallback = orderedPresets.firstNotNullOfOrNull { preset ->
            when (preset) {
                "serif", "noto_serif" -> "serif"
                "system", "noto_sans" -> "sans-serif"
                else -> null
            }
        } ?: "sans-serif"
        val cacheKey = "${customFiles.joinToString("|") { it.name }}|$systemFallback"
        val cached = activeCustomFontFamily
        if (cached != null && cached.first == cacheKey) {
            return cached.second
        }
        val loadedFamily = runCatching {
            val platformFamilies = customFiles.mapNotNull { file ->
                runCatching {
                    val font = PlatformFont.Builder(file).build()
                    PlatformFontFamily.Builder(font).build()
                }.getOrNull()
            }
            if (platformFamilies.isEmpty()) {
                Typeface.createFromFile(customFiles.first())
            } else {
                val builder = Typeface.CustomFallbackBuilder(platformFamilies.first())
                for (i in 1 until platformFamilies.size) {
                    builder.addCustomFallback(platformFamilies[i])
                }
                builder.setSystemFallback(systemFallback)
                builder.build()
            }
        }.map { FontFamily(it) }.getOrNull()

        if (loadedFamily != null) {
            activeCustomFontFamily = cacheKey to loadedFamily
            return loadedFamily
        }
    } else {
        activeCustomFontFamily = null
    }

    return DefaultReaderFontOptions.find { it.id == fontPreset }?.fontFamily
        ?: fontPreset.toReaderFontFamily()
}

internal fun computeReadingColors(
    bgHex: String,
    fgHex: String,
    isDark: Boolean
): ReadingColors {
    val bg = parseHexColor(bgHex)
    val fg = parseHexColor(fgHex)

    val surface = if (isDark) {
        Color(
            red = (bg.red + SURFACE_LIGHTNESS_OFFSET).coerceAtMost(1f),
            green = (bg.green + SURFACE_LIGHTNESS_OFFSET).coerceAtMost(1f),
            blue = (bg.blue + SURFACE_LIGHTNESS_OFFSET).coerceAtMost(1f),
            alpha = 1f
        )
    } else {
        Color(
            red = (bg.red - SURFACE_LIGHTNESS_OFFSET).coerceAtLeast(0f),
            green = (bg.green - SURFACE_LIGHTNESS_OFFSET).coerceAtLeast(0f),
            blue = (bg.blue - SURFACE_LIGHTNESS_OFFSET).coerceAtLeast(0f),
            alpha = 1f
        )
    }
    val onSurface = Color(
        red = (fg.red * ON_SURFACE_FG_RATIO + bg.red * ON_SURFACE_BG_RATIO),
        green = (fg.green * ON_SURFACE_FG_RATIO + bg.green * ON_SURFACE_BG_RATIO),
        blue = (fg.blue * ON_SURFACE_FG_RATIO + bg.blue * ON_SURFACE_BG_RATIO),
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

private fun defaultBuiltInTheme(): BuiltInReaderTheme =
    BuiltInReaderThemes.firstOrNull { it.id == ReadingSettings.DEFAULT_THEME_ID } ?: BuiltInReaderThemes[1]
