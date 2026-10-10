package com.dollchestra.aperire.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingSettingsTest {

    @Test
    fun defaultSettings_haveExpectedDefaults() {
        val settings = ReadingSettings()
        assertEquals(PageMode.Horizontal, settings.pageMode)
        assertEquals(PageTurnAnimation.Slide, settings.pageTurnAnimation)
        assertFalse(settings.isolatedChapters)
        assertEquals("wave", settings.selectedChapterDividerId)
        assertTrue(settings.customChapterDividers.isEmpty())
        assertEquals(40f, settings.scrollOverlapDp)
        assertFalse(settings.hideScrollBar)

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
        assertEquals(400, settings.fontWeight)
        assertFalse(settings.overrideBookLayout)
        assertEquals(0f, settings.letterSpacingSp)
        assertEquals(0f, settings.wordSpacingSp)
        assertEquals(2f, settings.indentChars)
        assertEquals("justify", settings.textAlign)
        assertTrue(settings.isHyphenationEnabled)
        assertTrue(settings.disabledCssFilters.isEmpty())
        assertEquals(0, settings.chineseVariant)
        assertTrue(settings.isMergeEmptyLinesEnabled)

        // Status Bar defaults
        assertEquals(StatusBarComponent.ChapterTitle, settings.headerLeftComponent)
        assertEquals(null, settings.headerCenterComponent)
        assertEquals(null, settings.headerRightComponent)
        assertEquals(StatusBarComponent.ReadingProgress, settings.footerLeftComponent)
        assertEquals(null, settings.footerCenterComponent)
        assertEquals(StatusBarComponent.TimeAndBattery, settings.footerRightComponent)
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
        assertEquals("parchment", settings.selectedThemeId)
        assertTrue(settings.customThemes.isEmpty())
        assertTrue(settings.themeFollowSystem)
        assertFalse(settings.themeManualDarkMode)
    }

    @Test
    fun enums_haveCorrectValues() {
        assertEquals(listOf(PageMode.Horizontal, PageMode.Vertical), PageMode.entries)
        assertEquals(
            listOf(PageTurnAnimation.Slide, PageTurnAnimation.Cover, PageTurnAnimation.Fade, PageTurnAnimation.Curl, PageTurnAnimation.None),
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
