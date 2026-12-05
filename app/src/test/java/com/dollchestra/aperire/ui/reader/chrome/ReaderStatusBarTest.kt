package com.dollchestra.aperire.ui.reader.chrome

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.StatusBarComponent
import com.dollchestra.aperire.ui.reader.ReaderUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderStatusBarTest {

    private fun buildMetrics(uiState: ReaderUiState, settings: ReadingSettings = ReadingSettings()): ReaderStatusBarMetrics {
        return ReaderStatusBarMetrics.from(uiState, settings.standardPageCharCount)
    }

    @Test
    fun testMetricsFromDefaultUiState() {
        val uiState = ReaderUiState()
        val metrics = buildMetrics(uiState)

        assertEquals("", metrics.bookTitle)
        assertEquals("", metrics.chapterTitle)
        assertEquals(1, metrics.chapterNumber)
        assertEquals(1, metrics.totalChapters)
        assertEquals(1, metrics.currentPage)
        assertEquals(0, metrics.totalPages)
        assertEquals(0f, metrics.progressPercent, 0.001f)
        assertEquals(1, metrics.currentStandardPage)
        assertEquals(1, metrics.totalStandardPages)
    }

    @Test
    fun testMetricsFromPopulatedUiState() {
        val chapters = listOf(
            Chapter(bookId = 10L, index = 0, title = "Chapter 1", byteLength = 1000L),
            Chapter(bookId = 10L, index = 1, title = "Chapter 2", byteLength = 2000L),
            Chapter(bookId = 10L, index = 2, title = "Chapter 3", byteLength = 3000L)
        )
        val book = Book(
            id = 10L,
            title = "Test Book",
            author = "Author",
            coverPath = null,
            totalChapters = 3,
            wordCount = 30000L,
            source = BookSource(
                bookId = 10L,
                localFileUri = "file:///path/to/book",
                fileSize = 6000L,
                format = "epub",
                charset = "UTF-8"
            )
        )
        val uiState = ReaderUiState(
            book = book,
            chapters = chapters,
            currentChapterIndex = 1,
            currentPage = 5,
            totalPages = 10,
            currentProgressPercent = 0.40f,
            totalBytes = 6000L
        )
        val metrics = buildMetrics(uiState, ReadingSettings(standardPageCharCount = 300))

        assertEquals("Test Book", metrics.bookTitle)
        assertEquals("Chapter 2", metrics.chapterTitle)
        assertEquals(2, metrics.chapterNumber)
        assertEquals(3, metrics.totalChapters)
        assertEquals(5, metrics.currentPage)
        assertEquals(10, metrics.totalPages)
        assertEquals(0.40f, metrics.progressPercent, 0.001f)
        assertEquals(100, metrics.totalStandardPages)
        assertEquals(41, metrics.currentStandardPage)
        assertEquals(56, metrics.bookRemainingMinutes)
    }

    @Test
    fun testStandardPageCharCountDynamicScaling() {
        val book = Book(
            id = 1L,
            title = "Book",
            author = "Author",
            coverPath = null,
            totalChapters = 1,
            wordCount = 80000L,
            source = BookSource(
                bookId = 1L,
                localFileUri = "file:///book",
                fileSize = 1000L,
                format = "epub",
                charset = "UTF-8"
            )
        )
        val uiState = ReaderUiState(
            book = book,
            chapters = listOf(Chapter(bookId = 1L, index = 0, title = "Ch 1", byteLength = 1000L)),
            currentChapterIndex = 0,
            currentPage = 1,
            totalPages = 10,
            currentProgressPercent = 0.50f,
            totalBytes = 1000L
        )

        val metrics800 = buildMetrics(uiState, ReadingSettings(standardPageCharCount = 800))
        assertEquals(100, metrics800.totalStandardPages)
        assertEquals(51, metrics800.currentStandardPage)

        val metrics400 = buildMetrics(uiState, ReadingSettings(standardPageCharCount = 400))
        assertEquals(200, metrics400.totalStandardPages)
        assertEquals(101, metrics400.currentStandardPage)
    }

    @Test
    fun testMetricsChapterIndexBoundary() {
        val chapters = listOf(
            Chapter(bookId = 10L, index = 0, title = "Chapter 1", byteLength = 1000L),
            Chapter(bookId = 10L, index = 1, title = "Chapter 2", byteLength = 2000L)
        )
        val uiStateNegative = ReaderUiState(chapters = chapters, currentChapterIndex = -1)
        val metricsNegative = buildMetrics(uiStateNegative)
        assertEquals("", metricsNegative.chapterTitle)
        assertEquals(1, metricsNegative.chapterNumber)
        assertEquals(2, metricsNegative.totalChapters)

        val uiStateOverflow = ReaderUiState(chapters = chapters, currentChapterIndex = 5)
        val metricsOverflow = buildMetrics(uiStateOverflow)
        assertEquals("", metricsOverflow.chapterTitle)
        assertEquals(2, metricsOverflow.chapterNumber)
        assertEquals(2, metricsOverflow.totalChapters)
    }

    @Test
    fun testParseBatteryStateNullIntent() {
        val state = parseBatteryState(null)
        assertEquals(100, state.level)
        assertFalse(state.isCharging)
    }

    @Test
    fun computeThreeSlotLayout_keepsCenterVisuallyCenteredWhenAsymmetric() {
        val result = computeThreeSlotLayout(
            totalWidth = 400,
            gap = 10,
            left = SlotWidthSpec(present = true, naturalWidth = 80, minWidth = 80, hasFlexible = false),
            center = SlotWidthSpec(present = true, naturalWidth = 60, minWidth = 60, hasFlexible = false),
            right = SlotWidthSpec.EMPTY
        )

        assertEquals(0, result.leftX)
        assertEquals(80, result.leftWidth)
        assertEquals(170, result.centerX)
        assertEquals(60, result.centerWidth)
    }

    @Test
    fun computeThreeSlotLayout_shrinksFlexibleTitleBeforeFixedShortComponent() {
        val result = computeThreeSlotLayout(
            totalWidth = 300,
            gap = 10,
            left = SlotWidthSpec(present = true, naturalWidth = 280, minWidth = 70, hasFlexible = true),
            center = SlotWidthSpec.EMPTY,
            right = SlotWidthSpec(present = true, naturalWidth = 60, minWidth = 60, hasFlexible = false)
        )

        assertEquals(60, result.rightWidth)
        assertEquals(230, result.leftWidth)
        assertEquals(240, result.rightX)
    }

    @Test
    fun computeThreeSlotLayout_keepsCenterCenteredWhileCompressingFlexibleSide() {
        val result = computeThreeSlotLayout(
            totalWidth = 400,
            gap = 10,
            left = SlotWidthSpec(present = true, naturalWidth = 220, minWidth = 60, hasFlexible = true),
            center = SlotWidthSpec(present = true, naturalWidth = 80, minWidth = 80, hasFlexible = false),
            right = SlotWidthSpec(present = true, naturalWidth = 50, minWidth = 50, hasFlexible = false)
        )

        assertEquals(160, result.centerX)
        assertEquals(80, result.centerWidth)
        assertEquals(150, result.leftWidth)
        assertEquals(50, result.rightWidth)
        assertEquals(350, result.rightX)
    }

    @Test
    fun shouldShowDotSeparator_skipsDotAdjacentToBatteryAndBetweenTitleAndPages() {
        assertFalse(shouldShowDotSeparator(StatusBarComponent.ChapterTitle, StatusBarComponent.ChapterPages))
        assertFalse(shouldShowDotSeparator(StatusBarComponent.BookTitle, StatusBarComponent.ChapterPages))
        assertFalse(shouldShowDotSeparator(StatusBarComponent.ChapterTitle, StatusBarComponent.ReadingProgress))
        assertTrue(shouldShowDotSeparator(StatusBarComponent.BookTitle, StatusBarComponent.ChapterTitle))
        assertFalse(shouldShowDotSeparator(StatusBarComponent.Time, StatusBarComponent.Battery))
        assertFalse(shouldShowDotSeparator(StatusBarComponent.Battery, StatusBarComponent.ReadingProgress))
    }
}
