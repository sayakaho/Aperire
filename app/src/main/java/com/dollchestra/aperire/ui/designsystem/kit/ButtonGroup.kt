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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.ButtonGroup as M3ButtonGroup
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme

// =============================================================================
// 形状计算与核心规范
// =============================================================================

/**
 * MD3E 连结按钮组形状计算（首项、末项与中间项自适应切分外圆角与内直角）。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun connectedButtonShapes(index: Int, count: Int): ToggleButtonShapes = when {
    count <= 1 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
    index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
    index == count - 1 -> ButtonGroupDefaults.connectedTrailingButtonShapes()
    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
}

/**
 * 按钮组展现形式规范枚举。
 */
enum class ButtonGroupVariant {
    /** 连结按键组：按钮紧密相连无缝隙，轮廓自适应切分，适用于固定互斥选项。 */
    Connected,

    /** 标准按键组：独立药丸胶囊，按 MD3E 标准间距（8dp）水平排列，具备邻项联动挤压动效。 */
    Standard,

    /** 水平滚动胶囊按键组：横向滑动承载药丸胶囊，适用于长文本或动态多项。 */
    Scrollable
}

/**
 * 按钮组单项数据契约。
 */
data class ButtonGroupItem(
    val label: String,
    val icon: ImageVector? = null,
    val enabled: Boolean = true
)

// =============================================================================
// Scope DSL
// =============================================================================

/**
 * 按钮组构建作用域 DSL。
 */
class ButtonGroupScope {
    internal val items = mutableListOf<ButtonGroupItemData>()

    /**
     * 添加单个按键项。
     */
    fun item(
        label: String,
        selected: Boolean,
        onClick: () -> Unit,
        icon: ImageVector? = null,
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
                enabled = enabled,
                weight = weight,
                key = key
            )
        )
    }

    /**
     * 批量添加按键项。
     */
    fun <T> items(
        items: List<T>,
        isSelected: (T) -> Boolean,
        onSelect: (T) -> Unit,
        label: (T) -> String,
        icon: ((T) -> ImageVector?)? = null,
        enabled: (T) -> Boolean = { true },
        key: ((T) -> Any)? = null
    ) {
        items.forEach { data ->
            item(
                label = label(data),
                selected = isSelected(data),
                onClick = { onSelect(data) },
                icon = icon?.invoke(data),
                enabled = enabled(data),
                key = key?.invoke(data)
            )
        }
    }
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

// =============================================================================
// 高层 ButtonGroup 组件与重载
// =============================================================================

/**
 * 通用 Material 3 Expressive 按钮组。
 */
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

/**
 * 泛型数据驱动的 [ButtonGroup]。
 */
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
    itemLabel: @Composable (T) -> String = { it.toString() }
) {
    val itemDataList = items.map { item ->
        ButtonGroupItemData(
            label = itemLabel(item),
            selected = item == selectedItem,
            onClick = { onItemSelected(item) },
            icon = itemIcon?.invoke(item),
            enabled = enabled
        )
    }
    ButtonGroupContainer(
        items = itemDataList,
        modifier = modifier,
        title = title,
        variant = variant,
        minItemWidth = minItemWidth
    )
}

/**
 * 索引驱动的 [ButtonGroup]。
 */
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
    val itemDataList = items.mapIndexed { index, item ->
        ButtonGroupItemData(
            label = item.label,
            selected = index == selectedIndex,
            onClick = { onSelectIndex(index) },
            icon = item.icon,
            enabled = enabled && item.enabled
        )
    }
    ButtonGroupContainer(
        items = itemDataList,
        modifier = modifier,
        title = title,
        variant = variant,
        minItemWidth = minItemWidth
    )
}

// =============================================================================
// 底层布局容器与渲染
// =============================================================================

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
    val containerColor = MaterialTheme.colorScheme.surfaceBright
    val contentColor = MaterialTheme.colorScheme.onSurface
    val selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
    val selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer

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
                .height(44.dp)

            val stableKey = item.key ?: (index to item.label)
            val interactionSource = remember(stableKey) { MutableInteractionSource() }

            ToggleButton(
                checked = item.selected,
                onCheckedChange = { if (item.enabled) item.onClick() },
                shapes = shapes,
                interactionSource = interactionSource,
                enabled = item.enabled,
                colors = ToggleButtonDefaults.toggleButtonColors(
                    containerColor = containerColor,
                    contentColor = contentColor,
                    checkedContainerColor = selectedContainerColor,
                    checkedContentColor = selectedContentColor,
                    disabledContainerColor = containerColor.copy(alpha = 0.38f),
                    disabledContentColor = contentColor.copy(alpha = 0.38f)
                ),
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

/**
 * 泛型数据驱动的标准药丸胶囊按钮组行布局。
 */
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
    val itemDataList = items.map { item ->
        ButtonGroupItemData(
            label = itemLabel(item),
            selected = item == selectedItem,
            onClick = { onItemSelected(item) },
            icon = itemIcon?.invoke(item),
            customIcon = customIcon?.let { { it(item) } },
            enabled = enabled
        )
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
internal fun StandardButtonGroupRow(
    items: List<ButtonGroupItemData>,
    scrollable: Boolean = false,
    expandedRatio: Float = ButtonGroupDefaults.ExpandedRatio,
    minItemWidth: Dp? = null,
    modifier: Modifier = Modifier
) {
    val containerColor = MaterialTheme.colorScheme.surfaceBright
    val contentColor = MaterialTheme.colorScheme.onSurface
    val selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
    val selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer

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
                        val stableKey = item.key ?: (index to item.label)
                        val interactionSource = remember(stableKey) { MutableInteractionSource() }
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

                        ToggleButton(
                            checked = item.selected,
                            onCheckedChange = { if (item.enabled) item.onClick() },
                            modifier = itemModifier,
                            interactionSource = interactionSource,
                            enabled = item.enabled,
                            contentPadding = compressionLimit,
                            colors = ToggleButtonDefaults.toggleButtonColors(
                                containerColor = containerColor,
                                contentColor = contentColor,
                                checkedContainerColor = selectedContainerColor,
                                checkedContentColor = selectedContentColor,
                                disabledContainerColor = containerColor.copy(alpha = 0.38f),
                                disabledContentColor = contentColor.copy(alpha = 0.38f)
                            )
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
                                overflow = TextOverflow.Visible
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

