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

/**
 * EPUB 富文本渲染引擎控制器宿主桥接契约。
 *
 * 聚合 Compose 画布状态与手势回调，支持每帧无开销更新引用，
 * 消除 Composable 宿主层堆叠的 rememberUpdatedState。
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

/**
 * EPUB 富文本渲染引擎控制器（Engine Controller）。
 *
 * 承担职责：
 * 1. 宿主生命周期协调：管理与 [WebView] 的动态绑定（[attachWebView] 与 [detachWebView]）；
 * 2. 偏好切片差量调度：维护 Palette、Typography、PageMode、Gestures 四类不可变指令快照，在 [dispatchSettings] 中仅当指令结构实际变动时下发微指令；
 * 3. 寻址与章节状态机：统一管理首屏 `loadUrl` 冷加载与 SPA 动态跨章寻址（[ReaderInboundCommand.Navigate]），防止旧代际逆向回流与竞态死锁；
 * 4. 指令缓冲与就绪握手：在 Web 端发送 [ReaderOutboundEvent.InitReady] 前，将所有排版与寻址指令暂存于待发队列，就绪后按拓扑序原子下发，杜绝冷启动静默吞噬；
 * 5. 双向 ACK 容错与回滚：切章失败时自动回滚内部代际状态至 [lastConfirmedChapterIndex]，配合看门狗超时实现彻底自愈；
 * 6. 出站通信路由：装配 [EpubBridgeHandler]，接收并将 Web 微内核回传事件统一分发至原生端。
 */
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
    constructor(
        onNavigationAck: (requestId: Long, chapterIndex: Int) -> Unit,
        onProgressUpdate: (chapterIndex: Int, blockIndex: Int, progress: Float, currentPage: Int, totalPages: Int, epoch: Long) -> Unit = { _, _, _, _, _, _ -> },
        onPrevChapter: () -> Unit = {},
        onNextChapter: () -> Unit = {},
        onToggleControls: () -> Unit = {},
        onDoubleTap: () -> Unit = {},
        onImageLongPress: (url: String, alt: String?, width: Int, height: Int) -> Unit = { _, _, _, _ -> },
        onHaptic: (type: String) -> Unit = {},
        onTextSelectionChanged: (ReaderOutboundEvent.TextSelectionChanged) -> Unit = {}
    ) : this(
        onNavigationAck = { reqId, chIdx, _, _ -> onNavigationAck(reqId, chIdx) },
        onProgressUpdate = onProgressUpdate,
        onPrevChapter = onPrevChapter,
        onNextChapter = onNextChapter,
        onToggleControls = onToggleControls,
        onDoubleTap = onDoubleTap,
        onImageLongPress = onImageLongPress,
        onHaptic = onHaptic,
        onTextSelectionChanged = onTextSelectionChanged
    )

    private var hostBridge: EpubHostBridge? = null

    fun bindHost(bridge: EpubHostBridge) {
        this.hostBridge = bridge
    }

    private var webView: WebView? = null

    val isSelectionActive: Boolean
        get() = (webView as? ReaderWebView)?.isSelectionActive == true

    /**
     * 向 Web Reader 发送指令清除当前文本选区。
     */
    fun clearSelection() {
        EpubBridgeCommander.sendCommand(webView, ReaderInboundCommand.ClearSelection)
    }

    /**
     * 向 Web Reader 同步当前章节的高亮标记列表。
     */
    fun applyHighlights(chapterIndex: Int, highlights: List<com.dollchestra.aperire.domain.reader.HighlightDto>) {
        sendCommandOrQueue(ReaderInboundCommand.ApplyHighlights(chapterIndex, highlights))
    }

    /**
     * 向 Web Reader 发送指定高亮条目的脉冲呼吸动效聚焦指令。
     */
    fun pulseHighlight(highlightId: Long) {
        sendCommandOrQueue(ReaderInboundCommand.PulseHighlight(highlightId))
    }

    var lastLoadedChapterIndex: Int? = null
        internal set

    var lastConfirmedChapterIndex: Int? = null
        internal set

    /**
     * 在看门狗超时或渲染异常时重置内部拦截状态，解除指令死锁并回滚至已确认章节。
     */
    fun recoverFromFailure(fallbackChapterIndex: Int? = null) {
        lastLoadedChapterIndex = fallbackChapterIndex ?: lastConfirmedChapterIndex
        pendingInboundCommands.clear()
    }

    var isInitialPageLoaded: Boolean = false
        internal set

    var isWebReady: Boolean = false
        internal set

    internal val pendingInboundCommands = mutableListOf<ReaderInboundCommand>()

    private fun sendCommandOrQueue(command: ReaderInboundCommand) {
        val targetView = webView
        if (!isWebReady || targetView == null) {
            // 排版与手势指令按类去重保留最新帧；导航指令按类保留最新代际
            pendingInboundCommands.removeAll { it::class == command::class }
            pendingInboundCommands.add(command)
            return
        }
        EpubBridgeCommander.sendCommand(targetView, command)
    }

    private fun flushPendingCommands() {
        val targetView = webView ?: return
        if (pendingInboundCommands.isNotEmpty()) {
            val toSend = ArrayList(pendingInboundCommands)
            pendingInboundCommands.clear()
            // 拓扑排序保障：排版与热区指令必须先于寻址指令下发，确保首帧布局样式就绪
            toSend.sortBy { if (it is ReaderInboundCommand.Navigate) 1 else 0 }
            for (cmd in toSend) {
                EpubBridgeCommander.sendCommand(targetView, cmd)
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

    val bridgeHandler = EpubBridgeHandler(onEvent = ::handleOutboundEvent)

    internal data class PendingChapterDispatch(
        val chapter: Chapter,
        val chapters: List<Chapter>,
        val virtualDomain: String,
        val seekRequestId: Long,
        val initialProgress: Float,
        val initialCharOffset: Int,
        val targetImagePath: String? = null
    )

    internal var pendingDispatch: PendingChapterDispatch? = null

    fun attachWebView(view: WebView) {
        this.webView = view
        pendingDispatch?.let { pending ->
            pendingDispatch = null
            onChapterChanged(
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

    fun detachWebView() {
        this.webView = null
        this.isInitialPageLoaded = false
        this.isWebReady = false
        this.pendingInboundCommands.clear()
        this.lastPaletteCommand = null
        this.lastTypographyCommand = null
        this.lastPageModeCommand = null
        this.lastGesturesCommand = null
        this.lastCustomCssTimestamp = 0L
    }

    fun onPageFinished(url: String?, virtualDomain: String) {
        if (url != null && url.startsWith(virtualDomain)) {
            isInitialPageLoaded = true
            lastSettings?.let { s ->
                dispatchSettings(
                    settings = s,
                    bgHex = lastBgHex.orEmpty(),
                    fgHex = lastFgHex.orEmpty(),
                    isDark = lastIsDark,
                    force = false,
                    virtualDomain = virtualDomain
                )
            }
        }
    }

    /**
     * 预置首屏初始切片快照（Seed），避免首帧组合时因快照为空产生全部 4 类冗余 IPC 广播。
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
        if (chapter.index < minIdx) {
            if (seekRequestId > 0L) {
                dispatchNavigationAck(seekRequestId, chapter.index, false, "Chapter index below minimum: ${chapter.index} < $minIdx")
            }
            return
        }

        val targetView = webView
        if (targetView == null) {
            pendingDispatch = PendingChapterDispatch(
                chapter = chapter,
                chapters = chapters,
                virtualDomain = virtualDomain,
                seekRequestId = seekRequestId,
                initialProgress = initialProgress,
                initialCharOffset = initialCharOffset,
                targetImagePath = targetImagePath
            )
            return
        }
        pendingDispatch = null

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
        val entryPath = resourcePath.substringBefore('#')
        val url = "$virtualDomain$entryPath"
        val lastIndex = lastLoadedChapterIndex

        if (!isInitialPageLoaded || lastIndex == null) {
            isInitialPageLoaded = false
            lastLoadedChapterIndex = chapter.index
            targetView.loadUrl(url)
            return
        }

        val direction = resolveDirection(chapter.index, lastIndex)
        val toEnd = initialCharOffset == Int.MAX_VALUE
        (targetView as? ReaderWebView)?.let { wv ->
            wv.isAtFirstPageInChapter = !toEnd && initialProgress <= 0.05f
            wv.isAtLastPageInChapter = toEnd
        }
        sendCommandOrQueue(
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

    /**
     * 响应章节变动并驱动底层 WebView 执行首屏加载或 SPA 跨章寻址。
     */
    fun onChapterChanged(
        chapter: Chapter,
        chapters: List<Chapter>,
        virtualDomain: String,
        seekRequestId: Long,
        initialProgress: Float,
        initialCharOffset: Int,
        targetImagePath: String? = null
    ) {
        val minIdx = ReaderSeekMath.resolveMinChapterIndex(chapters)
        if (chapter.index < minIdx) {
            if (seekRequestId > 0L) {
                dispatchNavigationAck(seekRequestId, chapter.index, false, "Chapter index below minimum: ${chapter.index} < $minIdx")
            }
            return
        }

        val targetView = webView
        if (targetView == null) {
            pendingDispatch = PendingChapterDispatch(
                chapter = chapter,
                chapters = chapters,
                virtualDomain = virtualDomain,
                seekRequestId = seekRequestId,
                initialProgress = initialProgress,
                initialCharOffset = initialCharOffset,
                targetImagePath = targetImagePath
            )
            return
        }

        val lastIndex = lastLoadedChapterIndex
        if (!isInitialPageLoaded || lastIndex == null) {
            val resourcePath = chapter.primaryResourcePath ?: chapter.resourcePath
            if (resourcePath == null) {
                if (seekRequestId > 0L) {
                    dispatchNavigationAck(seekRequestId, chapter.index, false, "Missing resource path for chapter ${chapter.index}")
                }
                return
            }
            pendingDispatch = null
            isInitialPageLoaded = false
            lastLoadedChapterIndex = chapter.index
            val toEnd = initialCharOffset == Int.MAX_VALUE
            (targetView as? ReaderWebView)?.let { wv ->
                wv.isAtFirstPageInChapter = !toEnd && initialProgress <= 0.05f
                wv.isAtLastPageInChapter = toEnd
            }
            val entryPath = resourcePath.substringBefore('#')
            val url = "$virtualDomain$entryPath"
            targetView.loadUrl(url)
            return
        }

        if (seekRequestId > 0L) {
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
    }

    /**
     * 向底层 Web Reader 发送前后单页翻页控制指令。
     */
    fun turnPage(forward: Boolean) {
        sendCommandOrQueue(ReaderInboundCommand.TurnPage(forward))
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

    /**
     * 处理由 [EpubBridgeHandler] 派发的 Web 微内核出站事件。
     */
    fun handleOutboundEvent(event: ReaderOutboundEvent) {
        val bridge = hostBridge
        when (event) {
            is ReaderOutboundEvent.InitReady -> {
                isWebReady = true
                flushPendingCommands()
            }
            is ReaderOutboundEvent.NavigationAck -> {
                if (event.success) {
                    isInitialPageLoaded = true
                    isWebReady = true
                    flushPendingCommands()
                    lastLoadedChapterIndex = event.chapterIndex
                    lastConfirmedChapterIndex = event.chapterIndex
                } else {
                    runCatching {
                        Log.w(TAG, "Navigation failed for requestId=${event.requestId}, chapterIndex=${event.chapterIndex}: ${event.error}")
                    }
                    lastLoadedChapterIndex = lastConfirmedChapterIndex ?: lastLoadedChapterIndex
                }
                dispatchNavigationAck(event.requestId, event.chapterIndex, event.success, event.error)
            }
            is ReaderOutboundEvent.ProgressChanged -> {
                lastLoadedChapterIndex = event.chapterIndex
                (webView as? ReaderWebView)?.let { wv ->
                    wv.isAtFirstPageInChapter = event.currentPage <= 1
                    wv.isAtLastPageInChapter = event.totalPages > 0 && event.currentPage >= event.totalPages
                }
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
                (webView as? ReaderWebView)?.isSelectionActive = event.active
                if (bridge != null) {
                    bridge.state.onTextSelectionChanged?.invoke(event)
                } else {
                    onTextSelectionChanged(event)
                }
            }
            is ReaderOutboundEvent.HighlightClicked -> {
                bridge?.state?.onHighlightClicked?.invoke(event)
            }
            is ReaderOutboundEvent.Error -> {
                Log.e(TAG, "Web Reader Error: ${event.message}${event.stack?.let { "\n$it" }.orEmpty()}")
            }
            is ReaderOutboundEvent.UnknownEvent -> {
                // Ignore for forward compatibility
            }
        }
    }

    companion object {
        private const val TAG = "EpubEngineController"
    }
}
