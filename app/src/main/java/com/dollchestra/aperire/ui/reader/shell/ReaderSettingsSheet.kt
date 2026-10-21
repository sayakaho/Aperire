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
 * 阅读器排版与交互设置内容核心容器。
 *
 * 聚合排版（Typography）、主题（PageTheme）和操作控制（Controls）三大分类内容视图，
 * 并支持嵌入底部悬浮切换胶囊（[ReaderSettingsFloatingDock]）。
 * 作为公共业务组件供弹窗 [ReaderSettingsSheet] 与独立页面 [com.dollchestra.aperire.ui.settings.ReaderSettingsScreen] 共享复用。
 *
 * @param selectedCategory 当前激活选中的设置分类枚举 [ReaderSettingsCategory]
 * @param onCategorySelected 切换设置分类时的回调
 * @param viewModel 阅读设置业务控制器 [ReaderSettingsViewModel]
 * @param onNavigateToCustomCss 跳转自定义 CSS 编辑器页面的回调
 * @param showBottomDock 是否在容器内部渲染底部切换胶囊坞
 * @param modifier 外部布局修饰符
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
 * 阅读器内部排版设置模态底部抽屉（ModalBottomSheet）。
 *
 * 弹出展示 72% 高度面板，承载 [ReaderSettingsSheetContent] 设置内容，
 * 支持下滑即时收起。
 *
 * @param onDismiss 关闭设置抽屉的回调
 * @param onNavigateToCustomCss 跳转自定义 CSS 编辑器页面的回调
 * @param viewModel 阅读设置业务控制器 [ReaderSettingsViewModel]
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
