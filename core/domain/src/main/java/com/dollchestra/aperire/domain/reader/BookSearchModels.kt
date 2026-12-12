package com.dollchestra.aperire.domain.reader

data class BookSearchMatch(
    val chapterIndex: Int,
    val chapterTitle: String,
    val blockIndex: Int,
    val chapterProgress: Float,
    val snippet: String,
    val matchStartInSnippet: Int,
    val matchEndInSnippet: Int,
    val occurrenceIndexInBlock: Int = 0,
    val occurrenceIndexInChapter: Int = 0
)

data class BookSearchState(
    val query: String = "",
    val isSearching: Boolean = false,
    val searchedChapters: Int = 0,
    val totalChapters: Int = 0,
    val results: List<BookSearchMatch> = emptyList(),
    val hasMoreTruncated: Boolean = false,
    val activeMatch: BookSearchMatch? = null,
    val skippedUncachedChapters: Int = 0
)

/**
 * 书内全文搜索的纯文本片段裁剪与关键词定位辅助工具。
 */
object BookSearchSnippetExtractor {
    private const val LEADING_CONTEXT_CHARS = 22
    private const val TRAILING_CONTEXT_CHARS = 46
    private const val ELLIPSIS = "\u2026"

    data class SnippetWindow(
        val text: String,
        val matchStart: Int,
        val matchEnd: Int
    )

    fun extractWindow(
        source: String,
        matchStart: Int,
        matchLength: Int,
        leadingChars: Int = LEADING_CONTEXT_CHARS,
        trailingChars: Int = TRAILING_CONTEXT_CHARS
    ): SnippetWindow {
        if (source.isEmpty() || matchLength <= 0) {
            return SnippetWindow(text = "", matchStart = 0, matchEnd = 0)
        }
        val safeStart = matchStart.coerceIn(0, source.length)
        val safeEnd = (safeStart + matchLength).coerceIn(safeStart, source.length)

        val windowStart = (safeStart - leadingChars).coerceAtLeast(0)
        val windowEnd = (safeEnd + trailingChars).coerceAtMost(source.length)

        val rawSlice = source.substring(windowStart, windowEnd)
        val normalized = StringBuilder(rawSlice.length + 2)
        val hasLeadingEllipsis = windowStart > 0
        val hasTrailingEllipsis = windowEnd < source.length
        if (hasLeadingEllipsis) normalized.append(ELLIPSIS)

        val localMatchStart = safeStart - windowStart
        val localMatchEnd = safeEnd - windowStart
        var mappedStart = -1
        var mappedEnd = -1
        var prevSpace = false

        for (i in rawSlice.indices) {
            if (i == localMatchStart && mappedStart == -1) {
                mappedStart = normalized.length
            }
            val c = rawSlice[i]
            if (c.isWhitespace()) {
                if (!prevSpace && normalized.isNotEmpty() && !(hasLeadingEllipsis && normalized.length == ELLIPSIS.length)) {
                    normalized.append(' ')
                    prevSpace = true
                }
            } else {
                normalized.append(c)
                prevSpace = false
            }
            if (i + 1 == localMatchEnd && mappedEnd == -1) {
                mappedEnd = normalized.length
            }
        }

        if (mappedStart == -1) mappedStart = normalized.length
        if (mappedEnd == -1) mappedEnd = normalized.length

        // Trim trailing space before ellipsis without shifting match offsets
        while (normalized.length > mappedEnd && normalized.last() == ' ') {
            normalized.setLength(normalized.length - 1)
        }
        if (hasTrailingEllipsis) normalized.append(ELLIPSIS)

        return SnippetWindow(
            text = normalized.toString(),
            matchStart = mappedStart.coerceIn(0, normalized.length),
            matchEnd = mappedEnd.coerceIn(mappedStart.coerceIn(0, normalized.length), normalized.length)
        )
    }

    fun findMatchesInBlocks(
        chapterIndex: Int,
        chapterTitle: String,
        blocks: List<String>,
        query: String,
        maxMatches: Int
    ): List<BookSearchMatch> {
        if (query.isEmpty() || maxMatches <= 0 || blocks.isEmpty()) return emptyList()
        val matches = ArrayList<BookSearchMatch>()
        val totalBlocks = blocks.size.coerceAtLeast(1)
        var occurrenceInChapter = 0
        for (blockIndex in blocks.indices) {
            if (matches.size >= maxMatches) break
            val blockText = blocks[blockIndex]
            if (blockText.isEmpty()) continue
            var searchFrom = 0
            var occurrenceInBlock = 0
            while (matches.size < maxMatches) {
                val found = blockText.indexOf(query, startIndex = searchFrom, ignoreCase = true)
                if (found < 0) break
                val window = extractWindow(blockText, found, query.length)
                matches.add(
                    BookSearchMatch(
                        chapterIndex = chapterIndex,
                        chapterTitle = chapterTitle,
                        blockIndex = blockIndex,
                        chapterProgress = (blockIndex.toFloat() / totalBlocks.toFloat()).coerceIn(0f, 1f),
                        snippet = window.text,
                        matchStartInSnippet = window.matchStart,
                        matchEndInSnippet = window.matchEnd,
                        occurrenceIndexInBlock = occurrenceInBlock++,
                        occurrenceIndexInChapter = occurrenceInChapter++
                    )
                )
                searchFrom = found + query.length
            }
        }
        return matches
    }
}
