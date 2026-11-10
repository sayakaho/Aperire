package com.dollchestra.aperire.ui.reader

/**
 * 单调递增已读进度判定器与连续阅读阈值校验器。
 *
 * 连续阅读窗口起点由 [ReaderViewModel] 的会话状态机作为单一权威源传入；
 * 仅当外部传入的 [continuousWindowStartedAt] 非空且连续停留达到 [minContinuousMs] 阈值、
 * 同时候选全局百分比严格后置时，才允许推进并记录内部已读基线。
 */
class ContinuousReadingTracker(
    private val minContinuousMs: Long = DEFAULT_MIN_CONTINUOUS_MS
) {
    companion object {
        const val DEFAULT_MIN_CONTINUOUS_MS = 30_000L
    }

    private var chapterIndex: Int = 0
    private var charOffset: Int = 0
    private var chapterProgress: Float = 0f
    private var progressPercent: Float = 0f

    val readChapterIndex: Int get() = chapterIndex
    val readCharOffset: Int get() = charOffset
    val readChapterProgress: Float get() = chapterProgress
    val readProgressPercent: Float get() = progressPercent

    fun restore(
        chapterIndex: Int,
        charOffset: Int,
        chapterProgress: Float,
        progressPercent: Float
    ) {
        this.chapterIndex = chapterIndex
        this.charOffset = charOffset
        this.chapterProgress = chapterProgress
        this.progressPercent = progressPercent
    }

    fun isContinuousReadingQualified(
        continuousWindowStartedAt: Long?,
        now: Long
    ): Boolean {
        val startedAt = continuousWindowStartedAt ?: return false
        return now - startedAt >= minContinuousMs
    }

    fun tryCommit(
        continuousWindowStartedAt: Long?,
        now: Long,
        chapterIndex: Int,
        charOffset: Int,
        chapterProgress: Float,
        progressPercent: Float
    ): Boolean {
        if (!isContinuousReadingQualified(continuousWindowStartedAt, now)) return false
        if (!(progressPercent > this.progressPercent)) return false

        this.chapterIndex = chapterIndex
        this.charOffset = charOffset
        this.chapterProgress = chapterProgress
        this.progressPercent = progressPercent
        return true
    }
}
