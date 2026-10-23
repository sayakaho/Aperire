package com.dollchestra.aperire.ui.reader

import com.dollchestra.aperire.domain.model.book.Chapter
import com.dollchestra.aperire.domain.model.settings.ReadingSettings
import com.dollchestra.aperire.domain.reader.protocol.HapticFeedbackType
import com.dollchestra.aperire.domain.reader.protocol.PullDirection
import com.dollchestra.aperire.domain.reader.protocol.ReaderOutboundEvent
import com.dollchestra.aperire.ui.reader.canvas.epub.EpubEngineController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EpubEngineControllerTest {

    @Test
    fun testNavigationAckEventRouting() {
        var ackRequestId = 0L
        var ackChapterIndex = -1
        val controller = EpubEngineController(
            onNavigationAck = { reqId, chIdx ->
                ackRequestId = reqId
                ackChapterIndex = chIdx
            }
        )

        controller.handleOutboundEvent(ReaderOutboundEvent.NavigationAck(requestId = 42L, chapterIndex = 5))

        assertEquals(42L, ackRequestId)
        assertEquals(5, ackChapterIndex)
        assertEquals(5, controller.lastLoadedChapterIndex)
    }

    @Test
    fun testNavigationAckFailureDoesNotUpdateLastLoadedChapterIndex() {
        var ackRequestId = 0L
        var ackChapterIndex = -1
        val controller = EpubEngineController(
            onNavigationAck = { reqId, chIdx ->
                ackRequestId = reqId
                ackChapterIndex = chIdx
            }
        )

        // 模拟已停留在第 2 章
        controller.lastLoadedChapterIndex = 2

        // 收到针对第 5 章的失败 ACK
        controller.handleOutboundEvent(
            ReaderOutboundEvent.NavigationAck(
                requestId = 43L,
                chapterIndex = 5,
                success = false,
                error = "Chapter entry load failed"
            )
        )

        // 锁依然必须被通知解开，防止死锁
        assertEquals(43L, ackRequestId)
        assertEquals(5, ackChapterIndex)
        // 但 lastLoadedChapterIndex 绝不能被置为 5，必须保持 2
        assertEquals(2, controller.lastLoadedChapterIndex)
    }

    @Test
    fun testProgressChangedEventRouting() {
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
    }

    @Test
    fun testDampedPullAndTriggeredReleaseRouting() {
        var pullProgress = 0f
        var pullDirection = ""
        var releaseTriggered = false
        var releaseDirection = ""
        var prevCalled = false
        var nextCalled = false

        val controller = EpubEngineController(
            onDampedPullProgress = { prog, dir ->
                pullProgress = prog
                pullDirection = dir
            },
            onDampedPullRelease = { trig, dir ->
                releaseTriggered = trig
                releaseDirection = dir
            },
            onPrevChapter = { prevCalled = true },
            onNextChapter = { nextCalled = true }
        )

        controller.handleOutboundEvent(ReaderOutboundEvent.DampedPull(progress = 0.8f, direction = PullDirection.LEFT))
        assertEquals(0.8f, pullProgress, 0.0001f)
        assertEquals("left", pullDirection)

        // left 方向为 next，触发切章时应调起 onNextChapter
        controller.handleOutboundEvent(ReaderOutboundEvent.DampedRelease(triggered = true, direction = PullDirection.LEFT))
        assertTrue(releaseTriggered)
        assertEquals("left", releaseDirection)
        assertTrue(nextCalled)
        assertFalse(prevCalled)
    }

    @Test
    fun testTapCenterEventRouting() {
        var controlsToggled = false
        val controller = EpubEngineController(
            onToggleControls = { controlsToggled = true }
        )

        controller.handleOutboundEvent(ReaderOutboundEvent.TapCenter)
        assertTrue(controlsToggled)
    }

    @Test
    fun testImageLongPressEventRouting() {
        var clickedUrl = ""
        var clickedAlt: String? = null
        var clickedWidth = 0
        var clickedHeight = 0

        val controller = EpubEngineController(
            onImageLongPress = { url, alt, width, height ->
                clickedUrl = url
                clickedAlt = alt
                clickedWidth = width
                clickedHeight = height
            }
        )

        controller.handleOutboundEvent(
            ReaderOutboundEvent.ImageLongPress(
                url = "https://book-test.epub.local/cover.jpg",
                alt = "Alt text",
                width = 600,
                height = 800
            )
        )

        assertEquals("https://book-test.epub.local/cover.jpg", clickedUrl)
        assertEquals("Alt text", clickedAlt)
        assertEquals(600, clickedWidth)
        assertEquals(800, clickedHeight)
    }

    @Test
    fun testHapticEventRouting() {
        var hapticType = ""
        val controller = EpubEngineController(
            onHaptic = { hapticType = it }
        )

        controller.handleOutboundEvent(ReaderOutboundEvent.Haptic(type = HapticFeedbackType.TURN))
        assertEquals("turn", hapticType)
    }

    @Test
    fun testPageFinishedVirtualDomainMatching() {
        val controller = EpubEngineController()
        val virtualDomain = "https://book-uuid-123.epub.local/"

        assertFalse(controller.isInitialPageLoaded)

        // 非虚拟域请求不激活就绪标志
        controller.onPageFinished("about:blank", virtualDomain)
        assertFalse(controller.isInitialPageLoaded)

        // 虚拟域请求激活就绪标志
        controller.onPageFinished("https://book-uuid-123.epub.local/text/ch1.xhtml", virtualDomain)
        assertTrue(controller.isInitialPageLoaded)
    }

    @Test
    fun testChapterChangedBelowMinIndexAcksImmediately() {
        var ackRequestId = 0L
        var ackChapterIndex = -1
        val controller = EpubEngineController(
            onNavigationAck = { reqId, chIdx ->
                ackRequestId = reqId
                ackChapterIndex = chIdx
            }
        )

        val chapters = listOf(
            Chapter(id = 1, bookId = 1, index = 0, title = "Cover", resourcePath = "cover.xhtml"),
            Chapter(id = 2, bookId = 1, index = 1, title = "Chapter 1", resourcePath = "ch1.xhtml")
        )

        // 尝试跳转到低于最小正文章节索引的章节（例如 cover 页面有原生 cover 承接）
        controller.onChapterChanged(
            chapter = chapters[0],
            chapters = chapters,
            virtualDomain = "https://book-1.epub.local/",
            seekRequestId = 999L,
            initialProgress = 0f,
            initialCharOffset = 0
        )

        // 应该立刻确认 ACK，防止 ViewModel 寻址锁死
        assertEquals(999L, ackRequestId)
        assertEquals(0, ackChapterIndex)
    }

    @Test
    fun testWebViewNotAttachedQueuesPendingDispatch() {
        val controller = EpubEngineController()
        val chapters = listOf(
            Chapter(id = 1, bookId = 1, index = 0, title = "Chapter 1", resourcePath = "ch1.xhtml")
        )

        // webView 初始为 null
        controller.onChapterChanged(
            chapter = chapters[0],
            chapters = chapters,
            virtualDomain = "https://book-1.epub.local/",
            seekRequestId = 123L,
            initialProgress = 0.5f,
            initialCharOffset = 42
        )

        // 验证命令被妥善暂存入 pendingDispatch，而没有静默丢失
        val pending = controller.pendingDispatch
        org.junit.Assert.assertNotNull(pending)
        assertEquals(0, pending!!.chapter.index)
        assertEquals("https://book-1.epub.local/", pending.virtualDomain)
        assertEquals(123L, pending.seekRequestId)
        assertEquals(0.5f, pending.initialProgress, 0.0001f)
        assertEquals(42, pending.initialCharOffset)
    }

    @Test
    fun testProgressChangedUpdatesLastLoadedChapterIndex() {
        val controller = EpubEngineController()
        org.junit.Assert.assertNull(controller.lastLoadedChapterIndex)

        controller.handleOutboundEvent(
            ReaderOutboundEvent.ProgressChanged(
                chapterIndex = 4,
                blockIndex = 2,
                progress = 0.8f
            )
        )

        // 验证阅读滚动时上报的 ProgressChanged 会更新 lastLoadedChapterIndex
        assertEquals(4, controller.lastLoadedChapterIndex)
    }

    @Test
    fun testOnPageFinishedUpdatesLoadedState() {
        val controller = EpubEngineController()
        assertFalse(controller.isInitialPageLoaded)

        controller.onPageFinished("https://book-1.epub.local/text/ch1.xhtml", "https://book-1.epub.local/")
        assertTrue(controller.isInitialPageLoaded)

        // detachWebView 重置就绪状态
        controller.detachWebView()
        assertFalse(controller.isInitialPageLoaded)
    }

    @Test
    fun testNavAckSuccessSetsInitialPageLoaded() {
        val controller = EpubEngineController()
        assertFalse(controller.isInitialPageLoaded)

        // Web 端首屏初始化完成后回传成功的 NAV_ACK
        controller.handleOutboundEvent(
            ReaderOutboundEvent.NavigationAck(requestId = 1001L, chapterIndex = 1, success = true)
        )

        // 验证：成功 ACK 立即将 isInitialPageLoaded 置为 true，消除 onPageFinished 延迟导致的闪白
        assertTrue(controller.isInitialPageLoaded)
        assertEquals(1, controller.lastLoadedChapterIndex)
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
            com.dollchestra.aperire.domain.reader.service.EpubSliceMapper.createPaletteCommand(bgHex, fgHex, isDark),
            controller.lastPaletteCommand
        )
        assertEquals(
            com.dollchestra.aperire.domain.reader.service.EpubSliceMapper.createTypographyCommand(settings),
            controller.lastTypographyCommand
        )
        assertEquals(
            com.dollchestra.aperire.domain.reader.service.EpubSliceMapper.createPageModeCommand(settings, settings.scrollOverlapDp.toFloat()),
            controller.lastPageModeCommand
        )
        assertEquals(
            com.dollchestra.aperire.domain.reader.service.EpubSliceMapper.createGesturesCommand(settings),
            controller.lastGesturesCommand
        )
    }

    @Test
    fun testNavigationFailureRollsBackToLastConfirmedChapter() {
        val controller = EpubEngineController()
        // 初始成功加载第 1 章
        controller.handleOutboundEvent(
            ReaderOutboundEvent.NavigationAck(requestId = 100L, chapterIndex = 1, success = true)
        )
        assertEquals(1, controller.lastConfirmedChapterIndex)
        assertEquals(1, controller.lastLoadedChapterIndex)

        // 尝试切到第 2 章失败
        controller.handleOutboundEvent(
            ReaderOutboundEvent.NavigationAck(
                requestId = 101L,
                chapterIndex = 2,
                success = false,
                error = "Network timeout"
            )
        )

        // 校验：lastLoadedChapterIndex 必须自愈回滚至上次已确认章节 1，杜绝假成功与悬空死锁
        assertEquals(1, controller.lastLoadedChapterIndex)
    }

    @Test
    fun testRecoverFromFailureResetsPendingCommands() {
        val controller = EpubEngineController()
        controller.recoverFromFailure(fallbackChapterIndex = 0)
        assertEquals(0, controller.lastLoadedChapterIndex)
        assertTrue(controller.pendingInboundCommands.isEmpty())
    }
}
