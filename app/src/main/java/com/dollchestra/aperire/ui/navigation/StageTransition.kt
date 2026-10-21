package com.dollchestra.aperire.ui.navigation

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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

internal const val ACTIVITY_TRANSITION_MILLIS = 450
internal const val ACTIVITY_OFFSET_DP = 96f
private const val DEFAULT_WINDOW_CORNER_RADIUS_DP = 28f

/**
 * 根据 Android 系统版本获取对应的 AOSP 标准强调插值器资源 ID。
 *
 * @return 对应的插值器资源 ID（API 28+ 使用 fast_out_extra_slow_in，低版本使用 fast_out_slow_in）
 */
@InterpolatorRes
internal fun activityInterpolatorResource(): Int =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        android.R.interpolator.fast_out_extra_slow_in
    } else {
        android.R.interpolator.fast_out_slow_in
    }

/**
 * 读取当前窗口视图真实的物理显示圆角半径（单位：px）。
 *
 * 优先读取系统 [RoundedCorner] 物理硬件圆角；若设备未声明硬件圆角或系统版本低于 Android 12，
 * 则安全回退至标准基线半径 28dp。
 *
 * @return 窗口物理圆角半径（px）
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
 * 单页面在 Draw 阶段的矩阵几何缩放、平移偏移与动态圆角描述。
 *
 * @property scale 当前缩放比率（1.0 代表原始尺寸）
 * @property translationX 水平平移物理像素（px）
 * @property translationY 垂直平移物理像素（px）
 * @property alpha 页面整体透明度（0.0 ~ 1.0）
 * @property cornerRadius 当前动态裁切圆角半径（px）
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
 * - 负责管理舞台转场状态机的生命周期流转（Idle / ForwardOpen / BackwardClose / PredictiveGesture / PredictiveCommit / PredictiveCancel）；
 * - 负责计算 Draw 阶段（graphicsLayer）所需的高帧率几何变换矩阵与 Scrim 遮罩透明度；
 * - 负责精准桥接 Android 系统级 [BackEventCompat] 预测式返回进度流；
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

    val isClosing: Boolean
        get() = mode == Mode.BackwardClose || mode == Mode.PredictiveCommit

    val isPredictiveActive: Boolean
        get() = mode == Mode.PredictiveGesture || mode == Mode.PredictiveCommit || mode == Mode.PredictiveCancel

    /**
     * 若当前存在尚未结束的退场动画（[Mode.BackwardClose] 或 [Mode.PredictiveCommit]），
     * 立即同步执行其收尾回调并重置状态机，防止连续快速返回或新路由压栈时丢失出栈清理。
     *
     * @return 若存在挂起的收尾任务并已成功同步完成则返回 true，否则返回 false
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
     *
     * @param key 目标页面的唯一索引标识
     * @return 对应的 [PageLayerTransform] 几何变换参数
     */
    fun transformFor(key: String): PageLayerTransform = when (key) {
        topKey -> topTransform
        bottomKey -> bottomTransform
        else -> PageLayerTransform.Identity
    }

    /**
     * 启动 AOSP 标准前进动画（activity_open_enter + activity_open_exit）：
     * - 顶层新页（enteringTopKey）：从 +96dp 滑入 0dp（450ms fast_out_extra_slow_in），延迟 50ms 后 83ms 线性淡入；
     * - 底层旧页（exitingBottomKey）：从 0dp 滑向 -96dp（450ms fast_out_extra_slow_in），自 120ms 起平滑淡出。
     *
     * @param exitingBottomKey 即将被盖在下层的退出页面标识
     * @param enteringTopKey 压入上层的进场页面标识
     * @param density 当前屏幕像素密度系数
     * @param isRtl 当前布局是否为从右至左（RTL）书写方向
     */
    fun startForwardOpen(
        exitingBottomKey: String,
        enteringTopKey: String,
        density: Float,
        isRtl: Boolean = false,
    ) {
        completePendingCloseNow()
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
     * - 底层旧页（enteringBottomKey）：从 -96dp 滑回 0dp（450ms fast_out_extra_slow_in），保持完全不透明；
     * - 顶层退场页（exitingTopKey）：从 0dp 滑向 +96dp（450ms fast_out_extra_slow_in），延迟 35ms 后 83ms 线性淡出。
     *
     * @param enteringBottomKey 重新露出并滑回主视窗的底层页面标识
     * @param exitingTopKey 当前被弹出并淡出滑落的顶层页面标识
     * @param density 当前屏幕像素密度系数
     * @param isRtl 当前布局是否为从右至左（RTL）书写方向
     * @param onFinished 退场动画彻底完成时的回调函数（用于执行出栈状态清理）
     */
    fun startBackwardClose(
        enteringBottomKey: String,
        exitingTopKey: String,
        density: Float,
        isRtl: Boolean = false,
        onFinished: () -> Unit,
    ) {
        completePendingCloseNow()
        animationJob?.cancel()
        pendingCloseFinish = onFinished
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
            val finish = pendingCloseFinish
            pendingCloseFinish = null
            finish?.invoke()
            reset()
        }
    }

    /**
     * 启动 AOSP DefaultCrossActivityBackAnimation 手势预演阶段（Gesture Phase）。
     *
     * @param enteringBottomKey 预演阶段被拉出并露出的底层页面标识
     * @param closingTopKey 正在被手势拖拽缩放的顶层页面标识
     * @param touchY 触摸事件起始物理 Y 坐标
     * @param swipeEdge 手势触发边缘（[BackEventCompat.EDGE_LEFT] 或 [BackEventCompat.EDGE_RIGHT]）
     * @param size 舞台视窗的物理尺寸
     * @param density 当前屏幕像素密度系数
     * @param cornerRadius 设备窗口物理圆角半径（px）
     * @param darkTheme 是否处于深色主题（决定 Scrim 遮罩的基础透明度）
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
     *
     * @param progress 归一化手势进度（0.0 ~ 1.0）
     * @param touchY 当前手指触摸物理 Y 坐标
     * @param frameTimeMillis 当前帧的物理时间戳（毫秒）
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
     *
     * @param onCommitted 释放动画播放完毕后的提交回调（触发页面出栈与资源析构）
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
     * 统一桥接系统 [BackEventCompat] 进度流至双阶段预测式返回状态机。
     *
     * @param progressFlow 承载系统预测式返回事件的响应式数据流 [Flow]
     * @param enteringBottomKey 底层露出的目标页面标识
     * @param closingTopKey 当前顶层正在退出的页面标识
     * @param size 舞台视窗物理尺寸
     * @param density 屏幕像素密度系数
     * @param cornerRadius 物理窗口圆角半径（px）
     * @param darkTheme 当前是否为深色模式
     * @param onCommitted 手势成功完成且动画播放完毕后的提交回调
     * @param onClickFallback 未形成手势滑动事件时的普通点击回退动作
     */
    suspend fun collectPredictiveBackGesture(
        progressFlow: Flow<BackEventCompat>,
        enteringBottomKey: String,
        closingTopKey: String,
        size: IntSize,
        density: Float,
        cornerRadius: Float,
        darkTheme: Boolean,
        onCommitted: () -> Unit,
        onClickFallback: () -> Unit,
    ) {
        var gestureStarted = false
        try {
            progressFlow.collect { backEvent ->
                if (!gestureStarted) {
                    gestureStarted = true
                    startPredictiveGesture(
                        enteringBottomKey = enteringBottomKey,
                        closingTopKey = closingTopKey,
                        touchY = backEvent.touchY,
                        swipeEdge = backEvent.swipeEdge,
                        size = size,
                        density = density,
                        cornerRadius = cornerRadius,
                        darkTheme = darkTheme,
                    )
                }
                updatePredictiveGesture(
                    progress = backEvent.progress,
                    touchY = backEvent.touchY,
                )
            }
            if (gestureStarted) {
                commitPredictiveBack(onCommitted)
            } else {
                onClickFallback()
            }
        } catch (e: CancellationException) {
            if (gestureStarted) {
                cancelPredictiveBack()
            }
            throw e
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

/**
 * 记忆并创建 [AospStageTransitionController] 实例，自动绑定当前 Context 与协程作用域。
 *
 * @return 绑定了系统插值器与当前协程作用域的 [AospStageTransitionController] 实例
 */
@Composable
internal fun rememberAospStageTransitionController(): AospStageTransitionController {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return remember(context, scope) {
        val interpolator = AnimationUtils.loadInterpolator(context, activityInterpolatorResource())
        AospStageTransitionController(
            scope = scope,
            emphasizedEasing = Easing { interpolator.getInterpolation(it) },
        )
    }
}

/**
 * 舞台页面图层修饰符：在 Draw 阶段应用 [AospStageTransitionController] 的几何变换与动态圆角裁切，
 * 并在非交互态下屏蔽无障碍语义与指针事件。
 *
 * @param controller 舞台转场状态控制器
 * @param pageKey 目标页面的唯一索引标识
 * @param isInteractive 当前页面是否处于可交互态（为 false 时自动消费并阻断指针输入，并清空无障碍节点树）
 * @return 附加了矩阵渲染与事件拦截的 [Modifier]
 */
internal fun Modifier.stagePageLayer(
    controller: AospStageTransitionController,
    pageKey: String,
    isInteractive: Boolean = true,
): Modifier = this
    .graphicsLayer {
        val transform = controller.transformFor(pageKey)
        transformOrigin = TransformOrigin(0f, 0f)
        scaleX = transform.scale
        scaleY = transform.scale
        translationX = transform.translationX
        translationY = transform.translationY
        alpha = transform.alpha
        if (transform.cornerRadius > 0.5f) {
            shape = RoundedCornerShape(transform.cornerRadius)
            clip = true
        }
    }
    .then(
        if (!isInteractive) {
            Modifier
                .clearAndSetSemantics { }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial)
                                .changes
                                .forEach { it.consume() }
                        }
                    }
                }
        } else {
            Modifier
        }
    )

/**
 * 舞台层间预测式返回半透明遮罩（Scrim）。
 *
 * @param controller 驱动遮罩透明度 [AospStageTransitionController.scrimAlpha] 的状态控制器
 */
@Composable
internal fun StageScrim(controller: AospStageTransitionController) {
    if (controller.scrimAlpha > 0f) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(Color.Black, alpha = controller.scrimAlpha)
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
