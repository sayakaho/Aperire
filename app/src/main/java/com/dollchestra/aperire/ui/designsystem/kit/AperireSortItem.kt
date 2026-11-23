@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import kotlin.math.PI
import kotlin.math.sin

private val LeadingIconContainerSize = 38.dp
private val LeadingIconSize = 20.dp
private val DefaultSectionSpacing = 8.dp

@Composable
fun SegmentedSortOrderItem(
    isAscending: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = stringResource(R.string.bookshelf_settings_sort_order),
    orderLabel: String = if (isAscending) {
        stringResource(R.string.bookshelf_settings_sort_ascending)
    } else {
        stringResource(R.string.bookshelf_settings_sort_descending)
    },
    containerColor: Color = defaultSegmentedContainerColor(),
    useAccentContainer: Boolean = true,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val hapticLongClick = rememberHapticLongClick(onLongClick)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val progressState = animateFloatAsState(
        targetValue = if (isAscending) 1f else 0f,
        animationSpec = MotionTokens.SnappyToggleFloat,
        label = "sortOrderProgress"
    )

    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.88f else 1f,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "sortOrderPressScale"
    )

    val leadingAlphaState = animateFloatAsState(
        targetValue = if (enabled) 1f else 0.38f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "sortOrderLeadingAlpha"
    )

    val activeContainerColor = if (useAccentContainer) {
        if (isAscending) colorScheme.primaryContainer else colorScheme.tertiaryContainer
    } else {
        containerColor
    }

    val activeContentColor = if (useAccentContainer) {
        if (isAscending) colorScheme.onPrimaryContainer else colorScheme.onTertiaryContainer
    } else {
        if (isAscending) colorScheme.primary else colorScheme.onSurface
    }

    val iconContainerColor = activeContentColor.copy(alpha = if (enabled) 0.16f else 0.08f)
    val shapes = currentSegmentedShapes()
    val pressFeedback = rememberSegmentedPressFeedback(
        interactionSource = interactionSource,
        shapes = shapes,
        enabled = enabled,
        rippleColor = if (useAccentContainer) activeContentColor else colorScheme.primary,
    )

    CompositionLocalProvider(LocalRippleConfiguration provides null) {
        SegmentedListItem(
            onClick = {
                haptic.performHapticFeedback(
                    if (isAscending) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn
                )
                onClick()
            },
            onLongClick = hapticLongClick,
            interactionSource = interactionSource,
            shapes = shapes,
            verticalAlignment = Alignment.CenterVertically,
            colors = ListItemDefaults.segmentedColors(
                containerColor = activeContainerColor
            ),
            leadingContent = {
                Surface(
                    shape = CircleShape,
                    color = iconContainerColor,
                    modifier = Modifier
                        .size(LeadingIconContainerSize)
                        .graphicsLayer {
                            val pressScale = pressScaleState.value
                            scaleX = pressScale
                            scaleY = pressScale
                            alpha = leadingAlphaState.value
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowDownward,
                            contentDescription = null,
                            tint = activeContentColor,
                            modifier = Modifier
                                .size(LeadingIconSize)
                                .graphicsLayer {
                                    val p = progressState.value
                                    rotationZ = 180f * p
                                    val pop = 1f + 0.16f * sin(PI.toFloat() * p.coerceIn(0f, 1f))
                                    scaleX = pop
                                    scaleY = pop
                                }
                        )
                    }
                }
            },
            content = {
                Column(
                    modifier = Modifier.padding(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = activeContentColor.copy(alpha = if (enabled) 0.80f else 0.38f)
                    )

                    AnimatedContent(
                        targetState = isAscending to orderLabel,
                        transitionSpec = {
                            val up = targetState.first
                            val enter = slideInVertically(
                                animationSpec = MotionTokens.SmoothPlacementIntOffset,
                                initialOffsetY = { if (up) it / 2 else -it / 2 }
                            ) + fadeIn(animationSpec = MotionTokens.SmoothPlacementFloat)
                            val exit = slideOutVertically(
                                animationSpec = MotionTokens.SmoothPlacementIntOffset,
                                targetOffsetY = { if (up) -it / 2 else it / 2 }
                            ) + fadeOut(animationSpec = MotionTokens.SmoothPlacementFloat)
                            (enter togetherWith exit).using(
                                SizeTransform(clip = true) { _, _ -> snap() }
                            )
                        },
                        contentAlignment = Alignment.CenterStart,
                        label = "sortOrderTextTransition"
                    ) { (_, label) ->
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (enabled) activeContentColor else activeContentColor.copy(alpha = 0.38f),
                            maxLines = 1
                        )
                    }
                }
            },
            modifier = modifier
                .fillMaxWidth()
                .indication(interactionSource, pressFeedback.ripple)
                .semantics { stateDescription = orderLabel },
            enabled = enabled
        )
    }
}

@Composable
fun <T> SortOptionsSection(
    isAscending: Boolean,
    onToggleOrder: () -> Unit,
    selectedSortBy: T,
    sortByOptions: List<T>,
    onSortByChange: (T) -> Unit,
    modifier: Modifier = Modifier,
    sortByLabel: @Composable (T) -> String = { it.toString() },
    orderLabel: String = if (isAscending) {
        stringResource(R.string.bookshelf_settings_sort_ascending)
    } else {
        stringResource(R.string.bookshelf_settings_sort_descending)
    },
    orderItemTitle: String = stringResource(R.string.bookshelf_settings_sort_order),
    useAccentContainer: Boolean = true,
    orderItemContainerColor: Color = defaultSegmentedContainerColor(),
    groupContainerColor: Color = defaultSegmentedContainerColor(),
    spacing: Dp = DefaultSectionSpacing,
    enabled: Boolean = true
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing)
    ) {
        SegmentedSortOrderItem(
            isAscending = isAscending,
            onClick = onToggleOrder,
            title = orderItemTitle,
            orderLabel = orderLabel,
            containerColor = orderItemContainerColor,
            useAccentContainer = useAccentContainer,
            enabled = enabled
        )

        SegmentedGroup(
            containerColor = groupContainerColor,
            modifier = Modifier.fillMaxWidth()
        ) {
            items(
                items = sortByOptions,
                key = { it.toString() }
            ) { option ->
                SegmentedRadioItem(
                    title = sortByLabel(option),
                    selected = option == selectedSortBy,
                    onClick = { onSortByChange(option) },
                    enabled = enabled
                )
            }
        }
    }
}
