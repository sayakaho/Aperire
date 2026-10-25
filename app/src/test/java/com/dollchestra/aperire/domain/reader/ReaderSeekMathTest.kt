package com.dollchestra.aperire.domain.reader

import com.dollchestra.aperire.domain.book.Chapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ReaderSeekMathTest {

    @Test
    fun testCalculateChapterProgressEdgeCases() {
        // 总页数异常或为 0
        assertEquals(0f, ReaderSeekMath.calculateChapterProgress(currentPage = 1, totalPages = 0), 0.001f)
        assertEquals(0f, ReaderSeekMath.calculateChapterProgress(currentPage = 1, totalPages = -1), 0.001f)

        // 单页章节消除进度漂移，第 1 页起点为 0.0f
        assertEquals(0.0f, ReaderSeekMath.calculateChapterProgress(currentPage = 1, totalPages = 1), 0.001f)

        // 常规多页
        assertEquals(0.0f, ReaderSeekMath.calculateChapterProgress(currentPage = 1, totalPages = 10), 0.001f)
        assertEquals(0.5f, ReaderSeekMath.calculateChapterProgress(currentPage = 5, totalPages = 9), 0.001f)
        assertEquals(1.0f, ReaderSeekMath.calculateChapterProgress(currentPage = 10, totalPages = 10), 0.001f)

        // 越界保护
        assertEquals(0.0f, ReaderSeekMath.calculateChapterProgress(currentPage = -5, totalPages = 10), 0.001f)
        assertEquals(1.0f, ReaderSeekMath.calculateChapterProgress(currentPage = 25, totalPages = 10), 0.001f)
    }

    @Test
    fun testCalculateOffsets() {
        // 空章节保护
        val (emptyOffsets, emptyTotal) = ReaderSeekMath.calculateOffsets(emptyList())
        assertEquals(0, emptyOffsets.size)
        assertEquals(1L, emptyTotal)

        // 3 个章节测试
        val chapters = listOf(
            Chapter(bookId = 1L, index = 0, title = "Ch 1", byteLength = 1000L),
            Chapter(bookId = 1L, index = 1, title = "Ch 2", byteLength = 2000L),
            Chapter(bookId = 1L, index = 2, title = "Ch 3", byteLength = 3000L)
        )
        val (offsets, total) = ReaderSeekMath.calculateOffsets(chapters)
        assertEquals(4, offsets.size)
        assertEquals(0L, offsets[0])
        assertEquals(1000L, offsets[1])
        assertEquals(3000L, offsets[2])
        assertEquals(6000L, offsets[3])
        assertEquals(6000L, total)
    }

    @Test
    fun testCalculateGlobalProgressMultiChapter() {
        // 3 章节：Chapter 0 (1000B), Chapter 1 (2000B), Chapter 2 (3000B)，总计 6000B
        val offsets = longArrayOf(0L, 1000L, 3000L, 6000L)
        val totalBytes = 6000L

        // 空状态保护
        assertEquals(0f, ReaderSeekMath.calculateGlobalProgress(0, 0.5f, LongArray(0), totalBytes), 0.001f)
        assertEquals(0f, ReaderSeekMath.calculateGlobalProgress(0, 0.5f, offsets, 0L), 0.001f)

        // 第一章起始
        assertEquals(0.0f, ReaderSeekMath.calculateGlobalProgress(0, 0.0f, offsets, totalBytes), 0.001f)
        // 第一章中点 (500B / 6000B)
        assertEquals(500.0f / 6000.0f, ReaderSeekMath.calculateGlobalProgress(0, 0.5f, offsets, totalBytes), 0.001f)
        // 第二章起始 (1000B / 6000B)
        assertEquals(1000.0f / 6000.0f, ReaderSeekMath.calculateGlobalProgress(1, 0.0f, offsets, totalBytes), 0.001f)
        // 第二章中点 (1000 + 1000 = 2000B / 6000B = 1/3)
        assertEquals(2000.0f / 6000.0f, ReaderSeekMath.calculateGlobalProgress(1, 0.5f, offsets, totalBytes), 0.001f)
        // 第三章末尾 (6000B / 6000B = 1.0)
        assertEquals(1.0f, ReaderSeekMath.calculateGlobalProgress(2, 1.0f, offsets, totalBytes), 0.001f)
    }

    @Test
    fun testSeekToGlobalProgress() {
        val offsets = longArrayOf(0L, 1000L, 3000L, 6000L)
        val totalBytes = 6000L

        // 异常章节列表
        assertNull(ReaderSeekMath.seekToGlobalProgress(0.5f, totalBytes, LongArray(0), 0))
        assertNull(ReaderSeekMath.seekToGlobalProgress(0.5f, totalBytes, longArrayOf(0L), 1))

        // 跳转到起始 (0.0f)
        val startTarget = ReaderSeekMath.seekToGlobalProgress(0.0f, totalBytes, offsets, 3)
        assertNotNull(startTarget)
        assertEquals(0, startTarget!!.chapterIndex)
        assertEquals(0.0f, startTarget.chapterProgress, 0.001f)

        // 跳转到第一章中点 (500B / 6000B)
        val ch0MidTarget = ReaderSeekMath.seekToGlobalProgress(500f / 6000f, totalBytes, offsets, 3)
        assertNotNull(ch0MidTarget)
        assertEquals(0, ch0MidTarget!!.chapterIndex)
        assertEquals(0.5f, ch0MidTarget.chapterProgress, 0.001f)

        // 跳转到第二章起始 (1000B / 6000B)
        val ch1StartTarget = ReaderSeekMath.seekToGlobalProgress(1000f / 6000f, totalBytes, offsets, 3)
        assertNotNull(ch1StartTarget)
        assertEquals(1, ch1StartTarget!!.chapterIndex)
        assertEquals(0.0f, ch1StartTarget.chapterProgress, 0.001f)

        // 跳转到第二章中点 (2000B / 6000B)
        val ch1MidTarget = ReaderSeekMath.seekToGlobalProgress(2000f / 6000f, totalBytes, offsets, 3)
        assertNotNull(ch1MidTarget)
        assertEquals(1, ch1MidTarget!!.chapterIndex)
        assertEquals(0.5f, ch1MidTarget.chapterProgress, 0.001f)

        // 跳转到末尾 (1.0f)
        val endTarget = ReaderSeekMath.seekToGlobalProgress(1.0f, totalBytes, offsets, 3)
        assertNotNull(endTarget)
        assertEquals(2, endTarget!!.chapterIndex)
        assertEquals(1.0f, endTarget.chapterProgress, 0.001f)

        // 默认参数 chaptersCount 省略调用
        val defaultTarget = ReaderSeekMath.seekToGlobalProgress(1000f / 6000f, totalBytes, offsets)
        assertNotNull(defaultTarget)
        assertEquals(1, defaultTarget!!.chapterIndex)
        assertEquals(0.0f, defaultTarget.chapterProgress, 0.001f)

        // 越界安全：即便传入偏大的 chaptersCount，safeIndex 也能保证不发生越界
        val safeTarget = ReaderSeekMath.seekToGlobalProgress(1.0f, totalBytes, offsets, chaptersCount = 100)
        assertNotNull(safeTarget)
        assertEquals(2, safeTarget!!.chapterIndex)
        assertEquals(1.0f, safeTarget.chapterProgress, 0.001f)
    }

    @Test
    fun testProgressSeekRoundTrip() {
        val offsets = longArrayOf(0L, 1200L, 3500L, 7800L, 10000L)
        val totalBytes = 10000L
        val chaptersCount = 4

        // 验证进度转换与寻址往返一致性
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
    fun testCalculateBreakpoints() {
        val chapters = listOf(
            com.dollchestra.aperire.domain.book.Chapter(
                bookId = 1L, index = 0, title = "Ch 1", byteLength = 1000L
            ),
            com.dollchestra.aperire.domain.book.Chapter(
                bookId = 1L, index = 1, title = "Ch 2", byteLength = 2000L
            ),
            com.dollchestra.aperire.domain.book.Chapter(
                bookId = 1L, index = 2, title = "Ch 3", byteLength = 3000L
            )
        )
        val breakpoints = ReaderSeekMath.calculateBreakpoints(chapters, 6000L)
        val (offsets, _) = ReaderSeekMath.calculateOffsets(chapters)
        val breakpointsFromOffsets = ReaderSeekMath.calculateBreakpoints(offsets, 6000L)
        assertEquals(4, breakpoints.size)
        assertEquals(0.0f, breakpoints[0], 0.0001f)
        assertEquals(1000f / 6000f, breakpoints[1], 0.0001f)
        assertEquals(3000f / 6000f, breakpoints[2], 0.0001f)
        assertEquals(1.0f, breakpoints[3], 0.0001f)
        org.junit.Assert.assertArrayEquals(breakpoints, breakpointsFromOffsets, 0.0001f)

        // 验证单章节场景末尾包含 1.0f
        val singleChapter = listOf(
            com.dollchestra.aperire.domain.book.Chapter(
                bookId = 1L, index = 0, title = "Ch 1", byteLength = 500L
            )
        )
        val singleBreakpoints = ReaderSeekMath.calculateBreakpoints(singleChapter, 500L)
        assertEquals(2, singleBreakpoints.size)
        assertEquals(0.0f, singleBreakpoints[0], 0.0001f)
        assertEquals(1.0f, singleBreakpoints[1], 0.0001f)

        // 空状态保护
        assertEquals(0, ReaderSeekMath.calculateBreakpoints(emptyList(), 6000L).size)
        assertEquals(0, ReaderSeekMath.calculateBreakpoints(chapters, 0L).size)
    }

    @Test
    fun testFilterVisibleDividers() {
        // 0 或 1 章 -> 空列表
        assertEquals(0, ReaderSeekMath.filterVisibleDividers(floatArrayOf(0f), 1).size)

        // < 20 章 (例如 3 个断点: 0.0f, 0.3f, 0.7f) -> 过滤掉 0.0f (<= 0.005)，保留 0.3f 和 0.7f
        val smallBreakpoints = floatArrayOf(0.0f, 0.3f, 0.7f)
        val visibleSmall = ReaderSeekMath.filterVisibleDividers(smallBreakpoints, 3)
        assertEquals(listOf(0.3f, 0.7f), visibleSmall)

        // 20~100 章 -> 阈值抽稀 (间隔至少 4%)
        // 构造 30 个密集断点，步长 2%
        val mediumBreakpoints = FloatArray(30) { it * 0.02f } // 0.0, 0.02, 0.04, 0.06...
        val visibleMedium = ReaderSeekMath.filterVisibleDividers(mediumBreakpoints, 30)
        // 验证相邻项间隔均 >= 0.04
        for (i in 0 until visibleMedium.size - 1) {
            val delta = visibleMedium[i + 1] - visibleMedium[i]
            org.junit.Assert.assertTrue("Delta $delta should be >= 0.04", delta >= 0.0399f)
        }

        // > 100 章 -> 返回空列表
        val largeBreakpoints = FloatArray(120) { it / 120f }
        assertEquals(0, ReaderSeekMath.filterVisibleDividers(largeBreakpoints, 120).size)
    }

    @Test
    fun testFindChapterIndex() {
        val breakpoints = floatArrayOf(0.0f, 0.2f, 0.5f, 0.8f)
        // 0.1f 处于第 0 章 [0.0, 0.2)
        assertEquals(0, ReaderSeekMath.findChapterIndex(0.1f, breakpoints, 4))
        // 0.2f 刚好命中第 1 章
        assertEquals(1, ReaderSeekMath.findChapterIndex(0.2f, breakpoints, 4))
        // 0.35f 处于第 1 章 [0.2, 0.5)
        assertEquals(1, ReaderSeekMath.findChapterIndex(0.35f, breakpoints, 4))
        // 0.9f 处于第 3 章 [0.8, 1.0]
        assertEquals(3, ReaderSeekMath.findChapterIndex(0.9f, breakpoints, 4))

        // 越界边界安全
        assertEquals(0, ReaderSeekMath.findChapterIndex(-0.1f, breakpoints, 4))
        assertEquals(3, ReaderSeekMath.findChapterIndex(1.5f, breakpoints, 4))
        assertEquals(0, ReaderSeekMath.findChapterIndex(0.5f, FloatArray(0), 0))
    }

    @Test
    fun testSeekToGlobalProgressLargeFilePrecision() {
        // 模拟超过 16.7MB (2^24 字节) 的大书：30MB
        val totalBytes = 30_000_000L
        val chapterSize = 3_000_000L
        val chaptersCount = 10
        val offsets = LongArray(chaptersCount + 1) { it * chapterSize }

        // 测试精细进度百分比：0.354321f
        val percent = 0.354321f
        val target = ReaderSeekMath.seekToGlobalProgress(percent, totalBytes, offsets, chaptersCount)
        assertNotNull(target)
        // 目标字节数: (0.354321.toDouble() * 30_000_000).toLong() = 10629630L
        // 属于第 3 章 (9_000_000L .. 12_000_000L)，章内偏移 1629630L，相对进度 1629630 / 3000000 = 0.54321f
        assertEquals(3, target!!.chapterIndex)
        assertEquals(0.54321f, target.chapterProgress, 0.0001f)
    }

    @Test
    fun testSnapProgressDynamicThreshold() {
        // 边界条件：章节数 <= 1 返回 0f
        assertEquals(0f, ReaderSeekMath.calculateSnapThreshold(0), 0.00001f)
        assertEquals(0f, ReaderSeekMath.calculateSnapThreshold(1), 0.00001f)

        // 上限保护：章节数较少 (如 10 章) 截断为 0.008f (0.35 / 10 = 0.035 -> 0.008)
        assertEquals(0.008f, ReaderSeekMath.calculateSnapThreshold(10), 0.00001f)

        // 下限保护：超大章节数 (如 1000 章) 截断为 0.0015f (0.35 / 1000 = 0.00035 -> 0.0015)
        assertEquals(0.0015f, ReaderSeekMath.calculateSnapThreshold(1000), 0.00001f)

        // 测试 200 章的小说：单章跨度为 0.005f (0.5%)
        val chapterCount = 200
        val breakpoints = FloatArray(chapterCount) { it / chapterCount.toFloat() }

        // calculateSnapThreshold(200) 应为 0.35 / 200 = 0.00175f
        val threshold = ReaderSeekMath.calculateSnapThreshold(chapterCount)
        assertEquals(0.00175f, threshold, 0.00001f)
    }

    @Test
    fun testCalculateOffsetsWithNegativeLengths() {
        val chapters = listOf(
            Chapter(bookId = 1L, index = 0, title = "Ch 1", byteLength = 1000L),
            Chapter(bookId = 1L, index = 1, title = "Ch 2", byteLength = -500L),
            Chapter(bookId = 1L, index = 2, title = "Ch 3", byteLength = 2000L)
        )
        val (offsets, total) = ReaderSeekMath.calculateOffsets(chapters)
        assertEquals(4, offsets.size)
        assertEquals(0L, offsets[0])
        assertEquals(1000L, offsets[1])
        assertEquals(1000L, offsets[2])
        assertEquals(3000L, offsets[3])
        assertEquals(3000L, total)
    }

    @Test
    fun testBuildCumulativeOffsetsAndFindIndex() {
        val lengths = listOf(100, 200, 300)
        val offsets = ReaderSeekMath.buildCumulativeOffsets(lengths)
        assertEquals(4, offsets.size)
        assertEquals(0, offsets[0])
        assertEquals(100, offsets[1])
        assertEquals(300, offsets[2])
        assertEquals(600, offsets[3])

        // 边界与精确命中
        assertEquals(0, ReaderSeekMath.findIndexByOffset(offsets, 0))
        assertEquals(0, ReaderSeekMath.findIndexByOffset(offsets, 50))
        assertEquals(1, ReaderSeekMath.findIndexByOffset(offsets, 100))
        assertEquals(1, ReaderSeekMath.findIndexByOffset(offsets, 250))
        assertEquals(2, ReaderSeekMath.findIndexByOffset(offsets, 300))
        assertEquals(2, ReaderSeekMath.findIndexByOffset(offsets, 550))
        assertEquals(2, ReaderSeekMath.findIndexByOffset(offsets, 600))
        assertEquals(2, ReaderSeekMath.findIndexByOffset(offsets, Int.MAX_VALUE))
    }

    @Test
    fun testResolveTargetIndex() {
        val itemCount = 10
        val dummyFinder = { offset: Int -> offset / 100 }

        // 1. MAX_VALUE 定位末尾
        assertEquals(9, ReaderSeekMath.resolveTargetIndex(itemCount, Int.MAX_VALUE, 0f, dummyFinder))

        // 2. 相对进度换算
        assertEquals(5, ReaderSeekMath.resolveTargetIndex(itemCount, 0, 0.5f, dummyFinder))
        assertEquals(9, ReaderSeekMath.resolveTargetIndex(itemCount, 0, 1.0f, dummyFinder))

        // 3. 字符偏移命中
        assertEquals(3, ReaderSeekMath.resolveTargetIndex(itemCount, 300, 0f, dummyFinder))

        // 4. 默认首项
        assertEquals(0, ReaderSeekMath.resolveTargetIndex(itemCount, 0, 0f, dummyFinder))
    }

    @Test
    fun testCalculateMagneticDetent() {
        val breakpoints = floatArrayOf(0.0f, 0.25f, 0.50f, 0.75f, 1.0f)
        val chapterCount = 4

        // 1. 空断点或章节数异常
        val emptyResult = ReaderSeekMath.calculateMagneticDetent(0.3f, FloatArray(0), 0)
        assertEquals(0.3f, emptyResult.magneticProgress, 0.0001f)
        org.junit.Assert.assertFalse(emptyResult.isDetented)

        // 2. 距离断点较远 (0.35f 处于 0.25f 与 0.50f 中间，远超阈值)
        val farResult = ReaderSeekMath.calculateMagneticDetent(0.35f, breakpoints, chapterCount)
        assertEquals(0.35f, farResult.magneticProgress, 0.0001f)
        org.junit.Assert.assertFalse(farResult.isDetented)
        assertEquals(0f, farResult.detentIntensity, 0.0001f)

        // 3. 临近断点 0.25f (触摸点为 0.252f) -> 捕获进入磁吸
        val nearResult = ReaderSeekMath.calculateMagneticDetent(0.252f, breakpoints, chapterCount)
        org.junit.Assert.assertTrue(nearResult.isDetented)
        assertEquals(0.25f, nearResult.nearestBreakpoint!!, 0.0001f)
        assertEquals(1, nearResult.nearestChapterIndex)
        org.junit.Assert.assertTrue(nearResult.detentIntensity > 0f)
        // 柔和向心引力：磁吸后的进度应介于 0.25f 与 0.252f 之间
        org.junit.Assert.assertTrue(nearResult.magneticProgress >= 0.25f)
        org.junit.Assert.assertTrue(nearResult.magneticProgress < 0.252f)

        // 4. 单调性验证 (导数严格大于 0，绝不产生物理死锁卡滞)
        val p1 = ReaderSeekMath.calculateMagneticDetent(0.251f, breakpoints, chapterCount).magneticProgress
        val p2 = ReaderSeekMath.calculateMagneticDetent(0.252f, breakpoints, chapterCount).magneticProgress
        val p3 = ReaderSeekMath.calculateMagneticDetent(0.253f, breakpoints, chapterCount).magneticProgress
        org.junit.Assert.assertTrue(p1 < p2)
        org.junit.Assert.assertTrue(p2 < p3)
    }

    @Test
    fun testCalculateDividerMetrics() {
        val dividerPercent = 0.50f

        // 1. 远离手柄 (距离 0.20f > 0.045f 半径)
        val farMetrics = ReaderSeekMath.calculateDividerMetrics(dividerPercent, thumbPercent = 0.30f)
        assertEquals(1.0f, farMetrics.heightMultiplier, 0.001f)
        assertEquals(1.0f, farMetrics.widthMultiplier, 0.001f)
        assertEquals(0.45f, farMetrics.alphaMultiplier, 0.001f)
        org.junit.Assert.assertFalse(farMetrics.isFocused)

        // 2. 正好处于手柄正下方 (距离为 0f)
        val exactMetrics = ReaderSeekMath.calculateDividerMetrics(dividerPercent, thumbPercent = 0.50f)
        assertEquals(2.80f, exactMetrics.heightMultiplier, 0.001f)
        assertEquals(2.00f, exactMetrics.widthMultiplier, 0.001f)
        assertEquals(1.00f, exactMetrics.alphaMultiplier, 0.001f)
        org.junit.Assert.assertTrue(exactMetrics.isFocused)

        // 3. 临近过渡区 (距离 0.02f)
        val nearMetrics = ReaderSeekMath.calculateDividerMetrics(dividerPercent, thumbPercent = 0.52f)
        org.junit.Assert.assertTrue(nearMetrics.heightMultiplier > 1.0f)
        org.junit.Assert.assertTrue(nearMetrics.heightMultiplier < 2.80f)
        org.junit.Assert.assertTrue(nearMetrics.widthMultiplier > 1.0f)
        org.junit.Assert.assertTrue(nearMetrics.alphaMultiplier > 0.45f)

        // 4. 基于章节区间 1/3 长度模型测试
        // 章节 0: [0.0, 0.30] (跨度 0.30, 1/3 为 0.10); 章节 1: [0.30, 0.70] (跨度 0.40, 1/3 为 0.1333)
        val breakpoints = floatArrayOf(0.0f, 0.30f, 0.70f, 1.0f)
        val nodeAt30 = 0.30f

        // 4.1 手柄在 0.15f (处于左侧章节，距离 0.15f > 0.10f，属于中间 1/3 平静区) -> 不变形
        val calmMetrics = ReaderSeekMath.calculateDividerMetrics(nodeAt30, thumbPercent = 0.15f, breakpoints = breakpoints)
        assertEquals(1.0f, calmMetrics.heightMultiplier, 0.001f)
        org.junit.Assert.assertFalse(calmMetrics.isFocused)

        // 4.2 手柄滑入 0.25f (处于左侧章节最后 1/3 区间，距离 0.05f < 0.10f) -> 开始平滑形变增大
        val enteringMetrics = ReaderSeekMath.calculateDividerMetrics(nodeAt30, thumbPercent = 0.25f, breakpoints = breakpoints)
        org.junit.Assert.assertTrue(enteringMetrics.heightMultiplier > 1.0f)
        org.junit.Assert.assertTrue(enteringMetrics.widthMultiplier > 1.0f)

        // 4.3 手柄正对节点 0.30f -> 达到峰值形变
        val peakMetrics = ReaderSeekMath.calculateDividerMetrics(nodeAt30, thumbPercent = 0.30f, breakpoints = breakpoints)
        assertEquals(2.80f, peakMetrics.heightMultiplier, 0.001f)
        assertEquals(2.00f, peakMetrics.widthMultiplier, 0.001f)
        org.junit.Assert.assertTrue(peakMetrics.isFocused)

        // 4.4 验证预计算 SeekDivider 的 O(1) 计算结果完全一致
        val precomputed = ReaderSeekMath.buildSeekDividers(listOf(nodeAt30), breakpoints).single()
        assertEquals(
            enteringMetrics,
            ReaderSeekMath.calculateDividerMetrics(precomputed, thumbPercent = 0.25f)
        )
        assertEquals(
            peakMetrics,
            ReaderSeekMath.calculateDividerMetrics(precomputed, thumbPercent = 0.30f)
        )
    }

    @Test
    fun testResolveActiveDividers() {
        val staticList = listOf(0.2f, 0.4f, 0.6f, 0.8f)
        val breakpoints = floatArrayOf(0.0f, 0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f, 1.0f)

        // 1. 若静态列表非空，优先直接返回静态列表
        val fromStatic = ReaderSeekMath.resolveActiveDividers(
            currentProgress = 0.5f,
            staticDividers = staticList,
            breakpoints = breakpoints,
            chapterCount = 10,
            isDragging = true
        )
        assertEquals(staticList, fromStatic)

        // 2. 静态列表为空且非拖动状态，返回空列表
        val idleResult = ReaderSeekMath.resolveActiveDividers(
            currentProgress = 0.5f,
            staticDividers = emptyList(),
            breakpoints = breakpoints,
            chapterCount = 10,
            isDragging = false
        )
        org.junit.Assert.assertTrue(idleResult.isEmpty())

        // 3. 静态列表为空且拖动中，动态提取手柄临近的局部切片
        val draggingResult = ReaderSeekMath.resolveActiveDividers(
            currentProgress = 0.5f,
            staticDividers = emptyList(),
            breakpoints = breakpoints,
            chapterCount = 10,
            isDragging = true
        )
        org.junit.Assert.assertTrue(draggingResult.isNotEmpty())
        org.junit.Assert.assertTrue(draggingResult.contains(0.5f))
    }

    @Test
    fun testBuildPhysicalPageTableAndFastLookup() {
        val chapters = listOf(
            Chapter(bookId = 1L, index = 0, title = "封面", byteLength = 500L, charCount = 0L),
            Chapter(bookId = 1L, index = 1, title = "第一章", byteLength = 4000L, charCount = 4000L),
            Chapter(bookId = 1L, index = 2, title = "第二章", byteLength = 8000L, charCount = 8000L),
            Chapter(bookId = 1L, index = 3, title = "尾声", byteLength = 100L, charCount = 80L)
        )

        // 1. 冷启动（尚无任何章节排版样本）: 依靠 19sp / 1.65 先验密度 (约 400 字/页)
        // 封面 1 页, 第一章 4000/400 = 10 页, 第二章 8000/400 = 20 页, 尾声 (<150字) 1 页 -> 总计 1 + 10 + 20 + 1 = 32 页
        val coldTable = ReaderSeekMath.buildPhysicalPageTable(
            chapters = chapters,
            chapterPageSamples = emptyMap(),
            fontSizeSp = 19f,
            lineHeightMultiplier = 1.65f
        )
        val (pageCold, totalCold) = ReaderSeekMath.calculatePhysicalPagesFast(
            table = coldTable,
            currentChapterIndex = 0,
            currentPageInChapter = 1,
            totalPagesInChapter = 0,
            chapterProgress = 0f
        )
        assertEquals(32, totalCold)
        assertEquals(1, pageCold)

        // 2. 第一章排版完成：实际排版为 8 页 (有效样本: 4000 字 / 8 页 = 500 字/页)
        // 封面 1 页 (真实/固定), 第一章 8 页 (真实), 第二章 8000/500 = 16 页 (预估), 尾声 1 页 -> 总计 1 + 8 + 16 + 1 = 26 页
        val samples = mapOf(1 to 8)
        val tableCh1 = ReaderSeekMath.buildPhysicalPageTable(
            chapters = chapters,
            chapterPageSamples = samples,
            fontSizeSp = 19f,
            lineHeightMultiplier = 1.65f
        )
        val (pageCh1, totalCh1) = ReaderSeekMath.calculatePhysicalPagesFast(
            table = tableCh1,
            currentChapterIndex = 1,
            currentPageInChapter = 3,
            totalPagesInChapter = 8,
            chapterProgress = 0.25f
        )
        assertEquals(26, totalCh1)
        assertEquals(4, pageCh1)
        assertEquals(26, tableCh1.totalPhysicalPages)
        assertEquals(1, tableCh1.pagesBeforeChapter(1))
        assertEquals(8, tableCh1.chapterEstimatedPages(1))

        // 3. 字号调大到 28sp (字号放大，密度自适应降低，总页数增加)
        val largeFontTable = ReaderSeekMath.buildPhysicalPageTable(
            chapters = chapters,
            chapterPageSamples = emptyMap(),
            fontSizeSp = 28f,
            lineHeightMultiplier = 1.65f
        )
        org.junit.Assert.assertTrue("Large font should yield more total pages", largeFontTable.totalPhysicalPages > totalCold)

        // 4. 空章节保护
        val emptyTable = ReaderSeekMath.buildPhysicalPageTable(
            chapters = emptyList(),
            chapterPageSamples = emptyMap(),
            fontSizeSp = 19f,
            lineHeightMultiplier = 1.65f
        )
        val (emptyP, emptyTot) = ReaderSeekMath.calculatePhysicalPagesFast(
            table = emptyTable,
            currentChapterIndex = 0,
            currentPageInChapter = 1,
            totalPagesInChapter = 0,
            chapterProgress = 0f
        )
        assertEquals(1, emptyP)
        assertEquals(1, emptyTot)
    }

    @Test
    fun testCalculateVerticalScrollProgressReachesFullCompletion() {
        // 1. 处于章首 (!canScrollBackward) -> 进度严格为 0.0f
        val (startProg, startItem) = ReaderSeekMath.calculateVerticalScrollProgress(
            firstVisibleIndex = 0,
            firstVisibleScrollOffsetPx = 0,
            firstVisibleItemSizePx = 200,
            lastVisibleContentIndex = 5,
            totalContentItems = 20,
            canScrollBackward = false,
            canScrollForward = true
        )
        assertEquals(0f, startProg, 0.0001f)
        assertEquals(1, startItem)

        // 2. 触达章底 (!canScrollForward)，哪怕 firstVisibleIndex 停留在 14 (一屏显示 6 段) -> 进度严格收敛为 1.0f
        val (endProg, endItem) = ReaderSeekMath.calculateVerticalScrollProgress(
            firstVisibleIndex = 14,
            firstVisibleScrollOffsetPx = 80,
            firstVisibleItemSizePx = 200,
            lastVisibleContentIndex = 19,
            totalContentItems = 20,
            canScrollBackward = true,
            canScrollForward = false
        )
        assertEquals(1.0f, endProg, 0.0001f)
        assertEquals(20, endItem)

        // 3. 中间态线性插值：total = 20, visibleSpan = 5 -> maxScrollableFirstIndex = 14
        // 当 firstVisibleIndex = 7, offset = 0 -> 7 / 14 = 0.5f
        val (midProg, _) = ReaderSeekMath.calculateVerticalScrollProgress(
            firstVisibleIndex = 7,
            firstVisibleScrollOffsetPx = 0,
            firstVisibleItemSizePx = 200,
            lastVisibleContentIndex = 12,
            totalContentItems = 20,
            canScrollBackward = true,
            canScrollForward = true
        )
        assertEquals(0.5f, midProg, 0.001f)
    }

    @Test
    fun testCalculateOffsetsMixedCharAndByteWeightsNeverCollapse() {
        // 混合态：第 0 章已统计 charCount = 1000 (byteLength = 2000)，第 1 章尚未统计 charCount = 0 但 byteLength = 4000
        val chapters = listOf(
            Chapter(bookId = 1L, index = 0, title = "Ch 1", byteLength = 2000L, charCount = 1000L),
            Chapter(bookId = 1L, index = 1, title = "Ch 2", byteLength = 4000L, charCount = 0L)
        )
        val (offsets, total) = ReaderSeekMath.calculateOffsets(chapters)
        // Ch 2 按样本比例 (1000/2000 = 0.5) 折算为 2000 权重，绝不坍缩为 0
        assertEquals(0L, offsets[0])
        assertEquals(1000L, offsets[1])
        assertEquals(3000L, offsets[2])
        assertEquals(3000L, total)
    }

    @Test
    fun testZeroByteEmptyChaptersSeekAndFindIndex() {
        // 场景 1: 首章为 0 字节空章（例如纯封面卷名），第二章为有效正文 (1000B)
        // offsets: [0, 0, 1000]
        val offsetsLeadingZero = longArrayOf(0L, 0L, 1000L)
        val breakpointsLeadingZero = floatArrayOf(0.0f, 0.0f, 1.0f)

        // 寻址 0% 进度时应自动跳过第 0 章空章，命中第 1 章有效正文开头
        val targetAtZero = ReaderSeekMath.seekToGlobalProgress(0.0f, 1000L, offsetsLeadingZero, 2)
        assertNotNull(targetAtZero)
        assertEquals(1, targetAtZero!!.chapterIndex)
        assertEquals(0.0f, targetAtZero.chapterProgress, 0.001f)

        // findChapterIndex 在 0.0f 也应跳过空章命中第 1 章
        assertEquals(1, ReaderSeekMath.findChapterIndex(0.0f, breakpointsLeadingZero, 2))

        // 场景 2: 中间夹杂 0 字节空章：Ch0 (1000B), Ch1 (0B), Ch2 (0B), Ch3 (2000B)
        // offsets: [0, 1000, 1000, 1000, 3000]
        val offsetsMidZero = longArrayOf(0L, 1000L, 1000L, 1000L, 3000L)
        val breakpointsMidZero = floatArrayOf(0.0f, 1000f / 3000f, 1000f / 3000f, 1000f / 3000f, 1.0f)

        // 跳转到断点交界处 (1000B / 3000B = 0.33333f)，跳过空章命中 Ch3 正文开头
        val targetMid = ReaderSeekMath.seekToGlobalProgress(1000f / 3000f, 3000L, offsetsMidZero, 4)
        assertNotNull(targetMid)
        assertEquals(3, targetMid!!.chapterIndex)
        assertEquals(0.0f, targetMid.chapterProgress, 0.001f)

        // findChapterIndex 在 1000/3000 处也命中 Ch3
        assertEquals(3, ReaderSeekMath.findChapterIndex(1000f / 3000f, breakpointsMidZero, 4))

        // 场景 3: 尾章为 0 字节空章：Ch0 (1000B), Ch1 (0B)
        val offsetsTrailingZero = longArrayOf(0L, 1000L, 1000L)
        val targetEnd = ReaderSeekMath.seekToGlobalProgress(1.0f, 1000L, offsetsTrailingZero, 2)
        assertNotNull(targetEnd)
        assertEquals(0, targetEnd!!.chapterIndex)
        assertEquals(1.0f, targetEnd.chapterProgress, 0.001f)

        // 场景 4: 全书所有章节均为 0 字节空章（极端边界防护，保证永不死循环）
        val offsetsAllZero = longArrayOf(0L, 0L, 0L)
        val targetAllZero = ReaderSeekMath.seekToGlobalProgress(0.5f, 0L, offsetsAllZero, 2)
        assertNotNull(targetAllZero)
        assertEquals(0, targetAllZero!!.chapterIndex)
        assertEquals(0.0f, targetAllZero.chapterProgress, 0.001f)
    }
}

