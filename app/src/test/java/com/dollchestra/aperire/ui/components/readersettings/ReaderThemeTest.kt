package com.dollchestra.aperire.ui.components.readersettings

import androidx.compose.ui.text.font.FontFamily
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.ReadingThemePreset
import com.dollchestra.aperire.ui.designsystem.theme.parseHexColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderThemeTest {

    @Test
    fun testPresetLightAndDarkModes() {
        // 纸墨 (Paper): 纯正黑白印刷
        val paperLight = ReadingThemePreset.Paper.toColors(isDark = false)
        assertFalse(paperLight.isDark)
        assertEquals(parseHexColor("#F9F9FA"), paperLight.background)
        assertEquals(parseHexColor("#18191B"), paperLight.onBackground)

        val paperDark = ReadingThemePreset.Paper.toColors(isDark = true)
        assertTrue(paperDark.isDark)
        assertEquals(parseHexColor("#000000"), paperDark.background)
        assertEquals(parseHexColor("#ADADAD"), paperDark.onBackground)

        // 麦黄 (Wheat): 经典温润纸色
        val wheatLight = ReadingThemePreset.Wheat.toColors(isDark = false)
        assertFalse(wheatLight.isDark)
        assertEquals(parseHexColor("#F5EEDC"), wheatLight.background)
        assertEquals(parseHexColor("#382B1E"), wheatLight.onBackground)

        val wheatDark = ReadingThemePreset.Wheat.toColors(isDark = true)
        assertTrue(wheatDark.isDark)
        assertEquals(parseHexColor("#181512"), wheatDark.background)
        assertEquals(parseHexColor("#C8BEB0"), wheatDark.onBackground)

        // 青草 (Grass): 护眼青翠
        val grassLight = ReadingThemePreset.Grass.toColors(isDark = false)
        assertFalse(grassLight.isDark)
        assertEquals(parseHexColor("#EBF3EA"), grassLight.background)

        val grassDark = ReadingThemePreset.Grass.toColors(isDark = true)
        assertTrue(grassDark.isDark)
        assertEquals(parseHexColor("#121913"), grassDark.background)

        // 日落 (Sunset): 暮色晚霞暖阳
        val sunsetLight = ReadingThemePreset.Sunset.toColors(isDark = false)
        assertFalse(sunsetLight.isDark)
        assertEquals(parseHexColor("#FBF0E6"), sunsetLight.background)
        assertEquals(parseHexColor("#3D2618"), sunsetLight.onBackground)

        val sunsetDark = ReadingThemePreset.Sunset.toColors(isDark = true)
        assertTrue(sunsetDark.isDark)
        assertEquals(parseHexColor("#1B1410"), sunsetDark.background)
        assertEquals(parseHexColor("#D1BAA8"), sunsetDark.onBackground)
    }

    @Test
    fun testReadingSettingsResolveColors() {
        val settings = ReadingSettings(
            themeFollowSystem = false,
            themeManualDarkMode = false,
            themePreset = ReadingThemePreset.Wheat,
            selectedThemeId = "wheat"
        )
        val colors = settings.resolveColors(isSystemInDark = true)
        assertFalse(colors.isDark)
        assertEquals(parseHexColor("#F5EEDC"), colors.background)

        val darkSettings = settings.copy(themeManualDarkMode = true)
        val darkColors = darkSettings.resolveColors(isSystemInDark = false)
        assertTrue(darkColors.isDark)
        assertEquals(parseHexColor("#181512"), darkColors.background)
    }

    @Test
    fun testBuiltInReaderThemesIntegrity() {
        assertEquals(5, BuiltInReaderThemes.size)
        val ids = BuiltInReaderThemes.map { it.id }
        assertTrue(ids.contains("paper"))
        assertTrue(ids.contains("wheat"))
        assertTrue(ids.contains("grass"))
        assertTrue(ids.contains("deep_sea"))
        assertTrue(ids.contains("sunset"))
    }

    @Test
    fun testToReaderFontFamily() {
        assertEquals(FontFamily.SansSerif, "noto_sans".toReaderFontFamily())
        assertEquals(FontFamily.Serif, "noto_serif".toReaderFontFamily())
        assertEquals(FontFamily.Cursive, "kaiti".toReaderFontFamily())
        assertEquals(FontFamily.Default, "system".toReaderFontFamily())
        assertEquals(FontFamily.Default, null.toReaderFontFamily())
        assertEquals(FontFamily.Default, "unknown_custom_id".toReaderFontFamily())
    }

    @Test
    fun testDefaultReaderFontOptions() {
        assertEquals(2, DefaultReaderFontOptions.size)
        assertEquals("system", DefaultReaderFontOptions[0].id)
        assertEquals("serif", DefaultReaderFontOptions[1].id)
    }
}
