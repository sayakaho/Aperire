package com.dollchestra.aperire.domain.reader.math

/**
 * 72dp 边界过冲阻尼与拉满进度物理算法 (L1 Stateless Math)。
 *
 * 统一收敛 Web Reader 与 Native 封面的过冲阻尼计算，杜绝参数漂移与重复实现。
 * 纯 Kotlin 无状态算法，零平台框架依赖。
 */
object DampedOverscrollMath {

    const val THRESHOLD_DP: Float = 72f
    const val MAX_PULL_FACTOR: Float = 1.20f
    const val MAX_PROGRESS: Float = 1.20f
    const val MIN_FRICTION: Float = 0.15f
    const val DECAY_RANGE_FACTOR: Float = 1.50f

    /**
     * 根据设备屏幕密度与 DP 阈值计算实际物理像素阈值，对非正数与非有限浮点数安全归零。
     */
    fun thresholdPx(density: Float, thresholdDp: Float = THRESHOLD_DP): Float {
        if (!density.isFinite() || !thresholdDp.isFinite() || density <= 0f || thresholdDp <= 0f) {
            return 0f
        }
        return thresholdDp * density
    }

    /**
     * 根据像素阈值计算允许拉动的最大粘滞物理距离上限。
     */
    fun maxPullPx(thresholdPx: Float): Float {
        if (!thresholdPx.isFinite() || thresholdPx <= 0f) return 0f
        return thresholdPx * MAX_PULL_FACTOR
    }

    /**
     * 根据当前累积物理位移计算归一化拉动进度，夹紧在 `[0.0f, MAX_PROGRESS]` 区间内（达到 1.0f 触发换章）。
     */
    fun progress(accumulatedPx: Float, thresholdPx: Float): Float {
        if (!accumulatedPx.isFinite() || !thresholdPx.isFinite() || thresholdPx <= 0f) return 0f
        return (accumulatedPx / thresholdPx).coerceIn(0f, MAX_PROGRESS)
    }

    /**
     * 计算随累积位移增加而线性衰减的动态摩擦力系数 `[MIN_FRICTION, 1.0f]`。
     */
    fun calculateFriction(accumulatedPx: Float, thresholdPx: Float): Float {
        if (!accumulatedPx.isFinite() || !thresholdPx.isFinite() || thresholdPx <= 0f) return 1.0f
        val ratio = (accumulatedPx.coerceAtLeast(0f) / (thresholdPx * DECAY_RANGE_FACTOR)).coerceIn(0f, 1f)
        return (1f - ratio).coerceAtLeast(MIN_FRICTION)
    }

    /**
     * 判断阻尼滑动方向是否对应上一章翻页意图（兼容 JS Bridge 与 Native 方向标识）。
     */
    fun isPrevDirection(direction: String): Boolean {
        val clean = direction.trim()
        return clean.equals("prev", ignoreCase = true) ||
            clean.equals("right", ignoreCase = true) ||
            clean.equals("down", ignoreCase = true)
    }

    /**
     * 判断阻尼滑动方向是否对应下一章翻页意图。
     */
    fun isNextDirection(direction: String): Boolean {
        val clean = direction.trim()
        return clean.equals("next", ignoreCase = true) ||
            clean.equals("left", ignoreCase = true) ||
            clean.equals("up", ignoreCase = true)
    }
}
