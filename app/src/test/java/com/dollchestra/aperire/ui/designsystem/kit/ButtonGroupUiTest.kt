package com.dollchestra.aperire.ui.designsystem.kit

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.settings.AccountsAction
import com.dollchestra.aperire.ui.settings.AccountsSettingsContent
import com.dollchestra.aperire.ui.settings.AccountsUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class ButtonGroupUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun standardVariant_overflowingTightWidthDoesNotCrash() {
        composeRule.setContent {
            AperireTheme {
                Box(modifier = Modifier.width(240.dp)) {
                    ButtonGroup(
                        items = listOf("WebDAV", "Google Drive", "OneDrive"),
                        selectedItem = "WebDAV",
                        onItemSelected = {},
                        variant = ButtonGroupVariant.Standard,
                        itemIcon = { Icons.Rounded.Cloud },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("WebDAV").assertIsDisplayed()
    }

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
