package com.dollchestra.aperire.ui.library

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.ShelfState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class BookDetailReadCtaUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun sampleBook(isRemovedFromShelf: Boolean = false): Book = Book(
        id = 7L,
        bookUuid = "uuid-7",
        shelfState = if (isRemovedFromShelf) ShelfState.ARCHIVED else ShelfState.ON_SHELF,
        shelfStateUpdatedAt = if (isRemovedFromShelf) 1_700_000_000_000L else 0L,
        title = "银河铁道之夜",
        subtitle = "S".repeat(900),
        author = "宫泽贤治",
        series = "R".repeat(900),
        seriesPosition = 1f,
        description = "这是一段用于撑开底部详情抽屉滚动高度的简介内容。".repeat(24),
        totalChapters = 12,
        source = if (isRemovedFromShelf) {
            null
        } else {
            BookSource(
                bookId = 7L,
                localFileUri = "/sandbox/7.epub",
                fileSize = 4096L,
                format = "epub",
                charset = "UTF-8"
            )
        }
    )

    @Test
    fun readCta_expandedFullWidth_morphsToPinnedBottomRightSquareOnCollapse() {
        val book = sampleBook()
        val progress = ReadingProgress(
            bookId = book.id,
            resumeChapterIndex = 3,
            resumeCharOffset = 120,
            resumeProgressPercent = 0.25f,
            readProgressPercent = 0.25f
        )
        val openedChapters = mutableListOf<Pair<Long?, Int>>()
        val continueLabel = context.getString(R.string.book_detail_action_continue_reading)

        composeRule.setContent {
            MaterialTheme {
                BookDetailContent(
                    uiState = BookDetailUiState(
                        loadState = BookDetailLoadState.Ready(
                            book = book,
                            progress = progress
                        )
                    ),
                    onAction = { action ->
                        if (action is BookDetailAction.OpenChapter) {
                            openedChapters.add(action.bookId to action.chapterIndex)
                        }
                    }
                )
            }
        }

        composeRule.waitForIdle()
        val density = composeRule.density
        val expandedBounds = composeRule.onNodeWithContentDescription(continueLabel)
            .fetchSemanticsNode()
            .boundsInRoot
        val expectedExpandedWidthPx = with(density) { (411.dp - 40.dp).toPx() }
        val expectedCtaHeightPx = with(density) { 48.dp.toPx() }

        assertTrue(
            "Expanded CTA should span full hero width minus horizontal padding",
            abs(expandedBounds.width - expectedExpandedWidthPx) <= 2f
        )
        assertTrue(
            "Expanded CTA height should be 48.dp",
            abs(expandedBounds.height - expectedCtaHeightPx) <= 2f
        )

        composeRule.onNodeWithContentDescription(continueLabel).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(book.id to 3), openedChapters)

        // 向上快速滑动底部 Sheet，触发 Hero 完整折叠到吸顶卡片态
        composeRule.onRoot().performTouchInput {
            swipeUp(
                startY = height * 0.85f,
                endY = height * 0.15f,
                durationMillis = 220L
            )
        }
        composeRule.waitForIdle()

        val pinnedBounds = composeRule.onNodeWithContentDescription(continueLabel)
            .fetchSemanticsNode()
            .boundsInRoot
        val expectedPinnedSizePx = with(density) { 48.dp.toPx() }
        val expectedPinnedRightPx = with(density) { (411.dp - 28.dp).toPx() }
        // 卡片顶边 8dp + 顶栏 48dp + 信息区顶 2dp + 封面槽 86dp = 144dp（底端对齐）
        val expectedPinnedBottomPx = with(density) { (8.dp + 48.dp + 2.dp + 86.dp).toPx() }

        assertTrue(
            "Pinned CTA should shrink to 48.dp square width, actual=${pinnedBounds.width}",
            abs(pinnedBounds.width - expectedPinnedSizePx) <= 2f
        )
        assertTrue(
            "Pinned CTA height should stay 48.dp, actual=${pinnedBounds.height}",
            abs(pinnedBounds.height - expectedPinnedSizePx) <= 2f
        )
        assertTrue(
            "Pinned CTA right edge should align with header card inner padding",
            abs(pinnedBounds.right - expectedPinnedRightPx) <= 2f
        )
        assertTrue(
            "Pinned CTA bottom edge should align with header cover slot bottom",
            abs(pinnedBounds.bottom - expectedPinnedBottomPx) <= 2f
        )

        // 上方长副标题应横跨至卡片最右侧（右边缘越过右下角按钮左边界）
        val pinnedSubtitleBounds = composeRule
            .onAllNodesWithText(book.subtitle!!, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .minBy { it.boundsInRoot.top }
            .boundsInRoot
        assertTrue(
            "Pinned subtitle should extend past CTA left edge " +
                "(right=${pinnedSubtitleBounds.right}, ctaLeft=${pinnedBounds.left})",
            pinnedSubtitleBounds.right > pinnedBounds.left
        )

        // 底部长系列胶囊仍应避让右下角按钮（右边缘保持在按钮左侧且保留间隔）
        val pinnedSeriesBounds = composeRule
            .onAllNodesWithText("${book.series} #1", useUnmergedTree = true)
            .fetchSemanticsNodes()
            .minBy { it.boundsInRoot.top }
            .boundsInRoot
        val maxAllowedSeriesRight = pinnedBounds.left - with(density) { 12.dp.toPx() }
        assertTrue(
            "Pinned series pill should stay clear of CTA " +
                "(right=${pinnedSeriesBounds.right}, maxRight=$maxAllowedSeriesRight)",
            pinnedSeriesBounds.right <= maxAllowedSeriesRight
        )

        // 吸顶态点击圆角矩形按钮仍能直接进入阅读，不误触卡片展开
        composeRule.onNodeWithContentDescription(continueLabel).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(book.id to 3, book.id to 3), openedChapters)

        // 点击吸顶卡片左侧元信息区仍可平滑展开回顶（按钮未遮挡卡片其余区域）
        composeRule.onRoot().performTouchInput {
            down(Offset(x = width * 0.4f, y = with(density) { 100.dp.toPx() }))
            up()
        }
        composeRule.waitForIdle()

        val reExpandedBounds = composeRule.onNodeWithContentDescription(continueLabel)
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(
            "Tapping pinned header card outside CTA should expand back to full-width CTA",
            abs(reExpandedBounds.width - expectedExpandedWidthPx) <= 2f
        )
    }

    @Test
    fun readCta_removedFromShelf_isHidden() {
        val removedBook = sampleBook(isRemovedFromShelf = true)
        val startLabel = context.getString(R.string.book_detail_action_start_reading)
        val continueLabel = context.getString(R.string.book_detail_action_continue_reading)

        composeRule.setContent {
            MaterialTheme {
                BookDetailContent(
                    uiState = BookDetailUiState(
                        loadState = BookDetailLoadState.Ready(book = removedBook)
                    ),
                    onAction = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onAllNodesWithContentDescription(startLabel).assertCountEquals(0)
        composeRule.onAllNodesWithContentDescription(continueLabel).assertCountEquals(0)
    }

    @Test
    fun heroCollapse_shortSlowDrag_autoCollapsesAndExpands() {
        val book = sampleBook()
        val startLabel = context.getString(R.string.book_detail_action_start_reading)

        composeRule.setContent {
            MaterialTheme {
                BookDetailContent(
                    uiState = BookDetailUiState(
                        loadState = BookDetailLoadState.Ready(book = book)
                    ),
                    onAction = {}
                )
            }
        }

        composeRule.waitForIdle()
        val density = composeRule.density
        val expectedExpandedWidthPx = with(density) { (411.dp - 40.dp).toPx() }
        val expectedPinnedSizePx = with(density) { 48.dp.toPx() }
        val shortDragPx = with(density) { 64.dp.toPx() }

        // 短距离慢速上滑即应自动吸附收起（无需划过半屏）
        composeRule.onRoot().performTouchInput {
            val startY = height * 0.80f
            swipe(
                start = Offset(x = width * 0.5f, y = startY),
                end = Offset(x = width * 0.5f, y = startY - shortDragPx),
                durationMillis = 800L
            )
        }
        composeRule.waitForIdle()

        val collapsedBounds = composeRule.onNodeWithContentDescription(startLabel)
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(
            "Short slow upward drag should auto-collapse hero, actualWidth=${collapsedBounds.width}",
            abs(collapsedBounds.width - expectedPinnedSizePx) <= 2f
        )

        // 吸顶态下短距离慢速下拉即应自动吸附展开
        composeRule.onRoot().performTouchInput {
            val startY = height * 0.45f
            swipe(
                start = Offset(x = width * 0.5f, y = startY),
                end = Offset(x = width * 0.5f, y = startY + shortDragPx),
                durationMillis = 800L
            )
        }
        composeRule.waitForIdle()

        val expandedBounds = composeRule.onNodeWithContentDescription(startLabel)
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(
            "Short slow downward drag should auto-expand hero, actualWidth=${expandedBounds.width}",
            abs(expandedBounds.width - expectedExpandedWidthPx) <= 2f
        )
    }

    @Test
    fun heroCollapse_shortFastFling_doesNotBounceBackOnPostFling() {
        val book = sampleBook()
        val startLabel = context.getString(R.string.book_detail_action_start_reading)

        composeRule.setContent {
            MaterialTheme {
                BookDetailContent(
                    uiState = BookDetailUiState(
                        loadState = BookDetailLoadState.Ready(book = book)
                    ),
                    onAction = {}
                )
            }
        }

        composeRule.waitForIdle()
        val density = composeRule.density
        val expectedExpandedWidthPx = with(density) { (411.dp - 40.dp).toPx() }
        val expectedPinnedSizePx = with(density) { 48.dp.toPx() }
        // 位移小于距离阈值，完全依赖轻甩速度触发，确保 onPostFling 不会取消 onPreFling 动画
        val flickDistancePx = with(density) { 24.dp.toPx() }

        composeRule.onRoot().performTouchInput {
            val startY = height * 0.80f
            swipe(
                start = Offset(x = width * 0.5f, y = startY),
                end = Offset(x = width * 0.5f, y = startY - flickDistancePx),
                durationMillis = 70L
            )
        }
        composeRule.waitForIdle()

        val collapsedBounds = composeRule.onNodeWithContentDescription(startLabel)
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(
            "Short fast upward flick should collapse hero instead of bouncing back, actualWidth=${collapsedBounds.width}",
            abs(collapsedBounds.width - expectedPinnedSizePx) <= 2f
        )

        composeRule.onRoot().performTouchInput {
            val startY = height * 0.45f
            swipe(
                start = Offset(x = width * 0.5f, y = startY),
                end = Offset(x = width * 0.5f, y = startY + flickDistancePx),
                durationMillis = 70L
            )
        }
        composeRule.waitForIdle()

        val expandedBounds = composeRule.onNodeWithContentDescription(startLabel)
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(
            "Short fast downward flick should expand hero, actualWidth=${expandedBounds.width}",
            abs(expandedBounds.width - expectedExpandedWidthPx) <= 2f
        )
    }

    @Test
    fun resolveCollapseTarget_usesDirectionalLowThresholdAndVelocityOverride() {
        val max = 720f
        val snap = 115f
        val fling = 330f

        // 从展开态上滑超过阈值 -> 收起；未达阈值 -> 回弹展开
        assertEquals(max, resolveBookDetailCollapseTarget(120f, 0f, max, 0f, snap, fling), 0.01f)
        assertEquals(0f, resolveBookDetailCollapseTarget(60f, 0f, max, 0f, snap, fling), 0.01f)

        // 从收起态下拉超过阈值 -> 展开；未达阈值 -> 回弹收起
        assertEquals(0f, resolveBookDetailCollapseTarget(max - 120f, max, max, 0f, snap, fling), 0.01f)
        assertEquals(max, resolveBookDetailCollapseTarget(max - 60f, max, max, 0f, snap, fling), 0.01f)

        // 轻甩速度覆盖距离判定
        assertEquals(max, resolveBookDetailCollapseTarget(30f, 0f, max, -350f, snap, fling), 0.01f)
        assertEquals(0f, resolveBookDetailCollapseTarget(max - 30f, max, max, 350f, snap, fling), 0.01f)
    }
}
