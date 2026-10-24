package com.dollchestra.aperire.domain.reader.math

/**
 * 边界过冲阻尼与拉满进度物理算法 (L1 Stateless Math)。
 *
 * 统一收敛 Web Reader 与 Native 封面的过冲阻尼计算，杜绝参数漂移与重复实现。
 * 纯 Kotlin 无状态算法，零平台框架依赖。
 */
object DampedOverscrollMath {

    const val THRESHOLD_DP: Float = 72f
    const val MAX_PULL_FACTOR: Float = 1.20f
    const val MAX_PROGRESS: Float = 1.20f
    const val MIN_FRICTION: Float = 0.15f

    /**
     * 根据设备屏幕密度与 DP 阈值计算实际物理像素阈值，对非正数与非有限浮点数安全归零。
     */
    fun thresholdPx(density: Float, thresholdDp: Float = THRESHOLD_DP): Float {
        if (!density.isFinite() || !thresholdDp.isFinite() || density <= 0f || thresholdDp <= 0f) {
            return 0f
        }
        val result = thresholdDp * density
        return if (result.isFinite()) result else 0f
    }

    /**
     * 根据像素阈值计算允许拉动的最大粘滞物理距离上限（视觉位移上限）。
     */
    fun maxPullPx(thresholdPx: Float): Float {
        if (!thresholdPx.isFinite() || thresholdPx <= 0f) return 0f
        val result = thresholdPx * MAX_PULL_FACTOR
        return if (result.isFinite()) result else 0f
    }

    /**
     * 根据当前视觉阻尼位移计算随拉伸增加而线性衰减的瞬时动态摩擦力系数 `[MIN_FRICTION, 1.0f]`。
     *
     * 消除死区：在视觉上限 `[0, maxPullPx]` 区间内平滑线性映射到 `[1.0f, MIN_FRICTION]`。
     *
     * @param dampedOffsetPx 当前累积视觉阻尼位移（已施加过摩擦力的距离）
     * @param thresholdPx 触发换章的物理像素阈值
     */
    fun calculateFriction(dampedOffsetPx: Float, thresholdPx: Float): Float {
        if (!dampedOffsetPx.isFinite() || !thresholdPx.isFinite() || thresholdPx <= 0f) return 1.0f
        val maxPull = maxPullPx(thresholdPx)
        if (maxPull <= 0f) return 1.0f

        val ratio = (dampedOffsetPx.coerceAtLeast(0f) / maxPull).coerceIn(0f, 1f)
        return 1.0f - ratio * (1.0f - MIN_FRICTION)
    }

    /**
     * 单步非对称阻尼步进计算：
     * - 正向拉伸（[rawDeltaPx] > 0）：应用动态摩擦力系数衰减；
     * - 反向推回（[rawDeltaPx] < 0）：1:1 即刻原速响应，杜绝回退滞后感；
     * - 自动在 `[0f, maxPullPx]` 区间安全夹紧。
     *
     * 作为跨端（Compose Canvas / Chromium WebView）统一执行的 SSOT 步进函数。
     */
    fun stepDampedOffset(currentDampedPx: Float, rawDeltaPx: Float, thresholdPx: Float): Float {
        if (!currentDampedPx.isFinite() || !rawDeltaPx.isFinite() || !thresholdPx.isFinite() || thresholdPx <= 0f) {
            return 0f
        }
        val effectiveDelta = if (rawDeltaPx > 0f) {
            rawDeltaPx * calculateFriction(currentDampedPx, thresholdPx)
        } else {
            rawDeltaPx
        }
        val limit = maxPullPx(thresholdPx)
        return (currentDampedPx + effectiveDelta).coerceIn(0f, limit)
    }

    /**
     * 根据当前视觉阻尼位移计算归一化拉动进度，夹紧在 `[0.0f, MAX_PROGRESS]` 区间内（达到 1.0f 触发换章）。
     *
     * @param dampedOffsetPx 当前累积视觉阻尼位移
     */
    fun progress(dampedOffsetPx: Float, thresholdPx: Float): Float {
        if (!dampedOffsetPx.isFinite() || !thresholdPx.isFinite() || thresholdPx <= 0f) return 0f
        return (dampedOffsetPx / thresholdPx).coerceIn(0f, MAX_PROGRESS)
    }
}
