package com.dollchestra.aperire.ui.designsystem.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeRevealTest {

    @Test
    fun resolveRevealOrigin_prefersExplicitThenLastTouchThenTopCenter() {
        val size = IntSize(width = 1080, height = 2400)
        val explicit = Offset(980f, 120f)
        val touch = Offset(400f, 900f)

        assertEquals(explicit, resolveRevealOrigin(explicit, touch, size))
        assertEquals(touch, resolveRevealOrigin(Offset.Unspecified, touch, size))
        assertEquals(Offset(540f, 0f), resolveRevealOrigin(Offset.Unspecified, Offset.Unspecified, size))
    }

    @Test
    fun resolveRevealOrigin_clampsOutOfBoundsCoordinates() {
        val size = IntSize(width = 1080, height = 2400)
        assertEquals(
            Offset(0f, 2400f),
            resolveRevealOrigin(Offset(-40f, 2800f), Offset.Unspecified, size),
        )
    }

    @Test
    fun computeRevealMaxRadius_reachesFarthestCorner() {
        val radius = computeRevealMaxRadius(
            origin = Offset(1000f, 100f),
            width = 1080f,
            height = 2400f,
        )
        assertEquals(hypot(1000f, 2300f), radius, 0.001f)
    }

    @Test
    fun computeCurtainEdgeAlpha_fadesInPeaksAndFadesOutCleanly() {
        assertEquals(0f, computeCurtainEdgeAlpha(0f), 0.0001f)
        assertEquals(0f, computeCurtainEdgeAlpha(1f), 0.0001f)
        val midAlpha = computeCurtainEdgeAlpha(0.5f)
        val earlyAlpha = computeCurtainEdgeAlpha(0.02f)
        val lateAlpha = computeCurtainEdgeAlpha(0.95f)
        assertTrue(earlyAlpha > 0f && earlyAlpha < midAlpha)
        assertTrue(lateAlpha > 0f && lateAlpha < midAlpha)
    }
}
