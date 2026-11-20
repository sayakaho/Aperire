package com.dollchestra.aperire.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroupItem
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSliderItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme

private val VIEW_MODES = BookshelfViewMode.entries

sealed interface BookshelfSettingsAction {
    data class SelectViewMode(val mode: BookshelfViewMode) : BookshelfSettingsAction
    data class ToggleDirectReading(val enabled: Boolean) : BookshelfSettingsAction
    data class ToggleSkeuomorphicCover(val enabled: Boolean) : BookshelfSettingsAction
    data class ToggleCoverOnly(val enabled: Boolean) : BookshelfSettingsAction
    data class ToggleTwoLineTitle(val enabled: Boolean) : BookshelfSettingsAction
    data class SetGridColumns(val columns: Int) : BookshelfSettingsAction
    data class ToggleShowProgressIndicator(val enabled: Boolean) : BookshelfSettingsAction
    data class ToggleShowCardShadow(val enabled: Boolean) : BookshelfSettingsAction
    data class ToggleRefreshAutoScan(val enabled: Boolean) : BookshelfSettingsAction
    data class ToggleRefreshCloudSync(val enabled: Boolean) : BookshelfSettingsAction
    data class ToggleShowCategoryCount(val enabled: Boolean) : BookshelfSettingsAction
    data object NavigateToCategoryManagement : BookshelfSettingsAction
    data object PrewarmCategoryManagement : BookshelfSettingsAction
    data object NavigateBack : BookshelfSettingsAction
}

@Composable
fun BookshelfSettingsScreen(
    viewModel: BookshelfSettingsViewModel,
    onBack: () -> Unit,
    onNavigateToCategoryManagement: () -> Unit,
    onPrewarmCategoryManagement: () -> Unit = {},
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    BookshelfSettingsContent(
        settings = settings,
        onAction = { action ->
            when (action) {
                BookshelfSettingsAction.NavigateBack -> onBack()
                BookshelfSettingsAction.NavigateToCategoryManagement -> onNavigateToCategoryManagement()
                BookshelfSettingsAction.PrewarmCategoryManagement -> onPrewarmCategoryManagement()
                is BookshelfSettingsAction.SelectViewMode -> viewModel.setViewMode(action.mode)
                is BookshelfSettingsAction.ToggleDirectReading -> viewModel.setDirectReading(action.enabled)
                is BookshelfSettingsAction.ToggleSkeuomorphicCover -> viewModel.setSkeuomorphicCover(action.enabled)
                is BookshelfSettingsAction.ToggleCoverOnly -> viewModel.setCoverOnly(action.enabled)
                is BookshelfSettingsAction.ToggleTwoLineTitle -> viewModel.setTwoLineTitle(action.enabled)
                is BookshelfSettingsAction.SetGridColumns -> viewModel.setGridColumns(action.columns)
                is BookshelfSettingsAction.ToggleShowProgressIndicator -> viewModel.setShowProgressIndicator(action.enabled)
                is BookshelfSettingsAction.ToggleShowCardShadow -> viewModel.setShowCardShadow(action.enabled)
                is BookshelfSettingsAction.ToggleRefreshAutoScan -> viewModel.setRefreshAutoScan(action.enabled)
                is BookshelfSettingsAction.ToggleRefreshCloudSync -> viewModel.setRefreshCloudSync(action.enabled)
                is BookshelfSettingsAction.ToggleShowCategoryCount -> viewModel.setShowCategoryCount(action.enabled)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BookshelfSettingsContent(
    settings: BookshelfSettings,
    onAction: (BookshelfSettingsAction) -> Unit,
    modifier: Modifier = Modifier
) {
    AperireScaffold(
        title = stringResource(R.string.bookshelf_settings_title),
        collapsingTitle = true,
        onBack = { onAction(BookshelfSettingsAction.NavigateBack) },
        modifier = modifier,
    ) { contentPadding ->
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top
        ) {
            // 1. 视图与布局
            item(key = "layout_header") {
                SectionHeader(title = stringResource(R.string.bookshelf_settings_layout_title))
            }

            item(key = "layout_view_mode") {
                val gridLabel = stringResource(BookshelfViewMode.Grid.labelRes)
                val listLabel = stringResource(BookshelfViewMode.List.labelRes)
                val buttonItems = remember(gridLabel, listLabel) {
                    listOf(
                        ButtonGroupItem(
                            label = gridLabel,
                            icon = Icons.Default.GridView
                        ),
                        ButtonGroupItem(
                            label = listLabel,
                            icon = Icons.AutoMirrored.Filled.ViewList
                        )
                    )
                }
                ButtonGroup(
                    items = buttonItems,
                    selectedIndex = VIEW_MODES.indexOf(settings.viewMode).coerceAtLeast(0),
                    onSelectIndex = { onAction(BookshelfSettingsAction.SelectViewMode(VIEW_MODES[it])) }
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            segmentedGroup(
                keyPrefix = "bookshelf_layout",
                bottomSpacing = 10.dp
            ) {
                item(key = "directReading") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.bookshelf_settings_direct_reading),
                        subtitle = stringResource(R.string.bookshelf_settings_direct_reading_desc),
                        checked = settings.directReading,
                        onCheckedChange = { onAction(BookshelfSettingsAction.ToggleDirectReading(it)) }
                    )
                }

                item(key = "skeuomorphicCover") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.bookshelf_settings_skeuomorphic_cover),
                        checked = settings.skeuomorphicCover,
                        onCheckedChange = { onAction(BookshelfSettingsAction.ToggleSkeuomorphicCover(it)) }
                    )
                }

                when (settings.viewMode) {
                    BookshelfViewMode.Grid -> {
                        item(key = "coverOnly") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.bookshelf_settings_cover_only),
                                checked = settings.coverOnly,
                                onCheckedChange = { onAction(BookshelfSettingsAction.ToggleCoverOnly(it)) }
                            )
                        }

                        item(key = "twoLineTitle") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.bookshelf_settings_two_line_title),
                                subtitle = stringResource(R.string.bookshelf_settings_two_line_title_desc),
                                checked = settings.twoLineTitle,
                                onCheckedChange = { onAction(BookshelfSettingsAction.ToggleTwoLineTitle(it)) }
                            )
                        }

                        item(key = "gridColumns") {
                            GridColumnsSliderItem(
                                gridColumns = settings.gridColumns,
                                onColumnsCommitted = { onAction(BookshelfSettingsAction.SetGridColumns(it)) }
                            )
                        }
                    }

                    BookshelfViewMode.List -> {
                        item(key = "showProgress") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.bookshelf_settings_show_progress_indicator),
                                checked = settings.showProgressIndicator,
                                onCheckedChange = { onAction(BookshelfSettingsAction.ToggleShowProgressIndicator(it)) }
                            )
                        }

                        item(key = "showShadow") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.bookshelf_settings_show_card_shadow),
                                checked = settings.showCardShadow,
                                onCheckedChange = { onAction(BookshelfSettingsAction.ToggleShowCardShadow(it)) }
                            )
                        }
                    }
                }
            }

            // 2. 下拉刷新自愈与同步
            item(key = "refresh_header") {
                SectionHeader(title = stringResource(R.string.bookshelf_settings_refresh_title))
            }
            segmentedGroup(
                keyPrefix = "bookshelf_refresh",
                bottomSpacing = 10.dp,
            ) {
                item(key = "autoScan") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.bookshelf_settings_refresh_auto_scan),
                        subtitle = stringResource(R.string.bookshelf_settings_refresh_auto_scan_desc),
                        checked = settings.refreshAutoScan,
                        onCheckedChange = { onAction(BookshelfSettingsAction.ToggleRefreshAutoScan(it)) }
                    )
                }

                item(key = "cloudSync") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.bookshelf_settings_refresh_cloud_sync),
                        subtitle = stringResource(R.string.bookshelf_settings_refresh_cloud_sync_desc),
                        checked = settings.refreshCloudSync,
                        onCheckedChange = { onAction(BookshelfSettingsAction.ToggleRefreshCloudSync(it)) }
                    )
                }
            }

            // 3. 分类管理与显示
            item(key = "category_header") {
                SectionHeader(title = stringResource(R.string.bookshelf_settings_category_title))
            }
            segmentedGroup(keyPrefix = "bookshelf_category") {
                item(key = "showCount") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.bookshelf_settings_show_count),
                        subtitle = stringResource(R.string.bookshelf_settings_show_count_desc),
                        checked = settings.showCategoryCount,
                        onCheckedChange = { onAction(BookshelfSettingsAction.ToggleShowCategoryCount(it)) }
                    )
                }

                item(key = "manageCategories") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.bookshelf_settings_manage_categories),
                        subtitle = stringResource(R.string.bookshelf_settings_manage_categories_desc),
                        icon = Icons.Default.Category,
                        onPressDown = { onAction(BookshelfSettingsAction.PrewarmCategoryManagement) },
                        onClick = { onAction(BookshelfSettingsAction.NavigateToCategoryManagement) }
                    )
                }
            }
        }
    }
}

@Composable
private fun GridColumnsSliderItem(
    gridColumns: Int,
    onColumnsCommitted: (Int) -> Unit
) {
    var sliderValue by remember(gridColumns) {
        mutableFloatStateOf(gridColumns.toFloat())
    }
    val columnsInt = sliderValue.roundToInt()

    SegmentedSliderItem(
        title = stringResource(R.string.bookshelf_settings_grid_columns),
        valueBadgeText = if (columnsInt <= 0) {
            stringResource(R.string.bookshelf_settings_columns_adaptive)
        } else {
            stringResource(R.string.bookshelf_settings_columns_count_format, columnsInt)
        },
        value = sliderValue,
        onValueChange = { raw ->
            val rounded = raw.roundToInt()
            val snapped = if (rounded == 1) {
                if (raw > 1f) 2f else 0f
            } else {
                rounded.toFloat()
            }
            sliderValue = snapped
        },
        onValueChangeFinished = {
            val target = sliderValue.roundToInt()
            if (gridColumns != target) {
                onColumnsCommitted(target)
            }
        },
        valueRange = 0f..BookshelfSettings.MAX_GRID_COLUMNS.toFloat(),
        defaultValue = BookshelfSettings.DEFAULT.gridColumns.toFloat(),
        steps = BookshelfSettings.MAX_GRID_COLUMNS - 1,
        minLabel = stringResource(R.string.bookshelf_settings_columns_adaptive),
        maxLabel = stringResource(R.string.bookshelf_settings_columns_count_format, BookshelfSettings.MAX_GRID_COLUMNS)
    )
}

@Preview(name = "Bookshelf Settings Preview", showBackground = true)
@Composable
private fun BookshelfSettingsContentPreview() {
    AperireTheme {
        BookshelfSettingsContent(
            settings = BookshelfSettings(),
            onAction = {}
        )
    }
}
