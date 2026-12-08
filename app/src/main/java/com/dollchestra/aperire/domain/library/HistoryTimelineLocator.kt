package com.dollchestra.aperire.domain.library

import java.time.LocalDate
import java.util.Locale

enum class HistoryMilestoneFilter {
    AnyMilestone,
    Completed,
    DeepImmersion,
    FirstOpen,
}

enum class HistoryDurationFilter(val minDurationMs: Long) {
    Minutes15(15L * MINUTE_MS),
    Minutes45(45L * MINUTE_MS),
    Minutes90(90L * MINUTE_MS),
}

data class HistoryLocatorCriteria(
    val query: String = "",
    val timeOfDay: ReadingTimeOfDay? = null,
    val milestone: HistoryMilestoneFilter? = null,
    val minDuration: HistoryDurationFilter? = null,
) {
    val isActive: Boolean
        get() = query.isNotBlank() || timeOfDay != null || milestone != null || minDuration != null
}

data class HistoryTimelineMatch(
    val clusterIndex: Int,
    val dateEpochDay: Long,
    val matchedBookId: Long,
    val matchedBookTitle: String,
)

fun locateHistoryTimelineMatches(
    timeline: List<ReadingDayCluster>,
    criteria: HistoryLocatorCriteria,
): List<HistoryTimelineMatch> {
    if (!criteria.isActive || timeline.isEmpty()) return emptyList()

    val tokens = criteria.query
        .trim()
        .split(Regex("\\s+"))
        .filter { it.isNotEmpty() }

    val matches = ArrayList<HistoryTimelineMatch>()
    var nonEmptyClusterIndex = 0
    for (cluster in timeline) {
        if (cluster.nodes.isEmpty()) continue
        val dateTokens = if (tokens.isNotEmpty()) buildDateSearchTokens(cluster.dateEpochDay) else ""
        val matchedNode = cluster.nodes.firstOrNull { node ->
            matchesNode(
                node = node,
                cluster = cluster,
                tokens = tokens,
                dateSearchable = dateTokens,
                criteria = criteria,
            )
        }
        if (matchedNode != null) {
            matches.add(
                HistoryTimelineMatch(
                    clusterIndex = nonEmptyClusterIndex,
                    dateEpochDay = cluster.dateEpochDay,
                    matchedBookId = matchedNode.book.id,
                    matchedBookTitle = matchedNode.book.title,
                )
            )
        }
        nonEmptyClusterIndex++
    }
    return matches
}

private fun matchesNode(
    node: ReadingTimelineNode,
    cluster: ReadingDayCluster,
    tokens: List<String>,
    dateSearchable: String,
    criteria: HistoryLocatorCriteria,
): Boolean {
    if (criteria.timeOfDay != null && node.timeOfDay != criteria.timeOfDay) {
        return false
    }
    if (criteria.milestone != null) {
        val kind = node.milestoneKind ?: return false
        val milestoneMatched = when (criteria.milestone) {
            HistoryMilestoneFilter.AnyMilestone -> true
            HistoryMilestoneFilter.Completed -> kind == ReadingMilestoneKind.Completed
            HistoryMilestoneFilter.DeepImmersion -> kind == ReadingMilestoneKind.DeepImmersion
            HistoryMilestoneFilter.FirstOpen -> kind == ReadingMilestoneKind.FirstOpen
        }
        if (!milestoneMatched) return false
    }
    if (criteria.minDuration != null) {
        val threshold = criteria.minDuration.minDurationMs
        if (node.totalDurationMs < threshold && cluster.totalDurationMs < threshold) {
            return false
        }
    }
    if (tokens.isEmpty()) return true

    val title = node.book.title
    val author = node.book.author.orEmpty()
    val series = node.book.series.orEmpty()
    val startCh = node.startChapterTitle.orEmpty()
    val endCh = node.endChapterTitle.orEmpty()
    return tokens.all { token ->
        title.contains(token, ignoreCase = true) ||
            author.contains(token, ignoreCase = true) ||
            series.contains(token, ignoreCase = true) ||
            startCh.contains(token, ignoreCase = true) ||
            endCh.contains(token, ignoreCase = true) ||
            dateSearchable.contains(token, ignoreCase = true)
    }
}

private fun buildDateSearchTokens(epochDay: Long): String {
    val date = LocalDate.ofEpochDay(epochDay)
    val y = date.year
    val m = date.monthValue
    val d = date.dayOfMonth
    return String.format(
        Locale.US,
        "%04d-%02d-%02d %04d/%02d/%02d %04d%02d%02d %d年%d月%d日 %d/%d",
        y, m, d,
        y, m, d,
        y, m, d,
        y, m, d,
        m, d,
    )
}
