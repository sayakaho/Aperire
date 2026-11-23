package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.ReadingProgress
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

    @Test
    fun matchesBookshelfQuery_coversExtendedMetadataAndNfkcNormalization() {
        val book = Book(
            id = 10L,
            title = "Re：从零开始的异世界生活 01",
            author = "长月达平",
            translator = "黄薇嫔",
            illustrator = "大冢真一郎",
            publisher = "角川文库",
            subjects = "轻小说, 奇幻",
            isbn = "978-7-5356-0000-1",
            format = BookFormat.EPUB.extension,
            originalFileName = "rezero_01.epub",
            fileUri = "",
            fileSize = 100,
            charset = "UTF-8",
            totalChapters = 10
        )

        assertTrue(book.matchesBookshelfQuery("大冢真一郎"))
        assertTrue(book.matchesBookshelfQuery("黄薇嫔"))
        assertTrue(book.matchesBookshelfQuery("角川"))
        assertTrue(book.matchesBookshelfQuery("奇幻"))
        assertTrue(book.matchesBookshelfQuery("978-7-5356"))
        assertTrue(book.matchesBookshelfQuery("EPUB"))
        // 全角空格、全角字母数字与全角冒号经 NFKC 归一化后仍可命中
        assertTrue(book.matchesBookshelfQuery("Ｒｅ:从零\u3000０１"))
    }

    @Test
    fun bookshelfSearchScore_ranksTitleMatchesAboveAuthorAndMetadataMatches() {
        val exactTitle = Book(id = 1L, title = "三体", fileUri = "", fileSize = 100, charset = "UTF-8", totalChapters = 1)
        val prefixTitle = Book(id = 2L, title = "三体 II：黑暗森林", fileUri = "", fileSize = 100, charset = "UTF-8", totalChapters = 1)
        val containsTitle = Book(id = 3L, title = "走进三体世界", fileUri = "", fileSize = 100, charset = "UTF-8", totalChapters = 1)
        val seriesOnly = Book(id = 4L, title = "球状闪电", series = "三体前传", fileUri = "", fileSize = 100, charset = "UTF-8", totalChapters = 1)
        val fileOnly = Book(id = 5L, title = "未命名", originalFileName = "三体合集.epub", fileUri = "", fileSize = 100, charset = "UTF-8", totalChapters = 1)

        val scores = listOf(exactTitle, prefixTitle, containsTitle, seriesOnly, fileOnly)
            .map { it.bookshelfSearchScore("三体") }

        assertTrue(scores[0] > scores[1])
        assertTrue(scores[1] > scores[2])
        assertTrue(scores[2] > scores[3])
        assertTrue(scores[3] > scores[4])
        assertTrue(scores[4] > 0)
    }

    @Test
    fun matchesSearchFilter_filtersByReadingStatusFormatAndOrigin() {
        val unreadLocalTxt = Book(
            id = 1L,
            title = "Unread Local",
            format = BookFormat.TXT.extension,
            fileUri = "/local/a.txt",
            fileSize = 100,
            charset = "UTF-8",
            totalChapters = 5
        )
        val readingCloudEpub = Book(
            id = 2L,
            title = "Reading Cloud",
            format = BookFormat.EPUB.extension,
            sourceUri = "webdav://books/b.epub",
            fileUri = "/local/b.epub",
            fileSize = 200,
            charset = "UTF-8",
            totalChapters = 10
        )
        val finishedLocalEpub = Book(
            id = 3L,
            title = "Finished Local",
            format = BookFormat.EPUB.extension,
            fileUri = "/local/c.epub",
            fileSize = 300,
            charset = "UTF-8",
            totalChapters = 10
        )
        val readingProgress = ReadingProgress(
            bookId = 2L,
            resumeChapterIndex = 2,
            resumeCharOffset = 50,
            resumeProgressPercent = 0.25f,
            readProgressPercent = 0.25f
        )
        val finishedProgress = ReadingProgress(
            bookId = 3L,
            resumeChapterIndex = 9,
            resumeCharOffset = 0,
            resumeProgressPercent = 1f,
            readProgressPercent = COMPLETED_PROGRESS_THRESHOLD
        )

        val unreadFilter = BookshelfSearchFilter(readingStatus = BookshelfReadingStatusFilter.Unread)
        assertTrue(unreadLocalTxt.matchesSearchFilter(unreadFilter, null))
        assertFalse(readingCloudEpub.matchesSearchFilter(unreadFilter, readingProgress))
        assertFalse(finishedLocalEpub.matchesSearchFilter(unreadFilter, finishedProgress))

        val readingFilter = BookshelfSearchFilter(readingStatus = BookshelfReadingStatusFilter.Reading)
        assertFalse(unreadLocalTxt.matchesSearchFilter(readingFilter, null))
        assertTrue(readingCloudEpub.matchesSearchFilter(readingFilter, readingProgress))
        assertFalse(finishedLocalEpub.matchesSearchFilter(readingFilter, finishedProgress))

        val finishedFilter = BookshelfSearchFilter(readingStatus = BookshelfReadingStatusFilter.Finished)
        assertTrue(finishedLocalEpub.matchesSearchFilter(finishedFilter, finishedProgress))
        assertFalse(readingCloudEpub.matchesSearchFilter(finishedFilter, readingProgress))

        val cloudEpubFilter = BookshelfSearchFilter(
            format = BookFormat.EPUB,
            origin = BookshelfOriginFilter.Cloud
        )
        assertTrue(readingCloudEpub.matchesSearchFilter(cloudEpubFilter, readingProgress))
        assertFalse(finishedLocalEpub.matchesSearchFilter(cloudEpubFilter, finishedProgress))
        assertFalse(unreadLocalTxt.matchesSearchFilter(cloudEpubFilter, null))
    }

    @Test
    fun buildBookshelfSearchSuggestions_returnsFrequentAuthorsAndSeriesExcludingExactQuery() {
        val books = listOf(
            Book(id = 1L, title = "Book 1", author = "刘慈欣", series = "地球往事", fileUri = "", fileSize = 1, charset = "UTF-8", totalChapters = 1),
            Book(id = 2L, title = "Book 2", author = "刘慈欣", series = "地球往事", fileUri = "", fileSize = 1, charset = "UTF-8", totalChapters = 1),
            Book(id = 3L, title = "Book 3", author = "刘宇昆", series = "地球纪元", fileUri = "", fileSize = 1, charset = "UTF-8", totalChapters = 1)
        )

        val authorSuggestions = buildBookshelfSearchSuggestions(books, "刘")
        assertEquals(
            listOf(
                BookshelfSearchSuggestion(BookshelfSearchSuggestionKind.Author, "刘慈欣"),
                BookshelfSearchSuggestion(BookshelfSearchSuggestionKind.Author, "刘宇昆")
            ),
            authorSuggestions
        )

        val exactExcluded = buildBookshelfSearchSuggestions(books, "刘慈欣")
        assertTrue(exactExcluded.none { it.value == "刘慈欣" })
    }

    @Test
    fun appendRecentSearchQuery_deduplicatesNormalizesAndCapsHistory() {
        val initial = listOf("三体", "东野圭吾", "科幻")
        val updated = appendRecentSearchQuery(initial, "  ＳｃｉＦｉ  ", maxSize = 4)
        assertEquals(listOf("ＳｃｉＦｉ", "三体", "东野圭吾", "科幻"), updated)

        val movedToFront = appendRecentSearchQuery(updated, "scifi", maxSize = 4)
        assertEquals(listOf("scifi", "三体", "东野圭吾", "科幻"), movedToFront)

        val capped = appendRecentSearchQuery(movedToFront, "银河帝国", maxSize = 3)
        assertEquals(listOf("银河帝国", "scifi", "三体"), capped)

        assertEquals(capped, appendRecentSearchQuery(capped, "   ", maxSize = 3))
    }

    @Test
    fun searchFilterEnums_haveCorrectStringResources() {
        assertEquals(R.string.search_filter_status_reading, BookshelfReadingStatusFilter.Reading.labelRes)
        assertEquals(R.string.search_filter_status_unread, BookshelfReadingStatusFilter.Unread.labelRes)
        assertEquals(R.string.search_filter_status_finished, BookshelfReadingStatusFilter.Finished.labelRes)
        assertEquals(R.string.search_filter_origin_local, BookshelfOriginFilter.Local.labelRes)
        assertEquals(R.string.search_filter_origin_cloud, BookshelfOriginFilter.Cloud.labelRes)
    }
}
