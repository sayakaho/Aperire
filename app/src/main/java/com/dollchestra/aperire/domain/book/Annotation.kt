package com.dollchestra.aperire.domain.book

data class Bookmark(
    val id: Long = 0,
    val bookId: Long,
    val chapterIndex: Int,
    val charOffset: Int,
    val title: String,
    val snippet: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

fun Bookmark.matchesOffset(targetChapterIndex: Int, targetCharOffset: Int): Boolean {
    return chapterIndex == targetChapterIndex && charOffset == targetCharOffset
}

/**
 * 用户划线批注实体。
 */
data class Highlight(
    val id: Long = 0,
    val bookId: Long,
    val chapterIndex: Int,
    val startCharOffset: Int,
    val endCharOffset: Int,
    val selectedText: String,
    val note: String? = null,
    val colorHex: String = "#FFEB3B",
    val createdAt: Long = System.currentTimeMillis()
)
