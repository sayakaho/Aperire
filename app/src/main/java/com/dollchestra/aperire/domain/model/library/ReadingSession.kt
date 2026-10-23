package com.dollchestra.aperire.domain.model.library

/**
 * 一次连续阅读行为的时间区间与统计数据。
 */
data class ReadingSession(
    val id: Long = 0,
    val bookId: Long,
    val startedAt: Long,
    val endedAt: Long,
    val activeDurationMs: Long = 0L,
    val readCharCount: Long = 0L,
    val startChapterIndex: Int,
    val endChapterIndex: Int
)
