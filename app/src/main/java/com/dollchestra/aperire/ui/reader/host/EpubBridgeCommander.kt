package com.dollchestra.aperire.ui.reader.host

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.WebView
import com.dollchestra.aperire.domain.model.reader.ReaderInboundCommand
import com.dollchestra.aperire.domain.model.reader.ReaderJson
import org.json.JSONObject

/**
 * 原生向 Web Reader 下发控制指令的执行器（Inbound Bridge Commander）。
 *
 * 承担职责：
 * 将领域层强类型入站指令（[ReaderInboundCommand]）序列化为 JSON 字符串，
 * 安全转义后通过 [WebView.evaluateJavascript] 注入至 Web Reader 内部挂载的 `window.onReaderCommand` 或备用排队池中。
 * 边界声明：不负责接收 Web 端主动回传的事件。
 *
 * 属于 UI Host 跨端通信层静态单例工具（`object`）。
 * 具备主线程调度安全保证：若在后台线程调用，自动路由至 [Looper.getMainLooper] 主线程异步执行。
 */
object EpubBridgeCommander {
    private const val TAG = "EpubBridgeCommander"

    /**
     * 向目标 WebView 注入执行强类型控制指令。
     *
     * @param webView 承载阅读器的 WebView 实例；为 null 时安全忽略
     * @param command 待下发的领域层入站指令 [ReaderInboundCommand]
     */
    fun sendCommand(webView: WebView?, command: ReaderInboundCommand) {
        if (webView == null) return
        val run = Runnable {
            runCatching {
                val json = ReaderJson.encodeToString(command)
                val quoted = JSONObject.quote(json)
                val script = """
                    if (window.onReaderCommand) {
                        window.onReaderCommand($quoted);
                    } else {
                        window.__mr_queue = window.__mr_queue || [];
                        window.__mr_queue.push($quoted);
                    }
                """.trimIndent()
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

