package com.dollchestra.aperire.ui.reader.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.ChapterTurnMode
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.reader.PageTurnAnimation
import com.dollchestra.aperire.domain.reader.PagedColumnMode
import com.dollchestra.aperire.domain.reader.PagedColumnTurnStep
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class ReaderControlsSettingsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun pagedMode_animationGallerySelectsCurlCoverFadeAndNone() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var settings by mutableStateOf(
            ReadingSettings(
                pageMode = PageMode.Paged,
                pageTurnAnimation = PageTurnAnimation.Slide,
            )
        )
        val dispatched = mutableListOf<PageTurnAnimation>()

        composeRule.setContent {
            AperireTheme {
                ControlsSettingsContent(
                    settingsProvider = { settings },
                    onAction = { action ->
                        if (action is ControlsAction.SelectPageTurnAnimation) {
                            dispatched.add(action.animation)
                            settings = settings.copy(pageTurnAnimation = action.animation)
                        }
                    },
                )
            }
        }

        val curlLabel = context.getString(R.string.reader_settings_anim_curl)
        val coverLabel = context.getString(R.string.reader_settings_anim_cover)
        val fadeLabel = context.getString(R.string.reader_settings_anim_fade)
        val noneLabel = context.getString(R.string.reader_settings_anim_none)

        val curlNode = composeRule.onNode(hasText(curlLabel) and isSelectable())
        val coverNode = composeRule.onNode(hasText(coverLabel) and isSelectable())
        val fadeNode = composeRule.onNode(hasText(fadeLabel) and isSelectable())
        val noneNode = composeRule.onNode(hasText(noneLabel) and isSelectable())

        curlNode.performSemanticsAction(SemanticsActions.OnClick)
        curlNode.assertIsSelected()

        coverNode.performSemanticsAction(SemanticsActions.OnClick)
        coverNode.assertIsSelected()

        fadeNode.performSemanticsAction(SemanticsActions.OnClick)
        fadeNode.assertIsSelected()

        noneNode.performSemanticsAction(SemanticsActions.OnClick)
        noneNode.assertIsSelected()

        assertEquals(
            listOf(
                PageTurnAnimation.Curl,
                PageTurnAnimation.Cover,
                PageTurnAnimation.Fade,
                PageTurnAnimation.None,
            ),
            dispatched,
        )
    }

    @Test
    fun pagedMode_showsInstantTurnChapterModeAndColumnStepWithExpectedEnabledStates() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var settings by mutableStateOf(
            ReadingSettings(
                pageMode = PageMode.Paged,
                pageTurnAnimation = PageTurnAnimation.Slide,
                tapSidesToTurn = true,
                tapInstantTurn = false,
                chapterTurnMode = ChapterTurnMode.DampedPull,
                pagedColumnMode = PagedColumnMode.Double,
                pagedColumnTurnStep = PagedColumnTurnStep.Spread,
            )
        )
        val actions = mutableListOf<ControlsAction>()

        composeRule.setContent {
            AperireTheme {
                ControlsSettingsContent(
                    settingsProvider = { settings },
                    onAction = { action ->
                        actions.add(action)
                        when (action) {
                            is ControlsAction.ToggleTapInstantTurn ->
                                settings = settings.copy(tapInstantTurn = action.enabled)
                            is ControlsAction.SelectChapterTurnMode ->
                                settings = settings.copy(chapterTurnMode = action.mode)
                            is ControlsAction.SelectPagedColumnTurnStep ->
                                settings = settings.copy(pagedColumnTurnStep = action.step)
                            else -> Unit
                        }
                    },
                )
            }
        }

        val instantTurnTitle = context.getString(R.string.reader_settings_tap_instant_turn)
        val chapterTurnTitle = context.getString(R.string.reader_settings_chapter_turn_mode)
        val columnStepTitle = context.getString(R.string.reader_settings_column_turn_step)

        composeRule.onNodeWithText(instantTurnTitle).assertIsDisplayed().assertIsEnabled()
        composeRule.onNodeWithText(chapterTurnTitle).assertIsDisplayed().assertIsEnabled()
        composeRule.onNodeWithText(columnStepTitle).assertIsDisplayed().assertIsEnabled()

        composeRule.onNodeWithText(instantTurnTitle).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(true, settings.tapInstantTurn)

        // Switching to single-column layout disables two-page turn step
        composeRule.runOnIdle {
            settings = settings.copy(pagedColumnMode = PagedColumnMode.Single)
        }
        composeRule.onNodeWithText(columnStepTitle).assertIsNotEnabled()
    }
}
