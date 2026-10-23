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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LightMode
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.components.ColorPickerDialog
import com.dollchestra.aperire.ui.components.ButtonGroup
import com.dollchestra.aperire.ui.components.ButtonGroupItem
import com.dollchestra.aperire.ui.components.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.theme.toHex
import com.dollchestra.aperire.ui.components.SectionHeader
import com.dollchestra.aperire.ui.components.SegmentedGroup
import com.dollchestra.aperire.ui.components.SegmentedSliderItem
import com.dollchestra.aperire.ui.components.SegmentedSwitchItem
import com.dollchestra.aperire.ui.theme.CardShape
import com.dollchestra.aperire.ui.theme.PillShape
import com.dollchestra.aperire.ui.theme.parseHexColor
import com.dollchestra.aperire.ui.theme.rememberBuiltInReaderThemes
import kotlin.math.roundToInt

import androidx.compose.runtime.collectAsState
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.domain.model.settings.ReaderThemeItem
import com.dollchestra.aperire.domain.model.settings.ReadingSettings
import androidx.compose.ui.tooling.preview.Preview
import com.dollchestra.aperire.ui.theme.AperireTheme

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
}

/**
 * 页面排版与主题设置分区。
 */
@Composable
internal fun PageThemeSettingsSection(
    viewModel: ReaderSettingsViewModel = viewModel()
) {
    val settings by viewModel.settings.collectAsState()

    PageThemeSettingsContent(
        settings = settings,
        onAction = { action ->
            when (action) {
                is PageThemeAction.AddCustomTheme -> viewModel.addCustomTheme(action.theme)
                is PageThemeAction.SelectTheme -> viewModel.setSelectedThemeId(action.themeId)
                is PageThemeAction.RenameCustomTheme -> viewModel.renameCustomTheme(action.themeId, action.newName)
                is PageThemeAction.DeleteCustomTheme -> viewModel.deleteCustomTheme(action.themeId, action.fallbackThemeId)
                is PageThemeAction.UpdateThemeColors -> viewModel.updateThemeColors(
                    action.themeId,
                    action.lightBg,
                    action.lightText,
                    action.darkBg,
                    action.darkText
                )
                is PageThemeAction.ToggleThemeFollowSystem -> viewModel.setThemeFollowSystem(action.follow)
                is PageThemeAction.SetThemeManualDarkMode -> viewModel.setThemeManualDarkMode(action.isDark)
                is PageThemeAction.SetMarginTopDp -> viewModel.setMarginTopDp(action.margin)
                is PageThemeAction.SetMarginBottomDp -> viewModel.setMarginBottomDp(action.margin)
                is PageThemeAction.SetMarginLeftDp -> viewModel.setMarginLeftDp(action.margin)
                is PageThemeAction.SetMarginRightDp -> viewModel.setMarginRightDp(action.margin)
            }
        },
        statusBarSection = {
            ReaderStatusBarSection(
                settings = settings,
                viewModel = viewModel
            )
        }
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PageThemeSettingsContent(
    settings: ReadingSettings,
    onAction: (PageThemeAction) -> Unit,
    statusBarSection: @Composable () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val defaultSettings = remember { ReadingSettings() }

    val builtInThemes = rememberBuiltInReaderThemes()

    val customThemes = settings.customThemes
    val allThemes = remember(builtInThemes, customThemes) { customThemes + builtInThemes }
    val currentTheme = allThemes.find { it.id.equals(settings.selectedThemeId, ignoreCase = true) } ?: builtInThemes[1]

    val lightBgHex = currentTheme.lightBgHex
    val lightTextHex = currentTheme.lightTextHex
    val darkBgHex = currentTheme.darkBgHex
    val darkTextHex = currentTheme.darkTextHex

    fun updateThemeColors(newLightBg: String, newLightText: String, newDarkBg: String, newDarkText: String) {
        if (currentTheme.isBuiltIn) return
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

    val followSystem = settings.themeFollowSystem
    val manualDarkMode = settings.themeManualDarkMode

    val marginTopDp = settings.pagePaddingTopDp
    val marginBottomDp = settings.pagePaddingBottomDp
    val marginLeftDp = settings.pagePaddingLeftDp
    val marginRightDp = settings.pagePaddingRightDp

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize()
    ) {
        // -----------------------------------------------------------------
        // A. 阅读器主题 (Reader Theme: 预设横排 + 预设名与删除 + 4色微调)
        // -----------------------------------------------------------------
        item {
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
                    // 最左侧：添加自定义预设按钮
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

                    // 预设选择列表（系统内置 + 用户自定义）
                    allThemes.forEach { theme ->
                        val isSelected = theme.id.equals(settings.selectedThemeId, ignoreCase = true)
                        val sampleBg = parseHexColor(theme.lightBgHex)
                        val sampleText = parseHexColor(theme.lightTextHex)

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
                                    .background(sampleBg)
                                    .border(
                                        width = if (isSelected) 3.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                        shape = CircleShape
                                    )
                            ) {
                                Text(
                                    text = stringResource(R.string.theme_sample_char),
                                    color = sampleText,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = theme.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 预设名称编辑与 4 色彩微调分段列表 (共 5 项)
            val isBuiltIn = currentTheme.isBuiltIn
            SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                // Item 0: 当前预设名称编辑与删除按钮
                item(key = "presetName") {
                    ExpressiveSegmentedListItem(
                        onClick = {},
                        content = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = stringResource(R.string.reader_settings_theme_preset_name),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium
                                )
                                if (isBuiltIn) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        shape = PillShape,
                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.reader_settings_theme_preset_builtin),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isBuiltIn) {
                                        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    },
                                    border = BorderStroke(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isBuiltIn) 0.3f else 0.5f)
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(36.dp)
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
                                                fallbackThemeId = builtInThemes[1].id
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

                // Item 1: 浅色模式背景颜色 (内置预设锁定不可编辑)
                item(key = "lightBg") {
                    ColorSettingSegmentedItem(
                        title = stringResource(R.string.reader_settings_color_light_bg),
                        hexColor = lightBgHex,
                        onHexColorChange = { updateThemeColors(it, lightTextHex, darkBgHex, darkTextHex) },
                        enabled = !isBuiltIn
                    )
                }

                // Item 2: 浅色模式文字颜色 (内置预设锁定不可编辑)
                item(key = "lightText") {
                    ColorSettingSegmentedItem(
                        title = stringResource(R.string.reader_settings_color_light_text),
                        hexColor = lightTextHex,
                        onHexColorChange = { updateThemeColors(lightBgHex, it, darkBgHex, darkTextHex) },
                        enabled = !isBuiltIn
                    )
                }

                // Item 3: 深色模式背景颜色 (内置预设锁定不可编辑)
                item(key = "darkBg") {
                    ColorSettingSegmentedItem(
                        title = stringResource(R.string.reader_settings_color_dark_bg),
                        hexColor = darkBgHex,
                        onHexColorChange = { updateThemeColors(lightBgHex, lightTextHex, it, darkTextHex) },
                        enabled = !isBuiltIn
                    )
                }

                // Item 4: 深色模式文字颜色 (内置预设锁定不可编辑)
                item(key = "darkText") {
                    ColorSettingSegmentedItem(
                        title = stringResource(R.string.reader_settings_color_dark_text),
                        hexColor = darkTextHex,
                        onHexColorChange = { updateThemeColors(lightBgHex, lightTextHex, darkBgHex, it) },
                        enabled = !isBuiltIn
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 主题明暗模式控制 (跟随系统 & 展开式浅色/深色切换)
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                // 跟随系统开关 (独立胶囊形)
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

                // 仅在跟随系统关闭时才弹出来的 Connected Button Group (浅色 / 深色)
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
                    ButtonGroup(
                        items = listOf(
                            ButtonGroupItem(
                                label = stringResource(R.string.appearance_theme_mode_light),
                                icon = Icons.Default.LightMode
                            ),
                            ButtonGroupItem(
                                label = stringResource(R.string.appearance_theme_mode_dark),
                                icon = Icons.Default.DarkMode
                            )
                        ),
                        selectedIndex = if (manualDarkMode) 1 else 0,
                        onSelectIndex = { onAction(PageThemeAction.SetThemeManualDarkMode(it == 1)) }
                    )
                }
            }
        }

        // -----------------------------------------------------------------
        // B. 页面边距 (方案 A - 四向独立调节)
        // -----------------------------------------------------------------
        item {
            SectionHeader(title = stringResource(R.string.reader_settings_section_page_margins))
            SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                // 上边距
                item(key = "marginTop") {
                    SegmentedSliderItem(
                        title = stringResource(R.string.reader_settings_margin_top),
                        valueBadgeText = stringResource(R.string.reader_settings_margin_val, marginTopDp.toInt()),
                        value = marginTopDp,
                        onValueChange = { onAction(PageThemeAction.SetMarginTopDp(((it / 2f).roundToInt() * 2).toFloat())) },
                        valueRange = 12f..64f,
                        defaultValue = defaultSettings.pagePaddingTopDp,
                        steps = 25,
                        minLabel = stringResource(R.string.reader_settings_margin_vertical_min),
                        maxLabel = stringResource(R.string.reader_settings_margin_vertical_max)
                    )
                }

                // 下边距
                item(key = "marginBottom") {
                    SegmentedSliderItem(
                        title = stringResource(R.string.reader_settings_margin_bottom),
                        valueBadgeText = stringResource(R.string.reader_settings_margin_val, marginBottomDp.toInt()),
                        value = marginBottomDp,
                        onValueChange = { onAction(PageThemeAction.SetMarginBottomDp(((it / 2f).roundToInt() * 2).toFloat())) },
                        valueRange = 12f..64f,
                        defaultValue = defaultSettings.pagePaddingBottomDp,
                        steps = 25,
                        minLabel = stringResource(R.string.reader_settings_margin_vertical_min),
                        maxLabel = stringResource(R.string.reader_settings_margin_vertical_max)
                    )
                }

                // 左边距
                item(key = "marginLeft") {
                    SegmentedSliderItem(
                        title = stringResource(R.string.reader_settings_margin_left),
                        valueBadgeText = stringResource(R.string.reader_settings_margin_val, marginLeftDp.toInt()),
                        value = marginLeftDp,
                        onValueChange = { onAction(PageThemeAction.SetMarginLeftDp(((it / 2f).roundToInt() * 2).toFloat())) },
                        valueRange = 8f..48f,
                        defaultValue = defaultSettings.pagePaddingLeftDp,
                        steps = 19,
                        minLabel = stringResource(R.string.reader_settings_margin_horizontal_min),
                        maxLabel = stringResource(R.string.reader_settings_margin_horizontal_max)
                    )
                }

                // 右边距
                item(key = "marginRight") {
                    SegmentedSliderItem(
                        title = stringResource(R.string.reader_settings_margin_right),
                        valueBadgeText = stringResource(R.string.reader_settings_margin_val, marginRightDp.toInt()),
                        value = marginRightDp,
                        onValueChange = { onAction(PageThemeAction.SetMarginRightDp(((it / 2f).roundToInt() * 2).toFloat())) },
                        valueRange = 8f..48f,
                        defaultValue = defaultSettings.pagePaddingRightDp,
                        steps = 19,
                        minLabel = stringResource(R.string.reader_settings_margin_horizontal_min),
                        maxLabel = stringResource(R.string.reader_settings_margin_horizontal_max)
                    )
                }
            }
        }

        // -----------------------------------------------------------------
        // C. 阅读状态栏 (Reader Status Bar Section)
        // -----------------------------------------------------------------
        item {
            statusBarSection()
        }
    }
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

/**
 * 带有色块和 HEX 输入栏的自定义配色分段条目
 * 点击色块或条目弹出通用 Material 3 Expressive 颜色选择器对话框
 */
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
                // HEX 文本输入栏 (非可编辑模式下只读)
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

                // 色块预览 (点击直接唤起通用 ColorPickerDialog)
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

