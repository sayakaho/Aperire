package com.dollchestra.aperire.ui.reader.host

import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.dollchestra.aperire.domain.model.Chapter
import com.dollchestra.aperire.domain.reader.math.ReaderPathMath

/**
 * 极薄的 Android Framework 适配器，
 * 将网络拦截委托给 EpubAssetProvider，并将页内链接与章节跳转委托给领域层寻址算法 [ReaderPathMath]。
 */
class EpubWebViewClient(
    private val virtualDomain: String,
    private val chaptersProvider: () -> List<Chapter>,
    private val assetProvider: EpubAssetProvider,
    var onSelectChapter: ((Int) -> Unit)? = null,
    var onPageFinished: ((view: WebView?, url: String?) -> Unit)? = null
) : WebViewClient() {

    private val mainHandler = Handler(Looper.getMainLooper())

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
        return assetProvider.provideAsset(request?.url?.toString())
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        onPageFinished?.invoke(view, url)
    }
}
