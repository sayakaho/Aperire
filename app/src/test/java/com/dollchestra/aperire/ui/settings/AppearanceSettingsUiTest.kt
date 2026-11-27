package com.dollchestra.aperire.ui.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class AppearanceSettingsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun appearanceSettings_eachSpecShowsDedicatedPaletteMenuWithoutDisablingSpec() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var settings by mutableStateOf(AppearanceSettings())

        composeRule.setContent {
            AperireTheme {
                AppearanceSettingsContent(
                    settings = settings,
                    onAction = { action ->
                        settings = when (action) {
                            is AppearanceAction.SelectSpecVersion -> settings.copy(
                                specVersion = action.spec,
                                paletteStyle = action.spec.resolvePaletteStyle(settings.paletteStyle),
                            )
                            is AppearanceAction.SelectPaletteStyle -> settings.copy(
                                paletteStyle = action.style,
                            ).normalized()
                            else -> settings
                        }
                    },
                )
            }
        }

        val specTitle = context.getString(R.string.appearance_color_spec)
        val paletteTitle = context.getString(R.string.appearance_palette_style)
        val spec2025Label = context.getString(R.string.palette_preview_spec_2025)
        val spec2026Label = context.getString(R.string.palette_preview_spec_2026)
        val cmfLabel = context.getString(R.string.appearance_palette_cmf)
        val tonalSpotLabel = context.getString(R.string.appearance_palette_tonal_spot)
        val tertiarySeedTitle = context.getString(R.string.appearance_cmf_tertiary_seed)

        val listNode = composeRule.onNode(hasScrollToNodeAction())

        // Under Spec 2025, Palette style menu excludes CMF
        listNode.performScrollToNode(hasText(paletteTitle))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(paletteTitle).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(cmfLabel).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.appearance_palette_expressive)).performClick()
        composeRule.waitForIdle()
        assertEquals(PaletteStylePreference.Expressive, settings.paletteStyle)

        // Switching Color specification to Spec 2026 keeps selector enabled and activates CMF
        listNode.performScrollToNode(hasText(specTitle))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(specTitle).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(spec2026Label).performClick()
        composeRule.waitForIdle()

        assertEquals(ColorSpecVersion.Spec2026, settings.specVersion)
        assertEquals(PaletteStylePreference.Cmf, settings.paletteStyle)
        composeRule.onNodeWithText(specTitle).assertIsEnabled()
        listNode.performScrollToNode(hasText(tertiarySeedTitle))
        composeRule.onNodeWithText(cmfLabel).assertExists()
        composeRule.onNodeWithText(tertiarySeedTitle).assertExists()

        // Under Spec 2026, Palette style menu only lists CMF
        listNode.performScrollToNode(hasText(paletteTitle))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(paletteTitle).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(tonalSpotLabel).assertDoesNotExist()
        composeRule.onAllNodesWithText(cmfLabel).onLast().performClick()
        composeRule.waitForIdle()

        // Switching back to Spec 2025 remains enabled and restores a non-CMF palette menu
        listNode.performScrollToNode(hasText(specTitle))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(specTitle).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(spec2025Label).performClick()
        composeRule.waitForIdle()
        assertEquals(ColorSpecVersion.Spec2025, settings.specVersion)
        assertEquals(PaletteStylePreference.TonalSpot, settings.paletteStyle)
    }

    @Test
    fun palettePreview_specButtonsRemainEnabledAndFilterCmfPerSpec() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        composeRule.setContent {
            AperireTheme {
                PalettePreviewScreen(
                    settings = AppearanceSettings(),
                    onBack = {},
                )
            }
        }

        val spec2021Label = context.getString(R.string.palette_preview_spec_2021)
        val spec2025Label = context.getString(R.string.palette_preview_spec_2025)
        val spec2026Label = context.getString(R.string.palette_preview_spec_2026)
        val cmfLabel = context.getString(R.string.appearance_palette_cmf)
        val tonalSpotLabel = context.getString(R.string.appearance_palette_tonal_spot)

        composeRule.onNodeWithText(spec2021Label).assertIsEnabled()
        composeRule.onNodeWithText(spec2025Label).assertIsEnabled()
        composeRule.onNodeWithText(spec2026Label).assertIsEnabled()
        composeRule.onNodeWithText(cmfLabel).assertDoesNotExist()

        composeRule.onNodeWithText(spec2026Label).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(spec2021Label).assertIsEnabled()
        composeRule.onNodeWithText(spec2025Label).assertIsEnabled()
        composeRule.onNodeWithText(cmfLabel).assertExists()
        composeRule.onNodeWithText(tonalSpotLabel).assertDoesNotExist()

        composeRule.onNodeWithText(spec2021Label).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(cmfLabel).assertDoesNotExist()
        composeRule.onNodeWithText(tonalSpotLabel).assertExists()
    }
}
