package com.dollchestra.aperire.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material3.ButtonGroup as M3ButtonGroup

// =============================================================================
// 形状计算与核心规范
// =============================================================================

/**
 * MD3E 连结按钮组形状计算（根据首项、末项与中间项动态切分外圆角与内直角/小圆角）。
 *
 * @param index 当前按键项在按钮组中的索引（0-based）
 * @param count 按钮组中的总按键数量
 * @return 对应的 [ToggleButtonShapes] 形状组合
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
    /**
     * 连结按键组：按钮之间紧密相连无缝隙，首末项与中间项自适应轮廓形变裁切，
     * 默认横向填满并等分权重，适用于 2~3 个固定互斥选项（如主题模式、翻页模式等）。
     */
    Connected,

    /**
     * 标准按键组：每个按钮为独立药丸胶囊，按 MD3E 标准间距（8dp）水平排列，
     * 原生具备按压挤压与邻项压缩联动物理动效。
     */
    Standard,

    /**
     * 水平滚动胶囊按键组：在水平滑动容器中承载标准药丸胶囊按键组，
     * 适用于 4 个以上选项、长文本或动态分类标签（如调色板风格列表）。
     */
    Scrollable
}

/**
 * 按钮组简单数据项契约。
 *
 * @property label 按钮展示的文本标签
 * @property icon 可选的前置矢量图标
 * @property enabled 该按键项是否可交互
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
 * [ButtonGroup] 内容构建作用域 DSL。
 *
 * 负责收集独立按键项定义并配置其选中状态、图标、权重与点击回调。
 */
class ButtonGroupScope {
    internal val items = mutableListOf<ButtonGroupItemData>()

    /**
     * 添加单个按键项。
     *
     * @param label 按键文本标签
     * @param selected 当前项是否处于激活选中状态
     * @param onClick 用户点击该按键时的回调
     * @param icon 可选的前置图标
     * @param enabled 是否处于可用交互状态
     * @param weight 水平分配权重（默认为 Float.NaN，连结按键组下默认为等分 1f）
     */
    fun item(
        label: String,
        selected: Boolean,
        onClick: () -> Unit,
        icon: ImageVector? = null,
        enabled: Boolean = true,
        weight: Float = Float.NaN
    ) {
        items.add(
            ButtonGroupItemData(
                label = label,
                selected = selected,
                onClick = onClick,
                icon = icon,
                enabled = enabled,
                weight = weight
            )
        )
    }

    /**
     * 批量添加按键项。
     *
     * @param items 数据实体列表
     * @param isSelected 判定项是否选中的回调函数
     * @param onSelect 用户选中项时的回调函数
     * @param label 项文本提取函数
     * @param icon 可选的项图标提取函数
     * @param enabled 项可用性提取函数
     */
    fun <T> items(
        items: List<T>,
        isSelected: (T) -> Boolean,
        onSelect: (T) -> Unit,
        label: (T) -> String,
        icon: ((T) -> ImageVector?)? = null,
        enabled: (T) -> Boolean = { true }
    ) {
        items.forEach { data ->
            item(
                label = label(data),
                selected = isSelected(data),
                onClick = { onSelect(data) },
                icon = icon?.invoke(data),
                enabled = enabled(data)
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
    val weight: Float = Float.NaN
)

// =============================================================================
// 高层 ButtonGroup 组件与重载
// =============================================================================

/**
 * 通用 Material 3 Expressive 按钮组（ButtonGroup）。
 *
 * 支持三种展现形态：[ButtonGroupVariant.Connected]（连结单选组）、
 * [ButtonGroupVariant.Standard]（独立胶囊组）与 [ButtonGroupVariant.Scrollable]（水平可滚动胶囊组）。
 *
 * 色彩由组件闭环自给：未选中项采用 [ColorScheme.surfaceBright] 配合 [ColorScheme.onSurface]；
 * 选中项 Shape Morphing 胶囊并高亮 [ColorScheme.primaryContainer]。
 *
 * @param modifier 外部布局修饰符
 * @param title 可选分组小标题，非空时在按钮组上方展示
 * @param variant 按钮组展现形态枚举
 * @param content 按钮组构建作用域 DSL
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ButtonGroup(
    modifier: Modifier = Modifier,
    title: String? = null,
    variant: ButtonGroupVariant = ButtonGroupVariant.Connected,
    content: ButtonGroupScope.() -> Unit
) {
    val scope = ButtonGroupScope().apply(content)
    ButtonGroupContainer(
        items = scope.items,
        modifier = modifier,
        title = title,
        variant = variant
    )
}

/**
 * 泛型数据驱动的 [ButtonGroup]。
 *
 * @param items 数据实体项列表
 * @param selectedItem 当前选中的数据项（为 null 时表示无选中项）
 * @param onItemSelected 用户轻触某项时的变动回调
 * @param modifier 外部布局修饰符
 * @param title 可选分组标题
 * @param variant 按钮组展现形态
 * @param enabled 全局交互开关
 * @param itemIcon 单项图标提取函数
 * @param itemLabel 单项文本标签提取函数（支持在 Composable 作用域内调用本地化字符串）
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
        variant = variant
    )
}

/**
 * 索引驱动的 [ButtonGroup]。
 *
 * @param items 按钮数据项契约列表
 * @param selectedIndex 当前选中项的索引（为 -1 时表示无选中项）
 * @param onSelectIndex 索引变更回调
 * @param modifier 外部布局修饰符
 * @param title 可选分组标题
 * @param variant 按钮组展现形态
 * @param enabled 全局交互开关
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
    enabled: Boolean = true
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
        variant = variant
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
    variant: ButtonGroupVariant = ButtonGroupVariant.Connected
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
                ConnectedButtonGroupRow(items = items)
            }
            ButtonGroupVariant.Standard -> {
                StandardButtonGroupRow(items = items, scrollable = false)
            }
            ButtonGroupVariant.Scrollable -> {
                StandardButtonGroupRow(items = items, scrollable = true)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConnectedButtonGroupRow(
    items: List<ButtonGroupItemData>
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

            ToggleButton(
                checked = item.selected,
                onCheckedChange = { if (item.enabled) item.onClick() },
                shapes = shapes,
                enabled = item.enabled,
                colors = ToggleButtonDefaults.toggleButtonColors(
                    containerColor = containerColor,
                    contentColor = contentColor,
                    checkedContainerColor = selectedContainerColor,
                    checkedContentColor = selectedContentColor,
                    disabledContainerColor = containerColor.copy(alpha = 0.38f),
                    disabledContentColor = contentColor.copy(alpha = 0.38f)
                ),
                modifier = Modifier
                    .weight(weight)
                    .height(44.dp)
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
 *
 * @param items 数据实体项列表
 * @param selectedItem 当前选中的数据项
 * @param onItemSelected 选中变动回调
 * @param modifier 外部布局修饰符
 * @param expandedRatio MD3E 扩展比率
 * @param scrollable 是否启用水平横向滑动容器
 * @param enabled 全局交互开关
 * @param itemIcon 矢量图标提取函数
 * @param customIcon 自定义图标 Composable 提取函数
 * @param itemLabel 文本标签提取函数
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
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun StandardButtonGroupRow(
    items: List<ButtonGroupItemData>,
    scrollable: Boolean = false,
    expandedRatio: Float = ButtonGroupDefaults.ExpandedRatio,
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
            items.forEach { item ->
                customItem(
                    buttonGroupContent = {
                        val interactionSource = remember { MutableInteractionSource() }
                        val hasAnyIcon = item.icon != null || item.customIcon != null
                        val compressionLimit = if (hasAnyIcon) {
                            ButtonDefaults.ButtonWithIconContentPadding
                        } else {
                            ButtonDefaults.ContentPadding
                        }
                        val itemModifier = Modifier
                            .animateWidth(interactionSource = interactionSource, compressionLimit = compressionLimit)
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
