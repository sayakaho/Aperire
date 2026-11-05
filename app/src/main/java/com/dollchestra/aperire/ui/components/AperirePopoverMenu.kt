package com.dollchestra.aperire.ui.components

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.dollchestra.aperire.ui.theme.ElevationTokens
import com.dollchestra.aperire.ui.theme.ExpressiveShapes

enum class AperireMenuItemVariant {
    Default,
    Destructive
}

/** 气泡浮层相对宿主锚点的展开方向策略 */
enum class PopoverDirection {
    Auto,
    Above,
    Below
}

/** 实际裁决并渲染的物理展开方向 */
enum class ResolvedPopoverPlacement {
    Above,
    Below
}

/** 气泡浮层相对宿主锚点的水平对齐策略 */
enum class PopoverAlignment {
    Start,
    Center,
    End
}

private class AperireAnchorPositionProvider(
    private val direction: PopoverDirection,
    private val alignment: PopoverAlignment,
    private val gapPx: Int,
    private val onAnchorWidthMeasured: (Int) -> Unit,
    private val onPlacementResolved: (ResolvedPopoverPlacement) -> Unit
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        onAnchorWidthMeasured(anchorBounds.width)

        val x = when (alignment) {
            PopoverAlignment.Start -> anchorBounds.left
            PopoverAlignment.Center -> anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2
            PopoverAlignment.End -> anchorBounds.right - popupContentSize.width
        }.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))

        val spaceAbove = (anchorBounds.top - gapPx).coerceAtLeast(0)
        val spaceBelow = (windowSize.height - anchorBounds.bottom - gapPx).coerceAtLeast(0)
        val contentHeight = popupContentSize.height

        val fitsAbove = spaceAbove >= contentHeight
        val fitsBelow = spaceBelow >= contentHeight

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

        val y = when (placement) {
            ResolvedPopoverPlacement.Above -> {
                (anchorBounds.top - contentHeight - gapPx).coerceIn(
                    0,
                    (windowSize.height - contentHeight).coerceAtLeast(0)
                )
            }
            ResolvedPopoverPlacement.Below -> {
                (anchorBounds.bottom + gapPx).coerceIn(
                    0,
                    (windowSize.height - contentHeight).coerceAtLeast(0)
                )
            }
        }

        return IntOffset(x, y)
    }
}

/**
 * Aperire 统一宿主锚定气泡弹层容器。
 *
 * 核心能力：
 * 1. 具备 [PopoverDirection.Auto] 智能空间探测与自动翻转 (Flip)，上下空间不足时自动调整；
 * 2. 动效源点 (TransformOrigin) 随实际裁决落点动态联动，视觉连贯；
 * 3. 宽度策略解耦：默认固定宽，支持按需一键开启 [matchAnchorWidth] 与宿主 100% 像素级等宽。
 */
@Composable
fun AperirePopoverMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    direction: PopoverDirection = PopoverDirection.Auto,
    alignment: PopoverAlignment = PopoverAlignment.Center,
    matchAnchorWidth: Boolean = false,
    width: Dp = 260.dp,
    gap: Dp = 8.dp,
    maxHeight: Dp = 320.dp,
    header: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    if (LocalInspectionMode.current && !expanded) return

    val density = LocalDensity.current
    var measuredAnchorWidthPx by remember { mutableIntStateOf(0) }
    var resolvedPlacement by remember {
        mutableStateOf(
            if (direction == PopoverDirection.Above) ResolvedPopoverPlacement.Above else ResolvedPopoverPlacement.Below
        )
    }

    val expandedStates = remember { MutableTransitionState(false) }
    LaunchedEffect(expanded) {
        expandedStates.targetState = expanded
    }

    if (!expandedStates.currentState && !expandedStates.targetState) return

    val transition = rememberTransition(expandedStates, label = "aperire_popover_transition")

    val scale by transition.animateFloat(
        transitionSpec = {
            if (false isTransitioningTo true) {
                spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            } else {
                spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            }
        },
        label = "popover_scale"
    ) { isExp ->
        if (isExp) 1f else 0.82f
    }

    val alpha by transition.animateFloat(
        transitionSpec = {
            if (false isTransitioningTo true) {
                tween(durationMillis = 80, easing = LinearOutSlowInEasing)
            } else {
                tween(durationMillis = 120, easing = FastOutLinearInEasing)
            }
        },
        label = "popover_alpha"
    ) { isExp ->
        if (isExp) 1f else 0f
    }

    val transformOrigin = remember(resolvedPlacement) {
        if (resolvedPlacement == ResolvedPopoverPlacement.Above) {
            TransformOrigin(0.5f, 1f) // 自宿主顶端向上弹起
        } else {
            TransformOrigin(0.5f, 0f) // 自宿主底端向下拉开
        }
    }

    val positionProvider = remember(direction, alignment, gap, density) {
        val gapPx = with(density) { gap.roundToPx() }
        AperireAnchorPositionProvider(
            direction = direction,
            alignment = alignment,
            gapPx = gapPx,
            onAnchorWidthMeasured = { w ->
                if (w > 0 && w != measuredAnchorWidthPx) {
                    measuredAnchorWidthPx = w
                }
            },
            onPlacementResolved = { p ->
                if (p != resolvedPlacement) {
                    resolvedPlacement = p
                }
            }
        )
    }

    val effectiveWidth = if (matchAnchorWidth && measuredAnchorWidthPx > 0) {
        with(density) { measuredAnchorWidthPx.toDp() }
    } else {
        width
    }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(
            focusable = expanded,
            dismissOnClickOutside = expanded
        )
    ) {
        Surface(
            shape = ExpressiveShapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = ElevationTokens.Dialog.tonal,
            shadowElevation = ElevationTokens.Dialog.shadow,
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f * alpha)
            ),
            modifier = modifier
                .width(effectiveWidth)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                    this.transformOrigin = transformOrigin
                }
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

/**
 * 弹出菜单/面板标准动作项。
 *
 * 规范项目 MD3E 胶囊内缩轻触几何（12dp 圆角），支持点击触感反馈、可选选中高亮（[selected]）与警示红（[variant]）。
 */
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
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor)
            .clickable(enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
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

/**
 * 专用于 Footer 的紧凑快捷动作项（支持单行或多行纵向堆叠）。
 */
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
    val contentColor = if (enabled) tint else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .padding(horizontal = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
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

/**
 * Aperire 统一材质样式下拉菜单。
 * 包装 Material 3 DropdownMenu，统一样式规范（Expressive 形状、surfaceContainerHigh 背景与 Dialog 海拔高度）。
 */
@Composable
fun AperireDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset.Zero,
    scrollState: ScrollState = rememberScrollState(),
    properties: PopupProperties = PopupProperties(focusable = true),
    shape: Shape = ExpressiveShapes.medium,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    tonalElevation: Dp = ElevationTokens.Dialog.tonal,
    shadowElevation: Dp = ElevationTokens.Dialog.shadow,
    border: BorderStroke? = BorderStroke(
        1.dp,
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    ),
    content: @Composable ColumnScope.() -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        offset = offset,
        scrollState = scrollState,
        properties = properties,
        shape = shape,
        containerColor = containerColor,
        tonalElevation = tonalElevation,
        shadowElevation = shadowElevation,
        border = border,
        content = content
    )
}



