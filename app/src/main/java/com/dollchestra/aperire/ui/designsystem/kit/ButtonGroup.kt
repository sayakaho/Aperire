package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.material3.ButtonGroup as M3ButtonGroup
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import kotlin.math.roundToInt

// region 1. 入口与契约

object AperireButtonGroupDefaults {
    val ItemHeight: Dp = 40.dp
    val IdealHorizontalPadding: Dp = 20.dp
    val IdealStartPaddingWithIcon: Dp = 16.dp
    val MinHorizontalPadding: Dp = 6.dp
}

private val ZeroContentPadding = PaddingValues(0.dp)

enum class ButtonGroupVariant {
    Connected,
    Standard,
    Scrollable,
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> ButtonGroup(
    items: List<T>,
    selectedItem: T?,
    onItemSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    variant: ButtonGroupVariant = ButtonGroupVariant.Connected,
    enabled: Boolean = true,
    itemEnabled: (T) -> Boolean = { true },
    minItemWidth: Dp? = null,
    itemIcon: ((T) -> ImageVector?)? = null,
    customIcon: (@Composable (T) -> Unit)? = null,
    itemLabel: @Composable (T) -> String = { it.toString() },
) {
    val labels = items.map { itemLabel(it) }
    val itemDataList = remember(items, selectedItem, enabled, labels) {
        items.mapIndexed { index, item ->
            ButtonGroupItemData(
                label = labels[index],
                selected = item == selectedItem,
                onClick = { onItemSelected(item) },
                icon = itemIcon?.invoke(item),
                customIcon = customIcon?.let { { it(item) } },
                enabled = enabled && itemEnabled(item),
                key = item,
            )
        }
    }
    ButtonGroupContainer(
        items = itemDataList,
        modifier = modifier,
        title = title,
        variant = variant,
        minItemWidth = minItemWidth,
    )
}

/** 按 [orderedItems] 物理顺序自动判定左右滑切方向的受控转场容器，供 `ButtonGroup` 驱动的内容区统一复用。 */
@Composable
fun <T> DirectionalSwitchContent(
    targetState: T,
    orderedItems: List<T>,
    modifier: Modifier = Modifier,
    slideRatio: Float = MotionTokens.DefaultSlideRatio,
    clip: Boolean = true,
    contentKey: (T) -> Any = { it ?: Unit },
    label: String = "directional_switch_content",
    content: @Composable (T) -> Unit,
) {
    AnimatedContent(
        targetState = targetState,
        transitionSpec = {
            val direction = MotionTokens.resolveSlideDirection(
                orderedItems = orderedItems,
                initial = initialState,
                target = targetState,
            )
            MotionTokens.horizontalSlideTransition(
                direction = direction,
                slideRatio = slideRatio,
                clip = clip,
            )
        },
        contentKey = contentKey,
        label = label,
        modifier = modifier,
    ) { state ->
        content(state)
    }
}

/** 将 [ButtonGroup] 与 [DirectionalSwitchContent] 组合为一体式模式切换容器。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> ButtonGroupSwitcher(
    items: List<T>,
    selectedItem: T,
    onItemSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    variant: ButtonGroupVariant = ButtonGroupVariant.Connected,
    enabled: Boolean = true,
    itemEnabled: (T) -> Boolean = { true },
    minItemWidth: Dp? = null,
    contentSpacing: Dp = AperireListSpacing.BlockGap,
    slideRatio: Float = MotionTokens.DefaultSlideRatio,
    clip: Boolean = true,
    buttonGroupModifier: Modifier = Modifier.fillMaxWidth(),
    contentModifier: Modifier = Modifier.fillMaxWidth(),
    itemIcon: ((T) -> ImageVector?)? = null,
    customIcon: (@Composable (T) -> Unit)? = null,
    itemLabel: @Composable (T) -> String = { it.toString() },
    contentKey: (T) -> Any = { it ?: Unit },
    content: @Composable (T) -> Unit,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(contentSpacing),
    ) {
        ButtonGroup(
            items = items,
            selectedItem = selectedItem,
            onItemSelected = onItemSelected,
            title = title,
            variant = variant,
            enabled = enabled,
            itemEnabled = itemEnabled,
            minItemWidth = minItemWidth,
            itemIcon = itemIcon,
            customIcon = customIcon,
            itemLabel = itemLabel,
            modifier = buttonGroupModifier,
        )
        DirectionalSwitchContent(
            targetState = selectedItem,
            orderedItems = items,
            slideRatio = slideRatio,
            clip = clip,
            contentKey = contentKey,
            modifier = contentModifier,
            content = content,
        )
    }
}

// endregion

// region 2. 内部渲染实现

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ButtonGroupContainer(
    items: List<ButtonGroupItemData>,
    modifier: Modifier = Modifier,
    title: String? = null,
    variant: ButtonGroupVariant = ButtonGroupVariant.Connected,
    minItemWidth: Dp? = null,
) {
    if (items.isEmpty()) return

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (!title.isNullOrEmpty()) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 4.dp),
            )
        }

        when (variant) {
            ButtonGroupVariant.Connected -> {
                ConnectedButtonGroupRow(items = items, minItemWidth = minItemWidth)
            }
            ButtonGroupVariant.Standard -> {
                StandardButtonGroupRow(items = items, scrollable = false, minItemWidth = minItemWidth)
            }
            ButtonGroupVariant.Scrollable -> {
                StandardButtonGroupRow(items = items, scrollable = true, minItemWidth = minItemWidth)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConnectedButtonGroupRow(
    items: List<ButtonGroupItemData>,
    minItemWidth: Dp? = null,
) {
    val count = items.size
    val haptic = LocalHapticFeedback.current
    val toggleColors = defaultButtonGroupColors()

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        items.forEachIndexed { index, item ->
            val shapes = connectedButtonShapes(index, count)
            val weight = if (item.weight.isNaN()) 1f else item.weight

            val itemModifier = Modifier
                .then(if (minItemWidth != null) Modifier.defaultMinSize(minWidth = minItemWidth) else Modifier)
                .weight(weight)
                .height(AperireButtonGroupDefaults.ItemHeight)

            val stableKey = item.key ?: index
            val interactionSource = remember(stableKey, item.label) { MutableInteractionSource() }

            ToggleButton(
                checked = item.selected,
                onCheckedChange = {
                    if (item.enabled) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        item.onClick()
                    }
                },
                shapes = shapes,
                interactionSource = interactionSource,
                enabled = item.enabled,
                contentPadding = ZeroContentPadding,
                colors = toggleColors,
                modifier = itemModifier,
            ) {
                ButtonGroupItemContent(item = item, softWrap = true)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StandardButtonGroupRow(
    items: List<ButtonGroupItemData>,
    scrollable: Boolean = false,
    expandedRatio: Float = ButtonGroupDefaults.ExpandedRatio,
    minItemWidth: Dp? = null,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val toggleColors = defaultButtonGroupColors()

    val content: @Composable (Modifier) -> Unit = { groupModifier ->
        M3ButtonGroup(
            overflowIndicator = {},
            expandedRatio = expandedRatio,
            horizontalArrangement = ButtonGroupDefaults.HorizontalArrangement,
            modifier = groupModifier,
        ) {
            items.forEachIndexed { index, item ->
                customItem(
                    buttonGroupContent = {
                        val stableKey = item.key ?: index
                        val interactionSource = remember(stableKey, item.label) { MutableInteractionSource() }
                        val hasAnyIcon = item.icon != null || item.customIcon != null
                        val idealStart = if (hasAnyIcon) {
                            AperireButtonGroupDefaults.IdealStartPaddingWithIcon
                        } else {
                            AperireButtonGroupDefaults.IdealHorizontalPadding
                        }
                        val idealEnd = AperireButtonGroupDefaults.IdealHorizontalPadding
                        // 将压缩预算对齐到可弹性收缩的留白余量，保证相邻挤压时先吸收留白而不截断文本
                        val compressionLimit = PaddingValues(
                            start = (idealStart - AperireButtonGroupDefaults.MinHorizontalPadding).coerceAtLeast(0.dp),
                            end = (idealEnd - AperireButtonGroupDefaults.MinHorizontalPadding).coerceAtLeast(0.dp),
                        )
                        val itemModifier = Modifier
                            .animateWidth(interactionSource = interactionSource, compressionLimit = compressionLimit)
                            .then(
                                if (minItemWidth != null) {
                                    Modifier.defaultMinSize(minWidth = minItemWidth)
                                } else {
                                    Modifier
                                },
                            )
                            .then(
                                if (!item.weight.isNaN()) {
                                    Modifier.weight(item.weight)
                                } else {
                                    Modifier
                                },
                            )
                            .height(AperireButtonGroupDefaults.ItemHeight)

                        ToggleButton(
                            checked = item.selected,
                            onCheckedChange = {
                                if (item.enabled) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    item.onClick()
                                }
                            },
                            modifier = itemModifier,
                            interactionSource = interactionSource,
                            enabled = item.enabled,
                            contentPadding = ZeroContentPadding,
                            colors = toggleColors,
                        ) {
                            ButtonGroupItemContent(item = item, softWrap = false)
                        }
                    },
                    menuContent = {},
                )
            }
        }
    }

    if (scrollable) {
        val scrollState = rememberScrollState()
        Row(modifier = modifier.horizontalScroll(scrollState)) {
            content(Modifier)
        }
    } else {
        content(modifier)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun defaultButtonGroupColors() = ToggleButtonDefaults.toggleButtonColors(
    containerColor = MaterialTheme.colorScheme.surfaceBright,
    contentColor = MaterialTheme.colorScheme.onSurface,
    checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
    checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    disabledContainerColor = MaterialTheme.colorScheme.surfaceBright.copy(alpha = 0.12f),
    disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ButtonGroupItemContent(
    item: ButtonGroupItemData,
    softWrap: Boolean,
) {
    val hasAnyIcon = item.icon != null || item.customIcon != null
    val idealStart = if (hasAnyIcon) {
        AperireButtonGroupDefaults.IdealStartPaddingWithIcon
    } else {
        AperireButtonGroupDefaults.IdealHorizontalPadding
    }
    FlexiblePaddingContent(
        idealStartPadding = idealStart,
        idealEndPadding = AperireButtonGroupDefaults.IdealHorizontalPadding,
        minHorizontalPadding = AperireButtonGroupDefaults.MinHorizontalPadding,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (item.customIcon != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(ToggleButtonDefaults.IconSize),
                ) {
                    item.customIcon.invoke()
                }
                Spacer(modifier = Modifier.width(ToggleButtonDefaults.IconSpacing))
            } else if (item.icon != null) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    modifier = Modifier.size(ToggleButtonDefaults.IconSize),
                )
                Spacer(modifier = Modifier.width(ToggleButtonDefaults.IconSpacing))
            }
            Text(
                text = item.label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (item.selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                softWrap = softWrap,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 优先收缩左右留白而非压缩文本的弹性容器：静止态上报含理想留白的自然宽度，
 * 当外框被挤压或字重加粗时优先吃掉两侧留白，仅在触及 [minHorizontalPadding] 底线后才约束内部内容。
 */
@Composable
private fun FlexiblePaddingContent(
    idealStartPadding: Dp,
    idealEndPadding: Dp,
    minHorizontalPadding: Dp,
    content: @Composable () -> Unit,
) {
    Layout(content = content) { measurables, constraints ->
        val idealStartPx = idealStartPadding.roundToPx()
        val idealEndPx = idealEndPadding.roundToPx()
        val minPadPx = minHorizontalPadding.roundToPx()

        val contentMaxWidth = resolveFlexibleContentMaxWidth(
            availableMaxWidth = constraints.maxWidth,
            hasBoundedWidth = constraints.hasBoundedWidth,
            minPaddingPx = minPadPx,
        )
        val placeable = measurables.first().measure(
            constraints.copy(minWidth = 0, maxWidth = contentMaxWidth),
        )
        val (layoutWidth, startOffset) = resolveFlexibleHorizontalLayout(
            availableMinWidth = constraints.minWidth,
            availableMaxWidth = constraints.maxWidth,
            hasBoundedWidth = constraints.hasBoundedWidth,
            contentWidth = placeable.width,
            idealStartPx = idealStartPx,
            idealEndPx = idealEndPx,
        )
        val layoutHeight = constraints.constrainHeight(placeable.height)
        layout(layoutWidth, layoutHeight) {
            placeable.placeRelative(
                x = startOffset,
                y = (layoutHeight - placeable.height) / 2,
            )
        }
    }
}

// endregion

// region 3. 辅助契约与形状计算

internal fun resolveFlexibleContentMaxWidth(
    availableMaxWidth: Int,
    hasBoundedWidth: Boolean,
    minPaddingPx: Int,
): Int = if (hasBoundedWidth) {
    (availableMaxWidth - minPaddingPx * 2).coerceAtLeast(0)
} else {
    Constraints.Infinity
}

internal fun resolveFlexibleHorizontalLayout(
    availableMinWidth: Int,
    availableMaxWidth: Int,
    hasBoundedWidth: Boolean,
    contentWidth: Int,
    idealStartPx: Int,
    idealEndPx: Int,
): Pair<Int, Int> {
    val idealTotal = idealStartPx + idealEndPx
    val desiredWidth = contentWidth + idealTotal
    val layoutWidth = if (hasBoundedWidth) {
        desiredWidth.coerceIn(availableMinWidth, availableMaxWidth)
    } else {
        desiredWidth.coerceAtLeast(availableMinWidth)
    }
    val extraSpace = (layoutWidth - contentWidth).coerceAtLeast(0)
    val startOffset = if (idealTotal > 0) {
        (extraSpace.toFloat() * idealStartPx / idealTotal).roundToInt()
    } else {
        extraSpace / 2
    }
    return layoutWidth to startOffset
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun connectedButtonShapes(index: Int, count: Int): ToggleButtonShapes = when {
    count <= 1 -> ToggleButtonDefaults.shapes()
    index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
    index == count - 1 -> ButtonGroupDefaults.connectedTrailingButtonShapes()
    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
}

internal data class ButtonGroupItemData(
    val label: String,
    val selected: Boolean,
    val onClick: () -> Unit,
    val icon: ImageVector? = null,
    val customIcon: (@Composable () -> Unit)? = null,
    val enabled: Boolean = true,
    val weight: Float = Float.NaN,
    val key: Any? = null,
)

// endregion

@Preview(name = "Connected Button Group - Normal", showBackground = true)
@Composable
private fun ConnectedButtonGroupPreview() {
    AperireTheme {
        var selectedMode by remember { mutableStateOf(DarkModePreference.System) }
        Box(modifier = Modifier.padding(16.dp)) {
            ButtonGroup(
                items = DarkModePreference.entries,
                selectedItem = selectedMode,
                onItemSelected = { selectedMode = it },
                title = "显示模式",
                variant = ButtonGroupVariant.Connected,
                itemIcon = {
                    when (it) {
                        DarkModePreference.System -> Icons.Default.SettingsBrightness
                        DarkModePreference.Light -> Icons.Default.LightMode
                        DarkModePreference.Dark -> Icons.Default.DarkMode
                    }
                },
                itemLabel = {
                    when (it) {
                        DarkModePreference.System -> "自动"
                        DarkModePreference.Light -> "浅色"
                        DarkModePreference.Dark -> "深色"
                    }
                },
            )
        }
    }
}

@Preview(name = "Standard Button Group - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun StandardButtonGroupDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        val options = remember { listOf("默认", "紧凑", "舒缓") }
        var selected by remember { mutableStateOf("紧凑") }
        Box(modifier = Modifier.padding(16.dp)) {
            ButtonGroup(
                items = options,
                selectedItem = selected,
                onItemSelected = { selected = it },
                title = "阅读排版",
                variant = ButtonGroupVariant.Standard,
            )
        }
    }
}
