package com.dollchestra.aperire.ui.reader.host

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.view.MotionEvent
import android.webkit.WebView
import android.widget.EdgeEffect
import com.dollchestra.aperire.domain.reader.math.DampedOverscrollMath

/**
 * 专为富文本与垂直连续排版定制的阅读器 WebView 宿主视图。
 *
 * 承担职责：
 * 1. 垂直模式手势解耦：正文由 Chromium 合成器以硬件加速自主滚动，JavaScript 端无需拦截 touchmove；
 * 2. 触边越界捕获：通过 [overScrollBy] 首帧捕获越界物理增量并激活阻尼过渡态（[isDampedActive]）；
 * 3. 阻尼手势拦截：进入阻尼区后在 [onTouchEvent] 中消费后续 ACTION_MOVE 手势并锁定内容滚移；
 * 4. 物理拉伸渲染：基于 [DampedOverscrollMath] 阻尼计算模型，驱动 Android 12+ 原生 [EdgeEffect]
 *    在 [draw] 中执行 RenderNode Stretch 弹性拉伸与阻尼回弹。
 * 边界声明：不负责 EPUB 包内容解析或 DOM 结构重排。
 *
 * 属于 UI Host 视图像素级基础设施，生命周期由 [EpubWebViewPool] 托管。
 * 必须在主线程（Main Thread）中初始化与操作，非线程安全。
 *
 * @param context 视图上下文
 */
@SuppressLint("ViewConstructor")
class ReaderWebView(context: Context) : WebView(context) {
    var isVerticalMode: Boolean = false
    var canPullPrev: Boolean = false
    var canPullNext: Boolean = false
    var pullThresholdDp: Float = DampedOverscrollMath.THRESHOLD_DP
    var onOverscrollProgress: ((progress: Float, direction: String) -> Unit)? = null
    var onOverscrollRelease: ((triggered: Boolean, direction: String) -> Unit)? = null
    var onHapticTriggered: (() -> Unit)? = null

    private val topEdgeEffect = EdgeEffect(context)
    private val bottomEdgeEffect = EdgeEffect(context)

    private var isDampedActive = false
    private var overscrollDirection: String? = null
    private var lastTouchY = 0f
    private var accumulatedOverscroll = 0f
    private var hapticTriggered = false
    private var currentTouchY = 0f
    private var isFingerDown = false

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        topEdgeEffect.setSize(w, h)
        bottomEdgeEffect.setSize(w, h)
    }

    override fun draw(canvas: Canvas) {
        super.draw(canvas)
        var needsInvalidate = false
        if (!topEdgeEffect.isFinished) {
            val restoreCount = canvas.save()
            canvas.translate(scrollX.toFloat(), scrollY.toFloat())
            if (topEdgeEffect.draw(canvas)) {
                needsInvalidate = true
            }
            canvas.restoreToCount(restoreCount)
        }
        if (!bottomEdgeEffect.isFinished) {
            val restoreCount = canvas.save()
            val w = width.toFloat()
            val h = height.toFloat()
            canvas.translate(-w + scrollX, h + scrollY)
            canvas.rotate(180f, w, 0f)
            if (bottomEdgeEffect.draw(canvas)) {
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
        if (!isVerticalMode || !isTouch) return result

        // 仅在尚未进入阻尼状态时，由越界第一帧捕获启动锚点 boundY
        if (!isDampedActive) {
            val isAtTop = scrollY <= 4 || (scrollY + deltaY <= 0)
            val isAtBottom = scrollY >= scrollRangeY - 4 || (scrollY + deltaY >= scrollRangeY)

            if (isAtTop && deltaY < 0 && canPullPrev) {
                isDampedActive = true
                overscrollDirection = "down"
                lastTouchY = currentTouchY
                accumulatedOverscroll = 0f
                hapticTriggered = false
                onOverscrollProgress?.invoke(0f, "down")
            } else if (isAtBottom && deltaY > 0 && canPullNext) {
                isDampedActive = true
                overscrollDirection = "up"
                lastTouchY = currentTouchY
                accumulatedOverscroll = 0f
                hapticTriggered = false
                onOverscrollProgress?.invoke(0f, "up")
            }
        }

        return result
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isVerticalMode) {
            return super.onTouchEvent(event)
        }

        currentTouchY = event.y

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isFingerDown = true
                lastTouchY = event.y
                if (isDampedActive) {
                    isDampedActive = false
                    overscrollDirection = null
                    accumulatedOverscroll = 0f
                    hapticTriggered = false
                    topEdgeEffect.finish()
                    bottomEdgeEffect.finish()
                    postInvalidateOnAnimation()
                }
                return super.onTouchEvent(event)
            }
            MotionEvent.ACTION_MOVE -> {
                isFingerDown = true
                val currentY = event.y
                val deltaY = currentY - lastTouchY
                lastTouchY = currentY

                if (isDampedActive) {
                    val density = resources.displayMetrics.density
                    val threshold = DampedOverscrollMath.thresholdPx(density, pullThresholdDp)
                    val maxPull = DampedOverscrollMath.maxPullPx(threshold)
                    val dir = overscrollDirection
                    val previousAccumulated = accumulatedOverscroll
                    val displacement = if (width > 0) (event.x / width.toFloat()).coerceIn(0f, 1f) else 0.5f
                    val viewHeight = if (height > 0) height.toFloat() else 1000f

                    // 计算沿阻尼拉动方向的手指物理增量 (向拉出方向为正，向推回取消方向为负)
                    val framePull = when (dir) {
                        "up" -> -deltaY    // 触底上拉：手指向上移动 (deltaY < 0) 为拉出阻尼
                        "down" -> deltaY   // 触顶下拉：手指向下移动 (deltaY > 0) 为拉出阻尼
                        else -> 0f
                    }

                    val frameIncrement = if (framePull > 0f) {
                        // 正向拉动：根据当前累积位移施加渐进物理摩擦力
                        val friction = DampedOverscrollMath.calculateFriction(accumulatedOverscroll, threshold)
                        framePull * friction
                    } else {
                        // 反向推回：1:1 原速即刻扣减，无需滑回物理起点
                        framePull
                    }

                    val newAccumulated = accumulatedOverscroll + frameIncrement

                    if (newAccumulated <= 0f) {
                        // 用户反向滑动彻底抵消了拉出位移：平滑退出阻尼状态，恢复 Chromium 正文滚动
                        isDampedActive = false
                        overscrollDirection = null
                        accumulatedOverscroll = 0f
                        hapticTriggered = false
                        onOverscrollProgress?.invoke(0f, "")
                        topEdgeEffect.finish()
                        bottomEdgeEffect.finish()
                        postInvalidateOnAnimation()
                        return super.onTouchEvent(event)
                    }

                    accumulatedOverscroll = newAccumulated.coerceAtMost(maxPull)
                    val progress = DampedOverscrollMath.progress(accumulatedOverscroll, threshold)
                    onOverscrollProgress?.invoke(progress, dir ?: "")

                    // 基于真实增量驱动原生 Stretch EdgeEffect
                    val deltaPull = accumulatedOverscroll - previousAccumulated
                    val deltaDistance = (deltaPull / viewHeight) * 1.8f
                    if (dir == "up") {
                        bottomEdgeEffect.onPullDistance(deltaDistance, displacement)
                    } else if (dir == "down") {
                        topEdgeEffect.onPullDistance(deltaDistance, displacement)
                    }
                    postInvalidateOnAnimation()

                    if (progress >= 1.0f && !hapticTriggered) {
                        hapticTriggered = true
                        onHapticTriggered?.invoke()
                    } else if (progress < 0.85f && hapticTriggered) {
                        hapticTriggered = false
                    }
                    return true
                }
                return super.onTouchEvent(event)
            }
            MotionEvent.ACTION_UP -> {
                isFingerDown = false
                if (isDampedActive) {
                    val density = resources.displayMetrics.density
                    val threshold = DampedOverscrollMath.thresholdPx(density, pullThresholdDp)
                    val progress = DampedOverscrollMath.progress(accumulatedOverscroll, threshold)
                    val triggered = progress >= 1.0f
                    val dir = overscrollDirection
                    if (dir != null) {
                        onOverscrollRelease?.invoke(triggered, dir)
                    }
                    isDampedActive = false
                    overscrollDirection = null
                    accumulatedOverscroll = 0f
                    hapticTriggered = false
                    onOverscrollProgress?.invoke(0f, "")

                    // 释放 EdgeEffect，交由系统弹簧平滑弹平拉伸
                    topEdgeEffect.onRelease()
                    bottomEdgeEffect.onRelease()
                    postInvalidateOnAnimation()
                    return true
                }
                return super.onTouchEvent(event)
            }
            MotionEvent.ACTION_CANCEL -> {
                isFingerDown = false
                if (isDampedActive) {
                    isDampedActive = false
                    overscrollDirection = null
                    accumulatedOverscroll = 0f
                    hapticTriggered = false
                    onOverscrollProgress?.invoke(0f, "")
                    topEdgeEffect.onRelease()
                    bottomEdgeEffect.onRelease()
                    postInvalidateOnAnimation()
                    return true
                }
                return super.onTouchEvent(event)
            }
        }
        return super.onTouchEvent(event)
    }

    /**
     * 重置阻尼过卷物理状态与监听器引用。
     *
     * 终止 EdgeEffect 动画管线，清空方向、阻尼位移、触点坐标及所有外部手势监听回调。
     */
    fun resetOverscrollState() {
        isDampedActive = false
        overscrollDirection = null
        lastTouchY = 0f
        accumulatedOverscroll = 0f
        hapticTriggered = false
        currentTouchY = 0f
        isFingerDown = false
        topEdgeEffect.finish()
        bottomEdgeEffect.finish()
        postInvalidateOnAnimation()
        onOverscrollProgress = null
        onOverscrollRelease = null
        onHapticTriggered = null
        canPullPrev = false
        canPullNext = false
        isVerticalMode = false
    }
}
