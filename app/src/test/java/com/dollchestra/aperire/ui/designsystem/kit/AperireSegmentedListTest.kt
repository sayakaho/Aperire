package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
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
}
