package com.dollchestra.aperire.ui.designsystem.kit

import android.view.SoundEffectConstants
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics

private const val SCROLL_GUARD_PREWARM_WINDOW_MS = 32L
private const val CARD_PRESS_GUARD_MS = 32L
const val CARD_LONG_PRESS_HOLD_MS = 228L

private enum class ScrollGuardOutcome {
    Lifted,
    Scrolled,
}

private enum class CardGestureOutcome {
    Lifted,
    Cancelled,
}

/**
 * 书架等可滚动容器内卡片的统一单段按压 + 快响应长按手势：
 * - 32ms 滚动守卫过滤滑动，静止按下即刻进入按压态并驱动水波纹；
 * - 持续按住 [CARD_LONG_PRESS_HOLD_MS]（228ms，总计 260ms）触底瞬间释放按压弹起确认并触发 [onLongClick]，
 *   随后消费至抬手以防误触点击。
 */
fun Modifier.selectableCardGesture(
    interactionSource: MutableInteractionSource,
    onPressedChange: (Boolean) -> Unit,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onPressDown: (() -> Unit)? = null,
): Modifier = this
    .semantics(mergeDescendants = true) {
        role = Role.Button
        onClick(action = {
            onClick()
            true
        })
        if (onLongClick != null) {
            onLongClick(action = {
                onLongClick()
                true
            })
        }
    }
    .then(
        SelectableCardGestureElement(
            interactionSource = interactionSource,
            onPressedChange = onPressedChange,
            onClick = onClick,
            onLongClick = onLongClick,
            onPressDown = onPressDown,
        )
    )

private class SelectableCardGestureElement(
    private val interactionSource: MutableInteractionSource,
    private val onPressedChange: (Boolean) -> Unit,
    private val onClick: () -> Unit,
    private val onLongClick: (() -> Unit)?,
    private val onPressDown: (() -> Unit)?,
) : ModifierNodeElement<SelectableCardGestureNode>() {

    override fun create(): SelectableCardGestureNode = SelectableCardGestureNode(
        interactionSource = interactionSource,
        onPressedChange = onPressedChange,
        onClick = onClick,
        onLongClick = onLongClick,
        onPressDown = onPressDown,
    )

    override fun update(node: SelectableCardGestureNode) {
        node.updateState(
            interactionSource = interactionSource,
            onPressedChange = onPressedChange,
            onClick = onClick,
            onLongClick = onLongClick,
            onPressDown = onPressDown,
        )
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "selectableCardGesture"
        properties["hasLongClick"] = onLongClick != null
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SelectableCardGestureElement) return false
        return interactionSource === other.interactionSource &&
            onPressedChange === other.onPressedChange &&
            onClick === other.onClick &&
            onLongClick === other.onLongClick &&
            onPressDown === other.onPressDown
    }

    override fun hashCode(): Int {
        var result = System.identityHashCode(interactionSource)
        result = 31 * result + System.identityHashCode(onPressedChange)
        result = 31 * result + System.identityHashCode(onClick)
        result = 31 * result + System.identityHashCode(onLongClick)
        result = 31 * result + System.identityHashCode(onPressDown)
        return result
    }
}

private class SelectableCardGestureNode(
    private var interactionSource: MutableInteractionSource,
    private var onPressedChange: (Boolean) -> Unit,
    private var onClick: () -> Unit,
    private var onLongClick: (() -> Unit)?,
    private var onPressDown: (() -> Unit)?,
) : DelegatingNode(), CompositionLocalConsumerModifierNode {

    private var activePress: PressInteraction.Press? = null

    fun updateState(
        interactionSource: MutableInteractionSource,
        onPressedChange: (Boolean) -> Unit,
        onClick: () -> Unit,
        onLongClick: (() -> Unit)?,
        onPressDown: (() -> Unit)?,
    ) {
        if (this.interactionSource !== interactionSource) {
            releaseActivePress(cancelled = true)
        }
        this.interactionSource = interactionSource
        this.onPressedChange = onPressedChange
        this.onClick = onClick
        this.onLongClick = onLongClick
        this.onPressDown = onPressDown
    }

    override fun onDetach() {
        releaseActivePress(cancelled = true)
        super.onDetach()
    }

    private fun startPress(down: PointerInputChange) {
        val press = PressInteraction.Press(down.position)
        activePress = press
        interactionSource.tryEmit(press)
        onPressedChange(true)
    }

    private fun releaseActivePress(cancelled: Boolean) {
        val press = activePress ?: return
        activePress = null
        interactionSource.tryEmit(
            if (cancelled) PressInteraction.Cancel(press) else PressInteraction.Release(press)
        )
        onPressedChange(false)
    }

    private fun dispatchClick() {
        currentValueOf(LocalView).playSoundEffect(SoundEffectConstants.CLICK)
        onClick()
    }

    init {
        delegate(
            SuspendingPointerInputModifierNode {
                val touchSlopSq = viewConfiguration.touchSlop * viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true, pass = PointerEventPass.Main)
                    // 消费初始按下隔离父子卡片（如分组卡与内嵌画廊封面）；滚动容器以 requireUnconsumed=false 仍可接管拖拽。
                    down.consume()
                    val downPos = down.position

                    try {
                        val guardOutcome = withTimeoutOrNull(CARD_PRESS_GUARD_MS) {
                            awaitCardPointerTermination(down.id, downPos, touchSlopSq, consumeUp = true)
                        }
                        when (guardOutcome) {
                            CardGestureOutcome.Lifted -> {
                                onPressDown?.invoke()
                                val quickPress = PressInteraction.Press(downPos)
                                interactionSource.tryEmit(quickPress)
                                interactionSource.tryEmit(PressInteraction.Release(quickPress))
                                dispatchClick()
                                return@awaitEachGesture
                            }
                            CardGestureOutcome.Cancelled -> return@awaitEachGesture
                            null -> {
                                val stillPressed = currentEvent.changes.any { it.id == down.id && it.pressed }
                                if (!stillPressed) return@awaitEachGesture
                            }
                        }

                        onPressDown?.invoke()
                        startPress(down)

                        val longClickHandler = onLongClick
                        if (longClickHandler == null) {
                            val outcome = awaitCardPointerTermination(down.id, downPos, touchSlopSq, consumeUp = true)
                            releaseActivePress(cancelled = outcome != CardGestureOutcome.Lifted)
                            if (outcome == CardGestureOutcome.Lifted) {
                                dispatchClick()
                            }
                            return@awaitEachGesture
                        }

                        val holdOutcome = withTimeoutOrNull(CARD_LONG_PRESS_HOLD_MS) {
                            awaitCardPointerTermination(down.id, downPos, touchSlopSq, consumeUp = true)
                        }
                        when (holdOutcome) {
                            CardGestureOutcome.Lifted -> {
                                releaseActivePress(cancelled = false)
                                dispatchClick()
                            }
                            CardGestureOutcome.Cancelled -> {
                                releaseActivePress(cancelled = true)
                            }
                            null -> {
                                // 命中长按立刻释放按压并弹起确认，无需等待手指离开屏幕。
                                releaseActivePress(cancelled = false)
                                longClickHandler()
                                consumeUntilAllPointersUp()
                            }
                        }
                    } finally {
                        releaseActivePress(cancelled = true)
                    }
                }
            }
        )
    }
}

private suspend fun AwaitPointerEventScope.awaitCardPointerTermination(
    pointerId: PointerId,
    downPos: Offset,
    touchSlopSq: Float,
    consumeUp: Boolean,
): CardGestureOutcome {
    while (true) {
        val event = awaitPointerEvent(pass = PointerEventPass.Main)
        val pointer = event.changes.firstOrNull { it.id == pointerId }
            ?: return CardGestureOutcome.Cancelled
        if (pointer.isConsumed) {
            return CardGestureOutcome.Cancelled
        }
        if (!pointer.pressed) {
            if (consumeUp) pointer.consume()
            return CardGestureOutcome.Lifted
        }
        if (event.changes.count { it.pressed } > 1) {
            return CardGestureOutcome.Cancelled
        }
        if ((pointer.position - downPos).getDistanceSquared() > touchSlopSq) {
            return CardGestureOutcome.Cancelled
        }
    }
}

private suspend fun AwaitPointerEventScope.consumeUntilAllPointersUp() {
    while (true) {
        val event = awaitPointerEvent(pass = PointerEventPass.Main)
        var anyPressed = false
        for (change in event.changes) {
            change.consume()
            if (change.pressed) anyPressed = true
        }
        if (!anyPressed) return
    }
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
