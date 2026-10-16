package com.dollchestra.aperire.ui.reader.host

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.JavascriptInterface
import com.dollchestra.aperire.domain.model.reader.ReaderOutboundEvent

/**
 * Web Reader 出站通信网关 (Outbound Bridge Gateway)
 *
 * 负责作为注册到 WebView 的 JavascriptInterface 实体（"ReaderBridge"），
 * 拦截 Chromium V8 线程触发的原始事件字符串并转换为 L0 强类型契约 [ReaderOutboundEvent]，
 * 经由主线程调度器派发给原生阅读器消费端。
 */
class EpubBridgeHandler(
    private val onEvent: (ReaderOutboundEvent) -> Unit,
    private val dispatchToMain: ((() -> Unit) -> Unit) = { task ->
        mainHandler.post(task)
    }
) {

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

        fun isKnownEventType(type: String): Boolean = type in KNOWN_EVENT_TYPES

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
