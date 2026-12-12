package com.dollchestra.aperire.domain.reader

import com.dollchestra.aperire.domain.library.ReadingSession
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderStatusBarMathTest {

    @Test
    fun resolveBaselineWordsPerMinute_detectsLanguageAndScript() {
        assertEquals(
            ReaderStatusBarMath.DEFAULT_CJK_WORDS_PER_MINUTE,
            ReaderStatusBarMath.resolveBaselineWordsPerMinute(language = "zh-CN", bookTitle = "Test"),
            0.01f
        )
        assertEquals(
            ReaderStatusBarMath.DEFAULT_CJK_WORDS_PER_MINUTE,
            ReaderStatusBarMath.resolveBaselineWordsPerMinute(language = "ja", bookTitle = "Test"),
            0.01f
        )
        assertEquals(
            ReaderStatusBarMath.DEFAULT_LATIN_WORDS_PER_MINUTE,
            ReaderStatusBarMath.resolveBaselineWordsPerMinute(language = "en-US", bookTitle = "Dune"),
            0.01f
        )
        assertEquals(
            ReaderStatusBarMath.DEFAULT_CJK_WORDS_PER_MINUTE,
            ReaderStatusBarMath.resolveBaselineWordsPerMinute(language = null, bookTitle = "三体"),
            0.01f
        )
        assertEquals(
            ReaderStatusBarMath.DEFAULT_MIXED_WORDS_PER_MINUTE,
            ReaderStatusBarMath.resolveBaselineWordsPerMinute(language = null, bookTitle = "Dune"),
            0.01f
        )
        assertEquals(
            ReaderStatusBarMath.DEFAULT_CJK_WORDS_PER_MINUTE,
            ReaderStatusBarMath.resolveBaselineWordsPerMinute(language = "en", bookTitle = "Dune", isVertical = true),
            0.01f
        )
    }

    @Test
    fun estimateRemainingMinutes_calculatesChapterAndBookRemaining() {
        val result = ReaderStatusBarMath.estimateRemainingMinutes(
            bookWordCount = 45_000L,
            totalBytes = 45_000L,
            chapterByteOffsets = longArrayOf(0L, 4_500L, 45_000L),
            currentChapterIndex = 0,
            currentChapterCharCount = 4_500L,
            currentChapterProgress = 0.5f,
            currentProgressPercent = 0.2f,
            currentPage = 5,
            totalPages = 10,
            wordsPerMinute = 450f
        )

        // Chapter: 5/10 remaining -> 2250 words / 450 wpm = 5 min
        assertEquals(5, result.chapterMinutes)
        // Book: 80% of 45000 = 36000 words / 450 wpm = 80 min
        assertEquals(80, result.bookMinutes)
    }

    @Test
    fun estimateRemainingMinutes_returnsZeroWhenOnLastPageOrUnderOneMinute() {
        val result = ReaderStatusBarMath.estimateRemainingMinutes(
            bookWordCount = 10_000L,
            totalBytes = 10_000L,
            chapterByteOffsets = longArrayOf(0L, 2_000L, 10_000L),
            currentChapterIndex = 0,
            currentChapterCharCount = 2_000L,
            currentChapterProgress = 0.99f,
            currentProgressPercent = 0.99f,
            currentPage = 10,
            totalPages = 10,
            wordsPerMinute = 450f
        )

        assertEquals(0, result.chapterMinutes)
        assertEquals(0, result.bookMinutes)
    }

    @Test
    fun estimateRemainingMinutes_returnsNullWhenBookHasNoWordOrByteMetrics() {
        val result = ReaderStatusBarMath.estimateRemainingMinutes(
            bookWordCount = 0L,
            totalBytes = 1L,
            chapterByteOffsets = LongArray(0),
            currentChapterIndex = 0,
            currentChapterCharCount = 0L,
            currentChapterProgress = 0f,
            currentProgressPercent = 0f,
            currentPage = 1,
            totalPages = 0,
            wordsPerMinute = 450f
        )

        assertNull(result.chapterMinutes)
        assertNull(result.bookMinutes)
    }

    @Test
    fun estimateRemainingMinutes_omitsChapterMinutesForNonTextIllustrationChapter() {
        val result = ReaderStatusBarMath.estimateRemainingMinutes(
            bookWordCount = 156_109L,
            totalBytes = 159_692L,
            chapterByteOffsets = longArrayOf(0L, 780L, 2_632L, 159_692L),
            currentChapterIndex = 1,
            currentChapterCharCount = 0L,
            currentChapterProgress = 0f,
            currentProgressPercent = 780f / 159_692f,
            currentPage = 1,
            totalPages = 4,
            wordsPerMinute = 450f
        )

        assertNull(result.chapterMinutes)
        assertNotNull(result.bookMinutes)
    }

    @Test
    fun paceTracker_smoothlyAdaptsAndIgnoresOutliersAndBacktracks() {
        val tracker = ReaderStatusBarMath.ReadingPaceTracker(initialWordsPerMinute = 400f)
        val totalWords = 100_000L

        // Initial anchor
        assertEquals(400f, tracker.recordProgress(nowMs = 0L, totalWords = totalWords, progressPercent = 0.10f), 0.01f)

        // 1 minute elapsed, +0.006 progress = 600 words -> 600 wpm sample, EMA 0.75*400 + 0.25*600 = 450
        assertEquals(450f, tracker.recordProgress(nowMs = 60_000L, totalWords = totalWords, progressPercent = 0.106f), 0.01f)

        // Backward flip does not alter learned pace
        assertEquals(450f, tracker.recordProgress(nowMs = 90_000L, totalWords = totalWords, progressPercent = 0.100f), 0.01f)

        // Idle pause > 3 minutes re-anchors without altering pace
        assertEquals(450f, tracker.recordProgress(nowMs = 350_000L, totalWords = totalWords, progressPercent = 0.105f), 0.01f)

        // Instant huge jump (outlier > 1800 wpm) is ignored
        assertEquals(450f, tracker.recordProgress(nowMs = 355_000L, totalWords = totalWords, progressPercent = 0.25f), 0.01f)

        // Another realistic sample at 300 wpm after 60s -> EMA moves down smoothly
        val next = tracker.recordProgress(nowMs = 415_000L, totalWords = totalWords, progressPercent = 0.253f)
        assertTrue(next < 450f && next > 400f)
    }

    @Test
    fun calculateTodayCompletedDurationMs_slicesCrossMidnightSessions() {
        val zone = ZoneId.of("UTC")
        val today = LocalDate.of(2026, 11, 30)
        val todayStartMs = today.atStartOfDay(zone).toInstant().toEpochMilli()

        val sessions = listOf(
            // Yesterday 23:40 to Today 00:15 -> contributes 15 minutes to today
            ReadingSession(
                bookId = 1L,
                startedAt = todayStartMs - 20 * 60_000L,
                endedAt = todayStartMs + 15 * 60_000L,
                startChapterIndex = 0,
                endChapterIndex = 1
            ),
            // Today 10:00 to 10:30 -> contributes 30 minutes to today
            ReadingSession(
                bookId = 2L,
                startedAt = todayStartMs + 10 * 3_600_000L,
                endedAt = todayStartMs + 10 * 3_600_000L + 30 * 60_000L,
                startChapterIndex = 2,
                endChapterIndex = 4
            )
        )

        val totalMs = ReaderStatusBarMath.calculateTodayCompletedDurationMs(sessions, today, zone)
        assertEquals(45 * 60_000L, totalMs)
    }

    @Test
    fun readingTimerSnapshot_resolvesSessionAndCrossMidnightTodayDuration() {
        val zone = ZoneId.of("UTC")
        val day1 = LocalDate.of(2026, 11, 29)
        val day2 = LocalDate.of(2026, 11, 30)
        val day2StartMs = day2.atStartOfDay(zone).toInstant().toEpochMilli()

        val snapshot = ReadingTimerSnapshot(
            activeSessionStartedAtMs = day2StartMs - 10 * 60_000L, // Started 23:50 on day1
            pausedSessionDurationMs = 0L,
            todayCompletedDurationMs = 40 * 60_000L, // Completed on day1
            todayEpochDay = day1.toEpochDay()
        )

        // At 00:12 on day2:
        val nowMs = day2StartMs + 12 * 60_000L
        // Session spans 22 minutes continuously
        assertEquals(22 * 60_000L, snapshot.resolveSessionDurationMs(nowMs))
        // Today discards day1 completed duration and clips active session to 00:00 -> 12 minutes
        assertEquals(12 * 60_000L, snapshot.resolveTodayDurationMs(nowMs, zone))
    }
}
