package com.dollchestra.aperire.ui.navigation

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.ExperimentalTransitionApi
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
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
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.ui.MainScreen
import com.dollchestra.aperire.ui.library.BookDetailScreen
import com.dollchestra.aperire.ui.library.BookDetailViewModel
import com.dollchestra.aperire.ui.library.BookImportScreen
import com.dollchestra.aperire.ui.library.BookImportViewModel
import com.dollchestra.aperire.ui.library.BookshelfViewModel
import com.dollchestra.aperire.ui.reader.ReaderScreen
import com.dollchestra.aperire.ui.reader.ReaderViewModel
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
import com.dollchestra.aperire.ui.settings.CustomCssEditorScreen
import com.dollchestra.aperire.ui.settings.LicensesScreen
import com.dollchestra.aperire.ui.settings.PalettePreviewScreen
import com.dollchestra.aperire.ui.settings.ReaderFontSettingsScreen
import com.dollchestra.aperire.ui.settings.ReaderSettingsScreen
import com.dollchestra.aperire.ui.settings.StorageSettingsScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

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
@OptIn(ExperimentalTransitionApi::class)
@Stable
internal class NavigationState(
    private val application: Application,
    private val scope: CoroutineScope,
    private val saveableStateHolder: SaveableStateHolder,
    val stageController: AospStageTransitionController,
    val regularStack: SnapshotStateList<AperireNavEntry<RegularRoute>>,
    val coverTransitionState: SeekableTransitionState<Boolean>,
    initialReaderRouteString: String?,
    initialReaderSuspendedByDetail: Boolean,
    private val onNextEntryId: () -> Int,
    private val onSaveReaderRouteString: (String?) -> Unit,
    private val onSaveReaderSuspendedByDetail: (Boolean) -> Unit,
) {
    private var coverTransitionJob: Job? = null

    var readerStageState: ReaderStageState by mutableStateOf(ReaderStageState.Closed)
        private set

    init {
        val restoredRoute = resolveInitialReaderRoute(initialReaderRouteString)
        if (restoredRoute == null) {
            if (initialReaderRouteString != null) {
                onSaveReaderRouteString(null)
            }
            if (initialReaderSuspendedByDetail) {
                onSaveReaderSuspendedByDetail(false)
            }
            if (coverTransitionState.currentState) {
                launchCoverTransition { coverTransitionState.snapTo(false) }
            }
        } else {
            val restoredEntry = AperireNavEntry(
                key = "reader_restored_${restoredRoute.bookId}",
                route = restoredRoute,
                application = application,
            )
            val isCover = restoredRoute.isOpeningAsCover
            readerStageState = when {
                initialReaderSuspendedByDetail -> ReaderStageState.SuspendedUnderRegular(
                    entry = restoredEntry,
                    isCover = isCover,
                )
                isCover -> ReaderStageState.ActiveCover(restoredEntry)
                else -> ReaderStageState.ActiveContent(restoredEntry)
            }
            if (coverTransitionState.currentState != isCover) {
                launchCoverTransition { coverTransitionState.snapTo(isCover) }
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
            currentVisibleReader != null && !isSuspendedUnderRegular && !isCoverPresentation && !stageController.isActive -> {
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

    private fun cancelCoverTransitionJob() {
        coverTransitionJob?.cancel()
        coverTransitionJob = null
    }

    // LAZY 启动确保 coverTransitionJob 在协程体执行 finally 前已完成赋值（兼容 Unconfined 调度器）
    private fun launchCoverTransition(block: suspend () -> Unit): Job {
        cancelCoverTransitionJob()
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val self = coroutineContext[Job]
            try {
                block()
            } finally {
                if (coverTransitionJob === self) {
                    coverTransitionJob = null
                }
            }
        }
        coverTransitionJob = job
        job.start()
        return job
    }

    private fun resumeSuspendedReader() {
        val current = readerStageState as? ReaderStageState.SuspendedUnderRegular ?: return
        readerStageState = if (current.isCover) {
            ReaderStageState.ActiveCover(current.entry)
        } else {
            ReaderStageState.ActiveContent(current.entry)
        }
        onSaveReaderSuspendedByDetail(false)
    }

    fun cleanupReaderEntry(readerEntry: AperireNavEntry<ReaderRoute>) {
        if (visibleEntry?.key != readerEntry.key) return
        readerStageState = ReaderStageState.Closed
        onSaveReaderRouteString(null)
        onSaveReaderSuspendedByDetail(false)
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
    ) {
        cancelCoverTransitionJob()
        stageController.completePendingCloseNow()
        stageController.reset()
        if (isSuspendedUnderRegular) {
            regularStack.find { it.route is BookDetailRoute }?.let(::removeRegularEntryAndCleanup)
        }
        visibleEntry?.let(::cleanupReaderEntry)

        val id = onNextEntryId()
        val entry = AperireNavEntry(
            key = "reader_${id}_${route.bookId}",
            route = route,
            application = application,
        )
        onSaveReaderRouteString(route.serialize())
        onSaveReaderSuspendedByDetail(false)

        if (route.isOpeningAsCover) {
            readerStageState = ReaderStageState.OpeningCover(entry)
            launchCoverTransition {
                coverTransitionState.animateTo(
                    targetState = true,
                    animationSpec = BookCoverTransitionDefaults.StateSpring,
                )
                if (readerStageState == ReaderStageState.OpeningCover(entry)) {
                    readerStageState = ReaderStageState.ActiveCover(entry)
                }
            }
        } else {
            readerStageState = ReaderStageState.ActiveContent(entry)
            launchCoverTransition {
                coverTransitionState.snapTo(false)
            }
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
                launchCoverTransition {
                    coverTransitionState.animateTo(
                        targetState = false,
                        animationSpec = BookCoverTransitionDefaults.StateSpring,
                    )
                    if (readerStageState == ReaderStageState.ClosingCover(readerEntry)) {
                        cleanupReaderEntry(readerEntry)
                    }
                }
            }

            is ReaderStageState.ActiveContent -> {
                val readerEntry = current.entry
                val enteringBottom = regularStack.lastOrNull() ?: return
                readerStageState = ReaderStageState.ClosingContent(readerEntry)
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
    ) {
        stageController.completePendingCloseNow()
        when (route) {
            is ReaderRoute -> openReader(route, containerWidthPx, darkTheme, isRtl)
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
                readerStageState = ReaderStageState.SuspendedUnderRegular(current.entry, isCover = true)
                onSaveReaderSuspendedByDetail(true)
            }
            is ReaderStageState.ActiveContent -> {
                readerStageState = ReaderStageState.SuspendedUnderRegular(current.entry, isCover = false)
                onSaveReaderSuspendedByDetail(true)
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

    fun onCoverChapterChanged(isCover: Boolean) {
        when (val current = readerStageState) {
            is ReaderStageState.OpeningCover,
            is ReaderStageState.ActiveCover -> {
                if (!isCover) {
                    readerStageState = ReaderStageState.ActiveContent(current.entry)
                    launchCoverTransition {
                        coverTransitionState.snapTo(false)
                    }
                }
            }
            is ReaderStageState.ActiveContent -> {
                if (isCover) {
                    readerStageState = ReaderStageState.ActiveCover(current.entry)
                    launchCoverTransition {
                        coverTransitionState.snapTo(true)
                    }
                }
            }
            is ReaderStageState.Closed,
            is ReaderStageState.SuspendedUnderRegular,
            is ReaderStageState.CoverPredictiveBack,
            is ReaderStageState.ClosingCover,
            is ReaderStageState.ClosingContent -> Unit
        }
    }

    suspend fun handleReaderPredictiveBack(
        progressFlow: Flow<BackEventCompat>,
        size: IntSize,
        density: Float,
        isRtl: Boolean,
        cornerRadius: Float,
        darkTheme: Boolean,
    ) {
        stageController.completePendingCloseNow()
        val enteringBottom = regularStack.lastOrNull() ?: return
        when (val current = readerStageState) {
            is ReaderStageState.Closed,
            is ReaderStageState.SuspendedUnderRegular,
            is ReaderStageState.CoverPredictiveBack,
            is ReaderStageState.ClosingCover,
            is ReaderStageState.ClosingContent -> return

            is ReaderStageState.OpeningCover,
            is ReaderStageState.ActiveCover -> {
                val readerEntry = current.entry
                cancelCoverTransitionJob()
                readerStageState = ReaderStageState.CoverPredictiveBack(readerEntry)
                try {
                    progressFlow.collect { backEvent ->
                        coverTransitionState.seekTo(
                            fraction = backEvent.progress.coerceIn(0f, 1f),
                            targetState = false,
                        )
                    }
                    if (readerStageState != ReaderStageState.CoverPredictiveBack(readerEntry)) {
                        return
                    }
                    readerStageState = ReaderStageState.ClosingCover(readerEntry)
                    launchCoverTransition {
                        coverTransitionState.animateTo(
                            targetState = false,
                            animationSpec = BookCoverTransitionDefaults.StateSpring,
                        )
                        if (readerStageState == ReaderStageState.ClosingCover(readerEntry)) {
                            cleanupReaderEntry(readerEntry)
                        }
                    }
                } catch (e: CancellationException) {
                    if (readerStageState == ReaderStageState.CoverPredictiveBack(readerEntry)) {
                        readerStageState = ReaderStageState.ActiveCover(readerEntry)
                        launchCoverTransition {
                            coverTransitionState.animateTo(
                                targetState = true,
                                animationSpec = BookCoverTransitionDefaults.StateSpring,
                            )
                        }
                    }
                    throw e
                }
            }

            is ReaderStageState.ActiveContent -> {
                val readerEntry = current.entry
                stageController.collectPredictiveBackGesture(
                    progressFlow = progressFlow,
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
                if (readerStageState == ReaderStageState.ActiveContent(readerEntry) && stageController.isClosing) {
                    readerStageState = ReaderStageState.ClosingContent(readerEntry)
                }
            }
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
        stageController.completePendingCloseNow()
        val stackSnapshot = regularStack.toList()
        if (stackSnapshot.size <= 1) return
        val closingEntry = stackSnapshot.last()
        val suspendedState = readerStageState as? ReaderStageState.SuspendedUnderRegular
        val enteringBottomKey = suspendedState?.entry?.key ?: stackSnapshot[stackSnapshot.lastIndex - 1].key

        stageController.collectPredictiveBackGesture(
            progressFlow = progressFlow,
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

    fun disposeAll() {
        cancelCoverTransitionJob()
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
@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalTransitionApi::class)
@Composable
fun AperireNavigation(
    bookshelfViewModel: BookshelfViewModel = viewModel(),
    appearanceSettings: AppearanceSettings = AppearanceSettings(),
) {
    val context = LocalContext.current
    val application = context.applicationContext as Application
    val scope = rememberCoroutineScope()
    val saveableStateHolder = rememberSaveableStateHolder()
    val stageController = rememberAospStageTransitionController()

    var nextEntryId by rememberSaveable { mutableIntStateOf(1) }
    var savedReaderRouteString by rememberSaveable { mutableStateOf<String?>(null) }
    var savedReaderSuspendedByDetail by rememberSaveable { mutableStateOf(false) }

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
    val coverTransitionState = remember {
        SeekableTransitionState(initialReaderRoute?.isOpeningAsCover == true)
    }
    val coverTransition = rememberTransition(coverTransitionState, label = "CoverReaderSharedTransition")

    val navigator = remember(application, scope, saveableStateHolder, stageController, regularStack, coverTransitionState) {
        NavigationState(
            application = application,
            scope = scope,
            saveableStateHolder = saveableStateHolder,
            stageController = stageController,
            regularStack = regularStack,
            coverTransitionState = coverTransitionState,
            initialReaderRouteString = savedReaderRouteString,
            initialReaderSuspendedByDetail = savedReaderSuspendedByDetail,
            onNextEntryId = { nextEntryId++ },
            onSaveReaderRouteString = { savedReaderRouteString = it },
            onSaveReaderSuspendedByDetail = { savedReaderSuspendedByDetail = it },
        )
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
        navigator.handleReaderPredictiveBack(
            progressFlow = progressFlow,
            size = effectiveStageSize,
            density = density,
            isRtl = isRtl,
            cornerRadius = view.windowCornerRadius(),
            darkTheme = isDarkTheme,
        )
    }

    PredictiveBackHandler(
        enabled = (navigator.activeEntry == null || navigator.isSuspendedUnderRegular) && regularStack.size > 1
    ) { progressFlow ->
        navigator.handleRegularPredictiveBack(
            progressFlow = progressFlow,
            size = effectiveStageSize,
            density = density,
            isRtl = isRtl,
            cornerRadius = view.windowCornerRadius(),
            darkTheme = isDarkTheme,
        )
    }

    val currentStageWidthPx by rememberUpdatedState(effectiveStageSize.width.toFloat())
    val currentIsRtl by rememberUpdatedState(isRtl)
    val currentIsDarkTheme by rememberUpdatedState(isDarkTheme)

    val navigateTo: (AperireRoute) -> Unit = remember(navigator) {
        { route -> navigator.navigateTo(route, currentStageWidthPx, currentIsDarkTheme, currentIsRtl) }
    }
    val popBackStack: () -> Unit = remember(navigator) {
        { navigator.popBackStackByClick(currentStageWidthPx, currentIsDarkTheme, currentIsRtl) }
    }

    SharedTransitionLayout {
        val sharedTransitionScope = this

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .onSizeChanged {
                    if (stageSize != it) {
                        stageSize = it
                    }
                }
        ) {
            // 常规页面舞台
            coverTransition.AnimatedVisibility(
                visible = { isCoverMode -> !isCoverMode },
                enter = fadeIn(tween(durationMillis = 220, easing = FastOutSlowInEasing), initialAlpha = 0f),
                exit = fadeOut(tween(durationMillis = 200, easing = FastOutLinearInEasing), targetAlpha = 0f),
            ) {
                val coverSharedVisibilityScope = this
                val isCoverTransitioning = coverTransition.isRunning || coverTransition.currentState || coverTransition.targetState
                val activeCoverBookId = if (navigator.isCoverPresentation && isCoverTransitioning) {
                    navigator.visibleEntry?.route?.bookId
                } else {
                    null
                }

                val transitionProgress by coverTransition.animateFloat(
                    transitionSpec = { BookCoverTransitionDefaults.StateSpring },
                    label = "cover_transition_progress",
                ) { isCoverMode ->
                    if (isCoverMode) 0f else 1f
                }

                val activeCoverTransition = if (activeCoverBookId != null) {
                    val p = transitionProgress.coerceIn(0f, 1f)
                    val baseAlpha = if (p <= 0.70f) {
                        0f
                    } else {
                        val t = (p - 0.70f) / 0.30f
                        (t * t).coerceIn(0f, 1f)
                    }
                    ActiveCoverTransition(bookId = activeCoverBookId, baseAlpha = baseAlpha)
                } else {
                    null
                }

                CompositionLocalProvider(
                    LocalSharedTransitionScope provides sharedTransitionScope,
                    LocalNavAnimatedVisibilityScope provides coverSharedVisibilityScope,
                    LocalActiveCoverTransition provides activeCoverTransition,
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        val baseEntries = if (navigator.isSuspendedUnderRegular) {
                            navigator.visibleRegularEntries.filter { it.key != regularStack.lastOrNull()?.key }
                        } else {
                            navigator.visibleRegularEntries
                        }
                        baseEntries.forEachIndexed { index, entry ->
                            key(entry.key) {
                                if (index > 0) {
                                    StageScrim(stageController)
                                }
                                val isInteractive = navigator.activeEntry == null &&
                                    !stageController.isClosing &&
                                    !navigator.isCoverPredictiveSeeking &&
                                    entry.key == regularStack.lastOrNull()?.key

                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .stagePageLayer(
                                            controller = stageController,
                                            pageKey = entry.key,
                                            isInteractive = isInteractive,
                                        )
                                ) {
                                    RenderRegularDestination(
                                        entry = entry,
                                        saveableStateHolder = saveableStateHolder,
                                        application = application,
                                        bookshelfViewModel = bookshelfViewModel,
                                        appearanceSettings = appearanceSettings,
                                        isMainScreenTopActive = navigator.isMainScreenTopActive,
                                        navigateTo = navigateTo,
                                        popBackStack = popBackStack,
                                        sharedTransitionScope = sharedTransitionScope,
                                        coverAnimatedVisibilityScope = coverSharedVisibilityScope,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (navigator.isNonCoverReaderOpen) {
                StageScrim(stageController)
            }

            // 全屏阅读器舞台
            coverTransition.AnimatedVisibility(
                visible = { isCoverMode -> isCoverMode || navigator.isNonCoverReaderOpen },
                enter = EnterTransition.None,
                exit = if (navigator.isCoverPresentation) {
                    fadeOut(tween(durationMillis = 180, easing = FastOutLinearInEasing))
                } else {
                    ExitTransition.None
                },
            ) {
                val readerVisibilityScope = this
                val currentReader = navigator.visibleEntry
                if (currentReader != null) {
                    key(currentReader.key) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .stagePageLayer(
                                    controller = stageController,
                                    pageKey = currentReader.key,
                                    isInteractive = navigator.isReaderInteractive,
                                )
                        ) {
                            RenderReaderDestination(
                                readerEntry = currentReader,
                                saveableStateHolder = saveableStateHolder,
                                application = application,
                                isParentTransitioning = navigator.isReaderTransitioningOut,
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
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = readerVisibilityScope,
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
                        val isInteractive = !stageController.isClosing && !navigator.isCoverPredictiveSeeking

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .stagePageLayer(
                                    controller = stageController,
                                    pageKey = topDetailEntry.key,
                                    isInteractive = isInteractive,
                                )
                        ) {
                            RenderRegularDestination(
                                entry = topDetailEntry,
                                saveableStateHolder = saveableStateHolder,
                                application = application,
                                bookshelfViewModel = bookshelfViewModel,
                                appearanceSettings = appearanceSettings,
                                isMainScreenTopActive = false,
                                navigateTo = navigateTo,
                                popBackStack = popBackStack,
                                sharedTransitionScope = sharedTransitionScope,
                                coverAnimatedVisibilityScope = null,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 渲染常规页面栈中的单个目的地。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun RenderRegularDestination(
    entry: AperireNavEntry<RegularRoute>,
    saveableStateHolder: SaveableStateHolder,
    application: Application,
    bookshelfViewModel: BookshelfViewModel,
    appearanceSettings: AppearanceSettings,
    isMainScreenTopActive: Boolean,
    navigateTo: (AperireRoute) -> Unit,
    popBackStack: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    coverAnimatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    CompositionLocalProvider(
        LocalViewModelStoreOwner provides entry,
        LocalLifecycleOwner provides entry,
        LocalSavedStateRegistryOwner provides entry,
    ) {
        saveableStateHolder.SaveableStateProvider(key = entry.key) {
            when (val route = entry.route) {
                BookshelfRoute -> {
                    MainScreen(
                        onAction = { action ->
                            when (action) {
                                is MainNavAction.OpenBook -> navigateTo(
                                    ReaderRoute(action.bookId, action.chapterIndex, action.isOpeningAsCover)
                                )
                                is MainNavAction.OpenBookDetail -> navigateTo(BookDetailRoute(action.bookId))
                                MainNavAction.OpenImport -> navigateTo(BookshelfImportRoute)
                                MainNavAction.OpenCategoryManagement -> navigateTo(CategoryManagementRoute)
                                MainNavAction.OpenAccounts -> navigateTo(AccountsSettingsRoute)
                                is MainNavAction.OpenSettingsCategory -> navigateTo(action.category.toRoute())
                            }
                        },
                        bookshelfViewModel = bookshelfViewModel,
                        appearanceSettings = appearanceSettings,
                        isTopActive = isMainScreenTopActive,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = coverAnimatedVisibilityScope,
                    )
                }

                BookshelfImportRoute -> {
                    val importViewModel: BookImportViewModel = viewModel()
                    BookImportScreen(
                        viewModel = importViewModel,
                        onBack = popBackStack,
                        onNavigateToSettings = { navigateTo(BookManagementSettingsRoute) }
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
                        onUpdateDarkMode = { mode -> appearanceViewModel.setDarkMode(mode) },
                        onBack = popBackStack,
                    )
                }

                BookshelfSettingsRoute -> {
                    val bookshelfSettingsViewModel: BookshelfSettingsViewModel = viewModel()
                    BookshelfSettingsScreen(
                        viewModel = bookshelfSettingsViewModel,
                        onBack = popBackStack,
                        onNavigateToCategoryManagement = { navigateTo(CategoryManagementRoute) },
                    )
                }

                CategoryManagementRoute -> {
                    val bookshelfSettingsViewModel: BookshelfSettingsViewModel = viewModel()
                    CategoryManagementScreen(
                        viewModel = bookshelfSettingsViewModel,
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
@OptIn(ExperimentalSharedTransitionApi::class)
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
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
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
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                isParentTransitioning = isParentTransitioning,
                onCoverChapterChanged = onCoverChapterChanged,
            )
        }
    }
}
