package com.dollchestra.aperire.domain.reader.math

import com.dollchestra.aperire.domain.reader.ReaderTapAction
import com.dollchestra.aperire.domain.reader.TapZoneLayout
import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderTapZoneMathTest {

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
        // 翻页热区均变为 NextPage
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapAction(0.1f, 0.5f, TapZoneLayout.LeftRight, oneHandedMode = true))
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapAction(0.9f, 0.5f, TapZoneLayout.LeftRight, oneHandedMode = true))
        // 中间依然唤起控制栏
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
        // Top-left
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapAction(0.1f, 0.1f, TapZoneLayout.Custom, customGridActions = actions))
        // Center
        assertEquals(ReaderTapAction.ToggleControls, ReaderTapZoneMath.resolveTapAction(0.5f, 0.5f, TapZoneLayout.Custom, customGridActions = actions))
        // Bottom-right
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapAction(0.8f, 0.8f, TapZoneLayout.Custom, customGridActions = actions))
        // 坐标越界安全夹紧
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapAction(-0.5f, -0.5f, TapZoneLayout.Custom, customGridActions = actions))
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapAction(1.5f, 1.5f, TapZoneLayout.Custom, customGridActions = actions))
    }

    @Test
    fun testRtlDirectionFlipping() {
        // LTR (默认): 左侧 Prev, 右侧 Next
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapAction(0.1f, 0.5f, TapZoneLayout.LeftRight, isRtl = false))
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapAction(0.9f, 0.5f, TapZoneLayout.LeftRight, isRtl = false))

        // RTL (竖排/日漫): 左侧 Next, 右侧 Prev
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapAction(0.1f, 0.5f, TapZoneLayout.LeftRight, isRtl = true))
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapAction(0.9f, 0.5f, TapZoneLayout.LeftRight, isRtl = true))

        // EdgeOnly + RTL
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapAction(0.05f, 0.5f, TapZoneLayout.EdgeOnly, isRtl = true))
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapAction(0.95f, 0.5f, TapZoneLayout.EdgeOnly, isRtl = true))
    }
}
