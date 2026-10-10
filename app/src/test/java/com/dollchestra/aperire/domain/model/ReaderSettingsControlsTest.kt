package com.dollchestra.aperire.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderSettingsControlsTest {

    @Test
    fun testPageModeUpdateAndMutualExclusivity() {
        val initial = ReadingSettings()
        assertEquals(PageMode.Horizontal, initial.pageMode)

        val vertical = initial.copy(
            pageMode = PageMode.Vertical,
            isolatedChapters = true,
            scrollOverlapDp = 60f,
            hideScrollBar = true
        )
        assertEquals(PageMode.Vertical, vertical.pageMode)
        assertTrue(vertical.isolatedChapters)
        assertEquals(60f, vertical.scrollOverlapDp)
        assertTrue(vertical.hideScrollBar)

        val horizontal = vertical.copy(
            pageMode = PageMode.Horizontal,
            pageTurnAnimation = PageTurnAnimation.Cover
        )
        assertEquals(PageMode.Horizontal, horizontal.pageMode)
        assertEquals(PageTurnAnimation.Cover, horizontal.pageTurnAnimation)
    }

    @Test
    fun testControlsFeedbackAndGesturesUpdate() {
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
}
