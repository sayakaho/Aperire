package com.dollchestra.aperire.ui.reader.canvas

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.dollchestra.aperire.domain.model.settings.ReaderTapAction
import com.dollchestra.aperire.domain.model.settings.ReadingSettings
import com.dollchestra.aperire.domain.model.settings.TapZoneLayout
import com.dollchestra.aperire.domain.reader.math.ReaderTapZoneMath
import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderCanvasTapTest {

    private val screenSize = IntSize(1000, 2000)

    @Test
    fun resolveTapAction_leftRightLayout_returnsCorrectActions() {
        val settings = ReadingSettings(tapZoneLayout = TapZoneLayout.LeftRight)

        // 左侧 20% -> 上一页
        assertEquals(ReaderTapAction.PrevPage, resolveTapAction(Offset(200f, 1000f), screenSize, settings))
        // 中间 50% -> 控制栏
        assertEquals(ReaderTapAction.ToggleControls, resolveTapAction(Offset(500f, 1000f), screenSize, settings))
        // 右侧 80% -> 下一页
        assertEquals(ReaderTapAction.NextPage, resolveTapAction(Offset(800f, 1000f), screenSize, settings))
    }

    @Test
    fun resolveTapAction_upDownLayout_returnsCorrectActions() {
        val settings = ReadingSettings(tapZoneLayout = TapZoneLayout.UpDown)

        // 顶部 20% -> 上一页
        assertEquals(ReaderTapAction.PrevPage, resolveTapAction(Offset(500f, 400f), screenSize, settings))
        // 中间 50% -> 控制栏
        assertEquals(ReaderTapAction.ToggleControls, resolveTapAction(Offset(500f, 1000f), screenSize, settings))
        // 底部 80% -> 下一页
        assertEquals(ReaderTapAction.NextPage, resolveTapAction(Offset(500f, 1600f), screenSize, settings))
    }

    @Test
    fun resolveTapAction_edgeOnlyLayout_returnsCorrectActions() {
        val settings = ReadingSettings(tapZoneLayout = TapZoneLayout.EdgeOnly)

        // 左边缘 10% -> 上一页
        assertEquals(ReaderTapAction.PrevPage, resolveTapAction(Offset(100f, 1000f), screenSize, settings))
        // 中间 20% -> 控制栏 (因 EdgeOnly 阈值为 15%)
        assertEquals(ReaderTapAction.ToggleControls, resolveTapAction(Offset(200f, 1000f), screenSize, settings))
        // 右边缘 90% -> 下一页
        assertEquals(ReaderTapAction.NextPage, resolveTapAction(Offset(900f, 1000f), screenSize, settings))
    }

    @Test
    fun resolveTapAction_swapTapZones_reversesActions() {
        val settings = ReadingSettings(
            tapZoneLayout = TapZoneLayout.LeftRight,
            swapTapZones = true
        )

        // 左侧原本为 PrevPage，交换后应为 NextPage
        assertEquals(ReaderTapAction.NextPage, resolveTapAction(Offset(200f, 1000f), screenSize, settings))
        // 中间保持 ToggleControls
        assertEquals(ReaderTapAction.ToggleControls, resolveTapAction(Offset(500f, 1000f), screenSize, settings))
        // 右侧原本为 NextPage，交换后应为 PrevPage
        assertEquals(ReaderTapAction.PrevPage, resolveTapAction(Offset(800f, 1000f), screenSize, settings))
    }

    @Test
    fun resolveTapAction_oneHandedMode_alwaysNextForTurnZones() {
        val settings = ReadingSettings(
            tapZoneLayout = TapZoneLayout.LeftRight,
            oneHandedMode = true
        )

        // 左侧热区在单手模式下触发 NextPage
        assertEquals(ReaderTapAction.NextPage, resolveTapAction(Offset(200f, 1000f), screenSize, settings))
        // 中间保持 ToggleControls
        assertEquals(ReaderTapAction.ToggleControls, resolveTapAction(Offset(500f, 1000f), screenSize, settings))
        // 右侧热区依然触发 NextPage
        assertEquals(ReaderTapAction.NextPage, resolveTapAction(Offset(800f, 1000f), screenSize, settings))
    }

    @Test
    fun resolveTapAction_disabledTapSides_alwaysToggleControls() {
        val settings = ReadingSettings(tapSidesToTurn = false)

        assertEquals(ReaderTapAction.ToggleControls, resolveTapAction(Offset(100f, 1000f), screenSize, settings))
        assertEquals(ReaderTapAction.ToggleControls, resolveTapAction(Offset(500f, 1000f), screenSize, settings))
        assertEquals(ReaderTapAction.ToggleControls, resolveTapAction(Offset(900f, 1000f), screenSize, settings))
    }

    @Test
    fun resolveTapAction_invalidSize_alwaysToggleControls() {
        val settings = ReadingSettings()
        assertEquals(ReaderTapAction.ToggleControls, resolveTapAction(Offset(100f, 100f), IntSize(0, 0), settings))
    }

    @Test
    fun resolveTapAction_customGridLayout_resolvesNineCellsCorrectly() {
        val settings = ReadingSettings(
            tapZoneLayout = TapZoneLayout.Custom,
            customTapGridX1 = 0.33f,
            customTapGridX2 = 0.67f,
            customTapGridY1 = 0.33f,
            customTapGridY2 = 0.67f
        )

        // Row 0: Top-Left (Prev), Top-Center (Prev), Top-Right (Next)
        assertEquals(ReaderTapAction.PrevPage, resolveTapAction(Offset(200f, 200f), screenSize, settings))
        assertEquals(ReaderTapAction.PrevPage, resolveTapAction(Offset(500f, 200f), screenSize, settings))
        assertEquals(ReaderTapAction.NextPage, resolveTapAction(Offset(800f, 200f), screenSize, settings))

        // Row 1: Middle-Left (Prev), Center (ToggleControls), Middle-Right (Next)
        assertEquals(ReaderTapAction.PrevPage, resolveTapAction(Offset(200f, 1000f), screenSize, settings))
        assertEquals(ReaderTapAction.ToggleControls, resolveTapAction(Offset(500f, 1000f), screenSize, settings))
        assertEquals(ReaderTapAction.NextPage, resolveTapAction(Offset(800f, 1000f), screenSize, settings))

        // Row 2: Bottom-Left (Prev), Bottom-Center (Next), Bottom-Right (Next)
        assertEquals(ReaderTapAction.PrevPage, resolveTapAction(Offset(200f, 1800f), screenSize, settings))
        assertEquals(ReaderTapAction.NextPage, resolveTapAction(Offset(500f, 1800f), screenSize, settings))
        assertEquals(ReaderTapAction.NextPage, resolveTapAction(Offset(800f, 1800f), screenSize, settings))
    }

    @Test
    fun resolveTapAction_customGridWithCustomActionsAndDividers_resolvesAccurately() {
        // 自定义分割线: X1=0.20, X2=0.80, Y1=0.20, Y2=0.80
        // 将正中心(4)改为 NextPage, 右上(2)改为 ToggleControls
        val customActions = listOf(
            ReaderTapAction.PrevPage, ReaderTapAction.PrevPage, ReaderTapAction.ToggleControls,
            ReaderTapAction.PrevPage, ReaderTapAction.NextPage, ReaderTapAction.NextPage,
            ReaderTapAction.PrevPage, ReaderTapAction.NextPage, ReaderTapAction.NextPage
        )
        val settings = ReadingSettings(
            tapZoneLayout = TapZoneLayout.Custom,
            customTapGridX1 = 0.20f,
            customTapGridX2 = 0.80f,
            customTapGridY1 = 0.20f,
            customTapGridY2 = 0.80f,
            customTapGridActions = customActions
        )

        // 位于 (0.85, 0.10) 属于右上格子 -> ToggleControls
        assertEquals(ReaderTapAction.ToggleControls, resolveTapAction(Offset(850f, 200f), screenSize, settings))
        // 位于 (0.50, 0.50) 属于正中格子 -> NextPage
        assertEquals(ReaderTapAction.NextPage, resolveTapAction(Offset(500f, 1000f), screenSize, settings))
    }

    @Test
    fun resolveTapAction_customGrid_swapAndOneHandedModes_applyToTurnZones() {
        val settings = ReadingSettings(
            tapZoneLayout = TapZoneLayout.Custom,
            oneHandedMode = true
        )
        // 任何翻页热区在单手模式下均成为 NextPage
        assertEquals(ReaderTapAction.NextPage, resolveTapAction(Offset(200f, 200f), screenSize, settings))
        // 中心菜单仍然保持 ToggleControls
        assertEquals(ReaderTapAction.ToggleControls, resolveTapAction(Offset(500f, 1000f), screenSize, settings))
    }

    @Test
    fun resolveTapActionByFraction_pureMathResolution() {
        val settings = ReadingSettings(tapZoneLayout = TapZoneLayout.LeftRight)
        assertEquals(ReaderTapAction.PrevPage, ReaderTapZoneMath.resolveTapActionByFraction(0.1f, 0.5f, settings))
        assertEquals(ReaderTapAction.ToggleControls, ReaderTapZoneMath.resolveTapActionByFraction(0.5f, 0.5f, settings))
        assertEquals(ReaderTapAction.NextPage, ReaderTapZoneMath.resolveTapActionByFraction(0.9f, 0.5f, settings))
    }
}
