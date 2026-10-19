package com.dollchestra.aperire.domain.model

/**
 * 一次连续阅读行为的时间区间。
 *
 * [startedAt] 与 [endedAt] 均为墙钟毫秒；时长恒等于二者之差，不额外冗余存储。
 */
data class ReadingSession(
    val id: Long = 0,
    val bookId: Long,
    val startedAt: Long,
    val endedAt: Long,
    val startChapterIndex: Int,
    val endChapterIndex: Int
)
