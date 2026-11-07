package com.dollchestra.aperire.ui.designsystem.kit

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.roundToInt

class SegmentedSliderItemTest {

    private fun computeSteps(valueRange: ClosedFloatingPointRange<Float>, step: Float): Int {
        return ((valueRange.endInclusive - valueRange.start) / step).roundToInt() - 1
    }

    private fun snapValue(raw: Float, valueRange: ClosedFloatingPointRange<Float>, step: Float): Float {
        val count = ((raw - valueRange.start) / step).roundToInt()
        return (valueRange.start + count * step).coerceIn(valueRange.start, valueRange.endInclusive)
    }

    @Test
    fun fontSize_stepsAndSnap() {
        val range = 12f..36f
        val step = 0.5f
        assertEquals(47, computeSteps(range, step))
        assertEquals(19.0f, snapValue(19.1f, range, step), 0.001f)
        assertEquals(19.5f, snapValue(19.4f, range, step), 0.001f)
        assertEquals(12.0f, snapValue(10.0f, range, step), 0.001f)
        assertEquals(36.0f, snapValue(40.0f, range, step), 0.001f)
    }

    @Test
    fun fontWeight_stepsAndSnap() {
        val range = 100f..900f
        val step = 10f
        assertEquals(79, computeSteps(range, step))
        assertEquals(400f, snapValue(404f, range, step), 0.001f)
        assertEquals(410f, snapValue(406f, range, step), 0.001f)
        assertEquals(100f, snapValue(50f, range, step), 0.001f)
        assertEquals(900f, snapValue(950f, range, step), 0.001f)
    }

    @Test
    fun standardPageChars_stepsAndSnap() {
        val range = 300f..2000f
        val step = 50f
        assertEquals(33, computeSteps(range, step))
        assertEquals(800f, snapValue(780f, range, step), 0.001f)
        assertEquals(850f, snapValue(830f, range, step), 0.001f)
    }

    @Test
    fun marginAndOverlap_stepsAndSnap() {
        val vMarginRange = 12f..64f
        val vStep = 2f
        assertEquals(25, computeSteps(vMarginRange, vStep))
        assertEquals(24f, snapValue(24.3f, vMarginRange, vStep), 0.001f)

        val overlapRange = 0f..80f
        val overlapStep = 10f
        assertEquals(7, computeSteps(overlapRange, overlapStep))
        assertEquals(40f, snapValue(38f, overlapRange, overlapStep), 0.001f)
    }
}
