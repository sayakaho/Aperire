package com.dollchestra.aperire.ui.reader.canvas.epub

import android.util.Log
import android.webkit.WebView
import com.dollchestra.aperire.domain.model.Chapter
import com.dollchestra.aperire.domain.model.PageMode
import com.dollchestra.aperire.domain.model.ReadingSettings
import com.dollchestra.aperire.domain.reader.math.DampedOverscrollMath
import com.dollchestra.aperire.domain.model.reader.EpubSliceMapper
import com.dollchestra.aperire.domain.model.reader.ReaderInboundCommand
import com.dollchestra.aperire.domain.model.reader.ReaderOutboundEvent
import com.dollchestra.aperire.domain.model.reader.ReaderSeekMath
import com.dollchestra.aperire.ui.reader.host.EpubBridgeCommander
import com.dollchestra.aperire.ui.reader.host.EpubBridgeHandler

/**
 * EPUB 富文本渲染引擎控制器（Engine Controller）。
 *
 * 承担职责：
 * 1. 宿主解耦管理：管理与 [WebView] 的动态绑定（[attachWebView] 与 [detachWebView]）；
 * 2. 偏好切片差量调度：维护 Palette、Typography、PageMode、Gestures 四类配置切片哈希快照，在 [dispatchSettings] 中仅当字段实际变动时下发微指令；
 * 3. 寻址与章节状态机：统一管理首屏 `loadUrl` 冷加载与 SPA 动态跨章（[ReaderInboundCommand.NavigateTo] / [ReaderInboundCommand.RestoreProgress]），防止旧代际逆向回流与竞态死锁；
 * 4. 出站通信路由：装配 [EpubBridgeHandler]，接收并将 Web 微内核回传事件统一分发至原生端。
 * 边界声明：不参与 DOM 节点生成，不直接进行物理像素布局计算。
 *
 * 属于 UI Canvas 跨端调度控制器，生命周期由阅读器画布持有并在主线程调度。
 *
 * @param onNavigationAck 收到导航代际确认（ACK）时的业务回调
 * @param onProgressUpdate 收到章内进度上报时的业务回调
 * @param onPageProgressChanged 收到分页页码变更时的业务回调
 * @param onChapterIndexChanged 收到活动章节索引切换时的业务回调
 * @param onPrevChapter 收到翻至上一章请求时的业务回调
 * @param onNextChapter 收到翻至下一章请求时的业务回调
 * @param onToggleControls 收到轻触中心唤起/收起控制栏请求时的业务回调
 * @param onImageLongPress 收到长按插图事件时的业务回调
 * @param onDampedPullProgress 收到阻尼拉动进度时的业务回调
 * @param onDampedPullRelease 收到阻尼释放触发跳转时的业务回调
 * @param onHaptic 收到触觉振动反馈请求时的业务回调
 */
class EpubEngineController(
    private val onNavigationAck: (requestId: Long, chapterIndex: Int) -> Unit = { _, _ -> },
    private val onProgressUpdate: (chapterIndex: Int, blockIndex: Int, progress: Float) -> Unit = { _, _, _ -> },
    private val onPageProgressChanged: (currentPage: Int, totalPages: Int) -> Unit = { _, _ -> },
    private val onChapterIndexChanged: (chapterIndex: Int) -> Unit = {},
    private val onPrevChapter: () -> Unit = {},
    private val onNextChapter: () -> Unit = {},
    private val onToggleControls: () -> Unit = {},
    private val onImageLongPress: (url: String, alt: String?, width: Int, height: Int) -> Unit = { _, _, _, _ -> },
    private val onDampedPullProgress: (progress: Float, direction: String) -> Unit = { _, _ -> },
    private val onDampedPullRelease: (triggered: Boolean, direction: String) -> Unit = { _, _ -> },
    private val onHaptic: (type: String) -> Unit = {}
) {
    private var webView: WebView? = null

    var lastLoadedChapterIndex: Int? = null
        internal set

    var isInitialPageLoaded: Boolean = false
        private set

    // 切片差量快照缓存
    private var lastPaletteHash: Int? = null
    private var lastTypographyHash: Int? = null
    private var lastPageModeHash: Int? = null
    private var lastGesturesHash: Int? = null

    // 缓存最新设置参数，供页面加载完毕后全量强制重同步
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

    /**
     * 将活跃的 [WebView] 宿主视图绑定至当前引擎控制器。
     *
     * 若存在挂起的章节寻址请求，立即触发补发调度。
     *
     * @param view 承载渲染的 WebView 实例
     */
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

    /**
     * 解绑当前 [WebView] 宿主并重置所有切片哈希快照。
     */
    fun detachWebView() {
        this.webView = null
        this.isInitialPageLoaded = false
        this.lastPaletteHash = null
        this.lastTypographyHash = null
        this.lastPageModeHash = null
        this.lastGesturesHash = null
    }

    /**
     * 在 WebView 页面完成加载回调中同步引擎状态。
     *
     * @param url 当前加载完成的页面地址
     * @param virtualDomain 当前图书的虚拟根域名前缀
     */
    fun onPageFinished(url: String?, virtualDomain: String) {
        if (url != null && url.startsWith(virtualDomain)) {
            isInitialPageLoaded = true
            // 页面加载完成：仅对页面加载窗口期内发生偏好变动的切片进行增量调度，无需全量 force 重发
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
     * Settings 切片流式差量分发
     */
    internal fun computePaletteHash(bgHex: String, fgHex: String, isDark: Boolean): Int {
        return arrayOf<Any>(bgHex, fgHex, isDark).contentHashCode()
    }

    internal fun computeTypographyHash(settings: ReadingSettings): Int {
        return arrayOf<Any?>(
            settings.fontSizeSp,
            settings.lineHeightMultiplier,
            settings.paragraphSpacingDp,
            settings.fontPreset,
            settings.fontWeight,
            settings.letterSpacingSp,
            settings.wordSpacingSp,
            settings.indentChars,
            settings.textAlign,
            settings.isHyphenationEnabled,
            settings.overrideBookFont,
            settings.overrideBookLayout,
            settings.disabledCssFilters,
            settings.chineseVariant,
            settings.isMergeEmptyLinesEnabled
        ).contentDeepHashCode()
    }

    internal fun computePageModeHash(settings: ReadingSettings): Int {
        val isPaged = settings.pageMode == PageMode.Horizontal
        val scrollOverlapPx = settings.scrollOverlapDp.toFloat()
        return arrayOf<Any>(
            isPaged,
            settings.pageTurnAnimation,
            scrollOverlapPx
        ).contentHashCode()
    }

    internal fun computeGesturesHash(settings: ReadingSettings): Int {
        return arrayOf<Any?>(
            settings.tapSidesToTurn,
            settings.swapTapZones,
            settings.oneHandedMode,
            settings.tapZoneLayout,
            settings.customTapGridX1,
            settings.customTapGridX2,
            settings.customTapGridY1,
            settings.customTapGridY2,
            settings.customTapGridActions,
            settings.dampedPullSensitivity
        ).contentDeepHashCode()
    }

    /**
     * 预置首屏初始切片快照（Seed），避免首帧组合时因 Hash 为 null 产生全部 4 类冗余 IPC 广播。
     *
     * @param settings 当前生效的排版偏好 [ReadingSettings]
     * @param bgHex 背景色十六进制串
     * @param fgHex 文本前景色十六进制串
     * @param isDark 是否暗色主题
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

        lastPaletteHash = computePaletteHash(bgHex, fgHex, isDark)
        lastTypographyHash = computeTypographyHash(settings)
        lastPageModeHash = computePageModeHash(settings)
        lastGesturesHash = computeGesturesHash(settings)
    }

    /**
     * 向底层 Web Reader 差量分发偏好配置更新。
     *
     * 仅当下发切片字段的哈希值发生实际变动时才构造对应的微指令下发。
     *
     * @param settings 最新的排版偏好 [ReadingSettings]
     * @param bgHex 背景色十六进制串
     * @param fgHex 前景色十六进制串
     * @param isDark 是否暗色模式
     * @param force 是否忽略哈希对比强制下发全部切片配置（默认 false）
     */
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

        val targetView = webView ?: return

        // 1. 调色板切片
        val paletteHash = computePaletteHash(bgHex, fgHex, isDark)
        if (force || lastPaletteHash != paletteHash) {
            lastPaletteHash = paletteHash
            EpubBridgeCommander.sendCommand(
                targetView,
                EpubSliceMapper.createPaletteCommand(
                    bgHex = bgHex,
                    fgHex = fgHex,
                    isDark = isDark
                )
            )
        }

        // 2. 排版切片
        val typographyHash = computeTypographyHash(settings)
        if (force || lastTypographyHash != typographyHash) {
            lastTypographyHash = typographyHash
            EpubBridgeCommander.sendCommand(
                targetView,
                EpubSliceMapper.createTypographyCommand(
                    settings = settings
                )
            )
        }

        // 3. 布局模式切片
        val pageModeHash = computePageModeHash(settings)
        if (force || lastPageModeHash != pageModeHash) {
            lastPageModeHash = pageModeHash
            EpubBridgeCommander.sendCommand(
                targetView,
                EpubSliceMapper.createPageModeCommand(
                    settings = settings,
                    scrollOverlapPx = settings.scrollOverlapDp.toFloat()
                )
            )
        }

        // 4. 手势切片
        val gesturesHash = computeGesturesHash(settings)
        if (force || lastGesturesHash != gesturesHash) {
            lastGesturesHash = gesturesHash
            EpubBridgeCommander.sendCommand(
                targetView,
                EpubSliceMapper.createGesturesCommand(settings)
            )
        }
    }

    /**
     * 响应章节变动并驱动底层 WebView 执行首屏加载或 SPA 跨章寻址。
     *
     * 区分首屏直接加载、同章节内进度还原（[ReaderInboundCommand.RestoreProgress]）
     * 以及跨章节平滑过渡（[ReaderInboundCommand.NavigateTo]）。
     *
     * @param chapter 目标章节元数据 [Chapter]
     * @param chapters 全量章节列表
     * @param virtualDomain 当前图书的虚拟根域名前缀
     * @param seekRequestId 寻址代际请求 ID（非寻址场景为 0L）
     * @param initialProgress 目标章内浮点阅读进度
     * @param initialCharOffset 目标字符偏移量
     * @param targetImagePath 可选的聚焦插图路径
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
                onNavigationAck(seekRequestId, chapter.index)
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
                onNavigationAck(seekRequestId, chapter.index)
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
     *
     * @param forward true 表示向后翻页（下一页），false 表示向前翻页（上一页）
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
     *
     * @param event 领域层强类型出站事件模型 [ReaderOutboundEvent]
     */
    fun handleOutboundEvent(event: ReaderOutboundEvent) {
        when (event) {
            is ReaderOutboundEvent.NavigationAck -> {
                if (event.success) {
                    isInitialPageLoaded = true
                    lastLoadedChapterIndex = event.chapterIndex
                } else {
                    runCatching {
                        Log.w("EpubEngineController", "Navigation failed for requestId=${event.requestId}, chapterIndex=${event.chapterIndex}: ${event.error}")
                    }
                }
                onNavigationAck(event.requestId, event.chapterIndex)
            }
            is ReaderOutboundEvent.ProgressChanged -> {
                lastLoadedChapterIndex = event.chapterIndex
                onProgressUpdate(event.chapterIndex, event.blockIndex, event.progress)
                if (event.totalPages > 0) {
                    onPageProgressChanged(event.currentPage, event.totalPages)
                }
            }
            is ReaderOutboundEvent.PageProgressChanged -> {
                onPageProgressChanged(event.currentPage, event.totalPages)
            }
            is ReaderOutboundEvent.ChapterChanged -> {
                lastLoadedChapterIndex = event.chapterIndex
                onChapterIndexChanged(event.chapterIndex)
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
