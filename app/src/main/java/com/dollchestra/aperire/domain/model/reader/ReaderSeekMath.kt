package com.dollchestra.aperire.domain.model.reader

import com.dollchestra.aperire.domain.model.Chapter
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 跳转目标定位结果
 */
data class SeekTarget(
    val chapterIndex: Int,
    val chapterProgress: Float
)

/**
 * 进度吸附定位结果
 */
data class SnapResult(
    val snappedProgress: Float,
    val snapIndex: Int?
)

/**
 * 磁吸物理势能纯计算结果
 */
data class MagneticDetentResult(
    val magneticProgress: Float,
    val nearestBreakpoint: Float?,
    val nearestChapterIndex: Int?,
    val isDetented: Boolean,
    val detentIntensity: Float
)

/**
 * 刻度线动态几何形态度量纯计算结果
 */
data class DividerMetrics(
    val heightMultiplier: Float,
    val widthMultiplier: Float,
    val cornerRadiusFactor: Float,
    val alphaMultiplier: Float,
    val isFocused: Boolean
)

/**
 * 阅读进度与跨章节寻址数学计算器 (SSOT)
 *
 * 统一管理全书绝对字节进度、章节内相对进度、页码进度换算及跨章节二分寻址：
 * 1. calculateChapterProgress: 将当前离散页码转换为章节内相对进度 [0f, 1f]
 * 2. calculateGlobalProgress: 基于章节字节偏移表与章节内相对进度计算全书全局进度百分比 [0f, 1f]
 * 3. seekToGlobalProgress: 基于全书进度百分比进行二分搜索定位目标章节及章节内相对进度
 * 4. calculateStandardPages: 基于全书字数/字节数计算出版规范标准页码 (当前页 / 总页数)
 * 5. calculateBreakpoints: 计算章节在全书中的归一化断点进度表 [0f, 1f]
 * 6. filterVisibleDividers: 根据章节规模阶梯抽稀生成可绘制的分割刻度线
 * 7. snapProgress: 滑块拖动时的章节端点二分吸附判定
 * 8. findChapterIndex: 根据归一化进度二分定位对应章节索引
 *
 * 保持 100% 纯 Kotlin，严禁引入 Android 平台依赖。
 */
object ReaderSeekMath {

    fun calculateChapterProgress(currentPage: Int, totalPages: Int): Float {
        if (totalPages <= 0) return 0f
        if (totalPages == 1) return 1.0f
        return ((currentPage - 1).toFloat() / (totalPages - 1)).coerceIn(0f, 1f)
    }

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
        val readBytes = prevBytes + (currentChapterBytes * chapterProgress.coerceIn(0f, 1f)).toLong()
        return (readBytes.toDouble() / totalBytes).toFloat().coerceIn(0f, 1f)
    }

    fun seekToGlobalProgress(
        percent: Float,
        totalBytes: Long,
        chapterByteOffsets: LongArray,
        chaptersCount: Int = (chapterByteOffsets.size - 1).coerceAtLeast(0)
    ): SeekTarget? {
        if (chaptersCount <= 0 || chapterByteOffsets.size <= 1) return null

        val clampedPercent = percent.coerceIn(0f, 1f)
        val targetByte = (clampedPercent.toDouble() * totalBytes).toLong()
        val binaryIndex = chapterByteOffsets.binarySearch(targetByte)
        val targetChapterIndex = when {
            binaryIndex >= 0 -> {
                var i = binaryIndex
                while (i > 0 && chapterByteOffsets[i - 1] == chapterByteOffsets[i]) i--
                if (i >= chaptersCount) chaptersCount - 1 else i
            }
            else -> {
                val insertionPoint = -binaryIndex - 1
                (insertionPoint - 1).coerceIn(0, chaptersCount - 1)
            }
        }
        val safeIndex = targetChapterIndex.coerceIn(0, chapterByteOffsets.size - 2)
        val chStartByte = chapterByteOffsets[safeIndex]
        val chEndByte = chapterByteOffsets[safeIndex + 1]
        val chBytes = (chEndByte - chStartByte).coerceAtLeast(0L)
        val targetChapterProg = if (chBytes > 0) {
            ((targetByte - chStartByte).toDouble() / chBytes).toFloat().coerceIn(0f, 1f)
        } else 0f

        return SeekTarget(
            chapterIndex = safeIndex,
            chapterProgress = targetChapterProg
        )
    }

    fun calculateStandardPages(
        globalProgress: Float,
        wordCount: Long,
        totalBytes: Long,
        charsPerPage: Int
    ): Pair<Int, Int> {
        val effectiveWordCount = if (wordCount > 0L) {
            wordCount
        } else {
            (totalBytes / 2L).coerceAtLeast(1L)
        }
        val safeCharsPerPage = charsPerPage.coerceAtLeast(100)
        val totalStandardPages = ((effectiveWordCount + safeCharsPerPage - 1) / safeCharsPerPage).toInt().coerceAtLeast(1)
        val currentStandardPage = ((globalProgress.coerceIn(0f, 1f) * totalStandardPages).toInt() + 1).coerceIn(1, totalStandardPages)
        return Pair(currentStandardPage, totalStandardPages)
    }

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

    fun filterVisibleDividers(breakpoints: FloatArray, chapterCount: Int): List<Float> {
        if (chapterCount <= 1 || breakpoints.isEmpty()) return emptyList()
        return when {
            chapterCount < 20 -> {
                // 章节数 < 20 时完整绘制所有章节分割线（排除首尾端点）
                breakpoints.filter { it > 0.005f && it < 0.995f }
            }
            chapterCount <= 100 -> {
                // 20 <= 章节数 <= 100 阶梯抽稀：两点之间百分比间隔至少 4%
                val filtered = mutableListOf<Float>()
                var lastAdded = 0f
                for (bp in breakpoints) {
                    if (bp > 0.02f && bp < 0.98f && (bp - lastAdded >= 0.04f)) {
                        filtered.add(bp)
                        lastAdded = bp
                    }
                }
                filtered
            }
            else -> {
                // 超过 100 章不绘制密集细线，保持滑块轨道清爽
                emptyList()
            }
        }
    }

    fun calculateSnapThreshold(chapterCount: Int): Float {
        if (chapterCount <= 1) return 0f
        return (0.35f / chapterCount).coerceIn(0.0015f, 0.008f)
    }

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

    fun findChapterIndex(
        progress: Float,
        breakpoints: FloatArray,
        chapterCount: Int
    ): Int {
        if (chapterCount <= 0 || breakpoints.isEmpty()) return 0
        val binaryIndex = breakpoints.binarySearch(progress)
        return when {
            binaryIndex >= 0 -> {
                var i = binaryIndex
                while (i > 0 && breakpoints[i - 1] == breakpoints[i]) i--
                i.coerceIn(0, chapterCount - 1)
            }
            else -> {
                val insertionPoint = -binaryIndex - 1
                (insertionPoint - 1).coerceIn(0, chapterCount - 1)
            }
        }
    }

    /**
     * 裁决正文渲染的最小起始章节索引：
     * 若第 0 章为独立封面且总章节数大于 1，正文渲染从第 1 章开始；否则从第 0 章开始。
     */
    fun resolveMinChapterIndex(chapters: List<com.dollchestra.aperire.domain.model.Chapter>): Int {
        val firstChapter = chapters.firstOrNull()
        val isFirstCover = firstChapter?.isCover == true && chapters.size > 1
        return if (isFirstCover) 1 else 0
    }

    /**
     * 构建离散块的累加字符偏移量表（以 0 开头，大小为 lengths.size + 1）
     */
    fun buildCumulativeOffsets(lengths: List<Int>): IntArray {
        val offsets = IntArray(lengths.size + 1)
        for (i in lengths.indices) {
            offsets[i + 1] = offsets[i] + lengths[i].coerceAtLeast(0)
        }
        return offsets
    }

    /**
     * 基于字符偏移量在累加偏移表中进行二分查找，定位对应的块索引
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
     * 统一裁决跳转或恢复进度时的目标项索引（兼容最大值末尾定位、相对进度换算与字符偏移二分查找）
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
     * 计算平滑柔性磁吸势能映射 (三次平滑衰减模型)
     *
     * 消除死区锁定（导数处处严格大于 0），在断点附近施加向心引力，手指移出阈值时平滑脱离。
     *
     * @param rawProgress 原始触摸归一化进度 [0f, 1f]
     * @param breakpoints 章节端点归一化列表
     * @param chapterCount 总章节数
     * @return 包含修正后的连续进度与磁吸状态的纯计算结果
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

        // 寻找离当前进度最近的断点（左端点或右端点）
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
        // 柔和三次平滑势能曲线：在中心最高，在边缘平滑衰减到 0
        val intensity = (1f - normalizedDistance * normalizedDistance) * (1f - normalizedDistance * normalizedDistance)
        val pullStrength = intensity * 0.60f // 最大 60% 柔性收拢引力，保留 40% 导数跟手性，绝对不锁死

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
     * 计算刻度线临近手柄时的动态物理放大系数
     *
     * @param dividerPercent 当前刻度线所在的归一化进度 [0f, 1f]
     * @param thumbPercent 当前滑块手柄所在的归一化进度 [0f, 1f]
     * @param proximityRadius 影响物理半径（占轨道的百分比，默认 4.5%）
     */
    fun calculateDividerMetrics(
        dividerPercent: Float,
        thumbPercent: Float,
        proximityRadius: Float = 0.045f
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
        // 余弦平滑衰减包络
        val falloff = kotlin.math.cos(normalizedDist * (Math.PI.toFloat() / 2f))
        val factor = falloff * falloff // [0f, 1f]

        return DividerMetrics(
            heightMultiplier = 1.0f + 1.80f * factor, // 高度最大放大至 2.8x
            widthMultiplier = 1.0f + 1.00f * factor,  // 宽度最大放大至 2.0x
            cornerRadiusFactor = 1.0f + 1.00f * factor,
            alphaMultiplier = 0.45f + 0.55f * factor, // 透明度平滑提升至 100%
            isFocused = factor > 0.40f
        )
    }

    /**
     * 计算刻度线临近手柄时的动态物理放大系数 (基于区间长度比例模型)
     *
     * 在进入相邻章节区间的 1/3 长度时即开始平滑放大形变，并在正对节点时达到峰值。
     *
     * @param dividerPercent 当前刻度线所在的归一化进度 [0f, 1f]
     * @param thumbPercent 当前滑块手柄所在的归一化进度 [0f, 1f]
     * @param breakpoints 章节端点列表
     * @param intervalFraction 触发变形的区间比例（默认 1/3 即 0.333f）
     * @param minProximityRadius 最小保底物理影响半径（默认 1.8%），防止超密小章在物理屏幕上过窄闪烁
     */
    fun calculateDividerMetrics(
        dividerPercent: Float,
        thumbPercent: Float,
        breakpoints: FloatArray,
        intervalFraction: Float = 1f / 3f,
        minProximityRadius: Float = 0.018f
    ): DividerMetrics {
        val proximityRadius = resolveProximityRadius(dividerPercent, thumbPercent, breakpoints, intervalFraction, minProximityRadius)
        return calculateDividerMetrics(dividerPercent, thumbPercent, proximityRadius)
    }

    /**
     * 根据当前手柄处于刻度线左侧还是右侧，动态解析手柄所在区间的长度并换算出 1/3 影响半径
     */
    fun resolveProximityRadius(
        dividerPercent: Float,
        thumbPercent: Float,
        breakpoints: FloatArray,
        intervalFraction: Float = 1f / 3f,
        minProximityRadius: Float = 0.018f
    ): Float {
        if (breakpoints.isEmpty()) return 0.045f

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
            // 手柄在刻度线左侧（由左向右接近该断点）：取左侧章节区间的物理跨度
            val leftBp = if (dividerIndex > 0) breakpoints[dividerIndex - 1] else 0f
            (dividerPercent - leftBp).coerceAtLeast(0f)
        } else {
            // 手柄在刻度线右侧（由断点向右离开该断点）：取右侧章节区间的物理跨度
            val rightBp = if (dividerIndex < breakpoints.size - 1) breakpoints[dividerIndex + 1] else 1f
            (rightBp - dividerPercent).coerceAtLeast(0f)
        }

        val dynamicRadius = if (intervalLength > 0.0001f) {
            intervalLength * intervalFraction
        } else {
            0.045f
        }

        return dynamicRadius.coerceAtLeast(minProximityRadius)
    }

    /**
     * 解析当前视口应当绘制的可见刻度线集合
     * 当全书章节较多（例如 >100 章）而全局静态抽稀为空时，在拖动中动态提供手柄临近章节的局部刻度线。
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

