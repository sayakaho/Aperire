package com.dollchestra.aperire.domain.reader

import com.dollchestra.aperire.domain.system.DarkModePreference
import kotlinx.serialization.Serializable

/**
 * 阅读器交互形态：分页或连续滚动（与书写方向正交）。
 */
@Serializable
enum class PageMode {
    Paged,
    Scroll
}

/**
 * 用户排版方向偏好。
 */
@Serializable
enum class WritingMode {
    Auto,
    Horizontal,
    VerticalRtl
}

/**
 * 渲染层有效文字排布方向（映射至 CSS `writing-mode`）。
 */
@Serializable
enum class WritingDirection {
    HorizontalTb,
    VerticalRl
}

/**
 * 渲染层与手势层有效翻页/滚动推进方向。
 */
@Serializable
enum class ReadingProgression {
    Ltr,
    Rtl
}

/**
 * 结合书籍元数据与用户偏好裁决后的终态书写与推进契约。
 */
@Serializable
data class ResolvedWritingLayout(
    val writingDirection: WritingDirection = WritingDirection.HorizontalTb,
    val progression: ReadingProgression = ReadingProgression.Ltr
) {
    val isVertical: Boolean
        get() = writingDirection == WritingDirection.VerticalRl

    val isRtl: Boolean
        get() = progression == ReadingProgression.Rtl

    companion object {
        val HORIZONTAL_LTR = ResolvedWritingLayout(
            writingDirection = WritingDirection.HorizontalTb,
            progression = ReadingProgression.Ltr
        )
        val HORIZONTAL_RTL = ResolvedWritingLayout(
            writingDirection = WritingDirection.HorizontalTb,
            progression = ReadingProgression.Rtl
        )
        val VERTICAL_RTL = ResolvedWritingLayout(
            writingDirection = WritingDirection.VerticalRl,
            progression = ReadingProgression.Rtl
        )

        fun resolve(
            preference: WritingMode,
            bookPrimaryWritingMode: String?,
            bookPageProgressionDirection: String?
        ): ResolvedWritingLayout = when (preference) {
            WritingMode.Horizontal -> HORIZONTAL_LTR
            WritingMode.VerticalRtl -> VERTICAL_RTL
            WritingMode.Auto -> {
                val wm = bookPrimaryWritingMode?.trim()?.lowercase().orEmpty()
                val ppd = bookPageProgressionDirection?.trim()?.lowercase().orEmpty()
                when {
                    wm.contains("vertical") -> VERTICAL_RTL
                    wm.contains("horizontal") && ppd == "rtl" -> HORIZONTAL_RTL
                    ppd == "rtl" -> VERTICAL_RTL
                    else -> HORIZONTAL_LTR
                }
            }
        }
    }
}

/**
 * 分页模式下的动效风格。
 */
@Serializable
enum class PageTurnAnimation {
    Slide,
    Cover,
    Fade,
    None
}

/**
 * 边界过冲阻尼拉动灵敏度预设。
 */
@Serializable
enum class DampedPullSensitivity(val thresholdDp: Float) {
    Low(56f),
    Medium(72f),
    High(96f)
}

/**
 * 屏幕点击交互抽象意图。
 */
@Serializable
enum class ReaderTapAction {
    PrevPage,
    NextPage,
    ToggleControls
}

/** 默认自定义九宫格点击映射预设 */
val DEFAULT_CUSTOM_TAP_GRID_ACTIONS: List<ReaderTapAction> = listOf(
    ReaderTapAction.PrevPage, ReaderTapAction.PrevPage, ReaderTapAction.NextPage,
    ReaderTapAction.PrevPage, ReaderTapAction.ToggleControls, ReaderTapAction.NextPage,
    ReaderTapAction.PrevPage, ReaderTapAction.NextPage, ReaderTapAction.NextPage
)

/**
 * 屏幕翻页热区几何划分模式。
 */
@Serializable
enum class TapZoneLayout {
    LeftRight,
    UpDown,
    EdgeOnly,
    Custom
}

/**
 * 屏幕双击快捷动作配置。
 */
@Serializable
enum class DoubleTapAction {
    None,
    ToggleBookmark,
    ToggleAutoTurn,
    ToggleTheme
}

/**
 * 电子书内部 CSS 样式禁用选项 (6 大精细维度)。
 */
enum class BookCssStyleFilter(val cssClassName: String) {
    Colors("filter-colors"),
    Fonts("filter-fonts"),
    Sizes("filter-sizes"),
    Margins("filter-margins"),
    Alignment("filter-align"),
    Decorations("filter-decorations");

    companion object {
        fun fromNameOrNull(name: String): BookCssStyleFilter? =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }
}

/**
 * 状态栏展示组件类型。
 */
@Serializable
enum class StatusBarComponent {
    ChapterTitle,
    ReadingProgress,
    TimeAndBattery
}

/**
 * 阅读界面顶部与底部状态栏的插槽位置枚举。
 */
@Serializable
enum class StatusBarSlot {
    HeaderLeft, HeaderCenter, HeaderRight,
    FooterLeft, FooterCenter, FooterRight
}

/**
 * 时间与电量指示器的展示形态细分枚举。
 */
@Serializable
enum class TimeBatteryVariant {
    TimeAndIcon,
    TimeAndPercentage,
    TimeAndIconAndPercentage,
    TimeOnly,
    IconOnly,
    PercentageOnly
}

/**
 * 章节标题形态细分枚举。
 */
@Serializable
enum class ChapterTitleVariant {
    TitleOnly,
    TitleAndChapterPages
}

/**
 * 阅读进度形态细分枚举。
 */
@Serializable
enum class ProgressVariant {
    TotalPercentage,
    TotalChapters,
    StandardPages
}

/**
 * 字体排版风格分类（依据 OpenType OS/2 国际标准识别）。
 */
@Serializable
enum class FontClassification {
    Serif,
    SansSerif,
    Script
}

/**
 * 自定义导入的本地字体项。
 */
@Serializable
data class CustomFontItem(
    val id: String,
    val name: String,
    val fileName: String,
    val fileSize: Long = 0L,
    val classification: FontClassification? = null,
    val isVariable: Boolean = false,
    val minWeight: Int = 400,
    val maxWeight: Int = 400,
    val nativeWeight: Int = 400
)

/**
 * 自定义阅读配色主题项。
 */
@Serializable
data class ReaderThemeItem(
    val id: String,
    val name: String,
    val isBuiltIn: Boolean,
    val lightBgHex: String,
    val lightTextHex: String,
    val darkBgHex: String,
    val darkTextHex: String
)

/**
 * 阅读器全局排版、主题、手势与状态栏综合配置模型。
 */
@Serializable
data class ReadingSettings(
    val fontSizeSp: Float = 19f,
    val lineHeightMultiplier: Float = 1.65f,
    val paragraphSpacingDp: Float = 12f,
    val pagePaddingTopDp: Float = 24f,
    val pagePaddingBottomDp: Float = 24f,
    val pagePaddingLeftDp: Float = 18f,
    val pagePaddingRightDp: Float = 18f,
    val selectedThemeId: String = DEFAULT_THEME_ID,
    val customThemes: List<ReaderThemeItem> = emptyList(),
    val themeMode: DarkModePreference = DarkModePreference.System,
    val pageMode: PageMode = PageMode.Paged,
    val writingMode: WritingMode = WritingMode.Auto,

    val dampedPullSensitivity: DampedPullSensitivity = DampedPullSensitivity.Medium,
    val pageTurnAnimation: PageTurnAnimation = PageTurnAnimation.Slide,
    val scrollOverlapDp: Float = 40f,
    val edgeFadeMask: Boolean = false,

    val tapSidesToTurn: Boolean = true,
    val swapTapZones: Boolean = false,
    val oneHandedMode: Boolean = false,
    val tapZoneLayout: TapZoneLayout = TapZoneLayout.LeftRight,
    val customTapGridX1: Float = 0.33f,
    val customTapGridX2: Float = 0.67f,
    val customTapGridY1: Float = 0.33f,
    val customTapGridY2: Float = 0.67f,
    val customTapGridActions: List<ReaderTapAction> = DEFAULT_CUSTOM_TAP_GRID_ACTIONS,

    val autoTurnEnabled: Boolean = false,
    val autoTurnIntervalSeconds: Int = DEFAULT_AUTO_TURN_INTERVAL_SECONDS,
    val doubleTapAction: DoubleTapAction = DoubleTapAction.None,

    val ttsSpeechRate: Float = DEFAULT_TTS_SPEECH_RATE,
    val ttsPitch: Float = DEFAULT_TTS_PITCH,
    val ttsEnginePackage: String = "",
    val ttsVoiceId: String = "",
    val ttsAutoFollow: Boolean = true,

    val volumeKeyTurn: Boolean = true,
    val reverseVolumeKeys: Boolean = false,
    val hapticFeedback: Boolean = false,
    val boundaryHapticFeedback: Boolean = true,
    val keepScreenOn: Boolean = true,
    val followSystemBrightness: Boolean = true,
    val customBrightness: Float = DEFAULT_CUSTOM_BRIGHTNESS,

    val dockActionOrder: List<ReaderDockAction> = DEFAULT_DOCK_ACTION_ORDER,

    val overrideBookFont: Boolean = false,
    val fontPreset: String = "system",
    val customFonts: List<CustomFontItem> = emptyList(),
    val customFontSpecimenText: String = "",
    val fontWeight: Int = 400,
    val customCssTimestamp: Long = 0L,
    val overrideBookLayout: Boolean = false,
    val letterSpacingSp: Float = 0f,
    val wordSpacingSp: Float = 0f,
    val indentChars: Float = 2f,
    val textAlign: String = "justify",
    val isHyphenationEnabled: Boolean = true,
    val disabledCssFilters: Set<String> = emptySet(),

    val headerLeftComponent: StatusBarComponent? = StatusBarComponent.ChapterTitle,
    val headerCenterComponent: StatusBarComponent? = null,
    val headerRightComponent: StatusBarComponent? = null,
    val footerLeftComponent: StatusBarComponent? = StatusBarComponent.TimeAndBattery,
    val footerCenterComponent: StatusBarComponent? = null,
    val footerRightComponent: StatusBarComponent? = StatusBarComponent.ReadingProgress,
    val statusBarFontSizeSp: Float = 11f,
    val statusBarDimmed: Boolean = true,
    val timeBatteryVariant: TimeBatteryVariant = TimeBatteryVariant.TimeAndIcon,
    val chapterTitleVariant: ChapterTitleVariant = ChapterTitleVariant.TitleOnly,
    val progressVariant: ProgressVariant = ProgressVariant.TotalPercentage,
    val standardPageCharCount: Int = 800
) {
    fun getSlotComponent(slot: StatusBarSlot): StatusBarComponent? = when (slot) {
        StatusBarSlot.HeaderLeft -> headerLeftComponent
        StatusBarSlot.HeaderCenter -> headerCenterComponent
        StatusBarSlot.HeaderRight -> headerRightComponent
        StatusBarSlot.FooterLeft -> footerLeftComponent
        StatusBarSlot.FooterCenter -> footerCenterComponent
        StatusBarSlot.FooterRight -> footerRightComponent
    }

    /**
     * 计算影响章节物理分页度量的统一排版布局签名。
     */
    fun computeLayoutSignature(): Int {
        var result = fontSizeSp.hashCode()
        result = 31 * result + lineHeightMultiplier.hashCode()
        result = 31 * result + paragraphSpacingDp.hashCode()
        result = 31 * result + fontPreset.hashCode()
        result = 31 * result + customFonts.hashCode()
        result = 31 * result + fontWeight.hashCode()
        result = 31 * result + customCssTimestamp.hashCode()
        result = 31 * result + letterSpacingSp.hashCode()
        result = 31 * result + wordSpacingSp.hashCode()
        result = 31 * result + indentChars.hashCode()
        result = 31 * result + textAlign.hashCode()
        result = 31 * result + isHyphenationEnabled.hashCode()
        result = 31 * result + overrideBookFont.hashCode()
        result = 31 * result + overrideBookLayout.hashCode()
        result = 31 * result + disabledCssFilters.hashCode()
        result = 31 * result + pageMode.hashCode()
        result = 31 * result + writingMode.hashCode()
        result = 31 * result + scrollOverlapDp.hashCode()
        result = 31 * result + pagePaddingTopDp.hashCode()
        result = 31 * result + pagePaddingBottomDp.hashCode()
        result = 31 * result + pagePaddingLeftDp.hashCode()
        result = 31 * result + pagePaddingRightDp.hashCode()
        return result
    }

    companion object {
        const val DEFAULT_THEME_ID = "wheat"
        const val MIN_CUSTOM_BRIGHTNESS = 0.01f
        const val MAX_CUSTOM_BRIGHTNESS = 1.0f
        const val DEFAULT_CUSTOM_BRIGHTNESS = 0.5f
        const val MIN_AUTO_TURN_INTERVAL_SECONDS = 3
        const val MAX_AUTO_TURN_INTERVAL_SECONDS = 30
        const val DEFAULT_AUTO_TURN_INTERVAL_SECONDS = 5
        const val MIN_TTS_SPEECH_RATE = 0.5f
        const val MAX_TTS_SPEECH_RATE = 3.0f
        const val DEFAULT_TTS_SPEECH_RATE = 1.0f
        const val MIN_TTS_PITCH = 0.5f
        const val MAX_TTS_PITCH = 2.0f
        const val DEFAULT_TTS_PITCH = 1.0f
        val DEFAULT = ReadingSettings()
    }
}
