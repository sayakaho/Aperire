package com.dollchestra.aperire.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.SheetShape

/**
 * 数据维度范围选择模态抽屉（支持云端同步与本地数据备份/恢复）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataScopeBottomSheet(
    scope: DataScopeOptions,
    onScopeChange: (DataScopeOptions) -> Unit,
    onDismissRequest: () -> Unit,
    title: String = stringResource(R.string.backup_scope_title),
    confirmText: String? = null,
    onConfirm: (() -> Unit)? = null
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )

                TextButton(
                    onClick = {
                        if (scope.isAllSelected) {
                            onScopeChange(DataScopeOptions.NONE)
                        } else {
                            onScopeChange(DataScopeOptions.ALL)
                        }
                    }
                ) {
                    Text(
                        text = stringResource(
                            if (scope.isAllSelected) {
                                R.string.backup_scope_deselect_all
                            } else {
                                R.string.backup_scope_select_all
                            }
                        )
                    )
                }
            }

            SegmentedGroup(
                outerCorner = 22.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                item(key = "scope_progress") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.accounts_sync_progress),
                        subtitle = stringResource(R.string.accounts_sync_progress_desc),
                        icon = Icons.Default.QueryStats,
                        checked = scope.readingProgress,
                        onCheckedChange = { onScopeChange(scope.copy(readingProgress = it)) }
                    )
                }

                item(key = "scope_annotations") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.accounts_sync_annotations),
                        subtitle = stringResource(R.string.accounts_sync_annotations_desc),
                        icon = Icons.Default.Bookmark,
                        checked = scope.annotations,
                        onCheckedChange = { onScopeChange(scope.copy(annotations = it)) }
                    )
                }

                item(key = "scope_categories") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.accounts_sync_categories),
                        subtitle = stringResource(R.string.accounts_sync_categories_desc),
                        icon = Icons.Default.Category,
                        checked = scope.categories,
                        onCheckedChange = { onScopeChange(scope.copy(categories = it)) }
                    )
                }

                item(key = "scope_history") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.accounts_sync_history),
                        subtitle = stringResource(R.string.accounts_sync_history_desc),
                        icon = Icons.Default.History,
                        checked = scope.readingHistory,
                        onCheckedChange = { onScopeChange(scope.copy(readingHistory = it)) }
                    )
                }

                item(key = "scope_settings") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.accounts_sync_settings),
                        subtitle = stringResource(R.string.accounts_sync_settings_desc),
                        icon = Icons.Default.Tune,
                        checked = scope.settings,
                        onCheckedChange = { onScopeChange(scope.copy(settings = it)) }
                    )
                }
            }

            if (onConfirm != null && confirmText != null) {
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = onConfirm,
                    enabled = scope.hasAnySelected,
                    shape = PillShape,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = confirmText)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
