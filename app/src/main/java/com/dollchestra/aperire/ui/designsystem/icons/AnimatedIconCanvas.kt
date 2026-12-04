package com.dollchestra.aperire.ui.designsystem.icons

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens

internal const val ICON_VIEWPORT_SIZE = 24f
internal const val ICON_STROKE_WIDTH = 1.9f
internal const val ICON_ACTIVE_STROKE_WIDTH = 2.05f

private const val UNFOLD_RISE_MS = 140
private val UnfoldSpringSpec = spring<Float>(
    dampingRatio = 0.76f,
    stiffness = 300f,
)
private val PulseRiseSpec = tween<Float>(
    durationMillis = UNFOLD_RISE_MS,
    easing = MotionTokens.M3DecelerateEasing,
)
private val PulseSettleSpec = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = 320f,
)

/**
 * 矢量动效图标的统一动画通道，所有值仅在 Canvas Draw 阶段读取以保持零重组。
 *
 * - [progress]: 0f = 未选中，1f = 选中（平滑收敛，驱动结构展开、填色与姿态过渡）
 * - [emphasis]: 0f -> 1f -> 0f 的单次触发强调波（驱动回顶复点或选中瞬间的局部回弹/波纹）
 */
@Stable
class AnimatedIconState internal constructor(
    private val progressState: State<Float>,
    private val emphasisAnimatable: Animatable<Float, *>,
) {
    val progress: Float
        get() = progressState.value.coerceIn(0f, 1f)

    val rawProgress: Float
        get() = progressState.value

    val emphasis: Float
        get() = emphasisAnimatable.value.coerceIn(0f, 1f)
}

@Composable
fun rememberAnimatedIconState(
    isSelected: Boolean,
    pulseTick: Int = 0,
): AnimatedIconState {
    val progressState = animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = UnfoldSpringSpec,
        label = "animated_icon_progress",
    )
    val emphasis = remember { Animatable(0f) }
    var initialized by remember { mutableStateOf(false) }
    var wasSelected by remember { mutableStateOf(isSelected) }

    LaunchedEffect(isSelected) {
        if (initialized && isSelected && !wasSelected) {
            emphasis.snapTo(0f)
            emphasis.animateTo(1f, PulseRiseSpec)
            emphasis.animateTo(0f, PulseSettleSpec)
        } else if (!isSelected) {
            emphasis.animateTo(0f, PulseSettleSpec)
        }
        initialized = true
        wasSelected = isSelected
    }

    LaunchedEffect(pulseTick) {
        if (pulseTick > 0) {
            emphasis.animateTo(1f, PulseRiseSpec)
            emphasis.animateTo(0f, PulseSettleSpec)
        }
    }

    return remember(progressState, emphasis) {
        AnimatedIconState(
            progressState = progressState,
            emphasisAnimatable = emphasis,
        )
    }
}

/**
 * 在标准 `24×24` 矢量坐标系中绘制单层 Canvas 图标，彻底规避多层 `graphicsLayer` 嵌套闪烁。
 */
@Composable
internal fun AnimatedVectorIconCanvas(
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    drawIcon: DrawScope.() -> Unit,
) {
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics {
            this.contentDescription = contentDescription
            this.role = Role.Image
        }
    } else {
        Modifier
    }
    Canvas(
        modifier = modifier
            .then(semanticsModifier)
            .size(size),
    ) {
        val sx = this.size.width / ICON_VIEWPORT_SIZE
        val sy = this.size.height / ICON_VIEWPORT_SIZE
        scale(scaleX = sx, scaleY = sy, pivot = Offset.Zero) {
            drawIcon()
        }
    }
}

internal fun segmentProgress(progress: Float, start: Float, end: Float): Float {
    if (end <= start) return if (progress >= end) 1f else 0f
    return ((progress - start) / (end - start)).coerceIn(0f, 1f)
}

internal fun Color.withMultipliedAlpha(factor: Float): Color =
    copy(alpha = (alpha * factor).coerceIn(0f, 1f))
