package com.dollchestra.aperire.domain.model.reader

import com.dollchestra.aperire.domain.model.Chapter
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 跨章节跳转目标定位结果。
 *
 * @property chapterIndex 目标章节在全书中的索引序号 [0, totalChapters)
 * @property chapterProgress 在目标章节内的相对归一化进度 [0f, 1f]
 */
data class SeekTarget(
    val chapterIndex: Int,
    val chapterProgress: Float
)

/**
 * 进度吸附定位结果。
 *
 * @property snappedProgress 经过磁吸矫正后的目标归一化进度 [0f, 1f]
 * @property snapIndex 若成功吸附到章节端点则返回该端点对应的章节索引，未吸附时为 null
 */
data class SnapResult(
    val snappedProgress: Float,
    val snapIndex: Int?
)

/**
 * 磁吸物理势能连续计算结果。
 *
 * @property magneticProgress 经过连续柔性势能拉扯后的修正进度 [0f, 1f]
 * @property nearestBreakpoint 临近的章节断点物理进度
 * @property nearestChapterIndex 临近章节的索引
 * @property isDetented 当前是否进入了吸附势能生效区间
 * @property detentIntensity 势能强度系数 [0f, 1f]
 */
data class MagneticDetentResult(
    val magneticProgress: Float,
    val nearestBreakpoint: Float?,
    val nearestChapterIndex: Int?,
    val isDetented: Boolean,
    val detentIntensity: Float
)

/**
 * 分割刻度线临近手柄时的动态物理几何形态度量。
 *
 * @property heightMultiplier 刻度线高度动态放大倍数 (1.0x ~ 2.8x)
 * @property widthMultiplier 刻度线宽度动态放大倍数 (1.0x ~ 2.0x)
 * @property cornerRadiusFactor 圆角形态过渡系数
 * @property alphaMultiplier 透明度放大倍数 [0.45f, 1.0f]
 * @property isFocused 当前是否处于手柄正下方聚焦态
 */
data class DividerMetrics(
    val heightMultiplier: Float,
    val widthMultiplier: Float,
    val cornerRadiusFactor: Float,
    val alphaMultiplier: Float,
    val isFocused: Boolean
)

/**
 * 阅读进度与跨章节寻址数学计算器 (SSOT)。
 *
 * 统一管理全书绝对字节进度、章节内相对进度、出版标准页码换算及跨章节二分寻址。
 * 保持 100% 纯 Kotlin，严禁引入 Android 平台依赖。
 */
object ReaderSeekMath {

    const val STATIC_DIVIDER_THRESHOLD_SMALL: Int = 20
    const val STATIC_DIVIDER_THRESHOLD_MAX: Int = 100
    const val MIN_DIVIDER_SPACING_PERCENT: Float = 0.04f
    const val DIVIDER_EDGE_PADDING_PERCENT: Float = 0.02f
    const val DEFAULT_PROXIMITY_RADIUS: Float = 0.045f
    const val DEFAULT_INTERVAL_FRACTION: Float = 1f / 3f
    const val MIN_PROXIMITY_RADIUS: Float = 0.018f
    const val DEFAULT_CHARS_PER_STANDARD_PAGE: Int = 300
    const val EPSILON: Float = 1e-5f

    /**
     * 将当前离散物理页码转换为章节内相对归一化进度 [0f, 1f]。
     *
     * @param currentPage 当前处于章节内的物理页码（从 1 开始；若为离散第 0 页则传入 0 或 1）
     * @param totalPages 章节内的物理总页数
     * @param pageOffset 页内物理微偏移量 [0f, 1f]
     * @return 章节内相对归一化进度 [0f, 1f]
     */
    fun calculateChapterProgress(currentPage: Int, totalPages: Int, pageOffset: Float = 0f): Float {
        if (totalPages <= 0) return 0f
        val clampedOffset = pageOffset.coerceIn(0f, 1f)
        if (totalPages == 1) {
            return when {
                currentPage < 1 -> 0f
                currentPage > 1 -> 1f
                else -> clampedOffset
            }
        }
        val clampedPage = currentPage.coerceIn(1, totalPages)
        return (((clampedPage - 1).toFloat() + clampedOffset) / (totalPages - 1)).coerceIn(0f, 1f)
    }

    /**
     * 根据章节列表构建字节偏移量前缀和数组与全书总有效权重。
     *
     * 优先采用已统计的有效字符数，未提供时退化为文件字节长度。
     *
     * @param chapters 章节实体列表
     * @return 包含前缀和数组（长度为 chapters.size + 1）与总权重的 [Pair]
     */
    fun calculateOffsets(chapters: List<Chapter>): Pair<LongArray, Long> {
        if (chapters.isEmpty()) return Pair(LongArray(0), 1L)
        val offsets = LongArray(chapters.size + 1)
        val hasValidCharCounts = chapters.any { it.charCount > 0L }
        for (i in chapters.indices) {
            val weight = if (hasValidCharCounts) {
                chapters[i].charCount.coerceAtLeast(0L)
            } else {
                chapters[i].byteLength.coerceAtLeast(0L)
            }
            offsets[i + 1] = offsets[i] + weight
        }
        val totalBytes = offsets.last().coerceAtLeast(1L)
        return Pair(offsets, totalBytes)
    }

    /**
     * 基于章节偏移量表与当前章节内相对进度，计算全书全局绝对进度百分比 [0f, 1f]。
     *
     * @param chapterIndex 当前章节序号
     * @param chapterProgress 章节内相对进度 [0f, 1f]
     * @param chapterByteOffsets 章节字节偏移量前缀和数组
     * @param totalBytes 全书总物理字节权重
     * @return 全书全局归一化进度 [0f, 1f]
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
        val clampedProgress = chapterProgress.coerceIn(0f, 1f)
        val readBytes = prevBytes + (currentChapterBytes.toDouble() * clampedProgress).toLong()
        return (readBytes.toDouble() / totalBytes).toFloat().coerceIn(0f, 1f)
    }

    /**
     * 基于全书进度百分比通过二分搜索定位目标章节及章节内相对进度。
     *
     * @param percent 目标全书全局进度 [0f, 1f]
     * @param totalBytes 全书总有效权重
     * @param chapterByteOffsets 章节偏移量前缀和数组
     * @param chaptersCount 总章节数量
     * @return 寻址命中后的 [SeekTarget]；若章节数非法返回 null
     */
    fun seekToGlobalProgress(
        percent: Float,
        totalBytes: Long,
        chapterByteOffsets: LongArray,
        chaptersCount: Int = (chapterByteOffsets.size - 1).coerceAtLeast(0)
    ): SeekTarget? {
        val effectiveChaptersCount = minOf(chaptersCount, (chapterByteOffsets.size - 1).coerceAtLeast(0))
        if (effectiveChaptersCount <= 0 || chapterByteOffsets.size <= 1) return null

        val clampedPercent = percent.coerceIn(0f, 1f)
        val targetByte = when {
            clampedPercent <= EPSILON -> 0L
            clampedPercent >= 1f - EPSILON -> totalBytes
            else -> (clampedPercent.toDouble() * totalBytes).toLong()
        }
        val binaryIndex = chapterByteOffsets.binarySearch(targetByte)
        var targetChapterIndex = when {
            binaryIndex >= 0 -> {
                if (binaryIndex >= effectiveChaptersCount) effectiveChaptersCount - 1 else binaryIndex
            }
            else -> {
                val insertionPoint = -binaryIndex - 1
                if (insertionPoint in chapterByteOffsets.indices && totalBytes > 0L) {
                    val nextBp = (chapterByteOffsets[insertionPoint].toDouble() / totalBytes).toFloat()
                    if (abs(clampedPercent - nextBp) <= EPSILON && insertionPoint < effectiveChaptersCount) {
                        insertionPoint
                    } else {
                        (insertionPoint - 1).coerceIn(0, effectiveChaptersCount - 1)
                    }
                } else {
                    (insertionPoint - 1).coerceIn(0, effectiveChaptersCount - 1)
                }
            }
        }.coerceIn(0, effectiveChaptersCount - 1)

        targetChapterIndex = targetChapterIndex.coerceIn(0, effectiveChaptersCount - 1)

        // 当遇到连续相同断点（0 字节空章节）时，向右吸附至首个包含有效正文内容的章节，严禁落入无内容的空章中
        while (targetChapterIndex < effectiveChaptersCount - 1 &&
            chapterByteOffsets[targetChapterIndex + 1] <= chapterByteOffsets[targetChapterIndex]
        ) {
            targetChapterIndex++
        }

        // 若向右吸附至末尾依然无内容，则向左安全回退至最近的有效内容章节
        while (targetChapterIndex > 0 &&
            chapterByteOffsets[targetChapterIndex + 1] <= chapterByteOffsets[targetChapterIndex]
        ) {
            targetChapterIndex--
        }

        val safeIndex = targetChapterIndex.coerceIn(0, effectiveChaptersCount - 1)
        val chStartByte = chapterByteOffsets[safeIndex]
        val chEndByte = chapterByteOffsets[safeIndex + 1]
        val chBytes = (chEndByte - chStartByte).coerceAtLeast(0L)
        val targetChapterProg = if (chBytes > 0) {
            val prog = ((targetByte - chStartByte).toDouble() / chBytes).toFloat()
            if (abs(prog) <= EPSILON) 0f else if (abs(prog - 1f) <= EPSILON) 1f else prog.coerceIn(0f, 1f)
        } else 0f

        return SeekTarget(
            chapterIndex = safeIndex,
            chapterProgress = targetChapterProg
        )
    }

    const val MIN_DENSITY_SAMPLE_CHARS = 150L
    const val BASE_DENSITY_CHARS_PER_PAGE = 400.0
    const val BASE_DENSITY_FONT_SIZE_SP = 19.0
    const val BASE_DENSITY_LINE_HEIGHT = 1.65

    /**
     * 解析章节等效排版权重（优先字符数，后备字数映射或字节折算）。
     */
    fun resolveChapterWeight(
        chapter: Chapter,
        wordCount: Long,
        totalBytes: Long,
        totalChapters: Int
    ): Long {
        if (chapter.charCount > 0L) return chapter.charCount
        if (wordCount > 0L && totalBytes > 0L) {
            val estimated = (chapter.byteLength.toDouble() / totalBytes * wordCount).toLong()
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
     * 基于已排版章节的物理页数与字数，动态拟合当前排版配置下的字符密度，
     * 并推导全书预估物理总页数与当前读者所在的物理页码。
     *
     * @param chapters 全书章节列表
     * @param currentChapterIndex 读者当前所处章节索引
     * @param currentPageInChapter 读者当前在章节内的实际页码 (1 起始)
     * @param totalPagesInChapter 渲染引擎上报的当前章节真实物理总页数 (若未完成排版则为 0)
     * @param chapterProgress 读者在当前章节内的相对归一化进度 [0f, 1f]
     * @param chapterPageSamples 历史及相邻已排版章节的物理总页数样本池 (chapterIndex -> totalPages)
     * @param fontSizeSp 当前排版字号
     * @param lineHeightMultiplier 当前排版行高倍数
     * @param wordCount 全书总字数 (用于无 charCount 时的备用折算)
     * @param totalBytes 全书总字节权重
     * @return 包含 (当前全书物理页码, 全书物理总页数) 的 [Pair]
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
        if (chapters.isEmpty()) return Pair(1, 1)

        val safeFontSize = fontSizeSp.coerceIn(10f, 60f).toDouble()
        val safeLineHeight = lineHeightMultiplier.coerceIn(1.0f, 3.0f).toDouble()
        val priorDensity = BASE_DENSITY_CHARS_PER_PAGE *
            ((BASE_DENSITY_FONT_SIZE_SP / safeFontSize).pow(2.0)) *
            (BASE_DENSITY_LINE_HEIGHT / safeLineHeight)

        var totalSampleWeight = 0L
        var totalSamplePages = 0L

        val mergedSamples = if (totalPagesInChapter > 0 && currentChapterIndex in chapters.indices) {
            chapterPageSamples + (currentChapterIndex to totalPagesInChapter)
        } else {
            chapterPageSamples
        }

        for ((idx, pages) in mergedSamples) {
            val ch = chapters.getOrNull(idx) ?: continue
            if (ch.isCover || pages <= 0) continue
            val weight = resolveChapterWeight(ch, wordCount, totalBytes, chapters.size)
            if (weight >= MIN_DENSITY_SAMPLE_CHARS) {
                totalSampleWeight += weight
                totalSamplePages += pages
            }
        }

        val effectiveDensity = if (totalSamplePages > 0) {
            (totalSampleWeight.toDouble() / totalSamplePages).coerceIn(40.0, 3000.0)
        } else {
            priorDensity.coerceIn(40.0, 3000.0)
        }

        val safeCurrentChapterIndex = currentChapterIndex.coerceIn(0, chapters.size - 1)
        var totalPhysicalPages = 0
        var pagesBeforeCurrentChapter = 0

        for (i in chapters.indices) {
            val ch = chapters[i]
            val actualPages = mergedSamples[i]

            val chapterPages = if (ch.isCover) {
                actualPages?.coerceAtLeast(1) ?: 1
            } else if (actualPages != null && actualPages > 0) {
                actualPages
            } else {
                val weight = resolveChapterWeight(ch, wordCount, totalBytes, chapters.size)
                if (weight < MIN_DENSITY_SAMPLE_CHARS) {
                    1
                } else {
                    (weight / effectiveDensity).roundToInt().coerceAtLeast(1)
                }
            }

            if (i < safeCurrentChapterIndex) {
                pagesBeforeCurrentChapter += chapterPages
            }
            totalPhysicalPages += chapterPages
        }

        totalPhysicalPages = totalPhysicalPages.coerceAtLeast(1)

        val currentChapterEstimatedPages = if (chapters[safeCurrentChapterIndex].isCover) {
            mergedSamples[safeCurrentChapterIndex]?.coerceAtLeast(1) ?: 1
        } else {
            mergedSamples[safeCurrentChapterIndex] ?: run {
                val weight = resolveChapterWeight(chapters[safeCurrentChapterIndex], wordCount, totalBytes, chapters.size)
                if (weight < MIN_DENSITY_SAMPLE_CHARS) 1 else (weight / effectiveDensity).roundToInt().coerceAtLeast(1)
            }
        }

        val inChapterPage = if (totalPagesInChapter > 0) {
            if (currentPageInChapter == 1 && chapterProgress > 0f) {
                ((chapterProgress.coerceIn(0f, 1f) * (totalPagesInChapter - 1)).roundToInt() + 1).coerceIn(1, totalPagesInChapter)
            } else {
                currentPageInChapter.coerceIn(1, totalPagesInChapter)
            }
        } else {
            val prog = chapterProgress.coerceIn(0f, 1f)
            val span = (currentChapterEstimatedPages - 1).coerceAtLeast(0)
            ((prog * span).roundToInt() + 1).coerceIn(1, currentChapterEstimatedPages)
        }

        val currentPhysicalPage = (pagesBeforeCurrentChapter + inChapterPage).coerceIn(1, totalPhysicalPages)

        return Pair(currentPhysicalPage, totalPhysicalPages)
    }

    /**
     * 计算所有章节在全书中的单调递增归一化断点进度表 [0f, 1f]。
     *
     * @param chapters 章节实体列表
     * @param totalBytes 全书总物理字节权重
     * @return 长度为 chapters.size + 1 的单调归一化断点浮点数组
     */
    fun calculateBreakpoints(chapters: List<Chapter>, totalBytes: Long): FloatArray {
        if (chapters.isEmpty() || totalBytes <= 0L) return FloatArray(0)
        val result = FloatArray(chapters.size + 1)
        val hasValidCharCounts = chapters.any { it.charCount > 0L }
        var accumulated = 0L
        var last = 0f
        for (i in chapters.indices) {
            val bp = (accumulated.toDouble() / totalBytes).toFloat().coerceIn(0f, 1.0f)
            val monotonicBp = bp.coerceAtLeast(last)
            result[i] = monotonicBp
            last = monotonicBp
            val weight = if (hasValidCharCounts) {
                chapters[i].charCount.coerceAtLeast(0L)
            } else {
                chapters[i].byteLength.coerceAtLeast(0L)
            }
            accumulated += weight
        }
        result[chapters.size] = 1.0f
        return result
    }

    /**
     * 根据章节规模阶梯抽稀生成滑块轨道上可静态绘制的分割刻度线集合。
     *
     * @param breakpoints 章节端点断点表
     * @param chapterCount 全书总章节数
     * @return 筛选后应当静态绘制的刻度线百分比列表
     */
    fun filterVisibleDividers(breakpoints: FloatArray, chapterCount: Int): List<Float> {
        if (chapterCount <= 1 || breakpoints.isEmpty()) return emptyList()
        return when {
            chapterCount < STATIC_DIVIDER_THRESHOLD_SMALL -> {
                breakpoints.filter { it > 0.005f && it < 0.995f }
            }
            chapterCount <= STATIC_DIVIDER_THRESHOLD_MAX -> {
                val filtered = mutableListOf<Float>()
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
     *
     * @param chapterCount 全书总章节数
     * @return 归一化吸附窗口阈值
     */
    fun calculateSnapThreshold(chapterCount: Int): Float {
        if (chapterCount <= 1) return 0f
        return (0.35f / chapterCount).coerceIn(0.0015f, 0.008f)
    }

    /**
     * 滑块拖动时的章节端点二分吸附判定。
     *
     * @param progress 触摸当前的原始归一化进度 [0f, 1f]
     * @param breakpoints 章节端点断点表
     * @param snapThreshold 吸附窗口物理阈值
     * @return 包含吸附后进度与端点序号的 [SnapResult]
     */
    fun snapProgress(
        progress: Float,
        breakpoints: FloatArray,
        snapThreshold: Float = calculateSnapThreshold((breakpoints.size - 1).coerceAtLeast(1))
    ): SnapResult {
        if (breakpoints.isEmpty()) return SnapResult(progress, null)
        val binaryIndex = breakpoints.binarySearch(progress)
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
                    if (abs(progress - breakpoints[prev]) <= abs(progress - breakpoints[next])) prev else next
                }
                prev >= 0 -> prev
                next < breakpoints.size -> next
                else -> null
            }
        }

        return if (candidateIndex != null && abs(progress - breakpoints[candidateIndex]) <= snapThreshold) {
            SnapResult(
                snappedProgress = breakpoints[candidateIndex],
                snapIndex = candidateIndex
            )
        } else {
            SnapResult(
                snappedProgress = progress,
                snapIndex = null
            )
        }
    }

    /**
     * 根据归一化进度二分精确定位对应章节序号 [0, chapterCount)。
     *
     * @param progress 当前归一化进度
     * @param breakpoints 章节端点断点表
     * @param chapterCount 总章节数量
     * @return 对应的章节索引序号
     */
    fun findChapterIndex(
        progress: Float,
        breakpoints: FloatArray,
        chapterCount: Int
    ): Int {
        if (chapterCount <= 0 || breakpoints.isEmpty()) return 0
        val clampedProgress = progress.coerceIn(0f, 1f)
        val binaryIndex = breakpoints.binarySearch(clampedProgress)
        var index = when {
            binaryIndex >= 0 -> {
                binaryIndex.coerceIn(0, chapterCount - 1)
            }
            else -> {
                val insertionPoint = -binaryIndex - 1
                (insertionPoint - 1).coerceIn(0, chapterCount - 1)
            }
        }

        // 若定位到的章节跨度为 0（0 字节空章节），向右吸附至首个包含有效正文内容的章节
        while (index < chapterCount - 1 && index + 1 < breakpoints.size && breakpoints[index + 1] <= breakpoints[index]) {
            index++
        }
        // 若向右吸附至末尾依然无内容，则向左安全回退至最近的有效内容章节
        while (index > 0 && index + 1 < breakpoints.size && breakpoints[index + 1] <= breakpoints[index]) {
            index--
        }

        return index.coerceIn(0, chapterCount - 1)
    }

    /**
     * 裁决正文渲染的最小起始章节索引（首章为独立封面时正文从第 1 章开始，否则从第 0 章开始）。
     *
     * @param chapters 章节实体列表
     * @return 渲染正文的最小章节索引（0 或 1）
     */
    fun resolveMinChapterIndex(chapters: List<Chapter>): Int {
        val firstChapter = chapters.firstOrNull()
        val isFirstCover = firstChapter?.isCover == true && chapters.size > 1
        return if (isFirstCover) 1 else 0
    }

    /**
     * 构建离散富文本块的累加字符偏移量表（前缀和）。
     *
     * @param lengths 各块的字符长度列表
     * @return 长度为 lengths.size + 1 的偏移量数组，以 0 起始
     */
    fun buildCumulativeOffsets(lengths: List<Int>): IntArray {
        val offsets = IntArray(lengths.size + 1)
        for (i in lengths.indices) {
            offsets[i + 1] = offsets[i] + lengths[i].coerceAtLeast(0)
        }
        return offsets
    }

    /**
     * 基于字符偏移量在累加偏移表中二分查找对应的块索引。
     *
     * @param offsets 前缀和偏移量数组
     * @param targetOffset 目标字符偏移
     * @return 命中的块索引序号
     */
    fun findIndexByOffset(offsets: IntArray, targetOffset: Int): Int {
        if (offsets.size <= 1) return 0
        val maxIndex = offsets.size - 2
        if (targetOffset >= Int.MAX_VALUE) return maxIndex
        if (targetOffset <= 0) return 0
        val binaryIndex = offsets.binarySearch(targetOffset)
        return when {
            binaryIndex >= 0 -> binaryIndex.coerceIn(0, maxIndex)
            else -> {
                val insertionPoint = -binaryIndex - 1
                (insertionPoint - 1).coerceIn(0, maxIndex)
            }
        }
    }

    /**
     * 统一裁决跳转或恢复进度时的目标项索引（兼容末尾哨兵、相对进度与字符偏移二分查找）。
     *
     * @param itemCount 章节内的总项目数（块数或页数）
     * @param initialCharOffset 初始恢复的字符偏移量
     * @param initialChapterProgress 初始章节内相对进度 [0f, 1f]
     * @param offsetFinder 依据字符偏移量计算块索引的映射委托函数
     * @return 经过边界校验的目标项目索引 [0, itemCount)
     */
    fun resolveTargetIndex(
        itemCount: Int,
        initialCharOffset: Int,
        initialChapterProgress: Float,
        offsetFinder: (Int) -> Int
    ): Int {
        if (itemCount <= 0) return 0
        val maxIndex = itemCount - 1
        return when {
            initialCharOffset == Int.MAX_VALUE -> maxIndex
            initialChapterProgress > 0f -> (initialChapterProgress * maxIndex).roundToInt().coerceIn(0, maxIndex)
            initialCharOffset > 0 -> offsetFinder(initialCharOffset).coerceIn(0, maxIndex)
            else -> 0
        }
    }

    /**
     * 计算平滑柔性磁吸势能映射（三次平滑衰减模型）。
     *
     * 消除死区锁定（导数处处严格大于 0），在断点附近施加向心引力，手指移出阈值时平滑脱离。
     *
     * @param rawProgress 原始触摸归一化进度 [0f, 1f]
     * @param breakpoints 章节端点归一化列表
     * @param chapterCount 总章节数
     * @return 包含修正后的连续进度与磁吸状态的计算结果 [MagneticDetentResult]
     */
    fun calculateMagneticDetent(
        rawProgress: Float,
        breakpoints: FloatArray,
        chapterCount: Int
    ): MagneticDetentResult {
        if (breakpoints.isEmpty() || chapterCount <= 0) {
            return MagneticDetentResult(
                magneticProgress = rawProgress,
                nearestBreakpoint = null,
                nearestChapterIndex = null,
                isDetented = false,
                detentIntensity = 0f
            )
        }

        val clampedProgress = rawProgress.coerceIn(0f, 1f)
        val curIdx = findChapterIndex(clampedProgress, breakpoints, chapterCount)
        val startBp = breakpoints.getOrElse(curIdx) { 0f }
        val endBp = breakpoints.getOrElse(curIdx + 1) { 1f }
        val chapterSpan = (endBp - startBp).coerceAtLeast(0.00001f)

        val defaultThreshold = calculateSnapThreshold(chapterCount)
        val effectiveThreshold = minOf(defaultThreshold, chapterSpan * 0.40f)

        val distToStart = abs(clampedProgress - startBp)
        val distToEnd = abs(clampedProgress - endBp)
        val (nearestBp, nearestIndex, minDist) = if (distToStart <= distToEnd) {
            Triple(startBp, curIdx, distToStart)
        } else {
            Triple(endBp, curIdx + 1, distToEnd)
        }

        if (minDist > effectiveThreshold || effectiveThreshold <= 0.000001f) {
            return MagneticDetentResult(
                magneticProgress = clampedProgress,
                nearestBreakpoint = null,
                nearestChapterIndex = null,
                isDetented = false,
                detentIntensity = 0f
            )
        }

        val normalizedDistance = (minDist / effectiveThreshold).coerceIn(0f, 1f)
        val intensity = (1f - normalizedDistance * normalizedDistance) * (1f - normalizedDistance * normalizedDistance)
        val pullStrength = intensity * 0.60f

        val delta = clampedProgress - nearestBp
        val adjustedDelta = delta * (1f - pullStrength)
        val magneticProgress = (nearestBp + adjustedDelta).coerceIn(0f, 1f)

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
     *
     * @param dividerPercent 当前刻度线所在的归一化进度 [0f, 1f]
     * @param thumbPercent 当前滑块手柄所在的归一化进度 [0f, 1f]
     * @param proximityRadius 物理影响半径百分比
     * @return 包含高度、宽度、圆角与透明度放大因子的 [DividerMetrics]
     */
    fun calculateDividerMetrics(
        dividerPercent: Float,
        thumbPercent: Float,
        proximityRadius: Float = DEFAULT_PROXIMITY_RADIUS
    ): DividerMetrics {
        val distance = abs(dividerPercent - thumbPercent)
        if (distance >= proximityRadius || proximityRadius <= 0.00001f) {
            return DividerMetrics(
                heightMultiplier = 1.0f,
                widthMultiplier = 1.0f,
                cornerRadiusFactor = 1.0f,
                alphaMultiplier = 0.45f,
                isFocused = false
            )
        }

        val normalizedDist = (distance / proximityRadius).coerceIn(0f, 1f)
        val falloff = kotlin.math.cos(normalizedDist * (Math.PI.toFloat() / 2f))
        val factor = falloff * falloff

        return DividerMetrics(
            heightMultiplier = 1.0f + 1.80f * factor,
            widthMultiplier = 1.0f + 1.00f * factor,
            cornerRadiusFactor = 1.0f + 1.00f * factor,
            alphaMultiplier = 0.45f + 0.55f * factor,
            isFocused = factor > 0.40f
        )
    }

    /**
     * 计算刻度线临近手柄时的动态物理放大系数（基于区间长度比例模型）。
     *
     * @param dividerPercent 当前刻度线所在的归一化进度 [0f, 1f]
     * @param thumbPercent 当前滑块手柄所在的归一化进度 [0f, 1f]
     * @param breakpoints 章节端点列表
     * @param intervalFraction 触发变形的区间比例
     * @param minProximityRadius 最小保底物理影响半径
     * @return 动态放大的形态度量 [DividerMetrics]
     */
    fun calculateDividerMetrics(
        dividerPercent: Float,
        thumbPercent: Float,
        breakpoints: FloatArray,
        intervalFraction: Float = DEFAULT_INTERVAL_FRACTION,
        minProximityRadius: Float = MIN_PROXIMITY_RADIUS
    ): DividerMetrics {
        val proximityRadius = resolveProximityRadius(dividerPercent, thumbPercent, breakpoints, intervalFraction, minProximityRadius)
        return calculateDividerMetrics(dividerPercent, thumbPercent, proximityRadius)
    }

    /**
     * 依据手柄相对于刻度线的位置，动态解析手柄所在章节区间的长度并换算出物理影响半径。
     *
     * @param dividerPercent 刻度线百分比 [0f, 1f]
     * @param thumbPercent 手柄当前百分比 [0f, 1f]
     * @param breakpoints 断点数组
     * @param intervalFraction 影响比例
     * @param minProximityRadius 最小保底半径
     * @return 计算后的物理影响半宽
     */
    fun resolveProximityRadius(
        dividerPercent: Float,
        thumbPercent: Float,
        breakpoints: FloatArray,
        intervalFraction: Float = DEFAULT_INTERVAL_FRACTION,
        minProximityRadius: Float = MIN_PROXIMITY_RADIUS
    ): Float {
        if (breakpoints.isEmpty()) return DEFAULT_PROXIMITY_RADIUS

        val binaryIndex = breakpoints.binarySearch(dividerPercent)
        val dividerIndex = if (binaryIndex >= 0) {
            var i = binaryIndex
            while (i > 0 && breakpoints[i - 1] == breakpoints[i]) i--
            i
        } else {
            val insertionPoint = -binaryIndex - 1
            (insertionPoint - 1).coerceIn(0, breakpoints.size - 1)
        }

        val intervalLength = if (thumbPercent <= dividerPercent) {
            val leftBp = if (dividerIndex > 0) breakpoints[dividerIndex - 1] else 0f
            (dividerPercent - leftBp).coerceAtLeast(0f)
        } else {
            val rightBp = if (dividerIndex < breakpoints.size - 1) breakpoints[dividerIndex + 1] else 1f
            (rightBp - dividerPercent).coerceAtLeast(0f)
        }

        val dynamicRadius = if (intervalLength > 0.0001f) {
            intervalLength * intervalFraction
        } else {
            DEFAULT_PROXIMITY_RADIUS
        }

        return dynamicRadius.coerceAtLeast(minProximityRadius)
    }

    /**
     * 解析当前视口应当绘制的可见刻度线集合（当大章节全局抽稀为空时，在拖动中动态提供临近局部的刻度线）。
     *
     * @param currentProgress 当前拖动进度
     * @param staticDividers 全局预计算的静态抽稀刻度线
     * @param breakpoints 章节端点断点表
     * @param chapterCount 总章节数量
     * @param isDragging 当前是否处于滑块拖拽交互中
     * @return 当前帧应当绘制的刻度线百分比列表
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
        val curIdx = findChapterIndex(currentProgress, breakpoints, chapterCount)
        val startIdx = (curIdx - 2).coerceAtLeast(1)
        val endIdx = (curIdx + 3).coerceAtMost(breakpoints.size - 2)
        if (startIdx > endIdx) return emptyList()

        val activeList = mutableListOf<Float>()
        for (i in startIdx..endIdx) {
            val bp = breakpoints[i]
            if (bp > 0.005f && bp < 0.995f) {
                activeList.add(bp)
            }
        }
        return activeList
    }
}
