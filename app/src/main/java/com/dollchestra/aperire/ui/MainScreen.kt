package com.dollchestra.aperire.ui

import android.app.Activity
import android.content.ContextWrapper
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntSize
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.data.preferences.AppearanceSettingsStore
import com.dollchestra.aperire.domain.book.isOpeningAsCover
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.motion.MotionTokens
import com.dollchestra.aperire.ui.navigation.PageLayerTransform
import com.dollchestra.aperire.ui.navigation.StageScrim
import com.dollchestra.aperire.ui.navigation.rememberAospStageTransitionController
import com.dollchestra.aperire.ui.navigation.stagePageLayer
import com.dollchestra.aperire.ui.navigation.windowCornerRadius
import androidx.annotation.StringRes
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import com.dollchestra.aperire.ui.theme.DockMetrics
import com.dollchestra.aperire.ui.theme.DockShape
import com.dollchestra.aperire.ui.theme.ElevationTokens
import com.dollchestra.aperire.ui.theme.PillShape
import com.dollchestra.aperire.ui.components.SearchBottomSheet
import com.dollchestra.aperire.ui.components.ThemeModeIconButton
import com.dollchestra.aperire.ui.library.BookshelfScreen
import com.dollchestra.aperire.ui.library.BookshelfViewModel
import com.dollchestra.aperire.ui.library.HistoryScreen
import com.dollchestra.aperire.ui.settings.SettingsCategory
import com.dollchestra.aperire.ui.settings.SettingsScreen
import androidx.compose.ui.tooling.preview.Preview
import com.dollchestra.aperire.ui.theme.AperireTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 应用主界面（Stateful 容器层）。
 *
 * 托管书架、阅读历史与设置三大主标签页舞台，协调 AOSP 双轨进退场与预测式返回手势，
 * 并驱动底部悬浮导航坞与全局搜索浮层。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MainScreen(
    onOpenBook: (Long, Int?, Boolean) -> Unit,
    onOpenBookDetail: (Long) -> Unit = {},
    onNavigateToImport: () -> Unit = {},
    onNavigateToBookManagement: () -> Unit = {},
    onNavigateToCategoryManagement: () -> Unit = {},
    onNavigateToAppearance: () -> Unit = {},
    onNavigateToBookshelfSettings: () -> Unit = {},
    onNavigateToDataBackup: () -> Unit = {},
    onNavigateToReaderSettings: () -> Unit = {},
    onNavigateToAbout: () -> Unit = {},
    onNavigateToAccounts: () -> Unit = {},
    bookshelfViewModel: BookshelfViewModel = viewModel(),
    appearanceSettings: AppearanceSettings = AppearanceSettings(),
    isTopActive: Boolean = true,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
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

    DisposableEffect(insetsController, currentView) {
        insetsController?.apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            show(WindowInsetsCompat.Type.systemBars())
        }
        currentView.requestApplyInsets()
        onDispose {}
    }

    if (animatedVisibilityScope != null) {
        LaunchedEffect(animatedVisibilityScope.transition.targetState) {
            if (animatedVisibilityScope.transition.targetState == androidx.compose.animation.EnterExitState.Visible) {
                insetsController?.apply {
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
                    show(WindowInsetsCompat.Type.systemBars())
                }
                currentView.requestApplyInsets()
            }
        }
    }

    var selectedTab by rememberSaveable { mutableStateOf(MainNavTab.Bookshelf) }
    var showSearchSheet by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val systemDark = isSystemInDarkTheme()
    val isDarkTheme = when (appearanceSettings.darkMode) {
        DarkModePreference.Light -> false
        DarkModePreference.Dark -> true
        DarkModePreference.System -> systemDark
    }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    val windowInfo = LocalWindowInfo.current
    val fallbackSize = remember(windowInfo) {
        IntSize(windowInfo.containerSize.width, windowInfo.containerSize.height)
    }
    val tabStageController = rememberAospStageTransitionController()
    val peerTabController = rememberPeerTabTransitionController()

    PredictiveBackHandler(enabled = isTopActive && selectedTab != MainNavTab.Bookshelf) { progress ->
        peerTabController.completeNow()
        tabStageController.completePendingCloseNow()
        if (selectedTab == MainNavTab.Bookshelf) return@PredictiveBackHandler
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
        books.filter { it.lastReadAt > 0 }.maxByOrNull { it.lastReadAt } ?: books.firstOrNull()
    }

    val appearanceStore = remember { AppearanceSettingsStore(context.applicationContext) }
    val onToggleTheme: () -> Unit = {
        coroutineScope.launch {
            appearanceStore.updateDarkMode(appearanceSettings.darkMode.next())
        }
    }
    val themeToggleAction: @Composable RowScope.() -> Unit = {
        ThemeModeIconButton(
            darkMode = appearanceSettings.darkMode,
            onToggle = onToggleTheme
        )
    }

    val visibleTabs by remember {
        derivedStateOf {
            if (tabStageController.isPredictiveActive && selectedTab != MainNavTab.Bookshelf) {
                listOf(MainNavTab.Bookshelf, selectedTab)
            } else if (peerTabController.isAnimating) {
                val from = peerTabController.animatingFromTab
                val to = peerTabController.animatingToTab
                if (from != null && to != null) {
                    listOf(from, to)
                } else {
                    listOf(selectedTab)
                }
            } else {
                listOf(selectedTab)
            }
        }
    }

    MainScreenContent(
        selectedTab = selectedTab,
        onTabSelected = { targetTab ->
            tabStageController.completePendingCloseNow()
            if (!tabStageController.isActive && selectedTab != targetTab) {
                val effectiveSize = if (containerSize.width > 0 && containerSize.height > 0) containerSize else fallbackSize
                val from = selectedTab
                selectedTab = targetTab
                peerTabController.startTransition(
                    fromTab = from,
                    toTab = targetTab,
                    containerWidthPx = effectiveSize.width.toFloat()
                )
            }
        },
        onSearchClick = { showSearchSheet = true },
        onResumeClick = {
            lastReadBook?.let { b ->
                val lastChapter = bookshelfViewModel.readingProgressMap.value[b.id]?.resumeChapterIndex ?: 0
                val isOpeningAsCover = b.isOpeningAsCover(lastChapter)
                onOpenBook(b.id, lastChapter, isOpeningAsCover)
            }
        },
        hasLastReadBook = lastReadBook != null,
        modifier = Modifier.onSizeChanged { containerSize = it },
        animatedVisibilityScope = animatedVisibilityScope
    ) {
            // 主内容区 Tab 舞台
            visibleTabs.forEachIndexed { index, tab ->
                key(tab.name) {
                    if (tabStageController.isPredictiveActive && index > 0) {
                        StageScrim(tabStageController)
                    }
                    val isExitingPeerTab = peerTabController.isAnimating && tab == peerTabController.animatingFromTab
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (tabStageController.isPredictiveActive) {
                                    Modifier.stagePageLayer(
                                        controller = tabStageController,
                                        pageKey = tab.name,
                                    )
                                } else if (peerTabController.isAnimating) {
                                    Modifier.graphicsLayer {
                                        val transform = peerTabController.transformFor(tab)
                                        translationX = transform.translationX
                                        alpha = transform.alpha
                                    }
                                } else {
                                    Modifier
                                }
                            )
                            .then(
                                if (isExitingPeerTab) {
                                    Modifier.pointerInput(Unit) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                                            }
                                        }
                                    }
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        tabSaveableStateHolder.SaveableStateProvider(tab.name) {
                            when (tab) {
                                MainNavTab.Bookshelf -> BookshelfScreen(
                                    viewModel = bookshelfViewModel,
                                    onOpenBook = onOpenBook,
                                    onOpenBookDetail = onOpenBookDetail,
                                    onNavigateToImport = onNavigateToImport,
                                    onNavigateToBookManagement = onNavigateToBookManagement,
                                    onNavigateToCategoryManagement = onNavigateToCategoryManagement,
                                    actions = themeToggleAction,
                                    sharedTransitionScope = sharedTransitionScope,
                                    animatedVisibilityScope = animatedVisibilityScope
                                )
                                MainNavTab.History -> HistoryScreen(
                                    viewModel = bookshelfViewModel,
                                    onOpenBook = onOpenBook,
                                    actions = themeToggleAction,
                                    sharedTransitionScope = sharedTransitionScope,
                                    animatedVisibilityScope = animatedVisibilityScope
                                )
                                MainNavTab.Settings -> SettingsScreen(
                                    googleProfile = googleProfile,
                                    webDavConfig = webDavConfig,
                                    onNavigateToCategory = { category ->
                                        when (category) {
                                            SettingsCategory.BookManagement -> onNavigateToBookManagement()
                                            SettingsCategory.Appearance -> onNavigateToAppearance()
                                            SettingsCategory.Bookshelf -> onNavigateToBookshelfSettings()
                                            SettingsCategory.Reader -> onNavigateToReaderSettings()
                                            SettingsCategory.DataAndBackup -> onNavigateToDataBackup()
                                            SettingsCategory.About -> onNavigateToAbout()
                                        }
                                    },
                                    onAccountClick = onNavigateToAccounts,
                                    actions = themeToggleAction
                                )
                            }
                        }
                    }
                }
            }

            // 搜索面板
            if (showSearchSheet) {
                SearchBottomSheet(
                    books = books,
                    onSelectBook = { bookId ->
                        showSearchSheet = false
                        val b = books.find { it.id == bookId }
                        val lastChapter = bookshelfViewModel.readingProgressMap.value[bookId]?.resumeChapterIndex ?: 0
                        val isOpeningAsCover = b?.isOpeningAsCover(lastChapter) ?: false
                        onOpenBook(bookId, lastChapter, isOpeningAsCover)
                    },
                    onDismiss = { showSearchSheet = false }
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
    onResumeClick: () -> Unit,
    hasLastReadBook: Boolean,
    modifier: Modifier = Modifier,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
    ) {
        content()

        val navBarModifier = if (animatedVisibilityScope != null) {
            with(animatedVisibilityScope) {
                Modifier
                    .align(Alignment.BottomCenter)
                    .animateEnterExit(
                        enter = fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                                slideInVertically(
                                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                    initialOffsetY = { it / 3 }
                                ),
                        exit = fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                                slideOutVertically(
                                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                    targetOffsetY = { it / 3 }
                                )
                    )
            }
        } else {
            Modifier.align(Alignment.BottomCenter)
        }

        MainFloatingNavBar(
            selectedTab = selectedTab,
            onTabSelected = onTabSelected,
            onSearchClick = onSearchClick,
            onResumeClick = onResumeClick,
            hasLastReadBook = hasLastReadBook,
            modifier = navBarModifier
        )
    }
}

/**
 * 主界面底部主导航分类项。
 */
enum class MainNavTab(
    @get:StringRes val titleRes: Int,
    val icon: ImageVector
) {
    Bookshelf(R.string.nav_bookshelf, Icons.AutoMirrored.Filled.MenuBook),
    History(R.string.nav_history, Icons.Default.History),
    Settings(R.string.nav_settings, Icons.Default.Settings)
}

/**
 * 遵循 Material 3 Expressive 规范的主界面悬浮导航条（Main Floating Navigation Bar）。
 *
 * 结构：
 * - 左侧：独立悬浮搜索按钮（带 Caret Tooltip）；
 * - 中间：主浮动药丸容器（包含书架、历史、设置切换项）；
 * - 右侧：独立悬浮继续上次阅读按钮（带 Caret Tooltip）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainFloatingNavBar(
    selectedTab: MainNavTab,
    onTabSelected: (MainNavTab) -> Unit,
    onSearchClick: () -> Unit,
    onResumeClick: () -> Unit = {},
    hasLastReadBook: Boolean = false,
    visible: Boolean = true,
    modifier: Modifier = Modifier
) {
    val navBarsBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val mandatoryGesturesBottom = WindowInsets.mandatorySystemGestures.asPaddingValues().calculateBottomPadding()
    val safeBottomInset = if (navBarsBottom > mandatoryGesturesBottom) navBarsBottom else mandatoryGesturesBottom

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
            initialOffsetY = { it }
        ) + fadeIn(),
        exit = slideOutVertically(
            animationSpec = spring(stiffness = Spring.StiffnessMedium),
            targetOffsetY = { it }
        ) + fadeOut(),
        modifier = modifier
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = DockMetrics.HorizontalMargin,
                    end = DockMetrics.HorizontalMargin,
                    top = DockMetrics.ContentGap,
                    bottom = safeBottomInset
                )
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                // 1. 左侧独立悬浮搜索按钮 (带 Tooltip with Caret)
                TooltipBox(
                    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                    tooltip = {
                        PlainTooltip(
                            caretShape = TooltipDefaults.caretShape()
                        ) {
                            Text(stringResource(R.string.nav_search))
                        }
                    },
                    state = rememberTooltipState()
                ) {
                    FloatingActionButton(
                        onClick = onSearchClick,
                        shape = CircleShape,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f),
                        contentColor = MaterialTheme.colorScheme.primary,
                        elevation = FloatingActionButtonDefaults.elevation(
                            defaultElevation = 6.dp,
                            pressedElevation = 10.dp
                        ),
                        modifier = Modifier.size(56.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = stringResource(R.string.nav_search),
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                // 2. 中间主导航浮动药丸容器 (Floating Dock)
                Surface(
                    shape = DockShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f),
                    shadowElevation = ElevationTokens.ElevatedDock.shadow,
                    modifier = Modifier.height(DockMetrics.Height)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        MainNavTab.entries.forEach { tab ->
                            val isSelected = tab == selectedTab
                            MainDockTabItem(
                                icon = tab.icon,
                                title = stringResource(tab.titleRes),
                                isSelected = isSelected,
                                onClick = { onTabSelected(tab) }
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
                        PlainTooltip(
                            caretShape = TooltipDefaults.caretShape()
                        ) {
                            Text(resumeTooltipText)
                        }
                    },
                    state = rememberTooltipState()
                ) {
                    FloatingActionButton(
                        onClick = onResumeClick,
                        shape = CircleShape,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        elevation = FloatingActionButtonDefaults.elevation(
                            defaultElevation = 6.dp,
                            pressedElevation = 10.dp
                        ),
                        modifier = Modifier.size(56.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoStories,
                            contentDescription = resumeTooltipText,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * 主导航悬浮药丸项（私有组件）
 */
@Composable
private fun MainDockTabItem(
    icon: ImageVector,
    title: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }

    val containerColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0f)
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "main_dock_tab_container_color"
    )

    val contentColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "main_dock_tab_content_color"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(40.dp)
            .clip(PillShape)
            .background(containerColor)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = if (isSelected) 16.dp else 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = contentColor,
                modifier = Modifier.size(22.dp)
            )

            AnimatedVisibility(
                visible = isSelected,
                enter = fadeIn() + expandHorizontally(),
                exit = fadeOut() + shrinkHorizontally()
            ) {
                Row {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = contentColor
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
    ) {
        completeNow()
        val isForward = toTab.ordinal > fromTab.ordinal
        val direction = if (isForward) 1f else -1f
        val enterShift = containerWidthPx * 0.22f * direction
        val exitShift = -containerWidthPx * 0.10f * direction

        animatingFromTab = fromTab
        animatingToTab = toTab

        fromTransform = PageLayerTransform(translationX = 0f, alpha = 1f)
        toTransform = PageLayerTransform(translationX = enterShift, alpha = 0f)

        animationJob = scope.launch {
            try {
                animate(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = 300,
                        easing = { it }
                    )
                ) { rawFraction, _ ->
                    val slideFraction = MotionTokens.M3EmphasizedEasing.transform(rawFraction)
                    val enterAlpha = MotionTokens.M3DecelerateEasing.transform(rawFraction)
                    val exitFraction = (rawFraction * 300f / 160f).coerceIn(0f, 1f)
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
            hasLastReadBook = true
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Bookshelf Preview Placeholder",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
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
            contentAlignment = Alignment.Center
        ) {
            MainFloatingNavBar(
                selectedTab = MainNavTab.Bookshelf,
                onTabSelected = {},
                onSearchClick = {},
                onResumeClick = {},
                hasLastReadBook = true
            )
        }
    }
}


