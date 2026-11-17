@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.dollchestra.aperire.ui.designsystem.kit

import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import android.content.res.Configuration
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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import kotlinx.coroutines.withTimeoutOrNull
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Translate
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
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlin.math.abs
import kotlin.math.roundToInt

// =============================================================================
// 常量
// =============================================================================

/** Material 3 规范中禁用状态的内容透明度。 */
private const val DisabledAlpha = 0.38f

/** 分段条目之间的纵向间距。 */
private val SegmentedItemSpacing = 2.dp

/** 独立（非分组）使用时的默认单项形状，等价于 `segmentedShape(0, 1)`。 */
private val StandaloneShape: CornerBasedShape = segmentedShape(0, 1)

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
internal fun rememberHapticLongClick(onLongClick: (() -> Unit)?): (() -> Unit)? {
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

private const val SCROLL_GUARD_PREWARM_WINDOW_MS = 55L

/**
 * 监听非消费式的初始按下（ACTION_DOWN）事件，在手指抬起触发点击前执行投机预热，
 * 不消耗任何触摸事件，完全保留水波纹与列表滚动手势。
 * [guardScroll] 为 true 时适用于可滚动列表项：在窗口内若检测到手指移动超过系统 touchSlop 则判定为滑动并跳过预热，
 * 若提前抬手点击或静止超过窗口阈值则立即触发。
 */
fun Modifier.onPressDownPrewarm(
    onPressDown: (() -> Unit)?,
    key: Any? = onPressDown,
    guardScroll: Boolean = false,
): Modifier = if (onPressDown == null) {
    this
} else {
    pointerInput(key, guardScroll) {
        val touchSlopSq = viewConfiguration.touchSlop * viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.isConsumed) return@awaitEachGesture
            if (!guardScroll) {
                onPressDown()
                return@awaitEachGesture
            }

            var isScroll = false
            var lifted = false
            val downPos = down.position
            withTimeoutOrNull(SCROLL_GUARD_PREWARM_WINDOW_MS) {
                while (true) {
                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                    val pointer = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                    if (pointer == null || !pointer.pressed) {
                        lifted = true
                        break
                    }
                    if (pointer.isConsumed) {
                        isScroll = true
                        break
                    }
                    val delta = pointer.position - downPos
                    if (delta.getDistanceSquared() > touchSlopSq) {
                        isScroll = true
                        break
                    }
                }
            }
            if (!isScroll && (lifted || currentEvent.changes.any { it.pressed })) {
                onPressDown()
            }
        }
    }
}

/** 读取外层注入的分段形状，未处于 [SegmentedGroup] 内时回退为单项形状。 */
@Composable
internal fun currentSegmentedShapes(): ListItemShapes =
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
internal fun titleColor(enabled: Boolean): Color =
    if (enabled) MaterialTheme.colorScheme.onSurface
    else MaterialTheme.colorScheme.onSurface.copy(alpha = DisabledAlpha)

@Composable
internal fun subtitleColor(enabled: Boolean): Color =
    if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = DisabledAlpha)

/** 分段条目标准主标题。传入 [Color.Unspecified] 表示沿用 ListItem 注入的内容色。 */
@Composable
internal fun SegmentedItemTitle(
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
fun SegmentedLeadingIcon(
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

private val DefaultSingleSegmentShape = RoundedCornerShape(16.dp)
private val DefaultTopSegmentShape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 4.dp, bottomEnd = 4.dp)
private val DefaultBottomSegmentShape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
private val DefaultMiddleSegmentShape = RoundedCornerShape(4.dp)

/**
 * 按照 Material 3 Expressive 规范生成单项分段形状。
 * 容器两端外边缘为 16dp 大圆角，条目间接缝处为 4dp 微内圆角。
 */
fun segmentedItemShape(
    isTop: Boolean,
    isBottom: Boolean,
    outerCorner: Dp = 16.dp,
    innerCorner: Dp = 4.dp
): CornerBasedShape {
    if (outerCorner == 16.dp && innerCorner == 4.dp) {
        return when {
            isTop && isBottom -> DefaultSingleSegmentShape
            isTop -> DefaultTopSegmentShape
            isBottom -> DefaultBottomSegmentShape
            else -> DefaultMiddleSegmentShape
        }
    }
    return when {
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
}

/**
 * 根据条目在分段列表中的索引和总数计算对应的分段形状。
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
 * 提供符合动态分段圆角规范的 [ListItemShapes]，支持在交互时向胶囊形变。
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
 * 默认以 [ColorScheme.surfaceBright] 作为容器底色，与 [ColorScheme.surfaceContainer] 画布形成浮岛视觉层级。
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
 */
@Composable
fun SegmentedNavigationItem(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    trailingIcon: ImageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
    enabled: Boolean = true,
    onPressDown: (() -> Unit)? = null,
    guardScroll: Boolean = true,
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
        modifier = modifier
            .fillMaxWidth()
            .onPressDownPrewarm(onPressDown, guardScroll = guardScroll),
        enabled = enabled
    )
}

/**
 * 分段列表开关条目。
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
 * 分段列表菜单条目（[SegmentedDropdownItem] 别名组件）。
 */
@Composable
fun <T> SegmentedListMenu(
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
    SegmentedDropdownItem(
        title = title,
        selectedValue = selectedValue,
        options = options,
        onOptionSelected = onOptionSelected,
        modifier = modifier,
        subtitle = subtitle,
        icon = icon,
        enabled = enabled,
        labelProvider = labelProvider,
        pillLeadingContent = pillLeadingContent,
        itemLeadingContent = itemLeadingContent
    )
}

/**
 * 分段列表下拉选择条目。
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

    val arrowRotationState = animateFloatAsState(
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
                                    .graphicsLayer { rotationZ = arrowRotationState.value }
                            )
                        }
                    }

                    AperirePopoverMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false },
                        alignment = PopoverAlignment.End,
                        width = 200.dp
                    ) {
                        options.forEach { option ->
                            AperireMenuItem(
                                text = labelProvider(option),
                                selected = option == selectedValue,
                                leadingIcon = itemLeadingContent?.let { { it(option) } },
                                onClick = {
                                    onOptionSelected(option)
                                    expanded = false
                                }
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
    step: Float? = null,
    steps: Int = 0,
    minLabel: String = "",
    maxLabel: String = "",
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
    onResetToDefault: (() -> Unit)? = null
) {
    val shape = LocalSegmentedShape.current ?: StandaloneShape
    val containerColor = defaultSegmentedContainerColor()
    val haptic = LocalHapticFeedback.current

    val computedSteps = remember(valueRange, step, steps) {
        if (step != null && step > 0f) {
            ((valueRange.endInclusive - valueRange.start) / step).roundToInt() - 1
        } else {
            steps
        }
    }

    val handleValueChange: (Float) -> Unit = remember(valueRange, step, onValueChange) {
        { raw ->
            val snapped = if (step != null && step > 0f) {
                val count = ((raw - valueRange.start) / step).roundToInt()
                (valueRange.start + count * step).coerceIn(valueRange.start, valueRange.endInclusive)
            } else {
                raw.coerceIn(valueRange.start, valueRange.endInclusive)
            }
            onValueChange(snapped)
        }
    }

    val isModified = abs(value - defaultValue) > 0.001f

    val handleReset: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (onResetToDefault != null) {
            onResetToDefault()
        } else {
            handleValueChange(defaultValue)
        }
        onValueChangeFinished?.invoke()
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
                    enter = fadeIn(MotionTokens.SmoothPlacementFloat) + expandHorizontally(
                        animationSpec = MotionTokens.SmoothPlacementIntSize,
                        expandFrom = Alignment.End
                    ),
                    exit = fadeOut(MotionTokens.SmoothPlacementFloat) + shrinkHorizontally(
                        animationSpec = MotionTokens.SmoothPlacementIntSize,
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
            onValueChange = handleValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            steps = computedSteps,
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
 */
@Composable
fun ExpressiveSegmentedListItem(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onPressDown: (() -> Unit)? = null,
    guardScroll: Boolean = true,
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
        modifier = modifier
            .fillMaxWidth()
            .onPressDownPrewarm(onPressDown, guardScroll = guardScroll)
    )
}

/**
 * 分段列容器。
 * 依据子项位置自动计算首尾外边缘与接缝内边缘圆角，并通过 CompositionLocal 隐式注入形状与底色。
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
    groupContainerColor: Color?,
    modifier: Modifier = Modifier,
) {
    val baseShape = remember(isTop, isBottom, outerCorner, innerCorner) {
        segmentedItemShape(isTop, isBottom, outerCorner, innerCorner)
    }
    val itemShapes = rememberExpressiveShapes(baseShape)
    val itemContainerColor = itemData.containerColor ?: groupContainerColor ?: MaterialTheme.colorScheme.surfaceBright

    CompositionLocalProvider(
        LocalSegmentedShape provides baseShape,
        LocalSegmentedListItemShapes provides itemShapes,
        LocalSegmentedContainerColor provides itemContainerColor
    ) {
        if (modifier === Modifier) {
            itemData.content()
        } else {
            Box(modifier = modifier) {
                itemData.content()
            }
        }
    }
}

/**
 * 在 [LazyColumn] 中直接展开分段卡片条目，将每行作为独立惰性槽位（`item` + `contentType`）进行虚拟化与复用，
 * 避免整组 `Column` 在首帧同步全量构建与测量屏外条目。
 */
fun LazyListScope.segmentedGroup(
    keyPrefix: String,
    outerCorner: Dp = 16.dp,
    innerCorner: Dp = 4.dp,
    containerColor: Color? = null,
    bottomSpacing: Dp = 0.dp,
    content: SegmentedLazyGroupScope.() -> Unit,
) {
    val scope = SegmentedLazyGroupScope().apply(content)
    val visibleEntries = scope.entries.filter { it.data.visible }
    if (visibleEntries.isEmpty()) return

    val lastIndex = visibleEntries.lastIndex
    visibleEntries.forEachIndexed { index, entry ->
        val isTop = index == 0
        val isBottom = index == lastIndex
        val resolvedKey = entry.data.key?.let { "${keyPrefix}_$it" } ?: "${keyPrefix}_$index"
        val itemBottomPadding = if (isBottom) bottomSpacing else SegmentedItemSpacing
        val slotModifier = if (itemBottomPadding > 0.dp) {
            Modifier.padding(bottom = itemBottomPadding)
        } else {
            Modifier
        }

        item(
            key = resolvedKey,
            contentType = entry.contentType,
        ) {
            SegmentedItemHost(
                itemData = entry.data,
                isTop = isTop,
                isBottom = isBottom,
                outerCorner = outerCorner,
                innerCorner = innerCorner,
                groupContainerColor = containerColor,
                modifier = slotModifier,
            )
        }
    }
}

class SegmentedLazyGroupScope {
    internal val entries = mutableListOf<SegmentedLazyEntry>()

    fun item(
        key: Any? = null,
        contentType: Any? = "segmented_item",
        visible: Boolean = true,
        containerColor: Color? = null,
        content: @Composable () -> Unit,
    ) {
        entries.add(
            SegmentedLazyEntry(
                contentType = contentType,
                data = SegmentedGroupItemData(
                    key = key,
                    visible = visible,
                    containerColor = containerColor,
                    content = content,
                ),
            )
        )
    }

    fun <T> items(
        items: List<T>,
        key: ((T) -> Any)? = null,
        contentType: (T) -> Any? = { "segmented_item" },
        visible: (T) -> Boolean = { true },
        containerColor: ((T) -> Color?)? = null,
        itemContent: @Composable (T) -> Unit,
    ) {
        items.forEach { data ->
            item(
                key = key?.invoke(data),
                contentType = contentType(data),
                visible = visible(data),
                containerColor = containerColor?.invoke(data),
                content = { itemContent(data) },
            )
        }
    }
}

internal data class SegmentedLazyEntry(
    val contentType: Any?,
    val data: SegmentedGroupItemData,
)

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

    return (fadeIn(animationSpec = MotionTokens.SmoothPlacementFloat) + slideInHorizontally(
        animationSpec = MotionTokens.SmoothPlacementIntOffset,
        initialOffsetX = { (it * slideRatio * direction).toInt() }
    )).togetherWith(
        fadeOut(animationSpec = MotionTokens.SmoothPlacementFloat) + slideOutHorizontally(
            animationSpec = MotionTokens.SmoothPlacementIntOffset,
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
        val subItems = if (state == element.targetState) {
            element.getTargetItems()
        } else {
            element.build(state).visibleItems()
        }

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
    private var cachedTargetItems: List<SegmentedGroupItemData>? = null

    fun getTargetItems(): List<SegmentedGroupItemData> =
        cachedTargetItems ?: build(targetState).visibleItems().also { cachedTargetItems = it }

    /** 以指定状态执行 DSL，得到该状态对应的条目作用域。 */
    fun build(state: S): SegmentedGroupScope = SegmentedGroupScope().apply { content(this, state) }

    // 与渲染逻辑（仅渲染可见的单项）保持一致，避免出现“被判定可见却渲染为空”的情况。
    override fun hasVisibleItems(): Boolean = getTargetItems().isNotEmpty()
}

/**
 * [SegmentedGroup] 分段列内容构建作用域 DSL。
 */
class SegmentedGroupScope {
    internal val elements = mutableListOf<SegmentedGroupElement>()

    /** 仅返回当前可见的单项条目。 */
    internal fun visibleItems(): List<SegmentedGroupItemData> =
        elements.mapNotNull { (it as? SingleSegmentedGroupItem)?.data?.takeIf { data -> data.visible } }

    /**
     * 添加单个分段项。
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
     * 在分段组内添加随状态动态切换的分段条目插槽。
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

@Preview(name = "Segmented Group - Normal", showBackground = true)
@Composable
private fun SegmentedGroupPreview() {
    AperireTheme {
        var switchChecked by remember { mutableStateOf(true) }
        var sliderValue by remember { mutableFloatStateOf(16f) }
        var selectedRadio by remember { mutableStateOf("系统") }

        Box(modifier = Modifier.padding(16.dp)) {
            SegmentedGroup {
                item {
                    SegmentedNavigationItem(
                        title = "主题调色板",
                        subtitle = "探索 Material You 动态配色与调色风格",
                        icon = Icons.Default.Palette,
                        onClick = {}
                    )
                }
                item {
                    SegmentedSwitchItem(
                        title = "音效反馈",
                        subtitle = "按键与手势微触觉提示",
                        checked = switchChecked,
                        onCheckedChange = { switchChecked = it },
                        icon = Icons.AutoMirrored.Filled.VolumeUp
                    )
                }
                item {
                    SegmentedSliderItem(
                        title = "正文字号",
                        valueBadgeText = "${sliderValue.toInt()} sp",
                        value = sliderValue,
                        onValueChange = { sliderValue = it },
                        valueRange = 12f..28f,
                        defaultValue = 16f,
                        minLabel = "小",
                        maxLabel = "大"
                    )
                }
                item {
                    SegmentedRadioItem(
                        title = "跟随系统语言",
                        selected = selectedRadio == "系统",
                        icon = Icons.Default.Translate,
                        onClick = { selectedRadio = "系统" }
                    )
                }
            }
        }
    }
}

@Preview(name = "Segmented Group - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SegmentedGroupDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        var switchChecked by remember { mutableStateOf(false) }
        Box(modifier = Modifier.padding(16.dp)) {
            SegmentedGroup {
                item {
                    SegmentedNavigationItem(
                        title = "书籍分类管理",
                        onClick = {}
                    )
                }
                item {
                    SegmentedSwitchItem(
                        title = "自动同步",
                        checked = switchChecked,
                        onCheckedChange = { switchChecked = it }
                    )
                }
            }
        }
    }
}
