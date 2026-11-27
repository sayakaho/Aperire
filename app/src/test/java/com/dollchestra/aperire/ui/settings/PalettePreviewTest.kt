package com.dollchestra.aperire.ui.settings

import androidx.compose.ui.graphics.Color
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import com.dollchestra.aperire.ui.designsystem.theme.buildAppColorScheme
import com.dollchestra.aperire.ui.designsystem.theme.resolveDynamicScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PalettePreviewTest {

    private val seedColor = Color(0xFF00677F)
    private val standardTones = listOf(0, 10, 20, 30, 40, 50, 60, 70, 80, 90, 95, 98, 99, 100)

    @Test
    fun testTonalPalettesGeneration() {
        val scheme = resolveDynamicScheme(
            seedColor = seedColor,
            isDark = false,
            style = PaletteStylePreference.Expressive,
            specVersion = ColorSpecVersion.Spec2025,
        )

        assertNotNull(scheme.primaryPalette)
        assertNotNull(scheme.secondaryPalette)
        assertNotNull(scheme.tertiaryPalette)
        assertNotNull(scheme.neutralPalette)
        assertNotNull(scheme.neutralVariantPalette)
        assertNotNull(scheme.errorPalette)

        // Ensure every tone in standard tones produces a valid non-zero ARGB
        standardTones.forEach { tone ->
            val primaryTone = scheme.primaryPalette.tone(tone)
            val secondaryTone = scheme.secondaryPalette.tone(tone)
            val tertiaryTone = scheme.tertiaryPalette.tone(tone)
            val neutralTone = scheme.neutralPalette.tone(tone)
            val neutralVariantTone = scheme.neutralVariantPalette.tone(tone)
            val errorTone = scheme.errorPalette.tone(tone)

            // Tone 0 is black (0xFF000000), Tone 100 is white (0xFFFFFFFF)
            if (tone == 0) {
                assertEquals(0xFF000000.toInt(), primaryTone)
            } else if (tone == 100) {
                assertEquals(0xFFFFFFFF.toInt(), primaryTone)
            } else {
                assertTrue(primaryTone != 0)
            }
            assertTrue(secondaryTone != 0)
            assertTrue(tertiaryTone != 0)
            assertTrue(neutralTone != 0)
            assertTrue(neutralVariantTone != 0)
            assertTrue(errorTone != 0)
        }
    }

    @Test
    fun testNativeColorSchemeSemanticAndFixedRoles() {
        val scheme = buildAppColorScheme(
            seedColor = seedColor,
            isDark = false,
            isAmoled = false,
            style = PaletteStylePreference.TonalSpot,
            specVersion = ColorSpecVersion.Spec2025,
        )

        assertNotEquals(Color.Unspecified, scheme.primary)
        assertNotEquals(Color.Unspecified, scheme.onPrimary)
        assertNotEquals(Color.Unspecified, scheme.primaryContainer)
        assertNotEquals(Color.Unspecified, scheme.onPrimaryContainer)

        assertNotEquals(Color.Unspecified, scheme.secondary)
        assertNotEquals(Color.Unspecified, scheme.onSecondary)
        assertNotEquals(Color.Unspecified, scheme.secondaryContainer)
        assertNotEquals(Color.Unspecified, scheme.onSecondaryContainer)

        assertNotEquals(Color.Unspecified, scheme.tertiary)
        assertNotEquals(Color.Unspecified, scheme.onTertiary)
        assertNotEquals(Color.Unspecified, scheme.tertiaryContainer)
        assertNotEquals(Color.Unspecified, scheme.onTertiaryContainer)

        assertNotEquals(Color.Unspecified, scheme.primaryFixed)
        assertNotEquals(Color.Unspecified, scheme.primaryFixedDim)
        assertNotEquals(Color.Unspecified, scheme.onPrimaryFixed)
        assertNotEquals(Color.Unspecified, scheme.onPrimaryFixedVariant)

        assertNotEquals(Color.Unspecified, scheme.secondaryFixed)
        assertNotEquals(Color.Unspecified, scheme.secondaryFixedDim)
        assertNotEquals(Color.Unspecified, scheme.onSecondaryFixed)
        assertNotEquals(Color.Unspecified, scheme.onSecondaryFixedVariant)

        assertNotEquals(Color.Unspecified, scheme.tertiaryFixed)
        assertNotEquals(Color.Unspecified, scheme.tertiaryFixedDim)
        assertNotEquals(Color.Unspecified, scheme.onTertiaryFixed)
        assertNotEquals(Color.Unspecified, scheme.onTertiaryFixedVariant)

        assertNotEquals(Color.Unspecified, scheme.surfaceDim)
        assertNotEquals(Color.Unspecified, scheme.surface)
        assertNotEquals(Color.Unspecified, scheme.surfaceBright)
        assertNotEquals(Color.Unspecified, scheme.surfaceContainerLowest)
        assertNotEquals(Color.Unspecified, scheme.surfaceContainerLow)
        assertNotEquals(Color.Unspecified, scheme.surfaceContainer)
        assertNotEquals(Color.Unspecified, scheme.surfaceContainerHigh)
        assertNotEquals(Color.Unspecified, scheme.surfaceContainerHighest)

        assertNotEquals(Color.Unspecified, scheme.inverseSurface)
        assertNotEquals(Color.Unspecified, scheme.inverseOnSurface)
        assertNotEquals(Color.Unspecified, scheme.inversePrimary)
        assertNotEquals(Color.Unspecified, scheme.scrim)
    }

    @Test
    fun testColorSpecVersionDifference() {
        val spec2025Scheme = buildAppColorScheme(
            seedColor = seedColor,
            isDark = false,
            isAmoled = false,
            style = PaletteStylePreference.TonalSpot,
            specVersion = ColorSpecVersion.Spec2025,
        )
        val spec2021Scheme = buildAppColorScheme(
            seedColor = seedColor,
            isDark = false,
            isAmoled = false,
            style = PaletteStylePreference.TonalSpot,
            specVersion = ColorSpecVersion.Spec2021,
        )

        val spec2026Scheme = buildAppColorScheme(
            seedColor = seedColor,
            isDark = false,
            isAmoled = false,
            style = PaletteStylePreference.Cmf,
            specVersion = ColorSpecVersion.Spec2026,
        )

        assertNotEquals(Color.Unspecified, spec2025Scheme.primary)
        assertNotEquals(Color.Unspecified, spec2021Scheme.primary)
        assertNotEquals(Color.Unspecified, spec2026Scheme.primary)
        assertNotEquals(spec2025Scheme.surfaceContainer, spec2021Scheme.surfaceContainer)
    }
}
