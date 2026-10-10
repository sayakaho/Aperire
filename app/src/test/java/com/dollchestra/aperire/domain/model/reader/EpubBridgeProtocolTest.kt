package com.dollchestra.aperire.domain.model.reader

import com.dollchestra.aperire.ui.reader.host.EpubBridgeHandler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
        val navigateTo = ReaderInboundCommand.NavigateTo(
            requestId = 1001L,
            chapterIndex = 3,
            url = "https://book.epub.local/text/ch3.xhtml",
            direction = "jump",
            toEnd = false,
            initialProgress = 0.5f,
            initialCharOffset = 200
        )
        val navJson = ReaderJson.encodeToString<ReaderInboundCommand>(navigateTo)
        assertTrue(navJson.contains("\"requestId\":1001"))
        assertTrue(navJson.contains("\"direction\":\"jump\""))

        val setPageMode = ReaderInboundCommand.SetPageMode(
            mode = "vertical",
            isolated = false,
            animation = "slide",
            scrollOverlapPx = 50f
        )
        val modeJson = ReaderJson.encodeToString<ReaderInboundCommand>(setPageMode)
        assertTrue(modeJson.contains("\"type\":\"SET_PAGE_MODE\""))
        assertTrue(modeJson.contains("\"scrollOverlapPx\":50.0"))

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
            textAlign = "left",
            hyphens = "none",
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
                tapZoneLayout = "edge_only"
            )
        )
        val gesturesJson = ReaderJson.encodeToString<ReaderInboundCommand>(updateGestures)
        assertTrue(gesturesJson.contains("\"type\":\"UPDATE_GESTURES\""))
        assertTrue(gesturesJson.contains("\"tapZoneLayout\":\"edge_only\""))

        val initialConfig = InitialReaderConfig(
            chapterIndex = 1,
            initialProgress = 0.25f,
            initialCharOffset = 50,
            bgHex = "#FAF8F5",
            fgHex = "#2B2927",
            fontSizeSp = 19f,
            lineHeightMultiplier = 1.65f,
            pageMode = "paged",
            isolatedChapters = false,
            pageTurnAnimation = "slide",
            paragraphSpacingDp = 12f,
            imgBrightness = 1.0f
        )
        val initJson = ReaderJson.encodeToString(initialConfig)
        assertTrue(initJson.contains("\"chapterIndex\":1"))
        assertTrue(initJson.contains("\"fontSizeSp\":19.0"))
    }

    @Test
    fun testOutboundEventParsing() {
        // 1. NavigationAck
        val ackEvent = EpubBridgeHandler.parseEvent("NAV_ACK", """{"requestId":1001,"chapterIndex":3}""")
        assertNotNull(ackEvent)
        assertTrue(ackEvent is ReaderOutboundEvent.NavigationAck)
        assertEquals(1001L, (ackEvent as ReaderOutboundEvent.NavigationAck).requestId)
        assertEquals(3, ackEvent.chapterIndex)

        // 2. ProgressChanged (with and without pagination)
        val progEvent = EpubBridgeHandler.parseEvent(
            "PROGRESS_CHANGED",
            """{"chapterIndex":3,"progress":0.42,"blockIndex":15}"""
        )
        assertNotNull(progEvent)
        assertTrue(progEvent is ReaderOutboundEvent.ProgressChanged)
        assertEquals(3, (progEvent as ReaderOutboundEvent.ProgressChanged).chapterIndex)
        assertEquals(0.42f, progEvent.progress, 0.001f)
        assertEquals(15, progEvent.blockIndex)
        assertEquals(0, progEvent.currentPage)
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

        // 3. PageProgressChanged
        val pageEvent = EpubBridgeHandler.parseEvent(
            "PAGE_PROGRESS_CHANGED",
            """{"currentPage":2,"totalPages":8}"""
        )
        assertNotNull(pageEvent)
        assertTrue(pageEvent is ReaderOutboundEvent.PageProgressChanged)
        assertEquals(2, (pageEvent as ReaderOutboundEvent.PageProgressChanged).currentPage)
        assertEquals(8, pageEvent.totalPages)

        // 4. DampedPull & DampedRelease
        val pullEvent = EpubBridgeHandler.parseEvent("DAMPED_PULL", """{"progress":0.75,"direction":"left"}""")
        assertNotNull(pullEvent)
        assertTrue(pullEvent is ReaderOutboundEvent.DampedPull)
        assertEquals(0.75f, (pullEvent as ReaderOutboundEvent.DampedPull).progress, 0.001f)
        assertEquals("left", pullEvent.direction)

        val releaseEvent = EpubBridgeHandler.parseEvent("DAMPED_RELEASE", """{"triggered":true,"direction":"right"}""")
        assertNotNull(releaseEvent)
        assertTrue(releaseEvent is ReaderOutboundEvent.DampedRelease)
        assertTrue((releaseEvent as ReaderOutboundEvent.DampedRelease).triggered)
        assertEquals("right", releaseEvent.direction)

        // 5. Parameterless Events & Haptic & Error
        val tapCenterEvent = EpubBridgeHandler.parseEvent("TAP_CENTER", "")
        assertSame(ReaderOutboundEvent.TapCenter, tapCenterEvent)

        val hapticDefaultEvent = EpubBridgeHandler.parseEvent("HAPTIC", "{}")
        assertEquals(ReaderOutboundEvent.Haptic("boundary"), hapticDefaultEvent)

        val hapticEmptyEvent = EpubBridgeHandler.parseEvent("HAPTIC", "")
        assertEquals(ReaderOutboundEvent.Haptic("boundary"), hapticEmptyEvent)

        val hapticNullEvent = EpubBridgeHandler.parseEvent("HAPTIC", null)
        assertEquals(ReaderOutboundEvent.Haptic("boundary"), hapticNullEvent)

        val hapticTurnEvent = EpubBridgeHandler.parseEvent("HAPTIC", """{"type":"turn"}""")
        assertEquals(ReaderOutboundEvent.Haptic("turn"), hapticTurnEvent)

        val errorEvent = EpubBridgeHandler.parseEvent("ERROR", """{"message":"DOM Exception","stack":"at stage.js:10"}""")
        assertTrue(errorEvent is ReaderOutboundEvent.Error)
        assertEquals("DOM Exception", (errorEvent as ReaderOutboundEvent.Error).message)
        assertEquals("at stage.js:10", errorEvent.stack)

        // 6. Malformed JSON safely falls back to UnknownEvent
        val invalidEvent = EpubBridgeHandler.parseEvent("NAV_ACK", "{invalid_json")
        assertTrue(invalidEvent is ReaderOutboundEvent.UnknownEvent)

        // 7. Unsupported event type returns UnknownEvent for forward compatibility
        val unknownEvent = EpubBridgeHandler.parseEvent("UNKNOWN_TYPE", "{}")
        assertTrue(unknownEvent is ReaderOutboundEvent.UnknownEvent)
        assertEquals("UNKNOWN_TYPE", (unknownEvent as ReaderOutboundEvent.UnknownEvent).rawType)
    }
}
