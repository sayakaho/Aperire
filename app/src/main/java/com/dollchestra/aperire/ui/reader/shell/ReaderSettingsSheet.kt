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
import androidx.compose.material3.Text
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.ui.designsystem.kit.DockMetrics
import com.dollchestra.aperire.ui.settings.ControlsSettingsSection
import com.dollchestra.aperire.ui.settings.PageThemeSettingsSection
import com.dollchestra.aperire.ui.settings.ReaderSettingsCategory
import com.dollchestra.aperire.ui.settings.ReaderSettingsFloatingDock
import com.dollchestra.aperire.ui.settings.ReaderSettingsViewModel
import com.dollchestra.aperire.ui.settings.TypographySettingsSection
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.SheetShape

/**
 * 阅读器排版与交互设置内容核心容器。
 *
 * 聚合排版（Typography）、主题（PageTheme）和操作控制（Controls）三大分类内容视图，
 * 并支持嵌入底部悬浮切换胶囊（[ReaderSettingsFloatingDock]）。
 * 作为公共业务组件供弹窗 [ReaderSettingsSheet] 与独立页面 [com.dollchestra.aperire.ui.settings.ReaderSettingsScreen] 共享复用。
 */
@Composable
fun ReaderSettingsSheetContent(
    selectedCategory: ReaderSettingsCategory,
    onCategorySelected: (ReaderSettingsCategory) -> Unit,
    viewModel: ReaderSettingsViewModel = viewModel(),
    onNavigateToCustomCss: () -> Unit = {},
    onNavigateToFontSettings: () -> Unit = {},
    showBottomDock: Boolean = true,
    modifier: Modifier = Modifier
) {
    ReaderSettingsSheetStatelessContent(
        selectedCategory = selectedCategory,
        onCategorySelected = onCategorySelected,
        typographyContent = {
            TypographySettingsSection(
                viewModel = viewModel,
                onNavigateToCustomCss = onNavigateToCustomCss,
                onNavigateToFontSettings = onNavigateToFontSettings
            )
        },
        pageThemeContent = {
            PageThemeSettingsSection(
                viewModel = viewModel
            )
        },
        controlsContent = {
            ControlsSettingsSection(
                viewModel = viewModel
            )
        },
        showBottomDock = showBottomDock,
        modifier = modifier
    )
}

@Composable
internal fun ReaderSettingsSheetStatelessContent(
    selectedCategory: ReaderSettingsCategory,
    onCategorySelected: (ReaderSettingsCategory) -> Unit,
    typographyContent: @Composable () -> Unit,
    pageThemeContent: @Composable () -> Unit,
    controlsContent: @Composable () -> Unit,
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
                ReaderSettingsCategory.Typography -> typographyContent()
                ReaderSettingsCategory.PageTheme -> pageThemeContent()
                ReaderSettingsCategory.Controls -> controlsContent()
            }
        }

        if (showBottomDock) {
            ReaderSettingsFloatingDock(
                selectedCategory = selectedCategory,
                onCategorySelected = onCategorySelected,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = DockMetrics.BottomMargin)
            )
        }
    }
}

/**
 * 阅读器内部排版设置模态底部抽屉。
 *
 * 弹出展示 72% 高度面板，承载 [ReaderSettingsSheetContent] 设置内容，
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
            ReaderSettingsSheetContent(
                selectedCategory = selectedCategory,
                onCategorySelected = { selectedCategory = it },
                viewModel = viewModel,
                onNavigateToCustomCss = onNavigateToCustomCss,
                onNavigateToFontSettings = onNavigateToFontSettings
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ReaderSettingsSheetContentPreview() {
    AperireTheme {
        ReaderSettingsSheetStatelessContent(
            selectedCategory = ReaderSettingsCategory.Typography,
            onCategorySelected = {},
            typographyContent = {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Typography Section Preview",
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            },
            pageThemeContent = {},
            controlsContent = {},
            showBottomDock = true
        )
    }
}
