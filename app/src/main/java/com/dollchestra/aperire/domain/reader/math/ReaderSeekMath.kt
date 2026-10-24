package com.dollchestra.aperire.domain.reader.math

import com.dollchestra.aperire.domain.book.Chapter
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class SeekTarget(
    val chapterIndex: Int,
    val chapterProgress: Float
)

data class SnapResult(
    val snappedProgress: Float,
    val snapIndex: Int?
)

data class MagneticDetentResult(
    val magneticProgress: Float,
    val nearestBreakpoint: Float?,
    val nearestChapterIndex: Int?,
    val isDetented: Boolean,
    val detentIntensity: Float
)

data class DividerMetrics(
    val heightMultiplier: Float,
    val widthMultiplier: Float,
    val cornerRadiusFactor: Float,
    val alphaMultiplier: Float,
    val isFocused: Boolean
)

/**
 * 全书物理页码与预估密度的前缀和快照模型。
 *
 * 将章节预估页数预处理为单调非减的前缀和数组（长度为 chapters.size + 1），
 * 使滑块拖动或章内高频翻页时的总页数与章前累计页数查询达到 O(1) 常数时间复杂度。
 */
data class PhysicalPageTable(
    val pageOffsets: IntArray,
    val effectiveDensity: Double
) {
    val totalPhysicalPages: Int
        get() = pageOffsets.lastOrNull()?.coerceAtLeast(1) ?: 1

    fun pagesBeforeChapter(chapterIndex: Int): Int {
        if (pageOffsets.isEmpty()) return 0
        val safeIndex = chapterIndex.coerceIn(0, pageOffsets.size - 1)
        return pageOffsets[safeIndex]
    }

    fun chapterEstimatedPages(chapterIndex: Int): Int {
        if (chapterIndex !in 0 until (pageOffsets.size - 1)) return 1
        return (pageOffsets[chapterIndex + 1] - pageOffsets[chapterIndex]).coerceAtLeast(1)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PhysicalPageTable) return false
        return effectiveDensity == other.effectiveDensity && pageOffsets.contentEquals(other.pageOffsets)
    }

    override fun hashCode(): Int {
        var result = pageOffsets.contentHashCode()
        result = 31 * result + effectiveDensity.hashCode()
        return result
    }
}

/**
 * 阅读进度与跨章节寻址数学计算器 (SSOT)。
 *
 * 统一管理全书绝对权重进度、章节内相对进度、物理页码动态密度拟合及跨章节二分寻址。
 * 保持 100% 纯 Kotlin，零 Android 平台依赖。
 */
object ReaderSeekMath {

    internal const val STATIC_DIVIDER_THRESHOLD_SMALL: Int = 20
    internal const val STATIC_DIVIDER_THRESHOLD_MAX: Int = 100
    internal const val MIN_DIVIDER_SPACING_PERCENT: Float = 0.04f
    internal const val DIVIDER_EDGE_PADDING_PERCENT: Float = 0.02f
    internal const val DEFAULT_PROXIMITY_RADIUS: Float = 0.045f
    internal const val DEFAULT_INTERVAL_FRACTION: Float = 1f / 3f
    internal const val MIN_PROXIMITY_RADIUS: Float = 0.018f
    internal const val EPSILON: Float = 1e-5f

    internal const val MIN_DENSITY_SAMPLE_CHARS: Long = 150L
    internal const val BASE_DENSITY_CHARS_PER_PAGE: Double = 400.0
    internal const val BASE_DENSITY_FONT_SIZE_SP: Double = 19.0
    internal const val BASE_DENSITY_LINE_HEIGHT: Double = 1.65

    private const val MIN_FONT_SIZE_SP: Float = 10f
    private const val MAX_FONT_SIZE_SP: Float = 60f
    private const val MIN_LINE_HEIGHT_MULT: Float = 1.0f
    private const val MAX_LINE_HEIGHT_MULT: Float = 3.0f
    private const val MIN_EFFECTIVE_DENSITY: Double = 40.0
    private const val MAX_EFFECTIVE_DENSITY: Double = 3000.0

    private const val EDGE_DIVIDER_GUARD_PERCENT: Float = 0.005f
    private const val SNAP_SENSITIVITY_BASE: Float = 0.35f
    private const val MIN_SNAP_THRESHOLD: Float = 0.0015f
    private const val MAX_SNAP_THRESHOLD: Float = 0.008f

    private const val MAX_DETENT_SPAN_FRACTION: Float = 0.40f
    private const val MAX_MAGNETIC_PULL_STRENGTH: Float = 0.60f
    private const val MIN_CHAPTER_SPAN: Float = 1e-5f
    private const val MIN_EFFECTIVE_THRESHOLD: Float = 1e-6f

    private const val DIVIDER_BASE_SCALE: Float = 1.0f
    private const val DIVIDER_MAX_HEIGHT_GAIN: Float = 1.80f
    private const val DIVIDER_MAX_WIDTH_GAIN: Float = 1.00f
    private const val DIVIDER_MAX_CORNER_GAIN: Float = 1.00f
    private const val DIVIDER_BASE_ALPHA: Float = 0.45f
    private const val DIVIDER_MAX_ALPHA_GAIN: Float = 0.55f
    private const val DIVIDER_FOCUS_THRESHOLD: Float = 0.40f
    private const val HALF_PI: Float = (Math.PI / 2.0).toFloat()

    private const val ACTIVE_DIVIDER_WINDOW_LEFT: Int = 2
    private const val ACTIVE_DIVIDER_WINDOW_RIGHT: Int = 3

    private fun Float.sanitizeIn(min: Float, max: Float, fallback: Float = min): Float =
        if (isFinite()) coerceIn(min, max) else fallback

    /**
     * 将离散物理页码（1 起始）与页内微偏移转换为章节内归一化进度 [0f, 1f]。
     */
    fun calculateChapterProgress(currentPage: Int, totalPages: Int, pageOffset: Float = 0f): Float {
        if (totalPages <= 0) return 0f
        val clampedOffset = pageOffset.sanitizeIn(0f, 1f)
        if (totalPages == 1) {
            return when {
                currentPage < 1 -> 0f
                currentPage > 1 -> 1f
                else -> clampedOffset
            }
        }
        val clampedPage = currentPage.coerceIn(1, totalPages)
        return (((clampedPage - 1).toDouble() + clampedOffset.toDouble()) / (totalPages - 1).toDouble())
            .toFloat()
            .sanitizeIn(0f, 1f)
    }

    /**
     * 构建章节权重前缀和数组（长度为 chapters.size + 1）与全书总有效权重。
     */
    fun calculateOffsets(chapters: List<Chapter>): Pair<LongArray, Long> {
        if (chapters.isEmpty()) return Pair(LongArray(0), 1L)
        val offsets = LongArray(chapters.size + 1)
        val hasValidCharCounts = chapters.any { it.charCount > 0L }
        var accumulated = 0L
        for (i in chapters.indices) {
            val weight = extractRawChapterWeight(chapters[i], hasValidCharCounts)
            accumulated = if (Long.MAX_VALUE - accumulated < weight) Long.MAX_VALUE else accumulated + weight
            offsets[i + 1] = accumulated
        }
        val totalBytes = accumulated.coerceAtLeast(1L)
        return Pair(offsets, totalBytes)
    }

    private fun extractRawChapterWeight(chapter: Chapter, useCharCount: Boolean): Long =
        if (useCharCount) {
            chapter.charCount.coerceAtLeast(0L)
        } else {
            chapter.byteLength.coerceAtLeast(0L)
        }

    /**
     * 基于章节偏移量前缀和与章内相对进度，在双精度域计算全书全局归一化进度 [0f, 1f]。
     */
    fun calculateGlobalProgress(
        chapterIndex: Int,
        chapterProgress: Float,
        chapterByteOffsets: LongArray,
        totalBytes: Long
    ): Float {
        if (totalBytes <= 0L || chapterByteOffsets.isEmpty()) return 0f
        val prevBytes = if (chapterIndex in chapterByteOffsets.indices) chapterByteOffsets[chapterIndex] else 0L
        val nextBytes = if (chapterIndex + 1 in chapterByteOffsets.indices) chapterByteOffsets[chapterIndex + 1] else prevBytes
        val currentChapterBytes = (nextBytes - prevBytes).coerceAtLeast(0L)
        val clampedProgress = chapterProgress.sanitizeIn(0f, 1f)
        val exactReadBytes = prevBytes.toDouble() + currentChapterBytes.toDouble() * clampedProgress.toDouble()
        return (exactReadBytes / totalBytes.toDouble()).toFloat().sanitizeIn(0f, 1f)
    }

    /**
     * 基于全书进度百分比二分反查目标章节及章内进度，自动穿透 0 权重空章节。
     */
    fun seekToGlobalProgress(
        percent: Float,
        totalBytes: Long,
        chapterByteOffsets: LongArray,
        chaptersCount: Int = (chapterByteOffsets.size - 1).coerceAtLeast(0)
    ): SeekTarget? {
        val effectiveChaptersCount = minOf(chaptersCount, (chapterByteOffsets.size - 1).coerceAtLeast(0))
        if (effectiveChaptersCount <= 0 || chapterByteOffsets.size <= 1) return null

        val clampedPercent = percent.sanitizeIn(0f, 1f)
        val safeTotalBytes = totalBytes.coerceAtLeast(0L)
        val exactTargetByte = when {
            clampedPercent <= EPSILON -> 0.0
            clampedPercent >= 1f - EPSILON -> safeTotalBytes.toDouble()
            else -> clampedPercent.toDouble() * safeTotalBytes.toDouble()
        }
        val targetByte = exactTargetByte.roundToLong().coerceIn(0L, safeTotalBytes)

        var targetChapterIndex = findUpperBoundChapterIndex(chapterByteOffsets, targetByte, effectiveChaptersCount)
        if (targetChapterIndex + 1 < effectiveChaptersCount && safeTotalBytes > 0L) {
            val nextBp = (chapterByteOffsets[targetChapterIndex + 1].toDouble() / safeTotalBytes.toDouble()).toFloat()
            if (abs(clampedPercent - nextBp) <= EPSILON) {
                targetChapterIndex += 1
            }
        }

        val safeIndex = resolveNonEmptyChapterIndex(targetChapterIndex, effectiveChaptersCount) { idx ->
            chapterByteOffsets[idx + 1] <= chapterByteOffsets[idx]
        }

        val chStartByte = chapterByteOffsets[safeIndex]
        val chEndByte = chapterByteOffsets[safeIndex + 1]
        val chBytes = (chEndByte - chStartByte).coerceAtLeast(0L)
        val targetChapterProg = if (chBytes > 0L) {
            val prog = ((exactTargetByte - chStartByte.toDouble()) / chBytes.toDouble()).toFloat()
            when {
                prog <= EPSILON -> 0f
                prog >= 1f - EPSILON -> 1f
                else -> prog.sanitizeIn(0f, 1f)
            }
        } else {
            0f
        }

        return SeekTarget(
            chapterIndex = safeIndex,
            chapterProgress = targetChapterProg
        )
    }

    private fun findUpperBoundChapterIndex(
        offsets: LongArray,
        target: Long,
        maxChapterCount: Int
    ): Int {
        var low = 0
        var high = maxChapterCount - 1
        var result = 0
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (offsets[mid] <= target) {
                result = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return result.coerceIn(0, maxChapterCount - 1)
    }

    private inline fun resolveNonEmptyChapterIndex(
        initialIndex: Int,
        chapterCount: Int,
        isZeroSpan: (Int) -> Boolean
    ): Int {
        var idx = initialIndex.coerceIn(0, chapterCount - 1)
        while (idx < chapterCount - 1 && isZeroSpan(idx)) {
            idx++
        }
        while (idx > 0 && isZeroSpan(idx)) {
            idx--
        }
        return idx.coerceIn(0, chapterCount - 1)
    }

    /**
     * 解析章节等效排版权重。
     */
    fun resolveChapterWeight(
        chapter: Chapter,
        wordCount: Long,
        totalBytes: Long,
        totalChapters: Int
    ): Long {
        if (chapter.charCount > 0L) return chapter.charCount
        if (wordCount > 0L && totalBytes > 0L && chapter.byteLength > 0L) {
            val estimated = (chapter.byteLength.toDouble() / totalBytes.toDouble() * wordCount.toDouble()).roundToLong()
            return estimated.coerceAtLeast(1L)
        }
        if (chapter.byteLength > 0L) {
            return (chapter.byteLength / 2L).coerceAtLeast(1L)
        }
        if (wordCount > 0L && totalChapters > 0) {
            return (wordCount / totalChapters).coerceAtLeast(1L)
        }
        return 1L
    }

    /**
     * 计算并构建全书物理页数与预估密度前缀和快照表格。
     *
     * 仅依赖章节规模、排版字号/行高及已有样本，产生不可变 [PhysicalPageTable]。
     */
    fun buildPhysicalPageTable(
        chapters: List<Chapter>,
        chapterPageSamples: Map<Int, Int>,
        fontSizeSp: Float,
        lineHeightMultiplier: Float,
        wordCount: Long = 0L,
        totalBytes: Long = 1L
    ): PhysicalPageTable {
        if (chapters.isEmpty()) return PhysicalPageTable(IntArray(0), BASE_DENSITY_CHARS_PER_PAGE)

        val safeFontSize = fontSizeSp.sanitizeIn(MIN_FONT_SIZE_SP, MAX_FONT_SIZE_SP, BASE_DENSITY_FONT_SIZE_SP.toFloat()).toDouble()
        val safeLineHeight = lineHeightMultiplier.sanitizeIn(MIN_LINE_HEIGHT_MULT, MAX_LINE_HEIGHT_MULT, BASE_DENSITY_LINE_HEIGHT.toFloat()).toDouble()
        val priorDensity = BASE_DENSITY_CHARS_PER_PAGE *
            ((BASE_DENSITY_FONT_SIZE_SP / safeFontSize).pow(2.0)) *
            (BASE_DENSITY_LINE_HEIGHT / safeLineHeight)

        var totalSampleWeight = 0L
        var totalSamplePages = 0L

        for ((idx, pages) in chapterPageSamples) {
            val ch = chapters.getOrNull(idx) ?: continue
            if (ch.isCover || pages <= 0) continue
            val weight = resolveChapterWeight(ch, wordCount, totalBytes, chapters.size)
            if (weight >= MIN_DENSITY_SAMPLE_CHARS) {
                totalSampleWeight += weight
                totalSamplePages += pages
            }
        }

        val effectiveDensity = if (totalSamplePages > 0L) {
            (totalSampleWeight.toDouble() / totalSamplePages.toDouble()).coerceIn(MIN_EFFECTIVE_DENSITY, MAX_EFFECTIVE_DENSITY)
        } else {
            priorDensity.coerceIn(MIN_EFFECTIVE_DENSITY, MAX_EFFECTIVE_DENSITY)
        }

        val pageOffsets = IntArray(chapters.size + 1)
        var accumulatedPages = 0

        for (i in chapters.indices) {
            pageOffsets[i] = accumulatedPages
            val ch = chapters[i]
            val actualPages = chapterPageSamples[i]

            val chapterPages = if (ch.isCover) {
                actualPages?.coerceAtLeast(1) ?: 1
            } else if (actualPages != null && actualPages > 0) {
                actualPages
            } else {
                val weight = resolveChapterWeight(ch, wordCount, totalBytes, chapters.size)
                if (weight < MIN_DENSITY_SAMPLE_CHARS) {
                    1
                } else {
                    (weight.toDouble() / effectiveDensity).roundToInt().coerceAtLeast(1)
                }
            }
            accumulatedPages += chapterPages
        }
        pageOffsets[chapters.size] = accumulatedPages.coerceAtLeast(1)

        return PhysicalPageTable(pageOffsets, effectiveDensity)
    }

    /**
     * 基于 [PhysicalPageTable] 前缀和表在 O(1) 常数时间内极速推导当前物理页码与总页数。
     */
    fun calculatePhysicalPagesFast(
        table: PhysicalPageTable,
        currentChapterIndex: Int,
        currentPageInChapter: Int,
        totalPagesInChapter: Int,
        chapterProgress: Float
    ): Pair<Int, Int> {
        val totalPhysicalPages = table.totalPhysicalPages
        if (table.pageOffsets.isEmpty()) return Pair(1, 1)

        val pagesBeforeCurrentChapter = table.pagesBeforeChapter(currentChapterIndex)
        val currentChapterEstimatedPages = if (totalPagesInChapter > 0) {
            totalPagesInChapter
        } else {
            table.chapterEstimatedPages(currentChapterIndex)
        }

        val clampedProgress = chapterProgress.sanitizeIn(0f, 1f)
        val inChapterPage = if (totalPagesInChapter > 0) {
            if (currentPageInChapter == 1 && clampedProgress > 0f) {
                ((clampedProgress * (totalPagesInChapter - 1)).roundToInt() + 1).coerceIn(1, totalPagesInChapter)
            } else {
                currentPageInChapter.coerceIn(1, totalPagesInChapter)
            }
        } else {
            val span = (currentChapterEstimatedPages - 1).coerceAtLeast(0)
            ((clampedProgress * span).roundToInt() + 1).coerceIn(1, currentChapterEstimatedPages)
        }

        val currentPhysicalPage = (pagesBeforeCurrentChapter + inChapterPage).coerceIn(1, totalPhysicalPages)
        return Pair(currentPhysicalPage, totalPhysicalPages)
    }

    /**
     * 基于已排版章节样本池动态拟合当前字号与行高下的字符密度，推导全书预估物理页码与总页数。
     */
    fun calculateEstimatedPhysicalPages(
        chapters: List<Chapter>,
        currentChapterIndex: Int,
        currentPageInChapter: Int,
        totalPagesInChapter: Int,
        chapterProgress: Float,
        chapterPageSamples: Map<Int, Int>,
        fontSizeSp: Float,
        lineHeightMultiplier: Float,
        wordCount: Long = 0L,
        totalBytes: Long = 1L
    ): Pair<Int, Int> {
        val effectiveSamples = if (totalPagesInChapter > 0 && currentChapterIndex in chapters.indices) {
            chapterPageSamples + (currentChapterIndex to totalPagesInChapter)
        } else {
            chapterPageSamples
        }
        val table = buildPhysicalPageTable(
            chapters = chapters,
            chapterPageSamples = effectiveSamples,
            fontSizeSp = fontSizeSp,
            lineHeightMultiplier = lineHeightMultiplier,
            wordCount = wordCount,
            totalBytes = totalBytes
        )
        return calculatePhysicalPagesFast(
            table = table,
            currentChapterIndex = currentChapterIndex,
            currentPageInChapter = currentPageInChapter,
            totalPagesInChapter = totalPagesInChapter,
            chapterProgress = chapterProgress
        )
    }

    /**
     * 基于章节偏移量前缀和数组计算所有章节在全书中的单调非减归一化断点表 [0f, 1f]（长度为 offsets.size）。
     */
    fun calculateBreakpoints(chapterByteOffsets: LongArray, totalBytes: Long): FloatArray {
        if (chapterByteOffsets.size <= 1 || totalBytes <= 0L) return FloatArray(0)
        val result = FloatArray(chapterByteOffsets.size)
        val totalD = totalBytes.toDouble()
        var last = 0f
        for (i in 0 until chapterByteOffsets.size - 1) {
            val bp = (chapterByteOffsets[i].toDouble() / totalD).toFloat().sanitizeIn(0f, 1.0f)
            val monotonicBp = bp.coerceAtLeast(last)
            result[i] = monotonicBp
            last = monotonicBp
        }
        result[chapterByteOffsets.size - 1] = 1.0f
        return result
    }

    /**
     * 计算所有章节在全书中的单调非减归一化断点表 [0f, 1f]（长度为 chapters.size + 1）。
     */
    fun calculateBreakpoints(chapters: List<Chapter>, totalBytes: Long): FloatArray {
        if (chapters.isEmpty() || totalBytes <= 0L) return FloatArray(0)
        val (offsets, _) = calculateOffsets(chapters)
        return calculateBreakpoints(offsets, totalBytes)
    }

    /**
     * 根据章节规模阶梯抽稀生成滑块轨道上可静态绘制的分割刻度线集合。
     */
    fun filterVisibleDividers(breakpoints: FloatArray, chapterCount: Int): List<Float> {
        if (chapterCount <= 1 || breakpoints.isEmpty()) return emptyList()
        return when {
            chapterCount < STATIC_DIVIDER_THRESHOLD_SMALL -> {
                val filtered = ArrayList<Float>(breakpoints.size)
                var lastAdded = -1f
                for (bp in breakpoints) {
                    if (bp > EDGE_DIVIDER_GUARD_PERCENT && bp < (1f - EDGE_DIVIDER_GUARD_PERCENT) &&
                        (lastAdded < 0f || bp - lastAdded >= EPSILON)
                    ) {
                        filtered.add(bp)
                        lastAdded = bp
                    }
                }
                filtered
            }
            chapterCount <= STATIC_DIVIDER_THRESHOLD_MAX -> {
                val filtered = ArrayList<Float>(STATIC_DIVIDER_THRESHOLD_MAX)
                var lastAdded = 0f
                for (bp in breakpoints) {
                    if (bp > DIVIDER_EDGE_PADDING_PERCENT && bp < (1f - DIVIDER_EDGE_PADDING_PERCENT) &&
                        (bp - lastAdded >= MIN_DIVIDER_SPACING_PERCENT)
                    ) {
                        filtered.add(bp)
                        lastAdded = bp
                    }
                }
                filtered
            }
            else -> emptyList()
        }
    }

    /**
     * 根据章节总规模计算手势滑动的端点吸附敏感度阈值。
     */
    fun calculateSnapThreshold(chapterCount: Int): Float {
        if (chapterCount <= 1) return 0f
        return (SNAP_SENSITIVITY_BASE / chapterCount).coerceIn(MIN_SNAP_THRESHOLD, MAX_SNAP_THRESHOLD)
    }

    /**
     * 滑块拖动时的章节端点二分吸附判定。
     */
    fun snapProgress(
        progress: Float,
        breakpoints: FloatArray,
        snapThreshold: Float = calculateSnapThreshold((breakpoints.size - 1).coerceAtLeast(1))
    ): SnapResult {
        val safeProgress = progress.sanitizeIn(0f, 1f)
        val safeThreshold = snapThreshold.sanitizeIn(0f, 1f)
        if (breakpoints.isEmpty()) return SnapResult(safeProgress, null)

        val binaryIndex = breakpoints.binarySearch(safeProgress)
        val candidateIndex = if (binaryIndex >= 0) {
            var i = binaryIndex
            while (i > 0 && breakpoints[i - 1] == breakpoints[i]) i--
            i
        } else {
            val insertionPoint = -binaryIndex - 1
            val prev = insertionPoint - 1
            val next = insertionPoint
            when {
                prev >= 0 && next < breakpoints.size -> {
                    if (abs(safeProgress - breakpoints[prev]) <= abs(safeProgress - breakpoints[next])) prev else next
                }
                prev >= 0 -> prev
                next < breakpoints.size -> next
                else -> null
            }
        }

        return if (candidateIndex != null && abs(safeProgress - breakpoints[candidateIndex]) <= safeThreshold) {
            var resolvedIndex = candidateIndex
            while (resolvedIndex > 0 && breakpoints[resolvedIndex - 1] == breakpoints[resolvedIndex]) {
                resolvedIndex--
            }
            SnapResult(
                snappedProgress = breakpoints[resolvedIndex],
                snapIndex = resolvedIndex
            )
        } else {
            SnapResult(
                snappedProgress = safeProgress,
                snapIndex = null
            )
        }
    }

    /**
     * 根据归一化进度二分精确定位对应章节序号 [0, chapterCount)，自动跳过 0 权重空章节。
     */
    fun findChapterIndex(
        progress: Float,
        breakpoints: FloatArray,
        chapterCount: Int
    ): Int {
        if (chapterCount <= 0 || breakpoints.isEmpty()) return 0
        val clampedProgress = progress.sanitizeIn(0f, 1f)

        var low = 0
        var high = minOf(chapterCount - 1, breakpoints.size - 1)
        var index = 0
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (breakpoints[mid] <= clampedProgress) {
                index = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }

        return resolveNonEmptyChapterIndex(index, chapterCount) { idx ->
            idx + 1 < breakpoints.size && breakpoints[idx + 1] <= breakpoints[idx]
        }
    }

    /**
     * 裁决正文渲染的最小起始章节索引。
     */
    fun resolveMinChapterIndex(chapters: List<Chapter>): Int {
        val firstChapter = chapters.firstOrNull()
        val isFirstCover = firstChapter?.isCover == true && chapters.size > 1
        return if (isFirstCover) 1 else 0
    }

    /**
     * 构建离散富文本块的累加字符偏移量表。
     */
    fun buildCumulativeOffsets(lengths: List<Int>): IntArray {
        val offsets = IntArray(lengths.size + 1)
        var acc = 0
        for (i in lengths.indices) {
            val len = lengths[i].coerceAtLeast(0)
            acc = if (Int.MAX_VALUE - acc < len) Int.MAX_VALUE else acc + len
            offsets[i + 1] = acc
        }
        return offsets
    }

    /**
     * 基于字符偏移量在累加偏移表中二分查找对应的块索引。
     */
    fun findIndexByOffset(offsets: IntArray, targetOffset: Int): Int {
        if (offsets.size <= 1) return 0
        val maxIndex = offsets.size - 2
        if (targetOffset >= Int.MAX_VALUE) return maxIndex
        if (targetOffset <= 0) return 0

        var low = 0
        var high = maxIndex
        var result = 0
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (offsets[mid] <= targetOffset) {
                result = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return result.coerceIn(0, maxIndex)
    }

    /**
     * 统一裁决跳转或恢复进度时的目标项索引。
     */
    fun resolveTargetIndex(
        itemCount: Int,
        initialCharOffset: Int,
        initialChapterProgress: Float,
        offsetFinder: (Int) -> Int
    ): Int {
        if (itemCount <= 0) return 0
        val maxIndex = itemCount - 1
        val safeProgress = initialChapterProgress.sanitizeIn(0f, 1f)
        return when {
            initialCharOffset == Int.MAX_VALUE -> maxIndex
            safeProgress > 0f -> (safeProgress * maxIndex).roundToInt().coerceIn(0, maxIndex)
            initialCharOffset > 0 -> offsetFinder(initialCharOffset).coerceIn(0, maxIndex)
            else -> 0
        }
    }

    /**
     * 计算平滑柔性磁吸势能映射。
     */
    fun calculateMagneticDetent(
        rawProgress: Float,
        breakpoints: FloatArray,
        chapterCount: Int
    ): MagneticDetentResult {
        val safeRaw = rawProgress.sanitizeIn(0f, 1f)
        if (breakpoints.isEmpty() || chapterCount <= 0) {
            return MagneticDetentResult(
                magneticProgress = safeRaw,
                nearestBreakpoint = null,
                nearestChapterIndex = null,
                isDetented = false,
                detentIntensity = 0f
            )
        }

        val curIdx = findChapterIndex(safeRaw, breakpoints, chapterCount)
        val startBp = breakpoints.getOrElse(curIdx) { 0f }
        val endBp = breakpoints.getOrElse(curIdx + 1) { 1f }
        val chapterSpan = (endBp - startBp).coerceAtLeast(MIN_CHAPTER_SPAN)

        val defaultThreshold = calculateSnapThreshold(chapterCount)
        val effectiveThreshold = minOf(defaultThreshold, chapterSpan * MAX_DETENT_SPAN_FRACTION)

        val distToStart = abs(safeRaw - startBp)
        val distToEnd = abs(safeRaw - endBp)
        val isStartCloser = distToStart <= distToEnd
        val nearestBp = if (isStartCloser) startBp else endBp
        val rawNearestIdx = if (isStartCloser) curIdx else curIdx + 1
        val minDist = if (isStartCloser) distToStart else distToEnd

        if (minDist > effectiveThreshold || effectiveThreshold <= MIN_EFFECTIVE_THRESHOLD) {
            return MagneticDetentResult(
                magneticProgress = safeRaw,
                nearestBreakpoint = null,
                nearestChapterIndex = null,
                isDetented = false,
                detentIntensity = 0f
            )
        }

        val nearestIndex = if (rawNearestIdx < chapterCount) {
            resolveNonEmptyChapterIndex(rawNearestIdx, chapterCount) { idx ->
                idx + 1 < breakpoints.size && breakpoints[idx + 1] <= breakpoints[idx]
            }
        } else {
            rawNearestIdx
        }

        val normalizedDistance = (minDist / effectiveThreshold).sanitizeIn(0f, 1f)
        val oneMinusSq = 1f - normalizedDistance * normalizedDistance
        val intensity = oneMinusSq * oneMinusSq
        val pullStrength = intensity * MAX_MAGNETIC_PULL_STRENGTH

        val delta = safeRaw - nearestBp
        val adjustedDelta = delta * (1f - pullStrength)
        val magneticProgress = (nearestBp + adjustedDelta).sanitizeIn(0f, 1f)

        return MagneticDetentResult(
            magneticProgress = magneticProgress,
            nearestBreakpoint = nearestBp,
            nearestChapterIndex = nearestIndex,
            isDetented = true,
            detentIntensity = intensity
        )
    }

    /**
     * 计算刻度线临近手柄时的动态物理放大系数。
     */
    fun calculateDividerMetrics(
        dividerPercent: Float,
        thumbPercent: Float,
        proximityRadius: Float = DEFAULT_PROXIMITY_RADIUS
    ): DividerMetrics {
        val safeDivider = dividerPercent.sanitizeIn(0f, 1f)
        val safeThumb = thumbPercent.sanitizeIn(0f, 1f)
        val safeRadius = proximityRadius.sanitizeIn(0f, 1f, DEFAULT_PROXIMITY_RADIUS)
        val distance = abs(safeDivider - safeThumb)
        if (distance >= safeRadius || safeRadius <= MIN_CHAPTER_SPAN) {
            return DividerMetrics(
                heightMultiplier = DIVIDER_BASE_SCALE,
                widthMultiplier = DIVIDER_BASE_SCALE,
                cornerRadiusFactor = DIVIDER_BASE_SCALE,
                alphaMultiplier = DIVIDER_BASE_ALPHA,
                isFocused = false
            )
        }

        val normalizedDist = (distance / safeRadius).sanitizeIn(0f, 1f)
        val falloff = cos(normalizedDist * HALF_PI)
        val factor = falloff * falloff

        return DividerMetrics(
            heightMultiplier = DIVIDER_BASE_SCALE + DIVIDER_MAX_HEIGHT_GAIN * factor,
            widthMultiplier = DIVIDER_BASE_SCALE + DIVIDER_MAX_WIDTH_GAIN * factor,
            cornerRadiusFactor = DIVIDER_BASE_SCALE + DIVIDER_MAX_CORNER_GAIN * factor,
            alphaMultiplier = DIVIDER_BASE_ALPHA + DIVIDER_MAX_ALPHA_GAIN * factor,
            isFocused = factor > DIVIDER_FOCUS_THRESHOLD
        )
    }

    /**
     * 基于手柄所在章节区间长度比例模型计算刻度线动态物理放大系数。
     */
    fun calculateDividerMetrics(
        dividerPercent: Float,
        thumbPercent: Float,
        breakpoints: FloatArray,
        intervalFraction: Float = DEFAULT_INTERVAL_FRACTION,
        minProximityRadius: Float = MIN_PROXIMITY_RADIUS
    ): DividerMetrics {
        val proximityRadius = resolveProximityRadius(
            dividerPercent = dividerPercent,
            thumbPercent = thumbPercent,
            breakpoints = breakpoints,
            intervalFraction = intervalFraction,
            minProximityRadius = minProximityRadius
        )
        return calculateDividerMetrics(dividerPercent, thumbPercent, proximityRadius)
    }

    /**
     * 依据手柄相对于刻度线的方位解析物理影响半径。
     */
    fun resolveProximityRadius(
        dividerPercent: Float,
        thumbPercent: Float,
        breakpoints: FloatArray,
        intervalFraction: Float = DEFAULT_INTERVAL_FRACTION,
        minProximityRadius: Float = MIN_PROXIMITY_RADIUS
    ): Float {
        val safeMinRadius = minProximityRadius.sanitizeIn(0f, 1f, MIN_PROXIMITY_RADIUS)
        if (breakpoints.isEmpty()) return DEFAULT_PROXIMITY_RADIUS.coerceAtLeast(safeMinRadius)

        val safeDivider = dividerPercent.sanitizeIn(0f, 1f)
        val safeThumb = thumbPercent.sanitizeIn(0f, 1f)
        val safeFraction = intervalFraction.sanitizeIn(0f, 1f, DEFAULT_INTERVAL_FRACTION)

        val intervalLength = if (safeThumb <= safeDivider) {
            val target = safeDivider - EPSILON
            val bIndex = breakpoints.binarySearch(target)
            val leftBp = if (bIndex >= 0) {
                var idx = bIndex
                while (idx < breakpoints.size - 1 && breakpoints[idx + 1] <= target) idx++
                breakpoints[idx]
            } else {
                val insertion = -bIndex - 1
                if (insertion > 0) breakpoints[insertion - 1] else 0f
            }
            (safeDivider - leftBp).coerceAtLeast(0f)
        } else {
            val target = safeDivider + EPSILON
            val bIndex = breakpoints.binarySearch(target)
            val rightBp = if (bIndex >= 0) {
                var idx = bIndex
                while (idx < breakpoints.size && breakpoints[idx] <= target) idx++
                if (idx < breakpoints.size) breakpoints[idx] else 1f
            } else {
                val insertion = -bIndex - 1
                if (insertion < breakpoints.size) breakpoints[insertion] else 1f
            }
            (rightBp - safeDivider).coerceAtLeast(0f)
        }

        val dynamicRadius = if (intervalLength > MIN_CHAPTER_SPAN * 10f) {
            intervalLength * safeFraction
        } else {
            DEFAULT_PROXIMITY_RADIUS
        }

        return dynamicRadius.coerceAtLeast(safeMinRadius)
    }

    /**
     * 解析当前视口应绘制的可见刻度线集合。
     */
    fun resolveActiveDividers(
        currentProgress: Float,
        staticDividers: List<Float>,
        breakpoints: FloatArray,
        chapterCount: Int,
        isDragging: Boolean
    ): List<Float> {
        if (staticDividers.isNotEmpty()) {
            return staticDividers
        }
        if (!isDragging || breakpoints.isEmpty() || chapterCount <= 0) {
            return emptyList()
        }
        val safeProgress = currentProgress.sanitizeIn(0f, 1f)
        val curIdx = findChapterIndex(safeProgress, breakpoints, chapterCount)
        val startIdx = (curIdx - ACTIVE_DIVIDER_WINDOW_LEFT).coerceAtLeast(1)
        val endIdx = (curIdx + ACTIVE_DIVIDER_WINDOW_RIGHT).coerceAtMost(breakpoints.size - 2)
        if (startIdx > endIdx) return emptyList()

        val activeList = ArrayList<Float>(endIdx - startIdx + 1)
        var lastAdded = -1f
        for (i in startIdx..endIdx) {
            val bp = breakpoints[i]
            if (bp > EDGE_DIVIDER_GUARD_PERCENT && bp < (1f - EDGE_DIVIDER_GUARD_PERCENT) &&
                (lastAdded < 0f || bp - lastAdded >= EPSILON)
            ) {
                activeList.add(bp)
                lastAdded = bp
            }
        }
        return activeList
    }
}
