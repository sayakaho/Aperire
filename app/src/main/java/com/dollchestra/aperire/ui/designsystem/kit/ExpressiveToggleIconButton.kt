package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressiveToggleIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tooltip: String? = null,
    enabled: Boolean = true,
) {
    val haptic = LocalHapticFeedback.current
    val buttonContent: @Composable (Modifier) -> Unit = { buttonModifier ->
        IconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
            enabled = enabled,
            modifier = buttonModifier
        ) {
            Crossfade(
                targetState = icon to contentDescription,
                animationSpec = MotionTokens.SmoothPlacementFloat,
                label = "expressive_toggle_icon"
            ) { (targetIcon, targetDescription) ->
                Icon(
                    imageVector = targetIcon,
                    contentDescription = targetDescription
                )
            }
        }
    }

    if (!tooltip.isNullOrEmpty()) {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
            tooltip = {
                PlainTooltip {
                    Text(tooltip)
                }
            },
            state = rememberTooltipState(),
            modifier = modifier
        ) {
            buttonContent(Modifier)
        }
    } else {
        buttonContent(modifier)
    }
}

@Preview(name = "Expressive Toggle Icon Button", showBackground = true)
@Composable
private fun ExpressiveToggleIconButtonPreview() {
    AperireTheme {
        Row(modifier = Modifier.padding(16.dp)) {
            ExpressiveToggleIconButton(
                icon = Icons.Default.LightMode,
                contentDescription = "Light Mode",
                onClick = {},
                tooltip = "切换模式"
            )
            ExpressiveToggleIconButton(
                icon = Icons.Default.DarkMode,
                contentDescription = "Dark Mode",
                onClick = {},
                tooltip = "切换模式"
            )
        }
    }
}
