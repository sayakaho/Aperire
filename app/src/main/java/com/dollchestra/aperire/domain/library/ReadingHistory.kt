package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.book.Book
import java.time.Instant
import java.time.ZoneId

/**
 * 一次连续阅读行为的时间区间与统计数据。
 */
data class ReadingSession(
    val id: Long = 0,
    val bookId: Long,
    val startedAt: Long,
    val endedAt: Long,
    val activeDurationMs: Long = 0L,
    val readCharCount: Long = 0L,
    val startChapterIndex: Int,
    val endChapterIndex: Int
)

/**
 * 阅读历史中按书籍去重后的聚合条目。
 */
data class ReadingHistoryEntry(
    val book: Book,
    val lastReadAt: Long
)

/**
 * 近期阅读记录的时间分桶枚举。
 */
enum class ReadingHistoryBucket {
    WithinHour,
    WithinDay,
    WithinWeek,
    WithinMonth
}

/**
 * 阅读历史界面展示分区密封类。
 */
sealed interface ReadingHistorySection {
    val entries: List<ReadingHistoryEntry>

    /** 距今一个月以内，按相对时间分桶。 */
    data class Relative(
        val bucket: ReadingHistoryBucket,
        override val entries: List<ReadingHistoryEntry>
    ) : ReadingHistorySection

    /** 距今超过一个月，按自然月分组；[monthStart] 为该月首日的毫秒时刻。 */
    data class Month(
        val monthStart: Long,
        override val entries: List<ReadingHistoryEntry>
    ) : ReadingHistorySection
}

private const val HOUR_MS = 60L * 60L * 1000L
private const val DAY_MS = 24L * HOUR_MS
private const val WEEK_MS = 7L * DAY_MS
private const val MONTH_MS = 30L * DAY_MS

/**
 * 将平铺的阅读历史条目按指定时间锚点切分为相对时间分桶与自然月展示分区，分区内保持最近阅读优先。
 */
fun buildReadingHistorySections(
    entries: List<ReadingHistoryEntry>,
    now: Long,
    zone: ZoneId
): List<ReadingHistorySection> {
    if (entries.isEmpty()) return emptyList()

    val sortedEntries = if (isDescending(entries)) entries else entries.sortedByDescending { it.lastReadAt }
    val relativeGroups = LinkedHashMap<ReadingHistoryBucket, MutableList<ReadingHistoryEntry>>()
    val monthGroups = LinkedHashMap<Long, MutableList<ReadingHistoryEntry>>()

    for (entry in sortedEntries) {
        val elapsed = now - entry.lastReadAt
        when {
            elapsed < HOUR_MS -> relativeGroups.getOrPut(ReadingHistoryBucket.WithinHour) { mutableListOf() }.add(entry)
            elapsed < DAY_MS -> relativeGroups.getOrPut(ReadingHistoryBucket.WithinDay) { mutableListOf() }.add(entry)
            elapsed < WEEK_MS -> relativeGroups.getOrPut(ReadingHistoryBucket.WithinWeek) { mutableListOf() }.add(entry)
            elapsed < MONTH_MS -> relativeGroups.getOrPut(ReadingHistoryBucket.WithinMonth) { mutableListOf() }.add(entry)
            else -> monthGroups.getOrPut(monthStartOf(entry.lastReadAt, zone)) { mutableListOf() }.add(entry)
        }
    }

    return buildList {
        ReadingHistoryBucket.entries.forEach { bucket ->
            relativeGroups[bucket]?.let { add(ReadingHistorySection.Relative(bucket, it)) }
        }
        for ((monthStart, monthEntries) in monthGroups) {
            add(ReadingHistorySection.Month(monthStart, monthEntries))
        }
    }
}

private fun isDescending(entries: List<ReadingHistoryEntry>): Boolean {
    for (i in 0 until entries.size - 1) {
        if (entries[i].lastReadAt < entries[i + 1].lastReadAt) return false
    }
    return true
}

private fun monthStartOf(timestamp: Long, zone: ZoneId): Long =
    Instant.ofEpochMilli(timestamp)
        .atZone(zone)
        .toLocalDate()
        .withDayOfMonth(1)
        .atStartOfDay(zone)
        .toInstant()
        .toEpochMilli()
