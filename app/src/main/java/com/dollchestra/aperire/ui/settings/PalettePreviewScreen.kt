package com.dollchestra.aperire.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.ContrastLevelPreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import com.dollchestra.aperire.domain.system.resolveSpecVersion
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuItem
import com.dollchestra.aperire.ui.designsystem.kit.AperirePopoverMenu
import com.dollchestra.aperire.ui.designsystem.kit.AperireContentWidth
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.ColorPickerDialog
import com.dollchestra.aperire.ui.designsystem.kit.PopoverAlignment
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.CardShape
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.buildAppColorScheme
import com.dollchestra.aperire.ui.designsystem.theme.parseOptionalHexColor
import com.dollchestra.aperire.ui.designsystem.theme.resolveDynamicScheme
import com.dollchestra.aperire.ui.designsystem.theme.resolveSeedColor
import com.dollchestra.aperire.ui.designsystem.theme.toHex
import com.dollchestra.aperire.ui.designsystem.theme.toRgbHex
import java.util.Locale

// region 1. 入口与配置契约

private object PalettePreviewDefaults {
    const val TAG = "PalettePreviewScreen"
    const val CONTROLS_KEY_PREFIX = "palette_preview_controls"
    const val TONE_DARK_THRESHOLD = 50
    const val STACK_BORDER_ALPHA = 0.3f
    const val DIVIDER_ALPHA = 0.25f
    const val HEX_TEXT_ALPHA = 0.8f

    val WideLayoutBreakpoint = 600.dp
    val RolesLandscapeBreakpoint = 680.dp
    val PopoverWidth = 272.dp
    val PopoverMaxHeight = 360.dp
    val SectionSpacing = 16.dp
    val TonalStripShape = RoundedCornerShape(6.dp)
    val TileHeight = 46.dp
    val StandardTones = listOf(0, 10, 20, 30, 40, 50, 60, 70, 80, 90, 95, 98, 99, 100)

    val TopBarControlsEnter = fadeIn(animationSpec = MotionTokens.SnappyNoBounceFloat) +
        scaleIn(initialScale = 0.85f, animationSpec = MotionTokens.BouncyInteractiveFloat) +
        expandHorizontally(expandFrom = Alignment.End, animationSpec = MotionTokens.SmoothPlacementIntSize)
    val TopBarControlsExit = fadeOut(animationSpec = MotionTokens.SnappyNoBounceFloat) +
        scaleOut(targetScale = 0.85f, animationSpec = MotionTokens.SnappyNoBounceFloat) +
        shrinkHorizontally(shrinkTowards = Alignment.End, animationSpec = MotionTokens.SmoothPlacementIntSize)
}

private enum class PreviewMenuPage {
    Root,
    Spec,
    Style,
    Contrast,
}

@Immutable
private data class ToneSwatch(
    val tone: Int,
    val color: Color,
    val hex: String
)

@Immutable
private data class TonalPaletteData(
    @get:StringRes val nameRes: Int,
    val tones: List<ToneSwatch>
)

@Immutable
private data class RoleTileSpec(
    @get:StringRes val nameRes: Int,
    val bgColor: Color,
    val contentColor: Color,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PalettePreviewScreen(
    settings: AppearanceSettings,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val onCopyColor = remember(context) {
        { hex: String -> copyColorToClipboard(context, hex) }
    }

    val currentSeedColor = remember(settings.seedColorHex, context) {
        resolveSeedColor(context, settings.seedColorHex)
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
    var controlsMenuExpanded by remember { mutableStateOf(false) }
    var controlsMenuPage by remember { mutableStateOf(PreviewMenuPage.Root) }

    val listState = rememberLazyListState()
    val showTopBarControlsMenu by remember(listState) {
        derivedStateOf {
            val visibleItems = listState.layoutInfo.visibleItemsInfo
            if (visibleItems.isEmpty()) {
                false
            } else {
                visibleItems.none { item ->
                    val isControlItem = (item.key as? String)
                        ?.startsWith(PalettePreviewDefaults.CONTROLS_KEY_PREFIX) == true
                    isControlItem && item.offset + item.size > 0
                }
            }
        }
    }

    LaunchedEffect(showTopBarControlsMenu) {
        if (!showTopBarControlsMenu) {
            controlsMenuExpanded = false
        }
    }

    val effectiveStyle = previewSpec.resolvePaletteStyle(previewStyle)
    val isCmfStyle = effectiveStyle == PaletteStylePreference.Cmf
    val effectiveTertiaryColor = remember(previewTertiaryHex, isCmfStyle) {
        if (isCmfStyle) parseOptionalHexColor(previewTertiaryHex) else null
    }

    val dynamicScheme = remember(
        currentSeedColor,
        effectiveStyle,
        previewSpec,
        previewDark,
        previewContrast,
        effectiveTertiaryColor,
    ) {
        resolveDynamicScheme(
            seedColor = currentSeedColor,
            isDark = previewDark,
            style = effectiveStyle,
            specVersion = previewSpec,
            contrastLevel = previewContrast,
            tertiarySeedColor = effectiveTertiaryColor,
        )
    }

    // 仅纯黑模式需透传已有 DynamicScheme，其余路径留空以命中 appColorSchemeCache。
    val pureDarkDynamicScheme = if (previewDark && settings.amoledDark) dynamicScheme else null
    val previewColorScheme = remember(
        currentSeedColor,
        effectiveStyle,
        previewSpec,
        previewDark,
        settings.amoledDark,
        previewContrast,
        effectiveTertiaryColor,
        pureDarkDynamicScheme,
    ) {
        buildAppColorScheme(
            seedColor = currentSeedColor,
            isDark = previewDark,
            isAmoled = settings.amoledDark,
            style = effectiveStyle,
            specVersion = previewSpec,
            contrastLevel = previewContrast,
            tertiarySeedColor = effectiveTertiaryColor,
            dynamicScheme = pureDarkDynamicScheme,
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
                tones = PalettePreviewDefaults.StandardTones.map { tone ->
                    val colorArgb = palette.tone(tone)
                    ToneSwatch(
                        tone = tone,
                        color = Color(colorArgb),
                        hex = colorArgb.toRgbHex(),
                    )
                }
            )
        }
    }

    val onSelectSpec: (ColorSpecVersion) -> Unit = { newSpec ->
        previewSpec = newSpec
        previewStyle = newSpec.resolvePaletteStyle(previewStyle)
    }
    val onSelectStyle: (PaletteStylePreference) -> Unit = { newStyle ->
        previewStyle = newStyle
        previewSpec = newStyle.resolveSpecVersion(previewSpec)
    }
    val onSelectContrast: (ContrastLevelPreference) -> Unit = { previewContrast = it }

    val windowWidthDp = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.width.toDp()
    }
    val isWide = windowWidthDp >= PalettePreviewDefaults.WideLayoutBreakpoint
    val isRolesLandscape = windowWidthDp >= PalettePreviewDefaults.RolesLandscapeBreakpoint

    AperireScaffold(
        title = stringResource(R.string.palette_preview_title),
        onBack = onBack,
        contentWidth = AperireContentWidth.FullBleed,
        modifier = modifier,
        actions = {
            AnimatedVisibility(
                visible = showTopBarControlsMenu,
                enter = PalettePreviewDefaults.TopBarControlsEnter,
                exit = PalettePreviewDefaults.TopBarControlsExit,
            ) {
                Box {
                    IconButton(
                        onClick = {
                            controlsMenuPage = PreviewMenuPage.Root
                            controlsMenuExpanded = true
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = stringResource(R.string.appearance_color_system_title),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    PalettePreviewControlsPopoverMenu(
                        expanded = controlsMenuExpanded,
                        page = controlsMenuPage,
                        onPageChange = { controlsMenuPage = it },
                        onDismissRequest = { controlsMenuExpanded = false },
                        seedColor = currentSeedColor,
                        selectedSpec = previewSpec,
                        onSelectSpec = onSelectSpec,
                        selectedStyle = effectiveStyle,
                        onSelectStyle = onSelectStyle,
                        selectedContrast = previewContrast,
                        onSelectContrast = onSelectContrast,
                        tertiarySeedColor = effectiveTertiaryColor,
                    )
                }
            }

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
    ) { contentPadding ->
        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier.fillMaxSize()
        ) {
            colorStyleSegmentedGroup(
                keyPrefix = PalettePreviewDefaults.CONTROLS_KEY_PREFIX,
                bottomSpacing = PalettePreviewDefaults.SectionSpacing,
                seedColor = currentSeedColor,
                selectedSpec = previewSpec,
                selectedStyle = effectiveStyle,
                selectedContrast = previewContrast,
                tertiarySeedColor = effectiveTertiaryColor,
                onSpecSelected = onSelectSpec,
                onStyleSelected = onSelectStyle,
                onContrastSelected = onSelectContrast,
            )

            item(key = "seed_color_header") {
                SeedColorHeader(
                    seedColor = currentSeedColor,
                    isCmfStyle = isCmfStyle,
                    tertiarySeedHex = previewTertiaryHex,
                    tertiaryColor = effectiveTertiaryColor ?: previewColorScheme.tertiary,
                    onPickTertiarySeed = { showTertiaryColorDialog = true },
                    onResetTertiarySeed = { previewTertiaryHex = null },
                    modifier = Modifier.padding(bottom = PalettePreviewDefaults.SectionSpacing),
                )
            }

            item(key = "tonal_palettes") {
                TonalPalettesSection(
                    tonalPalettes = tonalPalettes,
                    isWide = isWide,
                    onCopyColor = onCopyColor,
                    modifier = Modifier.padding(bottom = PalettePreviewDefaults.SectionSpacing),
                )
            }

            item(key = "semantic_roles_header") {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .padding(bottom = PalettePreviewDefaults.SectionSpacing)
                ) {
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = PalettePreviewDefaults.SectionSpacing)
                ) {
                    Box(modifier = Modifier.padding(16.dp)) {
                        SemanticTonalRolesSection(
                            scheme = previewColorScheme,
                            isLandscape = isRolesLandscape,
                            onCopyColor = onCopyColor,
                        )
                    }
                }
            }

            item(key = "semantic_roles_fixed") {
                Surface(
                    shape = CardShape,
                    color = MaterialTheme.colorScheme.surfaceBright,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = PalettePreviewDefaults.SectionSpacing)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.palette_preview_fixed_roles),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        SemanticFixedRolesRow(
                            scheme = previewColorScheme,
                            isLandscape = isRolesLandscape,
                            onCopyColor = onCopyColor,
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
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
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
                                    onCopyColor = onCopyColor,
                                    modifier = Modifier.weight(3f),
                                )
                                SemanticInverseAndUtilitiesBlock(
                                    scheme = previewColorScheme,
                                    shadowColor = shadowColor,
                                    onCopyColor = onCopyColor,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        } else {
                            SemanticSurfacesBlock(
                                scheme = previewColorScheme,
                                onCopyColor = onCopyColor,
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
                                onCopyColor = onCopyColor,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showTertiaryColorDialog) {
        ColorPickerDialog(
            title = stringResource(R.string.appearance_cmf_tertiary_seed_dialog_title),
            initialColorHex = previewTertiaryHex?.takeIf { it.isNotBlank() }
                ?: previewColorScheme.tertiary.toHex(),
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
    tertiaryColor: Color,
    onPickTertiarySeed: () -> Unit,
    onResetTertiarySeed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val seedHex = remember(seedColor) { seedColor.toHex() }
    val hasCustomTertiary = !tertiarySeedHex.isNullOrBlank()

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
                text = seedHex,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        if (isCmfStyle) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Surface(
                    onClick = onPickTertiarySeed,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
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
                            text = if (hasCustomTertiary) {
                                tertiarySeedHex.uppercase(Locale.US)
                            } else {
                                stringResource(R.string.appearance_cmf_tertiary_seed)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!hasCustomTertiary) {
                            Icon(
                                imageVector = Icons.Default.Colorize,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
                if (hasCustomTertiary) {
                    IconButton(
                        onClick = onResetTertiarySeed,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.appearance_cmf_tertiary_seed_reset),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PalettePreviewControlsPopoverMenu(
    expanded: Boolean,
    page: PreviewMenuPage,
    onPageChange: (PreviewMenuPage) -> Unit,
    onDismissRequest: () -> Unit,
    seedColor: Color,
    selectedSpec: ColorSpecVersion,
    onSelectSpec: (ColorSpecVersion) -> Unit,
    selectedStyle: PaletteStylePreference,
    onSelectStyle: (PaletteStylePreference) -> Unit,
    selectedContrast: ContrastLevelPreference,
    onSelectContrast: (ContrastLevelPreference) -> Unit,
    tertiarySeedColor: Color?,
) {
    AperirePopoverMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        alignment = PopoverAlignment.End,
        width = PalettePreviewDefaults.PopoverWidth,
        maxHeight = PalettePreviewDefaults.PopoverMaxHeight,
        header = {
            PopoverMenuHeader(
                page = page,
                onBackToRoot = { onPageChange(PreviewMenuPage.Root) },
            )
        },
    ) {
        val supportedStyles = remember(selectedSpec) { selectedSpec.supportedPaletteStyles() }
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val direction = if (targetState == PreviewMenuPage.Root) -1 else 1
                MotionTokens.horizontalSlideTransition(direction = direction)
            },
            label = "palette_preview_top_menu_page",
        ) { targetPage ->
            Column(modifier = Modifier.fillMaxWidth()) {
                when (targetPage) {
                    PreviewMenuPage.Root -> {
                        PreviewMenuCategoryItem(
                            title = stringResource(R.string.appearance_color_spec),
                            valueLabel = stringResource(selectedSpec.labelRes),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                )
                            },
                            onClick = { onPageChange(PreviewMenuPage.Spec) },
                        )
                        PreviewMenuCategoryItem(
                            title = stringResource(R.string.appearance_palette_style),
                            valueLabel = stringResource(selectedStyle.labelRes),
                            leadingIcon = {
                                StyleFourZoneSwatch(
                                    seedColor = seedColor,
                                    style = selectedStyle,
                                    specVersion = selectedSpec,
                                    contrastLevel = selectedContrast,
                                    tertiarySeedColor = tertiarySeedColor,
                                )
                            },
                            onClick = { onPageChange(PreviewMenuPage.Style) },
                        )
                        PreviewMenuCategoryItem(
                            title = stringResource(R.string.appearance_contrast_level),
                            valueLabel = stringResource(selectedContrast.labelRes),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Contrast,
                                    contentDescription = null,
                                )
                            },
                            onClick = { onPageChange(PreviewMenuPage.Contrast) },
                        )
                    }

                    PreviewMenuPage.Spec -> {
                        PreviewMenuOptionList(
                            options = ColorSpecVersion.entries,
                            selectedOption = selectedSpec,
                            labelProvider = { stringResource(it.labelRes) },
                            onSelectOption = onSelectSpec,
                        )
                    }

                    PreviewMenuPage.Style -> {
                        PreviewMenuOptionList(
                            options = supportedStyles,
                            selectedOption = selectedStyle,
                            labelProvider = { stringResource(it.labelRes) },
                            leadingIcon = { style ->
                                StyleFourZoneSwatch(
                                    seedColor = seedColor,
                                    style = style,
                                    specVersion = selectedSpec,
                                    contrastLevel = selectedContrast,
                                    tertiarySeedColor = tertiarySeedColor,
                                )
                            },
                            onSelectOption = onSelectStyle,
                        )
                    }

                    PreviewMenuPage.Contrast -> {
                        PreviewMenuOptionList(
                            options = ContrastLevelPreference.entries,
                            selectedOption = selectedContrast,
                            labelProvider = { stringResource(it.labelRes) },
                            onSelectOption = onSelectContrast,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PopoverMenuHeader(
    page: PreviewMenuPage,
    onBackToRoot: () -> Unit,
) {
    val titleRes = when (page) {
        PreviewMenuPage.Root -> R.string.appearance_color_system_title
        PreviewMenuPage.Spec -> R.string.appearance_color_spec
        PreviewMenuPage.Style -> R.string.appearance_palette_style
        PreviewMenuPage.Contrast -> R.string.appearance_contrast_level
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        if (page == PreviewMenuPage.Root) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 38.dp)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = stringResource(titleRes),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 38.dp)
                    .padding(horizontal = 6.dp)
                    .clip(ExpressiveShapes.medium)
                    .clickable(onClick = onBackToRoot)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(titleRes),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = PalettePreviewDefaults.DIVIDER_ALPHA),
            modifier = Modifier
                .padding(horizontal = 12.dp)
                .padding(top = 4.dp, bottom = 6.dp),
        )
    }
}

@Composable
private fun PreviewMenuCategoryItem(
    title: String,
    valueLabel: String,
    leadingIcon: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    AperireMenuItem(
        text = title,
        leadingIcon = leadingIcon,
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = valueLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        },
        onClick = onClick,
    )
}

@Composable
private fun <T> PreviewMenuOptionList(
    options: List<T>,
    selectedOption: T,
    labelProvider: @Composable (T) -> String,
    onSelectOption: (T) -> Unit,
    leadingIcon: (@Composable (T) -> Unit)? = null,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        options.forEach { option ->
            val isSelected = option == selectedOption
            AperireMenuItem(
                text = labelProvider(option),
                selected = isSelected,
                leadingIcon = leadingIcon?.let { { it(option) } },
                trailingContent = if (isSelected) {
                    {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                } else {
                    null
                },
                onClick = { onSelectOption(option) },
            )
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
                        .clip(PalettePreviewDefaults.TonalStripShape)
                ) {
                    palette.tones.forEach { swatch ->
                        TonalSwatchCell(
                            swatch = swatch,
                            fontSize = 10.sp,
                            onCopyColor = onCopyColor,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(26.dp)
                        )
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
                        .clip(PalettePreviewDefaults.TonalStripShape)
                ) {
                    palette.tones.forEach { swatch ->
                        TonalSwatchCell(
                            swatch = swatch,
                            fontSize = 11.sp,
                            onCopyColor = onCopyColor,
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TonalSwatchCell(
    swatch: ToneSwatch,
    fontSize: TextUnit,
    onCopyColor: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val textColor = if (swatch.tone <= PalettePreviewDefaults.TONE_DARK_THRESHOLD) {
        Color.White
    } else {
        Color.Black
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .background(swatch.color)
            .clickable { onCopyColor(swatch.hex) }
    ) {
        Text(
            text = swatch.tone.toString(),
            color = textColor,
            fontSize = fontSize,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun SemanticTonalRolesSection(
    scheme: ColorScheme,
    isLandscape: Boolean,
    onCopyColor: (String) -> Unit,
) {
    val stacks = remember(scheme) {
        listOf(
            listOf(
                RoleTileSpec(R.string.color_role_primary, scheme.primary, scheme.onPrimary),
                RoleTileSpec(R.string.color_role_on_primary, scheme.onPrimary, scheme.primary),
                RoleTileSpec(R.string.color_role_primary_container, scheme.primaryContainer, scheme.onPrimaryContainer),
                RoleTileSpec(R.string.color_role_on_primary_container, scheme.onPrimaryContainer, scheme.primaryContainer),
            ),
            listOf(
                RoleTileSpec(R.string.color_role_secondary, scheme.secondary, scheme.onSecondary),
                RoleTileSpec(R.string.color_role_on_secondary, scheme.onSecondary, scheme.secondary),
                RoleTileSpec(R.string.color_role_secondary_container, scheme.secondaryContainer, scheme.onSecondaryContainer),
                RoleTileSpec(R.string.color_role_on_secondary_container, scheme.onSecondaryContainer, scheme.secondaryContainer),
            ),
            listOf(
                RoleTileSpec(R.string.color_role_tertiary, scheme.tertiary, scheme.onTertiary),
                RoleTileSpec(R.string.color_role_on_tertiary, scheme.onTertiary, scheme.tertiary),
                RoleTileSpec(R.string.color_role_tertiary_container, scheme.tertiaryContainer, scheme.onTertiaryContainer),
                RoleTileSpec(R.string.color_role_on_tertiary_container, scheme.onTertiaryContainer, scheme.tertiaryContainer),
            ),
            listOf(
                RoleTileSpec(R.string.color_role_error, scheme.error, scheme.onError),
                RoleTileSpec(R.string.color_role_on_error, scheme.onError, scheme.error),
                RoleTileSpec(R.string.color_role_error_container, scheme.errorContainer, scheme.onErrorContainer),
                RoleTileSpec(R.string.color_role_on_error_container, scheme.onErrorContainer, scheme.errorContainer),
            ),
        )
    }
    val portraitRows = remember(stacks) { stacks.chunked(2) }

    if (isLandscape) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            stacks.forEach { tiles ->
                SemanticTileColumn(
                    tiles = tiles,
                    onCopyColor = onCopyColor,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    } else {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            portraitRows.forEach { rowStacks ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    rowStacks.forEach { tiles ->
                        SemanticTileColumn(
                            tiles = tiles,
                            onCopyColor = onCopyColor,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SemanticFixedRolesRow(
    scheme: ColorScheme,
    isLandscape: Boolean,
    onCopyColor: (String) -> Unit
) {
    val stacks = remember(scheme) {
        listOf(
            listOf(
                RoleTileSpec(R.string.color_role_primary_fixed, scheme.primaryFixed, scheme.onPrimaryFixed),
                RoleTileSpec(R.string.color_role_primary_fixed_dim, scheme.primaryFixedDim, scheme.onPrimaryFixed),
                RoleTileSpec(R.string.color_role_on_primary_fixed, scheme.onPrimaryFixed, scheme.primaryFixed),
                RoleTileSpec(R.string.color_role_on_primary_fixed_variant, scheme.onPrimaryFixedVariant, scheme.primaryFixed),
            ),
            listOf(
                RoleTileSpec(R.string.color_role_secondary_fixed, scheme.secondaryFixed, scheme.onSecondaryFixed),
                RoleTileSpec(R.string.color_role_secondary_fixed_dim, scheme.secondaryFixedDim, scheme.onSecondaryFixed),
                RoleTileSpec(R.string.color_role_on_secondary_fixed, scheme.onSecondaryFixed, scheme.secondaryFixed),
                RoleTileSpec(R.string.color_role_on_secondary_fixed_variant, scheme.onSecondaryFixedVariant, scheme.secondaryFixed),
            ),
            listOf(
                RoleTileSpec(R.string.color_role_tertiary_fixed, scheme.tertiaryFixed, scheme.onTertiaryFixed),
                RoleTileSpec(R.string.color_role_tertiary_fixed_dim, scheme.tertiaryFixedDim, scheme.onTertiaryFixed),
                RoleTileSpec(R.string.color_role_on_tertiary_fixed, scheme.onTertiaryFixed, scheme.tertiaryFixed),
                RoleTileSpec(R.string.color_role_on_tertiary_fixed_variant, scheme.onTertiaryFixedVariant, scheme.tertiaryFixed),
            ),
        )
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(if (isLandscape) 8.dp else 6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        stacks.forEach { tiles ->
            SemanticTileColumn(
                tiles = tiles,
                onCopyColor = onCopyColor,
                modifier = Modifier.weight(1f),
            )
        }
        if (isLandscape) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

// endregion

// region 4. 底层单元组件与工具实现

@Composable
private fun SemanticTileColumn(
    tiles: List<RoleTileSpec>,
    onCopyColor: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(ExpressiveShapes.extraSmall)
            .border(
                0.5.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = PalettePreviewDefaults.STACK_BORDER_ALPHA),
                ExpressiveShapes.extraSmall
            )
    ) {
        tiles.forEach { spec ->
            SemanticTile(
                name = stringResource(spec.nameRes),
                bgColor = spec.bgColor,
                contentColor = spec.contentColor,
                onCopyColor = onCopyColor,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SemanticTileRow(
    tiles: List<RoleTileSpec>,
    onCopyColor: (String) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(ExpressiveShapes.extraSmall)
    ) {
        tiles.forEach { spec ->
            SemanticTile(
                name = stringResource(spec.nameRes),
                bgColor = spec.bgColor,
                contentColor = spec.contentColor,
                onCopyColor = onCopyColor,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SemanticSurfacesBlock(
    scheme: ColorScheme,
    onCopyColor: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val rows = remember(scheme) {
        listOf(
            listOf(
                RoleTileSpec(R.string.color_role_surface_dim, scheme.surfaceDim, scheme.onSurface),
                RoleTileSpec(R.string.color_role_surface, scheme.surface, scheme.onSurface),
                RoleTileSpec(R.string.color_role_surface_bright, scheme.surfaceBright, scheme.onSurface),
            ),
            listOf(
                RoleTileSpec(R.string.color_role_surface_container_lowest, scheme.surfaceContainerLowest, scheme.onSurface),
                RoleTileSpec(R.string.color_role_surface_container_low, scheme.surfaceContainerLow, scheme.onSurface),
                RoleTileSpec(R.string.color_role_surface_container, scheme.surfaceContainer, scheme.onSurface),
                RoleTileSpec(R.string.color_role_surface_container_high, scheme.surfaceContainerHigh, scheme.onSurface),
                RoleTileSpec(R.string.color_role_surface_container_highest, scheme.surfaceContainerHighest, scheme.onSurface),
            ),
            listOf(
                RoleTileSpec(R.string.color_role_on_surface, scheme.onSurface, scheme.surface),
                RoleTileSpec(R.string.color_role_on_surface_variant, scheme.onSurfaceVariant, scheme.surface),
                RoleTileSpec(R.string.color_role_outline, scheme.outline, scheme.surface),
                RoleTileSpec(R.string.color_role_outline_variant, scheme.outlineVariant, scheme.onSurface),
            ),
        )
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = modifier
    ) {
        rows.forEach { rowTiles ->
            SemanticTileRow(tiles = rowTiles, onCopyColor = onCopyColor)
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
    val inverseTiles = remember(scheme) {
        listOf(
            RoleTileSpec(R.string.color_role_inverse_surface, scheme.inverseSurface, scheme.inverseOnSurface),
            RoleTileSpec(R.string.color_role_inverse_on_surface, scheme.inverseOnSurface, scheme.inverseSurface),
            RoleTileSpec(R.string.color_role_inverse_primary, scheme.inversePrimary, scheme.inverseSurface),
        )
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .clip(ExpressiveShapes.extraSmall)
            .border(
                0.5.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = PalettePreviewDefaults.STACK_BORDER_ALPHA),
                ExpressiveShapes.extraSmall
            )
    ) {
        inverseTiles.forEach { spec ->
            SemanticTile(
                name = stringResource(spec.nameRes),
                bgColor = spec.bgColor,
                contentColor = spec.contentColor,
                onCopyColor = onCopyColor,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            SemanticTile(
                name = stringResource(R.string.color_role_scrim),
                bgColor = scheme.scrim,
                contentColor = Color.White,
                onCopyColor = onCopyColor,
                modifier = Modifier.weight(1f)
            )
            SemanticTile(
                name = stringResource(R.string.color_role_shadow),
                bgColor = shadowColor,
                contentColor = Color.White,
                onCopyColor = onCopyColor,
                modifier = Modifier.weight(1f)
            )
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
    height: Dp = PalettePreviewDefaults.TileHeight
) {
    val hex = remember(bgColor) { bgColor.toHex() }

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
                color = contentColor.copy(alpha = PalettePreviewDefaults.HEX_TEXT_ALPHA),
                style = MaterialTheme.typography.labelSmall,
                fontSize = 9.sp
            )
        }
    }
}

private fun copyColorToClipboard(context: Context, hex: String) {
    runCatching {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val clip = ClipData.newPlainText(context.getString(R.string.palette_preview_clipboard_label), hex)
        clipboard?.setPrimaryClip(clip)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(
                context,
                context.getString(R.string.palette_preview_copied, hex),
                Toast.LENGTH_SHORT
            ).show()
        }
    }.onFailure { e ->
        Log.w(PalettePreviewDefaults.TAG, "Failed to copy color to clipboard", e)
    }
}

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
