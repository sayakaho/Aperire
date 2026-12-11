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
import com.dollchestra.aperire.domain.library.BookshelfGridTitleDisplay
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfViewMode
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
    val ListRowGap = 8.dp
}

private val GRID_COLUMN_OPTIONS =
    listOf(0) + (BookshelfSettings.MIN_GRID_COLUMNS..BookshelfSettings.MAX_GRID_COLUMNS).toList()

private val PREVIEW_GRID_PROGRESS = floatArrayOf(0.72f, 0.34f, 0.91f, 0.18f, 0.56f, 0.45f)
private val PREVIEW_LIST_PROGRESS = floatArrayOf(0.68f, 0.42f, 0.16f)
private val PREVIEW_LIST_TITLE_FRACTIONS = floatArrayOf(0.68f, 0.54f, 0.62f)
private val PREVIEW_LIST_AUTHOR_FRACTIONS = floatArrayOf(0.42f, 0.34f, 0.38f)

sealed interface BookshelfSettingsAction {
    data class SelectViewMode(val mode: BookshelfViewMode) : BookshelfSettingsAction
    data class SelectGridTitleDisplay(val display: BookshelfGridTitleDisplay) : BookshelfSettingsAction
    data class ToggleDirectReading(val enabled: Boolean) : BookshelfSettingsAction
    data class ToggleResumeReaderOnLaunch(val enabled: Boolean) : BookshelfSettingsAction
    data class ToggleSkeuomorphicCover(val enabled: Boolean) : BookshelfSettingsAction
    data class SetGridColumns(val columns: Int) : BookshelfSettingsAction
    data class ToggleShowProgressIndicator(val enabled: Boolean) : BookshelfSettingsAction
    data class ToggleShowImportOriginBadge(val enabled: Boolean) : BookshelfSettingsAction
    data class ToggleShowCategoryCount(val enabled: Boolean) : BookshelfSettingsAction
    data class ToggleRememberCategoryView(val enabled: Boolean) : BookshelfSettingsAction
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
    val customCategoryCount by viewModel.customCategoryCount.collectAsStateWithLifecycle()

    BookshelfSettingsContent(
        settings = settings,
        customCategoryCount = customCategoryCount,
        modifier = modifier,
        onAction = { action ->
            when (action) {
                BookshelfSettingsAction.NavigateBack -> onBack()
                BookshelfSettingsAction.NavigateToCategoryManagement -> onNavigateToCategoryManagement()
                BookshelfSettingsAction.NavigateToGroupAliasManagement -> onNavigateToGroupAliasManagement()
                is BookshelfSettingsAction.SelectViewMode -> viewModel.setViewMode(action.mode)
                is BookshelfSettingsAction.SelectGridTitleDisplay -> viewModel.setGridTitleDisplay(action.display)
                is BookshelfSettingsAction.ToggleDirectReading -> viewModel.setDirectReading(action.enabled)
                is BookshelfSettingsAction.ToggleResumeReaderOnLaunch -> viewModel.setResumeReaderOnLaunch(action.enabled)
                is BookshelfSettingsAction.ToggleSkeuomorphicCover -> viewModel.setSkeuomorphicCover(action.enabled)
                is BookshelfSettingsAction.SetGridColumns -> viewModel.setGridColumns(action.columns)
                is BookshelfSettingsAction.ToggleShowProgressIndicator -> viewModel.setShowProgressIndicator(action.enabled)
                is BookshelfSettingsAction.ToggleShowImportOriginBadge -> viewModel.setShowImportOriginBadge(action.enabled)
                is BookshelfSettingsAction.ToggleShowCategoryCount -> viewModel.setShowCategoryCount(action.enabled)
                is BookshelfSettingsAction.ToggleRememberCategoryView -> viewModel.setRememberCategoryView(action.enabled)
                BookshelfSettingsAction.ResetToDefaults -> viewModel.resetToDefaults()
            }
        },
    )
}

// endregion

// region 2. 主内容与分组布局

@Composable
fun BookshelfSettingsContent(
    settings: BookshelfSettings,
    onAction: (BookshelfSettingsAction) -> Unit,
    modifier: Modifier = Modifier,
    customCategoryCount: Int = 0,
) {
    var showResetDialog by remember { mutableStateOf(false) }
    val previewGridColumnsState = remember(settings.gridColumns) {
        mutableIntStateOf(settings.gridColumns)
    }
    val hasCustomPreferences = remember(settings) { settings.hasCustomPreferences() }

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
                                gridColumnsProvider = { previewGridColumnsState.intValue },
                                gridTitleDisplay = settings.gridTitleDisplay,
                                skeuomorphicCover = settings.skeuomorphicCover,
                                showProgressIndicator = settings.showProgressIndicator,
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

                        item(key = "showProgress") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.bookshelf_settings_show_progress_indicator),
                                subtitle = stringResource(R.string.bookshelf_settings_show_progress_indicator_desc),
                                icon = AperireIcons.QueryStats,
                                checked = settings.showProgressIndicator,
                                onCheckedChange = { onAction(BookshelfSettingsAction.ToggleShowProgressIndicator(it)) },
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

                        item(key = "rememberCategoryView") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.bookshelf_view_options_remember_per_category),
                                subtitle = stringResource(R.string.bookshelf_view_options_remember_per_category_desc),
                                icon = AperireIcons.Bookmarks,
                                checked = settings.rememberCategoryView,
                                onCheckedChange = { onAction(BookshelfSettingsAction.ToggleRememberCategoryView(it)) },
                            )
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
    val progressColor: Color,
    val progressTrackColor: Color,
    val badgeBg: Color,
    val badgeFg: Color,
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
            progressColor = colors.primary,
            progressTrackColor = colors.surfaceContainerHighest,
            badgeBg = colors.inverseSurface.copy(alpha = 0.82f),
            badgeFg = colors.inverseOnSurface,
        )
    }
}

@Composable
private fun BookshelfPreviewHero(
    viewMode: BookshelfViewMode,
    gridColumnsProvider: () -> Int,
    gridTitleDisplay: BookshelfGridTitleDisplay,
    skeuomorphicCover: Boolean,
    showProgressIndicator: Boolean,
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
                gridColumnsProvider = gridColumnsProvider,
                gridTitleDisplay = gridTitleDisplay,
                skeuomorphicCover = skeuomorphicCover,
                showProgressIndicator = showProgressIndicator,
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
    gridColumnsProvider: () -> Int,
    gridTitleDisplay: BookshelfGridTitleDisplay,
    skeuomorphicCover: Boolean,
    showProgressIndicator: Boolean,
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
    val progressAlphaState = animateFloatAsState(
        targetValue = if (showProgressIndicator) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "preview_progress_alpha",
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
        val progressAlpha = progressAlphaState.value.coerceIn(0f, 1f)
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
                            skeuomorphic = skeuomorphic,
                            progressAlpha = progressAlpha,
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
                        skeuomorphic = skeuomorphic,
                        progressAlpha = progressAlpha,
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
    skeuomorphic: Float,
    progressAlpha: Float,
    badgeAlpha: Float,
    layerAlpha: Float,
) {
    when (mode) {
        BookshelfViewMode.Grid -> drawGridPreview(
            palette = palette,
            columns = columns,
            titleLines = titleLines,
            skeuomorphic = skeuomorphic,
            progressAlpha = progressAlpha,
            badgeAlpha = badgeAlpha,
            layerAlpha = layerAlpha,
        )

        BookshelfViewMode.List -> drawListPreview(
            palette = palette,
            skeuomorphic = skeuomorphic,
            progressAlpha = progressAlpha,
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
    progressAlpha: Float,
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

            val ringAlpha = progressAlpha * textAlpha
            if (ringAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
                val ringLeft = bookLeft + bookWidthPx - insetX - ringSizePx
                val ringTop = cursorY + (subtitleRowHeightPx - ringSizePx) / 2f
                val strokePx = 1.5.dp.toPx()
                val arcInset = strokePx / 2f
                val arcSize = Size(ringSizePx - strokePx, ringSizePx - strokePx)
                val arcTopLeft = Offset(ringLeft + arcInset, ringTop + arcInset)
                drawArc(
                    color = palette.progressTrackColor.scaleAlpha(ringAlpha),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx),
                )
                val progress = PREVIEW_GRID_PROGRESS[index % PREVIEW_GRID_PROGRESS.size]
                drawArc(
                    color = palette.progressColor.scaleAlpha(ringAlpha),
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
        }
    }
}

private fun DrawScope.drawListPreview(
    palette: PreviewPalette,
    skeuomorphic: Float,
    progressAlpha: Float,
    badgeAlpha: Float,
    layerAlpha: Float,
) {
    val cardHeightPx = BookshelfSettingsDefaults.ListCardHeight.toPx()
    val cardGapPx = BookshelfSettingsDefaults.ListRowGap.toPx()
    val cardCornerPx = 12.dp.toPx()
    val innerPadPx = 6.dp.toPx()
    val coverGapPx = 10.dp.toPx()
    val totalHeightPx = cardHeightPx * PREVIEW_LIST_PROGRESS.size + cardGapPx * (PREVIEW_LIST_PROGRESS.size - 1)
    val startY = ((size.height - totalHeightPx) / 2f).coerceAtLeast(0f)

    val coverHeightPx = (cardHeightPx - innerPadPx * 2f).coerceAtLeast(1f)
    val coverWidthPx = coverHeightPx * BookshelfSettingsDefaults.CoverAspectRatio
    val textLeftPx = innerPadPx + coverWidthPx + coverGapPx
    val textWidthPx = (size.width - textLeftPx - innerPadPx - 4.dp.toPx()).coerceAtLeast(0f)
    val titleHeightPx = 6.dp.toPx()
    val authorHeightPx = 4.dp.toPx()
    val lineGapPx = 5.dp.toPx()
    val progressHeightPx = 3.5.dp.toPx()

    for (index in PREVIEW_LIST_PROGRESS.indices) {
        val cardTop = startY + index * (cardHeightPx + cardGapPx)
        drawRoundRect(
            color = palette.listCardColor.scaleAlpha(layerAlpha),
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
            badgeAlpha = badgeAlpha * layerAlpha,
            isCloudOrigin = index % 2 == 0,
            compactBadge = true,
            layerAlpha = layerAlpha,
        )

        val titleY = cardTop + innerPadPx + 4.dp.toPx()
        drawRoundRect(
            color = palette.titlePrimary.scaleAlpha(layerAlpha),
            topLeft = Offset(textLeftPx, titleY),
            size = Size(textWidthPx * PREVIEW_LIST_TITLE_FRACTIONS[index], titleHeightPx),
            cornerRadius = CornerRadius(titleHeightPx / 2f),
        )
        drawRoundRect(
            color = palette.authorColor.scaleAlpha(layerAlpha),
            topLeft = Offset(textLeftPx, titleY + titleHeightPx + lineGapPx),
            size = Size(textWidthPx * PREVIEW_LIST_AUTHOR_FRACTIONS[index], authorHeightPx),
            cornerRadius = CornerRadius(authorHeightPx / 2f),
        )

        val barAlpha = progressAlpha * layerAlpha
        if (barAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
            val barY = cardTop + cardHeightPx - innerPadPx - 4.dp.toPx() - progressHeightPx
            val trackCorner = CornerRadius(progressHeightPx / 2f)
            drawRoundRect(
                color = palette.progressTrackColor.scaleAlpha(barAlpha),
                topLeft = Offset(textLeftPx, barY),
                size = Size(textWidthPx, progressHeightPx),
                cornerRadius = trackCorner,
            )
            drawRoundRect(
                color = palette.progressColor.scaleAlpha(barAlpha),
                topLeft = Offset(textLeftPx, barY),
                size = Size(textWidthPx * PREVIEW_LIST_PROGRESS[index], progressHeightPx),
                cornerRadius = trackCorner,
            )
        }
    }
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

    if (badgeAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
        val badgeSizePx = (if (compactBadge) 11.dp else 14.dp).toPx()
        val badgeMarginPx = (if (compactBadge) 3.dp else 4.dp).toPx()
        val center = Offset(
            topLeft.x + faceWidth - badgeMarginPx - badgeSizePx / 2f,
            topLeft.y + faceHeight - badgeMarginPx - badgeSizePx / 2f,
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
            customCategoryCount = 3,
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
                skeuomorphicCover = false,
                showCategoryCount = true,
            ),
            customCategoryCount = 3,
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
