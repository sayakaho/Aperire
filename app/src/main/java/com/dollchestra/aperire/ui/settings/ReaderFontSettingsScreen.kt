package com.dollchestra.aperire.ui.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.formatFileSize
import com.dollchestra.aperire.domain.reader.CustomFontItem
import com.dollchestra.aperire.domain.reader.FontClassification
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.reader.DefaultReaderFontOptions
import com.dollchestra.aperire.ui.reader.resolveReaderFontFamily
import com.dollchestra.aperire.ui.reader.settings.FontImportEvent
import com.dollchestra.aperire.ui.reader.settings.ReaderSettingsViewModel
import com.dollchestra.aperire.ui.designsystem.theme.PillShape

// region 0. Constants

private val FONT_MIME_TYPES = arrayOf(
    "font/ttf",
    "font/otf",
    "font/woff",
    "font/woff2",
    "application/x-font-ttf",
    "application/x-font-opentype"
)

private const val MIN_SPECIMEN_FONT_SIZE_SP = 16f
private const val MAX_SPECIMEN_FONT_SIZE_SP = 22f
private const val MIN_SPECIMEN_LINE_HEIGHT_MULT = 1.3f
private const val MAX_SPECIMEN_LINE_HEIGHT_MULT = 1.8f

// endregion

// region 1. Screen Entry Point

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReaderFontSettingsScreen(
    onBack: () -> Unit,
    viewModel: ReaderSettingsViewModel = viewModel(),
    modifier: Modifier = Modifier
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var fontToDelete by remember { mutableStateOf<CustomFontItem?>(null) }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importCustomFont(uri)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.fontImportEvent.collect { event ->
            when (event) {
                is FontImportEvent.Success -> {
                    val msg = context.getString(R.string.reader_font_settings_import_success, event.fontName)
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
                FontImportEvent.Failed -> {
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
        collapsingTitle = true,
        onBack = onBack,
        modifier = modifier
    ) { contentPadding ->
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "specimen_hero") {
                Box(modifier = Modifier.padding(bottom = 16.dp)) {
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
            }

            item(key = "system_fonts_header") {
                SectionHeader(title = stringResource(R.string.reader_font_settings_system_section))
            }
            segmentedGroup(
                keyPrefix = "system_fonts",
                bottomSpacing = 16.dp,
            ) {
                items(
                    items = DefaultReaderFontOptions,
                    key = { it.id },
                    contentType = { "system_font_item" },
                ) { option ->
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
                                val tagText = when (option.id) {
                                    "serif" -> stringResource(R.string.reader_font_settings_tag_serif)
                                    else -> stringResource(R.string.reader_font_settings_tag_sans)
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

            item(key = "custom_fonts_header") {
                SectionHeader(title = stringResource(R.string.reader_font_settings_custom_section))
            }

            if (settings.customFonts.isNotEmpty()) {
                segmentedGroup(
                    keyPrefix = "custom_fonts",
                    bottomSpacing = 16.dp,
                ) {
                    items(
                        items = settings.customFonts,
                        key = { it.id },
                        contentType = { "custom_font_item" },
                    ) { fontItem ->
                        val isSelected = settings.fontPreset == fontItem.id

                        ExpressiveSegmentedListItem(
                            onClick = { viewModel.setFontPreset(fontItem.id) },
                            content = {
                                Text(
                                    text = fontItem.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            },
                            supportingContent = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = fontItem.fileSize.formatFileSize(),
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

            item(key = "import_font_action") {
                OutlinedButton(
                    onClick = { importLauncher.launch(FONT_MIME_TYPES) },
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

// endregion

// region 2. Specimen & Supporting Components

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
    var textValue by rememberSaveable {
        mutableStateOf(if (customSpecimenText.isNotEmpty()) customSpecimenText else defaultSpecimen)
    }

    LaunchedEffect(textValue) {
        val targetToSave = if (textValue == defaultSpecimen) "" else textValue
        if (targetToSave != customSpecimenText) {
            delay(300.milliseconds)
            onUpdateSpecimenText(targetToSave)
        }
    }

    LaunchedEffect(defaultSpecimen) {
        if (customSpecimenText.isEmpty()) {
            textValue = defaultSpecimen
        }
    }

    val isCustomized = textValue != defaultSpecimen

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier.padding(18.dp)
        ) {
                val specimenFontSize = fontSizeSp.coerceIn(MIN_SPECIMEN_FONT_SIZE_SP, MAX_SPECIMEN_FONT_SIZE_SP).sp
                val specimenLineHeight = (fontSizeSp.coerceIn(MIN_SPECIMEN_FONT_SIZE_SP, MAX_SPECIMEN_FONT_SIZE_SP) *
                    lineHeightMultiplier.coerceIn(MIN_SPECIMEN_LINE_HEIGHT_MULT, MAX_SPECIMEN_LINE_HEIGHT_MULT)).sp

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

// endregion
