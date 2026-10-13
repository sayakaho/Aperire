package com.dollchestra.aperire.domain.reader.math

/**
 * 72dp 边界过冲阻尼与拉满进度物理算法 (L1 Stateless Math)
 *
 * 统一收敛原生 WebView 与 Native 封面的过冲阻尼计算，杜绝参数漂移与重复造轮子。
 * 纯 Kotlin JVM 算法，零平台框架依赖。
 */
object DampedOverscrollMath {

    /** 阻尼拉满触发阈值 (72dp) */
    const val THRESHOLD_DP: Float = 72f

    /** 允许的最大拉扯过冲系数 (120% 粘滞夹紧) */
    const val MAX_PULL_FACTOR: Float = 1.20f

    /** 进度最大输出上限 (1.20x，允许轻微弹性超额形变) */
    const val MAX_PROGRESS: Float = 1.20f

    /** 摩擦力下限 (最低打 1.5 折) */
    const val MIN_FRICTION: Float = 0.15f

    /** 阻尼线性衰减区间放大系数 */
    const val DECAY_RANGE_FACTOR: Float = 1.50f

    /**
     * 根据设备屏幕密度与 DP 阈值计算像素阈值
     */
    fun thresholdPx(density: Float, thresholdDp: Float = THRESHOLD_DP): Float = thresholdDp * density

    /**
     * 根据像素阈值计算最大粘滞拉动距离
     */
    fun maxPullPx(thresholdPx: Float): Float = thresholdPx * MAX_PULL_FACTOR

    /**
     * 根据当前累积位移计算归一化拉动进度 (0.0 ~ 1.20)
     */
    fun progress(accumulatedPx: Float, thresholdPx: Float): Float {
        if (thresholdPx <= 0f) return 0f
        return (accumulatedPx / thresholdPx).coerceIn(0f, MAX_PROGRESS)
    }

    /**
     * 计算阻尼物理摩擦力系数 (随累积位移增加而逐渐阻尼粘滞，最低打 1.5 折)
     */
    fun calculateFriction(accumulatedPx: Float, thresholdPx: Float): Float {
        if (thresholdPx <= 0f) return 1.0f
        val ratio = (accumulatedPx / (thresholdPx * DECAY_RANGE_FACTOR)).coerceIn(0f, 1f)
        return (1f - ratio).coerceAtLeast(MIN_FRICTION)
    }

    /**
     * 判断阻尼滑动方向是否为上一章动作 (统一 JS Bridge 与 Native 过冲方向标识)
     */
    fun isPrevDirection(direction: String): Boolean =
        direction == "prev" || direction == "right" || direction == "down"

    /**
     * 判断阻尼滑动方向是否为下一章动作
     */
    fun isNextDirection(direction: String): Boolean =
        direction == "next" || direction == "left" || direction == "up"
}
