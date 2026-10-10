package com.dollchestra.aperire.data.datastore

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
import com.dollchestra.aperire.domain.model.DoubleTapAction
import com.dollchestra.aperire.domain.model.PageMode
import com.dollchestra.aperire.domain.model.PageTurnAnimation
import com.dollchestra.aperire.domain.model.ReadingSettings
import com.dollchestra.aperire.domain.model.DEFAULT_CUSTOM_TAP_GRID_ACTIONS
import com.dollchestra.aperire.domain.model.ReaderTapAction
import com.dollchestra.aperire.domain.model.ReadingThemePreset
import com.dollchestra.aperire.domain.model.TapZoneLayout
import com.dollchestra.aperire.domain.model.StatusBarComponent
import com.dollchestra.aperire.domain.model.StatusBarSlot
import com.dollchestra.aperire.domain.model.TimeBatteryVariant
import com.dollchestra.aperire.domain.model.ChapterTitleVariant
import com.dollchestra.aperire.domain.model.ProgressVariant
import com.dollchestra.aperire.domain.model.ReaderThemeItem
import com.dollchestra.aperire.domain.model.CustomChapterDividerItem

private val Context.dataStore by preferencesDataStore(name = "reading_settings")

class ReadingSettingsStore(private val context: Context) {

    private object Keys {
        val FONT_SIZE = floatPreferencesKey("font_size_sp")
        val LINE_HEIGHT_MULTIPLIER = floatPreferencesKey("line_height_multiplier")
        val PARAGRAPH_SPACING = floatPreferencesKey("paragraph_spacing_dp")
        val PADDING_HORIZONTAL = floatPreferencesKey("padding_horizontal_dp")
        val PADDING_VERTICAL = floatPreferencesKey("padding_vertical_dp")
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

        // 翻页模式专属
        val PAGE_TURN_ANIMATION = stringPreferencesKey("page_turn_animation")

        // 章节组织与过渡
        val ISOLATED_CHAPTERS = booleanPreferencesKey("isolated_chapters")
        val CHAPTER_TRANSITION_MODE = stringPreferencesKey("chapter_transition_mode") // 兼容旧版本迁移
        val SELECTED_CHAPTER_DIVIDER_ID = stringPreferencesKey("selected_chapter_divider_id")
        val CUSTOM_CHAPTER_DIVIDERS_SERIALIZED = stringPreferencesKey("custom_chapter_dividers_serialized")
        val SCROLL_OVERLAP_DP = floatPreferencesKey("scroll_overlap_dp")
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

    private fun parseCustomChapterDividers(raw: String?): List<CustomChapterDividerItem> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split("\n").mapNotNull { line ->
            val parts = line.split("|", limit = 2)
            if (parts.size == 2) {
                val id = parts[0]
                val svg = runCatching {
                    String(java.util.Base64.getDecoder().decode(parts[1]), Charsets.UTF_8)
                }.getOrNull()
                if (svg != null) CustomChapterDividerItem(id, svg) else null
            } else null
        }
    }

    private fun serializeCustomChapterDividers(dividers: List<CustomChapterDividerItem>): String {
        val encoder = java.util.Base64.getEncoder()
        return dividers.joinToString("\n") {
            val encodedSvg = encoder.encodeToString(it.svg.toByteArray(Charsets.UTF_8))
            "${it.id}|$encodedSvg"
        }
    }

    val settingsFlow: Flow<ReadingSettings> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
        val themePresetName = preferences[Keys.THEME_PRESET] ?: ReadingThemePreset.Wheat.name
        val pageModeName = preferences[Keys.PAGE_MODE] ?: PageMode.Horizontal.name
        val pageTurnAnimationName = preferences[Keys.PAGE_TURN_ANIMATION] ?: PageTurnAnimation.Slide.name
        val isolatedChapters = preferences[Keys.ISOLATED_CHAPTERS] ?: (preferences[Keys.CHAPTER_TRANSITION_MODE] == "DampedPull")
        val tapZoneLayoutName = preferences[Keys.TAP_ZONE_LAYOUT] ?: TapZoneLayout.LeftRight.name
        val doubleTapActionName = preferences[Keys.DOUBLE_TAP_ACTION] ?: DoubleTapAction.None.name
        val customTapGridActionsRaw = preferences[Keys.CUSTOM_TAP_GRID_ACTIONS]
        val customTapGridActions = if (!customTapGridActionsRaw.isNullOrBlank()) {
            val names = customTapGridActionsRaw.split(",")
            if (names.size == 9) {
                names.map { name ->
                    runCatching { ReaderTapAction.valueOf(name.trim()) }.getOrDefault(ReaderTapAction.ToggleControls)
                }
            } else {
                DEFAULT_CUSTOM_TAP_GRID_ACTIONS
            }
        } else {
            DEFAULT_CUSTOM_TAP_GRID_ACTIONS
        }

        val headerLeft = parseStatusBarComponent(preferences[Keys.HEADER_LEFT_COMPONENT], StatusBarComponent.ChapterTitle)
        val headerCenter = parseStatusBarComponent(preferences[Keys.HEADER_CENTER_COMPONENT], null)
        val headerRight = parseStatusBarComponent(preferences[Keys.HEADER_RIGHT_COMPONENT], null)
        val footerLeft = parseStatusBarComponent(preferences[Keys.FOOTER_LEFT_COMPONENT], StatusBarComponent.ReadingProgress)
        val footerCenter = parseStatusBarComponent(preferences[Keys.FOOTER_CENTER_COMPONENT], null)
        val footerRight = parseStatusBarComponent(preferences[Keys.FOOTER_RIGHT_COMPONENT], StatusBarComponent.TimeAndBattery)

        val timeBatteryVariant = runCatching {
            TimeBatteryVariant.valueOf(preferences[Keys.TIME_BATTERY_VARIANT] ?: "")
        }.getOrDefault(TimeBatteryVariant.TimeAndIcon)

        val chapterTitleVariant = runCatching {
            ChapterTitleVariant.valueOf(preferences[Keys.CHAPTER_TITLE_VARIANT] ?: "")
        }.getOrDefault(ChapterTitleVariant.TitleOnly)

        val progressVariant = runCatching {
            val raw = preferences[Keys.PROGRESS_VARIANT] ?: ""
            when (raw) {
                // 兼容旧枚举值：均优雅迁移为全书百分比
                "TotalPercentageDecimal", "TotalPercentageInteger", "ChapterPages", "TotalPercentage", "ChapterAndPercentage", "RemainingPages" -> ProgressVariant.TotalPercentage
                else -> ProgressVariant.valueOf(raw)
            }
        }.getOrDefault(ProgressVariant.TotalPercentage)

        val statusBarFontSizeSp = preferences[Keys.STATUS_BAR_FONT_SIZE] ?: 11f
        val statusBarDimmed = preferences[Keys.STATUS_BAR_DIMMED] ?: true
        val standardPageCharCount = preferences[Keys.STANDARD_PAGE_CHAR_COUNT] ?: 800

        val paddingTop = preferences[Keys.PADDING_TOP] ?: preferences[Keys.PADDING_VERTICAL] ?: 24f
        val paddingBottom = preferences[Keys.PADDING_BOTTOM] ?: preferences[Keys.PADDING_VERTICAL] ?: 24f
        val paddingLeft = preferences[Keys.PADDING_LEFT] ?: preferences[Keys.PADDING_HORIZONTAL] ?: 18f
        val paddingRight = preferences[Keys.PADDING_RIGHT] ?: preferences[Keys.PADDING_HORIZONTAL] ?: 18f
        val selectedThemeId = preferences[Keys.SELECTED_THEME_ID] ?: preferences[Keys.THEME_PRESET]?.lowercase() ?: "parchment"
        val customThemes = parseCustomThemes(preferences[Keys.CUSTOM_THEMES_SERIALIZED])
        val themeFollowSystem = preferences[Keys.THEME_FOLLOW_SYSTEM] ?: true
        val themeManualDarkMode = preferences[Keys.THEME_MANUAL_DARK_MODE] ?: false
        val selectedChapterDividerId = preferences[Keys.SELECTED_CHAPTER_DIVIDER_ID] ?: "wave"
        val customChapterDividers = parseCustomChapterDividers(preferences[Keys.CUSTOM_CHAPTER_DIVIDERS_SERIALIZED])

        ReadingSettings(
            fontSizeSp = preferences[Keys.FONT_SIZE] ?: 19f,
            lineHeightMultiplier = preferences[Keys.LINE_HEIGHT_MULTIPLIER] ?: 1.65f,
            paragraphSpacingDp = preferences[Keys.PARAGRAPH_SPACING] ?: 12f,
            pagePaddingHorizontalDp = paddingLeft,
            pagePaddingVerticalDp = paddingTop,
            pagePaddingTopDp = paddingTop,
            pagePaddingBottomDp = paddingBottom,
            pagePaddingLeftDp = paddingLeft,
            pagePaddingRightDp = paddingRight,
            themePreset = when (themePresetName) {
                "Paper", "Onyx" -> ReadingThemePreset.Paper
                "Wheat", "Parchment" -> ReadingThemePreset.Wheat
                "Grass", "Bamboo" -> ReadingThemePreset.Grass
                "DeepSea" -> ReadingThemePreset.DeepSea
                "Sunset", "Aurora" -> ReadingThemePreset.Sunset
                else -> runCatching { ReadingThemePreset.valueOf(themePresetName) }.getOrDefault(ReadingThemePreset.Wheat)
            },
            selectedThemeId = selectedThemeId,
            customThemes = customThemes,
            themeFollowSystem = themeFollowSystem,
            themeManualDarkMode = themeManualDarkMode,
            pageMode = runCatching { PageMode.valueOf(pageModeName) }.getOrDefault(PageMode.Horizontal),
            pageTurnAnimation = runCatching { PageTurnAnimation.valueOf(pageTurnAnimationName) }.getOrDefault(PageTurnAnimation.Slide),
            isolatedChapters = isolatedChapters,
            selectedChapterDividerId = selectedChapterDividerId,
            customChapterDividers = customChapterDividers,
            scrollOverlapDp = preferences[Keys.SCROLL_OVERLAP_DP] ?: 40f,
            hideScrollBar = preferences[Keys.HIDE_SCROLL_BAR] ?: false,
            tapSidesToTurn = preferences[Keys.TAP_SIDES_TO_TURN] ?: true,
            swapTapZones = preferences[Keys.SWAP_TAP_ZONES] ?: false,
            oneHandedMode = preferences[Keys.ONE_HANDED_MODE] ?: false,
            tapZoneLayout = runCatching { TapZoneLayout.valueOf(tapZoneLayoutName) }.getOrDefault(TapZoneLayout.LeftRight),
            customTapGridX1 = preferences[Keys.CUSTOM_TAP_GRID_X1] ?: 0.33f,
            customTapGridX2 = preferences[Keys.CUSTOM_TAP_GRID_X2] ?: 0.67f,
            customTapGridY1 = preferences[Keys.CUSTOM_TAP_GRID_Y1] ?: 0.33f,
            customTapGridY2 = preferences[Keys.CUSTOM_TAP_GRID_Y2] ?: 0.67f,
            customTapGridActions = customTapGridActions,
            autoTurnEnabled = preferences[Keys.AUTO_TURN_ENABLED] ?: false,
            autoTurnIntervalSeconds = preferences[Keys.AUTO_TURN_INTERVAL_SECONDS] ?: 5,
            doubleTapAction = runCatching { DoubleTapAction.valueOf(doubleTapActionName) }.getOrDefault(DoubleTapAction.None),
            volumeKeyTurn = preferences[Keys.VOLUME_KEY_TURN] ?: true,
            reverseVolumeKeys = preferences[Keys.REVERSE_VOLUME_KEYS] ?: false,
            hapticFeedback = preferences[Keys.HAPTIC_FEEDBACK] ?: false,
            boundaryHapticFeedback = preferences[Keys.BOUNDARY_HAPTIC_FEEDBACK] ?: true,
            keepScreenOn = preferences[Keys.KEEP_SCREEN_ON] ?: true,
            overrideBookFont = preferences[Keys.OVERRIDE_BOOK_FONT] ?: false,
            fontPreset = preferences[Keys.FONT_PRESET] ?: "system",
            fontWeight = preferences[Keys.FONT_WEIGHT] ?: 400,
            overrideBookLayout = preferences[Keys.OVERRIDE_BOOK_LAYOUT] ?: false,
            letterSpacingSp = preferences[Keys.LETTER_SPACING] ?: 0f,
            wordSpacingSp = preferences[Keys.WORD_SPACING] ?: 0f,
            indentChars = preferences[Keys.INDENT_CHARS] ?: 2f,
            textAlign = preferences[Keys.TEXT_ALIGN] ?: "justify",
            isHyphenationEnabled = preferences[Keys.IS_HYPHENATION_ENABLED] ?: true,
            disabledCssFilters = preferences[Keys.DISABLED_CSS_FILTERS] ?: emptySet(),
            chineseVariant = preferences[Keys.CHINESE_VARIANT] ?: 0,
            isMergeEmptyLinesEnabled = preferences[Keys.IS_MERGE_EMPTY_LINES_ENABLED] ?: true,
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

    suspend fun updateSettings(settings: ReadingSettings) {
        context.dataStore.edit { preferences ->
            preferences[Keys.FONT_SIZE] = settings.fontSizeSp
            preferences[Keys.LINE_HEIGHT_MULTIPLIER] = settings.lineHeightMultiplier
            preferences[Keys.PARAGRAPH_SPACING] = settings.paragraphSpacingDp
            preferences[Keys.PADDING_HORIZONTAL] = settings.pagePaddingHorizontalDp
            preferences[Keys.PADDING_VERTICAL] = settings.pagePaddingVerticalDp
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
            preferences[Keys.PAGE_TURN_ANIMATION] = settings.pageTurnAnimation.name
            preferences[Keys.ISOLATED_CHAPTERS] = settings.isolatedChapters
            preferences[Keys.SELECTED_CHAPTER_DIVIDER_ID] = settings.selectedChapterDividerId
            preferences[Keys.CUSTOM_CHAPTER_DIVIDERS_SERIALIZED] = serializeCustomChapterDividers(settings.customChapterDividers)
            preferences[Keys.SCROLL_OVERLAP_DP] = settings.scrollOverlapDp
            preferences[Keys.HIDE_SCROLL_BAR] = settings.hideScrollBar
            preferences[Keys.TAP_SIDES_TO_TURN] = settings.tapSidesToTurn
            preferences[Keys.SWAP_TAP_ZONES] = settings.swapTapZones
            preferences[Keys.ONE_HANDED_MODE] = settings.oneHandedMode
            preferences[Keys.TAP_ZONE_LAYOUT] = settings.tapZoneLayout.name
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

    suspend fun updatePageMode(pageMode: PageMode) {
        context.dataStore.edit { preferences ->
            preferences[Keys.PAGE_MODE] = pageMode.name
        }
    }

    suspend fun updatePageTurnAnimation(animation: PageTurnAnimation) {
        context.dataStore.edit { preferences ->
            preferences[Keys.PAGE_TURN_ANIMATION] = animation.name
        }
    }

    suspend fun updateIsolatedChapters(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.ISOLATED_CHAPTERS] = enabled
        }
    }

    suspend fun updateSelectedChapterDividerId(id: String) {
        context.dataStore.edit { preferences ->
            preferences[Keys.SELECTED_CHAPTER_DIVIDER_ID] = id
        }
    }

    suspend fun addCustomChapterDivider(svg: String): String {
        val newId = "custom_${System.currentTimeMillis()}"
        val newItem = CustomChapterDividerItem(newId, svg)
        context.dataStore.edit { preferences ->
            val existing = parseCustomChapterDividers(preferences[Keys.CUSTOM_CHAPTER_DIVIDERS_SERIALIZED])
            val updated = existing + newItem
            preferences[Keys.CUSTOM_CHAPTER_DIVIDERS_SERIALIZED] = serializeCustomChapterDividers(updated)
            preferences[Keys.SELECTED_CHAPTER_DIVIDER_ID] = newId
        }
        return newId
    }

    suspend fun deleteCustomChapterDivider(id: String) {
        context.dataStore.edit { preferences ->
            val existing = parseCustomChapterDividers(preferences[Keys.CUSTOM_CHAPTER_DIVIDERS_SERIALIZED])
            val updated = existing.filter { it.id != id }
            preferences[Keys.CUSTOM_CHAPTER_DIVIDERS_SERIALIZED] = serializeCustomChapterDividers(updated)
            if (preferences[Keys.SELECTED_CHAPTER_DIVIDER_ID] == id) {
                preferences[Keys.SELECTED_CHAPTER_DIVIDER_ID] = "default"
            }
        }
    }

    suspend fun updateScrollOverlapDp(overlapDp: Float) {
        context.dataStore.edit { preferences ->
            preferences[Keys.SCROLL_OVERLAP_DP] = overlapDp
        }
    }

    suspend fun updateHideScrollBar(hide: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.HIDE_SCROLL_BAR] = hide
        }
    }

    suspend fun updateTapSidesToTurn(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.TAP_SIDES_TO_TURN] = enabled
        }
    }

    suspend fun updateSwapTapZones(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.SWAP_TAP_ZONES] = enabled
        }
    }

    suspend fun updateOneHandedMode(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.ONE_HANDED_MODE] = enabled
        }
    }

    suspend fun updateTapZoneLayout(layout: TapZoneLayout) {
        context.dataStore.edit { preferences ->
            preferences[Keys.TAP_ZONE_LAYOUT] = layout.name
        }
    }

    suspend fun updateCustomTapGridLines(x1: Float, x2: Float, y1: Float, y2: Float) {
        context.dataStore.edit { preferences ->
            preferences[Keys.CUSTOM_TAP_GRID_X1] = x1
            preferences[Keys.CUSTOM_TAP_GRID_X2] = x2
            preferences[Keys.CUSTOM_TAP_GRID_Y1] = y1
            preferences[Keys.CUSTOM_TAP_GRID_Y2] = y2
        }
    }

    suspend fun updateCustomTapGridActions(actions: List<ReaderTapAction>) {
        context.dataStore.edit { preferences ->
            preferences[Keys.CUSTOM_TAP_GRID_ACTIONS] = actions.joinToString(",") { it.name }
        }
    }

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

    suspend fun resetCustomTapGrid() {
        context.dataStore.edit { preferences ->
            preferences[Keys.CUSTOM_TAP_GRID_X1] = 0.33f
            preferences[Keys.CUSTOM_TAP_GRID_X2] = 0.67f
            preferences[Keys.CUSTOM_TAP_GRID_Y1] = 0.33f
            preferences[Keys.CUSTOM_TAP_GRID_Y2] = 0.67f
            preferences[Keys.CUSTOM_TAP_GRID_ACTIONS] = DEFAULT_CUSTOM_TAP_GRID_ACTIONS.joinToString(",") { it.name }
        }
    }

    suspend fun updateAutoTurnEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.AUTO_TURN_ENABLED] = enabled
        }
    }

    suspend fun updateAutoTurnIntervalSeconds(seconds: Int) {
        context.dataStore.edit { preferences ->
            preferences[Keys.AUTO_TURN_INTERVAL_SECONDS] = seconds
        }
    }

    suspend fun updateDoubleTapAction(action: DoubleTapAction) {
        context.dataStore.edit { preferences ->
            preferences[Keys.DOUBLE_TAP_ACTION] = action.name
        }
    }

    suspend fun updateVolumeKeyTurn(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.VOLUME_KEY_TURN] = enabled
        }
    }

    suspend fun updateReverseVolumeKeys(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.REVERSE_VOLUME_KEYS] = enabled
        }
    }

    suspend fun updateHapticFeedback(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.HAPTIC_FEEDBACK] = enabled
        }
    }

    suspend fun updateBoundaryHapticFeedback(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.BOUNDARY_HAPTIC_FEEDBACK] = enabled
        }
    }

    suspend fun updateKeepScreenOn(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.KEEP_SCREEN_ON] = enabled
        }
    }

    suspend fun updateOverrideBookFont(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.OVERRIDE_BOOK_FONT] = enabled
        }
    }

    suspend fun updateFontPreset(preset: String) {
        context.dataStore.edit { preferences ->
            preferences[Keys.FONT_PRESET] = preset
        }
    }

    suspend fun updateFontSizeSp(sizeSp: Float) {
        context.dataStore.edit { preferences ->
            preferences[Keys.FONT_SIZE] = sizeSp
        }
    }

    suspend fun updateFontWeight(weight: Int) {
        context.dataStore.edit { preferences ->
            preferences[Keys.FONT_WEIGHT] = weight
        }
    }

    suspend fun updateOverrideBookLayout(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.OVERRIDE_BOOK_LAYOUT] = enabled
        }
    }

    suspend fun updateLineHeightMultiplier(multiplier: Float) {
        context.dataStore.edit { preferences ->
            preferences[Keys.LINE_HEIGHT_MULTIPLIER] = multiplier
        }
    }

    suspend fun updateParagraphSpacingDp(spacingDp: Float) {
        context.dataStore.edit { preferences ->
            preferences[Keys.PARAGRAPH_SPACING] = spacingDp
        }
    }

    suspend fun updateLetterSpacingSp(spacingSp: Float) {
        context.dataStore.edit { preferences ->
            preferences[Keys.LETTER_SPACING] = spacingSp
        }
    }

    suspend fun updateWordSpacingSp(spacingSp: Float) {
        context.dataStore.edit { preferences ->
            preferences[Keys.WORD_SPACING] = spacingSp
        }
    }

    suspend fun updateIndentChars(chars: Float) {
        context.dataStore.edit { preferences ->
            preferences[Keys.INDENT_CHARS] = chars
        }
    }

    suspend fun updateTextAlign(align: String) {
        context.dataStore.edit { preferences ->
            preferences[Keys.TEXT_ALIGN] = align
        }
    }

    suspend fun updateHyphenationEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.IS_HYPHENATION_ENABLED] = enabled
        }
    }

    suspend fun updateDisabledCssFilters(filters: Set<String>) {
        context.dataStore.edit { preferences ->
            preferences[Keys.DISABLED_CSS_FILTERS] = filters
        }
    }

    suspend fun updateChineseVariant(variant: Int) {
        context.dataStore.edit { preferences ->
            preferences[Keys.CHINESE_VARIANT] = variant
        }
    }

    suspend fun updateMergeEmptyLinesEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.IS_MERGE_EMPTY_LINES_ENABLED] = enabled
        }
    }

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

    suspend fun updateTimeBatteryVariant(variant: TimeBatteryVariant) {
        context.dataStore.edit { preferences ->
            preferences[Keys.TIME_BATTERY_VARIANT] = variant.name
        }
    }

    suspend fun updateChapterTitleVariant(variant: ChapterTitleVariant) {
        context.dataStore.edit { preferences ->
            preferences[Keys.CHAPTER_TITLE_VARIANT] = variant.name
        }
    }

    suspend fun updateProgressVariant(variant: ProgressVariant) {
        context.dataStore.edit { preferences ->
            preferences[Keys.PROGRESS_VARIANT] = variant.name
        }
    }

    suspend fun updateStandardPageCharCount(count: Int) {
        context.dataStore.edit { preferences ->
            preferences[Keys.STANDARD_PAGE_CHAR_COUNT] = count
        }
    }

    suspend fun updateStatusBarFontSize(fontSizeSp: Float) {
        context.dataStore.edit { preferences ->
            preferences[Keys.STATUS_BAR_FONT_SIZE] = fontSizeSp
        }
    }

    suspend fun updateStatusBarDimmed(dimmed: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.STATUS_BAR_DIMMED] = dimmed
        }
    }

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

    suspend fun updateCustomThemes(themes: List<ReaderThemeItem>) {
        context.dataStore.edit { preferences ->
            preferences[Keys.CUSTOM_THEMES_SERIALIZED] = serializeCustomThemes(themes)
        }
    }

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

    suspend fun updateThemeFollowSystem(follow: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.THEME_FOLLOW_SYSTEM] = follow
        }
    }

    suspend fun updateThemeManualDarkMode(isDark: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[Keys.THEME_MANUAL_DARK_MODE] = isDark
        }
    }

    suspend fun updatePageMargins(top: Float, bottom: Float, left: Float, right: Float) {
        context.dataStore.edit { preferences ->
            preferences[Keys.PADDING_TOP] = top
            preferences[Keys.PADDING_BOTTOM] = bottom
            preferences[Keys.PADDING_LEFT] = left
            preferences[Keys.PADDING_RIGHT] = right
        }
    }

    suspend fun updateMarginTopDp(margin: Float) {
        context.dataStore.edit { preferences ->
            if (preferences[Keys.PADDING_BOTTOM] == null) {
                preferences[Keys.PADDING_BOTTOM] = preferences[Keys.PADDING_VERTICAL] ?: 24f
            }
            preferences[Keys.PADDING_TOP] = margin
        }
    }

    suspend fun updateMarginBottomDp(margin: Float) {
        context.dataStore.edit { preferences ->
            if (preferences[Keys.PADDING_TOP] == null) {
                preferences[Keys.PADDING_TOP] = preferences[Keys.PADDING_VERTICAL] ?: 24f
            }
            preferences[Keys.PADDING_BOTTOM] = margin
        }
    }

    suspend fun updateMarginLeftDp(margin: Float) {
        context.dataStore.edit { preferences ->
            if (preferences[Keys.PADDING_RIGHT] == null) {
                preferences[Keys.PADDING_RIGHT] = preferences[Keys.PADDING_HORIZONTAL] ?: 18f
            }
            preferences[Keys.PADDING_LEFT] = margin
        }
    }

    suspend fun updateMarginRightDp(margin: Float) {
        context.dataStore.edit { preferences ->
            if (preferences[Keys.PADDING_LEFT] == null) {
                preferences[Keys.PADDING_LEFT] = preferences[Keys.PADDING_HORIZONTAL] ?: 18f
            }
            preferences[Keys.PADDING_RIGHT] = margin
        }
    }
}
