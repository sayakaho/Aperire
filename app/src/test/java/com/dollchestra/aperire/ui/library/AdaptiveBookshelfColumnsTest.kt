package com.dollchestra.aperire.ui.library

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class AdaptiveBookshelfColumnsTest {

    @Test
    fun resolveBookshelfColumns_scalesSmoothlyAcrossFormFactors() {
        assertEquals(3, resolveAdaptiveBookshelfGridColumns(411.dp))
        assertEquals(4, resolveAdaptiveBookshelfGridColumns(673.dp))
        assertEquals(5, resolveAdaptiveBookshelfGridColumns(840.dp))
        assertEquals(6, resolveAdaptiveBookshelfGridColumns(1000.dp))
        assertEquals(7, resolveAdaptiveBookshelfGridColumns(1248.dp))
        assertEquals(8, resolveAdaptiveBookshelfGridColumns(1400.dp))

        assertEquals(1, resolveAdaptiveBookshelfListColumns(411.dp))
        assertEquals(2, resolveAdaptiveBookshelfListColumns(673.dp))
        assertEquals(2, resolveAdaptiveBookshelfListColumns(1000.dp))
        assertEquals(3, resolveAdaptiveBookshelfListColumns(1248.dp))
    }
}
