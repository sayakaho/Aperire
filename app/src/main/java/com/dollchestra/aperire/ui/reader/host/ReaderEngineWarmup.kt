package com.dollchestra.aperire.ui.reader.host

import android.content.Context
import android.os.Looper
import android.webkit.WebView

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
 * 阅读器 Chromium 渲染引擎闲时预热器。
 *
 * 在主线程空闲时段（IdleHandler）静默触发一次轻量级 WebView 实例化与销毁，
 * 提前触发 libwebviewchromium.so 动态库加载、Chromium 沙盒进程与 IPC 通道拉起及 V8 堆内存分配，
 * 并将阅读器核心静态 Assets 与自定义字体头部预读入内存和系统 PageCache。
 */
object ReaderEngineWarmup {
    private var isWarmed = false

    fun warmupOnIdle(context: Context) {
        if (isWarmed) return
        Looper.myQueue().addIdleHandler {
            if (!isWarmed) {
                runCatching {
                    WebView(context.applicationContext).destroy()
                }
                ReaderAssetCache.warmup(context.applicationContext)
                warmupCustomFontsPageCache(context.applicationContext)
                isWarmed = true
            }
            false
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
