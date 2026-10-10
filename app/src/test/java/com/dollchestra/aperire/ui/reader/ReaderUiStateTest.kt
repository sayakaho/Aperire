package com.dollchestra.aperire.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderUiStateTest {

    @Test
    fun testDefaultStateValues() {
        val state = ReaderUiState()
        assertEquals(1, state.currentPage)
        assertEquals(0, state.totalPages)
        assertTrue(state.isLoading)
        assertEquals(0, state.currentChapterIndex)
        assertEquals(0L, state.seekRequestId)
        assertTrue(state.chapters.isEmpty())
        assertEquals(0, state.chapterByteOffsets.size)
        assertEquals(1L, state.totalBytes)
    }

    @Test
    fun testPageProgressCopyAndEquality() {
        val state1 = ReaderUiState(
            currentPage = 5,
            totalPages = 20,
            isLoading = false
        )
        val state2 = state1.copy(currentPage = 6)

        assertNotEquals(state1, state2)
        assertEquals(6, state2.currentPage)
        assertEquals(20, state2.totalPages)
        assertFalse(state2.isLoading)

        val state3 = state2.copy(currentPage = 5)
        assertEquals(state1, state3)
        assertEquals(state1.hashCode(), state3.hashCode())
    }

    @Test
    fun testByteArrayEqualityInState() {
        val offsets1 = longArrayOf(0L, 500L, 1000L)
        val offsets2 = longArrayOf(0L, 500L, 1000L)
        val state1 = ReaderUiState(chapterByteOffsets = offsets1)
        val state2 = ReaderUiState(chapterByteOffsets = offsets2)

        assertEquals(state1, state2)
        assertEquals(state1.hashCode(), state2.hashCode())

        val stateDifferent = ReaderUiState(chapterByteOffsets = longArrayOf(0L, 600L, 1000L))
        assertNotEquals(state1, stateDifferent)
    }
}
