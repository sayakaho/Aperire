package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class AperireArcGaugeTest {

    private val canvasSize = IntSize(200, 200)
    private val strokePx = 20f
    private val gapPx = 5f
    private val totalSweep = AperireArcGaugeDefaults.TotalSweepDeg
    private val startAngle = AperireArcGaugeDefaults.startAngleDeg(totalSweep)

    @Test
    fun allocateSweepsPreservesExactProportionsWhenAllSlicesExceedMinSlot() {
        val (capAngle, gapAngle) = computeArcAngularMetrics(
            sizePx = 196f,
            strokePx = 22f,
            gapPx = 5f,
        )
        val fractions = listOf(0.46f, 0.28f, 0.16f, 0.10f)
        val sweeps = allocateArcGaugeSweeps(fractions, totalSweep, capAngle, gapAngle)

        assertEquals(totalSweep, sweeps.sum(), 0.01f)
        fractions.forEachIndexed { index, fraction ->
            assertEquals(fraction * totalSweep, sweeps[index], 0.01f)
        }
    }

    @Test
    fun allocateSweepsGuaranteesNonOverlappingMinSlotsForTinySlices() {
        val (capAngle, gapAngle) = computeArcAngularMetrics(
            sizePx = 152f,
            strokePx = 18f,
            gapPx = 5f,
        )
        val boundaryHalf = capAngle + gapAngle / 2f
        val fractions = listOf(0.97f, 0.01f, 0.01f, 0.01f)
        val sweeps = allocateArcGaugeSweeps(fractions, totalSweep, capAngle, gapAngle)

        assertEquals(totalSweep, sweeps.sum(), 0.01f)
        // 中间两个极小段精确锁定为 2 * boundaryHalf，末段锁定为 boundaryHalf + capAngle
        assertEquals(2f * boundaryHalf, sweeps[1], 0.01f)
        assertEquals(2f * boundaryHalf, sweeps[2], 0.01f)
        assertEquals(boundaryHalf + capAngle, sweeps[3], 0.01f)
        assertTrue(sweeps[0] > sweeps[1])
    }

    @Test
    fun allocateSweepsSkipsZeroSlicesAndKeepsBoundaryAlignment() {
        val (capAngle, gapAngle) = computeArcAngularMetrics(
            sizePx = 152f,
            strokePx = 18f,
            gapPx = 5f,
        )
        val boundaryHalf = capAngle + gapAngle / 2f
        val fractions = listOf(0f, 0.99f, 0.01f, 0f)
        val sweeps = allocateArcGaugeSweeps(fractions, totalSweep, capAngle, gapAngle)

        assertEquals(0f, sweeps[0], 0.001f)
        assertEquals(0f, sweeps[3], 0.001f)
        assertEquals(totalSweep, sweeps.sum(), 0.01f)
        // index 2 是最后一个有效扇区，只需 boundaryHalf + capAngle
        assertEquals(boundaryHalf + capAngle, sweeps[2], 0.01f)
    }

    @Test
    fun allocateSweepsScalesDownGracefullyWhenTooManySlices() {
        val (capAngle, gapAngle) = computeArcAngularMetrics(
            sizePx = 152f,
            strokePx = 18f,
            gapPx = 5f,
        )
        val fractions = List(25) { 0.04f }
        val sweeps = allocateArcGaugeSweeps(fractions, totalSweep, capAngle, gapAngle)

        assertEquals(totalSweep, sweeps.sum(), 0.05f)
        assertTrue(sweeps.all { it > 0f })
    }

    @Test
    fun tapInsideInnerHoleReturnsCenter() {
        val hit = resolveArcGaugeHit(
            offset = Offset(100f, 100f),
            canvasSize = canvasSize,
            strokePx = strokePx,
            startAngleDeg = startAngle,
            totalSweepDeg = totalSweep,
            count = 2,
            sweepAt = { totalSweep / 2f },
        )
        assertEquals(ArcGaugeHit.Center, hit)
    }

    @Test
    fun tapOutsideOuterRadiusReturnsNull() {
        val hit = resolveArcGaugeHit(
            offset = Offset(200f, 200f),
            canvasSize = canvasSize,
            strokePx = strokePx,
            startAngleDeg = startAngle,
            totalSweepDeg = totalSweep,
            count = 2,
            sweepAt = { totalSweep / 2f },
        )
        assertNull(hit)
    }

    @Test
    fun tapInTopOpeningGapReturnsNull() {
        val hit = resolveArcGaugeHit(
            offset = Offset(100f, 10f),
            canvasSize = canvasSize,
            strokePx = strokePx,
            startAngleDeg = startAngle,
            totalSweepDeg = totalSweep,
            count = 2,
            sweepAt = { totalSweep / 2f },
        )
        assertNull(hit)
    }

    @Test
    fun tapOnTinyAllocatedSliceResolvesExpectedIndex() {
        val (capAngle, gapAngle) = computeArcAngularMetrics(
            sizePx = 200f,
            strokePx = strokePx,
            gapPx = gapPx,
        )
        val sweeps = allocateArcGaugeSweeps(
            fractions = listOf(0.98f, 0.01f, 0.01f),
            totalSweepDeg = totalSweep,
            capAngleDeg = capAngle,
            gapAngleDeg = gapAngle,
        )
        val midRadius = 90f

        val tinySliceCenterAngle = startAngle + sweeps[0] + sweeps[1] / 2f
        val rad = Math.toRadians(tinySliceCenterAngle.toDouble())
        val offset = Offset(
            x = 100f + (midRadius * cos(rad)).toFloat(),
            y = 100f + (midRadius * sin(rad)).toFloat(),
        )
        val hit = resolveArcGaugeHit(
            offset = offset,
            canvasSize = canvasSize,
            strokePx = strokePx,
            startAngleDeg = startAngle,
            totalSweepDeg = totalSweep,
            count = sweeps.size,
            sweepAt = { sweeps[it] },
        )
        assertEquals(ArcGaugeHit.Slice(1), hit)
    }

    @Test
    fun tapOnRingWhenAllSweepsZeroReturnsNull() {
        val hit = resolveArcGaugeHit(
            offset = Offset(190f, 100f),
            canvasSize = canvasSize,
            strokePx = strokePx,
            startAngleDeg = startAngle,
            totalSweepDeg = totalSweep,
            count = 3,
            sweepAt = { 0f },
        )
        assertNull(hit)
    }

    @Test
    fun resolveRevealedSliceSegment_skipsUnreachedAndClipsActiveSliceWithoutOverlap() {
        val (capAngle, gapAngle) = computeArcAngularMetrics(
            sizePx = 196f,
            strokePx = 22f,
            gapPx = 5f,
        )
        val boundaryHalf = capAngle + gapAngle / 2f

        // 前沿尚未到达第二段起笔角时应跳过，避免起手圆点在起点堆叠
        val unreached = resolveRevealedSliceSegment(
            cursorRelDeg = 180f,
            rawSweepDeg = 80f,
            startInsetDeg = boundaryHalf,
            endInsetDeg = boundaryHalf,
            capAngleDeg = capAngle,
            headRelDeg = 180f + boundaryHalf - 0.1f,
            revealProgress = 0.6f,
        )
        assertNull(unreached)

        // 前沿位于段内时起笔点固定不变、终点紧贴 headRelDeg，且起笔 cap 区间平滑淡入
        val midEntryHead = 180f + boundaryHalf + capAngle / 2f
        val entering = resolveRevealedSliceSegment(
            cursorRelDeg = 180f,
            rawSweepDeg = 80f,
            startInsetDeg = boundaryHalf,
            endInsetDeg = boundaryHalf,
            capAngleDeg = capAngle,
            headRelDeg = midEntryHead,
            revealProgress = 0.65f,
        )!!
        assertEquals(180f + boundaryHalf, entering.relStartDeg, 0.001f)
        assertEquals(capAngle / 2f, entering.sweepDeg, 0.001f)
        assertEquals(0.5f, entering.revealAlpha, 0.01f)

        // 前沿越过该段后完整落位且透明度满值
        val completed = resolveRevealedSliceSegment(
            cursorRelDeg = 180f,
            rawSweepDeg = 80f,
            startInsetDeg = boundaryHalf,
            endInsetDeg = boundaryHalf,
            capAngleDeg = capAngle,
            headRelDeg = 270f,
            revealProgress = 0.85f,
        )!!
        assertEquals(180f + boundaryHalf, completed.relStartDeg, 0.001f)
        assertEquals(80f - boundaryHalf * 2f, completed.sweepDeg, 0.001f)
        assertEquals(1f, completed.revealAlpha, 0.001f)
    }

    @Test
    fun resolveRevealedSliceSegment_tinyEndDotFadesInAndFinishesAtFullAlpha() {
        val (capAngle, gapAngle) = computeArcAngularMetrics(
            sizePx = 196f,
            strokePx = 22f,
            gapPx = 5f,
        )
        val boundaryHalf = capAngle + gapAngle / 2f
        val tinySlot = boundaryHalf + capAngle
        val cursorRel = totalSweep - tinySlot

        val halfRevealed = resolveRevealedSliceSegment(
            cursorRelDeg = cursorRel,
            rawSweepDeg = tinySlot,
            startInsetDeg = boundaryHalf,
            endInsetDeg = capAngle,
            capAngleDeg = capAngle,
            headRelDeg = totalSweep - capAngle / 2f,
            revealProgress = 0.98f,
        )!!
        assertEquals(AperireArcGaugeDefaults.DotSweepDeg, halfRevealed.sweepDeg, 0.001f)
        assertTrue(halfRevealed.revealAlpha in 0.45f..0.55f)

        val fullRevealed = resolveRevealedSliceSegment(
            cursorRelDeg = cursorRel,
            rawSweepDeg = tinySlot,
            startInsetDeg = boundaryHalf,
            endInsetDeg = capAngle,
            capAngleDeg = capAngle,
            headRelDeg = totalSweep,
            revealProgress = 1f,
        )!!
        assertEquals(AperireArcGaugeDefaults.DotSweepDeg, fullRevealed.sweepDeg, 0.001f)
        assertEquals(1f, fullRevealed.revealAlpha, 0.001f)
    }
}
