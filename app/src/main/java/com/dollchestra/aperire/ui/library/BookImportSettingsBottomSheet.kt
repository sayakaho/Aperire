package com.dollchestra.aperire.ui.library

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.FileSizeOption
import com.dollchestra.aperire.domain.library.ImportSortBy
import com.dollchestra.aperire.domain.library.ImportSortOrder
import com.dollchestra.aperire.ui.components.AdaptiveExtensionGrid
import com.dollchestra.aperire.ui.components.ButtonGroup
import com.dollchestra.aperire.ui.components.ButtonGroupVariant
import com.dollchestra.aperire.ui.components.DirectoryListSection
import com.dollchestra.aperire.ui.components.SectionHeader
import com.dollchestra.aperire.ui.components.SegmentedDropdownItem
import com.dollchestra.aperire.ui.components.SegmentedGroup
import com.dollchestra.aperire.ui.components.SegmentedSwitchItem
import com.dollchestra.aperire.ui.components.SortOptionsSection
import com.dollchestra.aperire.ui.components.formatFileSizeLabel
import com.dollchestra.aperire.ui.theme.SheetShape

/**
 * 书籍导入设置底部抽屉三大功能 Tab 枚举。
 */
enum class BookImportSettingsTab(
    @get:StringRes val titleRes: Int
) {
    Sort(R.string.book_import_tab_sort),
    Filter(R.string.book_import_tab_filter),
    Directories(R.string.book_import_tab_directories)
}

val ImportSortBy.labelRes: Int
    get() = when (this) {
        ImportSortBy.Name -> R.string.book_import_sort_by_name
        ImportSortBy.Date -> R.string.book_import_sort_by_date
        ImportSortBy.Size -> R.string.book_import_sort_by_size
    }

val ImportSortOrder.labelRes: Int
    get() = when (this) {
        ImportSortOrder.Ascending -> R.string.bookshelf_settings_sort_ascending
        ImportSortOrder.Descending -> R.string.bookshelf_settings_sort_descending
    }

/**
 * 书籍导入设置模态底部抽屉，聚合排序、过滤与目录管理三大面板。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BookImportSettingsBottomSheet(
    settings: BookManagementSettings,
    initialTab: BookImportSettingsTab = BookImportSettingsTab.Sort,
    persistedUris: Set<String> = emptySet(),
    onImportGroupByDirectoryChange: (Boolean) -> Unit,
    onImportSortByChange: (ImportSortBy) -> Unit,
    onImportSortOrderChange: (ImportSortOrder) -> Unit,
    onHideImportedBooksChange: (Boolean) -> Unit,
    onToggleExtension: (String) -> Unit,
    onMinFileSizeKbChange: (Int) -> Unit,
    onRequestAddScanDirectory: () -> Unit,
    onRemoveScanDirectory: (String) -> Unit,
    onRequestAddExcludedDirectory: () -> Unit,
    onRemoveExcludedDirectory: (String) -> Unit,
    onDismissRequest: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var currentTab by remember { mutableStateOf(initialTab) }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Text(
                text = stringResource(R.string.bookshelf_import_settings_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            // 顶层三栏连结胶囊按钮组
            ButtonGroup(
                items = BookImportSettingsTab.entries,
                selectedItem = currentTab,
                onItemSelected = { currentTab = it },
                variant = ButtonGroupVariant.Connected,
                itemLabel = { stringResource(it.titleRes) },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(14.dp))

            // 各 Tab 内容动态转场切换：根据切换方向自适应左右滑入滑出
            AnimatedContent(
                targetState = currentTab,
                transitionSpec = {
                    val direction = when {
                        targetState.ordinal > initialState.ordinal -> 1
                        targetState.ordinal < initialState.ordinal -> -1
                        else -> 0
                    }
                    val slideSpring = spring<IntOffset>(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                    val fadeSpring = spring<Float>(stiffness = Spring.StiffnessMediumLow)

                    if (direction != 0) {
                        (slideInHorizontally(
                            animationSpec = slideSpring,
                            initialOffsetX = { fullWidth -> (fullWidth * 0.35f * direction).toInt() }
                        ) + fadeIn(animationSpec = fadeSpring)).togetherWith(
                            slideOutHorizontally(
                                animationSpec = slideSpring,
                                targetOffsetX = { fullWidth -> (-fullWidth * 0.35f * direction).toInt() }
                            ) + fadeOut(animationSpec = fadeSpring)
                        )
                    } else {
                        fadeIn(fadeSpring) togetherWith fadeOut(fadeSpring)
                    }
                },
                label = "import_settings_tab_content",
                modifier = Modifier.fillMaxWidth()
            ) { tab ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    when (tab) {
                        BookImportSettingsTab.Sort -> {
                            ImportSortSettingsTabContent(
                                importGroupByDirectory = settings.importGroupByDirectory,
                                onImportGroupByDirectoryChange = onImportGroupByDirectoryChange,
                                sortBy = settings.importSortBy,
                                onSortByChange = onImportSortByChange,
                                sortOrder = settings.importSortOrder,
                                onSortOrderChange = onImportSortOrderChange
                            )
                        }
                        BookImportSettingsTab.Filter -> {
                            ImportFilterSettingsTabContent(
                                hideImportedBooks = settings.hideImportedBooks,
                                onHideImportedBooksChange = onHideImportedBooksChange,
                                supportedExtensions = settings.supportedExtensions,
                                onToggleExtension = onToggleExtension,
                                minFileSizeKb = settings.minFileSizeKb,
                                onMinFileSizeKbChange = onMinFileSizeKbChange
                            )
                        }
                        BookImportSettingsTab.Directories -> {
                            ImportDirectoriesSettingsTabContent(
                                scanDirectories = settings.scanDirectories,
                                excludedDirectories = settings.excludedDirectories,
                                persistedUris = persistedUris,
                                onRequestAddScanDirectory = onRequestAddScanDirectory,
                                onRemoveScanDirectory = onRemoveScanDirectory,
                                onRequestAddExcludedDirectory = onRequestAddExcludedDirectory,
                                onRemoveExcludedDirectory = onRemoveExcludedDirectory
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 排序与分组 Tab 内容。
 */
@Composable
private fun ImportSortSettingsTabContent(
    importGroupByDirectory: Boolean,
    onImportGroupByDirectoryChange: (Boolean) -> Unit,
    sortBy: ImportSortBy,
    onSortByChange: (ImportSortBy) -> Unit,
    sortOrder: ImportSortOrder,
    onSortOrderChange: (ImportSortOrder) -> Unit
) {
    SegmentedGroup(
        containerColor = MaterialTheme.colorScheme.surfaceBright,
        modifier = Modifier.fillMaxWidth()
    ) {
        item {
            SegmentedSwitchItem(
                title = stringResource(R.string.book_import_group_by_dir_title),
                subtitle = stringResource(R.string.book_import_group_by_dir_desc),
                checked = importGroupByDirectory,
                onCheckedChange = onImportGroupByDirectoryChange
            )
        }
    }

    val isAscending = sortOrder == ImportSortOrder.Ascending
    val nextOrder = if (isAscending) ImportSortOrder.Descending else ImportSortOrder.Ascending

    SortOptionsSection(
        isAscending = isAscending,
        onToggleOrder = { onSortOrderChange(nextOrder) },
        selectedSortBy = sortBy,
        sortByOptions = ImportSortBy.entries,
        onSortByChange = onSortByChange,
        sortByLabel = { stringResource(it.labelRes) },
        orderLabel = stringResource(sortOrder.labelRes),
        orderItemContainerColor = MaterialTheme.colorScheme.surfaceBright,
        groupContainerColor = MaterialTheme.colorScheme.surfaceBright
    )
}

/**
 * 过滤规则 Tab 内容。
 */
@Composable
private fun ImportFilterSettingsTabContent(
    hideImportedBooks: Boolean,
    onHideImportedBooksChange: (Boolean) -> Unit,
    supportedExtensions: Set<String>,
    onToggleExtension: (String) -> Unit,
    minFileSizeKb: Int,
    onMinFileSizeKbChange: (Int) -> Unit
) {
    SegmentedGroup(
        containerColor = MaterialTheme.colorScheme.surfaceBright,
        modifier = Modifier.fillMaxWidth()
    ) {
        item {
            SegmentedSwitchItem(
                title = stringResource(R.string.book_import_hide_imported_title),
                subtitle = stringResource(R.string.book_import_hide_imported_desc),
                checked = hideImportedBooks,
                onCheckedChange = onHideImportedBooksChange
            )
        }
    }

    Text(
        text = stringResource(R.string.book_management_extensions_title),
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
    )

    AdaptiveExtensionGrid(
        supportedExtensions = supportedExtensions,
        onToggleExtension = onToggleExtension
    )

    SegmentedGroup(
        containerColor = MaterialTheme.colorScheme.surfaceBright,
        modifier = Modifier.fillMaxWidth()
    ) {
        item {
            SegmentedDropdownItem(
                title = stringResource(R.string.book_management_min_size_title),
                subtitle = stringResource(R.string.book_management_min_size_desc),
                icon = Icons.Default.FilterAlt,
                selectedValue = minFileSizeKb,
                options = FileSizeOption.PRESETS.map { it.sizeKb },
                onOptionSelected = onMinFileSizeKbChange,
                labelProvider = { formatFileSizeLabel(it) }
            )
        }
    }
}

/**
 * 目录管理 Tab 内容。
 */
@Composable
private fun ImportDirectoriesSettingsTabContent(
    scanDirectories: List<String>,
    excludedDirectories: List<String>,
    persistedUris: Set<String>,
    onRequestAddScanDirectory: () -> Unit,
    onRemoveScanDirectory: (String) -> Unit,
    onRequestAddExcludedDirectory: () -> Unit,
    onRemoveExcludedDirectory: (String) -> Unit
) {
    SectionHeader(title = stringResource(R.string.book_management_section_scan_dirs))

    DirectoryListSection(
        directories = scanDirectories,
        isExcluded = false,
        emptyHint = stringResource(R.string.book_management_scan_dirs_empty),
        addBtnLabel = stringResource(R.string.book_management_add_scan_dir),
        persistedUris = persistedUris,
        onAddClick = onRequestAddScanDirectory,
        onRemoveClick = onRemoveScanDirectory
    )

    SectionHeader(title = stringResource(R.string.book_management_section_excluded_dirs))

    DirectoryListSection(
        directories = excludedDirectories,
        isExcluded = true,
        emptyHint = stringResource(R.string.book_management_excluded_dirs_empty),
        addBtnLabel = stringResource(R.string.book_management_add_excluded_dir),
        onAddClick = onRequestAddExcludedDirectory,
        onRemoveClick = onRemoveExcludedDirectory
    )
}
