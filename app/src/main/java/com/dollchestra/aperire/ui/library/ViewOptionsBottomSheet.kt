package com.dollchestra.aperire.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.vector.ImageVector
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.SortOptionsSection
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.dollchestra.aperire.ui.components.labelRes
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.domain.library.BookshelfSubGroupStyle
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.library.sanitizeSubGroupBy

/**
 * 书架视图选项底部弹窗，提供视图模式、一级/二级分组维度、按分类独立记忆与排序配置。
 */
@Composable
fun ViewOptionsBottomSheet(
    viewMode: BookshelfViewMode,
    groupBy: BookshelfGroupBy,
    subGroupBy: BookshelfGroupBy = BookshelfGroupBy.None,
    subGroupStyle: BookshelfSubGroupStyle = BookshelfSubGroupStyle.Section,
    sortBy: BookshelfSortBy,
    sortOrder: BookshelfSortOrder,
    rememberCategoryView: Boolean,
    currentCategoryLabel: String,
    onViewModeChange: (BookshelfViewMode) -> Unit,
    onGroupByChange: (BookshelfGroupBy) -> Unit,
    onSubGroupByChange: (BookshelfGroupBy) -> Unit = {},
    onSubGroupStyleChange: (BookshelfSubGroupStyle) -> Unit = {},
    onSortByChange: (BookshelfSortBy) -> Unit,
    onSortOrderChange: (BookshelfSortOrder) -> Unit,
    onRememberCategoryViewChange: (Boolean) -> Unit,
    onDismissRequest: () -> Unit
) {
    val effectiveSubGroupBy = sanitizeSubGroupBy(groupBy, subGroupBy)
    val subGroupOptions = groupBy.availableSubGroups()

    AperireModalBottomSheet(
        onDismissRequest = onDismissRequest,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            ButtonGroup(
                items = BookshelfViewMode.entries,
                selectedItem = viewMode,
                onItemSelected = onViewModeChange,
                variant = ButtonGroupVariant.Connected,
                itemLabel = { stringResource(it.labelRes) },
                itemIcon = { mode ->
                    when (mode) {
                        BookshelfViewMode.Grid -> Icons.Default.GridView
                        BookshelfViewMode.List -> Icons.AutoMirrored.Filled.ViewList
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(14.dp))

            SegmentedGroup(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                item(key = "group_by") {
                    SegmentedDropdownItem(
                        title = stringResource(R.string.bookshelf_group_by_title),
                        selectedValue = groupBy,
                        options = BookshelfGroupBy.entries,
                        onOptionSelected = onGroupByChange,
                        icon = groupByIcon(groupBy),
                        labelProvider = { stringResource(it.labelRes) },
                        itemLeadingContent = { option ->
                            Icon(
                                imageVector = groupByIcon(option),
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        modifier = Modifier.heightIn(min = 68.dp)
                    )
                }

                if (subGroupOptions.isNotEmpty()) {
                    item(key = "sub_group_by") {
                        SegmentedDropdownItem(
                            title = stringResource(R.string.bookshelf_subgroup_by_title),
                            selectedValue = effectiveSubGroupBy,
                            options = subGroupOptions,
                            onOptionSelected = onSubGroupByChange,
                            icon = groupByIcon(effectiveSubGroupBy),
                            labelProvider = { stringResource(it.labelRes) },
                            itemLeadingContent = { option ->
                                Icon(
                                    imageVector = groupByIcon(option),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            modifier = Modifier.heightIn(min = 68.dp)
                        )
                    }
                }

                if (effectiveSubGroupBy != BookshelfGroupBy.None) {
                    item(key = "sub_group_style") {
                        SegmentedDropdownItem(
                            title = stringResource(R.string.bookshelf_subgroup_style_title),
                            selectedValue = subGroupStyle,
                            options = BookshelfSubGroupStyle.entries,
                            onOptionSelected = onSubGroupStyleChange,
                            icon = subGroupStyleIcon(subGroupStyle),
                            labelProvider = { stringResource(it.labelRes) },
                            itemLeadingContent = { option ->
                                Icon(
                                    imageVector = subGroupStyleIcon(option),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            modifier = Modifier.heightIn(min = 68.dp)
                        )
                    }
                }

                item(key = "remember_per_category") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.bookshelf_view_options_remember_per_category),
                        subtitle = if (rememberCategoryView) {
                            stringResource(
                                R.string.bookshelf_view_options_remember_per_category_active,
                                currentCategoryLabel
                            )
                        } else {
                            stringResource(R.string.bookshelf_view_options_remember_per_category_desc)
                        },
                        icon = Icons.Default.Bookmarks,
                        checked = rememberCategoryView,
                        onCheckedChange = onRememberCategoryViewChange
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = stringResource(R.string.bookshelf_sort_sheet_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 10.dp)
            )

            val isAscending = sortOrder == BookshelfSortOrder.Ascending
            val nextOrder = if (isAscending) BookshelfSortOrder.Descending else BookshelfSortOrder.Ascending

            SortOptionsSection(
                isAscending = isAscending,
                onToggleOrder = { onSortOrderChange(nextOrder) },
                selectedSortBy = sortBy,
                sortByOptions = BookshelfSortBy.entries,
                onSortByChange = onSortByChange,
                sortByLabel = { stringResource(it.labelRes) },
                orderLabel = stringResource(sortOrder.labelRes),
                groupContainerColor = MaterialTheme.colorScheme.surfaceContainer
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

private fun groupByIcon(groupBy: BookshelfGroupBy): ImageVector = when (groupBy) {
    BookshelfGroupBy.None -> Icons.Default.GridView
    BookshelfGroupBy.Author -> Icons.Default.Person
    BookshelfGroupBy.Series -> Icons.AutoMirrored.Filled.LibraryBooks
    BookshelfGroupBy.Directory -> Icons.Default.Folder
    BookshelfGroupBy.Origin -> Icons.Default.Cloud
}

private fun subGroupStyleIcon(style: BookshelfSubGroupStyle): ImageVector = when (style) {
    BookshelfSubGroupStyle.Section -> Icons.Default.ViewAgenda
    BookshelfSubGroupStyle.Folder -> Icons.Default.FolderCopy
}
