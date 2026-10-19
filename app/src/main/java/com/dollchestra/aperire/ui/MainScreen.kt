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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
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
import com.dollchestra.aperire.data.datastore.AppearanceSettingsStore
import com.dollchestra.aperire.domain.model.AppearanceSettings
import com.dollchestra.aperire.domain.model.DarkModePreference
import com.dollchestra.aperire.ui.motion.rememberAospStageTransitionController
import com.dollchestra.aperire.ui.motion.windowCornerRadius
import kotlin.coroutines.cancellation.CancellationException
import androidx.annotation.StringRes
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
import androidx.compose.ui.graphics.vector.ImageVector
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
import kotlinx.coroutines.launch

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MainScreen(
    onOpenBook: (Long, Int?, Boolean) -> Unit,
    onOpenBookDetail: (Long) -> Unit = {},
    onNavigateToBookManagement: () -> Unit = {},
    onNavigateToAppearance: () -> Unit = {},
    onNavigateToBookshelfSettings: () -> Unit = {},
    onNavigateToDataBackup: () -> Unit = {},
    onNavigateToReaderSettings: () -> Unit = {},
    onNavigateToAbout: () -> Unit = {},
    onNavigateToAccounts: () -> Unit = {},
    bookshelfViewModel: BookshelfViewModel = viewModel(),
    appearanceSettings: AppearanceSettings = AppearanceSettings(),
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

    PredictiveBackHandler(enabled = selectedTab != MainNavTab.Bookshelf && !tabStageController.isAnimating) { progress ->
        var started = false
        val closingTab = selectedTab
        try {
            progress.collect { backEvent ->
                if (!started) {
                    started = true
                    val effectiveSize = if (containerSize.width > 0 && containerSize.height > 0) containerSize else fallbackSize
                    tabStageController.startPredictiveGesture(
                        enteringBottomKey = MainNavTab.Bookshelf.name,
                        closingTopKey = closingTab.name,
                        touchY = backEvent.touchY,
                        swipeEdge = backEvent.swipeEdge,
                        size = effectiveSize,
                        density = density,
                        cornerRadius = currentView.windowCornerRadius(),
                        darkTheme = isDarkTheme,
                    )
                }
                tabStageController.updatePredictiveGesture(
                    progress = backEvent.progress,
                    touchY = backEvent.touchY,
                )
            }
            if (started) {
                tabStageController.commitPredictiveBack {
                    selectedTab = MainNavTab.Bookshelf
                }
            } else {
                selectedTab = MainNavTab.Bookshelf
            }
        } catch (e: CancellationException) {
            tabStageController.cancelPredictiveBack()
            throw e
        }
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
            } else {
                listOf(selectedTab)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .onSizeChanged { containerSize = it }
    ) {
        // 主内容区 Tab 舞台
        visibleTabs.forEachIndexed { index, tab ->
            key(tab.name) {
                if (index > 0 && tabStageController.scrimAlpha > 0f) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawRect(Color.Black, alpha = tabStageController.scrimAlpha)
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val transform = tabStageController.transformFor(tab.name)
                            transformOrigin = TransformOrigin(0f, 0f)
                            scaleX = transform.scale
                            scaleY = transform.scale
                            translationX = transform.translationX
                            translationY = transform.translationY
                            alpha = transform.alpha
                            if (transform.cornerRadius > 0.5f) {
                                shape = RoundedCornerShape(transform.cornerRadius)
                                clip = true
                            }
                        }
                ) {
                    tabSaveableStateHolder.SaveableStateProvider(tab.name) {
                        when (tab) {
                            MainNavTab.Bookshelf -> BookshelfScreen(
                                viewModel = bookshelfViewModel,
                                onOpenBook = onOpenBook,
                                onOpenBookDetail = onOpenBookDetail,
                                onNavigateToBookManagement = onNavigateToBookManagement,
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

        // 底部 MD3 Expressive 悬浮导航坞 (左搜索、中导航、右继续阅读)
        MainFloatingNavBar(
            selectedTab = selectedTab,
            onTabSelected = { targetTab ->
                if (!tabStageController.isActive) {
                    selectedTab = targetTab
                }
            },
            onSearchClick = { showSearchSheet = true },
            onResumeClick = {
                lastReadBook?.let { b ->
                    val lastChapter = bookshelfViewModel.readingProgressMap.value[b.id]?.resumeChapterIndex ?: 0
                    val isOpeningAsCover = b.format.equals("epub", ignoreCase = true) && lastChapter == 0
                    onOpenBook(b.id, lastChapter, isOpeningAsCover)
                }
            },
            hasLastReadBook = lastReadBook != null,
            modifier = navBarModifier
        )

        // 搜索面板
        if (showSearchSheet) {
            SearchBottomSheet(
                books = books,
                onSelectBook = { bookId ->
                    showSearchSheet = false
                    val b = books.find { it.id == bookId }
                    val lastChapter = bookshelfViewModel.readingProgressMap.value[bookId]?.resumeChapterIndex ?: 0
                    val isOpeningAsCover = b?.format.equals("epub", ignoreCase = true) && lastChapter == 0
                    onOpenBook(bookId, lastChapter, isOpeningAsCover)
                },
                onDismiss = { showSearchSheet = false }
            )
        }
    }
}

/**
 * 主界面底部主导航分类项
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
 * 遵循 Material 3 Expressive 规范的主界面悬浮导航条（Main Floating Navigation Bar）
 * 结构：
 * - 左侧：独立悬浮搜索按钮（带 Caret Tooltip）
 * - 中间：主浮动药丸容器（包含书架、历史、设置切换项）
 * - 右侧：独立悬浮继续上次阅读按钮（带 Caret Tooltip）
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
                    tonalElevation = ElevationTokens.ElevatedDock.tonal,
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

