package com.dollchestra.aperire.ui.reader.shell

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.theme.AperireTheme

/**
 * 阻尼拉动切章方向枚举。
 */
enum class DampedPullDirection {
    /** 触底向上拉动（进下一章，居中靠底）。 */
    Up,

    /** 触顶向下拉动（退上一章，居中靠顶）。 */
    Down,

    /** 触右边缘向左拉动（进下一章，垂直居中靠右）。 */
    Left,

    /** 触左边缘向右拉动（退上一章，垂直居中靠左）。 */
    Right
}

/**
 * 阻尼切章拉动进度指示器。
 *
 * 采用 Material 3 Expressive [CircularWavyProgressIndicator] 波浪环形指示器，
 * 在绘制阶段（Draw-Phase）通过 `graphicsLayer` 实时更新平移、缩放与旋转，避免频繁重组；
 * 支持四向阻尼位移跟随，跨越 100% 触发阈值时触发回弹缩放与箭头 180° 翻转。
 */
@Composable
fun DampedPullIndicator(
    progress: Float,
    visible: Boolean,
    direction: DampedPullDirection,
    modifier: Modifier = Modifier
) {
    val isThresholdReached = progress >= 1f
    val isVertical = direction == DampedPullDirection.Up || direction == DampedPullDirection.Down
    val isPositiveEdge = direction == DampedPullDirection.Up || direction == DampedPullDirection.Left

    // 临界点弹跳与缩放 (SnappyToggle / BouncyInteractive)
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

    // 箭头基准旋转角度与跨阈值 180° 翻转动画 (KeyboardArrowUp 默认朝上 0°)
    // Up: 初始朝上 (0°) -> 达到阈值翻转朝下 (180°)
    // Down: 初始朝下 (180°) -> 达到阈值翻转朝上 (360°)
    // Left: 初始朝左 (270°) -> 达到阈值翻转朝右 (450°)
    // Right: 初始朝右 (90°) -> 达到阈值翻转朝左 (270°)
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

    // 阻尼动态弹性位移 (根据拉动轴向与方向计算)
    val visualOffsetDp by animateFloatAsState(
        targetValue = if (visible) {
            val baseOffset = (1f - progress.coerceIn(0f, 1f)) * 28f
            val elasticOvershoot = if (progress > 1f) (progress - 1f) * 12f else 0f
            val netOffset = baseOffset - elasticOvershoot
            if (isPositiveEdge) netOffset else -netOffset
        } else {
            if (isPositiveEdge) 36f else -36f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "DampedOffset"
    )

    // 跨过阈值后的容器与内容色彩动态跃迁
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
            tonalElevation = if (isThresholdReached) 10.dp else 6.dp,
            shadowElevation = if (isThresholdReached) 12.dp else 8.dp,
            modifier = Modifier.padding(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .padding(6.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularWavyProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    color = contentColor,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f),
                    modifier = Modifier.size(44.dp)
                )
                Icon(
                    imageVector = Icons.Default.KeyboardArrowUp,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier
                        .size(20.dp)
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
