package com.dollchestra.aperire.ui.reader.canvas.epub

import android.util.Log
import android.webkit.WebView
import com.dollchestra.aperire.domain.model.Chapter
import com.dollchestra.aperire.domain.model.ReadingSettings
import com.dollchestra.aperire.domain.model.reader.EpubSliceMapper
import com.dollchestra.aperire.domain.model.reader.ReaderInboundCommand
import com.dollchestra.aperire.domain.model.reader.ReaderOutboundEvent
import com.dollchestra.aperire.domain.model.reader.ReaderSeekMath
import com.dollchestra.aperire.domain.reader.math.DampedOverscrollMath
import com.dollchestra.aperire.ui.reader.host.EpubBridgeCommander
import com.dollchestra.aperire.ui.reader.host.EpubBridgeHandler

/**
 * EPUB 富文本渲染引擎控制器（Engine Controller）。
 *
 * 承担职责：
 * 1. 宿主解耦管理：管理与 [WebView] 的动态绑定（[attachWebView] 与 [detachWebView]）；
 * 2. 偏好切片差量调度：维护 Palette、Typography、PageMode、Gestures 四类不可变指令快照，在 [dispatchSettings] 中仅当指令结构实际变动时下发微指令；
 * 3. 寻址与章节状态机：统一管理首屏 `loadUrl` 冷加载与 SPA 动态跨章（[ReaderInboundCommand.NavigateTo] / [ReaderInboundCommand.RestoreProgress]），防止旧代际逆向回流与竞态死锁；
 * 4. 出站通信路由：装配 [EpubBridgeHandler]，接收并将 Web 微内核回传事件统一分发至原生端。
 * 边界声明：不参与 DOM 节点生成，不直接进行物理像素布局计算。
 *
 * 属于 UI Canvas 跨端调度控制器，生命周期由阅读器画布持有并在主线程调度。
 */
class EpubEngineController(
    private val onNavigationAck: (requestId: Long, chapterIndex: Int, success: Boolean, error: String?) -> Unit = { _, _, _, _ -> },
    private val onProgressUpdate: (chapterIndex: Int, blockIndex: Int, progress: Float, currentPage: Int, totalPages: Int, epoch: Long) -> Unit = { _, _, _, _, _, _ -> },
    private val onPrevChapter: () -> Unit = {},
    private val onNextChapter: () -> Unit = {},
    private val onToggleControls: () -> Unit = {},
    private val onImageLongPress: (url: String, alt: String?, width: Int, height: Int) -> Unit = { _, _, _, _ -> },
    private val onDampedPullProgress: (progress: Float, direction: String) -> Unit = { _, _ -> },
    private val onDampedPullRelease: (triggered: Boolean, direction: String) -> Unit = { _, _ -> },
    private val onHaptic: (type: String) -> Unit = {}
) {
    constructor(
        onNavigationAck: (requestId: Long, chapterIndex: Int) -> Unit,
        onProgressUpdate: (chapterIndex: Int, blockIndex: Int, progress: Float, currentPage: Int, totalPages: Int, epoch: Long) -> Unit = { _, _, _, _, _, _ -> },
        onPrevChapter: () -> Unit = {},
        onNextChapter: () -> Unit = {},
        onToggleControls: () -> Unit = {},
        onImageLongPress: (url: String, alt: String?, width: Int, height: Int) -> Unit = { _, _, _, _ -> },
        onDampedPullProgress: (progress: Float, direction: String) -> Unit = { _, _ -> },
        onDampedPullRelease: (triggered: Boolean, direction: String) -> Unit = { _, _ -> },
        onHaptic: (type: String) -> Unit = {}
    ) : this(
        onNavigationAck = { reqId, chIdx, _, _ -> onNavigationAck(reqId, chIdx) },
        onProgressUpdate = onProgressUpdate,
        onPrevChapter = onPrevChapter,
        onNextChapter = onNextChapter,
        onToggleControls = onToggleControls,
        onImageLongPress = onImageLongPress,
        onDampedPullProgress = onDampedPullProgress,
        onDampedPullRelease = onDampedPullRelease,
        onHaptic = onHaptic
    )

    private var webView: WebView? = null

    var lastLoadedChapterIndex: Int? = null
        internal set

    /**
     * 在看门狗超时或渲染异常时重置内部拦截状态，解除指令死锁。
     */
    fun recoverFromFailure() {
        lastLoadedChapterIndex = null
        isInitialPageLoaded = false
        isWebReady = false
        pendingInboundCommands.clear()
    }

    var isInitialPageLoaded: Boolean = false
        private set

    var isWebReady: Boolean = false
        internal set

    internal val pendingInboundCommands = mutableListOf<ReaderInboundCommand>()

    private fun sendCommandOrQueue(command: ReaderInboundCommand) {
        val targetView = webView
        if (!isWebReady || targetView == null) {
            // 在 Web 端发送 INIT_READY 之前，Native 下发的排版与样式指令先存入待发送队列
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
                    force = false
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
        isDark: Boolean
    ) {
        lastSettings = settings
        lastBgHex = bgHex
        lastFgHex = fgHex
        lastIsDark = isDark

        lastPaletteCommand = EpubSliceMapper.createPaletteCommand(bgHex, fgHex, isDark)
        lastTypographyCommand = EpubSliceMapper.createTypographyCommand(settings)
        lastPageModeCommand = EpubSliceMapper.createPageModeCommand(settings, settings.scrollOverlapDp.toFloat())
        lastGesturesCommand = EpubSliceMapper.createGesturesCommand(settings)
    }

    fun dispatchSettings(
        settings: ReadingSettings,
        bgHex: String,
        fgHex: String,
        isDark: Boolean,
        force: Boolean = false
    ) {
        lastSettings = settings
        lastBgHex = bgHex
        lastFgHex = fgHex
        lastIsDark = isDark

        val paletteCommand = EpubSliceMapper.createPaletteCommand(bgHex, fgHex, isDark)
        if (force || lastPaletteCommand != paletteCommand) {
            lastPaletteCommand = paletteCommand
            sendCommandOrQueue(paletteCommand)
        }

        val typographyCommand = EpubSliceMapper.createTypographyCommand(settings)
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

    /**
     * 响应章节变动并驱动底层 WebView 执行首屏加载或 SPA 跨章寻址。
     *
     * 区分首屏直接加载、同章节内进度还原（[ReaderInboundCommand.RestoreProgress]）
     * 以及跨章节平滑过渡（[ReaderInboundCommand.NavigateTo]）。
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
                onNavigationAck(seekRequestId, chapter.index, false, "Chapter index below minimum: ${chapter.index} < $minIdx")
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
                Log.w("EpubEngineController", "Cannot navigate: missing resource path for chapter ${chapter.index}")
            }
            if (seekRequestId > 0L) {
                onNavigationAck(seekRequestId, chapter.index, false, "Missing resource path for chapter ${chapter.index}")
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

        val isSeek = seekRequestId > 0L
        if (isSeek) {
            if (lastIndex == chapter.index) {
                EpubBridgeCommander.sendCommand(
                    targetView,
                    ReaderInboundCommand.RestoreProgress(
                        requestId = seekRequestId,
                        chapterIndex = chapter.index,
                        initialProgress = initialProgress,
                        initialCharOffset = initialCharOffset,
                        targetImagePath = targetImagePath
                    )
                )
            } else {
                val direction = resolveDirection(chapter.index, lastIndex)
                val toEnd = initialCharOffset == Int.MAX_VALUE
                EpubBridgeCommander.sendCommand(
                    targetView,
                    ReaderInboundCommand.NavigateTo(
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
            return
        }

        // Web 端主动连续滚动切章上报时，已更新 lastLoadedChapterIndex，无需反向重发指令打断自然滑动
        if (lastIndex == chapter.index) {
            return
        }

        // 关键防护：在首屏加载已完成的运行时态，所有主动跨章节寻址均必须持有合法 seekRequestId (> 0L)。
        // 若 seekRequestId == 0L 且 lastIndex != chapter.index，说明是超时/异常丢弃后的无效调用或状态不同步，
        // 坚决杜绝向 Web 派发无状态锁和无看门狗保护的跨章指令，仅记录日志并安全拦截。
        runCatching {
            Log.w("EpubEngineController", "Ignored unsolicited chapter change without seekRequestId: target=${chapter.index}, last=$lastIndex")
        }
    }

    /**
     * 向底层 Web Reader 发送前后单页翻页控制指令。
     */
    fun turnPage(forward: Boolean) {
        val targetView = webView ?: return
        EpubBridgeCommander.sendCommand(targetView, ReaderInboundCommand.TurnPage(forward))
    }

    private fun resolveDirection(targetIndex: Int, lastIndex: Int): String {
        return when {
            targetIndex == lastIndex + 1 -> "next"
            targetIndex == lastIndex - 1 -> "prev"
            else -> "jump"
        }
    }

    /**
     * 处理由 [EpubBridgeHandler] 派发的 Web 微内核出站事件。
     */
    fun handleOutboundEvent(event: ReaderOutboundEvent) {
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
                } else {
                    runCatching {
                        Log.w("EpubEngineController", "Navigation failed for requestId=${event.requestId}, chapterIndex=${event.chapterIndex}: ${event.error}")
                    }
                }
                onNavigationAck(event.requestId, event.chapterIndex, event.success, event.error)
            }
            is ReaderOutboundEvent.ProgressChanged -> {
                lastLoadedChapterIndex = event.chapterIndex
                onProgressUpdate(event.chapterIndex, event.blockIndex, event.progress, event.currentPage, event.totalPages, event.epoch)
            }
            is ReaderOutboundEvent.DampedPull -> {
                onDampedPullProgress(event.progress, event.direction)
            }
            is ReaderOutboundEvent.DampedRelease -> {
                onDampedPullRelease(event.triggered, event.direction)
                if (event.triggered) {
                    if (DampedOverscrollMath.isPrevDirection(event.direction)) {
                        onPrevChapter()
                    } else if (DampedOverscrollMath.isNextDirection(event.direction)) {
                        onNextChapter()
                    }
                }
            }
            is ReaderOutboundEvent.TapCenter -> {
                onToggleControls()
            }
            is ReaderOutboundEvent.ImageLongPress -> {
                onImageLongPress(event.url, event.alt, event.width, event.height)
            }
            is ReaderOutboundEvent.PrevChapter -> {
                onPrevChapter()
            }
            is ReaderOutboundEvent.NextChapter -> {
                onNextChapter()
            }
            is ReaderOutboundEvent.Haptic -> {
                onHaptic(event.type)
            }
            is ReaderOutboundEvent.Error -> {
                Log.e("EpubEngineController", "Web Reader Error: ${event.message}${event.stack?.let { "\n$it" }.orEmpty()}")
            }
            is ReaderOutboundEvent.UnknownEvent -> {
                // Ignore for forward compatibility
            }
        }
    }
}
