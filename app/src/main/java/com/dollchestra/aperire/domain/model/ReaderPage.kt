package com.dollchestra.aperire.domain.model

/**
 * 离线文本分页测量引擎 (TextMeasurer Offline Paginator) 计算产出的单页物理渲染切片。
 *
 * @property chapterIndex 所属章节索引
 * @property pageIndex 当前物理页在章节内的分页索引（从 0 开始）
 * @property totalPagesInChapter 章节在当前排版条件下的总物理页数
 * @property blocks 当前物理页面容纳的富文本块列表
 * @property startCharOffset 页面首个字符在章节内的绝对偏移（包含，闭区间起始）
 * @property endCharOffset 页面最后一个字符在章节内的绝对偏移（不包含，开区间结束，即 `[startCharOffset, endCharOffset)`）
 */
data class ReaderPage(
    val chapterIndex: Int,
    val pageIndex: Int,
    val totalPagesInChapter: Int,
    val blocks: List<ReaderBlock>,
    val startCharOffset: Int,
    val endCharOffset: Int
)
