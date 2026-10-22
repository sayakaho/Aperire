package com.dollchestra.aperire.ui.reader.canvas.epub

import android.annotation.SuppressLint
import android.content.pm.ApplicationInfo
import android.util.Log
import android.view.View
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
import androidx.compose.runtime.rememberUpdatedState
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
import com.dollchestra.aperire.domain.model.PageMode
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
 * 1. 宿主装配：直接在工厂中实例化纯净专用的 [ReaderWebView] 并装配 [EpubWebViewClient] 与 [EpubBridgeHandler]；
 * 2. 状态机绑定：通过 [EpubEngineController] 驱动章节首屏加载、SPA 跨章寻址及切片差量配置分发；
 * 3. 交互与动效桥接：绑定物理音量键翻页、定时自动翻页与原生 [DampedPullIndicator] 阻尼切章指示器；
 * 4. 资源生命周期：在退出组合时解绑控制器并彻底销毁 WebView 资源。
 * 边界声明：不负责封面首帧 120fps 共享元素展开（由 [EpubNativeCoverCanvas] 专职负责）。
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
    val onPrevChapter = state.onPrevChapter
    val onNextChapter = state.onNextChapter
    val onSelectChapter = state.onSelectChapter
    val onToggleControls = state.onToggleControls
    val onImageLongPress = state.onImageLongPress
    val onProgressUpdate = state.onProgressUpdate
    val onNavigationAck = state.onNavigationAck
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
    val currentBgHex by rememberUpdatedState(bgHex)
    val currentFgHex by rememberUpdatedState(fgHex)
    val currentIsDark by rememberUpdatedState(readingColors.isDark)

    val currentOnPrevChapter by rememberUpdatedState(onPrevChapter)
    val currentOnNextChapter by rememberUpdatedState(onNextChapter)
    val currentOnSelectChapter by rememberUpdatedState(onSelectChapter)
    val currentOnToggleControls by rememberUpdatedState(onToggleControls)
    val currentOnImageLongPress by rememberUpdatedState(onImageLongPress)
    val currentOnProgressUpdate by rememberUpdatedState(onProgressUpdate)
    val currentOnNavigationAck by rememberUpdatedState(onNavigationAck)

    val currentChapters by rememberUpdatedState(chapters)
    val currentChapter by rememberUpdatedState(chapter)
    val currentSettings by rememberUpdatedState(settings)
    val currentInitialCharOffset by rememberUpdatedState(initialCharOffset)
    val currentInitialChapterProgress by rememberUpdatedState(initialChapterProgress)
    val currentSeekRequestId by rememberUpdatedState(seekRequestId)

    val virtualDomain = remember(book.bookUuid) {
        EpubAssetProvider.getVirtualDomain(book.bookUuid)
    }

    val assetProvider = remember(book.id, book.fileUri) {
        EpubAssetProvider(
            context = context,
            book = book,
            chaptersProvider = { currentChapters },
            paramsProvider = {
                EpubRenderParams(
                    settings = currentSettings,
                    chapter = currentChapter,
                    bgHex = currentBgHex,
                    fgHex = currentFgHex,
                    isDark = currentIsDark,
                    initialChapterProgress = currentInitialChapterProgress,
                    initialCharOffset = currentInitialCharOffset,
                    seekRequestId = currentSeekRequestId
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

    var dampedPullProgress by remember { mutableFloatStateOf(0f) }
    var dampedPullDirection by remember {
        mutableStateOf(if (settings.pageMode == PageMode.Horizontal) "left" else "up")
    }
    var isDampedPulling by remember { mutableStateOf(false) }
    var webViewRecreateEpoch by remember { mutableIntStateOf(0) }

    val controller = remember(book.id) {
        EpubEngineController(
            onNavigationAck = { reqId, chIdx, success, error ->
                currentOnNavigationAck?.invoke(reqId, chIdx, success, error)
            },
            onProgressUpdate = { chIdx, blkIdx, prog, cur, tot, epoch ->
                currentOnProgressUpdate(chIdx, blkIdx, prog, cur, tot, epoch)
            },
            onPrevChapter = {
                currentOnPrevChapter()
            },
            onNextChapter = {
                currentOnNextChapter()
            },
            onToggleControls = {
                currentOnToggleControls()
            },
            onImageLongPress = { url, alt, width, height ->
                currentOnImageLongPress?.invoke(url, alt, width, height)
            },
            onDampedPullProgress = { progress, direction ->
                if (currentSettings.pageMode == PageMode.Horizontal) {
                    dampedPullProgress = progress
                    dampedPullDirection = direction
                    isDampedPulling = progress > 0f
                }
            },
            onDampedPullRelease = { triggered, _ ->
                if (currentSettings.pageMode == PageMode.Horizontal) {
                    isDampedPulling = false
                    dampedPullProgress = 0f
                }
            },
            onHaptic = { type ->
                if (type == "turn") {
                    if (currentSettings.hapticFeedback) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                } else {
                    if (currentSettings.boundaryHapticFeedback) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                }
            }
        ).apply {
            seedSettingsSnapshot(
                settings = settings,
                bgHex = bgHex,
                fgHex = fgHex,
                isDark = readingColors.isDark
            )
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

    // 2. 章节变更加载
    LaunchedEffect(
        chapter.index,
        chapter.resourcePath,
        webViewRecreateEpoch,
        controller
    ) {
        controller.onChapterChanged(
            chapter = chapter,
            chapters = currentChapters,
            virtualDomain = virtualDomain,
            seekRequestId = 0L,
            initialProgress = initialChapterProgress,
            initialCharOffset = initialCharOffset,
            targetImagePath = targetImagePath
        )
    }

    // 3. 命令式精准寻址调度（解耦状态重组与幽灵重放）
    LaunchedEffect(seekRequestId) {
        if (seekRequestId > 0L) {
            controller.onChapterChanged(
                chapter = chapter,
                chapters = currentChapters,
                virtualDomain = virtualDomain,
                seekRequestId = seekRequestId,
                initialProgress = initialChapterProgress,
                initialCharOffset = initialCharOffset,
                targetImagePath = targetImagePath
            )
        }
    }

    // 3. 后台全书章节异步预热（以当前章节为中心向外辐射，全书常驻内存）
    LaunchedEffect(assetProvider, chapter.index) {
        assetProvider.preloadChaptersAsync(this, centerChapterIndex = chapter.index)
    }

    ReaderVolumeKeyEffect(
        volumeDispatcher = volumeDispatcher,
        enabled = settings.volumeKeyTurn && !showControls,
        reverse = settings.reverseVolumeKeys,
        onTurnPage = { forward ->
            controller.turnPage(forward)
        }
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
                                        currentOnPrevChapter()
                                    } else if (DampedOverscrollMath.isNextDirection(direction)) {
                                        currentOnNextChapter()
                                    }
                                }
                            }
                        }
                        onHapticTriggered = {
                            if (currentSettings.boundaryHapticFeedback) {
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
                            chaptersProvider = { currentChapters },
                            assetProvider = assetProvider,
                            onSelectChapter = { index ->
                                currentOnSelectChapter?.invoke(index)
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
                    webView.onOverscrollProgress = null
                    webView.onOverscrollRelease = null
                    webView.onHapticTriggered = null
                    webView.removeJavascriptInterface("ReaderBridge")
                    webView.stopLoading()
                    webView.destroy()
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        val isHorizontal = currentSettings.pageMode == PageMode.Horizontal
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
