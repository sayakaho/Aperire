package com.dollchestra.aperire.ui.components.stats

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.stats.ReadingStatisticsSummary
import com.dollchestra.aperire.domain.stats.StatsPeriod
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccent
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentPair
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal const val STATS_MINUTE_MS = 60_000L
internal const val STATS_HOUR_MS = 3_600_000L
internal const val STATS_DAYS_PER_WEEK = 7
internal const val STATS_PERCENT_SCALE = 100f

internal data class DurationAxisScale(
    val ceilingMs: Long,
    val ticksMs: List<Long>,
)

internal fun normalizeDurationSqrtRatio(durationMs: Long, ceilingMs: Long): Float {
    if (durationMs <= 0L || ceilingMs <= 0L) return 0f
    return sqrt((durationMs.toFloat() / ceilingMs.toFloat()).coerceIn(0f, 1f))
}

internal fun calculateDurationAxisScale(maxDurationMs: Long): DurationAxisScale {
    val m = maxDurationMs
    return when {
        m <= 0L -> DurationAxisScale(
            ceilingMs = STATS_HOUR_MS,
            ticksMs = listOf(15 * STATS_MINUTE_MS, 30 * STATS_MINUTE_MS, STATS_HOUR_MS),
        )
        m <= 15 * STATS_MINUTE_MS -> DurationAxisScale(
            ceilingMs = 15 * STATS_MINUTE_MS,
            ticksMs = listOf(5 * STATS_MINUTE_MS, 15 * STATS_MINUTE_MS),
        )
        m <= 30 * STATS_MINUTE_MS -> DurationAxisScale(
            ceilingMs = 30 * STATS_MINUTE_MS,
            ticksMs = listOf(10 * STATS_MINUTE_MS, 30 * STATS_MINUTE_MS),
        )
        m <= 45 * STATS_MINUTE_MS -> DurationAxisScale(
            ceilingMs = 45 * STATS_MINUTE_MS,
            ticksMs = listOf(15 * STATS_MINUTE_MS, 45 * STATS_MINUTE_MS),
        )
        m <= STATS_HOUR_MS -> DurationAxisScale(
            ceilingMs = STATS_HOUR_MS,
            ticksMs = listOf(15 * STATS_MINUTE_MS, 30 * STATS_MINUTE_MS, STATS_HOUR_MS),
        )
        m <= 90 * STATS_MINUTE_MS -> DurationAxisScale(
            ceilingMs = 90 * STATS_MINUTE_MS,
            ticksMs = listOf(15 * STATS_MINUTE_MS, 45 * STATS_MINUTE_MS, 90 * STATS_MINUTE_MS),
        )
        m <= 2 * STATS_HOUR_MS -> DurationAxisScale(
            ceilingMs = 2 * STATS_HOUR_MS,
            ticksMs = listOf(30 * STATS_MINUTE_MS, STATS_HOUR_MS, 2 * STATS_HOUR_MS),
        )
        m <= 3 * STATS_HOUR_MS -> DurationAxisScale(
            ceilingMs = 3 * STATS_HOUR_MS,
            ticksMs = listOf(30 * STATS_MINUTE_MS, STATS_HOUR_MS, 3 * STATS_HOUR_MS),
        )
        m <= 4 * STATS_HOUR_MS -> DurationAxisScale(
            ceilingMs = 4 * STATS_HOUR_MS,
            ticksMs = listOf(STATS_HOUR_MS, 2 * STATS_HOUR_MS, 4 * STATS_HOUR_MS),
        )
        m <= 5 * STATS_HOUR_MS -> DurationAxisScale(
            ceilingMs = 5 * STATS_HOUR_MS,
            ticksMs = listOf(STATS_HOUR_MS, 2 * STATS_HOUR_MS, 5 * STATS_HOUR_MS),
        )
        m <= 6 * STATS_HOUR_MS -> DurationAxisScale(
            ceilingMs = 6 * STATS_HOUR_MS,
            ticksMs = listOf(STATS_HOUR_MS, 3 * STATS_HOUR_MS, 6 * STATS_HOUR_MS),
        )
        m <= 8 * STATS_HOUR_MS -> DurationAxisScale(
            ceilingMs = 8 * STATS_HOUR_MS,
            ticksMs = listOf(STATS_HOUR_MS, 4 * STATS_HOUR_MS, 8 * STATS_HOUR_MS),
        )
        m <= 12 * STATS_HOUR_MS -> DurationAxisScale(
            ceilingMs = 12 * STATS_HOUR_MS,
            ticksMs = listOf(STATS_HOUR_MS, 4 * STATS_HOUR_MS, 12 * STATS_HOUR_MS),
        )
        else -> {
            val totalHours = (m + STATS_HOUR_MS - 1L) / STATS_HOUR_MS
            val ceiling = totalHours * STATS_HOUR_MS
            val quarterHours = (totalHours / 4L).coerceAtLeast(1L)
            val halfHours = (totalHours / 2L).coerceAtLeast(2L)
            DurationAxisScale(
                ceilingMs = ceiling,
                ticksMs = listOf(quarterHours * STATS_HOUR_MS, halfHours * STATS_HOUR_MS, ceiling),
            )
        }
    }
}

@Composable
internal fun formatDurationScaleTick(tickMs: Long): String {
    val totalMinutes = (tickMs / STATS_MINUTE_MS).toInt()
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours > 0 && minutes > 0 -> stringResource(R.string.history_duration_hours_minutes, hours, minutes)
        hours > 0 -> stringResource(R.string.history_duration_hours_only, hours)
        else -> stringResource(R.string.history_duration_minutes_only, minutes)
    }
}

internal enum class ScrubGestureMode {
    Pending,
    Horizontal,
    Vertical,
}

/**
 * 水平导向滑动与点击检测：垂直意图超 slop 时立即退出让渡给父级 LazyColumn，防止劫持页面滚动。
 */
internal fun Modifier.horizontalScrubGesture(
    key1: Any?,
    key2: Any? = Unit,
    enabled: Boolean = true,
    onTap: (x: Float, widthPx: Float) -> Unit,
    onScrubStart: (x: Float, widthPx: Float) -> Unit,
    onScrubMove: (x: Float, widthPx: Float) -> Unit,
    onScrubEnd: (x: Float, widthPx: Float) -> Unit,
): Modifier = pointerInput(key1, key2, enabled) {
    if (!enabled) return@pointerInput
    val widthPx = size.width.toFloat()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (down.isConsumed) return@awaitEachGesture
        val slop = viewConfiguration.touchSlop
        var mode = ScrubGestureMode.Pending
        var lastX = down.position.x
        var ended = false

        try {
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break

                if (!change.pressed) {
                    if (mode == ScrubGestureMode.Pending &&
                        change.changedToUpIgnoreConsumed() &&
                        !change.isConsumed &&
                        (change.position - down.position).getDistance() <= slop
                    ) {
                        onTap(change.position.x, widthPx)
                    } else if (mode == ScrubGestureMode.Horizontal) {
                        ended = true
                        onScrubEnd(lastX, widthPx)
                    }
                    break
                }

                if (change.isConsumed) break

                when (mode) {
                    ScrubGestureMode.Pending -> {
                        val absDx = abs(change.position.x - down.position.x)
                        val absDy = abs(change.position.y - down.position.y)
                        if (absDx > slop && absDx > absDy) {
                            mode = ScrubGestureMode.Horizontal
                            change.consume()
                            lastX = change.position.x
                            onScrubStart(lastX, widthPx)
                        } else if (absDy > slop && absDy >= absDx) {
                            mode = ScrubGestureMode.Vertical
                            break
                        }
                    }
                    ScrubGestureMode.Horizontal -> {
                        change.consume()
                        lastX = change.position.x
                        onScrubMove(lastX, widthPx)
                    }
                    ScrubGestureMode.Vertical -> break
                }
            }
        } finally {
            if (mode == ScrubGestureMode.Horizontal && !ended) {
                onScrubEnd(lastX, widthPx)
            }
        }
    }
}

internal fun Modifier.horizontalScrollEdgeFade(
    scrollState: ScrollState,
    backgroundColor: Color,
    fadeWidth: Dp = 20.dp,
): Modifier = drawWithContent {
    drawContent()
    val fadeWidthPx = fadeWidth.toPx()
    val scrollVal = scrollState.value
    val maxScroll = scrollState.maxValue
    val leftFade = if (scrollVal > 0) minOf(scrollVal.toFloat(), fadeWidthPx) else 0f
    val rightFade = if (maxScroll > scrollVal) minOf((maxScroll - scrollVal).toFloat(), fadeWidthPx) else 0f

    if (leftFade > 0f) {
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(backgroundColor, Color.Transparent),
                startX = 0f,
                endX = leftFade,
            ),
            topLeft = Offset.Zero,
            size = Size(leftFade, size.height),
        )
    }
    if (rightFade > 0f) {
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, backgroundColor),
                startX = size.width - rightFade,
                endX = size.width,
            ),
            topLeft = Offset(size.width - rightFade, 0f),
            size = Size(rightFade, size.height),
        )
    }
}

@Composable
fun StatsTrendingSection(
    selectedPeriod: StatsPeriod,
    summary: ReadingStatisticsSummary,
    modifier: Modifier = Modifier,
) {
    val accents = MaterialTheme.accentColors
    val periodAccent = remember(selectedPeriod, accents) {
        when (selectedPeriod) {
            StatsPeriod.Day -> accents[ExpressiveAccent.Coral]
            StatsPeriod.Week -> accents[ExpressiveAccent.Teal]
            StatsPeriod.Month -> accents[ExpressiveAccent.Blue]
            StatsPeriod.Year -> accents[ExpressiveAccent.Amber]
            StatsPeriod.All -> accents[ExpressiveAccent.Purple]
        }
    }

    AnimatedContent(
        targetState = selectedPeriod,
        transitionSpec = { fadeIn().togetherWith(fadeOut()) },
        label = "stats_trending_anim",
        modifier = modifier.fillMaxWidth(),
    ) { period ->
        when (period) {
            StatsPeriod.Day -> {
                StatsTrendingDaySection(
                    summary = summary,
                    periodAccent = periodAccent,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            StatsPeriod.Week -> {
                StatsTrendingWeekSection(
                    weekTrend = summary.weekTrend,
                    periodAccent = periodAccent,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            StatsPeriod.Month -> {
                StatsTrendingMonthSection(
                    monthTrend = summary.monthTrend,
                    periodAccent = periodAccent,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            StatsPeriod.Year -> {
                StatsTrendingYearSection(
                    days = summary.annualHeatmapDays,
                    periodAccent = periodAccent,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            StatsPeriod.All -> {
                StatsTrendingAllSection(
                    summary = summary,
                    periodAccent = periodAccent,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

internal data class HudPillContent(
    val text: String,
    val isActive: Boolean,
    val textAlpha: Float = 1f,
)

@Composable
internal fun <T> StatsTrendingHudPill(
    targetState: T,
    isActive: Boolean,
    periodAccent: ExpressiveAccentPair,
    animationLabel: String,
    modifier: Modifier = Modifier,
    leadingSlot: (@Composable () -> Unit)? = null,
    resolveContent: @Composable (T) -> HudPillContent,
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (leadingSlot != null) Arrangement.SpaceBetween else Arrangement.End,
        modifier = modifier.fillMaxWidth(),
    ) {
        if (leadingSlot != null) {
            Box(modifier = Modifier.weight(1f, fill = false)) {
                leadingSlot()
            }
            Spacer(modifier = Modifier.width(8.dp))
        }
        Surface(
            shape = PillShape,
            color = if (isActive) periodAccent.container else colorScheme.surfaceContainerHighest,
        ) {
            AnimatedContent(
                targetState = targetState,
                transitionSpec = {
                    (slideInVertically(animationSpec = MotionTokens.snappyToggle()) { it / 2 } +
                        fadeIn(animationSpec = MotionTokens.snappyToggle())) togetherWith
                        (slideOutVertically(animationSpec = MotionTokens.snappyToggle()) { -it / 2 } +
                            fadeOut(animationSpec = MotionTokens.snappyToggle()))
                },
                label = animationLabel,
            ) { state ->
                val content = resolveContent(state)
                Text(
                    text = content.text,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (content.isActive) FontWeight.Bold else FontWeight.Medium,
                    color = if (content.isActive) {
                        periodAccent.onContainer
                    } else {
                        colorScheme.onSurfaceVariant.copy(alpha = content.textAlpha)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }
    }
}

internal inline fun <T> resolveDefaultSlotIndex(
    items: List<T>,
    isActive: (T) -> Boolean,
    isCurrent: (T) -> Boolean,
    emptyFallback: Int = 0,
): Int {
    if (items.isEmpty()) return emptyFallback
    val lastActiveIdx = items.indexOfLast(isActive)
    if (lastActiveIdx != -1) return lastActiveIdx
    val currentIdx = items.indexOfFirst(isCurrent)
    return if (currentIdx != -1) currentIdx else items.lastIndex
}

@Composable
internal fun rememberSlotSelectionAnimatables(
    key1: Any?,
    key2: Any?,
    slotCount: Int,
    selectedIndexState: IntState,
): List<Animatable<Float, *>> {
    val initialIdx = selectedIndexState.intValue
    val animatables = remember(key1, key2, slotCount) {
        List(slotCount) { idx -> Animatable(if (idx == initialIdx) 1f else 0f) }
    }
    LaunchedEffect(animatables, selectedIndexState) {
        snapshotFlow { selectedIndexState.intValue }.collect { targetIdx ->
            animatables.forEachIndexed { idx, anim ->
                val target = if (idx == targetIdx) 1f else 0f
                if (anim.targetValue != target) {
                    launch { anim.animateTo(target, MotionTokens.BouncyInteractiveFloat) }
                }
            }
        }
    }
    return animatables
}

internal fun ensureRangeVisibleInScroll(
    scrollState: ScrollState,
    rangeLeftPx: Float,
    rangeRightPx: Float,
    viewportWidthPx: Float,
    edgeMarginPx: Float,
    coroutineScope: CoroutineScope,
) {
    val maxScroll = scrollState.maxValue
    if (maxScroll <= 0 || maxScroll == Int.MAX_VALUE) return
    val currentScroll = scrollState.value.toFloat()
    val targetScroll = when {
        rangeLeftPx < currentScroll + edgeMarginPx ->
            (rangeLeftPx - edgeMarginPx).roundToInt().coerceIn(0, maxScroll)
        rangeRightPx > currentScroll + viewportWidthPx - edgeMarginPx ->
            (rangeRightPx - viewportWidthPx + edgeMarginPx).roundToInt().coerceIn(0, maxScroll)
        else -> null
    }
    if (targetScroll != null) {
        coroutineScope.launch {
            scrollState.animateScrollTo(targetScroll, MotionTokens.smoothPlacement())
        }
    }
}

internal class HorizontalEdgeAutoScrollState {
    var isScrubbing by mutableStateOf(false)
    var viewportX by mutableFloatStateOf(0f)
    var localY by mutableFloatStateOf(0f)
}

@Composable
internal fun rememberHorizontalEdgeAutoScrollState(): HorizontalEdgeAutoScrollState =
    remember { HorizontalEdgeAutoScrollState() }

@Composable
internal fun HorizontalEdgeAutoScrollEffect(
    state: HorizontalEdgeAutoScrollState,
    scrollState: ScrollState,
    isScrollable: Boolean,
    viewportWidthPx: Float,
    edgeZonePx: Float,
    maxSpeedPx: Float,
    onScrollStep: (contentX: Float, localY: Float) -> Unit,
) {
    val currentOnScrollStep by rememberUpdatedState(onScrollStep)
    LaunchedEffect(state.isScrubbing, isScrollable, viewportWidthPx, edgeZonePx, maxSpeedPx) {
        if (!state.isScrubbing || !isScrollable) return@LaunchedEffect
        var lastNanos = withFrameNanos { it }
        while (state.isScrubbing) {
            val nowNanos = withFrameNanos { it }
            val dt = ((nowNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
            lastNanos = nowNanos
            val maxScroll = scrollState.maxValue
            if (maxScroll <= 0 || maxScroll == Int.MAX_VALUE) continue

            val vx = state.viewportX
            val scrollDelta = when {
                vx < edgeZonePx && scrollState.value > 0 -> {
                    val factor = ((edgeZonePx - vx) / edgeZonePx).coerceIn(0f, 1f)
                    -(factor * maxSpeedPx * dt)
                }
                vx > viewportWidthPx - edgeZonePx && scrollState.value < maxScroll -> {
                    val factor = ((vx - (viewportWidthPx - edgeZonePx)) / edgeZonePx).coerceIn(0f, 1f)
                    factor * maxSpeedPx * dt
                }
                else -> 0f
            }
            if (abs(scrollDelta) > 0.01f) {
                scrollState.scrollBy(scrollDelta)
                currentOnScrollStep(scrollState.value + state.viewportX, state.localY)
            }
        }
    }
}
