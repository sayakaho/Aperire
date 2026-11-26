package com.dollchestra.aperire.ui.reader.engine

import android.annotation.SuppressLint
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.viewinterop.AndroidView
import com.dollchestra.aperire.data.storage.ReaderResourceStorage
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.reader.READER_VIRTUAL_ORIGIN
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import com.dollchestra.aperire.ui.reader.LocalReadingColors
import com.dollchestra.aperire.ui.reader.ReaderAutoTurnEffect
import com.dollchestra.aperire.ui.reader.ReaderNavigationPhase
import com.dollchestra.aperire.ui.reader.ReaderVolumeKeyEffect

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ReaderWebCanvas(
    state: ReaderCanvasState,
    dampedPullController: DampedPullController,
    onEngineReady: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val book = state.uiState.book ?: return
    val targetIndex = (state.uiState.navigationPhase as? ReaderNavigationPhase.Seeking)?.targetChapterIndex
        ?: state.uiState.currentChapterIndex
    val chapter = state.uiState.chapters.getOrNull(targetIndex)
        ?: state.uiState.chapters.getOrNull(state.uiState.currentChapterIndex)
        ?: return
    val chapters = state.uiState.chapters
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
    val haptic = LocalHapticFeedback.current
    val readingColors = LocalReadingColors.current

    val bgHex = remember(readingColors.background) {
        String.format("#%06X", 0xFFFFFF and readingColors.background.toArgb())
    }
    val fgHex = remember(readingColors.onBackground) {
        String.format("#%06X", 0xFFFFFF and readingColors.onBackground.toArgb())
    }

    val bookVirtualBase = remember(book.bookUuid) {
        BookAssetProvider.getVirtualDomain(book.bookUuid)
    }

    val latestState by rememberUpdatedState(state)

    var webViewRecreateEpoch by remember { mutableIntStateOf(0) }
    var renderProcessCrashed by remember(webViewRecreateEpoch) { mutableStateOf(false) }

    val resolvedLayout = remember(book.primaryWritingMode, book.pageProgressionDirection, settings.writingMode) {
        book.resolveWritingLayout(settings.writingMode)
    }
    val latestResolvedLayout by rememberUpdatedState(resolvedLayout)

    val controller = remember(book.id) {
        WebEngineController().apply {
            seedSettingsSnapshot(
                settings = settings,
                bgHex = bgHex,
                fgHex = fgHex,
                isDark = readingColors.isDark,
                resolvedLayout = resolvedLayout,
                virtualOrigin = READER_VIRTUAL_ORIGIN
            )
        }
    }

    LaunchedEffect(controller) {
        state.onBindController?.invoke(controller)
    }

    controller.bindHost(
        object : WebHostBridge {
            override val state: ReaderCanvasState get() = state
            override val bgHex: String get() = bgHex
            override val fgHex: String get() = fgHex
            override val isDark: Boolean get() = readingColors.isDark
            override val virtualOrigin: String get() = READER_VIRTUAL_ORIGIN

            override fun resolveCustomCss(): String =
                ReaderResourceStorage.readCustomCss(context)

            override fun onHaptic(type: String) {
                if (type == "turn") {
                    if (state.settings.hapticFeedback) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                } else {
                    if (state.settings.boundaryHapticFeedback) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                }
            }
        }
    )

    val assetProvider = remember(book.id, book.fileUri) {
        BookAssetProvider(
            context = context,
            book = book,
            chaptersProvider = { latestState.uiState.chapters },
            chineseConversionProvider = { latestState.settings.chineseConversion }
        )
    }

    DisposableEffect(assetProvider) {
        onDispose {
            assetProvider.close()
        }
    }

    val isScrollMode = settings.pageMode == PageMode.Scroll

    LaunchedEffect(
        controller,
        settings,
        resolvedLayout,
        bgHex,
        fgHex,
        readingColors.isDark
    ) {
        controller.dispatchSettings(
            settings = settings,
            bgHex = bgHex,
            fgHex = fgHex,
            isDark = readingColors.isDark,
            resolvedLayout = resolvedLayout,
            virtualOrigin = READER_VIRTUAL_ORIGIN
        )
    }

    var lastDispatchedSeekId by remember(controller) { mutableLongStateOf(0L) }
    val enginePhase by controller.phase.collectAsState()
    val latestOnEngineReady by rememberUpdatedState(onEngineReady)
    LaunchedEffect(enginePhase) {
        if (enginePhase is WebEnginePhase.Ready) {
            latestOnEngineReady()
        }
    }

    LaunchedEffect(webViewRecreateEpoch, controller) {
        val currentPhase = controller.currentPhase
        val alreadyOpenedBook = currentPhase is WebEnginePhase.Ready && currentPhase.activeBookUuid == book.bookUuid
        if (!alreadyOpenedBook) {
            val isExplicitSeek = seekRequestId > 0L
            val isWarmupOnCover = isCover && !isExplicitSeek
            val (latestOffset, latestProgress) = if (isWarmupOnCover) {
                0 to 0f
            } else {
                state.onResolveCurrentProgress?.invoke()
                    ?: (state.uiState.currentCharOffset to state.uiState.currentChapterProgress)
            }
            val targetProgress = if (isExplicitSeek) initialChapterProgress else latestProgress
            val targetOffset = if (isExplicitSeek) initialCharOffset else latestOffset
            val seekingPhase = navigationPhase as? ReaderNavigationPhase.Seeking
            if (seekingPhase?.isResync == true) {
                controller.recoverFromFailure(seekingPhase.confirmedChapterIndex)
            }
            if (isExplicitSeek) {
                lastDispatchedSeekId = seekRequestId
            }
            controller.onChapterChanged(
                bookUuid = book.bookUuid,
                chapter = warmupChapter,
                chapters = chapters,
                seekRequestId = seekRequestId,
                initialProgress = targetProgress,
                initialCharOffset = targetOffset,
                targetImagePath = if (isWarmupOnCover) null else targetImagePath
            )
        }
    }

    val searchHighlightQuery = state.searchState.query.trim()
    val activeSearchMatch = state.searchState.activeMatch
    LaunchedEffect(controller, searchHighlightQuery, activeSearchMatch) {
        controller.setSearchHighlights(
            query = searchHighlightQuery,
            activeChapterIndex = activeSearchMatch?.chapterIndex ?: -1,
            activeBlockIndex = activeSearchMatch?.blockIndex ?: -1,
            activeOccurrenceInBlock = activeSearchMatch?.occurrenceIndexInBlock ?: 0,
            activeOccurrenceInChapter = activeSearchMatch?.occurrenceIndexInChapter ?: -1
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
                autoScroll = ttsAutoFollow
            )
        } else {
            controller.setTtsHighlight(
                chapterIndex = -1,
                blockIndex = -1,
                startOffset = 0,
                endOffset = 0,
                autoScroll = false
            )
        }
    }

    LaunchedEffect(seekRequestId) {
        if (seekRequestId > 0L && seekRequestId != lastDispatchedSeekId) {
            lastDispatchedSeekId = seekRequestId
            val seekingPhase = navigationPhase as? ReaderNavigationPhase.Seeking
            if (seekingPhase?.isResync == true) {
                controller.recoverFromFailure(seekingPhase.confirmedChapterIndex)
            }
            controller.performSeek(
                bookUuid = book.bookUuid,
                chapter = chapter,
                chapters = chapters,
                seekRequestId = seekRequestId,
                initialProgress = initialChapterProgress,
                initialCharOffset = initialCharOffset,
                targetImagePath = targetImagePath
            )
        }
    }

    LaunchedEffect(assetProvider, warmupChapter.index) {
        assetProvider.preloadWindowAsync(
            scope = this,
            centerChapterIndex = warmupChapter.index
        )
    }

    LaunchedEffect(assetProvider) {
        assetProvider.harvestBookMetadataAsync(
            scope = this,
            initialCenterChapterIndex = warmupChapter.index,
            onHarvestComplete = { illustrations, totalWords ->
                latestState.onChaptersHarvested?.invoke(illustrations, totalWords)
            }
        )
    }

    ReaderVolumeKeyEffect(
        enabled = settings.volumeKeyTurn && !showControls && !isCover,
        reverse = settings.reverseVolumeKeys,
        onTurnPage = controller::turnPage
    )

    ReaderAutoTurnEffect(
        enabled = settings.autoTurnEnabled,
        intervalSeconds = settings.autoTurnIntervalSeconds,
        paused = showControls || isCover || state.isTtsPlaying || enginePhase !is WebEnginePhase.Ready || controller.isSelectionActive,
        onTurnPage = {
            controller.turnPage(forward = true)
        }
    )

    var acquiredWebViewRef by remember(webViewRecreateEpoch, controller) {
        mutableStateOf<AcquiredReaderWebView?>(null)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coordinates ->
                state.onCanvasBoundsChanged?.invoke(coordinates.boundsInRoot())
            }
    ) {
        key(webViewRecreateEpoch, controller) {
            AndroidView(
                factory = { ctx ->
                    val acquired = ReaderEngineWarmup.acquireWebView(ctx, controller.bridgeHandler)
                    acquiredWebViewRef = acquired
                    acquired.webView.apply {
                        onOverscrollPullDelta = { rawDeltaPx, dir, thresholdPx ->
                            val step = dampedPullController.onPullDelta(
                                rawDeltaPx = rawDeltaPx,
                                pullDirection = dir,
                                thresholdPx = thresholdPx,
                                onBoundaryHaptic = {
                                    if (latestState.settings.boundaryHapticFeedback) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                }
                            )
                            if (!step.isActive) {
                                this.notifyOverscrollExited()
                            }
                            step.deltaDampedOffsetPx
                        }
                        onOverscrollRelease = {
                            dampedPullController.onRelease(
                                isRtl = latestResolvedLayout.isRtl,
                                onTurnHaptic = {
                                    if (latestState.settings.hapticFeedback) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                },
                                onPrevChapter = latestState.onPrevChapter,
                                onNextChapter = latestState.onNextChapter
                            )
                        }
                        onOverscrollReset = {
                            dampedPullController.reset()
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                Log.d("ReaderConsole", "${consoleMessage?.message()} -- line ${consoleMessage?.lineNumber()} [${consoleMessage?.sourceId()}]")
                                return true
                            }
                        }

                        webViewClient = BookWebViewClient(
                            bookVirtualBase = bookVirtualBase,
                            chaptersProvider = { latestState.uiState.chapters },
                            assetProvider = assetProvider,
                            onSelectChapter = { index ->
                                latestState.onSelectChapter?.invoke(index)
                            },
                            onPageFinished = { view, url ->
                                if (url != null && url.startsWith(READER_VIRTUAL_ORIGIN, ignoreCase = true)) {
                                    (view as? ReaderWebView)?.syncTouchSlopToWeb()
                                }
                                controller.onPageFinished(url, READER_VIRTUAL_ORIGIN)
                            },
                            onMainFrameError = { url ->
                                controller.onMainFrameError(url)
                            },
                            onRenderProcessCrashed = {
                                renderProcessCrashed = true
                                controller.bridgeHandler.deactivate()
                                controller.recoverFromFailure(forceReload = true)
                                webViewRecreateEpoch++
                            }
                        )

                        controller.attachWebView(
                            view = this,
                            isPageFinished = acquired.isPageFinished,
                            isInitReady = acquired.isInitReady,
                            isShellLoading = acquired.isShellLoading,
                            warmedStyleSnapshot = acquired.warmedStyleSnapshot,
                            prewarmedBookUuid = acquired.prewarmedBookUuid,
                            prewarmedChapterCount = acquired.prewarmedChapterCount
                        )
                        acquired.onClientAttached?.invoke()
                        if (acquired.isPageFinished && acquired.isInitReady) {
                            syncTouchSlopToWeb()
                        }
                    }
                },
                update = { webView ->
                    webView.isScrollMode = isScrollMode
                    webView.isVerticalWriting = resolvedLayout.isVertical
                    webView.isRtlProgression = resolvedLayout.isRtl
                    webView.pullThresholdDp = settings.dampedPullSensitivity.thresholdDp
                    webView.canPullPrev = warmupChapter.index > 0
                    webView.canPullNext = chapters.isEmpty() || warmupChapter.index < chapters.size - 1
                },
                onRelease = { webView ->
                    val shellReadyNow = controller.isReady
                    val appliedStyleSnapshot = controller.exportAppliedStyleSnapshot()
                    val (activeBookUuid, activeChapterCount) = controller.exportConfiguredBookInfo()
                    controller.bridgeHandler.deactivate()
                    controller.detachWebView()
                    val acquired = acquiredWebViewRef
                    acquiredWebViewRef = null
                    if (acquired != null && acquired.webView === webView) {
                        ReaderEngineWarmup.releaseWebView(
                            acquired = acquired,
                            crashed = renderProcessCrashed,
                            shellReadyNow = shellReadyNow,
                            appliedStyleSnapshot = appliedStyleSnapshot,
                            activeBookUuid = activeBookUuid,
                            activeChapterCount = activeChapterCount
                        )
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
