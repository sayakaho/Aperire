package com.dollchestra.aperire.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Swipe
import androidx.compose.material.icons.filled.SwipeVertical
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.model.settings.DoubleTapAction
import com.dollchestra.aperire.domain.model.settings.PageMode
import com.dollchestra.aperire.domain.model.settings.PageTurnAnimation
import com.dollchestra.aperire.domain.model.settings.DampedPullSensitivity
import com.dollchestra.aperire.domain.model.settings.ReadingSettings
import com.dollchestra.aperire.domain.model.settings.TapZoneLayout
import com.dollchestra.aperire.domain.model.settings.DEFAULT_CUSTOM_TAP_GRID_ACTIONS
import com.dollchestra.aperire.domain.model.settings.ReaderTapAction
import com.dollchestra.aperire.ui.components.ButtonGroup
import com.dollchestra.aperire.ui.components.ButtonGroupItem
import com.dollchestra.aperire.ui.components.SectionHeader
import com.dollchestra.aperire.ui.components.SegmentedDropdownItem
import com.dollchestra.aperire.ui.components.SegmentedGroup
import com.dollchestra.aperire.ui.components.SegmentedSliderItem
import com.dollchestra.aperire.ui.components.SegmentedSwitchItem
import androidx.compose.ui.tooling.preview.Preview
import com.dollchestra.aperire.ui.theme.AperireTheme
import kotlin.math.roundToInt

sealed interface ControlsAction {
    data class SelectPageMode(val mode: PageMode) : ControlsAction
    data class SelectDampedPullSensitivity(val sensitivity: DampedPullSensitivity) : ControlsAction
    data class SelectPageTurnAnimation(val animation: PageTurnAnimation) : ControlsAction
    data class SetScrollOverlapDp(val overlapDp: Float) : ControlsAction
    data class ToggleEdgeFadeMask(val enabled: Boolean) : ControlsAction
    data class ToggleHideScrollBar(val hide: Boolean) : ControlsAction
    data class ToggleTapSidesToTurn(val enabled: Boolean) : ControlsAction
    data class ToggleSwapTapZones(val enabled: Boolean) : ControlsAction
    data class ToggleOneHandedMode(val enabled: Boolean) : ControlsAction
    data class SelectTapZoneLayout(val layout: TapZoneLayout) : ControlsAction
    data class SetCustomTapGridLines(val x1: Float, val x2: Float, val y1: Float, val y2: Float) : ControlsAction
    data class SetCustomTapGridCellAction(val index: Int, val action: ReaderTapAction) : ControlsAction
    data object ResetCustomTapGrid : ControlsAction
    data class ToggleAutoTurnEnabled(val enabled: Boolean) : ControlsAction
    data class SetAutoTurnIntervalSeconds(val seconds: Int) : ControlsAction
    data class SelectDoubleTapAction(val action: DoubleTapAction) : ControlsAction
    data class ToggleVolumeKeyTurn(val enabled: Boolean) : ControlsAction
    data class ToggleReverseVolumeKeys(val enabled: Boolean) : ControlsAction
    data class ToggleHapticFeedback(val enabled: Boolean) : ControlsAction
    data class ToggleBoundaryHapticFeedback(val enabled: Boolean) : ControlsAction
    data class ToggleKeepScreenOn(val enabled: Boolean) : ControlsAction
}

/**
 * 翻页与操作设置分区。
 */
@Composable
internal fun ControlsSettingsSection(
    viewModel: ReaderSettingsViewModel = viewModel(),
    modifier: Modifier = Modifier
) {
    val settings by viewModel.settings.collectAsState()

    ControlsSettingsContent(
        settings = settings,
        onAction = { action ->
            when (action) {
                is ControlsAction.SelectPageMode -> viewModel.setPageMode(action.mode)
                is ControlsAction.SelectDampedPullSensitivity -> viewModel.setDampedPullSensitivity(action.sensitivity)
                is ControlsAction.SelectPageTurnAnimation -> viewModel.setPageTurnAnimation(action.animation)
                is ControlsAction.SetScrollOverlapDp -> viewModel.setScrollOverlapDp(action.overlapDp)
                is ControlsAction.ToggleEdgeFadeMask -> viewModel.setEdgeFadeMask(action.enabled)
                is ControlsAction.ToggleHideScrollBar -> viewModel.setHideScrollBar(action.hide)
                is ControlsAction.ToggleTapSidesToTurn -> viewModel.setTapSidesToTurn(action.enabled)
                is ControlsAction.ToggleSwapTapZones -> viewModel.setSwapTapZones(action.enabled)
                is ControlsAction.ToggleOneHandedMode -> viewModel.setOneHandedMode(action.enabled)
                is ControlsAction.SelectTapZoneLayout -> viewModel.setTapZoneLayout(action.layout)
                is ControlsAction.SetCustomTapGridLines -> viewModel.setCustomTapGridLines(action.x1, action.x2, action.y1, action.y2)
                is ControlsAction.SetCustomTapGridCellAction -> viewModel.setCustomTapGridCellAction(action.index, action.action)
                ControlsAction.ResetCustomTapGrid -> viewModel.resetCustomTapGrid()
                is ControlsAction.ToggleAutoTurnEnabled -> viewModel.setAutoTurnEnabled(action.enabled)
                is ControlsAction.SetAutoTurnIntervalSeconds -> viewModel.setAutoTurnIntervalSeconds(action.seconds)
                is ControlsAction.SelectDoubleTapAction -> viewModel.setDoubleTapAction(action.action)
                is ControlsAction.ToggleVolumeKeyTurn -> viewModel.setVolumeKeyTurn(action.enabled)
                is ControlsAction.ToggleReverseVolumeKeys -> viewModel.setReverseVolumeKeys(action.enabled)
                is ControlsAction.ToggleHapticFeedback -> viewModel.setHapticFeedback(action.enabled)
                is ControlsAction.ToggleBoundaryHapticFeedback -> viewModel.setBoundaryHapticFeedback(action.enabled)
                is ControlsAction.ToggleKeepScreenOn -> viewModel.setKeepScreenOn(action.enabled)
            }
        },
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ControlsSettingsContent(
    settings: ReadingSettings,
    onAction: (ControlsAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val defaultSettings = remember { ReadingSettings() }
    var showCustomGridEditor by remember { mutableStateOf(false) }

    if (showCustomGridEditor) {
        CustomTapGridEditorDialog(
            settings = settings,
            onSave = { x1, x2, y1, y2, actions ->
                onAction(ControlsAction.SetCustomTapGridLines(x1, x2, y1, y2))
                actions.forEachIndexed { index, action ->
                    if (index < settings.customTapGridActions.size && settings.customTapGridActions[index] != action) {
                        onAction(ControlsAction.SetCustomTapGridCellAction(index, action))
                    }
                }
                showCustomGridEditor = false
            },
            onReset = { onAction(ControlsAction.ResetCustomTapGrid) },
            onDismiss = { showCustomGridEditor = false }
        )
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxSize()
    ) {
        // -------------------------------------------------------------
        // A. 翻页模式选择 (带 Icon 的 ButtonGroup)
        // -------------------------------------------------------------
        item {
            SectionHeader(title = stringResource(R.string.reader_settings_page_mode))
            val modeItems = listOf(
                ButtonGroupItem(
                    label = stringResource(R.string.reader_settings_page_mode_horizontal),
                    icon = Icons.Default.Swipe
                ),
                ButtonGroupItem(
                    label = stringResource(R.string.reader_settings_page_mode_vertical),
                    icon = Icons.Default.SwipeVertical
                )
            )
            val selectedIndex = if (settings.pageMode == PageMode.Horizontal) 0 else 1
            ButtonGroup(
                items = modeItems,
                selectedIndex = selectedIndex,
                onSelectIndex = { index ->
                    onAction(ControlsAction.SelectPageMode(if (index == 0) PageMode.Horizontal else PageMode.Vertical))
                }
            )
        }

        // -------------------------------------------------------------
        // B. 模式高级选项 (含公共项：阻尼切章灵敏度 + 水平动画 vs 垂直重叠/遮罩/滚动条)
        // -------------------------------------------------------------
        item {
            SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                // 公共项：阻尼切章灵敏度 (Slider 3 档：低 / 中 / 高)
                item(key = "dampedPullSensitivity") {
                    val sensitivityOptions = DampedPullSensitivity.entries
                    SegmentedSliderItem(
                        title = stringResource(R.string.reader_settings_damped_pull_sensitivity),
                        valueBadgeText = when (settings.dampedPullSensitivity) {
                            DampedPullSensitivity.Low -> stringResource(R.string.reader_settings_damped_pull_low)
                            DampedPullSensitivity.Medium -> stringResource(R.string.reader_settings_damped_pull_medium)
                            DampedPullSensitivity.High -> stringResource(R.string.reader_settings_damped_pull_high)
                        },
                        value = settings.dampedPullSensitivity.ordinal.toFloat(),
                        onValueChange = {
                            val targetIndex = it.roundToInt().coerceIn(0, sensitivityOptions.lastIndex)
                            onAction(ControlsAction.SelectDampedPullSensitivity(sensitivityOptions[targetIndex]))
                        },
                        valueRange = 0f..2f,
                        defaultValue = defaultSettings.dampedPullSensitivity.ordinal.toFloat(),
                        steps = 1,
                        minLabel = stringResource(R.string.reader_settings_damped_pull_low),
                        maxLabel = stringResource(R.string.reader_settings_damped_pull_high)
                    )
                }

                animatedItems(targetState = settings.pageMode) { mode ->
                    when (mode) {
                        PageMode.Horizontal -> {
                            // 水平翻页模式专属：翻页动画效果 (下拉菜单: 覆盖 / 平移 / 淡入 / 无)
                            item(key = "pageTurnAnimation") {
                                SegmentedDropdownItem(
                                    title = stringResource(R.string.reader_settings_animation),
                                    selectedValue = settings.pageTurnAnimation,
                                    options = listOf(
                                        PageTurnAnimation.Cover,
                                        PageTurnAnimation.Slide,
                                        PageTurnAnimation.Fade,
                                        PageTurnAnimation.None
                                    ),
                                    onOptionSelected = { onAction(ControlsAction.SelectPageTurnAnimation(it)) },
                                    labelProvider = { anim ->
                                        when (anim) {
                                            PageTurnAnimation.Cover -> stringResource(R.string.reader_settings_anim_cover)
                                            PageTurnAnimation.Slide -> stringResource(R.string.reader_settings_anim_slide)
                                            PageTurnAnimation.Fade -> stringResource(R.string.reader_settings_anim_fade)
                                            PageTurnAnimation.None -> stringResource(R.string.reader_settings_anim_none)
                                            PageTurnAnimation.Curl -> stringResource(R.string.reader_settings_anim_cover)
                                        }
                                    }
                                )
                            }
                        }

                        PageMode.Vertical -> {
                            // 垂直滚动模式专属：重叠高度 (0~80dp)、边缘渐隐遮罩、隐藏滚动条
                            // 滚屏重叠高度 (Slider 0~80 dp, 步长 10dp)
                            item(key = "scrollOverlap") {
                                SegmentedSliderItem(
                                    title = stringResource(R.string.reader_settings_scroll_overlap),
                                    valueBadgeText = stringResource(
                                        R.string.reader_settings_scroll_overlap_val,
                                        settings.scrollOverlapDp.toInt()
                                    ),
                                    value = settings.scrollOverlapDp,
                                    onValueChange = { onAction(ControlsAction.SetScrollOverlapDp(((it / 10f).roundToInt() * 10).toFloat())) },
                                    valueRange = 0f..80f,
                                    defaultValue = defaultSettings.scrollOverlapDp,
                                    steps = 7,
                                    minLabel = stringResource(R.string.reader_settings_scroll_overlap_min),
                                    maxLabel = stringResource(R.string.reader_settings_scroll_overlap_max)
                                )
                            }

                            // 边缘渐隐遮罩 (Switch)
                            item(key = "edgeFadeMask") {
                                SegmentedSwitchItem(
                                    title = stringResource(R.string.reader_settings_edge_fade_mask),
                                    subtitle = stringResource(R.string.reader_settings_edge_fade_mask_desc),
                                    checked = settings.edgeFadeMask,
                                    onCheckedChange = { onAction(ControlsAction.ToggleEdgeFadeMask(it)) }
                                )
                            }

                            // 隐藏滚动条 (Switch)
                            item(key = "hideScrollBar") {
                                SegmentedSwitchItem(
                                    title = stringResource(R.string.reader_settings_hide_scrollbar),
                                    subtitle = stringResource(R.string.reader_settings_hide_scrollbar_desc),
                                    checked = settings.hideScrollBar,
                                    onCheckedChange = { onAction(ControlsAction.ToggleHideScrollBar(it)) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // -------------------------------------------------------------
        // C. 触控与点击翻页（微缩手机卡片画廊 + 方案直选 + 依赖平滑折叠）
        // -------------------------------------------------------------
        item {
            SectionHeader(title = stringResource(R.string.reader_settings_section_page_turn))

            // 竖屏手机微缩卡片画廊（水平滑动直接切换）
            TapZoneCardGallery(
                settings = settings,
                onSelectLayout = { onAction(ControlsAction.SelectTapZoneLayout(it)) },
                onOpenCustomGridEditor = { showCustomGridEditor = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            )

            // 动态分段列表：若 tapSidesToTurn 为 true 显示 3 项（主开关 + 交换 + 单手）；为 false 时仅显示主开关 1 项
            SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                // Item 0: 轻触屏幕两侧翻页主开关
                item(key = "tapSidesToTurn") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.reader_settings_tap_sides_to_turn),
                        subtitle = stringResource(R.string.reader_settings_tap_sides_to_turn_desc),
                        checked = settings.tapSidesToTurn,
                        onCheckedChange = { onAction(ControlsAction.ToggleTapSidesToTurn(it)) }
                    )
                }

                // Item 1 & 2: 依赖子项展开
                if (settings.tapSidesToTurn) {
                    item(key = "swapTapZones") {
                        SegmentedSwitchItem(
                            title = stringResource(R.string.reader_settings_swap_tap_zones),
                            subtitle = stringResource(R.string.reader_settings_swap_tap_zones_desc),
                            checked = settings.swapTapZones,
                            onCheckedChange = { onAction(ControlsAction.ToggleSwapTapZones(it)) }
                        )
                    }

                    item(key = "oneHandedMode") {
                        SegmentedSwitchItem(
                            title = stringResource(R.string.reader_settings_one_handed_mode),
                            subtitle = stringResource(R.string.reader_settings_one_handed_mode_desc),
                            checked = settings.oneHandedMode,
                            onCheckedChange = { onAction(ControlsAction.ToggleOneHandedMode(it)) }
                        )
                    }
                }
            }
        }

        // -------------------------------------------------------------
        // D. 自动翻页与手势 (Auto Turn & Gestures - 动态平滑折叠)
        // -------------------------------------------------------------
        item {
            SectionHeader(title = stringResource(R.string.reader_settings_section_gestures))
            SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                // Item 0: 自动翻页 / 自动滚动开关
                item(key = "autoTurn") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.reader_settings_auto_turn),
                        subtitle = stringResource(R.string.reader_settings_auto_turn_desc),
                        checked = settings.autoTurnEnabled,
                        onCheckedChange = { onAction(ControlsAction.ToggleAutoTurnEnabled(it)) }
                    )
                }

                // Item 1 (条件展开): 自动翻页时间间隔
                if (settings.autoTurnEnabled) {
                    item(key = "autoTurnInterval") {
                        SegmentedSliderItem(
                            title = stringResource(R.string.reader_settings_auto_turn_interval),
                            valueBadgeText = stringResource(
                                R.string.reader_settings_auto_turn_interval_val,
                                settings.autoTurnIntervalSeconds
                            ),
                            value = settings.autoTurnIntervalSeconds.toFloat(),
                            onValueChange = { onAction(ControlsAction.SetAutoTurnIntervalSeconds(it.roundToInt())) },
                            valueRange = 3f..30f,
                            defaultValue = defaultSettings.autoTurnIntervalSeconds.toFloat(),
                            steps = 26,
                            minLabel = stringResource(R.string.reader_settings_auto_turn_interval_min),
                            maxLabel = stringResource(R.string.reader_settings_auto_turn_interval_max)
                        )
                    }
                }

                // 末项: 双击屏幕手势动作 (无动作 / 添加或移除书签 / 启停自动翻页 / 切换日夜间模式)
                item(key = "doubleTapAction") {
                    SegmentedDropdownItem(
                        title = stringResource(R.string.reader_settings_double_tap_action),
                        selectedValue = settings.doubleTapAction,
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

        // -------------------------------------------------------------
        // E. 按键与触感反馈 (含音量键平滑折叠 + 归入保持屏幕常亮)
        // -------------------------------------------------------------
        item {
            SectionHeader(title = stringResource(R.string.reader_settings_section_general_controls))
            SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                // Item 0: 音量键翻页主开关
                item(key = "volumeTurn") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.reader_settings_volume_turn),
                        subtitle = stringResource(R.string.reader_settings_volume_turn_desc),
                        checked = settings.volumeKeyTurn,
                        onCheckedChange = { onAction(ControlsAction.ToggleVolumeKeyTurn(it)) }
                    )
                }

                // Item 1 (条件展开): 反转音量键方向
                if (settings.volumeKeyTurn) {
                    item(key = "reverseVolumeKeys") {
                        SegmentedSwitchItem(
                            title = stringResource(R.string.reader_settings_reverse_volume_keys),
                            subtitle = stringResource(R.string.reader_settings_reverse_volume_keys_desc),
                            checked = settings.reverseVolumeKeys,
                            onCheckedChange = { onAction(ControlsAction.ToggleReverseVolumeKeys(it)) }
                        )
                    }
                }

                // 翻页触觉反馈
                item(key = "haptic") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.reader_settings_haptic),
                        subtitle = stringResource(R.string.reader_settings_haptic_desc),
                        checked = settings.hapticFeedback,
                        onCheckedChange = { onAction(ControlsAction.ToggleHapticFeedback(it)) }
                    )
                }

                // 章节阻尼触感震动
                item(key = "boundaryHaptic") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.reader_settings_boundary_haptic),
                        subtitle = stringResource(R.string.reader_settings_boundary_haptic_desc),
                        checked = settings.boundaryHapticFeedback,
                        onCheckedChange = { onAction(ControlsAction.ToggleBoundaryHapticFeedback(it)) }
                    )
                }

                // 保持屏幕常亮 (从原页面 Tab 统一收纳并持久化至此)
                item(key = "keepScreenOn") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.reader_settings_keep_screen_on),
                        subtitle = stringResource(R.string.reader_settings_keep_screen_on_desc),
                        checked = settings.keepScreenOn,
                        onCheckedChange = { onAction(ControlsAction.ToggleKeepScreenOn(it)) }
                    )
                }
            }
        }
    }
}

/**
 * 竖屏手机微缩卡片画廊 (Tap Zone Phone Card Gallery)
 * 水平平滑滑动陈列所有方案，点击卡片直接切换并持久化；支持自定义九宫格与大视口精准调节
 */
@Composable
private fun TapZoneCardGallery(
    settings: ReadingSettings,
    onSelectLayout: (TapZoneLayout) -> Unit,
    onOpenCustomGridEditor: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val layouts = TapZoneLayout.entries
        items(layouts) { layout ->
            TapZonePhoneCard(
                layout = layout,
                settings = settings,
                isSelected = settings.tapZoneLayout == layout,
                onClick = {
                    if (settings.tapZoneLayout == layout && layout == TapZoneLayout.Custom) {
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

/**
 * 微缩竖屏手机卡片
 */
@Composable
private fun TapZonePhoneCard(
    layout: TapZoneLayout,
    settings: ReadingSettings,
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
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(if (isSelected) 2.dp else 1.dp, borderColor),
        modifier = modifier
            .width(112.dp)
            .height(184.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 顶部手机听筒微缝 + 选中徽标
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp),
                contentAlignment = Alignment.Center
            ) {
                // 居中微缩听筒槽
                Box(
                    modifier = Modifier
                        .width(22.dp)
                        .height(3.dp)
                        .background(
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                            CircleShape
                        )
                )

                // 右上角选中标识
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

            // 微缩手机屏幕热区视口容器
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (!settings.tapSidesToTurn) {
                    // 全屏仅呼出菜单
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f))
                            .padding(4.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Menu,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.reader_settings_tap_zone_menu),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    val prevAction = resolveEffectiveAction(ReaderTapAction.PrevPage, settings)
                    val nextAction = resolveEffectiveAction(ReaderTapAction.NextPage, settings)
                    val menuAction = resolveEffectiveAction(ReaderTapAction.ToggleControls, settings)

                    when (layout) {
                        TapZoneLayout.LeftRight -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                MiniTapZoneBlock(
                                    label = prevAction.first,
                                    icon = prevAction.second,
                                    isNext = prevAction.third,
                                    modifier = Modifier.weight(0.32f)
                                )
                                MiniTapZoneBlock(
                                    label = menuAction.first,
                                    icon = menuAction.second,
                                    isMenu = true,
                                    modifier = Modifier.weight(0.36f)
                                )
                                MiniTapZoneBlock(
                                    label = nextAction.first,
                                    icon = nextAction.second,
                                    isNext = nextAction.third,
                                    modifier = Modifier.weight(0.32f)
                                )
                            }
                        }

                        TapZoneLayout.UpDown -> {
                            val topIcon = if (prevAction.third) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward
                            val bottomIcon = if (nextAction.third) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(4.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                MiniTapZoneBlock(
                                    label = prevAction.first,
                                    icon = topIcon,
                                    isNext = prevAction.third,
                                    modifier = Modifier.weight(0.32f)
                                )
                                MiniTapZoneBlock(
                                    label = menuAction.first,
                                    icon = menuAction.second,
                                    isMenu = true,
                                    modifier = Modifier.weight(0.36f)
                                )
                                MiniTapZoneBlock(
                                    label = nextAction.first,
                                    icon = bottomIcon,
                                    isNext = nextAction.third,
                                    modifier = Modifier.weight(0.32f)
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
                                MiniTapZoneBlock(
                                    label = prevAction.first,
                                    icon = prevAction.second,
                                    isNext = prevAction.third,
                                    modifier = Modifier.weight(0.20f)
                                )
                                MiniTapZoneBlock(
                                    label = menuAction.first,
                                    icon = menuAction.second,
                                    isMenu = true,
                                    modifier = Modifier.weight(0.60f)
                                )
                                MiniTapZoneBlock(
                                    label = nextAction.first,
                                    icon = nextAction.second,
                                    isNext = nextAction.third,
                                    modifier = Modifier.weight(0.20f)
                                )
                            }
                        }

                        TapZoneLayout.Custom -> {
                            val yWeights = listOf(
                                settings.customTapGridY1,
                                settings.customTapGridY2 - settings.customTapGridY1,
                                1f - settings.customTapGridY2
                            )
                            val xWeights = listOf(
                                settings.customTapGridX1,
                                settings.customTapGridX2 - settings.customTapGridX1,
                                1f - settings.customTapGridX2
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(3.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                for (row in 0..2) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(yWeights[row].coerceAtLeast(0.05f)),
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        for (col in 0..2) {
                                            val index = row * 3 + col
                                            val cellAction = settings.customTapGridActions.getOrElse(index) { ReaderTapAction.ToggleControls }
                                            val resolved = resolveEffectiveAction(cellAction, settings)
                                            MiniTapZoneBlock(
                                                label = resolved.first,
                                                icon = resolved.second,
                                                isNext = resolved.third,
                                                isMenu = cellAction == ReaderTapAction.ToggleControls,
                                                showLabel = false,
                                                modifier = Modifier.weight(xWeights[col].coerceAtLeast(0.05f))
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // 底部方案标题或自定义编辑按钮
            val titleText = when (layout) {
                TapZoneLayout.LeftRight -> stringResource(R.string.reader_settings_tap_zone_left_right)
                TapZoneLayout.UpDown -> stringResource(R.string.reader_settings_tap_zone_up_down)
                TapZoneLayout.EdgeOnly -> stringResource(R.string.reader_settings_tap_zone_edge)
                TapZoneLayout.Custom -> stringResource(R.string.reader_settings_tap_zone_custom)
            }

            if (layout == TapZoneLayout.Custom && isSelected && onEditClick != null) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .height(20.dp)
                        .clip(CircleShape)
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

/**
 * 微缩手机卡片内的单一功能区块
 */
@Composable
private fun MiniTapZoneBlock(
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    isNext: Boolean = false,
    isMenu: Boolean = false,
    showLabel: Boolean = true
) {
    val containerColor = when {
        isNext -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        isMenu -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f)
        else -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
    }
    val contentColor = when {
        isNext -> MaterialTheme.colorScheme.onPrimaryContainer
        isMenu -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    val borderColor = when {
        isNext -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
        isMenu -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
        else -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(6.dp))
            .background(containerColor)
            .border(0.5.dp, borderColor, RoundedCornerShape(6.dp))
            .padding(1.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(if (showLabel) 12.dp else 10.dp)
            )
            if (showLabel) {
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    fontWeight = FontWeight.Bold,
                    color = contentColor,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * 沉浸式高精度九宫格编辑器弹窗
 */
@Composable
private fun CustomTapGridEditorDialog(
    settings: ReadingSettings,
    onSave: (x1: Float, x2: Float, y1: Float, y2: Float, actions: List<ReaderTapAction>) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    var x1 by remember { mutableFloatStateOf(settings.customTapGridX1) }
    var x2 by remember { mutableFloatStateOf(settings.customTapGridX2) }
    var y1 by remember { mutableFloatStateOf(settings.customTapGridY1) }
    var y2 by remember { mutableFloatStateOf(settings.customTapGridY2) }
    var actions by remember { mutableStateOf(settings.customTapGridActions) }

    val haptic = LocalHapticFeedback.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.TouchApp,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = stringResource(R.string.reader_settings_tap_zone_custom),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.reader_settings_tap_zone_edit_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                // 拟真手机大视口编辑器
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .width(220.dp)
                        .height(310.dp)
                ) {
                    BoxWithConstraints(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        val widthPx = constraints.maxWidth.toFloat()
                        val heightPx = constraints.maxHeight.toFloat()

                        val yWeights = listOf(y1, y2 - y1, 1f - y2)
                        val xWeights = listOf(x1, x2 - x1, 1f - x2)

                        // 1. 底层：3x3 可点击动作格子
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(4.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            for (row in 0..2) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(yWeights[row].coerceAtLeast(0.05f)),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    for (col in 0..2) {
                                        val index = row * 3 + col
                                        val action = actions.getOrElse(index) { ReaderTapAction.ToggleControls }
                                        val resolved = when (action) {
                                            ReaderTapAction.NextPage -> Triple(
                                                stringResource(R.string.reader_settings_tap_zone_next),
                                                Icons.AutoMirrored.Filled.ArrowForward,
                                                true
                                            )
                                            ReaderTapAction.PrevPage -> Triple(
                                                stringResource(R.string.reader_settings_tap_zone_prev),
                                                Icons.AutoMirrored.Filled.ArrowBack,
                                                false
                                            )
                                            ReaderTapAction.ToggleControls -> Triple(
                                                stringResource(R.string.reader_settings_tap_zone_menu),
                                                Icons.Default.Menu,
                                                false
                                            )
                                        }

                                        EditorCellBlock(
                                            label = resolved.first,
                                            icon = resolved.second,
                                            isNext = resolved.third,
                                            isMenu = action == ReaderTapAction.ToggleControls,
                                            onClick = {
                                                val nextAction = when (action) {
                                                    ReaderTapAction.NextPage -> ReaderTapAction.PrevPage
                                                    ReaderTapAction.PrevPage -> ReaderTapAction.ToggleControls
                                                    ReaderTapAction.ToggleControls -> ReaderTapAction.NextPage
                                                }
                                                actions = actions.toMutableList().also { it[index] = nextAction }
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            },
                                            modifier = Modifier.weight(xWeights[col].coerceAtLeast(0.05f))
                                        )
                                    }
                                }
                            }
                        }

                        // 2. 顶层覆盖物：垂直分割线 1 (X1)
                        VerticalDividerHandle(
                            fraction = x1,
                            widthPx = widthPx,
                            onDrag = { deltaX ->
                                val newX = ((x1 * widthPx + deltaX) / widthPx).coerceIn(0.12f, x2 - 0.15f)
                                if (newX != x1) {
                                    x1 = newX
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        )

                        // 垂直分割线 2 (X2)
                        VerticalDividerHandle(
                            fraction = x2,
                            widthPx = widthPx,
                            onDrag = { deltaX ->
                                val newX = ((x2 * widthPx + deltaX) / widthPx).coerceIn(x1 + 0.15f, 0.88f)
                                if (newX != x2) {
                                    x2 = newX
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        )

                        // 水平分割线 1 (Y1)
                        HorizontalDividerHandle(
                            fraction = y1,
                            heightPx = heightPx,
                            onDrag = { deltaY ->
                                val newY = ((y1 * heightPx + deltaY) / heightPx).coerceIn(0.12f, y2 - 0.15f)
                                if (newY != y1) {
                                    y1 = newY
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        )

                        // 水平分割线 2 (Y2)
                        HorizontalDividerHandle(
                            fraction = y2,
                            heightPx = heightPx,
                            onDrag = { deltaY ->
                                val newY = ((y2 * heightPx + deltaY) / heightPx).coerceIn(y1 + 0.15f, 0.88f)
                                if (newY != y2) {
                                    y2 = newY
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(x1, x2, y1, y2, actions) }
            ) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TextButton(
                    onClick = {
                        x1 = 0.33f
                        x2 = 0.67f
                        y1 = 0.33f
                        y2 = 0.67f
                        actions = DEFAULT_CUSTOM_TAP_GRID_ACTIONS
                        onReset()
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.reader_settings_tap_zone_reset_grid))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        }
    )
}

/**
 * 九宫格编辑器内部的可点击单元块
 */
@Composable
private fun EditorCellBlock(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isNext: Boolean = false,
    isMenu: Boolean = false
) {
    val containerColor = when {
        isNext -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
        isMenu -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.75f)
        else -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f)
    }
    val contentColor = when {
        isNext -> MaterialTheme.colorScheme.onPrimaryContainer
        isMenu -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    val borderColor = when {
        isNext -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        isMenu -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        else -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(8.dp))
            .background(containerColor)
            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(2.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                fontWeight = FontWeight.Bold,
                color = contentColor,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
    }
}

/**
 * 垂直拖拽分割线手柄
 */
@Composable
private fun VerticalDividerHandle(
    fraction: Float,
    widthPx: Float,
    onDrag: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val touchSlopHalfDp = 20.dp
    val touchSlopHalfPx = with(density) { touchSlopHalfDp.toPx() }

    Box(
        modifier = modifier
            .fillMaxHeight()
            .offset { IntOffset(((fraction * widthPx) - touchSlopHalfPx).roundToInt(), 0) }
            .width(touchSlopHalfDp * 2)
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.x)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // 分割线主体
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(2.dp)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f))
        )
        // 拖动手柄 Handle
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

/**
 * 水平拖拽分割线手柄
 */
@Composable
private fun HorizontalDividerHandle(
    fraction: Float,
    heightPx: Float,
    onDrag: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val touchSlopHalfDp = 20.dp
    val touchSlopHalfPx = with(density) { touchSlopHalfDp.toPx() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .offset { IntOffset(0, ((fraction * heightPx) - touchSlopHalfPx).roundToInt()) }
            .height(touchSlopHalfDp * 2)
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.y)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // 分割线主体
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f))
        )
        // 拖动手柄 Handle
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

/**
 * 根据单手模式与交换区域计算当前的有效展示行为与视觉元素
 */
@Composable
private fun resolveEffectiveAction(
    action: ReaderTapAction,
    settings: ReadingSettings
): Triple<String, ImageVector, Boolean> {
    val finalAction = when {
        action == ReaderTapAction.ToggleControls -> ReaderTapAction.ToggleControls
        settings.oneHandedMode -> ReaderTapAction.NextPage
        settings.swapTapZones -> if (action == ReaderTapAction.PrevPage) ReaderTapAction.NextPage else ReaderTapAction.PrevPage
        else -> action
    }
    return when (finalAction) {
        ReaderTapAction.NextPage -> Triple(
            stringResource(R.string.reader_settings_tap_zone_next),
            Icons.AutoMirrored.Filled.ArrowForward,
            true
        )
        ReaderTapAction.PrevPage -> Triple(
            stringResource(R.string.reader_settings_tap_zone_prev),
            Icons.AutoMirrored.Filled.ArrowBack,
            false
        )
        ReaderTapAction.ToggleControls -> Triple(
            stringResource(R.string.reader_settings_tap_zone_menu),
            Icons.Default.Menu,
            false
        )
    }
}

@Preview(name = "Controls Settings Content Preview", showBackground = true)
@Composable
private fun ControlsSettingsContentPreview() {
    AperireTheme {
        ControlsSettingsContent(
            settings = ReadingSettings(),
            onAction = {}
        )
    }
}
