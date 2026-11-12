package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.designsystem.theme.DockShape
import com.dollchestra.aperire.ui.designsystem.theme.PillShape

/**
 * 悬浮导航与控制坞统一物理度量常量。
 */
object DockMetrics {
    /** 导航坞标准物理高度（58dp）。 */
    val Height: Dp = 58.dp

    /** 导航坞离屏幕底部/系统导航条（小白条）的标准悬浮间隙（12dp）。 */
    val BottomMargin: Dp = 12.dp

    /** 导航坞顶部与上方浮层之间的标准垂直间隙（12dp）。 */
    val ContentGap: Dp = 12.dp

    /** 导航坞与屏幕左右边缘的标准水平留白（12dp）。 */
    val HorizontalMargin: Dp = 12.dp
}

/**
 * Material 3 Expressive 标准悬浮胶囊外壳容器。
 *
 * 统一全应用悬浮 Dock 的几何轮廓（[DockShape]）、默认半透明表面色与物理海拔阴影。
 */
@Composable
fun FloatingDockSurface(
    modifier: Modifier = Modifier,
    shape: Shape = DockShape,
    color: Color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f),
    shadowElevation: Dp = 8.dp,
    content: @Composable () -> Unit
) {
    Surface(
        shape = shape,
        color = color,
        shadowElevation = shadowElevation,
        modifier = modifier.height(DockMetrics.Height)
    ) {
        content()
    }
}

/**
 * Material 3 Expressive 悬浮导航坞通用 Tab 胶囊项。
 *
 * 采用单浮点状态动画驱动，在 Draw 阶段直接插值背景色，消除重组开销；
 * 选中态触发文字水平展开与加粗。
 */
@Composable
fun ExpressiveDockTabItem(
    icon: ImageVector,
    title: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onPressDown: (() -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }

    val selectionProgressState = animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "dock_tab_selection"
    )

    val colors = MaterialTheme.colorScheme
    val activeBg = colors.secondaryContainer
    val inactiveBg = colors.surfaceContainerHighest.copy(alpha = 0f)
    val activeContent = colors.onSecondaryContainer
    val inactiveContent = colors.onSurfaceVariant

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(40.dp)
            .clip(PillShape)
            .drawBehind {
                val progress = selectionProgressState.value
                if (progress > 0f) {
                    drawRect(lerp(inactiveBg, activeBg, progress))
                }
            }
            .onPressDownPrewarm(onPressDown)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = if (isSelected) 16.dp else 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                painter = rememberVectorPainter(icon),
                contentDescription = title,
                tint = { lerp(inactiveContent, activeContent, selectionProgressState.value) },
                modifier = Modifier.size(22.dp)
            )

            AnimatedVisibility(
                visible = isSelected,
                enter = fadeIn() + expandHorizontally(),
                exit = fadeOut() + shrinkHorizontally()
            ) {
                Row {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = activeContent
                    )
                }
            }
        }
    }
}
