package com.dollchestra.aperire.ui.reader.settings

import com.dollchestra.aperire.ui.reader.computeReadingColors
import com.materialkolor.ktx.ContrastThreshold
import com.materialkolor.ktx.hasEnoughContrast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderPageThemeSettingsTest {

    @Test
    fun isValidHexColor_boundaryCases() {
        assertTrue(isValidHexColor("#FFFFFF"))
        assertTrue(isValidHexColor("FFFFFF"))
        assertTrue(isValidHexColor("#123456"))
        assertTrue(isValidHexColor("#abcdef"))
        assertTrue(isValidHexColor("#ABCDEF"))

        assertFalse(isValidHexColor(""))
        assertFalse(isValidHexColor("#"))
        assertFalse(isValidHexColor("#12345"))
        assertFalse(isValidHexColor("#1234567"))
        assertFalse(isValidHexColor("#GGGGGG"))
        assertFalse(isValidHexColor("invalid_hex"))
    }

    @Test
    fun computeReadingColors_calculatesExpectedLightingAndContrast() {
        val lightColors = computeReadingColors(
            bgHex = "#FFFFFF",
            fgHex = "#000000",
            isDark = false
        )
        assertFalse(lightColors.isDark)
        assertEquals(1f, lightColors.background.red, 0.01f)
        assertEquals(0f, lightColors.onBackground.red, 0.01f)

        val darkColors = computeReadingColors(
            bgHex = "#101010",
            fgHex = "#E0E0E0",
            isDark = true
        )
        assertTrue(darkColors.isDark)
        assertTrue(lightColors.onBackground.hasEnoughContrast(lightColors.background, ContrastThreshold.WcagAaNormalText))
        assertTrue(darkColors.onBackground.hasEnoughContrast(darkColors.background, ContrastThreshold.WcagAaNormalText))

        val pureBlackDark = computeReadingColors(
            bgHex = "#000000",
            fgHex = "#ADADAD",
            isDark = true
        )
        assertNotEquals(pureBlackDark.background, pureBlackDark.surface)
    }
}
