package com.dollchestra.aperire.domain.model.reader

/**
 * 离线文本分页测量引擎 (TextMeasurer Offline Paginator) 计算产出的单页物理渲染切片。
 */
data class ReaderPage(
    val chapterIndex: Int,
    val pageIndex: Int,
    val totalPagesInChapter: Int,
    val blocks: List<ReaderBlock>,
    val startCharOffset: Int,
    val endCharOffset: Int
)
