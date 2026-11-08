package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.ui.components.readersettings.ReaderSettingsCategory
import com.dollchestra.aperire.ui.components.readersettings.ReaderSettingsPanel
import com.dollchestra.aperire.ui.components.readersettings.ReaderSettingsViewModel
import com.dollchestra.aperire.ui.designsystem.theme.SheetShape

/**
 * 阅读器内部排版设置模态底部抽屉。
 *
 * 弹出展示 72% 高度面板，承载 [ReaderSettingsPanel] 设置内容，
 * 支持下滑即时收起。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderSettingsSheet(
    onDismiss: () -> Unit,
    onNavigateToCustomCss: () -> Unit = {},
    onNavigateToFontSettings: () -> Unit = {},
    viewModel: ReaderSettingsViewModel = viewModel()
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedCategory by rememberSaveable { mutableStateOf(ReaderSettingsCategory.Typography) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.72f)
        ) {
            ReaderSettingsPanel(
                selectedCategory = selectedCategory,
                onCategorySelected = { selectedCategory = it },
                viewModel = viewModel,
                onNavigateToCustomCss = onNavigateToCustomCss,
                onNavigateToFontSettings = onNavigateToFontSettings
            )
        }
    }
}
