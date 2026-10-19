package com.dollchestra.aperire.ui.navigation

import android.app.Application
import android.os.Bundle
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
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.domain.model.AppearanceSettings
import com.dollchestra.aperire.domain.model.DarkModePreference
import com.dollchestra.aperire.ui.MainScreen
import com.dollchestra.aperire.ui.library.BookDetailScreen
import com.dollchestra.aperire.ui.library.BookDetailViewModel
import com.dollchestra.aperire.ui.library.BookshelfViewModel
import com.dollchestra.aperire.ui.motion.rememberAospStageTransitionController
import com.dollchestra.aperire.ui.motion.windowCornerRadius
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
import com.dollchestra.aperire.ui.settings.DataBackupSettingsScreen
import com.dollchestra.aperire.ui.settings.PalettePreviewScreen
import com.dollchestra.aperire.ui.settings.ReaderSettingsScreen
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

/**
 * 路由条目容器，完备实现 ViewModelStoreOwner、HasDefaultViewModelProviderFactory 与 SavedStateRegistryOwner，
 * 支持对依赖 SavedStateHandle 的 ViewModel 与状态存盘提供完整上下文契约。
 */
private class AperireNavEntry(
    val key: String,
    val route: Any,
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

    fun saveState(outBundle: Bundle) {
        savedStateRegistryController.performSave(outBundle)
    }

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

private fun serializeRoute(route: Any): String = when (route) {
    is BookshelfRoute -> "BookshelfRoute"
    is ReaderRoute -> "ReaderRoute:${route.bookId}:${route.initialChapterIndex ?: -1}:${route.isOpeningAsCover}"
    is BookDetailRoute -> "BookDetailRoute:${route.bookId}"
    is AppearanceSettingsRoute -> "AppearanceSettingsRoute"
    is PalettePreviewRoute -> "PalettePreviewRoute"
    is BookManagementSettingsRoute -> "BookManagementSettingsRoute"
    is BookshelfSettingsRoute -> "BookshelfSettingsRoute"
    is CategoryManagementRoute -> "CategoryManagementRoute"
    is DataBackupSettingsRoute -> "DataBackupSettingsRoute"
    is AccountsSettingsRoute -> "AccountsSettingsRoute"
    is ReaderSettingsRoute -> "ReaderSettingsRoute"
    is CustomCssEditorRoute -> "CustomCssEditorRoute"
    is AboutSettingsRoute -> "AboutSettingsRoute"
    else -> route::class.simpleName ?: "BookshelfRoute"
}

private fun deserializeRoute(raw: String): Any {
    val parts = raw.split(":")
    return when (parts.getOrNull(0)) {
        "BookshelfRoute" -> BookshelfRoute
        "ReaderRoute" -> {
            val bookId = parts.getOrNull(1)?.toLongOrNull() ?: 0L
            val ch = parts.getOrNull(2)?.toIntOrNull()?.takeIf { it >= 0 }
            val isCover = parts.getOrNull(3)?.toBooleanStrictOrNull() ?: false
            ReaderRoute(bookId, ch, isCover)
        }
        "BookDetailRoute" -> {
            val bookId = parts.getOrNull(1)?.toLongOrNull() ?: 0L
            BookDetailRoute(bookId)
        }
        "AppearanceSettingsRoute" -> AppearanceSettingsRoute
        "PalettePreviewRoute" -> PalettePreviewRoute
        "BookManagementSettingsRoute" -> BookManagementSettingsRoute
        "BookshelfSettingsRoute" -> BookshelfSettingsRoute
        "CategoryManagementRoute" -> CategoryManagementRoute
        "DataBackupSettingsRoute" -> DataBackupSettingsRoute
        "AccountsSettingsRoute" -> AccountsSettingsRoute
        "ReaderSettingsRoute" -> ReaderSettingsRoute
        "CustomCssEditorRoute" -> CustomCssEditorRoute
        "AboutSettingsRoute" -> AboutSettingsRoute
        else -> BookshelfRoute
    }
}

/**
 * 应用根级导航图，管理常规页面栈与全屏阅读器双舞台架构。
 * 针对封面章节与正文阅读器分别采用可寻址共享元素（[SeekableTransitionState]）与 AOSP 原生双阶段预测式返回。
 */
@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalTransitionApi::class)
@Composable
fun AperireNavGraph(
    @Suppress("UNUSED_PARAMETER") navController: NavHostController,
    bookshelfViewModel: BookshelfViewModel = viewModel(),
    appearanceSettings: AppearanceSettings = AppearanceSettings()
) {
    val context = LocalContext.current
    val application = context.applicationContext as Application
    val scope = rememberCoroutineScope()
    val saveableStateHolder = rememberSaveableStateHolder()
    val stageController = rememberAospStageTransitionController()

    var nextEntryId by rememberSaveable { mutableIntStateOf(1) }

    // 持久化保存常规页面栈与条目状态
    val regularStack = rememberSaveable(
        saver = Saver(
            save = { stack ->
                ArrayList(stack.map { "${it.key}|${serializeRoute(it.route)}" })
            },
            restore = { savedList ->
                mutableStateListOf<AperireNavEntry>().apply {
                    savedList.forEach { rawItem ->
                        val parts = (rawItem as? String)?.split("|", limit = 2) ?: return@forEach
                        val key = parts.getOrNull(0) ?: return@forEach
                        val routeStr = parts.getOrNull(1) ?: return@forEach
                        val route = deserializeRoute(routeStr)
                        add(
                            AperireNavEntry(
                                key = key,
                                route = route,
                                application = application,
                            )
                        )
                    }
                }
            }
        )
    ) {
        mutableStateListOf(
            AperireNavEntry(
                key = "entry_0_Bookshelf",
                route = BookshelfRoute,
                application = application,
            )
        )
    }

    var savedReaderRouteString by rememberSaveable { mutableStateOf<String?>(null) }
    var activeReaderEntry by remember {
        mutableStateOf(
            savedReaderRouteString?.let { raw ->
                (deserializeRoute(raw) as? ReaderRoute)?.let { r ->
                    AperireNavEntry(
                        key = "reader_restored_${r.bookId}",
                        route = r,
                        application = application,
                    )
                }
            }
        )
    }
    var retainedReaderEntry by remember { mutableStateOf(activeReaderEntry) }
    var isReaderSuspendedByDetail by rememberSaveable { mutableStateOf(false) }
    var isCurrentReaderAtCover by remember { mutableStateOf(false) }
    var isNonCoverReaderOpen by remember { mutableStateOf(activeReaderEntry != null) }
    var isCoverPredictiveSeeking by remember { mutableStateOf(false) }

    // 控制封面模式阅读器与书架之间的可寻址共享过渡（SeekableTransitionState）
    val coverTransitionState = remember { SeekableTransitionState(false) }
    val coverTransition = rememberTransition(coverTransitionState, label = "CoverReaderSharedTransition")

    var stageSize by remember { mutableStateOf(IntSize.Zero) }
    val windowInfo = LocalWindowInfo.current
    val fallbackStageSize = remember(windowInfo) {
        IntSize(windowInfo.containerSize.width, windowInfo.containerSize.height)
    }
    val density = LocalDensity.current.density
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val view = LocalView.current
    val systemDark = isSystemInDarkTheme()
    val isDarkTheme = when (appearanceSettings.darkMode) {
        DarkModePreference.Light -> false
        DarkModePreference.Dark -> true
        DarkModePreference.System -> systemDark
    }

    val cleanupReaderEntry: (AperireNavEntry) -> Unit = remember(saveableStateHolder) {
        { readerEntry ->
            if (activeReaderEntry?.key == readerEntry.key) {
                activeReaderEntry = null
            }
            if (retainedReaderEntry?.key == readerEntry.key) {
                retainedReaderEntry = null
            }
            savedReaderRouteString = null
            isNonCoverReaderOpen = false
            saveableStateHolder.removeState(readerEntry.key)
            readerEntry.clear()
        }
    }

    val removeRegularEntryAndCleanup: (AperireNavEntry) -> Unit = remember(regularStack, saveableStateHolder) {
        { entry ->
            regularStack.remove(entry)
            saveableStateHolder.removeState(entry.key)
            entry.clear()
        }
    }

    val openReader: (ReaderRoute) -> Unit = remember(
        regularStack,
        stageController,
        density,
        isRtl,
        scope,
        coverTransitionState,
        removeRegularEntryAndCleanup,
        isReaderSuspendedByDetail
    ) {
        { route ->
            stageController.reset()
            if (isReaderSuspendedByDetail) {
                isReaderSuspendedByDetail = false
                val detailEntry = regularStack.find { it.route is BookDetailRoute }
                if (detailEntry != null) {
                    removeRegularEntryAndCleanup(detailEntry)
                }
            }
            retainedReaderEntry?.let { old ->
                if (activeReaderEntry?.key != old.key) {
                    saveableStateHolder.removeState(old.key)
                    old.clear()
                }
            }
            val id = nextEntryId++
            val entry = AperireNavEntry(
                key = "reader_${id}_${route.bookId}",
                route = route,
                application = application,
            )
            savedReaderRouteString = serializeRoute(route)
            isCurrentReaderAtCover = route.isOpeningAsCover
            retainedReaderEntry = entry
            activeReaderEntry = entry

            if (route.isOpeningAsCover) {
                isNonCoverReaderOpen = false
                scope.launch {
                    coverTransitionState.animateTo(true)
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
    }

    val closeReaderByClick: () -> Unit = remember(
        regularStack,
        stageController,
        density,
        isRtl,
        scope,
        coverTransitionState,
        cleanupReaderEntry,
    ) {
        {
            val readerEntry = activeReaderEntry
            if (readerEntry != null && !stageController.isActive && !isCoverPredictiveSeeking) {
                if (isCurrentReaderAtCover) {
                    activeReaderEntry = null
                    isNonCoverReaderOpen = false
                    scope.launch {
                        coverTransitionState.animateTo(false)
                        cleanupReaderEntry(readerEntry)
                    }
                } else {
                    val enteringBottom = regularStack.last()
                    stageController.startBackwardClose(
                        enteringBottomKey = enteringBottom.key,
                        exitingTopKey = readerEntry.key,
                        density = density,
                        isRtl = isRtl,
                        onFinished = {
                            cleanupReaderEntry(readerEntry)
                        },
                    )
                }
            }
        }
    }

    val pushRegularRoute: (Any) -> Unit = remember(
        regularStack,
        stageController,
        density,
        isRtl,
        openReader,
        activeReaderEntry,
        isReaderSuspendedByDetail
    ) {
        { route ->
            if (route is ReaderRoute) {
                openReader(route)
            } else if (regularStack.lastOrNull()?.route != route) {
                val previousTop = regularStack.last()
                val id = nextEntryId++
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

    val popRegularRouteByClick: () -> Unit = remember(
        regularStack,
        stageController,
        density,
        isRtl,
        removeRegularEntryAndCleanup,
        closeReaderByClick,
        isReaderSuspendedByDetail,
        activeReaderEntry,
    ) {
        {
            if (isReaderSuspendedByDetail && regularStack.size > 1 && !stageController.isAnimating) {
                val closingTop = regularStack.last()
                val enteringKey = activeReaderEntry?.key ?: regularStack[regularStack.lastIndex - 1].key
                stageController.startBackwardClose(
                    enteringBottomKey = enteringKey,
                    exitingTopKey = closingTop.key,
                    density = density,
                    isRtl = isRtl,
                    onFinished = {
                        removeRegularEntryAndCleanup(closingTop)
                        isReaderSuspendedByDetail = false
                    },
                )
            } else if (activeReaderEntry != null && !isReaderSuspendedByDetail) {
                closeReaderByClick()
            } else if (regularStack.size > 1 && !stageController.isAnimating) {
                val closingTop = regularStack.last()
                val enteringBottom = regularStack[regularStack.lastIndex - 1]
                stageController.startBackwardClose(
                    enteringBottomKey = enteringBottom.key,
                    exitingTopKey = closingTop.key,
                    density = density,
                    isRtl = isRtl,
                    onFinished = {
                        removeRegularEntryAndCleanup(closingTop)
                    },
                )
            }
        }
    }

    val currentRegularStack by rememberUpdatedState(regularStack.toList())
    val currentActiveReader by rememberUpdatedState(activeReaderEntry)
    val currentReaderAtCover by rememberUpdatedState(isCurrentReaderAtCover)
    val currentIsReaderSuspendedByDetail by rememberUpdatedState(isReaderSuspendedByDetail)

    DisposableEffect(Unit) {
        onDispose {
            stageController.reset()
            regularStack.forEach { it.clear() }
            retainedReaderEntry?.clear()
        }
    }

    // 手势拦截锁：当正在执行预测式释放动画或常规页面过渡时，严格阻断手势重入（手势跟手阶段 PredictiveGesture 不计入锁定）
    val isPredictiveBackLocked = stageController.isAnimating

    // 阅读器返回手势拦截（封面页：SeekableTransitionState；正文页：AOSP 双阶段状态机）
    PredictiveBackHandler(enabled = activeReaderEntry != null && !isReaderSuspendedByDetail && !isPredictiveBackLocked) { progressFlow ->
        val readerEntry = currentActiveReader ?: return@PredictiveBackHandler
        val enteringBottom = currentRegularStack.lastOrNull() ?: return@PredictiveBackHandler
        val atCover = currentReaderAtCover

        if (atCover) {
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
                coverTransitionState.animateTo(false)
                cleanupReaderEntry(readerEntry)
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    coverTransitionState.animateTo(true)
                }
                throw e
            } finally {
                isCoverPredictiveSeeking = false
            }
            return@PredictiveBackHandler
        }

        var gestureStarted = false
        try {
            progressFlow.collect { backEvent ->
                if (!gestureStarted) {
                    gestureStarted = true
                    val effectiveSize = if (stageSize.width > 0 && stageSize.height > 0) stageSize else fallbackStageSize
                    stageController.startPredictiveGesture(
                        enteringBottomKey = enteringBottom.key,
                        closingTopKey = readerEntry.key,
                        touchY = backEvent.touchY,
                        swipeEdge = backEvent.swipeEdge,
                        size = effectiveSize,
                        density = density,
                        cornerRadius = view.windowCornerRadius(),
                        darkTheme = isDarkTheme,
                    )
                }
                stageController.updatePredictiveGesture(
                    progress = backEvent.progress,
                    touchY = backEvent.touchY,
                )
            }
            if (gestureStarted) {
                stageController.commitPredictiveBack {
                    cleanupReaderEntry(readerEntry)
                }
            } else {
                closeReaderByClick()
            }
        } catch (e: CancellationException) {
            stageController.cancelPredictiveBack()
            throw e
        }
    }

    // 常规页面栈 AOSP 双阶段预测式返回拦截
    PredictiveBackHandler(enabled = (activeReaderEntry == null || isReaderSuspendedByDetail) && regularStack.size > 1 && !isPredictiveBackLocked) { progressFlow ->
        val stackSnapshot = currentRegularStack
        val reader = currentActiveReader
        val suspended = currentIsReaderSuspendedByDetail
        if (stackSnapshot.size <= 1) return@PredictiveBackHandler
        val closingEntry = stackSnapshot.last()
        val enteringBottomKey = if (suspended && stackSnapshot.size == 2 && reader != null) {
            reader.key
        } else {
            stackSnapshot[stackSnapshot.lastIndex - 1].key
        }

        var gestureStarted = false
        try {
            progressFlow.collect { backEvent ->
                if (!gestureStarted) {
                    gestureStarted = true
                    val effectiveSize = if (stageSize.width > 0 && stageSize.height > 0) stageSize else fallbackStageSize
                    stageController.startPredictiveGesture(
                        enteringBottomKey = enteringBottomKey,
                        closingTopKey = closingEntry.key,
                        touchY = backEvent.touchY,
                        swipeEdge = backEvent.swipeEdge,
                        size = effectiveSize,
                        density = density,
                        cornerRadius = view.windowCornerRadius(),
                        darkTheme = isDarkTheme,
                    )
                }
                stageController.updatePredictiveGesture(
                    progress = backEvent.progress,
                    touchY = backEvent.touchY,
                )
            }
            if (gestureStarted) {
                stageController.commitPredictiveBack {
                    removeRegularEntryAndCleanup(closingEntry)
                    if (isReaderSuspendedByDetail) {
                        isReaderSuspendedByDetail = false
                    }
                }
            } else {
                popRegularRouteByClick()
            }
        } catch (e: CancellationException) {
            stageController.cancelPredictiveBack()
            throw e
        }
    }

    val visibleRegularEntries by remember {
        derivedStateOf {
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
    }

    SharedTransitionLayout {
        val sharedTransitionScope = this
        val isReaderOpen = activeReaderEntry != null || retainedReaderEntry != null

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
            // 层级 1：常规页面舞台（由 coverTransition 驱动封面模式下的 SharedBounds 与底栏进退场；非封面模式下恒为 Visible）
            coverTransition.AnimatedVisibility(
                visible = { isCoverMode -> !isCoverMode },
                enter = fadeIn(tween(durationMillis = 180, easing = LinearEasing), initialAlpha = 1f),
                exit = fadeOut(tween(durationMillis = 260, easing = LinearEasing), targetAlpha = 1f),
            ) {
                val coverSharedVisibilityScope = this
                Box(modifier = Modifier.fillMaxSize()) {
                    val baseEntries = if (isReaderSuspendedByDetail) {
                        visibleRegularEntries.filter { it.key != regularStack.lastOrNull()?.key }
                    } else {
                        visibleRegularEntries
                    }
                    baseEntries.forEachIndexed { index, entry ->
                        key(entry.key) {
                            if (index > 0 && stageController.scrimAlpha > 0f) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    drawRect(Color.Black, alpha = stageController.scrimAlpha)
                                }
                            }

                            val isInteractive = activeReaderEntry == null &&
                                !stageController.isAnimating &&
                                !isCoverPredictiveSeeking &&
                                entry.key == regularStack.lastOrNull()?.key

                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        val transform = stageController.transformFor(entry.key)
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
                                    .then(
                                        if (!isInteractive) {
                                            Modifier
                                                .clearAndSetSemantics { }
                                                .pointerInput(Unit) {
                                                    awaitPointerEventScope {
                                                        while (true) {
                                                            awaitPointerEvent(PointerEventPass.Initial)
                                                                .changes
                                                                .forEach { it.consume() }
                                                        }
                                                    }
                                                }
                                        } else {
                                            Modifier
                                        }
                                    )
                            ) {
                                RenderRegularEntry(
                                    entry = entry,
                                    saveableStateHolder = saveableStateHolder,
                                    application = application,
                                    bookshelfViewModel = bookshelfViewModel,
                                    appearanceSettings = appearanceSettings,
                                    navigateTo = pushRegularRoute,
                                    popBackStack = popRegularRouteByClick,
                                    sharedTransitionScope = sharedTransitionScope,
                                    coverAnimatedVisibilityScope = coverSharedVisibilityScope,
                                )
                            }
                        }
                    }
                }
            }

            // 正文阅读器与底层常规页面进行预测式返回时的中间 Scrim 遮罩
            if ((isReaderOpen || isReaderSuspendedByDetail) && !isCurrentReaderAtCover && stageController.scrimAlpha > 0f) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(Color.Black, alpha = stageController.scrimAlpha)
                }
            }

            // 层级 2：全屏阅读器层（与 RegularStage 共享同一个 coverTransition，支持 SeekableTransitionState 实时跟手预演）
            coverTransition.AnimatedVisibility(
                visible = { isCoverMode -> isCoverMode || isNonCoverReaderOpen },
                enter = EnterTransition.None,
                exit = if (isCurrentReaderAtCover) {
                    fadeOut(tween(durationMillis = 180, easing = FastOutLinearInEasing))
                } else {
                    ExitTransition.None
                },
            ) {
                val readerVisibilityScope = this
                val currentReader = activeReaderEntry ?: retainedReaderEntry
                if (currentReader != null) {
                    val isReaderTransitioningOut = (stageController.isActive && stageController.topKey == currentReader.key) ||
                        isCoverPredictiveSeeking ||
                        activeReaderEntry == null ||
                        isReaderSuspendedByDetail

                    key(currentReader.key) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val transform = stageController.transformFor(currentReader.key)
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
                                .then(
                                    if (isReaderSuspendedByDetail) {
                                        Modifier
                                            .clearAndSetSemantics { }
                                            .pointerInput(Unit) {
                                                awaitPointerEventScope {
                                                    while (true) {
                                                        awaitPointerEvent(PointerEventPass.Initial)
                                                            .changes
                                                            .forEach { it.consume() }
                                                    }
                                                }
                                            }
                                    } else {
                                        Modifier
                                    }
                                )
                        ) {
                            CompositionLocalProvider(LocalViewModelStoreOwner provides currentReader) {
                                saveableStateHolder.SaveableStateProvider(key = currentReader.key) {
                                    val route = currentReader.route as ReaderRoute
                                    val readerFactory = remember(application, route.bookId, route.initialChapterIndex) {
                                        ReaderViewModel.provideFactory(
                                            application,
                                            route.bookId,
                                            route.initialChapterIndex
                                        )
                                    }
                                    val readerViewModel: ReaderViewModel = viewModel(
                                        key = "ReaderViewModel_${route.bookId}_${route.initialChapterIndex}",
                                        factory = readerFactory
                                    )
                                    ReaderScreen(
                                        viewModel = readerViewModel,
                                        initialChapterIndex = route.initialChapterIndex,
                                        isOpeningAsCover = route.isOpeningAsCover,
                                        onBack = closeReaderByClick,
                                        onNavigateToBookDetail = { bookId ->
                                            isReaderSuspendedByDetail = true
                                            pushRegularRoute(BookDetailRoute(bookId))
                                        },
                                        sharedTransitionScope = sharedTransitionScope,
                                        animatedVisibilityScope = readerVisibilityScope,
                                        isParentTransitioning = isReaderTransitioningOut,
                                        onCoverChapterChanged = { isCover ->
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
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 层级 3：在全屏阅读器之上打开的常规页面（如从阅读器进入的书籍详情页）
            if (isReaderSuspendedByDetail) {
                val topDetailEntry = visibleRegularEntries.find { it.key == regularStack.lastOrNull()?.key }
                if (topDetailEntry != null) {
                    key(topDetailEntry.key) {
                        if (stageController.scrimAlpha > 0f) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                drawRect(Color.Black, alpha = stageController.scrimAlpha)
                            }
                        }

                        val isInteractive = !stageController.isAnimating && !isCoverPredictiveSeeking

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val transform = stageController.transformFor(topDetailEntry.key)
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
                                .then(
                                    if (!isInteractive) {
                                        Modifier
                                            .clearAndSetSemantics { }
                                            .pointerInput(Unit) {
                                                awaitPointerEventScope {
                                                    while (true) {
                                                        awaitPointerEvent(PointerEventPass.Initial)
                                                            .changes
                                                            .forEach { it.consume() }
                                                    }
                                                }
                                            }
                                    } else {
                                        Modifier
                                    }
                                )
                        ) {
                            RenderRegularEntry(
                                entry = topDetailEntry,
                                saveableStateHolder = saveableStateHolder,
                                application = application,
                                bookshelfViewModel = bookshelfViewModel,
                                appearanceSettings = appearanceSettings,
                                navigateTo = pushRegularRoute,
                                popBackStack = popRegularRouteByClick,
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

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun RenderRegularEntry(
    entry: AperireNavEntry,
    saveableStateHolder: SaveableStateHolder,
    application: Application,
    bookshelfViewModel: BookshelfViewModel,
    appearanceSettings: AppearanceSettings,
    navigateTo: (Any) -> Unit,
    popBackStack: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    coverAnimatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    CompositionLocalProvider(LocalViewModelStoreOwner provides entry) {
        saveableStateHolder.SaveableStateProvider(key = entry.key) {
            when (val route = entry.route) {
                is BookshelfRoute -> {
                    MainScreen(
                        onOpenBook = { bookId, chapterIndex, isOpeningAsCover ->
                            navigateTo(ReaderRoute(bookId, chapterIndex, isOpeningAsCover))
                        },
                        onOpenBookDetail = { bookId ->
                            navigateTo(BookDetailRoute(bookId))
                        },
                        onNavigateToBookManagement = {
                            navigateTo(BookManagementSettingsRoute)
                        },
                        onNavigateToAppearance = {
                            navigateTo(AppearanceSettingsRoute)
                        },
                        onNavigateToBookshelfSettings = {
                            navigateTo(BookshelfSettingsRoute)
                        },
                        onNavigateToDataBackup = {
                            navigateTo(DataBackupSettingsRoute)
                        },
                        onNavigateToReaderSettings = {
                            navigateTo(ReaderSettingsRoute)
                        },
                        onNavigateToAbout = {
                            navigateTo(AboutSettingsRoute)
                        },
                        onNavigateToAccounts = {
                            navigateTo(AccountsSettingsRoute)
                        },
                        bookshelfViewModel = bookshelfViewModel,
                        appearanceSettings = appearanceSettings,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = coverAnimatedVisibilityScope,
                    )
                }

                is BookDetailRoute -> {
                    val detailFactory = remember(application, route.bookId) {
                        object : ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                                val initialBook = BookRepository.getCachedBook(route.bookId)
                                    ?: bookshelfViewModel.books.value.find { it.id == route.bookId }
                                val initialProgress = BookRepository.getCachedProgress(route.bookId)
                                    ?: bookshelfViewModel.readingProgressMap.value[route.bookId]
                                return BookDetailViewModel(
                                    application = application,
                                    bookId = route.bookId,
                                    initialBook = initialBook,
                                    initialProgress = initialProgress
                                ) as T
                            }
                        }
                    }
                    val detailViewModel: BookDetailViewModel = viewModel(
                        key = "BookDetailViewModel_${route.bookId}",
                        factory = detailFactory
                    )
                    BookDetailScreen(
                        viewModel = detailViewModel,
                        onBack = popBackStack,
                        onOpenReader = { bookId, chapterIndex ->
                            navigateTo(ReaderRoute(bookId, chapterIndex))
                        },
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = coverAnimatedVisibilityScope,
                    )
                }

                is AppearanceSettingsRoute -> {
                    val appearanceFactory = remember(application) {
                        object : ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                                return AppearanceSettingsViewModel(application) as T
                            }
                        }
                    }
                    val appearanceViewModel: AppearanceSettingsViewModel = viewModel(
                        factory = appearanceFactory
                    )
                    AppearanceSettingsScreen(
                        viewModel = appearanceViewModel,
                        onBack = popBackStack,
                        onNavigateToPalettePreview = { navigateTo(PalettePreviewRoute) }
                    )
                }

                is PalettePreviewRoute -> {
                    val appearanceFactory = remember(application) {
                        object : ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                                return AppearanceSettingsViewModel(application) as T
                            }
                        }
                    }
                    val appearanceViewModel: AppearanceSettingsViewModel = viewModel(
                        factory = appearanceFactory
                    )
                    val settings by appearanceViewModel.settings.collectAsState()
                    PalettePreviewScreen(
                        settings = settings,
                        onUpdateDarkMode = { mode -> appearanceViewModel.setDarkMode(mode) },
                        onBack = popBackStack
                    )
                }

                is BookshelfSettingsRoute -> {
                    val bookshelfSettingsFactory = remember(application) {
                        object : ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                                return BookshelfSettingsViewModel(application) as T
                            }
                        }
                    }
                    val bookshelfSettingsViewModel: BookshelfSettingsViewModel = viewModel(
                        factory = bookshelfSettingsFactory
                    )
                    BookshelfSettingsScreen(
                        viewModel = bookshelfSettingsViewModel,
                        onBack = popBackStack,
                        onNavigateToCategoryManagement = { navigateTo(CategoryManagementRoute) }
                    )
                }

                is CategoryManagementRoute -> {
                    val bookshelfSettingsFactory = remember(application) {
                        object : ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                                return BookshelfSettingsViewModel(application) as T
                            }
                        }
                    }
                    val bookshelfSettingsViewModel: BookshelfSettingsViewModel = viewModel(
                        factory = bookshelfSettingsFactory
                    )
                    CategoryManagementScreen(
                        viewModel = bookshelfSettingsViewModel,
                        onBack = popBackStack
                    )
                }

                is DataBackupSettingsRoute -> {
                    DataBackupSettingsScreen(
                        onBack = popBackStack
                    )
                }

                is BookManagementSettingsRoute -> {
                    val bookManagementFactory = remember(application) {
                        object : ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                                return BookManagementSettingsViewModel(application) as T
                            }
                        }
                    }
                    val bookManagementViewModel: BookManagementSettingsViewModel = viewModel(
                        factory = bookManagementFactory
                    )
                    BookManagementSettingsScreen(
                        viewModel = bookManagementViewModel,
                        onBack = popBackStack
                    )
                }

                is ReaderSettingsRoute -> {
                    ReaderSettingsScreen(
                        onBack = popBackStack,
                        onNavigateToCustomCss = { navigateTo(CustomCssEditorRoute) }
                    )
                }

                is CustomCssEditorRoute -> {
                    CustomCssEditorScreen(
                        onBack = popBackStack
                    )
                }

                is AboutSettingsRoute -> {
                    AboutSettingsScreen(
                        onBack = popBackStack
                    )
                }

                is AccountsSettingsRoute -> {
                    val accountsFactory = remember(application) {
                        object : ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                                return AccountsSettingsViewModel(application) as T
                            }
                        }
                    }
                    val accountsViewModel: AccountsSettingsViewModel = viewModel(
                        factory = accountsFactory
                    )
                    AccountsSettingsScreen(
                        viewModel = accountsViewModel,
                        onBack = popBackStack
                    )
                }
            }
        }
    }
}
