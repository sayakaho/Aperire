package com.dollchestra.aperire.ui.reader.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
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
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import com.dollchestra.aperire.ui.components.DockMetrics
import com.dollchestra.aperire.ui.components.FloatingDockSurface
import com.dollchestra.aperire.ui.theme.AperireTheme
import com.dollchestra.aperire.ui.theme.ElevationTokens
import com.dollchestra.aperire.ui.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.theme.PillShape
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * 悬浮阅读控制坞动作项密封模型。
 *
 * 定义底部工具坞支持的各类轻量交互能力，支持声明式装配。
 */
sealed interface DockActionItem {
    val action: ReaderDockAction
    val contentDescription: String
    val label: String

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
}

internal fun DockActionItem.displayIcon(): ImageVector = when (this) {
    is DockActionItem.SheetLauncher -> icon
    is DockActionItem.ToggleShortcut -> if (isActive) activeIcon else inactiveIcon
}

internal fun DockActionItem.isItemActive(): Boolean = when (this) {
    is DockActionItem.SheetLauncher -> isSheetOpen
    is DockActionItem.ToggleShortcut -> isActive
}

/**
 * 阅读器顶部悬浮导航与操作条。
 *
 * 采用胶囊药丸造型悬浮于屏幕顶部，支持入场/退场垂直推拉弹簧动效，
 * 提供返回上一页及快速打开图书详情面板的入口。
 */
@Composable
fun FloatingReaderTopBar(
    visible: Boolean,
    title: String,
    onBack: () -> Unit,
    onOpenDetail: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
            initialOffsetY = { -it }
        ) + fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        exit = slideOutVertically(
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
            targetOffsetY = { -it }
        ) + fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .displayCutoutPadding()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = PillShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
                shadowElevation = ElevationTokens.FloatingBar.shadow,
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.reader_back)
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (onOpenDetail != null) {
                        IconButton(onClick = onOpenDetail) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = stringResource(R.string.book_detail_title)
                            )
                        }
                    }
                }
            }
        }
    }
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
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current

    Surface(
        shape = ExpressiveShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = ElevationTokens.Dialog.tonal,
        shadowElevation = ElevationTokens.Dialog.shadow,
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
                            enabled = true,
                            wellShape = ReorderTokens.CardShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(ReorderTokens.CardHeight)
                        ) {
                            ActionPanelCard(
                                action = action,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onDismissRequest()
                                    when (action) {
                                        is DockActionItem.SheetLauncher -> action.onClick()
                                        is DockActionItem.ToggleShortcut -> action.onToggle()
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
            Icon(
                imageVector = action.displayIcon(),
                contentDescription = action.contentDescription,
                tint = contentColor,
                modifier = Modifier.size(ReorderTokens.IconSize)
            )

            Spacer(modifier = Modifier.width(ReorderTokens.CardIconLabelGap))

            Text(
                text = action.label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * 阅读进度与章节导航面板，集成章节标题标尺岛、磁吸断点进度滑轨与翻章控制。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderProgressPanel(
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

    var isDragging by remember { mutableStateOf(false) }
    var dragProgress by remember { mutableFloatStateOf(0f) }
    var activeDetent by remember { mutableStateOf<MagneticDetentResult?>(null) }
    var pendingProgress by remember { mutableStateOf<Float?>(null) }
    var lastSnappedIndex by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(currentProgressPercent) {
        pendingProgress = null
    }

    val displayProgress = if (isDragging) dragProgress else (pendingProgress ?: currentProgressPercent)

    val activeChapterIndex = remember(displayProgress, isDragging, activeDetent, chapters, chapterBreakpoints) {
        val snappedIdx = if (isDragging && activeDetent?.isDetented == true) {
            activeDetent?.nearestChapterIndex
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
            shadowElevation = if (isDragging) ElevationTokens.FloatingBar.shadow else 3.dp,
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
                        val clampedNewVal = newVal.coerceIn(0f, 1f)
                        isDragging = true

                        val detentResult = ReaderSeekMath.calculateMagneticDetent(
                            rawProgress = clampedNewVal,
                            breakpoints = chapterBreakpoints,
                            chapterCount = chapters.size
                        )
                        activeDetent = detentResult
                        dragProgress = detentResult.magneticProgress

                        if (detentResult.isDetented && detentResult.nearestChapterIndex != null && detentResult.nearestChapterIndex != lastSnappedIndex) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            lastSnappedIndex = detentResult.nearestChapterIndex
                        } else if (!detentResult.isDetented) {
                            lastSnappedIndex = null
                        }
                    },
                    onValueChangeFinished = {
                        isDragging = false
                        val detent = activeDetent
                        val finalProgress = if (detent != null && detent.isDetented && detent.nearestBreakpoint != null) {
                            detent.nearestBreakpoint
                        } else {
                            dragProgress
                        }

                        activeDetent = null
                        dragProgress = finalProgress
                        pendingProgress = finalProgress
                        lastSnappedIndex = null
                        onProgressChange(finalProgress)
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
            if (!isMoreActionsOpen) reorderState.endDrag()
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

    val BouncyInteractive = spring<Float>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow
    )
    val SmoothPlacementOffset = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
        visibilityThreshold = Offset.VisibilityThreshold
    )
    val SmoothPlacementFloat = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )
}

/**
 * Dock 常驻槽位与更多面板槽位的统一拖拽重排状态机。
 *
 * 两个区域共享一条一维序列：`[0, PINNED_SLOT_COUNT)` 为 Dock 槽位，其后为面板槽位。
 * 槽位节点按索引位置固定组合（不随动作 key 迁移），因此跨区换位后发起拖拽的槽位节点
 * 仍然存活并持续接收指针事件；所有几何均换算到同一个根坐标系 [root]。
 */
@Stable
private class DockReorderState internal constructor(
    initialOrder: List<ReaderDockAction>,
    private val scope: CoroutineScope
) {
    var order by mutableStateOf(initialOrder)
        private set
    var draggingAction by mutableStateOf<ReaderDockAction?>(null)
        private set
    private var pointer by mutableStateOf(Offset.Zero)
    private var isSettling by mutableStateOf(false)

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
        val r = root ?: return null
        val c = slotCoordinates[index] ?: return null
        if (!r.isAttached || !c.isAttached) return null
        return r.localBoundingBoxOf(c, clipBounds = false)
    }

    fun syncExternal(newOrder: List<ReaderDockAction>) {
        if (draggingAction != null && newOrder.toSet() == order.toSet()) return
        settleJob?.cancel()
        isSettling = false
        draggingIndex = -1
        draggingAction = null
        previousSlotOf = emptyMap()
        order = newOrder
    }

    internal fun startDrag(index: Int, localOffset: Offset) {
        if (index !in order.indices) return
        val bounds = boundsOf(index) ?: return
        settleJob?.cancel()
        isSettling = false
        draggingIndex = index
        draggingAction = order[index]
        previousSlotOf = emptyMap()
        grabSize = bounds.size
        pointer = bounds.topLeft + localOffset
        grabOffset = pointer - bounds.center
        scope.launch { morph.snapTo(morphTargetOf(index)) }
        scope.launch { lift.animateTo(1f, ReorderTokens.BouncyInteractive) }
        haptic?.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    internal fun drag(delta: Offset) {
        if (draggingIndex < 0 || isSettling) return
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
            scope.launch { morph.animateTo(morphTargetOf(target), ReorderTokens.BouncyInteractive) }
        }
        haptic?.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    internal fun endDrag() {
        if (draggingIndex < 0) return
        val target = boundsOf(draggingIndex)
        val start = ghostCenter()
        draggingIndex = -1
        isSettling = true
        onCommit(order)
        settleJob = scope.launch {
            settleCenter.snapTo(start)
            coroutineScope {
                if (target != null) launch { settleCenter.animateTo(target.center, ReorderTokens.SmoothPlacementOffset) }
                launch { lift.animateTo(0f, ReorderTokens.SmoothPlacementFloat) }
            }
            draggingAction = null
            isSettling = false
            previousSlotOf = emptyMap()
        }
    }

    internal fun ghostSize(): Size {
        val dockSize = boundsOf(0)?.size ?: grabSize
        val cardSize = boundsOf(ReaderDockMath.PINNED_SLOT_COUNT)?.size ?: grabSize
        return lerp(cardSize, dockSize, morph.value)
    }

    /** 抓取点相对中心的偏移随浮影尺寸等比收放，保证形变期间指尖始终压在同一相对位置。 */
    internal fun ghostCenter(): Offset {
        if (isSettling) return settleCenter.value
        val size = ghostSize()
        val sx = if (grabSize.width > 0f) size.width / grabSize.width else 1f
        val sy = if (grabSize.height > 0f) size.height / grabSize.height else 1f
        return pointer - Offset(grabOffset.x * sx, grabOffset.y * sy)
    }
}

@Composable
private fun rememberDockReorderState(initialOrder: List<ReaderDockAction>): DockReorderState {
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
                shift.animateTo(Offset.Zero, ReorderTokens.SmoothPlacementOffset)
            } finally {
                shift.snapTo(Offset.Zero)
            }
        } else {
            shift.snapTo(Offset.Zero)
            appear.snapTo(0f)
            appear.animateTo(1f, ReorderTokens.BouncyInteractive)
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
                    onDragCancel = state::endDrag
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
private fun FloatingReaderTopBarPreview() {
    AperireTheme {
        FloatingReaderTopBar(
            visible = true,
            title = "魔女之夜 第一章 序幕",
            onBack = {},
            onOpenDetail = {}
        )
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
