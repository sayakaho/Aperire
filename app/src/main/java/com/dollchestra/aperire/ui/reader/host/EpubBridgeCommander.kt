package com.dollchestra.aperire.ui.reader.host

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.WebView
import com.dollchestra.aperire.domain.reader.protocol.ReaderInboundCommand
import com.dollchestra.aperire.domain.reader.protocol.ReaderJson

/**
 * 原生向 Web Reader 下发控制指令的执行器（Inbound Bridge Commander）。
 *
 * 承担职责：
 * 将领域层强类型入站指令（[ReaderInboundCommand]）序列化为规范 JSON 结构，
 * 作为 JavaScript 对象字面量直接注入至 `window.onReaderCommand`，彻底消除二次字符串转义与二次解析开销。
 * 具备主线程调度安全保证：若在后台线程调用，自动路由至 [Looper.getMainLooper] 主线程异步执行。
 */
object EpubBridgeCommander {
    private const val TAG = "EpubBridgeCommander"

    /**
     * 向目标 WebView 注入执行强类型控制指令。
     */
    fun sendCommand(webView: WebView?, command: ReaderInboundCommand) {
        if (webView == null) return
        val run = Runnable {
            runCatching {
                val json = ReaderJson.encodeToString(ReaderInboundCommand.serializer(), command)
                val script = "if (typeof window !== 'undefined' && window.onReaderCommand) { window.onReaderCommand($json); }"
                webView.evaluateJavascript(script, null)
            }.onFailure { e ->
                runCatching {
                    Log.w(TAG, "Failed to send command ${command::class.simpleName} to WebView: ${e.message}", e)
                }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            run.run()
        } else {
            Handler(Looper.getMainLooper()).post(run)
        }
    }
}
