package com.dollchestra.aperire.ui.reader

import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.EpubSliceMapper
import com.dollchestra.aperire.domain.reader.HapticFeedbackType
import com.dollchestra.aperire.domain.reader.NavigationDirection
import com.dollchestra.aperire.domain.reader.ReaderInboundCommand
import com.dollchestra.aperire.domain.reader.ReaderOutboundEvent
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.ui.reader.canvas.epub.EpubEngineController
import com.dollchestra.aperire.ui.reader.canvas.epub.WebEnginePhase
import com.dollchestra.aperire.ui.reader.canvas.epub.WebViewTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpubEngineControllerTest {

    private class RecordingTransport : WebViewTransport {
        val loadedUrls = mutableListOf<String>()
        val sentCommands = mutableListOf<ReaderInboundCommand>()
        override var isSelectionActive: Boolean = false
        var lastAtFirstPage: Boolean? = null
        var lastAtLastPage: Boolean? = null
        val boundaryUpdates = mutableListOf<Pair<Boolean, Boolean>>()

        override fun loadUrl(url: String) {
            loadedUrls.add(url)
        }

        override fun sendCommand(command: ReaderInboundCommand) {
            sentCommands.add(command)
        }

        override fun updateBoundaryState(isAtFirstPage: Boolean, isAtLastPage: Boolean) {
            lastAtFirstPage = isAtFirstPage
            lastAtLastPage = isAtLastPage
            boundaryUpdates.add(isAtFirstPage to isAtLastPage)
        }
    }

    private data class AckRecord(
        val requestId: Long,
        val chapterIndex: Int,
        val success: Boolean,
        val error: String?
    )

    private fun sampleChapters(): List<Chapter> = listOf(
        Chapter(bookId = 1, index = 0, title = "Cover", resourcePath = "cover.xhtml"),
        Chapter(bookId = 1, index = 1, title = "Chapter 1", resourcePath = "text/ch1.xhtml"),
        Chapter(bookId = 1, index = 2, title = "Chapter 2", resourcePath = "text/ch2.xhtml"),
        Chapter(bookId = 1, index = 3, title = "Chapter 3", resourcePath = "text/ch3.xhtml")
    )

    private fun bootToReady(
        controller: EpubEngineController,
        transport: RecordingTransport,
        chapter: Chapter,
        chapters: List<Chapter>,
        virtualDomain: String = VIRTUAL_DOMAIN,
        seekRequestId: Long = 0L
    ): WebEnginePhase.Ready {
        controller.attachTransport(transport)
        controller.onChapterChanged(
            chapter = chapter,
            chapters = chapters,
            virtualDomain = virtualDomain,
            seekRequestId = seekRequestId,
            initialProgress = 0f,
            initialCharOffset = 0
        )
        val loading = controller.currentPhase as WebEnginePhase.LoadingDocument
        controller.handleOutboundEvent(ReaderOutboundEvent.InitReady)
        controller.onPageFinished(loading.expectedUrl, virtualDomain)
        return controller.currentPhase as WebEnginePhase.Ready
    }

    @Test
    fun testNavigationAckEventRoutingAndReadyUpdate() {
        var ackRequestId = 0L
        var ackChapterIndex = -1
        var ackSuccess = false
        val controller = EpubEngineController(
            onNavigationAck = { reqId, chIdx, success, _ ->
                ackRequestId = reqId
                ackChapterIndex = chIdx
                ackSuccess = success
            }
        )
        val transport = RecordingTransport()
        val chapters = sampleChapters()
        bootToReady(controller, transport, chapters[1], chapters)

        controller.handleOutboundEvent(ReaderOutboundEvent.NavigationAck(requestId = 42L, chapterIndex = 3))

        assertEquals(42L, ackRequestId)
        assertEquals(3, ackChapterIndex)
        assertTrue(ackSuccess)
        val ready = controller.currentPhase as WebEnginePhase.Ready
        assertEquals(3, ready.activeChapterIndex)
    }

    @Test
    fun testNavigationAckFailurePreservesActiveChapterIndex() {
        var ackRequestId = 0L
        var ackChapterIndex = -1
        var ackSuccess = true
        val controller = EpubEngineController(
            onNavigationAck = { reqId, chIdx, success, _ ->
                ackRequestId = reqId
                ackChapterIndex = chIdx
                ackSuccess = success
            }
        )
        val transport = RecordingTransport()
        val chapters = sampleChapters()
        bootToReady(controller, transport, chapters[2], chapters)

        controller.handleOutboundEvent(
            ReaderOutboundEvent.NavigationAck(
                requestId = 43L,
                chapterIndex = 3,
                success = false,
                error = "Chapter entry load failed"
            )
        )

        assertEquals(43L, ackRequestId)
        assertEquals(3, ackChapterIndex)
        assertFalse(ackSuccess)
        val ready = controller.currentPhase as WebEnginePhase.Ready
        assertEquals(2, ready.activeChapterIndex)
    }

    @Test
    fun testProgressChangedEventRoutingAndUpdatesReadyChapterIndex() {
        var progressChapter = -1
        var progressBlock = -1
        var progressVal = 0f
        var curPage = 0
        var totPage = 0
        var progressEpoch = -1L

        val controller = EpubEngineController(
            onProgressUpdate = { chIdx, blkIdx, prog, cur, tot, epoch ->
                progressChapter = chIdx
                progressBlock = blkIdx
                progressVal = prog
                curPage = cur
                totPage = tot
                progressEpoch = epoch
            }
        )
        val transport = RecordingTransport()
        val chapters = sampleChapters()
        bootToReady(controller, transport, chapters[1], chapters)

        controller.handleOutboundEvent(
            ReaderOutboundEvent.ProgressChanged(
                epoch = 88L,
                chapterIndex = 3,
                blockIndex = 10,
                progress = 0.65f,
                currentPage = 4,
                totalPages = 15
            )
        )

        assertEquals(88L, progressEpoch)
        assertEquals(3, progressChapter)
        assertEquals(10, progressBlock)
        assertEquals(0.65f, progressVal, 0.0001f)
        assertEquals(4, curPage)
        assertEquals(15, totPage)
        assertEquals(3, (controller.currentPhase as WebEnginePhase.Ready).activeChapterIndex)
    }

    @Test
    fun testSimpleOutboundEventRouting() {
        var controlsToggled = false
        var doubleTapped = false
        var clickedUrl = ""
        var clickedAlt: String? = null
        var clickedWidth = 0
        var clickedHeight = 0
        var hapticType = ""

        val controller = EpubEngineController(
            onToggleControls = { controlsToggled = true },
            onDoubleTap = { doubleTapped = true },
            onImageLongPress = { url, alt, width, height ->
                clickedUrl = url
                clickedAlt = alt
                clickedWidth = width
                clickedHeight = height
            },
            onHaptic = { hapticType = it }
        )

        controller.handleOutboundEvent(ReaderOutboundEvent.TapCenter)
        controller.handleOutboundEvent(ReaderOutboundEvent.DoubleTap)
        controller.handleOutboundEvent(
            ReaderOutboundEvent.ImageLongPress(
                url = "https://book-test.epub.local/cover.jpg",
                alt = "Alt text",
                width = 600,
                height = 800
            )
        )
        controller.handleOutboundEvent(ReaderOutboundEvent.Haptic(type = HapticFeedbackType.TURN))

        assertTrue(controlsToggled)
        assertTrue(doubleTapped)
        assertEquals("https://book-test.epub.local/cover.jpg", clickedUrl)
        assertEquals("Alt text", clickedAlt)
        assertEquals(600, clickedWidth)
        assertEquals(800, clickedHeight)
        assertEquals("turn", hapticType)
    }

    @Test
    fun testPageFinishedVirtualDomainMatching() {
        val controller = EpubEngineController()
        val transport = RecordingTransport()
        val chapters = sampleChapters()
        controller.attachTransport(transport)
        controller.onChapterChanged(
            chapter = chapters[1],
            chapters = chapters,
            virtualDomain = VIRTUAL_DOMAIN,
            seekRequestId = 0L,
            initialProgress = 0f,
            initialCharOffset = 0
        )
        controller.handleOutboundEvent(ReaderOutboundEvent.InitReady)
        assertFalse(controller.isReady)

        controller.onPageFinished("about:blank", VIRTUAL_DOMAIN)
        assertFalse(controller.isReady)

        controller.onPageFinished("${VIRTUAL_DOMAIN}text/ch1.xhtml", VIRTUAL_DOMAIN)
        assertTrue(controller.isReady)
    }

    @Test
    fun testCoverChapterSeekAcksSuccessImmediately() {
        var ackRequestId = 0L
        var ackChapterIndex = -1
        var ackSuccess = false
        val controller = EpubEngineController(
            onNavigationAck = { reqId, chIdx, success, _ ->
                ackRequestId = reqId
                ackChapterIndex = chIdx
                ackSuccess = success
            }
        )
        val chapters = sampleChapters()

        controller.onChapterChanged(
            chapter = chapters[0],
            chapters = chapters,
            virtualDomain = VIRTUAL_DOMAIN,
            seekRequestId = 999L,
            initialProgress = 0f,
            initialCharOffset = 0
        )

        assertEquals(999L, ackRequestId)
        assertEquals(0, ackChapterIndex)
        assertTrue(ackSuccess)
        assertNull((controller.currentPhase as WebEnginePhase.Detached).pendingDispatch)
    }

    @Test
    fun testDetachedBuffersPendingDispatchAndFlushesOnAttach() {
        val controller = EpubEngineController()
        val chapters = sampleChapters()

        controller.onChapterChanged(
            chapter = chapters[1],
            chapters = chapters,
            virtualDomain = VIRTUAL_DOMAIN,
            seekRequestId = 123L,
            initialProgress = 0.5f,
            initialCharOffset = 42
        )

        val detached = controller.currentPhase as WebEnginePhase.Detached
        assertNotNull(detached.pendingDispatch)
        assertEquals(1, detached.pendingDispatch!!.chapter.index)
        assertEquals(123L, detached.pendingDispatch!!.seekRequestId)

        val transport = RecordingTransport()
        controller.attachTransport(transport)

        assertEquals(listOf("${VIRTUAL_DOMAIN}text/ch1.xhtml"), transport.loadedUrls)
        val loading = controller.currentPhase as WebEnginePhase.LoadingDocument
        assertEquals(1, loading.chapterIndex)
        assertEquals("${VIRTUAL_DOMAIN}text/ch1.xhtml", loading.expectedUrl)
    }

    @Test
    fun testInitReadyBeforePageFinishedFollowedByFastSeekResetsAndFlushesTopologically() {
        val controller = EpubEngineController()
        val transport = RecordingTransport()
        val chapters = sampleChapters()
        val initialSettings = ReadingSettings()
        controller.seedSettingsSnapshot(
            settings = initialSettings,
            bgHex = "#ffffff",
            fgHex = "#000000",
            isDark = false,
            virtualDomain = VIRTUAL_DOMAIN
        )
        controller.attachTransport(transport)

        controller.onChapterChanged(
            chapter = chapters[1],
            chapters = chapters,
            virtualDomain = VIRTUAL_DOMAIN,
            seekRequestId = 1L,
            initialProgress = 0f,
            initialCharOffset = 0
        )
        val gen1 = (controller.currentPhase as WebEnginePhase.LoadingDocument).generation
        assertEquals(listOf("${VIRTUAL_DOMAIN}text/ch1.xhtml"), transport.loadedUrls)

        // InitReady arrives from DOMContentLoaded before onPageFinished: still LoadingDocument.
        controller.handleOutboundEvent(ReaderOutboundEvent.InitReady)
        val stillLoadingGen1 = controller.currentPhase as WebEnginePhase.LoadingDocument
        assertTrue(stillLoadingGen1.isInitReady)
        assertFalse(stillLoadingGen1.isPageFinished)
        assertFalse(controller.isReady)

        // Fast seek while gen1 is not finished must tear down and load ch2, resetting isInitReady.
        controller.performSeek(
            chapter = chapters[2],
            chapters = chapters,
            virtualDomain = VIRTUAL_DOMAIN,
            seekRequestId = 2L,
            initialProgress = 0f,
            initialCharOffset = 0
        )

        val gen2Loading = controller.currentPhase as WebEnginePhase.LoadingDocument
        assertNotEquals(gen1, gen2Loading.generation)
        assertEquals("${VIRTUAL_DOMAIN}text/ch2.xhtml", gen2Loading.expectedUrl)
        assertEquals(2, gen2Loading.chapterIndex)
        assertFalse(gen2Loading.isInitReady)
        assertFalse(gen2Loading.isPageFinished)
        assertEquals(
            listOf("${VIRTUAL_DOMAIN}text/ch1.xhtml", "${VIRTUAL_DOMAIN}text/ch2.xhtml"),
            transport.loadedUrls
        )
        assertTrue("No commands may be sent while loading", transport.sentCommands.isEmpty())

        // Queue turn page, settings update, and same-URL seek while gen2 is still loading.
        controller.turnPage(forward = true)
        controller.performSeek(
            chapter = chapters[2],
            chapters = chapters,
            virtualDomain = VIRTUAL_DOMAIN,
            seekRequestId = 3L,
            initialProgress = 0.6f,
            initialCharOffset = 100
        )
        val updatedSettings = initialSettings.copy(fontSizeSp = initialSettings.fontSizeSp + 2f)
        controller.dispatchSettings(
            settings = updatedSettings,
            bgHex = "#111111",
            fgHex = "#eeeeee",
            isDark = true,
            virtualDomain = VIRTUAL_DOMAIN
        )
        controller.turnPage(forward = true)
        assertTrue("Commands must queue until new generation reaches Ready", transport.sentCommands.isEmpty())

        // InitReady for gen2 alone must not flush yet.
        controller.handleOutboundEvent(ReaderOutboundEvent.InitReady)
        assertFalse(controller.isReady)
        assertTrue(transport.sentCommands.isEmpty())

        // onPageFinished for gen2 completes the handshake and flushes settings -> Navigate -> TurnPage.
        controller.onPageFinished("${VIRTUAL_DOMAIN}text/ch2.xhtml", VIRTUAL_DOMAIN)
        val ready = controller.currentPhase as WebEnginePhase.Ready
        assertEquals(gen2Loading.generation, ready.generation)
        assertEquals(2, ready.activeChapterIndex)

        assertTrue(transport.sentCommands.isNotEmpty())
        val navIndex = transport.sentCommands.indexOfFirst { it is ReaderInboundCommand.Navigate }
        val turnIndex = transport.sentCommands.indexOfFirst { it is ReaderInboundCommand.TurnPage }
        assertTrue(navIndex > 0)
        assertTrue(turnIndex > navIndex)
        assertTrue(
            transport.sentCommands.subList(0, navIndex).all {
                it is ReaderInboundCommand.ApplyPalette ||
                    it is ReaderInboundCommand.ApplyTypography ||
                    it is ReaderInboundCommand.SetPageMode ||
                    it is ReaderInboundCommand.UpdateGestures ||
                    it is ReaderInboundCommand.ApplyCustomCss
            }
        )
        val flushedNav = transport.sentCommands[navIndex] as ReaderInboundCommand.Navigate
        assertEquals(3L, flushedNav.requestId)
        assertEquals(0.6f, flushedNav.initialProgress, 0.0001f)
    }

    @Test
    fun testStaleOnPageFinishedIgnoredAfterNewerLoadUrlBumpedGeneration() {
        val controller = EpubEngineController()
        val transport = RecordingTransport()
        val chapters = sampleChapters()
        controller.attachTransport(transport)

        controller.onChapterChanged(
            chapter = chapters[1],
            chapters = chapters,
            virtualDomain = VIRTUAL_DOMAIN,
            seekRequestId = 10L,
            initialProgress = 0f,
            initialCharOffset = 0
        )
        val gen1 = (controller.currentPhase as WebEnginePhase.LoadingDocument).generation

        controller.performSeek(
            chapter = chapters[2],
            chapters = chapters,
            virtualDomain = VIRTUAL_DOMAIN,
            seekRequestId = 11L,
            initialProgress = 0f,
            initialCharOffset = 0
        )
        val gen2 = (controller.currentPhase as WebEnginePhase.LoadingDocument).generation
        assertTrue(gen2 > gen1)

        // Stale callbacks for urlA must be completely ignored.
        controller.onPageFinished("${VIRTUAL_DOMAIN}text/ch1.xhtml", VIRTUAL_DOMAIN)
        controller.onMainFrameError("${VIRTUAL_DOMAIN}text/ch1.xhtml")
        val afterStale = controller.currentPhase as WebEnginePhase.LoadingDocument
        assertEquals(gen2, afterStale.generation)
        assertFalse(afterStale.isPageFinished)
        assertFalse(controller.isReady)

        // Subsequent seek while urlB is half-loaded must still use loadUrl rather than SPA Navigate.
        controller.performSeek(
            chapter = chapters[3],
            chapters = chapters,
            virtualDomain = VIRTUAL_DOMAIN,
            seekRequestId = 12L,
            initialProgress = 0f,
            initialCharOffset = 0
        )
        assertEquals(
            listOf(
                "${VIRTUAL_DOMAIN}text/ch1.xhtml",
                "${VIRTUAL_DOMAIN}text/ch2.xhtml",
                "${VIRTUAL_DOMAIN}text/ch3.xhtml"
            ),
            transport.loadedUrls
        )
        assertTrue(transport.sentCommands.none { it is ReaderInboundCommand.Navigate })
    }

    @Test
    fun testNavigationAckAloneDoesNotPromoteLoadingDocumentToReady() {
        var ackReceived = false
        val controller = EpubEngineController(
            onNavigationAck = { _, _, success, _ -> ackReceived = success }
        )
        val transport = RecordingTransport()
        val chapters = sampleChapters()
        controller.attachTransport(transport)

        controller.onChapterChanged(
            chapter = chapters[1],
            chapters = chapters,
            virtualDomain = VIRTUAL_DOMAIN,
            seekRequestId = 1001L,
            initialProgress = 0f,
            initialCharOffset = 0
        )

        controller.handleOutboundEvent(
            ReaderOutboundEvent.NavigationAck(requestId = 1001L, chapterIndex = 1, success = true)
        )

        assertTrue(ackReceived)
        assertFalse(controller.isReady)
        assertTrue(controller.currentPhase is WebEnginePhase.LoadingDocument)
    }

    @Test
    fun testMainFrameErrorTransitionsToAwaitingLoadAndNextSeekReloadsCleanly() {
        val acks = mutableListOf<AckRecord>()
        val controller = EpubEngineController(
            onNavigationAck = { reqId, chIdx, success, error ->
                acks.add(AckRecord(reqId, chIdx, success, error))
            }
        )
        val transport = RecordingTransport()
        val chapters = sampleChapters()
        controller.attachTransport(transport)

        controller.onChapterChanged(
            chapter = chapters[1],
            chapters = chapters,
            virtualDomain = VIRTUAL_DOMAIN,
            seekRequestId = 20L,
            initialProgress = 0f,
            initialCharOffset = 0
        )
        // Same-URL seek attaches pendingNavigate while initial load is in flight.
        controller.performSeek(
            chapter = chapters[1],
            chapters = chapters,
            virtualDomain = VIRTUAL_DOMAIN,
            seekRequestId = 22L,
            initialProgress = 0.4f,
            initialCharOffset = 50
        )
        assertEquals(20L, (controller.currentPhase as WebEnginePhase.LoadingDocument).initialSeekRequestId)

        controller.onMainFrameError("${VIRTUAL_DOMAIN}text/ch1.xhtml")

        val awaiting = controller.currentPhase as WebEnginePhase.AwaitingLoad
        assertEquals("${VIRTUAL_DOMAIN}text/ch1.xhtml", awaiting.failureUrl)
        assertFalse(controller.isReady)
        assertEquals(2, acks.size)
        assertEquals(AckRecord(20L, 1, false, acks[0].error), acks[0])
        assertEquals(AckRecord(22L, 1, false, acks[1].error), acks[1])
        assertNotNull(acks[0].error)

        // Chromium often fires onPageFinished for the error page right after onReceivedError.
        controller.onPageFinished("${VIRTUAL_DOMAIN}text/ch1.xhtml", VIRTUAL_DOMAIN)
        controller.handleOutboundEvent(ReaderOutboundEvent.InitReady)
        assertFalse(controller.isReady)
        assertTrue(controller.currentPhase is WebEnginePhase.AwaitingLoad)

        // Next seek performs a clean loadUrl instead of SPA Navigate to a dead DOM.
        controller.performSeek(
            chapter = chapters[1],
            chapters = chapters,
            virtualDomain = VIRTUAL_DOMAIN,
            seekRequestId = 21L,
            initialProgress = 0f,
            initialCharOffset = 0
        )
        assertEquals(
            listOf("${VIRTUAL_DOMAIN}text/ch1.xhtml", "${VIRTUAL_DOMAIN}text/ch1.xhtml"),
            transport.loadedUrls
        )
        assertTrue(transport.sentCommands.none { it is ReaderInboundCommand.Navigate })
    }

    @Test
    fun testRecoverFromFailureOnLoadingDocumentVsReadySpaStall() {
        val controller = EpubEngineController()
        val transport = RecordingTransport()
        val chapters = sampleChapters()
        controller.attachTransport(transport)

        // Case 1: initial document load stalled before Ready -> resync recovery must force clean loadUrl.
        controller.onChapterChanged(
            chapter = chapters[1],
            chapters = chapters,
            virtualDomain = VIRTUAL_DOMAIN,
            seekRequestId = 30L,
            initialProgress = 0f,
            initialCharOffset = 0
        )
        val stalledGen = (controller.currentPhase as WebEnginePhase.LoadingDocument).generation
        controller.recoverFromFailure(fallbackChapterIndex = 1)
        assertTrue(controller.currentPhase is WebEnginePhase.AwaitingLoad)

        // Late events from stalled generation must be ignored.
        controller.handleOutboundEvent(ReaderOutboundEvent.InitReady)
        controller.onPageFinished("${VIRTUAL_DOMAIN}text/ch1.xhtml", VIRTUAL_DOMAIN)
        assertFalse(controller.isReady)

        controller.performSeek(
            chapter = chapters[1],
            chapters = chapters,
            virtualDomain = VIRTUAL_DOMAIN,
            seekRequestId = 31L,
            initialProgress = 0f,
            initialCharOffset = 0
        )
        val reloaded = controller.currentPhase as WebEnginePhase.LoadingDocument
        assertTrue(reloaded.generation > stalledGen)
        assertEquals(2, transport.loadedUrls.size)
        assertTrue(transport.sentCommands.isEmpty())

        // Finish loading chapter 1 into Ready.
        controller.handleOutboundEvent(ReaderOutboundEvent.InitReady)
        controller.onPageFinished("${VIRTUAL_DOMAIN}text/ch1.xhtml", VIRTUAL_DOMAIN)
        assertTrue(controller.isReady)

        // Case 2: Ready SPA stall with forceReload=false stays Ready and issues SPA Navigate.
        controller.recoverFromFailure(fallbackChapterIndex = 2, forceReload = false)
        assertTrue(controller.isReady)
        controller.performSeek(
            chapter = chapters[3],
            chapters = chapters,
            virtualDomain = VIRTUAL_DOMAIN,
            seekRequestId = 32L,
            initialProgress = 0f,
            initialCharOffset = 0
        )
        assertEquals(2, transport.loadedUrls.size)
        val spaNav = transport.sentCommands.last() as ReaderInboundCommand.Navigate
        assertEquals(NavigationDirection.NEXT, spaNav.direction)
        assertEquals(3, spaNav.chapterIndex)

        // Case 3: Ready with forceReload=true drops back to AwaitingLoad and triggers loadUrl on next seek.
        controller.recoverFromFailure(fallbackChapterIndex = 2, forceReload = true)
        assertTrue(controller.currentPhase is WebEnginePhase.AwaitingLoad)
        controller.performSeek(
            chapter = chapters[2],
            chapters = chapters,
            virtualDomain = VIRTUAL_DOMAIN,
            seekRequestId = 33L,
            initialProgress = 0f,
            initialCharOffset = 0
        )
        assertEquals(3, transport.loadedUrls.size)
        assertEquals("${VIRTUAL_DOMAIN}text/ch2.xhtml", transport.loadedUrls.last())
    }

    @Test
    fun testDetachResetsReadyStateAndClearsCommandSnapshots() {
        val controller = EpubEngineController()
        val transport = RecordingTransport()
        val chapters = sampleChapters()
        controller.seedSettingsSnapshot(
            settings = ReadingSettings(),
            bgHex = "#ffffff",
            fgHex = "#000000",
            isDark = false,
            virtualDomain = VIRTUAL_DOMAIN
        )
        bootToReady(controller, transport, chapters[1], chapters)
        assertTrue(controller.isReady)

        controller.detachWebView()
        assertFalse(controller.isReady)
        val detached = controller.currentPhase as WebEnginePhase.Detached
        assertEquals(1, detached.lastKnownChapterIndex)
        assertNull(controller.lastPaletteCommand)
        assertNull(controller.lastTypographyCommand)
        assertNull(controller.lastPageModeCommand)
        assertNull(controller.lastGesturesCommand)
    }

    @Test
    fun testSeededSnapshotComputesIdenticalCommands() {
        val controller = EpubEngineController()
        val settings = ReadingSettings()
        val bgHex = "#ffffff"
        val fgHex = "#000000"
        val isDark = false

        controller.seedSettingsSnapshot(
            settings = settings,
            bgHex = bgHex,
            fgHex = fgHex,
            isDark = isDark
        )

        assertEquals(
            EpubSliceMapper.createPaletteCommand(bgHex, fgHex, isDark),
            controller.lastPaletteCommand
        )
        assertEquals(
            EpubSliceMapper.createTypographyCommand(settings),
            controller.lastTypographyCommand
        )
        assertEquals(
            EpubSliceMapper.createPageModeCommand(settings, settings.scrollOverlapDp.toFloat()),
            controller.lastPageModeCommand
        )
        assertEquals(
            EpubSliceMapper.createGesturesCommand(settings),
            controller.lastGesturesCommand
        )
    }

    @Test
    fun testRecoverFromFailureInDetachedClearsPendingDispatchAndCommands() {
        val controller = EpubEngineController()
        val chapters = sampleChapters()
        controller.dispatchSettings(
            settings = ReadingSettings(),
            bgHex = "#ffffff",
            fgHex = "#000000",
            isDark = false,
            force = true
        )
        controller.onChapterChanged(
            chapter = chapters[1],
            chapters = chapters,
            virtualDomain = VIRTUAL_DOMAIN,
            seekRequestId = 123L,
            initialProgress = 0f,
            initialCharOffset = 0
        )
        val beforeRecover = controller.currentPhase as WebEnginePhase.Detached
        assertTrue(beforeRecover.queuedCommands.isNotEmpty())
        assertNotNull(beforeRecover.pendingDispatch)

        controller.recoverFromFailure(fallbackChapterIndex = 1)
        val afterRecover = controller.currentPhase as WebEnginePhase.Detached
        assertEquals(1, afterRecover.lastKnownChapterIndex)
        assertTrue(afterRecover.queuedCommands.isEmpty())
        assertNull(afterRecover.pendingDispatch)
    }

    @Test
    fun testBoundaryStateDrivenSolelyByControllerAcrossSingleAndMultiPageChapters() {
        val controller = EpubEngineController()
        val transport = RecordingTransport()
        val chapters = sampleChapters()
        val settings = ReadingSettings()
        controller.seedSettingsSnapshot(
            settings = settings,
            bgHex = "#ffffff",
            fgHex = "#000000",
            isDark = false,
            virtualDomain = VIRTUAL_DOMAIN
        )

        bootToReady(controller, transport, chapters[1], chapters)
        assertEquals(listOf(true to false), transport.boundaryUpdates)

        // 单页章节上报后必须同时置位首尾页，允许向右与向左双向切章
        controller.handleOutboundEvent(
            ReaderOutboundEvent.ProgressChanged(
                epoch = 1L,
                chapterIndex = 1,
                blockIndex = 0,
                progress = 0f,
                currentPage = 1,
                totalPages = 1
            )
        )
        assertEquals(true, transport.lastAtFirstPage)
        assertEquals(true, transport.lastAtLastPage)

        // 模拟重组触发的无关设置分发不应覆盖单页章边界状态
        controller.dispatchSettings(
            settings = settings,
            bgHex = "#ffffff",
            fgHex = "#000000",
            isDark = false,
            virtualDomain = VIRTUAL_DOMAIN
        )
        assertEquals(true, transport.lastAtFirstPage)
        assertEquals(true, transport.lastAtLastPage)

        // 从后一章反向切入单页章节（toEnd）：先置尾页，布局上报后再同时置位首尾页
        controller.performSeek(
            chapter = chapters[1],
            chapters = chapters,
            virtualDomain = VIRTUAL_DOMAIN,
            seekRequestId = 20L,
            initialProgress = 1f,
            initialCharOffset = Int.MAX_VALUE
        )
        assertEquals(false, transport.lastAtFirstPage)
        assertEquals(true, transport.lastAtLastPage)

        controller.handleOutboundEvent(
            ReaderOutboundEvent.ProgressChanged(
                epoch = 2L,
                chapterIndex = 1,
                blockIndex = 0,
                progress = 0f,
                currentPage = 1,
                totalPages = 1
            )
        )
        assertEquals(true, transport.lastAtFirstPage)
        assertEquals(true, transport.lastAtLastPage)

        // 切换至多页章节后经历首页 -> 中间页 -> 末页状态迁移
        controller.performSeek(
            chapter = chapters[2],
            chapters = chapters,
            virtualDomain = VIRTUAL_DOMAIN,
            seekRequestId = 21L,
            initialProgress = 0f,
            initialCharOffset = 0
        )
        assertEquals(true, transport.lastAtFirstPage)
        assertEquals(false, transport.lastAtLastPage)

        controller.handleOutboundEvent(
            ReaderOutboundEvent.ProgressChanged(
                epoch = 3L,
                chapterIndex = 2,
                blockIndex = 0,
                progress = 0f,
                currentPage = 1,
                totalPages = 3
            )
        )
        assertEquals(true, transport.lastAtFirstPage)
        assertEquals(false, transport.lastAtLastPage)

        controller.handleOutboundEvent(
            ReaderOutboundEvent.ProgressChanged(
                epoch = 4L,
                chapterIndex = 2,
                blockIndex = 5,
                progress = 0.5f,
                currentPage = 2,
                totalPages = 3
            )
        )
        assertEquals(false, transport.lastAtFirstPage)
        assertEquals(false, transport.lastAtLastPage)

        controller.handleOutboundEvent(
            ReaderOutboundEvent.ProgressChanged(
                epoch = 5L,
                chapterIndex = 2,
                blockIndex = 10,
                progress = 1f,
                currentPage = 3,
                totalPages = 3
            )
        )
        assertEquals(false, transport.lastAtFirstPage)
        assertEquals(true, transport.lastAtLastPage)

        assertEquals(
            listOf(
                true to false,
                true to true,
                false to true,
                true to true,
                true to false,
                true to false,
                false to false,
                false to true
            ),
            transport.boundaryUpdates
        )
    }

    @Test
    fun testPendingNavigateFlushInCompleteLoadingIfReadySyncsBoundaryState() {
        val controller = EpubEngineController()
        val transport = RecordingTransport()
        val chapters = sampleChapters()
        controller.attachTransport(transport)

        controller.onChapterChanged(
            chapter = chapters[1],
            chapters = chapters,
            virtualDomain = VIRTUAL_DOMAIN,
            seekRequestId = 50L,
            initialProgress = 0f,
            initialCharOffset = 0
        )
        assertEquals(true, transport.lastAtFirstPage)
        assertEquals(false, transport.lastAtLastPage)

        // 加载未完成前复用同 URL 发起末页跳转，需刷新边界并挂起 pendingNavigate
        controller.performSeek(
            chapter = chapters[1],
            chapters = chapters,
            virtualDomain = VIRTUAL_DOMAIN,
            seekRequestId = 51L,
            initialProgress = 1f,
            initialCharOffset = Int.MAX_VALUE
        )
        assertEquals(false, transport.lastAtFirstPage)
        assertEquals(true, transport.lastAtLastPage)

        controller.handleOutboundEvent(ReaderOutboundEvent.InitReady)
        controller.onPageFinished("${VIRTUAL_DOMAIN}text/ch1.xhtml", VIRTUAL_DOMAIN)
        assertTrue(controller.isReady)
        assertEquals(false, transport.lastAtFirstPage)
        assertEquals(true, transport.lastAtLastPage)

        controller.handleOutboundEvent(
            ReaderOutboundEvent.ProgressChanged(
                epoch = 10L,
                chapterIndex = 1,
                blockIndex = 0,
                progress = 0f,
                currentPage = 1,
                totalPages = 1
            )
        )
        assertEquals(true, transport.lastAtFirstPage)
        assertEquals(true, transport.lastAtLastPage)
    }

    companion object {
        private const val VIRTUAL_DOMAIN = "https://book-1.epub.local/"
    }
}
