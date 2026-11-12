package com.dollchestra.aperire.ui.navigation

import android.os.Looper
import androidx.activity.BackEventCompat
import androidx.compose.animation.core.Easing
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.unit.IntSize
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows

@RunWith(RobolectricTestRunner::class)
class StageTransitionTest {

    private lateinit var frameClock: TestFrameClock
    private lateinit var scopeJob: kotlinx.coroutines.CompletableJob
    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        frameClock = TestFrameClock()
        scopeJob = SupervisorJob()
        scope = CoroutineScope(scopeJob + Dispatchers.Main + frameClock)
    }

    @After
    fun tearDown() {
        scope.cancel()
        idleMainLooper()
    }

    private fun createController(): AospStageTransitionController =
        AospStageTransitionController(
            scope = scope,
            emphasizedEasing = Easing { it },
        )

    private fun idleMainLooper() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun drainFramesOnly(maxSteps: Int = 200) {
        idleMainLooper()
        var steps = 0
        while (steps < maxSteps && frameClock.hasWaiters) {
            frameClock.advanceFrame(16_000_000L)
            idleMainLooper()
            steps++
        }
    }

    private fun drainAllAnimations(controller: AospStageTransitionController, maxSteps: Int = 200) {
        idleMainLooper()
        var steps = 0
        while (steps < maxSteps && (frameClock.hasWaiters || controller.isActive)) {
            frameClock.advanceFrame(16_000_000L)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS)
            steps++
        }
        idleMainLooper()
    }

    @Test
    fun `startForwardOpen separates ForwardOpen from ForwardSettleHold before final reset`() {
        val controller = createController()
        val widthPx = 1080f

        controller.startForwardOpen(
            exitingBottomKey = "bottom",
            enteringTopKey = "top",
            containerWidthPx = widthPx,
            darkTheme = true,
            isRtl = false,
        )

        assertTrue(controller.isActive)
        assertFalse(controller.isClosing)
        assertFalse(controller.isPredictiveActive)
        assertTrue(controller.isEntering("top"))
        assertFalse(controller.isEntering("bottom"))
        assertFalse(controller.isExiting("top"))
        assertFalse(controller.isExiting("bottom"))
        assertEquals("bottom", controller.bottomKey)
        assertEquals("top", controller.topKey)
        assertEquals(widthPx, controller.topTransform.translationX, 0.01f)
        assertEquals(1f, controller.topTransform.alpha, 0.0001f)
        assertEquals(0f, controller.bottomTransform.translationX, 0.01f)
        assertEquals(1f, controller.bottomTransform.alpha, 0.0001f)

        drainFramesOnly()

        // 450ms 动画结束后进入 200ms ForwardSettleHold，保持底层挂载且不暴露 entering/exiting 语义
        assertTrue(controller.isActive)
        assertFalse(controller.isClosing)
        assertFalse(controller.isEntering("top"))
        assertFalse(controller.isExiting("top"))
        assertEquals("bottom", controller.bottomKey)
        assertEquals("top", controller.topKey)
        assertEquals(PageLayerTransform.Identity, controller.topTransform)
        assertEquals(-widthPx * 0.25f, controller.bottomTransform.translationX, 0.01f)
        assertEquals(1f, controller.bottomTransform.alpha, 0.0001f)
        assertEquals(0f, controller.scrimAlpha, 0.0001f)

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS)
        assertTrue(controller.isActive)
        assertFalse(controller.isEntering("top"))
        assertFalse(controller.isExiting("top"))
        assertEquals("bottom", controller.bottomKey)

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(60, TimeUnit.MILLISECONDS)
        assertFalse(controller.isActive)
        assertFalse(controller.isEntering("top"))
        assertFalse(controller.isExiting("top"))
        assertNull(controller.bottomKey)
        assertNull(controller.topKey)
    }

    @Test
    fun `forward and backward transitions keep both pages opaque without uncovered edge gaps`() {
        val controller = createController()
        val widthPx = 1080f

        controller.startForwardOpen(
            exitingBottomKey = "bottom",
            enteringTopKey = "top",
            containerWidthPx = widthPx,
            darkTheme = true,
            isRtl = false,
        )

        idleMainLooper()
        repeat(20) {
            frameClock.advanceFrame(16_000_000L)
            idleMainLooper()
            assertEquals(1f, controller.topTransform.alpha, 0.0001f)
            assertEquals(1f, controller.bottomTransform.alpha, 0.0001f)
            assertTrue(controller.topTransform.translationX <= widthPx + controller.bottomTransform.translationX + 0.01f)
            assertTrue(controller.scrimAlpha > 0f)
        }
        drainAllAnimations(controller)

        var finishedCount = 0
        controller.startBackwardClose(
            enteringBottomKey = "bottom",
            exitingTopKey = "top",
            containerWidthPx = widthPx,
            darkTheme = true,
            isRtl = false,
            onFinished = { finishedCount++ },
        )

        idleMainLooper()
        repeat(20) {
            frameClock.advanceFrame(16_000_000L)
            idleMainLooper()
            assertEquals(1f, controller.topTransform.alpha, 0.0001f)
            assertEquals(1f, controller.bottomTransform.alpha, 0.0001f)
            assertTrue(controller.topTransform.translationX <= widthPx + controller.bottomTransform.translationX + 0.01f)
            assertTrue(controller.scrimAlpha > 0f)
        }
        drainAllAnimations(controller)
        assertEquals(1, finishedCount)
        assertEquals(0f, controller.scrimAlpha, 0.0001f)
    }

    @Test
    fun `startBackwardClose sets exiting semantics, invokes onFinished, and resets`() {
        val controller = createController()
        var finishedCount = 0

        controller.startBackwardClose(
            enteringBottomKey = "bottom",
            exitingTopKey = "top",
            containerWidthPx = 1080f,
            darkTheme = false,
            isRtl = false,
            onFinished = { finishedCount++ },
        )

        assertTrue(controller.isActive)
        assertTrue(controller.isClosing)
        assertFalse(controller.isEntering("top"))
        assertTrue(controller.isExiting("top"))
        assertFalse(controller.isExiting("bottom"))
        assertEquals(0, finishedCount)

        drainAllAnimations(controller)

        assertEquals(1, finishedCount)
        assertFalse(controller.isActive)
        assertFalse(controller.isClosing)
        assertFalse(controller.isExiting("top"))
        assertNull(controller.bottomKey)
        assertNull(controller.topKey)
    }

    @Test
    fun `collectPredictiveBackGesture snapshots initial bounds and tracks exiting across commit and cancel`() {
        val controller = createController()
        val portraitReference = createController()
        val landscapeReference = createController()

        val portraitSize = IntSize(1080, 2400)
        val landscapeSize = IntSize(2400, 1080)

        portraitReference.startPredictiveGesture("bottom", "top", 500f, BackEventCompat.EDGE_LEFT, portraitSize, 3f, 48f, false)
        portraitReference.updatePredictiveGesture(0.25f, 500f, frameTimeMillis = 100L)
        portraitReference.updatePredictiveGesture(0.5f, 500f, frameTimeMillis = 116L)

        landscapeReference.startPredictiveGesture("bottom", "top", 500f, BackEventCompat.EDGE_LEFT, landscapeSize, 3f, 48f, false)
        landscapeReference.updatePredictiveGesture(0.25f, 500f, frameTimeMillis = 100L)
        landscapeReference.updatePredictiveGesture(0.5f, 500f, frameTimeMillis = 116L)

        var callerContainerSize = portraitSize
        var commitCount = 0
        var fallbackCount = 0

        // 1. 手势开始时快照初始 bounds，拖拽途中外部容器尺寸突变不应撕裂当前手势，并正确完成 commit -> reset
        val commitChannel = Channel<BackEventCompat>(Channel.UNLIMITED)
        val commitJob = scope.launch {
            controller.collectPredictiveBackGesture(
                progressFlow = commitChannel.receiveAsFlow(),
                enteringBottomKey = "bottom",
                closingTopKey = "top",
                size = callerContainerSize,
                density = 3f,
                cornerRadius = 48f,
                darkTheme = false,
                onCommitted = { commitCount++ },
                onClickFallback = { fallbackCount++ },
            )
        }
        idleMainLooper()
        commitChannel.trySend(BackEventCompat(10f, 500f, 0.25f, BackEventCompat.EDGE_LEFT))
        idleMainLooper()

        assertTrue(controller.isActive)
        assertTrue(controller.isPredictiveActive)
        assertFalse(controller.isClosing)
        assertFalse(controller.isEntering("top"))
        assertTrue(controller.isExiting("top"))
        assertFalse(controller.isExiting("bottom"))

        callerContainerSize = landscapeSize
        commitChannel.trySend(BackEventCompat(10f, 500f, 0.5f, BackEventCompat.EDGE_LEFT))
        idleMainLooper()

        val midDragPortraitTransform = controller.topTransform
        assertEquals(portraitReference.topTransform, midDragPortraitTransform)
        assertNotEquals(landscapeReference.topTransform, midDragPortraitTransform)
        assertTrue(abs(landscapeReference.topTransform.translationX - midDragPortraitTransform.translationX) > 1f)

        commitChannel.close()
        idleMainLooper()

        assertTrue(commitJob.isCompleted)
        assertTrue(controller.isActive)
        assertTrue(controller.isClosing)
        assertTrue(controller.isPredictiveActive)
        assertTrue(controller.isExiting("top"))
        assertEquals(0, commitCount)

        drainAllAnimations(controller)
        assertEquals(1, commitCount)
        assertEquals(0, fallbackCount)
        assertFalse(controller.isActive)
        assertFalse(controller.isClosing)
        assertFalse(controller.isPredictiveActive)
        assertFalse(controller.isExiting("top"))
        assertNull(controller.bottomKey)
        assertNull(controller.topKey)

        // 2. 下一轮手势直接使用变更后的新容器尺寸，并在 cancel -> PredictiveCancel -> reset 全程保持正确退场语义
        val cancelChannel = Channel<BackEventCompat>(Channel.UNLIMITED)
        val cancelJob = scope.launch {
            controller.collectPredictiveBackGesture(
                progressFlow = cancelChannel.receiveAsFlow(),
                enteringBottomKey = "bottom",
                closingTopKey = "top",
                size = callerContainerSize,
                density = 3f,
                cornerRadius = 48f,
                darkTheme = false,
                onCommitted = { commitCount++ },
                onClickFallback = { fallbackCount++ },
            )
        }
        idleMainLooper()
        cancelChannel.trySend(BackEventCompat(10f, 500f, 0.25f, BackEventCompat.EDGE_LEFT))
        cancelChannel.trySend(BackEventCompat(10f, 500f, 0.5f, BackEventCompat.EDGE_LEFT))
        idleMainLooper()

        assertEquals(landscapeReference.topTransform, controller.topTransform)
        assertTrue(abs(midDragPortraitTransform.translationX - controller.topTransform.translationX) > 1f)

        cancelJob.cancel()
        idleMainLooper()

        assertTrue(controller.isActive)
        assertTrue(controller.isPredictiveActive)
        assertFalse(controller.isClosing)
        assertTrue(controller.isExiting("top"))

        drainAllAnimations(controller)
        assertEquals(1, commitCount)
        assertFalse(controller.isActive)
        assertFalse(controller.isPredictiveActive)
        assertFalse(controller.isExiting("top"))
        assertNull(controller.bottomKey)
        assertNull(controller.topKey)

        // 3. 空流降级回调
        val fallbackJob = scope.launch {
            controller.collectPredictiveBackGesture(
                progressFlow = emptyFlow(),
                enteringBottomKey = "bottom",
                closingTopKey = "top",
                size = callerContainerSize,
                density = 3f,
                cornerRadius = 48f,
                darkTheme = false,
                onCommitted = { commitCount++ },
                onClickFallback = { fallbackCount++ },
            )
        }
        idleMainLooper()
        assertTrue(fallbackJob.isCompleted)
        assertEquals(1, fallbackCount)
        assertEquals(1, commitCount)
    }

    @Test
    fun `completePendingCloseNow ignores ForwardSettleHold and completes BackwardClose immediately`() {
        val controller = createController()

        controller.startForwardOpen(
            exitingBottomKey = "bottom",
            enteringTopKey = "top",
            containerWidthPx = 1080f,
            darkTheme = false,
            isRtl = false,
        )
        drainFramesOnly()

        assertTrue(controller.isActive)
        assertFalse(controller.isEntering("top"))
        assertFalse(controller.isExiting("top"))
        assertFalse(controller.completePendingCloseNow())
        assertTrue(controller.isActive)
        assertEquals("bottom", controller.bottomKey)
        assertEquals("top", controller.topKey)

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(210, TimeUnit.MILLISECONDS)
        assertFalse(controller.isActive)
        assertNull(controller.bottomKey)
        assertNull(controller.topKey)

        var finishedCount = 0
        controller.startBackwardClose(
            enteringBottomKey = "bottom",
            exitingTopKey = "top",
            containerWidthPx = 1080f,
            darkTheme = false,
            isRtl = false,
            onFinished = { finishedCount++ },
        )
        assertTrue(controller.isExiting("top"))
        assertTrue(controller.completePendingCloseNow())

        assertEquals(1, finishedCount)
        assertFalse(controller.isActive)
        assertFalse(controller.isClosing)
        assertFalse(controller.isExiting("top"))
        assertNull(controller.bottomKey)
        assertNull(controller.topKey)

        drainAllAnimations(controller)
        assertEquals(1, finishedCount)
    }

    private class TestFrameClock : MonotonicFrameClock {
        private data class FrameWaiter<R>(
            val onFrame: (Long) -> R,
            val continuation: CancellableContinuation<R>,
        )

        private val waiters = ArrayDeque<FrameWaiter<*>>()
        var frameTimeNanos: Long = 0L
            private set

        val hasWaiters: Boolean
            get() = waiters.isNotEmpty()

        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R =
            suspendCancellableCoroutine { cont ->
                val waiter = FrameWaiter(onFrame, cont)
                waiters.addLast(waiter)
                cont.invokeOnCancellation { waiters.remove(waiter) }
            }

        fun advanceFrame(stepNanos: Long) {
            frameTimeNanos += stepNanos
            val batch = ArrayList<FrameWaiter<*>>(waiters.size)
            while (waiters.isNotEmpty()) {
                batch.add(waiters.removeFirst())
            }
            batch.forEach { deliver(it, frameTimeNanos) }
        }

        private fun <R> deliver(waiter: FrameWaiter<R>, timeNanos: Long) {
            if (waiter.continuation.isActive) {
                val result = runCatching { waiter.onFrame(timeNanos) }
                waiter.continuation.resumeWith(result)
            }
        }
    }
}
