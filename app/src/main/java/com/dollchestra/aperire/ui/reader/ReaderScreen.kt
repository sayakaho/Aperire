package com.dollchestra.aperire.ui.reader

import android.content.pm.ActivityInfo
import android.view.View
import android.view.ViewTreeObserver
import android.widget.Toast
import com.dollchestra.aperire.domain.reader.ScreenOrientation
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.rememberNavigationEventState
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.ScopedNavigationBackHandler
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.matchesOffset
import com.dollchestra.aperire.domain.reader.BookSearchState
import com.dollchestra.aperire.domain.reader.ChapterSeekMode
import com.dollchestra.aperire.domain.reader.JumpTrailDisplayMode
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.reader.ReaderDockAction
import com.dollchestra.aperire.domain.reader.ReaderOutboundEvent
import com.dollchestra.aperire.domain.reader.ReaderStatusBarMath
import com.dollchestra.aperire.domain.reader.ReadingJumpHistory
import com.dollchestra.aperire.domain.reader.ReadingTimerSnapshot
import com.dollchestra.aperire.domain.reader.SelectionAnchorMath
import com.dollchestra.aperire.domain.reader.SideEdgeComponent
import com.dollchestra.aperire.domain.reader.SideEdgeSlot
import com.dollchestra.aperire.domain.reader.StatusBarComponent
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.navigation.findActivity
import com.dollchestra.aperire.ui.reader.chrome.DockActionItem
import com.dollchestra.aperire.ui.reader.chrome.ProcessTextHelper
import com.dollchestra.aperire.ui.reader.chrome.ReaderAutoTurnPanel
import com.dollchestra.aperire.ui.reader.chrome.ReaderBrightnessPanel
import com.dollchestra.aperire.ui.reader.chrome.ReaderDock
import com.dollchestra.aperire.ui.reader.chrome.ReaderDockPanel
import com.dollchestra.aperire.ui.components.book.BOOK_COVER_VIRTUAL_URL
import com.dollchestra.aperire.ui.components.book.BookImageAnchor
import com.dollchestra.aperire.ui.components.book.BookImagePreview
import com.dollchestra.aperire.ui.components.book.BookImageViewer
import com.dollchestra.aperire.ui.reader.chrome.ReaderNavigationSheet
import com.dollchestra.aperire.ui.reader.chrome.ReaderNavigationTab
import com.dollchestra.aperire.ui.reader.chrome.ReaderSearchPanel
import com.dollchestra.aperire.ui.reader.chrome.ReaderSelectionToolbar
import com.dollchestra.aperire.ui.reader.chrome.ReaderSideEdgeRails
import com.dollchestra.aperire.ui.reader.chrome.ReaderStatusBarMetrics
import com.dollchestra.aperire.ui.reader.chrome.ReaderStatusBarOverlay
import com.dollchestra.aperire.ui.reader.chrome.ReaderTopBar
import com.dollchestra.aperire.ui.reader.chrome.ReaderJumpTrailOverlay
import com.dollchestra.aperire.ui.reader.chrome.ReaderTtsMiniBar
import kotlinx.coroutines.delay
import kotlin.math.abs
import com.dollchestra.aperire.ui.reader.chrome.ReaderTtsPanel
import com.dollchestra.aperire.ui.reader.engine.ReaderCanvas
import com.dollchestra.aperire.ui.reader.engine.ReaderCanvasState
import com.dollchestra.aperire.ui.reader.engine.ReaderEngineHandle
import com.dollchestra.aperire.ui.reader.settings.ReaderSettingsSheet
import com.dollchestra.aperire.ui.reader.settings.rememberReaderSettingsSheetState

private val SCROLL_EDGE_FADE_SIZE = 28.dp
private val TOP_BAR_PARALLAX_OFFSET = 36.dp
private val DOCK_PARALLAX_OFFSET = 56.dp
private val DEFAULT_SELECTION_TOOLBAR_WIDTH = 180.dp
private val DEFAULT_SELECTION_TOOLBAR_HEIGHT = 44.dp
private const val CONTROLS_BACK_ALPHA_FACTOR = 0.85f
private const val CONTROLS_TOP_BACK_SCALE_FACTOR = 0.04f
private const val CONTROLS_BOTTOM_BACK_SCALE_FACTOR = 0.06f
private const val ONLINE_LOADING_DELAY_MS = 250L

// region 1. Entry & Orchestration
@Composable
fun ReaderScreen(
    viewModel: ReaderViewModel,
    initialChapterIndex: Int? = null,
    isOpeningAsCover: Boolean = false,
    onBack: () -> Unit,
    onNavigateToBookDetail: ((Long) -> Unit)? = null,
    onNavigateToDiscoverWorkDetail: ((extensionId: String, workId: String) -> Unit)? = null,
    onOpenExtensionLogin: ((extensionId: String) -> Unit)? = null,
    onActiveBookChange: (Long) -> Unit = {},
    onNavigateToCustomCss: () -> Unit = {},
    onNavigateToFontSettings: () -> Unit = {},
    coverBackdropAlphaProvider: () -> Float = { 1f },
    coverBlurAlphaProvider: () -> Float = { 1f },
    isCoverFlightActive: Boolean = false,
    isTransitionTargetVisible: Boolean = true,
    isParentTransitioning: Boolean = false,
    onCoverChapterChanged: (Boolean) -> Unit = {},
    appDarkTheme: Boolean? = null,
    onInitialContentReady: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsState()
    val adjacentBooksState by viewModel.adjacentBooksState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val bookmarks by viewModel.bookmarks.collectAsState()
    val searchState by viewModel.searchState.collectAsState()
    val ttsState by viewModel.ttsState.collectAsState()
    val screenScope = rememberCoroutineScope()
    val latestOnActiveBookChange by rememberUpdatedState(onActiveBookChange)
    LaunchedEffect(uiState.book?.id) {
        uiState.book?.id?.takeIf { it > 0L }?.let(latestOnActiveBookChange)
    }
    val isCurrentBookTtsActive = ttsState.isActive && ttsState.bookId == uiState.book?.id
    val activeTtsHighlight = remember(ttsState, uiState.book?.id) {
        ttsState.highlightTargetFor(uiState.book?.id)
    }

    val isCurrentBookmarked = remember(bookmarks, uiState.currentChapterIndex, uiState.currentCharOffset) {
        bookmarks.any { it.matchesOffset(uiState.currentChapterIndex, uiState.currentCharOffset) }
    }

    val context = LocalContext.current
    val resources = LocalResources.current
    val density = LocalDensity.current
    val clipboardManager = LocalClipboardManager.current
    val haptics = AperireHaptics.current

    var previewFollowSystemBrightness by remember(settings.followSystemBrightness) {
        mutableStateOf(settings.followSystemBrightness)
    }
    var previewCustomBrightness by remember(settings.customBrightness, settings.followSystemBrightness) {
        mutableFloatStateOf(
            if (settings.followSystemBrightness) {
                readSystemBrightnessFraction(context) ?: settings.customBrightness
            } else {
                settings.customBrightness
            }
        )
    }

    ReaderBrightnessEffect(
        followSystem = previewFollowSystemBrightness,
        brightness = previewCustomBrightness
    )

    var chromeMode by rememberSaveable(stateSaver = ReaderChromeModeSaver) {
        mutableStateOf<ReaderChromeMode>(ReaderChromeMode.Immersive)
    }
    var engineController by remember { mutableStateOf<ReaderEngineHandle?>(null) }
    var canvasBoundsInRoot by remember { mutableStateOf(Rect.Zero) }
    var activeGalleryAnchor by remember { mutableStateOf<BookImageAnchor?>(null) }

    val isControlsVisible = chromeMode is ReaderChromeMode.Controls
    val activeDockPanel = (chromeMode as? ReaderChromeMode.Controls)?.activePanel ?: ReaderDockPanel.Progress
    val isNavigationModalOpen = chromeMode is ReaderChromeMode.Modal.Navigation
    val isSettingsModalOpen = chromeMode is ReaderChromeMode.Modal.Settings
    val isGalleryModalOpen = chromeMode is ReaderChromeMode.Modal.Gallery
    val isSearchPanelOpen = activeDockPanel == ReaderDockPanel.ActionConfig(ReaderDockAction.Search)
    val isBrightnessPanelOpen = activeDockPanel == ReaderDockPanel.ActionConfig(ReaderDockAction.Brightness)
    val isAutoTurnPanelOpen = activeDockPanel == ReaderDockPanel.ActionConfig(ReaderDockAction.AutoTurn)
    val isReadAloudPanelOpen = activeDockPanel == ReaderDockPanel.ActionConfig(ReaderDockAction.ReadAloud)
    val isChromeBlockingReading = isControlsVisible || chromeMode is ReaderChromeMode.Modal
    val isContentReady = uiState.contentState is BookContentState.Ready
    val isTerminalFailure = uiState.contentState is BookContentState.Empty || uiState.contentState is BookContentState.Error

    LaunchedEffect(isCurrentBookTtsActive, ttsState.autoFollow, ttsState.chapterIndex, isContentReady) {
        if (isCurrentBookTtsActive && ttsState.autoFollow && isContentReady) {
            val targetChapter = ttsState.chapterIndex
            if (targetChapter in uiState.chapters.indices && targetChapter != uiState.currentChapterIndex) {
                viewModel.switchChapter(
                    chapterIndex = targetChapter,
                    targetCharOffset = ttsState.currentSegment?.blockIndex ?: 0,
                    isJump = false
                )
            }
        }
    }

    LaunchedEffect(isTerminalFailure) {
        if (isTerminalFailure && chromeMode !is ReaderChromeMode.Immersive) {
            chromeMode = ReaderChromeMode.Immersive
        }
    }

    var isControlsPrewarmed by remember { mutableStateOf(false) }

    LaunchedEffect(isParentTransitioning) {
        if (!isParentTransitioning && !isControlsPrewarmed) {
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
        isSearchPanelOpen,
        isBrightnessPanelOpen,
        isAutoTurnPanelOpen,
        isReadAloudPanelOpen,
        isCurrentBookTtsActive,
        settings.autoTurnEnabled,
        settings.dockActionOrder,
        settings.themeMode,
        settings.pageMode,
        settings.overrideBookFont,
        settings.overrideBookLayout,
        settings.keepScreenOn,
        settings.oneHandedMode,
        previewFollowSystemBrightness,
        isCurrentBookmarked,
        uiState.illustrations,
        uiState.canJumpBack,
        resources
    ) {
        if (!isActionsReady) {
            emptyList()
        } else {
            val tocDesc = resources.getString(R.string.reader_toc)
            val galleryDesc = resources.getString(R.string.reader_action_gallery)
            val autoTurnDesc = resources.getString(R.string.reader_action_auto_turn)
            val readAloudDesc = resources.getString(R.string.reader_action_read_aloud)
            val bookmarkDesc = resources.getString(R.string.reader_action_bookmark)
            val settingsDesc = resources.getString(R.string.reader_settings)
            val brightnessDesc = resources.getString(R.string.reader_action_brightness)
            val searchDesc = resources.getString(R.string.reader_action_search)
            val jumpBackDesc = resources.getString(R.string.reader_action_jump_back)
            val bookStyleDesc = resources.getString(R.string.reader_action_book_style)
            val keepScreenOnDesc = resources.getString(R.string.reader_action_keep_screen_on)
            val oneHandedModeDesc = resources.getString(R.string.reader_action_one_handed_mode)
            val isScrollPageMode = settings.pageMode == PageMode.Scroll
            val pageModeLabel = resources.getString(
                if (isScrollPageMode) {
                    R.string.reader_settings_page_mode_scroll
                } else {
                    R.string.reader_settings_page_mode_paged
                }
            )
            val isPublisherStyleActive = !settings.overrideBookFont && !settings.overrideBookLayout
            val themeModeIcon = when (settings.themeMode) {
                DarkModePreference.System -> AperireIcons.BrightnessAuto
                DarkModePreference.Light -> AperireIcons.LightMode
                DarkModePreference.Dark -> AperireIcons.DarkMode
            }
            val themeModeLabel = resources.getString(settings.themeMode.labelRes)
            val themeModeDesc = resources.getString(
                R.string.appearance_theme_mode_toggle,
                themeModeLabel
            )

            val builders: Map<ReaderDockAction, DockActionItem> = mapOf(
                ReaderDockAction.Toc to DockActionItem.SheetLauncher(
                    action = ReaderDockAction.Toc,
                    icon = AperireIcons.Toc,
                    contentDescription = tocDesc,
                    isSheetOpen = isNavigationModalOpen,
                    onClick = {
                        chromeMode = chromeMode.reduce(ChromeEvent.OpenNavigation(ReaderNavigationTab.Toc))
                    }
                ),
                ReaderDockAction.Gallery to DockActionItem.SheetLauncher(
                    action = ReaderDockAction.Gallery,
                    icon = AperireIcons.PhotoLibrary,
                    contentDescription = galleryDesc,
                    isSheetOpen = isGalleryModalOpen,
                    onClick = {
                        val firstIllust = uiState.illustrations.firstOrNull()
                        val openCover = uiState.isCurrentChapterCover ||
                            (firstIllust == null && uiState.book != null)
                        if (openCover) {
                            activeGalleryAnchor = null
                            chromeMode = chromeMode.reduce(
                                ChromeEvent.OpenGallery(
                                    BookImagePreview(
                                        url = BOOK_COVER_VIRTUAL_URL,
                                        alt = uiState.book?.title
                                    )
                                )
                            )
                        } else if (firstIllust != null) {
                            activeGalleryAnchor = null
                            chromeMode = chromeMode.reduce(
                                ChromeEvent.OpenGallery(
                                    BookImagePreview(
                                        url = firstIllust.path,
                                        alt = firstIllust.alt,
                                        width = firstIllust.width,
                                        height = firstIllust.height
                                    )
                                )
                            )
                        } else {
                            Toast.makeText(context, resources.getString(R.string.reader_no_illustrations), Toast.LENGTH_SHORT).show()
                        }
                    }
                ),
                ReaderDockAction.AutoTurn to DockActionItem.PanelLauncher(
                    action = ReaderDockAction.AutoTurn,
                    icon = if (settings.autoTurnEnabled) AperireIcons.Pause else AperireIcons.PlayArrow,
                    contentDescription = autoTurnDesc,
                    label = autoTurnDesc,
                    isPanelOpen = isAutoTurnPanelOpen,
                    isHighlighted = isAutoTurnPanelOpen || settings.autoTurnEnabled,
                    onOpenPanel = {
                        val nextPanel = if (isAutoTurnPanelOpen) {
                            ReaderDockPanel.Progress
                        } else {
                            ReaderDockPanel.ActionConfig(ReaderDockAction.AutoTurn)
                        }
                        chromeMode = chromeMode.reduce(ChromeEvent.SelectDockPanel(nextPanel))
                    }
                ),
                ReaderDockAction.ReadAloud to DockActionItem.PanelLauncher(
                    action = ReaderDockAction.ReadAloud,
                    icon = AperireIcons.Headphones,
                    contentDescription = readAloudDesc,
                    label = readAloudDesc,
                    isPanelOpen = isReadAloudPanelOpen,
                    isHighlighted = isReadAloudPanelOpen || isCurrentBookTtsActive,
                    onOpenPanel = {
                        val nextPanel = if (isReadAloudPanelOpen) {
                            ReaderDockPanel.Progress
                        } else {
                            ReaderDockPanel.ActionConfig(ReaderDockAction.ReadAloud)
                        }
                        chromeMode = chromeMode.reduce(ChromeEvent.SelectDockPanel(nextPanel))
                    }
                ),
                ReaderDockAction.Bookmark to DockActionItem.ToggleShortcut(
                    action = ReaderDockAction.Bookmark,
                    inactiveIcon = AperireIcons.BookmarkBorder,
                    activeIcon = AperireIcons.Bookmark,
                    contentDescription = bookmarkDesc,
                    isActive = isCurrentBookmarked,
                    onToggle = { viewModel.toggleBookmarkAtCurrentOffset() }
                ),
                ReaderDockAction.Settings to DockActionItem.SheetLauncher(
                    action = ReaderDockAction.Settings,
                    icon = AperireIcons.Tune,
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
                    onCycle = { viewModel.cycleThemeMode() }
                ),
                ReaderDockAction.Brightness to DockActionItem.PanelLauncher(
                    action = ReaderDockAction.Brightness,
                    icon = if (previewFollowSystemBrightness) AperireIcons.BrightnessAuto else AperireIcons.Brightness6,
                    contentDescription = brightnessDesc,
                    label = brightnessDesc,
                    isPanelOpen = isBrightnessPanelOpen,
                    onOpenPanel = {
                        val nextPanel = if (isBrightnessPanelOpen) {
                            ReaderDockPanel.Progress
                        } else {
                            if (previewFollowSystemBrightness) {
                                readSystemBrightnessFraction(context)?.let { previewCustomBrightness = it }
                            }
                            ReaderDockPanel.ActionConfig(ReaderDockAction.Brightness)
                        }
                        chromeMode = chromeMode.reduce(ChromeEvent.SelectDockPanel(nextPanel))
                    }
                ),
                ReaderDockAction.PageMode to DockActionItem.CycleShortcut(
                    action = ReaderDockAction.PageMode,
                    icon = if (isScrollPageMode) AperireIcons.SwipeVertical else AperireIcons.Swipe,
                    contentDescription = pageModeLabel,
                    label = pageModeLabel,
                    onCycle = { viewModel.togglePageMode() }
                ),
                ReaderDockAction.Search to DockActionItem.PanelLauncher(
                    action = ReaderDockAction.Search,
                    icon = AperireIcons.Search,
                    contentDescription = searchDesc,
                    label = searchDesc,
                    isPanelOpen = isSearchPanelOpen,
                    onOpenPanel = {
                        val nextPanel = if (isSearchPanelOpen) {
                            ReaderDockPanel.Progress
                        } else {
                            ReaderDockPanel.ActionConfig(ReaderDockAction.Search)
                        }
                        chromeMode = chromeMode.reduce(ChromeEvent.SelectDockPanel(nextPanel))
                    }
                ),
                ReaderDockAction.JumpBack to DockActionItem.SheetLauncher(
                    action = ReaderDockAction.JumpBack,
                    icon = AperireIcons.Undo,
                    contentDescription = jumpBackDesc,
                    enabled = uiState.canJumpBack,
                    dismissOnInvoke = false,
                    onClick = {
                        val restored = viewModel.jumpBack()
                        if (restored != null) {
                            val label = restored.chapterTitle.ifBlank {
                                resources.getString(R.string.reader_action_jump_back)
                            }
                            Toast.makeText(
                                context,
                                resources.getString(R.string.reader_jump_back_toast, label),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                ),
                ReaderDockAction.BookStyle to DockActionItem.ToggleShortcut(
                    action = ReaderDockAction.BookStyle,
                    inactiveIcon = AperireIcons.Style,
                    activeIcon = AperireIcons.Style,
                    contentDescription = bookStyleDesc,
                    label = bookStyleDesc,
                    isActive = isPublisherStyleActive,
                    onToggle = { viewModel.toggleBookStyle() }
                ),
                ReaderDockAction.KeepScreenOn to DockActionItem.ToggleShortcut(
                    action = ReaderDockAction.KeepScreenOn,
                    inactiveIcon = AperireIcons.Lightbulb,
                    activeIcon = AperireIcons.Lightbulb,
                    contentDescription = keepScreenOnDesc,
                    label = keepScreenOnDesc,
                    isActive = settings.keepScreenOn,
                    onToggle = { viewModel.toggleKeepScreenOn() }
                ),
                ReaderDockAction.OneHandedMode to DockActionItem.ToggleShortcut(
                    action = ReaderDockAction.OneHandedMode,
                    inactiveIcon = AperireIcons.TouchApp,
                    activeIcon = AperireIcons.TouchApp,
                    contentDescription = oneHandedModeDesc,
                    label = oneHandedModeDesc,
                    isActive = settings.oneHandedMode,
                    onToggle = { viewModel.toggleOneHandedMode() }
                )
            )
            settings.dockActionOrder.mapNotNull { builders[it] }
        }
    }

    val currentView = LocalView.current
    val activity = remember(currentView) { currentView.context.findActivity() }
    val window = remember(activity) { activity?.window }
    val insetsController = remember(window, currentView) {
        window?.let { WindowCompat.getInsetsController(it, currentView) }
    }

    LaunchedEffect(activity, settings.screenOrientation) {
        val host = activity ?: return@LaunchedEffect
        val targetOrientation = when (settings.screenOrientation) {
            ScreenOrientation.System -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            ScreenOrientation.Portrait -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            ScreenOrientation.Landscape -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        if (host.requestedOrientation != targetOrientation) {
            host.requestedOrientation = targetOrientation
        }
    }

    DisposableEffect(activity) {
        onDispose {
            // 配置变更触发 Activity 重建时不重置方向，避免锁定状态反复横跳
            val host = activity
            if (host != null && !host.isChangingConfigurations) {
                host.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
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
                        viewModel.pruneExpiredJumpHistory()
                        viewModel.onResumeAfterPotentialLogin()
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
            viewModel.pruneExpiredJumpHistory()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.pauseReadingSession()
        }
    }

    LaunchedEffect(isParentTransitioning) {
        if (isParentTransitioning) {
            viewModel.pauseReadingSession()
        } else {
            viewModel.resumeReadingSession()
            viewModel.pruneExpiredJumpHistory()
        }
    }

    val currentOnBack by rememberUpdatedState(onBack)
    val handleBack: () -> Unit = remember {
        { currentOnBack() }
    }

    var isJumpTrailMenuOpen by remember { mutableStateOf(false) }
    var isChapterEdgePeekActive by remember { mutableStateOf(false) }
    var isAutoHideRailVisible by remember { mutableStateOf(false) }
    var lastShownTrailTimestamp by remember { mutableLongStateOf(0L) }
    var autoHideAnchorChapter by remember { mutableIntStateOf(-1) }
    var autoHideAnchorPage by remember { mutableIntStateOf(-1) }
    val latestTrailTimestamp = uiState.jumpHistory.firstOrNull()?.lastVisitedAtMs ?: 0L

    LaunchedEffect(isJumpTrailMenuOpen) {
        viewModel.setJumpTrailMenuExpanded(isJumpTrailMenuOpen)
    }

    LaunchedEffect(latestTrailTimestamp) {
        if (latestTrailTimestamp == 0L) {
            isAutoHideRailVisible = false
            lastShownTrailTimestamp = 0L
            isJumpTrailMenuOpen = false
        }
    }

    val chromeBackState = rememberNavigationEventState(NavigationEventInfo.None)
    ScopedNavigationBackHandler(
        state = chromeBackState,
        isBackEnabled = chromeMode !is ReaderChromeMode.Immersive || isJumpTrailMenuOpen,
        onBackComplete = {
            if (isJumpTrailMenuOpen) {
                isJumpTrailMenuOpen = false
                return@ScopedNavigationBackHandler
            }
            val shouldClearSelection = chromeMode is ReaderChromeMode.TextSelection
            chromeMode = chromeMode.reduce(ChromeEvent.HandleBack)
            if (shouldClearSelection) {
                engineController?.clearSelection()
            }
        },
    )
    val controlsBackProgressProvider: () -> Float = {
        if (chromeMode is ReaderChromeMode.Controls) {
            (chromeBackState.transitionState as? NavigationEventTransitionState.InProgress)
                ?.latestEvent?.progress ?: 0f
        } else {
            0f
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

        val latestOnInitialContentReady by rememberUpdatedState(onInitialContentReady)
        LaunchedEffect(isTerminalFailure, isContentReady, isCoverChapter) {
            if (isTerminalFailure || (isContentReady && isCoverChapter)) {
                latestOnInitialContentReady()
            }
        }

        val prevLightStatusBars = remember(insetsController, appDarkTheme) {
            appDarkTheme?.let { !it } ?: (insetsController?.isAppearanceLightStatusBars ?: true)
        }
        val prevLightNavBars = remember(insetsController, appDarkTheme) {
            appDarkTheme?.let { !it } ?: (insetsController?.isAppearanceLightNavigationBars ?: true)
        }

        var windowSyncState by remember(lifecycleOwner, currentView) {
            mutableStateOf(
                ReaderSystemBarsState(
                    isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED),
                    hasWindowFocus = currentView.hasWindowFocus(),
                )
            )
        }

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

        val needsTimeRemaining = remember(settings) {
            settings.hasStatusBarComponent(StatusBarComponent.TimeRemaining)
        }
        val needsReadingTimer = remember(settings) {
            settings.hasStatusBarComponent(StatusBarComponent.ReadingTimer)
        }
        val readingWordsPerMinute = if (needsTimeRemaining) {
            viewModel.readingWordsPerMinute.collectAsState().value
        } else {
            ReaderStatusBarMath.DEFAULT_MIXED_WORDS_PER_MINUTE
        }
        val readingTimerSnapshot = if (needsReadingTimer) {
            viewModel.readingTimerSnapshot.collectAsState().value
        } else {
            ReadingTimerSnapshot()
        }

        val statusBarMetrics = remember(
            uiState.book?.title,
            uiState.book?.wordCount,
            uiState.chapters,
            uiState.chapterByteOffsets,
            uiState.currentChapterIndex,
            uiState.currentChapterProgress,
            uiState.currentPage,
            uiState.totalPages,
            uiState.currentProgressPercent,
            uiState.totalBytes,
            settings.standardPageCharCount,
            readingWordsPerMinute
        ) {
            ReaderStatusBarMetrics.from(
                uiState = uiState,
                standardPageCharCount = settings.standardPageCharCount,
                readingWordsPerMinute = readingWordsPerMinute
            )
        }

        val containerSize = LocalWindowInfo.current.containerSize
        val screenWidthPx = containerSize.width
        val screenHeightPx = containerSize.height

        Box(
            modifier = containerModifier
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = if (isCoverChapter) coverBackdropAlphaProvider().coerceIn(0f, 1f) else 1f
                    }
                    .background(animatedBgColor)
            )

            Box(
                modifier = Modifier.fillMaxSize()
            ) {
                if (isTerminalFailure) {
                    val errorExtId = uiState.onlineExtensionId
                    val loadFailedReason = (uiState.contentState as? BookContentState.Error)
                        ?.reason as? BookContentErrorReason.LoadFailed
                    val isAuthContentError = loadFailedReason?.onlineErrorKind == ReaderOnlineErrorKind.AUTH_REQUIRED
                    ReaderContentFallbackView(
                        contentState = uiState.contentState,
                        onBack = handleBack,
                        onRetry = if (uiState.isOnlineStreaming) viewModel::retryCurrentChapter else null,
                        onLogin = if (isAuthContentError && !errorExtId.isNullOrBlank() && onOpenExtensionLogin != null) {
                            { onOpenExtensionLogin(errorExtId) }
                        } else {
                            null
                        },
                    )
                } else {
                    val activeSearchHighlights = if (isSearchPanelOpen) searchState else BookSearchState()
                    val canvasState = remember(
                        uiState.book?.id,
                        uiState.book?.bookUuid,
                        uiState.isEphemeralOnline,
                        uiState.chapterLoadStatus,
                        uiState.currentChapterIndex,
                        uiState.seekRequestId,
                        uiState.initialCharOffset,
                        uiState.initialChapterProgress,
                        uiState.targetImagePath,
                        uiState.contentState,
                        uiState.isSkeuomorphicCover,
                        settings,
                        isChromeBlockingReading,
                        isCoverChapter,
                        activeSearchHighlights,
                        activeTtsHighlight,
                        ttsState.autoFollow,
                        isCurrentBookTtsActive,
                        ttsState.isPlaying,
                        adjacentBooksState.prevBook,
                        adjacentBooksState.nextBook
                    ) {
                        ReaderCanvasState(
                            uiState = uiState,
                            settings = settings,
                            showControls = isChromeBlockingReading,
                            searchState = activeSearchHighlights,
                            ttsHighlight = activeTtsHighlight,
                            ttsAutoFollow = ttsState.autoFollow,
                            isTtsPlaying = isCurrentBookTtsActive && ttsState.isPlaying,
                            onPeekCoverBitmaps = viewModel::peekCachedCoverBitmaps,
                            onResolveCoverBitmaps = viewModel::loadCoverBitmaps,
                            onToggleControls = {
                                if (uiState.contentState is BookContentState.Ready) {
                                    if (chromeMode is ReaderChromeMode.TextSelection) {
                                        engineController?.clearSelection()
                                    }
                                    chromeMode = chromeMode.reduce(ChromeEvent.ToggleControls)
                                }
                            },
                            onTapAction = { action ->
                                if (uiState.contentState is BookContentState.Ready) {
                                    if (settings.hapticFeedback) {
                                        haptics.click()
                                    }
                                    viewModel.handleTapAction(action)
                                }
                            },
                            onDoubleTap = {
                                if (uiState.contentState is BookContentState.Ready) {
                                    if (settings.hapticFeedback) {
                                        haptics.click()
                                    }
                                    viewModel.handleDoubleTap()
                                }
                            },
                            onCoverLongPress = { coverRectInRoot, coverBitmap ->
                                if (uiState.contentState is BookContentState.Ready) {
                                    activeGalleryAnchor = coverRectInRoot?.let {
                                        BookImageAnchor(
                                            rectInRoot = it,
                                            placeholder = coverBitmap
                                        )
                                    }
                                    chromeMode = chromeMode.reduce(
                                        ChromeEvent.OpenGallery(
                                            BookImagePreview(
                                                url = BOOK_COVER_VIRTUAL_URL,
                                                alt = uiState.book?.title
                                            )
                                        )
                                    )
                                }
                            },
                            onImageLongPress = { event ->
                                if (uiState.contentState is BookContentState.Ready) {
                                    if (chromeMode is ReaderChromeMode.TextSelection) {
                                        engineController?.clearSelection()
                                    }
                                    val normRect = event.rect
                                    activeGalleryAnchor = if (normRect != null && normRect.isValid && !canvasBoundsInRoot.isEmpty) {
                                        BookImageAnchor(
                                            rectInRoot = Rect(
                                                left = canvasBoundsInRoot.left + normRect.left * canvasBoundsInRoot.width,
                                                top = canvasBoundsInRoot.top + normRect.top * canvasBoundsInRoot.height,
                                                right = canvasBoundsInRoot.left + normRect.right * canvasBoundsInRoot.width,
                                                bottom = canvasBoundsInRoot.top + normRect.bottom * canvasBoundsInRoot.height
                                            )
                                        )
                                    } else {
                                        null
                                    }
                                    chromeMode = chromeMode.reduce(
                                        ChromeEvent.OpenGallery(
                                            BookImagePreview(
                                                url = event.url,
                                                alt = event.alt,
                                                width = event.width,
                                                height = event.height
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
                            prevBook = adjacentBooksState.prevBook,
                            nextBook = adjacentBooksState.nextBook,
                            onPrevBook = {
                                if (uiState.contentState is BookContentState.Ready && settings.pullToSwitchBook) {
                                    chromeMode = chromeMode.reduce(ChromeEvent.ChapterChanged)
                                    viewModel.switchToPrevBook()
                                }
                            },
                            onNextBook = {
                                if (uiState.contentState is BookContentState.Ready && settings.pullToSwitchBook) {
                                    chromeMode = chromeMode.reduce(ChromeEvent.ChapterChanged)
                                    viewModel.switchToNextBook()
                                }
                            },
                            onSelectChapter = { newIndex ->
                                if (uiState.contentState is BookContentState.Ready && newIndex in uiState.chapters.indices) {
                                    chromeMode = chromeMode.reduce(ChromeEvent.ChapterChanged)
                                    viewModel.switchChapter(newIndex)
                                }
                            },
                            onProgressUpdate = { chapterIndex, offset, chapterProgress, currentPage, totalPages, epoch, snippet ->
                                viewModel.updateProgress(
                                    chapterIndex = chapterIndex,
                                    charOffset = offset,
                                    chapterProgress = chapterProgress,
                                    currentPage = currentPage,
                                    totalPages = totalPages,
                                    epoch = epoch,
                                    snippet = snippet
                                )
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
                            onCanvasBoundsChanged = { bounds ->
                                canvasBoundsInRoot = bounds
                            }
                        )
                    }

                    ReaderCanvas(
                        state = canvasState,
                        isOpeningAsCover = isOpeningAsCover,
                        coverBlurAlphaProvider = coverBlurAlphaProvider,
                        isCoverFlightActive = isCoverFlightActive,
                        onWebEngineReady = latestOnInitialContentReady,
                    ) { pageContent ->
                        val isVerticalWriting = uiState.book
                            ?.resolveWritingLayout(settings.writingMode)
                            ?.isVertical == true
                        val isImmersiveReading = chromeMode is ReaderChromeMode.Immersive &&
                            isContentReady &&
                            !isCoverChapter &&
                            !isJumpTrailMenuOpen
                        val suppressIdleChapterRail = isJumpTrailMenuOpen &&
                            settings.sideOf(SideEdgeComponent.JumpTrail) == settings.sideOf(SideEdgeComponent.ChapterEdgeRail)
                        ReaderSideEdgeRails(
                            enabled = isImmersiveReading,
                            idleVisible = !isControlsVisible && isContentReady && !isCoverChapter,
                            settings = settings,
                            isVerticalWriting = isVerticalWriting,
                            currentPage = uiState.currentPage,
                            totalPages = uiState.totalPages,
                            currentChapterProgress = uiState.currentChapterProgress,
                            isScrollMode = settings.pageMode == PageMode.Scroll,
                            chapterBookmarkFractions = emptyList(),
                            indicatorColor = readingColors.onBackground,
                            suppressIdleChapterRail = suppressIdleChapterRail,
                            resolveStartBrightness = {
                                if (previewFollowSystemBrightness) {
                                    readSystemBrightnessFraction(context) ?: previewCustomBrightness
                                } else {
                                    previewCustomBrightness
                                }
                            },
                            onPreviewBrightness = { follow, value ->
                                previewFollowSystemBrightness = follow
                                previewCustomBrightness = value
                            },
                            onCommitBrightness = { follow, value ->
                                previewFollowSystemBrightness = follow
                                previewCustomBrightness = value
                                viewModel.updateBrightness(follow, value)
                            },
                            onPreviewChapterPeek = { progress, page ->
                                engineController?.seekInChapter(
                                    progress = progress,
                                    page = page,
                                    mode = ChapterSeekMode.PREVIEW
                                )
                            },
                            onCommitChapterPeek = { progress, page ->
                                viewModel.recordInChapterJumpOrigin()
                                engineController?.seekInChapter(
                                    progress = progress,
                                    page = page,
                                    mode = ChapterSeekMode.COMMIT
                                )
                            },
                            onCancelChapterPeek = { originProgress, originPage ->
                                engineController?.seekInChapter(
                                    progress = originProgress,
                                    page = originPage,
                                    mode = ChapterSeekMode.CANCEL
                                )
                            },
                            onChapterPeekActiveChange = { active ->
                                isChapterEdgePeekActive = active
                            }
                        ) {
                            ReaderStatusBarOverlay(
                                visible = !isControlsVisible && isContentReady && !isCoverChapter,
                                metrics = statusBarMetrics,
                                settings = settings,
                                isVerticalWriting = isVerticalWriting,
                                readingTimerSnapshot = readingTimerSnapshot
                            ) {
                                pageContent()

                                if (settings.pageMode == PageMode.Scroll && settings.edgeFadeMask && !isCoverChapter) {
                                    if (isVerticalWriting) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.CenterStart)
                                                .fillMaxHeight()
                                                .width(SCROLL_EDGE_FADE_SIZE)
                                                .background(
                                                    Brush.horizontalGradient(
                                                        colors = listOf(readingColors.background, Color.Transparent)
                                                    )
                                                )
                                        )
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.CenterEnd)
                                                .fillMaxHeight()
                                                .width(SCROLL_EDGE_FADE_SIZE)
                                                .background(
                                                    Brush.horizontalGradient(
                                                        colors = listOf(Color.Transparent, readingColors.background)
                                                    )
                                                )
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopCenter)
                                                .fillMaxWidth()
                                                .height(SCROLL_EDGE_FADE_SIZE)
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
                                                .height(SCROLL_EDGE_FADE_SIZE)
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

                    ReaderEyeCareOverlay(
                        warmth = settings.eyeCareWarmth,
                        isDark = readingColors.isDark,
                    )
                }

                val isOnlineBusy = uiState.isOnlineStreaming && (
                    uiState.contentState is BookContentState.Loading ||
                        uiState.chapterLoadStatus is ReaderChapterLoadStatus.Loading
                    )
                var showDelayedOnlineLoading by remember { mutableStateOf(false) }
                LaunchedEffect(isOnlineBusy) {
                    if (isOnlineBusy) {
                        delay(ONLINE_LOADING_DELAY_MS)
                        showDelayedOnlineLoading = true
                    } else {
                        showDelayedOnlineLoading = false
                    }
                }

                AnimatedVisibility(
                    visible = showDelayedOnlineLoading && !isTerminalFailure && uiState.chapterLoadStatus !is ReaderChapterLoadStatus.Error,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(150)),
                    modifier = Modifier.align(Alignment.Center),
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                        tonalElevation = 4.dp,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.2.dp,
                            )
                            Text(
                                text = stringResource(R.string.reader_online_loading_chapter),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }

                val chapterError = uiState.chapterLoadStatus as? ReaderChapterLoadStatus.Error
                if (chapterError != null && !isTerminalFailure) {
                    val extIdForLogin = uiState.onlineExtensionId
                    OnlineChapterErrorOverlay(
                        error = chapterError,
                        onRetry = viewModel::retryCurrentChapter,
                        onLogin = if (chapterError.kind == ReaderOnlineErrorKind.AUTH_REQUIRED &&
                            !extIdForLogin.isNullOrBlank() &&
                            onOpenExtensionLogin != null
                        ) {
                            { onOpenExtensionLogin(extIdForLogin) }
                        } else {
                            null
                        },
                        onBack = handleBack,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }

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

            if (isActionsReady) {
                LaunchedEffect(isControlsVisible, dockActions) {
                    if (isControlsVisible && dockActions.any { it.action == ReaderDockAction.ReadAloud }) {
                        withFrameNanos { }
                        viewModel.ensureTtsCatalogLoaded()
                    }
                }

                val openDetailAction: (() -> Unit)? = when {
                    uiState.isEphemeralOnline &&
                        !uiState.onlineExtensionId.isNullOrBlank() &&
                        !uiState.onlineWorkId.isNullOrBlank() &&
                        onNavigateToDiscoverWorkDetail != null -> {
                        {
                            chromeMode = chromeMode.reduce(ChromeEvent.DismissControls)
                            onNavigateToDiscoverWorkDetail(uiState.onlineExtensionId!!, uiState.onlineWorkId!!)
                        }
                    }
                    uiState.book != null && uiState.book!!.id > 0L && onNavigateToBookDetail != null -> {
                        val targetId = uiState.book!!.id
                        {
                            chromeMode = chromeMode.reduce(ChromeEvent.DismissControls)
                            onNavigateToBookDetail(targetId)
                        }
                    }
                    else -> null
                }

                ReaderTopBar(
                    visible = isControlsVisible,
                    title = uiState.book?.title ?: "",
                    onBack = handleBack,
                    onOpenDetail = openDetailAction,
                    showAddToShelf = uiState.isEphemeralOnline,
                    isAddingToShelf = uiState.isAddingToShelf,
                    onAddToShelf = {
                        screenScope.launch {
                            val result = viewModel.addCurrentOnlineBookToShelf()
                            val msg = if (result.isSuccess) {
                                resources.getString(R.string.reader_added_to_shelf_toast)
                            } else {
                                resources.getString(R.string.reader_add_to_shelf_failed_toast)
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .graphicsLayer {
                            val controlsBackProgress = controlsBackProgressProvider()
                            if (controlsBackProgress > 0f) {
                                alpha = (1f - controlsBackProgress * CONTROLS_BACK_ALPHA_FACTOR).coerceIn(0f, 1f)
                                translationY = -controlsBackProgress * TOP_BAR_PARALLAX_OFFSET.toPx()
                                val s = 1f - controlsBackProgress * CONTROLS_TOP_BACK_SCALE_FACTOR
                                scaleX = s
                                scaleY = s
                            }
                        }
                )

                ReaderDock(
                    visible = isControlsVisible,
                    currentChapterTitle = statusBarMetrics.chapterTitle,
                    currentProgressPercent = statusBarMetrics.progressPercent,
                    currentChapterIndex = uiState.currentChapterIndex,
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
                    activePanel = activeDockPanel,
                    onSelectPanel = { panel ->
                        chromeMode = chromeMode.reduce(ChromeEvent.SelectDockPanel(panel))
                    },
                    onReorderActions = viewModel::updateDockActionOrder,
                    actionConfigContent = { action ->
                        when (action) {
                            ReaderDockAction.AutoTurn -> {
                                ReaderAutoTurnPanel(
                                    enabled = settings.autoTurnEnabled,
                                    intervalSeconds = settings.autoTurnIntervalSeconds,
                                    onToggleEnabled = { nextEnabled ->
                                        viewModel.setAutoTurnEnabled(nextEnabled)
                                        if (nextEnabled) {
                                            chromeMode = chromeMode.reduce(ChromeEvent.DismissControls)
                                        }
                                    },
                                    onCommitIntervalSeconds = { seconds ->
                                        viewModel.updateAutoTurnIntervalSeconds(seconds)
                                    }
                                )
                            }
                            ReaderDockAction.ReadAloud -> {
                                ReaderTtsPanel(
                                    state = ttsState,
                                    isCurrentBookActive = isCurrentBookTtsActive,
                                    onEnsureCatalogLoaded = viewModel::ensureTtsCatalogLoaded,
                                    onTogglePlayPause = viewModel::toggleTtsPlayPause,
                                    onStop = viewModel::stopTts,
                                    onPrevSentence = viewModel::skipTtsPreviousSentence,
                                    onNextSentence = viewModel::skipTtsNextSentence,
                                    onLocateCurrentSentence = {
                                        val highlight = activeTtsHighlight ?: return@ReaderTtsPanel
                                        if (highlight.chapterIndex != uiState.currentChapterIndex &&
                                            highlight.chapterIndex in uiState.chapters.indices
                                        ) {
                                            viewModel.switchChapter(
                                                chapterIndex = highlight.chapterIndex,
                                                targetCharOffset = highlight.blockIndex,
                                                isJump = false
                                            )
                                        } else {
                                            engineController?.locateTtsHighlight(highlight)
                                        }
                                    },
                                    onCommitSpeechRate = viewModel::updateTtsSpeechRate,
                                    onSelectSleepTimer = viewModel::setTtsSleepTimer,
                                    onSelectEngine = viewModel::selectTtsEngine,
                                    onSelectVoice = viewModel::selectTtsVoice
                                )
                            }
                            ReaderDockAction.Brightness -> {
                                ReaderBrightnessPanel(
                                    followSystem = previewFollowSystemBrightness,
                                    brightness = previewCustomBrightness,
                                    onPreviewBrightness = { follow, value ->
                                        previewFollowSystemBrightness = follow
                                        previewCustomBrightness = value
                                    },
                                    onCommitBrightness = { follow, value ->
                                        viewModel.updateBrightness(follow, value)
                                    }
                                )
                            }
                            ReaderDockAction.Search -> {
                                ReaderSearchPanel(
                                    searchState = searchState,
                                    onQueryChange = { query -> viewModel.updateSearchQuery(query, immediate = false) },
                                    onSubmitQuery = { query -> viewModel.updateSearchQuery(query, immediate = true) },
                                    onClearQuery = viewModel::clearSearch,
                                    onSelectMatch = { match ->
                                        viewModel.jumpToSearchMatch(match)
                                    }
                                )
                            }
                            else -> Unit
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .graphicsLayer {
                            val controlsBackProgress = controlsBackProgressProvider()
                            if (controlsBackProgress > 0f) {
                                alpha = (1f - controlsBackProgress * CONTROLS_BACK_ALPHA_FACTOR).coerceIn(0f, 1f)
                                translationY = controlsBackProgress * DOCK_PARALLAX_OFFSET.toPx()
                                val s = 1f - controlsBackProgress * CONTROLS_BOTTOM_BACK_SCALE_FACTOR
                                scaleX = s
                                scaleY = s
                            }
                        }
                )
            }

            ReaderTtsMiniBar(
                visible = !isControlsVisible && isContentReady && isCurrentBookTtsActive && !isCoverChapter && chromeMode is ReaderChromeMode.Immersive,
                state = ttsState,
                onOpenPanel = {
                    chromeMode = chromeMode.reduce(ChromeEvent.OpenReadAloud)
                },
                onTogglePlayPause = viewModel::toggleTtsPlayPause,
                onStop = viewModel::stopTts,
                modifier = Modifier.align(Alignment.BottomCenter)
            )

            val jumpTrailSide = settings.sideOf(SideEdgeComponent.JumpTrail)
            val chapterRailSide = settings.sideOf(SideEdgeComponent.ChapterEdgeRail)
            val isImmersiveJumpTrailEligible = chromeMode is ReaderChromeMode.Immersive &&
                isContentReady &&
                !isCoverChapter &&
                uiState.canJumpBack &&
                jumpTrailSide != null

            LaunchedEffect(isImmersiveJumpTrailEligible) {
                if (!isImmersiveJumpTrailEligible && isJumpTrailMenuOpen) {
                    isJumpTrailMenuOpen = false
                }
            }

            LaunchedEffect(isImmersiveJumpTrailEligible, latestTrailTimestamp, settings.jumpTrailDisplayMode) {
                if (isImmersiveJumpTrailEligible &&
                    latestTrailTimestamp > 0L &&
                    latestTrailTimestamp != lastShownTrailTimestamp
                ) {
                    lastShownTrailTimestamp = latestTrailTimestamp
                    autoHideAnchorChapter = uiState.currentChapterIndex
                    autoHideAnchorPage = uiState.currentPage
                    if (settings.jumpTrailDisplayMode == JumpTrailDisplayMode.AutoHide) {
                        isAutoHideRailVisible = true
                    }
                }
            }

            val isOnlineBusy = uiState.isOnlineStreaming && (
                uiState.contentState is BookContentState.Loading ||
                    uiState.chapterLoadStatus is ReaderChapterLoadStatus.Loading
                )
            var showDelayedOnlineLoading by remember { mutableStateOf(false) }
            LaunchedEffect(isOnlineBusy) {
                if (isOnlineBusy) {
                    delay(ONLINE_LOADING_DELAY_MS)
                    showDelayedOnlineLoading = true
                } else {
                    showDelayedOnlineLoading = false
                }
            }

            AnimatedVisibility(
                visible = showDelayedOnlineLoading && !isTerminalFailure && uiState.chapterLoadStatus !is ReaderChapterLoadStatus.Error,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(150)),
                modifier = Modifier.align(Alignment.Center),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                    tonalElevation = 4.dp,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.2.dp,
                        )
                        Text(
                            text = stringResource(R.string.reader_online_loading_chapter),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            val chapterError = uiState.chapterLoadStatus as? ReaderChapterLoadStatus.Error
            if (chapterError != null && !isTerminalFailure) {
                val extIdForLogin = uiState.onlineExtensionId
                OnlineChapterErrorOverlay(
                    error = chapterError,
                    onRetry = viewModel::retryCurrentChapter,
                    onLogin = if (chapterError.kind == ReaderOnlineErrorKind.AUTH_REQUIRED &&
                        !extIdForLogin.isNullOrBlank() &&
                        onOpenExtensionLogin != null
                    ) {
                        { onOpenExtensionLogin(extIdForLogin) }
                    } else {
                        null
                    },
                    onBack = handleBack,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            val isAutoHideCountdownActive = settings.jumpTrailDisplayMode == JumpTrailDisplayMode.AutoHide &&
                isAutoHideRailVisible &&
                !isJumpTrailMenuOpen

            LaunchedEffect(
                uiState.currentChapterIndex,
                uiState.currentPage,
                isAutoHideCountdownActive
            ) {
                val movedPastAnchor = uiState.currentChapterIndex != autoHideAnchorChapter ||
                    abs(uiState.currentPage - autoHideAnchorPage) >= 2
                if (isAutoHideCountdownActive && autoHideAnchorChapter >= 0 && movedPastAnchor) {
                    isAutoHideRailVisible = false
                }
            }

            LaunchedEffect(
                latestTrailTimestamp,
                isAutoHideCountdownActive,
                isImmersiveJumpTrailEligible
            ) {
                if (isAutoHideCountdownActive && isImmersiveJumpTrailEligible) {
                    delay(ReadingJumpHistory.AUTO_HIDE_TIMEOUT_MS)
                    isAutoHideRailVisible = false
                }
            }

            val showJumpTrailRail = isImmersiveJumpTrailEligible && !isChapterEdgePeekActive && when (settings.jumpTrailDisplayMode) {
                JumpTrailDisplayMode.AutoHide -> isAutoHideRailVisible
                JumpTrailDisplayMode.Always -> true
            }
            val sharesSideWithChapterRail = jumpTrailSide != null && jumpTrailSide == chapterRailSide
            val hasInteractiveChapterRail = settings.pageMode == PageMode.Scroll || uiState.totalPages > 1
            val jumpTrailVerticalBias = if (sharesSideWithChapterRail && hasInteractiveChapterRail) {
                -0.34f
            } else {
                0.24f
            }
            val effectiveJumpTrailSide = jumpTrailSide ?: SideEdgeSlot.Right
            val isVerticalWritingForTrail = uiState.book
                ?.resolveWritingLayout(settings.writingMode)
                ?.isVertical == true
            val trailMargins = settings.pageMarginsFor(isVerticalWritingForTrail)
            val trailEdgeMarginDp = when (effectiveJumpTrailSide) {
                SideEdgeSlot.Left -> trailMargins.leftDp
                SideEdgeSlot.Right -> trailMargins.rightDp
            }

            ReaderJumpTrailOverlay(
                railVisible = showJumpTrailRail,
                menuExpanded = isJumpTrailMenuOpen && isImmersiveJumpTrailEligible,
                anchors = uiState.jumpHistory,
                edgeMarginDp = trailEdgeMarginDp,
                side = effectiveJumpTrailSide,
                indicatorColor = readingColors.onBackground,
                verticalBias = jumpTrailVerticalBias,
                onToggleMenu = {
                    if (!isJumpTrailMenuOpen) {
                        viewModel.pruneExpiredJumpHistory()
                        if (viewModel.uiState.value.canJumpBack) {
                            isJumpTrailMenuOpen = true
                        }
                    } else {
                        isJumpTrailMenuOpen = false
                    }
                },
                onDismissMenu = { isJumpTrailMenuOpen = false },
                onSelectAnchor = { index ->
                    isJumpTrailMenuOpen = false
                    viewModel.jumpToTrailAnchor(index)
                }
            )

            val settingsSheetState = rememberReaderSettingsSheetState()
            if (isContentReady) {
                val resolvedWritingLayout = remember(
                    uiState.book?.primaryWritingMode,
                    uiState.book?.pageProgressionDirection,
                    settings.writingMode
                ) {
                    uiState.book?.resolveWritingLayout(settings.writingMode)
                }
                ReaderSettingsSheet(
                    visible = chromeMode is ReaderChromeMode.Modal.Settings,
                    onDismiss = { chromeMode = chromeMode.reduce(ChromeEvent.DismissModal) },
                    state = settingsSheetState,
                    isRtlReading = resolvedWritingLayout?.isRtl,
                    isVerticalWriting = resolvedWritingLayout?.isVertical,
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

            val navMode = chromeMode as? ReaderChromeMode.Modal.Navigation
            var lastNavTab by rememberSaveable { mutableStateOf(ReaderNavigationTab.Toc) }
            if (navMode != null) {
                lastNavTab = navMode.tab
            }
            if (isContentReady) {
                ReaderNavigationSheet(
                    visible = navMode != null,
                    initialTab = lastNavTab,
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
                    relatedBooks = adjacentBooksState.books,
                    currentBookId = uiState.book?.id ?: 0L,
                    progressByBookId = adjacentBooksState.progressByBookId,
                    onSelectBook = { targetBookId ->
                        chromeMode = chromeMode.reduce(ChromeEvent.ChapterChanged)
                        viewModel.selectRelatedBook(targetBookId)
                    },
                    onDismiss = { chromeMode = chromeMode.reduce(ChromeEvent.DismissModal) }
                )
            }

            val galleryMode = chromeMode as? ReaderChromeMode.Modal.Gallery
            if (isContentReady) {
                BookImageViewer(
                    preview = galleryMode?.preview,
                    bookId = uiState.book?.id ?: 0L,
                    book = uiState.book,
                    isFirstChapterCover = uiState.isChapterCover(0),
                    illustrations = uiState.illustrations,
                    currentChapterIndex = uiState.currentChapterIndex,
                    currentChapterTitle = statusBarMetrics.chapterTitle,
                    onLoadImageBytes = viewModel::resolveImageBytes,
                    onJumpToLocation = { chapterIndex, blockIndex, imagePath ->
                        activeGalleryAnchor = null
                        chromeMode = chromeMode.reduce(ChromeEvent.DismissModal)
                        viewModel.switchChapter(
                            chapterIndex = chapterIndex,
                            targetCharOffset = blockIndex,
                            targetImagePath = imagePath
                        )
                    },
                    onSearchRemoteCovers = viewModel::searchRemoteCovers,
                    onLoadRemotePreviewBytes = viewModel::fetchRemoteCoverPreviewBytes,
                    onApplyCoverFromUri = viewModel::applyCoverFromUri,
                    onApplyCoverFromBytes = viewModel::applyCoverFromBytes,
                    onApplyCoverFromRemoteCandidate = viewModel::applyCoverFromRemoteCandidate,
                    onRestoreOriginalCover = viewModel::restoreOriginalCover,
                    initialSourceAnchor = activeGalleryAnchor,
                    onDismiss = {
                        activeGalleryAnchor = null
                        chromeMode = chromeMode.reduce(ChromeEvent.DismissModal)
                    }
                )
            }

            if (isContentReady) {
                val currentSelection = (chromeMode as? ReaderChromeMode.TextSelection)?.event
                val activeSelectionRect = currentSelection
                    ?.takeIf { it.active && !it.isScrolling && !isCoverChapter }
                    ?.rect
                val isSelectionToolbarVisible = activeSelectionRect != null

                var measuredToolbarSize by remember { mutableStateOf(IntSize.Zero) }
                // 缓存最后一次有效选区与锚点，确保退出动画期间工具栏停留在原位平滑收起。
                val lastToolbarCache = remember {
                    object {
                        var position = SelectionAnchorMath.ToolbarPosition(
                            x = 0f,
                            y = 0f,
                            placement = SelectionAnchorMath.VerticalPlacement.ABOVE
                        )
                        var selection: ReaderOutboundEvent.TextSelectionChanged? = null
                    }
                }

                val toolbarPos = if (activeSelectionRect != null) {
                    val absoluteRect = remember(activeSelectionRect, canvasBoundsInRoot) {
                        val canvasOffset = canvasBoundsInRoot.topLeft
                        activeSelectionRect.copy(
                            left = activeSelectionRect.left + canvasOffset.x,
                            top = activeSelectionRect.top + canvasOffset.y,
                            right = activeSelectionRect.right + canvasOffset.x,
                            bottom = activeSelectionRect.bottom + canvasOffset.y,
                            firstLineTop = activeSelectionRect.firstLineTop + canvasOffset.y,
                            firstLineBottom = activeSelectionRect.firstLineBottom + canvasOffset.y,
                            lastLineTop = activeSelectionRect.lastLineTop + canvasOffset.y,
                            lastLineBottom = activeSelectionRect.lastLineBottom + canvasOffset.y
                        )
                    }

                    val topInset = with(density) { WindowInsets.statusBars.asPaddingValues().calculateTopPadding().toPx() }
                    val bottomInset = with(density) { WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().toPx() }
                    val toolbarWidthPx = if (measuredToolbarSize.width > 0) {
                        measuredToolbarSize.width.toFloat()
                    } else {
                        with(density) { DEFAULT_SELECTION_TOOLBAR_WIDTH.toPx() }
                    }
                    val toolbarHeightPx = if (measuredToolbarSize.height > 0) {
                        measuredToolbarSize.height.toFloat()
                    } else {
                        with(density) { DEFAULT_SELECTION_TOOLBAR_HEIGHT.toPx() }
                    }

                    remember(absoluteRect, toolbarWidthPx, toolbarHeightPx, screenWidthPx, screenHeightPx, topInset, bottomInset) {
                        SelectionAnchorMath.calculatePosition(
                            selectionRect = absoluteRect,
                            toolbarWidthPx = toolbarWidthPx,
                            toolbarHeightPx = toolbarHeightPx,
                            viewportWidthPx = screenWidthPx,
                            viewportHeightPx = screenHeightPx,
                            topSafeInsetPx = topInset,
                            bottomSafeInsetPx = bottomInset
                        )
                    }.also { computed ->
                        lastToolbarCache.position = computed
                        lastToolbarCache.selection = currentSelection
                    }
                } else {
                    lastToolbarCache.position
                }

                ReaderSelectionToolbar(
                    visible = isSelectionToolbarVisible,
                    position = toolbarPos,
                    onCopy = {
                        val text = (currentSelection ?: lastToolbarCache.selection)?.selectedText.orEmpty()
                        clipboardManager.setText(AnnotatedString(text))
                        haptics.confirm()
                        Toast.makeText(context, resources.getString(R.string.reader_selection_copied_toast), Toast.LENGTH_SHORT).show()
                        chromeMode = chromeMode.reduce(ChromeEvent.ClearSelection)
                        engineController?.clearSelection()
                    },
                    onReadAloud = {
                        val anchor = (currentSelection ?: lastToolbarCache.selection)?.anchor
                        engineController?.clearSelection()
                        chromeMode = chromeMode.reduce(ChromeEvent.ClearSelection)
                        viewModel.startTtsFromAnchor(
                            blockIndex = anchor?.blockIndex ?: uiState.currentCharOffset,
                            charOffset = anchor?.startOffset ?: 0
                        )
                    },
                    onSearch = {
                        val query = (currentSelection ?: lastToolbarCache.selection)?.selectedText.orEmpty().trim()
                        engineController?.clearSelection()
                        if (query.isNotEmpty()) {
                            viewModel.updateSearchQuery(query, immediate = true)
                            chromeMode = chromeMode.reduce(ChromeEvent.OpenSearch)
                        } else {
                            chromeMode = chromeMode.reduce(ChromeEvent.ClearSelection)
                        }
                    },
                    onShare = {
                        val text = (currentSelection ?: lastToolbarCache.selection)?.selectedText.orEmpty()
                        ProcessTextHelper.executeShare(context, text)
                        chromeMode = chromeMode.reduce(ChromeEvent.ClearSelection)
                        engineController?.clearSelection()
                    },
                    onWebSearch = {
                        val text = (currentSelection ?: lastToolbarCache.selection)?.selectedText.orEmpty()
                        ProcessTextHelper.executeWebSearch(context, text)
                        chromeMode = chromeMode.reduce(ChromeEvent.ClearSelection)
                        engineController?.clearSelection()
                    },
                    onProcessTextAction = { action ->
                        val text = (currentSelection ?: lastToolbarCache.selection)?.selectedText.orEmpty()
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
// endregion

// region 2. Chrome Mode & System Bar Policies
sealed interface ReaderChromeMode {
    data object Immersive : ReaderChromeMode

    data class TextSelection(
        val event: ReaderOutboundEvent.TextSelectionChanged
    ) : ReaderChromeMode

    data class Controls(
        val activePanel: ReaderDockPanel = ReaderDockPanel.Progress
    ) : ReaderChromeMode

    sealed interface Modal : ReaderChromeMode {
        data class Navigation(val tab: ReaderNavigationTab) : Modal
        data object Settings : Modal
        data class Gallery(val preview: BookImagePreview) : Modal
    }

    fun reduce(event: ChromeEvent): ReaderChromeMode = when (event) {
        ChromeEvent.ToggleControls -> when (this) {
            is Immersive, is TextSelection -> Controls()
            is Controls -> if (activePanel != ReaderDockPanel.Progress) Controls(ReaderDockPanel.Progress) else Immersive
            is Modal -> this
        }
        ChromeEvent.DismissControls -> when (this) {
            is Controls -> Immersive
            else -> this
        }
        ChromeEvent.ToggleMoreActions -> when (this) {
            is Controls -> copy(
                activePanel = if (activePanel == ReaderDockPanel.MoreActions) {
                    ReaderDockPanel.Progress
                } else {
                    ReaderDockPanel.MoreActions
                }
            )
            else -> this
        }
        is ChromeEvent.SelectDockPanel -> when (this) {
            is Controls -> copy(activePanel = event.panel)
            else -> this
        }
        ChromeEvent.CloseDockSubPanel -> when (this) {
            is Controls -> copy(activePanel = ReaderDockPanel.Progress)
            else -> this
        }
        is ChromeEvent.OpenNavigation -> Modal.Navigation(event.tab)
        ChromeEvent.OpenSettings -> Modal.Settings
        is ChromeEvent.OpenGallery -> Modal.Gallery(event.preview)
        ChromeEvent.OpenSearch -> Controls(activePanel = ReaderDockPanel.ActionConfig(ReaderDockAction.Search))
        ChromeEvent.OpenReadAloud -> Controls(activePanel = ReaderDockPanel.ActionConfig(ReaderDockAction.ReadAloud))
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
            is Controls -> if (activePanel != ReaderDockPanel.Progress) Controls(ReaderDockPanel.Progress) else Immersive
            is Modal -> Immersive
        }
    }
}

sealed interface ChromeEvent {
    data object ToggleControls : ChromeEvent
    data object DismissControls : ChromeEvent
    data object ToggleMoreActions : ChromeEvent
    data class SelectDockPanel(val panel: ReaderDockPanel) : ChromeEvent
    data object CloseDockSubPanel : ChromeEvent
    data class OpenNavigation(val tab: ReaderNavigationTab) : ChromeEvent
    data object OpenSettings : ChromeEvent
    data class OpenGallery(val preview: BookImagePreview) : ChromeEvent
    data object OpenSearch : ChromeEvent
    data object OpenReadAloud : ChromeEvent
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
// endregion

// region 3. Fallback View
@Composable
private fun OnlineChapterErrorOverlay(
    error: ReaderChapterLoadStatus.Error,
    onRetry: () -> Unit,
    onLogin: (() -> Unit)?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (icon, titleRes, descRes) = when (error.kind) {
        ReaderOnlineErrorKind.AUTH_REQUIRED -> Triple(
            AperireIcons.Lock,
            R.string.reader_online_error_auth_title,
            R.string.reader_online_error_auth_desc,
        )
        ReaderOnlineErrorKind.RATE_LIMITED -> Triple(
            AperireIcons.ErrorOutline,
            R.string.reader_online_error_rate_limit_title,
            R.string.reader_online_error_rate_limit_desc,
        )
        ReaderOnlineErrorKind.NETWORK_ERROR,
        ReaderOnlineErrorKind.UNKNOWN -> Triple(
            AperireIcons.CloudOff,
            R.string.reader_online_error_network_title,
            R.string.reader_online_error_network_desc,
        )
    }

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 4.dp,
        modifier = modifier
            .padding(horizontal = 28.dp)
            .widthIn(max = 360.dp)
            .fillMaxWidth(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 22.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp),
            )
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(descRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onLogin != null) {
                    Button(onClick = onLogin) {
                        Text(text = stringResource(R.string.reader_online_action_login))
                    }
                    FilledTonalButton(onClick = onRetry) {
                        Text(text = stringResource(R.string.reader_online_action_retry))
                    }
                } else {
                    Button(onClick = onRetry) {
                        Text(text = stringResource(R.string.reader_online_action_retry))
                    }
                    TextButton(onClick = onBack) {
                        Text(text = stringResource(R.string.reader_back))
                    }
                }
            }
            if (onLogin != null) {
                TextButton(onClick = onBack) {
                    Text(text = stringResource(R.string.reader_back))
                }
            }
        }
    }
}

@Composable
private fun ReaderContentFallbackView(
    contentState: BookContentState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    onLogin: (() -> Unit)? = null,
) {
    val isEmpty = contentState is BookContentState.Empty
    val icon = if (isEmpty) AperireIcons.Info else AperireIcons.ErrorOutline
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onLogin != null) {
                        Button(onClick = onLogin) {
                            Text(text = stringResource(R.string.reader_online_action_login))
                        }
                    }
                    if (onRetry != null) {
                        if (onLogin != null) {
                            FilledTonalButton(onClick = onRetry) {
                                Text(text = stringResource(R.string.reader_online_action_retry))
                            }
                        } else {
                            Button(onClick = onRetry) {
                                Text(text = stringResource(R.string.reader_online_action_retry))
                            }
                        }
                    }
                    if (onRetry != null || onLogin != null) {
                        TextButton(onClick = onBack) {
                            Text(text = stringResource(R.string.reader_back))
                        }
                    } else {
                        Button(onClick = onBack) {
                            Text(text = stringResource(R.string.reader_back))
                        }
                    }
                }
            }
        }
    }
}
// endregion

// region 4. Low-Level System Bar & State Savers
private val ReaderChromeModeSaver: Saver<ReaderChromeMode, Any> = listSaver(
    save = { mode ->
        when (mode) {
            is ReaderChromeMode.Immersive,
            is ReaderChromeMode.TextSelection -> listOf("immersive")
            is ReaderChromeMode.Controls -> when (val panel = mode.activePanel) {
                ReaderDockPanel.Progress -> listOf("controls", "progress")
                ReaderDockPanel.MoreActions -> listOf("controls", "more_actions")
                is ReaderDockPanel.ActionConfig -> listOf("controls", "action_config", panel.action.name)
            }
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
            "controls" -> {
                val panel = when (saved.getOrNull(1) as? String) {
                    "more_actions" -> ReaderDockPanel.MoreActions
                    "action_config" -> {
                        val actionName = saved.getOrNull(2) as? String
                        val action = ReaderDockAction.entries.firstOrNull { it.name == actionName }
                        if (action != null) ReaderDockPanel.ActionConfig(action) else ReaderDockPanel.Progress
                    }
                    else -> ReaderDockPanel.Progress
                }
                ReaderChromeMode.Controls(activePanel = panel)
            }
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
                        BookImagePreview(url = url, alt = alt, width = width, height = height)
                    )
                } else {
                    ReaderChromeMode.Immersive
                }
            }
            else -> ReaderChromeMode.Immersive
        }
    }
)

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
            val appearanceLightBars = !policy.lightSystemIcons
            insetsController.isAppearanceLightStatusBars = appearanceLightBars
            insetsController.isAppearanceLightNavigationBars = appearanceLightBars
        }
    }
}
// endregion
