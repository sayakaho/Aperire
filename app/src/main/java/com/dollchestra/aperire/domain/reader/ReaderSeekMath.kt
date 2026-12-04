package com.dollchestra.aperire.domain.reader

import com.dollchestra.aperire.domain.book.Chapter
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class SeekTarget(
    val chapterIndex: Int,
    val chapterProgress: Float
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
 * 滑块轨道上的章节断点刻度项，预计算左右两侧章节区间的动态影响半径，使绘制期形变计算达到 O(1) 零搜索开销。
 */
data class SeekDivider(
    val percent: Float,
    val leftRadius: Float,
    val rightRadius: Float
)

data class LocalWindowScrubState(
    val windowStartChapter: Float,
    val thumbFraction: Float,
    val chapterPos: Float,
    val focusedChapterIndex: Int
)

/**
 * 全书章节权重前缀和、归一化断点标尺与可见刻度的不可变聚合模型。
 */
data class BookSeekRuler(
    val chapterOffsets: LongArray,
    val totalWeight: Long,
    val breakpoints: FloatArray,
    val staticDividers: List<Float>
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BookSeekRuler) return false
        return totalWeight == other.totalWeight &&
            chapterOffsets.contentEquals(other.chapterOffsets) &&
            breakpoints.contentEquals(other.breakpoints) &&
            staticDividers == other.staticDividers
    }

    override fun hashCode(): Int {
        var result = chapterOffsets.contentHashCode()
        result = 31 * result + totalWeight.hashCode()
        result = 31 * result + breakpoints.contentHashCode()
        result = 31 * result + staticDividers.hashCode()
        return result
    }
}

/**
 * 阅读进度、标准页码与跨章节寻址数学引擎。
 */
object ReaderSeekMath {

    internal const val STATIC_DIVIDER_THRESHOLD_SMALL: Int = 20
    internal const val DENSE_CHAPTER_SCRUB_THRESHOLD: Int = 60
    internal const val STATIC_DIVIDER_THRESHOLD_MAX: Int = DENSE_CHAPTER_SCRUB_THRESHOLD - 1
    internal const val LOCAL_WINDOW_CHAPTERS: Float = 12f
    internal const val EDGE_PUSH_ZONE_FRACTION: Float = 0.12f
    internal const val EDGE_PUSH_MIN_SPEED_CHAPTERS_PER_SEC: Float = 5f
    internal const val EDGE_PUSH_MAX_SPEED_FLOOR: Float = 48f
    internal const val EDGE_PUSH_MAX_SPEED_CEILING: Float = 140f
    internal const val EDGE_PUSH_ACCEL_SECONDS: Float = 2.0f
    internal const val FAST_SCRUB_SPEED_THRESHOLD: Float = 12f
    internal const val MIN_DIVIDER_SPACING_PERCENT: Float = 0.04f
    internal const val DIVIDER_EDGE_PADDING_PERCENT: Float = 0.02f
    internal const val DEFAULT_PROXIMITY_RADIUS: Float = 0.045f
    internal const val DEFAULT_INTERVAL_FRACTION: Float = 1f / 3f
    internal const val MIN_PROXIMITY_RADIUS: Float = 0.018f
    internal const val EPSILON: Float = 1e-5f

    private const val MIN_STANDARD_PAGE_CHARS: Int = 100
    private const val NON_TEXT_MIN_BOOK_DIVISOR: Long = 200L
    private const val NON_TEXT_MAX_BOOK_DIVISOR: Long = 50L
    private const val MAX_NON_TEXT_FLOOR_WEIGHT: Long = 1_200L
    private const val MAX_NON_TEXT_CHAPTER_WEIGHT: Long = 3_000L
    private const val EDGE_DIVIDER_GUARD_PERCENT: Float = 0.005f
    private const val SNAP_SENSITIVITY_BASE: Float = 0.35f
    private const val MIN_SNAP_THRESHOLD: Float = 0.0015f
    private const val MAX_SNAP_THRESHOLD: Float = 0.008f

    private const val MAX_DETENT_SPAN_FRACTION: Float = 0.40f
    private const val MAX_MAGNETIC_PULL_STRENGTH: Float = 0.65f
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
     * 基于全书总字数、阅读进度与标准页字数在 O(1) 内计算 `(currentStandardPage, totalStandardPages)`。
     */
    fun calculateStandardPages(
        totalWords: Long,
        progressPercent: Float,
        charsPerPage: Int
    ): Pair<Int, Int> {
        val safeCharsPerPage = charsPerPage.coerceAtLeast(MIN_STANDARD_PAGE_CHARS)
        if (totalWords <= 0L) return 1 to 1
        val totalPages = ((totalWords + safeCharsPerPage - 1L) / safeCharsPerPage).toInt().coerceAtLeast(1)
        val safeProgress = progressPercent.sanitizeIn(0f, 1f)
        val readWords = (totalWords.toDouble() * safeProgress.toDouble()).toLong()
        val currentPage = ((readWords / safeCharsPerPage).toInt() + 1).coerceIn(1, totalPages)
        return currentPage to totalPages
    }

    /**
     * 单遍构建全书章节权重前缀和数组（长度为 `chapters.size + 1`）与全书总权重。
     * 优先使用导入期统计的 [Chapter.charCount]；全书存在字数时，对有实际内容的无字数章节
     * （封面、纯插图页）按其 [Chapter.byteLength] 与全书体量赋予受控等效权重，防止断点坍缩为零跨度；
     * 全书无字数时回退 [Chapter.byteLength]。
     */
    fun calculateOffsets(chapters: List<Chapter>): Pair<LongArray, Long> {
        if (chapters.isEmpty()) return Pair(LongArray(0), 1L)
        val offsets = LongArray(chapters.size + 1)
        var totalChars = 0L
        for (ch in chapters) {
            if (ch.charCount > 0L) {
                totalChars = if (Long.MAX_VALUE - totalChars < ch.charCount) Long.MAX_VALUE else totalChars + ch.charCount
            }
        }
        val hasAnyCharCount = totalChars > 0L
        val nonTextFloor = if (hasAnyCharCount) {
            (totalChars / NON_TEXT_MIN_BOOK_DIVISOR).coerceIn(1L, MAX_NON_TEXT_FLOOR_WEIGHT)
        } else {
            0L
        }
        val nonTextCap = if (hasAnyCharCount) {
            (totalChars / NON_TEXT_MAX_BOOK_DIVISOR).coerceIn(nonTextFloor, MAX_NON_TEXT_CHAPTER_WEIGHT)
        } else {
            0L
        }

        var accumulated = 0L
        for (i in chapters.indices) {
            val ch = chapters[i]
            val weight = when {
                hasAnyCharCount && ch.charCount > 0L -> ch.charCount
                hasAnyCharCount && (ch.byteLength > 0L || ch.isCover) -> ch.byteLength.coerceIn(nonTextFloor, nonTextCap)
                hasAnyCharCount -> 0L
                else -> ch.byteLength.coerceAtLeast(0L)
            }
            accumulated = if (Long.MAX_VALUE - accumulated < weight) Long.MAX_VALUE else accumulated + weight
            offsets[i + 1] = accumulated
        }
        return Pair(offsets, accumulated.coerceAtLeast(1L))
    }

    fun buildSeekRuler(chapters: List<Chapter>): BookSeekRuler {
        val (offsets, totalWeight) = calculateOffsets(chapters)
        val breakpoints = calculateBreakpoints(offsets, totalWeight)
        val dividers = filterVisibleDividers(breakpoints, chapters.size)
        return BookSeekRuler(
            chapterOffsets = offsets,
            totalWeight = totalWeight,
            breakpoints = breakpoints,
            staticDividers = dividers
        )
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
        val clampedProgress = chapterProgress.sanitizeIn(0f, 1f)
        val exactReadBytes = prevBytes.toDouble() + currentChapterBytes.toDouble() * clampedProgress.toDouble()
        return (exactReadBytes / totalBytes.toDouble()).toFloat().sanitizeIn(0f, 1f)
    }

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
        if (clampedPercent > EPSILON && targetChapterIndex + 1 < effectiveChaptersCount && safeTotalBytes > 0L) {
            val currBp = (chapterByteOffsets[targetChapterIndex].toDouble() / safeTotalBytes.toDouble()).toFloat()
            val nextBp = (chapterByteOffsets[targetChapterIndex + 1].toDouble() / safeTotalBytes.toDouble()).toFloat()
            val distToNext = abs(clampedPercent - nextBp)
            if (nextBp > currBp && distToNext <= EPSILON && distToNext < abs(clampedPercent - currBp)) {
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

        return SeekTarget(chapterIndex = safeIndex, chapterProgress = targetChapterProg)
    }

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

    fun calculateSnapThreshold(chapterCount: Int): Float {
        if (chapterCount <= 1) return 0f
        return (SNAP_SENSITIVITY_BASE / chapterCount).coerceIn(MIN_SNAP_THRESHOLD, MAX_SNAP_THRESHOLD)
    }

    fun findChapterIndex(
        progress: Float,
        breakpoints: FloatArray,
        chapterCount: Int
    ): Int {
        if (chapterCount <= 0 || breakpoints.isEmpty()) return 0
        val clampedProgress = progress.sanitizeIn(0f, 1f)

        var low = 0
        val maxIndex = minOf(chapterCount - 1, breakpoints.size - 1)
        var high = maxIndex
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
        if (clampedProgress > EPSILON && index < maxIndex) {
            val currBp = breakpoints[index]
            val nextBp = breakpoints[index + 1]
            val distToNext = abs(clampedProgress - nextBp)
            if (nextBp > currBp && distToNext <= EPSILON && distToNext < abs(clampedProgress - currBp)) {
                index += 1
            }
        }

        return resolveNonEmptyChapterIndex(index, chapterCount) { idx ->
            idx + 1 < breakpoints.size && breakpoints[idx + 1] <= breakpoints[idx]
        }
    }

    fun resolveMinChapterIndex(chapters: List<Chapter>): Int {
        val firstChapter = chapters.firstOrNull()
        return if (firstChapter?.isCover == true && chapters.size > 1) 1 else 0
    }

    fun calculateMagneticDetent(
        rawProgress: Float,
        breakpoints: FloatArray,
        chapterCount: Int
    ): MagneticDetentResult {
        val safeRaw = rawProgress.sanitizeIn(0f, 1f)
        if (breakpoints.isEmpty() || chapterCount <= 0) {
            return MagneticDetentResult(safeRaw, null, null, false, 0f)
        }

        val curIdx = findChapterIndex(safeRaw, breakpoints, chapterCount)
        val startBp = breakpoints.getOrElse(curIdx) { 0f }
        val endBp = breakpoints.getOrElse(curIdx + 1) { 1f }
        val chapterSpan = (endBp - startBp).coerceAtLeast(MIN_CHAPTER_SPAN)

        val effectiveThreshold = minOf(calculateSnapThreshold(chapterCount), chapterSpan * MAX_DETENT_SPAN_FRACTION)
        val distToStart = abs(safeRaw - startBp)
        val distToEnd = abs(safeRaw - endBp)
        val isStartCloser = distToStart <= distToEnd
        val nearestBp = if (isStartCloser) startBp else endBp
        val rawNearestIdx = if (isStartCloser) curIdx else curIdx + 1
        val minDist = if (isStartCloser) distToStart else distToEnd

        if (minDist > effectiveThreshold || effectiveThreshold <= MIN_EFFECTIVE_THRESHOLD) {
            return MagneticDetentResult(safeRaw, null, null, false, 0f)
        }

        val nearestIndex = if (rawNearestIdx < chapterCount) {
            resolveNonEmptyChapterIndex(rawNearestIdx, chapterCount) { idx ->
                idx + 1 < breakpoints.size && breakpoints[idx + 1] <= breakpoints[idx]
            }
        } else {
            (chapterCount - 1).coerceAtLeast(0)
        }

        val normalizedDistance = (minDist / effectiveThreshold).sanitizeIn(0f, 1f)
        val oneMinusSq = 1f - normalizedDistance * normalizedDistance
        val intensity = oneMinusSq * oneMinusSq
        val adjustedDelta = (safeRaw - nearestBp) * (1f - intensity * MAX_MAGNETIC_PULL_STRENGTH)

        return MagneticDetentResult(
            magneticProgress = (nearestBp + adjustedDelta).sanitizeIn(0f, 1f),
            nearestBreakpoint = nearestBp,
            nearestChapterIndex = nearestIndex,
            isDetented = true,
            detentIntensity = intensity
        )
    }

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

    fun calculateDividerMetrics(divider: SeekDivider, thumbPercent: Float): DividerMetrics {
        val safeThumb = thumbPercent.sanitizeIn(0f, 1f)
        val radius = if (safeThumb <= divider.percent) divider.leftRadius else divider.rightRadius
        return calculateDividerMetrics(divider.percent, safeThumb, radius)
    }

    fun resolveDividerRadii(
        dividerPercent: Float,
        breakpoints: FloatArray,
        intervalFraction: Float = DEFAULT_INTERVAL_FRACTION,
        minProximityRadius: Float = MIN_PROXIMITY_RADIUS
    ): Pair<Float, Float> {
        val safeMinRadius = minProximityRadius.sanitizeIn(0f, 1f, MIN_PROXIMITY_RADIUS)
        val defaultRadius = DEFAULT_PROXIMITY_RADIUS.coerceAtLeast(safeMinRadius)
        if (breakpoints.isEmpty()) return defaultRadius to defaultRadius

        val safeDivider = dividerPercent.sanitizeIn(0f, 1f)
        val safeFraction = intervalFraction.sanitizeIn(0f, 1f, DEFAULT_INTERVAL_FRACTION)

        val bIndex = breakpoints.binarySearch(safeDivider)
        val anchorIndex = if (bIndex >= 0) bIndex else (-bIndex - 1)

        var leftIdx = (anchorIndex - 1).coerceAtLeast(0)
        while (leftIdx > 0 && breakpoints[leftIdx] >= safeDivider - EPSILON) leftIdx--
        val leftBp = if (leftIdx in breakpoints.indices && breakpoints[leftIdx] < safeDivider - EPSILON) {
            breakpoints[leftIdx]
        } else {
            0f
        }
        val leftSpan = (safeDivider - leftBp).coerceAtLeast(0f)
        val leftRadius = if (leftSpan > MIN_CHAPTER_SPAN * 10f) {
            (leftSpan * safeFraction).coerceAtLeast(safeMinRadius)
        } else {
            defaultRadius
        }

        var rightIdx = anchorIndex.coerceAtMost(breakpoints.size - 1)
        while (rightIdx < breakpoints.size - 1 && breakpoints[rightIdx] <= safeDivider + EPSILON) rightIdx++
        val rightBp = if (rightIdx in breakpoints.indices && breakpoints[rightIdx] > safeDivider + EPSILON) {
            breakpoints[rightIdx]
        } else {
            1f
        }
        val rightSpan = (rightBp - safeDivider).coerceAtLeast(0f)
        val rightRadius = if (rightSpan > MIN_CHAPTER_SPAN * 10f) {
            (rightSpan * safeFraction).coerceAtLeast(safeMinRadius)
        } else {
            defaultRadius
        }

        return leftRadius to rightRadius
    }

    fun resolveActiveDividers(
        currentProgress: Float,
        staticDividers: List<Float>,
        breakpoints: FloatArray,
        chapterCount: Int,
        isDragging: Boolean
    ): List<Float> {
        if (staticDividers.isNotEmpty()) return staticDividers
        if (!isDragging || breakpoints.isEmpty() || chapterCount <= 0) return emptyList()

        val curIdx = findChapterIndex(currentProgress.sanitizeIn(0f, 1f), breakpoints, chapterCount)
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

    fun buildSeekDividers(dividerPercents: List<Float>, breakpoints: FloatArray): List<SeekDivider> {
        if (dividerPercents.isEmpty()) return emptyList()
        return dividerPercents.map { percent ->
            val (leftRadius, rightRadius) = resolveDividerRadii(percent, breakpoints)
            SeekDivider(percent = percent, leftRadius = leftRadius, rightRadius = rightRadius)
        }
    }

    fun isDenseChapterBook(chapterCount: Int): Boolean =
        chapterCount >= DENSE_CHAPTER_SCRUB_THRESHOLD

    fun initLocalWindowScrub(
        anchorThumbFraction: Float,
        anchorChapterIndex: Int,
        chapterCount: Int
    ): LocalWindowScrubState {
        val safeThumb = anchorThumbFraction.sanitizeIn(0f, 1f)
        val maxIdx = (chapterCount - 1).coerceAtLeast(0)
        val clampedChapter = anchorChapterIndex.coerceIn(0, maxIdx)
        val chapterPos = clampedChapter.toFloat()
        val windowStart = chapterPos - safeThumb * LOCAL_WINDOW_CHAPTERS
        return LocalWindowScrubState(
            windowStartChapter = windowStart,
            thumbFraction = safeThumb,
            chapterPos = chapterPos,
            focusedChapterIndex = clampedChapter
        )
    }

    fun updateLocalWindowThumb(
        current: LocalWindowScrubState,
        newThumbFraction: Float,
        chapterCount: Int
    ): LocalWindowScrubState {
        val safeThumb = newThumbFraction.sanitizeIn(0f, 1f)
        val maxPos = (chapterCount - 1).coerceAtLeast(0).toFloat()
        val rawPos = current.windowStartChapter + safeThumb * LOCAL_WINDOW_CHAPTERS
        val clampedPos = rawPos.coerceIn(0f, maxPos)
        // 抵近首尾章节时同步钳位窗口基准，确保回拉手柄瞬间零死区响应。
        val adjustedWindowStart = if (rawPos != clampedPos) {
            clampedPos - safeThumb * LOCAL_WINDOW_CHAPTERS
        } else {
            current.windowStartChapter
        }
        return LocalWindowScrubState(
            windowStartChapter = adjustedWindowStart,
            thumbFraction = safeThumb,
            chapterPos = clampedPos,
            focusedChapterIndex = clampedPos.roundToInt().coerceIn(0, maxPos.toInt())
        )
    }

    fun computeEdgePushDirection(
        thumbFraction: Float,
        chapterPos: Float,
        chapterCount: Int
    ): Int {
        if (chapterCount <= 1) return 0
        val safeThumb = thumbFraction.sanitizeIn(0f, 1f)
        val maxPos = (chapterCount - 1).toFloat()
        return when {
            safeThumb >= 1f - EDGE_PUSH_ZONE_FRACTION && chapterPos < maxPos - EPSILON -> 1
            safeThumb <= EDGE_PUSH_ZONE_FRACTION && chapterPos > EPSILON -> -1
            else -> 0
        }
    }

    fun computeEdgePushSpeed(
        thumbFraction: Float,
        holdDurationSeconds: Float,
        chapterCount: Int
    ): Float {
        val safeThumb = thumbFraction.sanitizeIn(0f, 1f)
        val depth = when {
            safeThumb >= 1f - EDGE_PUSH_ZONE_FRACTION ->
                ((safeThumb - (1f - EDGE_PUSH_ZONE_FRACTION)) / EDGE_PUSH_ZONE_FRACTION).coerceIn(0f, 1f)
            safeThumb <= EDGE_PUSH_ZONE_FRACTION ->
                ((EDGE_PUSH_ZONE_FRACTION - safeThumb) / EDGE_PUSH_ZONE_FRACTION).coerceIn(0f, 1f)
            else -> 0f
        }
        if (depth <= 0f) return 0f
        val safeHold = holdDurationSeconds.sanitizeIn(0f, 60f)
        val ramp = (safeHold / EDGE_PUSH_ACCEL_SECONDS).coerceIn(0f, 1f)
        val easedRamp = ramp * ramp
        val maxSpeed = (chapterCount * 0.12f).coerceIn(EDGE_PUSH_MAX_SPEED_FLOOR, EDGE_PUSH_MAX_SPEED_CEILING)
        val depthScale = 0.35f + 0.65f * depth
        return (EDGE_PUSH_MIN_SPEED_CHAPTERS_PER_SEC + (maxSpeed - EDGE_PUSH_MIN_SPEED_CHAPTERS_PER_SEC) * easedRamp) *
            depthScale
    }

    fun advanceLocalWindowEdgePush(
        current: LocalWindowScrubState,
        deltaSeconds: Float,
        holdDurationSeconds: Float,
        chapterCount: Int
    ): Pair<LocalWindowScrubState, Float> {
        val direction = computeEdgePushDirection(current.thumbFraction, current.chapterPos, chapterCount)
        if (direction == 0 || deltaSeconds <= 0f || !deltaSeconds.isFinite()) {
            return current to 0f
        }
        val speed = computeEdgePushSpeed(current.thumbFraction, holdDurationSeconds, chapterCount)
        if (speed <= 0f) return current to 0f
        val maxPos = (chapterCount - 1).coerceAtLeast(0).toFloat()
        val deltaChapters = direction * speed * deltaSeconds.coerceAtMost(0.1f)
        val nextPos = (current.chapterPos + deltaChapters).coerceIn(0f, maxPos)
        val nextWindowStart = nextPos - current.thumbFraction * LOCAL_WINDOW_CHAPTERS
        val nextState = LocalWindowScrubState(
            windowStartChapter = nextWindowStart,
            thumbFraction = current.thumbFraction,
            chapterPos = nextPos,
            focusedChapterIndex = nextPos.roundToInt().coerceIn(0, maxPos.toInt())
        )
        return nextState to speed
    }

    fun buildLocalWindowSeekDividers(
        windowStartChapter: Float,
        chapterCount: Int
    ): List<SeekDivider> {
        if (chapterCount <= 1 || !windowStartChapter.isFinite()) return emptyList()
        val span = LOCAL_WINDOW_CHAPTERS
        val minIndex = kotlin.math.ceil(windowStartChapter + DIVIDER_EDGE_PADDING_PERCENT * span)
            .toInt()
            .coerceAtLeast(1)
        val maxIndex = kotlin.math.floor(windowStartChapter + (1f - DIVIDER_EDGE_PADDING_PERCENT) * span)
            .toInt()
            .coerceAtMost(chapterCount - 1)
        if (minIndex > maxIndex) return emptyList()

        val radius = (1f / span) * 0.45f
        val result = ArrayList<SeekDivider>(maxIndex - minIndex + 1)
        for (chapterIdx in minIndex..maxIndex) {
            val percent = ((chapterIdx - windowStartChapter) / span).sanitizeIn(0f, 1f)
            if (percent > DIVIDER_EDGE_PADDING_PERCENT && percent < 1f - DIVIDER_EDGE_PADDING_PERCENT) {
                result.add(SeekDivider(percent = percent, leftRadius = radius, rightRadius = radius))
            }
        }
        return result
    }

    fun resolveChapterStartProgress(
        chapterIndex: Int,
        breakpoints: FloatArray,
        chapterCount: Int
    ): Pair<Int, Float> {
        if (chapterCount <= 0) return 0 to 0f
        val safeIdx = if (breakpoints.size > 1) {
            resolveNonEmptyChapterIndex(chapterIndex.coerceIn(0, chapterCount - 1), chapterCount) { idx ->
                idx + 1 < breakpoints.size && breakpoints[idx + 1] <= breakpoints[idx]
            }
        } else {
            chapterIndex.coerceIn(0, chapterCount - 1)
        }
        val progress = when {
            safeIdx in breakpoints.indices -> breakpoints[safeIdx].sanitizeIn(0f, 1f)
            chapterCount > 1 -> (safeIdx.toFloat() / (chapterCount - 1).toFloat()).sanitizeIn(0f, 1f)
            else -> 0f
        }
        return safeIdx to progress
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
        while (idx < chapterCount - 1 && isZeroSpan(idx)) idx++
        while (idx > 0 && isZeroSpan(idx)) idx--
        return idx.coerceIn(0, chapterCount - 1)
    }
}
