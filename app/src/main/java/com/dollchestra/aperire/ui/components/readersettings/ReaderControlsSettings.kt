package com.dollchestra.aperire.ui.components.readersettings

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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.DEFAULT_CUSTOM_TAP_GRID_ACTIONS
import com.dollchestra.aperire.domain.reader.DampedPullSensitivity
import com.dollchestra.aperire.domain.reader.DoubleTapAction
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.reader.PageTurnAnimation
import com.dollchestra.aperire.domain.reader.ReaderTapAction
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.TapZoneLayout
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroupItem
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSliderItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.CardShape
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlin.math.roundToInt

private val PageTurnAnimationOptions = listOf(
    PageTurnAnimation.Cover,
    PageTurnAnimation.Slide,
    PageTurnAnimation.Fade,
    PageTurnAnimation.None
)

sealed interface ControlsAction {
    data class SelectPageMode(val mode: PageMode) : ControlsAction
    data class SelectDampedPullSensitivity(val sensitivity: DampedPullSensitivity) : ControlsAction
    data class SelectPageTurnAnimation(val animation: PageTurnAnimation) : ControlsAction
    data class SetScrollOverlapDp(val overlapDp: Float) : ControlsAction
    data class ToggleEdgeFadeMask(val enabled: Boolean) : ControlsAction
    data class ToggleTapSidesToTurn(val enabled: Boolean) : ControlsAction
    data class ToggleSwapTapZones(val enabled: Boolean) : ControlsAction
    data class ToggleOneHandedMode(val enabled: Boolean) : ControlsAction
    data class SelectTapZoneLayout(val layout: TapZoneLayout) : ControlsAction
    data class SaveCustomTapGrid(
        val x1: Float,
        val x2: Float,
        val y1: Float,
        val y2: Float,
        val actions: List<ReaderTapAction>
    ) : ControlsAction
    data class ToggleAutoTurnEnabled(val enabled: Boolean) : ControlsAction
    data class SetAutoTurnIntervalSeconds(val seconds: Int) : ControlsAction
    data class SelectDoubleTapAction(val action: DoubleTapAction) : ControlsAction
    data class ToggleVolumeKeyTurn(val enabled: Boolean) : ControlsAction
    data class ToggleReverseVolumeKeys(val enabled: Boolean) : ControlsAction
    data class ToggleHapticFeedback(val enabled: Boolean) : ControlsAction
    data class ToggleBoundaryHapticFeedback(val enabled: Boolean) : ControlsAction
    data class ToggleKeepScreenOn(val enabled: Boolean) : ControlsAction
    data object CommitControlsChanges : ControlsAction
}


@Composable
fun ReaderControlsSettings(
    viewModel: ReaderSettingsViewModel = viewModel(),
    modifier: Modifier = Modifier
) {
    val settings by viewModel.settings.collectAsState()

    ControlsSettingsContent(
        settings = settings,
        onAction = viewModel::onControlsAction,
        modifier = modifier
    )
}

@Composable
fun ControlsSettingsSection(
    viewModel: ReaderSettingsViewModel = viewModel(),
    modifier: Modifier = Modifier
) = ReaderControlsSettings(viewModel, modifier)

@Composable
internal fun ControlsSettingsContent(
    settings: ReadingSettings,
    onAction: (ControlsAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val defaultSettings = remember { ReadingSettings() }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item {
            PageModeAndMotionSection(
                settings = settings,
                defaultSettings = defaultSettings,
                onAction = onAction
            )
        }

        item {
            TapZoneGallerySection(
                settings = settings,
                onAction = onAction
            )
        }

        item {
            InteractionAndHardwareSection(
                settings = settings,
                defaultSettings = defaultSettings,
                onAction = onAction
            )
        }
    }
}

// =============================================================================
// 分区 1: 翻页模式与排版动效 (模式选择 + 专属动态高级配置)
// =============================================================================

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PageModeAndMotionSection(
    settings: ReadingSettings,
    defaultSettings: ReadingSettings,
    onAction: (ControlsAction) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        SectionHeader(title = stringResource(R.string.reader_settings_page_mode))

        val horizontalLabel = stringResource(R.string.reader_settings_page_mode_horizontal)
        val verticalLabel = stringResource(R.string.reader_settings_page_mode_vertical)
        val modeItems = remember(horizontalLabel, verticalLabel) {
            listOf(
                ButtonGroupItem(label = horizontalLabel, icon = Icons.Default.Swipe),
                ButtonGroupItem(label = verticalLabel, icon = Icons.Default.SwipeVertical)
            )
        }
        ButtonGroup(
            items = modeItems,
            selectedIndex = if (settings.pageMode == PageMode.Horizontal) 0 else 1,
            onSelectIndex = { index ->
                onAction(ControlsAction.SelectPageMode(if (index == 0) PageMode.Horizontal else PageMode.Vertical))
            }
        )

        SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
            animatedItems(targetState = settings.pageMode) { mode ->
                when (mode) {
                    PageMode.Horizontal -> {
                        item(key = "pageTurnAnimation") {
                            SegmentedDropdownItem(
                                title = stringResource(R.string.reader_settings_animation),
                                selectedValue = settings.pageTurnAnimation,
                                options = PageTurnAnimationOptions,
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
                        item(key = "scrollOverlap") {
                            SegmentedSliderItem(
                                title = stringResource(R.string.reader_settings_scroll_overlap),
                                valueBadgeText = stringResource(
                                    R.string.reader_settings_scroll_overlap_val,
                                    settings.scrollOverlapDp.toInt()
                                ),
                                value = settings.scrollOverlapDp,
                                onValueChange = { onAction(ControlsAction.SetScrollOverlapDp(it)) },
                                onValueChangeFinished = { onAction(ControlsAction.CommitControlsChanges) },
                                valueRange = 0f..80f,
                                step = 10f,
                                defaultValue = defaultSettings.scrollOverlapDp,
                                minLabel = stringResource(R.string.reader_settings_scroll_overlap_min),
                                maxLabel = stringResource(R.string.reader_settings_scroll_overlap_max)
                            )
                        }

                        item(key = "edgeFadeMask") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.reader_settings_edge_fade_mask),
                                subtitle = stringResource(R.string.reader_settings_edge_fade_mask_desc),
                                checked = settings.edgeFadeMask,
                                onCheckedChange = { onAction(ControlsAction.ToggleEdgeFadeMask(it)) }
                            )
                        }
                    }
                }
            }
        }
    }
}

// =============================================================================
// 分区 2: 屏幕热区与点击映射 (卡片画廊 + 辅助开关 + 九宫格自闭环编辑器)
// =============================================================================

@Composable
private fun TapZoneGallerySection(
    settings: ReadingSettings,
    onAction: (ControlsAction) -> Unit
) {
    var showCustomGridEditor by remember { mutableStateOf(false) }

    if (showCustomGridEditor) {
        CustomTapGridEditorDialog(
            settings = settings,
            onSave = { x1, x2, y1, y2, actions ->
                onAction(ControlsAction.SaveCustomTapGrid(x1, x2, y1, y2, actions))
                showCustomGridEditor = false
            },
            onDismiss = { showCustomGridEditor = false }
        )
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        SectionHeader(title = stringResource(R.string.reader_settings_section_page_turn))

        TapZoneCardGallery(
            settings = settings,
            onSelectLayout = { onAction(ControlsAction.SelectTapZoneLayout(it)) },
            onOpenCustomGridEditor = { showCustomGridEditor = true }
        )

        SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
            item(key = "tapSidesToTurn") {
                SegmentedSwitchItem(
                    title = stringResource(R.string.reader_settings_tap_sides_to_turn),
                    subtitle = stringResource(R.string.reader_settings_tap_sides_to_turn_desc),
                    checked = settings.tapSidesToTurn,
                    onCheckedChange = { onAction(ControlsAction.ToggleTapSidesToTurn(it)) }
                )
            }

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
}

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
        items(TapZoneLayout.entries) { layout ->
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
        shape = CardShape,
        color = containerColor,
        border = BorderStroke(if (isSelected) 2.dp else 1.dp, borderColor),
        modifier = modifier
            .width(112.dp)
            .height(184.dp)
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
                if (!settings.tapSidesToTurn) {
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
                    val prevAction = resolveEffectiveAction(ReaderTapAction.PrevPage, settings.oneHandedMode, settings.swapTapZones)
                    val nextAction = resolveEffectiveAction(ReaderTapAction.NextPage, settings.oneHandedMode, settings.swapTapZones)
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
                                    action = prevAction,
                                    label = prevAction.displayLabel(),
                                    icon = prevAction.displayIcon(),
                                    modifier = Modifier.weight(0.32f)
                                )
                                TapZoneCell(
                                    action = menuAction,
                                    label = menuAction.displayLabel(),
                                    icon = menuAction.displayIcon(),
                                    modifier = Modifier.weight(0.36f)
                                )
                                TapZoneCell(
                                    action = nextAction,
                                    label = nextAction.displayLabel(),
                                    icon = nextAction.displayIcon(),
                                    modifier = Modifier.weight(0.32f)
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
                                    label = prevAction.displayLabel(isVerticalLayout = true),
                                    icon = prevAction.displayIcon(isVerticalLayout = true),
                                    modifier = Modifier.weight(0.32f)
                                )
                                TapZoneCell(
                                    action = menuAction,
                                    label = menuAction.displayLabel(isVerticalLayout = true),
                                    icon = menuAction.displayIcon(isVerticalLayout = true),
                                    modifier = Modifier.weight(0.36f)
                                )
                                TapZoneCell(
                                    action = nextAction,
                                    label = nextAction.displayLabel(isVerticalLayout = true),
                                    icon = nextAction.displayIcon(isVerticalLayout = true),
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
                                TapZoneCell(
                                    action = prevAction,
                                    label = prevAction.displayLabel(),
                                    icon = prevAction.displayIcon(),
                                    modifier = Modifier.weight(0.20f)
                                )
                                TapZoneCell(
                                    action = menuAction,
                                    label = menuAction.displayLabel(),
                                    icon = menuAction.displayIcon(),
                                    modifier = Modifier.weight(0.60f)
                                )
                                TapZoneCell(
                                    action = nextAction,
                                    label = nextAction.displayLabel(),
                                    icon = nextAction.displayIcon(),
                                    modifier = Modifier.weight(0.20f)
                                )
                            }
                        }

                        TapZoneLayout.Custom -> {
                            val y1 = settings.customTapGridY1
                            val y2 = settings.customTapGridY2
                            val x1 = settings.customTapGridX1
                            val x2 = settings.customTapGridX2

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
                                    }.coerceAtLeast(0.05f)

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
                                            }.coerceAtLeast(0.05f)

                                            val index = row * 3 + col
                                            val rawAction = settings.customTapGridActions.getOrElse(index) { ReaderTapAction.ToggleControls }
                                            val effectiveAction = resolveEffectiveAction(rawAction, settings.oneHandedMode, settings.swapTapZones)

                                            TapZoneCell(
                                                action = effectiveAction,
                                                label = effectiveAction.displayLabel(),
                                                icon = effectiveAction.displayIcon(),
                                                showLabel = false,
                                                modifier = Modifier.weight(colWeight)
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

            val titleText = when (layout) {
                TapZoneLayout.LeftRight -> stringResource(R.string.reader_settings_tap_zone_left_right)
                TapZoneLayout.UpDown -> stringResource(R.string.reader_settings_tap_zone_up_down)
                TapZoneLayout.EdgeOnly -> stringResource(R.string.reader_settings_tap_zone_edge)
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
private fun CustomTapGridEditorDialog(
    settings: ReadingSettings,
    onSave: (x1: Float, x2: Float, y1: Float, y2: Float, actions: List<ReaderTapAction>) -> Unit,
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
        shape = CardShape,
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

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .width(220.dp)
                        .height(310.dp)
                ) {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val widthPx = constraints.maxWidth.toFloat()
                        val heightPx = constraints.maxHeight.toFloat()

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
                                }.coerceAtLeast(0.05f)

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
                                        }.coerceAtLeast(0.05f)

                                        val index = row * 3 + col
                                        val action = actions.getOrElse(index) { ReaderTapAction.ToggleControls }

                                        TapZoneCell(
                                            action = action,
                                            label = action.displayLabel(),
                                            icon = action.displayIcon(),
                                            isLarge = true,
                                            onClick = {
                                                actions = actions.toMutableList().also { it[index] = action.cycleNext() }
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            },
                                            modifier = Modifier.weight(colWeight)
                                        )
                                    }
                                }
                            }
                        }

                        GridDividerHandle(
                            isVertical = true,
                            fraction = x1,
                            dimensionPx = widthPx,
                            onDrag = { deltaX ->
                                val newX = ((x1 * widthPx + deltaX) / widthPx).coerceIn(0.12f, x2 - 0.15f)
                                if (newX != x1) {
                                    x1 = newX
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        )

                        GridDividerHandle(
                            isVertical = true,
                            fraction = x2,
                            dimensionPx = widthPx,
                            onDrag = { deltaX ->
                                val newX = ((x2 * widthPx + deltaX) / widthPx).coerceIn(x1 + 0.15f, 0.88f)
                                if (newX != x2) {
                                    x2 = newX
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        )

                        GridDividerHandle(
                            isVertical = false,
                            fraction = y1,
                            dimensionPx = heightPx,
                            onDrag = { deltaY ->
                                val newY = ((y1 * heightPx + deltaY) / heightPx).coerceIn(0.12f, y2 - 0.15f)
                                if (newY != y1) {
                                    y1 = newY
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        )

                        GridDividerHandle(
                            isVertical = false,
                            fraction = y2,
                            dimensionPx = heightPx,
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
            Button(onClick = { onSave(x1, x2, y1, y2, actions) }) {
                Text(stringResource(R.string.reader_settings_tap_zone_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    x1 = 0.33f
                    x2 = 0.67f
                    y1 = 0.33f
                    y2 = 0.67f
                    actions = DEFAULT_CUSTOM_TAP_GRID_ACTIONS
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
        }
    )
}

// =============================================================================
// 分区 3: 手势交互与硬件反馈 (手势自动化 + 实体按键触感)
// =============================================================================

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InteractionAndHardwareSection(
    settings: ReadingSettings,
    defaultSettings: ReadingSettings,
    onAction: (ControlsAction) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        SectionHeader(title = stringResource(R.string.reader_settings_section_gestures))

        SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
            item(key = "autoTurn") {
                SegmentedSwitchItem(
                    title = stringResource(R.string.reader_settings_auto_turn),
                    subtitle = stringResource(R.string.reader_settings_auto_turn_desc),
                    checked = settings.autoTurnEnabled,
                    onCheckedChange = { onAction(ControlsAction.ToggleAutoTurnEnabled(it)) }
                )
            }

            if (settings.autoTurnEnabled) {
                item(key = "autoTurnInterval") {
                    SegmentedSliderItem(
                        title = stringResource(R.string.reader_settings_auto_turn_interval),
                        valueBadgeText = stringResource(
                            R.string.reader_settings_auto_turn_interval_val,
                            settings.autoTurnIntervalSeconds
                        ),
                        value = settings.autoTurnIntervalSeconds.toFloat(),
                        onValueChange = { onAction(ControlsAction.SetAutoTurnIntervalSeconds(it.toInt())) },
                        onValueChangeFinished = { onAction(ControlsAction.CommitControlsChanges) },
                        valueRange = 3f..30f,
                        step = 1f,
                        defaultValue = defaultSettings.autoTurnIntervalSeconds.toFloat(),
                        minLabel = stringResource(R.string.reader_settings_auto_turn_interval_min),
                        maxLabel = stringResource(R.string.reader_settings_auto_turn_interval_max)
                    )
                }
            }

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

        Spacer(modifier = Modifier.height(4.dp))
        SectionHeader(title = stringResource(R.string.reader_settings_section_general_controls))

        SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
            item(key = "volumeTurn") {
                SegmentedSwitchItem(
                    title = stringResource(R.string.reader_settings_volume_turn),
                    subtitle = stringResource(R.string.reader_settings_volume_turn_desc),
                    checked = settings.volumeKeyTurn,
                    onCheckedChange = { onAction(ControlsAction.ToggleVolumeKeyTurn(it)) }
                )
            }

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
                        onAction(ControlsAction.SelectDampedPullSensitivity(sensitivityOptions[it.toInt().coerceIn(0, sensitivityOptions.lastIndex)]))
                    },
                    onValueChangeFinished = { onAction(ControlsAction.CommitControlsChanges) },
                    valueRange = 0f..2f,
                    step = 1f,
                    defaultValue = defaultSettings.dampedPullSensitivity.ordinal.toFloat(),
                    minLabel = stringResource(R.string.reader_settings_damped_pull_low),
                    maxLabel = stringResource(R.string.reader_settings_damped_pull_high)
                )
            }

            item(key = "haptic") {
                SegmentedSwitchItem(
                    title = stringResource(R.string.reader_settings_haptic),
                    subtitle = stringResource(R.string.reader_settings_haptic_desc),
                    checked = settings.hapticFeedback,
                    onCheckedChange = { onAction(ControlsAction.ToggleHapticFeedback(it)) }
                )
            }

            item(key = "boundaryHaptic") {
                SegmentedSwitchItem(
                    title = stringResource(R.string.reader_settings_boundary_haptic),
                    subtitle = stringResource(R.string.reader_settings_boundary_haptic_desc),
                    checked = settings.boundaryHapticFeedback,
                    onCheckedChange = { onAction(ControlsAction.ToggleBoundaryHapticFeedback(it)) }
                )
            }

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

// =============================================================================
// 热区单元格与交互手柄微组件
// =============================================================================

@Composable
private fun TapZoneCell(
    action: ReaderTapAction,
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true,
    isLarge: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val containerColor = when (action) {
        ReaderTapAction.NextPage -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
        ReaderTapAction.ToggleControls -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f)
        ReaderTapAction.PrevPage -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
    }
    val contentColor = when (action) {
        ReaderTapAction.NextPage -> MaterialTheme.colorScheme.onPrimaryContainer
        ReaderTapAction.ToggleControls -> MaterialTheme.colorScheme.onSurfaceVariant
        ReaderTapAction.PrevPage -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    val borderColor = when (action) {
        ReaderTapAction.NextPage -> MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
        ReaderTapAction.ToggleControls -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        ReaderTapAction.PrevPage -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)
    }

    val shape = if (isLarge) RoundedCornerShape(8.dp) else RoundedCornerShape(6.dp)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .clip(shape)
            .background(containerColor)
            .border(if (isLarge) 1.dp else 0.5.dp, borderColor, shape)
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
                modifier = Modifier.size(if (isLarge) 18.dp else if (showLabel) 12.dp else 10.dp)
            )
            if (showLabel) {
                Spacer(modifier = Modifier.height(if (isLarge) 2.dp else 1.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = if (isLarge) 10.sp else 9.sp),
                    fontWeight = FontWeight.Bold,
                    color = contentColor,
                    textAlign = TextAlign.Center,
                    maxLines = 1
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
                    onDrag(if (isVertical) dragAmount.x else dragAmount.y)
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

// =============================================================================
// 热区纯函数与衍生语义扩展
// =============================================================================

private fun ReaderTapAction.cycleNext(): ReaderTapAction = when (this) {
    ReaderTapAction.NextPage -> ReaderTapAction.PrevPage
    ReaderTapAction.PrevPage -> ReaderTapAction.ToggleControls
    ReaderTapAction.ToggleControls -> ReaderTapAction.NextPage
}

private fun resolveEffectiveAction(
    action: ReaderTapAction,
    oneHandedMode: Boolean,
    swapTapZones: Boolean
): ReaderTapAction = when {
    action == ReaderTapAction.ToggleControls -> ReaderTapAction.ToggleControls
    oneHandedMode -> ReaderTapAction.NextPage
    swapTapZones -> if (action == ReaderTapAction.PrevPage) ReaderTapAction.NextPage else ReaderTapAction.PrevPage
    else -> action
}

@Composable
private fun ReaderTapAction.displayLabel(isVerticalLayout: Boolean = false): String = when (this) {
    ReaderTapAction.NextPage -> stringResource(R.string.reader_settings_tap_zone_next)
    ReaderTapAction.PrevPage -> stringResource(R.string.reader_settings_tap_zone_prev)
    ReaderTapAction.ToggleControls -> stringResource(R.string.reader_settings_tap_zone_menu)
}

private fun ReaderTapAction.displayIcon(isVerticalLayout: Boolean = false): ImageVector = when (this) {
    ReaderTapAction.NextPage -> if (isVerticalLayout) Icons.Default.ArrowDownward else Icons.AutoMirrored.Filled.ArrowForward
    ReaderTapAction.PrevPage -> if (isVerticalLayout) Icons.Default.ArrowUpward else Icons.AutoMirrored.Filled.ArrowBack
    ReaderTapAction.ToggleControls -> Icons.Default.Menu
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
