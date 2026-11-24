package com.dollchestra.aperire.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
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
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.AppWarmupCoordinator
import com.dollchestra.aperire.LocalStartupSplashCleared
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.library.BookshelfOriginFilter
import com.dollchestra.aperire.domain.library.BookshelfReadingStatusFilter
import com.dollchestra.aperire.domain.library.BookshelfSearchSuggestion
import com.dollchestra.aperire.domain.library.BookshelfSearchSuggestionKind
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import com.dollchestra.aperire.domain.system.UserAvatar
import com.dollchestra.aperire.domain.system.WebDavConfig
import com.dollchestra.aperire.ui.components.import.CloudDownloadTopBarAction
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.kit.DockMetrics
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveDockTabItem
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveToggleIconButton
import com.dollchestra.aperire.ui.designsystem.kit.FloatingDockSurface
import com.dollchestra.aperire.ui.designsystem.kit.rememberDockScrollToTopController
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import com.dollchestra.aperire.ui.library.BookshelfScreen
import com.dollchestra.aperire.ui.library.BookshelfSearchBarState
import com.dollchestra.aperire.ui.library.BookshelfViewModel
import com.dollchestra.aperire.ui.library.HistoryScreen
import com.dollchestra.aperire.ui.library.HistoryViewModel
import com.dollchestra.aperire.ui.navigation.LocalCoverAnchorVisibleProvider
import com.dollchestra.aperire.ui.navigation.MainNavAction
import com.dollchestra.aperire.ui.navigation.PageLayerTransform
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
import kotlinx.coroutines.launch

private const val PEER_TAB_DURATION_MS = 300
private const val PEER_EXIT_DURATION_MS = 160f
private const val PEER_ENTER_SHIFT_RATIO = 0.22f
private const val PEER_EXIT_SHIFT_RATIO = 0.10f
private const val DOCK_TABS_FADE_OUT_END = 0.52f
private const val DOCK_TABS_COLLAPSE_SCALE = 0.90f
private const val DOCK_TABS_PIVOT_X = 0.18f
private const val DOCK_COLLAPSED_FADE_IN_START = 0.24f
private const val DOCK_COLLAPSED_INITIAL_SCALE = 0.84f
private const val DOCK_SEARCH_INPUT_FADE_IN_START = 0.25f
private const val DOCK_SEARCH_CLOSE_FADE_IN_START = 0.32f
private const val DOCK_SEARCH_CLOSE_INITIAL_SCALE = 0.76f
private const val DOCK_SEARCH_CLOSE_INITIAL_ROTATION = -45f
private const val DOCK_SEARCH_ICON_ACTIVE_SCALE = 0.90f
private const val DOCK_SEARCH_BACK_DAMPING = 0.42f
private const val DOCK_SEARCH_ACCESSORY_FADE_IN_START = 0.18f
private val DOCK_ITEM_GAP = 10.dp
private val DOCK_TABS_HORIZONTAL_PADDING = 6.dp
private val DOCK_SEARCH_INPUT_SLIDE_DISTANCE = 10.dp
private val DOCK_SEARCH_LEADING_EXPANDED_WIDTH = 46.dp
private val DOCK_SEARCH_TRAILING_BUTTON_SIZE = 40.dp
private val DOCK_SEARCH_CLEAR_BACKDROP_SIZE = 32.dp
private val DOCK_SEARCH_ACCESSORY_HEIGHT = 34.dp
private val DOCK_SEARCH_ACCESSORY_GAP = 8.dp
private val DOCK_SEARCH_ACCESSORY_SLIDE = 10.dp

@Immutable
data class DockSearchActions(
    val onOpen: () -> Unit = {},
    val onClose: () -> Unit = {},
    val onQueryChange: (String) -> Unit = {},
    val onSubmitQuery: (String) -> Unit = {},
    val onToggleReadingStatus: (BookshelfReadingStatusFilter) -> Unit = {},
    val onToggleFormat: (BookFormat) -> Unit = {},
    val onToggleOrigin: (BookshelfOriginFilter) -> Unit = {},
    val onClearFilters: () -> Unit = {},
    val onApplySuggestion: (String) -> Unit = {},
    val onSelectHistory: (String) -> Unit = {},
    val onRemoveHistory: (String) -> Unit = {},
)

/**
 * 主界面底部主导航分类项。
 */
enum class MainNavTab(
    @get:StringRes val titleRes: Int,
    val icon: ImageVector,
) {
    Bookshelf(R.string.nav_bookshelf, Icons.AutoMirrored.Filled.MenuBook),
    History(R.string.nav_history, Icons.Default.History),
    Settings(R.string.nav_settings, Icons.Default.Settings),
}

/**
 * 主界面返回导航动作目标。
 */
enum class MainBackAction {
    CloseSearch,
    NavigateToBookshelf,
    PassThrough,
}

/**
 * 主界面返回优先级与舞台调度策略状态机。
 */
data class MainBackNavigationPolicy(
    val selectedTab: MainNavTab = MainNavTab.Bookshelf,
    val isSearchOpen: Boolean = false,
    val isTopActive: Boolean = true,
    val gestureOffset: Float = 0f,
    val isPredictiveCancelPending: Boolean = false,
) {
    val isSearchBackEnabled: Boolean
        get() = isTopActive && isSearchOpen

    val isTabBackEnabled: Boolean
        get() = isTopActive && !isSearchOpen && selectedTab != MainNavTab.Bookshelf

    fun resolveBackAction(): MainBackAction = when {
        !isTopActive -> MainBackAction.PassThrough
        isSearchOpen -> MainBackAction.CloseSearch
        selectedTab != MainNavTab.Bookshelf -> MainBackAction.NavigateToBookshelf
        else -> MainBackAction.PassThrough
    }

    fun handleBack(): MainBackNavigationPolicy = when (resolveBackAction()) {
        MainBackAction.CloseSearch -> copy(isSearchOpen = false)
        MainBackAction.NavigateToBookshelf -> copy(
            selectedTab = MainNavTab.Bookshelf,
            gestureOffset = 0f,
            isPredictiveCancelPending = false,
        )
        MainBackAction.PassThrough -> this
    }

    fun onTabSelected(targetTab: MainNavTab): MainBackNavigationPolicy = copy(
        selectedTab = targetTab,
        gestureOffset = 0f,
        isPredictiveCancelPending = false,
    )

    fun onGestureProgress(offset: Float): MainBackNavigationPolicy = copy(
        gestureOffset = offset,
        isPredictiveCancelPending = false,
    )

    fun onGestureCancel(): MainBackNavigationPolicy = copy(
        isPredictiveCancelPending = true,
    )

    fun resetGestureOffset(): MainBackNavigationPolicy = copy(
        gestureOffset = 0f,
        isPredictiveCancelPending = false,
    )
}

/**
 * 应用主界面（Stateful 容器层）。
 *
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
    val searchBarState by bookshelfViewModel.searchBarState.collectAsState()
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
    val windowInfo = LocalWindowInfo.current
    val fallbackSize = remember(windowInfo) {
        IntSize(windowInfo.containerSize.width, windowInfo.containerSize.height)
    }
    val tabStageController = rememberAospStageTransitionController()
    val peerTabController = rememberPeerTabTransitionController()

    val currentIsTopActiveProvider by rememberUpdatedState(isTopActiveProvider)
    val backPolicy by remember {
        derivedStateOf {
            MainBackNavigationPolicy(
                selectedTab = selectedTab,
                isSearchOpen = isSearchActive,
                isTopActive = currentIsTopActiveProvider(),
            )
        }
    }
    var searchBackProgress by remember { mutableFloatStateOf(0f) }
    val onSearchClose: () -> Unit = remember(bookshelfViewModel) {
        {
            searchBackProgress = 0f
            isSearchActive = false
            bookshelfViewModel.clearSearch()
        }
    }

    PredictiveBackHandler(enabled = backPolicy.isSearchBackEnabled) { progress ->
        try {
            progress.collect { backEvent ->
                searchBackProgress = backEvent.progress
            }
            onSearchClose()
        } catch (e: CancellationException) {
            searchBackProgress = 0f
        }
    }

    PredictiveBackHandler(enabled = backPolicy.isTabBackEnabled) { progress ->
        peerTabController.completeNow()
        tabStageController.completePendingCloseNow()
        if (tabStageController.isPredictiveActive) {
            tabStageController.reset()
        }
        val closingTab = selectedTab
        val effectiveSize = if (containerSize.width > 0 && containerSize.height > 0) containerSize else fallbackSize
        tabStageController.collectPredictiveBackGesture(
            progressFlow = progress,
            enteringBottomKey = MainNavTab.Bookshelf.name,
            closingTopKey = closingTab.name,
            size = effectiveSize,
            density = density,
            cornerRadius = currentView.windowCornerRadius(),
            darkTheme = isDarkTheme,
            onCommitted = { selectedTab = MainNavTab.Bookshelf },
            onClickFallback = { selectedTab = MainNavTab.Bookshelf },
        )
    }

    val googleAccountStore = remember(context) { AppDataRegistry.googleAccountStore(context.applicationContext) }
    val webDavConfigStore = remember(context) { AppDataRegistry.webDavConfigStore(context.applicationContext) }
    val userAvatarRepository = remember(context) { AppDataRegistry.userAvatarRepository(context.applicationContext) }
    val googleProfile by googleAccountStore.profileFlow.collectAsStateWithLifecycle(initialValue = GoogleAccountProfile())
    val webDavConfig by webDavConfigStore.configFlow.collectAsStateWithLifecycle(initialValue = WebDavConfig())
    val userAvatar by userAvatarRepository.avatarFlow.collectAsStateWithLifecycle(initialValue = UserAvatar.DEFAULT)
    val tabSaveableStateHolder = rememberSaveableStateHolder()

    val appearanceStore = remember(context) { AppDataRegistry.appearanceSettingsStore(context.applicationContext) }
    val currentDarkMode by rememberUpdatedState(appearanceSettings.darkMode)
    val onOpenCloudDownloads: () -> Unit = remember(onAction, focusManager) {
        {
            focusManager.clearFocus()
            onAction(MainNavAction.OpenCloudDownloads)
        }
    }
    val onToggleTheme: () -> Unit = remember(appearanceStore, coroutineScope) {
        {
            coroutineScope.launch {
                appearanceStore.updateDarkMode(currentDarkMode.next())
            }
        }
    }
    val themeToggleAction: @Composable RowScope.() -> Unit = remember(onToggleTheme, onOpenCloudDownloads) {
        {
            CloudDownloadTopBarAction(
                onClick = onOpenCloudDownloads,
            )
            ThemeModeIconButton(
                darkMode = currentDarkMode,
                onToggle = onToggleTheme,
            )
        }
    }
    val settingsTopBarActions: @Composable RowScope.() -> Unit = remember(onToggleTheme, onOpenCloudDownloads) {
        {
            CloudDownloadTopBarAction(
                onClick = onOpenCloudDownloads,
                alwaysVisible = true,
            )
            ThemeModeIconButton(
                darkMode = currentDarkMode,
                onToggle = onToggleTheme,
            )
        }
    }

    val currentIsRtl by rememberUpdatedState(isRtl)
    val currentFallbackSize by rememberUpdatedState(fallbackSize)
    val onTabPrewarm: (MainNavTab) -> Unit = remember {
        { tab ->
            if (tab !in mountedTabs) {
                mountedTabs = mountedTabs + tab
            }
        }
    }
    val onTabSelected = remember(tabStageController, peerTabController) {
        { targetTab: MainNavTab ->
            if (targetTab !in mountedTabs) {
                mountedTabs = mountedTabs + targetTab
            }
            tabStageController.completePendingCloseNow()
            if (tabStageController.isPredictiveActive) {
                tabStageController.reset()
            }
            peerTabController.completeNow()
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
    val searchActions = remember(onTabSelected, onSearchClose, bookshelfViewModel) {
        DockSearchActions(
            onOpen = {
                bookshelfViewModel.setActiveGroup(null)
                if (selectedTab != MainNavTab.Bookshelf) {
                    onTabSelected(MainNavTab.Bookshelf)
                }
                isSearchActive = true
            },
            onClose = onSearchClose,
            onQueryChange = { bookshelfViewModel.updateSearchQuery(it) },
            onSubmitQuery = { bookshelfViewModel.recordSearchHistory(it) },
            onToggleReadingStatus = { bookshelfViewModel.toggleReadingStatusFilter(it) },
            onToggleFormat = { bookshelfViewModel.toggleFormatFilter(it) },
            onToggleOrigin = { bookshelfViewModel.toggleOriginFilter(it) },
            onClearFilters = { bookshelfViewModel.clearSearchFilters() },
            onApplySuggestion = { suggestion ->
                bookshelfViewModel.updateSearchQuery(suggestion)
                bookshelfViewModel.recordSearchHistory(suggestion)
            },
            onSelectHistory = { historyQuery ->
                bookshelfViewModel.updateSearchQuery(historyQuery)
                bookshelfViewModel.recordSearchHistory(historyQuery)
            },
            onRemoveHistory = { bookshelfViewModel.removeRecentSearchQuery(it) },
        )
    }
    val onOpenBook = remember(onAction, focusManager, bookshelfViewModel) {
        { bookId: Long, chapter: Int?, cover: Boolean ->
            if (isSearchActive && currentSearchQuery.isNotBlank()) {
                bookshelfViewModel.recordSearchHistory(currentSearchQuery)
            }
            focusManager.clearFocus()
            onAction(MainNavAction.OpenBook(bookId, chapter, cover))
        }
    }
    val onPrewarmBook = remember(onAction) {
        { bookId: Long, isOpeningAsCover: Boolean ->
            onAction(MainNavAction.PrewarmBook(bookId, isOpeningAsCover))
        }
    }
    val onOpenBookDetail = remember(onAction, focusManager, bookshelfViewModel) {
        { bookId: Long ->
            if (isSearchActive && currentSearchQuery.isNotBlank()) {
                bookshelfViewModel.recordSearchHistory(currentSearchQuery)
            }
            focusManager.clearFocus()
            onAction(MainNavAction.OpenBookDetail(bookId))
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
    val isBookshelfTopActiveProvider: () -> Boolean = remember {
        { currentIsTopActiveProvider() && selectedTab == MainNavTab.Bookshelf }
    }

    MainScreenContent(
        selectedTab = selectedTab,
        isSearchActive = isSearchActive,
        searchBarState = searchBarState,
        searchActions = searchActions,
        onTabSelected = onTabSelected,
        onTabPrewarm = onTabPrewarm,
        searchBackProgressProvider = { searchBackProgress },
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
                            tabSaveableStateHolder.SaveableStateProvider(tab.name) {
                                when (tab) {
                                    MainNavTab.Bookshelf -> BookshelfScreen(
                                        viewModel = bookshelfViewModel,
                                        onOpenBook = onOpenBook,
                                        onPrewarmBook = onPrewarmBook,
                                        onOpenBookDetail = onOpenBookDetail,
                                        onNavigateToImport = onNavigateToImport,
                                        onNavigateToBookManagement = onNavigateToBookManagement,
                                        onNavigateToCategoryManagement = onNavigateToCategoryManagement,
                                        actions = themeToggleAction,
                                        isTopActiveProvider = isBookshelfTopActiveProvider,
                                        onInitialRevealComplete = onBookshelfInitialRevealComplete,
                                        scrollToTopController = bookshelfScrollToTopController,
                                    )
                                    MainNavTab.History -> HistoryScreen(
                                        viewModel = historyViewModel,
                                        onOpenBook = onOpenBook,
                                        onPrewarmBook = onPrewarmBook,
                                        onOpenBookDetail = onOpenBookDetail,
                                        onOpenStats = onOpenStats,
                                        actions = themeToggleAction,
                                        isAmbientActive = selectedTab == MainNavTab.History && currentIsTopActiveProvider(),
                                        scrollToTopController = historyScrollToTopController,
                                    )
                                    MainNavTab.Settings -> SettingsScreen(
                                        googleProfile = googleProfile,
                                        webDavConfig = webDavConfig,
                                        userAvatar = userAvatar,
                                        onNavigateToCategory = onNavigateToSettingsCategory,
                                        onAccountClick = onAccountClick,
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
    searchBackProgressProvider: () -> Float = { 0f },
    mainScreenAlphaProvider: () -> Float = { 1f },
    navBarHideProgressProvider: () -> Float = { 0f },
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = mainScreenAlphaProvider().coerceIn(0f, 1f)
            }
            .background(MaterialTheme.colorScheme.canvasContainer),
    ) {
        content()

        val navBarModifier = Modifier
            .align(Alignment.BottomCenter)
            .zIndex(10f)
            .graphicsLayer {
                val p = navBarHideProgressProvider().coerceIn(0f, 1f)
                alpha = 1f - p
                translationY = (size.height / 3f) * p
            }

        MainFloatingNavBar(
            selectedTab = selectedTab,
            isSearchActive = isSearchActive,
            searchBarState = searchBarState,
            searchActions = searchActions,
            onTabSelected = onTabSelected,
            onTabPrewarm = onTabPrewarm,
            searchBackProgressProvider = searchBackProgressProvider,
            modifier = navBarModifier,
        )
    }
}

/**
 * 主界面悬浮导航条：左侧为 Tab 药丸，右侧为可展开搜索药丸，展开态上方浮出快捷筛选/搜索历史条。
 *
 * 全部几何宽度与分层过渡由单一弹簧进度 `expansion`（0 = 导航态，1 = 搜索态）驱动，且仅在 Layout / Draw 阶段求值：
 * Tab 药丸向起始侧收缩为书架圆标，搜索框同步向末端铺满，上方辅助胶囊条向上生长不牵动底座纵向位置；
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
                onCollapse = searchActions.onClose,
            )
            DockSearchPill(
                isActive = isSearchActive,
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
        val horizontalMarginPx = DockMetrics.HorizontalMargin.roundToPx()
        val dockRowMaxWidth = (fullWidth - horizontalMarginPx * 2).coerceAtLeast(0)
        val dockHeight = DockMetrics.Height.roundToPx()
        val gap = DOCK_ITEM_GAP.roundToPx()
        val accessoryGap = DOCK_SEARCH_ACCESSORY_GAP.roundToPx()
        expandedSearchWidthHolder[0] = (dockRowMaxWidth - dockHeight - gap).coerceAtLeast(dockHeight)

        val tabsPlaceable = measurables[0].measure(Constraints(maxWidth = dockRowMaxWidth, maxHeight = dockHeight))
        val searchPlaceable = measurables[1].measure(Constraints(maxWidth = dockRowMaxWidth, maxHeight = dockHeight))
        val stripProgress = expansionProvider().progressIn(DOCK_SEARCH_ACCESSORY_FADE_IN_START, 1f)
        val showAccessory = isSearchActive || stripProgress > 0.001f
        val accessoryPlaceable = if (showAccessory) {
            measurables[2].measure(Constraints(minWidth = fullWidth, maxWidth = fullWidth))
        } else {
            null
        }
        val accessorySlotHeight = if (accessoryPlaceable != null && accessoryPlaceable.height > 0) {
            lerp(0, accessoryPlaceable.height + accessoryGap, stripProgress)
        } else {
            0
        }

        val totalWidth = (tabsPlaceable.width + gap + searchPlaceable.width).coerceAtMost(dockRowMaxWidth)
        val startX = horizontalMarginPx + ((dockRowMaxWidth - totalWidth) / 2).coerceAtLeast(0)
        val totalHeight = dockHeight + accessorySlotHeight
        val dockTop = accessorySlotHeight

        layout(fullWidth, totalHeight) {
            accessoryPlaceable?.placeRelative(0, 0)
            tabsPlaceable.placeRelative(startX, dockTop + (dockHeight - tabsPlaceable.height) / 2)
            searchPlaceable.placeRelative(
                startX + tabsPlaceable.width + gap,
                dockTop + (dockHeight - searchPlaceable.height) / 2,
            )
        }
    }
}

/**
 * Tab 行按自然宽度测量后以首位书架图标为轴心向内聚拢淡出，药丸宽度同步收敛至圆形直径，
 * 与原位浮现的书架圆标无缝交接。
 */
@Composable
private fun DockTabsPill(
    selectedTab: MainNavTab,
    isSearchActive: Boolean,
    expansionProvider: () -> Float,
    onTabSelected: (MainNavTab) -> Unit,
    onTabPrewarm: (MainNavTab) -> Unit,
    onCollapse: () -> Unit,
) {
    FloatingDockSurface {
        Layout(
            content = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .graphicsLayer {
                            val progress = expansionProvider().progressIn(0f, DOCK_TABS_FADE_OUT_END)
                            alpha = 1f - progress
                            val scale = lerp(1f, DOCK_TABS_COLLAPSE_SCALE, progress)
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(DOCK_TABS_PIVOT_X, 0.5f)
                        }
                        .then(if (isSearchActive) Modifier.clearAndSetSemantics {} else Modifier),
                ) {
                    MainNavTab.entries.forEach { tab ->
                        ExpressiveDockTabItem(
                            icon = tab.icon,
                            title = stringResource(tab.titleRes),
                            isSelected = tab == selectedTab,
                            onPressDown = { if (!isSearchActive) onTabPrewarm(tab) },
                            onClick = { if (!isSearchActive) onTabSelected(tab) },
                        )
                    }
                }
                DockCollapsedTab(
                    tab = MainNavTab.Bookshelf,
                    enabled = isSearchActive,
                    onClick = onCollapse,
                    modifier = Modifier.graphicsLayer {
                        val progress = expansionProvider().progressIn(DOCK_COLLAPSED_FADE_IN_START, 1f)
                        alpha = progress
                        val scale = lerp(DOCK_COLLAPSED_INITIAL_SCALE, 1f, progress)
                        scaleX = scale
                        scaleY = scale
                    },
                )
            },
        ) { measurables, constraints ->
            val height = constraints.maxHeight
            val horizontalPadding = DOCK_TABS_HORIZONTAL_PADDING.roundToPx()
            val tabs = measurables[0].measure(Constraints(maxHeight = height))
            val collapsed = measurables[1].measure(Constraints.fixed(height, height))
            val naturalWidth = (tabs.width + horizontalPadding * 2).coerceAtLeast(height)
            val width = lerp(naturalWidth, height, expansionProvider()).coerceIn(height, constraints.maxWidth)
            layout(width, height) {
                tabs.placeRelative(horizontalPadding, (height - tabs.height) / 2)
                collapsed.placeRelative(0, 0)
            }
        }
    }
}

/**
 * 搜索药丸：收起态为独立圆标按钮；展开态左端搜索图标转为无涟漪前置视觉锚点并收紧间距，
 * 中段文本域恒以最终展开宽度测量并按当前视口裁切揭示，右端圆帽区分清除与关闭视觉层级。
 */
@Composable
private fun DockSearchPill(
    isActive: Boolean,
    searchBarState: BookshelfSearchBarState,
    searchActions: DockSearchActions,
    expansionProvider: () -> Float,
    expandedWidthPxProvider: () -> Int,
) {
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val haptic = LocalHapticFeedback.current
    val focusRequester = remember { FocusRequester() }
    val collapsedInteractionSource = remember { MutableInteractionSource() }
    val activeInteractionSource = remember { MutableInteractionSource() }
    val query = searchBarState.query
    val hasActiveFilter = searchBarState.filter.isActive
    val hasClearableContent = query.isNotEmpty() || hasActiveFilter
    val searchLabel = stringResource(R.string.nav_search)
    val trailingActionLabel = stringResource(
        when {
            query.isNotEmpty() -> R.string.search_clear
            hasActiveFilter -> R.string.search_clear_filters
            else -> R.string.search_close
        },
    )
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
    LaunchedEffect(isActive) {
        if (isActive) {
            wasActive = true
            focusRequester.requestFocus()
        } else if (wasActive) {
            wasActive = false
            isTextFieldFocused = false
            focusManager.clearFocus(force = true)
        }
    }

    val searchIconPainter = rememberVectorPainter(Icons.Default.Search)

    FloatingDockSurface(
        modifier = Modifier.drawWithContent {
            drawContent()
            val expansion = expansionProvider()
            if (expansion > 0.01f) {
                val strokePx = 1.dp.toPx()
                val halfStroke = strokePx / 2f
                val cornerRadius = (size.height - strokePx) / 2f
                val borderColor = lerp(
                    colors.outlineVariant.copy(alpha = 0.48f),
                    colors.primary.copy(alpha = 0.42f),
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
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .then(
                            if (isActive) {
                                Modifier
                                    .clickable(
                                        interactionSource = activeInteractionSource,
                                        indication = null,
                                    ) {
                                        focusRequester.requestFocus()
                                        keyboardController?.show()
                                    }
                                    .clearAndSetSemantics {}
                            } else {
                                Modifier
                                    .clip(CircleShape)
                                    .clickable(
                                        interactionSource = collapsedInteractionSource,
                                        indication = LocalIndication.current,
                                        onClickLabel = searchLabel,
                                    ) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        searchActions.onOpen()
                                    }
                            },
                        ),
                ) {
                    Icon(
                        painter = searchIconPainter,
                        contentDescription = if (isActive) null else searchLabel,
                        tint = { lerp(colors.primary, colors.onSurfaceVariant, expansionProvider()) },
                        modifier = Modifier
                            .size(24.dp)
                            .graphicsLayer {
                                val scale = lerp(1f, DOCK_SEARCH_ICON_ACTIVE_SCALE, expansionProvider())
                                scaleX = scale
                                scaleY = scale
                            },
                    )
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
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.layout { measurable, constraints ->
                            val expandedLeadingPx = DOCK_SEARCH_LEADING_EXPANDED_WIDTH.roundToPx()
                            val steadyWidth = (expandedWidthPxProvider() - expandedLeadingPx - constraints.maxHeight)
                                .coerceAtLeast(0)
                            val placeable = measurable.measure(
                                Constraints.fixed(steadyWidth, constraints.maxHeight),
                            )
                            layout(constraints.maxWidth, constraints.maxHeight) {
                                placeable.placeRelative(0, 0)
                            }
                        },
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
                                            text = stringResource(R.string.search_placeholder),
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
                                scaleIn(initialScale = 0.85f, animationSpec = MotionTokens.SnappyToggleFloat),
                            exit = fadeOut(MotionTokens.SnappyNoBounceFloat) +
                                scaleOut(targetScale = 0.85f, animationSpec = MotionTokens.SnappyNoBounceFloat),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .background(colors.surfaceContainerHigh, PillShape)
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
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

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(DockMetrics.Height)
                        .graphicsLayer {
                            val progress = expansionProvider().progressIn(DOCK_SEARCH_CLOSE_FADE_IN_START, 1f)
                            alpha = progress
                            val scale = lerp(DOCK_SEARCH_CLOSE_INITIAL_SCALE, 1f, progress)
                            scaleX = scale
                            scaleY = scale
                            rotationZ = lerp(DOCK_SEARCH_CLOSE_INITIAL_ROTATION, 0f, progress)
                        },
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(DOCK_SEARCH_TRAILING_BUTTON_SIZE)
                            .clip(CircleShape)
                            .then(
                                if (isActive) {
                                    Modifier.clickable(onClickLabel = trailingActionLabel) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        when {
                                            query.isNotEmpty() -> {
                                                searchActions.onQueryChange("")
                                                focusRequester.requestFocus()
                                                keyboardController?.show()
                                            }
                                            hasActiveFilter -> searchActions.onClearFilters()
                                            else -> searchActions.onClose()
                                        }
                                    }
                                } else {
                                    Modifier.clearAndSetSemantics {}
                                },
                            ),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(DOCK_SEARCH_CLEAR_BACKDROP_SIZE)
                                .then(
                                    if (hasClearableContent) {
                                        Modifier.background(colors.surfaceContainerHigh, CircleShape)
                                    } else {
                                        Modifier
                                    },
                                ),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = trailingActionLabel,
                                tint = if (hasClearableContent) colors.onSurface else colors.onSurfaceVariant,
                                modifier = Modifier.size(if (hasClearableContent) 18.dp else 20.dp),
                            )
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
            val capSize = height
            val expandedLeadingWidth = DOCK_SEARCH_LEADING_EXPANDED_WIDTH.roundToPx()
            val leadingWidth = lerp(capSize, expandedLeadingWidth, expansionProvider())
            val currentInputWindowWidth = (currentWidth - leadingWidth - capSize).coerceAtLeast(0)

            val searchCap = measurables[0].measure(Constraints.fixed(leadingWidth, height))
            val textInput = measurables[1].measure(Constraints.fixed(currentInputWindowWidth, height))
            val closeCap = measurables[2].measure(Constraints.fixed(capSize, height))

            layout(currentWidth, height) {
                searchCap.placeRelative(0, 0)
                if (currentInputWindowWidth > 0) {
                    textInput.placeRelative(leadingWidth, 0)
                }
                closeCap.placeRelative(currentWidth - capSize, 0)
            }
        }
    }
}

/**
 * 搜索框上方悬浮辅助条：在输入为空时提供快捷筛选与最近搜索记录，输入非空时前置展示作者/系列联想并可组合筛选。
 */
@Composable
private fun DockSearchAccessoryStrip(
    isSearchActive: Boolean,
    searchBarState: BookshelfSearchBarState,
    searchActions: DockSearchActions,
    expansionProvider: () -> Float,
) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val scrollState = rememberScrollState()
    val queryBlank = searchBarState.query.isBlank()
    val showSuggestions = !queryBlank && searchBarState.suggestions.isNotEmpty()
    val showFormats = searchBarState.availableFormats.size >= 2 || searchBarState.filter.format != null
    val showOrigins = searchBarState.hasCloudBooks || searchBarState.filter.origin != null
    val showHistory = queryBlank && searchBarState.recentQueries.isNotEmpty()

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val progress = expansionProvider().progressIn(DOCK_SEARCH_ACCESSORY_FADE_IN_START, 1f)
                alpha = progress
                translationY = DOCK_SEARCH_ACCESSORY_SLIDE.toPx() * (1f - progress)
            }
            .then(if (isSearchActive) Modifier else Modifier.clearAndSetSemantics {})
            .horizontalScroll(scrollState)
            .padding(horizontal = DockMetrics.HorizontalMargin),
    ) {
        if (showSuggestions) {
            searchBarState.suggestions.forEach { suggestion ->
                DockSearchChip(
                    label = suggestion.value,
                    selected = false,
                    leadingIcon = when (suggestion.kind) {
                        BookshelfSearchSuggestionKind.Author -> Icons.Default.Person
                        BookshelfSearchSuggestionKind.Series -> Icons.AutoMirrored.Filled.MenuBook
                    },
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        searchActions.onApplySuggestion(suggestion.value)
                    },
                )
            }
            DockSearchStripDivider()
        }

        BookshelfReadingStatusFilter.entries.forEach { status ->
            val selected = searchBarState.filter.readingStatus == status
            DockSearchChip(
                label = stringResource(status.labelRes),
                selected = selected,
                leadingIcon = if (selected) Icons.Default.Check else null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    searchActions.onToggleReadingStatus(status)
                },
            )
        }

        if (showFormats) {
            val formatsToShow = buildList {
                addAll(searchBarState.availableFormats)
                searchBarState.filter.format?.let { active ->
                    if (active !in this) add(active)
                }
            }
            formatsToShow.forEach { format ->
                val selected = searchBarState.filter.format == format
                DockSearchChip(
                    label = format.displayName,
                    selected = selected,
                    leadingIcon = if (selected) Icons.Default.Check else null,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        searchActions.onToggleFormat(format)
                    },
                )
            }
        }

        if (showOrigins) {
            BookshelfOriginFilter.entries.forEach { origin ->
                val selected = searchBarState.filter.origin == origin
                DockSearchChip(
                    label = stringResource(origin.labelRes),
                    selected = selected,
                    leadingIcon = if (selected) Icons.Default.Check else null,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        searchActions.onToggleOrigin(origin)
                    },
                )
            }
        }

        if (showHistory) {
            DockSearchStripDivider()
            val removeHistoryLabel = stringResource(R.string.search_remove_history)
            searchBarState.recentQueries.forEach { historyQuery ->
                DockSearchHistoryChip(
                    query = historyQuery,
                    removeContentDescription = removeHistoryLabel,
                    onSelect = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        searchActions.onSelectHistory(historyQuery)
                    },
                    onRemove = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        searchActions.onRemoveHistory(historyQuery)
                    },
                )
            }
        }
    }
}

@Composable
private fun DockSearchStripDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(16.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), CircleShape),
    )
}

@Composable
private fun DockSearchChip(
    label: String,
    selected: Boolean,
    leadingIcon: ImageVector?,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val containerColor = if (selected) colors.secondaryContainer else colors.surfaceContainerHighest
    val contentColor = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant
    val border = if (selected) {
        null
    } else {
        BorderStroke(0.5.dp, colors.outlineVariant.copy(alpha = 0.55f))
    }

    Surface(
        shape = PillShape,
        color = containerColor,
        contentColor = contentColor,
        border = border,
        modifier = Modifier
            .height(DOCK_SEARCH_ACCESSORY_HEIGHT)
            .aperireDropShadow(shape = PillShape, level = AperireShadowLevel.Panel)
            .clip(PillShape)
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(
                start = if (leadingIcon != null) 10.dp else 13.dp,
                end = 13.dp,
            ),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 160.dp),
            )
        }
    }
}

@Composable
private fun DockSearchHistoryChip(
    query: String,
    removeContentDescription: String,
    onSelect: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = PillShape,
        color = colors.surfaceContainerHighest,
        contentColor = colors.onSurfaceVariant,
        border = BorderStroke(0.5.dp, colors.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier
            .height(DOCK_SEARCH_ACCESSORY_HEIGHT)
            .aperireDropShadow(shape = PillShape, level = AperireShadowLevel.Panel)
            .clip(PillShape)
            .clickable(onClick = onSelect),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(start = 10.dp, end = 4.dp),
        ) {
            Icon(
                imageVector = Icons.Default.History,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = query,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 140.dp),
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .clickable(onClickLabel = removeContentDescription, onClick = onRemove),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = removeContentDescription,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun DockCollapsedTab(
    tab: MainNavTab,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val closeLabel = stringResource(R.string.search_close)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(DockMetrics.Height)
            .clip(CircleShape)
            .then(
                if (enabled) {
                    Modifier.clickable(onClickLabel = closeLabel) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick()
                    }
                } else {
                    Modifier.clearAndSetSemantics {}
                },
            ),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
        ) {
            Icon(
                imageVector = tab.icon,
                contentDescription = stringResource(tab.titleRes),
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/** 将进度映射到 `[start, end]` 子区间并做 Hermite smoothstep 插值，用于多层元素的错峰交接。 */
private fun Float.progressIn(start: Float, end: Float): Float {
    val t = ((this - start) / (end - start)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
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
            } catch (e: CancellationException) {
                // 协程被取消时由外部触发者管理状态，防止旧任务清理新任务状态
            }
        }
    }
}

@Composable
private fun ThemeModeIconButton(
    darkMode: DarkModePreference,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val icon = when (darkMode) {
        DarkModePreference.System -> Icons.Default.BrightnessAuto
        DarkModePreference.Light -> Icons.Default.LightMode
        DarkModePreference.Dark -> Icons.Default.DarkMode
    }
    val tooltipText = stringResource(
        R.string.appearance_theme_mode_toggle,
        stringResource(darkMode.labelRes)
    )

    ExpressiveToggleIconButton(
        icon = icon,
        contentDescription = tooltipText,
        onClick = onToggle,
        modifier = modifier,
        tooltip = tooltipText
    )
}

@Composable
internal fun rememberPeerTabTransitionController(): PeerTabTransitionController {
    val scope = rememberCoroutineScope()
    return remember(scope) { PeerTabTransitionController(scope) }
}

@Preview(name = "Main Screen Shell Preview", showBackground = true)
@Composable
private fun MainScreenContentPreview() {
    AperireTheme {
        MainScreenContent(
            selectedTab = MainNavTab.Bookshelf,
            isSearchActive = false,
            searchBarState = BookshelfSearchBarState(),
            searchActions = DockSearchActions(),
            onTabSelected = {},
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Bookshelf Preview Placeholder",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Preview(name = "Main Floating Nav Bar Preview", showBackground = true)
@Composable
private fun MainFloatingNavBarPreview() {
    AperireTheme {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            MainFloatingNavBar(
                selectedTab = MainNavTab.Bookshelf,
                isSearchActive = false,
                searchBarState = BookshelfSearchBarState(),
                searchActions = DockSearchActions(),
                onTabSelected = {},
            )
        }
    }
}
