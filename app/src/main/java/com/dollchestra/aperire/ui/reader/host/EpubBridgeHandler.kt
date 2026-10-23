package com.dollchestra.aperire.ui.reader.host

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.JavascriptInterface
import com.dollchestra.aperire.domain.reader.protocol.ReaderJson
import com.dollchestra.aperire.domain.reader.protocol.ReaderOutboundEvent
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Web Reader 出站通信网关（Outbound Bridge Gateway）。
 *
 * 承担职责：
 * 1. 作为注入 Chromium 引擎的 JavascriptInterface 宿主对象（标识符 `"ReaderBridge"`）；
 * 2. 接收来自 Web 排版引擎（`reader-bridge.js`）的 IPC 回调事件，并在主线程调度前完成结构校验；
 * 3. 单帧批处理合流机制 (Per-Frame Conflation)：针对 120Hz 高刷屏高频滑动的 `PROGRESS_CHANGED` 与连续手势拖拽的 `DAMPED_PULL`，
 *    在 JavaBridge 拦截端直接进行单帧快照合流，仅调度与反序列化最新帧，杜绝主线程 Looper 拥塞与过度重组风暴；
 * 4. 离散控制事件（`INIT_READY`, `NAV_ACK`, `DAMPED_RELEASE`, `TAP_CENTER` 等）严格实时保序派发。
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
    private var pendingProgressPayload: String? = null
    private val isProgressScheduled = AtomicBoolean(false)

    private val pullLock = Any()
    @Volatile
    private var pendingPullPayload: String? = null
    private val isPullScheduled = AtomicBoolean(false)

    fun deactivate() {
        isActive = false
        synchronized(progressLock) {
            pendingProgressPayload = null
            isProgressScheduled.set(false)
        }
        synchronized(pullLock) {
            pendingPullPayload = null
            isPullScheduled.set(false)
        }
    }

    /**
     * JavaScript 端出站事件分发入口（在 Chromium JavaBridge 专有 IPC 线程并发回调）。
     */
    @JavascriptInterface
    fun onNativeEvent(type: String, payloadJson: String?) {
        if (!isActive) return
        val rawType = type.trim()

        // 1. 高频阅读进度单帧合流：仅缓存最新帧原始负载，单帧只调度一次主线程反序列化与分发
        if (rawType == EVENT_PROGRESS_CHANGED) {
            synchronized(progressLock) {
                pendingProgressPayload = payloadJson
                if (isProgressScheduled.compareAndSet(false, true)) {
                    dispatchToMain {
                        val latestPayload = synchronized(progressLock) {
                            isProgressScheduled.set(false)
                            val p = pendingProgressPayload
                            pendingProgressPayload = null
                            p
                        }
                        if (isActive && latestPayload != null) {
                            parseAndDispatch(EVENT_PROGRESS_CHANGED, latestPayload)
                        }
                    }
                }
            }
            return
        }

        // 2. 高频阻尼拖拽单帧合流：快速手势滑动时合并过度密集的 touchmove 帧
        if (rawType == EVENT_DAMPED_PULL) {
            synchronized(pullLock) {
                pendingPullPayload = payloadJson
                if (isPullScheduled.compareAndSet(false, true)) {
                    dispatchToMain {
                        val latestPayload = synchronized(pullLock) {
                            isPullScheduled.set(false)
                            val p = pendingPullPayload
                            pendingPullPayload = null
                            p
                        }
                        if (isActive && latestPayload != null) {
                            parseAndDispatch(EVENT_DAMPED_PULL, latestPayload)
                        }
                    }
                }
            }
            return
        }

        // 3. 离散语义事件与终态 ACK：立即解析并投递主线程，保证零丢失与绝对保序
        dispatchToMain {
            if (isActive) {
                parseAndDispatch(rawType, payloadJson)
            }
        }
    }

    private fun parseAndDispatch(rawType: String, payloadJson: String?) {
        val event = runCatching { parseEvent(rawType, payloadJson) }
            .getOrElse { e ->
                runCatching {
                    Log.e(TAG, "Failed to parse outbound event type='$rawType', payload='$payloadJson'", e)
                }
                return
            }
        if (event is ReaderOutboundEvent.UnknownEvent && isKnownEventType(rawType)) {
            runCatching {
                Log.w(TAG, "Dropped malformed payload for known outbound event type='$rawType', payload='$payloadJson'")
            }
            return
        }
        onEvent(event)
    }

    companion object {
        private const val TAG = "EpubBridgeHandler"
        private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

        const val EVENT_NAV_ACK = "NAV_ACK"
        const val EVENT_PROGRESS_CHANGED = "PROGRESS_CHANGED"
        const val EVENT_INIT_READY = "INIT_READY"
        const val EVENT_DAMPED_PULL = "DAMPED_PULL"
        const val EVENT_DAMPED_RELEASE = "DAMPED_RELEASE"
        const val EVENT_TAP_CENTER = "TAP_CENTER"
        const val EVENT_IMAGE_LONG_PRESS = "IMAGE_LONG_PRESS"
        const val EVENT_PREV_CHAPTER = "PREV_CHAPTER"
        const val EVENT_NEXT_CHAPTER = "NEXT_CHAPTER"
        const val EVENT_HAPTIC = "HAPTIC"
        const val EVENT_ERROR = "ERROR"

        val KNOWN_EVENT_TYPES: Set<String> = setOf(
            EVENT_NAV_ACK,
            EVENT_PROGRESS_CHANGED,
            EVENT_INIT_READY,
            EVENT_DAMPED_PULL,
            EVENT_DAMPED_RELEASE,
            EVENT_TAP_CENTER,
            EVENT_IMAGE_LONG_PRESS,
            EVENT_PREV_CHAPTER,
            EVENT_NEXT_CHAPTER,
            EVENT_HAPTIC,
            EVENT_ERROR
        )

        fun isKnownEventType(type: String): Boolean = type in KNOWN_EVENT_TYPES

        fun parseEvent(type: String, payloadJson: String?): ReaderOutboundEvent {
            val rawType = type.trim()
            val jsonStr = payloadJson?.trim().orEmpty()
            val safeJsonStr = if (jsonStr.isEmpty()) "{}" else jsonStr

            return runCatching {
                when (rawType) {
                    EVENT_NAV_ACK -> {
                        val ack = ReaderJson.decodeFromString<ReaderOutboundEvent.NavigationAck>(safeJsonStr)
                        require(ack.chapterIndex >= 0) { "NAV_ACK chapterIndex cannot be negative: ${ack.chapterIndex}" }
                        ack
                    }
                    EVENT_PROGRESS_CHANGED -> {
                        val progress = ReaderJson.decodeFromString<ReaderOutboundEvent.ProgressChanged>(safeJsonStr)
                        require(progress.chapterIndex >= 0) { "PROGRESS_CHANGED chapterIndex cannot be negative: ${progress.chapterIndex}" }
                        progress
                    }
                    EVENT_INIT_READY -> ReaderOutboundEvent.InitReady
                    EVENT_DAMPED_PULL -> ReaderJson.decodeFromString<ReaderOutboundEvent.DampedPull>(safeJsonStr)
                    EVENT_DAMPED_RELEASE -> ReaderJson.decodeFromString<ReaderOutboundEvent.DampedRelease>(safeJsonStr)
                    EVENT_TAP_CENTER -> ReaderOutboundEvent.TapCenter
                    EVENT_IMAGE_LONG_PRESS -> {
                        val img = ReaderJson.decodeFromString<ReaderOutboundEvent.ImageLongPress>(safeJsonStr)
                        require(img.url.isNotEmpty()) { "IMAGE_LONG_PRESS url cannot be empty" }
                        img
                    }
                    EVENT_PREV_CHAPTER -> ReaderOutboundEvent.PrevChapter
                    EVENT_NEXT_CHAPTER -> ReaderOutboundEvent.NextChapter
                    EVENT_HAPTIC -> ReaderJson.decodeFromString<ReaderOutboundEvent.Haptic>(safeJsonStr)
                    EVENT_ERROR -> ReaderJson.decodeFromString<ReaderOutboundEvent.Error>(safeJsonStr)
                    else -> ReaderOutboundEvent.UnknownEvent(rawType)
                }
            }.getOrElse {
                ReaderOutboundEvent.UnknownEvent(rawType)
            }
        }
    }
}
