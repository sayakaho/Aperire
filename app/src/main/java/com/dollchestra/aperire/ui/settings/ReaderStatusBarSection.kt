package com.dollchestra.aperire.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.ChapterTitleVariant
import com.dollchestra.aperire.domain.reader.ProgressVariant
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.StatusBarComponent
import com.dollchestra.aperire.domain.reader.StatusBarSlot
import com.dollchestra.aperire.domain.reader.TimeBatteryVariant
import com.dollchestra.aperire.ui.components.SegmentedDropdownItem
import com.dollchestra.aperire.ui.components.SegmentedGroup
import com.dollchestra.aperire.ui.components.SegmentedSliderItem
import com.dollchestra.aperire.ui.components.SegmentedSwitchItem
import com.dollchestra.aperire.ui.reader.shell.MicroBatteryIcon
import com.dollchestra.aperire.ui.reader.shell.getFormattedTime
import com.dollchestra.aperire.ui.theme.AperireTheme
import com.dollchestra.aperire.ui.theme.PillShape
import kotlin.math.roundToInt

sealed interface StatusBarAction {
    data class SetStatusBarSlot(
        val slot: StatusBarSlot,
        val component: StatusBarComponent?
    ) : StatusBarAction
    data object ResetStatusBarSettings : StatusBarAction
    data class SetChapterTitleVariant(val variant: ChapterTitleVariant) : StatusBarAction
    data class SetTimeBatteryVariant(val variant: TimeBatteryVariant) : StatusBarAction
    data class SetProgressVariant(val variant: ProgressVariant) : StatusBarAction
    data class SetStandardPageCharCount(val count: Int) : StatusBarAction
    data class SetStatusBarFontSize(val fontSize: Float) : StatusBarAction
    data class SetStatusBarDimmed(val dimmed: Boolean) : StatusBarAction
}

/**
 * 阅读状态栏定制分区。
 */
@Composable
fun ReaderStatusBarSection(
    settings: ReadingSettings,
    viewModel: ReaderSettingsViewModel = viewModel(),
    modifier: Modifier = Modifier
) {
    ReaderStatusBarContent(
        settings = settings,
        onAction = { action ->
            when (action) {
                is StatusBarAction.SetStatusBarSlot -> viewModel.setStatusBarSlot(action.slot, action.component)
                StatusBarAction.ResetStatusBarSettings -> viewModel.resetStatusBarSettings()
                is StatusBarAction.SetChapterTitleVariant -> viewModel.setChapterTitleVariant(action.variant)
                is StatusBarAction.SetTimeBatteryVariant -> viewModel.setTimeBatteryVariant(action.variant)
                is StatusBarAction.SetProgressVariant -> viewModel.setProgressVariant(action.variant)
                is StatusBarAction.SetStandardPageCharCount -> viewModel.setStandardPageCharCount(action.count)
                is StatusBarAction.SetStatusBarFontSize -> viewModel.setStatusBarFontSize(action.fontSize)
                is StatusBarAction.SetStatusBarDimmed -> viewModel.setStatusBarDimmed(action.dimmed)
            }
        },
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReaderStatusBarContent(
    settings: ReadingSettings,
    onAction: (StatusBarAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val defaultSettings = remember { ReadingSettings() }
    var activeSlotForPicker by remember { mutableStateOf<StatusBarSlot?>(null) }

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        // -------------------------------------------------------------
        // Section 头部：标题与重置按钮
        // -------------------------------------------------------------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 2.dp, top = 8.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.status_bar_editor_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(R.string.status_bar_editor_shelf_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = { onAction(StatusBarAction.ResetStatusBarSettings) },
                modifier = Modifier.size(24.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = stringResource(R.string.status_bar_editor_reset),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // -------------------------------------------------------------
        // A. 模拟视口画板 (点击槽位直接选配)
        // -------------------------------------------------------------
        ViewportMockupCanvas(
            settings = settings,
            activeSlotForPicker = activeSlotForPicker,
            onRemoveComponent = { slot ->
                onAction(StatusBarAction.SetStatusBarSlot(slot, null))
            },
            onSlotClick = { slot ->
                activeSlotForPicker = slot
            },
            onDismissPicker = {
                activeSlotForPicker = null
            },
            onSelectPickerComponent = { slot, comp ->
                onAction(StatusBarAction.SetStatusBarSlot(slot, comp))
                activeSlotForPicker = null
            }
        )

        // -------------------------------------------------------------
        // B. 组件显示形态配置 (SegmentedDropdownItem 常驻)
        // -------------------------------------------------------------
        SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
            // 章节标题显示形态
            item(key = "chapterTitleVariant") {
                SegmentedDropdownItem(
                    title = stringResource(R.string.status_bar_variant_chapter_title),
                    selectedValue = settings.chapterTitleVariant,
                    options = ChapterTitleVariant.entries,
                    onOptionSelected = { onAction(StatusBarAction.SetChapterTitleVariant(it)) },
                    labelProvider = { variant ->
                        when (variant) {
                            ChapterTitleVariant.TitleOnly -> stringResource(R.string.status_bar_chapter_title_only)
                            ChapterTitleVariant.TitleAndChapterPages -> stringResource(R.string.status_bar_chapter_title_with_pages)
                        }
                    }
                )
            }

            // 时间与电量显示形态
            item(key = "timeBatteryVariant") {
                SegmentedDropdownItem(
                    title = stringResource(R.string.status_bar_variant_time_battery),
                    selectedValue = settings.timeBatteryVariant,
                    options = TimeBatteryVariant.entries,
                    onOptionSelected = { onAction(StatusBarAction.SetTimeBatteryVariant(it)) },
                    labelProvider = { variant ->
                        when (variant) {
                            TimeBatteryVariant.TimeAndIcon -> stringResource(R.string.status_bar_time_battery_time_and_icon)
                            TimeBatteryVariant.TimeAndPercentage -> stringResource(R.string.status_bar_time_battery_time_and_percentage)
                            TimeBatteryVariant.TimeAndIconAndPercentage -> stringResource(R.string.status_bar_time_battery_time_and_icon_percentage)
                            TimeBatteryVariant.TimeOnly -> stringResource(R.string.status_bar_time_battery_time_only)
                            TimeBatteryVariant.IconOnly -> stringResource(R.string.status_bar_time_battery_icon_only)
                            TimeBatteryVariant.PercentageOnly -> stringResource(R.string.status_bar_time_battery_percentage_only)
                        }
                    }
                )
            }

            // 进度显示格式
            item(key = "progressVariant") {
                SegmentedDropdownItem(
                    title = stringResource(R.string.status_bar_variant_progress),
                    selectedValue = settings.progressVariant,
                    options = ProgressVariant.entries,
                    onOptionSelected = { onAction(StatusBarAction.SetProgressVariant(it)) },
                    labelProvider = { variant ->
                        when (variant) {
                            ProgressVariant.TotalPercentage -> stringResource(R.string.status_bar_progress_total_percentage)
                            ProgressVariant.TotalChapters -> stringResource(R.string.status_bar_progress_total_chapters)
                            ProgressVariant.StandardPages -> stringResource(R.string.status_bar_progress_standard_pages)
                        }
                    }
                )
            }

            // 单页标准字数滑块 (仅在选择标准参考页时平滑展开)
            if (settings.progressVariant == ProgressVariant.StandardPages) {
                item(key = "standardPageChars") {
                    SegmentedSliderItem(
                        title = stringResource(R.string.status_bar_standard_page_chars),
                        valueBadgeText = stringResource(R.string.status_bar_standard_page_chars_val, settings.standardPageCharCount),
                        value = settings.standardPageCharCount.toFloat(),
                        onValueChange = { onAction(StatusBarAction.SetStandardPageCharCount(it.roundToInt())) },
                        valueRange = 300f..2000f,
                        defaultValue = defaultSettings.standardPageCharCount.toFloat(),
                        steps = 33,
                        minLabel = stringResource(R.string.status_bar_standard_page_chars_min),
                        maxLabel = stringResource(R.string.status_bar_standard_page_chars_max)
                    )
                }
            }
        }

        // -------------------------------------------------------------
        // C. 全局样式配置
        // -------------------------------------------------------------
        SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
            // 状态栏字号滑块
            item(key = "fontSize") {
                SegmentedSliderItem(
                    title = stringResource(R.string.status_bar_font_size),
                    valueBadgeText = stringResource(R.string.status_bar_font_size_val, settings.statusBarFontSizeSp.roundToInt()),
                    value = settings.statusBarFontSizeSp,
                    onValueChange = { onAction(StatusBarAction.SetStatusBarFontSize(it.roundToInt().toFloat())) },
                    valueRange = 10f..14f,
                    defaultValue = defaultSettings.statusBarFontSizeSp,
                    steps = 3,
                    minLabel = stringResource(R.string.status_bar_font_size_min),
                    maxLabel = stringResource(R.string.status_bar_font_size_max)
                )
            }

            // 弱化防打扰开关
            item(key = "dimmed") {
                SegmentedSwitchItem(
                    title = stringResource(R.string.status_bar_dimmed),
                    subtitle = stringResource(R.string.status_bar_dimmed_desc),
                    checked = settings.statusBarDimmed,
                    onCheckedChange = { onAction(StatusBarAction.SetStatusBarDimmed(it)) }
                )
            }
        }
    }
}

/**
 * 模拟微缩视口画板
 */
@Composable
private fun ViewportMockupCanvas(
    settings: ReadingSettings,
    activeSlotForPicker: StatusBarSlot?,
    onRemoveComponent: (StatusBarSlot) -> Unit,
    onSlotClick: (StatusBarSlot) -> Unit,
    onDismissPicker: () -> Unit,
    onSelectPickerComponent: (StatusBarSlot, StatusBarComponent?) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1.25f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // 页眉行 (Header: Left, Center, Right)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SlotTargetBox(
                    slot = StatusBarSlot.HeaderLeft,
                    component = settings.headerLeftComponent,
                    slotAlignment = Alignment.CenterStart,
                    settings = settings,
                    isPickerActive = (activeSlotForPicker == StatusBarSlot.HeaderLeft),
                    onRemove = { onRemoveComponent(StatusBarSlot.HeaderLeft) },
                    onClick = { onSlotClick(StatusBarSlot.HeaderLeft) },
                    onDismissPicker = onDismissPicker,
                    onSelectPickerComponent = { comp -> onSelectPickerComponent(StatusBarSlot.HeaderLeft, comp) },
                    modifier = Modifier.weight(1f)
                )
                SlotTargetBox(
                    slot = StatusBarSlot.HeaderCenter,
                    component = settings.headerCenterComponent,
                    slotAlignment = Alignment.Center,
                    settings = settings,
                    isPickerActive = (activeSlotForPicker == StatusBarSlot.HeaderCenter),
                    onRemove = { onRemoveComponent(StatusBarSlot.HeaderCenter) },
                    onClick = { onSlotClick(StatusBarSlot.HeaderCenter) },
                    onDismissPicker = onDismissPicker,
                    onSelectPickerComponent = { comp -> onSelectPickerComponent(StatusBarSlot.HeaderCenter, comp) },
                    modifier = Modifier.weight(1f)
                )
                SlotTargetBox(
                    slot = StatusBarSlot.HeaderRight,
                    component = settings.headerRightComponent,
                    slotAlignment = Alignment.CenterEnd,
                    settings = settings,
                    isPickerActive = (activeSlotForPicker == StatusBarSlot.HeaderRight),
                    onRemove = { onRemoveComponent(StatusBarSlot.HeaderRight) },
                    onClick = { onSlotClick(StatusBarSlot.HeaderRight) },
                    onDismissPicker = onDismissPicker,
                    onSelectPickerComponent = { comp -> onSelectPickerComponent(StatusBarSlot.HeaderRight, comp) },
                    modifier = Modifier.weight(1f)
                )
            }

            // 中间骨架预览线
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(2.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                    modifier = Modifier
                        .fillMaxWidth(0.92f)
                        .height(8.dp)
                ) {}
                Surface(
                    shape = RoundedCornerShape(2.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                    modifier = Modifier
                        .fillMaxWidth(0.85f)
                        .height(8.dp)
                ) {}
                Surface(
                    shape = RoundedCornerShape(2.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                    modifier = Modifier
                        .fillMaxWidth(0.96f)
                        .height(8.dp)
                ) {}
                Surface(
                    shape = RoundedCornerShape(2.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                    modifier = Modifier
                        .fillMaxWidth(0.65f)
                        .height(8.dp)
                ) {}
            }

            // 页脚行 (Footer: Left, Center, Right)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SlotTargetBox(
                    slot = StatusBarSlot.FooterLeft,
                    component = settings.footerLeftComponent,
                    slotAlignment = Alignment.CenterStart,
                    settings = settings,
                    isPickerActive = (activeSlotForPicker == StatusBarSlot.FooterLeft),
                    onRemove = { onRemoveComponent(StatusBarSlot.FooterLeft) },
                    onClick = { onSlotClick(StatusBarSlot.FooterLeft) },
                    onDismissPicker = onDismissPicker,
                    onSelectPickerComponent = { comp -> onSelectPickerComponent(StatusBarSlot.FooterLeft, comp) },
                    modifier = Modifier.weight(1f)
                )
                SlotTargetBox(
                    slot = StatusBarSlot.FooterCenter,
                    component = settings.footerCenterComponent,
                    slotAlignment = Alignment.Center,
                    settings = settings,
                    isPickerActive = (activeSlotForPicker == StatusBarSlot.FooterCenter),
                    onRemove = { onRemoveComponent(StatusBarSlot.FooterCenter) },
                    onClick = { onSlotClick(StatusBarSlot.FooterCenter) },
                    onDismissPicker = onDismissPicker,
                    onSelectPickerComponent = { comp -> onSelectPickerComponent(StatusBarSlot.FooterCenter, comp) },
                    modifier = Modifier.weight(1f)
                )
                SlotTargetBox(
                    slot = StatusBarSlot.FooterRight,
                    component = settings.footerRightComponent,
                    slotAlignment = Alignment.CenterEnd,
                    settings = settings,
                    isPickerActive = (activeSlotForPicker == StatusBarSlot.FooterRight),
                    onRemove = { onRemoveComponent(StatusBarSlot.FooterRight) },
                    onClick = { onSlotClick(StatusBarSlot.FooterRight) },
                    onDismissPicker = onDismissPicker,
                    onSelectPickerComponent = { comp -> onSelectPickerComponent(StatusBarSlot.FooterRight, comp) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * 视口内的槽位目标盒 (Slot Target Box)
 */
@Composable
private fun SlotTargetBox(
    slot: StatusBarSlot,
    component: StatusBarComponent?,
    slotAlignment: Alignment,
    settings: ReadingSettings,
    isPickerActive: Boolean,
    onRemove: () -> Unit,
    onClick: () -> Unit,
    onDismissPicker: () -> Unit,
    onSelectPickerComponent: (StatusBarComponent?) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = slotAlignment,
        modifier = modifier.height(38.dp)
    ) {
        if (component != null) {
            ComponentChip(
                component = component,
                chapterTitleVariant = settings.chapterTitleVariant,
                progressVariant = settings.progressVariant,
                timeBatteryVariant = settings.timeBatteryVariant,
                standardPageCharCount = settings.standardPageCharCount,
                onRemove = onRemove,
                onClick = onClick,
                fontSizeSp = settings.statusBarFontSizeSp,
                isDimmed = settings.statusBarDimmed,
                modifier = if (component == StatusBarComponent.ChapterTitle) Modifier.fillMaxWidth() else Modifier
            )
        } else {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color.Transparent,
                border = BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onClick)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.status_bar_editor_empty_slot),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                    )
                }
            }
        }

        if (isPickerActive) {
            SlotPickerMenu(
                slot = slot,
                currentOccupant = component,
                availableComponents = StatusBarComponent.entries,
                onDismiss = onDismissPicker,
                onSelectComponent = onSelectPickerComponent
            )
        }
    }
}

/**
 * 槽位已分配组件胶囊 (Component Chip)
 */
@Composable
private fun ComponentChip(
    component: StatusBarComponent,
    onRemove: () -> Unit,
    onClick: () -> Unit,
    chapterTitleVariant: ChapterTitleVariant = ChapterTitleVariant.TitleOnly,
    progressVariant: ProgressVariant = ProgressVariant.TotalPercentage,
    timeBatteryVariant: TimeBatteryVariant = TimeBatteryVariant.TimeAndIcon,
    standardPageCharCount: Int = 800,
    fontSizeSp: Float = 11f,
    isDimmed: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = PillShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)
        ),
        modifier = modifier
            .clip(PillShape)
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            val contentColor = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = if (isDimmed) 0.65f else 1f)
            val textStyle = MaterialTheme.typography.labelSmall.copy(fontSize = fontSizeSp.sp)

            if (component == StatusBarComponent.TimeAndBattery) {
                val sampleTime = remember { getFormattedTime() }
                when (timeBatteryVariant) {
                    TimeBatteryVariant.TimeAndIcon -> {
                        Text(
                            text = sampleTime,
                            style = textStyle,
                            fontWeight = FontWeight.Medium,
                            color = contentColor,
                            maxLines = 1
                        )
                        MicroBatteryIcon(
                            level = 85,
                            isCharging = false,
                            color = contentColor
                        )
                    }
                    TimeBatteryVariant.TimeAndPercentage -> {
                        Text(
                            text = "$sampleTime 85%",
                            style = textStyle,
                            fontWeight = FontWeight.Medium,
                            color = contentColor,
                            maxLines = 1
                        )
                    }
                    TimeBatteryVariant.TimeAndIconAndPercentage -> {
                        Text(
                            text = sampleTime,
                            style = textStyle,
                            fontWeight = FontWeight.Medium,
                            color = contentColor,
                            maxLines = 1
                        )
                        MicroBatteryIcon(
                            level = 85,
                            isCharging = false,
                            color = contentColor
                        )
                        Text(
                            text = "85%",
                            style = textStyle,
                            fontWeight = FontWeight.Medium,
                            color = contentColor,
                            maxLines = 1
                        )
                    }
                    TimeBatteryVariant.TimeOnly -> {
                        Text(
                            text = sampleTime,
                            style = textStyle,
                            fontWeight = FontWeight.Medium,
                            color = contentColor,
                            maxLines = 1
                        )
                    }
                    TimeBatteryVariant.IconOnly -> {
                        MicroBatteryIcon(
                            level = 85,
                            isCharging = false,
                            color = contentColor
                        )
                    }
                    TimeBatteryVariant.PercentageOnly -> {
                        Text(
                            text = "85%",
                            style = textStyle,
                            fontWeight = FontWeight.Medium,
                            color = contentColor,
                            maxLines = 1
                        )
                    }
                }
            } else {
                Icon(
                    imageVector = component.icon(),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = if (component == StatusBarComponent.ChapterTitle) {
                        val sample = stringResource(R.string.status_bar_sample_chapter)
                        if (chapterTitleVariant == ChapterTitleVariant.TitleAndChapterPages) {
                            "$sample · 1/62"
                        } else {
                            sample
                        }
                    } else {
                        when (progressVariant) {
                            ProgressVariant.TotalPercentage -> "35.2%"
                            ProgressVariant.TotalChapters -> stringResource(R.string.status_bar_progress_chapters_val, 15, 120)
                            ProgressVariant.StandardPages -> {
                                val sampleChars = 360_000L
                                val safeCharsPerPage = standardPageCharCount.coerceAtLeast(100)
                                val sampleTotalPages = ((sampleChars + safeCharsPerPage - 1) / safeCharsPerPage).toInt().coerceAtLeast(1)
                                val sampleCurrentPage = ((0.275f * sampleTotalPages).toInt() + 1).coerceIn(1, sampleTotalPages)
                                stringResource(R.string.status_bar_progress_standard_pages_val, sampleCurrentPage, sampleTotalPages)
                            }
                        }
                    },
                    style = textStyle,
                    fontWeight = FontWeight.Medium,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (component == StatusBarComponent.ChapterTitle) Modifier.weight(1f, fill = false) else Modifier
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onRemove)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.status_bar_editor_clear_slot),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.size(11.dp)
                )
            }
        }
    }
}

/**
 * 槽位快速选配菜单
 */
@Composable
private fun SlotPickerMenu(
    slot: StatusBarSlot,
    currentOccupant: StatusBarComponent?,
    availableComponents: List<StatusBarComponent>,
    onDismiss: () -> Unit,
    onSelectComponent: (StatusBarComponent?) -> Unit
) {
    DropdownMenu(
        expanded = true,
        onDismissRequest = onDismiss
    ) {
        if (currentOccupant != null) {
            DropdownMenuItem(
                text = {
                    Text(
                        text = stringResource(R.string.status_bar_editor_clear_slot),
                        color = MaterialTheme.colorScheme.error
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                },
                onClick = { onSelectComponent(null) }
            )
        }

        availableComponents.forEach { component ->
            val isSelected = (component == currentOccupant)
            DropdownMenuItem(
                text = {
                    Text(
                        text = component.displayName(),
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = component.icon(),
                        contentDescription = null,
                        tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                },
                onClick = { onSelectComponent(component) }
            )
        }
    }
}

@Composable
private fun StatusBarComponent.displayName(): String = when (this) {
    StatusBarComponent.ChapterTitle -> stringResource(R.string.status_bar_component_chapter_title)
    StatusBarComponent.ReadingProgress -> stringResource(R.string.status_bar_component_reading_progress)
    StatusBarComponent.TimeAndBattery -> stringResource(R.string.status_bar_component_time_battery)
}

private fun StatusBarComponent.icon(): ImageVector = when (this) {
    StatusBarComponent.ChapterTitle -> Icons.AutoMirrored.Filled.MenuBook
    StatusBarComponent.ReadingProgress -> Icons.Default.QueryStats
    StatusBarComponent.TimeAndBattery -> Icons.Default.BatteryFull
}

@Preview(name = "Reader Status Bar Content Preview", showBackground = true)
@Composable
private fun ReaderStatusBarContentPreview() {
    AperireTheme {
        ReaderStatusBarContent(
            settings = ReadingSettings(),
            onAction = {}
        )
    }
}
