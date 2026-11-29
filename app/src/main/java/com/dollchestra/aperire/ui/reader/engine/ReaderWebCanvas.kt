package com.dollchestra.aperire.ui.reader.engine

import android.annotation.SuppressLint
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.graphicsLayer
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

private class AcquiredWebViewHolder(var value: AcquiredReaderWebView? = null)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ReaderWebCanvas(
    state: ReaderCanvasState,
    dampedPullController: DampedPullController,
    modifier: Modifier = Modifier,
    onEngineReady: () -> Unit = {}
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

    val bgHex = remember(readingColors.background) { readingColors.background.toRgbHex() }
    val fgHex = remember(readingColors.onBackground) { readingColors.onBackground.toRgbHex() }

    val bookVirtualBase = remember(book.bookUuid) {
        BookAssetProvider.getVirtualDomain(book.bookUuid)
    }

    val latestStateRef = rememberUpdatedState(state)
    val latestContextRef = rememberUpdatedState(context)
    val latestHapticRef = rememberUpdatedState(haptic)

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
                                latestHapticRef.value.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        } else {
                            if (currentSettings.boundaryHapticFeedback) {
                                latestHapticRef.value.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        }
                    }
                }
            )
        }
    }

    LaunchedEffect(controller) {
        latestStateRef.value.onBindController?.invoke(controller)
    }

    val assetProvider = remember(book.id, book.fileUri) {
        BookAssetProvider(
            context = context,
            book = book,
            chaptersProvider = { latestStateRef.value.uiState.chapters },
            chineseConversionProvider = { latestStateRef.value.settings.chineseConversion }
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
    val paintedBookUuid by controller.paintedBookUuid.collectAsState()
    val isSelectionActive by controller.selectionActive.collectAsState()
    val isBookPainted = paintedBookUuid == book.bookUuid
    val latestOnEngineReady by rememberUpdatedState(onEngineReady)
    LaunchedEffect(isBookPainted) {
        if (isBookPainted) {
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

    LaunchedEffect(assetProvider, warmupChapter.index, isBookPainted) {
        if (isBookPainted) {
            assetProvider.preloadWindowAsync(
                scope = this,
                centerChapterIndex = warmupChapter.index
            )
        }
    }

    LaunchedEffect(assetProvider) {
        assetProvider.harvestBookMetadataAsync(
            scope = this,
            initialCenterChapterIndex = warmupChapter.index,
            onHarvestComplete = { illustrations, totalWords ->
                latestStateRef.value.onChaptersHarvested?.invoke(illustrations, totalWords)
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
        paused = showControls || isCover || state.isTtsPlaying || enginePhase !is WebEnginePhase.Ready || isSelectionActive,
        onTurnPage = {
            controller.turnPage(forward = true)
        }
    )

    val acquiredWebViewHolder = remember(webViewRecreateEpoch, controller) {
        AcquiredWebViewHolder()
    }
    val curtainAlpha by animateFloatAsState(
        targetValue = if (isBookPainted || isCover) 0f else 1f,
        animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing),
        label = "reader_web_curtain_alpha"
    )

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
                    acquired.webView.apply {
                        onOverscrollPullDelta = { rawDeltaPx, dir, thresholdPx ->
                            val step = dampedPullController.onPullDelta(
                                rawDeltaPx = rawDeltaPx,
                                pullDirection = dir,
                                thresholdPx = thresholdPx,
                                onBoundaryHaptic = {
                                    if (latestStateRef.value.settings.boundaryHapticFeedback) {
                                        latestHapticRef.value.performHapticFeedback(HapticFeedbackType.LongPress)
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
                                    if (latestStateRef.value.settings.hapticFeedback) {
                                        latestHapticRef.value.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                },
                                onPrevChapter = latestStateRef.value.onPrevChapter,
                                onNextChapter = latestStateRef.value.onNextChapter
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
                            chaptersProvider = { latestStateRef.value.uiState.chapters },
                            assetProvider = assetProvider,
                            onSelectChapter = { index ->
                                latestStateRef.value.onSelectChapter?.invoke(index)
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
                    val acquired = acquiredWebViewHolder.value
                    acquiredWebViewHolder.value = null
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
        if (curtainAlpha > 0.001f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = curtainAlpha }
                    .background(readingColors.background)
            )
        }
    }
}
