package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens

private const val TOGGLE_ICON_PRESS_SCALE = 0.86f
private const val TOGGLE_ICON_SWAP_MIN_SCALE = 0.62f
private const val TOGGLE_ICON_SWAP_ROTATION_DEG = 72f
private const val TOGGLE_ICON_ENTER_FADE_MS = 150
private const val TOGGLE_ICON_EXIT_MS = 120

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
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed) TOGGLE_ICON_PRESS_SCALE else 1f,
        animationSpec = MotionTokens.SnappyNoBounceFloat,
        label = "expressive_toggle_icon_press",
    )

    val buttonContent: @Composable (Modifier) -> Unit = { buttonModifier ->
        IconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
            enabled = enabled,
            interactionSource = interactionSource,
            modifier = buttonModifier
        ) {
            AnimatedContent(
                targetState = icon to contentDescription,
                contentKey = { it.first },
                transitionSpec = {
                    (fadeIn(tween(TOGGLE_ICON_ENTER_FADE_MS, easing = MotionTokens.M3DecelerateEasing)) +
                        scaleIn(
                            animationSpec = MotionTokens.iconPlayful(),
                            initialScale = TOGGLE_ICON_SWAP_MIN_SCALE,
                        )).togetherWith(
                        fadeOut(tween(TOGGLE_ICON_EXIT_MS, easing = MotionTokens.M3AccelerateEasing)) +
                            scaleOut(
                                animationSpec = tween(TOGGLE_ICON_EXIT_MS, easing = MotionTokens.M3AccelerateEasing),
                                targetScale = TOGGLE_ICON_SWAP_MIN_SCALE,
                            )
                    )
                },
                label = "expressive_toggle_icon"
            ) { (targetIcon, targetDescription) ->
                val rotationState = transition.animateFloat(
                    transitionSpec = {
                        if (EnterExitState.Visible isTransitioningTo EnterExitState.PostExit) {
                            tween(TOGGLE_ICON_EXIT_MS, easing = MotionTokens.M3AccelerateEasing)
                        } else {
                            MotionTokens.IconPlayfulFloat
                        }
                    },
                    label = "expressive_toggle_icon_rotation",
                ) { enterExit ->
                    when (enterExit) {
                        EnterExitState.PreEnter -> -TOGGLE_ICON_SWAP_ROTATION_DEG
                        EnterExitState.Visible -> 0f
                        EnterExitState.PostExit -> TOGGLE_ICON_SWAP_ROTATION_DEG
                    }
                }
                Icon(
                    imageVector = targetIcon,
                    contentDescription = targetDescription,
                    modifier = Modifier.graphicsLayer {
                        val scale = pressScaleState.value
                        scaleX = scale
                        scaleY = scale
                        rotationZ = rotationState.value
                    }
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
