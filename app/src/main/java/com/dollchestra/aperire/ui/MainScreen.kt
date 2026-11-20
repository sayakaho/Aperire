package com.dollchestra.aperire.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.book.isOpeningAsCover
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.kit.DockMetrics
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveDockTabItem
import com.dollchestra.aperire.ui.designsystem.kit.FloatingDockSurface
import com.dollchestra.aperire.ui.components.book.SearchBottomSheet
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveToggleIconButton
import com.dollchestra.aperire.ui.designsystem.kit.onPressDownPrewarm
import com.dollchestra.aperire.ui.library.BookshelfScreen
import com.dollchestra.aperire.ui.library.BookshelfViewModel
import com.dollchestra.aperire.ui.library.HistoryScreen
import com.dollchestra.aperire.ui.library.HistoryViewModel
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.navigation.AccountsSettingsRoute
import com.dollchestra.aperire.ui.navigation.MainNavAction
import com.dollchestra.aperire.ui.navigation.LocalCoverAnchorVisibleProvider
import com.dollchestra.aperire.ui.navigation.PageLayerTransform
import com.dollchestra.aperire.ui.navigation.ReadingStatsRoute
import com.dollchestra.aperire.ui.navigation.StageScrim
import com.dollchestra.aperire.ui.navigation.rememberAospStageTransitionController
import com.dollchestra.aperire.ui.navigation.runStageSlideAnimation
import com.dollchestra.aperire.ui.navigation.stagePageLayer
import com.dollchestra.aperire.ui.navigation.toRoute
import com.dollchestra.aperire.ui.navigation.windowCornerRadius
import com.dollchestra.aperire.ui.settings.SettingsCategory
import com.dollchestra.aperire.ui.settings.SettingsScreen
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val PEER_TAB_DURATION_MS = 300
private const val PEER_EXIT_DURATION_MS = 160f
private const val PEER_ENTER_SHIFT_RATIO = 0.22f
private const val PEER_EXIT_SHIFT_RATIO = 0.10f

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
    var showSearchSheet by rememberSaveable { mutableStateOf(false) }
    // 冷启动首帧仅挂载当前 Tab；首帧落稳后分帧后台挂载其余 Tab 并常驻组合树，切走仅跳过 place()，彻底消除冷组合与 Lookahead 重建。
    var mountedTabs by remember { mutableStateOf(setOf(selectedTab)) }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        withFrameNanos { }
        MainNavTab.entries.forEach { tab ->
            if (tab !in mountedTabs) {
                mountedTabs = mountedTabs + tab
                withFrameNanos { }
            }
        }
    }

    val context = LocalContext.current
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
                isSearchOpen = showSearchSheet,
                isTopActive = currentIsTopActiveProvider(),
            )
        }
    }

    PredictiveBackHandler(enabled = backPolicy.isSearchBackEnabled) { progress ->
        try {
            progress.collect { /* 消耗返回手势进度，优先让权给搜索组件关闭 */ }
            showSearchSheet = false
        } catch (e: CancellationException) {
            // 用户取消返回手势，维持搜索抽屉开启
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

    val books by bookshelfViewModel.books.collectAsState()
    val googleProfile by bookshelfViewModel.googleProfile.collectAsState()
    val webDavConfig by bookshelfViewModel.webDavConfig.collectAsState()
    val tabSaveableStateHolder = rememberSaveableStateHolder()

    val lastReadBook = remember(books) {
        books.maxByOrNull { it.lastReadAt }?.takeIf { it.lastReadAt > 0 } ?: books.firstOrNull()
    }

    val appearanceStore = remember(context) { AppDataRegistry.appearanceSettingsStore(context.applicationContext) }
    val currentDarkMode by rememberUpdatedState(appearanceSettings.darkMode)
    val onToggleTheme: () -> Unit = remember(appearanceStore, coroutineScope) {
        {
            coroutineScope.launch {
                appearanceStore.updateDarkMode(currentDarkMode.next())
            }
        }
    }
    val themeToggleAction: @Composable RowScope.() -> Unit = remember(onToggleTheme) {
        {
            ThemeModeIconButton(
                darkMode = currentDarkMode,
                onToggle = onToggleTheme,
            )
        }
    }

    val onResumeClick: (() -> Unit)? = remember(lastReadBook, bookshelfViewModel, onAction) {
        lastReadBook?.let { b ->
            {
                val lastChapter = bookshelfViewModel.readingProgressMap.value[b.id]?.resumeChapterIndex ?: 0
                val isOpeningAsCover = b.isOpeningAsCover(lastChapter)
                onAction(MainNavAction.OpenBook(b.id, lastChapter, isOpeningAsCover))
            }
        }
    }
    val onResumePrewarm: (() -> Unit)? = remember(lastReadBook, bookshelfViewModel, onAction) {
        lastReadBook?.let { b ->
            {
                val lastChapter = bookshelfViewModel.readingProgressMap.value[b.id]?.resumeChapterIndex ?: 0
                val isOpeningAsCover = b.isOpeningAsCover(lastChapter)
                onAction(MainNavAction.PrewarmBook(b.id, isOpeningAsCover))
            }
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
            if (showSearchSheet) {
                showSearchSheet = false
            }
            if (!tabStageController.isActive && selectedTab != targetTab) {
                val effectiveSize = if (containerSize.width > 0 && containerSize.height > 0) containerSize else currentFallbackSize
                val from = selectedTab
                selectedTab = targetTab
                peerTabController.startTransition(
                    fromTab = from,
                    toTab = targetTab,
                    containerWidthPx = effectiveSize.width.toFloat(),
                    isRtl = currentIsRtl,
                )
            }
        }
    }
    val onSearchClick = remember { { showSearchSheet = true } }
    val onOpenBook = remember(onAction) {
        { bookId: Long, chapter: Int?, cover: Boolean ->
            onAction(MainNavAction.OpenBook(bookId, chapter, cover))
        }
    }
    val onPrewarmBook = remember(onAction) {
        { bookId: Long, isOpeningAsCover: Boolean ->
            onAction(MainNavAction.PrewarmBook(bookId, isOpeningAsCover))
        }
    }
    val onOpenBookDetail = remember(onAction) {
        { bookId: Long ->
            onAction(MainNavAction.OpenBookDetail(bookId))
        }
    }
    val onNavigateToImport = remember(onAction) {
        { onAction(MainNavAction.OpenImport) }
    }
    val onNavigateToBookManagement = remember(onAction) {
        { onAction(MainNavAction.OpenSettingsCategory(SettingsCategory.BookManagement)) }
    }
    val onNavigateToCategoryManagement = remember(onAction) {
        { onAction(MainNavAction.OpenCategoryManagement) }
    }
    val onOpenStats = remember(onAction) {
        { onAction(MainNavAction.OpenReadingStats) }
    }
    val onPrewarmStats = remember(onAction) {
        { onAction(MainNavAction.PrewarmRoute(ReadingStatsRoute)) }
    }
    val onNavigateToSettingsCategory = remember(onAction) {
        { category: SettingsCategory -> onAction(MainNavAction.OpenSettingsCategory(category)) }
    }
    val onPrewarmSettingsCategory = remember(onAction) {
        { category: SettingsCategory -> onAction(MainNavAction.PrewarmRoute(category.toRoute())) }
    }
    val onAccountClick = remember(onAction) {
        { onAction(MainNavAction.OpenAccounts) }
    }
    val onPrewarmAccount = remember(onAction) {
        { onAction(MainNavAction.PrewarmRoute(AccountsSettingsRoute)) }
    }
    val isBookshelfTopActiveProvider: () -> Boolean = remember {
        { currentIsTopActiveProvider() && selectedTab == MainNavTab.Bookshelf }
    }

    MainScreenContent(
        selectedTab = selectedTab,
        onTabSelected = onTabSelected,
        onTabPrewarm = onTabPrewarm,
        onSearchClick = onSearchClick,
        onResumeClick = onResumeClick,
        onResumePrewarm = onResumePrewarm,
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
                                    )
                                    MainNavTab.History -> HistoryScreen(
                                        viewModel = historyViewModel,
                                        onOpenBook = onOpenBook,
                                        onPrewarmBook = onPrewarmBook,
                                        onOpenBookDetail = onOpenBookDetail,
                                        onOpenStats = onOpenStats,
                                        onPrewarmStats = onPrewarmStats,
                                        actions = themeToggleAction,
                                        isAmbientActive = selectedTab == MainNavTab.History && currentIsTopActiveProvider(),
                                    )
                                    MainNavTab.Settings -> SettingsScreen(
                                        googleProfile = googleProfile,
                                        webDavConfig = webDavConfig,
                                        onNavigateToCategory = onNavigateToSettingsCategory,
                                        onAccountClick = onAccountClick,
                                        actions = themeToggleAction,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showSearchSheet) {
            SearchBottomSheet(
                books = books,
                onSelectBook = { bookId ->
                    showSearchSheet = false
                    val b = books.find { it.id == bookId }
                    val lastChapter = bookshelfViewModel.readingProgressMap.value[bookId]?.resumeChapterIndex ?: 0
                    val isOpeningAsCover = b?.isOpeningAsCover(lastChapter) ?: false
                    onAction(MainNavAction.OpenBook(bookId, lastChapter, isOpeningAsCover))
                },
                onDismiss = { showSearchSheet = false },
            )
        }
    }
}

/**
 * 应用主界面内容布局外壳（Stateless 展示层）。
 *
 * 组织主内容视图与底部悬浮导航条，并向上传递交互意图。
 */
@Composable
fun MainScreenContent(
    selectedTab: MainNavTab,
    onTabSelected: (MainNavTab) -> Unit,
    onSearchClick: () -> Unit,
    onResumeClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onResumePrewarm: (() -> Unit)? = null,
    onTabPrewarm: (MainNavTab) -> Unit = {},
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
            .background(MaterialTheme.colorScheme.surfaceContainer),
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
            onTabSelected = onTabSelected,
            onTabPrewarm = onTabPrewarm,
            onSearchClick = onSearchClick,
            onResumeClick = onResumeClick,
            onResumePrewarm = onResumePrewarm,
            modifier = navBarModifier,
        )
    }
}

/**
 * 遵循 Material 3 Expressive 规范的主界面悬浮导航条（Main Floating Navigation Bar）。
 *
 * 结构：
 * - 左侧：独立悬浮搜索按钮（带 Caret Tooltip）；
 * - 中间：主浮动药丸容器（包含书架、历史、设置切换项）；
 * - 右侧：独立悬浮继续上次阅读按钮（支持禁用灰阶反馈与 Caret Tooltip）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainFloatingNavBar(
    selectedTab: MainNavTab,
    onTabSelected: (MainNavTab) -> Unit,
    onSearchClick: () -> Unit,
    onResumeClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onResumePrewarm: (() -> Unit)? = null,
    onTabPrewarm: (MainNavTab) -> Unit = {},
) {
    val density = LocalDensity.current
    val safeBottomInset = with(density) {
        maxOf(
            WindowInsets.navigationBars.getBottom(this),
            WindowInsets.mandatorySystemGestures.getBottom(this),
        ).toDp()
    }
    val isResumeEnabled = onResumeClick != null

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = DockMetrics.HorizontalMargin,
                end = DockMetrics.HorizontalMargin,
                top = DockMetrics.ContentGap,
                bottom = safeBottomInset + DockMetrics.BottomMargin,
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth(),
        ) {
            // 1. 左侧独立悬浮搜索按钮 (带 Tooltip with Caret)
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                tooltip = {
                    PlainTooltip(caretShape = TooltipDefaults.caretShape()) {
                        Text(stringResource(R.string.nav_search))
                    }
                },
                state = rememberTooltipState(),
            ) {
                FloatingActionButton(
                    onClick = onSearchClick,
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f),
                    contentColor = MaterialTheme.colorScheme.primary,
                    elevation = FloatingActionButtonDefaults.elevation(
                        defaultElevation = 6.dp,
                        pressedElevation = 10.dp,
                    ),
                    modifier = Modifier.size(56.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = stringResource(R.string.nav_search),
                        modifier = Modifier.size(26.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            // 2. 中间主导航浮动药丸容器 (Floating Dock)
            FloatingDockSurface {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                ) {
                    MainNavTab.entries.forEach { tab ->
                        val isSelected = tab == selectedTab
                        ExpressiveDockTabItem(
                            icon = tab.icon,
                            title = stringResource(tab.titleRes),
                            isSelected = isSelected,
                            onPressDown = { onTabPrewarm(tab) },
                            onClick = { onTabSelected(tab) },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            // 3. 右侧独立悬浮继续阅读按钮 (带 Tooltip with Caret)
            val resumeTooltipText = stringResource(R.string.nav_resume_reading)

            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                tooltip = {
                    PlainTooltip(caretShape = TooltipDefaults.caretShape()) {
                        Text(resumeTooltipText)
                    }
                },
                state = rememberTooltipState(),
            ) {
                FloatingActionButton(
                    onClick = { onResumeClick?.invoke() },
                    shape = CircleShape,
                    containerColor = if (isResumeEnabled) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f)
                    },
                    contentColor = if (isResumeEnabled) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    },
                    elevation = if (isResumeEnabled) {
                        FloatingActionButtonDefaults.elevation(
                            defaultElevation = 6.dp,
                            pressedElevation = 10.dp,
                        )
                    } else {
                        FloatingActionButtonDefaults.elevation(
                            defaultElevation = 0.dp,
                            pressedElevation = 0.dp,
                        )
                    },
                    modifier = Modifier
                        .size(56.dp)
                        .onPressDownPrewarm(onResumePrewarm),
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoStories,
                        contentDescription = resumeTooltipText,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
        }
    }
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
            onTabSelected = {},
            onSearchClick = {},
            onResumeClick = {},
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
                onTabSelected = {},
                onSearchClick = {},
                onResumeClick = {},
            )
        }
    }
}
