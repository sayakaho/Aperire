package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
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
import com.dollchestra.aperire.domain.reader.LocalWindowScrubState
import com.dollchestra.aperire.domain.reader.MagneticDetentResult
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

// region 1. 进度条面板入口与配置契约

internal const val PROGRESS_CONVERGENCE_TOLERANCE = 0.025f
internal const val HANDLE_GRAB_TOLERANCE = 0.065f
private const val EDGE_PUSH_HAPTIC_MIN_INTERVAL_NS = 45_000_000L
private const val NANOS_PER_SECOND = 1_000_000_000f
internal val PENDING_SEEK_WATCHDOG = 1200.milliseconds

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderProgressPanel(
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
    modifier: Modifier = Modifier,
    currentChapterIndex: Int = -1
) {
    val haptic = LocalHapticFeedback.current
    val currentExternalSnapshot = ExternalSeekSnapshot(
        chapterTitle = currentChapterTitle,
        progressPercent = currentProgressPercent,
        chapterIndex = currentChapterIndex
    )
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
    val draggingState = seekState as? SliderSeekState.Dragging
    val isDragging = draggingState != null
    val activeDetent = draggingState?.activeDetent
    val localWindow = draggingState?.localWindow
    val isLocalDragging = localWindow != null
    val isFastScrubbing = draggingState?.isFastScrubbing == true
    val isDenseBook = ReaderSeekMath.isDenseChapterBook(chapters.size)
    val displayProgress = seekState.displayProgress(currentProgressPercent)
    val latestChapterBreakpoints by rememberUpdatedState(chapterBreakpoints)
    val latestChapterCount by rememberUpdatedState(chapters.size)

    LaunchedEffect(isLocalDragging) {
        if (!isLocalDragging) return@LaunchedEffect
        var lastFrameNs = 0L
        var holdDurationSeconds = 0f
        var lastDirection = 0
        var lastHapticNs = 0L

        while (isActive) {
            withFrameNanos { frameNs ->
                val currentLocal = (seekController.state as? SliderSeekState.Dragging)?.localWindow
                if (currentLocal == null) {
                    lastFrameNs = frameNs
                    holdDurationSeconds = 0f
                    lastDirection = 0
                    return@withFrameNanos
                }
                val count = latestChapterCount
                val direction = ReaderSeekMath.computeEdgePushDirection(
                    thumbFraction = currentLocal.thumbFraction,
                    chapterPos = currentLocal.chapterPos,
                    chapterCount = count
                )
                if (direction == 0) {
                    lastFrameNs = frameNs
                    holdDurationSeconds = 0f
                    lastDirection = 0
                    return@withFrameNanos
                }
                val dt = if (lastFrameNs == 0L) {
                    0f
                } else {
                    ((frameNs - lastFrameNs).coerceAtLeast(0L) / NANOS_PER_SECOND).coerceAtMost(0.1f)
                }
                lastFrameNs = frameNs
                if (direction != lastDirection) {
                    holdDurationSeconds = 0f
                    lastDirection = direction
                } else {
                    holdDurationSeconds += dt
                }
                val shouldHaptic = seekController.onEdgePushStep(
                    deltaSeconds = dt,
                    holdDurationSeconds = holdDurationSeconds,
                    breakpoints = latestChapterBreakpoints,
                    chapterCount = count,
                    isPanelVisible = latestIsVisible
                )
                if (shouldHaptic && frameNs - lastHapticNs >= EDGE_PUSH_HAPTIC_MIN_INTERVAL_NS) {
                    lastHapticNs = frameNs
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
        }
    }

    val activeChapterIndex = remember(
        seekState,
        currentChapterIndex,
        displayProgress,
        isDragging,
        activeDetent,
        localWindow,
        chapters,
        chapterBreakpoints
    ) {
        if (seekState is SliderSeekState.Idle && currentChapterIndex in chapters.indices) {
            currentChapterIndex
        } else if (localWindow != null && chapters.isNotEmpty()) {
            (draggingState.lastSnappedIndex ?: localWindow.focusedChapterIndex)
                .coerceIn(0, chapters.lastIndex)
        } else {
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
                currentChapterIndex.coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
            }
        }
    }

    val prevChapter = remember(activeChapterIndex, chapters) {
        chapters.getOrNull(activeChapterIndex - 1)
    }
    val nextChapter = remember(activeChapterIndex, chapters) {
        chapters.getOrNull(activeChapterIndex + 1)
    }

    val activeSeekDividers = remember(
        displayProgress,
        visibleDividers,
        chapterBreakpoints,
        chapters.size,
        isDragging,
        localWindow
    ) {
        if (localWindow != null) {
            ReaderSeekMath.buildLocalWindowSeekDividers(
                windowStartChapter = localWindow.windowStartChapter,
                chapterCount = chapters.size
            )
        } else if (ReaderSeekMath.isDenseChapterBook(chapters.size)) {
            emptyList()
        } else {
            val activeDividers = ReaderSeekMath.resolveActiveDividers(
                currentProgress = displayProgress,
                staticDividers = visibleDividers,
                breakpoints = chapterBreakpoints,
                chapterCount = chapters.size,
                isDragging = isDragging
            )
            ReaderSeekMath.buildSeekDividers(activeDividers, chapterBreakpoints)
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = AperireShadowLevel.Floating.bleedTop)
    ) {
        ProgressInfoIsland(
            isDragging = isDragging,
            isFastScrubbing = isFastScrubbing,
            isDenseBook = isDenseBook,
            activeChapterIndex = activeChapterIndex,
            currentChapterTitle = currentChapterTitle,
            displayProgress = displayProgress,
            chapters = chapters,
            hasPrevChapter = prevChapter != null,
            hasNextChapter = nextChapter != null,
            modifier = Modifier.padding(bottom = 8.dp)
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .padding(bottom = 10.dp)
        ) {
            ChapterStepButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.reader_prev_chapter),
                enabled = canPrevChapter,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    seekController.onChapterStep()
                    onPrevChapter()
                }
            )

            Surface(
                shape = PillShape,
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                tonalElevation = 4.dp,
                modifier = Modifier
                    .weight(1f)
                    .aperireDropShadow(shape = PillShape, level = AperireShadowLevel.Panel)
            ) {
                val clampedDisplayProgress = displayProgress.coerceIn(0f, 1f)
                val targetThumbPosition = seekState.thumbPosition(currentProgressPercent).coerceIn(0f, 1f)
                val progressSliderState = rememberSliderState(
                    value = targetThumbPosition,
                    trackRange = 0f..1f
                )
                val settleAnimatable = remember { Animatable(targetThumbPosition) }
                var isSettlingFromLocal by remember { mutableStateOf(false) }
                var lastLocalThumbFraction by remember { mutableFloatStateOf(targetThumbPosition) }

                if (isLocalDragging) {
                    isSettlingFromLocal = true
                    lastLocalThumbFraction = targetThumbPosition
                }

                LaunchedEffect(isDragging, clampedDisplayProgress, targetThumbPosition) {
                    if (isDragging) {
                        if (progressSliderState.value != targetThumbPosition) {
                            progressSliderState.value = targetThumbPosition
                        }
                        settleAnimatable.snapTo(targetThumbPosition)
                    } else if (isSettlingFromLocal) {
                        val startFraction = if (settleAnimatable.isRunning) {
                            settleAnimatable.value
                        } else {
                            lastLocalThumbFraction
                        }.coerceIn(0f, 1f)
                        settleAnimatable.snapTo(startFraction)
                        if (abs(startFraction - clampedDisplayProgress) > ReaderSeekMath.EPSILON) {
                            settleAnimatable.animateTo(
                                targetValue = clampedDisplayProgress,
                                animationSpec = MotionTokens.smoothPlacement()
                            ) {
                                progressSliderState.value = value
                            }
                        } else {
                            progressSliderState.value = clampedDisplayProgress
                        }
                        isSettlingFromLocal = false
                    } else {
                        if (progressSliderState.value != clampedDisplayProgress) {
                            progressSliderState.value = clampedDisplayProgress
                        }
                        settleAnimatable.snapTo(clampedDisplayProgress)
                    }
                }

                Slider(
                    state = progressSliderState,
                    onValueChange = { newVal ->
                        val shouldHaptic = seekController.onDragValueChange(
                            rawProgress = newVal,
                            breakpoints = chapterBreakpoints,
                            chapterCount = chapters.size,
                            isPanelVisible = latestIsVisible
                        )
                        val updatedThumb = seekController.state
                            .thumbPosition(currentProgressPercent)
                            .coerceIn(0f, 1f)
                        progressSliderState.value = updatedThumb
                        if ((seekController.state as? SliderSeekState.Dragging)?.localWindow != null) {
                            isSettlingFromLocal = true
                            lastLocalThumbFraction = updatedThumb
                        }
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
                                    val thumbPercent = sliderState.value

                                    for (divider in activeSeekDividers) {
                                        val metrics = ReaderSeekMath.calculateDividerMetrics(
                                            divider = divider,
                                            thumbPercent = thumbPercent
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

            ChapterStepButton(
                icon = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = stringResource(R.string.reader_next_chapter),
                enabled = canNextChapter,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    seekController.onChapterStep()
                    onNextChapter()
                }
            )
        }
    }
}

@Composable
private fun ProgressInfoIsland(
    isDragging: Boolean,
    isFastScrubbing: Boolean,
    isDenseBook: Boolean,
    activeChapterIndex: Int,
    currentChapterTitle: String,
    displayProgress: Float,
    chapters: List<Chapter>,
    hasPrevChapter: Boolean,
    hasNextChapter: Boolean,
    modifier: Modifier = Modifier
) {
    val infoIslandBgColor = MaterialTheme.colorScheme.inverseSurface
    val infoIslandTextColor = MaterialTheme.colorScheme.inverseOnSurface
    val infoIslandPercentColor = MaterialTheme.colorScheme.inversePrimary
    val infoIslandScaleState = animateFloatAsState(
        targetValue = if (isDragging) 1.04f else 1.0f,
        animationSpec = MotionTokens.bouncyInteractive(),
        label = "info_island_scale"
    )
    val centerPillHighlightState = animateFloatAsState(
        targetValue = if (isDragging) 0.16f else 0f,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "info_island_center_pill_alpha"
    )
    val formattedPercent = remember(displayProgress, isDenseBook) {
        val percentValue = (displayProgress * 100f).coerceIn(0f, 100f)
        if (isDenseBook) {
            String.format(Locale.US, "%.1f%%", percentValue)
        } else {
            "${percentValue.roundToInt()}%"
        }
    }

    Box(modifier = modifier) {
        Surface(
            shape = PillShape,
            color = infoIslandBgColor,
            modifier = Modifier
                .graphicsLayer {
                    val scale = infoIslandScaleState.value
                    scaleX = scale
                    scaleY = scale
                }
                .aperireDropShadow(
                    shape = PillShape,
                    level = AperireShadowLevel.Panel
                )
        ) {
            // 静止、拖动与退场保持恒定垂直/水平内边距，杜绝退场期间高度闪变与首帧重测抖动。
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                AdjacentChapterPill(
                    visible = isDragging && hasPrevChapter,
                    isFastScrubbing = isFastScrubbing,
                    targetChapterIndex = activeChapterIndex - 1,
                    chapters = chapters,
                    textColor = infoIslandTextColor,
                    isLeading = true,
                    label = "prev_chapter_title_anim",
                    modifier = Modifier.weight(1f, fill = false)
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(horizontal = 2.dp)
                        .clip(PillShape)
                        .drawBehind {
                            val alpha = centerPillHighlightState.value
                            if (alpha > 0f) {
                                drawRect(color = infoIslandTextColor.copy(alpha = alpha))
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    AnimatedContent(
                        targetState = activeChapterIndex,
                        transitionSpec = { chapterTitleTransitionSpec(isFastScrubbing) },
                        label = "center_chapter_title_anim",
                        modifier = Modifier.weight(1f, fill = false)
                    ) { curIdx ->
                        val curCh = chapters.getOrNull(curIdx)
                        val title = curCh?.title ?: currentChapterTitle
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = infoIslandTextColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = formattedPercent,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = infoIslandPercentColor
                    )
                }

                AdjacentChapterPill(
                    visible = isDragging && hasNextChapter,
                    isFastScrubbing = isFastScrubbing,
                    targetChapterIndex = activeChapterIndex + 1,
                    chapters = chapters,
                    textColor = infoIslandTextColor,
                    isLeading = false,
                    label = "next_chapter_title_anim",
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
        }
    }
}

@Composable
private fun AdjacentChapterPill(
    visible: Boolean,
    isFastScrubbing: Boolean,
    targetChapterIndex: Int,
    chapters: List<Chapter>,
    textColor: Color,
    isLeading: Boolean,
    label: String,
    modifier: Modifier = Modifier
) {
    val edgeAlign = if (isLeading) Alignment.End else Alignment.Start
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(MotionTokens.smoothPlacement()) + expandHorizontally(
            animationSpec = MotionTokens.smoothPlacement(),
            expandFrom = edgeAlign
        ),
        exit = fadeOut(MotionTokens.smoothPlacement()) + shrinkHorizontally(
            animationSpec = MotionTokens.smoothPlacement(),
            shrinkTowards = edgeAlign
        ),
        modifier = modifier
    ) {
        AnimatedContent(
            targetState = targetChapterIndex,
            transitionSpec = { chapterTitleTransitionSpec(isFastScrubbing) },
            label = label
        ) { chapterIdx ->
            val chapter = chapters.getOrNull(chapterIdx)
            if (chapter != null) {
                Text(
                    text = chapter.title,
                    style = MaterialTheme.typography.labelSmall,
                    color = textColor.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = if (isLeading) TextAlign.End else TextAlign.Start,
                    modifier = Modifier
                        .padding(
                            start = if (isLeading) 0.dp else 4.dp,
                            end = if (isLeading) 4.dp else 0.dp
                        )
                        .clip(PillShape)
                        .background(textColor.copy(alpha = 0.12f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun ChapterStepButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = if (enabled) {
            MaterialTheme.colorScheme.surfaceContainerHighest
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.50f)
        },
        tonalElevation = if (enabled) 4.dp else 0.dp,
        modifier = modifier
            .size(40.dp)
            .then(
                if (enabled) {
                    Modifier.aperireDropShadow(shape = CircleShape, level = AperireShadowLevel.Panel)
                } else {
                    Modifier
                }
            )
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize()
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                },
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

private fun AnimatedContentTransitionScope<Int>.chapterTitleTransitionSpec(
    isFastScrubbing: Boolean
): ContentTransform {
    if (isFastScrubbing) {
        return EnterTransition.None togetherWith ExitTransition.None
    }
    return tapeTransitionSpec()
}

private fun AnimatedContentTransitionScope<Int>.tapeTransitionSpec(): ContentTransform {
    val direction = if (targetState > initialState) 1 else -1
    return (slideInHorizontally(
        animationSpec = MotionTokens.smoothPlacement(),
        initialOffsetX = { (it * 0.45f * direction).toInt() }
    ) + fadeIn(animationSpec = MotionTokens.smoothPlacement()))
        .togetherWith(
            slideOutHorizontally(
                animationSpec = MotionTokens.smoothPlacement(),
                targetOffsetX = { -(it * 0.45f * direction).toInt() }
            ) + fadeOut(animationSpec = MotionTokens.smoothPlacement())
        )
}

// endregion

// region 2. 状态机与纯归约算子

internal data class ExternalSeekSnapshot(
    val chapterTitle: String,
    val progressPercent: Float,
    val chapterIndex: Int = -1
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
        val lastSnappedIndex: Int?,
        val thumbFraction: Float = progress,
        val localWindow: LocalWindowScrubState? = null,
        val isFastScrubbing: Boolean = false
    ) : SliderSeekState

    data class PendingSeek(
        val targetProgress: Float,
        val generation: Long,
        val targetChapterIndex: Int? = null
    ) : SliderSeekState

    fun displayProgress(currentProgressPercent: Float): Float = when (this) {
        Idle -> currentProgressPercent
        is Dragging -> progress
        is PendingSeek -> targetProgress
    }

    fun thumbPosition(currentProgressPercent: Float): Float = when (this) {
        Idle -> currentProgressPercent
        is Dragging -> thumbFraction
        is PendingSeek -> targetProgress
    }
}

internal fun reduceSliderDrag(
    currentState: SliderSeekState,
    rawProgress: Float,
    breakpoints: FloatArray,
    chapterCount: Int,
    baselineExternal: ExternalSeekSnapshot? = null
): SliderDragStepResult {
    val clamped = if (rawProgress.isFinite()) rawProgress.coerceIn(0f, 1f) else 0f
    if (ReaderSeekMath.isDenseChapterBook(chapterCount)) {
        val existingDragging = currentState as? SliderSeekState.Dragging
        val existingWindow = existingDragging?.localWindow
        val nextWindow = if (existingWindow != null) {
            ReaderSeekMath.updateLocalWindowThumb(
                current = existingWindow,
                newThumbFraction = clamped,
                chapterCount = chapterCount
            )
        } else {
            val pendingState = currentState as? SliderSeekState.PendingSeek
            val referenceProgress = (pendingState?.targetProgress ?: baselineExternal?.progressPercent)
                ?.coerceIn(0f, 1f)
                ?: clamped
            val referenceChapter = pendingState?.targetChapterIndex ?: baselineExternal?.chapterIndex ?: -1
            val isHandleGrab = referenceChapter in 0 until chapterCount &&
                abs(clamped - referenceProgress) <= HANDLE_GRAB_TOLERANCE
            val anchorChapter = if (isHandleGrab) {
                referenceChapter
            } else {
                ReaderSeekMath.findChapterIndex(clamped, breakpoints, chapterCount)
            }
            ReaderSeekMath.initLocalWindowScrub(
                anchorThumbFraction = clamped,
                anchorChapterIndex = anchorChapter,
                chapterCount = chapterCount
            )
        }
        val (resolvedIdx, resolvedProgress) = ReaderSeekMath.resolveChapterStartProgress(
            chapterIndex = nextWindow.focusedChapterIndex,
            breakpoints = breakpoints,
            chapterCount = chapterCount
        )
        val previousIndex = existingDragging?.lastSnappedIndex
        val shouldHaptic = existingWindow != null && previousIndex != null && resolvedIdx != previousIndex
        val keepFastScrub = existingDragging?.isFastScrubbing == true &&
            ReaderSeekMath.computeEdgePushDirection(
                thumbFraction = nextWindow.thumbFraction,
                chapterPos = nextWindow.chapterPos,
                chapterCount = chapterCount
            ) != 0
        return SliderDragStepResult(
            nextState = SliderSeekState.Dragging(
                progress = resolvedProgress,
                activeDetent = null,
                lastSnappedIndex = resolvedIdx,
                thumbFraction = nextWindow.thumbFraction,
                localWindow = nextWindow,
                isFastScrubbing = keepFastScrub
            ),
            shouldTriggerSnapHaptic = shouldHaptic
        )
    }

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

internal fun reduceLocalWindowEdgePush(
    currentState: SliderSeekState,
    deltaSeconds: Float,
    holdDurationSeconds: Float,
    breakpoints: FloatArray,
    chapterCount: Int
): SliderDragStepResult? {
    val dragging = currentState as? SliderSeekState.Dragging ?: return null
    val currentWindow = dragging.localWindow ?: return null
    val (nextWindow, speed) = ReaderSeekMath.advanceLocalWindowEdgePush(
        current = currentWindow,
        deltaSeconds = deltaSeconds,
        holdDurationSeconds = holdDurationSeconds,
        chapterCount = chapterCount
    )
    if (nextWindow == currentWindow) return null
    val (resolvedIdx, resolvedProgress) = ReaderSeekMath.resolveChapterStartProgress(
        chapterIndex = nextWindow.focusedChapterIndex,
        breakpoints = breakpoints,
        chapterCount = chapterCount
    )
    val shouldHaptic = dragging.lastSnappedIndex != null && resolvedIdx != dragging.lastSnappedIndex
    return SliderDragStepResult(
        nextState = dragging.copy(
            progress = resolvedProgress,
            lastSnappedIndex = resolvedIdx,
            thumbFraction = nextWindow.thumbFraction,
            localWindow = nextWindow,
            isFastScrubbing = speed >= ReaderSeekMath.FAST_SCRUB_SPEED_THRESHOLD
        ),
        shouldTriggerSnapHaptic = shouldHaptic
    )
}

internal fun finishSliderDrag(
    currentState: SliderSeekState,
    nextGeneration: Long,
    baselineExternal: ExternalSeekSnapshot? = null
): SliderFinishResult {
    if (currentState !is SliderSeekState.Dragging) {
        return SliderFinishResult(nextState = currentState, committedProgress = null)
    }
    if (currentState.localWindow != null) {
        val targetChapterIndex = currentState.lastSnappedIndex ?: currentState.localWindow.focusedChapterIndex
        if (baselineExternal != null &&
            baselineExternal.chapterIndex >= 0 &&
            targetChapterIndex == baselineExternal.chapterIndex
        ) {
            return SliderFinishResult(nextState = SliderSeekState.Idle, committedProgress = null)
        }
        return SliderFinishResult(
            nextState = SliderSeekState.PendingSeek(
                targetProgress = currentState.progress,
                generation = nextGeneration,
                targetChapterIndex = targetChapterIndex
            ),
            committedProgress = currentState.progress
        )
    }
    val finalProgress = currentState.activeDetent
        ?.takeIf { it.isDetented && it.nearestBreakpoint != null }
        ?.nearestBreakpoint
        ?: currentState.progress
    return SliderFinishResult(
        nextState = SliderSeekState.PendingSeek(
            targetProgress = finalProgress,
            generation = nextGeneration,
            targetChapterIndex = currentState.activeDetent?.takeIf { it.isDetented }?.nearestChapterIndex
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

    val hasTargetChapter = state.targetChapterIndex != null && currentExternal.chapterIndex >= 0
    if (hasTargetChapter) {
        val reachedTargetChapter = currentExternal.chapterIndex == state.targetChapterIndex
        val externalChapterShifted = previousExternal.chapterIndex >= 0 &&
            currentExternal.chapterIndex != previousExternal.chapterIndex
        return if (reachedTargetChapter || externalChapterShifted) {
            SliderSeekState.Idle
        } else {
            state
        }
    }

    val isConverged = abs(currentExternal.progressPercent - state.targetProgress) <= PROGRESS_CONVERGENCE_TOLERANCE
    if (isConverged) return SliderSeekState.Idle

    val hasExternalChapterChanged = currentExternal.chapterTitle != previousExternal.chapterTitle ||
        (
            currentExternal.chapterIndex >= 0 &&
                previousExternal.chapterIndex >= 0 &&
                currentExternal.chapterIndex != previousExternal.chapterIndex
            )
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
            chapterCount = chapterCount,
            baselineExternal = baselineExternal
        )
        state = step.nextState
        return step.shouldTriggerSnapHaptic
    }

    fun onEdgePushStep(
        deltaSeconds: Float,
        holdDurationSeconds: Float,
        breakpoints: FloatArray,
        chapterCount: Int,
        isPanelVisible: Boolean
    ): Boolean {
        if (!isPanelVisible) {
            state = SliderSeekState.Idle
            return false
        }
        val step = reduceLocalWindowEdgePush(
            currentState = state,
            deltaSeconds = deltaSeconds,
            holdDurationSeconds = holdDurationSeconds,
            breakpoints = breakpoints,
            chapterCount = chapterCount
        ) ?: return false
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
            nextGeneration = generation + 1L,
            baselineExternal = baselineExternal
        )
        if (result.committedProgress != null) {
            generation += 1L
        }
        state = result.nextState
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

// endregion
