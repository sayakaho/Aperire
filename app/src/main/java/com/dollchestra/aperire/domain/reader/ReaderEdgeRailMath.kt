package com.dollchestra.aperire.domain.reader

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

enum class EdgeDragDecision {
    Pending,
    VerticalDrag,
    PassThrough
}

data class ChapterPeekTarget(
    val progress: Float,
    val page: Int
)

object ReaderEdgeRailMath {
    const val VERTICAL_LOCK_RATIO: Float = 1.35f
    const val MIN_MARGIN_INSET_DP: Float = 4f
    const val MAX_MARGIN_INSET_DP: Float = 12f
    const val MARGIN_INSET_OFFSET_DP: Float = 8f
    private const val SCROLL_MOVE_EPSILON: Float = 0.01f
    private const val HORIZONTAL_ATTENUATION_FLOOR_SIN: Float = 0.50f
    private const val VERTICAL_FULL_GAIN_SIN: Float = 0.82f
    private const val PAGED_SWITCH_HYSTERESIS: Float = 0.58f

    fun classifyEdgeDrag(
        dx: Float,
        dy: Float,
        touchSlopPx: Float
    ): EdgeDragDecision {
        val slop = touchSlopPx.coerceAtLeast(1f)
        if (hypot(dx, dy) < slop) return EdgeDragDecision.Pending
        return if (abs(dy) >= abs(dx) * VERTICAL_LOCK_RATIO) {
            EdgeDragDecision.VerticalDrag
        } else {
            EdgeDragDecision.PassThrough
        }
    }

    fun computeEdgeMarginInsetDp(marginDp: Float): Float =
        ((marginDp - MARGIN_INSET_OFFSET_DP) / 2f).coerceIn(MIN_MARGIN_INSET_DP, MAX_MARGIN_INSET_DP)

    fun computeDraggedBrightness(
        startBrightness: Float,
        deltaY: Float,
        trackHeightPx: Float
    ): Float {
        val clampedStart = startBrightness.coerceIn(
            ReadingSettings.MIN_CUSTOM_BRIGHTNESS,
            ReadingSettings.MAX_CUSTOM_BRIGHTNESS
        )
        if (trackHeightPx <= 1f) return clampedStart
        val span = ReadingSettings.MAX_CUSTOM_BRIGHTNESS - ReadingSettings.MIN_CUSTOM_BRIGHTNESS
        val fractionDelta = (-deltaY / trackHeightPx) * span
        return (clampedStart + fractionDelta).coerceIn(
            ReadingSettings.MIN_CUSTOM_BRIGHTNESS,
            ReadingSettings.MAX_CUSTOM_BRIGHTNESS
        )
    }

    fun computeChapterFraction(
        currentPage: Int,
        totalPages: Int,
        chapterProgress: Float,
        isScrollMode: Boolean
    ): Float {
        if (!isScrollMode && totalPages > 1) {
            val zeroBased = (currentPage - 1).coerceIn(0, totalPages - 1)
            return zeroBased.toFloat() / (totalPages - 1).toFloat()
        }
        return chapterProgress.coerceIn(0f, 1f)
    }

    fun computeChapterPeekTarget(
        startFraction: Float,
        deltaY: Float,
        trackHeightPx: Float,
        totalPages: Int,
        isScrollMode: Boolean,
        maxPerPagePx: Float,
        currentPage: Int = 0
    ): ChapterPeekTarget {
        val clampedStart = startFraction.coerceIn(0f, 1f)
        if (trackHeightPx <= 1f) {
            val page = resolvePageForFraction(clampedStart, totalPages)
            return ChapterPeekTarget(progress = clampedStart, page = page)
        }

        val effectiveSpanPx = resolveEffectiveChapterSpanPx(
            trackHeightPx = trackHeightPx,
            totalPages = totalPages,
            isScrollMode = isScrollMode,
            maxPerPagePx = maxPerPagePx
        )

        val rawFraction = (clampedStart + deltaY / effectiveSpanPx).coerceIn(0f, 1f)
        if (!isScrollMode && totalPages > 1) {
            val pageIndex = resolveHystereticPageIndex(
                rawFraction = rawFraction,
                totalPages = totalPages,
                currentPage = currentPage
            )
            val snappedProgress = pageIndex.toFloat() / (totalPages - 1).toFloat()
            return ChapterPeekTarget(progress = snappedProgress, page = pageIndex + 1)
        }

        val page = resolvePageForFraction(rawFraction, totalPages)
        return ChapterPeekTarget(progress = rawFraction, page = page)
    }

    fun hasMovedFromOrigin(
        originPage: Int,
        targetPage: Int,
        originProgress: Float,
        targetProgress: Float,
        totalPages: Int,
        isScrollMode: Boolean
    ): Boolean {
        if (!isScrollMode && totalPages > 1) {
            return targetPage != originPage
        }
        return abs(targetProgress - originProgress) >= SCROLL_MOVE_EPSILON
    }

    fun resolveInwardCommitLock(
        inwardPullPx: Float,
        wasLocked: Boolean,
        lockThresholdPx: Float,
        unlockThresholdPx: Float,
        hasMovedFromOrigin: Boolean
    ): Boolean {
        if (!hasMovedFromOrigin) return false
        val safeLock = lockThresholdPx.coerceAtLeast(1f)
        val safeUnlock = unlockThresholdPx.coerceIn(0f, safeLock)
        return if (wasLocked) {
            inwardPullPx >= safeUnlock
        } else {
            inwardPullPx >= safeLock
        }
    }

    fun computeVerticalScrubWeight(stepDx: Float, stepDy: Float): Float {
        val magnitude = hypot(stepDx, stepDy)
        if (magnitude <= 0.001f) return 0f
        val verticalSin = abs(stepDy) / magnitude
        if (verticalSin <= HORIZONTAL_ATTENUATION_FLOOR_SIN) return 0f
        if (verticalSin >= VERTICAL_FULL_GAIN_SIN) return 1f
        val t = (verticalSin - HORIZONTAL_ATTENUATION_FLOOR_SIN) /
            (VERTICAL_FULL_GAIN_SIN - HORIZONTAL_ATTENUATION_FLOOR_SIN)
        return t * t * (3f - 2f * t)
    }

    fun accumulateEffectiveScrubDeltaY(
        currentEffectiveDeltaY: Float,
        stepDx: Float,
        stepDy: Float,
        startFraction: Float,
        trackHeightPx: Float,
        totalPages: Int,
        isScrollMode: Boolean,
        maxPerPagePx: Float
    ): Float {
        val weight = computeVerticalScrubWeight(stepDx, stepDy)
        if (weight <= 0f) return currentEffectiveDeltaY
        val spanPx = resolveEffectiveChapterSpanPx(trackHeightPx, totalPages, isScrollMode, maxPerPagePx)
        val clampedStart = startFraction.coerceIn(0f, 1f)
        val minDeltaY = -clampedStart * spanPx
        val maxDeltaY = (1f - clampedStart) * spanPx
        return (currentEffectiveDeltaY + stepDy * weight).coerceIn(minDeltaY, maxDeltaY)
    }

    private fun resolveHystereticPageIndex(
        rawFraction: Float,
        totalPages: Int,
        currentPage: Int
    ): Int {
        val maxIndex = totalPages - 1
        val continuousIndex = rawFraction.coerceIn(0f, 1f) * maxIndex
        if (currentPage !in 1..totalPages) {
            return continuousIndex.roundToInt().coerceIn(0, maxIndex)
        }
        val currentIndex = currentPage - 1
        return if (abs(continuousIndex - currentIndex) < PAGED_SWITCH_HYSTERESIS) {
            currentIndex
        } else {
            continuousIndex.roundToInt().coerceIn(0, maxIndex)
        }
    }

    private fun resolveEffectiveChapterSpanPx(
        trackHeightPx: Float,
        totalPages: Int,
        isScrollMode: Boolean,
        maxPerPagePx: Float
    ): Float {
        if (!isScrollMode && totalPages > 1 && maxPerPagePx > 0f) {
            return minOf(trackHeightPx, (totalPages - 1) * maxPerPagePx).coerceAtLeast(1f)
        }
        return trackHeightPx.coerceAtLeast(1f)
    }

    private fun resolvePageForFraction(fraction: Float, totalPages: Int): Int {
        if (totalPages <= 1) return 1
        return (fraction.coerceIn(0f, 1f) * (totalPages - 1)).roundToInt().coerceIn(0, totalPages - 1) + 1
    }
}
