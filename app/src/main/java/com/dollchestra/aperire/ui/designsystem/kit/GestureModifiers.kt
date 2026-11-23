package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.withTimeoutOrNull

private const val SCROLL_GUARD_PREWARM_WINDOW_MS = 32L

/**
 * 监听非消费式的初始按下（ACTION_DOWN）事件，在手指抬起触发点击前执行投机预热，
 * 不消耗任何触摸事件，完全保留水波纹与列表滚动手势。
 * [guardScroll] 为 true 时适用于可滚动列表项：在窗口内若检测到手指移动超过系统 touchSlop 则判定为滑动并跳过预热，
 * 若提前抬手点击或静止超过窗口阈值则立即触发。
 */
fun Modifier.onPressDownPrewarm(
    onPressDown: (() -> Unit)?,
    key: Any? = onPressDown,
    guardScroll: Boolean = false,
): Modifier = if (onPressDown == null) {
    this
} else {
    pointerInput(key, guardScroll) {
        val touchSlopSq = viewConfiguration.touchSlop * viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.isConsumed) return@awaitEachGesture
            if (!guardScroll) {
                onPressDown()
                return@awaitEachGesture
            }

            var isScroll = false
            var lifted = false
            val downPos = down.position
            withTimeoutOrNull(SCROLL_GUARD_PREWARM_WINDOW_MS) {
                while (true) {
                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                    val pointer = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                    if (pointer == null || !pointer.pressed) {
                        lifted = true
                        break
                    }
                    if (pointer.isConsumed) {
                        isScroll = true
                        break
                    }
                    val delta = pointer.position - downPos
                    if (delta.getDistanceSquared() > touchSlopSq) {
                        isScroll = true
                        break
                    }
                }
            }
            if (!isScroll && (lifted || currentEvent.changes.any { it.pressed })) {
                onPressDown()
            }
        }
    }
}
