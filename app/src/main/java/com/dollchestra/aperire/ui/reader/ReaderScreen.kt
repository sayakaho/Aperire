package com.dollchestra.aperire.ui.reader

import com.dollchestra.aperire.ui.navigation.findActivity
import android.content.Intent
import android.view.View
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Toc
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.book.matchesOffset
import com.dollchestra.aperire.domain.reader.ReaderDockAction
import com.dollchestra.aperire.domain.reader.ReaderJson
import com.dollchestra.aperire.domain.reader.ReaderOutboundEvent
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import com.dollchestra.aperire.domain.reader.SelectionAnchorMath
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.theme.bookCoverShape
import com.dollchestra.aperire.ui.reader.canvas.ReaderCanvas
import com.dollchestra.aperire.ui.reader.canvas.ReaderCanvasState
import com.dollchestra.aperire.ui.reader.canvas.epub.EpubEngineController
import com.dollchestra.aperire.ui.reader.chrome.ReaderNavigationSheet
import com.dollchestra.aperire.ui.reader.chrome.ReaderNavigationTab
import com.dollchestra.aperire.ui.components.readersettings.LocalReadingColors
import com.dollchestra.aperire.ui.components.readersettings.ReadingThemeProvider
import com.dollchestra.aperire.ui.components.readersettings.resolveColors
import com.dollchestra.aperire.ui.reader.chrome.ReaderStatusBarMetrics
import com.dollchestra.aperire.ui.reader.chrome.ReaderStatusBarOverlay
import com.dollchestra.aperire.ui.reader.chrome.DockActionItem
import com.dollchestra.aperire.ui.reader.chrome.FloatingReaderDock
import com.dollchestra.aperire.ui.reader.chrome.FloatingReaderTopBar
import com.dollchestra.aperire.ui.reader.chrome.FloatingSelectionToolbar
import com.dollchestra.aperire.ui.reader.chrome.ProcessTextHelper
import com.dollchestra.aperire.ui.reader.chrome.ReaderImagePreview
import com.dollchestra.aperire.ui.reader.chrome.ReaderImageViewer
import com.dollchestra.aperire.ui.reader.chrome.ReaderSettingsSheet

sealed interface ReaderChromeMode {
    data object Immersive : ReaderChromeMode

    data class TextSelection(
        val event: ReaderOutboundEvent.TextSelectionChanged
    ) : ReaderChromeMode

    data class Controls(
        val isMoreActionsExpanded: Boolean = false
    ) : ReaderChromeMode

    sealed interface Modal : ReaderChromeMode {
        data class Navigation(val tab: ReaderNavigationTab) : Modal
        data object Settings : Modal
        data class Gallery(val preview: ReaderImagePreview) : Modal
    }

    fun reduce(event: ChromeEvent): ReaderChromeMode = when (event) {
        ChromeEvent.ToggleControls -> when (this) {
            is Immersive, is TextSelection -> Controls()
            is Controls -> if (isMoreActionsExpanded) Controls(isMoreActionsExpanded = false) else Immersive
            is Modal -> this
        }
        ChromeEvent.DismissControls -> when (this) {
            is Controls -> Immersive
            else -> this
        }
        ChromeEvent.ToggleMoreActions -> when (this) {
            is Controls -> copy(isMoreActionsExpanded = !isMoreActionsExpanded)
            else -> this
        }
        is ChromeEvent.OpenNavigation -> Modal.Navigation(event.tab)
        ChromeEvent.OpenSettings -> Modal.Settings
        is ChromeEvent.OpenGallery -> Modal.Gallery(event.preview)
        ChromeEvent.DismissModal -> when (this) {
            is Modal -> Immersive
            else -> this
        }
        is ChromeEvent.SelectionChanged -> {
            if (event.event.active) {
                when (this) {
                    is Immersive, is TextSelection -> TextSelection(event.event)
                    is Controls, is Modal -> this
                }
            } else {
                when (this) {
                    is TextSelection -> Immersive
                    else -> this
                }
            }
        }
        ChromeEvent.ClearSelection,
        ChromeEvent.ChapterChanged -> when (this) {
            is TextSelection -> Immersive
            else -> this
        }
        ChromeEvent.HandleBack -> when (this) {
            is Immersive, is TextSelection -> Immersive
            is Controls -> if (isMoreActionsExpanded) Controls(isMoreActionsExpanded = false) else Immersive
            is Modal -> Immersive
        }
    }
}

sealed interface ChromeEvent {
    data object ToggleControls : ChromeEvent
    data object DismissControls : ChromeEvent
    data object ToggleMoreActions : ChromeEvent
    data class OpenNavigation(val tab: ReaderNavigationTab) : ChromeEvent
    data object OpenSettings : ChromeEvent
    data class OpenGallery(val preview: ReaderImagePreview) : ChromeEvent
    data object DismissModal : ChromeEvent
    data class SelectionChanged(val event: ReaderOutboundEvent.TextSelectionChanged) : ChromeEvent
    data object ClearSelection : ChromeEvent
    data object ChapterChanged : ChromeEvent
    data object HandleBack : ChromeEvent
}

internal sealed interface ReaderSystemBarPolicy {
    data object Restored : ReaderSystemBarPolicy

    data class ImmersiveSynced(
        val barsVisible: Boolean,
        val lightSystemIcons: Boolean,
    ) : ReaderSystemBarPolicy
}

internal data class ReaderSystemBarsState(
    val isParentTransitioning: Boolean = false,
    val isTransitionTargetVisible: Boolean = true,
    val isControlsVisible: Boolean = false,
    val isDarkReadingTheme: Boolean = false,
    val isCoverChapter: Boolean = false,
    val isResumed: Boolean = true,
    val hasWindowFocus: Boolean = true,
    val syncGeneration: Long = 0L,
) {
    val policy: ReaderSystemBarPolicy
        get() = resolveReaderSystemBarPolicy(this)

    // 仅在处于沉浸同步策略时暴露脉冲计数，防止挂起于上层常规页期间被后台恢复事件覆盖外观
    val effectiveSyncGeneration: Long
        get() = if (policy is ReaderSystemBarPolicy.ImmersiveSynced) syncGeneration else 0L

    fun onLifecycleResumed(): ReaderSystemBarsState =
        copy(isResumed = true, syncGeneration = syncGeneration + 1L)

    fun onLifecyclePaused(): ReaderSystemBarsState =
        copy(isResumed = false)

    fun onWindowFocusChanged(hasFocus: Boolean): ReaderSystemBarsState =
        if (hasFocus) {
            copy(hasWindowFocus = true, syncGeneration = syncGeneration + 1L)
        } else {
            copy(hasWindowFocus = false)
        }
}

internal fun resolveReaderSystemBarPolicy(
    state: ReaderSystemBarsState,
): ReaderSystemBarPolicy {
    if (state.isParentTransitioning || !state.isTransitionTargetVisible) {
        return ReaderSystemBarPolicy.Restored
    }
    return ReaderSystemBarPolicy.ImmersiveSynced(
        barsVisible = state.isControlsVisible,
        lightSystemIcons = state.isCoverChapter || state.isDarkReadingTheme,
    )
}

private class SystemBarSyncTracker {
    var lastApplied: Pair<ReaderSystemBarPolicy, Long>? = null
}

private fun applySystemBarPolicy(
    insetsController: WindowInsetsControllerCompat?,
    view: View?,
    policy: ReaderSystemBarPolicy,
    prevLightStatusBars: Boolean,
    prevLightNavBars: Boolean,
) {
    insetsController ?: return
    when (policy) {
        ReaderSystemBarPolicy.Restored -> {
            insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            insetsController.show(WindowInsetsCompat.Type.systemBars())
            insetsController.isAppearanceLightStatusBars = prevLightStatusBars
            insetsController.isAppearanceLightNavigationBars = prevLightNavBars
            view?.requestApplyInsets()
        }
        is ReaderSystemBarPolicy.ImmersiveSynced -> {
            insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            if (policy.barsVisible) {
                insetsController.show(WindowInsetsCompat.Type.systemBars())
            } else {
                insetsController.hide(WindowInsetsCompat.Type.systemBars())
            }
            // WindowInsetsControllerCompat 使用反向语义：isAppearanceLight* = true 表示浅色背景上的深色图标
            val appearanceLightBars = !policy.lightSystemIcons
            insetsController.isAppearanceLightStatusBars = appearanceLightBars
            insetsController.isAppearanceLightNavigationBars = appearanceLightBars
        }
    }
}

// 文本选区依赖 WebView 瞬态 DOM，进程/配置重建后固定回落为 Immersive，避免孤立浮条残留
private val ReaderChromeModeSaver: Saver<ReaderChromeMode, Any> = listSaver(
    save = { mode ->
        when (mode) {
            is ReaderChromeMode.Immersive,
            is ReaderChromeMode.TextSelection -> listOf("immersive")
            is ReaderChromeMode.Controls -> listOf("controls", mode.isMoreActionsExpanded)
            is ReaderChromeMode.Modal.Navigation -> listOf("navigation", mode.tab.name)
            is ReaderChromeMode.Modal.Settings -> listOf("settings")
            is ReaderChromeMode.Modal.Gallery -> listOf(
                "gallery",
                mode.preview.url,
                mode.preview.alt != null,
                mode.preview.alt.orEmpty(),
                mode.preview.width,
                mode.preview.height
            )
        }
    },
    restore = { saved ->
        when (saved.firstOrNull() as? String) {
            "controls" -> ReaderChromeMode.Controls(
                isMoreActionsExpanded = saved.getOrNull(1) as? Boolean ?: false
            )
            "navigation" -> {
                val tabName = saved.getOrNull(1) as? String
                val tab = ReaderNavigationTab.entries.firstOrNull { it.name == tabName }
                if (tab != null) ReaderChromeMode.Modal.Navigation(tab) else ReaderChromeMode.Immersive
            }
            "settings" -> ReaderChromeMode.Modal.Settings
            "gallery" -> {
                val url = saved.getOrNull(1) as? String
                if (url != null) {
                    val hasAlt = saved.getOrNull(2) as? Boolean ?: false
                    val alt = if (hasAlt) saved.getOrNull(3) as? String else null
                    val width = saved.getOrNull(4) as? Int ?: 0
                    val height = saved.getOrNull(5) as? Int ?: 0
                    ReaderChromeMode.Modal.Gallery(
                        ReaderImagePreview(url = url, alt = alt, width = width, height = height)
                    )
                } else {
                    ReaderChromeMode.Immersive
                }
            }
            else -> ReaderChromeMode.Immersive
        }
    }
)

/**
 * 阅读器主屏全屏宿主容器。
 *
 * 统筹原生 Compose 交互悬浮镀铬件（[FloatingReaderTopBar]、[FloatingReaderDock]）、
 * 格式自适应排版画布（[ReaderCanvas]）、全屏插图大图查看器（[ReaderImageViewer]）、
 * 状态栏渲染覆盖层（[ReaderStatusBarOverlay]）、以及二级抽屉与设置面板（[ReaderNavigationSheet]、[ReaderSettingsSheet]）。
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

    var chromeMode by rememberSaveable(stateSaver = ReaderChromeModeSaver) {
        mutableStateOf<ReaderChromeMode>(ReaderChromeMode.Immersive)
    }
    var engineController by remember { mutableStateOf<EpubEngineController?>(null) }
    var canvasRootOffset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }

    val isControlsVisible = chromeMode is ReaderChromeMode.Controls
    val isMoreActionsExpanded = (chromeMode as? ReaderChromeMode.Controls)?.isMoreActionsExpanded == true
    val isNavigationModalOpen = chromeMode is ReaderChromeMode.Modal.Navigation
    val isSettingsModalOpen = chromeMode is ReaderChromeMode.Modal.Settings
    val isGalleryModalOpen = chromeMode is ReaderChromeMode.Modal.Gallery
    val isChromeBlockingReading = isControlsVisible || chromeMode is ReaderChromeMode.Modal
    val isContentReady = uiState.contentState is BookContentState.Ready
    val isTerminalFailure = uiState.contentState is BookContentState.Empty || uiState.contentState is BookContentState.Error

    LaunchedEffect(isTerminalFailure) {
        if (isTerminalFailure && chromeMode !is ReaderChromeMode.Immersive) {
            chromeMode = ReaderChromeMode.Immersive
        }
    }

    // 阶梯式生命周期调度：首帧让出给导航容器几何形变与共享元素入场，正文画布在次帧挂载；
    // 顶层悬浮控制坞待共享元素转场完全收敛（Visible 且非 ParentTransitioning）后才闲时预热，
    // 杜绝早熟唤醒打断共享元素转场动画。
    var isCanvasWarmupAllowed by remember { mutableStateOf(false) }
    var isControlsPrewarmed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        isCanvasWarmupAllowed = true
    }

    LaunchedEffect(animatedVisibilityScope?.transition?.currentState, isParentTransitioning) {
        val isTransitionSettled = if (animatedVisibilityScope != null) {
            animatedVisibilityScope.transition.currentState == EnterExitState.Visible && !isParentTransitioning
        } else {
            !isParentTransitioning
        }
        if (isTransitionSettled && !isControlsPrewarmed) {
            withFrameNanos { }
            isControlsPrewarmed = true
        }
    }

    val isActionsReady = (isControlsVisible || isControlsPrewarmed) && isContentReady
    val dockActions = remember(
        isActionsReady,
        isNavigationModalOpen,
        isGalleryModalOpen,
        isSettingsModalOpen,
        settings.autoTurnEnabled,
        settings.dockActionOrder,
        settings.themeMode,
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
            val settingsDesc = context.getString(R.string.reader_settings)
            val themeModeIcon = when (settings.themeMode) {
                DarkModePreference.System -> Icons.Default.BrightnessAuto
                DarkModePreference.Light -> Icons.Default.LightMode
                DarkModePreference.Dark -> Icons.Default.DarkMode
            }
            val themeModeLabel = context.getString(settings.themeMode.labelRes)
            val themeModeDesc = context.getString(
                R.string.appearance_theme_mode_toggle,
                themeModeLabel
            )

            val builders: Map<ReaderDockAction, DockActionItem> = mapOf(
                ReaderDockAction.Toc to DockActionItem.SheetLauncher(
                    action = ReaderDockAction.Toc,
                    icon = Icons.AutoMirrored.Filled.Toc,
                    contentDescription = tocDesc,
                    isSheetOpen = isNavigationModalOpen,
                    onClick = {
                        chromeMode = chromeMode.reduce(ChromeEvent.OpenNavigation(ReaderNavigationTab.Toc))
                    }
                ),
                ReaderDockAction.Gallery to DockActionItem.SheetLauncher(
                    action = ReaderDockAction.Gallery,
                    icon = Icons.Default.PhotoLibrary,
                    contentDescription = galleryDesc,
                    isSheetOpen = isGalleryModalOpen,
                    onClick = {
                        val firstIllust = uiState.illustrations.firstOrNull()
                        if (firstIllust != null) {
                            chromeMode = chromeMode.reduce(
                                ChromeEvent.OpenGallery(
                                    ReaderImagePreview(
                                        url = firstIllust.path,
                                        alt = firstIllust.alt,
                                        width = firstIllust.width,
                                        height = firstIllust.height
                                    )
                                )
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
                ReaderDockAction.Settings to DockActionItem.SheetLauncher(
                    action = ReaderDockAction.Settings,
                    icon = Icons.Default.Tune,
                    contentDescription = settingsDesc,
                    isSheetOpen = isSettingsModalOpen,
                    onClick = {
                        chromeMode = chromeMode.reduce(ChromeEvent.OpenSettings)
                    }
                ),
                ReaderDockAction.ThemeMode to DockActionItem.CycleShortcut(
                    action = ReaderDockAction.ThemeMode,
                    icon = themeModeIcon,
                    contentDescription = themeModeDesc,
                    label = themeModeLabel,
                    isHighlighted = settings.themeMode != DarkModePreference.System,
                    onCycle = { viewModel.cycleThemeMode() }
                )
            )
            settings.dockActionOrder.mapNotNull { builders[it] }
        }
    }

    // 屏幕常亮与阅读会话生命周期控制
    val currentView = LocalView.current
    val window = remember(currentView) { currentView.context.findActivity()?.window }
    val insetsController = remember(window, currentView) {
        window?.let { WindowCompat.getInsetsController(it, currentView) }
    }

    DisposableEffect(settings.keepScreenOn) {
        currentView.keepScreenOn = settings.keepScreenOn
        onDispose {
            currentView.keepScreenOn = false
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val latestIsParentTransitioning by rememberUpdatedState(isParentTransitioning)

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    if (!latestIsParentTransitioning) {
                        viewModel.resumeReadingSession()
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    viewModel.pauseReadingSession()
                    viewModel.flushProgress()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (!latestIsParentTransitioning) {
            viewModel.resumeReadingSession()
        }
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
        }
    }

    val currentOnBack by rememberUpdatedState(onBack)
    val handleBack: () -> Unit = remember {
        { currentOnBack() }
    }

    var controlsBackProgress by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler(
        enabled = chromeMode !is ReaderChromeMode.Immersive && !isParentTransitioning
    ) { progress ->
        try {
            progress.collect { backEvent ->
                if (chromeMode is ReaderChromeMode.Controls) {
                    controlsBackProgress = backEvent.progress
                }
            }
            val shouldClearSelection = chromeMode is ReaderChromeMode.TextSelection
            chromeMode = chromeMode.reduce(ChromeEvent.HandleBack)
            if (shouldClearSelection) {
                engineController?.clearSelection()
            }
        } finally {
            controlsBackProgress = 0f
        }
    }

    ReadingThemeProvider(settings = settings) {
        val readingColors = LocalReadingColors.current

        val isCoverChapter = when (uiState.contentState) {
            is BookContentState.Empty, is BookContentState.Error -> false
            is BookContentState.Loading -> if (uiState.book != null && uiState.chapters.isNotEmpty()) {
                uiState.isCurrentChapterCover
            } else {
                isOpeningAsCover
            }
            is BookContentState.Ready -> uiState.isCurrentChapterCover
        }

        LaunchedEffect(isCoverChapter) {
            onCoverChapterChanged(isCoverChapter)
        }

        val prevLightStatusBars = remember(insetsController) {
            insetsController?.isAppearanceLightStatusBars ?: true
        }
        val prevLightNavBars = remember(insetsController) {
            insetsController?.isAppearanceLightNavigationBars ?: true
        }

        var windowSyncState by remember(lifecycleOwner, currentView) {
            mutableStateOf(
                ReaderSystemBarsState(
                    isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED),
                    hasWindowFocus = currentView.hasWindowFocus(),
                )
            )
        }

        val isTransitionTargetVisible = animatedVisibilityScope?.transition?.targetState?.let {
            it == EnterExitState.Visible
        } ?: true

        val systemBarsState = remember(
            isParentTransitioning,
            isTransitionTargetVisible,
            isControlsVisible,
            readingColors.isDark,
            isCoverChapter,
            windowSyncState
        ) {
            windowSyncState.copy(
                isParentTransitioning = isParentTransitioning,
                isTransitionTargetVisible = isTransitionTargetVisible,
                isControlsVisible = isControlsVisible,
                isDarkReadingTheme = readingColors.isDark,
                isCoverChapter = isCoverChapter,
            )
        }
        val systemBarPolicy = systemBarsState.policy
        val effectiveSyncGeneration = systemBarsState.effectiveSyncGeneration

        val latestSystemBarPolicy by rememberUpdatedState(systemBarPolicy)
        val latestEffectiveSyncGeneration by rememberUpdatedState(effectiveSyncGeneration)
        val syncTracker = remember(insetsController, currentView) { SystemBarSyncTracker() }

        // 进场同步对齐、生命周期/焦点监听与退场恢复
        DisposableEffect(lifecycleOwner, currentView, insetsController, prevLightStatusBars, prevLightNavBars) {
            if (latestSystemBarPolicy is ReaderSystemBarPolicy.ImmersiveSynced) {
                applySystemBarPolicy(
                    insetsController = insetsController,
                    view = currentView,
                    policy = latestSystemBarPolicy,
                    prevLightStatusBars = prevLightStatusBars,
                    prevLightNavBars = prevLightNavBars,
                )
                syncTracker.lastApplied = latestSystemBarPolicy to latestEffectiveSyncGeneration
            }

            var isObserverActive = false
            val observer = LifecycleEventObserver { _, event ->
                if (!isObserverActive) return@LifecycleEventObserver
                when (event) {
                    Lifecycle.Event.ON_RESUME -> windowSyncState = windowSyncState.onLifecycleResumed()
                    Lifecycle.Event.ON_PAUSE -> windowSyncState = windowSyncState.onLifecyclePaused()
                    else -> Unit
                }
            }
            val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
                windowSyncState = windowSyncState.onWindowFocusChanged(hasFocus)
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            isObserverActive = true
            currentView.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)

            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                currentView.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener)
                syncTracker.lastApplied = null
                applySystemBarPolicy(
                    insetsController = insetsController,
                    view = currentView,
                    policy = ReaderSystemBarPolicy.Restored,
                    prevLightStatusBars = prevLightStatusBars,
                    prevLightNavBars = prevLightNavBars,
                )
            }
        }

        // 单一响应式同步 Effect：同步应用系统栏策略，杜绝物理时钟延迟
        LaunchedEffect(insetsController, systemBarPolicy, effectiveSyncGeneration, prevLightStatusBars, prevLightNavBars) {
            val targetSyncState = systemBarPolicy to effectiveSyncGeneration
            if (syncTracker.lastApplied == targetSyncState) return@LaunchedEffect
            if (systemBarPolicy is ReaderSystemBarPolicy.Restored && syncTracker.lastApplied == null) {
                return@LaunchedEffect
            }
            applySystemBarPolicy(
                insetsController = insetsController,
                view = currentView,
                policy = systemBarPolicy,
                prevLightStatusBars = prevLightStatusBars,
                prevLightNavBars = prevLightNavBars,
            )
            syncTracker.lastApplied = targetSyncState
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
            targetValue = if (uiState.contentState !is BookContentState.Loading || isCoverChapter) 1f else 0f,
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
                if (isTerminalFailure) {
                    ReaderContentFallbackView(
                        contentState = uiState.contentState,
                        onBack = handleBack
                    )
                } else if (isCanvasWarmupAllowed) {
                    val canvasState = remember(
                        uiState.book?.id,
                        uiState.currentChapterIndex,
                        uiState.seekRequestId,
                        uiState.initialCharOffset,
                        uiState.initialChapterProgress,
                        uiState.targetImagePath,
                        uiState.contentState,
                        uiState.isSkeuomorphicCover,
                        settings,
                        isChromeBlockingReading,
                        isCoverChapter
                    ) {
                        ReaderCanvasState(
                            uiState = uiState,
                            settings = settings,
                            showControls = isChromeBlockingReading,
                            onResolveCoverBitmap = { reqWidth, reqHeight ->
                                viewModel.loadCoverBitmap(reqWidth, reqHeight)
                            },
                            onToggleControls = {
                                if (uiState.contentState is BookContentState.Ready) {
                                    if (chromeMode is ReaderChromeMode.TextSelection) {
                                        engineController?.clearSelection()
                                    }
                                    chromeMode = chromeMode.reduce(ChromeEvent.ToggleControls)
                                }
                            },
                            onDoubleTap = {
                                if (uiState.contentState is BookContentState.Ready) {
                                    if (settings.hapticFeedback) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                    viewModel.handleDoubleTap()
                                }
                            },
                            onImageLongPress = { url, alt, width, height ->
                                if (uiState.contentState is BookContentState.Ready) {
                                    if (chromeMode is ReaderChromeMode.TextSelection) {
                                        engineController?.clearSelection()
                                    }
                                    chromeMode = chromeMode.reduce(
                                        ChromeEvent.OpenGallery(
                                            ReaderImagePreview(
                                                url = url,
                                                alt = alt,
                                                width = width,
                                                height = height
                                            )
                                        )
                                    )
                                }
                            },
                            onPrevChapter = {
                                if (uiState.contentState is BookContentState.Ready && uiState.currentChapterIndex > 0) {
                                    chromeMode = chromeMode.reduce(ChromeEvent.ChapterChanged)
                                    viewModel.switchChapterToLastPage(uiState.currentChapterIndex - 1)
                                }
                            },
                            onNextChapter = {
                                if (uiState.contentState is BookContentState.Ready && uiState.currentChapterIndex < uiState.chapters.size - 1) {
                                    chromeMode = chromeMode.reduce(ChromeEvent.ChapterChanged)
                                    viewModel.switchChapter(uiState.currentChapterIndex + 1, isJump = false)
                                }
                            },
                            onSelectChapter = { newIndex ->
                                if (uiState.contentState is BookContentState.Ready && newIndex in uiState.chapters.indices) {
                                    chromeMode = chromeMode.reduce(ChromeEvent.ChapterChanged)
                                    viewModel.switchChapter(newIndex)
                                }
                            },
                            onProgressUpdate = { chapterIndex, offset, chapterProgress, currentPage, totalPages, epoch ->
                                viewModel.updateProgress(chapterIndex, offset, chapterProgress, currentPage, totalPages, epoch = epoch)
                            },
                            onNavigationAck = { requestId, chapterIndex, success, error ->
                                if (!success) {
                                    chromeMode = chromeMode.reduce(ChromeEvent.ChapterChanged)
                                }
                                viewModel.onNavigationAck(requestId, chapterIndex, success, error)
                            },
                            onResolveCurrentProgress = {
                                viewModel.uiState.value.currentCharOffset to viewModel.uiState.value.currentChapterProgress
                            },
                            onChaptersHarvested = viewModel::onChaptersHarvested,
                            onTextSelectionChanged = { event ->
                                if (event.active && isCoverChapter) {
                                    engineController?.clearSelection()
                                } else {
                                    chromeMode = chromeMode.reduce(ChromeEvent.SelectionChanged(event))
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
                            visible = !isControlsVisible && isContentReady && !isCoverChapter,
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
                visible = isControlsVisible && isContentReady,
                enter = fadeIn(animationSpec = tween(durationMillis = 150)),
                exit = fadeOut(animationSpec = tween(durationMillis = 200))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(isControlsVisible) {
                            if (!isControlsVisible) return@pointerInput
                            detectTapGestures(
                                onTap = {
                                    chromeMode = chromeMode.reduce(ChromeEvent.HandleBack)
                                }
                            )
                        }
                )
            }

            // 顶部悬浮栏与底部工具坞：闲时二次预热就绪或用户唤起菜单时才挂载，彻底卸下转场期的主线程装配开销
            if (isActionsReady) {
                FloatingReaderTopBar(
                    visible = isControlsVisible,
                    title = uiState.book?.title ?: "",
                    onBack = handleBack,
                    onOpenDetail = uiState.book?.let { b ->
                        {
                            chromeMode = chromeMode.reduce(ChromeEvent.DismissControls)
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
                    visible = isControlsVisible,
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
                    isMoreActionsOpen = isMoreActionsExpanded,
                    onToggleMoreActions = {
                        chromeMode = chromeMode.reduce(ChromeEvent.ToggleMoreActions)
                    },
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
            if (isContentReady && chromeMode is ReaderChromeMode.Modal.Settings) {
                ReaderSettingsSheet(
                    onDismiss = { chromeMode = chromeMode.reduce(ChromeEvent.DismissModal) },
                    onNavigateToCustomCss = {
                        chromeMode = chromeMode.reduce(ChromeEvent.DismissModal)
                        onNavigateToCustomCss()
                    },
                    onNavigateToFontSettings = {
                        chromeMode = chromeMode.reduce(ChromeEvent.DismissModal)
                        onNavigateToFontSettings()
                    }
                )
            }

            // 全书导航抽屉（目录与书签统一双大标题排版式切换）
            val navMode = chromeMode as? ReaderChromeMode.Modal.Navigation
            if (isContentReady && navMode != null) {
                ReaderNavigationSheet(
                    initialTab = navMode.tab,
                    tocTree = uiState.tocTree,
                    currentChapterIndex = uiState.currentChapterIndex,
                    bookmarks = bookmarks,
                    chapterByteOffsets = uiState.chapterByteOffsets,
                    totalBytes = uiState.totalBytes,
                    onSelectChapter = { index ->
                        viewModel.switchChapter(index)
                    },
                    onSelectBookmark = { bookmark ->
                        viewModel.jumpToBookmark(bookmark)
                    },
                    onDeleteBookmark = { bookmarkId ->
                        viewModel.deleteBookmark(bookmarkId)
                    },
                    onDismiss = { chromeMode = chromeMode.reduce(ChromeEvent.DismissModal) }
                )
            }

            // 全屏插图查看器
            val galleryMode = chromeMode as? ReaderChromeMode.Modal.Gallery
            if (isContentReady) {
                ReaderImageViewer(
                    preview = galleryMode?.preview,
                    bookId = uiState.book?.id ?: 0L,
                    illustrations = uiState.illustrations,
                    currentChapterIndex = uiState.currentChapterIndex,
                    currentChapterTitle = statusBarMetrics.chapterTitle,
                    onLoadImageBytes = viewModel::resolveImageBytes,
                    onJumpToLocation = { chapterIndex, blockIndex, imagePath ->
                        chromeMode = chromeMode.reduce(ChromeEvent.DismissModal)
                        viewModel.switchChapter(
                            chapterIndex = chapterIndex,
                            targetCharOffset = blockIndex,
                            targetImagePath = imagePath
                        )
                    },
                    onDismiss = { chromeMode = chromeMode.reduce(ChromeEvent.DismissModal) }
                )
            }

            // 文本选区悬浮操作胶囊工具栏
            val currentSelection = (chromeMode as? ReaderChromeMode.TextSelection)?.event
            val rawSelectionRect = currentSelection?.rect
            if (isContentReady &&
                currentSelection != null &&
                currentSelection.active &&
                rawSelectionRect != null &&
                !currentSelection.isScrolling &&
                !isCoverChapter
            ) {
                var measuredToolbarSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }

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
                val toolbarWidthPx = if (measuredToolbarSize.width > 0) {
                    measuredToolbarSize.width.toFloat()
                } else {
                    with(density) { 180.dp.toPx() }
                }
                val toolbarHeightPx = if (measuredToolbarSize.height > 0) {
                    measuredToolbarSize.height.toFloat()
                } else {
                    with(density) { 44.dp.toPx() }
                }

                val toolbarPos = remember(absoluteRect, toolbarWidthPx, toolbarHeightPx, screenWidthPx, screenHeightPx, topInset, bottomInset) {
                    SelectionAnchorMath.calculatePosition(
                        selectionRect = absoluteRect,
                        toolbarWidthPx = toolbarWidthPx,
                        toolbarHeightPx = toolbarHeightPx,
                        viewportWidthPx = screenWidthPx,
                        viewportHeightPx = screenHeightPx,
                        topSafeInsetPx = topInset,
                        bottomSafeInsetPx = bottomInset
                    )
                }

                FloatingSelectionToolbar(
                    visible = true,
                    position = toolbarPos,
                    onCopy = {
                        val text = currentSelection.selectedText.orEmpty()
                        clipboardManager.setText(AnnotatedString(text))
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        Toast.makeText(context, context.getString(R.string.reader_selection_copied_toast), Toast.LENGTH_SHORT).show()
                        chromeMode = chromeMode.reduce(ChromeEvent.ClearSelection)
                        engineController?.clearSelection()
                    },
                    onSearch = {
                        chromeMode = chromeMode.reduce(ChromeEvent.ClearSelection)
                        engineController?.clearSelection()
                    },
                    onShare = {
                        val text = currentSelection.selectedText.orEmpty()
                        ProcessTextHelper.executeShare(context, text)
                        chromeMode = chromeMode.reduce(ChromeEvent.ClearSelection)
                        engineController?.clearSelection()
                    },
                    onWebSearch = {
                        val text = currentSelection.selectedText.orEmpty()
                        ProcessTextHelper.executeWebSearch(context, text)
                        chromeMode = chromeMode.reduce(ChromeEvent.ClearSelection)
                        engineController?.clearSelection()
                    },
                    onProcessTextAction = { action ->
                        val text = currentSelection.selectedText.orEmpty()
                        ProcessTextHelper.executeProcessText(context, text, action.component)
                        chromeMode = chromeMode.reduce(ChromeEvent.ClearSelection)
                        engineController?.clearSelection()
                    },
                    onSizeMeasured = { measuredToolbarSize = it }
                )
            }
        }
    }
}

@Composable
private fun ReaderContentFallbackView(
    contentState: BookContentState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isEmpty = contentState is BookContentState.Empty
    val icon = if (isEmpty) Icons.Outlined.Info else Icons.Outlined.ErrorOutline
    val titleRes = when (contentState) {
        is BookContentState.Empty -> R.string.reader_empty_book
        is BookContentState.Error -> when (contentState.reason) {
            BookContentErrorReason.NotFound -> R.string.reader_book_not_found
            is BookContentErrorReason.LoadFailed -> R.string.reader_book_load_failed
        }
        BookContentState.Loading, BookContentState.Ready -> return
    }
    val detailMessage = ((contentState as? BookContentState.Error)?.reason as? BookContentErrorReason.LoadFailed)
        ?.message
        ?.takeIf { it.isNotBlank() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 2.dp,
            modifier = Modifier.widthIn(max = 360.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isEmpty) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                    modifier = Modifier.size(36.dp)
                )
                Text(
                    text = stringResource(titleRes),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
                if (detailMessage != null) {
                    Text(
                        text = detailMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Button(onClick = onBack) {
                    Text(text = stringResource(R.string.reader_back))
                }
            }
        }
    }
}


