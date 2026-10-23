package com.dollchestra.aperire.ui.reader

import com.dollchestra.aperire.domain.reader.protocol.ReaderOutboundEvent
import com.dollchestra.aperire.ui.reader.host.EpubBridgeHandler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpubBridgeHandlerTest {

    @Test
    fun testNavigationAckEventDispatch() {
        var receivedEvent: ReaderOutboundEvent? = null
        val handler = EpubBridgeHandler(
            onEvent = { receivedEvent = it },
            dispatchToMain = { it() }
        )

        handler.onNativeEvent(
            type = "NAV_ACK",
            payloadJson = """{"requestId":42,"chapterIndex":3}"""
        )

        assertNotNull(receivedEvent)
        assertTrue(receivedEvent is ReaderOutboundEvent.NavigationAck)
        val ack = receivedEvent as ReaderOutboundEvent.NavigationAck
        assertEquals(42L, ack.requestId)
        assertEquals(3, ack.chapterIndex)
    }

    @Test
    fun testProgressChangedEventDispatch() {
        var receivedEvent: ReaderOutboundEvent? = null
        val handler = EpubBridgeHandler(
            onEvent = { receivedEvent = it },
            dispatchToMain = { it() }
        )

        handler.onNativeEvent(
            type = "PROGRESS_CHANGED",
            payloadJson = """{"epoch":10,"chapterIndex":2,"progress":0.75,"blockIndex":12}"""
        )

        assertNotNull(receivedEvent)
        assertTrue(receivedEvent is ReaderOutboundEvent.ProgressChanged)
        val progress = receivedEvent as ReaderOutboundEvent.ProgressChanged
        assertEquals(10L, progress.epoch)
        assertEquals(2, progress.chapterIndex)
        assertEquals(0.75f, progress.progress, 0.001f)
        assertEquals(12, progress.blockIndex)
    }

    @Test
    fun testDeactivatedHandlerDropsEvents() {
        var receivedEvent: ReaderOutboundEvent? = null
        val handler = EpubBridgeHandler(
            onEvent = { receivedEvent = it },
            dispatchToMain = { it() }
        )
        handler.deactivate()

        handler.onNativeEvent(
            type = "PROGRESS_CHANGED",
            payloadJson = """{"epoch":10,"chapterIndex":2,"progress":0.75,"blockIndex":12}"""
        )
        org.junit.Assert.assertNull(receivedEvent)
    }

    @Test
    fun testDampedPullAndReleaseEvents() {
        val events = mutableListOf<ReaderOutboundEvent>()
        val handler = EpubBridgeHandler(
            onEvent = { events.add(it) },
            dispatchToMain = { it() }
        )

        handler.onNativeEvent(
            type = "DAMPED_PULL",
            payloadJson = """{"progress":0.4,"direction":"left"}"""
        )
        handler.onNativeEvent(
            type = "DAMPED_RELEASE",
            payloadJson = """{"triggered":true,"direction":"left"}"""
        )

        assertEquals(2, events.size)
        val pull = events[0] as ReaderOutboundEvent.DampedPull
        assertEquals(0.4f, pull.progress, 0.001f)
        assertEquals(com.dollchestra.aperire.domain.reader.protocol.PullDirection.LEFT, pull.direction)

        val release = events[1] as ReaderOutboundEvent.DampedRelease
        assertTrue(release.triggered)
        assertEquals(com.dollchestra.aperire.domain.reader.protocol.PullDirection.LEFT, release.direction)
    }

    @Test
    fun testTapCenterEventDispatch() {
        var receivedEvent: ReaderOutboundEvent? = null
        val handler = EpubBridgeHandler(
            onEvent = { receivedEvent = it },
            dispatchToMain = { it() }
        )

        handler.onNativeEvent(type = "TAP_CENTER", payloadJson = null)

        assertNotNull(receivedEvent)
        assertTrue(receivedEvent is ReaderOutboundEvent.TapCenter)
    }

    @Test
    fun testNavigationAckSuccessAndFailureDispatch() {
        var receivedEvent: ReaderOutboundEvent? = null
        val handler = EpubBridgeHandler(
            onEvent = { receivedEvent = it },
            dispatchToMain = { it() }
        )

        handler.onNativeEvent(
            type = "NAV_ACK",
            payloadJson = """{"requestId":10,"chapterIndex":2,"success":false,"error":"Failed to load"}"""
        )
        assertNotNull(receivedEvent)
        assertTrue(receivedEvent is ReaderOutboundEvent.NavigationAck)
        val ackFail = receivedEvent as ReaderOutboundEvent.NavigationAck
        assertEquals(10L, ackFail.requestId)
        assertEquals(2, ackFail.chapterIndex)
        assertEquals(false, ackFail.success)
        assertEquals("Failed to load", ackFail.error)

        handler.onNativeEvent(
            type = "NAV_ACK",
            payloadJson = """{"requestId":11,"chapterIndex":3,"success":true}"""
        )
        val ackSuccess = receivedEvent as ReaderOutboundEvent.NavigationAck
        assertEquals(11L, ackSuccess.requestId)
        assertEquals(3, ackSuccess.chapterIndex)
        assertTrue(ackSuccess.success)
    }

    @Test
    fun testMalformedJsonDoesNotDispatchEvent() {
        var eventDispatched = false
        val handler = EpubBridgeHandler(
            onEvent = { eventDispatched = true },
            dispatchToMain = { it() }
        )

        // 格式错误的 JSON 不应作为 UnknownEvent 被静默派发，而应被网关安全拦截
        handler.onNativeEvent(
            type = "PROGRESS_CHANGED",
            payloadJson = """{"chapterIndex":"not-a-number"}"""
        )
        assertFalse(eventDispatched)
    }

    @Test
    fun testNegativeChapterIndexDoesNotDispatchEvent() {
        var eventDispatched = false
        val handler = EpubBridgeHandler(
            onEvent = { eventDispatched = true },
            dispatchToMain = { it() }
        )

        handler.onNativeEvent(
            type = "PROGRESS_CHANGED",
            payloadJson = """{"chapterIndex": -1, "progress": 0.5}"""
        )
        assertFalse(eventDispatched)
    }

    @Test
    fun testImageLongPressEventDispatch() {
        var receivedEvent: ReaderOutboundEvent? = null
        val handler = EpubBridgeHandler(
            onEvent = { receivedEvent = it },
            dispatchToMain = { it() }
        )

        handler.onNativeEvent(
            type = "IMAGE_LONG_PRESS",
            payloadJson = """{"url":"https://book-123.epub.local/images/pic.png","alt":"Illustration","width":1080,"height":1920}"""
        )

        assertNotNull(receivedEvent)
        assertTrue(receivedEvent is ReaderOutboundEvent.ImageLongPress)
        val img = receivedEvent as ReaderOutboundEvent.ImageLongPress
        assertEquals("https://book-123.epub.local/images/pic.png", img.url)
        assertEquals("Illustration", img.alt)
        assertEquals(1080, img.width)
        assertEquals(1920, img.height)
    }

    @Test
    fun testUnknownEventDispatch() {
        var receivedEvent: ReaderOutboundEvent? = null
        val handler = EpubBridgeHandler(
            onEvent = { receivedEvent = it },
            dispatchToMain = { it() }
        )

        handler.onNativeEvent(
            type = "SOME_FUTURE_EXTENSION",
            payloadJson = """{"foo":"bar"}"""
        )
        assertNotNull(receivedEvent)
        assertTrue(receivedEvent is ReaderOutboundEvent.UnknownEvent)
        assertEquals("SOME_FUTURE_EXTENSION", (receivedEvent as ReaderOutboundEvent.UnknownEvent).rawType)
    }

    @Test
    fun testProgressAndPullConflationOnlyDispatchesLatestFrame() {
        val dispatchedEvents = mutableListOf<ReaderOutboundEvent>()
        val mainTasks = mutableListOf<() -> Unit>()

        val handler = EpubBridgeHandler(
            onEvent = { dispatchedEvents.add(it) },
            dispatchToMain = { task -> mainTasks.add(task) }
        )

        // 模拟 120Hz 极速连续上报 3 帧 PROGRESS_CHANGED
        handler.onNativeEvent(
            type = "PROGRESS_CHANGED",
            payloadJson = """{"epoch":1,"chapterIndex":0,"progress":0.1,"blockIndex":1}"""
        )
        handler.onNativeEvent(
            type = "PROGRESS_CHANGED",
            payloadJson = """{"epoch":1,"chapterIndex":0,"progress":0.2,"blockIndex":2}"""
        )
        handler.onNativeEvent(
            type = "PROGRESS_CHANGED",
            payloadJson = """{"epoch":1,"chapterIndex":0,"progress":0.3,"blockIndex":3}"""
        )

        // 校验：调度队列只排队了 1 次主线程任务
        assertEquals(1, mainTasks.size)

        // 执行主线程调度
        mainTasks.removeAt(0).invoke()

        // 校验：主线程仅反序列化并消费了最新的第 3 帧
        assertEquals(1, dispatchedEvents.size)
        val progress = dispatchedEvents[0] as ReaderOutboundEvent.ProgressChanged
        assertEquals(0.3f, progress.progress, 0.001f)
        assertEquals(3, progress.blockIndex)

        // 同样模拟连续上报 2 帧 DAMPED_PULL
        dispatchedEvents.clear()
        handler.onNativeEvent(
            type = "DAMPED_PULL",
            payloadJson = """{"progress":0.2,"direction":"left"}"""
        )
        handler.onNativeEvent(
            type = "DAMPED_PULL",
            payloadJson = """{"progress":0.5,"direction":"left"}"""
        )

        assertEquals(1, mainTasks.size)
        mainTasks.removeAt(0).invoke()

        assertEquals(1, dispatchedEvents.size)
        val pull = dispatchedEvents[0] as ReaderOutboundEvent.DampedPull
        assertEquals(0.5f, pull.progress, 0.001f)
    }
}
