package com.dollchestra.aperire.ui.reader.host

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.JavascriptInterface
import com.dollchestra.aperire.domain.model.reader.ReaderOutboundEvent

/**
 * Web Reader 出站通信网关（Outbound Bridge Gateway）。
 *
 * 承担职责：
 * 作为注入 Chromium 引擎的 JavascriptInterface 宿主对象（标识符 `"ReaderBridge"`），
 * 负责接收并反序列化来自 Web 排版引擎（`reader-bridge.js`）的事件通知，将其解析为
 * 领域层强类型契约模型 [ReaderOutboundEvent]，并通过主线程调度函数 [dispatchToMain] 投递给原生阅读器消费。
 * 边界声明：不负责 Native 向 Web 发送主动控制指令。
 *
 * 属于 UI Host 跨端通信层组件，生命周期依附于 [ReaderWebView] 实例。
 * 具备线程安全保证：[onNativeEvent] 会在 Chromium 内部专有的 JavaBridge IPC 线程被并发触发，
 * 解析完成后统一派发至 Android 主线程调度器。
 *
 * @param onEvent 接收强类型领域事件的业务回调函数
 * @param dispatchToMain 将任务调度至主线程执行的代理函数（默认使用 [Looper.getMainLooper]）
 */
class EpubBridgeHandler(
    private val onEvent: (ReaderOutboundEvent) -> Unit,
    private val dispatchToMain: ((() -> Unit) -> Unit) = { task ->
        mainHandler.post(task)
    }
) {

    /**
     * JavaScript 端事件分发入口。
     *
     * @param type 事件分类字符串（如 "NAV_ACK"、"PROGRESS_CHANGED"、"TAP_CENTER" 等）
     * @param payloadJson 附带的 JSON 负载字符串；无参数事件可传空
     */
    @JavascriptInterface
    fun onNativeEvent(type: String, payloadJson: String?) {
        val event = runCatching { parseEvent(type, payloadJson) }
            .getOrElse { e ->
                runCatching {
                    Log.e(TAG, "Failed to parse outbound event type='$type', payload='$payloadJson'", e)
                }
                return
            }
        val rawType = type.trim()
        if (event is ReaderOutboundEvent.UnknownEvent && isKnownEventType(rawType)) {
            runCatching {
                Log.w(TAG, "Dropped malformed payload for known outbound event type='$type', payload='$payloadJson'")
            }
            return
        }
        dispatchToMain {
            onEvent(event)
        }
    }

    companion object {
        private const val TAG = "EpubBridgeHandler"
        private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

        val KNOWN_EVENT_TYPES: Set<String> = setOf(
            "NAV_ACK",
            "PROGRESS_CHANGED",
            "PAGE_PROGRESS_CHANGED",
            "CHAPTER_CHANGED",
            "DAMPED_PULL",
            "DAMPED_RELEASE",
            "TAP_CENTER",
            "IMAGE_LONG_PRESS",
            "PREV_CHAPTER",
            "NEXT_CHAPTER",
            "HAPTIC",
            "ERROR"
        )

        /**
         * 校验指定类型名是否属于已知的合法事件类型。
         *
         * @param type 待校验的原始类型标识符
         * @return 若包含在已知契约集合内返回 true
         */
        fun isKnownEventType(type: String): Boolean = type in KNOWN_EVENT_TYPES

        /**
         * 将原始事件标识与 JSON 载荷解析转换为强类型领域事件。
         *
         * @param type 事件类型字符串标识
         * @param payloadJson 事件附带的 JSON 数据
         * @return 解析完成的领域层强类型出站事件模型 [ReaderOutboundEvent]
         */
        fun parseEvent(type: String, payloadJson: String?): ReaderOutboundEvent {
            val rawType = type.trim()
            val jsonStr = payloadJson?.trim().orEmpty()
            val safeJsonStr = if (jsonStr.isEmpty()) "{}" else jsonStr

            return runCatching {
                when (rawType) {
                    "NAV_ACK" -> {
                        val ack = com.dollchestra.aperire.domain.model.reader.ReaderJson.decodeFromString<ReaderOutboundEvent.NavigationAck>(safeJsonStr)
                        require(ack.chapterIndex >= 0) { "NAV_ACK chapterIndex cannot be negative: ${ack.chapterIndex}" }
                        ack
                    }
                    "PROGRESS_CHANGED" -> {
                        val progress = com.dollchestra.aperire.domain.model.reader.ReaderJson.decodeFromString<ReaderOutboundEvent.ProgressChanged>(safeJsonStr)
                        require(progress.chapterIndex >= 0) { "PROGRESS_CHANGED chapterIndex cannot be negative: ${progress.chapterIndex}" }
                        progress
                    }
                    "PAGE_PROGRESS_CHANGED" -> com.dollchestra.aperire.domain.model.reader.ReaderJson.decodeFromString<ReaderOutboundEvent.PageProgressChanged>(safeJsonStr)
                    "CHAPTER_CHANGED" -> {
                        val chapter = com.dollchestra.aperire.domain.model.reader.ReaderJson.decodeFromString<ReaderOutboundEvent.ChapterChanged>(safeJsonStr)
                        require(chapter.chapterIndex >= 0) { "CHAPTER_CHANGED chapterIndex cannot be negative: ${chapter.chapterIndex}" }
                        chapter
                    }
                    "DAMPED_PULL" -> com.dollchestra.aperire.domain.model.reader.ReaderJson.decodeFromString<ReaderOutboundEvent.DampedPull>(safeJsonStr)
                    "DAMPED_RELEASE" -> com.dollchestra.aperire.domain.model.reader.ReaderJson.decodeFromString<ReaderOutboundEvent.DampedRelease>(safeJsonStr)
                    "TAP_CENTER" -> ReaderOutboundEvent.TapCenter
                    "IMAGE_LONG_PRESS" -> {
                        val img = com.dollchestra.aperire.domain.model.reader.ReaderJson.decodeFromString<ReaderOutboundEvent.ImageLongPress>(safeJsonStr)
                        require(img.url.isNotEmpty()) { "IMAGE_LONG_PRESS url cannot be empty" }
                        img
                    }
                    "PREV_CHAPTER" -> ReaderOutboundEvent.PrevChapter
                    "NEXT_CHAPTER" -> ReaderOutboundEvent.NextChapter
                    "HAPTIC" -> com.dollchestra.aperire.domain.model.reader.ReaderJson.decodeFromString<ReaderOutboundEvent.Haptic>(safeJsonStr)
                    "ERROR" -> com.dollchestra.aperire.domain.model.reader.ReaderJson.decodeFromString<ReaderOutboundEvent.Error>(safeJsonStr)
                    else -> ReaderOutboundEvent.UnknownEvent(rawType)
                }
            }.getOrElse {
                ReaderOutboundEvent.UnknownEvent(rawType)
            }
        }
    }
}
