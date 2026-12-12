package com.dollchestra.aperire.domain.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReadingJumpHistoryTest {

    private fun anchor(
        chapterIndex: Int,
        charOffset: Int = 0,
        chapterProgress: Float = 0f,
        snippet: String = "Snippet $chapterIndex",
        lastVisitedAtMs: Long = 0L
    ) = ReadingAnchor(
        chapterIndex = chapterIndex,
        chapterTitle = "Chapter ${chapterIndex + 1}",
        charOffset = charOffset,
        chapterProgress = chapterProgress,
        progressPercent = chapterProgress,
        snippet = snippet,
        lastVisitedAtMs = lastVisitedAtMs
    )

    @Test
    fun recordKeepsNewestFirstAndSelectSwapsBidirectionally() {
        val t0 = 1_000L
        val first = anchor(1, charOffset = 5, chapterProgress = 0.2f, snippet = "First text")
        val second = anchor(4, charOffset = 12, chapterProgress = 0.6f, snippet = "Second text")
        val current = anchor(7, charOffset = 20, chapterProgress = 0.8f, snippet = "Current text")

        var history = ReadingJumpHistory.record(emptyList(), first, nowMs = t0)
        history = ReadingJumpHistory.record(history, second, nowMs = t0 + 10_000L)

        assertEquals(listOf(4, 1), history.map { it.chapterIndex })

        val (selected, afterSelect) = ReadingJumpHistory.select(
            history = history,
            targetIndex = 1,
            currentAnchor = current,
            nowMs = t0 + 20_000L
        )
        assertEquals(1, selected?.chapterIndex)
        assertEquals(listOf(7, 4), afterSelect.map { it.chapterIndex })
        assertEquals(t0 + 20_000L, afterSelect.first().lastVisitedAtMs)
    }

    @Test
    fun recordDeduplicatesEquivalentLocationsAndRefreshesRecency() {
        val base = anchor(2, charOffset = 10, chapterProgress = 0.40f, snippet = "Old")
        val other = anchor(5, charOffset = 1, chapterProgress = 0.10f, snippet = "Other")
        val nearby = anchor(2, charOffset = 11, chapterProgress = 0.41f, snippet = "Refreshed")

        var history = ReadingJumpHistory.record(emptyList(), base, nowMs = 1_000L)
        history = ReadingJumpHistory.record(history, other, nowMs = 2_000L)
        history = ReadingJumpHistory.record(history, nearby, nowMs = 3_000L)

        assertEquals(2, history.size)
        assertEquals(listOf(2, 5), history.map { it.chapterIndex })
        assertEquals("Refreshed", history.first().snippet)
        assertEquals(3_000L, history.first().lastVisitedAtMs)
    }

    @Test
    fun pruneExpiredDropsNodesOlderThanTtlAndComputesNextDelay() {
        val ttl = ReadingJumpHistory.DEFAULT_NODE_TTL_MS
        var history = ReadingJumpHistory.record(emptyList(), anchor(1), nowMs = 10_000L)
        history = ReadingJumpHistory.record(history, anchor(2), nowMs = 100_000L)

        assertEquals(210_000L, ReadingJumpHistory.nextExpirationDelayMs(history, nowMs = 100_000L))

        val afterFirstExpires = ReadingJumpHistory.pruneExpired(history, nowMs = 10_000L + ttl)
        assertEquals(listOf(2), afterFirstExpires.map { it.chapterIndex })

        val afterAllExpire = ReadingJumpHistory.pruneExpired(history, nowMs = 100_000L + ttl)
        assertEquals(emptyList<ReadingAnchor>(), afterAllExpire)
        assertNull(ReadingJumpHistory.nextExpirationDelayMs(afterAllExpire, nowMs = 100_000L + ttl))
    }

    @Test
    fun recordTrimsOldestEntriesBeyondMaxSize() {
        var history = emptyList<ReadingAnchor>()
        for (i in 0 until 20) {
            history = ReadingJumpHistory.record(history, anchor(i), nowMs = 1_000L + i)
        }

        assertEquals(ReadingJumpHistory.MAX_HISTORY_SIZE, history.size)
        assertEquals(19, history.first().chapterIndex)
        assertEquals(20 - ReadingJumpHistory.MAX_HISTORY_SIZE, history.last().chapterIndex)
    }
}
