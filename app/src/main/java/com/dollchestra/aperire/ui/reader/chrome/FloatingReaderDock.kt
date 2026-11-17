package com.dollchestra.aperire.ui.reader.chrome

import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.MagneticDetentResult
import com.dollchestra.aperire.domain.reader.ReaderDockAction
import com.dollchestra.aperire.domain.reader.ReaderDockMath
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import com.dollchestra.aperire.ui.designsystem.kit.DockMetrics
import com.dollchestra.aperire.ui.designsystem.kit.FloatingDockSurface
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal const val PROGRESS_CONVERGENCE_TOLERANCE = 0.025f
internal val PENDING_SEEK_WATCHDOG = 1200.milliseconds

/**
 * 悬浮阅读控制坞动作项密封模型。
 *
 * 定义底部工具坞支持的各类轻量交互能力，支持声明式装配。
 */
sealed interface DockActionItem {
    val action: ReaderDockAction
    val contentDescription: String
    val label: String
    val dismissOnInvoke: Boolean get() = this is SheetLauncher

    data class SheetLauncher(
        override val action: ReaderDockAction,
        val icon: ImageVector,
        override val contentDescription: String,
        override val label: String = contentDescription,
        val isSheetOpen: Boolean = false,
        val onClick: () -> Unit
    ) : DockActionItem

    data class ToggleShortcut(
        override val action: ReaderDockAction,
        val inactiveIcon: ImageVector,
        val activeIcon: ImageVector = inactiveIcon,
        override val contentDescription: String,
        override val label: String = contentDescription,
        val isActive: Boolean,
        val onToggle: () -> Unit
    ) : DockActionItem

    data class CycleShortcut(
        override val action: ReaderDockAction,
        val icon: ImageVector,
        override val contentDescription: String,
        override val label: String,
        val isHighlighted: Boolean = false,
        val onCycle: () -> Unit
    ) : DockActionItem
}

internal fun DockActionItem.displayIcon(): ImageVector = when (this) {
    is DockActionItem.SheetLauncher -> icon
    is DockActionItem.ToggleShortcut -> if (isActive) activeIcon else inactiveIcon
    is DockActionItem.CycleShortcut -> icon
}

internal fun DockActionItem.isItemActive(): Boolean = when (this) {
    is DockActionItem.SheetLauncher -> isSheetOpen
    is DockActionItem.ToggleShortcut -> isActive
    is DockActionItem.CycleShortcut -> isHighlighted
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

    Surface(
        shape = ExpressiveShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 14.dp)
        ) {
            overflowActions.chunked(2).forEachIndexed { row, rowActions ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    rowActions.forEachIndexed { col, action ->
                        ReorderSlot(
                            state = reorderState,
                            index = ReaderDockMath.PINNED_SLOT_COUNT + row * 2 + col,
                            action = action.action,
                            enabled = reorderEnabled,
                            wellShape = ReorderTokens.CardShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(ReorderTokens.CardHeight)
                        ) {
                            ActionPanelCard(
                                action = action,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (action.dismissOnInvoke) {
                                        onDismissRequest()
                                    }
                                    when (action) {
                                        is DockActionItem.SheetLauncher -> action.onClick()
                                        is DockActionItem.ToggleShortcut -> action.onToggle()
                                        is DockActionItem.CycleShortcut -> action.onCycle()
                                    }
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
}

@Composable
private fun ActionPanelCard(
    action: DockActionItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isActive = action.isItemActive()

    val containerColor = if (isActive) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f)
    }

    val contentColor = if (isActive) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Surface(
        shape = ReorderTokens.CardShape,
        color = containerColor,
        modifier = modifier
            .clip(ReorderTokens.CardShape)
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ReorderTokens.CardHorizontalPadding)
        ) {
            AnimatedContent(
                targetState = action.displayIcon(),
                transitionSpec = {
                    (fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) + scaleIn(initialScale = 0.82f))
                        .togetherWith(fadeOut(spring(stiffness = Spring.StiffnessMediumLow)) + scaleOut(targetScale = 0.82f))
                },
                label = "action_panel_icon_anim_${action.action.name}"
            ) { iconVector ->
                Icon(
                    imageVector = iconVector,
                    contentDescription = action.contentDescription,
                    tint = contentColor,
                    modifier = Modifier.size(ReorderTokens.IconSize)
                )
            }

            Spacer(modifier = Modifier.width(ReorderTokens.CardIconLabelGap))

            AnimatedContent(
                targetState = action.label,
                transitionSpec = {
                    fadeIn(spring(stiffness = Spring.StiffnessMediumLow))
                        .togetherWith(fadeOut(spring(stiffness = Spring.StiffnessMediumLow)))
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

internal data class ExternalSeekSnapshot(
    val chapterTitle: String,
    val progressPercent: Float
)

internal data class SliderDragStepResult(
    val nextState: SliderSeekState.Dragging,
    val shouldTriggerSnapHaptic: Boolean
)

internal data class SliderFinishResult(
    val nextState: SliderSeekState,
    val committedProgress: Float?
)

internal sealed interface SliderSeekState {
    data object Idle : SliderSeekState

    data class Dragging(
        val progress: Float,
        val activeDetent: MagneticDetentResult?,
        val lastSnappedIndex: Int?
    ) : SliderSeekState

    data class PendingSeek(
        val targetProgress: Float,
        val generation: Long
    ) : SliderSeekState

    fun displayProgress(currentProgressPercent: Float): Float = when (this) {
        Idle -> currentProgressPercent
        is Dragging -> progress
        is PendingSeek -> targetProgress
    }
}

internal fun reduceSliderDrag(
    currentState: SliderSeekState,
    rawProgress: Float,
    breakpoints: FloatArray,
    chapterCount: Int
): SliderDragStepResult {
    val clamped = if (rawProgress.isFinite()) rawProgress.coerceIn(0f, 1f) else 0f
    val detent = ReaderSeekMath.calculateMagneticDetent(
        rawProgress = clamped,
        breakpoints = breakpoints,
        chapterCount = chapterCount
    )
    val previousSnappedIndex = (currentState as? SliderSeekState.Dragging)?.lastSnappedIndex
    val shouldTriggerSnapHaptic = detent.isDetented &&
        detent.nearestChapterIndex != null &&
        detent.nearestChapterIndex != previousSnappedIndex
    val nextSnappedIndex = when {
        detent.isDetented && detent.nearestChapterIndex != null -> detent.nearestChapterIndex
        !detent.isDetented -> null
        else -> previousSnappedIndex
    }
    return SliderDragStepResult(
        nextState = SliderSeekState.Dragging(
            progress = detent.magneticProgress,
            activeDetent = detent,
            lastSnappedIndex = nextSnappedIndex
        ),
        shouldTriggerSnapHaptic = shouldTriggerSnapHaptic
    )
}

internal fun finishSliderDrag(
    currentState: SliderSeekState,
    nextGeneration: Long
): SliderFinishResult {
    if (currentState !is SliderSeekState.Dragging) {
        return SliderFinishResult(nextState = currentState, committedProgress = null)
    }
    val finalProgress = currentState.activeDetent
        ?.takeIf { it.isDetented && it.nearestBreakpoint != null }
        ?.nearestBreakpoint
        ?: currentState.progress
    return SliderFinishResult(
        nextState = SliderSeekState.PendingSeek(
            targetProgress = finalProgress,
            generation = nextGeneration
        ),
        committedProgress = finalProgress
    )
}

internal fun resolveSeekConvergence(
    state: SliderSeekState,
    previousExternal: ExternalSeekSnapshot,
    currentExternal: ExternalSeekSnapshot
): SliderSeekState {
    if (state !is SliderSeekState.PendingSeek) return state
    val isConverged = abs(currentExternal.progressPercent - state.targetProgress) <= PROGRESS_CONVERGENCE_TOLERANCE
    if (isConverged) return SliderSeekState.Idle

    val hasExternalChapterChanged = currentExternal.chapterTitle != previousExternal.chapterTitle
    val hasExternalProgressChanged = abs(currentExternal.progressPercent - previousExternal.progressPercent) > PROGRESS_CONVERGENCE_TOLERANCE
    return if (hasExternalChapterChanged || hasExternalProgressChanged) {
        SliderSeekState.Idle
    } else {
        state
    }
}

internal fun expirePendingSeek(
    state: SliderSeekState,
    expiredGeneration: Long
): SliderSeekState = if (state is SliderSeekState.PendingSeek && state.generation == expiredGeneration) {
    SliderSeekState.Idle
} else {
    state
}

@Stable
internal class SliderSeekController(
    initialExternal: ExternalSeekSnapshot
) {
    var state by mutableStateOf<SliderSeekState>(SliderSeekState.Idle)
        private set

    private var generation: Long = 0L
    // PendingSeek 期间保持发车前基线冻结，避免多帧微小步进漂移逃逸外部变更判定。
    private var baselineExternal: ExternalSeekSnapshot = initialExternal

    fun onDragValueChange(
        rawProgress: Float,
        breakpoints: FloatArray,
        chapterCount: Int,
        isPanelVisible: Boolean
    ): Boolean {
        if (!isPanelVisible) {
            state = SliderSeekState.Idle
            return false
        }
        val step = reduceSliderDrag(
            currentState = state,
            rawProgress = rawProgress,
            breakpoints = breakpoints,
            chapterCount = chapterCount
        )
        state = step.nextState
        return step.shouldTriggerSnapHaptic
    }

    fun onDragFinished(isPanelVisible: Boolean): Float? {
        if (!isPanelVisible) {
            state = SliderSeekState.Idle
            return null
        }
        val result = finishSliderDrag(
            currentState = state,
            nextGeneration = generation + 1L
        )
        if (result.committedProgress != null) {
            generation += 1L
            state = result.nextState
        }
        return result.committedProgress
    }

    fun syncExternal(currentExternal: ExternalSeekSnapshot) {
        val resolved = resolveSeekConvergence(
            state = state,
            previousExternal = baselineExternal,
            currentExternal = currentExternal
        )
        if (resolved !is SliderSeekState.PendingSeek) {
            baselineExternal = currentExternal
        }
        if (resolved != state) {
            state = resolved
        }
    }

    fun onVisibilityChanged(isPanelVisible: Boolean) {
        if (!isPanelVisible) {
            state = SliderSeekState.Idle
        }
    }

    fun resetToIdle() {
        state = SliderSeekState.Idle
    }

    fun onChapterStep() {
        resetToIdle()
    }

    fun onWatchdogTimeout(expiredGeneration: Long) {
        state = expirePendingSeek(state, expiredGeneration)
    }
}

/**
 * 阅读进度与章节导航面板，集成章节标题标尺岛、磁吸断点进度滑轨与翻章控制。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderProgressPanel(
    isVisible: Boolean,
    currentChapterTitle: String,
    currentProgressPercent: Float,
    chapters: List<Chapter>,
    chapterBreakpoints: FloatArray,
    visibleDividers: List<Float>,
    canPrevChapter: Boolean,
    canNextChapter: Boolean,
    onProgressChange: (Float) -> Unit,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val currentExternalSnapshot = ExternalSeekSnapshot(currentChapterTitle, currentProgressPercent)
    val seekController = remember { SliderSeekController(currentExternalSnapshot) }
    val latestIsVisible by rememberUpdatedState(isVisible)

    LaunchedEffect(isVisible) {
        seekController.onVisibilityChanged(isVisible)
    }

    DisposableEffect(seekController) {
        onDispose {
            seekController.resetToIdle()
        }
    }

    LaunchedEffect(seekController.state, currentExternalSnapshot) {
        seekController.syncExternal(currentExternalSnapshot)
    }

    val pendingGeneration = (seekController.state as? SliderSeekState.PendingSeek)?.generation
    LaunchedEffect(pendingGeneration) {
        if (pendingGeneration != null) {
            delay(PENDING_SEEK_WATCHDOG)
            seekController.onWatchdogTimeout(pendingGeneration)
        }
    }

    val seekState = seekController.state
    val isDragging = seekState is SliderSeekState.Dragging
    val activeDetent = (seekState as? SliderSeekState.Dragging)?.activeDetent
    val displayProgress = seekState.displayProgress(currentProgressPercent)

    val activeChapterIndex = remember(displayProgress, isDragging, activeDetent, chapters, chapterBreakpoints) {
        val snappedIdx = if (isDragging && activeDetent?.isDetented == true) {
            activeDetent.nearestChapterIndex
        } else {
            null
        }
        if (snappedIdx != null && snappedIdx in chapters.indices) {
            snappedIdx
        } else if (chapters.isNotEmpty() && chapterBreakpoints.isNotEmpty()) {
            ReaderSeekMath.findChapterIndex(displayProgress, chapterBreakpoints, chapters.size)
        } else {
            0
        }
    }

    val prevChapter = remember(activeChapterIndex, chapters) {
        chapters.getOrNull(activeChapterIndex - 1)
    }
    val nextChapter = remember(activeChapterIndex, chapters) {
        chapters.getOrNull(activeChapterIndex + 1)
    }

    val activeDividers = remember(displayProgress, visibleDividers, chapterBreakpoints, chapters.size, isDragging) {
        ReaderSeekMath.resolveActiveDividers(
            currentProgress = displayProgress,
            staticDividers = visibleDividers,
            breakpoints = chapterBreakpoints,
            chapterCount = chapters.size,
            isDragging = isDragging
        )
    }

    val activeSeekDividers = remember(activeDividers, chapterBreakpoints) {
        ReaderSeekMath.buildSeekDividers(activeDividers, chapterBreakpoints)
    }

    val infoIslandBgColor by animateColorAsState(
        targetValue = if (isDragging) {
            MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.96f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f)
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "info_island_bg"
    )

    val infoIslandTextColor by animateColorAsState(
        targetValue = if (isDragging) {
            MaterialTheme.colorScheme.inverseOnSurface
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "info_island_text"
    )

    val infoIslandPercentColor by animateColorAsState(
        targetValue = if (isDragging) {
            MaterialTheme.colorScheme.inversePrimary
        } else {
            MaterialTheme.colorScheme.primary
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "info_island_percent"
    )

    val infoIslandScale by animateFloatAsState(
        targetValue = if (isDragging) 1.05f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "info_island_scale"
    )

    val tapeTransitionSpec: androidx.compose.animation.AnimatedContentTransitionScope<Int>.() -> androidx.compose.animation.ContentTransform = {
        if (targetState > initialState) {
            (slideInHorizontally(
                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                initialOffsetX = { (it * 0.45f).toInt() }
            ) + fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)))
            .togetherWith(
                slideOutHorizontally(
                    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                    targetOffsetX = { -(it * 0.45f).toInt() }
                ) + fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
            )
        } else {
            (slideInHorizontally(
                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                initialOffsetX = { -(it * 0.45f).toInt() }
            ) + fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)))
            .togetherWith(
                slideOutHorizontally(
                    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                    targetOffsetX = { (it * 0.45f).toInt() }
                ) + fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
            )
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxWidth()
    ) {
        Surface(
            shape = PillShape,
            color = infoIslandBgColor,
            shadowElevation = if (isDragging) 8.dp else 3.dp,
            modifier = Modifier
                .graphicsLayer {
                    scaleX = infoIslandScale
                    scaleY = infoIslandScale
                }
                .padding(bottom = 8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(
                    horizontal = if (isDragging) 8.dp else 14.dp,
                    vertical = if (isDragging) 4.dp else 6.dp
                )
            ) {
                AnimatedVisibility(
                    visible = isDragging && (prevChapter != null),
                    enter = fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) + expandHorizontally(),
                    exit = fadeOut(spring(stiffness = Spring.StiffnessMedium)) + shrinkHorizontally(),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    AnimatedContent(
                        targetState = activeChapterIndex - 1,
                        transitionSpec = tapeTransitionSpec,
                        label = "prev_chapter_title_anim"
                    ) { prevIdx ->
                        val ch = chapters.getOrNull(prevIdx)
                        if (ch != null) {
                            Surface(
                                shape = PillShape,
                                color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.12f),
                                modifier = Modifier.padding(end = 4.dp)
                            ) {
                                Text(
                                    text = ch.title,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = infoIslandTextColor.copy(alpha = 0.65f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = PillShape,
                    color = if (isDragging) MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.16f) else Color.Transparent,
                    modifier = Modifier.padding(horizontal = 2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(
                            horizontal = if (isDragging) 10.dp else 0.dp,
                            vertical = if (isDragging) 4.dp else 0.dp
                        )
                    ) {
                        AnimatedContent(
                            targetState = activeChapterIndex,
                            transitionSpec = tapeTransitionSpec,
                            label = "center_chapter_title_anim",
                            modifier = Modifier.weight(1f, fill = false)
                        ) { curIdx ->
                            val curCh = chapters.getOrNull(curIdx)
                            val title = curCh?.title ?: currentChapterTitle
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isDragging) FontWeight.Bold else FontWeight.Normal,
                                color = infoIslandTextColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${(displayProgress * 100f).roundToInt().coerceIn(0, 100)}%",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = infoIslandPercentColor
                        )
                    }
                }

                AnimatedVisibility(
                    visible = isDragging && (nextChapter != null),
                    enter = fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) + expandHorizontally(),
                    exit = fadeOut(spring(stiffness = Spring.StiffnessMedium)) + shrinkHorizontally(),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    AnimatedContent(
                        targetState = activeChapterIndex + 1,
                        transitionSpec = tapeTransitionSpec,
                        label = "next_chapter_title_anim"
                    ) { nextIdx ->
                        val ch = chapters.getOrNull(nextIdx)
                        if (ch != null) {
                            Surface(
                                shape = PillShape,
                                color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.12f),
                                modifier = Modifier.padding(start = 4.dp)
                            ) {
                                Text(
                                    text = ch.title,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = infoIslandTextColor.copy(alpha = 0.65f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Start,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .padding(bottom = 10.dp)
        ) {
            Surface(
                onClick = {
                    if (canPrevChapter) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        seekController.onChapterStep()
                        onPrevChapter()
                    }
                },
                enabled = canPrevChapter,
                shape = CircleShape,
                color = if (canPrevChapter) {
                    MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.95f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.50f)
                },
                tonalElevation = if (canPrevChapter) 4.dp else 0.dp,
                shadowElevation = if (canPrevChapter) 6.dp else 0.dp,
                modifier = Modifier.size(40.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.reader_prev_chapter),
                        tint = if (canPrevChapter) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                        },
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Surface(
                shape = PillShape,
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.95f),
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
                modifier = Modifier.weight(1f)
            ) {
                Slider(
                    value = displayProgress.coerceIn(0f, 1f),
                    onValueChange = { newVal ->
                        val shouldHaptic = seekController.onDragValueChange(
                            rawProgress = newVal,
                            breakpoints = chapterBreakpoints,
                            chapterCount = chapters.size,
                            isPanelVisible = latestIsVisible
                        )
                        if (shouldHaptic) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    },
                    onValueChangeFinished = {
                        val finalProgress = seekController.onDragFinished(isPanelVisible = latestIsVisible)
                        if (finalProgress != null) {
                            onProgressChange(finalProgress)
                        }
                    },
                    track = { sliderState ->
                        val baseDividerColor = MaterialTheme.colorScheme.onSurfaceVariant
                        val focusedDividerColor = MaterialTheme.colorScheme.primary

                        SliderDefaults.Track(
                            sliderState = sliderState,
                            modifier = Modifier.drawWithContent {
                                drawContent()
                                if (activeSeekDividers.isNotEmpty()) {
                                    val trackWidth = size.width
                                    val trackHeight = size.height
                                    val baseDividerWidthPx = 1.5.dp.toPx()
                                    val baseCornerRadiusPx = 1.5.dp.toPx()
                                    val baseDividerHeightPx = (trackHeight * 1.4f).coerceAtLeast(8.dp.toPx())

                                    for (divider in activeSeekDividers) {
                                        val metrics = ReaderSeekMath.calculateDividerMetrics(
                                            divider = divider,
                                            thumbPercent = displayProgress
                                        )

                                        val dividerWidth = baseDividerWidthPx * metrics.widthMultiplier
                                        val dividerHeight = baseDividerHeightPx * metrics.heightMultiplier
                                        val x = trackWidth * divider.percent
                                        val topY = (trackHeight - dividerHeight) / 2f

                                        val color = lerp(baseDividerColor, focusedDividerColor, if (metrics.isFocused) 1f else 0f)
                                            .copy(alpha = metrics.alphaMultiplier)

                                        drawRoundRect(
                                            color = color,
                                            topLeft = Offset(x - dividerWidth / 2f, topY),
                                            size = Size(dividerWidth, dividerHeight),
                                            cornerRadius = CornerRadius(baseCornerRadiusPx * metrics.cornerRadiusFactor)
                                        )
                                    }
                                }
                            }
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                )
            }

            Surface(
                onClick = {
                    if (canNextChapter) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        seekController.onChapterStep()
                        onNextChapter()
                    }
                },
                enabled = canNextChapter,
                shape = CircleShape,
                color = if (canNextChapter) {
                    MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.95f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.50f)
                },
                tonalElevation = if (canNextChapter) 4.dp else 0.dp,
                shadowElevation = if (canNextChapter) 6.dp else 0.dp,
                modifier = Modifier.size(40.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = stringResource(R.string.reader_next_chapter),
                        tint = if (canNextChapter) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                        },
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

/**
 * 阅读器底部多功能悬浮控制坞。
 *
 * 统筹进度面板与更多操作面板的同位叠放过渡，承载常驻动作槽位、长按跨区重排与形变浮影。
 */
@Composable
fun FloatingReaderDock(
    visible: Boolean,
    currentChapterTitle: String,
    currentProgressPercent: Float = 0f,
    chapters: List<Chapter> = emptyList(),
    chapterBreakpoints: FloatArray = FloatArray(0),
    visibleDividers: List<Float> = emptyList(),
    canPrevChapter: Boolean = false,
    canNextChapter: Boolean = false,
    onProgressChange: (Float) -> Unit,
    onPrevChapter: () -> Unit = {},
    onNextChapter: () -> Unit = {},
    actions: List<DockActionItem> = emptyList(),
    isMoreActionsOpen: Boolean = false,
    onToggleMoreActions: () -> Unit = {},
    onReorderActions: (List<ReaderDockAction>) -> Unit = {},
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
            initialOffsetY = { it }
        ) + fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        exit = slideOutVertically(
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
            targetOffsetY = { it }
        ) + fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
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
        LaunchedEffect(isMoreActionsOpen) {
            if (!isMoreActionsOpen) reorderState.cancelOrFinishDrag()
        }
        DisposableEffect(reorderState) {
            onDispose {
                reorderState.cancelOrFinishDrag()
            }
        }

        val orderedActions = reorderState.order.mapNotNull(itemsByAction::get)
        val hasOverflow = orderedActions.size > ReaderDockMath.PINNED_SLOT_COUNT
        val pinnedActions = orderedActions.take(ReaderDockMath.PINNED_SLOT_COUNT)
        val overflowActions = orderedActions.drop(ReaderDockMath.PINNED_SLOT_COUNT)
        val isOverflowActive = overflowActions.any { it.isItemActive() }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .displayCutoutPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = DockMetrics.BottomMargin)
                .onPlaced { reorderState.root = it },
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.BottomCenter,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !(hasOverflow && isMoreActionsOpen),
                        enter = fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) + scaleIn(
                            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                            initialScale = 0.94f,
                            transformOrigin = TransformOrigin(0.5f, 1f)
                        ),
                        exit = fadeOut(spring(stiffness = Spring.StiffnessMedium)) + scaleOut(
                            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
                            targetScale = 0.94f,
                            transformOrigin = TransformOrigin(0.5f, 1f)
                        )
                    ) {
                        ReaderProgressPanel(
                            isVisible = !(hasOverflow && isMoreActionsOpen),
                            currentChapterTitle = currentChapterTitle,
                            currentProgressPercent = currentProgressPercent,
                            chapters = chapters,
                            chapterBreakpoints = chapterBreakpoints,
                            visibleDividers = visibleDividers,
                            canPrevChapter = canPrevChapter,
                            canNextChapter = canNextChapter,
                            onProgressChange = onProgressChange,
                            onPrevChapter = onPrevChapter,
                            onNextChapter = onNextChapter
                        )
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = hasOverflow && isMoreActionsOpen,
                        enter = fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) + scaleIn(
                            animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
                            initialScale = 0.86f,
                            transformOrigin = TransformOrigin(0.5f, 1f)
                        ),
                        exit = fadeOut(spring(stiffness = Spring.StiffnessMedium)) + scaleOut(
                            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
                            targetScale = 0.9f,
                            transformOrigin = TransformOrigin(0.5f, 1f)
                        )
                    ) {
                        ActionPanelSection(
                            overflowActions = overflowActions,
                            reorderState = reorderState,
                            reorderEnabled = hasOverflow && isMoreActionsOpen,
                            onDismissRequest = onToggleMoreActions,
                            modifier = Modifier
                                .widthIn(max = 480.dp)
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                        )
                    }
                }

                if (orderedActions.isNotEmpty()) {
                    FloatingDockSurface(
                        modifier = Modifier
                            .widthIn(max = 480.dp)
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
                                    enabled = hasOverflow && isMoreActionsOpen,
                                    wellShape = CircleShape,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    DockActionButton(action = action)
                                }
                            }

                            if (hasOverflow) {
                                MoreActionButton(
                                    isOpen = isMoreActionsOpen,
                                    hasActiveItem = isOverflowActive,
                                    onClick = onToggleMoreActions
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

/**
 * 悬浮工具坞单个功能动作按钮组件。
 */
@Composable
fun DockActionButton(
    action: DockActionItem,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val isHighlighted = when (action) {
        is DockActionItem.SheetLauncher -> action.isSheetOpen
        is DockActionItem.ToggleShortcut -> action.isActive
        is DockActionItem.CycleShortcut -> action.isHighlighted
    }

    val iconColor by animateColorAsState(
        targetValue = if (isHighlighted) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "dock_action_icon_color"
    )

    IconButton(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            when (action) {
                is DockActionItem.SheetLauncher -> action.onClick()
                is DockActionItem.ToggleShortcut -> action.onToggle()
                is DockActionItem.CycleShortcut -> action.onCycle()
            }
        },
        modifier = modifier.size(48.dp)
    ) {
        when (action) {
            is DockActionItem.SheetLauncher -> {
                Icon(
                    imageVector = action.icon,
                    contentDescription = action.contentDescription,
                    tint = iconColor,
                    modifier = Modifier.size(24.dp)
                )
            }
            is DockActionItem.ToggleShortcut -> {
                if (action.activeIcon == action.inactiveIcon) {
                    Icon(
                        imageVector = action.activeIcon,
                        contentDescription = action.contentDescription,
                        tint = iconColor,
                        modifier = Modifier.size(24.dp)
                    )
                } else {
                    AnimatedContent(
                        targetState = action.isActive,
                        transitionSpec = {
                            (fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) + scaleIn(initialScale = 0.82f))
                                .togetherWith(fadeOut(spring(stiffness = Spring.StiffnessMediumLow)) + scaleOut(targetScale = 0.82f))
                        },
                        label = "dock_toggle_anim_${action.action.name}"
                    ) { active ->
                        Icon(
                            imageVector = if (active) action.activeIcon else action.inactiveIcon,
                            contentDescription = action.contentDescription,
                            tint = iconColor,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
            is DockActionItem.CycleShortcut -> {
                AnimatedContent(
                    targetState = action.icon,
                    transitionSpec = {
                        (fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) + scaleIn(initialScale = 0.82f))
                            .togetherWith(fadeOut(spring(stiffness = Spring.StiffnessMediumLow)) + scaleOut(targetScale = 0.82f))
                    },
                    label = "dock_cycle_anim_${action.action.name}"
                ) { iconVector ->
                    Icon(
                        imageVector = iconVector,
                        contentDescription = action.contentDescription,
                        tint = iconColor,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MoreActionButton(
    isOpen: Boolean,
    hasActiveItem: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val iconColor by animateColorAsState(
        targetValue = if (isOpen || hasActiveItem) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "more_action_icon_color"
    )

    IconButton(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        modifier = modifier.size(48.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Default.MoreHoriz,
                contentDescription = stringResource(R.string.reader_dock_more_actions),
                tint = iconColor,
                modifier = Modifier.size(24.dp)
            )
            if (hasActiveItem && !isOpen) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 4.dp, end = 4.dp)
                        .size(6.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                )
            }
        }
    }
}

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
    val isActive = item.isItemActive()
    val containerColor = if (isActive) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val contentColor = if (isActive) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    fun Density.iconX(): Float {
        val centeredX = (state.ghostSize().width - ReorderTokens.IconSize.toPx()) / 2f
        return lerp(ReorderTokens.CardHorizontalPadding.toPx(), centeredX, state.morph.value)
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
                shape = RoundedCornerShape(lerp(ReorderTokens.CardCorner.toPx(), size.height / 2f, state.morph.value))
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
                .size(ReorderTokens.IconSize)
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
                    val x = iconX() + ReorderTokens.IconSize.toPx() + ReorderTokens.CardIconLabelGap.toPx()
                    IntOffset(x.roundToInt(), 0)
                }
                .graphicsLayer { alpha = (1f - state.morph.value * 2f).coerceIn(0f, 1f) }
        )
    }
}

private object ReorderTokens {
    val CardCorner = 16.dp
    val CardShape = RoundedCornerShape(CardCorner)
    val CardHeight = 52.dp
    val CardHorizontalPadding = 14.dp
    val CardIconLabelGap = 10.dp
    val IconSize = 24.dp
}

internal sealed interface ReorderPhase {
    data object Idle : ReorderPhase
    data class Dragging(val action: ReaderDockAction) : ReorderPhase
    data class Settling(val action: ReaderDockAction) : ReorderPhase

    val isIdle: Boolean get() = this is Idle
    val isDragging: Boolean get() = this is Dragging
    val isSettling: Boolean get() = this is Settling
}

/**
 * Dock 常驻槽位与更多面板槽位的统一拖拽重排状态机。
 *
 * 两个区域共享一条一维序列：`[0, PINNED_SLOT_COUNT)` 为 Dock 槽位，其后为面板槽位。
 * 槽位节点按索引位置固定组合（不随动作 key 迁移），因此跨区换位后发起拖拽的槽位节点
 * 仍然存活并持续接收指针事件；所有几何均换算到同一个根坐标系 [root]。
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

    private val settleCenter = Animatable(Offset.Zero, Offset.VectorConverter)
    internal val morph = Animatable(0f)
    internal val lift = Animatable(0f)

    internal var root: LayoutCoordinates? = null
    internal var haptic: HapticFeedback? = null
    internal var onCommit: (List<ReaderDockAction>) -> Unit = {}

    /** 最近一次换位前各动作所在槽位，供让位动作做 FLIP 位移补偿。 */
    internal var previousSlotOf: Map<ReaderDockAction, Int> = emptyMap()
        private set

    private val slotCoordinates = HashMap<Int, LayoutCoordinates>()
    internal var boundsProvider: ((Int) -> Rect?)? = null

    private var draggingIndex = -1
    private var grabOffset = Offset.Zero
    private var grabSize = Size.Zero
    private var settleJob: Job? = null

    internal fun isPinnedSlot(index: Int): Boolean = index < ReaderDockMath.PINNED_SLOT_COUNT

    private fun morphTargetOf(index: Int): Float = if (isPinnedSlot(index)) 1f else 0f

    internal fun registerSlot(index: Int, coordinates: LayoutCoordinates) {
        slotCoordinates[index] = coordinates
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

        val currentBounds = boundsOf(draggingIndex)
        val currentCenter = currentBounds?.center ?: pointer
        val currentDistSq = (pointer.x - currentCenter.x) * (pointer.x - currentCenter.x) +
            (pointer.y - currentCenter.y) * (pointer.y - currentCenter.y)

        var bestTarget = -1
        var minTargetDistSq = Float.MAX_VALUE
        for (i in order.indices) {
            if (i == draggingIndex) continue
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

    internal fun endDrag() {
        if (draggingIndex < 0 || phase !is ReorderPhase.Dragging) return
        val action = draggingAction ?: return
        val target = boundsOf(draggingIndex)
        val start = ghostCenter()
        draggingIndex = -1
        phase = ReorderPhase.Settling(action)
        onCommit(order)
        val job = scope.launch {
            settleCenter.snapTo(start)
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
        return lerp(cardSize, dockSize, morph.value)
    }

    /** 抓取点相对中心的偏移随浮影尺寸等比收放，保证形变期间指尖始终压在同一相对位置。 */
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
        if (fromBounds != null && toBounds != null && state.isPinnedSlot(from) == state.isPinnedSlot(index)) {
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

    Box(
        contentAlignment = Alignment.Center,
        propagateMinConstraints = true,
        modifier = modifier
            .onPlaced { state.registerSlot(index, it) }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectDragGesturesAfterLongPress(
                    onDragStart = { state.startDrag(currentSlotIndex, it) },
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
private fun FloatingReaderDockPreview() {
    AperireTheme {
        FloatingReaderDock(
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
                    contentDescription = "目录",
                    onClick = {}
                )
            )
        )
    }
}
