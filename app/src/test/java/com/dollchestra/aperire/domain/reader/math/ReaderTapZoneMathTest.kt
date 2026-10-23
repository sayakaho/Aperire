package com.dollchestra.aperire.domain.reader.math

import com.dollchestra.aperire.domain.model.settings.ReaderTapAction
import com.dollchestra.aperire.domain.model.settings.ReadingSettings
import com.dollchestra.aperire.domain.model.settings.TapZoneLayout
import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderTapZoneMathTest {

    @Test
    fun testLeftRightLayout() {
        val settings = ReadingSettings(tapZoneLayout = TapZoneLayout.LeftRight)
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapActionByFraction(0.1f, 0.5f, settings))
        assertEquals(ReaderTapAction.ToggleControls, ReaderTapZoneMath.resolveTapActionByFraction(0.5f, 0.5f, settings))
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapActionByFraction(0.85f, 0.5f, settings))
    }

    @Test
    fun testUpDownLayout() {
        val settings = ReadingSettings(tapZoneLayout = TapZoneLayout.UpDown)
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapActionByFraction(0.5f, 0.1f, settings))
        assertEquals(ReaderTapAction.ToggleControls, ReaderTapZoneMath.resolveTapActionByFraction(0.5f, 0.5f, settings))
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapActionByFraction(0.5f, 0.85f, settings))
    }

    @Test
    fun testEdgeOnlyLayout() {
        val settings = ReadingSettings(tapZoneLayout = TapZoneLayout.EdgeOnly)
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapActionByFraction(0.1f, 0.5f, settings))
        assertEquals(ReaderTapAction.ToggleControls, ReaderTapZoneMath.resolveTapActionByFraction(0.2f, 0.5f, settings))
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapActionByFraction(0.9f, 0.5f, settings))
    }

    @Test
    fun testOneHandedModeForcesNextPage() {
        val settings = ReadingSettings(
            tapZoneLayout = TapZoneLayout.LeftRight,
            oneHandedMode = true
        )
        // 翻页热区均变为 NextPage
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapActionByFraction(0.1f, 0.5f, settings))
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapActionByFraction(0.9f, 0.5f, settings))
        // 中间依然唤起控制栏
        assertEquals(ReaderTapAction.ToggleControls, ReaderTapZoneMath.resolveTapActionByFraction(0.5f, 0.5f, settings))
    }

    @Test
    fun testSwapTapZones() {
        val settings = ReadingSettings(
            tapZoneLayout = TapZoneLayout.LeftRight,
            swapTapZones = true
        )
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapActionByFraction(0.1f, 0.5f, settings))
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapActionByFraction(0.9f, 0.5f, settings))
    }

    @Test
    fun testDisabledTapSides() {
        val settings = ReadingSettings(tapSidesToTurn = false)
        assertEquals(ReaderTapAction.ToggleControls, ReaderTapZoneMath.resolveTapActionByFraction(0.1f, 0.5f, settings))
        assertEquals(ReaderTapAction.ToggleControls, ReaderTapZoneMath.resolveTapActionByFraction(0.9f, 0.5f, settings))
    }

    @Test
    fun testCustomGridAndClamping() {
        val settings = ReadingSettings(
            tapZoneLayout = TapZoneLayout.Custom,
            customTapGridX1 = 0.33f,
            customTapGridX2 = 0.67f,
            customTapGridY1 = 0.33f,
            customTapGridY2 = 0.67f,
            customTapGridActions = listOf(
                ReaderTapAction.PrevPage, ReaderTapAction.PrevPage, ReaderTapAction.NextPage,
                ReaderTapAction.PrevPage, ReaderTapAction.ToggleControls, ReaderTapAction.NextPage,
                ReaderTapAction.PrevPage, ReaderTapAction.NextPage, ReaderTapAction.NextPage
            )
        )
        // Top-left
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapActionByFraction(0.1f, 0.1f, settings))
        // Center
        assertEquals(ReaderTapAction.ToggleControls, ReaderTapZoneMath.resolveTapActionByFraction(0.5f, 0.5f, settings))
        // Bottom-right
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapActionByFraction(0.8f, 0.8f, settings))
        // 坐标越界安全夹紧
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapActionByFraction(-0.5f, -0.5f, settings))
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapActionByFraction(1.5f, 1.5f, settings))
    }
}
