package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.book.Book
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryTimelineLocatorTest {

    private fun sampleCluster(
        date: LocalDate,
        bookId: Long,
        title: String,
        author: String? = null,
        chapterTitle: String? = null,
        durationMinutes: Long = 30L,
        timeOfDay: ReadingTimeOfDay = ReadingTimeOfDay.Day,
        milestone: ReadingMilestoneKind? = null,
    ): ReadingDayCluster {
        val epochDay = date.toEpochDay()
        val startMs = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val durationMs = durationMinutes * MINUTE_MS
        val node = ReadingTimelineNode(
            book = Book(id = bookId, bookUuid = "uuid-$bookId", title = title, author = author),
            dateEpochDay = epochDay,
            totalDurationMs = durationMs,
            sessionCount = 1,
            startChapterIndex = 0,
            endChapterIndex = 2,
            startChapterTitle = chapterTitle,
            endChapterTitle = chapterTitle,
            firstStartedAt = startMs,
            lastReadAt = startMs + durationMs,
            progressPercent = if (milestone == ReadingMilestoneKind.Completed) 1f else 0.4f,
            bloomStage = BloomStage.FullBloom,
            milestoneKind = milestone,
            timeOfDay = timeOfDay,
        )
        return ReadingDayCluster(
            dateEpochDay = epochDay,
            dayStartMillis = startMs,
            totalDurationMs = durationMs,
            nodes = listOf(node),
        )
    }

    @Test
    fun locateHistoryTimelineMatches_filtersByKeywordDateTimeMilestoneAndDuration() {
        val timeline = listOf(
            sampleCluster(
                date = LocalDate.of(2026, 3, 15),
                bookId = 1L,
                title = "星降る図書館",
                author = "星野アカリ",
                chapterTitle = "第一章 銀の栞",
                durationMinutes = 105L,
                timeOfDay = ReadingTimeOfDay.Night,
                milestone = ReadingMilestoneKind.DeepImmersion,
            ),
            sampleCluster(
                date = LocalDate.of(2026, 3, 10),
                bookId = 2L,
                title = "風の歌を聴け",
                author = "村上春樹",
                chapterTitle = "序章",
                durationMinutes = 25L,
                timeOfDay = ReadingTimeOfDay.Dawn,
                milestone = ReadingMilestoneKind.Completed,
            ),
        )

        assertTrue(locateHistoryTimelineMatches(timeline, HistoryLocatorCriteria()).isEmpty())

        val byChapter = locateHistoryTimelineMatches(timeline, HistoryLocatorCriteria(query = "銀の栞"))
        assertEquals(listOf(0), byChapter.map { it.clusterIndex })

        val byDate = locateHistoryTimelineMatches(timeline, HistoryLocatorCriteria(query = "2026-03-10"))
        assertEquals(listOf(1), byDate.map { it.clusterIndex })

        val byTimeAndDuration = locateHistoryTimelineMatches(
            timeline,
            HistoryLocatorCriteria(
                timeOfDay = ReadingTimeOfDay.Night,
                minDuration = HistoryDurationFilter.Minutes90,
            ),
        )
        assertEquals(listOf(0), byTimeAndDuration.map { it.clusterIndex })

        val byCompletedMilestone = locateHistoryTimelineMatches(
            timeline,
            HistoryLocatorCriteria(milestone = HistoryMilestoneFilter.Completed),
        )
        assertEquals(listOf(1), byCompletedMilestone.map { it.clusterIndex })

        val byAnyMilestone = locateHistoryTimelineMatches(
            timeline,
            HistoryLocatorCriteria(milestone = HistoryMilestoneFilter.AnyMilestone),
        )
        assertEquals(listOf(0, 1), byAnyMilestone.map { it.clusterIndex })
    }
}
