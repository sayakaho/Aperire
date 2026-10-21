package com.dollchestra.aperire.ui.library

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable

/**
 * 书架导入二级操作面板，提供文件导入、目录同步与详细设置入口。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BookshelfImportBottomSheet(
    onDismissRequest: () -> Unit,
    onImportFromFile: () -> Unit,
    onImportFromDirectory: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    BookshelfImportDialog(
        onDismissRequest = onDismissRequest,
        onImportFromFile = onImportFromFile,
        onSyncLibrary = onImportFromDirectory,
        onNavigateToSettings = onNavigateToSettings
    )
}
