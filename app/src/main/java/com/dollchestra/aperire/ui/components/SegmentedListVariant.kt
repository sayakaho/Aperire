@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.dollchestra.aperire.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.theme.PillShape
import kotlin.math.abs

// =============================================================================
// 常量
// =============================================================================

/** Material 3 规范中禁用状态的内容透明度。 */
private const val DisabledAlpha = 0.38f

/** 分段条目之间的纵向间距。 */
private val SegmentedItemSpacing = 2.dp

/** 独立（非分组）使用时的默认单项形状，等价于 `segmentedShape(0, 1)`。 */
private val StandaloneShape: CornerBasedShape = segmentedShape(0, 1)

/** 默认转场使用的弹簧规格（顶层持有，避免每次重组重复创建）。 */
private val TransitionFloatSpring = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow
)
private val TransitionOffsetSpring = spring<IntOffset>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow
)
private val TransitionSizeSpring = spring<IntSize>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow
)

// =============================================================================
// CompositionLocal 上下文与形状扩展
// =============================================================================

/**
 * 注入当前分段项动态 [ListItemShapes] 的 CompositionLocal。
 * 由 [SegmentedGroup] 依据子项索引与总数自动计算并注入，子条目自动继承。
 */
val LocalSegmentedListItemShapes = compositionLocalOf<ListItemShapes?> { null }

/**
 * 注入当前分段项基础切分圆角 [CornerBasedShape] 的 CompositionLocal。
 * 用于非 ListItem 组件（如 [SegmentedSliderItem]）自绘分段边界。
 */
val LocalSegmentedShape = compositionLocalOf<CornerBasedShape?> { null }

/**
 * 注入当前分段项容器底色的 CompositionLocal，默认为 [ColorScheme.surfaceBright]。
 */
val LocalSegmentedContainerColor = compositionLocalOf<Color?> { null }

/**
 * 获取当前分段项的标准容器底色（优先读取外层 [SegmentedGroup] 注入的 [LocalSegmentedContainerColor]，默认回退为 [ColorScheme.surfaceBright]）。
 */
@Composable
fun defaultSegmentedContainerColor(): Color =
    LocalSegmentedContainerColor.current ?: MaterialTheme.colorScheme.surfaceBright

// =============================================================================
// 内部通用工具
// =============================================================================

/**
 * 包装长按回调：触发时先执行 [HapticFeedbackType.LongPress] 物理微震动，再调用最新的 [onLongClick]。
 *
 * - 返回的 lambda 在 [onLongClick] 是否为空不变的前提下保持引用稳定（通过 [rememberUpdatedState] 读取最新回调），
 *   避免每次重组都分配新的闭包并触发下游重组；
 * - [onLongClick] 为空时返回 null，使下游组件不注册长按手势。
 */
@Composable
private fun rememberHapticLongClick(onLongClick: (() -> Unit)?): (() -> Unit)? {
    val haptic = LocalHapticFeedback.current
    val latest by rememberUpdatedState(onLongClick)
    val hasAction = onLongClick != null
    return remember(haptic, hasAction) {
        if (hasAction) {
            val action: () -> Unit = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                latest?.invoke()
            }
            action
        } else {
            null
        }
    }
}

/** 读取外层注入的分段形状，未处于 [SegmentedGroup] 内时回退为单项形状。 */
@Composable
private fun currentSegmentedShapes(): ListItemShapes =
    LocalSegmentedListItemShapes.current ?: segmentedListItemShapes(0, 1)

/** 在基础切分圆角上叠加 Expressive 交互形变（选中时变为胶囊）。 */
@Composable
private fun rememberExpressiveShapes(
    baseShape: CornerBasedShape,
    defaultShapes: ListItemShapes = ListItemDefaults.shapes()
): ListItemShapes = remember(baseShape, defaultShapes) {
    defaultShapes.copy(
        shape = baseShape,
        selectedShape = PillShape,
        focusedShape = baseShape,
        hoveredShape = baseShape,
        pressedShape = baseShape
    )
}

@Composable
private fun titleColor(enabled: Boolean): Color =
    if (enabled) MaterialTheme.colorScheme.onSurface
    else MaterialTheme.colorScheme.onSurface.copy(alpha = DisabledAlpha)

@Composable
private fun subtitleColor(enabled: Boolean): Color =
    if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = DisabledAlpha)

/** 分段条目标准主标题。传入 [Color.Unspecified] 表示沿用 ListItem 注入的内容色。 */
@Composable
private fun SegmentedItemTitle(
    text: String,
    enabled: Boolean,
    fontWeight: FontWeight = FontWeight.Medium,
    color: Color = titleColor(enabled)
) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = fontWeight,
        color = color
    )
}

/** 分段条目标准副标题。 */
@Composable
private fun SegmentedItemSubtitle(
    text: String,
    enabled: Boolean,
    color: Color = subtitleColor(enabled)
) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = color
    )
}

/** 分段条目标准圆形前置图标（纯装饰，无障碍朗读由标题承担）。 */
@Composable
private fun SegmentedLeadingIcon(
    icon: ImageVector,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer
) {
    Surface(
        shape = CircleShape,
        color = containerColor,
        modifier = Modifier.size(38.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

// =============================================================================
// 形状与色彩
// =============================================================================

/**
 * 按照 Material 3 Expressive 规范生成单项分段形状 [CornerBasedShape]。
 *
 * @param isTop 是否为整个分段组的顶端外边缘。
 * @param isBottom 是否为整个分段组的底端外边缘。
 * @param outerCorner 容器两端外边缘圆角半径。
 * @param innerCorner 条目间接缝处内边缘圆角半径。
 */
fun segmentedItemShape(
    isTop: Boolean,
    isBottom: Boolean,
    outerCorner: Dp = 16.dp,
    innerCorner: Dp = 4.dp
): CornerBasedShape = when {
    isTop && isBottom -> RoundedCornerShape(outerCorner)
    isTop -> RoundedCornerShape(
        topStart = outerCorner,
        topEnd = outerCorner,
        bottomStart = innerCorner,
        bottomEnd = innerCorner
    )
    isBottom -> RoundedCornerShape(
        topStart = innerCorner,
        topEnd = innerCorner,
        bottomStart = outerCorner,
        bottomEnd = outerCorner
    )
    else -> RoundedCornerShape(innerCorner)
}

/**
 * 根据条目在分段列表中的索引和总数计算对应的分段形状 [CornerBasedShape]。
 *
 * @param index 当前条目索引（0-based）
 * @param count 分段内总条目数
 * @param outerCorner 容器两端外边缘圆角半径
 * @param innerCorner 条目间接缝处内边缘圆角半径
 * @return 对应的切分圆角形状 [CornerBasedShape]
 */
fun segmentedShape(
    index: Int,
    count: Int,
    outerCorner: Dp = 16.dp,
    innerCorner: Dp = 4.dp
): CornerBasedShape = segmentedItemShape(
    isTop = (index == 0),
    isBottom = (count <= 1 || index == count - 1),
    outerCorner = outerCorner,
    innerCorner = innerCorner
)

/**
 * [ListItemDefaults] 的分段形状扩展函数。
 *
 * 为 [SegmentedListItem] 提供符合动态分段圆角规范的 [ListItemShapes]，支持在交互时向 [ListItemShapes.selectedShape] 形变。
 *
 * @param index 当前条目在分段中的索引（0-based）。
 * @param count 分段内条目总数。
 * @param outerCorner 容器两端外边缘圆角半径。
 * @param innerCorner 条目间接缝处的内边缘圆角半径。
 * @param defaultShapes 基础形状配置。
 */
@Composable
fun ListItemDefaults.expressiveSegmentedShapes(
    index: Int,
    count: Int,
    outerCorner: Dp = 16.dp,
    innerCorner: Dp = 4.dp,
    defaultShapes: ListItemShapes = shapes()
): ListItemShapes {
    val baseShape = remember(index, count, outerCorner, innerCorner) {
        segmentedShape(index, count, outerCorner, innerCorner)
    }
    return rememberExpressiveShapes(baseShape, defaultShapes)
}

/**
 * 便捷顶层函数，等价于调用 [ListItemDefaults.expressiveSegmentedShapes]。
 */
@Composable
fun segmentedListItemShapes(
    index: Int,
    count: Int,
    outerCorner: Dp = 16.dp,
    innerCorner: Dp = 4.dp,
    defaultShapes: ListItemShapes = ListItemDefaults.shapes()
): ListItemShapes = ListItemDefaults.expressiveSegmentedShapes(
    index = index,
    count = count,
    outerCorner = outerCorner,
    innerCorner = innerCorner,
    defaultShapes = defaultShapes
)

/**
 * [ListItemDefaults] 的分段色彩扩展函数。
 *
 * 默认以 [ColorScheme.surfaceBright] 作为容器底色，与反转后的 [ColorScheme.surfaceContainer] 画布形成浮岛视觉层级。
 *
 * @param containerColor 条目常规底色。
 * @param contentColor 条目常规文本及前景内容颜色。
 * @param selectedContainerColor 条目选中时的底色。
 * @param selectedContentColor 条目选中时的文本及前景内容颜色。
 * @param selectedLeadingContentColor 条目选中时的前置图标颜色。
 * @param selectedTrailingContentColor 条目选中时的后置图标颜色。
 */
@Composable
fun ListItemDefaults.expressiveSegmentedColors(
    containerColor: Color = defaultSegmentedContainerColor(),
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    selectedContainerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    selectedContentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    selectedLeadingContentColor: Color = selectedContentColor,
    selectedTrailingContentColor: Color = MaterialTheme.colorScheme.primary,
): ListItemColors = segmentedColors(
    containerColor = containerColor,
    contentColor = contentColor,
    selectedContainerColor = selectedContainerColor,
    selectedContentColor = selectedContentColor,
    selectedLeadingContentColor = selectedLeadingContentColor,
    selectedTrailingContentColor = selectedTrailingContentColor,
    disabledContainerColor = containerColor.copy(alpha = DisabledAlpha),
    disabledContentColor = contentColor.copy(alpha = DisabledAlpha)
)

// =============================================================================
// 高层分段业务条目
// =============================================================================

/**
 * 分段列表导航/跳转条目。
 *
 * 呈现标题、可选副标题说明、可选前置图标及右侧跳转动作指示图标，整行点击响应 [onClick]。
 * 前置图标作为视觉装饰，无障碍朗读由 [title] 提供。内部色彩由主题统一闭环管理。
 *
 * @param title 主标题文本。
 * @param modifier 修饰符。
 * @param subtitle 可选副标题说明文本。
 * @param icon 可选前置图标。
 * @param trailingIcon 尾部导航操作图标，默认为向右箭头。
 * @param enabled 是否处于可用交互状态。
 * @param onClick 点击事件回调。
 * @param onLongClick 可选长按事件回调，触发时伴随系统级长按物理微震动。
 */
@Composable
fun SegmentedNavigationItem(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    trailingIcon: ImageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
    enabled: Boolean = true,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val hapticLongClick = rememberHapticLongClick(onLongClick)
    val interactionSource = remember { MutableInteractionSource() }

    SegmentedListItem(
        onClick = onClick,
        onLongClick = hapticLongClick,
        interactionSource = interactionSource,
        shapes = currentSegmentedShapes(),
        verticalAlignment = Alignment.CenterVertically,
        colors = ListItemDefaults.expressiveSegmentedColors(),
        leadingContent = icon?.let { { SegmentedLeadingIcon(it) } },
        content = { SegmentedItemTitle(title, enabled) },
        supportingContent = subtitle?.let { { SegmentedItemSubtitle(it, enabled) } },
        trailingContent = {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = if (enabled) MaterialTheme.colorScheme.outline
                else MaterialTheme.colorScheme.outline.copy(alpha = DisabledAlpha)
            )
        },
        modifier = modifier.fillMaxWidth(),
        enabled = enabled
    )
}

/**
 * 分段列表开关条目。
 *
 * 呈现标题、可选副标题、可选前置图标及右侧状态切换开关。点击整行或开关均可触发 [onCheckedChange]。
 * 前置图标作为视觉装饰，无障碍朗读由 [title] 提供。内部色彩由主题统一闭环管理。
 *
 * 实现说明：切换由整行统一处理，右侧 [Switch] 仅作状态展示（`onCheckedChange = null`）并共享行的
 * [MutableInteractionSource]，因此按压时拇指同样会有反馈，同时避免无障碍树中出现两个重复的可切换节点。
 *
 * @param title 主标题文本。
 * @param checked 开关当前选中状态。
 * @param onCheckedChange 开关状态变更回调。
 * @param modifier 修饰符。
 * @param subtitle 可选副标题文本。
 * @param icon 可选前置图标。
 * @param enabled 是否处于可用交互状态。
 * @param onLongClick 可选长按事件回调，触发时伴随系统级长按物理微震动。
 */
@Composable
fun SegmentedSwitchItem(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null
) {
    val hapticLongClick = rememberHapticLongClick(onLongClick)
    val interactionSource = remember { MutableInteractionSource() }

    SegmentedListItem(
        onClick = { onCheckedChange(!checked) },
        onLongClick = hapticLongClick,
        interactionSource = interactionSource,
        shapes = currentSegmentedShapes(),
        verticalAlignment = Alignment.CenterVertically,
        colors = ListItemDefaults.expressiveSegmentedColors(),
        leadingContent = icon?.let { { SegmentedLeadingIcon(it) } },
        content = { SegmentedItemTitle(title, enabled) },
        supportingContent = subtitle?.let { { SegmentedItemSubtitle(it, enabled) } },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                interactionSource = interactionSource
            )
        },
        modifier = modifier.fillMaxWidth(),
        enabled = enabled
    )
}

/**
 * 分段列表下拉选择条目。
 *
 * 呈现标题、可选副标题、可选前置图标及右侧选中值胶囊。点击条目或右侧胶囊唤起下拉菜单 [DropdownMenu]。
 * 前置图标作为视觉装饰，无障碍朗读由 [title] 提供。选中胶囊统一采用 [ColorScheme.tertiaryContainer] 语义强调。
 *
 * @param title 条目标题。
 * @param selectedValue 当前选中项数据。
 * @param options 候选数据项列表。
 * @param onOptionSelected 选项选择回调。
 * @param modifier 修饰符。
 * @param subtitle 可选副标题文本。
 * @param icon 可选前置图标。
 * @param enabled 是否处于可用交互状态。
 * @param labelProvider 选项文本展示映射函数。
 * @param pillLeadingContent 可选的胶囊左侧附加内容。
 * @param itemLeadingContent 可选的菜单项前置内容。
 */
@Composable
fun <T> SegmentedDropdownItem(
    title: String,
    selectedValue: T,
    options: List<T>,
    onOptionSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    labelProvider: @Composable (T) -> String = { it.toString() },
    pillLeadingContent: (@Composable () -> Unit)? = null,
    itemLeadingContent: (@Composable (T) -> Unit)? = null
) {
    var expanded by remember { mutableStateOf(false) }
    val openMenu = { if (enabled && options.isNotEmpty()) expanded = true }

    // 箭头旋转角度仅在 graphicsLayer 的绘制阶段读取，动画期间不会触发重组。
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "segmented_dropdown_arrow"
    )

    val interactionSource = remember { MutableInteractionSource() }

    SegmentedListItem(
        onClick = openMenu,
        interactionSource = interactionSource,
        shapes = currentSegmentedShapes(),
        verticalAlignment = Alignment.CenterVertically,
        colors = ListItemDefaults.expressiveSegmentedColors(),
        leadingContent = icon?.let { { SegmentedLeadingIcon(it) } },
        content = { SegmentedItemTitle(title, enabled) },
        supportingContent = subtitle?.let { { SegmentedItemSubtitle(it, enabled) } },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pillLeadingContent?.invoke()

                Box {
                    Surface(
                        onClick = openMenu,
                        enabled = enabled,
                        shape = PillShape,
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = labelProvider(selectedValue),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Default.ArrowDropDown,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(18.dp)
                                    .graphicsLayer { rotationZ = arrowRotation }
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false },
                        shape = RoundedCornerShape(16.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        tonalElevation = 6.dp,
                        shadowElevation = 6.dp
                    ) {
                        options.forEach { option ->
                            val isSelected = option == selectedValue
                            DropdownMenuItem(
                                leadingIcon = itemLeadingContent?.let { { it(option) } },
                                text = {
                                    Text(
                                        text = labelProvider(option),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onTertiaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                },
                                trailingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                } else null,
                                onClick = {
                                    onOptionSelected(option)
                                    expanded = false
                                },
                                modifier = Modifier
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .then(
                                        if (isSelected) {
                                            Modifier.background(MaterialTheme.colorScheme.tertiaryContainer)
                                        } else {
                                            Modifier
                                        }
                                    ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        },
        modifier = modifier.fillMaxWidth(),
        enabled = enabled
    )
}

/**
 * 分段列表单选条目。
 *
 * 呈现标题、可选副标题、可选前置图标及右侧单选钮 [RadioButton]。
 * 点击整行触发 [onClick]。内部自动从 [LocalSegmentedListItemShapes] 读取分段形状并在选中时向胶囊形变。
 *
 * @param title 条目标题。
 * @param selected 是否处于选中状态。
 * @param onClick 点击事件回调。
 * @param modifier 修饰符。
 * @param subtitle 可选副标题文本。
 * @param icon 可选前置图标。
 * @param enabled 是否处于可用交互状态。
 * @param onLongClick 可选长按事件回调，触发时伴随系统级长按物理微震动。
 */
@Composable
fun SegmentedRadioItem(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null
) {
    val hapticLongClick = rememberHapticLongClick(onLongClick)
    val interactionSource = remember { MutableInteractionSource() }

    SegmentedListItem(
        selected = selected,
        onClick = onClick,
        onLongClick = hapticLongClick,
        interactionSource = interactionSource,
        shapes = currentSegmentedShapes(),
        verticalAlignment = Alignment.CenterVertically,
        colors = ListItemDefaults.expressiveSegmentedColors(),
        leadingContent = icon?.let {
            {
                SegmentedLeadingIcon(
                    icon = it,
                    containerColor = if (selected) MaterialTheme.colorScheme.surfaceBright
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = if (selected) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        content = {
            // 颜色沿用 ListItem 按选中/禁用状态注入的内容色。
            SegmentedItemTitle(
                text = title,
                enabled = enabled,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = Color.Unspecified
            )
        },
        supportingContent = subtitle?.let {
            {
                SegmentedItemSubtitle(
                    text = it,
                    enabled = enabled,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                    } else {
                        subtitleColor(enabled)
                    }
                )
            }
        },
        trailingContent = {
            RadioButton(
                selected = selected,
                onClick = null,
                enabled = enabled
            )
        },
        modifier = modifier.fillMaxWidth(),
        enabled = enabled
    )
}

/**
 * 分段列表滑块条目。
 *
 * 呈现主标题、可选副标题、当前数值徽章、偏离默认值时的快速恢复默认按钮、连续/离散滑块及两端极值标注。
 * 外部由 [SegmentedGroup] 统一提供外壳背景与切分圆角，内部专注于业务布局。
 *
 * @param title 条目标题。
 * @param valueBadgeText 当前数值展示文本。
 * @param value 当前滑块浮点值。
 * @param onValueChange 滑块变动回调。
 * @param valueRange 允许的取值区间。
 * @param defaultValue 该滑块配置的默认基准值，偏离时将呈现快速重置按钮。
 * @param modifier 修饰符。
 * @param subtitle 可选副标题说明文本。
 * @param steps 滑块内部离散步进数。
 * @param minLabel 最小值标注说明。
 * @param maxLabel 最大值标注说明。
 * @param enabled 是否处于可用交互状态。
 * @param onResetToDefault 可选的重置回调。为 null 时默认直接调用 [onValueChange] 传入 [defaultValue]。
 */
@Composable
fun SegmentedSliderItem(
    title: String,
    valueBadgeText: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    defaultValue: Float,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    steps: Int = 0,
    minLabel: String = "",
    maxLabel: String = "",
    enabled: Boolean = true,
    onResetToDefault: (() -> Unit)? = null
) {
    val shape = LocalSegmentedShape.current ?: StandaloneShape
    val containerColor = defaultSegmentedContainerColor()
    val haptic = LocalHapticFeedback.current

    val isModified = remember(value, defaultValue) {
        abs(value - defaultValue) > 0.001f
    }

    val handleReset = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (onResetToDefault != null) {
            onResetToDefault()
        } else {
            onValueChange(defaultValue)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(containerColor)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f, fill = false)) {
                SegmentedItemTitle(title, enabled)
                if (subtitle != null) {
                    SegmentedItemSubtitle(subtitle, enabled)
                }
            }
            Spacer(modifier = Modifier.width(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AnimatedVisibility(
                    visible = enabled && isModified,
                    enter = fadeIn(TransitionFloatSpring) + expandHorizontally(
                        animationSpec = TransitionSizeSpring,
                        expandFrom = Alignment.End
                    ),
                    exit = fadeOut(TransitionFloatSpring) + shrinkHorizontally(
                        animationSpec = TransitionSizeSpring,
                        shrinkTowards = Alignment.End
                    )
                ) {
                    Surface(
                        onClick = handleReset,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.RestartAlt,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                Surface(
                    shape = PillShape,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = valueBadgeText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            ),
            modifier = Modifier.fillMaxWidth()
        )

        if (minLabel.isNotEmpty() || maxLabel.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp)
            ) {
                Text(
                    text = minLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = maxLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// =============================================================================
// 底层包装与容器
// =============================================================================

/**
 * 预设 Material 3 Expressive 浮岛底色 [ColorScheme.surfaceBright] 的 [SegmentedListItem] 封装。
 *
 * @param modifier 修饰符。
 * @param onClick 点击事件回调。
 * @param onLongClick 可选长按事件回调，触发时伴随系统级长按物理微震动。
 * @param shapes 条目分段形状配置。默认从 [LocalSegmentedListItemShapes] 获取。
 * @param selected 是否处于选中状态。
 * @param interactionSource 交互源。
 * @param colors 列表项色彩配置，默认采用 [ListItemDefaults.expressiveSegmentedColors]。
 * @param leadingContent 前置内容插槽。
 * @param trailingContent 后置内容插槽。
 * @param supportingContent 辅助内容插槽。
 * @param content 主体内容插槽。
 */
@Composable
fun ExpressiveSegmentedListItem(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    shapes: ListItemShapes = LocalSegmentedListItemShapes.current ?: ListItemDefaults.shapes(),
    selected: Boolean = false,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    colors: ListItemColors? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val hapticLongClick = rememberHapticLongClick(onLongClick)

    SegmentedListItem(
        selected = selected,
        onClick = onClick ?: {},
        onLongClick = hapticLongClick,
        shapes = shapes,
        verticalAlignment = Alignment.CenterVertically,
        colors = colors ?: ListItemDefaults.expressiveSegmentedColors(),
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        supportingContent = supportingContent,
        content = content,
        interactionSource = interactionSource,
        modifier = modifier.fillMaxWidth()
    )
}

/**
 * 分段列容器。
 *
 * 依据子项位置自动计算首尾外边缘与接缝内边缘圆角，并通过 [CompositionLocalProvider]
 * 向子条目隐式注入 [LocalSegmentedShape]、[LocalSegmentedListItemShapes] 与 [LocalSegmentedContainerColor]。
 * 条目自身掌控微交互状态机与背景绘制，杜绝外壳死锁带来的阴影脱节与露底穿帮。
 *
 * @param modifier 修饰符。
 * @param outerCorner 容器两端外边缘圆角半径。
 * @param innerCorner 条目间接缝处内边缘圆角半径。
 * @param containerColor 条目默认底色。
 * @param content 分段列作用域 DSL。
 */
@Composable
fun SegmentedGroup(
    modifier: Modifier = Modifier,
    outerCorner: Dp = 16.dp,
    innerCorner: Dp = 4.dp,
    containerColor: Color = MaterialTheme.colorScheme.surfaceBright,
    content: SegmentedGroupScope.() -> Unit
) {
    val scope = SegmentedGroupScope().apply(content)
    val visibleElements = scope.elements.filter { it.hasVisibleItems() }
    if (visibleElements.isEmpty()) return

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(SegmentedItemSpacing)
    ) {
        val lastIndex = visibleElements.lastIndex
        visibleElements.forEachIndexed { elemIndex, element ->
            val hasPrior = elemIndex > 0
            val hasSubsequent = elemIndex < lastIndex

            when (element) {
                is SingleSegmentedGroupItem -> key(element.data.key ?: elemIndex) {
                    SegmentedItemHost(
                        itemData = element.data,
                        isTop = !hasPrior,
                        isBottom = !hasSubsequent,
                        outerCorner = outerCorner,
                        innerCorner = innerCorner,
                        groupContainerColor = containerColor
                    )
                }

                is AnimatedSegmentedGroupItems<*> -> RenderAnimatedSegmentedItems(
                    element = element,
                    hasPrior = hasPrior,
                    hasSubsequent = hasSubsequent,
                    outerCorner = outerCorner,
                    innerCorner = innerCorner,
                    containerColor = containerColor
                )
            }
        }
    }
}

/**
 * 单个分段条目的承载容器：计算圆角/形状/底色并注入 CompositionLocal。
 * [SegmentedGroup] 的静态条目与动画条目共用这一份逻辑。
 */
@Composable
private fun SegmentedItemHost(
    itemData: SegmentedGroupItemData,
    isTop: Boolean,
    isBottom: Boolean,
    outerCorner: Dp,
    innerCorner: Dp,
    groupContainerColor: Color
) {
    val baseShape = remember(isTop, isBottom, outerCorner, innerCorner) {
        segmentedItemShape(isTop, isBottom, outerCorner, innerCorner)
    }
    val itemShapes = rememberExpressiveShapes(baseShape)
    val itemContainerColor = itemData.containerColor ?: groupContainerColor

    CompositionLocalProvider(
        LocalSegmentedShape provides baseShape,
        LocalSegmentedListItemShapes provides itemShapes,
        LocalSegmentedContainerColor provides itemContainerColor
    ) {
        itemData.content()
    }
}

/** 默认的分段条目转场：水平推拉 + 淡入淡出（枚举状态按序号判定方向），尺寸变化不裁剪。 */
private fun <S> AnimatedContentTransitionScope<S>.defaultSegmentedTransition(): ContentTransform {
    val target = targetState
    val initial = initialState
    val isForward = if (target is Enum<*> && initial is Enum<*>) {
        target.ordinal > initial.ordinal
    } else {
        true
    }
    val direction = if (isForward) 1 else -1
    val slideRatio = 0.15f

    return (fadeIn(animationSpec = TransitionFloatSpring) + slideInHorizontally(
        animationSpec = TransitionOffsetSpring,
        initialOffsetX = { (it * slideRatio * direction).toInt() }
    )).togetherWith(
        fadeOut(animationSpec = TransitionFloatSpring) + slideOutHorizontally(
            animationSpec = TransitionOffsetSpring,
            targetOffsetX = { (-it * slideRatio * direction).toInt() }
        )
    ) using SizeTransform(clip = false)
}

@Composable
private fun <S> RenderAnimatedSegmentedItems(
    element: AnimatedSegmentedGroupItems<S>,
    hasPrior: Boolean,
    hasSubsequent: Boolean,
    outerCorner: Dp,
    innerCorner: Dp,
    containerColor: Color
) {
    val transitionSpec: AnimatedContentTransitionScope<S>.() -> ContentTransform =
        element.transitionSpec ?: { defaultSegmentedTransition() }

    AnimatedContent(
        targetState = element.targetState,
        transitionSpec = transitionSpec,
        label = "segmented_animated_items",
        contentKey = element.key ?: { state: S -> state },
        modifier = Modifier.fillMaxWidth()
    ) { state ->
        val subItems = element.build(state).visibleItems()

        if (subItems.isNotEmpty()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(SegmentedItemSpacing),
                modifier = Modifier.fillMaxWidth()
            ) {
                val lastIndex = subItems.lastIndex
                subItems.forEachIndexed { subIndex, itemData ->
                    key(itemData.key ?: subIndex) {
                        SegmentedItemHost(
                            itemData = itemData,
                            isTop = !hasPrior && subIndex == 0,
                            isBottom = !hasSubsequent && subIndex == lastIndex,
                            outerCorner = outerCorner,
                            innerCorner = innerCorner,
                            groupContainerColor = containerColor
                        )
                    }
                }
            }
        }
    }
}

internal sealed interface SegmentedGroupElement {
    fun hasVisibleItems(): Boolean
}

internal data class SingleSegmentedGroupItem(
    val data: SegmentedGroupItemData
) : SegmentedGroupElement {
    override fun hasVisibleItems(): Boolean = data.visible
}

internal class AnimatedSegmentedGroupItems<S>(
    val targetState: S,
    val key: ((S) -> Any)? = null,
    val transitionSpec: (AnimatedContentTransitionScope<S>.() -> ContentTransform)? = null,
    val content: SegmentedGroupScope.(S) -> Unit
) : SegmentedGroupElement {

    /** 以指定状态执行 DSL，得到该状态对应的条目作用域。 */
    fun build(state: S): SegmentedGroupScope = SegmentedGroupScope().apply { content(this, state) }

    // 与渲染逻辑（仅渲染可见的单项）保持一致，避免出现“被判定可见却渲染为空”的情况。
    override fun hasVisibleItems(): Boolean = build(targetState).visibleItems().isNotEmpty()
}

/**
 * [SegmentedGroup] 分段列内容构建作用域 DSL。
 *
 * 职责与业务边界：
 * - 负责收集并维护静态分段项（[item]、[items]）与状态动态切换项（[animatedItems]）；
 * - 配合 [SegmentedGroup] 计算并注入精确的上下文首尾外圆角与缝隙接合内圆角；
 * - 瞬态对象，在 [SegmentedGroup] 重组构建时即时求值。
 */
class SegmentedGroupScope {
    internal val elements = mutableListOf<SegmentedGroupElement>()

    internal val items: List<SegmentedGroupItemData>
        get() = elements.filterIsInstance<SingleSegmentedGroupItem>().map { it.data }

    /** 仅返回当前可见的单项条目。 */
    internal fun visibleItems(): List<SegmentedGroupItemData> =
        elements.mapNotNull { (it as? SingleSegmentedGroupItem)?.data?.takeIf { data -> data.visible } }

    /**
     * 添加单个分段项。
     *
     * @param key 唯一标识键
     * @param visible 是否可见
     * @param containerColor 单项定制底色（为 null 时沿用容器默认底色）
     * @param content 项内容 Composable 插槽
     */
    fun item(
        key: Any? = null,
        visible: Boolean = true,
        containerColor: Color? = null,
        content: @Composable () -> Unit
    ) {
        elements.add(
            SingleSegmentedGroupItem(
                SegmentedGroupItemData(
                    key = key,
                    visible = visible,
                    containerColor = containerColor,
                    content = content
                )
            )
        )
    }

    /**
     * 批量添加分段项。
     *
     * @param items 数据实体列表
     * @param key 项唯一键生成函数
     * @param visible 项可见性判定函数
     * @param containerColor 单项定制底色映射函数
     * @param itemContent 单项内容 Composable 插槽
     */
    fun <T> items(
        items: List<T>,
        key: ((T) -> Any)? = null,
        visible: (T) -> Boolean = { true },
        containerColor: ((T) -> Color?)? = null,
        itemContent: @Composable (T) -> Unit
    ) {
        items.forEach { data ->
            item(
                key = key?.invoke(data),
                visible = visible(data),
                containerColor = containerColor?.invoke(data),
                content = { itemContent(data) }
            )
        }
    }

    /**
     * 在分段组内添加随状态动态切换的分段条目插槽（支持在卡片顶部、中部或底部任意位置出现）。
     *
     * 自动处理与上下文静态条目之间的圆角接缝（内部接缝 [innerCorner]，外边缘 [outerCorner]），
     * 保持严格统一的 2dp 条目间距，并使用 [AnimatedContent] 进行平滑的方向推拉与高度自适应弹簧转场。
     *
     * 注意：动态子项作用域内仅 [item] / [items] 生效，不支持再嵌套 [animatedItems]。
     *
     * @param targetState 驱动条目切换的状态值
     * @param key 可选状态唯一标识键，会作为 [AnimatedContent] 的 `contentKey`（键相同的状态之间不触发转场）
     * @param transitionSpec 可选转场动画规范，默认采用标准水平推拉 + 交叉淡入淡出 + 弹簧自适应
     * @param content 动态子项构建作用域，提供当前状态 [S]
     */
    fun <S> animatedItems(
        targetState: S,
        key: ((S) -> Any)? = null,
        transitionSpec: (AnimatedContentTransitionScope<S>.() -> ContentTransform)? = null,
        content: SegmentedGroupScope.(S) -> Unit
    ) {
        elements.add(
            AnimatedSegmentedGroupItems(
                targetState = targetState,
                key = key,
                transitionSpec = transitionSpec,
                content = content
            )
        )
    }
}

internal data class SegmentedGroupItemData(
    val key: Any? = null,
    val visible: Boolean,
    val containerColor: Color? = null,
    val content: @Composable () -> Unit
)