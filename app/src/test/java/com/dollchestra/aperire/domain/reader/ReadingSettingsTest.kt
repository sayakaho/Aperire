package com.dollchestra.aperire.domain.reader

import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.components.descRes
import com.dollchestra.aperire.ui.components.titleRes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingSettingsTest {

    @Test
    fun defaultSettings_haveExpectedDefaults() {
        val settings = ReadingSettings()
        assertEquals(PageMode.Paged, settings.pageMode)
        assertEquals(WritingMode.Auto, settings.writingMode)
        assertEquals(PageTurnAnimation.Slide, settings.pageTurnAnimation)
        assertEquals(40f, settings.scrollOverlapDp)

        assertTrue(settings.tapSidesToTurn)
        assertFalse(settings.swapTapZones)
        assertFalse(settings.oneHandedMode)
        assertEquals(TapZoneLayout.LeftRight, settings.tapZoneLayout)

        assertEquals(0.33f, settings.customTapGridX1)
        assertEquals(0.67f, settings.customTapGridX2)
        assertEquals(0.33f, settings.customTapGridY1)
        assertEquals(0.67f, settings.customTapGridY2)
        assertEquals(DEFAULT_CUSTOM_TAP_GRID_ACTIONS, settings.customTapGridActions)

        assertFalse(settings.autoTurnEnabled)
        assertEquals(5, settings.autoTurnIntervalSeconds)
        assertEquals(DoubleTapAction.None, settings.doubleTapAction)

        assertTrue(settings.volumeKeyTurn)
        assertFalse(settings.reverseVolumeKeys)
        assertFalse(settings.hapticFeedback)
        assertTrue(settings.boundaryHapticFeedback)
        assertTrue(settings.keepScreenOn)

        // Typography defaults
        assertFalse(settings.overrideBookFont)
        assertEquals("system", settings.fontPreset)
        assertTrue(settings.customFonts.isEmpty())
        assertEquals("", settings.customFontSpecimenText)
        assertEquals(400, settings.fontWeight)
        assertFalse(settings.overrideBookLayout)
        assertEquals(0f, settings.letterSpacingSp)
        assertEquals(0f, settings.wordSpacingSp)
        assertEquals(2f, settings.indentChars)
        assertEquals("justify", settings.textAlign)
        assertTrue(settings.isHyphenationEnabled)
        assertTrue(settings.disabledCssFilters.isEmpty())

        // Status Bar defaults
        assertEquals(StatusBarComponent.ChapterTitle, settings.headerLeftComponent)
        assertEquals(null, settings.headerCenterComponent)
        assertEquals(null, settings.headerRightComponent)
        assertEquals(StatusBarComponent.TimeAndBattery, settings.footerLeftComponent)
        assertEquals(null, settings.footerCenterComponent)
        assertEquals(StatusBarComponent.ReadingProgress, settings.footerRightComponent)
        assertEquals(11f, settings.statusBarFontSizeSp)
        assertTrue(settings.statusBarDimmed)
        assertEquals(TimeBatteryVariant.TimeAndIcon, settings.timeBatteryVariant)
        assertEquals(ProgressVariant.TotalPercentage, settings.progressVariant)
        assertEquals(ChapterTitleVariant.TitleOnly, settings.chapterTitleVariant)
        assertEquals(800, settings.standardPageCharCount)

        // Page & Theme defaults
        assertEquals(24f, settings.pagePaddingTopDp)
        assertEquals(24f, settings.pagePaddingBottomDp)
        assertEquals(18f, settings.pagePaddingLeftDp)
        assertEquals(18f, settings.pagePaddingRightDp)
        assertEquals("wheat", settings.selectedThemeId)
        assertTrue(settings.customThemes.isEmpty())
        assertEquals(com.dollchestra.aperire.domain.system.DarkModePreference.System, settings.themeMode)
    }

    @Test
    fun enums_haveCorrectValues() {
        assertEquals(listOf(PageMode.Paged, PageMode.Scroll), PageMode.entries)
        assertEquals(listOf(WritingMode.Auto, WritingMode.Horizontal, WritingMode.VerticalRtl), WritingMode.entries)
        assertEquals(
            listOf(PageTurnAnimation.Slide, PageTurnAnimation.Cover, PageTurnAnimation.Fade, PageTurnAnimation.None),
            PageTurnAnimation.entries
        )
        assertEquals(listOf(TapZoneLayout.LeftRight, TapZoneLayout.UpDown, TapZoneLayout.EdgeOnly, TapZoneLayout.Custom), TapZoneLayout.entries)
        assertEquals(listOf(ReaderTapAction.PrevPage, ReaderTapAction.NextPage, ReaderTapAction.ToggleControls), ReaderTapAction.entries)
        assertEquals(
            listOf(DoubleTapAction.None, DoubleTapAction.ToggleBookmark, DoubleTapAction.ToggleAutoTurn, DoubleTapAction.ToggleTheme),
            DoubleTapAction.entries
        )
        assertEquals(
            listOf(StatusBarComponent.ChapterTitle, StatusBarComponent.ReadingProgress, StatusBarComponent.TimeAndBattery),
            StatusBarComponent.entries
        )
        assertEquals(
            listOf(
                StatusBarSlot.HeaderLeft, StatusBarSlot.HeaderCenter, StatusBarSlot.HeaderRight,
                StatusBarSlot.FooterLeft, StatusBarSlot.FooterCenter, StatusBarSlot.FooterRight
            ),
            StatusBarSlot.entries
        )
        assertEquals(
            listOf(
                TimeBatteryVariant.TimeAndIcon, TimeBatteryVariant.TimeAndPercentage,
                TimeBatteryVariant.TimeAndIconAndPercentage, TimeBatteryVariant.TimeOnly,
                TimeBatteryVariant.IconOnly, TimeBatteryVariant.PercentageOnly
            ),
            TimeBatteryVariant.entries
        )
        assertEquals(
            listOf(ChapterTitleVariant.TitleOnly, ChapterTitleVariant.TitleAndChapterPages),
            ChapterTitleVariant.entries
        )
        assertEquals(
            listOf(
                ProgressVariant.TotalPercentage,
                ProgressVariant.TotalChapters,
                ProgressVariant.StandardPages
            ),
            ProgressVariant.entries
        )
    }

    @Test
    fun bookCssStyleFilter_hasExpectedEntriesAndResourceMapping() {
        val entries = BookCssStyleFilter.entries
        assertEquals(6, entries.size)

        assertEquals(R.string.reader_settings_disable_css_opt_color, BookCssStyleFilter.Colors.titleRes)
        assertEquals(R.string.reader_settings_disable_css_opt_color_desc, BookCssStyleFilter.Colors.descRes)

        assertEquals(R.string.reader_settings_disable_css_opt_font, BookCssStyleFilter.Fonts.titleRes)
        assertEquals(R.string.reader_settings_disable_css_opt_font_desc, BookCssStyleFilter.Fonts.descRes)

        assertEquals(R.string.reader_settings_disable_css_opt_size_height, BookCssStyleFilter.Sizes.titleRes)
        assertEquals(R.string.reader_settings_disable_css_opt_size_height_desc, BookCssStyleFilter.Sizes.descRes)

        assertEquals(R.string.reader_settings_disable_css_opt_margins, BookCssStyleFilter.Margins.titleRes)
        assertEquals(R.string.reader_settings_disable_css_opt_margins_desc, BookCssStyleFilter.Margins.descRes)

        assertEquals(R.string.reader_settings_disable_css_opt_align, BookCssStyleFilter.Alignment.titleRes)
        assertEquals(R.string.reader_settings_disable_css_opt_align_desc, BookCssStyleFilter.Alignment.descRes)

        assertEquals(R.string.reader_settings_disable_css_opt_decorations, BookCssStyleFilter.Decorations.titleRes)
        assertEquals(R.string.reader_settings_disable_css_opt_decorations_desc, BookCssStyleFilter.Decorations.descRes)
    }

    @Test
    fun pageModeUpdateAndMutualExclusivity() {
        val initial = ReadingSettings()
        assertEquals(PageMode.Paged, initial.pageMode)

        val scroll = initial.copy(
            pageMode = PageMode.Scroll,
            scrollOverlapDp = 60f
        )
        assertEquals(PageMode.Scroll, scroll.pageMode)
        assertEquals(60f, scroll.scrollOverlapDp)

        val paged = scroll.copy(
            pageMode = PageMode.Paged,
            pageTurnAnimation = PageTurnAnimation.Cover
        )
        assertEquals(PageMode.Paged, paged.pageMode)
        assertEquals(PageTurnAnimation.Cover, paged.pageTurnAnimation)
    }

    @Test
    fun resolvedWritingLayout_autoAndExplicitModes() {
        assertEquals(
            ResolvedWritingLayout.HORIZONTAL_LTR,
            ResolvedWritingLayout.resolve(WritingMode.Auto, null, null)
        )
        assertEquals(
            ResolvedWritingLayout.VERTICAL_RTL,
            ResolvedWritingLayout.resolve(WritingMode.Auto, null, "rtl")
        )
        assertEquals(
            ResolvedWritingLayout.VERTICAL_RTL,
            ResolvedWritingLayout.resolve(WritingMode.Auto, "vertical-rl", null)
        )
        assertEquals(
            ResolvedWritingLayout.HORIZONTAL_RTL,
            ResolvedWritingLayout.resolve(WritingMode.Auto, "horizontal-tb", "rtl")
        )
        assertEquals(
            ResolvedWritingLayout.HORIZONTAL_LTR,
            ResolvedWritingLayout.resolve(WritingMode.Horizontal, "vertical-rl", "rtl")
        )
        assertEquals(
            ResolvedWritingLayout.VERTICAL_RTL,
            ResolvedWritingLayout.resolve(WritingMode.VerticalRtl, "horizontal-tb", "ltr")
        )
    }

    @Test
    fun controlsFeedbackAndGesturesUpdate() {
        val initial = ReadingSettings()

        val updated = initial.copy(
            tapSidesToTurn = true,
            swapTapZones = true,
            oneHandedMode = true,
            tapZoneLayout = TapZoneLayout.UpDown,
            autoTurnEnabled = true,
            autoTurnIntervalSeconds = 10,
            doubleTapAction = DoubleTapAction.ToggleBookmark,
            volumeKeyTurn = true,
            reverseVolumeKeys = true,
            hapticFeedback = true,
            boundaryHapticFeedback = false,
            keepScreenOn = false
        )

        assertTrue(updated.tapSidesToTurn)
        assertTrue(updated.swapTapZones)
        assertTrue(updated.oneHandedMode)
        assertEquals(TapZoneLayout.UpDown, updated.tapZoneLayout)
        assertTrue(updated.autoTurnEnabled)
        assertEquals(10, updated.autoTurnIntervalSeconds)
        assertEquals(DoubleTapAction.ToggleBookmark, updated.doubleTapAction)
        assertTrue(updated.volumeKeyTurn)
        assertTrue(updated.reverseVolumeKeys)
        assertTrue(updated.hapticFeedback)
        assertFalse(updated.boundaryHapticFeedback)
        assertFalse(updated.keepScreenOn)
    }

    @Test
    fun pageMargins_canBeIndependentlyConfigured() {
        val initial = ReadingSettings()
        val customTop = initial.copy(pagePaddingTopDp = 32f)
        assertEquals(32f, customTop.pagePaddingTopDp)
        assertEquals(24f, customTop.pagePaddingBottomDp)
        assertEquals(18f, customTop.pagePaddingLeftDp)
        assertEquals(18f, customTop.pagePaddingRightDp)

        val customBottom = initial.copy(pagePaddingBottomDp = 40f)
        assertEquals(24f, customBottom.pagePaddingTopDp)
        assertEquals(40f, customBottom.pagePaddingBottomDp)

        val customLeft = initial.copy(pagePaddingLeftDp = 12f)
        assertEquals(12f, customLeft.pagePaddingLeftDp)
        assertEquals(18f, customLeft.pagePaddingRightDp)

        val customRight = initial.copy(pagePaddingRightDp = 36f)
        assertEquals(18f, customRight.pagePaddingLeftDp)
        assertEquals(36f, customRight.pagePaddingRightDp)
    }
}
