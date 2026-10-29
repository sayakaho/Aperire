package com.dollchestra.aperire.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import com.dollchestra.aperire.ui.components.SortOptionsSection
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.dollchestra.aperire.ui.settings.labelRes
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.ui.theme.SheetShape

/**
 * 书架快速排序底部弹窗，支持升降序切换与排序依据选择。
 */
@OptIn(ExperimentalMaterial3Api::class)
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
