package com.dollchestra.aperire.ui.reader.canvas.epub

import android.util.Log
import android.webkit.WebView
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.EpubSliceMapper
import com.dollchestra.aperire.domain.reader.HapticFeedbackType
import com.dollchestra.aperire.domain.reader.NavigationDirection
import com.dollchestra.aperire.domain.reader.ReaderInboundCommand
import com.dollchestra.aperire.domain.reader.ReaderOutboundEvent
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.ui.reader.canvas.ReaderCanvasState
import com.dollchestra.aperire.ui.reader.host.EpubBridgeCommander
import com.dollchestra.aperire.ui.reader.host.EpubBridgeHandler
import com.dollchestra.aperire.ui.reader.host.ReaderWebView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 聚合 Compose 画布状态与手势回调，支持每帧无开销更新宿主引用。
 */
interface EpubHostBridge {
    val state: ReaderCanvasState
    val bgHex: String
    val fgHex: String
    val isDark: Boolean
    val virtualDomain: String get() = ""
    fun resolveCustomCss(): String = ""
    fun onHaptic(type: String)
}

data class PendingChapterDispatch(
    val chapter: Chapter,
    val chapters: List<Chapter>,
    val virtualDomain: String,
    val seekRequestId: Long,
    val initialProgress: Float,
    val initialCharOffset: Int,
    val targetImagePath: String? = null
)

/**
 * Web 渲染引擎单一真实生命周期状态机。
 *
 * 强制收敛文档加载与 JS 就绪握手：仅当 [LoadingDocument] 在同一 [LoadingDocument.generation] 下
 * 同时收到匹配 `expectedUrl` 的 `onPageFinished` 与 JS `InitReady` 后，才跃迁至 [Ready] 并按拓扑序冲刷指令。
 */
sealed interface WebEnginePhase {
    data class Detached(
        val pendingDispatch: PendingChapterDispatch? = null,
        val queuedCommands: List<ReaderInboundCommand> = emptyList(),
        val lastKnownChapterIndex: Int? = null
    ) : WebEnginePhase

    data class AwaitingLoad(
        val queuedCommands: List<ReaderInboundCommand> = emptyList(),
        val lastKnownChapterIndex: Int? = null,
        val failureUrl: String? = null
    ) : WebEnginePhase

    data class LoadingDocument(
        val generation: Long,
        val expectedUrl: String,
        val chapterIndex: Int,
        val initialSeekRequestId: Long = 0L,
        val pendingNavigate: PendingChapterDispatch? = null,
        val queuedCommands: List<ReaderInboundCommand> = emptyList(),
        val isPageFinished: Boolean = false,
        val isInitReady: Boolean = false,
        val virtualDomain: String = ""
    ) : WebEnginePhase

    data class Ready(
        val generation: Long,
        val activeChapterIndex: Int
    ) : WebEnginePhase
}

internal interface WebViewTransport {
    fun loadUrl(url: String)
    fun sendCommand(command: ReaderInboundCommand)
    var isSelectionActive: Boolean
    fun updateBoundaryState(isAtFirstPage: Boolean, isAtLastPage: Boolean)
}

private class AndroidWebViewTransport(
    private val webView: WebView
) : WebViewTransport {
    override fun loadUrl(url: String) {
        webView.loadUrl(url)
    }

    override fun sendCommand(command: ReaderInboundCommand) {
        EpubBridgeCommander.sendCommand(webView, command)
    }

    override var isSelectionActive: Boolean
        get() = (webView as? ReaderWebView)?.isSelectionActive == true
        set(value) {
            (webView as? ReaderWebView)?.isSelectionActive = value
        }

    override fun updateBoundaryState(isAtFirstPage: Boolean, isAtLastPage: Boolean) {
        (webView as? ReaderWebView)?.let { wv ->
            wv.isAtFirstPageInChapter = isAtFirstPage
            wv.isAtLastPageInChapter = isAtLastPage
        }
    }
}

class EpubEngineController(
    private val onNavigationAck: (requestId: Long, chapterIndex: Int, success: Boolean, error: String?) -> Unit = { _, _, _, _ -> },
    private val onProgressUpdate: (chapterIndex: Int, blockIndex: Int, progress: Float, currentPage: Int, totalPages: Int, epoch: Long) -> Unit = { _, _, _, _, _, _ -> },
    private val onPrevChapter: () -> Unit = {},
    private val onNextChapter: () -> Unit = {},
    private val onToggleControls: () -> Unit = {},
    private val onDoubleTap: () -> Unit = {},
    private val onImageLongPress: (url: String, alt: String?, width: Int, height: Int) -> Unit = { _, _, _, _ -> },
    private val onHaptic: (type: String) -> Unit = {},
    private val onTextSelectionChanged: (ReaderOutboundEvent.TextSelectionChanged) -> Unit = {}
) {

    private var hostBridge: EpubHostBridge? = null

    fun bindHost(bridge: EpubHostBridge) {
        this.hostBridge = bridge
    }

    private var webView: WebView? = null
    private var transport: WebViewTransport? = null
    private var nextGeneration: Long = 1L

    private val _phase = MutableStateFlow<WebEnginePhase>(WebEnginePhase.Detached())
    val phase: StateFlow<WebEnginePhase> = _phase.asStateFlow()

    val currentPhase: WebEnginePhase
        get() = _phase.value

    val isReady: Boolean
        get() = _phase.value is WebEnginePhase.Ready

    val isSelectionActive: Boolean
        get() = transport?.isSelectionActive == true

    private fun allocateGeneration(): Long = nextGeneration++

    private fun currentKnownChapterIndex(): Int? = when (val current = _phase.value) {
        is WebEnginePhase.Ready -> current.activeChapterIndex
        is WebEnginePhase.LoadingDocument -> current.chapterIndex
        is WebEnginePhase.AwaitingLoad -> current.lastKnownChapterIndex
        is WebEnginePhase.Detached -> current.lastKnownChapterIndex
    }

    fun clearSelection() {
        val activeTransport = transport ?: return
        if (_phase.value is WebEnginePhase.Ready) {
            activeTransport.sendCommand(ReaderInboundCommand.ClearSelection)
        }
    }

    fun recoverFromFailure(
        fallbackChapterIndex: Int? = null,
        forceReload: Boolean = false
    ) {
        _phase.value = when (val current = _phase.value) {
            is WebEnginePhase.Detached -> current.copy(
                pendingDispatch = null,
                queuedCommands = emptyList(),
                lastKnownChapterIndex = fallbackChapterIndex ?: current.lastKnownChapterIndex
            )
            is WebEnginePhase.AwaitingLoad -> current.copy(
                queuedCommands = emptyList(),
                lastKnownChapterIndex = fallbackChapterIndex ?: current.lastKnownChapterIndex,
                failureUrl = null
            )
            is WebEnginePhase.LoadingDocument -> {
                allocateGeneration()
                WebEnginePhase.AwaitingLoad(
                    queuedCommands = emptyList(),
                    lastKnownChapterIndex = fallbackChapterIndex,
                    failureUrl = current.expectedUrl
                )
            }
            is WebEnginePhase.Ready -> {
                if (forceReload) {
                    allocateGeneration()
                    resetSettingsCommandSnapshots()
                    WebEnginePhase.AwaitingLoad(
                        queuedCommands = emptyList(),
                        lastKnownChapterIndex = fallbackChapterIndex ?: current.activeChapterIndex
                    )
                } else {
                    current.copy(
                        generation = allocateGeneration(),
                        activeChapterIndex = fallbackChapterIndex ?: current.activeChapterIndex
                    )
                }
            }
        }
    }

    internal var lastPaletteCommand: ReaderInboundCommand.ApplyPalette? = null
        private set
    internal var lastTypographyCommand: ReaderInboundCommand.ApplyTypography? = null
        private set
    internal var lastPageModeCommand: ReaderInboundCommand.SetPageMode? = null
        private set
    internal var lastGesturesCommand: ReaderInboundCommand.UpdateGestures? = null
        private set
    private var lastCustomCssTimestamp: Long = 0L

    private var lastSettings: ReadingSettings? = null
    private var lastBgHex: String? = null
    private var lastFgHex: String? = null
    private var lastIsDark: Boolean = false

    var bridgeHandler = EpubBridgeHandler(onEvent = ::handleOutboundEvent)
        private set

    fun attachWebView(view: WebView) {
        if (this.webView === view && _phase.value !is WebEnginePhase.Detached) {
            return
        }
        this.webView = view
        attachTransportInternal(AndroidWebViewTransport(view))
    }

    internal fun attachTransport(transport: WebViewTransport) {
        this.webView = null
        attachTransportInternal(transport)
    }

    private fun attachTransportInternal(newTransport: WebViewTransport) {
        if (!bridgeHandler.isActive) {
            bridgeHandler = EpubBridgeHandler(onEvent = ::handleOutboundEvent)
        }
        this.transport = newTransport
        when (val current = _phase.value) {
            is WebEnginePhase.Detached -> {
                val pending = current.pendingDispatch
                _phase.value = WebEnginePhase.AwaitingLoad(
                    queuedCommands = current.queuedCommands,
                    lastKnownChapterIndex = current.lastKnownChapterIndex
                )
                if (pending != null) {
                    performSeek(
                        chapter = pending.chapter,
                        chapters = pending.chapters,
                        virtualDomain = pending.virtualDomain,
                        seekRequestId = pending.seekRequestId,
                        initialProgress = pending.initialProgress,
                        initialCharOffset = pending.initialCharOffset,
                        targetImagePath = pending.targetImagePath
                    )
                }
            }
            is WebEnginePhase.AwaitingLoad,
            is WebEnginePhase.LoadingDocument,
            is WebEnginePhase.Ready -> {
                val lastChapter = currentKnownChapterIndex()
                allocateGeneration()
                resetSettingsCommandSnapshots()
                _phase.value = WebEnginePhase.AwaitingLoad(
                    queuedCommands = emptyList(),
                    lastKnownChapterIndex = lastChapter
                )
            }
        }
    }

    fun detachWebView() {
        this.webView = null
        this.transport = null
        val lastChapter = currentKnownChapterIndex()
        allocateGeneration()
        resetSettingsCommandSnapshots()
        _phase.value = WebEnginePhase.Detached(
            pendingDispatch = null,
            queuedCommands = emptyList(),
            lastKnownChapterIndex = lastChapter
        )
    }

    fun onPageFinished(url: String?, virtualDomain: String) {
        val current = _phase.value as? WebEnginePhase.LoadingDocument ?: return
        if (url == null || !url.startsWith(virtualDomain) || !urlsMatch(url, current.expectedUrl)) {
            return
        }
        val updated = current.copy(
            isPageFinished = true,
            virtualDomain = virtualDomain.ifEmpty { current.virtualDomain }
        )
        _phase.value = updated
        completeLoadingIfReady(updated)
    }

    fun onMainFrameError(url: String? = null) {
        val current = _phase.value as? WebEnginePhase.LoadingDocument ?: return
        if (url != null && !urlsMatch(url, current.expectedUrl)) {
            return
        }
        runCatching {
            Log.w(TAG, "Main frame load failed for generation=${current.generation}, url=${current.expectedUrl}")
        }
        allocateGeneration()
        _phase.value = WebEnginePhase.AwaitingLoad(
            queuedCommands = retainStyleAndSettingsCommands(current.queuedCommands),
            lastKnownChapterIndex = null,
            failureUrl = current.expectedUrl
        )
        val errorMessage = "Main frame load failed for ${url ?: current.expectedUrl}"
        if (current.initialSeekRequestId > 0L) {
            dispatchNavigationAck(current.initialSeekRequestId, current.chapterIndex, false, errorMessage)
        }
        val pendingNav = current.pendingNavigate
        if (pendingNav != null && pendingNav.seekRequestId > 0L && pendingNav.seekRequestId != current.initialSeekRequestId) {
            dispatchNavigationAck(pendingNav.seekRequestId, pendingNav.chapter.index, false, errorMessage)
        }
    }

    /**
     * 预置首屏初始切片快照，避免首帧组合时因快照为空产生全部冗余 IPC 广播。
     */
    fun seedSettingsSnapshot(
        settings: ReadingSettings,
        bgHex: String,
        fgHex: String,
        isDark: Boolean,
        virtualDomain: String = ""
    ) {
        lastSettings = settings
        lastBgHex = bgHex
        lastFgHex = fgHex
        lastIsDark = isDark
        lastCustomCssTimestamp = settings.customCssTimestamp

        lastPaletteCommand = EpubSliceMapper.createPaletteCommand(bgHex, fgHex, isDark)
        lastTypographyCommand = EpubSliceMapper.createTypographyCommand(settings, virtualDomain)
        lastPageModeCommand = EpubSliceMapper.createPageModeCommand(settings, settings.scrollOverlapDp.toFloat())
        lastGesturesCommand = EpubSliceMapper.createGesturesCommand(settings)
    }

    fun dispatchSettings(
        settings: ReadingSettings,
        bgHex: String,
        fgHex: String,
        isDark: Boolean,
        force: Boolean = false,
        virtualDomain: String = hostBridge?.virtualDomain.orEmpty()
    ) {
        lastSettings = settings
        lastBgHex = bgHex
        lastFgHex = fgHex
        lastIsDark = isDark

        if (force || lastCustomCssTimestamp != settings.customCssTimestamp) {
            lastCustomCssTimestamp = settings.customCssTimestamp
            val cssText = hostBridge?.resolveCustomCss().orEmpty()
            sendCommandOrQueue(ReaderInboundCommand.ApplyCustomCss(cssText))
        }

        val paletteCommand = EpubSliceMapper.createPaletteCommand(bgHex, fgHex, isDark)
        if (force || lastPaletteCommand != paletteCommand) {
            lastPaletteCommand = paletteCommand
            sendCommandOrQueue(paletteCommand)
        }

        val typographyCommand = EpubSliceMapper.createTypographyCommand(settings, virtualDomain)
        if (force || lastTypographyCommand != typographyCommand) {
            lastTypographyCommand = typographyCommand
            sendCommandOrQueue(typographyCommand)
        }

        val pageModeCommand = EpubSliceMapper.createPageModeCommand(
            settings = settings,
            scrollOverlapPx = settings.scrollOverlapDp.toFloat()
        )
        if (force || lastPageModeCommand != pageModeCommand) {
            lastPageModeCommand = pageModeCommand
            sendCommandOrQueue(pageModeCommand)
        }

        val gesturesCommand = EpubSliceMapper.createGesturesCommand(settings)
        if (force || lastGesturesCommand != gesturesCommand) {
            lastGesturesCommand = gesturesCommand
            sendCommandOrQueue(gesturesCommand)
        }
    }

    fun performSeek(
        chapter: Chapter,
        chapters: List<Chapter>,
        virtualDomain: String,
        seekRequestId: Long,
        initialProgress: Float,
        initialCharOffset: Int,
        targetImagePath: String? = null
    ) {
        val minIdx = ReaderSeekMath.resolveMinChapterIndex(chapters)
        if (chapter.isCover || chapter.index < minIdx) {
            clearPendingDispatches()
            if (seekRequestId > 0L) {
                dispatchNavigationAck(seekRequestId, chapter.index, true, null)
            }
            return
        }

        val resourcePath = chapter.primaryResourcePath ?: chapter.resourcePath
        if (resourcePath == null) {
            runCatching {
                Log.w(TAG, "Cannot navigate: missing resource path for chapter ${chapter.index}")
            }
            if (seekRequestId > 0L) {
                dispatchNavigationAck(seekRequestId, chapter.index, false, "Missing resource path for chapter ${chapter.index}")
            }
            return
        }

        val entryPath = resourcePath.substringBefore('#').removePrefix("/")
        val url = "$virtualDomain$entryPath"
        val dispatch = PendingChapterDispatch(
            chapter = chapter,
            chapters = chapters,
            virtualDomain = virtualDomain,
            seekRequestId = seekRequestId,
            initialProgress = initialProgress,
            initialCharOffset = initialCharOffset,
            targetImagePath = targetImagePath
        )

        val toEnd = initialCharOffset == Int.MAX_VALUE
        val isAtFirstPage = !toEnd && initialProgress <= 0.05f

        when (val current = _phase.value) {
            is WebEnginePhase.Detached -> {
                _phase.value = current.copy(pendingDispatch = dispatch)
            }
            is WebEnginePhase.AwaitingLoad -> {
                val activeTransport = transport ?: return
                activeTransport.updateBoundaryState(isAtFirstPage = isAtFirstPage, isAtLastPage = toEnd)
                val generation = allocateGeneration()
                _phase.value = WebEnginePhase.LoadingDocument(
                    generation = generation,
                    expectedUrl = url,
                    chapterIndex = chapter.index,
                    initialSeekRequestId = seekRequestId,
                    pendingNavigate = if (targetImagePath != null) dispatch else null,
                    queuedCommands = retainStyleAndSettingsCommands(current.queuedCommands),
                    virtualDomain = virtualDomain
                )
                activeTransport.loadUrl(url)
            }
            is WebEnginePhase.LoadingDocument -> {
                val activeTransport = transport ?: return
                if (urlsMatch(url, current.expectedUrl)) {
                    // 同 URL 文档仍在加载时复用当前导航并挂起 pendingNavigate，避免重发同 URL loadUrl 引发 onPageFinished 竞态。
                    activeTransport.updateBoundaryState(isAtFirstPage = isAtFirstPage, isAtLastPage = toEnd)
                    _phase.value = current.copy(
                        pendingNavigate = dispatch,
                        queuedCommands = retainStyleAndSettingsCommands(current.queuedCommands)
                    )
                    return
                }
                activeTransport.updateBoundaryState(isAtFirstPage = isAtFirstPage, isAtLastPage = toEnd)
                val generation = allocateGeneration()
                _phase.value = WebEnginePhase.LoadingDocument(
                    generation = generation,
                    expectedUrl = url,
                    chapterIndex = chapter.index,
                    initialSeekRequestId = seekRequestId,
                    pendingNavigate = if (targetImagePath != null) dispatch else null,
                    queuedCommands = retainStyleAndSettingsCommands(current.queuedCommands),
                    isPageFinished = false,
                    isInitReady = false,
                    virtualDomain = virtualDomain
                )
                activeTransport.loadUrl(url)
            }
            is WebEnginePhase.Ready -> {
                val activeTransport = transport ?: return
                val direction = resolveDirection(chapter.index, current.activeChapterIndex)
                activeTransport.updateBoundaryState(isAtFirstPage = isAtFirstPage, isAtLastPage = toEnd)
                activeTransport.sendCommand(
                    ReaderInboundCommand.Navigate(
                        requestId = seekRequestId,
                        chapterIndex = chapter.index,
                        url = url,
                        direction = direction,
                        toEnd = toEnd,
                        initialProgress = initialProgress,
                        initialCharOffset = initialCharOffset,
                        targetImagePath = targetImagePath
                    )
                )
            }
        }
    }

    fun onChapterChanged(
        chapter: Chapter,
        chapters: List<Chapter>,
        virtualDomain: String,
        seekRequestId: Long,
        initialProgress: Float,
        initialCharOffset: Int,
        targetImagePath: String? = null
    ) {
        if (_phase.value is WebEnginePhase.Ready && seekRequestId <= 0L) {
            return
        }
        performSeek(
            chapter = chapter,
            chapters = chapters,
            virtualDomain = virtualDomain,
            seekRequestId = seekRequestId,
            initialProgress = initialProgress,
            initialCharOffset = initialCharOffset,
            targetImagePath = targetImagePath
        )
    }

    fun turnPage(forward: Boolean) {
        sendCommandOrQueue(ReaderInboundCommand.TurnPage(forward))
    }

    fun handleOutboundEvent(event: ReaderOutboundEvent) {
        val bridge = hostBridge
        when (event) {
            is ReaderOutboundEvent.InitReady -> {
                val current = _phase.value as? WebEnginePhase.LoadingDocument ?: return
                val updated = current.copy(isInitReady = true)
                _phase.value = updated
                completeLoadingIfReady(updated)
            }
            is ReaderOutboundEvent.NavigationAck -> {
                if (event.success) {
                    val current = _phase.value
                    if (current is WebEnginePhase.Ready) {
                        _phase.value = current.copy(activeChapterIndex = event.chapterIndex)
                    }
                } else {
                    runCatching {
                        Log.w(TAG, "Navigation failed for requestId=${event.requestId}, chapterIndex=${event.chapterIndex}: ${event.error}")
                    }
                }
                dispatchNavigationAck(event.requestId, event.chapterIndex, event.success, event.error)
            }
            is ReaderOutboundEvent.ProgressChanged -> {
                val current = _phase.value
                if (current is WebEnginePhase.Ready) {
                    _phase.value = current.copy(activeChapterIndex = event.chapterIndex)
                }
                transport?.updateBoundaryState(
                    isAtFirstPage = event.currentPage <= 1,
                    isAtLastPage = event.totalPages > 0 && event.currentPage >= event.totalPages
                )
                if (bridge != null) {
                    bridge.state.onProgressUpdate(
                        event.chapterIndex, event.blockIndex, event.progress, event.currentPage, event.totalPages, event.epoch
                    )
                } else {
                    onProgressUpdate(event.chapterIndex, event.blockIndex, event.progress, event.currentPage, event.totalPages, event.epoch)
                }
            }
            is ReaderOutboundEvent.TapCenter -> {
                if (bridge != null) bridge.state.onToggleControls() else onToggleControls()
            }
            is ReaderOutboundEvent.DoubleTap -> {
                if (bridge != null) bridge.state.onDoubleTap?.invoke() else onDoubleTap()
            }
            is ReaderOutboundEvent.ImageLongPress -> {
                if (bridge != null) {
                    bridge.state.onImageLongPress?.invoke(event.url, event.alt, event.width, event.height)
                } else {
                    onImageLongPress(event.url, event.alt, event.width, event.height)
                }
            }
            is ReaderOutboundEvent.PrevChapter -> {
                if (bridge != null) bridge.state.onPrevChapter() else onPrevChapter()
            }
            is ReaderOutboundEvent.NextChapter -> {
                if (bridge != null) bridge.state.onNextChapter() else onNextChapter()
            }
            is ReaderOutboundEvent.Haptic -> {
                val typeStr = when (event.type) {
                    HapticFeedbackType.BOUNDARY -> "boundary"
                    HapticFeedbackType.TURN -> "turn"
                }
                if (bridge != null) {
                    bridge.onHaptic(typeStr)
                } else {
                    onHaptic(typeStr)
                }
            }
            is ReaderOutboundEvent.TextSelectionChanged -> {
                transport?.isSelectionActive = event.active
                if (bridge != null) {
                    bridge.state.onTextSelectionChanged?.invoke(event)
                } else {
                    onTextSelectionChanged(event)
                }
            }
            is ReaderOutboundEvent.Error -> {
                runCatching {
                    Log.e(TAG, "Web Reader Error: ${event.message}${event.stack?.let { "\n$it" }.orEmpty()}")
                }
            }
            is ReaderOutboundEvent.UnknownEvent -> Unit
        }
    }

    private fun completeLoadingIfReady(loading: WebEnginePhase.LoadingDocument) {
        if (!loading.isPageFinished || !loading.isInitReady) return
        val activeTransport = transport ?: return

        val resolvedDomain = loading.virtualDomain.ifEmpty { hostBridge?.virtualDomain.orEmpty() }
        lastSettings?.let { settings ->
            dispatchSettings(
                settings = settings,
                bgHex = lastBgHex.orEmpty(),
                fgHex = lastFgHex.orEmpty(),
                isDark = lastIsDark,
                force = false,
                virtualDomain = resolvedDomain
            )
        }

        val settledLoading = _phase.value as? WebEnginePhase.LoadingDocument ?: return
        if (settledLoading.generation != loading.generation) return

        val pendingNavCommand = settledLoading.pendingNavigate?.let { pending ->
            val resourcePath = pending.chapter.primaryResourcePath ?: pending.chapter.resourcePath
            if (resourcePath != null) {
                val entryPath = resourcePath.substringBefore('#').removePrefix("/")
                val url = "${pending.virtualDomain}$entryPath"
                val toEnd = pending.initialCharOffset == Int.MAX_VALUE
                activeTransport.updateBoundaryState(
                    isAtFirstPage = !toEnd && pending.initialProgress <= 0.05f,
                    isAtLastPage = toEnd
                )
                ReaderInboundCommand.Navigate(
                    requestId = pending.seekRequestId,
                    chapterIndex = pending.chapter.index,
                    url = url,
                    direction = resolveDirection(pending.chapter.index, settledLoading.chapterIndex),
                    toEnd = toEnd,
                    initialProgress = pending.initialProgress,
                    initialCharOffset = pending.initialCharOffset,
                    targetImagePath = pending.targetImagePath
                )
            } else {
                null
            }
        }

        val commandsToFlush = buildList {
            addAll(settledLoading.queuedCommands)
            if (pendingNavCommand != null) {
                removeAll { it is ReaderInboundCommand.Navigate }
                add(pendingNavCommand)
            }
        }.sortedBy(::commandTopologicalOrder)

        _phase.value = WebEnginePhase.Ready(
            generation = settledLoading.generation,
            activeChapterIndex = settledLoading.chapterIndex
        )

        for (command in commandsToFlush) {
            activeTransport.sendCommand(command)
        }
    }

    private fun sendCommandOrQueue(command: ReaderInboundCommand) {
        when (val current = _phase.value) {
            is WebEnginePhase.Ready -> {
                transport?.sendCommand(command)
            }
            is WebEnginePhase.LoadingDocument -> {
                _phase.value = current.copy(queuedCommands = upsertCommand(current.queuedCommands, command))
            }
            is WebEnginePhase.AwaitingLoad -> {
                _phase.value = current.copy(queuedCommands = upsertCommand(current.queuedCommands, command))
            }
            is WebEnginePhase.Detached -> {
                _phase.value = current.copy(queuedCommands = upsertCommand(current.queuedCommands, command))
            }
        }
    }

    private fun upsertCommand(
        existing: List<ReaderInboundCommand>,
        command: ReaderInboundCommand
    ): List<ReaderInboundCommand> {
        val next = existing.filterNotTo(ArrayList(existing.size + 1)) { it::class == command::class }
        next.add(command)
        return next
    }

    private fun retainStyleAndSettingsCommands(
        existing: List<ReaderInboundCommand>
    ): List<ReaderInboundCommand> {
        return existing.filterNot {
            it is ReaderInboundCommand.Navigate ||
                it is ReaderInboundCommand.TurnPage ||
                it is ReaderInboundCommand.ClearSelection
        }
    }

    private fun clearPendingDispatches() {
        when (val current = _phase.value) {
            is WebEnginePhase.Detached -> _phase.value = current.copy(pendingDispatch = null)
            is WebEnginePhase.LoadingDocument -> _phase.value = current.copy(
                pendingNavigate = null,
                queuedCommands = retainStyleAndSettingsCommands(current.queuedCommands)
            )
            is WebEnginePhase.AwaitingLoad,
            is WebEnginePhase.Ready -> Unit
        }
    }

    private fun resetSettingsCommandSnapshots() {
        lastPaletteCommand = null
        lastTypographyCommand = null
        lastPageModeCommand = null
        lastGesturesCommand = null
        lastCustomCssTimestamp = 0L
    }

    private fun commandTopologicalOrder(command: ReaderInboundCommand): Int = when (command) {
        is ReaderInboundCommand.ApplyCustomCss,
        is ReaderInboundCommand.ApplyPalette,
        is ReaderInboundCommand.ApplyTypography,
        is ReaderInboundCommand.SetPageMode,
        is ReaderInboundCommand.UpdateGestures -> 0
        is ReaderInboundCommand.Navigate -> 1
        is ReaderInboundCommand.TurnPage,
        is ReaderInboundCommand.ClearSelection -> 2
    }

    private fun urlsMatch(actualUrl: String, expectedUrl: String): Boolean {
        return actualUrl.substringBefore('#') == expectedUrl.substringBefore('#')
    }

    private fun resolveDirection(targetIndex: Int, lastIndex: Int): NavigationDirection {
        return when {
            targetIndex == lastIndex + 1 -> NavigationDirection.NEXT
            targetIndex == lastIndex - 1 -> NavigationDirection.PREV
            else -> NavigationDirection.JUMP
        }
    }

    private fun dispatchNavigationAck(requestId: Long, chapterIndex: Int, success: Boolean, error: String?) {
        val bridge = hostBridge
        if (bridge != null) {
            bridge.state.onNavigationAck?.invoke(requestId, chapterIndex, success, error)
        } else {
            onNavigationAck(requestId, chapterIndex, success, error)
        }
    }

    companion object {
        private const val TAG = "EpubEngineController"
    }
}
