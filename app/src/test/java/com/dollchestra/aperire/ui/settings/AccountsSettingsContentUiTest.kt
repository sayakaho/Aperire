package com.dollchestra.aperire.ui.settings

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class AccountsSettingsContentUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun accountsSettingsContent_rendersAllServicesAndSelectsOneDrive() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dispatched = mutableListOf<AccountsAction>()

        composeRule.setContent {
            AperireTheme {
                AccountsSettingsContent(
                    uiState = AccountsUiState(),
                    onAction = { dispatched += it },
                )
            }
        }

        composeRule.waitForIdle()
        val oneDriveLabel = context.getString(R.string.accounts_service_onedrive)
        composeRule.onNodeWithText(oneDriveLabel)
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals(
            listOf(AccountsAction.SelectCloudService(CloudServiceType.OneDrive)),
            dispatched,
        )
    }
}
