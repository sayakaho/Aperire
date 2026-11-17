package com.dollchestra.aperire.ui.components.stats

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.stats.TrendBarPoint
import com.dollchestra.aperire.ui.components.formatReadingDuration
import com.dollchestra.aperire.ui.designsystem.kit.rememberDateFormatter
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentPair
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

// region 1. UI 入口与交互状态

private val GROW_STAGGER = 18.milliseconds
private const val SPECIES_COUNT = 4

private object StatsTrendingMonthDefaults {
    val TotalCanvasHeight = 232.dp
    val RailTopY = 8.dp
    val RailHeight = 4.dp
    val RailOverhang = 5.dp
    val GlassBottomY = 196.dp
    val SoilBaseThickness = 7.dp
    val LedgeTopGap = 1.dp
    val LedgeHeight = 3.dp
    val DayLabelTopGap = 8.dp
    val MinPlantHeight = 14.dp
    val TopHeadroom = 10.dp
    val PaneMinWidth = 44.dp
    val PaneMaxWidth = 56.dp
    val ScrollStartPad = 16.dp
    val ScrollEndPad = 8.dp
    val EdgeFadeWidth = 18.dp
    val ScrubEdgeAutoScrollZone = 44.dp
    val ScrubEdgeAutoScrollSpeed = 400.dp
    val AxisLabelGap = 6.dp
    val AxisEndPad = 16.dp
    val AxisFallbackWidth = 46.dp
    val FrameCorner = 6.dp
    const val BudThresholdRatio = 0.30f
    const val SelectedScaleExtra = 0.05f
}

private enum class MonthFlowerSpecies {
    DelphiniumSpire,
    ArchingBellflower,
    SculptedIris,
    HydrangeaUmbel,
}

@Composable
internal fun StatsTrendingMonthSection(
    monthTrend: List<TrendBarPoint>,
    periodAccent: ExpressiveAccentPair,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val textMeasurer = rememberTextMeasurer()
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()

    val slotCount = monthTrend.size
    val monthStartKey = monthTrend.firstOrNull()?.labelKey ?: 0L
    val todayEpochDay = remember(monthTrend) {
        monthTrend.firstOrNull { it.isCurrent }?.labelKey ?: Long.MAX_VALUE
    }

    val defaultSelectedIndex = remember(monthStartKey, slotCount) {
        resolveDefaultSlotIndex(
            items = monthTrend,
            isActive = { it.durationMs > 0L },
            isCurrent = { it.isCurrent },
        )
    }
    val selectedIndexState = remember(monthStartKey, slotCount) {
        mutableIntStateOf(defaultSelectedIndex)
    }

    val maxDurationMs = remember(monthTrend) {
        monthTrend.maxOfOrNull { it.durationMs }?.coerceAtLeast(0L) ?: 0L
    }
    val scale = remember(maxDurationMs) { calculateDurationAxisScale(maxDurationMs) }
    val tickLabels = scale.ticksMs.map { formatDurationScaleTick(it) }

    val dateFormatter = rememberDateFormatter("MMMd")
    val dayDates = remember(monthTrend, dateFormatter) {
        monthTrend.map { point ->
            val date = LocalDate.ofEpochDay(point.labelKey)
            date.dayOfMonth.toString() to dateFormatter.format(date)
        }
    }

    val colors = remember(colorScheme, periodAccent) { createConservatoryColors(colorScheme, periodAccent) }
    val tickTextStyle = remember(colors.axisTickText) {
        TextStyle(
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Medium,
            color = colors.axisTickText,
        )
    }
    val tickLayouts = remember(tickLabels, tickTextStyle, textMeasurer) {
        tickLabels.map { textMeasurer.measure(it, tickTextStyle) }
    }
    val axisWidthDp = remember(tickLayouts, density) {
        val maxW = tickLayouts.maxOfOrNull { it.size.width } ?: 0
        with(density) {
            if (maxW > 0) {
                (maxW.toDp() + StatsTrendingMonthDefaults.AxisLabelGap + StatsTrendingMonthDefaults.AxisEndPad)
            } else {
                StatsTrendingMonthDefaults.AxisFallbackWidth
            }
        }
    }

    val dayLabelBaseStyle = MaterialTheme.typography.labelSmall
    val dayNormalStyle = remember(dayLabelBaseStyle) {
        dayLabelBaseStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium)
    }
    val dayBoldStyle = remember(dayLabelBaseStyle) {
        dayLabelBaseStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
    val dayNormalLayouts = remember(dayDates, dayNormalStyle, textMeasurer) {
        dayDates.map { (dayNum, _) -> textMeasurer.measure(dayNum, dayNormalStyle) }
    }
    val dayBoldLayouts = remember(dayDates, dayBoldStyle, textMeasurer) {
        dayDates.map { (dayNum, _) -> textMeasurer.measure(dayNum, dayBoldStyle) }
    }

    val growAnimatables = remember(monthStartKey, slotCount) {
        List(slotCount) { Animatable(0f) }
    }
    LaunchedEffect(monthStartKey, slotCount) {
        val ordered = (0 until slotCount).sortedBy { abs(it - defaultSelectedIndex) }
        ordered.forEachIndexed { rank, idx ->
            launch {
                delay(GROW_STAGGER * rank)
                growAnimatables[idx].animateTo(1f, MotionTokens.BouncyInteractiveFloat)
            }
        }
    }

    val targetRatios = remember(monthTrend, scale.ceilingMs) {
        monthTrend.map { normalizeDurationSqrtRatio(it.durationMs, scale.ceilingMs) }
    }
    val ratioAnimatables = remember(monthStartKey, slotCount) {
        List(slotCount) { idx -> Animatable(targetRatios.getOrElse(idx) { 0f }) }
    }
    LaunchedEffect(targetRatios) {
        ratioAnimatables.forEachIndexed { index, anim ->
            val target = targetRatios.getOrElse(index) { 0f }
            if (anim.targetValue != target) {
                launch { anim.animateTo(target, MotionTokens.SmoothPlacementFloat) }
            }
        }
    }

    val selectionAnimatables = rememberSlotSelectionAnimatables(
        key1 = monthStartKey,
        key2 = Unit,
        slotCount = slotCount,
        selectedIndexState = selectedIndexState,
    )

    val sectionDesc = stringResource(R.string.stats_period_month)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        if (slotCount > 0) {
            val selectedIdx = selectedIndexState.intValue
            val isSelectedActive = (monthTrend.getOrNull(selectedIdx)?.durationMs ?: 0L) > 0L
            StatsTrendingHudPill(
                targetState = selectedIdx,
                isActive = isSelectedActive,
                periodAccent = periodAccent,
                animationLabel = "month_conservatory_hud_anim",
                modifier = Modifier.padding(horizontal = 16.dp),
            ) { idx ->
                val point = monthTrend.getOrNull(idx)
                val dateText = dayDates.getOrNull(idx)?.second ?: ""
                if (point != null) {
                    val isFuture = point.labelKey > todayEpochDay
                    when {
                        point.durationMs > 0L -> HudPillContent(
                            text = stringResource(
                                R.string.stats_month_conservatory_slot,
                                dateText,
                                formatReadingDuration(point.durationMs),
                            ),
                            isActive = true,
                        )
                        isFuture -> HudPillContent(
                            text = stringResource(R.string.stats_month_conservatory_slot_future, dateText),
                            isActive = false,
                            textAlpha = 0.65f,
                        )
                        else -> HudPillContent(
                            text = stringResource(R.string.stats_month_conservatory_slot_empty, dateText),
                            isActive = false,
                        )
                    }
                } else {
                    HudPillContent(text = dateText, isActive = false)
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(StatsTrendingMonthDefaults.TotalCanvasHeight),
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                val viewportWidthPx = with(density) { maxWidth.toPx() }
                val startPadPx = with(density) { StatsTrendingMonthDefaults.ScrollStartPad.toPx() }
                val endPadPx = with(density) { StatsTrendingMonthDefaults.ScrollEndPad.toPx() }

                val paneWidthDp = remember(maxWidth, slotCount) {
                    if (slotCount <= 0) {
                        StatsTrendingMonthDefaults.PaneMinWidth
                    } else {
                        val availableForPanes = maxWidth -
                            StatsTrendingMonthDefaults.ScrollStartPad -
                            StatsTrendingMonthDefaults.ScrollEndPad
                        val fitted = availableForPanes / slotCount
                        fitted.coerceIn(StatsTrendingMonthDefaults.PaneMinWidth, StatsTrendingMonthDefaults.PaneMaxWidth)
                    }
                }
                val paneWidthPx = with(density) { paneWidthDp.toPx() }
                val contentWidthDp = remember(paneWidthDp, slotCount, maxWidth) {
                    if (slotCount <= 0) {
                        maxWidth
                    } else {
                        val computed = StatsTrendingMonthDefaults.ScrollStartPad +
                            paneWidthDp * slotCount +
                            StatsTrendingMonthDefaults.ScrollEndPad
                        maxOf(maxWidth, computed)
                    }
                }
                val contentWidthPx = with(density) { contentWidthDp.roundToPx().toFloat() }
                val isScrollable = contentWidthPx > viewportWidthPx + 4f

                var hasScrolledInitially by remember(monthStartKey, slotCount) { mutableStateOf(false) }
                LaunchedEffect(monthStartKey, slotCount, viewportWidthPx, isScrollable) {
                    if (!hasScrolledInitially && viewportWidthPx > 0f) {
                        if (isScrollable && slotCount > 0) {
                            val maxScroll = snapshotFlow { scrollState.maxValue }.first { it in 1 until Int.MAX_VALUE }
                            val centerX = startPadPx + defaultSelectedIndex * paneWidthPx + paneWidthPx * 0.5f
                            val targetScroll = (centerX - viewportWidthPx * 0.5f)
                                .roundToInt()
                                .coerceIn(0, maxScroll)
                            scrollState.scrollTo(targetScroll)
                        }
                        hasScrolledInitially = true
                    }
                }

                fun resolveSlot(localX: Float): Int {
                    if (slotCount <= 0) return 0
                    return ((localX - startPadPx) / paneWidthPx.coerceAtLeast(1f)).toInt().coerceIn(0, slotCount - 1)
                }

                val edgeMarginPx = with(density) { StatsTrendingMonthDefaults.EdgeFadeWidth.toPx() }
                fun selectSlot(localX: Float, ensureVisible: Boolean) {
                    val slot = resolveSlot(localX)
                    if (slot != selectedIndexState.intValue) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        selectedIndexState.intValue = slot
                    }
                    if (ensureVisible && isScrollable) {
                        val paneLeft = startPadPx + slot * paneWidthPx
                        ensureRangeVisibleInScroll(
                            scrollState = scrollState,
                            rangeLeftPx = paneLeft,
                            rangeRightPx = paneLeft + paneWidthPx,
                            viewportWidthPx = viewportWidthPx,
                            edgeMarginPx = edgeMarginPx,
                            coroutineScope = coroutineScope,
                        )
                    }
                }

                val autoScrollState = rememberHorizontalEdgeAutoScrollState()
                val edgeZonePx = with(density) { StatsTrendingMonthDefaults.ScrubEdgeAutoScrollZone.toPx() }
                val maxEdgeScrollSpeedPx = with(density) { StatsTrendingMonthDefaults.ScrubEdgeAutoScrollSpeed.toPx() }

                HorizontalEdgeAutoScrollEffect(
                    state = autoScrollState,
                    scrollState = scrollState,
                    isScrollable = isScrollable,
                    viewportWidthPx = viewportWidthPx,
                    edgeZonePx = edgeZonePx,
                    maxSpeedPx = maxEdgeScrollSpeedPx,
                ) { contentX, _ ->
                    selectSlot(contentX, ensureVisible = false)
                }

                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .horizontalScrollEdgeFade(
                            scrollState = scrollState,
                            backgroundColor = colorScheme.surfaceContainer,
                            fadeWidth = StatsTrendingMonthDefaults.EdgeFadeWidth,
                        )
                        .horizontalScroll(scrollState, enabled = isScrollable),
                ) {
                    Box(
                        modifier = Modifier
                            .width(contentWidthDp)
                            .fillMaxHeight()
                            .semantics { contentDescription = sectionDesc }
                            .pointerInput(monthStartKey, slotCount, paneWidthPx, isScrollable) {
                                if (slotCount <= 0 || !isScrollable) return@pointerInput
                                detectTapGestures { offset -> selectSlot(offset.x, ensureVisible = true) }
                            }
                            .pointerInput(monthStartKey, slotCount, paneWidthPx, isScrollable, viewportWidthPx) {
                                if (slotCount <= 0 || !isScrollable) return@pointerInput
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { offset ->
                                        autoScrollState.viewportX = (offset.x - scrollState.value).coerceIn(0f, viewportWidthPx)
                                        autoScrollState.isScrubbing = true
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        selectedIndexState.intValue = resolveSlot(offset.x)
                                    },
                                    onDragEnd = { autoScrollState.isScrubbing = false },
                                    onDragCancel = { autoScrollState.isScrubbing = false },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        autoScrollState.viewportX = (change.position.x - scrollState.value).coerceIn(0f, viewportWidthPx)
                                        selectSlot(change.position.x, ensureVisible = false)
                                    },
                                )
                            }
                            .horizontalScrubGesture(
                                key1 = monthStartKey,
                                key2 = Triple(slotCount, paneWidthPx, isScrollable),
                                enabled = slotCount > 0 && !isScrollable,
                                onTap = { x, _ -> selectSlot(x, ensureVisible = false) },
                                onScrubStart = { x, _ -> selectSlot(x, ensureVisible = false) },
                                onScrubMove = { x, _ -> selectSlot(x, ensureVisible = false) },
                                onScrubEnd = { _, _ -> },
                            )
                            .drawWithCache {
                                val cache = buildMonthConservatoryCache(
                                    widthPx = size.width,
                                    density = this.density,
                                    monthTrend = monthTrend,
                                    todayEpochDay = todayEpochDay,
                                    paneWidthPx = paneWidthPx,
                                    startPadPx = startPadPx,
                                    endPadPx = endPadPx,
                                    scale = scale,
                                    colors = colors,
                                )

                                onDrawBehind {
                                    if (size.width <= 0f || size.height <= 0f) return@onDrawBehind
                                    drawMonthConservatory(
                                        cache = cache,
                                        monthTrend = monthTrend,
                                        selectedSlot = selectedIndexState.intValue,
                                        growAnimatables = growAnimatables,
                                        ratioAnimatables = ratioAnimatables,
                                        selectionAnimatables = selectionAnimatables,
                                        dayNormalLayouts = dayNormalLayouts,
                                        dayBoldLayouts = dayBoldLayouts,
                                        colors = colors,
                                    )
                                }
                            },
                    )
                }
            }

            Box(
                modifier = Modifier
                    .width(axisWidthDp)
                    .fillMaxHeight()
                    .drawWithCache {
                        val metrics = createVerticalMetrics(this.density)
                        val axisGapPx = StatsTrendingMonthDefaults.AxisLabelGap.toPx()
                        val dashWidthPx = 4.dp.toPx()

                        onDrawBehind {
                            scale.ticksMs.forEachIndexed { idx, tickMs ->
                                val tickRatio = normalizeDurationSqrtRatio(tickMs, scale.ceilingMs)
                                val tickY = metrics.soilAnchorY - metrics.maxPlantH * tickRatio
                                drawLine(
                                    color = colors.gridLine,
                                    start = Offset(0f, tickY),
                                    end = Offset(dashWidthPx, tickY),
                                    strokeWidth = 1.dp.toPx(),
                                    cap = StrokeCap.Round,
                                )
                                tickLayouts.getOrNull(idx)?.let { layout ->
                                    val maxLabelY = (metrics.glassBottomY - layout.size.height).coerceAtLeast(0f)
                                    val labelY = (tickY - layout.size.height * 0.5f).coerceIn(0f, maxLabelY)
                                    drawText(
                                        textLayoutResult = layout,
                                        topLeft = Offset(axisGapPx, labelY),
                                    )
                                }
                            }
                        }
                    },
            )
        }
    }
}

// endregion

// region 2. 配色与玻璃花橱分层绘制

@Immutable
private data class ConservatoryColors(
    val colorScheme: ColorScheme,
    val botanical: BotanicalPalette,
    val railBody: Color,
    val railHighlight: Color,
    val mullionLine: Color,
    val mullionHighlight: Color,
    val glassTopTint: Color,
    val glassMidTint: Color,
    val glassBottomTint: Color,
    val glassFutureTint: Color,
    val glassSelectedGlow: Color,
    val glassOuterBorder: Color,
    val glassSelectedBorder: Color,
    val glassSheen: Color,
    val ledgeBg: Color,
    val ledgeTop: Color,
    val gridLine: Color,
    val axisTickText: Color,
    val soilDeep: Color,
    val soilMid: Color,
    val soilHighlight: Color,
    val soilTuft: Color,
    val labelInactive: Color,
)

private class MonthConservatoryStrokes(
    val soilHighlight: Stroke,
    val leafVein: Stroke,
    val petalOutline: Stroke,
    val crease: Stroke,
    val outerFrame: Stroke,
    val selectedBay: Stroke,
    val mullion: Stroke,
)

private fun createConservatoryColors(
    colorScheme: ColorScheme,
    periodAccent: ExpressiveAccentPair,
): ConservatoryColors {
    val bg = colorScheme.surfaceContainer
    val accent = periodAccent.onContainer
    val accentSoft = periodAccent.container
    return ConservatoryColors(
        colorScheme = colorScheme,
        botanical = createBotanicalPalette(colorScheme, periodAccent),
        railBody = lerpColor(bg, colorScheme.onSurfaceVariant, 0.42f),
        railHighlight = colorScheme.surfaceBright.copy(alpha = 0.55f),
        mullionLine = colorScheme.outlineVariant.copy(alpha = 0.42f),
        mullionHighlight = colorScheme.surfaceBright.copy(alpha = 0.24f),
        glassTopTint = colorScheme.surfaceBright.copy(alpha = 0.22f),
        glassMidTint = colorScheme.surfaceContainerHigh.copy(alpha = 0.06f),
        glassBottomTint = colorScheme.surfaceContainerHighest.copy(alpha = 0.16f),
        glassFutureTint = colorScheme.surfaceContainerLow.copy(alpha = 0.28f),
        glassSelectedGlow = accentSoft.copy(alpha = 0.20f),
        glassOuterBorder = colorScheme.outlineVariant.copy(alpha = 0.54f),
        glassSelectedBorder = accent.copy(alpha = 0.80f),
        glassSheen = colorScheme.surfaceBright.copy(alpha = 0.14f),
        ledgeBg = colorScheme.surfaceContainerHighest,
        ledgeTop = colorScheme.outlineVariant,
        gridLine = colorScheme.outlineVariant.copy(alpha = 0.34f),
        axisTickText = colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
        soilDeep = lerpColor(bg, colorScheme.onSurfaceVariant, 0.30f),
        soilMid = lerpColor(bg, colorScheme.onSurfaceVariant, 0.44f),
        soilHighlight = colorScheme.onSurface.copy(alpha = 0.16f),
        soilTuft = lerpColor(bg, colorScheme.onSurfaceVariant, 0.34f),
        labelInactive = colorScheme.onSurfaceVariant.copy(alpha = 0.48f),
    )
}

private fun DrawScope.drawMonthConservatory(
    cache: MonthConservatoryCache,
    monthTrend: List<TrendBarPoint>,
    selectedSlot: Int,
    growAnimatables: List<Animatable<Float, *>>,
    ratioAnimatables: List<Animatable<Float, *>>,
    selectionAnimatables: List<Animatable<Float, *>>,
    dayNormalLayouts: List<TextLayoutResult>,
    dayBoldLayouts: List<TextLayoutResult>,
    colors: ConservatoryColors,
) {
    val metrics = cache.metrics
    val strokes = cache.strokes
    val accentColor = colors.botanical.periodAccent.onContainer

    // 1~3. 橱窗内部：背板玻璃、纵轴虚线、连绵花坛土壤与植物剪影统一裁剪至玻璃框内
    clipPath(cache.showcaseGlassPath) {
        drawPath(cache.showcaseGlassPath, brush = cache.glassGradient)
        cache.futureMaskPath?.let { drawPath(it, color = colors.glassFutureTint) }

        for (tickY in cache.tickYs) {
            drawLine(
                color = colors.gridLine,
                start = Offset(cache.frameLeftX, tickY),
                end = Offset(cache.frameRightX, tickY),
                strokeWidth = 1.dp.toPx(),
                pathEffect = cache.dashEffect,
            )
        }

        cache.bays.forEachIndexed { idx, bay ->
            val selW = (selectionAnimatables.getOrNull(idx)?.value ?: 0f).coerceIn(0f, 1f)
            if (selW > 0.02f) {
                drawRect(
                    color = colors.glassSelectedGlow.copy(alpha = colors.glassSelectedGlow.alpha * selW),
                    topLeft = Offset(bay.left, metrics.glassTopY),
                    size = Size(bay.right - bay.left, metrics.glassBottomY - metrics.glassTopY),
                )
            }
        }

        val soilBed = cache.soilBed
        drawPath(soilBed.deepPath, color = colors.soilDeep)
        drawPath(soilBed.midPath, color = colors.soilMid)
        drawPath(soilBed.highlightPath, color = colors.soilHighlight, style = strokes.soilHighlight)
        drawPath(soilBed.tuftsPath, color = colors.soilTuft)

        cache.bays.forEachIndexed { idx, bay ->
            if (idx == selectedSlot) return@forEachIndexed
            val point = monthTrend.getOrNull(idx) ?: return@forEachIndexed
            if (point.labelKey > cache.todayEpochDay) return@forEachIndexed
            val grow = (growAnimatables.getOrNull(idx)?.value ?: 1f).coerceAtLeast(0f)
            val ratio = ratioAnimatables.getOrNull(idx)?.value ?: 0f
            val selW = (selectionAnimatables.getOrNull(idx)?.value ?: 0f).coerceIn(0f, 1f)
            drawBayPlant(bay, cache, point.durationMs > 0L, ratio, grow, selW, colors.botanical)
        }
        if (selectedSlot in cache.bays.indices) {
            val point = monthTrend[selectedSlot]
            if (point.labelKey <= cache.todayEpochDay) {
                val bay = cache.bays[selectedSlot]
                val grow = (growAnimatables.getOrNull(selectedSlot)?.value ?: 1f).coerceAtLeast(0f)
                val ratio = ratioAnimatables.getOrNull(selectedSlot)?.value ?: 0f
                val selW = (selectionAnimatables.getOrNull(selectedSlot)?.value ?: 1f).coerceIn(0f, 1f)
                drawBayPlant(bay, cache, point.durationMs > 0L, ratio, grow, selW, colors.botanical)
            }
        }

        // 4. 前景橱窗玻璃反光斜纹
        drawPath(cache.sheenOverlayPath, color = colors.glassSheen)
    }

    for (i in 1 until cache.bays.size) {
        val mx = cache.bays[i].left
        drawLine(
            color = colors.mullionLine,
            start = Offset(mx, metrics.glassTopY),
            end = Offset(mx, metrics.glassBottomY),
            strokeWidth = strokes.mullion.width,
        )
        drawLine(
            color = colors.mullionHighlight,
            start = Offset(mx + 0.9.dp.toPx(), metrics.glassTopY + 4.dp.toPx()),
            end = Offset(mx + 0.9.dp.toPx(), metrics.glassBottomY - 4.dp.toPx()),
            strokeWidth = 0.6.dp.toPx(),
        )
    }

    drawPath(cache.showcaseGlassPath, color = colors.glassOuterBorder, style = strokes.outerFrame)

    cache.bays.forEachIndexed { idx, bay ->
        val selW = (selectionAnimatables.getOrNull(idx)?.value ?: 0f).coerceIn(0f, 1f)
        if (selW > 0.05f) {
            drawRect(
                color = colors.glassSelectedBorder.copy(alpha = colors.glassSelectedBorder.alpha * selW),
                topLeft = Offset(bay.left, metrics.glassTopY),
                size = Size(bay.right - bay.left, metrics.glassBottomY - metrics.glassTopY),
                style = strokes.selectedBay,
            )
        }
    }

    drawRoundRect(
        color = colors.railBody,
        topLeft = Offset(cache.railLeftX, metrics.railTopY),
        size = Size(cache.railWidth, metrics.railHeight),
        cornerRadius = cache.railCorner,
    )
    drawLine(
        color = colors.railHighlight,
        start = Offset(cache.railLeftX + cache.railCorner.x, metrics.railTopY + 0.7.dp.toPx()),
        end = Offset(cache.railRightX - cache.railCorner.x, metrics.railTopY + 0.7.dp.toPx()),
        strokeWidth = 0.9.dp.toPx(),
        cap = StrokeCap.Round,
    )

    drawRoundRect(
        color = colors.ledgeBg,
        topLeft = Offset(cache.frameLeftX, metrics.ledgeTopY),
        size = Size(cache.frameRightX - cache.frameLeftX, metrics.ledgeHeight),
        cornerRadius = cache.ledgeCorner,
    )
    drawLine(
        color = colors.ledgeTop,
        start = Offset(cache.frameLeftX, metrics.ledgeTopY + 0.5.dp.toPx()),
        end = Offset(cache.frameRightX, metrics.ledgeTopY + 0.5.dp.toPx()),
        strokeWidth = 1.dp.toPx(),
    )

    // 5. 底部日期刻度与今日圆点
    cache.bays.forEachIndexed { idx, bay ->
        val point = monthTrend.getOrNull(idx) ?: return@forEachIndexed
        val isFuture = point.labelKey > cache.todayEpochDay
        val isActive = point.durationMs > 0L
        val selW = (selectionAnimatables.getOrNull(idx)?.value ?: 0f).coerceIn(0f, 1f)
        val isSelected = idx == selectedSlot
        val dayLayout = if (isSelected) dayBoldLayouts.getOrNull(idx) else dayNormalLayouts.getOrNull(idx)
        if (dayLayout != null) {
            val baseColor = when {
                isFuture -> colors.labelInactive.copy(alpha = 0.55f)
                isActive -> colors.colorScheme.onSurface
                else -> colors.labelInactive
            }
            val textColor = lerpColor(baseColor, accentColor, selW)
            drawText(
                textLayoutResult = dayLayout,
                color = textColor,
                topLeft = Offset(bay.centerX - dayLayout.size.width * 0.5f, metrics.dayLabelTopY),
            )
            if (point.isCurrent) {
                drawCircle(
                    color = accentColor,
                    radius = 2.dp.toPx(),
                    center = Offset(bay.centerX, metrics.dayLabelTopY + dayLayout.size.height + 4.dp.toPx()),
                )
            }
        }
    }
}

private fun DrawScope.drawBayPlant(
    bay: CachedWindowBay,
    cache: MonthConservatoryCache,
    isActive: Boolean,
    ratio: Float,
    grow: Float,
    selW: Float,
    colors: BotanicalPalette,
) {
    val g = grow.coerceAtLeast(0f)
    if (g <= 0.01f) return
    val gClamped = g.coerceIn(0f, 1f)
    val plant = bay.plant

    val stemColor = lerpColor(colors.stemUnselected, colors.stemSelected, selW)
    val leafBackColor = lerpColor(colors.leafBackUnselected, colors.leafBackSelected, selW)
    val leafFrontColor = lerpColor(colors.leafFrontUnselected, colors.leafFrontSelected, selW)
    val floretBackColor = lerpColor(colors.floretBackUnselected, colors.floretBackSelected, selW)
    val floretMidColor = lerpColor(colors.floretMidUnselected, colors.floretMidSelected, selW)
    val floretFrontColor = lerpColor(colors.floretFrontUnselected, colors.floretFrontSelected, selW)
    val budColor = lerpColor(colors.budUnselected, colors.budSelected, selW)
    val berryColor = lerpColor(colors.berryUnselected, colors.berrySelected, selW)
    val dewdropColor = lerpColor(colors.dewdropUnselected, colors.dewdropSelected, selW)
    val dewHighlightColor = lerpColor(colors.dewHighlightUnselected, colors.dewHighlightSelected, selW)
    val petalOutlineColor = if (selW > 0.5f) colors.petalOutlineSelected else colors.petalOutlineUnselected
    val showCrease = selW > 0.45f
    val strokes = cache.strokes

    if (isActive && selW > 0.02f) {
        drawCircle(
            brush = plant.auraBrush,
            radius = plant.auraRadius,
            center = plant.auraCenter,
            alpha = selW * gClamped,
        )
    }

    val scaleX: Float
    val scaleY: Float
    if (isActive) {
        val targetPlantH = (cache.metrics.maxPlantH * ratio.coerceIn(0f, 1f)).coerceAtLeast(cache.metrics.minPlantH)
        val heightFactor = targetPlantH / plant.nominalPlantH.coerceAtLeast(1f)
        val selectBoost = 1f + StatsTrendingMonthDefaults.SelectedScaleExtra * selW
        scaleX = (0.72f + 0.28f * g).coerceAtLeast(0.01f) * selectBoost
        scaleY = (heightFactor * g * selectBoost).coerceAtLeast(0.01f)
    } else {
        scaleX = (0.70f + 0.30f * g).coerceAtLeast(0.01f)
        scaleY = g.coerceAtLeast(0.01f)
    }

    scale(scaleX = scaleX, scaleY = scaleY, pivot = plant.soilAnchor) {
        drawPath(plant.backLeavesPath, color = leafBackColor)
        drawPath(plant.stemAndPedicelsPath, color = stemColor)
        drawPath(plant.backPetalsPath, color = floretBackColor)
        drawPath(plant.backPetalsPath, color = petalOutlineColor, style = strokes.petalOutline)

        drawPath(plant.frontLeavesPath, color = leafFrontColor)
        drawPath(plant.leafVeinsPath, color = colors.leafVein, style = strokes.leafVein)

        drawPath(plant.midPetalsPath, color = floretMidColor)
        drawPath(plant.midPetalsPath, color = petalOutlineColor, style = strokes.petalOutline)

        drawPath(plant.frontPetalsPath, color = floretFrontColor)
        drawPath(plant.frontPetalsPath, color = petalOutlineColor, style = strokes.petalOutline)

        drawPath(plant.budsPath, color = budColor)
        drawPath(plant.budsPath, color = petalOutlineColor, style = strokes.petalOutline)

        if (showCrease) {
            drawPath(plant.creasesPath, color = colors.creaseSelected, style = strokes.crease)
        }

        for (b in plant.berries) {
            drawCircle(color = berryColor, radius = b.radius, center = b.pos)
        }

        plant.dew?.let { dew ->
            if (selW > 0.02f) {
                translate(left = dew.center.x, top = dew.center.y) {
                    drawCircle(
                        brush = cache.dewGlowBrush,
                        radius = cache.dewGlowRadius,
                        center = Offset.Zero,
                        alpha = selW * gClamped,
                    )
                }
            }
            drawPath(dew.path, color = dewdropColor)
            drawCircle(
                color = dewHighlightColor.copy(alpha = 0.65f + 0.25f * selW),
                radius = dew.glintRadius,
                center = dew.glintPos,
            )
        }
    }
}

// endregion

// region 3. 连续土层、玻璃橱窗与植物剪影缓存构建

private class MonthVerticalMetrics(
    val railTopY: Float,
    val railHeight: Float,
    val glassTopY: Float,
    val glassBottomY: Float,
    val ledgeTopY: Float,
    val ledgeHeight: Float,
    val dayLabelTopY: Float,
    val soilAnchorY: Float,
    val minPlantH: Float,
    val maxPlantH: Float,
)

private fun createVerticalMetrics(density: Float): MonthVerticalMetrics {
    val railTopY = StatsTrendingMonthDefaults.RailTopY.value * density
    val railHeight = StatsTrendingMonthDefaults.RailHeight.value * density
    val glassTopY = railTopY + railHeight
    val glassBottomY = StatsTrendingMonthDefaults.GlassBottomY.value * density
    val ledgeTopY = glassBottomY + StatsTrendingMonthDefaults.LedgeTopGap.value * density
    val ledgeHeight = StatsTrendingMonthDefaults.LedgeHeight.value * density
    val dayLabelTopY = ledgeTopY + ledgeHeight + StatsTrendingMonthDefaults.DayLabelTopGap.value * density
    val soilAnchorY = glassBottomY - StatsTrendingMonthDefaults.SoilBaseThickness.value * density
    val minPlantH = StatsTrendingMonthDefaults.MinPlantHeight.value * density
    val maxPlantTopY = glassTopY + StatsTrendingMonthDefaults.TopHeadroom.value * density
    val maxPlantH = (soilAnchorY - maxPlantTopY).coerceAtLeast(minPlantH + 12f * density)
    return MonthVerticalMetrics(
        railTopY = railTopY,
        railHeight = railHeight,
        glassTopY = glassTopY,
        glassBottomY = glassBottomY,
        ledgeTopY = ledgeTopY,
        ledgeHeight = ledgeHeight,
        dayLabelTopY = dayLabelTopY,
        soilAnchorY = soilAnchorY,
        minPlantH = minPlantH,
        maxPlantH = maxPlantH,
    )
}

private class SoilTerrainSample(
    val points: List<Offset>,
    val minX: Float,
    val maxX: Float,
) {
    fun sampleYAtX(x: Float): Float {
        if (points.isEmpty()) return 0f
        if (points.size == 1) return points[0].y
        val u = ((x - minX) / (maxX - minX).coerceAtLeast(1f)).coerceIn(0f, 1f)
        val idxF = u * (points.size - 1)
        val idx = idxF.toInt().coerceIn(0, points.size - 2)
        val f = idxF - idx
        return lerpFloat(points[idx].y, points[idx + 1].y, f)
    }
}

private class CachedSoilBed(
    val deepPath: Path,
    val midPath: Path,
    val highlightPath: Path,
    val tuftsPath: Path,
)

private class CachedDayPlant(
    val soilAnchor: Offset,
    val nominalPlantH: Float,
    val auraCenter: Offset,
    val auraRadius: Float,
    val auraBrush: Brush,
    val stemAndPedicelsPath: Path,
    val backLeavesPath: Path,
    val frontLeavesPath: Path,
    val leafVeinsPath: Path,
    val backPetalsPath: Path,
    val midPetalsPath: Path,
    val frontPetalsPath: Path,
    val budsPath: Path,
    val creasesPath: Path,
    val berries: List<BotanicalDot>,
    val dew: DewdropGeometry?,
)

private class CachedWindowBay(
    val left: Float,
    val right: Float,
    val centerX: Float,
    val plant: CachedDayPlant,
)

private class MonthConservatoryCache(
    val metrics: MonthVerticalMetrics,
    val strokes: MonthConservatoryStrokes,
    val todayEpochDay: Long,
    val frameLeftX: Float,
    val frameRightX: Float,
    val railLeftX: Float,
    val railRightX: Float,
    val railWidth: Float,
    val railCorner: CornerRadius,
    val ledgeCorner: CornerRadius,
    val showcaseGlassPath: Path,
    val futureMaskPath: Path?,
    val sheenOverlayPath: Path,
    val soilBed: CachedSoilBed,
    val tickYs: List<Float>,
    val bays: List<CachedWindowBay>,
    val glassGradient: Brush,
    val dashEffect: PathEffect,
    val dewGlowBrush: Brush,
    val dewGlowRadius: Float,
)

private fun buildMonthConservatoryCache(
    widthPx: Float,
    density: Float,
    monthTrend: List<TrendBarPoint>,
    todayEpochDay: Long,
    paneWidthPx: Float,
    startPadPx: Float,
    endPadPx: Float,
    scale: DurationAxisScale,
    colors: ConservatoryColors,
): MonthConservatoryCache {
    val metrics = createVerticalMetrics(density)
    val slotCount = monthTrend.size
    val overhangPx = StatsTrendingMonthDefaults.RailOverhang.value * density
    val frameLeftX = startPadPx
    val frameRightX = if (slotCount > 0) {
        startPadPx + slotCount * paneWidthPx
    } else {
        (widthPx - endPadPx).coerceAtLeast(frameLeftX + 1f)
    }
    val railLeftX = (frameLeftX - overhangPx).coerceAtLeast(2f * density)
    val railRightX = (frameRightX + overhangPx).coerceAtMost(widthPx - 2f * density)
    val frameCorner = CornerRadius(StatsTrendingMonthDefaults.FrameCorner.value * density)

    val showcaseGlassPath = Path().apply {
        addRoundRect(
            RoundRect(
                rect = Rect(frameLeftX, metrics.glassTopY, frameRightX, metrics.glassBottomY),
                topLeft = CornerRadius(2f * density),
                topRight = CornerRadius(2f * density),
                bottomLeft = frameCorner,
                bottomRight = frameCorner,
            ),
        )
    }

    val firstFutureIdx = monthTrend.indexOfFirst { it.labelKey > todayEpochDay }
    val futureMaskPath = if (firstFutureIdx != -1) {
        val fx = frameLeftX + firstFutureIdx * paneWidthPx
        Path().apply {
            addRect(Rect(fx, metrics.glassTopY, frameRightX, metrics.glassBottomY))
        }
    } else {
        null
    }

    val sheenOverlayPath = buildShowcaseSheenPath(
        frameLeftX = frameLeftX,
        frameRightX = frameRightX,
        glassTopY = metrics.glassTopY,
        glassBottomY = metrics.glassBottomY,
        paneWidthPx = paneWidthPx,
        slotCount = slotCount,
        density = density,
    )

    val soilSample = sampleContinuousSoilTerrain(
        frameLeftX = frameLeftX,
        frameRightX = frameRightX,
        paneWidthPx = paneWidthPx,
        monthTrend = monthTrend,
        todayEpochDay = todayEpochDay,
        baseY = metrics.soilAnchorY,
        density = density,
    )
    val soilBed = buildContinuousSoilBed(
        sample = soilSample,
        glassBottomY = metrics.glassBottomY,
        todayEpochDay = todayEpochDay,
        frameLeftX = frameLeftX,
        paneWidthPx = paneWidthPx,
        monthTrend = monthTrend,
        density = density,
    )

    val tickYs = scale.ticksMs.map { tickMs ->
        val r = normalizeDurationSqrtRatio(tickMs, scale.ceilingMs)
        metrics.soilAnchorY - metrics.maxPlantH * r
    }

    val accent = colors.botanical.periodAccent.onContainer
    val bays = monthTrend.mapIndexed { idx, point ->
        val left = startPadPx + idx * paneWidthPx
        val right = left + paneWidthPx
        val centerX = left + paneWidthPx * 0.5f
        val ratio = normalizeDurationSqrtRatio(point.durationMs, scale.ceilingMs)
        val dayOfMonth = LocalDate.ofEpochDay(point.labelKey).dayOfMonth
        val anchorY = soilSample.sampleYAtX(centerX) + 1.5f * density

        val plant = buildDayBotanicalPlant(
            centerX = centerX,
            soilAnchorY = anchorY,
            paneWidthPx = paneWidthPx,
            metrics = metrics,
            density = density,
            dayIndex = idx,
            dayOfMonth = dayOfMonth,
            isActive = point.durationMs > 0L,
            ratio = ratio,
            accentColor = accent,
        )
        CachedWindowBay(left = left, right = right, centerX = centerX, plant = plant)
    }

    val dewGlowRadius = 11f * density
    return MonthConservatoryCache(
        metrics = metrics,
        strokes = MonthConservatoryStrokes(
            soilHighlight = Stroke(width = 0.75f * density, cap = StrokeCap.Round),
            leafVein = Stroke(width = 0.55f * density, cap = StrokeCap.Round),
            petalOutline = Stroke(width = 0.44f * density),
            crease = Stroke(width = 0.42f * density, cap = StrokeCap.Round),
            outerFrame = Stroke(width = 0.95f * density),
            selectedBay = Stroke(width = 1.35f * density),
            mullion = Stroke(width = 0.85f * density),
        ),
        todayEpochDay = todayEpochDay,
        frameLeftX = frameLeftX,
        frameRightX = frameRightX,
        railLeftX = railLeftX,
        railRightX = railRightX,
        railWidth = (railRightX - railLeftX).coerceAtLeast(1f),
        railCorner = CornerRadius(metrics.railHeight * 0.5f),
        ledgeCorner = CornerRadius(metrics.ledgeHeight * 0.5f),
        showcaseGlassPath = showcaseGlassPath,
        futureMaskPath = futureMaskPath,
        sheenOverlayPath = sheenOverlayPath,
        soilBed = soilBed,
        tickYs = tickYs,
        bays = bays,
        glassGradient = Brush.verticalGradient(
            colors = listOf(colors.glassTopTint, colors.glassMidTint, colors.glassBottomTint),
            startY = metrics.glassTopY,
            endY = metrics.glassBottomY,
        ),
        dashEffect = PathEffect.dashPathEffect(floatArrayOf(4f * density, 4f * density)),
        dewGlowBrush = Brush.radialGradient(
            0.0f to accent.copy(alpha = 0.32f),
            0.48f to accent.copy(alpha = 0.10f),
            1.0f to Color.Transparent,
            center = Offset.Zero,
            radius = dewGlowRadius,
        ),
        dewGlowRadius = dewGlowRadius,
    )
}

private fun buildShowcaseSheenPath(
    frameLeftX: Float,
    frameRightX: Float,
    glassTopY: Float,
    glassBottomY: Float,
    paneWidthPx: Float,
    slotCount: Int,
    density: Float,
): Path {
    val path = Path()
    val h = glassBottomY - glassTopY
    val skew = h * 0.24f
    val periodPanes = 3
    var i = 0
    while (i < slotCount.coerceAtLeast(1)) {
        val x0 = frameLeftX + i * paneWidthPx + 8f * density
        if (x0 < frameRightX) {
            val w1 = 6f * density
            path.moveTo(x0, glassTopY)
            path.lineTo(x0 + w1, glassTopY)
            path.lineTo(x0 + w1 - skew, glassBottomY)
            path.lineTo(x0 - skew, glassBottomY)
            path.close()

            val x1 = x0 + 10f * density
            val w2 = 2.2f * density
            path.moveTo(x1, glassTopY)
            path.lineTo(x1 + w2, glassTopY)
            path.lineTo(x1 + w2 - skew, glassBottomY)
            path.lineTo(x1 - skew, glassBottomY)
            path.close()
        }
        i += periodPanes
    }
    return path
}

private fun sampleContinuousSoilTerrain(
    frameLeftX: Float,
    frameRightX: Float,
    paneWidthPx: Float,
    monthTrend: List<TrendBarPoint>,
    todayEpochDay: Long,
    baseY: Float,
    density: Float,
): SoilTerrainSample {
    val totalW = (frameRightX - frameLeftX).coerceAtLeast(1f)
    val stepPx = 6f * density
    val count = (totalW / stepPx).roundToInt().coerceAtLeast(24)
    val pts = ArrayList<Offset>(count + 1)

    for (i in 0..count) {
        val u = i.toFloat() / count
        val x = frameLeftX + u * totalW
        val wave = sin(u * PI.toFloat() * 7.5f + 0.4f) * (1.8f * density) +
            cos(u * PI.toFloat() * 14f - 0.8f) * (0.9f * density)

        var moundBump = 0f
        for (idx in monthTrend.indices) {
            val pt = monthTrend[idx]
            if (pt.labelKey > todayEpochDay) continue
            val cx = frameLeftX + idx * paneWidthPx + paneWidthPx * 0.5f
            val halfSpan = paneWidthPx * 0.55f
            val dist = abs(x - cx)
            if (dist < halfSpan) {
                val q = dist / halfSpan
                val bell = (0.5f * (1f + cos(PI.toFloat() * q))).pow(1.4f)
                val rise = if (pt.durationMs > 0L) (2.6f + pt.normalizedRatio * 2.2f) * density else 1.2f * density
                moundBump += rise * bell
            }
        }
        val y = baseY + wave - moundBump.coerceAtMost(5.5f * density)
        pts.add(Offset(x, y))
    }
    return SoilTerrainSample(pts, frameLeftX, frameRightX)
}

private fun buildContinuousSoilBed(
    sample: SoilTerrainSample,
    glassBottomY: Float,
    todayEpochDay: Long,
    frameLeftX: Float,
    paneWidthPx: Float,
    monthTrend: List<TrendBarPoint>,
    density: Float,
): CachedSoilBed {
    val pts = sample.points
    val deepPath = Path().apply {
        if (pts.isNotEmpty()) {
            moveTo(pts.first().x, glassBottomY)
            for (p in pts) lineTo(p.x, p.y)
            lineTo(pts.last().x, glassBottomY)
            close()
        }
    }

    val midPath = Path().apply {
        if (pts.isNotEmpty()) {
            moveTo(pts.first().x, pts.first().y + 2.8f * density)
            for (p in pts) lineTo(p.x, p.y)
            for (i in pts.indices.reversed()) {
                val p = pts[i]
                val thickness = (2.4f + 0.9f * sin(i * 0.55f)) * density
                lineTo(p.x, (p.y + thickness).coerceAtMost(glassBottomY))
            }
            close()
        }
    }

    val highlightPath = Path().apply {
        pts.forEachIndexed { idx, p ->
            if (idx == 0) moveTo(p.x, p.y + 0.4f * density) else lineTo(p.x, p.y + 0.4f * density)
        }
    }

    val tuftsPath = Path()
    for (idx in monthTrend.indices) {
        val pt = monthTrend[idx]
        if (pt.labelKey > todayEpochDay) continue
        val leftX = frameLeftX + idx * paneWidthPx
        val cx = leftX + paneWidthPx * 0.5f
        for (k in 0..2) {
            val side = if (k == 0) -1f else if (k == 1) 1f else (if (idx % 2 == 0) -0.55f else 0.55f)
            val tx = cx + side * paneWidthPx * (0.28f + botanicalHash01(idx, k * 7 + 3) * 0.14f)
            val ty = sample.sampleYAtX(tx) + 0.8f * density
            val dir = Offset(side * (0.35f + botanicalHash01(idx, k * 11) * 0.35f), -0.92f)
            val len = (3.4f + botanicalHash01(idx, k * 13 + 5) * 3.0f) * density
            appendBladeSilhouette(tuftsPath, Offset(tx, ty), dir, len, 0.72f * density, side * 0.8f * density)
        }
    }

    return CachedSoilBed(deepPath, midPath, highlightPath, tuftsPath)
}

// endregion

// region 4. 高工艺四花型植物剪影构造

private class HydrangeaFloretSpec(
    val relX: Float,
    val relY: Float,
    val scale: Float,
    val depthLayer: Int,
)

private val HYDRANGEA_FLORET_SPECS = arrayOf(
    HydrangeaFloretSpec(-0.56f, -0.26f, 0.74f, 0),
    HydrangeaFloretSpec(0.56f, -0.24f, 0.72f, 0),
    HydrangeaFloretSpec(0.02f, -0.68f, 0.80f, 0),
    HydrangeaFloretSpec(-0.42f, -0.56f, 0.76f, 1),
    HydrangeaFloretSpec(0.42f, -0.54f, 0.76f, 1),
    HydrangeaFloretSpec(-0.66f, 0.14f, 0.72f, 1),
    HydrangeaFloretSpec(0.66f, 0.16f, 0.72f, 1),
    HydrangeaFloretSpec(-0.22f, 0.04f, 0.86f, 2),
    HydrangeaFloretSpec(0.24f, 0.06f, 0.84f, 2),
    HydrangeaFloretSpec(0.0f, -0.26f, 0.90f, 2),
)

private fun buildDayBotanicalPlant(
    centerX: Float,
    soilAnchorY: Float,
    paneWidthPx: Float,
    metrics: MonthVerticalMetrics,
    density: Float,
    dayIndex: Int,
    dayOfMonth: Int,
    isActive: Boolean,
    ratio: Float,
    accentColor: Color,
): CachedDayPlant {
    val stemAndPedicels = Path()
    val backLeaves = Path()
    val frontLeaves = Path()
    val leafVeins = Path()
    val backPetals = Path()
    val midPetals = Path()
    val frontPetals = Path()
    val buds = Path()
    val creases = Path()
    val berries = ArrayList<BotanicalDot>()

    val soilAnchor = Offset(centerX, soilAnchorY)

    if (!isActive) {
        val h = (7.5f + botanicalHash01(dayIndex, 3) * 2.5f) * density
        val tilt = if (dayOfMonth % 2 == 0) 1f else -1f
        appendLanceolateLeaf(
            leafPath = backLeaves,
            veinPath = leafVeins,
            origin = soilAnchor,
            dir = Offset(-0.72f * tilt, -0.76f),
            length = h,
            halfWidth = 1.65f * density,
            bend = -1.2f * tilt * density,
        )
        appendLanceolateLeaf(
            leafPath = frontLeaves,
            veinPath = leafVeins,
            origin = soilAnchor,
            dir = Offset(0.76f * tilt, -0.70f),
            length = h * 0.92f,
            halfWidth = 1.55f * density,
            bend = 1.1f * tilt * density,
        )
        val shootPts = listOf(
            soilAnchor,
            Offset(centerX + tilt * 0.8f * density, soilAnchorY - h * 0.45f),
            Offset(centerX - tilt * 1.1f * density, soilAnchorY - h * 0.82f),
        )
        traceTaperedRibbon(stemAndPedicels, shootPts, listOf(0.85f * density, 0.55f * density, 0.30f * density))
        return CachedDayPlant(
            soilAnchor = soilAnchor,
            nominalPlantH = h,
            auraCenter = Offset(centerX, soilAnchorY - h * 0.5f),
            auraRadius = 12f * density,
            auraBrush = Brush.radialGradient(listOf(Color.Transparent, Color.Transparent)),
            stemAndPedicelsPath = stemAndPedicels,
            backLeavesPath = backLeaves,
            frontLeavesPath = frontLeaves,
            leafVeinsPath = leafVeins,
            backPetalsPath = backPetals,
            midPetalsPath = midPetals,
            frontPetalsPath = frontPetals,
            budsPath = buds,
            creasesPath = creases,
            berries = berries,
            dew = null,
        )
    }

    val nominalH = (metrics.maxPlantH * ratio.coerceIn(0f, 1f)).coerceAtLeast(metrics.minPlantH)
    val halfSafeW = (paneWidthPx * 0.40f).coerceAtMost(17.5f * density)
    val swaySign = if (dayOfMonth % 2 == 0) 1f else -1f

    val auraCenter = Offset(centerX, soilAnchorY - nominalH * 0.62f)
    val auraRadius = maxOf(16f * density, nominalH * 0.42f).coerceAtMost(32f * density)
    val auraBrush = Brush.radialGradient(
        0.0f to accentColor.copy(alpha = 0.14f),
        1.0f to Color.Transparent,
        center = auraCenter,
        radius = auraRadius,
    )

    val dew = if (ratio < StatsTrendingMonthDefaults.BudThresholdRatio) {
        populateYoungShootBud(
            origin = soilAnchor,
            nominalH = nominalH,
            halfSafeW = halfSafeW,
            swaySign = swaySign,
            density = density,
            stemAndPedicels = stemAndPedicels,
            backLeaves = backLeaves,
            frontLeaves = frontLeaves,
            leafVeins = leafVeins,
            buds = buds,
            berries = berries,
        )
    } else {
        val species = MonthFlowerSpecies.entries[((dayOfMonth * 3 + 1) % SPECIES_COUNT)]
        when (species) {
            MonthFlowerSpecies.DelphiniumSpire -> populateDelphiniumSpire(
                origin = soilAnchor,
                nominalH = nominalH,
                halfSafeW = halfSafeW,
                swaySign = swaySign,
                density = density,
                seed = dayIndex * 31 + 7,
                stemAndPedicels = stemAndPedicels,
                backLeaves = backLeaves,
                frontLeaves = frontLeaves,
                leafVeins = leafVeins,
                backPetals = backPetals,
                midPetals = midPetals,
                frontPetals = frontPetals,
                buds = buds,
                creases = creases,
                berries = berries,
            )
            MonthFlowerSpecies.ArchingBellflower -> populateArchingBellflower(
                origin = soilAnchor,
                nominalH = nominalH,
                halfSafeW = halfSafeW,
                swaySign = swaySign,
                density = density,
                stemAndPedicels = stemAndPedicels,
                backLeaves = backLeaves,
                frontLeaves = frontLeaves,
                leafVeins = leafVeins,
                backPetals = backPetals,
                midPetals = midPetals,
                frontPetals = frontPetals,
                buds = buds,
                creases = creases,
                berries = berries,
            )
            MonthFlowerSpecies.SculptedIris -> populateSculptedIris(
                origin = soilAnchor,
                nominalH = nominalH,
                halfSafeW = halfSafeW,
                swaySign = swaySign,
                density = density,
                stemAndPedicels = stemAndPedicels,
                backLeaves = backLeaves,
                frontLeaves = frontLeaves,
                leafVeins = leafVeins,
                backPetals = backPetals,
                midPetals = midPetals,
                frontPetals = frontPetals,
                buds = buds,
                creases = creases,
            )
            MonthFlowerSpecies.HydrangeaUmbel -> populateHydrangeaUmbel(
                origin = soilAnchor,
                nominalH = nominalH,
                halfSafeW = halfSafeW,
                swaySign = swaySign,
                density = density,
                seed = dayIndex * 43 + 13,
                stemAndPedicels = stemAndPedicels,
                backLeaves = backLeaves,
                frontLeaves = frontLeaves,
                leafVeins = leafVeins,
                backPetals = backPetals,
                midPetals = midPetals,
                frontPetals = frontPetals,
                buds = buds,
                creases = creases,
                berries = berries,
            )
        }
    }

    return CachedDayPlant(
        soilAnchor = soilAnchor,
        nominalPlantH = nominalH,
        auraCenter = auraCenter,
        auraRadius = auraRadius,
        auraBrush = auraBrush,
        stemAndPedicelsPath = stemAndPedicels,
        backLeavesPath = backLeaves,
        frontLeavesPath = frontLeaves,
        leafVeinsPath = leafVeins,
        backPetalsPath = backPetals,
        midPetalsPath = midPetals,
        frontPetalsPath = frontPetals,
        budsPath = buds,
        creasesPath = creases,
        berries = berries,
        dew = dew,
    )
}

private fun populateYoungShootBud(
    origin: Offset,
    nominalH: Float,
    halfSafeW: Float,
    swaySign: Float,
    density: Float,
    stemAndPedicels: Path,
    backLeaves: Path,
    frontLeaves: Path,
    leafVeins: Path,
    buds: Path,
    berries: MutableList<BotanicalDot>,
): DewdropGeometry {
    val sway = swaySign * minOf(halfSafeW * 0.25f, 3.2f * density)
    val p0 = origin
    val p1 = Offset(origin.x - sway * 0.45f, origin.y - nominalH * 0.35f)
    val p2 = Offset(origin.x + sway * 0.65f, origin.y - nominalH * 0.72f)
    val budH = minOf(4.8f * density, nominalH * 0.34f)
    val p3 = Offset(origin.x + sway, origin.y - nominalH + budH * 0.92f)
    buildTaperedCubicStem(stemAndPedicels, p0, p1, p2, p3, 1.05f * density, 0.36f * density)

    appendLanceolateLeaf(
        backLeaves, leafVeins, origin,
        Offset(-swaySign * 0.68f, -0.82f),
        minOf(nominalH * 0.54f, halfSafeW * 1.1f), 2.1f * density, -1.6f * swaySign * density,
    )
    appendLanceolateLeaf(
        frontLeaves, leafVeins, evalCubic(p0, p1, p2, p3, 0.25f),
        Offset(swaySign * 0.72f, -0.78f),
        minOf(nominalH * 0.44f, halfSafeW * 0.95f), 1.85f * density, 1.4f * swaySign * density,
    )

    val mainTan = evalCubicTangent(p0, p1, p2, p3, 1f)
    appendBotanicalBud(buds, p3, mainTan, budH, minOf(2.2f * density, budH * 0.48f))
    if (nominalH >= 20f * density) {
        val sidePt = evalCubic(p0, p1, p2, p3, 0.72f)
        val sideDir = Offset(-swaySign * 0.52f, -0.85f).norm()
        val sideReach = minOf(3.2f * density, nominalH * 0.16f)
        stemAndPedicels.moveTo(sidePt.x, sidePt.y)
        val sideTip = sidePt + sideDir * sideReach
        stemAndPedicels.quadraticTo(sidePt.x - swaySign * sideReach * 0.5f, sidePt.y - sideReach * 0.38f, sideTip.x, sideTip.y)
        appendBotanicalBud(buds, sideTip, sideDir, minOf(3.4f * density, nominalH * 0.22f), 1.45f * density)
    }
    berries.add(BotanicalDot(evalCubic(p0, p1, p2, p3, 0.56f) + Offset(swaySign * 2.2f * density, -0.8f * density), 0.70f * density))

    return buildDewdropGeometry(p3 + Offset(swaySign * 1.4f * density, 1.5f * density), Offset(0f, 1f), 1.05f * density, 2.50f)
}

private fun populateDelphiniumSpire(
    origin: Offset,
    nominalH: Float,
    halfSafeW: Float,
    swaySign: Float,
    density: Float,
    seed: Int,
    stemAndPedicels: Path,
    backLeaves: Path,
    frontLeaves: Path,
    leafVeins: Path,
    backPetals: Path,
    midPetals: Path,
    frontPetals: Path,
    buds: Path,
    creases: Path,
    berries: MutableList<BotanicalDot>,
): DewdropGeometry {
    val sway = swaySign * minOf(halfSafeW * 0.24f, 3.8f * density)
    val p0 = origin
    val p1 = Offset(origin.x - sway * 0.42f, origin.y - nominalH * 0.34f)
    val p2 = Offset(origin.x + sway * 0.56f, origin.y - nominalH * 0.68f)
    val p3 = Offset(origin.x + sway * 0.85f, origin.y - nominalH + 2.5f * density)
    buildTaperedCubicStem(stemAndPedicels, p0, p1, p2, p3, 1.25f * density, 0.30f * density)

    appendLanceolateLeaf(
        backLeaves, leafVeins, origin,
        Offset(-swaySign * 0.72f, -0.76f),
        minOf(nominalH * 0.36f, halfSafeW * 1.05f), 2.1f * density, -1.8f * swaySign * density,
    )
    appendLanceolateLeaf(
        frontLeaves, leafVeins, origin,
        Offset(swaySign * 0.70f, -0.74f),
        minOf(nominalH * 0.32f, halfSafeW * 0.98f), 1.95f * density, 1.6f * swaySign * density,
    )
    if (nominalH > 54f * density) {
        val midLeafPt = evalCubic(p0, p1, p2, p3, 0.28f)
        appendLanceolateLeaf(
            frontLeaves, leafVeins, midLeafPt,
            Offset(-swaySign * 0.78f, -0.62f),
            minOf(nominalH * 0.22f, halfSafeW * 0.86f), 1.65f * density, -1.2f * swaySign * density,
        )
    }

    val spikeStartT = 0.38f
    val spikeEndT = 0.98f
    val heightDp = nominalH / density
    val floretCount = ((heightDp * 0.14f).roundToInt()).coerceIn(6, 15)
    val goldenAngle = 2.39996323f
    val baseAzimuth = botanicalHash01(seed, 3) * BOTANICAL_TWO_PI
    val maxReach = minOf(halfSafeW * 0.74f, 8.8f * density)

    for (i in 0 until floretCount) {
        val u = i.toFloat() / (floretCount - 1).coerceAtLeast(1)
        val t = lerpFloat(spikeStartT, spikeEndT, u)
        val pt = evalCubic(p0, p1, p2, p3, t)
        val tan = evalCubicTangent(p0, p1, p2, p3, t)
        val env = 0.28f + 0.72f * (1f - u).coerceAtLeast(0f).pow(0.95f)
        val phi = baseAzimuth + i * goldenAngle
        val rawSide = sin(phi)
        val depth = cos(phi)
        val sign = if (rawSide >= 0f) 1f else -1f
        val side = if (abs(rawSide) < 0.25f) sign * 0.25f else rawSide

        val reach = maxReach * env * (0.44f + 0.24f * (1f - u))
        val attach = Offset(pt.x + side * reach, pt.y - reach * 0.42f)
        stemAndPedicels.moveTo(pt.x, pt.y)
        stemAndPedicels.quadraticTo(pt.x + side * reach * 0.55f, pt.y - 0.5f * density, attach.x, attach.y)

        val isBud = u > 0.74f
        val fLen = (4.6f * env + 1.8f) * density
        val fWid = (2.8f * env + 1.1f) * density
        val dir = Offset(tan.x * 0.75f + side * 0.58f, tan.y * 0.85f).norm()
        val target = when {
            isBud -> buds
            depth < -0.22f -> backPetals
            depth > 0.28f -> frontPetals
            else -> midPetals
        }
        if (isBud) {
            appendBotanicalBud(buds, attach, dir, fLen * 0.88f, fWid * 0.62f)
        } else {
            appendSpurredFloret(
                target = target,
                creaseTarget = if (depth > 0.28f) creases else null,
                attach = attach,
                dir = dir,
                outSign = sign,
                length = fLen,
                width = fWid,
                density = density,
            )
            if (depth > 0.45f && u < 0.55f && botanicalHash01(seed, i, 17) > 0.72f) {
                berries.add(BotanicalDot(attach + Offset(sign * fWid * 0.72f, 1.2f * density), 0.70f * density))
            }
        }
    }

    val lowestAttach = evalCubic(p0, p1, p2, p3, 0.45f) + Offset(swaySign * maxReach * 0.72f, 1.4f * density)
    return buildDewdropGeometry(lowestAttach, Offset(0f, 1f), 1.05f * density, 2.50f)
}

private fun populateArchingBellflower(
    origin: Offset,
    nominalH: Float,
    halfSafeW: Float,
    swaySign: Float,
    density: Float,
    stemAndPedicels: Path,
    backLeaves: Path,
    frontLeaves: Path,
    leafVeins: Path,
    backPetals: Path,
    midPetals: Path,
    frontPetals: Path,
    buds: Path,
    creases: Path,
    berries: MutableList<BotanicalDot>,
): DewdropGeometry {
    val archReach = minOf(halfSafeW * 0.78f, 11.5f * density) * swaySign
    val p0 = origin
    val p1 = Offset(origin.x - archReach * 0.18f, origin.y - nominalH * 0.68f)
    val p2 = Offset(origin.x + archReach * 0.36f, origin.y - nominalH * 1.32f)
    val p3 = Offset(origin.x + archReach, origin.y - nominalH * 0.96f)
    buildTaperedCubicStem(stemAndPedicels, p0, p1, p2, p3, 1.20f * density, 0.28f * density)

    appendLanceolateLeaf(
        backLeaves, leafVeins, origin,
        Offset(-swaySign * 0.38f, -0.92f),
        minOf(nominalH * 0.62f, halfSafeW * 1.45f), 2.75f * density, -2.5f * swaySign * density,
    )
    appendLanceolateLeaf(
        frontLeaves, leafVeins, origin,
        Offset(swaySign * 0.24f, -0.96f),
        minOf(nominalH * 0.48f, halfSafeW * 1.25f), 2.35f * density, 2.0f * swaySign * density,
    )

    val bellCount = ((nominalH / density) * 0.08f).roundToInt().coerceIn(3, 6)
    var tipDewAnchor = p3
    for (i in 0 until bellCount) {
        val u = i.toFloat() / (bellCount - 1).coerceAtLeast(1)
        val t = lerpFloat(0.46f, 0.96f, u)
        val stemPt = evalCubic(p0, p1, p2, p3, t)
        val scaleEnv = 1.0f - 0.48f * u
        val bellLen = (5.4f * scaleEnv + 2.0f) * density
        val bellW = (3.6f * scaleEnv + 1.2f) * density
        val pedicelDrop = (2.6f * scaleEnv + 1.0f) * density
        val hookCtrl = Offset(stemPt.x + swaySign * pedicelDrop * 0.5f, stemPt.y + pedicelDrop * 0.15f)
        val bellTop = Offset(stemPt.x + swaySign * pedicelDrop * 0.35f, stemPt.y + pedicelDrop)

        stemAndPedicels.moveTo(stemPt.x, stemPt.y)
        stemAndPedicels.quadraticTo(hookCtrl.x, hookCtrl.y, bellTop.x, bellTop.y)

        if (u > 0.78f) {
            appendBotanicalBud(buds, bellTop, Offset(swaySign * 0.15f, 1f), bellLen * 0.92f, bellW * 0.62f)
            tipDewAnchor = bellTop + Offset(0f, bellLen * 0.85f)
        } else {
            val layerTarget = when (i % 3) {
                0 -> frontPetals
                1 -> midPetals
                else -> backPetals
            }
            appendNoddingBellSilhouette(
                calyxTarget = backLeaves,
                interiorTarget = backPetals,
                bellTarget = layerTarget,
                creaseTarget = if (i % 3 == 0) creases else null,
                top = bellTop,
                tiltSign = swaySign,
                bellW = bellW,
                bellH = bellLen,
            )
            if (i == 0) {
                berries.add(BotanicalDot(bellTop + Offset(0f, bellLen * 0.92f), 0.85f * density))
            }
        }
    }
    return buildDewdropGeometry(tipDewAnchor, Offset(0f, 1f), 1.05f * density, 2.50f)
}

private fun populateSculptedIris(
    origin: Offset,
    nominalH: Float,
    halfSafeW: Float,
    swaySign: Float,
    density: Float,
    stemAndPedicels: Path,
    backLeaves: Path,
    frontLeaves: Path,
    leafVeins: Path,
    backPetals: Path,
    midPetals: Path,
    frontPetals: Path,
    buds: Path,
    creases: Path,
): DewdropGeometry {
    val sway = swaySign * minOf(halfSafeW * 0.18f, 2.5f * density)
    val crownH = minOf(nominalH * 0.28f, 16.5f * density).coerceAtLeast(10f * density)
    val crownCenterY = origin.y - nominalH + crownH * 0.56f

    val p0 = origin
    val p1 = Offset(origin.x - sway * 0.35f, lerpFloat(origin.y, crownCenterY, 0.35f))
    val p2 = Offset(origin.x + sway * 0.50f, lerpFloat(origin.y, crownCenterY, 0.72f))
    val p3 = Offset(origin.x + sway, crownCenterY)
    buildTaperedCubicStem(stemAndPedicels, p0, p1, p2, p3, 1.35f * density, 0.55f * density)

    val leafFanH = nominalH * 0.58f
    appendLanceolateLeaf(
        backLeaves, leafVeins, origin,
        Offset(-swaySign * 0.30f, -0.95f),
        minOf(leafFanH * 0.96f, halfSafeW * 1.55f), 2.35f * density, -2.0f * swaySign * density,
    )
    appendLanceolateLeaf(
        backLeaves, leafVeins, origin,
        Offset(swaySign * 0.34f, -0.94f),
        minOf(leafFanH * 0.86f, halfSafeW * 1.45f), 2.20f * density, 1.8f * swaySign * density,
    )
    appendLanceolateLeaf(
        frontLeaves, leafVeins, origin,
        Offset(-swaySign * 0.54f, -0.84f),
        minOf(leafFanH * 0.66f, halfSafeW * 1.25f), 1.95f * density, -2.2f * swaySign * density,
    )

    if (nominalH > 52f * density) {
        val budBase = evalCubic(p0, p1, p2, p3, 0.62f)
        val bDir = Offset(-swaySign * 0.42f, -0.90f).norm()
        val bTip = budBase + bDir * (4.8f * density)
        stemAndPedicels.moveTo(budBase.x, budBase.y)
        stemAndPedicels.quadraticTo(budBase.x - swaySign * 1.6f * density, budBase.y - 1.5f * density, bTip.x, bTip.y)
        appendBotanicalBud(buds, bTip, bDir, 5.2f * density, 2.0f * density)
    }

    val w = minOf(halfSafeW * 0.82f, crownH * 0.72f)
    val h = crownH * 0.56f

    appendIrisStandard(backPetals, p3, Offset(0f, -1f), h * 1.05f, w * 0.42f)
    appendIrisStandard(midPetals, p3 + Offset(-w * 0.14f, 0f), Offset(-0.42f, -0.91f), h * 0.88f, w * 0.38f)
    appendIrisStandard(midPetals, p3 + Offset(w * 0.14f, 0f), Offset(0.42f, -0.91f), h * 0.88f, w * 0.38f)

    appendIrisFall(frontPetals, creases, p3, Offset(-0.78f, 0.62f), w * 0.96f, h * 0.68f, -1f)
    appendIrisFall(frontPetals, creases, p3, Offset(0.78f, 0.62f), w * 0.96f, h * 0.68f, 1f)
    appendIrisFall(frontPetals, creases, p3 + Offset(0f, 1f * density), Offset(0f, 1f), h * 0.92f, w * 0.48f, swaySign)

    appendBotanicalBud(
        backLeaves,
        p3 + Offset(-swaySign * 1.2f * density, 2.2f * density),
        Offset(-swaySign * 0.35f, -0.94f),
        h * 0.52f,
        w * 0.24f,
    )

    val dewSpot = p3 + Offset(-w * 0.62f, h * 0.56f)
    return buildDewdropGeometry(dewSpot, Offset(0f, 1f), 1.05f * density, 2.50f)
}

private fun populateHydrangeaUmbel(
    origin: Offset,
    nominalH: Float,
    halfSafeW: Float,
    swaySign: Float,
    density: Float,
    seed: Int,
    stemAndPedicels: Path,
    backLeaves: Path,
    frontLeaves: Path,
    leafVeins: Path,
    backPetals: Path,
    midPetals: Path,
    frontPetals: Path,
    buds: Path,
    creases: Path,
    berries: MutableList<BotanicalDot>,
): DewdropGeometry {
    val sway = swaySign * minOf(halfSafeW * 0.18f, 2.4f * density)
    val domeR = minOf(halfSafeW * 0.78f, 11.2f * density)
    val domeCenter = Offset(origin.x + sway, origin.y - nominalH + domeR * 0.85f)

    val forkPoint = Offset(origin.x + sway * 0.6f, domeCenter.y + domeR * 0.92f)
    val p1 = Offset(origin.x - sway * 0.4f, lerpFloat(origin.y, forkPoint.y, 0.35f))
    val p2 = Offset(origin.x + sway * 0.45f, lerpFloat(origin.y, forkPoint.y, 0.72f))
    buildTaperedCubicStem(stemAndPedicels, origin, p1, p2, forkPoint, 1.30f * density, 0.62f * density)

    val leafBase = evalCubic(origin, p1, p2, forkPoint, 0.48f)
    appendLanceolateLeaf(
        backLeaves, leafVeins, leafBase,
        Offset(-0.85f, -0.52f),
        minOf(halfSafeW * 1.15f, 11.5f * density), 3.1f * density, -1.6f * density,
    )
    appendLanceolateLeaf(
        frontLeaves, leafVeins, leafBase,
        Offset(0.85f, -0.48f),
        minOf(halfSafeW * 1.10f, 11.0f * density), 2.9f * density, 1.5f * density,
    )

    val subBranches = arrayOf(
        domeCenter + Offset(-domeR * 0.48f, -domeR * 0.10f),
        domeCenter + Offset(0f, -domeR * 0.32f),
        domeCenter + Offset(domeR * 0.48f, -domeR * 0.08f),
    )
    for (sub in subBranches) {
        stemAndPedicels.moveTo(forkPoint.x, forkPoint.y)
        stemAndPedicels.quadraticTo((forkPoint.x + sub.x) * 0.5f, forkPoint.y - domeR * 0.35f, sub.x, sub.y)
    }

    HYDRANGEA_FLORET_SPECS.forEachIndexed { i, spec ->
        val fx = domeCenter.x + spec.relX * domeR + (botanicalHash01(seed, i, 3) - 0.5f) * 1.2f * density
        val fy = domeCenter.y + spec.relY * domeR + (botanicalHash01(seed, i, 7) - 0.5f) * 1.2f * density
        val floretR = (2.65f + (domeR / (11.2f * density)) * 1.15f) * spec.scale * density
        val rot = botanicalHash01(seed, i, 11) * BOTANICAL_HALF_PI
        val target = when (spec.depthLayer) {
            0 -> backPetals
            1 -> midPetals
            else -> frontPetals
        }
        appendAsymmetricFourPetalFloret(
            target = target,
            creaseTarget = if (spec.depthLayer == 2) creases else null,
            center = Offset(fx, fy),
            radius = floretR,
            angleOffset = rot,
        )
        if (spec.depthLayer == 2) {
            berries.add(BotanicalDot(Offset(fx, fy), 0.58f * density))
        }
    }

    appendBotanicalBud(buds, domeCenter + Offset(-domeR * 0.82f, -0.10f * domeR), Offset(-0.75f, -0.66f), 2.8f * density, 1.4f * density)
    appendBotanicalBud(buds, domeCenter + Offset(domeR * 0.80f, -0.14f * domeR), Offset(0.75f, -0.66f), 2.7f * density, 1.35f * density)

    return buildDewdropGeometry(domeCenter + Offset(swaySign * domeR * 0.55f, domeR * 0.36f), Offset(0f, 1f), 1.0f * density, 2.50f)
}

private fun appendSpurredFloret(
    target: Path,
    creaseTarget: Path?,
    attach: Offset,
    dir: Offset,
    outSign: Float,
    length: Float,
    width: Float,
    density: Float,
) {
    val d = dir.norm()
    val n = d.perp() * outSign
    val tip = attach + d * length
    val upperWing = attach + d * (length * 0.48f) + n * (width * 0.58f)
    val lowerWing = attach + d * (length * 0.44f) - n * (width * 0.46f)
    target.moveTo(attach.x, attach.y)
    target.cubicTo(
        attach.x + d.x * length * 0.18f + n.x * width * 0.46f,
        attach.y + d.y * length * 0.18f + n.y * width * 0.46f,
        upperWing.x - d.x * length * 0.14f,
        upperWing.y - d.y * length * 0.14f,
        upperWing.x,
        upperWing.y,
    )
    target.cubicTo(
        upperWing.x + d.x * length * 0.24f,
        upperWing.y + d.y * length * 0.24f,
        tip.x + n.x * width * 0.24f,
        tip.y + n.y * width * 0.24f,
        tip.x,
        tip.y,
    )
    target.cubicTo(
        tip.x - n.x * width * 0.22f,
        tip.y - n.y * width * 0.22f,
        lowerWing.x + d.x * length * 0.22f,
        lowerWing.y + d.y * length * 0.22f,
        lowerWing.x,
        lowerWing.y,
    )
    target.cubicTo(
        lowerWing.x - d.x * length * 0.14f,
        lowerWing.y - d.y * length * 0.14f,
        attach.x + d.x * length * 0.18f - n.x * width * 0.36f,
        attach.y + d.y * length * 0.18f - n.y * width * 0.36f,
        attach.x,
        attach.y,
    )
    target.close()

    if (creaseTarget != null && width > 2.2f * density) {
        val c0 = attach + d * (length * 0.18f)
        val c1 = attach + d * (length * 0.72f) + n * (width * 0.12f)
        creaseTarget.moveTo(c0.x, c0.y)
        creaseTarget.quadraticTo(
            attach.x + d.x * length * 0.46f + n.x * width * 0.18f,
            attach.y + d.y * length * 0.46f + n.y * width * 0.18f,
            c1.x,
            c1.y,
        )
    }
}

private fun appendNoddingBellSilhouette(
    calyxTarget: Path,
    interiorTarget: Path,
    bellTarget: Path,
    creaseTarget: Path?,
    top: Offset,
    tiltSign: Float,
    bellW: Float,
    bellH: Float,
) {
    val shift = tiltSign * bellW * 0.18f
    val leftSkirt = Offset(top.x + shift - bellW, top.y + bellH)
    val midSkirt = Offset(top.x + shift, top.y + bellH * 1.14f)
    val rightSkirt = Offset(top.x + shift + bellW, top.y + bellH)

    interiorTarget.moveTo(leftSkirt.x + bellW * 0.22f, leftSkirt.y - bellH * 0.08f)
    interiorTarget.quadraticTo(top.x + shift, top.y + bellH * 0.72f, rightSkirt.x - bellW * 0.22f, rightSkirt.y - bellH * 0.08f)
    interiorTarget.quadraticTo(top.x + shift, top.y + bellH * 1.04f, leftSkirt.x + bellW * 0.22f, leftSkirt.y - bellH * 0.08f)
    interiorTarget.close()

    bellTarget.moveTo(top.x, top.y)
    bellTarget.cubicTo(
        top.x - bellW * 0.65f,
        top.y + bellH * 0.14f,
        leftSkirt.x + bellW * 0.08f,
        leftSkirt.y - bellH * 0.30f,
        leftSkirt.x,
        leftSkirt.y,
    )
    bellTarget.quadraticTo(top.x + shift - bellW * 0.42f, top.y + bellH * 1.06f, midSkirt.x, midSkirt.y)
    bellTarget.quadraticTo(top.x + shift + bellW * 0.42f, top.y + bellH * 1.06f, rightSkirt.x, rightSkirt.y)
    bellTarget.cubicTo(
        rightSkirt.x - bellW * 0.08f,
        rightSkirt.y - bellH * 0.30f,
        top.x + bellW * 0.65f,
        top.y + bellH * 0.14f,
        top.x,
        top.y,
    )
    bellTarget.close()

    calyxTarget.moveTo(top.x - bellW * 0.36f, top.y + bellH * 0.18f)
    calyxTarget.quadraticTo(top.x, top.y - bellH * 0.10f, top.x + bellW * 0.36f, top.y + bellH * 0.18f)
    calyxTarget.quadraticTo(top.x, top.y + bellH * 0.06f, top.x - bellW * 0.36f, top.y + bellH * 0.18f)
    calyxTarget.close()

    if (creaseTarget != null) {
        creaseTarget.moveTo(top.x, top.y + bellH * 0.18f)
        creaseTarget.quadraticTo(top.x + shift * 0.5f, top.y + bellH * 0.58f, midSkirt.x, midSkirt.y - bellH * 0.14f)
    }
}

private fun appendIrisStandard(
    target: Path,
    base: Offset,
    dir: Offset,
    length: Float,
    halfWidth: Float,
) {
    val d = dir.norm()
    val n = d.perp()
    val tip = base + d * length
    val left = base + d * (length * 0.56f) + n * halfWidth
    val right = base + d * (length * 0.56f) - n * halfWidth
    target.moveTo(base.x, base.y)
    target.cubicTo(
        base.x + d.x * length * 0.20f + n.x * halfWidth * 0.72f,
        base.y + d.y * length * 0.20f + n.y * halfWidth * 0.72f,
        left.x - d.x * length * 0.12f,
        left.y - d.y * length * 0.12f,
        left.x,
        left.y,
    )
    target.cubicTo(
        left.x + d.x * length * 0.25f,
        left.y + d.y * length * 0.25f,
        tip.x + n.x * halfWidth * 0.35f,
        tip.y + n.y * halfWidth * 0.35f,
        tip.x,
        tip.y,
    )
    target.cubicTo(
        tip.x - n.x * halfWidth * 0.35f,
        tip.y - n.y * halfWidth * 0.35f,
        right.x + d.x * length * 0.25f,
        right.y + d.y * length * 0.25f,
        right.x,
        right.y,
    )
    target.cubicTo(
        right.x - d.x * length * 0.12f,
        right.y - d.y * length * 0.12f,
        base.x + d.x * length * 0.20f - n.x * halfWidth * 0.72f,
        base.y + d.y * length * 0.20f - n.y * halfWidth * 0.72f,
        base.x,
        base.y,
    )
    target.close()
}

private fun appendIrisFall(
    target: Path,
    creaseTarget: Path,
    base: Offset,
    dir: Offset,
    length: Float,
    halfWidth: Float,
    curlSign: Float,
) {
    val d = dir.norm()
    val n = d.perp()
    val tip = base + d * length + n * (curlSign * halfWidth * 0.18f)
    val outer = base + d * (length * 0.52f) + n * (halfWidth * 0.96f)
    val inner = base + d * (length * 0.52f) - n * (halfWidth * 0.96f)

    target.moveTo(base.x, base.y)
    target.cubicTo(
        base.x + d.x * length * 0.18f + n.x * halfWidth * 0.65f,
        base.y + d.y * length * 0.18f + n.y * halfWidth * 0.65f,
        outer.x - d.x * length * 0.16f,
        outer.y - d.y * length * 0.16f,
        outer.x,
        outer.y,
    )
    target.cubicTo(
        outer.x + d.x * length * 0.28f,
        outer.y + d.y * length * 0.28f,
        tip.x + n.x * halfWidth * 0.45f,
        tip.y + n.y * halfWidth * 0.45f,
        tip.x,
        tip.y,
    )
    target.cubicTo(
        tip.x - n.x * halfWidth * 0.45f,
        tip.y - n.y * halfWidth * 0.45f,
        inner.x + d.x * length * 0.28f,
        inner.y + d.y * length * 0.28f,
        inner.x,
        inner.y,
    )
    target.cubicTo(
        inner.x - d.x * length * 0.16f,
        inner.y - d.y * length * 0.16f,
        base.x + d.x * length * 0.18f - n.x * halfWidth * 0.65f,
        base.y + d.y * length * 0.18f - n.y * halfWidth * 0.65f,
        base.x,
        base.y,
    )
    target.close()

    val c0 = base + d * (length * 0.18f)
    val c1 = base + d * (length * 0.78f)
    creaseTarget.moveTo(c0.x, c0.y)
    creaseTarget.quadraticTo(
        base.x + d.x * length * 0.48f + n.x * (curlSign * halfWidth * 0.16f),
        base.y + d.y * length * 0.48f + n.y * (curlSign * halfWidth * 0.16f),
        c1.x,
        c1.y,
    )
}

private fun appendAsymmetricFourPetalFloret(
    target: Path,
    creaseTarget: Path?,
    center: Offset,
    radius: Float,
    angleOffset: Float,
) {
    val petalCount = 4
    for (k in 0 until petalCount) {
        val theta = angleOffset + k * BOTANICAL_HALF_PI
        val d = Offset(cos(theta), sin(theta))
        val n = d.perp()
        val pLen = radius * (if (k % 2 == 0) 1.0f else 0.88f)
        val pW = radius * 0.52f
        val p0 = center + d * (radius * 0.12f)
        val tip = center + d * pLen
        target.moveTo(p0.x, p0.y)
        target.cubicTo(
            p0.x + d.x * pLen * 0.34f + n.x * pW,
            p0.y + d.y * pLen * 0.34f + n.y * pW,
            tip.x - d.x * pLen * 0.12f + n.x * pW * 0.82f,
            tip.y - d.y * pLen * 0.12f + n.y * pW * 0.82f,
            tip.x,
            tip.y,
        )
        target.cubicTo(
            tip.x - d.x * pLen * 0.12f - n.x * pW * 0.82f,
            tip.y - d.y * pLen * 0.12f - n.y * pW * 0.82f,
            p0.x + d.x * pLen * 0.34f - n.x * pW,
            p0.y + d.y * pLen * 0.34f - n.y * pW,
            p0.x,
            p0.y,
        )
        target.close()

        if (creaseTarget != null && k == 0) {
            val c1 = center + d * (pLen * 0.68f)
            creaseTarget.moveTo(p0.x, p0.y)
            creaseTarget.lineTo(c1.x, c1.y)
        }
    }
}

private fun appendBladeSilhouette(
    path: Path,
    origin: Offset,
    dir: Offset,
    length: Float,
    halfWidth: Float,
    bend: Float,
) {
    val d = dir.norm()
    val n = d.perp()
    val tip = origin + d * length + n * bend
    val mid = origin + d * (length * 0.45f) + n * (bend * 0.45f)
    path.moveTo(origin.x + n.x * halfWidth, origin.y + n.y * halfWidth)
    path.quadraticTo(mid.x + n.x * halfWidth * 0.5f, mid.y + n.y * halfWidth * 0.5f, tip.x, tip.y)
    path.quadraticTo(mid.x - n.x * halfWidth * 0.5f, mid.y - n.y * halfWidth * 0.5f, origin.x - n.x * halfWidth, origin.y - n.y * halfWidth)
    path.close()
}

// endregion
