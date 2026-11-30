package com.dollchestra.aperire.ui.reader

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.CoverProbeState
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
        assertEquals(BookContentState.Loading, state.contentState)
        assertEquals(0, state.currentChapterIndex)
        assertEquals(ReaderNavigationPhase.Idle(0), state.navigationPhase)
        assertEquals(0L, state.seekRequestId)
        assertTrue(state.chapters.isEmpty())
        assertEquals(0, state.chapterByteOffsets.size)
        assertEquals(1L, state.totalBytes)
    }

    @Test
    fun testNavigationPhaseDerivesSeekRequestIdAndEquality() {
        val idle = ReaderUiState(navigationPhase = ReaderNavigationPhase.Idle(2))
        assertEquals(0L, idle.seekRequestId)

        val seeking = ReaderUiState(
            navigationPhase = ReaderNavigationPhase.Seeking(
                confirmedChapterIndex = 2,
                targetChapterIndex = 5,
                epoch = 42L,
                isResync = false
            )
        )
        assertEquals(42L, seeking.seekRequestId)

        val resyncSeeking = seeking.copy(
            navigationPhase = ReaderNavigationPhase.Seeking(
                confirmedChapterIndex = 2,
                targetChapterIndex = 2,
                epoch = 42L,
                isResync = true
            )
        )
        assertNotEquals(seeking, resyncSeeking)
        assertNotEquals(seeking.hashCode(), resyncSeeking.hashCode())
    }

    @Test
    fun testPageProgressCopyAndEquality() {
        val state1 = ReaderUiState(
            currentPage = 5,
            totalPages = 20,
            contentState = BookContentState.Ready
        )
        val state2 = state1.copy(currentPage = 6)

        assertNotEquals(state1, state2)
        assertEquals(6, state2.currentPage)
        assertEquals(20, state2.totalPages)
        assertEquals(BookContentState.Ready, state2.contentState)

        val state3 = state2.copy(currentPage = 5)
        assertEquals(state1, state3)
        assertEquals(state1.hashCode(), state3.hashCode())
    }

    @Test
    fun testBookContentStateEqualityAndHashCode() {
        val loading = ReaderUiState(contentState = BookContentState.Loading)
        val ready = ReaderUiState(contentState = BookContentState.Ready)
        val empty = ReaderUiState(contentState = BookContentState.Empty)
        val notFound = ReaderUiState(contentState = BookContentState.Error(BookContentErrorReason.NotFound))
        val loadFailedA = ReaderUiState(contentState = BookContentState.Error(BookContentErrorReason.LoadFailed("io")))
        val loadFailedA2 = ReaderUiState(contentState = BookContentState.Error(BookContentErrorReason.LoadFailed("io")))
        val loadFailedB = ReaderUiState(contentState = BookContentState.Error(BookContentErrorReason.LoadFailed("corrupt")))

        assertNotEquals(loading, ready)
        assertNotEquals(ready, empty)
        assertNotEquals(empty, notFound)
        assertNotEquals(notFound, loadFailedA)
        assertNotEquals(loadFailedA, loadFailedB)
        assertEquals(loadFailedA, loadFailedA2)
        assertEquals(loadFailedA.hashCode(), loadFailedA2.hashCode())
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

    @Test
    fun testIsChapterCoverAndIsCurrentChapterCoverSingleTruthContract() {
        val nonCoverChapters = listOf(
            Chapter(bookId = 1L, index = 0, title = "第一章 初遇", resourcePath = "chapter_0.html"),
            Chapter(bookId = 1L, index = 1, title = "第二章 重逢", resourcePath = "chapter_1.html")
        )
        assertFalse(nonCoverChapters[0].isCover)

        // 1. book == null 时恒为 false
        assertFalse(ReaderUiState(chapters = nonCoverChapters, currentChapterIndex = 0).isCurrentChapterCover)

        // 2. TXT / 非标 EPUB：ch0.isCover == false 但存在 book.coverPath 时，第 0 章判定为封面，第 1+ 章非封面
        val txtBookWithCover = Book(
            id = 1L,
            title = "测试小说",
            totalChapters = nonCoverChapters.size,
            coverPath = "covers/book.jpg",
            coverProbeState = CoverProbeState.READY,
            source = BookSource(
                bookId = 1L,
                localFileUri = "/sandbox/book.txt",
                fileSize = 2048L,
                format = "txt",
                charset = "UTF-8"
            )
        )
        val txtCoverState = ReaderUiState(
            book = txtBookWithCover,
            chapters = nonCoverChapters,
            currentChapterIndex = 0
        )
        assertTrue(txtCoverState.isChapterCover(0))
        assertTrue(txtCoverState.isCurrentChapterCover)
        assertFalse(txtCoverState.isChapterCover(1))
        assertFalse(txtCoverState.copy(currentChapterIndex = 1).isCurrentChapterCover)

        // 3. 无封面 TXT：book.coverPath == null 且 ch0.isCover == false 时恒为 false
        val txtBookWithoutCover = txtBookWithCover.copy(
            coverPath = null,
            coverProbeState = CoverProbeState.MISSING
        )
        val plainState = txtCoverState.copy(book = txtBookWithoutCover)
        assertFalse(plainState.isChapterCover(0))
        assertFalse(plainState.isCurrentChapterCover)

        // 4. 语义封面章节（ch0.isCover == true）即使 coverPath 为 null 仍判定为封面
        val semanticCoverChapters = listOf(
            Chapter(bookId = 2L, index = 0, title = "封面", resourcePath = "cover.xhtml"),
            Chapter(bookId = 2L, index = 1, title = "正文", resourcePath = "ch1.xhtml")
        )
        val epubSemanticCoverState = ReaderUiState(
            book = txtBookWithoutCover.copy(
                id = 2L,
                source = txtBookWithoutCover.source?.copy(bookId = 2L, format = "epub")
            ),
            chapters = semanticCoverChapters,
            currentChapterIndex = 0
        )
        assertTrue(epubSemanticCoverState.isChapterCover(0))
        assertTrue(epubSemanticCoverState.isCurrentChapterCover)
        assertFalse(epubSemanticCoverState.isChapterCover(1))

        // 5. 空章节集合即使存在 coverPath 也不可判定为封面章节
        val emptyChaptersWithCover = ReaderUiState(
            book = txtBookWithCover,
            chapters = emptyList(),
            currentChapterIndex = 0,
            contentState = BookContentState.Empty
        )
        assertFalse(emptyChaptersWithCover.isChapterCover(0))
        assertFalse(emptyChaptersWithCover.isCurrentChapterCover)
    }
}
