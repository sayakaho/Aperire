package com.dollchestra.aperire.domain.reader

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 跨端跳转至章节末尾的哨兵常量（取 [Int.MAX_VALUE]），与 Web Reader L0 JUMP_TO_END_SENTINEL 严格对齐。
 */
const val JUMP_TO_END_SENTINEL: Int = Int.MAX_VALUE

private val DEFAULT_TAP_GRID_ACTIONS_STR: List<String> = listOf(
    "prev", "prev", "next",
    "prev", "toggle", "next",
    "prev", "next", "next"
)

@Serializable
enum class ReaderPageMode {
    @SerialName("paged")
    PAGED,
    @SerialName("vertical")
    VERTICAL
}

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

@Serializable
enum class NavigationDirection {
    @SerialName("next")
    NEXT,
    @SerialName("prev")
    PREV,
    @SerialName("jump")
    JUMP
}

@Serializable
enum class HapticFeedbackType {
    @SerialName("boundary")
    BOUNDARY,
    @SerialName("turn")
    TURN
}

@Serializable
enum class ReaderTextAlign {
    @SerialName("left")
    LEFT,
    @SerialName("justify")
    JUSTIFY
}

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
    val doubleTapAction: String = "none"
)

@Serializable
data class CustomFontDto(
    val id: String,
    val url: String,
    val format: String,
    val isVariable: Boolean = false,
    val minWeight: Int? = null,
    val maxWeight: Int? = null,
    val nativeWeight: Int? = null
)

/**
 * 首屏注入给 WebView 的全局初始配置实体 (window.__INITIAL_CONFIG__)，实现首帧零闪烁秒开排版。
 *
 * 尺度契约：字段名中 `*Px` 指代 W3C CSS 逻辑像素 (CSS px)。
 * 在 WebView `textZoom = 100` 与 `width=device-width` 契约下，CSS px 与 Android 逻辑像素 `dp`
 * 严格 1:1 等价，禁止未经 density 转换直接传入屏幕物理设备像素。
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
    val isDark: Boolean = false,
    val fontFamily: String? = null,
    val fontWeight: Int? = null,
    val letterSpacingPx: Float? = null,
    val wordSpacingPx: Float? = null,
    val indentEm: Float? = null,
    val textAlign: ReaderTextAlign? = null,
    val hyphens: ReaderHyphens? = null,
    val scrollOverlapPx: Float? = null,
    val styleClasses: List<String> = emptyList(),
    val customFonts: List<CustomFontDto> = emptyList(),
    val totalChapters: Int? = null,
    val minChapterIndex: Int? = null,
    val chapterUrls: List<String?>? = null,
    val tapConfig: TapConfig? = null,
    val requestId: Long = 0L
)

/**
 * Native 宿主发送给 Web Reader 的强类型入站指令集 (Inbound Commands)。
 */
@Serializable
sealed class ReaderInboundCommand {

    @Serializable
    @SerialName("APPLY_PALETTE")
    data class ApplyPalette(
        val bgHex: String,
        val fgHex: String,
        val imgBrightness: Float = 1.0f,
        val isDark: Boolean = false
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
        val styleClasses: List<String>,
        val customFonts: List<CustomFontDto> = emptyList()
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

    @Serializable
    @SerialName("CLEAR_SELECTION")
    data object ClearSelection : ReaderInboundCommand()

    @Serializable
    @SerialName("APPLY_HIGHLIGHTS")
    data class ApplyHighlights(
        val chapterIndex: Int,
        val highlights: List<HighlightDto>
    ) : ReaderInboundCommand()

    @Serializable
    @SerialName("PULSE_HIGHLIGHT")
    data class PulseHighlight(
        val highlightId: Long
    ) : ReaderInboundCommand()

    @Serializable
    @SerialName("APPLY_CUSTOM_CSS")
    data class ApplyCustomCss(
        val cssText: String
    ) : ReaderInboundCommand()
}

@Serializable
data class HighlightDto(
    val id: Long,
    val colorHex: String,
    val style: String,
    val textExact: String,
    val blockIndex: Int = 0,
    val startOffset: Int = 0,
    val endOffset: Int = 0,
    val textPrefix: String? = null,
    val textSuffix: String? = null,
    val hasNote: Boolean = false
)

@Serializable
data class SelectionRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val width: Float,
    val height: Float,
    val firstLineTop: Float = top,
    val firstLineBottom: Float = top,
    val lastLineTop: Float = bottom,
    val lastLineBottom: Float = bottom
)

@Serializable
data class TextAnchorPayload(
    val blockIndex: Int = 0,
    val startOffset: Int = 0,
    val endOffset: Int = 0,
    val textPrefix: String? = null,
    val textExact: String = "",
    val textSuffix: String? = null
)

/**
 * Web Reader 渲染引擎通过 JavascriptInterface 回调给 Native 宿主的强类型出站事件集 (Outbound Events)。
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
    @SerialName("TEXT_SELECTION_CHANGED")
    data class TextSelectionChanged(
        val active: Boolean,
        val isScrolling: Boolean = false,
        val selectedText: String? = null,
        val rect: SelectionRect? = null,
        val anchor: TextAnchorPayload? = null
    ) : ReaderOutboundEvent()

    @Serializable
    @SerialName("HIGHLIGHT_CLICKED")
    data class HighlightClicked(
        val highlightId: Long,
        val colorHex: String,
        val style: String,
        val rect: SelectionRect
    ) : ReaderOutboundEvent()

    @Serializable
    @SerialName("TAP_CENTER")
    data object TapCenter : ReaderOutboundEvent()

    @Serializable
    @SerialName("DOUBLE_TAP")
    data object DoubleTap : ReaderOutboundEvent()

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

/**
 * EPUB 配置切片映射：统一将 [ReadingSettings] 领域配置映射为 Web Reader 所需的协议契约。
 */
object EpubSliceMapper {

    private const val DARK_MODE_IMAGE_BRIGHTNESS: Float = 0.82f
    private const val LIGHT_MODE_IMAGE_BRIGHTNESS: Float = 1.0f

    fun mapFontFamily(fontPreset: String): String = when {
        fontPreset == "system" || fontPreset.isEmpty() -> "system-ui, -apple-system, sans-serif"
        fontPreset == "serif" -> "serif"
        fontPreset.startsWith("custom_") -> "'$fontPreset', serif, sans-serif"
        fontPreset == "noto_sans" -> "sans-serif"
        fontPreset == "noto_serif" -> "serif"
        fontPreset == "kaiti" -> "STKaiti, 'KaiTi', '楷体', cursive, serif"
        else -> fontPreset
    }

    fun mapTextAlign(textAlign: String): ReaderTextAlign =
        if (textAlign == "left") ReaderTextAlign.LEFT else ReaderTextAlign.JUSTIFY

    fun mapHyphens(isHyphenationEnabled: Boolean): ReaderHyphens =
        if (isHyphenationEnabled) ReaderHyphens.AUTO else ReaderHyphens.NONE

    fun mapStyleClasses(
        overrideFont: Boolean,
        overrideLayout: Boolean,
        disabledCssFilters: Collection<String>
    ): List<String> = buildList {
        if (overrideFont) add("override-font")
        if (overrideLayout) add("override-layout")
        for (filter in disabledCssFilters) {
            BookCssStyleFilter.fromNameOrNull(filter)?.let { add(it.cssClassName) }
        }
    }

    fun mapPageMode(pageMode: PageMode): ReaderPageMode =
        if (pageMode == PageMode.Horizontal) ReaderPageMode.PAGED else ReaderPageMode.VERTICAL

    fun mapPageTurnAnimation(animation: PageTurnAnimation): ReaderPageTurnAnimation = when (animation) {
        PageTurnAnimation.Slide -> ReaderPageTurnAnimation.SLIDE
        PageTurnAnimation.Cover -> ReaderPageTurnAnimation.COVER
        PageTurnAnimation.Fade -> ReaderPageTurnAnimation.FADE
        PageTurnAnimation.Curl -> ReaderPageTurnAnimation.COVER
        PageTurnAnimation.None -> ReaderPageTurnAnimation.NONE
    }

    fun mapImageBrightness(isDark: Boolean): Float =
        if (isDark) DARK_MODE_IMAGE_BRIGHTNESS else LIGHT_MODE_IMAGE_BRIGHTNESS

    fun createPaletteCommand(
        bgHex: String,
        fgHex: String,
        isDark: Boolean
    ): ReaderInboundCommand.ApplyPalette = ReaderInboundCommand.ApplyPalette(
        bgHex = bgHex,
        fgHex = fgHex,
        imgBrightness = mapImageBrightness(isDark),
        isDark = isDark
    )

    fun mapCustomFonts(
        customFonts: List<CustomFontItem>,
        virtualDomain: String
    ): List<CustomFontDto> = customFonts.map { font ->
        val formatStr = when {
            font.fileName.endsWith(".otf", ignoreCase = true) -> "opentype"
            font.fileName.endsWith(".woff2", ignoreCase = true) -> "woff2"
            font.fileName.endsWith(".woff", ignoreCase = true) -> "woff"
            else -> "truetype"
        }
        CustomFontDto(
            id = font.id,
            url = "${virtualDomain}__aperire_fonts/${font.fileName}",
            format = formatStr,
            isVariable = font.isVariable,
            minWeight = font.minWeight,
            maxWeight = font.maxWeight,
            nativeWeight = font.nativeWeight
        )
    }

    fun createTypographyCommand(
        settings: ReadingSettings,
        virtualDomain: String = ""
    ): ReaderInboundCommand.ApplyTypography = ReaderInboundCommand.ApplyTypography(
        fontSizePx = settings.fontSizeSp,
        lineHeight = settings.lineHeightMultiplier,
        paraSpacingPx = settings.paragraphSpacingDp,
        fontFamily = mapFontFamily(settings.fontPreset),
        fontWeight = settings.fontWeight,
        letterSpacingPx = settings.letterSpacingSp,
        wordSpacingPx = settings.wordSpacingSp,
        indentEm = settings.indentChars,
        textAlign = mapTextAlign(settings.textAlign),
        hyphens = mapHyphens(settings.isHyphenationEnabled),
        styleClasses = mapStyleClasses(
            overrideFont = settings.overrideBookFont,
            overrideLayout = settings.overrideBookLayout,
            disabledCssFilters = settings.disabledCssFilters
        ),
        customFonts = if (virtualDomain.isNotEmpty()) mapCustomFonts(settings.customFonts, virtualDomain) else emptyList()
    )

    fun createPageModeCommand(
        settings: ReadingSettings,
        scrollOverlapPx: Float
    ): ReaderInboundCommand.SetPageMode = ReaderInboundCommand.SetPageMode(
        mode = mapPageMode(settings.pageMode),
        animation = mapPageTurnAnimation(settings.pageTurnAnimation),
        scrollOverlapPx = scrollOverlapPx
    )

    fun createGesturesCommand(settings: ReadingSettings): ReaderInboundCommand.UpdateGestures =
        ReaderInboundCommand.UpdateGestures(
            tapConfig = settings.toTapConfig()
        )

    fun computeLayoutSignature(settings: ReadingSettings): Int =
        settings.computeLayoutSignature()

    fun createInitialReaderConfig(
        chapterIndex: Int,
        initialProgress: Float,
        initialCharOffset: Int,
        settings: ReadingSettings,
        bgHex: String,
        fgHex: String,
        isDark: Boolean,
        scrollOverlapPx: Float = 40f,
        totalChapters: Int? = null,
        minChapterIndex: Int? = null,
        chapterUrls: List<String?>? = null,
        requestId: Long = 0L,
        virtualDomain: String = ""
    ): InitialReaderConfig = InitialReaderConfig(
        chapterIndex = chapterIndex,
        initialProgress = initialProgress,
        initialCharOffset = initialCharOffset,
        bgHex = bgHex,
        fgHex = fgHex,
        fontSizePx = settings.fontSizeSp,
        lineHeightMultiplier = settings.lineHeightMultiplier,
        pageMode = mapPageMode(settings.pageMode),
        pageTurnAnimation = mapPageTurnAnimation(settings.pageTurnAnimation),
        paraSpacingPx = settings.paragraphSpacingDp,
        imgBrightness = mapImageBrightness(isDark),
        isDark = isDark,
        fontFamily = mapFontFamily(settings.fontPreset),
        fontWeight = settings.fontWeight,
        letterSpacingPx = settings.letterSpacingSp,
        wordSpacingPx = settings.wordSpacingSp,
        indentEm = settings.indentChars,
        textAlign = mapTextAlign(settings.textAlign),
        hyphens = mapHyphens(settings.isHyphenationEnabled),
        scrollOverlapPx = scrollOverlapPx,
        styleClasses = mapStyleClasses(
            overrideFont = settings.overrideBookFont,
            overrideLayout = settings.overrideBookLayout,
            disabledCssFilters = settings.disabledCssFilters
        ),
        customFonts = if (virtualDomain.isNotEmpty()) mapCustomFonts(settings.customFonts, virtualDomain) else emptyList(),
        totalChapters = totalChapters,
        minChapterIndex = minChapterIndex,
        chapterUrls = chapterUrls,
        tapConfig = settings.toTapConfig(),
        requestId = requestId
    )
}

fun ReadingSettings.toTapConfig(): TapConfig {
    val layoutStr = when (tapZoneLayout) {
        TapZoneLayout.LeftRight -> "left_right"
        TapZoneLayout.UpDown -> "up_down"
        TapZoneLayout.EdgeOnly -> "edge_only"
        TapZoneLayout.Custom -> "custom"
    }
    val actionsStr = if (customTapGridActions == DEFAULT_CUSTOM_TAP_GRID_ACTIONS) {
        DEFAULT_TAP_GRID_ACTIONS_STR
    } else {
        customTapGridActions.map { action ->
            when (action) {
                ReaderTapAction.PrevPage -> "prev"
                ReaderTapAction.NextPage -> "next"
                ReaderTapAction.ToggleControls -> "toggle"
            }
        }
    }
    val doubleTapStr = when (doubleTapAction) {
        DoubleTapAction.None -> "none"
        DoubleTapAction.ToggleBookmark -> "toggle_bookmark"
        DoubleTapAction.ToggleAutoTurn -> "toggle_auto_turn"
        DoubleTapAction.ToggleTheme -> "toggle_theme"
    }
    return TapConfig(
        tapSidesToTurn = tapSidesToTurn,
        swapTapZones = swapTapZones,
        oneHandedMode = oneHandedMode,
        tapZoneLayout = layoutStr,
        customTapGridX1 = customTapGridX1,
        customTapGridX2 = customTapGridX2,
        customTapGridY1 = customTapGridY1,
        customTapGridY2 = customTapGridY2,
        customTapGridActions = actionsStr,
        doubleTapAction = doubleTapStr
    )
}
