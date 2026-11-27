package com.dollchestra.aperire.ui.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.rememberNavigationEventState
import com.dollchestra.aperire.ui.designsystem.kit.ScopedNavigationBackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.formatFileSize
import com.dollchestra.aperire.domain.reader.CustomFontItem
import com.dollchestra.aperire.domain.reader.FontClassification
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.reader.DefaultReaderFontOptions
import com.dollchestra.aperire.ui.reader.resolveReaderFontFamily
import com.dollchestra.aperire.ui.reader.settings.FontImportEvent
import com.dollchestra.aperire.ui.reader.settings.ReaderSettingsViewModel
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

// region 0. Constants & State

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

private sealed interface FontPickTarget {
    data object Primary : FontPickTarget
    data class ReplaceFallback(val index: Int) : FontPickTarget
    data object AppendFallback : FontPickTarget
}

// endregion

// region 1. Screen Entry Point

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReaderFontSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ReaderSettingsViewModel = viewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val currentResources by rememberUpdatedState(LocalResources.current)

    var fontToDelete by remember { mutableStateOf<CustomFontItem?>(null) }
    var pickTarget by remember { mutableStateOf<FontPickTarget>(FontPickTarget.Primary) }
    val latestPickTarget by rememberUpdatedState(pickTarget)

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            when (val target = latestPickTarget) {
                FontPickTarget.Primary -> viewModel.importCustomFont(uri)
                FontPickTarget.AppendFallback -> viewModel.importCustomFont(uri, appendAsFallback = true)
                is FontPickTarget.ReplaceFallback -> viewModel.importCustomFont(uri, replaceFallbackIndex = target.index)
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.fontImportEvent.collect { event ->
            when (event) {
                is FontImportEvent.Success -> {
                    val msg = currentResources.getString(R.string.reader_font_settings_import_success, event.fontName)
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
                FontImportEvent.Failed -> {
                    Toast.makeText(
                        context,
                        currentResources.getString(R.string.reader_font_settings_import_failed),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    val activeFontFamily = remember(settings.fontPreset, settings.fallbackFontPresets, settings.customFonts) {
        resolveReaderFontFamily(
            context = context,
            fontPreset = settings.fontPreset,
            customFonts = settings.customFonts,
            fallbackFontPresets = settings.fallbackFontPresets
        )
    }

    val occupiedFontIds = remember(settings.fontPreset, settings.fallbackFontPresets) {
        buildSet {
            add(settings.fontPreset)
            addAll(settings.fallbackFontPresets)
        }
    }
    val hasAvailableFallbackCandidate = remember(occupiedFontIds, settings.customFonts) {
        DefaultReaderFontOptions.any { it.id !in occupiedFontIds } ||
            settings.customFonts.any { it.id !in occupiedFontIds }
    }
    val canAddFallback = settings.fallbackFontPresets.size < ReadingSettings.MAX_FALLBACK_FONTS &&
        hasAvailableFallbackCandidate

    LaunchedEffect(canAddFallback, settings.fallbackFontPresets.size) {
        when (val target = pickTarget) {
            FontPickTarget.Primary -> Unit
            FontPickTarget.AppendFallback -> {
                if (!canAddFallback) pickTarget = FontPickTarget.Primary
            }
            is FontPickTarget.ReplaceFallback -> {
                if (target.index !in settings.fallbackFontPresets.indices) {
                    pickTarget = FontPickTarget.Primary
                }
            }
        }
    }

    val pickTargetBackState = rememberNavigationEventState(NavigationEventInfo.None)
    ScopedNavigationBackHandler(
        state = pickTargetBackState,
        isBackEnabled = pickTarget !is FontPickTarget.Primary,
        onBackComplete = { pickTarget = FontPickTarget.Primary },
    )

    fun handleFontSelect(fontId: String) {
        when (val target = pickTarget) {
            FontPickTarget.Primary -> viewModel.setFontPreset(fontId)
            FontPickTarget.AppendFallback -> {
                if (fontId == settings.fontPreset) return
                if (fontId in settings.fallbackFontPresets) {
                    viewModel.removeFallbackFont(fontId)
                } else {
                    viewModel.addFallbackFont(fontId)
                }
            }
            is FontPickTarget.ReplaceFallback -> {
                val currentSlotFont = settings.fallbackFontPresets.getOrNull(target.index)
                if (fontId == currentSlotFont || fontId == settings.fontPreset || fontId in settings.fallbackFontPresets) {
                    return
                }
                viewModel.replaceFallbackFont(target.index, fontId)
            }
        }
    }

    fun handleMoveFallback(fromIndex: Int, toIndex: Int) {
        viewModel.moveFallbackFont(fromIndex, toIndex)
        val current = pickTarget
        if (current is FontPickTarget.ReplaceFallback) {
            pickTarget = when (current.index) {
                fromIndex -> FontPickTarget.ReplaceFallback(toIndex)
                toIndex -> FontPickTarget.ReplaceFallback(fromIndex)
                else -> current
            }
        }
    }

    fun handleRemoveFallback(index: Int, presetId: String) {
        viewModel.removeFallbackFont(presetId)
        val current = pickTarget
        if (current is FontPickTarget.ReplaceFallback) {
            pickTarget = when {
                current.index == index -> FontPickTarget.Primary
                index < current.index -> FontPickTarget.ReplaceFallback(current.index - 1)
                else -> current
            }
        }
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

            item(key = "fallback_stack_header") {
                Column(modifier = Modifier.padding(bottom = 4.dp)) {
                    SectionHeader(title = stringResource(R.string.reader_font_settings_fallback_section))
                    Text(
                        text = stringResource(R.string.reader_font_settings_fallback_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 6.dp)
                    )
                }
            }

            segmentedGroup(
                keyPrefix = "fallback_stack",
                bottomSpacing = 16.dp,
            ) {
                item(key = "fallback_primary") {
                    val isFocused = pickTarget is FontPickTarget.Primary
                    val primaryDisplayName = resolveFontDisplayName(settings.fontPreset, settings.customFonts)
                    ExpressiveSegmentedListItem(
                        selected = isFocused,
                        onClick = { pickTarget = FontPickTarget.Primary },
                        leadingContent = {
                            StackOrderBadge(order = 1, highlighted = isFocused)
                        },
                        content = {
                            Text(
                                text = primaryDisplayName,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                color = if (isFocused) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        },
                        trailingContent = {
                            FontClassificationChip(
                                tag = stringResource(R.string.reader_font_settings_fallback_primary_tag)
                            )
                        }
                    )
                }

                items(
                    items = settings.fallbackFontPresets.withIndex().toList(),
                    key = { "fallback_${it.value}" },
                    contentType = { "fallback_font_item" },
                ) { (index, presetId) ->
                    val displayName = resolveFontDisplayName(presetId, settings.customFonts)
                    val isFirst = index == 0
                    val isLast = index == settings.fallbackFontPresets.lastIndex
                    val isFocused = pickTarget == FontPickTarget.ReplaceFallback(index)
                    ExpressiveSegmentedListItem(
                        selected = isFocused,
                        onClick = {
                            pickTarget = if (isFocused) {
                                FontPickTarget.Primary
                            } else {
                                FontPickTarget.ReplaceFallback(index)
                            }
                        },
                        leadingContent = {
                            StackOrderBadge(order = index + 2, highlighted = isFocused)
                        },
                        content = {
                            Text(
                                text = displayName,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                color = if (isFocused) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        },
                        trailingContent = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(0.dp)
                            ) {
                                IconButton(
                                    onClick = { handleMoveFallback(index, index - 1) },
                                    enabled = !isFirst,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowUp,
                                        contentDescription = stringResource(R.string.reader_font_settings_fallback_move_up),
                                        tint = if (!isFirst) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { handleMoveFallback(index, index + 1) },
                                    enabled = !isLast,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = stringResource(R.string.reader_font_settings_fallback_move_down),
                                        tint = if (!isLast) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { handleRemoveFallback(index, presetId) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(R.string.reader_font_settings_fallback_remove),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    )
                }

                if (canAddFallback) {
                    item(key = "fallback_add") {
                        val isFocused = pickTarget is FontPickTarget.AppendFallback
                        ExpressiveSegmentedListItem(
                            selected = isFocused,
                            onClick = {
                                pickTarget = if (isFocused) {
                                    FontPickTarget.Primary
                                } else {
                                    FontPickTarget.AppendFallback
                                }
                            },
                            leadingContent = {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = null,
                                    tint = if (isFocused) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            content = {
                                Text(
                                    text = stringResource(R.string.reader_font_settings_fallback_add),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isFocused) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    }
                                )
                            }
                        )
                    }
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
                    val isDimmed = isFontOccupiedForTarget(
                        fontId = option.id,
                        primaryFontId = settings.fontPreset,
                        fallbackFontPresets = settings.fallbackFontPresets,
                        pickTarget = pickTarget
                    )
                    val titleAlpha = if (isDimmed) 0.45f else 1f
                    ExpressiveSegmentedListItem(
                        onClick = { handleFontSelect(option.id) },
                        content = {
                            Text(
                                text = stringResource(option.titleRes),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                fontFamily = option.fontFamily,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = titleAlpha)
                            )
                        },
                        supportingContent = option.descRes?.let { descRes ->
                            {
                                Text(
                                    text = stringResource(descRes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = titleAlpha)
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

                                FontSelectionIndicator(
                                    fontId = option.id,
                                    primaryFontId = settings.fontPreset,
                                    fallbackFontPresets = settings.fallbackFontPresets,
                                    pickTarget = pickTarget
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
                        val isDimmed = isFontOccupiedForTarget(
                            fontId = fontItem.id,
                            primaryFontId = settings.fontPreset,
                            fallbackFontPresets = settings.fallbackFontPresets,
                            pickTarget = pickTarget
                        )
                        val titleAlpha = if (isDimmed) 0.45f else 1f

                        ExpressiveSegmentedListItem(
                            onClick = { handleFontSelect(fontItem.id) },
                            content = {
                                Text(
                                    text = fontItem.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = titleAlpha)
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
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = titleAlpha)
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
                                    FontSelectionIndicator(
                                        fontId = fontItem.id,
                                        primaryFontId = settings.fontPreset,
                                        fallbackFontPresets = settings.fallbackFontPresets,
                                        pickTarget = pickTarget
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

private fun isFontOccupiedForTarget(
    fontId: String,
    primaryFontId: String,
    fallbackFontPresets: List<String>,
    pickTarget: FontPickTarget
): Boolean = when (pickTarget) {
    FontPickTarget.Primary -> false
    FontPickTarget.AppendFallback -> fontId == primaryFontId
    is FontPickTarget.ReplaceFallback -> {
        val currentSlotFont = fallbackFontPresets.getOrNull(pickTarget.index)
        fontId != currentSlotFont && (fontId == primaryFontId || fontId in fallbackFontPresets)
    }
}

@Composable
private fun FontSelectionIndicator(
    fontId: String,
    primaryFontId: String,
    fallbackFontPresets: List<String>,
    pickTarget: FontPickTarget
) {
    val isPrimary = fontId == primaryFontId
    val fallbackIndex = fallbackFontPresets.indexOf(fontId)

    val badgeOrder = when {
        isPrimary && pickTarget !is FontPickTarget.Primary -> 1
        fallbackIndex >= 0 -> fallbackIndex + 2
        else -> null
    }
    val badgeHighlighted = when (pickTarget) {
        FontPickTarget.Primary -> false
        FontPickTarget.AppendFallback -> fallbackIndex >= 0
        is FontPickTarget.ReplaceFallback -> fallbackIndex == pickTarget.index
    }
    val badgeMuted = isFontOccupiedForTarget(fontId, primaryFontId, fallbackFontPresets, pickTarget)

    val isSelected = when (pickTarget) {
        FontPickTarget.Primary -> isPrimary
        FontPickTarget.AppendFallback -> fallbackIndex >= 0
        is FontPickTarget.ReplaceFallback -> fallbackIndex == pickTarget.index
    }
    val isEnabled = !badgeMuted

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (badgeOrder != null) {
            StackOrderBadge(
                order = badgeOrder,
                highlighted = badgeHighlighted,
                muted = badgeMuted
            )
        }
        RadioButton(
            selected = isSelected,
            enabled = isEnabled,
            onClick = null
        )
    }
}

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
private fun resolveFontDisplayName(
    presetId: String,
    customFonts: List<CustomFontItem>
): String {
    val custom = customFonts.find { it.id == presetId }
    if (custom != null) return custom.name
    val builtin = DefaultReaderFontOptions.find { it.id == presetId }
    return stringResource(builtin?.titleRes ?: R.string.reader_settings_font_system)
}

@Composable
private fun StackOrderBadge(
    order: Int,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    muted: Boolean = false
) {
    val containerColor = when {
        highlighted -> MaterialTheme.colorScheme.primary
        muted -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = when {
        highlighted -> MaterialTheme.colorScheme.onPrimary
        muted -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier.size(22.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = order.toString(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold
            )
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
