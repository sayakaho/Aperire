package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import kotlinx.coroutines.withTimeoutOrNull

private const val SCROLL_GUARD_PREWARM_WINDOW_MS = 32L

private enum class ScrollGuardOutcome {
    Lifted,
    Scrolled,
}

/**
 * 监听非消费式的初始按下（ACTION_DOWN）事件，在手指抬起触发点击前执行投机预热，
 * 不消耗任何触摸事件，完全保留水波纹与列表滚动手势。
 * [guardScroll] 为 true 时适用于可滚动列表项：在窗口内若检测到手指移动超过系统 touchSlop 则判定为滑动并跳过预热，
 * 若提前抬手点击或静止超过窗口阈值则立即触发。
 */
fun Modifier.onPressDownPrewarm(
    onPressDown: (() -> Unit)?,
    guardScroll: Boolean = false,
): Modifier = if (onPressDown == null) {
    this
} else {
    this then PressDownPrewarmElement(
        onPressDown = onPressDown,
        guardScroll = guardScroll,
    )
}

private class PressDownPrewarmElement(
    private val onPressDown: () -> Unit,
    private val guardScroll: Boolean,
) : ModifierNodeElement<PressDownPrewarmNode>() {

    override fun create(): PressDownPrewarmNode = PressDownPrewarmNode(
        onPressDown = onPressDown,
        guardScroll = guardScroll,
    )

    override fun update(node: PressDownPrewarmNode) {
        node.onPressDown = onPressDown
        node.guardScroll = guardScroll
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "onPressDownPrewarm"
        properties["guardScroll"] = guardScroll
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PressDownPrewarmElement) return false
        return onPressDown === other.onPressDown && guardScroll == other.guardScroll
    }

    override fun hashCode(): Int {
        var result = System.identityHashCode(onPressDown)
        result = 31 * result + guardScroll.hashCode()
        return result
    }
}

private class PressDownPrewarmNode(
    var onPressDown: () -> Unit,
    var guardScroll: Boolean,
) : DelegatingNode() {

    init {
        delegate(
            SuspendingPointerInputModifierNode {
                val touchSlopSq = viewConfiguration.touchSlop * viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (down.isConsumed) return@awaitEachGesture
                    if (!guardScroll) {
                        onPressDown()
                        return@awaitEachGesture
                    }

                    val outcome = withTimeoutOrNull(SCROLL_GUARD_PREWARM_WINDOW_MS) {
                        awaitScrollGuardOutcome(down, touchSlopSq)
                    }
                    val shouldTrigger = when (outcome) {
                        ScrollGuardOutcome.Lifted -> true
                        ScrollGuardOutcome.Scrolled -> false
                        null -> currentEvent.changes.any { it.id == down.id && it.pressed }
                    }
                    if (shouldTrigger) {
                        onPressDown()
                    }
                }
            }
        )
    }
}

private suspend fun AwaitPointerEventScope.awaitScrollGuardOutcome(
    down: PointerInputChange,
    touchSlopSq: Float,
): ScrollGuardOutcome {
    val downPos = down.position
    while (true) {
        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
        val pointer = event.changes.firstOrNull { it.id == down.id }
        if (pointer == null || !pointer.pressed) {
            return ScrollGuardOutcome.Lifted
        }
        val movedBeyondSlop = (pointer.position - downPos).getDistanceSquared() > touchSlopSq
        if (pointer.isConsumed || movedBeyondSlop) {
            return ScrollGuardOutcome.Scrolled
        }
    }
}
