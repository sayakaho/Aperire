@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.dollchestra.aperire.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import kotlin.math.PI
import kotlin.math.sin

/**
 * 分段列表排序顺序（升序/降序）切换条目。
 *
 * 融合 PixelPlayer 核心设计语言：
 * 1. 信息层级主次反转：属性名（"排序顺序"）为上方精致小标签（labelMedium），当前状态（"升序"/"降序"）为下方主焦点大字（titleMedium SemiBold）。
 * 2. 动态双色调反转：升序使用 primaryContainer ⇄ 降序使用 tertiaryContainer，搭配对应高对比度 onContainer 内容色。
 * 3. 联动透明图标底板：图标圆形底板直接提取当前内容色的 16% 半透明（alpha = 0.16f），保证内外色相与明度完全同频联动。
 * 4. 三维空间翻转：旋转过程中 90° 中段空间微弹跳（Pop）与按压 0.88f 深度反馈。
 * 5. 零重组平滑转场：所有数值插值推迟至绘制期，文字滑动通过 SizeTransform(snap) 锁死单行高度，坚决杜绝高度抖动。
 */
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
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 320f),
        label = "sortOrderProgress"
    )

    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.88f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "sortOrderPressScale"
    )

    val leadingAlphaState = animateFloatAsState(
        targetValue = if (enabled) 1f else 0.38f,
        animationSpec = tween(durationMillis = 200),
        label = "sortOrderLeadingAlpha"
    )

    val fraction = progressState.value.coerceIn(0f, 1f)

    // 升序采用 Primary 体系，降序采用 Tertiary 体系
    val activeContainerColor = if (useAccentContainer) {
        lerp(colorScheme.tertiaryContainer, colorScheme.primaryContainer, fraction)
    } else {
        containerColor
    }

    val activeContentColor = if (useAccentContainer) {
        lerp(colorScheme.onTertiaryContainer, colorScheme.onPrimaryContainer, fraction)
    } else {
        lerp(colorScheme.onSurface, colorScheme.primary, fraction)
    }

    // 图标底板提取内容色 16% 半透明，保证色相 100% 同调轻透
    val iconContainerColor = activeContentColor.copy(alpha = if (enabled) 0.16f else 0.08f)

    SegmentedListItem(
        onClick = {
            haptic.performHapticFeedback(
                if (isAscending) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn
            )
            onClick()
        },
        onLongClick = hapticLongClick,
        interactionSource = interactionSource,
        shapes = currentSegmentedShapes(),
        verticalAlignment = Alignment.CenterVertically,
        colors = ListItemDefaults.segmentedColors(
            containerColor = activeContainerColor
        ),
        leadingContent = {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .graphicsLayer {
                        val pressScale = pressScaleState.value
                        scaleX = pressScale
                        scaleY = pressScale
                        alpha = leadingAlphaState.value
                    }
                    .drawBehind {
                        drawCircle(
                            color = iconContainerColor,
                            radius = size.minDimension / 2f
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowDownward,
                    contentDescription = null,
                    tint = activeContentColor,
                    modifier = Modifier
                        .size(24.dp)
                        .graphicsLayer {
                            val p = progressState.value
                            rotationZ = 180f * p
                            val pop = 1f + 0.16f * sin(PI.toFloat() * p.coerceIn(0f, 1f))
                            scaleX = pop
                            scaleY = pop
                        }
                )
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
                            animationSpec = spring(
                                dampingRatio = 0.85f,
                                stiffness = Spring.StiffnessMediumLow
                            ),
                            initialOffsetY = { if (up) it / 2 else -it / 2 }
                        ) + fadeIn(tween(durationMillis = 180, delayMillis = 40))
                        val exit = slideOutVertically(
                            animationSpec = spring(
                                dampingRatio = 0.85f,
                                stiffness = Spring.StiffnessMediumLow
                            ),
                            targetOffsetY = { if (up) -it / 2 else it / 2 }
                        ) + fadeOut(tween(durationMillis = 100))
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
            .semantics { stateDescription = orderLabel },
        enabled = enabled
    )
}

/**
 * 排序依据单选分段条目。
 * 借鉴 PixelPlayer 色彩体系并保持 Aperire 浮岛规范：
 * - 选中态：容器色采用柔和协调的 secondaryContainer，文字采用 onSecondaryContainer（SemiBold）；
 * - 未选中态：容器色保持 surfaceBright（或注入的容器色），文字保持 onSurface（Medium）；
 * - 右侧保留标准单选组件 RadioButton。
 */
@Composable
fun SortOptionRadioItem(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    unselectedContainerColor: Color = defaultSegmentedContainerColor(),
    selectedContainerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    selectedContentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    unselectedContentColor: Color = MaterialTheme.colorScheme.onSurface
) {
    val containerColor = if (selected) selectedContainerColor else unselectedContainerColor
    val contentColor = if (selected) selectedContentColor else unselectedContentColor

    ExpressiveSegmentedListItem(
        onClick = if (enabled) onClick else null,
        selected = selected,
        colors = ListItemDefaults.segmentedColors(
            containerColor = containerColor,
            contentColor = contentColor,
            selectedContainerColor = selectedContainerColor,
            selectedContentColor = selectedContentColor,
            disabledContainerColor = containerColor.copy(alpha = 0.38f),
            disabledContentColor = contentColor.copy(alpha = 0.38f)
        ),
        content = {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (enabled) contentColor else contentColor.copy(alpha = 0.38f)
            )
        },
        trailingContent = {
            RadioButton(
                selected = selected,
                onClick = null,
                enabled = enabled
            )
        },
        modifier = modifier.fillMaxWidth()
    )
}

/**
 * 排序顺序切换条目与排序依据单选列表的聚合业务组件。
 */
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
    spacing: Dp = 10.dp,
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
                SortOptionRadioItem(
                    title = sortByLabel(option),
                    selected = option == selectedSortBy,
                    onClick = { onSortByChange(option) },
                    unselectedContainerColor = groupContainerColor,
                    enabled = enabled
                )
            }
        }
    }
}
