package com.dollchestra.aperire.ui.library

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import com.dollchestra.aperire.ui.motion.MotionTokens
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.model.BookshelfCategory
import com.dollchestra.aperire.ui.theme.DockShape
import com.dollchestra.aperire.ui.theme.ElevationTokens
import com.dollchestra.aperire.ui.theme.PillShape

/**
 * 遵循 Material 3 Expressive 规范的书架悬浮分类坞（Bookshelf Category Floating Dock）
 * 结构与美学：
 * - 纯文字排布（无冗余图标，极大提升水平信息密度与视觉轻盈感）
 * - 单体悬浮药丸容器（DockShape），采用 94% 半透明磨砂底色与 MD3E 景深阴影
 * - 纯粹单行水平惯性滑动（horizontalScroll），彻底告别多行展开的手势冲突与排版脆弱性
 * - 内置平滑选中背景流转、微型书籍数量胶囊与末尾快捷添加按钮
 */
@Composable
fun BookshelfCategoryFloatingDock(
    categories: List<BookshelfCategory>,
    selectedCategory: BookshelfCategory,
    onCategorySelect: (BookshelfCategory) -> Unit,
    onAddCategoryClick: () -> Unit,
    showBookCount: Boolean = false,
    bookCountProvider: ((BookshelfCategory) -> Int)? = null,
    modifier: Modifier = Modifier
) {
    val categoryAddLabel = stringResource(R.string.bookshelf_category_add)

    Surface(
        shape = DockShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.90f),
        tonalElevation = ElevationTokens.CompactDock.tonal,
        shadowElevation = ElevationTokens.CompactDock.shadow,
        modifier = modifier.height(38.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp, vertical = 2.dp)
        ) {
            categories.forEach { category ->
                val isSelected = category == selectedCategory
                val count = if (showBookCount && bookCountProvider != null) bookCountProvider(category) else null

                ExpressiveCategoryDockItem(
                    label = category.displayName(),
                    count = count,
                    isSelected = isSelected,
                    onClick = { onCategorySelect(category) }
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

/**
 * 单个纯文字分类选项（带平滑选中流转背景与可选的独立微型计数胶囊）
 */
@Composable
private fun ExpressiveCategoryDockItem(
    label: String,
    count: Int?,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    // 选中态背景色与前景色平滑弹簧流转
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            Color.Transparent
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "cat_dock_item_bg"
    )

    val contentColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "cat_dock_item_fg"
    )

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
            .clip(PillShape)
            .background(containerColor)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            )
            .padding(horizontal = if (isSelected) 14.dp else 10.dp)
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
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.secondary
                    }
                ) {
                    Text(
                        text = count.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondary
                        },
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
            .clip(CircleShape)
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

/**
 * 向下兼容调用封装，推荐使用 [BookshelfCategoryFloatingDock]
 */
@Deprecated(
    message = "Use BookshelfCategoryFloatingDock instead, as expand mode has been removed",
    replaceWith = ReplaceWith("BookshelfCategoryFloatingDock(categories, selectedCategory, onCategorySelect, onAddCategoryClick, showBookCount, bookCountProvider, modifier)")
)
@Composable
fun BookshelfCategoryBar(
    categories: List<BookshelfCategory>,
    selectedCategory: BookshelfCategory,
    onCategorySelect: (BookshelfCategory) -> Unit,
    onAddCategoryClick: () -> Unit,
    showBookCount: Boolean = false,
    bookCountProvider: ((BookshelfCategory) -> Int)? = null,
    modifier: Modifier = Modifier,
    isExpanded: Boolean = false,
    onExpandedChange: (Boolean) -> Unit = {}
) {
    BookshelfCategoryFloatingDock(
        categories = categories,
        selectedCategory = selectedCategory,
        onCategorySelect = onCategorySelect,
        onAddCategoryClick = onAddCategoryClick,
        showBookCount = showBookCount,
        bookCountProvider = bookCountProvider,
        modifier = modifier
    )
}

@Composable
private fun BookshelfCategory.displayName(): String = when (this) {
    BookshelfCategory.All -> stringResource(R.string.bookshelf_category_all)
    BookshelfCategory.Author -> stringResource(R.string.bookshelf_category_author)
    BookshelfCategory.Series -> stringResource(R.string.bookshelf_category_series)
    is BookshelfCategory.Custom -> this.name
}

