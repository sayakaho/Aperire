package com.dollchestra.aperire.ui.settings

import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfGridTitleDisplay
import com.dollchestra.aperire.domain.library.BookshelfListDensity
import com.dollchestra.aperire.domain.library.BookshelfProgressIndicatorStyle
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSliderItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.settingsSections
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import kotlin.math.roundToInt

// region 1. 入口与配置契约

private object BookshelfSettingsDefaults {
    val StageShape = RoundedCornerShape(22.dp)
    val StagePadding = 12.dp
    val HeroModeGap = 10.dp
    val PreviewStageContentHeight = 184.dp
    val MaxGridCoverWidth = 102.dp
    const val AdaptivePreviewColumns = 3
    const val CoverAspectRatio = 0.71f
    const val ModeTransitionDurationMs = 340
    const val ModeSlideDistanceRatio = 0.22f
    const val ModeExitPhaseEnd = 0.36f
    const val ModeEnterPhaseStart = 0.22f
    const val ModeTransitionMinScale = 0.96f
    const val AlphaEpsilon = 0.005f
    val CollapsibleSlideOffset = 18.dp
    const val CollapsibleMinScale = 0.97f
    const val CollapsibleFadeStart = 0.14f
    val ListCardHeight = 56.dp
    val CompactListCardHeight = 41.dp
    val ListRowGap = 8.dp
    val CompactListRowGap = 6.dp
}

private val GRID_COLUMN_OPTIONS =
    listOf(0) + (BookshelfSettings.MIN_GRID_COLUMNS..BookshelfSettings.MAX_GRID_COLUMNS).toList()

private val PREVIEW_GRID_PROGRESS = floatArrayOf(0.72f, 0.34f, 0.91f, 0.18f, 0.56f, 0.45f)
private val PREVIEW_LIST_PROGRESS = floatArrayOf(0.68f, 0.42f, 0.16f, 0.84f)
private val PREVIEW_LIST_TITLE_FRACTIONS = floatArrayOf(0.68f, 0.54f, 0.62f, 0.48f)
private val PREVIEW_LIST_AUTHOR_FRACTIONS = floatArrayOf(0.42f, 0.34f, 0.38f, 0.30f)
private val PREVIEW_LIST_DESC_FRACTIONS = floatArrayOf(0.78f, 0.66f, 0.72f, 0.56f)

sealed interface BookshelfSettingsAction {
    data class SelectViewMode(val mode: BookshelfViewMode) : BookshelfSettingsAction
    data class SelectListDensity(val density: BookshelfListDensity) : BookshelfSettingsAction
    data class SelectGridTitleDisplay(val display: BookshelfGridTitleDisplay) : BookshelfSettingsAction
    data class ToggleDirectReading(val enabled: Boolean) : BookshelfSettingsAction
    data class ToggleResumeReaderOnLaunch(val enabled: Boolean) : BookshelfSettingsAction
    data class SelectStartupCategory(val categoryKey: String?) : BookshelfSettingsAction
    data class ToggleSkeuomorphicCover(val enabled: Boolean) : BookshelfSettingsAction
    data class SetGridColumns(val columns: Int) : BookshelfSettingsAction
    data class SelectProgressIndicatorStyle(val style: BookshelfProgressIndicatorStyle) : BookshelfSettingsAction
    data class ToggleShowImportOriginBadge(val enabled: Boolean) : BookshelfSettingsAction
    data class ToggleShowCategoryCount(val enabled: Boolean) : BookshelfSettingsAction
    data class ToggleUnwrapSingleBookGroups(val enabled: Boolean) : BookshelfSettingsAction
    data class ToggleRememberCategoryView(val enabled: Boolean) : BookshelfSettingsAction
    data object ClearCategoryViewConfigs : BookshelfSettingsAction
    data object ResetToDefaults : BookshelfSettingsAction
    data object NavigateToCategoryManagement : BookshelfSettingsAction
    data object NavigateToGroupAliasManagement : BookshelfSettingsAction
    data object NavigateBack : BookshelfSettingsAction
}

@Composable
fun BookshelfSettingsScreen(
    viewModel: BookshelfSettingsViewModel,
    onBack: () -> Unit,
    onNavigateToCategoryManagement: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToGroupAliasManagement: () -> Unit = {},
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val customCategories by viewModel.customCategories.collectAsStateWithLifecycle()

    BookshelfSettingsContent(
        settings = settings,
        customCategories = customCategories,
        modifier = modifier,
        onAction = { action ->
            when (action) {
                BookshelfSettingsAction.NavigateBack -> onBack()
                BookshelfSettingsAction.NavigateToCategoryManagement -> onNavigateToCategoryManagement()
                BookshelfSettingsAction.NavigateToGroupAliasManagement -> onNavigateToGroupAliasManagement()
                is BookshelfSettingsAction.SelectViewMode -> viewModel.setViewMode(action.mode)
                is BookshelfSettingsAction.SelectListDensity -> viewModel.setListDensity(action.density)
                is BookshelfSettingsAction.SelectGridTitleDisplay -> viewModel.setGridTitleDisplay(action.display)
                is BookshelfSettingsAction.ToggleDirectReading -> viewModel.setDirectReading(action.enabled)
                is BookshelfSettingsAction.ToggleResumeReaderOnLaunch -> viewModel.setResumeReaderOnLaunch(action.enabled)
                is BookshelfSettingsAction.SelectStartupCategory -> viewModel.setStartupCategoryKey(action.categoryKey)
                is BookshelfSettingsAction.ToggleSkeuomorphicCover -> viewModel.setSkeuomorphicCover(action.enabled)
                is BookshelfSettingsAction.SetGridColumns -> viewModel.setGridColumns(action.columns)
                is BookshelfSettingsAction.SelectProgressIndicatorStyle -> viewModel.setProgressIndicatorStyle(action.style)
                is BookshelfSettingsAction.ToggleShowImportOriginBadge -> viewModel.setShowImportOriginBadge(action.enabled)
                is BookshelfSettingsAction.ToggleShowCategoryCount -> viewModel.setShowCategoryCount(action.enabled)
                is BookshelfSettingsAction.ToggleUnwrapSingleBookGroups -> viewModel.setUnwrapSingleBookGroups(action.enabled)
                is BookshelfSettingsAction.ToggleRememberCategoryView -> viewModel.setRememberCategoryView(action.enabled)
                BookshelfSettingsAction.ClearCategoryViewConfigs -> viewModel.clearCategoryViewConfigs()
                BookshelfSettingsAction.ResetToDefaults -> viewModel.resetToDefaults()
            }
        },
    )
}

// endregion

// region 2. 主内容与分组布局

@Immutable
private data class StartupCategoryOption(
    val key: String?,
    val customName: String? = null,
)

@Composable
fun BookshelfSettingsContent(
    settings: BookshelfSettings,
    onAction: (BookshelfSettingsAction) -> Unit,
    modifier: Modifier = Modifier,
    customCategories: List<Category> = emptyList(),
) {
    var showResetDialog by remember { mutableStateOf(false) }
    var showClearCategoryViewsDialog by remember { mutableStateOf(false) }
    val previewGridColumnsState = remember(settings.gridColumns) {
        mutableIntStateOf(settings.gridColumns)
    }
    val hasCustomPreferences = remember(settings) { settings.hasCustomPreferences() }
    val customCategoryCount = customCategories.size
    val savedCategoryViewCount = settings.categoryViewConfigs.size
    val startupCategoryOptions = remember(customCategories) {
        buildList(customCategories.size + 2) {
            add(StartupCategoryOption(key = null))
            add(StartupCategoryOption(key = BookshelfCategory.All.key))
            customCategories.forEach { category ->
                add(
                    StartupCategoryOption(
                        key = BookshelfCategory.Custom(category.id, category.name).key,
                        customName = category.name,
                    )
                )
            }
        }
    }
    val selectedStartupOption = remember(settings.startupCategoryKey, startupCategoryOptions) {
        val targetKey = settings.startupCategoryKey
        if (targetKey == null) {
            startupCategoryOptions.first()
        } else {
            startupCategoryOptions.firstOrNull { it.key == targetKey }
                ?: startupCategoryOptions.first { it.key == BookshelfCategory.All.key }
        }
    }

    AperireScaffold(
        title = stringResource(R.string.bookshelf_settings_title),
        collapsingTitle = true,
        onBack = { onAction(BookshelfSettingsAction.NavigateBack) },
        actions = {
            IconButton(
                onClick = { showResetDialog = true },
                enabled = hasCustomPreferences,
            ) {
                Icon(
                    imageVector = AperireIcons.RestartAlt,
                    contentDescription = stringResource(R.string.bookshelf_settings_reset),
                )
            }
        },
        modifier = modifier,
    ) { contentPadding ->
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier.fillMaxSize(),
        ) {
            settingsSections {
                section(keyPrefix = "bookshelf_preview_layout") {
                    block(
                        key = "preview_and_grid_options",
                        contentType = "bookshelf_preview_layout",
                        fadeDuringSliderPeek = false,
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            BookshelfPreviewHero(
                                viewMode = settings.viewMode,
                                listDensity = settings.listDensity,
                                gridColumnsProvider = { previewGridColumnsState.intValue },
                                gridTitleDisplay = settings.gridTitleDisplay,
                                skeuomorphicCover = settings.skeuomorphicCover,
                                progressIndicatorStyle = settings.progressIndicatorStyle,
                                showImportOriginBadge = settings.showImportOriginBadge,
                                onSelectViewMode = { onAction(BookshelfSettingsAction.SelectViewMode(it)) },
                            )

                            CollapsibleFixedContent(
                                expanded = settings.viewMode == BookshelfViewMode.Grid,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                SegmentedGroup(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = AperireListSpacing.BlockGap),
                                ) {
                                    item(key = "gridColumns") {
                                        GridColumnsSliderItem(
                                            gridColumns = settings.gridColumns,
                                            onPreviewColumnsChange = { previewGridColumnsState.intValue = it },
                                            onColumnsCommitted = { onAction(BookshelfSettingsAction.SetGridColumns(it)) },
                                        )
                                    }

                                    item(key = "gridTitleDisplay") {
                                        SegmentedDropdownItem(
                                            title = stringResource(R.string.bookshelf_settings_grid_title),
                                            selectedValue = settings.gridTitleDisplay,
                                            options = BookshelfGridTitleDisplay.entries,
                                            onOptionSelected = {
                                                onAction(BookshelfSettingsAction.SelectGridTitleDisplay(it))
                                            },
                                            labelProvider = { stringResource(it.labelRes) },
                                            itemLeadingContent = { display ->
                                                Icon(
                                                    imageVector = when (display) {
                                                        BookshelfGridTitleDisplay.CoverOnly -> AperireIcons.Image
                                                        BookshelfGridTitleDisplay.SingleLine -> AperireIcons.FormatAlignLeft
                                                        BookshelfGridTitleDisplay.TwoLines -> AperireIcons.FormatAlignJustify
                                                    },
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            },
                                        )
                                    }
                                }
                            }

                            CollapsibleFixedContent(
                                expanded = settings.viewMode == BookshelfViewMode.List,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                SegmentedGroup(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = AperireListSpacing.BlockGap),
                                ) {
                                    item(key = "listDensity") {
                                        ListDensityDropdownItem(
                                            listDensity = settings.listDensity,
                                            onSelect = { onAction(BookshelfSettingsAction.SelectListDensity(it)) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                section(
                    keyPrefix = "bookshelf_cover_badges",
                    titleRes = R.string.bookshelf_settings_section_cover_badges,
                ) {
                    segmentedGroup {
                        item(key = "skeuomorphicCover") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.bookshelf_settings_skeuomorphic_cover),
                                subtitle = stringResource(R.string.bookshelf_settings_skeuomorphic_cover_desc),
                                icon = AperireIcons.Book,
                                checked = settings.skeuomorphicCover,
                                onCheckedChange = { onAction(BookshelfSettingsAction.ToggleSkeuomorphicCover(it)) },
                            )
                        }

                        item(key = "progressIndicatorStyle") {
                            ProgressIndicatorStyleDropdownItem(
                                style = settings.progressIndicatorStyle,
                                onSelect = { onAction(BookshelfSettingsAction.SelectProgressIndicatorStyle(it)) },
                            )
                        }

                        item(key = "showImportOriginBadge") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.bookshelf_settings_show_import_origin_badge),
                                subtitle = stringResource(R.string.bookshelf_settings_show_import_origin_badge_desc),
                                icon = AperireIcons.CloudDone,
                                checked = settings.showImportOriginBadge,
                                onCheckedChange = { onAction(BookshelfSettingsAction.ToggleShowImportOriginBadge(it)) },
                            )
                        }
                    }
                }

                section(
                    keyPrefix = "bookshelf_organization",
                    titleRes = R.string.bookshelf_settings_section_organization,
                ) {
                    segmentedGroup {
                        item(key = "showCount") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.bookshelf_settings_show_count),
                                subtitle = stringResource(R.string.bookshelf_settings_show_count_desc),
                                icon = AperireIcons.Tag,
                                checked = settings.showCategoryCount,
                                onCheckedChange = { onAction(BookshelfSettingsAction.ToggleShowCategoryCount(it)) },
                            )
                        }

                        item(key = "unwrapSingleBookGroups") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.bookshelf_settings_unwrap_single_book_groups),
                                subtitle = stringResource(R.string.bookshelf_settings_unwrap_single_book_groups_desc),
                                icon = AperireIcons.FolderOpen,
                                checked = settings.unwrapSingleBookGroups,
                                onCheckedChange = {
                                    onAction(BookshelfSettingsAction.ToggleUnwrapSingleBookGroups(it))
                                },
                            )
                        }

                        item(key = "rememberCategoryView") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.bookshelf_view_options_remember_per_category),
                                subtitle = stringResource(R.string.bookshelf_view_options_remember_per_category_desc),
                                icon = AperireIcons.Bookmarks,
                                checked = settings.rememberCategoryView,
                                onCheckedChange = { onAction(BookshelfSettingsAction.ToggleRememberCategoryView(it)) },
                            )
                        }

                        if (savedCategoryViewCount > 0) {
                            item(key = "clearCategoryViews") {
                                SegmentedNavigationItem(
                                    title = stringResource(R.string.bookshelf_settings_clear_category_views),
                                    subtitle = pluralStringResource(
                                        R.plurals.bookshelf_settings_clear_category_views_desc,
                                        savedCategoryViewCount,
                                        savedCategoryViewCount,
                                    ),
                                    icon = AperireIcons.RestartAlt,
                                    trailingIcon = null,
                                    onClick = { showClearCategoryViewsDialog = true },
                                )
                            }
                        }

                        item(key = "manageCategories") {
                            SegmentedNavigationItem(
                                title = stringResource(R.string.bookshelf_settings_manage_categories),
                                subtitle = if (customCategoryCount <= 0) {
                                    stringResource(R.string.bookshelf_settings_manage_categories_desc)
                                } else {
                                    pluralStringResource(
                                        R.plurals.bookshelf_settings_manage_categories_count,
                                        customCategoryCount,
                                        customCategoryCount,
                                    )
                                },
                                icon = AperireIcons.Category,
                                onClick = { onAction(BookshelfSettingsAction.NavigateToCategoryManagement) },
                            )
                        }

                        item(key = "manageGroupAliases") {
                            SegmentedNavigationItem(
                                title = stringResource(R.string.bookshelf_settings_group_aliases),
                                subtitle = if (settings.groupAliasRules.isEmpty()) {
                                    stringResource(R.string.bookshelf_settings_group_aliases_desc)
                                } else {
                                    pluralStringResource(
                                        R.plurals.bookshelf_settings_group_aliases_count,
                                        settings.groupAliasRules.size,
                                        settings.groupAliasRules.size,
                                    )
                                },
                                icon = AperireIcons.Merge,
                                onClick = { onAction(BookshelfSettingsAction.NavigateToGroupAliasManagement) },
                            )
                        }
                    }
                }

                section(
                    keyPrefix = "bookshelf_behavior",
                    titleRes = R.string.bookshelf_settings_section_behavior,
                ) {
                    segmentedGroup {
                        item(key = "directReading") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.bookshelf_settings_direct_reading),
                                subtitle = stringResource(R.string.bookshelf_settings_direct_reading_desc),
                                icon = AperireIcons.TouchApp,
                                checked = settings.directReading,
                                onCheckedChange = { onAction(BookshelfSettingsAction.ToggleDirectReading(it)) },
                            )
                        }

                        item(key = "resumeReaderOnLaunch") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.bookshelf_settings_resume_reader_on_launch),
                                subtitle = stringResource(R.string.bookshelf_settings_resume_reader_on_launch_desc),
                                icon = AperireIcons.AutoStories,
                                checked = settings.resumeReaderOnLaunch,
                                onCheckedChange = { onAction(BookshelfSettingsAction.ToggleResumeReaderOnLaunch(it)) },
                            )
                        }

                        item(key = "startupCategory") {
                            StartupCategoryDropdownItem(
                                selectedOption = selectedStartupOption,
                                options = startupCategoryOptions,
                                onSelect = { option ->
                                    onAction(BookshelfSettingsAction.SelectStartupCategory(option.key))
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showResetDialog) {
        AperireConfirmDialog(
            title = stringResource(R.string.bookshelf_settings_reset),
            message = stringResource(R.string.bookshelf_settings_reset_message),
            icon = AperireIcons.RestartAlt,
            confirmText = stringResource(R.string.bookshelf_settings_reset_confirm),
            dismissText = stringResource(R.string.action_cancel),
            onConfirm = {
                onAction(BookshelfSettingsAction.ResetToDefaults)
                showResetDialog = false
            },
            onDismiss = { showResetDialog = false },
        )
    }

    if (showClearCategoryViewsDialog) {
        AperireConfirmDialog(
            title = stringResource(R.string.bookshelf_settings_clear_category_views),
            message = stringResource(R.string.bookshelf_settings_clear_category_views_message),
            icon = AperireIcons.RestartAlt,
            confirmText = stringResource(R.string.bookshelf_settings_clear_category_views_confirm),
            dismissText = stringResource(R.string.action_cancel),
            onConfirm = {
                onAction(BookshelfSettingsAction.ClearCategoryViewConfigs)
                showClearCategoryViewsDialog = false
            },
            onDismiss = { showClearCategoryViewsDialog = false },
        )
    }
}

@Composable
private fun ListDensityDropdownItem(
    listDensity: BookshelfListDensity,
    onSelect: (BookshelfListDensity) -> Unit,
) {
    SegmentedDropdownItem(
        title = stringResource(R.string.bookshelf_settings_list_density),
        selectedValue = listDensity,
        options = BookshelfListDensity.entries,
        onOptionSelected = onSelect,
        icon = listDensityIcon(listDensity),
        labelProvider = { stringResource(it.labelRes) },
        itemLeadingContent = { density ->
            Icon(
                imageVector = listDensityIcon(density),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        },
    )
}

private fun listDensityIcon(density: BookshelfListDensity) = when (density) {
    BookshelfListDensity.Standard -> AperireIcons.ViewAgenda
    BookshelfListDensity.Compact -> AperireIcons.ViewList
}

@Composable
private fun ProgressIndicatorStyleDropdownItem(
    style: BookshelfProgressIndicatorStyle,
    onSelect: (BookshelfProgressIndicatorStyle) -> Unit,
) {
    SegmentedDropdownItem(
        title = stringResource(R.string.bookshelf_settings_show_progress_indicator),
        subtitle = stringResource(R.string.bookshelf_settings_show_progress_indicator_desc),
        icon = AperireIcons.QueryStats,
        selectedValue = style,
        options = BookshelfProgressIndicatorStyle.entries,
        onOptionSelected = onSelect,
        labelProvider = { stringResource(it.labelRes) },
        itemLeadingContent = { option ->
            Icon(
                imageVector = when (option) {
                    BookshelfProgressIndicatorStyle.Hidden -> AperireIcons.VisibilityOff
                    BookshelfProgressIndicatorStyle.Ring -> AperireIcons.RadioButtonUnchecked
                    BookshelfProgressIndicatorStyle.BottomBar -> AperireIcons.Remove
                    BookshelfProgressIndicatorStyle.Badge -> AperireIcons.QueryStats
                },
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        },
    )
}

@Composable
private fun StartupCategoryDropdownItem(
    selectedOption: StartupCategoryOption,
    options: List<StartupCategoryOption>,
    onSelect: (StartupCategoryOption) -> Unit,
) {
    SegmentedDropdownItem(
        title = stringResource(R.string.bookshelf_settings_startup_category),
        subtitle = stringResource(R.string.bookshelf_settings_startup_category_desc),
        icon = AperireIcons.CollectionsBookmark,
        selectedValue = selectedOption,
        options = options,
        onOptionSelected = onSelect,
        labelProvider = { option ->
            when {
                option.key == null -> stringResource(R.string.bookshelf_settings_startup_category_last)
                option.key == BookshelfCategory.All.key -> stringResource(R.string.bookshelf_category_all)
                else -> option.customName.orEmpty()
            }
        },
        itemLeadingContent = { option ->
            Icon(
                imageVector = when {
                    option.key == null -> AperireIcons.History
                    option.key == BookshelfCategory.All.key -> AperireIcons.LibraryBooks
                    else -> AperireIcons.Category
                },
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        },
    )
}

/**
 * 保持子节点常驻组合的零重建折叠容器：避免切回网格模式时反复销毁重建重型 Slider 与菜单项，
 * 并通过顶部锚定的位移、微缩与错峰淡入淡出提供清晰舒展的抽屉式进出场动效。
 */
@Composable
private fun CollapsibleFixedContent(
    expanded: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val progressState = animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "grid_options_collapse",
    )
    val semanticsModifier = if (expanded) Modifier else Modifier.clearAndSetSemantics { }

    Box(
        modifier = modifier
            .then(semanticsModifier)
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val p = progressState.value.coerceIn(0f, 1f)
                if (p <= BookshelfSettingsDefaults.AlphaEpsilon) {
                    layout(placeable.width, 0) {}
                } else {
                    val visibleHeight = (placeable.height * p).roundToInt()
                    layout(placeable.width, visibleHeight) {
                        placeable.place(0, 0)
                    }
                }
            }
            .graphicsLayer {
                val p = progressState.value.coerceIn(0f, 1f)
                val fadeAlpha = (
                    (p - BookshelfSettingsDefaults.CollapsibleFadeStart) /
                        (1f - BookshelfSettingsDefaults.CollapsibleFadeStart)
                    ).coerceIn(0f, 1f)
                val scale = lerp(BookshelfSettingsDefaults.CollapsibleMinScale, 1f, p)
                alpha = fadeAlpha
                translationY = -(1f - p) * BookshelfSettingsDefaults.CollapsibleSlideOffset.toPx()
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0.5f, 0f)
                clip = p < 1f
            },
    ) {
        content()
    }
}

@Composable
private fun GridColumnsSliderItem(
    gridColumns: Int,
    onPreviewColumnsChange: (Int) -> Unit,
    onColumnsCommitted: (Int) -> Unit,
) {
    val initialIndex = remember(gridColumns) {
        GRID_COLUMN_OPTIONS.indexOf(gridColumns).coerceAtLeast(0).toFloat()
    }
    var sliderIndex by remember(gridColumns) {
        mutableFloatStateOf(initialIndex)
    }
    val selectedIndex = sliderIndex.roundToInt().coerceIn(0, GRID_COLUMN_OPTIONS.lastIndex)
    val columnsInt = GRID_COLUMN_OPTIONS[selectedIndex]
    val defaultIndex = remember {
        GRID_COLUMN_OPTIONS.indexOf(BookshelfSettings.DEFAULT.gridColumns).coerceAtLeast(0).toFloat()
    }

    SegmentedSliderItem(
        title = stringResource(R.string.bookshelf_settings_grid_columns),
        valueBadgeText = if (columnsInt <= 0) {
            stringResource(R.string.bookshelf_settings_columns_adaptive)
        } else {
            pluralStringResource(R.plurals.bookshelf_settings_columns_count_format, columnsInt, columnsInt)
        },
        value = sliderIndex,
        onValueChange = { raw ->
            val snappedIndex = raw.roundToInt().coerceIn(0, GRID_COLUMN_OPTIONS.lastIndex)
            sliderIndex = snappedIndex.toFloat()
            onPreviewColumnsChange(GRID_COLUMN_OPTIONS[snappedIndex])
        },
        onValueChangeFinished = {
            if (gridColumns != columnsInt) {
                onColumnsCommitted(columnsInt)
            }
        },
        onResetToDefault = {
            val defaultColumns = BookshelfSettings.DEFAULT.gridColumns
            sliderIndex = defaultIndex
            onPreviewColumnsChange(defaultColumns)
            if (gridColumns != defaultColumns) {
                onColumnsCommitted(defaultColumns)
            }
        },
        valueRange = 0f..GRID_COLUMN_OPTIONS.lastIndex.toFloat(),
        defaultValue = defaultIndex,
        steps = (GRID_COLUMN_OPTIONS.size - 2).coerceAtLeast(0),
        minLabel = stringResource(R.string.bookshelf_settings_columns_adaptive),
        maxLabel = pluralStringResource(
            R.plurals.bookshelf_settings_columns_count_format,
            BookshelfSettings.MAX_GRID_COLUMNS,
            BookshelfSettings.MAX_GRID_COLUMNS,
        ),
    )
}

// endregion

// region 3. 单节点纯 GPU 实时书架预览舞台

@Immutable
private data class PreviewPalette(
    val coverContainers: List<Color>,
    val coverAccents: List<Color>,
    val listCardColor: Color,
    val paperColor: Color,
    val paperEdgeBorder: Color,
    val spineShade: Color,
    val spineHighlight: Color,
    val titlePrimary: Color,
    val titleSecondary: Color,
    val authorColor: Color,
    val descColor: Color,
    val progressColor: Color,
    val progressInverseColor: Color,
    val progressTrackColor: Color,
    val progressBarOverlayTrack: Color,
    val badgeBg: Color,
    val badgeFg: Color,
    val pillContainer: Color,
    val pillContent: Color,
)

@Composable
private fun rememberPreviewPalette(): PreviewPalette {
    val colors = MaterialTheme.colorScheme
    return remember(colors) {
        PreviewPalette(
            coverContainers = listOf(
                colors.primaryContainer,
                colors.secondaryContainer,
                colors.tertiaryContainer,
            ),
            coverAccents = listOf(
                colors.onPrimaryContainer,
                colors.onSecondaryContainer,
                colors.onTertiaryContainer,
            ),
            listCardColor = colors.surfaceBright,
            paperColor = colors.surfaceBright,
            paperEdgeBorder = colors.outlineVariant.copy(alpha = 0.65f),
            spineShade = colors.scrim.copy(alpha = 0.14f),
            spineHighlight = colors.surfaceBright.copy(alpha = 0.28f),
            titlePrimary = colors.onSurface.copy(alpha = 0.76f),
            titleSecondary = colors.onSurface.copy(alpha = 0.50f),
            authorColor = colors.onSurfaceVariant.copy(alpha = 0.44f),
            descColor = colors.onSurfaceVariant.copy(alpha = 0.28f),
            progressColor = colors.primary,
            progressInverseColor = colors.inversePrimary,
            progressTrackColor = colors.surfaceContainerHighest,
            progressBarOverlayTrack = colors.scrim.copy(alpha = 0.36f),
            badgeBg = colors.inverseSurface.copy(alpha = 0.82f),
            badgeFg = colors.inverseOnSurface,
            pillContainer = colors.primaryContainer.copy(alpha = 0.90f),
            pillContent = colors.onPrimaryContainer,
        )
    }
}

private data class PreviewProgressAlphas(
    val ring: Float,
    val bottomBar: Float,
    val badge: Float,
)

@Composable
private fun BookshelfPreviewHero(
    viewMode: BookshelfViewMode,
    listDensity: BookshelfListDensity,
    gridColumnsProvider: () -> Int,
    gridTitleDisplay: BookshelfGridTitleDisplay,
    skeuomorphicCover: Boolean,
    progressIndicatorStyle: BookshelfProgressIndicatorStyle,
    showImportOriginBadge: Boolean,
    onSelectViewMode: (BookshelfViewMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BookshelfSettingsDefaults.HeroModeGap),
        modifier = modifier.fillMaxWidth(),
    ) {
        Surface(
            shape = BookshelfSettingsDefaults.StageShape,
            color = MaterialTheme.colorScheme.canvasContainer,
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f),
                    shape = BookshelfSettingsDefaults.StageShape,
                )
                .clearAndSetSemantics { },
        ) {
            BookshelfPreviewCanvas(
                viewMode = viewMode,
                listDensity = listDensity,
                gridColumnsProvider = gridColumnsProvider,
                gridTitleDisplay = gridTitleDisplay,
                skeuomorphicCover = skeuomorphicCover,
                progressIndicatorStyle = progressIndicatorStyle,
                showImportOriginBadge = showImportOriginBadge,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(BookshelfSettingsDefaults.StagePadding)
                    .height(BookshelfSettingsDefaults.PreviewStageContentHeight),
            )
        }

        ButtonGroup(
            items = BookshelfViewMode.entries,
            selectedItem = viewMode,
            onItemSelected = onSelectViewMode,
            itemLabel = { stringResource(it.labelRes) },
            itemIcon = { mode ->
                when (mode) {
                    BookshelfViewMode.Grid -> AperireIcons.GridView
                    BookshelfViewMode.List -> AperireIcons.ViewList
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun BookshelfPreviewCanvas(
    viewMode: BookshelfViewMode,
    listDensity: BookshelfListDensity,
    gridColumnsProvider: () -> Int,
    gridTitleDisplay: BookshelfGridTitleDisplay,
    skeuomorphicCover: Boolean,
    progressIndicatorStyle: BookshelfProgressIndicatorStyle,
    showImportOriginBadge: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = rememberPreviewPalette()
    var activeMode by remember { mutableStateOf(viewMode) }
    var previousMode by remember { mutableStateOf<BookshelfViewMode?>(null) }
    val transitionAnim = remember { Animatable(1f) }

    LaunchedEffect(viewMode) {
        if (viewMode != activeMode) {
            previousMode = activeMode
            activeMode = viewMode
            transitionAnim.snapTo(0f)
            transitionAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = BookshelfSettingsDefaults.ModeTransitionDurationMs,
                    easing = MotionTokens.M3EmphasizedEasing,
                ),
            )
            previousMode = null
        }
    }

    val skeuomorphicState = animateFloatAsState(
        targetValue = if (skeuomorphicCover) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "preview_skeuomorphic_progress",
    )
    val listCompactState = animateFloatAsState(
        targetValue = if (listDensity == BookshelfListDensity.Compact) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "preview_list_compact",
    )
    val progressRingAlphaState = animateFloatAsState(
        targetValue = if (progressIndicatorStyle == BookshelfProgressIndicatorStyle.Ring) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "preview_progress_ring_alpha",
    )
    val progressBarAlphaState = animateFloatAsState(
        targetValue = if (progressIndicatorStyle == BookshelfProgressIndicatorStyle.BottomBar) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "preview_progress_bar_alpha",
    )
    val progressBadgeAlphaState = animateFloatAsState(
        targetValue = if (progressIndicatorStyle == BookshelfProgressIndicatorStyle.Badge) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "preview_progress_badge_alpha",
    )
    val badgeAlphaState = animateFloatAsState(
        targetValue = if (showImportOriginBadge) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "preview_badge_alpha",
    )
    val titleLinesState = animateFloatAsState(
        targetValue = when (gridTitleDisplay) {
            BookshelfGridTitleDisplay.CoverOnly -> 0f
            BookshelfGridTitleDisplay.SingleLine -> 1f
            BookshelfGridTitleDisplay.TwoLines -> 2f
        },
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "preview_title_lines",
    )

    Canvas(modifier = modifier) {
        val t = transitionAnim.value.coerceIn(0f, 1f)
        val skeuomorphic = skeuomorphicState.value.coerceIn(0f, 1f)
        val listCompact = listCompactState.value.coerceIn(0f, 1f)
        val progressAlphas = PreviewProgressAlphas(
            ring = progressRingAlphaState.value.coerceIn(0f, 1f),
            bottomBar = progressBarAlphaState.value.coerceIn(0f, 1f),
            badge = progressBadgeAlphaState.value.coerceIn(0f, 1f),
        )
        val badgeAlpha = badgeAlphaState.value.coerceIn(0f, 1f)
        val titleLines = titleLinesState.value.coerceIn(0f, 2f)
        val slideDistance = size.width * BookshelfSettingsDefaults.ModeSlideDistanceRatio
        val direction = if (activeMode == BookshelfViewMode.List) 1f else -1f

        val rawColumns = gridColumnsProvider()
        val resolvedColumns = if (rawColumns <= 0) {
            BookshelfSettingsDefaults.AdaptivePreviewColumns
        } else {
            rawColumns.coerceIn(
                BookshelfSettings.MIN_GRID_COLUMNS,
                BookshelfSettings.MAX_GRID_COLUMNS,
            )
        }

        clipRect {
            val exitingMode = previousMode
            if (exitingMode != null && t < BookshelfSettingsDefaults.ModeExitPhaseEnd) {
                val exitProgress = (t / BookshelfSettingsDefaults.ModeExitPhaseEnd).coerceIn(0f, 1f)
                val exitAlpha = 1f - exitProgress
                if (exitAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
                    val exitScale = lerp(1f, BookshelfSettingsDefaults.ModeTransitionMinScale, exitProgress)
                    val exitOffsetX = -direction * slideDistance * exitProgress
                    withTransform({
                        translate(left = exitOffsetX)
                        scale(scaleX = exitScale, scaleY = exitScale, pivot = center)
                    }) {
                        drawModePreview(
                            mode = exitingMode,
                            palette = palette,
                            columns = resolvedColumns,
                            titleLines = titleLines,
                            listCompact = listCompact,
                            skeuomorphic = skeuomorphic,
                            progressAlphas = progressAlphas,
                            badgeAlpha = badgeAlpha,
                            layerAlpha = exitAlpha,
                        )
                    }
                }
            }

            val enterProgress = if (exitingMode == null) {
                1f
            } else {
                (
                    (t - BookshelfSettingsDefaults.ModeEnterPhaseStart) /
                        (1f - BookshelfSettingsDefaults.ModeEnterPhaseStart)
                    ).coerceIn(0f, 1f)
            }
            if (enterProgress > BookshelfSettingsDefaults.AlphaEpsilon) {
                val enterScale = lerp(BookshelfSettingsDefaults.ModeTransitionMinScale, 1f, enterProgress)
                val enterOffsetX = direction * slideDistance * (1f - enterProgress)
                withTransform({
                    translate(left = enterOffsetX)
                    scale(scaleX = enterScale, scaleY = enterScale, pivot = center)
                }) {
                    drawModePreview(
                        mode = activeMode,
                        palette = palette,
                        columns = resolvedColumns,
                        titleLines = titleLines,
                        listCompact = listCompact,
                        skeuomorphic = skeuomorphic,
                        progressAlphas = progressAlphas,
                        badgeAlpha = badgeAlpha,
                        layerAlpha = enterProgress,
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawModePreview(
    mode: BookshelfViewMode,
    palette: PreviewPalette,
    columns: Int,
    titleLines: Float,
    listCompact: Float,
    skeuomorphic: Float,
    progressAlphas: PreviewProgressAlphas,
    badgeAlpha: Float,
    layerAlpha: Float,
) {
    when (mode) {
        BookshelfViewMode.Grid -> drawGridPreview(
            palette = palette,
            columns = columns,
            titleLines = titleLines,
            skeuomorphic = skeuomorphic,
            progressAlphas = progressAlphas,
            badgeAlpha = badgeAlpha,
            layerAlpha = layerAlpha,
        )

        BookshelfViewMode.List -> drawListPreview(
            palette = palette,
            listCompact = listCompact,
            skeuomorphic = skeuomorphic,
            progressAlphas = progressAlphas,
            badgeAlpha = badgeAlpha,
            layerAlpha = layerAlpha,
        )
    }
}

private fun DrawScope.drawGridPreview(
    palette: PreviewPalette,
    columns: Int,
    titleLines: Float,
    skeuomorphic: Float,
    progressAlphas: PreviewProgressAlphas,
    badgeAlpha: Float,
    layerAlpha: Float,
) {
    val isDense = columns >= 5
    val spacingPx = when {
        columns >= 5 -> 6.dp.toPx()
        columns == 4 -> 8.dp.toPx()
        else -> 10.dp.toPx()
    }
    val maxBookWidthPx = BookshelfSettingsDefaults.MaxGridCoverWidth.toPx()
    val maxRowWidthPx = maxBookWidthPx * columns + spacingPx * (columns - 1)
    val rowWidthPx = minOf(size.width, maxRowWidthPx)
    val startX = (size.width - rowWidthPx) / 2f
    val bookWidthPx = ((rowWidthPx - spacingPx * (columns - 1)) / columns).coerceAtLeast(1f)
    val coverHeightPx = bookWidthPx / BookshelfSettingsDefaults.CoverAspectRatio

    val titleBlockProgress = titleLines.coerceIn(0f, 1f)
    val coverOnlyFactor = (1f - titleBlockProgress).coerceIn(0f, 1f)
    val secondLineProgress = (titleLines - 1f).coerceIn(0f, 1f)
    val titleTopGapPx = (if (isDense) 4.dp else 6.dp).toPx()
    val lineGapPx = (if (isDense) 3.dp else 4.dp).toPx()
    val titleBarHeightPx = (if (isDense) 4.dp else 5.dp).toPx()
    val authorBarHeightPx = (if (isDense) 3.dp else 4.dp).toPx()
    val ringSizePx = (if (isDense) 8.dp else 10.dp).toPx()
    val subtitleRowHeightPx = maxOf(authorBarHeightPx, ringSizePx)

    val textBlockHeightPx = titleBlockProgress * (
        titleTopGapPx + titleBarHeightPx + lineGapPx + subtitleRowHeightPx
        ) + secondLineProgress * (lineGapPx + titleBarHeightPx)
    val totalHeightPx = coverHeightPx + textBlockHeightPx
    val topY = ((size.height - totalHeightPx) / 2f).coerceAtLeast(0f)

    for (index in 0 until columns) {
        val bookLeft = startX + index * (bookWidthPx + spacingPx)
        val paletteIndex = index % palette.coverContainers.size
        val progress = PREVIEW_GRID_PROGRESS[index % PREVIEW_GRID_PROGRESS.size]
        drawPreviewBookCover(
            topLeft = Offset(bookLeft, topY),
            coverSize = Size(bookWidthPx, coverHeightPx),
            containerColor = palette.coverContainers[paletteIndex],
            accentColor = palette.coverAccents[paletteIndex],
            palette = palette,
            skeuomorphic = skeuomorphic,
            badgeAlpha = badgeAlpha * layerAlpha,
            isCloudOrigin = index % 2 == 0,
            compactBadge = isDense,
            layerAlpha = layerAlpha,
            progress = progress,
            coverBottomBarAlpha = progressAlphas.bottomBar * layerAlpha,
            coverBadgeAlpha = progressAlphas.badge * layerAlpha,
            coverRingAlpha = progressAlphas.ring * coverOnlyFactor * layerAlpha,
        )

        val textAlpha = titleBlockProgress * layerAlpha
        if (textAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
            val insetX = 1.dp.toPx()
            val innerWidth = (bookWidthPx - insetX * 2f).coerceAtLeast(0f)
            var cursorY = topY + coverHeightPx + titleTopGapPx * titleBlockProgress

            drawRoundRect(
                color = palette.titlePrimary.scaleAlpha(textAlpha),
                topLeft = Offset(bookLeft + insetX, cursorY),
                size = Size(innerWidth * 0.86f, titleBarHeightPx),
                cornerRadius = CornerRadius(titleBarHeightPx / 2f),
            )
            cursorY += titleBarHeightPx + lineGapPx

            val secondAlpha = secondLineProgress * layerAlpha
            if (secondAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
                drawRoundRect(
                    color = palette.titleSecondary.scaleAlpha(secondAlpha),
                    topLeft = Offset(bookLeft + insetX, cursorY),
                    size = Size(innerWidth * 0.58f, titleBarHeightPx),
                    cornerRadius = CornerRadius(titleBarHeightPx / 2f),
                )
                cursorY += (titleBarHeightPx + lineGapPx) * secondLineProgress
            }

            val authorTop = cursorY + (subtitleRowHeightPx - authorBarHeightPx) / 2f
            drawRoundRect(
                color = palette.authorColor.scaleAlpha(textAlpha),
                topLeft = Offset(bookLeft + insetX, authorTop),
                size = Size(innerWidth * 0.52f, authorBarHeightPx),
                cornerRadius = CornerRadius(authorBarHeightPx / 2f),
            )

            val ringAlpha = progressAlphas.ring * textAlpha
            if (ringAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
                val ringLeft = bookLeft + bookWidthPx - insetX - ringSizePx
                val ringTop = cursorY + (subtitleRowHeightPx - ringSizePx) / 2f
                drawPreviewProgressRing(
                    topLeft = Offset(ringLeft, ringTop),
                    ringSizePx = ringSizePx,
                    progress = progress,
                    trackColor = palette.progressTrackColor.scaleAlpha(ringAlpha),
                    fillColor = palette.progressColor.scaleAlpha(ringAlpha),
                    strokePx = 1.5.dp.toPx(),
                )
            }
        }
    }
}

private fun DrawScope.drawListPreview(
    palette: PreviewPalette,
    listCompact: Float,
    skeuomorphic: Float,
    progressAlphas: PreviewProgressAlphas,
    badgeAlpha: Float,
    layerAlpha: Float,
) {
    val cardHeightPx = lerp(
        BookshelfSettingsDefaults.ListCardHeight.toPx(),
        BookshelfSettingsDefaults.CompactListCardHeight.toPx(),
        listCompact,
    )
    val cardGapPx = lerp(
        BookshelfSettingsDefaults.ListRowGap.toPx(),
        BookshelfSettingsDefaults.CompactListRowGap.toPx(),
        listCompact,
    )
    val cardCornerPx = 12.dp.toPx()
    val innerPadPx = lerp(6.dp.toPx(), 5.dp.toPx(), listCompact)
    val coverGapPx = lerp(10.dp.toPx(), 8.dp.toPx(), listCompact)
    val visibleCount = lerp(3f, 4f, listCompact)
    val totalHeightPx = cardHeightPx * visibleCount + cardGapPx * (visibleCount - 1f)
    val startY = ((size.height - totalHeightPx) / 2f).coerceAtLeast(0f)

    val coverHeightPx = (cardHeightPx - innerPadPx * 2f).coerceAtLeast(1f)
    val coverWidthPx = coverHeightPx * BookshelfSettingsDefaults.CoverAspectRatio
    val textLeftPx = innerPadPx + coverWidthPx + coverGapPx
    val textWidthPx = (size.width - textLeftPx - innerPadPx - 4.dp.toPx()).coerceAtLeast(0f)
    val titleHeightPx = lerp(6.dp.toPx(), 5.dp.toPx(), listCompact)
    val authorHeightPx = lerp(4.dp.toPx(), 3.5.dp.toPx(), listCompact)
    val descHeightPx = 3.dp.toPx()
    val lineGapPx = lerp(4.5.dp.toPx(), 3.5.dp.toPx(), listCompact)
    val progressHeightPx = 3.5.dp.toPx()

    for (index in PREVIEW_LIST_PROGRESS.indices) {
        val rowAlpha = if (index < 3) layerAlpha else listCompact * layerAlpha
        if (rowAlpha <= BookshelfSettingsDefaults.AlphaEpsilon) continue
        val cardTop = startY + index * (cardHeightPx + cardGapPx)
        drawRoundRect(
            color = palette.listCardColor.scaleAlpha(rowAlpha),
            topLeft = Offset(0f, cardTop),
            size = Size(size.width, cardHeightPx),
            cornerRadius = CornerRadius(cardCornerPx),
        )

        val paletteIndex = index % palette.coverContainers.size
        drawPreviewBookCover(
            topLeft = Offset(innerPadPx, cardTop + innerPadPx),
            coverSize = Size(coverWidthPx, coverHeightPx),
            containerColor = palette.coverContainers[paletteIndex],
            accentColor = palette.coverAccents[paletteIndex],
            palette = palette,
            skeuomorphic = skeuomorphic,
            badgeAlpha = badgeAlpha * rowAlpha,
            isCloudOrigin = index % 2 == 0,
            compactBadge = true,
            layerAlpha = rowAlpha,
        )

        val titleY = cardTop + innerPadPx + lerp(3.dp.toPx(), 2.dp.toPx(), listCompact)
        drawRoundRect(
            color = palette.titlePrimary.scaleAlpha(rowAlpha),
            topLeft = Offset(textLeftPx, titleY),
            size = Size(textWidthPx * PREVIEW_LIST_TITLE_FRACTIONS[index], titleHeightPx),
            cornerRadius = CornerRadius(titleHeightPx / 2f),
        )
        val authorY = titleY + titleHeightPx + lineGapPx
        drawRoundRect(
            color = palette.authorColor.scaleAlpha(rowAlpha),
            topLeft = Offset(textLeftPx, authorY),
            size = Size(textWidthPx * PREVIEW_LIST_AUTHOR_FRACTIONS[index], authorHeightPx),
            cornerRadius = CornerRadius(authorHeightPx / 2f),
        )

        val descAlpha = (1f - listCompact) * rowAlpha
        if (descAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
            val descY = authorY + authorHeightPx + lineGapPx
            drawRoundRect(
                color = palette.descColor.scaleAlpha(descAlpha),
                topLeft = Offset(textLeftPx, descY),
                size = Size(textWidthPx * PREVIEW_LIST_DESC_FRACTIONS[index], descHeightPx),
                cornerRadius = CornerRadius(descHeightPx / 2f),
            )
        }

        val progress = PREVIEW_LIST_PROGRESS[index]
        val bottomAnchorY = cardTop + cardHeightPx - innerPadPx - lerp(3.dp.toPx(), 2.dp.toPx(), listCompact)

        val barAlpha = progressAlphas.bottomBar * rowAlpha
        if (barAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
            val barY = bottomAnchorY - progressHeightPx
            val trackCorner = CornerRadius(progressHeightPx / 2f)
            val labelWidth = 18.dp.toPx()
            val labelGap = 6.dp.toPx()
            val barWidth = (textWidthPx - labelWidth - labelGap).coerceAtLeast(12.dp.toPx())
            drawRoundRect(
                color = palette.progressTrackColor.scaleAlpha(barAlpha),
                topLeft = Offset(textLeftPx, barY),
                size = Size(barWidth, progressHeightPx),
                cornerRadius = trackCorner,
            )
            drawRoundRect(
                color = palette.progressColor.scaleAlpha(barAlpha),
                topLeft = Offset(textLeftPx, barY),
                size = Size(barWidth * progress, progressHeightPx),
                cornerRadius = trackCorner,
            )
            drawRoundRect(
                color = palette.progressColor.scaleAlpha(barAlpha),
                topLeft = Offset(textLeftPx + barWidth + labelGap, barY),
                size = Size(labelWidth, progressHeightPx),
                cornerRadius = trackCorner,
            )
        }

        val ringAlpha = progressAlphas.ring * rowAlpha
        if (ringAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
            val ringSizePx = 9.dp.toPx()
            val ringTop = bottomAnchorY - ringSizePx
            drawPreviewProgressRing(
                topLeft = Offset(textLeftPx, ringTop),
                ringSizePx = ringSizePx,
                progress = progress,
                trackColor = palette.progressTrackColor.scaleAlpha(ringAlpha),
                fillColor = palette.progressColor.scaleAlpha(ringAlpha),
                strokePx = 1.6.dp.toPx(),
            )
            val textBarH = 4.dp.toPx()
            drawRoundRect(
                color = palette.progressColor.scaleAlpha(ringAlpha),
                topLeft = Offset(textLeftPx + ringSizePx + 5.dp.toPx(), ringTop + (ringSizePx - textBarH) / 2f),
                size = Size(20.dp.toPx(), textBarH),
                cornerRadius = CornerRadius(textBarH / 2f),
            )
        }

        val pillAlpha = progressAlphas.badge * rowAlpha
        if (pillAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
            val pillW = 24.dp.toPx()
            val pillH = 9.dp.toPx()
            val pillTop = bottomAnchorY - pillH
            drawRoundRect(
                color = palette.pillContainer.scaleAlpha(pillAlpha),
                topLeft = Offset(textLeftPx, pillTop),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(pillH / 2f),
            )
            val innerH = 3.dp.toPx()
            drawRoundRect(
                color = palette.pillContent.scaleAlpha(pillAlpha),
                topLeft = Offset(textLeftPx + 5.dp.toPx(), pillTop + (pillH - innerH) / 2f),
                size = Size(pillW - 10.dp.toPx(), innerH),
                cornerRadius = CornerRadius(innerH / 2f),
            )
        }
    }
}

private fun DrawScope.drawPreviewProgressRing(
    topLeft: Offset,
    ringSizePx: Float,
    progress: Float,
    trackColor: Color,
    fillColor: Color,
    strokePx: Float,
) {
    val arcInset = strokePx / 2f
    val arcSize = Size((ringSizePx - strokePx).coerceAtLeast(1f), (ringSizePx - strokePx).coerceAtLeast(1f))
    val arcTopLeft = Offset(topLeft.x + arcInset, topLeft.y + arcInset)
    drawArc(
        color = trackColor,
        startAngle = 0f,
        sweepAngle = 360f,
        useCenter = false,
        topLeft = arcTopLeft,
        size = arcSize,
        style = Stroke(width = strokePx),
    )
    drawArc(
        color = fillColor,
        startAngle = -90f,
        sweepAngle = 360f * progress,
        useCenter = false,
        topLeft = arcTopLeft,
        size = arcSize,
        style = Stroke(width = strokePx, cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawPreviewBookCover(
    topLeft: Offset,
    coverSize: Size,
    containerColor: Color,
    accentColor: Color,
    palette: PreviewPalette,
    skeuomorphic: Float,
    badgeAlpha: Float,
    isCloudOrigin: Boolean,
    compactBadge: Boolean,
    layerAlpha: Float,
    progress: Float = 0f,
    coverBottomBarAlpha: Float = 0f,
    coverBadgeAlpha: Float = 0f,
    coverRingAlpha: Float = 0f,
) {
    val cornerPx = lerp(6.dp.toPx(), 3.dp.toPx(), skeuomorphic)
    val pageThicknessPx = 2.5.dp.toPx() * skeuomorphic
    val cornerRadius = CornerRadius(cornerPx)

    if (pageThicknessPx > 0.25f) {
        val blockSize = Size(
            (coverSize.width - pageThicknessPx).coerceAtLeast(0f),
            (coverSize.height - pageThicknessPx).coerceAtLeast(0f),
        )
        val blockTopLeft = Offset(topLeft.x + pageThicknessPx, topLeft.y + pageThicknessPx)
        drawRoundRect(
            color = palette.paperColor.scaleAlpha(layerAlpha),
            topLeft = blockTopLeft,
            size = blockSize,
            cornerRadius = cornerRadius,
        )
        drawRoundRect(
            color = palette.paperEdgeBorder.scaleAlpha(layerAlpha),
            topLeft = blockTopLeft,
            size = blockSize,
            cornerRadius = cornerRadius,
            style = Stroke(width = 0.75.dp.toPx()),
        )
    }

    val faceWidth = (coverSize.width - pageThicknessPx).coerceAtLeast(1f)
    val faceHeight = (coverSize.height - pageThicknessPx).coerceAtLeast(1f)
    drawRoundRect(
        color = containerColor.scaleAlpha(layerAlpha),
        topLeft = topLeft,
        size = Size(faceWidth, faceHeight),
        cornerRadius = cornerRadius,
    )

    if (skeuomorphic > BookshelfSettingsDefaults.AlphaEpsilon) {
        val spineAlpha = skeuomorphic * layerAlpha
        val creaseX = (faceWidth * 0.10f).coerceIn(2.dp.toPx(), 6.dp.toPx())
        clipRect(
            left = topLeft.x,
            top = topLeft.y,
            right = topLeft.x + faceWidth,
            bottom = topLeft.y + faceHeight,
        ) {
            drawRect(
                color = palette.spineShade.scaleAlpha(spineAlpha),
                topLeft = topLeft,
                size = Size(creaseX, faceHeight),
            )
            drawLine(
                color = palette.spineHighlight.scaleAlpha(spineAlpha),
                start = Offset(topLeft.x + creaseX, topLeft.y),
                end = Offset(topLeft.x + creaseX, topLeft.y + faceHeight),
                strokeWidth = 1.dp.toPx(),
            )
        }
    }

    val padStart = lerp(6.dp.toPx(), 8.dp.toPx(), skeuomorphic)
    val padTop = 7.dp.toPx()
    val padEnd = 6.dp.toPx()
    val decorWidth = (faceWidth - padStart - padEnd).coerceAtLeast(0f)
    val line1H = 3.5.dp.toPx()
    val line2H = 2.5.dp.toPx()
    if (decorWidth > 4.dp.toPx()) {
        drawRoundRect(
            color = accentColor.scaleAlpha(0.45f * layerAlpha),
            topLeft = Offset(topLeft.x + padStart, topLeft.y + padTop),
            size = Size(decorWidth * 0.70f, line1H),
            cornerRadius = CornerRadius(line1H / 2f),
        )
        drawRoundRect(
            color = accentColor.scaleAlpha(0.25f * layerAlpha),
            topLeft = Offset(topLeft.x + padStart, topLeft.y + padTop + line1H + 3.dp.toPx()),
            size = Size(decorWidth * 0.45f, line2H),
            cornerRadius = CornerRadius(line2H / 2f),
        )
    }

    if (coverBottomBarAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
        val barH = (if (compactBadge) 2.5.dp else 3.dp).toPx()
        val barTop = topLeft.y + faceHeight - barH
        clipRect(
            left = topLeft.x,
            top = topLeft.y,
            right = topLeft.x + faceWidth,
            bottom = topLeft.y + faceHeight,
        ) {
            drawRect(
                color = palette.progressBarOverlayTrack.scaleAlpha(coverBottomBarAlpha),
                topLeft = Offset(topLeft.x, barTop),
                size = Size(faceWidth, barH),
            )
            drawRect(
                color = palette.progressColor.scaleAlpha(coverBottomBarAlpha),
                topLeft = Offset(topLeft.x, barTop),
                size = Size(faceWidth * progress, barH),
            )
        }
    }

    if (coverBadgeAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
        val marginPx = (if (compactBadge) 3.dp else 4.dp).toPx()
        val pillW = (if (compactBadge) 16.dp else 21.dp).toPx()
        val pillH = (if (compactBadge) 8.dp else 10.dp).toPx()
        val pillLeft = topLeft.x + marginPx
        val pillTop = topLeft.y + faceHeight - marginPx - pillH
        drawRoundRect(
            color = palette.badgeBg.scaleAlpha(coverBadgeAlpha),
            topLeft = Offset(pillLeft, pillTop),
            size = Size(pillW, pillH),
            cornerRadius = CornerRadius(pillH / 2f),
        )
        val innerH = 2.5.dp.toPx()
        val innerPad = 3.5.dp.toPx()
        drawRoundRect(
            color = palette.badgeFg.scaleAlpha(coverBadgeAlpha),
            topLeft = Offset(pillLeft + innerPad, pillTop + (pillH - innerH) / 2f),
            size = Size((pillW - innerPad * 2f).coerceAtLeast(2f), innerH),
            cornerRadius = CornerRadius(innerH / 2f),
        )
    }

    if (coverRingAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
        val marginPx = (if (compactBadge) 3.dp else 4.dp).toPx()
        val holderSize = (if (compactBadge) 11.dp else 14.dp).toPx()
        val center = Offset(
            topLeft.x + marginPx + holderSize / 2f,
            topLeft.y + faceHeight - marginPx - holderSize / 2f,
        )
        drawCircle(
            color = palette.badgeBg.scaleAlpha(coverRingAlpha),
            radius = holderSize / 2f,
            center = center,
        )
        val ringSize = holderSize * 0.64f
        drawPreviewProgressRing(
            topLeft = Offset(center.x - ringSize / 2f, center.y - ringSize / 2f),
            ringSizePx = ringSize,
            progress = progress,
            trackColor = palette.badgeFg.scaleAlpha(0.28f * coverRingAlpha),
            fillColor = palette.progressInverseColor.scaleAlpha(coverRingAlpha),
            strokePx = 1.4.dp.toPx(),
        )
    }

    if (badgeAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
        val badgeSizePx = (if (compactBadge) 11.dp else 14.dp).toPx()
        val badgeMarginPx = (if (compactBadge) 3.dp else 4.dp).toPx()
        val bottomLiftPx = (if (compactBadge) 2.dp else 3.dp).toPx() * coverBottomBarAlpha
        val center = Offset(
            topLeft.x + faceWidth - badgeMarginPx - badgeSizePx / 2f,
            topLeft.y + faceHeight - badgeMarginPx - bottomLiftPx - badgeSizePx / 2f,
        )
        drawCircle(
            color = palette.badgeBg.scaleAlpha(badgeAlpha),
            radius = badgeSizePx / 2f,
            center = center,
        )
        val fgColor = palette.badgeFg.scaleAlpha(badgeAlpha)
        if (isCloudOrigin) {
            val r = badgeSizePx * 0.16f
            drawCircle(color = fgColor, radius = r, center = Offset(center.x - r * 0.8f, center.y + r * 0.25f))
            drawCircle(color = fgColor, radius = r * 1.15f, center = Offset(center.x, center.y - r * 0.25f))
            drawCircle(color = fgColor, radius = r * 0.9f, center = Offset(center.x + r * 0.9f, center.y + r * 0.3f))
            drawRoundRect(
                color = fgColor,
                topLeft = Offset(center.x - r * 1.55f, center.y + r * 0.1f),
                size = Size(r * 3.1f, r * 1.1f),
                cornerRadius = CornerRadius(r * 0.55f),
            )
        } else {
            val phoneW = badgeSizePx * 0.34f
            val phoneH = badgeSizePx * 0.50f
            drawRoundRect(
                color = fgColor,
                topLeft = Offset(center.x - phoneW / 2f, center.y - phoneH / 2f),
                size = Size(phoneW, phoneH),
                cornerRadius = CornerRadius(1.dp.toPx()),
                style = Stroke(width = 1.dp.toPx()),
            )
        }
    }
}

private fun Color.scaleAlpha(factor: Float): Color =
    copy(alpha = (alpha * factor).coerceIn(0f, 1f))

// endregion

// region 4. 预览

@Preview(name = "Bookshelf Settings Grid Light", showBackground = true)
@Composable
private fun BookshelfSettingsGridPreview() {
    AperireTheme {
        BookshelfSettingsContent(
            settings = BookshelfSettings(showCategoryCount = true),
            customCategories = listOf(Category(id = 1L, name = "在读"), Category(id = 2L, name = "轻小说")),
            onAction = {},
        )
    }
}

@Preview(name = "Bookshelf Settings List Light", showBackground = true)
@Composable
private fun BookshelfSettingsListPreview() {
    AperireTheme {
        BookshelfSettingsContent(
            settings = BookshelfSettings(
                viewMode = BookshelfViewMode.List,
                listDensity = BookshelfListDensity.Compact,
                skeuomorphicCover = false,
                showCategoryCount = true,
            ),
            customCategories = listOf(Category(id = 1L, name = "在读")),
            onAction = {},
        )
    }
}

@Preview(
    name = "Bookshelf Settings Grid Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun BookshelfSettingsGridDarkPreview() {
    AperireTheme {
        BookshelfSettingsContent(
            settings = BookshelfSettings(
                gridColumns = 4,
                gridTitleDisplay = BookshelfGridTitleDisplay.TwoLines,
                showCategoryCount = true,
            ),
            onAction = {},
        )
    }
}

// endregion
