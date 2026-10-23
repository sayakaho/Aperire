package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import com.dollchestra.aperire.domain.model.settings.DoubleTapAction
import com.dollchestra.aperire.domain.model.settings.PageMode
import com.dollchestra.aperire.domain.model.settings.PageTurnAnimation
import com.dollchestra.aperire.domain.model.settings.DampedPullSensitivity
import com.dollchestra.aperire.domain.model.settings.ReadingSettings
import com.dollchestra.aperire.domain.model.settings.DEFAULT_CUSTOM_TAP_GRID_ACTIONS
import com.dollchestra.aperire.domain.model.settings.ReaderTapAction
import com.dollchestra.aperire.domain.model.settings.ReadingThemePreset
import com.dollchestra.aperire.domain.model.settings.TapZoneLayout
import com.dollchestra.aperire.domain.model.settings.StatusBarComponent
import com.dollchestra.aperire.domain.model.settings.StatusBarSlot
import com.dollchestra.aperire.domain.model.settings.TimeBatteryVariant
import com.dollchestra.aperire.domain.model.settings.ChapterTitleVariant
import com.dollchestra.aperire.domain.model.settings.ProgressVariant
import com.dollchestra.aperire.domain.model.settings.ReaderThemeItem

private val Context.dataStore by preferencesDataStore(name = "reading_settings")

/**
 * 阅读器排版要素、翻页动效、触控交互与状态栏槽位偏好持久化数据源。
 *
 * 职责与业务边界：
 * - 负责全量排版参数（字号、行高、段距、内边距、字间距、对齐方式、繁简转换等）的持久化；
 * - 负责翻页模式（平移、仿真、覆盖、垂直连续滚动）、触控热区分割、音量键翻页与双击动作的持久化；
 * - 负责阅读状态栏顶部与底部六个槽位组件挂载配置及自定义主题序列化存储；
 * - 不负责具体的排版分片（由 TextPaginator 负责）或 Web Reader DOM 渲染（由 Web Reader 桥接层负责）。
 *
 * 生命周期与托管约束：
 * - 由全局单例提供者或 ReaderViewModel 依赖持有，生命周期跟随 Application [Context]。
 *
 * 并发与线程安全模型：
 * - 依托 DataStore 内部不可变快照流与写互斥锁保障并发一致性，支持多协程高频提交更新。
 */
class ReadingSettingsStore(private val context: Context) {

    private object Keys {
        val FONT_SIZE = floatPreferencesKey("font_size_sp")
        val LINE_HEIGHT_MULTIPLIER = floatPreferencesKey("line_height_multiplier")
        val PARAGRAPH_SPACING = floatPreferencesKey("paragraph_spacing_dp")
        val PADDING_TOP = floatPreferencesKey("padding_top_dp")
        val PADDING_BOTTOM = floatPreferencesKey("padding_bottom_dp")
        val PADDING_LEFT = floatPreferencesKey("padding_left_dp")
        val PADDING_RIGHT = floatPreferencesKey("padding_right_dp")
        val THEME_PRESET = stringPreferencesKey("theme_preset")
        val SELECTED_THEME_ID = stringPreferencesKey("selected_theme_id")
        val CUSTOM_THEMES_SERIALIZED = stringPreferencesKey("custom_themes_serialized")
        val THEME_FOLLOW_SYSTEM = booleanPreferencesKey("theme_follow_system")
        val THEME_MANUAL_DARK_MODE = booleanPreferencesKey("theme_manual_dark_mode")
        val PAGE_MODE = stringPreferencesKey("page_mode")

        // 翻页模式专属 (公共项)
        val DAMPED_PULL_SENSITIVITY = stringPreferencesKey("damped_pull_sensitivity")

        // 水平翻页模式专属
        val PAGE_TURN_ANIMATION = stringPreferencesKey("page_turn_animation")

        // 垂直滚动模式专属
        val SCROLL_OVERLAP_DP = floatPreferencesKey("scroll_overlap_dp")
        val EDGE_FADE_MASK = booleanPreferencesKey("edge_fade_mask")
        val HIDE_SCROLL_BAR = booleanPreferencesKey("hide_scroll_bar")

        // 触控与点击翻页（通用）
        val TAP_SIDES_TO_TURN = booleanPreferencesKey("tap_sides_to_turn")
        val SWAP_TAP_ZONES = booleanPreferencesKey("swap_tap_zones")
        val ONE_HANDED_MODE = booleanPreferencesKey("one_handed_mode")
        val TAP_ZONE_LAYOUT = stringPreferencesKey("tap_zone_layout")
        val CUSTOM_TAP_GRID_X1 = floatPreferencesKey("custom_tap_grid_x1")
        val CUSTOM_TAP_GRID_X2 = floatPreferencesKey("custom_tap_grid_x2")
        val CUSTOM_TAP_GRID_Y1 = floatPreferencesKey("custom_tap_grid_y1")
        val CUSTOM_TAP_GRID_Y2 = floatPreferencesKey("custom_tap_grid_y2")
        val CUSTOM_TAP_GRID_ACTIONS = stringPreferencesKey("custom_tap_grid_actions")

        // 自动翻页与手势
        val AUTO_TURN_ENABLED = booleanPreferencesKey("auto_turn_enabled")
        val AUTO_TURN_INTERVAL_SECONDS = intPreferencesKey("auto_turn_interval_seconds")
        val DOUBLE_TAP_ACTION = stringPreferencesKey("double_tap_action")

        // 通用按键与触控反馈
        val VOLUME_KEY_TURN = booleanPreferencesKey("volume_key_turn")
        val REVERSE_VOLUME_KEYS = booleanPreferencesKey("reverse_volume_keys")
        val HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback")
        val BOUNDARY_HAPTIC_FEEDBACK = booleanPreferencesKey("boundary_haptic_feedback")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")

        // 排版全要素 (Typography & Layout)
        val OVERRIDE_BOOK_FONT = booleanPreferencesKey("override_book_font")
        val FONT_PRESET = stringPreferencesKey("font_preset")
        val FONT_WEIGHT = intPreferencesKey("font_weight")
        val OVERRIDE_BOOK_LAYOUT = booleanPreferencesKey("override_book_layout")
        val LETTER_SPACING = floatPreferencesKey("letter_spacing_sp")
        val WORD_SPACING = floatPreferencesKey("word_spacing_sp")
        val INDENT_CHARS = floatPreferencesKey("indent_chars")
        val TEXT_ALIGN = stringPreferencesKey("text_align")
        val IS_HYPHENATION_ENABLED = booleanPreferencesKey("is_hyphenation_enabled")
        val DISABLED_CSS_FILTERS = stringSetPreferencesKey("disabled_css_filters")
        val CHINESE_VARIANT = intPreferencesKey("chinese_variant")
        val IS_MERGE_EMPTY_LINES_ENABLED = booleanPreferencesKey("is_merge_empty_lines_enabled")

        // 阅读状态栏 (Header & Footer Status Bar)
        val HEADER_LEFT_COMPONENT = stringPreferencesKey("status_bar_header_left")
        val HEADER_CENTER_COMPONENT = stringPreferencesKey("status_bar_header_center")
        val HEADER_RIGHT_COMPONENT = stringPreferencesKey("status_bar_header_right")
        val FOOTER_LEFT_COMPONENT = stringPreferencesKey("status_bar_footer_left")
        val FOOTER_CENTER_COMPONENT = stringPreferencesKey("status_bar_footer_center")
        val FOOTER_RIGHT_COMPONENT = stringPreferencesKey("status_bar_footer_right")
        val STATUS_BAR_FONT_SIZE = floatPreferencesKey("status_bar_font_size_sp")
        val STATUS_BAR_DIMMED = booleanPreferencesKey("status_bar_dimmed")
        val TIME_BATTERY_VARIANT = stringPreferencesKey("status_bar_time_battery_variant")
        val CHAPTER_TITLE_VARIANT = stringPreferencesKey("status_bar_chapter_title_variant")
        val PROGRESS_VARIANT = stringPreferencesKey("status_bar_progress_variant")
        val STANDARD_PAGE_CHAR_COUNT = intPreferencesKey("status_bar_standard_page_char_count")
    }

    private fun parseStatusBarComponent(raw: String?, default: StatusBarComponent?): StatusBarComponent? {
        if (raw == null) return default
        if (raw == "NONE" || raw.isBlank()) return null
        return runCatching { StatusBarComponent.valueOf(raw) }.getOrNull()
    }

    private fun parseCustomThemes(raw: String?): List<ReaderThemeItem> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split("\n").mapNotNull { line ->
            val parts = line.split("|")
            if (parts.size >= 7) {
                ReaderThemeItem(
                    id = parts[0],
                    name = parts[1],
                    isBuiltIn = parts[2] == "1",
                    lightBgHex = parts[3],
                    lightTextHex = parts[4],
                    darkBgHex = parts[5],
                    darkTextHex = parts[6]
                )
            } else null
        }
    }

    private fun serializeCustomThemes(themes: List<ReaderThemeItem>): String {
        return themes.joinToString("\n") {
            "${it.id}|${it.name}|${if (it.isBuiltIn) 1 else 0}|${it.lightBgHex}|${it.lightTextHex}|${it.darkBgHex}|${it.darkTextHex}"
        }
    }

    /** 响应式监听全局阅读偏好设置项快照流 */
    val settingsFlow: Flow<ReadingSettings> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
        val default = ReadingSettings.DEFAULT
        val themePresetName = preferences[Keys.THEME_PRESET] ?: default.themePreset.name
        val pageModeName = preferences[Keys.PAGE_MODE] ?: default.pageMode.name
        val pageTurnAnimationName = preferences[Keys.PAGE_TURN_ANIMATION] ?: default.pageTurnAnimation.name
        val tapZoneLayoutName = preferences[Keys.TAP_ZONE_LAYOUT] ?: default.tapZoneLayout.name
        val doubleTapActionName = preferences[Keys.DOUBLE_TAP_ACTION] ?: default.doubleTapAction.name
        val customTapGridActionsRaw = preferences[Keys.CUSTOM_TAP_GRID_ACTIONS]
        val customTapGridActions = if (!customTapGridActionsRaw.isNullOrBlank()) {
            val names = customTapGridActionsRaw.split(",")
            if (names.size == 9) {
                names.map { name ->
                    runCatching { ReaderTapAction.valueOf(name.trim()) }.getOrDefault(ReaderTapAction.ToggleControls)
                }
            } else {
                default.customTapGridActions
            }
        } else {
            default.customTapGridActions
        }

        val headerLeft = parseStatusBarComponent(preferences[Keys.HEADER_LEFT_COMPONENT], default.headerLeftComponent)
        val headerCenter = parseStatusBarComponent(preferences[Keys.HEADER_CENTER_COMPONENT], default.headerCenterComponent)
        val headerRight = parseStatusBarComponent(preferences[Keys.HEADER_RIGHT_COMPONENT], default.headerRightComponent)
        val footerLeft = parseStatusBarComponent(preferences[Keys.FOOTER_LEFT_COMPONENT], default.footerLeftComponent)
        val footerCenter = parseStatusBarComponent(preferences[Keys.FOOTER_CENTER_COMPONENT], default.footerCenterComponent)
        val footerRight = parseStatusBarComponent(preferences[Keys.FOOTER_RIGHT_COMPONENT], default.footerRightComponent)

        val timeBatteryVariant = runCatching {
            TimeBatteryVariant.valueOf(preferences[Keys.TIME_BATTERY_VARIANT] ?: "")
        }.getOrDefault(default.timeBatteryVariant)

        val chapterTitleVariant = runCatching {
            ChapterTitleVariant.valueOf(preferences[Keys.CHAPTER_TITLE_VARIANT] ?: "")
        }.getOrDefault(default.chapterTitleVariant)

        val progressVariant = preferences[Keys.PROGRESS_VARIANT]?.let { raw ->
            runCatching { ProgressVariant.valueOf(raw) }.getOrNull()
        } ?: default.progressVariant

        val statusBarFontSizeSp = preferences[Keys.STATUS_BAR_FONT_SIZE] ?: default.statusBarFontSizeSp
        val statusBarDimmed = preferences[Keys.STATUS_BAR_DIMMED] ?: default.statusBarDimmed
        val standardPageCharCount = preferences[Keys.STANDARD_PAGE_CHAR_COUNT] ?: default.standardPageCharCount

        val paddingTop = preferences[Keys.PADDING_TOP] ?: default.pagePaddingTopDp
        val paddingBottom = preferences[Keys.PADDING_BOTTOM] ?: default.pagePaddingBottomDp
        val paddingLeft = preferences[Keys.PADDING_LEFT] ?: default.pagePaddingLeftDp
        val paddingRight = preferences[Keys.PADDING_RIGHT] ?: default.pagePaddingRightDp
        val selectedThemeId = preferences[Keys.SELECTED_THEME_ID] ?: default.selectedThemeId
        val customThemes = parseCustomThemes(preferences[Keys.CUSTOM_THEMES_SERIALIZED])
        val themeFollowSystem = preferences[Keys.THEME_FOLLOW_SYSTEM] ?: default.themeFollowSystem
        val themeManualDarkMode = preferences[Keys.THEME_MANUAL_DARK_MODE] ?: default.themeManualDarkMode

        ReadingSettings(
            fontSizeSp = preferences[Keys.FONT_SIZE] ?: default.fontSizeSp,
            lineHeightMultiplier = preferences[Keys.LINE_HEIGHT_MULTIPLIER] ?: default.lineHeightMultiplier,
            paragraphSpacingDp = preferences[Keys.PARAGRAPH_SPACING] ?: default.paragraphSpacingDp,
            pagePaddingTopDp = paddingTop,
            pagePaddingBottomDp = paddingBottom,
            pagePaddingLeftDp = paddingLeft,
            pagePaddingRightDp = paddingRight,
            themePreset = preferences[Keys.THEME_PRESET]?.let { name ->
                runCatching { ReadingThemePreset.valueOf(name) }.getOrNull()
            } ?: default.themePreset,
            selectedThemeId = selectedThemeId,
            customThemes = customThemes,
            themeFollowSystem = themeFollowSystem,
            themeManualDarkMode = themeManualDarkMode,
            pageMode = runCatching { PageMode.valueOf(pageModeName) }.getOrDefault(default.pageMode),
            dampedPullSensitivity = runCatching {
                DampedPullSensitivity.valueOf(preferences[Keys.DAMPED_PULL_SENSITIVITY] ?: "")
            }.getOrDefault(default.dampedPullSensitivity),
            pageTurnAnimation = runCatching { PageTurnAnimation.valueOf(pageTurnAnimationName) }.getOrDefault(default.pageTurnAnimation),
            scrollOverlapDp = preferences[Keys.SCROLL_OVERLAP_DP] ?: default.scrollOverlapDp,
            edgeFadeMask = preferences[Keys.EDGE_FADE_MASK] ?: default.edgeFadeMask,
            hideScrollBar = preferences[Keys.HIDE_SCROLL_BAR] ?: default.hideScrollBar,
            tapSidesToTurn = preferences[Keys.TAP_SIDES_TO_TURN] ?: default.tapSidesToTurn,
            swapTapZones = preferences[Keys.SWAP_TAP_ZONES] ?: default.swapTapZones,
            oneHandedMode = preferences[Keys.ONE_HANDED_MODE] ?: default.oneHandedMode,
            tapZoneLayout = runCatching { TapZoneLayout.valueOf(tapZoneLayoutName) }.getOrDefault(default.tapZoneLayout),
            customTapGridX1 = preferences[Keys.CUSTOM_TAP_GRID_X1] ?: default.customTapGridX1,
            customTapGridX2 = preferences[Keys.CUSTOM_TAP_GRID_X2] ?: default.customTapGridX2,
            customTapGridY1 = preferences[Keys.CUSTOM_TAP_GRID_Y1] ?: default.customTapGridY1,
            customTapGridY2 = preferences[Keys.CUSTOM_TAP_GRID_Y2] ?: default.customTapGridY2,
            customTapGridActions = customTapGridActions,
            autoTurnEnabled = preferences[Keys.AUTO_TURN_ENABLED] ?: default.autoTurnEnabled,
            autoTurnIntervalSeconds = preferences[Keys.AUTO_TURN_INTERVAL_SECONDS] ?: default.autoTurnIntervalSeconds,
            doubleTapAction = runCatching { DoubleTapAction.valueOf(doubleTapActionName) }.getOrDefault(default.doubleTapAction),
            volumeKeyTurn = preferences[Keys.VOLUME_KEY_TURN] ?: default.volumeKeyTurn,
            reverseVolumeKeys = preferences[Keys.REVERSE_VOLUME_KEYS] ?: default.reverseVolumeKeys,
            hapticFeedback = preferences[Keys.HAPTIC_FEEDBACK] ?: default.hapticFeedback,
            boundaryHapticFeedback = preferences[Keys.BOUNDARY_HAPTIC_FEEDBACK] ?: default.boundaryHapticFeedback,
            keepScreenOn = preferences[Keys.KEEP_SCREEN_ON] ?: default.keepScreenOn,
            overrideBookFont = preferences[Keys.OVERRIDE_BOOK_FONT] ?: default.overrideBookFont,
            fontPreset = preferences[Keys.FONT_PRESET] ?: default.fontPreset,
            fontWeight = preferences[Keys.FONT_WEIGHT] ?: default.fontWeight,
            overrideBookLayout = preferences[Keys.OVERRIDE_BOOK_LAYOUT] ?: default.overrideBookLayout,
            letterSpacingSp = preferences[Keys.LETTER_SPACING] ?: default.letterSpacingSp,
            wordSpacingSp = preferences[Keys.WORD_SPACING] ?: default.wordSpacingSp,
            indentChars = preferences[Keys.INDENT_CHARS] ?: default.indentChars,
            textAlign = preferences[Keys.TEXT_ALIGN] ?: default.textAlign,
            isHyphenationEnabled = preferences[Keys.IS_HYPHENATION_ENABLED] ?: default.isHyphenationEnabled,
            disabledCssFilters = preferences[Keys.DISABLED_CSS_FILTERS] ?: default.disabledCssFilters,
            chineseVariant = preferences[Keys.CHINESE_VARIANT] ?: default.chineseVariant,
            isMergeEmptyLinesEnabled = preferences[Keys.IS_MERGE_EMPTY_LINES_ENABLED] ?: default.isMergeEmptyLinesEnabled,
            headerLeftComponent = headerLeft,
            headerCenterComponent = headerCenter,
            headerRightComponent = headerRight,
            footerLeftComponent = footerLeft,
            footerCenterComponent = footerCenter,
            footerRightComponent = footerRight,
            statusBarFontSizeSp = statusBarFontSizeSp,
            statusBarDimmed = statusBarDimmed,
            timeBatteryVariant = timeBatteryVariant,
            chapterTitleVariant = chapterTitleVariant,
            progressVariant = progressVariant,
            standardPageCharCount = standardPageCharCount
        )
    }

    /**
     * 全量更新阅读设置。
     *
     * @param settings 待写入的完整阅读设置实体
     */
    suspend fun updateSettings(settings: ReadingSettings) {
        context.dataStore.edit { preferences ->
            preferences[Keys.FONT_SIZE] = settings.fontSizeSp
            preferences[Keys.LINE_HEIGHT_MULTIPLIER] = settings.lineHeightMultiplier
            preferences[Keys.PARAGRAPH_SPACING] = settings.paragraphSpacingDp
            preferences[Keys.PADDING_TOP] = settings.pagePaddingTopDp
            preferences[Keys.PADDING_BOTTOM] = settings.pagePaddingBottomDp
            preferences[Keys.PADDING_LEFT] = settings.pagePaddingLeftDp
            preferences[Keys.PADDING_RIGHT] = settings.pagePaddingRightDp
            preferences[Keys.THEME_PRESET] = settings.themePreset.name
            preferences[Keys.SELECTED_THEME_ID] = settings.selectedThemeId
            preferences[Keys.CUSTOM_THEMES_SERIALIZED] = serializeCustomThemes(settings.customThemes)
            preferences[Keys.THEME_FOLLOW_SYSTEM] = settings.themeFollowSystem
            preferences[Keys.THEME_MANUAL_DARK_MODE] = settings.themeManualDarkMode
            preferences[Keys.PAGE_MODE] = settings.pageMode.name
            preferences[Keys.DAMPED_PULL_SENSITIVITY] = settings.dampedPullSensitivity.name
            preferences[Keys.PAGE_TURN_ANIMATION] = settings.pageTurnAnimation.name
            preferences[Keys.SCROLL_OVERLAP_DP] = settings.scrollOverlapDp
            preferences[Keys.EDGE_FADE_MASK] = settings.edgeFadeMask
            preferences[Keys.HIDE_SCROLL_BAR] = settings.hideScrollBar
            preferences[Keys.TAP_SIDES_TO_TURN] = settings.tapSidesToTurn
            preferences[Keys.SWAP_TAP_ZONES] = settings.swapTapZones
            preferences[Keys.ONE_HANDED_MODE] = settings.oneHandedMode
            preferences[Keys.TAP_ZONE_LAYOUT] = settings.tapZoneLayout.name
            preferences[Keys.CUSTOM_TAP_GRID_X1] = settings.customTapGridX1
            preferences[Keys.CUSTOM_TAP_GRID_X2] = settings.customTapGridX2
            preferences[Keys.CUSTOM_TAP_GRID_Y1] = settings.customTapGridY1
            preferences[Keys.CUSTOM_TAP_GRID_Y2] = settings.customTapGridY2
            preferences[Keys.CUSTOM_TAP_GRID_ACTIONS] = settings.customTapGridActions.joinToString(",") { it.name }
            preferences[Keys.AUTO_TURN_ENABLED] = settings.autoTurnEnabled
            preferences[Keys.AUTO_TURN_INTERVAL_SECONDS] = settings.autoTurnIntervalSeconds
            preferences[Keys.DOUBLE_TAP_ACTION] = settings.doubleTapAction.name
            preferences[Keys.VOLUME_KEY_TURN] = settings.volumeKeyTurn
            preferences[Keys.REVERSE_VOLUME_KEYS] = settings.reverseVolumeKeys
            preferences[Keys.HAPTIC_FEEDBACK] = settings.hapticFeedback
            preferences[Keys.BOUNDARY_HAPTIC_FEEDBACK] = settings.boundaryHapticFeedback
            preferences[Keys.KEEP_SCREEN_ON] = settings.keepScreenOn
            preferences[Keys.OVERRIDE_BOOK_FONT] = settings.overrideBookFont
            preferences[Keys.FONT_PRESET] = settings.fontPreset
            preferences[Keys.FONT_WEIGHT] = settings.fontWeight
            preferences[Keys.OVERRIDE_BOOK_LAYOUT] = settings.overrideBookLayout
            preferences[Keys.LETTER_SPACING] = settings.letterSpacingSp
            preferences[Keys.WORD_SPACING] = settings.wordSpacingSp
            preferences[Keys.INDENT_CHARS] = settings.indentChars
            preferences[Keys.TEXT_ALIGN] = settings.textAlign
            preferences[Keys.IS_HYPHENATION_ENABLED] = settings.isHyphenationEnabled
            preferences[Keys.DISABLED_CSS_FILTERS] = settings.disabledCssFilters
            preferences[Keys.CHINESE_VARIANT] = settings.chineseVariant
            preferences[Keys.IS_MERGE_EMPTY_LINES_ENABLED] = settings.isMergeEmptyLinesEnabled
            preferences[Keys.HEADER_LEFT_COMPONENT] = settings.headerLeftComponent?.name ?: "NONE"
            preferences[Keys.HEADER_CENTER_COMPONENT] = settings.headerCenterComponent?.name ?: "NONE"
            preferences[Keys.HEADER_RIGHT_COMPONENT] = settings.headerRightComponent?.name ?: "NONE"
            preferences[Keys.FOOTER_LEFT_COMPONENT] = settings.footerLeftComponent?.name ?: "NONE"
            preferences[Keys.FOOTER_CENTER_COMPONENT] = settings.footerCenterComponent?.name ?: "NONE"
            preferences[Keys.FOOTER_RIGHT_COMPONENT] = settings.footerRightComponent?.name ?: "NONE"
            preferences[Keys.STATUS_BAR_FONT_SIZE] = settings.statusBarFontSizeSp
            preferences[Keys.STATUS_BAR_DIMMED] = settings.statusBarDimmed
            preferences[Keys.TIME_BATTERY_VARIANT] = settings.timeBatteryVariant.name
            preferences[Keys.CHAPTER_TITLE_VARIANT] = settings.chapterTitleVariant.name
            preferences[Keys.PROGRESS_VARIANT] = settings.progressVariant.name
            preferences[Keys.STANDARD_PAGE_CHAR_COUNT] = settings.standardPageCharCount
        }
    }

    /**
     * 更新页面翻页/排版模式（如水平翻页、仿真翻页、垂直连续滚动）。
     *
     * @param pageMode 目标翻页模式
     */
    suspend fun updatePageMode(pageMode: PageMode) {
        context.dataStore.edit { preferences ->
            preferences[Keys.PAGE_MODE] = pageMode.name
        }
    }

    /**
     * 更新跨章阻尼回弹拉动灵敏度。
     *
     * @param sensitivity 阻尼拉动手势灵敏度
     */
    suspend fun updateDampedPullSensitivity(sensitivity: DampedPullSensitivity) {
        context.dataStore.edit { preferences ->
            preferences[Keys.DAMPED_PULL_SENSITIVITY] = sensitivity.name
        }
    }

    /**
     * 更新水平翻页过渡动效类型。
     *
     * @param animation 翻页动效枚举
     */
    suspend fun updatePageTurnAnimation(animation: PageTurnAnimation) {
        context.dataStore.edit { preferences ->
            preferences[Keys.PAGE_TURN_ANIMATION] = animation.name
        }
    }

    /**
     * 更新垂直滚动模式下点按翻页时的内容重叠重合高度。
     *
     * @param overlapDp 重叠高度（单位 dp）
     */
    suspend fun updateScrollOverlapDp(overlapDp: Float) {
        context.dataStore.edit { preferences ->
            preferences[Keys.SCROLL_OVERLAP_DP] = overlapDp
        }
    }

    /**
     * 更新垂直滚动阅读时视口边缘渐变虚化遮罩开关。
     *
     * @param enabled 是否开启上下边缘渐变遮罩
     */
    suspend fun updateEdgeFadeMask(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.EDGE_FADE_MASK] = enabled
        }
    }

    /**
     * 更新垂直滚动模式下是否隐藏系统原生滚动条。
     *
     * @param hide 是否隐藏滚动条
     */
    suspend fun updateHideScrollBar(hide: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.HIDE_SCROLL_BAR] = hide
        }
    }

    /**
     * 更新是否允许点击屏幕两侧执行上一页/下一页翻页。
     *
     * @param enabled 是否允许屏幕两侧点击翻页
     */
    suspend fun updateTapSidesToTurn(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.TAP_SIDES_TO_TURN] = enabled
        }
    }

    /**
     * 更新是否对调左右翻页热区（方便左手或单手习惯）。
     *
     * @param enabled 是否互换左右点击热区
     */
    suspend fun updateSwapTapZones(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.SWAP_TAP_ZONES] = enabled
        }
    }

    /**
     * 更新单手操作热区优化模式。
     *
     * @param enabled 是否启用单手模式
     */
    suspend fun updateOneHandedMode(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.ONE_HANDED_MODE] = enabled
        }
    }

    /**
     * 更新点击热区宏观布局划分预设。
     *
     * @param layout 热区布局方案
     */
    suspend fun updateTapZoneLayout(layout: TapZoneLayout) {
        context.dataStore.edit { preferences ->
            preferences[Keys.TAP_ZONE_LAYOUT] = layout.name
        }
    }

    /**
     * 更新自定义九宫格热区的双分割线百分比坐标。
     *
     * @param x1 第一条垂直分割线归一化 X 坐标 [0.0, 1.0]
     * @param x2 第二条垂直分割线归一化 X 坐标 [0.0, 1.0]
     * @param y1 第一条水平分割线归一化 Y 坐标 [0.0, 1.0]
     * @param y2 第二条水平分割线归一化 Y 坐标 [0.0, 1.0]
     */
    suspend fun updateCustomTapGridLines(x1: Float, x2: Float, y1: Float, y2: Float) {
        context.dataStore.edit { preferences ->
            preferences[Keys.CUSTOM_TAP_GRID_X1] = x1
            preferences[Keys.CUSTOM_TAP_GRID_X2] = x2
            preferences[Keys.CUSTOM_TAP_GRID_Y1] = y1
            preferences[Keys.CUSTOM_TAP_GRID_Y2] = y2
        }
    }

    /**
     * 批量更新自定义九宫格各个单元格绑定的触控动作。
     *
     * @param actions 长度为 9 的触控行为枚举列表
     */
    suspend fun updateCustomTapGridActions(actions: List<ReaderTapAction>) {
        context.dataStore.edit { preferences ->
            preferences[Keys.CUSTOM_TAP_GRID_ACTIONS] = actions.joinToString(",") { it.name }
        }
    }

    /**
     * 更新自定义九宫格指定单元格的触控动作。
     *
     * @param index 九宫格单元格索引 (0..8)
     * @param action 目标绑定的触控行为枚举
     */
    suspend fun updateCustomTapGridCellAction(index: Int, action: ReaderTapAction) {
        context.dataStore.edit { preferences ->
            val currentRaw = preferences[Keys.CUSTOM_TAP_GRID_ACTIONS]
            val currentList = if (!currentRaw.isNullOrBlank()) {
                val names = currentRaw.split(",")
                if (names.size == 9) {
                    names.map { name ->
                        runCatching { ReaderTapAction.valueOf(name.trim()) }.getOrDefault(ReaderTapAction.ToggleControls)
                    }.toMutableList()
                } else {
                    DEFAULT_CUSTOM_TAP_GRID_ACTIONS.toMutableList()
                }
            } else {
                DEFAULT_CUSTOM_TAP_GRID_ACTIONS.toMutableList()
            }
            if (index in currentList.indices) {
                currentList[index] = action
                preferences[Keys.CUSTOM_TAP_GRID_ACTIONS] = currentList.joinToString(",") { it.name }
            }
        }
    }

    /**
     * 重置自定义九宫格分割线与动作为标准等分默认值。
     */
    suspend fun resetCustomTapGrid() {
        context.dataStore.edit { preferences ->
            preferences[Keys.CUSTOM_TAP_GRID_X1] = 0.33f
            preferences[Keys.CUSTOM_TAP_GRID_X2] = 0.67f
            preferences[Keys.CUSTOM_TAP_GRID_Y1] = 0.33f
            preferences[Keys.CUSTOM_TAP_GRID_Y2] = 0.67f
            preferences[Keys.CUSTOM_TAP_GRID_ACTIONS] = DEFAULT_CUSTOM_TAP_GRID_ACTIONS.joinToString(",") { it.name }
        }
    }

    /**
     * 更新自动翻页功能开关。
     *
     * @param enabled 是否开启自动翻页
     */
    suspend fun updateAutoTurnEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.AUTO_TURN_ENABLED] = enabled
        }
    }

    /**
     * 更新自动翻页时间间隔。
     *
     * @param seconds 翻页间隔秒数
     */
    suspend fun updateAutoTurnIntervalSeconds(seconds: Int) {
        context.dataStore.edit { preferences ->
            preferences[Keys.AUTO_TURN_INTERVAL_SECONDS] = seconds
        }
    }

    /**
     * 更新屏幕双击手势绑定的动作行为。
     *
     * @param action 双击动作枚举
     */
    suspend fun updateDoubleTapAction(action: DoubleTapAction) {
        context.dataStore.edit { preferences ->
            preferences[Keys.DOUBLE_TAP_ACTION] = action.name
        }
    }

    /**
     * 更新物理音量键翻页开关。
     *
     * @param enabled 是否允许音量键翻页
     */
    suspend fun updateVolumeKeyTurn(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.VOLUME_KEY_TURN] = enabled
        }
    }

    /**
     * 更新是否反转物理音量键翻页方向。
     *
     * @param enabled 是否反转音量加减按键的翻页映射
     */
    suspend fun updateReverseVolumeKeys(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.REVERSE_VOLUME_KEYS] = enabled
        }
    }

    /**
     * 更新点击翻页触感振动反馈开关。
     *
     * @param enabled 是否在翻页时触发触感反馈
     */
    suspend fun updateHapticFeedback(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.HAPTIC_FEEDBACK] = enabled
        }
    }

    /**
     * 更新触及首尾边界时的强阻尼振动反馈开关。
     *
     * @param enabled 是否在书籍边界拉拽时触发振动
     */
    suspend fun updateBoundaryHapticFeedback(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.BOUNDARY_HAPTIC_FEEDBACK] = enabled
        }
    }

    /**
     * 更新阅读时保持屏幕常亮开关。
     *
     * @param enabled 是否阻止屏幕自动休眠
     */
    suspend fun updateKeepScreenOn(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.KEEP_SCREEN_ON] = enabled
        }
    }

    /**
     * 更新是否强制覆盖书籍内嵌字体。
     *
     * @param enabled 是否强制使用用户自定义字体
     */
    suspend fun updateOverrideBookFont(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.OVERRIDE_BOOK_FONT] = enabled
        }
    }

    /**
     * 更新字体族预设名称。
     *
     * @param preset 字体预设标识
     */
    suspend fun updateFontPreset(preset: String) {
        context.dataStore.edit { preferences ->
            preferences[Keys.FONT_PRESET] = preset
        }
    }

    /**
     * 更新正文字体大小。
     *
     * @param sizeSp 字号（单位 sp）
     */
    suspend fun updateFontSizeSp(sizeSp: Float) {
        context.dataStore.edit { preferences ->
            preferences[Keys.FONT_SIZE] = sizeSp
        }
    }

    /**
     * 更新正文字体字重。
     *
     * @param weight 字重数值（如 400 正常、700 粗体）
     */
    suspend fun updateFontWeight(weight: Int) {
        context.dataStore.edit { preferences ->
            preferences[Keys.FONT_WEIGHT] = weight
        }
    }

    /**
     * 更新是否强制覆盖书籍自带的 CSS 排版格式。
     *
     * @param enabled 是否启用全局排版覆盖
     */
    suspend fun updateOverrideBookLayout(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.OVERRIDE_BOOK_LAYOUT] = enabled
        }
    }

    /**
     * 更新正文行高倍率。
     *
     * @param multiplier 行高倍率（如 1.5f）
     */
    suspend fun updateLineHeightMultiplier(multiplier: Float) {
        context.dataStore.edit { preferences ->
            preferences[Keys.LINE_HEIGHT_MULTIPLIER] = multiplier
        }
    }

    /**
     * 更新段落间距。
     *
     * @param spacingDp 段落垂直间距（单位 dp）
     */
    suspend fun updateParagraphSpacingDp(spacingDp: Float) {
        context.dataStore.edit { preferences ->
            preferences[Keys.PARAGRAPH_SPACING] = spacingDp
        }
    }

    /**
     * 更新字间距。
     *
     * @param spacingSp 字母/文字横向间距（单位 sp）
     */
    suspend fun updateLetterSpacingSp(spacingSp: Float) {
        context.dataStore.edit { preferences ->
            preferences[Keys.LETTER_SPACING] = spacingSp
        }
    }

    /**
     * 更新词间距（主要针对拉丁语系分词）。
     *
     * @param spacingSp 单词横向间距（单位 sp）
     */
    suspend fun updateWordSpacingSp(spacingSp: Float) {
        context.dataStore.edit { preferences ->
            preferences[Keys.WORD_SPACING] = spacingSp
        }
    }

    /**
     * 更新段落首行缩进字符数。
     *
     * @param chars 缩进字符数（如 2.0f）
     */
    suspend fun updateIndentChars(chars: Float) {
        context.dataStore.edit { preferences ->
            preferences[Keys.INDENT_CHARS] = chars
        }
    }

    /**
     * 更新文本对齐方式。
     *
     * @param align 对齐方式（如 "justify" 两端对齐、"left" 居左对齐）
     */
    suspend fun updateTextAlign(align: String) {
        context.dataStore.edit { preferences ->
            preferences[Keys.TEXT_ALIGN] = align
        }
    }

    /**
     * 更新连字符断字开关。
     *
     * @param enabled 是否启用排版连字符
     */
    suspend fun updateHyphenationEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.IS_HYPHENATION_ENABLED] = enabled
        }
    }

    /**
     * 更新需禁用的书籍内置 CSS 样式过滤器集合。
     *
     * @param filters 禁用的样式规则关键字集合
     */
    suspend fun updateDisabledCssFilters(filters: Set<String>) {
        context.dataStore.edit { preferences ->
            preferences[Keys.DISABLED_CSS_FILTERS] = filters
        }
    }

    /**
     * 更新汉字繁简转换模式。
     *
     * @param variant 繁简转换方案（0 不转换、1 简体、2 繁体等）
     */
    suspend fun updateChineseVariant(variant: Int) {
        context.dataStore.edit { preferences ->
            preferences[Keys.CHINESE_VARIANT] = variant
        }
    }

    /**
     * 更新连续空行合并开关。
     *
     * @param enabled 是否合并文本中的连续空行
     */
    suspend fun updateMergeEmptyLinesEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.IS_MERGE_EMPTY_LINES_ENABLED] = enabled
        }
    }

    /**
     * 更新状态栏特定槽位挂载的展示组件。
     *
     * @param slot 目标槽位（如顶部左侧、底部右侧）
     * @param component 待展示的组件类型，为 null 表示清空该槽位
     */
    suspend fun updateStatusBarSlot(slot: StatusBarSlot, component: StatusBarComponent?) {
        context.dataStore.edit { preferences ->
            val key = when (slot) {
                StatusBarSlot.HeaderLeft -> Keys.HEADER_LEFT_COMPONENT
                StatusBarSlot.HeaderCenter -> Keys.HEADER_CENTER_COMPONENT
                StatusBarSlot.HeaderRight -> Keys.HEADER_RIGHT_COMPONENT
                StatusBarSlot.FooterLeft -> Keys.FOOTER_LEFT_COMPONENT
                StatusBarSlot.FooterCenter -> Keys.FOOTER_CENTER_COMPONENT
                StatusBarSlot.FooterRight -> Keys.FOOTER_RIGHT_COMPONENT
            }
            preferences[key] = component?.name ?: "NONE"
        }
    }

    /**
     * 更新时间与电量组件的呈现子形态。
     *
     * @param variant 时间与电量显示形态枚举
     */
    suspend fun updateTimeBatteryVariant(variant: TimeBatteryVariant) {
        context.dataStore.edit { preferences ->
            preferences[Keys.TIME_BATTERY_VARIANT] = variant.name
        }
    }

    /**
     * 更新章节标题组件的呈现子形态。
     *
     * @param variant 章节标题显示形态枚举
     */
    suspend fun updateChapterTitleVariant(variant: ChapterTitleVariant) {
        context.dataStore.edit { preferences ->
            preferences[Keys.CHAPTER_TITLE_VARIANT] = variant.name
        }
    }

    /**
     * 更新阅读进度组件的呈现子形态。
     *
     * @param variant 阅读进度显示形态枚举
     */
    suspend fun updateProgressVariant(variant: ProgressVariant) {
        context.dataStore.edit { preferences ->
            preferences[Keys.PROGRESS_VARIANT] = variant.name
        }
    }

    /**
     * 更新标准页估算的单页基准字符数。
     *
     * @param count 单页基准字符数（如 800 字/页）
     */
    suspend fun updateStandardPageCharCount(count: Int) {
        context.dataStore.edit { preferences ->
            preferences[Keys.STANDARD_PAGE_CHAR_COUNT] = count
        }
    }

    /**
     * 更新阅读状态栏字体大小。
     *
     * @param fontSizeSp 状态栏字号（单位 sp）
     */
    suspend fun updateStatusBarFontSize(fontSizeSp: Float) {
        context.dataStore.edit { preferences ->
            preferences[Keys.STATUS_BAR_FONT_SIZE] = fontSizeSp
        }
    }

    /**
     * 更新状态栏弱化淡显模式开关。
     *
     * @param dimmed 是否启用状态栏低对比度淡显
     */
    suspend fun updateStatusBarDimmed(dimmed: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.STATUS_BAR_DIMMED] = dimmed
        }
    }

    /**
     * 将状态栏各个槽位配置与样式重置为系统默认布局。
     */
    suspend fun resetStatusBarSettings() {
        context.dataStore.edit { preferences ->
            preferences[Keys.HEADER_LEFT_COMPONENT] = StatusBarComponent.ChapterTitle.name
            preferences[Keys.HEADER_CENTER_COMPONENT] = "NONE"
            preferences[Keys.HEADER_RIGHT_COMPONENT] = "NONE"
            preferences[Keys.FOOTER_LEFT_COMPONENT] = StatusBarComponent.ReadingProgress.name
            preferences[Keys.FOOTER_CENTER_COMPONENT] = "NONE"
            preferences[Keys.FOOTER_RIGHT_COMPONENT] = StatusBarComponent.TimeAndBattery.name
            preferences[Keys.STATUS_BAR_FONT_SIZE] = 11f
            preferences[Keys.STATUS_BAR_DIMMED] = true
            preferences[Keys.TIME_BATTERY_VARIANT] = TimeBatteryVariant.TimeAndIcon.name
            preferences[Keys.CHAPTER_TITLE_VARIANT] = ChapterTitleVariant.TitleOnly.name
            preferences[Keys.PROGRESS_VARIANT] = ProgressVariant.TotalPercentage.name
            preferences[Keys.STANDARD_PAGE_CHAR_COUNT] = 800
        }
    }

    /**
     * 切换当前激活的阅读主题 ID。
     *
     * @param themeId 预设或自定义主题 ID
     */
    suspend fun updateSelectedThemeId(themeId: String) {
        context.dataStore.edit { preferences ->
            preferences[Keys.SELECTED_THEME_ID] = themeId
            val matchedPreset = when (themeId) {
                "paper", "onyx" -> ReadingThemePreset.Paper
                "wheat", "parchment" -> ReadingThemePreset.Wheat
                "grass", "bamboo" -> ReadingThemePreset.Grass
                "deep_sea" -> ReadingThemePreset.DeepSea
                "sunset", "aurora" -> ReadingThemePreset.Sunset
                else -> null
            }
            if (matchedPreset != null) {
                preferences[Keys.THEME_PRESET] = matchedPreset.name
            }
        }
    }

    /**
     * 覆盖保存自定义主题配置列表。
     *
     * @param themes 自定义主题条目列表
     */
    suspend fun updateCustomThemes(themes: List<ReaderThemeItem>) {
        context.dataStore.edit { preferences ->
            preferences[Keys.CUSTOM_THEMES_SERIALIZED] = serializeCustomThemes(themes)
        }
    }

    /**
     * 更新指定自定义主题的背景与文字颜色十六进制值。
     *
     * @param themeId 待更新的主题 ID
     * @param lightBg 浅色模式背景十六进制颜色代码
     * @param lightText 浅色模式文字十六进制颜色代码
     * @param darkBg 深色模式背景十六进制颜色代码
     * @param darkText 深色模式文字十六进制颜色代码
     */
    suspend fun updateThemeColors(
        themeId: String,
        lightBg: String,
        lightText: String,
        darkBg: String,
        darkText: String
    ) {
        context.dataStore.edit { preferences ->
            val existing = parseCustomThemes(preferences[Keys.CUSTOM_THEMES_SERIALIZED])
            val updated = existing.map {
                if (it.id == themeId) {
                    it.copy(
                        lightBgHex = lightBg,
                        lightTextHex = lightText,
                        darkBgHex = darkBg,
                        darkTextHex = darkText
                    )
                } else it
            }
            preferences[Keys.CUSTOM_THEMES_SERIALIZED] = serializeCustomThemes(updated)
        }
    }

    /**
     * 更新阅读背景色是否跟随系统深浅色切换。
     *
     * @param follow 是否跟随系统深浅色模式
     */
    suspend fun updateThemeFollowSystem(follow: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.THEME_FOLLOW_SYSTEM] = follow
        }
    }

    /**
     * 更新阅读背景色手动深色模式开关。
     *
     * @param isDark 是否在非跟随系统时启用深色配色
     */
    suspend fun updateThemeManualDarkMode(isDark: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.THEME_MANUAL_DARK_MODE] = isDark
        }
    }

    /**
     * 批量更新页面上下左右内边距。
     *
     * @param top 顶部边距（单位 dp）
     * @param bottom 底部边距（单位 dp）
     * @param left 左侧边距（单位 dp）
     * @param right 右侧边距（单位 dp）
     */
    suspend fun updatePageMargins(top: Float, bottom: Float, left: Float, right: Float) {
        context.dataStore.edit { preferences ->
            preferences[Keys.PADDING_TOP] = top
            preferences[Keys.PADDING_BOTTOM] = bottom
            preferences[Keys.PADDING_LEFT] = left
            preferences[Keys.PADDING_RIGHT] = right
        }
    }

    /**
     * 更新页面顶部边距。
     *
     * @param margin 顶部边距数值（单位 dp）
     */
    suspend fun updateMarginTopDp(margin: Float) {
        context.dataStore.edit { preferences ->
            if (preferences[Keys.PADDING_BOTTOM] == null) {
                preferences[Keys.PADDING_BOTTOM] = ReadingSettings.DEFAULT.pagePaddingBottomDp
            }
            preferences[Keys.PADDING_TOP] = margin
        }
    }

    /**
     * 更新页面底部边距。
     *
     * @param margin 底部边距数值（单位 dp）
     */
    suspend fun updateMarginBottomDp(margin: Float) {
        context.dataStore.edit { preferences ->
            if (preferences[Keys.PADDING_TOP] == null) {
                preferences[Keys.PADDING_TOP] = ReadingSettings.DEFAULT.pagePaddingTopDp
            }
            preferences[Keys.PADDING_BOTTOM] = margin
        }
    }

    /**
     * 更新页面左侧边距。
     *
     * @param margin 左侧边距数值（单位 dp）
     */
    suspend fun updateMarginLeftDp(margin: Float) {
        context.dataStore.edit { preferences ->
            if (preferences[Keys.PADDING_RIGHT] == null) {
                preferences[Keys.PADDING_RIGHT] = ReadingSettings.DEFAULT.pagePaddingRightDp
            }
            preferences[Keys.PADDING_LEFT] = margin
        }
    }

    /**
     * 更新页面右侧边距。
     *
     * @param margin 右侧边距数值（单位 dp）
     */
    suspend fun updateMarginRightDp(margin: Float) {
        context.dataStore.edit { preferences ->
            if (preferences[Keys.PADDING_LEFT] == null) {
                preferences[Keys.PADDING_LEFT] = ReadingSettings.DEFAULT.pagePaddingLeftDp
            }
            preferences[Keys.PADDING_RIGHT] = margin
        }
    }
}
