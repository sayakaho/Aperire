package com.dollchestra.aperire.ui.components.stats

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.stats.PeriodReadingDistribution
import com.dollchestra.aperire.domain.stats.ReadingDistributionSlice
import com.dollchestra.aperire.domain.stats.StatsDistributionDimension
import com.dollchestra.aperire.ui.components.formatReadingDuration
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroupSwitcher
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.defaultSegmentedContainerColor
import com.dollchestra.aperire.ui.designsystem.kit.segmentedShape
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccent
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentPair
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

// region 1. 入口与卡片容器

private object StatsDistributionDefaults {
    val HorizontalPadding = 16.dp
    val SectionTopGap = 10.dp
    val HeaderGap = 4.dp
    val CardTopGap = 10.dp
    val OuterCorner = 16.dp
    val InnerCorner = 4.dp
    val RingDiameter = 152.dp
    val RingStrokeWidth = 18.dp
    val RingGapWidth = 5.dp
    val MetricPillCorner = 14.dp
    val LegendDotSize = 10.dp
    val LegendMinHeight = 48.dp
    const val RingTotalSweepDeg = 316f
    const val RingStartAngleDeg = -90f + (360f - RingTotalSweepDeg) / 2f
    const val DimmedSliceAlpha = 0.24f
    const val PercentScale = 100f
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StatsDistributionCard(
    distribution: PeriodReadingDistribution,
    periodAccent: ExpressiveAccentPair,
    modifier: Modifier = Modifier,
) {
    if (distribution.totalDurationMs <= 0L) return

    var selectedDimension by rememberSaveable { mutableStateOf(StatsDistributionDimension.Category) }
    val hasAnySlices = remember(distribution) {
        StatsDistributionDimension.entries.any { distribution.slicesFor(it).isNotEmpty() }
    }
    if (!hasAnySlices) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = StatsDistributionDefaults.SectionTopGap),
    ) {
        SectionHeader(
            title = stringResource(R.string.stats_section_distribution),
            modifier = Modifier.padding(horizontal = StatsDistributionDefaults.HorizontalPadding),
        )
        Spacer(modifier = Modifier.height(StatsDistributionDefaults.HeaderGap))
        ButtonGroupSwitcher(
            items = StatsDistributionDimension.entries,
            selectedItem = selectedDimension,
            onItemSelected = { selectedDimension = it },
            variant = ButtonGroupVariant.Connected,
            contentSpacing = StatsDistributionDefaults.CardTopGap,
            buttonGroupModifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = StatsDistributionDefaults.HorizontalPadding),
            itemLabel = { stringResource(it.labelRes) },
            modifier = Modifier.fillMaxWidth(),
        ) { dimension ->
            StatsDistributionDimensionContent(
                distribution = distribution,
                dimension = dimension,
                periodAccent = periodAccent,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StatsDistributionDimensionContent(
    distribution: PeriodReadingDistribution,
    dimension: StatsDistributionDimension,
    periodAccent: ExpressiveAccentPair,
) {
    val slices = remember(distribution, dimension) {
        distribution.slicesFor(dimension)
    }
    if (slices.isEmpty()) return

    var focusedKey by remember(dimension, slices) { mutableStateOf<String?>(null) }
    val sliceColors = resolveSliceColors(slices)
    val resolvedNames = slices.map { resolveSliceLabel(it, dimension) }

    val focusedIndex = remember(focusedKey, slices) {
        val idx = focusedKey?.let { key -> slices.indexOfFirst { it.key == key } } ?: -1
        if (idx >= 0) idx else 0
    }
    val focusedSlice = slices[focusedIndex]
    val focusedName = resolvedNames[focusedIndex]
    val focusedPct = (focusedSlice.shareRatio * StatsDistributionDefaults.PercentScale).roundToInt()

    val toggleFocus: (String) -> Unit = { key ->
        focusedKey = if (focusedKey == key) null else key
    }

    val totalSegments = 1 + slices.size
    val topShape = segmentedShape(
        index = 0,
        count = totalSegments,
        outerCorner = StatsDistributionDefaults.OuterCorner,
        innerCorner = StatsDistributionDefaults.InnerCorner,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = StatsDistributionDefaults.HorizontalPadding),
    ) {
        Surface(
            shape = topShape,
            color = defaultSegmentedContainerColor(),
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 18.dp),
            ) {
                Text(
                    text = stringResource(
                        when (dimension) {
                            StatsDistributionDimension.Category -> R.string.stats_dist_subtitle_category
                            StatsDistributionDimension.Subject -> R.string.stats_dist_subtitle_subject
                        }
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(14.dp))

                DistributionArcGauge(
                    slices = slices,
                    sliceColors = sliceColors,
                    focusedKey = focusedKey,
                    centerPercent = focusedPct,
                    centerLabel = focusedName,
                    onToggleSlice = toggleFocus,
                    onClearFocus = { focusedKey = null },
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = stringResource(R.string.stats_dist_summary_top, focusedName, focusedPct),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(12.dp))

                val activeDimensionCount = distribution.activeCountFor(dimension)
                val showBookCountMetric = activeDimensionCount <= 0
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    DistributionMetricChip(
                        value = formatReadingDuration(focusedSlice.durationMs),
                        label = stringResource(R.string.stats_dist_metric_top_duration),
                        accentPair = periodAccent,
                        modifier = Modifier.weight(1f),
                    )
                    DistributionMetricChip(
                        value = if (showBookCountMetric) {
                            "${distribution.totalBooksCount}"
                        } else {
                            "$activeDimensionCount"
                        },
                        label = stringResource(
                            when {
                                showBookCountMetric -> R.string.stats_dist_metric_books_count
                                dimension == StatsDistributionDimension.Category ->
                                    R.string.stats_dist_metric_categories_count
                                else -> R.string.stats_dist_metric_subjects_count
                            }
                        ),
                        accentPair = null,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(ListItemDefaults.SegmentedGap))

        Column(
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            modifier = Modifier.fillMaxWidth(),
        ) {
            slices.forEachIndexed { index, slice ->
                val isSelected = focusedKey == slice.key
                val isDimmed = focusedKey != null && !isSelected
                DistributionLegendRow(
                    label = resolvedNames[index],
                    dotColor = sliceColors[index],
                    percent = (slice.shareRatio * StatsDistributionDefaults.PercentScale).roundToInt(),
                    durationMs = slice.durationMs,
                    isDimmed = isDimmed,
                    shape = segmentedShape(
                        index = index + 1,
                        count = totalSegments,
                        outerCorner = StatsDistributionDefaults.OuterCorner,
                        innerCorner = StatsDistributionDefaults.InnerCorner,
                    ),
                    onClick = { toggleFocus(slice.key) },
                )
            }
        }
    }
}

// endregion

// region 2. 圆环绘制

@Composable
private fun DistributionArcGauge(
    slices: List<ReadingDistributionSlice>,
    sliceColors: List<Color>,
    focusedKey: String?,
    centerPercent: Int,
    centerLabel: String,
    onToggleSlice: (String) -> Unit,
    onClearFocus: () -> Unit,
    diameter: Dp = StatsDistributionDefaults.RingDiameter,
    strokeWidth: Dp = StatsDistributionDefaults.RingStrokeWidth,
    gapWidth: Dp = StatsDistributionDefaults.RingGapWidth,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current

    val animatedRatios = slices.map { slice ->
        animateFloatAsState(
            targetValue = slice.shareRatio.coerceIn(0f, 1f),
            animationSpec = MotionTokens.bouncyInteractive(),
            label = "dist_slice_ratio_${slice.key}",
        ).value
    }
    val animatedAlphas = slices.map { slice ->
        val targetAlpha = if (focusedKey == null || focusedKey == slice.key) {
            1f
        } else {
            StatsDistributionDefaults.DimmedSliceAlpha
        }
        animateFloatAsState(
            targetValue = targetAlpha,
            animationSpec = MotionTokens.SmoothPlacementFloat,
            label = "dist_slice_alpha_${slice.key}",
        ).value
    }

    val totalAnimatedRatio = animatedRatios.sum().coerceAtLeast(0.0001f)
    val innerDiameter = diameter - strokeWidth * 2

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(diameter),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(slices, focusedKey) {
                    detectTapGestures { offset ->
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val dx = offset.x - cx
                        val dy = offset.y - cy
                        val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                        val strokePx = with(density) { strokeWidth.toPx() }
                        val outerR = minOf(size.width, size.height) / 2f
                        val innerR = (outerR - strokePx * 1.3f).coerceAtLeast(0f)

                        if (dist < innerR) {
                            if (focusedKey != null) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onClearFocus()
                            }
                            return@detectTapGestures
                        }

                        var deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                        if (deg < 0f) deg += 360f
                        val normalizedStart = ((StatsDistributionDefaults.RingStartAngleDeg % 360f) + 360f) % 360f
                        val relDeg = (deg - normalizedStart + 360f) % 360f
                        if (relDeg > StatsDistributionDefaults.RingTotalSweepDeg) return@detectTapGestures

                        var acc = 0f
                        for (i in slices.indices) {
                            val sweep = (animatedRatios[i] / totalAnimatedRatio) *
                                StatsDistributionDefaults.RingTotalSweepDeg
                            if (relDeg in acc..(acc + sweep)) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleSlice(slices[i].key)
                                break
                            }
                            acc += sweep
                        }
                    }
                },
        ) {
            val sizePx = size.minDimension
            val strokePx = strokeWidth.toPx()
            val gapPx = gapWidth.toPx()
            val rMid = (sizePx - strokePx) / 2f
            val circumference = (2.0 * PI * rMid).toFloat().coerceAtLeast(1f)
            // StrokeCap.Round 会在两端各外扩半个线宽，需从扇区弧度中扣除，防止相邻圆头碰撞重叠
            val capAngleDeg = ((strokePx / 2f) / circumference) * 360f
            val gapAngleDeg = (gapPx / circumference) * 360f
            val boundaryHalfInset = capAngleDeg + gapAngleDeg / 2f

            val visibleCount = animatedRatios.count {
                (it / totalAnimatedRatio) * StatsDistributionDefaults.RingTotalSweepDeg > 0.5f
            }
            val arcTopLeft = Offset(strokePx / 2f, strokePx / 2f)
            val arcSize = Size(sizePx - strokePx, sizePx - strokePx)

            var cursorAngle = StatsDistributionDefaults.RingStartAngleDeg
            slices.forEachIndexed { index, _ ->
                val rawSweep = (animatedRatios[index] / totalAnimatedRatio) *
                    StatsDistributionDefaults.RingTotalSweepDeg
                if (rawSweep > 0.5f) {
                    val isFirst = index == 0
                    val isLast = index == slices.lastIndex
                    val startInset = if (visibleCount > 1 && !isFirst) boundaryHalfInset else capAngleDeg
                    val endInset = if (visibleCount > 1 && !isLast) boundaryHalfInset else capAngleDeg
                    val availableSweep = rawSweep - startInset - endInset
                    val (drawStart, drawSweep) = if (availableSweep >= 0.5f) {
                        (cursorAngle + startInset) to availableSweep
                    } else {
                        // 极小扇区居中绘制为单个圆点
                        (cursorAngle + rawSweep / 2f - 0.05f) to 0.1f
                    }
                    drawArc(
                        color = sliceColors[index].copy(alpha = animatedAlphas[index]),
                        startAngle = drawStart,
                        sweepAngle = drawSweep,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )
                }
                cursorAngle += rawSweep
            }
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(innerDiameter - 4.dp)
                .clip(CircleShape)
                .clickable(
                    enabled = focusedKey != null,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClearFocus,
                ),
        ) {
            AnimatedContent(
                targetState = centerPercent to centerLabel,
                transitionSpec = {
                    fadeIn(animationSpec = MotionTokens.SmoothPlacementFloat) togetherWith
                        fadeOut(animationSpec = MotionTokens.SmoothPlacementFloat)
                },
                label = "dist_center_content",
            ) { (pct, label) ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.stats_dist_share_percent, pct),
                        style = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.Serif),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

// endregion

// region 3. 指标胶囊与图例行

@Composable
private fun DistributionMetricChip(
    value: String,
    label: String,
    accentPair: ExpressiveAccentPair?,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val containerColor = accentPair?.container ?: colorScheme.surfaceContainerHigh
    val valueColor = accentPair?.onContainer ?: colorScheme.onSurface
    val labelColor = if (accentPair != null) {
        accentPair.onContainer.copy(alpha = 0.8f)
    } else {
        colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(StatsDistributionDefaults.MetricPillCorner),
        color = containerColor,
        modifier = modifier,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DistributionLegendRow(
    label: String,
    dotColor: Color,
    percent: Int,
    durationMs: Long,
    isDimmed: Boolean,
    shape: Shape,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val contentAlpha by animateFloatAsState(
        targetValue = if (isDimmed) 0.45f else 1f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "dist_legend_alpha",
    )

    Surface(
        onClick = onClick,
        shape = shape,
        color = defaultSegmentedContainerColor(),
        contentColor = colorScheme.onSurface,
        // 显式满足 48dp 最小触控高度，避免 Surface(onClick) 在容器外追加透明外边距拉宽分段缝隙
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = StatsDistributionDefaults.LegendMinHeight),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(StatsDistributionDefaults.LegendDotSize)
                    .clip(CircleShape)
                    .background(dotColor.copy(alpha = contentAlpha)),
            )

            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSurface.copy(alpha = contentAlpha),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.stats_dist_share_percent, percent),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface.copy(alpha = contentAlpha),
                )
                Text(
                    text = formatReadingDuration(durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                )
            }
        }
    }
}

@Composable
private fun resolveSliceLabel(
    slice: ReadingDistributionSlice,
    dimension: StatsDistributionDimension,
): String = when {
    slice.isOtherBucket -> stringResource(R.string.stats_dist_other)
    slice.isFallbackBucket -> stringResource(
        when (dimension) {
            StatsDistributionDimension.Category -> R.string.stats_dist_uncategorized
            StatsDistributionDimension.Subject -> R.string.stats_dist_untagged
        }
    )
    else -> slice.name
}

@Composable
private fun resolveSliceColors(slices: List<ReadingDistributionSlice>): List<Color> {
    val accents = MaterialTheme.accentColors
    val colorScheme = MaterialTheme.colorScheme
    val namedPalette = listOf(
        accents[ExpressiveAccent.Teal].onContainer,
        accents[ExpressiveAccent.Blue].onContainer,
        accents[ExpressiveAccent.Amber].onContainer,
        accents[ExpressiveAccent.Coral].onContainer,
        accents[ExpressiveAccent.Purple].onContainer,
    )
    var namedCursor = 0
    return slices.map { slice ->
        when {
            slice.isFallbackBucket -> colorScheme.outline
            slice.isOtherBucket -> colorScheme.secondary
            else -> {
                val color = namedPalette[namedCursor % namedPalette.size]
                namedCursor++
                color
            }
        }
    }
}

// endregion
