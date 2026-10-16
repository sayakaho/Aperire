package com.dollchestra.aperire.domain.model.reader

import com.dollchestra.aperire.domain.reader.math.DampedOverscrollMath
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Kotlin Int.MAX_VALUE 跳转末尾哨兵，与 Web Reader L0 JUMP_TO_END_SENTINEL 严格对齐
 */
const val JUMP_TO_END_SENTINEL: Int = Int.MAX_VALUE

/**
 * 跨端 IPC 通信 JSON 序列化器
 */
val ReaderJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/**
 * 点击热区配置契约 (TapConfig)
 */
@Serializable
data class TapConfig(
    val tapSidesToTurn: Boolean,
    val swapTapZones: Boolean,
    val oneHandedMode: Boolean,
    val tapZoneLayout: String,
    val customTapGridX1: Float = 0.33f,
    val customTapGridX2: Float = 0.67f,
    val customTapGridY1: Float = 0.33f,
    val customTapGridY2: Float = 0.67f,
    val customTapGridActions: List<String> = emptyList(),
    val pullThresholdDp: Float = DampedOverscrollMath.THRESHOLD_DP
)

/**
 * 跨端首屏零闪烁初始配置实体 (window.__INITIAL_CONFIG__)
 */
@Serializable
data class InitialReaderConfig(
    val chapterIndex: Int,
    val initialProgress: Float,
    val initialCharOffset: Int,
    val bgHex: String,
    val fgHex: String,
    val fontSizeSp: Float,
    val lineHeightMultiplier: Float,
    val pageMode: String,
    val pageTurnAnimation: String,
    val paragraphSpacingDp: Float,
    val imgBrightness: Float,
    val fontFamily: String? = null,
    val fontWeight: Int? = null,
    val letterSpacingPx: Float? = null,
    val wordSpacingPx: Float? = null,
    val indentEm: Float? = null,
    val textAlign: String? = null,
    val hyphens: String? = null,
    val scrollOverlapPx: Float? = null,
    val styleClasses: List<String> = emptyList(),
    val totalChapters: Int? = null,
    val minChapterIndex: Int? = null,
    val chapterUrls: List<String?>? = null,
    val tapConfig: TapConfig? = null,
    val requestId: Long = 0L
)

/**
 * Native 发送给 Web Reader 的强类型入站指令集 (Inbound)
 */
@Serializable
sealed class ReaderInboundCommand {

    @Serializable
    @SerialName("APPLY_PALETTE")
    data class ApplyPalette(
        val bgHex: String,
        val fgHex: String,
        val imgBrightness: Float = 1.0f
    ) : ReaderInboundCommand()

    @Serializable
    @SerialName("APPLY_TYPOGRAPHY")
    data class ApplyTypography(
        val fontSizePx: Float,
        val lineHeight: Float,
        val paraSpacingPx: Float,
        val fontFamily: String,
        val fontWeight: Int,
        val letterSpacingPx: Float,
        val wordSpacingPx: Float,
        val indentEm: Float,
        val textAlign: String,
        val hyphens: String,
        val styleClasses: List<String>
    ) : ReaderInboundCommand()

    @Serializable
    @SerialName("UPDATE_GESTURES")
    data class UpdateGestures(
        val tapConfig: TapConfig
    ) : ReaderInboundCommand()

    @Serializable
    @SerialName("SET_PAGE_MODE")
    data class SetPageMode(
        val mode: String, // "paged" | "vertical"
        val animation: String, // "slide" | "cover" | "fade" | "none"
        val scrollOverlapPx: Float = 40f
    ) : ReaderInboundCommand()

    @Serializable
    @SerialName("NAVIGATE_TO")
    data class NavigateTo(
        val requestId: Long,
        val chapterIndex: Int,
        val url: String,
        val direction: String, // "next" | "prev" | "jump"
        val toEnd: Boolean,
        val initialProgress: Float = 0f,
        val initialCharOffset: Int = 0,
        val targetImagePath: String? = null
    ) : ReaderInboundCommand()

    @Serializable
    @SerialName("RESTORE_PROGRESS")
    data class RestoreProgress(
        val requestId: Long = 0L,
        val chapterIndex: Int,
        val initialProgress: Float,
        val initialCharOffset: Int = 0,
        val targetImagePath: String? = null
    ) : ReaderInboundCommand()

    @Serializable
    @SerialName("TURN_PAGE")
    data class TurnPage(
        val forward: Boolean
    ) : ReaderInboundCommand()
}

/**
 * Web Reader 回调给 Native 宿主的强类型出站事件集 (Outbound)
 */
@Serializable
sealed class ReaderOutboundEvent {

    @Serializable
    @SerialName("NAV_ACK")
    data class NavigationAck(
        val requestId: Long,
        val chapterIndex: Int,
        val success: Boolean = true,
        val error: String? = null
    ) : ReaderOutboundEvent()

    @Serializable
    @SerialName("PROGRESS_CHANGED")
    data class ProgressChanged(
        val chapterIndex: Int,
        val progress: Float,
        val blockIndex: Int = 0,
        val currentPage: Int = 0,
        val totalPages: Int = 0
    ) : ReaderOutboundEvent()

    @Serializable
    @SerialName("PAGE_PROGRESS_CHANGED")
    data class PageProgressChanged(
        val currentPage: Int,
        val totalPages: Int
    ) : ReaderOutboundEvent()

    @Serializable
    @SerialName("CHAPTER_CHANGED")
    data class ChapterChanged(
        val chapterIndex: Int
    ) : ReaderOutboundEvent()

    @Serializable
    @SerialName("DAMPED_PULL")
    data class DampedPull(
        val progress: Float,
        val direction: String // "left" | "right" | "up" | "down"
    ) : ReaderOutboundEvent()

    @Serializable
    @SerialName("DAMPED_RELEASE")
    data class DampedRelease(
        val triggered: Boolean,
        val direction: String
    ) : ReaderOutboundEvent()

    @Serializable
    @SerialName("TAP_CENTER")
    data object TapCenter : ReaderOutboundEvent()

    @Serializable
    @SerialName("IMAGE_LONG_PRESS")
    data class ImageLongPress(
        val url: String,
        val alt: String? = null,
        val width: Int = 0,
        val height: Int = 0
    ) : ReaderOutboundEvent()

    @Serializable
    @SerialName("PREV_CHAPTER")
    data object PrevChapter : ReaderOutboundEvent()

    @Serializable
    @SerialName("NEXT_CHAPTER")
    data object NextChapter : ReaderOutboundEvent()

    @Serializable
    @SerialName("HAPTIC")
    data class Haptic(
        val type: String = "boundary"
    ) : ReaderOutboundEvent()

    @Serializable
    @SerialName("ERROR")
    data class Error(
        val message: String,
        val stack: String? = null
    ) : ReaderOutboundEvent()

    @Serializable
    @SerialName("UNKNOWN_EVENT")
    data class UnknownEvent(
        val rawType: String
    ) : ReaderOutboundEvent()
}
