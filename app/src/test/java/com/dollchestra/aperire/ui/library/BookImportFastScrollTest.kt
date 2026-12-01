package com.dollchestra.aperire.ui.library

import com.dollchestra.aperire.domain.library.BookshelfIndexLocale
import com.dollchestra.aperire.domain.library.CloudTransferStatus
import com.dollchestra.aperire.domain.library.ImportSortBy
import com.dollchestra.aperire.domain.library.ImportSortOrder
import com.dollchestra.aperire.domain.system.CloudServiceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class BookImportFastScrollTest {

    private val ymFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM", Locale.US)
    private val mdFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd", Locale.US)

    private fun book(
        id: String,
        name: String,
        size: Long = 2L * 1024L * 1024L,
        lastModified: Long = 0L,
        imported: Boolean = false,
        transferStatus: CloudTransferStatus? = null,
    ): ImportCandidateBook = ImportCandidateBook(
        uriString = "file:///$id",
        name = name,
        size = size,
        isAlreadyInBookshelf = imported,
        lastModified = lastModified,
        transferStatus = transferStatus,
    )

    @Test
    fun candidateComparator_nameSortFollowsPinyinBucketsAndPreservesStatusTiers() {
        val resolver = androidBookshelfTextBucketResolver(BookshelfIndexLocale.Pinyin)
        val books = listOf(
            book("1", "《三体》.epub"),
            book("2", "追风筝的人.epub"),
            book("3", "百年孤独.epub"),
            book("4", "Alpha.epub"),
            book("5", "1984.epub"),
            book("6", "已入库.epub", imported = true),
            book("7", "下载中.epub", transferStatus = CloudTransferStatus.Downloading),
        )

        val asc = books.sortedWith(
            buildImportCandidateComparator(
                sortBy = ImportSortBy.Name,
                sortOrder = ImportSortOrder.Ascending,
                indexLocale = BookshelfIndexLocale.Pinyin,
                bucketResolver = resolver,
            )
        )

        assertEquals(
            listOf("Alpha.epub", "百年孤独.epub", "《三体》.epub", "追风筝的人.epub", "1984.epub", "下载中.epub", "已入库.epub"),
            asc.map { it.name },
        )

        val activeBuckets = asc.take(5).map { resolver.resolveBucket(it.sortTitleText()) }
        for (i in 1 until activeBuckets.size) {
            assertTrue(
                "Expected monotonic buckets at $i: ${activeBuckets.map { it.label }}",
                activeBuckets[i].order >= activeBuckets[i - 1].order,
            )
        }
    }

    @Test
    fun candidateComparator_dateSortKeepsMissingDatesLastInBothDirections() {
        val older = Instant.parse("2026-09-01T00:00:00Z").toEpochMilli()
        val newer = Instant.parse("2026-11-01T00:00:00Z").toEpochMilli()
        val items = listOf(
            book("missing", "无时间.epub", lastModified = 0L),
            book("newer", "新书.epub", lastModified = newer),
            book("older", "旧书.epub", lastModified = older),
        )

        val asc = items.sortedWith(buildImportCandidateComparator(ImportSortBy.Date, ImportSortOrder.Ascending))
        val desc = items.sortedWith(buildImportCandidateComparator(ImportSortBy.Date, ImportSortOrder.Descending))

        assertEquals(listOf("旧书.epub", "新书.epub", "无时间.epub"), asc.map { it.name })
        assertEquals(listOf("新书.epub", "旧书.epub", "无时间.epub"), desc.map { it.name })
    }

    @Test
    fun displayRowsAndLabels_multiFolderGroupedShowsFolderShortNamesAndTracksCollapse() {
        val groupA = ImportCandidateGroup(
            directoryName = "Books/2026/轻小说",
            books = listOf(book("a1", "Alpha.epub"), book("a2", "Beta.epub")),
        )
        val groupB = ImportCandidateGroup(
            directoryName = "My Drive/科幻",
            books = listOf(book("b1", "三体.epub")),
            serviceType = CloudServiceType.GoogleDrive,
        )
        val layout = ImportListLayout.Grouped(
            manualBooks = listOf(book("m1", "手动.epub")),
            groups = listOf(groupA, groupB),
        )

        val expandedRows = buildImportDisplayRows(
            layout = layout,
            collapsedGroupKeys = emptySet(),
            manualGroupLabel = "手动选择",
            driveRootLabel = "My Drive",
        )
        assertEquals(7, expandedRows.size)
        assertEquals(
            listOf("手动选择", "手动选择", "轻小说", "轻小说", "轻小说", "科幻", "科幻"),
            buildImportFastScrollLabels(
                rows = expandedRows,
                sortBy = ImportSortBy.Name,
                importedBucketLabel = "已导入",
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                zoneId = ZoneOffset.UTC,
            ),
        )

        val collapsedRows = buildImportDisplayRows(
            layout = layout,
            collapsedGroupKeys = setOf("Books/2026/轻小说"),
            manualGroupLabel = "手动选择",
            driveRootLabel = "My Drive",
        )
        assertEquals(5, collapsedRows.size)
        assertEquals(
            listOf("手动选择", "手动选择", "轻小说", "科幻", "科幻"),
            buildImportFastScrollLabels(
                rows = collapsedRows,
                sortBy = ImportSortBy.Name,
                importedBucketLabel = "已导入",
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                zoneId = ZoneOffset.UTC,
            ),
        )
    }

    @Test
    fun fastScrollLabels_singleFolderDegradesToSortBucketsAndMergesImportedTail() {
        val group = ImportCandidateGroup(
            directoryName = "Books/轻小说",
            books = listOf(
                book("1", "百年孤独.epub"),
                book("2", "《三体》.epub"),
                book("3", "已导入A.epub", imported = true),
                book("4", "已导入Z.epub", imported = true),
            ),
        )
        val rows = buildImportDisplayRows(
            layout = ImportListLayout.Grouped(groups = listOf(group)),
            collapsedGroupKeys = emptySet(),
            manualGroupLabel = "手动选择",
        )

        assertEquals(
            listOf("B", "B", "S", "已导入", "已导入"),
            buildImportFastScrollLabels(
                rows = rows,
                sortBy = ImportSortBy.Name,
                importedBucketLabel = "已导入",
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                zoneId = ZoneOffset.UTC,
            ),
        )
    }

    @Test
    fun fastScrollLabels_allImportedBooksStillIndexBySortDimension() {
        val rows = buildImportDisplayRows(
            layout = ImportListLayout.Flat(
                books = listOf(
                    book("1", "百年孤独.epub", imported = true),
                    book("2", "《三体》.epub", imported = true),
                )
            ),
            collapsedGroupKeys = emptySet(),
            manualGroupLabel = "手动选择",
        )

        assertEquals(
            listOf("B", "S"),
            buildImportFastScrollLabels(
                rows = rows,
                sortBy = ImportSortBy.Name,
                importedBucketLabel = "已导入",
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                zoneId = ZoneOffset.UTC,
            ),
        )
    }

    @Test
    fun fastScrollLabels_dateAndSizeSortAdaptGranularityAndFallBackCleanly() {
        val oct = Instant.parse("2026-10-05T08:00:00Z").toEpochMilli()
        val nov1 = Instant.parse("2026-11-10T08:00:00Z").toEpochMilli()
        val nov2 = Instant.parse("2026-11-18T08:00:00Z").toEpochMilli()
        val nov1Later = Instant.parse("2026-11-10T20:00:00Z").toEpochMilli()

        // Cross-month + missing date + imported tail
        val crossMonthRows = buildImportDisplayRows(
            layout = ImportListLayout.Flat(
                books = listOf(
                    book("1", "A.epub", lastModified = nov1),
                    book("2", "B.epub", lastModified = oct),
                    book("3", "C.epub", lastModified = 0L),
                    book("4", "D.epub", lastModified = oct, imported = true),
                )
            ),
            collapsedGroupKeys = emptySet(),
            manualGroupLabel = "手动选择",
        )
        assertEquals(
            listOf("2026-11", "2026-10", "—", "已导入"),
            buildImportFastScrollLabels(
                rows = crossMonthRows,
                sortBy = ImportSortBy.Date,
                importedBucketLabel = "已导入",
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                zoneId = ZoneOffset.UTC,
            ),
        )

        // Same month, different days -> MM-dd
        val sameMonthRows = buildImportDisplayRows(
            layout = ImportListLayout.Flat(
                books = listOf(
                    book("1", "A.epub", lastModified = nov2),
                    book("2", "B.epub", lastModified = nov1),
                )
            ),
            collapsedGroupKeys = emptySet(),
            manualGroupLabel = "手动选择",
        )
        assertEquals(
            listOf("11-18", "11-10"),
            buildImportFastScrollLabels(
                rows = sameMonthRows,
                sortBy = ImportSortBy.Date,
                importedBucketLabel = "已导入",
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                zoneId = ZoneOffset.UTC,
            ),
        )

        // All same day -> position fallback
        val sameDayRows = buildImportDisplayRows(
            layout = ImportListLayout.Flat(
                books = listOf(
                    book("1", "A.epub", lastModified = nov1),
                    book("2", "B.epub", lastModified = nov1Later),
                )
            ),
            collapsedGroupKeys = emptySet(),
            manualGroupLabel = "手动选择",
        )
        assertEquals(
            listOf("1 / 2", "2 / 2"),
            buildImportFastScrollLabels(
                rows = sameDayRows,
                sortBy = ImportSortBy.Date,
                importedBucketLabel = "已导入",
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                zoneId = ZoneOffset.UTC,
            ),
        )

        // Size tiers across magnitudes
        val multiTierSizeRows = buildImportDisplayRows(
            layout = ImportListLayout.Flat(
                books = listOf(
                    book("1", "small.txt", size = 120L * 1024L),
                    book("2", "mid.epub", size = 3L * 1024L * 1024L),
                    book("3", "huge.epub", size = 150L * 1024L * 1024L),
                )
            ),
            collapsedGroupKeys = emptySet(),
            manualGroupLabel = "手动选择",
        )
        assertEquals(
            listOf("< 500 KB", "1–5 MB", "100 MB+"),
            buildImportFastScrollLabels(
                rows = multiTierSizeRows,
                sortBy = ImportSortBy.Size,
                importedBucketLabel = "已导入",
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                zoneId = ZoneOffset.UTC,
            ),
        )

        // Same size tier -> degrades to formattedSize
        val sameTierSizeRows = buildImportDisplayRows(
            layout = ImportListLayout.Flat(
                books = listOf(
                    book("1", "a.epub", size = 2L * 1024L * 1024L),
                    book("2", "b.epub", size = 4L * 1024L * 1024L),
                )
            ),
            collapsedGroupKeys = emptySet(),
            manualGroupLabel = "手动选择",
        )
        assertEquals(
            listOf("2.0 MB", "4.0 MB"),
            buildImportFastScrollLabels(
                rows = sameTierSizeRows,
                sortBy = ImportSortBy.Size,
                importedBucketLabel = "已导入",
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                zoneId = ZoneOffset.UTC,
            ),
        )
    }
}
