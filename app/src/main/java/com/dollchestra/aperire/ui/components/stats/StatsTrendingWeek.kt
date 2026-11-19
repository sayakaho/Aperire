package com.dollchestra.aperire.ui.components.stats

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.stats.TrendBarPoint
import com.dollchestra.aperire.ui.components.formatReadingDuration
import com.dollchestra.aperire.ui.designsystem.theme.currentJavaLocale
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentPair
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import java.time.LocalDate
import java.time.format.TextStyle as JavaTextStyle
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SELECTED_SCALE_EXTRA = 0.04f
private const val BINDING_LINE_WIDTH_RATIO = 0.85f
private const val PEAK_RELATIVE_THRESHOLD = 0.85f
private const val MID_RELATIVE_THRESHOLD = 0.40f
private val GROW_STAGGER = 24.milliseconds

private object StatsTrendingWeekDefaults {
    val ShelfHeight = 148.dp
    val TotalCanvasHeight = 172.dp
    val MinBookHeight = 12.dp
    val MaxBookHeight = 138.dp
    val BookGap = 8.dp
    val BooksHorizontalPad = 4.dp
    val AxisLabelGap = 8.dp
    val AxisFallbackWidth = 36.dp
    val SelectedLiftY = 8.dp
    val TopCornerRadius = 5.dp
    val BottomCornerRadius = 2.dp
    val BindingLineHeight = 1.5.dp
    val BindingLineVerticalInset = 5.dp
    val LedgeHeight = 3.dp
    val LedgeTopGap = 1.dp
    val DayLabelTopGap = 9.dp
}

@Composable
internal fun StatsTrendingWeekSection(
    weekTrend: List<TrendBarPoint>,
    anchorEpochDay: Long,
    periodAccent: ExpressiveAccentPair,
    hudState: MutableState<HudPillContent?>,
    textMeasurer: TextMeasurer = rememberTextMeasurer(),
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current

    val slotCount = weekTrend.size
    val weekStartKey = weekTrend.firstOrNull()?.labelKey ?: 0L

    val defaultSelectedIndex = remember(weekStartKey, slotCount) {
        resolveDefaultSlotIndex(
            items = weekTrend,
            isActive = { it.durationMs > 0L },
            isCurrent = { it.isCurrent },
        )
    }
    val selectedIndexState = remember(weekStartKey, slotCount) {
        mutableIntStateOf(defaultSelectedIndex)
    }

    val maxDurationMs = remember(weekTrend) {
        weekTrend.maxOfOrNull { it.durationMs }?.coerceAtLeast(0L) ?: 0L
    }
    val scale = remember(maxDurationMs) { calculateDurationAxisScale(maxDurationMs) }
    val tickLabels = scale.ticksMs.map { formatDurationScaleTick(it) }

    val locale = currentJavaLocale
    val (dayNarrowNames, dayShortNames) = remember(weekTrend, locale) {
        val narrow = ArrayList<String>(weekTrend.size)
        val short = ArrayList<String>(weekTrend.size)
        for (point in weekTrend) {
            val dow = LocalDate.ofEpochDay(point.labelKey).dayOfWeek
            narrow.add(dow.getDisplayName(JavaTextStyle.NARROW, locale))
            short.add(dow.getDisplayName(JavaTextStyle.SHORT, locale))
        }
        narrow to short
    }

    val tickTextStyle = remember(colorScheme) {
        TextStyle(
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Medium,
            color = colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
        )
    }
    val tickLayouts = remember(tickLabels, tickTextStyle, textMeasurer) {
        tickLabels.map { textMeasurer.measure(it, tickTextStyle) }
    }
    val axisWidthPx = remember(tickLayouts, density) {
        val maxW = tickLayouts.maxOfOrNull { it.size.width } ?: 0
        with(density) {
            if (maxW > 0) maxW + StatsTrendingWeekDefaults.AxisLabelGap.toPx()
            else StatsTrendingWeekDefaults.AxisFallbackWidth.toPx()
        }
    }

    val dayLabelBaseStyle = MaterialTheme.typography.labelSmall
    val dayNormalStyle = remember(dayLabelBaseStyle) {
        dayLabelBaseStyle.copy(fontWeight = FontWeight.Medium)
    }
    val dayBoldStyle = remember(dayLabelBaseStyle) {
        dayLabelBaseStyle.copy(fontWeight = FontWeight.Bold)
    }
    val dayNormalLayouts = remember(dayNarrowNames, dayNormalStyle, textMeasurer) {
        dayNarrowNames.map { textMeasurer.measure(it, dayNormalStyle) }
    }
    val dayBoldLayouts = remember(dayNarrowNames, dayBoldStyle, textMeasurer) {
        dayNarrowNames.map { textMeasurer.measure(it, dayBoldStyle) }
    }

    // 仅在首次进入或切换周范围时播放级联生长，避免实时增量刷新导致书脊归零闪烁
    val growAnimatables = remember(weekStartKey, slotCount) {
        List(slotCount) { Animatable(0f) }
    }
    LaunchedEffect(weekStartKey, slotCount) {
        growAnimatables.forEachIndexed { index, anim ->
            launch {
                delay(GROW_STAGGER * index)
                anim.animateTo(1f, MotionTokens.SnappyNoBounceFloat)
            }
        }
    }

    val targetRatios = remember(weekTrend, scale.ceilingMs) {
        weekTrend.map { normalizeDurationSqrtRatio(it.durationMs, scale.ceilingMs) }
    }
    val ratioAnimatables = remember(weekStartKey, slotCount) {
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
        key1 = weekStartKey,
        key2 = Unit,
        slotCount = slotCount,
        selectedIndexState = selectedIndexState,
    )

    val sectionDesc = stringResource(R.string.stats_period_week)

    BindStatsHud(hudState = hudState) {
        if (slotCount <= 0) {
            null
        } else {
            val idx = selectedIndexState.intValue
            val point = weekTrend.getOrNull(idx)
            val dayName = dayShortNames.getOrElse(idx) { "" }
            if (point != null && point.durationMs > 0L) {
                HudPillContent(
                    text = stringResource(
                        R.string.stats_week_bookshelf_slot,
                        dayName,
                        formatReadingDuration(point.durationMs),
                    ),
                    orderKey = anchorEpochDay,
                    isActive = true,
                )
            } else {
                HudPillContent(
                    text = stringResource(R.string.stats_week_bookshelf_slot_empty, dayName),
                    orderKey = anchorEpochDay,
                    isActive = false,
                )
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {

        fun resolveSlot(localX: Float, totalWidthPx: Float): Int {
            if (slotCount <= 0) return 0
            val padPx = with(density) { StatsTrendingWeekDefaults.BooksHorizontalPad.toPx() }
            val gapPx = with(density) { StatsTrendingWeekDefaults.BookGap.toPx() }
            val booksAreaW = (totalWidthPx - axisWidthPx).coerceAtLeast(1f)
            val innerW = (booksAreaW - padPx * 2f).coerceAtLeast(1f)
            val bookW = ((innerW - gapPx * (slotCount - 1)) / slotCount).coerceAtLeast(2f)
            return (((localX - padPx + gapPx * 0.5f) / (bookW + gapPx))).toInt().coerceIn(0, slotCount - 1)
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(StatsTrendingWeekDefaults.TotalCanvasHeight)
                .semantics { contentDescription = sectionDesc }
                .horizontalScrubGesture(
                    key1 = weekStartKey,
                    key2 = slotCount to axisWidthPx,
                    enabled = slotCount > 0,
                    onTap = { x, w -> selectedIndexState.intValue = resolveSlot(x, w) },
                    onScrubStart = { x, w -> selectedIndexState.intValue = resolveSlot(x, w) },
                    onScrubMove = { x, w -> selectedIndexState.intValue = resolveSlot(x, w) },
                    onScrubEnd = { _, _ -> },
                )
                .drawWithCache {
                    val shelfBottomPx = StatsTrendingWeekDefaults.ShelfHeight.toPx()
                    val minBookPx = StatsTrendingWeekDefaults.MinBookHeight.toPx()
                    val maxBookPx = StatsTrendingWeekDefaults.MaxBookHeight.toPx()
                    val padPx = StatsTrendingWeekDefaults.BooksHorizontalPad.toPx()
                    val gapPx = StatsTrendingWeekDefaults.BookGap.toPx()
                    val axisGapPx = StatsTrendingWeekDefaults.AxisLabelGap.toPx()
                    val liftPx = StatsTrendingWeekDefaults.SelectedLiftY.toPx()
                    val topCorner = CornerRadius(StatsTrendingWeekDefaults.TopCornerRadius.toPx())
                    val bottomCorner = CornerRadius(StatsTrendingWeekDefaults.BottomCornerRadius.toPx())
                    val lineHeightPx = StatsTrendingWeekDefaults.BindingLineHeight.toPx()
                    val lineInsetVPx = StatsTrendingWeekDefaults.BindingLineVerticalInset.toPx()
                    val ledgeTopPx = shelfBottomPx + StatsTrendingWeekDefaults.LedgeTopGap.toPx()
                    val ledgeHeightPx = StatsTrendingWeekDefaults.LedgeHeight.toPx()
                    val labelTopPx = ledgeTopPx + ledgeHeightPx + StatsTrendingWeekDefaults.DayLabelTopGap.toPx()

                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                    val outlineColor = colorScheme.outlineVariant.copy(alpha = 0.45f)
                    val ledgeBgColor = colorScheme.surfaceContainerHighest
                    val ledgeTopColor = colorScheme.outlineVariant
                    val inactiveLabelColor = colorScheme.onSurfaceVariant.copy(alpha = 0.44f)

                    val booksAreaWidth = (size.width - axisWidthPx).coerceAtLeast(1f)
                    val innerWidth = (booksAreaWidth - padPx * 2f).coerceAtLeast(1f)
                    val bookWidth = if (slotCount > 0) {
                        ((innerWidth - gapPx * (slotCount - 1)) / slotCount).coerceAtLeast(2f)
                    } else {
                        0f
                    }

                    val spinePath = Path()
                    val ghostCorner = CornerRadius(3.dp.toPx())

                    onDrawBehind {
                        // 1. 刻度虚线与自适应右轴标签（真零点平方根比例，共享同一坐标与动态测宽）
                        scale.ticksMs.forEachIndexed { idx, tickMs ->
                            val tickRatio = normalizeDurationSqrtRatio(tickMs, scale.ceilingMs)
                            val tickY = shelfBottomPx - maxBookPx * tickRatio
                            drawLine(
                                color = outlineColor,
                                start = Offset(0f, tickY),
                                end = Offset(booksAreaWidth, tickY),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = dashEffect,
                            )
                            tickLayouts.getOrNull(idx)?.let { layout ->
                                val maxLabelY = (shelfBottomPx - layout.size.height).coerceAtLeast(0f)
                                val labelY = (tickY - layout.size.height * 0.5f).coerceIn(0f, maxLabelY)
                                drawText(
                                    textLayoutResult = layout,
                                    topLeft = Offset(booksAreaWidth + axisGapPx, labelY),
                                )
                            }
                        }

                        // 2. 周一至周日书脊与底部星期刻度
                        val selectedSlot = selectedIndexState.intValue
                        for (index in 0 until slotCount) {
                            val point = weekTrend[index]
                            val isRead = point.durationMs > 0L
                            val grow = growAnimatables[index].value.coerceAtLeast(0f)
                            val ratio = ratioAnimatables[index].value
                            val selW = selectionAnimatables[index].value

                            val left = padPx + index * (bookWidth + gapPx)
                            val centerX = left + bookWidth * 0.5f

                            if (isRead) {
                                val relativeRatio = if (maxDurationMs > 0L) {
                                    point.durationMs.toFloat() / maxDurationMs
                                } else {
                                    0f
                                }
                                val isPeak = relativeRatio >= PEAK_RELATIVE_THRESHOLD
                                val baseBg = when {
                                    isPeak -> periodAccent.onContainer
                                    relativeRatio >= MID_RELATIVE_THRESHOLD -> periodAccent.container
                                    else -> periodAccent.container.copy(alpha = 0.54f)
                                }
                                val baseLineColor = if (isPeak) {
                                    periodAccent.container
                                } else {
                                    periodAccent.onContainer.copy(alpha = 0.55f)
                                }

                                val bookH = (maxBookPx * ratio).coerceAtLeast(minBookPx)
                                val scaleX = 1f + SELECTED_SCALE_EXTRA * selW
                                val scaleY = (grow * scaleX).coerceAtLeast(0f)
                                val top = shelfBottomPx - bookH

                                translate(top = -liftPx * selW) {
                                    scale(
                                        scaleX = scaleX,
                                        scaleY = scaleY,
                                        pivot = Offset(centerX, shelfBottomPx),
                                    ) {
                                        appendBookSpineContour(
                                            path = spinePath,
                                            left = left,
                                            top = top,
                                            right = left + bookWidth,
                                            bottom = shelfBottomPx,
                                            topRadius = topCorner.x,
                                            bottomRadius = bottomCorner.x
                                        )
                                        drawPath(spinePath, color = baseBg)

                                        val bandW = bookWidth * BINDING_LINE_WIDTH_RATIO
                                        val bandLeft = centerX - bandW * 0.5f
                                        val bandCorner = CornerRadius(lineHeightPx * 0.5f)
                                        val twoBandMinH = (lineInsetVPx + lineHeightPx) * 2f + 6.dp.toPx()
                                        if (bookH >= twoBandMinH) {
                                            drawRoundRect(
                                                color = baseLineColor,
                                                topLeft = Offset(bandLeft, top + lineInsetVPx),
                                                size = Size(bandW, lineHeightPx),
                                                cornerRadius = bandCorner,
                                            )
                                            drawRoundRect(
                                                color = baseLineColor,
                                                topLeft = Offset(bandLeft, shelfBottomPx - lineInsetVPx - lineHeightPx),
                                                size = Size(bandW, lineHeightPx),
                                                cornerRadius = bandCorner,
                                            )
                                        } else if (bookH >= lineHeightPx + 6.dp.toPx()) {
                                            drawRoundRect(
                                                color = baseLineColor,
                                                topLeft = Offset(bandLeft, top + (bookH - lineHeightPx) * 0.5f),
                                                size = Size(bandW, lineHeightPx),
                                                cornerRadius = bandCorner,
                                            )
                                        }
                                    }
                                }
                            } else if (selW > 0.01f) {
                                val ghostH = 6.dp.toPx() * selW
                                drawRoundRect(
                                    color = periodAccent.onContainer.copy(alpha = 0.22f * selW),
                                    topLeft = Offset(left + bookWidth * 0.12f, shelfBottomPx - ghostH),
                                    size = Size(bookWidth * 0.76f, ghostH),
                                    cornerRadius = ghostCorner,
                                )
                            }

                            val isSlotSelected = index == selectedSlot
                            val dayLayout = if (isSlotSelected) {
                                dayBoldLayouts.getOrNull(index)
                            } else {
                                dayNormalLayouts.getOrNull(index)
                            }
                            if (dayLayout != null) {
                                val baseColor = if (isRead) colorScheme.onSurface else inactiveLabelColor
                                val textColor = lerpColor(baseColor, periodAccent.onContainer, selW.coerceIn(0f, 1f))
                                drawText(
                                    textLayoutResult = dayLayout,
                                    color = textColor,
                                    topLeft = Offset(centerX - dayLayout.size.width * 0.5f, labelTopPx),
                                )
                            }
                        }

                        // 3. 书架层板
                        val ledgeCorner = CornerRadius(ledgeHeightPx * 0.5f)
                        drawRoundRect(
                            color = ledgeBgColor,
                            topLeft = Offset(0f, ledgeTopPx),
                            size = Size(booksAreaWidth, ledgeHeightPx),
                            cornerRadius = ledgeCorner,
                        )
                        drawLine(
                            color = ledgeTopColor,
                            start = Offset(0f, ledgeTopPx + 0.5.dp.toPx()),
                            end = Offset(booksAreaWidth, ledgeTopPx + 0.5.dp.toPx()),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }
                },
        )
    }
}

private fun appendBookSpineContour(
    path: Path,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    topRadius: Float,
    bottomRadius: Float,
) {
    path.reset()
    val rTop = topRadius.coerceAtMost((right - left) * 0.5f).coerceAtMost((bottom - top) * 0.5f)
    val rBottom = bottomRadius.coerceAtMost((right - left) * 0.5f).coerceAtMost((bottom - top) * 0.5f)
    path.moveTo(left, top + rTop)
    path.quadraticTo(left, top, left + rTop, top)
    path.lineTo(right - rTop, top)
    path.quadraticTo(right, top, right, top + rTop)
    path.lineTo(right, bottom - rBottom)
    path.quadraticTo(right, bottom, right - rBottom, bottom)
    path.lineTo(left + rBottom, bottom)
    path.quadraticTo(left, bottom, left, bottom - rBottom)
    path.close()
}
