package com.dollchestra.aperire.ui.reader.host

import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.dollchestra.aperire.domain.model.book.Chapter
import com.dollchestra.aperire.domain.reader.math.ReaderPathMath

/**
 * EPUB 阅读器专用 WebViewClient 资源拦截与链接路由适配器。
 *
 * 承担职责：
 * 1. 虚拟域名拦截：将 `https://book-{uuid}.epub.local/` 下的各类资源请求委托给 [assetProvider] 处理；
 * 2. 内部超链接拦截：在 [shouldOverrideUrlLoading] 中拦截相对路径或页内锚点点击，交由 [ReaderPathMath] 解析并派发 [onSelectChapter]；
 * 3. 页面渲染完毕通知：在 [onPageFinished] 触发外部通知。
 * 边界声明：不负责解压原始文件流，不直接修改 DOM。
 *
 * 属于 UI Host 层适配组件，生命周期依附于 [ReaderWebView] 的装配。
 * 资源拦截（[shouldInterceptRequest]）在 Chromium 网络线程并发执行；超链接跳转与页面完成回调派发至主线程 [mainHandler]。
 */
class EpubWebViewClient(
    private val virtualDomain: String,
    private val chaptersProvider: () -> List<Chapter>,
    private val assetProvider: EpubAssetProvider,
    var onSelectChapter: ((Int) -> Unit)? = null,
    var onPageFinished: ((view: WebView?, url: String?) -> Unit)? = null,
    var onRenderProcessCrashed: ((didCrash: Boolean) -> Unit)? = null
) : WebViewClient() {

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onRenderProcessGone(view: WebView?, detail: android.webkit.RenderProcessGoneDetail?): Boolean {
        val didCrash = detail?.didCrash() ?: true
        android.util.Log.e("EpubWebViewClient", "Chromium render process gone (didCrash=$didCrash), self-healing initiated")
        (view?.parent as? android.view.ViewGroup)?.removeView(view)
        view?.destroy()
        mainHandler.post {
            onRenderProcessCrashed?.invoke(didCrash)
        }
        return true
    }

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val url = request?.url?.toString() ?: return false
        if (url.startsWith(virtualDomain)) {
            val rawPath = url.removePrefix(virtualDomain)
            val matchedChapter = ReaderPathMath.findChapterByPathOrAnchor(chaptersProvider(), rawPath)

            if (matchedChapter != null) {
                mainHandler.post {
                    onSelectChapter?.invoke(matchedChapter.index)
                }
                return true
            }
        }
        return false
    }

    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?
    ): WebResourceResponse? {
        return assetProvider.provideAsset(
            request?.url?.toString(),
            isForMainFrame = request?.isForMainFrame ?: true,
            requestHeaders = request?.requestHeaders
        )
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        onPageFinished?.invoke(view, url)
    }
}
