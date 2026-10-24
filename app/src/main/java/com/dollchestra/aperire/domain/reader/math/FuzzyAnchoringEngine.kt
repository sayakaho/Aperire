package com.dollchestra.aperire.domain.reader.math

import kotlin.math.abs

/**
 * 划线与书签文本模糊重定位计算结果。
 *
 * [startOffset] 与 [endOffset] 构成目标章节文本中的前闭后开有效区间 `[startOffset, endOffset)`，
 * 恒满足 `0 <= startOffset <= endOffset <= fullChapterText.length`。
 */
data class FuzzyAnchorResult(
    val startOffset: Int,
    val endOffset: Int,
    val confidence: MatchConfidence
) {
    enum class MatchConfidence {
        /** 原位精确匹配（0 开销快速路径） */
        EXACT,
        /** 前缀 + 目标正文 + 后缀完整上下文精确匹配 */
        CONTEXT_FULL,
        /** 前缀或后缀局部上下文匹配 */
        CONTEXT_PART,
        /** 正文多实例出现时选取距离原始偏移最近的一处 */
        NEAREST,
        /** 未能在当前章节定位目标正文，安全夹紧回退 */
        FAILED
    }
}

/**
 * 文本前后文模糊重锚定计算：基于原始偏移双向辐射搜索与上下文核验，
 * 解决断章重新切片、局部修订或排版空白折叠导致的划线与书签错位。
 */
object FuzzyAnchoringEngine {

    private const val CODE_SOFT_HYPHEN: Int = 0x00AD
    private const val CODE_NBSP: Int = 0x00A0
    private const val CODE_MONGOLIAN_VOWEL_SEP: Int = 0x180E
    private const val CODE_EN_QUAD: Int = 0x2000
    private const val CODE_HAIR_SPACE: Int = 0x200A
    private const val CODE_ZWSP: Int = 0x200B
    private const val CODE_ZWJ: Int = 0x200D
    private const val CODE_NARROW_NBSP: Int = 0x202F
    private const val CODE_MEDIUM_MATH_SPACE: Int = 0x205F
    private const val CODE_WORD_JOINER: Int = 0x2060
    private const val CODE_IDEOGRAPHIC_SPACE: Int = 0x3000
    private const val CODE_BOM: Int = 0xFEFF
    private const val MAX_RADIATING_CANDIDATES: Int = 128

    /**
     * 在目标章节完整文本中寻找选中文本的最优模糊锚点区间。
     *
     * 按置信度与空间紧凑度执行六级阶梯降级：
     * 1. 原位零分配精确匹配（`regionMatches`）；
     * 2. 原始文本空间双向辐射上下文匹配；
     * 3. 规范化空白折叠空间双向辐射上下文匹配；
     * 4. 紧凑无空白字符空间双向辐射上下文匹配；
     * 5. 跨空间最近邻实例回退；
     * 6. 原始坐标有序夹紧安全兜底。
     */
    fun resolveAnchor(
        fullChapterText: String,
        originalStartOffset: Int,
        originalEndOffset: Int,
        selectedText: String,
        prefixText: String = "",
        suffixText: String = ""
    ): FuzzyAnchorResult {
        if (fullChapterText.isEmpty() || selectedText.isEmpty()) {
            return FuzzyAnchorResult(0, 0, FuzzyAnchorResult.MatchConfidence.FAILED)
        }

        val textLength = fullChapterText.length
        val selectedLen = selectedText.length

        if (originalStartOffset in 0..(textLength - selectedLen) &&
            fullChapterText.regionMatches(originalStartOffset, selectedText, 0, selectedLen)
        ) {
            return FuzzyAnchorResult(
                startOffset = originalStartOffset,
                endOffset = originalStartOffset + selectedLen,
                confidence = FuzzyAnchorResult.MatchConfidence.EXACT
            )
        }

        val cleanPrefix = prefixText.trimIgnorable()
        val cleanSuffix = suffixText.trimIgnorable()
        val hasAnyContext = cleanPrefix.isNotEmpty() || cleanSuffix.isNotEmpty()

        val rawHit = searchRadiating(
            source = fullChapterText,
            target = selectedText,
            center = originalStartOffset,
            prefix = cleanPrefix,
            suffix = cleanSuffix,
            skipEdgeIgnorable = true
        )

        if (rawHit.fullMatchPos != -1) {
            return FuzzyAnchorResult(
                startOffset = rawHit.fullMatchPos,
                endOffset = rawHit.fullMatchPos + selectedLen,
                confidence = FuzzyAnchorResult.MatchConfidence.CONTEXT_FULL
            )
        }
        if (rawHit.partMatchPos != -1) {
            return FuzzyAnchorResult(
                startOffset = rawHit.partMatchPos,
                endOffset = rawHit.partMatchPos + selectedLen,
                confidence = FuzzyAnchorResult.MatchConfidence.CONTEXT_PART
            )
        }
        if (!hasAnyContext && rawHit.nearestPos != -1) {
            return FuzzyAnchorResult(
                startOffset = rawHit.nearestPos,
                endOffset = rawHit.nearestPos + selectedLen,
                confidence = FuzzyAnchorResult.MatchConfidence.NEAREST
            )
        }

        val normSelected = normalizeString(selectedText).trimIgnorable()
        var foldedNearestRange: Pair<Int, Int>? = null
        if (normSelected.isNotEmpty()) {
            val folded = buildFoldedText(fullChapterText)
            if (folded.text.isNotEmpty()) {
                val normPrefix = normalizeString(prefixText).trimIgnorable()
                val normSuffix = normalizeString(suffixText).trimIgnorable()
                val foldedHit = searchRadiating(
                    source = folded.text,
                    target = normSelected,
                    center = folded.origToMapped(originalStartOffset),
                    prefix = normPrefix,
                    suffix = normSuffix,
                    skipEdgeIgnorable = true
                )

                if (foldedHit.fullMatchPos != -1) {
                    val (origStart, origEnd) = folded.mappedToOrig(
                        foldedHit.fullMatchPos,
                        foldedHit.fullMatchPos + normSelected.length
                    )
                    return FuzzyAnchorResult(
                        startOffset = origStart,
                        endOffset = origEnd,
                        confidence = FuzzyAnchorResult.MatchConfidence.CONTEXT_FULL
                    )
                }
                if (foldedHit.partMatchPos != -1) {
                    val (origStart, origEnd) = folded.mappedToOrig(
                        foldedHit.partMatchPos,
                        foldedHit.partMatchPos + normSelected.length
                    )
                    return FuzzyAnchorResult(
                        startOffset = origStart,
                        endOffset = origEnd,
                        confidence = FuzzyAnchorResult.MatchConfidence.CONTEXT_PART
                    )
                }
                if (rawHit.nearestPos == -1 && foldedHit.nearestPos != -1) {
                    foldedNearestRange = folded.mappedToOrig(
                        foldedHit.nearestPos,
                        foldedHit.nearestPos + normSelected.length
                    )
                    if (!hasAnyContext) {
                        return FuzzyAnchorResult(
                            startOffset = foldedNearestRange.first,
                            endOffset = foldedNearestRange.second,
                            confidence = FuzzyAnchorResult.MatchConfidence.NEAREST
                        )
                    }
                }
            }
        }

        val compactSelected = stripAllIgnorable(selectedText)
        var compactNearestRange: Pair<Int, Int>? = null
        if (compactSelected.isNotEmpty()) {
            val compact = buildCompactText(fullChapterText)
            if (compact.text.isNotEmpty()) {
                val compactPrefix = stripAllIgnorable(prefixText)
                val compactSuffix = stripAllIgnorable(suffixText)
                val compactHit = searchRadiating(
                    source = compact.text,
                    target = compactSelected,
                    center = compact.origToMapped(originalStartOffset),
                    prefix = compactPrefix,
                    suffix = compactSuffix,
                    skipEdgeIgnorable = false
                )

                if (compactHit.fullMatchPos != -1) {
                    val (origStart, origEnd) = compact.mappedToOrig(
                        compactHit.fullMatchPos,
                        compactHit.fullMatchPos + compactSelected.length
                    )
                    return FuzzyAnchorResult(
                        startOffset = origStart,
                        endOffset = origEnd,
                        confidence = FuzzyAnchorResult.MatchConfidence.CONTEXT_FULL
                    )
                }
                if (compactHit.partMatchPos != -1) {
                    val (origStart, origEnd) = compact.mappedToOrig(
                        compactHit.partMatchPos,
                        compactHit.partMatchPos + compactSelected.length
                    )
                    return FuzzyAnchorResult(
                        startOffset = origStart,
                        endOffset = origEnd,
                        confidence = FuzzyAnchorResult.MatchConfidence.CONTEXT_PART
                    )
                }
                if (rawHit.nearestPos == -1 && foldedNearestRange == null && compactHit.nearestPos != -1) {
                    compactNearestRange = compact.mappedToOrig(
                        compactHit.nearestPos,
                        compactHit.nearestPos + compactSelected.length
                    )
                }
            }
        }

        if (rawHit.nearestPos != -1) {
            return FuzzyAnchorResult(
                startOffset = rawHit.nearestPos,
                endOffset = rawHit.nearestPos + selectedLen,
                confidence = FuzzyAnchorResult.MatchConfidence.NEAREST
            )
        }
        if (foldedNearestRange != null) {
            return FuzzyAnchorResult(
                startOffset = foldedNearestRange.first,
                endOffset = foldedNearestRange.second,
                confidence = FuzzyAnchorResult.MatchConfidence.NEAREST
            )
        }
        if (compactNearestRange != null) {
            return FuzzyAnchorResult(
                startOffset = compactNearestRange.first,
                endOffset = compactNearestRange.second,
                confidence = FuzzyAnchorResult.MatchConfidence.NEAREST
            )
        }

        val safeStart = originalStartOffset.coerceIn(0, textLength)
        val safeEnd = originalEndOffset.coerceIn(safeStart, textLength)
        return FuzzyAnchorResult(
            startOffset = safeStart,
            endOffset = safeEnd,
            confidence = FuzzyAnchorResult.MatchConfidence.FAILED
        )
    }

    private class RadiatingHit(
        val fullMatchPos: Int,
        val partMatchPos: Int,
        val nearestPos: Int
    )

    /**
     * 在给定文本空间内围绕 [center] 执行双向辐射搜索，原位比对前后缀上下文（零子串分配）。
     */
    private fun searchRadiating(
        source: String,
        target: String,
        center: Int,
        prefix: String,
        suffix: String,
        skipEdgeIgnorable: Boolean
    ): RadiatingHit {
        val radiator = RadiatingSearchIterator(source, target, center)
        val hasPrefixPattern = prefix.isNotEmpty()
        val hasSuffixPattern = suffix.isNotEmpty()
        val targetLen = target.length

        var fullMatchPos = -1
        var partMatchPos = -1
        var nearestPos = -1
        var evaluatedCount = 0

        while (radiator.hasNext()) {
            val matchPos = radiator.next()
            if (nearestPos == -1) {
                nearestPos = matchPos
                if (!hasPrefixPattern && !hasSuffixPattern) {
                    break
                }
            }

            val prefixMatched = hasPrefixPattern && matchesPrefixAt(
                source = source,
                matchStart = matchPos,
                prefix = prefix,
                skipIgnorable = skipEdgeIgnorable
            )
            val suffixMatched = hasSuffixPattern && matchesSuffixAt(
                source = source,
                matchEnd = matchPos + targetLen,
                suffix = suffix,
                skipIgnorable = skipEdgeIgnorable
            )

            if (hasPrefixPattern && hasSuffixPattern && prefixMatched && suffixMatched) {
                fullMatchPos = matchPos
                break
            }

            if (partMatchPos == -1 && (prefixMatched || suffixMatched)) {
                partMatchPos = matchPos
                if (!hasPrefixPattern || !hasSuffixPattern) {
                    break
                }
            }

            if (++evaluatedCount >= MAX_RADIATING_CANDIDATES) {
                break
            }
        }

        return RadiatingHit(
            fullMatchPos = fullMatchPos,
            partMatchPos = partMatchPos,
            nearestPos = nearestPos
        )
    }

    private fun matchesPrefixAt(
        source: String,
        matchStart: Int,
        prefix: String,
        skipIgnorable: Boolean
    ): Boolean {
        var endExclusive = matchStart
        if (skipIgnorable) {
            while (endExclusive > 0 && source[endExclusive - 1].isIgnorableOrWhitespace()) {
                endExclusive--
            }
        }
        val prefixLen = prefix.length
        if (endExclusive < prefixLen) return false
        return source.regionMatches(endExclusive - prefixLen, prefix, 0, prefixLen)
    }

    private fun matchesSuffixAt(
        source: String,
        matchEnd: Int,
        suffix: String,
        skipIgnorable: Boolean
    ): Boolean {
        val sourceLen = source.length
        var startInclusive = matchEnd
        if (skipIgnorable) {
            while (startInclusive < sourceLen && source[startInclusive].isIgnorableOrWhitespace()) {
                startInclusive++
            }
        }
        val suffixLen = suffix.length
        if (startInclusive + suffixLen > sourceLen) return false
        return source.regionMatches(startInclusive, suffix, 0, suffixLen)
    }

    /**
     * 以指定中心点向左右两侧交替辐射查找目标子串的迭代器，产出位置按与 [safeCenter] 的距离单调递增。
     */
    private class RadiatingSearchIterator(
        private val source: String,
        private val target: String,
        center: Int
    ) {
        private val targetLen = target.length
        private val maxStart = (source.length - targetLen).coerceAtLeast(0)
        private val safeCenter = center.coerceIn(0, maxStart)

        private var rightNext = safeCenter
        private var leftNext = safeCenter
        private var pendingRight: Int = -1
        private var pendingLeft: Int = -1

        init {
            if (targetLen in 1..source.length) {
                advanceRight()
                advanceLeft()
            }
        }

        private fun advanceRight() {
            pendingRight = if (rightNext <= maxStart) {
                val idx = source.indexOf(target, rightNext)
                if (idx != -1) {
                    rightNext = idx + 1
                    idx
                } else {
                    rightNext = maxStart + 1
                    -1
                }
            } else -1
        }

        private fun advanceLeft() {
            pendingLeft = if (leftNext >= 0) {
                val idx = source.lastIndexOf(target, leftNext)
                if (idx != -1) {
                    leftNext = idx - 1
                    idx
                } else {
                    leftNext = -1
                    -1
                }
            } else -1
        }

        fun hasNext(): Boolean = pendingRight != -1 || pendingLeft != -1

        fun next(): Int {
            val r = pendingRight
            val l = pendingLeft
            return when {
                r != -1 && l != -1 -> {
                    if (r == l) {
                        advanceLeft()
                        advanceRight()
                        r
                    } else if (abs(r - safeCenter) <= abs(l - safeCenter)) {
                        advanceRight()
                        r
                    } else {
                        advanceLeft()
                        l
                    }
                }
                r != -1 -> {
                    advanceRight()
                    r
                }
                l != -1 -> {
                    advanceLeft()
                    l
                }
                else -> -1
            }
        }
    }

    /**
     * 规范化变换文本与其在源文本中的原始坐标双向映射表。
     */
    private class MappedText(
        val text: String,
        private val origStarts: IntArray,
        private val origEnds: IntArray,
        private val count: Int
    ) {
        fun origToMapped(origOffset: Int): Int {
            if (count <= 0) return 0
            val binaryIndex = origStarts.binarySearch(origOffset, 0, count)
            return if (binaryIndex >= 0) {
                binaryIndex
            } else {
                val ip = -binaryIndex - 1
                (ip - 1).coerceIn(0, count - 1)
            }
        }

        fun mappedToOrig(mappedStart: Int, mappedEnd: Int): Pair<Int, Int> {
            if (count <= 0) return Pair(0, 0)
            val safeStart = mappedStart.coerceIn(0, count - 1)
            if (mappedEnd <= mappedStart) {
                return Pair(origStarts[safeStart], origStarts[safeStart])
            }
            val safeEndIdx = (mappedEnd - 1).coerceIn(safeStart, count - 1)
            return Pair(origStarts[safeStart], origEnds[safeEndIdx])
        }
    }

    private fun buildFoldedText(raw: String): MappedText {
        val len = raw.length
        val sb = StringBuilder(len)
        val starts = IntArray(len)
        val ends = IntArray(len)
        var count = 0
        var i = 0
        while (i < len) {
            val c = raw[i]
            if (c.isZeroWidth()) {
                i++
            } else if (c.isFoldableWhitespace()) {
                val startOrig = i
                while (i < len && raw[i].isIgnorableOrWhitespace()) {
                    i++
                }
                sb.append(' ')
                starts[count] = startOrig
                ends[count] = i
                count++
            } else {
                sb.append(c)
                starts[count] = i
                ends[count] = i + 1
                count++
                i++
            }
        }
        return MappedText(
            text = sb.toString(),
            origStarts = starts,
            origEnds = ends,
            count = count
        )
    }

    private fun buildCompactText(raw: String): MappedText {
        val len = raw.length
        val sb = StringBuilder(len)
        val starts = IntArray(len)
        val ends = IntArray(len)
        var count = 0
        var i = 0
        while (i < len) {
            val c = raw[i]
            if (c.isIgnorableOrWhitespace()) {
                i++
            } else {
                sb.append(c)
                starts[count] = i
                ends[count] = i + 1
                count++
                i++
            }
        }
        return MappedText(
            text = sb.toString(),
            origStarts = starts,
            origEnds = ends,
            count = count
        )
    }

    private fun Char.isZeroWidth(): Boolean {
        val code = this.code
        return code == CODE_BOM ||
            code in CODE_ZWSP..CODE_ZWJ ||
            code == CODE_WORD_JOINER ||
            code == CODE_SOFT_HYPHEN ||
            code == CODE_MONGOLIAN_VOWEL_SEP
    }

    private fun Char.isFoldableWhitespace(): Boolean {
        if (this.isWhitespace()) return true
        val code = this.code
        return code == CODE_IDEOGRAPHIC_SPACE ||
            code == CODE_NBSP ||
            code in CODE_EN_QUAD..CODE_HAIR_SPACE ||
            code == CODE_NARROW_NBSP ||
            code == CODE_MEDIUM_MATH_SPACE
    }

    private fun Char.isIgnorableOrWhitespace(): Boolean {
        val code = this.code
        if (code in 0x21..0x7E) return false
        return isZeroWidth() || isFoldableWhitespace()
    }

    private fun String.trimIgnorable(): String {
        var start = 0
        var end = length
        while (start < end && this[start].isIgnorableOrWhitespace()) start++
        while (end > start && this[end - 1].isIgnorableOrWhitespace()) end--
        return if (start == 0 && end == length) this else substring(start, end)
    }

    private fun normalizeString(s: String): String {
        if (s.isEmpty()) return ""
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c.isZeroWidth()) {
                i++
            } else if (c.isFoldableWhitespace()) {
                while (i < s.length && s[i].isIgnorableOrWhitespace()) {
                    i++
                }
                sb.append(' ')
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }

    private fun stripAllIgnorable(s: String): String {
        if (s.isEmpty()) return ""
        val sb = StringBuilder(s.length)
        for (i in s.indices) {
            val c = s[i]
            if (!c.isIgnorableOrWhitespace()) {
                sb.append(c)
            }
        }
        return sb.toString()
    }
}
