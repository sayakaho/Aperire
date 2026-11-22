package com.dollchestra.aperire.ui.reader.engine

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.os.SystemClock
import android.view.ActionMode
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.webkit.WebView
import android.widget.EdgeEffect
import com.dollchestra.aperire.domain.reader.DampedOverscrollMath
import com.dollchestra.aperire.domain.reader.DampedPullDirection
import kotlin.math.abs

private const val MIN_DRAG_SLOP_CSS_PX = 8f
private const val EDGE_EFFECT_PULL_GAIN = 1.8f

// region 1. ReaderWebView Host Component
@SuppressLint("ViewConstructor")
open class ReaderWebView(context: Context) : WebView(context) {
    var isScrollMode: Boolean = false
    var isVerticalWriting: Boolean = false
    var isRtlProgression: Boolean = false
    var canPullPrev: Boolean = false
    var canPullNext: Boolean = false
    var isAtFirstPageInChapter: Boolean = true
    var isAtLastPageInChapter: Boolean = true
    var isSelectionActive: Boolean = false
    var pullThresholdDp: Float = DampedOverscrollMath.THRESHOLD_DP
    var onOverscrollPullDelta: ((rawDeltaPx: Float, direction: DampedPullDirection, thresholdPx: Float) -> Float)? = null
    var onOverscrollRelease: (() -> Unit)? = null
    var onOverscrollReset: (() -> Unit)? = null

    internal val touchCoordinator = ReaderWebViewTouchCoordinator()

    val touchPhase: TouchPipelinePhase
        get() = touchCoordinator.currentPhase

    override fun startActionMode(callback: ActionMode.Callback?): ActionMode? = null

    override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? = null

    override fun startActionModeForChild(originalView: View?, callback: ActionMode.Callback?): ActionMode? = null

    override fun startActionModeForChild(originalView: View?, callback: ActionMode.Callback?, type: Int): ActionMode? = null

    private var touchSlop: Int = ViewConfiguration.get(context).scaledTouchSlop
    private var lastDownTimeMs: Long = 0L
    private var currentTouchX: Float = 0f
    private var currentTouchY: Float = 0f

    private val topEdgeEffect = EdgeEffect(context)
    private val bottomEdgeEffect = EdgeEffect(context)
    private val leftEdgeEffect = EdgeEffect(context)
    private val rightEdgeEffect = EdgeEffect(context)

    fun computeDragSlopCssPx(): Float {
        val density = resources.displayMetrics.density.takeIf { it.isFinite() && it > 0f } ?: 1f
        return maxOf(MIN_DRAG_SLOP_CSS_PX, touchSlop.toFloat() / density)
    }

    fun syncTouchSlopToWeb() {
        val slopCssPx = computeDragSlopCssPx()
        evaluateJavascript("window.__MR_DRAG_SLOP_CSS_PX__ = $slopCssPx;", null)
    }

    protected open fun forwardTouchToWebView(event: MotionEvent): Boolean = super.onTouchEvent(event)

    override fun onConfigurationChanged(newConfig: Configuration?) {
        super.onConfigurationChanged(newConfig)
        touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        syncTouchSlopToWeb()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        topEdgeEffect.setSize(w, h)
        bottomEdgeEffect.setSize(w, h)
        leftEdgeEffect.setSize(h, w)
        rightEdgeEffect.setSize(h, w)
    }

    override fun draw(canvas: Canvas) {
        super.draw(canvas)
        var needsInvalidate = false
        val w = width.toFloat()
        val h = height.toFloat()
        val sx = scrollX.toFloat()
        val sy = scrollY.toFloat()

        if (!topEdgeEffect.isFinished) {
            val restoreCount = canvas.save()
            canvas.translate(sx, sy)
            if (topEdgeEffect.draw(canvas)) {
                needsInvalidate = true
            }
            canvas.restoreToCount(restoreCount)
        }
        if (!bottomEdgeEffect.isFinished) {
            val restoreCount = canvas.save()
            canvas.translate(-w + sx, h + sy)
            canvas.rotate(180f, w, 0f)
            if (bottomEdgeEffect.draw(canvas)) {
                needsInvalidate = true
            }
            canvas.restoreToCount(restoreCount)
        }
        if (!leftEdgeEffect.isFinished) {
            val restoreCount = canvas.save()
            canvas.translate(sx, h + sy)
            canvas.rotate(270f, 0f, 0f)
            if (leftEdgeEffect.draw(canvas)) {
                needsInvalidate = true
            }
            canvas.restoreToCount(restoreCount)
        }
        if (!rightEdgeEffect.isFinished) {
            val restoreCount = canvas.save()
            canvas.translate(w + sx, sy)
            canvas.rotate(90f, 0f, 0f)
            if (rightEdgeEffect.draw(canvas)) {
                needsInvalidate = true
            }
            canvas.restoreToCount(restoreCount)
        }
        if (needsInvalidate) {
            postInvalidateOnAnimation()
        }
    }

    override fun overScrollBy(
        deltaX: Int,
        deltaY: Int,
        scrollX: Int,
        scrollY: Int,
        scrollRangeX: Int,
        scrollRangeY: Int,
        maxOverScrollX: Int,
        maxOverScrollY: Int,
        isTouchEvent: Boolean
    ): Boolean {
        val result = super.overScrollBy(
            deltaX, deltaY, scrollX, scrollY, scrollRangeX, scrollRangeY,
            maxOverScrollX, maxOverScrollY, isTouchEvent
        )

        val tracking = touchCoordinator.currentPhase as? TouchPipelinePhase.Tracking
        val activatedDir = touchCoordinator.onOverScrollBy(
            deltaX = deltaX,
            deltaY = deltaY,
            scrollX = scrollX,
            scrollY = scrollY,
            scrollRangeX = scrollRangeX,
            scrollRangeY = scrollRangeY,
            isTouchEvent = isTouchEvent,
            currentTouchX = currentTouchX,
            currentTouchY = currentTouchY,
            isScrollMode = isScrollMode,
            isVerticalWriting = isVerticalWriting,
            isRtlProgression = isRtlProgression,
            canPullPrev = canPullPrev,
            canPullNext = canPullNext,
            isSelectionActive = isSelectionActive
        )
        if (activatedDir != null && tracking != null) {
            dispatchSyntheticWebCancel(currentTouchX, currentTouchY)
        }

        return result
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        currentTouchX = event.x
        currentTouchY = event.y

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastDownTimeMs = event.downTime
                when (touchCoordinator.onActionDown(event.x, event.y)) {
                    DownCleanupAction.RESET_AND_FINISH_EDGES -> {
                        onOverscrollReset?.invoke()
                        finishAllEdgeEffects()
                    }
                    DownCleanupAction.FINISH_EDGES -> finishAllEdgeEffects()
                    DownCleanupAction.NONE -> Unit
                }
                return forwardTouchToWebView(event)
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                return when (touchCoordinator.onActionPointerDown(event.x, event.y)) {
                    PointerDownDecision.ForwardToWeb -> forwardTouchToWebView(event)
                    PointerDownDecision.ConsumeAndAbortDamped -> {
                        onOverscrollReset?.invoke()
                        releaseAllEdgeEffects()
                        true
                    }
                    PointerDownDecision.ConsumeOnly -> true
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                return if (touchCoordinator.onActionPointerUp()) {
                    forwardTouchToWebView(event)
                } else {
                    true
                }
            }

            MotionEvent.ACTION_MOVE -> {
                val decision = touchCoordinator.onActionMove(
                    x = event.x,
                    y = event.y,
                    pointerCount = event.pointerCount,
                    isScrollMode = isScrollMode,
                    isVerticalWriting = isVerticalWriting,
                    isRtlProgression = isRtlProgression,
                    canPullPrev = canPullPrev,
                    canPullNext = canPullNext,
                    isAtFirstPageInChapter = isAtFirstPageInChapter,
                    isAtLastPageInChapter = isAtLastPageInChapter,
                    isSelectionActive = isSelectionActive,
                    touchSlop = touchSlop.toFloat()
                )
                return when (decision) {
                    MoveDecision.ForwardToWeb -> forwardTouchToWebView(event)
                    MoveDecision.ConsumeOnly -> true
                    MoveDecision.ConsumeAndAbortDamped -> {
                        onOverscrollReset?.invoke()
                        releaseAllEdgeEffects()
                        true
                    }
                    is MoveDecision.PullDamped -> {
                        if (decision.sendWebCancel) {
                            cancelWebTouchPipeline(event)
                        }
                        if (decision.framePullPx > 0f || !decision.sendWebCancel) {
                            val density = resources.displayMetrics.density
                            val threshold = DampedOverscrollMath.thresholdPx(density, pullThresholdDp)
                            val deltaPull = onOverscrollPullDelta?.invoke(
                                decision.framePullPx,
                                decision.direction,
                                threshold
                            ) ?: 0f
                            if (touchCoordinator.currentPhase is TouchPipelinePhase.DampedNative) {
                                applyEdgeEffectPull(decision.direction, deltaPull, event.x, event.y)
                            }
                        }
                        true
                    }
                }
            }

            MotionEvent.ACTION_UP -> {
                return when (touchCoordinator.onActionUp()) {
                    EndDecision.FORWARD_TO_WEB -> forwardTouchToWebView(event)
                    EndDecision.CONSUME_AND_RELEASE -> {
                        onOverscrollRelease?.invoke()
                        releaseAllEdgeEffects()
                        true
                    }
                    EndDecision.CONSUME_AND_RESET -> {
                        onOverscrollReset?.invoke()
                        releaseAllEdgeEffects()
                        true
                    }
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                return when (touchCoordinator.onActionCancel()) {
                    EndDecision.FORWARD_TO_WEB -> forwardTouchToWebView(event)
                    EndDecision.CONSUME_AND_RELEASE -> {
                        onOverscrollRelease?.invoke()
                        releaseAllEdgeEffects()
                        true
                    }
                    EndDecision.CONSUME_AND_RESET -> {
                        onOverscrollReset?.invoke()
                        releaseAllEdgeEffects()
                        true
                    }
                }
            }
        }
        return if (touchCoordinator.currentPhase.webCancelled) {
            true
        } else {
            forwardTouchToWebView(event)
        }
    }

    fun notifyOverscrollExited() {
        touchCoordinator.onOverscrollExited()
        finishAllEdgeEffects()
    }

    private fun dispatchSyntheticWebCancel(x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        val cancelEvent = MotionEvent.obtain(lastDownTimeMs, now, MotionEvent.ACTION_CANCEL, x, y, 0)
        forwardTouchToWebView(cancelEvent)
        cancelEvent.recycle()
    }

    private fun cancelWebTouchPipeline(sourceEvent: MotionEvent) {
        val cancelEvent = MotionEvent.obtain(sourceEvent)
        cancelEvent.action = MotionEvent.ACTION_CANCEL
        forwardTouchToWebView(cancelEvent)
        cancelEvent.recycle()
    }

    private fun applyEdgeEffectPull(
        dir: DampedPullDirection,
        deltaPullPx: Float,
        touchX: Float,
        touchY: Float
    ) {
        val viewWidth = width.toFloat().coerceAtLeast(1f)
        val viewHeight = height.toFloat().coerceAtLeast(1f)
        when (dir) {
            DampedPullDirection.Up -> {
                val displacement = (touchX / viewWidth).coerceIn(0f, 1f)
                bottomEdgeEffect.onPullDistance((deltaPullPx / viewHeight) * EDGE_EFFECT_PULL_GAIN, 1f - displacement)
            }
            DampedPullDirection.Down -> {
                val displacement = (touchX / viewWidth).coerceIn(0f, 1f)
                topEdgeEffect.onPullDistance((deltaPullPx / viewHeight) * EDGE_EFFECT_PULL_GAIN, displacement)
            }
            DampedPullDirection.Left -> {
                val displacement = (touchY / viewHeight).coerceIn(0f, 1f)
                rightEdgeEffect.onPullDistance((deltaPullPx / viewWidth) * EDGE_EFFECT_PULL_GAIN, displacement)
            }
            DampedPullDirection.Right -> {
                val displacement = (touchY / viewHeight).coerceIn(0f, 1f)
                leftEdgeEffect.onPullDistance((deltaPullPx / viewWidth) * EDGE_EFFECT_PULL_GAIN, 1f - displacement)
            }
        }
        postInvalidateOnAnimation()
    }

    private fun finishAllEdgeEffects() {
        topEdgeEffect.finish()
        bottomEdgeEffect.finish()
        leftEdgeEffect.finish()
        rightEdgeEffect.finish()
        postInvalidateOnAnimation()
    }

    private fun releaseAllEdgeEffects() {
        topEdgeEffect.onRelease()
        bottomEdgeEffect.onRelease()
        leftEdgeEffect.onRelease()
        rightEdgeEffect.onRelease()
        postInvalidateOnAnimation()
    }

    fun resetOverscrollState() {
        touchCoordinator.reset()
        lastDownTimeMs = 0L
        currentTouchX = 0f
        currentTouchY = 0f
        finishAllEdgeEffects()
        onOverscrollPullDelta = null
        onOverscrollRelease = null
        onOverscrollReset = null
        canPullPrev = false
        canPullNext = false
        isAtFirstPageInChapter = true
        isAtLastPageInChapter = true
        isScrollMode = false
        isVerticalWriting = false
        isRtlProgression = false
        isSelectionActive = false
    }
}
// endregion

// region 2. Touch Coordination
internal class ReaderWebViewTouchCoordinator {
    var currentPhase: TouchPipelinePhase = TouchPipelinePhase.Idle
        private set

    val isFingerTracking: Boolean
        get() = currentPhase is TouchPipelinePhase.Tracking

    fun onActionDown(x: Float, y: Float): DownCleanupAction {
        val cleanup = when (currentPhase) {
            is TouchPipelinePhase.DampedNative -> DownCleanupAction.RESET_AND_FINISH_EDGES
            is TouchPipelinePhase.NativePostCancelIdle -> DownCleanupAction.FINISH_EDGES
            is TouchPipelinePhase.Idle,
            is TouchPipelinePhase.Tracking -> DownCleanupAction.NONE
        }
        currentPhase = TouchPipelinePhase.Tracking(
            downX = x,
            downY = y,
            lastX = x,
            lastY = y
        )
        return cleanup
    }

    fun onActionPointerDown(x: Float, y: Float): PointerDownDecision = when (val phase = currentPhase) {
        is TouchPipelinePhase.Idle -> PointerDownDecision.ForwardToWeb
        is TouchPipelinePhase.Tracking -> {
            currentPhase = phase.copy(horizontalDecided = true, multiTouchSeen = true)
            PointerDownDecision.ForwardToWeb
        }
        is TouchPipelinePhase.DampedNative -> {
            currentPhase = TouchPipelinePhase.NativePostCancelIdle(
                lastDirection = null,
                lastX = x,
                lastY = y,
                multiTouchLocked = true
            )
            PointerDownDecision.ConsumeAndAbortDamped
        }
        is TouchPipelinePhase.NativePostCancelIdle -> {
            currentPhase = phase.copy(
                lastDirection = null,
                lastX = x,
                lastY = y,
                multiTouchLocked = true
            )
            PointerDownDecision.ConsumeOnly
        }
    }

    fun onActionPointerUp(): Boolean = !currentPhase.webCancelled

    fun onOverScrollBy(
        deltaX: Int = 0,
        deltaY: Int = 0,
        scrollX: Int = 0,
        scrollY: Int = 0,
        scrollRangeX: Int = 0,
        scrollRangeY: Int = 0,
        isTouchEvent: Boolean,
        currentTouchX: Float = 0f,
        currentTouchY: Float = 0f,
        isScrollMode: Boolean,
        isVerticalWriting: Boolean = false,
        isRtlProgression: Boolean = false,
        canPullPrev: Boolean,
        canPullNext: Boolean,
        isSelectionActive: Boolean
    ): DampedPullDirection? {
        val tracking = currentPhase as? TouchPipelinePhase.Tracking ?: return null
        val isTouch = isTouchEvent || isFingerTracking
        if (!isScrollMode || !isTouch || isSelectionActive || tracking.multiTouchSeen) {
            return null
        }

        val dir = if (isVerticalWriting) {
            val isAtLeft = scrollX <= OVER_SCROLL_EDGE_TOLERANCE_PX || (scrollX + deltaX <= 0)
            val isAtRight = scrollX >= scrollRangeX - OVER_SCROLL_EDGE_TOLERANCE_PX || (scrollX + deltaX >= scrollRangeX)
            val canPullRight = if (isRtlProgression) canPullNext else canPullPrev
            val canPullLeft = if (isRtlProgression) canPullPrev else canPullNext
            when {
                isAtLeft && deltaX < 0 && canPullRight -> DampedPullDirection.Right
                isAtRight && deltaX > 0 && canPullLeft -> DampedPullDirection.Left
                else -> null
            }
        } else {
            val isAtTop = scrollY <= OVER_SCROLL_EDGE_TOLERANCE_PX || (scrollY + deltaY <= 0)
            val isAtBottom = scrollY >= scrollRangeY - OVER_SCROLL_EDGE_TOLERANCE_PX || (scrollY + deltaY >= scrollRangeY)
            when {
                isAtTop && deltaY < 0 && canPullPrev -> DampedPullDirection.Down
                isAtBottom && deltaY > 0 && canPullNext -> DampedPullDirection.Up
                else -> null
            }
        } ?: return null

        currentPhase = TouchPipelinePhase.DampedNative(
            direction = dir,
            lastX = if (currentTouchX != 0f) currentTouchX else tracking.lastX,
            lastY = currentTouchY
        )
        return dir
    }

    fun onActionMove(
        x: Float,
        y: Float,
        pointerCount: Int,
        isScrollMode: Boolean,
        isVerticalWriting: Boolean = false,
        isRtlProgression: Boolean = false,
        canPullPrev: Boolean,
        canPullNext: Boolean,
        isAtFirstPageInChapter: Boolean,
        isAtLastPageInChapter: Boolean,
        isSelectionActive: Boolean,
        touchSlop: Float
    ): MoveDecision {
        if (pointerCount > 1) {
            return when (val phase = currentPhase) {
                is TouchPipelinePhase.Idle -> MoveDecision.ForwardToWeb
                is TouchPipelinePhase.Tracking -> {
                    currentPhase = phase.copy(
                        lastX = x,
                        lastY = y,
                        horizontalDecided = true,
                        multiTouchSeen = true
                    )
                    MoveDecision.ForwardToWeb
                }
                is TouchPipelinePhase.DampedNative -> {
                    currentPhase = TouchPipelinePhase.NativePostCancelIdle(
                        lastDirection = null,
                        lastX = x,
                        lastY = y,
                        multiTouchLocked = true
                    )
                    MoveDecision.ConsumeAndAbortDamped
                }
                is TouchPipelinePhase.NativePostCancelIdle -> {
                    currentPhase = phase.copy(
                        lastDirection = null,
                        lastX = x,
                        lastY = y,
                        multiTouchLocked = true
                    )
                    MoveDecision.ConsumeOnly
                }
            }
        }

        return when (val phase = currentPhase) {
            is TouchPipelinePhase.Idle -> MoveDecision.ForwardToWeb

            is TouchPipelinePhase.Tracking -> {
                val deltaX = x - phase.lastX
                val deltaY = y - phase.lastY
                var updated = phase.copy(lastX = x, lastY = y)

                val allowDirectHorizontalPull = !isScrollMode ||
                    (isVerticalWriting && isAtFirstPageInChapter && isAtLastPageInChapter)

                if (allowDirectHorizontalPull && !phase.horizontalDecided && !phase.multiTouchSeen && !isSelectionActive) {
                    val totalDx = x - phase.downX
                    val totalDy = y - phase.downY
                    val absDx = abs(totalDx)
                    val absDy = abs(totalDy)
                    if (absDx >= touchSlop || absDy >= touchSlop) {
                        updated = updated.copy(horizontalDecided = true)
                        if (absDx > absDy) {
                            val activatedDir = if (isRtlProgression) {
                                when {
                                    isAtFirstPageInChapter && totalDx < 0f && canPullPrev -> DampedPullDirection.Left
                                    isAtLastPageInChapter && totalDx > 0f && canPullNext -> DampedPullDirection.Right
                                    else -> null
                                }
                            } else {
                                when {
                                    isAtFirstPageInChapter && totalDx > 0f && canPullPrev -> DampedPullDirection.Right
                                    isAtLastPageInChapter && totalDx < 0f && canPullNext -> DampedPullDirection.Left
                                    else -> null
                                }
                            }
                            if (activatedDir != null) {
                                currentPhase = TouchPipelinePhase.DampedNative(
                                    direction = activatedDir,
                                    lastX = x,
                                    lastY = y
                                )
                                val framePull = framePullForDirection(activatedDir, deltaX, deltaY)
                                return MoveDecision.PullDamped(
                                    direction = activatedDir,
                                    framePullPx = framePull,
                                    sendWebCancel = true
                                )
                            }
                        }
                    }
                }

                currentPhase = updated
                MoveDecision.ForwardToWeb
            }

            is TouchPipelinePhase.DampedNative -> {
                val deltaX = x - phase.lastX
                val deltaY = y - phase.lastY
                currentPhase = phase.copy(lastX = x, lastY = y)
                val framePull = framePullForDirection(phase.direction, deltaX, deltaY)
                MoveDecision.PullDamped(
                    direction = phase.direction,
                    framePullPx = framePull,
                    sendWebCancel = false
                )
            }

            is TouchPipelinePhase.NativePostCancelIdle -> {
                val deltaX = x - phase.lastX
                val deltaY = y - phase.lastY
                val dir = phase.lastDirection
                if (
                    dir != null &&
                    !phase.multiTouchLocked &&
                    !isSelectionActive &&
                    canPullInDirection(
                        dir = dir,
                        isScrollMode = isScrollMode,
                        isVerticalWriting = isVerticalWriting,
                        isRtlProgression = isRtlProgression,
                        canPullPrev = canPullPrev,
                        canPullNext = canPullNext,
                        isAtFirstPageInChapter = isAtFirstPageInChapter,
                        isAtLastPageInChapter = isAtLastPageInChapter
                    )
                ) {
                    val framePull = framePullForDirection(dir, deltaX, deltaY)
                    if (framePull > 0f) {
                        currentPhase = TouchPipelinePhase.DampedNative(
                            direction = dir,
                            lastX = x,
                            lastY = y
                        )
                        return MoveDecision.PullDamped(
                            direction = dir,
                            framePullPx = framePull,
                            sendWebCancel = false
                        )
                    }
                }
                currentPhase = phase.copy(lastX = x, lastY = y)
                MoveDecision.ConsumeOnly
            }
        }
    }

    fun onOverscrollExited(): Boolean = when (val phase = currentPhase) {
        is TouchPipelinePhase.DampedNative -> {
            currentPhase = TouchPipelinePhase.NativePostCancelIdle(
                lastDirection = phase.direction,
                lastX = phase.lastX,
                lastY = phase.lastY
            )
            true
        }
        is TouchPipelinePhase.NativePostCancelIdle -> true
        is TouchPipelinePhase.Idle,
        is TouchPipelinePhase.Tracking -> false
    }

    fun onActionUp(): EndDecision = when (val phase = currentPhase) {
        is TouchPipelinePhase.Idle,
        is TouchPipelinePhase.Tracking -> {
            currentPhase = TouchPipelinePhase.Idle
            EndDecision.FORWARD_TO_WEB
        }
        is TouchPipelinePhase.DampedNative -> {
            currentPhase = TouchPipelinePhase.Idle
            EndDecision.CONSUME_AND_RELEASE
        }
        is TouchPipelinePhase.NativePostCancelIdle -> {
            currentPhase = TouchPipelinePhase.Idle
            if (phase.multiTouchLocked) EndDecision.CONSUME_AND_RESET else EndDecision.CONSUME_AND_RELEASE
        }
    }

    fun onActionCancel(): EndDecision = when (currentPhase) {
        is TouchPipelinePhase.Idle,
        is TouchPipelinePhase.Tracking -> {
            currentPhase = TouchPipelinePhase.Idle
            EndDecision.FORWARD_TO_WEB
        }
        is TouchPipelinePhase.DampedNative,
        is TouchPipelinePhase.NativePostCancelIdle -> {
            currentPhase = TouchPipelinePhase.Idle
            EndDecision.CONSUME_AND_RESET
        }
    }

    fun reset() {
        currentPhase = TouchPipelinePhase.Idle
    }
}
// endregion

// region 3. Touch Pipeline State Machine
/**
 * 单次手势（ACTION_DOWN 至 ACTION_UP/ACTION_CANCEL）的触摸所有权阶段。
 *
 * 硬不变量：一旦向 Chromium 派发 `ACTION_CANCEL`（[webCancelled] == true），该手势序列后续任何
 * `MOVE`、`POINTER_*`、`UP` 或 `CANCEL` 严禁回流至 `WebView.onTouchEvent`，直至下一轮 `ACTION_DOWN`。
 */
sealed interface TouchPipelinePhase {
    val webCancelled: Boolean

    data object Idle : TouchPipelinePhase {
        override val webCancelled: Boolean get() = false
    }

    data class Tracking(
        val downX: Float,
        val downY: Float,
        val lastX: Float,
        val lastY: Float,
        val horizontalDecided: Boolean = false,
        val multiTouchSeen: Boolean = false
    ) : TouchPipelinePhase {
        override val webCancelled: Boolean get() = false
    }

    data class DampedNative(
        val direction: DampedPullDirection,
        val lastX: Float,
        val lastY: Float
    ) : TouchPipelinePhase {
        override val webCancelled: Boolean get() = true
    }

    data class NativePostCancelIdle(
        val lastDirection: DampedPullDirection?,
        val lastX: Float,
        val lastY: Float,
        val multiTouchLocked: Boolean = false
    ) : TouchPipelinePhase {
        override val webCancelled: Boolean get() = true
    }
}

internal enum class DownCleanupAction {
    NONE,
    FINISH_EDGES,
    RESET_AND_FINISH_EDGES
}

internal sealed interface PointerDownDecision {
    data object ForwardToWeb : PointerDownDecision
    data object ConsumeOnly : PointerDownDecision
    data object ConsumeAndAbortDamped : PointerDownDecision
}

internal sealed interface MoveDecision {
    data object ForwardToWeb : MoveDecision
    data object ConsumeOnly : MoveDecision
    data object ConsumeAndAbortDamped : MoveDecision
    data class PullDamped(
        val direction: DampedPullDirection,
        val framePullPx: Float,
        val sendWebCancel: Boolean
    ) : MoveDecision
}

internal enum class EndDecision {
    FORWARD_TO_WEB,
    CONSUME_AND_RELEASE,
    CONSUME_AND_RESET
}
// endregion

// region 4. Direction Math & Edge Helpers
private const val OVER_SCROLL_EDGE_TOLERANCE_PX = 4

private fun framePullForDirection(
    dir: DampedPullDirection,
    deltaX: Float,
    deltaY: Float
): Float = when (dir) {
    DampedPullDirection.Up -> -deltaY
    DampedPullDirection.Down -> deltaY
    DampedPullDirection.Left -> -deltaX
    DampedPullDirection.Right -> deltaX
}

private fun canPullInDirection(
    dir: DampedPullDirection,
    isScrollMode: Boolean,
    isVerticalWriting: Boolean,
    isRtlProgression: Boolean,
    canPullPrev: Boolean,
    canPullNext: Boolean,
    isAtFirstPageInChapter: Boolean,
    isAtLastPageInChapter: Boolean
): Boolean = when (dir) {
    DampedPullDirection.Up -> isScrollMode && !isVerticalWriting && canPullNext
    DampedPullDirection.Down -> isScrollMode && !isVerticalWriting && canPullPrev
    DampedPullDirection.Left -> {
        val isHorizontalPullMode = !isScrollMode || isVerticalWriting
        if (!isHorizontalPullMode) {
            false
        } else if (isRtlProgression) {
            (isScrollMode || isAtFirstPageInChapter) && canPullPrev
        } else {
            (isScrollMode || isAtLastPageInChapter) && canPullNext
        }
    }
    DampedPullDirection.Right -> {
        val isHorizontalPullMode = !isScrollMode || isVerticalWriting
        if (!isHorizontalPullMode) {
            false
        } else if (isRtlProgression) {
            (isScrollMode || isAtLastPageInChapter) && canPullNext
        } else {
            (isScrollMode || isAtFirstPageInChapter) && canPullPrev
        }
    }
}
// endregion
