package com.dollchestra.aperire.ui.components.book

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.BookGroup
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BookCardStateTest {

    private fun sampleBook(id: Long, uuid: String) = Book(
        id = id,
        bookUuid = uuid,
        title = "Book $id",
    )

    @Test
    fun `BookGroupOverlayState returns Empty singleton when group has no uploads or updates`() {
        val group = BookGroup(
            key = "author:a",
            name = "Author A",
            type = BookshelfGroupBy.Author,
            books = listOf(sampleBook(1L, "u1"), sampleBook(2L, "u2")),
        )

        val resolvedEmpty = BookGroupOverlayState.resolve(
            group = group,
            uploadingBookProgressMap = emptyMap(),
            unreadUpdateBookUuids = emptySet(),
            includePerBookDetails = true,
        )
        assertSame(BookGroupOverlayState.Empty, resolvedEmpty)

        val resolvedUnrelated = BookGroupOverlayState.resolve(
            group = group,
            uploadingBookProgressMap = mapOf(99L to 0.5f),
            unreadUpdateBookUuids = setOf("u99"),
            includePerBookDetails = true,
        )
        assertSame(BookGroupOverlayState.Empty, resolvedUnrelated)
    }

    @Test
    fun `BookGroupOverlayState scopes maps in list mode and skips per-book maps in grid mode`() {
        val group = BookGroup(
            key = "series:s",
            name = "Series S",
            type = BookshelfGroupBy.Series,
            books = listOf(sampleBook(1L, "u1"), sampleBook(2L, "u2")),
        )
        val uploads = mapOf(1L to 0.4f, 99L to 0.8f)
        val updates = setOf("u2", "u99")

        val gridState = BookGroupOverlayState.resolve(
            group = group,
            uploadingBookProgressMap = uploads,
            unreadUpdateBookUuids = updates,
            includePerBookDetails = false,
        )
        assertTrue(gridState.hasRemoteUpdate)
        assertTrue(gridState.uploadingBookProgressMap.isEmpty())
        assertTrue(gridState.unreadUpdateBookUuids.isEmpty())

        val listState = BookGroupOverlayState.resolve(
            group = group,
            uploadingBookProgressMap = uploads,
            unreadUpdateBookUuids = updates,
            includePerBookDetails = true,
        )
        assertTrue(listState.hasRemoteUpdate)
        assertEquals(mapOf(1L to 0.4f), listState.uploadingBookProgressMap)
        assertEquals(setOf("u2"), listState.unreadUpdateBookUuids)

        val gridNoUpdate = BookGroupOverlayState.resolve(
            group = group,
            uploadingBookProgressMap = uploads,
            unreadUpdateBookUuids = setOf("u99"),
            includePerBookDetails = false,
        )
        assertSame(BookGroupOverlayState.Empty, gridNoUpdate)
        assertFalse(gridNoUpdate.hasRemoteUpdate)
    }
}
