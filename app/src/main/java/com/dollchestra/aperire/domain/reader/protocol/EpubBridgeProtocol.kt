package com.dollchestra.aperire.domain.reader.protocol

import com.dollchestra.aperire.domain.reader.math.DampedOverscrollMath
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 跨端跳转至章节末尾的哨兵常量（取 [Int.MAX_VALUE]），与 Web Reader L0 JUMP_TO_END_SENTINEL 严格对齐。
 */
const val JUMP_TO_END_SENTINEL: Int = Int.MAX_VALUE

/**
 * 阅读器页面排版流向模式。
 */
@Serializable
enum class ReaderPageMode {
    @SerialName("paged")
    PAGED,
    @SerialName("vertical")
    VERTICAL
}

/**
 * 翻页动效物理类型。
 */
@Serializable
enum class ReaderPageTurnAnimation {
    @SerialName("slide")
    SLIDE,
    @SerialName("cover")
    COVER,
    @SerialName("fade")
    FADE,
    @SerialName("none")
    NONE
}

/**
 * 章节寻址与导航物理朝向。
 */
@Serializable
enum class NavigationDirection {
    @SerialName("next")
    NEXT,
    @SerialName("prev")
    PREV,
    @SerialName("jump")
    JUMP
}

/**
 * 阻尼过卷拉动方向。
 */
@Serializable
enum class PullDirection {
    @SerialName("left")
    LEFT,
    @SerialName("right")
    RIGHT,
    @SerialName("up")
    UP,
    @SerialName("down")
    DOWN;

    val isPrev: Boolean
        get() = this == RIGHT || this == DOWN

    val isNext: Boolean
        get() = this == LEFT || this == UP
}

/**
 * 跨端触觉振动反馈类型。
 */
@Serializable
enum class HapticFeedbackType {
    @SerialName("boundary")
    BOUNDARY,
    @SerialName("turn")
    TURN
}

/**
 * 文本水平对齐排版规则。
 */
@Serializable
enum class ReaderTextAlign {
    @SerialName("left")
    LEFT,
    @SerialName("justify")
    JUSTIFY
}

/**
 * 连字符断词排版规则。
 */
@Serializable
enum class ReaderHyphens {
    @SerialName("auto")
    AUTO,
    @SerialName("none")
    NONE
}

/**
 * Native 宿主与 Web Reader 之间的跨端 IPC 强类型 JSON 序列化器。
 */
val ReaderJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    isLenient = true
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
    val pageMode: ReaderPageMode,
    val pageTurnAnimation: ReaderPageTurnAnimation,
    val paraSpacingPx: Float,
    val imgBrightness: Float,
    val fontFamily: String? = null,
    val fontWeight: Int? = null,
    val letterSpacingPx: Float? = null,
    val wordSpacingPx: Float? = null,
    val indentEm: Float? = null,
    val textAlign: ReaderTextAlign? = null,
    val hyphens: ReaderHyphens? = null,
    val scrollOverlapPx: Float? = null,
    val styleClasses: List<String> = emptyList(),
    val totalChapters: Int? = null,
    val minChapterIndex: Int? = null,
    val chapterUrls: List<String?>? = null,
    val tapConfig: TapConfig? = null,
    val requestId: Long = 0L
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
        val textAlign: ReaderTextAlign,
        val hyphens: ReaderHyphens,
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
        val mode: ReaderPageMode,
        val animation: ReaderPageTurnAnimation,
        val scrollOverlapPx: Float = 40f
    ) : ReaderInboundCommand()

    @Serializable
    @SerialName("NAVIGATE")
    data class Navigate(
        val requestId: Long,
        val chapterIndex: Int,
        val url: String? = null,
        val direction: NavigationDirection = NavigationDirection.JUMP,
        val toEnd: Boolean = false,
        val initialProgress: Float = 0f,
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
        val direction: PullDirection
    ) : ReaderOutboundEvent()

    @Serializable
    @SerialName("DAMPED_RELEASE")
    data class DampedRelease(
        val triggered: Boolean,
        val direction: PullDirection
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
        val type: HapticFeedbackType = HapticFeedbackType.BOUNDARY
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
