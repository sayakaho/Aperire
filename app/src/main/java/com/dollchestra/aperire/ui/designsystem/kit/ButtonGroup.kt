package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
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
import androidx.compose.material3.ToggleButtonColors
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.material3.ButtonGroup as M3ButtonGroup
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import kotlin.math.roundToInt

// region 1. 入口与契约

private val ButtonItemHeight: Dp = 40.dp
private val IdealHorizontalPadding: Dp = 20.dp
private val IdealStartPaddingWithIcon: Dp = 16.dp
private val MinHorizontalPadding: Dp = 6.dp
private val ZeroContentPadding = PaddingValues(0.dp)

private const val KeepAliveExitEndProgress = 0.38f
private const val KeepAliveEnterStartProgress = 0.22f

enum class ButtonGroupVariant {
    Connected,
    Standard,
    Scrollable,
}

enum class SwitchSizeMode {
    Smooth,
    Snappy,
}

@Immutable
sealed interface SwitchTransition {
    val sizeMode: SwitchSizeMode
    val clip: Boolean

    /** Material 3 Shared Axis X 两段式横向滑切，适合同构或轻中量内容。 */
    @Immutable
    data class SharedAxis(
        val slideRatio: Float = MotionTokens.DefaultSlideRatio,
        override val sizeMode: SwitchSizeMode = SwitchSizeMode.Smooth,
        override val clip: Boolean = true,
    ) : SwitchTransition

    /** 轻量两段式淡入淡出，适合结构异构的表单/面板。 */
    @Immutable
    data class Crossfade(
        override val sizeMode: SwitchSizeMode = SwitchSizeMode.Snappy,
        override val clip: Boolean = true,
    ) : SwitchTransition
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
    if (items.isEmpty()) return

    val itemDataList = items.map { item ->
        ButtonGroupItemData(
            label = itemLabel(item),
            selected = item == selectedItem,
            onClick = { onItemSelected(item) },
            icon = itemIcon?.invoke(item),
            customIcon = customIcon?.let { iconContent -> { iconContent(item) } },
            enabled = enabled && itemEnabled(item),
            key = item,
        )
    }

    val groupRow: @Composable (Modifier) -> Unit = { rowModifier ->
        when (variant) {
            ButtonGroupVariant.Connected -> {
                ConnectedButtonGroupRow(
                    items = itemDataList,
                    minItemWidth = minItemWidth,
                    modifier = rowModifier,
                )
            }
            ButtonGroupVariant.Standard -> {
                StandardButtonGroupRow(
                    items = itemDataList,
                    scrollable = false,
                    minItemWidth = minItemWidth,
                    modifier = rowModifier,
                )
            }
            ButtonGroupVariant.Scrollable -> {
                StandardButtonGroupRow(
                    items = itemDataList,
                    scrollable = true,
                    minItemWidth = minItemWidth,
                    modifier = rowModifier,
                )
            }
        }
    }

    if (!title.isNullOrEmpty()) {
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 4.dp),
            )
            groupRow(Modifier)
        }
    } else {
        groupRow(modifier)
    }
}

/**
 * 按 [orderedItems] 物理顺序驱动的受控切换容器，支持可分档转场策略与重型分支保活。
 *
 * 当 [keepAlive] 为 `true` 时，已访问分支会保留在组合树中（非激活态零测量与零绘制），
 * 切换仅通过单驱动 Draw-Phase 图层完成，避免多输入框等重型表单反复冷重建掉帧。
 */
@Composable
fun <T> DirectionalSwitchContent(
    targetState: T,
    orderedItems: List<T>,
    modifier: Modifier = Modifier,
    transition: SwitchTransition = SwitchTransition.SharedAxis(),
    keepAlive: Boolean = false,
    contentKey: (T) -> Any = { it ?: Unit },
    label: String = "directional_switch_content",
    content: @Composable (T) -> Unit,
) {
    if (keepAlive) {
        KeepAliveSwitchContent(
            targetState = targetState,
            orderedItems = orderedItems,
            transition = transition,
            contentKey = contentKey,
            modifier = modifier,
            content = content,
        )
    } else {
        AnimatedContent(
            targetState = targetState,
            transitionSpec = {
                val sizeSpec = transition.sizeMode.toIntSizeSpec()
                when (transition) {
                    is SwitchTransition.SharedAxis -> {
                        val direction = MotionTokens.resolveSlideDirection(
                            orderedItems = orderedItems,
                            initial = initialState,
                            target = targetState,
                        )
                        MotionTokens.horizontalSlideTransition(
                            direction = direction,
                            slideRatio = transition.slideRatio,
                            clip = transition.clip,
                            sizeAnimationSpec = sizeSpec,
                        )
                    }
                    is SwitchTransition.Crossfade -> {
                        MotionTokens.crossfadeTransition(
                            clip = transition.clip,
                            sizeAnimationSpec = sizeSpec,
                        )
                    }
                }
            },
            contentKey = contentKey,
            label = label,
            modifier = modifier,
        ) { state ->
            content(state)
        }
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
    transition: SwitchTransition = SwitchTransition.SharedAxis(),
    keepAlive: Boolean = false,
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
            transition = transition,
            keepAlive = keepAlive,
            contentKey = contentKey,
            modifier = contentModifier,
            content = content,
        )
    }
}

// endregion

// region 2. 保活切换引擎与按钮行布局

private class MountedSwitchSlot<T>(
    val key: Any,
    state: T,
) {
    var state by mutableStateOf(state)
}

@Stable
private class KeepAliveSwitchCoordinator<T>(
    initialKey: Any,
    initialState: T,
) {
    val mountedSlots = mutableStateListOf(MountedSwitchSlot(key = initialKey, state = initialState))
    var settledKey by mutableStateOf(initialKey)
        private set
    var settledState by mutableStateOf(initialState)
        private set
    var exitingKey by mutableStateOf<Any?>(null)
        private set
    var slideDirection by mutableIntStateOf(1)
        private set
    var hasChildFocus: Boolean = false
    var lastLayoutHeight: Int = 0
    var transitionFromHeight: Int = 0
        private set
    // pendingGen 与 runningGen 同步标记首帧切换，避免 LaunchedEffect 介入前的单帧终态闪跳
    var pendingGen by mutableIntStateOf(0)
        private set
    var runningGen by mutableIntStateOf(0)
        private set
    val progress = Animatable(1f)

    fun syncTarget(targetKey: Any, targetState: T, orderedItems: List<T>) {
        val existingSlot = mountedSlots.firstOrNull { it.key == targetKey }
        if (existingSlot == null) {
            mountedSlots.add(MountedSwitchSlot(key = targetKey, state = targetState))
        } else if (existingSlot.state != targetState) {
            existingSlot.state = targetState
        }

        if (settledKey != targetKey) {
            val previousKey = settledKey
            val previousState = settledState
            settledKey = targetKey
            settledState = targetState
            exitingKey = previousKey
            transitionFromHeight = lastLayoutHeight
            slideDirection = MotionTokens.resolveSlideDirection(
                orderedItems = orderedItems,
                initial = previousState,
                target = targetState,
            )
            pendingGen++
        }
    }

    suspend fun runPendingTransition(activeGen: Int, sizeMode: SwitchSizeMode) {
        progress.snapTo(0f)
        runningGen = activeGen
        progress.animateTo(
            targetValue = 1f,
            animationSpec = sizeMode.toFloatSpec(),
        )
        if (pendingGen == activeGen) {
            exitingKey = null
        }
    }

    fun currentFraction(): Float =
        if (pendingGen != runningGen) 0f else progress.value.coerceIn(0f, 1f)
}

@Composable
private fun <T> KeepAliveSwitchContent(
    targetState: T,
    orderedItems: List<T>,
    transition: SwitchTransition,
    contentKey: (T) -> Any,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val targetKey = contentKey(targetState)
    val focusManager = LocalFocusManager.current
    val coordinator = remember { KeepAliveSwitchCoordinator(initialKey = targetKey, initialState = targetState) }

    SideEffect {
        coordinator.syncTarget(
            targetKey = targetKey,
            targetState = targetState,
            orderedItems = orderedItems,
        )
    }

    LaunchedEffect(targetKey) {
        if (coordinator.hasChildFocus) {
            focusManager.clearFocus()
        }
    }

    val pendingGen = coordinator.pendingGen
    LaunchedEffect(pendingGen) {
        if (pendingGen == 0) return@LaunchedEffect
        coordinator.runPendingTransition(activeGen = pendingGen, sizeMode = transition.sizeMode)
    }

    val slideRatio = (transition as? SwitchTransition.SharedAxis)?.slideRatio ?: 0f
    val activeExitingKey = coordinator.exitingKey
    val isTransitioning = activeExitingKey != null && activeExitingKey != targetKey

    val hostModifier = modifier
        .onFocusChanged { coordinator.hasChildFocus = it.hasFocus }
        .onSizeChanged { coordinator.lastLayoutHeight = it.height }
        .then(if (transition.clip && isTransitioning) Modifier.clipToBounds() else Modifier)

    Layout(
        modifier = hostModifier,
        content = {
            coordinator.mountedSlots.forEach { slot ->
                key(slot.key) {
                    Box(modifier = Modifier.layoutId(slot.key)) {
                        content(slot.state)
                    }
                }
            }
        },
    ) { measurables, constraints ->
        val childConstraints = constraints.copy(minHeight = 0)
        val targetMeasurable = measurables.firstOrNull { it.layoutId == targetKey }
        val exitingMeasurable = if (isTransitioning) {
            measurables.firstOrNull { it.layoutId == activeExitingKey }
        } else {
            null
        }

        val targetPlaceable = targetMeasurable?.measure(childConstraints)
        val exitingPlaceable = exitingMeasurable?.measure(childConstraints)

        val naturalWidth = maxOf(targetPlaceable?.width ?: 0, exitingPlaceable?.width ?: 0)
        val targetHeight = targetPlaceable?.height ?: 0
        val fromHeight = coordinator.transitionFromHeight

        val layoutWidth = constraints.constrainWidth(naturalWidth)
        val layoutHeight = if (isTransitioning && fromHeight > 0) {
            val fraction = coordinator.currentFraction()
            val interpolated = fromHeight + ((targetHeight - fromHeight) * fraction).roundToInt()
            constraints.constrainHeight(interpolated)
        } else {
            constraints.constrainHeight(targetHeight)
        }

        layout(layoutWidth, layoutHeight) {
            if (!isTransitioning) {
                targetPlaceable?.placeRelative(0, 0)
                return@layout
            }

            exitingPlaceable?.placeRelativeWithLayer(0, 0, zIndex = 0f) {
                val layer = resolveKeepAliveLayerState(
                    progress = coordinator.currentFraction(),
                    isEntering = false,
                    slideRatio = slideRatio,
                    direction = coordinator.slideDirection,
                    containerWidthPx = layoutWidth,
                )
                alpha = layer.alpha
                translationX = layer.translationX
            }

            targetPlaceable?.placeRelativeWithLayer(0, 0, zIndex = 1f) {
                val layer = resolveKeepAliveLayerState(
                    progress = coordinator.currentFraction(),
                    isEntering = true,
                    slideRatio = slideRatio,
                    direction = coordinator.slideDirection,
                    containerWidthPx = layoutWidth,
                )
                alpha = layer.alpha
                translationX = layer.translationX
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConnectedButtonGroupRow(
    items: List<ButtonGroupItemData>,
    modifier: Modifier = Modifier,
    minItemWidth: Dp? = null,
) {
    val count = items.size
    val toggleColors = defaultButtonGroupColors()

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        items.forEachIndexed { index, item ->
            val stableKey = item.key ?: index
            val interactionSource = remember(stableKey) { MutableInteractionSource() }
            ButtonGroupToggleItem(
                item = item,
                interactionSource = interactionSource,
                colors = toggleColors,
                shapes = connectedButtonShapes(index, count),
                softWrap = true,
                modifier = Modifier
                    .then(if (minItemWidth != null) Modifier.defaultMinSize(minWidth = minItemWidth) else Modifier)
                    .weight(1f)
                    .height(ButtonItemHeight),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StandardButtonGroupRow(
    items: List<ButtonGroupItemData>,
    modifier: Modifier = Modifier,
    scrollable: Boolean = false,
    minItemWidth: Dp? = null,
) {
    val toggleColors = defaultButtonGroupColors()

    val content: @Composable (Modifier) -> Unit = { groupModifier ->
        M3ButtonGroup(
            overflowIndicator = {},
            expandedRatio = ButtonGroupDefaults.ExpandedRatio,
            horizontalArrangement = ButtonGroupDefaults.HorizontalArrangement,
            modifier = groupModifier,
        ) {
            items.forEachIndexed { index, item ->
                customItem(
                    buttonGroupContent = {
                        val stableKey = item.key ?: index
                        val interactionSource = remember(stableKey) { MutableInteractionSource() }
                        val hasAnyIcon = item.icon != null || item.customIcon != null
                        val idealStart = if (hasAnyIcon) IdealStartPaddingWithIcon else IdealHorizontalPadding
                        // 将压缩预算对齐到可弹性收缩的留白余量，保证相邻挤压时先吸收留白而不截断文本
                        val compressionLimit =
                            (idealStart - MinHorizontalPadding).coerceAtLeast(0.dp) +
                                (IdealHorizontalPadding - MinHorizontalPadding).coerceAtLeast(0.dp)
                        ButtonGroupToggleItem(
                            item = item,
                            interactionSource = interactionSource,
                            colors = toggleColors,
                            shapes = null,
                            softWrap = false,
                            modifier = Modifier
                                .animateWidth(interactionSource = interactionSource, compressionLimit = compressionLimit)
                                .then(
                                    if (minItemWidth != null) {
                                        Modifier.defaultMinSize(minWidth = minItemWidth)
                                    } else {
                                        Modifier
                                    },
                                )
                                .height(ButtonItemHeight),
                        )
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
private fun ButtonGroupToggleItem(
    item: ButtonGroupItemData,
    interactionSource: MutableInteractionSource,
    colors: ToggleButtonColors,
    shapes: ToggleButtonShapes?,
    softWrap: Boolean,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val resolvedShapes = shapes ?: ToggleButtonDefaults.shapesFor(ToggleButtonDefaults.size)
    ToggleButton(
        checked = item.selected,
        onCheckedChange = {
            if (item.enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                item.onClick()
            }
        },
        shapes = resolvedShapes,
        interactionSource = interactionSource,
        enabled = item.enabled,
        contentPadding = ZeroContentPadding,
        colors = colors,
        modifier = modifier,
    ) {
        ButtonGroupItemContent(item = item, softWrap = softWrap)
    }
}

// endregion

// region 3. 按钮视觉与弹性留白容器

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun defaultButtonGroupColors() = ToggleButtonDefaults.colors(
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
    val idealStart = if (hasAnyIcon) IdealStartPaddingWithIcon else IdealHorizontalPadding
    FlexiblePaddingContent(
        idealStartPadding = idealStart,
        idealEndPadding = IdealHorizontalPadding,
        minHorizontalPadding = MinHorizontalPadding,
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
        val child = measurables.firstOrNull() ?: return@Layout layout(0, 0) {}
        val idealStartPx = idealStartPadding.roundToPx()
        val idealEndPx = idealEndPadding.roundToPx()
        val minPadPx = minHorizontalPadding.roundToPx()

        val contentMaxWidth = resolveFlexibleContentMaxWidth(
            availableMaxWidth = constraints.maxWidth,
            hasBoundedWidth = constraints.hasBoundedWidth,
            minPaddingPx = minPadPx,
        )
        val placeable = child.measure(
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

// region 4. 辅助契约与纯函数计算

internal data class KeepAliveLayerState(
    val alpha: Float,
    val translationX: Float,
)

/** 将单一转场进度映射到两段式透明与横向偏移，快退慢进避免新旧层叠糊影。 */
internal fun resolveKeepAliveLayerState(
    progress: Float,
    isEntering: Boolean,
    slideRatio: Float,
    direction: Int,
    containerWidthPx: Int,
): KeepAliveLayerState {
    val clamped = progress.coerceIn(0f, 1f)
    val maxOffset = containerWidthPx * slideRatio * direction
    return if (isEntering) {
        val enterFraction = ((clamped - KeepAliveEnterStartProgress) / (1f - KeepAliveEnterStartProgress))
            .coerceIn(0f, 1f)
        KeepAliveLayerState(
            alpha = enterFraction,
            translationX = maxOffset * (1f - enterFraction),
        )
    } else {
        val exitFraction = (clamped / KeepAliveExitEndProgress).coerceIn(0f, 1f)
        KeepAliveLayerState(
            alpha = 1f - exitFraction,
            translationX = -maxOffset * exitFraction,
        )
    }
}

private fun SwitchSizeMode.toIntSizeSpec(): FiniteAnimationSpec<IntSize> = when (this) {
    SwitchSizeMode.Smooth -> MotionTokens.SmoothPlacementIntSize
    SwitchSizeMode.Snappy -> MotionTokens.SnappyNoBounceIntSize
}

private fun SwitchSizeMode.toFloatSpec(): FiniteAnimationSpec<Float> = when (this) {
    SwitchSizeMode.Smooth -> MotionTokens.SmoothPlacementFloat
    SwitchSizeMode.Snappy -> MotionTokens.SnappyPlacementFloat
}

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
private fun connectedButtonShapes(index: Int, count: Int): ToggleButtonShapes = when {
    count <= 1 -> ToggleButtonDefaults.shapesFor(ToggleButtonDefaults.size)
    index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
    index == count - 1 -> ButtonGroupDefaults.connectedTrailingButtonShapes()
    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
}

private data class ButtonGroupItemData(
    val label: String,
    val selected: Boolean,
    val onClick: () -> Unit,
    val icon: ImageVector? = null,
    val customIcon: (@Composable () -> Unit)? = null,
    val enabled: Boolean = true,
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
