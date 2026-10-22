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
 * EPUB 富文本阅读器 WebView 单实例预热与生命周期复用池。
 *
 * 承担职责：
 * 1. 动态上下文转接：通过 [MutableContextWrapper] 在闲置期持有 ApplicationContext，在使用期切换为 Activity Context，
 *    确保长按菜单拥有完整 WindowToken 同时彻底杜绝 Activity 内存泄漏；
 * 2. 内核预构建加速：在应用启动或空闲阶段预加载空白页驱动 Chromium Blink 渲染树与 V8 堆栈预热，消除冷启动 JIT 停顿；
 * 3. 干净回收与状态重置：在归还时解绑 JS 接口、清空导航历史与焦点，执行状态重置。
 * 边界声明：不持有图书数据模型，不管理阅读排版进度。
 *
 * 属于单例进程级对象（`object`）。所有获取、回收与销毁操作均严格限定在 Android 主线程执行（`@MainThread`）。
 */
object EpubWebViewPool {

    private var pooledInstance: ReaderWebView? = null

    /**
     * 在空闲期预热并实例化底层 WebView 内核。
     */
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

    /**
     * 从复用池获取预热完成的 [ReaderWebView]，或在池空时即时创建新实例。
     */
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

    /**
     * 回收正在使用的 [ReaderWebView] 实例至复用池。
     *
     * 断开父视图关联、清除历史、重置过卷物理状态、解除 JS 桥接，并将 Context 切换回 ApplicationContext。
     */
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

    /**
     * 销毁池内暂存的 WebView 实例并释放 Chromium 底层进程资源。
     */
    @MainThread
    fun destroyAll() {
        pooledInstance?.let { webView ->
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.stopLoading()
            webView.destroy()
        }
        pooledInstance = null
    }

    /**
     * 响应系统内存修剪事件，当系统处于内存紧张或应用退至后台时释放预热的 WebView。
     */
    @MainThread
    fun onTrimMemory(level: Int) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
        ) {
            destroyAll()
        }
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
