package com.dollchestra.aperire.domain.reader

import kotlin.math.abs

/**
 * 主动跳转前记录的阅读位置锚点，用于右侧边栏足迹与“返回位置”回溯。
 */
data class ReadingAnchor(
    val chapterIndex: Int,
    val chapterTitle: String,
    val charOffset: Int,
    val chapterProgress: Float,
    val progressPercent: Float,
    val snippet: String = "",
    val lastVisitedAtMs: Long = 0L
)

/**
 * 纯值语义的短期双向阅读足迹列表（最新优先，内置容量上限、近似位置去重与 5 分钟 TTL 滑动过期）。
 */
object ReadingJumpHistory {
    const val MAX_HISTORY_SIZE = 10
    const val DEFAULT_NODE_TTL_MS = 5 * 60 * 1000L
    const val AUTO_HIDE_TIMEOUT_MS = 7_000L
    private const val DUPLICATE_OFFSET_THRESHOLD = 2
    private const val DUPLICATE_PROGRESS_THRESHOLD = 0.02f

    fun pruneExpired(
        history: List<ReadingAnchor>,
        nowMs: Long,
        ttlMs: Long = DEFAULT_NODE_TTL_MS
    ): List<ReadingAnchor> {
        if (history.isEmpty() || ttlMs <= 0L) return if (ttlMs <= 0L) emptyList() else history
        return history.filter { anchor ->
            anchor.lastVisitedAtMs <= 0L || (nowMs - anchor.lastVisitedAtMs) < ttlMs
        }
    }

    fun record(
        history: List<ReadingAnchor>,
        anchor: ReadingAnchor,
        nowMs: Long,
        maxSize: Int = MAX_HISTORY_SIZE,
        ttlMs: Long = DEFAULT_NODE_TTL_MS
    ): List<ReadingAnchor> {
        if (maxSize <= 0) return emptyList()
        val active = pruneExpired(history, nowMs, ttlMs)
        val deduplicated = active.filterNot { isEquivalentLocation(it, anchor) }
        val stamped = anchor.copy(lastVisitedAtMs = nowMs)
        return (listOf(stamped) + deduplicated).take(maxSize)
    }

    /**
     * 选中足迹列表中的目标项并执行双向记录：移除已到达的目标副本，同时将离开前的当前位置刷新到列表顶部。
     */
    fun select(
        history: List<ReadingAnchor>,
        targetIndex: Int,
        currentAnchor: ReadingAnchor?,
        nowMs: Long,
        maxSize: Int = MAX_HISTORY_SIZE,
        ttlMs: Long = DEFAULT_NODE_TTL_MS
    ): Pair<ReadingAnchor?, List<ReadingAnchor>> {
        val active = pruneExpired(history, nowMs, ttlMs)
        val target = active.getOrNull(targetIndex) ?: return null to active
        val remaining = active.filterIndexed { index, anchor ->
            index != targetIndex && !isEquivalentLocation(anchor, target)
        }
        val next = if (currentAnchor != null && !isEquivalentLocation(currentAnchor, target)) {
            val deduplicated = remaining.filterNot { isEquivalentLocation(it, currentAnchor) }
            (listOf(currentAnchor.copy(lastVisitedAtMs = nowMs)) + deduplicated).take(maxSize)
        } else {
            remaining.take(maxSize)
        }
        return target to next
    }

    fun nextExpirationDelayMs(
        history: List<ReadingAnchor>,
        nowMs: Long,
        ttlMs: Long = DEFAULT_NODE_TTL_MS
    ): Long? {
        if (history.isEmpty() || ttlMs <= 0L) return null
        val earliestTimestamp = history
            .asSequence()
            .map { it.lastVisitedAtMs }
            .filter { it > 0L }
            .minOrNull() ?: return null
        return ((earliestTimestamp + ttlMs) - nowMs).coerceAtLeast(0L)
    }

    fun isEquivalentLocation(a: ReadingAnchor, b: ReadingAnchor): Boolean {
        if (a.chapterIndex != b.chapterIndex) return false
        return abs(a.charOffset - b.charOffset) <= DUPLICATE_OFFSET_THRESHOLD &&
            abs(a.chapterProgress - b.chapterProgress) < DUPLICATE_PROGRESS_THRESHOLD
    }
}
