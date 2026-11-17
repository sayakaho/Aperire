package com.dollchestra.aperire.ui.components.readersettings

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.designsystem.kit.DockMetrics
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveDockTabItem
import com.dollchestra.aperire.ui.designsystem.kit.FloatingDockSurface

enum class ReaderSettingsCategory(
    @get:StringRes val titleRes: Int,
    val icon: ImageVector
) {
    Typography(R.string.reader_settings_cat_typography, Icons.Default.FormatSize),
    PageTheme(R.string.reader_settings_cat_page_theme, Icons.Default.AutoStories),
    Controls(R.string.reader_settings_cat_controls, Icons.Default.TouchApp)
}

/**
 * 阅读器排版与交互设置内容核心容器。
 *
 * 聚合排版（Typography）、主题（PageTheme）和操作控制（Controls）三大分类内容视图，
 * 并内置底部悬浮切换胶囊。作为公共业务组件供抽屉弹窗与独立全屏设置页共享复用。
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
                ReaderSettingsCategory.Typography -> {
                    ReaderTypographySettings(
                        viewModel = viewModel,
                        onNavigateToCustomCss = onNavigateToCustomCss,
                        onNavigateToFontSettings = onNavigateToFontSettings
                    )
                }
                ReaderSettingsCategory.PageTheme -> {
                    ReaderPageThemeSettings(
                        viewModel = viewModel
                    )
                }
                ReaderSettingsCategory.Controls -> {
                    ReaderControlsSettings(
                        viewModel = viewModel
                    )
                }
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

@Composable
private fun ReaderSettingsDock(
    selectedCategory: ReaderSettingsCategory,
    onCategorySelected: (ReaderSettingsCategory) -> Unit,
    visible: Boolean = true,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
            initialOffsetY = { it }
        ) + fadeIn(),
        exit = slideOutVertically(
            animationSpec = spring(stiffness = Spring.StiffnessMedium),
            targetOffsetY = { it }
        ) + fadeOut(),
        modifier = modifier
    ) {
        FloatingDockSurface {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                ReaderSettingsCategory.entries.forEach { category ->
                    val isSelected = category == selectedCategory
                    ExpressiveDockTabItem(
                        icon = category.icon,
                        title = stringResource(category.titleRes),
                        isSelected = isSelected,
                        onClick = { onCategorySelected(category) }
                    )
                }
            }
        }
    }
}
