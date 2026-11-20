package com.dollchestra.aperire.domain.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReadingJumpHistoryTest {

    private fun anchor(
        chapterIndex: Int,
        charOffset: Int = 0,
        chapterProgress: Float = 0f
    ) = ReadingAnchor(
        chapterIndex = chapterIndex,
        chapterTitle = "Chapter ${chapterIndex + 1}",
        charOffset = charOffset,
        chapterProgress = chapterProgress,
        progressPercent = chapterProgress
    )

    @Test
    fun pushAndPopFollowsLifoOrder() {
        var history = emptyList<ReadingAnchor>()
        val first = anchor(1, charOffset = 5, chapterProgress = 0.2f)
        val second = anchor(4, charOffset = 12, chapterProgress = 0.6f)

        history = ReadingJumpHistory.push(history, first)
        history = ReadingJumpHistory.push(history, second)

        val (popped1, after1) = ReadingJumpHistory.pop(history)
        assertEquals(second, popped1)
        val (popped2, after2) = ReadingJumpHistory.pop(after1)
        assertEquals(first, popped2)
        val (popped3, after3) = ReadingJumpHistory.pop(after2)
        assertNull(popped3)
        assertEquals(emptyList<ReadingAnchor>(), after3)
    }

    @Test
    fun pushSkipsNearbyDuplicateOnTop() {
        val base = anchor(2, charOffset = 10, chapterProgress = 0.40f)
        val nearby = anchor(2, charOffset = 11, chapterProgress = 0.41f)
        val distant = anchor(2, charOffset = 30, chapterProgress = 0.80f)

        var history = ReadingJumpHistory.push(emptyList(), base)
        history = ReadingJumpHistory.push(history, nearby)
        assertEquals(1, history.size)

        history = ReadingJumpHistory.push(history, distant)
        assertEquals(2, history.size)
        assertEquals(distant, history.last())
    }

    @Test
    fun pushTrimsOldestEntriesBeyondMaxSize() {
        var history = emptyList<ReadingAnchor>()
        for (i in 0 until 25) {
            history = ReadingJumpHistory.push(history, anchor(i))
        }

        assertEquals(ReadingJumpHistory.MAX_HISTORY_SIZE, history.size)
        assertEquals(5, history.first().chapterIndex)
        assertEquals(24, history.last().chapterIndex)
    }
}
