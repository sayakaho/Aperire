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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.viewinterop.AndroidView
import com.dollchestra.aperire.VolumeKeyDispatcher
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.ui.reader.canvas.epub.EpubEngineController
import com.dollchestra.aperire.ui.reader.canvas.epub.EpubHostBridge
import com.dollchestra.aperire.ui.reader.host.BookAssetProvider
import com.dollchestra.aperire.ui.reader.host.BookRenderParams
import com.dollchestra.aperire.ui.reader.host.BookWebViewClient
import com.dollchestra.aperire.ui.reader.host.ReaderWebView
import com.dollchestra.aperire.ui.reader.shell.DampedPullController
import com.dollchestra.aperire.ui.reader.shell.ReaderAutoTurnEffect
import com.dollchestra.aperire.ui.reader.shell.ReaderVolumeKeyEffect
import com.dollchestra.aperire.ui.theme.LocalReadingColors

/**
 * 统一 Web 排版阅读画布。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ReaderWebViewCanvas(
    state: ReaderCanvasState,
    dampedPullController: DampedPullController,
    volumeDispatcher: VolumeKeyDispatcher? = null,
    modifier: Modifier = Modifier
) {
    val book = state.uiState.book ?: return
    val chapter = state.uiState.chapters.getOrNull(state.uiState.currentChapterIndex) ?: return
    val chapters = state.uiState.chapters
    val settings = state.settings
    val initialCharOffset = state.uiState.initialCharOffset
    val initialChapterProgress = state.uiState.initialChapterProgress
    val targetImagePath = state.uiState.targetImagePath
    val seekRequestId = state.uiState.seekRequestId
    val showControls = state.showControls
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
            chaptersProvider = { state.uiState.chapters },
            paramsProvider = {
                val isExplicitSeek = state.uiState.seekRequestId > 0L
                val (latestOffset, latestProgress) = state.onResolveCurrentProgress?.invoke()
                    ?: (state.uiState.currentCharOffset to state.uiState.currentChapterProgress)
                BookRenderParams(
                    settings = state.settings,
                    chapter = state.uiState.chapters.getOrNull(state.uiState.currentChapterIndex) ?: chapter,
                    bgHex = bgHex,
                    fgHex = fgHex,
                    isDark = readingColors.isDark,
                    initialChapterProgress = if (isExplicitSeek) state.uiState.initialChapterProgress else latestProgress,
                    initialCharOffset = if (isExplicitSeek) state.uiState.initialCharOffset else latestOffset,
                    seekRequestId = state.uiState.seekRequestId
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

    LaunchedEffect(webViewRecreateEpoch, controller) {
        if (!controller.isInitialPageLoaded) {
            val isExplicitSeek = seekRequestId > 0L
            val (latestOffset, latestProgress) = state.onResolveCurrentProgress?.invoke()
                ?: (state.uiState.currentCharOffset to state.uiState.currentChapterProgress)
            val targetProgress = if (isExplicitSeek) initialChapterProgress else latestProgress
            val targetOffset = if (isExplicitSeek) initialCharOffset else latestOffset
            controller.onChapterChanged(
                chapter = chapter,
                chapters = chapters,
                virtualDomain = virtualDomain,
                seekRequestId = seekRequestId,
                initialProgress = targetProgress,
                initialCharOffset = targetOffset,
                targetImagePath = targetImagePath
            )
        }
    }

    LaunchedEffect(seekRequestId) {
        if (seekRequestId > 0L) {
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

    LaunchedEffect(assetProvider, chapter.index) {
        assetProvider.preloadChaptersAsync(
            scope = this,
            centerChapterIndex = chapter.index,
            onHarvestComplete = state.onChaptersHarvested
        )
    }

    LaunchedEffect(state.uiState.currentChapterIndex, state.uiState.currentChapterHighlights) {
        val dtos = state.uiState.currentChapterHighlights.map { hl ->
            val anchor = hl.parsedAnchor
            com.dollchestra.aperire.domain.reader.HighlightDto(
                id = hl.id,
                colorHex = hl.colorHex,
                style = hl.style.name,
                textExact = hl.selectedText,
                blockIndex = anchor?.blockIndex ?: 0,
                startOffset = anchor?.startOffset ?: hl.startCharOffset,
                endOffset = anchor?.endOffset ?: hl.endCharOffset,
                textPrefix = anchor?.textPrefix,
                textSuffix = anchor?.textSuffix,
                hasNote = !hl.note.isNullOrBlank()
            )
        }
        controller.applyHighlights(state.uiState.currentChapterIndex, dtos)
    }

    ReaderVolumeKeyEffect(
        volumeDispatcher = volumeDispatcher,
        enabled = settings.volumeKeyTurn && !showControls,
        reverse = settings.reverseVolumeKeys,
        onTurnPage = controller::turnPage
    )

    ReaderAutoTurnEffect(
        enabled = settings.autoTurnEnabled,
        intervalSeconds = settings.autoTurnIntervalSeconds,
        paused = showControls || !controller.isInitialPageLoaded || controller.isSelectionActive,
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
                                    if (state.settings.boundaryHapticFeedback) {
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
                                    if (state.settings.hapticFeedback) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                },
                                onPrevChapter = state.onPrevChapter,
                                onNextChapter = state.onNextChapter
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
                            chaptersProvider = { state.uiState.chapters },
                            assetProvider = assetProvider,
                            onSelectChapter = { index ->
                                state.onSelectChapter?.invoke(index)
                            },
                            onPageFinished = { _, url ->
                                controller.onPageFinished(url, virtualDomain)
                            },
                            onRenderProcessCrashed = {
                                controller.recoverFromFailure()
                                webViewRecreateEpoch++
                            }
                        )
                    }
                },
                update = { webView ->
                    controller.attachWebView(webView)
                    webView.isVerticalMode = !isPaged
                    webView.pullThresholdDp = settings.dampedPullSensitivity.thresholdDp
                    webView.canPullPrev = chapter.index > 0
                    webView.canPullNext = chapters.isEmpty() || chapter.index < chapters.size - 1
                    webView.isAtFirstPageInChapter = state.uiState.currentPage <= 1
                    webView.isAtLastPageInChapter = state.uiState.totalPages > 0 && state.uiState.currentPage >= state.uiState.totalPages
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
