package com.dollchestra.aperire.ui.reader.engine

import android.annotation.SuppressLint
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.MutableContextWrapper
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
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
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.storage.ReaderResourceStorage
import com.dollchestra.aperire.domain.reader.READER_FONTS_PREFIX
import com.dollchestra.aperire.domain.reader.READER_INTERNAL_PREFIX
import com.dollchestra.aperire.domain.reader.READER_VIRTUAL_ORIGIN
import com.dollchestra.aperire.domain.reader.ReaderInboundCommand
import com.dollchestra.aperire.domain.reader.ReaderOutboundEvent
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.CRC32
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 阅读器全局核心静态资源与 App Shell 缓存。
 *
 * 通过单次内容指纹 [assetVersion] 对静态 CSS/JS 签名并下发长效不可变缓存头，
 * 使 Chromium HTTP 与 V8 字节码缓存在多本书之间永久复用。
 */
object ReaderAssetCache {
    const val SHELL_URL: String = "${READER_VIRTUAL_ORIGIN}${READER_INTERNAL_PREFIX}shell.html"

    @Volatile
    private var themeCssBytes: ByteArray? = null
    @Volatile
    private var bridgeJsBytes: ByteArray? = null
    @Volatile
    private var assetVersion: String? = null
    @Volatile
    private var shellHtmlBytes: ByteArray? = null

    fun getThemeCssBytes(context: Context): ByteArray {
        return themeCssBytes ?: synchronized(this) {
            themeCssBytes ?: readAsset(context, "reader/reader-theme.css").also { themeCssBytes = it }
        }
    }

    fun getBridgeJsBytes(context: Context): ByteArray {
        return bridgeJsBytes ?: synchronized(this) {
            bridgeJsBytes ?: readAsset(context, "reader/reader-bridge.js").also { bridgeJsBytes = it }
        }
    }

    fun getAssetVersion(context: Context): String {
        return assetVersion ?: synchronized(this) {
            assetVersion ?: computeAssetVersion(
                getThemeCssBytes(context),
                getBridgeJsBytes(context)
            ).also { assetVersion = it }
        }
    }

    fun getShellHtmlBytes(context: Context): ByteArray {
        return shellHtmlBytes ?: synchronized(this) {
            shellHtmlBytes ?: buildShellHtml(getAssetVersion(context)).toByteArray(Charsets.UTF_8)
                .also { shellHtmlBytes = it }
        }
    }

    fun warmup(context: Context) {
        getShellHtmlBytes(context)
    }

    fun provideGlobalAsset(context: Context, url: String?): WebResourceResponse? {
        val reqUrl = url ?: return null
        if (!reqUrl.startsWith(READER_VIRTUAL_ORIGIN, ignoreCase = true)) return null

        val rawRelPath = reqUrl.substring(READER_VIRTUAL_ORIGIN.length).substringBefore('?').substringBefore('#')
        val relPath = Uri.decode(rawRelPath) ?: rawRelPath

        if (relPath == "${READER_INTERNAL_PREFIX}shell.html") {
            val bytes = getShellHtmlBytes(context)
            return WebResourceResponse("text/html", "UTF-8", ByteArrayInputStream(bytes)).apply {
                setStatusCodeAndReasonPhrase(200, "OK")
                responseHeaders = mapOf(
                    "Content-Length" to bytes.size.toString(),
                    "Cache-Control" to "no-cache",
                    "Access-Control-Allow-Origin" to "*"
                )
            }
        }

        if (relPath.startsWith(READER_INTERNAL_PREFIX)) {
            val suffix = relPath.substring(READER_INTERNAL_PREFIX.length)
            if (suffix.endsWith("/theme.css")) {
                val bytes = getThemeCssBytes(context)
                return WebResourceResponse("text/css", "UTF-8", ByteArrayInputStream(bytes)).apply {
                    setStatusCodeAndReasonPhrase(200, "OK")
                    responseHeaders = mapOf(
                        "Content-Length" to bytes.size.toString(),
                        "Cache-Control" to IMMUTABLE_CACHE_CONTROL,
                        "Access-Control-Allow-Origin" to "*"
                    )
                }
            }
            if (suffix.endsWith("/bridge.js")) {
                val bytes = getBridgeJsBytes(context)
                return WebResourceResponse("application/javascript", "UTF-8", ByteArrayInputStream(bytes)).apply {
                    setStatusCodeAndReasonPhrase(200, "OK")
                    responseHeaders = mapOf(
                        "Content-Length" to bytes.size.toString(),
                        "Cache-Control" to IMMUTABLE_CACHE_CONTROL,
                        "Access-Control-Allow-Origin" to "*"
                    )
                }
            }
        }

        if (relPath.startsWith(READER_FONTS_PREFIX)) {
            val fontFileName = relPath.substringAfter(READER_FONTS_PREFIX)
            val fontFile = ReaderResourceStorage.resolveFontFile(context, fontFileName)
            if (fontFile.exists() && fontFile.isFile) {
                val mimeType = when {
                    fontFileName.endsWith(".otf", ignoreCase = true) -> "font/otf"
                    fontFileName.endsWith(".woff2", ignoreCase = true) -> "font/woff2"
                    fontFileName.endsWith(".woff", ignoreCase = true) -> "font/woff"
                    else -> "font/ttf"
                }
                return WebResourceResponse(mimeType, null, fontFile.inputStream()).apply {
                    setStatusCodeAndReasonPhrase(200, "OK")
                    responseHeaders = mapOf(
                        "Access-Control-Allow-Origin" to "*",
                        "Cache-Control" to IMMUTABLE_CACHE_CONTROL
                    )
                }
            }
            return createNotFoundResponse()
        }

        return null
    }

    internal fun createNotFoundResponse(): WebResourceResponse {
        return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0))).apply {
            setStatusCodeAndReasonPhrase(404, "Not Found")
            responseHeaders = mapOf(
                "Access-Control-Allow-Origin" to "*",
                "Cache-Control" to "no-cache"
            )
        }
    }

    private fun computeAssetVersion(themeBytes: ByteArray, bridgeBytes: ByteArray): String {
        val crc = CRC32()
        crc.update(themeBytes)
        crc.update(bridgeBytes)
        return java.lang.Long.toHexString(crc.value)
    }

    private fun buildShellHtml(version: String): String {
        return """
            <!DOCTYPE html>
            <html>
            <head>
            <meta charset="utf-8"/>
            <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no"/>
            <style id="mr-custom-fonts"></style>
            <link rel="stylesheet" type="text/css" href="/${READER_INTERNAL_PREFIX}v$version/theme.css"/>
            <style id="mr-chapter-style"></style>
            <style id="mr-custom-css"></style>
            <script src="/${READER_INTERNAL_PREFIX}v$version/bridge.js" defer></script>
            </head>
            <body></body>
            </html>
        """.trimIndent()
    }

    private fun readAsset(context: Context, path: String): ByteArray {
        return runCatching {
            context.assets.open(path).use { it.readBytes() }
        }.getOrDefault(ByteArray(0))
    }

    private const val IMMUTABLE_CACHE_CONTROL = "public, max-age=31536000, immutable"
}

/**
 * 永久绑定于 WebView 实例的 JS Bridge 路由代理。
 *
 * Android WebView 的 `addJavascriptInterface` 仅在文档导航创建 V8 上下文时注入；
 * 借助该稳定路由器切换底层 [delegate]，跨书复用 App Shell 时无需重载页面或重注接口。
 */
class ReaderBridgeRouter(
    @Volatile var delegate: WebBridgeHandler? = null
) {
    @JavascriptInterface
    fun onNativeEvent(type: String, payloadJson: String?) {
        delegate?.onNativeEvent(type, payloadJson)
    }
}

data class AcquiredReaderWebView(
    val webView: ReaderWebView,
    val bridgeRouter: ReaderBridgeRouter,
    val isPageFinished: Boolean,
    val isInitReady: Boolean,
    val isShellLoading: Boolean
)

object ReaderEngineWarmup {
    private const val TAG = "ReaderEngineWarmup"

    private class PooledShellEntry(
        val webView: ReaderWebView,
        val bridgeRouter: ReaderBridgeRouter,
        val poolBridgeHandler: WebBridgeHandler,
        @Volatile var isPageFinished: Boolean = false,
        @Volatile var isInitReady: Boolean = false
    )

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val blankWebViewClient = WebViewClient()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var isStaticWarmed = false
    private var isIdleShellScheduled = false
    private var pooledShell: PooledShellEntry? = null

    private val inFlightPrewarms = ConcurrentHashMap<Long, Job>()

    fun warmupOnIdle(context: Context) {
        val appContext = context.applicationContext
        if (!isStaticWarmed) {
            isStaticWarmed = true
            ioScope.launch {
                ReaderAssetCache.warmup(appContext)
                ReaderResourceStorage.warmupFontFiles(appContext)
            }
        }
        schedulePooledWebViewCreation(appContext)
    }

    fun prewarmBook(
        context: Context,
        bookId: Long,
        isOpeningAsCover: Boolean,
    ) {
        if (bookId <= 0L) return
        val appContext = context.applicationContext
        schedulePooledWebViewCreation(appContext)

        if (inFlightPrewarms[bookId]?.isActive == true) return

        val job = ioScope.launch {
            try {
                ReaderAssetCache.warmup(appContext)
                val libraryService = AppDataRegistry.bookLibraryService(appContext)
                val repository = AppDataRegistry.bookRepository(appContext)
                val book = libraryService.ensureFreshBook(bookId)
                val chapters = repository.getChapters(bookId)
                val progress = repository.getProgress(bookId)
                if (isOpeningAsCover && book != null) {
                    val metrics = appContext.resources.displayMetrics
                    val reqWidth = metrics.widthPixels.coerceAtLeast(720)
                    val reqHeight = metrics.heightPixels.coerceAtLeast(1280)
                    repository.loadCoverBitmaps(bookId, reqWidth, reqHeight)
                }
                if (book != null && chapters.isNotEmpty() &&
                    BookFormat.fromExtension(book.format) != null
                ) {
                    val targetIdx = (progress?.resumeChapterIndex ?: 0).coerceIn(0, chapters.lastIndex)
                    val minContentIdx = ReaderSeekMath.resolveMinChapterIndex(chapters)
                    val targetIndices = buildList {
                        add(targetIdx)
                        if (isOpeningAsCover && targetIdx < minContentIdx && minContentIdx in chapters.indices) {
                            add(minContentIdx)
                        }
                    }
                    BookSessionPool.prewarmChapters(appContext, book, chapters, targetIndices)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Prewarm failed for bookId=$bookId: ${e.message}")
            }
        }
        inFlightPrewarms[bookId] = job
        job.invokeOnCompletion {
            inFlightPrewarms.remove(bookId, job)
        }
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
                isShellLoading = true
            )
        }
        val router = ReaderBridgeRouter(activeHandler)
        val webView = createConfiguredWebView(MutableContextWrapper(context), router)
        return AcquiredReaderWebView(
            webView = webView,
            bridgeRouter = router,
            isPageFinished = false,
            isInitReady = false,
            isShellLoading = false
        )
    }

    fun releaseWebView(
        acquired: AcquiredReaderWebView,
        crashed: Boolean,
        shellReadyNow: Boolean
    ) {
        val webView = acquired.webView
        webView.resetOverscrollState()
        (webView.parent as? ViewGroup)?.removeView(webView)
        val appContext = webView.context.applicationContext

        if (!crashed && pooledShell == null && (shellReadyNow || acquired.isShellLoading)) {
            WebBridgeCommander.sendCommand(webView, ReaderInboundCommand.ResetStage)
            val entryHolder = arrayOfNulls<PooledShellEntry>(1)
            val newPoolHandler = WebBridgeHandler(onEvent = { event ->
                if (event is ReaderOutboundEvent.InitReady) {
                    entryHolder[0]?.isInitReady = true
                }
            })
            val entry = PooledShellEntry(
                webView = webView,
                bridgeRouter = acquired.bridgeRouter,
                poolBridgeHandler = newPoolHandler,
                isPageFinished = shellReadyNow || acquired.isPageFinished,
                isInitReady = shellReadyNow || acquired.isInitReady
            )
            entryHolder[0] = entry
            acquired.bridgeRouter.delegate = newPoolHandler
            webView.webChromeClient = null
            webView.webViewClient = createPoolWebViewClient(appContext, entry)
            webView.clearHistory()
            (webView.context as? MutableContextWrapper)?.baseContext = appContext
            pooledShell = entry
        } else {
            acquired.bridgeRouter.delegate = null
            webView.stopLoading()
            webView.webChromeClient = null
            webView.webViewClient = blankWebViewClient
            webView.removeAllViews()
            webView.destroy()
            if (pooledShell == null) {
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
                entry.bridgeRouter.delegate = null
                entry.webView.stopLoading()
                entry.webView.webChromeClient = null
                entry.webView.webViewClient = blankWebViewClient
                entry.webView.removeAllViews()
                entry.webView.destroy()
            }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                dispose.run()
            } else {
                mainHandler.post(dispose)
            }
        }
    }

    private fun schedulePooledWebViewCreation(appContext: Context) {
        if (pooledShell != null || isIdleShellScheduled) return
        if (Looper.myLooper() != Looper.getMainLooper()) return
        isIdleShellScheduled = true
        Looper.myQueue().addIdleHandler {
            isIdleShellScheduled = false
            if (pooledShell == null) {
                runCatching {
                    val entryHolder = arrayOfNulls<PooledShellEntry>(1)
                    val poolHandler = WebBridgeHandler(onEvent = { event ->
                        if (event is ReaderOutboundEvent.InitReady) {
                            entryHolder[0]?.isInitReady = true
                        }
                    })
                    val router = ReaderBridgeRouter(poolHandler)
                    val webView = createConfiguredWebView(MutableContextWrapper(appContext), router)
                    val entry = PooledShellEntry(webView, router, poolHandler)
                    entryHolder[0] = entry
                    webView.webViewClient = createPoolWebViewClient(appContext, entry)
                    pooledShell = entry
                    webView.loadUrl(ReaderAssetCache.SHELL_URL)
                }
            }
            false
        }
    }

    private fun createPoolWebViewClient(
        appContext: Context,
        entry: PooledShellEntry
    ): WebViewClient = object : WebViewClient() {
        override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?
        ): WebResourceResponse? {
            val url = request?.url?.toString()
            return ReaderAssetCache.provideGlobalAsset(appContext, url)
                ?: if (url?.startsWith(READER_VIRTUAL_ORIGIN, ignoreCase = true) == true) {
                    ReaderAssetCache.createNotFoundResponse()
                } else {
                    null
                }
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            if (url?.substringBefore('#') == ReaderAssetCache.SHELL_URL) {
                entry.isPageFinished = true
            }
        }

        override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
            Log.w(TAG, "Idle pooled shell render process gone (didCrash=${detail?.didCrash()})")
            if (pooledShell === entry) {
                pooledShell = null
            }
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
        bridgeRouter: ReaderBridgeRouter
    ): ReaderWebView {
        return ReaderWebView(context).apply {
            if ((context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
                WebView.setWebContentsDebuggingEnabled(true)
            }
            setBackgroundColor(Color.TRANSPARENT)
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                useWideViewPort = false
                loadWithOverviewMode = false
                cacheMode = WebSettings.LOAD_DEFAULT
                textZoom = 100
            }

            addJavascriptInterface(bridgeRouter, "ReaderBridge")
        }
    }
}
