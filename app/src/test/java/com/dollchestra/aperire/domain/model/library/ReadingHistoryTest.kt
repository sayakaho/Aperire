package com.dollchestra.aperire.domain.model.library

import com.dollchestra.aperire.domain.model.book.Book
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ReadingHistoryTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun timestamp(year: Int, month: Int, day: Int, hour: Int = 12, minute: Int = 0): Long =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun entry(id: Long, lastReadAt: Long) = ReadingHistoryEntry(
        book = Book(
            id = id,
            title = "Book $id",
            fileUri = "/books/$id.epub",
            fileSize = 1024L,
            charset = "UTF-8",
            totalChapters = 10,
            createdAt = 1000L
        ),
        lastReadAt = lastReadAt
    )

    private fun sectionOf(sections: List<ReadingHistorySection>, id: Long): ReadingHistorySection? =
        sections.firstOrNull { section -> section.entries.any { it.book.id == id } }

    @Test
    fun `relative buckets follow elapsed time thresholds`() {
        val now = timestamp(2026, 10, 19, 12)
        val sections = buildReadingHistorySections(
            entries = listOf(
                entry(1, now - 30 * 60_000L),
                entry(2, now - 5 * 60 * 60_000L),
                entry(3, now - 3 * 24 * 60 * 60_000L),
                entry(4, now - 20 * 24 * 60 * 60_000L)
            ),
            now = now,
            zone = zone
        )

        assertEquals(
            ReadingHistorySection.Relative(ReadingHistoryBucket.WithinHour, listOf(entry(1, now - 30 * 60_000L))),
            sectionOf(sections, 1)
        )
        assertTrue(sectionOf(sections, 2) is ReadingHistorySection.Relative)
        assertEquals(ReadingHistoryBucket.WithinDay, (sectionOf(sections, 2) as ReadingHistorySection.Relative).bucket)
        assertEquals(ReadingHistoryBucket.WithinWeek, (sectionOf(sections, 3) as ReadingHistorySection.Relative).bucket)
        assertEquals(ReadingHistoryBucket.WithinMonth, (sectionOf(sections, 4) as ReadingHistorySection.Relative).bucket)
    }

    @Test
    fun `sections stay ordered from most recent bucket to oldest month`() {
        val now = timestamp(2026, 10, 19, 12)
        val sections = buildReadingHistorySections(
            entries = listOf(
                entry(1, timestamp(2026, 8, 3)),
                entry(2, now - 10 * 60_000L),
                entry(3, timestamp(2026, 9, 20))
            ),
            now = now,
            zone = zone
        )

        assertEquals(ReadingHistoryBucket.WithinHour, (sections[0] as ReadingHistorySection.Relative).bucket)
        assertEquals(ReadingHistoryBucket.WithinMonth, (sections[1] as ReadingHistorySection.Relative).bucket)
        assertEquals(timestamp(2026, 8, 1, hour = 0), (sections[2] as ReadingHistorySection.Month).monthStart)
    }

    @Test
    fun `entries older than a month are grouped by natural month`() {
        val now = timestamp(2026, 10, 19, 12)
        val sections = buildReadingHistorySections(
            entries = listOf(
                entry(1, timestamp(2026, 8, 31, hour = 23)),
                entry(2, timestamp(2026, 8, 1, hour = 1)),
                entry(3, timestamp(2026, 7, 15))
            ),
            now = now,
            zone = zone
        )

        val august = sections.first { it is ReadingHistorySection.Month && it.monthStart == timestamp(2026, 8, 1, hour = 0) }
        assertEquals(listOf(1L, 2L), august.entries.map { it.book.id })
        assertEquals(2, sections.size)
    }

    @Test
    fun `entries newer than one month never fall into month sections`() {
        val now = timestamp(2026, 10, 19, 12)
        val sections = buildReadingHistorySections(
            entries = listOf(entry(1, now - 29 * 24 * 60 * 60_000L)),
            now = now,
            zone = zone
        )

        assertEquals(1, sections.size)
        assertTrue(sections.single() is ReadingHistorySection.Relative)
    }

    @Test
    fun `empty input yields no sections`() {
        assertTrue(buildReadingHistorySections(emptyList(), timestamp(2026, 10, 19), zone).isEmpty())
    }
}
