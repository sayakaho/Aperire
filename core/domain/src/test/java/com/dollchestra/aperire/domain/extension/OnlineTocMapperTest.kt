package com.dollchestra.aperire.domain.extension

import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.ReadingProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineTocMapperTest {

    @Test
    fun remapPositions_tracksInsertedReorderedAndDeletedChaptersWhilePreservingCalibratedChars() {
        val initialToc = listOf(
            RemoteTocNode(id = "ep-1", title = "第一話"),
            RemoteTocNode(id = "ep-2", title = "第二話"),
            RemoteTocNode(id = "ep-3", title = "第三話"),
        )
        val initialBuilt = OnlineTocMapper.buildChaptersAndToc(
            bookId = 42L,
            tocNodes = initialToc,
            preservedCharCountsByRemoteId = mapOf("ep-2" to 4_200L),
        )
        assertEquals(4_200L, initialBuilt.chapters[1].charCount)

        val oldProgress = ReadingProgress(
            bookId = 42L,
            resumeChapterIndex = 1,
            resumeCharOffset = 500,
            resumeChapterProgress = 0.5f,
            resumeProgressPercent = 0.4f,
            readChapterIndex = 2,
            readCharOffset = 100,
            readChapterProgress = 0.2f,
            readProgressPercent = 0.8f,
        )
        val oldBookmarks = listOf(
            Bookmark(id = 1L, bookId = 42L, chapterIndex = 1, charOffset = 200, title = "B1", chapterTitle = "第二話"),
            Bookmark(id = 2L, bookId = 42L, chapterIndex = 2, charOffset = 50, title = "B2", chapterTitle = "第三話"),
        )

        val updatedToc = listOf(
            RemoteTocNode(id = "ep-0", title = "序章", groupTitle = "第一部"),
            RemoteTocNode(id = "ep-1", title = "第一話", groupTitle = "第一部"),
            RemoteTocNode(id = "ep-2", title = "第二話（改稿）", groupTitle = "第一部"),
        )

        val remapped = OnlineTocMapper.remapPositions(
            bookId = 42L,
            oldChapters = initialBuilt.chapters,
            newTocNodes = updatedToc,
            oldProgress = oldProgress,
            oldBookmarks = oldBookmarks,
        )

        assertTrue(remapped.progressChanged)
        assertTrue(remapped.bookmarksChanged)
        assertEquals(4_200L, remapped.built.chapters[2].charCount)
        assertEquals(2, remapped.remappedProgress!!.resumeChapterIndex)
        assertEquals(2, remapped.remappedProgress!!.readChapterIndex)
        assertEquals(2, remapped.remappedBookmarks[0].chapterIndex)
        assertEquals("第二話（改稿）", remapped.remappedBookmarks[0].chapterTitle)
        assertEquals(2, remapped.remappedBookmarks[1].chapterIndex)
        assertEquals(1, remapped.built.tocTree.size)
        assertEquals("第一部", remapped.built.tocTree[0].title)
        assertEquals(3, remapped.built.tocTree[0].children.size)
    }
}
