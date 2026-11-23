package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

// region 1. 进度条面板入口与配置契约

internal const val PROGRESS_CONVERGENCE_TOLERANCE = 0.025f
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
            MaterialTheme.colorScheme.inverseSurface
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = MotionTokens.smoothPlacement(),
        label = "info_island_bg"
    )

    val infoIslandTextColor by animateColorAsState(
        targetValue = if (isDragging) {
            MaterialTheme.colorScheme.inverseOnSurface
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = MotionTokens.smoothPlacement(),
        label = "info_island_text"
    )

    val infoIslandPercentColor by animateColorAsState(
        targetValue = if (isDragging) {
            MaterialTheme.colorScheme.inversePrimary
        } else {
            MaterialTheme.colorScheme.primary
        },
        animationSpec = MotionTokens.smoothPlacement(),
        label = "info_island_percent"
    )

    val infoIslandScale by animateFloatAsState(
        targetValue = if (isDragging) 1.05f else 1.0f,
        animationSpec = MotionTokens.bouncyInteractive(),
        label = "info_island_scale"
    )

    val infoIslandDragElevation by animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "info_island_drag_elevation"
    )

    val tapeTransitionSpec: AnimatedContentTransitionScope<Int>.() -> ContentTransform = {
        if (targetState > initialState) {
            (slideInHorizontally(
                animationSpec = MotionTokens.smoothPlacement(),
                initialOffsetX = { (it * 0.45f).toInt() }
            ) + fadeIn(animationSpec = MotionTokens.smoothPlacement()))
            .togetherWith(
                slideOutHorizontally(
                    animationSpec = MotionTokens.smoothPlacement(),
                    targetOffsetX = { -(it * 0.45f).toInt() }
                ) + fadeOut(animationSpec = MotionTokens.smoothPlacement())
            )
        } else {
            (slideInHorizontally(
                animationSpec = MotionTokens.smoothPlacement(),
                initialOffsetX = { -(it * 0.45f).toInt() }
            ) + fadeIn(animationSpec = MotionTokens.smoothPlacement()))
            .togetherWith(
                slideOutHorizontally(
                    animationSpec = MotionTokens.smoothPlacement(),
                    targetOffsetX = { (it * 0.45f).toInt() }
                ) + fadeOut(animationSpec = MotionTokens.smoothPlacement())
            )
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = AperireShadowLevel.Floating.bleedTop)
    ) {
        Box(modifier = Modifier.padding(bottom = 8.dp)) {
            Surface(
                shape = PillShape,
                color = infoIslandBgColor,
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = infoIslandScale
                        scaleY = infoIslandScale
                    }
                    .aperireDropShadow(
                        shape = PillShape,
                        level = AperireShadowLevel.Card,
                        alpha = 1f - infoIslandDragElevation
                    )
                    .aperireDropShadow(
                        shape = PillShape,
                        level = AperireShadowLevel.Floating,
                        alpha = infoIslandDragElevation
                    )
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
                    enter = fadeIn(MotionTokens.smoothPlacement()) + expandHorizontally(),
                    exit = fadeOut(MotionTokens.smoothPlacement()) + shrinkHorizontally(),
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
                    enter = fadeIn(MotionTokens.smoothPlacement()) + expandHorizontally(),
                    exit = fadeOut(MotionTokens.smoothPlacement()) + shrinkHorizontally(),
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
                    MaterialTheme.colorScheme.surfaceContainerHighest
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.50f)
                },
                tonalElevation = if (canPrevChapter) 4.dp else 0.dp,
                modifier = Modifier
                    .size(40.dp)
                    .then(
                        if (canPrevChapter) {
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
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                tonalElevation = 4.dp,
                modifier = Modifier
                    .weight(1f)
                    .aperireDropShadow(shape = PillShape, level = AperireShadowLevel.Panel)
            ) {
                val clampedProgress = displayProgress.coerceIn(0f, 1f)
                val progressSliderState = rememberSliderState(
                    value = clampedProgress,
                    trackRange = 0f..1f
                )
                LaunchedEffect(clampedProgress) {
                    if (progressSliderState.value != clampedProgress) {
                        progressSliderState.value = clampedProgress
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
                        progressSliderState.value = seekController.state
                            .displayProgress(currentProgressPercent)
                            .coerceIn(0f, 1f)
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
                    MaterialTheme.colorScheme.surfaceContainerHighest
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.50f)
                },
                tonalElevation = if (canNextChapter) 4.dp else 0.dp,
                modifier = Modifier
                    .size(40.dp)
                    .then(
                        if (canNextChapter) {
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

// endregion

// region 2. 状态机与纯归约算子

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

// endregion
