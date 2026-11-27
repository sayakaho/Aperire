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
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import com.dollchestra.aperire.ui.library.BookDetailScreen
import com.dollchestra.aperire.ui.library.BookDetailViewModel
import com.dollchestra.aperire.ui.library.BookImportScreen
import com.dollchestra.aperire.ui.library.BookImportViewModel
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
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 阅读器独立轨道的进程重建元数据（单一真相源）。
 *
 * 与 [ReaderRoute]（不可变 Nav3 `NavKey` 身份标识）解耦，避免因挂起态或封面/正文切换变更路由身份而重建 `ViewModel` 与 `WebView`。
 */
@Serializable
internal data class ReaderTrackMeta(
    val nextSessionId: Int = 1,
    val isSuspendedUnderRegular: Boolean = false,
    val isCoverHost: Boolean = false,
    val isCoverPresentation: Boolean = false,
) {
    companion object {
        val Saver: Saver<ReaderTrackMeta, String> = Saver(
            save = { Json.encodeToString(it) },
            restore = { Json.decodeFromString(it) },
        )
    }
}

/**
 * 阅读器独立舞台生命周期状态机（Single Source of Truth）。
 *
 * 将阅读器路由所有权、封面/正文呈现模式、常规页挂起态、封面预测式返回及退场阶段收敛为互斥状态，
 * 避免多布尔标记与异步协程竞态导致状态撕裂。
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

    // 仅当从根页以封面展开模式进入阅读器时才启用封面飞书宿主，防止普通入口走封面宿主，也防止跨章切回封面时重建 WebView。
    val isReaderInCoverHost: Boolean
        get() = trackMeta.isCoverHost

    var activeCoverSourceRectSnapshot: Rect? by mutableStateOf(null)
        private set

    var activeCoverSourceSizePxSnapshot: IntSize? by mutableStateOf(null)
        private set

    val isCoverFlightActive: Boolean
        get() = readerStageState is ReaderStageState.OpeningCover ||
            readerStageState is ReaderStageState.CoverPredictiveBack ||
            readerStageState is ReaderStageState.ClosingCover

    init {
        val restoredRoute = readerBackStack.lastOrNull() as? ReaderRoute
        if (restoredRoute == null) {
            if (readerBackStack.isNotEmpty()) {
                readerBackStack.clear()
            }
            if (trackMeta.isSuspendedUnderRegular || trackMeta.isCoverHost || trackMeta.isCoverPresentation) {
                trackMeta = ReaderTrackMeta(nextSessionId = trackMeta.nextSessionId)
            }
            coverController.snapClosed()
        } else {
            if (readerBackStack.size > 1) {
                readerBackStack.clear()
                readerBackStack.add(restoredRoute)
            }
            val isCoverHost = trackMeta.isCoverHost
            val isCover = isCoverHost && trackMeta.isCoverPresentation
            val isSuspended = trackMeta.isSuspendedUnderRegular
            if (trackMeta.isCoverPresentation != isCover) {
                trackMeta = trackMeta.copy(isCoverPresentation = isCover)
            }
            readerStageState = when {
                isSuspended -> ReaderStageState.SuspendedUnderRegular(
                    route = restoredRoute,
                    isCover = isCover,
                )
                isCover -> ReaderStageState.ActiveCover(restoredRoute)
                else -> ReaderStageState.ActiveContent(restoredRoute)
            }
            if (isCover) {
                coverController.snapOpen()
            } else {
                coverController.snapClosed()
            }
        }
    }

    val activeRoute: ReaderRoute?
        get() = when (val state = readerStageState) {
            is ReaderStageState.OpeningCover,
            is ReaderStageState.ActiveCover,
            is ReaderStageState.ActiveContent,
            is ReaderStageState.SuspendedUnderRegular,
            is ReaderStageState.CoverPredictiveBack -> state.route
            is ReaderStageState.Closed,
            is ReaderStageState.ClosingCover,
            is ReaderStageState.ClosingContent -> null
        }

    val visibleRoute: ReaderRoute?
        get() = (readerStageState as? ReaderStageState.Attached)?.route

    val isReaderOpen: Boolean
        get() = readerStageState !is ReaderStageState.Closed

    val isCoverPresentation: Boolean
        get() = when (val state = readerStageState) {
            is ReaderStageState.OpeningCover,
            is ReaderStageState.ActiveCover,
            is ReaderStageState.CoverPredictiveBack,
            is ReaderStageState.ClosingCover -> true
            is ReaderStageState.SuspendedUnderRegular -> state.isCover
            is ReaderStageState.Closed,
            is ReaderStageState.ActiveContent,
            is ReaderStageState.ClosingContent -> false
        }

    val isNonCoverReaderOpen: Boolean
        get() = when (val state = readerStageState) {
            is ReaderStageState.ActiveContent,
            is ReaderStageState.ClosingContent -> true
            is ReaderStageState.SuspendedUnderRegular -> !state.isCover
            is ReaderStageState.Closed,
            is ReaderStageState.OpeningCover,
            is ReaderStageState.ActiveCover,
            is ReaderStageState.CoverPredictiveBack,
            is ReaderStageState.ClosingCover -> false
        }

    val isSuspendedUnderRegular: Boolean
        get() = readerStageState is ReaderStageState.SuspendedUnderRegular

    val isCoverPredictiveSeeking: Boolean
        get() = readerStageState is ReaderStageState.CoverPredictiveBack

    val isReaderInteractive: Boolean
        get() = when (readerStageState) {
            is ReaderStageState.OpeningCover,
            is ReaderStageState.ActiveCover,
            is ReaderStageState.ActiveContent -> true
            is ReaderStageState.Closed,
            is ReaderStageState.SuspendedUnderRegular,
            is ReaderStageState.CoverPredictiveBack,
            is ReaderStageState.ClosingCover,
            is ReaderStageState.ClosingContent -> false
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
            is ReaderStageState.ActiveContent -> {
                stageController.isExiting(state.route.stageKey())
            }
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
            is ReaderStageState.ActiveContent -> stageController.isActive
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

    private fun resumeSuspendedReader() {
        val current = readerStageState as? ReaderStageState.SuspendedUnderRegular ?: return
        readerStageState = if (current.isCover) {
            ReaderStageState.ActiveCover(current.route)
        } else {
            ReaderStageState.ActiveContent(current.route)
        }
        trackMeta = trackMeta.copy(
            isSuspendedUnderRegular = false,
            isCoverPresentation = current.isCover,
        )
        onActiveReaderBookIdChanged(current.route.bookId)
    }

    fun cleanupReaderRoute(readerRoute: ReaderRoute) {
        if (visibleRoute != readerRoute) return
        readerStageState = ReaderStageState.Closed
        activeCoverSourceRectSnapshot = null
        activeCoverSourceSizePxSnapshot = null
        readerBackStack.remove(readerRoute)
        trackMeta = ReaderTrackMeta(nextSessionId = trackMeta.nextSessionId)
        onActiveReaderBookIdChanged(null)
    }

    fun openReader(
        route: ReaderRoute,
        containerWidthPx: Float,
        darkTheme: Boolean,
        isRtl: Boolean,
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

        trackMeta = ReaderTrackMeta(
            nextSessionId = nextId + 1,
            isSuspendedUnderRegular = false,
            isCoverHost = useCoverHost,
            isCoverPresentation = useCoverHost,
        )
        activeCoverSourceRectSnapshot = if (useCoverHost) coverSourceRect else null
        activeCoverSourceSizePxSnapshot = if (useCoverHost) coverSourceSizePx else null
        onActiveReaderBookIdChanged(sessionRoute.bookId)

        if (useCoverHost) {
            readerStageState = ReaderStageState.OpeningCover(sessionRoute)
            coverController.startOpening(needsComposeSettle = true) {
                if (readerStageState == ReaderStageState.OpeningCover(sessionRoute)) {
                    readerStageState = ReaderStageState.ActiveCover(sessionRoute)
                }
            }
        } else {
            readerStageState = ReaderStageState.ActiveContent(sessionRoute)
            val previousTop = regularBackStack.lastOrNull() as? RegularRoute ?: return
            stageController.startForwardOpen(
                exitingBottomKey = previousTop.stageKey(),
                enteringTopKey = sessionRoute.stageKey(),
                containerWidthPx = containerWidthPx,
                darkTheme = darkTheme,
                isRtl = isRtl,
            )
        }
    }

    fun closeReaderByClick(
        containerWidthPx: Float,
        darkTheme: Boolean,
        isRtl: Boolean,
    ) {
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
                readerStageState = ReaderStageState.ClosingCover(readerRoute)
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
                readerStageState = ReaderStageState.ClosingContent(readerRoute)
                onActiveReaderBookIdChanged(null)
                stageController.startBackwardClose(
                    enteringBottomKey = enteringBottom.stageKey(),
                    exitingTopKey = readerRoute.stageKey(),
                    containerWidthPx = containerWidthPx,
                    darkTheme = darkTheme,
                    isRtl = isRtl,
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
        containerWidthPx: Float,
        darkTheme: Boolean,
        isRtl: Boolean,
        coverSourceRect: Rect? = null,
        coverSourceSizePx: IntSize? = null,
    ) {
        stageController.completePendingCloseNow()
        when (route) {
            is ReaderRoute -> openReader(
                route = route,
                containerWidthPx = containerWidthPx,
                darkTheme = darkTheme,
                isRtl = isRtl,
                coverSourceRect = coverSourceRect,
                coverSourceSizePx = coverSourceSizePx,
            )
            is RegularRoute -> {
                val previousTop = regularBackStack.lastOrNull() as? RegularRoute ?: return
                if (previousTop == route) return
                regularBackStack.removeAll { it == route }
                regularBackStack.add(route)
                val suspendedState = readerStageState as? ReaderStageState.SuspendedUnderRegular
                val exitingKey = suspendedState?.route?.stageKey() ?: previousTop.stageKey()
                stageController.startForwardOpen(
                    exitingBottomKey = exitingKey,
                    enteringTopKey = route.stageKey(),
                    containerWidthPx = containerWidthPx,
                    darkTheme = darkTheme,
                    isRtl = isRtl,
                )
            }
        }
    }

    fun suspendReaderAndNavigateToDetail(
        bookId: Long,
        containerWidthPx: Float,
        darkTheme: Boolean,
        isRtl: Boolean,
    ) {
        suspendReaderAndNavigate(BookDetailRoute(bookId), containerWidthPx, darkTheme, isRtl)
    }

    fun suspendReaderAndNavigate(
        route: RegularRoute,
        containerWidthPx: Float,
        darkTheme: Boolean,
        isRtl: Boolean,
    ) {
        when (val current = readerStageState) {
            is ReaderStageState.OpeningCover,
            is ReaderStageState.ActiveCover -> {
                coverController.snapOpen()
                readerStageState = ReaderStageState.SuspendedUnderRegular(current.route, isCover = true)
                trackMeta = trackMeta.copy(isSuspendedUnderRegular = true, isCoverPresentation = true)
                onActiveReaderBookIdChanged(null)
            }
            is ReaderStageState.ActiveContent -> {
                readerStageState = ReaderStageState.SuspendedUnderRegular(current.route, isCover = false)
                trackMeta = trackMeta.copy(isSuspendedUnderRegular = true, isCoverPresentation = false)
                onActiveReaderBookIdChanged(null)
            }
            is ReaderStageState.SuspendedUnderRegular -> Unit
            is ReaderStageState.CoverPredictiveBack -> return
            is ReaderStageState.Closed,
            is ReaderStageState.ClosingCover,
            is ReaderStageState.ClosingContent -> Unit
        }
        navigateTo(route, containerWidthPx, darkTheme, isRtl)
    }

    fun popBackStackByClick(
        containerWidthPx: Float,
        darkTheme: Boolean,
        isRtl: Boolean,
    ) {
        if (stageController.isClosing) return
        when (val current = readerStageState) {
            is ReaderStageState.SuspendedUnderRegular -> {
                if (regularBackStack.size <= 1) return
                val closingTop = regularBackStack.last() as? RegularRoute ?: return
                stageController.startBackwardClose(
                    enteringBottomKey = current.route.stageKey(),
                    exitingTopKey = closingTop.stageKey(),
                    containerWidthPx = containerWidthPx,
                    darkTheme = darkTheme,
                    isRtl = isRtl,
                    onFinished = {
                        regularBackStack.remove(closingTop)
                        resumeSuspendedReader()
                    },
                )
            }
            is ReaderStageState.OpeningCover,
            is ReaderStageState.ActiveCover,
            is ReaderStageState.ActiveContent -> {
                closeReaderByClick(containerWidthPx, darkTheme, isRtl)
            }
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
                    containerWidthPx = containerWidthPx,
                    darkTheme = darkTheme,
                    isRtl = isRtl,
                    onFinished = { regularBackStack.remove(closingTop) },
                )
            }
        }
    }

    fun popToBookshelfRoot(
        containerWidthPx: Float,
        darkTheme: Boolean,
        isRtl: Boolean,
    ) {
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
            containerWidthPx = containerWidthPx,
            darkTheme = darkTheme,
            isRtl = isRtl,
            onFinished = { regularBackStack.remove(closingTop) },
        )
    }

    fun onCoverChapterChanged(isCover: Boolean) {
        if (!isReaderInCoverHost) return
        when (val current = readerStageState) {
            is ReaderStageState.OpeningCover,
            is ReaderStageState.ActiveCover -> {
                if (!isCover) {
                    readerStageState = ReaderStageState.ActiveContent(current.route)
                    trackMeta = trackMeta.copy(isCoverPresentation = false)
                    coverController.snapClosed()
                }
            }
            is ReaderStageState.ActiveContent -> {
                if (isCover) {
                    readerStageState = ReaderStageState.ActiveCover(current.route)
                    trackMeta = trackMeta.copy(isCoverPresentation = true)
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
                readerStageState = ReaderStageState.CoverPredictiveBack(readerRoute)
                object : AospStageTransitionController.PredictiveBackGestureSession {
                    override fun onProgress(event: NavigationEvent) {
                        coverController.updatePredictiveBack(event.progress)
                    }

                    override fun onCommit() {
                        if (readerStageState != ReaderStageState.CoverPredictiveBack(readerRoute)) {
                            return
                        }
                        readerStageState = ReaderStageState.ClosingCover(readerRoute)
                        onActiveReaderBookIdChanged(null)
                        coverController.commitPredictiveBack {
                            if (readerStageState == ReaderStageState.ClosingCover(readerRoute)) {
                                cleanupReaderRoute(readerRoute)
                            }
                        }
                    }

                    override fun onCancel() {
                        if (readerStageState == ReaderStageState.CoverPredictiveBack(readerRoute)) {
                            readerStageState = ReaderStageState.OpeningCover(readerRoute)
                            coverController.cancelPredictiveBack {
                                if (readerStageState == ReaderStageState.OpeningCover(readerRoute)) {
                                    readerStageState = ReaderStageState.ActiveCover(readerRoute)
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
                    onClickFallback = { closeReaderByClick(size.width.toFloat(), darkTheme, isRtl) },
                )
                object : AospStageTransitionController.PredictiveBackGestureSession {
                    override fun onProgress(event: NavigationEvent) = stageSession.onProgress(event)

                    override fun onCommit() {
                        stageSession.onCommit()
                        if (readerStageState == ReaderStageState.ActiveContent(readerRoute) && stageController.isClosing) {
                            readerStageState = ReaderStageState.ClosingContent(readerRoute)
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
        val enteringBottomKey = suspendedState?.route?.stageKey()
            ?: stackSnapshot[stackSnapshot.lastIndex - 1].stageKey()

        return stageController.createPredictiveBackSession(
            enteringBottomKey = enteringBottomKey,
            closingTopKey = closingRoute.stageKey(),
            size = size,
            density = density,
            cornerRadius = cornerRadius,
            darkTheme = darkTheme,
            onCommitted = {
                regularBackStack.remove(closingRoute)
                if (readerStageState is ReaderStageState.SuspendedUnderRegular) {
                    resumeSuspendedReader()
                }
            },
            onClickFallback = { popBackStackByClick(size.width.toFloat(), darkTheme, isRtl) },
        )
    }

    fun disposeAll() {
        coverController.cancel()
        stageController.reset()
        readerStageState = ReaderStageState.Closed
    }
}

/**
 * 递归回溯 ContextWrapper 获取根 Activity 实例。
 */
fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

/**
 * 应用根级导航与双轨舞台宿主。
 *
 * 路由栈持久化、SaveableState 隔离与 Entry 级 ViewModelStore 由 Navigation 3 Runtime 统一托管；
 * 视觉渲染层保留双轨舞台（封面飞书、WebView 挂起保活与 AOSP 双阶段预测式返回）。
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
    val windowInfo = LocalWindowInfo.current
    val fallbackStageSize = remember(windowInfo) {
        IntSize(windowInfo.containerSize.width, windowInfo.containerSize.height)
    }
    val effectiveStageSize = if (stageSize.width > 0 && stageSize.height > 0) stageSize else fallbackStageSize
    val density = LocalDensity.current.density
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val view = LocalView.current
    val isDarkTheme = appearanceSettings.isDark(isSystemInDarkTheme())

    DisposableEffect(navigator) {
        onDispose { navigator.disposeAll() }
    }

    var activeBackSession by remember {
        mutableStateOf<AospStageTransitionController.PredictiveBackGestureSession?>(null)
    }
    val beginActiveBackSession: () -> AospStageTransitionController.PredictiveBackGestureSession? = {
        navigator.beginPredictiveBack(
            size = effectiveStageSize,
            density = density,
            isRtl = isRtl,
            cornerRadius = view.windowCornerRadius(),
            darkTheme = isDarkTheme,
        )
    }
    NavigationBackGestureHandler(
        enabled = navigator.isBackHandled,
        onBackStart = { event ->
            activeBackSession = beginActiveBackSession()?.also { it.onStart(event) }
        },
        onBackProgress = { event ->
            val session = activeBackSession ?: beginActiveBackSession().also { activeBackSession = it }
            session?.onProgress(event)
        },
        onBackCancel = {
            activeBackSession?.onCancel()
            activeBackSession = null
        },
        onBackComplete = {
            val session = activeBackSession ?: beginActiveBackSession()
            activeBackSession = null
            session?.onCommit()
        },
    )

    val currentStageWidthPx by rememberUpdatedState(effectiveStageSize.width.toFloat())
    val currentIsRtl by rememberUpdatedState(isRtl)
    val currentIsDarkTheme by rememberUpdatedState(isDarkTheme)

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
                containerWidthPx = currentStageWidthPx,
                darkTheme = currentIsDarkTheme,
                isRtl = currentIsRtl,
                coverSourceRect = sourceRect,
                coverSourceSizePx = sourceSizePx,
            )
        }
    }
    val popBackStack: () -> Unit = remember(navigator) {
        { navigator.popBackStackByClick(currentStageWidthPx, currentIsDarkTheme, currentIsRtl) }
    }
    val onSearchBookshelfByEntity: (BookshelfSearchEntityFilter) -> Unit = remember(navigator, bookshelfViewModel) {
        { entity ->
            bookshelfViewModel.openSearchWithEntity(entity)
            navigator.popToBookshelfRoot(currentStageWidthPx, currentIsDarkTheme, currentIsRtl)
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
                is MainNavAction.OpenBookDetail -> navigateTo(BookDetailRoute(action.bookId))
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
                navigateTo = navigateTo,
                popBackStack = popBackStack,
            )
            readerEntry(
                application = application,
                navigator = navigator,
                coverController = coverController,
                stageWidthPxProvider = { currentStageWidthPx },
                isDarkThemeProvider = { currentIsDarkTheme },
                isRtlProvider = { currentIsRtl },
                onInitialContentReady = { latestOnStartupResumeReady() },
            )
        }
    }

    val combinedBackStack by remember(regularBackStack, readerBackStack) {
        derivedStateOf { regularBackStack.toList() + readerBackStack.toList() }
    }
    val entryDecorators = listOf(
        rememberSaveableStateHolderNavEntryDecorator<NavKey>(),
        rememberViewModelStoreNavEntryDecorator<NavKey>(),
    )
    val decoratedEntries = rememberDecoratedNavEntries(
        backStack = combinedBackStack,
        entryDecorators = entryDecorators,
        entryProvider = navEntryProvider,
    )
    val decoratedByRoute = remember(combinedBackStack, decoratedEntries) {
        combinedBackStack.zip(decoratedEntries).toMap()
    }

    val baseRoutes = if (navigator.isSuspendedUnderRegular) {
        navigator.mountedRegularRoutes.filter { it != regularBackStack.lastOrNull() }
    } else {
        navigator.mountedRegularRoutes
    }
    val rootRoute = baseRoutes.firstOrNull { it == BookshelfRoute }
    val subRoutes = baseRoutes.filter { it != BookshelfRoute }

    val activeCoverBookId = if (navigator.isReaderInCoverHost && navigator.isCoverPresentation) {
        navigator.visibleRoute?.bookId
    } else {
        null
    }
    val activeCoverTransition = if (activeCoverBookId != null) {
        val bookshelfProgress = (1f - coverController.expandProgress).coerceIn(0f, 1f)
        val baseAlpha = if (bookshelfProgress <= 0.70f) {
            0f
        } else {
            val t = (bookshelfProgress - 0.70f) / 0.30f
            (t * t).coerceIn(0f, 1f)
        }
        ActiveCoverTransition(
            bookId = activeCoverBookId,
            baseAlpha = baseAlpha,
            hideSourceFace = navigator.isCoverFlightActive,
        )
    } else {
        null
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
            if (rootRoute != null) {
                val rootKey = rootRoute.stageKey()
                key(rootKey) {
                    val isInteractiveProvider: () -> Boolean = remember(navigator, stageController, rootRoute) {
                        {
                            navigator.activeRoute == null &&
                                !stageController.isClosing &&
                                !navigator.isCoverPredictiveSeeking &&
                                rootRoute == regularBackStack.lastOrNull()
                        }
                    }
                    val isVisibleProvider: () -> Boolean = remember(navigator, rootRoute) {
                        {
                            navigator.visibleRegularRoutes.any { it == rootRoute } &&
                                !(navigator.isSuspendedUnderRegular && rootRoute == regularBackStack.lastOrNull())
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .stagePageLayer(
                                controller = stageController,
                                pageKey = rootKey,
                                isInteractiveProvider = isInteractiveProvider,
                                isVisibleProvider = isVisibleProvider,
                            )
                    ) {
                        NavigationBackScope(enabled = isInteractiveProvider()) {
                            decoratedByRoute[rootRoute]?.Content()
                        }
                    }
                }
            }

            if (navigator.isReaderInCoverHost) {
                if (navigator.isNonCoverReaderOpen) {
                    StageScrim(stageController)
                }
                val currentReader = navigator.visibleRoute
                if (currentReader != null) {
                    val readerKey = currentReader.stageKey()
                    key(readerKey) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .stagePageLayer(
                                    controller = stageController,
                                    pageKey = readerKey,
                                    isInteractiveProvider = { navigator.isReaderInteractive },
                                )
                        ) {
                            NavigationBackScope(enabled = navigator.isReaderInteractive) {
                                decoratedByRoute[currentReader]?.Content()
                            }
                        }
                    }

                    if (navigator.isCoverPresentation && navigator.isCoverFlightActive) {
                        val flightBookId = currentReader.bookId
                        val repository = remember(application) { AppDataRegistry.bookRepository(application) }
                        val bookshelfUiState by bookshelfViewModel.uiState.collectAsState()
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
                                    reqWidth = effectiveStageSize.width.coerceAtLeast(720),
                                    reqHeight = effectiveStageSize.height.coerceAtLeast(1280),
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
                            coordinator = coverFlightCoordinator,
                            fallbackSourceRect = navigator.activeCoverSourceRectSnapshot,
                            fallbackSourceTargetSizePx = navigator.activeCoverSourceSizePxSnapshot,
                            stageSize = effectiveStageSize,
                            expandProgressProvider = { coverController.expandProgress },
                            crossfadeProgressProvider = { coverController.crossfadeProgress },
                        )
                    }
                }
            }

            // 非根二级常规页面渲染
            subRoutes.forEach { route ->
                val routeKey = route.stageKey()
                key(routeKey) {
                    if (stageController.isActive && routeKey == stageController.topKey) {
                        StageScrim(stageController)
                    }
                    val isInteractiveProvider: () -> Boolean = remember(navigator, stageController, route) {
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
                                !(navigator.isSuspendedUnderRegular && route == regularBackStack.lastOrNull())
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .stagePageLayer(
                                controller = stageController,
                                pageKey = routeKey,
                                isInteractiveProvider = isInteractiveProvider,
                                isVisibleProvider = isVisibleProvider,
                            )
                    ) {
                        NavigationBackScope(enabled = isInteractiveProvider()) {
                            decoratedByRoute[route]?.Content()
                        }
                    }
                }
            }

            // 非封面宿主阅读器独立置顶挂载
            if (navigator.isNonCoverReaderOpen && !navigator.isReaderInCoverHost) {
                val currentReader = navigator.visibleRoute
                if (currentReader != null) {
                    val readerKey = currentReader.stageKey()
                    key(readerKey) {
                        StageScrim(stageController)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .stagePageLayer(
                                    controller = stageController,
                                    pageKey = readerKey,
                                    isInteractiveProvider = { navigator.isReaderInteractive },
                                )
                        ) {
                            NavigationBackScope(enabled = navigator.isReaderInteractive) {
                                decoratedByRoute[currentReader]?.Content()
                            }
                        }
                    }
                }
            }

            // 在全屏阅读器之上挂起打开的常规页面
            if (navigator.isSuspendedUnderRegular) {
                val topDetailRoute = navigator.visibleRegularRoutes.find { it == regularBackStack.lastOrNull() }
                if (topDetailRoute != null) {
                    val topKey = topDetailRoute.stageKey()
                    key(topKey) {
                        StageScrim(stageController)
                        val isTopRegularInteractive = !stageController.isClosing && !navigator.isCoverPredictiveSeeking
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .stagePageLayer(
                                    controller = stageController,
                                    pageKey = topKey,
                                    isInteractiveProvider = { isTopRegularInteractive },
                                )
                        ) {
                            NavigationBackScope(enabled = isTopRegularInteractive) {
                                decoratedByRoute[topDetailRoute]?.Content()
                            }
                        }
                    }
                }
            }
        }
    }
}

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
            key = "BookDetailViewModel_${route.bookId}",
            factory = BookDetailViewModel.provideFactory(application, route.bookId),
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
        val appearanceViewModel: AppearanceSettingsViewModel = viewModel()
        val settings by appearanceViewModel.settings.collectAsState()
        PalettePreviewScreen(
            settings = settings,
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
    stageWidthPxProvider: () -> Float,
    isDarkThemeProvider: () -> Boolean,
    isRtlProvider: () -> Boolean,
    onInitialContentReady: () -> Unit,
) {
    entry<ReaderRoute> { route ->
        // ViewModelStoreNavEntryDecorator 已按包含 sessionId 的 NavKey 隔离 ViewModelStore，此处无需额外拼接 sessionId。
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
            onBack = {
                navigator.closeReaderByClick(
                    containerWidthPx = stageWidthPxProvider(),
                    darkTheme = isDarkThemeProvider(),
                    isRtl = isRtlProvider(),
                )
            },
            onNavigateToBookDetail = { bookId ->
                navigator.suspendReaderAndNavigateToDetail(
                    bookId = bookId,
                    containerWidthPx = stageWidthPxProvider(),
                    darkTheme = isDarkThemeProvider(),
                    isRtl = isRtlProvider(),
                )
            },
            onNavigateToCustomCss = {
                navigator.suspendReaderAndNavigate(
                    route = CustomCssEditorRoute,
                    containerWidthPx = stageWidthPxProvider(),
                    darkTheme = isDarkThemeProvider(),
                    isRtl = isRtlProvider(),
                )
            },
            onNavigateToFontSettings = {
                navigator.suspendReaderAndNavigate(
                    route = ReaderFontSettingsRoute,
                    containerWidthPx = stageWidthPxProvider(),
                    darkTheme = isDarkThemeProvider(),
                    isRtl = isRtlProvider(),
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
            appDarkTheme = isDarkThemeProvider(),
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
