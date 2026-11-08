package com.dollchestra.aperire.ui.reader.chrome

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
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme

/**
 * 阅读器跨画布共享的阻尼拉动切章响应式状态控制器。
 *
 * 委托领域层 [DampedPullTracker] 统一维护原始拉动距离、闭式双曲阻尼映射、
 * 0.85f 施密特触发迟滞回差与 500ms 切章防抖冷却，对外暴露 Compose 响应式状态供顶层 [DampedPullOverlay] 唯一消费。
 */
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
        onTurnHaptic: () -> Unit,
        onPrevChapter: () -> Unit,
        onNextChapter: () -> Unit
    ): Boolean {
        val triggeredDirection = tracker.onRelease()
        isVisible = false
        progress = 0f
        if (triggeredDirection != null) {
            onTurnHaptic()
            if (triggeredDirection.isNextChapter) {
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

/**
 * 顶层统一阻尼拉动切章指示器覆盖层，根据 [DampedPullController.direction] 自动映射四向对齐与系统栏安全边距。
 */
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
        DampedPullDirection.Down -> Modifier.statusBarsPadding().padding(top = 32.dp)
        DampedPullDirection.Up -> Modifier.navigationBarsPadding().padding(bottom = 32.dp)
        DampedPullDirection.Right -> Modifier.padding(start = 32.dp)
        DampedPullDirection.Left -> Modifier.padding(end = 32.dp)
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
    val isVertical = direction.isVertical
    val isPositiveEdge = direction.isPositiveEdge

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
