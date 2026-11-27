package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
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
 * 协调模态抽屉内的滑块拖动透视预览状态：拖动滑块时淡出遮罩、背景与无关控件，仅保留当前滑块悬浮。
 */
@Stable
class SliderPeekController {
    var activeSliderToken: Any? by mutableStateOf(null)
        private set

    val isPeeking: Boolean
        get() = activeSliderToken != null

    fun beginPeek(token: Any) {
        activeSliderToken = token
    }

    fun endPeek(token: Any) {
        if (activeSliderToken === token) {
            activeSliderToken = null
        }
    }

    fun clear() {
        activeSliderToken = null
    }
}

val LocalSliderPeekController = staticCompositionLocalOf<SliderPeekController?> { null }
val LocalSliderPeekProgress = compositionLocalOf<() -> Float> { { 0f } }

@Composable
fun Modifier.fadeDuringSliderPeek(isActive: Boolean = false): Modifier {
    if (isActive || LocalSliderPeekController.current == null) return this
    val peekProgress = LocalSliderPeekProgress.current
    return this.graphicsLayer {
        alpha = (1f - peekProgress()).coerceIn(0f, 1f)
    }
}

/**
 * 创建并记忆适配 Aperire 设计规范的底部抽屉状态（基于 Material 3 1.5 统一 API）。
 * 默认跳过半展开态，直接以完全展开态呈现。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun rememberAperireBottomSheetState(
    skipPartiallyExpanded: Boolean = true,
    confirmValueChange: (SheetValue) -> Boolean = { true },
): SheetState = rememberBottomSheetState(
    initialValue = SheetValue.Hidden,
    enabledValues = if (skipPartiallyExpanded) {
        setOf(SheetValue.Hidden, SheetValue.Expanded)
    } else {
        setOf(SheetValue.Hidden, SheetValue.PartiallyExpanded, SheetValue.Expanded)
    },
    confirmValueChange = confirmValueChange,
)

/**
 * Aperire 标准模态底部抽屉容器。
 * 统一收口圆角形状、默认容器色、跳过半展开态以及忙碌态禁止关闭拦截。
 * 公开签名不暴露 ExperimentalMaterial3Api 类型，调用方无需额外 @OptIn。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AperireModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    dismissible: Boolean = true,
    skipPartiallyExpanded: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    content: @Composable ColumnScope.() -> Unit,
) {
    val currentDismissible by rememberUpdatedState(dismissible)
    val sheetState = rememberAperireBottomSheetState(
        skipPartiallyExpanded = skipPartiallyExpanded,
        confirmValueChange = { targetValue ->
            currentDismissible || targetValue != SheetValue.Hidden
        },
    )

    ModalBottomSheet(
        onDismissRequest = {
            if (currentDismissible) {
                onDismissRequest()
            }
        },
        modifier = modifier,
        sheetState = sheetState,
        shape = SheetShape,
        containerColor = containerColor,
        properties = ModalBottomSheetProperties(
            shouldDismissOnBackPress = dismissible,
        ),
        content = content,
    )
}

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
    peekController: SliderPeekController? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { SHEET_DISMISS_DRAG_THRESHOLD.toPx() }
    val backShiftMaxPx = with(density) { SHEET_PREDICTIVE_BACK_SHIFT_DP.dp.toPx() }

    val dragOffsetPx = remember { Animatable(0f) }
    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    val backProgress = (backState.transitionState as? NavigationEventTransitionState.InProgress)
        ?.latestEvent?.progress ?: 0f
    val peekProgressState = animateFloatAsState(
        targetValue = if (peekController?.isPeeking == true) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "in_window_sheet_slider_peek"
    )

    val dismissSheet: () -> Unit = {
        peekController?.clear()
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        onDismiss()
    }

    NavigationBackHandler(
        state = backState,
        isBackEnabled = visible,
        onBackCompleted = dismissSheet,
    )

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
                peekController?.clear()
                focusManager.clearFocus(force = true)
                keyboardController?.hide()
            }
        }

        val peekProgressProvider = remember(peekProgressState) { { peekProgressState.value } }
        CompositionLocalProvider(
            LocalSliderPeekController provides peekController,
            LocalSliderPeekProgress provides peekProgressProvider
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(BottomSheetDefaults.ScrimColor)
                        .graphicsLayer {
                            alpha = ((1f - backProgress * 0.5f) * (1f - peekProgressState.value)).coerceIn(0f, 1f)
                        }
                        .pointerInput(Unit) {
                            detectTapGestures { dismissSheet() }
                        }
                )

                val sheetContainerColor = MaterialTheme.colorScheme.surfaceContainer
                val sheetContentColor = contentColorFor(sheetContainerColor)
                Box(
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
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .graphicsLayer {
                                alpha = (1f - peekProgressState.value).coerceIn(0f, 1f)
                                shadowElevation = 8.dp.toPx()
                                shape = SheetShape
                                clip = true
                            }
                            .background(sheetContainerColor)
                    )

                    CompositionLocalProvider(LocalContentColor provides sheetContentColor) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        alpha = (1f - peekProgressState.value).coerceIn(0f, 1f)
                                    }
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
    }
}
