package com.dollchestra.aperire.ui.designsystem.kit

import android.os.SystemClock
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlin.math.abs
import kotlin.math.roundToInt

// region 1. 入口与契约

internal const val FAST_SCROLLER_THUMB_TEST_TAG = "aperire_fast_scroller_thumb"
internal const val FAST_SCROLLER_BUBBLE_TEST_TAG = "aperire_fast_scroller_bubble"

private val IdleThumbWidth = 5.dp
private val IdleThumbHeight = 44.dp
private val ActiveThumbWidth = 24.dp
private val ActiveThumbHeight = 48.dp
private val IdleThumbEndMargin = 4.dp
private val ActiveThumbEndMargin = 8.dp
private val ThumbHitWidth = 48.dp
private val ThumbHitVerticalSlop = 10.dp
private val TrackVerticalInset = 8.dp
private val HideSlideDistance = 16.dp
private val BubbleToThumbSpacing = 12.dp
private val BubbleMinSize = 48.dp
private val BubbleMaxWidth = 180.dp
private val BubbleHorizontalPadding = 16.dp
private val BubbleEnterOffset = 8.dp
private val ThumbIconSize = 16.dp
private val BubbleShape = RoundedCornerShape(
    topStart = 24.dp,
    bottomStart = 24.dp,
    topEnd = 24.dp,
    bottomEnd = 6.dp,
)

private const val IDLE_THUMB_ALPHA = 0.48f
private const val AUTO_HIDE_DELAY_MS = 1300L
private const val BUCKET_HAPTIC_THROTTLE_MS = 40L
private const val MIN_SCREENS_TO_ENABLE = 1.8f
private const val MIN_ROWS_TO_ENABLE = 4
private const val BOUNDARY_EPSILON = 0.001f
private const val VISIBILITY_EPSILON = 0.01f
private const val ICON_REVEAL_THRESHOLD = 0.25f
private const val BUBBLE_MIN_SCALE = 0.72f
private const val SECTION_HEADER_DEFAULT_HEIGHT_RATIO = 0.28f
private const val EXPANDED_GROUP_DEFAULT_HEIGHT_RATIO = 1.45f
private const val END_SNAP_CLAMP_OFFSET_PX = Int.MAX_VALUE / 4

enum class FastScrollItemKind {
    Standard,
    SectionHeader,
    ExpandedGroup,
}

/**
 * 统一抽象 `LazyGridState` 与 `LazyListState` 的快速滚动状态与双向定位契约。
 */
@Stable
interface AperireFastScrollState {
    val isScrollInProgress: Boolean
    val canShow: Boolean
    val scrollFraction: Float

    fun beginDragSession(startFraction: Float) {}
    fun endDragSession() {}
    fun resolveAnchorDataIndex(fraction: Float): Int
    suspend fun scrollToFraction(fraction: Float)
}

@Composable
fun rememberLazyListFastScrollState(
    listState: LazyListState,
    itemCount: Int,
    itemKindForIndex: (dataIndex: Int) -> FastScrollItemKind = { FastScrollItemKind.Standard },
    headerItemCount: Int = 0,
    topAnchorHeightPx: Float = 0f,
): AperireFastScrollState {
    val rowMap = remember(itemCount, itemKindForIndex) {
        buildFastScrollRowMap(
            itemCount = itemCount,
            columns = 1,
            itemKindForIndex = itemKindForIndex,
        )
    }
    return remember(listState, rowMap, headerItemCount, topAnchorHeightPx) {
        LazyListFastScrollState(
            listState = listState,
            rowMap = rowMap,
            headerItemCount = headerItemCount,
            explicitTopAnchorHeightPx = topAnchorHeightPx.coerceAtLeast(0f),
        )
    }
}

@Composable
fun rememberLazyGridFastScrollState(
    gridState: LazyGridState,
    itemCount: Int,
    columns: Int,
    isFullSpanItem: (dataIndex: Int) -> Boolean = { false },
    headerItemCount: Int = 0,
    topAnchorHeightPx: Float = 0f,
): AperireFastScrollState {
    val safeColumns = columns.coerceAtLeast(1)
    val rowMap = remember(itemCount, safeColumns, isFullSpanItem) {
        buildFastScrollRowMap(
            itemCount = itemCount,
            columns = safeColumns,
            itemKindForIndex = { index ->
                if (isFullSpanItem(index)) FastScrollItemKind.SectionHeader else FastScrollItemKind.Standard
            },
        )
    }
    return remember(gridState, rowMap, headerItemCount, topAnchorHeightPx) {
        LazyGridFastScrollState(
            gridState = gridState,
            rowMap = rowMap,
            headerItemCount = headerItemCount,
            explicitTopAnchorHeightPx = topAnchorHeightPx.coerceAtLeast(0f),
        )
    }
}

@Stable
private class FastScrollerController {
    var isVisible by mutableStateOf(false)
    var isDragging by mutableStateOf(false)
    var dragFraction by mutableFloatStateOf(0f)
    var frozenHitAnchorY by mutableIntStateOf(0)
    var lastPlacedHitAnchorY: Int = 0
    var containerSize by mutableStateOf(IntSize.Zero)
    var cachedBubbleLabel by mutableStateOf("")
    var lastBucketLabel by mutableStateOf<String?>(null)
    var lastHapticTimeMs by mutableLongStateOf(0L)

    fun startDrag(startFraction: Float, hitAnchorY: Int) {
        frozenHitAnchorY = hitAnchorY
        isDragging = true
        isVisible = true
        dragFraction = startFraction
        lastHapticTimeMs = SystemClock.uptimeMillis()
    }

    fun endDrag(): Boolean {
        if (!isDragging) return false
        isDragging = false
        return true
    }

    fun effectiveFraction(stateFraction: Float): Float =
        (if (isDragging) dragFraction else stateFraction).coerceIn(0f, 1f)

    fun computeThumbCenterYPx(
        trackTopPx: Float,
        trackBottomInsetPx: Float,
        referenceThumbHeightPx: Float,
        stateFraction: Float,
    ): Float {
        val trackBottom = (containerSize.height - trackBottomInsetPx).coerceAtLeast(trackTopPx)
        val scrollableSpan = (trackBottom - trackTopPx - referenceThumbHeightPx).coerceAtLeast(0f)
        return trackTopPx + scrollableSpan * effectiveFraction(stateFraction) + referenceThumbHeightPx * 0.5f
    }

    fun isInteractive(canShow: Boolean, visibilityProgress: Float): Boolean =
        canShow && (isVisible || isDragging || visibilityProgress > VISIBILITY_EPSILON)

    fun shouldTriggerBucketHaptic(newLabel: String?): Boolean {
        if (!isDragging) {
            lastBucketLabel = null
            return false
        }
        val changed = newLabel != null && lastBucketLabel != null && newLabel != lastBucketLabel
        if (newLabel != null) {
            lastBucketLabel = newLabel
        }
        if (!changed) return false
        val now = SystemClock.uptimeMillis()
        if (now - lastHapticTimeMs < BUCKET_HAPTIC_THROTTLE_MS) return false
        lastHapticTimeMs = now
        return true
    }
}

@Stable
private data class FastScrollerMotionProgress(
    val visibility: Float,
    val drag: Float,
    val bubble: Float,
)

@Composable
private fun rememberFastScrollerMotionProgress(
    canShow: Boolean,
    isVisible: Boolean,
    isDragging: Boolean,
    hasActiveLabel: Boolean,
): FastScrollerMotionProgress {
    val visibility by animateFloatAsState(
        targetValue = if (isVisible && canShow) 1f else 0f,
        animationSpec = MotionTokens.SnappyNoBounceFloat,
        label = "fast_scroller_visibility",
    )
    val drag by animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = if (isDragging) MotionTokens.BouncyInteractiveFloat else MotionTokens.SnappyNoBounceFloat,
        label = "fast_scroller_drag_morph",
    )
    val showBubble = isDragging && hasActiveLabel
    val bubble by animateFloatAsState(
        targetValue = if (showBubble) 1f else 0f,
        animationSpec = if (showBubble) MotionTokens.BouncyInteractiveFloat else MotionTokens.SnappyNoBounceFloat,
        label = "fast_scroller_bubble",
    )
    return FastScrollerMotionProgress(visibility = visibility, drag = drag, bubble = bubble)
}

/**
 * MD3E 意图驱动双态变形快速滚动手柄覆盖层：
 * 浏览滚动时贴右轻显现细胶囊，抓取拖拽时弹簧展宽为高亮悬浮握把并弹出左侧水滴指向索引气泡。
 */
@Composable
fun AperireFastScrollerOverlay(
    state: AperireFastScrollState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    trackPadding: PaddingValues = PaddingValues(0.dp),
    labelForIndex: ((dataIndex: Int) -> String?)? = null,
    onDraggingChange: (Boolean) -> Unit = {},
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    val controller = remember { FastScrollerController() }
    val currentState by rememberUpdatedState(state)
    val currentOnDraggingChange by rememberUpdatedState(onDraggingChange)
    val canShow = enabled && state.canShow

    FastScrollerLifecycleEffects(
        state = state,
        controller = controller,
        canShow = canShow,
        onDraggingChange = { currentOnDraggingChange(it) },
    )

    val rawLabel = resolveActiveBubbleLabel(
        state = state,
        controller = controller,
        canShow = canShow,
        labelForIndex = labelForIndex,
    )
    val displayBubbleLabel = rawLabel ?: controller.cachedBubbleLabel
    val motion = rememberFastScrollerMotionProgress(
        canShow = canShow,
        isVisible = controller.isVisible,
        isDragging = controller.isDragging,
        hasActiveLabel = !rawLabel.isNullOrBlank(),
    )

    val trackTopPx = with(density) { (trackPadding.calculateTopPadding() + TrackVerticalInset).toPx() }
    val trackBottomInsetPx = with(density) { (trackPadding.calculateBottomPadding() + TrackVerticalInset).toPx() }
    val activeThumbHeightPx = with(density) { ActiveThumbHeight.toPx() }

    val currentTrackTopPx by rememberUpdatedState(trackTopPx)
    val currentTrackBottomInsetPx by rememberUpdatedState(trackBottomInsetPx)

    val thumbCenterYPxProvider: () -> Float = {
        controller.computeThumbCenterYPx(
            trackTopPx = trackTopPx,
            trackBottomInsetPx = trackBottomInsetPx,
            referenceThumbHeightPx = activeThumbHeightPx,
            stateFraction = state.scrollFraction,
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                if (controller.containerSize != size) {
                    controller.containerSize = size
                }
            }
    ) {
        if (!controller.isInteractive(canShow, motion.visibility)) return@Box

        FastScrollerHitAnchor(
            excludeSystemGesture = controller.isVisible || controller.isDragging,
            isDragging = controller.isDragging,
            frozenHitAnchorY = controller.frozenHitAnchorY,
            onPlacedHitAnchorY = { controller.lastPlacedHitAnchorY = it },
            containerHeightPxProvider = { controller.containerSize.height.toFloat() },
            trackTopPxProvider = { currentTrackTopPx },
            trackBottomInsetPxProvider = { currentTrackBottomInsetPx },
            currentFractionProvider = { controller.effectiveFraction(currentState.scrollFraction) },
            thumbHeightPx = activeThumbHeightPx,
            thumbCenterYPxProvider = thumbCenterYPxProvider,
            onDragStart = { startFraction ->
                currentState.beginDragSession(startFraction)
                controller.startDrag(startFraction = startFraction, hitAnchorY = controller.lastPlacedHitAnchorY)
                currentOnDraggingChange(true)
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            },
            onDragFractionChange = { controller.dragFraction = it },
            onDragEnd = {
                currentState.endDragSession()
                if (controller.endDrag()) {
                    currentOnDraggingChange(false)
                }
            },
        )

        FastScrollerThumb(
            visibilityProgress = motion.visibility,
            dragProgress = motion.drag,
            isDark = isDark,
            thumbCenterYPxProvider = thumbCenterYPxProvider,
        )

        if (motion.bubble > VISIBILITY_EPSILON && displayBubbleLabel.isNotEmpty()) {
            FastScrollerBubble(
                label = displayBubbleLabel,
                bubbleProgress = motion.bubble,
                isDark = isDark,
                trackTopPx = trackTopPx,
                trackBottomPx = (controller.containerSize.height - trackBottomInsetPx).coerceAtLeast(trackTopPx),
                thumbCenterYPxProvider = thumbCenterYPxProvider,
            )
        }
    }
}

// endregion

// region 2. 视觉握把、气泡与交互手势

@Composable
private fun FastScrollerLifecycleEffects(
    state: AperireFastScrollState,
    controller: FastScrollerController,
    canShow: Boolean,
    onDraggingChange: (Boolean) -> Unit,
) {
    val currentOnDraggingChange by rememberUpdatedState(onDraggingChange)

    LaunchedEffect(canShow, controller) {
        if (!canShow) {
            controller.isVisible = false
            state.endDragSession()
            if (controller.endDrag()) {
                currentOnDraggingChange(false)
            }
        }
    }

    LaunchedEffect(canShow, state, controller) {
        if (!canShow) {
            controller.isVisible = false
            return@LaunchedEffect
        }
        var lastFraction = state.scrollFraction
        snapshotFlow {
            Triple(state.isScrollInProgress, controller.isDragging, state.scrollFraction)
        }
            .distinctUntilChanged()
            .collectLatest { (scrolling, dragging, fraction) ->
                val moved = abs(fraction - lastFraction) > BOUNDARY_EPSILON
                lastFraction = fraction
                if (scrolling || dragging) {
                    controller.isVisible = true
                } else {
                    if (moved) {
                        controller.isVisible = true
                    }
                    if (controller.isVisible) {
                        delay(AUTO_HIDE_DELAY_MS)
                        controller.isVisible = false
                    }
                }
            }
    }

    // 单协程节流驱动底层 Lazy 容器滚动，避免高刷屏拖拽产生协程堆积与互抢锁。
    LaunchedEffect(state, controller) {
        snapshotFlow { if (controller.isDragging) controller.dragFraction else null }
            .filterNotNull()
            .conflate()
            .collect { targetFraction ->
                state.scrollToFraction(targetFraction)
            }
    }
}

@Composable
private fun resolveActiveBubbleLabel(
    state: AperireFastScrollState,
    controller: FastScrollerController,
    canShow: Boolean,
    labelForIndex: ((dataIndex: Int) -> String?)?,
): String? {
    val haptic = LocalHapticFeedback.current
    val activeDataIndex by remember(state, controller) {
        derivedStateOf {
            if (controller.isDragging) state.resolveAnchorDataIndex(controller.dragFraction) else -1
        }
    }
    val rawLabel = if (canShow && activeDataIndex >= 0) {
        labelForIndex?.invoke(activeDataIndex)?.takeIf { it.isNotBlank() }
    } else {
        null
    }
    SideEffect {
        if (!rawLabel.isNullOrBlank()) {
            controller.cachedBubbleLabel = rawLabel
        }
    }
    LaunchedEffect(controller.isDragging, rawLabel, controller) {
        if (controller.shouldTriggerBucketHaptic(rawLabel)) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    return rawLabel
}

@Composable
private fun BoxScope.FastScrollerHitAnchor(
    excludeSystemGesture: Boolean,
    isDragging: Boolean,
    frozenHitAnchorY: Int,
    onPlacedHitAnchorY: (Int) -> Unit,
    containerHeightPxProvider: () -> Float,
    trackTopPxProvider: () -> Float,
    trackBottomInsetPxProvider: () -> Float,
    currentFractionProvider: () -> Float,
    thumbHeightPx: Float,
    thumbCenterYPxProvider: () -> Float,
    onDragStart: (startFraction: Float) -> Unit,
    onDragFractionChange: (Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    // 拖拽期间冻结本节点偏移使局部坐标系保持绝对静止，彻底切断 offset <-> pointerInput 滞后抽搐反馈环。
    val exclusionModifier = if (excludeSystemGesture) Modifier.systemGestureExclusion() else Modifier
    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .offset {
                val y = if (isDragging) {
                    frozenHitAnchorY
                } else {
                    val halfHitPx = (ActiveThumbHeight * 0.5f + ThumbHitVerticalSlop).toPx()
                    (thumbCenterYPxProvider() - halfHitPx).roundToInt().coerceAtLeast(0)
                        .also(onPlacedHitAnchorY)
                }
                IntOffset(0, y)
            }
            .size(width = ThumbHitWidth, height = ActiveThumbHeight + ThumbHitVerticalSlop * 2)
            .then(exclusionModifier)
            .fastScrollerThumbDragGesture(
                containerHeightPxProvider = containerHeightPxProvider,
                trackTopPxProvider = trackTopPxProvider,
                trackBottomInsetPxProvider = trackBottomInsetPxProvider,
                currentFractionProvider = currentFractionProvider,
                thumbHeightPx = thumbHeightPx,
                onDragStart = onDragStart,
                onDragFractionChange = onDragFractionChange,
                onDragEnd = onDragEnd,
            )
            .testTag(FAST_SCROLLER_THUMB_TEST_TAG),
    )
}

@Composable
private fun BoxScope.FastScrollerThumb(
    visibilityProgress: Float,
    dragProgress: Float,
    isDark: Boolean,
    thumbCenterYPxProvider: () -> Float,
) {
    val colors = MaterialTheme.colorScheme
    val thumbShadow = AperireShadowLevel.Floating
    val clampedDrag = dragProgress.coerceIn(0f, 1f)
    val thumbWidthDp = lerp(IdleThumbWidth, ActiveThumbWidth, clampedDrag)
    val thumbHeightDp = lerp(IdleThumbHeight, ActiveThumbHeight, clampedDrag)
    val thumbEndMarginDp = lerp(IdleThumbEndMargin, ActiveThumbEndMargin, clampedDrag)
    val thumbColor = lerp(
        colors.onSurfaceVariant.copy(alpha = IDLE_THUMB_ALPHA),
        colors.primary,
        clampedDrag,
    )
    val iconAlpha = ((dragProgress - ICON_REVEAL_THRESHOLD) / (1f - ICON_REVEAL_THRESHOLD)).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .graphicsLayer {
                val bleedTopPx = thumbShadow.bleedTop.toPx()
                val bleedEndPx = thumbShadow.bleedHorizontal.toPx()
                val clampedVis = visibilityProgress.coerceIn(0f, 1f)
                val slideOutPx = HideSlideDistance.toPx() * (1f - clampedVis)
                val thumbTopPx = thumbCenterYPxProvider() - thumbHeightDp.toPx() * 0.5f
                translationX = bleedEndPx - thumbEndMarginDp.toPx() + slideOutPx
                translationY = thumbTopPx - bleedTopPx
                alpha = clampedVis
            }
            .padding(thumbShadow.bleedInsets),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .width(thumbWidthDp)
                .height(thumbHeightDp)
                .aperireDropShadow(
                    shape = PillShape,
                    level = thumbShadow,
                    isDark = isDark,
                    alpha = clampedDrag,
                )
                .clip(PillShape)
                .background(thumbColor),
        ) {
            if (iconAlpha > VISIBILITY_EPSILON) {
                Icon(
                    imageVector = Icons.Rounded.UnfoldMore,
                    contentDescription = null,
                    tint = colors.onPrimary,
                    modifier = Modifier
                        .size(ThumbIconSize)
                        .graphicsLayer {
                            alpha = iconAlpha
                            val scale = lerp(0.6f, 1f, iconAlpha)
                            scaleX = scale
                            scaleY = scale
                        },
                )
            }
        }
    }
}

@Composable
private fun BoxScope.FastScrollerBubble(
    label: String,
    bubbleProgress: Float,
    isDark: Boolean,
    trackTopPx: Float,
    trackBottomPx: Float,
    thumbCenterYPxProvider: () -> Float,
) {
    val colors = MaterialTheme.colorScheme
    val bubbleShadow = AperireShadowLevel.Panel
    val isSingleGlyph = label.length <= 2

    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .graphicsLayer {
                val thumbCenterY = thumbCenterYPxProvider()
                val bubbleH = size.height
                val bleedTopPx = bubbleShadow.bleedTop.toPx()
                val bleedBottomPx = bubbleShadow.bleedBottom.toPx()
                val innerBubbleH = (bubbleH - bleedTopPx - bleedBottomPx).coerceAtLeast(0f)
                val minY = trackTopPx - bleedTopPx
                val maxY = (trackBottomPx - innerBubbleH - bleedTopPx).coerceAtLeast(minY)
                val desiredY = (thumbCenterY - bleedTopPx - innerBubbleH * 0.5f).coerceIn(minY, maxY)

                val clampedProgress = bubbleProgress.coerceIn(0f, 1f)
                val endAnchorPx = ActiveThumbEndMargin.toPx() +
                    ActiveThumbWidth.toPx() +
                    BubbleToThumbSpacing.toPx() -
                    bubbleShadow.bleedHorizontal.toPx()
                val enterShiftPx = BubbleEnterOffset.toPx() * (1f - clampedProgress)

                translationX = -endAnchorPx + enterShiftPx
                translationY = desiredY
                val scale = lerp(BUBBLE_MIN_SCALE, 1f, bubbleProgress)
                scaleX = scale
                scaleY = scale
                alpha = clampedProgress
                transformOrigin = TransformOrigin(1f, 0.5f)
            }
            .padding(bubbleShadow.bleedInsets)
            .semantics(mergeDescendants = true) {}
            .testTag(FAST_SCROLLER_BUBBLE_TEST_TAG),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .height(BubbleMinSize)
                .defaultMinSize(minWidth = BubbleMinSize)
                .widthIn(max = BubbleMaxWidth)
                .aperireDropShadow(
                    shape = BubbleShape,
                    level = bubbleShadow,
                    isDark = isDark,
                )
                .clip(BubbleShape)
                .background(colors.primaryContainer)
                // animateContentSize 内置 clipToBounds，必须置于阴影与背景之后，仅裁切文字内容。
                .animateContentSize(animationSpec = MotionTokens.SnappyNoBounceIntSize)
                .padding(horizontal = if (isSingleGlyph) 10.dp else BubbleHorizontalPadding),
        ) {
            Text(
                text = label,
                style = if (isSingleGlyph) {
                    MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                } else {
                    MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                },
                color = colors.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun Modifier.fastScrollerThumbDragGesture(
    containerHeightPxProvider: () -> Float,
    trackTopPxProvider: () -> Float,
    trackBottomInsetPxProvider: () -> Float,
    currentFractionProvider: () -> Float,
    thumbHeightPx: Float,
    onDragStart: (startFraction: Float) -> Unit,
    onDragFractionChange: (Float) -> Unit,
    onDragEnd: () -> Unit,
): Modifier = pointerInput(thumbHeightPx) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        down.consume()

        val startFraction = currentFractionProvider().coerceIn(0f, 1f)
        val downLocalY = down.position.y
        onDragStart(startFraction)

        try {
            val pointerId = down.id
            var tracking = true
            while (tracking) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == pointerId }
                    ?: event.changes.firstOrNull()
                if (change == null || !change.pressed) {
                    change?.consume()
                    tracking = false
                } else {
                    change.consume()
                    val containerH = containerHeightPxProvider()
                    val topBound = trackTopPxProvider()
                    val bottomBound = (containerH - trackBottomInsetPxProvider()).coerceAtLeast(topBound)
                    val spanPx = (bottomBound - topBound - thumbHeightPx).coerceAtLeast(1f)
                    val dragDeltaY = change.position.y - downLocalY
                    onDragFractionChange((startFraction + dragDeltaY / spanPx).coerceIn(0f, 1f))
                }
            }
        } finally {
            onDragEnd()
        }
    }
}

// endregion

// region 3. 行级映射与分段锚定绝对滚动状态

internal data class FastScrollRowMap(
    val itemCount: Int,
    val rowCount: Int,
    val rowFirstDataIndex: IntArray,
    val dataIndexToRow: IntArray,
    val rowKind: Array<FastScrollItemKind>,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FastScrollRowMap) return false
        return itemCount == other.itemCount &&
            rowCount == other.rowCount &&
            rowFirstDataIndex.contentEquals(other.rowFirstDataIndex) &&
            dataIndexToRow.contentEquals(other.dataIndexToRow) &&
            rowKind.contentEquals(other.rowKind)
    }

    override fun hashCode(): Int {
        var result = itemCount
        result = 31 * result + rowCount
        result = 31 * result + rowFirstDataIndex.contentHashCode()
        result = 31 * result + dataIndexToRow.contentHashCode()
        result = 31 * result + rowKind.contentHashCode()
        return result
    }
}

internal fun buildFastScrollRowMap(
    itemCount: Int,
    columns: Int,
    itemKindForIndex: (Int) -> FastScrollItemKind,
): FastScrollRowMap {
    if (itemCount <= 0) {
        return FastScrollRowMap(
            itemCount = 0,
            rowCount = 0,
            rowFirstDataIndex = IntArray(0),
            dataIndexToRow = IntArray(0),
            rowKind = emptyArray(),
        )
    }
    val safeColumns = columns.coerceAtLeast(1)
    if (safeColumns == 1) {
        val indices = IntArray(itemCount) { it }
        val kinds = Array(itemCount) { itemKindForIndex(it) }
        return FastScrollRowMap(
            itemCount = itemCount,
            rowCount = itemCount,
            rowFirstDataIndex = indices,
            dataIndexToRow = indices,
            rowKind = kinds,
        )
    }

    val rowStarts = ArrayList<Int>(itemCount / safeColumns + 4)
    val rowKinds = ArrayList<FastScrollItemKind>(itemCount / safeColumns + 4)
    val dataToRow = IntArray(itemCount)
    var currentRow = -1
    var colCursor = 0

    for (index in 0 until itemCount) {
        val kind = itemKindForIndex(index)
        if (kind == FastScrollItemKind.SectionHeader) {
            currentRow++
            rowStarts.add(index)
            rowKinds.add(FastScrollItemKind.SectionHeader)
            dataToRow[index] = currentRow
            colCursor = 0
        } else {
            if (colCursor == 0) {
                currentRow++
                rowStarts.add(index)
                rowKinds.add(FastScrollItemKind.Standard)
            }
            dataToRow[index] = currentRow
            colCursor++
            if (colCursor >= safeColumns) {
                colCursor = 0
            }
        }
    }

    return FastScrollRowMap(
        itemCount = itemCount,
        rowCount = rowStarts.size,
        rowFirstDataIndex = IntArray(rowStarts.size) { rowStarts[it] },
        dataIndexToRow = dataToRow,
        rowKind = rowKinds.toTypedArray(),
    )
}

internal data class LockedDragGeometry(
    val rowTopOffsetsPx: FloatArray,
    val beforePaddingPx: Float,
    val afterPaddingPx: Float,
    val viewportHeightPx: Float,
    val totalContentPx: Float,
    val maxScrollPx: Float,
    val anchorFraction: Float = 0f,
    val anchorScrollPx: Float = 0f,
) {
    val topAnchorHeightPx: Float
        get() = rowTopOffsetsPx.firstOrNull() ?: 0f

    fun withDragAnchor(
        startFraction: Float,
        rawCurrentScrollPx: Float,
        canScrollBackward: Boolean,
        canScrollForward: Boolean,
    ): LockedDragGeometry {
        val safeScroll = rawCurrentScrollPx.coerceAtLeast(0f)
        return when {
            !canScrollBackward -> copy(
                anchorFraction = 0f,
                anchorScrollPx = 0f,
            )
            !canScrollForward -> {
                val calibratedMax = safeScroll.coerceAtLeast(1f)
                copy(
                    maxScrollPx = calibratedMax,
                    anchorFraction = 1f,
                    anchorScrollPx = calibratedMax,
                )
            }
            else -> {
                val clampedFraction = startFraction.coerceIn(0f, 1f)
                val calibratedMax = maxOf(maxScrollPx, safeScroll + 1f)
                copy(
                    maxScrollPx = calibratedMax,
                    anchorFraction = clampedFraction,
                    anchorScrollPx = safeScroll.coerceIn(0f, calibratedMax),
                )
            }
        }
    }

    /**
     * 起拖锚定分段线性映射：保证起拖点零跳变、向两端严格单调且绝不产生反向滚或死区。
     */
    fun targetScrollPxForFraction(fraction: Float): Float {
        val f = fraction.coerceIn(0f, 1f)
        if (f <= BOUNDARY_EPSILON) return 0f
        if (f >= 1f - BOUNDARY_EPSILON) return maxScrollPx
        return when {
            anchorFraction <= BOUNDARY_EPSILON -> f * maxScrollPx
            anchorFraction >= 1f - BOUNDARY_EPSILON -> f * anchorScrollPx
            f <= anchorFraction -> (f / anchorFraction) * anchorScrollPx
            else -> anchorScrollPx + ((f - anchorFraction) / (1f - anchorFraction)) * (maxScrollPx - anchorScrollPx)
        }
    }

    fun locateRowForScrollPx(scrollPx: Float): Pair<Int, Int> {
        val rowCount = (rowTopOffsetsPx.size - 1).coerceAtLeast(0)
        if (rowCount == 0) return 0 to 0
        val clamped = scrollPx.coerceIn(0f, rowTopOffsetsPx[rowCount])
        var low = 0
        var high = rowCount - 1
        while (low < high) {
            val mid = (low + high + 1) ushr 1
            if (rowTopOffsetsPx[mid] <= clamped) {
                low = mid
            } else {
                high = mid - 1
            }
        }
        val inRowOffset = (clamped - rowTopOffsetsPx[low]).roundToInt().coerceAtLeast(0)
        return low to inRowOffset
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LockedDragGeometry) return false
        return rowTopOffsetsPx.contentEquals(other.rowTopOffsetsPx) &&
            beforePaddingPx == other.beforePaddingPx &&
            afterPaddingPx == other.afterPaddingPx &&
            viewportHeightPx == other.viewportHeightPx &&
            totalContentPx == other.totalContentPx &&
            maxScrollPx == other.maxScrollPx &&
            anchorFraction == other.anchorFraction &&
            anchorScrollPx == other.anchorScrollPx
    }

    override fun hashCode(): Int {
        var result = rowTopOffsetsPx.contentHashCode()
        result = 31 * result + beforePaddingPx.hashCode()
        result = 31 * result + afterPaddingPx.hashCode()
        result = 31 * result + viewportHeightPx.hashCode()
        result = 31 * result + totalContentPx.hashCode()
        result = 31 * result + maxScrollPx.hashCode()
        result = 31 * result + anchorFraction.hashCode()
        result = 31 * result + anchorScrollPx.hashCode()
        return result
    }
}

internal fun buildLockedDragGeometry(
    rowMap: FastScrollRowMap,
    topAnchorStepPx: Float,
    standardRowStepPx: Float,
    sectionRowStepPx: Float,
    expandedGroupRowStepPx: Float = standardRowStepPx,
    mainAxisSpacingPx: Float = 0f,
    beforePaddingPx: Float,
    afterPaddingPx: Float,
    viewportHeightPx: Float,
): LockedDragGeometry {
    val safeStandardStep = standardRowStepPx.coerceAtLeast(1f)
    val safeSectionStep = sectionRowStepPx.coerceAtLeast(1f)
    val safeGroupStep = expandedGroupRowStepPx.coerceAtLeast(1f)
    val prefix = FloatArray(rowMap.rowCount + 1)
    prefix[0] = topAnchorStepPx.coerceAtLeast(0f)
    for (r in 0 until rowMap.rowCount) {
        val step = when (rowMap.rowKind.getOrElse(r) { FastScrollItemKind.Standard }) {
            FastScrollItemKind.Standard -> safeStandardStep
            FastScrollItemKind.SectionHeader -> safeSectionStep
            FastScrollItemKind.ExpandedGroup -> safeGroupStep
        }
        prefix[r + 1] = prefix[r] + step
    }
    val trailingSpacing = if (rowMap.rowCount > 0) mainAxisSpacingPx.coerceAtLeast(0f) else 0f
    val contentBodyPx = (prefix[rowMap.rowCount] - trailingSpacing).coerceAtLeast(0f)
    val totalContent = beforePaddingPx.coerceAtLeast(0f) + contentBodyPx + afterPaddingPx.coerceAtLeast(0f)
    val safeViewport = viewportHeightPx.coerceAtLeast(1f)
    val maxScroll = (totalContent - safeViewport).coerceAtLeast(1f)
    return LockedDragGeometry(
        rowTopOffsetsPx = prefix,
        beforePaddingPx = beforePaddingPx.coerceAtLeast(0f),
        afterPaddingPx = afterPaddingPx.coerceAtLeast(0f),
        viewportHeightPx = safeViewport,
        totalContentPx = totalContent,
        maxScrollPx = maxScroll,
    )
}

private data class ScrollSnapshotMetrics(
    val canShow: Boolean,
    val fraction: Float,
    val geometry: LockedDragGeometry?,
    val firstDataRow: Int,
    val firstRowOffsetY: Int,
)

private class StepHeightEstimateCache {
    var standardStepPx: Float = 0f
    var sectionStepPx: Float = 0f
    var expandedGroupStepPx: Float = 0f

    fun resolveSteps(
        standardSum: Float,
        standardCount: Int,
        sectionSum: Float,
        sectionCount: Int,
        groupSum: Float,
        groupCount: Int,
    ): Triple<Float, Float, Float> {
        val standard = if (standardCount > 0) {
            (standardSum / standardCount).also { standardStepPx = it }
        } else if (standardStepPx > 0f) {
            standardStepPx
        } else if (groupCount > 0) {
            (groupSum / groupCount / EXPANDED_GROUP_DEFAULT_HEIGHT_RATIO).coerceAtLeast(1f)
        } else {
            1f
        }
        val section = if (sectionCount > 0) {
            (sectionSum / sectionCount).also { sectionStepPx = it }
        } else if (sectionStepPx > 0f) {
            sectionStepPx
        } else {
            standard * SECTION_HEADER_DEFAULT_HEIGHT_RATIO
        }
        val group = if (groupCount > 0) {
            (groupSum / groupCount).also { expandedGroupStepPx = it }
        } else if (expandedGroupStepPx > 0f) {
            expandedGroupStepPx
        } else {
            standard * EXPANDED_GROUP_DEFAULT_HEIGHT_RATIO
        }
        return Triple(standard.coerceAtLeast(1f), section.coerceAtLeast(1f), group.coerceAtLeast(1f))
    }
}

@Stable
private class LazyListFastScrollState(
    private val listState: LazyListState,
    private val rowMap: FastScrollRowMap,
    private val headerItemCount: Int,
    private val explicitTopAnchorHeightPx: Float,
) : AperireFastScrollState {

    private val stepCache = StepHeightEstimateCache()
    private var lockedGeometry: LockedDragGeometry? = null

    private val metrics by derivedStateOf {
        val layoutInfo = listState.layoutInfo
        val viewportHeight = layoutInfo.viewportSize.height.coerceAtLeast(1).toFloat()
        val canScroll = listState.canScrollForward || listState.canScrollBackward

        if (rowMap.rowCount == 0 || !canScroll) {
            return@derivedStateOf ScrollSnapshotMetrics(
                canShow = false,
                fraction = 0f,
                geometry = null,
                firstDataRow = 0,
                firstRowOffsetY = 0,
            )
        }

        val spacing = layoutInfo.mainAxisItemSpacing.coerceAtLeast(0).toFloat()
        var measuredTopAnchorStep = -1f
        var firstDataRow = -1
        var firstRowOffsetY = 0
        var standardSum = 0f
        var standardCount = 0
        var sectionSum = 0f
        var sectionCount = 0
        var groupSum = 0f
        var groupCount = 0

        for (info in layoutInfo.visibleItemsInfo) {
            if (info.index < headerItemCount) {
                measuredTopAnchorStep = (info.size + spacing).coerceAtLeast(0f)
            } else {
                val dataIdx = info.index - headerItemCount
                if (dataIdx in 0 until rowMap.itemCount) {
                    val itemStep = info.size.coerceAtLeast(1) + spacing
                    if (firstDataRow == -1) {
                        firstDataRow = dataIdx
                        firstRowOffsetY = info.offset
                    }
                    when (rowMap.rowKind[dataIdx]) {
                        FastScrollItemKind.Standard -> {
                            standardSum += itemStep
                            standardCount++
                        }
                        FastScrollItemKind.SectionHeader -> {
                            sectionSum += itemStep
                            sectionCount++
                        }
                        FastScrollItemKind.ExpandedGroup -> {
                            groupSum += itemStep
                            groupCount++
                        }
                    }
                }
            }
        }

        if (firstDataRow == -1) {
            return@derivedStateOf ScrollSnapshotMetrics(
                canShow = false,
                fraction = 0f,
                geometry = null,
                firstDataRow = 0,
                firstRowOffsetY = 0,
            )
        }

        val topAnchorStep = when {
            headerItemCount <= 0 -> 0f
            measuredTopAnchorStep >= 0f -> measuredTopAnchorStep
            else -> explicitTopAnchorHeightPx + spacing
        }
        val (standardStep, sectionStep, groupStep) = stepCache.resolveSteps(
            standardSum = standardSum,
            standardCount = standardCount,
            sectionSum = sectionSum,
            sectionCount = sectionCount,
            groupSum = groupSum,
            groupCount = groupCount,
        )

        val geometry = lockedGeometry ?: buildLockedDragGeometry(
            rowMap = rowMap,
            topAnchorStepPx = topAnchorStep,
            standardRowStepPx = standardStep,
            sectionRowStepPx = sectionStep,
            expandedGroupRowStepPx = groupStep,
            mainAxisSpacingPx = spacing,
            beforePaddingPx = layoutInfo.beforeContentPadding.toFloat(),
            afterPaddingPx = layoutInfo.afterContentPadding.toFloat(),
            viewportHeightPx = viewportHeight,
        )

        val currentScrollPx = (geometry.rowTopOffsetsPx[firstDataRow] - firstRowOffsetY).coerceIn(0f, geometry.maxScrollPx)
        val fraction = computePixelScrollFraction(
            canScrollBackward = listState.canScrollBackward,
            canScrollForward = listState.canScrollForward,
            currentScrollPx = currentScrollPx,
            maxScrollPx = geometry.maxScrollPx,
        )
        val canShow = rowMap.rowCount >= MIN_ROWS_TO_ENABLE &&
            geometry.totalContentPx >= geometry.viewportHeightPx * MIN_SCREENS_TO_ENABLE

        ScrollSnapshotMetrics(
            canShow = canShow,
            fraction = fraction,
            geometry = geometry,
            firstDataRow = firstDataRow,
            firstRowOffsetY = firstRowOffsetY,
        )
    }

    override val isScrollInProgress: Boolean
        get() = listState.isScrollInProgress

    override val canShow: Boolean
        get() = metrics.canShow

    override val scrollFraction: Float
        get() = metrics.fraction

    override fun beginDragSession(startFraction: Float) {
        val snap = metrics
        val geom = snap.geometry ?: return
        val rawCurrentScrollPx = (geom.rowTopOffsetsPx[snap.firstDataRow] - snap.firstRowOffsetY).coerceAtLeast(0f)
        lockedGeometry = geom.withDragAnchor(
            startFraction = startFraction,
            rawCurrentScrollPx = rawCurrentScrollPx,
            canScrollBackward = listState.canScrollBackward,
            canScrollForward = listState.canScrollForward,
        )
    }

    override fun endDragSession() {
        lockedGeometry = null
    }

    override fun resolveAnchorDataIndex(fraction: Float): Int {
        if (rowMap.itemCount <= 0) return 0
        val clamped = fraction.coerceIn(0f, 1f)
        if (clamped <= BOUNDARY_EPSILON) return 0
        if (clamped >= 1f - BOUNDARY_EPSILON) return rowMap.itemCount - 1

        val layoutInfo = listState.layoutInfo
        val contentHeight = (layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding).toFloat().coerceAtLeast(1f)
        val sampleY = lerp(0f, contentHeight, clamped)

        var bestIndex = -1
        var bestDistance = Float.MAX_VALUE
        for (info in layoutInfo.visibleItemsInfo) {
            val dataIdx = info.index - headerItemCount
            if (dataIdx !in 0 until rowMap.itemCount) continue
            val top = info.offset.toFloat()
            val bottom = top + info.size.coerceAtLeast(1).toFloat()
            if (sampleY in top..bottom) {
                return dataIdx
            }
            val dist = if (sampleY < top) top - sampleY else sampleY - bottom
            if (dist < bestDistance) {
                bestDistance = dist
                bestIndex = dataIdx
            }
        }
        if (bestIndex >= 0) return bestIndex
        val geom = lockedGeometry ?: metrics.geometry ?: return 0
        return resolveDataIndexForPixelFraction(rowMap, geom, clamped)
    }

    override suspend fun scrollToFraction(fraction: Float) {
        if (rowMap.itemCount == 0) return
        val geom = lockedGeometry ?: metrics.geometry ?: return
        val clamped = fraction.coerceIn(0f, 1f)

        when {
            clamped <= BOUNDARY_EPSILON -> {
                if (listState.canScrollBackward) {
                    listState.scrollToItem(0, 0)
                }
            }
            clamped >= 1f - BOUNDARY_EPSILON -> {
                if (listState.canScrollForward) {
                    listState.scrollToItem(headerItemCount + rowMap.itemCount - 1, END_SNAP_CLAMP_OFFSET_PX)
                }
            }
            else -> {
                val targetScrollPx = geom.targetScrollPxForFraction(clamped)
                if (headerItemCount > 0 && targetScrollPx < geom.topAnchorHeightPx) {
                    listState.scrollToItem(0, targetScrollPx.roundToInt().coerceAtLeast(0))
                } else {
                    val (targetRow, inRowOffset) = geom.locateRowForScrollPx(targetScrollPx)
                    listState.scrollToItem(headerItemCount + rowMap.rowFirstDataIndex[targetRow], inRowOffset)
                }
            }
        }
    }
}

@Stable
private class LazyGridFastScrollState(
    private val gridState: LazyGridState,
    private val rowMap: FastScrollRowMap,
    private val headerItemCount: Int,
    private val explicitTopAnchorHeightPx: Float,
) : AperireFastScrollState {

    private val stepCache = StepHeightEstimateCache()
    private var lockedGeometry: LockedDragGeometry? = null

    private val metrics by derivedStateOf {
        val layoutInfo = gridState.layoutInfo
        val viewportHeight = layoutInfo.viewportSize.height.coerceAtLeast(1).toFloat()
        val canScroll = gridState.canScrollForward || gridState.canScrollBackward

        if (rowMap.rowCount == 0 || !canScroll) {
            return@derivedStateOf ScrollSnapshotMetrics(
                canShow = false,
                fraction = 0f,
                geometry = null,
                firstDataRow = 0,
                firstRowOffsetY = 0,
            )
        }

        val spacing = layoutInfo.mainAxisItemSpacing.coerceAtLeast(0).toFloat()
        var measuredTopAnchorStep = -1f
        var firstDataRow = -1
        var firstRowOffsetY = 0

        var currentRowAcc = -1
        var rowTopAcc = Int.MAX_VALUE
        var rowBottomAcc = Int.MIN_VALUE
        var standardSum = 0f
        var standardCount = 0
        var sectionSum = 0f
        var sectionCount = 0

        fun flushRow() {
            if (currentRowAcc == -1) return
            val rowStep = (rowBottomAcc - rowTopAcc).coerceAtLeast(1) + spacing
            if (firstDataRow == -1) {
                firstDataRow = currentRowAcc
                firstRowOffsetY = rowTopAcc
            }
            if (rowMap.rowKind[currentRowAcc] == FastScrollItemKind.SectionHeader) {
                sectionSum += rowStep
                sectionCount++
            } else {
                standardSum += rowStep
                standardCount++
            }
        }

        for (info in layoutInfo.visibleItemsInfo) {
            if (info.index < headerItemCount) {
                measuredTopAnchorStep = (info.size.height + spacing).coerceAtLeast(0f)
            } else {
                val dataIdx = info.index - headerItemCount
                if (dataIdx in 0 until rowMap.itemCount) {
                    val row = rowMap.dataIndexToRow[dataIdx]
                    val itemTop = info.offset.y
                    val itemBottom = itemTop + info.size.height.coerceAtLeast(1)
                    if (row != currentRowAcc) {
                        flushRow()
                        currentRowAcc = row
                        rowTopAcc = itemTop
                        rowBottomAcc = itemBottom
                    } else {
                        rowTopAcc = minOf(rowTopAcc, itemTop)
                        rowBottomAcc = maxOf(rowBottomAcc, itemBottom)
                    }
                }
            }
        }
        flushRow()

        if (firstDataRow == -1) {
            return@derivedStateOf ScrollSnapshotMetrics(
                canShow = false,
                fraction = 0f,
                geometry = null,
                firstDataRow = 0,
                firstRowOffsetY = 0,
            )
        }

        val topAnchorStep = when {
            headerItemCount <= 0 -> 0f
            measuredTopAnchorStep >= 0f -> measuredTopAnchorStep
            else -> explicitTopAnchorHeightPx + spacing
        }
        val (standardStep, sectionStep, _) = stepCache.resolveSteps(
            standardSum = standardSum,
            standardCount = standardCount,
            sectionSum = sectionSum,
            sectionCount = sectionCount,
            groupSum = 0f,
            groupCount = 0,
        )

        val geometry = lockedGeometry ?: buildLockedDragGeometry(
            rowMap = rowMap,
            topAnchorStepPx = topAnchorStep,
            standardRowStepPx = standardStep,
            sectionRowStepPx = sectionStep,
            mainAxisSpacingPx = spacing,
            beforePaddingPx = layoutInfo.beforeContentPadding.toFloat(),
            afterPaddingPx = layoutInfo.afterContentPadding.toFloat(),
            viewportHeightPx = viewportHeight,
        )

        val currentScrollPx = (geometry.rowTopOffsetsPx[firstDataRow] - firstRowOffsetY).coerceIn(0f, geometry.maxScrollPx)
        val fraction = computePixelScrollFraction(
            canScrollBackward = gridState.canScrollBackward,
            canScrollForward = gridState.canScrollForward,
            currentScrollPx = currentScrollPx,
            maxScrollPx = geometry.maxScrollPx,
        )
        val canShow = rowMap.rowCount >= MIN_ROWS_TO_ENABLE &&
            geometry.totalContentPx >= geometry.viewportHeightPx * MIN_SCREENS_TO_ENABLE

        ScrollSnapshotMetrics(
            canShow = canShow,
            fraction = fraction,
            geometry = geometry,
            firstDataRow = firstDataRow,
            firstRowOffsetY = firstRowOffsetY,
        )
    }

    override val isScrollInProgress: Boolean
        get() = gridState.isScrollInProgress

    override val canShow: Boolean
        get() = metrics.canShow

    override val scrollFraction: Float
        get() = metrics.fraction

    override fun beginDragSession(startFraction: Float) {
        val snap = metrics
        val geom = snap.geometry ?: return
        val rawCurrentScrollPx = (geom.rowTopOffsetsPx[snap.firstDataRow] - snap.firstRowOffsetY).coerceAtLeast(0f)
        lockedGeometry = geom.withDragAnchor(
            startFraction = startFraction,
            rawCurrentScrollPx = rawCurrentScrollPx,
            canScrollBackward = gridState.canScrollBackward,
            canScrollForward = gridState.canScrollForward,
        )
    }

    override fun endDragSession() {
        lockedGeometry = null
    }

    override fun resolveAnchorDataIndex(fraction: Float): Int {
        if (rowMap.itemCount <= 0) return 0
        val clamped = fraction.coerceIn(0f, 1f)
        if (clamped <= BOUNDARY_EPSILON) return 0
        if (clamped >= 1f - BOUNDARY_EPSILON) return rowMap.itemCount - 1

        val layoutInfo = gridState.layoutInfo
        val contentHeight = (layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding).toFloat().coerceAtLeast(1f)
        val sampleY = lerp(0f, contentHeight, clamped)

        var bestRow = -1
        var bestRowTop = 0f
        var bestRowBottom = 1f
        var bestDistance = Float.MAX_VALUE
        var bestRowFirstIdx = -1
        var bestRowLastIdx = -1

        var curRow = -1
        var curTop = Int.MAX_VALUE
        var curBottom = Int.MIN_VALUE
        var curFirstIdx = -1
        var curLastIdx = -1

        fun considerCurrentRow() {
            if (curRow == -1 || curFirstIdx == -1) return
            val top = curTop.toFloat()
            val bottom = curBottom.toFloat()
            val dist = when {
                sampleY in top..bottom -> 0f
                sampleY < top -> top - sampleY
                else -> sampleY - bottom
            }
            if (dist < bestDistance) {
                bestDistance = dist
                bestRow = curRow
                bestRowTop = top
                bestRowBottom = bottom
                bestRowFirstIdx = curFirstIdx
                bestRowLastIdx = curLastIdx
            }
        }

        for (info in layoutInfo.visibleItemsInfo) {
            val dataIdx = info.index - headerItemCount
            if (dataIdx !in 0 until rowMap.itemCount) continue
            val row = rowMap.dataIndexToRow[dataIdx]
            val itemTop = info.offset.y
            val itemBottom = itemTop + info.size.height.coerceAtLeast(1)
            if (row != curRow) {
                considerCurrentRow()
                curRow = row
                curTop = itemTop
                curBottom = itemBottom
                curFirstIdx = dataIdx
                curLastIdx = dataIdx
            } else {
                curTop = minOf(curTop, itemTop)
                curBottom = maxOf(curBottom, itemBottom)
                curLastIdx = dataIdx
            }
        }
        considerCurrentRow()

        if (bestRow != -1 && bestRowFirstIdx >= 0) {
            val colsInRow = (bestRowLastIdx - bestRowFirstIdx + 1).coerceAtLeast(1)
            if (colsInRow == 1) return bestRowFirstIdx
            val rowHeight = (bestRowBottom - bestRowTop).coerceAtLeast(1f)
            val inRowFraction = ((sampleY - bestRowTop) / rowHeight).coerceIn(0f, 1f)
            val colOffset = (inRowFraction * colsInRow).toInt().coerceIn(0, colsInRow - 1)
            return (bestRowFirstIdx + colOffset).coerceIn(0, rowMap.itemCount - 1)
        }

        val geom = lockedGeometry ?: metrics.geometry ?: return 0
        return resolveDataIndexForPixelFraction(rowMap, geom, clamped)
    }

    override suspend fun scrollToFraction(fraction: Float) {
        if (rowMap.itemCount == 0) return
        val geom = lockedGeometry ?: metrics.geometry ?: return
        val clamped = fraction.coerceIn(0f, 1f)

        when {
            clamped <= BOUNDARY_EPSILON -> {
                if (gridState.canScrollBackward) {
                    gridState.scrollToItem(0, 0)
                }
            }
            clamped >= 1f - BOUNDARY_EPSILON -> {
                if (gridState.canScrollForward) {
                    gridState.scrollToItem(headerItemCount + rowMap.itemCount - 1, END_SNAP_CLAMP_OFFSET_PX)
                }
            }
            else -> {
                val targetScrollPx = geom.targetScrollPxForFraction(clamped)
                if (headerItemCount > 0 && targetScrollPx < geom.topAnchorHeightPx) {
                    gridState.scrollToItem(0, targetScrollPx.roundToInt().coerceAtLeast(0))
                } else {
                    val (targetRow, inRowOffset) = geom.locateRowForScrollPx(targetScrollPx)
                    gridState.scrollToItem(headerItemCount + rowMap.rowFirstDataIndex[targetRow], inRowOffset)
                }
            }
        }
    }
}

// endregion

// region 4. 底层映射计算

internal fun computePixelScrollFraction(
    canScrollBackward: Boolean,
    canScrollForward: Boolean,
    currentScrollPx: Float,
    maxScrollPx: Float,
): Float {
    if (!canScrollBackward) return 0f
    if (!canScrollForward) return 1f
    return (currentScrollPx / maxScrollPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
}

internal fun resolveDataIndexForPixelFraction(
    rowMap: FastScrollRowMap,
    geometry: LockedDragGeometry,
    fraction: Float,
): Int {
    if (rowMap.itemCount <= 0 || rowMap.rowCount <= 0) return 0
    val clamped = fraction.coerceIn(0f, 1f)
    if (clamped <= BOUNDARY_EPSILON) return 0
    if (clamped >= 1f - BOUNDARY_EPSILON) return rowMap.itemCount - 1
    val targetScrollPx = geometry.targetScrollPxForFraction(clamped)
    val (targetRow, _) = geometry.locateRowForScrollPx(targetScrollPx)
    return rowMap.rowFirstDataIndex[targetRow.coerceIn(0, rowMap.rowCount - 1)]
        .coerceIn(0, rowMap.itemCount - 1)
}

// endregion
