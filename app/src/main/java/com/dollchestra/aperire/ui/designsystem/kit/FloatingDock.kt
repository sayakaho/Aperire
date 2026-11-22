package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.DockShape
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow

object DockMetrics {
    val Height: Dp = 58.dp
    val BottomMargin: Dp = 12.dp
    val ContentGap: Dp = 12.dp
    val HorizontalMargin: Dp = 12.dp
}

@Composable
fun FloatingDockSurface(
    modifier: Modifier = Modifier,
    shape: Shape = DockShape,
    color: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    shadowLevel: AperireShadowLevel? = AperireShadowLevel.Floating,
    content: @Composable () -> Unit
) {
    val shadowModifier = if (shadowLevel != null) {
        Modifier.aperireDropShadow(shape = shape, level = shadowLevel)
    } else {
        Modifier
    }
    Surface(
        shape = shape,
        color = color,
        modifier = modifier
            .height(DockMetrics.Height)
            .then(shadowModifier)
    ) {
        content()
    }
}

@Composable
fun ExpressiveDockTabItem(
    icon: ImageVector,
    title: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onPressDown: (() -> Unit)? = null,
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }

    val selectionProgressState = animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "dock_tab_selection"
    )

    val colors = MaterialTheme.colorScheme
    val activeBg = colors.secondaryContainer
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
                    drawRect(color = activeBg, alpha = progress)
                }
            }
            .onPressDownPrewarm(onPressDown)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = activeContent),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            )
            .padding(horizontal = 14.dp)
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
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = activeContent,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
    }
}

@Preview(name = "Floating Dock - Light", showBackground = true)
@Composable
private fun FloatingDockPreview() {
    AperireTheme {
        var selectedIndex by remember { mutableIntStateOf(0) }
        Box(modifier = Modifier.padding(16.dp)) {
            FloatingDockSurface {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 12.dp)
                ) {
                    ExpressiveDockTabItem(
                        icon = Icons.Default.Book,
                        title = "书架",
                        isSelected = selectedIndex == 0,
                        onClick = { selectedIndex = 0 }
                    )
                    ExpressiveDockTabItem(
                        icon = Icons.Default.History,
                        title = "足迹",
                        isSelected = selectedIndex == 1,
                        onClick = { selectedIndex = 1 }
                    )
                    ExpressiveDockTabItem(
                        icon = Icons.Default.Settings,
                        title = "设置",
                        isSelected = selectedIndex == 2,
                        onClick = { selectedIndex = 2 }
                    )
                }
            }
        }
    }
}

@Preview(name = "Floating Dock - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FloatingDockDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        var selectedIndex by remember { mutableIntStateOf(1) }
        Box(modifier = Modifier.padding(16.dp)) {
            FloatingDockSurface {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 12.dp)
                ) {
                    ExpressiveDockTabItem(
                        icon = Icons.Default.Book,
                        title = "书架",
                        isSelected = selectedIndex == 0,
                        onClick = { selectedIndex = 0 }
                    )
                    ExpressiveDockTabItem(
                        icon = Icons.Default.History,
                        title = "足迹",
                        isSelected = selectedIndex == 1,
                        onClick = { selectedIndex = 1 }
                    )
                }
            }
        }
    }
}
