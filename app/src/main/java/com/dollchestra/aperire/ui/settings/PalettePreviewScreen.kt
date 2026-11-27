package com.dollchestra.aperire.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.ContrastLevelPreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import com.dollchestra.aperire.domain.system.SYSTEM_DYNAMIC_COLOR_HEX
import com.dollchestra.aperire.domain.system.resolveSpecVersion
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.ColorPickerDialog
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.CardShape
import com.dollchestra.aperire.ui.designsystem.theme.buildAppColorScheme
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import com.dollchestra.aperire.ui.designsystem.theme.getSystemDynamicSwatch
import com.dollchestra.aperire.ui.designsystem.theme.parseHexColor
import com.dollchestra.aperire.ui.designsystem.theme.parseOptionalHexColor
import com.dollchestra.aperire.ui.designsystem.theme.resolveDynamicScheme
import com.dollchestra.aperire.ui.designsystem.theme.toHex
import java.util.Locale

// region 1. 入口与配置契约

private val StandardTones = listOf(0, 10, 20, 30, 40, 50, 60, 70, 80, 90, 95, 98, 99, 100)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PalettePreviewScreen(
    settings: AppearanceSettings,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    val currentSeedColor = remember(settings.seedColorHex) {
        if (settings.seedColorHex == SYSTEM_DYNAMIC_COLOR_HEX) {
            getSystemDynamicSwatch(context).primary
        } else {
            parseHexColor(settings.seedColorHex)
        }
    }

    val systemInDark = isSystemInDarkTheme()
    val isAppDark = settings.isDark(systemInDark)
    val initialNormalized = remember(settings) { settings.normalized() }

    var previewDark by remember(isAppDark) { mutableStateOf(isAppDark) }
    var previewStyle by remember(initialNormalized.paletteStyle) { mutableStateOf(initialNormalized.paletteStyle) }
    var previewSpec by remember(initialNormalized.specVersion) { mutableStateOf(initialNormalized.specVersion) }
    var previewContrast by remember(settings.contrastLevel) { mutableStateOf(settings.contrastLevel) }
    var previewTertiaryHex by remember(settings.tertiarySeedColorHex) { mutableStateOf(settings.tertiarySeedColorHex) }
    var showTertiaryColorDialog by remember { mutableStateOf(false) }

    val effectiveSpec = previewSpec
    val effectiveStyle = effectiveSpec.resolvePaletteStyle(previewStyle)
    val isCmfStyle = effectiveStyle == PaletteStylePreference.Cmf
    val effectiveTertiaryColor = remember(previewTertiaryHex, isCmfStyle) {
        if (isCmfStyle) parseOptionalHexColor(previewTertiaryHex) else null
    }

    val dynamicScheme = remember(
        currentSeedColor,
        effectiveStyle,
        effectiveSpec,
        previewDark,
        previewContrast,
        effectiveTertiaryColor,
    ) {
        resolveDynamicScheme(
            seedColor = currentSeedColor,
            isDark = previewDark,
            style = effectiveStyle,
            specVersion = effectiveSpec,
            contrastLevel = previewContrast,
            tertiarySeedColor = effectiveTertiaryColor,
        )
    }

    val previewColorScheme = remember(
        currentSeedColor,
        effectiveStyle,
        effectiveSpec,
        previewDark,
        settings.amoledDark,
        previewContrast,
        effectiveTertiaryColor,
        dynamicScheme,
    ) {
        buildAppColorScheme(
            seedColor = currentSeedColor,
            isDark = previewDark,
            isAmoled = settings.amoledDark,
            style = effectiveStyle,
            specVersion = effectiveSpec,
            contrastLevel = previewContrast,
            tertiarySeedColor = effectiveTertiaryColor,
            dynamicScheme = dynamicScheme,
        )
    }

    val shadowColor = remember(dynamicScheme) {
        Color(dynamicScheme.shadow)
    }

    val tonalPalettes = remember(dynamicScheme) {
        listOf(
            R.string.color_role_palette_primary to dynamicScheme.primaryPalette,
            R.string.color_role_palette_secondary to dynamicScheme.secondaryPalette,
            R.string.color_role_palette_tertiary to dynamicScheme.tertiaryPalette,
            R.string.color_role_palette_neutral to dynamicScheme.neutralPalette,
            R.string.color_role_palette_neutral_variant to dynamicScheme.neutralVariantPalette
        ).map { (nameRes, palette) ->
            TonalPaletteData(
                nameRes = nameRes,
                tones = StandardTones.map { tone ->
                    val colorArgb = palette.tone(tone)
                    ToneSwatch(
                        tone = tone,
                        color = Color(colorArgb),
                        hex = String.format(Locale.US, "#%06X", 0xFFFFFF and colorArgb)
                    )
                }
            )
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 600.dp
        val isRolesLandscape = maxWidth >= 680.dp

        AperireScaffold(
            title = stringResource(R.string.palette_preview_title),
            onBack = onBack,
            actions = {
                IconButton(
                    onClick = { previewDark = !previewDark }
                ) {
                    Icon(
                        imageVector = if (previewDark) Icons.Default.DarkMode else Icons.Default.LightMode,
                        contentDescription = stringResource(
                            if (previewDark) R.string.appearance_theme_mode_dark else R.string.appearance_theme_mode_light
                        ),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            },
            extendedHeader = {
                StickyPreviewControlsBar(
                    selectedStyle = effectiveStyle,
                    onStyleSelected = { newStyle ->
                        previewStyle = newStyle
                        previewSpec = newStyle.resolveSpecVersion(previewSpec)
                    },
                    selectedSpec = effectiveSpec,
                    onSpecSelected = { newSpec ->
                        previewSpec = newSpec
                        previewStyle = newSpec.resolvePaletteStyle(previewStyle)
                    },
                    selectedContrast = previewContrast,
                    onContrastSelect = { previewContrast = it },
                    isWide = isWide
                )
            }
        ) { contentPadding ->
            LazyColumn(
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item(key = "seed_color_header") {
                    SeedColorHeader(
                        seedColor = currentSeedColor,
                        isCmfStyle = isCmfStyle,
                        tertiarySeedHex = previewTertiaryHex,
                        fallbackTertiaryColor = previewColorScheme.tertiary,
                        onPickTertiarySeed = { showTertiaryColorDialog = true },
                        onResetTertiarySeed = { previewTertiaryHex = null },
                    )
                }

                item(key = "tonal_palettes") {
                    TonalPalettesSection(
                        tonalPalettes = tonalPalettes,
                        isWide = isWide,
                        onCopyColor = { hex -> copyColorToClipboard(context, hex) }
                    )
                }

                item(key = "semantic_roles_header") {
                    Column(modifier = Modifier.padding(horizontal = 4.dp)) {
                        Text(
                            text = stringResource(R.string.palette_preview_roles_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.palette_preview_roles_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                item(key = "semantic_roles_accent") {
                    Surface(
                        shape = CardShape,
                        color = MaterialTheme.colorScheme.surfaceBright,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(modifier = Modifier.padding(16.dp)) {
                            if (isRolesLandscape) {
                                SemanticTonalRolesLandscapeRow(scheme = previewColorScheme, onCopyColor = { copyColorToClipboard(context, it) })
                            } else {
                                SemanticTonalRolesPortraitColumn(scheme = previewColorScheme, onCopyColor = { copyColorToClipboard(context, it) })
                            }
                        }
                    }
                }

                item(key = "semantic_roles_fixed") {
                    Surface(
                        shape = CardShape,
                        color = MaterialTheme.colorScheme.surfaceBright,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = stringResource(R.string.palette_preview_fixed_roles),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            SemanticFixedRolesRow(
                                scheme = previewColorScheme,
                                isLandscape = isRolesLandscape,
                                onCopyColor = { copyColorToClipboard(context, it) },
                            )
                        }
                    }
                }

                item(key = "semantic_roles_surfaces") {
                    Surface(
                        shape = CardShape,
                        color = MaterialTheme.colorScheme.surfaceBright,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = stringResource(R.string.palette_preview_surfaces_containers),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (isRolesLandscape) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    SemanticSurfacesBlock(
                                        scheme = previewColorScheme,
                                        onCopyColor = { copyColorToClipboard(context, it) },
                                        modifier = Modifier.weight(3f),
                                    )
                                    SemanticInverseAndUtilitiesBlock(
                                        scheme = previewColorScheme,
                                        shadowColor = shadowColor,
                                        onCopyColor = { copyColorToClipboard(context, it) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            } else {
                                SemanticSurfacesBlock(
                                    scheme = previewColorScheme,
                                    onCopyColor = { copyColorToClipboard(context, it) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.palette_preview_inverse_utilities),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                SemanticInverseAndUtilitiesBlock(
                                    scheme = previewColorScheme,
                                    shadowColor = shadowColor,
                                    onCopyColor = { copyColorToClipboard(context, it) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTertiaryColorDialog) {
        ColorPickerDialog(
            title = stringResource(R.string.appearance_cmf_tertiary_seed_dialog_title),
            initialColorHex = previewTertiaryHex ?: previewColorScheme.tertiary.toHex(),
            onConfirm = { hex ->
                previewTertiaryHex = hex
                showTertiaryColorDialog = false
            },
            onDismiss = { showTertiaryColorDialog = false }
        )
    }
}

// endregion

// region 2. 状态流与交互骨架

@Composable
private fun SeedColorHeader(
    seedColor: Color,
    isCmfStyle: Boolean,
    tertiarySeedHex: String?,
    fallbackTertiaryColor: Color,
    onPickTertiarySeed: () -> Unit,
    onResetTertiarySeed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tertiaryColor = remember(tertiarySeedHex, fallbackTertiaryColor) {
        parseOptionalHexColor(tertiarySeedHex) ?: fallbackTertiaryColor
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(seedColor)
                    .border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = String.format(Locale.US, "#%06X", 0xFFFFFF and seedColor.toArgb()),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        if (isCmfStyle) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onPickTertiarySeed)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(tertiaryColor)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    )
                    Text(
                        text = tertiarySeedHex?.uppercase(Locale.US)
                            ?: stringResource(R.string.appearance_cmf_tertiary_seed),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!tertiarySeedHex.isNullOrBlank()) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.appearance_cmf_tertiary_seed_reset),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(15.dp)
                                .clickable(onClick = onResetTertiarySeed)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Colorize,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StickyPreviewControlsBar(
    selectedStyle: PaletteStylePreference,
    onStyleSelected: (PaletteStylePreference) -> Unit,
    selectedSpec: ColorSpecVersion,
    onSpecSelected: (ColorSpecVersion) -> Unit,
    selectedContrast: ContrastLevelPreference,
    onContrastSelect: (ContrastLevelPreference) -> Unit,
    isWide: Boolean,
    modifier: Modifier = Modifier
) {
    val supportedStyles = remember(selectedSpec) { selectedSpec.supportedPaletteStyles() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.canvasContainer)
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                if (isWide) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ButtonGroup(
                                items = ColorSpecVersion.entries,
                                selectedItem = selectedSpec,
                                onItemSelected = onSpecSelected,
                                variant = ButtonGroupVariant.Connected,
                                modifier = Modifier.weight(1.25f),
                                itemLabel = { stringResource(it.labelRes) }
                            )

                            ButtonGroup(
                                items = ContrastLevelPreference.entries,
                                selectedItem = selectedContrast,
                                onItemSelected = onContrastSelect,
                                variant = ButtonGroupVariant.Connected,
                                modifier = Modifier.weight(1f),
                                itemLabel = { stringResource(it.labelRes) }
                            )
                        }

                        ButtonGroup(
                            items = supportedStyles,
                            selectedItem = selectedStyle,
                            onItemSelected = onStyleSelected,
                            variant = ButtonGroupVariant.Scrollable,
                            modifier = Modifier.fillMaxWidth(),
                            itemLabel = { stringResource(it.labelRes) }
                        )
                    }
                } else {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ButtonGroup(
                            items = ColorSpecVersion.entries,
                            selectedItem = selectedSpec,
                            onItemSelected = onSpecSelected,
                            variant = ButtonGroupVariant.Connected,
                            itemLabel = { stringResource(it.labelRes) }
                        )

                        ButtonGroup(
                            items = ContrastLevelPreference.entries,
                            selectedItem = selectedContrast,
                            onItemSelected = onContrastSelect,
                            variant = ButtonGroupVariant.Connected,
                            itemLabel = { stringResource(it.labelRes) }
                        )

                        ButtonGroup(
                            items = supportedStyles,
                            selectedItem = selectedStyle,
                            onItemSelected = onStyleSelected,
                            variant = ButtonGroupVariant.Scrollable,
                            itemLabel = { stringResource(it.labelRes) }
                        )
                    }
                }
            }
        }
    }
}

// endregion

// region 3. 渲染主干与全景模块

@Composable
private fun TonalPalettesSection(
    tonalPalettes: List<TonalPaletteData>,
    isWide: Boolean,
    onCopyColor: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceBright,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.palette_preview_tonal_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.palette_preview_tonal_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(16.dp))

            if (isWide) {
                TonalPalettesLandscapeLayout(
                    palettes = tonalPalettes,
                    onCopyColor = onCopyColor
                )
            } else {
                TonalPalettesPortraitLayout(
                    palettes = tonalPalettes,
                    onCopyColor = onCopyColor
                )
            }
        }
    }
}

@Composable
private fun TonalPalettesPortraitLayout(
    palettes: List<TonalPaletteData>,
    onCopyColor: (String) -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        palettes.forEach { palette ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .padding(horizontal = 2.dp)
                ) {
                    Text(
                        text = stringResource(palette.nameRes),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        fontSize = 10.sp,
                        lineHeight = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                ) {
                    palette.tones.forEach { swatch ->
                        val textColor = if (swatch.tone <= 50) Color.White else Color.Black

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(26.dp)
                                .background(swatch.color)
                                .clickable { onCopyColor(swatch.hex) }
                        ) {
                            Text(
                                text = swatch.tone.toString(),
                                color = textColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TonalPalettesLandscapeLayout(
    palettes: List<TonalPaletteData>,
    onCopyColor: (String) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        palettes.forEach { palette ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(palette.nameRes),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.width(115.dp)
                )

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                ) {
                    palette.tones.forEach { swatch ->
                        val textColor = if (swatch.tone <= 50) Color.White else Color.Black

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .background(swatch.color)
                                .clickable { onCopyColor(swatch.hex) }
                        ) {
                            Text(
                                text = swatch.tone.toString(),
                                color = textColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SemanticTonalRolesLandscapeRow(
    scheme: ColorScheme,
    onCopyColor: (String) -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        SemanticTonalStack(
            roleRes = R.string.color_role_primary,
            onRoleRes = R.string.color_role_on_primary,
            containerRoleRes = R.string.color_role_primary_container,
            onContainerRoleRes = R.string.color_role_on_primary_container,
            color = scheme.primary,
            onColor = scheme.onPrimary,
            containerColor = scheme.primaryContainer,
            onContainerColor = scheme.onPrimaryContainer,
            onCopyColor = onCopyColor,
            modifier = Modifier.weight(1f)
        )
        SemanticTonalStack(
            roleRes = R.string.color_role_secondary,
            onRoleRes = R.string.color_role_on_secondary,
            containerRoleRes = R.string.color_role_secondary_container,
            onContainerRoleRes = R.string.color_role_on_secondary_container,
            color = scheme.secondary,
            onColor = scheme.onSecondary,
            containerColor = scheme.secondaryContainer,
            onContainerColor = scheme.onSecondaryContainer,
            onCopyColor = onCopyColor,
            modifier = Modifier.weight(1f)
        )
        SemanticTonalStack(
            roleRes = R.string.color_role_tertiary,
            onRoleRes = R.string.color_role_on_tertiary,
            containerRoleRes = R.string.color_role_tertiary_container,
            onContainerRoleRes = R.string.color_role_on_tertiary_container,
            color = scheme.tertiary,
            onColor = scheme.onTertiary,
            containerColor = scheme.tertiaryContainer,
            onContainerColor = scheme.onTertiaryContainer,
            onCopyColor = onCopyColor,
            modifier = Modifier.weight(1f)
        )
        SemanticTonalStack(
            roleRes = R.string.color_role_error,
            onRoleRes = R.string.color_role_on_error,
            containerRoleRes = R.string.color_role_error_container,
            onContainerRoleRes = R.string.color_role_on_error_container,
            color = scheme.error,
            onColor = scheme.onError,
            containerColor = scheme.errorContainer,
            onContainerColor = scheme.onErrorContainer,
            onCopyColor = onCopyColor,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun SemanticTonalRolesPortraitColumn(
    scheme: ColorScheme,
    onCopyColor: (String) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            SemanticTonalStack(
                roleRes = R.string.color_role_primary,
                onRoleRes = R.string.color_role_on_primary,
                containerRoleRes = R.string.color_role_primary_container,
                onContainerRoleRes = R.string.color_role_on_primary_container,
                color = scheme.primary,
                onColor = scheme.onPrimary,
                containerColor = scheme.primaryContainer,
                onContainerColor = scheme.onPrimaryContainer,
                onCopyColor = onCopyColor,
                modifier = Modifier.weight(1f)
            )
            SemanticTonalStack(
                roleRes = R.string.color_role_secondary,
                onRoleRes = R.string.color_role_on_secondary,
                containerRoleRes = R.string.color_role_secondary_container,
                onContainerRoleRes = R.string.color_role_on_secondary_container,
                color = scheme.secondary,
                onColor = scheme.onSecondary,
                containerColor = scheme.secondaryContainer,
                onContainerColor = scheme.onSecondaryContainer,
                onCopyColor = onCopyColor,
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            SemanticTonalStack(
                roleRes = R.string.color_role_tertiary,
                onRoleRes = R.string.color_role_on_tertiary,
                containerRoleRes = R.string.color_role_tertiary_container,
                onContainerRoleRes = R.string.color_role_on_tertiary_container,
                color = scheme.tertiary,
                onColor = scheme.onTertiary,
                containerColor = scheme.tertiaryContainer,
                onContainerColor = scheme.onTertiaryContainer,
                onCopyColor = onCopyColor,
                modifier = Modifier.weight(1f)
            )
            SemanticTonalStack(
                roleRes = R.string.color_role_error,
                onRoleRes = R.string.color_role_on_error,
                containerRoleRes = R.string.color_role_error_container,
                onContainerRoleRes = R.string.color_role_on_error_container,
                color = scheme.error,
                onColor = scheme.onError,
                containerColor = scheme.errorContainer,
                onContainerColor = scheme.onErrorContainer,
                onCopyColor = onCopyColor,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun SemanticFixedRolesRow(
    scheme: ColorScheme,
    isLandscape: Boolean,
    onCopyColor: (String) -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(if (isLandscape) 8.dp else 6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        SemanticFixedStack(
            fixedRoleRes = R.string.color_role_primary_fixed,
            fixedDimRoleRes = R.string.color_role_primary_fixed_dim,
            onFixedRoleRes = R.string.color_role_on_primary_fixed,
            onFixedVariantRoleRes = R.string.color_role_on_primary_fixed_variant,
            fixedColor = scheme.primaryFixed,
            fixedDimColor = scheme.primaryFixedDim,
            onFixedColor = scheme.onPrimaryFixed,
            onFixedVariantColor = scheme.onPrimaryFixedVariant,
            onCopyColor = onCopyColor,
            modifier = Modifier.weight(1f)
        )
        SemanticFixedStack(
            fixedRoleRes = R.string.color_role_secondary_fixed,
            fixedDimRoleRes = R.string.color_role_secondary_fixed_dim,
            onFixedRoleRes = R.string.color_role_on_secondary_fixed,
            onFixedVariantRoleRes = R.string.color_role_on_secondary_fixed_variant,
            fixedColor = scheme.secondaryFixed,
            fixedDimColor = scheme.secondaryFixedDim,
            onFixedColor = scheme.onSecondaryFixed,
            onFixedVariantColor = scheme.onSecondaryFixedVariant,
            onCopyColor = onCopyColor,
            modifier = Modifier.weight(1f)
        )
        SemanticFixedStack(
            fixedRoleRes = R.string.color_role_tertiary_fixed,
            fixedDimRoleRes = R.string.color_role_tertiary_fixed_dim,
            onFixedRoleRes = R.string.color_role_on_tertiary_fixed,
            onFixedVariantRoleRes = R.string.color_role_on_tertiary_fixed_variant,
            fixedColor = scheme.tertiaryFixed,
            fixedDimColor = scheme.tertiaryFixedDim,
            onFixedColor = scheme.onTertiaryFixed,
            onFixedVariantColor = scheme.onTertiaryFixedVariant,
            onCopyColor = onCopyColor,
            modifier = Modifier.weight(1f)
        )
        if (isLandscape) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

// endregion

// region 4. 底层单元组件与工具实现

@Composable
private fun SemanticTonalStack(
    @StringRes roleRes: Int,
    @StringRes onRoleRes: Int,
    @StringRes containerRoleRes: Int,
    @StringRes onContainerRoleRes: Int,
    color: Color,
    onColor: Color,
    containerColor: Color,
    onContainerColor: Color,
    onCopyColor: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
    ) {
        SemanticTile(name = stringResource(roleRes), bgColor = color, contentColor = onColor, onCopyColor = onCopyColor, modifier = Modifier.fillMaxWidth())
        SemanticTile(name = stringResource(onRoleRes), bgColor = onColor, contentColor = color, onCopyColor = onCopyColor, modifier = Modifier.fillMaxWidth())
        SemanticTile(name = stringResource(containerRoleRes), bgColor = containerColor, contentColor = onContainerColor, onCopyColor = onCopyColor, modifier = Modifier.fillMaxWidth())
        SemanticTile(name = stringResource(onContainerRoleRes), bgColor = onContainerColor, contentColor = containerColor, onCopyColor = onCopyColor, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun SemanticFixedStack(
    @StringRes fixedRoleRes: Int,
    @StringRes fixedDimRoleRes: Int,
    @StringRes onFixedRoleRes: Int,
    @StringRes onFixedVariantRoleRes: Int,
    fixedColor: Color,
    fixedDimColor: Color,
    onFixedColor: Color,
    onFixedVariantColor: Color,
    onCopyColor: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
    ) {
        SemanticTile(name = stringResource(fixedRoleRes), bgColor = fixedColor, contentColor = onFixedColor, onCopyColor = onCopyColor, modifier = Modifier.fillMaxWidth())
        SemanticTile(name = stringResource(fixedDimRoleRes), bgColor = fixedDimColor, contentColor = onFixedColor, onCopyColor = onCopyColor, modifier = Modifier.fillMaxWidth())
        SemanticTile(name = stringResource(onFixedRoleRes), bgColor = onFixedColor, contentColor = fixedColor, onCopyColor = onCopyColor, modifier = Modifier.fillMaxWidth())
        SemanticTile(name = stringResource(onFixedVariantRoleRes), bgColor = onFixedVariantColor, contentColor = fixedColor, onCopyColor = onCopyColor, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun SemanticSurfacesBlock(
    scheme: ColorScheme,
    onCopyColor: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = modifier
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
        ) {
            SemanticTile(name = stringResource(R.string.color_role_surface_dim), bgColor = scheme.surfaceDim, contentColor = scheme.onSurface, onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
            SemanticTile(name = stringResource(R.string.color_role_surface), bgColor = scheme.surface, contentColor = scheme.onSurface, onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
            SemanticTile(name = stringResource(R.string.color_role_surface_bright), bgColor = scheme.surfaceBright, contentColor = scheme.onSurface, onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
        ) {
            SemanticTile(name = stringResource(R.string.color_role_surface_container_lowest), bgColor = scheme.surfaceContainerLowest, contentColor = scheme.onSurface, onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
            SemanticTile(name = stringResource(R.string.color_role_surface_container_low), bgColor = scheme.surfaceContainerLow, contentColor = scheme.onSurface, onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
            SemanticTile(name = stringResource(R.string.color_role_surface_container), bgColor = scheme.surfaceContainer, contentColor = scheme.onSurface, onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
            SemanticTile(name = stringResource(R.string.color_role_surface_container_high), bgColor = scheme.surfaceContainerHigh, contentColor = scheme.onSurface, onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
            SemanticTile(name = stringResource(R.string.color_role_surface_container_highest), bgColor = scheme.surfaceContainerHighest, contentColor = scheme.onSurface, onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
        ) {
            SemanticTile(name = stringResource(R.string.color_role_on_surface), bgColor = scheme.onSurface, contentColor = scheme.surface, onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
            SemanticTile(name = stringResource(R.string.color_role_on_surface_variant), bgColor = scheme.onSurfaceVariant, contentColor = scheme.surface, onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
            SemanticTile(name = stringResource(R.string.color_role_outline), bgColor = scheme.outline, contentColor = scheme.surface, onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
            SemanticTile(name = stringResource(R.string.color_role_outline_variant), bgColor = scheme.outlineVariant, contentColor = scheme.surface, onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun SemanticInverseAndUtilitiesBlock(
    scheme: ColorScheme,
    shadowColor: Color,
    onCopyColor: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
    ) {
        SemanticTile(name = stringResource(R.string.color_role_inverse_surface), bgColor = scheme.inverseSurface, contentColor = scheme.inverseOnSurface, onCopyColor = onCopyColor, modifier = Modifier.fillMaxWidth())
        SemanticTile(name = stringResource(R.string.color_role_inverse_on_surface), bgColor = scheme.inverseOnSurface, contentColor = scheme.inverseSurface, onCopyColor = onCopyColor, modifier = Modifier.fillMaxWidth())
        SemanticTile(name = stringResource(R.string.color_role_inverse_primary), bgColor = scheme.inversePrimary, contentColor = scheme.inverseSurface, onCopyColor = onCopyColor, modifier = Modifier.fillMaxWidth())
        Row(modifier = Modifier.fillMaxWidth()) {
            SemanticTile(name = stringResource(R.string.color_role_scrim), bgColor = scheme.scrim, contentColor = Color.White, onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
            SemanticTile(name = stringResource(R.string.color_role_shadow), bgColor = shadowColor, contentColor = Color.White, onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun SemanticTile(
    name: String,
    bgColor: Color,
    contentColor: Color,
    onCopyColor: (String) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 46.dp
) {
    val hex = remember(bgColor) {
        String.format(Locale.US, "#%06X", 0xFFFFFF and bgColor.toArgb())
    }

    Box(
        modifier = modifier
            .height(height)
            .background(bgColor)
            .clickable { onCopyColor(hex) }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Column(verticalArrangement = Arrangement.Center) {
            Text(
                text = name,
                color = contentColor,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = 11.sp
            )
            Text(
                text = hex,
                color = contentColor.copy(alpha = 0.8f),
                style = MaterialTheme.typography.labelSmall,
                fontSize = 9.sp
            )
        }
    }
}

private fun copyColorToClipboard(context: Context, hex: String) {
    runCatching {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = ClipData.newPlainText(context.getString(R.string.palette_preview_clipboard_label), hex)
        clipboard?.setPrimaryClip(clip)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(
                context,
                context.getString(R.string.palette_preview_copied, hex),
                Toast.LENGTH_SHORT
            ).show()
        }
    }
}

data class ToneSwatch(
    val tone: Int,
    val color: Color,
    val hex: String
)

data class TonalPaletteData(
    @get:StringRes val nameRes: Int,
    val tones: List<ToneSwatch>
)

@Preview(name = "Palette Preview Screen Preview", showBackground = true)
@Composable
private fun PalettePreviewScreenPreview() {
    AperireTheme {
        PalettePreviewScreen(
            settings = AppearanceSettings(),
            onBack = {}
        )
    }
}

// endregion
