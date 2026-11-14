package com.dollchestra.aperire.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Colorize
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
import com.dollchestra.aperire.ui.designsystem.kit.AperireLargeTitle
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.components.labelRes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.dollchestra.aperire.ui.designsystem.theme.DefaultSeedColorPresets
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.AppLanguage
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import com.dollchestra.aperire.domain.system.SYSTEM_DYNAMIC_COLOR_HEX
import com.dollchestra.aperire.ui.designsystem.kit.ColorPickerDialog
import com.dollchestra.aperire.ui.designsystem.theme.FourZoneColors
import com.dollchestra.aperire.ui.designsystem.theme.getSystemDynamicSwatch
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroupItem
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.parseHexColor
import com.dollchestra.aperire.ui.designsystem.theme.previewColorsForStyle

import androidx.compose.ui.tooling.preview.Preview
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme

sealed interface AppearanceAction {
    data class SelectSeedColor(val hex: String) : AppearanceAction
    data class SelectDarkMode(val mode: DarkModePreference) : AppearanceAction
    data class ToggleAmoledDark(val enabled: Boolean) : AppearanceAction
    data class SelectPaletteStyle(val style: PaletteStylePreference) : AppearanceAction
    data class SelectSpecVersion(val spec: ColorSpecVersion) : AppearanceAction
    data class SelectLanguage(val language: AppLanguage) : AppearanceAction
    data object NavigateToPalettePreview : AppearanceAction
    data object PrewarmPalettePreview : AppearanceAction
    data object NavigateBack : AppearanceAction
}

/**
 * 外观与动态主题设置页面。
 */
@Composable
fun AppearanceSettingsScreen(
    viewModel: AppearanceSettingsViewModel,
    onBack: () -> Unit,
    onNavigateToPalettePreview: () -> Unit = {},
    onPrewarmPalettePreview: () -> Unit = {},
) {
    val settings by viewModel.settings.collectAsState()
    val currentLanguage by viewModel.currentLanguage.collectAsState()

    AppearanceSettingsContent(
        settings = settings,
        currentLanguage = currentLanguage,
        onAction = { action ->
            when (action) {
                AppearanceAction.NavigateBack -> onBack()
                AppearanceAction.NavigateToPalettePreview -> onNavigateToPalettePreview()
                AppearanceAction.PrewarmPalettePreview -> onPrewarmPalettePreview()
                is AppearanceAction.SelectSeedColor -> viewModel.setSeedColor(action.hex)
                is AppearanceAction.SelectDarkMode -> viewModel.setDarkMode(action.mode)
                is AppearanceAction.ToggleAmoledDark -> viewModel.setAmoledDark(action.enabled)
                is AppearanceAction.SelectPaletteStyle -> viewModel.setPaletteStyle(action.style)
                is AppearanceAction.SelectSpecVersion -> viewModel.setSpecVersion(action.spec)
                is AppearanceAction.SelectLanguage -> viewModel.setLanguage(action.language)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceSettingsContent(
    settings: AppearanceSettings,
    currentLanguage: AppLanguage = AppLanguage.System,
    onAction: (AppearanceAction) -> Unit,
    modifier: Modifier = Modifier
) {
    var showCustomColorDialog by remember { mutableStateOf(false) }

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
            item(key = "appearance_large_title") {
                AperireLargeTitle(title = stringResource(R.string.appearance_title))
            }

            // 1. Aperire 专属微缩手机 Hero 模拟器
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

            // 2. 选择颜色（紧随 Hero 手机下方，无多余标题）
            item(key = "seed_color_row") {
                Box(modifier = Modifier.padding(bottom = 10.dp)) {
                    SeedColorFourZoneRow(
                        selectedHex = settings.seedColorHex,
                        paletteStyle = settings.paletteStyle,
                        onColorSelected = { onAction(AppearanceAction.SelectSeedColor(it)) },
                        onOpenCustomDialog = { showCustomColorDialog = true }
                    )
                }
            }

            // 3. 主题模式 (MD3E 规范 Single Select Button Group，最外侧圆角更大 + AMOLED 开关)
            item(key = "theme_mode_selector") {
                SectionHeader(title = stringResource(R.string.appearance_theme_mode))

                val modes = DarkModePreference.entries
                ButtonGroup(
                    items = modes.map { mode ->
                        ButtonGroupItem(
                            label = stringResource(mode.labelRes),
                            icon = when (mode) {
                                DarkModePreference.System -> Icons.Default.BrightnessAuto
                                DarkModePreference.Light -> Icons.Default.LightMode
                                DarkModePreference.Dark -> Icons.Default.DarkMode
                            }
                        )
                    },
                    selectedIndex = modes.indexOf(settings.darkMode),
                    onSelectIndex = { onAction(AppearanceAction.SelectDarkMode(modes[it])) }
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
                        checked = settings.amoledDark,
                        onCheckedChange = { onAction(AppearanceAction.ToggleAmoledDark(it)) }
                    )
                }
            }

            // 4. 应用语言 (紧随主题模式之后，MD3E 下拉胶囊项)
            item(key = "language_header") {
                SectionHeader(title = stringResource(R.string.appearance_language_title))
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

            // 5. 色彩体系与风格 (与设置主界面保持一致圆形 Icon 风格，可再度展开)
            item(key = "color_system_section") {
                val context = LocalContext.current
                val currentSeedColor = remember(settings.seedColorHex) {
                    if (settings.seedColorHex == SYSTEM_DYNAMIC_COLOR_HEX) {
                        getSystemDynamicSwatch(context).primary
                    } else {
                        parseHexColor(settings.seedColorHex)
                    }
                }

                Column(modifier = Modifier.padding(bottom = 10.dp)) {
                    SectionHeader(title = stringResource(R.string.appearance_color_system_title))

                    ColorSystemSegmentedSection(
                        currentSeed = currentSeedColor,
                        selectedStyle = settings.paletteStyle,
                        onStyleSelected = { onAction(AppearanceAction.SelectPaletteStyle(it)) },
                        selectedSpec = settings.specVersion,
                        onSpecSelected = { onAction(AppearanceAction.SelectSpecVersion(it)) }
                    )
                }
            }

            // 6. 调色板全景预览入口（独立单个分段项）
            item(key = "palette_preview_header") {
                SectionHeader(title = stringResource(R.string.palette_preview_title))
            }
            segmentedGroup(keyPrefix = "appearance_palette_preview") {
                item(key = "palette_preview_entry") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.appearance_palette_preview_entry),
                        subtitle = stringResource(R.string.appearance_palette_preview_entry_desc),
                        icon = Icons.Default.Palette,
                        onPressDown = { onAction(AppearanceAction.PrewarmPalettePreview) },
                        onClick = { onAction(AppearanceAction.NavigateToPalettePreview) }
                    )
                }
            }
        }
    }

    if (showCustomColorDialog) {
        val initialInput = if (settings.seedColorHex == SYSTEM_DYNAMIC_COLOR_HEX) "#2E6B47" else settings.seedColorHex
        ColorPickerDialog(
            title = stringResource(R.string.appearance_seed_color_dialog_title),
            initialColorHex = initialInput,
            onConfirm = { hex ->
                onAction(AppearanceAction.SelectSeedColor(hex))
                showCustomColorDialog = false
            },
            onDismiss = { showCustomColorDialog = false }
        )
    }
}

@Composable
private fun AperirePhoneMockupHero() {
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .width(234.dp)
            .height(394.dp)
            .border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(32.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // 1. 微缩 TopAppBar (应用标题 + 右侧 FilledIconButton)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Aperire",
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

                // 2. 当前在读小说卡片 (Now Reading Card)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 书本微缩封面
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

                        // 书名、章节与阅读进度条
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
                            // 进度条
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

                // 3. 书架微缩图书并排卡片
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

                // 4. 阅读器段落骨架模拟卡片
                Surface(
                    shape = RoundedCornerShape(14.dp),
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

            // 5. 真实三段分离微缩悬浮导航坞 (Md3eFloatingNavBar 100% 还原)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                // 左侧：独立搜索圆形按钮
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

                // 中间：主悬浮导航胶囊 (3 Tabs)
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

                // 右侧：独立伴生圆形继续阅读 FAB 按钮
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



@Composable
private fun SeedColorFourZoneRow(
    selectedHex: String,
    paletteStyle: PaletteStylePreference,
    onColorSelected: (String) -> Unit,
    onOpenCustomDialog: () -> Unit
) {
    val scrollState = rememberScrollState()
    val context = LocalContext.current
    val systemSwatch = remember(context) { getSystemDynamicSwatch(context) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 1. 系统动态壁纸取色 Swatch (首项默认)
        val isSystemSelected = selectedHex == SYSTEM_DYNAMIC_COLOR_HEX
        FourZoneSquareSwatch(
            colors = systemSwatch,
            isSelected = isSystemSelected,
            onClick = { onColorSelected(SYSTEM_DYNAMIC_COLOR_HEX) }
        )

        // 2. 8 个精选预设种子色
        DefaultSeedColorPresets.forEach { preset ->
            val isSelected = preset.hex.equals(selectedHex, ignoreCase = true)
            val fourZone = remember(preset.color, paletteStyle) {
                previewColorsForStyle(preset.color, paletteStyle)
            }
            FourZoneSquareSwatch(
                colors = fourZone,
                isSelected = isSelected,
                onClick = { onColorSelected(preset.hex) }
            )
        }

        // 3. 自定义颜色入口：若当前选中自定义色则展示对应四分区色盘，否则展示吸管操作卡片
        val isCustomSelected = !isSystemSelected && DefaultSeedColorPresets.none { it.hex.equals(selectedHex, ignoreCase = true) }
        if (isCustomSelected) {
            val customFourZone = remember(selectedHex, paletteStyle) {
                previewColorsForStyle(parseHexColor(selectedHex), paletteStyle)
            }
            FourZoneSquareSwatch(
                colors = customFourZone,
                isSelected = true,
                onClick = onOpenCustomDialog
            )
        } else {
            SquareSwatchContainer(
                isSelected = false,
                onClick = onOpenCustomDialog
            ) {
                Icon(
                    imageVector = Icons.Default.Colorize,
                    contentDescription = stringResource(R.string.appearance_seed_color_custom),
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
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier.size(68.dp),
    shape: Shape = RoundedCornerShape(percent = 26),
    containerColor: Color = MaterialTheme.colorScheme.surfaceBright,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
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
            ),
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
private fun FourZoneSquareSwatch(
    colors: FourZoneColors,
    isSelected: Boolean,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier.size(68.dp),
    discSize: Dp = 48.dp,
    coreSize: Dp = 20.dp
) {
    SquareSwatchContainer(
        isSelected = isSelected,
        onClick = onClick,
        modifier = modifier,
        containerColor = colors.container
    ) {
        // 中间大圆形：三块扇区组合 (上 180° Primary, 左下 90° Secondary, 右下 90° Tertiary)
        Canvas(modifier = Modifier.size(discSize)) {
            // 1. 上半圆 (180° 到 360°) -> Primary
            drawArc(
                color = colors.primary,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = true
            )
            // 2. 左下 1/4 圆 (90° 到 180°) -> Secondary
            drawArc(
                color = colors.secondary,
                startAngle = 90f,
                sweepAngle = 90f,
                useCenter = true
            )
            // 3. 右下 1/4 圆 (0° 到 90°) -> Tertiary
            drawArc(
                color = colors.tertiary,
                startAngle = 0f,
                sweepAngle = 90f,
                useCenter = true
            )
        }

        // 中间核心圆形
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
                    modifier = Modifier.size((coreSize.value * 0.7f).dp)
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

@Composable
private fun ColorSystemSegmentedSection(
    currentSeed: Color,
    selectedStyle: PaletteStylePreference,
    onStyleSelected: (PaletteStylePreference) -> Unit,
    selectedSpec: ColorSpecVersion,
    onSpecSelected: (ColorSpecVersion) -> Unit
) {
    val styleFourZone = remember(currentSeed, selectedStyle) {
        previewColorsForStyle(currentSeed, selectedStyle)
    }

    SegmentedGroup(
        modifier = Modifier.fillMaxWidth()
    ) {
        item(key = "paletteStyle") {
            SegmentedDropdownItem(
                title = stringResource(R.string.appearance_palette_style),
                selectedValue = selectedStyle,
                options = PaletteStylePreference.entries,
                onOptionSelected = onStyleSelected,
                icon = Icons.Default.Palette,
                labelProvider = { stringResource(it.labelRes) },
                pillLeadingContent = {
                    FourZoneSquareSwatch(
                        colors = styleFourZone,
                        isSelected = false,
                        modifier = Modifier.size(32.dp),
                        discSize = 24.dp,
                        coreSize = 9.dp
                    )
                },
                itemLeadingContent = { style ->
                    val optionZone = remember(currentSeed, style) {
                        previewColorsForStyle(currentSeed, style)
                    }
                    FourZoneSquareSwatch(
                        colors = optionZone,
                        isSelected = false,
                        modifier = Modifier.size(24.dp),
                        discSize = 18.dp,
                        coreSize = 7.dp
                    )
                }
            )
        }

        item(key = "colorSpecVersion") {
            SegmentedDropdownItem(
                title = stringResource(R.string.appearance_color_spec),
                selectedValue = selectedSpec,
                options = ColorSpecVersion.entries,
                onOptionSelected = onSpecSelected,
                icon = Icons.Default.AutoAwesome,
                labelProvider = { it.name }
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

