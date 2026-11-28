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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
    val ContainerSize = 56.dp
    val ContainerPadding = 6.dp
    val ProgressSize = 44.dp
    val ArrowSize = 20.dp
    val ElevationActive = 10.dp
    val ElevationRest = 6.dp
}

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
        DampedPullDirection.Down -> Modifier.statusBarsPadding().padding(top = DampedPullDefaults.IndicatorEdgeMargin)
        DampedPullDirection.Up -> Modifier.navigationBarsPadding().padding(bottom = DampedPullDefaults.IndicatorEdgeMargin)
        DampedPullDirection.Right -> Modifier.padding(start = DampedPullDefaults.IndicatorEdgeMargin)
        DampedPullDirection.Left -> Modifier.padding(end = DampedPullDefaults.IndicatorEdgeMargin)
    }

    DampedPullIndicator(
        progressProvider = { controller.progress },
        visible = controller.isVisible,
        direction = dir,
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
    modifier: Modifier = Modifier
) {
    val isThresholdReached by remember(progressProvider) {
        derivedStateOf { progressProvider() >= 1f }
    }
    val isVertical = direction.isVertical
    val isPositiveEdge = direction.isPositiveEdge

    val thresholdScaleBoostState = animateFloatAsState(
        targetValue = if (isThresholdReached) DampedPullDefaults.ThresholdScaleBoost else 1f,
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
        Surface(
            shape = CircleShape,
            color = surfaceColor,
            tonalElevation = if (isThresholdReached) {
                DampedPullDefaults.ElevationActive
            } else {
                DampedPullDefaults.ElevationRest
            },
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
                        .graphicsLayer {
                            rotationZ = arrowRotationState.value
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
