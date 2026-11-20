package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.ButtonGroup as M3ButtonGroup
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme

object AperireButtonGroupDefaults {
    val ItemHeight: Dp = 40.dp
}

enum class ButtonGroupVariant {
    Connected,
    Standard,
    Scrollable
}

data class ButtonGroupItem(
    val label: String,
    val icon: ImageVector? = null,
    val enabled: Boolean = true
)

class ButtonGroupScope {
    internal val items = mutableListOf<ButtonGroupItemData>()

    fun item(
        label: String,
        selected: Boolean,
        onClick: () -> Unit,
        icon: ImageVector? = null,
        customIcon: (@Composable () -> Unit)? = null,
        enabled: Boolean = true,
        weight: Float = Float.NaN,
        key: Any? = null
    ) {
        items.add(
            ButtonGroupItemData(
                label = label,
                selected = selected,
                onClick = onClick,
                icon = icon,
                customIcon = customIcon,
                enabled = enabled,
                weight = weight,
                key = key
            )
        )
    }

    fun <T> items(
        items: List<T>,
        isSelected: (T) -> Boolean,
        onSelect: (T) -> Unit,
        label: (T) -> String,
        icon: ((T) -> ImageVector?)? = null,
        customIcon: (@Composable (T) -> Unit)? = null,
        enabled: (T) -> Boolean = { true },
        key: ((T) -> Any)? = null
    ) {
        items.forEach { data ->
            item(
                label = label(data),
                selected = isSelected(data),
                onClick = { onSelect(data) },
                icon = icon?.invoke(data),
                customIcon = customIcon?.let { { it(data) } },
                enabled = enabled(data),
                key = key?.invoke(data)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ButtonGroup(
    modifier: Modifier = Modifier,
    title: String? = null,
    variant: ButtonGroupVariant = ButtonGroupVariant.Connected,
    minItemWidth: Dp? = null,
    content: ButtonGroupScope.() -> Unit
) {
    val scope = ButtonGroupScope().apply(content)
    ButtonGroupContainer(
        items = scope.items,
        modifier = modifier,
        title = title,
        variant = variant,
        minItemWidth = minItemWidth
    )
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
    minItemWidth: Dp? = null,
    itemIcon: ((T) -> ImageVector?)? = null,
    customIcon: (@Composable (T) -> Unit)? = null,
    itemLabel: @Composable (T) -> String = { it.toString() }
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
                enabled = enabled,
                key = item
            )
        }
    }
    ButtonGroupContainer(
        items = itemDataList,
        modifier = modifier,
        title = title,
        variant = variant,
        minItemWidth = minItemWidth
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ButtonGroup(
    items: List<ButtonGroupItem>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    variant: ButtonGroupVariant = ButtonGroupVariant.Connected,
    enabled: Boolean = true,
    minItemWidth: Dp? = null
) {
    val itemDataList = remember(items, selectedIndex, enabled) {
        items.mapIndexed { index, item ->
            ButtonGroupItemData(
                label = item.label,
                selected = index == selectedIndex,
                onClick = { onSelectIndex(index) },
                icon = item.icon,
                enabled = enabled && item.enabled,
                key = item
            )
        }
    }
    ButtonGroupContainer(
        items = itemDataList,
        modifier = modifier,
        title = title,
        variant = variant,
        minItemWidth = minItemWidth
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> StandardButtonGroupRow(
    items: List<T>,
    selectedItem: T?,
    onItemSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    expandedRatio: Float = ButtonGroupDefaults.ExpandedRatio,
    scrollable: Boolean = false,
    enabled: Boolean = true,
    minItemWidth: Dp? = null,
    itemIcon: ((T) -> ImageVector?)? = null,
    customIcon: (@Composable (T) -> Unit)? = null,
    itemLabel: @Composable (T) -> String = { it.toString() }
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
                enabled = enabled,
                key = item
            )
        }
    }
    StandardButtonGroupRow(
        items = itemDataList,
        scrollable = scrollable,
        expandedRatio = expandedRatio,
        minItemWidth = minItemWidth,
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ButtonGroupContainer(
    items: List<ButtonGroupItemData>,
    modifier: Modifier = Modifier,
    title: String? = null,
    variant: ButtonGroupVariant = ButtonGroupVariant.Connected,
    minItemWidth: Dp? = null
) {
    if (items.isEmpty()) return

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (!title.isNullOrEmpty()) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 4.dp)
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
    minItemWidth: Dp? = null
) {
    val count = items.size
    val haptic = LocalHapticFeedback.current
    val containerColor = MaterialTheme.colorScheme.surfaceBright
    val contentColor = MaterialTheme.colorScheme.onSurface
    val selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
    val selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer

    val toggleColors = ToggleButtonDefaults.toggleButtonColors(
        containerColor = containerColor,
        contentColor = contentColor,
        checkedContainerColor = selectedContainerColor,
        checkedContentColor = selectedContentColor,
        disabledContainerColor = containerColor.copy(alpha = 0.12f),
        disabledContentColor = contentColor.copy(alpha = 0.38f)
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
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
                colors = toggleColors,
                modifier = itemModifier
            ) {
                if (item.customIcon != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(ToggleButtonDefaults.IconSize)
                    ) {
                        item.customIcon.invoke()
                    }
                    Spacer(modifier = Modifier.width(ToggleButtonDefaults.IconSpacing))
                } else if (item.icon != null) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = null,
                        modifier = Modifier.size(ToggleButtonDefaults.IconSize)
                    )
                    Spacer(modifier = Modifier.width(ToggleButtonDefaults.IconSpacing))
                }
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (item.selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun StandardButtonGroupRow(
    items: List<ButtonGroupItemData>,
    scrollable: Boolean = false,
    expandedRatio: Float = ButtonGroupDefaults.ExpandedRatio,
    minItemWidth: Dp? = null,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val containerColor = MaterialTheme.colorScheme.surfaceBright
    val contentColor = MaterialTheme.colorScheme.onSurface
    val selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
    val selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer

    val toggleColors = ToggleButtonDefaults.toggleButtonColors(
        containerColor = containerColor,
        contentColor = contentColor,
        checkedContainerColor = selectedContainerColor,
        checkedContentColor = selectedContentColor,
        disabledContainerColor = containerColor.copy(alpha = 0.12f),
        disabledContentColor = contentColor.copy(alpha = 0.38f)
    )

    val content: @Composable (Modifier) -> Unit = { groupModifier ->
        M3ButtonGroup(
            overflowIndicator = {},
            expandedRatio = expandedRatio,
            horizontalArrangement = ButtonGroupDefaults.HorizontalArrangement,
            modifier = groupModifier
        ) {
            items.forEachIndexed { index, item ->
                customItem(
                    buttonGroupContent = {
                        val stableKey = item.key ?: index
                        val interactionSource = remember(stableKey, item.label) { MutableInteractionSource() }
                        val hasAnyIcon = item.icon != null || item.customIcon != null
                        val compressionLimit = if (hasAnyIcon) {
                            ButtonDefaults.ButtonWithIconContentPadding
                        } else {
                            ButtonDefaults.ContentPadding
                        }
                        val itemModifier = Modifier
                            .animateWidth(interactionSource = interactionSource, compressionLimit = compressionLimit)
                            .then(
                                if (minItemWidth != null) {
                                    Modifier.defaultMinSize(minWidth = minItemWidth)
                                } else {
                                    Modifier
                                }
                            )
                            .then(
                                if (!item.weight.isNaN()) {
                                    Modifier.weight(item.weight)
                                } else {
                                    Modifier
                                }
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
                            contentPadding = compressionLimit,
                            colors = toggleColors
                        ) {
                            if (item.customIcon != null) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.size(ToggleButtonDefaults.IconSize)
                                ) {
                                    item.customIcon.invoke()
                                }
                                Spacer(modifier = Modifier.width(ToggleButtonDefaults.IconSpacing))
                            } else if (item.icon != null) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(ToggleButtonDefaults.IconSize)
                                )
                                Spacer(modifier = Modifier.width(ToggleButtonDefaults.IconSpacing))
                            }
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (item.selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    menuContent = {}
                )
            }
        }
    }

    if (scrollable) {
        val scrollState = rememberScrollState()
        Row(
            modifier = modifier.horizontalScroll(scrollState)
        ) {
            content(Modifier)
        }
    } else {
        content(modifier)
    }
}

// region 4. 辅助契约与形状计算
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
    val key: Any? = null
)
// endregion

@Preview(name = "Connected Button Group - Normal", showBackground = true)
@Composable
private fun ConnectedButtonGroupPreview() {
    AperireTheme {
        var selectedIndex by remember { mutableIntStateOf(0) }
        Box(modifier = Modifier.padding(16.dp)) {
            ButtonGroup(
                title = "显示模式",
                variant = ButtonGroupVariant.Connected
            ) {
                item(label = "自动", selected = selectedIndex == 0, onClick = { selectedIndex = 0 }, icon = Icons.Default.SettingsBrightness)
                item(label = "浅色", selected = selectedIndex == 1, onClick = { selectedIndex = 1 }, icon = Icons.Default.LightMode)
                item(label = "深色", selected = selectedIndex == 2, onClick = { selectedIndex = 2 }, icon = Icons.Default.DarkMode)
            }
        }
    }
}

@Preview(name = "Standard Button Group - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun StandardButtonGroupDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        var selectedIndex by remember { mutableIntStateOf(1) }
        Box(modifier = Modifier.padding(16.dp)) {
            ButtonGroup(
                title = "阅读排版",
                variant = ButtonGroupVariant.Standard
            ) {
                item(label = "默认", selected = selectedIndex == 0, onClick = { selectedIndex = 0 })
                item(label = "紧凑", selected = selectedIndex == 1, onClick = { selectedIndex = 1 })
                item(label = "舒缓", selected = selectedIndex == 2, onClick = { selectedIndex = 2 })
            }
        }
    }
}
