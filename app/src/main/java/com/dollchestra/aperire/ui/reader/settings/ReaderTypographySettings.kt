package com.dollchestra.aperire.ui.reader.settings

import com.dollchestra.aperire.ui.reader.DefaultReaderFontOptions

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.BookCssStyleFilter
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.components.titleRes
import com.dollchestra.aperire.ui.components.descRes
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSliderItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import java.util.Locale
import kotlin.math.roundToInt

// region 1. 入口与配置契约

private val TextAlignOptions = listOf("justify", "left")

@Composable
fun ReaderTypographySettings(
    viewModel: ReaderSettingsViewModel = viewModel(),
    onNavigateToCustomCss: () -> Unit = {},
    onNavigateToFontSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val settings by viewModel.settings.collectAsState()

    TypographySettingsContent(
        settings = settings,
        onAction = viewModel::onTypographyAction,
        onNavigateToCustomCss = onNavigateToCustomCss,
        onNavigateToFontSettings = onNavigateToFontSettings,
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TypographySettingsContent(
    settings: ReadingSettings,
    onAction: (TypographyAction) -> Unit,
    onNavigateToCustomCss: () -> Unit,
    onNavigateToFontSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showDisableCssDialog by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 8.dp,
            bottom = 100.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item {
            FontAndStylesSection(
                settings = settings,
                onAction = onAction,
                onNavigateToFontSettings = onNavigateToFontSettings
            )
        }

        item {
            LayoutAndSpacingSection(
                settings = settings,
                onAction = onAction
            )
        }

        item {
            AdvancedTypographySection(
                disabledCssFilterCount = settings.disabledCssFilters.size,
                onShowDisableCssDialog = { showDisableCssDialog = true },
                onNavigateToCustomCss = onNavigateToCustomCss
            )
        }
    }

    if (showDisableCssDialog) {
        DisabledCssFiltersDialog(
            disabledFilters = settings.disabledCssFilters,
            onDismiss = { showDisableCssDialog = false },
            onToggleFilter = { onAction(TypographyAction.ToggleDisabledCssFilter(it)) }
        )
    }
}

// endregion

// region 2. 状态流与分区视图

@Composable
private fun FontAndStylesSection(
    settings: ReadingSettings,
    onAction: (TypographyAction) -> Unit,
    onNavigateToFontSettings: () -> Unit
) {
    val context = LocalContext.current
    val (fontTitle, isStaticCustomFont) = remember(settings.fontPreset, settings.customFonts) {
        val custom = settings.customFonts.find { it.id == settings.fontPreset }
        if (custom != null) {
            custom.name to !custom.isVariable
        } else {
            val builtin = DefaultReaderFontOptions.find { it.id == settings.fontPreset }
            val title = if (builtin != null) context.getString(builtin.titleRes) else context.getString(R.string.reader_settings_font_system)
            title to false
        }
    }

    SectionHeader(title = stringResource(R.string.reader_settings_section_font))
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        SegmentedGroup(outerCorner = 26.dp) {
            item {
                SegmentedSwitchItem(
                    title = stringResource(R.string.reader_settings_override_book_font),
                    checked = settings.overrideBookFont,
                    onCheckedChange = { onAction(TypographyAction.ToggleOverrideBookFont(it)) }
                )
            }
        }

        SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
            item(key = "fontFamily") {
                SegmentedNavigationItem(
                    title = stringResource(R.string.reader_settings_font_family),
                    subtitle = fontTitle,
                    onClick = onNavigateToFontSettings
                )
            }

            item(key = "fontSize") {
                SegmentedSliderItem(
                    title = stringResource(R.string.reader_settings_font_size),
                    valueBadgeText = stringResource(R.string.reader_settings_font_size_val, String.format(Locale.US, "%.1f", settings.fontSizeSp)),
                    value = settings.fontSizeSp,
                    onValueChange = { onAction(TypographyAction.SetFontSizeSp(it)) },
                    onValueChangeFinished = { onAction(TypographyAction.CommitTypographyChanges) },
                    valueRange = 12f..36f,
                    step = 0.5f,
                    defaultValue = ReadingSettings.DEFAULT.fontSizeSp,
                    minLabel = stringResource(R.string.reader_settings_font_size_min),
                    maxLabel = stringResource(R.string.reader_settings_font_size_max)
                )
            }

            item(key = "fontWeight") {
                val weightSubtitle = if (isStaticCustomFont) {
                    stringResource(R.string.reader_settings_static_font_weight_hint)
                } else {
                    null
                }

                SegmentedSliderItem(
                    title = stringResource(R.string.reader_settings_font_weight),
                    valueBadgeText = stringResource(R.string.reader_settings_font_weight_val, settings.fontWeight),
                    value = settings.fontWeight.toFloat(),
                    onValueChange = { onAction(TypographyAction.SetFontWeight(it.toInt())) },
                    onValueChangeFinished = { onAction(TypographyAction.CommitTypographyChanges) },
                    valueRange = 100f..900f,
                    step = 10f,
                    defaultValue = ReadingSettings.DEFAULT.fontWeight.toFloat(),
                    subtitle = weightSubtitle,
                    minLabel = stringResource(R.string.reader_settings_weight_thin),
                    maxLabel = stringResource(R.string.reader_settings_weight_black)
                )
            }
        }
    }
}

@Composable
private fun LayoutAndSpacingSection(
    settings: ReadingSettings,
    onAction: (TypographyAction) -> Unit
) {
    SectionHeader(title = stringResource(R.string.reader_settings_section_layout))
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        SegmentedGroup(outerCorner = 26.dp) {
            item {
                SegmentedSwitchItem(
                    title = stringResource(R.string.reader_settings_override_book_layout),
                    checked = settings.overrideBookLayout,
                    onCheckedChange = { onAction(TypographyAction.ToggleOverrideBookLayout(it)) }
                )
            }
        }

        SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
            item(key = "lineHeight") {
                SegmentedSliderItem(
                    title = stringResource(R.string.reader_settings_line_height),
                    valueBadgeText = stringResource(R.string.reader_settings_line_height_val, String.format(Locale.US, "%.2f", settings.lineHeightMultiplier)),
                    value = settings.lineHeightMultiplier,
                    onValueChange = { onAction(TypographyAction.SetLineHeightMultiplier(it)) },
                    onValueChangeFinished = { onAction(TypographyAction.CommitTypographyChanges) },
                    valueRange = 1.2f..2.4f,
                    step = 0.05f,
                    defaultValue = ReadingSettings.DEFAULT.lineHeightMultiplier,
                    minLabel = stringResource(R.string.reader_settings_line_height_min),
                    maxLabel = stringResource(R.string.reader_settings_line_height_max)
                )
            }

            item(key = "paragraphSpacing") {
                SegmentedSliderItem(
                    title = stringResource(R.string.reader_settings_paragraph_spacing),
                    valueBadgeText = stringResource(R.string.reader_settings_paragraph_spacing_val, settings.paragraphSpacingDp.toInt()),
                    value = settings.paragraphSpacingDp,
                    onValueChange = { onAction(TypographyAction.SetParagraphSpacingDp(it)) },
                    onValueChangeFinished = { onAction(TypographyAction.CommitTypographyChanges) },
                    valueRange = 0f..32f,
                    step = 2f,
                    defaultValue = ReadingSettings.DEFAULT.paragraphSpacingDp,
                    minLabel = stringResource(R.string.reader_settings_paragraph_spacing_min),
                    maxLabel = stringResource(R.string.reader_settings_paragraph_spacing_max)
                )
            }

            item(key = "letterSpacing") {
                SegmentedSliderItem(
                    title = stringResource(R.string.reader_settings_letter_spacing),
                    valueBadgeText = stringResource(R.string.reader_settings_letter_spacing_val, String.format(Locale.US, "%.1f", settings.letterSpacingSp)),
                    value = settings.letterSpacingSp,
                    onValueChange = { onAction(TypographyAction.SetLetterSpacingSp(it)) },
                    onValueChangeFinished = { onAction(TypographyAction.CommitTypographyChanges) },
                    valueRange = -1f..5f,
                    step = 0.5f,
                    defaultValue = ReadingSettings.DEFAULT.letterSpacingSp,
                    minLabel = stringResource(R.string.reader_settings_letter_spacing_min),
                    maxLabel = stringResource(R.string.reader_settings_letter_spacing_max)
                )
            }

            item(key = "wordSpacing") {
                SegmentedSliderItem(
                    title = stringResource(R.string.reader_settings_word_spacing),
                    valueBadgeText = stringResource(R.string.reader_settings_word_spacing_val, String.format(Locale.US, "%.1f", settings.wordSpacingSp)),
                    value = settings.wordSpacingSp,
                    onValueChange = { onAction(TypographyAction.SetWordSpacingSp(it)) },
                    onValueChangeFinished = { onAction(TypographyAction.CommitTypographyChanges) },
                    valueRange = 0f..8f,
                    step = 0.5f,
                    defaultValue = ReadingSettings.DEFAULT.wordSpacingSp,
                    minLabel = stringResource(R.string.reader_settings_word_spacing_min),
                    maxLabel = stringResource(R.string.reader_settings_word_spacing_max)
                )
            }

            item(key = "indentChars") {
                SegmentedSliderItem(
                    title = stringResource(R.string.reader_settings_indent_chars),
                    valueBadgeText = stringResource(R.string.reader_settings_indent_chars_val, settings.indentChars.toInt()),
                    value = settings.indentChars,
                    onValueChange = { onAction(TypographyAction.SetIndentChars(it)) },
                    onValueChangeFinished = { onAction(TypographyAction.CommitTypographyChanges) },
                    valueRange = 0f..4f,
                    step = 1f,
                    defaultValue = ReadingSettings.DEFAULT.indentChars,
                    minLabel = stringResource(R.string.reader_settings_indent_min),
                    maxLabel = stringResource(R.string.reader_settings_indent_max)
                )
            }

            item(key = "textAlign") {
                val currentAlign = if (settings.textAlign == "left") "left" else "justify"
                SegmentedDropdownItem(
                    title = stringResource(R.string.reader_settings_text_align),
                    selectedValue = currentAlign,
                    options = TextAlignOptions,
                    onOptionSelected = { onAction(TypographyAction.SetTextAlign(it)) },
                    labelProvider = { align ->
                        if (align == "left") {
                            stringResource(R.string.reader_settings_align_left)
                        } else {
                            stringResource(R.string.reader_settings_align_justify)
                        }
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

@Composable
private fun AdvancedTypographySection(
    disabledCssFilterCount: Int,
    onShowDisableCssDialog: () -> Unit,
    onNavigateToCustomCss: () -> Unit
) {
    val filterTotalCount = BookCssStyleFilter.entries.size
    val summaryText = when (disabledCssFilterCount) {
        0 -> stringResource(R.string.reader_settings_disable_css_summary_none)
        filterTotalCount -> stringResource(R.string.reader_settings_disable_css_summary_all)
        else -> stringResource(R.string.reader_settings_disable_css_summary_count, disabledCssFilterCount)
    }

    SectionHeader(title = stringResource(R.string.reader_settings_section_advanced))
    SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
        item(key = "disableCss") {
            SegmentedNavigationItem(
                title = stringResource(R.string.reader_settings_disable_css_title),
                subtitle = summaryText,
                onClick = onShowDisableCssDialog
            )
        }

        item(key = "customCss") {
            SegmentedNavigationItem(
                title = stringResource(R.string.reader_settings_custom_css_title),
                subtitle = stringResource(R.string.reader_settings_custom_css_subtitle),
                onClick = onNavigateToCustomCss
            )
        }
    }
}

// endregion

// region 3. 弹窗与高级交互

@Composable
private fun DisabledCssFiltersDialog(
    disabledFilters: Set<String>,
    onDismiss: () -> Unit,
    onToggleFilter: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.reader_settings_disable_css_title)) },
        text = {
            SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                items(
                    items = BookCssStyleFilter.entries,
                    key = { it.name }
                ) { filter ->
                    val isChecked = filter.name in disabledFilters
                    SegmentedSwitchItem(
                        title = stringResource(filter.titleRes),
                        subtitle = stringResource(filter.descRes),
                        checked = isChecked,
                        onCheckedChange = { onToggleFilter(filter.name) }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_confirm))
            }
        }
    )
}

// endregion

// region 4. 预览与底层工具

@Preview(name = "Typography Settings Content Preview", showBackground = true)
@Composable
private fun TypographySettingsContentPreview() {
    AperireTheme {
        TypographySettingsContent(
            settings = ReadingSettings(),
            onAction = {},
            onNavigateToCustomCss = {},
            onNavigateToFontSettings = {}
        )
    }
}

// endregion
