package com.dollchestra.aperire.data.preferences

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.SerializationException
import com.dollchestra.aperire.domain.reader.DoubleTapAction
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.reader.WritingMode
import com.dollchestra.aperire.domain.reader.PageTurnAnimation
import com.dollchestra.aperire.domain.reader.DampedPullSensitivity
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.ReaderTapAction
import com.dollchestra.aperire.domain.reader.TapZoneLayout
import com.dollchestra.aperire.domain.reader.StatusBarComponent
import com.dollchestra.aperire.domain.reader.StatusBarSlot
import com.dollchestra.aperire.domain.reader.TimeBatteryVariant
import com.dollchestra.aperire.domain.reader.ChapterTitleVariant
import com.dollchestra.aperire.domain.reader.ProgressVariant
import com.dollchestra.aperire.domain.reader.ReaderThemeItem
import com.dollchestra.aperire.domain.reader.CustomFontItem
import com.dollchestra.aperire.domain.reader.ReaderDockAction
import com.dollchestra.aperire.domain.reader.ReaderDockMath
import com.dollchestra.aperire.domain.reader.ReaderJson
import com.dollchestra.aperire.domain.system.DarkModePreference

private const val DATA_STORE_NAME = "reading_settings"
private const val STATUS_BAR_NONE = "NONE"
private const val TAP_GRID_CELL_COUNT = 9
private const val CUSTOM_THEME_FIELD_COUNT = 7
private val DEFAULT_TAP_GRID_ACTIONS_SERIALIZED = ReadingSettings.DEFAULT.customTapGridActions.joinToString(",") { it.name }
internal val Context.readingDataStore by preferencesDataStore(name = DATA_STORE_NAME)

/**
 * 阅读器排版要素、翻页动效、触控交互与状态栏槽位偏好持久化数据源。
 */
class ReadingSettingsStore(context: Context) {
    private val context: Context = context.applicationContext
    private val cacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private object Keys {
        val FONT_SIZE = floatPreferencesKey("font_size_sp")
        val LINE_HEIGHT_MULTIPLIER = floatPreferencesKey("line_height_multiplier")
        val PARAGRAPH_SPACING = floatPreferencesKey("paragraph_spacing_dp")
        val PADDING_TOP = floatPreferencesKey("padding_top_dp")
        val PADDING_BOTTOM = floatPreferencesKey("padding_bottom_dp")
        val PADDING_LEFT = floatPreferencesKey("padding_left_dp")
        val PADDING_RIGHT = floatPreferencesKey("padding_right_dp")
        val SELECTED_THEME_ID = stringPreferencesKey("selected_theme_id")
        val CUSTOM_THEMES_SERIALIZED = stringPreferencesKey("custom_themes_serialized")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val PAGE_MODE = stringPreferencesKey("page_mode")
        val WRITING_MODE = stringPreferencesKey("writing_mode")

        // 翻页模式专属 (公共项)
        val DAMPED_PULL_SENSITIVITY = stringPreferencesKey("damped_pull_sensitivity")

        // 水平翻页模式专属
        val PAGE_TURN_ANIMATION = stringPreferencesKey("page_turn_animation")

        // 垂直滚动模式专属
        val SCROLL_OVERLAP_DP = floatPreferencesKey("scroll_overlap_dp")
        val EDGE_FADE_MASK = booleanPreferencesKey("edge_fade_mask")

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

        // 语音朗读 (TTS)
        val TTS_SPEECH_RATE = floatPreferencesKey("tts_speech_rate")
        val TTS_PITCH = floatPreferencesKey("tts_pitch")
        val TTS_ENGINE_PACKAGE = stringPreferencesKey("tts_engine_package")
        val TTS_VOICE_ID = stringPreferencesKey("tts_voice_id")
        val TTS_AUTO_FOLLOW = booleanPreferencesKey("tts_auto_follow")

        // 通用按键与触控反馈
        val VOLUME_KEY_TURN = booleanPreferencesKey("volume_key_turn")
        val REVERSE_VOLUME_KEYS = booleanPreferencesKey("reverse_volume_keys")
        val HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback")
        val BOUNDARY_HAPTIC_FEEDBACK = booleanPreferencesKey("boundary_haptic_feedback")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val FOLLOW_SYSTEM_BRIGHTNESS = booleanPreferencesKey("follow_system_brightness")
        val CUSTOM_BRIGHTNESS = floatPreferencesKey("custom_brightness")

        val DOCK_ACTION_ORDER = stringPreferencesKey("dock_action_order")

        // 排版全要素 (Typography & Layout)
        val OVERRIDE_BOOK_FONT = booleanPreferencesKey("override_book_font")
        val FONT_PRESET = stringPreferencesKey("font_preset")
        val CUSTOM_FONTS_SERIALIZED = stringPreferencesKey("custom_fonts_serialized")
        val CUSTOM_FONT_SPECIMEN_TEXT = stringPreferencesKey("custom_font_specimen_text")
        val FONT_WEIGHT = intPreferencesKey("font_weight")
        val CUSTOM_CSS_TIMESTAMP = longPreferencesKey("custom_css_timestamp")
        val OVERRIDE_BOOK_LAYOUT = booleanPreferencesKey("override_book_layout")
        val LETTER_SPACING = floatPreferencesKey("letter_spacing_sp")
        val WORD_SPACING = floatPreferencesKey("word_spacing_sp")
        val INDENT_CHARS = floatPreferencesKey("indent_chars")
        val TEXT_ALIGN = stringPreferencesKey("text_align")
        val IS_HYPHENATION_ENABLED = booleanPreferencesKey("is_hyphenation_enabled")
        val DISABLED_CSS_FILTERS = stringSetPreferencesKey("disabled_css_filters")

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
        if (raw == STATUS_BAR_NONE || raw.isBlank()) return null
        return raw.toEnumOrNull<StatusBarComponent>()
    }

    private fun parseCustomTapGridActions(raw: String?, defaultActions: List<ReaderTapAction>): List<ReaderTapAction> {
        if (raw.isNullOrBlank() || raw == DEFAULT_TAP_GRID_ACTIONS_SERIALIZED) return defaultActions
        val names = raw.split(",")
        if (names.size != TAP_GRID_CELL_COUNT) return defaultActions
        return names.map { name ->
            name.trim().toEnumOrDefault(ReaderTapAction.ToggleControls)
        }
    }

    private fun parseCustomThemes(raw: String?): List<ReaderThemeItem> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split("\n").mapNotNull { line ->
            val parts = line.split("|")
            if (parts.size >= CUSTOM_THEME_FIELD_COUNT && parts[0].isNotBlank() && parts[1].isNotBlank()) {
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
        return themes.mapNotNull { theme ->
            val id = theme.id.replace("|", "").replace("\n", "").replace("\r", "").trim()
            val name = theme.name.replace("|", "").replace("\n", "").replace("\r", "").trim()
            if (id.isEmpty() || name.isEmpty()) return@mapNotNull null
            val lightBg = theme.lightBgHex.replace("|", "").replace("\n", "").replace("\r", "").trim()
            val lightText = theme.lightTextHex.replace("|", "").replace("\n", "").replace("\r", "").trim()
            val darkBg = theme.darkBgHex.replace("|", "").replace("\n", "").replace("\r", "").trim()
            val darkText = theme.darkTextHex.replace("|", "").replace("\n", "").replace("\r", "").trim()
            "$id|$name|${if (theme.isBuiltIn) 1 else 0}|$lightBg|$lightText|$darkBg|$darkText"
        }.joinToString("\n")
    }

    private data class FontsCache(val raw: String, val items: List<CustomFontItem>)

    internal sealed interface CustomFontsParseResult {
        data class Valid(val items: List<CustomFontItem>) : CustomFontsParseResult
        data class Corrupted(val raw: String, val cause: Throwable) : CustomFontsParseResult
    }

    @Volatile
    private var fontsCache: FontsCache? = null

    internal fun parseCustomFontsResult(raw: String?): CustomFontsParseResult {
        if (raw.isNullOrBlank()) return CustomFontsParseResult.Valid(emptyList())
        val current = fontsCache
        if (current != null && current.raw == raw) return CustomFontsParseResult.Valid(current.items)
        return try {
            val parsed = ReaderJson.decodeFromString<List<CustomFontItem>>(raw)
            fontsCache = FontsCache(raw, parsed)
            CustomFontsParseResult.Valid(parsed)
        } catch (e: SerializationException) {
            Log.e(TAG, "Failed to deserialize custom fonts JSON", e)
            CustomFontsParseResult.Corrupted(raw, e)
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "Invalid custom fonts JSON payload", e)
            CustomFontsParseResult.Corrupted(raw, e)
        }
    }

    internal fun cachedFontsForRaw(raw: String): List<CustomFontItem>? =
        fontsCache?.takeIf { it.raw == raw }?.items

    internal fun serializeCustomFonts(fonts: List<CustomFontItem>): String =
        ReaderJson.encodeToString(fonts)

    val settingsFlow: Flow<ReadingSettings> = context.readingDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            val default = ReadingSettings.DEFAULT
            val customTapGridActions = parseCustomTapGridActions(
                preferences[Keys.CUSTOM_TAP_GRID_ACTIONS],
                default.customTapGridActions
            )
            val customThemes = parseCustomThemes(preferences[Keys.CUSTOM_THEMES_SERIALIZED])
            val customFonts = when (val result = parseCustomFontsResult(preferences[Keys.CUSTOM_FONTS_SERIALIZED])) {
                is CustomFontsParseResult.Valid -> result.items
                is CustomFontsParseResult.Corrupted -> emptyList()
            }

            ReadingSettings(
                fontSizeSp = preferences[Keys.FONT_SIZE] ?: default.fontSizeSp,
                lineHeightMultiplier = preferences[Keys.LINE_HEIGHT_MULTIPLIER] ?: default.lineHeightMultiplier,
                paragraphSpacingDp = preferences[Keys.PARAGRAPH_SPACING] ?: default.paragraphSpacingDp,
                pagePaddingTopDp = preferences[Keys.PADDING_TOP] ?: default.pagePaddingTopDp,
                pagePaddingBottomDp = preferences[Keys.PADDING_BOTTOM] ?: default.pagePaddingBottomDp,
                pagePaddingLeftDp = preferences[Keys.PADDING_LEFT] ?: default.pagePaddingLeftDp,
                pagePaddingRightDp = preferences[Keys.PADDING_RIGHT] ?: default.pagePaddingRightDp,
                selectedThemeId = preferences[Keys.SELECTED_THEME_ID]?.takeIf { it.isNotBlank() } ?: default.selectedThemeId,
                customThemes = customThemes,
                themeMode = preferences[Keys.THEME_MODE].toEnumOrDefault(default.themeMode),
                pageMode = preferences[Keys.PAGE_MODE].toEnumOrDefault(default.pageMode),
                writingMode = preferences[Keys.WRITING_MODE].toEnumOrDefault(default.writingMode),
                dampedPullSensitivity = preferences[Keys.DAMPED_PULL_SENSITIVITY].toEnumOrDefault(default.dampedPullSensitivity),
                pageTurnAnimation = preferences[Keys.PAGE_TURN_ANIMATION].toEnumOrDefault(default.pageTurnAnimation),
                scrollOverlapDp = preferences[Keys.SCROLL_OVERLAP_DP] ?: default.scrollOverlapDp,
                edgeFadeMask = preferences[Keys.EDGE_FADE_MASK] ?: default.edgeFadeMask,
                tapSidesToTurn = preferences[Keys.TAP_SIDES_TO_TURN] ?: default.tapSidesToTurn,
                swapTapZones = preferences[Keys.SWAP_TAP_ZONES] ?: default.swapTapZones,
                oneHandedMode = preferences[Keys.ONE_HANDED_MODE] ?: default.oneHandedMode,
                tapZoneLayout = preferences[Keys.TAP_ZONE_LAYOUT].toEnumOrDefault(default.tapZoneLayout),
                customTapGridX1 = preferences[Keys.CUSTOM_TAP_GRID_X1] ?: default.customTapGridX1,
                customTapGridX2 = preferences[Keys.CUSTOM_TAP_GRID_X2] ?: default.customTapGridX2,
                customTapGridY1 = preferences[Keys.CUSTOM_TAP_GRID_Y1] ?: default.customTapGridY1,
                customTapGridY2 = preferences[Keys.CUSTOM_TAP_GRID_Y2] ?: default.customTapGridY2,
                customTapGridActions = customTapGridActions,
                autoTurnEnabled = preferences[Keys.AUTO_TURN_ENABLED] ?: default.autoTurnEnabled,
                autoTurnIntervalSeconds = preferences[Keys.AUTO_TURN_INTERVAL_SECONDS] ?: default.autoTurnIntervalSeconds,
                doubleTapAction = preferences[Keys.DOUBLE_TAP_ACTION].toEnumOrDefault(default.doubleTapAction),
                ttsSpeechRate = (preferences[Keys.TTS_SPEECH_RATE] ?: default.ttsSpeechRate)
                    .coerceIn(ReadingSettings.MIN_TTS_SPEECH_RATE, ReadingSettings.MAX_TTS_SPEECH_RATE),
                ttsPitch = (preferences[Keys.TTS_PITCH] ?: default.ttsPitch)
                    .coerceIn(ReadingSettings.MIN_TTS_PITCH, ReadingSettings.MAX_TTS_PITCH),
                ttsEnginePackage = preferences[Keys.TTS_ENGINE_PACKAGE] ?: default.ttsEnginePackage,
                ttsVoiceId = preferences[Keys.TTS_VOICE_ID] ?: default.ttsVoiceId,
                ttsAutoFollow = preferences[Keys.TTS_AUTO_FOLLOW] ?: default.ttsAutoFollow,
                volumeKeyTurn = preferences[Keys.VOLUME_KEY_TURN] ?: default.volumeKeyTurn,
                reverseVolumeKeys = preferences[Keys.REVERSE_VOLUME_KEYS] ?: default.reverseVolumeKeys,
                hapticFeedback = preferences[Keys.HAPTIC_FEEDBACK] ?: default.hapticFeedback,
                boundaryHapticFeedback = preferences[Keys.BOUNDARY_HAPTIC_FEEDBACK] ?: default.boundaryHapticFeedback,
                keepScreenOn = preferences[Keys.KEEP_SCREEN_ON] ?: default.keepScreenOn,
                followSystemBrightness = preferences[Keys.FOLLOW_SYSTEM_BRIGHTNESS] ?: default.followSystemBrightness,
                customBrightness = (preferences[Keys.CUSTOM_BRIGHTNESS] ?: default.customBrightness)
                    .coerceIn(ReadingSettings.MIN_CUSTOM_BRIGHTNESS, ReadingSettings.MAX_CUSTOM_BRIGHTNESS),
                dockActionOrder = ReaderDockMath.normalizeDockOrder(
                    (preferences[Keys.DOCK_ACTION_ORDER] ?: default.dockActionOrder.joinToString(",") { it.name })
                        .split(",")
                        .mapNotNull { it.trim().toEnumOrNull<ReaderDockAction>() }
                ),
                overrideBookFont = preferences[Keys.OVERRIDE_BOOK_FONT] ?: default.overrideBookFont,
                fontPreset = preferences[Keys.FONT_PRESET] ?: default.fontPreset,
                customFonts = customFonts,
                customFontSpecimenText = preferences[Keys.CUSTOM_FONT_SPECIMEN_TEXT] ?: default.customFontSpecimenText,
                fontWeight = preferences[Keys.FONT_WEIGHT] ?: default.fontWeight,
                customCssTimestamp = preferences[Keys.CUSTOM_CSS_TIMESTAMP] ?: default.customCssTimestamp,
                overrideBookLayout = preferences[Keys.OVERRIDE_BOOK_LAYOUT] ?: default.overrideBookLayout,
                letterSpacingSp = preferences[Keys.LETTER_SPACING] ?: default.letterSpacingSp,
                wordSpacingSp = preferences[Keys.WORD_SPACING] ?: default.wordSpacingSp,
                indentChars = preferences[Keys.INDENT_CHARS] ?: default.indentChars,
                textAlign = preferences[Keys.TEXT_ALIGN] ?: default.textAlign,
                isHyphenationEnabled = preferences[Keys.IS_HYPHENATION_ENABLED] ?: default.isHyphenationEnabled,
                disabledCssFilters = preferences[Keys.DISABLED_CSS_FILTERS] ?: default.disabledCssFilters,
                headerLeftComponent = parseStatusBarComponent(preferences[Keys.HEADER_LEFT_COMPONENT], default.headerLeftComponent),
                headerCenterComponent = parseStatusBarComponent(preferences[Keys.HEADER_CENTER_COMPONENT], default.headerCenterComponent),
                headerRightComponent = parseStatusBarComponent(preferences[Keys.HEADER_RIGHT_COMPONENT], default.headerRightComponent),
                footerLeftComponent = parseStatusBarComponent(preferences[Keys.FOOTER_LEFT_COMPONENT], default.footerLeftComponent),
                footerCenterComponent = parseStatusBarComponent(preferences[Keys.FOOTER_CENTER_COMPONENT], default.footerCenterComponent),
                footerRightComponent = parseStatusBarComponent(preferences[Keys.FOOTER_RIGHT_COMPONENT], default.footerRightComponent),
                statusBarFontSizeSp = preferences[Keys.STATUS_BAR_FONT_SIZE] ?: default.statusBarFontSizeSp,
                statusBarDimmed = preferences[Keys.STATUS_BAR_DIMMED] ?: default.statusBarDimmed,
                timeBatteryVariant = preferences[Keys.TIME_BATTERY_VARIANT].toEnumOrDefault(default.timeBatteryVariant),
                chapterTitleVariant = preferences[Keys.CHAPTER_TITLE_VARIANT].toEnumOrDefault(default.chapterTitleVariant),
                progressVariant = preferences[Keys.PROGRESS_VARIANT].toEnumOrDefault(default.progressVariant),
                standardPageCharCount = preferences[Keys.STANDARD_PAGE_CHAR_COUNT] ?: default.standardPageCharCount
            )
        }
        .distinctUntilChanged()

    val settingsState: StateFlow<ReadingSettings> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        settingsFlow.stateIn(
            scope = cacheScope,
            started = SharingStarted.Eagerly,
            initialValue = ReadingSettings.DEFAULT
        )
    }

    fun warmup() {
        settingsState
    }

    private suspend fun <T> updateKey(key: Preferences.Key<T>, value: T) {
        context.readingDataStore.edit { preferences ->
            if (preferences[key] == value) return@edit
            preferences[key] = value
        }
    }

    suspend fun updateSettings(settings: ReadingSettings) {
        val customThemesSerialized = serializeCustomThemes(settings.customThemes)
        val customFontsSerialized = serializeCustomFonts(settings.customFonts)
        context.readingDataStore.edit { preferences ->
            preferences[Keys.FONT_SIZE] = settings.fontSizeSp
            preferences[Keys.LINE_HEIGHT_MULTIPLIER] = settings.lineHeightMultiplier
            preferences[Keys.PARAGRAPH_SPACING] = settings.paragraphSpacingDp
            preferences[Keys.PADDING_TOP] = settings.pagePaddingTopDp
            preferences[Keys.PADDING_BOTTOM] = settings.pagePaddingBottomDp
            preferences[Keys.PADDING_LEFT] = settings.pagePaddingLeftDp
            preferences[Keys.PADDING_RIGHT] = settings.pagePaddingRightDp
            preferences[Keys.SELECTED_THEME_ID] = settings.selectedThemeId
            preferences[Keys.CUSTOM_THEMES_SERIALIZED] = customThemesSerialized
            preferences[Keys.THEME_MODE] = settings.themeMode.name
            preferences[Keys.PAGE_MODE] = settings.pageMode.name
            preferences[Keys.WRITING_MODE] = settings.writingMode.name
            preferences[Keys.DAMPED_PULL_SENSITIVITY] = settings.dampedPullSensitivity.name
            preferences[Keys.PAGE_TURN_ANIMATION] = settings.pageTurnAnimation.name
            preferences[Keys.SCROLL_OVERLAP_DP] = settings.scrollOverlapDp
            preferences[Keys.EDGE_FADE_MASK] = settings.edgeFadeMask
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
            preferences[Keys.TTS_SPEECH_RATE] = settings.ttsSpeechRate.coerceIn(
                ReadingSettings.MIN_TTS_SPEECH_RATE,
                ReadingSettings.MAX_TTS_SPEECH_RATE
            )
            preferences[Keys.TTS_PITCH] = settings.ttsPitch.coerceIn(
                ReadingSettings.MIN_TTS_PITCH,
                ReadingSettings.MAX_TTS_PITCH
            )
            preferences[Keys.TTS_ENGINE_PACKAGE] = settings.ttsEnginePackage
            preferences[Keys.TTS_VOICE_ID] = settings.ttsVoiceId
            preferences[Keys.TTS_AUTO_FOLLOW] = settings.ttsAutoFollow
            preferences[Keys.VOLUME_KEY_TURN] = settings.volumeKeyTurn
            preferences[Keys.REVERSE_VOLUME_KEYS] = settings.reverseVolumeKeys
            preferences[Keys.HAPTIC_FEEDBACK] = settings.hapticFeedback
            preferences[Keys.BOUNDARY_HAPTIC_FEEDBACK] = settings.boundaryHapticFeedback
            preferences[Keys.KEEP_SCREEN_ON] = settings.keepScreenOn
            preferences[Keys.FOLLOW_SYSTEM_BRIGHTNESS] = settings.followSystemBrightness
            preferences[Keys.CUSTOM_BRIGHTNESS] = settings.customBrightness.coerceIn(
                ReadingSettings.MIN_CUSTOM_BRIGHTNESS,
                ReadingSettings.MAX_CUSTOM_BRIGHTNESS
            )
            preferences[Keys.DOCK_ACTION_ORDER] = settings.dockActionOrder.joinToString(",") { it.name }
            preferences[Keys.OVERRIDE_BOOK_FONT] = settings.overrideBookFont
            preferences[Keys.FONT_PRESET] = settings.fontPreset
            preferences[Keys.CUSTOM_FONTS_SERIALIZED] = customFontsSerialized
            preferences[Keys.CUSTOM_FONT_SPECIMEN_TEXT] = settings.customFontSpecimenText
            preferences[Keys.FONT_WEIGHT] = settings.fontWeight
            preferences[Keys.CUSTOM_CSS_TIMESTAMP] = settings.customCssTimestamp
            preferences[Keys.OVERRIDE_BOOK_LAYOUT] = settings.overrideBookLayout
            preferences[Keys.LETTER_SPACING] = settings.letterSpacingSp
            preferences[Keys.WORD_SPACING] = settings.wordSpacingSp
            preferences[Keys.INDENT_CHARS] = settings.indentChars
            preferences[Keys.TEXT_ALIGN] = settings.textAlign
            preferences[Keys.IS_HYPHENATION_ENABLED] = settings.isHyphenationEnabled
            preferences[Keys.DISABLED_CSS_FILTERS] = settings.disabledCssFilters
            preferences[Keys.HEADER_LEFT_COMPONENT] = settings.headerLeftComponent?.name ?: STATUS_BAR_NONE
            preferences[Keys.HEADER_CENTER_COMPONENT] = settings.headerCenterComponent?.name ?: STATUS_BAR_NONE
            preferences[Keys.HEADER_RIGHT_COMPONENT] = settings.headerRightComponent?.name ?: STATUS_BAR_NONE
            preferences[Keys.FOOTER_LEFT_COMPONENT] = settings.footerLeftComponent?.name ?: STATUS_BAR_NONE
            preferences[Keys.FOOTER_CENTER_COMPONENT] = settings.footerCenterComponent?.name ?: STATUS_BAR_NONE
            preferences[Keys.FOOTER_RIGHT_COMPONENT] = settings.footerRightComponent?.name ?: STATUS_BAR_NONE
            preferences[Keys.STATUS_BAR_FONT_SIZE] = settings.statusBarFontSizeSp
            preferences[Keys.STATUS_BAR_DIMMED] = settings.statusBarDimmed
            preferences[Keys.TIME_BATTERY_VARIANT] = settings.timeBatteryVariant.name
            preferences[Keys.CHAPTER_TITLE_VARIANT] = settings.chapterTitleVariant.name
            preferences[Keys.PROGRESS_VARIANT] = settings.progressVariant.name
            preferences[Keys.STANDARD_PAGE_CHAR_COUNT] = settings.standardPageCharCount
        }
    }

    suspend fun updatePageMode(pageMode: PageMode) = updateKey(Keys.PAGE_MODE, pageMode.name)

    suspend fun updateWritingMode(writingMode: WritingMode) = updateKey(Keys.WRITING_MODE, writingMode.name)

    suspend fun updatePageTurnAnimation(animation: PageTurnAnimation) =
        updateKey(Keys.PAGE_TURN_ANIMATION, animation.name)

    suspend fun updateEdgeFadeMask(enabled: Boolean) = updateKey(Keys.EDGE_FADE_MASK, enabled)

    suspend fun updateTapSidesToTurn(enabled: Boolean) = updateKey(Keys.TAP_SIDES_TO_TURN, enabled)

    suspend fun updateSwapTapZones(enabled: Boolean) = updateKey(Keys.SWAP_TAP_ZONES, enabled)

    suspend fun updateOneHandedMode(enabled: Boolean) = updateKey(Keys.ONE_HANDED_MODE, enabled)

    suspend fun updateTapZoneLayout(layout: TapZoneLayout) = updateKey(Keys.TAP_ZONE_LAYOUT, layout.name)

    suspend fun updateCustomTapGrid(
        x1: Float,
        x2: Float,
        y1: Float,
        y2: Float,
        actions: List<ReaderTapAction>
    ) {
        val serializedActions = actions.joinToString(",") { it.name }
        context.readingDataStore.edit { preferences ->
            if (preferences[Keys.CUSTOM_TAP_GRID_X1] == x1 &&
                preferences[Keys.CUSTOM_TAP_GRID_X2] == x2 &&
                preferences[Keys.CUSTOM_TAP_GRID_Y1] == y1 &&
                preferences[Keys.CUSTOM_TAP_GRID_Y2] == y2 &&
                preferences[Keys.CUSTOM_TAP_GRID_ACTIONS] == serializedActions
            ) return@edit

            preferences[Keys.CUSTOM_TAP_GRID_X1] = x1
            preferences[Keys.CUSTOM_TAP_GRID_X2] = x2
            preferences[Keys.CUSTOM_TAP_GRID_Y1] = y1
            preferences[Keys.CUSTOM_TAP_GRID_Y2] = y2
            preferences[Keys.CUSTOM_TAP_GRID_ACTIONS] = serializedActions
        }
    }

    suspend fun resetCustomTapGrid() {
        context.readingDataStore.edit { preferences ->
            val default = ReadingSettings.DEFAULT
            if (preferences[Keys.CUSTOM_TAP_GRID_X1] == default.customTapGridX1 &&
                preferences[Keys.CUSTOM_TAP_GRID_X2] == default.customTapGridX2 &&
                preferences[Keys.CUSTOM_TAP_GRID_Y1] == default.customTapGridY1 &&
                preferences[Keys.CUSTOM_TAP_GRID_Y2] == default.customTapGridY2 &&
                (preferences[Keys.CUSTOM_TAP_GRID_ACTIONS] == null || preferences[Keys.CUSTOM_TAP_GRID_ACTIONS] == DEFAULT_TAP_GRID_ACTIONS_SERIALIZED)
            ) return@edit
            preferences[Keys.CUSTOM_TAP_GRID_X1] = default.customTapGridX1
            preferences[Keys.CUSTOM_TAP_GRID_X2] = default.customTapGridX2
            preferences[Keys.CUSTOM_TAP_GRID_Y1] = default.customTapGridY1
            preferences[Keys.CUSTOM_TAP_GRID_Y2] = default.customTapGridY2
            preferences[Keys.CUSTOM_TAP_GRID_ACTIONS] = DEFAULT_TAP_GRID_ACTIONS_SERIALIZED
        }
    }

    suspend fun updateAutoTurnEnabled(enabled: Boolean) = updateKey(Keys.AUTO_TURN_ENABLED, enabled)

    suspend fun updateAutoTurnIntervalSeconds(seconds: Int) =
        updateKey(Keys.AUTO_TURN_INTERVAL_SECONDS, seconds)

    suspend fun updateDoubleTapAction(action: DoubleTapAction) =
        updateKey(Keys.DOUBLE_TAP_ACTION, action.name)

    suspend fun updateVolumeKeyTurn(enabled: Boolean) = updateKey(Keys.VOLUME_KEY_TURN, enabled)

    suspend fun updateReverseVolumeKeys(enabled: Boolean) = updateKey(Keys.REVERSE_VOLUME_KEYS, enabled)

    suspend fun updateHapticFeedback(enabled: Boolean) = updateKey(Keys.HAPTIC_FEEDBACK, enabled)

    suspend fun updateBoundaryHapticFeedback(enabled: Boolean) =
        updateKey(Keys.BOUNDARY_HAPTIC_FEEDBACK, enabled)

    suspend fun updateKeepScreenOn(enabled: Boolean) = updateKey(Keys.KEEP_SCREEN_ON, enabled)

    suspend fun updateBrightness(followSystem: Boolean, brightness: Float) {
        val clamped = brightness.coerceIn(
            ReadingSettings.MIN_CUSTOM_BRIGHTNESS,
            ReadingSettings.MAX_CUSTOM_BRIGHTNESS
        )
        context.readingDataStore.edit { preferences ->
            if (preferences[Keys.FOLLOW_SYSTEM_BRIGHTNESS] == followSystem &&
                preferences[Keys.CUSTOM_BRIGHTNESS] == clamped
            ) return@edit
            preferences[Keys.FOLLOW_SYSTEM_BRIGHTNESS] = followSystem
            preferences[Keys.CUSTOM_BRIGHTNESS] = clamped
        }
    }

    suspend fun updateBookStyleOverride(overrideFont: Boolean, overrideLayout: Boolean) {
        context.readingDataStore.edit { preferences ->
            if (preferences[Keys.OVERRIDE_BOOK_FONT] == overrideFont &&
                preferences[Keys.OVERRIDE_BOOK_LAYOUT] == overrideLayout
            ) return@edit
            preferences[Keys.OVERRIDE_BOOK_FONT] = overrideFont
            preferences[Keys.OVERRIDE_BOOK_LAYOUT] = overrideLayout
        }
    }

    suspend fun updateDockActionOrder(order: List<ReaderDockAction>) =
        updateKey(Keys.DOCK_ACTION_ORDER, order.joinToString(",") { it.name })

    suspend fun updateOverrideBookFont(enabled: Boolean) = updateKey(Keys.OVERRIDE_BOOK_FONT, enabled)

    suspend fun updateFontPreset(preset: String) = updateKey(Keys.FONT_PRESET, preset)

    suspend fun updateCustomFonts(
        fonts: List<CustomFontItem>,
        fontPreset: String? = null
    ) {
        val serialized = serializeCustomFonts(fonts)
        val trimmedPreset = fontPreset?.trim()?.takeIf { it.isNotEmpty() }
        context.readingDataStore.edit { preferences ->
            val existingRaw = preferences[Keys.CUSTOM_FONTS_SERIALIZED]
            if (parseCustomFontsResult(existingRaw) is CustomFontsParseResult.Corrupted) {
                throw IllegalStateException("Refusing to overwrite corrupted custom fonts preferences")
            }
            var changed = false
            if (existingRaw != serialized) {
                preferences[Keys.CUSTOM_FONTS_SERIALIZED] = serialized
                changed = true
            }
            if (trimmedPreset != null && preferences[Keys.FONT_PRESET] != trimmedPreset) {
                preferences[Keys.FONT_PRESET] = trimmedPreset
                changed = true
            }
            if (!changed) return@edit
        }
    }

    suspend fun updateCustomFontSpecimenText(text: String) =
        updateKey(Keys.CUSTOM_FONT_SPECIMEN_TEXT, text)

    suspend fun updateTypographySliderSettings(
        fontSizeSp: Float,
        fontWeight: Int,
        lineHeightMultiplier: Float,
        paragraphSpacingDp: Float,
        letterSpacingSp: Float,
        wordSpacingSp: Float,
        indentChars: Float
    ) {
        context.readingDataStore.edit { preferences ->
            if (preferences[Keys.FONT_SIZE] == fontSizeSp &&
                preferences[Keys.FONT_WEIGHT] == fontWeight &&
                preferences[Keys.LINE_HEIGHT_MULTIPLIER] == lineHeightMultiplier &&
                preferences[Keys.PARAGRAPH_SPACING] == paragraphSpacingDp &&
                preferences[Keys.LETTER_SPACING] == letterSpacingSp &&
                preferences[Keys.WORD_SPACING] == wordSpacingSp &&
                preferences[Keys.INDENT_CHARS] == indentChars
            ) return@edit

            preferences[Keys.FONT_SIZE] = fontSizeSp
            preferences[Keys.FONT_WEIGHT] = fontWeight
            preferences[Keys.LINE_HEIGHT_MULTIPLIER] = lineHeightMultiplier
            preferences[Keys.PARAGRAPH_SPACING] = paragraphSpacingDp
            preferences[Keys.LETTER_SPACING] = letterSpacingSp
            preferences[Keys.WORD_SPACING] = wordSpacingSp
            preferences[Keys.INDENT_CHARS] = indentChars
        }
    }

    suspend fun updateControlsSliderSettings(
        sensitivity: DampedPullSensitivity,
        overlapDp: Float,
        autoTurnInterval: Int
    ) {
        context.readingDataStore.edit { preferences ->
            if (preferences[Keys.DAMPED_PULL_SENSITIVITY] == sensitivity.name &&
                preferences[Keys.SCROLL_OVERLAP_DP] == overlapDp &&
                preferences[Keys.AUTO_TURN_INTERVAL_SECONDS] == autoTurnInterval
            ) return@edit
            preferences[Keys.DAMPED_PULL_SENSITIVITY] = sensitivity.name
            preferences[Keys.SCROLL_OVERLAP_DP] = overlapDp
            preferences[Keys.AUTO_TURN_INTERVAL_SECONDS] = autoTurnInterval
        }
    }

    suspend fun updateStatusBarSliderSettings(
        fontSizeSp: Float,
        standardPageCharCount: Int
    ) {
        context.readingDataStore.edit { preferences ->
            if (preferences[Keys.STATUS_BAR_FONT_SIZE] == fontSizeSp &&
                preferences[Keys.STANDARD_PAGE_CHAR_COUNT] == standardPageCharCount
            ) return@edit
            preferences[Keys.STATUS_BAR_FONT_SIZE] = fontSizeSp
            preferences[Keys.STANDARD_PAGE_CHAR_COUNT] = standardPageCharCount
        }
    }

    suspend fun updateCustomCssTimestamp(timestamp: Long) = updateKey(Keys.CUSTOM_CSS_TIMESTAMP, timestamp)

    suspend fun updateOverrideBookLayout(enabled: Boolean) =
        updateKey(Keys.OVERRIDE_BOOK_LAYOUT, enabled)

    suspend fun updateTextAlign(align: String) = updateKey(Keys.TEXT_ALIGN, align)

    suspend fun updateHyphenationEnabled(enabled: Boolean) =
        updateKey(Keys.IS_HYPHENATION_ENABLED, enabled)

    suspend fun updateDisabledCssFilters(filters: Set<String>) =
        updateKey(Keys.DISABLED_CSS_FILTERS, filters)

    suspend fun updateStatusBarSlot(slot: StatusBarSlot, component: StatusBarComponent?) {
        val key = when (slot) {
            StatusBarSlot.HeaderLeft -> Keys.HEADER_LEFT_COMPONENT
            StatusBarSlot.HeaderCenter -> Keys.HEADER_CENTER_COMPONENT
            StatusBarSlot.HeaderRight -> Keys.HEADER_RIGHT_COMPONENT
            StatusBarSlot.FooterLeft -> Keys.FOOTER_LEFT_COMPONENT
            StatusBarSlot.FooterCenter -> Keys.FOOTER_CENTER_COMPONENT
            StatusBarSlot.FooterRight -> Keys.FOOTER_RIGHT_COMPONENT
        }
        updateKey(key, component?.name ?: STATUS_BAR_NONE)
    }

    suspend fun updateTimeBatteryVariant(variant: TimeBatteryVariant) =
        updateKey(Keys.TIME_BATTERY_VARIANT, variant.name)

    suspend fun updateChapterTitleVariant(variant: ChapterTitleVariant) =
        updateKey(Keys.CHAPTER_TITLE_VARIANT, variant.name)

    suspend fun updateProgressVariant(variant: ProgressVariant) =
        updateKey(Keys.PROGRESS_VARIANT, variant.name)

    suspend fun updateStatusBarDimmed(dimmed: Boolean) =
        updateKey(Keys.STATUS_BAR_DIMMED, dimmed)

    suspend fun resetStatusBarSettings() {
        context.readingDataStore.edit { preferences ->
            val default = ReadingSettings.DEFAULT
            val headerLeft = default.headerLeftComponent?.name ?: STATUS_BAR_NONE
            val headerCenter = default.headerCenterComponent?.name ?: STATUS_BAR_NONE
            val headerRight = default.headerRightComponent?.name ?: STATUS_BAR_NONE
            val footerLeft = default.footerLeftComponent?.name ?: STATUS_BAR_NONE
            val footerCenter = default.footerCenterComponent?.name ?: STATUS_BAR_NONE
            val footerRight = default.footerRightComponent?.name ?: STATUS_BAR_NONE
            if (preferences[Keys.HEADER_LEFT_COMPONENT] == headerLeft &&
                preferences[Keys.HEADER_CENTER_COMPONENT] == headerCenter &&
                preferences[Keys.HEADER_RIGHT_COMPONENT] == headerRight &&
                preferences[Keys.FOOTER_LEFT_COMPONENT] == footerLeft &&
                preferences[Keys.FOOTER_CENTER_COMPONENT] == footerCenter &&
                preferences[Keys.FOOTER_RIGHT_COMPONENT] == footerRight &&
                preferences[Keys.STATUS_BAR_FONT_SIZE] == default.statusBarFontSizeSp &&
                preferences[Keys.STATUS_BAR_DIMMED] == default.statusBarDimmed &&
                preferences[Keys.TIME_BATTERY_VARIANT] == default.timeBatteryVariant.name &&
                preferences[Keys.CHAPTER_TITLE_VARIANT] == default.chapterTitleVariant.name &&
                preferences[Keys.PROGRESS_VARIANT] == default.progressVariant.name &&
                preferences[Keys.STANDARD_PAGE_CHAR_COUNT] == default.standardPageCharCount
            ) return@edit
            preferences[Keys.HEADER_LEFT_COMPONENT] = headerLeft
            preferences[Keys.HEADER_CENTER_COMPONENT] = headerCenter
            preferences[Keys.HEADER_RIGHT_COMPONENT] = headerRight
            preferences[Keys.FOOTER_LEFT_COMPONENT] = footerLeft
            preferences[Keys.FOOTER_CENTER_COMPONENT] = footerCenter
            preferences[Keys.FOOTER_RIGHT_COMPONENT] = footerRight
            preferences[Keys.STATUS_BAR_FONT_SIZE] = default.statusBarFontSizeSp
            preferences[Keys.STATUS_BAR_DIMMED] = default.statusBarDimmed
            preferences[Keys.TIME_BATTERY_VARIANT] = default.timeBatteryVariant.name
            preferences[Keys.CHAPTER_TITLE_VARIANT] = default.chapterTitleVariant.name
            preferences[Keys.PROGRESS_VARIANT] = default.progressVariant.name
            preferences[Keys.STANDARD_PAGE_CHAR_COUNT] = default.standardPageCharCount
        }
    }

    suspend fun updateSelectedThemeId(themeId: String) {
        val trimmed = themeId.trim()
        if (trimmed.isEmpty()) return
        updateKey(Keys.SELECTED_THEME_ID, trimmed)
    }

    suspend fun updateCustomThemes(
        themes: List<ReaderThemeItem>,
        selectedThemeId: String? = null
    ) {
        val serialized = serializeCustomThemes(themes)
        val trimmedSelectedId = selectedThemeId?.trim()?.takeIf { it.isNotEmpty() }
        context.readingDataStore.edit { preferences ->
            var changed = false
            if (preferences[Keys.CUSTOM_THEMES_SERIALIZED] != serialized) {
                preferences[Keys.CUSTOM_THEMES_SERIALIZED] = serialized
                changed = true
            }
            if (trimmedSelectedId != null && preferences[Keys.SELECTED_THEME_ID] != trimmedSelectedId) {
                preferences[Keys.SELECTED_THEME_ID] = trimmedSelectedId
                changed = true
            }
            if (!changed) return@edit
        }
    }

    suspend fun updateThemeColors(
        themeId: String,
        lightBg: String,
        lightText: String,
        darkBg: String,
        darkText: String
    ) {
        context.readingDataStore.edit { preferences ->
            val existing = parseCustomThemes(preferences[Keys.CUSTOM_THEMES_SERIALIZED])
            val target = existing.firstOrNull { it.id == themeId } ?: return@edit
            if (target.lightBgHex == lightBg && target.lightTextHex == lightText &&
                target.darkBgHex == darkBg && target.darkTextHex == darkText
            ) return@edit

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

    suspend fun updateThemeMode(mode: DarkModePreference) = updateKey(Keys.THEME_MODE, mode.name)

    suspend fun updatePageMargins(top: Float, bottom: Float, left: Float, right: Float) {
        context.readingDataStore.edit { preferences ->
            if (preferences[Keys.PADDING_TOP] == top &&
                preferences[Keys.PADDING_BOTTOM] == bottom &&
                preferences[Keys.PADDING_LEFT] == left &&
                preferences[Keys.PADDING_RIGHT] == right
            ) return@edit
            preferences[Keys.PADDING_TOP] = top
            preferences[Keys.PADDING_BOTTOM] = bottom
            preferences[Keys.PADDING_LEFT] = left
            preferences[Keys.PADDING_RIGHT] = right
        }
    }

    suspend fun updateMarginTopDp(margin: Float) = updateKey(Keys.PADDING_TOP, margin)

    suspend fun updateMarginBottomDp(margin: Float) = updateKey(Keys.PADDING_BOTTOM, margin)

    suspend fun updateMarginLeftDp(margin: Float) = updateKey(Keys.PADDING_LEFT, margin)

    suspend fun updateMarginRightDp(margin: Float) = updateKey(Keys.PADDING_RIGHT, margin)

    suspend fun updateTtsSpeechRate(rate: Float) = updateKey(
        Keys.TTS_SPEECH_RATE,
        rate.coerceIn(ReadingSettings.MIN_TTS_SPEECH_RATE, ReadingSettings.MAX_TTS_SPEECH_RATE)
    )

    suspend fun updateTtsPitch(pitch: Float) = updateKey(
        Keys.TTS_PITCH,
        pitch.coerceIn(ReadingSettings.MIN_TTS_PITCH, ReadingSettings.MAX_TTS_PITCH)
    )

    suspend fun updateTtsEnginePackage(enginePackage: String) = updateKey(Keys.TTS_ENGINE_PACKAGE, enginePackage)

    suspend fun updateTtsVoiceId(voiceId: String) = updateKey(Keys.TTS_VOICE_ID, voiceId)

    suspend fun updateTtsAutoFollow(autoFollow: Boolean) = updateKey(Keys.TTS_AUTO_FOLLOW, autoFollow)

    private companion object {
        const val TAG = "ReadingSettingsStore"
    }
}
