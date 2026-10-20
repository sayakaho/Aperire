package com.dollchestra.aperire.domain.model

/**
 * 一次连续阅读行为的时间区间与统计数据。
 *
 * [startedAt] 与 [endedAt] 均为墙钟毫秒；
 * [activeDurationMs] 为基于交互心跳累积的有效活跃阅读时长（防挂机发呆）；
 * [readCharCount] 为本次会话实际消费阅读字数。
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
