package com.dollchestra.aperire.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContinuousReadingTrackerTest {

    private val minMs = ContinuousReadingTracker.DEFAULT_MIN_CONTINUOUS_MS

    @Test
    fun `no commit before continuous window elapses`() {
        val tracker = ContinuousReadingTracker()
        tracker.restartContinuousWindow(now = 0L)

        assertFalse(tracker.tryCommit(minMs - 1, 1, 100, 0.5f, 0.2f))
        assertEquals(0, tracker.readChapterIndex)
        assertEquals(0f, tracker.readProgressPercent, 0.0001f)
    }

    @Test
    fun `commit after continuous window elapses`() {
        val tracker = ContinuousReadingTracker()
        tracker.restartContinuousWindow(now = 0L)

        assertTrue(tracker.tryCommit(minMs, 1, 100, 0.5f, 0.2f))
        assertEquals(1, tracker.readChapterIndex)
        assertEquals(100, tracker.readCharOffset)
        assertEquals(0.5f, tracker.readChapterProgress, 0.0001f)
        assertEquals(0.2f, tracker.readProgressPercent, 0.0001f)
    }

    @Test
    fun `jump resets continuous window so landing does not commit`() {
        val tracker = ContinuousReadingTracker()
        tracker.restartContinuousWindow(now = 0L)
        assertTrue(tracker.tryCommit(minMs, 1, 100, 0.5f, 0.2f))

        // 目录跳到第 200 章，连续阅读计时清零
        tracker.restartContinuousWindow(now = minMs)
        assertFalse(tracker.tryCommit(minMs + 1_000, 200, 0, 0f, 0.9f))
        assertEquals(1, tracker.readChapterIndex)

        // 在跳转点持续阅读达标后才推进
        assertTrue(tracker.tryCommit(minMs * 2, 200, 500, 0.1f, 0.9f))
        assertEquals(200, tracker.readChapterIndex)
    }

    @Test
    fun `jumping then leaving before window never commits`() {
        val tracker = ContinuousReadingTracker()
        tracker.restartContinuousWindow(now = 0L)
        assertTrue(tracker.tryCommit(minMs, 1, 100, 0.5f, 0.2f))

        tracker.restartContinuousWindow(now = minMs)
        tracker.restartContinuousWindow(now = minMs + 5_000, active = false)

        assertFalse(tracker.tryCommit(minMs + 20_000, 200, 0, 0f, 0.9f))
        assertEquals(1, tracker.readChapterIndex)
    }

    @Test
    fun `backward reading never regresses read position`() {
        val tracker = ContinuousReadingTracker()
        tracker.restartContinuousWindow(now = 0L)
        assertTrue(tracker.tryCommit(minMs, 5, 300, 0.6f, 0.5f))

        assertFalse(tracker.tryCommit(minMs + 1_000, 2, 50, 0.1f, 0.2f))
        assertEquals(5, tracker.readChapterIndex)
        assertEquals(0.5f, tracker.readProgressPercent, 0.0001f)
    }

    @Test
    fun `restore keeps persisted read position as baseline`() {
        val tracker = ContinuousReadingTracker()
        tracker.restore(chapterIndex = 12, charOffset = 800, chapterProgress = 0.4f, progressPercent = 0.35f)
        tracker.restartContinuousWindow(now = 0L)

        assertFalse(tracker.tryCommit(minMs, 3, 10, 0.05f, 0.1f))
        assertEquals(12, tracker.readChapterIndex)
        assertEquals(0.35f, tracker.readProgressPercent, 0.0001f)

        assertTrue(tracker.tryCommit(minMs, 13, 20, 0.1f, 0.4f))
        assertEquals(13, tracker.readChapterIndex)
    }
}
