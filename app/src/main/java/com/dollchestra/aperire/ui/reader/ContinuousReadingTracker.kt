package com.dollchestra.aperire.ui.reader

/**
 * 连续有效阅读计时与单调递增已读进度判定器。
 *
 * 承担阅读进度防回退契约：仅当用户在当前书籍中的连续活跃阅读时长达到 [minContinuousMs] 阈值，
 * 且候选进度在全局百分比维度严格后置时，才允许推进并提交已读位置（Read Progress）。
 * 当发生目录跳转、离开阅读器或切换章节跨度过大时重置连续时间窗口。
 *
 * 属于 ViewModel 内部瞬态辅助计算器，由 [ReaderViewModel] 持有并调用，非线程安全（约束在主线程或协程单流调度）。
 *
 * @property minContinuousMs 判定为有效阅读所需的最小连续停留时长（毫秒，默认 30,000ms）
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
     * 恢复已有持久化已读进度作为单调判定基线。
     *
     * @param chapterIndex 历史记录的已读章节索引
     * @param charOffset 历史记录的已读字符偏移量
     * @param chapterProgress 历史记录的章内浮点阅读进度
     * @param progressPercent 历史记录的全局阅读百分比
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
     * 重置并重新开始连续阅读时间窗口。
     *
     * @param now 当前物理时钟时间戳（毫秒）
     * @param active 是否处于活跃阅读状态；为 false 时停止计时（如页面挂起或离开阅读器）
     */
    fun restartContinuousWindow(now: Long, active: Boolean = true) {
        continuousStartedAt = if (active) now else null
    }

    /**
     * 查询当前连续阅读停留时长是否已满足有效判定阈值。
     *
     * @param now 当前物理时钟时间戳（毫秒）
     * @return 若连续活跃时长达到或超过 [minContinuousMs] 则返回 true
     */
    fun isContinuousReadingQualified(now: Long): Boolean {
        val startedAt = continuousStartedAt ?: return false
        return now - startedAt >= minContinuousMs
    }

    /**
     * 尝试将当前候选进度提交为已读进度。
     *
     * 只有在阅读时长达标且全局百分比严格大于现有记录时才执行推进并更新内部锚点。
     *
     * @param now 当前物理时钟时间戳（毫秒）
     * @param chapterIndex 候选章节索引
     * @param charOffset 候选字符偏移量
     * @param chapterProgress 候选章内浮点阅读进度
     * @param progressPercent 候选全局阅读百分比
     * @return 若满足提交判定并成功推进了已读基线则返回 true，否则返回 false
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
