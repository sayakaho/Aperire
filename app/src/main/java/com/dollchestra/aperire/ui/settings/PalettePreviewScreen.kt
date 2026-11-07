package com.dollchestra.aperire.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.kit.AperireTopAppBar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import com.dollchestra.aperire.domain.system.SYSTEM_DYNAMIC_COLOR_HEX
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.theme.CardShape
import com.dollchestra.aperire.ui.designsystem.theme.getSystemDynamicSwatch
import com.dollchestra.aperire.ui.designsystem.theme.parseHexColor
import com.dollchestra.aperire.ui.designsystem.theme.toMaterialKolorStyle
import com.materialkolor.MaterialKolors
import com.materialkolor.ktx.toDynamicScheme
import com.materialkolor.palettes.TonalPalette
import com.materialkolor.scheme.DynamicScheme
import androidx.compose.ui.tooling.preview.Preview
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme

/**
 * 调色板与语义色彩角色全景预览界面。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PalettePreviewScreen(
    settings: AppearanceSettings,
    onUpdateDarkMode: (DarkModePreference) -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    val currentSeedColor = remember(settings.seedColorHex) {
        if (settings.seedColorHex == SYSTEM_DYNAMIC_COLOR_HEX) {
            getSystemDynamicSwatch(context).primary
        } else {
            parseHexColor(settings.seedColorHex)
        }
    }

    // 允许用户在预览界面实时调试调色盘风格与色彩规范版本
    var previewStyle by remember(settings.paletteStyle) { mutableStateOf(settings.paletteStyle) }
    var previewSpec by remember(settings.specVersion) { mutableStateOf(settings.specVersion) }

    val systemInDark = isSystemInDarkTheme()
    val isAppDark = when (settings.darkMode) {
        DarkModePreference.System -> systemInDark
        DarkModePreference.Light -> false
        DarkModePreference.Dark -> true
    }

    // 计算当前动态色彩方案（随全局明暗模式实时响应）
    val dynamicScheme = remember(currentSeedColor, previewStyle, isAppDark) {
        currentSeedColor.toDynamicScheme(
            isDark = isAppDark,
            style = previewStyle.toMaterialKolorStyle(),
            contrastLevel = 0.0
        )
    }

    val colors = remember(dynamicScheme, previewSpec) {
        MaterialKolors(
            scheme = dynamicScheme,
            isAmoled = false,
            isExtendedFidelity = (previewSpec == ColorSpecVersion.Spec2025)
        )
    }

    AperireScaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AperireTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.palette_preview_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                onBack = onBack,
                actions = {
                    // 明暗模式切换（真正控制全局 App 的主题模式）
                    IconButton(
                        onClick = {
                            val newMode = if (isAppDark) DarkModePreference.Light else DarkModePreference.Dark
                            onUpdateDarkMode(newMode)
                        }
                    ) {
                        Icon(
                            imageVector = if (isAppDark) Icons.Default.DarkMode else Icons.Default.LightMode,
                            contentDescription = if (isAppDark) {
                                stringResource(R.string.appearance_theme_mode_dark)
                            } else {
                                stringResource(R.string.appearance_theme_mode_light)
                            },
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(
                bottom = innerPadding.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
        ) {
            // 种子色标识区域（普通项，随列表正常滑出）
            item {
                SeedColorHeader(
                    seedColor = currentSeedColor,
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(top = 10.dp)
                )
            }

            // 控制面板区域：调色盘风格与色彩规范版本（紧凑吸顶控制坞）
            stickyHeader {
                StickyPreviewControlsBar(
                    selectedStyle = previewStyle,
                    onStyleSelected = { previewStyle = it },
                    selectedSpec = previewSpec,
                    onSpecSelected = { previewSpec = it }
                )
            }

            // 模块 1：五大色调色阶全景 (图一)
            item {
                TonalPalettesSection(
                    dynamicScheme = dynamicScheme,
                    onCopyColor = { hex -> copyColorToClipboard(context, hex) },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }

            // 模块 2：全套语义色彩角色映射 (图二)
            item {
                SemanticColorRolesSection(
                    colors = colors,
                    onCopyColor = { hex -> copyColorToClipboard(context, hex) },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }
    }
}

/**
 * 种子色展示标头（普通滚动项）
 */
@Composable
private fun SeedColorHeader(
    seedColor: Color,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(seedColor)
                .border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = String.format("#%06X", 0xFFFFFF and seedColor.toArgb()),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * 紧凑吸顶控制坞（Sticky Preview Controls Bar）
 *
 * 剥离大标题以最高空间效率承载“色彩规范版本”与“调色盘风格”按键组。
 * 支持自适应屏幕：窄屏双行紧凑叠放，宽屏/平板单行横向并排。
 */
@Composable
private fun StickyPreviewControlsBar(
    selectedStyle: PaletteStylePreference,
    onStyleSelected: (PaletteStylePreference) -> Unit,
    selectedSpec: ColorSpecVersion,
    onSpecSelected: (ColorSpecVersion) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                val isWide = maxWidth >= 600.dp
                if (isWide) {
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
                            modifier = Modifier.width(280.dp),
                            itemLabel = { spec ->
                                if (spec == ColorSpecVersion.Spec2025) "Spec 2025 (MD3E)" else "Spec 2021 (M3)"
                            }
                        )

                        ButtonGroup(
                            items = PaletteStylePreference.entries,
                            selectedItem = selectedStyle,
                            onItemSelected = onStyleSelected,
                            variant = ButtonGroupVariant.Scrollable,
                            modifier = Modifier.weight(1f),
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
                            itemLabel = { spec ->
                                if (spec == ColorSpecVersion.Spec2025) "Spec 2025 (MD3E)" else "Spec 2021 (M3)"
                            }
                        )

                        ButtonGroup(
                            items = PaletteStylePreference.entries,
                            selectedItem = selectedStyle,
                            onItemSelected = onStyleSelected,
                            variant = ButtonGroupVariant.Scrollable,
                            itemLabel = { stringResource(it.labelRes) }
                        )
                    }
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                thickness = 0.5.dp
            )
        }
    }
}

/**
 * 标准色阶阶度（0 到 100）
 */
private val StandardTones = listOf(0, 10, 20, 30, 40, 50, 60, 70, 80, 90, 95, 98, 99, 100)

/**
 * 模块 1：五大色调色系与色阶全景（对应图一）
 * 支持自适应屏幕：竖屏 5 列垂直并行叠放；横屏 5 行横向舒展展开。
 */
@Composable
private fun TonalPalettesSection(
    dynamicScheme: DynamicScheme,
    onCopyColor: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CardShape,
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

            val palettes = remember(dynamicScheme) {
                listOf(
                    "Primary" to dynamicScheme.primaryPalette,
                    "Secondary" to dynamicScheme.secondaryPalette,
                    "Tertiary" to dynamicScheme.tertiaryPalette,
                    "Neutral" to dynamicScheme.neutralPalette,
                    "Neutral variant" to dynamicScheme.neutralVariantPalette
                )
            }

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val isWide = maxWidth >= 600.dp
                if (isWide) {
                    // 横屏/平板模式：每行一个色系，从左到右 14 阶（完全贴合图一）
                    TonalPalettesLandscapeLayout(
                        palettes = palettes,
                        onCopyColor = onCopyColor
                    )
                } else {
                    // 竖屏/窄屏模式：各色系作为纵列并排，从上到下由深至浅 14 阶自适应填充
                    TonalPalettesPortraitLayout(
                        palettes = palettes,
                        onCopyColor = onCopyColor
                    )
                }
            }
        }
    }
}

/**
 * 竖屏模式：纵向列排列色调阶度（5 列平铺）
 */
@Composable
private fun TonalPalettesPortraitLayout(
    palettes: List<Pair<String, TonalPalette>>,
    onCopyColor: (String) -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        palettes.forEach { (name, palette) ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f)
            ) {
                // 顶部标题：直接居中写在卡片底色上，无需多余包裹层
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .padding(horizontal = 2.dp)
                ) {
                    Text(
                        text = name.replace(" ", "\n"),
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

                // 14 个垂直叠放的色阶块整体圆角裁剪（Tone 0 到 Tone 100）
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                ) {
                    StandardTones.forEach { tone ->
                        val colorArgb = palette.tone(tone)
                        val color = Color(colorArgb)
                        val hex = String.format("#%06X", 0xFFFFFF and colorArgb)
                        val textColor = if (tone <= 50) Color.White else Color(0xFF1E2329)

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(26.dp)
                                .background(color)
                                .clickable { onCopyColor(hex) }
                        ) {
                            Text(
                                text = tone.toString(),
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

/**
 * 横屏模式：横向行排列色调阶度（完全贴合图一）
 */
@Composable
private fun TonalPalettesLandscapeLayout(
    palettes: List<Pair<String, TonalPalette>>,
    onCopyColor: (String) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        palettes.forEach { (name, palette) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                // 左侧标题
                Text(
                    text = name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.width(115.dp)
                )

                // 右侧横向 14 阶颜色排（连续无缝）
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                ) {
                    StandardTones.forEach { tone ->
                        val colorArgb = palette.tone(tone)
                        val color = Color(colorArgb)
                        val hex = String.format("#%06X", 0xFFFFFF and colorArgb)
                        val textColor = if (tone <= 50) Color.White else Color(0xFF1E2329)

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .background(color)
                                .clickable { onCopyColor(hex) }
                        ) {
                            Text(
                                text = tone.toString(),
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

/**
 * 模块 2：全套语义色彩角色映射（完全贴合图二布局与自适应）
 */
@Composable
private fun SemanticColorRolesSection(
    colors: MaterialKolors,
    onCopyColor: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CardShape,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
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

            Spacer(modifier = Modifier.height(16.dp))

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val isWide = maxWidth >= 680.dp
                if (isWide) {
                    SemanticRolesLandscapeLayout(colors = colors, onCopyColor = onCopyColor)
                } else {
                    SemanticRolesPortraitLayout(colors = colors, onCopyColor = onCopyColor)
                }
            }
        }
    }
}

/**
 * 宽屏/横屏模式：高度还原图二的三大层级排布
 */
@Composable
private fun SemanticRolesLandscapeLayout(
    colors: MaterialKolors,
    onCopyColor: (String) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        // 第一层：Primary, Secondary, Tertiary 核心三列 + 右侧 Error
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            SemanticTonalStack(
                role = "Primary",
                color = colors.primary(),
                onColor = colors.onPrimary(),
                containerColor = colors.primaryContainer(),
                onContainerColor = colors.onPrimaryContainer(),
                onCopyColor = onCopyColor,
                modifier = Modifier.weight(1f)
            )
            SemanticTonalStack(
                role = "Secondary",
                color = colors.secondary(),
                onColor = colors.onSecondary(),
                containerColor = colors.secondaryContainer(),
                onContainerColor = colors.onSecondaryContainer(),
                onCopyColor = onCopyColor,
                modifier = Modifier.weight(1f)
            )
            SemanticTonalStack(
                role = "Tertiary",
                color = colors.tertiary(),
                onColor = colors.onTertiary(),
                containerColor = colors.tertiaryContainer(),
                onContainerColor = colors.onTertiaryContainer(),
                onCopyColor = onCopyColor,
                modifier = Modifier.weight(1f)
            )
            SemanticTonalStack(
                role = "Error",
                color = colors.error(),
                onColor = colors.onError(),
                containerColor = colors.errorContainer(),
                onContainerColor = colors.onErrorContainer(),
                onCopyColor = onCopyColor,
                modifier = Modifier.weight(1f)
            )
        }

        // 第二层：Fixed 角色组（Primary Fixed, Secondary Fixed, Tertiary Fixed 三列，与上方列对齐）
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            SemanticFixedStack(
                role = "Primary",
                fixedColor = colors.primaryFixed(),
                fixedDimColor = colors.primaryFixedDim(),
                onFixedColor = colors.onPrimaryFixed(),
                onFixedVariantColor = colors.onPrimaryFixedVariant(),
                onCopyColor = onCopyColor,
                modifier = Modifier.weight(1f)
            )
            SemanticFixedStack(
                role = "Secondary",
                fixedColor = colors.secondaryFixed(),
                fixedDimColor = colors.secondaryFixedDim(),
                onFixedColor = colors.onSecondaryFixed(),
                onFixedVariantColor = colors.onSecondaryFixedVariant(),
                onCopyColor = onCopyColor,
                modifier = Modifier.weight(1f)
            )
            SemanticFixedStack(
                role = "Tertiary",
                fixedColor = colors.tertiaryFixed(),
                fixedDimColor = colors.tertiaryFixedDim(),
                onFixedColor = colors.onTertiaryFixed(),
                onFixedVariantColor = colors.onTertiaryFixedVariant(),
                onCopyColor = onCopyColor,
                modifier = Modifier.weight(1f)
            )
            // 右侧第四列占位，保持与上方 Error 对应宽度对齐
            Spacer(modifier = Modifier.weight(1f))
        }

        // 第三层：左侧 Surface 与 Container 层级阶梯 + 右侧 Inverse & Utilities
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            SemanticSurfacesBlock(
                colors = colors,
                onCopyColor = onCopyColor,
                modifier = Modifier.weight(3f)
            )
            SemanticInverseAndUtilitiesBlock(
                colors = colors,
                onCopyColor = onCopyColor,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * 竖屏模式：自适应 2 列与紧凑阶梯排布
 */
@Composable
private fun SemanticRolesPortraitLayout(
    colors: MaterialKolors,
    onCopyColor: (String) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        // 核心与强调色组 (2x2 网格)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            SemanticTonalStack(
                role = "Primary",
                color = colors.primary(),
                onColor = colors.onPrimary(),
                containerColor = colors.primaryContainer(),
                onContainerColor = colors.onPrimaryContainer(),
                onCopyColor = onCopyColor,
                modifier = Modifier.weight(1f)
            )
            SemanticTonalStack(
                role = "Secondary",
                color = colors.secondary(),
                onColor = colors.onSecondary(),
                containerColor = colors.secondaryContainer(),
                onContainerColor = colors.onSecondaryContainer(),
                onCopyColor = onCopyColor,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            SemanticTonalStack(
                role = "Tertiary",
                color = colors.tertiary(),
                onColor = colors.onTertiary(),
                containerColor = colors.tertiaryContainer(),
                onContainerColor = colors.onTertiaryContainer(),
                onCopyColor = onCopyColor,
                modifier = Modifier.weight(1f)
            )
            SemanticTonalStack(
                role = "Error",
                color = colors.error(),
                onColor = colors.onError(),
                containerColor = colors.errorContainer(),
                onContainerColor = colors.onErrorContainer(),
                onCopyColor = onCopyColor,
                modifier = Modifier.weight(1f)
            )
        }

        // Fixed 固定角色
        Text(
            text = "Fixed Roles",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            SemanticFixedStack(
                role = "Primary",
                fixedColor = colors.primaryFixed(),
                fixedDimColor = colors.primaryFixedDim(),
                onFixedColor = colors.onPrimaryFixed(),
                onFixedVariantColor = colors.onPrimaryFixedVariant(),
                onCopyColor = onCopyColor,
                modifier = Modifier.weight(1f)
            )
            SemanticFixedStack(
                role = "Secondary",
                fixedColor = colors.secondaryFixed(),
                fixedDimColor = colors.secondaryFixedDim(),
                onFixedColor = colors.onSecondaryFixed(),
                onFixedVariantColor = colors.onSecondaryFixedVariant(),
                onCopyColor = onCopyColor,
                modifier = Modifier.weight(1f)
            )
            SemanticFixedStack(
                role = "Tertiary",
                fixedColor = colors.tertiaryFixed(),
                fixedDimColor = colors.tertiaryFixedDim(),
                onFixedColor = colors.onTertiaryFixed(),
                onFixedVariantColor = colors.onTertiaryFixedVariant(),
                onCopyColor = onCopyColor,
                modifier = Modifier.weight(1f)
            )
        }

        // 表面与容器层级阶梯
        Text(
            text = "Surfaces & Containers",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )

        SemanticSurfacesBlock(
            colors = colors,
            onCopyColor = onCopyColor,
            modifier = Modifier.fillMaxWidth()
        )

        // 反色与工具角色
        Text(
            text = "Inverse & Utilities",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )

        SemanticInverseAndUtilitiesBlock(
            colors = colors,
            onCopyColor = onCopyColor,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * 4 阶色彩堆叠单元（Role, On Role, Role Container, On Role Container）
 */
@Composable
private fun SemanticTonalStack(
    role: String,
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
        SemanticTile(name = role, bgColor = color, contentColor = onColor, onCopyColor = onCopyColor, modifier = Modifier.fillMaxWidth())
        SemanticTile(name = "On $role", bgColor = onColor, contentColor = color, onCopyColor = onCopyColor, modifier = Modifier.fillMaxWidth())
        SemanticTile(name = "$role Container", bgColor = containerColor, contentColor = onContainerColor, onCopyColor = onCopyColor, modifier = Modifier.fillMaxWidth())
        SemanticTile(name = "On $role Container", bgColor = onContainerColor, contentColor = containerColor, onCopyColor = onCopyColor, modifier = Modifier.fillMaxWidth())
    }
}

/**
 * Fixed 固定色组单元（双格横排 [Fixed | Fixed Dim]，下接 [On Fixed] 和 [On Fixed Variant]）
 */
@Composable
private fun SemanticFixedStack(
    role: String,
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
        SemanticTile(name = "$role Fixed", bgColor = fixedColor, contentColor = onFixedColor, onCopyColor = onCopyColor, modifier = Modifier.fillMaxWidth())
        SemanticTile(name = "$role Fixed Dim", bgColor = fixedDimColor, contentColor = onFixedColor, onCopyColor = onCopyColor, modifier = Modifier.fillMaxWidth())
        SemanticTile(name = "On $role Fixed", bgColor = onFixedColor, contentColor = fixedColor, onCopyColor = onCopyColor, modifier = Modifier.fillMaxWidth())
        SemanticTile(name = "On $role Fixed Variant", bgColor = onFixedVariantColor, contentColor = fixedColor, onCopyColor = onCopyColor, modifier = Modifier.fillMaxWidth())
    }
}

/**
 * 表面与容器阶梯块（Surface Dim/Surface/Bright，Lowest..Highest，OnSurface..OutlineVariant）
 */
@Composable
private fun SemanticSurfacesBlock(
    colors: MaterialKolors,
    onCopyColor: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = modifier
    ) {
        // Row 1: Surface Dim, Surface, Surface Bright
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
        ) {
            SemanticTile(name = "Surface Dim", bgColor = colors.surfaceDim(), contentColor = colors.onSurface(), onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
            SemanticTile(name = "Surface", bgColor = colors.surface(), contentColor = colors.onSurface(), onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
            SemanticTile(name = "Surface Bright", bgColor = colors.surfaceBright(), contentColor = colors.onSurface(), onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
        }

        // Row 2: 容器 5 级阶梯 (Lowest, Low, Container, High, Highest)
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
        ) {
            SemanticTile(name = "Lowest", bgColor = colors.surfaceContainerLowest(), contentColor = colors.onSurface(), onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
            SemanticTile(name = "Low", bgColor = colors.surfaceContainerLow(), contentColor = colors.onSurface(), onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
            SemanticTile(name = "Container", bgColor = colors.surfaceContainer(), contentColor = colors.onSurface(), onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
            SemanticTile(name = "High", bgColor = colors.surfaceContainerHigh(), contentColor = colors.onSurface(), onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
            SemanticTile(name = "Highest", bgColor = colors.surfaceContainerHighest(), contentColor = colors.onSurface(), onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
        }

        // Row 3: On Surface, On Surface Variant, Outline, Outline Variant
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
        ) {
            SemanticTile(name = "On Surface", bgColor = colors.onSurface(), contentColor = colors.surface(), onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
            SemanticTile(name = "On Surface Variant", bgColor = colors.onSurfaceVariant(), contentColor = colors.surface(), onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
            SemanticTile(name = "Outline", bgColor = colors.outline(), contentColor = colors.surface(), onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
            SemanticTile(name = "Outline Variant", bgColor = colors.outlineVariant(), contentColor = colors.surface(), onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
        }
    }
}

/**
 * 反色与工具角色块（Inverse Surface, Inverse On Surface, Inverse Primary, Scrim | Shadow）
 */
@Composable
private fun SemanticInverseAndUtilitiesBlock(
    colors: MaterialKolors,
    onCopyColor: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
    ) {
        SemanticTile(name = "Inverse Surface", bgColor = colors.inverseSurface(), contentColor = colors.inverseOnSurface(), onCopyColor = onCopyColor, modifier = Modifier.fillMaxWidth())
        SemanticTile(name = "Inverse On Surface", bgColor = colors.inverseOnSurface(), contentColor = colors.inverseSurface(), onCopyColor = onCopyColor, modifier = Modifier.fillMaxWidth())
        SemanticTile(name = "Inverse Primary", bgColor = colors.inversePrimary(), contentColor = colors.inverseSurface(), onCopyColor = onCopyColor, modifier = Modifier.fillMaxWidth())
        Row(modifier = Modifier.fillMaxWidth()) {
            SemanticTile(name = "Scrim", bgColor = colors.scrim(), contentColor = Color.White, onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
            SemanticTile(name = "Shadow", bgColor = colors.shadow(), contentColor = Color.White, onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
        }
    }
}

/**
 * 单个语义色块单元
 */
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
        String.format("#%06X", 0xFFFFFF and bgColor.toArgb())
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

/**
 * 复制 HEX 颜色到系统剪贴板并提示 Toast
 */
private fun copyColorToClipboard(context: Context, hex: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    val clip = ClipData.newPlainText("Color Code", hex)
    clipboard?.setPrimaryClip(clip)
    Toast.makeText(
        context,
        context.getString(R.string.palette_preview_copied, hex),
        Toast.LENGTH_SHORT
    ).show()
}

@Preview(name = "Palette Preview Screen Preview", showBackground = true)
@Composable
private fun PalettePreviewScreenPreview() {
    AperireTheme {
        PalettePreviewScreen(
            settings = AppearanceSettings(),
            onUpdateDarkMode = {},
            onBack = {}
        )
    }
}
