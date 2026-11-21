package com.dollchestra.aperire.ui.designsystem.kit

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.SheetShape
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val SHEET_DISMISS_DRAG_THRESHOLD = 72.dp
private const val SHEET_PREDICTIVE_BACK_SHIFT_DP = 48
private const val SHEET_ENTER_DURATION_MS = 220
private const val SHEET_EXIT_DURATION_MS = 180
private const val SHEET_DISMISS_VELOCITY_THRESHOLD = 900f

/**
 * 同窗口内渲染的模态底部抽屉容器。
 * 避免独立 Dialog Window 关闭时因焦点空窗触发服务端 IME 闪现。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AperireInWindowModalSheet(
    visible: Boolean,
    heightFraction: Float,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { SHEET_DISMISS_DRAG_THRESHOLD.toPx() }
    val backShiftMaxPx = with(density) { SHEET_PREDICTIVE_BACK_SHIFT_DP.dp.toPx() }

    val dragOffsetPx = remember { Animatable(0f) }
    var backProgress by remember { mutableFloatStateOf(0f) }

    val dismissSheet: () -> Unit = {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        onDismiss()
    }

    PredictiveBackHandler(enabled = visible) { progress ->
        try {
            progress.collect { backEvent ->
                backProgress = backEvent.progress
            }
            dismissSheet()
        } finally {
            backProgress = 0f
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(
            animationSpec = tween(
                durationMillis = SHEET_ENTER_DURATION_MS,
                easing = MotionTokens.M3DecelerateEasing
            )
        ),
        exit = fadeOut(
            animationSpec = tween(
                durationMillis = SHEET_EXIT_DURATION_MS,
                easing = MotionTokens.M3AccelerateEasing
            )
        ),
        modifier = modifier.fillMaxSize()
    ) {
        DisposableEffect(Unit) {
            scope.launch { dragOffsetPx.snapTo(0f) }
            onDispose {
                focusManager.clearFocus(force = true)
                keyboardController?.hide()
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(BottomSheetDefaults.ScrimColor)
                    .graphicsLayer {
                        alpha = (1f - backProgress * 0.5f).coerceIn(0f, 1f)
                    }
                    .pointerInput(Unit) {
                        detectTapGestures { dismissSheet() }
                    }
            )

            Surface(
                shape = SheetShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 1.dp,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .imePadding()
                    .fillMaxWidth()
                    .fillMaxHeight(heightFraction)
                    .animateEnterExit(
                        enter = slideInVertically(
                            animationSpec = MotionTokens.SmoothPlacementIntOffset,
                            initialOffsetY = { it }
                        ),
                        exit = slideOutVertically(
                            animationSpec = tween(
                                durationMillis = SHEET_EXIT_DURATION_MS,
                                easing = MotionTokens.M3AccelerateEasing
                            ),
                            targetOffsetY = { it }
                        )
                    )
                    .offset {
                        IntOffset(
                            x = 0,
                            y = (dragOffsetPx.value + backProgress * backShiftMaxPx).roundToInt()
                        )
                    }
                    .pointerInput(Unit) {
                        // 拦截抽屉表面空白处点击，避免穿透到底层遮罩触发关闭
                        detectTapGestures { }
                    }
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .draggable(
                                orientation = Orientation.Vertical,
                                state = rememberDraggableState { delta ->
                                    val next = (dragOffsetPx.value + delta).coerceAtLeast(0f)
                                    scope.launch { dragOffsetPx.snapTo(next) }
                                },
                                onDragStopped = { velocity ->
                                    if (dragOffsetPx.value > dismissThresholdPx ||
                                        velocity > SHEET_DISMISS_VELOCITY_THRESHOLD
                                    ) {
                                        dismissSheet()
                                    } else {
                                        scope.launch {
                                            dragOffsetPx.animateTo(0f, MotionTokens.SmoothPlacementFloat)
                                        }
                                    }
                                }
                            )
                    ) {
                        BottomSheetDefaults.DragHandle()
                    }

                    content()
                }
            }
        }
    }
}
