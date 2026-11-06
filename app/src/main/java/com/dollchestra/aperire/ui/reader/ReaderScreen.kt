package com.dollchestra.aperire.ui.reader

import android.app.Activity
import android.content.ContextWrapper
import android.content.Intent
import android.view.ViewTreeObserver
import android.widget.Toast
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Toc
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Highlight
import com.dollchestra.aperire.domain.book.HighlightStyle
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.book.matchesOffset
import com.dollchestra.aperire.domain.reader.ReaderDockAction
import com.dollchestra.aperire.domain.reader.ReaderJson
import com.dollchestra.aperire.domain.reader.ReaderOutboundEvent
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import com.dollchestra.aperire.domain.reader.SelectionAnchorMath
import com.dollchestra.aperire.ui.theme.bookCoverShape
import com.dollchestra.aperire.ui.reader.canvas.ReaderCanvas
import com.dollchestra.aperire.ui.reader.canvas.ReaderCanvasState
import com.dollchestra.aperire.ui.reader.canvas.epub.EpubEngineController
import com.dollchestra.aperire.ui.reader.shell.AnnotationSheet
import com.dollchestra.aperire.ui.reader.shell.BookmarkSheet
import com.dollchestra.aperire.ui.reader.shell.ChapterDrawerSheet
import com.dollchestra.aperire.ui.reader.shell.DockActionItem
import com.dollchestra.aperire.ui.reader.shell.FloatingReaderDock
import com.dollchestra.aperire.ui.reader.shell.FloatingReaderTopBar
import com.dollchestra.aperire.ui.reader.shell.FloatingSelectionToolbar
import com.dollchestra.aperire.ui.reader.shell.NoteBottomSheet
import com.dollchestra.aperire.ui.reader.shell.ProcessTextHelper
import com.dollchestra.aperire.ui.reader.shell.ReaderImagePreview
import com.dollchestra.aperire.ui.reader.shell.ReaderImageViewer
import com.dollchestra.aperire.ui.reader.shell.ReaderSettingsSheet
import com.dollchestra.aperire.ui.reader.shell.ReaderStatusBarOverlay
import com.dollchestra.aperire.ui.theme.LocalReadingColors
import com.dollchestra.aperire.ui.theme.ReadingThemeProvider

/**
 * 阅读器主屏全屏宿主容器。
 *
 * 统筹原生 Compose 交互悬浮镀铬件（[FloatingReaderTopBar]、[FloatingReaderDock]）、
 * 格式自适应排版画布（[ReaderCanvas]）、全屏插图大图查看器（[ReaderImageViewer]）、
 * 状态栏渲染覆盖层（[ReaderStatusBarOverlay]）、以及二级抽屉与设置面板（[ChapterDrawerSheet]、[ReaderSettingsSheet]）。
 * 支持共享元素入场转场、二阶段预测式返回手势与沉浸式系统栏生命周期协同。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ReaderScreen(
    viewModel: ReaderViewModel,
    initialChapterIndex: Int? = null,
    isOpeningAsCover: Boolean = false,
    onBack: () -> Unit,
    onNavigateToBookDetail: ((Long) -> Unit)? = null,
    onNavigateToCustomCss: () -> Unit = {},
    onNavigateToFontSettings: () -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    isParentTransitioning: Boolean = false,
    onCoverChapterChanged: (Boolean) -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val bookmarks by viewModel.bookmarks.collectAsState()

    val isCurrentBookmarked = remember(bookmarks, uiState.currentChapterIndex, uiState.currentCharOffset) {
        bookmarks.any { it.matchesOffset(uiState.currentChapterIndex, uiState.currentCharOffset) }
    }

    val context = LocalContext.current
    val density = LocalDensity.current
    val clipboardManager = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val transitionCoverShape = bookCoverShape(uiState.isSkeuomorphicCover)

    var showControls by rememberSaveable { mutableStateOf(false) }
    var showMoreActionsMenu by rememberSaveable { mutableStateOf(false) }
    var showSettingsSheet by rememberSaveable { mutableStateOf(false) }
    var showChapterSheet by rememberSaveable { mutableStateOf(false) }
    var showBookmarkSheet by rememberSaveable { mutableStateOf(false) }
    var showAnnotationSheet by rememberSaveable { mutableStateOf(false) }
    var editingHighlight by remember { mutableStateOf<Highlight?>(null) }
    var engineController by remember { mutableStateOf<EpubEngineController?>(null) }
    var activeImagePreview by remember { mutableStateOf<ReaderImagePreview?>(null) }
    var activeSelectionEvent by remember { mutableStateOf<ReaderOutboundEvent.TextSelectionChanged?>(null) }
    var canvasRootOffset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }

    LaunchedEffect(showControls, uiState.currentChapterIndex) {
        if (showControls) {
            activeSelectionEvent = null
        }
    }

    // 阶梯式生命周期调度：首帧让出给导航容器几何形变，次帧激活正文画布，正文稳定后再闲时预热控制坞
    var isCanvasWarmupAllowed by remember { mutableStateOf(false) }
    var isControlsPrewarmed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        isCanvasWarmupAllowed = true
        withFrameNanos { }
        isControlsPrewarmed = true
    }

    val isActionsReady = showControls || isControlsPrewarmed
    val currentReadingIsDark = LocalReadingColors.current.isDark
    val dockActions = remember(
        isActionsReady,
        showChapterSheet,
        showBookmarkSheet,
        activeImagePreview,
        showSettingsSheet,
        showAnnotationSheet,
        settings.autoTurnEnabled,
        settings.dockActionOrder,
        currentReadingIsDark,
        isCurrentBookmarked,
        uiState.illustrations
    ) {
        if (!isActionsReady) {
            emptyList()
        } else {
            val tocDesc = context.getString(R.string.reader_toc)
            val galleryDesc = context.getString(R.string.reader_action_gallery)
            val autoTurnDesc = context.getString(R.string.reader_action_auto_turn)
            val bookmarkDesc = context.getString(R.string.reader_action_bookmark)
            val annotationDesc = context.getString(R.string.reader_annotation_drawer_title)
            val annotationLabel = context.getString(R.string.reader_dock_label_annotations)
            val settingsDesc = context.getString(R.string.reader_settings)
            val cycleThemeDesc = context.getString(R.string.reader_cycle_theme)
            val bookmarkListDesc = context.getString(R.string.reader_drawer_tab_bookmarks)

            val builders: Map<ReaderDockAction, DockActionItem> = mapOf(
                ReaderDockAction.Toc to DockActionItem.SheetLauncher(
                    action = ReaderDockAction.Toc,
                    icon = Icons.AutoMirrored.Filled.Toc,
                    contentDescription = tocDesc,
                    isSheetOpen = showChapterSheet,
                    onClick = {
                        showControls = false
                        showChapterSheet = true
                    }
                ),
                ReaderDockAction.Gallery to DockActionItem.SheetLauncher(
                    action = ReaderDockAction.Gallery,
                    icon = Icons.Default.PhotoLibrary,
                    contentDescription = galleryDesc,
                    isSheetOpen = activeImagePreview != null,
                    onClick = {
                        val firstIllust = uiState.illustrations.firstOrNull()
                        if (firstIllust != null) {
                            showControls = false
                            activeImagePreview = ReaderImagePreview(
                                url = firstIllust.path,
                                alt = firstIllust.alt,
                                width = firstIllust.width,
                                height = firstIllust.height
                            )
                        } else {
                            Toast.makeText(context, context.getString(R.string.reader_no_illustrations), Toast.LENGTH_SHORT).show()
                        }
                    }
                ),
                ReaderDockAction.AutoTurn to DockActionItem.ToggleShortcut(
                    action = ReaderDockAction.AutoTurn,
                    inactiveIcon = Icons.Default.PlayArrow,
                    activeIcon = Icons.Default.Pause,
                    contentDescription = autoTurnDesc,
                    isActive = settings.autoTurnEnabled,
                    onToggle = { viewModel.toggleAutoTurn() }
                ),
                ReaderDockAction.Bookmark to DockActionItem.ToggleShortcut(
                    action = ReaderDockAction.Bookmark,
                    inactiveIcon = Icons.Outlined.BookmarkBorder,
                    activeIcon = Icons.Default.Bookmark,
                    contentDescription = bookmarkDesc,
                    isActive = isCurrentBookmarked,
                    onToggle = { viewModel.toggleBookmarkAtCurrentOffset() }
                ),
                ReaderDockAction.Annotations to DockActionItem.SheetLauncher(
                    action = ReaderDockAction.Annotations,
                    icon = Icons.Outlined.BorderColor,
                    contentDescription = annotationDesc,
                    label = annotationLabel,
                    isSheetOpen = showAnnotationSheet,
                    onClick = {
                        showControls = false
                        showAnnotationSheet = true
                    }
                ),
                ReaderDockAction.Settings to DockActionItem.SheetLauncher(
                    action = ReaderDockAction.Settings,
                    icon = Icons.Default.Tune,
                    contentDescription = settingsDesc,
                    isSheetOpen = showSettingsSheet,
                    onClick = {
                        showControls = false
                        showSettingsSheet = true
                    }
                ),
                ReaderDockAction.CycleTheme to DockActionItem.ToggleShortcut(
                    action = ReaderDockAction.CycleTheme,
                    inactiveIcon = Icons.Outlined.DarkMode,
                    activeIcon = Icons.Outlined.LightMode,
                    contentDescription = cycleThemeDesc,
                    isActive = currentReadingIsDark,
                    onToggle = { viewModel.toggleThemeMode(currentReadingIsDark) }
                ),
                ReaderDockAction.BookmarkList to DockActionItem.SheetLauncher(
                    action = ReaderDockAction.BookmarkList,
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    contentDescription = bookmarkListDesc,
                    isSheetOpen = showBookmarkSheet,
                    onClick = {
                        showControls = false
                        showBookmarkSheet = true
                    }
                )
            )
            settings.dockActionOrder.mapNotNull { builders[it] }
        }
    }

    // 屏幕常亮与沉浸式系统栏控制
    val currentView = LocalView.current
    val window = remember(currentView) {
        var ctx = currentView.context
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return@remember ctx.window
            ctx = ctx.baseContext
        }
        null
    }
    val insetsController = remember(window, currentView) {
        window?.let { WindowCompat.getInsetsController(it, currentView) }
    }

    DisposableEffect(settings.keepScreenOn) {
        currentView.keepScreenOn = settings.keepScreenOn
        onDispose {
            currentView.keepScreenOn = false
        }
    }

    var isExiting by remember { mutableStateOf(false) }

    val prevLightStatusBars = remember { insetsController?.isAppearanceLightStatusBars ?: true }
    val prevLightNavBars = remember { insetsController?.isAppearanceLightNavigationBars ?: true }

    val restoreSystemBars: () -> Unit = remember(insetsController, currentView) {
        {
            insetsController?.apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
                show(WindowInsetsCompat.Type.systemBars())
                isAppearanceLightStatusBars = prevLightStatusBars
                isAppearanceLightNavigationBars = prevLightNavBars
            }
            currentView.requestApplyInsets()
        }
    }

    val applySystemBars: (Boolean) -> Unit = remember(insetsController, currentView, isParentTransitioning, isExiting) {
        { visible ->
            if (isParentTransitioning || isExiting) {
                restoreSystemBars()
            } else {
                currentView.post {
                    insetsController?.apply {
                        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
                        if (visible) {
                            show(WindowInsetsCompat.Type.systemBars())
                        } else {
                            hide(WindowInsetsCompat.Type.systemBars())
                        }
                    }
                }
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.resumeReadingSession()
                Lifecycle.Event.ON_STOP -> viewModel.pauseReadingSession()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        viewModel.resumeReadingSession()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.pauseReadingSession()
        }
    }

    // 阅读器被书籍详情页挂起时仍留在组合内，需由转场状态显式暂停会话计时
    LaunchedEffect(isParentTransitioning) {
        if (isParentTransitioning) {
            viewModel.pauseReadingSession()
        } else {
            viewModel.resumeReadingSession()
            applySystemBars(showControls)
        }
    }

    DisposableEffect(lifecycleOwner, currentView, applySystemBars, showControls, isExiting) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (!isExiting) {
                    applySystemBars(showControls)
                }
            } else if (event == Lifecycle.Event.ON_STOP) {
                viewModel.flushProgress()
            }
        }
        val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (hasFocus && !isExiting) {
                applySystemBars(showControls)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        currentView.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            currentView.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener)
        }
    }

    // 路由动画就绪与沉浸同步：当当前页面在共享元素过渡中达到 Visible 前台状态时强制对齐沉浸状态
    if (animatedVisibilityScope != null) {
        LaunchedEffect(animatedVisibilityScope.transition.targetState, showControls, isExiting) {
            if (animatedVisibilityScope.transition.targetState == EnterExitState.Visible && !isExiting) {
                applySystemBars(showControls)
            }
        }
    }

    val handleBack: () -> Unit = remember(onBack) {
        {
            if (!isExiting) {
                isExiting = true
                onBack()
            }
        }
    }

    // 更多工具气泡打开时优先收起气泡，未展开时再由预测式返回手势收起控制栏
    val handleControlsBack = showControls && !showSettingsSheet && !showChapterSheet && activeImagePreview == null && !isParentTransitioning
    var controlsBackProgress by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler(enabled = handleControlsBack) { progress ->
        try {
            progress.collect { backEvent ->
                controlsBackProgress = backEvent.progress
            }
            if (showMoreActionsMenu) {
                showMoreActionsMenu = false
            } else {
                showControls = false
            }
        } finally {
            controlsBackProgress = 0f
        }
    }

    LaunchedEffect(showControls) {
        if (!showControls) showMoreActionsMenu = false
    }
    LaunchedEffect(showSettingsSheet, showChapterSheet, showBookmarkSheet, showAnnotationSheet, activeImagePreview) {
        if (showSettingsSheet || showChapterSheet || showBookmarkSheet || showAnnotationSheet || activeImagePreview != null) {
            showMoreActionsMenu = false
        }
    }

    // 沉浸模式系统栏生命周期管理：首帧挂载沉浸，退场时安全释放恢复系统栏
    DisposableEffect(insetsController) {
        applySystemBars(false)
        onDispose {
            restoreSystemBars()
        }
    }

    // 控制菜单唤醒/收起、大图预览与跨页预测式返回时联动显隐系统栏
    LaunchedEffect(showControls, activeImagePreview, isParentTransitioning) {
        if (isParentTransitioning) {
            restoreSystemBars()
        } else if (!isExiting) {
            applySystemBars(showControls && activeImagePreview == null)
        }
    }

    ReadingThemeProvider(settings = settings) {
        val readingColors = LocalReadingColors.current

        val currentChapter = uiState.chapters.getOrNull(uiState.currentChapterIndex)
        val book = uiState.book
        val isCoverChapter = if (book != null) {
            currentChapter?.isCover == true || (uiState.currentChapterIndex == 0 && book.coverPath != null)
        } else {
            isOpeningAsCover
        }

        LaunchedEffect(isCoverChapter) {
            onCoverChapterChanged(isCoverChapter)
        }

        // 状态栏与导航栏图标深浅色跟随阅读主题自适应 (封面页强制浅色图标)
        LaunchedEffect(insetsController, readingColors.isDark, isCoverChapter) {
            insetsController?.let { controller ->
                val isDark = if (isCoverChapter) true else readingColors.isDark
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
            }
        }

        val containerModifier = Modifier.fillMaxSize()

        val animatedBgColor by animateColorAsState(
            targetValue = readingColors.background,
            animationSpec = tween(300),
            label = "reader_bg"
        )

        val pageTable = remember(
            uiState.chapters,
            uiState.currentChapterIndex,
            uiState.totalPages,
            uiState.chapterPageCounts,
            settings.fontSizeSp,
            settings.lineHeightMultiplier,
            uiState.book?.wordCount,
            uiState.totalBytes
        ) {
            val effectiveSamples = if (uiState.totalPages > 0 && uiState.currentChapterIndex in uiState.chapters.indices) {
                if (uiState.chapterPageCounts[uiState.currentChapterIndex] == uiState.totalPages) {
                    uiState.chapterPageCounts
                } else {
                    uiState.chapterPageCounts + (uiState.currentChapterIndex to uiState.totalPages)
                }
            } else {
                uiState.chapterPageCounts
            }
            ReaderSeekMath.buildPhysicalPageTable(
                chapters = uiState.chapters,
                chapterPageSamples = effectiveSamples,
                fontSizeSp = settings.fontSizeSp,
                lineHeightMultiplier = settings.lineHeightMultiplier,
                wordCount = uiState.book?.wordCount ?: 0L,
                totalBytes = uiState.totalBytes
            )
        }

        val statusBarMetrics = remember(uiState, pageTable, settings.standardPageCharCount) {
            ReaderStatusBarMetrics.from(uiState, pageTable, settings.standardPageCharCount)
        }

        val transition = animatedVisibilityScope?.transition
        val backdropAlpha by (transition?.animateFloat(
            transitionSpec = {
                if (targetState == EnterExitState.Visible) {
                    tween(durationMillis = 260, easing = LinearOutSlowInEasing)
                } else {
                    tween(durationMillis = 180, easing = FastOutLinearInEasing)
                }
            },
            label = "cover_backdrop_alpha"
        ) { state ->
            if (state == EnterExitState.Visible) 1f else 0f
        } ?: remember { mutableFloatStateOf(1f) })

        val blurRadius by (transition?.animateDp(
            transitionSpec = {
                tween(durationMillis = 40, easing = FastOutLinearInEasing)
            },
            label = "reader_exit_blur"
        ) { state ->
            if (state == EnterExitState.Visible || isCoverChapter) 0.dp else 24.dp
        } ?: remember { mutableStateOf(0.dp) })

        val contentAlpha by animateFloatAsState(
            targetValue = if (!uiState.isLoading || isCoverChapter) 1f else 0f,
            animationSpec = tween(
                durationMillis = 150,
                easing = LinearOutSlowInEasing
            ),
            label = "reader_content_alpha"
        )

        BoxWithConstraints(
            modifier = containerModifier
        ) {
            val screenWidthPx = constraints.maxWidth
            val screenHeightPx = constraints.maxHeight

            // 1. 底板层：纯净不透明底色（随卡片飞入以 260ms 柔和晕染显现，退场时 180ms 淡出露出书架）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = backdropAlpha
                    }
                    .background(animatedBgColor)
            )

            // 2. 正文与阅读层：伴随卡片展开立即挂载预热排版，以 150ms 柔和减速淡入自然显现；退出时 40ms 极速高斯模糊消融消失
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = contentAlpha
                        val blurPx = blurRadius.toPx()
                        renderEffect = if (blurPx > 0.5f) BlurEffect(blurPx, blurPx) else null
                    }
            ) {
                if (isCanvasWarmupAllowed) {
                    val canvasState = remember(
                        uiState.book?.id,
                        uiState.currentChapterIndex,
                        uiState.seekRequestId,
                        uiState.initialCharOffset,
                        uiState.initialChapterProgress,
                        uiState.targetImagePath,
                        uiState.isLoading,
                        uiState.isSkeuomorphicCover,
                        settings,
                        showControls
                    ) {
                        ReaderCanvasState(
                            uiState = uiState,
                            settings = settings,
                            showControls = showControls,
                            onResolveCoverBitmap = { reqWidth, reqHeight ->
                                viewModel.loadCoverBitmap(reqWidth, reqHeight)
                            },
                            onToggleControls = { showControls = !showControls },
                            onDoubleTap = {
                                if (settings.hapticFeedback) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                                viewModel.handleDoubleTap(readingColors.isDark)
                            },
                            onImageLongPress = { url, alt, width, height ->
                                showControls = false
                                activeImagePreview = ReaderImagePreview(
                                    url = url,
                                    alt = alt,
                                    width = width,
                                    height = height
                                )
                            },
                            onPrevChapter = {
                                if (uiState.currentChapterIndex > 0) {
                                    viewModel.switchChapterToLastPage(uiState.currentChapterIndex - 1)
                                }
                            },
                            onNextChapter = {
                                if (uiState.currentChapterIndex < uiState.chapters.size - 1) {
                                    viewModel.switchChapter(uiState.currentChapterIndex + 1, isJump = false)
                                }
                            },
                            onSelectChapter = { newIndex ->
                                viewModel.switchChapter(newIndex)
                            },
                            onProgressUpdate = { chapterIndex, offset, chapterProgress, currentPage, totalPages, epoch ->
                                viewModel.updateProgress(chapterIndex, offset, chapterProgress, currentPage, totalPages, epoch = epoch)
                            },
                            onNavigationAck = viewModel::onNavigationAck,
                            onResolveCurrentProgress = {
                                viewModel.uiState.value.currentCharOffset to viewModel.uiState.value.currentChapterProgress
                            },
                            onChaptersHarvested = viewModel::onChaptersHarvested,
                            onTextSelectionChanged = { event ->
                                activeSelectionEvent = if (event.active) event else null
                            },
                            onHighlightClicked = { event ->
                                val hl = uiState.allHighlights.find { it.id == event.highlightId }
                                if (hl != null) {
                                    editingHighlight = hl
                                }
                            },
                            onBindController = { ctrl ->
                                engineController = ctrl
                            },
                            onCanvasBoundsChanged = { offset ->
                                canvasRootOffset = offset
                            },
                            onBack = handleBack
                        )
                    }

                    ReaderCanvas(
                        state = canvasState,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope
                    ) { pageContent ->
                        ReaderStatusBarOverlay(
                            visible = !showControls && !uiState.isLoading && !isCoverChapter,
                            metrics = statusBarMetrics,
                            settings = settings
                        ) {
                            pageContent()

                            // 垂直滚动模式边缘渐隐遮罩（贴合内部正文版芯上下边缘）
                            if (settings.pageMode == PageMode.Vertical && settings.edgeFadeMask && !isCoverChapter) {
                                val fadeHeight = 28.dp
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .fillMaxWidth()
                                        .height(fadeHeight)
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(readingColors.background, Color.Transparent)
                                            )
                                        )
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .height(fadeHeight)
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(Color.Transparent, readingColors.background)
                                            )
                                        )
                                )
                            }
                        }
                    }
                }
            }

            // 唤醒菜单时轻触正文任意区域收起菜单；当开始退场时即刻放行后续手势，确保用户快速连击可随时打断并重新唤出
            AnimatedVisibility(
                visible = showControls,
                enter = fadeIn(animationSpec = tween(durationMillis = 150)),
                exit = fadeOut(animationSpec = tween(durationMillis = 200))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(showControls) {
                            if (!showControls) return@pointerInput
                            detectTapGestures(
                                onTap = {
                                    if (showMoreActionsMenu) {
                                        showMoreActionsMenu = false
                                    } else {
                                        showControls = false
                                    }
                                }
                            )
                        }
                )
            }

            // 顶部悬浮栏与底部工具坞：闲时二次预热就绪或用户唤起菜单时才挂载，彻底卸下转场期的主线程装配开销
            if (isActionsReady) {
                FloatingReaderTopBar(
                    visible = showControls,
                    title = uiState.book?.title ?: "",
                    onBack = handleBack,
                    onOpenDetail = uiState.book?.let { b ->
                        {
                            showControls = false
                            onNavigateToBookDetail?.invoke(b.id)
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .graphicsLayer {
                            if (controlsBackProgress > 0f) {
                                alpha = (1f - controlsBackProgress * 0.85f).coerceIn(0f, 1f)
                                translationY = -controlsBackProgress * 36.dp.toPx()
                                val s = 1f - controlsBackProgress * 0.04f
                                scaleX = s
                                scaleY = s
                            }
                        }
                )

                FloatingReaderDock(
                    visible = showControls,
                    currentChapterTitle = statusBarMetrics.chapterTitle,
                    currentProgressPercent = statusBarMetrics.progressPercent,
                    chapters = uiState.chapters,
                    chapterBreakpoints = uiState.chapterBreakpoints,
                    visibleDividers = uiState.visibleDividers,
                    canPrevChapter = uiState.currentChapterIndex > 0,
                    canNextChapter = uiState.currentChapterIndex < uiState.chapters.size - 1,
                    onProgressChange = { percent ->
                        viewModel.seekToGlobalProgress(percent)
                    },
                    onPrevChapter = {
                        if (uiState.currentChapterIndex > 0) {
                            viewModel.switchChapter(uiState.currentChapterIndex - 1, isJump = false)
                        }
                    },
                    onNextChapter = {
                        if (uiState.currentChapterIndex < uiState.chapters.size - 1) {
                            viewModel.switchChapter(uiState.currentChapterIndex + 1, isJump = false)
                        }
                    },
                    actions = dockActions,
                    isMoreActionsOpen = showMoreActionsMenu,
                    onToggleMoreActions = { showMoreActionsMenu = !showMoreActionsMenu },
                    onReorderActions = viewModel::updateDockActionOrder,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .graphicsLayer {
                            if (controlsBackProgress > 0f) {
                                alpha = (1f - controlsBackProgress * 0.85f).coerceIn(0f, 1f)
                                translationY = controlsBackProgress * 56.dp.toPx()
                                val s = 1f - controlsBackProgress * 0.06f
                                scaleX = s
                                scaleY = s
                            }
                        }
                )
            }

            // 设置面板弹窗 (全新统一 BottomSheet，支持多档悬停与全量 3 大分类配置)
            if (showSettingsSheet) {
                ReaderSettingsSheet(
                    onDismiss = { showSettingsSheet = false },
                    onNavigateToCustomCss = {
                        showSettingsSheet = false
                        onNavigateToCustomCss()
                    },
                    onNavigateToFontSettings = {
                        showSettingsSheet = false
                        onNavigateToFontSettings()
                    }
                )
            }

            // 目录抽屉弹窗
            if (showChapterSheet) {
                ChapterDrawerSheet(
                    tocTree = uiState.tocTree,
                    currentChapterIndex = uiState.currentChapterIndex,
                    onSelectChapter = { index ->
                        viewModel.switchChapter(index)
                        showControls = false
                    },
                    onDismiss = { showChapterSheet = false }
                )
            }

            // 独立书签管理底部弹窗
            if (showBookmarkSheet) {
                BookmarkSheet(
                    bookmarks = bookmarks,
                    chapterByteOffsets = uiState.chapterByteOffsets,
                    totalBytes = uiState.totalBytes,
                    onSelectBookmark = { bookmark ->
                        viewModel.jumpToBookmark(bookmark)
                        showControls = false
                    },
                    onDeleteBookmark = { bookmarkId ->
                        viewModel.deleteBookmark(bookmarkId)
                    },
                    onDismiss = { showBookmarkSheet = false }
                )
            }

            // 全书划线与想法汇总抽屉
            if (showAnnotationSheet) {
                AnnotationSheet(
                    highlights = uiState.allHighlights,
                    chapters = uiState.chapters,
                    chapterByteOffsets = uiState.chapterByteOffsets,
                    totalBytes = uiState.totalBytes,
                    onSelectHighlight = { highlight ->
                        viewModel.jumpToHighlight(highlight)
                        showControls = false
                        coroutineScope.launch {
                            delay(300L)
                            engineController?.pulseHighlight(highlight.id)
                        }
                    },
                    onEditHighlight = { highlight ->
                        editingHighlight = highlight
                    },
                    onDeleteHighlight = { highlightId ->
                        viewModel.deleteHighlight(highlightId)
                    },
                    onDismiss = { showAnnotationSheet = false }
                )
            }

            // 划线想法与批注编辑底栏
            editingHighlight?.let { highlight ->
                NoteBottomSheet(
                    selectedText = highlight.selectedText,
                    initialColorHex = highlight.colorHex,
                    initialNote = highlight.note,
                    onSave = { colorHex, note ->
                        if (highlight.colorHex != colorHex) {
                            viewModel.updateHighlightStyle(highlight.id, colorHex, highlight.style)
                        }
                        viewModel.updateHighlightNote(highlight.id, note)
                        editingHighlight = null
                    },
                    onDelete = {
                        viewModel.deleteHighlight(highlight.id)
                        editingHighlight = null
                    },
                    onDismiss = { editingHighlight = null }
                )
            }

            // 全屏插图查看器
            ReaderImageViewer(
                preview = activeImagePreview,
                bookId = uiState.book?.id ?: 0L,
                illustrations = uiState.illustrations,
                currentChapterIndex = uiState.currentChapterIndex,
                currentChapterTitle = statusBarMetrics.chapterTitle,
                onLoadImageBytes = viewModel::resolveImageBytes,
                onJumpToLocation = { chapterIndex, blockIndex, imagePath ->
                    activeImagePreview = null
                    viewModel.switchChapter(
                        chapterIndex = chapterIndex,
                        targetCharOffset = blockIndex,
                        targetImagePath = imagePath
                    )
                },
                onDismiss = { activeImagePreview = null }
            )

            // 文本选区悬浮操作胶囊工具栏
            val currentSelection = activeSelectionEvent
            val isSelectionVisible = currentSelection?.active == true &&
                currentSelection.rect != null &&
                !currentSelection.isScrolling &&
                !showControls &&
                !isCoverChapter &&
                activeImagePreview == null

            val rawSelectionRect = currentSelection?.rect
            if (isSelectionVisible && rawSelectionRect != null) {
                val absoluteRect = remember(rawSelectionRect, canvasRootOffset) {
                    rawSelectionRect.copy(
                        left = rawSelectionRect.left + canvasRootOffset.x,
                        top = rawSelectionRect.top + canvasRootOffset.y,
                        right = rawSelectionRect.right + canvasRootOffset.x,
                        bottom = rawSelectionRect.bottom + canvasRootOffset.y,
                        firstLineTop = rawSelectionRect.firstLineTop + canvasRootOffset.y,
                        firstLineBottom = rawSelectionRect.firstLineBottom + canvasRootOffset.y,
                        lastLineTop = rawSelectionRect.lastLineTop + canvasRootOffset.y,
                        lastLineBottom = rawSelectionRect.lastLineBottom + canvasRootOffset.y
                    )
                }

                val topInset = with(density) { WindowInsets.statusBars.asPaddingValues().calculateTopPadding().toPx() }
                val bottomInset = with(density) { WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().toPx() }
                val toolbarPos = remember(absoluteRect, density, screenWidthPx, screenHeightPx, topInset, bottomInset) {
                    SelectionAnchorMath.calculatePosition(
                        selectionRect = absoluteRect,
                        toolbarWidthPx = with(density) { 260.dp.toPx() },
                        toolbarHeightPx = with(density) { 48.dp.toPx() },
                        viewportWidthPx = screenWidthPx,
                        viewportHeightPx = screenHeightPx,
                        topSafeInsetPx = topInset,
                        bottomSafeInsetPx = bottomInset
                    )
                }

                FloatingSelectionToolbar(
                    visible = true,
                    position = toolbarPos,
                    onHighlight = { colorHex ->
                        val text = currentSelection.selectedText.orEmpty()
                        val anchor = currentSelection.anchor
                        val anchorJson = anchor?.let { ReaderJson.encodeToString(it) }
                        viewModel.addHighlight(
                            colorHex = colorHex,
                            selectedText = text,
                            startOffset = anchor?.startOffset ?: 0,
                            endOffset = anchor?.endOffset ?: text.length,
                            style = HighlightStyle.MARKER,
                            anchor = anchorJson
                        )
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        activeSelectionEvent = null
                        engineController?.clearSelection()
                    },
                    onNote = {
                        val text = currentSelection.selectedText.orEmpty()
                        val anchor = currentSelection.anchor
                        val anchorJson = anchor?.let { ReaderJson.encodeToString(it) }
                        viewModel.addHighlight(
                            colorHex = "#FFE082",
                            selectedText = text,
                            startOffset = anchor?.startOffset ?: 0,
                            endOffset = anchor?.endOffset ?: text.length,
                            note = "",
                            style = HighlightStyle.MARKER,
                            anchor = anchorJson
                        )
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        activeSelectionEvent = null
                        engineController?.clearSelection()
                        coroutineScope.launch {
                            delay(100L)
                            val latest = viewModel.uiState.value.allHighlights.lastOrNull()
                            if (latest != null) {
                                editingHighlight = latest
                            }
                        }
                    },
                    onSearch = {
                        activeSelectionEvent = null
                        engineController?.clearSelection()
                    },
                    onCopy = {
                        val text = currentSelection.selectedText.orEmpty()
                        clipboardManager.setText(AnnotatedString(text))
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        Toast.makeText(context, context.getString(R.string.reader_selection_copied_toast), Toast.LENGTH_SHORT).show()
                        activeSelectionEvent = null
                        engineController?.clearSelection()
                    },
                    onShare = {
                        val text = currentSelection.selectedText.orEmpty()
                        ProcessTextHelper.executeShare(context, text)
                        activeSelectionEvent = null
                        engineController?.clearSelection()
                    },
                    onWebSearch = {
                        val text = currentSelection.selectedText.orEmpty()
                        ProcessTextHelper.executeWebSearch(context, text)
                        activeSelectionEvent = null
                        engineController?.clearSelection()
                    },
                    onProcessTextAction = { action ->
                        val text = currentSelection.selectedText.orEmpty()
                        ProcessTextHelper.executeProcessText(context, text, action.component)
                        activeSelectionEvent = null
                        engineController?.clearSelection()
                    }
                )
            }
        }
    }
}


