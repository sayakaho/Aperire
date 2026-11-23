package com.dollchestra.aperire.ui.reader.settings

import com.dollchestra.aperire.ui.reader.rememberBuiltInReaderThemes
import com.dollchestra.aperire.ui.reader.chrome.StatusBarSlotPreview

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuItemVariant
import com.dollchestra.aperire.ui.designsystem.kit.AperirePopoverMenu
import com.dollchestra.aperire.ui.designsystem.kit.PopoverAlignment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.ChapterTitleVariant
import com.dollchestra.aperire.domain.reader.ProgressVariant
import com.dollchestra.aperire.domain.reader.ReaderThemeItem
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.domain.reader.StatusBarComponent
import com.dollchestra.aperire.domain.reader.StatusBarSlot
import com.dollchestra.aperire.domain.reader.TimeBatteryVariant
import com.dollchestra.aperire.domain.reader.WritingMode
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.ColorPickerDialog
import com.dollchestra.aperire.ui.designsystem.kit.DockScrollToTopController
import com.dollchestra.aperire.ui.designsystem.kit.DockScrollToTopEffect
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSliderItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.settingsSections
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.parseHexColor
import com.dollchestra.aperire.ui.designsystem.theme.toHex
import kotlin.math.roundToInt

// region 1. 入口与配置契约

private val AllStatusBarComponents = StatusBarComponent.entries

private val HeaderSlots = listOf(
    StatusBarSlot.HeaderLeft to Alignment.CenterStart,
    StatusBarSlot.HeaderCenter to Alignment.Center,
    StatusBarSlot.HeaderRight to Alignment.CenterEnd
)

private val FooterSlots = listOf(
    StatusBarSlot.FooterLeft to Alignment.CenterStart,
    StatusBarSlot.FooterCenter to Alignment.Center,
    StatusBarSlot.FooterRight to Alignment.CenterEnd
)

@Composable
fun ReaderPageThemeSettings(
    viewModel: ReaderSettingsViewModel = viewModel(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier,
    scrollToTopController: DockScrollToTopController? = null,
    onScrollRemainingPx: (Float) -> Unit = {},
) {
    val settings by viewModel.settings.collectAsState()

    PageThemeSettingsContent(
        settings = settings,
        onAction = viewModel::onPageThemeAction,
        contentPadding = contentPadding,
        modifier = modifier,
        scrollToTopController = scrollToTopController,
        onScrollRemainingPx = onScrollRemainingPx,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PageThemeSettingsContent(
    settings: ReadingSettings,
    onAction: (PageThemeAction) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier,
    scrollToTopController: DockScrollToTopController? = null,
    onScrollRemainingPx: (Float) -> Unit = {},
) {
    val listState = rememberLazyListState()
    DockScrollToTopEffect(
        controller = scrollToTopController,
        listState = listState,
        onRemainingDistancePx = onScrollRemainingPx,
    )

    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val builtInThemes = rememberBuiltInReaderThemes()
    val allThemes = remember(builtInThemes, settings.customThemes) { settings.customThemes + builtInThemes }
    val defaultBuiltInTheme = builtInThemes.firstOrNull { it.id.equals(ReadingSettings.DEFAULT_THEME_ID, ignoreCase = true) } ?: builtInThemes.first()
    val currentTheme = allThemes.find { it.id.equals(settings.selectedThemeId, ignoreCase = true) } ?: defaultBuiltInTheme
    val isBuiltIn = currentTheme.isBuiltIn

    var activeSlotForPicker by remember { mutableStateOf<StatusBarSlot?>(null) }
    var nameDraft by remember(currentTheme.id) { mutableStateOf(currentTheme.name) }
    LaunchedEffect(currentTheme.name) {
        if (nameDraft != currentTheme.name) {
            nameDraft = currentTheme.name
        }
    }

    fun updateThemeColors(newLightBg: String, newLightText: String, newDarkBg: String, newDarkText: String) {
        if (isBuiltIn) return
        onAction(
            PageThemeAction.UpdateThemeColors(
                themeId = currentTheme.id,
                lightBg = newLightBg,
                lightText = newLightText,
                darkBg = newDarkBg,
                darkText = newDarkText
            )
        )
    }

    val modes = remember { DarkModePreference.entries }

    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.Top,
        modifier = modifier.fillMaxSize()
    ) {
        settingsSections {
            // --- 1. 阅读器主题与外观 ---
            section(
                keyPrefix = "reader_theme",
                titleRes = R.string.reader_settings_reader_theme
            ) {
                block(key = "preset_carousel") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceBright,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(vertical = 18.dp, horizontal = 16.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clickable {
                                        val newIndex = settings.customThemes.size + 1
                                        val newId = "custom_${System.currentTimeMillis()}"
                                        val defaultName = context.getString(R.string.reader_settings_theme_custom_preset_default_name, newIndex)
                                        val newTheme = ReaderThemeItem(
                                            id = newId,
                                            name = defaultName,
                                            isBuiltIn = false,
                                            lightBgHex = currentTheme.lightBgHex,
                                            lightTextHex = currentTheme.lightTextHex,
                                            darkBgHex = currentTheme.darkBgHex,
                                            darkTextHex = currentTheme.darkTextHex
                                        )
                                        onAction(PageThemeAction.AddCustomTheme(newTheme))
                                    }
                                    .padding(4.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .border(
                                            width = 1.5.dp,
                                            color = MaterialTheme.colorScheme.outlineVariant,
                                            shape = CircleShape
                                        )
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = stringResource(R.string.reader_settings_theme_add_preset),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = stringResource(R.string.reader_settings_theme_add_preset),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            allThemes.forEach { theme ->
                                ThemePresetCircleItem(
                                    theme = theme,
                                    isSelected = theme.id.equals(settings.selectedThemeId, ignoreCase = true),
                                    onClick = { onAction(PageThemeAction.SelectTheme(theme.id)) }
                                )
                            }
                        }
                    }
                }

                segmentedGroup(key = "details") {
                    item(key = "themeName") {
                        ExpressiveSegmentedListItem(
                            onClick = {},
                            content = {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = stringResource(R.string.reader_settings_theme_preset_name),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Surface(
                                        shape = PillShape,
                                        color = if (isBuiltIn) {
                                            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHighest
                                        },
                                        border = BorderStroke(
                                            width = 1.dp,
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(38.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.CenterStart,
                                            modifier = Modifier.padding(horizontal = 10.dp)
                                        ) {
                                            BasicTextField(
                                                value = if (isBuiltIn) currentTheme.name else nameDraft,
                                                onValueChange = { newName ->
                                                    if (!isBuiltIn) {
                                                        nameDraft = newName
                                                    }
                                                },
                                                readOnly = isBuiltIn,
                                                textStyle = TextStyle(
                                                    fontFamily = FontFamily.Default,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = if (isBuiltIn) {
                                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurface
                                                    }
                                                ),
                                                singleLine = true,
                                                cursorBrush = if (isBuiltIn) SolidColor(Color.Transparent) else SolidColor(MaterialTheme.colorScheme.primary),
                                                keyboardActions = KeyboardActions(
                                                    onDone = {
                                                        val trimmed = nameDraft.trim()
                                                        if (!isBuiltIn && trimmed.isNotBlank() && trimmed != currentTheme.name) {
                                                            onAction(PageThemeAction.RenameCustomTheme(currentTheme.id, trimmed))
                                                        }
                                                        focusManager.clearFocus()
                                                    }
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .onFocusChanged { focusState ->
                                                        if (!focusState.isFocused && !isBuiltIn) {
                                                            val trimmed = nameDraft.trim()
                                                            if (trimmed.isNotBlank() && trimmed != currentTheme.name) {
                                                                onAction(PageThemeAction.RenameCustomTheme(currentTheme.id, trimmed))
                                                            }
                                                        }
                                                    }
                                            )
                                        }
                                    }
                                }
                            },
                            trailingContent = {
                                IconButton(
                                    onClick = {
                                        if (!isBuiltIn) {
                                            onAction(
                                                PageThemeAction.DeleteCustomTheme(
                                                    themeId = currentTheme.id,
                                                    fallbackThemeId = defaultBuiltInTheme.id
                                                )
                                            )
                                        }
                                    },
                                    enabled = !isBuiltIn
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = stringResource(R.string.reader_settings_theme_delete_preset),
                                        tint = if (!isBuiltIn) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
                                        }
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    item(key = "lightBg") {
                        ColorSettingSegmentedItem(
                            title = stringResource(R.string.reader_settings_color_light_bg),
                            themeId = currentTheme.id,
                            hexColor = currentTheme.lightBgHex,
                            onHexColorChange = { updateThemeColors(it, currentTheme.lightTextHex, currentTheme.darkBgHex, currentTheme.darkTextHex) },
                            enabled = !isBuiltIn
                        )
                    }

                    item(key = "lightText") {
                        ColorSettingSegmentedItem(
                            title = stringResource(R.string.reader_settings_color_light_text),
                            themeId = currentTheme.id,
                            hexColor = currentTheme.lightTextHex,
                            onHexColorChange = { updateThemeColors(currentTheme.lightBgHex, it, currentTheme.darkBgHex, currentTheme.darkTextHex) },
                            enabled = !isBuiltIn
                        )
                    }

                    item(key = "darkBg") {
                        ColorSettingSegmentedItem(
                            title = stringResource(R.string.reader_settings_color_dark_bg),
                            themeId = currentTheme.id,
                            hexColor = currentTheme.darkBgHex,
                            onHexColorChange = { updateThemeColors(currentTheme.lightBgHex, currentTheme.lightTextHex, it, currentTheme.darkTextHex) },
                            enabled = !isBuiltIn
                        )
                    }

                    item(key = "darkText") {
                        ColorSettingSegmentedItem(
                            title = stringResource(R.string.reader_settings_color_dark_text),
                            themeId = currentTheme.id,
                            hexColor = currentTheme.darkTextHex,
                            onHexColorChange = { updateThemeColors(currentTheme.lightBgHex, currentTheme.lightTextHex, currentTheme.darkBgHex, it) },
                            enabled = !isBuiltIn
                        )
                    }
                }

                block(key = "mode_selector") {
                    ButtonGroup(
                        items = modes,
                        selectedItem = settings.themeMode,
                        onItemSelected = { onAction(PageThemeAction.SelectThemeMode(it)) },
                        itemIcon = { mode ->
                            when (mode) {
                                DarkModePreference.System -> Icons.Default.BrightnessAuto
                                DarkModePreference.Light -> Icons.Default.LightMode
                                DarkModePreference.Dark -> Icons.Default.DarkMode
                            }
                        },
                        itemLabel = { stringResource(it.labelRes) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // --- 2. 排版方向 ---
            section(keyPrefix = "writing_mode") {
                segmentedGroup(key = "direction") {
                    item(key = "writingMode") {
                        SegmentedDropdownItem(
                            title = stringResource(R.string.reader_settings_writing_mode),
                            selectedValue = settings.writingMode,
                            options = WritingMode.entries,
                            onOptionSelected = { onAction(PageThemeAction.SelectWritingMode(it)) },
                            labelProvider = { mode ->
                                when (mode) {
                                    WritingMode.Auto -> stringResource(R.string.reader_settings_writing_mode_auto)
                                    WritingMode.Horizontal -> stringResource(R.string.reader_settings_writing_mode_horizontal)
                                    WritingMode.VerticalRtl -> stringResource(R.string.reader_settings_writing_mode_vertical_rtl)
                                }
                            }
                        )
                    }
                }
            }

            // --- 3. 页面边距 ---
            section(
                keyPrefix = "page_margins",
                titleRes = R.string.reader_settings_section_page_margins
            ) {
                segmentedGroup(key = "sliders") {
                    item(key = "marginTop") {
                        SegmentedSliderItem(
                            title = stringResource(R.string.reader_settings_margin_top),
                            valueBadgeText = stringResource(R.string.reader_settings_margin_val, settings.pagePaddingTopDp.toInt()),
                            value = settings.pagePaddingTopDp,
                            onValueChange = { onAction(PageThemeAction.SetMarginTopDp(it)) },
                            onValueChangeFinished = { onAction(PageThemeAction.CommitPageMarginsChanges) },
                            valueRange = 12f..64f,
                            step = 2f,
                            defaultValue = ReadingSettings.DEFAULT.pagePaddingTopDp,
                            minLabel = stringResource(R.string.reader_settings_margin_vertical_min),
                            maxLabel = stringResource(R.string.reader_settings_margin_vertical_max)
                        )
                    }

                    item(key = "marginBottom") {
                        SegmentedSliderItem(
                            title = stringResource(R.string.reader_settings_margin_bottom),
                            valueBadgeText = stringResource(R.string.reader_settings_margin_val, settings.pagePaddingBottomDp.toInt()),
                            value = settings.pagePaddingBottomDp,
                            onValueChange = { onAction(PageThemeAction.SetMarginBottomDp(it)) },
                            onValueChangeFinished = { onAction(PageThemeAction.CommitPageMarginsChanges) },
                            valueRange = 12f..64f,
                            step = 2f,
                            defaultValue = ReadingSettings.DEFAULT.pagePaddingBottomDp,
                            minLabel = stringResource(R.string.reader_settings_margin_vertical_min),
                            maxLabel = stringResource(R.string.reader_settings_margin_vertical_max)
                        )
                    }

                    item(key = "marginLeft") {
                        SegmentedSliderItem(
                            title = stringResource(R.string.reader_settings_margin_left),
                            valueBadgeText = stringResource(R.string.reader_settings_margin_val, settings.pagePaddingLeftDp.toInt()),
                            value = settings.pagePaddingLeftDp,
                            onValueChange = { onAction(PageThemeAction.SetMarginLeftDp(it)) },
                            onValueChangeFinished = { onAction(PageThemeAction.CommitPageMarginsChanges) },
                            valueRange = 8f..48f,
                            step = 2f,
                            defaultValue = ReadingSettings.DEFAULT.pagePaddingLeftDp,
                            minLabel = stringResource(R.string.reader_settings_margin_horizontal_min),
                            maxLabel = stringResource(R.string.reader_settings_margin_horizontal_max)
                        )
                    }

                    item(key = "marginRight") {
                        SegmentedSliderItem(
                            title = stringResource(R.string.reader_settings_margin_right),
                            valueBadgeText = stringResource(R.string.reader_settings_margin_val, settings.pagePaddingRightDp.toInt()),
                            value = settings.pagePaddingRightDp,
                            onValueChange = { onAction(PageThemeAction.SetMarginRightDp(it)) },
                            onValueChangeFinished = { onAction(PageThemeAction.CommitPageMarginsChanges) },
                            valueRange = 8f..48f,
                            step = 2f,
                            defaultValue = ReadingSettings.DEFAULT.pagePaddingRightDp,
                            minLabel = stringResource(R.string.reader_settings_margin_horizontal_min),
                            maxLabel = stringResource(R.string.reader_settings_margin_horizontal_max)
                        )
                    }
                }
            }

            // --- 3. 阅读状态栏与画布槽位 ---
            section(
                keyPrefix = "status_bar",
                header = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 6.dp, end = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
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
                            onClick = { onAction(PageThemeAction.ResetStatusBarSettings) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = stringResource(R.string.status_bar_editor_reset),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            ) {
                block(key = "mockup") {
                    ViewportMockupCanvas(
                        settings = settings,
                        activeSlotForPicker = activeSlotForPicker,
                        onSlotClick = { slot -> activeSlotForPicker = slot },
                        onDismissPicker = { activeSlotForPicker = null },
                        onSelectPickerComponent = { slot, comp ->
                            onAction(PageThemeAction.SetStatusBarSlot(slot, comp))
                            activeSlotForPicker = null
                        }
                    )
                }

                segmentedGroup(key = "variants") {
                    item(key = "chapterTitleVariant") {
                        SegmentedDropdownItem(
                            title = stringResource(R.string.status_bar_variant_chapter_title),
                            selectedValue = settings.chapterTitleVariant,
                            options = ChapterTitleVariant.entries,
                            onOptionSelected = { onAction(PageThemeAction.SetChapterTitleVariant(it)) },
                            labelProvider = { variant ->
                                when (variant) {
                                    ChapterTitleVariant.TitleOnly -> stringResource(R.string.status_bar_chapter_title_only)
                                    ChapterTitleVariant.TitleAndChapterPages -> stringResource(R.string.status_bar_chapter_title_with_pages)
                                }
                            }
                        )
                    }

                    item(key = "timeBatteryVariant") {
                        SegmentedDropdownItem(
                            title = stringResource(R.string.status_bar_variant_time_battery),
                            selectedValue = settings.timeBatteryVariant,
                            options = TimeBatteryVariant.entries,
                            onOptionSelected = { onAction(PageThemeAction.SetTimeBatteryVariant(it)) },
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

                    item(key = "progressVariant") {
                        SegmentedDropdownItem(
                            title = stringResource(R.string.status_bar_variant_progress),
                            selectedValue = settings.progressVariant,
                            options = ProgressVariant.entries,
                            onOptionSelected = { onAction(PageThemeAction.SetProgressVariant(it)) },
                            labelProvider = { variant ->
                                when (variant) {
                                    ProgressVariant.TotalPercentage -> stringResource(R.string.status_bar_progress_total_percentage)
                                    ProgressVariant.TotalChapters -> stringResource(R.string.status_bar_progress_total_chapters)
                                    ProgressVariant.StandardPages -> stringResource(R.string.status_bar_progress_standard_pages)
                                }
                            }
                        )
                    }

                    if (settings.progressVariant == ProgressVariant.StandardPages) {
                        item(key = "standardPageChars") {
                            SegmentedSliderItem(
                                title = stringResource(R.string.status_bar_standard_page_chars),
                                valueBadgeText = stringResource(R.string.status_bar_standard_page_chars_val, settings.standardPageCharCount),
                                value = settings.standardPageCharCount.toFloat(),
                                onValueChange = { onAction(PageThemeAction.SetStandardPageCharCount(it.toInt())) },
                                onValueChangeFinished = { onAction(PageThemeAction.CommitStatusBarChanges) },
                                valueRange = 300f..2000f,
                                step = 50f,
                                defaultValue = ReadingSettings.DEFAULT.standardPageCharCount.toFloat(),
                                minLabel = stringResource(R.string.status_bar_standard_page_chars_min),
                                maxLabel = stringResource(R.string.status_bar_standard_page_chars_max)
                            )
                        }
                    }
                }

                segmentedGroup(key = "typography") {
                    item(key = "fontSize") {
                        SegmentedSliderItem(
                            title = stringResource(R.string.status_bar_font_size),
                            valueBadgeText = stringResource(R.string.status_bar_font_size_val, settings.statusBarFontSizeSp.roundToInt()),
                            value = settings.statusBarFontSizeSp,
                            onValueChange = { onAction(PageThemeAction.SetStatusBarFontSize(it)) },
                            onValueChangeFinished = { onAction(PageThemeAction.CommitStatusBarChanges) },
                            valueRange = 10f..14f,
                            step = 1f,
                            defaultValue = ReadingSettings.DEFAULT.statusBarFontSizeSp,
                            minLabel = stringResource(R.string.status_bar_font_size_min),
                            maxLabel = stringResource(R.string.status_bar_font_size_max)
                        )
                    }

                    item(key = "dimmed") {
                        SegmentedSwitchItem(
                            title = stringResource(R.string.status_bar_dimmed),
                            subtitle = stringResource(R.string.status_bar_dimmed_desc),
                            checked = settings.statusBarDimmed,
                            onCheckedChange = { onAction(PageThemeAction.SetStatusBarDimmed(it)) }
                        )
                    }
                }
            }
        }
    }
}

// endregion

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ColorSettingSegmentedItem(
    title: String,
    themeId: String,
    hexColor: String,
    onHexColorChange: (String) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val color = remember(themeId, hexColor) { parseHexColor(hexColor) }
    var isPickerOpen by remember(themeId) { mutableStateOf(false) }
    var textInput by remember(themeId, hexColor) { mutableStateOf(hexColor) }

    val isHexValid = remember(textInput) {
        isValidHexColor(textInput)
    }

    ExpressiveSegmentedListItem(
        onClick = { if (enabled) isPickerOpen = true },
        content = {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
        },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (enabled) {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f)
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (!enabled) {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                        } else if (isHexValid || textInput.isEmpty()) {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.error
                        }
                    ),
                    modifier = Modifier
                        .width(86.dp)
                        .height(34.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) {
                        BasicTextField(
                            value = textInput,
                            onValueChange = { newText ->
                                if (enabled) {
                                    val filtered = newText.take(7).uppercase()
                                    textInput = filtered
                                    if (isValidHexColor(filtered)) {
                                        val parsed = parseHexColor(filtered.removePrefix("#"))
                                        onHexColorChange(parsed.toHex())
                                    }
                                }
                            },
                            readOnly = !enabled,
                            textStyle = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (enabled) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                }
                            ),
                            singleLine = true,
                            cursorBrush = if (enabled) SolidColor(MaterialTheme.colorScheme.primary) else SolidColor(Color.Transparent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = color,
                    border = BorderStroke(
                        1.5.dp,
                        if (enabled) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = enabled) { isPickerOpen = true }
                ) {}
            }
        },
        modifier = modifier.fillMaxWidth()
    )

    if (isPickerOpen) {
        ColorPickerDialog(
            title = title,
            initialColorHex = hexColor,
            onConfirm = { newHex ->
                onHexColorChange(newHex)
                isPickerOpen = false
            },
            onDismiss = { isPickerOpen = false }
        )
    }
}

// endregion

// region 3. 画布槽位与拾色器组件

@Composable
private fun ViewportMockupCanvas(
    settings: ReadingSettings,
    activeSlotForPicker: StatusBarSlot?,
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HeaderSlots.forEach { (slot, alignment) ->
                    SlotTargetBox(
                        slot = slot,
                        component = settings.getSlotComponent(slot),
                        slotAlignment = alignment,
                        settings = settings,
                        isPickerActive = (activeSlotForPicker == slot),
                        onClick = { onSlotClick(slot) },
                        onDismissPicker = onDismissPicker,
                        onSelectPickerComponent = { comp -> onSelectPickerComponent(slot, comp) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FooterSlots.forEach { (slot, alignment) ->
                    SlotTargetBox(
                        slot = slot,
                        component = settings.getSlotComponent(slot),
                        slotAlignment = alignment,
                        settings = settings,
                        isPickerActive = (activeSlotForPicker == slot),
                        onClick = { onSlotClick(slot) },
                        onDismissPicker = onDismissPicker,
                        onSelectPickerComponent = { comp -> onSelectPickerComponent(slot, comp) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun SlotTargetBox(
    slot: StatusBarSlot,
    component: StatusBarComponent?,
    slotAlignment: Alignment,
    settings: ReadingSettings,
    isPickerActive: Boolean,
    onClick: () -> Unit,
    onDismissPicker: () -> Unit,
    onSelectPickerComponent: (StatusBarComponent?) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = slotAlignment,
        modifier = modifier.height(36.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (component != null) {
                MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.35f)
            } else {
                Color.Transparent
            },
            border = BorderStroke(
                1.dp,
                if (component != null) {
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
                }
            ),
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onClick)
        ) {
            Box(
                contentAlignment = slotAlignment,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp)
            ) {
                if (component != null) {
                    StatusBarSlotPreview(
                        component = component,
                        settings = settings
                    )
                } else {
                    Text(
                        text = stringResource(R.string.status_bar_editor_empty_slot),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                    )
                }
            }
        }

        if (isPickerActive) {
            SlotPickerMenu(
                currentOccupant = component,
                onDismiss = onDismissPicker,
                onSelectComponent = onSelectPickerComponent
            )
        }
    }
}

@Composable
private fun SlotPickerMenu(
    currentOccupant: StatusBarComponent?,
    onDismiss: () -> Unit,
    onSelectComponent: (StatusBarComponent?) -> Unit
) {
    AperirePopoverMenu(
        expanded = true,
        onDismissRequest = onDismiss,
        alignment = PopoverAlignment.Center,
        width = 220.dp
    ) {
        if (currentOccupant != null) {
            AperireMenuItem(
                text = stringResource(R.string.status_bar_editor_clear_slot),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = null
                    )
                },
                variant = AperireMenuItemVariant.Destructive,
                onClick = { onSelectComponent(null) }
            )
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                modifier = Modifier.padding(vertical = 4.dp)
            )
        }

        AllStatusBarComponents.forEach { component ->
            val isSelected = (component == currentOccupant)
            AperireMenuItem(
                text = component.displayName(),
                selected = isSelected,
                leadingIcon = {
                    Icon(
                        imageVector = component.icon(),
                        contentDescription = null
                    )
                },
                onClick = { onSelectComponent(component) }
            )
        }
    }
}

// endregion

// region 5. 状态栏微组件、底层工具与预览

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

@Composable
private fun ThemePresetCircleItem(
    theme: ReaderThemeItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lightBg = remember(theme.id, theme.lightBgHex) { parseHexColor(theme.lightBgHex) }
    val lightText = remember(theme.id, theme.lightTextHex) { parseHexColor(theme.lightTextHex) }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(4.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(lightBg)
                .border(
                    width = if (isSelected) 3.dp else 1.dp,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    shape = CircleShape
                )
        ) {
            Text(
                text = stringResource(R.string.theme_sample_char),
                color = lightText,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = theme.name,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}

internal fun isValidHexColor(text: String): Boolean {
    val clean = text.trim().removePrefix("#")
    return clean.length == 6 && clean.toLongOrNull(16) != null
}

@Preview(name = "Page Theme Settings Preview", showBackground = true)
@Composable
private fun PageThemeSettingsContentPreview() {
    AperireTheme {
        PageThemeSettingsContent(
            settings = ReadingSettings(),
            onAction = {}
        )
    }
}

// endregion
