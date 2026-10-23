package com.dollchestra.aperire.domain.reader.service

import com.dollchestra.aperire.domain.reader.protocol.InitialReaderConfig
import com.dollchestra.aperire.domain.reader.protocol.ReaderHyphens
import com.dollchestra.aperire.domain.reader.protocol.ReaderInboundCommand
import com.dollchestra.aperire.domain.reader.protocol.ReaderPageMode
import com.dollchestra.aperire.domain.reader.protocol.ReaderPageTurnAnimation
import com.dollchestra.aperire.domain.reader.protocol.ReaderTextAlign
import com.dollchestra.aperire.domain.reader.protocol.TapConfig
import com.dollchestra.aperire.domain.model.settings.PageMode
import com.dollchestra.aperire.domain.model.settings.PageTurnAnimation as SettingsTurnAnimation
import com.dollchestra.aperire.domain.model.settings.ReaderTapAction
import com.dollchestra.aperire.domain.model.settings.ReadingSettings
import com.dollchestra.aperire.domain.model.settings.TapZoneLayout
import com.dollchestra.aperire.domain.reader.math.DampedOverscrollMath

/**
 * EPUB 配置切片映射器 (SSOT)。
 *
 * 统一将 [ReadingSettings] 领域配置无损映射为 Web Reader 所需的各类配置切片契约。
 * 保持 100% 纯 Kotlin，零 Android 平台依赖。
 */
object EpubSliceMapper {

    const val DARK_MODE_IMAGE_BRIGHTNESS: Float = 0.82f
    const val LIGHT_MODE_IMAGE_BRIGHTNESS: Float = 1.0f

    fun mapFontFamily(fontPreset: String): String = when (fontPreset) {
        "system", "" -> "system-ui, -apple-system, sans-serif"
        "noto_sans" -> "sans-serif"
        "noto_serif" -> "serif"
        "kaiti" -> "STKaiti, 'KaiTi', '楷体', cursive, serif"
        else -> fontPreset
    }

    fun mapTextAlign(textAlign: String): ReaderTextAlign =
        if (textAlign == "left") ReaderTextAlign.LEFT else ReaderTextAlign.JUSTIFY

    fun mapHyphens(isHyphenationEnabled: Boolean): ReaderHyphens =
        if (isHyphenationEnabled) ReaderHyphens.AUTO else ReaderHyphens.NONE

    fun mapChineseVariant(chineseVariant: Int): String? = when (chineseVariant) {
        1 -> "simplified"
        2 -> "traditional"
        else -> null
    }

    fun mapStyleClasses(
        overrideFont: Boolean,
        overrideLayout: Boolean,
        disabledCssFilters: Collection<String>,
        chineseVariant: Int = 0,
        isMergeEmptyLinesEnabled: Boolean = false
    ): List<String> = buildList {
        if (overrideFont) add("override-font")
        if (overrideLayout) add("override-layout")
        if (isMergeEmptyLinesEnabled) add("merge-empty-lines")
        for (filter in disabledCssFilters) {
            when (filter) {
                "Colors" -> add("filter-colors")
                "Fonts" -> add("filter-fonts")
                "Sizes" -> add("filter-sizes")
                "Margins" -> add("filter-margins")
                "Alignment" -> add("filter-align")
                "Decorations" -> add("filter-decorations")
            }
        }
        when (chineseVariant) {
            1 -> add("chinese-simplified")
            2 -> add("chinese-traditional")
        }
    }

    fun mapPageMode(pageMode: PageMode): ReaderPageMode =
        if (pageMode == PageMode.Horizontal) ReaderPageMode.PAGED else ReaderPageMode.VERTICAL

    fun mapPageTurnAnimation(animation: SettingsTurnAnimation): ReaderPageTurnAnimation = when (animation) {
        SettingsTurnAnimation.Slide -> ReaderPageTurnAnimation.SLIDE
        SettingsTurnAnimation.Cover -> ReaderPageTurnAnimation.COVER
        SettingsTurnAnimation.Fade -> ReaderPageTurnAnimation.FADE
        SettingsTurnAnimation.Curl -> ReaderPageTurnAnimation.COVER
        SettingsTurnAnimation.None -> ReaderPageTurnAnimation.NONE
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
        imgBrightness = mapImageBrightness(isDark)
    )

    fun createTypographyCommand(
        settings: ReadingSettings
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
            disabledCssFilters = settings.disabledCssFilters,
            chineseVariant = settings.chineseVariant,
            isMergeEmptyLinesEnabled = settings.isMergeEmptyLinesEnabled
        )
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

    /**
     * 计算影响章节物理分页度量的统一排版布局签名。
     */
    fun computeLayoutSignature(settings: ReadingSettings): Int {
        var result = createTypographyCommand(settings).hashCode()
        result = 31 * result + settings.pageMode.hashCode()
        result = 31 * result + settings.scrollOverlapDp.hashCode()
        result = 31 * result + settings.pagePaddingTopDp.hashCode()
        result = 31 * result + settings.pagePaddingBottomDp.hashCode()
        result = 31 * result + settings.pagePaddingLeftDp.hashCode()
        result = 31 * result + settings.pagePaddingRightDp.hashCode()
        return result
    }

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
        requestId: Long = 0L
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
            disabledCssFilters = settings.disabledCssFilters,
            chineseVariant = settings.chineseVariant,
            isMergeEmptyLinesEnabled = settings.isMergeEmptyLinesEnabled
        ),
        totalChapters = totalChapters,
        minChapterIndex = minChapterIndex,
        chapterUrls = chapterUrls,
        tapConfig = settings.toTapConfig(),
        requestId = requestId
    )
}

/**
 * 将 [ReadingSettings] 中的手势热区配置转换为 Web 协议格式的 [TapConfig]。
 */
fun ReadingSettings.toTapConfig(): TapConfig {
    val layoutStr = when (tapZoneLayout) {
        TapZoneLayout.LeftRight -> "left_right"
        TapZoneLayout.UpDown -> "up_down"
        TapZoneLayout.EdgeOnly -> "edge_only"
        TapZoneLayout.Custom -> "custom"
    }
    val actionsStr = customTapGridActions.map { action ->
        when (action) {
            ReaderTapAction.PrevPage -> "prev"
            ReaderTapAction.NextPage -> "next"
            ReaderTapAction.ToggleControls -> "toggle"
        }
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
        pullThresholdDp = this.dampedPullSensitivity.thresholdDp
    )
}
