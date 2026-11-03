package com.dollchestra.aperire.ui.reader.host

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.view.ActionMode
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.webkit.WebView
import android.widget.EdgeEffect
import com.dollchestra.aperire.domain.reader.DampedOverscrollMath
import com.dollchestra.aperire.domain.reader.DampedPullDirection
import kotlin.math.abs

/**
 * 专为富文本排版定制的阅读器 WebView 宿主视图。
 *
 * 承担职责：
 * 1. 全模式原生边界阻尼收口：同时接管垂直连续滚动（Up/Down）与水平分页（Left/Right）的四向触边阻尼切章手势；
 * 2. 触边越界捕获：垂直模式通过 [overScrollBy] 捕获 Chromium 滚动越界；水平模式通过 [onTouchEvent] 检测首尾页边界拉动并派发合成 `ACTION_CANCEL` 终止 JS 拖拽；
 * 3. 物理拉伸渲染：基于 [onOverscrollPullDelta] 返回的阻尼增量驱动 Android 12+ 原生四向 [EdgeEffect] 执行 RenderNode Stretch 弹性拉伸与回弹。
 */
@SuppressLint("ViewConstructor")
class ReaderWebView(context: Context) : WebView(context) {
    var isVerticalMode: Boolean = false
    var canPullPrev: Boolean = false
    var canPullNext: Boolean = false
    var isAtFirstPageInChapter: Boolean = true
    var isAtLastPageInChapter: Boolean = true
    var isSelectionActive: Boolean = false
    var pullThresholdDp: Float = DampedOverscrollMath.THRESHOLD_DP
    var onOverscrollPullDelta: ((rawDeltaPx: Float, direction: DampedPullDirection, thresholdPx: Float) -> Float)? = null
    var onOverscrollRelease: (() -> Unit)? = null
    var onOverscrollReset: (() -> Unit)? = null

    override fun startActionMode(callback: ActionMode.Callback?): ActionMode? = null

    override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? = null

    override fun startActionModeForChild(originalView: View?, callback: ActionMode.Callback?): ActionMode? = null

    override fun startActionModeForChild(originalView: View?, callback: ActionMode.Callback?, type: Int): ActionMode? = null

    private val touchSlop: Int = ViewConfiguration.get(context).scaledTouchSlop

    private val topEdgeEffect = EdgeEffect(context)
    private val bottomEdgeEffect = EdgeEffect(context)
    private val leftEdgeEffect = EdgeEffect(context)
    private val rightEdgeEffect = EdgeEffect(context)

    private var isDampedActive = false
    private var overscrollDirection: DampedPullDirection? = null
    private var downX = 0f
    private var downY = 0f
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var currentTouchY = 0f
    private var isFingerDown = false
    private var isHorizontalDragUndecided = false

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

        val isTouch = isTouchEvent || isFingerDown
        if (!isVerticalMode || !isTouch || isSelectionActive) return result

        if (!isDampedActive) {
            val isAtTop = scrollY <= 4 || (scrollY + deltaY <= 0)
            val isAtBottom = scrollY >= scrollRangeY - 4 || (scrollY + deltaY >= scrollRangeY)

            if (isAtTop && deltaY < 0 && canPullPrev) {
                isDampedActive = true
                overscrollDirection = DampedPullDirection.Down
                lastTouchY = currentTouchY
            } else if (isAtBottom && deltaY > 0 && canPullNext) {
                isDampedActive = true
                overscrollDirection = DampedPullDirection.Up
                lastTouchY = currentTouchY
            }
        }

        return result
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        currentTouchY = event.y

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isFingerDown = true
                downX = event.x
                downY = event.y
                lastTouchX = event.x
                lastTouchY = event.y
                isHorizontalDragUndecided = !isVerticalMode
                if (isDampedActive) {
                    abortDampedPull(finishEdgeEffects = true)
                }
                return super.onTouchEvent(event)
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                if (isDampedActive) {
                    abortDampedPull(finishEdgeEffects = false)
                }
                isHorizontalDragUndecided = false
                return super.onTouchEvent(event)
            }

            MotionEvent.ACTION_MOVE -> {
                isFingerDown = true
                if (event.pointerCount > 1) {
                    if (isDampedActive) {
                        abortDampedPull(finishEdgeEffects = false)
                    }
                    isHorizontalDragUndecided = false
                    return super.onTouchEvent(event)
                }

                val currentX = event.x
                val currentY = event.y
                val deltaX = currentX - lastTouchX
                val deltaY = currentY - lastTouchY
                lastTouchX = currentX
                lastTouchY = currentY

                if (!isVerticalMode && !isDampedActive && isHorizontalDragUndecided && !isSelectionActive) {
                    val totalDx = currentX - downX
                    val totalDy = currentY - downY
                    val absDx = abs(totalDx)
                    val absDy = abs(totalDy)
                    if (absDx >= touchSlop || absDy >= touchSlop) {
                        isHorizontalDragUndecided = false
                        if (absDx > absDy) {
                            if (isAtFirstPageInChapter && totalDx > 0f && canPullPrev) {
                                isDampedActive = true
                                overscrollDirection = DampedPullDirection.Right
                                cancelWebTouchPipeline(event)
                            } else if (isAtLastPageInChapter && totalDx < 0f && canPullNext) {
                                isDampedActive = true
                                overscrollDirection = DampedPullDirection.Left
                                cancelWebTouchPipeline(event)
                            }
                        }
                    }
                }

                val dir = overscrollDirection
                if (isDampedActive && dir != null) {
                    val density = resources.displayMetrics.density
                    val threshold = DampedOverscrollMath.thresholdPx(density, pullThresholdDp)
                    val framePull = when (dir) {
                        DampedPullDirection.Up -> -deltaY
                        DampedPullDirection.Down -> deltaY
                        DampedPullDirection.Left -> -deltaX
                        DampedPullDirection.Right -> deltaX
                    }

                    val deltaPull = onOverscrollPullDelta?.invoke(framePull, dir, threshold) ?: 0f
                    if (deltaPull == 0f && framePull < 0f && !hasActiveOverscroll()) {
                        return super.onTouchEvent(event)
                    }

                    applyEdgeEffectPull(dir, deltaPull, currentX, currentY)
                    return true
                }
                return super.onTouchEvent(event)
            }

            MotionEvent.ACTION_UP -> {
                isFingerDown = false
                isHorizontalDragUndecided = false
                if (isDampedActive) {
                    isDampedActive = false
                    overscrollDirection = null
                    onOverscrollRelease?.invoke()
                    releaseAllEdgeEffects()
                    return true
                }
                return super.onTouchEvent(event)
            }

            MotionEvent.ACTION_CANCEL -> {
                isFingerDown = false
                isHorizontalDragUndecided = false
                if (isDampedActive) {
                    abortDampedPull(finishEdgeEffects = false)
                    return true
                }
                return super.onTouchEvent(event)
            }
        }
        return super.onTouchEvent(event)
    }

    private fun hasActiveOverscroll(): Boolean = isDampedActive

    fun notifyOverscrollExited() {
        isDampedActive = false
        overscrollDirection = null
        finishAllEdgeEffects()
    }

    private fun cancelWebTouchPipeline(sourceEvent: MotionEvent) {
        val cancelEvent = MotionEvent.obtain(sourceEvent)
        cancelEvent.action = MotionEvent.ACTION_CANCEL
        super.onTouchEvent(cancelEvent)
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
                bottomEdgeEffect.onPullDistance((deltaPullPx / viewHeight) * 1.8f, 1f - displacement)
            }
            DampedPullDirection.Down -> {
                val displacement = (touchX / viewWidth).coerceIn(0f, 1f)
                topEdgeEffect.onPullDistance((deltaPullPx / viewHeight) * 1.8f, displacement)
            }
            DampedPullDirection.Left -> {
                val displacement = (touchY / viewHeight).coerceIn(0f, 1f)
                rightEdgeEffect.onPullDistance((deltaPullPx / viewWidth) * 1.8f, displacement)
            }
            DampedPullDirection.Right -> {
                val displacement = (touchY / viewHeight).coerceIn(0f, 1f)
                leftEdgeEffect.onPullDistance((deltaPullPx / viewWidth) * 1.8f, 1f - displacement)
            }
        }
        postInvalidateOnAnimation()
    }

    private fun abortDampedPull(finishEdgeEffects: Boolean) {
        isDampedActive = false
        overscrollDirection = null
        onOverscrollReset?.invoke()
        if (finishEdgeEffects) {
            finishAllEdgeEffects()
        } else {
            releaseAllEdgeEffects()
        }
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

    /**
     * 重置阻尼过卷物理状态与监听器引用。
     */
    fun resetOverscrollState() {
        isDampedActive = false
        overscrollDirection = null
        downX = 0f
        downY = 0f
        lastTouchX = 0f
        lastTouchY = 0f
        currentTouchY = 0f
        isFingerDown = false
        isHorizontalDragUndecided = false
        finishAllEdgeEffects()
        onOverscrollPullDelta = null
        onOverscrollRelease = null
        onOverscrollReset = null
        canPullPrev = false
        canPullNext = false
        isAtFirstPageInChapter = true
        isAtLastPageInChapter = true
        isVerticalMode = false
        isSelectionActive = false
    }
}
