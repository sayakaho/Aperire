package com.dollchestra.aperire.ui.components.readersettings

import androidx.compose.ui.graphics.Color
import com.dollchestra.aperire.ui.designsystem.theme.parseHexColor
import com.dollchestra.aperire.ui.designsystem.theme.toHex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderPageThemeSettingsTest {

    @Test
    fun themeIdChange_resetsDirtyTextInputEvenWhenHexColorIsIdentical() {
        val stateMachine = ColorSettingStateMachine(
            initialThemeId = "theme_sepia",
            initialHexColor = "#F5EEDC"
        )
        assertEquals("#F5EEDC", stateMachine.textInput)
        assertTrue(stateMachine.isHexValid)

        // 用户输入了未闭环校验的草稿
        stateMachine.onTextInput("#123")
        assertEquals("#123", stateMachine.textInput)
        assertFalse(stateMachine.isHexValid)

        // 切换到拥有完全相同色值的新主题，themeId 变更必须强制刷掉草稿脏缓存
        stateMachine.onThemeOrColorChanged(
            newThemeId = "theme_paper",
            newHexColor = "#F5EEDC"
        )
        assertEquals("theme_paper", stateMachine.themeId)
        assertEquals("#F5EEDC", stateMachine.textInput)
        assertTrue(stateMachine.isHexValid)
        assertEquals(parseHexColor("#F5EEDC"), stateMachine.color)
    }

    @Test
    fun themeIdChange_closesOpenColorPickerDialog() {
        val stateMachine = ColorSettingStateMachine(
            initialThemeId = "theme_custom_1",
            initialHexColor = "#112233"
        )
        assertFalse(stateMachine.isPickerOpen)

        stateMachine.openPicker()
        assertTrue(stateMachine.isPickerOpen)

        // 切换主题时拾色弹窗必须主动关闭，避免跨主题修改脏数据
        stateMachine.onThemeOrColorChanged(
            newThemeId = "theme_custom_2",
            newHexColor = "#112233"
        )
        assertFalse(stateMachine.isPickerOpen)
        assertEquals("theme_custom_2", stateMachine.themeId)
    }

    @Test
    fun themeIdChange_rederivesColorForNewTheme() {
        val stateMachine = ColorSettingStateMachine(
            initialThemeId = "dark_preset",
            initialHexColor = "#181512"
        )
        assertEquals(parseHexColor("#181512"), stateMachine.color)

        stateMachine.onThemeOrColorChanged(
            newThemeId = "light_preset",
            newHexColor = "#F9F9FA"
        )
        assertEquals("light_preset", stateMachine.themeId)
        assertEquals("#F9F9FA", stateMachine.hexColor)
        assertEquals("#F9F9FA", stateMachine.textInput)
        assertEquals(parseHexColor("#F9F9FA"), stateMachine.color)
    }

    @Test
    fun hexColorChangeWithinSameTheme_updatesColorAndTextInput() {
        val stateMachine = ColorSettingStateMachine(
            initialThemeId = "custom_theme",
            initialHexColor = "#000000"
        )

        stateMachine.onThemeOrColorChanged(
            newThemeId = "custom_theme",
            newHexColor = "#FFFFFF"
        )
        assertEquals("custom_theme", stateMachine.themeId)
        assertEquals("#FFFFFF", stateMachine.hexColor)
        assertEquals("#FFFFFF", stateMachine.textInput)
        assertEquals(parseHexColor("#FFFFFF"), stateMachine.color)
    }

    @Test
    fun textInput_validHexInvokesCallbackAndUpdatesColor() {
        val stateMachine = ColorSettingStateMachine(
            initialThemeId = "custom_theme",
            initialHexColor = "#FFFFFF"
        )
        var callbackHex: String? = null

        stateMachine.onTextInput("#334455") { callbackHex = it }

        assertEquals("#334455", stateMachine.textInput)
        assertTrue(stateMachine.isHexValid)
        assertEquals(parseHexColor("#334455"), stateMachine.color)
        assertEquals("#334455", callbackHex)
    }

    @Test
    fun textInput_invalidHexDoesNotInvokeCallback() {
        val stateMachine = ColorSettingStateMachine(
            initialThemeId = "custom_theme",
            initialHexColor = "#FFFFFF"
        )
        var callbackInvoked = false

        stateMachine.onTextInput("#XYZ123") { callbackInvoked = true }
        assertEquals("#XYZ123", stateMachine.textInput)
        assertFalse(stateMachine.isHexValid)
        assertFalse(callbackInvoked)
        assertEquals(parseHexColor("#FFFFFF"), stateMachine.color)

        stateMachine.onTextInput("12") { callbackInvoked = true }
        assertFalse(stateMachine.isHexValid)
        assertFalse(callbackInvoked)
    }

    @Test
    fun pickerConfirm_closesPickerAndUpdatesColor() {
        val stateMachine = ColorSettingStateMachine(
            initialThemeId = "custom_theme",
            initialHexColor = "#111111"
        )
        stateMachine.openPicker()
        assertTrue(stateMachine.isPickerOpen)

        var reportedHex: String? = null
        stateMachine.confirmPicker("#223344") { reportedHex = it }

        assertFalse(stateMachine.isPickerOpen)
        assertEquals("#223344", stateMachine.hexColor)
        assertEquals("#223344", stateMachine.textInput)
        assertEquals(parseHexColor("#223344"), stateMachine.color)
        assertEquals("#223344", reportedHex)
    }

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
}
