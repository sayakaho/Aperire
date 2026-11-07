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
