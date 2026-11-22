package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.extractOriginalDirectoryName
import com.dollchestra.aperire.ui.components.labelRes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookshelfTest {

    @Test
    fun builtInCategories_haveCorrectKeys() {
        assertEquals("all", BookshelfCategory.All.key)

        assertEquals(
            listOf(BookshelfCategory.All),
            BookshelfCategory.BUILT_IN
        )
    }

    @Test
    fun customCategory_usesStableIdKey() {
        val category = BookshelfCategory.Custom(id = 42L, name = "科幻小说")
        assertEquals(42L, category.id)
        assertEquals("科幻小说", category.name)
        assertEquals("custom:42", category.key)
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

        val categoryId = 10L
        val categoryBookMap = mapOf(categoryId to setOf(1L, 3L))
        val matchedIds = categoryBookMap[categoryId].orEmpty()
        val customCategoryBooks = allBooks.filter { it.id in matchedIds }
        assertEquals(listOf(book1, book3), customCategoryBooks)
    }

    @Test
    fun defaultSettings_haveExpectedDefaults() {
        val defaultSettings = BookshelfSettings()
        assertEquals(BookshelfViewMode.Grid, defaultSettings.viewMode)
        assertEquals(BookshelfGroupBy.None, defaultSettings.groupBy)
        assertFalse(defaultSettings.coverOnly)
        assertTrue(defaultSettings.directReading)
        assertTrue(defaultSettings.skeuomorphicCover)
        assertTrue(defaultSettings.showProgressIndicator)
        assertFalse(defaultSettings.showCardShadow)
        assertEquals(0, defaultSettings.gridColumns)
        assertFalse(defaultSettings.twoLineTitle)
        assertEquals(BookshelfSortBy.DateAdded, defaultSettings.sortBy)
        assertEquals(BookshelfSortOrder.Descending, defaultSettings.sortOrder)
        assertFalse(defaultSettings.showCategoryCount)
        assertFalse(defaultSettings.refreshAutoScan)
        assertFalse(defaultSettings.refreshCloudSync)
    }

    @Test
    fun groupByEnum_hasCorrectStringResources() {
        assertEquals(R.string.bookshelf_group_by_none, BookshelfGroupBy.None.labelRes)
        assertEquals(R.string.bookshelf_group_by_author, BookshelfGroupBy.Author.labelRes)
        assertEquals(R.string.bookshelf_group_by_series, BookshelfGroupBy.Series.labelRes)
        assertEquals(R.string.bookshelf_group_by_directory, BookshelfGroupBy.Directory.labelRes)
    }

    @Test
    fun extractOriginalDirectoryName_resolvesCorrectDirectoryOrNull() {
        val treeBook = Book(
            title = "Tree Book",
            sourceUri = "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2FNovel%2FVol1%2Fbook.epub",
            fileUri = "file:///data/user/0/com.dollchestra.aperire/files/books/uuid.epub",
            fileSize = 100,
            charset = "UTF-8",
            totalChapters = 1
        )
        assertEquals("Vol1", treeBook.extractOriginalDirectoryName())

        val downloadBook = Book(
            title = "Download Book",
            sourceUri = "content://com.android.externalstorage.documents/document/primary%3ADownload%2Fbook.epub",
            fileUri = "",
            fileSize = 100,
            charset = "UTF-8",
            totalChapters = 1
        )
        assertEquals("Download", downloadBook.extractOriginalDirectoryName())

        val fileBook = Book(
            title = "File Book",
            sourceUri = null,
            fileUri = "file:///storage/emulated/0/Books/MyLibrary/book.epub",
            fileSize = 100,
            charset = "UTF-8",
            totalChapters = 1
        )
        assertEquals("MyLibrary", fileBook.extractOriginalDirectoryName())

        val rootBook = Book(
            title = "Root Book",
            sourceUri = "primary%3Abook.epub",
            fileUri = "",
            fileSize = 100,
            charset = "UTF-8",
            totalChapters = 1
        )
        assertEquals(null, rootBook.extractOriginalDirectoryName())

        val cjkTreeBook = Book(
            title = "CJK Book",
            sourceUri = "content://com.android.externalstorage.documents/tree/primary%3A%E7%94%B5%E5%AD%90%E4%B9%A6/document/primary%3A%E7%94%B5%E5%AD%90%E4%B9%A6%2F%E8%BD%BB%E5%B0%8F%E8%AF%B4%20%282026%29%2Fbook.epub",
            fileUri = "",
            fileSize = 100,
            charset = "UTF-8",
            totalChapters = 1
        )
        assertEquals("轻小说 (2026)", cjkTreeBook.extractOriginalDirectoryName())

        val japaneseSpecialBook = Book(
            title = "JP Special Book",
            sourceUri = "content://com.android.externalstorage.documents/document/primary%3A%E6%9C%AC%2FRe%3A%E3%82%BC%E3%83%AD%2BC%2B%2B%2Fvol1.epub",
            fileUri = "",
            fileSize = 100,
            charset = "UTF-8",
            totalChapters = 1
        )
        assertEquals("Re:ゼロ+C++", japaneseSpecialBook.extractOriginalDirectoryName())

        val rawDownloadsBook = Book(
            title = "Raw Download Book",
            sourceUri = "content://com.android.providers.downloads.documents/document/raw%3A%2Fstorage%2Femulated%2F0%2FDownload%2F%E7%A7%91%E5%B9%BB%2Fbook.epub",
            fileUri = "",
            fileSize = 100,
            charset = "UTF-8",
            totalChapters = 1
        )
        assertEquals("科幻", rawDownloadsBook.extractOriginalDirectoryName())

        val fileColonAndPercentBook = Book(
            title = "Colon Percent Book",
            sourceUri = null,
            fileUri = "file:///storage/emulated/0/document/Re:Zero 100%/book.epub",
            fileSize = 100,
            charset = "UTF-8",
            totalChapters = 1
        )
        assertEquals("Re:Zero 100%", fileColonAndPercentBook.extractOriginalDirectoryName())

        val fileDocumentFolderBook = Book(
            title = "Document Folder Book",
            sourceUri = null,
            fileUri = "file:///storage/emulated/0/document/book.epub",
            fileSize = 100,
            charset = "UTF-8",
            totalChapters = 1
        )
        assertEquals("document", fileDocumentFolderBook.extractOriginalDirectoryName())
    }

    @Test
    fun viewModeEnum_hasCorrectStringResources() {
        assertEquals(R.string.bookshelf_settings_view_grid, BookshelfViewMode.Grid.labelRes)
        assertEquals(R.string.bookshelf_settings_view_list, BookshelfViewMode.List.labelRes)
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

        val sortedByTitleAsc = list.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
        assertEquals(listOf(book2, book1, book3), sortedByTitleAsc)

        val sortedByDateAddedDesc = list.sortedWith(compareBy<Book> { it.createdAt }.reversed())
        assertEquals(listOf(book3, book2, book1), sortedByDateAddedDesc)

        val sortedByAuthorAsc = list.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.author.orEmpty() })
        assertEquals(listOf(book2, book3, book1), sortedByAuthorAsc)

        val sortedBySeriesAsc = list.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.series.orEmpty() })
        assertEquals(listOf(book3, book2, book1), sortedBySeriesAsc)
    }

    @Test
    fun matchesBookshelfQuery_matchesTitleAuthorSeriesDirectoryAndMultiTerms() {
        val book = Book(
            id = 1L,
            title = "三体 II：黑暗森林",
            originalTitle = "The Dark Forest",
            subtitle = "地球往事三部曲",
            author = "刘慈欣",
            series = "地球往事",
            originalFileName = "santi_02.epub",
            sourceUri = "content://com.android.externalstorage.documents/document/primary%3ABooks%2FSciFi%2Fsanti_02.epub",
            fileUri = "",
            fileSize = 100,
            charset = "UTF-8",
            totalChapters = 10
        )

        assertTrue(book.matchesBookshelfQuery(""))
        assertTrue(book.matchesBookshelfQuery("   "))
        assertTrue(book.matchesBookshelfQuery("黑暗森林"))
        assertTrue(book.matchesBookshelfQuery("刘慈欣"))
        assertTrue(book.matchesBookshelfQuery("地球往事"))
        assertTrue(book.matchesBookshelfQuery("dark forest"))
        assertTrue(book.matchesBookshelfQuery("santi_02"))
        assertTrue(book.matchesBookshelfQuery("scifi"))
        assertTrue(book.matchesBookshelfQuery("刘慈欣   黑暗森林"))
        assertTrue(book.matchesBookshelfQuery("地球往事 scifi"))
        assertFalse(book.matchesBookshelfQuery("刘慈欣 流浪地球"))
        assertFalse(book.matchesBookshelfQuery("东野圭吾"))
    }
}
