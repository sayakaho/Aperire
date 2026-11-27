@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private const val DisabledAlpha = 0.38f
private const val LeadingIconPressScaleDelta = 0.08f
private const val DropdownPillPressScaleDelta = 0.05f
private const val RadioPressScaleDelta = 0.06f
private const val SliderResetPressScaleDelta = 0.08f
private const val SliderValueEpsilon = 0.001f
private const val SliderDefaultAnchorFadeWindow = 0.06f
private val SliderPillHeight = 24.dp
private val SliderPillOuterCorner = 12.dp
private val SliderPillInnerCorner = 4.dp
private val SliderPillSplitGap = 2.dp
private val SliderResetPillWidth = 34.dp
private val SliderResetIconSize = 15.dp
private val SliderHeaderTopPadding = 8.dp
private val SliderHeaderBottomPadding = 4.dp
private val SliderDefaultNotchWidth = 3.dp
private val SliderDefaultNotchHeight = 22.dp
private val SliderDefaultNotchGap = 1.5.dp
private val SliderResetPillShape = RoundedCornerShape(
    topStart = SliderPillOuterCorner,
    bottomStart = SliderPillOuterCorner,
    topEnd = SliderPillInnerCorner,
    bottomEnd = SliderPillInnerCorner
)
private const val SliderHomingStiffness = 520f
private const val SliderHomingThresholdFraction = 0.0005f
private const val SliderHomingMinThreshold = 0.0001f
private val NavigationArrowPressNudge = 2.5.dp
private val PressedInnerCorner = 12.dp
private val PressedOuterCornerDelta = 2.dp
private val PressedStandaloneCornerDelta = 4.dp
private val PressedCornerMax = 22.dp
private val SegmentedItemSpacing = AperireListSpacing.SegmentedItemGap
private val DefaultSingleSegmentShape: CornerBasedShape = RoundedCornerShape(16.dp)
private val DefaultTopSegmentShape: CornerBasedShape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 4.dp, bottomEnd = 4.dp)
private val DefaultBottomSegmentShape: CornerBasedShape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
private val DefaultMiddleSegmentShape: CornerBasedShape = RoundedCornerShape(4.dp)
private val DefaultPressedSingleSegmentShape: CornerBasedShape = RoundedCornerShape(20.dp)
private val DefaultPressedTopSegmentShape: CornerBasedShape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 12.dp, bottomEnd = 12.dp)
private val DefaultPressedBottomSegmentShape: CornerBasedShape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
private val DefaultPressedMiddleSegmentShape: CornerBasedShape = RoundedCornerShape(12.dp)
private val StandaloneShape: CornerBasedShape = DefaultSingleSegmentShape

object AperireListSpacing {
    val SegmentedItemGap: Dp = 2.dp
    val HeaderBottomGap: Dp = 6.dp
    val BlockGap: Dp = 10.dp
    val SectionGap: Dp = 20.dp
}

val LocalSegmentedListItemShapes = compositionLocalOf<ListItemShapes?> { null }
val LocalSegmentedShape = compositionLocalOf<CornerBasedShape?> { null }
val LocalSegmentedContainerColor = compositionLocalOf<Color?> { null }

@Composable
fun defaultSegmentedContainerColor(): Color =
    LocalSegmentedContainerColor.current ?: MaterialTheme.colorScheme.surfaceBright

// region 1. 契约与分段条目

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier
            .fadeDuringSliderPeek()
            .padding(start = 6.dp, top = 8.dp, bottom = 4.dp),
    )
}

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
    val shapes = currentSegmentedShapes()
    val pressFeedback = rememberSegmentedPressFeedback(
        interactionSource = interactionSource,
        shapes = shapes,
        enabled = enabled,
    )
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    CompositionLocalProvider(LocalRippleConfiguration provides null) {
        SegmentedListItem(
            onClick = onClick,
            onLongClick = hapticLongClick,
            interactionSource = interactionSource,
            shapes = shapes,
            verticalAlignment = Alignment.CenterVertically,
            colors = ListItemDefaults.expressiveSegmentedColors(),
            leadingContent = icon?.let {
                {
                    SegmentedLeadingIcon(
                        icon = it,
                        modifier = Modifier.graphicsLayer {
                            val scale = 1f - LeadingIconPressScaleDelta * pressFeedback.pressProgress.value
                            scaleX = scale
                            scaleY = scale
                        }
                    )
                }
            },
            content = { SegmentedItemTitle(title, enabled) },
            supportingContent = subtitle?.let { { SegmentedItemSubtitle(it, enabled) } },
            trailingContent = {
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    tint = if (enabled) MaterialTheme.colorScheme.outline
                    else MaterialTheme.colorScheme.outline.copy(alpha = DisabledAlpha),
                    modifier = Modifier.graphicsLayer {
                        val nudge = NavigationArrowPressNudge.toPx() * pressFeedback.pressProgress.value
                        translationX = if (isRtl) -nudge else nudge
                    }
                )
            },
            modifier = modifier
                .fadeDuringSliderPeek()
                .fillMaxWidth()
                .indication(interactionSource, pressFeedback.ripple)
                .onPressDownPrewarm(onPressDown, guardScroll = guardScroll),
            enabled = enabled
        )
    }
}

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
    val shapes = currentSegmentedShapes()
    val pressFeedback = rememberSegmentedPressFeedback(
        interactionSource = interactionSource,
        shapes = shapes,
        enabled = enabled,
    )

    CompositionLocalProvider(LocalRippleConfiguration provides null) {
        SegmentedListItem(
            onClick = { onCheckedChange(!checked) },
            onLongClick = hapticLongClick,
            interactionSource = interactionSource,
            shapes = shapes,
            verticalAlignment = Alignment.CenterVertically,
            colors = ListItemDefaults.expressiveSegmentedColors(),
            leadingContent = icon?.let {
                {
                    SegmentedLeadingIcon(
                        icon = it,
                        modifier = Modifier.graphicsLayer {
                            val scale = 1f - LeadingIconPressScaleDelta * pressFeedback.pressProgress.value
                            scaleX = scale
                            scaleY = scale
                        }
                    )
                }
            },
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
            modifier = modifier
                .fadeDuringSliderPeek()
                .fillMaxWidth()
                .indication(interactionSource, pressFeedback.ripple),
            enabled = enabled
        )
    }
}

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
    menuWidth: Dp = 200.dp,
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
    val shapes = currentSegmentedShapes()
    val pressFeedback = rememberSegmentedPressFeedback(
        interactionSource = interactionSource,
        shapes = shapes,
        enabled = enabled,
    )
    val parentRippleConfig = LocalRippleConfiguration.current

    CompositionLocalProvider(LocalRippleConfiguration provides null) {
        SegmentedListItem(
            onClick = openMenu,
            interactionSource = interactionSource,
            shapes = shapes,
            verticalAlignment = Alignment.CenterVertically,
            colors = ListItemDefaults.expressiveSegmentedColors(),
            leadingContent = icon?.let {
                {
                    SegmentedLeadingIcon(
                        icon = it,
                        modifier = Modifier.graphicsLayer {
                            val scale = 1f - LeadingIconPressScaleDelta * pressFeedback.pressProgress.value
                            scaleX = scale
                            scaleY = scale
                        }
                    )
                }
            },
            content = { SegmentedItemTitle(title, enabled) },
            supportingContent = subtitle?.let { { SegmentedItemSubtitle(it, enabled) } },
            trailingContent = {
                CompositionLocalProvider(LocalRippleConfiguration provides parentRippleConfig) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pillLeadingContent?.invoke()

                        Box {
                            Surface(
                                shape = PillShape,
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.graphicsLayer {
                                    val scale = 1f - DropdownPillPressScaleDelta * pressFeedback.pressProgress.value
                                    scaleX = scale
                                    scaleY = scale
                                }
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
                                width = menuWidth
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
                }
            },
            modifier = modifier
                .fadeDuringSliderPeek()
                .fillMaxWidth()
                .indication(interactionSource, pressFeedback.ripple),
            enabled = enabled
        )
    }
}

@Composable
fun SegmentedRadioItem(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    colors: ListItemColors = ListItemDefaults.expressiveSegmentedColors(),
    onLongClick: (() -> Unit)? = null
) {
    val hapticLongClick = rememberHapticLongClick(onLongClick)
    val interactionSource = remember { MutableInteractionSource() }
    val baseShapes = currentSegmentedShapes()
    val shapes = remember(baseShapes, selected) {
        if (selected) baseShapes.copy(pressedShape = baseShapes.selectedShape) else baseShapes
    }
    val pressFeedback = rememberSegmentedPressFeedback(
        interactionSource = interactionSource,
        shapes = shapes,
        enabled = enabled,
        selected = selected,
        rippleColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.primary,
    )

    CompositionLocalProvider(LocalRippleConfiguration provides null) {
        SegmentedListItem(
            selected = selected,
            onClick = onClick,
            onLongClick = hapticLongClick,
            interactionSource = interactionSource,
            shapes = shapes,
            verticalAlignment = Alignment.CenterVertically,
            colors = colors,
            leadingContent = icon?.let {
                {
                    SegmentedLeadingIcon(
                        icon = it,
                        modifier = Modifier.graphicsLayer {
                            val scale = 1f - LeadingIconPressScaleDelta * pressFeedback.pressProgress.value
                            scaleX = scale
                            scaleY = scale
                        },
                        containerColor = if (selected) MaterialTheme.colorScheme.surfaceBright
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = if (selected) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            content = {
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
                    enabled = enabled,
                    modifier = Modifier.graphicsLayer {
                        val scale = 1f - RadioPressScaleDelta * pressFeedback.pressProgress.value
                        scaleX = scale
                        scaleY = scale
                    }
                )
            },
            modifier = modifier
                .fadeDuringSliderPeek()
                .fillMaxWidth()
                .indication(interactionSource, pressFeedback.ripple),
            enabled = enabled
        )
    }
}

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
    val peekController = LocalSliderPeekController.current
    val peekProgress = LocalSliderPeekProgress.current
    val peekToken = remember { Any() }
    val sliderInteractionSource = remember { MutableInteractionSource() }
    val isSliderDragged by sliderInteractionSource.collectIsDraggedAsState()
    val isSliderPressed by sliderInteractionSource.collectIsPressedAsState()
    val isInteractingWithSlider = enabled && (isSliderDragged || isSliderPressed)

    LaunchedEffect(peekController, isInteractingWithSlider) {
        if (peekController != null) {
            if (isInteractingWithSlider) {
                peekController.beginPeek(peekToken)
            } else {
                peekController.endPeek(peekToken)
            }
        }
    }
    DisposableEffect(peekController) {
        onDispose {
            peekController?.endPeek(peekToken)
        }
    }

    val isPeekOwner = peekController != null && peekController.activeSliderToken === peekToken
    val effectiveShape = if (isPeekOwner) StandaloneShape else shape

    val rangeSpan = valueRange.endInclusive - valueRange.start
    val snapValue: (Float) -> Float = remember(valueRange, step, steps) {
        { raw ->
            val effectiveStep = when {
                step != null && step > 0f -> step
                steps > 0 && rangeSpan > 0f -> rangeSpan / (steps + 1)
                else -> null
            }
            if (effectiveStep != null && effectiveStep > 0f) {
                val count = ((raw - valueRange.start) / effectiveStep).roundToInt()
                (valueRange.start + count * effectiveStep).coerceIn(valueRange.start, valueRange.endInclusive)
            } else {
                raw.coerceIn(valueRange.start, valueRange.endInclusive)
            }
        }
    }

    // 使用连续轨道避免离散 steps 导致的归巢跳帧与大量 tick 重绘，步进吸附由 snapValue 统一保证
    val sliderState = rememberSliderState(
        value = value.coerceIn(valueRange.start, valueRange.endInclusive),
        steps = 0,
        trackRange = valueRange
    )
    val coroutineScope = rememberCoroutineScope()
    val tracker = remember { SliderHomingTracker(value.coerceIn(valueRange.start, valueRange.endInclusive)) }
    val latestOnValueChangeFinished = rememberUpdatedState(onValueChangeFinished)
    val latestOnValueChange = rememberUpdatedState(onValueChange)
    val latestOnResetToDefault = rememberUpdatedState(onResetToDefault)

    DisposableEffect(tracker) {
        onDispose {
            tracker.job?.cancel()
            tracker.job = null
            tracker.target = null
            if (tracker.pendingResetFinish) {
                tracker.pendingResetFinish = false
                latestOnValueChangeFinished.value?.invoke()
            }
        }
    }

    LaunchedEffect(value, valueRange) {
        val coerced = value.coerceIn(valueRange.start, valueRange.endInclusive)
        tracker.lastSnapped = coerced
        val activeTarget = tracker.target
        if (activeTarget != null && abs(coerced - activeTarget) <= SliderValueEpsilon) {
            return@LaunchedEffect
        }
        tracker.job?.cancel()
        tracker.job = null
        tracker.target = null
        tracker.pendingResetFinish = false
        if (sliderState.value != coerced) {
            sliderState.value = coerced
        }
    }

    val clampedDefault = defaultValue.coerceIn(valueRange.start, valueRange.endInclusive)
    val isModified = abs(value - defaultValue) > SliderValueEpsilon
    val showReset = enabled && isModified

    val handleReset: () -> Unit = remember(defaultValue, valueRange, snapValue, sliderState) {
        {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            val snappedDefault = snapValue(defaultValue)
            val visualStart = sliderState.value
            tracker.lastSnapped = snappedDefault
            tracker.job?.cancel()
            tracker.target = snappedDefault
            tracker.pendingResetFinish = true
            val span = valueRange.endInclusive - valueRange.start
            val threshold = (span * SliderHomingThresholdFraction).coerceAtLeast(SliderHomingMinThreshold)
            val homingSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = SliderHomingStiffness,
                visibilityThreshold = threshold
            )
            tracker.job = coroutineScope.launch {
                var completed = false
                try {
                    val animatable = Animatable(visualStart, visibilityThreshold = threshold)
                    animatable.animateTo(
                        targetValue = snappedDefault,
                        animationSpec = homingSpec
                    ) {
                        sliderState.value = this.value.coerceIn(valueRange.start, valueRange.endInclusive)
                    }
                    sliderState.value = snappedDefault
                    completed = true
                } finally {
                    tracker.target = null
                    tracker.job = null
                    if (completed && tracker.pendingResetFinish) {
                        tracker.pendingResetFinish = false
                        latestOnValueChangeFinished.value?.invoke()
                    }
                }
            }
            val customReset = latestOnResetToDefault.value
            if (customReset != null) {
                customReset()
            } else {
                latestOnValueChange.value(snappedDefault)
            }
        }
    }

    val peekModifier = if (peekController == null) {
        Modifier
    } else {
        Modifier.graphicsLayer {
            val p = peekProgress()
            alpha = if (isPeekOwner) {
                (1f - 0.08f * p).coerceIn(0f, 1f)
            } else {
                (1f - p).coerceIn(0f, 1f)
            }
        }
    }

    val sliderColors = SliderDefaults.colors(
        thumbColor = MaterialTheme.colorScheme.primary,
        activeTrackColor = MaterialTheme.colorScheme.primary,
        inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    )
    val defaultFraction = if (rangeSpan > 0f) {
        ((clampedDefault - valueRange.start) / rangeSpan).coerceIn(0f, 1f)
    } else {
        0f
    }

    Column(
        modifier = modifier
            .then(peekModifier)
            .fillMaxWidth()
            .clip(effectiveShape)
            .background(containerColor)
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(top = SliderHeaderTopPadding, bottom = SliderHeaderBottomPadding)
            ) {
                SegmentedItemTitle(title, enabled)
                if (subtitle != null) {
                    SegmentedItemSubtitle(subtitle, enabled)
                }
            }
            Spacer(modifier = Modifier.width(8.dp))

            SegmentedSliderValuePillCluster(
                valueBadgeText = valueBadgeText,
                showReset = showReset,
                enabled = enabled,
                onReset = handleReset
            )
        }

        val notchColor = MaterialTheme.colorScheme.tertiary

        Slider(
            state = sliderState,
            interactionSource = sliderInteractionSource,
            onValueChange = { raw ->
                if (tracker.job != null) {
                    tracker.job?.cancel()
                    tracker.job = null
                    tracker.target = null
                    tracker.pendingResetFinish = false
                }
                val snapped = snapValue(raw)
                val crossedIntoDefault =
                    abs(tracker.lastSnapped - clampedDefault) > SliderValueEpsilon &&
                        abs(snapped - clampedDefault) <= SliderValueEpsilon
                tracker.lastSnapped = snapped
                sliderState.value = snapped
                if (crossedIntoDefault) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onValueChange(snapped)
            },
            onValueChangeFinished = onValueChangeFinished,
            enabled = enabled,
            colors = sliderColors,
            track = { state ->
                SliderDefaults.Track(
                    sliderState = state,
                    enabled = enabled,
                    colors = sliderColors,
                    modifier = Modifier.drawWithContent {
                        drawContent()
                        if (rangeSpan <= 0f) return@drawWithContent
                        val currentFraction = ((state.value - valueRange.start) / rangeSpan).coerceIn(0f, 1f)
                        val distanceToDefault = abs(currentFraction - defaultFraction)
                        val visibilityProgress = (distanceToDefault / SliderDefaultAnchorFadeWindow).coerceIn(0f, 1f)
                        if (visibilityProgress <= 0f) return@drawWithContent

                        val isRtl = layoutDirection == LayoutDirection.Rtl
                        val inset = (size.height / 2f).coerceAtMost(size.width / 2f)
                        val usableWidth = (size.width - inset * 2f).coerceAtLeast(0f)
                        val anchorX = if (isRtl) {
                            size.width - inset - usableWidth * defaultFraction
                        } else {
                            inset + usableWidth * defaultFraction
                        }

                        val widthScale = 0.6f + 0.4f * visibilityProgress
                        val heightScale = 0.55f + 0.45f * visibilityProgress
                        val notchWidthPx = SliderDefaultNotchWidth.toPx() * widthScale
                        val notchHeightPx = SliderDefaultNotchHeight.toPx() * heightScale
                        val gapPx = SliderDefaultNotchGap.toPx() * visibilityProgress
                        val enabledFactor = if (enabled) 1f else DisabledAlpha
                        val centerY = size.height / 2f

                        val cutoutWidth = notchWidthPx + gapPx * 2f
                        val cutoutHeight = notchHeightPx + gapPx * 2f
                        drawRoundRect(
                            color = containerColor.copy(alpha = visibilityProgress),
                            topLeft = Offset(anchorX - cutoutWidth / 2f, centerY - cutoutHeight / 2f),
                            size = Size(cutoutWidth, cutoutHeight),
                            cornerRadius = CornerRadius(cutoutWidth / 2f, cutoutWidth / 2f)
                        )
                        drawRoundRect(
                            color = notchColor.copy(alpha = 0.92f * visibilityProgress * enabledFactor),
                            topLeft = Offset(anchorX - notchWidthPx / 2f, centerY - notchHeightPx / 2f),
                            size = Size(notchWidthPx, notchHeightPx),
                            cornerRadius = CornerRadius(notchWidthPx / 2f, notchWidthPx / 2f)
                        )
                    }
                )
            },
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

private class SliderHomingTracker(initialValue: Float) {
    var job: Job? = null
    var target: Float? = null
    var lastSnapped: Float = initialValue
    var pendingResetFinish: Boolean = false
}

/** 固定 24dp 视觉胶囊高度，并把 Header 上下 12dp 留白吸收进重置按钮点击热区以消除布局高度跳动。 */
@Composable
private fun SegmentedSliderValuePillCluster(
    valueBadgeText: String,
    showReset: Boolean,
    enabled: Boolean,
    onReset: () -> Unit,
) {
    val valueStartCornerState = animateDpAsState(
        targetValue = if (showReset) SliderPillInnerCorner else SliderPillOuterCorner,
        animationSpec = MotionTokens.snappyToggle(),
        label = "slider_value_pill_corner"
    )
    val iconRotationState = animateFloatAsState(
        targetValue = if (showReset) 0f else -180f,
        animationSpec = MotionTokens.SnappyToggleFloat,
        label = "slider_reset_icon_rotation"
    )
    val resetInteractionSource = remember { MutableInteractionSource() }
    val isResetPressed by resetInteractionSource.collectIsPressedAsState()
    val resetPressProgressState = animateFloatAsState(
        targetValue = if (isResetPressed) 1f else 0f,
        animationSpec = MotionTokens.SnappyPlacementFloat,
        label = "slider_reset_press_scale"
    )
    val resetContentDescription = stringResource(R.string.action_reset)

    Row(verticalAlignment = Alignment.CenterVertically) {
        AnimatedVisibility(
            visible = showReset,
            enter = fadeIn(MotionTokens.SnappyPlacementFloat) + expandHorizontally(
                animationSpec = MotionTokens.SnappyNoBounceIntSize,
                expandFrom = Alignment.End
            ),
            exit = fadeOut(MotionTokens.SnappyPlacementFloat) + shrinkHorizontally(
                animationSpec = MotionTokens.SnappyNoBounceIntSize,
                shrinkTowards = Alignment.End
            )
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clickable(
                            interactionSource = resetInteractionSource,
                            indication = null,
                            role = Role.Button,
                            onClickLabel = resetContentDescription,
                            onClick = onReset
                        )
                        .padding(top = SliderHeaderTopPadding, bottom = SliderHeaderBottomPadding)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .graphicsLayer {
                                val scale = 1f - SliderResetPressScaleDelta * resetPressProgressState.value
                                scaleX = scale
                                scaleY = scale
                            }
                            .width(SliderResetPillWidth)
                            .height(SliderPillHeight)
                            .clip(SliderResetPillShape)
                            .background(MaterialTheme.colorScheme.tertiaryContainer)
                            .indication(
                                interactionSource = resetInteractionSource,
                                indication = ripple(color = MaterialTheme.colorScheme.onTertiaryContainer)
                            )
                    ) {
                        Icon(
                            imageVector = Icons.Default.RestartAlt,
                            contentDescription = resetContentDescription,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier
                                .size(SliderResetIconSize)
                                .graphicsLayer { rotationZ = iconRotationState.value }
                        )
                    }
                }
                Spacer(modifier = Modifier.width(SliderPillSplitGap))
            }
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .padding(top = SliderHeaderTopPadding, bottom = SliderHeaderBottomPadding)
                .height(SliderPillHeight)
                .graphicsLayer {
                    val startCorner = valueStartCornerState.value
                    shape = RoundedCornerShape(
                        topStart = startCorner,
                        bottomStart = startCorner,
                        topEnd = SliderPillOuterCorner,
                        bottomEnd = SliderPillOuterCorner
                    )
                    clip = true
                }
                .background(
                    MaterialTheme.colorScheme.secondaryContainer.copy(
                        alpha = if (enabled) 1f else DisabledAlpha
                    )
                )
                .padding(horizontal = 10.dp)
        ) {
            Text(
                text = valueBadgeText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(
                    alpha = if (enabled) 1f else DisabledAlpha
                )
            )
        }
    }
}

@Composable
fun ExpressiveSegmentedListItem(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onPressDown: (() -> Unit)? = null,
    guardScroll: Boolean = true,
    shapes: ListItemShapes = currentSegmentedShapes(),
    selected: Boolean = false,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    colors: ListItemColors? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val hapticLongClick = rememberHapticLongClick(onLongClick)
    val resolvedShapes = remember(shapes, selected) {
        if (selected) shapes.copy(pressedShape = shapes.selectedShape) else shapes
    }
    val pressFeedback = rememberSegmentedPressFeedback(
        interactionSource = interactionSource,
        shapes = resolvedShapes,
        enabled = true,
        selected = selected,
        rippleColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.primary,
    )
    val parentRippleConfig = LocalRippleConfiguration.current

    CompositionLocalProvider(LocalRippleConfiguration provides null) {
        SegmentedListItem(
            selected = selected,
            onClick = onClick ?: {},
            onLongClick = hapticLongClick,
            shapes = resolvedShapes,
            verticalAlignment = Alignment.CenterVertically,
            colors = colors ?: ListItemDefaults.expressiveSegmentedColors(),
            leadingContent = restoreRippleSlot(parentRippleConfig, leadingContent),
            trailingContent = restoreRippleSlot(parentRippleConfig, trailingContent),
            supportingContent = restoreRippleSlot(parentRippleConfig, supportingContent),
            content = {
                CompositionLocalProvider(LocalRippleConfiguration provides parentRippleConfig, content = content)
            },
            interactionSource = interactionSource,
            modifier = modifier
                .fadeDuringSliderPeek()
                .fillMaxWidth()
                .indication(interactionSource, pressFeedback.ripple)
                .onPressDownPrewarm(onPressDown, guardScroll = guardScroll)
        )
    }
}

private fun restoreRippleSlot(
    configuration: RippleConfiguration?,
    slot: (@Composable () -> Unit)?,
): (@Composable () -> Unit)? = slot?.let { content ->
    {
        CompositionLocalProvider(LocalRippleConfiguration provides configuration, content = content)
    }
}

// endregion

// region 2. 容器与作用域

@Composable
fun SegmentedGroup(
    modifier: Modifier = Modifier,
    outerCorner: Dp = 16.dp,
    innerCorner: Dp = 4.dp,
    containerColor: Color = MaterialTheme.colorScheme.surfaceBright,
    content: SegmentedGroupScope.() -> Unit
) {
    val scope = SegmentedGroupScope().apply(content)
    // 动态块即便当前目标态为空也必须保持挂载，避免直接卸载丢失退场收缩动画
    val mountedElements = scope.elements.filter { element ->
        element is AnimatedSegmentedGroupItems<*> || element.hasVisibleItems()
    }
    if (mountedElements.isEmpty()) return

    val hasAnimatedBlocks = mountedElements.any { it is AnimatedSegmentedGroupItems<*> }
    val activeFlags = mountedElements.map { it.hasVisibleItems() }

    Column(modifier = modifier) {
        mountedElements.forEachIndexed { elemIndex, element ->
            val hasActivePrior = (0 until elemIndex).any { activeFlags[it] }
            val hasActiveSubsequent = ((elemIndex + 1) until mountedElements.size).any { activeFlags[it] }

            when (element) {
                is SingleSegmentedGroupItem -> key(element.data.key ?: elemIndex) {
                    val slotModifier = if (hasActivePrior) {
                        Modifier.padding(top = SegmentedItemSpacing)
                    } else {
                        Modifier
                    }
                    SegmentedItemHost(
                        itemData = element.data,
                        isTop = !hasActivePrior,
                        isBottom = !hasActiveSubsequent,
                        outerCorner = outerCorner,
                        innerCorner = innerCorner,
                        groupContainerColor = containerColor,
                        animateCorners = hasAnimatedBlocks,
                        modifier = slotModifier,
                    )
                }

                is AnimatedSegmentedGroupItems<*> -> RenderAnimatedSegmentedItems(
                    element = element,
                    hasActivePrior = hasActivePrior,
                    hasActiveSubsequent = hasActiveSubsequent,
                    outerCorner = outerCorner,
                    innerCorner = innerCorner,
                    containerColor = containerColor,
                )
            }
        }
    }
}

@Composable
private fun SegmentedItemHost(
    itemData: SegmentedGroupItemData,
    isTop: Boolean,
    isBottom: Boolean,
    outerCorner: Dp,
    innerCorner: Dp,
    groupContainerColor: Color?,
    modifier: Modifier = Modifier,
    animateCorners: Boolean = false,
) {
    val baseShape: CornerBasedShape = if (animateCorners) {
        val topCorner by animateDpAsState(
            targetValue = if (isTop) outerCorner else innerCorner,
            animationSpec = MotionTokens.smoothPlacement(),
            label = "segmented_item_top_corner",
        )
        val bottomCorner by animateDpAsState(
            targetValue = if (isBottom) outerCorner else innerCorner,
            animationSpec = MotionTokens.smoothPlacement(),
            label = "segmented_item_bottom_corner",
        )
        RoundedCornerShape(
            topStart = topCorner,
            topEnd = topCorner,
            bottomStart = bottomCorner,
            bottomEnd = bottomCorner,
        )
    } else {
        remember(isTop, isBottom, outerCorner, innerCorner) {
            segmentedItemShape(isTop, isBottom, outerCorner, innerCorner)
        }
    }
    val pressedShape: CornerBasedShape = remember(isTop, isBottom, outerCorner, innerCorner) {
        pressedSegmentedItemShape(isTop, isBottom, outerCorner, innerCorner)
    }
    val itemShapes = rememberExpressiveShapes(baseShape, pressedShape)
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

/**
 * Declares structured settings sections directly in a [LazyListScope] with automatic,
 * contract-enforced vertical spacing across headers, standalone blocks (cards, button groups,
 * galleries), and segmented groups without sacrificing per-row lazy virtualization.
 */
fun LazyListScope.settingsSections(
    headerBottomSpacing: Dp = AperireListSpacing.HeaderBottomGap,
    blockSpacing: Dp = AperireListSpacing.BlockGap,
    sectionSpacing: Dp = AperireListSpacing.SectionGap,
    content: SettingsSectionsScope.() -> Unit,
) {
    val scope = SettingsSectionsScope().apply(content)
    val resolvedSections = scope.sections.mapNotNull { section ->
        val visibleBlocks = section.blocks.mapNotNull { block ->
            when (block) {
                is SettingsSectionBlock.Standalone -> block
                is SettingsSectionBlock.Segmented -> {
                    val visibleEntries = block.entries.filter { it.data.visible }
                    if (visibleEntries.isEmpty()) null else block.copy(entries = visibleEntries)
                }
            }
        }
        if (section.header == null && visibleBlocks.isEmpty()) null
        else ResolvedSettingsSection(
            keyPrefix = section.keyPrefix,
            header = section.header,
            blocks = visibleBlocks,
        )
    }

    resolvedSections.forEachIndexed { sectionIndex, section ->
        val isLastSection = sectionIndex == resolvedSections.lastIndex

        section.header?.let { headerContent ->
            val headerBottom = resolveSectionHeaderBottomSpacing(
                hasBlocks = section.blocks.isNotEmpty(),
                isLastSection = isLastSection,
                headerBottomSpacing = headerBottomSpacing,
                sectionSpacing = sectionSpacing,
            )
            item(
                key = "${section.keyPrefix}_header",
                contentType = "settings_section_header",
            ) {
                Box(
                    modifier = Modifier
                        .fadeDuringSliderPeek()
                        .fillMaxWidth()
                        .padding(bottom = headerBottom)
                ) {
                    headerContent()
                }
            }
        }

        section.blocks.forEachIndexed { blockIndex, block ->
            val isLastBlockInSection = blockIndex == section.blocks.lastIndex
            val blockBottom = resolveSectionBlockBottomSpacing(
                isLastBlockInSection = isLastBlockInSection,
                isLastSection = isLastSection,
                blockSpacing = blockSpacing,
                sectionSpacing = sectionSpacing,
            )

            when (block) {
                is SettingsSectionBlock.Standalone -> {
                    item(
                        key = "${section.keyPrefix}_${block.key}",
                        contentType = block.contentType,
                    ) {
                        Box(modifier = Modifier.fillMaxWidth().padding(bottom = blockBottom)) {
                            block.content()
                        }
                    }
                }

                is SettingsSectionBlock.Segmented -> {
                    val lastEntryIndex = block.entries.lastIndex
                    val groupPrefix = if (block.key != null) {
                        "${section.keyPrefix}_${block.key}"
                    } else {
                        section.keyPrefix
                    }

                    block.entries.forEachIndexed { entryIndex, entry ->
                        val isTop = entryIndex == 0
                        val isBottom = entryIndex == lastEntryIndex
                        val resolvedKey = entry.data.key?.let { "${groupPrefix}_$it" } ?: "${groupPrefix}_$entryIndex"
                        val itemBottom = if (isBottom) blockBottom else SegmentedItemSpacing
                        val slotModifier = if (itemBottom > 0.dp) {
                            Modifier.padding(bottom = itemBottom)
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
                                outerCorner = block.outerCorner,
                                innerCorner = block.innerCorner,
                                groupContainerColor = block.containerColor,
                                modifier = slotModifier,
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun resolveSectionHeaderBottomSpacing(
    hasBlocks: Boolean,
    isLastSection: Boolean,
    headerBottomSpacing: Dp = AperireListSpacing.HeaderBottomGap,
    sectionSpacing: Dp = AperireListSpacing.SectionGap,
): Dp = when {
    hasBlocks -> headerBottomSpacing
    isLastSection -> 0.dp
    else -> sectionSpacing
}

internal fun resolveSectionBlockBottomSpacing(
    isLastBlockInSection: Boolean,
    isLastSection: Boolean,
    blockSpacing: Dp = AperireListSpacing.BlockGap,
    sectionSpacing: Dp = AperireListSpacing.SectionGap,
): Dp = when {
    !isLastBlockInSection -> blockSpacing
    !isLastSection -> sectionSpacing
    else -> 0.dp
}

class SettingsSectionsScope {
    internal val sections = mutableListOf<SettingsSectionData>()

    fun section(
        keyPrefix: String,
        @StringRes titleRes: Int? = null,
        header: (@Composable () -> Unit)? = null,
        content: SettingsSectionScope.() -> Unit,
    ) {
        val resolvedHeader: (@Composable () -> Unit)? = header ?: titleRes?.let { res ->
            {
                Text(
                    text = stringResource(res),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
        val sectionScope = SettingsSectionScope().apply(content)
        sections.add(
            SettingsSectionData(
                keyPrefix = keyPrefix,
                header = resolvedHeader,
                blocks = sectionScope.blocks,
            )
        )
    }
}

class SettingsSectionScope {
    internal val blocks = mutableListOf<SettingsSectionBlock>()

    fun block(
        key: String,
        contentType: Any? = "settings_block",
        content: @Composable () -> Unit,
    ) {
        blocks.add(
            SettingsSectionBlock.Standalone(
                key = key,
                contentType = contentType,
                content = content,
            )
        )
    }

    fun segmentedGroup(
        key: String? = null,
        outerCorner: Dp = 16.dp,
        innerCorner: Dp = 4.dp,
        containerColor: Color? = null,
        content: SegmentedLazyGroupScope.() -> Unit,
    ) {
        val groupScope = SegmentedLazyGroupScope().apply(content)
        blocks.add(
            SettingsSectionBlock.Segmented(
                key = key,
                outerCorner = outerCorner,
                innerCorner = innerCorner,
                containerColor = containerColor,
                entries = groupScope.entries,
            )
        )
    }

    /**
     * 声明由 [ButtonGroup] 驱动的模式设置块：支持在同一分段卡片组内混排静止共通项（`item`）
     * 与随模式定向滑切的独有项（`modeItems`），自动维持圆角衔接与平滑高度变形。
     */
    fun <T> modeSegmentedGroup(
        key: String,
        modes: List<T>,
        selectedMode: T,
        onSelectMode: (T) -> Unit,
        variant: ButtonGroupVariant = ButtonGroupVariant.Connected,
        enabled: Boolean = true,
        minItemWidth: Dp? = null,
        outerCorner: Dp = 16.dp,
        innerCorner: Dp = 4.dp,
        containerColor: Color? = null,
        modeIcon: ((T) -> ImageVector?)? = null,
        customModeIcon: (@Composable (T) -> Unit)? = null,
        modeLabel: @Composable (T) -> String = { it.toString() },
        content: ModeSegmentedGroupScope<T>.() -> Unit,
    ) {
        block(key = "${key}_selector", contentType = "mode_selector") {
            ButtonGroup(
                items = modes,
                selectedItem = selectedMode,
                onItemSelected = onSelectMode,
                variant = variant,
                enabled = enabled,
                minItemWidth = minItemWidth,
                itemIcon = modeIcon,
                customIcon = customModeIcon,
                itemLabel = modeLabel,
                modifier = Modifier
                    .fadeDuringSliderPeek()
                    .fillMaxWidth(),
            )
        }
        block(key = "${key}_content", contentType = "mode_segmented_group") {
            SegmentedGroup(
                outerCorner = outerCorner,
                innerCorner = innerCorner,
                containerColor = containerColor ?: defaultSegmentedContainerColor(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                ModeSegmentedGroupScope(
                    selectedMode = selectedMode,
                    modes = modes,
                    delegate = this,
                ).apply(content)
            }
        }
    }
}

class ModeSegmentedGroupScope<T> internal constructor(
    private val selectedMode: T,
    private val modes: List<T>,
    private val delegate: SegmentedGroupScope,
) {
    fun item(
        key: Any? = null,
        visible: Boolean = true,
        containerColor: Color? = null,
        content: @Composable () -> Unit,
    ) {
        delegate.item(
            key = key,
            visible = visible,
            containerColor = containerColor,
            content = content,
        )
    }

    fun <I> items(
        items: List<I>,
        key: ((I) -> Any)? = null,
        visible: (I) -> Boolean = { true },
        containerColor: ((I) -> Color?)? = null,
        itemContent: @Composable (I) -> Unit,
    ) {
        delegate.items(
            items = items,
            key = key,
            visible = visible,
            containerColor = containerColor,
            itemContent = itemContent,
        )
    }

    fun modeItems(
        key: ((T) -> Any)? = null,
        transition: SwitchTransition = SwitchTransition.SharedAxis(clip = false),
        content: SegmentedGroupScope.(T) -> Unit,
    ) {
        delegate.animatedItems(
            targetState = selectedMode,
            orderedStates = modes,
            key = key,
            transition = transition,
            content = content,
        )
    }
}

internal data class SettingsSectionData(
    val keyPrefix: String,
    val header: (@Composable () -> Unit)?,
    val blocks: List<SettingsSectionBlock>,
)

internal data class ResolvedSettingsSection(
    val keyPrefix: String,
    val header: (@Composable () -> Unit)?,
    val blocks: List<SettingsSectionBlock>,
)

internal sealed interface SettingsSectionBlock {
    data class Standalone(
        val key: String,
        val contentType: Any?,
        val content: @Composable () -> Unit,
    ) : SettingsSectionBlock

    data class Segmented(
        val key: String?,
        val outerCorner: Dp,
        val innerCorner: Dp,
        val containerColor: Color?,
        val entries: List<SegmentedLazyEntry>,
    ) : SettingsSectionBlock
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

class SegmentedGroupScope {
    internal val elements = mutableListOf<SegmentedGroupElement>()

    internal fun visibleItems(): List<SegmentedGroupItemData> =
        elements.mapNotNull { (it as? SingleSegmentedGroupItem)?.data?.takeIf { data -> data.visible } }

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

    fun <S> animatedItems(
        targetState: S,
        orderedStates: List<S> = emptyList(),
        key: ((S) -> Any)? = null,
        transition: SwitchTransition = SwitchTransition.SharedAxis(clip = false),
        content: SegmentedGroupScope.(S) -> Unit
    ) {
        elements.add(
            AnimatedSegmentedGroupItems(
                targetState = targetState,
                orderedStates = orderedStates,
                key = key,
                transition = transition,
                content = content
            )
        )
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
    val orderedStates: List<S> = emptyList(),
    val key: ((S) -> Any)? = null,
    val transition: SwitchTransition = SwitchTransition.SharedAxis(clip = false),
    val content: SegmentedGroupScope.(S) -> Unit
) : SegmentedGroupElement {
    private var cachedTargetItems: List<SegmentedGroupItemData>? = null

    fun getTargetItems(): List<SegmentedGroupItemData> =
        cachedTargetItems ?: build(targetState).visibleItems().also { cachedTargetItems = it }

    fun build(state: S): SegmentedGroupScope = SegmentedGroupScope().apply { content(this, state) }

    override fun hasVisibleItems(): Boolean = getTargetItems().isNotEmpty()
}

internal data class SegmentedGroupItemData(
    val key: Any? = null,
    val visible: Boolean,
    val containerColor: Color? = null,
    val content: @Composable () -> Unit
)

@Composable
private fun <S> RenderAnimatedSegmentedItems(
    element: AnimatedSegmentedGroupItems<S>,
    hasActivePrior: Boolean,
    hasActiveSubsequent: Boolean,
    outerCorner: Dp,
    innerCorner: Dp,
    containerColor: Color,
) {
    // 使用跟随动态尺寸的圆角外框裁切，避免 SizeTransform 默认矩形裁切在高度收缩时把底部圆角削平
    val topClipCorner = if (hasActivePrior) 0.dp else outerCorner
    val bottomClipCorner = if (hasActiveSubsequent) innerCorner else outerCorner
    val blockClipShape = remember(topClipCorner, bottomClipCorner) {
        RoundedCornerShape(
            topStart = topClipCorner,
            topEnd = topClipCorner,
            bottomStart = bottomClipCorner,
            bottomEnd = bottomClipCorner,
        )
    }

    DirectionalSwitchContent(
        targetState = element.targetState,
        orderedItems = element.orderedStates,
        transition = element.transition,
        contentKey = element.key ?: { state: S -> state ?: Unit },
        label = "segmented_animated_items",
        modifier = Modifier
            .fillMaxWidth()
            .clip(blockClipShape),
    ) { state ->
        val subItems = if (state == element.targetState) {
            element.getTargetItems()
        } else {
            element.build(state).visibleItems()
        }

        if (subItems.isNotEmpty()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(SegmentedItemSpacing),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (hasActivePrior) Modifier.padding(top = SegmentedItemSpacing) else Modifier),
            ) {
                val lastIndex = subItems.lastIndex
                subItems.forEachIndexed { subIndex, itemData ->
                    key(itemData.key ?: subIndex) {
                        SegmentedItemHost(
                            itemData = itemData,
                            isTop = !hasActivePrior && subIndex == 0,
                            isBottom = !hasActiveSubsequent && subIndex == lastIndex,
                            outerCorner = outerCorner,
                            innerCorner = innerCorner,
                            groupContainerColor = containerColor,
                        )
                    }
                }
            }
        }
    }
}

// endregion

// region 3. 形状与配色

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

@Stable
internal class SegmentedPressFeedback(
    val ripple: IndicationNodeFactory,
    val pressProgress: State<Float>,
)

@Composable
internal fun rememberSegmentedPressFeedback(
    interactionSource: MutableInteractionSource,
    shapes: ListItemShapes,
    enabled: Boolean,
    selected: Boolean = false,
    rippleColor: Color = MaterialTheme.colorScheme.primary,
): SegmentedPressFeedback {
    val isPressed by interactionSource.collectIsPressedAsState()
    val activePressed = isPressed && enabled

    val choreographyProgress = animateFloatAsState(
        targetValue = if (activePressed) 1f else 0f,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "segmented_press_choreography",
    )
    val cornerProgress = animateFloatAsState(
        targetValue = if (activePressed) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "segmented_press_corner",
    )

    val rippleShape = rememberMorphingCornerShape(
        restShape = if (selected) shapes.selectedShape else shapes.shape,
        pressedShape = if (selected) shapes.selectedShape else shapes.pressedShape,
        progress = cornerProgress,
    )
    val ripple = rememberLuminousRipple(
        shape = rippleShape,
        color = rippleColor,
    )

    return remember(ripple, choreographyProgress) {
        SegmentedPressFeedback(
            ripple = ripple,
            pressProgress = choreographyProgress,
        )
    }
}

@Composable
internal fun currentSegmentedShapes(): ListItemShapes =
    LocalSegmentedListItemShapes.current ?: ListItemDefaults.expressiveSegmentedShapes(0, 1)

@Composable
private fun rememberExpressiveShapes(
    baseShape: CornerBasedShape,
    pressedShape: CornerBasedShape,
    defaultShapes: ListItemShapes = ListItemDefaults.shapes(),
): ListItemShapes = remember(baseShape, pressedShape, defaultShapes) {
    defaultShapes.copy(
        shape = baseShape,
        selectedShape = PillShape,
        focusedShape = baseShape,
        hoveredShape = baseShape,
        pressedShape = pressedShape,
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

@Composable
fun SegmentedLeadingIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer
) {
    Surface(
        shape = CircleShape,
        color = containerColor,
        modifier = modifier.size(38.dp)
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

private fun pressedSegmentedItemShape(
    isTop: Boolean,
    isBottom: Boolean,
    outerCorner: Dp = 16.dp,
    innerCorner: Dp = 4.dp,
): CornerBasedShape {
    if (outerCorner == 16.dp && innerCorner == 4.dp) {
        return when {
            isTop && isBottom -> DefaultPressedSingleSegmentShape
            isTop -> DefaultPressedTopSegmentShape
            isBottom -> DefaultPressedBottomSegmentShape
            else -> DefaultPressedMiddleSegmentShape
        }
    }
    val pressedInner = maxOf(innerCorner, minOf(outerCorner, PressedInnerCorner))
    val pressedOuter = (outerCorner + PressedOuterCornerDelta).coerceAtMost(PressedCornerMax)
    val pressedStandalone = (outerCorner + PressedStandaloneCornerDelta).coerceAtMost(PressedCornerMax)
    return when {
        isTop && isBottom -> RoundedCornerShape(pressedStandalone)
        isTop -> RoundedCornerShape(
            topStart = pressedOuter,
            topEnd = pressedOuter,
            bottomStart = pressedInner,
            bottomEnd = pressedInner,
        )
        isBottom -> RoundedCornerShape(
            topStart = pressedInner,
            topEnd = pressedInner,
            bottomStart = pressedOuter,
            bottomEnd = pressedOuter,
        )
        else -> RoundedCornerShape(pressedInner)
    }
}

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

@Composable
fun ListItemDefaults.expressiveSegmentedShapes(
    index: Int,
    count: Int,
    outerCorner: Dp = 16.dp,
    innerCorner: Dp = 4.dp,
    defaultShapes: ListItemShapes = shapes(),
): ListItemShapes {
    val isTop = index == 0
    val isBottom = count <= 1 || index == count - 1
    val baseShape = remember(isTop, isBottom, outerCorner, innerCorner) {
        segmentedItemShape(isTop, isBottom, outerCorner, innerCorner)
    }
    val pressedShape = remember(isTop, isBottom, outerCorner, innerCorner) {
        pressedSegmentedItemShape(isTop, isBottom, outerCorner, innerCorner)
    }
    return rememberExpressiveShapes(baseShape, pressedShape, defaultShapes)
}

@Composable
fun ListItemDefaults.expressiveSegmentedColors(
    containerColor: Color = defaultSegmentedContainerColor(),
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    selectedContainerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    selectedContentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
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

// endregion

// region 4. 预览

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

// endregion
