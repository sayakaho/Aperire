package com.dollchestra.aperire.ui.reader.canvas

import android.annotation.SuppressLint
import android.content.pm.ApplicationInfo
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.viewinterop.AndroidView
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import com.dollchestra.aperire.ui.reader.ReaderNavigationPhase
import com.dollchestra.aperire.ui.reader.canvas.epub.EpubEngineController
import com.dollchestra.aperire.ui.reader.canvas.epub.EpubHostBridge
import com.dollchestra.aperire.ui.reader.canvas.epub.WebEnginePhase
import com.dollchestra.aperire.ui.reader.host.BookAssetProvider
import com.dollchestra.aperire.ui.reader.host.BookRenderParams
import com.dollchestra.aperire.ui.reader.host.BookWebViewClient
import com.dollchestra.aperire.ui.reader.host.ReaderWebView
import com.dollchestra.aperire.ui.reader.chrome.DampedPullController
import com.dollchestra.aperire.ui.reader.ReaderAutoTurnEffect
import com.dollchestra.aperire.ui.reader.ReaderVolumeKeyEffect
import com.dollchestra.aperire.ui.components.readersettings.LocalReadingColors

/**
 * 统一 Web 排版阅读画布。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ReaderWebViewCanvas(
    state: ReaderCanvasState,
    dampedPullController: DampedPullController,
    modifier: Modifier = Modifier
) {
    val book = state.uiState.book ?: return
    val chapter = state.uiState.chapters.getOrNull(state.uiState.currentChapterIndex) ?: return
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

    val virtualDomain = remember(book.bookUuid) {
        BookAssetProvider.getVirtualDomain(book.bookUuid)
    }

    val latestState by rememberUpdatedState(state)
    val latestBgHex by rememberUpdatedState(bgHex)
    val latestFgHex by rememberUpdatedState(fgHex)
    val latestIsDark by rememberUpdatedState(readingColors.isDark)

    var webViewRecreateEpoch by remember { mutableIntStateOf(0) }

    val controller = remember(book.id) {
        EpubEngineController().apply {
            seedSettingsSnapshot(
                settings = settings,
                bgHex = bgHex,
                fgHex = fgHex,
                isDark = readingColors.isDark,
                virtualDomain = virtualDomain
            )
        }
    }

    LaunchedEffect(controller) {
        state.onBindController?.invoke(controller)
    }

    controller.bindHost(
        object : EpubHostBridge {
            override val state: ReaderCanvasState get() = state
            override val bgHex: String get() = bgHex
            override val fgHex: String get() = fgHex
            override val isDark: Boolean get() = readingColors.isDark
            override val virtualDomain: String get() = virtualDomain

            override fun resolveCustomCss(): String {
                val file = context.filesDir.resolve("custom_reader.css")
                return if (file.exists() && file.length() > 0) file.readText() else ""
            }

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
            paramsProvider = {
                val currentState = latestState
                val isExplicitSeek = currentState.uiState.seekRequestId > 0L
                val isWarmupOnCover = currentState.uiState.isCurrentChapterCover && !isExplicitSeek
                val (latestOffset, latestProgress) = if (isWarmupOnCover) {
                    0 to 0f
                } else {
                    currentState.onResolveCurrentProgress?.invoke()
                        ?: (currentState.uiState.currentCharOffset to currentState.uiState.currentChapterProgress)
                }
                val activeChapter = if (isWarmupOnCover) {
                    val minIdx = ReaderSeekMath.resolveMinChapterIndex(currentState.uiState.chapters)
                    currentState.uiState.chapters.getOrNull(minIdx) ?: chapter
                } else {
                    currentState.uiState.chapters.getOrNull(currentState.uiState.currentChapterIndex) ?: chapter
                }
                BookRenderParams(
                    settings = currentState.settings,
                    chapter = activeChapter,
                    bgHex = latestBgHex,
                    fgHex = latestFgHex,
                    isDark = latestIsDark,
                    initialChapterProgress = if (isExplicitSeek) currentState.uiState.initialChapterProgress else latestProgress,
                    initialCharOffset = if (isExplicitSeek) currentState.uiState.initialCharOffset else latestOffset,
                    seekRequestId = currentState.uiState.seekRequestId
                )
            }
        )
    }

    DisposableEffect(assetProvider) {
        onDispose {
            assetProvider.close()
        }
    }

    val isPaged = settings.pageMode == PageMode.Horizontal

    LaunchedEffect(
        controller,
        settings,
        bgHex,
        fgHex,
        readingColors.isDark
    ) {
        controller.dispatchSettings(
            settings = settings,
            bgHex = bgHex,
            fgHex = fgHex,
            isDark = readingColors.isDark,
            virtualDomain = virtualDomain
        )
    }

    var lastDispatchedSeekId by remember(controller) { mutableLongStateOf(0L) }
    val enginePhase by controller.phase.collectAsState()

    LaunchedEffect(webViewRecreateEpoch, controller) {
        if (!controller.isReady) {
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
                chapter = warmupChapter,
                chapters = chapters,
                virtualDomain = virtualDomain,
                seekRequestId = seekRequestId,
                initialProgress = targetProgress,
                initialCharOffset = targetOffset,
                targetImagePath = if (isWarmupOnCover) null else targetImagePath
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
                chapter = chapter,
                chapters = chapters,
                virtualDomain = virtualDomain,
                seekRequestId = seekRequestId,
                initialProgress = initialChapterProgress,
                initialCharOffset = initialCharOffset,
                targetImagePath = targetImagePath
            )
        }
    }

    LaunchedEffect(assetProvider, warmupChapter.index) {
        assetProvider.preloadChaptersAsync(
            scope = this,
            centerChapterIndex = warmupChapter.index,
            onHarvestComplete = state.onChaptersHarvested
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
        paused = showControls || isCover || enginePhase !is WebEnginePhase.Ready || controller.isSelectionActive,
        onTurnPage = {
            controller.turnPage(forward = true)
        }
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coordinates ->
                state.onCanvasBoundsChanged?.invoke(coordinates.positionInRoot())
            }
    ) {
        key(webViewRecreateEpoch) {
            AndroidView(
                factory = { ctx ->
                    ReaderWebView(ctx).apply {
                        if ((ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
                            WebView.setWebContentsDebuggingEnabled(true)
                        }
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        isVerticalScrollBarEnabled = false
                        isHorizontalScrollBarEnabled = false
                        overScrollMode = View.OVER_SCROLL_NEVER

                        val webSettings = this.settings
                        webSettings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            useWideViewPort = false
                            loadWithOverviewMode = false
                            cacheMode = WebSettings.LOAD_DEFAULT
                            textZoom = 100
                        }

                        controller.attachWebView(this)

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

                        addJavascriptInterface(controller.bridgeHandler, "ReaderBridge")

                        webViewClient = BookWebViewClient(
                            virtualDomain = virtualDomain,
                            chaptersProvider = { latestState.uiState.chapters },
                            assetProvider = assetProvider,
                            onSelectChapter = { index ->
                                latestState.onSelectChapter?.invoke(index)
                            },
                            onPageFinished = { view, url ->
                                if (url != null && url.startsWith(virtualDomain)) {
                                    (view as? ReaderWebView)?.syncTouchSlopToWeb()
                                }
                                controller.onPageFinished(url, virtualDomain)
                            },
                            onMainFrameError = { url ->
                                controller.onMainFrameError(url)
                            },
                            onRenderProcessCrashed = {
                                controller.bridgeHandler.deactivate()
                                controller.recoverFromFailure(forceReload = true)
                                webViewRecreateEpoch++
                            }
                        )
                    }
                },
                update = { webView ->
                    controller.attachWebView(webView)
                    webView.isVerticalMode = !isPaged
                    webView.pullThresholdDp = settings.dampedPullSensitivity.thresholdDp
                    webView.canPullPrev = warmupChapter.index > 0
                    webView.canPullNext = chapters.isEmpty() || warmupChapter.index < chapters.size - 1
                },
                onRelease = { webView ->
                    controller.bridgeHandler.deactivate()
                    controller.detachWebView()
                    webView.resetOverscrollState()
                    webView.removeJavascriptInterface("ReaderBridge")
                    (webView.parent as? ViewGroup)?.removeView(webView)
                    webView.stopLoading()
                    webView.removeAllViews()
                    webView.destroy()
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
