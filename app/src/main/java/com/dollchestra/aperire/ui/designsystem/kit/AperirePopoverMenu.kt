package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow

enum class AperireMenuItemVariant {
    Default,
    Destructive
}

enum class PopoverDirection {
    Auto,
    Above,
    Below
}

enum class ResolvedPopoverPlacement {
    Above,
    Below
}

enum class PopoverAlignment {
    Start,
    Center,
    End
}

@Composable
fun AperirePopoverMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    direction: PopoverDirection = PopoverDirection.Auto,
    alignment: PopoverAlignment = PopoverAlignment.Center,
    width: Dp = 260.dp,
    gap: Dp = 8.dp,
    maxHeight: Dp = 320.dp,
    header: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    if (LocalInspectionMode.current && !expanded) return

    val density = LocalDensity.current
    var resolvedPlacement by remember {
        mutableStateOf(
            if (direction == PopoverDirection.Above) ResolvedPopoverPlacement.Above else ResolvedPopoverPlacement.Below
        )
    }

    val expandedStates = remember { MutableTransitionState(false) }
    expandedStates.targetState = expanded

    if (!expandedStates.currentState && !expandedStates.targetState) return

    val transition = rememberTransition(expandedStates, label = "aperire_popover_transition")

    val scale by transition.animateFloat(
        transitionSpec = {
            if (false isTransitioningTo true) {
                MotionTokens.bouncyInteractive()
            } else {
                MotionTokens.smoothPlacement()
            }
        },
        label = "popover_scale"
    ) { isExp ->
        if (isExp) 1f else 0.82f
    }

    val alpha by transition.animateFloat(
        transitionSpec = {
            if (false isTransitioningTo true) {
                tween(durationMillis = 80, easing = MotionTokens.M3DecelerateEasing)
            } else {
                tween(durationMillis = 120, easing = MotionTokens.M3AccelerateEasing)
            }
        },
        label = "popover_alpha"
    ) { isExp ->
        if (isExp) 1f else 0f
    }

    val currentOnDismissRequest by rememberUpdatedState(onDismissRequest)
    val currentPlacementResolved by rememberUpdatedState { p: ResolvedPopoverPlacement ->
        if (p != resolvedPlacement) {
            resolvedPlacement = p
        }
    }

    val shadowLevel = AperireShadowLevel.Panel
    val positionProvider = remember(direction, alignment, gap, density) {
        val gapPx = with(density) { gap.roundToPx() }
        val bleedHorizontalPx = with(density) { shadowLevel.bleedHorizontal.roundToPx() }
        val bleedTopPx = with(density) { shadowLevel.bleedTop.roundToPx() }
        val bleedBottomPx = with(density) { shadowLevel.bleedBottom.roundToPx() }
        AperireAnchorPositionProvider(
            direction = direction,
            alignment = alignment,
            gapPx = gapPx,
            bleedHorizontalPx = bleedHorizontalPx,
            bleedTopPx = bleedTopPx,
            bleedBottomPx = bleedBottomPx,
            onPlacementResolved = { currentPlacementResolved(it) }
        )
    }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = currentOnDismissRequest,
        properties = PopupProperties(
            focusable = expanded,
            dismissOnClickOutside = expanded
        )
    ) {
        // 外层承接缩放与透明度离屏层并预留阴影安全留白，避免 Popup 窗口与 alpha 离屏层裁切 2D 阴影。
        Box(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                    this.transformOrigin = if (resolvedPlacement == ResolvedPopoverPlacement.Above) {
                        TransformOrigin(0.5f, 1f)
                    } else {
                        TransformOrigin(0.5f, 0f)
                    }
                }
                .padding(shadowLevel.bleedInsets)
        ) {
            Surface(
                shape = ExpressiveShapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp,
                border = BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                ),
                modifier = modifier
                    .width(width)
                    .aperireDropShadow(shape = ExpressiveShapes.large, level = shadowLevel)
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            ) {
                if (title != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 38.dp)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .padding(top = 4.dp, bottom = 6.dp)
                    )
                } else if (header != null) {
                    header()
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxHeight)
                        .verticalScroll(rememberScrollState()),
                    content = content
                )

                if (footer != null) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .padding(top = 6.dp, bottom = 4.dp)
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        footer()
                    }
                }
            }
        }
        }
    }
}

@Composable
fun AperireMenuItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    variant: AperireMenuItemVariant = AperireMenuItemVariant.Default,
    enabled: Boolean = true
) {
    val haptic = LocalHapticFeedback.current
    val currentOnClick by rememberUpdatedState(onClick)
    val containerColor = if (selected) MaterialTheme.colorScheme.tertiaryContainer else Color.Transparent
    val contentColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        selected -> MaterialTheme.colorScheme.onTertiaryContainer
        variant == AperireMenuItemVariant.Destructive -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }
    val fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .clip(ExpressiveShapes.medium)
            .background(containerColor)
            .clickable(enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                currentOnClick()
            }
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        if (leadingIcon != null) {
            CompositionLocalProvider(LocalContentColor provides contentColor) {
                Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                    leadingIcon()
                }
            }
        }

        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = fontWeight,
            color = contentColor,
            modifier = Modifier.weight(1f)
        )

        if (trailingContent != null) {
            trailingContent()
        }
    }
}

@Composable
fun AperireMenuAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    tint: Color = MaterialTheme.colorScheme.primary,
    enabled: Boolean = true
) {
    val haptic = LocalHapticFeedback.current
    val currentOnClick by rememberUpdatedState(onClick)
    val contentColor = if (enabled) tint else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .padding(horizontal = 6.dp)
            .clip(ExpressiveShapes.small)
            .clickable(enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                currentOnClick()
            }
            .padding(horizontal = 10.dp)
    ) {
        if (leadingIcon != null) {
            CompositionLocalProvider(LocalContentColor provides contentColor) {
                Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                    leadingIcon()
                }
            }
        }

        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            modifier = Modifier.weight(1f)
        )

        if (trailingContent != null) {
            trailingContent()
        }
    }
}

// region 4. 几何计算与落点裁决算法
private class AperireAnchorPositionProvider(
    private val direction: PopoverDirection,
    private val alignment: PopoverAlignment,
    private val gapPx: Int,
    private val bleedHorizontalPx: Int,
    private val bleedTopPx: Int,
    private val bleedBottomPx: Int,
    private val onPlacementResolved: (ResolvedPopoverPlacement) -> Unit
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val cardWidth = (popupContentSize.width - bleedHorizontalPx * 2).coerceAtLeast(0)
        val cardHeight = (popupContentSize.height - bleedTopPx - bleedBottomPx).coerceAtLeast(0)

        val desiredCardX = when (alignment) {
            PopoverAlignment.Start -> anchorBounds.left
            PopoverAlignment.Center -> anchorBounds.left + (anchorBounds.width - cardWidth) / 2
            PopoverAlignment.End -> anchorBounds.right - cardWidth
        }
        val x = (desiredCardX - bleedHorizontalPx)
            .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))

        val spaceAbove = (anchorBounds.top - gapPx).coerceAtLeast(0)
        val spaceBelow = (windowSize.height - anchorBounds.bottom - gapPx).coerceAtLeast(0)

        val fitsAbove = spaceAbove >= cardHeight
        val fitsBelow = spaceBelow >= cardHeight

        val placement = when (direction) {
            PopoverDirection.Auto -> {
                if (fitsBelow) {
                    ResolvedPopoverPlacement.Below
                } else if (fitsAbove) {
                    ResolvedPopoverPlacement.Above
                } else if (spaceAbove > spaceBelow) {
                    ResolvedPopoverPlacement.Above
                } else {
                    ResolvedPopoverPlacement.Below
                }
            }
            PopoverDirection.Above -> {
                if (fitsAbove || spaceAbove >= spaceBelow) {
                    ResolvedPopoverPlacement.Above
                } else {
                    ResolvedPopoverPlacement.Below
                }
            }
            PopoverDirection.Below -> {
                if (fitsBelow || spaceBelow >= spaceAbove) {
                    ResolvedPopoverPlacement.Below
                } else {
                    ResolvedPopoverPlacement.Above
                }
            }
        }

        onPlacementResolved(placement)

        val desiredCardY = when (placement) {
            ResolvedPopoverPlacement.Above -> anchorBounds.top - cardHeight - gapPx
            ResolvedPopoverPlacement.Below -> anchorBounds.bottom + gapPx
        }
        val y = (desiredCardY - bleedTopPx)
            .coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0))

        return IntOffset(x, y)
    }
}
// endregion
