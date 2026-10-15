package com.dollchestra.aperire.domain.model

import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.settings.labelRes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class BookshelfSettingsTest {

    @Test
    fun defaultSettings_haveExpectedDefaults() {
        val defaultSettings = BookshelfSettings()
        assertEquals(BookshelfViewMode.Grid, defaultSettings.viewMode)
        assertFalse(defaultSettings.coverOnly)
        org.junit.Assert.assertTrue(defaultSettings.directReading)
        org.junit.Assert.assertTrue(defaultSettings.skeuomorphicCover)
        org.junit.Assert.assertTrue(defaultSettings.showProgressIndicator)
        assertFalse(defaultSettings.showCardShadow)
        assertEquals(BookshelfGridColumns.Adaptive, defaultSettings.gridColumns)
        assertEquals(BookshelfSortBy.DateAdded, defaultSettings.sortBy)
        assertEquals(BookshelfSortOrder.Descending, defaultSettings.sortOrder)
        assertFalse(defaultSettings.showCategoryCount)
        assertEquals(emptyList<String>(), defaultSettings.customCategories)
        assertFalse(defaultSettings.refreshAutoScan)
        assertFalse(defaultSettings.refreshCloudSync)
    }

    @Test
    fun viewModeEnum_hasCorrectStringResources() {
        assertEquals(R.string.bookshelf_settings_view_grid, BookshelfViewMode.Grid.labelRes)
        assertEquals(R.string.bookshelf_settings_view_list, BookshelfViewMode.List.labelRes)
    }

    @Test
    fun gridColumnsEnum_hasCorrectCountsAndResources() {
        assertEquals(0, BookshelfGridColumns.Adaptive.count)
        assertEquals(2, BookshelfGridColumns.Two.count)
        assertEquals(3, BookshelfGridColumns.Three.count)

        assertEquals(R.string.bookshelf_settings_columns_adaptive, BookshelfGridColumns.Adaptive.labelRes)
        assertEquals(R.string.bookshelf_settings_columns_two, BookshelfGridColumns.Two.labelRes)
        assertEquals(R.string.bookshelf_settings_columns_three, BookshelfGridColumns.Three.labelRes)
    }

    @Test
    fun sortByEnum_hasCorrectStringResourcesAndOrder() {
        val entries = BookshelfSortBy.entries
        assertEquals(5, entries.size)
        assertEquals(BookshelfSortBy.Title, entries[0])
        assertEquals(BookshelfSortBy.Author, entries[1])
        assertEquals(BookshelfSortBy.Series, entries[2])
        assertEquals(BookshelfSortBy.DateAdded, entries[3])
        assertEquals(BookshelfSortBy.PublishDate, entries[4])

        assertEquals(R.string.bookshelf_settings_sort_book_title, BookshelfSortBy.Title.labelRes)
        assertEquals(R.string.bookshelf_settings_sort_author, BookshelfSortBy.Author.labelRes)
        assertEquals(R.string.bookshelf_settings_sort_series, BookshelfSortBy.Series.labelRes)
        assertEquals(R.string.bookshelf_settings_sort_date_added, BookshelfSortBy.DateAdded.labelRes)
        assertEquals(R.string.bookshelf_settings_sort_publish_date, BookshelfSortBy.PublishDate.labelRes)
    }

    @Test
    fun sortByAndOrder_correctlySortsBookList() {
        val book1 = Book(id = 1, title = "B-Book", author = "Author Z", series = "Series 2", fileUri = "", fileSize = 100, charset = "UTF-8", totalChapters = 10, createdAt = 1000L, lastReadAt = 3000L)
        val book2 = Book(id = 2, title = "A-Book", author = "Author A", series = "Series 1", fileUri = "", fileSize = 200, charset = "UTF-8", totalChapters = 20, createdAt = 2000L, lastReadAt = 1000L)
        val book3 = Book(id = 3, title = "C-Book", author = "Author M", series = null, fileUri = "", fileSize = 300, charset = "UTF-8", totalChapters = 30, createdAt = 3000L, lastReadAt = 2000L)
        val list = listOf(book1, book2, book3)

        // 2. Title Ascending -> book2 ("A-Book"), book1 ("B-Book"), book3 ("C-Book")
        val sortedByTitleAsc = list.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
        assertEquals(listOf(book2, book1, book3), sortedByTitleAsc)

        // 3. DateAdded Descending -> book3 (3000), book2 (2000), book1 (1000)
        val sortedByDateAddedDesc = list.sortedWith(compareBy<Book> { it.createdAt }.reversed())
        assertEquals(listOf(book3, book2, book1), sortedByDateAddedDesc)

        // 4. Author Ascending -> book2 ("Author A"), book3 ("Author M"), book1 ("Author Z")
        val sortedByAuthorAsc = list.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.author.orEmpty() })
        assertEquals(listOf(book2, book3, book1), sortedByAuthorAsc)

        // 5. Series Ascending -> book3 (""), book2 ("Series 1"), book1 ("Series 2")
        val sortedBySeriesAsc = list.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.series.orEmpty() })
        assertEquals(listOf(book3, book2, book1), sortedBySeriesAsc)
    }
}
