package com.dollchestra.aperire.ui

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.rememberNavigationEventState
import com.dollchestra.aperire.AppWarmupCoordinator
import com.dollchestra.aperire.LocalStartupSplashCleared
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.library.BookshelfOriginFilter
import com.dollchestra.aperire.domain.library.BookshelfReadingStatusFilter
import com.dollchestra.aperire.domain.library.BookshelfSearchEntityFilter
import com.dollchestra.aperire.domain.library.BookshelfSearchScope
import com.dollchestra.aperire.domain.library.BookshelfSearchSuggestion
import com.dollchestra.aperire.domain.library.BookshelfSearchSuggestionKind
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import com.dollchestra.aperire.domain.system.OneDriveAccountProfile
import com.dollchestra.aperire.domain.system.UserAvatar
import com.dollchestra.aperire.domain.system.S3Config
import com.dollchestra.aperire.domain.system.WebDavConfig
import com.dollchestra.aperire.ui.components.cloud.CloudTransferTopBarAction
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.components.placeholderRes
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.designsystem.kit.AperireChipSurfaceStyle
import com.dollchestra.aperire.ui.designsystem.kit.AperireInputChip
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuFilterChip
import com.dollchestra.aperire.ui.designsystem.kit.AperireSuggestionChip
import com.dollchestra.aperire.ui.designsystem.icons.AnimatedBookshelfIcon
import com.dollchestra.aperire.ui.designsystem.icons.AnimatedHistoryIcon
import com.dollchestra.aperire.ui.designsystem.icons.AnimatedSettingsIcon
import com.dollchestra.aperire.ui.designsystem.kit.DockMetrics
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveDockTabItem
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveToggleIconButton
import com.dollchestra.aperire.ui.designsystem.kit.FloatingDockSurface
import com.dollchestra.aperire.ui.designsystem.kit.PopoverAlignment
import com.dollchestra.aperire.ui.designsystem.kit.PopoverDirection
import com.dollchestra.aperire.ui.designsystem.kit.rememberDockScrollToTopController
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.LocalThemeRevealController
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import com.dollchestra.aperire.ui.library.BookshelfScreen
import com.dollchestra.aperire.ui.library.BookshelfSearchBarState
import com.dollchestra.aperire.ui.library.BookshelfViewModel
import com.dollchestra.aperire.ui.history.HistoryScreen
import com.dollchestra.aperire.ui.history.HistoryViewModel
import com.dollchestra.aperire.ui.navigation.AospStageTransitionController
import com.dollchestra.aperire.ui.navigation.LocalCoverAnchorVisibleProvider
import com.dollchestra.aperire.ui.navigation.MainNavAction
import com.dollchestra.aperire.ui.designsystem.kit.NavigationBackScope
import com.dollchestra.aperire.ui.designsystem.kit.ScopedNavigationBackHandler
import com.dollchestra.aperire.ui.navigation.PageLayerTransform
import com.dollchestra.aperire.ui.navigation.PredictiveBackSessionHandler
import com.dollchestra.aperire.ui.navigation.RegularRoute
import com.dollchestra.aperire.ui.navigation.StageScrim
import com.dollchestra.aperire.ui.navigation.rememberAospStageTransitionController
import com.dollchestra.aperire.ui.navigation.runStageSlideAnimation
import com.dollchestra.aperire.ui.navigation.stagePageLayer
import com.dollchestra.aperire.ui.navigation.windowCornerRadius
import com.dollchestra.aperire.ui.settings.SettingsCategory
import com.dollchestra.aperire.ui.settings.SettingsScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

private const val PEER_TAB_DURATION_MS = 300
private const val PEER_EXIT_DURATION_MS = 160f
private const val PEER_ENTER_SHIFT_RATIO = 0.22f
private const val PEER_EXIT_SHIFT_RATIO = 0.10f
private const val DOCK_NAV_HIDE_SLIDE_DIVISOR = 3f
private const val DOCK_SELECTION_HIDE_SCALE = 0.92f
private const val DOCK_SELECTION_UNPLACE_THRESHOLD = 0.99f
private const val DOCK_TABS_FADE_OUT_END = 0.45f
private const val DOCK_TABS_EXIT_SCALE = 0.88f
private const val DOCK_TABS_PIVOT_X = 0.25f
private const val DOCK_SEARCH_ICON_FADE_OUT_END = 0.52f
private const val DOCK_SEARCH_BACK_FADE_IN_START = 0.34f
private const val DOCK_SEARCH_BACK_INITIAL_SCALE = 0.78f
private const val DOCK_SEARCH_BACK_INITIAL_ROTATION = -24f
private const val DOCK_SEARCH_INPUT_FADE_IN_START = 0.25f
private const val DOCK_SEARCH_BACK_DAMPING = 0.42f
private const val DOCK_SEARCH_ACCESSORY_FADE_IN_START = 0.18f
private const val DOCK_ACCESSORY_VISIBILITY_THRESHOLD = 0.001f
private const val DOCK_SEARCH_BORDER_VISIBILITY_THRESHOLD = 0.01f
private const val DOCK_SEARCH_BORDER_IDLE_ALPHA = 0.48f
private const val DOCK_SEARCH_BORDER_FOCUSED_ALPHA = 0.42f
private const val DOCK_SEARCH_BADGE_SCALE = 0.85f
private const val DOCK_SEARCH_DIVIDER_ALPHA = 0.6f
private val DOCK_ITEM_GAP = 10.dp
private val DOCK_TABS_ITEM_SPACING = 4.dp
private val DOCK_TABS_HORIZONTAL_PADDING = 6.dp
private val DOCK_TABS_EXIT_SLIDE_DISTANCE = 12.dp
private val DOCK_SEARCH_BORDER_WIDTH = 1.dp
private val DOCK_SEARCH_ICON_SIZE = 24.dp
private val DOCK_SEARCH_BACK_ICON_SIZE = 22.dp
private val DOCK_SEARCH_INPUT_SPACING = 8.dp
private val DOCK_SEARCH_INPUT_SLIDE_DISTANCE = 10.dp
private val DOCK_SEARCH_LEADING_EXPANDED_WIDTH = 52.dp
private val DOCK_SEARCH_LEADING_BUTTON_SIZE = 40.dp
private val DOCK_SEARCH_TRAILING_PADDING = 16.dp
private val DOCK_SEARCH_BADGE_HORIZONTAL_PADDING = 8.dp
private val DOCK_SEARCH_BADGE_VERTICAL_PADDING = 3.dp
private val DOCK_SEARCH_ACCESSORY_GAP = 6.dp
private val DOCK_SEARCH_ACCESSORY_SLIDE = 10.dp
private val DOCK_SEARCH_STRIP_ITEM_SPACING = 8.dp
private val DOCK_SEARCH_STRIP_VERTICAL_PADDING = 2.dp
private val DOCK_SEARCH_ENTITY_CHIP_MAX_WIDTH = 160.dp
private val DOCK_SEARCH_HISTORY_CHIP_MAX_WIDTH = 140.dp
private val DOCK_SEARCH_DIVIDER_WIDTH = 1.dp
private val DOCK_SEARCH_DIVIDER_HEIGHT = 16.dp
private val DOCK_SELECTION_HIDE_SLIDE = 20.dp

// region 1. Contracts & Navigation Policy

@Immutable
data class DockSearchActions(
    val onOpen: () -> Unit = {},
    val onClose: () -> Unit = {},
    val onQueryChange: (String) -> Unit = {},
    val onSubmitQuery: (String) -> Unit = {},
    val onSelectScope: (BookshelfSearchScope?) -> Unit = {},
    val onAddEntity: (BookshelfSearchEntityFilter) -> Unit = {},
    val onRemoveEntity: (BookshelfSearchEntityFilter) -> Unit = {},
    val onSelectReadingStatus: (BookshelfReadingStatusFilter?) -> Unit = {},
    val onSelectFormat: (BookFormat?) -> Unit = {},
    val onSelectOrigin: (BookshelfOriginFilter?) -> Unit = {},
    val onSelectHistory: (String) -> Unit = {},
    val onRemoveHistory: (String) -> Unit = {},
)

enum class MainNavTab(
    @get:StringRes val titleRes: Int,
    val icon: ImageVector,
) {
    Bookshelf(R.string.nav_bookshelf, Icons.AutoMirrored.Filled.MenuBook),
    History(R.string.nav_history, Icons.Default.History),
    Settings(R.string.nav_settings, Icons.Default.Settings),
}

enum class MainBackAction {
    CloseSearch,
    NavigateToBookshelf,
    PassThrough,
}

/**
 * 主界面返回优先级策略（搜索态优先于子 Tab 返回，最顶层书架态透传系统返回）。
 */
data class MainBackNavigationPolicy(
    val selectedTab: MainNavTab = MainNavTab.Bookshelf,
    val isSearchOpen: Boolean = false,
) {
    val isSearchBackEnabled: Boolean
        get() = resolveBackAction() == MainBackAction.CloseSearch

    val isTabBackEnabled: Boolean
        get() = resolveBackAction() == MainBackAction.NavigateToBookshelf

    fun resolveBackAction(): MainBackAction = when {
        isSearchOpen -> MainBackAction.CloseSearch
        selectedTab != MainNavTab.Bookshelf -> MainBackAction.NavigateToBookshelf
        else -> MainBackAction.PassThrough
    }
}

// endregion

// region 2. Main Screen Container & Shell

/**
 * 托管书架、阅读历史与设置三大主标签页舞台，协调预测式返回手势与同级微视差切换，
 * 并通过单向动作流派发导航意图。
 */
@Composable
fun MainScreen(
    onAction: (MainNavAction) -> Unit,
    bookshelfViewModel: BookshelfViewModel = viewModel(),
    historyViewModel: HistoryViewModel = viewModel(),
    appearanceSettings: AppearanceSettings = AppearanceSettings(),
    isTopActiveProvider: () -> Boolean = { true },
    mainScreenAlphaProvider: () -> Float = { 1f },
    navBarHideProgressProvider: () -> Float = { 0f },
) {
    val currentView = LocalView.current
    val selectedTabState = rememberSaveable { mutableStateOf(MainNavTab.Bookshelf) }
    var selectedTab by selectedTabState
    val bookshelfScrollToTopController = rememberDockScrollToTopController()
    val historyScrollToTopController = rememberDockScrollToTopController()
    val settingsScrollToTopController = rememberDockScrollToTopController()
    var isSearchActive by rememberSaveable { mutableStateOf(false) }
    var autoFocusSearchOnOpen by remember { mutableStateOf(true) }
    val searchBarState by bookshelfViewModel.searchBarState.collectAsStateWithLifecycle()
    val currentSearchQuery by rememberUpdatedState(searchBarState.query)
    val context = LocalContext.current
    // 冷启动首帧仅挂载当前 Tab；待启动揭幕落稳后再释放 WebView 预热并分帧挂载其余 Tab，确保揭幕全程满帧。
    var mountedTabs by remember { mutableStateOf(setOf(selectedTab)) }
    val isSplashCleared = LocalStartupSplashCleared.current
    var isBookshelfInitialRevealDone by remember {
        mutableStateOf(selectedTab != MainNavTab.Bookshelf)
    }
    val onBookshelfInitialRevealComplete = remember {
        { isBookshelfInitialRevealDone = true }
    }

    LaunchedEffect(isSplashCleared, isBookshelfInitialRevealDone) {
        if (!isSplashCleared || !isBookshelfInitialRevealDone) return@LaunchedEffect
        AppWarmupCoordinator.onStartupRevealCompleted(context)
        withFrameNanos { }
        MainNavTab.entries.forEach { tab ->
            if (tab !in mountedTabs) {
                mountedTabs = mountedTabs + tab
                withFrameNanos { }
            }
        }
    }

    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val isDarkTheme = appearanceSettings.isDark(isSystemInDarkTheme())

    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    val fallbackSize = LocalWindowInfo.current.containerSize
    val tabStageController = rememberAospStageTransitionController()
    val peerTabController = rememberPeerTabTransitionController()

    val currentIsTopActiveProvider by rememberUpdatedState(isTopActiveProvider)
    val backPolicy = MainBackNavigationPolicy(
        selectedTab = selectedTab,
        isSearchOpen = isSearchActive,
    )
    val onSearchClose: () -> Unit = remember(bookshelfViewModel) {
        {
            isSearchActive = false
            bookshelfViewModel.clearSearch()
        }
    }

    val searchBackState = rememberNavigationEventState(NavigationEventInfo.None)
    ScopedNavigationBackHandler(
        state = searchBackState,
        isBackEnabled = backPolicy.isSearchBackEnabled,
        onBackComplete = onSearchClose,
    )

    PredictiveBackSessionHandler(
        enabled = backPolicy.isTabBackEnabled,
        createSession = {
            cancelActiveTabTransitions(tabStageController, peerTabController)
            val effectiveSize = if (containerSize.width > 0 && containerSize.height > 0) containerSize else fallbackSize
            tabStageController.createPredictiveBackSession(
                enteringBottomKey = MainNavTab.Bookshelf.name,
                closingTopKey = selectedTab.name,
                size = effectiveSize,
                density = density,
                cornerRadius = currentView.windowCornerRadius(),
                darkTheme = isDarkTheme,
                onCommitted = { selectedTab = MainNavTab.Bookshelf },
                onClickFallback = {
                    cancelActiveTabTransitions(tabStageController, peerTabController)
                    selectedTab = MainNavTab.Bookshelf
                },
            )
        },
    )

    val googleAccountStore = remember(context) { AppDataRegistry.googleAccountStore(context.applicationContext) }
    val oneDriveAccountStore = remember(context) { AppDataRegistry.oneDriveAccountStore(context.applicationContext) }
    val webDavConfigStore = remember(context) { AppDataRegistry.webDavConfigStore(context.applicationContext) }
    val s3ConfigStore = remember(context) { AppDataRegistry.s3ConfigStore(context.applicationContext) }
    val userAvatarRepository = remember(context) { AppDataRegistry.userAvatarRepository(context.applicationContext) }
    val googleProfile by googleAccountStore.profileFlow.collectAsStateWithLifecycle(initialValue = GoogleAccountProfile())
    val oneDriveProfile by oneDriveAccountStore.profileFlow.collectAsStateWithLifecycle(initialValue = OneDriveAccountProfile())
    val webDavConfig by webDavConfigStore.configFlow.collectAsStateWithLifecycle(initialValue = WebDavConfig())
    val s3Config by s3ConfigStore.configFlow.collectAsStateWithLifecycle(initialValue = S3Config())
    val userAvatar by userAvatarRepository.avatarFlow.collectAsStateWithLifecycle(initialValue = UserAvatar.DEFAULT)
    val tabSaveableStateHolder = rememberSaveableStateHolder()

    val appearanceStore = remember(context) { AppDataRegistry.appearanceSettingsStore(context.applicationContext) }
    val themeRevealController = LocalThemeRevealController.current
    val currentDarkMode by rememberUpdatedState(appearanceSettings.darkMode)
    val systemInDark by rememberUpdatedState(isSystemInDarkTheme())
    val onOpenCloudTransfers: () -> Unit = remember(onAction, focusManager) {
        {
            focusManager.clearFocus()
            onAction(MainNavAction.OpenCloudTransfers)
        }
    }
    val onToggleTheme: (Offset) -> Unit = remember(appearanceStore, coroutineScope, themeRevealController) {
        { origin ->
            val currentMode = currentDarkMode
            val nextMode = currentMode.next()
            val willChangeVisualBrightness =
                currentMode.isDark(systemInDark) != nextMode.isDark(systemInDark)
            val commitChange = {
                coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                    appearanceStore.updateDarkMode(nextMode)
                }
                Unit
            }
            if (willChangeVisualBrightness && themeRevealController != null) {
                themeRevealController.triggerReveal(
                    origin = origin,
                    onApplyTheme = commitChange,
                )
            } else {
                commitChange()
            }
        }
    }
    val themeToggleAction: @Composable RowScope.() -> Unit = remember(onToggleTheme, onOpenCloudTransfers) {
        {
            MainTopBarActions(
                darkMode = currentDarkMode,
                onOpenCloudTransfers = onOpenCloudTransfers,
                onToggleTheme = onToggleTheme,
                cloudActionAlwaysVisible = false,
            )
        }
    }
    val settingsTopBarActions: @Composable RowScope.() -> Unit = remember(onToggleTheme, onOpenCloudTransfers) {
        {
            MainTopBarActions(
                darkMode = currentDarkMode,
                onOpenCloudTransfers = onOpenCloudTransfers,
                onToggleTheme = onToggleTheme,
                cloudActionAlwaysVisible = true,
            )
        }
    }

    val currentIsRtl by rememberUpdatedState(isRtl)
    val currentFallbackSize by rememberUpdatedState(fallbackSize)
    val onTabPrewarm: (MainNavTab) -> Unit = remember(historyViewModel, context) {
        { tab ->
            if (tab !in mountedTabs) {
                mountedTabs = mountedTabs + tab
            }
            when (tab) {
                MainNavTab.History -> historyViewModel.warmupTimeline()
                MainNavTab.Settings -> AppWarmupCoordinator.warmupSettingsHub(context)
                MainNavTab.Bookshelf -> Unit
            }
        }
    }
    val onTabSelected = remember(tabStageController, peerTabController) {
        { targetTab: MainNavTab ->
            if (targetTab !in mountedTabs) {
                mountedTabs = mountedTabs + targetTab
            }
            cancelActiveTabTransitions(tabStageController, peerTabController)
            if (isSearchActive) {
                onSearchClose()
            }
            if (!tabStageController.isActive) {
                if (selectedTab != targetTab) {
                    val effectiveSize = if (containerSize.width > 0 && containerSize.height > 0) containerSize else currentFallbackSize
                    val from = selectedTab
                    selectedTab = targetTab
                    peerTabController.startTransition(
                        fromTab = from,
                        toTab = targetTab,
                        containerWidthPx = effectiveSize.width.toFloat(),
                        isRtl = currentIsRtl,
                    )
                } else {
                    when (targetTab) {
                        MainNavTab.Bookshelf -> bookshelfScrollToTopController.scrollToTop()
                        MainNavTab.History -> historyScrollToTopController.scrollToTop()
                        MainNavTab.Settings -> settingsScrollToTopController.scrollToTop()
                    }
                }
            }
        }
    }
    LaunchedEffect(bookshelfViewModel) {
        bookshelfViewModel.searchLaunchRequests.collect { request ->
            cancelActiveTabTransitions(tabStageController, peerTabController)
            if (MainNavTab.Bookshelf !in mountedTabs) {
                mountedTabs = mountedTabs + MainNavTab.Bookshelf
            }
            selectedTab = MainNavTab.Bookshelf
            autoFocusSearchOnOpen = request.focusKeyboard
            isSearchActive = true
            if (!request.focusKeyboard) {
                focusManager.clearFocus(force = true)
            }
        }
    }

    val searchActions = remember(onTabSelected, onSearchClose, bookshelfViewModel) {
        DockSearchActions(
            onOpen = {
                bookshelfViewModel.clearActiveGroup()
                if (selectedTab != MainNavTab.Bookshelf) {
                    onTabSelected(MainNavTab.Bookshelf)
                }
                autoFocusSearchOnOpen = true
                isSearchActive = true
            },
            onClose = onSearchClose,
            onQueryChange = { bookshelfViewModel.updateSearchQuery(it) },
            onSubmitQuery = { bookshelfViewModel.recordSearchHistory(it) },
            onSelectScope = { bookshelfViewModel.setSearchScope(it) },
            onAddEntity = { entity ->
                bookshelfViewModel.addSearchEntityFilter(entity)
                bookshelfViewModel.recordSearchHistory(entity.value)
            },
            onRemoveEntity = { bookshelfViewModel.removeSearchEntityFilter(it) },
            onSelectReadingStatus = { bookshelfViewModel.setReadingStatusFilter(it) },
            onSelectFormat = { bookshelfViewModel.setFormatFilter(it) },
            onSelectOrigin = { bookshelfViewModel.setOriginFilter(it) },
            onSelectHistory = { historyQuery ->
                bookshelfViewModel.updateSearchQuery(historyQuery)
                bookshelfViewModel.recordSearchHistory(historyQuery)
            },
            onRemoveHistory = { bookshelfViewModel.removeRecentSearchQuery(it) },
        )
    }
    val onOpenBook = remember(onAction, focusManager, bookshelfViewModel) {
        { bookId: Long, chapter: Int?, cover: Boolean ->
            prepareBookNavigation(isSearchActive, currentSearchQuery, bookshelfViewModel, focusManager)
            onAction(MainNavAction.OpenBook(bookId, chapter, cover))
        }
    }
    val onOpenBookshelfBook = remember(onAction, focusManager, bookshelfViewModel) {
        { bookId: Long, chapter: Int?, cover: Boolean ->
            prepareBookNavigation(isSearchActive, currentSearchQuery, bookshelfViewModel, focusManager)
            val categoryKey = bookshelfViewModel.uiState.value.selectedCategory.key
            onAction(MainNavAction.OpenBook(bookId, chapter, cover, categoryKey = categoryKey))
        }
    }
    val onOpenBookDetail = remember(onAction, focusManager, bookshelfViewModel) {
        { bookId: Long ->
            prepareBookNavigation(isSearchActive, currentSearchQuery, bookshelfViewModel, focusManager)
            onAction(MainNavAction.OpenBookDetail(bookId))
        }
    }
    val onOpenBookshelfBookDetail = remember(onAction, focusManager, bookshelfViewModel) {
        { bookId: Long ->
            prepareBookNavigation(isSearchActive, currentSearchQuery, bookshelfViewModel, focusManager)
            val categoryKey = bookshelfViewModel.uiState.value.selectedCategory.key
            onAction(MainNavAction.OpenBookDetail(bookId, categoryKey = categoryKey))
        }
    }
    val onNavigateToImport = remember(onAction, focusManager) {
        {
            focusManager.clearFocus()
            onAction(MainNavAction.OpenImport)
        }
    }
    val onNavigateToBookManagement = remember(onAction, focusManager) {
        {
            focusManager.clearFocus()
            onAction(MainNavAction.OpenSettingsCategory(SettingsCategory.BookManagement))
        }
    }
    val onNavigateToCategoryManagement = remember(onAction, focusManager) {
        {
            focusManager.clearFocus()
            onAction(MainNavAction.OpenCategoryManagement)
        }
    }
    val onOpenStats = remember(onAction) {
        { onAction(MainNavAction.OpenReadingStats) }
    }
    val onNavigateToSettingsCategory = remember(onAction) {
        { category: SettingsCategory -> onAction(MainNavAction.OpenSettingsCategory(category)) }
    }
    val onAccountClick = remember(onAction) {
        { onAction(MainNavAction.OpenAccounts) }
    }
    val onOpenRoute = remember(onAction) {
        { route: RegularRoute -> onAction(MainNavAction.OpenRoute(route)) }
    }
    var isBookshelfSelectionMode by remember { mutableStateOf(false) }
    val onBookshelfSelectionModeChange: (Boolean) -> Unit = remember {
        { inSelection -> isBookshelfSelectionMode = inSelection }
    }
    val isDockHiddenBySelection = selectedTab == MainNavTab.Bookshelf && isBookshelfSelectionMode

    MainScreenContent(
        selectedTab = selectedTab,
        isSearchActive = isSearchActive,
        autoFocusSearchOnOpen = autoFocusSearchOnOpen,
        searchBarState = searchBarState,
        searchActions = searchActions,
        onTabSelected = onTabSelected,
        onTabPrewarm = onTabPrewarm,
        searchBackProgressProvider = {
            (searchBackState.transitionState as? NavigationEventTransitionState.InProgress)
                ?.latestEvent?.progress ?: 0f
        },
        isDockHiddenBySelection = isDockHiddenBySelection,
        modifier = Modifier.onSizeChanged { containerSize = it },
        mainScreenAlphaProvider = mainScreenAlphaProvider,
        navBarHideProgressProvider = navBarHideProgressProvider,
    ) {
        if (tabStageController.isPredictiveActive) {
            StageScrim(
                controller = tabStageController,
                modifier = Modifier.zIndex(1f),
            )
        }
        MainNavTab.entries.forEach { tab ->
            if (tab in mountedTabs) {
                key(tab.name) {
                    val isVisibleProvider: () -> Boolean = remember(tab, tabStageController, peerTabController) {
                        {
                            when {
                                tabStageController.isPredictiveActive ->
                                    tab == MainNavTab.Bookshelf || tab == selectedTabState.value
                                peerTabController.isAnimating ->
                                    tab == peerTabController.animatingFromTab || tab == peerTabController.animatingToTab
                                else -> tab == selectedTabState.value
                            }
                        }
                    }
                    val isInteractiveProvider: () -> Boolean = remember(tab, tabStageController, peerTabController) {
                        {
                            !tabStageController.isPredictiveActive &&
                                !(peerTabController.isAnimating && tab == peerTabController.animatingFromTab) &&
                                tab == selectedTabState.value
                        }
                    }
                    val transformProvider: () -> PageLayerTransform = remember(tab, tabStageController, peerTabController) {
                        {
                            when {
                                tabStageController.isPredictiveActive -> tabStageController.transformFor(tab.name)
                                peerTabController.isAnimating -> peerTabController.transformFor(tab)
                                else -> PageLayerTransform.Identity
                            }
                        }
                    }
                    val tabZIndex = when {
                        tabStageController.isPredictiveActive -> if (tab == MainNavTab.Bookshelf) 0f else 2f
                        peerTabController.isAnimating -> if (tab == peerTabController.animatingToTab) 1f else 0f
                        else -> 0f
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(tabZIndex)
                            .stagePageLayer(
                                transformProvider = transformProvider,
                                pointerKey = tab.name,
                                isInteractiveProvider = isInteractiveProvider,
                                isVisibleProvider = isVisibleProvider,
                            )
                    ) {
                        CompositionLocalProvider(LocalCoverAnchorVisibleProvider provides isVisibleProvider) {
                            NavigationBackScope(enabled = tab == selectedTab) {
                                tabSaveableStateHolder.SaveableStateProvider(tab.name) {
                                    when (tab) {
                                        MainNavTab.Bookshelf -> BookshelfScreen(
                                            viewModel = bookshelfViewModel,
                                            onOpenBook = onOpenBookshelfBook,
                                            onOpenBookDetail = onOpenBookshelfBookDetail,
                                            onNavigateToImport = onNavigateToImport,
                                            onNavigateToBookManagement = onNavigateToBookManagement,
                                            onNavigateToCategoryManagement = onNavigateToCategoryManagement,
                                            onOpenCloudTransfers = onOpenCloudTransfers,
                                            onOpenAccounts = onAccountClick,
                                            actions = themeToggleAction,
                                            onInitialRevealComplete = onBookshelfInitialRevealComplete,
                                            onSelectionModeChange = onBookshelfSelectionModeChange,
                                            scrollToTopController = bookshelfScrollToTopController,
                                        )
                                        MainNavTab.History -> HistoryScreen(
                                            viewModel = historyViewModel,
                                            onOpenBook = onOpenBook,
                                            onOpenBookDetail = onOpenBookDetail,
                                            onOpenStats = onOpenStats,
                                            actions = themeToggleAction,
                                            isAmbientActive = selectedTab == MainNavTab.History && currentIsTopActiveProvider(),
                                            scrollToTopController = historyScrollToTopController,
                                        )
                                        MainNavTab.Settings -> SettingsScreen(
                                            googleProfile = googleProfile,
                                            oneDriveProfile = oneDriveProfile,
                                            webDavConfig = webDavConfig,
                                            s3Config = s3Config,
                                            userAvatar = userAvatar,
                                            onNavigateToCategory = onNavigateToSettingsCategory,
                                            onAccountClick = onAccountClick,
                                            onOpenRoute = onOpenRoute,
                                            actions = settingsTopBarActions,
                                            scrollToTopController = settingsScrollToTopController,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 应用主界面内容布局外壳：组织主内容视图与底部悬浮导航条，并向上传递交互意图。
 */
@Composable
fun MainScreenContent(
    selectedTab: MainNavTab,
    isSearchActive: Boolean,
    searchBarState: BookshelfSearchBarState,
    searchActions: DockSearchActions,
    onTabSelected: (MainNavTab) -> Unit,
    modifier: Modifier = Modifier,
    onTabPrewarm: (MainNavTab) -> Unit = {},
    autoFocusSearchOnOpen: Boolean = true,
    searchBackProgressProvider: () -> Float = { 0f },
    isDockHiddenBySelection: Boolean = false,
    mainScreenAlphaProvider: () -> Float = { 1f },
    navBarHideProgressProvider: () -> Float = { 0f },
    content: @Composable BoxScope.() -> Unit,
) {
    val selectionHideProgressState = animateFloatAsState(
        targetValue = if (isDockHiddenBySelection) 1f else 0f,
        animationSpec = if (isDockHiddenBySelection) {
            MotionTokens.SnappyNoBounceFloat
        } else {
            MotionTokens.SmoothPlacementFloat
        },
        label = "main_dock_selection_hide",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = mainScreenAlphaProvider().coerceIn(0f, 1f)
            }
            .background(MaterialTheme.colorScheme.canvasContainer),
    ) {
        content()

        // 多选态由书架上下文悬浮栏接管底部槽位：隐藏完成时跳过 place 释放命中区域，同时保留组合树避免搜索态重建弹键盘。
        val navBarModifier = Modifier
            .align(Alignment.BottomCenter)
            .zIndex(10f)
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) {
                    if (selectionHideProgressState.value < DOCK_SELECTION_UNPLACE_THRESHOLD) {
                        placeable.place(0, 0)
                    }
                }
            }
            .graphicsLayer {
                val navHide = navBarHideProgressProvider().coerceIn(0f, 1f)
                val selectionHide = selectionHideProgressState.value.coerceIn(0f, 1f)
                alpha = (1f - navHide) * (1f - selectionHide)
                val scale = lerp(1f, DOCK_SELECTION_HIDE_SCALE, selectionHide)
                scaleX = scale
                scaleY = scale
                translationY = (size.height / DOCK_NAV_HIDE_SLIDE_DIVISOR) * navHide +
                    DOCK_SELECTION_HIDE_SLIDE.toPx() * selectionHide
                transformOrigin = TransformOrigin(0.5f, 1f)
            }
            .then(
                if (isDockHiddenBySelection) {
                    Modifier.clearAndSetSemantics {}
                } else {
                    Modifier
                }
            )

        MainFloatingNavBar(
            selectedTab = selectedTab,
            isSearchActive = isSearchActive,
            autoFocusSearchOnOpen = autoFocusSearchOnOpen,
            searchBarState = searchBarState,
            searchActions = searchActions,
            onTabSelected = onTabSelected,
            onTabPrewarm = onTabPrewarm,
            searchBackProgressProvider = searchBackProgressProvider,
            modifier = navBarModifier,
        )
    }
}

@Composable
private fun MainTopBarActions(
    darkMode: DarkModePreference,
    onOpenCloudTransfers: () -> Unit,
    onToggleTheme: (Offset) -> Unit,
    cloudActionAlwaysVisible: Boolean,
) {
    CloudTransferTopBarAction(
        onClick = onOpenCloudTransfers,
        alwaysVisible = cloudActionAlwaysVisible,
    )
    ThemeModeIconButton(
        darkMode = darkMode,
        onToggle = onToggleTheme,
    )
}

@Composable
private fun ThemeModeIconButton(
    darkMode: DarkModePreference,
    onToggle: (Offset) -> Unit,
    modifier: Modifier = Modifier,
) {
    var buttonCenterInRoot by remember { mutableStateOf(Offset.Unspecified) }
    val icon = when (darkMode) {
        DarkModePreference.System -> Icons.Default.BrightnessAuto
        DarkModePreference.Light -> Icons.Default.LightMode
        DarkModePreference.Dark -> Icons.Default.DarkMode
    }
    val tooltipText = stringResource(
        R.string.appearance_theme_mode_toggle,
        stringResource(darkMode.labelRes),
    )

    ExpressiveToggleIconButton(
        icon = icon,
        contentDescription = tooltipText,
        onClick = { onToggle(buttonCenterInRoot) },
        modifier = modifier.onGloballyPositioned { coordinates ->
            buttonCenterInRoot = coordinates.boundsInRoot().center
        },
        tooltip = tooltipText,
    )
}

private fun cancelActiveTabTransitions(
    tabStageController: AospStageTransitionController,
    peerTabController: PeerTabTransitionController,
) {
    tabStageController.completePendingCloseNow()
    if (tabStageController.isPredictiveActive) {
        tabStageController.reset()
    }
    peerTabController.completeNow()
}

private fun prepareBookNavigation(
    isSearchActive: Boolean,
    query: String,
    bookshelfViewModel: BookshelfViewModel,
    focusManager: FocusManager,
) {
    if (isSearchActive && query.isNotBlank()) {
        bookshelfViewModel.recordSearchHistory(query)
    }
    focusManager.clearFocus()
}

// endregion

// region 3. Peer Tab Transition Controller

@Composable
internal fun rememberPeerTabTransitionController(): PeerTabTransitionController {
    val scope = rememberCoroutineScope()
    return remember(scope) { PeerTabTransitionController(scope) }
}

/**
 * 主界面同级 Tab（书架、历史、设置）非对称水平共享轴微视差切换控制器。
 * 在 Draw 阶段（graphicsLayer）执行位移与透明度过渡，避免 Recomposition 掉帧，
 * 并在新的 Tab 切换或预测返回触发时支持即时收敛与状态重置。
 */
@Stable
internal class PeerTabTransitionController(
    private val scope: CoroutineScope,
) {
    var animatingFromTab: MainNavTab? by mutableStateOf(null)
        private set
    var animatingToTab: MainNavTab? by mutableStateOf(null)
        private set

    var fromTransform by mutableStateOf(PageLayerTransform.Identity)
        private set
    var toTransform by mutableStateOf(PageLayerTransform.Identity)
        private set

    val isAnimating: Boolean
        get() = animatingFromTab != null && animatingToTab != null

    private var animationJob: Job? = null

    fun transformFor(tab: MainNavTab): PageLayerTransform = when (tab) {
        animatingToTab -> toTransform
        animatingFromTab -> fromTransform
        else -> PageLayerTransform.Identity
    }

    fun completeNow() {
        val job = animationJob
        animationJob = null
        job?.cancel()
        animatingFromTab = null
        animatingToTab = null
        fromTransform = PageLayerTransform.Identity
        toTransform = PageLayerTransform.Identity
    }

    fun startTransition(
        fromTab: MainNavTab,
        toTab: MainNavTab,
        containerWidthPx: Float,
        isRtl: Boolean = false,
    ) {
        completeNow()
        val isForward = toTab.ordinal > fromTab.ordinal
        val sign = if (isRtl) (if (isForward) -1f else 1f) else (if (isForward) 1f else -1f)
        val enterShift = containerWidthPx * PEER_ENTER_SHIFT_RATIO * sign
        val exitShift = -containerWidthPx * PEER_EXIT_SHIFT_RATIO * sign

        animatingFromTab = fromTab
        animatingToTab = toTab

        fromTransform = PageLayerTransform(translationX = 0f, alpha = 1f)
        toTransform = PageLayerTransform(translationX = enterShift, alpha = 0f)

        animationJob = scope.launch {
            try {
                runStageSlideAnimation(
                    easing = LinearEasing,
                    durationMillis = PEER_TAB_DURATION_MS,
                ) { rawFraction ->
                    val slideFraction = MotionTokens.M3EmphasizedEasing.transform(rawFraction)
                    val enterAlpha = MotionTokens.M3DecelerateEasing.transform(rawFraction)
                    val exitFraction = (rawFraction * (PEER_TAB_DURATION_MS.toFloat() / PEER_EXIT_DURATION_MS)).coerceIn(0f, 1f)
                    val exitAlpha = (1f - MotionTokens.M3AccelerateEasing.transform(exitFraction)).coerceIn(0f, 1f)

                    fromTransform = PageLayerTransform(
                        translationX = exitShift * slideFraction,
                        alpha = exitAlpha,
                    )
                    toTransform = PageLayerTransform(
                        translationX = enterShift * (1f - slideFraction),
                        alpha = enterAlpha,
                    )
                }
                if (animationJob == coroutineContext[Job]) {
                    animatingFromTab = null
                    animatingToTab = null
                    fromTransform = PageLayerTransform.Identity
                    toTransform = PageLayerTransform.Identity
                    animationJob = null
                }
            } catch (_: CancellationException) {
                // 协程被取消时由外部触发者管理状态，防止旧任务清理新任务状态
            }
        }
    }
}

// endregion

// region 4. Floating Navigation & Search Dock

/**
 * 主界面悬浮导航条：左侧为 Tab 药丸，右侧为可展开搜索药丸，展开态上方浮出快捷筛选/搜索历史条。
 *
 * 全部几何宽度与分层过渡由单一弹簧进度 `expansion`（0 = 导航态，1 = 搜索态）驱动，且仅在 Layout / Draw 阶段求值：
 * 展开时 Tab 药丸向左缩放淡出让位，搜索药丸铺满整行并由左端返回按钮一击退出，上方辅助胶囊条向上生长不牵动底座纵向位置；
 * 底部避让取导航栏、系统手势区与输入法三者最大值，在 Layout 阶段读取以消除键盘升降期间的重组开销。
 */
@Composable
fun MainFloatingNavBar(
    selectedTab: MainNavTab,
    isSearchActive: Boolean,
    searchBarState: BookshelfSearchBarState,
    searchActions: DockSearchActions,
    onTabSelected: (MainNavTab) -> Unit,
    modifier: Modifier = Modifier,
    onTabPrewarm: (MainNavTab) -> Unit = {},
    autoFocusSearchOnOpen: Boolean = true,
    searchBackProgressProvider: () -> Float = { 0f },
) {
    val focusManager = LocalFocusManager.current
    LaunchedEffect(isSearchActive) {
        if (!isSearchActive) focusManager.clearFocus()
    }
    val targetExpansion = if (isSearchActive) {
        (1f - searchBackProgressProvider().coerceIn(0f, 1f) * DOCK_SEARCH_BACK_DAMPING).coerceIn(0f, 1f)
    } else {
        0f
    }
    val expansionState = animateFloatAsState(
        targetValue = targetExpansion,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "dock_search_expansion",
    )
    val expansionProvider: () -> Float = remember(expansionState) { { expansionState.value } }
    val expandedSearchWidthHolder = remember { IntArray(1) }
    val navInsets = WindowInsets.navigationBars
    val cutoutInsets = WindowInsets.displayCutout
    val gestureInsets = WindowInsets.mandatorySystemGestures
    val imeInsets = WindowInsets.ime

    Layout(
        content = {
            DockTabsPill(
                selectedTab = selectedTab,
                isSearchActive = isSearchActive,
                expansionProvider = expansionProvider,
                onTabSelected = onTabSelected,
                onTabPrewarm = onTabPrewarm,
            )
            DockSearchPill(
                isActive = isSearchActive,
                autoFocusOnOpen = autoFocusSearchOnOpen,
                searchBarState = searchBarState,
                searchActions = searchActions,
                expansionProvider = expansionProvider,
                expandedWidthPxProvider = { expandedSearchWidthHolder[0] },
            )
            DockSearchAccessoryStrip(
                isSearchActive = isSearchActive,
                searchBarState = searchBarState,
                searchActions = searchActions,
                expansionProvider = expansionProvider,
            )
        },
        modifier = modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val bottom = maxOf(
                    navInsets.getBottom(this),
                    gestureInsets.getBottom(this),
                    imeInsets.getBottom(this),
                ) + DockMetrics.BottomMargin.roundToPx()
                val placeable = measurable.measure(constraints.offset(vertical = -bottom))
                layout(placeable.width, placeable.height + bottom) { placeable.place(0, 0) }
            }
            .padding(top = DockMetrics.ContentGap),
    ) { measurables, constraints ->
        val fullWidth = constraints.maxWidth
        val leftSafePx = maxOf(navInsets.getLeft(this, layoutDirection), cutoutInsets.getLeft(this, layoutDirection))
        val rightSafePx = maxOf(navInsets.getRight(this, layoutDirection), cutoutInsets.getRight(this, layoutDirection))
        val horizontalMarginPx = DockMetrics.HorizontalMargin.roundToPx()
        val dockRowMaxWidth = (fullWidth - leftSafePx - rightSafePx - horizontalMarginPx * 2).coerceAtLeast(0)
        val expandedSearchMaxWidth = minOf(dockRowMaxWidth, AdaptiveBreakpoints.ExpandedSearchMaxWidth.roundToPx())
        val expandedSearchStartX = leftSafePx + horizontalMarginPx +
            ((dockRowMaxWidth - expandedSearchMaxWidth) / 2).coerceAtLeast(0)
        val dockHeight = DockMetrics.Height.roundToPx()
        val gap = DOCK_ITEM_GAP.roundToPx()
        val accessoryGap = DOCK_SEARCH_ACCESSORY_GAP.roundToPx()
        val expansion = expansionProvider()
        expandedSearchWidthHolder[0] = expandedSearchMaxWidth.coerceAtLeast(dockHeight)

        val searchMaxWidth = expandedSearchMaxWidth.coerceAtLeast(dockHeight)
        val tabsPlaceable = measurables[0].measure(Constraints(maxWidth = dockRowMaxWidth, maxHeight = dockHeight))
        val searchPlaceable = measurables[1].measure(Constraints(maxWidth = searchMaxWidth, maxHeight = dockHeight))
        val stripProgress = expansion.progressIn(DOCK_SEARCH_ACCESSORY_FADE_IN_START, 1f)
        val showAccessory = isSearchActive || stripProgress > DOCK_ACCESSORY_VISIBILITY_THRESHOLD
        val accessoryWidth = (expandedSearchMaxWidth + horizontalMarginPx * 2).coerceAtMost(fullWidth)
        val accessoryStartX = (expandedSearchStartX - horizontalMarginPx).coerceIn(0, (fullWidth - accessoryWidth).coerceAtLeast(0))
        val accessoryPlaceable = if (showAccessory) {
            measurables[2].measure(Constraints(minWidth = accessoryWidth, maxWidth = accessoryWidth))
        } else {
            null
        }
        val accessorySlotHeight = if (accessoryPlaceable != null && accessoryPlaceable.height > 0) {
            lerp(0, accessoryPlaceable.height + accessoryGap, stripProgress)
        } else {
            0
        }

        val collapsedTotalWidth = (tabsPlaceable.width + gap + dockHeight).coerceAtMost(dockRowMaxWidth)
        val collapsedStartX = leftSafePx + horizontalMarginPx + ((dockRowMaxWidth - collapsedTotalWidth) / 2).coerceAtLeast(0)
        val collapsedSearchX = (collapsedStartX + tabsPlaceable.width + gap)
            .coerceAtMost(leftSafePx + horizontalMarginPx + dockRowMaxWidth - dockHeight)
        val searchX = lerp(collapsedSearchX, expandedSearchStartX, expansion)
        val totalHeight = dockHeight + accessorySlotHeight

        layout(fullWidth, totalHeight) {
            accessoryPlaceable?.placeRelative(accessoryStartX, 0)
            // 先完成 collapsedTotalWidth 测量后再在完全淡出时跳过 placeRelative，释放底部命中区域。
            if (expansion < DOCK_TABS_FADE_OUT_END) {
                tabsPlaceable.placeRelative(
                    collapsedStartX,
                    accessorySlotHeight + (dockHeight - tabsPlaceable.height) / 2,
                )
            }
            searchPlaceable.placeRelative(
                searchX,
                accessorySlotHeight + (dockHeight - searchPlaceable.height) / 2,
            )
        }
    }
}

/**
 * 导航 Tab 药丸：搜索展开时整体向起始侧轻微缩放淡出让位，避免残留多余圆标占用搜索宽度。
 */
@Composable
private fun DockTabsPill(
    selectedTab: MainNavTab,
    isSearchActive: Boolean,
    expansionProvider: () -> Float,
    onTabSelected: (MainNavTab) -> Unit,
    onTabPrewarm: (MainNavTab) -> Unit,
) {
    FloatingDockSurface(
        modifier = Modifier
            .graphicsLayer {
                val progress = expansionProvider().progressIn(0f, DOCK_TABS_FADE_OUT_END)
                alpha = 1f - progress
                val scale = lerp(1f, DOCK_TABS_EXIT_SCALE, progress)
                scaleX = scale
                scaleY = scale
                translationX = -DOCK_TABS_EXIT_SLIDE_DISTANCE.toPx() * progress
                transformOrigin = TransformOrigin(DOCK_TABS_PIVOT_X, 0.5f)
            }
            .then(if (isSearchActive) Modifier.clearAndSetSemantics {} else Modifier),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DOCK_TABS_ITEM_SPACING),
            modifier = Modifier
                .height(DockMetrics.Height)
                .padding(horizontal = DOCK_TABS_HORIZONTAL_PADDING),
        ) {
            MainNavTab.entries.forEach { tab ->
                val tabTitle = stringResource(tab.titleRes)
                val isTabSelected = tab == selectedTab
                ExpressiveDockTabItem(
                    title = tabTitle,
                    isSelected = isTabSelected,
                    onPressDown = { if (!isSearchActive) onTabPrewarm(tab) },
                    onClick = { if (!isSearchActive) onTabSelected(tab) },
                ) { tintProvider, reselectTick ->
                    when (tab) {
                        MainNavTab.Bookshelf -> AnimatedBookshelfIcon(
                            isSelected = isTabSelected,
                            tintProvider = tintProvider,
                            contentDescription = tabTitle,
                            pulseTick = reselectTick,
                        )
                        MainNavTab.History -> AnimatedHistoryIcon(
                            isSelected = isTabSelected,
                            tintProvider = tintProvider,
                            contentDescription = tabTitle,
                            pulseTick = reselectTick,
                        )
                        MainNavTab.Settings -> AnimatedSettingsIcon(
                            isSelected = isTabSelected,
                            tintProvider = tintProvider,
                            contentDescription = tabTitle,
                            pulseTick = reselectTick,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 全宽搜索药丸：收起态为独立圆标搜索按钮；展开态铺满整行，左端图标由搜索平滑切换为返回箭头（一击退出搜索），
 * 右侧保留文本域与过滤结果计数徽章。
 */
@Composable
private fun DockSearchPill(
    isActive: Boolean,
    autoFocusOnOpen: Boolean,
    searchBarState: BookshelfSearchBarState,
    searchActions: DockSearchActions,
    expansionProvider: () -> Float,
    expandedWidthPxProvider: () -> Int,
) {
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val haptic = LocalHapticFeedback.current
    val focusRequester = remember { FocusRequester() }
    val leadingInteractionSource = remember { MutableInteractionSource() }
    val isLeadingPressed by leadingInteractionSource.collectIsPressedAsState()
    val leadingPressScaleState = animateFloatAsState(
        targetValue = if (isLeadingPressed) 0.86f else 1f,
        animationSpec = MotionTokens.SnappyNoBounceFloat,
        label = "dock_search_leading_press",
    )
    val query = searchBarState.query
    val searchLabel = stringResource(R.string.nav_search)
    val closeLabel = stringResource(R.string.search_close)
    val matchCountContentDesc = pluralStringResource(
        R.plurals.search_results_count,
        searchBarState.matchedCount,
        searchBarState.matchedCount,
    )

    var isTextFieldFocused by remember { mutableStateOf(false) }
    val focusProgressState = animateFloatAsState(
        targetValue = if (isActive && isTextFieldFocused) 1f else 0f,
        animationSpec = MotionTokens.SnappyNoBounceFloat,
        label = "dock_search_focus_border",
    )

    var wasActive by remember { mutableStateOf(false) }
    val currentAutoFocusOnOpen by rememberUpdatedState(autoFocusOnOpen)
    LaunchedEffect(isActive) {
        if (isActive) {
            wasActive = true
            if (currentAutoFocusOnOpen) {
                focusRequester.requestFocus()
            }
        } else if (wasActive) {
            wasActive = false
            isTextFieldFocused = false
            focusManager.clearFocus(force = true)
        }
    }

    val searchIconPainter = rememberVectorPainter(Icons.Default.Search)
    val backIconPainter = rememberVectorPainter(Icons.AutoMirrored.Filled.ArrowBack)

    FloatingDockSurface(
        modifier = Modifier.drawWithContent {
            drawContent()
            val expansion = expansionProvider()
            if (expansion > DOCK_SEARCH_BORDER_VISIBILITY_THRESHOLD) {
                val strokePx = DOCK_SEARCH_BORDER_WIDTH.toPx()
                val halfStroke = strokePx / 2f
                val cornerRadius = (size.height - strokePx) / 2f
                val borderColor = lerp(
                    colors.outlineVariant.copy(alpha = DOCK_SEARCH_BORDER_IDLE_ALPHA),
                    colors.primary.copy(alpha = DOCK_SEARCH_BORDER_FOCUSED_ALPHA),
                    focusProgressState.value,
                )
                drawRoundRect(
                    color = borderColor,
                    topLeft = Offset(halfStroke, halfStroke),
                    size = Size(size.width - strokePx, size.height - strokePx),
                    cornerRadius = CornerRadius(cornerRadius, cornerRadius),
                    style = Stroke(width = strokePx),
                    alpha = expansion,
                )
            }
        },
    ) {
        Layout(
            content = {
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .then(
                                if (isActive) {
                                    Modifier.size(DOCK_SEARCH_LEADING_BUTTON_SIZE)
                                } else {
                                    Modifier.fillMaxSize()
                                },
                            )
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = leadingInteractionSource,
                                indication = LocalIndication.current,
                                onClickLabel = if (isActive) closeLabel else searchLabel,
                            ) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (isActive) {
                                    searchActions.onClose()
                                } else {
                                    searchActions.onOpen()
                                }
                            },
                    ) {
                        Icon(
                            painter = searchIconPainter,
                            contentDescription = if (isActive) null else searchLabel,
                            tint = { colors.primary },
                            modifier = Modifier
                                .size(DOCK_SEARCH_ICON_SIZE)
                                .graphicsLayer {
                                    val fade = expansionProvider().progressIn(0f, DOCK_SEARCH_ICON_FADE_OUT_END)
                                    alpha = 1f - fade
                                    val scale = lerp(1f, DOCK_SEARCH_BACK_INITIAL_SCALE, fade) *
                                        leadingPressScaleState.value
                                    scaleX = scale
                                    scaleY = scale
                                },
                        )
                        Icon(
                            painter = backIconPainter,
                            contentDescription = if (isActive) closeLabel else null,
                            tint = { colors.onSurfaceVariant },
                            modifier = Modifier
                                .size(DOCK_SEARCH_BACK_ICON_SIZE)
                                .graphicsLayer {
                                    val progress = expansionProvider().progressIn(DOCK_SEARCH_BACK_FADE_IN_START, 1f)
                                    alpha = progress
                                    val scale = lerp(DOCK_SEARCH_BACK_INITIAL_SCALE, 1f, progress) *
                                        leadingPressScaleState.value
                                    scaleX = scale
                                    scaleY = scale
                                    rotationZ = lerp(DOCK_SEARCH_BACK_INITIAL_ROTATION, 0f, progress)
                                },
                        )
                    }
                }

                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .clipToBounds()
                        .graphicsLayer {
                            val progress = expansionProvider().progressIn(DOCK_SEARCH_INPUT_FADE_IN_START, 1f)
                            alpha = progress
                            translationX = -DOCK_SEARCH_INPUT_SLIDE_DISTANCE.toPx() * (1f - progress)
                        }
                        .then(if (isActive) Modifier else Modifier.clearAndSetSemantics {}),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(DOCK_SEARCH_INPUT_SPACING),
                        modifier = Modifier
                            .layout { measurable, constraints ->
                                val expandedLeadingPx = DOCK_SEARCH_LEADING_EXPANDED_WIDTH.roundToPx()
                                val steadyWidth = (expandedWidthPxProvider() - expandedLeadingPx).coerceAtLeast(0)
                                val placeable = measurable.measure(
                                    Constraints.fixed(steadyWidth, constraints.maxHeight),
                                )
                                layout(constraints.maxWidth, constraints.maxHeight) {
                                    placeable.placeRelative(0, 0)
                                }
                            }
                            .padding(end = DOCK_SEARCH_TRAILING_PADDING),
                    ) {
                        BasicTextField(
                            value = query,
                            onValueChange = searchActions.onQueryChange,
                            enabled = isActive,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                            cursorBrush = SolidColor(colors.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    if (query.isNotBlank()) {
                                        searchActions.onSubmitQuery(query)
                                    }
                                    focusManager.clearFocus()
                                },
                            ),
                            decorationBox = { innerTextField ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (query.isEmpty()) {
                                        Text(
                                            text = stringResource(
                                                searchBarState.filter.scope?.placeholderRes ?: R.string.search_placeholder,
                                            ),
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = colors.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    innerTextField()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(focusRequester)
                                .onFocusChanged { isTextFieldFocused = it.isFocused },
                        )

                        AnimatedVisibility(
                            visible = isActive && searchBarState.isFiltering,
                            enter = fadeIn(MotionTokens.SnappyNoBounceFloat) +
                                scaleIn(initialScale = DOCK_SEARCH_BADGE_SCALE, animationSpec = MotionTokens.SnappyToggleFloat),
                            exit = fadeOut(MotionTokens.SnappyNoBounceFloat) +
                                scaleOut(targetScale = DOCK_SEARCH_BADGE_SCALE, animationSpec = MotionTokens.SnappyNoBounceFloat),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .background(colors.surfaceContainerHigh, PillShape)
                                    .padding(
                                        horizontal = DOCK_SEARCH_BADGE_HORIZONTAL_PADDING,
                                        vertical = DOCK_SEARCH_BADGE_VERTICAL_PADDING,
                                    )
                                    .semantics { contentDescription = matchCountContentDesc },
                            ) {
                                Text(
                                    text = searchBarState.matchedCount.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            },
            modifier = Modifier.layout { measurable, constraints ->
                val capSize = DockMetrics.Height.roundToPx()
                val targetExpandedWidth = expandedWidthPxProvider().coerceAtLeast(capSize)
                val currentWidth = lerp(capSize, targetExpandedWidth, expansionProvider())
                    .coerceIn(capSize, constraints.maxWidth.coerceAtLeast(capSize))
                val placeable = measurable.measure(Constraints.fixed(currentWidth, capSize))
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            },
        ) { measurables, constraints ->
            val currentWidth = constraints.maxWidth
            val height = constraints.maxHeight
            val expandedLeadingWidth = DOCK_SEARCH_LEADING_EXPANDED_WIDTH.roundToPx()
            val leadingWidth = lerp(height, expandedLeadingWidth, expansionProvider())
            val currentInputWindowWidth = (currentWidth - leadingWidth).coerceAtLeast(0)

            val leadingCap = measurables[0].measure(Constraints.fixed(leadingWidth, height))
            val textInput = measurables[1].measure(Constraints.fixed(currentInputWindowWidth, height))

            layout(currentWidth, height) {
                leadingCap.placeRelative(0, 0)
                if (currentInputWindowWidth > 0) {
                    textInput.placeRelative(leadingWidth, 0)
                }
            }
        }
    }
}

/**
 * 搜索框上方悬浮辅助条：提供搜索范围切换、维度高频浏览与匹配联想、多维单选筛选以及最近搜索记录。
 */
@Composable
private fun DockSearchAccessoryStrip(
    isSearchActive: Boolean,
    searchBarState: BookshelfSearchBarState,
    searchActions: DockSearchActions,
    expansionProvider: () -> Float,
) {
    val scrollState = rememberScrollState()
    val queryBlank = searchBarState.query.isBlank()
    val activeScope = searchBarState.filter.scope
    val lockedEntities = searchBarState.filter.entities
    val showTypedSuggestions = !queryBlank && searchBarState.suggestions.isNotEmpty()
    val showBrowseSuggestions = queryBlank && activeScope != null && searchBarState.suggestions.isNotEmpty()
    val showScopes = searchBarState.availableScopes.isNotEmpty() || activeScope != null
    val showFormats = searchBarState.availableFormats.size >= 2 || searchBarState.filter.format != null
    val showOrigins = searchBarState.availableOrigins.size >= 2 || searchBarState.filter.origin != null
    val showHistory = queryBlank && searchBarState.recentQueries.isNotEmpty()
    val removeEntityLabel = stringResource(R.string.search_remove_entity)
    val onSelectSuggestion: (BookshelfSearchSuggestion) -> Unit = { suggestion ->
        searchActions.onAddEntity(BookshelfSearchEntityFilter(suggestion.kind, suggestion.value))
    }

    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DOCK_SEARCH_STRIP_ITEM_SPACING),
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val progress = expansionProvider().progressIn(DOCK_SEARCH_ACCESSORY_FADE_IN_START, 1f)
                    alpha = progress
                    translationY = DOCK_SEARCH_ACCESSORY_SLIDE.toPx() * (1f - progress)
                }
                .then(if (isSearchActive) Modifier else Modifier.clearAndSetSemantics {})
                .horizontalScroll(scrollState)
                .padding(
                    horizontal = DockMetrics.HorizontalMargin,
                    vertical = DOCK_SEARCH_STRIP_VERTICAL_PADDING,
                ),
        ) {
            if (lockedEntities.isNotEmpty()) {
                lockedEntities.forEach { entity ->
                    AperireInputChip(
                        label = entity.value,
                        selected = true,
                        leadingIcon = entity.kind.chipIcon(),
                        surfaceStyle = AperireChipSurfaceStyle.Floating,
                        maxLabelWidth = DOCK_SEARCH_ENTITY_CHIP_MAX_WIDTH,
                        onClick = {},
                        onRemove = { searchActions.onRemoveEntity(entity) },
                        removeContentDescription = removeEntityLabel,
                    )
                }
                DockSearchStripDivider()
            }

            if (showTypedSuggestions) {
                searchBarState.suggestions.forEach { suggestion ->
                    DockSearchSuggestionChip(
                        suggestion = suggestion,
                        onClick = { onSelectSuggestion(suggestion) },
                    )
                }
                DockSearchStripDivider()
            }

            if (showScopes) {
                DockSearchMenuFilterChip(
                    placeholderLabel = stringResource(R.string.search_filter_scope),
                    selectedValue = activeScope,
                    options = mergeActiveOption(searchBarState.availableScopes, activeScope),
                    optionLabel = { stringResource(it.labelRes) },
                    onSelect = searchActions.onSelectScope,
                )
            }

            if (showBrowseSuggestions) {
                DockSearchStripDivider()
                searchBarState.suggestions.forEach { suggestion ->
                    DockSearchSuggestionChip(
                        suggestion = suggestion,
                        onClick = { onSelectSuggestion(suggestion) },
                    )
                }
                DockSearchStripDivider()
            }

            DockSearchMenuFilterChip(
                placeholderLabel = stringResource(R.string.search_filter_status),
                selectedValue = searchBarState.filter.readingStatus,
                options = BookshelfReadingStatusFilter.entries,
                optionLabel = { stringResource(it.labelRes) },
                onSelect = searchActions.onSelectReadingStatus,
            )

            if (showFormats) {
                DockSearchMenuFilterChip(
                    placeholderLabel = stringResource(R.string.search_filter_format),
                    selectedValue = searchBarState.filter.format,
                    options = mergeActiveOption(searchBarState.availableFormats, searchBarState.filter.format),
                    optionLabel = { it.displayName },
                    onSelect = searchActions.onSelectFormat,
                )
            }

            if (showOrigins) {
                DockSearchMenuFilterChip(
                    placeholderLabel = stringResource(R.string.search_filter_origin),
                    selectedValue = searchBarState.filter.origin,
                    options = mergeActiveOption(searchBarState.availableOrigins, searchBarState.filter.origin),
                    optionLabel = { stringResource(it.labelRes) },
                    onSelect = searchActions.onSelectOrigin,
                )
            }

            if (showHistory) {
                DockSearchStripDivider()
                val removeHistoryLabel = stringResource(R.string.search_remove_history)
                searchBarState.recentQueries.forEach { historyQuery ->
                    AperireInputChip(
                        label = historyQuery,
                        leadingIcon = Icons.Default.History,
                        surfaceStyle = AperireChipSurfaceStyle.Floating,
                        maxLabelWidth = DOCK_SEARCH_HISTORY_CHIP_MAX_WIDTH,
                        onClick = { searchActions.onSelectHistory(historyQuery) },
                        onRemove = { searchActions.onRemoveHistory(historyQuery) },
                        removeContentDescription = removeHistoryLabel,
                    )
                }
            }
        }
    }
}

@Composable
private fun <T> DockSearchMenuFilterChip(
    placeholderLabel: String,
    selectedValue: T?,
    options: List<T>,
    optionLabel: @Composable (T) -> String,
    onSelect: (T?) -> Unit,
) {
    AperireMenuFilterChip(
        placeholderLabel = placeholderLabel,
        selectedValue = selectedValue,
        options = options,
        optionLabel = optionLabel,
        onSelect = onSelect,
        surfaceStyle = AperireChipSurfaceStyle.Floating,
        menuDirection = PopoverDirection.Above,
        menuAlignment = PopoverAlignment.Start,
        menuFocusable = false,
    )
}

@Composable
private fun DockSearchSuggestionChip(
    suggestion: BookshelfSearchSuggestion,
    onClick: () -> Unit,
) {
    AperireSuggestionChip(
        label = suggestion.value,
        leadingIcon = suggestion.kind.chipIcon(),
        surfaceStyle = AperireChipSurfaceStyle.Floating,
        maxLabelWidth = DOCK_SEARCH_ENTITY_CHIP_MAX_WIDTH,
        onClick = onClick,
    )
}

@Composable
private fun DockSearchStripDivider() {
    Box(
        modifier = Modifier
            .width(DOCK_SEARCH_DIVIDER_WIDTH)
            .height(DOCK_SEARCH_DIVIDER_HEIGHT)
            .background(
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = DOCK_SEARCH_DIVIDER_ALPHA),
                CircleShape,
            ),
    )
}

private fun <T> mergeActiveOption(
    options: List<T>,
    active: T?,
): List<T> = if (active == null || active in options) options else options + active

private fun BookshelfSearchSuggestionKind.chipIcon(): ImageVector = when (this) {
    BookshelfSearchSuggestionKind.Author -> Icons.Default.Person
    BookshelfSearchSuggestionKind.Illustrator -> Icons.Default.Brush
    BookshelfSearchSuggestionKind.Series -> Icons.AutoMirrored.Filled.MenuBook
    BookshelfSearchSuggestionKind.Subject -> Icons.Default.Tag
}

/** 将进度映射到 `[start, end]` 子区间并做 Hermite smoothstep 插值，用于多层元素的错峰交接。 */
private fun Float.progressIn(start: Float, end: Float): Float {
    val t = ((this - start) / (end - start)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

// endregion