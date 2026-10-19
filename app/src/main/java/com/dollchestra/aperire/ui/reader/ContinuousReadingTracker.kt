package com.dollchestra.aperire.ui.reader

/**
 * 已读位置判定器。
 *
 * 只有连续阅读达到 [minContinuousMs] 之后才允许提交已读位置，且候选位置必须严格靠后，
 * 保证书架与详情页展示的完成度单调不减。目录跳转与离开阅读器都会重置连续阅读计时。
 */
class ContinuousReadingTracker(
    private val minContinuousMs: Long = DEFAULT_MIN_CONTINUOUS_MS
) {
    companion object {
        const val DEFAULT_MIN_CONTINUOUS_MS = 30_000L
    }

    private var continuousStartedAt: Long? = null
    private var chapterIndex: Int = 0
    private var charOffset: Int = 0
    private var chapterProgress: Float = 0f
    private var progressPercent: Float = 0f

    val readChapterIndex: Int get() = chapterIndex
    val readCharOffset: Int get() = charOffset
    val readChapterProgress: Float get() = chapterProgress
    val readProgressPercent: Float get() = progressPercent

    /**
     * 加载既有已读位置作为基线。
     */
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

    /**
     * 重新开始连续阅读计时；[active] 为 false 时保持停止状态（如已离开阅读界面）。
     */
    fun restartContinuousWindow(now: Long, active: Boolean = true) {
        continuousStartedAt = if (active) now else null
    }

    /**
     * 是否已有足够长的连续阅读时长。
     */
    fun isContinuousReadingQualified(now: Long): Boolean {
        val startedAt = continuousStartedAt ?: return false
        return now - startedAt >= minContinuousMs
    }

    /**
     * 在连续阅读达标且候选位置更靠后时推进已读位置，返回是否发生了推进。
     */
    fun tryCommit(
        now: Long,
        chapterIndex: Int,
        charOffset: Int,
        chapterProgress: Float,
        progressPercent: Float
    ): Boolean {
        if (!isContinuousReadingQualified(now)) return false
        if (progressPercent <= this.progressPercent) return false

        this.chapterIndex = chapterIndex
        this.charOffset = charOffset
        this.chapterProgress = chapterProgress
        this.progressPercent = progressPercent
        return true
    }
}
