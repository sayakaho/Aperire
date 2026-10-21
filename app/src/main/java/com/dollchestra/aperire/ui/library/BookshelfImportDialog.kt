package com.dollchestra.aperire.ui.library

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.components.SegmentedGroup
import com.dollchestra.aperire.ui.components.SegmentedNavigationItem

/**
 * 书架导入与同步操作选择弹窗（BookshelfImportDialog）。
 *
 * 遵循 Material 3 Expressive 规范与 SegmentedList 设计，提供：
 * 1. 从文件导入（调用系统文件管理器，支持单选/多选）；
 * 2. 同步书库（按书籍管理设置扫描并弹出确认列表）；
 * 3. 详细设置（跳转至书籍管理设置页面）。
 *
 * @param onDismissRequest 对话框关闭请求回调
 * @param onImportFromFile 用户选择“从文件导入”时的回调
 * @param onSyncLibrary 用户选择“同步书库”时的回调
 * @param onNavigateToSettings 用户选择“详细设置”时的跳转回调
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BookshelfImportDialog(
    onDismissRequest: () -> Unit,
    onImportFromFile: () -> Unit,
    onSyncLibrary: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = {
            Text(
                text = stringResource(R.string.bookshelf_import_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                item {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.bookshelf_import_from_file_title),
                        subtitle = stringResource(R.string.bookshelf_import_from_file_desc),
                        icon = Icons.Default.Description,
                        onClick = {
                            onDismissRequest()
                            onImportFromFile()
                        }
                    )
                }

                item {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.bookshelf_import_from_directory_title),
                        subtitle = stringResource(R.string.bookshelf_import_from_directory_desc),
                        icon = Icons.Default.Sync,
                        onClick = {
                            onDismissRequest()
                            onSyncLibrary()
                        }
                    )
                }

                item {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.bookshelf_import_settings_title),
                        subtitle = stringResource(R.string.bookshelf_import_settings_desc),
                        icon = Icons.Default.Tune,
                        onClick = {
                            onDismissRequest()
                            onNavigateToSettings()
                        }
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
