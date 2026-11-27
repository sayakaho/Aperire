package com.dollchestra.aperire.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.AppLanguage
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.ContrastLevelPreference
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import com.dollchestra.aperire.domain.system.SYSTEM_DYNAMIC_COLOR_HEX
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.ColorPickerDialog
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.DefaultSeedColorPresets
import com.dollchestra.aperire.ui.designsystem.theme.FourZoneColors
import com.dollchestra.aperire.ui.designsystem.theme.LocalThemeRevealController
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import com.dollchestra.aperire.ui.designsystem.theme.getSystemDynamicSwatch
import com.dollchestra.aperire.ui.designsystem.theme.parseHexColor
import com.dollchestra.aperire.ui.designsystem.theme.parseOptionalHexColor
import com.dollchestra.aperire.ui.designsystem.theme.previewColorsForStyle
import com.dollchestra.aperire.ui.designsystem.theme.resolveSeedColor
import com.dollchestra.aperire.ui.designsystem.theme.toHex
import java.util.Locale

// region 1. 入口与配置契约

sealed interface AppearanceAction {
    data class SelectSeedColor(val hex: String) : AppearanceAction
    data class SelectTertiarySeedColor(val hex: String?) : AppearanceAction
    data class SelectDarkMode(val mode: DarkModePreference) : AppearanceAction
    data class ToggleAmoledDark(val enabled: Boolean) : AppearanceAction
    data class SelectPaletteStyle(val style: PaletteStylePreference) : AppearanceAction
    data class SelectSpecVersion(val spec: ColorSpecVersion) : AppearanceAction
    data class SelectContrastLevel(val level: ContrastLevelPreference) : AppearanceAction
    data class SelectLanguage(val language: AppLanguage) : AppearanceAction
    data object NavigateToPalettePreview : AppearanceAction
    data object NavigateBack : AppearanceAction
}

@Composable
fun AppearanceSettingsScreen(
    viewModel: AppearanceSettingsViewModel,
    onBack: () -> Unit,
    onNavigateToPalettePreview: () -> Unit = {},
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val currentLanguage by viewModel.currentLanguage.collectAsStateWithLifecycle()
    val systemInDark = isSystemInDarkTheme()
    val themeRevealController = LocalThemeRevealController.current

    AppearanceSettingsContent(
        settings = settings,
        currentLanguage = currentLanguage,
        onAction = { action ->
            when (action) {
                AppearanceAction.NavigateBack -> onBack()
                AppearanceAction.NavigateToPalettePreview -> onNavigateToPalettePreview()
                is AppearanceAction.SelectSeedColor -> viewModel.setSeedColor(action.hex)
                is AppearanceAction.SelectTertiarySeedColor -> viewModel.setTertiarySeedColor(action.hex)
                is AppearanceAction.SelectDarkMode -> {
                    val willChangeBrightness =
                        settings.isDark(systemInDark) != action.mode.isDark(systemInDark)
                    if (willChangeBrightness && themeRevealController != null) {
                        themeRevealController.triggerReveal {
                            viewModel.setDarkMode(action.mode)
                        }
                    } else {
                        viewModel.setDarkMode(action.mode)
                    }
                }
                is AppearanceAction.ToggleAmoledDark -> {
                    val willChangeSurface =
                        settings.isDark(systemInDark) && settings.amoledDark != action.enabled
                    if (willChangeSurface && themeRevealController != null) {
                        themeRevealController.triggerReveal {
                            viewModel.setAmoledDark(action.enabled)
                        }
                    } else {
                        viewModel.setAmoledDark(action.enabled)
                    }
                }
                is AppearanceAction.SelectPaletteStyle -> viewModel.setPaletteStyle(action.style)
                is AppearanceAction.SelectSpecVersion -> viewModel.setSpecVersion(action.spec)
                is AppearanceAction.SelectContrastLevel -> viewModel.setContrastLevel(action.level)
                is AppearanceAction.SelectLanguage -> viewModel.setLanguage(action.language)
            }
        }
    )
}

// endregion

// region 2. 状态流与主内容

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceSettingsContent(
    settings: AppearanceSettings,
    onAction: (AppearanceAction) -> Unit,
    modifier: Modifier = Modifier,
    currentLanguage: AppLanguage = AppLanguage.System
) {
    val context = LocalContext.current
    var showCustomColorDialog by remember { mutableStateOf(false) }
    var showTertiaryColorDialog by remember { mutableStateOf(false) }

    val currentSeedColor = remember(settings.seedColorHex, context) {
        resolveSeedColor(context, settings.seedColorHex)
    }
    val currentTertiarySeedColor = remember(settings.tertiarySeedColorHex) {
        parseOptionalHexColor(settings.tertiarySeedColorHex)
    }
    val normalizedSettings = remember(settings) { settings.normalized() }
    val effectiveSpec = normalizedSettings.specVersion
    val effectiveStyle = normalizedSettings.paletteStyle
    val isCmfStyle = effectiveStyle == PaletteStylePreference.Cmf
    val effectiveTertiarySeed = if (isCmfStyle) currentTertiarySeedColor else null

    val isAmoledAvailable = settings.darkMode != DarkModePreference.Light

    AperireScaffold(
        title = stringResource(R.string.appearance_title),
        collapsingTitle = true,
        onBack = { onAction(AppearanceAction.NavigateBack) },
        modifier = modifier,
    ) { contentPadding ->
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top
        ) {
            item(key = "phone_mockup_hero") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AperirePhoneMockupHero()
                }
            }

            item(key = "seed_color_row") {
                Box(modifier = Modifier.padding(bottom = 10.dp)) {
                    SeedColorFourZoneRow(
                        selectedHex = settings.seedColorHex,
                        paletteStyle = effectiveStyle,
                        specVersion = effectiveSpec,
                        contrastLevel = settings.contrastLevel,
                        tertiarySeedColor = effectiveTertiarySeed,
                        onColorSelected = { onAction(AppearanceAction.SelectSeedColor(it)) },
                        onOpenCustomDialog = { showCustomColorDialog = true }
                    )
                }
            }

            item(key = "theme_mode_selector") {
                SectionHeader(title = stringResource(R.string.appearance_theme_mode))

                ButtonGroup(
                    items = DarkModePreference.entries,
                    selectedItem = settings.darkMode,
                    onItemSelected = { onAction(AppearanceAction.SelectDarkMode(it)) },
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

                Spacer(modifier = Modifier.height(8.dp))
            }

            segmentedGroup(
                keyPrefix = "appearance_amoled",
                bottomSpacing = 10.dp,
            ) {
                item(key = "amoled_black") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.appearance_amoled_black),
                        subtitle = stringResource(R.string.appearance_amoled_black_desc),
                        checked = settings.amoledDark && isAmoledAvailable,
                        enabled = isAmoledAvailable,
                        onCheckedChange = { onAction(AppearanceAction.ToggleAmoledDark(it)) }
                    )
                }
            }

            segmentedGroup(
                keyPrefix = "appearance_language",
                bottomSpacing = 10.dp,
            ) {
                item(key = "appLanguage") {
                    SegmentedDropdownItem(
                        title = stringResource(R.string.appearance_language_title),
                        selectedValue = currentLanguage,
                        options = AppLanguage.entries,
                        onOptionSelected = { onAction(AppearanceAction.SelectLanguage(it)) },
                        icon = Icons.Default.Language,
                        labelProvider = { stringResource(it.labelRes) }
                    )
                }
            }

            item(key = "color_system_header") {
                SectionHeader(title = stringResource(R.string.appearance_color_system_title))
            }

            colorStyleSegmentedGroup(
                keyPrefix = "appearance_color_system",
                bottomSpacing = 10.dp,
                seedColor = currentSeedColor,
                selectedSpec = effectiveSpec,
                selectedStyle = effectiveStyle,
                selectedContrast = settings.contrastLevel,
                tertiarySeedColor = currentTertiarySeedColor,
                onSpecSelected = { onAction(AppearanceAction.SelectSpecVersion(it)) },
                onStyleSelected = { onAction(AppearanceAction.SelectPaletteStyle(it)) },
                onContrastSelected = { onAction(AppearanceAction.SelectContrastLevel(it)) },
                extraItemsAfterStyle = if (isCmfStyle) {
                    {
                        item(key = "cmfTertiarySeed") {
                            val displayColor = remember(
                                currentTertiarySeedColor,
                                currentSeedColor,
                                effectiveStyle,
                                effectiveSpec,
                                settings.contrastLevel,
                            ) {
                                currentTertiarySeedColor ?: previewColorsForStyle(
                                    seed = currentSeedColor,
                                    style = effectiveStyle,
                                    specVersion = effectiveSpec,
                                    contrastLevel = settings.contrastLevel,
                                ).tertiary
                            }
                            CmfTertiarySeedItem(
                                tertiarySeedHex = settings.tertiarySeedColorHex,
                                displayColor = displayColor,
                                onPickColor = { showTertiaryColorDialog = true },
                                onClearColor = { onAction(AppearanceAction.SelectTertiarySeedColor(null)) },
                            )
                        }
                    }
                } else {
                    null
                },
            )

            item(key = "palette_preview_header") {
                SectionHeader(title = stringResource(R.string.palette_preview_title))
            }
            segmentedGroup(keyPrefix = "appearance_palette_preview") {
                item(key = "palette_preview_entry") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.appearance_palette_preview_entry),
                        subtitle = stringResource(R.string.appearance_palette_preview_entry_desc),
                        icon = Icons.Default.Palette,
                        onClick = { onAction(AppearanceAction.NavigateToPalettePreview) }
                    )
                }
            }
        }
    }

    if (showCustomColorDialog) {
        ColorPickerDialog(
            title = stringResource(R.string.appearance_seed_color_dialog_title),
            initialColorHex = currentSeedColor.toHex(),
            onConfirm = { hex ->
                onAction(AppearanceAction.SelectSeedColor(hex))
                showCustomColorDialog = false
            },
            onDismiss = { showCustomColorDialog = false }
        )
    }

    if (showTertiaryColorDialog) {
        val initialTertiaryHex = remember(
            settings.tertiarySeedColorHex,
            currentSeedColor,
            effectiveStyle,
            effectiveSpec,
            settings.contrastLevel,
            effectiveTertiarySeed,
        ) {
            settings.tertiarySeedColorHex ?: previewColorsForStyle(
                seed = currentSeedColor,
                style = effectiveStyle,
                specVersion = effectiveSpec,
                contrastLevel = settings.contrastLevel,
                tertiarySeedColor = effectiveTertiarySeed,
            ).tertiary.toHex()
        }
        ColorPickerDialog(
            title = stringResource(R.string.appearance_cmf_tertiary_seed_dialog_title),
            initialColorHex = initialTertiaryHex,
            onConfirm = { hex ->
                onAction(AppearanceAction.SelectTertiarySeedColor(hex))
                showTertiaryColorDialog = false
            },
            onDismiss = { showTertiaryColorDialog = false }
        )
    }
}

internal fun LazyListScope.colorStyleSegmentedGroup(
    keyPrefix: String,
    bottomSpacing: Dp,
    seedColor: Color,
    selectedSpec: ColorSpecVersion,
    selectedStyle: PaletteStylePreference,
    selectedContrast: ContrastLevelPreference,
    tertiarySeedColor: Color?,
    onSpecSelected: (ColorSpecVersion) -> Unit,
    onStyleSelected: (PaletteStylePreference) -> Unit,
    onContrastSelected: (ContrastLevelPreference) -> Unit,
    extraItemsAfterStyle: (com.dollchestra.aperire.ui.designsystem.kit.SegmentedLazyGroupScope.() -> Unit)? = null,
) {
    segmentedGroup(
        keyPrefix = keyPrefix,
        bottomSpacing = bottomSpacing,
    ) {
        item(key = "colorSpecVersion") {
            SegmentedDropdownItem(
                title = stringResource(R.string.appearance_color_spec),
                selectedValue = selectedSpec,
                options = ColorSpecVersion.entries,
                onOptionSelected = onSpecSelected,
                icon = Icons.Default.AutoAwesome,
                labelProvider = { spec -> stringResource(spec.labelRes) }
            )
        }

        item(key = "paletteStyle") {
            val supportedStyles = remember(selectedSpec) { selectedSpec.supportedPaletteStyles() }
            val effectiveTertiarySeed = if (selectedStyle == PaletteStylePreference.Cmf) tertiarySeedColor else null
            val styleFourZone = remember(
                seedColor,
                selectedStyle,
                selectedSpec,
                selectedContrast,
                effectiveTertiarySeed,
            ) {
                previewColorsForStyle(
                    seed = seedColor,
                    style = selectedStyle,
                    specVersion = selectedSpec,
                    contrastLevel = selectedContrast,
                    tertiarySeedColor = effectiveTertiarySeed,
                )
            }
            SegmentedDropdownItem(
                title = stringResource(R.string.appearance_palette_style),
                selectedValue = selectedStyle,
                options = supportedStyles,
                onOptionSelected = onStyleSelected,
                icon = Icons.Default.Palette,
                labelProvider = { stringResource(it.labelRes) },
                pillLeadingContent = {
                    FourZoneSquareSwatch(
                        colors = styleFourZone,
                        isSelected = false,
                        size = 32.dp,
                        discSize = 24.dp,
                        coreSize = 9.dp
                    )
                },
                itemLeadingContent = { style ->
                    val optionZone = remember(
                        seedColor,
                        style,
                        selectedSpec,
                        selectedContrast,
                        tertiarySeedColor,
                    ) {
                        previewColorsForStyle(
                            seed = seedColor,
                            style = style,
                            specVersion = selectedSpec,
                            contrastLevel = selectedContrast,
                            tertiarySeedColor = if (style == PaletteStylePreference.Cmf) {
                                tertiarySeedColor
                            } else {
                                null
                            },
                        )
                    }
                    FourZoneSquareSwatch(
                        colors = optionZone,
                        isSelected = false,
                        size = 24.dp,
                        discSize = 18.dp,
                        coreSize = 7.dp
                    )
                }
            )
        }

        if (extraItemsAfterStyle != null) {
            extraItemsAfterStyle()
        }

        item(key = "contrastLevel") {
            SegmentedDropdownItem(
                title = stringResource(R.string.appearance_contrast_level),
                selectedValue = selectedContrast,
                options = ContrastLevelPreference.entries,
                onOptionSelected = onContrastSelected,
                icon = Icons.Default.Contrast,
                labelProvider = { level -> stringResource(level.labelRes) }
            )
        }
    }
}

@Composable
private fun CmfTertiarySeedItem(
    tertiarySeedHex: String?,
    displayColor: Color,
    onPickColor: () -> Unit,
    onClearColor: () -> Unit,
) {
    val hasCustomTertiary = !tertiarySeedHex.isNullOrBlank()
    ExpressiveSegmentedListItem(
        onClick = onPickColor,
        leadingContent = {
            Icon(
                imageVector = Icons.Default.Colorize,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        },
        content = {
            Text(
                text = stringResource(R.string.appearance_cmf_tertiary_seed),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        supportingContent = {
            Text(
                text = if (hasCustomTertiary) {
                    tertiarySeedHex.uppercase(Locale.US)
                } else {
                    stringResource(R.string.appearance_cmf_tertiary_seed_auto)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (hasCustomTertiary) {
                    IconButton(onClick = onClearColor) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.appearance_cmf_tertiary_seed_reset),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(displayColor)
                        .border(
                            width = 1.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(8.dp),
                        )
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

// endregion

// region 3. 色彩选择与底层 Swatch 组件

private data class SeedColorPresetItem(
    val hex: String,
    @get:StringRes val nameRes: Int,
    val colors: FourZoneColors
)

@Composable
private fun SeedColorFourZoneRow(
    selectedHex: String,
    paletteStyle: PaletteStylePreference,
    specVersion: ColorSpecVersion,
    contrastLevel: ContrastLevelPreference,
    tertiarySeedColor: Color?,
    onColorSelected: (String) -> Unit,
    onOpenCustomDialog: () -> Unit
) {
    val scrollState = rememberScrollState()
    val context = LocalContext.current
    val systemSwatch = remember(context) { getSystemDynamicSwatch(context) }

    val presetItems = remember(paletteStyle, specVersion, contrastLevel, tertiarySeedColor) {
        DefaultSeedColorPresets.map { preset ->
            SeedColorPresetItem(
                hex = preset.hex,
                nameRes = preset.nameRes,
                colors = previewColorsForStyle(
                    seed = preset.color,
                    style = paletteStyle,
                    specVersion = specVersion,
                    contrastLevel = contrastLevel,
                    tertiarySeedColor = tertiarySeedColor,
                )
            )
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val isSystemSelected = selectedHex == SYSTEM_DYNAMIC_COLOR_HEX
        FourZoneSquareSwatch(
            colors = systemSwatch,
            isSelected = isSystemSelected,
            contentDescription = stringResource(R.string.appearance_seed_color_system_dynamic),
            onClick = { onColorSelected(SYSTEM_DYNAMIC_COLOR_HEX) }
        )

        presetItems.forEach { item ->
            val isSelected = item.hex.equals(selectedHex, ignoreCase = true)
            FourZoneSquareSwatch(
                colors = item.colors,
                isSelected = isSelected,
                contentDescription = stringResource(item.nameRes),
                onClick = { onColorSelected(item.hex) }
            )
        }

        val isCustomSelected = !isSystemSelected && DefaultSeedColorPresets.none { it.hex.equals(selectedHex, ignoreCase = true) }
        if (isCustomSelected) {
            val customFourZone = remember(selectedHex, paletteStyle, specVersion, contrastLevel, tertiarySeedColor) {
                previewColorsForStyle(
                    seed = parseHexColor(selectedHex),
                    style = paletteStyle,
                    specVersion = specVersion,
                    contrastLevel = contrastLevel,
                    tertiarySeedColor = tertiarySeedColor,
                )
            }
            FourZoneSquareSwatch(
                colors = customFourZone,
                isSelected = true,
                contentDescription = stringResource(R.string.appearance_seed_color_custom),
                onClick = onOpenCustomDialog
            )
        } else {
            SquareSwatchContainer(
                isSelected = false,
                onClick = onOpenCustomDialog,
                contentDescription = stringResource(R.string.appearance_seed_color_custom)
            ) {
                Icon(
                    imageVector = Icons.Default.Colorize,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
    }
}

@Composable
private fun SquareSwatchContainer(
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 68.dp,
    onClick: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(percent = 26),
    containerColor: Color = MaterialTheme.colorScheme.surfaceBright,
    contentDescription: String? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val semanticsModifier = if (onClick != null) {
        Modifier.semantics {
            role = Role.RadioButton
            selected = isSelected
            if (contentDescription != null) {
                this.contentDescription = contentDescription
            }
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(containerColor)
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
            )
            .then(
                if (isSelected) {
                    Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, shape)
                } else {
                    Modifier
                }
            )
            .then(semanticsModifier),
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
internal fun FourZoneSquareSwatch(
    colors: FourZoneColors,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 68.dp,
    onClick: (() -> Unit)? = null,
    contentDescription: String? = null,
    discSize: Dp = 48.dp,
    coreSize: Dp = 20.dp
) {
    SquareSwatchContainer(
        isSelected = isSelected,
        modifier = modifier,
        size = size,
        onClick = onClick,
        containerColor = colors.container,
        contentDescription = contentDescription
    ) {
        Canvas(modifier = Modifier.size(discSize)) {
            drawArc(
                color = colors.primary,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = true
            )
            drawArc(
                color = colors.secondary,
                startAngle = 90f,
                sweepAngle = 90f,
                useCenter = true
            )
            drawArc(
                color = colors.tertiary,
                startAngle = 0f,
                sweepAngle = 90f,
                useCenter = true
            )
        }

        if (isSelected) {
            Box(
                modifier = Modifier
                    .size(coreSize + 4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.size(coreSize * 0.7f)
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(coreSize)
                    .clip(CircleShape)
                    .background(colors.container)
            )
        }
    }
}

// endregion

// region 4. 微缩模拟器与底层渲染

@Composable
private fun AperirePhoneMockupHero() {
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.canvasContainer,
        modifier = Modifier
            .width(234.dp)
            .height(394.dp)
            .border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(32.dp))
            .clearAndSetSemantics { }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FilledIconButton(
                        onClick = {},
                        modifier = Modifier.size(28.dp),
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceBright,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(34.dp)
                                .height(46.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Column(
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(78.dp)
                                    .height(6.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.onSurface)
                            )
                            Box(
                                modifier = Modifier
                                    .width(52.dp)
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.onSurfaceVariant)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.68f)
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    MockupMiniBookItem(
                        modifier = Modifier.weight(1f),
                        accentColor = MaterialTheme.colorScheme.secondaryContainer
                    )
                    MockupMiniBookItem(
                        modifier = Modifier.weight(1f),
                        accentColor = MaterialTheme.colorScheme.tertiaryContainer
                    )
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceBright,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.92f)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.78f)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.55f)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f),
                    modifier = Modifier
                        .size(34.dp)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .size(34.dp)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.AutoStories,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MockupMiniBookItem(
    modifier: Modifier = Modifier,
    accentColor: Color
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceBright,
        modifier = modifier.height(64.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(22.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(accentColor)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurface)
                )
                Box(
                    modifier = Modifier
                        .width(24.dp)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant)
                )
            }
        }
    }
}

@Preview(name = "Appearance Settings Preview", showBackground = true)
@Composable
private fun AppearanceSettingsContentPreview() {
    AperireTheme {
        AppearanceSettingsContent(
            settings = AppearanceSettings(),
            onAction = {}
        )
    }
}

// endregion
