package com.dollchestra.aperire.ui.navigation

import android.app.Application
import android.os.Bundle
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.ExperimentalTransitionApi
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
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
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import com.dollchestra.aperire.domain.model.AppearanceSettings
import com.dollchestra.aperire.domain.model.DarkModePreference
import com.dollchestra.aperire.ui.library.BookshelfViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 强类型路由条目容器。
 *
 * 职责与业务边界：
 * - 完备实现 [ViewModelStoreOwner]、[HasDefaultViewModelProviderFactory]、[SavedStateRegistryOwner] 与 [LifecycleOwner]；
 * - 为当前路由页面提供完全隔离的生命周期、独立的状态保存与默认 [ViewModelProvider.Factory]。
 *
 * 生命周期与托管约束：
 * - 依附于 [AperireNavigator] 的页面栈与阅读器容器，页面出栈销毁时调用 [clear] 彻底析构 ViewModel 与生命周期。
 *
 * 并发与线程安全模型：
 * - 运行于主线程，状态变更与生命周期事件由 Compose 导航渲染管线同步调度。
 *
 * @param key 页面的全局唯一索引标识
 * @param route 当前条目对应的强类型路由对象
 * @param application 当前应用的全局 [Application] 上下文
 * @param restoredState 恢复重建时注入的已保存实例状态 [Bundle]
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

    /**
     * 彻底析构当前条目，将生命周期标记为 [Lifecycle.State.DESTROYED] 并清空关联的 [ViewModelStore]。
     */
    fun clear() {
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }
}

/**
 * 双轨舞台导航状态机与调度中心。
 *
 * 职责与业务边界：
 * - 统筹管理常规页面栈（[regularStack]）与全屏阅读器独立舞台（[activeReaderEntry]）；
 * - 协调 AOSP 原生进退场、封面共享元素转场（[coverTransitionState]）与预测式返回手势的串行生命周期；
 * - 负责管理阅读器挂起态（例如阅读器内打开书籍详情页时挂起阅读器舞台）；
 * - 不负责具体的视图排版或组件渲染（委托给 [AperireNavGraph] 及 [RenderRegularDestination]）。
 *
 * 生命周期与托管约束：
 * - 通过 [remember] 与应用主导航图同生共死，条目出栈时同步通知 [SaveableStateHolder] 清理瞬时状态。
 *
 * 并发与状态流转契约：
 * - 内部状态均由 Compose 快照系统（[mutableStateOf]、[SnapshotStateList]）托管，仅在主线程上执行调度。
 */
@OptIn(ExperimentalTransitionApi::class)
@Stable
private class AperireNavigator(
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

    /**
     * 清理并彻底析构指定阅读器条目，重置阅读器舞台状态并移除关联的瞬时保存状态。
     *
     * @param readerEntry 待清理的阅读器条目容器
     */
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

    /**
     * 从常规页面栈中移除指定条目并执行资源彻底清理。
     *
     * @param entry 待出栈并销毁的常规页面条目
     */
    fun removeRegularEntryAndCleanup(entry: AperireNavEntry<RegularRoute>) {
        regularStack.remove(entry)
        saveableStateHolder.removeState(entry.key)
        entry.clear()
    }

    /**
     * 打开全屏阅读器舞台。
     *
     * 若为封面模式则触发封面可寻址共享元素转场；若为常规正文阅读则启动 AOSP 前进滑入转场。
     *
     * @param route 目标阅读器强类型路由
     * @param density 屏幕像素密度系数
     * @param isRtl 是否为从右至左（RTL）书写方向
     */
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

    /**
     * 通过顶部导航栏返回键或手势点击关闭阅读器。
     *
     * @param density 屏幕像素密度系数
     * @param isRtl 是否为从右至左（RTL）书写方向
     */
    fun closeReaderByClick(density: Float, isRtl: Boolean) {
        val readerEntry = activeReaderEntry ?: return
        if (stageController.isClosing || isCoverPredictiveSeeking) return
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
                onFinished = { cleanupReaderEntry(readerEntry) },
            )
        }
    }

    /**
     * 向目标路由导航，根据路由类型自动分发至常规页面栈或阅读器舞台。
     *
     * @param route 目标路由对象
     * @param density 屏幕像素密度系数
     * @param isRtl 是否为从右至左（RTL）书写方向
     */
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

    /**
     * 在保留全屏阅读器舞台实例的前提下挂起阅读器，并压栈打开书籍详情页。
     *
     * @param bookId 目标书籍主键 ID
     * @param density 屏幕像素密度系数
     * @param isRtl 是否为从右至左（RTL）书写方向
     */
    fun suspendReaderAndNavigateToDetail(bookId: Long, density: Float, isRtl: Boolean) {
        updateSuspendedByDetail(true)
        navigateTo(BookDetailRoute(bookId), density, isRtl)
    }

    /**
     * 普通点击出栈返回，按当前顶层活动舞台执行平滑回退动画。
     *
     * @param density 屏幕像素密度系数
     * @param isRtl 是否为从右至左（RTL）书写方向
     */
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

    /**
     * 阅读器内部章节切换时同步更新封面转场状态机。
     *
     * @param isCover 当前活动章节是否为封面章节
     */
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

    /**
     * 处理全屏阅读器舞台的系统级预测式返回手势。
     *
     * @param progressFlow 系统 [BackEventCompat] 预测式返回事件流
     * @param size 舞台物理视窗尺寸
     * @param density 屏幕像素密度系数
     * @param isRtl 是否为从右至左（RTL）书写方向
     * @param cornerRadius 物理窗口圆角半径（px）
     * @param darkTheme 是否为深色模式
     */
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

    /**
     * 处理常规页面栈的系统级预测式返回手势。
     *
     * @param progressFlow 系统 [BackEventCompat] 预测式返回事件流
     * @param size 舞台物理视窗尺寸
     * @param density 屏幕像素密度系数
     * @param isRtl 是否为从右至左（RTL）书写方向
     * @param cornerRadius 物理窗口圆角半径（px）
     * @param darkTheme 是否为深色模式
     */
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

    /**
     * 析构并释放导航器管辖的全部资源，包括转场控制器、页面栈条目与阅读器实例。
     */
    fun disposeAll() {
        stageController.reset()
        regularStack.forEach { it.clear() }
        retainedReaderEntry?.clear()
    }
}

/**
 * 应用根级导航图，管理常规页面栈与全屏阅读器双舞台架构。
 * 针对封面章节与正文阅读器分别采用可寻址共享元素（[SeekableTransitionState]）与 AOSP 原生双阶段预测式返回。
 *
 * @param bookshelfViewModel 书架主界面的 [BookshelfViewModel] 实例
 * @param appearanceSettings 当前全局外观与主题偏好配置 [AppearanceSettings]
 */
@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalTransitionApi::class)
@Composable
fun AperireNavGraph(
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
                        val parts = (rawItem as? String)?.split("|", limit = 2) ?: return@forEach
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
        AperireNavigator(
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
    val systemDark = isSystemInDarkTheme()
    val isDarkTheme = when (appearanceSettings.darkMode) {
        DarkModePreference.Light -> false
        DarkModePreference.Dark -> true
        DarkModePreference.System -> systemDark
    }

    DisposableEffect(navigator) {
        onDispose { navigator.disposeAll() }
    }

    // 1. 全屏阅读器预测式返回拦截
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

    // 2. 常规页面栈预测式返回拦截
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
            // 层级 1：常规页面舞台（由 coverTransition 驱动封面模式下的 SharedBounds 与底栏进退场；非封面模式下恒为 Visible）
            coverTransition.AnimatedVisibility(
                visible = { isCoverMode -> !isCoverMode },
                enter = fadeIn(tween(durationMillis = 180, easing = LinearEasing), initialAlpha = 1f),
                exit = fadeOut(tween(durationMillis = 260, easing = LinearEasing), targetAlpha = 1f),
            ) {
                val coverSharedVisibilityScope = this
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

            // 正文阅读器与底层常规页面进行预测式返回时的中间 Scrim 遮罩
            if ((navigator.isReaderOpen || navigator.isReaderSuspendedByDetail) && !navigator.isCurrentReaderAtCover) {
                StageScrim(stageController)
            }

            // 层级 2：全屏阅读器舞台（与 RegularStage 共享同一个 coverTransition，支持 SeekableTransitionState 实时跟手预演）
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
                                onCoverChapterChanged = navigator::onCoverChapterChanged,
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = readerVisibilityScope,
                            )
                        }
                    }
                }
            }

            // 层级 3：在全屏阅读器之上挂起打开的常规页面（如从阅读器进入的书籍详情页）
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
