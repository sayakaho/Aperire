package com.dollchestra.aperire.ui.library

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.DockSearchActions
import com.dollchestra.aperire.ui.MainNavTab
import com.dollchestra.aperire.ui.MainScreenContent
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h915dp-xxhdpi")
class BookshelfSelectionDockUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun selectionDock_adaptsContextualActionsAndDispatchesCallbacks() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var visible by mutableStateOf(true)
        var singleBookId by mutableStateOf<Long?>(42L)
        var canMergeGroups by mutableStateOf(false)
        var canUploadToCloud by mutableStateOf(true)

        var categoryClicks = 0
        var uploadClicks = 0
        var mergeClicks = 0
        var detailBookId: Long? = null
        var deleteClicks = 0

        composeRule.setContent {
            AperireTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    BookshelfSelectionDock(
                        visible = visible,
                        singleSelectedBookId = singleBookId,
                        canMergeGroups = canMergeGroups,
                        canUploadToCloud = canUploadToCloud,
                        selectionBackProgressProvider = { 0f },
                        onOpenCategoryAssignment = { categoryClicks++ },
                        onOpenUploadToCloud = { uploadClicks++ },
                        onOpenMergeGroups = { mergeClicks++ },
                        onOpenBookDetail = { detailBookId = it },
                        onOpenDeleteConfirm = { deleteClicks++ },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }

        val categoryDesc = context.getString(R.string.bookshelf_book_action_set_category)
        val uploadDesc = context.getString(R.string.bookshelf_book_action_upload_to_cloud)
        val mergeDesc = context.getString(R.string.bookshelf_action_merge_groups)
        val detailDesc = context.getString(R.string.bookshelf_action_detail)
        val deleteDesc = context.getString(R.string.bookshelf_book_action_delete)

        // 1. 单选本地书：显示分类、上传云盘、详情、删除；隐藏合并分组
        composeRule.onNodeWithContentDescription(categoryDesc).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(uploadDesc).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(detailDesc).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(deleteDesc).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(mergeDesc).assertDoesNotExist()

        composeRule.onNodeWithContentDescription(categoryDesc).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithContentDescription(uploadDesc).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithContentDescription(detailDesc).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithContentDescription(deleteDesc).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals(1, categoryClicks)
        assertEquals(1, uploadClicks)
        assertEquals(42L, detailBookId)
        assertEquals(1, deleteClicks)

        // 2. 选中多个云端分组：隐藏详情和上传云盘，显示合并分组
        composeRule.runOnUiThread {
            singleBookId = null
            canUploadToCloud = false
            canMergeGroups = true
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(categoryDesc).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(mergeDesc).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(deleteDesc).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(uploadDesc).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(detailDesc).assertDoesNotExist()

        composeRule.onNodeWithContentDescription(mergeDesc).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(1, mergeClicks)

        // 3. 退出多选态：底部悬浮栏整体收起
        composeRule.runOnUiThread { visible = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(categoryDesc).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(deleteDesc).assertDoesNotExist()
    }

    @Test
    fun mainScreenContent_hidesNavDockWhenBookshelfSelectionActive() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var isHiddenBySelection by mutableStateOf(false)

        composeRule.setContent {
            AperireTheme {
                MainScreenContent(
                    selectedTab = MainNavTab.Bookshelf,
                    isSearchActive = false,
                    searchBarState = BookshelfSearchBarState(),
                    searchActions = DockSearchActions(),
                    onTabSelected = {},
                    isDockHiddenBySelection = isHiddenBySelection,
                ) {}
            }
        }

        val bookshelfTabLabel = context.getString(R.string.nav_bookshelf)
        val searchDesc = context.getString(R.string.nav_search)

        composeRule.onNodeWithText(bookshelfTabLabel).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(searchDesc).assertIsDisplayed()

        composeRule.runOnUiThread { isHiddenBySelection = true }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(bookshelfTabLabel).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(searchDesc).assertDoesNotExist()

        composeRule.runOnUiThread { isHiddenBySelection = false }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(bookshelfTabLabel).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(searchDesc).assertIsDisplayed()
    }
}
