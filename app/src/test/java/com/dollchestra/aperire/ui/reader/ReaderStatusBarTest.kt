package com.dollchestra.aperire.ui.reader

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.ReaderStatusBarMetrics
import com.dollchestra.aperire.ui.reader.shell.parseBatteryState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ReaderStatusBarTest {

    @Test
    fun testMetricsFromDefaultUiState() {
        val uiState = ReaderUiState()
        val settings = ReadingSettings()
        val metrics = ReaderStatusBarMetrics.from(uiState, settings)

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
            Chapter(id = 1L, bookId = 10L, index = 0, title = "Chapter 1", byteLength = 1000L),
            Chapter(id = 2L, bookId = 10L, index = 1, title = "Chapter 2", byteLength = 2000L),
            Chapter(id = 3L, bookId = 10L, index = 2, title = "Chapter 3", byteLength = 3000L)
        )
        val book = Book(
            id = 10L,
            title = "Test Book",
            author = "Author",
            format = "epub",
            coverPath = null,
            fileUri = "file:///path/to/book",
            fileSize = 6000L,
            charset = "UTF-8",
            totalChapters = 3,
            wordCount = 30000L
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
        val settings = ReadingSettings(standardPageCharCount = 300)
        val metrics = ReaderStatusBarMetrics.from(uiState, settings)

        assertEquals("Chapter 2", metrics.chapterTitle)
        assertEquals(2, metrics.chapterNumber)
        assertEquals(3, metrics.totalChapters)
        assertEquals(5, metrics.currentPage)
        assertEquals(10, metrics.totalPages)
        assertEquals(0.40f, metrics.progressPercent, 0.001f)
        assertEquals(30, metrics.totalStandardPages)
        assertEquals(10, metrics.currentStandardPage)
    }

    @Test
    fun testMetricsChapterIndexBoundary() {
        val chapters = listOf(
            Chapter(id = 1L, bookId = 10L, index = 0, title = "Chapter 1", byteLength = 1000L),
            Chapter(id = 2L, bookId = 10L, index = 1, title = "Chapter 2", byteLength = 2000L)
        )
        val uiStateNegative = ReaderUiState(chapters = chapters, currentChapterIndex = -1)
        val metricsNegative = ReaderStatusBarMetrics.from(uiStateNegative, ReadingSettings())
        assertEquals("", metricsNegative.chapterTitle)
        assertEquals(1, metricsNegative.chapterNumber)
        assertEquals(2, metricsNegative.totalChapters)

        val uiStateOverflow = ReaderUiState(chapters = chapters, currentChapterIndex = 5)
        val metricsOverflow = ReaderStatusBarMetrics.from(uiStateOverflow, ReadingSettings())
        assertEquals("", metricsOverflow.chapterTitle)
        assertEquals(2, metricsOverflow.chapterNumber)
        assertEquals(2, metricsOverflow.totalChapters)
    }

    @Test
    fun testMetricsFromFastPageTable() {
        val chapters = listOf(
            Chapter(id = 1L, bookId = 10L, index = 0, title = "Chapter 1", byteLength = 1000L),
            Chapter(id = 2L, bookId = 10L, index = 1, title = "Chapter 2", byteLength = 2000L),
            Chapter(id = 3L, bookId = 10L, index = 2, title = "Chapter 3", byteLength = 3000L)
        )
        val uiState = ReaderUiState(
            chapters = chapters,
            currentChapterIndex = 1,
            currentPage = 5,
            totalPages = 10,
            currentProgressPercent = 0.40f,
            totalBytes = 6000L
        )
        val settings = ReadingSettings()
        val effectiveSamples = if (uiState.totalPages > 0 && uiState.currentChapterIndex in uiState.chapters.indices) {
            uiState.chapterPageCounts + (uiState.currentChapterIndex to uiState.totalPages)
        } else {
            uiState.chapterPageCounts
        }
        val table = com.dollchestra.aperire.domain.reader.math.ReaderSeekMath.buildPhysicalPageTable(
            chapters = chapters,
            chapterPageSamples = effectiveSamples,
            fontSizeSp = settings.fontSizeSp,
            lineHeightMultiplier = settings.lineHeightMultiplier,
            wordCount = 0L,
            totalBytes = 6000L
        )
        val fastMetrics = ReaderStatusBarMetrics.from(uiState, table)
        val regularMetrics = ReaderStatusBarMetrics.from(uiState, settings)

        assertEquals(regularMetrics.chapterTitle, fastMetrics.chapterTitle)
        assertEquals(regularMetrics.totalStandardPages, fastMetrics.totalStandardPages)
        assertEquals(regularMetrics.currentStandardPage, fastMetrics.currentStandardPage)
    }

    @Test
    fun testParseBatteryStateNullIntent() {
        val state = parseBatteryState(null)
        assertEquals(100, state.level)
        assertFalse(state.isCharging)
    }
}
