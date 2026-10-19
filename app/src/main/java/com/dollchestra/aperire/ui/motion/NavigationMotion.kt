package com.dollchestra.aperire.ui.motion

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.view.RoundedCorner
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.AnimationUtils
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import androidx.activity.BackEventCompat
import androidx.annotation.InterpolatorRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

internal const val ACTIVITY_TRANSITION_MILLIS = 450
internal const val ACTIVITY_OFFSET_DP = 96f
private const val DEFAULT_WINDOW_CORNER_RADIUS_DP = 28f

@InterpolatorRes
internal fun activityInterpolatorResource(): Int =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        android.R.interpolator.fast_out_extra_slow_in
    } else {
        android.R.interpolator.fast_out_slow_in
    }

/**
 * 读取当前设备屏幕真实的物理圆角半径（px），无硬件圆角信息时回退至 28dp。
 */
internal fun View.windowCornerRadius(): Float {
    val fallbackRadius = DEFAULT_WINDOW_CORNER_RADIUS_DP * resources.displayMetrics.density
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return fallbackRadius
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
 * 单页面的 Draw 阶段几何与视觉变换描述。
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
 * Pixel 系统级双阶段预测式返回（DefaultCrossActivityBackAnimation）的状态机。
 *
 * 参与过渡的页面保持在固定槽位中，通过 [transformFor] 在 Draw 阶段（graphicsLayer）
 * 读取当前帧矩阵变换，动画结束时向宿主发出完成回调。
 */
@Stable
internal class AospStageTransitionController(
    private val scope: CoroutineScope,
    private val emphasizedEasing: Easing,
) {
    private enum class Mode {
        Idle,
        ForwardOpen,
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

    private var bounds = Rect.Zero
    private var offsetPx = 0f
    private var marginPx = 0f
    private var cornerRadiusPx = 0f
    private var maxScrimAlpha = 0f
    private var startY = 0f
    private var touchY = 0f
    private var swipeEdge = BackEventCompat.EDGE_LEFT
    private var rawProgress = 0f
    private var velocity = 0f
    private var lastEventTime = 0L
    private var gestureProgress = 0f

    private var currentClosingRect = Rect.Zero
    private var currentEnteringRect = Rect.Zero

    private val gestureInterpolator = PathInterpolator(0.1f, 0.1f, 0f, 1f)
    private val animatorInterpolator = AccelerateDecelerateInterpolator()
    private val linearInterpolator = LinearInterpolator()

    val isActive: Boolean
        get() = mode != Mode.Idle || bottomKey != null

    val isAnimating: Boolean
        get() = mode == Mode.ForwardOpen ||
            mode == Mode.BackwardClose ||
            mode == Mode.PredictiveCommit ||
            mode == Mode.PredictiveCancel

    val isPredictiveActive: Boolean
        get() = mode == Mode.PredictiveGesture || mode == Mode.PredictiveCommit || mode == Mode.PredictiveCancel

    fun transformFor(key: String): PageLayerTransform = when (key) {
        topKey -> topTransform
        bottomKey -> bottomTransform
        else -> PageLayerTransform.Identity
    }

    /**
     * 启动 AOSP 标准前进动画（activity_open_enter + activity_open_exit）：
     * - 顶层新页（enteringTopKey）：从 +96dp 滑入 0dp（450ms fast_out_extra_slow_in），延迟 50ms 后 83ms 线性淡入。
     * - 底层旧页（exitingBottomKey）：从 0dp 滑向 -96dp（450ms fast_out_extra_slow_in），自 120ms 起平滑淡出，避免在终点突兀闪现消失。
     */
    fun startForwardOpen(
        exitingBottomKey: String,
        enteringTopKey: String,
        density: Float,
        isRtl: Boolean = false,
    ) {
        animationJob?.cancel()
        val dir = if (isRtl) -1f else 1f
        val shift = ACTIVITY_OFFSET_DP * density * dir
        bottomKey = exitingBottomKey
        topKey = enteringTopKey
        scrimAlpha = 0f
        mode = Mode.ForwardOpen

        bottomTransform = PageLayerTransform(translationX = 0f, alpha = 1f)
        topTransform = PageLayerTransform(translationX = shift, alpha = 0f)

        animationJob = scope.launch {
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = ACTIVITY_TRANSITION_MILLIS,
                    easing = { linearInterpolator.getInterpolation(it) },
                ),
            ) { rawFraction, _ ->
                val slideFraction = emphasizedEasing.transform(rawFraction)
                val elapsedMs = rawFraction * ACTIVITY_TRANSITION_MILLIS
                val enterAlpha = ((elapsedMs - 50f) / 83f).coerceIn(0f, 1f)
                val exitAlpha = (1f - ((elapsedMs - 120f) / 260f)).coerceIn(0f, 1f)

                bottomTransform = PageLayerTransform(
                    translationX = -shift * slideFraction,
                    alpha = exitAlpha,
                )
                topTransform = PageLayerTransform(
                    translationX = shift * (1f - slideFraction),
                    alpha = enterAlpha,
                )
            }
            topTransform = PageLayerTransform.Identity
            bottomTransform = PageLayerTransform(translationX = -shift, alpha = 0f)
            mode = Mode.Idle
            // 错峰延迟重置：新页 450ms 完成平滑落位后，延后 200ms 再卸载旧页，消灭同步析构卡顿与掉帧
            delay(200)
            reset()
        }
    }

    /**
     * 启动 AOSP 标准点击返回动画（activity_close_enter + activity_close_exit）：
     * - 底层旧页（enteringBottomKey）：从 -96dp 滑回 0dp（450ms fast_out_extra_slow_in），保持完全不透明。
     * - 顶层退场页（exitingTopKey）：从 0dp 滑向 +96dp（450ms fast_out_extra_slow_in），延迟 35ms 后 83ms 线性淡出。
     */
    fun startBackwardClose(
        enteringBottomKey: String,
        exitingTopKey: String,
        density: Float,
        isRtl: Boolean = false,
        onFinished: () -> Unit,
    ) {
        animationJob?.cancel()
        val dir = if (isRtl) -1f else 1f
        val shift = ACTIVITY_OFFSET_DP * density * dir
        bottomKey = enteringBottomKey
        topKey = exitingTopKey
        scrimAlpha = 0f
        mode = Mode.BackwardClose

        bottomTransform = PageLayerTransform(translationX = -shift, alpha = 1f)
        topTransform = PageLayerTransform(translationX = 0f, alpha = 1f)

        animationJob = scope.launch {
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = ACTIVITY_TRANSITION_MILLIS,
                    easing = { linearInterpolator.getInterpolation(it) },
                ),
            ) { rawFraction, _ ->
                val slideFraction = emphasizedEasing.transform(rawFraction)
                val elapsedMs = rawFraction * ACTIVITY_TRANSITION_MILLIS
                val exitAlpha = (1f - ((elapsedMs - 35f) / 83f)).coerceIn(0f, 1f)

                bottomTransform = PageLayerTransform(
                    translationX = -shift * (1f - slideFraction),
                    alpha = 1f,
                )
                topTransform = PageLayerTransform(
                    translationX = shift * slideFraction,
                    alpha = exitAlpha,
                )
            }
            topTransform = PageLayerTransform(
                translationX = shift,
                alpha = 0f,
            )
            onFinished()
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
        if (mode == Mode.PredictiveCommit || size.width <= 0 || size.height <= 0) return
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
        val startClosing = currentClosingRect
        val startEntering = currentEnteringRect
        val targetShiftX = if (swipeEdge == BackEventCompat.EDGE_RIGHT) -offsetPx else offsetPx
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
            onCommitted()
            reset()
        }
    }

    /**
     * 手势中途取消：沿原几何轨迹通过无弹性弹簧平滑恢复至全屏。
     */
    fun cancelPredictiveBack() {
        if (mode != Mode.PredictiveGesture) {
            reset()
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

    fun reset() {
        animationJob?.cancel()
        animationJob = null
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
        val targetX = if (swipeEdge == BackEventCompat.EDGE_RIGHT) {
            marginPx - targetClosing.left
        } else {
            bounds.right - targetClosing.right - marginPx
        }
        targetClosing = targetClosing.translate(Offset(targetX, 0f))
        var closing = lerp(bounds, targetClosing, gestureProgress)

        val deltaY = touchY - startY
        val yRatio = min(bounds.height / 2f, abs(deltaY)) / (bounds.height / 2f)
        val deceleratedY = 1f - (1f - yRatio) * (1f - yRatio)
        val yShift = max(0f, (bounds.height - closing.height) / 2f - marginPx) * deceleratedY * sign(deltaY)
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

@Composable
internal fun rememberAospStageTransitionController(): AospStageTransitionController {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return remember(context, scope) {
        createAospStageTransitionController(context, scope)
    }
}

internal fun createAospStageTransitionController(
    context: Context,
    scope: CoroutineScope,
): AospStageTransitionController {
    val interpolator = AnimationUtils.loadInterpolator(context, activityInterpolatorResource())
    return AospStageTransitionController(
        scope = scope,
        emphasizedEasing = Easing { interpolator.getInterpolation(it) },
    )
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
