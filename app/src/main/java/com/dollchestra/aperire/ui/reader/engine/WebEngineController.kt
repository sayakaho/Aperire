package com.dollchestra.aperire.ui.reader.engine

import android.util.Log
import android.webkit.WebView
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.ChineseConversionMode
import com.dollchestra.aperire.domain.reader.EpubSliceMapper
import com.dollchestra.aperire.domain.reader.HapticFeedbackType
import com.dollchestra.aperire.domain.reader.NavigationDirection
import com.dollchestra.aperire.domain.reader.READER_VIRTUAL_ORIGIN
import com.dollchestra.aperire.domain.reader.ReaderInboundCommand
import com.dollchestra.aperire.domain.reader.ReaderOutboundEvent
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.ResolvedWritingLayout
import com.dollchestra.aperire.domain.reader.TtsHighlightTarget
import com.dollchestra.aperire.domain.reader.parseReaderTapActionToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// region 1. Protocol & Phase Contracts
interface WebHostBridge {
    val state: ReaderCanvasState
    val bgHex: String
    val fgHex: String
    val isDark: Boolean
    val virtualOrigin: String get() = READER_VIRTUAL_ORIGIN
    fun resolveCustomCss(): String = ""
    fun onHaptic(type: String)
}

data class PendingChapterDispatch(
    val bookUuid: String,
    val chapter: Chapter,
    val chapters: List<Chapter>,
    val seekRequestId: Long,
    val initialProgress: Float,
    val initialCharOffset: Int,
    val targetImagePath: String? = null
)

/**
 * Web 渲染引擎单一真实生命周期状态机（常驻 App Shell 模式）。
 *
 * App Shell (`shell.html`) 独立完成一次启动握手（`onPageFinished` + `InitReady`）进入 [Ready]；
 * 随后无论开书、切书还是跳章，均直接通过 `ConfigureBook` + `Navigate` 驱动舞台，不再重载文档。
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
        val isInitReady: Boolean = false
    ) : WebEnginePhase

    data class Ready(
        val generation: Long,
        val activeChapterIndex: Int,
        val activeBookUuid: String = ""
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
        WebBridgeCommander.sendCommand(webView, command)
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
// endregion

// region 2. Controller State & Lifecycle
class WebEngineController : ReaderEngineHandle {

    private var hostBridge: WebHostBridge? = null

    fun bindHost(bridge: WebHostBridge) {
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

    override fun clearSelection() {
        val activeTransport = transport ?: return
        if (_phase.value is WebEnginePhase.Ready) {
            activeTransport.sendCommand(ReaderInboundCommand.ClearSelection)
        }
    }

    override fun locateTtsHighlight(target: TtsHighlightTarget) {
        val command = ReaderInboundCommand.SetTtsHighlight(
            chapterIndex = target.chapterIndex,
            blockIndex = target.blockIndex,
            startOffset = target.startOffset,
            endOffset = target.endOffset,
            autoScroll = true
        )
        lastTtsHighlightCommand = command
        sendCommandOrQueue(command)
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
                configuredBookUuid = null
                configuredChapterCount = -1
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
                    configuredBookUuid = null
                    configuredChapterCount = -1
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
    internal var lastSearchHighlightsCommand: ReaderInboundCommand.SetSearchHighlights? = null
        private set
    internal var lastTtsHighlightCommand: ReaderInboundCommand.SetTtsHighlight? = null
        private set
    private var lastCustomCssTimestamp: Long = 0L
    private var lastChineseConversion: ChineseConversionMode = ChineseConversionMode.None

    private var lastSettings: ReadingSettings? = null
    private var lastBgHex: String? = null
    private var lastFgHex: String? = null
    private var lastIsDark: Boolean = false
    private var lastResolvedLayout: ResolvedWritingLayout = ResolvedWritingLayout.HORIZONTAL_LTR

    private var configuredBookUuid: String? = null
    private var configuredChapterCount: Int = -1

    var bridgeHandler = WebBridgeHandler(onEvent = ::handleOutboundEvent)
        private set

    fun attachWebView(
        view: WebView,
        isPageFinished: Boolean = false,
        isInitReady: Boolean = false,
        isShellLoading: Boolean = false,
        warmedStyleSnapshot: WarmedShellStyleSnapshot? = null,
        prewarmedBookUuid: String? = null,
        prewarmedChapterCount: Int = -1
    ) {
        if (this.webView === view && _phase.value !is WebEnginePhase.Detached) {
            return
        }
        this.webView = view
        attachTransportInternal(
            newTransport = AndroidWebViewTransport(view),
            isPageFinished = isPageFinished,
            isInitReady = isInitReady,
            isShellLoading = isShellLoading,
            warmedStyleSnapshot = warmedStyleSnapshot,
            prewarmedBookUuid = prewarmedBookUuid,
            prewarmedChapterCount = prewarmedChapterCount
        )
    }

    internal fun attachTransport(
        transport: WebViewTransport,
        isPageFinished: Boolean = false,
        isInitReady: Boolean = false,
        isShellLoading: Boolean = false,
        warmedStyleSnapshot: WarmedShellStyleSnapshot? = null,
        prewarmedBookUuid: String? = null,
        prewarmedChapterCount: Int = -1
    ) {
        this.webView = null
        attachTransportInternal(
            newTransport = transport,
            isPageFinished = isPageFinished,
            isInitReady = isInitReady,
            isShellLoading = isShellLoading,
            warmedStyleSnapshot = warmedStyleSnapshot,
            prewarmedBookUuid = prewarmedBookUuid,
            prewarmedChapterCount = prewarmedChapterCount
        )
    }

    fun exportConfiguredBookInfo(): Pair<String?, Int> {
        if (!isReady) return null to -1
        return configuredBookUuid to configuredChapterCount
    }

    fun exportAppliedStyleSnapshot(): WarmedShellStyleSnapshot? {
        if (!isReady) return null
        return WarmedShellStyleSnapshot(
            customCssTimestamp = lastCustomCssTimestamp,
            chineseConversion = lastChineseConversion,
            paletteCommand = lastPaletteCommand,
            typographyCommand = lastTypographyCommand,
            pageModeCommand = lastPageModeCommand,
            gesturesCommand = lastGesturesCommand
        )
    }

    private fun applyWarmedStyleSnapshot(snapshot: WarmedShellStyleSnapshot?) {
        if (snapshot == null) {
            resetSettingsCommandSnapshots()
            lastCustomCssTimestamp = -1L
            return
        }
        lastCustomCssTimestamp = snapshot.customCssTimestamp
        lastChineseConversion = snapshot.chineseConversion
        lastPaletteCommand = snapshot.paletteCommand
        lastTypographyCommand = snapshot.typographyCommand
        lastPageModeCommand = snapshot.pageModeCommand
        lastGesturesCommand = snapshot.gesturesCommand
    }

    private fun attachTransportInternal(
        newTransport: WebViewTransport,
        isPageFinished: Boolean,
        isInitReady: Boolean,
        isShellLoading: Boolean,
        warmedStyleSnapshot: WarmedShellStyleSnapshot?,
        prewarmedBookUuid: String? = null,
        prewarmedChapterCount: Int = -1
    ) {
        if (!bridgeHandler.isActive) {
            bridgeHandler = WebBridgeHandler(onEvent = ::handleOutboundEvent)
        }
        this.transport = newTransport

        val (pending, queued, lastChapter) = when (val current = _phase.value) {
            is WebEnginePhase.Detached -> Triple(
                current.pendingDispatch,
                current.queuedCommands,
                current.lastKnownChapterIndex
            )
            is WebEnginePhase.AwaitingLoad,
            is WebEnginePhase.LoadingDocument,
            is WebEnginePhase.Ready -> {
                allocateGeneration()
                resetSettingsCommandSnapshots()
                configuredBookUuid = null
                configuredChapterCount = -1
                Triple(null, emptyList(), currentKnownChapterIndex())
            }
        }

        if (isPageFinished && isInitReady) {
            val generation = allocateGeneration()
            if (!prewarmedBookUuid.isNullOrEmpty() && prewarmedChapterCount > 0) {
                configuredBookUuid = prewarmedBookUuid
                configuredChapterCount = prewarmedChapterCount
            }
            _phase.value = WebEnginePhase.Ready(
                generation = generation,
                activeChapterIndex = pending?.chapter?.index ?: lastChapter ?: 0,
                activeBookUuid = ""
            )
            applyWarmedStyleSnapshot(warmedStyleSnapshot)
            lastSettings?.let { settings ->
                dispatchSettings(
                    settings = settings,
                    bgHex = lastBgHex.orEmpty(),
                    fgHex = lastFgHex.orEmpty(),
                    isDark = lastIsDark,
                    resolvedLayout = lastResolvedLayout,
                    force = false,
                    virtualOrigin = READER_VIRTUAL_ORIGIN
                )
            }
            lastSearchHighlightsCommand?.let(newTransport::sendCommand)
            lastTtsHighlightCommand?.let(newTransport::sendCommand)
            for (cmd in queued.sortedBy(::commandTopologicalOrder)) {
                newTransport.sendCommand(cmd)
            }
            if (pending != null) {
                performSeek(
                    bookUuid = pending.bookUuid,
                    chapter = pending.chapter,
                    chapters = pending.chapters,
                    seekRequestId = pending.seekRequestId,
                    initialProgress = pending.initialProgress,
                    initialCharOffset = pending.initialCharOffset,
                    targetImagePath = pending.targetImagePath
                )
            }
            return
        }

        if (isShellLoading) {
            val generation = allocateGeneration()
            if (pending != null) {
                val toEnd = pending.initialCharOffset == Int.MAX_VALUE
                newTransport.updateBoundaryState(
                    isAtFirstPage = !toEnd && pending.initialProgress <= 0.05f,
                    isAtLastPage = toEnd
                )
            }
            _phase.value = WebEnginePhase.LoadingDocument(
                generation = generation,
                expectedUrl = ReaderAssetCache.SHELL_URL,
                chapterIndex = pending?.chapter?.index ?: lastChapter ?: 0,
                initialSeekRequestId = pending?.seekRequestId ?: 0L,
                pendingNavigate = pending,
                queuedCommands = retainStyleAndSettingsCommands(queued),
                isPageFinished = isPageFinished,
                isInitReady = isInitReady
            )
            return
        }

        _phase.value = WebEnginePhase.AwaitingLoad(
            queuedCommands = queued,
            lastKnownChapterIndex = lastChapter
        )
        if (pending != null) {
            performSeek(
                bookUuid = pending.bookUuid,
                chapter = pending.chapter,
                chapters = pending.chapters,
                seekRequestId = pending.seekRequestId,
                initialProgress = pending.initialProgress,
                initialCharOffset = pending.initialCharOffset,
                targetImagePath = pending.targetImagePath
            )
        }
    }

    fun detachWebView() {
        this.webView = null
        this.transport = null
        val lastChapter = currentKnownChapterIndex()
        allocateGeneration()
        resetSettingsCommandSnapshots()
        configuredBookUuid = null
        configuredChapterCount = -1
        _phase.value = WebEnginePhase.Detached(
            pendingDispatch = null,
            queuedCommands = emptyList(),
            lastKnownChapterIndex = lastChapter
        )
    }

    fun onPageFinished(url: String?, virtualOrigin: String = READER_VIRTUAL_ORIGIN) {
        val current = _phase.value as? WebEnginePhase.LoadingDocument ?: return
        if (url == null || !url.startsWith(virtualOrigin, ignoreCase = true) || !urlsMatch(url, current.expectedUrl)) {
            return
        }
        val updated = current.copy(isPageFinished = true)
        _phase.value = updated
        completeLoadingIfReady(updated)
    }

    fun onMainFrameError(url: String? = null) {
        val current = _phase.value as? WebEnginePhase.LoadingDocument ?: return
        if (url != null && !urlsMatch(url, current.expectedUrl)) {
            return
        }
        Log.w(TAG, "Shell load failed for generation=${current.generation}, url=${current.expectedUrl}")
        allocateGeneration()
        configuredBookUuid = null
        configuredChapterCount = -1
        _phase.value = WebEnginePhase.AwaitingLoad(
            queuedCommands = retainStyleAndSettingsCommands(current.queuedCommands),
            lastKnownChapterIndex = null,
            failureUrl = current.expectedUrl
        )
        val errorMessage = "Shell load failed for ${url ?: current.expectedUrl}"
        if (current.initialSeekRequestId > 0L) {
            dispatchNavigationAck(current.initialSeekRequestId, current.chapterIndex, false, errorMessage)
        }
        val pendingNav = current.pendingNavigate
        if (pendingNav != null && pendingNav.seekRequestId > 0L && pendingNav.seekRequestId != current.initialSeekRequestId) {
            dispatchNavigationAck(pendingNav.seekRequestId, pendingNav.chapter.index, false, errorMessage)
        }
    }
// endregion

// region 3. Inbound Settings & Navigation Dispatch

    fun seedSettingsSnapshot(
        settings: ReadingSettings,
        bgHex: String,
        fgHex: String,
        isDark: Boolean,
        resolvedLayout: ResolvedWritingLayout = ResolvedWritingLayout.HORIZONTAL_LTR,
        virtualOrigin: String = READER_VIRTUAL_ORIGIN
    ) {
        lastSettings = settings
        lastBgHex = bgHex
        lastFgHex = fgHex
        lastIsDark = isDark
        lastResolvedLayout = resolvedLayout
        lastCustomCssTimestamp = settings.customCssTimestamp
        lastChineseConversion = settings.chineseConversion

        lastPaletteCommand = EpubSliceMapper.createPaletteCommand(bgHex, fgHex, isDark)
        lastTypographyCommand = EpubSliceMapper.createTypographyCommand(settings, virtualOrigin)
        lastPageModeCommand = EpubSliceMapper.createPageModeCommand(settings, resolvedLayout)
        lastGesturesCommand = EpubSliceMapper.createGesturesCommand(settings)
    }

    fun dispatchSettings(
        settings: ReadingSettings,
        bgHex: String,
        fgHex: String,
        isDark: Boolean,
        resolvedLayout: ResolvedWritingLayout = lastResolvedLayout,
        force: Boolean = false,
        virtualOrigin: String = hostBridge?.virtualOrigin ?: READER_VIRTUAL_ORIGIN
    ) {
        lastSettings = settings
        lastBgHex = bgHex
        lastFgHex = fgHex
        lastIsDark = isDark
        lastResolvedLayout = resolvedLayout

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

        val typographyCommand = EpubSliceMapper.createTypographyCommand(settings, virtualOrigin)
        if (force || lastTypographyCommand != typographyCommand) {
            lastTypographyCommand = typographyCommand
            sendCommandOrQueue(typographyCommand)
        }

        val pageModeCommand = EpubSliceMapper.createPageModeCommand(
            settings = settings,
            resolvedLayout = resolvedLayout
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

        if (lastChineseConversion != settings.chineseConversion) {
            lastChineseConversion = settings.chineseConversion
            if (!force) {
                sendCommandOrQueue(ReaderInboundCommand.ReloadChapter)
            }
        }
    }

    fun setSearchHighlights(
        query: String,
        activeChapterIndex: Int,
        activeBlockIndex: Int,
        activeOccurrenceInBlock: Int,
        activeOccurrenceInChapter: Int
    ) {
        val command = ReaderInboundCommand.SetSearchHighlights(
            query = query,
            activeChapterIndex = activeChapterIndex,
            activeBlockIndex = activeBlockIndex,
            activeOccurrenceInBlock = activeOccurrenceInBlock,
            activeOccurrenceInChapter = activeOccurrenceInChapter
        )
        if (lastSearchHighlightsCommand == command) return
        lastSearchHighlightsCommand = command
        sendCommandOrQueue(command)
    }

    fun setTtsHighlight(
        chapterIndex: Int,
        blockIndex: Int,
        startOffset: Int,
        endOffset: Int,
        autoScroll: Boolean
    ) {
        val command = ReaderInboundCommand.SetTtsHighlight(
            chapterIndex = chapterIndex,
            blockIndex = blockIndex,
            startOffset = startOffset,
            endOffset = endOffset,
            autoScroll = autoScroll
        )
        if (lastTtsHighlightCommand == command) return
        lastTtsHighlightCommand = command
        sendCommandOrQueue(command)
    }

    fun performSeek(
        bookUuid: String,
        chapter: Chapter,
        chapters: List<Chapter>,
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

        val url = BookAssetProvider.buildChapterUrl(bookUuid, chapter)

        val dispatch = PendingChapterDispatch(
            bookUuid = bookUuid,
            chapter = chapter,
            chapters = chapters,
            seekRequestId = seekRequestId,
            initialProgress = initialProgress,
            initialCharOffset = initialCharOffset,
            targetImagePath = targetImagePath
        )

        val toEnd = initialCharOffset == Int.MAX_VALUE
        val isAtFirstPage = !toEnd && initialProgress <= 0.05f
        val configureCmd = buildConfigureCommandIfNeeded(bookUuid, chapters, minIdx)

        when (val current = _phase.value) {
            is WebEnginePhase.Detached -> {
                val updatedQueue = if (configureCmd != null) {
                    upsertCommand(current.queuedCommands, configureCmd)
                } else {
                    current.queuedCommands
                }
                _phase.value = current.copy(
                    pendingDispatch = dispatch,
                    queuedCommands = updatedQueue
                )
            }
            is WebEnginePhase.AwaitingLoad -> {
                val activeTransport = transport ?: return
                activeTransport.updateBoundaryState(isAtFirstPage = isAtFirstPage, isAtLastPage = toEnd)
                val generation = allocateGeneration()
                val baseQueue = retainStyleAndSettingsCommands(current.queuedCommands)
                val nextQueue = if (configureCmd != null) upsertCommand(baseQueue, configureCmd) else baseQueue
                _phase.value = WebEnginePhase.LoadingDocument(
                    generation = generation,
                    expectedUrl = ReaderAssetCache.SHELL_URL,
                    chapterIndex = chapter.index,
                    initialSeekRequestId = seekRequestId,
                    pendingNavigate = dispatch,
                    queuedCommands = nextQueue
                )
                activeTransport.loadUrl(ReaderAssetCache.SHELL_URL)
            }
            is WebEnginePhase.LoadingDocument -> {
                val activeTransport = transport ?: return
                activeTransport.updateBoundaryState(isAtFirstPage = isAtFirstPage, isAtLastPage = toEnd)
                val baseQueue = retainStyleAndSettingsCommands(current.queuedCommands)
                val nextQueue = if (configureCmd != null) upsertCommand(baseQueue, configureCmd) else baseQueue
                _phase.value = current.copy(
                    pendingNavigate = dispatch,
                    queuedCommands = nextQueue
                )
            }
            is WebEnginePhase.Ready -> {
                val activeTransport = transport ?: return
                val direction = if (current.activeBookUuid == bookUuid) {
                    resolveDirection(chapter.index, current.activeChapterIndex)
                } else {
                    NavigationDirection.JUMP
                }
                activeTransport.updateBoundaryState(isAtFirstPage = isAtFirstPage, isAtLastPage = toEnd)
                if (configureCmd != null) {
                    activeTransport.sendCommand(configureCmd)
                }
                if (current.activeBookUuid != bookUuid) {
                    _phase.value = current.copy(activeBookUuid = bookUuid)
                }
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
        bookUuid: String,
        chapter: Chapter,
        chapters: List<Chapter>,
        seekRequestId: Long,
        initialProgress: Float,
        initialCharOffset: Int,
        targetImagePath: String? = null
    ) {
        val current = _phase.value
        if (current is WebEnginePhase.Ready && current.activeBookUuid == bookUuid && seekRequestId <= 0L) {
            return
        }
        performSeek(
            bookUuid = bookUuid,
            chapter = chapter,
            chapters = chapters,
            seekRequestId = seekRequestId,
            initialProgress = initialProgress,
            initialCharOffset = initialCharOffset,
            targetImagePath = targetImagePath
        )
    }

    fun turnPage(forward: Boolean) {
        sendCommandOrQueue(ReaderInboundCommand.TurnPage(forward))
    }
// endregion

// region 4. Outbound Event Handling & Utilities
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
                    Log.w(TAG, "Navigation failed for requestId=${event.requestId}, chapterIndex=${event.chapterIndex}: ${event.error}")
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
                bridge?.state?.onProgressUpdate?.invoke(
                    event.chapterIndex, event.blockIndex, event.progress, event.currentPage, event.totalPages, event.epoch
                )
            }
            is ReaderOutboundEvent.TapCenter -> {
                bridge?.state?.onToggleControls?.invoke()
            }
            is ReaderOutboundEvent.TapAction -> {
                parseReaderTapActionToken(event.action)?.let { action ->
                    bridge?.state?.onTapAction?.invoke(action)
                }
            }
            is ReaderOutboundEvent.DoubleTap -> {
                bridge?.state?.onDoubleTap?.invoke()
            }
            is ReaderOutboundEvent.ImageLongPress -> {
                bridge?.state?.onImageLongPress?.invoke(event)
            }
            is ReaderOutboundEvent.PrevChapter -> {
                bridge?.state?.onPrevChapter?.invoke()
            }
            is ReaderOutboundEvent.NextChapter -> {
                bridge?.state?.onNextChapter?.invoke()
            }
            is ReaderOutboundEvent.Haptic -> {
                val typeStr = when (event.type) {
                    HapticFeedbackType.BOUNDARY -> "boundary"
                    HapticFeedbackType.TURN -> "turn"
                }
                bridge?.onHaptic(typeStr)
            }
            is ReaderOutboundEvent.TextSelectionChanged -> {
                transport?.isSelectionActive = event.active
                bridge?.state?.onTextSelectionChanged?.invoke(event)
            }
            is ReaderOutboundEvent.Error -> {
                Log.e(TAG, "Web Reader Error: ${event.message}${event.stack?.let { "\n$it" }.orEmpty()}")
            }
            is ReaderOutboundEvent.UnknownEvent -> Unit
        }
    }

    private fun completeLoadingIfReady(loading: WebEnginePhase.LoadingDocument) {
        if (!loading.isPageFinished || !loading.isInitReady) return
        val activeTransport = transport ?: return

        lastSettings?.let { settings ->
            dispatchSettings(
                settings = settings,
                bgHex = lastBgHex.orEmpty(),
                fgHex = lastFgHex.orEmpty(),
                isDark = lastIsDark,
                force = true,
                virtualOrigin = READER_VIRTUAL_ORIGIN
            )
        }

        val settledLoading = _phase.value as? WebEnginePhase.LoadingDocument ?: return
        if (settledLoading.generation != loading.generation) return

        val pendingNav = settledLoading.pendingNavigate
        val pendingNavCommand = pendingNav?.let { pending ->
            val url = BookAssetProvider.buildChapterUrl(pending.bookUuid, pending.chapter)
            val toEnd = pending.initialCharOffset == Int.MAX_VALUE
            ReaderInboundCommand.Navigate(
                requestId = pending.seekRequestId,
                chapterIndex = pending.chapter.index,
                url = url,
                direction = NavigationDirection.JUMP,
                toEnd = toEnd,
                initialProgress = pending.initialProgress,
                initialCharOffset = pending.initialCharOffset,
                targetImagePath = pending.targetImagePath
            )
        }

        val commandsToFlush = buildList {
            addAll(settledLoading.queuedCommands)
            lastSearchHighlightsCommand?.let { highlightCmd ->
                if (none { it is ReaderInboundCommand.SetSearchHighlights }) {
                    add(highlightCmd)
                }
            }
            lastTtsHighlightCommand?.let { ttsCmd ->
                if (none { it is ReaderInboundCommand.SetTtsHighlight }) {
                    add(ttsCmd)
                }
            }
            if (pendingNav != null) {
                val minIdx = ReaderSeekMath.resolveMinChapterIndex(pendingNav.chapters)
                val configureCmd = buildConfigureCommandIfNeeded(pendingNav.bookUuid, pendingNav.chapters, minIdx)
                if (configureCmd != null) {
                    removeAll { it is ReaderInboundCommand.ConfigureBook }
                    add(configureCmd)
                }
            }
            if (pendingNavCommand != null) {
                removeAll { it is ReaderInboundCommand.Navigate }
                add(pendingNavCommand)
            }
        }.sortedBy(::commandTopologicalOrder)

        _phase.value = WebEnginePhase.Ready(
            generation = settledLoading.generation,
            activeChapterIndex = pendingNav?.chapter?.index ?: settledLoading.chapterIndex,
            activeBookUuid = pendingNav?.bookUuid ?: configuredBookUuid.orEmpty()
        )

        for (command in commandsToFlush) {
            activeTransport.sendCommand(command)
        }
    }

    private fun buildConfigureCommandIfNeeded(
        bookUuid: String,
        chapters: List<Chapter>,
        minIdx: Int
    ): ReaderInboundCommand.ConfigureBook? {
        if (configuredBookUuid == bookUuid && configuredChapterCount == chapters.size) {
            return null
        }
        configuredBookUuid = bookUuid
        configuredChapterCount = chapters.size
        return ReaderInboundCommand.ConfigureBook(
            bookUuid = bookUuid,
            totalChapters = chapters.size,
            minChapterIndex = minIdx,
            chapterUrls = BookAssetProvider.resolveChapterUrls(bookUuid, chapters)
        )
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
                it is ReaderInboundCommand.ReloadChapter ||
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
        lastChineseConversion = ChineseConversionMode.None
    }

    private fun commandTopologicalOrder(command: ReaderInboundCommand): Int = when (command) {
        is ReaderInboundCommand.ResetStage -> 0
        is ReaderInboundCommand.ConfigureBook -> 1
        is ReaderInboundCommand.ApplyCustomCss,
        is ReaderInboundCommand.ApplyPalette,
        is ReaderInboundCommand.ApplyTypography,
        is ReaderInboundCommand.SetPageMode,
        is ReaderInboundCommand.UpdateGestures,
        is ReaderInboundCommand.SetSearchHighlights,
        is ReaderInboundCommand.SetTtsHighlight,
        is ReaderInboundCommand.ReloadChapter -> 2
        is ReaderInboundCommand.Navigate -> 3
        is ReaderInboundCommand.PrewarmChapter,
        is ReaderInboundCommand.TurnPage,
        is ReaderInboundCommand.ClearSelection -> 4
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
        hostBridge?.state?.onNavigationAck?.invoke(requestId, chapterIndex, success, error)
    }

    companion object {
        private const val TAG = "WebEngineController"
    }
}
// endregion
