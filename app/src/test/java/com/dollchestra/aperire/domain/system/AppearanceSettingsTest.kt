package com.dollchestra.aperire.domain.system

import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.components.labelRes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class AppearanceSettingsTest {

    @Test
    fun appearanceSettings_defaultValuesAreValid() {
        val settings = AppearanceSettings()
        assertEquals(DarkModePreference.System, settings.darkMode)
        assertFalse(settings.amoledDark)
        assertEquals(SYSTEM_DYNAMIC_COLOR_HEX, settings.seedColorHex)
        assertNull(settings.tertiarySeedColorHex)
        assertEquals(PaletteStylePreference.TonalSpot, settings.paletteStyle)
        assertEquals(ColorSpecVersion.Spec2025, settings.specVersion)
        assertEquals(ContrastLevelPreference.Default, settings.contrastLevel)
    }

    @Test
    fun contrastLevelPreference_hasCorrectLabelResources() {
        assertEquals(R.string.appearance_contrast_default, ContrastLevelPreference.Default.labelRes)
        assertEquals(R.string.appearance_contrast_medium, ContrastLevelPreference.Medium.labelRes)
        assertEquals(R.string.appearance_contrast_high, ContrastLevelPreference.High.labelRes)
    }

    @Test
    fun appLanguage_fromTagResolvesCorrectly() {
        assertEquals(AppLanguage.System, AppLanguage.fromTag(null))
        assertEquals(AppLanguage.System, AppLanguage.fromTag(""))
        assertEquals(AppLanguage.English, AppLanguage.fromTag("en"))
        assertEquals(AppLanguage.SimplifiedChinese, AppLanguage.fromTag("zh-Hans"))
        assertEquals(AppLanguage.SimplifiedChinese, AppLanguage.fromTag("zh-CN"))
        assertEquals(AppLanguage.Japanese, AppLanguage.fromTag("ja"))
    }

    @Test
    fun appLanguage_hasCorrectLabelResources() {
        assertEquals(R.string.appearance_language_system, AppLanguage.System.labelRes)
        assertEquals(R.string.appearance_language_en, AppLanguage.English.labelRes)
        assertEquals(R.string.appearance_language_zh_hans, AppLanguage.SimplifiedChinese.labelRes)
        assertEquals(R.string.appearance_language_ja, AppLanguage.Japanese.labelRes)
    }

    @Test
    fun darkModePreference_cycleOrderIsSystemLightDarkSystem() {
        assertEquals(DarkModePreference.Light, DarkModePreference.System.next())
        assertEquals(DarkModePreference.Dark, DarkModePreference.Light.next())
        assertEquals(DarkModePreference.System, DarkModePreference.Dark.next())
    }

    @Test
    fun darkModePreference_hasCorrectLabelResources() {
        assertEquals(R.string.appearance_theme_mode_system, DarkModePreference.System.labelRes)
        assertEquals(R.string.appearance_theme_mode_light, DarkModePreference.Light.labelRes)
        assertEquals(R.string.appearance_theme_mode_dark, DarkModePreference.Dark.labelRes)
    }

    @Test
    fun colorSpecVersion_supportedPaletteStylesPartitionCmfFromLegacySpecs() {
        val styles2021 = ColorSpecVersion.Spec2021.supportedPaletteStyles()
        val styles2025 = ColorSpecVersion.Spec2025.supportedPaletteStyles()
        val styles2026 = ColorSpecVersion.Spec2026.supportedPaletteStyles()

        assertFalse(PaletteStylePreference.Cmf in styles2021)
        assertFalse(PaletteStylePreference.Cmf in styles2025)
        assertEquals(styles2021, styles2025)
        assertEquals(9, styles2025.size)
        assertEquals(listOf(PaletteStylePreference.Cmf), styles2026)

        assertEquals(PaletteStylePreference.Expressive, ColorSpecVersion.Spec2021.resolvePaletteStyle(PaletteStylePreference.Expressive))
        assertEquals(PaletteStylePreference.TonalSpot, ColorSpecVersion.Spec2025.resolvePaletteStyle(PaletteStylePreference.Cmf))
        assertEquals(PaletteStylePreference.Cmf, ColorSpecVersion.Spec2026.resolvePaletteStyle(PaletteStylePreference.Expressive))
    }

    @Test
    fun appearanceSettings_normalizedPairsSpecAndPaletteStyle() {
        val cmfWithOldSpec = AppearanceSettings(
            specVersion = ColorSpecVersion.Spec2025,
            paletteStyle = PaletteStylePreference.Cmf,
        ).normalized()
        assertEquals(ColorSpecVersion.Spec2026, cmfWithOldSpec.specVersion)
        assertEquals(PaletteStylePreference.Cmf, cmfWithOldSpec.paletteStyle)

        val nonCmfWith2026 = AppearanceSettings(
            specVersion = ColorSpecVersion.Spec2026,
            paletteStyle = PaletteStylePreference.Vibrant,
        ).normalized()
        assertEquals(ColorSpecVersion.Spec2025, nonCmfWith2026.specVersion)
        assertEquals(PaletteStylePreference.Vibrant, nonCmfWith2026.paletteStyle)

        val blankSeeds = AppearanceSettings(
            seedColorHex = "   ",
            tertiarySeedColorHex = "  ",
        ).normalized()
        assertEquals(SYSTEM_DYNAMIC_COLOR_HEX, blankSeeds.seedColorHex)
        assertNull(blankSeeds.tertiarySeedColorHex)
    }

    @Test
    fun appearanceSettings_hasSurfaceDifferenceTracksEffectiveBrightnessAndPureDark() {
        val light = AppearanceSettings(darkMode = DarkModePreference.Light, amoledDark = false)
        val system = AppearanceSettings(darkMode = DarkModePreference.System, amoledDark = false)
        val dark = AppearanceSettings(darkMode = DarkModePreference.Dark, amoledDark = false)
        val pureDark = AppearanceSettings(darkMode = DarkModePreference.Dark, amoledDark = true)

        assertFalse(light.hasSurfaceDifference(system, systemDark = false))
        assertEquals(true, light.hasSurfaceDifference(system, systemDark = true))
        assertFalse(light.hasSurfaceDifference(light.copy(amoledDark = true), systemDark = false))
        assertEquals(true, dark.hasSurfaceDifference(pureDark, systemDark = false))
        assertFalse(dark.hasSurfaceDifference(dark.copy(seedColorHex = "#6750A4"), systemDark = true))
    }
}
