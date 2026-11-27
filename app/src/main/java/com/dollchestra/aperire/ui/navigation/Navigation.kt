package com.dollchestra.aperire.ui.navigation

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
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
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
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
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY
import androidx.lifecycle.SavedStateViewModelFactory
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.enableSavedStateHandles
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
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
import com.dollchestra.aperire.ui.settings.GroupAliasManagementScreen
import com.dollchestra.aperire.ui.settings.GroupAliasManagementViewModel
import com.dollchestra.aperire.ui.settings.CustomCssEditorScreen
import com.dollchestra.aperire.ui.settings.LicensesScreen
import com.dollchestra.aperire.ui.settings.PalettePreviewScreen
import com.dollchestra.aperire.ui.settings.ReaderFontSettingsScreen
import com.dollchestra.aperire.ui.settings.ReaderSettingsScreen
import com.dollchestra.aperire.ui.settings.StorageSettingsScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow

/**
 * 强类型导航条目容器，负责生命周期与状态保存隔离。
 */
internal class AperireNavEntry<out R : AperireRoute>(
    val key: String,
    val route: R,
    private val application: Application,
    restoredState: Bundle? = null,
) : ViewModelStoreOwner, HasDefaultViewModelProviderFactory, SavedStateRegistryOwner, LifecycleOwner {
    override val viewModelStore: ViewModelStore = ViewModelStore()
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    init {
        savedStateRegistryController.performAttach()
        savedStateRegistryController.performRestore(restoredState)
        enableSavedStateHandles()
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    override val defaultViewModelProviderFactory: ViewModelProvider.Factory by lazy {
        SavedStateViewModelFactory(application, this)
    }

    override val defaultViewModelCreationExtras: CreationExtras
        get() = MutableCreationExtras().apply {
            set(ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY, application)
            set(SAVED_STATE_REGISTRY_OWNER_KEY, this@AperireNavEntry)
            set(VIEW_MODEL_STORE_OWNER_KEY, this@AperireNavEntry)
        }

    fun saveState(): Bundle = Bundle().apply {
        savedStateRegistryController.performSave(this)
    }

    fun clear() {
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }
}

/**
 * 阅读器独立舞台生命周期状态机（Single Source of Truth）。
 *
 * 将阅读器条目所有权、封面/正文呈现模式、常规页挂起态、封面预测式返回及退场阶段收敛为互斥状态，
 * 避免多布尔标记与异步协程竞态导致状态撕裂。
 */
internal sealed interface ReaderStageState {
    data object Closed : ReaderStageState

    sealed interface Attached : ReaderStageState {
        val entry: AperireNavEntry<ReaderRoute>
    }

    data class OpeningCover(
        override val entry: AperireNavEntry<ReaderRoute>,
    ) : Attached

    data class ActiveCover(
        override val entry: AperireNavEntry<ReaderRoute>,
    ) : Attached

    data class ActiveContent(
        override val entry: AperireNavEntry<ReaderRoute>,
    ) : Attached

    data class SuspendedUnderRegular(
        override val entry: AperireNavEntry<ReaderRoute>,
        val isCover: Boolean,
    ) : Attached

    data class CoverPredictiveBack(
        override val entry: AperireNavEntry<ReaderRoute>,
    ) : Attached

    data class ClosingCover(
        override val entry: AperireNavEntry<ReaderRoute>,
    ) : Attached

    data class ClosingContent(
        override val entry: AperireNavEntry<ReaderRoute>,
    ) : Attached
}

internal fun resolveInitialReaderRoute(raw: String?): ReaderRoute? =
    raw?.let { deserializeRoute(it) as? ReaderRoute }

/**
 * 双轨舞台导航状态机与调度中心。
 */
@Stable
internal class NavigationState(
    private val application: Application,
    private val saveableStateHolder: SaveableStateHolder,
    val stageController: AospStageTransitionController,
    val coverController: CoverTransitionController,
    val regularStack: SnapshotStateList<AperireNavEntry<RegularRoute>>,
    initialReaderRouteString: String?,
    initialReaderSuspendedByDetail: Boolean,
    initialReaderAnchoredToSubRoute: Boolean = !initialReaderSuspendedByDetail && regularStack.size > 1,
    private val onNextEntryId: () -> Int,
    private val onSaveReaderRouteString: (String?) -> Unit,
    private val onSaveReaderSuspendedByDetail: (Boolean) -> Unit,
    private val onSaveReaderAnchoredToSubRoute: (Boolean) -> Unit = {},
    private val onActiveReaderBookIdChanged: (Long?) -> Unit = {},
) {
    var readerStageState: ReaderStageState by mutableStateOf(ReaderStageState.Closed)
        private set

    var isReaderAnchoredToSubRoute: Boolean by mutableStateOf(false)
        private set

    // 仅当从根页以封面展开模式进入阅读器时才启用封面飞书宿主，防止普通入口走封面宿主，也防止跨章切回封面时重建 WebView。
    var isReaderInCoverHost: Boolean by mutableStateOf(false)
        private set

    var activeCoverSourceRectSnapshot: Rect? by mutableStateOf(null)
        private set

    var activeCoverSourceSizePxSnapshot: IntSize? by mutableStateOf(null)
        private set

    val isCoverFlightActive: Boolean
        get() = readerStageState is ReaderStageState.OpeningCover ||
            readerStageState is ReaderStageState.CoverPredictiveBack ||
            readerStageState is ReaderStageState.ClosingCover

    init {
        val restoredRoute = resolveInitialReaderRoute(initialReaderRouteString)
        if (restoredRoute == null) {
            if (initialReaderRouteString != null) {
                onSaveReaderRouteString(null)
            }
            if (initialReaderSuspendedByDetail) {
                onSaveReaderSuspendedByDetail(false)
            }
            if (initialReaderAnchoredToSubRoute) {
                onSaveReaderAnchoredToSubRoute(false)
            }
            coverController.snapClosed()
        } else {
            val restoredEntry = AperireNavEntry(
                key = "reader_restored_${restoredRoute.bookId}",
                route = restoredRoute,
                application = application,
            )
            val isCover = restoredRoute.isOpeningAsCover
            val anchoredToSubRoute = !isCover && initialReaderAnchoredToSubRoute
            isReaderAnchoredToSubRoute = anchoredToSubRoute
            isReaderInCoverHost = isCover && !anchoredToSubRoute && regularStack.size == 1
            readerStageState = when {
                initialReaderSuspendedByDetail -> ReaderStageState.SuspendedUnderRegular(
                    entry = restoredEntry,
                    isCover = isCover,
                )
                isCover -> ReaderStageState.ActiveCover(restoredEntry)
                else -> ReaderStageState.ActiveContent(restoredEntry)
            }
            if (isCover) {
                coverController.snapOpen()
            } else {
                coverController.snapClosed()
            }
        }
    }

    val activeEntry: AperireNavEntry<ReaderRoute>?
        get() = when (val state = readerStageState) {
            is ReaderStageState.OpeningCover,
            is ReaderStageState.ActiveCover,
            is ReaderStageState.ActiveContent,
            is ReaderStageState.SuspendedUnderRegular,
            is ReaderStageState.CoverPredictiveBack -> state.entry
            is ReaderStageState.Closed,
            is ReaderStageState.ClosingCover,
            is ReaderStageState.ClosingContent -> null
        }

    val visibleEntry: AperireNavEntry<ReaderRoute>?
        get() = (readerStageState as? ReaderStageState.Attached)?.entry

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
                stageController.isExiting(state.entry.key)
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
            is ReaderStageState.ActiveCover -> stageController.isExiting(state.entry.key)
            is ReaderStageState.ActiveContent -> stageController.isActive
        }

    val isMainScreenTopActive: Boolean
        get() = regularStack.size == 1 && (
            readerStageState is ReaderStageState.Closed ||
                readerStageState is ReaderStageState.ClosingCover
            )

    val visibleRegularEntries: List<AperireNavEntry<RegularRoute>> by derivedStateOf {
        val stack = regularStack.toList()
        val currentVisibleReader = visibleEntry
        val bKey = stageController.bottomKey
        val tKey = stageController.topKey
        when {
            currentVisibleReader != null && !isSuspendedUnderRegular && stageController.isActive && bKey != null -> {
                listOfNotNull(stack.find { it.key == bKey } ?: stack.lastOrNull())
            }
            currentVisibleReader != null && !isSuspendedUnderRegular && !isCoverFlightActive && !stageController.isActive -> {
                emptyList()
            }
            stageController.isActive && bKey != null && tKey != null -> {
                val bottom = stack.find { it.key == bKey }
                val top = stack.find { it.key == tKey }
                listOfNotNull(bottom, top).distinctBy { it.key }
            }
            else -> {
                listOfNotNull(stack.lastOrNull())
            }
        }
    }

    val mountedRegularEntries: List<AperireNavEntry<RegularRoute>> by derivedStateOf {
        val root = regularStack.firstOrNull()
        val visible = visibleRegularEntries
        if (root != null && visible.none { it.key == root.key }) {
            listOf(root) + visible
        } else {
            visible
        }
    }

    private fun resumeSuspendedReader() {
        val current = readerStageState as? ReaderStageState.SuspendedUnderRegular ?: return
        readerStageState = if (current.isCover) {
            ReaderStageState.ActiveCover(current.entry)
        } else {
            ReaderStageState.ActiveContent(current.entry)
        }
        onSaveReaderSuspendedByDetail(false)
        onActiveReaderBookIdChanged(current.entry.route.bookId)
    }

    fun cleanupReaderEntry(readerEntry: AperireNavEntry<ReaderRoute>) {
        if (visibleEntry?.key != readerEntry.key) return
        readerStageState = ReaderStageState.Closed
        isReaderAnchoredToSubRoute = false
        isReaderInCoverHost = false
        activeCoverSourceRectSnapshot = null
        activeCoverSourceSizePxSnapshot = null
        onSaveReaderRouteString(null)
        onSaveReaderSuspendedByDetail(false)
        onSaveReaderAnchoredToSubRoute(false)
        onActiveReaderBookIdChanged(null)
        saveableStateHolder.removeState(readerEntry.key)
        readerEntry.clear()
    }

    fun removeRegularEntryAndCleanup(entry: AperireNavEntry<RegularRoute>) {
        regularStack.remove(entry)
        saveableStateHolder.removeState(entry.key)
        entry.clear()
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
            regularStack.find { it.route is BookDetailRoute }?.let(::removeRegularEntryAndCleanup)
        }
        visibleEntry?.let(::cleanupReaderEntry)

        val anchoredToSubRoute = !route.isOpeningAsCover && regularStack.size > 1
        val useCoverHost = route.isOpeningAsCover && regularStack.size == 1
        val id = onNextEntryId()
        val entry = AperireNavEntry(
            key = "reader_${id}_${route.bookId}",
            route = route,
            application = application,
        )
        isReaderAnchoredToSubRoute = anchoredToSubRoute
        isReaderInCoverHost = useCoverHost
        activeCoverSourceRectSnapshot = if (useCoverHost) coverSourceRect else null
        activeCoverSourceSizePxSnapshot = if (useCoverHost) coverSourceSizePx else null
        onSaveReaderRouteString(route.serialize())
        onSaveReaderSuspendedByDetail(false)
        onSaveReaderAnchoredToSubRoute(anchoredToSubRoute)
        onActiveReaderBookIdChanged(route.bookId)

        if (useCoverHost) {
            readerStageState = ReaderStageState.OpeningCover(entry)
            coverController.startOpening(needsComposeSettle = true) {
                if (readerStageState == ReaderStageState.OpeningCover(entry)) {
                    readerStageState = ReaderStageState.ActiveCover(entry)
                }
            }
        } else {
            readerStageState = ReaderStageState.ActiveContent(entry)
            val previousTop = regularStack.last()
            stageController.startForwardOpen(
                exitingBottomKey = previousTop.key,
                enteringTopKey = entry.key,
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
                val readerEntry = current.entry
                readerStageState = ReaderStageState.ClosingCover(readerEntry)
                onActiveReaderBookIdChanged(null)
                coverController.startClosing {
                    if (readerStageState == ReaderStageState.ClosingCover(readerEntry)) {
                        cleanupReaderEntry(readerEntry)
                    }
                }
            }

            is ReaderStageState.ActiveContent -> {
                val readerEntry = current.entry
                val enteringBottom = regularStack.lastOrNull() ?: return
                readerStageState = ReaderStageState.ClosingContent(readerEntry)
                onActiveReaderBookIdChanged(null)
                stageController.startBackwardClose(
                    enteringBottomKey = enteringBottom.key,
                    exitingTopKey = readerEntry.key,
                    containerWidthPx = containerWidthPx,
                    darkTheme = darkTheme,
                    isRtl = isRtl,
                    onFinished = {
                        if (readerStageState == ReaderStageState.ClosingContent(readerEntry)) {
                            cleanupReaderEntry(readerEntry)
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
                if (regularStack.lastOrNull()?.route == route) return
                val previousTop = regularStack.last()
                val id = onNextEntryId()
                val newEntry = AperireNavEntry(
                    key = "entry_${id}_${route::class.simpleName}",
                    route = route,
                    application = application,
                )
                regularStack.add(newEntry)
                val suspendedState = readerStageState as? ReaderStageState.SuspendedUnderRegular
                val exitingKey = suspendedState?.entry?.key ?: previousTop.key
                stageController.startForwardOpen(
                    exitingBottomKey = exitingKey,
                    enteringTopKey = newEntry.key,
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
                readerStageState = ReaderStageState.SuspendedUnderRegular(current.entry, isCover = true)
                onSaveReaderSuspendedByDetail(true)
                onActiveReaderBookIdChanged(null)
            }
            is ReaderStageState.ActiveContent -> {
                readerStageState = ReaderStageState.SuspendedUnderRegular(current.entry, isCover = false)
                onSaveReaderSuspendedByDetail(true)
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
                if (regularStack.size <= 1) return
                val closingTop = regularStack.last()
                stageController.startBackwardClose(
                    enteringBottomKey = current.entry.key,
                    exitingTopKey = closingTop.key,
                    containerWidthPx = containerWidthPx,
                    darkTheme = darkTheme,
                    isRtl = isRtl,
                    onFinished = {
                        removeRegularEntryAndCleanup(closingTop)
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
                if (regularStack.size <= 1) return
                val closingTop = regularStack.last()
                val enteringBottom = regularStack[regularStack.lastIndex - 1]
                stageController.startBackwardClose(
                    enteringBottomKey = enteringBottom.key,
                    exitingTopKey = closingTop.key,
                    containerWidthPx = containerWidthPx,
                    darkTheme = darkTheme,
                    isRtl = isRtl,
                    onFinished = { removeRegularEntryAndCleanup(closingTop) },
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
        val root = regularStack.firstOrNull() ?: return
        visibleEntry?.let { readerEntry ->
            coverController.snapClosed()
            cleanupReaderEntry(readerEntry)
        }
        if (regularStack.size <= 1) return
        val closingTop = regularStack.last()
        val intermediates = regularStack.subList(1, regularStack.lastIndex).toList()
        intermediates.forEach(::removeRegularEntryAndCleanup)
        stageController.startBackwardClose(
            enteringBottomKey = root.key,
            exitingTopKey = closingTop.key,
            containerWidthPx = containerWidthPx,
            darkTheme = darkTheme,
            isRtl = isRtl,
            onFinished = { removeRegularEntryAndCleanup(closingTop) },
        )
    }

    fun onCoverChapterChanged(isCover: Boolean) {
        if (!isReaderInCoverHost) return
        when (val current = readerStageState) {
            is ReaderStageState.OpeningCover,
            is ReaderStageState.ActiveCover -> {
                if (!isCover) {
                    readerStageState = ReaderStageState.ActiveContent(current.entry)
                    coverController.snapClosed()
                }
            }
            is ReaderStageState.ActiveContent -> {
                if (isCover) {
                    readerStageState = ReaderStageState.ActiveCover(current.entry)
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

    internal fun beginReaderPredictiveBack(
        size: IntSize,
        density: Float,
        isRtl: Boolean,
        cornerRadius: Float,
        darkTheme: Boolean,
    ): AospStageTransitionController.PredictiveBackGestureSession? {
        stageController.completePendingCloseNow()
        val enteringBottom = regularStack.lastOrNull() ?: return null
        return when (val current = readerStageState) {
            is ReaderStageState.Closed,
            is ReaderStageState.SuspendedUnderRegular,
            is ReaderStageState.CoverPredictiveBack,
            is ReaderStageState.ClosingCover,
            is ReaderStageState.ClosingContent -> null

            is ReaderStageState.OpeningCover,
            is ReaderStageState.ActiveCover -> {
                val readerEntry = current.entry
                coverController.beginPredictiveBack()
                readerStageState = ReaderStageState.CoverPredictiveBack(readerEntry)
                object : AospStageTransitionController.PredictiveBackGestureSession {
                    override fun onProgress(backEvent: BackEventCompat) {
                        coverController.updatePredictiveBack(backEvent.progress)
                    }

                    override fun onCommit() {
                        if (readerStageState != ReaderStageState.CoverPredictiveBack(readerEntry)) {
                            return
                        }
                        readerStageState = ReaderStageState.ClosingCover(readerEntry)
                        onActiveReaderBookIdChanged(null)
                        coverController.commitPredictiveBack {
                            if (readerStageState == ReaderStageState.ClosingCover(readerEntry)) {
                                cleanupReaderEntry(readerEntry)
                            }
                        }
                    }

                    override fun onCancel() {
                        if (readerStageState == ReaderStageState.CoverPredictiveBack(readerEntry)) {
                            readerStageState = ReaderStageState.OpeningCover(readerEntry)
                            coverController.cancelPredictiveBack {
                                if (readerStageState == ReaderStageState.OpeningCover(readerEntry)) {
                                    readerStageState = ReaderStageState.ActiveCover(readerEntry)
                                }
                            }
                        }
                    }
                }
            }

            is ReaderStageState.ActiveContent -> {
                val readerEntry = current.entry
                val stageSession = stageController.createPredictiveBackSession(
                    enteringBottomKey = enteringBottom.key,
                    closingTopKey = readerEntry.key,
                    size = size,
                    density = density,
                    cornerRadius = cornerRadius,
                    darkTheme = darkTheme,
                    onCommitted = {
                        if (visibleEntry?.key == readerEntry.key) {
                            cleanupReaderEntry(readerEntry)
                        }
                    },
                    onClickFallback = { closeReaderByClick(size.width.toFloat(), darkTheme, isRtl) },
                )
                object : AospStageTransitionController.PredictiveBackGestureSession {
                    override fun onProgress(backEvent: BackEventCompat) = stageSession.onProgress(backEvent)

                    override fun onCommit() {
                        stageSession.onCommit()
                        if (readerStageState == ReaderStageState.ActiveContent(readerEntry) && stageController.isClosing) {
                            readerStageState = ReaderStageState.ClosingContent(readerEntry)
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
        val stackSnapshot = regularStack.toList()
        if (stackSnapshot.size <= 1) return null
        val closingEntry = stackSnapshot.last()
        val suspendedState = readerStageState as? ReaderStageState.SuspendedUnderRegular
        val enteringBottomKey = suspendedState?.entry?.key ?: stackSnapshot[stackSnapshot.lastIndex - 1].key

        return stageController.createPredictiveBackSession(
            enteringBottomKey = enteringBottomKey,
            closingTopKey = closingEntry.key,
            size = size,
            density = density,
            cornerRadius = cornerRadius,
            darkTheme = darkTheme,
            onCommitted = {
                removeRegularEntryAndCleanup(closingEntry)
                if (readerStageState is ReaderStageState.SuspendedUnderRegular) {
                    resumeSuspendedReader()
                }
            },
            onClickFallback = { popBackStackByClick(size.width.toFloat(), darkTheme, isRtl) },
        )
    }

    suspend fun handleReaderPredictiveBack(
        progressFlow: Flow<BackEventCompat>,
        size: IntSize,
        density: Float,
        isRtl: Boolean,
        cornerRadius: Float,
        darkTheme: Boolean,
    ) {
        val session = beginReaderPredictiveBack(
            size = size,
            density = density,
            isRtl = isRtl,
            cornerRadius = cornerRadius,
            darkTheme = darkTheme,
        ) ?: return
        try {
            progressFlow.collect { backEvent ->
                session.onProgress(backEvent)
            }
            session.onCommit()
        } catch (e: CancellationException) {
            session.onCancel()
            throw e
        }
    }

    suspend fun handleRegularPredictiveBack(
        progressFlow: Flow<BackEventCompat>,
        size: IntSize,
        density: Float,
        isRtl: Boolean,
        cornerRadius: Float,
        darkTheme: Boolean,
    ) {
        val session = beginRegularPredictiveBack(
            size = size,
            density = density,
            isRtl = isRtl,
            cornerRadius = cornerRadius,
            darkTheme = darkTheme,
        ) ?: return
        try {
            progressFlow.collect { backEvent ->
                session.onProgress(backEvent)
            }
            session.onCommit()
        } catch (e: CancellationException) {
            session.onCancel()
            throw e
        }
    }

    fun disposeAll() {
        coverController.cancel()
        stageController.reset()
        regularStack.forEach { it.clear() }
        visibleEntry?.clear()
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
    val saveableStateHolder = rememberSaveableStateHolder()
    val stageController = rememberAospStageTransitionController()

    var nextEntryId by rememberSaveable { mutableIntStateOf(1) }
    var savedReaderRouteString by rememberSaveable {
        val resumeBookId = if (openCloudTransfersTrigger == 0) {
            BookshelfSettingsStore.getStartupResumeReaderBookIdSync(application)
        } else {
            null
        }
        mutableStateOf(resumeBookId?.let { ReaderRoute(bookId = it).serialize() })
    }
    var savedReaderSuspendedByDetail by rememberSaveable { mutableStateOf(false) }
    var savedReaderAnchoredToSubRoute by rememberSaveable { mutableStateOf(false) }

    val regularStack = rememberSaveable(
        saver = Saver(
            save = { stack ->
                ArrayList(stack.map { entry ->
                    Bundle().apply {
                        putString("key", entry.key)
                        putString("route", entry.route.serialize())
                        putBundle("state", entry.saveState())
                    }
                })
            },
            restore = { savedList ->
                mutableStateListOf<AperireNavEntry<RegularRoute>>().apply {
                    savedList.forEach { bundle ->
                        val key = bundle.getString("key") ?: return@forEach
                        val routeStr = bundle.getString("route") ?: return@forEach
                        add(
                            AperireNavEntry(
                                key = key,
                                route = deserializeRegularRoute(routeStr),
                                application = application,
                                restoredState = bundle.getBundle("state"),
                            )
                        )
                    }
                }
            }
        )
    ) {
        mutableStateListOf<AperireNavEntry<RegularRoute>>(
            AperireNavEntry(
                key = "entry_0_Bookshelf",
                route = BookshelfRoute,
                application = application,
            )
        )
    }

    val initialReaderRoute = remember { resolveInitialReaderRoute(savedReaderRouteString) }
    val coverController = rememberCoverTransitionController(
        initialOpen = initialReaderRoute?.isOpeningAsCover == true
    )
    val coverFlightCoordinator = remember { CoverFlightCoordinator() }

    val navigator = remember(application, saveableStateHolder, stageController, coverController, regularStack) {
        NavigationState(
            application = application,
            saveableStateHolder = saveableStateHolder,
            stageController = stageController,
            coverController = coverController,
            regularStack = regularStack,
            initialReaderRouteString = savedReaderRouteString,
            initialReaderSuspendedByDetail = savedReaderSuspendedByDetail,
            initialReaderAnchoredToSubRoute = savedReaderAnchoredToSubRoute,
            onNextEntryId = { nextEntryId++ },
            onSaveReaderRouteString = { savedReaderRouteString = it },
            onSaveReaderSuspendedByDetail = { savedReaderSuspendedByDetail = it },
            onSaveReaderAnchoredToSubRoute = { savedReaderAnchoredToSubRoute = it },
            onActiveReaderBookIdChanged = { bookId ->
                BookshelfSettingsStore.recordActiveReaderBookId(application, bookId)
            },
        )
    }

    val latestOnReaderFullscreenChanged by rememberUpdatedState(onReaderFullscreenChanged)
    val latestOnStartupResumeReady by rememberUpdatedState(onStartupResumeReady)

    val isReaderFullscreen = navigator.activeEntry != null &&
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
            navigator.visibleEntry
                ?.takeIf { it.route.bookId == bookId }
                ?.let(navigator::cleanupReaderEntry)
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

    PredictiveBackHandler(
        enabled = navigator.activeEntry != null && !navigator.isSuspendedUnderRegular
    ) { progressFlow ->
        val session = navigator.beginReaderPredictiveBack(
            size = effectiveStageSize,
            density = density,
            isRtl = isRtl,
            cornerRadius = view.windowCornerRadius(),
            darkTheme = isDarkTheme,
        ) ?: return@PredictiveBackHandler
        try {
            progressFlow.collect { backEvent ->
                session.onProgress(backEvent)
            }
            session.onCommit()
        } catch (e: CancellationException) {
            session.onCancel()
            throw e
        }
    }

    PredictiveBackHandler(
        enabled = (navigator.activeEntry == null || navigator.isSuspendedUnderRegular) && regularStack.size > 1
    ) { progressFlow ->
        val session = navigator.beginRegularPredictiveBack(
            size = effectiveStageSize,
            density = density,
            isRtl = isRtl,
            cornerRadius = view.windowCornerRadius(),
            darkTheme = isDarkTheme,
        ) ?: return@PredictiveBackHandler
        try {
            progressFlow.collect { backEvent ->
                session.onProgress(backEvent)
            }
            session.onCommit()
        } catch (e: CancellationException) {
            session.onCancel()
            throw e
        }
    }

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
        if (openCloudTransfersTrigger > 0 && regularStack.lastOrNull()?.route != CloudTransfersRoute) {
            navigateTo(CloudTransfersRoute)
        }
    }

    val baseEntries = if (navigator.isSuspendedUnderRegular) {
        navigator.mountedRegularEntries.filter { it.key != regularStack.lastOrNull()?.key }
    } else {
        navigator.mountedRegularEntries
    }
    val rootEntry = baseEntries.firstOrNull { it.route == BookshelfRoute }
    val subEntries = baseEntries.filter { it.route != BookshelfRoute }

    val activeCoverBookId = if (navigator.isReaderInCoverHost && navigator.isCoverPresentation) {
        navigator.visibleEntry?.route?.bookId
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
            if (rootEntry != null) {
                key(rootEntry.key) {
                    val isInteractiveProvider: () -> Boolean = remember(navigator, stageController, rootEntry.key) {
                        {
                            navigator.activeEntry == null &&
                                !stageController.isClosing &&
                                !navigator.isCoverPredictiveSeeking &&
                                rootEntry.key == regularStack.lastOrNull()?.key
                        }
                    }
                    val isVisibleProvider: () -> Boolean = remember(navigator, rootEntry.key) {
                        {
                            navigator.visibleRegularEntries.any { it.key == rootEntry.key } &&
                                !(navigator.isSuspendedUnderRegular && rootEntry.key == regularStack.lastOrNull()?.key)
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .stagePageLayer(
                                controller = stageController,
                                pageKey = rootEntry.key,
                                isInteractiveProvider = isInteractiveProvider,
                                isVisibleProvider = isVisibleProvider,
                            )
                    ) {
                        RenderRegularDestination(
                            entry = rootEntry,
                            saveableStateHolder = saveableStateHolder,
                            application = application,
                            bookshelfViewModel = bookshelfViewModel,
                            historyViewModel = historyViewModel,
                            appearanceSettings = appearanceSettings,
                            isMainScreenTopActiveProvider = isMainScreenTopActiveProvider,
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
                            onMainAction = onMainAction,
                            navigateTo = navigateTo,
                            popBackStack = popBackStack,
                            onSearchBookshelfByEntity = onSearchBookshelfByEntity,
                        )
                    }
                }
            }

            if (navigator.isReaderInCoverHost) {
                if (navigator.isNonCoverReaderOpen) {
                    StageScrim(stageController)
                }
                val currentReader = navigator.visibleEntry
                if (currentReader != null) {
                    key(currentReader.key) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .stagePageLayer(
                                    controller = stageController,
                                    pageKey = currentReader.key,
                                    isInteractiveProvider = { navigator.isReaderInteractive },
                                )
                        ) {
                            RenderReaderDestination(
                                readerEntry = currentReader,
                                saveableStateHolder = saveableStateHolder,
                                application = application,
                                isParentTransitioning = navigator.isReaderTransitioning,
                                onBack = {
                                    navigator.closeReaderByClick(
                                        containerWidthPx = currentStageWidthPx,
                                        darkTheme = currentIsDarkTheme,
                                        isRtl = currentIsRtl,
                                    )
                                },
                                onNavigateToBookDetail = { bookId ->
                                    navigator.suspendReaderAndNavigateToDetail(
                                        bookId = bookId,
                                        containerWidthPx = currentStageWidthPx,
                                        darkTheme = currentIsDarkTheme,
                                        isRtl = currentIsRtl,
                                    )
                                },
                                onNavigateToCustomCss = {
                                    navigator.suspendReaderAndNavigate(
                                        route = CustomCssEditorRoute,
                                        containerWidthPx = currentStageWidthPx,
                                        darkTheme = currentIsDarkTheme,
                                        isRtl = currentIsRtl,
                                    )
                                },
                                onNavigateToFontSettings = {
                                    navigator.suspendReaderAndNavigate(
                                        route = ReaderFontSettingsRoute,
                                        containerWidthPx = currentStageWidthPx,
                                        darkTheme = currentIsDarkTheme,
                                        isRtl = currentIsRtl,
                                    )
                                },
                                onCoverChapterChanged = navigator::onCoverChapterChanged,
                                coverBackdropAlphaProvider = {
                                    if (navigator.isCoverPresentation) coverController.readerBackdropAlpha else 1f
                                },
                                coverBlurAlphaProvider = {
                                    if (navigator.isCoverPresentation) coverController.coverBlurAlpha else 1f
                                },
                                isCoverFlightActive = navigator.isCoverFlightActive,
                                isTransitionTargetVisible = !navigator.isReaderTransitioningOut && !navigator.isSuspendedUnderRegular,
                                appDarkTheme = isDarkTheme,
                                onInitialContentReady = latestOnStartupResumeReady,
                            )
                        }
                    }

                    if (navigator.isCoverPresentation && navigator.isCoverFlightActive) {
                        val flightBookId = currentReader.route.bookId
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
            subEntries.forEach { entry ->
                key(entry.key) {
                    if (stageController.isActive && entry.key == stageController.topKey) {
                        StageScrim(stageController)
                    }
                    val isInteractiveProvider: () -> Boolean = remember(navigator, stageController, entry.key) {
                        {
                            navigator.activeEntry == null &&
                                !stageController.isClosing &&
                                !navigator.isCoverPredictiveSeeking &&
                                entry.key == regularStack.lastOrNull()?.key
                        }
                    }
                    val isVisibleProvider: () -> Boolean = remember(navigator, entry.key) {
                        {
                            navigator.visibleRegularEntries.any { it.key == entry.key } &&
                                !(navigator.isSuspendedUnderRegular && entry.key == regularStack.lastOrNull()?.key)
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .stagePageLayer(
                                controller = stageController,
                                pageKey = entry.key,
                                isInteractiveProvider = isInteractiveProvider,
                                isVisibleProvider = isVisibleProvider,
                            )
                    ) {
                        RenderRegularDestination(
                            entry = entry,
                            saveableStateHolder = saveableStateHolder,
                            application = application,
                            bookshelfViewModel = bookshelfViewModel,
                            historyViewModel = historyViewModel,
                            appearanceSettings = appearanceSettings,
                            isMainScreenTopActiveProvider = isMainScreenTopActiveProvider,
                            onMainAction = onMainAction,
                            navigateTo = navigateTo,
                            popBackStack = popBackStack,
                            onSearchBookshelfByEntity = onSearchBookshelfByEntity,
                        )
                    }
                }
            }

            // 非封面宿主阅读器独立置顶挂载
            if (navigator.isNonCoverReaderOpen && !navigator.isReaderInCoverHost) {
                val currentReader = navigator.visibleEntry
                if (currentReader != null) {
                    key(currentReader.key) {
                        StageScrim(stageController)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .stagePageLayer(
                                    controller = stageController,
                                    pageKey = currentReader.key,
                                    isInteractiveProvider = { navigator.isReaderInteractive },
                                )
                        ) {
                            RenderReaderDestination(
                                readerEntry = currentReader,
                                saveableStateHolder = saveableStateHolder,
                                application = application,
                                isParentTransitioning = navigator.isReaderTransitioning,
                                onBack = {
                                    navigator.closeReaderByClick(
                                        containerWidthPx = currentStageWidthPx,
                                        darkTheme = currentIsDarkTheme,
                                        isRtl = currentIsRtl,
                                    )
                                },
                                onNavigateToBookDetail = { bookId ->
                                    navigator.suspendReaderAndNavigateToDetail(
                                        bookId = bookId,
                                        containerWidthPx = currentStageWidthPx,
                                        darkTheme = currentIsDarkTheme,
                                        isRtl = currentIsRtl,
                                    )
                                },
                                onNavigateToCustomCss = {
                                    navigator.suspendReaderAndNavigate(
                                        route = CustomCssEditorRoute,
                                        containerWidthPx = currentStageWidthPx,
                                        darkTheme = currentIsDarkTheme,
                                        isRtl = currentIsRtl,
                                    )
                                },
                                onNavigateToFontSettings = {
                                    navigator.suspendReaderAndNavigate(
                                        route = ReaderFontSettingsRoute,
                                        containerWidthPx = currentStageWidthPx,
                                        darkTheme = currentIsDarkTheme,
                                        isRtl = currentIsRtl,
                                    )
                                },
                                onCoverChapterChanged = navigator::onCoverChapterChanged,
                                isTransitionTargetVisible = !navigator.isReaderTransitioningOut && !navigator.isSuspendedUnderRegular,
                                appDarkTheme = isDarkTheme,
                                onInitialContentReady = latestOnStartupResumeReady,
                            )
                        }
                    }
                }
            }

            // 在全屏阅读器之上挂起打开的常规页面
            if (navigator.isSuspendedUnderRegular) {
                val topDetailEntry = navigator.visibleRegularEntries.find { it.key == regularStack.lastOrNull()?.key }
                if (topDetailEntry != null) {
                    key(topDetailEntry.key) {
                        StageScrim(stageController)

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .stagePageLayer(
                                    controller = stageController,
                                    pageKey = topDetailEntry.key,
                                    isInteractiveProvider = { !stageController.isClosing && !navigator.isCoverPredictiveSeeking },
                                )
                        ) {
                            RenderRegularDestination(
                                entry = topDetailEntry,
                                saveableStateHolder = saveableStateHolder,
                                application = application,
                                bookshelfViewModel = bookshelfViewModel,
                                historyViewModel = historyViewModel,
                                appearanceSettings = appearanceSettings,
                                isMainScreenTopActiveProvider = isMainScreenTopActiveProvider,
                                onMainAction = onMainAction,
                                navigateTo = navigateTo,
                                popBackStack = popBackStack,
                                onSearchBookshelfByEntity = onSearchBookshelfByEntity,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun RegularRoute.isSettingsSubRoute(): Boolean = when (this) {
    AppearanceSettingsRoute,
    PalettePreviewRoute,
    BookshelfSettingsRoute,
    CategoryManagementRoute,
    GroupAliasManagementRoute,
    StorageSettingsRoute,
    BookManagementSettingsRoute,
    ReaderSettingsRoute,
    CustomCssEditorRoute,
    ReaderFontSettingsRoute,
    AboutSettingsRoute,
    LicensesRoute,
    AccountsSettingsRoute -> true
    else -> false
}

/**
 * 渲染常规页面栈中的单个目的地。
 */
@Composable
private fun RenderRegularDestination(
    entry: AperireNavEntry<RegularRoute>,
    saveableStateHolder: SaveableStateHolder,
    application: Application,
    bookshelfViewModel: BookshelfViewModel,
    historyViewModel: HistoryViewModel,
    appearanceSettings: AppearanceSettings,
    isMainScreenTopActiveProvider: () -> Boolean,
    mainScreenAlphaProvider: () -> Float = { 1f },
    navBarHideProgressProvider: () -> Float = { 0f },
    onMainAction: (MainNavAction) -> Unit,
    navigateTo: (AperireRoute) -> Unit,
    popBackStack: () -> Unit,
    onSearchBookshelfByEntity: (BookshelfSearchEntityFilter) -> Unit,
) {
    val settingsTopBarTransferAction: (@Composable RowScope.() -> Unit)? = if (entry.route.isSettingsSubRoute()) {
        val openTransfers = remember(navigateTo) { { navigateTo(CloudTransfersRoute) } }
        remember(openTransfers) {
            {
                CloudTransferTopBarAction(
                    onClick = openTransfers,
                )
            }
        }
    } else {
        null
    }

    CompositionLocalProvider(
        LocalViewModelStoreOwner provides entry,
        LocalLifecycleOwner provides entry,
        LocalSavedStateRegistryOwner provides entry,
        LocalScaffoldTopBarLeadingAction provides settingsTopBarTransferAction,
    ) {
        saveableStateHolder.SaveableStateProvider(key = entry.key) {
            when (val route = entry.route) {
                BookshelfRoute -> {
                    MainScreen(
                        onAction = onMainAction,
                        bookshelfViewModel = bookshelfViewModel,
                        historyViewModel = historyViewModel,
                        appearanceSettings = appearanceSettings,
                        isTopActiveProvider = isMainScreenTopActiveProvider,
                        mainScreenAlphaProvider = mainScreenAlphaProvider,
                        navBarHideProgressProvider = navBarHideProgressProvider,
                    )
                }

                BookshelfImportRoute -> {
                    val importViewModel: BookImportViewModel = viewModel()
                    BookImportScreen(
                        viewModel = importViewModel,
                        onBack = popBackStack,
                        onNavigateToSettings = { navigateTo(BookManagementSettingsRoute) },
                        onNavigateToAccounts = { navigateTo(AccountsSettingsRoute) },
                        onOpenCloudTransfers = { navigateTo(CloudTransfersRoute) }
                    )
                }

                CloudTransfersRoute -> {
                    CloudTransfersScreen(
                        onBack = popBackStack,
                        onOpenBook = { bookId -> navigateTo(ReaderRoute(bookId)) },
                        onOpenBookDetail = { bookId -> navigateTo(BookDetailRoute(bookId)) },
                    )
                }

                ReadingStatsRoute -> {
                    ReadingStatsScreen(
                        viewModel = historyViewModel,
                        onBack = popBackStack,
                        onOpenBookDetail = { bookId -> navigateTo(BookDetailRoute(bookId)) }
                    )
                }

                is BookDetailRoute -> {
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

                AppearanceSettingsRoute -> {
                    val appearanceViewModel: AppearanceSettingsViewModel = viewModel()
                    AppearanceSettingsScreen(
                        viewModel = appearanceViewModel,
                        onBack = popBackStack,
                        onNavigateToPalettePreview = { navigateTo(PalettePreviewRoute) },
                    )
                }

                PalettePreviewRoute -> {
                    val appearanceViewModel: AppearanceSettingsViewModel = viewModel()
                    val settings by appearanceViewModel.settings.collectAsState()
                    PalettePreviewScreen(
                        settings = settings,
                        onBack = popBackStack,
                    )
                }

                BookshelfSettingsRoute -> {
                    val bookshelfSettingsViewModel: BookshelfSettingsViewModel = viewModel()
                    BookshelfSettingsScreen(
                        viewModel = bookshelfSettingsViewModel,
                        onBack = popBackStack,
                        onNavigateToCategoryManagement = { navigateTo(CategoryManagementRoute) },
                        onNavigateToGroupAliasManagement = { navigateTo(GroupAliasManagementRoute) },
                    )
                }

                CategoryManagementRoute -> {
                    val categoryManagementViewModel: CategoryManagementViewModel = viewModel()
                    CategoryManagementScreen(
                        viewModel = categoryManagementViewModel,
                        onBack = popBackStack,
                    )
                }

                GroupAliasManagementRoute -> {
                    val groupAliasManagementViewModel: GroupAliasManagementViewModel = viewModel()
                    GroupAliasManagementScreen(
                        viewModel = groupAliasManagementViewModel,
                        onBack = popBackStack,
                    )
                }

                StorageSettingsRoute -> {
                    StorageSettingsScreen(onBack = popBackStack)
                }

                BookManagementSettingsRoute -> {
                    val bookManagementViewModel: BookManagementSettingsViewModel = viewModel()
                    BookManagementSettingsScreen(
                        viewModel = bookManagementViewModel,
                        onBack = popBackStack,
                        onNavigateToImport = { navigateTo(BookshelfImportRoute) },
                        onNavigateToAccounts = { navigateTo(AccountsSettingsRoute) },
                    )
                }

                ReaderSettingsRoute -> {
                    ReaderSettingsScreen(
                        onBack = popBackStack,
                        onNavigateToCustomCss = { navigateTo(CustomCssEditorRoute) },
                        onNavigateToFontSettings = { navigateTo(ReaderFontSettingsRoute) },
                    )
                }

                CustomCssEditorRoute -> {
                    CustomCssEditorScreen(onBack = popBackStack)
                }

                ReaderFontSettingsRoute -> {
                    ReaderFontSettingsScreen(onBack = popBackStack)
                }

                AboutSettingsRoute -> {
                    AboutSettingsScreen(
                        onBack = popBackStack,
                        onNavigateToLicenses = { navigateTo(LicensesRoute) },
                    )
                }

                LicensesRoute -> {
                    LicensesScreen(onBack = popBackStack)
                }

                AccountsSettingsRoute -> {
                    val accountsViewModel: AccountsSettingsViewModel = viewModel()
                    AccountsSettingsScreen(
                        viewModel = accountsViewModel,
                        onBack = popBackStack,
                    )
                }
            }
        }
    }
}

/**
 * 渲染独立全屏阅读器目的地。
 */
@Composable
private fun RenderReaderDestination(
    readerEntry: AperireNavEntry<ReaderRoute>,
    saveableStateHolder: SaveableStateHolder,
    application: Application,
    isParentTransitioning: Boolean,
    onBack: () -> Unit,
    onNavigateToBookDetail: (Long) -> Unit,
    onNavigateToCustomCss: () -> Unit = {},
    onNavigateToFontSettings: () -> Unit = {},
    onCoverChapterChanged: (Boolean) -> Unit,
    coverBackdropAlphaProvider: () -> Float = { 1f },
    coverBlurAlphaProvider: () -> Float = { 1f },
    isCoverFlightActive: Boolean = false,
    isTransitionTargetVisible: Boolean = true,
    appDarkTheme: Boolean? = null,
    onInitialContentReady: () -> Unit = {},
) {
    CompositionLocalProvider(
        LocalViewModelStoreOwner provides readerEntry,
        LocalLifecycleOwner provides readerEntry,
        LocalSavedStateRegistryOwner provides readerEntry,
    ) {
        saveableStateHolder.SaveableStateProvider(key = readerEntry.key) {
            val route = readerEntry.route
            val readerViewModel: ReaderViewModel = viewModel(
                key = "ReaderViewModel_${route.bookId}_${route.initialChapterIndex}",
                factory = ReaderViewModel.provideFactory(
                    application,
                    route.bookId,
                    route.initialChapterIndex,
                ),
            )
            ReaderScreen(
                viewModel = readerViewModel,
                initialChapterIndex = route.initialChapterIndex,
                isOpeningAsCover = route.isOpeningAsCover,
                onBack = onBack,
                onNavigateToBookDetail = onNavigateToBookDetail,
                onNavigateToCustomCss = onNavigateToCustomCss,
                onNavigateToFontSettings = onNavigateToFontSettings,
                coverBackdropAlphaProvider = coverBackdropAlphaProvider,
                coverBlurAlphaProvider = coverBlurAlphaProvider,
                isCoverFlightActive = isCoverFlightActive,
                isTransitionTargetVisible = isTransitionTargetVisible,
                isParentTransitioning = isParentTransitioning,
                onCoverChapterChanged = onCoverChapterChanged,
                appDarkTheme = appDarkTheme,
                onInitialContentReady = onInitialContentReady,
            )
        }
    }
}
