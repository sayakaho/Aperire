package com.dollchestra.aperire.ui.reader.canvas.epub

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.dollchestra.aperire.VolumeKeyDispatcher
import com.dollchestra.aperire.domain.model.settings.PageMode
import com.dollchestra.aperire.domain.reader.math.DampedOverscrollMath
import com.dollchestra.aperire.ui.reader.canvas.ReaderCanvasState
import com.dollchestra.aperire.ui.reader.shell.DampedPullDirection
import com.dollchestra.aperire.ui.reader.shell.DampedPullIndicator
import com.dollchestra.aperire.ui.reader.shell.ReaderAutoTurnEffect
import com.dollchestra.aperire.ui.reader.shell.ReaderVolumeKeyEffect
import com.dollchestra.aperire.ui.reader.host.EpubAssetProvider
import com.dollchestra.aperire.ui.reader.host.EpubRenderParams
import com.dollchestra.aperire.ui.reader.host.EpubWebViewClient
import com.dollchestra.aperire.ui.reader.host.ReaderWebView
import com.dollchestra.aperire.ui.theme.LocalReadingColors

/**
 * EPUB 富文本流核心 WebView 排版画布。
 *
 * 承担职责：
 * 1. 宿主装配：实例化专用的 [ReaderWebView] 并装配 [EpubWebViewClient] 与 [EpubEngineController]；
 * 2. 状态机绑定：通过 [EpubHostBridge] 动态同步宿主状态，消灭多层级 rememberUpdatedState 开销；
 * 3. 命令式精准寻址：由唯一的 [seekRequestId] 驱动跨章/章内定位，杜绝声明式回流死锁；
 * 4. 崩溃自愈：监听 Chromium 进程崩溃并通过 [webViewRecreateEpoch] 无感知精准复原当前阅读锚点；
 * 5. 退出彻底析构：在 [AndroidView.onRelease] 中彻底清理手势与桥接并销毁原生视图。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun EpubWebViewCanvas(
    state: ReaderCanvasState,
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

    var dampedPullProgress by remember { mutableFloatStateOf(0f) }
    var dampedPullDirection by remember {
        mutableStateOf(if (settings.pageMode == PageMode.Horizontal) "left" else "up")
    }
    var isDampedPulling by remember { mutableStateOf(false) }
    var webViewRecreateEpoch by remember { mutableIntStateOf(0) }

    val controller = remember(book.id) {
        EpubEngineController().apply {
            seedSettingsSnapshot(
                settings = settings,
                bgHex = bgHex,
                fgHex = fgHex,
                isDark = readingColors.isDark
            )
        }
    }

    controller.bindHost(
        object : EpubHostBridge {
            override val state: ReaderCanvasState get() = state
            override val bgHex: String get() = bgHex
            override val fgHex: String get() = fgHex
            override val isDark: Boolean get() = readingColors.isDark

            override fun onDampedPullProgress(progress: Float, direction: String) {
                if (state.settings.pageMode == PageMode.Horizontal) {
                    dampedPullProgress = progress
                    dampedPullDirection = direction
                    isDampedPulling = progress > 0f
                }
            }

            override fun onDampedPullRelease(triggered: Boolean, direction: String) {
                if (state.settings.pageMode == PageMode.Horizontal) {
                    isDampedPulling = false
                    dampedPullProgress = 0f
                }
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

    val virtualDomain = remember(book.bookUuid) {
        EpubAssetProvider.getVirtualDomain(book.bookUuid)
    }

    val assetProvider = remember(book.id, book.fileUri) {
        EpubAssetProvider(
            context = context,
            book = book,
            chaptersProvider = { state.uiState.chapters },
            paramsProvider = {
                val isExplicitSeek = state.uiState.seekRequestId > 0L
                val (latestOffset, latestProgress) = state.onResolveCurrentProgress?.invoke()
                    ?: (state.uiState.currentCharOffset to state.uiState.currentChapterProgress)
                EpubRenderParams(
                    settings = state.settings,
                    chapter = state.uiState.chapters.getOrNull(state.uiState.currentChapterIndex) ?: chapter,
                    bgHex = bgHex,
                    fgHex = fgHex,
                    isDark = readingColors.isDark,
                    initialChapterProgress = if (isExplicitSeek) state.uiState.initialChapterProgress else latestProgress,
                    initialCharOffset = if (isExplicitSeek) state.uiState.initialCharOffset else latestOffset,
                    seekRequestId = state.uiState.seekRequestId
                )
            },
            archiveProvider = { state.onResolveArchive?.invoke() }
        )
    }

    DisposableEffect(assetProvider) {
        onDispose {
            assetProvider.close()
        }
    }

    val isPaged = settings.pageMode == PageMode.Horizontal

    // 1. Settings 切片差量分发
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
            isDark = readingColors.isDark
        )
    }

    // 2. 宿主就绪或崩溃自愈时触发冷加载（携带当前最新进度自愈）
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

    // 3. 唯一定向命令式寻址（与声明式重组彻底解耦，消除竞态死锁）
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

    // 4. 后台全书章节异步预热与画廊字数静默回填
    LaunchedEffect(assetProvider, chapter.index) {
        assetProvider.preloadChaptersAsync(
            scope = this,
            centerChapterIndex = chapter.index,
            onHarvestComplete = state.onChaptersHarvested
        )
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
        paused = showControls || !controller.isInitialPageLoaded,
        onTurnPage = {
            controller.turnPage(forward = true)
        }
    )

    Box(modifier = modifier.fillMaxSize()) {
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

                        onOverscrollProgress = { progress, direction ->
                            if (this.isVerticalMode) {
                                dampedPullProgress = progress
                                if (direction.isNotEmpty()) {
                                    dampedPullDirection = direction
                                }
                                isDampedPulling = progress > 0f
                            }
                        }
                        onOverscrollRelease = { triggered, direction ->
                            if (this.isVerticalMode) {
                                isDampedPulling = false
                                dampedPullProgress = 0f
                                if (triggered) {
                                    if (DampedOverscrollMath.isPrevDirection(direction)) {
                                        state.onPrevChapter()
                                    } else if (DampedOverscrollMath.isNextDirection(direction)) {
                                        state.onNextChapter()
                                    }
                                }
                            }
                        }
                        onHapticTriggered = {
                            if (state.settings.boundaryHapticFeedback) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                Log.d("ReaderConsole", "${consoleMessage?.message()} -- line ${consoleMessage?.lineNumber()} [${consoleMessage?.sourceId()}]")
                                return true
                            }
                        }

                        addJavascriptInterface(controller.bridgeHandler, "ReaderBridge")

                        webViewClient = EpubWebViewClient(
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

        val isHorizontal = settings.pageMode == PageMode.Horizontal
        val indicatorLayout = resolvePullIndicatorLayout(dampedPullDirection, isHorizontal)

        DampedPullIndicator(
            progress = dampedPullProgress,
            visible = isDampedPulling,
            direction = indicatorLayout.direction,
            modifier = Modifier
                .align(indicatorLayout.alignment)
                .then(indicatorLayout.paddingModifier)
        )
    }
}

private data class IndicatorLayout(
    val alignment: Alignment,
    val paddingModifier: Modifier,
    val direction: DampedPullDirection
)

private fun resolvePullIndicatorLayout(
    rawDirection: String,
    isHorizontal: Boolean
): IndicatorLayout {
    val resolvedDirection = when (rawDirection) {
        "prev" -> if (isHorizontal) "right" else "down"
        "next" -> if (isHorizontal) "left" else "up"
        else -> rawDirection
    }
    return when (resolvedDirection) {
        "down" -> IndicatorLayout(
            alignment = Alignment.TopCenter,
            paddingModifier = Modifier.statusBarsPadding().padding(top = 32.dp),
            direction = DampedPullDirection.Down
        )
        "right" -> IndicatorLayout(
            alignment = Alignment.CenterStart,
            paddingModifier = Modifier.padding(start = 32.dp),
            direction = DampedPullDirection.Right
        )
        "left" -> IndicatorLayout(
            alignment = Alignment.CenterEnd,
            paddingModifier = Modifier.padding(end = 32.dp),
            direction = DampedPullDirection.Left
        )
        else -> IndicatorLayout(
            alignment = Alignment.BottomCenter,
            paddingModifier = Modifier.navigationBarsPadding().padding(bottom = 32.dp),
            direction = DampedPullDirection.Up
        )
    }
}
