package com.dollchestra.aperire.ui.reader.chrome

import android.os.Looper
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.dollchestra.aperire.domain.reader.ReaderDockAction
import com.dollchestra.aperire.ui.reader.ChromeEvent
import com.dollchestra.aperire.ui.reader.ReaderChromeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.suspendCancellableCoroutine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows

@RunWith(RobolectricTestRunner::class)
class ReaderDockStateTest {

    private class TestFrameClock : MonotonicFrameClock {
        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R =
            suspendCancellableCoroutine { }
    }

    private lateinit var testScope: CoroutineScope
    private lateinit var frameClock: TestFrameClock

    @Before
    fun setUp() {
        frameClock = TestFrameClock()
        testScope = CoroutineScope(SupervisorJob() + Dispatchers.Main + frameClock)
    }

    @After
    fun tearDown() {
        testScope.cancel()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun testSliderSeekControllerInitialStateIsIdle() {
        val initial = ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.25f)
        val controller = SliderSeekController(initial)

        assertEquals(SliderSeekState.Idle, controller.state)
        assertEquals(0.25f, controller.state.displayProgress(0.25f), 0.0001f)
    }

    @Test
    fun testSliderSeekControllerDragWithoutDetent() {
        val initial = ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.10f)
        val controller = SliderSeekController(initial)

        val triggeredHaptic = controller.onDragValueChange(
            rawProgress = 0.45f,
            breakpoints = floatArrayOf(0f, 0.8f, 1f),
            chapterCount = 2,
            isPanelVisible = true
        )

        assertFalse(triggeredHaptic)
        val state = controller.state
        assertTrue(state is SliderSeekState.Dragging)
        val draggingState = state as SliderSeekState.Dragging
        assertEquals(0.45f, draggingState.progress, 0.01f)
        assertEquals(0.45f, state.displayProgress(0.10f), 0.01f)
    }

    @Test
    fun testSliderSeekControllerMagneticSnapHaptic() {
        val initial = ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.10f)
        val controller = SliderSeekController(initial)
        val breakpoints = floatArrayOf(0f, 0.5f, 1.0f)

        val firstSnapHaptic = controller.onDragValueChange(
            rawProgress = 0.501f,
            breakpoints = breakpoints,
            chapterCount = 2,
            isPanelVisible = true
        )
        assertTrue(firstSnapHaptic)
        assertTrue(controller.state is SliderSeekState.Dragging)
        val draggingState = controller.state as SliderSeekState.Dragging
        assertNotNull(draggingState.activeDetent)
        assertTrue(draggingState.activeDetent?.isDetented == true)

        val secondMoveSameDetentHaptic = controller.onDragValueChange(
            rawProgress = 0.502f,
            breakpoints = breakpoints,
            chapterCount = 2,
            isPanelVisible = true
        )
        assertFalse(secondMoveSameDetentHaptic)
    }

    @Test
    fun testSliderSeekControllerDragFinishedCommitsAndEntersPendingSeek() {
        val initial = ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.10f)
        val controller = SliderSeekController(initial)

        controller.onDragValueChange(
            rawProgress = 0.65f,
            breakpoints = floatArrayOf(0f, 1f),
            chapterCount = 1,
            isPanelVisible = true
        )

        val committed = controller.onDragFinished(isPanelVisible = true)
        assertEquals(0.65f, committed ?: 0f, 0.001f)

        val state = controller.state
        assertTrue(state is SliderSeekState.PendingSeek)
        val pending = state as SliderSeekState.PendingSeek
        assertEquals(0.65f, pending.targetProgress, 0.001f)
        assertEquals(1L, pending.generation)
        assertEquals(0.65f, state.displayProgress(0.10f), 0.001f)
    }

    @Test
    fun testSliderSeekControllerDragFinishedWhenPanelInvisibleResetsToIdle() {
        val initial = ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.10f)
        val controller = SliderSeekController(initial)

        controller.onDragValueChange(
            rawProgress = 0.65f,
            breakpoints = floatArrayOf(0f, 1f),
            chapterCount = 1,
            isPanelVisible = true
        )

        val committed = controller.onDragFinished(isPanelVisible = false)
        assertNull(committed)
        assertEquals(SliderSeekState.Idle, controller.state)
    }

    @Test
    fun testSliderSeekControllerSyncExternalConvergenceWithinTolerance() {
        val initial = ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.20f)
        val controller = SliderSeekController(initial)

        controller.onDragValueChange(
            rawProgress = 0.70f,
            breakpoints = floatArrayOf(0f, 1f),
            chapterCount = 1,
            isPanelVisible = true
        )
        controller.onDragFinished(isPanelVisible = true)
        assertTrue(controller.state is SliderSeekState.PendingSeek)

        controller.syncExternal(ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.20f))
        assertTrue(controller.state is SliderSeekState.PendingSeek)

        controller.syncExternal(ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.71f))
        assertEquals(SliderSeekState.Idle, controller.state)
        assertEquals(0.71f, controller.state.displayProgress(0.71f), 0.001f)
    }

    @Test
    fun testSliderSeekControllerSyncExternalOnChapterChange() {
        val initial = ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.20f)
        val controller = SliderSeekController(initial)

        controller.onDragValueChange(
            rawProgress = 0.70f,
            breakpoints = floatArrayOf(0f, 1f),
            chapterCount = 1,
            isPanelVisible = true
        )
        controller.onDragFinished(isPanelVisible = true)
        assertTrue(controller.state is SliderSeekState.PendingSeek)

        controller.syncExternal(ExternalSeekSnapshot(chapterTitle = "Chapter 2", progressPercent = 0.05f))
        assertEquals(SliderSeekState.Idle, controller.state)
    }

    @Test
    fun testSliderSeekControllerSyncExternalOnSubstantialProgressJump() {
        val initial = ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.20f)
        val controller = SliderSeekController(initial)

        controller.onDragValueChange(
            rawProgress = 0.50f,
            breakpoints = floatArrayOf(0f, 1f),
            chapterCount = 1,
            isPanelVisible = true
        )
        controller.onDragFinished(isPanelVisible = true)
        assertTrue(controller.state is SliderSeekState.PendingSeek)

        controller.syncExternal(ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.90f))
        assertEquals(SliderSeekState.Idle, controller.state)
    }

    @Test
    fun testSliderSeekControllerWatchdogTimeout() {
        val initial = ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.20f)
        val controller = SliderSeekController(initial)

        controller.onDragValueChange(
            rawProgress = 0.50f,
            breakpoints = floatArrayOf(0f, 1f),
            chapterCount = 1,
            isPanelVisible = true
        )
        controller.onDragFinished(isPanelVisible = true)
        assertTrue(controller.state is SliderSeekState.PendingSeek)

        controller.onWatchdogTimeout(expiredGeneration = 999L)
        assertTrue(controller.state is SliderSeekState.PendingSeek)

        controller.onWatchdogTimeout(expiredGeneration = 1L)
        assertEquals(SliderSeekState.Idle, controller.state)
    }

    @Test
    fun testSliderSeekControllerOnChapterStepResetsToIdle() {
        val initial = ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.20f)
        val controller = SliderSeekController(initial)

        controller.onDragValueChange(
            rawProgress = 0.50f,
            breakpoints = floatArrayOf(0f, 1f),
            chapterCount = 1,
            isPanelVisible = true
        )
        assertTrue(controller.state is SliderSeekState.Dragging)

        controller.onChapterStep()
        assertEquals(SliderSeekState.Idle, controller.state)
    }

    @Test
    fun testSliderSeekControllerOnVisibilityChangedFalseResetsToIdle() {
        val initial = ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.20f)
        val controller = SliderSeekController(initial)

        controller.onDragValueChange(
            rawProgress = 0.50f,
            breakpoints = floatArrayOf(0f, 1f),
            chapterCount = 1,
            isPanelVisible = true
        )
        controller.onDragFinished(isPanelVisible = true)
        assertTrue(controller.state is SliderSeekState.PendingSeek)

        controller.onVisibilityChanged(isPanelVisible = false)
        assertEquals(SliderSeekState.Idle, controller.state)
    }

    @Test
    fun testDockReorderStateInitialPhaseIsIdle() {
        val actions = listOf(ReaderDockAction.Toc, ReaderDockAction.Settings, ReaderDockAction.ThemeMode)
        val state = DockReorderState(actions, testScope)

        assertEquals(ReorderPhase.Idle, state.phase)
        assertTrue(state.phase.isIdle)
        assertFalse(state.isDragging)
        assertFalse(state.isSettling)
        assertNull(state.draggingAction)
        assertEquals(actions, state.order)
    }

    @Test
    fun testDockReorderStateStartDragAndDragReorder() {
        val actions = listOf(
            ReaderDockAction.Toc,
            ReaderDockAction.Settings,
            ReaderDockAction.ThemeMode,
            ReaderDockAction.AutoTurn
        )
        val state = DockReorderState(actions, testScope)
        state.boundsProvider = { index ->
            Rect(Offset(index * 100f, 0f), Size(100f, 100f))
        }

        state.startDrag(index = 0, localOffset = Offset(50f, 50f))
        assertEquals(ReorderPhase.Dragging(ReaderDockAction.Toc), state.phase)
        assertTrue(state.isDragging)
        assertEquals(ReaderDockAction.Toc, state.draggingAction)

        state.drag(Offset(120f, 0f))
        assertEquals(
            listOf(
                ReaderDockAction.Settings,
                ReaderDockAction.Toc,
                ReaderDockAction.ThemeMode,
                ReaderDockAction.AutoTurn
            ),
            state.order
        )
    }

    @Test
    fun testDockReorderStateEndDragTransitionsToSettling() {
        val actions = listOf(ReaderDockAction.Toc, ReaderDockAction.Settings)
        val state = DockReorderState(actions, testScope)
        state.boundsProvider = { index ->
            Rect(Offset(index * 100f, 0f), Size(100f, 100f))
        }

        var committedOrder: List<ReaderDockAction>? = null
        state.onCommit = { committedOrder = it }

        state.startDrag(index = 0, localOffset = Offset(50f, 50f))
        state.endDrag()

        assertEquals(ReorderPhase.Settling(ReaderDockAction.Toc), state.phase)
        assertTrue(state.isSettling)
        assertEquals(ReaderDockAction.Toc, state.draggingAction)
        assertEquals(actions, committedOrder)
        assertTrue(state.isSettlingJobActive)
    }

    @Test
    fun testDockReorderStateCancelOrFinishDragFromSettlingCancelsJobAndResetsToIdle() {
        val actions = listOf(ReaderDockAction.Toc, ReaderDockAction.Settings)
        val state = DockReorderState(actions, testScope)
        state.boundsProvider = { index ->
            Rect(Offset(index * 100f, 0f), Size(100f, 100f))
        }

        state.startDrag(index = 0, localOffset = Offset(50f, 50f))
        state.endDrag()
        assertTrue(state.isSettling)
        assertTrue(state.isSettlingJobActive)

        state.cancelOrFinishDrag()
        assertEquals(ReorderPhase.Idle, state.phase)
        assertTrue(state.phase.isIdle)
        assertNull(state.draggingAction)
        assertFalse(state.isSettlingJobActive)
    }

    @Test
    fun testDockReorderStateCancelOrFinishDragFromDraggingCommitsAndResetsToIdle() {
        val actions = listOf(ReaderDockAction.Toc, ReaderDockAction.Settings)
        val state = DockReorderState(actions, testScope)
        state.boundsProvider = { index ->
            Rect(Offset(index * 100f, 0f), Size(100f, 100f))
        }

        var committedOrder: List<ReaderDockAction>? = null
        state.onCommit = { committedOrder = it }

        state.startDrag(index = 0, localOffset = Offset(50f, 50f))
        assertTrue(state.isDragging)

        state.cancelOrFinishDrag()
        assertEquals(ReorderPhase.Idle, state.phase)
        assertNull(state.draggingAction)
        assertEquals(actions, committedOrder)
    }

    @Test
    fun testDockReorderStateSyncExternalIgnoresIdenticalSetDuringDrag() {
        val actions = listOf(ReaderDockAction.Toc, ReaderDockAction.Settings)
        val state = DockReorderState(actions, testScope)
        state.boundsProvider = { index ->
            Rect(Offset(index * 100f, 0f), Size(100f, 100f))
        }

        state.startDrag(index = 0, localOffset = Offset(50f, 50f))
        state.syncExternal(listOf(ReaderDockAction.Settings, ReaderDockAction.Toc))

        assertTrue(state.isDragging)
        assertEquals(ReaderDockAction.Toc, state.draggingAction)

        val newActions = listOf(ReaderDockAction.ThemeMode)
        state.syncExternal(newActions)
        assertEquals(ReorderPhase.Idle, state.phase)
        assertEquals(newActions, state.order)
    }

    @Test
    fun testControlsDockPanelTransitionsAndBackNavigation() {
        var mode: ReaderChromeMode = ReaderChromeMode.Controls()
        assertEquals(ReaderDockPanel.Progress, (mode as ReaderChromeMode.Controls).activePanel)

        mode = mode.reduce(ChromeEvent.ToggleMoreActions)
        assertEquals(ReaderDockPanel.MoreActions, (mode as ReaderChromeMode.Controls).activePanel)

        mode = mode.reduce(ChromeEvent.SelectDockPanel(ReaderDockPanel.ActionConfig(ReaderDockAction.AutoTurn)))
        assertEquals(
            ReaderDockPanel.ActionConfig(ReaderDockAction.AutoTurn),
            (mode as ReaderChromeMode.Controls).activePanel
        )

        mode = mode.reduce(ChromeEvent.HandleBack)
        assertEquals(ReaderDockPanel.Progress, (mode as ReaderChromeMode.Controls).activePanel)

        mode = mode.reduce(ChromeEvent.HandleBack)
        assertEquals(ReaderChromeMode.Immersive, mode)
    }
}
