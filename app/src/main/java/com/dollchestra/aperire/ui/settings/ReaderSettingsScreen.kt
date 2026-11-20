package com.dollchestra.aperire.ui.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.designsystem.kit.AperireBottomInset
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.DockMetrics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.reader.settings.ReaderSettingsCategory
import com.dollchestra.aperire.ui.reader.settings.ReaderSettingsDock
import com.dollchestra.aperire.ui.reader.settings.ReaderSettingsPanel
import com.dollchestra.aperire.ui.reader.settings.ReaderSettingsViewModel

@Composable
fun ReaderSettingsScreen(
    onBack: () -> Unit,
    onNavigateToCustomCss: () -> Unit = {},
    onNavigateToFontSettings: () -> Unit = {},
    viewModel: ReaderSettingsViewModel = viewModel(),
    modifier: Modifier = Modifier
) {
    var selectedCategory by rememberSaveable { mutableStateOf(ReaderSettingsCategory.Typography) }

    AperireScaffold(
        title = stringResource(R.string.reader_settings_title),
        onBack = onBack,
        bottomBar = {
            ReaderSettingsDock(
                selectedCategory = selectedCategory,
                onCategorySelected = { selectedCategory = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentWidth(Alignment.CenterHorizontally)
                    .navigationBarsPadding()
                    .padding(bottom = DockMetrics.BottomMargin)
            )
        },
        bottomInset = AperireBottomInset.MainFloatingBar,
        contentHorizontalPadding = 16.dp,
        contentTopSpacing = 8.dp,
        contentBottomSpacing = 16.dp,
        modifier = modifier
    ) { contentPadding ->
        ReaderSettingsPanel(
            selectedCategory = selectedCategory,
            onCategorySelected = { selectedCategory = it },
            viewModel = viewModel,
            onNavigateToCustomCss = onNavigateToCustomCss,
            onNavigateToFontSettings = onNavigateToFontSettings,
            showBottomDock = false,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize()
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
