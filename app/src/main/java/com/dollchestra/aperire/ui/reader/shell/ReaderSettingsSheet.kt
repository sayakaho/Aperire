package com.dollchestra.aperire.ui.reader.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.ui.settings.ControlsSettingsSection
import com.dollchestra.aperire.ui.settings.PageThemeSettingsSection
import com.dollchestra.aperire.ui.settings.ReaderSettingsCategory
import com.dollchestra.aperire.ui.settings.ReaderSettingsFloatingDock
import com.dollchestra.aperire.ui.settings.ReaderSettingsViewModel
import com.dollchestra.aperire.ui.settings.TypographySettingsSection
import com.dollchestra.aperire.ui.theme.SheetShape

/**
 * 统一排版与阅读设置内容面板 (聚合 3 个 Tab 与底部 ReaderSettingsFloatingDock 切换胶囊)
 * 由阅读器内弹窗 (ReaderSettingsSheet) 与设置中心 (ReaderSettingsScreen) 100% 共享复用
 */
@Composable
fun ReaderSettingsSheetContent(
    selectedCategory: ReaderSettingsCategory,
    onCategorySelected: (ReaderSettingsCategory) -> Unit,
    viewModel: ReaderSettingsViewModel = viewModel(),
    onNavigateToCustomCss: () -> Unit = {},
    showBottomDock: Boolean = true,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = selectedCategory,
            transitionSpec = {
                fadeIn() togetherWith fadeOut()
            },
            label = "reader_settings_category_crossfade",
            modifier = Modifier.fillMaxSize()
        ) { category ->
            when (category) {
                ReaderSettingsCategory.Typography -> TypographySettingsSection(
                    viewModel = viewModel,
                    onNavigateToCustomCss = onNavigateToCustomCss
                )
                ReaderSettingsCategory.PageTheme -> PageThemeSettingsSection(
                    viewModel = viewModel
                )
                ReaderSettingsCategory.Controls -> ControlsSettingsSection(
                    viewModel = viewModel
                )
            }
        }

        // 底部专属悬浮切换坞 (MD3 Expressive Floating Dock)
        if (showBottomDock) {
            ReaderSettingsFloatingDock(
                selectedCategory = selectedCategory,
                onCategorySelected = onCategorySelected,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 12.dp)
            )
        }
    }
}

/**
 * 阅读器内的排版设置 BottomSheet (方案 1: 黄金高度直达，下拉即完全退出)
 * 启动直达 65% 舒适高度，上方露出 35% 正在阅读的真实正文段落，下拉或轻触遮罩一次手势完全退出，零多余滞留
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderSettingsSheet(
    onDismiss: () -> Unit,
    onNavigateToCustomCss: () -> Unit = {},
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
            ReaderSettingsSheetContent(
                selectedCategory = selectedCategory,
                onCategorySelected = { selectedCategory = it },
                viewModel = viewModel,
                onNavigateToCustomCss = onNavigateToCustomCss
            )
        }
    }
}
