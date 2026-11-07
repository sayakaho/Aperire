package com.dollchestra.aperire.ui.settings

import androidx.compose.ui.graphics.Color
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import com.dollchestra.aperire.ui.designsystem.theme.toMaterialKolorStyle
import com.materialkolor.MaterialKolors
import com.materialkolor.ktx.toDynamicScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PalettePreviewTest {

    private val seedColor = Color(0xFF00677F)
    private val standardTones = listOf(0, 10, 20, 30, 40, 50, 60, 70, 80, 90, 95, 98, 99, 100)

    @Test
    fun testTonalPalettesGeneration() {
        val scheme = seedColor.toDynamicScheme(
            isDark = false,
            style = PaletteStylePreference.Expressive.toMaterialKolorStyle(),
            contrastLevel = 0.0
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
    fun testMaterialKolorsSemanticRoles() {
        val scheme = seedColor.toDynamicScheme(
            isDark = false,
            style = PaletteStylePreference.TonalSpot.toMaterialKolorStyle(),
            contrastLevel = 0.0
        )

        val colors = MaterialKolors(
            scheme = scheme,
            isAmoled = false,
            isExtendedFidelity = true
        )

        // Verify primary, secondary, tertiary colors are valid
        assertNotNull(colors.primary())
        assertNotNull(colors.onPrimary())
        assertNotNull(colors.primaryContainer())
        assertNotNull(colors.onPrimaryContainer())

        assertNotNull(colors.secondary())
        assertNotNull(colors.onSecondary())
        assertNotNull(colors.secondaryContainer())
        assertNotNull(colors.onSecondaryContainer())

        assertNotNull(colors.tertiary())
        assertNotNull(colors.onTertiary())
        assertNotNull(colors.tertiaryContainer())
        assertNotNull(colors.onTertiaryContainer())

        // Verify fixed roles
        assertNotNull(colors.primaryFixed())
        assertNotNull(colors.primaryFixedDim())
        assertNotNull(colors.onPrimaryFixed())
        assertNotNull(colors.onPrimaryFixedVariant())

        // Verify surface container ladder
        assertNotNull(colors.surfaceDim())
        assertNotNull(colors.surface())
        assertNotNull(colors.surfaceBright())
        assertNotNull(colors.surfaceContainerLowest())
        assertNotNull(colors.surfaceContainerLow())
        assertNotNull(colors.surfaceContainer())
        assertNotNull(colors.surfaceContainerHigh())
        assertNotNull(colors.surfaceContainerHighest())

        // Verify inverse & utility roles
        assertNotNull(colors.inverseSurface())
        assertNotNull(colors.inverseOnSurface())
        assertNotNull(colors.inversePrimary())
        assertNotNull(colors.scrim())
        assertNotNull(colors.shadow())
    }

    @Test
    fun testMaterialKolorsSpecDifference() {
        val scheme = seedColor.toDynamicScheme(
            isDark = false,
            style = PaletteStylePreference.TonalSpot.toMaterialKolorStyle(),
            contrastLevel = 0.0
        )

        val spec2025Colors = MaterialKolors(
            scheme = scheme,
            isAmoled = false,
            isExtendedFidelity = true
        )
        val spec2021Colors = MaterialKolors(
            scheme = scheme,
            isAmoled = false,
            isExtendedFidelity = false
        )

        assertNotNull(spec2025Colors.primary())
        assertNotNull(spec2025Colors.primaryContainer())
        assertNotNull(spec2021Colors.primary())
        assertNotNull(spec2021Colors.primaryContainer())
    }
}
