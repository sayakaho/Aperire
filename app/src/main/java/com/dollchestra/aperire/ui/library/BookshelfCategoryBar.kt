package com.dollchestra.aperire.ui.library

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.model.BookshelfCategory
import com.dollchestra.aperire.ui.motion.MotionTokens
import com.dollchestra.aperire.ui.theme.DockShape
import com.dollchestra.aperire.ui.theme.ElevationTokens
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * 遵循 Material 3 Expressive 规范的书架悬浮分类坞（Bookshelf Category Floating Dock）。
 *
 * 结构与美学：
 * - 纯文字排布（无冗余图标，极大提升水平信息密度与视觉轻盈感）；
 * - 单体悬浮药丸容器（DockShape），采用 90% 半透明磨砂底色与 MD3E 景深阴影；
 * - 纯粹单行水平惯性滑动（horizontalScroll），彻底告别多行展开的手势冲突与排版脆弱性；
 * - 选中态由内容层下方的一枚共享指示器药丸承载，切换时在分类间连续滑动；
 * - 微型书籍数量胶囊与末尾快捷添加按钮。
 *
 * @param categories 供展示的分类项列表 [BookshelfCategory]
 * @param selectedCategory 当前激活选中的分类项
 * @param onCategorySelect 用户轻触某分类时的选中回调
 * @param onAddCategoryClick 用户轻触末尾“+”按钮时的快捷添加分类回调
 * @param counts 各分类的书籍数量映射表（以 [BookshelfCategory.key] 为键），传空集合即隐藏全部计数胶囊
 * @param modifier 外部布局修饰符
 */
@Composable
fun BookshelfCategoryFloatingDock(
    categories: List<BookshelfCategory>,
    selectedCategory: BookshelfCategory,
    onCategorySelect: (BookshelfCategory) -> Unit,
    onAddCategoryClick: () -> Unit,
    counts: Map<String, Int> = emptyMap(),
    modifier: Modifier = Modifier
) {
    val categoryAddLabel = stringResource(R.string.bookshelf_category_add)

    // 当前选中项，供测量回调判断是否需要更新指示器目标（避免回调闭包持有旧值）
    val currentSelection by rememberUpdatedState(selectedCategory)
    val measuredBounds = remember { mutableMapOf<BookshelfCategory, Rect>() }
    var indicatorTarget by remember { mutableStateOf<Rect?>(null) }

    // 切换选中项时直接取已测量矩形：位置未变的条目不会再次收到布局回调
    LaunchedEffect(selectedCategory) {
        measuredBounds[selectedCategory]?.let { indicatorTarget = it }
    }

    val indicatorX = remember { Animatable(0f) }
    val indicatorWidth = remember { Animatable(0f) }
    var hasPositionedIndicator by remember { mutableStateOf(false) }

    LaunchedEffect(indicatorTarget) {
        val target = indicatorTarget ?: return@LaunchedEffect
        if (hasPositionedIndicator) {
            coroutineScope {
                launch { indicatorX.animateTo(target.left, MotionTokens.smoothPlacement()) }
                launch { indicatorWidth.animateTo(target.width, MotionTokens.smoothPlacement()) }
            }
        } else {
            indicatorX.snapTo(target.left)
            indicatorWidth.snapTo(target.width)
            hasPositionedIndicator = true
        }
    }

    val indicatorColor = MaterialTheme.colorScheme.primaryContainer

    Surface(
        shape = DockShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.90f),
        shadowElevation = ElevationTokens.CompactDock.shadow,
        modifier = modifier.height(38.dp)
    ) {
        Box(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp, vertical = 2.dp)
                .drawBehind {
                    val target = indicatorTarget ?: return@drawBehind
                    drawRoundRect(
                        color = indicatorColor,
                        topLeft = Offset(indicatorX.value, target.top),
                        size = Size(indicatorWidth.value, target.height),
                        cornerRadius = CornerRadius(target.height / 2f)
                    )
                }
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.selectableGroup()
            ) {
                categories.forEach { category ->
                    ExpressiveCategoryDockItem(
                        label = category.displayName(),
                        count = counts[category.key],
                        isSelected = category == selectedCategory,
                        onClick = { onCategorySelect(category) },
                        onBoundsMeasured = { bounds ->
                            measuredBounds[category] = bounds
                            if (category == currentSelection) indicatorTarget = bounds
                        }
                    )
                }

                // 末尾添加分类按钮
                CategoryDockAddButton(
                    label = categoryAddLabel,
                    onClick = onAddCategoryClick
                )
            }
        }
    }
}

/**
 * 单个纯文字分类选项（背景由父级共享指示器绘制，此处仅承载文字与按压反馈）
 */
@Composable
private fun ExpressiveCategoryDockItem(
    label: String,
    count: Int?,
    isSelected: Boolean,
    onClick: () -> Unit,
    onBoundsMeasured: (Rect) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    // 单一选中进度驱动全部配色，保证文字与计数胶囊同步流转
    val selectionProgress by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "cat_dock_item_selection"
    )
    val colors = MaterialTheme.colorScheme
    val contentColor = lerp(colors.onSurfaceVariant, colors.onPrimaryContainer, selectionProgress)
    val countContainerColor = lerp(colors.secondary, colors.onPrimaryContainer, selectionProgress)
    val countContentColor = lerp(colors.onSecondary, colors.primaryContainer, selectionProgress)

    // 按压下潜弹性微动效（Draw 阶段生效，零重组）
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1.0f,
        animationSpec = MotionTokens.SnappyToggleFloat,
        label = "cat_dock_item_press"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(34.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .onGloballyPositioned { onBoundsMeasured(it.boundsInParent()) }
            .selectable(
                selected = isSelected,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            )
            .padding(horizontal = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Visible
            )

            if (count != null) {
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    shape = CircleShape,
                    color = countContainerColor
                ) {
                    Text(
                        text = count.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = countContentColor,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                }
            }
        }
    }
}

/**
 * 位于分类坞末尾的快捷添加分类轻量胶囊
 */
@Composable
private fun CategoryDockAddButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1.0f,
        animationSpec = MotionTokens.SnappyToggleFloat,
        label = "cat_dock_add_press"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(34.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            )
    ) {
        Icon(
            imageVector = Icons.Default.Add,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun BookshelfCategory.displayName(): String = when (this) {
    BookshelfCategory.All -> stringResource(R.string.bookshelf_category_all)
    BookshelfCategory.Author -> stringResource(R.string.bookshelf_category_author)
    BookshelfCategory.Series -> stringResource(R.string.bookshelf_category_series)
    is BookshelfCategory.Custom -> this.name
}
