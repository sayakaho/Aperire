package com.dollchestra.aperire.ui.reader.settings

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.TouchApp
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.designsystem.kit.DockMetrics
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveDockTabItem
import com.dollchestra.aperire.ui.designsystem.kit.FloatingDockSurface
import com.dollchestra.aperire.ui.designsystem.theme.SheetShape

enum class ReaderSettingsCategory(
    @get:StringRes val titleRes: Int,
    val icon: ImageVector
) {
    Typography(R.string.reader_settings_cat_typography, Icons.Default.FormatSize),
    PageTheme(R.string.reader_settings_cat_page_theme, Icons.Default.AutoStories),
    Controls(R.string.reader_settings_cat_controls, Icons.Default.TouchApp)
}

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

@Composable
fun ReaderSettingsPanel(
    selectedCategory: ReaderSettingsCategory,
    onCategorySelected: (ReaderSettingsCategory) -> Unit,
    viewModel: ReaderSettingsViewModel = viewModel(),
    onNavigateToCustomCss: () -> Unit = {},
    onNavigateToFontSettings: () -> Unit = {},
    showBottomDock: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(
        start = 16.dp,
        end = 16.dp,
        top = 8.dp,
        bottom = if (showBottomDock) DockMetrics.Height + DockMetrics.BottomMargin + 16.dp else 16.dp
    ),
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
                        onNavigateToFontSettings = onNavigateToFontSettings,
                        contentPadding = contentPadding
                    )
                }
                ReaderSettingsCategory.PageTheme -> {
                    ReaderPageThemeSettings(
                        viewModel = viewModel,
                        contentPadding = contentPadding
                    )
                }
                ReaderSettingsCategory.Controls -> {
                    ReaderControlsSettings(
                        viewModel = viewModel,
                        contentPadding = contentPadding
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
internal fun ReaderSettingsDock(
    selectedCategory: ReaderSettingsCategory,
    onCategorySelected: (ReaderSettingsCategory) -> Unit,
    modifier: Modifier = Modifier
) {
    FloatingDockSurface(modifier = modifier) {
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
