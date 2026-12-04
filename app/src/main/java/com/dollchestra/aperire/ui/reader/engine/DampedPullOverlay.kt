package com.dollchestra.aperire.ui.reader.engine

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.DampedPullDirection
import com.dollchestra.aperire.domain.reader.DampedPullStep
import com.dollchestra.aperire.domain.reader.DampedPullTracker
import com.dollchestra.aperire.ui.components.book.BookCoverArtwork
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow

/** 跨书阻尼拉动阈值倍率：相比换章适度增加阻尼行程以防误触切书。 */
const val BOOK_SWITCH_PULL_THRESHOLD_MULTIPLIER: Float = 1.35f

@Immutable
data class DampedPullBookTarget(
    val bookId: Long,
    val title: String,
    val coverPath: String?,
    val isNext: Boolean
)

private object DampedPullDefaults {
    val IndicatorEdgeMargin = 32.dp
    const val BaseOffsetDp = 28f
    const val ElasticOvershootGain = 12f
    const val HiddenOffsetDp = 36f
    const val ActiveScaleThreshold = 0.05f
    const val RestScale = 0.85f
    const val PullingScaleBase = 0.90f
    const val PullingScaleSpan = 0.10f
    const val ThresholdScaleBoost = 1.12f
    const val BookThresholdScaleBoost = 1.05f
    val ContainerSize = 56.dp
    val ContainerPadding = 6.dp
    val ProgressSize = 44.dp
    val ArrowSize = 20.dp
    val BookCapsuleCornerRadius = 28.dp
    val BookProgressSize = 36.dp
    val BookArrowSize = 18.dp
    val BookCoverWidth = 28.dp
    val BookCoverHeight = 38.dp
    val BookCoverCornerRadius = 6.dp
    val BookTextMaxWidthVertical = 200.dp
    val BookTextMaxWidthHorizontal = 152.dp
    val ElevationActive = 10.dp
    val ElevationRest = 6.dp
}

@Stable
class DampedPullController(
    private val tracker: DampedPullTracker = DampedPullTracker()
) {
    var isVisible by mutableStateOf(false)
        private set

    var isOverlayRendered by mutableStateOf(false)
        internal set

    var progress by mutableFloatStateOf(0f)
        private set

    var direction by mutableStateOf(DampedPullDirection.Up)
        private set

    var bookTarget by mutableStateOf<DampedPullBookTarget?>(null)
        private set

    fun onPullDelta(
        rawDeltaPx: Float,
        pullDirection: DampedPullDirection,
        thresholdPx: Float,
        onBoundaryHaptic: () -> Unit,
        bookTarget: DampedPullBookTarget? = null
    ): DampedPullStep {
        val step = tracker.onPullDelta(rawDeltaPx, pullDirection, thresholdPx)
        isVisible = step.isActive
        progress = step.progress
        direction = step.direction
        this.bookTarget = if (step.isActive) bookTarget else null
        if (step.shouldTriggerBoundaryHaptic) {
            onBoundaryHaptic()
        }
        return step
    }

    fun onRelease(
        isRtl: Boolean = false,
        onTurnHaptic: () -> Unit,
        onPrevChapter: () -> Unit,
        onNextChapter: () -> Unit,
        onPrevBook: (() -> Unit)? = null,
        onNextBook: (() -> Unit)? = null
    ): Boolean {
        val releasedBookTarget = bookTarget
        val triggeredDirection = tracker.onRelease()
        isVisible = false
        progress = 0f
        bookTarget = null
        if (triggeredDirection != null) {
            onTurnHaptic()
            if (releasedBookTarget != null) {
                if (releasedBookTarget.isNext) {
                    onNextBook?.invoke()
                } else {
                    onPrevBook?.invoke()
                }
            } else if (triggeredDirection.isNextChapter(isRtl)) {
                onNextChapter()
            } else {
                onPrevChapter()
            }
            return true
        }
        return false
    }

    fun reset() {
        tracker.reset()
        isVisible = false
        progress = 0f
        bookTarget = null
    }
}

@Composable
fun BoxScope.DampedPullOverlay(
    controller: DampedPullController,
    modifier: Modifier = Modifier
) {
    val dir = controller.direction
    // 退场淡出期保留上一帧目标形态，防止胶囊与圆环在退出动画中瞬切闪烁。
    var latchedBookTarget by remember { mutableStateOf<DampedPullBookTarget?>(null) }
    if (controller.isVisible) {
        latchedBookTarget = controller.bookTarget
    }
    val alignment = when (dir) {
        DampedPullDirection.Down -> Alignment.TopCenter
        DampedPullDirection.Up -> Alignment.BottomCenter
        DampedPullDirection.Right -> Alignment.CenterStart
        DampedPullDirection.Left -> Alignment.CenterEnd
    }
    val edgePaddingModifier = when (dir) {
        DampedPullDirection.Down -> Modifier.statusBarsPadding().padding(top = DampedPullDefaults.IndicatorEdgeMargin)
        DampedPullDirection.Up -> Modifier.navigationBarsPadding().padding(bottom = DampedPullDefaults.IndicatorEdgeMargin)
        DampedPullDirection.Right -> Modifier.padding(start = DampedPullDefaults.IndicatorEdgeMargin)
        DampedPullDirection.Left -> Modifier.padding(end = DampedPullDefaults.IndicatorEdgeMargin)
    }

    DampedPullIndicator(
        progressProvider = { controller.progress },
        visible = controller.isVisible,
        direction = dir,
        bookTarget = latchedBookTarget,
        onRenderedChange = { controller.isOverlayRendered = it },
        modifier = modifier
            .align(alignment)
            .then(edgePaddingModifier)
    )
}

@Composable
fun DampedPullIndicator(
    progressProvider: () -> Float,
    visible: Boolean,
    direction: DampedPullDirection,
    modifier: Modifier = Modifier,
    bookTarget: DampedPullBookTarget? = null,
    onRenderedChange: ((Boolean) -> Unit)? = null
) {
    val latestOnRenderedChange by rememberUpdatedState(onRenderedChange)
    val isThresholdReached by remember(progressProvider) {
        derivedStateOf { progressProvider() >= 1f }
    }
    val isVertical = direction.isVertical
    val isPositiveEdge = direction.isPositiveEdge

    val thresholdScaleBoostState = animateFloatAsState(
        targetValue = if (isThresholdReached) {
            if (bookTarget != null) {
                DampedPullDefaults.BookThresholdScaleBoost
            } else {
                DampedPullDefaults.ThresholdScaleBoost
            }
        } else {
            1f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "DampedScale"
    )

    val baseRotation = when (direction) {
        DampedPullDirection.Up -> 0f
        DampedPullDirection.Down -> 180f
        DampedPullDirection.Left -> 270f
        DampedPullDirection.Right -> 90f
    }
    val arrowRotationState = animateFloatAsState(
        targetValue = if (isThresholdReached) baseRotation + 180f else baseRotation,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "DampedArrowRotation"
    )

    val surfaceColor by animateColorAsState(
        targetValue = if (isThresholdReached) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f)
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "DampedSurfaceColor"
    )

    val contentColor by animateColorAsState(
        targetValue = if (isThresholdReached) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.primary
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "DampedContentColor"
    )

    val activeShadowProgress by animateFloatAsState(
        targetValue = if (isThresholdReached) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "DampedShadowProgress"
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        ) + scaleIn(
            initialScale = DampedPullDefaults.RestScale,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        ),
        exit = fadeOut(
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        ) + scaleOut(
            targetScale = DampedPullDefaults.RestScale,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        ),
        modifier = modifier.graphicsLayer {
            val rawProgress = progressProvider()
            val clamped = rawProgress.coerceIn(0f, 1f)
            val offsetDp = if (visible) {
                val baseOffset = (1f - clamped) * DampedPullDefaults.BaseOffsetDp
                val elasticOvershoot = if (rawProgress > 1f) {
                    (rawProgress - 1f) * DampedPullDefaults.ElasticOvershootGain
                } else {
                    0f
                }
                val netOffset = baseOffset - elasticOvershoot
                if (isPositiveEdge) netOffset else -netOffset
            } else {
                if (isPositiveEdge) DampedPullDefaults.HiddenOffsetDp else -DampedPullDefaults.HiddenOffsetDp
            }
            if (isVertical) {
                translationY = offsetDp.dp.toPx()
                translationX = 0f
            } else {
                translationX = offsetDp.dp.toPx()
                translationY = 0f
            }
            val continuousScale = if (rawProgress > DampedPullDefaults.ActiveScaleThreshold) {
                DampedPullDefaults.PullingScaleBase + clamped * DampedPullDefaults.PullingScaleSpan
            } else {
                DampedPullDefaults.RestScale
            }
            val scale = continuousScale * thresholdScaleBoostState.value
            scaleX = scale
            scaleY = scale
        }
    ) {
        if (latestOnRenderedChange != null) {
            DisposableEffect(Unit) {
                latestOnRenderedChange?.invoke(true)
                onDispose { latestOnRenderedChange?.invoke(false) }
            }
        }
        if (bookTarget != null) {
            DampedPullBookCapsule(
                bookTarget = bookTarget,
                progressProvider = progressProvider,
                isVertical = isVertical,
                isThresholdReached = isThresholdReached,
                arrowRotationProvider = { arrowRotationState.value },
                surfaceColor = surfaceColor,
                contentColor = contentColor,
                activeShadowProgress = activeShadowProgress
            )
        } else {
            DampedPullChapterBadge(
                progressProvider = progressProvider,
                isThresholdReached = isThresholdReached,
                arrowRotationProvider = { arrowRotationState.value },
                surfaceColor = surfaceColor,
                contentColor = contentColor,
                activeShadowProgress = activeShadowProgress
            )
        }
    }
}

@Composable
private fun DampedPullBookCapsule(
    bookTarget: DampedPullBookTarget,
    progressProvider: () -> Float,
    isVertical: Boolean,
    isThresholdReached: Boolean,
    arrowRotationProvider: () -> Float,
    surfaceColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    activeShadowProgress: Float
) {
    val capsuleShape = RoundedCornerShape(DampedPullDefaults.BookCapsuleCornerRadius)
    val actionLabel = stringResource(
        when {
            bookTarget.isNext && isThresholdReached -> R.string.reader_pull_release_next_book
            bookTarget.isNext -> R.string.reader_pull_next_book
            isThresholdReached -> R.string.reader_pull_release_prev_book
            else -> R.string.reader_pull_prev_book
        }
    )
    val titleColor = if (isThresholdReached) contentColor else MaterialTheme.colorScheme.onSurface
    val eyebrowColor = if (isThresholdReached) {
        contentColor.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = capsuleShape,
        color = surfaceColor,
        tonalElevation = if (isThresholdReached) DampedPullDefaults.ElevationActive else DampedPullDefaults.ElevationRest,
        modifier = Modifier
            .padding(16.dp)
            .aperireDropShadow(shape = capsuleShape, level = AperireShadowLevel.Panel, alpha = 1f - activeShadowProgress)
            .aperireDropShadow(shape = capsuleShape, level = AperireShadowLevel.Floating, alpha = activeShadowProgress)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(start = 10.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)
        ) {
            Box(
                modifier = Modifier.size(DampedPullDefaults.BookProgressSize),
                contentAlignment = Alignment.Center
            ) {
                CircularWavyProgressIndicator(
                    progress = { progressProvider().coerceIn(0f, 1f) },
                    color = contentColor,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f),
                    modifier = Modifier.size(DampedPullDefaults.BookProgressSize)
                )
                Icon(
                    imageVector = Icons.Default.KeyboardArrowUp,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier
                        .size(DampedPullDefaults.BookArrowSize)
                        .graphicsLayer { rotationZ = arrowRotationProvider() }
                )
            }

            BookCoverArtwork(
                title = bookTarget.title,
                bookId = bookTarget.bookId,
                coverPath = bookTarget.coverPath,
                shape = RoundedCornerShape(DampedPullDefaults.BookCoverCornerRadius),
                showSpineLine = false,
                enforceAspectRatio = false,
                modifier = Modifier.size(
                    width = DampedPullDefaults.BookCoverWidth,
                    height = DampedPullDefaults.BookCoverHeight
                )
            )

            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.widthIn(
                    max = if (isVertical) {
                        DampedPullDefaults.BookTextMaxWidthVertical
                    } else {
                        DampedPullDefaults.BookTextMaxWidthHorizontal
                    }
                )
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = eyebrowColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = bookTarget.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun DampedPullChapterBadge(
    progressProvider: () -> Float,
    isThresholdReached: Boolean,
    arrowRotationProvider: () -> Float,
    surfaceColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    activeShadowProgress: Float
) {
    Surface(
        shape = CircleShape,
        color = surfaceColor,
        tonalElevation = if (isThresholdReached) DampedPullDefaults.ElevationActive else DampedPullDefaults.ElevationRest,
        modifier = Modifier
            .padding(16.dp)
            .aperireDropShadow(shape = CircleShape, level = AperireShadowLevel.Panel, alpha = 1f - activeShadowProgress)
            .aperireDropShadow(shape = CircleShape, level = AperireShadowLevel.Floating, alpha = activeShadowProgress)
    ) {
        Box(
            modifier = Modifier
                .size(DampedPullDefaults.ContainerSize)
                .padding(DampedPullDefaults.ContainerPadding),
            contentAlignment = Alignment.Center
        ) {
            CircularWavyProgressIndicator(
                progress = { progressProvider().coerceIn(0f, 1f) },
                color = contentColor,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f),
                modifier = Modifier.size(DampedPullDefaults.ProgressSize)
            )
            Icon(
                imageVector = Icons.Default.KeyboardArrowUp,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier
                    .size(DampedPullDefaults.ArrowSize)
                    .graphicsLayer { rotationZ = arrowRotationProvider() }
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun DampedPullIndicatorPullingPreview() {
    AperireTheme {
        Box(modifier = Modifier.padding(24.dp)) {
            DampedPullIndicator(
                progressProvider = { 0.75f },
                visible = true,
                direction = DampedPullDirection.Down
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun DampedPullIndicatorThresholdReachedPreview() {
    AperireTheme {
        Box(modifier = Modifier.padding(24.dp)) {
            DampedPullIndicator(
                progressProvider = { 1.2f },
                visible = true,
                direction = DampedPullDirection.Up
            )
        }
    }
}
