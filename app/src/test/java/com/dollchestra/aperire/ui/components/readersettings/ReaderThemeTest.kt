package com.dollchestra.aperire.ui.components.readersettings

import androidx.compose.ui.text.font.FontFamily
import com.dollchestra.aperire.domain.reader.ReaderThemeItem
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.theme.parseHexColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderThemeTest {

    @Test
    fun testPresetLightAndDarkModes() {
        val byId = BuiltInReaderThemes.associateBy { it.id }

        // 纸墨 (Paper): 纯正黑白印刷
        val paperLight = byId.getValue("paper").toReadingColors(isDark = false)
        assertFalse(paperLight.isDark)
        assertEquals(parseHexColor("#F9F9FA"), paperLight.background)
        assertEquals(parseHexColor("#18191B"), paperLight.onBackground)

        val paperDark = byId.getValue("paper").toReadingColors(isDark = true)
        assertTrue(paperDark.isDark)
        assertEquals(parseHexColor("#000000"), paperDark.background)
        assertEquals(parseHexColor("#ADADAD"), paperDark.onBackground)

        // 麦黄 (Wheat): 经典温润纸色
        val wheatLight = byId.getValue(ReadingSettings.DEFAULT_THEME_ID).toReadingColors(isDark = false)
        assertFalse(wheatLight.isDark)
        assertEquals(parseHexColor("#F5EEDC"), wheatLight.background)
        assertEquals(parseHexColor("#382B1E"), wheatLight.onBackground)

        val wheatDark = byId.getValue(ReadingSettings.DEFAULT_THEME_ID).toReadingColors(isDark = true)
        assertTrue(wheatDark.isDark)
        assertEquals(parseHexColor("#181512"), wheatDark.background)
        assertEquals(parseHexColor("#C8BEB0"), wheatDark.onBackground)

        // 青草 (Grass): 护眼青翠
        val grassLight = byId.getValue("grass").toReadingColors(isDark = false)
        assertFalse(grassLight.isDark)
        assertEquals(parseHexColor("#EBF3EA"), grassLight.background)

        val grassDark = byId.getValue("grass").toReadingColors(isDark = true)
        assertTrue(grassDark.isDark)
        assertEquals(parseHexColor("#121913"), grassDark.background)

        // 深海 (Deep Sea): 深邃蓝调
        val deepSeaLight = byId.getValue("deep_sea").toReadingColors(isDark = false)
        assertFalse(deepSeaLight.isDark)
        assertEquals(parseHexColor("#EEF3F8"), deepSeaLight.background)

        val deepSeaDark = byId.getValue("deep_sea").toReadingColors(isDark = true)
        assertTrue(deepSeaDark.isDark)
        assertEquals(parseHexColor("#0E1724"), deepSeaDark.background)

        // 日落 (Sunset): 暮色晚霞暖阳
        val sunsetLight = byId.getValue("sunset").toReadingColors(isDark = false)
        assertFalse(sunsetLight.isDark)
        assertEquals(parseHexColor("#FBF0E6"), sunsetLight.background)
        assertEquals(parseHexColor("#3D2618"), sunsetLight.onBackground)

        val sunsetDark = byId.getValue("sunset").toReadingColors(isDark = true)
        assertTrue(sunsetDark.isDark)
        assertEquals(parseHexColor("#1B1410"), sunsetDark.background)
        assertEquals(parseHexColor("#D1BAA8"), sunsetDark.onBackground)
    }

    @Test
    fun testReadingSettingsResolveColors() {
        val settings = ReadingSettings(
            themeMode = DarkModePreference.Light,
            selectedThemeId = "wheat"
        )
        val colors = settings.resolveColors(isSystemInDark = true)
        assertFalse(colors.isDark)
        assertEquals(parseHexColor("#F5EEDC"), colors.background)

        val darkSettings = settings.copy(themeMode = DarkModePreference.Dark)
        val darkColors = darkSettings.resolveColors(isSystemInDark = false)
        assertTrue(darkColors.isDark)
        assertEquals(parseHexColor("#181512"), darkColors.background)

        val systemSettings = settings.copy(themeMode = DarkModePreference.System)
        assertTrue(systemSettings.resolveColors(isSystemInDark = true).isDark)
        assertFalse(systemSettings.resolveColors(isSystemInDark = false).isDark)

        val unknownFallback = settings.copy(selectedThemeId = "non_existent_theme")
        assertEquals(parseHexColor("#F5EEDC"), unknownFallback.resolveColors(isSystemInDark = false).background)

        val customTheme = ReaderThemeItem(
            id = "custom_sepia",
            name = "Custom",
            isBuiltIn = false,
            lightBgHex = "#112233",
            lightTextHex = "#445566",
            darkBgHex = "#010203",
            darkTextHex = "#AABBCC"
        )
        val customSettings = settings.copy(
            selectedThemeId = "CUSTOM_SEPIA",
            customThemes = listOf(customTheme)
        )
        assertEquals(parseHexColor("#112233"), customSettings.resolveColors(isSystemInDark = false).background)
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
