package com.dollchestra.aperire.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.SheetShape

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataScopeBottomSheet(
    scope: DataScopeOptions,
    onScopeChange: (DataScopeOptions) -> Unit,
    onDismissRequest: () -> Unit,
    title: String = stringResource(R.string.backup_scope_title),
    confirmText: String? = null,
    onConfirm: (() -> Unit)? = null,
    isBusy: Boolean = false
) {
    val currentIsBusy by rememberUpdatedState(isBusy)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { targetValue -> !currentIsBusy || targetValue != SheetValue.Hidden }
    )

    ModalBottomSheet(
        onDismissRequest = {
            if (!currentIsBusy) {
                onDismissRequest()
            }
        },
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
                    },
                    enabled = !isBusy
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
                modifier = Modifier.fillMaxWidth()
            ) {
                item(key = "scope_progress") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.accounts_sync_progress),
                        subtitle = stringResource(R.string.accounts_sync_progress_desc),
                        icon = Icons.Default.QueryStats,
                        checked = scope.readingProgress,
                        enabled = !isBusy,
                        onCheckedChange = { onScopeChange(scope.copy(readingProgress = it)) }
                    )
                }

                item(key = "scope_annotations") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.accounts_sync_annotations),
                        subtitle = stringResource(R.string.accounts_sync_annotations_desc),
                        icon = Icons.Default.Bookmark,
                        checked = scope.annotations,
                        enabled = !isBusy,
                        onCheckedChange = { onScopeChange(scope.copy(annotations = it)) }
                    )
                }

                item(key = "scope_categories") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.accounts_sync_categories),
                        subtitle = stringResource(R.string.accounts_sync_categories_desc),
                        icon = Icons.Default.Category,
                        checked = scope.categories,
                        enabled = !isBusy,
                        onCheckedChange = { onScopeChange(scope.copy(categories = it)) }
                    )
                }

                item(key = "scope_history") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.accounts_sync_history),
                        subtitle = stringResource(R.string.accounts_sync_history_desc),
                        icon = Icons.Default.History,
                        checked = scope.readingHistory,
                        enabled = !isBusy,
                        onCheckedChange = { onScopeChange(scope.copy(readingHistory = it)) }
                    )
                }

                item(key = "scope_settings") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.accounts_sync_settings),
                        subtitle = stringResource(R.string.accounts_sync_settings_desc),
                        icon = Icons.Default.Tune,
                        checked = scope.settings,
                        enabled = !isBusy,
                        onCheckedChange = { onScopeChange(scope.copy(settings = it)) }
                    )
                }
            }

            if (onConfirm != null && confirmText != null) {
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = onConfirm,
                    enabled = !isBusy && scope.hasAnySelected,
                    shape = PillShape,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = LocalContentColor.current,
                            trackColor = Color.Transparent,
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(text = confirmText)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun formatDataScopeSummary(scope: DataScopeOptions): String {
    if (scope.isAllSelected) return stringResource(R.string.backup_scope_summary_all)
    if (!scope.hasAnySelected) return stringResource(R.string.backup_scope_summary_none)
    val labels = buildList {
        if (scope.readingProgress) add(stringResource(R.string.accounts_sync_progress))
        if (scope.annotations) add(stringResource(R.string.accounts_sync_annotations))
        if (scope.categories) add(stringResource(R.string.accounts_sync_categories))
        if (scope.readingHistory) add(stringResource(R.string.accounts_sync_history))
        if (scope.settings) add(stringResource(R.string.accounts_sync_settings))
    }
    return labels.joinToString(separator = stringResource(R.string.backup_scope_summary_separator))
}

@Preview(name = "Data Scope Bottom Sheet Preview", showBackground = true)
@Composable
private fun DataScopeBottomSheetPreview() {
    AperireTheme {
        DataScopeBottomSheet(
            scope = DataScopeOptions.ALL,
            onScopeChange = {},
            onDismissRequest = {},
            confirmText = stringResource(R.string.data_backup_action_export)
        )
    }
}
