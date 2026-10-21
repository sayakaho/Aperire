package com.dollchestra.aperire.ui.library

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import com.dollchestra.aperire.ui.components.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.components.SegmentedGroup
import com.dollchestra.aperire.ui.components.SegmentedRadioItem
import com.dollchestra.aperire.ui.components.segmentedListItemShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.stringResource
import com.dollchestra.aperire.ui.settings.labelRes
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.model.BookshelfSortBy
import com.dollchestra.aperire.domain.model.BookshelfSortOrder
import com.dollchestra.aperire.ui.theme.SheetShape

/**
 * 书架快速排序底部弹窗（BookshelfSortBottomSheet）。
 *
 * 遵循 Material 3 Expressive 规范，与书架设置中的排序组件风格高度一致：
 * 1. 排序顺序：可切换升降序的 SegmentedListItem，带流畅的 Spring 旋转与缩放动画及容器高亮变换；
 * 2. 排序依据：SegmentedListItem 单选列表。
 *
 * @param sortBy 当前选中的排序依据枚举 [BookshelfSortBy]
 * @param sortOrder 当前选中的排序顺序枚举 [BookshelfSortOrder]
 * @param onSortByChange 排序依据变更回调
 * @param onSortOrderChange 排序顺序变更回调
 * @param onDismissRequest 弹窗收起请求回调
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BookshelfSortBottomSheet(
    sortBy: BookshelfSortBy,
    sortOrder: BookshelfSortOrder,
    onSortByChange: (BookshelfSortBy) -> Unit,
    onSortOrderChange: (BookshelfSortOrder) -> Unit,
    onDismissRequest: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Text(
                text = stringResource(R.string.bookshelf_sort_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 14.dp)
            )

            // 1. 排序顺序（与设置-书架设置保持一致的动态 SegmentedListItem，点击切换升降序）
            val isAscending = sortOrder == BookshelfSortOrder.Ascending
            val nextOrder = if (isAscending) BookshelfSortOrder.Descending else BookshelfSortOrder.Ascending

            val sortTransition = updateTransition(
                targetState = isAscending,
                label = "bookshelfSheetSortOrderTransition"
            )

            val iconRotation by sortTransition.animateFloat(
                transitionSpec = {
                    spring(
                        dampingRatio = 0.7f,
                        stiffness = Spring.StiffnessLow
                    )
                },
                label = "sortOrderIconRotation"
            ) { ascending ->
                if (ascending) 180f else 0f
            }

            val iconScale by sortTransition.animateFloat(
                transitionSpec = {
                    spring(
                        dampingRatio = 0.62f,
                        stiffness = Spring.StiffnessMediumLow
                    )
                },
                label = "sortOrderIconScale"
            ) { ascending ->
                if (ascending) 1.08f else 1f
            }

            val iconContainerColor by sortTransition.animateColor(
                transitionSpec = {
                    spring(
                        dampingRatio = 0.82f,
                        stiffness = Spring.StiffnessMediumLow
                    )
                },
                label = "sortOrderIconContainerColor"
            ) { ascending ->
                if (ascending) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer
            }

            val iconTintColor by sortTransition.animateColor(
                transitionSpec = {
                    spring(
                        dampingRatio = 0.86f,
                        stiffness = Spring.StiffnessMediumLow
                    )
                },
                label = "sortOrderIconTintColor"
            ) { ascending ->
                if (ascending) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer
            }

            val supportingTextColor by sortTransition.animateColor(
                transitionSpec = {
                    spring(
                        dampingRatio = 0.86f,
                        stiffness = Spring.StiffnessMediumLow
                    )
                },
                label = "sortOrderSupportingTextColor"
            ) { ascending ->
                if (ascending) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
            }

            ExpressiveSegmentedListItem(
                onClick = { onSortOrderChange(nextOrder) },
                shapes = segmentedListItemShapes(index = 0, count = 1),
                colors = ListItemDefaults.segmentedColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                leadingContent = {
                    Surface(
                        shape = CircleShape,
                        color = iconContainerColor,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.ArrowDownward,
                                contentDescription = null,
                                tint = iconTintColor,
                                modifier = Modifier
                                    .size(20.dp)
                                    .rotate(iconRotation)
                                    .scale(iconScale)
                            )
                        }
                    }
                },
                content = {
                    Text(
                        text = stringResource(R.string.bookshelf_settings_sort_order),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                },
                supportingContent = {
                    Text(
                        text = stringResource(sortOrder.labelRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = supportingTextColor
                    )
                },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(10.dp))

            // 2. 排序依据（单选 SegmentedGroup）
            SegmentedGroup(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                items(
                    items = BookshelfSortBy.entries,
                    key = { it.name }
                ) { option ->
                    SegmentedRadioItem(
                        title = stringResource(option.labelRes),
                        selected = option == sortBy,
                        onClick = { onSortByChange(option) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
