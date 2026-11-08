package com.dollchestra.aperire.ui.components.readersettings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.ui.designsystem.kit.DockMetrics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme

/**
 * 阅读器排版与交互设置内容核心容器。
 *
 * 聚合排版（Typography）、主题（PageTheme）和操作控制（Controls）三大分类内容视图，
 * 并支持嵌入底部悬浮切换胶囊（[ReaderSettingsDock]）。
 * 作为公共业务组件供抽屉弹窗与独立全屏设置页共享复用。
 */
@Composable
fun ReaderSettingsPanel(
    selectedCategory: ReaderSettingsCategory,
    onCategorySelected: (ReaderSettingsCategory) -> Unit,
    viewModel: ReaderSettingsViewModel = viewModel(),
    onNavigateToCustomCss: () -> Unit = {},
    onNavigateToFontSettings: () -> Unit = {},
    showBottomDock: Boolean = true,
    modifier: Modifier = Modifier
) {
    ReaderSettingsStatelessPanel(
        selectedCategory = selectedCategory,
        onCategorySelected = onCategorySelected,
        typographyContent = {
            ReaderTypographySettings(
                viewModel = viewModel,
                onNavigateToCustomCss = onNavigateToCustomCss,
                onNavigateToFontSettings = onNavigateToFontSettings
            )
        },
        pageThemeContent = {
            ReaderPageThemeSettings(
                viewModel = viewModel
            )
        },
        controlsContent = {
            ReaderControlsSettings(
                viewModel = viewModel
            )
        },
        showBottomDock = showBottomDock,
        modifier = modifier
    )
}

/** 兼容旧调用的别名 */
@Composable
fun ReaderSettingsSheetContent(
    selectedCategory: ReaderSettingsCategory,
    onCategorySelected: (ReaderSettingsCategory) -> Unit,
    viewModel: ReaderSettingsViewModel = viewModel(),
    onNavigateToCustomCss: () -> Unit = {},
    onNavigateToFontSettings: () -> Unit = {},
    showBottomDock: Boolean = true,
    modifier: Modifier = Modifier
) = ReaderSettingsPanel(
    selectedCategory = selectedCategory,
    onCategorySelected = onCategorySelected,
    viewModel = viewModel,
    onNavigateToCustomCss = onNavigateToCustomCss,
    onNavigateToFontSettings = onNavigateToFontSettings,
    showBottomDock = showBottomDock,
    modifier = modifier
)

@Composable
internal fun ReaderSettingsStatelessPanel(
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
            ReaderSettingsDock(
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

@Preview(showBackground = true)
@Composable
private fun ReaderSettingsPanelPreview() {
    AperireTheme {
        ReaderSettingsStatelessPanel(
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
