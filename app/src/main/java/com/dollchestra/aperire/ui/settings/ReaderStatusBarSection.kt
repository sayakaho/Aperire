package com.dollchestra.aperire.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.model.settings.ChapterTitleVariant
import com.dollchestra.aperire.domain.model.settings.ProgressVariant
import com.dollchestra.aperire.domain.model.settings.ReadingSettings
import com.dollchestra.aperire.domain.model.settings.StatusBarComponent
import com.dollchestra.aperire.domain.model.settings.StatusBarSlot
import com.dollchestra.aperire.domain.model.settings.TimeBatteryVariant
import com.dollchestra.aperire.ui.components.SegmentedDropdownItem
import com.dollchestra.aperire.ui.components.SegmentedGroup
import com.dollchestra.aperire.ui.components.SegmentedSliderItem
import com.dollchestra.aperire.ui.components.SegmentedSwitchItem
import com.dollchestra.aperire.ui.reader.shell.MicroBatteryIcon
import com.dollchestra.aperire.ui.reader.shell.getFormattedTime
import com.dollchestra.aperire.ui.theme.CardShape
import com.dollchestra.aperire.ui.theme.PillShape
import androidx.compose.ui.tooling.preview.Preview
import com.dollchestra.aperire.ui.theme.AperireTheme
import kotlin.math.roundToInt

sealed interface StatusBarAction {
    data class AssignComponentToSlot(
        val component: StatusBarComponent,
        val fromSlot: StatusBarSlot?,
        val targetSlot: StatusBarSlot?
    ) : StatusBarAction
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
    viewModel: ReaderSettingsViewModel,
    modifier: Modifier = Modifier
) {
    ReaderStatusBarContent(
        settings = settings,
        onAction = { action ->
            when (action) {
                is StatusBarAction.AssignComponentToSlot -> viewModel.assignComponentToSlot(
                    component = action.component,
                    fromSlot = action.fromSlot,
                    targetSlot = action.targetSlot
                )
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun ReaderStatusBarContent(
    settings: ReadingSettings,
    onAction: (StatusBarAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val defaultSettings = remember { ReadingSettings() }
    // 槽位全局坐标探测器（用于拖拽吸附判定）
    val slotBounds = remember { mutableStateMapOf<StatusBarSlot, Rect>() }

    // 全局悬浮拖拽状态与容器根坐标
    var draggingComponent by remember { mutableStateOf<StatusBarComponent?>(null) }
    var draggingFromSlot by remember { mutableStateOf<StatusBarSlot?>(null) }
    var dragFingerPosition by remember { mutableStateOf(Offset.Zero) }
    var dragTouchAnchor by remember { mutableStateOf(Offset.Zero) }
    var containerRootBounds by remember { mutableStateOf(Rect.Zero) }

    // 辅助插槽点击选单状态
    var activeSlotForPicker by remember { mutableStateOf<StatusBarSlot?>(null) }

    val density = LocalDensity.current
    val hitMarginPx = remember(density) { with(density) { 16.dp.toPx() } }
    val hoveredSlot = if (draggingComponent != null) {
        slotBounds.entries.firstOrNull { (_, rect) ->
            rect.inflate(hitMarginPx).contains(dragFingerPosition)
        }?.key
    } else null

    val finishDrag: () -> Unit = {
        val comp = draggingComponent
        val fromSlot = draggingFromSlot
        val targetSlot = slotBounds.entries.firstOrNull { (_, rect) ->
            rect.inflate(hitMarginPx).contains(dragFingerPosition)
        }?.key

        if (comp != null) {
            onAction(
                StatusBarAction.AssignComponentToSlot(
                    component = comp,
                    fromSlot = fromSlot,
                    targetSlot = targetSlot
                )
            )
        }
        draggingComponent = null
        draggingFromSlot = null
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { containerRootBounds = it.boundsInRoot() }
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxWidth()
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
                Text(
                    text = stringResource(R.string.status_bar_editor_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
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
            // A. 模拟视口画板 (所见即所得)
            // -------------------------------------------------------------
            ViewportMockupCanvas(
                settings = settings,
                draggingComponent = draggingComponent,
                draggingFromSlot = draggingFromSlot,
                hoveredSlot = hoveredSlot,
                activeSlotForPicker = activeSlotForPicker,
                onSlotBoundsCalculated = { slot, bounds ->
                    slotBounds[slot] = bounds
                },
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
                },
                onStartDragComponent = { component, slot, fingerPos, anchor ->
                    draggingComponent = component
                    draggingFromSlot = slot
                    dragFingerPosition = fingerPos
                    dragTouchAnchor = anchor
                },
                onDragComponent = { delta ->
                    dragFingerPosition += delta
                },
                onEndDragComponent = finishDrag
            )

            // -------------------------------------------------------------
            // B. 组件工具箱 (Component Toolbox)
            // -------------------------------------------------------------
            Surface(
                shape = CardShape,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.status_bar_editor_shelf_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        StatusBarComponent.entries.forEach { component ->
                            ComponentChip(
                                component = component,
                                isAssigned = false,
                                isDragging = (draggingComponent == component && draggingFromSlot == null),
                                onRemove = null,
                                onStartDrag = { fingerPos, anchor ->
                                    draggingComponent = component
                                    draggingFromSlot = null
                                    dragFingerPosition = fingerPos
                                    dragTouchAnchor = anchor
                                },
                                onDrag = { delta ->
                                    dragFingerPosition += delta
                                },
                                onEndDrag = finishDrag,
                                onClick = {
                                    val firstEmptySlot = listOf(
                                        StatusBarSlot.HeaderLeft, StatusBarSlot.HeaderCenter, StatusBarSlot.HeaderRight,
                                        StatusBarSlot.FooterLeft, StatusBarSlot.FooterCenter, StatusBarSlot.FooterRight
                                    ).firstOrNull { slot -> settings.getSlotComponent(slot) == null }
                                    if (firstEmptySlot != null) {
                                        onAction(StatusBarAction.SetStatusBarSlot(firstEmptySlot, component))
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // -------------------------------------------------------------
            // C. 组件显示形态配置 (SegmentedDropdownItem 常驻)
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
            // D. 全局样式配置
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

        // 全局拖拽浮动镜像 (Floating Ghost Chip)
        draggingComponent?.let { comp ->
            val localX = dragFingerPosition.x - containerRootBounds.left - dragTouchAnchor.x
            val localY = dragFingerPosition.y - containerRootBounds.top - dragTouchAnchor.y
            Surface(
                shape = PillShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                shadowElevation = 10.dp,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .offset {
                        IntOffset(localX.roundToInt(), localY.roundToInt())
                    }
                    .zIndex(999f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = comp.icon(),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = comp.displayName(),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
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
    draggingComponent: StatusBarComponent?,
    draggingFromSlot: StatusBarSlot?,
    hoveredSlot: StatusBarSlot?,
    activeSlotForPicker: StatusBarSlot?,
    onSlotBoundsCalculated: (StatusBarSlot, Rect) -> Unit,
    onRemoveComponent: (StatusBarSlot) -> Unit,
    onSlotClick: (StatusBarSlot) -> Unit,
    onDismissPicker: () -> Unit,
    onSelectPickerComponent: (StatusBarSlot, StatusBarComponent?) -> Unit,
    onStartDragComponent: (StatusBarComponent, StatusBarSlot, Offset, Offset) -> Unit,
    onDragComponent: (Offset) -> Unit,
    onEndDragComponent: () -> Unit,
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
                    isHovered = (hoveredSlot == StatusBarSlot.HeaderLeft),
                    isPickerActive = (activeSlotForPicker == StatusBarSlot.HeaderLeft),
                    draggingComponent = draggingComponent,
                    draggingFromSlot = draggingFromSlot,
                    onSlotBoundsCalculated = onSlotBoundsCalculated,
                    onRemove = { onRemoveComponent(StatusBarSlot.HeaderLeft) },
                    onClick = { onSlotClick(StatusBarSlot.HeaderLeft) },
                    onDismissPicker = onDismissPicker,
                    onSelectPickerComponent = { comp -> onSelectPickerComponent(StatusBarSlot.HeaderLeft, comp) },
                    onStartDrag = onStartDragComponent,
                    onDrag = onDragComponent,
                    onEndDrag = onEndDragComponent,
                    modifier = Modifier.weight(1f)
                )
                SlotTargetBox(
                    slot = StatusBarSlot.HeaderCenter,
                    component = settings.headerCenterComponent,
                    slotAlignment = Alignment.Center,
                    settings = settings,
                    isHovered = (hoveredSlot == StatusBarSlot.HeaderCenter),
                    isPickerActive = (activeSlotForPicker == StatusBarSlot.HeaderCenter),
                    draggingComponent = draggingComponent,
                    draggingFromSlot = draggingFromSlot,
                    onSlotBoundsCalculated = onSlotBoundsCalculated,
                    onRemove = { onRemoveComponent(StatusBarSlot.HeaderCenter) },
                    onClick = { onSlotClick(StatusBarSlot.HeaderCenter) },
                    onDismissPicker = onDismissPicker,
                    onSelectPickerComponent = { comp -> onSelectPickerComponent(StatusBarSlot.HeaderCenter, comp) },
                    onStartDrag = onStartDragComponent,
                    onDrag = onDragComponent,
                    onEndDrag = onEndDragComponent,
                    modifier = Modifier.weight(1f)
                )
                SlotTargetBox(
                    slot = StatusBarSlot.HeaderRight,
                    component = settings.headerRightComponent,
                    slotAlignment = Alignment.CenterEnd,
                    settings = settings,
                    isHovered = (hoveredSlot == StatusBarSlot.HeaderRight),
                    isPickerActive = (activeSlotForPicker == StatusBarSlot.HeaderRight),
                    draggingComponent = draggingComponent,
                    draggingFromSlot = draggingFromSlot,
                    onSlotBoundsCalculated = onSlotBoundsCalculated,
                    onRemove = { onRemoveComponent(StatusBarSlot.HeaderRight) },
                    onClick = { onSlotClick(StatusBarSlot.HeaderRight) },
                    onDismissPicker = onDismissPicker,
                    onSelectPickerComponent = { comp -> onSelectPickerComponent(StatusBarSlot.HeaderRight, comp) },
                    onStartDrag = onStartDragComponent,
                    onDrag = onDragComponent,
                    onEndDrag = onEndDragComponent,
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
                    isHovered = (hoveredSlot == StatusBarSlot.FooterLeft),
                    isPickerActive = (activeSlotForPicker == StatusBarSlot.FooterLeft),
                    draggingComponent = draggingComponent,
                    draggingFromSlot = draggingFromSlot,
                    onSlotBoundsCalculated = onSlotBoundsCalculated,
                    onRemove = { onRemoveComponent(StatusBarSlot.FooterLeft) },
                    onClick = { onSlotClick(StatusBarSlot.FooterLeft) },
                    onDismissPicker = onDismissPicker,
                    onSelectPickerComponent = { comp -> onSelectPickerComponent(StatusBarSlot.FooterLeft, comp) },
                    onStartDrag = onStartDragComponent,
                    onDrag = onDragComponent,
                    onEndDrag = onEndDragComponent,
                    modifier = Modifier.weight(1f)
                )
                SlotTargetBox(
                    slot = StatusBarSlot.FooterCenter,
                    component = settings.footerCenterComponent,
                    slotAlignment = Alignment.Center,
                    settings = settings,
                    isHovered = (hoveredSlot == StatusBarSlot.FooterCenter),
                    isPickerActive = (activeSlotForPicker == StatusBarSlot.FooterCenter),
                    draggingComponent = draggingComponent,
                    draggingFromSlot = draggingFromSlot,
                    onSlotBoundsCalculated = onSlotBoundsCalculated,
                    onRemove = { onRemoveComponent(StatusBarSlot.FooterCenter) },
                    onClick = { onSlotClick(StatusBarSlot.FooterCenter) },
                    onDismissPicker = onDismissPicker,
                    onSelectPickerComponent = { comp -> onSelectPickerComponent(StatusBarSlot.FooterCenter, comp) },
                    onStartDrag = onStartDragComponent,
                    onDrag = onDragComponent,
                    onEndDrag = onEndDragComponent,
                    modifier = Modifier.weight(1f)
                )
                SlotTargetBox(
                    slot = StatusBarSlot.FooterRight,
                    component = settings.footerRightComponent,
                    slotAlignment = Alignment.CenterEnd,
                    settings = settings,
                    isHovered = (hoveredSlot == StatusBarSlot.FooterRight),
                    isPickerActive = (activeSlotForPicker == StatusBarSlot.FooterRight),
                    draggingComponent = draggingComponent,
                    draggingFromSlot = draggingFromSlot,
                    onSlotBoundsCalculated = onSlotBoundsCalculated,
                    onRemove = { onRemoveComponent(StatusBarSlot.FooterRight) },
                    onClick = { onSlotClick(StatusBarSlot.FooterRight) },
                    onDismissPicker = onDismissPicker,
                    onSelectPickerComponent = { comp -> onSelectPickerComponent(StatusBarSlot.FooterRight, comp) },
                    onStartDrag = onStartDragComponent,
                    onDrag = onDragComponent,
                    onEndDrag = onEndDragComponent,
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
    isHovered: Boolean,
    isPickerActive: Boolean,
    draggingComponent: StatusBarComponent?,
    draggingFromSlot: StatusBarSlot?,
    onSlotBoundsCalculated: (StatusBarSlot, Rect) -> Unit,
    onRemove: () -> Unit,
    onClick: () -> Unit,
    onDismissPicker: () -> Unit,
    onSelectPickerComponent: (StatusBarComponent?) -> Unit,
    onStartDrag: (StatusBarComponent, StatusBarSlot, Offset, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onEndDrag: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = slotAlignment,
        modifier = modifier
            .height(38.dp)
            .onGloballyPositioned { coords ->
                onSlotBoundsCalculated(slot, coords.boundsInRoot())
            }
    ) {
        if (component != null) {
            ComponentChip(
                component = component,
                isAssigned = true,
                chapterTitleVariant = settings.chapterTitleVariant,
                progressVariant = settings.progressVariant,
                timeBatteryVariant = settings.timeBatteryVariant,
                standardPageCharCount = settings.standardPageCharCount,
                isDragging = (draggingComponent == component && draggingFromSlot == slot),
                onRemove = onRemove,
                onStartDrag = { fingerPos, anchor -> onStartDrag(component, slot, fingerPos, anchor) },
                onDrag = onDrag,
                onEndDrag = onEndDrag,
                onClick = onClick,
                fontSizeSp = settings.statusBarFontSizeSp,
                isDimmed = settings.statusBarDimmed,
                modifier = if (component == StatusBarComponent.ChapterTitle) Modifier.fillMaxWidth() else Modifier
            )
        } else {
            // 空置槽位虚框 / 悬停高亮态
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isHovered) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else Color.Transparent,
                border = BorderStroke(
                    if (isHovered) 2.dp else 1.dp,
                    if (isHovered) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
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
                        color = if (isHovered) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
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
 * 可交互与拖拽的组件胶囊 (Component Chip)
 */
@Composable
private fun ComponentChip(
    component: StatusBarComponent,
    isAssigned: Boolean,
    onRemove: (() -> Unit)?,
    onStartDrag: ((fingerPos: Offset, anchor: Offset) -> Unit)?,
    onDrag: ((Offset) -> Unit)?,
    onEndDrag: (() -> Unit)?,
    onClick: () -> Unit,
    chapterTitleVariant: ChapterTitleVariant = ChapterTitleVariant.TitleOnly,
    progressVariant: ProgressVariant = ProgressVariant.TotalPercentage,
    timeBatteryVariant: TimeBatteryVariant = TimeBatteryVariant.TimeAndIcon,
    standardPageCharCount: Int = 800,
    fontSizeSp: Float = 11f,
    isDimmed: Boolean = false,
    isDragging: Boolean = false,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var chipRootBounds by remember { mutableStateOf(Rect.Zero) }

    val currentOnStartDrag by rememberUpdatedState(onStartDrag)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnEndDrag by rememberUpdatedState(onEndDrag)

    Surface(
        shape = PillShape,
        color = if (isAssigned) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            1.dp,
            if (isAssigned) MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .alpha(if (isDragging) 0.35f else 1f)
            .onGloballyPositioned { coords ->
                chipRootBounds = coords.boundsInRoot()
            }
            .pointerInput(component) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { localTouchOffset ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        val globalFingerPos = chipRootBounds.topLeft + localTouchOffset
                        currentOnStartDrag?.invoke(globalFingerPos, localTouchOffset)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        currentOnDrag?.invoke(dragAmount)
                    },
                    onDragEnd = {
                        currentOnEndDrag?.invoke()
                    },
                    onDragCancel = {
                        currentOnEndDrag?.invoke()
                    }
                )
            }
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            val contentColor = if (isAssigned) {
                MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = if (isDimmed) 0.65f else 1f)
            } else {
                MaterialTheme.colorScheme.onSurface
            }
            val textStyle = MaterialTheme.typography.labelSmall.copy(
                fontSize = if (isAssigned) fontSizeSp.sp else 11.sp
            )

            if (isAssigned && component == StatusBarComponent.TimeAndBattery) {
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
                    tint = if (isAssigned) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = if (isAssigned && component == StatusBarComponent.ChapterTitle) {
                        val sample = stringResource(R.string.status_bar_sample_chapter)
                        if (chapterTitleVariant == ChapterTitleVariant.TitleAndChapterPages) {
                            "$sample · 1/62"
                        } else {
                            sample
                        }
                    } else if (isAssigned && component == StatusBarComponent.ReadingProgress) {
                        when (progressVariant) {
                            ProgressVariant.TotalPercentage -> "35.2%"
                            ProgressVariant.TotalChapters -> "15 / 120 章"
                            ProgressVariant.StandardPages -> {
                                val sampleChars = 360_000L
                                val safeCharsPerPage = standardPageCharCount.coerceAtLeast(100)
                                val sampleTotalPages = ((sampleChars + safeCharsPerPage - 1) / safeCharsPerPage).toInt().coerceAtLeast(1)
                                val sampleCurrentPage = ((0.275f * sampleTotalPages).toInt() + 1).coerceIn(1, sampleTotalPages)
                                "P. $sampleCurrentPage / $sampleTotalPages 页"
                            }
                        }
                    } else {
                        component.displayName()
                    },
                    style = textStyle,
                    fontWeight = FontWeight.Medium,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (isAssigned && component == StatusBarComponent.ChapterTitle) Modifier.weight(1f, fill = false) else Modifier
                )
            }

            if (onRemove != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onRemove)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Remove",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.size(11.dp)
                    )
                }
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
