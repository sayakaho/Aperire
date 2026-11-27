package com.dollchestra.aperire.ui.navigation

import android.content.Context
import android.os.SystemClock
import android.view.RoundedCorner
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.AnimationUtils
import android.view.animation.PathInterpolator
import androidx.annotation.InterpolatorRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventHandler
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

internal const val ACTIVITY_TRANSITION_MILLIS = 450
internal const val ACTIVITY_OFFSET_DP = 96f
private const val STAGE_PARALLAX_RATIO = 0.25f
private const val PUSH_SCRIM_LIGHT_ALPHA = 0.12f
private const val PUSH_SCRIM_DARK_ALPHA = 0.28f
private const val DEFAULT_WINDOW_CORNER_RADIUS_DP = 28f
private const val FIRST_FRAME_STEP_NANOS = 8_333_333L

private fun pushScrimAlpha(darkTheme: Boolean): Float =
    if (darkTheme) PUSH_SCRIM_DARK_ALPHA else PUSH_SCRIM_LIGHT_ALPHA

/**
 * 根据 Android 系统版本获取对应的 AOSP 标准强调插值器资源 ID。
 */
@InterpolatorRes
internal fun activityInterpolatorResource(): Int = android.R.interpolator.fast_out_extra_slow_in

/**
 * 读取当前窗口视图真实的物理显示圆角半径（单位：px）。
 *
 * 优先读取系统 [RoundedCorner] 物理硬件圆角；若设备未声明硬件圆角，则安全回退至标准基线半径 28dp。
 */
internal fun View.windowCornerRadius(): Float {
    val fallbackRadius = DEFAULT_WINDOW_CORNER_RADIUS_DP * resources.displayMetrics.density
    val insets = rootWindowInsets ?: return fallbackRadius
    return listOf(
        RoundedCorner.POSITION_TOP_LEFT,
        RoundedCorner.POSITION_TOP_RIGHT,
        RoundedCorner.POSITION_BOTTOM_LEFT,
        RoundedCorner.POSITION_BOTTOM_RIGHT,
    ).mapNotNull { insets.getRoundedCorner(it)?.radius?.takeIf { radius -> radius > 0 } }
        .minOrNull()?.toFloat() ?: fallbackRadius
}

/**
 * 单页面在 Draw 阶段的矩阵几何缩放、平移偏移与动态圆角描述。
 */
@Stable
internal data class PageLayerTransform(
    val scale: Float = 1f,
    val translationX: Float = 0f,
    val translationY: Float = 0f,
    val alpha: Float = 1f,
    val cornerRadius: Float = 0f,
) {
    companion object {
        val Identity = PageLayerTransform()
    }
}

/**
 * 统一管理 AOSP 标准 Activity 进退场（activity_open / activity_close）与
 * Pixel 系统级双阶段预测式返回（DefaultCrossActivityBackAnimation）的状态控制器。
 *
 * 职责与业务边界：
 * - 负责管理舞台转场状态机的生命周期流转（Idle / ForwardOpen / ForwardSettleHold / BackwardClose / PredictiveGesture / PredictiveCommit / PredictiveCancel）；
 * - 负责计算 Draw 阶段（graphicsLayer）所需的高帧率几何变换矩阵与 Scrim 遮罩透明度；
 * - 负责精准桥接 Android 系统级 [NavigationEvent] 预测式返回事件流；
 * - 不负责页面栈路由的管理与持久化（由 NavGraph 及 Navigator 负责）。
 *
 * 生命周期与托管约束：
 * - 依附于宿主 Compose 渲染树，由 [rememberAospStageTransitionController] 在当前导航容器作用域内记忆并绑定其 [CoroutineScope]。
 *
 * 并发与线程安全模型：
 * - 状态机所有属性均为 Compose 响应式状态（[mutableStateOf]），严格在主线程（UI 线程）上驱动与更新。
 */
@Stable
internal class AospStageTransitionController(
    private val scope: CoroutineScope,
    private val emphasizedEasing: Easing,
) {
    private enum class Mode {
        Idle,
        ForwardOpen,
        ForwardSettleHold,
        BackwardClose,
        PredictiveGesture,
        PredictiveCommit,
        PredictiveCancel,
    }

    private var mode by mutableStateOf(Mode.Idle)
    var bottomKey: String? by mutableStateOf(null)
        private set
    var topKey: String? by mutableStateOf(null)
        private set

    var bottomTransform by mutableStateOf(PageLayerTransform.Identity)
        private set
    var topTransform by mutableStateOf(PageLayerTransform.Identity)
        private set
    var scrimAlpha by mutableFloatStateOf(0f)
        private set

    private var animationJob: Job? = null
    private var pendingCloseFinish: (() -> Unit)? = null

    private var bounds = Rect.Zero
    private var offsetPx = 0f
    private var marginPx = 0f
    private var cornerRadiusPx = 0f
    private var maxScrimAlpha = 0f
    private var startY = 0f
    private var touchY = 0f
    private var swipeEdge = NavigationEvent.EDGE_LEFT
    private var rawProgress = 0f
    private var velocity = 0f
    private var lastEventTime = 0L
    private var gestureProgress = 0f

    private var currentClosingRect = Rect.Zero
    private var currentEnteringRect = Rect.Zero

    private val gestureInterpolator = createAospGestureInterpolator()
    private val animatorInterpolator = AccelerateDecelerateInterpolator()

    val isActive: Boolean
        get() = mode != Mode.Idle

    val isClosing: Boolean
        get() = mode == Mode.BackwardClose || mode == Mode.PredictiveCommit

    val isPredictiveActive: Boolean
        get() = mode == Mode.PredictiveGesture || mode == Mode.PredictiveCommit || mode == Mode.PredictiveCancel

    fun isEntering(key: String): Boolean =
        mode == Mode.ForwardOpen && topKey == key

    fun isExiting(key: String): Boolean =
        (mode == Mode.BackwardClose ||
            mode == Mode.PredictiveGesture ||
            mode == Mode.PredictiveCommit ||
            mode == Mode.PredictiveCancel) && topKey == key

    /**
     * 若当前存在尚未结束的退场动画（[Mode.BackwardClose] 或 [Mode.PredictiveCommit]），
     * 立即同步执行其收尾回调并重置状态机，防止连续快速返回或新路由压栈时丢失出栈清理。
     */
    fun completePendingCloseNow(): Boolean {
        val finish = pendingCloseFinish ?: return false
        pendingCloseFinish = null
        animationJob?.cancel()
        animationJob = null
        finish.invoke()
        reset()
        return true
    }

    /**
     * 根据页面唯一标识读取当前帧对应的几何变换状态。
     */
    fun transformFor(key: String): PageLayerTransform = when (key) {
        topKey -> topTransform
        bottomKey -> bottomTransform
        else -> PageLayerTransform.Identity
    }

    /**
     * 启动全屏不透明视差前进动画：
     * - 顶层新页（enteringTopKey）：全程保持不透明，从 +100% 宽度滑入 0；
     * - 底层旧页（exitingBottomKey）：全程保持不透明，向左产生 25% 视差位移并伴随 Scrim 压暗。
     */
    fun startForwardOpen(
        exitingBottomKey: String,
        enteringTopKey: String,
        containerWidthPx: Float,
        darkTheme: Boolean,
        isRtl: Boolean = false,
    ) {
        completePendingCloseNow()
        animationJob?.cancel()
        val width = containerWidthPx.coerceAtLeast(1f)
        val dir = if (isRtl) -1f else 1f
        val enterShift = width * dir
        val parallaxShift = width * STAGE_PARALLAX_RATIO * dir
        val targetScrim = pushScrimAlpha(darkTheme)

        bottomKey = exitingBottomKey
        topKey = enteringTopKey
        scrimAlpha = 0f
        mode = Mode.ForwardOpen

        bottomTransform = PageLayerTransform(translationX = 0f, alpha = 1f)
        topTransform = PageLayerTransform(translationX = enterShift, alpha = 1f)

        animationJob = scope.launch {
            runStageSlideAnimation(
                easing = emphasizedEasing,
                durationMillis = ACTIVITY_TRANSITION_MILLIS,
            ) { slideFraction ->
                bottomTransform = PageLayerTransform(
                    translationX = -parallaxShift * slideFraction,
                    alpha = 1f,
                )
                topTransform = PageLayerTransform(
                    translationX = enterShift * (1f - slideFraction),
                    alpha = 1f,
                )
                scrimAlpha = targetScrim * slideFraction
            }
            topTransform = PageLayerTransform.Identity
            bottomTransform = PageLayerTransform(translationX = -parallaxShift, alpha = 1f)
            scrimAlpha = 0f
            mode = Mode.ForwardSettleHold
            // 错峰延迟重置：新页 450ms 完成平滑落位后，延后 200ms 再卸载旧页，消灭同步析构卡顿与掉帧
            delay(200.milliseconds)
            reset()
        }
    }

    /**
     * 启动全屏不透明视差返回动画：
     * - 底层旧页（enteringBottomKey）：全程保持不透明，从 -25% 视差偏移滑回 0 并同步解除 Scrim；
     * - 顶层退场页（exitingTopKey）：全程保持不透明，从 0 滑出至 +100% 宽度。
     */
    fun startBackwardClose(
        enteringBottomKey: String,
        exitingTopKey: String,
        containerWidthPx: Float,
        darkTheme: Boolean,
        isRtl: Boolean = false,
        onFinished: () -> Unit,
    ) {
        completePendingCloseNow()
        animationJob?.cancel()
        pendingCloseFinish = onFinished
        val width = containerWidthPx.coerceAtLeast(1f)
        val dir = if (isRtl) -1f else 1f
        val exitShift = width * dir
        val parallaxShift = width * STAGE_PARALLAX_RATIO * dir
        val startScrim = pushScrimAlpha(darkTheme)

        bottomKey = enteringBottomKey
        topKey = exitingTopKey
        scrimAlpha = startScrim
        mode = Mode.BackwardClose

        bottomTransform = PageLayerTransform(translationX = -parallaxShift, alpha = 1f)
        topTransform = PageLayerTransform(translationX = 0f, alpha = 1f)

        animationJob = scope.launch {
            runStageSlideAnimation(
                easing = emphasizedEasing,
                durationMillis = ACTIVITY_TRANSITION_MILLIS,
            ) { slideFraction ->
                bottomTransform = PageLayerTransform(
                    translationX = -parallaxShift * (1f - slideFraction),
                    alpha = 1f,
                )
                topTransform = PageLayerTransform(
                    translationX = exitShift * slideFraction,
                    alpha = 1f,
                )
                scrimAlpha = startScrim * (1f - slideFraction)
            }
            topTransform = PageLayerTransform(
                translationX = exitShift,
                alpha = 1f,
            )
            bottomTransform = PageLayerTransform.Identity
            scrimAlpha = 0f
            val finish = pendingCloseFinish
            pendingCloseFinish = null
            finish?.invoke()
            reset()
        }
    }

    /**
     * 启动 AOSP DefaultCrossActivityBackAnimation 手势预演阶段（Gesture Phase）。
     */
    fun startPredictiveGesture(
        enteringBottomKey: String,
        closingTopKey: String,
        touchY: Float,
        swipeEdge: Int,
        size: IntSize,
        density: Float,
        cornerRadius: Float,
        darkTheme: Boolean,
    ) {
        if (size.width <= 0 || size.height <= 0) return
        completePendingCloseNow()
        animationJob?.cancel()
        bounds = Rect(0f, 0f, size.width.toFloat(), size.height.toFloat())
        offsetPx = ACTIVITY_OFFSET_DP * density
        marginPx = 8f * density
        cornerRadiusPx = cornerRadius
        maxScrimAlpha = if (darkTheme) 0.8f else 0.2f
        startY = touchY
        this.touchY = touchY
        this.swipeEdge = swipeEdge
        rawProgress = 0f
        velocity = 0f
        lastEventTime = SystemClock.uptimeMillis()
        bottomKey = enteringBottomKey
        topKey = closingTopKey
        mode = Mode.PredictiveGesture
        updatePredictiveGestureFrame(0f)
    }

    /**
     * 更新预测式返回手势进度与垂直手指位置（Gesture Phase）。
     */
    fun updatePredictiveGesture(
        progress: Float,
        touchY: Float,
        frameTimeMillis: Long = SystemClock.uptimeMillis(),
    ) {
        if (mode != Mode.PredictiveGesture) return
        val now = if (frameTimeMillis > 0L) frameTimeMillis else SystemClock.uptimeMillis()
        val dt = now - lastEventTime
        val clamped = progress.coerceIn(0f, 1f)
        if (dt > 0L) {
            velocity = (clamped - rawProgress) * 1000f / dt
        }
        lastEventTime = now
        this.touchY = touchY
        updatePredictiveGestureFrame(clamped)
    }

    /**
     * 松手确认返回：启动独立的 450ms AOSP Post-Commit 释放动画，完成后回调 [onCommitted] 移除栈顶页面。
     */
    fun commitPredictiveBack(onCommitted: () -> Unit) {
        if (mode != Mode.PredictiveGesture) {
            reset()
            onCommitted()
            return
        }
        mode = Mode.PredictiveCommit
        pendingCloseFinish = onCommitted
        val startClosing = currentClosingRect
        val startEntering = currentEnteringRect
        val targetShiftX = if (swipeEdge == NavigationEvent.EDGE_RIGHT) -offsetPx else offsetPx
        val targetClosing = bounds.translate(Offset(startClosing.left + targetShiftX, 0f))
        val startVelocity = if (gestureProgress < 0.1f) -1.2f else (-velocity).coerceIn(-10f, 0f)

        animationJob = scope.launch {
            coroutineScope {
                val fling = Animatable(1f)
                val flingJob = launch {
                    fling.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessLow,
                            visibilityThreshold = 0.0075f,
                        ),
                        initialVelocity = startVelocity,
                    )
                }

                animate(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = ACTIVITY_TRANSITION_MILLIS,
                        easing = { animatorInterpolator.getInterpolation(it) },
                    ),
                ) { fraction, _ ->
                    val spatialProgress = emphasizedEasing.transform(fraction)
                    val flingScale = min(fling.value, 1f)
                    val closingRect = lerp(startClosing, targetClosing, spatialProgress).scaleCentered(flingScale)
                    val enteringRect = lerp(startEntering, bounds, spatialProgress).scaleCentered(flingScale)
                    val closingAlpha = max(1f - fraction * 5f, 0f)
                    val activeRadius = cornerRadiusPx * (1f - spatialProgress)

                    scrimAlpha = maxScrimAlpha * (1f - fraction)
                    bottomTransform = enteringRect.toLayerTransform(
                        fullWidth = bounds.width,
                        alpha = 1f,
                        cornerRadius = activeRadius,
                    )
                    topTransform = closingRect.toLayerTransform(
                        fullWidth = bounds.width,
                        alpha = closingAlpha,
                        cornerRadius = cornerRadiusPx,
                    )
                }
                flingJob.cancel()
            }
            topTransform = PageLayerTransform(
                scale = 1f,
                translationX = targetClosing.left,
                translationY = targetClosing.top,
                alpha = 0f,
                cornerRadius = cornerRadiusPx,
            )
            bottomTransform = PageLayerTransform.Identity
            scrimAlpha = 0f
            val finish = pendingCloseFinish
            pendingCloseFinish = null
            finish?.invoke()
            reset()
        }
    }

    /**
     * 手势中途取消：沿原几何轨迹通过无弹性弹簧平滑恢复至全屏。
     */
    fun cancelPredictiveBack() {
        if (mode != Mode.PredictiveGesture) {
            return
        }
        mode = Mode.PredictiveCancel
        animationJob = scope.launch {
            if (rawProgress > 0f) {
                animate(
                    initialValue = rawProgress,
                    targetValue = 0f,
                    initialVelocity = velocity,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium,
                        visibilityThreshold = 0.0075f,
                    ),
                ) { value, _ ->
                    updatePredictiveGestureFrame(value.coerceIn(0f, 1f))
                }
            }
            reset()
        }
    }

    /**
     * 单次预测式返回手势会话；由宿主在 [NavigationBackGestureHandler] 回调中同步驱动。
     */
    internal interface PredictiveBackGestureSession {
        fun onStart(event: NavigationEvent) = onProgress(event)
        fun onProgress(event: NavigationEvent)
        fun onCommit()
        fun onCancel()
    }

    internal fun createPredictiveBackSession(
        enteringBottomKey: String,
        closingTopKey: String,
        size: IntSize,
        density: Float,
        cornerRadius: Float,
        darkTheme: Boolean,
        onCommitted: () -> Unit,
        onClickFallback: () -> Unit,
    ): PredictiveBackGestureSession {
        var gestureStarted = false
        return object : PredictiveBackGestureSession {
            override fun onProgress(event: NavigationEvent) {
                if (!gestureStarted) {
                    gestureStarted = true
                    startPredictiveGesture(
                        enteringBottomKey = enteringBottomKey,
                        closingTopKey = closingTopKey,
                        touchY = event.touchY,
                        swipeEdge = event.swipeEdge,
                        size = size,
                        density = density,
                        cornerRadius = cornerRadius,
                        darkTheme = darkTheme,
                    )
                }
                updatePredictiveGesture(
                    progress = event.progress,
                    touchY = event.touchY,
                )
            }

            override fun onCommit() {
                if (gestureStarted) {
                    commitPredictiveBack(onCommitted)
                } else {
                    onClickFallback()
                }
            }

            override fun onCancel() {
                if (gestureStarted) {
                    cancelPredictiveBack()
                }
            }
        }
    }

    /**
     * 重置状态机至静止态（[Mode.Idle]），取消正在运行的协程动画并还原各图层几何变换。
     */
    fun reset() {
        animationJob?.cancel()
        animationJob = null
        pendingCloseFinish = null
        mode = Mode.Idle
        bottomKey = null
        topKey = null
        bottomTransform = PageLayerTransform.Identity
        topTransform = PageLayerTransform.Identity
        scrimAlpha = 0f
        rawProgress = 0f
        gestureProgress = 0f
    }

    private fun updatePredictiveGestureFrame(progress: Float) {
        rawProgress = progress
        gestureProgress = gestureInterpolator.getInterpolation(progress)

        var targetClosing = bounds.scaleCentered(0.9f)
        val targetX = if (swipeEdge == NavigationEvent.EDGE_RIGHT) {
            marginPx - targetClosing.left
        } else {
            bounds.right - targetClosing.right - marginPx
        }
        targetClosing = targetClosing.translate(Offset(targetX, 0f))
        var closing = lerp(bounds, targetClosing, gestureProgress)

        val yShift = computeAospVerticalShift(
            touchY = touchY,
            startY = startY,
            containerHeight = bounds.height,
            maxShiftPx = max(0f, (bounds.height - closing.height) / 2f - marginPx),
        )
        closing = closing.translate(Offset(0f, yShift))

        val startEntering = bounds.translate(Offset(-offsetPx, 0f))
        val entering = lerp(startEntering, startEntering.scaleCentered(0.9f), gestureProgress)
            .translate(Offset(0f, yShift))

        currentClosingRect = closing
        currentEnteringRect = entering
        scrimAlpha = maxScrimAlpha

        bottomTransform = entering.toLayerTransform(
            fullWidth = bounds.width,
            alpha = 1f,
            cornerRadius = cornerRadiusPx,
        )
        topTransform = closing.toLayerTransform(
            fullWidth = bounds.width,
            alpha = 1f,
            cornerRadius = cornerRadiusPx,
        )
    }
}

internal fun createAospGestureInterpolator(): PathInterpolator =
    PathInterpolator(0.1f, 0.1f, 0f, 1f)

internal fun computeAospVerticalShift(
    touchY: Float,
    startY: Float,
    containerHeight: Float,
    maxShiftPx: Float,
): Float {
    if (containerHeight <= 0f || maxShiftPx <= 0f) return 0f
    val halfHeight = containerHeight / 2f
    val deltaY = touchY - startY
    val yRatio = min(halfHeight, abs(deltaY)) / halfHeight
    val deceleratedY = 1f - (1f - yRatio) * (1f - yRatio)
    return maxShiftPx * deceleratedY * sign(deltaY)
}

@Composable
internal fun rememberAospEmphasizedEasing(): Easing {
    val context = LocalContext.current
    return remember(context) {
        val interpolator = AnimationUtils.loadInterpolator(context, activityInterpolatorResource())
        Easing { interpolator.getInterpolation(it) }
    }
}

/**
 * 记忆并创建 [AospStageTransitionController] 实例，自动绑定当前 Context 与协程作用域。
 */
@Composable
internal fun rememberAospStageTransitionController(): AospStageTransitionController {
    val scope = rememberCoroutineScope()
    val emphasizedEasing = rememberAospEmphasizedEasing()
    return remember(scope, emphasizedEasing) {
        AospStageTransitionController(
            scope = scope,
            emphasizedEasing = emphasizedEasing,
        )
    }
}

internal suspend fun runStageSlideAnimation(
    easing: Easing,
    durationMillis: Int,
    onStep: (slideFraction: Float) -> Unit,
) {
    val animation = TargetBasedAnimation(
        animationSpec = tween(
            durationMillis = durationMillis,
            easing = easing,
        ),
        typeConverter = Float.VectorConverter,
        initialValue = 0f,
        targetValue = 1f,
    )
    // 在下一 vsync 直接前置半帧步长锚定起点，避免 animate() 首帧吐出 0f 造成视觉静止。
    var startTimeNanos = Long.MIN_VALUE
    while (true) {
        val finished = withFrameNanos { frameTimeNanos ->
            if (startTimeNanos == Long.MIN_VALUE) {
                startTimeNanos = frameTimeNanos - FIRST_FRAME_STEP_NANOS
            }
            val playTimeNanos = (frameTimeNanos - startTimeNanos).coerceAtLeast(0L)
            val fraction = animation.getValueFromNanos(playTimeNanos).coerceIn(0f, 1f)
            onStep(fraction)
            playTimeNanos >= animation.durationNanos
        }
        if (finished) break
    }
}

/**
 * 舞台页面图层修饰符：在 Draw 阶段应用 [AospStageTransitionController] 的几何变换与动态圆角裁切，
 * 并在非交互态下屏蔽无障碍语义与指针事件。
 */
internal fun Modifier.stagePageLayer(
    controller: AospStageTransitionController,
    pageKey: String,
    isInteractiveProvider: () -> Boolean = { true },
    isVisibleProvider: () -> Boolean = { true },
): Modifier = stagePageLayer(
    transformProvider = { controller.transformFor(pageKey) },
    pointerKey = pageKey,
    isInteractiveProvider = isInteractiveProvider,
    isVisibleProvider = isVisibleProvider,
)

internal fun Modifier.stagePageLayer(
    transformProvider: () -> PageLayerTransform,
    pointerKey: Any,
    isInteractiveProvider: () -> Boolean = { true },
    isVisibleProvider: () -> Boolean = { true },
): Modifier = this
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {
            if (isVisibleProvider()) {
                placeable.place(0, 0)
            }
        }
    }
    .graphicsLayer {
        val transform = transformProvider()
        transformOrigin = TransformOrigin(0f, 0f)
        scaleX = transform.scale
        scaleY = transform.scale
        translationX = transform.translationX
        translationY = transform.translationY
        alpha = transform.alpha
        if (transform.cornerRadius > 0.5f) {
            shape = RoundedCornerShape(transform.cornerRadius)
            clip = true
        } else {
            clip = false
        }
    }
    .semantics {
        if (!isVisibleProvider() || !isInteractiveProvider()) {
            hideFromAccessibility()
        }
    }
    .pointerInput(pointerKey) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (!isInteractiveProvider()) {
                    event.changes.forEach { it.consume() }
                }
            }
        }
    }

/**
 * 舞台层间预测式返回半透明遮罩（Scrim）。
 */
@Composable
internal fun StageScrim(
    controller: AospStageTransitionController,
    modifier: Modifier = Modifier,
) {
    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val alpha = controller.scrimAlpha
                if (alpha > 0f) {
                    drawRect(Color.Black, alpha = alpha)
                }
            }
    )
}

/**
 * 为舞台槽位或标签页建立子级 [NavigationEventDispatcher] 作用域；
 * [enabled] 为 `false` 时自动级联禁用整棵子树内的返回拦截器。
 */
@Composable
internal fun NavigationBackScope(
    enabled: Boolean,
    content: @Composable () -> Unit,
) {
    val childOwner = rememberNavigationEventDispatcherOwner(enabled = enabled)
    CompositionLocalProvider(
        LocalNavigationEventDispatcherOwner provides childOwner,
        content = content,
    )
}

/**
 * 基于 [NavigationEventHandler] 的同步预测式返回桥接器，面向命令式物理转场控制器。
 *
 * 直接接收系统手势的同步开始/进度/取消/提交回调，避免 `LaunchedEffect` 观察 `transitionState`
 * 与同步 `onBackCompleted` 产生帧竞态，也避免在手势拖拽期触发宿主 Composable 逐帧重组。
 */
@Composable
internal fun NavigationBackGestureHandler(
    enabled: Boolean,
    onBackStart: (NavigationEvent) -> Unit = {},
    onBackProgress: (NavigationEvent) -> Unit = {},
    onBackCancel: () -> Unit = {},
    onBackComplete: () -> Unit,
) {
    val dispatcherOwner = LocalNavigationEventDispatcherOwner.current ?: return
    val currentOnBackStart by rememberUpdatedState(onBackStart)
    val currentOnBackProgress by rememberUpdatedState(onBackProgress)
    val currentOnBackCancel by rememberUpdatedState(onBackCancel)
    val currentOnBackComplete by rememberUpdatedState(onBackComplete)

    val handler = remember {
        object : NavigationEventHandler<NavigationEventInfo>(
            initialInfo = NavigationEventInfo.None,
            isBackEnabled = enabled,
        ) {
            override fun onBackStarted(event: NavigationEvent) {
                currentOnBackStart(event)
            }

            override fun onBackProgressed(event: NavigationEvent) {
                currentOnBackProgress(event)
            }

            override fun onBackCancelled() {
                currentOnBackCancel()
            }

            override fun onBackCompleted() {
                currentOnBackComplete()
            }
        }
    }

    SideEffect {
        handler.isBackEnabled = enabled
    }

    DisposableEffect(dispatcherOwner, handler) {
        dispatcherOwner.navigationEventDispatcher.addHandler(handler)
        onDispose {
            handler.remove()
        }
    }
}

private fun Rect.scaleCentered(scale: Float): Rect {
    val halfWidth = width * scale / 2f
    val halfHeight = height * scale / 2f
    return Rect(
        center.x - halfWidth,
        center.y - halfHeight,
        center.x + halfWidth,
        center.y + halfHeight,
    )
}

private fun Rect.toLayerTransform(
    fullWidth: Float,
    alpha: Float,
    cornerRadius: Float,
): PageLayerTransform = PageLayerTransform(
    scale = if (fullWidth > 0f) width / fullWidth else 1f,
    translationX = left,
    translationY = top,
    alpha = alpha,
    cornerRadius = cornerRadius,
)
