package com.dollchestra.aperire.domain.model.book

import kotlin.math.abs

data class Bookmark(
    val id: Long = 0,
    val bookmarkUuid: String = "",
    val bookId: Long,
    val chapterIndex: Int,
    val charOffset: Int,
    val globalCharOffset: Long = 0L,
    val resourcePath: String? = null,
    val title: String,
    val snippet: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * 判断书签是否与目标章节及字符偏移在容差范围内命中（采用 Long 差值防止 Int.MAX_VALUE 哨兵溢出）。
 */
fun Bookmark.matchesOffset(
    targetChapterIndex: Int,
    targetCharOffset: Int,
    threshold: Int = 100,
    isEpub: Boolean = false
): Boolean {
    if (chapterIndex != targetChapterIndex) return false
    return if (isEpub) {
        charOffset == targetCharOffset
    } else {
        val safeThreshold = threshold.coerceAtLeast(0).toLong()
        abs(charOffset.toLong() - targetCharOffset.toLong()) < safeThreshold
    }
}

/**
 * 用户划线批注实体，遵循 W3C Web Annotation 前后文锚定规范。
 */
data class Highlight(
    val id: Long = 0,
    val highlightUuid: String = "",
    val bookId: Long,
    val chapterIndex: Int,
    val startCharOffset: Int,
    val endCharOffset: Int,
    val globalStartCharOffset: Long = 0L,
    val globalEndCharOffset: Long = 0L,
    val prefixText: String = "",
    val suffixText: String = "",
    val selectedText: String,
    val note: String? = null,
    val styleType: Int = 0,
    val colorToken: Int = 1,
    val colorHex: String = "#FFEB3B",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
