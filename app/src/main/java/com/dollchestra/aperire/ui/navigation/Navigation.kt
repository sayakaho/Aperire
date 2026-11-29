package com.dollchestra.aperire.ui.navigation

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigationevent.NavigationEvent
import com.dollchestra.aperire.AppWarmupCoordinator
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.preferences.BookshelfSettingsStore
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.BookshelfSearchEntityFilter
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.ui.MainScreen
import com.dollchestra.aperire.ui.components.import.CloudTransferTopBarAction
import com.dollchestra.aperire.ui.designsystem.kit.LocalScaffoldTopBarLeadingAction
import com.dollchestra.aperire.ui.designsystem.kit.NavigationBackScope
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import com.dollchestra.aperire.ui.library.BookDetailScreen
import com.dollchestra.aperire.ui.library.BookDetailViewModel
import com.dollchestra.aperire.ui.library.BookImportScreen
import com.dollchestra.aperire.ui.library.BookImportViewModel
import com.dollchestra.aperire.ui.library.BookshelfUiState
import com.dollchestra.aperire.ui.library.BookshelfViewModel
import com.dollchestra.aperire.ui.library.CloudTransfersScreen
import com.dollchestra.aperire.ui.library.HistoryViewModel
import com.dollchestra.aperire.ui.library.ReadingStatsScreen
import com.dollchestra.aperire.ui.reader.ReaderScreen
import com.dollchestra.aperire.ui.reader.ReaderViewModel
import com.dollchestra.aperire.ui.reader.engine.ReaderEngineWarmup
import com.dollchestra.aperire.ui.settings.AboutSettingsScreen
import com.dollchestra.aperire.ui.settings.AccountsSettingsScreen
import com.dollchestra.aperire.ui.settings.AccountsSettingsViewModel
import com.dollchestra.aperire.ui.settings.AppearanceSettingsScreen
import com.dollchestra.aperire.ui.settings.AppearanceSettingsViewModel
import com.dollchestra.aperire.ui.settings.BookManagementSettingsScreen
import com.dollchestra.aperire.ui.settings.BookManagementSettingsViewModel
import com.dollchestra.aperire.ui.settings.BookshelfSettingsScreen
import com.dollchestra.aperire.ui.settings.BookshelfSettingsViewModel
import com.dollchestra.aperire.ui.settings.CategoryManagementScreen
import com.dollchestra.aperire.ui.settings.CategoryManagementViewModel
import com.dollchestra.aperire.ui.settings.CustomCssEditorScreen
import com.dollchestra.aperire.ui.settings.GroupAliasManagementScreen
import com.dollchestra.aperire.ui.settings.GroupAliasManagementViewModel
import com.dollchestra.aperire.ui.settings.LicensesScreen
import com.dollchestra.aperire.ui.settings.PalettePreviewScreen
import com.dollchestra.aperire.ui.settings.ReaderFontSettingsScreen
import com.dollchestra.aperire.ui.settings.ReaderSettingsScreen
import com.dollchestra.aperire.ui.settings.StorageSettingsScreen
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// region 1. Root Navigation Host & Stage Slots

private const val MIN_COVER_FLIGHT_DECODE_WIDTH = 720
private const val MIN_COVER_FLIGHT_DECODE_HEIGHT = 1280

/**
 * 应用根级导航与双轨舞台宿主。
 *
 * 路由栈持久化、SaveableState 隔离与 Entry 级 ViewModelStore 由 Navigation 3 Runtime 统一托管；
 * 视觉渲染层维护双轨舞台（封面飞书、WebView 挂起保活与 AOSP 双阶段预测式返回）。
 */
@Composable
fun AperireNavigation(
    bookshelfViewModel: BookshelfViewModel = viewModel(),
    historyViewModel: HistoryViewModel = viewModel(),
    appearanceSettings: AppearanceSettings = AppearanceSettings(),
    openCloudTransfersTrigger: Int = 0,
    onReaderFullscreenChanged: (Boolean) -> Unit = {},
    onStartupResumeReady: () -> Unit = {},
) {
    val context = LocalContext.current
    val application = context.applicationContext as Application
    val stageController = rememberAospStageTransitionController()

    val readerTrackMetaState = rememberSaveable(stateSaver = ReaderTrackMeta.Saver) {
        mutableStateOf(ReaderTrackMeta())
    }

    val regularBackStack = rememberNavBackStack(BookshelfRoute)
    val initialReaderKeys = remember {
        val resumeBookId = if (openCloudTransfersTrigger == 0) {
            BookshelfSettingsStore.getStartupResumeReaderBookIdSync(application)
        } else {
            null
        }
        if (resumeBookId != null) arrayOf<NavKey>(ReaderRoute(bookId = resumeBookId)) else emptyArray()
    }
    val readerBackStack = rememberNavBackStack(*initialReaderKeys)

    val initialReaderRoute = remember { readerBackStack.lastOrNull() as? ReaderRoute }
    val coverController = rememberCoverTransitionController(
        initialOpen = initialReaderRoute != null &&
            readerTrackMetaState.value.isCoverHost &&
            readerTrackMetaState.value.isCoverPresentation,
    )
    val coverFlightCoordinator = remember { CoverFlightCoordinator() }

    val navigator = remember(stageController, coverController, regularBackStack, readerBackStack, readerTrackMetaState) {
        NavigationState(
            stageController = stageController,
            coverController = coverController,
            regularBackStack = regularBackStack,
            readerBackStack = readerBackStack,
            readerTrackMetaState = readerTrackMetaState,
            onActiveReaderBookIdChanged = { bookId ->
                BookshelfSettingsStore.recordActiveReaderBookId(application, bookId)
            },
        )
    }

    val latestOnReaderFullscreenChanged by rememberUpdatedState(onReaderFullscreenChanged)
    val latestOnStartupResumeReady by rememberUpdatedState(onStartupResumeReady)
    val currentAppearanceSettings by rememberUpdatedState(appearanceSettings)

    val isReaderFullscreen = navigator.activeRoute != null &&
        !navigator.isSuspendedUnderRegular &&
        !navigator.isReaderTransitioningOut
    LaunchedEffect(isReaderFullscreen) {
        latestOnReaderFullscreenChanged(isReaderFullscreen)
    }

    val initialResumedBookId = remember { initialReaderRoute?.bookId }
    LaunchedEffect(initialResumedBookId) {
        val bookId = initialResumedBookId ?: return@LaunchedEffect
        AppWarmupCoordinator.markStartupRevealHandledByReader()
        val existing = AppDataRegistry.bookRepository(application).getBook(bookId)
        if (existing == null) {
            BookshelfSettingsStore.recordActiveReaderBookId(application, null)
            navigator.visibleRoute
                ?.takeIf { it.bookId == bookId }
                ?.let(navigator::cleanupReaderRoute)
            latestOnStartupResumeReady()
        }
    }

    var stageSize by remember { mutableStateOf(IntSize.Zero) }
    val windowContainerSize = LocalWindowInfo.current.containerSize
    val effectiveStageSize = if (stageSize.width > 0 && stageSize.height > 0) stageSize else windowContainerSize
    val density = LocalDensity.current.density
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val view = LocalView.current
    val isDarkTheme = appearanceSettings.isDark(isSystemInDarkTheme())
    val currentTransitionContext by rememberUpdatedState(
        StageTransitionContext(
            widthPx = effectiveStageSize.width.toFloat(),
            darkTheme = isDarkTheme,
            isRtl = isRtl,
        )
    )

    DisposableEffect(navigator) {
        onDispose { navigator.disposeAll() }
    }

    PredictiveBackSessionHandler(
        enabled = navigator.isBackHandled,
        createSession = {
            navigator.beginPredictiveBack(
                size = effectiveStageSize,
                density = density,
                isRtl = isRtl,
                cornerRadius = view.windowCornerRadius(),
                darkTheme = isDarkTheme,
            )
        },
    )

    val navigateTo: (AperireRoute) -> Unit = remember(navigator, coverFlightCoordinator) {
        { route ->
            val sourceRect = if (route is ReaderRoute && route.isOpeningAsCover) {
                coverFlightCoordinator.resolveSourceRect(route.bookId)
            } else {
                null
            }
            val sourceSizePx = if (route is ReaderRoute && route.isOpeningAsCover) {
                coverFlightCoordinator.resolveSourceTargetSizePx(route.bookId)
            } else {
                null
            }
            navigator.navigateTo(
                route = route,
                context = currentTransitionContext,
                coverSourceRect = sourceRect,
                coverSourceSizePx = sourceSizePx,
            )
        }
    }
    val popBackStack: () -> Unit = remember(navigator) {
        { navigator.popBackStackByClick(currentTransitionContext) }
    }
    val onSearchBookshelfByEntity: (BookshelfSearchEntityFilter) -> Unit = remember(navigator, bookshelfViewModel) {
        { entity ->
            bookshelfViewModel.openSearchWithEntity(entity)
            navigator.popToBookshelfRoot(currentTransitionContext)
        }
    }
    val isMainScreenTopActiveProvider: () -> Boolean = remember(navigator) {
        { navigator.isMainScreenTopActive }
    }
    val prewarmBook: (Long, Boolean) -> Unit = remember(application) {
        { bookId, isOpeningAsCover ->
            ReaderEngineWarmup.prewarmBook(application, bookId, isOpeningAsCover)
        }
    }
    val onMainAction: (MainNavAction) -> Unit = remember(navigateTo, prewarmBook) {
        { action ->
            when (action) {
                is MainNavAction.OpenBook -> navigateTo(
                    ReaderRoute(action.bookId, action.chapterIndex, action.isOpeningAsCover)
                )
                is MainNavAction.OpenBookDetail -> navigateTo(
                    BookDetailRoute(action.bookId, action.categoryKey)
                )
                MainNavAction.OpenImport -> navigateTo(BookshelfImportRoute)
                MainNavAction.OpenCloudTransfers -> navigateTo(CloudTransfersRoute)
                MainNavAction.OpenReadingStats -> navigateTo(ReadingStatsRoute)
                MainNavAction.OpenCategoryManagement -> navigateTo(CategoryManagementRoute)
                MainNavAction.OpenAccounts -> navigateTo(AccountsSettingsRoute)
                is MainNavAction.OpenSettingsCategory -> navigateTo(action.category.toRoute())
                is MainNavAction.PrewarmBook -> prewarmBook(action.bookId, action.isOpeningAsCover)
            }
        }
    }

    LaunchedEffect(openCloudTransfersTrigger) {
        if (openCloudTransfersTrigger > 0 && regularBackStack.lastOrNull() != CloudTransfersRoute) {
            navigateTo(CloudTransfersRoute)
        }
    }

    val settingsTopBarTransferAction: @Composable RowScope.() -> Unit = remember(navigateTo) {
        {
            CloudTransferTopBarAction(
                onClick = { navigateTo(CloudTransfersRoute) },
            )
        }
    }

    val navEntryProvider = remember(
        application,
        bookshelfViewModel,
        historyViewModel,
        navigator,
        coverController,
        onMainAction,
        navigateTo,
        popBackStack,
        onSearchBookshelfByEntity,
        isMainScreenTopActiveProvider,
        settingsTopBarTransferAction,
    ) {
        entryProvider<NavKey> {
            libraryEntries(
                application = application,
                bookshelfViewModel = bookshelfViewModel,
                historyViewModel = historyViewModel,
                navigator = navigator,
                coverController = coverController,
                appearanceSettingsProvider = { currentAppearanceSettings },
                isMainScreenTopActiveProvider = isMainScreenTopActiveProvider,
                onMainAction = onMainAction,
                navigateTo = navigateTo,
                popBackStack = popBackStack,
                onSearchBookshelfByEntity = onSearchBookshelfByEntity,
            )
            settingsEntries(
                topBarTransferAction = settingsTopBarTransferAction,
                appearanceSettingsProvider = { currentAppearanceSettings },
                navigateTo = navigateTo,
                popBackStack = popBackStack,
            )
            readerEntry(
                application = application,
                navigator = navigator,
                coverController = coverController,
                transitionContextProvider = { currentTransitionContext },
                onInitialContentReady = { latestOnStartupResumeReady() },
            )
        }
    }

    val combinedBackStack by remember(regularBackStack, readerBackStack) {
        derivedStateOf { regularBackStack.toList() + readerBackStack.toList() }
    }
    val saveableDecorator = rememberSaveableStateHolderNavEntryDecorator<NavKey>()
    val viewModelDecorator = rememberViewModelStoreNavEntryDecorator<NavKey>()
    val entryDecorators = remember(saveableDecorator, viewModelDecorator) {
        listOf(saveableDecorator, viewModelDecorator)
    }
    val decoratedEntries = rememberDecoratedNavEntries(
        backStack = combinedBackStack,
        entryDecorators = entryDecorators,
        entryProvider = navEntryProvider,
    )
    val decoratedByRoute = remember(combinedBackStack, decoratedEntries) {
        combinedBackStack.zip(decoratedEntries).toMap()
    }

    val baseRoutes = navigator.mountedRegularRoutes.filterNot(navigator::isOverlayRegularRoute)
    val rootRoute = baseRoutes.firstOrNull { it == BookshelfRoute }
    val subRoutes = baseRoutes.filter { it != BookshelfRoute }
    val overlayRoutes = if (navigator.isSuspendedUnderRegular) {
        navigator.visibleRegularRoutes.filter(navigator::isOverlayRegularRoute)
    } else {
        emptyList()
    }

    val activeCoverBookId = if (navigator.isReaderInCoverHost && navigator.isCoverPresentation) {
        navigator.visibleRoute?.bookId
    } else {
        null
    }
    val activeCoverTransition = remember(activeCoverBookId, coverController, navigator) {
        activeCoverBookId?.let { bookId ->
            ActiveCoverTransition(
                bookId = bookId,
                baseAlphaProvider = { computeCoverSourceBaseAlpha(coverController.expandProgress) },
                hideSourceFaceProvider = { navigator.isCoverFlightActive },
            )
        }
    }

    CompositionLocalProvider(
        LocalCoverFlightCoordinator provides coverFlightCoordinator,
        LocalActiveCoverTransition provides activeCoverTransition,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.canvasContainer)
                .clipToBounds()
                .onGloballyPositioned { coordinates ->
                    coverFlightCoordinator.stageRootCoordinates = coordinates
                }
                .onSizeChanged {
                    if (stageSize != it) {
                        stageSize = it
                    }
                }
        ) {
            // 1. 书架根页槽位
            if (rootRoute != null) {
                key(rootRoute.stageKey()) {
                    RegularStageSlot(
                        route = rootRoute,
                        navigator = navigator,
                        stageController = stageController,
                        regularBackStack = regularBackStack,
                        entry = decoratedByRoute[rootRoute],
                        showScrim = false,
                    )
                }
            }

            // 2. 封面飞书宿主阅读器槽位（与书架根页共享封面图层）
            if (navigator.isReaderInCoverHost) {
                val currentReader = navigator.visibleRoute
                if (currentReader != null) {
                    val readerKey = currentReader.stageKey()
                    key(readerKey) {
                        StagePageSlot(
                            stageController = stageController,
                            pageKey = readerKey,
                            entry = decoratedByRoute[currentReader],
                            isInteractiveProvider = { navigator.isReaderInteractive },
                            showScrim = navigator.isNonCoverReaderOpen,
                        )
                    }
                    if (navigator.isCoverPresentation && navigator.isCoverFlightActive) {
                        CoverFlightHost(
                            application = application,
                            bookshelfUiStateFlow = bookshelfViewModel.uiState,
                            flightBookId = currentReader.bookId,
                            coordinator = coverFlightCoordinator,
                            navigator = navigator,
                            coverController = coverController,
                            stageSize = effectiveStageSize,
                        )
                    }
                }
            }

            // 3. 非根二级常规页面槽位（位于普通阅读器之下）
            subRoutes.forEach { route ->
                val routeKey = route.stageKey()
                key(routeKey) {
                    RegularStageSlot(
                        route = route,
                        navigator = navigator,
                        stageController = stageController,
                        regularBackStack = regularBackStack,
                        entry = decoratedByRoute[route],
                        showScrim = stageController.isActive && routeKey == stageController.topKey,
                    )
                }
            }

            // 4. 非封面宿主阅读器置顶槽位
            if (navigator.isNonCoverReaderOpen && !navigator.isReaderInCoverHost) {
                val currentReader = navigator.visibleRoute
                if (currentReader != null) {
                    val readerKey = currentReader.stageKey()
                    key(readerKey) {
                        StagePageSlot(
                            stageController = stageController,
                            pageKey = readerKey,
                            entry = decoratedByRoute[currentReader],
                            isInteractiveProvider = { navigator.isReaderInteractive },
                            showScrim = true,
                        )
                    }
                }
            }

            // 5. 挂起阅读器之上的常规页面栈（支持多层二级跳转）
            overlayRoutes.forEach { route ->
                val routeKey = route.stageKey()
                key(routeKey) {
                    val isInteractiveProvider: () -> Boolean = remember(navigator, stageController, regularBackStack, route) {
                        {
                            !stageController.isClosing &&
                                !navigator.isCoverPredictiveSeeking &&
                                route == regularBackStack.lastOrNull()
                        }
                    }
                    StagePageSlot(
                        stageController = stageController,
                        pageKey = routeKey,
                        entry = decoratedByRoute[route],
                        isInteractiveProvider = isInteractiveProvider,
                        showScrim = stageController.isActive && routeKey == stageController.topKey,
                    )
                }
            }
        }
    }
}

@Composable
private fun StagePageSlot(
    stageController: AospStageTransitionController,
    pageKey: String,
    entry: NavEntry<NavKey>?,
    isInteractiveProvider: () -> Boolean,
    isVisibleProvider: () -> Boolean = { true },
    showScrim: Boolean = false,
) {
    if (showScrim) {
        StageScrim(stageController)
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .stagePageLayer(
                controller = stageController,
                pageKey = pageKey,
                isInteractiveProvider = isInteractiveProvider,
                isVisibleProvider = isVisibleProvider,
            )
    ) {
        NavigationBackScope(enabled = isInteractiveProvider()) {
            entry?.Content()
        }
    }
}

@Composable
private fun RegularStageSlot(
    route: RegularRoute,
    navigator: NavigationState,
    stageController: AospStageTransitionController,
    regularBackStack: NavBackStack<NavKey>,
    entry: NavEntry<NavKey>?,
    showScrim: Boolean,
) {
    val routeKey = route.stageKey()
    val isInteractiveProvider: () -> Boolean = remember(navigator, stageController, regularBackStack, route) {
        {
            navigator.activeRoute == null &&
                !stageController.isClosing &&
                !navigator.isCoverPredictiveSeeking &&
                route == regularBackStack.lastOrNull()
        }
    }
    val isVisibleProvider: () -> Boolean = remember(navigator, route) {
        {
            navigator.visibleRegularRoutes.any { it == route } &&
                !navigator.isOverlayRegularRoute(route)
        }
    }
    StagePageSlot(
        stageController = stageController,
        pageKey = routeKey,
        entry = entry,
        isInteractiveProvider = isInteractiveProvider,
        isVisibleProvider = isVisibleProvider,
        showScrim = showScrim,
    )
}

@Composable
private fun CoverFlightHost(
    application: Application,
    bookshelfUiStateFlow: StateFlow<BookshelfUiState>,
    flightBookId: Long,
    coordinator: CoverFlightCoordinator,
    navigator: NavigationState,
    coverController: CoverTransitionController,
    stageSize: IntSize,
) {
    val repository = remember(application) { AppDataRegistry.bookRepository(application) }
    val bookshelfUiState by bookshelfUiStateFlow.collectAsState()
    val cachedBook = remember(flightBookId, bookshelfUiState.books) {
        bookshelfUiState.books.find { it.id == flightBookId } ?: repository.peekBook(flightBookId)
    }
    val asyncBook by produceState<Book?>(
        initialValue = cachedBook,
        flightBookId,
        repository,
    ) {
        if (cachedBook == null) {
            value = repository.getBook(flightBookId)
        }
    }
    val flightBook = cachedBook ?: asyncBook
    val cachedBitmaps = remember(flightBookId) { repository.peekCoverBitmaps(flightBookId) }
    val asyncBitmaps by produceState(
        initialValue = cachedBitmaps,
        flightBookId,
        repository,
    ) {
        if (cachedBitmaps == null) {
            value = repository.loadCoverBitmaps(
                bookId = flightBookId,
                reqWidth = stageSize.width.coerceAtLeast(MIN_COVER_FLIGHT_DECODE_WIDTH),
                reqHeight = stageSize.height.coerceAtLeast(MIN_COVER_FLIGHT_DECODE_HEIGHT),
            )
        }
    }
    val flightCoverBitmap = remember(cachedBitmaps, asyncBitmaps) {
        (cachedBitmaps ?: asyncBitmaps)?.cover?.asImageBitmap()
    }

    CoverFlightOverlay(
        bookId = flightBookId,
        book = flightBook,
        coverBitmap = flightCoverBitmap,
        skeuomorphicCover = bookshelfUiState.settings.skeuomorphicCover,
        coordinator = coordinator,
        fallbackSourceRect = navigator.activeCoverSourceRectSnapshot,
        fallbackSourceTargetSizePx = navigator.activeCoverSourceSizePxSnapshot,
        stageSize = stageSize,
        expandProgressProvider = { coverController.expandProgress },
        crossfadeProgressProvider = { coverController.crossfadeProgress },
    )
}

fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

// endregion

// region 2. Navigation State Machine

/**
 * 阅读器独立轨道的进程重建元数据。
 *
 * 与不可变 [ReaderRoute] 身份解耦，避免挂起态或封面/正文切换变更路由身份而重建 `ViewModel` 与 `WebView`。
 */
@Serializable
internal data class ReaderTrackMeta(
    val nextSessionId: Int = 1,
    val isSuspendedUnderRegular: Boolean = false,
    val suspendedBaseRegularStackSize: Int = 0,
    val isCoverHost: Boolean = false,
    val isCoverPresentation: Boolean = false,
) {
    companion object {
        val Saver: Saver<ReaderTrackMeta, String> = Saver(
            save = { Json.encodeToString(it) },
            restore = { Json.decodeFromString(it) },
        )

        fun from(
            state: ReaderStageState,
            isCoverHost: Boolean,
            nextSessionId: Int,
        ): ReaderTrackMeta = when (state) {
            ReaderStageState.Closed -> ReaderTrackMeta(nextSessionId = nextSessionId)
            is ReaderStageState.SuspendedUnderRegular -> ReaderTrackMeta(
                nextSessionId = nextSessionId,
                isSuspendedUnderRegular = true,
                suspendedBaseRegularStackSize = state.baseRegularStackSize,
                isCoverHost = isCoverHost,
                isCoverPresentation = state.isCover,
            )
            else -> ReaderTrackMeta(
                nextSessionId = nextSessionId,
                isSuspendedUnderRegular = false,
                suspendedBaseRegularStackSize = 0,
                isCoverHost = isCoverHost,
                isCoverPresentation = state.isCoverPresentation,
            )
        }
    }
}

/**
 * 阅读器独立舞台生命周期状态机（Single Source of Truth）。
 */
internal sealed interface ReaderStageState {
    data object Closed : ReaderStageState

    sealed interface Attached : ReaderStageState {
        val route: ReaderRoute
    }

    data class OpeningCover(
        override val route: ReaderRoute,
    ) : Attached

    data class ActiveCover(
        override val route: ReaderRoute,
    ) : Attached

    data class ActiveContent(
        override val route: ReaderRoute,
    ) : Attached

    data class SuspendedUnderRegular(
        override val route: ReaderRoute,
        val isCover: Boolean,
        val baseRegularStackSize: Int = 1,
    ) : Attached

    data class CoverPredictiveBack(
        override val route: ReaderRoute,
    ) : Attached

    data class ClosingCover(
        override val route: ReaderRoute,
    ) : Attached

    data class ClosingContent(
        override val route: ReaderRoute,
    ) : Attached

    val activeRoute: ReaderRoute?
        get() = when (this) {
            is OpeningCover,
            is ActiveCover,
            is ActiveContent,
            is SuspendedUnderRegular,
            is CoverPredictiveBack -> route
            Closed,
            is ClosingCover,
            is ClosingContent -> null
        }

    val visibleRoute: ReaderRoute?
        get() = (this as? Attached)?.route

    val isCoverFlightActive: Boolean
        get() = this is OpeningCover || this is CoverPredictiveBack || this is ClosingCover

    val isCoverPresentation: Boolean
        get() = when (this) {
            is OpeningCover,
            is ActiveCover,
            is CoverPredictiveBack,
            is ClosingCover -> true
            is SuspendedUnderRegular -> isCover
            Closed,
            is ActiveContent,
            is ClosingContent -> false
        }

    val isNonCoverReaderOpen: Boolean
        get() = when (this) {
            is ActiveContent,
            is ClosingContent -> true
            is SuspendedUnderRegular -> !isCover
            Closed,
            is OpeningCover,
            is ActiveCover,
            is CoverPredictiveBack,
            is ClosingCover -> false
        }

    val isInteractive: Boolean
        get() = this is OpeningCover || this is ActiveCover || this is ActiveContent
}

/**
 * 双轨舞台导航状态机与调度中心（底层由 Navigation 3 [NavBackStack] 托管路由栈与持久化）。
 */
@Stable
internal class NavigationState(
    val stageController: AospStageTransitionController,
    val coverController: CoverTransitionController,
    val regularBackStack: NavBackStack<NavKey>,
    val readerBackStack: NavBackStack<NavKey>,
    private val readerTrackMetaState: MutableState<ReaderTrackMeta> = mutableStateOf(ReaderTrackMeta()),
    private val onActiveReaderBookIdChanged: (Long?) -> Unit = {},
) {
    private var trackMeta: ReaderTrackMeta
        get() = readerTrackMetaState.value
        set(value) {
            readerTrackMetaState.value = value
        }

    var readerStageState: ReaderStageState by mutableStateOf(ReaderStageState.Closed)
        private set

    // 仅从根页以封面展开模式进入阅读器时启用封面飞书宿主，防止普通入口走封面宿主或跨章切换重建 WebView。
    val isReaderInCoverHost: Boolean
        get() = trackMeta.isCoverHost

    var activeCoverSourceRectSnapshot: Rect? by mutableStateOf(null)
        private set

    var activeCoverSourceSizePxSnapshot: IntSize? by mutableStateOf(null)
        private set

    val isCoverFlightActive: Boolean get() = readerStageState.isCoverFlightActive
    val activeRoute: ReaderRoute? get() = readerStageState.activeRoute
    val visibleRoute: ReaderRoute? get() = readerStageState.visibleRoute
    val isReaderOpen: Boolean get() = readerStageState !is ReaderStageState.Closed
    val isCoverPresentation: Boolean get() = readerStageState.isCoverPresentation
    val isNonCoverReaderOpen: Boolean get() = readerStageState.isNonCoverReaderOpen
    val isSuspendedUnderRegular: Boolean get() = readerStageState is ReaderStageState.SuspendedUnderRegular
    val isCoverPredictiveSeeking: Boolean get() = readerStageState is ReaderStageState.CoverPredictiveBack
    val isReaderInteractive: Boolean get() = readerStageState.isInteractive

    init {
        val restoredRoute = readerBackStack.lastOrNull() as? ReaderRoute
        if (restoredRoute == null) {
            if (readerBackStack.isNotEmpty()) {
                readerBackStack.clear()
            }
            transitionReaderStage(ReaderStageState.Closed)
            coverController.snapClosed()
        } else {
            if (readerBackStack.size > 1) {
                readerBackStack.clear()
                readerBackStack.add(restoredRoute)
            }
            val isCoverHost = trackMeta.isCoverHost
            val isCover = isCoverHost && trackMeta.isCoverPresentation
            val isSuspended = trackMeta.isSuspendedUnderRegular
            val restoredState = when {
                isSuspended -> {
                    val maxValidBaseSize = (regularBackStack.size - 1).coerceAtLeast(1)
                    val restoredBaseSize = if (trackMeta.suspendedBaseRegularStackSize > 0) {
                        trackMeta.suspendedBaseRegularStackSize.coerceIn(1, maxValidBaseSize)
                    } else {
                        maxValidBaseSize
                    }
                    ReaderStageState.SuspendedUnderRegular(
                        route = restoredRoute,
                        isCover = isCover,
                        baseRegularStackSize = restoredBaseSize,
                    )
                }
                isCover -> ReaderStageState.ActiveCover(restoredRoute)
                else -> ReaderStageState.ActiveContent(restoredRoute)
            }
            transitionReaderStage(restoredState, isCoverHost = isCoverHost)
            if (isCover) {
                coverController.snapOpen()
            } else {
                coverController.snapClosed()
            }
        }
    }

    val isReaderTransitioningOut: Boolean
        get() = when (val state = readerStageState) {
            is ReaderStageState.Closed -> false
            is ReaderStageState.SuspendedUnderRegular,
            is ReaderStageState.CoverPredictiveBack,
            is ReaderStageState.ClosingCover,
            is ReaderStageState.ClosingContent -> true
            is ReaderStageState.OpeningCover,
            is ReaderStageState.ActiveCover,
            is ReaderStageState.ActiveContent -> stageController.isExiting(state.route.stageKey())
        }

    val isReaderTransitioning: Boolean
        get() = when (val state = readerStageState) {
            is ReaderStageState.Closed -> false
            is ReaderStageState.OpeningCover,
            is ReaderStageState.SuspendedUnderRegular,
            is ReaderStageState.CoverPredictiveBack,
            is ReaderStageState.ClosingCover,
            is ReaderStageState.ClosingContent -> true
            is ReaderStageState.ActiveCover -> stageController.isExiting(state.route.stageKey())
            is ReaderStageState.ActiveContent -> stageController.isMotionAnimating
        }

    val isMainScreenTopActive: Boolean
        get() = regularBackStack.size == 1 && (
            readerStageState is ReaderStageState.Closed ||
                readerStageState is ReaderStageState.ClosingCover
            )

    val isBackHandled: Boolean
        get() = (activeRoute != null && !isSuspendedUnderRegular) || regularBackStack.size > 1

    val visibleRegularRoutes: List<RegularRoute> by derivedStateOf {
        val stack = regularBackStack.filterIsInstance<RegularRoute>()
        val currentVisibleReader = visibleRoute
        val bKey = stageController.bottomKey
        val tKey = stageController.topKey
        when {
            currentVisibleReader != null && !isSuspendedUnderRegular && stageController.isActive && bKey != null -> {
                listOfNotNull(stack.find { it.stageKey() == bKey } ?: stack.lastOrNull())
            }
            currentVisibleReader != null && !isSuspendedUnderRegular && !isCoverFlightActive && !stageController.isActive -> {
                emptyList()
            }
            stageController.isActive && bKey != null && tKey != null -> {
                val bottom = stack.find { it.stageKey() == bKey }
                val top = stack.find { it.stageKey() == tKey }
                listOfNotNull(bottom, top).distinctBy { it.stageKey() }
            }
            else -> {
                listOfNotNull(stack.lastOrNull())
            }
        }
    }

    val mountedRegularRoutes: List<RegularRoute> by derivedStateOf {
        val root = regularBackStack.firstOrNull() as? RegularRoute
        val visible = visibleRegularRoutes
        if (root != null && visible.none { it == root }) {
            listOf(root) + visible
        } else {
            visible
        }
    }

    fun isOverlayRegularRoute(route: RegularRoute): Boolean {
        val suspended = readerStageState as? ReaderStageState.SuspendedUnderRegular ?: return false
        val index = regularBackStack.indexOf(route)
        return index >= suspended.baseRegularStackSize
    }

    private fun transitionReaderStage(
        newState: ReaderStageState,
        isCoverHost: Boolean = trackMeta.isCoverHost,
        nextSessionId: Int = trackMeta.nextSessionId,
    ) {
        readerStageState = newState
        val nextMeta = ReaderTrackMeta.from(
            state = newState,
            isCoverHost = isCoverHost,
            nextSessionId = nextSessionId,
        )
        if (trackMeta != nextMeta) {
            trackMeta = nextMeta
        }
    }

    private fun resumeSuspendedReader() {
        val current = readerStageState as? ReaderStageState.SuspendedUnderRegular ?: return
        val nextState = if (current.isCover) {
            ReaderStageState.ActiveCover(current.route)
        } else {
            ReaderStageState.ActiveContent(current.route)
        }
        transitionReaderStage(nextState)
        onActiveReaderBookIdChanged(current.route.bookId)
    }

    fun cleanupReaderRoute(readerRoute: ReaderRoute) {
        if (visibleRoute != readerRoute) return
        activeCoverSourceRectSnapshot = null
        activeCoverSourceSizePxSnapshot = null
        readerBackStack.remove(readerRoute)
        transitionReaderStage(ReaderStageState.Closed)
        onActiveReaderBookIdChanged(null)
    }

    fun openReader(
        route: ReaderRoute,
        context: StageTransitionContext,
        coverSourceRect: Rect? = null,
        coverSourceSizePx: IntSize? = null,
    ) {
        coverController.snapClosed()
        stageController.completePendingCloseNow()
        stageController.reset()
        if (isSuspendedUnderRegular) {
            regularBackStack.find { it is BookDetailRoute }?.let { regularBackStack.remove(it) }
        }
        visibleRoute?.let(::cleanupReaderRoute)

        val useCoverHost = route.isOpeningAsCover && regularBackStack.size == 1
        val nextId = trackMeta.nextSessionId
        val sessionRoute = route.copy(sessionId = nextId)
        readerBackStack.clear()
        readerBackStack.add(sessionRoute)

        activeCoverSourceRectSnapshot = if (useCoverHost) coverSourceRect else null
        activeCoverSourceSizePxSnapshot = if (useCoverHost) coverSourceSizePx else null
        onActiveReaderBookIdChanged(sessionRoute.bookId)

        if (useCoverHost) {
            transitionReaderStage(
                newState = ReaderStageState.OpeningCover(sessionRoute),
                isCoverHost = true,
                nextSessionId = nextId + 1,
            )
            coverController.startOpening(needsComposeSettle = true) {
                if (readerStageState == ReaderStageState.OpeningCover(sessionRoute)) {
                    transitionReaderStage(ReaderStageState.ActiveCover(sessionRoute))
                }
            }
        } else {
            transitionReaderStage(
                newState = ReaderStageState.ActiveContent(sessionRoute),
                isCoverHost = false,
                nextSessionId = nextId + 1,
            )
            val previousTop = regularBackStack.lastOrNull() as? RegularRoute ?: return
            stageController.startForwardOpen(
                exitingBottomKey = previousTop.stageKey(),
                enteringTopKey = sessionRoute.stageKey(),
                context = context,
            )
        }
    }

    fun closeReaderByClick(context: StageTransitionContext) {
        if (stageController.isClosing) return
        when (val current = readerStageState) {
            is ReaderStageState.Closed,
            is ReaderStageState.SuspendedUnderRegular,
            is ReaderStageState.CoverPredictiveBack,
            is ReaderStageState.ClosingCover,
            is ReaderStageState.ClosingContent -> return

            is ReaderStageState.OpeningCover,
            is ReaderStageState.ActiveCover -> {
                val readerRoute = current.route
                transitionReaderStage(ReaderStageState.ClosingCover(readerRoute))
                onActiveReaderBookIdChanged(null)
                coverController.startClosing {
                    if (readerStageState == ReaderStageState.ClosingCover(readerRoute)) {
                        cleanupReaderRoute(readerRoute)
                    }
                }
            }

            is ReaderStageState.ActiveContent -> {
                val readerRoute = current.route
                val enteringBottom = regularBackStack.lastOrNull() as? RegularRoute ?: return
                transitionReaderStage(ReaderStageState.ClosingContent(readerRoute))
                onActiveReaderBookIdChanged(null)
                stageController.startBackwardClose(
                    enteringBottomKey = enteringBottom.stageKey(),
                    exitingTopKey = readerRoute.stageKey(),
                    context = context,
                    onFinished = {
                        if (readerStageState == ReaderStageState.ClosingContent(readerRoute)) {
                            cleanupReaderRoute(readerRoute)
                        }
                    },
                )
            }
        }
    }

    fun navigateTo(
        route: AperireRoute,
        context: StageTransitionContext,
        coverSourceRect: Rect? = null,
        coverSourceSizePx: IntSize? = null,
    ) {
        stageController.completePendingCloseNow()
        when (route) {
            is ReaderRoute -> openReader(
                route = route,
                context = context,
                coverSourceRect = coverSourceRect,
                coverSourceSizePx = coverSourceSizePx,
            )
            is RegularRoute -> pushRegularRoute(route = route, context = context)
        }
    }

    fun suspendReaderAndNavigate(
        route: RegularRoute,
        context: StageTransitionContext,
    ) {
        stageController.completePendingCloseNow()
        val exitingReaderKey = when (val current = readerStageState) {
            is ReaderStageState.OpeningCover,
            is ReaderStageState.ActiveCover -> {
                coverController.snapOpen()
                val baseSize = regularBackStack.count { it != route }.coerceAtLeast(1)
                transitionReaderStage(
                    ReaderStageState.SuspendedUnderRegular(
                        route = current.route,
                        isCover = true,
                        baseRegularStackSize = baseSize,
                    )
                )
                onActiveReaderBookIdChanged(null)
                current.route.stageKey()
            }
            is ReaderStageState.ActiveContent -> {
                val baseSize = regularBackStack.count { it != route }.coerceAtLeast(1)
                transitionReaderStage(
                    ReaderStageState.SuspendedUnderRegular(
                        route = current.route,
                        isCover = false,
                        baseRegularStackSize = baseSize,
                    )
                )
                onActiveReaderBookIdChanged(null)
                current.route.stageKey()
            }
            is ReaderStageState.CoverPredictiveBack -> return
            is ReaderStageState.SuspendedUnderRegular,
            is ReaderStageState.Closed,
            is ReaderStageState.ClosingCover,
            is ReaderStageState.ClosingContent -> null
        }
        pushRegularRoute(
            route = route,
            context = context,
            exitingKeyOverride = exitingReaderKey,
        )
    }

    private fun pushRegularRoute(
        route: RegularRoute,
        context: StageTransitionContext,
        exitingKeyOverride: String? = null,
    ) {
        val previousTop = regularBackStack.lastOrNull() as? RegularRoute ?: return
        if (exitingKeyOverride == null && previousTop == route) return

        val suspended = readerStageState as? ReaderStageState.SuspendedUnderRegular
        if (suspended != null && exitingKeyOverride == null) {
            val removedBelowBase = regularBackStack.withIndex().count { (idx, key) ->
                idx < suspended.baseRegularStackSize && key == route
            }
            if (removedBelowBase > 0) {
                transitionReaderStage(
                    suspended.copy(
                        baseRegularStackSize = (suspended.baseRegularStackSize - removedBelowBase).coerceAtLeast(1)
                    )
                )
            }
        }
        regularBackStack.removeAll { it == route }
        regularBackStack.add(route)
        stageController.startForwardOpen(
            exitingBottomKey = exitingKeyOverride ?: previousTop.stageKey(),
            enteringTopKey = route.stageKey(),
            context = context,
        )
    }

    fun popBackStackByClick(context: StageTransitionContext) {
        if (stageController.isClosing) return
        when (val current = readerStageState) {
            is ReaderStageState.SuspendedUnderRegular -> {
                if (regularBackStack.size <= 1) return
                val closingTop = regularBackStack.last() as? RegularRoute ?: return
                val popsDirectlyToReader = regularBackStack.size <= current.baseRegularStackSize + 1
                val enteringBottomKey = if (popsDirectlyToReader) {
                    current.route.stageKey()
                } else {
                    (regularBackStack[regularBackStack.lastIndex - 1] as? RegularRoute)?.stageKey() ?: return
                }
                stageController.startBackwardClose(
                    enteringBottomKey = enteringBottomKey,
                    exitingTopKey = closingTop.stageKey(),
                    context = context,
                    onFinished = {
                        regularBackStack.remove(closingTop)
                        if (popsDirectlyToReader) {
                            resumeSuspendedReader()
                        }
                    },
                )
            }
            is ReaderStageState.OpeningCover,
            is ReaderStageState.ActiveCover,
            is ReaderStageState.ActiveContent -> closeReaderByClick(context)
            is ReaderStageState.CoverPredictiveBack,
            is ReaderStageState.ClosingCover,
            is ReaderStageState.ClosingContent -> Unit
            is ReaderStageState.Closed -> {
                if (regularBackStack.size <= 1) return
                val closingTop = regularBackStack.last() as? RegularRoute ?: return
                val enteringBottom = regularBackStack[regularBackStack.lastIndex - 1] as? RegularRoute ?: return
                stageController.startBackwardClose(
                    enteringBottomKey = enteringBottom.stageKey(),
                    exitingTopKey = closingTop.stageKey(),
                    context = context,
                    onFinished = { regularBackStack.remove(closingTop) },
                )
            }
        }
    }

    fun popToBookshelfRoot(context: StageTransitionContext) {
        if (stageController.isClosing) return
        val root = regularBackStack.firstOrNull() as? RegularRoute ?: return
        visibleRoute?.let { readerRoute ->
            coverController.snapClosed()
            cleanupReaderRoute(readerRoute)
        }
        if (regularBackStack.size <= 1) return
        val closingTop = regularBackStack.last() as? RegularRoute ?: return
        val intermediates = regularBackStack.subList(1, regularBackStack.lastIndex).toList()
        intermediates.forEach { regularBackStack.remove(it) }
        stageController.startBackwardClose(
            enteringBottomKey = root.stageKey(),
            exitingTopKey = closingTop.stageKey(),
            context = context,
            onFinished = { regularBackStack.remove(closingTop) },
        )
    }

    fun onCoverChapterChanged(isCover: Boolean) {
        if (!isReaderInCoverHost) return
        when (val current = readerStageState) {
            is ReaderStageState.OpeningCover,
            is ReaderStageState.ActiveCover -> {
                if (!isCover) {
                    transitionReaderStage(ReaderStageState.ActiveContent(current.route))
                    coverController.snapClosed()
                }
            }
            is ReaderStageState.ActiveContent -> {
                if (isCover) {
                    transitionReaderStage(ReaderStageState.ActiveCover(current.route))
                    coverController.snapOpen()
                }
            }
            is ReaderStageState.Closed,
            is ReaderStageState.SuspendedUnderRegular,
            is ReaderStageState.CoverPredictiveBack,
            is ReaderStageState.ClosingCover,
            is ReaderStageState.ClosingContent -> Unit
        }
    }

    internal fun beginPredictiveBack(
        size: IntSize,
        density: Float,
        isRtl: Boolean,
        cornerRadius: Float,
        darkTheme: Boolean,
    ): AospStageTransitionController.PredictiveBackGestureSession? = when {
        activeRoute != null && !isSuspendedUnderRegular -> beginReaderPredictiveBack(
            size = size,
            density = density,
            isRtl = isRtl,
            cornerRadius = cornerRadius,
            darkTheme = darkTheme,
        )
        regularBackStack.size > 1 -> beginRegularPredictiveBack(
            size = size,
            density = density,
            isRtl = isRtl,
            cornerRadius = cornerRadius,
            darkTheme = darkTheme,
        )
        else -> null
    }

    internal fun beginReaderPredictiveBack(
        size: IntSize,
        density: Float,
        isRtl: Boolean,
        cornerRadius: Float,
        darkTheme: Boolean,
    ): AospStageTransitionController.PredictiveBackGestureSession? {
        stageController.completePendingCloseNow()
        val enteringBottom = regularBackStack.lastOrNull() as? RegularRoute ?: return null
        val fallbackContext = StageTransitionContext(size.width.toFloat(), darkTheme, isRtl)
        return when (val current = readerStageState) {
            is ReaderStageState.Closed,
            is ReaderStageState.SuspendedUnderRegular,
            is ReaderStageState.CoverPredictiveBack,
            is ReaderStageState.ClosingCover,
            is ReaderStageState.ClosingContent -> null

            is ReaderStageState.OpeningCover,
            is ReaderStageState.ActiveCover -> {
                val readerRoute = current.route
                coverController.beginPredictiveBack()
                transitionReaderStage(ReaderStageState.CoverPredictiveBack(readerRoute))
                object : AospStageTransitionController.PredictiveBackGestureSession {
                    override fun onProgress(event: NavigationEvent) {
                        coverController.updatePredictiveBack(event.progress)
                    }

                    override fun onCommit() {
                        if (readerStageState != ReaderStageState.CoverPredictiveBack(readerRoute)) {
                            return
                        }
                        transitionReaderStage(ReaderStageState.ClosingCover(readerRoute))
                        onActiveReaderBookIdChanged(null)
                        coverController.commitPredictiveBack {
                            if (readerStageState == ReaderStageState.ClosingCover(readerRoute)) {
                                cleanupReaderRoute(readerRoute)
                            }
                        }
                    }

                    override fun onCancel() {
                        if (readerStageState == ReaderStageState.CoverPredictiveBack(readerRoute)) {
                            transitionReaderStage(ReaderStageState.OpeningCover(readerRoute))
                            coverController.cancelPredictiveBack {
                                if (readerStageState == ReaderStageState.OpeningCover(readerRoute)) {
                                    transitionReaderStage(ReaderStageState.ActiveCover(readerRoute))
                                }
                            }
                        }
                    }
                }
            }

            is ReaderStageState.ActiveContent -> {
                val readerRoute = current.route
                val stageSession = stageController.createPredictiveBackSession(
                    enteringBottomKey = enteringBottom.stageKey(),
                    closingTopKey = readerRoute.stageKey(),
                    size = size,
                    density = density,
                    cornerRadius = cornerRadius,
                    darkTheme = darkTheme,
                    onCommitted = {
                        if (visibleRoute == readerRoute) {
                            cleanupReaderRoute(readerRoute)
                        }
                    },
                    onClickFallback = { closeReaderByClick(fallbackContext) },
                )
                object : AospStageTransitionController.PredictiveBackGestureSession {
                    override fun onProgress(event: NavigationEvent) = stageSession.onProgress(event)

                    override fun onCommit() {
                        stageSession.onCommit()
                        if (readerStageState == ReaderStageState.ActiveContent(readerRoute) && stageController.isClosing) {
                            transitionReaderStage(ReaderStageState.ClosingContent(readerRoute))
                            onActiveReaderBookIdChanged(null)
                        }
                    }

                    override fun onCancel() = stageSession.onCancel()
                }
            }
        }
    }

    internal fun beginRegularPredictiveBack(
        size: IntSize,
        density: Float,
        isRtl: Boolean,
        cornerRadius: Float,
        darkTheme: Boolean,
    ): AospStageTransitionController.PredictiveBackGestureSession? {
        stageController.completePendingCloseNow()
        val stackSnapshot = regularBackStack.filterIsInstance<RegularRoute>()
        if (stackSnapshot.size <= 1) return null
        val closingRoute = stackSnapshot.last()
        val suspendedState = readerStageState as? ReaderStageState.SuspendedUnderRegular
        val popsDirectlyToReader = suspendedState != null && stackSnapshot.size <= suspendedState.baseRegularStackSize + 1
        val enteringBottomKey = if (popsDirectlyToReader) {
            suspendedState.route.stageKey()
        } else {
            stackSnapshot[stackSnapshot.lastIndex - 1].stageKey()
        }
        val fallbackContext = StageTransitionContext(size.width.toFloat(), darkTheme, isRtl)

        return stageController.createPredictiveBackSession(
            enteringBottomKey = enteringBottomKey,
            closingTopKey = closingRoute.stageKey(),
            size = size,
            density = density,
            cornerRadius = cornerRadius,
            darkTheme = darkTheme,
            onCommitted = {
                regularBackStack.remove(closingRoute)
                if (popsDirectlyToReader) {
                    resumeSuspendedReader()
                }
            },
            onClickFallback = { popBackStackByClick(fallbackContext) },
        )
    }

    fun disposeAll() {
        coverController.cancel()
        stageController.reset()
        // disposeAll 可能在配置变更时触发，不得清空 Nav3 托管的持久化栈与 trackMeta。
        readerStageState = ReaderStageState.Closed
    }
}

// endregion

// region 3. Route Entry Definitions

private fun EntryProviderScope<NavKey>.libraryEntries(
    application: Application,
    bookshelfViewModel: BookshelfViewModel,
    historyViewModel: HistoryViewModel,
    navigator: NavigationState,
    coverController: CoverTransitionController,
    appearanceSettingsProvider: () -> AppearanceSettings,
    isMainScreenTopActiveProvider: () -> Boolean,
    onMainAction: (MainNavAction) -> Unit,
    navigateTo: (AperireRoute) -> Unit,
    popBackStack: () -> Unit,
    onSearchBookshelfByEntity: (BookshelfSearchEntityFilter) -> Unit,
) {
    entry<BookshelfRoute> {
        MainScreen(
            onAction = onMainAction,
            bookshelfViewModel = bookshelfViewModel,
            historyViewModel = historyViewModel,
            appearanceSettings = appearanceSettingsProvider(),
            isTopActiveProvider = isMainScreenTopActiveProvider,
            mainScreenAlphaProvider = {
                if (navigator.isReaderInCoverHost && navigator.isCoverPresentation) {
                    coverController.mainScreenAlpha
                } else {
                    1f
                }
            },
            navBarHideProgressProvider = {
                if (navigator.isReaderInCoverHost && navigator.isCoverPresentation) {
                    coverController.navBarHideProgress
                } else {
                    0f
                }
            },
        )
    }

    entry<BookshelfImportRoute> {
        val importViewModel: BookImportViewModel = viewModel()
        BookImportScreen(
            viewModel = importViewModel,
            onBack = popBackStack,
            onNavigateToSettings = { navigateTo(BookManagementSettingsRoute) },
            onNavigateToAccounts = { navigateTo(AccountsSettingsRoute) },
            onOpenCloudTransfers = { navigateTo(CloudTransfersRoute) },
        )
    }

    entry<CloudTransfersRoute> {
        CloudTransfersScreen(
            onBack = popBackStack,
            onOpenBook = { bookId -> navigateTo(ReaderRoute(bookId)) },
            onOpenBookDetail = { bookId -> navigateTo(BookDetailRoute(bookId)) },
        )
    }

    entry<ReadingStatsRoute> {
        ReadingStatsScreen(
            viewModel = historyViewModel,
            onBack = popBackStack,
            onOpenBookDetail = { bookId -> navigateTo(BookDetailRoute(bookId)) },
        )
    }

    entry<BookDetailRoute> { route ->
        val detailViewModel: BookDetailViewModel = viewModel(
            key = "BookDetailViewModel_${route.bookId}_${route.categoryKey.orEmpty()}",
            factory = BookDetailViewModel.provideFactory(
                application = application,
                bookId = route.bookId,
                bookshelfCategoryKey = route.categoryKey,
            ),
        )
        BookDetailScreen(
            viewModel = detailViewModel,
            onBack = popBackStack,
            onOpenReader = { bookId, chapterIndex ->
                navigateTo(ReaderRoute(bookId, chapterIndex))
            },
            onSearchByEntity = onSearchBookshelfByEntity,
            onOpenCloudTransfers = { navigateTo(CloudTransfersRoute) },
            onOpenAccounts = { navigateTo(AccountsSettingsRoute) },
        )
    }
}

private fun EntryProviderScope<NavKey>.settingsEntries(
    topBarTransferAction: @Composable RowScope.() -> Unit,
    appearanceSettingsProvider: () -> AppearanceSettings,
    navigateTo: (AperireRoute) -> Unit,
    popBackStack: () -> Unit,
) {
    settingsEntry<AppearanceSettingsRoute>(topBarTransferAction) {
        val appearanceViewModel: AppearanceSettingsViewModel = viewModel()
        AppearanceSettingsScreen(
            viewModel = appearanceViewModel,
            onBack = popBackStack,
            onNavigateToPalettePreview = { navigateTo(PalettePreviewRoute) },
        )
    }

    settingsEntry<PalettePreviewRoute>(topBarTransferAction) {
        PalettePreviewScreen(
            settings = appearanceSettingsProvider(),
            onBack = popBackStack,
        )
    }

    settingsEntry<BookshelfSettingsRoute>(topBarTransferAction) {
        val bookshelfSettingsViewModel: BookshelfSettingsViewModel = viewModel()
        BookshelfSettingsScreen(
            viewModel = bookshelfSettingsViewModel,
            onBack = popBackStack,
            onNavigateToCategoryManagement = { navigateTo(CategoryManagementRoute) },
            onNavigateToGroupAliasManagement = { navigateTo(GroupAliasManagementRoute) },
        )
    }

    settingsEntry<CategoryManagementRoute>(topBarTransferAction) {
        val categoryManagementViewModel: CategoryManagementViewModel = viewModel()
        CategoryManagementScreen(
            viewModel = categoryManagementViewModel,
            onBack = popBackStack,
        )
    }

    settingsEntry<GroupAliasManagementRoute>(topBarTransferAction) {
        val groupAliasManagementViewModel: GroupAliasManagementViewModel = viewModel()
        GroupAliasManagementScreen(
            viewModel = groupAliasManagementViewModel,
            onBack = popBackStack,
        )
    }

    settingsEntry<StorageSettingsRoute>(topBarTransferAction) {
        StorageSettingsScreen(onBack = popBackStack)
    }

    settingsEntry<BookManagementSettingsRoute>(topBarTransferAction) {
        val bookManagementViewModel: BookManagementSettingsViewModel = viewModel()
        BookManagementSettingsScreen(
            viewModel = bookManagementViewModel,
            onBack = popBackStack,
            onNavigateToImport = { navigateTo(BookshelfImportRoute) },
            onNavigateToAccounts = { navigateTo(AccountsSettingsRoute) },
        )
    }

    settingsEntry<ReaderSettingsRoute>(topBarTransferAction) {
        ReaderSettingsScreen(
            onBack = popBackStack,
            onNavigateToCustomCss = { navigateTo(CustomCssEditorRoute) },
            onNavigateToFontSettings = { navigateTo(ReaderFontSettingsRoute) },
        )
    }

    settingsEntry<CustomCssEditorRoute>(topBarTransferAction) {
        CustomCssEditorScreen(onBack = popBackStack)
    }

    settingsEntry<ReaderFontSettingsRoute>(topBarTransferAction) {
        ReaderFontSettingsScreen(onBack = popBackStack)
    }

    settingsEntry<AboutSettingsRoute>(topBarTransferAction) {
        AboutSettingsScreen(
            onBack = popBackStack,
            onNavigateToLicenses = { navigateTo(LicensesRoute) },
        )
    }

    settingsEntry<LicensesRoute>(topBarTransferAction) {
        LicensesScreen(onBack = popBackStack)
    }

    settingsEntry<AccountsSettingsRoute>(topBarTransferAction) {
        val accountsViewModel: AccountsSettingsViewModel = viewModel()
        AccountsSettingsScreen(
            viewModel = accountsViewModel,
            onBack = popBackStack,
        )
    }
}

private fun EntryProviderScope<NavKey>.readerEntry(
    application: Application,
    navigator: NavigationState,
    coverController: CoverTransitionController,
    transitionContextProvider: () -> StageTransitionContext,
    onInitialContentReady: () -> Unit,
) {
    entry<ReaderRoute> { route ->
        // ViewModelStoreNavEntryDecorator 已按含 sessionId 的 NavKey 隔离 ViewModelStore。
        val readerViewModel: ReaderViewModel = viewModel(
            key = "ReaderViewModel_${route.bookId}_${route.initialChapterIndex}",
            factory = ReaderViewModel.provideFactory(
                application,
                route.bookId,
                route.initialChapterIndex,
            ),
        )
        val isCoverHost = navigator.isReaderInCoverHost
        ReaderScreen(
            viewModel = readerViewModel,
            initialChapterIndex = route.initialChapterIndex,
            isOpeningAsCover = route.isOpeningAsCover,
            onBack = { navigator.closeReaderByClick(transitionContextProvider()) },
            onNavigateToBookDetail = { bookId ->
                navigator.suspendReaderAndNavigate(
                    route = BookDetailRoute(bookId),
                    context = transitionContextProvider(),
                )
            },
            onNavigateToCustomCss = {
                navigator.suspendReaderAndNavigate(
                    route = CustomCssEditorRoute,
                    context = transitionContextProvider(),
                )
            },
            onNavigateToFontSettings = {
                navigator.suspendReaderAndNavigate(
                    route = ReaderFontSettingsRoute,
                    context = transitionContextProvider(),
                )
            },
            coverBackdropAlphaProvider = {
                if (isCoverHost && navigator.isCoverPresentation) coverController.readerBackdropAlpha else 1f
            },
            coverBlurAlphaProvider = {
                if (isCoverHost && navigator.isCoverPresentation) coverController.coverBlurAlpha else 1f
            },
            isCoverFlightActive = isCoverHost && navigator.isCoverFlightActive,
            isTransitionTargetVisible = !navigator.isReaderTransitioningOut && !navigator.isSuspendedUnderRegular,
            isParentTransitioning = navigator.isReaderTransitioning,
            onCoverChapterChanged = navigator::onCoverChapterChanged,
            appDarkTheme = transitionContextProvider().darkTheme,
            onInitialContentReady = onInitialContentReady,
        )
    }
}

private inline fun <reified T : RegularRoute> EntryProviderScope<NavKey>.settingsEntry(
    noinline topBarTransferAction: @Composable RowScope.() -> Unit,
    noinline content: @Composable (T) -> Unit,
) {
    entry<T> { route ->
        CompositionLocalProvider(
            LocalScaffoldTopBarLeadingAction provides topBarTransferAction,
        ) {
            content(route)
        }
    }
}

// endregion
