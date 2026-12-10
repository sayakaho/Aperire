package com.dollchestra.aperire.domain.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderEdgeRailMathTest {

    @Test
    fun classifyEdgeDrag_waitsBelowSlopAndSeparatesVerticalFromHorizontal() {
        assertEquals(
            EdgeDragDecision.Pending,
            ReaderEdgeRailMath.classifyEdgeDrag(dx = 3f, dy = 4f, touchSlopPx = 10f)
        )
        assertEquals(
            EdgeDragDecision.VerticalDrag,
            ReaderEdgeRailMath.classifyEdgeDrag(dx = 6f, dy = 20f, touchSlopPx = 10f)
        )
        assertEquals(
            EdgeDragDecision.PassThrough,
            ReaderEdgeRailMath.classifyEdgeDrag(dx = 18f, dy = 14f, touchSlopPx = 10f)
        )
    }

    @Test
    fun computeDraggedBrightness_dragsUpToBrightenAndClampsBounds() {
        val brighter = ReaderEdgeRailMath.computeDraggedBrightness(
            startBrightness = 0.5f,
            deltaY = -100f,
            trackHeightPx = 200f
        )
        assertTrue(brighter > 0.95f)

        val clampedMax = ReaderEdgeRailMath.computeDraggedBrightness(
            startBrightness = 0.9f,
            deltaY = -150f,
            trackHeightPx = 200f
        )
        assertEquals(ReadingSettings.MAX_CUSTOM_BRIGHTNESS, clampedMax, 0.0001f)

        val clampedMin = ReaderEdgeRailMath.computeDraggedBrightness(
            startBrightness = 0.1f,
            deltaY = 200f,
            trackHeightPx = 200f
        )
        assertEquals(ReadingSettings.MIN_CUSTOM_BRIGHTNESS, clampedMin, 0.0001f)

        // Incremental updates reverse immediately after clamping at max without dead-zone
        val reversedFromMax = ReaderEdgeRailMath.computeDraggedBrightness(
            startBrightness = clampedMax,
            deltaY = 20f,
            trackHeightPx = 200f
        )
        assertTrue(reversedFromMax < clampedMax)
    }

    @Test
    fun computeChapterPeekTarget_snapsPagesWithHysteresisAndScalesShortChapters() {
        val shortChapterTarget = ReaderEdgeRailMath.computeChapterPeekTarget(
            startFraction = 0f,
            deltaY = 40f,
            trackHeightPx = 300f,
            totalPages = 4,
            isScrollMode = false,
            maxPerPagePx = 40f
        )
        assertEquals(2, shortChapterTarget.page)
        assertEquals(1f / 3f, shortChapterTarget.progress, 0.001f)

        // Slight overshoot past 0.50 (0.54) stays on current page 1 due to 0.58 hysteresis
        val heldByHysteresis = ReaderEdgeRailMath.computeChapterPeekTarget(
            startFraction = 0f,
            deltaY = 21.6f,
            trackHeightPx = 300f,
            totalPages = 4,
            isScrollMode = false,
            maxPerPagePx = 40f,
            currentPage = 1
        )
        assertEquals(1, heldByHysteresis.page)

        // Crossing 0.58 (0.60) cleanly advances to page 2
        val crossedHysteresis = ReaderEdgeRailMath.computeChapterPeekTarget(
            startFraction = 0f,
            deltaY = 24f,
            trackHeightPx = 300f,
            totalPages = 4,
            isScrollMode = false,
            maxPerPagePx = 40f,
            currentPage = 1
        )
        assertEquals(2, crossedHysteresis.page)

        val scrollTarget = ReaderEdgeRailMath.computeChapterPeekTarget(
            startFraction = 0.25f,
            deltaY = 100f,
            trackHeightPx = 200f,
            totalPages = 10,
            isScrollMode = true,
            maxPerPagePx = 40f
        )
        assertEquals(0.75f, scrollTarget.progress, 0.001f)
    }

    @Test
    fun resolveInwardCommitLock_appliesHysteresisAndRequiresMovement() {
        assertFalse(
            ReaderEdgeRailMath.resolveInwardCommitLock(
                inwardPullPx = 100f,
                wasLocked = false,
                lockThresholdPx = 44f,
                unlockThresholdPx = 26f,
                hasMovedFromOrigin = false
            )
        )
        assertFalse(
            ReaderEdgeRailMath.resolveInwardCommitLock(
                inwardPullPx = 35f,
                wasLocked = false,
                lockThresholdPx = 44f,
                unlockThresholdPx = 26f,
                hasMovedFromOrigin = true
            )
        )
        assertTrue(
            ReaderEdgeRailMath.resolveInwardCommitLock(
                inwardPullPx = 44f,
                wasLocked = false,
                lockThresholdPx = 44f,
                unlockThresholdPx = 26f,
                hasMovedFromOrigin = true
            )
        )
        assertTrue(
            ReaderEdgeRailMath.resolveInwardCommitLock(
                inwardPullPx = 30f,
                wasLocked = true,
                lockThresholdPx = 44f,
                unlockThresholdPx = 26f,
                hasMovedFromOrigin = true
            )
        )
        assertFalse(
            ReaderEdgeRailMath.resolveInwardCommitLock(
                inwardPullPx = 20f,
                wasLocked = true,
                lockThresholdPx = 44f,
                unlockThresholdPx = 26f,
                hasMovedFromOrigin = true
            )
        )
    }

    @Test
    fun directionalAttenuation_filtersHorizontalArcJitterWhileKeepingVerticalControlResponsive() {
        assertEquals(0f, ReaderEdgeRailMath.computeVerticalScrubWeight(stepDx = -10f, stepDy = 4f), 0.001f)
        assertEquals(1f, ReaderEdgeRailMath.computeVerticalScrubWeight(stepDx = -2f, stepDy = 10f), 0.001f)

        val diagonalWeight = ReaderEdgeRailMath.computeVerticalScrubWeight(stepDx = -10f, stepDy = 10f)
        assertTrue(diagonalWeight in 0.2f..0.85f)

        val afterVerticalScrub = ReaderEdgeRailMath.accumulateEffectiveScrubDeltaY(
            currentEffectiveDeltaY = 0f,
            stepDx = -1f,
            stepDy = 40f,
            startFraction = 0f,
            trackHeightPx = 300f,
            totalPages = 10,
            isScrollMode = false,
            maxPerPagePx = 40f
        )
        assertEquals(40f, afterVerticalScrub, 0.001f)

        // Horizontal pull with slight vertical arc jitter produces zero vertical drift
        val afterHorizontalPull = ReaderEdgeRailMath.accumulateEffectiveScrubDeltaY(
            currentEffectiveDeltaY = afterVerticalScrub,
            stepDx = -12f,
            stepDy = 5f,
            startFraction = 0f,
            trackHeightPx = 300f,
            totalPages = 10,
            isScrollMode = false,
            maxPerPagePx = 40f
        )
        assertEquals(40f, afterHorizontalPull, 0.001f)

        // Intentional vertical move immediately responds again without any freeze
        val afterResumedVertical = ReaderEdgeRailMath.accumulateEffectiveScrubDeltaY(
            currentEffectiveDeltaY = afterHorizontalPull,
            stepDx = 0f,
            stepDy = 20f,
            startFraction = 0f,
            trackHeightPx = 300f,
            totalPages = 10,
            isScrollMode = false,
            maxPerPagePx = 40f
        )
        assertEquals(60f, afterResumedVertical, 0.001f)
    }
}
