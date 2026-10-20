package com.dollchestra.aperire.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class PageMode {
    Horizontal,
    Vertical
}


@Serializable
enum class PageTurnAnimation {
    Slide,  // 平移滑动
    Cover,  // 覆盖翻页
    Fade,   // 呼吸淡入
    Curl,   // 仿真拟真
    None    // 无动画秒切
}

@Serializable
enum class DampedPullSensitivity(val thresholdDp: Float) {
    Low(56f),
    Medium(72f),
    High(96f)
}

@Serializable
enum class ReaderTapAction {
    PrevPage,
    NextPage,
    ToggleControls
}

val DEFAULT_CUSTOM_TAP_GRID_ACTIONS: List<ReaderTapAction> = listOf(
    ReaderTapAction.PrevPage, ReaderTapAction.PrevPage, ReaderTapAction.NextPage,
    ReaderTapAction.PrevPage, ReaderTapAction.ToggleControls, ReaderTapAction.NextPage,
    ReaderTapAction.PrevPage, ReaderTapAction.NextPage, ReaderTapAction.NextPage
)

@Serializable
enum class TapZoneLayout {
    LeftRight,  // 左右分栏
    UpDown,     // 上下分栏
    EdgeOnly,   // 仅边缘触发
    Custom      // 自定义九宫格
}

@Serializable
enum class DoubleTapAction {
    None,           // 无动作（防误触）
    ToggleBookmark, // 添加/移除书签
    ToggleAutoTurn, // 启停自动翻页
    ToggleTheme     // 切换日间/夜间
}

@Serializable
enum class ReadingThemePreset(val id: String) {
    Paper("paper"),       // 纸墨（经典正统黑白）
    Wheat("wheat"),       // 麦黄（温润复古纸色）
    Grass("grass"),       // 青草（清新素雅护眼）
    DeepSea("deep_sea"),  // 深海（沉浸静谧暗蓝）
    Sunset("sunset")      // 日落（暮色晚霞暖阳）
}

@Serializable
enum class StatusBarComponent {
    ChapterTitle,    // 当前章节标题
    ReadingProgress, // 阅读进度
    TimeAndBattery   // 时间与电量联合组件
}

@Serializable
enum class StatusBarSlot {
    HeaderLeft, HeaderCenter, HeaderRight,
    FooterLeft, FooterCenter, FooterRight
}

@Serializable
enum class TimeBatteryVariant {
    TimeAndIcon,              // 23:45 🔋
    TimeAndPercentage,        // 23:45 85%
    TimeAndIconAndPercentage, // 23:45 🔋 85%
    TimeOnly,                 // 23:45
    IconOnly,                 // 🔋
    PercentageOnly            // 85%
}

@Serializable
enum class ChapterTitleVariant {
    TitleOnly,            // 第一章 序幕初现
    TitleAndChapterPages  // 第一章 序幕初现 · 1/62
}

@Serializable
enum class ProgressVariant {
    TotalPercentage, // 45.8%
    TotalChapters,   // 15 / 120 章
    StandardPages    // P. 124 / 450 页
}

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

@Serializable
data class ReadingSettings(
    val fontSizeSp: Float = 19f,
    val lineHeightMultiplier: Float = 1.65f,
    val paragraphSpacingDp: Float = 12f,
    val pagePaddingHorizontalDp: Float = 18f,
    val pagePaddingVerticalDp: Float = 24f,
    val pagePaddingTopDp: Float = 24f,
    val pagePaddingBottomDp: Float = 24f,
    val pagePaddingLeftDp: Float = 18f,
    val pagePaddingRightDp: Float = 18f,
    val themePreset: ReadingThemePreset = ReadingThemePreset.Wheat,
    val selectedThemeId: String = "wheat",
    val customThemes: List<ReaderThemeItem> = emptyList(),
    val themeFollowSystem: Boolean = true,
    val themeManualDarkMode: Boolean = false,
    val pageMode: PageMode = PageMode.Horizontal,

    // 翻页模式专属 (公共项)
    val dampedPullSensitivity: DampedPullSensitivity = DampedPullSensitivity.Medium,

    // 水平翻页模式专属
    val pageTurnAnimation: PageTurnAnimation = PageTurnAnimation.Slide,

    // 垂直滚动模式专属
    val scrollOverlapDp: Float = 40f,
    val edgeFadeMask: Boolean = false,
    val hideScrollBar: Boolean = false,

    // 触控与点击翻页（通用）
    val tapSidesToTurn: Boolean = true,
    val swapTapZones: Boolean = false,
    val oneHandedMode: Boolean = false,
    val tapZoneLayout: TapZoneLayout = TapZoneLayout.LeftRight,
    val customTapGridX1: Float = 0.33f,
    val customTapGridX2: Float = 0.67f,
    val customTapGridY1: Float = 0.33f,
    val customTapGridY2: Float = 0.67f,
    val customTapGridActions: List<ReaderTapAction> = DEFAULT_CUSTOM_TAP_GRID_ACTIONS,

    // 自动翻页与手势
    val autoTurnEnabled: Boolean = false,
    val autoTurnIntervalSeconds: Int = 5,
    val doubleTapAction: DoubleTapAction = DoubleTapAction.None,

    // 通用按键与触控反馈
    val volumeKeyTurn: Boolean = true,
    val reverseVolumeKeys: Boolean = false,
    val hapticFeedback: Boolean = false,
    val boundaryHapticFeedback: Boolean = true,
    val keepScreenOn: Boolean = true,

    // 排版全要素 (Typography & Layout)
    val overrideBookFont: Boolean = false,
    val fontPreset: String = "system",
    val fontWeight: Int = 400,
    val overrideBookLayout: Boolean = false,
    val letterSpacingSp: Float = 0f,
    val wordSpacingSp: Float = 0f,
    val indentChars: Float = 2f,
    val textAlign: String = "justify",
    val isHyphenationEnabled: Boolean = true,
    val disabledCssFilters: Set<String> = emptySet(),
    val chineseVariant: Int = 0,
    val isMergeEmptyLinesEnabled: Boolean = true,

    // 阅读状态栏 (Header & Footer Status Bar)
    val headerLeftComponent: StatusBarComponent? = StatusBarComponent.ChapterTitle,
    val headerCenterComponent: StatusBarComponent? = null,
    val headerRightComponent: StatusBarComponent? = null,
    val footerLeftComponent: StatusBarComponent? = StatusBarComponent.ReadingProgress,
    val footerCenterComponent: StatusBarComponent? = null,
    val footerRightComponent: StatusBarComponent? = StatusBarComponent.TimeAndBattery,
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

    companion object {
        /** 全工程唯一的设置默认值基准 */
        val DEFAULT = ReadingSettings()
    }
}
