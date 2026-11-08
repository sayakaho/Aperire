package com.dollchestra.aperire.ui.components.readersettings

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveDockTabItem
import com.dollchestra.aperire.ui.designsystem.kit.FloatingDockSurface
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme

enum class ReaderSettingsCategory(
    @get:StringRes val titleRes: Int,
    val icon: ImageVector
) {
    Typography(R.string.reader_settings_cat_typography, Icons.Default.FormatSize),
    PageTheme(R.string.reader_settings_cat_page_theme, Icons.Default.AutoStories),
    Controls(R.string.reader_settings_cat_controls, Icons.Default.TouchApp)
}

@Composable
fun ReaderSettingsDock(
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

/** 兼容旧调用的别名 */
@Composable
fun ReaderSettingsFloatingDock(
    selectedCategory: ReaderSettingsCategory,
    onCategorySelected: (ReaderSettingsCategory) -> Unit,
    visible: Boolean = true,
    modifier: Modifier = Modifier
) = ReaderSettingsDock(selectedCategory, onCategorySelected, visible, modifier)

@Preview(name = "Reader Settings Dock Preview", showBackground = true)
@Composable
private fun ReaderSettingsDockPreview() {
    AperireTheme {
        ReaderSettingsDock(
            selectedCategory = ReaderSettingsCategory.Typography,
            onCategorySelected = {}
        )
    }
}
