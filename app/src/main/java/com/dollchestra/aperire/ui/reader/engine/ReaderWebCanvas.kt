package com.dollchestra.aperire.ui.reader.engine

import android.annotation.SuppressLint
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import com.dollchestra.aperire.data.diagnostics.AppLog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.dollchestra.aperire.LocalStartupSplashCleared
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.storage.ReaderResourceStorage
import com.dollchestra.aperire.domain.reader.ChapterTurnMode
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.reader.READER_VIRTUAL_ORIGIN
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.reader.LocalReadingColors
import com.dollchestra.aperire.ui.reader.ReaderAutoTurnEffect
import com.dollchestra.aperire.ui.reader.ReaderNavigationPhase
import com.dollchestra.aperire.ui.reader.ReaderVolumeKeyEffect
import kotlinx.coroutines.delay

private const val CHROME_EXIT_SNAPSHOT_SETTLE_MS = 380L

private class AcquiredWebViewHolder(var value: AcquiredReaderWebView? = null)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ReaderWebCanvas(
    state: ReaderCanvasState,
    dampedPullController: DampedPullController,
    modifier: Modifier = Modifier,
    isCoverOverlayActive: Boolean = state.uiState.isCurrentChapterCover,
    onEngineReady: () -> Unit = {},
) {
    val book = state.uiState.book ?: return
    val chapters = state.uiState.chapters
    val targetIndex = (state.uiState.navigationPhase as? ReaderNavigationPhase.Seeking)?.targetChapterIndex
        ?: state.uiState.currentChapterIndex
    val chapter = chapters.getOrNull(targetIndex)
        ?: chapters.getOrNull(state.uiState.currentChapterIndex)
        ?: return
    val settings = state.settings
    val initialCharOffset = state.uiState.initialCharOffset
    val initialChapterProgress = state.uiState.initialChapterProgress
    val targetImagePath = state.uiState.targetImagePath
    val navigationPhase = state.uiState.navigationPhase
    val seekRequestId = state.uiState.seekRequestId
    val showControls = state.showControls
    val isCover = state.uiState.isCurrentChapterCover
    val warmupChapter = if (isCover && seekRequestId == 0L) {
        chapters.getOrNull(ReaderSeekMath.resolveMinChapterIndex(chapters)) ?: chapter
    } else {
        chapter
    }
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val haptics = AperireHaptics.current
    val readingColors = LocalReadingColors.current
    val coroutineScope = rememberCoroutineScope()

    val bgHex = remember(readingColors.background) { readingColors.background.toRgbHex() }
    val fgHex = remember(readingColors.onBackground) { readingColors.onBackground.toRgbHex() }
    val bookVirtualBase = remember(book.bookUuid) { BookAssetProvider.getVirtualDomain(book.bookUuid) }

    val latestStateRef = rememberUpdatedState(state)
    val latestContextRef = rememberUpdatedState(context)
    val latestHapticsRef = rememberUpdatedState(haptics)
    val latestDensityRef = rememberUpdatedState(density)

    // 控制栏与 In-Window 设置/导航 Sheet 具备 200~320ms 退场动画，退场净空前禁止 GPU PixelCopy 截屏。
    var isChromeExitSettled by remember { mutableStateOf(!showControls) }
    LaunchedEffect(showControls) {
        if (showControls) {
            isChromeExitSettled = false
        } else {
            delay(CHROME_EXIT_SNAPSHOT_SETTLE_MS)
            isChromeExitSettled = true
        }
    }
    val isStartupSplashCleared = LocalStartupSplashCleared.current
    var isSplashSurfaceSettled by remember { mutableStateOf(isStartupSplashCleared) }
    LaunchedEffect(isStartupSplashCleared) {
        if (!isStartupSplashCleared) {
            isSplashSurfaceSettled = false
        } else if (!isSplashSurfaceSettled) {
            // splashScreenViewProvider.remove() 在当帧主线程执行，需等待 2 帧 VSync 确保 Window Surface 提交无开屏层画面。
            withFrameNanos { }
            withFrameNanos { }
            isSplashSurfaceSettled = true
        }
    }
    val isPullOverlayActive = dampedPullController.isVisible || dampedPullController.isOverlayRendered
    val isWindowClearForSnapshot = isSplashSurfaceSettled &&
        isChromeExitSettled &&
        !showControls &&
        !isCoverOverlayActive &&
        !isPullOverlayActive
    val latestWindowClearRef = rememberUpdatedState(isWindowClearForSnapshot)

    var webViewRecreateEpoch by remember { mutableIntStateOf(0) }
    var renderProcessCrashed by remember(webViewRecreateEpoch) { mutableStateOf(false) }

    val resolvedLayout = remember(book.primaryWritingMode, book.pageProgressionDirection, settings.writingMode) {
        book.resolveWritingLayout(settings.writingMode)
    }
    val latestResolvedLayout by rememberUpdatedState(resolvedLayout)

    val sessionKey = book.bookUuid.ifBlank { book.id.toString() }
    val activeWebViewHolder = remember(sessionKey) { AcquiredWebViewHolder() }
    lateinit var pageTurnController: NativePageTurnController

    val controller = remember(sessionKey) {
        WebEngineController().apply {
            seedSettingsSnapshot(
                settings = settings,
                bgHex = bgHex,
                fgHex = fgHex,
                isDark = readingColors.isDark,
                resolvedLayout = resolvedLayout,
                virtualOrigin = READER_VIRTUAL_ORIGIN,
            )
            bindHost(
                object : WebHostBridge {
                    override val state: ReaderCanvasState get() = latestStateRef.value
                    override val virtualOrigin: String get() = READER_VIRTUAL_ORIGIN
                    override fun resolveCustomCss(): String =
                        ReaderResourceStorage.readCustomCss(latestContextRef.value)

                    override fun onHaptic(type: String) {
                        val currentSettings = latestStateRef.value.settings
                        if (type == "turn") {
                            if (currentSettings.hapticFeedback) {
                                latestHapticsRef.value.tick()
                            }
                        } else if (currentSettings.boundaryHapticFeedback) {
                            latestHapticsRef.value.longPress()
                        }
                    }

                    override fun onPageTurnRequest(forward: Boolean, tapFractionX: Float, tapFractionY: Float) {
                        pageTurnController.requestProgrammaticTurn(
                            forward = forward,
                            tapFractionY = tapFractionY,
                        )
                    }

                    override fun onPageVisualSettled(chapterIndex: Int, currentPage: Int, totalPages: Int) {
                        pageTurnController.onPageVisualSettled(chapterIndex, currentPage, totalPages)
                    }
                }
            )
        }
    }

    val latestEnginePhaseRef = rememberUpdatedState(controller.phase.collectAsState().value)
    val latestSelectionActiveRef = rememberUpdatedState(controller.selectionActive.collectAsState().value)
    val latestPaintedBookUuidRef = rememberUpdatedState(controller.paintedBookUuid.collectAsState().value)

    pageTurnController = remember(sessionKey, controller) {
        NativePageTurnController(
            scope = coroutineScope,
            host = object : NativePageTurnHost {
                override val currentAnimation get() = latestStateRef.value.settings.pageTurnAnimation
                override val isPagedMode get() = latestStateRef.value.settings.pageMode == PageMode.Paged
                override val isRtlProgression get() = latestResolvedLayout.isRtl
                override val isCaptureAllowed: Boolean
                    get() {
                        val s = latestStateRef.value
                        return latestWindowClearRef.value &&
                            !latestSelectionActiveRef.value &&
                            latestEnginePhaseRef.value is WebEnginePhase.Ready &&
                            latestPaintedBookUuidRef.value == s.uiState.book?.bookUuid
                    }
                override val isAtFirstPageInChapter: Boolean
                    get() = activeWebViewHolder.value?.webView?.isAtFirstPageInChapter ?: true
                override val isAtLastPageInChapter: Boolean
                    get() = activeWebViewHolder.value?.webView?.isAtLastPageInChapter ?: true
                override val density: Float get() = latestDensityRef.value
                override val webView: ReaderWebView? get() = activeWebViewHolder.value?.webView

                override fun turnWebPage(forward: Boolean, instant: Boolean, silent: Boolean) {
                    controller.turnPage(forward = forward, instant = instant, silent = silent)
                }

                override fun performTurnHaptic() {
                    if (latestStateRef.value.settings.hapticFeedback) {
                        latestHapticsRef.value.tick()
                    }
                }
            }
        )
    }

    DisposableEffect(pageTurnController) {
        onDispose { pageTurnController.dispose() }
    }

    LaunchedEffect(controller) {
        latestStateRef.value.onBindController?.invoke(controller)
    }

    val onlineChapterLoader = remember(context) {
        AppDataRegistry.onlineChapterAssetLoader(context)
    }
    val assetProvider = remember(sessionKey, book.fileUri) {
        BookAssetProvider(
            context = context,
            book = book,
            chaptersProvider = { latestStateRef.value.uiState.chapters },
            chineseConversionProvider = { latestStateRef.value.settings.chineseConversion },
            onlineChapterLoader = onlineChapterLoader,
            isEphemeralOnline = state.uiState.isEphemeralOnline,
        )
    }
    LaunchedEffect(assetProvider, book.id, state.uiState.isEphemeralOnline) {
        if (!state.uiState.isEphemeralOnline && book.id > 0L) {
            assetProvider.promoteToPersistedBook(book.id)
        }
    }
    DisposableEffect(assetProvider) {
        onDispose { assetProvider.close() }
    }

    LaunchedEffect(controller, settings, resolvedLayout, bgHex, fgHex, readingColors.isDark) {
        controller.dispatchSettings(
            settings = settings,
            bgHex = bgHex,
            fgHex = fgHex,
            isDark = readingColors.isDark,
            resolvedLayout = resolvedLayout,
            virtualOrigin = READER_VIRTUAL_ORIGIN,
        )
    }

    var lastDispatchedSeekId by remember(controller) { mutableLongStateOf(0L) }
    val enginePhase by controller.phase.collectAsState()
    val paintedBookUuid by controller.paintedBookUuid.collectAsState()
    val isSelectionActive by controller.selectionActive.collectAsState()
    val isBookPainted = paintedBookUuid == book.bookUuid
    val latestOnEngineReady by rememberUpdatedState(onEngineReady)
    LaunchedEffect(isBookPainted) {
        if (isBookPainted) latestOnEngineReady()
    }

    val dispatchInitialChapter: () -> Unit = {
        val currentState = latestStateRef.value
        val currentBook = currentState.uiState.book
        val currentChapters = currentState.uiState.chapters
        if (currentBook != null && currentChapters.isNotEmpty()) {
            val currentSeekId = currentState.uiState.seekRequestId
            val currentIsCover = currentState.uiState.isCurrentChapterCover
            val isExplicitSeek = currentSeekId > 0L
            val isWarmupOnCover = currentIsCover && !isExplicitSeek
            val activeIdx = (currentState.uiState.navigationPhase as? ReaderNavigationPhase.Seeking)?.targetChapterIndex
                ?: currentState.uiState.currentChapterIndex
            val resolvedChapter = if (isWarmupOnCover) {
                currentChapters.getOrNull(ReaderSeekMath.resolveMinChapterIndex(currentChapters))
                    ?: currentChapters.getOrNull(activeIdx)
            } else {
                currentChapters.getOrNull(activeIdx) ?: currentChapters.getOrNull(currentState.uiState.currentChapterIndex)
            }
            if (resolvedChapter != null) {
                val (latestOffset, latestProgress) = if (isWarmupOnCover) {
                    0 to 0f
                } else {
                    currentState.onResolveCurrentProgress?.invoke()
                        ?: (currentState.uiState.currentCharOffset to currentState.uiState.currentChapterProgress)
                }
                val seekingPhase = currentState.uiState.navigationPhase as? ReaderNavigationPhase.Seeking
                if (seekingPhase?.isResync == true) {
                    controller.recoverFromFailure(seekingPhase.confirmedChapterIndex)
                }
                if (isExplicitSeek) lastDispatchedSeekId = currentSeekId
                val conservativePreload = !currentBook.hasLocalSource && currentBook.isOnlineStreamable
                controller.onChapterChanged(
                    bookUuid = currentBook.bookUuid,
                    chapter = resolvedChapter,
                    chapters = currentChapters,
                    seekRequestId = currentSeekId,
                    initialProgress = if (isExplicitSeek) currentState.uiState.initialChapterProgress else latestProgress,
                    initialCharOffset = if (isExplicitSeek) currentState.uiState.initialCharOffset else latestOffset,
                    targetImagePath = if (isWarmupOnCover) null else currentState.uiState.targetImagePath,
                    conservativePreload = conservativePreload,
                )
            }
        }
    }

    val canPullPrevBook = settings.pullToSwitchBook && state.prevBook != null
    val canPullNextBook = settings.pullToSwitchBook && state.nextBook != null
    LaunchedEffect(controller, canPullPrevBook, canPullNextBook) {
        controller.setBookBoundaries(
            canPullPrevBook = canPullPrevBook,
            canPullNextBook = canPullNextBook,
        )
    }

    val searchHighlightQuery = state.searchState.query.trim()
    val activeSearchMatch = state.searchState.activeMatch
    LaunchedEffect(controller, searchHighlightQuery, activeSearchMatch) {
        controller.setSearchHighlights(
            query = searchHighlightQuery,
            activeChapterIndex = activeSearchMatch?.chapterIndex ?: -1,
            activeBlockIndex = activeSearchMatch?.blockIndex ?: -1,
            activeOccurrenceInBlock = activeSearchMatch?.occurrenceIndexInBlock ?: 0,
            activeOccurrenceInChapter = activeSearchMatch?.occurrenceIndexInChapter ?: -1,
        )
    }

    val ttsHighlight = state.ttsHighlight
    val ttsAutoFollow = state.ttsAutoFollow
    LaunchedEffect(controller, ttsHighlight, ttsAutoFollow) {
        if (ttsHighlight != null) {
            controller.setTtsHighlight(
                chapterIndex = ttsHighlight.chapterIndex,
                blockIndex = ttsHighlight.blockIndex,
                startOffset = ttsHighlight.startOffset,
                endOffset = ttsHighlight.endOffset,
                autoScroll = ttsAutoFollow,
            )
        } else {
            controller.setTtsHighlight(-1, -1, 0, 0, false)
        }
    }

    val visualStyleSignature = remember(
        bgHex,
        fgHex,
        readingColors.isDark,
        resolvedLayout,
        settings.fontSizeSp,
        settings.lineHeightMultiplier,
        settings.paragraphSpacingDp,
        settings.fontPreset,
        settings.fallbackFontPresets,
        settings.fontWeight,
        settings.letterSpacingSp,
        settings.wordSpacingSp,
        settings.overrideBookFont,
        settings.overrideBookLayout,
        settings.pagedColumnMode,
        settings.pagedColumnTurnStep,
        settings.pagePaddingTopDp,
        settings.pagePaddingBottomDp,
        settings.pagePaddingLeftDp,
        settings.pagePaddingRightDp,
        settings.verticalPagePaddingTopDp,
        settings.verticalPagePaddingBottomDp,
        settings.verticalPagePaddingLeftDp,
        settings.verticalPagePaddingRightDp,
        settings.customCssTimestamp,
        settings.chineseConversion,
        state.searchState.query,
        state.searchState.activeMatch,
        state.ttsHighlight,
    ) {
        var hash = bgHex.hashCode()
        hash = 31 * hash + fgHex.hashCode()
        hash = 31 * hash + readingColors.isDark.hashCode()
        hash = 31 * hash + resolvedLayout.hashCode()
        hash = 31 * hash + settings.fontSizeSp.hashCode()
        hash = 31 * hash + settings.lineHeightMultiplier.hashCode()
        hash = 31 * hash + settings.paragraphSpacingDp.hashCode()
        hash = 31 * hash + settings.fontPreset.hashCode()
        hash = 31 * hash + settings.fallbackFontPresets.hashCode()
        hash = 31 * hash + settings.fontWeight
        hash = 31 * hash + settings.letterSpacingSp.hashCode()
        hash = 31 * hash + settings.wordSpacingSp.hashCode()
        hash = 31 * hash + settings.overrideBookFont.hashCode()
        hash = 31 * hash + settings.overrideBookLayout.hashCode()
        hash = 31 * hash + settings.pagedColumnMode.hashCode()
        hash = 31 * hash + settings.pagedColumnTurnStep.hashCode()
        hash = 31 * hash + settings.pagePaddingTopDp.hashCode()
        hash = 31 * hash + settings.pagePaddingBottomDp.hashCode()
        hash = 31 * hash + settings.pagePaddingLeftDp.hashCode()
        hash = 31 * hash + settings.pagePaddingRightDp.hashCode()
        hash = 31 * hash + settings.verticalPagePaddingTopDp.hashCode()
        hash = 31 * hash + settings.verticalPagePaddingBottomDp.hashCode()
        hash = 31 * hash + settings.verticalPagePaddingLeftDp.hashCode()
        hash = 31 * hash + settings.verticalPagePaddingRightDp.hashCode()
        hash = 31 * hash + settings.customCssTimestamp.hashCode()
        hash = 31 * hash + settings.chineseConversion.hashCode()
        hash = 31 * hash + state.searchState.query.hashCode()
        hash = 31 * hash + (state.searchState.activeMatch?.hashCode() ?: 0)
        hash = 31 * hash + (state.ttsHighlight?.hashCode() ?: 0)
        hash
    }

    LaunchedEffect(pageTurnController, visualStyleSignature) {
        pageTurnController.updateStyleSignature(visualStyleSignature)
    }

    val isNativePagedActive = settings.pageMode == PageMode.Paged && settings.pageTurnAnimation.usesNativeSnapshot
    val isCaptureObstructed = !isWindowClearForSnapshot || isSelectionActive
    LaunchedEffect(pageTurnController, isNativePagedActive, isCaptureObstructed, isBookPainted) {
        if (!isNativePagedActive || isCaptureObstructed) {
            pageTurnController.cancelAndClear()
        }
        pageTurnController.onChromeOrCoverChanged(isNativePagedActive && !isCaptureObstructed && isBookPainted)
    }

    LaunchedEffect(seekRequestId) {
        if (seekRequestId > 0L && seekRequestId != lastDispatchedSeekId) {
            pageTurnController.cancelAndClear()
            lastDispatchedSeekId = seekRequestId
            val seekingPhase = navigationPhase as? ReaderNavigationPhase.Seeking
            if (seekingPhase?.isResync == true) {
                controller.recoverFromFailure(seekingPhase.confirmedChapterIndex)
            }
            val conservativePreload = !book.hasLocalSource && book.isOnlineStreamable
            controller.performSeek(
                bookUuid = book.bookUuid,
                chapter = chapter,
                chapters = chapters,
                seekRequestId = seekRequestId,
                initialProgress = initialChapterProgress,
                initialCharOffset = initialCharOffset,
                targetImagePath = targetImagePath,
                conservativePreload = conservativePreload,
            )
        }
    }

    LaunchedEffect(assetProvider, warmupChapter.index, isBookPainted) {
        if (isBookPainted) {
            assetProvider.preloadWindowAsync(scope = this, centerChapterIndex = warmupChapter.index)
        }
    }

    LaunchedEffect(assetProvider) {
        assetProvider.harvestBookIllustrationsAsync(
            scope = this,
            initialCenterChapterIndex = warmupChapter.index,
            onHarvestComplete = { latestStateRef.value.onChaptersHarvested?.invoke(it) },
        )
    }

    ReaderVolumeKeyEffect(
        enabled = settings.volumeKeyTurn && !showControls && !isCover,
        reverse = settings.reverseVolumeKeys,
        onTurnPage = { forward -> pageTurnController.requestProgrammaticTurn(forward = forward) },
    )

    ReaderAutoTurnEffect(
        enabled = settings.autoTurnEnabled,
        intervalSeconds = settings.autoTurnIntervalSeconds,
        paused = showControls || isCover || state.isTtsPlaying || enginePhase !is WebEnginePhase.Ready || isSelectionActive,
        onTurnPage = { pageTurnController.requestProgrammaticTurn(forward = true) },
    )

    val acquiredWebViewHolder = remember(webViewRecreateEpoch, controller) { AcquiredWebViewHolder() }
    var acquiredFromPool by remember(webViewRecreateEpoch, controller) { mutableStateOf(false) }
    val developerSettings by remember(context) {
        AppDataRegistry.developerSettingsStore(context).settingsState
    }.collectAsState()
    val isScrollMode = settings.pageMode == PageMode.Scroll

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coordinates ->
                latestStateRef.value.onCanvasBoundsChanged?.invoke(coordinates.boundsInRoot())
            }
    ) {
        key(webViewRecreateEpoch, controller) {
            AndroidView(
                factory = { ctx ->
                    val acquired = ReaderEngineWarmup.acquireWebView(ctx, controller.bridgeHandler)
                    acquiredWebViewHolder.value = acquired
                    activeWebViewHolder.value = acquired
                    acquiredFromPool = acquired.acquiredFromPool
                    acquired.webView.apply {
                        onNativePageTurnDown = pageTurnController::onTouchDown
                        onNativePageTurnDragStart = pageTurnController::beginDrag
                        onNativePageTurnDragMove = pageTurnController::updateDrag
                        onNativePageTurnDragEnd = pageTurnController::endDrag
                        onOverscrollPullDelta = { rawDeltaPx, dir, thresholdPx ->
                            val currentState = latestStateRef.value
                            val isNext = dir.isNextChapter(latestResolvedLayout.isRtl)
                            val currentChapterIndex = currentState.uiState.currentChapterIndex
                            val totalChapters = currentState.uiState.chapters.size
                            val pullBookEnabled = currentState.settings.pullToSwitchBook
                            val isAtLastChapter = totalChapters > 0 && currentChapterIndex >= totalChapters - 1
                            val bookTarget = when {
                                !isNext && currentChapterIndex == 0 && pullBookEnabled -> currentState.prevBook?.let {
                                    DampedPullBookTarget(
                                        bookId = it.id,
                                        title = it.title,
                                        coverPath = it.coverPath,
                                        isNext = false,
                                    )
                                }
                                isNext && isAtLastChapter && pullBookEnabled -> currentState.nextBook?.let {
                                    DampedPullBookTarget(
                                        bookId = it.id,
                                        title = it.title,
                                        coverPath = it.coverPath,
                                        isNext = true,
                                    )
                                }
                                else -> null
                            }
                            val effectiveThresholdPx = if (bookTarget != null) {
                                thresholdPx * BOOK_SWITCH_PULL_THRESHOLD_MULTIPLIER
                            } else {
                                thresholdPx
                            }
                            val step = dampedPullController.onPullDelta(
                                rawDeltaPx = rawDeltaPx,
                                pullDirection = dir,
                                thresholdPx = effectiveThresholdPx,
                                onBoundaryHaptic = {
                                    if (currentState.settings.boundaryHapticFeedback) {
                                        latestHapticsRef.value.threshold()
                                    }
                                },
                                bookTarget = bookTarget,
                            )
                            if (!step.isActive) notifyOverscrollExited()
                            step.deltaDampedOffsetPx
                        }
                        onOverscrollRelease = {
                            dampedPullController.onRelease(
                                isRtl = latestResolvedLayout.isRtl,
                                onTurnHaptic = {
                                    if (latestStateRef.value.settings.hapticFeedback) {
                                        latestHapticsRef.value.tick()
                                    }
                                },
                                onPrevChapter = latestStateRef.value.onPrevChapter,
                                onNextChapter = latestStateRef.value.onNextChapter,
                                onPrevBook = latestStateRef.value.onPrevBook,
                                onNextBook = latestStateRef.value.onNextBook,
                            )
                        }
                        onOverscrollReset = { dampedPullController.reset() }

                        webChromeClient = object : WebChromeClient() {
                            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                val msg = consoleMessage?.message()
                                val line = consoleMessage?.lineNumber()
                                val src = consoleMessage?.sourceId()
                                val text = "$msg -- line $line [$src]"
                                when (consoleMessage?.messageLevel()) {
                                    ConsoleMessage.MessageLevel.ERROR -> AppLog.e("ReaderConsole", text)
                                    ConsoleMessage.MessageLevel.WARNING -> AppLog.w("ReaderConsole", text)
                                    else -> AppLog.d("ReaderConsole", text)
                                }
                                return true
                            }
                        }

                        webViewClient = BookWebViewClient(
                            bookVirtualBase = bookVirtualBase,
                            chaptersProvider = { latestStateRef.value.uiState.chapters },
                            assetProvider = assetProvider,
                            onSelectChapter = { latestStateRef.value.onSelectChapter?.invoke(it) },
                            onPageFinished = { view, url ->
                                if (url != null && url.startsWith(READER_VIRTUAL_ORIGIN, ignoreCase = true)) {
                                    (view as? ReaderWebView)?.syncTouchSlopToWeb()
                                }
                                controller.onPageFinished(url, READER_VIRTUAL_ORIGIN)
                            },
                            onMainFrameError = controller::onMainFrameError,
                            onRenderProcessCrashed = {
                                renderProcessCrashed = true
                                controller.bridgeHandler.deactivate()
                                controller.recoverFromFailure(forceReload = true)
                                webViewRecreateEpoch++
                            },
                        )

                        controller.attachWebView(
                            view = this,
                            isPageFinished = acquired.isPageFinished,
                            isInitReady = acquired.isInitReady,
                            isShellLoading = acquired.isShellLoading,
                            warmedStyleSnapshot = acquired.warmedStyleSnapshot,
                        )
                        if (acquired.isPageFinished && acquired.isInitReady) {
                            syncTouchSlopToWeb()
                        }
                        // 首帧同步直推首章指令，省去等下一帧 LaunchedEffect 的 1~2 帧延迟。
                        dispatchInitialChapter()
                    }
                },
                update = { webView ->
                    webView.isScrollMode = isScrollMode
                    webView.isVerticalWriting = resolvedLayout.isVertical
                    webView.isRtlProgression = resolvedLayout.isRtl
                    webView.useNativePageTurn = !isScrollMode && settings.pageTurnAnimation.usesNativeSnapshot
                    webView.pullThresholdDp = settings.dampedPullSensitivity.thresholdDp
                    val isDampedChapterPull = isScrollMode || settings.chapterTurnMode == ChapterTurnMode.DampedPull
                    val hasPrevChapter = warmupChapter.index > 0
                    val hasNextChapter = chapters.isEmpty() || warmupChapter.index < chapters.size - 1
                    webView.canPullPrev = (isDampedChapterPull && hasPrevChapter) || (!hasPrevChapter && canPullPrevBook)
                    webView.canPullNext = (isDampedChapterPull && hasNextChapter) || (!hasNextChapter && canPullNextBook)
                },
                onRelease = { webView ->
                    pageTurnController.cancelAndClear()
                    if (activeWebViewHolder.value?.webView === webView) {
                        activeWebViewHolder.value = null
                    }
                    val shellReadyNow = controller.isReady
                    val appliedStyleSnapshot = controller.exportAppliedStyleSnapshot()
                    controller.bridgeHandler.deactivate()
                    controller.detachWebView()
                    val acquired = acquiredWebViewHolder.value
                    acquiredWebViewHolder.value = null
                    if (acquired != null && acquired.webView === webView) {
                        ReaderEngineWarmup.releaseWebView(
                            acquired = acquired,
                            crashed = renderProcessCrashed,
                            shellReadyNow = shellReadyNow,
                            appliedStyleSnapshot = appliedStyleSnapshot,
                        )
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        NativePageTurnOverlay(
            transition = pageTurnController.activeTransition,
            paperColor = readingColors.background,
            isDark = readingColors.isDark,
            modifier = Modifier.fillMaxSize(),
        )

        // 就绪即刻撤幕零延迟直出，不再叠放 120ms 淡出幕布遮挡已绘制正文。
        if (!isBookPainted && !isCover) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(readingColors.background)
            )
        }

        if (developerSettings.readerDebugHudEnabled) {
            ReaderDebugHudOverlay(
                enginePhase = enginePhase,
                chapterIndex = state.uiState.currentChapterIndex,
                totalChapters = chapters.size,
                charOffset = state.uiState.currentCharOffset,
                chapterProgress = state.uiState.currentChapterProgress,
                pageMode = settings.pageMode,
                isVertical = resolvedLayout.isVertical,
                isRtl = resolvedLayout.isRtl,
                acquiredFromPool = acquiredFromPool,
                poolDisabled = developerSettings.disableWebViewPrewarm,
                expandedPreload = developerSettings.expandedChapterPreload,
                renderCrashCount = ReaderEngineWarmup.diagnosticSnapshot().renderProcessCrashCount,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun ReaderDebugHudOverlay(
    enginePhase: WebEnginePhase,
    chapterIndex: Int,
    totalChapters: Int,
    charOffset: Int,
    chapterProgress: Float,
    pageMode: PageMode,
    isVertical: Boolean,
    isRtl: Boolean,
    acquiredFromPool: Boolean,
    poolDisabled: Boolean,
    expandedPreload: Boolean,
    renderCrashCount: Int,
    modifier: Modifier = Modifier,
) {
    val phaseLabel = when (enginePhase) {
        is WebEnginePhase.Ready -> "READY"
        is WebEnginePhase.LoadingDocument -> "LOADING"
        is WebEnginePhase.AwaitingLoad -> "AWAIT"
        is WebEnginePhase.Detached -> "DETACHED"
    }
    val modeLabel = if (pageMode == PageMode.Scroll) "Scroll" else "Paged"
    val dirLabel = when {
        isVertical -> "V-RTL"
        isRtl -> "H-RTL"
        else -> "H-LTR"
    }
    val poolLabel = when {
        poolDisabled -> "off"
        acquiredFromPool -> "hit"
        else -> "cold"
    }
    val preloadLabel = if (expandedPreload) "wide" else "std"
    val percent = (chapterProgress * 100f).toInt().coerceIn(0, 100)
    val line1 = "$phaseLabel · ch ${chapterIndex + 1}/$totalChapters · char $charOffset ($percent%)"
    val line2 = buildString {
        append("$modeLabel $dirLabel · pool:$poolLabel · preload:$preloadLabel")
        if (renderCrashCount > 0) append(" · crash:$renderCrashCount")
    }

    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.78f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = line1,
            color = MaterialTheme.colorScheme.inverseOnSurface,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            lineHeight = 13.sp,
        )
        Text(
            text = line2,
            color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.88f),
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            lineHeight = 13.sp,
        )
    }
}
