package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.ReadingProgress
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class ReadingSession(
    val bookId: Long,
    val startedAt: Long,
    val endedAt: Long,
    val startChapterIndex: Int,
    val endChapterIndex: Int
)

enum class BloomStage {
    Sprout,
    Bud,
    FullBloom,
    GoldenMilestone
}

enum class ReadingMilestoneKind {
    FirstOpen,
    Completed,
    DeepImmersion
}

enum class ReadingTimeOfDay {
    Dawn,
    Day,
    Dusk,
    Night
}

data class ReadingTimelineNode(
    val book: Book,
    val dateEpochDay: Long,
    val totalDurationMs: Long,
    val sessionCount: Int,
    val startChapterIndex: Int,
    val endChapterIndex: Int,
    val startChapterTitle: String?,
    val endChapterTitle: String?,
    val firstStartedAt: Long,
    val lastReadAt: Long,
    val progressPercent: Float,
    val bloomStage: BloomStage,
    val milestoneKind: ReadingMilestoneKind?,
    val timeOfDay: ReadingTimeOfDay
)

data class ReadingDayCluster(
    val dateEpochDay: Long,
    val dayStartMillis: Long,
    val totalDurationMs: Long,
    val nodes: List<ReadingTimelineNode>
)

internal const val MINUTE_MS = 60_000L
internal const val SPROUT_UPPER_MS = 15L * MINUTE_MS
internal const val BUD_UPPER_MS = 45L * MINUTE_MS
internal const val DEEP_IMMERSION_MS = 90L * MINUTE_MS
internal const val COMPLETED_PROGRESS_THRESHOLD = 0.995f
private const val MAX_SINGLE_SESSION_SPAN_MS = 12L * 60L * MINUTE_MS

internal data class DaySessionSlice(
    val bookId: Long,
    val epochDay: Long,
    val sliceStartMs: Long,
    val sliceEndMs: Long,
    val startChapterIndex: Int,
    val endChapterIndex: Int
) {
    val durationMs: Long get() = (sliceEndMs - sliceStartMs).coerceAtLeast(0L)
}

/**
 * 按本地自然日边界切分并合并同日同书会话，标注阅读时长阶段与里程碑节点。
 */
fun buildReadingTimeline(
    sessions: List<ReadingSession>,
    booksById: Map<Long, Book>,
    progressMap: Map<Long, ReadingProgress>,
    chapterTitles: Map<Pair<Long, Int>, String> = emptyMap(),
    zone: ZoneId
): List<ReadingDayCluster> {
    if (sessions.isEmpty() || booksById.isEmpty()) return emptyList()

    val validSlices = ArrayList<DaySessionSlice>(sessions.size)
    val earliestEpochDayByBook = HashMap<Long, Long>()

    for (session in sessions) {
        if (session.bookId !in booksById) continue
        val slices = sliceSessionByLocalDay(session, zone)
        for (slice in slices) {
            validSlices.add(slice)
            val prevEarliest = earliestEpochDayByBook[slice.bookId]
            if (prevEarliest == null || slice.epochDay < prevEarliest) {
                earliestEpochDayByBook[slice.bookId] = slice.epochDay
            }
        }
    }

    if (validSlices.isEmpty()) return emptyList()

    val latestEpochDayByBook = HashMap<Long, Long>()
    for (slice in validSlices) {
        val prevLatest = latestEpochDayByBook[slice.bookId]
        if (prevLatest == null || slice.epochDay > prevLatest) {
            latestEpochDayByBook[slice.bookId] = slice.epochDay
        }
    }

    val byDay = validSlices.groupBy { it.epochDay }
    val sortedDays = byDay.keys.sortedDescending()

    return sortedDays.map { epochDay ->
        val daySlices = byDay.getValue(epochDay)
        val dayStartMillis = LocalDate.ofEpochDay(epochDay).atStartOfDay(zone).toInstant().toEpochMilli()

        val nodes = daySlices
            .groupBy { it.bookId }
            .mapNotNull { (bookId, bookSlices) ->
                val book = booksById[bookId] ?: return@mapNotNull null
                val ordered = bookSlices.sortedBy { it.sliceStartMs }
                val totalDuration = ordered.sumOf { it.durationMs }
                val firstSlice = ordered.first()
                val lastSlice = ordered.maxBy { it.sliceEndMs }
                val startChapter = firstSlice.startChapterIndex
                val endChapter = lastSlice.endChapterIndex
                val progressPercent = (progressMap[bookId]?.readProgressPercent ?: 0f).coerceIn(0f, 1f)

                val isCompletedMilestone = progressPercent >= COMPLETED_PROGRESS_THRESHOLD &&
                    latestEpochDayByBook[bookId] == epochDay
                val isFirstOpenMilestone = earliestEpochDayByBook[bookId] == epochDay &&
                    startChapter == 0
                val isDeepImmersion = totalDuration >= DEEP_IMMERSION_MS

                val milestoneKind = when {
                    isCompletedMilestone -> ReadingMilestoneKind.Completed
                    isDeepImmersion -> ReadingMilestoneKind.DeepImmersion
                    isFirstOpenMilestone -> ReadingMilestoneKind.FirstOpen
                    else -> null
                }

                val bloomStage = when {
                    milestoneKind == ReadingMilestoneKind.Completed ||
                        milestoneKind == ReadingMilestoneKind.DeepImmersion -> BloomStage.GoldenMilestone
                    totalDuration >= BUD_UPPER_MS ||
                        milestoneKind == ReadingMilestoneKind.FirstOpen -> BloomStage.FullBloom
                    totalDuration >= SPROUT_UPPER_MS -> BloomStage.Bud
                    else -> BloomStage.Sprout
                }

                val lastHour = Instant.ofEpochMilli(lastSlice.sliceEndMs).atZone(zone).hour

                ReadingTimelineNode(
                    book = book,
                    dateEpochDay = epochDay,
                    totalDurationMs = totalDuration,
                    sessionCount = ordered.size,
                    startChapterIndex = startChapter,
                    endChapterIndex = endChapter,
                    startChapterTitle = chapterTitles[bookId to startChapter]?.takeIf { it.isNotBlank() },
                    endChapterTitle = chapterTitles[bookId to endChapter]?.takeIf { it.isNotBlank() },
                    firstStartedAt = firstSlice.sliceStartMs,
                    lastReadAt = lastSlice.sliceEndMs,
                    progressPercent = progressPercent,
                    bloomStage = bloomStage,
                    milestoneKind = milestoneKind,
                    timeOfDay = resolveTimeOfDay(lastHour)
                )
            }
            .sortedWith(compareByDescending<ReadingTimelineNode> { it.lastReadAt }.thenByDescending { it.book.id })

        ReadingDayCluster(
            dateEpochDay = epochDay,
            dayStartMillis = dayStartMillis,
            totalDurationMs = nodes.sumOf { it.totalDurationMs },
            nodes = nodes
        )
    }.filter { it.nodes.isNotEmpty() }
}

fun resolveTimeOfDay(hourOfDay: Int): ReadingTimeOfDay = when (hourOfDay) {
    in 5..10 -> ReadingTimeOfDay.Dawn
    in 11..16 -> ReadingTimeOfDay.Day
    in 17..20 -> ReadingTimeOfDay.Dusk
    else -> ReadingTimeOfDay.Night
}

/**
 * 将跨越本地午夜的单次会话切分为归属各自然日的片段，并对异常挂起会话施加 12 小时安全上限。
 */
internal fun sliceSessionByLocalDay(
    session: ReadingSession,
    zone: ZoneId
): List<DaySessionSlice> {
    if (session.endedAt <= session.startedAt) return emptyList()
    val cappedStart = maxOf(session.startedAt, session.endedAt - MAX_SINGLE_SESSION_SPAN_MS)
    val end = session.endedAt

    val startDate = Instant.ofEpochMilli(cappedStart).atZone(zone).toLocalDate()
    val endDate = Instant.ofEpochMilli(end - 1L).atZone(zone).toLocalDate()

    if (startDate == endDate) {
        return listOf(
            DaySessionSlice(
                bookId = session.bookId,
                epochDay = startDate.toEpochDay(),
                sliceStartMs = cappedStart,
                sliceEndMs = end,
                startChapterIndex = session.startChapterIndex,
                endChapterIndex = session.endChapterIndex
            )
        )
    }

    val slices = ArrayList<DaySessionSlice>(2)
    var cursorDate = startDate
    var cursorStartMs = cappedStart
    while (!cursorDate.isAfter(endDate)) {
        val nextDayStartMs = cursorDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val sliceEnd = minOf(end, nextDayStartMs)
        if (sliceEnd > cursorStartMs) {
            val isFirstDay = cursorDate == startDate
            val isLastDay = cursorDate == endDate
            slices.add(
                DaySessionSlice(
                    bookId = session.bookId,
                    epochDay = cursorDate.toEpochDay(),
                    sliceStartMs = cursorStartMs,
                    sliceEndMs = sliceEnd,
                    startChapterIndex = if (isFirstDay) session.startChapterIndex else session.endChapterIndex,
                    endChapterIndex = if (isLastDay) session.endChapterIndex else session.endChapterIndex
                )
            )
        }
        cursorStartMs = nextDayStartMs
        cursorDate = cursorDate.plusDays(1)
    }
    return slices
}
