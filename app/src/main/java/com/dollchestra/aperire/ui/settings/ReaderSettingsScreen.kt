package com.dollchestra.aperire.ui.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.components.readersettings.ReaderSettingsCategory
import com.dollchestra.aperire.ui.components.readersettings.ReaderSettingsPanel
import com.dollchestra.aperire.ui.components.readersettings.ReaderSettingsViewModel
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme

sealed interface ReaderSettingsAction {
    data object NavigateBack : ReaderSettingsAction
    data object NavigateToCustomCss : ReaderSettingsAction
}

/**
 * 阅读器设置主界面。
 */
@Composable
fun ReaderSettingsScreen(
    onBack: () -> Unit,
    onNavigateToCustomCss: () -> Unit = {},
    onNavigateToFontSettings: () -> Unit = {},
    viewModel: ReaderSettingsViewModel = viewModel(),
    modifier: Modifier = Modifier
) {
    AperireScaffold(
        title = stringResource(R.string.reader_settings_title),
        onBack = onBack,
        contentHorizontalPadding = 0.dp,
        contentTopSpacing = 0.dp,
        contentBottomSpacing = 0.dp,
        modifier = modifier
    ) { contentPadding ->
        var selectedCategory by rememberSaveable { mutableStateOf(ReaderSettingsCategory.Typography) }

        ReaderSettingsPanel(
            selectedCategory = selectedCategory,
            onCategorySelected = { selectedCategory = it },
            viewModel = viewModel,
            onNavigateToCustomCss = onNavigateToCustomCss,
            onNavigateToFontSettings = onNavigateToFontSettings,
            showBottomDock = true,
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
        )
    }
}

@Preview(name = "Reader Settings Screen Preview", showBackground = true)
@Composable
private fun ReaderSettingsScreenPreview() {
    AperireTheme {
        ReaderSettingsScreen(onBack = {})
    }
}
