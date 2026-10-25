package com.dollchestra.aperire.domain.reader

import kotlin.math.tanh

/**
 * 边界过冲阻尼与拉满进度物理计算：采用闭式双曲渐近阻尼映射（tanh），
 * 消除离散欧拉积分带来的手速击穿、帧率敏感与微颤漂移。
 */
object DampedOverscrollMath {

    const val THRESHOLD_DP: Float = 72f
    const val MAX_PULL_FACTOR: Float = 1.20f

    fun thresholdPx(density: Float, thresholdDp: Float = THRESHOLD_DP): Float {
        if (!density.isFinite() || !thresholdDp.isFinite() || density <= 0f || thresholdDp <= 0f) {
            return 0f
        }
        return (thresholdDp * density).takeIf { it.isFinite() } ?: 0f
    }

    fun maxPullPx(thresholdPx: Float): Float {
        if (!thresholdPx.isFinite() || thresholdPx <= 0f) return 0f
        return (thresholdPx * MAX_PULL_FACTOR).takeIf { it.isFinite() } ?: 0f
    }

    /**
     * 闭式双曲渐近阻尼映射：f(x) = maxPull * tanh(x / maxPull)。
     * 原点 1:1 跟手（f'(0) = 1.0），在 rawPullPx ≈ 1.44 * thresholdPx 处达到 100% 换章阈值。
     */
    fun dampedOffset(rawPullPx: Float, thresholdPx: Float): Float {
        val limit = maxPullPx(thresholdPx)
        if (limit <= 0f || !rawPullPx.isFinite() || rawPullPx <= 0f) return 0f
        val ratio = (rawPullPx / limit).toDouble()
        val damped = limit.toDouble() * tanh(ratio)
        return damped.toFloat().coerceIn(0f, limit)
    }

    fun progress(rawPullPx: Float, thresholdPx: Float): Float {
        if (!rawPullPx.isFinite() || !thresholdPx.isFinite() || thresholdPx <= 0f || rawPullPx <= 0f) return 0f
        return dampedOffset(rawPullPx, thresholdPx) / thresholdPx
    }
}

/**
 * 依据视口归一化坐标 `[0f, 1f]` 与手势布局配置裁决点击动作。
 */
object ReaderTapZoneMath {

    const val DEFAULT_ZONE_MARGIN: Float = 0.30f
    const val EDGE_ZONE_MARGIN: Float = 0.15f
    const val DEFAULT_GRID_DIVIDER_1: Float = 1f / 3f
    const val DEFAULT_GRID_DIVIDER_2: Float = 2f / 3f

    private const val GRID_COLUMNS: Int = 3

    fun resolveTapAction(
        fractionX: Float,
        fractionY: Float,
        layout: TapZoneLayout,
        tapSidesToTurn: Boolean = true,
        swapTapZones: Boolean = false,
        oneHandedMode: Boolean = false,
        isRtl: Boolean = false,
        customGridX1: Float = DEFAULT_GRID_DIVIDER_1,
        customGridX2: Float = DEFAULT_GRID_DIVIDER_2,
        customGridY1: Float = DEFAULT_GRID_DIVIDER_1,
        customGridY2: Float = DEFAULT_GRID_DIVIDER_2,
        customGridActions: List<ReaderTapAction> = emptyList()
    ): ReaderTapAction {
        if (!tapSidesToTurn || !fractionX.isFinite() || !fractionY.isFinite()) {
            return ReaderTapAction.ToggleControls
        }

        val clampedX = fractionX.coerceIn(0f, 1f)
        val clampedY = fractionY.coerceIn(0f, 1f)

        val (leftAction, rightAction) = if (isRtl) {
            ReaderTapAction.NextPage to ReaderTapAction.PrevPage
        } else {
            ReaderTapAction.PrevPage to ReaderTapAction.NextPage
        }

        val baseAction = when (layout) {
            TapZoneLayout.LeftRight -> when {
                clampedX < DEFAULT_ZONE_MARGIN -> leftAction
                clampedX > (1f - DEFAULT_ZONE_MARGIN) -> rightAction
                else -> ReaderTapAction.ToggleControls
            }
            TapZoneLayout.UpDown -> when {
                clampedY < DEFAULT_ZONE_MARGIN -> ReaderTapAction.PrevPage
                clampedY > (1f - DEFAULT_ZONE_MARGIN) -> ReaderTapAction.NextPage
                else -> ReaderTapAction.ToggleControls
            }
            TapZoneLayout.EdgeOnly -> when {
                clampedX < EDGE_ZONE_MARGIN -> leftAction
                clampedX > (1f - EDGE_ZONE_MARGIN) -> rightAction
                else -> ReaderTapAction.ToggleControls
            }
            TapZoneLayout.Custom -> {
                val x1 = if (customGridX1.isFinite()) customGridX1.coerceIn(0f, 1f) else DEFAULT_GRID_DIVIDER_1
                val x2 = if (customGridX2.isFinite()) customGridX2.coerceIn(0f, 1f) else DEFAULT_GRID_DIVIDER_2
                val y1 = if (customGridY1.isFinite()) customGridY1.coerceIn(0f, 1f) else DEFAULT_GRID_DIVIDER_1
                val y2 = if (customGridY2.isFinite()) customGridY2.coerceIn(0f, 1f) else DEFAULT_GRID_DIVIDER_2

                val col = when {
                    clampedX < x1 -> 0
                    clampedX < x2 -> 1
                    else -> 2
                }
                val row = when {
                    clampedY < y1 -> 0
                    clampedY < y2 -> 1
                    else -> 2
                }
                val index = row * GRID_COLUMNS + col
                customGridActions.getOrElse(index) { ReaderTapAction.ToggleControls }
            }
        }

        if (baseAction == ReaderTapAction.ToggleControls) {
            return ReaderTapAction.ToggleControls
        }

        return when {
            oneHandedMode -> ReaderTapAction.NextPage
            swapTapZones -> when (baseAction) {
                ReaderTapAction.PrevPage -> ReaderTapAction.NextPage
                ReaderTapAction.NextPage -> ReaderTapAction.PrevPage
                else -> baseAction
            }
            else -> baseAction
        }
    }
}
