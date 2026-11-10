package com.dollchestra.aperire.ui.reader.host

import android.content.Context
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.webkit.ValueCallback
import com.dollchestra.aperire.domain.reader.DampedPullDirection
import com.dollchestra.aperire.ui.reader.chrome.DampedPullController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReaderWebViewTest {

    private class RecordingReaderWebView(context: Context) : ReaderWebView(context) {
        val forwardedActions = mutableListOf<Int>()
        val evaluatedScripts = mutableListOf<String>()
        var onForwardToSuper: ((MotionEvent) -> Unit)? = null

        override fun forwardTouchToWebView(event: MotionEvent): Boolean {
            forwardedActions.add(event.actionMasked)
            onForwardToSuper?.invoke(event)
            return super.forwardTouchToWebView(event)
        }

        override fun evaluateJavascript(script: String, resultCallback: ValueCallback<String>?) {
            evaluatedScripts.add(script)
            super.evaluateJavascript(script, resultCallback)
        }

        fun triggerOverScrollBy(
            deltaY: Int,
            scrollY: Int = 0,
            scrollRangeY: Int = 1000,
            isTouchEvent: Boolean = true
        ): Boolean = overScrollBy(0, deltaY, 0, scrollY, 0, scrollRangeY, 0, 0, isTouchEvent)
    }

    private lateinit var context: Context
    private lateinit var webView: RecordingReaderWebView
    private lateinit var dampedPullController: DampedPullController
    private var touchSlop: Float = 0f
    private var pullDeltaCalls = 0
    private var releaseCalls = 0
    private var resetCalls = 0
    private var prevChapterCalls = 0
    private var nextChapterCalls = 0

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        dampedPullController = DampedPullController()
        pullDeltaCalls = 0
        releaseCalls = 0
        resetCalls = 0
        prevChapterCalls = 0
        nextChapterCalls = 0

        webView = RecordingReaderWebView(context).apply {
            layout(0, 0, 1080, 1920)
            onOverscrollPullDelta = { rawDeltaPx, dir, thresholdPx ->
                pullDeltaCalls++
                val step = dampedPullController.onPullDelta(
                    rawDeltaPx = rawDeltaPx,
                    pullDirection = dir,
                    thresholdPx = thresholdPx,
                    onBoundaryHaptic = {}
                )
                if (!step.isActive) {
                    notifyOverscrollExited()
                }
                step.deltaDampedOffsetPx
            }
            onOverscrollRelease = {
                releaseCalls++
                dampedPullController.onRelease(
                    onTurnHaptic = {},
                    onPrevChapter = { prevChapterCalls++ },
                    onNextChapter = { nextChapterCalls++ }
                )
            }
            onOverscrollReset = {
                resetCalls++
                dampedPullController.reset()
            }
        }
    }

    private fun dispatchSingleTouch(
        downTime: Long,
        eventTime: Long,
        action: Int,
        x: Float,
        y: Float
    ): Boolean {
        val event = MotionEvent.obtain(downTime, eventTime, action, x, y, 0)
        return try {
            webView.onTouchEvent(event)
        } finally {
            event.recycle()
        }
    }

    private fun dispatchTwoFingerTouch(
        downTime: Long,
        eventTime: Long,
        action: Int,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float
    ): Boolean {
        val props = arrayOf(
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_FINGER
            },
            MotionEvent.PointerProperties().apply {
                id = 1
                toolType = MotionEvent.TOOL_TYPE_FINGER
            }
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                x = x0
                y = y0
                pressure = 1f
                size = 1f
            },
            MotionEvent.PointerCoords().apply {
                x = x1
                y = y1
                pressure = 1f
                size = 1f
            }
        )
        val event = MotionEvent.obtain(
            downTime,
            eventTime,
            action,
            2,
            props,
            coords,
            0,
            0,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_TOUCHSCREEN,
            0
        )
        return try {
            webView.onTouchEvent(event)
        } finally {
            event.recycle()
        }
    }

    @Test
    fun horizontalPull_cancelOnce_pullBackToZero_neverLeaksToWebView_andReEngagesSeamlessly() {
        webView.isVerticalMode = false
        webView.isAtFirstPageInChapter = true
        webView.isAtLastPageInChapter = false
        webView.canPullPrev = true
        webView.canPullNext = true

        val downTime = SystemClock.uptimeMillis()
        val startX = 200f
        val y = 400f
        val subSlopDx = touchSlop * 0.4f
        val crossSlopX = startX + touchSlop + 12f

        // 1. DOWN + sub-slop MOVE reach WebView normally
        dispatchSingleTouch(downTime, downTime, MotionEvent.ACTION_DOWN, startX, y)
        dispatchSingleTouch(downTime, downTime + 10, MotionEvent.ACTION_MOVE, startX + subSlopDx, y)
        assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE), webView.forwardedActions)
        assertTrue(webView.touchPhase is TouchPipelinePhase.Tracking)

        // 2. Cross slop rightward -> enters DampedNative(Right), sends synthetic ACTION_CANCEL once
        dispatchSingleTouch(downTime, downTime + 20, MotionEvent.ACTION_MOVE, crossSlopX, y)
        assertEquals(
            listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_CANCEL),
            webView.forwardedActions
        )
        assertTrue(webView.touchPhase is TouchPipelinePhase.DampedNative)
        assertTrue(dampedPullController.isVisible)
        val countAfterEnter = webView.forwardedActions.size

        // 3. Pull further right -> stays isolated in DampedNative
        val peakX = crossSlopX + 80f
        dispatchSingleTouch(downTime, downTime + 30, MotionEvent.ACTION_MOVE, peakX, y)
        assertEquals(countAfterEnter, webView.forwardedActions.size)
        assertTrue(dampedPullController.progress > 0f)

        // 4. Reverse left back past zero without lifting finger -> transitions to NativePostCancelIdle
        val pulledBackX = startX - 40f
        assertTrue(dispatchSingleTouch(downTime, downTime + 40, MotionEvent.ACTION_MOVE, pulledBackX, y))
        assertTrue(webView.touchPhase is TouchPipelinePhase.NativePostCancelIdle)
        assertFalse(dampedPullController.isVisible)
        assertEquals(countAfterEnter, webView.forwardedActions.size)

        // 5. Further inward MOVE still stays isolated from Chromium (hard invariant: webCancelled == true)
        assertTrue(dispatchSingleTouch(downTime, downTime + 50, MotionEvent.ACTION_MOVE, pulledBackX - 60f, y))
        assertTrue(webView.touchPhase is TouchPipelinePhase.NativePostCancelIdle)
        assertEquals(countAfterEnter, webView.forwardedActions.size)

        // 6. Pull right again without lifting -> re-engages DampedNative WITHOUT duplicate ACTION_CANCEL
        val rePullCallsBefore = pullDeltaCalls
        assertTrue(dispatchSingleTouch(downTime, downTime + 60, MotionEvent.ACTION_MOVE, pulledBackX - 10f, y))
        assertTrue(webView.touchPhase is TouchPipelinePhase.DampedNative)
        assertTrue(dampedPullController.isVisible)
        assertTrue(pullDeltaCalls > rePullCallsBefore)
        assertEquals(countAfterEnter, webView.forwardedActions.size)

        // 7. Release finger -> resets to Idle, invokes release, NEVER forwards ACTION_UP to Chromium
        assertTrue(dispatchSingleTouch(downTime, downTime + 70, MotionEvent.ACTION_UP, pulledBackX - 10f, y))
        assertEquals(TouchPipelinePhase.Idle, webView.touchPhase)
        assertEquals(1, releaseCalls)
        assertEquals(0, prevChapterCalls)
        assertEquals(countAfterEnter, webView.forwardedActions.size)

        // 8. Next gesture cleanly restores WebView ownership
        val nextDownTime = downTime + 200
        webView.forwardedActions.clear()
        dispatchSingleTouch(nextDownTime, nextDownTime, MotionEvent.ACTION_DOWN, 500f, y)
        dispatchSingleTouch(nextDownTime, nextDownTime + 10, MotionEvent.ACTION_MOVE, 502f, y)
        dispatchSingleTouch(nextDownTime, nextDownTime + 20, MotionEvent.ACTION_UP, 502f, y)
        assertEquals(
            listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP),
            webView.forwardedActions
        )
    }

    @Test
    fun verticalOverScrollBy_cancelOnce_pullBack_neverLeaksBeforeUp() {
        webView.isVerticalMode = true
        webView.canPullPrev = true
        webView.canPullNext = true

        val downTime = SystemClock.uptimeMillis()
        val x = 300f

        dispatchSingleTouch(downTime, downTime, MotionEvent.ACTION_DOWN, x, 500f)

        // Simulate Chromium scrolling to top boundary and invoking overScrollBy inside super.onTouchEvent(MOVE)
        webView.onForwardToSuper = { event ->
            if (event.actionMasked == MotionEvent.ACTION_MOVE) {
                webView.onForwardToSuper = null
                webView.triggerOverScrollBy(deltaY = -20, scrollY = 0, scrollRangeY = 1000, isTouchEvent = true)
            }
        }
        dispatchSingleTouch(downTime, downTime + 10, MotionEvent.ACTION_MOVE, x, 520f)

        assertEquals(
            listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_CANCEL),
            webView.forwardedActions
        )
        val phaseAfterCancel = webView.touchPhase as TouchPipelinePhase.DampedNative
        assertEquals(DampedPullDirection.Down, phaseAfterCancel.direction)
        val countAfterCancel = webView.forwardedActions.size

        // Pull down further -> handled natively, not forwarded
        assertTrue(dispatchSingleTouch(downTime, downTime + 20, MotionEvent.ACTION_MOVE, x, 580f))
        assertTrue(dampedPullController.isVisible)
        assertEquals(countAfterCancel, webView.forwardedActions.size)

        // Push back past zero -> exits to NativePostCancelIdle without forwarding MOVE
        assertTrue(dispatchSingleTouch(downTime, downTime + 30, MotionEvent.ACTION_MOVE, x, 500f))
        assertTrue(webView.touchPhase is TouchPipelinePhase.NativePostCancelIdle)
        assertFalse(dampedPullController.isVisible)
        assertEquals(countAfterCancel, webView.forwardedActions.size)

        // Continue moving up + release -> neither MOVE nor UP leaks to WebView
        assertTrue(dispatchSingleTouch(downTime, downTime + 40, MotionEvent.ACTION_MOVE, x, 460f))
        assertTrue(dispatchSingleTouch(downTime, downTime + 50, MotionEvent.ACTION_UP, x, 460f))
        assertEquals(TouchPipelinePhase.Idle, webView.touchPhase)
        assertEquals(1, releaseCalls)
        assertEquals(countAfterCancel, webView.forwardedActions.size)
    }

    @Test
    fun verticalOverScrollBy_duringFlingWhenIdle_neverActivatesDampedPull() {
        webView.isVerticalMode = true
        webView.canPullPrev = true
        webView.canPullNext = true

        webView.triggerOverScrollBy(deltaY = -30, scrollY = 0, scrollRangeY = 1000, isTouchEvent = false)
        assertEquals(TouchPipelinePhase.Idle, webView.touchPhase)
        assertTrue(webView.forwardedActions.isEmpty())
    }

    @Test
    fun multiTouchDuringDampedPull_abortsSafelyAndStaysIsolatedUntilNextDown() {
        webView.isVerticalMode = false
        webView.isAtLastPageInChapter = true
        webView.isAtFirstPageInChapter = false
        webView.canPullNext = true

        val downTime = SystemClock.uptimeMillis()
        val startX = 600f
        val y = 400f
        val pullLeftX = startX - touchSlop - 40f

        dispatchSingleTouch(downTime, downTime, MotionEvent.ACTION_DOWN, startX, y)
        dispatchSingleTouch(downTime, downTime + 10, MotionEvent.ACTION_MOVE, pullLeftX, y)
        assertTrue(webView.touchPhase is TouchPipelinePhase.DampedNative)
        assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL), webView.forwardedActions)
        val countAfterCancel = webView.forwardedActions.size

        // Second finger touches down mid-pull -> abort damped pull & stay isolated from Chromium
        val pointerDownAction = MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        assertTrue(dispatchTwoFingerTouch(downTime, downTime + 20, pointerDownAction, pullLeftX, y, 700f, y))
        assertEquals(1, resetCalls)
        assertFalse(dampedPullController.isVisible)
        val postMultiPhase = webView.touchPhase as TouchPipelinePhase.NativePostCancelIdle
        assertTrue(postMultiPhase.multiTouchLocked)
        assertEquals(countAfterCancel, webView.forwardedActions.size)

        // Multi-touch MOVE, POINTER_UP, and single-finger MOVE after lifting second finger never re-enter or leak
        assertTrue(dispatchTwoFingerTouch(downTime, downTime + 30, MotionEvent.ACTION_MOVE, pullLeftX - 40f, y, 710f, y))
        val pointerUpAction = MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        assertTrue(dispatchTwoFingerTouch(downTime, downTime + 40, pointerUpAction, pullLeftX - 40f, y, 710f, y))
        assertTrue(dispatchSingleTouch(downTime, downTime + 50, MotionEvent.ACTION_MOVE, pullLeftX - 90f, y))
        assertTrue(webView.touchPhase is TouchPipelinePhase.NativePostCancelIdle)
        assertEquals(countAfterCancel, webView.forwardedActions.size)

        // Final ACTION_UP resets cleanly without chapter turn or WebView leak
        assertTrue(dispatchSingleTouch(downTime, downTime + 60, MotionEvent.ACTION_UP, pullLeftX - 90f, y))
        assertEquals(TouchPipelinePhase.Idle, webView.touchPhase)
        assertEquals(0, releaseCalls)
        assertEquals(0, nextChapterCalls)
        assertEquals(countAfterCancel, webView.forwardedActions.size)

        // Next gesture forwards cleanly
        val nextDown = downTime + 200
        webView.forwardedActions.clear()
        dispatchSingleTouch(nextDown, nextDown, MotionEvent.ACTION_DOWN, 500f, y)
        assertEquals(listOf(MotionEvent.ACTION_DOWN), webView.forwardedActions)
    }

    @Test
    fun multiTouchBeforeCancel_forwardsCleanlyAndBlocksDampedActivation() {
        webView.isVerticalMode = false
        webView.isAtFirstPageInChapter = true
        webView.canPullPrev = true

        val downTime = SystemClock.uptimeMillis()
        val pointerDownAction = MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        val pointerUpAction = MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)

        dispatchSingleTouch(downTime, downTime, MotionEvent.ACTION_DOWN, 200f, 400f)
        dispatchTwoFingerTouch(downTime, downTime + 10, pointerDownAction, 200f, 400f, 300f, 400f)
        dispatchTwoFingerTouch(downTime, downTime + 20, MotionEvent.ACTION_MOVE, 240f, 400f, 340f, 400f)
        dispatchTwoFingerTouch(downTime, downTime + 30, pointerUpAction, 240f, 400f, 340f, 400f)
        dispatchSingleTouch(downTime, downTime + 40, MotionEvent.ACTION_MOVE, 350f, 400f)
        dispatchSingleTouch(downTime, downTime + 50, MotionEvent.ACTION_UP, 350f, 400f)

        assertEquals(TouchPipelinePhase.Idle, webView.touchPhase)
        assertEquals(0, pullDeltaCalls)
        assertEquals(
            listOf(
                MotionEvent.ACTION_DOWN,
                MotionEvent.ACTION_POINTER_DOWN,
                MotionEvent.ACTION_MOVE,
                MotionEvent.ACTION_POINTER_UP,
                MotionEvent.ACTION_MOVE,
                MotionEvent.ACTION_UP
            ),
            webView.forwardedActions
        )
    }

    @Test
    fun syncTouchSlopToWeb_evaluatesNormalizedCssPxThreshold() {
        val expectedSlop = maxOf(8f, touchSlop / context.resources.displayMetrics.density)
        assertEquals(expectedSlop, webView.computeDragSlopCssPx(), 0.001f)

        webView.syncTouchSlopToWeb()
        assertEquals(
            listOf("window.__MR_DRAG_SLOP_CSS_PX__ = $expectedSlop;"),
            webView.evaluatedScripts
        )
    }

    @Test
    fun singlePageChapter_allowsHorizontalDampedPullInBothDirections() {
        webView.isVerticalMode = false
        webView.canPullPrev = true
        webView.canPullNext = true
        webView.isAtFirstPageInChapter = true
        webView.isAtLastPageInChapter = true

        val downTime = SystemClock.uptimeMillis()
        val startX = 500f
        val y = 400f

        dispatchSingleTouch(downTime, downTime, MotionEvent.ACTION_DOWN, startX, y)
        dispatchSingleTouch(downTime, downTime + 10, MotionEvent.ACTION_MOVE, startX + touchSlop + 20f, y)
        val rightPhase = webView.touchPhase as TouchPipelinePhase.DampedNative
        assertEquals(DampedPullDirection.Right, rightPhase.direction)
        dispatchSingleTouch(downTime, downTime + 20, MotionEvent.ACTION_UP, startX + touchSlop + 20f, y)
        assertEquals(TouchPipelinePhase.Idle, webView.touchPhase)

        val secondDownTime = downTime + 200
        dispatchSingleTouch(secondDownTime, secondDownTime, MotionEvent.ACTION_DOWN, startX, y)
        dispatchSingleTouch(secondDownTime, secondDownTime + 10, MotionEvent.ACTION_MOVE, startX - touchSlop - 20f, y)
        val leftPhase = webView.touchPhase as TouchPipelinePhase.DampedNative
        assertEquals(DampedPullDirection.Left, leftPhase.direction)
        dispatchSingleTouch(secondDownTime, secondDownTime + 20, MotionEvent.ACTION_UP, startX - touchSlop - 20f, y)
        assertEquals(TouchPipelinePhase.Idle, webView.touchPhase)
    }
}
