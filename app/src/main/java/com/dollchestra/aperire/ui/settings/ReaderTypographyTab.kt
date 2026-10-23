package com.dollchestra.aperire.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.model.reader.BookCssStyleFilter
import com.dollchestra.aperire.domain.model.settings.ReadingSettings
import com.dollchestra.aperire.ui.components.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.components.SectionHeader
import com.dollchestra.aperire.ui.components.SegmentedDropdownItem
import com.dollchestra.aperire.ui.components.SegmentedGroup
import com.dollchestra.aperire.ui.components.SegmentedNavigationItem
import com.dollchestra.aperire.ui.components.SegmentedRadioItem
import com.dollchestra.aperire.ui.components.SegmentedSliderItem
import com.dollchestra.aperire.ui.components.SegmentedSwitchItem
import com.dollchestra.aperire.ui.theme.DefaultReaderFontOptions
import androidx.compose.ui.tooling.preview.Preview
import com.dollchestra.aperire.ui.theme.AperireTheme
import java.util.Locale
import kotlin.math.roundToInt

sealed interface TypographyAction {
    data class ToggleOverrideBookFont(val enabled: Boolean) : TypographyAction
    data class SelectFontPreset(val preset: String) : TypographyAction
    data class SetFontSizeSp(val sizeSp: Float) : TypographyAction
    data class SetFontWeight(val weight: Int) : TypographyAction
    data class ToggleOverrideBookLayout(val enabled: Boolean) : TypographyAction
    data class SetLineHeightMultiplier(val multiplier: Float) : TypographyAction
    data class SetParagraphSpacingDp(val spacingDp: Float) : TypographyAction
    data class SetLetterSpacingSp(val spacingSp: Float) : TypographyAction
    data class SetWordSpacingSp(val spacingSp: Float) : TypographyAction
    data class SetIndentChars(val chars: Float) : TypographyAction
    data class SetTextAlign(val align: String) : TypographyAction
    data class ToggleHyphenation(val enabled: Boolean) : TypographyAction
    data class SelectChineseVariant(val variant: Int) : TypographyAction
    data class ToggleMergeEmptyLines(val enabled: Boolean) : TypographyAction
    data class SetDisabledCssFilters(val filters: Set<String>) : TypographyAction
    data object NavigateToCustomCss : TypographyAction
}

/**
 * 阅读器排版全要素设置分区。
 */
@Composable
internal fun TypographySettingsSection(
    viewModel: ReaderSettingsViewModel = viewModel(),
    onNavigateToCustomCss: () -> Unit = {}
) {
    val settings by viewModel.settings.collectAsState()

    TypographySettingsContent(
        settings = settings,
        onAction = { action ->
            when (action) {
                is TypographyAction.ToggleOverrideBookFont -> viewModel.setOverrideBookFont(action.enabled)
                is TypographyAction.SelectFontPreset -> viewModel.setFontPreset(action.preset)
                is TypographyAction.SetFontSizeSp -> viewModel.setFontSizeSp(action.sizeSp)
                is TypographyAction.SetFontWeight -> viewModel.setFontWeight(action.weight)
                is TypographyAction.ToggleOverrideBookLayout -> viewModel.setOverrideBookLayout(action.enabled)
                is TypographyAction.SetLineHeightMultiplier -> viewModel.setLineHeightMultiplier(action.multiplier)
                is TypographyAction.SetParagraphSpacingDp -> viewModel.setParagraphSpacingDp(action.spacingDp)
                is TypographyAction.SetLetterSpacingSp -> viewModel.setLetterSpacingSp(action.spacingSp)
                is TypographyAction.SetWordSpacingSp -> viewModel.setWordSpacingSp(action.spacingSp)
                is TypographyAction.SetIndentChars -> viewModel.setIndentChars(action.chars)
                is TypographyAction.SetTextAlign -> viewModel.setTextAlign(action.align)
                is TypographyAction.ToggleHyphenation -> viewModel.setHyphenationEnabled(action.enabled)
                is TypographyAction.SelectChineseVariant -> viewModel.setChineseVariant(action.variant)
                is TypographyAction.ToggleMergeEmptyLines -> viewModel.setMergeEmptyLinesEnabled(action.enabled)
                is TypographyAction.SetDisabledCssFilters -> viewModel.setDisabledCssFilters(action.filters)
                TypographyAction.NavigateToCustomCss -> onNavigateToCustomCss()
            }
        }
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TypographySettingsContent(
    settings: ReadingSettings,
    onAction: (TypographyAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val defaultSettings = remember { ReadingSettings() }

    var showFontDialog by remember { mutableStateOf(false) }
    var showDisableCssDialog by remember { mutableStateOf(false) }

    val fontOptions = DefaultReaderFontOptions
    val currentFontIndex = fontOptions.indexOfFirst { it.id == settings.fontPreset }.let { if (it >= 0) it else 0 }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 100.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // -------------------------------------------------------------
            // A. 字体与字形 (Font & Styles)
            // 顶部：独立的覆盖书籍字体样式胶囊开关（无 supportingContent）
            // 紧随：正文字体、字号、字重的 3 项 SegmentedGroup
            // -------------------------------------------------------------
            item {
                SectionHeader(title = stringResource(R.string.reader_settings_section_font))
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // 覆盖书籍字体样式开关 (独立胶囊形，采用方案 A)
                    SegmentedGroup(outerCorner = 26.dp) {
                        item {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.reader_settings_override_book_font),
                                checked = settings.overrideBookFont,
                                onCheckedChange = { onAction(TypographyAction.ToggleOverrideBookFont(it)) }
                            )
                        }
                    }

                    // 字体参数 3 项分段列表
                    SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                        // Item 0: 正文字体选择 (Dialog)
                        item(key = "fontFamily") {
                            ExpressiveSegmentedListItem(
                                onClick = { showFontDialog = true },
                                content = {
                                    Text(
                                        text = stringResource(R.string.reader_settings_font_family),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium
                                    )
                                },
                                supportingContent = {
                                    Text(
                                        text = stringResource(fontOptions[currentFontIndex].titleRes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        // Item 1: 字号大小 (纯 Slider 控制)
                        item(key = "fontSize") {
                            SegmentedSliderItem(
                                title = stringResource(R.string.reader_settings_font_size),
                                valueBadgeText = stringResource(R.string.reader_settings_font_size_val, String.format(Locale.US, "%.1f", settings.fontSizeSp)),
                                value = settings.fontSizeSp,
                                onValueChange = { onAction(TypographyAction.SetFontSizeSp((it * 2f).roundToInt() / 2f)) },
                                valueRange = 12f..36f,
                                defaultValue = defaultSettings.fontSizeSp,
                                steps = 47,
                                minLabel = stringResource(R.string.reader_settings_font_size_min),
                                maxLabel = stringResource(R.string.reader_settings_font_size_max)
                            )
                        }

                        // Item 2: 字重粗细 (纯 Slider 控制，100~900 细粒度调节)
                        item(key = "fontWeight") {
                            SegmentedSliderItem(
                                title = stringResource(R.string.reader_settings_font_weight),
                                valueBadgeText = stringResource(R.string.reader_settings_font_weight_val, settings.fontWeight),
                                value = settings.fontWeight.toFloat(),
                                onValueChange = { onAction(TypographyAction.SetFontWeight(((it / 10f).roundToInt() * 10).coerceIn(100, 900))) },
                                valueRange = 100f..900f,
                                defaultValue = defaultSettings.fontWeight.toFloat(),
                                steps = 79,
                                minLabel = stringResource(R.string.reader_settings_weight_thin),
                                maxLabel = stringResource(R.string.reader_settings_weight_black)
                            )
                        }
                    }
                }
            }

            // -------------------------------------------------------------
            // B. 版面与间距 (Layout & Spacing)
            // 顶部：独立的覆盖书籍排版样式胶囊开关（无 supportingContent）
            // 紧随：行距、段距、字距、词距、缩进、对齐、断字的 7 项 SegmentedGroup
            // -------------------------------------------------------------
            item {
                SectionHeader(title = stringResource(R.string.reader_settings_section_layout))
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // 覆盖书籍排版样式开关 (独立胶囊形，采用方案 A)
                    SegmentedGroup(outerCorner = 26.dp) {
                        item {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.reader_settings_override_book_layout),
                                checked = settings.overrideBookLayout,
                                onCheckedChange = { onAction(TypographyAction.ToggleOverrideBookLayout(it)) }
                            )
                        }
                    }

                    // 版面排版 7 项分段列表
                    SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                        // Item 0: 行间距 (Slider)
                        item(key = "lineHeight") {
                            SegmentedSliderItem(
                                title = stringResource(R.string.reader_settings_line_height),
                                valueBadgeText = stringResource(R.string.reader_settings_line_height_val, String.format(Locale.US, "%.2fx", settings.lineHeightMultiplier)),
                                value = settings.lineHeightMultiplier,
                                onValueChange = { onAction(TypographyAction.SetLineHeightMultiplier((it * 20f).roundToInt() / 20f)) },
                                valueRange = 1.2f..2.4f,
                                defaultValue = defaultSettings.lineHeightMultiplier,
                                steps = 23,
                                minLabel = stringResource(R.string.reader_settings_line_height_min),
                                maxLabel = stringResource(R.string.reader_settings_line_height_max)
                            )
                        }

                        // Item 1: 段间距 (Slider)
                        item(key = "paragraphSpacing") {
                            SegmentedSliderItem(
                                title = stringResource(R.string.reader_settings_paragraph_spacing),
                                valueBadgeText = stringResource(R.string.reader_settings_paragraph_spacing_val, settings.paragraphSpacingDp.toInt()),
                                value = settings.paragraphSpacingDp,
                                onValueChange = { onAction(TypographyAction.SetParagraphSpacingDp(((it / 2f).roundToInt() * 2).toFloat())) },
                                valueRange = 0f..32f,
                                defaultValue = defaultSettings.paragraphSpacingDp,
                                steps = 15,
                                minLabel = stringResource(R.string.reader_settings_paragraph_spacing_min),
                                maxLabel = stringResource(R.string.reader_settings_paragraph_spacing_max)
                            )
                        }

                        // Item 2: 字间距 (Slider)
                        item(key = "letterSpacing") {
                            SegmentedSliderItem(
                                title = stringResource(R.string.reader_settings_letter_spacing),
                                valueBadgeText = stringResource(R.string.reader_settings_letter_spacing_val, String.format(Locale.US, "%.1f sp", settings.letterSpacingSp)),
                                value = settings.letterSpacingSp,
                                onValueChange = { onAction(TypographyAction.SetLetterSpacingSp((it * 2f).roundToInt() / 2f)) },
                                valueRange = -1f..5f,
                                defaultValue = defaultSettings.letterSpacingSp,
                                steps = 11,
                                minLabel = stringResource(R.string.reader_settings_letter_spacing_min),
                                maxLabel = stringResource(R.string.reader_settings_letter_spacing_max)
                            )
                        }

                        // Item 3: 词间距 (Slider)
                        item(key = "wordSpacing") {
                            SegmentedSliderItem(
                                title = stringResource(R.string.reader_settings_word_spacing),
                                valueBadgeText = stringResource(R.string.reader_settings_word_spacing_val, String.format(Locale.US, "%.1f sp", settings.wordSpacingSp)),
                                value = settings.wordSpacingSp,
                                onValueChange = { onAction(TypographyAction.SetWordSpacingSp((it * 2f).roundToInt() / 2f)) },
                                valueRange = 0f..8f,
                                defaultValue = defaultSettings.wordSpacingSp,
                                steps = 15,
                                minLabel = stringResource(R.string.reader_settings_word_spacing_min),
                                maxLabel = stringResource(R.string.reader_settings_word_spacing_max)
                            )
                        }

                        // Item 4: 首行缩进 (Slider)
                        item(key = "indentChars") {
                            SegmentedSliderItem(
                                title = stringResource(R.string.reader_settings_indent_chars),
                                valueBadgeText = stringResource(R.string.reader_settings_indent_chars_val, settings.indentChars.toInt()),
                                value = settings.indentChars,
                                onValueChange = { onAction(TypographyAction.SetIndentChars(it.roundToInt().toFloat())) },
                                valueRange = 0f..4f,
                                defaultValue = defaultSettings.indentChars,
                                steps = 3,
                                minLabel = stringResource(R.string.reader_settings_indent_min),
                                maxLabel = stringResource(R.string.reader_settings_indent_max)
                            )
                        }

                        // Item 5: 对齐方式 (Dropdown)
                        item(key = "textAlign") {
                            val currentAlign = if (settings.textAlign == "left") "left" else "justify"
                            SegmentedDropdownItem(
                                title = stringResource(R.string.reader_settings_text_align),
                                selectedValue = currentAlign,
                                options = listOf("justify", "left"),
                                onOptionSelected = { onAction(TypographyAction.SetTextAlign(it)) },
                                labelProvider = { align ->
                                    if (align == "left") {
                                        stringResource(R.string.reader_settings_align_left)
                                    } else {
                                        stringResource(R.string.reader_settings_align_justify)
                                    }
                                },
                                pillLeadingContent = {
                                    Icon(
                                        imageVector = if (currentAlign == "left") Icons.AutoMirrored.Filled.FormatAlignLeft else Icons.Default.FormatAlignCenter,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                itemLeadingContent = { align ->
                                    Icon(
                                        imageVector = if (align == "left") Icons.AutoMirrored.Filled.FormatAlignLeft else Icons.Default.FormatAlignCenter,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            )
                        }

                        // Item 6: 西文断字换行开关 (Switch)
                        item(key = "hyphenation") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.reader_settings_hyphenation),
                                subtitle = stringResource(R.string.reader_settings_hyphenation_desc),
                                checked = settings.isHyphenationEnabled,
                                onCheckedChange = { onAction(TypographyAction.ToggleHyphenation(it)) }
                            )
                        }
                    }
                }
            }

            // -------------------------------------------------------------
            // C. 文本与内容 (Text & Content) - 2 项标准 SegmentedGroup
            // -------------------------------------------------------------
            item {
                SectionHeader(title = stringResource(R.string.reader_settings_section_content))
                SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                    // Item 0: 简繁转换 (Dropdown)
                    item(key = "chineseConvert") {
                        SegmentedDropdownItem(
                            title = stringResource(R.string.reader_settings_chinese_convert),
                            selectedValue = settings.chineseVariant,
                            options = listOf(0, 1, 2),
                            onOptionSelected = { onAction(TypographyAction.SelectChineseVariant(it)) },
                            labelProvider = { variant ->
                                when (variant) {
                                    1 -> stringResource(R.string.reader_settings_chinese_simplified)
                                    2 -> stringResource(R.string.reader_settings_chinese_traditional)
                                    else -> stringResource(R.string.reader_settings_chinese_original)
                                }
                            }
                        )
                    }

                    // Item 1: 智能合并空行 (Switch)
                    item(key = "mergeEmptyLines") {
                        SegmentedSwitchItem(
                            title = stringResource(R.string.reader_settings_merge_empty_lines),
                            subtitle = stringResource(R.string.reader_settings_merge_empty_lines_desc),
                            checked = settings.isMergeEmptyLinesEnabled,
                            onCheckedChange = { onAction(TypographyAction.ToggleMergeEmptyLines(it)) }
                        )
                    }
                }
            }

            // -------------------------------------------------------------
            // D. 高级选项 (Advanced Options)
            // 包含：
            // 1. 禁用电子书内部样式（可平级原地展开的 SegmentedListItem，展开后 6 项精细多选）
            // 2. 自定义 CSS 样式（页面跳转项）
            // -------------------------------------------------------------
            item {
                SectionHeader(title = stringResource(R.string.reader_settings_section_advanced))
                val filterEntries = BookCssStyleFilter.entries
                val summaryText = when {
                    settings.disabledCssFilters.isEmpty() -> stringResource(R.string.reader_settings_disable_css_summary_none)
                    settings.disabledCssFilters.size == filterEntries.size -> stringResource(R.string.reader_settings_disable_css_summary_all)
                    else -> stringResource(R.string.reader_settings_disable_css_summary_count, settings.disabledCssFilters.size)
                }

                SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                    // 1. 禁用电子书内部样式（点击唤起多选弹窗）
                    item(key = "disableCss") {
                        SegmentedNavigationItem(
                            title = stringResource(R.string.reader_settings_disable_css_title),
                            subtitle = summaryText,
                            onClick = { showDisableCssDialog = true }
                        )
                    }

                    // 2. 自定义 CSS 样式（页面跳转项）
                    item(key = "customCss") {
                        SegmentedNavigationItem(
                            title = stringResource(R.string.reader_settings_custom_css_title),
                            subtitle = stringResource(R.string.reader_settings_custom_css_subtitle),
                            onClick = { onAction(TypographyAction.NavigateToCustomCss) }
                        )
                    }
                }
            }
        }
    }

    // 字体单选对话框
    if (showFontDialog) {
        AlertDialog(
            onDismissRequest = { showFontDialog = false },
            title = { Text(stringResource(R.string.reader_settings_font_family)) },
            text = {
                SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                    items(
                        items = fontOptions,
                        key = { it.id }
                    ) { option ->
                        SegmentedRadioItem(
                            title = stringResource(option.titleRes),
                            selected = currentFontIndex == fontOptions.indexOf(option),
                            onClick = {
                                onAction(TypographyAction.SelectFontPreset(option.id))
                                showFontDialog = false
                            }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFontDialog = false }) {
                    Text(stringResource(R.string.action_confirm))
                }
            }
        )
    }

    // 禁用电子书内部样式对话框 (使用 SegmentedGroup 与 SegmentedRadioItem)
    if (showDisableCssDialog) {
        AlertDialog(
            onDismissRequest = { showDisableCssDialog = false },
            title = { Text(stringResource(R.string.reader_settings_disable_css_title)) },
            text = {
                SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                    items(
                        items = BookCssStyleFilter.entries,
                        key = { it.name }
                    ) { filter ->
                        val isChecked = filter.name in settings.disabledCssFilters
                        SegmentedRadioItem(
                            title = stringResource(filter.titleRes),
                            subtitle = stringResource(filter.descRes),
                            selected = isChecked,
                            onClick = {
                                val newSet = if (isChecked) {
                                    settings.disabledCssFilters - filter.name
                                } else {
                                    settings.disabledCssFilters + filter.name
                                }
                                onAction(TypographyAction.SetDisabledCssFilters(newSet))
                            }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDisableCssDialog = false }) {
                    Text(stringResource(R.string.action_confirm))
                }
            }
        )
    }
}

@Preview(name = "Typography Settings Content Preview", showBackground = true)
@Composable
private fun TypographySettingsContentPreview() {
    AperireTheme {
        TypographySettingsContent(
            settings = ReadingSettings(),
            onAction = {}
        )
    }
}

