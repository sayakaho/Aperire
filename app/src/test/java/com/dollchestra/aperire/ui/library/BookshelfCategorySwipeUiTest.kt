package com.dollchestra.aperire.ui.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfDisplayItem
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class BookshelfCategorySwipeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val catAll = BookshelfCategory.All
    private val catLightNovel = BookshelfCategory.Custom(1L, "轻小说")
    private val catLiterature = BookshelfCategory.Custom(2L, "文学")
    private val catEmpty = BookshelfCategory.Custom(3L, "待读")

    private fun testBook(id: Long, title: String) = Book(
        id = id,
        bookUuid = "uuid-$id",
        title = title,
        author = "作者$id",
        format = "epub",
        totalChapters = 5,
        fileUri = "/sandbox/book_$id.epub",
        fileSize = 2048L,
        charset = "UTF-8",
    )

    private fun buildUiState(
        categories: List<BookshelfCategory>,
        selectedCategory: BookshelfCategory,
        booksByCategory: Map<String, List<Book>>,
        settings: BookshelfSettings = BookshelfSettings.DEFAULT,
    ): BookshelfUiState {
        val pages = categories.associate { category ->
            val categoryBooks = booksByCategory[category.key].orEmpty()
            category.key to BookshelfCategoryPageData(
                books = categoryBooks,
                displayItems = categoryBooks.map { BookshelfDisplayItem.SingleBook(it) },
                settings = settings.resolveForCategory(category),
            )
        }
        val selectedPage = pages.getValue(selectedCategory.key)
        return BookshelfUiState(
            books = selectedPage.books,
            displayItems = selectedPage.displayItems,
            categoryPages = pages,
            selectedCategory = selectedCategory,
            allCategories = categories,
            categoryBookCounts = pages.mapValues { it.value.books.size },
            settings = selectedPage.settings,
            isInitialDataLoaded = true,
            totalBookCount = booksByCategory[BookshelfCategory.All.key]?.size ?: 0,
        )
    }

    private fun swipePagerLeft() {
        composeRule.onNodeWithTag(BOOKSHELF_CATEGORY_PAGER_TEST_TAG).performTouchInput {
            val y = height * 0.55f
            swipe(
                start = Offset(x = width * 0.85f, y = y),
                end = Offset(x = width * 0.15f, y = y),
                durationMillis = 240L,
            )
        }
        composeRule.waitForIdle()
    }

    private fun swipePagerRight() {
        composeRule.onNodeWithTag(BOOKSHELF_CATEGORY_PAGER_TEST_TAG).performTouchInput {
            val y = height * 0.55f
            swipe(
                start = Offset(x = width * 0.15f, y = y),
                end = Offset(x = width * 0.85f, y = y),
                durationMillis = 240L,
            )
        }
        composeRule.waitForIdle()
    }

    @Test
    fun swipeLeftAndRight_switchesAdjacentCategoriesAndEmptyPage() {
        val bookAll = testBook(1L, "全部分类之书")
        val bookLn = testBook(2L, "轻小说专属卷")
        val bookLit = testBook(3L, "纯文学选集")
        val categories = listOf(catAll, catLightNovel, catEmpty, catLiterature)
        val booksByCategory = mapOf(
            catAll.key to listOf(bookAll),
            catLightNovel.key to listOf(bookLn),
            catEmpty.key to emptyList(),
            catLiterature.key to listOf(bookLit),
        )

        var uiState by mutableStateOf(buildUiState(categories, catAll, booksByCategory))
        val selectedHistory = mutableListOf<BookshelfCategory>()

        composeRule.setContent {
            AperireTheme {
                BookshelfContent(
                    uiState = uiState,
                    onAction = { action ->
                        if (action is BookshelfAction.SelectCategory) {
                            selectedHistory.add(action.category)
                            uiState = buildUiState(categories, action.category, booksByCategory)
                        }
                    },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("全部分类之书").assertIsDisplayed()

        // 左滑到轻小说
        swipePagerLeft()
        assertEquals(listOf(catLightNovel), selectedHistory)
        composeRule.onNodeWithText("轻小说专属卷").assertIsDisplayed()

        // 继续左滑到空分类
        swipePagerLeft()
        assertEquals(listOf(catLightNovel, catEmpty), selectedHistory)

        // 从空分类继续左滑到文学
        swipePagerLeft()
        assertEquals(listOf(catLightNovel, catEmpty, catLiterature), selectedHistory)
        composeRule.onNodeWithText("纯文学选集").assertIsDisplayed()

        // 右滑回空分类，再右滑回轻小说
        swipePagerRight()
        swipePagerRight()
        assertEquals(
            listOf(catLightNovel, catEmpty, catLiterature, catEmpty, catLightNovel),
            selectedHistory,
        )
        composeRule.onNodeWithText("轻小说专属卷").assertIsDisplayed()
    }

    @Test
    fun clickingCategoryTab_jumpsDirectlyWithoutIntermediateCategoryEmissions() {
        val bookAll = testBook(1L, "全部分类之书")
        val bookLn = testBook(2L, "轻小说专属卷")
        val bookLit = testBook(3L, "纯文学选集")
        val categories = listOf(catAll, catLightNovel, catLiterature)
        val booksByCategory = mapOf(
            catAll.key to listOf(bookAll),
            catLightNovel.key to listOf(bookLn),
            catLiterature.key to listOf(bookLit),
        )

        var uiState by mutableStateOf(buildUiState(categories, catAll, booksByCategory))
        val selectedHistory = mutableListOf<BookshelfCategory>()

        composeRule.setContent {
            AperireTheme {
                BookshelfContent(
                    uiState = uiState,
                    onAction = { action ->
                        if (action is BookshelfAction.SelectCategory) {
                            selectedHistory.add(action.category)
                            uiState = buildUiState(categories, action.category, booksByCategory)
                        }
                    },
                )
            }
        }
        composeRule.waitForIdle()

        // 从第 0 页直接点击第 2 页「文学」，不应触发中间页「轻小说」回调
        composeRule.onNodeWithText("文学").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(listOf(catLiterature), selectedHistory)
        composeRule.onNodeWithText("纯文学选集").assertIsDisplayed()

        // 点击跳转后再右滑应正常回到相邻的「轻小说」
        swipePagerRight()
        assertEquals(listOf(catLiterature, catLightNovel), selectedHistory)
        composeRule.onNodeWithText("轻小说专属卷").assertIsDisplayed()
    }

    @Test
    fun selectionMode_disablesHorizontalCategorySwiping() {
        val bookAll = testBook(1L, "全部分类之书")
        val bookLn = testBook(2L, "轻小说专属卷")
        val categories = listOf(catAll, catLightNovel)
        val booksByCategory = mapOf(
            catAll.key to listOf(bookAll),
            catLightNovel.key to listOf(bookLn),
        )

        var uiState by mutableStateOf(buildUiState(categories, catAll, booksByCategory))
        val selectedHistory = mutableListOf<BookshelfCategory>()

        composeRule.setContent {
            AperireTheme {
                BookshelfContent(
                    uiState = uiState,
                    onAction = { action ->
                        if (action is BookshelfAction.SelectCategory) {
                            selectedHistory.add(action.category)
                            uiState = buildUiState(categories, action.category, booksByCategory)
                        }
                    },
                )
            }
        }
        composeRule.waitForIdle()

        // 长按书籍进入多选态
        composeRule.onNodeWithText("全部分类之书").performTouchInput { longClick() }
        composeRule.waitForIdle()

        // 多选态下左滑不应切走分类
        swipePagerLeft()
        assertEquals(emptyList<BookshelfCategory>(), selectedHistory)
        composeRule.onNodeWithText("全部分类之书").assertIsDisplayed()
    }

    @Test
    fun externalCategoryChange_syncsPagerToTargetPage() {
        val bookAll = testBook(1L, "全部分类之书")
        val bookLit = testBook(3L, "纯文学选集")
        val categories = listOf(catAll, catLightNovel, catLiterature)
        val booksByCategory = mapOf(
            catAll.key to listOf(bookAll),
            catLightNovel.key to emptyList(),
            catLiterature.key to listOf(bookLit),
        )

        var uiState by mutableStateOf(buildUiState(categories, catAll, booksByCategory))

        composeRule.setContent {
            AperireTheme {
                BookshelfContent(
                    uiState = uiState,
                    onAction = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("全部分类之书").assertIsDisplayed()

        // 外部状态直接切换选中分类（如新建分类或详情跳搜索切回全部）
        composeRule.runOnUiThread {
            uiState = buildUiState(categories, catLiterature, booksByCategory)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("纯文学选集").assertIsDisplayed()
    }
}
