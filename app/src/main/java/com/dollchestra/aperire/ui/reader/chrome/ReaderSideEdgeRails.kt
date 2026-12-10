package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.ChapterEdgeRailMode
import com.dollchestra.aperire.domain.reader.EdgeDragDecision
import com.dollchestra.aperire.domain.reader.ReaderEdgeRailMath
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.SideEdgeComponent
import com.dollchestra.aperire.domain.reader.SideEdgeSlot
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

// region 1. 入口与契约常量

private val EDGE_TOUCH_STRIP_WIDTH = 28.dp
private val EDGE_VERTICAL_GUARD_TOP = 64.dp
private val EDGE_VERTICAL_GUARD_BOTTOM = 64.dp
private val BRIGHTNESS_DRAG_SPAN = 220.dp
private val BRIGHTNESS_HUD_WIDTH = 28.dp
private val BRIGHTNESS_HUD_HEIGHT = 152.dp
private val BRIGHTNESS_HUD_MENISCUS_HEIGHT = 2.dp
private const val BRIGHTNESS_HUD_LINGER_MS = 320L

private val CHAPTER_RAIL_MIN_HEIGHT = 136.dp
private val CHAPTER_RAIL_MAX_HEIGHT = 224.dp
private const val CHAPTER_RAIL_HEIGHT_FRACTION = 0.34f
private const val CHAPTER_RAIL_VERTICAL_BIAS = 0.16f
private val CHAPTER_RAIL_IDLE_WIDTH = 2.dp
private val CHAPTER_RAIL_ACTIVE_WIDTH = 4.dp
private val CHAPTER_RAIL_IDLE_DOT_RADIUS = 1.75.dp
private val CHAPTER_RAIL_ACTIVE_DOT_RADIUS = 3.5.dp
private val CHAPTER_RAIL_BOOKMARK_DOT_RADIUS = 1.5.dp
private val CHAPTER_RAIL_ORIGIN_RING_RADIUS = 3.25.dp
private val CHAPTER_RAIL_ORIGIN_RING_STROKE = 1.5.dp
private val CHAPTER_RAIL_MAX_PER_PAGE_DRAG = 38.dp
private val PEEK_COMMIT_LOCK_THRESHOLD = 44.dp
private val PEEK_COMMIT_UNLOCK_THRESHOLD = 26.dp
private val PEEK_CAPSULE_ESTIMATED_HALF_HEIGHT = 15.dp
private val PEEK_PULL_FOLLOW_MAX_SHIFT = 8.dp
private val PEEK_ARROW_PULL_SHIFT = 2.dp
private const val PEEK_LOCKED_SCALE = 1.04f
private const val SCROLL_HAPTIC_BUCKETS = 20
private const val SCROLL_PREVIEW_DELTA_THRESHOLD = 0.004f
private const val TABULAR_NUMBERS_FEATURE = "tnum"

private sealed interface ActiveEdgeAction {
    val side: SideEdgeSlot

    data class Brightness(override val side: SideEdgeSlot) : ActiveEdgeAction
    data class ChapterPeek(override val side: SideEdgeSlot) : ActiveEdgeAction
}

private data class ChapterPeekUiState(
    val active: Boolean = false,
    val side: SideEdgeSlot = SideEdgeSlot.Right,
    val originPage: Int = 1,
    val originProgress: Float = 0f,
    val originFraction: Float = 0f,
    val targetPage: Int = 1,
    val targetProgress: Float = 0f,
    val totalPages: Int = 1,
    val isScrollMode: Boolean = false,
    val isCommitLocked: Boolean = false,
    val hasMovedFromOrigin: Boolean = false,
    val inwardPullFraction: Float = 0f
)

private data class EdgeGestureMetrics(
    val edgeTouchWidthPx: Float,
    val topGuardPx: Float,
    val bottomGuardPx: Float,
    val brightnessDragSpanPx: Float,
    val chapterTrackHeightPx: Float,
    val maxPerPagePx: Float,
    val commitLockThresholdPx: Float,
    val commitUnlockThresholdPx: Float,
    val touchSlopPx: Float
)

private class EdgeGestureCallbacks(
    val brightnessSide: () -> SideEdgeSlot?,
    val chapterRailSide: () -> SideEdgeSlot?,
    val currentPage: () -> Int,
    val totalPages: () -> Int,
    val currentChapterProgress: () -> Float,
    val isScrollMode: () -> Boolean,
    val resolveStartBrightness: () -> Float,
    val onBrightnessDraggingChange: (Boolean, SideEdgeSlot) -> Unit,
    val onHudBrightnessChange: (Float) -> Unit,
    val onPreviewBrightness: (Boolean, Float) -> Unit,
    val onCommitBrightness: (Boolean, Float) -> Unit,
    val onPeekStateChange: (ChapterPeekUiState) -> Unit,
    val onPreviewChapterPeek: (Float, Int) -> Unit,
    val onCommitChapterPeek: (Float, Int) -> Unit,
    val onCancelChapterPeek: (Float, Int) -> Unit,
    val onChapterPeekActiveChange: (Boolean) -> Unit
)

/**
 * 左右边缘快捷交互轨：隐形纵向亮度滑轨 + 常驻极细本章进度与书口速翻窥视轨，支持在左右边缘间互换。
 *
 * 通过包裹阅读区并在 [PointerEventPass.Initial] 做方向锁定，保证单击翻页、水平滑页与系统边缘返回完全透传。
 */
@Composable
fun ReaderSideEdgeRails(
    enabled: Boolean,
    idleVisible: Boolean,
    settings: ReadingSettings,
    isVerticalWriting: Boolean,
    currentPage: Int,
    totalPages: Int,
    currentChapterProgress: Float,
    isScrollMode: Boolean,
    chapterBookmarkFractions: List<Float>,
    indicatorColor: Color,
    suppressIdleChapterRail: Boolean,
    resolveStartBrightness: () -> Float,
    onPreviewBrightness: (followSystem: Boolean, brightness: Float) -> Unit,
    onCommitBrightness: (followSystem: Boolean, brightness: Float) -> Unit,
    onPreviewChapterPeek: (progress: Float, page: Int) -> Unit,
    onCommitChapterPeek: (progress: Float, page: Int) -> Unit,
    onCancelChapterPeek: (originProgress: Float, originPage: Int) -> Unit,
    onChapterPeekActiveChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val haptics = AperireHaptics.current
    val density = LocalDensity.current
    val viewConfiguration = LocalViewConfiguration.current

    val configuredBrightnessSide = settings.sideOf(SideEdgeComponent.EdgeBrightness)
    val configuredChapterRailSide = settings.sideOf(SideEdgeComponent.ChapterEdgeRail)
    val canInteractiveChapterRail = isScrollMode || totalPages > 1
    val activeBrightnessSide = if (enabled) configuredBrightnessSide else null
    val activeChapterRailSide = if (enabled && canInteractiveChapterRail) configuredChapterRailSide else null

    var isBrightnessDragging by remember { mutableStateOf(false) }
    val isBrightnessHudVisible = rememberBrightnessHudVisible(isBrightnessDragging)
    var brightnessHudSide by remember { mutableStateOf(configuredBrightnessSide ?: SideEdgeSlot.Left) }
    var hudBrightness by remember { mutableFloatStateOf(settings.customBrightness) }
    var lastChapterRailSide by remember { mutableStateOf(configuredChapterRailSide ?: SideEdgeSlot.Right) }
    var peekState by remember { mutableStateOf(ChapterPeekUiState(side = lastChapterRailSide)) }

    brightnessHudSide = resolveStickySide(configuredBrightnessSide, isBrightnessHudVisible, brightnessHudSide)
    lastChapterRailSide = resolveStickySide(configuredChapterRailSide, peekState.active, lastChapterRailSide)

    val latestBrightnessSide by rememberUpdatedState(activeBrightnessSide)
    val latestChapterRailSide by rememberUpdatedState(activeChapterRailSide)
    val latestCurrentPage by rememberUpdatedState(currentPage)
    val latestTotalPages by rememberUpdatedState(totalPages)
    val latestChapterProgress by rememberUpdatedState(currentChapterProgress)
    val latestIsScrollMode by rememberUpdatedState(isScrollMode)
    val latestResolveStartBrightness by rememberUpdatedState(resolveStartBrightness)
    val latestOnPreviewBrightness by rememberUpdatedState(onPreviewBrightness)
    val latestOnCommitBrightness by rememberUpdatedState(onCommitBrightness)
    val latestOnPreviewChapterPeek by rememberUpdatedState(onPreviewChapterPeek)
    val latestOnCommitChapterPeek by rememberUpdatedState(onCommitChapterPeek)
    val latestOnCancelChapterPeek by rememberUpdatedState(onCancelChapterPeek)
    val latestOnChapterPeekActiveChange by rememberUpdatedState(onChapterPeekActiveChange)

    SideEdgeDisableCleanupEffect(
        enabled = enabled,
        peekState = peekState,
        lastChapterRailSide = lastChapterRailSide,
        isBrightnessDragging = isBrightnessDragging,
        onCancelChapterPeek = { progress, page -> latestOnCancelChapterPeek(progress, page) },
        onResetPeekState = { peekState = it },
        onChapterPeekActiveChange = { latestOnChapterPeekActiveChange(it) },
        onClearBrightnessDragging = { isBrightnessDragging = false }
    )

    val gestureCallbacks = remember {
        EdgeGestureCallbacks(
            brightnessSide = { latestBrightnessSide },
            chapterRailSide = { latestChapterRailSide },
            currentPage = { latestCurrentPage },
            totalPages = { latestTotalPages },
            currentChapterProgress = { latestChapterProgress },
            isScrollMode = { latestIsScrollMode },
            resolveStartBrightness = { latestResolveStartBrightness() },
            onBrightnessDraggingChange = { dragging, side ->
                if (dragging) brightnessHudSide = side
                isBrightnessDragging = dragging
            },
            onHudBrightnessChange = { hudBrightness = it },
            onPreviewBrightness = { follow, value -> latestOnPreviewBrightness(follow, value) },
            onCommitBrightness = { follow, value -> latestOnCommitBrightness(follow, value) },
            onPeekStateChange = { peekState = it },
            onPreviewChapterPeek = { progress, page -> latestOnPreviewChapterPeek(progress, page) },
            onCommitChapterPeek = { progress, page -> latestOnCommitChapterPeek(progress, page) },
            onCancelChapterPeek = { progress, page -> latestOnCancelChapterPeek(progress, page) },
            onChapterPeekActiveChange = { latestOnChapterPeekActiveChange(it) }
        )
    }

    val currentChapterFraction = remember(currentPage, totalPages, currentChapterProgress, isScrollMode) {
        ReaderEdgeRailMath.computeChapterFraction(
            currentPage = currentPage,
            totalPages = totalPages,
            chapterProgress = currentChapterProgress,
            isScrollMode = isScrollMode
        )
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val margins = settings.resolveEffectivePageMargins(
            isVertical = isVerticalWriting,
            viewportWidthDp = maxWidth.value,
            viewportHeightDp = maxHeight.value
        )
        val leftInset = ReaderEdgeRailMath.computeEdgeMarginInsetDp(margins.leftDp).dp
        val rightInset = ReaderEdgeRailMath.computeEdgeMarginInsetDp(margins.rightDp).dp
        val chapterTrackHeight = (maxHeight * CHAPTER_RAIL_HEIGHT_FRACTION)
            .coerceIn(CHAPTER_RAIL_MIN_HEIGHT, CHAPTER_RAIL_MAX_HEIGHT)

        val gestureMetrics = remember(density, viewConfiguration, chapterTrackHeight) {
            with(density) {
                EdgeGestureMetrics(
                    edgeTouchWidthPx = EDGE_TOUCH_STRIP_WIDTH.toPx(),
                    topGuardPx = EDGE_VERTICAL_GUARD_TOP.toPx(),
                    bottomGuardPx = EDGE_VERTICAL_GUARD_BOTTOM.toPx(),
                    brightnessDragSpanPx = BRIGHTNESS_DRAG_SPAN.toPx(),
                    chapterTrackHeightPx = chapterTrackHeight.toPx(),
                    maxPerPagePx = CHAPTER_RAIL_MAX_PER_PAGE_DRAG.toPx(),
                    commitLockThresholdPx = PEEK_COMMIT_LOCK_THRESHOLD.toPx(),
                    commitUnlockThresholdPx = PEEK_COMMIT_UNLOCK_THRESHOLD.toPx(),
                    touchSlopPx = viewConfiguration.touchSlop
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(gestureMetrics, haptics) {
                    awaitEachGesture {
                        trackSideEdgeGesture(
                            metrics = gestureMetrics,
                            callbacks = gestureCallbacks,
                            haptics = haptics
                        )
                    }
                }
        ) {
            content()
        }

        val showChapterRailVisual = shouldShowChapterRailVisual(
            configuredSide = configuredChapterRailSide,
            canInteract = canInteractiveChapterRail,
            isPeeking = peekState.active,
            mode = settings.chapterEdgeRailMode,
            idleVisible = idleVisible,
            suppressed = suppressIdleChapterRail
        )
        SideEdgeVisualOverlays(
            isBrightnessHudVisible = isBrightnessHudVisible,
            brightnessHudSide = brightnessHudSide,
            hudBrightness = hudBrightness,
            leftInset = leftInset,
            rightInset = rightInset,
            chapterTrackHeight = chapterTrackHeight,
            chapterTrackHeightPx = gestureMetrics.chapterTrackHeightPx,
            chapterRailSide = if (peekState.active) peekState.side else lastChapterRailSide,
            showChapterRailVisual = showChapterRailVisual,
            currentChapterFraction = currentChapterFraction,
            peekState = peekState,
            bookmarkFractions = chapterBookmarkFractions,
            indicatorColor = indicatorColor
        )
    }
}

private fun resolveStickySide(
    configuredSide: SideEdgeSlot?,
    isTransitionActive: Boolean,
    currentSide: SideEdgeSlot
): SideEdgeSlot = if (configuredSide != null && !isTransitionActive) configuredSide else currentSide

private fun shouldShowChapterRailVisual(
    configuredSide: SideEdgeSlot?,
    canInteract: Boolean,
    isPeeking: Boolean,
    mode: ChapterEdgeRailMode,
    idleVisible: Boolean,
    suppressed: Boolean
): Boolean {
    if (configuredSide == null || !canInteract) return false
    return isPeeking || (mode == ChapterEdgeRailMode.Always && idleVisible && !suppressed)
}

@Composable
private fun rememberBrightnessHudVisible(isDragging: Boolean): Boolean {
    var isVisible by remember { mutableStateOf(false) }
    LaunchedEffect(isDragging) {
        if (isDragging) {
            isVisible = true
        } else if (isVisible) {
            delay(BRIGHTNESS_HUD_LINGER_MS)
            isVisible = false
        }
    }
    return isVisible
}

@Composable
private fun SideEdgeDisableCleanupEffect(
    enabled: Boolean,
    peekState: ChapterPeekUiState,
    lastChapterRailSide: SideEdgeSlot,
    isBrightnessDragging: Boolean,
    onCancelChapterPeek: (Float, Int) -> Unit,
    onResetPeekState: (ChapterPeekUiState) -> Unit,
    onChapterPeekActiveChange: (Boolean) -> Unit,
    onClearBrightnessDragging: () -> Unit
) {
    val currentPeekState by rememberUpdatedState(peekState)
    val currentLastSide by rememberUpdatedState(lastChapterRailSide)
    val currentDragging by rememberUpdatedState(isBrightnessDragging)
    val currentOnCancel by rememberUpdatedState(onCancelChapterPeek)
    val currentOnReset by rememberUpdatedState(onResetPeekState)
    val currentOnPeekActiveChange by rememberUpdatedState(onChapterPeekActiveChange)
    val currentOnClearDragging by rememberUpdatedState(onClearBrightnessDragging)

    LaunchedEffect(enabled) {
        if (enabled) return@LaunchedEffect
        val activePeek = currentPeekState
        if (activePeek.active) {
            currentOnCancel(activePeek.originProgress, activePeek.originPage)
            currentOnReset(ChapterPeekUiState(side = currentLastSide))
            currentOnPeekActiveChange(false)
        }
        if (currentDragging) {
            currentOnClearDragging()
        }
    }
}

// endregion

// region 2. 侧边纵向手势会话状态机

private suspend fun AwaitPointerEventScope.trackSideEdgeGesture(
    metrics: EdgeGestureMetrics,
    callbacks: EdgeGestureCallbacks,
    haptics: AperireHaptics
) {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    val downPos = down.position
    val candidateAction = resolveCandidateAction(downPos, size.width, size.height, metrics, callbacks) ?: return
    val lockedPos = awaitVerticalEdgeLock(down.id, downPos, metrics.touchSlopPx) ?: return

    val session = SideEdgeDragSession(candidateAction, metrics, callbacks, haptics).also { it.start() }
    driveEdgeDragSession(down.id, downPos, lockedPos, session)
}

private suspend fun AwaitPointerEventScope.awaitVerticalEdgeLock(
    pointerId: PointerId,
    downPos: Offset,
    touchSlopPx: Float
): Offset? {
    while (true) {
        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
        val change = event.changes.firstOrNull { it.id == pointerId } ?: return null
        if (event.changes.count { it.pressed } > 1 || !change.pressed || change.isConsumed) {
            return null
        }
        val dx = change.position.x - downPos.x
        val dy = change.position.y - downPos.y
        when (ReaderEdgeRailMath.classifyEdgeDrag(dx, dy, touchSlopPx)) {
            EdgeDragDecision.Pending -> Unit
            EdgeDragDecision.PassThrough -> return null
            EdgeDragDecision.VerticalDrag -> {
                change.consume()
                return change.position
            }
        }
    }
}

private suspend fun AwaitPointerEventScope.driveEdgeDragSession(
    pointerId: PointerId,
    downPos: Offset,
    initialPos: Offset,
    session: SideEdgeDragSession
) {
    var prevPos = initialPos
    var completed = false
    try {
        while (true) {
            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == pointerId }
            val multiTouchOrLost = event.changes.count { it.pressed } > 1 || change == null
            if (multiTouchOrLost) {
                event.changes.forEach { it.consume() }
                session.finish(cancelled = true)
                completed = true
                return
            }
            if (!change.pressed) {
                change.consume()
                session.finish(cancelled = false)
                completed = true
                return
            }
            change.consume()
            val pos = change.position
            session.update(
                totalDx = pos.x - downPos.x,
                stepDx = pos.x - prevPos.x,
                stepDy = pos.y - prevPos.y
            )
            prevPos = pos
        }
    } finally {
        if (!completed) {
            session.finish(cancelled = true)
        }
    }
}

private fun resolveCandidateAction(
    downPos: Offset,
    width: Int,
    height: Int,
    metrics: EdgeGestureMetrics,
    callbacks: EdgeGestureCallbacks
): ActiveEdgeAction? {
    val inVerticalBand = downPos.y >= metrics.topGuardPx && downPos.y <= height - metrics.bottomGuardPx
    if (!inVerticalBand) return null
    val touchSide = when {
        downPos.x <= metrics.edgeTouchWidthPx -> SideEdgeSlot.Left
        downPos.x >= width - metrics.edgeTouchWidthPx -> SideEdgeSlot.Right
        else -> return null
    }
    return when (touchSide) {
        callbacks.brightnessSide() -> ActiveEdgeAction.Brightness(touchSide)
        callbacks.chapterRailSide() -> ActiveEdgeAction.ChapterPeek(touchSide)
        else -> null
    }
}

private class SideEdgeDragSession(
    private val action: ActiveEdgeAction,
    private val metrics: EdgeGestureMetrics,
    private val callbacks: EdgeGestureCallbacks,
    private val haptics: AperireHaptics
) {
    private var latestBrightness = ReadingSettings.DEFAULT_CUSTOM_BRIGHTNESS
    private var hitBrightnessMin = false
    private var hitBrightnessMax = false

    private var originPage = 1
    private var originProgress = 0f
    private var originFraction = 0f
    private var peekTotalPages = 1
    private var peekScrollMode = false
    private var lastPeekPage = 1
    private var currentPeekProgress = 0f
    private var lastScrollBucket = 0
    private var isCommitLocked = false
    private var hasMoved = false
    private var effectiveScrubDy = 0f

    fun start() {
        if (action is ActiveEdgeAction.Brightness) {
            latestBrightness = callbacks.resolveStartBrightness().coerceIn(
                ReadingSettings.MIN_CUSTOM_BRIGHTNESS,
                ReadingSettings.MAX_CUSTOM_BRIGHTNESS
            )
            hitBrightnessMin = latestBrightness <= ReadingSettings.MIN_CUSTOM_BRIGHTNESS
            hitBrightnessMax = latestBrightness >= ReadingSettings.MAX_CUSTOM_BRIGHTNESS
            callbacks.onHudBrightnessChange(latestBrightness)
            callbacks.onBrightnessDraggingChange(true, action.side)
            haptics.subtleTick()
            return
        }

        peekTotalPages = callbacks.totalPages().coerceAtLeast(1)
        peekScrollMode = callbacks.isScrollMode()
        originPage = callbacks.currentPage().coerceIn(1, peekTotalPages)
        originProgress = callbacks.currentChapterProgress().coerceIn(0f, 1f)
        originFraction = ReaderEdgeRailMath.computeChapterFraction(
            currentPage = originPage,
            totalPages = peekTotalPages,
            chapterProgress = originProgress,
            isScrollMode = peekScrollMode
        )
        lastPeekPage = originPage
        currentPeekProgress = originFraction
        lastScrollBucket = (originFraction * SCROLL_HAPTIC_BUCKETS).roundToInt()
        callbacks.onPeekStateChange(
            ChapterPeekUiState(
                active = true,
                side = action.side,
                originPage = originPage,
                originProgress = originProgress,
                originFraction = originFraction,
                targetPage = originPage,
                targetProgress = originFraction,
                totalPages = peekTotalPages,
                isScrollMode = peekScrollMode
            )
        )
        callbacks.onChapterPeekActiveChange(true)
        haptics.subtleTick()
    }

    fun update(totalDx: Float, stepDx: Float, stepDy: Float) {
        when (action) {
            is ActiveEdgeAction.Brightness -> updateBrightness(stepDy)
            is ActiveEdgeAction.ChapterPeek -> updateChapterPeek(
                side = action.side,
                totalDx = totalDx,
                stepDx = stepDx,
                stepDy = stepDy
            )
        }
    }

    fun finish(cancelled: Boolean) {
        if (action is ActiveEdgeAction.Brightness) {
            callbacks.onBrightnessDraggingChange(false, action.side)
            callbacks.onCommitBrightness(false, latestBrightness)
            return
        }
        if (!cancelled && isCommitLocked && hasMoved) {
            callbacks.onCommitChapterPeek(currentPeekProgress, lastPeekPage)
        } else {
            callbacks.onCancelChapterPeek(originProgress, originPage)
        }
        callbacks.onPeekStateChange(ChapterPeekUiState(side = action.side))
        callbacks.onChapterPeekActiveChange(false)
    }

    private fun updateBrightness(stepDy: Float) {
        val next = ReaderEdgeRailMath.computeDraggedBrightness(
            startBrightness = latestBrightness,
            deltaY = stepDy,
            trackHeightPx = metrics.brightnessDragSpanPx
        )
        val isAtMin = next <= ReadingSettings.MIN_CUSTOM_BRIGHTNESS
        val isAtMax = next >= ReadingSettings.MAX_CUSTOM_BRIGHTNESS
        val crossedMin = isAtMin && !hitBrightnessMin
        val crossedMax = isAtMax && !hitBrightnessMax
        if (crossedMin || crossedMax) {
            haptics.subtleTick()
        }
        hitBrightnessMin = isAtMin
        hitBrightnessMax = isAtMax
        latestBrightness = next
        callbacks.onHudBrightnessChange(next)
        callbacks.onPreviewBrightness(false, next)
    }

    private fun updateChapterPeek(
        side: SideEdgeSlot,
        totalDx: Float,
        stepDx: Float,
        stepDy: Float
    ) {
        effectiveScrubDy = ReaderEdgeRailMath.accumulateEffectiveScrubDeltaY(
            currentEffectiveDeltaY = effectiveScrubDy,
            stepDx = stepDx,
            stepDy = stepDy,
            startFraction = originFraction,
            trackHeightPx = metrics.chapterTrackHeightPx,
            totalPages = peekTotalPages,
            isScrollMode = peekScrollMode,
            maxPerPagePx = metrics.maxPerPagePx
        )

        val target = ReaderEdgeRailMath.computeChapterPeekTarget(
            startFraction = originFraction,
            deltaY = effectiveScrubDy,
            trackHeightPx = metrics.chapterTrackHeightPx,
            totalPages = peekTotalPages,
            isScrollMode = peekScrollMode,
            maxPerPagePx = metrics.maxPerPagePx,
            currentPage = lastPeekPage
        )
        val nextMoved = ReaderEdgeRailMath.hasMovedFromOrigin(
            originPage = originPage,
            targetPage = target.page,
            originProgress = originFraction,
            targetProgress = target.progress,
            totalPages = peekTotalPages,
            isScrollMode = peekScrollMode
        )
        val inwardPullPx = when (side) {
            SideEdgeSlot.Right -> (-totalDx).coerceAtLeast(0f)
            SideEdgeSlot.Left -> totalDx.coerceAtLeast(0f)
        }
        val nextLocked = ReaderEdgeRailMath.resolveInwardCommitLock(
            inwardPullPx = inwardPullPx,
            wasLocked = isCommitLocked,
            lockThresholdPx = metrics.commitLockThresholdPx,
            unlockThresholdPx = metrics.commitUnlockThresholdPx,
            hasMovedFromOrigin = nextMoved
        )

        val pagedMode = !peekScrollMode && peekTotalPages > 1
        val targetChanged = if (pagedMode) {
            target.page != lastPeekPage
        } else {
            abs(target.progress - currentPeekProgress) >= SCROLL_PREVIEW_DELTA_THRESHOLD
        }
        if (targetChanged) {
            emitPeekStepHaptic(pagedMode, target.progress)
            lastPeekPage = target.page
            currentPeekProgress = target.progress
            callbacks.onPreviewChapterPeek(target.progress, target.page)
        }

        if (nextLocked != isCommitLocked) {
            if (nextLocked) haptics.click() else haptics.subtleTick()
            isCommitLocked = nextLocked
        }
        hasMoved = nextMoved

        val pullFraction = if (nextMoved) {
            (inwardPullPx / metrics.commitLockThresholdPx).coerceIn(0f, 1f)
        } else {
            0f
        }
        callbacks.onPeekStateChange(
            ChapterPeekUiState(
                active = true,
                side = side,
                originPage = originPage,
                originProgress = originProgress,
                originFraction = originFraction,
                targetPage = target.page,
                targetProgress = target.progress,
                totalPages = peekTotalPages,
                isScrollMode = peekScrollMode,
                isCommitLocked = isCommitLocked,
                hasMovedFromOrigin = hasMoved,
                inwardPullFraction = pullFraction
            )
        )
    }

    private fun emitPeekStepHaptic(pagedMode: Boolean, progress: Float) {
        if (pagedMode) {
            haptics.subtleTick()
            return
        }
        val bucket = (progress * SCROLL_HAPTIC_BUCKETS).roundToInt()
        if (bucket != lastScrollBucket) {
            lastScrollBucket = bucket
            haptics.subtleTick()
        }
    }
}

// endregion

// region 3. 侧边视觉渲染组件

@Composable
private fun BoxScope.SideEdgeVisualOverlays(
    isBrightnessHudVisible: Boolean,
    brightnessHudSide: SideEdgeSlot,
    hudBrightness: Float,
    leftInset: Dp,
    rightInset: Dp,
    chapterTrackHeight: Dp,
    chapterTrackHeightPx: Float,
    chapterRailSide: SideEdgeSlot,
    showChapterRailVisual: Boolean,
    currentChapterFraction: Float,
    peekState: ChapterPeekUiState,
    bookmarkFractions: List<Float>,
    indicatorColor: Color
) {
    val isBrightnessOnLeft = brightnessHudSide == SideEdgeSlot.Left
    AnimatedVisibility(
        visible = isBrightnessHudVisible,
        enter = slideInHorizontally(
            animationSpec = MotionTokens.smoothPlacement(),
            initialOffsetX = { if (isBrightnessOnLeft) -it / 2 else it / 2 }
        ) + fadeIn(animationSpec = MotionTokens.smoothPlacement()),
        exit = slideOutHorizontally(
            animationSpec = MotionTokens.smoothPlacement(),
            targetOffsetX = { if (isBrightnessOnLeft) -it / 2 else it / 2 }
        ) + fadeOut(animationSpec = MotionTokens.smoothPlacement()),
        modifier = Modifier
            .align(if (isBrightnessOnLeft) Alignment.CenterStart else Alignment.CenterEnd)
            .displayCutoutPadding()
            .padding(
                start = if (isBrightnessOnLeft) leftInset + 10.dp else 0.dp,
                end = if (isBrightnessOnLeft) 0.dp else rightInset + 10.dp
            )
    ) {
        EdgeBrightnessHudCapsule(brightness = hudBrightness)
    }

    val chapterRailAlpha by animateFloatAsState(
        targetValue = if (showChapterRailVisual) 1f else 0f,
        animationSpec = tween(durationMillis = 150),
        label = "chapter_edge_rail_alpha"
    )
    val isChapterOnRight = chapterRailSide == SideEdgeSlot.Right
    val chapterRailAlignment = BiasAlignment(
        horizontalBias = if (isChapterOnRight) 1f else -1f,
        verticalBias = CHAPTER_RAIL_VERTICAL_BIAS
    )

    if (chapterRailAlpha > 0.005f) {
        val displayFraction = if (peekState.active) peekState.targetProgress else currentChapterFraction
        ChapterEdgeTrack(
            fraction = displayFraction,
            originFraction = if (peekState.active) peekState.originFraction else null,
            bookmarkFractions = bookmarkFractions,
            trackHeight = chapterTrackHeight,
            isPeeking = peekState.active,
            isCommitLocked = peekState.isCommitLocked,
            indicatorColor = indicatorColor,
            modifier = Modifier
                .align(chapterRailAlignment)
                .displayCutoutPadding()
                .padding(
                    start = if (isChapterOnRight) 0.dp else leftInset,
                    end = if (isChapterOnRight) rightInset else 0.dp
                )
                .graphicsLayer { alpha = chapterRailAlpha }
        )
    }

    val capsuleTransformOrigin = TransformOrigin(if (isChapterOnRight) 1f else 0f, 0.5f)
    AnimatedVisibility(
        visible = peekState.active,
        enter = scaleIn(
            animationSpec = MotionTokens.bouncyInteractive(),
            initialScale = 0.90f,
            transformOrigin = capsuleTransformOrigin
        ) + fadeIn(animationSpec = MotionTokens.smoothPlacement()),
        exit = scaleOut(
            animationSpec = MotionTokens.smoothPlacement(),
            targetScale = 0.94f,
            transformOrigin = capsuleTransformOrigin
        ) + fadeOut(animationSpec = MotionTokens.smoothPlacement()),
        modifier = Modifier
            .align(chapterRailAlignment)
            .displayCutoutPadding()
            .padding(
                start = if (isChapterOnRight) 0.dp else leftInset + 22.dp,
                end = if (isChapterOnRight) rightInset + 22.dp else 0.dp
            )
            .offset {
                val halfTrackPx = chapterTrackHeightPx / 2f
                val halfCapsulePx = PEEK_CAPSULE_ESTIMATED_HALF_HEIGHT.toPx()
                val clampedLimit = (halfTrackPx - halfCapsulePx).coerceAtLeast(0f)
                val targetOffsetY = ((peekState.targetProgress - 0.5f) * chapterTrackHeightPx)
                    .coerceIn(-clampedLimit, clampedLimit)
                IntOffset(x = 0, y = targetOffsetY.roundToInt())
            }
    ) {
        ChapterFlipPeekCapsule(state = peekState)
    }
}

@Composable
private fun EdgeBrightnessHudCapsule(
    brightness: Float
) {
    val clamped = brightness.coerceIn(
        ReadingSettings.MIN_CUSTOM_BRIGHTNESS,
        ReadingSettings.MAX_CUSTOM_BRIGHTNESS
    )
    val desc = stringResource(R.string.reader_edge_brightness_desc)
    val fillColor = MaterialTheme.colorScheme.primaryContainer
    val meniscusColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    val iconTint = MaterialTheme.colorScheme.primary
    val brightnessIcon = when {
        clamped < 0.34f -> AperireIcons.BrightnessLow
        clamped < 0.68f -> AperireIcons.Brightness6
        else -> AperireIcons.BrightnessHigh
    }

    Surface(
        shape = PillShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f)),
        modifier = Modifier
            .width(BRIGHTNESS_HUD_WIDTH)
            .height(BRIGHTNESS_HUD_HEIGHT)
            .semantics { contentDescription = desc }
            .aperireDropShadow(shape = PillShape, level = AperireShadowLevel.Panel)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val fillHeight = (size.height * clamped).coerceIn(0f, size.height)
                val fillTop = size.height - fillHeight
                drawRect(
                    color = fillColor,
                    topLeft = Offset(0f, fillTop),
                    size = Size(size.width, fillHeight)
                )
                if (fillHeight > 0f && clamped < 0.99f) {
                    val meniscusHeightPx = BRIGHTNESS_HUD_MENISCUS_HEIGHT.toPx()
                    drawRect(
                        color = meniscusColor,
                        topLeft = Offset(0f, fillTop),
                        size = Size(size.width, meniscusHeightPx)
                    )
                }
            }
            Icon(
                imageVector = brightnessIcon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp)
                    .size(14.dp)
            )
        }
    }
}

@Composable
private fun ChapterEdgeTrack(
    fraction: Float,
    originFraction: Float?,
    bookmarkFractions: List<Float>,
    trackHeight: Dp,
    isPeeking: Boolean,
    isCommitLocked: Boolean,
    indicatorColor: Color,
    modifier: Modifier = Modifier
) {
    val desc = stringResource(R.string.reader_edge_chapter_rail_desc)
    val trackWidth by animateDpAsState(
        targetValue = if (isPeeking) CHAPTER_RAIL_ACTIVE_WIDTH else CHAPTER_RAIL_IDLE_WIDTH,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "chapter_rail_width"
    )
    val activeColor by animateColorAsState(
        targetValue = if (isPeeking) {
            MaterialTheme.colorScheme.primary
        } else {
            indicatorColor.copy(alpha = 0.44f)
        },
        animationSpec = MotionTokens.smoothPlacement(),
        label = "chapter_rail_active_color"
    )
    val baseTrackColor by animateColorAsState(
        targetValue = if (isPeeking) {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)
        } else {
            indicatorColor.copy(alpha = 0.13f)
        },
        animationSpec = MotionTokens.smoothPlacement(),
        label = "chapter_rail_track_color"
    )
    val dotColor by animateColorAsState(
        targetValue = if (isPeeking) {
            MaterialTheme.colorScheme.primary
        } else {
            indicatorColor.copy(alpha = 0.72f)
        },
        animationSpec = MotionTokens.smoothPlacement(),
        label = "chapter_rail_dot_color"
    )
    val surfaceColor = MaterialTheme.colorScheme.surface
    val bookmarkColor = if (isPeeking) {
        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.85f)
    } else {
        indicatorColor.copy(alpha = 0.56f)
    }

    Canvas(
        modifier = modifier
            .semantics { contentDescription = desc }
            .width(12.dp)
            .height(trackHeight)
    ) {
        val centerX = size.width / 2f
        val barWidthPx = trackWidth.toPx()
        val barLeft = centerX - barWidthPx / 2f
        val barRadius = CornerRadius(barWidthPx / 2f, barWidthPx / 2f)
        val clampedFraction = fraction.coerceIn(0f, 1f)

        drawRoundRect(
            color = baseTrackColor,
            topLeft = Offset(barLeft, 0f),
            size = Size(barWidthPx, size.height),
            cornerRadius = barRadius
        )

        val activeHeight = (size.height * clampedFraction).coerceIn(barWidthPx, size.height)
        drawRoundRect(
            color = activeColor,
            topLeft = Offset(barLeft, 0f),
            size = Size(barWidthPx, activeHeight),
            cornerRadius = barRadius
        )

        val bookmarkRadiusPx = CHAPTER_RAIL_BOOKMARK_DOT_RADIUS.toPx()
        bookmarkFractions.forEach { bookmarkFraction ->
            val y = (size.height * bookmarkFraction.coerceIn(0f, 1f))
                .coerceIn(bookmarkRadiusPx, size.height - bookmarkRadiusPx)
            drawCircle(
                color = bookmarkColor,
                radius = bookmarkRadiusPx,
                center = Offset(centerX, y)
            )
        }

        if (originFraction != null) {
            val ringRadiusPx = CHAPTER_RAIL_ORIGIN_RING_RADIUS.toPx()
            val ringStrokePx = CHAPTER_RAIL_ORIGIN_RING_STROKE.toPx()
            val originY = (size.height * originFraction.coerceIn(0f, 1f))
                .coerceIn(ringRadiusPx, size.height - ringRadiusPx)
            drawCircle(
                color = surfaceColor,
                radius = ringRadiusPx,
                center = Offset(centerX, originY)
            )
            drawCircle(
                color = dotColor.copy(alpha = 0.78f),
                radius = ringRadiusPx,
                center = Offset(centerX, originY),
                style = Stroke(width = ringStrokePx)
            )
        }

        val dotRadiusPx = if (isPeeking) {
            CHAPTER_RAIL_ACTIVE_DOT_RADIUS.toPx()
        } else {
            CHAPTER_RAIL_IDLE_DOT_RADIUS.toPx()
        }
        val dotY = (size.height * clampedFraction).coerceIn(dotRadiusPx, size.height - dotRadiusPx)
        if (isCommitLocked) {
            drawCircle(
                color = dotColor.copy(alpha = 0.22f),
                radius = dotRadiusPx * 1.7f,
                center = Offset(centerX, dotY)
            )
        }
        drawCircle(
            color = dotColor,
            radius = dotRadiusPx,
            center = Offset(centerX, dotY)
        )
    }
}

@Composable
private fun ChapterFlipPeekCapsule(
    state: ChapterPeekUiState
) {
    val containerColor by animateColorAsState(
        targetValue = if (state.isCommitLocked) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = MotionTokens.smoothPlacement(),
        label = "peek_pill_container"
    )
    val contentColor by animateColorAsState(
        targetValue = if (state.isCommitLocked) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = MotionTokens.smoothPlacement(),
        label = "peek_pill_content"
    )
    val borderColor by animateColorAsState(
        targetValue = if (state.isCommitLocked) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f)
        },
        animationSpec = MotionTokens.smoothPlacement(),
        label = "peek_pill_border"
    )
    val lockedScale by animateFloatAsState(
        targetValue = if (state.isCommitLocked) PEEK_LOCKED_SCALE else 1f,
        animationSpec = MotionTokens.bouncyInteractive(),
        label = "peek_pill_scale"
    )

    val primaryText = if (!state.isScrollMode && state.totalPages > 1) {
        stringResource(R.string.reader_edge_peek_page_counter, state.targetPage, state.totalPages)
    } else {
        stringResource(R.string.reader_edge_peek_percent, (state.targetProgress * 100f).roundToInt().coerceIn(0, 100))
    }
    val deltaText = resolvePeekDeltaText(state)
    val isOnRight = state.side == SideEdgeSlot.Right

    Surface(
        shape = PillShape,
        color = containerColor,
        tonalElevation = 6.dp,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .graphicsLayer {
                val shiftPx = PEEK_PULL_FOLLOW_MAX_SHIFT.toPx() * state.inwardPullFraction
                translationX = if (isOnRight) -shiftPx else shiftPx
                scaleX = lockedScale
                scaleY = lockedScale
                transformOrigin = TransformOrigin(if (isOnRight) 1f else 0f, 0.5f)
            }
            .aperireDropShadow(shape = PillShape, level = AperireShadowLevel.Panel)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            if (isOnRight) {
                PeekLockIndicator(state = state, isOnRight = true)
            }

            Text(
                text = primaryText,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFeatureSettings = TABULAR_NUMBERS_FEATURE
                ),
                fontWeight = FontWeight.SemiBold,
                color = contentColor
            )

            AnimatedVisibility(
                visible = state.hasMovedFromOrigin && !state.isCommitLocked && deltaText != null,
                enter = expandHorizontally(animationSpec = MotionTokens.smoothPlacement()) +
                    fadeIn(animationSpec = MotionTokens.smoothPlacement()),
                exit = shrinkHorizontally(animationSpec = MotionTokens.smoothPlacement()) +
                    fadeOut(animationSpec = MotionTokens.smoothPlacement())
            ) {
                Text(
                    text = deltaText.orEmpty(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFeatureSettings = TABULAR_NUMBERS_FEATURE
                    ),
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                )
            }

            if (!isOnRight) {
                PeekLockIndicator(state = state, isOnRight = false)
            }
        }
    }
}

@Composable
private fun PeekLockIndicator(
    state: ChapterPeekUiState,
    isOnRight: Boolean
) {
    AnimatedVisibility(
        visible = state.hasMovedFromOrigin,
        enter = expandHorizontally(animationSpec = MotionTokens.smoothPlacement()) +
            fadeIn(animationSpec = MotionTokens.smoothPlacement()),
        exit = shrinkHorizontally(animationSpec = MotionTokens.smoothPlacement()) +
            fadeOut(animationSpec = MotionTokens.smoothPlacement())
    ) {
        AnimatedContent(
            targetState = state.isCommitLocked,
            transitionSpec = {
                (scaleIn(MotionTokens.bouncyInteractive(), initialScale = 0.65f) +
                    fadeIn(MotionTokens.smoothPlacement()))
                    .togetherWith(
                        scaleOut(MotionTokens.smoothPlacement(), targetScale = 0.65f) +
                            fadeOut(MotionTokens.smoothPlacement())
                    )
            },
            label = "peek_pill_leading_icon"
        ) { locked ->
            if (locked) {
                Icon(
                    imageVector = AperireIcons.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
            } else {
                val arrowTint = if (state.inwardPullFraction > 0.25f) {
                    MaterialTheme.colorScheme.primary.copy(
                        alpha = (0.45f + state.inwardPullFraction * 0.55f).coerceIn(0f, 1f)
                    )
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.52f)
                }
                Icon(
                    imageVector = if (isOnRight) {
                        AperireIcons.KeyboardArrowLeft
                    } else {
                        AperireIcons.KeyboardArrowRight
                    },
                    contentDescription = null,
                    tint = arrowTint,
                    modifier = Modifier
                        .size(14.dp)
                        .graphicsLayer {
                            val shift = PEEK_ARROW_PULL_SHIFT.toPx() * state.inwardPullFraction
                            translationX = if (isOnRight) -shift else shift
                        }
                )
            }
        }
    }
}

@Composable
private fun resolvePeekDeltaText(state: ChapterPeekUiState): String? {
    if (!state.hasMovedFromOrigin) return null
    if (!state.isScrollMode && state.totalPages > 1) {
        val pageDelta = state.targetPage - state.originPage
        if (pageDelta == 0) return null
        return if (pageDelta > 0) {
            stringResource(R.string.reader_edge_peek_delta_forward, pageDelta)
        } else {
            stringResource(R.string.reader_edge_peek_delta_backward, abs(pageDelta))
        }
    }
    val percentDelta = ((state.targetProgress - state.originFraction) * 100f).roundToInt()
    if (percentDelta == 0) return null
    return if (percentDelta > 0) {
        stringResource(R.string.reader_edge_peek_delta_percent_forward, percentDelta)
    } else {
        stringResource(R.string.reader_edge_peek_delta_percent_backward, abs(percentDelta))
    }
}
// endregion
