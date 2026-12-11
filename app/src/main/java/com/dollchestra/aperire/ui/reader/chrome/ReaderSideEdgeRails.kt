package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp as lerpFloat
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

// region 1. 入口与状态控制器

private object SideEdgeTokens {
    val EdgeTouchStripWidth = 28.dp
    val EdgeVerticalGuardTop = 64.dp
    val EdgeVerticalGuardBottom = 64.dp
    val BrightnessDragSpan = 220.dp
    val BrightnessHudWidth = 28.dp
    val BrightnessHudHeight = 152.dp
    val BrightnessHudMeniscusHeight = 2.dp
    const val BRIGHTNESS_HUD_LINGER_MS = 320L

    val ChapterRailMinHeight = 136.dp
    val ChapterRailMaxHeight = 224.dp
    const val CHAPTER_RAIL_HEIGHT_FRACTION = 0.34f
    const val CHAPTER_RAIL_VERTICAL_BIAS = 0.16f
    val ChapterRailIdleWidth = 2.dp
    val ChapterRailActiveWidth = 4.dp
    val ChapterRailIdleDotRadius = 1.75.dp
    val ChapterRailActiveDotRadius = 3.5.dp
    val ChapterRailBookmarkDotRadius = 1.5.dp
    val ChapterRailOriginRingRadius = 3.25.dp
    val ChapterRailOriginRingStroke = 1.5.dp
    val ChapterRailMaxPerPageDrag = 38.dp
    val PeekCommitLockThreshold = 44.dp
    val PeekCommitUnlockThreshold = 26.dp
    val PeekCapsuleEstimatedHalfHeight = 15.dp
    val PeekPullFollowMaxShift = 8.dp
    val PeekArrowPullShift = 2.dp
    const val PEEK_LOCKED_SCALE = 1.04f
    const val SCROLL_HAPTIC_BUCKETS = 20
    const val SCROLL_PREVIEW_DELTA_THRESHOLD = 0.004f
    const val TABULAR_NUMBERS_FEATURE = "tnum"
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

@Stable
private class SideEdgeRailController(
    initialBrightness: Float,
    initialBrightnessSide: SideEdgeSlot,
    initialChapterRailSide: SideEdgeSlot
) {
    var isBrightnessDragging by mutableStateOf(false)
    var brightnessHudSide by mutableStateOf(initialBrightnessSide)
    var hudBrightness by mutableFloatStateOf(initialBrightness)
    var lastChapterRailSide by mutableStateOf(initialChapterRailSide)
    var peekState by mutableStateOf(ChapterPeekUiState(side = initialChapterRailSide))

    var activeBrightnessSide: SideEdgeSlot? = null
    var activeChapterRailSide: SideEdgeSlot? = null
    var currentPage: Int = 1
    var totalPages: Int = 1
    var currentChapterProgress: Float = 0f
    var isScrollMode: Boolean = false
    var resolveStartBrightness: () -> Float = { ReadingSettings.DEFAULT_CUSTOM_BRIGHTNESS }
    var onPreviewBrightness: (Boolean, Float) -> Unit = { _, _ -> }
    var onCommitBrightness: (Boolean, Float) -> Unit = { _, _ -> }
    var onPreviewChapterPeek: (Float, Int) -> Unit = { _, _ -> }
    var onCommitChapterPeek: (Float, Int) -> Unit = { _, _ -> }
    var onCancelChapterPeek: (Float, Int) -> Unit = { _, _ -> }
    var onChapterPeekActiveChange: (Boolean) -> Unit = {}

    fun cancelActiveGestures() {
        val activePeek = peekState
        if (activePeek.active) {
            onCancelChapterPeek(activePeek.originProgress, activePeek.originPage)
            peekState = ChapterPeekUiState(side = lastChapterRailSide)
            onChapterPeekActiveChange(false)
        }
        if (isBrightnessDragging) {
            isBrightnessDragging = false
        }
    }
}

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

    val controller = remember {
        SideEdgeRailController(
            initialBrightness = settings.customBrightness,
            initialBrightnessSide = configuredBrightnessSide ?: SideEdgeSlot.Left,
            initialChapterRailSide = configuredChapterRailSide ?: SideEdgeSlot.Right
        )
    }
    SideEffect {
        controller.activeBrightnessSide = if (enabled) configuredBrightnessSide else null
        controller.activeChapterRailSide = if (enabled && canInteractiveChapterRail) configuredChapterRailSide else null
        controller.currentPage = currentPage
        controller.totalPages = totalPages
        controller.currentChapterProgress = currentChapterProgress
        controller.isScrollMode = isScrollMode
        controller.resolveStartBrightness = resolveStartBrightness
        controller.onPreviewBrightness = onPreviewBrightness
        controller.onCommitBrightness = onCommitBrightness
        controller.onPreviewChapterPeek = onPreviewChapterPeek
        controller.onCommitChapterPeek = onCommitChapterPeek
        controller.onCancelChapterPeek = onCancelChapterPeek
        controller.onChapterPeekActiveChange = onChapterPeekActiveChange
    }

    LaunchedEffect(enabled) {
        if (!enabled) controller.cancelActiveGestures()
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
        val chapterTrackHeight = (maxHeight * SideEdgeTokens.CHAPTER_RAIL_HEIGHT_FRACTION)
            .coerceIn(SideEdgeTokens.ChapterRailMinHeight, SideEdgeTokens.ChapterRailMaxHeight)

        val gestureMetrics = remember(density, viewConfiguration, chapterTrackHeight) {
            with(density) {
                EdgeGestureMetrics(
                    edgeTouchWidthPx = SideEdgeTokens.EdgeTouchStripWidth.toPx(),
                    topGuardPx = SideEdgeTokens.EdgeVerticalGuardTop.toPx(),
                    bottomGuardPx = SideEdgeTokens.EdgeVerticalGuardBottom.toPx(),
                    brightnessDragSpanPx = SideEdgeTokens.BrightnessDragSpan.toPx(),
                    chapterTrackHeightPx = chapterTrackHeight.toPx(),
                    maxPerPagePx = SideEdgeTokens.ChapterRailMaxPerPageDrag.toPx(),
                    commitLockThresholdPx = SideEdgeTokens.PeekCommitLockThreshold.toPx(),
                    commitUnlockThresholdPx = SideEdgeTokens.PeekCommitUnlockThreshold.toPx(),
                    touchSlopPx = viewConfiguration.touchSlop
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(gestureMetrics, haptics, controller) {
                    awaitEachGesture {
                        trackSideEdgeGesture(
                            metrics = gestureMetrics,
                            controller = controller,
                            haptics = haptics
                        )
                    }
                }
        ) {
            content()
        }

        SideEdgeVisualOverlays(
            controller = controller,
            configuredBrightnessSide = configuredBrightnessSide,
            configuredChapterRailSide = configuredChapterRailSide,
            canInteractiveChapterRail = canInteractiveChapterRail,
            chapterEdgeRailMode = settings.chapterEdgeRailMode,
            idleVisible = idleVisible,
            suppressIdleChapterRail = suppressIdleChapterRail,
            leftInset = leftInset,
            rightInset = rightInset,
            chapterTrackHeight = chapterTrackHeight,
            chapterTrackHeightPx = gestureMetrics.chapterTrackHeightPx,
            currentChapterFraction = currentChapterFraction,
            bookmarkFractions = chapterBookmarkFractions,
            indicatorColor = indicatorColor
        )
    }
}

// endregion

// region 2. 侧边纵向手势会话状态机

private interface EdgeDragSession {
    fun start()
    fun update(totalDx: Float, stepDx: Float, stepDy: Float)
    fun finish(cancelled: Boolean)
}

private suspend fun AwaitPointerEventScope.trackSideEdgeGesture(
    metrics: EdgeGestureMetrics,
    controller: SideEdgeRailController,
    haptics: AperireHaptics
) {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    val downPos = down.position
    val session = createCandidateSession(downPos, size.width, size.height, metrics, controller, haptics) ?: return
    val lockedPos = awaitVerticalEdgeLock(down.id, downPos, metrics.touchSlopPx) ?: return

    session.start()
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
    session: EdgeDragSession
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

private fun createCandidateSession(
    downPos: Offset,
    width: Int,
    height: Int,
    metrics: EdgeGestureMetrics,
    controller: SideEdgeRailController,
    haptics: AperireHaptics
): EdgeDragSession? {
    if (downPos.y < metrics.topGuardPx || downPos.y > height - metrics.bottomGuardPx) return null
    val touchSide = when {
        downPos.x <= metrics.edgeTouchWidthPx -> SideEdgeSlot.Left
        downPos.x >= width - metrics.edgeTouchWidthPx -> SideEdgeSlot.Right
        else -> return null
    }
    return when (touchSide) {
        controller.activeBrightnessSide -> BrightnessDragSession(touchSide, metrics, controller, haptics)
        controller.activeChapterRailSide -> ChapterPeekDragSession(touchSide, metrics, controller, haptics)
        else -> null
    }
}

private class BrightnessDragSession(
    private val side: SideEdgeSlot,
    private val metrics: EdgeGestureMetrics,
    private val controller: SideEdgeRailController,
    private val haptics: AperireHaptics
) : EdgeDragSession {
    private var latestBrightness = ReadingSettings.DEFAULT_CUSTOM_BRIGHTNESS
    private var hitMin = false
    private var hitMax = false

    override fun start() {
        latestBrightness = controller.resolveStartBrightness().coerceIn(
            ReadingSettings.MIN_CUSTOM_BRIGHTNESS,
            ReadingSettings.MAX_CUSTOM_BRIGHTNESS
        )
        hitMin = latestBrightness <= ReadingSettings.MIN_CUSTOM_BRIGHTNESS
        hitMax = latestBrightness >= ReadingSettings.MAX_CUSTOM_BRIGHTNESS
        controller.hudBrightness = latestBrightness
        controller.brightnessHudSide = side
        controller.isBrightnessDragging = true
        haptics.subtleTick()
    }

    override fun update(totalDx: Float, stepDx: Float, stepDy: Float) {
        val next = ReaderEdgeRailMath.computeDraggedBrightness(
            startBrightness = latestBrightness,
            deltaY = stepDy,
            trackHeightPx = metrics.brightnessDragSpanPx
        )
        val isAtMin = next <= ReadingSettings.MIN_CUSTOM_BRIGHTNESS
        val isAtMax = next >= ReadingSettings.MAX_CUSTOM_BRIGHTNESS
        val crossedMin = isAtMin && !hitMin
        val crossedMax = isAtMax && !hitMax
        if (crossedMin || crossedMax) {
            haptics.subtleTick()
        }
        hitMin = isAtMin
        hitMax = isAtMax
        latestBrightness = next
        controller.hudBrightness = next
        controller.onPreviewBrightness(false, next)
    }

    override fun finish(cancelled: Boolean) {
        controller.isBrightnessDragging = false
        controller.onCommitBrightness(false, latestBrightness)
    }
}

private class ChapterPeekDragSession(
    private val side: SideEdgeSlot,
    private val metrics: EdgeGestureMetrics,
    private val controller: SideEdgeRailController,
    private val haptics: AperireHaptics
) : EdgeDragSession {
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

    override fun start() {
        peekTotalPages = controller.totalPages.coerceAtLeast(1)
        peekScrollMode = controller.isScrollMode
        originPage = controller.currentPage.coerceIn(1, peekTotalPages)
        originProgress = controller.currentChapterProgress.coerceIn(0f, 1f)
        originFraction = ReaderEdgeRailMath.computeChapterFraction(
            currentPage = originPage,
            totalPages = peekTotalPages,
            chapterProgress = originProgress,
            isScrollMode = peekScrollMode
        )
        lastPeekPage = originPage
        currentPeekProgress = originFraction
        lastScrollBucket = (originFraction * SideEdgeTokens.SCROLL_HAPTIC_BUCKETS).roundToInt()
        controller.peekState = ChapterPeekUiState(
            active = true,
            side = side,
            originPage = originPage,
            originProgress = originProgress,
            originFraction = originFraction,
            targetPage = originPage,
            targetProgress = originFraction,
            totalPages = peekTotalPages,
            isScrollMode = peekScrollMode
        )
        controller.onChapterPeekActiveChange(true)
        haptics.subtleTick()
    }

    override fun update(totalDx: Float, stepDx: Float, stepDy: Float) {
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
            abs(target.progress - currentPeekProgress) >= SideEdgeTokens.SCROLL_PREVIEW_DELTA_THRESHOLD
        }
        if (targetChanged) {
            emitPeekStepHaptic(pagedMode, target.progress)
            lastPeekPage = target.page
            currentPeekProgress = target.progress
            controller.onPreviewChapterPeek(target.progress, target.page)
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
        controller.peekState = ChapterPeekUiState(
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
    }

    override fun finish(cancelled: Boolean) {
        if (!cancelled && isCommitLocked && hasMoved) {
            controller.onCommitChapterPeek(currentPeekProgress, lastPeekPage)
        } else {
            controller.onCancelChapterPeek(originProgress, originPage)
        }
        controller.peekState = ChapterPeekUiState(side = side)
        controller.onChapterPeekActiveChange(false)
    }

    private fun emitPeekStepHaptic(pagedMode: Boolean, progress: Float) {
        if (pagedMode) {
            haptics.subtleTick()
            return
        }
        val bucket = (progress * SideEdgeTokens.SCROLL_HAPTIC_BUCKETS).roundToInt()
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
    controller: SideEdgeRailController,
    configuredBrightnessSide: SideEdgeSlot?,
    configuredChapterRailSide: SideEdgeSlot?,
    canInteractiveChapterRail: Boolean,
    chapterEdgeRailMode: ChapterEdgeRailMode,
    idleVisible: Boolean,
    suppressIdleChapterRail: Boolean,
    leftInset: Dp,
    rightInset: Dp,
    chapterTrackHeight: Dp,
    chapterTrackHeightPx: Float,
    currentChapterFraction: Float,
    bookmarkFractions: List<Float>,
    indicatorColor: Color
) {
    BrightnessHudOverlay(
        controller = controller,
        configuredBrightnessSide = configuredBrightnessSide,
        leftInset = leftInset,
        rightInset = rightInset
    )
    ChapterRailOverlays(
        controller = controller,
        configuredChapterRailSide = configuredChapterRailSide,
        canInteractiveChapterRail = canInteractiveChapterRail,
        chapterEdgeRailMode = chapterEdgeRailMode,
        idleVisible = idleVisible,
        suppressIdleChapterRail = suppressIdleChapterRail,
        leftInset = leftInset,
        rightInset = rightInset,
        chapterTrackHeight = chapterTrackHeight,
        chapterTrackHeightPx = chapterTrackHeightPx,
        currentChapterFraction = currentChapterFraction,
        bookmarkFractions = bookmarkFractions,
        indicatorColor = indicatorColor
    )
}

@Composable
private fun BoxScope.BrightnessHudOverlay(
    controller: SideEdgeRailController,
    configuredBrightnessSide: SideEdgeSlot?,
    leftInset: Dp,
    rightInset: Dp
) {
    var isBrightnessHudVisible by remember { mutableStateOf(false) }
    val isBrightnessDragging = controller.isBrightnessDragging
    LaunchedEffect(isBrightnessDragging) {
        if (isBrightnessDragging) {
            isBrightnessHudVisible = true
        } else if (isBrightnessHudVisible) {
            delay(SideEdgeTokens.BRIGHTNESS_HUD_LINGER_MS)
            isBrightnessHudVisible = false
        }
    }

    SideEffect {
        if (configuredBrightnessSide != null && !isBrightnessHudVisible) {
            controller.brightnessHudSide = configuredBrightnessSide
        }
    }

    val isBrightnessOnLeft = controller.brightnessHudSide == SideEdgeSlot.Left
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
        EdgeBrightnessHudCapsule(brightnessProvider = { controller.hudBrightness })
    }
}

@Composable
private fun BoxScope.ChapterRailOverlays(
    controller: SideEdgeRailController,
    configuredChapterRailSide: SideEdgeSlot?,
    canInteractiveChapterRail: Boolean,
    chapterEdgeRailMode: ChapterEdgeRailMode,
    idleVisible: Boolean,
    suppressIdleChapterRail: Boolean,
    leftInset: Dp,
    rightInset: Dp,
    chapterTrackHeight: Dp,
    chapterTrackHeightPx: Float,
    currentChapterFraction: Float,
    bookmarkFractions: List<Float>,
    indicatorColor: Color
) {
    val isPeeking by remember(controller) { derivedStateOf { controller.peekState.active } }
    SideEffect {
        if (configuredChapterRailSide != null && !isPeeking) {
            controller.lastChapterRailSide = configuredChapterRailSide
        }
    }

    val idleRailEnabled = chapterEdgeRailMode == ChapterEdgeRailMode.Always && idleVisible && !suppressIdleChapterRail
    val showChapterRailVisual = configuredChapterRailSide != null &&
        canInteractiveChapterRail &&
        (isPeeking || idleRailEnabled)
    val chapterRailAlphaState = animateFloatAsState(
        targetValue = if (showChapterRailVisual) 1f else 0f,
        animationSpec = tween(durationMillis = 150),
        label = "chapter_edge_rail_alpha"
    )
    val shouldComposeRail by remember { derivedStateOf { chapterRailAlphaState.value > 0.005f } }

    val chapterRailSide = if (isPeeking) controller.peekState.side else controller.lastChapterRailSide
    val isChapterOnRight = chapterRailSide == SideEdgeSlot.Right
    val chapterRailAlignment = BiasAlignment(
        horizontalBias = if (isChapterOnRight) 1f else -1f,
        verticalBias = SideEdgeTokens.CHAPTER_RAIL_VERTICAL_BIAS
    )

    if (shouldComposeRail) {
        ChapterEdgeTrack(
            fractionProvider = {
                val peek = controller.peekState
                if (peek.active) peek.targetProgress else currentChapterFraction
            },
            originFractionProvider = {
                val peek = controller.peekState
                if (peek.active) peek.originFraction else null
            },
            isCommitLockedProvider = { controller.peekState.isCommitLocked },
            bookmarkFractions = bookmarkFractions,
            trackHeight = chapterTrackHeight,
            isPeeking = isPeeking,
            indicatorColor = indicatorColor,
            modifier = Modifier
                .align(chapterRailAlignment)
                .displayCutoutPadding()
                .padding(
                    start = if (isChapterOnRight) 0.dp else leftInset,
                    end = if (isChapterOnRight) rightInset else 0.dp
                )
                .graphicsLayer { alpha = chapterRailAlphaState.value }
        )
    }

    val capsuleTransformOrigin = TransformOrigin(if (isChapterOnRight) 1f else 0f, 0.5f)
    AnimatedVisibility(
        visible = isPeeking,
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
            .graphicsLayer {
                val halfTrackPx = chapterTrackHeightPx / 2f
                val halfCapsulePx = SideEdgeTokens.PeekCapsuleEstimatedHalfHeight.toPx()
                val clampedLimit = (halfTrackPx - halfCapsulePx).coerceAtLeast(0f)
                translationY = ((controller.peekState.targetProgress - 0.5f) * chapterTrackHeightPx)
                    .coerceIn(-clampedLimit, clampedLimit)
            }
    ) {
        ChapterFlipPeekCapsule(state = controller.peekState)
    }
}

@Composable
private fun EdgeBrightnessHudCapsule(
    brightnessProvider: () -> Float
) {
    val desc = stringResource(R.string.reader_edge_brightness_desc)
    val fillColor = MaterialTheme.colorScheme.primaryContainer
    val meniscusColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    val iconTint = MaterialTheme.colorScheme.primary
    val iconTier by remember(brightnessProvider) {
        derivedStateOf {
            val clamped = brightnessProvider().coerceIn(
                ReadingSettings.MIN_CUSTOM_BRIGHTNESS,
                ReadingSettings.MAX_CUSTOM_BRIGHTNESS
            )
            when {
                clamped < 0.34f -> 0
                clamped < 0.68f -> 1
                else -> 2
            }
        }
    }
    val brightnessIcon = when (iconTier) {
        0 -> AperireIcons.BrightnessLow
        1 -> AperireIcons.Brightness6
        else -> AperireIcons.BrightnessHigh
    }

    Surface(
        shape = PillShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f)),
        modifier = Modifier
            .width(SideEdgeTokens.BrightnessHudWidth)
            .height(SideEdgeTokens.BrightnessHudHeight)
            .semantics { contentDescription = desc }
            .aperireDropShadow(shape = PillShape, level = AperireShadowLevel.Panel)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val clamped = brightnessProvider().coerceIn(
                    ReadingSettings.MIN_CUSTOM_BRIGHTNESS,
                    ReadingSettings.MAX_CUSTOM_BRIGHTNESS
                )
                val fillHeight = (size.height * clamped).coerceIn(0f, size.height)
                val fillTop = size.height - fillHeight
                drawRect(
                    color = fillColor,
                    topLeft = Offset(0f, fillTop),
                    size = Size(size.width, fillHeight)
                )
                if (fillHeight > 0f && clamped < 0.99f) {
                    drawRect(
                        color = meniscusColor,
                        topLeft = Offset(0f, fillTop),
                        size = Size(size.width, SideEdgeTokens.BrightnessHudMeniscusHeight.toPx())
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
    fractionProvider: () -> Float,
    originFractionProvider: () -> Float?,
    isCommitLockedProvider: () -> Boolean,
    bookmarkFractions: List<Float>,
    trackHeight: Dp,
    isPeeking: Boolean,
    indicatorColor: Color,
    modifier: Modifier = Modifier
) {
    val desc = stringResource(R.string.reader_edge_chapter_rail_desc)
    val peekProgressState = animateFloatAsState(
        targetValue = if (isPeeking) 1f else 0f,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "chapter_rail_peek_progress"
    )
    val primaryColor = MaterialTheme.colorScheme.primary
    val idleActiveColor = indicatorColor.copy(alpha = 0.44f)
    val idleTrackColor = indicatorColor.copy(alpha = 0.13f)
    val peekTrackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)
    val idleDotColor = indicatorColor.copy(alpha = 0.72f)
    val surfaceColor = MaterialTheme.colorScheme.surface
    val idleBookmarkColor = indicatorColor.copy(alpha = 0.56f)
    val peekBookmarkColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.85f)

    Canvas(
        modifier = modifier
            .semantics { contentDescription = desc }
            .width(12.dp)
            .height(trackHeight)
    ) {
        val peekProgress = peekProgressState.value
        val centerX = size.width / 2f
        val barWidthPx = lerpFloat(
            SideEdgeTokens.ChapterRailIdleWidth.toPx(),
            SideEdgeTokens.ChapterRailActiveWidth.toPx(),
            peekProgress
        )
        val barLeft = centerX - barWidthPx / 2f
        val barRadius = CornerRadius(barWidthPx / 2f, barWidthPx / 2f)
        val clampedFraction = fractionProvider().coerceIn(0f, 1f)
        val baseTrackColor = lerp(idleTrackColor, peekTrackColor, peekProgress)
        val activeColor = lerp(idleActiveColor, primaryColor, peekProgress)
        val dotColor = lerp(idleDotColor, primaryColor, peekProgress)
        val bookmarkColor = lerp(idleBookmarkColor, peekBookmarkColor, peekProgress)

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

        val bookmarkRadiusPx = SideEdgeTokens.ChapterRailBookmarkDotRadius.toPx()
        bookmarkFractions.forEach { bookmarkFraction ->
            val y = (size.height * bookmarkFraction.coerceIn(0f, 1f))
                .coerceIn(bookmarkRadiusPx, size.height - bookmarkRadiusPx)
            drawCircle(
                color = bookmarkColor,
                radius = bookmarkRadiusPx,
                center = Offset(centerX, y)
            )
        }

        val originFraction = originFractionProvider()
        if (originFraction != null) {
            val ringRadiusPx = SideEdgeTokens.ChapterRailOriginRingRadius.toPx()
            val ringStrokePx = SideEdgeTokens.ChapterRailOriginRingStroke.toPx()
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

        val dotRadiusPx = lerpFloat(
            SideEdgeTokens.ChapterRailIdleDotRadius.toPx(),
            SideEdgeTokens.ChapterRailActiveDotRadius.toPx(),
            peekProgress
        )
        val dotY = (size.height * clampedFraction).coerceIn(dotRadiusPx, size.height - dotRadiusPx)
        if (isCommitLockedProvider()) {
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
    val lockProgressState = animateFloatAsState(
        targetValue = if (state.isCommitLocked) 1f else 0f,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "peek_pill_lock_progress"
    )
    val lockedScaleState = animateFloatAsState(
        targetValue = if (state.isCommitLocked) SideEdgeTokens.PEEK_LOCKED_SCALE else 1f,
        animationSpec = MotionTokens.bouncyInteractive(),
        label = "peek_pill_scale"
    )

    val idleContainer = MaterialTheme.colorScheme.surfaceContainerHigh
    val lockedContainer = MaterialTheme.colorScheme.primaryContainer
    val idleBorder = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f)
    val lockedBorder = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    val contentColor = if (state.isCommitLocked) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    val primaryText = if (!state.isScrollMode && state.totalPages > 1) {
        stringResource(R.string.reader_edge_peek_page_counter, state.targetPage, state.totalPages)
    } else {
        stringResource(R.string.reader_edge_peek_percent, (state.targetProgress * 100f).roundToInt().coerceIn(0, 100))
    }
    val deltaText = resolvePeekDeltaText(state)
    val isOnRight = state.side == SideEdgeSlot.Right

    Box(
        modifier = Modifier
            .graphicsLayer {
                val shiftPx = SideEdgeTokens.PeekPullFollowMaxShift.toPx() * state.inwardPullFraction
                translationX = if (isOnRight) -shiftPx else shiftPx
                val scale = lockedScaleState.value
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(if (isOnRight) 1f else 0f, 0.5f)
            }
            .aperireDropShadow(shape = PillShape, level = AperireShadowLevel.Panel)
            .clip(PillShape)
            .drawBehind {
                val p = lockProgressState.value
                val radius = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(color = lerp(idleContainer, lockedContainer, p), cornerRadius = radius)
                drawRoundRect(
                    color = lerp(idleBorder, lockedBorder, p),
                    cornerRadius = radius,
                    style = Stroke(width = 1.dp.toPx())
                )
            }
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
                    fontFeatureSettings = SideEdgeTokens.TABULAR_NUMBERS_FEATURE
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
                        fontFeatureSettings = SideEdgeTokens.TABULAR_NUMBERS_FEATURE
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
                            val shift = SideEdgeTokens.PeekArrowPullShift.toPx() * state.inwardPullFraction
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
