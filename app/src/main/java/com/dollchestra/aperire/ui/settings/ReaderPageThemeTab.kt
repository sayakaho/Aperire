package com.dollchestra.aperire.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LightMode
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
import com.dollchestra.aperire.domain.reader.StatusBarComponent
import com.dollchestra.aperire.domain.reader.StatusBarSlot
import com.dollchestra.aperire.domain.reader.TimeBatteryVariant
import com.dollchestra.aperire.ui.components.ButtonGroup
import com.dollchestra.aperire.ui.components.ButtonGroupItem
import com.dollchestra.aperire.ui.components.ColorPickerDialog
import com.dollchestra.aperire.ui.components.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.components.SectionHeader
import com.dollchestra.aperire.ui.components.SegmentedDropdownItem
import com.dollchestra.aperire.ui.components.SegmentedGroup
import com.dollchestra.aperire.ui.components.SegmentedSliderItem
import com.dollchestra.aperire.ui.components.SegmentedSwitchItem
import com.dollchestra.aperire.ui.reader.shell.MicroBatteryIcon
import com.dollchestra.aperire.ui.reader.shell.getFormattedTime
import com.dollchestra.aperire.ui.theme.AperireTheme
import com.dollchestra.aperire.ui.theme.CardShape
import com.dollchestra.aperire.ui.theme.PillShape
import com.dollchestra.aperire.ui.theme.parseHexColor
import com.dollchestra.aperire.ui.theme.rememberBuiltInReaderThemes
import com.dollchestra.aperire.ui.theme.toHex
import kotlin.math.roundToInt

private val AllStatusBarComponents = StatusBarComponent.entries

sealed interface PageThemeAction {
    data class AddCustomTheme(val theme: ReaderThemeItem) : PageThemeAction
    data class SelectTheme(val themeId: String) : PageThemeAction
    data class RenameCustomTheme(val themeId: String, val newName: String) : PageThemeAction
    data class DeleteCustomTheme(val themeId: String, val fallbackThemeId: String) : PageThemeAction
    data class UpdateThemeColors(
        val themeId: String,
        val lightBg: String,
        val lightText: String,
        val darkBg: String,
        val darkText: String
    ) : PageThemeAction
    data class ToggleThemeFollowSystem(val follow: Boolean) : PageThemeAction
    data class SetThemeManualDarkMode(val isDark: Boolean) : PageThemeAction
    data class SetMarginTopDp(val margin: Float) : PageThemeAction
    data class SetMarginBottomDp(val margin: Float) : PageThemeAction
    data class SetMarginLeftDp(val margin: Float) : PageThemeAction
    data class SetMarginRightDp(val margin: Float) : PageThemeAction
    data object CommitPageMarginsChanges : PageThemeAction
}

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
    data object CommitStatusBarChanges : StatusBarAction
}

@Composable
internal fun PageThemeSettingsSection(
    viewModel: ReaderSettingsViewModel = viewModel()
) {
    val settings by viewModel.settings.collectAsState()

    PageThemeSettingsContent(
        settings = settings,
        onAction = viewModel::onPageThemeAction,
        onStatusBarAction = viewModel::onStatusBarAction
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PageThemeSettingsContent(
    settings: ReadingSettings,
    onAction: (PageThemeAction) -> Unit,
    onStatusBarAction: (StatusBarAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val defaultSettings = remember { ReadingSettings() }
    val builtInThemes = rememberBuiltInReaderThemes()
    val allThemes = remember(builtInThemes, settings.customThemes) { settings.customThemes + builtInThemes }
    val currentTheme = allThemes.find { it.id.equals(settings.selectedThemeId, ignoreCase = true) } ?: builtInThemes[1]

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item {
            ThemeGalleryRowSection(
                customThemes = settings.customThemes,
                allThemes = allThemes,
                currentTheme = currentTheme,
                selectedThemeId = settings.selectedThemeId,
                onAction = onAction
            )
        }

        item {
            ThemePaletteCustomizerSection(
                currentTheme = currentTheme,
                fallbackThemeId = builtInThemes[1].id,
                onAction = onAction
            )
        }

        item {
            ThemeModeSection(
                followSystem = settings.themeFollowSystem,
                manualDarkMode = settings.themeManualDarkMode,
                onAction = onAction
            )
        }

        item {
            PageMarginsSection(
                settings = settings,
                defaultSettings = defaultSettings,
                onAction = onAction
            )
        }

        item {
            ReaderStatusBarSection(
                settings = settings,
                onAction = onStatusBarAction
            )
        }
    }
}

// =============================================================================
// 主题选择与调色分区
// =============================================================================

@Composable
private fun ThemeGalleryRowSection(
    customThemes: List<ReaderThemeItem>,
    allThemes: List<ReaderThemeItem>,
    currentTheme: ReaderThemeItem,
    selectedThemeId: String,
    onAction: (PageThemeAction) -> Unit
) {
    val context = LocalContext.current
    SectionHeader(title = stringResource(R.string.reader_settings_reader_theme))
    Surface(
        shape = CardShape,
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
                        val newIndex = customThemes.size + 1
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
                val isSelected = theme.id.equals(selectedThemeId, ignoreCase = true)
                val lightBg = remember(theme.lightBgHex) { parseHexColor(theme.lightBgHex) }
                val lightText = remember(theme.lightTextHex) { parseHexColor(theme.lightTextHex) }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clickable { onAction(PageThemeAction.SelectTheme(theme.id)) }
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
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ThemePaletteCustomizerSection(
    currentTheme: ReaderThemeItem,
    fallbackThemeId: String,
    onAction: (PageThemeAction) -> Unit
) {
    val isBuiltIn = currentTheme.isBuiltIn
    val lightBgHex = currentTheme.lightBgHex
    val lightTextHex = currentTheme.lightTextHex
    val darkBgHex = currentTheme.darkBgHex
    val darkTextHex = currentTheme.darkTextHex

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

    SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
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
                                    value = currentTheme.name,
                                    onValueChange = { newName ->
                                        if (!isBuiltIn) {
                                            onAction(PageThemeAction.RenameCustomTheme(currentTheme.id, newName))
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
                                    modifier = Modifier.fillMaxWidth()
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
                                        fallbackThemeId = fallbackThemeId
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
                hexColor = lightBgHex,
                onHexColorChange = { updateThemeColors(it, lightTextHex, darkBgHex, darkTextHex) },
                enabled = !isBuiltIn
            )
        }

        item(key = "lightText") {
            ColorSettingSegmentedItem(
                title = stringResource(R.string.reader_settings_color_light_text),
                hexColor = lightTextHex,
                onHexColorChange = { updateThemeColors(lightBgHex, it, darkBgHex, darkTextHex) },
                enabled = !isBuiltIn
            )
        }

        item(key = "darkBg") {
            ColorSettingSegmentedItem(
                title = stringResource(R.string.reader_settings_color_dark_bg),
                hexColor = darkBgHex,
                onHexColorChange = { updateThemeColors(lightBgHex, lightTextHex, it, darkTextHex) },
                enabled = !isBuiltIn
            )
        }

        item(key = "darkText") {
            ColorSettingSegmentedItem(
                title = stringResource(R.string.reader_settings_color_dark_text),
                hexColor = darkTextHex,
                onHexColorChange = { updateThemeColors(lightBgHex, lightTextHex, darkBgHex, it) },
                enabled = !isBuiltIn
            )
        }
    }
}

@Composable
private fun ThemeModeSection(
    followSystem: Boolean,
    manualDarkMode: Boolean,
    onAction: (PageThemeAction) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        SegmentedGroup(outerCorner = 26.dp) {
            item {
                SegmentedSwitchItem(
                    title = stringResource(R.string.reader_settings_theme_follow_system),
                    subtitle = stringResource(R.string.reader_settings_theme_follow_system_desc),
                    checked = followSystem,
                    onCheckedChange = { onAction(PageThemeAction.ToggleThemeFollowSystem(it)) }
                )
            }
        }

        AnimatedVisibility(
            visible = !followSystem,
            enter = expandVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            ) + fadeIn(),
            exit = shrinkVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            ) + fadeOut()
        ) {
            val lightLabel = stringResource(R.string.appearance_theme_mode_light)
            val darkLabel = stringResource(R.string.appearance_theme_mode_dark)
            val modeItems = remember(lightLabel, darkLabel) {
                listOf(
                    ButtonGroupItem(label = lightLabel, icon = Icons.Default.LightMode),
                    ButtonGroupItem(label = darkLabel, icon = Icons.Default.DarkMode)
                )
            }
            ButtonGroup(
                items = modeItems,
                selectedIndex = if (manualDarkMode) 1 else 0,
                onSelectIndex = { onAction(PageThemeAction.SetThemeManualDarkMode(it == 1)) }
            )
        }
    }
}

@Composable
private fun PageMarginsSection(
    settings: ReadingSettings,
    defaultSettings: ReadingSettings,
    onAction: (PageThemeAction) -> Unit
) {
    SectionHeader(title = stringResource(R.string.reader_settings_section_page_margins))
    SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
        item(key = "marginTop") {
            SegmentedSliderItem(
                title = stringResource(R.string.reader_settings_margin_top),
                valueBadgeText = stringResource(R.string.reader_settings_margin_val, settings.pagePaddingTopDp.toInt()),
                value = settings.pagePaddingTopDp,
                onValueChange = { onAction(PageThemeAction.SetMarginTopDp(it)) },
                onValueChangeFinished = { onAction(PageThemeAction.CommitPageMarginsChanges) },
                valueRange = 12f..64f,
                step = 2f,
                defaultValue = defaultSettings.pagePaddingTopDp,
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
                defaultValue = defaultSettings.pagePaddingBottomDp,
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
                defaultValue = defaultSettings.pagePaddingLeftDp,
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
                defaultValue = defaultSettings.pagePaddingRightDp,
                minLabel = stringResource(R.string.reader_settings_margin_horizontal_min),
                maxLabel = stringResource(R.string.reader_settings_margin_horizontal_max)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ColorSettingSegmentedItem(
    title: String,
    hexColor: String,
    onHexColorChange: (String) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val color = remember(hexColor) { parseHexColor(hexColor) }
    var isPickerOpen by remember { mutableStateOf(false) }
    var textInput by remember(hexColor) { mutableStateOf(hexColor) }

    val isHexValid = remember(textInput) {
        val clean = textInput.trim().removePrefix("#")
        clean.length == 6 && clean.toLongOrNull(16) != null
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
                                    val clean = filtered.removePrefix("#")
                                    if (clean.length == 6 && clean.toLongOrNull(16) != null) {
                                        val parsed = parseHexColor(clean)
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

// =============================================================================
// 阅读状态栏定制分区 (Status Bar Editor)
// =============================================================================

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReaderStatusBarSection(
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
        StatusBarHeaderSection(
            onReset = { onAction(StatusBarAction.ResetStatusBarSettings) }
        )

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

        StatusBarVariantControlsSection(
            settings = settings,
            defaultSettings = defaultSettings,
            onAction = onAction
        )

        StatusBarGlobalStylesSection(
            settings = settings,
            defaultSettings = defaultSettings,
            onAction = onAction
        )
    }
}

@Composable
private fun StatusBarHeaderSection(
    onReset: () -> Unit
) {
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
            onClick = onReset,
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
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StatusBarVariantControlsSection(
    settings: ReadingSettings,
    defaultSettings: ReadingSettings,
    onAction: (StatusBarAction) -> Unit
) {
    SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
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

        if (settings.progressVariant == ProgressVariant.StandardPages) {
            item(key = "standardPageChars") {
                SegmentedSliderItem(
                    title = stringResource(R.string.status_bar_standard_page_chars),
                    valueBadgeText = stringResource(R.string.status_bar_standard_page_chars_val, settings.standardPageCharCount),
                    value = settings.standardPageCharCount.toFloat(),
                    onValueChange = { onAction(StatusBarAction.SetStandardPageCharCount(it.toInt())) },
                    onValueChangeFinished = { onAction(StatusBarAction.CommitStatusBarChanges) },
                    valueRange = 300f..2000f,
                    step = 50f,
                    defaultValue = defaultSettings.standardPageCharCount.toFloat(),
                    minLabel = stringResource(R.string.status_bar_standard_page_chars_min),
                    maxLabel = stringResource(R.string.status_bar_standard_page_chars_max)
                )
            }
        }
    }
}

@Composable
private fun StatusBarGlobalStylesSection(
    settings: ReadingSettings,
    defaultSettings: ReadingSettings,
    onAction: (StatusBarAction) -> Unit
) {
    SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
        item(key = "fontSize") {
            SegmentedSliderItem(
                title = stringResource(R.string.status_bar_font_size),
                valueBadgeText = stringResource(R.string.status_bar_font_size_val, settings.statusBarFontSizeSp.roundToInt()),
                value = settings.statusBarFontSizeSp,
                onValueChange = { onAction(StatusBarAction.SetStatusBarFontSize(it)) },
                onValueChangeFinished = { onAction(StatusBarAction.CommitStatusBarChanges) },
                valueRange = 10f..14f,
                step = 1f,
                defaultValue = defaultSettings.statusBarFontSizeSp,
                minLabel = stringResource(R.string.status_bar_font_size_min),
                maxLabel = stringResource(R.string.status_bar_font_size_max)
            )
        }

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
                currentOccupant = component,
                onDismiss = onDismissPicker,
                onSelectComponent = onSelectPickerComponent
            )
        }
    }
}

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

@Composable
private fun SlotPickerMenu(
    currentOccupant: StatusBarComponent?,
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

        AllStatusBarComponents.forEach { component ->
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

@Preview(name = "Page Theme Settings Preview", showBackground = true)
@Composable
private fun PageThemeSettingsContentPreview() {
    AperireTheme {
        PageThemeSettingsContent(
            settings = ReadingSettings(),
            onAction = {},
            onStatusBarAction = {}
        )
    }
}
