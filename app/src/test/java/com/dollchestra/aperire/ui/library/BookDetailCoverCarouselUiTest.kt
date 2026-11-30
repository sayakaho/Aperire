package com.dollchestra.aperire.ui.library

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.swipe
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.domain.library.BookshelfSearchEntityFilter
import com.dollchestra.aperire.domain.library.BookshelfSearchSuggestionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class BookDetailCoverCarouselUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleBook(id: Long, title: String, position: Float): Book = Book(
        id = id,
        bookUuid = "uuid-$id",
        title = title,
        author = "测试作者",
        series = "星辰物语",
        seriesPosition = position,
        totalChapters = 5,
        source = BookSource(
            bookId = id,
            localFileUri = "/sandbox/$id.epub",
            fileSize = 2048L,
            format = "epub",
            charset = "UTF-8"
        )
    )

    @Test
    fun multiVolumeCarousel_swipeLeftOnCover_commitsNextVolume() {
        val vol1 = sampleBook(1L, "星辰物语 第一卷", 1f)
        val vol2 = sampleBook(2L, "星辰物语 第二卷", 2f)
        val vol3 = sampleBook(3L, "星辰物语 第三卷", 3f)
        val series = listOf(vol1, vol2, vol3)

        var uiState by mutableStateOf(
            BookDetailUiState(loadState = BookDetailLoadState.Ready(book = vol1))
        )
        val selectedBookIds = mutableListOf<Long>()

        composeRule.setContent {
            MaterialTheme {
                BookDetailContent(
                    uiState = uiState,
                    seriesBooks = series,
                    onAction = { action ->
                        if (action is BookDetailAction.SelectSeriesBook) {
                            selectedBookIds.add(action.bookId)
                            val next = series.first { it.id == action.bookId }
                            uiState = BookDetailUiState(loadState = BookDetailLoadState.Ready(book = next))
                        }
                    }
                )
            }
        }

        composeRule.waitForIdle()
        // 封面位于 HERO_TOP_PADDING(60dp) 到 241dp 区间，在居中封面中部自然左滑一卷的距离切换到第 2 卷
        composeRule.onRoot().performTouchInput {
            val coverCenterY = 140f * density
            swipe(
                start = Offset(x = width * 0.58f, y = coverCenterY),
                end = Offset(x = width * 0.25f, y = coverCenterY),
                durationMillis = 260L
            )
        }
        composeRule.waitForIdle()

        assertEquals(listOf(2L), selectedBookIds)
    }

    @Test
    fun multiVolumeCarousel_swipeLeftOnHeroMetaArea_commitsNextVolume() {
        val vol1 = sampleBook(1L, "星辰物语 第一卷", 1f)
        val vol2 = sampleBook(2L, "星辰物语 第二卷", 2f)
        val vol3 = sampleBook(3L, "星辰物语 第三卷", 3f)
        val series = listOf(vol1, vol2, vol3)

        var uiState by mutableStateOf(
            BookDetailUiState(loadState = BookDetailLoadState.Ready(book = vol1))
        )
        val selectedBookIds = mutableListOf<Long>()

        composeRule.setContent {
            MaterialTheme {
                BookDetailContent(
                    uiState = uiState,
                    seriesBooks = series,
                    onAction = { action ->
                        if (action is BookDetailAction.SelectSeriesBook) {
                            selectedBookIds.add(action.bookId)
                            val next = series.first { it.id == action.bookId }
                            uiState = BookDetailUiState(loadState = BookDetailLoadState.Ready(book = next))
                        }
                    }
                )
            }
        }

        composeRule.waitForIdle()
        // 在 Hero 区域的书名文本行（封面与指示器下方）自然左滑一卷的距离，应同样切至第 2 卷
        composeRule.onAllNodesWithText("星辰物语 第一卷")[0].performTouchInput {
            swipe(
                start = Offset(x = width * 0.62f, y = height * 0.5f),
                end = Offset(x = width * 0.22f, y = height * 0.5f),
                durationMillis = 260L
            )
        }
        composeRule.waitForIdle()
        assertEquals(listOf(2L), selectedBookIds)

        // 再在书名文本行自然右滑一卷的距离，应切回第 1 卷
        composeRule.onAllNodesWithText("星辰物语 第二卷")[0].performTouchInput {
            swipe(
                start = Offset(x = width * 0.22f, y = height * 0.5f),
                end = Offset(x = width * 0.62f, y = height * 0.5f),
                durationMillis = 260L
            )
        }
        composeRule.waitForIdle()

        assertEquals(listOf(2L, 1L), selectedBookIds)
    }

    @Test
    fun multiVolumeCarousel_swipeFromHeroAuthor_commitsNextVolumeWithoutSearch() {
        val vol1 = sampleBook(1L, "星辰物语 第一卷", 1f)
        val vol2 = sampleBook(2L, "星辰物语 第二卷", 2f)
        val series = listOf(vol1, vol2)

        var uiState by mutableStateOf(
            BookDetailUiState(loadState = BookDetailLoadState.Ready(book = vol1))
        )
        val selectedBookIds = mutableListOf<Long>()
        val searchedEntities = mutableListOf<BookshelfSearchEntityFilter>()

        composeRule.setContent {
            MaterialTheme {
                BookDetailContent(
                    uiState = uiState,
                    seriesBooks = series,
                    onAction = { action ->
                        when (action) {
                            is BookDetailAction.SelectSeriesBook -> {
                                selectedBookIds.add(action.bookId)
                                val next = series.first { it.id == action.bookId }
                                uiState = BookDetailUiState(loadState = BookDetailLoadState.Ready(book = next))
                            }
                            is BookDetailAction.SearchByEntity -> searchedEntities.add(action.entity)
                            else -> Unit
                        }
                    }
                )
            }
        }

        composeRule.waitForIdle()
        val authorBounds = composeRule.onNode(hasText("测试作者") and hasClickAction())
            .fetchSemanticsNode()
            .boundsInRoot
        composeRule.onRoot().performTouchInput {
            val authorY = authorBounds.center.y
            swipe(
                start = Offset(x = authorBounds.center.x, y = authorY),
                end = Offset(x = width * 0.12f, y = authorY),
                durationMillis = 260L
            )
        }
        composeRule.waitForIdle()

        assertEquals(listOf(2L), selectedBookIds)
        assertTrue(searchedEntities.isEmpty())
    }

    @Test
    fun multiVolumeCarousel_swipeLeftAboveCoverInHero_commitsNextVolume() {
        val vol1 = sampleBook(1L, "星辰物语 第一卷", 1f)
        val vol2 = sampleBook(2L, "星辰物语 第二卷", 2f)
        val series = listOf(vol1, vol2)

        var uiState by mutableStateOf(
            BookDetailUiState(loadState = BookDetailLoadState.Ready(book = vol1))
        )
        val selectedBookIds = mutableListOf<Long>()

        composeRule.setContent {
            MaterialTheme {
                BookDetailContent(
                    uiState = uiState,
                    seriesBooks = series,
                    onAction = { action ->
                        if (action is BookDetailAction.SelectSeriesBook) {
                            selectedBookIds.add(action.bookId)
                            val next = series.first { it.id == action.bookId }
                            uiState = BookDetailUiState(loadState = BookDetailLoadState.Ready(book = next))
                        }
                    }
                )
            }
        }

        composeRule.waitForIdle()
        // 封面顶边位于 60dp，在封面正上方留白区（y ≈ 32dp）居中横向左滑也应切至第 2 卷
        composeRule.onRoot().performTouchInput {
            val topAreaY = 32f * density
            swipe(
                start = Offset(x = width * 0.65f, y = topAreaY),
                end = Offset(x = width * 0.25f, y = topAreaY),
                durationMillis = 260L
            )
        }
        composeRule.waitForIdle()

        assertEquals(listOf(2L), selectedBookIds)
    }

    @Test
    fun multiVolumeCarousel_tapAuthorInHero_stillTriggersEntitySearch() {
        val vol1 = sampleBook(1L, "星辰物语 第一卷", 1f)
        val vol2 = sampleBook(2L, "星辰物语 第二卷", 2f)
        val series = listOf(vol1, vol2)
        val searchedEntities = mutableListOf<BookshelfSearchEntityFilter>()

        composeRule.setContent {
            MaterialTheme {
                BookDetailContent(
                    uiState = BookDetailUiState(loadState = BookDetailLoadState.Ready(book = vol1)),
                    seriesBooks = series,
                    onAction = { action ->
                        if (action is BookDetailAction.SearchByEntity) {
                            searchedEntities.add(action.entity)
                        }
                    }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNode(hasText("测试作者") and hasClickAction()).performClick()
        composeRule.waitForIdle()

        assertEquals(
            listOf(BookshelfSearchEntityFilter(BookshelfSearchSuggestionKind.Author, "测试作者")),
            searchedEntities
        )
    }

    @Test
    fun multiVolumeCarousel_tapRightSideCover_commitsNextVolume() {
        val vol1 = sampleBook(1L, "星辰物语 第一卷", 1f)
        val vol2 = sampleBook(2L, "星辰物语 第二卷", 2f)
        val series = listOf(vol1, vol2)

        var uiState by mutableStateOf(
            BookDetailUiState(loadState = BookDetailLoadState.Ready(book = vol1))
        )
        val selectedBookIds = mutableListOf<Long>()

        composeRule.setContent {
            MaterialTheme {
                BookDetailContent(
                    uiState = uiState,
                    seriesBooks = series,
                    onAction = { action ->
                        if (action is BookDetailAction.SelectSeriesBook) {
                            selectedBookIds.add(action.bookId)
                            val next = series.first { it.id == action.bookId }
                            uiState = BookDetailUiState(loadState = BookDetailLoadState.Ready(book = next))
                        }
                    }
                )
            }
        }

        composeRule.waitForIdle()
        // 右侧相邻封面中心约位于 411/2 + 64 + 22 + 64 ≈ 355dp 处
        composeRule.onRoot().performTouchInput {
            val coverCenterY = 140f * density
            click(Offset(x = width * 0.86f, y = coverCenterY))
        }
        composeRule.waitForIdle()

        assertEquals(listOf(2L), selectedBookIds)
    }

    @Test
    fun multiVolumeCarousel_tapCenterCover_opensImageViewer() {
        val vol1 = sampleBook(1L, "星辰物语 第一卷", 1f)
        val vol2 = sampleBook(2L, "星辰物语 第二卷", 2f)
        val series = listOf(vol1, vol2)
        var requestedImagePath: String? = null

        composeRule.setContent {
            MaterialTheme {
                BookDetailContent(
                    uiState = BookDetailUiState(loadState = BookDetailLoadState.Ready(book = vol1)),
                    seriesBooks = series,
                    onLoadImageBytes = { path ->
                        requestedImagePath = path
                        null
                    },
                    onAction = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onRoot().performTouchInput {
            val coverCenterY = 140f * density
            click(Offset(x = width / 2f, y = coverCenterY))
        }
        composeRule.waitForIdle()

        assertTrue(
            "Clicking active cover should open BookImageViewer and request cover bytes",
            requestedImagePath != null
        )
    }

    @Test
    fun scrubMapping_fromMiddleVolume_reachesFirstAndLastWithinTrackBounds() {
        val trackLeft = 14f
        val trackRight = 246f
        val anchorX = 130f
        val startFraction = 11f / 19f

        // 起手点零跳变
        assertEquals(
            startFraction,
            mapScrubPositionToFraction(anchorX, anchorX, startFraction, trackLeft, trackRight, 20f),
            0.0001f
        )
        // 滑到轨道左端必达第 1 卷（0f）
        assertEquals(
            0f,
            mapScrubPositionToFraction(trackLeft, anchorX, startFraction, trackLeft, trackRight, 20f),
            0.0001f
        )
        // 滑到轨道右端必达最后一卷（1f）
        assertEquals(
            1f,
            mapScrubPositionToFraction(trackRight, anchorX, startFraction, trackLeft, trackRight, 20f),
            0.0001f
        )
    }

    @Test
    fun driftingCameraStart_mapsActiveRealDotLinearlyAcrossViewport() {
        val count = 21
        val visibleSlots = 9

        // 第 1 卷位于视窗最左端 (slot 0)
        assertEquals(0f, 0f - resolveDriftingCameraStart(0f, count, visibleSlots), 0.0001f)
        // 中间卷 (index 10) 位于视窗正中 (slot 4)
        assertEquals(4f, 10f - resolveDriftingCameraStart(10f, count, visibleSlots), 0.0001f)
        // 最后一卷 (index 20) 位于视窗最右端 (slot 8)
        assertEquals(8f, 20f - resolveDriftingCameraStart(20f, count, visibleSlots), 0.0001f)
        // 短系列 (<= 9 卷) 窗口不滚动
        assertEquals(0f, resolveDriftingCameraStart(3f, count = 6, visibleSlots = 6), 0.0001f)
    }

    @Test
    fun multiVolumeCarousel_holdAndScrubIndicator_switchesToTargetVolume() {
        val series = (1..5).map { idx -> sampleBook(idx.toLong(), "星辰物语 第${idx}卷", idx.toFloat()) }
        var uiState by mutableStateOf(
            BookDetailUiState(loadState = BookDetailLoadState.Ready(book = series.first()))
        )
        val selectedBookIds = mutableListOf<Long>()

        composeRule.setContent {
            MaterialTheme {
                BookDetailContent(
                    uiState = uiState,
                    seriesBooks = series,
                    onAction = { action ->
                        if (action is BookDetailAction.SelectSeriesBook) {
                            selectedBookIds.add(action.bookId)
                            val next = series.first { it.id == action.bookId }
                            uiState = BookDetailUiState(loadState = BookDetailLoadState.Ready(book = next))
                        }
                    }
                )
            }
        }

        composeRule.waitForIdle()
        // 封面底边位于 60dp + 128/0.7095 ≈ 240.4dp，圆点中心位于 240.4 + 16 ≈ 256.4dp
        composeRule.onRoot().performTouchInput {
            val indicatorY = 256f * density
            val startX = width * 0.5f
            val endX = width * 0.80f
            down(Offset(startX, indicatorY))
            advanceEventTime(200L)
            moveTo(Offset((startX + endX) / 2f, indicatorY), delayMillis = 40L)
            moveTo(Offset(endX, indicatorY), delayMillis = 40L)
            up()
        }
        composeRule.waitForIdle()

        assertTrue(
            "Hold-and-scrub on indicator should advance past volume 1, selected=$selectedBookIds",
            selectedBookIds.lastOrNull()?.let { it >= 4L } == true
        )
    }
}
