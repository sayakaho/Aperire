package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.ReaderDockAction
import com.dollchestra.aperire.domain.reader.ReaderDockMath
import com.dollchestra.aperire.ui.designsystem.kit.DockMetrics
import com.dollchestra.aperire.ui.designsystem.kit.FloatingDockSurface
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import com.dollchestra.aperire.ui.designsystem.theme.isDark
import com.dollchestra.aperire.ui.designsystem.theme.isPureDark
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

// region 1. 对外契约与 Dock 主入口

private object DockTokens {
    val HorizontalMargin = 20.dp
    val ContainerMaxWidth = 560.dp
    val SubPanelMaxWidth = 480.dp
    val SubPanelBottomGap = 10.dp
    val SubPanelPadding = 14.dp
    val ActionSlotSize = 48.dp
    val ActionIconSize = 24.dp
    val CardCorner = 16.dp
    val CardShape = RoundedCornerShape(CardCorner)
    val CardHeight = 52.dp
    val CardActiveCorner = CardHeight / 2
    val CardBorderWidth = 0.5.dp
    val CardHorizontalPadding = 14.dp
    val CardIconLabelGap = 10.dp
    const val PANEL_COLUMNS = 2
    const val PANEL_ROWS_PER_PAGE = 3
    const val PANEL_ITEMS_PER_PAGE = PANEL_COLUMNS * PANEL_ROWS_PER_PAGE
    val PanelRowSpacing = 6.dp
    val PanelColSpacing = 8.dp
    val PanelPageSpacing = 12.dp
    val PanelHorizontalPadding = 10.dp
    val PanelVerticalPadding = 14.dp
    val EdgeTriggerWidth = 34.dp
    val EdgeBottomSlop = 6.dp
    val EdgeTopSlop = 28.dp
    const val EDGE_DWELL_DURATION_NS = 360_000_000L
    const val EDGE_COOLDOWN_DURATION_NS = 300_000_000L
    const val EDGE_SCROLL_DURATION_MS = 280
}

private class MutableRef<T>(var value: T)

sealed interface ReaderDockPanel {
    data object Progress : ReaderDockPanel
    data object MoreActions : ReaderDockPanel
    data class ActionConfig(val action: ReaderDockAction) : ReaderDockPanel
}

sealed interface DockActionItem {
    val action: ReaderDockAction
    val contentDescription: String
    val label: String
    val enabled: Boolean get() = true
    val dismissOnInvoke: Boolean get() = this is SheetLauncher

    data class SheetLauncher(
        override val action: ReaderDockAction,
        val icon: ImageVector,
        override val contentDescription: String,
        override val label: String = contentDescription,
        val isSheetOpen: Boolean = false,
        override val enabled: Boolean = true,
        override val dismissOnInvoke: Boolean = true,
        val onClick: () -> Unit
    ) : DockActionItem

    data class PanelLauncher(
        override val action: ReaderDockAction,
        val icon: ImageVector,
        override val contentDescription: String,
        override val label: String = contentDescription,
        val isPanelOpen: Boolean = false,
        val isHighlighted: Boolean = isPanelOpen,
        override val enabled: Boolean = true,
        val onOpenPanel: () -> Unit
    ) : DockActionItem {
        override val dismissOnInvoke: Boolean = false
    }

    data class ToggleShortcut(
        override val action: ReaderDockAction,
        val inactiveIcon: ImageVector,
        val activeIcon: ImageVector = inactiveIcon,
        override val contentDescription: String,
        override val label: String = contentDescription,
        val isActive: Boolean,
        override val enabled: Boolean = true,
        val onToggle: () -> Unit
    ) : DockActionItem

    data class CycleShortcut(
        override val action: ReaderDockAction,
        val icon: ImageVector,
        override val contentDescription: String,
        override val label: String = contentDescription,
        override val enabled: Boolean = true,
        val onCycle: () -> Unit
    ) : DockActionItem
}

@Composable
fun ReaderDock(
    visible: Boolean,
    currentChapterTitle: String,
    onProgressChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    currentProgressPercent: Float = 0f,
    currentChapterIndex: Int = -1,
    chapters: List<Chapter> = emptyList(),
    chapterBreakpoints: FloatArray = FloatArray(0),
    visibleDividers: List<Float> = emptyList(),
    canPrevChapter: Boolean = false,
    canNextChapter: Boolean = false,
    onPrevChapter: () -> Unit = {},
    onNextChapter: () -> Unit = {},
    actions: List<DockActionItem> = emptyList(),
    activePanel: ReaderDockPanel = ReaderDockPanel.Progress,
    onSelectPanel: (ReaderDockPanel) -> Unit = {},
    onReorderActions: (List<ReaderDockAction>) -> Unit = {},
    actionConfigContent: (@Composable (ReaderDockAction) -> Unit)? = null
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            animationSpec = MotionTokens.smoothPlacement(),
            initialOffsetY = { it }
        ) + fadeIn(animationSpec = MotionTokens.smoothPlacement()),
        exit = slideOutVertically(
            animationSpec = MotionTokens.smoothPlacement(),
            targetOffsetY = { it }
        ) + fadeOut(animationSpec = MotionTokens.smoothPlacement()),
        modifier = modifier
    ) {
        val haptic = LocalHapticFeedback.current

        val actionOrder = remember(actions) { actions.map { it.action } }
        val itemsByAction = remember(actions) { actions.associateBy { it.action } }
        val reorderState = rememberDockReorderState(actionOrder)
        SideEffect {
            reorderState.haptic = haptic
            reorderState.onCommit = onReorderActions
        }
        LaunchedEffect(actionOrder) { reorderState.syncExternal(actionOrder) }

        val orderedActions = remember(reorderState.order, itemsByAction) {
            reorderState.order.mapNotNull(itemsByAction::get)
        }
        val hasOverflow = orderedActions.size > ReaderDockMath.PINNED_SLOT_COUNT
        val pinnedActions = remember(orderedActions) {
            orderedActions.take(ReaderDockMath.PINNED_SLOT_COUNT)
        }
        val overflowActions = remember(orderedActions) {
            orderedActions.drop(ReaderDockMath.PINNED_SLOT_COUNT)
        }

        val resolvedPanel = if (activePanel == ReaderDockPanel.MoreActions && !hasOverflow) {
            ReaderDockPanel.Progress
        } else {
            activePanel
        }
        val isMoreActionsOpen = resolvedPanel == ReaderDockPanel.MoreActions
        val isReorderActive = hasOverflow && isMoreActionsOpen

        LaunchedEffect(isReorderActive) {
            if (!isReorderActive) {
                reorderState.cancelOrFinishDrag()
            }
        }
        DisposableEffect(reorderState) {
            onDispose {
                reorderState.cancelOrFinishDrag()
            }
        }

        val panelShadowBleedH = AperireShadowLevel.Panel.bleedHorizontal
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .displayCutoutPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = DockTokens.HorizontalMargin - panelShadowBleedH, vertical = DockMetrics.BottomMargin)
                .onPlaced { reorderState.root = it },
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .widthIn(max = DockTokens.ContainerMaxWidth + panelShadowBleedH * 2)
                    .fillMaxWidth()
            ) {
                AnimatedContent(
                    targetState = resolvedPanel,
                    contentAlignment = Alignment.BottomCenter,
                    transitionSpec = {
                        val isTargetProgress = targetState == ReaderDockPanel.Progress
                        val isInitialProgress = initialState == ReaderDockPanel.Progress
                        val contentTransform = when {
                            isInitialProgress && !isTargetProgress -> {
                                (fadeIn(MotionTokens.smoothPlacement()) +
                                    scaleIn(
                                        animationSpec = MotionTokens.bouncyInteractive(),
                                        initialScale = 0.90f,
                                        transformOrigin = TransformOrigin(0.5f, 1f)
                                    ) +
                                    slideInVertically(MotionTokens.smoothPlacement()) { it / 12 }) togetherWith
                                    (fadeOut(MotionTokens.smoothPlacement()) +
                                        scaleOut(
                                            animationSpec = MotionTokens.smoothPlacement(),
                                            targetScale = 0.94f,
                                            transformOrigin = TransformOrigin(0.5f, 1f)
                                        ))
                            }
                            !isInitialProgress && isTargetProgress -> {
                                (fadeIn(MotionTokens.smoothPlacement()) +
                                    scaleIn(
                                        animationSpec = MotionTokens.smoothPlacement(),
                                        initialScale = 0.94f,
                                        transformOrigin = TransformOrigin(0.5f, 1f)
                                    )) togetherWith
                                    (fadeOut(MotionTokens.smoothPlacement()) +
                                        scaleOut(
                                            animationSpec = MotionTokens.smoothPlacement(),
                                            targetScale = 0.90f,
                                            transformOrigin = TransformOrigin(0.5f, 1f)
                                        ) +
                                        slideOutVertically(MotionTokens.smoothPlacement()) { it / 12 })
                            }
                            targetState is ReaderDockPanel.ActionConfig && initialState is ReaderDockPanel.MoreActions -> {
                                (slideInHorizontally(MotionTokens.smoothPlacement()) { it / 4 } +
                                    fadeIn(MotionTokens.smoothPlacement())) togetherWith
                                    (slideOutHorizontally(MotionTokens.smoothPlacement()) { -it / 4 } +
                                        fadeOut(MotionTokens.smoothPlacement()))
                            }
                            else -> {
                                (slideInHorizontally(MotionTokens.smoothPlacement()) { -it / 4 } +
                                    fadeIn(MotionTokens.smoothPlacement())) togetherWith
                                    (slideOutHorizontally(MotionTokens.smoothPlacement()) { it / 4 } +
                                        fadeOut(MotionTokens.smoothPlacement()))
                            }
                        }
                        contentTransform.using(
                            SizeTransform(clip = false) { _, _ -> MotionTokens.smoothPlacement() }
                        )
                    },
                    label = "reader_dock_panel_transition",
                    modifier = Modifier.fillMaxWidth()
                ) { panel ->
                    when (panel) {
                        ReaderDockPanel.Progress -> {
                            ReaderProgressPanel(
                                isVisible = resolvedPanel == ReaderDockPanel.Progress,
                                currentChapterTitle = currentChapterTitle,
                                currentProgressPercent = currentProgressPercent,
                                currentChapterIndex = currentChapterIndex,
                                chapters = chapters,
                                chapterBreakpoints = chapterBreakpoints,
                                visibleDividers = visibleDividers,
                                canPrevChapter = canPrevChapter,
                                canNextChapter = canNextChapter,
                                onProgressChange = onProgressChange,
                                onPrevChapter = onPrevChapter,
                                onNextChapter = onNextChapter,
                                modifier = Modifier.padding(horizontal = panelShadowBleedH)
                            )
                        }
                        ReaderDockPanel.MoreActions -> {
                            ActionPanelSection(
                                overflowActions = overflowActions,
                                reorderState = reorderState,
                                reorderEnabled = isReorderActive,
                                onDismissRequest = { onSelectPanel(ReaderDockPanel.Progress) }
                            )
                        }
                        is ReaderDockPanel.ActionConfig -> {
                            DockSubPanelSurface {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(DockTokens.SubPanelPadding)
                                ) {
                                    actionConfigContent?.invoke(panel.action)
                                }
                            }
                        }
                    }
                }

                if (orderedActions.isNotEmpty()) {
                    FloatingDockSurface(
                        modifier = Modifier
                            .padding(horizontal = panelShadowBleedH)
                            .widthIn(max = DockTokens.SubPanelMaxWidth)
                            .fillMaxWidth()
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            pinnedActions.forEachIndexed { index, action ->
                                ReorderSlot(
                                    state = reorderState,
                                    index = index,
                                    action = action.action,
                                    enabled = isReorderActive,
                                    wellShape = CircleShape,
                                    modifier = Modifier.size(DockTokens.ActionSlotSize)
                                ) {
                                    DockActionButton(action = action)
                                }
                            }

                            if (hasOverflow) {
                                MoreActionButton(
                                    isOpen = isMoreActionsOpen,
                                    onClick = {
                                        val nextPanel = if (isMoreActionsOpen) {
                                            ReaderDockPanel.Progress
                                        } else {
                                            ReaderDockPanel.MoreActions
                                        }
                                        onSelectPanel(nextPanel)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            val ghostItem = reorderState.draggingAction?.let(itemsByAction::get)
            if (ghostItem != null) {
                MorphingGhost(
                    state = reorderState,
                    item = ghostItem,
                    modifier = Modifier.align(Alignment.TopStart)
                )
            }
        }
    }
}

// endregion

// region 2. 动作按钮与二级面板容器

@Composable
private fun DockSubPanelSurface(
    modifier: Modifier = Modifier,
    surfaceModifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val panelShadowBleedH = AperireShadowLevel.Panel.bleedHorizontal
    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = panelShadowBleedH,
                end = panelShadowBleedH,
                top = AperireShadowLevel.Panel.bleedTop,
                bottom = DockTokens.SubPanelBottomGap
            )
    ) {
        Surface(
            shape = ExpressiveShapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
            modifier = surfaceModifier
                .widthIn(max = DockTokens.SubPanelMaxWidth)
                .fillMaxWidth()
                .aperireDropShadow(
                    shape = ExpressiveShapes.large,
                    level = AperireShadowLevel.Panel
                ),
            content = content
        )
    }
}

internal fun DockActionItem.invoke() {
    when (this) {
        is DockActionItem.SheetLauncher -> onClick()
        is DockActionItem.PanelLauncher -> onOpenPanel()
        is DockActionItem.ToggleShortcut -> onToggle()
        is DockActionItem.CycleShortcut -> onCycle()
    }
}

internal fun DockActionItem.displayIcon(): ImageVector = when (this) {
    is DockActionItem.SheetLauncher -> icon
    is DockActionItem.PanelLauncher -> icon
    is DockActionItem.ToggleShortcut -> if (isActive) activeIcon else inactiveIcon
    is DockActionItem.CycleShortcut -> icon
}

internal fun DockActionItem.isItemActive(): Boolean = when (this) {
    is DockActionItem.SheetLauncher -> isSheetOpen
    is DockActionItem.PanelLauncher -> isPanelOpen || isHighlighted
    is DockActionItem.ToggleShortcut -> isActive
    is DockActionItem.CycleShortcut -> false
}

/**
 * 阅读器次要功能面板：与底部 Dock 同树内联渲染、叠放于进度控制区位置，
 * 使面板磁贴与 Dock 槽位共享 [DockReorderState] 的根坐标系以支持跨区拖拽重排。
 * 面板槽位全局索引自 [ReaderDockMath.PINNED_SLOT_COUNT] 起按 2 列行优先编号。
 */
@Composable
private fun ActionPanelSection(
    overflowActions: List<DockActionItem>,
    reorderState: DockReorderState,
    reorderEnabled: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val pages = remember(overflowActions) {
        overflowActions.chunked(DockTokens.PANEL_ITEMS_PER_PAGE)
    }
    val pageCount = pages.size.coerceAtLeast(1)
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { pageCount })
    val rowsToReserve = if (pageCount > 1) {
        DockTokens.PANEL_ROWS_PER_PAGE
    } else {
        ((overflowActions.size + DockTokens.PANEL_COLUMNS - 1) / DockTokens.PANEL_COLUMNS)
            .coerceAtLeast(1)
    }
    val pagerHeight = DockTokens.CardHeight * rowsToReserve +
        DockTokens.PanelRowSpacing * (rowsToReserve - 1)

    val panelCoordinatesRef = remember { MutableRef<LayoutCoordinates?>(null) }
    val pageTurnJobRef = remember { MutableRef<Job?>(null) }

    val edgeWidthPx = with(density) { DockTokens.EdgeTriggerWidth.toPx() }
    val topSlopPx = with(density) { DockTokens.EdgeTopSlop.toPx() }
    val bottomSlopPx = with(density) { DockTokens.EdgeBottomSlop.toPx() }
    val verticalPaddingPx = with(density) { DockTokens.PanelVerticalPadding.toPx() }
    val rowPitchPx = with(density) { (DockTokens.CardHeight + DockTokens.PanelRowSpacing).toPx() }

    val resolvePanelBounds: () -> Rect? = remember(reorderState) {
        {
            val root = reorderState.root
            val coords = panelCoordinatesRef.value
            if (root != null && coords != null && root.isAttached && coords.isAttached) {
                root.localBoundingBoxOf(coords, clipBounds = false)
            } else {
                null
            }
        }
    }

    LaunchedEffect(pagerState, reorderState) {
        snapshotFlow { pagerState.isScrollInProgress to pagerState.currentPage }
            .collect { (isScrolling, currentPage) ->
                val isPageTurning = pageTurnJobRef.value?.isActive == true
                reorderState.hitTestSuspended = isScrolling || isPageTurning
                if (!isScrolling && !isPageTurning) {
                    reorderState.activeOverflowPage = currentPage
                }
            }
    }

    DisposableEffect(reorderState) {
        reorderState.overflowItemsPerPage = DockTokens.PANEL_ITEMS_PER_PAGE
        reorderState.onBeforeSettle = { pageTurnJobRef.value?.join() }
        onDispose {
            pageTurnJobRef.value?.cancel()
            pageTurnJobRef.value = null
            reorderState.activeOverflowPage = 0
            reorderState.hitTestSuspended = false
            reorderState.onBeforeSettle = null
        }
    }

    // 仅以拖拽开关与页数为键，避免 currentPage 在滚动过半时变化把 animateScrollToPage 中途取消
    LaunchedEffect(reorderState.isDragging, pageCount) {
        if (!reorderState.isDragging || pageCount <= 1) return@LaunchedEffect
        var activeDir = 0
        var dwellStartNs = 0L
        var cooldownUntilNs = 0L

        while (reorderState.isDragging) {
            val triggerDir = withFrameNanos { frameNs ->
                if (!reorderState.isDragging) return@withFrameNanos 0
                if (pageTurnJobRef.value?.isActive == true || pagerState.isScrollInProgress || frameNs < cooldownUntilNs) {
                    activeDir = 0
                    dwellStartNs = 0L
                    return@withFrameNanos 0
                }
                val bounds = resolvePanelBounds() ?: run {
                    activeDir = 0
                    dwellStartNs = 0L
                    return@withFrameNanos 0
                }
                val dir = computeDragEdgeDirection(
                    pointer = reorderState.currentPointer,
                    panelBounds = bounds,
                    edgeWidthPx = edgeWidthPx,
                    topSlopPx = topSlopPx,
                    bottomSlopPx = bottomSlopPx,
                    currentPage = pagerState.currentPage,
                    pageCount = pageCount
                )
                if (dir == 0 || dir != activeDir) {
                    activeDir = dir
                    dwellStartNs = if (dir != 0) frameNs else 0L
                    return@withFrameNanos 0
                }
                if (frameNs - dwellStartNs >= DockTokens.EDGE_DWELL_DURATION_NS) {
                    activeDir = 0
                    dwellStartNs = 0L
                    return@withFrameNanos dir
                }
                0
            }

            if (triggerDir != 0) {
                val targetPage = (pagerState.currentPage + triggerDir).coerceIn(0, pageCount - 1)
                if (targetPage != pagerState.currentPage) {
                    val bounds = resolvePanelBounds()
                    val desiredRow = if (bounds != null && rowPitchPx > 0f) {
                        ((reorderState.currentPointer.y - bounds.top - verticalPaddingPx) / rowPitchPx)
                            .toInt()
                            .coerceIn(0, DockTokens.PANEL_ROWS_PER_PAGE - 1)
                    } else {
                        0
                    }
                    reorderState.moveDraggingToPage(
                        targetPage = targetPage,
                        desiredRow = desiredRow,
                        flipDirection = triggerDir
                    )
                    val previousJob = pageTurnJobRef.value
                    reorderState.hitTestSuspended = true
                    val newJob = scope.launch {
                        previousJob?.cancelAndJoin()
                        pagerState.animateScrollToPage(
                            page = targetPage,
                            animationSpec = tween(
                                durationMillis = DockTokens.EDGE_SCROLL_DURATION_MS,
                                easing = MotionTokens.M3EmphasizedEasing
                            )
                        )
                    }
                    pageTurnJobRef.value = newJob
                    try {
                        newJob.join()
                    } finally {
                        if (pageTurnJobRef.value === newJob) {
                            pageTurnJobRef.value = null
                        }
                        reorderState.hitTestSuspended = pagerState.isScrollInProgress
                        if (!pagerState.isScrollInProgress) {
                            reorderState.activeOverflowPage = pagerState.currentPage
                        }
                    }
                    withFrameNanos { finishNs ->
                        cooldownUntilNs = finishNs + DockTokens.EDGE_COOLDOWN_DURATION_NS
                    }
                }
            }
        }
    }

    DockSubPanelSurface(
        modifier = modifier,
        surfaceModifier = Modifier.onPlaced { panelCoordinatesRef.value = it }
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = DockTokens.PanelVerticalPadding)
        ) {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = pageCount,
                userScrollEnabled = !reorderState.isDragging && !reorderState.isSettling,
                contentPadding = PaddingValues(horizontal = DockTokens.PanelHorizontalPadding),
                pageSpacing = DockTokens.PanelPageSpacing,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(pagerHeight)
            ) { pageIndex ->
                val pageActions = pages.getOrElse(pageIndex) { emptyList() }
                val isPageActive = pageIndex == pagerState.currentPage
                Column(
                    verticalArrangement = Arrangement.spacedBy(DockTokens.PanelRowSpacing),
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight()
                ) {
                    pageActions.chunked(DockTokens.PANEL_COLUMNS).forEachIndexed { row, rowActions ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(DockTokens.PanelColSpacing),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            rowActions.forEachIndexed { col, action ->
                                val slotIndex = ReaderDockMath.PINNED_SLOT_COUNT +
                                    pageIndex * DockTokens.PANEL_ITEMS_PER_PAGE +
                                    row * DockTokens.PANEL_COLUMNS +
                                    col
                                val isTileActive = action.isItemActive() && action.enabled
                                ReorderSlot(
                                    state = reorderState,
                                    index = slotIndex,
                                    action = action.action,
                                    enabled = reorderEnabled,
                                    canStartDrag = isPageActive && !pagerState.isScrollInProgress,
                                    wellShape = if (isTileActive) PillShape else DockTokens.CardShape,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(DockTokens.CardHeight)
                                ) {
                                    ActionPanelCard(
                                        action = action,
                                        onClick = {
                                            if (!action.enabled || pagerState.isScrollInProgress) return@ActionPanelCard
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            if (action.dismissOnInvoke) {
                                                onDismissRequest()
                                            }
                                            action.invoke()
                                        }
                                    )
                                }
                            }
                            if (rowActions.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            if (pageCount > 1) {
                ActionPanelPageIndicator(
                    pageCount = pageCount,
                    currentPage = pagerState.currentPage,
                    onSelectPage = { page ->
                        scope.launch { pagerState.animateScrollToPage(page) }
                    }
                )
            }
        }
    }
}

@Composable
private fun ActionPanelPageIndicator(
    pageCount: Int,
    currentPage: Int,
    onSelectPage: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        repeat(pageCount) { index ->
            val isSelected = index == currentPage
            val width by animateDpAsState(
                targetValue = if (isSelected) 18.dp else 6.dp,
                animationSpec = MotionTokens.snappyToggle(),
                label = "more_actions_dot_width"
            )
            val color by animateColorAsState(
                targetValue = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.32f)
                },
                animationSpec = MotionTokens.smoothPlacement(),
                label = "more_actions_dot_color"
            )
            Box(
                modifier = Modifier
                    .height(6.dp)
                    .width(width)
                    .clip(CircleShape)
                    .background(color)
                    .clickable { onSelectPage(index) }
            )
        }
    }
}

private data class ActionTilePalette(
    val container: Color,
    val content: Color,
    val border: Color
)

private fun resolveActionTilePalette(
    colorScheme: ColorScheme,
    isActive: Boolean,
    enabled: Boolean
): ActionTilePalette {
    val isDark = colorScheme.isDark
    return when {
        !enabled -> ActionTilePalette(
            container = colorScheme.surfaceContainerHighest.copy(alpha = if (isDark) 0.28f else 0.45f),
            content = colorScheme.onSurface.copy(alpha = 0.38f),
            border = Color.Transparent
        )
        isActive -> ActionTilePalette(
            container = lerpColor(
                colorScheme.primaryContainer,
                colorScheme.surfaceContainerHigh,
                if (isDark) 0.18f else 0.12f
            ),
            content = colorScheme.onPrimaryContainer,
            border = colorScheme.primary.copy(alpha = if (isDark) 0.22f else 0.16f)
        )
        colorScheme.isPureDark -> ActionTilePalette(
            container = colorScheme.surfaceContainerHighest,
            content = colorScheme.onSurface,
            border = colorScheme.onSurface.copy(alpha = 0.05f)
        )
        isDark -> ActionTilePalette(
            container = lerpColor(colorScheme.surfaceContainerHigh, colorScheme.surfaceContainerHighest, 0.72f),
            content = colorScheme.onSurface,
            border = colorScheme.onSurface.copy(alpha = 0.04f)
        )
        else -> ActionTilePalette(
            container = lerpColor(colorScheme.surfaceContainerHighest, colorScheme.outlineVariant, 0.16f),
            content = colorScheme.onSurface,
            border = colorScheme.outlineVariant.copy(alpha = 0.18f)
        )
    }
}

@Composable
private fun ActionPanelCard(
    action: DockActionItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isActive = action.isItemActive() && action.enabled
    val targetPalette = resolveActionTilePalette(
        colorScheme = MaterialTheme.colorScheme,
        isActive = isActive,
        enabled = action.enabled
    )

    val containerColor by animateColorAsState(
        targetValue = targetPalette.container,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "action_tile_bg"
    )
    val contentColor by animateColorAsState(
        targetValue = targetPalette.content,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "action_tile_content"
    )
    val borderColor by animateColorAsState(
        targetValue = targetPalette.border,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "action_tile_border"
    )
    val cornerRadius by animateDpAsState(
        targetValue = if (isActive) DockTokens.CardActiveCorner else DockTokens.CardCorner,
        animationSpec = MotionTokens.snappyToggle(),
        label = "action_tile_corner"
    )
    val tileShape = RoundedCornerShape(cornerRadius.coerceAtLeast(0.dp))

    Surface(
        shape = tileShape,
        color = containerColor,
        border = if (borderColor.alpha > 0f) BorderStroke(DockTokens.CardBorderWidth, borderColor) else null,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxSize()
                .clickable(enabled = action.enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = DockTokens.CardHorizontalPadding)
        ) {
            AnimatedActionIcon(
                icon = action.displayIcon(),
                contentDescription = action.contentDescription,
                tint = contentColor,
                label = "action_panel_icon_anim_${action.action.name}"
            )

            Spacer(modifier = Modifier.width(DockTokens.CardIconLabelGap))

            AnimatedContent(
                targetState = action.label,
                transitionSpec = {
                    fadeIn(MotionTokens.smoothPlacement())
                        .togetherWith(fadeOut(MotionTokens.smoothPlacement()))
                },
                label = "action_panel_label_anim_${action.action.name}",
                modifier = Modifier.weight(1f, fill = false)
            ) { labelText ->
                Text(
                    text = labelText,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun DockActionButton(
    action: DockActionItem,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val isHighlighted = action.isItemActive() && action.enabled

    val iconColor by animateColorAsState(
        targetValue = when {
            !action.enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
            isHighlighted -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = MotionTokens.smoothPlacement(),
        label = "dock_action_icon_color"
    )

    val supportsIconMorph = when (action) {
        is DockActionItem.SheetLauncher -> false
        is DockActionItem.ToggleShortcut -> action.activeIcon != action.inactiveIcon
        is DockActionItem.PanelLauncher,
        is DockActionItem.CycleShortcut -> true
    }

    IconButton(
        enabled = action.enabled,
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            action.invoke()
        },
        modifier = modifier.size(DockTokens.ActionSlotSize)
    ) {
        if (supportsIconMorph) {
            AnimatedActionIcon(
                icon = action.displayIcon(),
                contentDescription = action.contentDescription,
                tint = iconColor,
                label = "dock_action_anim_${action.action.name}"
            )
        } else {
            Icon(
                imageVector = action.displayIcon(),
                contentDescription = action.contentDescription,
                tint = iconColor,
                modifier = Modifier.size(DockTokens.ActionIconSize)
            )
        }
    }
}

@Composable
private fun AnimatedActionIcon(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    label: String
) {
    AnimatedContent(
        targetState = icon,
        transitionSpec = {
            (fadeIn(MotionTokens.smoothPlacement()) + scaleIn(MotionTokens.smoothPlacement(), initialScale = 0.82f))
                .togetherWith(fadeOut(MotionTokens.smoothPlacement()) + scaleOut(MotionTokens.smoothPlacement(), targetScale = 0.82f))
        },
        label = label
    ) { iconVector ->
        Icon(
            imageVector = iconVector,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(DockTokens.ActionIconSize)
        )
    }
}

@Composable
private fun MoreActionButton(
    isOpen: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val iconColor by animateColorAsState(
        targetValue = if (isOpen) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = MotionTokens.smoothPlacement(),
        label = "more_action_icon_color"
    )

    IconButton(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        modifier = modifier.size(DockTokens.ActionSlotSize)
    ) {
        Icon(
            imageVector = Icons.Default.MoreHoriz,
            contentDescription = stringResource(R.string.reader_dock_more_actions),
            tint = iconColor,
            modifier = Modifier.size(DockTokens.ActionIconSize)
        )
    }
}

// endregion

// region 3. 跨区拖拽重排状态机与形变浮影

/**
 * 指尖跟随的形变浮影：面板磁贴（16dp 圆角宽卡 + 文字）与 Dock 圆钮之间按 [DockReorderState.morph]
 * 连续插值尺寸、圆角、图标位置与文字透明度；全部几何读取都在 layout / draw 阶段完成。
 */
@Composable
private fun MorphingGhost(
    state: DockReorderState,
    item: DockActionItem,
    modifier: Modifier = Modifier
) {
    val isActive = item.isItemActive() && item.enabled
    val palette = resolveActionTilePalette(
        colorScheme = MaterialTheme.colorScheme,
        isActive = isActive,
        enabled = item.enabled
    )
    val containerColor = palette.container
    val contentColor = palette.content

    fun Density.iconX(): Float {
        val centeredX = (state.ghostSize().width - DockTokens.ActionIconSize.toPx()) / 2f
        return lerp(DockTokens.CardHorizontalPadding.toPx(), centeredX, state.morph.value)
    }

    Box(
        modifier = modifier
            .offset {
                val center = state.ghostCenter()
                val size = state.ghostSize()
                IntOffset(
                    (center.x - size.width / 2f).roundToInt(),
                    (center.y - size.height / 2f).roundToInt()
                )
            }
            .layout { measurable, _ ->
                val size = state.ghostSize()
                val w = size.width.roundToInt()
                val h = size.height.roundToInt()
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout(w, h) { placeable.place(0, 0) }
            }
            .graphicsLayer {
                val l = state.lift.value
                val size = state.ghostSize()
                scaleX = 1f + 0.06f * l
                scaleY = 1f + 0.06f * l
                shadowElevation = 12.dp.toPx() * l
                val startCornerPx = if (isActive) size.height / 2f else DockTokens.CardCorner.toPx()
                shape = RoundedCornerShape(lerp(startCornerPx, size.height / 2f, state.morph.value))
                clip = true
            }
            .background(containerColor)
    ) {
        Icon(
            imageVector = item.displayIcon(),
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset(iconX().roundToInt(), 0) }
                .size(DockTokens.ActionIconSize)
        )
        Text(
            text = item.label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .offset {
                    val x = iconX() + DockTokens.ActionIconSize.toPx() + DockTokens.CardIconLabelGap.toPx()
                    IntOffset(x.roundToInt(), 0)
                }
                .graphicsLayer { alpha = (1f - state.morph.value * 2f).coerceIn(0f, 1f) }
        )
    }
}

internal sealed interface ReorderPhase {
    data object Idle : ReorderPhase
    data class Dragging(val action: ReaderDockAction) : ReorderPhase
    data class Settling(val action: ReaderDockAction) : ReorderPhase

    val isIdle: Boolean get() = this is Idle
    val isDragging: Boolean get() = this is Dragging
    val isSettling: Boolean get() = this is Settling
}

internal fun computeDragEdgeDirection(
    pointer: Offset,
    panelBounds: Rect,
    edgeWidthPx: Float,
    topSlopPx: Float,
    bottomSlopPx: Float,
    currentPage: Int,
    pageCount: Int
): Int {
    if (pageCount <= 1) return 0
    if (pointer.y < panelBounds.top - topSlopPx || pointer.y > panelBounds.bottom + bottomSlopPx) {
        return 0
    }
    return when {
        currentPage > 0 && pointer.x <= panelBounds.left + edgeWidthPx -> -1
        currentPage < pageCount - 1 && pointer.x >= panelBounds.right - edgeWidthPx -> 1
        else -> 0
    }
}

/**
 * Dock 常驻槽位与更多面板槽位的统一拖拽重排状态机。
 *
 * 两个区域共享一条一维序列：`[0, PINNED_SLOT_COUNT)` 为 Dock 槽位，其后为分页面板槽位。
 * 分页切换时通过 [beyondViewportPageCount] 保活各页槽位节点，并由 [activeOverflowPage]
 * 约束命中范围，仅在当前可见页与常驻 Dock 间做交换。
 */
@Stable
internal class DockReorderState internal constructor(
    initialOrder: List<ReaderDockAction>,
    private val scope: CoroutineScope
) {
    var order by mutableStateOf(initialOrder)
        private set

    var phase by mutableStateOf<ReorderPhase>(ReorderPhase.Idle)
        private set

    val draggingAction: ReaderDockAction?
        get() = when (val p = phase) {
            ReorderPhase.Idle -> null
            is ReorderPhase.Dragging -> p.action
            is ReorderPhase.Settling -> p.action
        }

    val isSettling: Boolean
        get() = phase is ReorderPhase.Settling

    val isDragging: Boolean
        get() = phase is ReorderPhase.Dragging

    internal val isSettlingJobActive: Boolean
        get() = settleJob?.isActive == true

    private var pointer by mutableStateOf(Offset.Zero)
    internal val currentPointer: Offset
        get() = pointer

    private val settleCenter = Animatable(Offset.Zero, Offset.VectorConverter)
    internal val morph = Animatable(0f)
    internal val lift = Animatable(0f)

    internal var root: LayoutCoordinates? = null
    internal var haptic: HapticFeedback? = null
    internal var onCommit: (List<ReaderDockAction>) -> Unit = {}

    internal var previousSlotOf: Map<ReaderDockAction, Int> = emptyMap()
        private set

    internal var activeOverflowPage by mutableIntStateOf(0)
    internal var overflowItemsPerPage: Int = DockTokens.PANEL_ITEMS_PER_PAGE
    internal var hitTestSuspended: Boolean = false
    internal var onBeforeSettle: (suspend () -> Unit)? = null

    private val slotCoordinates = HashMap<Int, LayoutCoordinates>()
    internal var boundsProvider: ((Int) -> Rect?)? = null

    private var draggingIndex = -1
    private var grabOffset = Offset.Zero
    private var grabSize = Size.Zero
    private var settleJob: Job? = null

    internal fun isPinnedSlot(index: Int): Boolean = index < ReaderDockMath.PINNED_SLOT_COUNT

    internal fun overflowPageOf(index: Int): Int? {
        if (isPinnedSlot(index)) return null
        val pageSize = overflowItemsPerPage.coerceAtLeast(1)
        return (index - ReaderDockMath.PINNED_SLOT_COUNT) / pageSize
    }

    internal fun isSameLayoutZone(from: Int, to: Int): Boolean {
        val fromPinned = isPinnedSlot(from)
        if (fromPinned != isPinnedSlot(to)) return false
        if (fromPinned) return true
        return overflowPageOf(from) == overflowPageOf(to)
    }

    internal fun isSlotInteractable(index: Int): Boolean {
        if (isPinnedSlot(index)) return true
        return overflowPageOf(index) == activeOverflowPage
    }

    private fun morphTargetOf(index: Int): Float = if (isPinnedSlot(index)) 1f else 0f

    internal fun registerSlot(index: Int, coordinates: LayoutCoordinates) {
        slotCoordinates[index] = coordinates
    }

    internal fun unregisterSlot(index: Int, coordinates: LayoutCoordinates) {
        if (slotCoordinates[index] === coordinates) {
            slotCoordinates.remove(index)
        }
    }

    internal fun boundsOf(index: Int): Rect? {
        boundsProvider?.invoke(index)?.let { return it }
        val r = root ?: return null
        val c = slotCoordinates[index] ?: return null
        if (!r.isAttached || !c.isAttached) return null
        return r.localBoundingBoxOf(c, clipBounds = false)
    }

    fun syncExternal(newOrder: List<ReaderDockAction>) {
        if (draggingAction != null && newOrder.toSet() == order.toSet()) return
        cancelOrFinishDrag()
        order = newOrder
    }

    fun cancelOrFinishDrag() {
        settleJob?.cancel()
        settleJob = null
        if (phase is ReorderPhase.Dragging) {
            onCommit(order)
        }
        phase = ReorderPhase.Idle
        draggingIndex = -1
        previousSlotOf = emptyMap()
        if (scope.isActive) {
            scope.launch {
                lift.snapTo(0f)
            }
        }
    }

    internal fun startDrag(index: Int, localOffset: Offset) {
        if (index !in order.indices) return
        val bounds = boundsOf(index) ?: return
        cancelOrFinishDrag()
        val action = order[index]
        draggingIndex = index
        phase = ReorderPhase.Dragging(action)
        previousSlotOf = emptyMap()
        grabSize = bounds.size
        pointer = bounds.topLeft + localOffset
        grabOffset = pointer - bounds.center
        scope.launch { morph.snapTo(morphTargetOf(index)) }
        scope.launch { lift.animateTo(1f, MotionTokens.BouncyInteractiveFloat) }
        haptic?.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    internal fun drag(delta: Offset) {
        if (draggingIndex < 0 || phase !is ReorderPhase.Dragging) return
        pointer += delta
        if (hitTestSuspended) return

        val currentBounds = boundsOf(draggingIndex)
        val currentCenter = currentBounds?.center ?: pointer
        val currentDistSq = (pointer.x - currentCenter.x) * (pointer.x - currentCenter.x) +
            (pointer.y - currentCenter.y) * (pointer.y - currentCenter.y)

        var bestTarget = -1
        var minTargetDistSq = Float.MAX_VALUE
        for (i in order.indices) {
            if (i == draggingIndex || !isSlotInteractable(i)) continue
            val b = boundsOf(i) ?: continue
            if (b.contains(pointer)) {
                val dx = pointer.x - b.center.x
                val dy = pointer.y - b.center.y
                val distSq = dx * dx + dy * dy
                if (distSq < minTargetDistSq) {
                    minTargetDistSq = distSq
                    bestTarget = i
                }
            }
        }
        if (bestTarget < 0 || minTargetDistSq >= currentDistSq) return
        val target = bestTarget

        previousSlotOf = order.withIndex().associate { (i, action) -> action to i }
        order = order.toMutableList().apply { add(target, removeAt(draggingIndex)) }
        val crossesZone = isPinnedSlot(target) != isPinnedSlot(draggingIndex)
        draggingIndex = target
        if (crossesZone) {
            scope.launch { morph.animateTo(morphTargetOf(target), MotionTokens.BouncyInteractiveFloat) }
        }
        haptic?.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    /**
     * 边缘自动翻页时，把当前被拖起项同步迁入目标页最贴近当前指针的入口槽位，
     * 保证松手或继续拖动时占位空槽与浮影始终位于同一可见页。
     */
    internal fun moveDraggingToPage(
        targetPage: Int,
        desiredRow: Int,
        flipDirection: Int
    ) {
        if (draggingIndex < 0 || phase !is ReorderPhase.Dragging) return
        val pageSize = overflowItemsPerPage.coerceAtLeast(1)
        val overflowStart = ReaderDockMath.PINNED_SLOT_COUNT
        if (order.size <= overflowStart) return

        val pageStart = overflowStart + targetPage * pageSize
        if (pageStart > order.lastIndex) return
        val pageEnd = (pageStart + pageSize - 1).coerceAtMost(order.lastIndex)
        val entryCol = if (flipDirection > 0) 0 else DockTokens.PANEL_COLUMNS - 1
        val clampedRow = desiredRow.coerceIn(0, DockTokens.PANEL_ROWS_PER_PAGE - 1)
        val targetSlot = (pageStart + clampedRow * DockTokens.PANEL_COLUMNS + entryCol)
            .coerceIn(pageStart, pageEnd)

        activeOverflowPage = targetPage
        if (targetSlot == draggingIndex) {
            haptic?.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            return
        }

        previousSlotOf = order.withIndex().associate { (i, action) -> action to i }
        order = order.toMutableList().apply { add(targetSlot, removeAt(draggingIndex)) }
        val wasPinned = isPinnedSlot(draggingIndex)
        draggingIndex = targetSlot
        if (wasPinned) {
            scope.launch { morph.animateTo(0f, MotionTokens.BouncyInteractiveFloat) }
        }
        haptic?.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    internal fun endDrag() {
        if (draggingIndex < 0 || phase !is ReorderPhase.Dragging) return
        val action = draggingAction ?: return
        val settledSlotIndex = draggingIndex
        val start = ghostCenter()
        draggingIndex = -1
        phase = ReorderPhase.Settling(action)
        onCommit(order)
        val job = scope.launch {
            settleCenter.snapTo(start)
            onBeforeSettle?.invoke()
            val target = boundsOf(settledSlotIndex)
            coroutineScope {
                if (target != null) launch { settleCenter.animateTo(target.center, MotionTokens.SmoothPlacementOffset) }
                launch { lift.animateTo(0f, MotionTokens.SmoothPlacementFloat) }
            }
            if (phase == ReorderPhase.Settling(action)) {
                phase = ReorderPhase.Idle
                previousSlotOf = emptyMap()
            }
            if (settleJob === coroutineContext[Job]) {
                settleJob = null
            }
        }
        if (job.isActive) {
            settleJob = job
        }
    }

    internal fun ghostSize(): Size {
        val dockSize = boundsOf(0)?.size ?: grabSize
        val cardSize = boundsOf(ReaderDockMath.PINNED_SLOT_COUNT)?.size ?: grabSize
        return androidx.compose.ui.geometry.lerp(cardSize, dockSize, morph.value)
    }

    internal fun ghostCenter(): Offset {
        if (phase is ReorderPhase.Settling) return settleCenter.value
        val size = ghostSize()
        val sx = if (grabSize.width > 0f) size.width / grabSize.width else 1f
        val sy = if (grabSize.height > 0f) size.height / grabSize.height else 1f
        return pointer - Offset(grabOffset.x * sx, grabOffset.y * sy)
    }
}

@Composable
internal fun rememberDockReorderState(initialOrder: List<ReaderDockAction>): DockReorderState {
    val scope = rememberCoroutineScope()
    return remember { DockReorderState(initialOrder, scope) }
}

/**
 * 可重排槽位：固定占据布局空间，被拖起的动作在原位留下凹槽虚影，
 * 被挤开的动作同区内做 FLIP 平移让位，跨区则原地弹性浮现。
 */
@Composable
private fun ReorderSlot(
    state: DockReorderState,
    index: Int,
    action: ReaderDockAction,
    enabled: Boolean,
    wellShape: Shape,
    modifier: Modifier = Modifier,
    canStartDrag: Boolean = true,
    content: @Composable () -> Unit
) {
    val isPlaceholder = state.draggingAction == action
    val shift = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val appear = remember { Animatable(1f) }

    LaunchedEffect(action, index) {
        if (state.draggingAction == action) {
            shift.snapTo(Offset.Zero)
            return@LaunchedEffect
        }
        val from = state.previousSlotOf[action]
        if (from == null || from == index) {
            shift.snapTo(Offset.Zero)
            return@LaunchedEffect
        }
        val fromBounds = state.boundsOf(from)
        val toBounds = state.boundsOf(index)
        if (fromBounds != null && toBounds != null && state.isSameLayoutZone(from, index)) {
            try {
                shift.snapTo(fromBounds.center - toBounds.center)
                shift.animateTo(Offset.Zero, MotionTokens.SmoothPlacementOffset)
            } finally {
                shift.snapTo(Offset.Zero)
            }
        } else {
            shift.snapTo(Offset.Zero)
            appear.snapTo(0f)
            appear.animateTo(1f, MotionTokens.BouncyInteractiveFloat)
        }
    }

    val wellModifier = if (isPlaceholder) {
        Modifier
            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.08f), wellShape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), wellShape)
    } else {
        Modifier
    }

    val currentSlotIndex by rememberUpdatedState(index)
    val latestCanStartDrag by rememberUpdatedState(canStartDrag)
    val placedCoordsRef = remember { MutableRef<LayoutCoordinates?>(null) }

    DisposableEffect(state, index) {
        onDispose {
            placedCoordsRef.value?.let { state.unregisterSlot(index, it) }
            placedCoordsRef.value = null
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        propagateMinConstraints = true,
        modifier = modifier
            .onPlaced {
                placedCoordsRef.value = it
                state.registerSlot(index, it)
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectDragGesturesAfterLongPress(
                    onDragStart = { offset ->
                        if (latestCanStartDrag) {
                            state.startDrag(currentSlotIndex, offset)
                        }
                    },
                    onDrag = { change, delta ->
                        change.consume()
                        state.drag(delta)
                    },
                    onDragEnd = state::endDrag,
                    onDragCancel = state::cancelOrFinishDrag
                )
            }
            .then(wellModifier)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            propagateMinConstraints = true,
            modifier = Modifier.graphicsLayer {
                val a = appear.value
                alpha = if (isPlaceholder) 0f else a
                translationX = shift.value.x
                translationY = shift.value.y
                scaleX = 0.82f + 0.18f * a
                scaleY = 0.82f + 0.18f * a
            }
        ) {
            content()
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ReaderDockPreview() {
    AperireTheme {
        ReaderDock(
            visible = true,
            currentChapterTitle = "第一章 初始之地",
            currentProgressPercent = 0.42f,
            chapters = listOf(
                Chapter(bookId = 1, index = 0, title = "序章"),
                Chapter(bookId = 1, index = 1, title = "第一章 初始之地"),
                Chapter(bookId = 1, index = 2, title = "第二章 异界之风")
            ),
            chapterBreakpoints = floatArrayOf(0f, 0.3f, 0.7f),
            visibleDividers = listOf(0.3f, 0.7f),
            canPrevChapter = true,
            canNextChapter = true,
            onProgressChange = {},
            actions = listOf(
                DockActionItem.SheetLauncher(
                    action = ReaderDockAction.Toc,
                    icon = Icons.Default.Menu,
                    contentDescription = stringResource(R.string.reader_drawer_tab_toc),
                    onClick = {}
                )
            )
        )
    }
}

// endregion
