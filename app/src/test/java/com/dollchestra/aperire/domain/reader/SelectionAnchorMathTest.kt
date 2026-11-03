package com.dollchestra.aperire.domain.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionAnchorMathTest {

    @Test
    fun calculatePosition_anchorsAbove_whenSpaceAvailable() {
        val rect = SelectionRect(
            left = 300f,
            top = 600f,
            right = 700f,
            bottom = 650f,
            width = 400f,
            height = 50f
        )
        val pos = SelectionAnchorMath.calculatePosition(
            selectionRect = rect,
            toolbarWidthPx = 300f,
            toolbarHeightPx = 100f,
            viewportWidthPx = 1080,
            viewportHeightPx = 2400,
            topSafeInsetPx = 80f,
            bottomSafeInsetPx = 100f,
            verticalGapPx = 20f,
            horizontalMarginPx = 30f
        )

        assertEquals(SelectionAnchorMath.VerticalPlacement.ABOVE, pos.placement)
        // Y = 600 - 20 - 100 = 480
        assertEquals(480f, pos.y, 0.01f)
        // X: 选区中心 = 300 + 200 = 500, toolbar 中心对齐 = 500 - 150 = 350
        assertEquals(350f, pos.x, 0.01f)
    }

    @Test
    fun calculatePosition_flipsBelow_whenTopSpaceConstrained() {
        val rect = SelectionRect(
            left = 200f,
            top = 100f,
            right = 600f,
            bottom = 150f,
            width = 400f,
            height = 50f
        )
        val pos = SelectionAnchorMath.calculatePosition(
            selectionRect = rect,
            toolbarWidthPx = 300f,
            toolbarHeightPx = 100f,
            viewportWidthPx = 1080,
            viewportHeightPx = 2400,
            topSafeInsetPx = 80f,
            bottomSafeInsetPx = 100f,
            verticalGapPx = 20f,
            horizontalMarginPx = 30f
        )

        assertEquals(SelectionAnchorMath.VerticalPlacement.BELOW, pos.placement)
        // Y = 150 + 20 = 170
        assertEquals(170f, pos.y, 0.01f)
    }

    @Test
    fun calculatePosition_anchorsAtLastLine_whenFirstLineScrolledOutOfView() {
        // 大量文本：首行滚到屏幕上方 -500px，末行在 1200px 处可见
        val rect = SelectionRect(
            left = 100f,
            top = -500f,
            right = 900f,
            bottom = 1250f,
            width = 800f,
            height = 1750f,
            firstLineTop = -500f,
            firstLineBottom = -450f,
            lastLineTop = 1200f,
            lastLineBottom = 1250f
        )
        val pos = SelectionAnchorMath.calculatePosition(
            selectionRect = rect,
            toolbarWidthPx = 300f,
            toolbarHeightPx = 100f,
            viewportWidthPx = 1080,
            viewportHeightPx = 2400,
            topSafeInsetPx = 80f,
            bottomSafeInsetPx = 100f,
            verticalGapPx = 20f,
            horizontalMarginPx = 30f
        )

        // 此时第一行不可见，工具栏应贴近最后一行下方
        assertEquals(SelectionAnchorMath.VerticalPlacement.BELOW, pos.placement)
        // Y = 1250 + 20 = 1270
        assertEquals(1270f, pos.y, 0.01f)
    }

    @Test
    fun calculatePosition_pinnedAtTop_whenSelectionFillsEntireScreen() {
        // 极端大量文本：首行在 -1000px，末行在 3000px，整屏被文本占满
        val rect = SelectionRect(
            left = 100f,
            top = -1000f,
            right = 900f,
            bottom = 3000f,
            width = 800f,
            height = 4000f,
            firstLineTop = -1000f,
            firstLineBottom = -950f,
            lastLineTop = 2950f,
            lastLineBottom = 3000f
        )
        val pos = SelectionAnchorMath.calculatePosition(
            selectionRect = rect,
            toolbarWidthPx = 300f,
            toolbarHeightPx = 100f,
            viewportWidthPx = 1080,
            viewportHeightPx = 2400,
            topSafeInsetPx = 80f,
            bottomSafeInsetPx = 100f,
            verticalGapPx = 20f,
            horizontalMarginPx = 30f
        )

        // 首尾行均不可见，吸顶悬浮在 minSafeTop + 8f 处 (minSafeTop = 80 + 16 = 96)
        assertEquals(SelectionAnchorMath.VerticalPlacement.BELOW, pos.placement)
        assertEquals(104f, pos.y, 0.01f)
    }

    @Test
    fun calculatePosition_clampsToLeftMargin_whenSelectionAtLeftEdge() {
        val rect = SelectionRect(
            left = 5f,
            top = 500f,
            right = 100f,
            bottom = 550f,
            width = 95f,
            height = 50f
        )
        val pos = SelectionAnchorMath.calculatePosition(
            selectionRect = rect,
            toolbarWidthPx = 300f,
            toolbarHeightPx = 100f,
            viewportWidthPx = 1080,
            viewportHeightPx = 2400,
            topSafeInsetPx = 80f,
            bottomSafeInsetPx = 100f,
            verticalGapPx = 20f,
            horizontalMarginPx = 40f
        )

        assertEquals(40f, pos.x, 0.01f)
    }

    @Test
    fun calculatePosition_clampsToRightMargin_whenSelectionAtRightEdge() {
        val rect = SelectionRect(
            left = 980f,
            top = 500f,
            right = 1070f,
            bottom = 550f,
            width = 90f,
            height = 50f
        )
        val pos = SelectionAnchorMath.calculatePosition(
            selectionRect = rect,
            toolbarWidthPx = 300f,
            toolbarHeightPx = 100f,
            viewportWidthPx = 1080,
            viewportHeightPx = 2400,
            topSafeInsetPx = 80f,
            bottomSafeInsetPx = 100f,
            verticalGapPx = 20f,
            horizontalMarginPx = 40f
        )

        assertEquals(740f, pos.x, 0.01f)
    }
}
