package com.dollchestra.aperire.domain.model.reader

import com.dollchestra.aperire.domain.reader.math.DampedOverscrollMath
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 跨端跳转至章节末尾的哨兵常量（取 [Int.MAX_VALUE]），与 Web Reader L0 JUMP_TO_END_SENTINEL 严格对齐。
 */
const val JUMP_TO_END_SENTINEL: Int = Int.MAX_VALUE

/**
 * Native 宿主与 Web Reader 之间的强类型契约常量集。
 */
object EpubBridgeConstants {
    // 页面排版模式
    const val PAGE_MODE_PAGED = "paged"
    const val PAGE_MODE_VERTICAL = "vertical"

    // 翻页过渡动效
    const val ANIMATION_SLIDE = "slide"
    const val ANIMATION_COVER = "cover"
    const val ANIMATION_FADE = "fade"
    const val ANIMATION_NONE = "none"

    // 寻址过渡方向
    const val DIRECTION_NEXT = "next"
    const val DIRECTION_PREV = "prev"
    const val DIRECTION_JUMP = "jump"

    // 阻尼过卷拉动方向
    const val PULL_DIRECTION_LEFT = "left"
    const val PULL_DIRECTION_RIGHT = "right"
    const val PULL_DIRECTION_UP = "up"
    const val PULL_DIRECTION_DOWN = "down"

    // 触觉反馈类型
    const val HAPTIC_BOUNDARY = "boundary"
    const val HAPTIC_TURN = "turn"

    // 文本对齐与连字符
    const val TEXT_ALIGN_LEFT = "left"
    const val TEXT_ALIGN_JUSTIFY = "justify"
    const val HYPHENS_AUTO = "auto"
    const val HYPHENS_NONE = "none"

    // 点击交互热区预设
    const val TAP_ZONE_LAYOUT_LEFT_RIGHT = "left_right"
    const val TAP_ZONE_LAYOUT_UP_DOWN = "up_down"
    const val TAP_ZONE_LAYOUT_EDGE_ONLY = "edge_only"
    const val TAP_ZONE_LAYOUT_CUSTOM = "custom"

    // 出站事件类型标识符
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
}

/**
 * Native 宿主与 Web Reader 之间的跨端 IPC 强类型 JSON 序列化器。
 */
val ReaderJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/**
 * 传递给 Web Reader 的点击与滑动交互热区配置契约。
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
 * 首屏注入给 WebView 的全局初始配置实体 (window.__INITIAL_CONFIG__)，实现首帧零闪烁秒开排版。
 *
 * 字段命名与语义全链路统一对齐物理像素 (Px)，消除 Sp 与 Px 混用。
 */
@Serializable
data class InitialReaderConfig(
    val chapterIndex: Int,
    val initialProgress: Float,
    val initialCharOffset: Int,
    val bgHex: String,
    val fgHex: String,
    val fontSizePx: Float,
    val lineHeightMultiplier: Float,
    val pageMode: String,
    val pageTurnAnimation: String,
    val paraSpacingPx: Float,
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
    val requestId: Long = 0L,
    @SerialName("fontSizeSp")
    val fontSizeSp: Float = fontSizePx,
    @SerialName("paragraphSpacingDp")
    val paragraphSpacingDp: Float = paraSpacingPx
)

/**
 * Native 宿主发送给 Web Reader 的强类型入站指令集 (Inbound Commands)。
 *
 * 通过各多态子类密封隔离不同的交互行为维度（调色板、排版、手势、页面模式、切章与翻页）。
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
 * Web Reader 渲染引擎通过 JavascriptInterface 回调给 Native 宿主的强类型出站事件集 (Outbound Events)。
 *
 * 覆盖导航握手应答、阅读位置上报、阻尼过冲形变、手势交互与渲染异常。
 */
@Serializable
sealed class ReaderOutboundEvent {

    @Serializable
    @SerialName("INIT_READY")
    data object InitReady : ReaderOutboundEvent()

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
        val epoch: Long = 0L,
        val chapterIndex: Int,
        val progress: Float,
        val blockIndex: Int = 0,
        val currentPage: Int = 1,
        val totalPages: Int = 0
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
