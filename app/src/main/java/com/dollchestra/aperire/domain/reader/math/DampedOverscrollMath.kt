package com.dollchestra.aperire.domain.reader.math

/**
 * 72dp 边界过冲阻尼与拉满进度物理算法 (L1 Stateless Math)。
 *
 * 统一收敛 Web Reader 与 Native 封面的过冲阻尼计算，杜绝参数漂移与重复实现。
 * 纯 Kotlin JVM 无状态算法，零平台框架依赖。
 */
object DampedOverscrollMath {

    /** 阻尼拉满触发阈值 (72dp) */
    const val THRESHOLD_DP: Float = 72f

    /** 允许的最大拉扯过冲系数 (120% 粘滞夹紧) */
    const val MAX_PULL_FACTOR: Float = 1.20f

    /** 进度最大输出上限 (1.20x，允许轻微弹性超额形变) */
    const val MAX_PROGRESS: Float = 1.20f

    /** 摩擦力下限 (最低打 1.5 折，保持最少位移跟手性) */
    const val MIN_FRICTION: Float = 0.15f

    /** 阻尼线性衰减区间放大系数 */
    const val DECAY_RANGE_FACTOR: Float = 1.50f

    /**
     * 根据设备屏幕密度与 DP 阈值计算实际物理像素阈值。
     *
     * @param density 设备屏幕显示密度比例 (DisplayMetrics.density)
     * @param thresholdDp 设定的 DP 阈值，默认取标准 [THRESHOLD_DP]
     * @return 换算后的像素阈值 (px)
     */
    fun thresholdPx(density: Float, thresholdDp: Float = THRESHOLD_DP): Float = thresholdDp * density

    /**
     * 根据像素阈值计算允许拉动的最大粘滞物理距离上限。
     *
     * @param thresholdPx 基础像素阈值
     * @return 夹紧后的最大物理位移上限 (px)
     */
    fun maxPullPx(thresholdPx: Float): Float = thresholdPx * MAX_PULL_FACTOR

    /**
     * 根据当前累积物理位移计算归一化拉动进度，夹紧在 [0.0, 1.20] 区间内。
     *
     * @param accumulatedPx 触摸累积位移 (px)
     * @param thresholdPx 判定为拉满的基础像素阈值
     * @return 归一化进度值 [0.0f, 1.20f]，达到 1.0f 即代表触发换章
     */
    fun progress(accumulatedPx: Float, thresholdPx: Float): Float {
        if (thresholdPx <= 0f) return 0f
        return (accumulatedPx / thresholdPx).coerceIn(0f, MAX_PROGRESS)
    }

    /**
     * 计算阻尼物理摩擦力系数（随累积位移增加而逐渐阻尼粘滞衰减，下限为 [MIN_FRICTION]）。
     *
     * @param accumulatedPx 当前已累积拉动像素位移
     * @param thresholdPx 基础像素阈值
     * @return 动态摩擦力系数 [0.15f, 1.0f]
     */
    fun calculateFriction(accumulatedPx: Float, thresholdPx: Float): Float {
        if (thresholdPx <= 0f) return 1.0f
        val ratio = (accumulatedPx.coerceAtLeast(0f) / (thresholdPx * DECAY_RANGE_FACTOR)).coerceIn(0f, 1f)
        return (1f - ratio).coerceAtLeast(MIN_FRICTION)
    }

    /**
     * 判断阻尼滑动方向是否对应上一章翻页意图（统一 JS Bridge 与 Native 过冲方向标识）。
     *
     * @param direction 原始方向标识字符串（如 "prev"、"right"、"down"）
     * @return 若对应上一章动作返回 true，否则返回 false
     */
    fun isPrevDirection(direction: String): Boolean =
        direction == "prev" || direction == "right" || direction == "down"

    /**
     * 判断阻尼滑动方向是否对应下一章翻页意图。
     *
     * @param direction 原始方向标识字符串（如 "next"、"left"、"up"）
     * @return 若对应下一章动作返回 true，否则返回 false
     */
    fun isNextDirection(direction: String): Boolean =
        direction == "next" || direction == "left" || direction == "up"
}
