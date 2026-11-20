package com.dollchestra.aperire.ui.navigation

import android.app.Application
import android.os.Looper
import androidx.activity.BackEventCompat
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.ExperimentalTransitionApi
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows

@OptIn(ExperimentalTransitionApi::class)
@RunWith(RobolectricTestRunner::class)
class NavigationStateTest {

    private lateinit var application: Application
    private lateinit var frameClock: TestFrameClock
    private lateinit var scopeJob: kotlinx.coroutines.CompletableJob
    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        application = RuntimeEnvironment.getApplication()
        frameClock = TestFrameClock()
        scopeJob = SupervisorJob()
        scope = CoroutineScope(scopeJob + Dispatchers.Main + frameClock)
    }

    @After
    fun tearDown() {
        scope.cancel()
        idleMainLooper()
    }

    private fun createHarness(
        initialReaderRouteString: String? = null,
        initialReaderSuspendedByDetail: Boolean = false,
        initialCoverState: Boolean = false,
        extraRegularRoutes: List<RegularRoute> = emptyList(),
    ): TestHarness {
        var nextId = 1
        val saveableHolder = RecordingSaveableStateHolder()
        val regularStack = mutableStateListOf<AperireNavEntry<RegularRoute>>(
            AperireNavEntry(
                key = "entry_0_Bookshelf",
                route = BookshelfRoute,
                application = application,
            )
        ).apply {
            extraRegularRoutes.forEach { route ->
                val id = nextId++
                add(
                    AperireNavEntry(
                        key = "entry_${id}_${route::class.simpleName}",
                        route = route,
                        application = application,
                    )
                )
            }
        }
        val stageController = AospStageTransitionController(
            scope = scope,
            emphasizedEasing = Easing { it },
        )
        val coverController = CoverTransitionController(
            scope = scope,
            initialOpen = initialCoverState,
        )
        val savedRoutes = mutableListOf<String?>()
        val savedSuspendedFlags = mutableListOf<Boolean>()
        var latestSavedRoute: String? = initialReaderRouteString
        var latestSavedSuspended: Boolean = initialReaderSuspendedByDetail

        val state = NavigationState(
            application = application,
            saveableStateHolder = saveableHolder,
            stageController = stageController,
            coverController = coverController,
            regularStack = regularStack,
            initialReaderRouteString = initialReaderRouteString,
            initialReaderSuspendedByDetail = initialReaderSuspendedByDetail,
            onNextEntryId = { nextId++ },
            onSaveReaderRouteString = {
                latestSavedRoute = it
                savedRoutes.add(it)
            },
            onSaveReaderSuspendedByDetail = {
                latestSavedSuspended = it
                savedSuspendedFlags.add(it)
            },
        )
        return TestHarness(
            state = state,
            saveableHolder = saveableHolder,
            savedRoutes = savedRoutes,
            savedSuspendedFlags = savedSuspendedFlags,
            getLatestSavedRoute = { latestSavedRoute },
            getLatestSavedSuspended = { latestSavedSuspended },
        )
    }

    private fun idleMainLooper() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun drainStageFramesOnly(maxSteps: Int = 200) {
        idleMainLooper()
        var steps = 0
        while (steps < maxSteps && frameClock.hasWaiters) {
            frameClock.advanceFrame(16_000_000L)
            idleMainLooper()
            steps++
        }
    }

    private fun drainStageAnimations(state: NavigationState, maxSteps: Int = 200) {
        idleMainLooper()
        var steps = 0
        while (steps < maxSteps && (frameClock.hasWaiters || state.stageController.isActive)) {
            frameClock.advanceFrame(16_000_000L)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS)
            steps++
        }
        idleMainLooper()
    }

    @Test
    fun `initial closed state exposes clean defaults`() {
        val harness = createHarness()
        val state = harness.state

        assertEquals(ReaderStageState.Closed, state.readerStageState)
        assertNull(state.activeEntry)
        assertNull(state.visibleEntry)
        assertFalse(state.isReaderOpen)
        assertFalse(state.isCoverPresentation)
        assertFalse(state.isNonCoverReaderOpen)
        assertFalse(state.isSuspendedUnderRegular)
        assertFalse(state.isCoverPredictiveSeeking)
        assertFalse(state.isReaderInteractive)
        assertFalse(state.isReaderTransitioningOut)
        assertTrue(state.isMainScreenTopActive)
        assertEquals(listOf("entry_0_Bookshelf"), state.visibleRegularEntries.map { it.key })
    }

    @Test
    fun `openReader as cover transitions OpeningCover to ActiveCover and ignores redundant true callback`() {
        val harness = createHarness()
        val state = harness.state

        state.openReader(ReaderRoute(bookId = 1L, initialChapterIndex = 0, isOpeningAsCover = true), 1080f, false, false)

        val openingState = state.readerStageState as ReaderStageState.OpeningCover
        assertSame(openingState.entry, state.activeEntry)
        assertSame(openingState.entry, state.visibleEntry)
        assertTrue(state.isReaderOpen)
        assertTrue(state.isCoverPresentation)
        assertFalse(state.isNonCoverReaderOpen)
        assertTrue(state.isReaderInteractive)
        assertFalse(state.isReaderTransitioningOut)
        assertFalse(state.isMainScreenTopActive)
        assertEquals(listOf("entry_0_Bookshelf"), state.visibleRegularEntries.map { it.key })

        // ReaderScreen 首帧组合在 book 加载前会触发 onCoverChapterChanged(true)，不应破坏 OpeningCover 收敛
        state.onCoverChapterChanged(true)
        assertTrue(state.readerStageState is ReaderStageState.OpeningCover)

        idleMainLooper()
        assertEquals(ReaderStageState.ActiveCover(openingState.entry), state.readerStageState)
        assertTrue(state.isCoverPresentation)
        assertFalse(state.isNonCoverReaderOpen)
    }

    @Test
    fun `rapid cover and content toggling converges synchronously without stale snap overwrite`() {
        val harness = createHarness()
        val state = harness.state

        state.openReader(ReaderRoute(bookId = 2L, initialChapterIndex = 0, isOpeningAsCover = true), 1080f, false, false)
        val entry = state.activeEntry!!

        // 在 OpeningCover 协程尚未执行前切至正文，随后在单帧内高频反复切换 封面 <-> 正文
        state.onCoverChapterChanged(false)
        assertEquals(ReaderStageState.ActiveContent(entry), state.readerStageState)
        assertFalse(state.isCoverPresentation)
        assertTrue(state.isNonCoverReaderOpen)

        state.onCoverChapterChanged(true)
        assertEquals(ReaderStageState.ActiveCover(entry), state.readerStageState)
        assertTrue(state.isCoverPresentation)
        assertFalse(state.isNonCoverReaderOpen)

        state.onCoverChapterChanged(false)
        assertEquals(ReaderStageState.ActiveContent(entry), state.readerStageState)
        assertFalse(state.isCoverPresentation)
        assertTrue(state.isNonCoverReaderOpen)

        // 排空所有被取消与挂起的协程后，状态绝不能被旧 snapTo(true) 或 OpeningCover 回写覆盖
        idleMainLooper()
        assertEquals(ReaderStageState.ActiveContent(entry), state.readerStageState)
        assertSame(entry, state.activeEntry)
        assertFalse(state.isCoverPresentation)
        assertTrue(state.isNonCoverReaderOpen)
        assertTrue(state.visibleRegularEntries.isEmpty())

        // 再次切回封面，应同步恢复封面态与底层书架可见性（供共享元素测量）
        state.onCoverChapterChanged(true)
        idleMainLooper()
        assertEquals(ReaderStageState.ActiveCover(entry), state.readerStageState)
        assertTrue(state.isCoverPresentation)
        assertFalse(state.isNonCoverReaderOpen)
        assertEquals(listOf("entry_0_Bookshelf"), state.visibleRegularEntries.map { it.key })
    }

    @Test
    fun `non-cover open and click close drives ClosingContent and cleans up entry`() {
        val harness = createHarness()
        val state = harness.state

        state.openReader(ReaderRoute(bookId = 3L, initialChapterIndex = 4, isOpeningAsCover = false), 1080f, false, false)
        val entry = state.activeEntry!!
        val trackingVm = entry.attachTrackingViewModel()

        assertEquals(ReaderStageState.ActiveContent(entry), state.readerStageState)
        assertTrue(state.stageController.isActive)
        assertTrue(state.stageController.isEntering(entry.key))
        assertFalse(state.stageController.isExiting(entry.key))
        assertFalse(state.isReaderTransitioningOut)
        assertEquals(listOf("entry_0_Bookshelf"), state.visibleRegularEntries.map { it.key })

        // 450ms 进场动画完成后进入 200ms ForwardSettleHold，保持底层挂载且不误判为退场
        drainStageFramesOnly()
        assertTrue(state.stageController.isActive)
        assertFalse(state.stageController.isEntering(entry.key))
        assertFalse(state.stageController.isExiting(entry.key))
        assertFalse(state.isReaderTransitioningOut)
        assertEquals(listOf("entry_0_Bookshelf"), state.visibleRegularEntries.map { it.key })

        drainStageAnimations(state)
        assertFalse(state.stageController.isActive)
        assertFalse(state.stageController.isEntering(entry.key))
        assertFalse(state.stageController.isExiting(entry.key))
        assertFalse(state.isReaderTransitioningOut)
        assertTrue(state.visibleRegularEntries.isEmpty())

        state.closeReaderByClick(1080f, false, false)
        assertEquals(ReaderStageState.ClosingContent(entry), state.readerStageState)
        assertNull(state.activeEntry)
        assertSame(entry, state.visibleEntry)
        assertTrue(state.isReaderOpen)
        assertFalse(state.isCoverPresentation)
        assertTrue(state.isNonCoverReaderOpen)
        assertFalse(state.isReaderInteractive)
        assertTrue(state.stageController.isExiting(entry.key))
        assertFalse(state.stageController.isEntering(entry.key))
        assertTrue(state.isReaderTransitioningOut)
        assertFalse(state.isMainScreenTopActive)
        assertTrue(state.stageController.isClosing)
        assertEquals(listOf("entry_0_Bookshelf"), state.visibleRegularEntries.map { it.key })

        // 退场途中重复触发关闭与章节回调均应忽略
        state.closeReaderByClick(1080f, false, false)
        state.onCoverChapterChanged(true)
        assertEquals(ReaderStageState.ClosingContent(entry), state.readerStageState)

        drainStageAnimations(state)
        assertEquals(ReaderStageState.Closed, state.readerStageState)
        assertNull(state.visibleEntry)
        assertFalse(state.isReaderOpen)
        assertNull(harness.getLatestSavedRoute())
        assertTrue(trackingVm.cleared)
        assertEquals(Lifecycle.State.DESTROYED, entry.lifecycle.currentState)
        assertTrue(entry.key in harness.saveableHolder.removedKeys)
    }

    @Test
    fun `cover click close enters ClosingCover and cleans up after transition`() {
        val harness = createHarness()
        val state = harness.state

        state.openReader(ReaderRoute(bookId = 4L, initialChapterIndex = 0, isOpeningAsCover = true), 1080f, false, false)
        idleMainLooper()
        val entry = state.activeEntry!!
        val trackingVm = entry.attachTrackingViewModel()

        state.closeReaderByClick(1080f, false, false)
        assertEquals(ReaderStageState.ClosingCover(entry), state.readerStageState)
        assertNull(state.activeEntry)
        assertSame(entry, state.visibleEntry)
        assertTrue(state.isCoverPresentation)
        assertFalse(state.isNonCoverReaderOpen)
        assertFalse(state.isReaderInteractive)
        assertTrue(state.isReaderTransitioningOut)
        assertTrue(state.isMainScreenTopActive)

        // ClosingCover 期间忽略迟到的章节切换通知
        state.onCoverChapterChanged(false)
        assertEquals(ReaderStageState.ClosingCover(entry), state.readerStageState)

        idleMainLooper()
        assertEquals(ReaderStageState.Closed, state.readerStageState)
        assertNull(state.visibleEntry)
        assertNull(harness.getLatestSavedRoute())
        assertTrue(trackingVm.cleared)
        assertEquals(Lifecycle.State.DESTROYED, entry.lifecycle.currentState)
        assertTrue(entry.key in harness.saveableHolder.removedKeys)
    }

    @Test
    fun `repeated openReader clears previous active, closing, and suspended detail entries`() {
        val harness = createHarness()
        val state = harness.state

        // 1. ActiveContent 直接被新 openReader 替换
        state.openReader(ReaderRoute(bookId = 10L, initialChapterIndex = 1, isOpeningAsCover = false), 1080f, false, false)
        drainStageAnimations(state)
        val firstEntry = state.activeEntry!!
        val firstVm = firstEntry.attachTrackingViewModel()

        state.openReader(ReaderRoute(bookId = 11L, initialChapterIndex = 0, isOpeningAsCover = true), 1080f, false, false)
        assertTrue(firstVm.cleared)
        assertEquals(Lifecycle.State.DESTROYED, firstEntry.lifecycle.currentState)
        assertTrue(firstEntry.key in harness.saveableHolder.removedKeys)

        val secondEntry = state.activeEntry!!
        val secondVm = secondEntry.attachTrackingViewModel()

        // 2. ClosingCover 退场途中被新 openReader 打断替换
        state.closeReaderByClick(1080f, false, false)
        assertEquals(ReaderStageState.ClosingCover(secondEntry), state.readerStageState)

        state.openReader(ReaderRoute(bookId = 12L, initialChapterIndex = 2, isOpeningAsCover = false), 1080f, false, false)
        idleMainLooper()
        assertTrue(secondVm.cleared)
        assertEquals(Lifecycle.State.DESTROYED, secondEntry.lifecycle.currentState)
        assertTrue(secondEntry.key in harness.saveableHolder.removedKeys)

        val thirdEntry = state.activeEntry!!
        val thirdVm = thirdEntry.attachTrackingViewModel()
        drainStageAnimations(state)

        // 3. SuspendedUnderRegular(BookDetail) 打开新书时同时清理 BookDetail 与旧阅读器
        state.suspendReaderAndNavigateToDetail(bookId = 12L, containerWidthPx = 1080f, darkTheme = false, isRtl = false)
        drainStageAnimations(state)
        val detailEntry = state.regularStack.last()
        assertTrue(detailEntry.route is BookDetailRoute)
        val detailVm = detailEntry.attachTrackingViewModel()

        state.openReader(ReaderRoute(bookId = 13L, initialChapterIndex = 0, isOpeningAsCover = false), 1080f, false, false)
        assertTrue(thirdVm.cleared)
        assertTrue(detailVm.cleared)
        assertTrue(thirdEntry.key in harness.saveableHolder.removedKeys)
        assertTrue(detailEntry.key in harness.saveableHolder.removedKeys)
        assertFalse(state.isSuspendedUnderRegular)
        assertFalse(harness.getLatestSavedSuspended())
        assertEquals(1, state.regularStack.size)
        assertEquals(13L, state.activeEntry?.route?.bookId)
    }

    @Test
    fun `suspendReaderAndNavigate preserves cover and content modes and resumes cleanly on pop`() {
        val harness = createHarness()
        val state = harness.state

        // A. 从封面挂起进入详情页，返回后恢复为 ActiveCover
        state.openReader(ReaderRoute(bookId = 20L, initialChapterIndex = 0, isOpeningAsCover = true), 1080f, false, false)
        idleMainLooper()
        val coverEntry = state.activeEntry!!

        state.suspendReaderAndNavigateToDetail(bookId = 20L, containerWidthPx = 1080f, darkTheme = false, isRtl = false)
        drainStageAnimations(state)

        assertEquals(ReaderStageState.SuspendedUnderRegular(coverEntry, isCover = true), state.readerStageState)
        assertTrue(state.isSuspendedUnderRegular)
        assertTrue(state.isCoverPresentation)
        assertFalse(state.isNonCoverReaderOpen)
        assertFalse(state.isReaderInteractive)
        assertTrue(state.isReaderTransitioningOut)
        assertTrue(harness.getLatestSavedSuspended())
        assertEquals(2, state.regularStack.size)

        // 挂起期间忽略章节回调与直接 closeReaderByClick
        state.onCoverChapterChanged(false)
        state.closeReaderByClick(1080f, false, false)
        assertEquals(ReaderStageState.SuspendedUnderRegular(coverEntry, isCover = true), state.readerStageState)

        val detailEntry = state.regularStack.last()
        val detailVm = detailEntry.attachTrackingViewModel()
        state.popBackStackByClick(1080f, false, false)
        drainStageAnimations(state)

        assertEquals(ReaderStageState.ActiveCover(coverEntry), state.readerStageState)
        assertFalse(state.isSuspendedUnderRegular)
        assertFalse(harness.getLatestSavedSuspended())
        assertEquals(1, state.regularStack.size)
        assertTrue(detailVm.cleared)
        assertTrue(detailEntry.key in harness.saveableHolder.removedKeys)

        // B. 已有底层常规栈 (Bookshelf -> BookDetail -> Reader -> CustomCss) 时预测式返回应回到 Reader
        state.closeReaderByClick(1080f, false, false)
        idleMainLooper()
        state.navigateTo(BookDetailRoute(21L), 1080f, false, false)
        drainStageAnimations(state)
        state.openReader(ReaderRoute(bookId = 21L, initialChapterIndex = 1, isOpeningAsCover = false), 1080f, false, false)
        drainStageAnimations(state)
        val contentEntry = state.activeEntry!!

        state.suspendReaderAndNavigate(CustomCssEditorRoute, 1080f, false, false)
        drainStageAnimations(state)
        assertEquals(3, state.regularStack.size)
        assertEquals(ReaderStageState.SuspendedUnderRegular(contentEntry, isCover = false), state.readerStageState)
        assertFalse(state.isCoverPresentation)
        assertTrue(state.isNonCoverReaderOpen)

        val cssEntry = state.regularStack.last()
        val cssVm = cssEntry.attachTrackingViewModel()
        val backChannel = Channel<BackEventCompat>(Channel.UNLIMITED)
        val backJob = scope.launch {
            state.handleRegularPredictiveBack(
                progressFlow = backChannel.receiveAsFlow(),
                size = IntSize(1080, 2400),
                density = 3f,
                isRtl = false,
                cornerRadius = 48f,
                darkTheme = false,
            )
        }
        idleMainLooper()
        backChannel.trySend(BackEventCompat(10f, 400f, 0.4f, BackEventCompat.EDGE_LEFT))
        idleMainLooper()

        assertEquals(contentEntry.key, state.stageController.bottomKey)
        assertEquals(cssEntry.key, state.stageController.topKey)

        backChannel.close()
        drainStageAnimations(state)
        assertTrue(backJob.isCompleted)
        assertEquals(ReaderStageState.ActiveContent(contentEntry), state.readerStageState)
        assertFalse(state.isSuspendedUnderRegular)
        assertFalse(harness.getLatestSavedSuspended())
        assertEquals(2, state.regularStack.size)
        assertTrue(cssVm.cleared)
    }

    @Test
    fun `cover predictive back cancel restores ActiveCover and commit closes and cleans up`() {
        val harness = createHarness()
        val state = harness.state

        state.openReader(ReaderRoute(bookId = 30L, initialChapterIndex = 0, isOpeningAsCover = true), 1080f, false, false)
        idleMainLooper()
        val entry = state.activeEntry!!
        val trackingVm = entry.attachTrackingViewModel()

        // 1. 取消手势
        val cancelChannel = Channel<BackEventCompat>(Channel.UNLIMITED)
        val cancelJob = scope.launch {
            state.handleReaderPredictiveBack(
                progressFlow = cancelChannel.receiveAsFlow(),
                size = IntSize(1080, 2400),
                density = 3f,
                isRtl = false,
                cornerRadius = 48f,
                darkTheme = false,
            )
        }
        idleMainLooper()
        cancelChannel.trySend(BackEventCompat(10f, 500f, 0.35f, BackEventCompat.EDGE_LEFT))
        idleMainLooper()

        assertEquals(ReaderStageState.CoverPredictiveBack(entry), state.readerStageState)
        assertTrue(state.isCoverPredictiveSeeking)
        assertTrue(state.isCoverPresentation)
        assertFalse(state.isReaderInteractive)
        assertTrue(state.isReaderTransitioningOut)
        assertFalse(state.isMainScreenTopActive)

        // 预测式返回拖动途中忽略章节回调
        state.onCoverChapterChanged(false)
        assertEquals(ReaderStageState.CoverPredictiveBack(entry), state.readerStageState)

        cancelJob.cancel()
        idleMainLooper()
        assertEquals(ReaderStageState.ActiveCover(entry), state.readerStageState)
        assertFalse(state.isCoverPredictiveSeeking)
        assertFalse(trackingVm.cleared)

        // 2. 提交手势
        val commitChannel = Channel<BackEventCompat>(Channel.UNLIMITED)
        val commitJob = scope.launch {
            state.handleReaderPredictiveBack(
                progressFlow = commitChannel.receiveAsFlow(),
                size = IntSize(1080, 2400),
                density = 3f,
                isRtl = false,
                cornerRadius = 48f,
                darkTheme = false,
            )
        }
        idleMainLooper()
        commitChannel.trySend(BackEventCompat(10f, 500f, 0.25f, BackEventCompat.EDGE_LEFT))
        commitChannel.trySend(BackEventCompat(10f, 500f, 0.65f, BackEventCompat.EDGE_LEFT))
        idleMainLooper()
        assertEquals(ReaderStageState.CoverPredictiveBack(entry), state.readerStageState)

        commitChannel.close()
        idleMainLooper()
        assertTrue(commitJob.isCompleted)
        assertEquals(ReaderStageState.Closed, state.readerStageState)
        assertNull(state.visibleEntry)
        assertTrue(trackingVm.cleared)
        assertTrue(entry.key in harness.saveableHolder.removedKeys)
    }

    @Test
    fun `content predictive back handles cancel, commit, and empty-flow fallback`() {
        val harness = createHarness()
        val state = harness.state

        state.openReader(ReaderRoute(bookId = 40L, initialChapterIndex = 2, isOpeningAsCover = false), 1080f, false, false)
        drainStageAnimations(state)
        val entry = state.activeEntry!!
        val trackingVm = entry.attachTrackingViewModel()

        // 1. 取消手势保持 ActiveContent
        val cancelChannel = Channel<BackEventCompat>(Channel.UNLIMITED)
        val cancelJob = scope.launch {
            state.handleReaderPredictiveBack(
                progressFlow = cancelChannel.receiveAsFlow(),
                size = IntSize(1080, 2400),
                density = 3f,
                isRtl = false,
                cornerRadius = 48f,
                darkTheme = false,
            )
        }
        idleMainLooper()
        cancelChannel.trySend(BackEventCompat(10f, 500f, 0.3f, BackEventCompat.EDGE_LEFT))
        idleMainLooper()
        assertTrue(state.stageController.isActive)
        assertTrue(state.stageController.isExiting(entry.key))
        assertTrue(state.isReaderTransitioningOut)

        cancelJob.cancel()
        idleMainLooper()
        assertTrue(state.stageController.isActive)
        assertTrue(state.stageController.isExiting(entry.key))
        assertTrue(state.isReaderTransitioningOut)

        drainStageAnimations(state)
        assertEquals(ReaderStageState.ActiveContent(entry), state.readerStageState)
        assertFalse(state.stageController.isExiting(entry.key))
        assertFalse(state.isReaderTransitioningOut)
        assertFalse(trackingVm.cleared)

        // 2. 提交手势转入 ClosingContent 并完成退场清理
        val commitChannel = Channel<BackEventCompat>(Channel.UNLIMITED)
        val commitJob = scope.launch {
            state.handleReaderPredictiveBack(
                progressFlow = commitChannel.receiveAsFlow(),
                size = IntSize(1080, 2400),
                density = 3f,
                isRtl = false,
                cornerRadius = 48f,
                darkTheme = false,
            )
        }
        idleMainLooper()
        commitChannel.trySend(BackEventCompat(10f, 500f, 0.5f, BackEventCompat.EDGE_LEFT))
        idleMainLooper()
        commitChannel.close()
        idleMainLooper()

        assertTrue(commitJob.isCompleted)
        assertEquals(ReaderStageState.ClosingContent(entry), state.readerStageState)
        assertTrue(state.stageController.isClosing)

        drainStageAnimations(state)
        assertEquals(ReaderStageState.Closed, state.readerStageState)
        assertTrue(trackingVm.cleared)
        assertTrue(entry.key in harness.saveableHolder.removedKeys)

        // 3. 空进度流兜底触发 click close
        state.openReader(ReaderRoute(bookId = 41L, initialChapterIndex = 1, isOpeningAsCover = false), 1080f, false, false)
        drainStageAnimations(state)
        val fallbackEntry = state.activeEntry!!
        val fallbackVm = fallbackEntry.attachTrackingViewModel()

        val fallbackJob = scope.launch {
            state.handleReaderPredictiveBack(
                progressFlow = emptyFlow(),
                size = IntSize(1080, 2400),
                density = 3f,
                isRtl = false,
                cornerRadius = 48f,
                darkTheme = false,
            )
        }
        idleMainLooper()
        assertTrue(fallbackJob.isCompleted)
        assertEquals(ReaderStageState.ClosingContent(fallbackEntry), state.readerStageState)

        drainStageAnimations(state)
        assertEquals(ReaderStageState.Closed, state.readerStageState)
        assertTrue(fallbackVm.cleared)
    }

    @Test
    fun `process death restoration aligns cover mode and clears orphaned suspended flag`() {
        // 1. 合法封面阅读器恢复
        val coverRoute = ReaderRoute(bookId = 50L, initialChapterIndex = 0, isOpeningAsCover = true)
        val coverHarness = createHarness(
            initialReaderRouteString = coverRoute.serialize(),
            initialReaderSuspendedByDetail = false,
            initialCoverState = coverRoute.isOpeningAsCover,
        )
        val restoredCoverState = coverHarness.state.readerStageState as ReaderStageState.ActiveCover
        assertEquals(coverRoute, restoredCoverState.entry.route)
        assertTrue(coverHarness.state.isCoverPresentation)
        assertFalse(coverHarness.state.isNonCoverReaderOpen)
        assertEquals(CoverTransitionController.Mode.IdleOpen, coverHarness.state.coverController.mode)

        // 2. 合法封面阅读器在挂起态恢复
        val suspendedCoverHarness = createHarness(
            initialReaderRouteString = coverRoute.serialize(),
            initialReaderSuspendedByDetail = true,
            initialCoverState = coverRoute.isOpeningAsCover,
            extraRegularRoutes = listOf(BookDetailRoute(50L)),
        )
        val suspendedState = suspendedCoverHarness.state.readerStageState as ReaderStageState.SuspendedUnderRegular
        assertTrue(suspendedState.isCover)
        assertTrue(suspendedCoverHarness.state.isSuspendedUnderRegular)
        assertTrue(suspendedCoverHarness.state.isCoverPresentation)

        // 3. 合法正文阅读器恢复
        val contentRoute = ReaderRoute(bookId = 51L, initialChapterIndex = 3, isOpeningAsCover = false)
        val contentHarness = createHarness(
            initialReaderRouteString = contentRoute.serialize(),
            initialReaderSuspendedByDetail = false,
            initialCoverState = contentRoute.isOpeningAsCover,
        )
        assertTrue(contentHarness.state.readerStageState is ReaderStageState.ActiveContent)
        assertFalse(contentHarness.state.isCoverPresentation)
        assertTrue(contentHarness.state.isNonCoverReaderOpen)

        // 4. 路由反序列化失败时强制重置挂起标记与无效路由字符串
        val invalidHarness = createHarness(
            initialReaderRouteString = "BookshelfRoute",
            initialReaderSuspendedByDetail = true,
        )
        assertEquals(ReaderStageState.Closed, invalidHarness.state.readerStageState)
        assertFalse(invalidHarness.state.isSuspendedUnderRegular)
        assertNull(invalidHarness.getLatestSavedRoute())
        assertFalse(invalidHarness.getLatestSavedSuspended())
        assertTrue(false in invalidHarness.savedSuspendedFlags)

        // 5. 空路由叠加孤立挂起标记同样自愈清零
        val orphanHarness = createHarness(
            initialReaderRouteString = null,
            initialReaderSuspendedByDetail = true,
        )
        assertEquals(ReaderStageState.Closed, orphanHarness.state.readerStageState)
        assertFalse(orphanHarness.state.isSuspendedUnderRegular)
        assertFalse(orphanHarness.getLatestSavedSuspended())
    }

    @Test
    fun `disposeAll cancels cover transition job and clears entries without wiping saved route`() {
        val harness = createHarness()
        val state = harness.state

        val route = ReaderRoute(bookId = 60L, initialChapterIndex = 0, isOpeningAsCover = true)
        state.openReader(route, 1080f, false, false)
        val readerEntry = state.visibleEntry!!
        val readerVm = readerEntry.attachTrackingViewModel()
        val bookshelfEntry = state.regularStack.first()
        val bookshelfVm = bookshelfEntry.attachTrackingViewModel()

        state.disposeAll()
        idleMainLooper()

        assertEquals(ReaderStageState.Closed, state.readerStageState)
        assertTrue(readerVm.cleared)
        assertTrue(bookshelfVm.cleared)
        assertEquals(Lifecycle.State.DESTROYED, readerEntry.lifecycle.currentState)
        assertEquals(Lifecycle.State.DESTROYED, bookshelfEntry.lifecycle.currentState)
        // disposeAll 可能由配置变更触发，不得覆盖持久化路由字符串
        assertEquals(route.serialize(), harness.getLatestSavedRoute())
    }

    private data class TestHarness(
        val state: NavigationState,
        val saveableHolder: RecordingSaveableStateHolder,
        val savedRoutes: MutableList<String?>,
        val savedSuspendedFlags: MutableList<Boolean>,
        val getLatestSavedRoute: () -> String?,
        val getLatestSavedSuspended: () -> Boolean,
    )

    private class RecordingSaveableStateHolder : SaveableStateHolder {
        val removedKeys = mutableListOf<Any>()

        @Composable
        override fun SaveableStateProvider(key: Any, content: @Composable () -> Unit) {
            content()
        }

        override fun removeState(key: Any) {
            removedKeys.add(key)
        }
    }

    private class TrackingViewModel : ViewModel() {
        var cleared: Boolean = false
            private set

        override fun onCleared() {
            cleared = true
        }
    }

    private fun AperireNavEntry<*>.attachTrackingViewModel(): TrackingViewModel =
        ViewModelProvider(
            this,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = TrackingViewModel() as T
            },
        )[TrackingViewModel::class.java]

    private class TestFrameClock : MonotonicFrameClock {
        private data class FrameWaiter<R>(
            val onFrame: (Long) -> R,
            val continuation: CancellableContinuation<R>,
        )

        private val waiters = ArrayDeque<FrameWaiter<*>>()
        var frameTimeNanos: Long = 0L
            private set

        val hasWaiters: Boolean
            get() = waiters.isNotEmpty()

        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R =
            suspendCancellableCoroutine { cont ->
                val waiter = FrameWaiter(onFrame, cont)
                waiters.addLast(waiter)
                cont.invokeOnCancellation { waiters.remove(waiter) }
            }

        fun advanceFrame(stepNanos: Long) {
            frameTimeNanos += stepNanos
            val batch = ArrayList<FrameWaiter<*>>(waiters.size)
            while (waiters.isNotEmpty()) {
                batch.add(waiters.removeFirst())
            }
            batch.forEach { deliver(it, frameTimeNanos) }
        }

        private fun <R> deliver(waiter: FrameWaiter<R>, timeNanos: Long) {
            if (waiter.continuation.isActive) {
                val result = runCatching { waiter.onFrame(timeNanos) }
                waiter.continuation.resumeWith(result)
            }
        }
    }
}
