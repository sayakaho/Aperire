package com.dollchestra.aperire.domain.system

import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.settings.labelRes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AppearanceSettingsTest {

    @Test
    fun appearanceSettings_defaultValuesAreValid() {
        val settings = AppearanceSettings()
        assertEquals(DarkModePreference.System, settings.darkMode)
        assertFalse(settings.amoledDark)
        assertEquals(SYSTEM_DYNAMIC_COLOR_HEX, settings.seedColorHex)
        assertEquals(PaletteStylePreference.TonalSpot, settings.paletteStyle)
        assertEquals(ColorSpecVersion.Spec2025, settings.specVersion)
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
}
