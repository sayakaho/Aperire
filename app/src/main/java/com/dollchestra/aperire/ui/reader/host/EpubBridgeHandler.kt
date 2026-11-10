package com.dollchestra.aperire.ui.reader.host

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.JavascriptInterface
import com.dollchestra.aperire.domain.reader.ReaderJson
import com.dollchestra.aperire.domain.reader.ReaderOutboundEvent
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Web Reader 出站通信网关（Outbound Bridge Gateway）。
 *
 * 承担 JavascriptInterface 事件接入、高刷帧 `PROGRESS_CHANGED` 单帧合流与主线程安全派发；
 * 失活瞬间通过 [activeFlag] 与 Looper Token 原子截断一切未决帧与残余主线程回调。
 */
class EpubBridgeHandler(
    private val onEvent: (ReaderOutboundEvent) -> Unit,
    private val dispatchToMain: ((() -> Unit) -> Unit)? = null
) {

    private val activeFlag = AtomicBoolean(true)
    val isActive: Boolean
        get() = activeFlag.get()

    private val progressLock = Any()
    private var pendingProgressPayload: String? = null
    private val isProgressScheduled = AtomicBoolean(false)
    private val dispatchToken = Any()
    private val hasPostedToMainHandler = AtomicBoolean(false)

    fun deactivate() {
        synchronized(progressLock) {
            activeFlag.set(false)
            pendingProgressPayload = null
            isProgressScheduled.set(false)
        }
        if (dispatchToMain == null && hasPostedToMainHandler.getAndSet(false)) {
            runCatching { mainHandler.removeCallbacksAndMessages(dispatchToken) }
        }
    }

    @JavascriptInterface
    fun onNativeEvent(type: String, payloadJson: String?) {
        if (!activeFlag.get()) return
        val rawType = type.trim()

        if (rawType == EVENT_PROGRESS_CHANGED) {
            val shouldSchedule = synchronized(progressLock) {
                if (!activeFlag.get()) return
                pendingProgressPayload = payloadJson
                isProgressScheduled.compareAndSet(false, true)
            }
            if (shouldSchedule) {
                postToMain {
                    val latestPayload = synchronized(progressLock) {
                        isProgressScheduled.set(false)
                        val payload = pendingProgressPayload
                        pendingProgressPayload = null
                        if (activeFlag.get()) payload else null
                    }
                    if (activeFlag.get() && latestPayload != null) {
                        parseAndDispatch(EVENT_PROGRESS_CHANGED, latestPayload)
                    }
                }
            }
            return
        }

        postToMain {
            if (activeFlag.get()) {
                parseAndDispatch(rawType, payloadJson)
            }
        }
    }

    private inline fun postToMain(crossinline block: () -> Unit) {
        if (!activeFlag.get()) return
        val customDispatcher = dispatchToMain
        if (customDispatcher != null) {
            customDispatcher {
                if (activeFlag.get()) {
                    block()
                }
            }
        } else {
            hasPostedToMainHandler.set(true)
            val posted = mainHandler.postDelayed(
                {
                    if (activeFlag.get()) {
                        block()
                    }
                },
                dispatchToken,
                0L
            )
            if (!posted) {
                hasPostedToMainHandler.set(false)
            }
        }
    }

    private fun parseAndDispatch(rawType: String, payloadJson: String?) {
        if (!activeFlag.get()) return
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
        if (activeFlag.get()) {
            onEvent(event)
        }
    }

    companion object {
        private const val TAG = "EpubBridgeHandler"
        private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

        const val EVENT_NAV_ACK = "NAV_ACK"
        const val EVENT_PROGRESS_CHANGED = "PROGRESS_CHANGED"
        const val EVENT_TEXT_SELECTION_CHANGED = "TEXT_SELECTION_CHANGED"
        const val EVENT_INIT_READY = "INIT_READY"
        const val EVENT_TAP_CENTER = "TAP_CENTER"
        const val EVENT_DOUBLE_TAP = "DOUBLE_TAP"
        const val EVENT_IMAGE_LONG_PRESS = "IMAGE_LONG_PRESS"
        const val EVENT_PREV_CHAPTER = "PREV_CHAPTER"
        const val EVENT_NEXT_CHAPTER = "NEXT_CHAPTER"
        const val EVENT_HAPTIC = "HAPTIC"
        const val EVENT_ERROR = "ERROR"

        val KNOWN_EVENT_TYPES: Set<String> = setOf(
            EVENT_NAV_ACK,
            EVENT_PROGRESS_CHANGED,
            EVENT_TEXT_SELECTION_CHANGED,
            EVENT_INIT_READY,
            EVENT_TAP_CENTER,
            EVENT_DOUBLE_TAP,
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
                    EVENT_TEXT_SELECTION_CHANGED -> {
                        ReaderJson.decodeFromString<ReaderOutboundEvent.TextSelectionChanged>(safeJsonStr)
                    }
                    EVENT_INIT_READY -> ReaderOutboundEvent.InitReady
                    EVENT_TAP_CENTER -> ReaderOutboundEvent.TapCenter
                    EVENT_DOUBLE_TAP -> ReaderOutboundEvent.DoubleTap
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
