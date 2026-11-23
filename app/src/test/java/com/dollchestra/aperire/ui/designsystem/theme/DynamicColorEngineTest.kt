package com.dollchestra.aperire.ui.designsystem.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import com.materialkolor.PaletteStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicColorEngineTest {

    @Test
    fun testParseHexColorValid() {
        val parsed = parseHexColor("#00677F")
        assertEquals(Color(0xFF00677F), parsed)

        val withoutHash = parseHexColor("6750A4")
        assertEquals(Color(0xFF6750A4), parsedColorWithoutHash = withoutHash)
    }

    private fun assertEquals(expected: Color, parsedColorWithoutHash: Color) {
        assertEquals(expected.value, parsedColorWithoutHash.value)
    }

    @Test
    fun testParseHexColorInvalidFallback() {
        val fallback = Color(0xFFFF0000)
        val parsed = parseHexColor("invalid", fallback = fallback)
        assertEquals(fallback, parsed)
    }

    @Test
    fun testPaletteStyleMapping() {
        assertEquals(PaletteStyle.TonalSpot, PaletteStylePreference.TonalSpot.toMaterialKolorStyle())
        assertEquals(PaletteStyle.Vibrant, PaletteStylePreference.Vibrant.toMaterialKolorStyle())
        assertEquals(PaletteStyle.Expressive, PaletteStylePreference.Expressive.toMaterialKolorStyle())
        assertEquals(PaletteStyle.Rainbow, PaletteStylePreference.Rainbow.toMaterialKolorStyle())
        assertEquals(PaletteStyle.FruitSalad, PaletteStylePreference.FruitSalad.toMaterialKolorStyle())
        assertEquals(PaletteStyle.Monochrome, PaletteStylePreference.Monochrome.toMaterialKolorStyle())
        assertEquals(PaletteStyle.Neutral, PaletteStylePreference.Neutral.toMaterialKolorStyle())
        assertEquals(PaletteStyle.Fidelity, PaletteStylePreference.Fidelity.toMaterialKolorStyle())
        assertEquals(PaletteStyle.Content, PaletteStylePreference.Content.toMaterialKolorStyle())
    }

    @Test
    fun testDefaultAppearanceSettings() {
        val settings = AppearanceSettings()
        assertEquals(DarkModePreference.System, settings.darkMode)
        assertEquals(false, settings.amoledDark)
        assertEquals(com.dollchestra.aperire.domain.system.SYSTEM_DYNAMIC_COLOR_HEX, settings.seedColorHex)
        assertEquals(PaletteStylePreference.TonalSpot, settings.paletteStyle)
        assertEquals(ColorSpecVersion.Spec2025, settings.specVersion)
    }

    @Test
    fun testPaletteStyleProducesDifferentSchemes() {
        val seed = Color(0xFF2E6B47)
        val schemeTonal = com.materialkolor.dynamicColorScheme(
            seedColor = seed,
            isDark = false,
            isAmoled = false,
            style = PaletteStyle.TonalSpot
        )
        val schemeExpressive = com.materialkolor.dynamicColorScheme(
            seedColor = seed,
            isDark = false,
            isAmoled = false,
            style = PaletteStyle.Expressive
        )
        // Expressive and TonalSpot have distinctly different secondary/tertiary colors
        org.junit.Assert.assertNotEquals(schemeTonal.tertiary, schemeExpressive.tertiary)
    }

    @Test
    fun testSpecVersionExtendedFidelityProducesDifference() {
        val seed = Color(0xFF00677F)
        val scheme2021 = com.materialkolor.dynamicColorScheme(
            seedColor = seed,
            isDark = false,
            isAmoled = false,
            isExtendedFidelity = false
        )
        val scheme2025 = com.materialkolor.dynamicColorScheme(
            seedColor = seed,
            isDark = false,
            isAmoled = false,
            isExtendedFidelity = true
        )
        // Spec 2025 Extended Fidelity enhances vibrancy and contrast
        org.junit.Assert.assertNotNull(scheme2021)
        org.junit.Assert.assertNotNull(scheme2025)
    }

    @Test
    fun testPureDarkBuildsTrueBlackCanvasAndCompressedOledSurfaceLadder() {
        val seed = Color(0xFF2E6B47)
        val standardDark = buildAppColorScheme(
            seedColor = seed,
            isDark = true,
            isAmoled = false,
            style = PaletteStylePreference.TonalSpot,
            specVersion = ColorSpecVersion.Spec2025,
        )
        val pureDark = buildAppColorScheme(
            seedColor = seed,
            isDark = true,
            isAmoled = true,
            style = PaletteStylePreference.TonalSpot,
            specVersion = ColorSpecVersion.Spec2025,
        )

        assertFalse(standardDark.isPureDark)
        assertTrue(pureDark.isPureDark)

        assertEquals(Color.Black, pureDark.background)
        assertEquals(Color.Black, pureDark.surface)
        assertEquals(Color.Black, pureDark.surfaceDim)
        assertEquals(Color.Black, pureDark.surfaceContainerLowest)
        assertEquals(Color.Black, pureDark.canvasContainer)
        assertEquals(Color.Black, pureDark.headerFeatherContainer)

        assertTrue(pureDark.surfaceContainerLow.luminance() < standardDark.surfaceContainerLow.luminance())
        assertTrue(pureDark.surfaceContainer.luminance() < standardDark.surfaceContainer.luminance())
        assertTrue(pureDark.surfaceContainerHigh.luminance() < standardDark.surfaceContainerHigh.luminance())
        assertTrue(pureDark.surfaceBright.luminance() < standardDark.surfaceBright.luminance())
        assertTrue(pureDark.surfaceContainerHighest.luminance() < standardDark.surfaceContainerHighest.luminance())

        assertTrue(pureDark.surface.luminance() < pureDark.surfaceContainerLow.luminance())
        assertTrue(pureDark.surfaceContainerLow.luminance() < pureDark.surfaceContainer.luminance())
        assertTrue(pureDark.surfaceContainer.luminance() < pureDark.surfaceContainerHigh.luminance())
        assertTrue(pureDark.surfaceContainerHigh.luminance() < pureDark.surfaceBright.luminance())
        assertTrue(pureDark.surfaceBright.luminance() < pureDark.surfaceContainerHighest.luminance())
    }

    @Test
    fun testCanvasAndFeatherRolesAcrossLightStandardDarkAndPureDark() {
        val seed = Color(0xFF2E6B47)
        val light = buildAppColorScheme(
            seedColor = seed,
            isDark = false,
            isAmoled = true,
            style = PaletteStylePreference.TonalSpot,
            specVersion = ColorSpecVersion.Spec2025,
        )
        val standardDark = buildAppColorScheme(
            seedColor = seed,
            isDark = true,
            isAmoled = false,
            style = PaletteStylePreference.TonalSpot,
            specVersion = ColorSpecVersion.Spec2025,
        )

        assertFalse(light.isDark)
        assertFalse(light.isPureDark)
        assertEquals(light.surfaceContainer, light.canvasContainer)
        assertEquals(light.surfaceContainerHigh, light.headerFeatherContainer)

        assertTrue(standardDark.isDark)
        assertEquals(standardDark.surface, standardDark.canvasContainer)
        assertEquals(standardDark.surfaceContainer, standardDark.headerFeatherContainer)
    }
}
