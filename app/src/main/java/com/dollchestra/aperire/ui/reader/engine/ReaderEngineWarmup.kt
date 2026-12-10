package com.dollchestra.aperire.ui.reader.engine

import android.annotation.SuppressLint
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.MutableContextWrapper
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.toArgb
import androidx.core.net.toUri
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.diagnostics.AppLog
import com.dollchestra.aperire.data.storage.ReaderResourceStorage
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.isOpeningAsCover
import com.dollchestra.aperire.domain.reader.ChineseConversionMode
import com.dollchestra.aperire.domain.reader.EpubSliceMapper
import com.dollchestra.aperire.domain.reader.READER_FONTS_PREFIX
import com.dollchestra.aperire.domain.reader.READER_INTERNAL_PREFIX
import com.dollchestra.aperire.domain.reader.READER_VIRTUAL_ORIGIN
import com.dollchestra.aperire.domain.reader.ReaderInboundCommand
import com.dollchestra.aperire.domain.reader.ReaderOutboundEvent
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import com.dollchestra.aperire.domain.reader.ReadingProgression
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.ResolvedWritingLayout
import com.dollchestra.aperire.domain.reader.WritingDirection
import com.dollchestra.aperire.domain.reader.WritingMode
import com.dollchestra.aperire.ui.reader.resolveColors
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.CRC32
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

internal const val COVER_DECODE_MIN_WIDTH = 720
internal const val COVER_DECODE_MIN_HEIGHT = 1280

internal fun ComposeColor.toRgbHex(): String =
    String.format(Locale.US, "#%06X", 0xFFFFFF and toArgb())

/**
 * 阅读器全局核心静态资源与 App Shell 缓存。
 *
 * 通过单次内容指纹 [assetVersion] 对静态 CSS/JS 签名并下发不可变缓存头，
 * 使 Chromium HTTP 与 V8 字节码缓存在多本书之间永久复用。
 */
object ReaderAssetCache {
    const val SHELL_URL: String = "${READER_VIRTUAL_ORIGIN}${READER_INTERNAL_PREFIX}shell.html"
    private const val READER_VIRTUAL_HOST = "reader.aperire.local"
    private const val IMMUTABLE_CACHE_CONTROL = "public, max-age=31536000, immutable"
    internal const val READER_SHELL_CSP =
        "default-src 'none'; " +
            "script-src ${READER_VIRTUAL_ORIGIN}${READER_INTERNAL_PREFIX}; " +
            "style-src 'self' 'unsafe-inline'; " +
            "img-src 'self' data: blob:; " +
            "font-src 'self' data:; " +
            "media-src 'self'; " +
            "connect-src 'self'; " +
            "frame-src 'none'; " +
            "object-src 'none'; " +
            "base-uri 'none'; " +
            "form-action 'none';"

    fun isReaderVirtualOrigin(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val parsed = runCatching { url.toUri() }.getOrNull() ?: return false
        return parsed.scheme.equals("https", ignoreCase = true) &&
            parsed.authority.equals(READER_VIRTUAL_HOST, ignoreCase = true)
    }

    @Volatile private var themeCssBytes: ByteArray? = null
    @Volatile private var bridgeJsBytes: ByteArray? = null
    @Volatile private var assetVersion: String? = null
    @Volatile private var shellHtmlBytes: ByteArray? = null

    fun getThemeCssBytes(context: Context): ByteArray =
        themeCssBytes ?: synchronized(this) {
            themeCssBytes ?: readAsset(context, "reader/reader-theme.css").also { themeCssBytes = it }
        }

    fun getBridgeJsBytes(context: Context): ByteArray =
        bridgeJsBytes ?: synchronized(this) {
            bridgeJsBytes ?: readAsset(context, "reader/reader-bridge.js").also { bridgeJsBytes = it }
        }

    fun getAssetVersion(context: Context): String =
        assetVersion ?: synchronized(this) {
            assetVersion ?: computeAssetVersion(getThemeCssBytes(context), getBridgeJsBytes(context))
                .also { assetVersion = it }
        }

    fun getShellHtmlBytes(context: Context): ByteArray =
        shellHtmlBytes ?: synchronized(this) {
            shellHtmlBytes ?: buildShellHtml(getAssetVersion(context)).toByteArray(Charsets.UTF_8)
                .also { shellHtmlBytes = it }
        }

    fun warmup(context: Context) {
        getShellHtmlBytes(context)
    }

    fun provideGlobalAsset(context: Context, url: String?): WebResourceResponse? {
        val reqUrl = url ?: return null
        if (!isReaderVirtualOrigin(reqUrl)) return null

        val rawRelPath = reqUrl.substring(READER_VIRTUAL_ORIGIN.length).substringBefore('?').substringBefore('#')
        val relPath = Uri.decode(rawRelPath) ?: rawRelPath

        if (relPath == "${READER_INTERNAL_PREFIX}shell.html") {
            return createBytesResponse(
                mimeType = "text/html",
                encoding = "UTF-8",
                bytes = getShellHtmlBytes(context),
                cacheControl = "no-cache",
                extraHeaders = mapOf("Content-Security-Policy" to READER_SHELL_CSP),
            )
        }

        if (relPath.startsWith(READER_INTERNAL_PREFIX)) {
            val suffix = relPath.substring(READER_INTERNAL_PREFIX.length)
            if (suffix.endsWith("/theme.css")) {
                return createBytesResponse("text/css", "UTF-8", getThemeCssBytes(context), IMMUTABLE_CACHE_CONTROL)
            }
            if (suffix.endsWith("/bridge.js")) {
                return createBytesResponse("application/javascript", "UTF-8", getBridgeJsBytes(context), IMMUTABLE_CACHE_CONTROL)
            }
        }

        if (relPath.startsWith(READER_FONTS_PREFIX)) {
            val fontFileName = relPath.substringAfter(READER_FONTS_PREFIX)
            val fontFile = ReaderResourceStorage.resolveFontFile(context, fontFileName)
                ?: return createNotFoundResponse()
            if (fontFile.exists() && fontFile.isFile) {
                val detectedMime = BookAssetProvider.getMimeType(fontFileName)
                val mimeType = if (detectedMime.startsWith("font/")) detectedMime else "font/ttf"
                return WebResourceResponse(mimeType, null, fontFile.inputStream()).apply {
                    setStatusCodeAndReasonPhrase(200, "OK")
                    responseHeaders = mapOf(
                        "Cache-Control" to IMMUTABLE_CACHE_CONTROL,
                    )
                }
            }
            return createNotFoundResponse()
        }

        return null
    }

    internal fun createBytesResponse(
        mimeType: String,
        encoding: String?,
        bytes: ByteArray,
        cacheControl: String,
        extraHeaders: Map<String, String> = emptyMap(),
    ): WebResourceResponse {
        val headers = buildMap(extraHeaders.size + 2) {
            put("Content-Length", bytes.size.toString())
            put("Cache-Control", cacheControl)
            putAll(extraHeaders)
        }
        return WebResourceResponse(mimeType, encoding, ByteArrayInputStream(bytes)).apply {
            setStatusCodeAndReasonPhrase(200, "OK")
            responseHeaders = headers
        }
    }

    internal fun createNotFoundResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0))).apply {
            setStatusCodeAndReasonPhrase(404, "Not Found")
            responseHeaders = mapOf("Cache-Control" to "no-cache")
        }

    internal fun createForbiddenResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0))).apply {
            setStatusCodeAndReasonPhrase(403, "Forbidden")
            responseHeaders = mapOf("Cache-Control" to "no-store")
        }

    private fun computeAssetVersion(themeBytes: ByteArray, bridgeBytes: ByteArray): String {
        val crc = CRC32()
        crc.update(themeBytes)
        crc.update(bridgeBytes)
        return java.lang.Long.toHexString(crc.value)
    }

    private fun buildShellHtml(version: String): String = """
        <!DOCTYPE html>
        <html>
        <head>
        <meta charset="utf-8"/>
        <meta http-equiv="Content-Security-Policy" content="$READER_SHELL_CSP"/>
        <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no"/>
        <style>html,body{background-color:transparent;}</style>
        <style id="mr-custom-fonts"></style>
        <link rel="stylesheet" type="text/css" href="/${READER_INTERNAL_PREFIX}v$version/theme.css"/>
        <style id="mr-chapter-style"></style>
        <style id="mr-custom-css"></style>
        <script src="/${READER_INTERNAL_PREFIX}v$version/bridge.js" defer></script>
        </head>
        <body></body>
        </html>
    """.trimIndent()

    private fun readAsset(context: Context, path: String): ByteArray =
        runCatching { context.assets.open(path).use { it.readBytes() } }.getOrDefault(ByteArray(0))
}

/**
 * 永久绑定于 WebView 实例的 JS Bridge 路由代理，支持跨书无刷新切换 [delegate]。
 */
class ReaderBridgeRouter(
    @Volatile var delegate: WebBridgeHandler? = null,
) {
    @JavascriptInterface
    fun onNativeEvent(type: String, payloadJson: String?) {
        delegate?.onNativeEvent(type, payloadJson)
    }
}

/**
 * 常驻 App Shell 已生效的样式与排版快照，跨书复用时跳过重复下发。
 */
data class WarmedShellStyleSnapshot(
    val customCssTimestamp: Long = -1L,
    val chineseConversion: ChineseConversionMode = ChineseConversionMode.None,
    val paletteCommand: ReaderInboundCommand.ApplyPalette? = null,
    val typographyCommand: ReaderInboundCommand.ApplyTypography? = null,
    val pageModeCommand: ReaderInboundCommand.SetPageMode? = null,
    val gesturesCommand: ReaderInboundCommand.UpdateGestures? = null,
) {
    internal fun diffCommandsFrom(
        previous: WarmedShellStyleSnapshot?,
        force: Boolean,
        resolveCustomCss: () -> String,
    ): List<ReaderInboundCommand> = buildList(6) {
        val sendAll = force || previous == null
        if (sendAll || previous.customCssTimestamp != customCssTimestamp) {
            add(ReaderInboundCommand.ApplyCustomCss(resolveCustomCss()))
        }
        fun addIfChanged(current: ReaderInboundCommand?, prev: ReaderInboundCommand?) {
            if (current != null && (sendAll || prev != current)) add(current)
        }
        addIfChanged(paletteCommand, previous?.paletteCommand)
        addIfChanged(typographyCommand, previous?.typographyCommand)
        addIfChanged(pageModeCommand, previous?.pageModeCommand)
        addIfChanged(gesturesCommand, previous?.gesturesCommand)
        if (!force && previous != null && previous.chineseConversion != chineseConversion) {
            add(ReaderInboundCommand.ReloadChapter)
        }
    }
}

data class AcquiredReaderWebView(
    val webView: ReaderWebView,
    val bridgeRouter: ReaderBridgeRouter,
    val isPageFinished: Boolean,
    val isInitReady: Boolean,
    val isShellLoading: Boolean,
    val warmedStyleSnapshot: WarmedShellStyleSnapshot? = null,
    val acquiredFromPool: Boolean = false,
)

data class ReaderEngineDiagnosticSnapshot(
    val isPoolWarmed: Boolean,
    val isPoolInitReady: Boolean,
    val isPoolDisabled: Boolean,
    val renderProcessCrashCount: Int,
)

/**
 * 极简常驻 App Shell 池与后台纯数据预热器。
 *
 * 池中只维护单个已加载 `shell.html` 与当前排版样式的常驻 WebView，不托管任何临时书籍资产或半成品章节交接。
 */
object ReaderEngineWarmup {
    private const val TAG = "ReaderEngineWarmup"

    private class PooledShellEntry(
        val webView: ReaderWebView,
        val bridgeRouter: ReaderBridgeRouter,
        val poolBridgeHandler: WebBridgeHandler,
        @Volatile var isPageFinished: Boolean = false,
        @Volatile var isInitReady: Boolean = false,
        @Volatile var warmedStyleSnapshot: WarmedShellStyleSnapshot? = null,
    )

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val blankWebViewClient = WebViewClient()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val isStaticWarmed = AtomicBoolean(false)
    private val inFlightDataPrewarms = ConcurrentHashMap<Long, Job>()
    private val renderProcessCrashes = AtomicInteger(0)

    @Volatile private var isIdleShellScheduled = false
    @Volatile private var pooledShell: PooledShellEntry? = null
    @Volatile private var poolWarmupDisabled = false
    @Volatile private var webViewDebuggingRequested = false
    @Volatile private var hasAppliedWebViewDebugging = false

    fun warmupStaticAssets(context: Context) {
        val appContext = context.applicationContext
        if (!isStaticWarmed.compareAndSet(false, true)) return
        ReaderAssetCache.warmup(appContext)
        ReaderResourceStorage.warmupCustomCss(appContext)
        val settings = AppDataRegistry.readingSettingsStore(appContext).settingsState.value
        ReaderResourceStorage.warmupActiveFont(
            context = appContext,
            fontPreset = settings.fontPreset,
            customFonts = settings.customFonts,
            fallbackFontPresets = settings.fallbackFontPresets,
        )
    }

    fun warmupOnIdle(context: Context) {
        if (poolWarmupDisabled) return
        val appContext = context.applicationContext
        if (isStaticWarmed.get()) {
            schedulePooledWebViewCreation(appContext)
            return
        }
        ioScope.launch {
            warmupStaticAssets(appContext)
            schedulePooledWebViewCreation(appContext)
        }
    }

    fun ensurePoolWarmedOnIdle(context: Context) {
        if (poolWarmupDisabled || pooledShell != null || isIdleShellScheduled) return
        warmupOnIdle(context)
    }

    /** 冷启动直达阅读器时尽早建壳，将 Chromium 启动与 Room 查询并行藏于 Splash 之下。 */
    fun warmupForImmediateReader(context: Context) {
        if (poolWarmupDisabled) return
        val appContext = context.applicationContext
        if (pooledShell != null) return
        mainHandler.post {
            if (!poolWarmupDisabled && pooledShell == null) createPooledWebViewNow(appContext)
        }
    }

    /**
     * 纯 IO 后台预热单本书的 Room 元数据缓存、目标章节解析载荷与封面位图，零主线程与 WebView 侵入。
     */
    fun prewarmBookData(context: Context, bookId: Long) {
        if (bookId <= 0L || inFlightDataPrewarms[bookId]?.isActive == true) return
        val appContext = context.applicationContext
        val job = ioScope.launch {
            try {
                warmupStaticAssets(appContext)
                val repository = AppDataRegistry.bookRepository(appContext)
                val (book, chapters, progress) = coroutineScope {
                    val bookDef = async { repository.getBook(bookId) }
                    val chaptersDef = async { repository.getChapters(bookId) }
                    val progressDef = async { repository.getProgress(bookId) }
                    Triple(bookDef.await(), chaptersDef.await(), progressDef.await())
                }
                if (book == null || chapters.isEmpty()) return@launch

                val targetIdx = (progress?.resumeChapterIndex ?: 0).coerceIn(0, chapters.lastIndex)
                val isCover = book.isOpeningAsCover(targetIdx)
                val minContentIdx = ReaderSeekMath.resolveMinChapterIndex(chapters)
                val targetIndices = if (BookFormat.fromExtension(book.format) != null) {
                    buildList(2) {
                        add(targetIdx)
                        if (isCover && targetIdx < minContentIdx && minContentIdx in chapters.indices) {
                            add(minContentIdx)
                        }
                    }
                } else {
                    emptyList()
                }

                coroutineScope {
                    if (isCover) {
                        launch {
                            val metrics = appContext.resources.displayMetrics
                            repository.loadCoverBitmaps(
                                bookId = bookId,
                                reqWidth = metrics.widthPixels.coerceAtLeast(COVER_DECODE_MIN_WIDTH),
                                reqHeight = metrics.heightPixels.coerceAtLeast(COVER_DECODE_MIN_HEIGHT),
                            )
                        }
                    }
                    if (targetIndices.isNotEmpty()) {
                        launch {
                            BookSessionPool.prewarmChapters(appContext, book, chapters, targetIndices)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Book data prewarm failed for bookId=$bookId: ${e.message}")
            }
        }
        inFlightDataPrewarms[bookId] = job
        job.invokeOnCompletion { inFlightDataPrewarms.remove(bookId, job) }
    }

    fun acquireWebView(context: Context, activeHandler: WebBridgeHandler): AcquiredReaderWebView {
        val entry = pooledShell
        if (entry != null) {
            pooledShell = null
            val initReady = entry.isInitReady || entry.poolBridgeHandler.hasSeenInitReady
            entry.poolBridgeHandler.deactivate()
            entry.bridgeRouter.delegate = activeHandler
            (entry.webView.context as? MutableContextWrapper)?.baseContext = context
            return AcquiredReaderWebView(
                webView = entry.webView,
                bridgeRouter = entry.bridgeRouter,
                isPageFinished = entry.isPageFinished,
                isInitReady = initReady,
                isShellLoading = true,
                warmedStyleSnapshot = entry.warmedStyleSnapshot,
                acquiredFromPool = true,
            )
        }
        val router = ReaderBridgeRouter(activeHandler)
        val webView = createConfiguredWebView(MutableContextWrapper(context), router)
        return AcquiredReaderWebView(
            webView = webView,
            bridgeRouter = router,
            isPageFinished = false,
            isInitReady = false,
            isShellLoading = false,
            acquiredFromPool = false,
        )
    }

    fun releaseWebView(
        acquired: AcquiredReaderWebView,
        crashed: Boolean,
        shellReadyNow: Boolean,
        appliedStyleSnapshot: WarmedShellStyleSnapshot? = null,
    ) {
        val webView = acquired.webView
        webView.resetOverscrollState()
        (webView.parent as? ViewGroup)?.removeView(webView)
        val appContext = webView.context.applicationContext

        val canReuseInPool = !poolWarmupDisabled && !crashed && pooledShell == null
        val isReusableShell = shellReadyNow || acquired.isShellLoading
        if (canReuseInPool && isReusableShell) {
            WebBridgeCommander.sendCommand(webView, ReaderInboundCommand.ResetStage(preserveCache = false))
            val entryHolder = arrayOfNulls<PooledShellEntry>(1)
            val newPoolHandler = createPoolBridgeHandler(appContext, entryHolder)
            val entry = PooledShellEntry(
                webView = webView,
                bridgeRouter = acquired.bridgeRouter,
                poolBridgeHandler = newPoolHandler,
                isPageFinished = shellReadyNow || acquired.isPageFinished,
                isInitReady = shellReadyNow || acquired.isInitReady,
                warmedStyleSnapshot = appliedStyleSnapshot ?: acquired.warmedStyleSnapshot,
            )
            entryHolder[0] = entry
            acquired.bridgeRouter.delegate = newPoolHandler
            webView.webChromeClient = null
            webView.webViewClient = createPoolWebViewClient(appContext, entry)
            webView.clearHistory()
            (webView.context as? MutableContextWrapper)?.baseContext = appContext
            pooledShell = entry
        } else {
            destroyWebView(webView, acquired.bridgeRouter)
            if (!poolWarmupDisabled && pooledShell == null) {
                schedulePooledWebViewCreation(appContext)
            }
        }
    }

    fun trimMemory(level: Int) {
        BookSessionPool.trimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            val dispose = Runnable {
                val entry = pooledShell ?: return@Runnable
                pooledShell = null
                entry.poolBridgeHandler.deactivate()
                destroyWebView(entry.webView, entry.bridgeRouter)
            }
            if (Looper.myLooper() == Looper.getMainLooper()) dispose.run() else mainHandler.post(dispose)
        }
    }

    fun recordRenderProcessCrash() {
        renderProcessCrashes.incrementAndGet()
    }

    fun diagnosticSnapshot(): ReaderEngineDiagnosticSnapshot {
        val entry = pooledShell
        return ReaderEngineDiagnosticSnapshot(
            isPoolWarmed = entry != null,
            isPoolInitReady = entry?.isInitReady == true,
            isPoolDisabled = poolWarmupDisabled,
            renderProcessCrashCount = renderProcessCrashes.get(),
        )
    }

    fun setPoolWarmupDisabled(context: Context, disabled: Boolean) {
        val changed = poolWarmupDisabled != disabled
        poolWarmupDisabled = disabled
        if (disabled) {
            val dispose = Runnable {
                val entry = pooledShell ?: return@Runnable
                pooledShell = null
                entry.poolBridgeHandler.deactivate()
                destroyWebView(entry.webView, entry.bridgeRouter)
            }
            if (Looper.myLooper() == Looper.getMainLooper()) dispose.run() else mainHandler.post(dispose)
        } else if (changed) {
            ensurePoolWarmedOnIdle(context.applicationContext)
        }
    }

    /**
     * 仅在开启远程调试或 Chromium 已经初始化时同步该全局标志，避免冷启动默认关闭时提前触发 WebView 加载。
     */
    fun applyWebViewDebugging(context: Context, enabled: Boolean) {
        webViewDebuggingRequested = enabled
        val debuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val effective = debuggable || enabled
        if (!effective && !hasAppliedWebViewDebugging && pooledShell == null) return
        val apply = Runnable {
            runCatching {
                WebView.setWebContentsDebuggingEnabled(effective)
                hasAppliedWebViewDebugging = true
            }.onFailure { error ->
                AppLog.w(TAG, "Failed to update WebView remote debugging=$effective", error)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) apply.run() else mainHandler.post(apply)
    }

    fun resetEngineAndCache(context: Context) {
        val appContext = context.applicationContext
        BookSessionPool.trimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        val reset = Runnable {
            val entry = pooledShell
            pooledShell = null
            if (entry != null) {
                entry.poolBridgeHandler.deactivate()
                runCatching { entry.webView.clearCache(true) }
                destroyWebView(entry.webView, entry.bridgeRouter)
            } else {
                runCatching {
                    WebView(appContext).apply {
                        clearCache(true)
                        destroy()
                    }
                }
            }
            AppLog.i(TAG, "Reader WebView cache and pooled shell reset")
            if (!poolWarmupDisabled) {
                schedulePooledWebViewCreation(appContext)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) reset.run() else mainHandler.post(reset)
    }

    fun syncSettingsToPooledShell(context: Context) {
        val entry = pooledShell ?: return
        if (!entry.isInitReady) return
        dispatchStyleSyncToPooledShell(context.applicationContext, entry, forceInitial = false)
    }

    private fun dispatchStyleSyncToPooledShell(
        appContext: Context,
        entry: PooledShellEntry,
        forceInitial: Boolean,
    ) {
        ioScope.launch {
            val settings = AppDataRegistry.readingSettingsStore(appContext).settingsState.value
            val customCss = ReaderResourceStorage.readCustomCss(appContext)
            val systemIsDark = (appContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val colors = settings.resolveColors(systemIsDark)
            val resolvedLayout = if (settings.writingMode == WritingMode.VerticalRtl) {
                ResolvedWritingLayout(WritingDirection.VerticalRl, ReadingProgression.Rtl)
            } else {
                ResolvedWritingLayout.HORIZONTAL_LTR
            }
            val targetSnapshot = WarmedShellStyleSnapshot(
                customCssTimestamp = settings.customCssTimestamp,
                chineseConversion = settings.chineseConversion,
                paletteCommand = EpubSliceMapper.createPaletteCommand(
                    bgHex = colors.background.toRgbHex(),
                    fgHex = colors.onBackground.toRgbHex(),
                    isDark = colors.isDark,
                    darkImageMode = settings.darkImageMode,
                ),
                typographyCommand = EpubSliceMapper.createTypographyCommand(settings, READER_VIRTUAL_ORIGIN),
                pageModeCommand = EpubSliceMapper.createPageModeCommand(settings, resolvedLayout),
                gesturesCommand = EpubSliceMapper.createGesturesCommand(settings),
            )
            mainHandler.post {
                if (pooledShell !== entry || !entry.isInitReady) return@post
                val prev = entry.warmedStyleSnapshot
                if (!forceInitial && prev == targetSnapshot) return@post
                val commands = targetSnapshot.diffCommandsFrom(prev, force = false) { customCss }
                for (command in commands) {
                    WebBridgeCommander.sendCommand(entry.webView, command)
                }
                entry.warmedStyleSnapshot = targetSnapshot
            }
        }
    }

    private fun createPoolBridgeHandler(
        appContext: Context,
        entryHolder: Array<PooledShellEntry?>,
    ): WebBridgeHandler = WebBridgeHandler(onEvent = { event ->
        if (event is ReaderOutboundEvent.InitReady) {
            val entry = entryHolder[0] ?: return@WebBridgeHandler
            entry.isInitReady = true
            if (pooledShell === entry && entry.warmedStyleSnapshot == null) {
                dispatchStyleSyncToPooledShell(appContext, entry, forceInitial = true)
            }
        }
    })

    private fun destroyWebView(webView: ReaderWebView, bridgeRouter: ReaderBridgeRouter) {
        bridgeRouter.delegate = null
        webView.stopLoading()
        webView.webChromeClient = null
        webView.webViewClient = blankWebViewClient
        webView.removeAllViews()
        webView.destroy()
    }

    private fun createPooledWebViewNow(appContext: Context) {
        if (poolWarmupDisabled || pooledShell != null) return
        runCatching {
            val entryHolder = arrayOfNulls<PooledShellEntry>(1)
            val poolHandler = createPoolBridgeHandler(appContext, entryHolder)
            val router = ReaderBridgeRouter(poolHandler)
            val webView = createConfiguredWebView(MutableContextWrapper(appContext), router)
            val metrics = appContext.resources.displayMetrics
            if (metrics.widthPixels > 0 && metrics.heightPixels > 0) {
                webView.measure(
                    View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY),
                )
                webView.layout(0, 0, metrics.widthPixels, metrics.heightPixels)
            }
            val entry = PooledShellEntry(webView, router, poolHandler)
            entryHolder[0] = entry
            webView.webViewClient = createPoolWebViewClient(appContext, entry)
            pooledShell = entry
            webView.loadUrl(ReaderAssetCache.SHELL_URL)
        }
    }

    private fun schedulePooledWebViewCreation(appContext: Context) {
        if (poolWarmupDisabled) return
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { schedulePooledWebViewCreation(appContext) }
            return
        }
        if (poolWarmupDisabled || pooledShell != null || isIdleShellScheduled) return
        isIdleShellScheduled = true
        Looper.myQueue().addIdleHandler {
            isIdleShellScheduled = false
            createPooledWebViewNow(appContext)
            false
        }
    }

    private fun createPoolWebViewClient(
        appContext: Context,
        entry: PooledShellEntry,
    ): WebViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true

        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse {
            val url = request?.url?.toString()
            if (!ReaderAssetCache.isReaderVirtualOrigin(url)) {
                return ReaderAssetCache.createForbiddenResponse()
            }
            return ReaderAssetCache.provideGlobalAsset(appContext, url)
                ?: ReaderAssetCache.createNotFoundResponse()
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            if (url?.substringBefore('#') == ReaderAssetCache.SHELL_URL) {
                entry.isPageFinished = true
            }
        }

        override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
            recordRenderProcessCrash()
            AppLog.w(TAG, "Idle pooled shell render process gone (didCrash=${detail?.didCrash()})")
            if (pooledShell === entry) pooledShell = null
            entry.poolBridgeHandler.deactivate()
            entry.bridgeRouter.delegate = null
            (view?.parent as? ViewGroup)?.removeView(view)
            view?.destroy()
            mainHandler.post { schedulePooledWebViewCreation(appContext) }
            return true
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createConfiguredWebView(
        context: Context,
        bridgeRouter: ReaderBridgeRouter,
    ): ReaderWebView = ReaderWebView(context).apply {
        val debuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (debuggable || webViewDebuggingRequested) {
            WebView.setWebContentsDebuggingEnabled(true)
            hasAppliedWebViewDebugging = true
        }
        setBackgroundColor(Color.TRANSPARENT)
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setGeolocationEnabled(false)
            useWideViewPort = false
            loadWithOverviewMode = false
            cacheMode = WebSettings.LOAD_DEFAULT
            textZoom = 100
        }
        addJavascriptInterface(bridgeRouter, "ReaderBridge")
    }
}
