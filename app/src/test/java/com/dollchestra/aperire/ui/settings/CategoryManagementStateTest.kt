package com.dollchestra.aperire.ui.settings

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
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

@RunWith(RobolectricTestRunner::class)
class CategoryManagementStateTest {

    private lateinit var testScope: CoroutineScope

    @Before
    fun setUp() {
        testScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        testScope.cancel()
    }

    @Test
    fun initialState_isIdle() {
        val state = CategoryReorderState(
            initialCategories = listOf("科幻", "悬疑", "推理", "奇幻"),
            scope = testScope
        )

        assertEquals(CategoryDragState.Idle, state.dragState)
        assertFalse(state.isDragging)
        assertFalse(state.isSettling)
        assertFalse(state.isActive)
        assertNull(state.activeCategory)
        assertNull(state.animationJob)
        assertEquals(listOf("科幻", "悬疑", "推理", "奇幻"), state.localCategories)
    }

    @Test
    fun startDrag_transitionsToDragging() {
        val state = CategoryReorderState(
            initialCategories = listOf("科幻", "悬疑", "推理", "奇幻"),
            scope = testScope
        )

        val started = state.startDrag(category = "悬疑", startY = 120f)

        assertTrue(started)
        assertTrue(state.isDragging)
        assertFalse(state.isSettling)
        assertTrue(state.isActive)
        assertEquals("悬疑", state.activeCategory)

        val dragging = state.dragState as CategoryDragState.Dragging
        assertEquals("悬疑", dragging.category)
        assertEquals(1, dragging.initialIndex)
        assertEquals(1, dragging.currentIndex)
        assertEquals(120f, dragging.initialTopY, 0.001f)
        assertEquals(0f, dragging.dragOffsetY, 0.001f)
        assertEquals(120f, dragging.currentFloatingY, 0.001f)
    }

    @Test
    fun startDrag_whenAlreadyActive_returnsFalse() {
        val state = CategoryReorderState(
            initialCategories = listOf("科幻", "悬疑", "推理", "奇幻"),
            scope = testScope
        )

        assertTrue(state.startDrag(category = "悬疑", startY = 120f))
        assertFalse(state.startDrag(category = "科幻", startY = 60f))
        assertEquals("悬疑", state.activeCategory)
    }

    @Test
    fun startDrag_withNonexistentCategory_returnsFalse() {
        val state = CategoryReorderState(
            initialCategories = listOf("科幻", "悬疑", "推理", "奇幻"),
            scope = testScope
        )

        assertFalse(state.startDrag(category = "未知分类", startY = 60f))
        assertEquals(CategoryDragState.Idle, state.dragState)
    }

    @Test
    fun onDragDelta_withinSameSlot_doesNotReorderList() {
        val state = CategoryReorderState(
            initialCategories = listOf("科幻", "悬疑", "推理", "奇幻"),
            scope = testScope
        )
        state.startDrag(category = "悬疑", startY = 120f)

        val slotChanged = state.onDragDelta(dragAmountY = 10f, totalSlotHeightPx = 60f)

        assertFalse(slotChanged)
        val dragging = state.dragState as CategoryDragState.Dragging
        assertEquals(1, dragging.currentIndex)
        assertEquals(10f, dragging.dragOffsetY, 0.001f)
        assertEquals(130f, dragging.currentFloatingY, 0.001f)
        assertEquals(listOf("科幻", "悬疑", "推理", "奇幻"), state.localCategories)
    }

    @Test
    fun onDragDelta_movingDown_reordersList() {
        val state = CategoryReorderState(
            initialCategories = listOf("科幻", "悬疑", "推理", "奇幻"),
            scope = testScope
        )
        state.startDrag(category = "悬疑", startY = 120f)

        val slotChanged = state.onDragDelta(dragAmountY = 70f, totalSlotHeightPx = 60f)

        assertTrue(slotChanged)
        val dragging = state.dragState as CategoryDragState.Dragging
        assertEquals(2, dragging.currentIndex)
        assertEquals(70f, dragging.dragOffsetY, 0.001f)
        assertEquals(listOf("科幻", "推理", "悬疑", "奇幻"), state.localCategories)
    }

    @Test
    fun onDragDelta_movingUp_reordersList() {
        val state = CategoryReorderState(
            initialCategories = listOf("科幻", "悬疑", "推理", "奇幻"),
            scope = testScope
        )
        state.startDrag(category = "悬疑", startY = 120f)

        val slotChanged = state.onDragDelta(dragAmountY = -70f, totalSlotHeightPx = 60f)

        assertTrue(slotChanged)
        val dragging = state.dragState as CategoryDragState.Dragging
        assertEquals(0, dragging.currentIndex)
        assertEquals(-70f, dragging.dragOffsetY, 0.001f)
        assertEquals(listOf("悬疑", "科幻", "推理", "奇幻"), state.localCategories)
    }

    @Test
    fun onDragDelta_clampedToBounds() {
        val state = CategoryReorderState(
            initialCategories = listOf("科幻", "悬疑", "推理", "奇幻"),
            scope = testScope
        )
        state.startDrag(category = "悬疑", startY = 120f)

        state.onDragDelta(dragAmountY = -1000f, totalSlotHeightPx = 60f)
        assertEquals(0, (state.dragState as CategoryDragState.Dragging).currentIndex)

        state.onDragDelta(dragAmountY = 2000f, totalSlotHeightPx = 60f)
        assertEquals(3, (state.dragState as CategoryDragState.Dragging).currentIndex)
    }

    @Test
    fun onDragEnd_withoutSuspend_completesMoveAndReturnsToIdle() {
        val state = CategoryReorderState(
            initialCategories = listOf("科幻", "悬疑", "推理", "奇幻"),
            scope = testScope
        )
        state.startDrag(category = "悬疑", startY = 120f)
        state.onDragDelta(dragAmountY = 70f, totalSlotHeightPx = 60f)

        var movedFrom = -1
        var movedTo = -1
        state.onDragEnd(
            targetTopY = 180f,
            onMove = { from, to ->
                movedFrom = from
                movedTo = to
            }
        )

        assertEquals(1, movedFrom)
        assertEquals(2, movedTo)
        assertEquals(CategoryDragState.Idle, state.dragState)
        assertNull(state.animationJob)
        assertEquals(listOf("科幻", "推理", "悬疑", "奇幻"), state.localCategories)
    }

    @Test
    fun onDragEnd_withSuspendingAnimation_transitionsToSettlingUntilCompletion() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val state = CategoryReorderState(
            initialCategories = listOf("科幻", "悬疑", "推理", "奇幻"),
            scope = testScope
        )
        state.startDrag(category = "悬疑", startY = 120f)
        state.onDragDelta(dragAmountY = 70f, totalSlotHeightPx = 60f)

        var movedFrom = -1
        var movedTo = -1

        state.onDragEnd(
            targetTopY = 180f,
            onMove = { from, to ->
                movedFrom = from
                movedTo = to
            },
            onAnimateSettle = {
                gate.await()
            }
        )

        assertTrue(state.isSettling)
        assertFalse(state.isDragging)
        assertTrue(state.isActive)
        val settling = state.dragState as CategoryDragState.Settling
        assertEquals("悬疑", settling.category)
        assertEquals(1, settling.initialIndex)
        assertEquals(2, settling.targetIndex)
        assertEquals(180f, settling.targetTopY, 0.001f)

        val job = state.animationJob
        assertNotNull(job)
        assertTrue(job!!.isActive)
        assertEquals(-1, movedFrom)

        gate.complete(Unit)

        assertEquals(1, movedFrom)
        assertEquals(2, movedTo)
        assertEquals(CategoryDragState.Idle, state.dragState)
        assertNull(state.animationJob)
    }

    @Test
    fun onDragCancel_whileDragging_cancelsJobAndRevertsListToIdle() {
        val state = CategoryReorderState(
            initialCategories = listOf("科幻", "悬疑", "推理", "奇幻"),
            scope = testScope
        )
        state.startDrag(category = "悬疑", startY = 120f)
        state.onDragDelta(dragAmountY = 130f, totalSlotHeightPx = 60f)

        assertEquals(listOf("科幻", "推理", "奇幻", "悬疑"), state.localCategories)

        state.cancelDrag()

        assertEquals(CategoryDragState.Idle, state.dragState)
        assertNull(state.animationJob)
        assertEquals(listOf("科幻", "悬疑", "推理", "奇幻"), state.localCategories)
    }

    @Test
    fun cancelDrag_whileSettling_cancelsJobAndRevertsListToIdle() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val state = CategoryReorderState(
            initialCategories = listOf("科幻", "悬疑", "推理", "奇幻"),
            scope = testScope
        )
        state.startDrag(category = "悬疑", startY = 120f)
        state.onDragDelta(dragAmountY = 130f, totalSlotHeightPx = 60f)

        var movedFrom = -1
        var movedTo = -1

        state.onDragEnd(
            targetTopY = 240f,
            onMove = { from, to ->
                movedFrom = from
                movedTo = to
            },
            onAnimateSettle = {
                gate.await()
            }
        )

        assertTrue(state.isSettling)
        val job = state.animationJob
        assertNotNull(job)
        assertTrue(job!!.isActive)

        state.cancelDrag()

        assertTrue(job.isCancelled)
        assertEquals(CategoryDragState.Idle, state.dragState)
        assertNull(state.animationJob)
        assertEquals(-1, movedFrom)
        assertEquals(-1, movedTo)
        assertEquals(listOf("科幻", "悬疑", "推理", "奇幻"), state.localCategories)
    }

    @Test
    fun cancelAndReset_resetsActiveStateToIdle() {
        val state = CategoryReorderState(
            initialCategories = listOf("科幻", "悬疑", "推理", "奇幻"),
            scope = testScope
        )
        state.startDrag(category = "悬疑", startY = 120f)
        state.onDragDelta(dragAmountY = 70f, totalSlotHeightPx = 60f)

        state.cancelAndReset()

        assertEquals(CategoryDragState.Idle, state.dragState)
        assertNull(state.animationJob)
        assertEquals(listOf("科幻", "悬疑", "推理", "奇幻"), state.localCategories)
    }

    @Test
    fun syncExternalCategories_whenIdle_updatesList() {
        val state = CategoryReorderState(
            initialCategories = listOf("科幻", "悬疑"),
            scope = testScope
        )

        state.syncExternalCategories(listOf("新分类1", "新分类2", "新分类3"))

        assertEquals(listOf("新分类1", "新分类2", "新分类3"), state.localCategories)
    }

    @Test
    fun syncExternalCategories_whenActive_ignoresUpdate() {
        val state = CategoryReorderState(
            initialCategories = listOf("科幻", "悬疑"),
            scope = testScope
        )
        state.startDrag(category = "科幻", startY = 60f)

        state.syncExternalCategories(listOf("新分类1", "新分类2"))

        assertEquals(listOf("科幻", "悬疑"), state.localCategories)
    }

    @Test
    fun localMutations_addRenameDelete() {
        val state = CategoryReorderState(
            initialCategories = listOf("科幻", "悬疑"),
            scope = testScope
        )

        state.addLocalCategory("推理")
        assertEquals(listOf("科幻", "悬疑", "推理"), state.localCategories)

        state.renameLocalCategory("悬疑", "惊悚")
        assertEquals(listOf("科幻", "惊悚", "推理"), state.localCategories)

        state.deleteLocalCategory("科幻")
        assertEquals(listOf("惊悚", "推理"), state.localCategories)
    }
}
