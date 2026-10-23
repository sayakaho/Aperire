package com.dollchestra.aperire.domain.model.library

import com.dollchestra.aperire.data.db.entity.BookCategoryCrossRef
import com.dollchestra.aperire.domain.model.book.Book
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BookshelfCategoryTest {

    @Test
    fun builtInCategories_haveCorrectKeys() {
        assertEquals("all", BookshelfCategory.All.key)
        assertEquals("author", BookshelfCategory.Author.key)
        assertEquals("series", BookshelfCategory.Series.key)

        assertEquals(
            listOf(BookshelfCategory.All, BookshelfCategory.Author, BookshelfCategory.Series),
            BookshelfCategory.BUILT_IN
        )
    }

    @Test
    fun customCategory_prefixesKeyCorrectly() {
        val category = BookshelfCategory.Custom("科幻小说")
        assertEquals("科幻小说", category.name)
        assertEquals("custom:科幻小说", category.key)
    }

    @Test
    fun fromKey_resolvesStandardKeys() {
        assertEquals(BookshelfCategory.All, BookshelfCategory.fromKey("all"))
        assertEquals(BookshelfCategory.Author, BookshelfCategory.fromKey("author"))
        assertEquals(BookshelfCategory.Series, BookshelfCategory.fromKey("series"))
    }

    @Test
    fun fromKey_backwardCompatibleWithLegacyHardcodedStrings() {
        assertEquals(BookshelfCategory.All, BookshelfCategory.fromKey("ALL"))
        assertEquals(BookshelfCategory.Author, BookshelfCategory.fromKey("作者"))
        assertEquals(BookshelfCategory.Author, BookshelfCategory.fromKey("Author"))
        assertEquals(BookshelfCategory.Series, BookshelfCategory.fromKey("系列"))
        assertEquals(BookshelfCategory.Series, BookshelfCategory.fromKey("Series"))
    }

    @Test
    fun fromKey_resolvesCustomCategoriesWithOrWithoutPrefix() {
        val withPrefix = BookshelfCategory.fromKey("custom:悬疑推理")
        assertTrue(withPrefix is BookshelfCategory.Custom)
        assertEquals("悬疑推理", (withPrefix as BookshelfCategory.Custom).name)

        val withoutPrefix = BookshelfCategory.fromKey("轻小说")
        assertTrue(withoutPrefix is BookshelfCategory.Custom)
        assertEquals("轻小说", (withoutPrefix as BookshelfCategory.Custom).name)
    }

    @Test
    fun categoryFilteringLogic_matchesExpectedBooks() {
        val book1 = Book(id = 1L, title = "Book A", fileUri = "/a.txt", fileSize = 100, charset = "UTF-8", totalChapters = 1, author = "Author A", series = null)
        val book2 = Book(id = 2L, title = "Book B", fileUri = "/b.txt", fileSize = 200, charset = "UTF-8", totalChapters = 2, author = null, series = "Series B")
        val book3 = Book(id = 3L, title = "Book C", fileUri = "/c.txt", fileSize = 300, charset = "UTF-8", totalChapters = 3, author = "Author C", series = "Series C")
        val allBooks = listOf(book1, book2, book3)

        val authorBooks = allBooks.filter { !it.author.isNullOrBlank() }
        assertEquals(listOf(book1, book3), authorBooks)

        val seriesBooks = allBooks.filter { !it.series.isNullOrBlank() }
        assertEquals(listOf(book2, book3), seriesBooks)

        // Custom category cross-ref matching
        val categoryId = 10L
        val crossRefs = listOf(
            BookCategoryCrossRef(bookId = 1L, categoryId = categoryId),
            BookCategoryCrossRef(bookId = 3L, categoryId = categoryId)
        )
        val matchedIds = crossRefs.filter { it.categoryId == categoryId }.map { it.bookId }.toSet()
        val customCategoryBooks = allBooks.filter { it.id in matchedIds }
        assertEquals(listOf(book1, book3), customCategoryBooks)
    }
}
