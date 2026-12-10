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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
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
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.ColorPickerDialog
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedLazyGroupScope
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.DefaultSeedColorPresets
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.FourZoneColors
import com.dollchestra.aperire.ui.designsystem.theme.LocalThemeRevealController
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import com.dollchestra.aperire.ui.designsystem.theme.getSystemDynamicSwatch
import com.dollchestra.aperire.ui.designsystem.theme.parseHexColor
import com.dollchestra.aperire.ui.designsystem.theme.parseOptionalHexColor
import com.dollchestra.aperire.ui.designsystem.theme.previewColorsForStyle
import com.dollchestra.aperire.ui.designsystem.theme.resolveSeedColor
import com.dollchestra.aperire.ui.designsystem.theme.toHex
import com.dollchestra.aperire.ui.navigation.findActivity
import java.util.Locale

// region 1. 入口与配置契约

private object AppearanceDefaults {
    val SwatchShape = RoundedCornerShape(percent = 26)
    val MockupFrameShape = RoundedCornerShape(32.dp)
    val MockupCardShape = RoundedCornerShape(18.dp)
    val MockupSubCardShape = RoundedCornerShape(14.dp)
    val MockupCoverShape = RoundedCornerShape(6.dp)
    val MockupMiniCoverShape = RoundedCornerShape(4.dp)

    val HeroTopPadding = 4.dp
    val HeroBottomPadding = 14.dp
    val ThemeModeBottomSpacer = 8.dp
    val SwatchSize = 68.dp
    val SwatchDiscSize = 48.dp
    val SwatchCoreSize = 20.dp
    val SwatchSelectedBorderWidth = 2.5.dp
    val DropdownSwatchSize = 32.dp
    val DropdownSwatchDiscSize = 24.dp
    val DropdownSwatchCoreSize = 9.dp
    val TertiaryPreviewSize = 28.dp
    val MockupWidth = 234.dp
    val MockupHeight = 394.dp
    val MockupDockCircleSize = 34.dp
    val MockupDockPillHeight = 36.dp
    const val MOCKUP_SKELETON_ALPHA = 0.5f
    const val MOCKUP_DOCK_SURFACE_ALPHA = 0.94f
}

sealed interface AppearanceAction {
    data class SelectSeedColor(val hex: String) : AppearanceAction
    data class SelectTertiarySeedColor(val hex: String?) : AppearanceAction
    data class SelectDarkMode(val mode: DarkModePreference) : AppearanceAction
    data class ToggleAmoledDark(val enabled: Boolean) : AppearanceAction
    data class SelectPaletteStyle(val style: PaletteStylePreference) : AppearanceAction
    data class SelectSpecVersion(val spec: ColorSpecVersion) : AppearanceAction
    data class SelectContrastLevel(val level: ContrastLevelPreference) : AppearanceAction
    data class SelectLanguage(val language: AppLanguage) : AppearanceAction
    data object ResetToDefaults : AppearanceAction
    data object NavigateToPalettePreview : AppearanceAction
    data object NavigateBack : AppearanceAction
}

@Composable
fun AppearanceSettingsScreen(
    viewModel: AppearanceSettingsViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToPalettePreview: () -> Unit = {},
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val currentLanguage by viewModel.currentLanguage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val systemInDark = isSystemInDarkTheme()
    val themeRevealController = LocalThemeRevealController.current

    AppearanceSettingsContent(
        settings = settings,
        currentLanguage = currentLanguage,
        modifier = modifier,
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
                is AppearanceAction.SelectLanguage -> {
                    if (viewModel.setLanguage(action.language)) {
                        context.findActivity()?.recreate()
                    }
                }
                AppearanceAction.ResetToDefaults -> {
                    val defaultSettings = AppearanceSettings.DEFAULT
                    val currentIsDark = settings.isDark(systemInDark)
                    val defaultIsDark = defaultSettings.isDark(systemInDark)
                    val willChangeSurface =
                        currentIsDark != defaultIsDark ||
                            (currentIsDark && settings.amoledDark != defaultSettings.amoledDark)
                    if (willChangeSurface && themeRevealController != null) {
                        themeRevealController.triggerReveal {
                            viewModel.resetToDefaults()
                        }
                    } else {
                        viewModel.resetToDefaults()
                    }
                }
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
    var showResetDialog by remember { mutableStateOf(false) }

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
    val cmfTertiaryDisplayColor = remember(
        isCmfStyle,
        currentTertiarySeedColor,
        currentSeedColor,
        effectiveStyle,
        effectiveSpec,
        settings.contrastLevel,
    ) {
        if (!isCmfStyle) {
            null
        } else {
            currentTertiarySeedColor ?: previewColorsForStyle(
                seed = currentSeedColor,
                style = effectiveStyle,
                specVersion = effectiveSpec,
                contrastLevel = settings.contrastLevel,
            ).tertiary
        }
    }

    val isAmoledAvailable = settings.darkMode != DarkModePreference.Light
    val hasCustomAppearance = remember(normalizedSettings) {
        normalizedSettings != AppearanceSettings.DEFAULT
    }

    AperireScaffold(
        title = stringResource(R.string.appearance_title),
        collapsingTitle = true,
        onBack = { onAction(AppearanceAction.NavigateBack) },
        actions = {
            IconButton(
                onClick = { showResetDialog = true },
                enabled = hasCustomAppearance,
            ) {
                Icon(
                    imageVector = AperireIcons.RestartAlt,
                    contentDescription = stringResource(R.string.appearance_reset),
                )
            }
        },
        modifier = modifier,
    ) { contentPadding ->
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "phone_mockup_hero") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            top = AppearanceDefaults.HeroTopPadding,
                            bottom = AppearanceDefaults.HeroBottomPadding
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    AperirePhoneMockupHero()
                }
            }

            item(key = "seed_color_row") {
                Box(modifier = Modifier.padding(bottom = AperireListSpacing.BlockGap)) {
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
                            DarkModePreference.System -> AperireIcons.BrightnessAuto
                            DarkModePreference.Light -> AperireIcons.LightMode
                            DarkModePreference.Dark -> AperireIcons.DarkMode
                        }
                    },
                    itemLabel = { stringResource(it.labelRes) },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(AppearanceDefaults.ThemeModeBottomSpacer))
            }

            segmentedGroup(
                keyPrefix = "appearance_amoled",
                bottomSpacing = AperireListSpacing.BlockGap,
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
                bottomSpacing = AperireListSpacing.BlockGap,
            ) {
                item(key = "appLanguage") {
                    SegmentedDropdownItem(
                        title = stringResource(R.string.appearance_language_title),
                        selectedValue = currentLanguage,
                        options = AppLanguage.entries,
                        onOptionSelected = { onAction(AppearanceAction.SelectLanguage(it)) },
                        icon = AperireIcons.Language,
                        labelProvider = { stringResource(it.labelRes) }
                    )
                }
            }

            item(key = "color_system_header") {
                SectionHeader(title = stringResource(R.string.appearance_color_system_title))
            }

            colorStyleSegmentedGroup(
                keyPrefix = "appearance_color_system",
                bottomSpacing = 0.dp,
                seedColor = currentSeedColor,
                selectedSpec = effectiveSpec,
                selectedStyle = effectiveStyle,
                selectedContrast = settings.contrastLevel,
                tertiarySeedColor = currentTertiarySeedColor,
                onSpecSelected = { onAction(AppearanceAction.SelectSpecVersion(it)) },
                onStyleSelected = { onAction(AppearanceAction.SelectPaletteStyle(it)) },
                onContrastSelected = { onAction(AppearanceAction.SelectContrastLevel(it)) },
                extraItemsAfterStyle = cmfTertiaryDisplayColor?.let { displayColor ->
                    {
                        item(key = "cmfTertiarySeed") {
                            CmfTertiarySeedItem(
                                tertiarySeedHex = settings.tertiarySeedColorHex,
                                displayColor = displayColor,
                                onPickColor = { showTertiaryColorDialog = true },
                                onClearColor = { onAction(AppearanceAction.SelectTertiarySeedColor(null)) },
                            )
                        }
                    }
                },
                extraItemsAtEnd = {
                    item(key = "palette_preview_entry") {
                        SegmentedNavigationItem(
                            title = stringResource(R.string.appearance_palette_preview_entry),
                            subtitle = stringResource(R.string.appearance_palette_preview_entry_desc),
                            icon = AperireIcons.Palette,
                            onClick = { onAction(AppearanceAction.NavigateToPalettePreview) }
                        )
                    }
                },
            )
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
        val initialTertiaryHex = remember(cmfTertiaryDisplayColor, currentSeedColor) {
            (cmfTertiaryDisplayColor ?: currentSeedColor).toHex()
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

    if (showResetDialog) {
        AperireConfirmDialog(
            title = stringResource(R.string.appearance_reset),
            message = stringResource(R.string.appearance_reset_message),
            icon = AperireIcons.RestartAlt,
            confirmText = stringResource(R.string.appearance_reset_confirm),
            dismissText = stringResource(R.string.action_cancel),
            onConfirm = {
                onAction(AppearanceAction.ResetToDefaults)
                showResetDialog = false
            },
            onDismiss = { showResetDialog = false },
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
    extraItemsAfterStyle: (SegmentedLazyGroupScope.() -> Unit)? = null,
    extraItemsAtEnd: (SegmentedLazyGroupScope.() -> Unit)? = null,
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
                icon = AperireIcons.AutoAwesome,
                labelProvider = { spec -> stringResource(spec.labelRes) }
            )
        }

        item(key = "paletteStyle") {
            val supportedStyles = remember(selectedSpec) { selectedSpec.supportedPaletteStyles() }
            SegmentedDropdownItem(
                title = stringResource(R.string.appearance_palette_style),
                selectedValue = selectedStyle,
                options = supportedStyles,
                onOptionSelected = onStyleSelected,
                icon = AperireIcons.Palette,
                labelProvider = { stringResource(it.labelRes) },
                pillLeadingContent = {
                    StyleFourZoneSwatch(
                        seedColor = seedColor,
                        style = selectedStyle,
                        specVersion = selectedSpec,
                        contrastLevel = selectedContrast,
                        tertiarySeedColor = tertiarySeedColor,
                        size = AppearanceDefaults.DropdownSwatchSize,
                        discSize = AppearanceDefaults.DropdownSwatchDiscSize,
                        coreSize = AppearanceDefaults.DropdownSwatchCoreSize,
                    )
                },
                itemLeadingContent = { style ->
                    StyleFourZoneSwatch(
                        seedColor = seedColor,
                        style = style,
                        specVersion = selectedSpec,
                        contrastLevel = selectedContrast,
                        tertiarySeedColor = tertiarySeedColor,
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
                icon = AperireIcons.Contrast,
                labelProvider = { level -> stringResource(level.labelRes) }
            )
        }

        if (extraItemsAtEnd != null) {
            extraItemsAtEnd()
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
                imageVector = AperireIcons.Colorize,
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
                            imageVector = AperireIcons.Close,
                            contentDescription = stringResource(R.string.appearance_cmf_tertiary_seed_reset),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(AppearanceDefaults.TertiaryPreviewSize)
                        .clip(ExpressiveShapes.extraSmall)
                        .background(displayColor)
                        .border(
                            width = 1.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                            shape = ExpressiveShapes.extraSmall,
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
internal fun SeedColorFourZoneRow(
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
        horizontalArrangement = Arrangement.spacedBy(AperireListSpacing.BlockGap),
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
                role = Role.Button,
                contentDescription = stringResource(R.string.appearance_seed_color_custom)
            ) {
                Icon(
                    imageVector = AperireIcons.Colorize,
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
    size: Dp = AppearanceDefaults.SwatchSize,
    onClick: (() -> Unit)? = null,
    role: Role = Role.RadioButton,
    shape: Shape = AppearanceDefaults.SwatchShape,
    containerColor: Color = MaterialTheme.colorScheme.surfaceBright,
    contentDescription: String? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val interactiveModifier = when {
        onClick == null -> Modifier
        role == Role.RadioButton -> Modifier.selectable(
            selected = isSelected,
            role = Role.RadioButton,
            onClick = onClick,
        )
        else -> Modifier.clickable(role = role, onClick = onClick)
    }
    val descriptionModifier = if (onClick != null && contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(containerColor)
            .then(interactiveModifier)
            .then(
                if (isSelected) {
                    Modifier.border(
                        AppearanceDefaults.SwatchSelectedBorderWidth,
                        MaterialTheme.colorScheme.onSurface,
                        shape
                    )
                } else {
                    Modifier
                }
            )
            .then(descriptionModifier),
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
internal fun FourZoneSquareSwatch(
    colors: FourZoneColors,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = AppearanceDefaults.SwatchSize,
    onClick: (() -> Unit)? = null,
    contentDescription: String? = null,
    discSize: Dp = AppearanceDefaults.SwatchDiscSize,
    coreSize: Dp = AppearanceDefaults.SwatchCoreSize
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
                    imageVector = AperireIcons.Check,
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
        shape = AppearanceDefaults.MockupFrameShape,
        color = MaterialTheme.colorScheme.canvasContainer,
        modifier = Modifier
            .width(AppearanceDefaults.MockupWidth)
            .height(AppearanceDefaults.MockupHeight)
            .border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, AppearanceDefaults.MockupFrameShape)
            .clearAndSetSemantics { }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AperireListSpacing.BlockGap)) {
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
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Icon(
                            imageVector = AperireIcons.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AppearanceDefaults.MockupCardShape)
                        .background(MaterialTheme.colorScheme.surfaceBright)
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(46.dp)
                            .clip(AppearanceDefaults.MockupCoverShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = AperireIcons.MenuBook,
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

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AppearanceDefaults.MockupSubCardShape)
                        .background(MaterialTheme.colorScheme.surfaceBright)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    val skeletonColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                        alpha = AppearanceDefaults.MOCKUP_SKELETON_ALPHA
                    )
                    MockupSkeletonLine(widthFraction = 0.92f, color = skeletonColor)
                    MockupSkeletonLine(widthFraction = 0.78f, color = skeletonColor)
                    MockupSkeletonLine(widthFraction = 0.55f, color = skeletonColor)
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                MockupDockCircle(
                    icon = AperireIcons.Search,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(
                        alpha = AppearanceDefaults.MOCKUP_DOCK_SURFACE_ALPHA
                    ),
                    iconTint = MaterialTheme.colorScheme.primary,
                )

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(AppearanceDefaults.MockupDockPillHeight)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = AperireIcons.MenuBook,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                    Icon(
                        imageVector = AperireIcons.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Icon(
                        imageVector = AperireIcons.Settings,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                }

                MockupDockCircle(
                    icon = AperireIcons.AutoStories,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }
}

@Composable
private fun MockupSkeletonLine(
    widthFraction: Float,
    color: Color,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth(widthFraction)
            .height(4.dp)
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
private fun MockupDockCircle(
    icon: ImageVector,
    containerColor: Color,
    iconTint: Color,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(AppearanceDefaults.MockupDockCircleSize)
            .clip(CircleShape)
            .background(containerColor)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(15.dp)
        )
    }
}

@Composable
private fun MockupMiniBookItem(
    modifier: Modifier = Modifier,
    accentColor: Color
) {
    Row(
        modifier = modifier
            .height(64.dp)
            .clip(AppearanceDefaults.MockupSubCardShape)
            .background(MaterialTheme.colorScheme.surfaceBright)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(22.dp)
                .height(34.dp)
                .clip(AppearanceDefaults.MockupMiniCoverShape)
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
