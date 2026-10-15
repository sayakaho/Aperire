package com.dollchestra.aperire.ui.settings

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.dollchestra.aperire.ui.components.AperireScaffold
import com.dollchestra.aperire.ui.components.AperireTopAppBar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import com.dollchestra.aperire.ui.components.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.components.SegmentedRadioItem
import com.dollchestra.aperire.ui.theme.PillShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.model.BookshelfGridColumns
import com.dollchestra.aperire.domain.model.BookshelfSortBy
import com.dollchestra.aperire.domain.model.BookshelfSortOrder
import com.dollchestra.aperire.domain.model.BookshelfViewMode
import com.dollchestra.aperire.ui.components.ButtonGroup
import com.dollchestra.aperire.ui.components.ButtonGroupItem
import com.dollchestra.aperire.ui.components.SectionHeader
import com.dollchestra.aperire.ui.components.SegmentedGroup
import com.dollchestra.aperire.ui.components.SegmentedNavigationItem
import com.dollchestra.aperire.ui.components.SegmentedSliderItem
import com.dollchestra.aperire.ui.components.SegmentedSwitchItem

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BookshelfSettingsScreen(
    viewModel: BookshelfSettingsViewModel,
    onBack: () -> Unit,
    onNavigateToCategoryManagement: () -> Unit
) {
    val settings by viewModel.settings.collectAsState()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    var gridColumnsSliderValue by remember(settings.gridColumns) {
        mutableFloatStateOf(
            when (settings.gridColumns) {
                BookshelfGridColumns.Adaptive -> 0f
                BookshelfGridColumns.Two -> 2f
                BookshelfGridColumns.Three -> 3f
            }
        )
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

                                // 网格列数
                                item(key = "gridColumns") {
                                    val columnsInt = gridColumnsSliderValue.roundToInt()
                                    SegmentedSliderItem(
                                        title = stringResource(R.string.bookshelf_settings_grid_columns),
                                        valueBadgeText = if (columnsInt == 0) {
                                            stringResource(R.string.bookshelf_settings_columns_adaptive)
                                        } else {
                                            stringResource(R.string.bookshelf_settings_columns_count_format, columnsInt)
                                        },
                                        value = gridColumnsSliderValue,
                                        onValueChange = {
                                            gridColumnsSliderValue = it
                                            val target = when (it.roundToInt()) {
                                                0 -> BookshelfGridColumns.Adaptive
                                                2 -> BookshelfGridColumns.Two
                                                else -> BookshelfGridColumns.Three
                                            }
                                            if (settings.gridColumns != target) {
                                                viewModel.setGridColumns(target)
                                            }
                                        },
                                        valueRange = 0f..10f,
                                        steps = 9,
                                        minLabel = stringResource(R.string.bookshelf_settings_columns_adaptive),
                                        maxLabel = stringResource(R.string.bookshelf_settings_columns_count_format, 10)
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

            // 2. 排序与规则 (2.1 排序顺序 & 2.2 排序依据，两个独立的 SegmentedList)
            item {
                SectionHeader(title = stringResource(R.string.bookshelf_settings_sort_title))

                // 2.1 排序顺序（上层独立 SegmentedList，点击切换升序/降序）
                val isAscending = settings.sortOrder == BookshelfSortOrder.Ascending
                val nextOrder = if (isAscending) BookshelfSortOrder.Descending else BookshelfSortOrder.Ascending

                val sortTransition = updateTransition(
                    targetState = isAscending,
                    label = "bookshelfSortOrderTransition"
                )

                val iconRotation by sortTransition.animateFloat(
                    transitionSpec = {
                        spring(
                            dampingRatio = 0.7f,
                            stiffness = Spring.StiffnessLow
                        )
                    },
                    label = "sortOrderIconRotation"
                ) { ascending ->
                    if (ascending) 180f else 0f
                }

                val iconScale by sortTransition.animateFloat(
                    transitionSpec = {
                        spring(
                            dampingRatio = 0.62f,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    },
                    label = "sortOrderIconScale"
                ) { ascending ->
                    if (ascending) 1.08f else 1f
                }

                val iconContainerColor by sortTransition.animateColor(
                    transitionSpec = {
                        spring(
                            dampingRatio = 0.82f,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    },
                    label = "sortOrderIconContainerColor"
                ) { ascending ->
                    if (ascending) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer
                }

                val iconTintColor by sortTransition.animateColor(
                    transitionSpec = {
                        spring(
                            dampingRatio = 0.86f,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    },
                    label = "sortOrderIconTintColor"
                ) { ascending ->
                    if (ascending) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer
                }

                SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                    item {
                        ExpressiveSegmentedListItem(
                            onClick = { viewModel.setSortOrder(nextOrder) },
                            leadingContent = {
                                Surface(
                                    shape = CircleShape,
                                    color = iconContainerColor,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.ArrowDownward,
                                            contentDescription = null,
                                            tint = iconTintColor,
                                            modifier = Modifier
                                                .size(20.dp)
                                                .rotate(iconRotation)
                                                .scale(iconScale)
                                        )
                                    }
                                }
                            },
                            content = {
                                Text(
                                    text = stringResource(R.string.bookshelf_settings_sort_order),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium
                                )
                            },
                            trailingContent = {
                                Surface(
                                    shape = PillShape,
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = stringResource(settings.sortOrder.labelRes),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 2.2 排序依据（单选 SegmentedGroup，动态形变无露底）
                SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                    items(
                        items = BookshelfSortBy.entries,
                        key = { it.name }
                    ) { sortBy ->
                        SegmentedRadioItem(
                            title = stringResource(sortBy.labelRes),
                            selected = sortBy == settings.sortBy,
                            onClick = { viewModel.setSortBy(sortBy) }
                        )
                    }
                }
            }

            // 3. 分类管理与显示 (3.3 显示书籍数量 & 3.4 分类管理)
            item {
                SectionHeader(title = stringResource(R.string.bookshelf_settings_category_title))

                SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                    // 3.3 显示分类书籍数量开关
                    item {
                        SegmentedSwitchItem(
                            title = stringResource(R.string.bookshelf_settings_show_count),
                            subtitle = stringResource(R.string.bookshelf_settings_show_count_desc),
                            checked = settings.showCategoryCount,
                            onCheckedChange = { viewModel.setShowCategoryCount(it) }
                        )
                    }

                    // 3.4 自定义分类管理入口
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

            // 4. 下拉刷新自愈与同步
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
        }
    }
}




