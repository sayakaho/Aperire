package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.DockShape
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest

object DockMetrics {
    val Height: Dp = 58.dp
    val BottomMargin: Dp = 12.dp
    val ContentGap: Dp = 12.dp
    val HorizontalMargin: Dp = 12.dp
}

private const val SCROLL_TO_TOP_SPRING_OMEGA = 13.5f
private const val SCROLL_TO_TOP_MAX_FRAME_DT_SEC = 0.033f
private const val SCROLL_TO_TOP_MIN_LANDING_STEP_PX = 1.5f
private const val SCROLL_TO_TOP_CONTINUOUS_VIEWPORT_LIMIT = 4.5f
private const val SCROLL_TO_TOP_PRE_POSITION_VIEWPORTS = 2.2f
private const val SCROLL_TO_TOP_LAUNCH_DURATION_SEC = 0.075f
private const val SCROLL_TO_TOP_LAUNCH_VIEWPORT_FRACTION = 0.35f

@Stable
class DockScrollToTopController {
    private val _events = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    internal val events: SharedFlow<Unit> = _events.asSharedFlow()

    fun scrollToTop() {
        _events.tryEmit(Unit)
    }
}

@Composable
fun rememberDockScrollToTopController(): DockScrollToTopController =
    remember { DockScrollToTopController() }

@Composable
fun DockScrollToTopEffect(
    controller: DockScrollToTopController?,
    listState: LazyListState,
    enabled: Boolean = true,
    topAnchorHeightPx: Float? = null,
    onRemainingDistancePx: (Float) -> Unit = {},
) {
    if (controller == null) return
    val currentEnabled by rememberUpdatedState(enabled)
    val currentTopAnchorHeightPx by rememberUpdatedState(topAnchorHeightPx)
    val currentOnRemainingDistancePx by rememberUpdatedState(onRemainingDistancePx)
    LaunchedEffect(controller, listState) {
        controller.events.collectLatest {
            if (!currentEnabled) return@collectLatest
            try {
                listState.scrollToTopSmoothly(
                    topAnchorHeightPx = currentTopAnchorHeightPx,
                    onRemainingDistancePx = currentOnRemainingDistancePx,
                )
            } catch (_: CancellationException) {
                coroutineContext.ensureActive()
            }
        }
    }
}

@Composable
fun DockScrollToTopEffect(
    controller: DockScrollToTopController?,
    gridState: LazyGridState,
    enabled: Boolean = true,
    hasZeroHeightTopAnchor: Boolean = false,
    onRemainingDistancePx: (Float) -> Unit = {},
) {
    if (controller == null) return
    val currentEnabled by rememberUpdatedState(enabled)
    val currentHasZeroHeightTopAnchor by rememberUpdatedState(hasZeroHeightTopAnchor)
    val currentOnRemainingDistancePx by rememberUpdatedState(onRemainingDistancePx)
    LaunchedEffect(controller, gridState) {
        controller.events.collectLatest {
            if (!currentEnabled) return@collectLatest
            try {
                gridState.scrollToTopSmoothly(
                    hasZeroHeightTopAnchor = currentHasZeroHeightTopAnchor,
                    onRemainingDistancePx = currentOnRemainingDistancePx,
                )
            } catch (_: CancellationException) {
                coroutineContext.ensureActive()
            }
        }
    }
}

suspend fun LazyListState.scrollToTopSmoothly(
    topAnchorHeightPx: Float? = null,
    onRemainingDistancePx: (Float) -> Unit = {},
) {
    if (firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0) {
        onRemainingDistancePx(0f)
        return
    }
    val motionScale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    if (motionScale == 0f) {
        scrollToItem(0, 0)
        onRemainingDistancePx(0f)
        return
    }

    val viewportHeight = layoutInfo.viewportSize.height.coerceAtLeast(1).toFloat()
    val estimatedDistance = estimateDistanceToTopPx(topAnchorHeightPx)
    var initialVelocity = 0f

    if (estimatedDistance > viewportHeight * SCROLL_TO_TOP_CONTINUOUS_VIEWPORT_LIMIT) {
        initialVelocity = runUpwardLaunch(viewportHeight)
        val avgStride = resolveAverageItemStridePx()
        val keepItems = ((viewportHeight * SCROLL_TO_TOP_PRE_POSITION_VIEWPORTS) / avgStride)
            .roundToInt()
            .coerceAtLeast(4)
        val prePositionIndex = keepItems.coerceAtMost((firstVisibleItemIndex - 1).coerceAtLeast(0))
        if (prePositionIndex > 0 && prePositionIndex < firstVisibleItemIndex) {
            scrollToItem(prePositionIndex, 0)
            withFrameNanos { }
        }
    }

    animateSpringToTop(
        remainingDistanceProvider = { estimateDistanceToTopPx(topAnchorHeightPx) },
        isAtTopProvider = { firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0 },
        initialVelocityPxPerSec = initialVelocity,
        onRemainingDistancePx = onRemainingDistancePx,
    )
}

suspend fun LazyGridState.scrollToTopSmoothly(
    hasZeroHeightTopAnchor: Boolean = false,
    onRemainingDistancePx: (Float) -> Unit = {},
) {
    if (firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0) {
        onRemainingDistancePx(0f)
        return
    }
    val motionScale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    if (motionScale == 0f) {
        scrollToItem(0, 0)
        onRemainingDistancePx(0f)
        return
    }

    val viewportHeight = layoutInfo.viewportSize.height.coerceAtLeast(1).toFloat()
    val estimatedDistance = estimateDistanceToTopPx(hasZeroHeightTopAnchor)
    var initialVelocity = 0f

    if (estimatedDistance > viewportHeight * SCROLL_TO_TOP_CONTINUOUS_VIEWPORT_LIMIT) {
        initialVelocity = runUpwardLaunch(viewportHeight)
        val layout = layoutInfo
        val visibleRows = layout.visibleItemsInfo
            .filter { it.row >= 0 && it.size.height > 0 }
            .groupBy { it.row }
        val slotsPerLine = visibleRows.values.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
        val avgRowHeight = if (visibleRows.isNotEmpty()) {
            visibleRows.values.map { rowItems -> rowItems.maxOf { it.size.height } }.average().toFloat()
        } else {
            300f
        }
        val rowStride = (avgRowHeight + layout.mainAxisItemSpacing).coerceAtLeast(1f)
        val leadingOffset = if (hasZeroHeightTopAnchor) 1 else 0
        val keepRows = ((viewportHeight * SCROLL_TO_TOP_PRE_POSITION_VIEWPORTS) / rowStride)
            .roundToInt()
            .coerceAtLeast(3)
        val alignedIndex = (leadingOffset + keepRows * slotsPerLine)
            .coerceAtMost((firstVisibleItemIndex - slotsPerLine).coerceAtLeast(leadingOffset))
        if (alignedIndex > leadingOffset && alignedIndex < firstVisibleItemIndex) {
            scrollToItem(alignedIndex, 0)
            withFrameNanos { }
        }
    }

    animateSpringToTop(
        remainingDistanceProvider = { estimateDistanceToTopPx(hasZeroHeightTopAnchor) },
        isAtTopProvider = { firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0 },
        initialVelocityPxPerSec = initialVelocity,
        onRemainingDistancePx = onRemainingDistancePx,
    )
}

private fun LazyListState.resolveAverageItemStridePx(): Float {
    val layout = layoutInfo
    val nonEmpty = layout.visibleItemsInfo.filter { it.size > 0 }
    if (nonEmpty.isEmpty()) return 200f
    return (nonEmpty.sumOf { it.size }.toFloat() / nonEmpty.size + layout.mainAxisItemSpacing).coerceAtLeast(1f)
}

private fun LazyListState.estimateDistanceToTopPx(topAnchorHeightPx: Float?): Float {
    if (firstVisibleItemIndex == 0) {
        return firstVisibleItemScrollOffset.toFloat()
    }
    val layout = layoutInfo
    val itemZero = layout.visibleItemsInfo.firstOrNull { it.index == 0 }
    if (itemZero != null) {
        return (-itemZero.offset).coerceAtLeast(0).toFloat()
    }
    val avgStride = resolveAverageItemStridePx()
    return if (topAnchorHeightPx != null) {
        (firstVisibleItemIndex - 1) * avgStride + topAnchorHeightPx + layout.mainAxisItemSpacing + firstVisibleItemScrollOffset
    } else {
        firstVisibleItemIndex * avgStride + firstVisibleItemScrollOffset
    }
}

private fun LazyGridState.estimateDistanceToTopPx(hasZeroHeightTopAnchor: Boolean): Float {
    if (firstVisibleItemIndex == 0) {
        return firstVisibleItemScrollOffset.toFloat()
    }
    val layout = layoutInfo
    val visibleItems = layout.visibleItemsInfo
    val itemZero = visibleItems.firstOrNull { it.index == 0 }
    if (itemZero != null) {
        return (-itemZero.offset.y).coerceAtLeast(0).toFloat()
    }
    if (visibleItems.isEmpty()) return 0f
    val nonZeroRows = visibleItems
        .filter { it.row >= 0 && it.size.height > 0 }
        .groupBy { it.row }
    val avgRowHeight = if (nonZeroRows.isNotEmpty()) {
        nonZeroRows.values.map { rowItems -> rowItems.maxOf { it.size.height } }.average().toFloat()
    } else {
        300f
    }
    val spacing = layout.mainAxisItemSpacing
    val rowStride = avgRowHeight + spacing
    val firstRowItem = visibleItems.firstOrNull { it.index == firstVisibleItemIndex } ?: visibleItems.first()
    val firstRow = firstRowItem.row.coerceAtLeast(1)
    return if (hasZeroHeightTopAnchor) {
        (firstRow - 1) * rowStride + spacing + firstVisibleItemScrollOffset
    } else {
        firstRow * rowStride + firstVisibleItemScrollOffset
    }
}

private suspend fun ScrollableState.runUpwardLaunch(viewportHeight: Float): Float {
    var endVelocity = 0f
    scroll(MutatePriority.Default) {
        val targetDistance = viewportHeight * SCROLL_TO_TOP_LAUNCH_VIEWPORT_FRACTION
        var elapsed = 0f
        var previousPos = 0f
        var lastFrameNanos = 0L
        while (elapsed < SCROLL_TO_TOP_LAUNCH_DURATION_SEC) {
            val dt = withFrameNanos { frameNanos ->
                if (lastFrameNanos == 0L) {
                    lastFrameNanos = frameNanos
                    0f
                } else {
                    val deltaSec = ((frameNanos - lastFrameNanos) / 1_000_000_000f)
                        .coerceIn(0f, SCROLL_TO_TOP_MAX_FRAME_DT_SEC)
                    lastFrameNanos = frameNanos
                    deltaSec
                }
            }
            if (dt <= 0f) continue
            elapsed = (elapsed + dt).coerceAtMost(SCROLL_TO_TOP_LAUNCH_DURATION_SEC)
            val fraction = elapsed / SCROLL_TO_TOP_LAUNCH_DURATION_SEC
            val currentPos = targetDistance * fraction * fraction
            val step = currentPos - previousPos
            previousPos = currentPos
            if (step > 0f) {
                val consumed = scrollBy(-step)
                endVelocity = consumed / dt
                if (abs(consumed) < 0.01f) break
            }
        }
    }
    return endVelocity
}

/**
 * 以临界阻尼二阶弹簧（ζ = 1，无过冲）驱动连续 `scrollBy` 平滑回顶。
 * 全程保持真实滚动增量传递，避免瞬移重置 `LazyLayoutItemAnimator` 引发的卡片重排闪烁。
 */
private suspend fun ScrollableState.animateSpringToTop(
    remainingDistanceProvider: () -> Float,
    isAtTopProvider: () -> Boolean,
    initialVelocityPxPerSec: Float,
    onRemainingDistancePx: (Float) -> Unit,
) {
    scroll(MutatePriority.Default) {
        val stiffness = SCROLL_TO_TOP_SPRING_OMEGA * SCROLL_TO_TOP_SPRING_OMEGA
        val damping = 2f * SCROLL_TO_TOP_SPRING_OMEGA
        var velocity = initialVelocityPxPerSec.coerceAtMost(0f)
        var lastFrameNanos = 0L

        while (!isAtTopProvider()) {
            val remaining = remainingDistanceProvider()
            if (remaining <= 1f) {
                if (remaining > 0f) scrollBy(-remaining.coerceAtLeast(1f))
                break
            }
            val dt = withFrameNanos { frameNanos ->
                if (lastFrameNanos == 0L) {
                    lastFrameNanos = frameNanos
                    0f
                } else {
                    val deltaSec = ((frameNanos - lastFrameNanos) / 1_000_000_000f)
                        .coerceIn(0f, SCROLL_TO_TOP_MAX_FRAME_DT_SEC)
                    lastFrameNanos = frameNanos
                    deltaSec
                }
            }
            if (dt <= 0f) continue

            val acceleration = -stiffness * remaining - damping * velocity
            velocity = (velocity + acceleration * dt).coerceAtMost(0f)
            val stepPx = (-velocity * dt)
                .coerceAtLeast(minOf(remaining, SCROLL_TO_TOP_MIN_LANDING_STEP_PX))
                .coerceAtMost(remaining)
            val consumed = scrollBy(-stepPx)
            onRemainingDistancePx(remainingDistanceProvider())
            if (abs(consumed) < 0.01f) break
        }
    }
    if (isAtTopProvider()) {
        onRemainingDistancePx(0f)
    }
}

@Composable
fun FloatingDockSurface(
    modifier: Modifier = Modifier,
    shape: Shape = DockShape,
    color: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    shadowLevel: AperireShadowLevel? = AperireShadowLevel.Floating,
    content: @Composable () -> Unit
) {
    val shadowModifier = if (shadowLevel != null) {
        Modifier.aperireDropShadow(shape = shape, level = shadowLevel)
    } else {
        Modifier
    }
    Surface(
        shape = shape,
        color = color,
        modifier = modifier
            .height(DockMetrics.Height)
            .then(shadowModifier)
    ) {
        content()
    }
}

@Composable
fun ExpressiveDockTabItem(
    icon: ImageVector,
    title: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onPressDown: (() -> Unit)? = null,
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }

    val selectionProgressState = animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "dock_tab_selection"
    )

    val colors = MaterialTheme.colorScheme
    val activeBg = colors.secondaryContainer
    val activeContent = colors.onSecondaryContainer
    val inactiveContent = colors.onSurfaceVariant

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(40.dp)
            .clip(PillShape)
            .drawBehind {
                val progress = selectionProgressState.value
                if (progress > 0f) {
                    drawRect(color = activeBg, alpha = progress)
                }
            }
            .onPressDownPrewarm(onPressDown)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = activeContent),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            )
            .padding(horizontal = 14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                painter = rememberVectorPainter(icon),
                contentDescription = title,
                tint = { lerp(inactiveContent, activeContent, selectionProgressState.value) },
                modifier = Modifier.size(22.dp)
            )

            AnimatedVisibility(
                visible = isSelected,
                enter = fadeIn() + expandHorizontally(),
                exit = fadeOut() + shrinkHorizontally()
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = activeContent,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
    }
}

@Preview(name = "Floating Dock - Light", showBackground = true)
@Composable
private fun FloatingDockPreview() {
    AperireTheme {
        var selectedIndex by remember { mutableIntStateOf(0) }
        Box(modifier = Modifier.padding(16.dp)) {
            FloatingDockSurface {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 12.dp)
                ) {
                    ExpressiveDockTabItem(
                        icon = Icons.Default.Book,
                        title = "书架",
                        isSelected = selectedIndex == 0,
                        onClick = { selectedIndex = 0 }
                    )
                    ExpressiveDockTabItem(
                        icon = Icons.Default.History,
                        title = "足迹",
                        isSelected = selectedIndex == 1,
                        onClick = { selectedIndex = 1 }
                    )
                    ExpressiveDockTabItem(
                        icon = Icons.Default.Settings,
                        title = "设置",
                        isSelected = selectedIndex == 2,
                        onClick = { selectedIndex = 2 }
                    )
                }
            }
        }
    }
}

@Preview(name = "Floating Dock - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FloatingDockDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        var selectedIndex by remember { mutableIntStateOf(1) }
        Box(modifier = Modifier.padding(16.dp)) {
            FloatingDockSurface {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 12.dp)
                ) {
                    ExpressiveDockTabItem(
                        icon = Icons.Default.Book,
                        title = "书架",
                        isSelected = selectedIndex == 0,
                        onClick = { selectedIndex = 0 }
                    )
                    ExpressiveDockTabItem(
                        icon = Icons.Default.History,
                        title = "足迹",
                        isSelected = selectedIndex == 1,
                        onClick = { selectedIndex = 1 }
                    )
                }
            }
        }
    }
}
