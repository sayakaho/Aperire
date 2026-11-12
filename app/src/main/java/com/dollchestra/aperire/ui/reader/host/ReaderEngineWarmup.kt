package com.dollchestra.aperire.ui.reader.host

import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.dollchestra.aperire.data.AppDataRegistry
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 阅读器全局核心静态资源常驻缓存。
 */
object ReaderAssetCache {
    @Volatile
    private var themeCssBytes: ByteArray? = null
    @Volatile
    private var bridgeJsBytes: ByteArray? = null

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

    fun warmup(context: Context) {
        getThemeCssBytes(context)
        getBridgeJsBytes(context)
    }

    private fun readAsset(context: Context, path: String): ByteArray {
        return runCatching {
            context.assets.open(path).use { it.readBytes() }
        }.getOrDefault(ByteArray(0))
    }
}

/**
 * 阅读器 Chromium 渲染引擎预热、单实例 WebView 复用池及开书按需预加载调度中心。
 */
object ReaderEngineWarmup {
    private const val PREWARM_DEDUP_WINDOW_MS = 1500L

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val blankWebViewClient = WebViewClient()

    @Volatile
    private var isStaticWarmed = false
    private var isIdleWebViewScheduled = false
    private var pooledWebView: ReaderWebView? = null

    private val inFlightPrewarms = ConcurrentHashMap<Long, Job>()
    private val lastPrewarmTimestamps = ConcurrentHashMap<Long, Long>()

    fun warmupOnIdle(context: Context) {
        val appContext = context.applicationContext
        if (!isStaticWarmed) {
            isStaticWarmed = true
            ioScope.launch {
                ReaderAssetCache.warmup(appContext)
                warmupCustomFontsPageCache(appContext)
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

        val now = SystemClock.elapsedRealtime()
        val lastRun = lastPrewarmTimestamps[bookId] ?: 0L
        if (now - lastRun < PREWARM_DEDUP_WINDOW_MS && inFlightPrewarms[bookId]?.isActive != true) {
            return
        }
        if (inFlightPrewarms[bookId]?.isActive == true) return
        lastPrewarmTimestamps[bookId] = now

        val job = ioScope.launch {
            try {
                ReaderAssetCache.warmup(appContext)
                val libraryService = AppDataRegistry.bookLibraryService(appContext)
                val repository = AppDataRegistry.bookRepository(appContext)
                val book = libraryService.ensureFreshBook(bookId)
                repository.getChapters(bookId)
                repository.getProgress(bookId)
                if (isOpeningAsCover && book != null) {
                    val metrics = appContext.resources.displayMetrics
                    val reqWidth = metrics.widthPixels.coerceAtLeast(720)
                    val reqHeight = metrics.heightPixels.coerceAtLeast(1280)
                    repository.loadCoverBitmaps(bookId, reqWidth, reqHeight)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
            }
        }
        inFlightPrewarms[bookId] = job
        job.invokeOnCompletion {
            inFlightPrewarms.remove(bookId, job)
        }
    }

    fun acquireWebView(context: Context): ReaderWebView {
        val pooled = pooledWebView
        if (pooled != null) {
            pooledWebView = null
            (pooled.context as? MutableContextWrapper)?.baseContext = context
            return pooled
        }
        return createConfiguredWebView(MutableContextWrapper(context))
    }

    fun releaseWebView(webView: ReaderWebView, crashed: Boolean) {
        webView.resetOverscrollState()
        webView.removeJavascriptInterface("ReaderBridge")
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.stopLoading()
        webView.webChromeClient = null
        webView.webViewClient = blankWebViewClient
        webView.loadUrl("about:blank")
        webView.clearHistory()

        val appContext = webView.context.applicationContext
        (webView.context as? MutableContextWrapper)?.baseContext = appContext

        if (!crashed && pooledWebView == null) {
            pooledWebView = webView
        } else {
            webView.removeAllViews()
            webView.destroy()
            if (pooledWebView == null) {
                schedulePooledWebViewCreation(appContext)
            }
        }
    }

    private fun schedulePooledWebViewCreation(appContext: Context) {
        if (pooledWebView != null || isIdleWebViewScheduled) return
        if (Looper.myLooper() != Looper.getMainLooper()) return
        isIdleWebViewScheduled = true
        Looper.myQueue().addIdleHandler {
            isIdleWebViewScheduled = false
            if (pooledWebView == null) {
                runCatching {
                    pooledWebView = createConfiguredWebView(MutableContextWrapper(appContext))
                }
            }
            false
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createConfiguredWebView(context: Context): ReaderWebView {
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
        }
    }

    private fun warmupCustomFontsPageCache(context: Context) {
        runCatching {
            val fontsDir = context.filesDir.resolve("fonts")
            if (fontsDir.exists() && fontsDir.isDirectory) {
                val fontFiles = fontsDir.listFiles()?.filter { it.isFile } ?: return
                val buf = ByteArray(65536)
                for (file in fontFiles) {
                    file.inputStream().use { it.read(buf, 0, buf.size) }
                }
            }
        }
    }
}
