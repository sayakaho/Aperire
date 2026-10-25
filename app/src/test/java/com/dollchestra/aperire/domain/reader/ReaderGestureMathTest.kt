package com.dollchestra.aperire.domain.reader

import org.junit.Assert.assertEquals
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
}
