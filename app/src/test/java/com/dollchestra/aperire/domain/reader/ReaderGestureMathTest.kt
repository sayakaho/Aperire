package com.dollchestra.aperire.domain.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderGestureMathTest {

    @Test
    fun testThresholdCalculation() {
        val density = 2.5f
        val threshold = DampedOverscrollMath.thresholdPx(density)
        assertEquals(72f * 2.5f, threshold, 0.001f)

        val maxPull = DampedOverscrollMath.maxPullPx(threshold)
        assertEquals(threshold * 1.20f, maxPull, 0.001f)

        assertEquals(0f, DampedOverscrollMath.thresholdPx(Float.MAX_VALUE, 72f), 0.001f)
        assertEquals(0f, DampedOverscrollMath.thresholdPx(Float.NaN), 0.001f)
        assertEquals(0f, DampedOverscrollMath.thresholdPx(Float.POSITIVE_INFINITY), 0.001f)
        assertEquals(0f, DampedOverscrollMath.thresholdPx(-2.5f), 0.001f)
        assertEquals(0f, DampedOverscrollMath.thresholdPx(2.5f, -72f), 0.001f)
        assertEquals(0f, DampedOverscrollMath.maxPullPx(-100f), 0.001f)
        assertEquals(0f, DampedOverscrollMath.maxPullPx(Float.MAX_VALUE), 0.001f)
        assertEquals(0f, DampedOverscrollMath.maxPullPx(Float.NaN), 0.001f)
        assertEquals(0f, DampedOverscrollMath.maxPullPx(Float.POSITIVE_INFINITY), 0.001f)
    }

    @Test
    fun testClosedFormDampedOffset() {
        val thresholdPx = 100f
        val maxPull = 120f

        assertEquals(0f, DampedOverscrollMath.dampedOffset(0f, thresholdPx), 0.001f)
        val tinyPull = DampedOverscrollMath.dampedOffset(1f, thresholdPx)
        assertEquals(1f, tinyPull, 0.01f)

        val triggerOffset = DampedOverscrollMath.dampedOffset(144f, thresholdPx)
        assertEquals(100f, triggerOffset, 0.5f)

        val offset200 = DampedOverscrollMath.dampedOffset(200f, thresholdPx)
        val offset400 = DampedOverscrollMath.dampedOffset(400f, thresholdPx)
        val offset800 = DampedOverscrollMath.dampedOffset(800f, thresholdPx)
        assertTrue(offset200 > triggerOffset)
        assertTrue(offset400 > offset200)
        assertTrue(offset800 > offset400)
        assertTrue(offset800 <= maxPull)
        assertEquals(maxPull, offset800, 1.0f)

        assertEquals(0f, DampedOverscrollMath.dampedOffset(-10f, thresholdPx), 0.001f)
        assertEquals(0f, DampedOverscrollMath.dampedOffset(100f, 0f), 0.001f)
        assertEquals(0f, DampedOverscrollMath.dampedOffset(Float.NaN, thresholdPx), 0.001f)
    }

    @Test
    fun testZeroJitterRatcheting() {
        val thresholdPx = 100f
        val centerRaw = 144f
        val centerOffset = DampedOverscrollMath.dampedOffset(centerRaw, thresholdPx)

        val plusJitter = DampedOverscrollMath.dampedOffset(centerRaw + 2f, thresholdPx)
        val minusJitter = DampedOverscrollMath.dampedOffset(centerRaw - 2f, thresholdPx)

        val deltaPlus = plusJitter - centerOffset
        val deltaMinus = centerOffset - minusJitter
        assertEquals(deltaPlus, deltaMinus, 0.05f)
        assertEquals(centerOffset, DampedOverscrollMath.dampedOffset(centerRaw, thresholdPx), 0.0001f)
    }

    @Test
    fun testProgressScaling() {
        val thresholdPx = 100f
        assertEquals(0f, DampedOverscrollMath.progress(0f, thresholdPx), 0.001f)
        assertEquals(0f, DampedOverscrollMath.progress(-20f, thresholdPx), 0.001f)
        assertEquals(0f, DampedOverscrollMath.progress(50f, 0f), 0.001f)
        assertEquals(1.0f, DampedOverscrollMath.progress(144f, thresholdPx), 0.005f)

        val progLarge = DampedOverscrollMath.progress(800f, thresholdPx)
        assertTrue(progLarge <= 1.20f)
        assertEquals(1.20f, progLarge, 0.01f)
    }

    @Test
    fun testDampedPullTrackerStateMachineAndHysteresis() {
        val tracker = DampedPullTracker()
        val thresholdPx = 100f

        // 1. 拉动至超过 100% 阈值（rawPull = 150px > 144px），首次触发边界震动
        val step1 = tracker.onPullDelta(150f, DampedPullDirection.Up, thresholdPx)
        assertTrue(step1.isActive)
        assertTrue(step1.progress >= 1.0f)
        assertTrue(step1.shouldTriggerBoundaryHaptic)

        // 2. 继续拉动，震动锁保持锁定，不重复触发
        val step2 = tracker.onPullDelta(10f, DampedPullDirection.Up, thresholdPx)
        assertFalse(step2.shouldTriggerBoundaryHaptic)

        // 3. 轻微回退至 0.90 进度（仍在 0.85 迟滞阈值之上），再拉回 1.0 以上不应重复震动
        tracker.onPullDelta(-35f, DampedPullDirection.Up, thresholdPx)
        assertTrue(tracker.progress in 0.86f..0.99f)
        val stepRePull = tracker.onPullDelta(35f, DampedPullDirection.Up, thresholdPx)
        assertFalse(stepRePull.shouldTriggerBoundaryHaptic)

        // 4. 大幅回退至 0.85 以下重置震动锁，再次拉过 1.0 重新触发震动
        tracker.onPullDelta(-80f, DampedPullDirection.Up, thresholdPx)
        assertTrue(tracker.progress < 0.85f)
        val stepTriggerAgain = tracker.onPullDelta(80f, DampedPullDirection.Up, thresholdPx)
        assertTrue(stepTriggerAgain.shouldTriggerBoundaryHaptic)

        // 5. 松手释放触发切章，且 500ms 冷却期内二次释放被防抖拦截
        assertEquals(DampedPullDirection.Up, tracker.onRelease(nowMs = 1000L))
        assertFalse(tracker.isActive)

        tracker.onPullDelta(150f, DampedPullDirection.Up, thresholdPx)
        assertNull(tracker.onRelease(nowMs = 1200L))

        tracker.onPullDelta(150f, DampedPullDirection.Left, thresholdPx)
        assertEquals(DampedPullDirection.Left, tracker.onRelease(nowMs = 1600L))
    }

    @Test
    fun testColdStartReleaseWithSmallTimestampAndCooldown() {
        val tracker = DampedPullTracker()
        val thresholdPx = 100f

        tracker.onPullDelta(150f, DampedPullDirection.Down, thresholdPx)
        assertEquals(DampedPullDirection.Down, tracker.onRelease(nowMs = 120L))
        assertFalse(tracker.isActive)

        tracker.onPullDelta(150f, DampedPullDirection.Up, thresholdPx)
        assertNull(tracker.onRelease(nowMs = 400L))

        tracker.onPullDelta(150f, DampedPullDirection.Up, thresholdPx)
        assertEquals(DampedPullDirection.Up, tracker.onRelease(nowMs = 621L))
    }

    @Test
    fun testDampedPullTrackerResetInvariants() {
        val tracker = DampedPullTracker()
        val thresholdPx = 100f

        val step = tracker.onPullDelta(150f, DampedPullDirection.Left, thresholdPx)
        assertTrue(step.shouldTriggerBoundaryHaptic)
        assertTrue(tracker.isActive)
        assertEquals(DampedPullDirection.Left, tracker.direction)
        assertTrue(tracker.rawPullPx > 0f)
        assertTrue(tracker.dampedOffsetPx > 0f)
        assertTrue(tracker.progress >= 1.0f)
        assertTrue(tracker.hapticTriggered)

        tracker.reset()
        assertFalse(tracker.isActive)
        assertEquals(DampedPullDirection.Up, tracker.direction)
        assertEquals(0f, tracker.rawPullPx, 0.0001f)
        assertEquals(0f, tracker.dampedOffsetPx, 0.0001f)
        assertEquals(0f, tracker.progress, 0.0001f)
        assertFalse(tracker.hapticTriggered)

        val rePull = tracker.onPullDelta(150f, DampedPullDirection.Right, thresholdPx)
        assertTrue(rePull.shouldTriggerBoundaryHaptic)
        assertEquals(DampedPullDirection.Right, tracker.onRelease(nowMs = 200L))

        tracker.onPullDelta(150f, DampedPullDirection.Left, thresholdPx)
        tracker.reset()
        tracker.onPullDelta(150f, DampedPullDirection.Left, thresholdPx)
        assertNull(tracker.onRelease(nowMs = 500L))
    }

    @Test
    fun testLeftRightLayout() {
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapAction(0.1f, 0.5f, TapZoneLayout.LeftRight))
        assertEquals(ReaderTapAction.ToggleControls, ReaderTapZoneMath.resolveTapAction(0.5f, 0.5f, TapZoneLayout.LeftRight))
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapAction(0.85f, 0.5f, TapZoneLayout.LeftRight))
    }

    @Test
    fun testUpDownLayout() {
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapAction(0.5f, 0.1f, TapZoneLayout.UpDown))
        assertEquals(ReaderTapAction.ToggleControls, ReaderTapZoneMath.resolveTapAction(0.5f, 0.5f, TapZoneLayout.UpDown))
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapAction(0.5f, 0.85f, TapZoneLayout.UpDown))
    }

    @Test
    fun testEdgeOnlyLayout() {
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapAction(0.1f, 0.5f, TapZoneLayout.EdgeOnly))
        assertEquals(ReaderTapAction.ToggleControls, ReaderTapZoneMath.resolveTapAction(0.2f, 0.5f, TapZoneLayout.EdgeOnly))
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapAction(0.9f, 0.5f, TapZoneLayout.EdgeOnly))
    }

    @Test
    fun testOneHandedModeForcesNextPage() {
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapAction(0.1f, 0.5f, TapZoneLayout.LeftRight, oneHandedMode = true))
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapAction(0.9f, 0.5f, TapZoneLayout.LeftRight, oneHandedMode = true))
        assertEquals(ReaderTapAction.ToggleControls, ReaderTapZoneMath.resolveTapAction(0.5f, 0.5f, TapZoneLayout.LeftRight, oneHandedMode = true))
    }

    @Test
    fun testSwapTapZones() {
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapAction(0.1f, 0.5f, TapZoneLayout.LeftRight, swapTapZones = true))
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapAction(0.9f, 0.5f, TapZoneLayout.LeftRight, swapTapZones = true))
    }

    @Test
    fun testDisabledTapSides() {
        assertEquals(ReaderTapAction.ToggleControls, ReaderTapZoneMath.resolveTapAction(0.1f, 0.5f, TapZoneLayout.LeftRight, tapSidesToTurn = false))
        assertEquals(ReaderTapAction.ToggleControls, ReaderTapZoneMath.resolveTapAction(0.9f, 0.5f, TapZoneLayout.LeftRight, tapSidesToTurn = false))
    }

    @Test
    fun testCustomGridAndClamping() {
        val actions = listOf(
            ReaderTapAction.PrevPage, ReaderTapAction.PrevPage, ReaderTapAction.NextPage,
            ReaderTapAction.PrevPage, ReaderTapAction.ToggleControls, ReaderTapAction.NextPage,
            ReaderTapAction.PrevPage, ReaderTapAction.NextPage, ReaderTapAction.NextPage
        )
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapAction(0.1f, 0.1f, TapZoneLayout.Custom, customGridActions = actions))
        assertEquals(ReaderTapAction.ToggleControls, ReaderTapZoneMath.resolveTapAction(0.5f, 0.5f, TapZoneLayout.Custom, customGridActions = actions))
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapAction(0.8f, 0.8f, TapZoneLayout.Custom, customGridActions = actions))
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapAction(-0.5f, -0.5f, TapZoneLayout.Custom, customGridActions = actions))
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapAction(1.5f, 1.5f, TapZoneLayout.Custom, customGridActions = actions))
    }

    @Test
    fun testRtlDirectionFlipping() {
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapAction(0.1f, 0.5f, TapZoneLayout.LeftRight, isRtl = false))
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapAction(0.9f, 0.5f, TapZoneLayout.LeftRight, isRtl = false))
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapAction(0.1f, 0.5f, TapZoneLayout.LeftRight, isRtl = true))
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapAction(0.9f, 0.5f, TapZoneLayout.LeftRight, isRtl = true))
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapAction(0.05f, 0.5f, TapZoneLayout.EdgeOnly, isRtl = true))
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapAction(0.95f, 0.5f, TapZoneLayout.EdgeOnly, isRtl = true))
    }

    @Test
    fun testLShapeTapZonePresets() {
        // RightHandedL: 右列与底行均为 NextPage，中心为 ToggleControls，左上区为 PrevPage
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapAction(0.15f, 0.15f, TapZoneLayout.RightHandedL))
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapAction(0.50f, 0.15f, TapZoneLayout.RightHandedL))
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapAction(0.15f, 0.50f, TapZoneLayout.RightHandedL))
        assertEquals(ReaderTapAction.ToggleControls, ReaderTapZoneMath.resolveTapAction(0.50f, 0.50f, TapZoneLayout.RightHandedL))
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapAction(0.85f, 0.15f, TapZoneLayout.RightHandedL))
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapAction(0.15f, 0.85f, TapZoneLayout.RightHandedL))
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapAction(0.85f, 0.85f, TapZoneLayout.RightHandedL))

        // LeftHandedL: 左列与底行均为 NextPage，中心为 ToggleControls，右上区为 PrevPage
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapAction(0.15f, 0.15f, TapZoneLayout.LeftHandedL))
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapAction(0.50f, 0.15f, TapZoneLayout.LeftHandedL))
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapAction(0.85f, 0.15f, TapZoneLayout.LeftHandedL))
        assertEquals(ReaderTapAction.ToggleControls, ReaderTapZoneMath.resolveTapAction(0.50f, 0.50f, TapZoneLayout.LeftHandedL))
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapAction(0.85f, 0.50f, TapZoneLayout.LeftHandedL))
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapAction(0.85f, 0.85f, TapZoneLayout.LeftHandedL))
    }

    @Test
    fun testCustomExtendedActionsBypassTurnModifiers() {
        val actions = listOf(
            ReaderTapAction.None, ReaderTapAction.ToggleBookmark, ReaderTapAction.ToggleTheme,
            ReaderTapAction.PrevPage, ReaderTapAction.ToggleControls, ReaderTapAction.NextPage,
            ReaderTapAction.ToggleTts, ReaderTapAction.ToggleAutoTurn, ReaderTapAction.NextPage
        )
        assertEquals(ReaderTapAction.None, ReaderTapZoneMath.resolveTapAction(0.1f, 0.1f, TapZoneLayout.Custom, oneHandedMode = true, swapTapZones = true, customGridActions = actions))
        assertEquals(ReaderTapAction.ToggleBookmark, ReaderTapZoneMath.resolveTapAction(0.5f, 0.1f, TapZoneLayout.Custom, oneHandedMode = true, customGridActions = actions))
        assertEquals(ReaderTapAction.ToggleTheme, ReaderTapZoneMath.resolveTapAction(0.9f, 0.1f, TapZoneLayout.Custom, swapTapZones = true, customGridActions = actions))
        assertEquals(ReaderTapAction.ToggleTts, ReaderTapZoneMath.resolveTapAction(0.1f, 0.9f, TapZoneLayout.Custom, oneHandedMode = true, customGridActions = actions))
        assertEquals(ReaderTapAction.ToggleAutoTurn, ReaderTapZoneMath.resolveTapAction(0.5f, 0.9f, TapZoneLayout.Custom, swapTapZones = true, customGridActions = actions))
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapAction(0.1f, 0.5f, TapZoneLayout.Custom, oneHandedMode = true, customGridActions = actions))
    }
}
