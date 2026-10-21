package com.dollchestra.aperire.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.model.BookshelfSettings
import com.dollchestra.aperire.domain.model.BookshelfViewMode
import com.dollchestra.aperire.ui.components.AperireScaffold
import com.dollchestra.aperire.ui.components.AperireTopAppBar
import com.dollchestra.aperire.ui.components.ButtonGroup
import com.dollchestra.aperire.ui.components.ButtonGroupItem
import com.dollchestra.aperire.ui.components.SectionHeader
import com.dollchestra.aperire.ui.components.SegmentedGroup
import com.dollchestra.aperire.ui.components.SegmentedNavigationItem
import com.dollchestra.aperire.ui.components.SegmentedSliderItem
import com.dollchestra.aperire.ui.components.SegmentedSwitchItem

/**
 * 书架视觉排版与交互行为偏好设置页面。
 *
 * 负责网格与列表视图切换、网格列数自适应滑块调节、拟物封面开关、点击直接进入阅读模式、
 * 下拉手势自愈扫描与云同步联动，以及自定义分类管理入口导航。
 *
 * @param viewModel 书架设置控制器 [BookshelfSettingsViewModel]
 * @param onBack 返回上一级页面的导航回调
 * @param onNavigateToCategoryManagement 跳转自定义分类管理页面的导航回调
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BookshelfSettingsScreen(
    viewModel: BookshelfSettingsViewModel,
    onBack: () -> Unit,
    onNavigateToCategoryManagement: () -> Unit
) {
    val settings by viewModel.settings.collectAsState()
    val defaultSettings = remember { BookshelfSettings() }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    var gridColumnsSliderValue by remember(settings.gridColumns) {
        mutableFloatStateOf(settings.gridColumns.toFloat())
    }

    AperireScaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AperireTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.bookshelf_settings_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                onBack = onBack,
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = 48.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. 视图与布局 (1.1 视图样式 & 1.2 网格选项)
            item {
                SectionHeader(title = stringResource(R.string.bookshelf_settings_layout_title))

                val modes = BookshelfViewMode.entries
                ButtonGroup(
                    items = modes.map { mode ->
                        ButtonGroupItem(
                            label = stringResource(mode.labelRes),
                            icon = when (mode) {
                                BookshelfViewMode.Grid -> Icons.Default.GridView
                                BookshelfViewMode.List -> Icons.AutoMirrored.Filled.ViewList
                            }
                        )
                    },
                    selectedIndex = modes.indexOf(settings.viewMode),
                    onSelectIndex = { viewModel.setViewMode(modes[it]) }
                )

                Spacer(modifier = Modifier.height(8.dp))

                SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                    // 共用选项 1: 直接阅读
                    item(key = "directReading") {
                        SegmentedSwitchItem(
                            title = stringResource(R.string.bookshelf_settings_direct_reading),
                            subtitle = stringResource(R.string.bookshelf_settings_direct_reading_desc),
                            checked = settings.directReading,
                            onCheckedChange = { viewModel.setDirectReading(it) }
                        )
                    }

                    // 共用选项 2: 拟物封面
                    item(key = "skeuomorphicCover") {
                        SegmentedSwitchItem(
                            title = stringResource(R.string.bookshelf_settings_skeuomorphic_cover),
                            checked = settings.skeuomorphicCover,
                            onCheckedChange = { viewModel.setSkeuomorphicCover(it) }
                        )
                    }

                    // 模式专属动态选项 (网格专属选项 vs 列表专属选项)
                    animatedItems(targetState = settings.viewMode) { mode ->
                        when (mode) {
                            BookshelfViewMode.Grid -> {
                                // 仅显示封面
                                item(key = "coverOnly") {
                                    SegmentedSwitchItem(
                                        title = stringResource(R.string.bookshelf_settings_cover_only),
                                        checked = settings.coverOnly,
                                        onCheckedChange = { viewModel.setCoverOnly(it) }
                                    )
                                }

                                // 允许书名两行显示
                                item(key = "twoLineTitle") {
                                    SegmentedSwitchItem(
                                        title = stringResource(R.string.bookshelf_settings_two_line_title),
                                        subtitle = stringResource(R.string.bookshelf_settings_two_line_title_desc),
                                        checked = settings.twoLineTitle,
                                        onCheckedChange = { viewModel.setTwoLineTitle(it) }
                                    )
                                }

                                // 网格列数 (0: 自适应, 2..6 列)
                                item(key = "gridColumns") {
                                    val columnsInt = gridColumnsSliderValue.roundToInt()
                                    SegmentedSliderItem(
                                        title = stringResource(R.string.bookshelf_settings_grid_columns),
                                        valueBadgeText = if (columnsInt <= 0) {
                                            stringResource(R.string.bookshelf_settings_columns_adaptive)
                                        } else {
                                            stringResource(R.string.bookshelf_settings_columns_count_format, columnsInt)
                                        },
                                        value = gridColumnsSliderValue,
                                        onValueChange = { raw ->
                                            val rounded = raw.roundToInt()
                                            val snapped = if (rounded == 1) {
                                                if (raw > 1f) 2f else 0f
                                            } else {
                                                rounded.toFloat()
                                            }
                                            gridColumnsSliderValue = snapped
                                            val target = snapped.toInt()
                                            if (settings.gridColumns != target) {
                                                viewModel.setGridColumns(target)
                                            }
                                        },
                                        valueRange = 0f..6f,
                                        defaultValue = defaultSettings.gridColumns.toFloat(),
                                        steps = 5,
                                        minLabel = stringResource(R.string.bookshelf_settings_columns_adaptive),
                                        maxLabel = stringResource(R.string.bookshelf_settings_columns_count_format, 6)
                                    )
                                }
                            }

                            BookshelfViewMode.List -> {
                                // 显示阅读进度
                                item(key = "showProgress") {
                                    SegmentedSwitchItem(
                                        title = stringResource(R.string.bookshelf_settings_show_progress_indicator),
                                        checked = settings.showProgressIndicator,
                                        onCheckedChange = { viewModel.setShowProgressIndicator(it) }
                                    )
                                }

                                // 显示卡片阴影
                                item(key = "showShadow") {
                                    SegmentedSwitchItem(
                                        title = stringResource(R.string.bookshelf_settings_show_card_shadow),
                                        checked = settings.showCardShadow,
                                        onCheckedChange = { viewModel.setShowCardShadow(it) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. 下拉刷新自愈与同步
            item {
                SectionHeader(title = stringResource(R.string.bookshelf_settings_refresh_title))

                SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                    item {
                        SegmentedSwitchItem(
                            title = stringResource(R.string.bookshelf_settings_refresh_auto_scan),
                            subtitle = stringResource(R.string.bookshelf_settings_refresh_auto_scan_desc),
                            checked = settings.refreshAutoScan,
                            onCheckedChange = { viewModel.setRefreshAutoScan(it) }
                        )
                    }

                    item {
                        SegmentedSwitchItem(
                            title = stringResource(R.string.bookshelf_settings_refresh_cloud_sync),
                            subtitle = stringResource(R.string.bookshelf_settings_refresh_cloud_sync_desc),
                            checked = settings.refreshCloudSync,
                            onCheckedChange = { viewModel.setRefreshCloudSync(it) }
                        )
                    }
                }
            }

            // 3. 分类管理与显示
            item {
                SectionHeader(title = stringResource(R.string.bookshelf_settings_category_title))

                SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                    // 显示分类书籍数量开关
                    item {
                        SegmentedSwitchItem(
                            title = stringResource(R.string.bookshelf_settings_show_count),
                            subtitle = stringResource(R.string.bookshelf_settings_show_count_desc),
                            checked = settings.showCategoryCount,
                            onCheckedChange = { viewModel.setShowCategoryCount(it) }
                        )
                    }

                    // 自定义分类管理入口
                    item {
                        SegmentedNavigationItem(
                            title = stringResource(R.string.bookshelf_settings_manage_categories),
                            subtitle = stringResource(R.string.bookshelf_settings_manage_categories_desc),
                            icon = Icons.Default.Category,
                            onClick = onNavigateToCategoryManagement
                        )
                    }
                }
            }
        }
    }
}




