package com.dollchestra.aperire.ui.reader.canvas.txt

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.VolumeKeyDispatcher
import com.dollchestra.aperire.domain.model.DoubleTapAction
import com.dollchestra.aperire.domain.model.PageMode
import com.dollchestra.aperire.domain.model.PageTurnAnimation
import com.dollchestra.aperire.domain.model.ReaderBlock
import com.dollchestra.aperire.domain.model.ReaderPage
import com.dollchestra.aperire.domain.model.ReaderTapAction
import com.dollchestra.aperire.domain.model.ReadingSettings
import com.dollchestra.aperire.domain.model.TextType
import com.dollchestra.aperire.domain.model.reader.ReaderSeekMath
import com.dollchestra.aperire.domain.reader.math.DampedOverscrollMath
import com.dollchestra.aperire.ui.reader.canvas.ReaderCanvasState
import com.dollchestra.aperire.ui.reader.shell.DampedPullDirection
import com.dollchestra.aperire.ui.reader.shell.DampedPullIndicator
import com.dollchestra.aperire.ui.reader.shell.ReaderAutoTurnEffect
import com.dollchestra.aperire.ui.reader.shell.ReaderVolumeKeyEffect
import com.dollchestra.aperire.ui.reader.canvas.resolveTapAction
import com.dollchestra.aperire.ui.theme.LocalReadingColors
import com.dollchestra.aperire.ui.theme.PillShape
import com.dollchestra.aperire.ui.theme.toReaderFontFamily
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * TXT 纯文本专用阅读画布 (TxtReaderCanvas)
 *
 * 专职负责基于 Compose TextMeasurer 的纯文本离线排版与双模式渲染：
 * 1. 水平分页模式 (PageMode.Horizontal): 离线分页算法切片、HorizontalPager 翻页手势、动效过渡与标准页码换算
 * 2. 垂直连续滚动模式 (PageMode.Vertical): LazyColumn 块级流式排版、连续滚动物理阻尼与快速滚动条
 * 3. TXT 独占的双击交互（添加书签、开关自动翻页、切换主题）与点击翻页热区响应
 */
@Composable
fun TxtReaderCanvas(
    state: ReaderCanvasState,
    volumeDispatcher: VolumeKeyDispatcher?,
    modifier: Modifier = Modifier
) {
    val uiState = state.uiState
    val settings = state.settings
    val showControls = state.showControls
    val onPrevChapter = state.onPrevChapter
    val onNextChapter = state.onNextChapter
    val onToggleControls = state.onToggleControls
    val onProgressUpdate = state.onProgressUpdate
    val onToggleBookmark = state.onToggleBookmark ?: { false }
    val onToggleAutoTurn = state.onToggleAutoTurn ?: {}
    val onCycleTheme = state.onCycleTheme ?: {}
    val onPageProgressChanged = state.onPageProgressChanged

    val readingColors = LocalReadingColors.current
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val paginator = remember(textMeasurer) { TextPaginator(textMeasurer) }
    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current

    fun performTurnHaptic() {
        if (settings.hapticFeedback) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    fun performBoundaryHaptic() {
        if (settings.boundaryHapticFeedback) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    fun handleDoubleTap(currentCharOffset: Int) {
        when (settings.doubleTapAction) {
            DoubleTapAction.None -> {}
            DoubleTapAction.ToggleBookmark -> {
                coroutineScope.launch {
                    onToggleBookmark(currentCharOffset)
                    performTurnHaptic()
                }
            }
            DoubleTapAction.ToggleAutoTurn -> {
                onToggleAutoTurn()
                performTurnHaptic()
            }
            DoubleTapAction.ToggleTheme -> {
                onCycleTheme()
                performTurnHaptic()
            }
        }
    }

    when (settings.pageMode) {
        PageMode.Horizontal -> {
            BoxWithConstraints(
                modifier = modifier.fillMaxSize().displayCutoutPadding()
            ) {
                val widthPx = constraints.maxWidth
                val heightPx = constraints.maxHeight

                val pages = remember(uiState.currentChapterIndex, uiState.currentBlocks, widthPx, heightPx, settings) {
                    paginator.paginate(
                        chapterIndex = uiState.currentChapterIndex,
                        blocks = uiState.currentBlocks,
                        constraints = PaginatorConstraints(widthPx, heightPx, density),
                        settings = settings
                    )
                }

                val initialPage = remember(pages) {
                    ReaderSeekMath.resolveTargetIndex(
                        itemCount = pages.size,
                        initialCharOffset = uiState.initialCharOffset,
                        initialChapterProgress = uiState.initialChapterProgress,
                        offsetFinder = { offset -> paginator.findPageIndexForOffset(pages, offset) }
                    )
                }

                val pagerState = rememberPagerState(
                    initialPage = initialPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0)),
                    pageCount = { pages.size.coerceAtLeast(1) }
                )

                LaunchedEffect(uiState.currentChapterIndex, pages, uiState.seekRequestId) {
                    if (pages.isNotEmpty()) {
                        val targetPage = ReaderSeekMath.resolveTargetIndex(
                            itemCount = pages.size,
                            initialCharOffset = uiState.initialCharOffset,
                            initialChapterProgress = uiState.initialChapterProgress,
                            offsetFinder = { offset -> paginator.findPageIndexForOffset(pages, offset) }
                        )
                        if (pagerState.currentPage != targetPage) {
                            pagerState.scrollToPage(targetPage.coerceIn(0, pages.size - 1))
                        }
                    }
                }

                LaunchedEffect(pagerState.currentPage, pages, uiState.currentChapterIndex) {
                    if (pages.isNotEmpty() && pagerState.currentPage in pages.indices) {
                        val page = pages[pagerState.currentPage]
                        val chapterProg = ReaderSeekMath.calculateChapterProgress(
                            currentPage = pagerState.currentPage + 1,
                            totalPages = pages.size
                        )
                        onProgressUpdate(uiState.currentChapterIndex, page.startCharOffset, chapterProg)
                        onPageProgressChanged?.invoke(pagerState.currentPage + 1, pages.size)
                    }
                }

                fun handleHorizontalPageTurn(forward: Boolean) {
                    if (forward) {
                        val basePage = if (pagerState.isScrollInProgress) pagerState.targetPage else pagerState.currentPage
                        val targetPage = (basePage + 1).coerceAtMost(pages.size - 1)
                        if (targetPage > pagerState.currentPage) {
                            coroutineScope.launch {
                                pagerState.animateScrollToPage(targetPage)
                            }
                            performTurnHaptic()
                        } else if (basePage >= pages.size - 1) {
                            if (uiState.currentChapterIndex < uiState.chapters.size - 1) {
                                onNextChapter()
                                performTurnHaptic()
                            } else {
                                performBoundaryHaptic()
                            }
                        }
                    } else {
                        val basePage = if (pagerState.isScrollInProgress) pagerState.targetPage else pagerState.currentPage
                        val targetPage = (basePage - 1).coerceAtLeast(0)
                        if (targetPage < pagerState.currentPage) {
                            coroutineScope.launch {
                                pagerState.animateScrollToPage(targetPage)
                            }
                            performTurnHaptic()
                        } else if (basePage <= 0) {
                            if (uiState.currentChapterIndex > 0) {
                                onPrevChapter()
                                performTurnHaptic()
                            } else {
                                performBoundaryHaptic()
                            }
                        }
                    }
                }

                // 统一音量键翻页
                ReaderVolumeKeyEffect(
                    volumeDispatcher = volumeDispatcher,
                    enabled = settings.volumeKeyTurn,
                    reverse = settings.reverseVolumeKeys,
                    onTurnPage = { forward ->
                        handleHorizontalPageTurn(forward)
                    }
                )

                // 统一自动翻页
                ReaderAutoTurnEffect(
                    enabled = settings.autoTurnEnabled && pages.isNotEmpty(),
                    intervalSeconds = settings.autoTurnIntervalSeconds,
                    paused = showControls,
                    onTurnPage = {
                        handleHorizontalPageTurn(true)
                    }
                )

                if (pages.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.reader_empty_chapter),
                            color = readingColors.onSurface
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(settings, showControls) {
                                detectTapGestures(
                                    onTap = { offset ->
                                        when (resolveTapAction(offset, size, settings)) {
                                            ReaderTapAction.PrevPage -> handleHorizontalPageTurn(false)
                                            ReaderTapAction.NextPage -> handleHorizontalPageTurn(true)
                                            ReaderTapAction.ToggleControls -> onToggleControls()
                                        }
                                    },
                                    onDoubleTap = if (settings.doubleTapAction != DoubleTapAction.None) {
                                        {
                                            val currentPageObj = pages.getOrNull(pagerState.currentPage)
                                            val currentOffset = currentPageObj?.startCharOffset ?: 0
                                            handleDoubleTap(currentOffset)
                                        }
                                    } else null
                                )
                            }
                    ) {
                        HorizontalPager(
                            state = pagerState,
                            userScrollEnabled = true,
                            modifier = Modifier.fillMaxSize(),
                            key = { pageIndex ->
                                if (pageIndex in pages.indices) {
                                    "${pages[pageIndex].chapterIndex}_${pages[pageIndex].pageIndex}"
                                } else {
                                    pageIndex
                                }
                            }
                        ) { pageIndex ->
                            if (pageIndex in pages.indices) {
                                val page = pages[pageIndex]
                                val pageModifier = when (settings.pageTurnAnimation) {
                                    PageTurnAnimation.Slide -> Modifier
                                    PageTurnAnimation.Cover -> {
                                        Modifier.graphicsLayer {
                                            val pageOffset = (
                                                (pagerState.currentPage - pageIndex) +
                                                    pagerState.currentPageOffsetFraction
                                                )
                                            if (pageOffset > 0f) {
                                                translationX = size.width * pageOffset * 0.3f
                                                alpha = (1f - pageOffset * 0.5f).coerceIn(0.5f, 1f)
                                            } else {
                                                translationX = 0f
                                                alpha = 1f
                                            }
                                        }
                                    }
                                    PageTurnAnimation.Fade -> {
                                        Modifier.graphicsLayer {
                                            val pageOffset = kotlin.math.abs(
                                                (pagerState.currentPage - pageIndex) +
                                                    pagerState.currentPageOffsetFraction
                                            )
                                            alpha = (1f - pageOffset).coerceIn(0f, 1f)
                                        }
                                    }
                                    PageTurnAnimation.Curl -> {
                                        Modifier.graphicsLayer {
                                            val pageOffset = (
                                                (pagerState.currentPage - pageIndex) +
                                                    pagerState.currentPageOffsetFraction
                                                )
                                            if (pageOffset > 0f) {
                                                val angle = (-pageOffset * 55f).coerceIn(-55f, 0f)
                                                rotationY = angle
                                                cameraDistance = 16f * density.density
                                                transformOrigin = TransformOrigin(0f, 0.5f)
                                                alpha = (1f - pageOffset * 0.4f).coerceIn(0.6f, 1f)
                                            } else {
                                                alpha = 1f
                                            }
                                        }
                                    }
                                    PageTurnAnimation.None -> Modifier
                                }
                                Box(modifier = Modifier.fillMaxSize().then(pageModifier)) {
                                    PageContentView(
                                        page = page,
                                        settings = settings
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        PageMode.Vertical -> {
            BoxWithConstraints(modifier = modifier.fillMaxSize()) {
                val lazyListState = rememberLazyListState()
                val viewportHeightPx = constraints.maxHeight.toFloat()
                val scrollOverlapPx = with(density) { settings.scrollOverlapDp.dp.toPx() }
                val scrollStepPx = (viewportHeightPx - scrollOverlapPx).coerceAtLeast(150f)

                val blockCharOffsets = remember(uiState.currentBlocks) {
                    val lengths = uiState.currentBlocks.map { block ->
                        if (block is ReaderBlock.Text) block.content.length else 0
                    }
                    ReaderSeekMath.buildCumulativeOffsets(lengths)
                }

                LaunchedEffect(uiState.currentChapterIndex, uiState.currentBlocks, uiState.seekRequestId) {
                    if (uiState.currentBlocks.isNotEmpty()) {
                        val targetIndex = ReaderSeekMath.resolveTargetIndex(
                            itemCount = uiState.currentBlocks.size,
                            initialCharOffset = uiState.initialCharOffset,
                            initialChapterProgress = uiState.initialChapterProgress,
                            offsetFinder = { offset -> ReaderSeekMath.findIndexByOffset(blockCharOffsets, offset) }
                        )
                        lazyListState.scrollToItem(targetIndex)
                    }
                }

                LaunchedEffect(lazyListState.firstVisibleItemIndex, uiState.currentChapterIndex, uiState.currentBlocks) {
                    if (uiState.currentBlocks.isNotEmpty() && lazyListState.firstVisibleItemIndex in uiState.currentBlocks.indices) {
                        val offset = blockCharOffsets.getOrElse(lazyListState.firstVisibleItemIndex) { 0 }
                        val totalBlocks = uiState.currentBlocks.size.coerceAtLeast(1)
                        val chapterProg = ReaderSeekMath.calculateChapterProgress(
                            currentPage = lazyListState.firstVisibleItemIndex + 1,
                            totalPages = totalBlocks
                        )
                        onProgressUpdate(uiState.currentChapterIndex, offset, chapterProg)
                        onPageProgressChanged?.invoke(lazyListState.firstVisibleItemIndex + 1, totalBlocks)
                    }
                }

                var verticalScrollJob by remember { mutableStateOf<Job?>(null) }
                var activeTargetDelta by remember { mutableFloatStateOf(0f) }
                var activeConsumedDelta by remember { mutableFloatStateOf(0f) }
                var currentVelocity by remember { mutableFloatStateOf(0f) }

                DisposableEffect(Unit) {
                    onDispose {
                        verticalScrollJob?.cancel()
                        verticalScrollJob = null
                        activeTargetDelta = 0f
                        activeConsumedDelta = 0f
                        currentVelocity = 0f
                    }
                }

                fun smoothScrollByAccumulated(step: Float) {
                    val remaining = if (verticalScrollJob?.isActive == true) {
                        activeTargetDelta - activeConsumedDelta
                    } else {
                        currentVelocity = 0f
                        0f
                    }
                    val target = remaining + step
                    activeTargetDelta = target
                    activeConsumedDelta = 0f
                    val initialVelocity = currentVelocity

                    verticalScrollJob?.cancel()
                    verticalScrollJob = coroutineScope.launch {
                        try {
                            lazyListState.scroll {
                                var prev = 0f
                                AnimationState(
                                    initialValue = 0f,
                                    initialVelocity = initialVelocity
                                ).animateTo(
                                    targetValue = target,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                ) {
                                    val delta = value - prev
                                    val consumed = scrollBy(delta)
                                    activeConsumedDelta += consumed
                                    currentVelocity = this.velocity
                                    prev = value
                                }
                            }
                        } finally {
                            if (kotlin.math.abs(activeConsumedDelta) >= kotlin.math.abs(activeTargetDelta) - 0.5f) {
                                activeTargetDelta = 0f
                                activeConsumedDelta = 0f
                                currentVelocity = 0f
                            }
                        }
                    }
                }

                fun turnToPrevPageVertical() {
                    if (lazyListState.canScrollBackward) {
                        smoothScrollByAccumulated(-scrollStepPx)
                        performTurnHaptic()
                    } else {
                        if (uiState.currentChapterIndex > 0) {
                            onPrevChapter()
                            performTurnHaptic()
                        } else {
                            performBoundaryHaptic()
                        }
                    }
                }

                fun turnToNextPageVertical() {
                    if (lazyListState.canScrollForward) {
                        smoothScrollByAccumulated(scrollStepPx)
                        performTurnHaptic()
                    } else {
                        if (uiState.currentChapterIndex < uiState.chapters.size - 1) {
                            onNextChapter()
                            performTurnHaptic()
                        } else {
                            performBoundaryHaptic()
                        }
                    }
                }

                val pullThresholdPx = DampedOverscrollMath.thresholdPx(density.density, settings.dampedPullSensitivity.thresholdDp)
                val maxPullPx = DampedOverscrollMath.maxPullPx(pullThresholdPx)

                var isDampedPulling by remember { mutableStateOf(false) }
                var dampedPullProgress by remember { mutableFloatStateOf(0f) }
                var dampedPullDirection by remember { mutableStateOf(DampedPullDirection.Up) }
                var accumulatedPullDistance by remember { mutableFloatStateOf(0f) }
                var hapticTriggered by remember { mutableStateOf(false) }
                var lastTurnTime by remember { mutableLongStateOf(0L) }

                val nestedScrollConnection = remember(uiState.currentChapterIndex, uiState.chapters.size, pullThresholdPx, maxPullPx) {
                    object : NestedScrollConnection {
                        override fun onPostScroll(
                            consumed: Offset,
                            available: Offset,
                            source: NestedScrollSource
                        ): Offset {
                            if (source == NestedScrollSource.UserInput) {
                                if (available.y < 0f && uiState.currentChapterIndex < uiState.chapters.size - 1) {
                                    dampedPullDirection = DampedPullDirection.Up
                                    accumulatedPullDistance = (accumulatedPullDistance - available.y).coerceIn(0f, maxPullPx)
                                    isDampedPulling = accumulatedPullDistance > 0f
                                    val prog = DampedOverscrollMath.progress(accumulatedPullDistance, pullThresholdPx)
                                    dampedPullProgress = prog
                                    if (prog >= 1f && !hapticTriggered) {
                                        hapticTriggered = true
                                        performBoundaryHaptic()
                                    } else if (prog < 1f && hapticTriggered) {
                                        hapticTriggered = false
                                    }
                                    return Offset(0f, available.y)
                                } else if (available.y > 0f && uiState.currentChapterIndex > 0) {
                                    dampedPullDirection = DampedPullDirection.Down
                                    accumulatedPullDistance = (accumulatedPullDistance + available.y).coerceIn(0f, maxPullPx)
                                    isDampedPulling = accumulatedPullDistance > 0f
                                    val prog = DampedOverscrollMath.progress(accumulatedPullDistance, pullThresholdPx)
                                    dampedPullProgress = prog
                                    if (prog >= 1f && !hapticTriggered) {
                                        hapticTriggered = true
                                        performBoundaryHaptic()
                                    } else if (prog < 1f && hapticTriggered) {
                                        hapticTriggered = false
                                    }
                                    return Offset(0f, available.y)
                                }
                            }
                            return Offset.Zero
                        }

                        override suspend fun onPreFling(available: Velocity): Velocity {
                            val triggered = dampedPullProgress >= 1f
                            val direction = dampedPullDirection
                            isDampedPulling = false
                            dampedPullProgress = 0f
                            accumulatedPullDistance = 0f
                            hapticTriggered = false

                            if (triggered) {
                                val now = System.currentTimeMillis()
                                if (now - lastTurnTime > 500L) {
                                    lastTurnTime = now
                                    performTurnHaptic()
                                    if (direction == DampedPullDirection.Up) {
                                        onNextChapter()
                                    } else {
                                        onPrevChapter()
                                    }
                                }
                            }
                            return Velocity.Zero
                        }
                    }
                }

                // 统一音量键翻页
                ReaderVolumeKeyEffect(
                    volumeDispatcher = volumeDispatcher,
                    enabled = settings.volumeKeyTurn,
                    reverse = settings.reverseVolumeKeys,
                    onTurnPage = { forward ->
                        if (forward) turnToNextPageVertical() else turnToPrevPageVertical()
                    }
                )

                // 统一自动翻页
                ReaderAutoTurnEffect(
                    enabled = settings.autoTurnEnabled && uiState.currentBlocks.isNotEmpty(),
                    intervalSeconds = settings.autoTurnIntervalSeconds,
                    paused = showControls,
                    onTurnPage = {
                        turnToNextPageVertical()
                    }
                )

                fun handleVerticalTap(offset: Offset, size: IntSize) {
                    when (resolveTapAction(offset, size, settings)) {
                        ReaderTapAction.PrevPage -> turnToPrevPageVertical()
                        ReaderTapAction.NextPage -> turnToNextPageVertical()
                        ReaderTapAction.ToggleControls -> onToggleControls()
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(settings, showControls) {
                            val handlePress: suspend androidx.compose.foundation.gestures.PressGestureScope.(Offset) -> Unit = {
                                val isHold = withTimeoutOrNull(180L) {
                                    tryAwaitRelease()
                                } == null
                                if (isHold) {
                                    verticalScrollJob?.cancel()
                                    verticalScrollJob = null
                                    activeTargetDelta = 0f
                                    activeConsumedDelta = 0f
                                    currentVelocity = 0f
                                    coroutineScope.launch {
                                        lazyListState.scroll { }
                                    }
                                }
                            }

                            detectTapGestures(
                                onPress = handlePress,
                                onTap = { offset -> handleVerticalTap(offset, size) },
                                onDoubleTap = if (settings.doubleTapAction != DoubleTapAction.None) {
                                    {
                                        val currentOffset = blockCharOffsets.getOrElse(lazyListState.firstVisibleItemIndex) { 0 }
                                        handleDoubleTap(currentOffset)
                                    }
                                } else null
                            )
                        }
                ) {
                    LazyColumn(
                        state = lazyListState,
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .displayCutoutPadding()
                            .nestedScroll(nestedScrollConnection)
                            .padding(
                                start = settings.pagePaddingLeftDp.dp,
                                end = settings.pagePaddingRightDp.dp,
                                top = settings.pagePaddingTopDp.dp,
                                bottom = settings.pagePaddingBottomDp.dp
                            )
                    ) {
                        items(uiState.currentBlocks) { block ->
                            BlockContentView(block = block, settings = settings)
                            Spacer(modifier = Modifier.height(settings.paragraphSpacingDp.dp))
                        }

                        item {
                            val isLastChapter = uiState.currentChapterIndex >= uiState.chapters.size - 1
                            if (isLastChapter) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 32.dp, bottom = 64.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "— ${stringResource(R.string.reader_end_of_book)} —",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = readingColors.onBackground.copy(alpha = 0.4f)
                                    )
                                }
                            } else {
                                Spacer(modifier = Modifier.height(64.dp))
                            }
                        }
                    }

                    DampedPullIndicator(
                        progress = dampedPullProgress,
                        visible = isDampedPulling,
                        direction = dampedPullDirection,
                        modifier = Modifier
                            .align(if (dampedPullDirection == DampedPullDirection.Up) Alignment.BottomCenter else Alignment.TopCenter)
                            .then(
                                if (dampedPullDirection == DampedPullDirection.Up) {
                                    Modifier.navigationBarsPadding().padding(bottom = 32.dp)
                                } else {
                                    Modifier.statusBarsPadding().padding(top = 32.dp)
                                }
                            )
                    )

                    if (!settings.hideScrollBar && uiState.currentBlocks.isNotEmpty()) {
                        val totalItems = uiState.currentBlocks.size.coerceAtLeast(1)
                        val progressFraction = (lazyListState.firstVisibleItemIndex.toFloat() / totalItems).coerceIn(0f, 1f)
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 4.dp, bottom = settings.pagePaddingBottomDp.dp)
                                .size(width = 4.dp, height = 72.dp)
                                .clip(PillShape)
                                .background(readingColors.onSurface.copy(alpha = 0.12f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(24.dp)
                                    .graphicsLayer {
                                        translationY = (72.dp.toPx() - 24.dp.toPx()) * progressFraction
                                    }
                                    .clip(PillShape)
                                    .background(readingColors.onSurface.copy(alpha = 0.4f))
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PageContentView(
    page: ReaderPage,
    settings: ReadingSettings
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                start = settings.pagePaddingLeftDp.dp,
                end = settings.pagePaddingRightDp.dp,
                top = settings.pagePaddingTopDp.dp,
                bottom = settings.pagePaddingBottomDp.dp
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top
    ) {
        page.blocks.forEach { block ->
            BlockContentView(block = block, settings = settings)
            Spacer(modifier = Modifier.height(settings.paragraphSpacingDp.dp))
        }
    }
}

@Composable
fun BlockContentView(
    block: ReaderBlock,
    settings: ReadingSettings
) {
    val readingColors = LocalReadingColors.current

    when (block) {
        is ReaderBlock.Text -> {
            val targetFamily = settings.fontPreset.toReaderFontFamily()
            val (fontSize, fontWeight) = when (block.type) {
                TextType.Title -> (settings.fontSizeSp * 1.4f).sp to FontWeight((settings.fontWeight + 300).coerceAtMost(900))
                TextType.Heading -> (settings.fontSizeSp * 1.2f).sp to FontWeight((settings.fontWeight + 200).coerceAtMost(900))
                TextType.Paragraph -> settings.fontSizeSp.sp to FontWeight(settings.fontWeight)
                TextType.Quote -> (settings.fontSizeSp * 0.95f).sp to FontWeight(settings.fontWeight)
            }
            val effectiveAlign = if (settings.overrideBookLayout) {
                if (settings.textAlign == "left") TextAlign.Start else TextAlign.Justify
            } else {
                when (block.textAlign) {
                    com.dollchestra.aperire.domain.model.ReaderTextAlign.Start -> TextAlign.Start
                    com.dollchestra.aperire.domain.model.ReaderTextAlign.Center -> TextAlign.Center
                    com.dollchestra.aperire.domain.model.ReaderTextAlign.End -> TextAlign.End
                    com.dollchestra.aperire.domain.model.ReaderTextAlign.Justify -> TextAlign.Justify
                }
            }
            val textIndent = if (block.type == TextType.Paragraph && settings.indentChars > 0f) {
                TextIndent(firstLine = (fontSize.value * settings.indentChars).sp)
            } else {
                TextIndent.None
            }

            Text(
                text = block.content,
                fontSize = fontSize,
                fontFamily = targetFamily,
                fontWeight = fontWeight,
                textAlign = effectiveAlign,
                letterSpacing = settings.letterSpacingSp.sp,
                modifier = Modifier.fillMaxWidth(),
                lineHeight = (fontSize.value * settings.lineHeightMultiplier).sp,
                style = androidx.compose.ui.text.TextStyle(
                    textIndent = textIndent
                ),
                color = readingColors.onBackground
            )
        }

        is ReaderBlock.Image -> {
            if (block.altText != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentHeight()
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = block.altText,
                        color = readingColors.onSurface.copy(alpha = 0.6f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        is ReaderBlock.Divider -> {
            HorizontalDivider(
                color = readingColors.onBackground.copy(alpha = 0.2f),
                thickness = 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            )
        }
    }
}
