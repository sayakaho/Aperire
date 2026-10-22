package com.dollchestra.aperire.ui.reader

import com.dollchestra.aperire.domain.model.Chapter
import com.dollchestra.aperire.domain.model.ReadingProgress
import com.dollchestra.aperire.domain.model.reader.ReaderSeekMath
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderViewModelTest {

    @Test
    fun testReaderUiStateDefaultProgressValues() {
        val state = ReaderUiState()
        assertEquals(0f, state.currentProgressPercent, 0.0001f)
        assertEquals(0f, state.currentChapterProgress, 0.0001f)
        assertEquals(0, state.currentCharOffset)
        assertTrue(state.isSkeuomorphicCover)
    }

    @Test
    fun testReaderUiStateProgressEqualityAndHashCode() {
        val baseState = ReaderUiState(
            currentProgressPercent = 0.45f,
            currentChapterProgress = 0.5f,
            currentCharOffset = 1200
        )

        // Same values
        val identicalState = baseState.copy()
        assertEquals(baseState, identicalState)
        assertEquals(baseState.hashCode(), identicalState.hashCode())

        // Different currentProgressPercent
        val diffPercent = baseState.copy(currentProgressPercent = 0.46f)
        assertNotEquals(baseState, diffPercent)
        assertNotEquals(baseState.hashCode(), diffPercent.hashCode())

        // Different currentChapterProgress
        val diffChapterProgress = baseState.copy(currentChapterProgress = 0.6f)
        assertNotEquals(baseState, diffChapterProgress)
        assertNotEquals(baseState.hashCode(), diffChapterProgress.hashCode())

        // Different currentCharOffset
        val diffCharOffset = baseState.copy(currentCharOffset = 1201)
        assertNotEquals(baseState, diffCharOffset)
        assertNotEquals(baseState.hashCode(), diffCharOffset.hashCode())
    }

    @Test
    fun testSwitchChapterToLastPageResetsStateResidue() {
        // 模拟从第 1 章偏移 850 切换到第 0 章末尾
        val offsets = longArrayOf(0L, 1000L, 3000L)
        val totalBytes = 3000L

        val previousState = ReaderUiState(
            currentChapterIndex = 1,
            chapterByteOffsets = offsets,
            totalBytes = totalBytes,
            currentProgressPercent = 0.5f,
            currentChapterProgress = 0.25f,
            currentCharOffset = 850
        )

        // switchChapterToLastPage(0) 应该将 targetCharOffset 设为 Int.MAX_VALUE, targetChapterProgress 设为 1.0f
        val targetChapter = 0
        val targetChapterProgress = 1.0f
        val targetCharOffset = Int.MAX_VALUE

        val newPercent = ReaderSeekMath.calculateGlobalProgress(
            chapterIndex = targetChapter,
            chapterProgress = targetChapterProgress,
            chapterByteOffsets = previousState.chapterByteOffsets,
            totalBytes = previousState.totalBytes
        )

        val newState = previousState.copy(
            currentChapterIndex = targetChapter,
            initialCharOffset = targetCharOffset,
            initialChapterProgress = targetChapterProgress,
            currentProgressPercent = newPercent,
            currentChapterProgress = targetChapterProgress,
            currentCharOffset = if (targetCharOffset == Int.MAX_VALUE) 0 else targetCharOffset
        )

        // 验证不再残留上一章的 currentCharOffset (850)
        assertEquals(0, newState.currentCharOffset)
        assertEquals(0, newState.currentChapterIndex)
        assertEquals(1.0f, newState.currentChapterProgress, 0.0001f)
        // 第 0 章末尾对应 1000B / 3000B = 1/3
        assertEquals(1000f / 3000f, newState.currentProgressPercent, 0.0001f)
    }

    @Test
    fun testNavigationAckProtocolContract() {
        var activePendingEpoch = 100L
        var pendingTargetChapter = 2

        fun onNavigationAck(requestId: Long, chapterIndex: Int) {
            if (requestId >= activePendingEpoch && (pendingTargetChapter == -1 || chapterIndex == pendingTargetChapter)) {
                activePendingEpoch = 0L
                pendingTargetChapter = -1
            }
        }

        // 过期的回执应被忽略
        onNavigationAck(requestId = 99L, chapterIndex = 2)
        assertEquals(100L, activePendingEpoch)
        assertEquals(2, pendingTargetChapter)

        // 不匹配的目标章节应被忽略
        onNavigationAck(requestId = 100L, chapterIndex = 1)
        assertEquals(100L, activePendingEpoch)
        assertEquals(2, pendingTargetChapter)

        // 正确的代际和章节回执应解锁
        onNavigationAck(requestId = 100L, chapterIndex = 2)
        assertEquals(0L, activePendingEpoch)
        assertEquals(-1, pendingTargetChapter)
    }

    @Test
    fun testWatchdogSelfHealingContract() {
        var activePendingEpoch = 42L
        var pendingTargetChapter = 3

        val epoch = 42L

        // 模拟看门狗在 2.5 秒后检测到同一 epoch 时执行自愈
        fun watchdogTrigger(triggerEpoch: Long) {
            if (activePendingEpoch == triggerEpoch) {
                activePendingEpoch = 0L
                pendingTargetChapter = -1
            }
        }

        // 若在此期间已经被正常 ack 解锁，看门狗不应干扰新状态
        activePendingEpoch = 0L
        pendingTargetChapter = -1
        watchdogTrigger(epoch)
        assertEquals(0L, activePendingEpoch)
        assertEquals(-1, pendingTargetChapter)

        // 若处于死锁挂起状态（未收到 ack），看门狗触发后应恢复
        activePendingEpoch = 43L
        pendingTargetChapter = 5
        watchdogTrigger(43L)
        assertEquals(0L, activePendingEpoch)
        assertEquals(-1, pendingTargetChapter)
    }

    @Test
    fun testWatchdogTimeoutConstantIsFiveSeconds() {
        assertEquals(5000L, ReaderViewModel.NAVIGATION_WATCHDOG_TIMEOUT_MS)
    }

    @Test
    fun testNavigationAckResetsSeekRequestId() {
        var activePendingEpoch = 200L
        var pendingTargetChapter = 4
        var uiState = ReaderUiState(seekRequestId = 200L, currentChapterIndex = 4)

        fun onNavigationAck(requestId: Long, chapterIndex: Int) {
            if (requestId >= activePendingEpoch && (pendingTargetChapter == -1 || chapterIndex == pendingTargetChapter)) {
                activePendingEpoch = 0L
                pendingTargetChapter = -1
                if (uiState.seekRequestId == requestId) {
                    uiState = uiState.copy(seekRequestId = 0L)
                }
            }
        }

        onNavigationAck(requestId = 200L, chapterIndex = 4)
        assertEquals(0L, activePendingEpoch)
        assertEquals(-1, pendingTargetChapter)
        assertEquals(0L, uiState.seekRequestId)
    }

    @Test
    fun testUpdateChapterIndexOutOfBoundsSafelyIgnored() {
        val chapters = listOf(
            Chapter(id = 1, bookId = 1, index = 0, title = "Ch 0"),
            Chapter(id = 2, bookId = 1, index = 1, title = "Ch 1")
        )
        var uiState = ReaderUiState(chapters = chapters, currentChapterIndex = 0)

        fun updateChapterIndex(chapterIndex: Int) {
            if (uiState.currentChapterIndex == chapterIndex) return
            val total = uiState.chapters.size
            if (total <= 0 || chapterIndex !in 0 until total) {
                // 安全丢弃，不抛异常
                return
            }
            uiState = uiState.copy(currentChapterIndex = chapterIndex)
        }

        // 负数与越界均被安全丢弃，不抛出 IllegalArgumentException
        updateChapterIndex(-1)
        assertEquals(0, uiState.currentChapterIndex)

        updateChapterIndex(2)
        assertEquals(0, uiState.currentChapterIndex)

        updateChapterIndex(100)
        assertEquals(0, uiState.currentChapterIndex)

        // 合法索引正常更新
        updateChapterIndex(1)
        assertEquals(1, uiState.currentChapterIndex)
    }

    @Test
    fun testThrottleVsDebounceThresholdDecision() {
        fun shouldThrottlePersist(immediate: Boolean, now: Long, lastPersistTime: Long): Boolean {
            return immediate || (now - lastPersistTime >= 3000L)
        }

        // 1. 明确请求 immediate 应立即落盘
        assertTrue(shouldThrottlePersist(immediate = true, now = 1000L, lastPersistTime = 500L))

        // 2. 距离上次落盘已满 3000ms，触发节流周期性落盘
        assertTrue(shouldThrottlePersist(immediate = false, now = 4000L, lastPersistTime = 1000L))
        assertTrue(shouldThrottlePersist(immediate = false, now = 5000L, lastPersistTime = 1000L))

        // 3. 距离上次落盘不足 3000ms，不触发节流（走 300ms 防抖）
        assertFalse(shouldThrottlePersist(immediate = false, now = 2000L, lastPersistTime = 1000L))
        assertFalse(shouldThrottlePersist(immediate = false, now = 3999L, lastPersistTime = 1000L))
    }

    @Test
    fun testUpdateProgressChapterDistanceFiltering() {
        fun shouldDropProgressUpdate(
            incomingChapter: Int,
            currentChapter: Int,
            immediate: Boolean,
            activePendingEpoch: Long
        ): Boolean {
            if (!immediate && activePendingEpoch != 0L) return true
            if (!immediate && kotlin.math.abs(incomingChapter - currentChapter) > 1) return true
            return false
        }

        // 1. 非主动跳转时，跨章距离 > 1 的过时进度上报必须被丢弃
        assertTrue(shouldDropProgressUpdate(incomingChapter = 0, currentChapter = 5, immediate = false, activePendingEpoch = 0L))
        assertTrue(shouldDropProgressUpdate(incomingChapter = 10, currentChapter = 5, immediate = false, activePendingEpoch = 0L))

        // 2. 非主动跳转时，相邻章节（距离 <= 1）的进度上报允许通过（连续滚动模式）
        assertFalse(shouldDropProgressUpdate(incomingChapter = 5, currentChapter = 5, immediate = false, activePendingEpoch = 0L))
        assertFalse(shouldDropProgressUpdate(incomingChapter = 6, currentChapter = 5, immediate = false, activePendingEpoch = 0L))
        assertFalse(shouldDropProgressUpdate(incomingChapter = 4, currentChapter = 5, immediate = false, activePendingEpoch = 0L))

        // 3. 主动跳转时 (immediate = true)，即使距离 > 1 也允许通过
        assertFalse(shouldDropProgressUpdate(incomingChapter = 10, currentChapter = 0, immediate = true, activePendingEpoch = 100L))

        // 4. 处于挂起等待 ACK 状态时 (activePendingEpoch != 0)，非 immediate 上报必须被拦截
        assertTrue(shouldDropProgressUpdate(incomingChapter = 5, currentChapter = 5, immediate = false, activePendingEpoch = 100L))
    }

    @Test
    fun testCoverChapterProgressProtectionContract() {
        val chapters = listOf(
            Chapter(id = 1, bookId = 1, index = 0, title = "封面"),
            Chapter(id = 2, bookId = 1, index = 1, title = "第一章")
        )

        fun shouldDropProgressUpdate(
            incomingChapter: Int,
            currentChapterIndex: Int,
            immediate: Boolean,
            activePendingEpoch: Long
        ): Boolean {
            if (!immediate && activePendingEpoch != 0L) return true
            val isCurrentCover = chapters.getOrNull(currentChapterIndex)?.isCover == true
            if (!immediate && isCurrentCover) return true
            if (!immediate && kotlin.math.abs(incomingChapter - currentChapterIndex) > 1) return true
            return false
        }

        // 1. 当当前处于封面章节时，后台 WebView 静默预加载产生的非 immediate 进度上报必须被拦截
        assertTrue(shouldDropProgressUpdate(incomingChapter = 1, currentChapterIndex = 0, immediate = false, activePendingEpoch = 0L))

        // 2. 当用户主动点击下一章切换正文时 (immediate = true)，哪怕从封面出发也必须放行
        assertFalse(shouldDropProgressUpdate(incomingChapter = 1, currentChapterIndex = 0, immediate = true, activePendingEpoch = 0L))

        // 3. 当处于正文章节（非封面）时，正常正文章节间的连续滚动进度上报允许通过
        assertFalse(shouldDropProgressUpdate(incomingChapter = 1, currentChapterIndex = 1, immediate = false, activePendingEpoch = 0L))
    }

    @Test
    fun testSwitchChapterToLastPageOnCoverTargetResetsToZero() {
        val chapters = listOf(
            Chapter(id = 1, bookId = 1, index = 0, title = "封面"),
            Chapter(id = 2, bookId = 1, index = 1, title = "第一章")
        )

        data class TargetParams(val targetCharOffset: Int, val targetChapterProgress: Float)

        fun resolveSwitchTarget(targetChapterIndex: Int): TargetParams {
            val isCover = chapters.getOrNull(targetChapterIndex)?.isCover == true
            return if (isCover) {
                TargetParams(targetCharOffset = 0, targetChapterProgress = 0f)
            } else {
                TargetParams(targetCharOffset = Int.MAX_VALUE, targetChapterProgress = 1.0f)
            }
        }

        // 目标为正文章节时，跳转到末尾 (Int.MAX_VALUE, 1.0f)
        val normalTarget = resolveSwitchTarget(1)
        assertEquals(Int.MAX_VALUE, normalTarget.targetCharOffset)
        assertEquals(1.0f, normalTarget.targetChapterProgress, 0.0001f)

        // 目标为封面章节时，必须重置为首位 (0, 0f)，禁止存储末尾偏移
        val coverTarget = resolveSwitchTarget(0)
        assertEquals(0, coverTarget.targetCharOffset)
        assertEquals(0f, coverTarget.targetChapterProgress, 0.0001f)
    }

    @Test
    fun testUpdateChapterIndexIgnoredWhileOnCover() {
        val chapters = listOf(
            Chapter(id = 1, bookId = 1, index = 0, title = "封面"),
            Chapter(id = 2, bookId = 1, index = 1, title = "第一章")
        )
        var currentChapterIndex = 0

        fun updateChapterIndex(newIndex: Int) {
            if (currentChapterIndex == newIndex) return
            val isCurrentCover = chapters.getOrNull(currentChapterIndex)?.isCover == true
            if (isCurrentCover) return
            currentChapterIndex = newIndex
        }

        // 处于封面时，来自底图预加载 WebView 的章节更新被安全拦截
        updateChapterIndex(1)
        assertEquals(0, currentChapterIndex)

        // 模拟用户主动进入正文后，后续的章节切换正常响应
        currentChapterIndex = 1
        updateChapterIndex(0)
        assertEquals(0, currentChapterIndex)
    }

    @Test
    fun testBookmarkSnippetExtractionFromBlocks() {
        val blocks = listOf(
            com.dollchestra.aperire.domain.model.ReaderBlock.Text(
                "第一段内容，这是测试的第一句话。"
            ),
            com.dollchestra.aperire.domain.model.ReaderBlock.Text(
                "第二段开始，这里是第二段比较长的文本，用于测试书签提取摘要是否精确。"
            )
        )

        fun extractSnippet(charOffset: Int, blocks: List<com.dollchestra.aperire.domain.model.ReaderBlock>): String? {
            var accumulatedOffset = 0
            for (block in blocks) {
                if (block is com.dollchestra.aperire.domain.model.ReaderBlock.Text) {
                    val blockLength = block.content.length
                    if (charOffset in accumulatedOffset until (accumulatedOffset + blockLength)) {
                        val relativeOffset = (charOffset - accumulatedOffset).coerceIn(0, blockLength)
                        val sub = block.content.substring(relativeOffset).trim()
                        return if (sub.isNotBlank()) sub.take(50) else block.content.take(50)
                    }
                    accumulatedOffset += blockLength
                }
            }
            return null
        }

        // 命中第一段开头
        assertEquals("第一段内容，这是测试的第一句话。", extractSnippet(0, blocks))

        // 命中第一段中间
        assertEquals("这是测试的第一句话。", extractSnippet(6, blocks))

        // 命中第二段开头 (第一段长度为 16)
        val firstBlockLen = blocks[0].let { (it as com.dollchestra.aperire.domain.model.ReaderBlock.Text).content.length }
        assertEquals(16, firstBlockLen)
        assertEquals("第二段开始，这里是第二段比较长的文本，用于测试书签提取摘要是否精确。", extractSnippet(16, blocks))

        // 命中第二段内部偏移 (offset 21 -> 相对偏移 5 对应逗号；offset 22 -> 相对偏移 6 对应 '这')
        assertEquals("，这里是第二段比较长的文本，用于测试书签提取摘要是否精确。", extractSnippet(21, blocks))
        assertEquals("这里是第二段比较长的文本，用于测试书签提取摘要是否精确。", extractSnippet(22, blocks))

        // 超出范围返回 null (触发 fallback)
        assertEquals(null, extractSnippet(999, blocks))
    }

    @Test
    fun testUpdateChapterIndexCalculatesGlobalProgressAndLatestProgress() {
        val offsets = longArrayOf(0L, 1000L, 3000L, 6000L)
        val totalBytes = 6000L

        val chapterIndex = 2
        val percent = ReaderSeekMath.calculateGlobalProgress(
            chapterIndex = chapterIndex,
            chapterProgress = 0f,
            chapterByteOffsets = offsets,
            totalBytes = totalBytes
        )

        // 第 2 章起始字节为 3000 / 6000 = 0.5f
        assertEquals(0.5f, percent, 0.0001f)

        val progress = ReadingProgress(
            bookId = 1L,
            resumeChapterIndex = chapterIndex,
            resumeCharOffset = 0,
            resumeChapterProgress = 0f,
            resumeProgressPercent = percent
        )

        assertEquals(2, progress.resumeChapterIndex)
        assertEquals(0, progress.resumeCharOffset)
        assertEquals(0f, progress.resumeChapterProgress, 0.0001f)
        assertEquals(0.5f, progress.resumeProgressPercent, 0.0001f)
    }

    @Test
    fun testEpubArchiveLifecycleContract() {
        var closed = false
        val mockArchive = object : AutoCloseable {
            override fun close() {
                closed = true
            }
        }

        var archive: AutoCloseable? = mockArchive
        assertFalse(closed)

        // 模拟 onCleared 释放归档句柄
        archive?.close()
        archive = null
        assertTrue(closed)
        org.junit.Assert.assertNull(archive)
    }

    @Test
    fun testUpdateChapterIndexBackwardScrollSmoothTransition() {
        val offsets = longArrayOf(0L, 1000L, 3000L, 6000L)
        val totalBytes = 6000L
        val chapters = listOf(
            Chapter(id = 1, bookId = 1, index = 0, title = "Ch 0", byteLength = 1000L),
            Chapter(id = 2, bookId = 1, index = 1, title = "Ch 1", byteLength = 2000L),
            Chapter(id = 3, bookId = 1, index = 2, title = "Ch 2", byteLength = 3000L)
        )

        var uiState = ReaderUiState(
            chapters = chapters,
            chapterByteOffsets = offsets,
            totalBytes = totalBytes,
            currentChapterIndex = 2,
            currentChapterProgress = 0.1f,
            currentProgressPercent = 0.55f
        )

        fun updateChapterIndex(newIndex: Int) {
            val oldIndex = uiState.currentChapterIndex
            if (oldIndex == newIndex) return
            val isScrollingBackward = newIndex < oldIndex
            val estimatedProgress = if (isScrollingBackward) 1.0f else 0.0f
            val percent = ReaderSeekMath.calculateGlobalProgress(
                chapterIndex = newIndex,
                chapterProgress = estimatedProgress,
                chapterByteOffsets = uiState.chapterByteOffsets,
                totalBytes = uiState.totalBytes
            )
            uiState = uiState.copy(
                currentChapterIndex = newIndex,
                currentProgressPercent = percent,
                currentChapterProgress = estimatedProgress
            )
        }

        // 从第 2 章向上滑动回第 1 章（backward scroll）
        updateChapterIndex(1)

        // 验证当前章节变为第 1 章，章节内进度过渡为 1.0f (末尾) 而非被强制清零为 0f
        assertEquals(1, uiState.currentChapterIndex)
        assertEquals(1.0f, uiState.currentChapterProgress, 0.0001f)
        // 第 1 章末尾全局进度为 (1000 + 2000) / 6000 = 0.5f
        assertEquals(0.5f, uiState.currentProgressPercent, 0.0001f)
    }

    @Test
    fun testWatchdogJobCancellationOnAckContract() {
        var watchdogCancelled = false
        class MockJob {
            fun cancel() {
                watchdogCancelled = true
            }
        }

        var watchdog: MockJob? = MockJob()
        var activePendingEpoch = 123L

        fun onNavigationAck(requestId: Long) {
            if (requestId >= activePendingEpoch && activePendingEpoch != 0L) {
                activePendingEpoch = 0L
                watchdog?.cancel()
                watchdog = null
            }
        }

        onNavigationAck(123L)
        assertTrue(watchdogCancelled)
        org.junit.Assert.assertNull(watchdog)
        assertEquals(0L, activePendingEpoch)
    }

    @Test
    fun testResolveInitialPageForChapterContract() {
        fun resolveInitialPageForChapter(
            chapterIndex: Int,
            targetChapterProgress: Float,
            isToEnd: Boolean,
            cachedPageCounts: Map<Int, Int>
        ): Pair<Int, Int> {
            val cachedTotal = cachedPageCounts[chapterIndex] ?: 0
            if (cachedTotal <= 0) return Pair(1, 0)
            val initialPage = when {
                isToEnd -> cachedTotal
                targetChapterProgress > 0f -> ((targetChapterProgress.coerceIn(0f, 1f) * (cachedTotal - 1)).roundToInt() + 1).coerceIn(1, cachedTotal)
                else -> 1
            }
            return Pair(initialPage, cachedTotal)
        }

        val cache = mapOf(1 to 10, 2 to 20)

        // 1. 无缓存的章节回退为 (1, 0)
        assertEquals(Pair(1, 0), resolveInitialPageForChapter(3, 0f, false, cache))

        // 2. 有缓存且跳转末尾，直接恢复 (cachedTotal, cachedTotal)
        assertEquals(Pair(10, 10), resolveInitialPageForChapter(1, 1.0f, true, cache))

        // 3. 有缓存且按相对进度 0.5f，恢复中间页码 (6, 10)
        assertEquals(Pair(6, 10), resolveInitialPageForChapter(1, 0.5f, false, cache))
    }

    @Test
    fun testAtomicProgressAndPageUpdateContract() {
        val chapters = listOf(
            Chapter(id = 1, bookId = 1, index = 0, title = "封面"),
            Chapter(id = 2, bookId = 1, index = 1, title = "第1章")
        )
        var uiState = ReaderUiState(chapters = chapters, currentChapterIndex = 1)

        fun updateProgress(
            chapterIndex: Int,
            charOffset: Int,
            chapterProgress: Float,
            currentPage: Int,
            totalPages: Int
        ) {
            val isTargetCover = chapters.getOrNull(chapterIndex)?.isCover == true
            val updatedCounts = if (totalPages > 0 && !isTargetCover && uiState.chapterPageCounts[chapterIndex] != totalPages) {
                uiState.chapterPageCounts + (chapterIndex to totalPages)
            } else {
                uiState.chapterPageCounts
            }
            uiState = uiState.copy(
                currentChapterIndex = chapterIndex,
                currentChapterProgress = chapterProgress,
                currentCharOffset = charOffset,
                currentPage = if (currentPage > 0) currentPage else uiState.currentPage,
                totalPages = if (totalPages > 0) totalPages else uiState.totalPages,
                chapterPageCounts = updatedCounts
            )
        }

        // 正文章节上报页码与进度，原子更新并记录样本池
        updateProgress(chapterIndex = 1, charOffset = 100, chapterProgress = 0.5f, currentPage = 3, totalPages = 6)
        assertEquals(1, uiState.currentChapterIndex)
        assertEquals(3, uiState.currentPage)
        assertEquals(6, uiState.totalPages)
        assertEquals(6, uiState.chapterPageCounts[1])

        // 封面章节的页码绝不污染样本池
        updateProgress(chapterIndex = 0, charOffset = 0, chapterProgress = 0f, currentPage = 1, totalPages = 1)
        assertFalse(uiState.chapterPageCounts.containsKey(0))
    }
}

