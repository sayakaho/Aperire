package com.dollchestra.aperire.ui.reader.host

import android.content.Context
import android.content.MutableContextWrapper
import android.content.pm.ApplicationInfo
import android.view.View
import android.view.ViewGroup
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.MainThread

/**
 * EPUB 阅读器 WebView 单实例预热复用池
 *
 * 核心设计：
 * 1. 使用 [MutableContextWrapper] 动态管理 Context，预热与闲置时持有 ApplicationContext，使用时切换为 Activity Context，
 *    彻底兼顾长按文本菜单/弹窗所需的 WindowToken 与零内存泄漏；
 * 2. 启动后空闲时预构建 Chromium 内核、GPU 上下文与 V8 堆栈，消除开书时的 200~400ms 冷启动与 JIT 锁争抢；
 * 3. 严格的回收状态重置（State Resetting），切书无残留。
 */
object EpubWebViewPool {

    private var pooledInstance: ReaderWebView? = null

    @MainThread
    fun warmup(context: Context) {
        if (pooledInstance != null) return
        val appContext = context.applicationContext
        val wrapper = MutableContextWrapper(appContext)
        val webView = createConfiguredWebView(wrapper)
        // 预载空白页以彻底驱动 Chromium 内核、Blink 布局树与 V8 Isolate 就绪
        webView.loadUrl("about:blank")
        pooledInstance = webView
    }

    @MainThread
    fun acquire(context: Context): ReaderWebView {
        val instance = pooledInstance
        return if (instance != null) {
            pooledInstance = null
            (instance.context as? MutableContextWrapper)?.baseContext = context
            (instance.parent as? ViewGroup)?.removeView(instance)
            instance.stopLoading()
            instance
        } else {
            val wrapper = MutableContextWrapper(context)
            createConfiguredWebView(wrapper)
        }
    }

    @MainThread
    fun recycle(webView: ReaderWebView) {
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.resetOverscrollState()
        webView.stopLoading()
        webView.loadUrl("about:blank")
        webView.clearHistory()
        webView.removeJavascriptInterface("ReaderBridge")
        webView.webChromeClient = null
        webView.webViewClient = WebViewClient()

        // 清除焦点，隐藏文本选择 ActionMode 浮层，防止 WindowToken 泄漏
        webView.clearFocus()
        
        // 断开 Activity 引用，防止内存泄漏
        (webView.context as? MutableContextWrapper)?.baseContext = webView.context.applicationContext

        if (pooledInstance == null) {
            pooledInstance = webView
        } else if (pooledInstance !== webView) {
            webView.destroy()
        }
    }

    @MainThread
    fun destroyAll() {
        pooledInstance?.let { webView ->
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.stopLoading()
            webView.destroy()
        }
        pooledInstance = null
    }

    private fun createConfiguredWebView(context: Context): ReaderWebView {
        return ReaderWebView(context).apply {
            if ((context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
                WebView.setWebContentsDebuggingEnabled(true)
            }
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER

            val webSettings = this.settings
            webSettings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                useWideViewPort = false
                loadWithOverviewMode = false
                cacheMode = WebSettings.LOAD_DEFAULT
                textZoom = 100 // 禁用系统无障碍字体自动暴力缩放，由 reader-theme 严格接管
            }
        }
    }
}
