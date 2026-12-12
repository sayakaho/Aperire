package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.domain.book.ShelfState
import org.junit.Assert.assertEquals
import org.junit.Test

class BookDetailCarouselResolutionTest {

    @Test
    fun resolveBookDetailCarouselBooks_prefersSeriesOverGroupFallback() {
        val vol2 = carouselBook(id = 2L, title = "B 卷", series = "星穹", seriesPosition = 2f, sourceDisplayPath = "/Books/DirA/b.epub")
        val vol1 = carouselBook(id = 1L, title = "A 卷", series = "星穹", seriesPosition = 1f, sourceDisplayPath = "/Books/DirB/a.epub")
        val sameDirNoSeries = carouselBook(id = 3L, title = "C 卷", sourceDisplayPath = "/Books/DirA/c.epub")

        val resolved = resolveBookDetailCarouselBooks(
            anchorBook = vol2,
            allBooks = listOf(vol2, vol1, sameDirNoSeries),
            settings = BookshelfSettings(groupBy = BookshelfGroupBy.Directory)
        )

        assertEquals(listOf(1L, 2L), resolved.map { it.id })
    }

    @Test
    fun resolveBookDetailCarouselBooks_fallsBackToDirectoryFollowingBookshelfSort() {
        val firstAdded = carouselBook(id = 1L, title = "Beta", sourceDisplayPath = "/Books/LightNovel/beta.epub", createdAt = 100L)
        val secondAdded = carouselBook(id = 2L, title = "Alpha", sourceDisplayPath = "/Books/LightNovel/alpha.epub", createdAt = 300L)
        val thirdAdded = carouselBook(id = 3L, title = "Gamma", sourceDisplayPath = "/Books/LightNovel/gamma.epub", createdAt = 200L)
        val otherDir = carouselBook(id = 4L, title = "Other", sourceDisplayPath = "/Books/Other/other.epub", createdAt = 400L)
        val all = listOf(firstAdded, secondAdded, thirdAdded, otherDir)

        val byDateDesc = resolveBookDetailCarouselBooks(
            anchorBook = firstAdded,
            allBooks = all,
            settings = BookshelfSettings(
                groupBy = BookshelfGroupBy.Directory,
                sortBy = BookshelfSortBy.DateAdded,
                sortOrder = BookshelfSortOrder.Descending
            )
        )
        assertEquals(listOf(2L, 3L, 1L), byDateDesc.map { it.id })

        val byTitleAsc = resolveBookDetailCarouselBooks(
            anchorBook = firstAdded,
            allBooks = all,
            settings = BookshelfSettings(
                groupBy = BookshelfGroupBy.Directory,
                sortBy = BookshelfSortBy.Title,
                sortOrder = BookshelfSortOrder.Ascending
            )
        )
        assertEquals(listOf(2L, 1L, 3L), byTitleAsc.map { it.id })
    }

    @Test
    fun resolveBookDetailCarouselBooks_soloSeriesBookNeverFallsBackToAuthorOrDirectory() {
        val soloSeries = carouselBook(
            id = 1L,
            title = "独卷系列 1",
            author = "西尾维新",
            series = "戏言",
            seriesPosition = 1f,
            sourceDisplayPath = "/Books/DirA/1.epub",
            createdAt = 300L
        )
        val sameAuthorLoose = carouselBook(
            id = 2L,
            title = "短篇一",
            author = "西尾维新",
            sourceDisplayPath = "/Books/DirA/2.epub",
            createdAt = 200L
        )
        val sameAuthorOtherSeries = carouselBook(
            id = 3L,
            title = "物语 1",
            author = "西尾维新",
            series = "物语",
            seriesPosition = 1f,
            sourceDisplayPath = "/Books/DirA/3.epub",
            createdAt = 100L
        )
        val all = listOf(soloSeries, sameAuthorLoose, sameAuthorOtherSeries)

        assertEquals(
            listOf(1L),
            resolveBookDetailCarouselBooks(soloSeries, all, BookshelfSettings(groupBy = BookshelfGroupBy.Author)).map { it.id }
        )
        assertEquals(
            listOf(1L),
            resolveBookDetailCarouselBooks(soloSeries, all, BookshelfSettings(groupBy = BookshelfGroupBy.Directory)).map { it.id }
        )
        assertEquals(
            listOf(1L),
            resolveBookDetailCarouselBooks(
                soloSeries,
                all,
                BookshelfSettings(groupBy = BookshelfGroupBy.Author, subGroupBy = BookshelfGroupBy.Series)
            ).map { it.id }
        )
    }

    @Test
    fun resolveBookDetailCarouselBooks_authorFallbackExcludesBooksWithSeries() {
        val seriesVol1 = carouselBook(id = 1L, title = "系列 1", author = "西尾维新", series = "物语", seriesPosition = 1f, createdAt = 400L)
        val seriesVol2 = carouselBook(id = 2L, title = "系列 2", author = "西尾维新", series = "物语", seriesPosition = 2f, createdAt = 300L)
        val soloSeries = carouselBook(id = 3L, title = "独卷作品", author = "西尾维新", series = "戏言", seriesPosition = 1f, createdAt = 250L)
        val loose1 = carouselBook(id = 4L, title = "短篇一", author = "西尾维新", createdAt = 200L)
        val loose2 = carouselBook(id = 5L, title = "短篇二", author = "西尾维新", createdAt = 100L)
        val otherAuthorLoose = carouselBook(id = 6L, title = "他者短篇", author = "乙一", createdAt = 500L)
        val all = listOf(seriesVol1, seriesVol2, soloSeries, loose1, loose2, otherAuthorLoose)

        val authorOnly = resolveBookDetailCarouselBooks(
            anchorBook = loose1,
            allBooks = all,
            settings = BookshelfSettings(
                groupBy = BookshelfGroupBy.Author,
                sortBy = BookshelfSortBy.DateAdded,
                sortOrder = BookshelfSortOrder.Descending
            )
        )
        assertEquals(listOf(4L, 5L), authorOnly.map { it.id })

        val authorWithSeriesSub = resolveBookDetailCarouselBooks(
            anchorBook = loose1,
            allBooks = all,
            settings = BookshelfSettings(
                groupBy = BookshelfGroupBy.Author,
                subGroupBy = BookshelfGroupBy.Series,
                sortBy = BookshelfSortBy.DateAdded,
                sortOrder = BookshelfSortOrder.Descending
            )
        )
        assertEquals(listOf(4L, 5L), authorWithSeriesSub.map { it.id })
    }

    @Test
    fun resolveBookDetailCarouselBooks_directoryFallbackKeepsAllBooksIncludingSeries() {
        val noSeries = carouselBook(
            id = 1L,
            title = "卷 1",
            sourceDisplayPath = "/Books/Anthology/1.epub",
            createdAt = 300L
        )
        val withSeries = carouselBook(
            id = 2L,
            title = "卷 2",
            series = "某系列",
            sourceDisplayPath = "/Books/Anthology/2.epub",
            createdAt = 200L
        )
        val otherDir = carouselBook(
            id = 3L,
            title = "其他",
            sourceDisplayPath = "/Books/Other/3.epub",
            createdAt = 100L
        )

        val resolved = resolveBookDetailCarouselBooks(
            anchorBook = noSeries,
            allBooks = listOf(noSeries, withSeries, otherDir),
            settings = BookshelfSettings(
                groupBy = BookshelfGroupBy.Directory,
                sortBy = BookshelfSortBy.DateAdded,
                sortOrder = BookshelfSortOrder.Descending
            )
        )
        assertEquals(listOf(1L, 2L), resolved.map { it.id })
    }

    @Test
    fun resolveBookDetailCarouselBooks_handlesSubGroupAllowlistAndBlocksOrigin() {
        val localDirA1 = carouselBook(id = 1L, title = "A1", author = "作者甲", sourceDisplayPath = "/Books/DirA/1.epub", createdAt = 300L)
        val localDirA2 = carouselBook(id = 2L, title = "A2", author = "作者甲", sourceDisplayPath = "/Books/DirA/2.epub", createdAt = 200L)
        val localNoDir = carouselBook(id = 3L, title = "A3", author = "作者甲", sourceDisplayPath = null, createdAt = 100L)
        val localNoDir2 = carouselBook(id = 4L, title = "B1", author = "作者乙", sourceDisplayPath = null, createdAt = 50L)
        val all = listOf(localDirA1, localDirA2, localNoDir, localNoDir2)

        val originOnly = resolveBookDetailCarouselBooks(
            anchorBook = localDirA1,
            allBooks = all,
            settings = BookshelfSettings(groupBy = BookshelfGroupBy.Origin)
        )
        assertEquals(listOf(1L), originOnly.map { it.id })

        val originThenDirSettings = BookshelfSettings(
            groupBy = BookshelfGroupBy.Origin,
            subGroupBy = BookshelfGroupBy.Directory,
            sortBy = BookshelfSortBy.DateAdded,
            sortOrder = BookshelfSortOrder.Descending
        )
        assertEquals(
            listOf(1L, 2L),
            resolveBookDetailCarouselBooks(localDirA1, all, originThenDirSettings).map { it.id }
        )
        assertEquals(
            listOf(3L),
            resolveBookDetailCarouselBooks(localNoDir, all, originThenDirSettings).map { it.id }
        )

        val authorThenOriginSettings = BookshelfSettings(
            groupBy = BookshelfGroupBy.Author,
            subGroupBy = BookshelfGroupBy.Origin,
            sortBy = BookshelfSortBy.DateAdded,
            sortOrder = BookshelfSortOrder.Descending
        )
        assertEquals(
            listOf(1L, 2L, 3L),
            resolveBookDetailCarouselBooks(localDirA1, all, authorThenOriginSettings).map { it.id }
        )
    }

    @Test
    fun resolveBookDetailCarouselBooks_appliesAuthorAliasAndCategoryFilter() {
        val a1 = carouselBook(id = 1L, title = "书一", author = "Nisio", createdAt = 300L)
        val a2 = carouselBook(id = 2L, title = "书二", author = "西尾维新", createdAt = 200L)
        val a3OutOfCategory = carouselBook(id = 3L, title = "书三", author = "西尾维新", createdAt = 100L)
        val settings = BookshelfSettings(
            groupBy = BookshelfGroupBy.Author,
            sortBy = BookshelfSortBy.DateAdded,
            sortOrder = BookshelfSortOrder.Descending,
            groupAliasRules = listOf(
                GroupAliasRule(
                    id = "author-1",
                    scope = GroupAliasScope.Author,
                    canonicalName = "西尾维新",
                    aliases = listOf("Nisio")
                )
            )
        )

        val resolved = resolveBookDetailCarouselBooks(
            anchorBook = a1,
            allBooks = listOf(a1, a2, a3OutOfCategory),
            settings = settings,
            categoryBookIds = setOf(1L, 2L)
        )

        assertEquals(listOf(1L, 2L), resolved.map { it.id })
    }

    private fun carouselBook(
        id: Long,
        title: String,
        author: String? = null,
        series: String? = null,
        seriesPosition: Float? = null,
        sourceDisplayPath: String? = null,
        createdAt: Long = 0L,
        shelfState: ShelfState = ShelfState.ON_SHELF,
    ): Book = Book(
        id = id,
        shelfState = shelfState,
        title = title,
        author = author,
        series = series,
        seriesPosition = seriesPosition,
        createdAt = createdAt,
        totalChapters = 3,
        source = BookSource(
            bookId = id,
            originDisplayPath = sourceDisplayPath,
            localFileUri = "$id.epub",
            fileSize = 100L,
            format = "epub",
            charset = "UTF-8"
        )
    )
}
