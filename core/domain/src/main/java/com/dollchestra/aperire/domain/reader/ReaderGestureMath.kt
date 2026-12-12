package com.dollchestra.aperire.domain.reader

import kotlin.math.tanh

/**
 * 阻尼拉动切章物理方向枚举（与书写方向解耦；通过 [isNextChapter] 映射语义）。
 */
enum class DampedPullDirection {
    /** 触底向上拉动（居中靠底）。 */
    Up,

    /** 触顶向下拉动（居中靠顶）。 */
    Down,

    /** 触右边缘向左拉动（垂直居中靠右）。 */
    Left,

    /** 触左边缘向右拉动（垂直居中靠左）。 */
    Right;

    val isVertical: Boolean
        get() = this == Up || this == Down

    val isPositiveEdge: Boolean
        get() = this == Up || this == Left

    fun isNextChapter(isRtl: Boolean = false): Boolean = when (this) {
        Up -> true
        Down -> false
        Left -> !isRtl
        Right -> isRtl
    }
}

/**
 * 边界过冲阻尼与拉满进度物理计算：采用闭式双曲渐近阻尼映射（tanh），
 * 消除离散欧拉积分带来的手速击穿、帧率敏感与微颤漂移。
 */
object DampedOverscrollMath {

    const val THRESHOLD_DP: Float = 72f
    const val MAX_PULL_FACTOR: Float = 1.20f
    const val HAPTIC_RESET_PROGRESS: Float = 0.85f
    const val TURN_COOLDOWN_MS: Long = 500L

    fun thresholdPx(density: Float, thresholdDp: Float = THRESHOLD_DP): Float {
        if (!density.isFinite() || !thresholdDp.isFinite() || density <= 0f || thresholdDp <= 0f) {
            return 0f
        }
        return (thresholdDp * density).takeIf { it.isFinite() } ?: 0f
    }

    internal fun maxPullPx(thresholdPx: Float): Float {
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
 * 阻尼拉动单步演进结果。
 */
data class DampedPullStep(
    val isActive: Boolean,
    val direction: DampedPullDirection,
    val rawPullPx: Float,
    val dampedOffsetPx: Float,
    val deltaDampedOffsetPx: Float,
    val progress: Float,
    val shouldTriggerBoundaryHaptic: Boolean
)

/**
 * 边界阻尼拉动切章单真实源状态机。
 *
 * 统一封装全阅读器（TXT 滚动、EPUB 垂直/水平、原生封面）的原始拉伸累积、闭式双曲阻尼映射、
 * 0.85f 施密特触发器迟滞震动锁以及 500ms 切章防连跳冷却。
 */
class DampedPullTracker {
    private sealed interface PullState {
        val lastTurnAtMs: Long?

        data class Idle(
            override val lastTurnAtMs: Long? = null
        ) : PullState

        data class Active(
            val direction: DampedPullDirection,
            val rawPullPx: Float,
            val dampedOffsetPx: Float,
            val progress: Float,
            val hapticTriggered: Boolean,
            override val lastTurnAtMs: Long? = null
        ) : PullState
    }

    private var state: PullState = PullState.Idle()

    val isActive: Boolean
        get() = state is PullState.Active

    val direction: DampedPullDirection
        get() = (state as? PullState.Active)?.direction ?: DampedPullDirection.Up

    val rawPullPx: Float
        get() = (state as? PullState.Active)?.rawPullPx ?: 0f

    val dampedOffsetPx: Float
        get() = (state as? PullState.Active)?.dampedOffsetPx ?: 0f

    val progress: Float
        get() = (state as? PullState.Active)?.progress ?: 0f

    val hapticTriggered: Boolean
        get() = (state as? PullState.Active)?.hapticTriggered ?: false

    /**
     * 喂入沿拉动方向的手指原始物理像素增量（拉出为正，回推为负）。
     */
    fun onPullDelta(
        rawDeltaPx: Float,
        pullDirection: DampedPullDirection,
        thresholdPx: Float
    ): DampedPullStep {
        if (!rawDeltaPx.isFinite() || !thresholdPx.isFinite() || thresholdPx <= 0f) {
            return currentStep(deltaDamped = 0f, triggerHaptic = false)
        }

        val current = state
        val activeBase = if (current is PullState.Active && current.direction == pullDirection) {
            current
        } else {
            PullState.Active(
                direction = pullDirection,
                rawPullPx = 0f,
                dampedOffsetPx = 0f,
                progress = 0f,
                hapticTriggered = false,
                lastTurnAtMs = current.lastTurnAtMs
            )
        }

        val nextRaw = activeBase.rawPullPx + rawDeltaPx
        if (nextRaw <= 0f) {
            val prevDamped = activeBase.dampedOffsetPx
            state = PullState.Idle(lastTurnAtMs = activeBase.lastTurnAtMs)
            return DampedPullStep(
                isActive = false,
                direction = pullDirection,
                rawPullPx = 0f,
                dampedOffsetPx = 0f,
                deltaDampedOffsetPx = -prevDamped,
                progress = 0f,
                shouldTriggerBoundaryHaptic = false
            )
        }

        val prevDamped = activeBase.dampedOffsetPx
        val newDamped = DampedOverscrollMath.dampedOffset(nextRaw, thresholdPx)
        val newProgress = newDamped / thresholdPx

        val nextHapticTriggered: Boolean
        val triggerHaptic: Boolean
        if (newProgress >= TRIGGER_PROGRESS && !activeBase.hapticTriggered) {
            nextHapticTriggered = true
            triggerHaptic = true
        } else if (newProgress < DampedOverscrollMath.HAPTIC_RESET_PROGRESS && activeBase.hapticTriggered) {
            nextHapticTriggered = false
            triggerHaptic = false
        } else {
            nextHapticTriggered = activeBase.hapticTriggered
            triggerHaptic = false
        }

        state = PullState.Active(
            direction = pullDirection,
            rawPullPx = nextRaw,
            dampedOffsetPx = newDamped,
            progress = newProgress,
            hapticTriggered = nextHapticTriggered,
            lastTurnAtMs = activeBase.lastTurnAtMs
        )

        return currentStep(deltaDamped = newDamped - prevDamped, triggerHaptic = triggerHaptic)
    }

    /**
     * 手指抬起释放：裁决是否达到切章阈值并执行防抖冷却校验，随后自动复位阻尼状态。
     *
     * @return 若确认触发切章则返回对应的切章方向 [DampedPullDirection]，否则返回 null。
     */
    fun onRelease(nowMs: Long = System.currentTimeMillis()): DampedPullDirection? {
        val current = state
        val triggeredDirection = if (current is PullState.Active && current.progress >= TRIGGER_PROGRESS) {
            current.direction
        } else {
            null
        }
        val lastTurnAtMs = current.lastTurnAtMs
        val cooldownElapsed = lastTurnAtMs == null || nowMs - lastTurnAtMs > DampedOverscrollMath.TURN_COOLDOWN_MS
        if (triggeredDirection != null && cooldownElapsed) {
            state = PullState.Idle(lastTurnAtMs = nowMs)
            return triggeredDirection
        }
        state = PullState.Idle(lastTurnAtMs = lastTurnAtMs)
        return null
    }

    fun reset() {
        state = PullState.Idle(lastTurnAtMs = state.lastTurnAtMs)
    }

    private fun currentStep(deltaDamped: Float, triggerHaptic: Boolean): DampedPullStep =
        DampedPullStep(
            isActive = isActive,
            direction = direction,
            rawPullPx = rawPullPx,
            dampedOffsetPx = dampedOffsetPx,
            deltaDampedOffsetPx = deltaDamped,
            progress = progress,
            shouldTriggerBoundaryHaptic = triggerHaptic
        )

    private companion object {
        const val TRIGGER_PROGRESS: Float = 1.0f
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
            TapZoneLayout.RightHandedL -> when {
                clampedX >= DEFAULT_GRID_DIVIDER_2 || clampedY >= DEFAULT_GRID_DIVIDER_2 -> ReaderTapAction.NextPage
                clampedX >= DEFAULT_GRID_DIVIDER_1 && clampedY >= DEFAULT_GRID_DIVIDER_1 -> ReaderTapAction.ToggleControls
                else -> ReaderTapAction.PrevPage
            }
            TapZoneLayout.LeftHandedL -> when {
                clampedX < DEFAULT_GRID_DIVIDER_1 || clampedY >= DEFAULT_GRID_DIVIDER_2 -> ReaderTapAction.NextPage
                clampedX < DEFAULT_GRID_DIVIDER_2 && clampedY >= DEFAULT_GRID_DIVIDER_1 -> ReaderTapAction.ToggleControls
                else -> ReaderTapAction.PrevPage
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

        if (!baseAction.isTurnAction) {
            return baseAction
        }

        return when {
            oneHandedMode -> ReaderTapAction.NextPage
            swapTapZones -> if (baseAction == ReaderTapAction.PrevPage) {
                ReaderTapAction.NextPage
            } else {
                ReaderTapAction.PrevPage
            }
            else -> baseAction
        }
    }
}
