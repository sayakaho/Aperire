package com.dollchestra.aperire.domain.reader

import com.dollchestra.aperire.domain.book.Chapter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderSeekMathTest {

    @Test
    fun testCalculateStandardPages() {
        assertEquals(1 to 1, ReaderSeekMath.calculateStandardPages(0L, 0.5f, 800))
        assertEquals(1 to 1, ReaderSeekMath.calculateStandardPages(-10L, 0.5f, 800))

        // 8000 字，每页 800 字 -> 共 10 页
        assertEquals(1 to 10, ReaderSeekMath.calculateStandardPages(8000L, 0f, 800))
        assertEquals(6 to 10, ReaderSeekMath.calculateStandardPages(8000L, 0.5f, 800))
        assertEquals(10 to 10, ReaderSeekMath.calculateStandardPages(8000L, 1.0f, 800))

        // 非整除向上取整与最小每页字数保护 (100)
        assertEquals(1 to 11, ReaderSeekMath.calculateStandardPages(8001L, 0f, 800))
        assertEquals(1 to 80, ReaderSeekMath.calculateStandardPages(8000L, 0f, 10))

        // NaN / 越界保护
        assertEquals(1 to 10, ReaderSeekMath.calculateStandardPages(8000L, Float.NaN, 800))
        assertEquals(10 to 10, ReaderSeekMath.calculateStandardPages(8000L, 1.5f, 800))
    }

    @Test
    fun testCalculateOffsets() {
        val (emptyOffsets, emptyTotal) = ReaderSeekMath.calculateOffsets(emptyList())
        assertEquals(0, emptyOffsets.size)
        assertEquals(1L, emptyTotal)

        // 纯字节长度回退
        val byteChapters = listOf(
            Chapter(bookId = 1L, index = 0, title = "Ch 1", byteLength = 1000L),
            Chapter(bookId = 1L, index = 1, title = "Ch 2", byteLength = 2000L),
            Chapter(bookId = 1L, index = 2, title = "Ch 3", byteLength = 3000L)
        )
        val (offsets, total) = ReaderSeekMath.calculateOffsets(byteChapters)
        assertArrayEquals(longArrayOf(0L, 1000L, 3000L, 6000L), offsets)
        assertEquals(6000L, total)

        // 具备精确字数时正文采用 charCount，纯封面/插图等有内容无字数章节按全书体量赋予受控等效权重
        val wordChapters = listOf(
            Chapter(bookId = 1L, index = 0, title = "封面", byteLength = 500L, charCount = 0L),
            Chapter(bookId = 1L, index = 1, title = "Ch 1", byteLength = 4000L, charCount = 1200L),
            Chapter(bookId = 1L, index = 2, title = "Ch 2", byteLength = 9000L, charCount = 2800L)
        )
        val (wordOffsets, wordTotal) = ReaderSeekMath.calculateOffsets(wordChapters)
        assertArrayEquals(longArrayOf(0L, 80L, 1280L, 4080L), wordOffsets)
        assertEquals(4080L, wordTotal)

        // 真正零字节且非封面的占位章节权重仍为 0
        val emptySlotChapters = listOf(
            Chapter(bookId = 1L, index = 0, title = "空节点", byteLength = 0L, charCount = 0L),
            Chapter(bookId = 1L, index = 1, title = "Ch 1", byteLength = 4000L, charCount = 1200L)
        )
        val (emptySlotOffsets, emptySlotTotal) = ReaderSeekMath.calculateOffsets(emptySlotChapters)
        assertArrayEquals(longArrayOf(0L, 0L, 1200L), emptySlotOffsets)
        assertEquals(1200L, emptySlotTotal)
    }

    @Test
    fun testCalculateGlobalProgressMultiChapter() {
        val offsets = longArrayOf(0L, 1000L, 3000L, 6000L)
        val totalBytes = 6000L

        assertEquals(0f, ReaderSeekMath.calculateGlobalProgress(0, 0.5f, LongArray(0), totalBytes), 0.001f)
        assertEquals(0f, ReaderSeekMath.calculateGlobalProgress(0, 0.5f, offsets, 0L), 0.001f)
        assertEquals(0.0f, ReaderSeekMath.calculateGlobalProgress(0, 0.0f, offsets, totalBytes), 0.001f)
        assertEquals(500.0f / 6000.0f, ReaderSeekMath.calculateGlobalProgress(0, 0.5f, offsets, totalBytes), 0.001f)
        assertEquals(1000.0f / 6000.0f, ReaderSeekMath.calculateGlobalProgress(1, 0.0f, offsets, totalBytes), 0.001f)
        assertEquals(2000.0f / 6000.0f, ReaderSeekMath.calculateGlobalProgress(1, 0.5f, offsets, totalBytes), 0.001f)
        assertEquals(1.0f, ReaderSeekMath.calculateGlobalProgress(2, 1.0f, offsets, totalBytes), 0.001f)
    }

    @Test
    fun testSeekToGlobalProgress() {
        val offsets = longArrayOf(0L, 1000L, 3000L, 6000L)
        val totalBytes = 6000L

        assertNull(ReaderSeekMath.seekToGlobalProgress(0.5f, totalBytes, LongArray(0), 0))
        assertNull(ReaderSeekMath.seekToGlobalProgress(0.5f, totalBytes, longArrayOf(0L), 1))

        val startTarget = ReaderSeekMath.seekToGlobalProgress(0.0f, totalBytes, offsets, 3)
        assertEquals(SeekTarget(0, 0.0f), startTarget)

        val ch0MidTarget = ReaderSeekMath.seekToGlobalProgress(500f / 6000f, totalBytes, offsets, 3)
        assertNotNull(ch0MidTarget)
        assertEquals(0, ch0MidTarget!!.chapterIndex)
        assertEquals(0.5f, ch0MidTarget.chapterProgress, 0.001f)

        val ch1StartTarget = ReaderSeekMath.seekToGlobalProgress(1000f / 6000f, totalBytes, offsets, 3)
        assertNotNull(ch1StartTarget)
        assertEquals(1, ch1StartTarget!!.chapterIndex)
        assertEquals(0.0f, ch1StartTarget.chapterProgress, 0.001f)

        val ch1MidTarget = ReaderSeekMath.seekToGlobalProgress(2000f / 6000f, totalBytes, offsets, 3)
        assertNotNull(ch1MidTarget)
        assertEquals(1, ch1MidTarget!!.chapterIndex)
        assertEquals(0.5f, ch1MidTarget.chapterProgress, 0.001f)

        val endTarget = ReaderSeekMath.seekToGlobalProgress(1.0f, totalBytes, offsets, 3)
        assertNotNull(endTarget)
        assertEquals(2, endTarget!!.chapterIndex)
        assertEquals(1.0f, endTarget.chapterProgress, 0.001f)

        val defaultTarget = ReaderSeekMath.seekToGlobalProgress(1000f / 6000f, totalBytes, offsets)
        assertEquals(1, defaultTarget!!.chapterIndex)
        assertEquals(0.0f, defaultTarget.chapterProgress, 0.001f)

        val safeTarget = ReaderSeekMath.seekToGlobalProgress(1.0f, totalBytes, offsets, chaptersCount = 100)
        assertEquals(2, safeTarget!!.chapterIndex)
        assertEquals(1.0f, safeTarget.chapterProgress, 0.001f)
    }

    @Test
    fun testProgressSeekRoundTrip() {
        val offsets = longArrayOf(0L, 1200L, 3500L, 7800L, 10000L)
        val totalBytes = 10000L
        val chaptersCount = 4

        val testPercents = listOf(0.0f, 0.1f, 0.25f, 0.5f, 0.78f, 0.95f, 1.0f)
        for (expectedPercent in testPercents) {
            val target = ReaderSeekMath.seekToGlobalProgress(expectedPercent, totalBytes, offsets, chaptersCount)
            assertNotNull(target)
            val calculatedPercent = ReaderSeekMath.calculateGlobalProgress(
                chapterIndex = target!!.chapterIndex,
                chapterProgress = target.chapterProgress,
                chapterByteOffsets = offsets,
                totalBytes = totalBytes
            )
            assertEquals(expectedPercent, calculatedPercent, 0.005f)
        }
    }

    @Test
    fun testBuildSeekRulerAndCalculateBreakpoints() {
        val chapters = listOf(
            Chapter(bookId = 1L, index = 0, title = "Ch 1", byteLength = 1000L),
            Chapter(bookId = 1L, index = 1, title = "Ch 2", byteLength = 2000L),
            Chapter(bookId = 1L, index = 2, title = "Ch 3", byteLength = 3000L)
        )
        val ruler = ReaderSeekMath.buildSeekRuler(chapters)
        assertEquals(6000L, ruler.totalWeight)
        assertEquals(4, ruler.breakpoints.size)
        assertEquals(0.0f, ruler.breakpoints[0], 0.0001f)
        assertEquals(1000f / 6000f, ruler.breakpoints[1], 0.0001f)
        assertEquals(3000f / 6000f, ruler.breakpoints[2], 0.0001f)
        assertEquals(1.0f, ruler.breakpoints[3], 0.0001f)

        val singleRuler = ReaderSeekMath.buildSeekRuler(
            listOf(Chapter(bookId = 1L, index = 0, title = "Ch 1", byteLength = 500L))
        )
        assertEquals(2, singleRuler.breakpoints.size)
        assertEquals(0.0f, singleRuler.breakpoints[0], 0.0001f)
        assertEquals(1.0f, singleRuler.breakpoints[1], 0.0001f)

        assertEquals(0, ReaderSeekMath.calculateBreakpoints(LongArray(0), 6000L).size)
        assertEquals(0, ReaderSeekMath.calculateBreakpoints(ruler.chapterOffsets, 0L).size)
    }

    @Test
    fun testFilterVisibleDividers() {
        assertEquals(0, ReaderSeekMath.filterVisibleDividers(floatArrayOf(0f), 1).size)

        val smallBreakpoints = floatArrayOf(0.0f, 0.3f, 0.7f)
        assertEquals(listOf(0.3f, 0.7f), ReaderSeekMath.filterVisibleDividers(smallBreakpoints, 3))

        val mediumBreakpoints = FloatArray(30) { it * 0.02f }
        val visibleMedium = ReaderSeekMath.filterVisibleDividers(mediumBreakpoints, 30)
        for (i in 0 until visibleMedium.size - 1) {
            assertTrue(visibleMedium[i + 1] - visibleMedium[i] >= 0.0399f)
        }

        val largeBreakpoints = FloatArray(120) { it / 120f }
        assertEquals(0, ReaderSeekMath.filterVisibleDividers(largeBreakpoints, 120).size)
    }

    @Test
    fun testFindChapterIndex() {
        val breakpoints = floatArrayOf(0.0f, 0.2f, 0.5f, 0.8f)
        assertEquals(0, ReaderSeekMath.findChapterIndex(0.1f, breakpoints, 4))
        assertEquals(1, ReaderSeekMath.findChapterIndex(0.2f, breakpoints, 4))
        assertEquals(1, ReaderSeekMath.findChapterIndex(0.35f, breakpoints, 4))
        assertEquals(3, ReaderSeekMath.findChapterIndex(0.9f, breakpoints, 4))
        assertEquals(0, ReaderSeekMath.findChapterIndex(-0.1f, breakpoints, 4))
        assertEquals(3, ReaderSeekMath.findChapterIndex(1.5f, breakpoints, 4))
        assertEquals(0, ReaderSeekMath.findChapterIndex(0.5f, FloatArray(0), 0))
    }

    @Test
    fun testSeekToGlobalProgressLargeFilePrecision() {
        val totalBytes = 30_000_000L
        val chapterSize = 3_000_000L
        val chaptersCount = 10
        val offsets = LongArray(chaptersCount + 1) { it * chapterSize }

        val target = ReaderSeekMath.seekToGlobalProgress(0.354321f, totalBytes, offsets, chaptersCount)
        assertNotNull(target)
        assertEquals(3, target!!.chapterIndex)
        assertEquals(0.54321f, target.chapterProgress, 0.0001f)
    }

    @Test
    fun testSnapProgressDynamicThreshold() {
        assertEquals(0f, ReaderSeekMath.calculateSnapThreshold(0), 0.00001f)
        assertEquals(0f, ReaderSeekMath.calculateSnapThreshold(1), 0.00001f)
        assertEquals(0.015f, ReaderSeekMath.calculateSnapThreshold(10), 0.00001f)
        assertEquals(0.0015f, ReaderSeekMath.calculateSnapThreshold(1000), 0.00001f)
        assertEquals(0.00175f, ReaderSeekMath.calculateSnapThreshold(200), 0.00001f)
    }

    @Test
    fun testCalculateOffsetsWithNegativeLengths() {
        val chapters = listOf(
            Chapter(bookId = 1L, index = 0, title = "Ch 1", byteLength = 1000L),
            Chapter(bookId = 1L, index = 1, title = "Ch 2", byteLength = -500L),
            Chapter(bookId = 1L, index = 2, title = "Ch 3", byteLength = 2000L)
        )
        val (offsets, total) = ReaderSeekMath.calculateOffsets(chapters)
        assertArrayEquals(longArrayOf(0L, 1000L, 1000L, 3000L), offsets)
        assertEquals(3000L, total)
    }

    @Test
    fun testCalculateMagneticDetent() {
        val breakpoints = floatArrayOf(0.0f, 0.25f, 0.50f, 0.75f, 1.0f)
        val chapterCount = 4

        val emptyResult = ReaderSeekMath.calculateMagneticDetent(0.3f, FloatArray(0), 0)
        assertEquals(0.3f, emptyResult.magneticProgress, 0.0001f)
        assertFalse(emptyResult.isDetented)

        val farResult = ReaderSeekMath.calculateMagneticDetent(0.35f, breakpoints, chapterCount)
        assertEquals(0.35f, farResult.magneticProgress, 0.0001f)
        assertFalse(farResult.isDetented)

        val nearResult = ReaderSeekMath.calculateMagneticDetent(0.252f, breakpoints, chapterCount)
        assertTrue(nearResult.isDetented)
        assertEquals(0.25f, nearResult.nearestBreakpoint!!, 0.0001f)
        assertEquals(1, nearResult.nearestChapterIndex)
        assertTrue(nearResult.magneticProgress >= 0.25f && nearResult.magneticProgress < 0.252f)

        val p1 = ReaderSeekMath.calculateMagneticDetent(0.251f, breakpoints, chapterCount).magneticProgress
        val p2 = ReaderSeekMath.calculateMagneticDetent(0.252f, breakpoints, chapterCount).magneticProgress
        val p3 = ReaderSeekMath.calculateMagneticDetent(0.253f, breakpoints, chapterCount).magneticProgress
        assertTrue(p1 < p2 && p2 < p3)
    }

    @Test
    fun testCalculateDewdropMetricsAndThumbAbsorption() {
        val pullOuter = 100f
        val absorbPeak = 40f
        val vanishInner = 16f

        val far = ReaderSeekMath.calculateDewdropMetrics(
            dividerX = 500f,
            thumbX = 300f,
            pullOuterPx = pullOuter,
            absorbPeakPx = absorbPeak,
            vanishInnerPx = vanishInner
        )
        assertEquals(0f, far.pullProgress, 0.001f)
        assertEquals(0f, far.absorbProgress, 0.001f)
        assertEquals(1f, far.visibility, 0.001f)

        val pullingLeft = ReaderSeekMath.calculateDewdropMetrics(
            dividerX = 500f,
            thumbX = 430f,
            pullOuterPx = pullOuter,
            absorbPeakPx = absorbPeak,
            vanishInnerPx = vanishInner
        )
        assertEquals(-1f, pullingLeft.pullDirection, 0.001f)
        assertTrue(pullingLeft.pullProgress in 0.1f..0.9f)
        assertEquals(0f, pullingLeft.absorbProgress, 0.001f)
        assertTrue(pullingLeft.alpha > far.alpha)

        val absorbing = ReaderSeekMath.calculateDewdropMetrics(
            dividerX = 500f,
            thumbX = 528f,
            pullOuterPx = pullOuter,
            absorbPeakPx = absorbPeak,
            vanishInnerPx = vanishInner
        )
        assertEquals(1f, absorbing.pullDirection, 0.001f)
        assertEquals(1f, absorbing.pullProgress, 0.001f)
        assertTrue(absorbing.absorbProgress in 0.1f..0.9f)
        assertTrue(absorbing.visibility in 0.1f..0.9f)

        val vanished = ReaderSeekMath.calculateDewdropMetrics(
            dividerX = 500f,
            thumbX = 505f,
            pullOuterPx = pullOuter,
            absorbPeakPx = absorbPeak,
            vanishInnerPx = vanishInner
        )
        assertEquals(1f, vanished.absorbProgress, 0.001f)
        assertEquals(0f, vanished.visibility, 0.001f)
        assertEquals(0f, vanished.alpha, 0.001f)

        val dividers = listOf(0.25f, 0.50f, 0.75f)
        assertEquals(
            0f,
            ReaderSeekMath.calculateThumbAbsorption(dividers, 0.10f, 1000f, absorbPeak, vanishInner),
            0.001f
        )
        assertEquals(
            1f,
            ReaderSeekMath.calculateThumbAbsorption(dividers, 0.50f, 1000f, absorbPeak, vanishInner),
            0.001f
        )
    }

    @Test
    fun testResolveActiveDividers() {
        val staticList = listOf(0.2f, 0.4f, 0.6f, 0.8f)
        val breakpoints = floatArrayOf(0.0f, 0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f, 1.0f)

        assertEquals(
            staticList,
            ReaderSeekMath.resolveActiveDividers(0.5f, staticList, breakpoints, 10, isDragging = true)
        )
        assertTrue(
            ReaderSeekMath.resolveActiveDividers(0.5f, emptyList(), breakpoints, 10, isDragging = false).isEmpty()
        )
        val draggingResult = ReaderSeekMath.resolveActiveDividers(0.5f, emptyList(), breakpoints, 10, isDragging = true)
        assertTrue(draggingResult.contains(0.5f))
    }

    @Test
    fun testZeroByteEmptyChaptersSeekAndFindIndex() {
        val offsetsLeadingZero = longArrayOf(0L, 0L, 1000L)
        val breakpointsLeadingZero = floatArrayOf(0.0f, 0.0f, 1.0f)
        assertEquals(SeekTarget(1, 0.0f), ReaderSeekMath.seekToGlobalProgress(0.0f, 1000L, offsetsLeadingZero, 2))
        assertEquals(1, ReaderSeekMath.findChapterIndex(0.0f, breakpointsLeadingZero, 2))

        val offsetsMidZero = longArrayOf(0L, 1000L, 1000L, 1000L, 3000L)
        val breakpointsMidZero = floatArrayOf(0.0f, 1000f / 3000f, 1000f / 3000f, 1000f / 3000f, 1.0f)
        val targetMid = ReaderSeekMath.seekToGlobalProgress(1000f / 3000f, 3000L, offsetsMidZero, 4)
        assertEquals(3, targetMid!!.chapterIndex)
        assertEquals(0.0f, targetMid.chapterProgress, 0.001f)
        assertEquals(3, ReaderSeekMath.findChapterIndex(1000f / 3000f, breakpointsMidZero, 4))

        val offsetsTrailingZero = longArrayOf(0L, 1000L, 1000L)
        assertEquals(0, ReaderSeekMath.seekToGlobalProgress(1.0f, 1000L, offsetsTrailingZero, 2)!!.chapterIndex)
    }

    @Test
    fun testCoverAndIllustrationChaptersAreSeekableAndReachable() {
        val chapters = listOf(
            Chapter(bookId = 5L, index = 0, title = "封面", byteLength = 662L, resourcePath = "OEBPS/Text/Cover.xhtml", charCount = 0L),
            Chapter(bookId = 5L, index = 1, title = "彩插", byteLength = 1852L, resourcePath = "OEBPS/Text/illust.xhtml", charCount = 0L),
            Chapter(bookId = 5L, index = 2, title = "前言", byteLength = 3701L, charCount = 356L),
            Chapter(bookId = 5L, index = 3, title = "第五章", byteLength = 175139L, charCount = 35269L),
            Chapter(bookId = 5L, index = 4, title = "第六章", byteLength = 200171L, charCount = 41437L),
            Chapter(bookId = 5L, index = 5, title = "附录插画", byteLength = 951L, resourcePath = "OEBPS/Text/appendix.xhtml", charCount = 0L),
            Chapter(bookId = 5L, index = 6, title = "特典", byteLength = 16769L, charCount = 3810L)
        )
        val ruler = ReaderSeekMath.buildSeekRuler(chapters)

        // 封面、彩插、附录插画均具备严格正跨度
        assertTrue(ruler.breakpoints[1] > ruler.breakpoints[0])
        assertTrue(ruler.breakpoints[2] > ruler.breakpoints[1])
        assertTrue(ruler.breakpoints[6] > ruler.breakpoints[5])

        // 拖到 0% 精确命中封面（index = 0）
        assertEquals(0, ReaderSeekMath.findChapterIndex(0.0f, ruler.breakpoints, chapters.size))
        assertEquals(
            SeekTarget(chapterIndex = 0, chapterProgress = 0.0f),
            ReaderSeekMath.seekToGlobalProgress(0.0f, ruler.totalWeight, ruler.chapterOffsets, chapters.size)
        )

        // 拖到彩插（index = 1）与附录插画（index = 5）的起点与中点均可精确命中
        for (targetIdx in listOf(1, 5)) {
            val startBp = ruler.breakpoints[targetIdx]
            val midBp = (ruler.breakpoints[targetIdx] + ruler.breakpoints[targetIdx + 1]) / 2f

            assertEquals(targetIdx, ReaderSeekMath.findChapterIndex(startBp, ruler.breakpoints, chapters.size))
            assertEquals(targetIdx, ReaderSeekMath.findChapterIndex(midBp, ruler.breakpoints, chapters.size))

            val startTarget = ReaderSeekMath.seekToGlobalProgress(startBp, ruler.totalWeight, ruler.chapterOffsets, chapters.size)
            assertEquals(targetIdx, startTarget!!.chapterIndex)
            assertEquals(0.0f, startTarget.chapterProgress, 0.01f)

            val midTarget = ReaderSeekMath.seekToGlobalProgress(midBp, ruler.totalWeight, ruler.chapterOffsets, chapters.size)
            assertEquals(targetIdx, midTarget!!.chapterIndex)
            assertEquals(0.5f, midTarget.chapterProgress, 0.05f)
        }
    }

    @Test
    fun testUltraNarrowLeadingChapterNotSkippedAtZero() {
        val offsets = longArrayOf(0L, 1L, 500_000L)
        val total = 500_000L
        val breakpoints = ReaderSeekMath.calculateBreakpoints(offsets, total)

        assertEquals(0, ReaderSeekMath.findChapterIndex(0.0f, breakpoints, 2))
        val target = ReaderSeekMath.seekToGlobalProgress(0.0f, total, offsets, 2)
        assertEquals(SeekTarget(chapterIndex = 0, chapterProgress = 0.0f), target)
    }

    @Test
    fun testDenseBookThresholdAndLocalWindowScrubMapping() {
        assertFalse(ReaderSeekMath.isDenseChapterBook(59))
        assertTrue(ReaderSeekMath.isDenseChapterBook(60))

        val denseBreakpoints = FloatArray(61) { it / 60f }
        assertTrue(ReaderSeekMath.filterVisibleDividers(denseBreakpoints, 60).isEmpty())

        val initial = ReaderSeekMath.initLocalWindowScrub(
            anchorThumbFraction = 0.25f,
            anchorChapterIndex = 120,
            chapterCount = 500
        )
        assertEquals(120, initial.focusedChapterIndex)
        assertEquals(120f, initial.chapterPos, 0.0001f)
        assertEquals(0.25f, initial.thumbFraction, 0.0001f)

        // 右移 1/12 轨道宽 = 精准前进 1 话
        val stepFraction = 1f / ReaderSeekMath.LOCAL_WINDOW_CHAPTERS
        val movedRight = ReaderSeekMath.updateLocalWindowThumb(initial, 0.25f + stepFraction, 500)
        assertEquals(121, movedRight.focusedChapterIndex)
        assertEquals(121f, movedRight.chapterPos, 0.001f)

        // 左移 2/12 轨道宽 = 精准后退 2 话
        val movedLeft = ReaderSeekMath.updateLocalWindowThumb(initial, 0.25f - stepFraction * 2f, 500)
        assertEquals(118, movedLeft.focusedChapterIndex)
        assertEquals(118f, movedLeft.chapterPos, 0.001f)

        // 触底第 0 话后立即向右回拉无死区
        val nearStart = ReaderSeekMath.initLocalWindowScrub(0.5f, 1, 500)
        val clampedAtZero = ReaderSeekMath.updateLocalWindowThumb(nearStart, 0.0f, 500)
        assertEquals(0, clampedAtZero.focusedChapterIndex)
        val pullBackRight = ReaderSeekMath.updateLocalWindowThumb(clampedAtZero, stepFraction, 500)
        assertEquals(1, pullBackRight.focusedChapterIndex)
    }

    @Test
    fun testLocalWindowEdgePushAndDividers() {
        val mid = ReaderSeekMath.initLocalWindowScrub(0.5f, 100, 500)
        assertEquals(0, ReaderSeekMath.computeEdgePushDirection(mid.thumbFraction, mid.chapterPos, 500))

        val atRightEdge = ReaderSeekMath.updateLocalWindowThumb(mid, 0.98f, 500)
        assertEquals(1, ReaderSeekMath.computeEdgePushDirection(atRightEdge.thumbFraction, atRightEdge.chapterPos, 500))

        val slowSpeed = ReaderSeekMath.computeEdgePushSpeed(0.98f, holdDurationSeconds = 0.0f, chapterCount = 500)
        val fastSpeed = ReaderSeekMath.computeEdgePushSpeed(0.98f, holdDurationSeconds = 2.0f, chapterCount = 500)
        assertTrue(slowSpeed > 0f)
        assertTrue(fastSpeed > slowSpeed * 3f)

        val (advanced, speed) = ReaderSeekMath.advanceLocalWindowEdgePush(
            current = atRightEdge,
            deltaSeconds = 0.1f,
            holdDurationSeconds = 2.0f,
            chapterCount = 500
        )
        assertTrue(speed >= ReaderSeekMath.FAST_SCRUB_SPEED_THRESHOLD)
        assertTrue(advanced.chapterPos > atRightEdge.chapterPos)
        assertEquals(atRightEdge.thumbFraction, advanced.thumbFraction, 0.0001f)

        // 到达末章后右推自动止停
        val atEnd = ReaderSeekMath.initLocalWindowScrub(0.98f, 499, 500)
        assertEquals(0, ReaderSeekMath.computeEdgePushDirection(atEnd.thumbFraction, atEnd.chapterPos, 500))

        val dividers = ReaderSeekMath.buildLocalWindowDividers(advanced.windowStartChapter, 500)
        assertTrue(dividers.isNotEmpty())
        assertTrue(dividers.all { it > 0.02f && it < 0.98f })
    }
}
