package com.dollchestra.aperire.ui.reader.canvas.epub

import android.annotation.SuppressLint
import android.util.Log
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import com.dollchestra.aperire.ui.reader.host.EpubWebViewPool
import com.dollchestra.aperire.ui.theme.LocalReadingColors

/**
 * EPUB 富文本流核心 WebView 排版画布。
 *
 * 承担职责：
 * 1. 宿主装配：通过 [EpubWebViewPool] 获取复用池中的 [ReaderWebView] 并配置 [EpubWebViewClient] 与 [EpubBridgeHandler]；
 * 2. 状态机绑定：通过 [EpubEngineController] 驱动章节首屏加载、SPA 跨章寻址及切片差量配置分发；
 * 3. 交互与动效桥接：绑定物理音量键翻页、定时自动翻页与原生 [DampedPullIndicator] 阻尼切章指示器；
 * 4. 资源生命周期：在退出组合时解绑控制器并将 WebView 安全重置归还复用池。
 * 边界声明：不负责封面首帧 120fps 共享元素展开（由 [EpubNativeCoverCanvas] 专职负责）。
 *
 * @param state 统一阅读器画布状态与交互动作聚合容器 [ReaderCanvasState]
 * @param volumeDispatcher 全局物理音量键事件分发器 [VolumeKeyDispatcher]
 * @param modifier 外部布局修饰符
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
    val onChapterIndexChanged = state.onChapterIndexChanged
    val onSelectChapter = state.onSelectChapter
    val onToggleControls = state.onToggleControls
    val onImageLongPress = state.onImageLongPress
    val onProgressUpdate = state.onProgressUpdate
    val onPageProgressChanged = state.onPageProgressChanged
    val onNavigationAck = state.onNavigationAck
    val showControls = state.showControls
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val readingColors = LocalReadingColors.current
    val bgHex = String.format("#%06X", 0xFFFFFF and readingColors.background.toArgb())
    val fgHex = String.format("#%06X", 0xFFFFFF and readingColors.onBackground.toArgb())

    val currentOnPrevChapter by rememberUpdatedState(onPrevChapter)
    val currentOnNextChapter by rememberUpdatedState(onNextChapter)
    val currentOnChapterIndexChanged by rememberUpdatedState(onChapterIndexChanged)
    val currentOnSelectChapter by rememberUpdatedState(onSelectChapter)
    val currentOnToggleControls by rememberUpdatedState(onToggleControls)
    val currentOnImageLongPress by rememberUpdatedState(onImageLongPress)
    val currentOnProgressUpdate by rememberUpdatedState(onProgressUpdate)
    val currentOnPageProgressChanged by rememberUpdatedState(onPageProgressChanged)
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
            chaptersProvider = { chapters },
            paramsProvider = {
                EpubRenderParams(
                    settings = currentSettings,
                    chapter = currentChapter,
                    bgHex = bgHex,
                    fgHex = fgHex,
                    isDark = readingColors.isDark,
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

    val controller = remember(book.id) {
        EpubEngineController(
            onNavigationAck = { reqId, chIdx ->
                currentOnNavigationAck?.invoke(reqId, chIdx)
            },
            onProgressUpdate = { chIdx, blkIdx, prog ->
                currentOnProgressUpdate(chIdx, blkIdx, prog)
            },
            onPageProgressChanged = { cur, tot ->
                currentOnPageProgressChanged?.invoke(cur, tot)
            },
            onChapterIndexChanged = { chIdx ->
                currentOnChapterIndexChanged?.invoke(chIdx)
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

    // 2. 章节变更加载与主动跳转调度
    LaunchedEffect(
        chapter.index,
        chapter.resourcePath,
        seekRequestId,
        initialCharOffset,
        initialChapterProgress,
        targetImagePath,
        controller
    ) {
        // 关键防幽灵守卫：若 seekRequestId 归零且页面首屏已完成加载，
        // 说明此时仅是先前寻址 Ack 完成后的状态锁清零重组，坚决杜绝幽灵重放！
        if (seekRequestId == 0L && controller.isInitialPageLoaded && controller.lastLoadedChapterIndex == chapter.index) {
            return@LaunchedEffect
        }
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
        AndroidView(
            factory = { ctx ->
                EpubWebViewPool.acquire(ctx).apply {
                    controller.attachWebView(this)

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
                        }
                    )
                }
            },
            update = { webView ->
                controller.attachWebView(webView)
                val isVertical = !isPaged
                webView.isVerticalMode = isVertical
                webView.overScrollMode = View.OVER_SCROLL_NEVER
                webView.pullThresholdDp = settings.dampedPullSensitivity.thresholdDp
                webView.canPullPrev = chapter.index > 0
                webView.canPullNext = chapters.isEmpty() || chapter.index < chapters.size - 1
                webView.onOverscrollProgress = { progress, direction ->
                    if (isVertical) {
                        dampedPullProgress = progress
                        if (direction.isNotEmpty()) {
                            dampedPullDirection = direction
                        }
                        isDampedPulling = progress > 0f
                    }
                }
                webView.onOverscrollRelease = { triggered, direction ->
                    if (isVertical) {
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
                webView.onHapticTriggered = {
                    if (settings.boundaryHapticFeedback) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                }
            },
            onRelease = { webView ->
                controller.detachWebView()
                webView.onOverscrollProgress = null
                webView.onOverscrollRelease = null
                webView.onHapticTriggered = null
                webView.removeJavascriptInterface("ReaderBridge")
                EpubWebViewPool.recycle(webView)
            },
            modifier = Modifier.fillMaxSize()
        )

        val isHorizontal = currentSettings.pageMode == PageMode.Horizontal
        val resolvedDirection = when (dampedPullDirection) {
            "prev" -> if (isHorizontal) "right" else "down"
            "next" -> if (isHorizontal) "left" else "up"
            else -> dampedPullDirection
        }
        val (indicatorAlignment, indicatorPaddingModifier, pullDirectionEnum) = when (resolvedDirection) {
            "down" -> Triple(Alignment.TopCenter, Modifier.statusBarsPadding().padding(top = 32.dp), DampedPullDirection.Down)
            "right" -> Triple(Alignment.CenterStart, Modifier.padding(start = 32.dp), DampedPullDirection.Right)
            "left" -> Triple(Alignment.CenterEnd, Modifier.padding(end = 32.dp), DampedPullDirection.Left)
            else -> Triple(Alignment.BottomCenter, Modifier.navigationBarsPadding().padding(bottom = 32.dp), DampedPullDirection.Up)
        }

        DampedPullIndicator(
            progress = dampedPullProgress,
            visible = isDampedPulling,
            direction = pullDirectionEnum,
            modifier = Modifier
                .align(indicatorAlignment)
                .then(indicatorPaddingModifier)
        )
    }
}
