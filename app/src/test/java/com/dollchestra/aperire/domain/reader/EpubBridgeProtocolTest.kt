package com.dollchestra.aperire.domain.reader

import com.dollchestra.aperire.ui.reader.host.EpubBridgeHandler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class EpubBridgeProtocolTest {

    @Test
    fun testSentinel() {
        assertEquals(Int.MAX_VALUE, JUMP_TO_END_SENTINEL)
    }

    @Test
    fun testInboundCommandSerialization() {
        val navigate = ReaderInboundCommand.Navigate(
            requestId = 1001L,
            chapterIndex = 3,
            url = "https://book.epub.local/text/ch3.xhtml",
            direction = NavigationDirection.JUMP,
            toEnd = false,
            initialProgress = 0.5f,
            initialCharOffset = 200
        )
        val navJson = ReaderJson.encodeToString<ReaderInboundCommand>(navigate)
        assertTrue(navJson.contains("\"requestId\":1001"))
        assertTrue(navJson.contains("\"direction\":\"jump\""))
        assertTrue(navJson.contains("\"type\":\"NAVIGATE\""))

        val setPageMode = ReaderInboundCommand.SetPageMode(
            mode = ReaderPageMode.VERTICAL,
            animation = ReaderPageTurnAnimation.SLIDE,
            scrollOverlapPx = 50f
        )
        val modeJson = ReaderJson.encodeToString<ReaderInboundCommand>(setPageMode)
        assertTrue(modeJson.contains("\"type\":\"SET_PAGE_MODE\""))
        assertTrue(modeJson.contains("\"scrollOverlapPx\":50.0"))
        assertTrue(modeJson.contains("\"mode\":\"vertical\""))

        val applyPalette = ReaderInboundCommand.ApplyPalette(
            bgHex = "#121212",
            fgHex = "#E0E0E0",
            imgBrightness = 0.85f
        )
        val paletteJson = ReaderJson.encodeToString<ReaderInboundCommand>(applyPalette)
        assertTrue(paletteJson.contains("\"type\":\"APPLY_PALETTE\""))
        assertTrue(paletteJson.contains("\"bgHex\":\"#121212\""))
        assertTrue(paletteJson.contains("\"imgBrightness\":0.85"))

        val applyTypography = ReaderInboundCommand.ApplyTypography(
            fontSizePx = 20f,
            lineHeight = 1.8f,
            paraSpacingPx = 16f,
            fontFamily = "sans-serif",
            fontWeight = 500,
            letterSpacingPx = 0.5f,
            wordSpacingPx = 1f,
            indentEm = 2f,
            textAlign = ReaderTextAlign.LEFT,
            hyphens = ReaderHyphens.NONE,
            styleClasses = listOf("filter-colors")
        )
        val typoJson = ReaderJson.encodeToString<ReaderInboundCommand>(applyTypography)
        assertTrue(typoJson.contains("\"type\":\"APPLY_TYPOGRAPHY\""))
        assertTrue(typoJson.contains("\"fontSizePx\":20.0"))
        assertTrue(typoJson.contains("\"textAlign\":\"left\""))

        val updateGestures = ReaderInboundCommand.UpdateGestures(
            tapConfig = TapConfig(
                tapSidesToTurn = true,
                swapTapZones = true,
                oneHandedMode = false,
                tapZoneLayout = "edge_only",
                doubleTapAction = "toggle_bookmark"
            )
        )
        val gesturesJson = ReaderJson.encodeToString<ReaderInboundCommand>(updateGestures)
        assertTrue(gesturesJson.contains("\"type\":\"UPDATE_GESTURES\""))
        assertTrue(gesturesJson.contains("\"tapZoneLayout\":\"edge_only\""))
        assertTrue(gesturesJson.contains("\"doubleTapAction\":\"toggle_bookmark\""))

        val initialConfig = InitialReaderConfig(
            chapterIndex = 1,
            initialProgress = 0.25f,
            initialCharOffset = 50,
            bgHex = "#FAF8F5",
            fgHex = "#2B2927",
            fontSizePx = 19f,
            lineHeightMultiplier = 1.65f,
            pageMode = ReaderPageMode.PAGED,
            pageTurnAnimation = ReaderPageTurnAnimation.SLIDE,
            paraSpacingPx = 12f,
            imgBrightness = 1.0f
        )
        val initJson = ReaderJson.encodeToString(initialConfig)
        assertTrue(initJson.contains("\"chapterIndex\":1"))
        assertTrue(initJson.contains("\"fontSizePx\":19.0"))
        assertTrue(initJson.contains("\"pageMode\":\"paged\""))
    }

    @Test
    fun testOutboundEventParsing() {
        val ackEvent = EpubBridgeHandler.parseEvent("NAV_ACK", """{"requestId":1001,"chapterIndex":3}""")
        assertNotNull(ackEvent)
        assertTrue(ackEvent is ReaderOutboundEvent.NavigationAck)
        assertEquals(1001L, (ackEvent as ReaderOutboundEvent.NavigationAck).requestId)
        assertEquals(3, ackEvent.chapterIndex)

        val progEvent = EpubBridgeHandler.parseEvent(
            "PROGRESS_CHANGED",
            """{"chapterIndex":3,"progress":0.42,"blockIndex":15}"""
        )
        assertNotNull(progEvent)
        assertTrue(progEvent is ReaderOutboundEvent.ProgressChanged)
        assertEquals(3, (progEvent as ReaderOutboundEvent.ProgressChanged).chapterIndex)
        assertEquals(0.42f, progEvent.progress, 0.001f)
        assertEquals(15, progEvent.blockIndex)
        assertEquals(1, progEvent.currentPage)
        assertEquals(0, progEvent.totalPages)

        val mergedProgEvent = EpubBridgeHandler.parseEvent(
            "PROGRESS_CHANGED",
            """{"chapterIndex":3,"progress":0.42,"blockIndex":15,"currentPage":2,"totalPages":8}"""
        )
        assertNotNull(mergedProgEvent)
        assertTrue(mergedProgEvent is ReaderOutboundEvent.ProgressChanged)
        val merged = mergedProgEvent as ReaderOutboundEvent.ProgressChanged
        assertEquals(2, merged.currentPage)
        assertEquals(8, merged.totalPages)

        val tapCenterEvent = EpubBridgeHandler.parseEvent("TAP_CENTER", "")
        assertSame(ReaderOutboundEvent.TapCenter, tapCenterEvent)

        val doubleTapEvent = EpubBridgeHandler.parseEvent("DOUBLE_TAP", "")
        assertSame(ReaderOutboundEvent.DoubleTap, doubleTapEvent)
    }

    @Test
    fun testTapConfigDoubleTapActionMapping() {
        val settingsNone = ReadingSettings(doubleTapAction = DoubleTapAction.None)
        assertEquals("none", settingsNone.toTapConfig().doubleTapAction)

        val settingsBookmark = ReadingSettings(doubleTapAction = DoubleTapAction.ToggleBookmark)
        assertEquals("toggle_bookmark", settingsBookmark.toTapConfig().doubleTapAction)

        val settingsAutoTurn = ReadingSettings(doubleTapAction = DoubleTapAction.ToggleAutoTurn)
        assertEquals("toggle_auto_turn", settingsAutoTurn.toTapConfig().doubleTapAction)

        val settingsTheme = ReadingSettings(doubleTapAction = DoubleTapAction.ToggleTheme)
        assertEquals("toggle_theme", settingsTheme.toTapConfig().doubleTapAction)
    }

    @Test
    fun testFontFamilyMapping() {
        assertEquals("sans-serif", EpubSliceMapper.mapFontFamily("noto_sans"))
        assertEquals("serif", EpubSliceMapper.mapFontFamily("noto_serif"))
        assertEquals("STKaiti, 'KaiTi', '楷体', cursive, serif", EpubSliceMapper.mapFontFamily("kaiti"))
        assertEquals("system-ui, -apple-system, sans-serif", EpubSliceMapper.mapFontFamily("system"))
        assertEquals("other", EpubSliceMapper.mapFontFamily("other"))
    }

    @Test
    fun testTextAlignMapping() {
        assertEquals(ReaderTextAlign.LEFT, EpubSliceMapper.mapTextAlign("left"))
        assertEquals(ReaderTextAlign.JUSTIFY, EpubSliceMapper.mapTextAlign("justify"))
        assertEquals(ReaderTextAlign.JUSTIFY, EpubSliceMapper.mapTextAlign("center"))
    }

    @Test
    fun testHyphensMapping() {
        assertEquals(ReaderHyphens.AUTO, EpubSliceMapper.mapHyphens(true))
        assertEquals(ReaderHyphens.NONE, EpubSliceMapper.mapHyphens(false))
    }

    @Test
    fun testStyleClassesMapping() {
        val classes = EpubSliceMapper.mapStyleClasses(
            overrideFont = true,
            overrideLayout = true,
            disabledCssFilters = setOf("Colors", "Margins", "Alignment")
        )
        assertEquals(listOf("override-font", "override-layout", "filter-colors", "filter-margins", "filter-align"), classes)

        val emptyClasses = EpubSliceMapper.mapStyleClasses(
            overrideFont = false,
            overrideLayout = false,
            disabledCssFilters = emptySet()
        )
        assertTrue(emptyClasses.isEmpty())
    }

    @Test
    fun testPageModeMapping() {
        assertEquals(ReaderPageMode.PAGED, EpubSliceMapper.mapPageMode(PageMode.Horizontal))
        assertEquals(ReaderPageMode.VERTICAL, EpubSliceMapper.mapPageMode(PageMode.Vertical))
    }

    @Test
    fun testPageTurnAnimationMapping() {
        assertEquals(ReaderPageTurnAnimation.SLIDE, EpubSliceMapper.mapPageTurnAnimation(PageTurnAnimation.Slide))
        assertEquals(ReaderPageTurnAnimation.COVER, EpubSliceMapper.mapPageTurnAnimation(PageTurnAnimation.Cover))
        assertEquals(ReaderPageTurnAnimation.FADE, EpubSliceMapper.mapPageTurnAnimation(PageTurnAnimation.Fade))
        assertEquals(ReaderPageTurnAnimation.COVER, EpubSliceMapper.mapPageTurnAnimation(PageTurnAnimation.Curl))
        assertEquals(ReaderPageTurnAnimation.NONE, EpubSliceMapper.mapPageTurnAnimation(PageTurnAnimation.None))
    }

    @Test
    fun testImageBrightnessMapping() {
        assertEquals(0.82f, EpubSliceMapper.mapImageBrightness(isDark = true), 0.001f)
        assertEquals(1.0f, EpubSliceMapper.mapImageBrightness(isDark = false), 0.001f)
    }

    @Test
    fun testSliceCommandCreation() {
        val settings = ReadingSettings(
            fontSizeSp = 20f,
            lineHeightMultiplier = 1.6f,
            fontPreset = "noto_serif",
            pageMode = PageMode.Horizontal,
            tapSidesToTurn = true
        )

        val paletteCmd = EpubSliceMapper.createPaletteCommand("#111111", "#EEEEEE", isDark = true)
        assertEquals("#111111", paletteCmd.bgHex)
        assertEquals("#EEEEEE", paletteCmd.fgHex)
        assertEquals(0.82f, paletteCmd.imgBrightness, 0.001f)

        val typographyCmd = EpubSliceMapper.createTypographyCommand(settings)
        assertEquals(20f, typographyCmd.fontSizePx, 0.001f)
        assertEquals(1.6f, typographyCmd.lineHeight, 0.001f)
        assertEquals("serif", typographyCmd.fontFamily)

        val pageModeCmd = EpubSliceMapper.createPageModeCommand(settings, scrollOverlapPx = 48f)
        assertEquals(ReaderPageMode.PAGED, pageModeCmd.mode)
        assertEquals(48f, pageModeCmd.scrollOverlapPx, 0.001f)

        val gesturesCmd = EpubSliceMapper.createGesturesCommand(settings)
        assertTrue(gesturesCmd.tapConfig.tapSidesToTurn)
    }

    @Test
    fun testMapStyleClasses() {
        val emptyClasses = EpubSliceMapper.mapStyleClasses(
            overrideFont = false,
            overrideLayout = false,
            disabledCssFilters = emptySet()
        )
        assertTrue(emptyClasses.isEmpty())

        val overrideClasses = EpubSliceMapper.mapStyleClasses(
            overrideFont = true,
            overrideLayout = true,
            disabledCssFilters = setOf("Colors")
        )
        assertEquals(listOf("override-font", "override-layout", "filter-colors"), overrideClasses)
    }

    @Test
    fun testCreateInitialReaderConfig() {
        val settings = ReadingSettings(
            fontSizeSp = 18f,
            lineHeightMultiplier = 1.5f,
            paragraphSpacingDp = 10f,
            fontPreset = "noto_sans",
            pageMode = PageMode.Horizontal,
            pageTurnAnimation = PageTurnAnimation.Slide,
            tapSidesToTurn = true
        )

        val config = EpubSliceMapper.createInitialReaderConfig(
            chapterIndex = 2,
            initialProgress = 0.35f,
            initialCharOffset = 120,
            settings = settings,
            bgHex = "#FFFFFF",
            fgHex = "#000000",
            isDark = false,
            scrollOverlapPx = 40f,
            totalChapters = 10,
            minChapterIndex = 0,
            chapterUrls = listOf("url1", "url2"),
            requestId = 1002L
        )

        assertEquals(2, config.chapterIndex)
        assertEquals(0.35f, config.initialProgress, 0.001f)
        assertEquals(120, config.initialCharOffset)
        assertEquals("#FFFFFF", config.bgHex)
        assertEquals("#000000", config.fgHex)
        assertEquals(18f, config.fontSizePx, 0.001f)
        assertEquals(1.5f, config.lineHeightMultiplier, 0.001f)
        assertEquals(10f, config.paraSpacingPx, 0.001f)
        assertEquals(ReaderPageMode.PAGED, config.pageMode)
        assertEquals(ReaderPageTurnAnimation.SLIDE, config.pageTurnAnimation)
        assertEquals("sans-serif", config.fontFamily)
        assertEquals(1.0f, config.imgBrightness, 0.001f)
        assertEquals(10, config.totalChapters)
        assertEquals(0, config.minChapterIndex)
        assertEquals(listOf("url1", "url2"), config.chapterUrls)
        assertEquals(1002L, config.requestId)
        assertTrue(config.styleClasses.isEmpty())
        assertNotNull(config.tapConfig)
        assertTrue(config.tapConfig!!.tapSidesToTurn)
    }

    @Test
    fun testComputeLayoutSignatureInvalidation() {
        val base = ReadingSettings()
        val baseSig = base.computeLayoutSignature()

        assertEquals(baseSig, base.copy(tapSidesToTurn = false).computeLayoutSignature())
        assertNotEquals(baseSig, base.copy(fontSizeSp = 22f).computeLayoutSignature())
        assertNotEquals(baseSig, base.copy(scrollOverlapDp = 64f).computeLayoutSignature())
        assertNotEquals(baseSig, base.copy(overrideBookLayout = true).computeLayoutSignature())
        assertNotEquals(baseSig, base.copy(pagePaddingTopDp = 32f).computeLayoutSignature())
        assertNotEquals(baseSig, base.copy(pageMode = PageMode.Vertical).computeLayoutSignature())
    }

    @Test
    fun testSelectionProtocol() {
        val clearCmd = ReaderInboundCommand.ClearSelection
        val clearJson = ReaderJson.encodeToString<ReaderInboundCommand>(clearCmd)
        assertTrue(clearJson.contains("\"type\":\"CLEAR_SELECTION\""))

        val eventJson = """
            {
                "active": true,
                "selectedText": "Hello World",
                "rect": {
                    "left": 10.0,
                    "top": 20.0,
                    "right": 100.0,
                    "bottom": 50.0,
                    "width": 90.0,
                    "height": 30.0
                },
                "anchor": {
                    "blockIndex": 2,
                    "startOffset": 5,
                    "endOffset": 16,
                    "textPrefix": "pre ",
                    "textExact": "Hello World",
                    "textSuffix": " post"
                }
            }
        """.trimIndent()

        val parsed = EpubBridgeHandler.parseEvent("TEXT_SELECTION_CHANGED", eventJson)
        assertTrue(parsed is ReaderOutboundEvent.TextSelectionChanged)
        val sel = parsed as ReaderOutboundEvent.TextSelectionChanged
        assertTrue(sel.active)
        assertEquals("Hello World", sel.selectedText)
        assertNotNull(sel.rect)
        assertEquals(10f, sel.rect?.left ?: 0f, 0.01f)
        assertEquals(2, sel.anchor?.blockIndex)
        assertEquals("Hello World", sel.anchor?.textExact)
    }
}
