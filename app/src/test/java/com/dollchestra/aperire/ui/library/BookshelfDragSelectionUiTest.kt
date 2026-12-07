package com.dollchestra.aperire.ui.library

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.LocalStartupSplashCleared
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfDisplayItem
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class BookshelfDragSelectionUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun testBook(id: Long) = Book(
        id = id,
        bookUuid = "uuid-$id",
        title = "书籍$id",
        author = "作者$id",
        totalChapters = 5,
        source = BookSource(
            bookId = id,
            localFileUri = "/sandbox/book_$id.epub",
            fileSize = 2048L,
            format = "epub",
            charset = "UTF-8",
        ),
    )

    private fun buildUiState(
        books: List<Book>,
        viewMode: BookshelfViewMode,
    ): BookshelfUiState {
        val catAll = BookshelfCategory.All
        val catSecond = BookshelfCategory.Custom(1L, "第二分类")
        val settings = BookshelfSettings.DEFAULT.copy(
            viewMode = viewMode,
            gridColumns = 3,
        )
        val allPage = BookshelfCategoryPageData(
            books = books,
            displayItems = books.map { BookshelfDisplayItem.SingleBook(it) },
            settings = settings.resolveForCategory(catAll),
        )
        val secondPage = BookshelfCategoryPageData(
            books = emptyList(),
            displayItems = emptyList(),
            settings = settings.resolveForCategory(catSecond),
        )
        return BookshelfUiState(
            books = allPage.books,
            displayItems = allPage.displayItems,
            categoryPages = mapOf(
                catAll.key to allPage,
                catSecond.key to secondPage,
            ),
            selectedCategory = catAll,
            allCategories = listOf(catAll, catSecond),
            categoryBookCounts = mapOf(
                catAll.key to books.size,
                catSecond.key to 0,
            ),
            settings = allPage.settings,
            isInitialDataLoaded = true,
            totalBookCount = books.size,
        )
    }

    private fun selectedTitle(count: Int): String {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return context.resources.getQuantityString(R.plurals.bookshelf_selection_count, count, count)
    }

    @Test
    fun gridView_longPressAndDrag_selectsRangeAndBacktracksWithoutSwitchingCategory() {
        val books = (1L..9L).map(::testBook)
        val uiState = buildUiState(books, BookshelfViewMode.Grid)
        var selectedCategorySwitched = false
        var inSelectionMode = false

        composeRule.setContent {
            CompositionLocalProvider(LocalStartupSplashCleared provides true) {
                AperireTheme {
                    BookshelfContent(
                        uiState = uiState,
                        onAction = { action ->
                            if (action is BookshelfAction.SelectCategory && action.category != BookshelfCategory.All) {
                                selectedCategorySwitched = true
                            }
                        },
                        onSelectionModeChange = { inSelectionMode = it },
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val bounds1 = composeRule.onNodeWithText("书籍1").fetchSemanticsNode().boundsInRoot
        val bounds5 = composeRule.onNodeWithText("书籍5").fetchSemanticsNode().boundsInRoot
        val bounds2 = composeRule.onNodeWithText("书籍2").fetchSemanticsNode().boundsInRoot

        composeRule.onNodeWithText("书籍1").performTouchInput {
            val startLocal = center
            val deltaTo5 = bounds5.center - bounds1.center
            val deltaTo2 = bounds2.center - bounds1.center

            down(startLocal)
            advanceEventTime(320L)
            moveTo(startLocal + deltaTo5)
            advanceEventTime(32L)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(selectedTitle(5)).assertIsDisplayed()

        // 持续按住不放并回退到书籍2
        composeRule.onNodeWithText("书籍1").performTouchInput {
            val startLocal = center
            val deltaTo2 = bounds2.center - bounds1.center
            moveTo(startLocal + deltaTo2)
            advanceEventTime(32L)
            up()
        }
        composeRule.waitForIdle()

        assertTrue(inSelectionMode)
        assertFalse(selectedCategorySwitched)
        composeRule.onNodeWithText(selectedTitle(2)).assertIsDisplayed()
    }

    @Test
    fun listView_longPressAndDrag_selectsAndThenBatchDeselectsRange() {
        val books = (1L..5L).map(::testBook)
        val uiState = buildUiState(books, BookshelfViewMode.List)

        composeRule.setContent {
            CompositionLocalProvider(LocalStartupSplashCleared provides true) {
                AperireTheme {
                    BookshelfContent(
                        uiState = uiState,
                        onAction = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val bounds1 = composeRule.onNodeWithText("书籍1").fetchSemanticsNode().boundsInRoot
        val bounds4 = composeRule.onNodeWithText("书籍4").fetchSemanticsNode().boundsInRoot

        // 第一次长按拖选：选中 书籍1..书籍4（共4本）
        composeRule.onNodeWithText("书籍1").performTouchInput {
            val startLocal = center
            val deltaTo4 = bounds4.center - bounds1.center
            down(startLocal)
            advanceEventTime(320L)
            moveTo(startLocal + deltaTo4)
            advanceEventTime(32L)
            up()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(selectedTitle(4)).assertIsDisplayed()

        // 第二次长按已选的 书籍2 拖到 书籍3：批量取消 2..3，剩余 1 和 4（共2本）
        val bounds2 = composeRule.onNodeWithText("书籍2").fetchSemanticsNode().boundsInRoot
        val bounds3 = composeRule.onNodeWithText("书籍3").fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithText("书籍2").performTouchInput {
            val startLocal = center
            val deltaTo3 = bounds3.center - bounds2.center
            down(startLocal)
            advanceEventTime(320L)
            moveTo(startLocal + deltaTo3)
            advanceEventTime(32L)
            up()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(selectedTitle(2)).assertIsDisplayed()
    }
}
