package com.dollchestra.aperire.ui.reader.host

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.WebView
import com.dollchestra.aperire.domain.model.reader.ReaderInboundCommand
import com.dollchestra.aperire.domain.model.reader.ReaderJson
import org.json.JSONObject

/**
 * 封装 Native 向 Web Reader 下发强类型指令的执行器
 */
object EpubBridgeCommander {
    private const val TAG = "EpubBridgeCommander"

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

