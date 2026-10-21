package com.dollchestra.aperire.domain.model.reader

import com.dollchestra.aperire.domain.model.PageMode
import com.dollchestra.aperire.domain.model.PageTurnAnimation
import com.dollchestra.aperire.domain.model.ReaderTapAction
import com.dollchestra.aperire.domain.model.ReadingSettings
import com.dollchestra.aperire.domain.model.TapZoneLayout

/**
 * EPUB 配置切片映射器 (SSOT)。
 *
 * 统一将 [ReadingSettings] 领域配置无损映射为 Web Reader 所需的 4 类配置切片契约：
 * 1. Palette: 调色板（背景、文字、图片暗色压暗系数）
 * 2. Typography: 排版（字号、行距、段距、字体、字重、字距、词距、缩进、对齐、连字符、CSS过滤器与分割线）
 * 3. PageMode: 页面与动效模式（水平翻页/垂直连滚、章节隔离、翻页动效、滚动重叠量）
 * 4. Gestures: 交互热区手势
 *
 * 保持 100% 纯 Kotlin，严禁引入 Android 平台依赖。
 */
object EpubSliceMapper {

    /** 暗色模式下对书籍插图施加的默认明度衰减系数 */
    const val DARK_MODE_IMAGE_BRIGHTNESS: Float = 0.82f
    /** 日间模式下的标准图片原始明度系数 */
    const val LIGHT_MODE_IMAGE_BRIGHTNESS: Float = 1.0f

    /**
     * 将字体预设 ID 转换为 Web 标准的 CSS `font-family` 回退序列。
     *
     * @param fontPreset 设置中持久化的字体预设标识
     * @return 适用于 Webview 的 CSS 字体族定义字符串
     */
    fun mapFontFamily(fontPreset: String): String = when (fontPreset) {
        "system", "" -> "system-ui, -apple-system, sans-serif"
        "noto_sans" -> "sans-serif"
        "noto_serif" -> "serif"
        "kaiti" -> "STKaiti, 'KaiTi', '楷体', cursive, serif"
        else -> fontPreset
    }

    /**
     * 映射文本对齐方式为 CSS 标准取值 ("left" | "justify")。
     *
     * @param textAlign 领域设置的对齐取值字符串
     * @return CSS text-align 取值
     */
    fun mapTextAlign(textAlign: String): String =
        if (textAlign == "left") "left" else "justify"

    /**
     * 映射西文连字符断行开关为 CSS hyphens 取值 ("auto" | "none")。
     *
     * @param isHyphenationEnabled 是否启用英文自动断词连字符
     * @return CSS hyphens 取值
     */
    fun mapHyphens(isHyphenationEnabled: Boolean): String =
        if (isHyphenationEnabled) "auto" else "none"

    /**
     * 将繁简转换模式映射为对应配置项。
     *
     * @param chineseVariant 繁简设置模式 (0: 不转换, 1: 简体, 2: 繁体)
     * @return 映射后的字符串标识，0 时返回 null
     */
    fun mapChineseVariant(chineseVariant: Int): String? = when (chineseVariant) {
        1 -> "simplified"
        2 -> "traditional"
        else -> null
    }

    /**
     * 根据书籍样式覆写与过滤规则，计算注入到 Web Reader 的阶段性 HTML 样式类名列表。
     *
     * @param overrideFont 是否强制全局覆写书籍内嵌字体
     * @param overrideLayout 是否强制全局覆写书籍排版边距与对齐
     * @param disabledCssFilters 勾选禁用的 CSS 过滤项标签集合
     * @param chineseVariant 中文简繁转换选项
     * @param isMergeEmptyLinesEnabled 是否合并连续多行空白段落
     * @return 应当激活的 CSS class 名称列表
     */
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

    /**
     * 映射翻页页面模式为 Web 端协议取值 ("paged" | "vertical")。
     *
     * @param pageMode 页面布局模式枚举
     * @return Web Reader 接受的模式字符串
     */
    fun mapPageMode(pageMode: PageMode): String =
        if (pageMode == PageMode.Horizontal) "paged" else "vertical"

    /**
     * 映射翻页动画模式为 Web 端协议取值 ("slide" | "cover" | "fade" | "none")。
     *
     * @param animation 翻页动效枚举
     * @return Web Reader 接受的动效字符串
     */
    fun mapPageTurnAnimation(animation: PageTurnAnimation): String = when (animation) {
        PageTurnAnimation.Slide -> "slide"
        PageTurnAnimation.Cover -> "cover"
        PageTurnAnimation.Fade -> "fade"
        PageTurnAnimation.Curl -> "cover"
        PageTurnAnimation.None -> "none"
    }

    /**
     * 根据是否为暗色模式计算图片亮度缩放系数。
     *
     * @param isDark 当前是否为暗色阅读主题
     * @return 图片滤镜明度系数（日间 1.0f，暗色 0.82f）
     */
    fun mapImageBrightness(isDark: Boolean): Float =
        if (isDark) DARK_MODE_IMAGE_BRIGHTNESS else LIGHT_MODE_IMAGE_BRIGHTNESS

    /**
     * 构造调色板应用入站指令。
     *
     * @param bgHex 背景色十六进制串
     * @param fgHex 前景文字十六进制串
     * @param isDark 是否为暗色主题
     * @return 强类型 [ReaderInboundCommand.ApplyPalette] 指令
     */
    fun createPaletteCommand(
        bgHex: String,
        fgHex: String,
        isDark: Boolean
    ): ReaderInboundCommand.ApplyPalette = ReaderInboundCommand.ApplyPalette(
        bgHex = bgHex,
        fgHex = fgHex,
        imgBrightness = mapImageBrightness(isDark)
    )

    /**
     * 依据当前阅读设置构造全量排版应用入站指令。
     *
     * @param settings 当前生效的阅读配置模型
     * @return 强类型 [ReaderInboundCommand.ApplyTypography] 指令
     */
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

    /**
     * 构造页面与翻页动效模式切换入站指令。
     *
     * @param settings 当前阅读配置
     * @param scrollOverlapPx 垂直滚动时翻页按键的视口重叠保留高度 (px)
     * @return 强类型 [ReaderInboundCommand.SetPageMode] 指令
     */
    fun createPageModeCommand(
        settings: ReadingSettings,
        scrollOverlapPx: Float
    ): ReaderInboundCommand.SetPageMode = ReaderInboundCommand.SetPageMode(
        mode = mapPageMode(settings.pageMode),
        animation = mapPageTurnAnimation(settings.pageTurnAnimation),
        scrollOverlapPx = scrollOverlapPx
    )

    /**
     * 构造手势热区动态更新入站指令。
     *
     * @param settings 当前阅读配置
     * @return 强类型 [ReaderInboundCommand.UpdateGestures] 指令
     */
    fun createGesturesCommand(settings: ReadingSettings): ReaderInboundCommand.UpdateGestures =
        ReaderInboundCommand.UpdateGestures(
            tapConfig = settings.toTapConfig()
        )

    /**
     * 组装首屏注入给 Webview 的零闪烁全局配置模型。
     *
     * @param chapterIndex 目标章节索引
     * @param initialProgress 章节内初始相对进度 [0f, 1f]
     * @param initialCharOffset 章节内初始字符绝对偏移
     * @param settings 当前阅读设置
     * @param bgHex 背景色十六进制值
     * @param fgHex 前景文字十六进制值
     * @param isDark 是否为暗色主题
     * @param scrollOverlapPx 连滚模式换页重叠高度
     * @param totalChapters 全书总章节数
     * @param minChapterIndex 最小正文起始章节序号
     * @param chapterUrls 全书章节资源定位列表
     * @param requestId 本次导航代际请求 ID
     * @return 组装完整的 [InitialReaderConfig] 实体
     */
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
        fontSizeSp = settings.fontSizeSp,
        lineHeightMultiplier = settings.lineHeightMultiplier,
        pageMode = mapPageMode(settings.pageMode),
        pageTurnAnimation = mapPageTurnAnimation(settings.pageTurnAnimation),
        paragraphSpacingDp = settings.paragraphSpacingDp,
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
 *
 * @return 对应的 [TapConfig] 实体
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
