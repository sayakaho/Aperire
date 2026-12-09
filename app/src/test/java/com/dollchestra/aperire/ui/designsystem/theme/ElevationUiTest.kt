package com.dollchestra.aperire.ui.designsystem.theme

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.DockSearchInputState
import com.dollchestra.aperire.ui.MainNavTab
import com.dollchestra.aperire.ui.MainScreenContent
import com.dollchestra.aperire.ui.designsystem.kit.AperireChipSurfaceStyle
import com.dollchestra.aperire.ui.designsystem.kit.AperireFilterChip
import com.dollchestra.aperire.ui.designsystem.kit.AperireInputChip
import com.dollchestra.aperire.ui.designsystem.kit.AperireSuggestionChip
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class ElevationUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun shadowBleedGraphicsLayer_preservesNetLayoutSizeAndSiblingPlacement() {
        var firstWidthPx = 0f
        var firstHeightPx = 0f
        var firstRightPx = 0f
        var secondLeftPx = 0f
        var expectedWidthPx = 0f
        var expectedHeightPx = 0f

        composeRule.setContent {
            val density = LocalDensity.current
            expectedWidthPx = with(density) { 120.dp.toPx() }
            expectedHeightPx = with(density) { 58.dp.toPx() }

            Row {
                Box(
                    modifier = Modifier
                        .aperireShadowBleedGraphicsLayer(level = AperireShadowLevel.Floating) {
                            alpha = 0.5f
                        }
                        .size(width = 120.dp, height = 58.dp)
                        .onGloballyPositioned { coords ->
                            val bounds = coords.boundsInRoot()
                            firstWidthPx = bounds.width
                            firstHeightPx = bounds.height
                            firstRightPx = bounds.right
                        },
                )
                Box(
                    modifier = Modifier
                        .size(width = 58.dp, height = 58.dp)
                        .onGloballyPositioned { coords ->
                            secondLeftPx = coords.boundsInRoot().left
                        },
                )
            }
        }

        composeRule.waitForIdle()
        assertEquals(expectedWidthPx, firstWidthPx, 1f)
        assertEquals(expectedHeightPx, firstHeightPx, 1f)
        assertEquals(firstRightPx, secondLeftPx, 1f)
    }

    @Test
    fun mainDockSearch_expandAndCollapseTransitionsTabsSearchAndFloatingChips() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var isSearchActive by mutableStateOf(false)
        var query by mutableStateOf("")

        composeRule.setContent {
            AperireTheme {
                MainScreenContent(
                    selectedTab = MainNavTab.Bookshelf,
                    isSearchActive = isSearchActive,
                    autoFocusSearchOnOpen = false,
                    searchState = DockSearchInputState(
                        query = query,
                        placeholder = "Search",
                        onOpen = { isSearchActive = true },
                        onClose = { isSearchActive = false },
                        onQueryChange = { query = it },
                    ),
                    searchAccessoryContent = {
                        AperireFilterChip(
                            label = "Status",
                            selected = false,
                            surfaceStyle = AperireChipSurfaceStyle.Floating,
                            onClick = {},
                        )
                        AperireInputChip(
                            label = "History",
                            surfaceStyle = AperireChipSurfaceStyle.Floating,
                            onClick = {},
                        )
                        AperireSuggestionChip(
                            label = "Author",
                            surfaceStyle = AperireChipSurfaceStyle.Floating,
                            onClick = {},
                        )
                    },
                    onTabSelected = {},
                ) {}
            }
        }

        val bookshelfTabLabel = context.getString(R.string.nav_bookshelf)
        val searchLabel = context.getString(R.string.nav_search)
        val closeLabel = context.getString(R.string.search_close)

        composeRule.onNodeWithText(bookshelfTabLabel).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(searchLabel).assertIsDisplayed()

        composeRule.onNodeWithContentDescription(searchLabel).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(closeLabel).assertIsDisplayed()
        composeRule.onNodeWithText("Status").assertIsDisplayed()
        composeRule.onNodeWithText("History").assertIsDisplayed()
        composeRule.onNodeWithText("Author").assertIsDisplayed()

        composeRule.onNodeWithContentDescription(closeLabel).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithText(bookshelfTabLabel).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(searchLabel).assertIsDisplayed()
    }
}
