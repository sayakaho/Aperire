package com.dollchestra.aperire.domain.model.book

private val CJK_COVER_MARKERS = arrayOf("封面", "表紙", "表纸")
private const val ASCII_COVER_MARKER = "cover"

private fun parseResourcePaths(raw: String?): List<String> {
    if (raw.isNullOrBlank()) return emptyList()
    val pipeIndex = raw.indexOf('|')
    if (pipeIndex == -1) {
        val trimmed = raw.trim()
        return if (trimmed.isEmpty()) emptyList() else listOf(trimmed)
    }
    val result = ArrayList<String>(4)
    var start = 0
    val len = raw.length
    while (start < len) {
        val nextPipe = raw.indexOf('|', start).let { if (it == -1) len else it }
        val segment = raw.substring(start, nextPipe).trim()
        if (segment.isNotEmpty()) {
            result.add(segment)
        }
        start = nextPipe + 1
    }
    return result
}

private fun Char.isAsciiLetter(): Boolean =
    this in 'a'..'z' || this in 'A'..'Z'

private fun hasCoverMarker(text: String): Boolean {
    if (text.isEmpty()) return false
    for (marker in CJK_COVER_MARKERS) {
        if (text.contains(marker)) return true
    }
    var startIndex = 0
    val markerLen = ASCII_COVER_MARKER.length
    while (startIndex <= text.length - markerLen) {
        val matchIdx = text.indexOf(ASCII_COVER_MARKER, startIndex, ignoreCase = true)
        if (matchIdx == -1) break
        val leftBounded = matchIdx == 0 || !text[matchIdx - 1].isAsciiLetter()
        val endIdx = matchIdx + markerLen
        val rightBounded = endIdx == text.length || !text[endIdx].isAsciiLetter()
        if (leftBounded && rightBounded) return true
        startIndex = matchIdx + 1
    }
    return false
}

/**
 * 章节领域实体。
 *
 * [resourcePath] 在多卷合并时以 `|` 分隔；[isCover] 仅当索引为第 0 章且命中独立封面语义时成立。
 */
data class Chapter(
    val id: Long = 0,
    val bookId: Long,
    val index: Int,
    val title: String,
    val startByteOffset: Long = 0L,
    val byteLength: Long = 0L,
    val resourcePath: String? = null,
    val charCount: Long = 0L,
    val anchorId: String? = null
) {
    val resourcePaths: List<String> = parseResourcePaths(resourcePath)

    val primaryResourcePath: String? = resourcePaths.firstOrNull()

    val isCover: Boolean = index == 0 && (
        hasCoverMarker(title) || resourcePaths.any { hasCoverMarker(it) }
    )
}
