package com.dollchestra.aperire.ui.library

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable

/**
 * 书架导入二级操作面板封装。
 *
 * 遵循 Material 3 Expressive 规范与 SegmentedList 设计，提供：
 * 1. 从文件导入（调用系统文件管理器，支持单选/多选）；
 * 2. 从目录导入（按书籍管理设置执行全量扫描与入库）；
 * 3. 详细设置（跳转至书籍管理设置页面）。
 *
 * @param onDismissRequest 关闭弹窗请求回调
 * @param onImportFromFile 用户选择“从文件导入”时的回调
 * @param onImportFromDirectory 用户选择“从目录导入”时的回调
 * @param onNavigateToSettings 用户选择“详细设置”时的跳转回调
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
