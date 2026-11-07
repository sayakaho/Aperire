package com.dollchestra.aperire.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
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
import com.dollchestra.aperire.ui.designsystem.theme.SheetShape

/**
 * 书架快速排序与分组底部弹窗，支持分组模式切换、升降序切换与排序依据选择。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookshelfSortBottomSheet(
    groupBy: BookshelfGroupBy,
    sortBy: BookshelfSortBy,
    sortOrder: BookshelfSortOrder,
    onGroupByChange: (BookshelfGroupBy) -> Unit,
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
                text = stringResource(R.string.bookshelf_group_by_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 10.dp)
            )

            val groupOptions = BookshelfGroupBy.entries
            ButtonGroup(
                items = groupOptions,
                selectedItem = groupBy,
                onItemSelected = onGroupByChange,
                itemLabel = { stringResource(it.labelRes) },
                itemIcon = { option ->
                    when (option) {
                        BookshelfGroupBy.None -> Icons.Default.GridView
                        BookshelfGroupBy.Author -> Icons.Default.Person
                        BookshelfGroupBy.Series -> Icons.AutoMirrored.Filled.LibraryBooks
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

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
                orderItemContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                groupContainerColor = MaterialTheme.colorScheme.surfaceContainer
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
