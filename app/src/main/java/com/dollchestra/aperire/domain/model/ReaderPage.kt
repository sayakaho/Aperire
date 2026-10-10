package com.dollchestra.aperire.domain.model

data class ReaderPage(
    val chapterIndex: Int,
    val pageIndex: Int,
    val totalPagesInChapter: Int,
    val blocks: List<ReaderBlock>,
    val startCharOffset: Int,
    val endCharOffset: Int
)
