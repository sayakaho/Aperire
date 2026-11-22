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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.domain.reader.DampedPullDirection
import com.dollchestra.aperire.domain.reader.DampedPullStep
import com.dollchestra.aperire.domain.reader.DampedPullTracker
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow

private val INDICATOR_EDGE_MARGIN = 32.dp
private const val BASE_OFFSET_DP = 28f
private const val ELASTIC_OVERSHOOT_GAIN = 12f
private const val HIDDEN_OFFSET_DP = 36f
private val CONTAINER_SIZE = 56.dp
private val CONTAINER_PADDING = 6.dp
private val PROGRESS_SIZE = 44.dp
private val ARROW_SIZE = 20.dp
private val ELEVATION_ACTIVE = 10.dp
private val ELEVATION_REST = 6.dp

@Stable
class DampedPullController(
    private val tracker: DampedPullTracker = DampedPullTracker()
) {
    var isVisible by mutableStateOf(false)
        private set

    var progress by mutableFloatStateOf(0f)
        private set

    var direction by mutableStateOf(DampedPullDirection.Up)
        private set

    fun onPullDelta(
        rawDeltaPx: Float,
        pullDirection: DampedPullDirection,
        thresholdPx: Float,
        onBoundaryHaptic: () -> Unit
    ): DampedPullStep {
        val step = tracker.onPullDelta(rawDeltaPx, pullDirection, thresholdPx)
        isVisible = step.isActive
        progress = step.progress
        direction = step.direction
        if (step.shouldTriggerBoundaryHaptic) {
            onBoundaryHaptic()
        }
        return step
    }

    fun onRelease(
        isRtl: Boolean = false,
        onTurnHaptic: () -> Unit,
        onPrevChapter: () -> Unit,
        onNextChapter: () -> Unit
    ): Boolean {
        val triggeredDirection = tracker.onRelease()
        isVisible = false
        progress = 0f
        if (triggeredDirection != null) {
            onTurnHaptic()
            if (triggeredDirection.isNextChapter(isRtl)) {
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
    }
}

@Composable
fun BoxScope.DampedPullOverlay(
    controller: DampedPullController,
    modifier: Modifier = Modifier
) {
    val dir = controller.direction
    val alignment = when (dir) {
        DampedPullDirection.Down -> Alignment.TopCenter
        DampedPullDirection.Up -> Alignment.BottomCenter
        DampedPullDirection.Right -> Alignment.CenterStart
        DampedPullDirection.Left -> Alignment.CenterEnd
    }
    val edgePaddingModifier = when (dir) {
        DampedPullDirection.Down -> Modifier.statusBarsPadding().padding(top = INDICATOR_EDGE_MARGIN)
        DampedPullDirection.Up -> Modifier.navigationBarsPadding().padding(bottom = INDICATOR_EDGE_MARGIN)
        DampedPullDirection.Right -> Modifier.padding(start = INDICATOR_EDGE_MARGIN)
        DampedPullDirection.Left -> Modifier.padding(end = INDICATOR_EDGE_MARGIN)
    }

    DampedPullIndicator(
        progress = controller.progress,
        visible = controller.isVisible,
        direction = dir,
        modifier = modifier
            .align(alignment)
            .then(edgePaddingModifier)
    )
}

@Composable
fun DampedPullIndicator(
    progress: Float,
    visible: Boolean,
    direction: DampedPullDirection,
    modifier: Modifier = Modifier
) {
    val isThresholdReached = progress >= 1f
    val isVertical = direction.isVertical
    val isPositiveEdge = direction.isPositiveEdge

    val scaleFactor by animateFloatAsState(
        targetValue = when {
            isThresholdReached -> 1.12f
            progress > 0.05f -> 0.90f + progress.coerceIn(0f, 1f) * 0.10f
            else -> 0.85f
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
    val targetRotation = if (isThresholdReached) baseRotation + 180f else baseRotation
    val arrowRotation by animateFloatAsState(
        targetValue = targetRotation,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "DampedArrowRotation"
    )

    val visualOffsetDp by animateFloatAsState(
        targetValue = if (visible) {
            val baseOffset = (1f - progress.coerceIn(0f, 1f)) * BASE_OFFSET_DP
            val elasticOvershoot = if (progress > 1f) (progress - 1f) * ELASTIC_OVERSHOOT_GAIN else 0f
            val netOffset = baseOffset - elasticOvershoot
            if (isPositiveEdge) netOffset else -netOffset
        } else {
            if (isPositiveEdge) HIDDEN_OFFSET_DP else -HIDDEN_OFFSET_DP
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "DampedOffset"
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
            initialScale = 0.85f,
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
            targetScale = 0.85f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        ),
        modifier = modifier.graphicsLayer {
            if (isVertical) {
                translationY = visualOffsetDp.dp.toPx()
                translationX = 0f
            } else {
                translationX = visualOffsetDp.dp.toPx()
                translationY = 0f
            }
            scaleX = scaleFactor
            scaleY = scaleFactor
        }
    ) {
        Surface(
            shape = CircleShape,
            color = surfaceColor,
            tonalElevation = if (isThresholdReached) ELEVATION_ACTIVE else ELEVATION_REST,
            modifier = Modifier
                .padding(16.dp)
                .aperireDropShadow(
                    shape = CircleShape,
                    level = AperireShadowLevel.Panel,
                    alpha = 1f - activeShadowProgress
                )
                .aperireDropShadow(
                    shape = CircleShape,
                    level = AperireShadowLevel.Floating,
                    alpha = activeShadowProgress
                )
        ) {
            Box(
                modifier = Modifier
                    .size(CONTAINER_SIZE)
                    .padding(CONTAINER_PADDING),
                contentAlignment = Alignment.Center
            ) {
                CircularWavyProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    color = contentColor,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f),
                    modifier = Modifier.size(PROGRESS_SIZE)
                )
                Icon(
                    imageVector = Icons.Default.KeyboardArrowUp,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier
                        .size(ARROW_SIZE)
                        .graphicsLayer {
                            rotationZ = arrowRotation
                        }
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun DampedPullIndicatorPullingPreview() {
    AperireTheme {
        Box(modifier = Modifier.padding(24.dp)) {
            DampedPullIndicator(
                progress = 0.75f,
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
                progress = 1.2f,
                visible = true,
                direction = DampedPullDirection.Up
            )
        }
    }
}
