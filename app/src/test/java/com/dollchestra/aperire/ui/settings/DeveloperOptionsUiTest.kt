package com.dollchestra.aperire.ui.settings

import android.content.Context
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.diagnostics.DiagnosticPreviewContent
import com.dollchestra.aperire.domain.system.DeveloperSettings
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class DeveloperOptionsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun developerOptions_opensDedicatedLogsScreenAndHidesDebugToolsInRelease() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var state by mutableStateOf(
            DeveloperOptionsUiState(
                settings = DeveloperSettings(),
                isDebugBuild = false,
                logBytes = 4096L,
                crashCount = 1,
            ),
        )
        var openLogsClicks = 0
        var resetPrefsClicks = 0

        composeRule.setContent {
            AperireTheme {
                DeveloperOptionsContent(
                    uiState = state,
                    snackbarHostState = remember { SnackbarHostState() },
                    onAction = { action ->
                        when (action) {
                            is DeveloperOptionsAction.SetVerboseLogging -> {
                                state = state.copy(
                                    settings = state.settings.copy(verboseLoggingEnabled = action.enabled),
                                )
                            }

                            is DeveloperOptionsAction.SetReaderDebugHud -> {
                                state = state.copy(
                                    settings = state.settings.copy(readerDebugHudEnabled = action.enabled),
                                )
                            }

                            is DeveloperOptionsAction.SetShowBookParseDiagnostics -> {
                                state = state.copy(
                                    settings = state.settings.copy(showBookParseDiagnostics = action.enabled),
                                )
                            }

                            is DeveloperOptionsAction.SetDisableWebViewPrewarm -> {
                                state = state.copy(
                                    settings = state.settings.copy(disableWebViewPrewarm = action.disabled),
                                )
                            }

                            is DeveloperOptionsAction.SetExpandedChapterPreload -> {
                                state = state.copy(
                                    settings = state.settings.copy(expandedChapterPreload = action.enabled),
                                )
                            }

                            DeveloperOptionsAction.ResetAppPreferences -> resetPrefsClicks++
                            DeveloperOptionsAction.OpenDiagnosticLogs -> openLogsClicks++
                            else -> Unit
                        }
                    },
                )
            }
        }

        val listNode = composeRule.onNode(hasScrollToNodeAction())
        val verboseTitle = context.getString(R.string.developer_verbose_logging)
        val logsTitle = context.getString(R.string.developer_logs_title)
        val hudTitle = context.getString(R.string.developer_reader_debug_hud)
        val parseDiagTitle = context.getString(R.string.developer_book_parse_diagnostics)
        val disablePrewarmTitle = context.getString(R.string.developer_disable_webview_prewarm)
        val resetPrefsTitle = context.getString(R.string.developer_reset_preferences)
        val expandedPreloadTitle = context.getString(R.string.developer_expanded_chapter_preload)
        val testCrashTitle = context.getString(R.string.developer_test_crash)

        composeRule.onNodeWithText(verboseTitle).performClick()
        composeRule.onNodeWithText(logsTitle).performClick()
        composeRule.onNodeWithText(hudTitle).performClick()
        composeRule.onNodeWithText(parseDiagTitle).performClick()

        listNode.performScrollToNode(hasText(disablePrewarmTitle))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(disablePrewarmTitle).performClick()

        listNode.performScrollToNode(hasText(resetPrefsTitle))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(resetPrefsTitle).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.developer_action_reset)).performClick()

        listNode.performScrollToNode(hasText(expandedPreloadTitle))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(expandedPreloadTitle).performClick()
        composeRule.waitForIdle()

        assertTrue(state.settings.verboseLoggingEnabled)
        assertTrue(state.settings.readerDebugHudEnabled)
        assertTrue(state.settings.showBookParseDiagnostics)
        assertTrue(state.settings.disableWebViewPrewarm)
        assertTrue(state.settings.expandedChapterPreload)
        assertEquals(1, openLogsClicks)
        assertEquals(1, resetPrefsClicks)
        composeRule.onNodeWithText(testCrashTitle).assertDoesNotExist()
    }

    @Test
    fun diagnosticLogsScreen_dispatchesActionsAndTabSwitching() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var reportGitHubClicks = 0
        var shareClicks = 0
        var exportClicks = 0

        composeRule.setContent {
            AperireTheme {
                DiagnosticLogsContent(
                    uiState = DiagnosticLogsUiState(
                        isLoading = false,
                        logBytes = 1024L,
                        crashCount = 1,
                        content = DiagnosticPreviewContent(
                            latestCrashFileName = "crash_1.txt",
                            latestCrashText = "CrashBodyMarker",
                            runtimeLogText = "RuntimeBodyMarker",
                            exitHistoryText = "ExitBodyMarker",
                        ),
                    ),
                    snackbarHostState = remember { SnackbarHostState() },
                    onLaunchExportReport = { exportClicks++ },
                    onAction = { action ->
                        when (action) {
                            DiagnosticLogsAction.ReportOnGitHub -> reportGitHubClicks++
                            DiagnosticLogsAction.ShareReport -> shareClicks++
                            else -> Unit
                        }
                    },
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("CrashBodyMarker").assertIsDisplayed()

        composeRule.onNodeWithText(context.getString(R.string.developer_logs_action_report_github)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.developer_logs_action_share)).performClick()
        composeRule.onNodeWithContentDescription(context.getString(R.string.developer_logs_action_export)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.developer_preview_tab_runtime)).performClick()
        composeRule.waitForIdle()

        assertEquals(1, reportGitHubClicks)
        assertEquals(1, shareClicks)
        assertEquals(1, exportClicks)
        composeRule.onNodeWithText("RuntimeBodyMarker").assertIsDisplayed()
    }

    @Test
    fun aboutScreen_showsDeveloperOptionsEntry() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var developerEntryClicked = false

        composeRule.setContent {
            AperireTheme {
                AboutSettingsContent(
                    uiState = AboutUiState(),
                    fullVersionText = "1.0 (1)",
                    onAction = { action ->
                        if (action == AboutAction.OpenDeveloperOptions) {
                            developerEntryClicked = true
                        }
                    },
                )
            }
        }

        val entryTitle = context.getString(R.string.about_developer_options)
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(entryTitle))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(entryTitle).assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertTrue(developerEntryClicked)
    }
}
