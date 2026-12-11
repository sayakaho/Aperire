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

    @Test
    fun parseTickerTextSegments_splitsSingleMultiNegativeAndOverflowTokens() {
        assertEquals(emptyList<TickerTextSegment>(), parseTickerTextSegments(""))
        assertEquals(
            listOf(TickerTextSegment.Literal("Auto")),
            parseTickerTextSegments("Auto"),
        )
        assertEquals(
            listOf(
                TickerTextSegment.Literal("Found "),
                TickerTextSegment.Number(42L),
                TickerTextSegment.Literal(" books"),
            ),
            parseTickerTextSegments("Found 42 books"),
        )
        assertEquals(
            listOf(
                TickerTextSegment.Literal("Downloading "),
                TickerTextSegment.Number(3L),
                TickerTextSegment.Literal(" / "),
                TickerTextSegment.Number(12L),
            ),
            parseTickerTextSegments("Downloading 3 / 12"),
        )
        assertEquals(
            listOf(
                TickerTextSegment.Literal("Delta "),
                TickerTextSegment.Number(-5L),
                TickerTextSegment.Literal("%"),
            ),
            parseTickerTextSegments("Delta -5%"),
        )
        assertEquals(
            listOf(
                TickerTextSegment.Number(2026L),
                TickerTextSegment.Literal("-"),
                TickerTextSegment.Number(12L),
            ),
            parseTickerTextSegments("2026-12"),
        )
        assertEquals(
            listOf(TickerTextSegment.Literal("99999999999999999999999999")),
            parseTickerTextSegments("99999999999999999999999999"),
        )
        assertEquals(
            listOf(
                TickerTextSegment.Number(14L),
                TickerTextSegment.Literal(":05"),
            ),
            parseTickerTextSegments("14:05"),
        )
    }
}
