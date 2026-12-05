package com.dollchestra.aperire.ui.onboarding

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.settings.AccountsUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class OnboardingScreenUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Test
    fun cloudStepMorphsIntoSingleCardAndCollapsesBackToList() {
        var state by mutableStateOf(OnboardingUiState(step = OnboardingStep.CloudSync))

        composeRule.setContent {
            AperireTheme {
                OnboardingContent(
                    uiState = state,
                    onAction = { action ->
                        state = when (action) {
                            is OnboardingAction.ExpandCloudService -> state.copy(expandedCloudService = action.service)
                            OnboardingAction.CollapseCloudService -> state.copy(expandedCloudService = null)
                            else -> state
                        }
                    },
                )
            }
        }

        val webDavTitle = context.getString(R.string.accounts_service_webdav)
        val googleTitle = context.getString(R.string.accounts_service_google_drive)
        val otherServicesLabel = context.getString(R.string.onboarding_cloud_other_services)
        val serverUrlLabel = context.getString(R.string.accounts_server_url)

        composeRule.onNodeWithText(googleTitle).assertIsDisplayed()
        composeRule.onNodeWithText(webDavTitle).assertIsDisplayed()

        composeRule.onNodeWithText(webDavTitle).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals(CloudServiceType.WebDAV, state.expandedCloudService)
        composeRule.onNodeWithText(serverUrlLabel).assertIsDisplayed()
        composeRule.onNodeWithText(otherServicesLabel).assertIsDisplayed()

        composeRule.onNodeWithText(otherServicesLabel).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertNull(state.expandedCloudService)
        composeRule.onNodeWithText(googleTitle).assertIsDisplayed()
    }

    @Test
    fun storageStepShowsCloudDirectoriesOnlyWhenCloudConfiguredAndSwitchesPrimaryAction() {
        val actions = mutableListOf<OnboardingAction>()
        var state by mutableStateOf(
            OnboardingUiState(
                step = OnboardingStep.StorageAndPermissions,
                accountsState = AccountsUiState(
                    googleProfile = GoogleAccountProfile(
                        email = "reader@example.com",
                        displayName = "Reader",
                        isConnected = true,
                    )
                ),
                bookManagementSettings = BookManagementSettings(
                    scanDirectories = listOf("content://com.android.externalstorage.documents/tree/primary%3ABooks"),
                ),
                requiresNotificationPermission = true,
                isNotificationGranted = false,
            )
        )

        composeRule.setContent {
            AperireTheme {
                OnboardingContent(
                    uiState = state,
                    onAction = { actions.add(it) },
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.cloud_import_section_cloud_dirs)).assertIsDisplayed()
        composeRule
            .onNodeWithText(context.getString(R.string.onboarding_permission_notifications_title))
            .performScrollTo()
            .assertIsDisplayed()

        val importBooksLabel = context.getString(R.string.onboarding_action_start_import)
        composeRule.onNodeWithText(importBooksLabel).assertIsDisplayed()
        composeRule.onNodeWithText(importBooksLabel).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals(listOf(OnboardingAction.Finish(openImport = true)), actions)
    }

    @Test
    fun storageStepHidesCloudDirectoriesWhenNoCloudConfigured() {
        composeRule.setContent {
            AperireTheme {
                OnboardingContent(
                    uiState = OnboardingUiState(
                        step = OnboardingStep.StorageAndPermissions,
                        requiresNotificationPermission = false,
                    ),
                    onAction = {},
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.cloud_import_section_cloud_dirs)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_action_enter_bookshelf)).assertIsDisplayed()
    }
}
