package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

object AperireArcGaugeDefaults {
    val Diameter: Dp = 152.dp
    val StrokeWidth: Dp = 18.dp
    val GapWidth: Dp = 5.dp
    val CenterContentInset: Dp = 4.dp
    const val TotalSweepDeg: Float = 316f
    const val DimmedSliceAlpha: Float = 0.24f
    const val MinVisibleSweepDeg: Float = 0.5f
    const val MinFractionSum: Float = 0.0001f
    const val InnerHitRadiusFactor: Float = 1.3f
    const val DotSweepDeg: Float = 0.1f

    fun startAngleDeg(totalSweepDeg: Float = TotalSweepDeg): Float =
        -90f + (360f - totalSweepDeg) / 2f
}

@Immutable
data class ArcGaugeSlice(
    val key: String,
    val fraction: Float,
    val color: Color,
    val alpha: Float = 1f,
)

@Composable
fun AperireArcGauge(
    slices: List<ArcGaugeSlice>,
    modifier: Modifier = Modifier,
    diameter: Dp = AperireArcGaugeDefaults.Diameter,
    strokeWidth: Dp = AperireArcGaugeDefaults.StrokeWidth,
    gapWidth: Dp = AperireArcGaugeDefaults.GapWidth,
    totalSweepDeg: Float = AperireArcGaugeDefaults.TotalSweepDeg,
    emptyTrackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    onSliceClick: ((String) -> Unit)? = null,
    onCenterClick: (() -> Unit)? = null,
    centerClickEnabled: Boolean = onCenterClick != null,
    centerContent: @Composable BoxScope.() -> Unit = {},
) {
    val density = LocalDensity.current
    val haptics = AperireHaptics.current

    val targetSweeps = remember(slices, diameter, strokeWidth, gapWidth, totalSweepDeg, density) {
        val diameterPx = with(density) { diameter.toPx() }
        val strokePx = with(density) { strokeWidth.toPx() }
        val gapPx = with(density) { gapWidth.toPx() }
        val (capAngleDeg, gapAngleDeg) = computeArcAngularMetrics(
            sizePx = diameterPx,
            strokePx = strokePx,
            gapPx = gapPx,
        )
        allocateArcGaugeSweeps(
            fractions = slices.map { it.fraction },
            totalSweepDeg = totalSweepDeg,
            capAngleDeg = capAngleDeg,
            gapAngleDeg = gapAngleDeg,
        )
    }

    val animatedSweepStates: List<State<Float>> = slices.mapIndexed { index, slice ->
        key(slice.key) {
            animateFloatAsState(
                targetValue = targetSweeps[index],
                animationSpec = MotionTokens.BouncyInteractiveFloat,
                label = "arc_gauge_sweep_${slice.key}",
            )
        }
    }
    val animatedAlphaStates: List<State<Float>> = slices.map { slice ->
        key(slice.key) {
            animateFloatAsState(
                targetValue = slice.alpha.coerceIn(0f, 1f),
                animationSpec = MotionTokens.SmoothPlacementFloat,
                label = "arc_gauge_alpha_${slice.key}",
            )
        }
    }

    val currentSlices by rememberUpdatedState(slices)
    val currentSweepStates by rememberUpdatedState(animatedSweepStates)
    val currentAlphaStates by rememberUpdatedState(animatedAlphaStates)
    val currentOnSliceClick by rememberUpdatedState(onSliceClick)
    val currentOnCenterClick by rememberUpdatedState(onCenterClick)
    val currentCenterClickEnabled by rememberUpdatedState(centerClickEnabled)
    val currentEmptyTrackColor by rememberUpdatedState(emptyTrackColor)
    val currentHaptics by rememberUpdatedState(haptics)

    val startAngleDeg = AperireArcGaugeDefaults.startAngleDeg(totalSweepDeg)
    val innerDiameter = (diameter - strokeWidth * 2 - AperireArcGaugeDefaults.CenterContentInset)
        .coerceAtLeast(0.dp)
    val canClickCenter = centerClickEnabled && onCenterClick != null

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(diameter),
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(density, strokeWidth, totalSweepDeg) {
                    val strokePx = with(density) { strokeWidth.toPx() }
                    detectTapGestures { offset ->
                        val slicesSnapshot = currentSlices
                        val sweepsSnapshot = currentSweepStates
                        when (
                            val hit = resolveArcGaugeHit(
                                offset = offset,
                                canvasSize = size,
                                strokePx = strokePx,
                                startAngleDeg = startAngleDeg,
                                totalSweepDeg = totalSweepDeg,
                                count = slicesSnapshot.size,
                                sweepAt = { sweepsSnapshot[it].value },
                            )
                        ) {
                            ArcGaugeHit.Center -> {
                                if (currentCenterClickEnabled && currentOnCenterClick != null) {
                                    currentHaptics.click()
                                    currentOnCenterClick?.invoke()
                                }
                            }
                            is ArcGaugeHit.Slice -> {
                                val callback = currentOnSliceClick
                                if (callback != null) {
                                    currentHaptics.click()
                                    callback(slicesSnapshot[hit.index].key)
                                }
                            }
                            null -> Unit
                        }
                    }
                }
                .drawWithCache {
                    val sizePx = size.minDimension
                    val strokePx = strokeWidth.toPx()
                    val gapPx = gapWidth.toPx()
                    val (capAngleDeg, gapAngleDeg) = computeArcAngularMetrics(
                        sizePx = sizePx,
                        strokePx = strokePx,
                        gapPx = gapPx,
                    )
                    val boundaryHalfInset = capAngleDeg + gapAngleDeg / 2f
                    val arcTopLeft = Offset(strokePx / 2f, strokePx / 2f)
                    val arcSize = Size(sizePx - strokePx, sizePx - strokePx)
                    val arcStroke = Stroke(width = strokePx, cap = StrokeCap.Round)

                    onDrawBehind {
                        drawArcGaugeSlices(
                            slices = currentSlices,
                            sweepStates = currentSweepStates,
                            alphaStates = currentAlphaStates,
                            startAngleDeg = startAngleDeg,
                            totalSweepDeg = totalSweepDeg,
                            capAngleDeg = capAngleDeg,
                            boundaryHalfInset = boundaryHalfInset,
                            arcTopLeft = arcTopLeft,
                            arcSize = arcSize,
                            arcStroke = arcStroke,
                            emptyTrackColor = currentEmptyTrackColor,
                        )
                    }
                },
        )

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(innerDiameter)
                .clip(CircleShape)
                .clickable(
                    enabled = canClickCenter,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {
                        haptics.click()
                        onCenterClick?.invoke()
                    },
                ),
            content = centerContent,
        )
    }
}

internal sealed interface ArcGaugeHit {
    data object Center : ArcGaugeHit
    data class Slice(val index: Int) : ArcGaugeHit
}

internal fun computeArcAngularMetrics(
    sizePx: Float,
    strokePx: Float,
    gapPx: Float,
): Pair<Float, Float> {
    val rMid = (sizePx - strokePx) / 2f
    val circumference = (2.0 * PI * rMid).toFloat().coerceAtLeast(1f)
    // StrokeCap.Round 会在两端各外扩半个线宽，需从弧度中扣除防止相邻圆头重叠
    val capAngleDeg = ((strokePx / 2f) / circumference) * 360f
    val gapAngleDeg = (gapPx / circumference) * 360f
    return capAngleDeg to gapAngleDeg
}

/**
 * Water-filling 槽位分配：为每个非零扇区保底分配容纳圆头与间隙所需的最小角度，
 * 将剩余角度按原始占比分给其余扇区，彻底消除极小占比下的圆点重叠。
 */
internal fun allocateArcGaugeSweeps(
    fractions: List<Float>,
    totalSweepDeg: Float,
    capAngleDeg: Float,
    gapAngleDeg: Float,
): List<Float> {
    if (fractions.isEmpty() || totalSweepDeg <= 0f) return List(fractions.size) { 0f }

    val sanitized = FloatArray(fractions.size) { fractions[it].coerceAtLeast(0f) }
    val activeIndices = ArrayList<Int>(fractions.size)
    for (i in sanitized.indices) {
        if (sanitized[i] > AperireArcGaugeDefaults.MinFractionSum) {
            activeIndices.add(i)
        }
    }
    if (activeIndices.isEmpty()) return List(fractions.size) { 0f }
    if (activeIndices.size == 1) {
        val result = MutableList(fractions.size) { 0f }
        result[activeIndices[0]] = totalSweepDeg
        return result
    }

    val boundaryHalfInset = capAngleDeg + gapAngleDeg / 2f
    val firstActive = activeIndices.first()
    val lastActive = activeIndices.last()
    val minSlots = FloatArray(fractions.size)
    var totalMinSlot = 0f
    for (idx in activeIndices) {
        val startInset = if (idx == firstActive) capAngleDeg else boundaryHalfInset
        val endInset = if (idx == lastActive) capAngleDeg else boundaryHalfInset
        val slot = startInset + endInset
        minSlots[idx] = slot
        totalMinSlot += slot
    }

    if (totalMinSlot >= totalSweepDeg) {
        val scale = totalSweepDeg / totalMinSlot
        return List(fractions.size) { i -> minSlots[i] * scale }
    }

    return distributeWaterFillingSweeps(
        sanitizedFractions = sanitized,
        activeIndices = activeIndices,
        minSlots = minSlots,
        totalSweepDeg = totalSweepDeg,
    )
}

private fun distributeWaterFillingSweeps(
    sanitizedFractions: FloatArray,
    activeIndices: List<Int>,
    minSlots: FloatArray,
    totalSweepDeg: Float,
): List<Float> {
    val locked = BooleanArray(sanitizedFractions.size)
    val allocated = FloatArray(sanitizedFractions.size)
    var remainingSweep = totalSweepDeg

    var freeFractionSum = sumFreeFractions(activeIndices, locked, sanitizedFractions)
    var converged = false
    while (!converged && freeFractionSum > AperireArcGaugeDefaults.MinFractionSum) {
        var newlyLocked = false
        for (idx in activeIndices) {
            if (!locked[idx] && (sanitizedFractions[idx] / freeFractionSum) * remainingSweep < minSlots[idx]) {
                locked[idx] = true
                allocated[idx] = minSlots[idx]
                remainingSweep -= minSlots[idx]
                newlyLocked = true
            }
        }
        if (newlyLocked) {
            freeFractionSum = sumFreeFractions(activeIndices, locked, sanitizedFractions)
        } else {
            for (idx in activeIndices) {
                if (!locked[idx]) {
                    allocated[idx] = (sanitizedFractions[idx] / freeFractionSum) * remainingSweep
                }
            }
            converged = true
        }
    }

    return allocated.asList()
}

private fun sumFreeFractions(
    activeIndices: List<Int>,
    locked: BooleanArray,
    sanitizedFractions: FloatArray,
): Float {
    var sum = 0f
    for (idx in activeIndices) {
        if (!locked[idx]) sum += sanitizedFractions[idx]
    }
    return sum
}

private fun sumSweeps(sweepStates: List<State<Float>>): Float {
    var sum = 0f
    for (i in sweepStates.indices) {
        sum += sweepStates[i].value.coerceAtLeast(0f)
    }
    return sum
}

internal fun resolveArcGaugeHit(
    offset: Offset,
    canvasSize: IntSize,
    strokePx: Float,
    startAngleDeg: Float,
    totalSweepDeg: Float,
    count: Int,
    sweepAt: (Int) -> Float,
): ArcGaugeHit? {
    val cx = canvasSize.width / 2f
    val cy = canvasSize.height / 2f
    val dx = offset.x - cx
    val dy = offset.y - cy
    val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
    val outerR = minOf(canvasSize.width, canvasSize.height) / 2f
    val innerR = (outerR - strokePx * AperireArcGaugeDefaults.InnerHitRadiusFactor).coerceAtLeast(0f)

    if (dist < innerR) return ArcGaugeHit.Center
    if (dist > outerR) return null

    var totalSweep = 0f
    for (i in 0 until count) {
        totalSweep += sweepAt(i).coerceAtLeast(0f)
    }
    if (totalSweep <= AperireArcGaugeDefaults.MinVisibleSweepDeg) return null

    var deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
    if (deg < 0f) deg += 360f
    val normalizedStart = ((startAngleDeg % 360f) + 360f) % 360f
    val relDeg = (deg - normalizedStart + 360f) % 360f
    if (relDeg > totalSweepDeg) return null

    val scale = if (totalSweep > totalSweepDeg) totalSweepDeg / totalSweep else 1f
    var acc = 0f
    for (i in 0 until count) {
        val sweep = sweepAt(i).coerceAtLeast(0f) * scale
        if (sweep > AperireArcGaugeDefaults.MinVisibleSweepDeg && relDeg in acc..(acc + sweep)) {
            return ArcGaugeHit.Slice(i)
        }
        acc += sweep
    }
    return null
}

private fun DrawScope.drawArcGaugeSlices(
    slices: List<ArcGaugeSlice>,
    sweepStates: List<State<Float>>,
    alphaStates: List<State<Float>>,
    startAngleDeg: Float,
    totalSweepDeg: Float,
    capAngleDeg: Float,
    boundaryHalfInset: Float,
    arcTopLeft: Offset,
    arcSize: Size,
    arcStroke: Stroke,
    emptyTrackColor: Color,
) {
    val totalSweep = sumSweeps(sweepStates)
    if (totalSweep <= AperireArcGaugeDefaults.MinVisibleSweepDeg) {
        val emptySweep = (totalSweepDeg - capAngleDeg * 2f)
            .coerceAtLeast(AperireArcGaugeDefaults.DotSweepDeg)
        drawArc(
            color = emptyTrackColor,
            startAngle = startAngleDeg + capAngleDeg,
            sweepAngle = emptySweep,
            useCenter = false,
            topLeft = arcTopLeft,
            size = arcSize,
            style = arcStroke,
        )
        return
    }

    val scale = if (totalSweep > totalSweepDeg) totalSweepDeg / totalSweep else 1f
    var visibleCount = 0
    var firstVisibleIndex = -1
    var lastVisibleIndex = -1
    for (i in slices.indices) {
        val rawSweep = sweepStates[i].value.coerceAtLeast(0f) * scale
        if (rawSweep > AperireArcGaugeDefaults.MinVisibleSweepDeg) {
            visibleCount++
            if (firstVisibleIndex < 0) firstVisibleIndex = i
            lastVisibleIndex = i
        }
    }

    var cursorAngle = startAngleDeg
    for (i in slices.indices) {
        val rawSweep = sweepStates[i].value.coerceAtLeast(0f) * scale
        if (rawSweep > AperireArcGaugeDefaults.MinVisibleSweepDeg) {
            val startInset = if (visibleCount > 1 && i != firstVisibleIndex) {
                boundaryHalfInset
            } else {
                capAngleDeg
            }
            val endInset = if (visibleCount > 1 && i != lastVisibleIndex) {
                boundaryHalfInset
            } else {
                capAngleDeg
            }
            val availableSweep = rawSweep - startInset - endInset
            val drawStart: Float
            val drawSweep: Float
            if (availableSweep >= AperireArcGaugeDefaults.DotSweepDeg) {
                drawStart = cursorAngle + startInset
                drawSweep = availableSweep
            } else {
                // 当槽位正好等于 startInset + endInset 时，圆点中心严格落在 cursorAngle + startInset，
                // 保证首末段贴齐起止角且相邻段保留完整 gapWidth
                val dotCenter = cursorAngle + startInset + availableSweep / 2f
                drawStart = dotCenter - AperireArcGaugeDefaults.DotSweepDeg / 2f
                drawSweep = AperireArcGaugeDefaults.DotSweepDeg
            }
            drawArc(
                color = slices[i].color.copy(alpha = alphaStates[i].value),
                startAngle = drawStart,
                sweepAngle = drawSweep,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = arcStroke,
            )
        }
        cursorAngle += rawSweep
    }
}

@Preview(name = "Aperire Arc Gauge Preview", showBackground = true)
@Composable
private fun AperireArcGaugePreview() {
    AperireTheme {
        val scheme = MaterialTheme.colorScheme
        AperireArcGauge(
            slices = listOf(
                ArcGaugeSlice(key = "a", fraction = 0.96f, color = scheme.primary),
                ArcGaugeSlice(key = "b", fraction = 0.02f, color = scheme.tertiary),
                ArcGaugeSlice(key = "c", fraction = 0.01f, color = scheme.secondary),
                ArcGaugeSlice(key = "d", fraction = 0.01f, color = scheme.outline),
            ),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "96%",
                    style = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.Serif),
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                )
                Text(
                    text = "Fiction",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}
