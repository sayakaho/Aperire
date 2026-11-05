package com.dollchestra.aperire.ui.reader.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.MagneticDetentResult
import com.dollchestra.aperire.domain.reader.ReaderDockAction
import com.dollchestra.aperire.domain.reader.ReaderDockMath
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import androidx.compose.material.icons.filled.MoreHoriz
import com.dollchestra.aperire.ui.components.FloatingDockSurface
import kotlin.math.roundToInt
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.outlined.Info
import androidx.compose.ui.tooling.preview.Preview
import com.dollchestra.aperire.ui.components.DockMetrics
import com.dollchestra.aperire.ui.theme.AperireTheme
import com.dollchestra.aperire.ui.theme.ElevationTokens
import com.dollchestra.aperire.ui.theme.PillShape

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
 * 阅读器底部多功能悬浮控制坞。
 *
 * 承担职责：
 * 1. 章节标题与阅读进度岛：展示当前/前后章节名称与百分比，拖拽时展开视差滚动标尺；
 * 2. 磁吸断点进度滑轨：集成章节断点刻度线，支持三次平滑衰减的柔性磁吸定位；
 * 3. 翻章控制：提供上一章与下一章的圆形控制按钮；
 * 4. 底部功能工具栏：承载目录、画廊、自动翻页、书签与设置等 [DockActionItem] 动作按钮。
 */
@OptIn(ExperimentalMaterial3Api::class)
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

        val prevChapter1 = remember(activeChapterIndex, chapters) {
            chapters.getOrNull(activeChapterIndex - 1)
        }
        val nextChapter1 = remember(activeChapterIndex, chapters) {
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

        // 标尺视差平滑转场动效规格 (向前滑动向左移出，向后滑动向右移出，物理传送带质感)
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

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .displayCutoutPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = DockMetrics.BottomMargin),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
            ) {
                // 实时章节标题与进度游标标尺岛 (静止单胶囊 / 拖动展开带方向感视差的真实章节标尺)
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
                        // 左翼前序章节真实标题 (拖动时展开)
                        AnimatedVisibility(
                            visible = isDragging && (prevChapter1 != null),
                            enter = fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) + expandHorizontally(),
                            exit = fadeOut(spring(stiffness = Spring.StiffnessMedium)) + shrinkHorizontally(),
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            AnimatedContent(
                                targetState = activeChapterIndex - 1,
                                transitionSpec = tapeTransitionSpec,
                                label = "prev_chapter_title_anim"
                            ) { prevIdx ->
                                val prevCh = chapters.getOrNull(prevIdx)
                                if (prevCh != null) {
                                    Surface(
                                        shape = PillShape,
                                        color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.12f),
                                        modifier = Modifier.padding(end = 4.dp)
                                    ) {
                                        Text(
                                            text = prevCh.title,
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

                        // 中心当前章节 (主视觉焦点胶囊，带方向感平滑平移)
                        Surface(
                            shape = PillShape,
                            color = if (isDragging) MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.16f) else Color.Transparent,
                            tonalElevation = if (isDragging) 2.dp else 0.dp,
                            shadowElevation = if (isDragging) 3.dp else 0.dp,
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

                        // 右翼后继章节真实标题 (拖动时展开)
                        AnimatedVisibility(
                            visible = isDragging && (nextChapter1 != null),
                            enter = fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) + expandHorizontally(),
                            exit = fadeOut(spring(stiffness = Spring.StiffnessMedium)) + shrinkHorizontally(),
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            AnimatedContent(
                                targetState = activeChapterIndex + 1,
                                transitionSpec = tapeTransitionSpec,
                                label = "next_chapter_title_anim"
                            ) { nextIdx ->
                                val nextCh = chapters.getOrNull(nextIdx)
                                if (nextCh != null) {
                                    Surface(
                                        shape = PillShape,
                                        color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.12f),
                                        modifier = Modifier.padding(start = 4.dp)
                                    ) {
                                        Text(
                                            text = nextCh.title,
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

                // 进度控制区：上一章圆形按钮 + 进度滑块胶囊 + 下一章圆形按钮 (方案 A 三元分体式)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth(0.96f)
                        .padding(bottom = 10.dp)
                ) {
                    // 上一章圆形按钮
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
                        tonalElevation = 4.dp,
                        shadowElevation = 6.dp,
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

                    // 进度控制药丸胶囊 (纯净对称居中满宽滑轨)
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

                                // 跨入断点磁吸捕获区触发清脆触觉震动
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

                    // 下一章圆形按钮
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
                        tonalElevation = 4.dp,
                        shadowElevation = 6.dp,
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

                // 主悬浮工具坞 (MD3 Expressive: 58dp 单行胶囊，常驻 4 项 + 尾部更多按钮)
                if (actions.isNotEmpty()) {
                    val hasOverflow = actions.size > ReaderDockMath.PINNED_SLOT_COUNT
                    val pinnedActions = if (hasOverflow) {
                        actions.take(ReaderDockMath.PINNED_SLOT_COUNT)
                    } else {
                        actions
                    }
                    val overflowActions = if (hasOverflow) actions.drop(ReaderDockMath.PINNED_SLOT_COUNT) else emptyList()
                    val isOverflowActive = overflowActions.any { it.isItemActive() }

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
                            pinnedActions.forEach { action ->
                                DockActionButton(action = action)
                            }

                            if (hasOverflow) {
                                MoreActionButton(
                                    isOpen = isMoreActionsOpen,
                                    hasActiveItem = isOverflowActive,
                                    onClick = onToggleMoreActions
                                )
                            }
                        }

                        if (hasOverflow) {
                            ReaderActionPopover(
                                expanded = isMoreActionsOpen,
                                onDismissRequest = onToggleMoreActions,
                                overflowActions = overflowActions
                            )
                        }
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

