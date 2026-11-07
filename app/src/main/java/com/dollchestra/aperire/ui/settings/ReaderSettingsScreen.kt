package com.dollchestra.aperire.ui.settings

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.ui.designsystem.kit.DockMetrics
import com.dollchestra.aperire.ui.reader.ReaderStatusBarMetrics
import com.dollchestra.aperire.ui.reader.shell.ReaderSettingsSheetContent
import com.dollchestra.aperire.ui.reader.shell.ReaderStatusBarRow
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.SheetShape
import com.dollchestra.aperire.ui.reader.resolveColors
import com.dollchestra.aperire.ui.reader.resolveReaderFontFamily
import androidx.compose.ui.tooling.preview.Preview
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme

/**
 * 悬浮设置面板三档高度档位枚举。
 */
enum class SheetDetent(val heightFraction: Float) {
    Collapsed(0.20f),
    Half(0.50f),
    Expanded(0.80f)
}

sealed interface ReaderSettingsAction {
    data object NavigateBack : ReaderSettingsAction
    data object NavigateToCustomCss : ReaderSettingsAction
}

/**
 * 阅读器设置主界面。
 */
@Composable
fun ReaderSettingsScreen(
    onBack: () -> Unit,
    onNavigateToCustomCss: () -> Unit = {},
    onNavigateToFontSettings: () -> Unit = {},
    viewModel: ReaderSettingsViewModel = viewModel(),
    modifier: Modifier = Modifier
) {
    val settings by viewModel.settings.collectAsState()

    ReaderSettingsContent(
        settings = settings,
        onAction = { action ->
            when (action) {
                ReaderSettingsAction.NavigateBack -> onBack()
                ReaderSettingsAction.NavigateToCustomCss -> onNavigateToCustomCss()
            }
        },
        sheetContent = { selectedCategory, onCategorySelected ->
            ReaderSettingsSheetContent(
                selectedCategory = selectedCategory,
                onCategorySelected = onCategorySelected,
                viewModel = viewModel,
                onNavigateToCustomCss = onNavigateToCustomCss,
                onNavigateToFontSettings = onNavigateToFontSettings,
                showBottomDock = false,
                modifier = Modifier.fillMaxSize()
            )
        },
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderSettingsContent(
    settings: ReadingSettings,
    onAction: (ReaderSettingsAction) -> Unit,
    sheetContent: @Composable (ReaderSettingsCategory, (ReaderSettingsCategory) -> Unit) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedCategory by rememberSaveable { mutableStateOf(ReaderSettingsCategory.Typography) }
    val density = LocalDensity.current

    val isSystemDark = isSystemInDarkTheme()
    val readingColors = remember(settings, isSystemDark) {
        settings.resolveColors(isSystemDark)
    }
    val themeBgColor = readingColors.background
    val themeTextColor = readingColors.onBackground

    BoxWithConstraints(
        modifier = modifier.fillMaxSize()
    ) {
        val totalHeightPx = constraints.maxHeight.toFloat()
        val totalHeightDp = maxHeight

        val expandedOffset = totalHeightPx * (1f - SheetDetent.Expanded.heightFraction) // 0.20f
        val halfOffset = totalHeightPx * (1f - SheetDetent.Half.heightFraction)         // 0.50f
        val collapsedOffset = totalHeightPx * (1f - SheetDetent.Collapsed.heightFraction) // 0.80f

        val anchors = remember(totalHeightPx) {
            DraggableAnchors {
                SheetDetent.Expanded at expandedOffset
                SheetDetent.Half at halfOffset
                SheetDetent.Collapsed at collapsedOffset
            }
        }

        val draggableState = remember {
            AnchoredDraggableState(initialValue = SheetDetent.Half)
        }

        LaunchedEffect(anchors) {
            draggableState.updateAnchors(anchors)
        }

        val currentOffset = draggableState.offset.takeIf { !it.isNaN() } ?: halfOffset
        val currentOffsetDp = with(density) { currentOffset.toDp() }

        // =====================================================================
        // 1. 底层：100% 满屏通铺小说仿真阅读画布 (与阅读器正文视觉 100% 完全一致)
        // 底部内边距动态加上折叠档面板高度，使底部状态栏刚好在折叠面板上方完整展示
        // =====================================================================
        ReaderSettingsPreviewCanvas(
            settings = settings,
            themeBgColor = themeBgColor,
            themeTextColor = themeTextColor,
            collapsedSheetHeightDp = totalHeightDp * SheetDetent.Collapsed.heightFraction,
            modifier = Modifier.fillMaxSize()
        )

        // =====================================================================
        // 2. 覆盖层：多档位悬浮滑动面板 (32dp 大圆角永远保持，手柄独占高度拖拽)
        // 纯正标准的 surfaceContainer 底色，tonalElevation = 0.dp 消除色调加深
        // =====================================================================
        Surface(
            shape = SheetShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 0.dp,
            shadowElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(totalHeightDp - currentOffsetDp)
                .align(Alignment.BottomCenter)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // DragHandle 抓手区域 (40dp 触控条，独占面板高度拖拽手势，与列表滚动彻底解耦)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .anchoredDraggable(
                            state = draggableState,
                            orientation = Orientation.Vertical
                        )
                ) {
                    Surface(
                        shape = PillShape,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.40f),
                        modifier = Modifier
                            .width(36.dp)
                            .height(4.5.dp)
                    ) {}
                }

                // 三大分类设置项内容列表 (内部 LazyColumn 自由顺畅滚动，绝不抢占手势)
                sheetContent(selectedCategory) { selectedCategory = it }
            }
        }

        // =====================================================================
        // 3. 独立浮动层：底部 Tab 切换胶囊 (永远稳稳悬浮在屏幕正下方安全区)
        // =====================================================================
        ReaderSettingsFloatingDock(
            selectedCategory = selectedCategory,
            onCategorySelected = { selectedCategory = it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = DockMetrics.BottomMargin)
        )

        // =====================================================================
        // 4. 顶栏：沉浸式返回操作条，小说纸张专属垂直梯度羽化消融
        // =====================================================================
        TopAppBar(
            title = {
                Text(
                    text = stringResource(R.string.reader_settings_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = themeTextColor
                )
            },
            navigationIcon = {
                IconButton(onClick = { onAction(ReaderSettingsAction.NavigateBack) }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.reader_settings_back),
                        tint = themeTextColor
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent
            ),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .drawBehind {
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.00f to themeBgColor,
                            0.85f to themeBgColor,
                            1.00f to Color.Transparent
                        )
                    )
                }
        )
    }
}

/**
 * 真实小说排版背景画布组件。
 */
@Composable
fun ReaderSettingsPreviewCanvas(
    settings: ReadingSettings,
    themeBgColor: androidx.compose.ui.graphics.Color,
    themeTextColor: androidx.compose.ui.graphics.Color,
    collapsedSheetHeightDp: androidx.compose.ui.unit.Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val selectedFont = remember(settings.fontPreset, settings.customFonts) {
        resolveReaderFontFamily(context, settings.fontPreset, settings.customFonts)
    }

    val sampleTitle = "第一章 暮色与白雪"
    val sampleParagraphs = listOf(
        "微风穿过静谧的森林，树叶沙沙作响，像是古老故事的低语。远方的地平线上，夕阳正缓缓沉入苍茫的山峦，将整片天际染成温暖的绯红与金橙。",
        "“如果故事在这里停下，”她轻声说道，目光越过窗棂望向庭院里纷飞的落叶，“那所有的回忆都会定格在最美好的黄昏。”",
        "“但旅途才刚刚开始。”他合上泛黄的书页，微笑着回答，“文字不会因黑夜的降临而褪色，只要还有人在读，故事里的星光便永远不会熄灭。”",
        "白雪开始在天地间无声地落下，轻盈地覆在屋檐与青石阶上。灯火初上，整个房间在柔和的静谧中渐渐沉睡，唯有书页翻动的轻响，在时光中绵长回荡。",
        "窗外的钟楼敲响了沉沉的暮钟，远方村落里升起缕缕炊烟，在灰蓝色的天幕下缓缓散开。寒意透过窗缝悄悄渗入，炉膛里的木柴发出噼啪的轻响，火光映照在两人的脸庞上，跳跃着明灭不定的光晕。",
        "“你看，”他指着书本扉页上那行早已淡去的题签，“无论是多漫长的冬夜，总有人在记录着春天来临的消息。这或许就是阅读的意义吧。”",
        "她微微颔首，端起桌上温热的红茶，白瓷杯沿泛着温润的光泽。茶香在空气中氤氲开来，与旧纸张特有的微甘混杂在一起，构成了这个安静夜晚里最动人的气息。",
        "夜色终于彻底笼罩了大地，星河在云层的缝隙间悄然浮现，璀璨而遥远。故事在纸上流淌，如同未曾停歇的河流，静静流向未知的明朝。"
    )

    val previewMetrics = remember(settings) {
        val sampleTotalChars = 360_000L
        val safeCharsPerPage = settings.standardPageCharCount.coerceAtLeast(100)
        val totalStdPages = ((sampleTotalChars + safeCharsPerPage - 1) / safeCharsPerPage).toInt().coerceAtLeast(1)
        val currentStdPage = ((0.275f * totalStdPages).toInt() + 1).coerceIn(1, totalStdPages)
        ReaderStatusBarMetrics(
            chapterTitle = sampleTitle,
            chapterNumber = 1,
            totalChapters = 62,
            currentPage = 1,
            totalPages = 18,
            progressPercent = 0.275f,
            chapterProgress = 0.05f,
            currentStandardPage = currentStdPage,
            totalStandardPages = totalStdPages
        )
    }

    val currentDensity = LocalDensity.current
    val previewDensity = remember(currentDensity.density) {
        Density(density = currentDensity.density, fontScale = 1.0f)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(themeBgColor)
            .statusBarsPadding()
            .padding(
                start = settings.pagePaddingLeftDp.dp,
                end = settings.pagePaddingRightDp.dp,
                top = (settings.pagePaddingTopDp + 48f).dp,
                bottom = settings.pagePaddingBottomDp.dp + collapsedSheetHeightDp
            )
    ) {
        CompositionLocalProvider(LocalDensity provides previewDensity) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                // 页眉 (若配置了任意顶部槽位)
                val hasHeader = settings.headerLeftComponent != null || settings.headerCenterComponent != null || settings.headerRightComponent != null
                if (hasHeader) {
                    ReaderStatusBarRow(
                        leftComponent = settings.headerLeftComponent,
                        centerComponent = settings.headerCenterComponent,
                        rightComponent = settings.headerRightComponent,
                        metrics = previewMetrics,
                        settings = settings,
                        contentColor = themeTextColor.copy(alpha = if (settings.statusBarDimmed) 0.55f else 0.88f),
                        fontSize = settings.statusBarFontSizeSp.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                    )
                }

                // 正文段落 (支持自由垂直平滑滚动)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = sampleTitle,
                        style = TextStyle(
                            fontFamily = selectedFont,
                            fontSize = (settings.fontSizeSp * 1.25f).sp,
                            fontWeight = FontWeight.Bold,
                            color = themeTextColor
                        ),
                        modifier = Modifier.padding(bottom = 12.dp)
                    )

                    sampleParagraphs.forEach { para ->
                        Text(
                            text = para,
                            style = TextStyle(
                                fontFamily = selectedFont,
                                fontSize = settings.fontSizeSp.sp,
                                fontWeight = FontWeight(settings.fontWeight),
                                lineHeight = (settings.fontSizeSp * settings.lineHeightMultiplier).sp,
                                letterSpacing = settings.letterSpacingSp.sp,
                                textAlign = if (settings.textAlign == "left") TextAlign.Start else TextAlign.Justify,
                                textIndent = TextIndent(firstLine = (settings.fontSizeSp * settings.indentChars).sp),
                                color = themeTextColor
                            )
                        )
                        Spacer(modifier = Modifier.height(settings.paragraphSpacingDp.dp))
                    }
                }

                // 页脚 (若配置了任意底部槽位)
                val hasFooter = settings.footerLeftComponent != null || settings.footerCenterComponent != null || settings.footerRightComponent != null
                if (hasFooter) {
                    ReaderStatusBarRow(
                        leftComponent = settings.footerLeftComponent,
                        centerComponent = settings.footerCenterComponent,
                        rightComponent = settings.footerRightComponent,
                        metrics = previewMetrics,
                        settings = settings,
                        contentColor = themeTextColor.copy(alpha = if (settings.statusBarDimmed) 0.55f else 0.88f),
                        fontSize = settings.statusBarFontSizeSp.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                    )
                }
            }
        }
    }
}

@Preview(name = "Reader Settings Screen Preview", showBackground = true)
@Composable
private fun ReaderSettingsContentPreview() {
    AperireTheme {
        ReaderSettingsContent(
            settings = ReadingSettings(),
            onAction = {},
            sheetContent = { _, _ -> }
        )
    }
}

@Preview(name = "Reader Settings Canvas Preview", showBackground = true)
@Composable
private fun ReaderSettingsPreviewCanvasPreview() {
    AperireTheme {
        ReaderSettingsPreviewCanvas(
            settings = ReadingSettings(),
            themeBgColor = Color(0xFFF7F4EB),
            themeTextColor = Color(0xFF2C2A29)
        )
    }
}
