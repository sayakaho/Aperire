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
 * Native 宿主与 Web Reader 之间的跨端 IPC 强类型 JSON 序列化器。
 */
val ReaderJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/**
 * 传递给 Web Reader 的点击与滑动交互热区配置契约。
 *
 * @property tapSidesToTurn 是否启用屏幕边缘点击翻页
 * @property swapTapZones 是否对调上一页与下一页的热区映射
 * @property oneHandedMode 是否开启单手模式（所有翻页热区均向后翻页）
 * @property tapZoneLayout 热区布局模式 ("left_right" | "up_down" | "edge_only" | "custom")
 * @property customTapGridX1 自定义九宫格横向第一条分割线比例 [0f, 1f]
 * @property customTapGridX2 自定义九宫格横向第二条分割线比例 [0f, 1f]
 * @property customTapGridY1 自定义九宫格纵向第一条分割线比例 [0f, 1f]
 * @property customTapGridY2 自定义九宫格纵向第二条分割线比例 [0f, 1f]
 * @property customTapGridActions 自定义九宫格 9 个单元格对应的行为动作映射表
 * @property pullThresholdDp 触发过冲阻尼拉满换章的物理阈值（单位：DP）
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
 * @property chapterIndex 首屏启动加载的目标章节索引
 * @property initialProgress 章节内初始恢复进度 [0f, 1f]
 * @property initialCharOffset 章节内初始字符偏移量
 * @property bgHex 页面背景十六进制色值（例如 "#FFFFFF"）
 * @property fgHex 文本前景色十六进制色值
 * @property fontSizeSp 基础正文字号 (sp)
 * @property lineHeightMultiplier 文本行高倍数
 * @property pageMode 排版模式 ("paged" 分页 | "vertical" 垂直连滚)
 * @property pageTurnAnimation 翻页动效 ("slide" | "cover" | "fade" | "none")
 * @property paragraphSpacingDp 段间距 (dp)
 * @property imgBrightness 暗色模式下的图片明度压暗系数 [0f, 1f]
 * @property requestId 单调递增的导航防重放代际请求 ID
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
