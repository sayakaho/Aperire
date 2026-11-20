package com.dollchestra.aperire.domain.reader

import kotlin.math.abs

/**
 * 主动跳转前记录的阅读位置锚点，用于“返回位置”历史栈回溯。
 */
data class ReadingAnchor(
    val chapterIndex: Int,
    val chapterTitle: String,
    val charOffset: Int,
    val chapterProgress: Float,
    val progressPercent: Float
)

/**
 * 纯值语义的阅读位置回溯历史栈，内置容量上限与相邻近似位置去重。
 */
object ReadingJumpHistory {
    const val MAX_HISTORY_SIZE = 20
    private const val DUPLICATE_OFFSET_THRESHOLD = 2
    private const val DUPLICATE_PROGRESS_THRESHOLD = 0.02f

    fun push(
        history: List<ReadingAnchor>,
        anchor: ReadingAnchor,
        maxSize: Int = MAX_HISTORY_SIZE
    ): List<ReadingAnchor> {
        if (maxSize <= 0) return emptyList()
        val last = history.lastOrNull()
        if (last != null && isEquivalentLocation(last, anchor)) {
            return history
        }
        val next = history + anchor
        return if (next.size > maxSize) next.drop(next.size - maxSize) else next
    }

    fun pop(history: List<ReadingAnchor>): Pair<ReadingAnchor?, List<ReadingAnchor>> {
        val last = history.lastOrNull() ?: return null to history
        return last to history.dropLast(1)
    }

    fun isEquivalentLocation(a: ReadingAnchor, b: ReadingAnchor): Boolean {
        if (a.chapterIndex != b.chapterIndex) return false
        return abs(a.charOffset - b.charOffset) <= DUPLICATE_OFFSET_THRESHOLD &&
            abs(a.chapterProgress - b.chapterProgress) < DUPLICATE_PROGRESS_THRESHOLD
    }
}
