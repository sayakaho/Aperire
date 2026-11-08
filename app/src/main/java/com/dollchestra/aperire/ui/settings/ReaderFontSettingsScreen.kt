package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.graphics.Typeface
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.CustomFontItem
import com.dollchestra.aperire.domain.reader.FontClassification
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.components.readersettings.DefaultReaderFontOptions
import com.dollchestra.aperire.ui.components.readersettings.ReaderSettingsViewModel
import com.dollchestra.aperire.ui.components.readersettings.resolveReaderFontFamily
import com.dollchestra.aperire.ui.components.readersettings.toReaderFontFamily
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import java.io.File
import java.util.Locale

/**
 * 阅读器正文字体管理与本地字体导入独立设置页面。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReaderFontSettingsScreen(
    onBack: () -> Unit,
    viewModel: ReaderSettingsViewModel = viewModel(),
    modifier: Modifier = Modifier
) {
    val settings by viewModel.settings.collectAsState()
    val context = LocalContext.current

    var fontToDelete by remember { mutableStateOf<CustomFontItem?>(null) }

    val fontMimeTypes = remember {
        arrayOf(
            "font/ttf",
            "font/otf",
            "font/woff",
            "font/woff2",
            "application/x-font-ttf",
            "application/x-font-opentype",
            "application/octet-stream"
        )
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importCustomFont(uri) { success, fontName ->
                if (success) {
                    val msg = context.getString(R.string.reader_font_settings_import_success, fontName.orEmpty())
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, context.getString(R.string.reader_font_settings_import_failed), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val activeFontFamily = remember(settings.fontPreset, settings.customFonts) {
        resolveReaderFontFamily(context, settings.fontPreset, settings.customFonts)
    }

    AperireScaffold(
        title = stringResource(R.string.reader_settings_font_family),
        onBack = onBack,
        modifier = modifier
    ) { contentPadding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 48.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // 1. 国际标准排版试字样张看板
            item(key = "specimen_hero") {
                FontSpecimenCard(
                    activeFontFamily = activeFontFamily,
                    fontWeight = settings.fontWeight,
                    fontSizeSp = settings.fontSizeSp,
                    lineHeightMultiplier = settings.lineHeightMultiplier,
                    customSpecimenText = settings.customFontSpecimenText,
                    onUpdateSpecimenText = { viewModel.setCustomFontSpecimenText(it) },
                    onResetSpecimenText = { viewModel.setCustomFontSpecimenText("") }
                )
            }

            // 2. 系统字形分区
            item(key = "system_fonts_section") {
                SectionHeader(title = stringResource(R.string.reader_font_settings_system_section))
                SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                    DefaultReaderFontOptions.forEach { option ->
                        item(key = option.id) {
                            val isSelected = settings.fontPreset == option.id
                            ExpressiveSegmentedListItem(
                                onClick = { viewModel.setFontPreset(option.id) },
                                content = {
                                    Text(
                                        text = stringResource(option.titleRes),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        fontFamily = option.fontFamily,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                supportingContent = option.descRes?.let { descRes ->
                                    {
                                        Text(
                                            text = stringResource(descRes),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                },
                                trailingContent = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        val tagText = if (option.id == "serif") {
                                            stringResource(R.string.reader_font_settings_tag_serif)
                                        } else {
                                            stringResource(R.string.reader_font_settings_tag_sans)
                                        }
                                        FontClassificationChip(tag = tagText)

                                        RadioButton(
                                            selected = isSelected,
                                            onClick = null
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // 3. 我的字体分区
            item(key = "custom_fonts_header") {
                SectionHeader(title = stringResource(R.string.reader_font_settings_custom_section))
            }

            if (settings.customFonts.isNotEmpty()) {
                item(key = "custom_fonts_group") {
                    SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                        settings.customFonts.forEach { fontItem ->
                            item(key = fontItem.id) {
                                val isSelected = settings.fontPreset == fontItem.id
                                val customFamily = remember(fontItem.fileName) {
                                    val fontFile = context.filesDir.resolve("fonts").resolve(fontItem.fileName)
                                    if (fontFile.exists()) {
                                        runCatching {
                                            FontFamily(Typeface.createFromFile(fontFile))
                                        }.getOrNull()
                                    } else null
                                }

                                ExpressiveSegmentedListItem(
                                    onClick = { viewModel.setFontPreset(fontItem.id) },
                                    content = {
                                        Text(
                                            text = fontItem.name,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Medium,
                                            fontFamily = customFamily ?: FontFamily.Default,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    supportingContent = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = formatFileSize(fontItem.fileSize),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            fontItem.classification?.let { cls ->
                                                val clsTag = when (cls) {
                                                    FontClassification.Serif -> stringResource(R.string.reader_font_settings_tag_serif)
                                                    FontClassification.SansSerif -> stringResource(R.string.reader_font_settings_tag_sans)
                                                    FontClassification.Script -> stringResource(R.string.reader_font_settings_tag_script)
                                                }
                                                FontClassificationChip(tag = clsTag)
                                            }
                                            if (fontItem.isVariable) {
                                                FontClassificationChip(tag = stringResource(R.string.reader_font_settings_tag_variable))
                                            }
                                        }
                                    },
                                    trailingContent = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            IconButton(
                                                onClick = { fontToDelete = fontItem }
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.DeleteOutline,
                                                    contentDescription = stringResource(R.string.reader_font_settings_delete_title),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            RadioButton(
                                                selected = isSelected,
                                                onClick = null
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // 全宽导入本地字体胶囊按钮
            item(key = "import_font_action") {
                OutlinedButton(
                    onClick = { importLauncher.launch(fontMimeTypes) },
                    shape = PillShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.reader_font_settings_import_button),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }

    // 删除字体防误触确认弹窗
    fontToDelete?.let { font ->
        AperireConfirmDialog(
            title = stringResource(R.string.reader_font_settings_delete_title),
            message = stringResource(R.string.reader_font_settings_delete_message, font.name),
            isDestructive = true,
            confirmText = stringResource(R.string.action_delete),
            dismissText = stringResource(R.string.action_cancel),
            onConfirm = {
                viewModel.deleteCustomFont(font.id)
                fontToDelete = null
            },
            onDismiss = { fontToDelete = null }
        )
    }
}

/**
 * 国际标准排版试字样张展示看板。
 *
 * 保持统一字级与行韵，以单一段落流式排版；
 * 支持读者点击直接编辑自定义试字文段，并提供一键恢复本地化默认样张。
 */
@Composable
private fun FontSpecimenCard(
    activeFontFamily: FontFamily,
    fontWeight: Int,
    fontSizeSp: Float,
    lineHeightMultiplier: Float,
    customSpecimenText: String,
    onUpdateSpecimenText: (String) -> Unit,
    onResetSpecimenText: () -> Unit,
    modifier: Modifier = Modifier
) {
    val defaultSpecimen = stringResource(R.string.reader_font_settings_specimen_default)
    var textValue by remember(customSpecimenText, defaultSpecimen) {
        mutableStateOf(if (customSpecimenText.isNotEmpty()) customSpecimenText else defaultSpecimen)
    }

    LaunchedEffect(textValue) {
        if (textValue != defaultSpecimen && textValue != customSpecimenText) {
            delay(300)
            onUpdateSpecimenText(textValue)
        }
    }

    val isCustomized = customSpecimenText.isNotEmpty() || textValue != defaultSpecimen
    val currentDensity = LocalDensity.current
    val specimenDensity = remember(currentDensity.density) {
        Density(density = currentDensity.density, fontScale = 1.0f)
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth()
    ) {
        CompositionLocalProvider(LocalDensity provides specimenDensity) {
            Box(
                modifier = Modifier.padding(18.dp)
            ) {
                val specimenFontSize = fontSizeSp.coerceIn(16f, 22f).sp
                val specimenLineHeight = (fontSizeSp.coerceIn(16f, 22f) * lineHeightMultiplier.coerceIn(1.3f, 1.8f)).sp

                BasicTextField(
                    value = textValue,
                    onValueChange = { textValue = it },
                    textStyle = TextStyle(
                        fontFamily = activeFontFamily,
                        fontWeight = FontWeight(fontWeight),
                        fontSize = specimenFontSize,
                        lineHeight = specimenLineHeight,
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = if (isCustomized) 36.dp else 0.dp),
                    decorationBox = { innerTextField ->
                        if (textValue.isEmpty()) {
                            Text(
                                text = stringResource(R.string.reader_font_settings_specimen_placeholder),
                                style = TextStyle(
                                    fontFamily = activeFontFamily,
                                    fontWeight = FontWeight(fontWeight),
                                    fontSize = specimenFontSize,
                                    lineHeight = specimenLineHeight,
                                    color = MaterialTheme.colorScheme.outline
                                )
                            )
                        }
                        innerTextField()
                    }
                )

                if (isCustomized) {
                    IconButton(
                        onClick = {
                            textValue = defaultSpecimen
                            onResetSpecimenText()
                        },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.RestartAlt,
                            contentDescription = stringResource(R.string.reader_font_settings_specimen_reset),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * 依据 OpenType OS/2 国际标准呈现的字体分类 Chip 标签。
 */
@Composable
private fun FontClassificationChip(
    tag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
    ) {
        Text(
            text = tag,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

private fun formatFileSize(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val kb = bytes / 1024f
    val mb = kb / 1024f
    return if (mb >= 1f) {
        String.format(Locale.US, "%.1f MB", mb)
    } else {
        String.format(Locale.US, "%.0f KB", kb)
    }
}
