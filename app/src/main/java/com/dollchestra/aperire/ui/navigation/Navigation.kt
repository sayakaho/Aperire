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
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
        savedStateRegistryController.performRestore(restoredState)
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    override val defaultViewModelProviderFactory: ViewModelProvider.Factory
        get() = ViewModelProvider.AndroidViewModelFactory.getInstance(application)

    override val defaultViewModelCreationExtras: CreationExtras
        get() = MutableCreationExtras().apply {
            set(ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY, application)
            set(SAVED_STATE_REGISTRY_OWNER_KEY, this@AperireNavEntry)
            set(VIEW_MODEL_STORE_OWNER_KEY, this@AperireNavEntry)
        }

    fun clear() {
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }
}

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
    var activeReaderEntry by mutableStateOf(
        initialReaderRouteString?.let { raw ->
            (deserializeRoute(raw) as? ReaderRoute)?.let { r ->
                AperireNavEntry(
                    key = "reader_restored_${r.bookId}",
                    route = r,
                    application = application,
                )
            }
        }
    )
        private set

    var retainedReaderEntry by mutableStateOf(activeReaderEntry)
        private set

    var isReaderSuspendedByDetail by mutableStateOf(initialReaderSuspendedByDetail)
        private set

    var isCurrentReaderAtCover by mutableStateOf(false)
        private set

    var isNonCoverReaderOpen by mutableStateOf(activeReaderEntry != null)
        private set

    var isCoverPredictiveSeeking by mutableStateOf(false)
        private set

    val isReaderOpen: Boolean
        get() = activeReaderEntry != null || retainedReaderEntry != null

    val isMainScreenTopActive: Boolean
        get() = regularStack.size == 1 && activeReaderEntry == null && !isCoverPredictiveSeeking

    val visibleRegularEntries: List<AperireNavEntry<RegularRoute>> by derivedStateOf {
        val stack = regularStack.toList()
        val reader = activeReaderEntry
        val bKey = stageController.bottomKey
        val tKey = stageController.topKey
        when {
            reader != null && !isReaderSuspendedByDetail && stageController.isActive && bKey != null -> {
                listOfNotNull(stack.find { it.key == bKey } ?: stack.lastOrNull())
            }
            reader != null && !isReaderSuspendedByDetail && !isCurrentReaderAtCover && !stageController.isActive -> {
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

    private fun updateSuspendedByDetail(value: Boolean) {
        isReaderSuspendedByDetail = value
        onSaveReaderSuspendedByDetail(value)
    }

    fun cleanupReaderEntry(readerEntry: AperireNavEntry<ReaderRoute>) {
        if (activeReaderEntry?.key == readerEntry.key) {
            activeReaderEntry = null
        }
        if (retainedReaderEntry?.key == readerEntry.key) {
            retainedReaderEntry = null
        }
        onSaveReaderRouteString(null)
        isNonCoverReaderOpen = false
        saveableStateHolder.removeState(readerEntry.key)
        readerEntry.clear()
    }

    fun removeRegularEntryAndCleanup(entry: AperireNavEntry<RegularRoute>) {
        regularStack.remove(entry)
        saveableStateHolder.removeState(entry.key)
        entry.clear()
    }

    fun openReader(route: ReaderRoute, density: Float, isRtl: Boolean) {
        stageController.completePendingCloseNow()
        stageController.reset()
        if (isReaderSuspendedByDetail) {
            updateSuspendedByDetail(false)
            regularStack.find { it.route is BookDetailRoute }?.let(::removeRegularEntryAndCleanup)
        }
        retainedReaderEntry?.let { old ->
            if (activeReaderEntry?.key != old.key) {
                saveableStateHolder.removeState(old.key)
                old.clear()
            }
        }
        val id = onNextEntryId()
        val entry = AperireNavEntry(
            key = "reader_${id}_${route.bookId}",
            route = route,
            application = application,
        )
        onSaveReaderRouteString(route.serialize())
        isCurrentReaderAtCover = route.isOpeningAsCover
        retainedReaderEntry = entry
        activeReaderEntry = entry

        if (route.isOpeningAsCover) {
            isNonCoverReaderOpen = false
            scope.launch {
                coverTransitionState.animateTo(
                    targetState = true,
                    animationSpec = BookCoverTransitionDefaults.StateSpring,
                )
            }
        } else {
            isNonCoverReaderOpen = true
            scope.launch {
                coverTransitionState.snapTo(false)
            }
            val previousTop = regularStack.last()
            stageController.startForwardOpen(
                exitingBottomKey = previousTop.key,
                enteringTopKey = entry.key,
                density = density,
                isRtl = isRtl,
            )
        }
    }

    fun closeReaderByClick(density: Float, isRtl: Boolean) {
        val readerEntry = activeReaderEntry ?: return
        if (stageController.isClosing || isCoverPredictiveSeeking) return
        if (isCurrentReaderAtCover) {
            activeReaderEntry = null
            isNonCoverReaderOpen = false
            scope.launch {
                coverTransitionState.animateTo(
                    targetState = false,
                    animationSpec = BookCoverTransitionDefaults.StateSpring,
                )
                cleanupReaderEntry(readerEntry)
            }
        } else {
            val enteringBottom = regularStack.last()
            stageController.startBackwardClose(
                enteringBottomKey = enteringBottom.key,
                exitingTopKey = readerEntry.key,
                density = density,
                isRtl = isRtl,
                onFinished = { cleanupReaderEntry(readerEntry) },
            )
        }
    }

    fun navigateTo(route: AperireRoute, density: Float, isRtl: Boolean) {
        stageController.completePendingCloseNow()
        when (route) {
            is ReaderRoute -> openReader(route, density, isRtl)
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
                val exitingKey = if (isReaderSuspendedByDetail && activeReaderEntry != null) {
                    activeReaderEntry!!.key
                } else {
                    previousTop.key
                }
                stageController.startForwardOpen(
                    exitingBottomKey = exitingKey,
                    enteringTopKey = newEntry.key,
                    density = density,
                    isRtl = isRtl,
                )
            }
        }
    }

    fun suspendReaderAndNavigateToDetail(bookId: Long, density: Float, isRtl: Boolean) {
        suspendReaderAndNavigate(BookDetailRoute(bookId), density, isRtl)
    }

    fun suspendReaderAndNavigate(route: RegularRoute, density: Float, isRtl: Boolean) {
        updateSuspendedByDetail(true)
        navigateTo(route, density, isRtl)
    }

    fun popBackStackByClick(density: Float, isRtl: Boolean) {
        if (isReaderSuspendedByDetail && regularStack.size > 1 && !stageController.isClosing) {
            val closingTop = regularStack.last()
            val enteringKey = activeReaderEntry?.key ?: regularStack[regularStack.lastIndex - 1].key
            stageController.startBackwardClose(
                enteringBottomKey = enteringKey,
                exitingTopKey = closingTop.key,
                density = density,
                isRtl = isRtl,
                onFinished = {
                    removeRegularEntryAndCleanup(closingTop)
                    updateSuspendedByDetail(false)
                },
            )
        } else if (activeReaderEntry != null && !isReaderSuspendedByDetail) {
            closeReaderByClick(density, isRtl)
        } else if (regularStack.size > 1 && !stageController.isClosing) {
            val closingTop = regularStack.last()
            val enteringBottom = regularStack[regularStack.lastIndex - 1]
            stageController.startBackwardClose(
                enteringBottomKey = enteringBottom.key,
                exitingTopKey = closingTop.key,
                density = density,
                isRtl = isRtl,
                onFinished = { removeRegularEntryAndCleanup(closingTop) },
            )
        }
    }

    fun onCoverChapterChanged(isCover: Boolean) {
        if (isCurrentReaderAtCover != isCover && activeReaderEntry != null && !isCoverPredictiveSeeking) {
            isCurrentReaderAtCover = isCover
            if (isCover) {
                scope.launch {
                    coverTransitionState.snapTo(true)
                    isNonCoverReaderOpen = false
                }
            } else {
                isNonCoverReaderOpen = true
                scope.launch {
                    coverTransitionState.snapTo(false)
                }
            }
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
        val readerEntry = activeReaderEntry ?: return
        val enteringBottom = regularStack.lastOrNull() ?: return
        if (isCurrentReaderAtCover) {
            isCoverPredictiveSeeking = true
            try {
                progressFlow.collect { backEvent ->
                    coverTransitionState.seekTo(
                        fraction = backEvent.progress.coerceIn(0f, 1f),
                        targetState = false,
                    )
                }
                activeReaderEntry = null
                isNonCoverReaderOpen = false
                coverTransitionState.animateTo(
                    targetState = false,
                    animationSpec = BookCoverTransitionDefaults.StateSpring,
                )
                cleanupReaderEntry(readerEntry)
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    coverTransitionState.animateTo(
                        targetState = true,
                        animationSpec = BookCoverTransitionDefaults.StateSpring,
                    )
                }
                throw e
            } finally {
                isCoverPredictiveSeeking = false
            }
            return
        }

        stageController.collectPredictiveBackGesture(
            progressFlow = progressFlow,
            enteringBottomKey = enteringBottom.key,
            closingTopKey = readerEntry.key,
            size = size,
            density = density,
            cornerRadius = cornerRadius,
            darkTheme = darkTheme,
            onCommitted = { cleanupReaderEntry(readerEntry) },
            onClickFallback = { closeReaderByClick(density, isRtl) },
        )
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
        val reader = activeReaderEntry
        val enteringBottomKey = if (isReaderSuspendedByDetail && stackSnapshot.size == 2 && reader != null) {
            reader.key
        } else {
            stackSnapshot[stackSnapshot.lastIndex - 1].key
        }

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
                if (isReaderSuspendedByDetail) {
                    updateSuspendedByDetail(false)
                }
            },
            onClickFallback = { popBackStackByClick(density, isRtl) },
        )
    }

    fun disposeAll() {
        stageController.reset()
        regularStack.forEach { it.clear() }
        retainedReaderEntry?.clear()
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
                ArrayList(stack.map { "${it.key}|${it.route.serialize()}" })
            },
            restore = { savedList ->
                mutableStateListOf<AperireNavEntry<RegularRoute>>().apply {
                    savedList.forEach { rawItem ->
                        val parts = rawItem.split("|", limit = 2)
                        val key = parts.getOrNull(0) ?: return@forEach
                        val routeStr = parts.getOrNull(1) ?: return@forEach
                        add(
                            AperireNavEntry(
                                key = key,
                                route = deserializeRegularRoute(routeStr),
                                application = application,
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

    val coverTransitionState = remember { SeekableTransitionState(false) }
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
        enabled = navigator.activeReaderEntry != null && !navigator.isReaderSuspendedByDetail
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
        enabled = (navigator.activeReaderEntry == null || navigator.isReaderSuspendedByDetail) && regularStack.size > 1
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

    val navigateTo: (AperireRoute) -> Unit = remember(navigator, density, isRtl) {
        { route -> navigator.navigateTo(route, density, isRtl) }
    }
    val popBackStack: () -> Unit = remember(navigator, density, isRtl) {
        { navigator.popBackStackByClick(density, isRtl) }
    }

    SharedTransitionLayout {
        val sharedTransitionScope = this

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .onSizeChanged {
                    if (stageSize != it && stageSize != IntSize.Zero && !stageController.isActive) {
                        stageSize = it
                    } else if (stageSize == IntSize.Zero) {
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
                val activeCoverBookId = if (navigator.isCurrentReaderAtCover && isCoverTransitioning) {
                    (navigator.activeReaderEntry ?: navigator.retainedReaderEntry)?.route?.bookId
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
                        val baseEntries = if (navigator.isReaderSuspendedByDetail) {
                            navigator.visibleRegularEntries.filter { it.key != regularStack.lastOrNull()?.key }
                        } else {
                            navigator.visibleRegularEntries
                        }
                        baseEntries.forEachIndexed { index, entry ->
                            key(entry.key) {
                                if (index > 0) {
                                    StageScrim(stageController)
                                }
                                val isInteractive = navigator.activeReaderEntry == null &&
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

            if ((navigator.isReaderOpen || navigator.isReaderSuspendedByDetail) && !navigator.isCurrentReaderAtCover) {
                StageScrim(stageController)
            }

            // 全屏阅读器舞台
            coverTransition.AnimatedVisibility(
                visible = { isCoverMode -> isCoverMode || navigator.isNonCoverReaderOpen },
                enter = EnterTransition.None,
                exit = if (navigator.isCurrentReaderAtCover) {
                    fadeOut(tween(durationMillis = 180, easing = FastOutLinearInEasing))
                } else {
                    ExitTransition.None
                },
            ) {
                val readerVisibilityScope = this
                val currentReader = navigator.activeReaderEntry ?: navigator.retainedReaderEntry
                if (currentReader != null) {
                    val isReaderTransitioningOut = (stageController.isActive && stageController.topKey == currentReader.key) ||
                        navigator.isCoverPredictiveSeeking ||
                        navigator.activeReaderEntry == null ||
                        navigator.isReaderSuspendedByDetail

                    key(currentReader.key) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .stagePageLayer(
                                    controller = stageController,
                                    pageKey = currentReader.key,
                                    isInteractive = !navigator.isReaderSuspendedByDetail,
                                )
                        ) {
                            RenderReaderDestination(
                                readerEntry = currentReader,
                                saveableStateHolder = saveableStateHolder,
                                application = application,
                                isParentTransitioning = isReaderTransitioningOut,
                                onBack = { navigator.closeReaderByClick(density, isRtl) },
                                onNavigateToBookDetail = { bookId ->
                                    navigator.suspendReaderAndNavigateToDetail(bookId, density, isRtl)
                                },
                                onNavigateToCustomCss = {
                                    navigator.suspendReaderAndNavigate(CustomCssEditorRoute, density, isRtl)
                                },
                                onNavigateToFontSettings = {
                                    navigator.suspendReaderAndNavigate(ReaderFontSettingsRoute, density, isRtl)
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
            if (navigator.isReaderSuspendedByDetail) {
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
    CompositionLocalProvider(LocalViewModelStoreOwner provides entry) {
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
    CompositionLocalProvider(LocalViewModelStoreOwner provides readerEntry) {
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
