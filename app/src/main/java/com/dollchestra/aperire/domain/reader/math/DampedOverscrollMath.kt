package com.dollchestra.aperire.domain.reader.math

import kotlin.math.tanh

/**
 * 边界过冲阻尼与拉满进度物理算法 (L1 Stateless Math)。
 *
 * 采用无状态闭式双曲渐近阻尼映射（Closed-form Hyperbolic Damping），
 * 彻底消除离散欧拉积分带来的手速击穿、帧率敏感与非对称微颤棘轮漂移。
 * 纯 Kotlin 无状态算法，零平台框架依赖。
 */
object DampedOverscrollMath {

    const val THRESHOLD_DP: Float = 72f
    const val MAX_PULL_FACTOR: Float = 1.20f

    /**
     * 根据设备屏幕密度与 DP 阈值计算实际物理像素阈值，对非正数与非有限浮点数安全归零。
     */
    fun thresholdPx(density: Float, thresholdDp: Float = THRESHOLD_DP): Float {
        if (!density.isFinite() || !thresholdDp.isFinite() || density <= 0f || thresholdDp <= 0f) {
            return 0f
        }
        return (thresholdDp * density).takeIf { it.isFinite() } ?: 0f
    }

    /**
     * 根据像素阈值计算允许拉动的最大粘滞物理距离上限（视觉位移上限）。
     */
    fun maxPullPx(thresholdPx: Float): Float {
        if (!thresholdPx.isFinite() || thresholdPx <= 0f) return 0f
        return (thresholdPx * MAX_PULL_FACTOR).takeIf { it.isFinite() } ?: 0f
    }

    /**
     * 闭式双曲渐近阻尼映射函数：将手指越界原始累积位移 [rawPullPx] 映射为视觉形变位移。
     *
     * 物理特性：
     * - 原点 1:1 跟手：f(0) = 0，初始导数 f'(0) = 1.0；
     * - 舒适触发区：在 rawPullPx ≈ 1.44 * thresholdPx 处视觉位移达到 thresholdPx（进度 100%）；
     * - 平滑无硬墙：随原始拉力持续增加渐近趋向于 maxPullPx，零速度硬截断感；
     * - 零微颤漂移：静态悬停微颤对称响应，彻底消除增量积分的单向负漂移。
     *
     * @param rawPullPx 从越界起点开始的手指累积原始拖拽距离（>= 0f）
     * @param thresholdPx 触发换章的物理像素阈值
     */
    fun dampedOffset(rawPullPx: Float, thresholdPx: Float): Float {
        val limit = maxPullPx(thresholdPx)
        if (limit <= 0f || !rawPullPx.isFinite() || rawPullPx <= 0f) return 0f
        val ratio = (rawPullPx / limit).toDouble()
        val damped = limit.toDouble() * tanh(ratio)
        return damped.toFloat().coerceIn(0f, limit)
    }

    /**
     * 根据原始手指拉伸距离直接推导归一化拉动进度 [0.0f, MAX_PULL_FACTOR]。
     *
     * @param rawPullPx 从越界起点开始的手指累积原始拖拽距离（>= 0f）
     * @param thresholdPx 触发换章的物理像素阈值
     */
    fun progress(rawPullPx: Float, thresholdPx: Float): Float {
        if (!rawPullPx.isFinite() || !thresholdPx.isFinite() || thresholdPx <= 0f || rawPullPx <= 0f) return 0f
        return dampedOffset(rawPullPx, thresholdPx) / thresholdPx
    }
}
