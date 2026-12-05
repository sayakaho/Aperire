package com.dollchestra.aperire.ui.reader.settings

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Swipe
import androidx.compose.material.icons.filled.SwipeVertical
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.ChapterTurnMode
import com.dollchestra.aperire.domain.reader.DEFAULT_CUSTOM_TAP_GRID_ACTIONS
import com.dollchestra.aperire.domain.reader.DampedPullSensitivity
import com.dollchestra.aperire.domain.reader.DoubleTapAction
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.reader.PageTurnAnimation
import com.dollchestra.aperire.domain.reader.PagedColumnMode
import com.dollchestra.aperire.domain.reader.PagedColumnTurnStep
import com.dollchestra.aperire.domain.reader.ReaderTapAction
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.TapZoneLayout
import com.dollchestra.aperire.domain.reader.WritingMode
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.DirectionalSwitchContent
import com.dollchestra.aperire.ui.designsystem.kit.DockScrollToTopController
import com.dollchestra.aperire.ui.designsystem.kit.DockScrollToTopEffect
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSliderItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.SwitchTransition
import com.dollchestra.aperire.ui.designsystem.kit.fadeDuringSliderPeek
import com.dollchestra.aperire.ui.designsystem.kit.settingsSections
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.CardShape
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlin.math.roundToInt

// region 1. 入口与配置契约

private object ControlsDefaults {
    val ScrollStepFractionRange = ReadingSettings.MIN_SCROLL_STEP_FRACTION..ReadingSettings.MAX_SCROLL_STEP_FRACTION
    const val ScrollStepFractionStep = 0.05f

    val AutoTurnIntervalRange =
        ReadingSettings.MIN_AUTO_TURN_INTERVAL_SECONDS.toFloat()..ReadingSettings.MAX_AUTO_TURN_INTERVAL_SECONDS.toFloat()
    const val AutoTurnIntervalStep = 1f

    val SensitivityRange = 0f..(DampedPullSensitivity.entries.size - 1).toFloat()
    const val SensitivityStep = 1f

    const val GridMinBound = 0.12f
    const val GridMaxBound = 0.88f
    const val GridMinGap = 0.15f
    const val GridMinCellWeight = 0.05f
    const val GridCenterCellIndex = 4
}

private val PageTurnAnimationOptions = listOf(
    PageTurnAnimation.Curl,
    PageTurnAnimation.Cover,
    PageTurnAnimation.Slide,
    PageTurnAnimation.Fade,
    PageTurnAnimation.None
)

private val CustomTapActionOptions = listOf(
    ReaderTapAction.NextPage,
    ReaderTapAction.PrevPage,
    ReaderTapAction.ToggleControls,
    ReaderTapAction.None,
    ReaderTapAction.ToggleBookmark,
    ReaderTapAction.ToggleTheme,
    ReaderTapAction.ToggleTts,
    ReaderTapAction.ToggleAutoTurn
)

@Composable
fun ReaderControlsSettings(
    modifier: Modifier = Modifier,
    viewModel: ReaderSettingsViewModel = viewModel(),
    isRtlReading: Boolean? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    listState: LazyListState = rememberLazyListState(),
    scrollToTopController: DockScrollToTopController? = null,
    onScrollRemainingPx: (Float) -> Unit = {},
) {
    val settingsState = viewModel.settings.collectAsState()

    ControlsSettingsContent(
        settingsProvider = { settingsState.value },
        onAction = viewModel::onControlsAction,
        isRtlReading = isRtlReading,
        contentPadding = contentPadding,
        modifier = modifier,
        listState = listState,
        scrollToTopController = scrollToTopController,
        onScrollRemainingPx = onScrollRemainingPx,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ControlsSettingsContent(
    settingsProvider: () -> ReadingSettings,
    onAction: (ControlsAction) -> Unit,
    modifier: Modifier = Modifier,
    isRtlReading: Boolean? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    listState: LazyListState = rememberLazyListState(),
    scrollToTopController: DockScrollToTopController? = null,
    onScrollRemainingPx: (Float) -> Unit = {},
) {
    DockScrollToTopEffect(
        controller = scrollToTopController,
        listState = listState,
        onRemainingDistancePx = onScrollRemainingPx,
    )

    val pageMode = rememberSetting(settingsProvider) { it.pageMode }
    val tapSidesToTurn = rememberSetting(settingsProvider) { it.tapSidesToTurn }
    val autoTurnEnabled = rememberSetting(settingsProvider) { it.autoTurnEnabled }
    val volumeKeyTurn = rememberSetting(settingsProvider) { it.volumeKeyTurn }
    var showCustomGridEditor by remember { mutableStateOf(false) }

    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.Top,
        modifier = modifier.fillMaxSize()
    ) {
        settingsSections {
            // --- 翻页方式与排版动效 ---
            section(
                keyPrefix = "page_mode",
                titleRes = R.string.reader_settings_page_mode
            ) {
                block(key = "motion_selector", contentType = "mode_selector") {
                    ButtonGroup(
                        items = PageMode.entries,
                        selectedItem = pageMode,
                        onItemSelected = { onAction(ControlsAction.SelectPageMode(it)) },
                        itemLabel = { mode ->
                            when (mode) {
                                PageMode.Paged -> stringResource(R.string.reader_settings_page_mode_paged)
                                PageMode.Scroll -> stringResource(R.string.reader_settings_page_mode_scroll)
                            }
                        },
                        itemIcon = { mode ->
                            when (mode) {
                                PageMode.Paged -> Icons.Default.Swipe
                                PageMode.Scroll -> Icons.Default.SwipeVertical
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                block(
                    key = "motion_content",
                    contentType = "mode_segmented_group",
                    fadeDuringSliderPeek = false,
                ) {
                    DirectionalSwitchContent(
                        targetState = pageMode,
                        orderedItems = PageMode.entries,
                        transition = SwitchTransition.SharedAxis(clip = false),
                        label = "page_mode_content",
                        modifier = Modifier.fillMaxWidth(),
                    ) { mode ->
                        when (mode) {
                            PageMode.Paged -> {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(AperireListSpacing.BlockGap),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    val pageTurnAnimation = rememberSetting(settingsProvider) { it.pageTurnAnimation }
                                    val writingMode = rememberSetting(settingsProvider) { it.writingMode }
                                    val isRtl = isRtlReading ?: (writingMode == WritingMode.VerticalRtl)
                                    PageTurnAnimationSelectorItem(
                                        selectedAnimation = pageTurnAnimation,
                                        isRtl = isRtl,
                                        onSelectAnimation = { onAction(ControlsAction.SelectPageTurnAnimation(it)) }
                                    )

                                    SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                                        item(key = "tapInstantTurn") {
                                            val tapInstantTurn = rememberSetting(settingsProvider) { it.tapInstantTurn }
                                            val isAnimAlreadyOff = pageTurnAnimation == PageTurnAnimation.None
                                            val isEnabled = tapSidesToTurn && !isAnimAlreadyOff
                                            SegmentedSwitchItem(
                                                title = stringResource(R.string.reader_settings_tap_instant_turn),
                                                subtitle = stringResource(
                                                    when {
                                                        !tapSidesToTurn -> R.string.reader_settings_tap_instant_turn_desc_tap_off
                                                        isAnimAlreadyOff -> R.string.reader_settings_tap_instant_turn_desc_no_anim
                                                        else -> R.string.reader_settings_tap_instant_turn_desc
                                                    }
                                                ),
                                                checked = tapInstantTurn,
                                                enabled = isEnabled,
                                                onCheckedChange = { onAction(ControlsAction.ToggleTapInstantTurn(it)) }
                                            )
                                        }

                                        item(key = "chapterTurnMode") {
                                            val chapterTurnMode = rememberSetting(settingsProvider) { it.chapterTurnMode }
                                            SegmentedDropdownItem(
                                                title = stringResource(R.string.reader_settings_chapter_turn_mode),
                                                subtitle = stringResource(
                                                    when (chapterTurnMode) {
                                                        ChapterTurnMode.DampedPull ->
                                                            R.string.reader_settings_chapter_turn_damped_pull_desc
                                                        ChapterTurnMode.Seamless ->
                                                            R.string.reader_settings_chapter_turn_seamless_desc
                                                    }
                                                ),
                                                selectedValue = chapterTurnMode,
                                                options = ChapterTurnMode.entries,
                                                onOptionSelected = { onAction(ControlsAction.SelectChapterTurnMode(it)) },
                                                labelProvider = { chapterMode ->
                                                    when (chapterMode) {
                                                        ChapterTurnMode.DampedPull ->
                                                            stringResource(R.string.reader_settings_chapter_turn_damped_pull)
                                                        ChapterTurnMode.Seamless ->
                                                            stringResource(R.string.reader_settings_chapter_turn_seamless)
                                                    }
                                                }
                                            )
                                        }

                                        item(key = "pagedColumnTurnStep") {
                                            val pagedColumnMode = rememberSetting(settingsProvider) { it.pagedColumnMode }
                                            val columnTurnStep = rememberSetting(settingsProvider) { it.pagedColumnTurnStep }
                                            val isColumnStepEnabled = writingMode != WritingMode.VerticalRtl &&
                                                pagedColumnMode != PagedColumnMode.Single
                                            val disabledSubtitle = when {
                                                writingMode == WritingMode.VerticalRtl ->
                                                    stringResource(R.string.reader_settings_column_turn_step_disabled_vertical)
                                                pagedColumnMode == PagedColumnMode.Single ->
                                                    stringResource(R.string.reader_settings_column_turn_step_disabled_single)
                                                else -> null
                                            }
                                            SegmentedDropdownItem(
                                                title = stringResource(R.string.reader_settings_column_turn_step),
                                                subtitle = disabledSubtitle,
                                                selectedValue = columnTurnStep,
                                                options = PagedColumnTurnStep.entries,
                                                enabled = isColumnStepEnabled,
                                                onOptionSelected = { onAction(ControlsAction.SelectPagedColumnTurnStep(it)) },
                                                labelProvider = { stepMode ->
                                                    when (stepMode) {
                                                        PagedColumnTurnStep.Spread ->
                                                            stringResource(R.string.reader_settings_column_turn_step_spread)
                                                        PagedColumnTurnStep.Column ->
                                                            stringResource(R.string.reader_settings_column_turn_step_column)
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            PageMode.Scroll -> {
                                SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                                    item(key = "scrollStepFraction") {
                                        val scrollStepFraction = rememberSetting(settingsProvider) { it.scrollStepFraction }
                                        SegmentedSliderItem(
                                            title = stringResource(R.string.reader_settings_scroll_step),
                                            valueBadgeText = stringResource(
                                                R.string.reader_settings_scroll_step_val,
                                                (scrollStepFraction * 100f).roundToInt()
                                            ),
                                            value = scrollStepFraction,
                                            onValueChange = { onAction(ControlsAction.SetScrollStepFraction(it)) },
                                            onValueChangeFinished = { onAction(ControlsAction.CommitControlsChanges) },
                                            valueRange = ControlsDefaults.ScrollStepFractionRange,
                                            step = ControlsDefaults.ScrollStepFractionStep,
                                            defaultValue = ReadingSettings.DEFAULT.scrollStepFraction,
                                            minLabel = stringResource(R.string.reader_settings_scroll_step_min),
                                            maxLabel = stringResource(R.string.reader_settings_scroll_step_max)
                                        )
                                    }

                                    item(key = "scrollGuideLine") {
                                        val scrollGuideLine = rememberSetting(settingsProvider) { it.scrollGuideLine }
                                        SegmentedSwitchItem(
                                            title = stringResource(R.string.reader_settings_scroll_guide_line),
                                            subtitle = stringResource(R.string.reader_settings_scroll_guide_line_desc),
                                            checked = scrollGuideLine,
                                            onCheckedChange = { onAction(ControlsAction.ToggleScrollGuideLine(it)) }
                                        )
                                    }

                                    item(key = "edgeFadeMask") {
                                        val edgeFadeMask = rememberSetting(settingsProvider) { it.edgeFadeMask }
                                        SegmentedSwitchItem(
                                            title = stringResource(R.string.reader_settings_edge_fade_mask),
                                            subtitle = stringResource(R.string.reader_settings_edge_fade_mask_desc),
                                            checked = edgeFadeMask,
                                            onCheckedChange = { onAction(ControlsAction.ToggleEdgeFadeMask(it)) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // --- 屏幕热区与点击映射 ---
            section(
                keyPrefix = "tap_zone",
                titleRes = R.string.reader_settings_section_page_turn
            ) {
                segmentedGroup(key = "master") {
                    item(key = "tapSidesToTurn") {
                        SegmentedSwitchItem(
                            title = stringResource(R.string.reader_settings_tap_sides_to_turn),
                            subtitle = stringResource(R.string.reader_settings_tap_sides_to_turn_desc),
                            checked = tapSidesToTurn,
                            onCheckedChange = { onAction(ControlsAction.ToggleTapSidesToTurn(it)) }
                        )
                    }
                }

                if (tapSidesToTurn) {
                    block(key = "gallery") {
                        val previewConfig = rememberSetting(settingsProvider) { it.toTapZonePreviewConfig() }
                        val isRtl = isRtlReading ?: (previewConfig.writingMode == WritingMode.VerticalRtl)
                        TapZoneCardGallery(
                            config = previewConfig,
                            isRtl = isRtl,
                            onSelectLayout = { onAction(ControlsAction.SelectTapZoneLayout(it)) },
                            onOpenCustomGridEditor = { showCustomGridEditor = true }
                        )
                    }

                    segmentedGroup(key = "switches") {
                        item(key = "swapTapZones") {
                            val tapZoneLayout = rememberSetting(settingsProvider) { it.tapZoneLayout }
                            val oneHandedMode = rememberSetting(settingsProvider) { it.oneHandedMode }
                            val swapTapZones = rememberSetting(settingsProvider) { it.swapTapZones }
                            val swapTitleRes = when (tapZoneLayout) {
                                TapZoneLayout.UpDown -> R.string.reader_settings_swap_tap_zones_up_down
                                TapZoneLayout.LeftRight, TapZoneLayout.EdgeOnly -> R.string.reader_settings_swap_tap_zones
                                TapZoneLayout.RightHandedL, TapZoneLayout.LeftHandedL, TapZoneLayout.Custom ->
                                    R.string.reader_settings_swap_tap_zones_generic
                            }
                            SegmentedSwitchItem(
                                title = stringResource(swapTitleRes),
                                subtitle = stringResource(
                                    if (oneHandedMode) {
                                        R.string.reader_settings_swap_tap_zones_disabled_one_handed
                                    } else {
                                        R.string.reader_settings_swap_tap_zones_desc
                                    }
                                ),
                                checked = swapTapZones,
                                enabled = !oneHandedMode,
                                onCheckedChange = { onAction(ControlsAction.ToggleSwapTapZones(it)) }
                            )
                        }

                        item(key = "oneHandedMode") {
                            val oneHandedMode = rememberSetting(settingsProvider) { it.oneHandedMode }
                            SegmentedSwitchItem(
                                title = stringResource(R.string.reader_settings_one_handed_mode),
                                subtitle = stringResource(R.string.reader_settings_one_handed_mode_desc),
                                checked = oneHandedMode,
                                onCheckedChange = { onAction(ControlsAction.ToggleOneHandedMode(it)) }
                            )
                        }
                    }
                }
            }

            // --- 手势交互与自动翻页 ---
            section(
                keyPrefix = "gestures",
                titleRes = R.string.reader_settings_section_gestures
            ) {
                segmentedGroup(key = "items") {
                    item(key = "autoTurn") {
                        SegmentedSwitchItem(
                            title = stringResource(R.string.reader_settings_auto_turn),
                            subtitle = stringResource(R.string.reader_settings_auto_turn_desc),
                            checked = autoTurnEnabled,
                            onCheckedChange = { onAction(ControlsAction.ToggleAutoTurnEnabled(it)) }
                        )
                    }

                    if (autoTurnEnabled) {
                        item(key = "autoTurnInterval") {
                            val autoTurnIntervalSeconds = rememberSetting(settingsProvider) { it.autoTurnIntervalSeconds }
                            SegmentedSliderItem(
                                title = stringResource(R.string.reader_settings_auto_turn_interval),
                                valueBadgeText = stringResource(
                                    R.string.reader_settings_auto_turn_interval_val,
                                    autoTurnIntervalSeconds
                                ),
                                value = autoTurnIntervalSeconds.toFloat(),
                                onValueChange = { onAction(ControlsAction.SetAutoTurnIntervalSeconds(it.toInt())) },
                                onValueChangeFinished = { onAction(ControlsAction.CommitControlsChanges) },
                                valueRange = ControlsDefaults.AutoTurnIntervalRange,
                                step = ControlsDefaults.AutoTurnIntervalStep,
                                defaultValue = ReadingSettings.DEFAULT.autoTurnIntervalSeconds.toFloat(),
                                minLabel = stringResource(R.string.reader_settings_auto_turn_interval_min),
                                maxLabel = stringResource(R.string.reader_settings_auto_turn_interval_max)
                            )
                        }
                    }

                    item(key = "doubleTapAction") {
                        val doubleTapAction = rememberSetting(settingsProvider) { it.doubleTapAction }
                        SegmentedDropdownItem(
                            title = stringResource(R.string.reader_settings_double_tap_action),
                            selectedValue = doubleTapAction,
                            options = DoubleTapAction.entries,
                            onOptionSelected = { onAction(ControlsAction.SelectDoubleTapAction(it)) },
                            labelProvider = { action ->
                                when (action) {
                                    DoubleTapAction.None -> stringResource(R.string.reader_settings_double_tap_none)
                                    DoubleTapAction.ToggleBookmark -> stringResource(R.string.reader_settings_double_tap_bookmark)
                                    DoubleTapAction.ToggleAutoTurn -> stringResource(R.string.reader_settings_double_tap_auto_turn)
                                    DoubleTapAction.ToggleTheme -> stringResource(R.string.reader_settings_double_tap_theme)
                                }
                            }
                        )
                    }
                }
            }

            // --- 硬件与常规控制 ---
            section(
                keyPrefix = "hardware",
                titleRes = R.string.reader_settings_section_general_controls
            ) {
                segmentedGroup(key = "items") {
                    item(key = "volumeTurn") {
                        SegmentedSwitchItem(
                            title = stringResource(R.string.reader_settings_volume_turn),
                            subtitle = stringResource(R.string.reader_settings_volume_turn_desc),
                            checked = volumeKeyTurn,
                            onCheckedChange = { onAction(ControlsAction.ToggleVolumeKeyTurn(it)) }
                        )
                    }

                    if (volumeKeyTurn) {
                        item(key = "reverseVolumeKeys") {
                            val reverseVolumeKeys = rememberSetting(settingsProvider) { it.reverseVolumeKeys }
                            SegmentedSwitchItem(
                                title = stringResource(R.string.reader_settings_reverse_volume_keys),
                                subtitle = stringResource(R.string.reader_settings_reverse_volume_keys_desc),
                                checked = reverseVolumeKeys,
                                onCheckedChange = { onAction(ControlsAction.ToggleReverseVolumeKeys(it)) }
                            )
                        }
                    }

                    item(key = "dampedPullSensitivity") {
                        val sensitivity = rememberSetting(settingsProvider) { it.dampedPullSensitivity }
                        val sensitivityOptions = DampedPullSensitivity.entries
                        SegmentedSliderItem(
                            title = stringResource(R.string.reader_settings_damped_pull_sensitivity),
                            valueBadgeText = when (sensitivity) {
                                DampedPullSensitivity.Low -> stringResource(R.string.reader_settings_damped_pull_low)
                                DampedPullSensitivity.Medium -> stringResource(R.string.reader_settings_damped_pull_medium)
                                DampedPullSensitivity.High -> stringResource(R.string.reader_settings_damped_pull_high)
                            },
                            value = sensitivity.ordinal.toFloat(),
                            onValueChange = {
                                onAction(ControlsAction.SelectDampedPullSensitivity(sensitivityOptions[it.toInt().coerceIn(0, sensitivityOptions.lastIndex)]))
                            },
                            onValueChangeFinished = { onAction(ControlsAction.CommitControlsChanges) },
                            valueRange = ControlsDefaults.SensitivityRange,
                            step = ControlsDefaults.SensitivityStep,
                            defaultValue = ReadingSettings.DEFAULT.dampedPullSensitivity.ordinal.toFloat(),
                            minLabel = stringResource(R.string.reader_settings_damped_pull_low),
                            maxLabel = stringResource(R.string.reader_settings_damped_pull_high)
                        )
                    }

                    item(key = "pullToSwitchBook") {
                        val pullToSwitchBook = rememberSetting(settingsProvider) { it.pullToSwitchBook }
                        SegmentedSwitchItem(
                            title = stringResource(R.string.reader_settings_pull_to_switch_book),
                            subtitle = stringResource(R.string.reader_settings_pull_to_switch_book_desc),
                            checked = pullToSwitchBook,
                            onCheckedChange = { onAction(ControlsAction.TogglePullToSwitchBook(it)) }
                        )
                    }

                    item(key = "haptic") {
                        val hapticFeedback = rememberSetting(settingsProvider) { it.hapticFeedback }
                        SegmentedSwitchItem(
                            title = stringResource(R.string.reader_settings_haptic),
                            subtitle = stringResource(R.string.reader_settings_haptic_desc),
                            checked = hapticFeedback,
                            onCheckedChange = { onAction(ControlsAction.ToggleHapticFeedback(it)) }
                        )
                    }

                    item(key = "boundaryHaptic") {
                        val boundaryHapticFeedback = rememberSetting(settingsProvider) { it.boundaryHapticFeedback }
                        SegmentedSwitchItem(
                            title = stringResource(R.string.reader_settings_boundary_haptic),
                            subtitle = stringResource(R.string.reader_settings_boundary_haptic_desc),
                            checked = boundaryHapticFeedback,
                            onCheckedChange = { onAction(ControlsAction.ToggleBoundaryHapticFeedback(it)) }
                        )
                    }

                    item(key = "keepScreenOn") {
                        val keepScreenOn = rememberSetting(settingsProvider) { it.keepScreenOn }
                        SegmentedSwitchItem(
                            title = stringResource(R.string.reader_settings_keep_screen_on),
                            subtitle = stringResource(R.string.reader_settings_keep_screen_on_desc),
                            checked = keepScreenOn,
                            onCheckedChange = { onAction(ControlsAction.ToggleKeepScreenOn(it)) }
                        )
                    }
                }
            }
        }
    }

    if (showCustomGridEditor) {
        val initialSettings = remember { settingsProvider() }
        CustomTapGridEditorSheet(
            initialSettings = initialSettings,
            onSave = { x1, x2, y1, y2, actions ->
                onAction(ControlsAction.SaveCustomTapGrid(x1, x2, y1, y2, actions))
                showCustomGridEditor = false
            },
            onDismiss = { showCustomGridEditor = false }
        )
    }
}

// endregion

// region 2. 翻页动画可视化选择器与屏幕热区卡片画廊

private val AnimationPreviewEasing = CubicBezierEasing(0.25f, 0.85f, 0.25f, 1.0f)

@Composable
private fun PageTurnAnimation.displayLabel(): String = when (this) {
    PageTurnAnimation.Curl -> stringResource(R.string.reader_settings_anim_curl)
    PageTurnAnimation.Cover -> stringResource(R.string.reader_settings_anim_cover)
    PageTurnAnimation.Slide -> stringResource(R.string.reader_settings_anim_slide)
    PageTurnAnimation.Fade -> stringResource(R.string.reader_settings_anim_fade)
    PageTurnAnimation.None -> stringResource(R.string.reader_settings_anim_none)
}

@Composable
private fun PageTurnAnimationSelectorItem(
    selectedAnimation: PageTurnAnimation,
    isRtl: Boolean,
    onSelectAnimation: (PageTurnAnimation) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fadeDuringSliderPeek()
            .fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PageTurnAnimationOptions.forEach { anim ->
            PageTurnAnimationCard(
                animation = anim,
                isSelected = anim == selectedAnimation,
                isRtl = isRtl,
                onClick = { onSelectAnimation(anim) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun PageTurnAnimationCard(
    animation: PageTurnAnimation,
    isSelected: Boolean,
    isRtl: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tileShape = RoundedCornerShape(12.dp)
    val borderColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    }
    val cardContainerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.24f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }
    val labelColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    val progress = if (isSelected) {
        val transition = rememberInfiniteTransition(label = "pageTurnPreview")
        val raw by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1900, easing = AnimationPreviewEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "pageTurnPreviewProgress",
        )
        // 前 62% 执行单向翻页演示，后 38% 保持静置呼吸停顿，视觉克制不躁动。
        (raw / 0.62f).coerceIn(0f, 1f)
    } else {
        0.44f
    }

    Surface(
        shape = tileShape,
        color = cardContainerColor,
        border = BorderStroke(if (isSelected) 1.8.dp else 1.dp, borderColor),
        modifier = modifier
            .clip(tileShape)
            .semantics {
                role = Role.RadioButton
                selected = isSelected
            }
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PageTurnPreviewCanvas(
                animation = animation,
                progress = progress,
                isSelected = isSelected,
                isRtl = isRtl,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(7.dp)),
            )

            Text(
                text = animation.displayLabel(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun PageTurnPreviewCanvas(
    animation: PageTurnAnimation,
    progress: Float,
    isSelected: Boolean,
    isRtl: Boolean,
    modifier: Modifier = Modifier,
) {
    val pageBg = MaterialTheme.colorScheme.surface
    val nextPageBg = MaterialTheme.colorScheme.surfaceContainerLow
    val backPaperColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val lineColor = if (isSelected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
    }
    val nextLineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.22f)
    val frameStroke = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val t = progress.coerceIn(0f, 1f)

        withTransform({
            if (isRtl) {
                scale(scaleX = -1f, scaleY = 1f, pivot = center)
            }
        }) {
            drawRect(color = nextPageBg)

            when (animation) {
                PageTurnAnimation.Curl -> {
                    drawMiniPageLines(offsetX = 0f, width = w, height = h, lineColor = nextLineColor, alpha = 1f, variant = 1)
                    val curlX = w * (1f - t * 0.92f)
                    val curlWidth = (w * 0.26f * kotlin.math.sin(t * Math.PI).toFloat()).coerceAtLeast(0f)

                    clipRect(left = 0f, top = 0f, right = curlX, bottom = h) {
                        drawRect(color = pageBg)
                        drawMiniPageLines(offsetX = 0f, width = w, height = h, lineColor = lineColor, alpha = 1f, variant = 0)
                    }

                    if (curlWidth > 1f) {
                        val foldTopX = (curlX + curlWidth * 0.28f).coerceAtMost(w)
                        val foldBottomX = (curlX - curlWidth * 0.22f).coerceAtLeast(0f)
                        val backOuterX = (foldBottomX - curlWidth).coerceAtLeast(0f)

                        val shadowPath = Path().apply {
                            moveTo(foldTopX, 0f)
                            lineTo((foldTopX + curlWidth * 0.65f).coerceAtMost(w), 0f)
                            lineTo((foldBottomX + curlWidth * 0.75f).coerceAtMost(w), h)
                            lineTo(foldBottomX, h)
                            close()
                        }
                        drawPath(
                            path = shadowPath,
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.16f), Color.Transparent),
                                startX = foldBottomX,
                                endX = (foldTopX + curlWidth * 0.75f).coerceAtMost(w),
                            ),
                        )

                        val backPath = Path().apply {
                            moveTo(foldTopX, 0f)
                            lineTo(foldBottomX, h)
                            lineTo(backOuterX, h)
                            lineTo((foldTopX - curlWidth * 0.65f).coerceAtLeast(0f), 0f)
                            close()
                        }
                        drawPath(
                            path = backPath,
                            brush = Brush.horizontalGradient(
                                colors = listOf(backPaperColor.copy(alpha = 0.85f), pageBg, backPaperColor),
                                startX = backOuterX,
                                endX = foldTopX,
                            ),
                        )
                    }
                }

                PageTurnAnimation.Cover -> {
                    drawMiniPageLines(offsetX = 0f, width = w, height = h, lineColor = nextLineColor, alpha = 1f, variant = 1)
                    val shiftX = -w * t
                    val rightEdge = w + shiftX
                    if (rightEdge > 0f) {
                        drawRect(
                            color = Color.Black.copy(alpha = 0.08f * (1f - t)),
                            topLeft = Offset(rightEdge, 0f),
                            size = Size(w - rightEdge, h),
                        )
                        clipRect(left = 0f, top = 0f, right = rightEdge, bottom = h) {
                            drawRect(color = pageBg, topLeft = Offset(shiftX, 0f), size = Size(w, h))
                            drawMiniPageLines(offsetX = shiftX, width = w, height = h, lineColor = lineColor, alpha = 1f, variant = 0)
                        }
                        val shadowW = 8.dp.toPx()
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.18f * (1f - t * 0.7f)), Color.Transparent),
                                startX = rightEdge,
                                endX = rightEdge + shadowW,
                            ),
                            topLeft = Offset(rightEdge, 0f),
                            size = Size(shadowW, h),
                        )
                    }
                }

                PageTurnAnimation.Slide -> {
                    val shiftX = -w * t
                    drawRect(color = pageBg, topLeft = Offset(shiftX, 0f), size = Size(w, h))
                    drawMiniPageLines(offsetX = shiftX, width = w, height = h, lineColor = lineColor, alpha = 1f, variant = 0)
                    drawRect(color = nextPageBg, topLeft = Offset(shiftX + w, 0f), size = Size(w, h))
                    drawMiniPageLines(offsetX = shiftX + w, width = w, height = h, lineColor = nextLineColor, alpha = 1f, variant = 1)
                    val seamX = shiftX + w
                    if (seamX in 0f..w) {
                        drawLine(
                            color = frameStroke,
                            start = Offset(seamX, 0f),
                            end = Offset(seamX, h),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }
                }

                PageTurnAnimation.Fade -> {
                    drawMiniPageLines(offsetX = 0f, width = w, height = h, lineColor = nextLineColor, alpha = 1f, variant = 1)
                    val topAlpha = (1f - t).coerceIn(0f, 1f)
                    if (topAlpha > 0.01f) {
                        drawRect(color = pageBg.copy(alpha = topAlpha))
                        drawMiniPageLines(offsetX = 0f, width = w, height = h, lineColor = lineColor, alpha = topAlpha, variant = 0)
                    }
                }

                PageTurnAnimation.None -> {
                    val showNext = t >= 0.5f
                    drawRect(color = if (showNext) nextPageBg else pageBg)
                    drawMiniPageLines(
                        offsetX = 0f,
                        width = w,
                        height = h,
                        lineColor = if (showNext) nextLineColor else lineColor,
                        alpha = 1f,
                        variant = if (showNext) 1 else 0,
                    )
                }
            }
        }

        drawRoundRect(
            color = frameStroke,
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx()),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.8.dp.toPx()),
        )
    }
}

private fun DrawScope.drawMiniPageLines(
    offsetX: Float,
    width: Float,
    height: Float,
    lineColor: Color,
    alpha: Float,
    variant: Int,
) {
    val padX = width * 0.16f
    val lineH = 2.4.dp.toPx()
    val radius = CornerRadius(lineH / 2f, lineH / 2f)
    val ratios = if (variant == 0) {
        floatArrayOf(0.56f, 0.86f, 0.78f, 0.64f)
    } else {
        floatArrayOf(0.72f, 0.62f, 0.88f, 0.50f)
    }
    val startY = height * 0.22f
    val stepY = height * 0.17f
    val maxLineW = (width - padX * 2f).coerceAtLeast(1f)
    val tint = lineColor.copy(alpha = lineColor.alpha * alpha)
    for (i in ratios.indices) {
        drawRoundRect(
            color = tint,
            topLeft = Offset(offsetX + padX, startY + i * stepY),
            size = Size(maxLineW * ratios[i], lineH),
            cornerRadius = radius,
        )
    }
}

private data class TapZonePreviewConfig(
    val tapZoneLayout: TapZoneLayout,
    val writingMode: WritingMode,
    val oneHandedMode: Boolean,
    val swapTapZones: Boolean,
    val customTapGridX1: Float,
    val customTapGridX2: Float,
    val customTapGridY1: Float,
    val customTapGridY2: Float,
    val customTapGridActions: List<ReaderTapAction>
)

private fun ReadingSettings.toTapZonePreviewConfig() = TapZonePreviewConfig(
    tapZoneLayout = tapZoneLayout,
    writingMode = writingMode,
    oneHandedMode = oneHandedMode,
    swapTapZones = swapTapZones,
    customTapGridX1 = customTapGridX1,
    customTapGridX2 = customTapGridX2,
    customTapGridY1 = customTapGridY1,
    customTapGridY2 = customTapGridY2,
    customTapGridActions = customTapGridActions
)

@Composable
private fun TapZoneCardGallery(
    config: TapZonePreviewConfig,
    isRtl: Boolean,
    onSelectLayout: (TapZoneLayout) -> Unit,
    onOpenCustomGridEditor: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(
            items = TapZoneLayout.entries,
            key = { it.name }
        ) { layout ->
            TapZonePhoneCard(
                layout = layout,
                config = config,
                isRtl = isRtl,
                isSelected = config.tapZoneLayout == layout,
                onClick = {
                    if (config.tapZoneLayout == layout && layout == TapZoneLayout.Custom) {
                        onOpenCustomGridEditor()
                    } else {
                        onSelectLayout(layout)
                    }
                },
                onEditClick = if (layout == TapZoneLayout.Custom) onOpenCustomGridEditor else null
            )
        }
    }
}

@Composable
private fun TapZonePhoneCard(
    layout: TapZoneLayout,
    config: TapZonePreviewConfig,
    isRtl: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onEditClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val borderColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    }
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.14f)
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }

    Surface(
        shape = CardShape,
        color = containerColor,
        border = BorderStroke(if (isSelected) 2.dp else 1.dp, borderColor),
        modifier = modifier
            .width(116.dp)
            .height(186.dp)
            .clip(CardShape)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(22.dp)
                        .height(3.dp)
                        .background(
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                            CircleShape
                        )
                )

                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .size(14.dp)
                            .align(Alignment.CenterEnd)
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val baseLeft = if (isRtl) ReaderTapAction.NextPage else ReaderTapAction.PrevPage
                val baseRight = if (isRtl) ReaderTapAction.PrevPage else ReaderTapAction.NextPage
                val leftAction = resolveEffectiveAction(baseLeft, config.oneHandedMode, config.swapTapZones)
                val rightAction = resolveEffectiveAction(baseRight, config.oneHandedMode, config.swapTapZones)
                val prevAction = resolveEffectiveAction(ReaderTapAction.PrevPage, config.oneHandedMode, config.swapTapZones)
                val nextAction = resolveEffectiveAction(ReaderTapAction.NextPage, config.oneHandedMode, config.swapTapZones)
                val menuAction = ReaderTapAction.ToggleControls

                when (layout) {
                    TapZoneLayout.LeftRight -> {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            TapZoneCell(
                                action = leftAction,
                                label = leftAction.displayLabel(),
                                icon = leftAction.displayIcon(isRtl = isRtl),
                                modifier = Modifier.weight(0.30f)
                            )
                            TapZoneCell(
                                action = menuAction,
                                label = menuAction.displayLabel(),
                                icon = menuAction.displayIcon(),
                                modifier = Modifier.weight(0.40f)
                            )
                            TapZoneCell(
                                action = rightAction,
                                label = rightAction.displayLabel(),
                                icon = rightAction.displayIcon(isRtl = isRtl),
                                modifier = Modifier.weight(0.30f)
                            )
                        }
                    }

                    TapZoneLayout.UpDown -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(4.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            TapZoneCell(
                                action = prevAction,
                                label = prevAction.displayLabel(),
                                icon = prevAction.displayIcon(isVerticalLayout = true),
                                modifier = Modifier.weight(0.30f)
                            )
                            TapZoneCell(
                                action = menuAction,
                                label = menuAction.displayLabel(),
                                icon = menuAction.displayIcon(isVerticalLayout = true),
                                modifier = Modifier.weight(0.40f)
                            )
                            TapZoneCell(
                                action = nextAction,
                                label = nextAction.displayLabel(),
                                icon = nextAction.displayIcon(isVerticalLayout = true),
                                modifier = Modifier.weight(0.30f)
                            )
                        }
                    }

                    TapZoneLayout.EdgeOnly -> {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            TapZoneCell(
                                action = leftAction,
                                label = leftAction.displayLabel(),
                                icon = leftAction.displayIcon(isRtl = isRtl),
                                showLabel = false,
                                modifier = Modifier.weight(0.15f)
                            )
                            TapZoneCell(
                                action = menuAction,
                                label = menuAction.displayLabel(),
                                icon = menuAction.displayIcon(),
                                modifier = Modifier.weight(0.70f)
                            )
                            TapZoneCell(
                                action = rightAction,
                                label = rightAction.displayLabel(),
                                icon = rightAction.displayIcon(isRtl = isRtl),
                                showLabel = false,
                                modifier = Modifier.weight(0.15f)
                            )
                        }
                    }

                    TapZoneLayout.RightHandedL -> LShapeTapZonePreview(
                        isRightHanded = true,
                        prevAction = prevAction,
                        nextAction = nextAction,
                        menuAction = menuAction
                    )

                    TapZoneLayout.LeftHandedL -> LShapeTapZonePreview(
                        isRightHanded = false,
                        prevAction = prevAction,
                        nextAction = nextAction,
                        menuAction = menuAction
                    )

                    TapZoneLayout.Custom -> CustomTapGridCells(
                        x1 = config.customTapGridX1,
                        x2 = config.customTapGridX2,
                        y1 = config.customTapGridY1,
                        y2 = config.customTapGridY2,
                        actions = config.customTapGridActions,
                        oneHandedMode = config.oneHandedMode,
                        swapTapZones = config.swapTapZones,
                        resolveEffective = true,
                        showLabels = false,
                        isLarge = false
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            val titleText = when (layout) {
                TapZoneLayout.LeftRight -> stringResource(R.string.reader_settings_tap_zone_left_right)
                TapZoneLayout.UpDown -> stringResource(R.string.reader_settings_tap_zone_up_down)
                TapZoneLayout.EdgeOnly -> stringResource(R.string.reader_settings_tap_zone_edge)
                TapZoneLayout.RightHandedL -> stringResource(R.string.reader_settings_tap_zone_right_l)
                TapZoneLayout.LeftHandedL -> stringResource(R.string.reader_settings_tap_zone_left_l)
                TapZoneLayout.Custom -> stringResource(R.string.reader_settings_tap_zone_custom)
            }

            if (layout == TapZoneLayout.Custom && isSelected && onEditClick != null) {
                Surface(
                    shape = PillShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .height(20.dp)
                        .clip(PillShape)
                        .clickable(onClick = onEditClick)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.padding(horizontal = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(10.dp)
                        )
                        Text(
                            text = stringResource(R.string.reader_settings_tap_zone_edit_grid),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            } else {
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun LShapeTapZonePreview(
    isRightHanded: Boolean,
    prevAction: ReaderTapAction,
    nextAction: ReaderTapAction,
    menuAction: ReaderTapAction
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(2f),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            val renderSideBar: @Composable () -> Unit = {
                TapZoneCell(
                    action = nextAction,
                    label = nextAction.displayLabel(),
                    icon = nextAction.displayIcon(),
                    showLabel = false,
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(1f)
                )
            }
            val renderPrimaryPane: @Composable () -> Unit = {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(2f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    TapZoneCell(
                        action = prevAction,
                        label = prevAction.displayLabel(),
                        icon = prevAction.displayIcon(),
                        showLabel = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        val firstCell = if (isRightHanded) prevAction else menuAction
                        val secondCell = if (isRightHanded) menuAction else prevAction
                        TapZoneCell(
                            action = firstCell,
                            label = firstCell.displayLabel(),
                            icon = firstCell.displayIcon(),
                            showLabel = false,
                            modifier = Modifier.weight(1f)
                        )
                        TapZoneCell(
                            action = secondCell,
                            label = secondCell.displayLabel(),
                            icon = secondCell.displayIcon(),
                            showLabel = false,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (isRightHanded) {
                renderPrimaryPane()
                renderSideBar()
            } else {
                renderSideBar()
                renderPrimaryPane()
            }
        }
        TapZoneCell(
            action = nextAction,
            label = nextAction.displayLabel(),
            icon = nextAction.displayIcon(),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )
    }
}

@Composable
private fun CustomTapGridCells(
    x1: Float,
    x2: Float,
    y1: Float,
    y2: Float,
    actions: List<ReaderTapAction>,
    oneHandedMode: Boolean = false,
    swapTapZones: Boolean = false,
    resolveEffective: Boolean = false,
    showLabels: Boolean = true,
    isLarge: Boolean = false,
    selectedIndex: Int? = null,
    onCellClick: ((Int) -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        for (row in 0..2) {
            val rowWeight = when (row) {
                0 -> y1
                1 -> y2 - y1
                else -> 1f - y2
            }.coerceAtLeast(ControlsDefaults.GridMinCellWeight)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(rowWeight),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                for (col in 0..2) {
                    val colWeight = when (col) {
                        0 -> x1
                        1 -> x2 - x1
                        else -> 1f - x2
                    }.coerceAtLeast(ControlsDefaults.GridMinCellWeight)

                    val index = row * 3 + col
                    val rawAction = actions.getOrElse(index) { ReaderTapAction.ToggleControls }
                    val displayAction = if (resolveEffective) {
                        resolveEffectiveAction(rawAction, oneHandedMode, swapTapZones)
                    } else {
                        rawAction
                    }

                    TapZoneCell(
                        action = displayAction,
                        label = displayAction.displayLabel(),
                        icon = displayAction.displayIcon(),
                        showLabel = showLabels,
                        isLarge = isLarge,
                        isSelected = selectedIndex == index,
                        onClick = onCellClick?.let { callback -> { callback(index) } },
                        modifier = Modifier.weight(colWeight)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomTapGridEditorSheet(
    initialSettings: ReadingSettings,
    onSave: (x1: Float, x2: Float, y1: Float, y2: Float, actions: List<ReaderTapAction>) -> Unit,
    onDismiss: () -> Unit
) {
    var x1 by remember { mutableFloatStateOf(initialSettings.customTapGridX1) }
    var x2 by remember { mutableFloatStateOf(initialSettings.customTapGridX2) }
    var y1 by remember { mutableFloatStateOf(initialSettings.customTapGridY1) }
    var y2 by remember { mutableFloatStateOf(initialSettings.customTapGridY2) }
    var actions by remember { mutableStateOf(initialSettings.customTapGridActions) }
    var selectedIndex by remember { mutableIntStateOf(ControlsDefaults.GridCenterCellIndex) }

    val haptic = LocalHapticFeedback.current

    AperireModalBottomSheet(
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.reader_settings_tap_zone_custom),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )

                TextButton(
                    onClick = {
                        x1 = ReadingSettings.DEFAULT.customTapGridX1
                        x2 = ReadingSettings.DEFAULT.customTapGridX2
                        y1 = ReadingSettings.DEFAULT.customTapGridY1
                        y2 = ReadingSettings.DEFAULT.customTapGridY2
                        actions = DEFAULT_CUSTOM_TAP_GRID_ACTIONS
                        selectedIndex = ControlsDefaults.GridCenterCellIndex
                    },
                    shape = PillShape
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.reader_settings_tap_zone_reset_grid),
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.reader_settings_tap_zone_edit_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .width(204.dp)
                        .height(272.dp)
                ) {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val widthPx = constraints.maxWidth.toFloat()
                        val heightPx = constraints.maxHeight.toFloat()

                        CustomTapGridCells(
                            x1 = x1,
                            x2 = x2,
                            y1 = y1,
                            y2 = y2,
                            actions = actions,
                            isLarge = true,
                            selectedIndex = selectedIndex,
                            onCellClick = { index ->
                                selectedIndex = index
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        )

                        val updateBound: (Float, Float, Float, Float, Float, (Float) -> Unit) -> Unit =
                            { current, deltaPx, dimPx, minBound, maxBound, apply ->
                                val next = ((current * dimPx + deltaPx) / dimPx).coerceIn(minBound, maxBound)
                                if (next != current) {
                                    apply(next)
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }

                        GridDividerHandle(
                            isVertical = true,
                            fraction = x1,
                            dimensionPx = widthPx,
                            onDrag = { deltaX ->
                                val maxBound = (x2 - ControlsDefaults.GridMinGap).coerceAtLeast(ControlsDefaults.GridMinBound)
                                updateBound(x1, deltaX, widthPx, ControlsDefaults.GridMinBound, maxBound) { x1 = it }
                            }
                        )

                        GridDividerHandle(
                            isVertical = true,
                            fraction = x2,
                            dimensionPx = widthPx,
                            onDrag = { deltaX ->
                                val minBound = (x1 + ControlsDefaults.GridMinGap).coerceAtMost(ControlsDefaults.GridMaxBound)
                                updateBound(x2, deltaX, widthPx, minBound, ControlsDefaults.GridMaxBound) { x2 = it }
                            }
                        )

                        GridDividerHandle(
                            isVertical = false,
                            fraction = y1,
                            dimensionPx = heightPx,
                            onDrag = { deltaY ->
                                val maxBound = (y2 - ControlsDefaults.GridMinGap).coerceAtLeast(ControlsDefaults.GridMinBound)
                                updateBound(y1, deltaY, heightPx, ControlsDefaults.GridMinBound, maxBound) { y1 = it }
                            }
                        )

                        GridDividerHandle(
                            isVertical = false,
                            fraction = y2,
                            dimensionPx = heightPx,
                            onDrag = { deltaY ->
                                val minBound = (y1 + ControlsDefaults.GridMinGap).coerceAtMost(ControlsDefaults.GridMaxBound)
                                updateBound(y2, deltaY, heightPx, minBound, ControlsDefaults.GridMaxBound) { y2 = it }
                            }
                        )
                    }
                }

                val currentSelectedAction = actions.getOrElse(selectedIndex) { ReaderTapAction.ToggleControls }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CustomTapActionOptions.forEach { option ->
                        val isOptionSelected = option == currentSelectedAction
                        Surface(
                            shape = PillShape,
                            color = if (isOptionSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            border = if (isOptionSelected) {
                                BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                            } else {
                                null
                            },
                            modifier = Modifier
                                .clip(PillShape)
                                .clickable {
                                    actions = actions.toMutableList().also { list ->
                                        if (selectedIndex in list.indices) {
                                            list[selectedIndex] = option
                                        }
                                    }
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = option.displayIcon(),
                                    contentDescription = null,
                                    tint = if (isOptionSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = option.displayLabel(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isOptionSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isOptionSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                if (initialSettings.oneHandedMode || initialSettings.swapTapZones) {
                    Text(
                        text = stringResource(R.string.reader_settings_tap_zone_custom_override_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = { onSave(x1, x2, y1, y2, actions) },
                shape = PillShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
            ) {
                Text(
                    text = stringResource(R.string.reader_settings_tap_zone_save),
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

// endregion

// region 3. 热区单元格、手柄与工具函数

@Composable
private fun TapZoneCell(
    action: ReaderTapAction,
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true,
    isLarge: Boolean = false,
    isSelected: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val containerColor = when (action) {
        ReaderTapAction.NextPage -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
        ReaderTapAction.PrevPage -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
        ReaderTapAction.ToggleControls -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f)
        ReaderTapAction.None -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.72f)
        ReaderTapAction.ToggleBookmark,
        ReaderTapAction.ToggleTheme,
        ReaderTapAction.ToggleTts,
        ReaderTapAction.ToggleAutoTurn -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f)
    }
    val contentColor = when (action) {
        ReaderTapAction.NextPage -> MaterialTheme.colorScheme.onPrimaryContainer
        ReaderTapAction.PrevPage -> MaterialTheme.colorScheme.onSecondaryContainer
        ReaderTapAction.ToggleControls -> MaterialTheme.colorScheme.onSurfaceVariant
        ReaderTapAction.None -> MaterialTheme.colorScheme.outline
        ReaderTapAction.ToggleBookmark,
        ReaderTapAction.ToggleTheme,
        ReaderTapAction.ToggleTts,
        ReaderTapAction.ToggleAutoTurn -> MaterialTheme.colorScheme.onTertiaryContainer
    }
    val borderColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        when (action) {
            ReaderTapAction.NextPage -> MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
            ReaderTapAction.PrevPage -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)
            ReaderTapAction.ToggleControls -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            ReaderTapAction.None -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
            ReaderTapAction.ToggleBookmark,
            ReaderTapAction.ToggleTheme,
            ReaderTapAction.ToggleTts,
            ReaderTapAction.ToggleAutoTurn -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
        }
    }

    val shape = if (isLarge) RoundedCornerShape(8.dp) else RoundedCornerShape(6.dp)
    val borderWidth = when {
        isSelected -> 2.dp
        isLarge -> 1.dp
        else -> 0.5.dp
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .clip(shape)
            .background(containerColor)
            .border(borderWidth, borderColor, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(if (isLarge) 2.dp else 1.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(if (isLarge) 16.dp else if (showLabel) 12.dp else 10.dp)
            )
            if (showLabel) {
                Spacer(modifier = Modifier.height(if (isLarge) 2.dp else 1.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = if (isLarge) 9.sp else 8.5.sp),
                    fontWeight = FontWeight.Bold,
                    color = contentColor,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip
                )
            }
        }
    }
}

@Composable
private fun GridDividerHandle(
    isVertical: Boolean,
    fraction: Float,
    dimensionPx: Float,
    onDrag: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val touchSlopHalfDp = 20.dp
    val touchSlopHalfPx = with(density) { touchSlopHalfDp.toPx() }
    val currentOnDrag by rememberUpdatedState(onDrag)

    Box(
        modifier = modifier
            .then(if (isVertical) Modifier.fillMaxHeight().width(touchSlopHalfDp * 2) else Modifier.fillMaxWidth().height(touchSlopHalfDp * 2))
            .offset {
                val offsetPx = ((fraction * dimensionPx) - touchSlopHalfPx).roundToInt()
                if (isVertical) IntOffset(offsetPx, 0) else IntOffset(0, offsetPx)
            }
            .pointerInput(isVertical) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    currentOnDrag(if (isVertical) dragAmount.x else dragAmount.y)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .then(if (isVertical) Modifier.fillMaxHeight().width(2.dp) else Modifier.fillMaxWidth().height(2.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f))
        )
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            shadowElevation = 3.dp,
            modifier = Modifier.size(20.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.DragHandle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}

private fun resolveEffectiveAction(
    action: ReaderTapAction,
    oneHandedMode: Boolean,
    swapTapZones: Boolean
): ReaderTapAction = when {
    !action.isTurnAction -> action
    oneHandedMode -> ReaderTapAction.NextPage
    swapTapZones -> if (action == ReaderTapAction.PrevPage) ReaderTapAction.NextPage else ReaderTapAction.PrevPage
    else -> action
}

@Composable
private fun ReaderTapAction.displayLabel(): String = when (this) {
    ReaderTapAction.None -> stringResource(R.string.reader_settings_tap_zone_none)
    ReaderTapAction.NextPage -> stringResource(R.string.reader_settings_tap_zone_next)
    ReaderTapAction.PrevPage -> stringResource(R.string.reader_settings_tap_zone_prev)
    ReaderTapAction.ToggleControls -> stringResource(R.string.reader_settings_tap_zone_menu)
    ReaderTapAction.ToggleBookmark -> stringResource(R.string.reader_settings_tap_zone_bookmark)
    ReaderTapAction.ToggleTheme -> stringResource(R.string.reader_settings_tap_zone_theme)
    ReaderTapAction.ToggleTts -> stringResource(R.string.reader_settings_tap_zone_tts)
    ReaderTapAction.ToggleAutoTurn -> stringResource(R.string.reader_settings_tap_zone_auto_turn)
}

private fun ReaderTapAction.displayIcon(
    isVerticalLayout: Boolean = false,
    isRtl: Boolean = false
): ImageVector = when (this) {
    ReaderTapAction.None -> Icons.Default.Block
    ReaderTapAction.NextPage -> when {
        isVerticalLayout -> Icons.Default.ArrowDownward
        isRtl -> Icons.AutoMirrored.Filled.ArrowBack
        else -> Icons.AutoMirrored.Filled.ArrowForward
    }
    ReaderTapAction.PrevPage -> when {
        isVerticalLayout -> Icons.Default.ArrowUpward
        isRtl -> Icons.AutoMirrored.Filled.ArrowForward
        else -> Icons.AutoMirrored.Filled.ArrowBack
    }
    ReaderTapAction.ToggleControls -> Icons.Default.Menu
    ReaderTapAction.ToggleBookmark -> Icons.Default.Bookmark
    ReaderTapAction.ToggleTheme -> Icons.Default.Contrast
    ReaderTapAction.ToggleTts -> Icons.Default.RecordVoiceOver
    ReaderTapAction.ToggleAutoTurn -> Icons.Default.PlayArrow
}

@Preview(name = "Controls Settings Content Preview", showBackground = true)
@Composable
private fun ControlsSettingsContentPreview() {
    AperireTheme {
        ControlsSettingsContent(
            settingsProvider = { ReadingSettings() },
            onAction = {}
        )
    }
}

// endregion
