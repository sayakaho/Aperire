package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AperireSegmentedListTest {

    @Test
    fun testSegmentedShapeSingleItem() {
        val shape = segmentedShape(index = 0, count = 1, outerCorner = 16.dp, innerCorner = 4.dp)
        assertEquals(RoundedCornerShape(16.dp), shape)
    }

    @Test
    fun testSegmentedShapeEmptyOrNegative() {
        val shape = segmentedShape(index = 0, count = 0, outerCorner = 16.dp, innerCorner = 4.dp)
        assertEquals(RoundedCornerShape(16.dp), shape)
    }

    @Test
    fun testSegmentedShapeTwoItems() {
        val top = segmentedShape(index = 0, count = 2, outerCorner = 16.dp, innerCorner = 4.dp)
        val expectedTop = RoundedCornerShape(
            topStart = 16.dp,
            topEnd = 16.dp,
            bottomStart = 4.dp,
            bottomEnd = 4.dp
        )
        assertEquals(expectedTop, top)

        val bottom = segmentedShape(index = 1, count = 2, outerCorner = 16.dp, innerCorner = 4.dp)
        val expectedBottom = RoundedCornerShape(
            topStart = 4.dp,
            topEnd = 4.dp,
            bottomStart = 16.dp,
            bottomEnd = 16.dp
        )
        assertEquals(expectedBottom, bottom)
    }

    @Test
    fun testSegmentedShapeThreeItemsMiddle() {
        val middle = segmentedShape(index = 1, count = 3, outerCorner = 16.dp, innerCorner = 4.dp)
        val expectedMiddle = RoundedCornerShape(4.dp)
        assertEquals(expectedMiddle, middle)
    }

    @Test
    fun testSectionBlockSpacingContract() {
        // Standalone block or segmentedGroup followed by another block in the same section
        assertEquals(
            AperireListSpacing.BlockGap,
            resolveSectionBlockBottomSpacing(isLastBlockInSection = false, isLastSection = false)
        )
        assertEquals(
            AperireListSpacing.BlockGap,
            resolveSectionBlockBottomSpacing(isLastBlockInSection = false, isLastSection = true)
        )
        // Last block in a non-final section separates from next section
        assertEquals(
            AperireListSpacing.SectionGap,
            resolveSectionBlockBottomSpacing(isLastBlockInSection = true, isLastSection = false)
        )
        // Final block in final section adds no dead trailing padding
        assertEquals(
            0.dp,
            resolveSectionBlockBottomSpacing(isLastBlockInSection = true, isLastSection = true)
        )
    }

    @Test
    fun testSectionHeaderSpacingContract() {
        assertEquals(
            AperireListSpacing.HeaderBottomGap,
            resolveSectionHeaderBottomSpacing(hasBlocks = true, isLastSection = false)
        )
        assertEquals(
            AperireListSpacing.SectionGap,
            resolveSectionHeaderBottomSpacing(hasBlocks = false, isLastSection = false)
        )
        assertEquals(
            0.dp,
            resolveSectionHeaderBottomSpacing(hasBlocks = false, isLastSection = true)
        )
    }

    @Test
    fun testStandaloneBlockSliderPeekDefaultsAndOptOut() {
        val scope = SettingsSectionScope().apply {
            block(key = "preview") {}
            block(key = "sliders", fadeDuringSliderPeek = false) {}
            modeSegmentedGroup(
                key = "motion",
                modes = listOf("a", "b"),
                selectedMode = "a",
                onSelectMode = {},
            ) {}
        }

        val standaloneBlocks = scope.blocks.filterIsInstance<SettingsSectionBlock.Standalone>()
        assertEquals(4, standaloneBlocks.size)
        assertTrue(standaloneBlocks[0].fadeDuringSliderPeek)
        assertFalse(standaloneBlocks[1].fadeDuringSliderPeek)
        assertTrue(standaloneBlocks[2].fadeDuringSliderPeek)
        assertFalse(standaloneBlocks[3].fadeDuringSliderPeek)
    }
}
