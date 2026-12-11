package com.dollchestra.aperire.ui.designsystem.kit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AperireNumberTickerTest {

    @Test
    fun decomposeTickerNumber_handlesZeroPositiveNegativeAndLongMinValue() {
        val zero = decomposeTickerNumber(0L)
        assertFalse(zero.isNegative)
        assertEquals("0", zero.digits)
        assertEquals("0", zero.formattedText)

        val positive = decomposeTickerNumber(1208L)
        assertFalse(positive.isNegative)
        assertEquals("1208", positive.digits)
        assertEquals("1208", positive.formattedText)

        val negative = decomposeTickerNumber(-42L)
        assertTrue(negative.isNegative)
        assertEquals("42", negative.digits)
        assertEquals("-42", negative.formattedText)

        val minLong = decomposeTickerNumber(Long.MIN_VALUE)
        assertTrue(minLong.isNegative)
        assertEquals("9223372036854775808", minLong.digits)
        assertEquals("-9223372036854775808", minLong.formattedText)
    }

    @Test
    fun resolveTickerDirection_tracksGlobalDeltaAndPreservesOnUnchangedValue() {
        assertEquals(1, resolveTickerDirection(previousValue = 9L, currentValue = 10L, lastDirection = -1))
        assertEquals(-1, resolveTickerDirection(previousValue = 10L, currentValue = 9L, lastDirection = 1))
        assertEquals(-1, resolveTickerDirection(previousValue = 10L, currentValue = 10L, lastDirection = -1))
        assertEquals(1, resolveTickerDirection(previousValue = 10L, currentValue = 10L, lastDirection = 1))
    }
}
