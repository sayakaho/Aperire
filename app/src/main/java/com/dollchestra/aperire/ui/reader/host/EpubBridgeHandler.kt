package com.dollchestra.aperire.ui.reader.host

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.JavascriptInterface
import com.dollchestra.aperire.domain.model.reader.EpubBridgeConstants
import com.dollchestra.aperire.domain.model.reader.ReaderJson
import com.dollchestra.aperire.domain.model.reader.ReaderOutboundEvent

/**
 * Web Reader 出站通信网关（Outbound Bridge Gateway）。
 *
 * 承担职责：
 * 作为注入 Chromium 引擎的 JavascriptInterface 宿主对象（标识符 `"ReaderBridge"`），
 * 负责接收并反序列化来自 Web 排版引擎（`reader-bridge.js`）的事件通知，将其解析为
 * 领域层强类型契约模型 [ReaderOutboundEvent]，并通过主线程调度函数 [dispatchToMain] 投递给原生阅读器消费。
 * 内置针对高频阅读进度的单帧批处理合流机制（Conflation），在 120Hz 极限滚屏时抑制过度重组。
 * 边界声明：不负责 Native 向 Web 发送主动控制指令。
 *
 * 属于 UI Host 跨端通信层组件，生命周期依附于 [ReaderWebView] 实例。
 * 具备线程安全保证：[onNativeEvent] 会在 Chromium 内部专有的 JavaBridge IPC 线程被并发触发，
 * 解析完成后统一派发至 Android 主线程调度器。
 */
class EpubBridgeHandler(
    private val onEvent: (ReaderOutboundEvent) -> Unit,
    private val dispatchToMain: ((() -> Unit) -> Unit) = { task ->
        mainHandler.post(task)
    }
) {

    @Volatile
    var isActive: Boolean = true
        private set

    private val progressLock = Any()

    @Volatile
    private var pendingProgressEvent: ReaderOutboundEvent.ProgressChanged? = null

    @Volatile
    private var isProgressScheduled: Boolean = false

    fun deactivate() {
        isActive = false
        synchronized(progressLock) {
            pendingProgressEvent = null
            isProgressScheduled = false
        }
    }

    /**
     * JavaScript 端事件分发入口。
     */
    @JavascriptInterface
    fun onNativeEvent(type: String, payloadJson: String?) {
        if (!isActive) return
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

        // 进度事件单帧合流：高频滚动下仅合并暂存最新进度帧，避免主线程队列积压与疯狂重组
        if (event is ReaderOutboundEvent.ProgressChanged) {
            synchronized(progressLock) {
                pendingProgressEvent = event
                if (!isProgressScheduled) {
                    isProgressScheduled = true
                    dispatchToMain {
                        val latest = synchronized(progressLock) {
                            isProgressScheduled = false
                            val p = pendingProgressEvent
                            pendingProgressEvent = null
                            p
                        }
                        if (isActive && latest != null) {
                            onEvent(latest)
                        }
                    }
                }
            }
            return
        }

        dispatchToMain {
            if (isActive) {
                onEvent(event)
            }
        }
    }

    companion object {
        private const val TAG = "EpubBridgeHandler"
        private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

        val KNOWN_EVENT_TYPES: Set<String> = setOf(
            EpubBridgeConstants.EVENT_NAV_ACK,
            EpubBridgeConstants.EVENT_PROGRESS_CHANGED,
            EpubBridgeConstants.EVENT_INIT_READY,
            EpubBridgeConstants.EVENT_DAMPED_PULL,
            EpubBridgeConstants.EVENT_DAMPED_RELEASE,
            EpubBridgeConstants.EVENT_TAP_CENTER,
            EpubBridgeConstants.EVENT_IMAGE_LONG_PRESS,
            EpubBridgeConstants.EVENT_PREV_CHAPTER,
            EpubBridgeConstants.EVENT_NEXT_CHAPTER,
            EpubBridgeConstants.EVENT_HAPTIC,
            EpubBridgeConstants.EVENT_ERROR
        )

        fun isKnownEventType(type: String): Boolean = type in KNOWN_EVENT_TYPES

        fun parseEvent(type: String, payloadJson: String?): ReaderOutboundEvent {
            val rawType = type.trim()
            val jsonStr = payloadJson?.trim().orEmpty()
            val safeJsonStr = if (jsonStr.isEmpty()) "{}" else jsonStr

            return runCatching {
                when (rawType) {
                    EpubBridgeConstants.EVENT_NAV_ACK -> {
                        val ack = ReaderJson.decodeFromString<ReaderOutboundEvent.NavigationAck>(safeJsonStr)
                        require(ack.chapterIndex >= 0) { "NAV_ACK chapterIndex cannot be negative: ${ack.chapterIndex}" }
                        ack
                    }
                    EpubBridgeConstants.EVENT_PROGRESS_CHANGED -> {
                        val progress = ReaderJson.decodeFromString<ReaderOutboundEvent.ProgressChanged>(safeJsonStr)
                        require(progress.chapterIndex >= 0) { "PROGRESS_CHANGED chapterIndex cannot be negative: ${progress.chapterIndex}" }
                        progress
                    }
                    EpubBridgeConstants.EVENT_INIT_READY -> ReaderOutboundEvent.InitReady
                    EpubBridgeConstants.EVENT_DAMPED_PULL -> ReaderJson.decodeFromString<ReaderOutboundEvent.DampedPull>(safeJsonStr)
                    EpubBridgeConstants.EVENT_DAMPED_RELEASE -> ReaderJson.decodeFromString<ReaderOutboundEvent.DampedRelease>(safeJsonStr)
                    EpubBridgeConstants.EVENT_TAP_CENTER -> ReaderOutboundEvent.TapCenter
                    EpubBridgeConstants.EVENT_IMAGE_LONG_PRESS -> {
                        val img = ReaderJson.decodeFromString<ReaderOutboundEvent.ImageLongPress>(safeJsonStr)
                        require(img.url.isNotEmpty()) { "IMAGE_LONG_PRESS url cannot be empty" }
                        img
                    }
                    EpubBridgeConstants.EVENT_PREV_CHAPTER -> ReaderOutboundEvent.PrevChapter
                    EpubBridgeConstants.EVENT_NEXT_CHAPTER -> ReaderOutboundEvent.NextChapter
                    EpubBridgeConstants.EVENT_HAPTIC -> ReaderJson.decodeFromString<ReaderOutboundEvent.Haptic>(safeJsonStr)
                    EpubBridgeConstants.EVENT_ERROR -> ReaderJson.decodeFromString<ReaderOutboundEvent.Error>(safeJsonStr)
                    else -> ReaderOutboundEvent.UnknownEvent(rawType)
                }
            }.getOrElse {
                ReaderOutboundEvent.UnknownEvent(rawType)
            }
        }
    }
}
