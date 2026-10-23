package com.dollchestra.aperire.domain.model.book

/**
 * 书籍阅读进度双轨模型。
 *
 * - `resume*`：最后一次交互停留位置，用于下次打开时精确无缝续读；
 * - `read*`：实质连续阅读到达的最远进度，单调不减，用于书架与详情页完成度统计。
 */
data class ReadingProgress(
    val bookId: Long,
    val resumeChapterIndex: Int,
    val resumeCharOffset: Int,
    val resumeChapterProgress: Float = 0f,
    val resumeProgressPercent: Float,
    val readChapterIndex: Int = 0,
    val readCharOffset: Int = 0,
    val readChapterProgress: Float = 0f,
    val readProgressPercent: Float = 0f,
    val updatedAt: Long = System.currentTimeMillis()
)
