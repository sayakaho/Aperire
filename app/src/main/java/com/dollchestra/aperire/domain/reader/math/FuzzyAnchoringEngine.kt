package com.dollchestra.aperire.domain.reader.math

import kotlin.math.abs

/**
 * 划线与书签文本模糊重定位计算结果。
 *
 * @property startOffset 在目标章节文本中的字符起始绝对偏移 [0, length)
 * @property endOffset 在目标章节文本中的字符结束绝对偏移 (前闭后开区间 [startOffset, endOffset))
 * @property confidence 匹配置信度评级
 */
data class FuzzyAnchorResult(
    val startOffset: Int,
    val endOffset: Int,
    val confidence: MatchConfidence
) {
    /**
     * 锚点重定位匹配置信度等级。
     */
    enum class MatchConfidence {
        /** 原位精确匹配（0 开销快速路径） */
        EXACT,
        /** 前缀 + 目标正文 + 后缀完整上下文精确匹配 */
        CONTEXT_FULL,
        /** 前缀或后缀局部上下文匹配 */
        CONTEXT_PART,
        /** 正文多实例出现时选取距离原始偏移最近的一处 */
        NEAREST,
        /** 未能在当前章节定位目标正文，兜底夹紧在安全区间内 */
        FAILED
    }
}

/**
 * 基于 W3C Web Annotation 规范的前后文模糊重锚定算法引擎 (SSOT)。
 *
 * 解决 TXT 正则重新断章、连载内容局部变动、排版空白折叠导致的划线与书签错位问题。
 * 纯 Kotlin 逻辑，零 Android 平台依赖。
 */
object FuzzyAnchoringEngine {

    /**
     * 在目标章节完整文本中寻找划线文本的最优模糊锚点区间。
     *
     * 算法采用多级阶梯式就近降级策略（全程以原始偏移量为中心向两侧双向辐射，杜绝从头盲搜导致的归零缺陷）：
     * 1. 阶段一（原位精准）：比对 [originalStartOffset] 原位是否精确对应 [selectedText]；
     * 2. 阶段二（原始文本双向辐射）：在原始文本中寻找包含完整上下文或局部上下文的最近实例；
     * 3. 阶段三（规范化空白折叠空间双向辐射）：在折叠空白映射空间中消除缩进与空行差异执行双向辐射匹配；
     * 4. 阶段四（紧凑排版字符空间双向辐射）：消除 CJK 汉字间软换行、不换行空格与零宽字符阻断；
     * 5. 阶段五（双向辐射最近邻）：在全章节正文中选取距离 [originalStartOffset] 最近的目标正文实例；
     * 6. 阶段六（失败兜底）：无法匹配时标记为 [FuzzyAnchorResult.MatchConfidence.FAILED]，将原偏移安全夹紧返回。
     *
     * @param fullChapterText 目标章节的完整纯文本内容
     * @param originalStartOffset 原始记录的起始字符绝对偏移量
     * @param originalEndOffset 原始记录的结束字符绝对偏移量
     * @param selectedText 划线或选中的目标纯文本
     * @param prefixText 目标文本前序上下文参照串，默认为空
     * @param suffixText 目标文本后序上下文参照串，默认为空
     * @return 包含起始偏移与匹配置信度的 [FuzzyAnchorResult]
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

        // 1. 阶段一（原位精准）：比对原位是否精确对应（0 开销快速路径）
        if (originalStartOffset in 0..textLength - selectedLen) {
            val candidate = fullChapterText.substring(originalStartOffset, originalStartOffset + selectedLen)
            if (candidate == selectedText) {
                return FuzzyAnchorResult(
                    startOffset = originalStartOffset,
                    endOffset = originalStartOffset + selectedLen,
                    confidence = FuzzyAnchorResult.MatchConfidence.EXACT
                )
            }
        }

        val cleanPrefix = prefixText.trim()
        val cleanSuffix = suffixText.trim()

        // 2. 阶段二（原始文本双向辐射搜索）：以 originalStartOffset 为中心向两侧寻找最近上下文匹配项
        val rawRadiator = RadiatingSearchIterator(fullChapterText, selectedText, originalStartOffset)
        var rawNearestMatch = -1
        while (rawRadiator.hasNext()) {
            val matchPos = rawRadiator.next()
            if (rawNearestMatch == -1) {
                rawNearestMatch = matchPos
            }

            val hasPrefix = if (cleanPrefix.isNotEmpty()) {
                val preSub = fullChapterText.substring(0, matchPos).trimEnd()
                preSub.endsWith(cleanPrefix)
            } else false

            val hasSuffix = if (cleanSuffix.isNotEmpty()) {
                val postSub = fullChapterText.substring(matchPos + selectedLen).trimStart()
                postSub.startsWith(cleanSuffix)
            } else false

            if (cleanPrefix.isNotEmpty() && cleanSuffix.isNotEmpty() && hasPrefix && hasSuffix) {
                return FuzzyAnchorResult(
                    startOffset = matchPos,
                    endOffset = matchPos + selectedLen,
                    confidence = FuzzyAnchorResult.MatchConfidence.CONTEXT_FULL
                )
            }
            if ((cleanPrefix.isNotEmpty() && hasPrefix) || (cleanSuffix.isNotEmpty() && hasSuffix)) {
                return FuzzyAnchorResult(
                    startOffset = matchPos,
                    endOffset = matchPos + selectedLen,
                    confidence = FuzzyAnchorResult.MatchConfidence.CONTEXT_PART
                )
            }
        }

        // 3. 阶段三（规范化空白空间双向辐射）：消除排版缩进、空行增减与普通软换行影响
        val folded = buildFoldedText(fullChapterText)
        val normSelected = normalizeString(selectedText).trim()
        val normPrefix = normalizeString(prefixText).trim()
        val normSuffix = normalizeString(suffixText).trim()

        if (normSelected.isNotEmpty() && folded.text.isNotEmpty()) {
            val normCenter = folded.origToFolded(originalStartOffset)
            val foldedRadiator = RadiatingSearchIterator(folded.text, normSelected, normCenter)
            var bestFullMatchFolded = -1
            var bestPartMatchFolded = -1
            var bestNearestFolded = -1

            while (foldedRadiator.hasNext()) {
                val matchPos = foldedRadiator.next()
                if (bestNearestFolded == -1) {
                    bestNearestFolded = matchPos
                }

                val hasPrefix = if (normPrefix.isNotEmpty()) {
                    val preSub = folded.text.substring(0, matchPos).trimEnd()
                    preSub.endsWith(normPrefix)
                } else false

                val hasSuffix = if (normSuffix.isNotEmpty()) {
                    val postSub = folded.text.substring(matchPos + normSelected.length).trimStart()
                    postSub.startsWith(normSuffix)
                } else false

                if (normPrefix.isNotEmpty() && normSuffix.isNotEmpty() && hasPrefix && hasSuffix) {
                    bestFullMatchFolded = matchPos
                    break
                }
                if (bestPartMatchFolded == -1 && ((normPrefix.isNotEmpty() && hasPrefix) || (normSuffix.isNotEmpty() && hasSuffix))) {
                    bestPartMatchFolded = matchPos
                }
            }

            if (bestFullMatchFolded != -1) {
                val (origStart, origEnd) = folded.foldedToOrig(bestFullMatchFolded, bestFullMatchFolded + normSelected.length)
                return FuzzyAnchorResult(
                    startOffset = origStart,
                    endOffset = origEnd,
                    confidence = FuzzyAnchorResult.MatchConfidence.CONTEXT_FULL
                )
            }

            if (bestPartMatchFolded != -1) {
                val (origStart, origEnd) = folded.foldedToOrig(bestPartMatchFolded, bestPartMatchFolded + normSelected.length)
                return FuzzyAnchorResult(
                    startOffset = origStart,
                    endOffset = origEnd,
                    confidence = FuzzyAnchorResult.MatchConfidence.CONTEXT_PART
                )
            }

            if (rawNearestMatch == -1 && bestNearestFolded != -1) {
                val (origStart, origEnd) = folded.foldedToOrig(bestNearestFolded, bestNearestFolded + normSelected.length)
                return FuzzyAnchorResult(
                    startOffset = origStart,
                    endOffset = origEnd,
                    confidence = FuzzyAnchorResult.MatchConfidence.NEAREST
                )
            }
        }

        // 4. 阶段四（紧凑排版字符空间双向辐射）：解决 CJK 汉字软换行、不换行空格与零宽排版字符阻断
        val compact = buildCompactText(fullChapterText)
        val compactSelected = stripAllWhitespace(selectedText)
        val compactPrefix = stripAllWhitespace(prefixText)
        val compactSuffix = stripAllWhitespace(suffixText)

        if (compactSelected.isNotEmpty() && compact.text.isNotEmpty()) {
            val compactCenter = compact.origToCompact(originalStartOffset)
            val compactRadiator = RadiatingSearchIterator(compact.text, compactSelected, compactCenter)
            var bestFullMatchCompact = -1
            var bestPartMatchCompact = -1
            var bestNearestCompact = -1

            while (compactRadiator.hasNext()) {
                val matchPos = compactRadiator.next()
                if (bestNearestCompact == -1) {
                    bestNearestCompact = matchPos
                }

                val hasPrefix = if (compactPrefix.isNotEmpty()) {
                    compact.text.substring(0, matchPos).endsWith(compactPrefix)
                } else false

                val hasSuffix = if (compactSuffix.isNotEmpty()) {
                    compact.text.substring(matchPos + compactSelected.length).startsWith(compactSuffix)
                } else false

                if (compactPrefix.isNotEmpty() && compactSuffix.isNotEmpty() && hasPrefix && hasSuffix) {
                    bestFullMatchCompact = matchPos
                    break
                }
                if (bestPartMatchCompact == -1 && ((compactPrefix.isNotEmpty() && hasPrefix) || (compactSuffix.isNotEmpty() && hasSuffix))) {
                    bestPartMatchCompact = matchPos
                }
            }

            if (bestFullMatchCompact != -1) {
                val (origStart, origEnd) = compact.compactToOrig(bestFullMatchCompact, bestFullMatchCompact + compactSelected.length)
                return FuzzyAnchorResult(
                    startOffset = origStart,
                    endOffset = origEnd,
                    confidence = FuzzyAnchorResult.MatchConfidence.CONTEXT_FULL
                )
            }

            if (bestPartMatchCompact != -1) {
                val (origStart, origEnd) = compact.compactToOrig(bestPartMatchCompact, bestPartMatchCompact + compactSelected.length)
                return FuzzyAnchorResult(
                    startOffset = origStart,
                    endOffset = origEnd,
                    confidence = FuzzyAnchorResult.MatchConfidence.CONTEXT_PART
                )
            }

            if (rawNearestMatch == -1 && bestNearestCompact != -1) {
                val (origStart, origEnd) = compact.compactToOrig(bestNearestCompact, bestNearestCompact + compactSelected.length)
                return FuzzyAnchorResult(
                    startOffset = origStart,
                    endOffset = origEnd,
                    confidence = FuzzyAnchorResult.MatchConfidence.NEAREST
                )
            }
        }

        // 阶段五（原始文本最近邻）
        if (rawNearestMatch != -1) {
            return FuzzyAnchorResult(
                startOffset = rawNearestMatch,
                endOffset = rawNearestMatch + selectedLen,
                confidence = FuzzyAnchorResult.MatchConfidence.NEAREST
            )
        }

        // 6. 阶段六（失败兜底）
        return FuzzyAnchorResult(
            startOffset = originalStartOffset.coerceIn(0, textLength),
            endOffset = originalEndOffset.coerceIn(0, textLength),
            confidence = FuzzyAnchorResult.MatchConfidence.FAILED
        )
    }

    /**
     * 以指定中心点向左右两侧双向交替辐射查找目标子串的迭代器。
     *
     * 保证产出的匹配位置按与 [center] 的绝对物理距离单调递增，杜绝首位误判。
     */
    private class RadiatingSearchIterator(
        private val source: String,
        private val target: String,
        private val center: Int
    ) {
        private val targetLen = target.length
        private val maxStart = (source.length - targetLen).coerceAtLeast(0)
        private val safeCenter = center.coerceIn(0, maxStart)

        private var rightNext = safeCenter
        private var leftNext = safeCenter
        private var pendingRight: Int? = null
        private var pendingLeft: Int? = null

        init {
            advanceRight()
            advanceLeft()
        }

        private fun advanceRight() {
            pendingRight = if (rightNext <= maxStart) {
                val idx = source.indexOf(target, rightNext)
                if (idx != -1) {
                    rightNext = idx + 1
                    idx
                } else {
                    rightNext = maxStart + 1
                    null
                }
            } else null
        }

        private fun advanceLeft() {
            pendingLeft = if (leftNext >= 0) {
                val idx = source.lastIndexOf(target, leftNext)
                if (idx != -1) {
                    leftNext = idx - 1
                    idx
                } else {
                    leftNext = -1
                    null
                }
            } else null
        }

        fun hasNext(): Boolean = pendingRight != null || pendingLeft != null

        fun next(): Int {
            val r = pendingRight
            val l = pendingLeft
            return when {
                r != null && l != null -> {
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
                r != null -> {
                    advanceRight()
                    r
                }
                l != null -> {
                    advanceLeft()
                    l
                }
                else -> -1
            }
        }
    }

    /**
     * 空白规范化折叠文本与其在源文本中的原始坐标双向映射表。
     */
    private class FoldedText(
        val text: String,
        private val origStarts: IntArray,
        private val origEnds: IntArray
    ) {
        fun origToFolded(origOffset: Int): Int {
            if (origStarts.isEmpty()) return 0
            val binaryIndex = origStarts.binarySearch(origOffset)
            return if (binaryIndex >= 0) {
                binaryIndex
            } else {
                val ip = -binaryIndex - 1
                (ip - 1).coerceIn(0, origStarts.size - 1)
            }
        }

        fun foldedToOrig(foldedStart: Int, foldedEnd: Int): Pair<Int, Int> {
            if (origStarts.isEmpty()) return Pair(0, 0)
            val safeStart = foldedStart.coerceIn(0, origStarts.size - 1)
            val safeEndIdx = (foldedEnd - 1).coerceIn(0, origEnds.size - 1)
            val start = origStarts[safeStart]
            val end = origEnds[safeEndIdx]
            return Pair(start, end)
        }
    }

    private fun buildFoldedText(raw: String): FoldedText {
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
                while (i < len && (raw[i].isFoldableWhitespace() || raw[i].isZeroWidth())) {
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
        return FoldedText(
            text = sb.toString(),
            origStarts = starts.copyOf(count),
            origEnds = ends.copyOf(count)
        )
    }

    /**
     * 去除所有空白与零宽字符的纯净文本与其在源文本中的原始坐标映射。
     */
    private class CompactText(
        val text: String,
        private val origStarts: IntArray,
        private val origEnds: IntArray
    ) {
        fun origToCompact(origOffset: Int): Int {
            if (origStarts.isEmpty()) return 0
            val binaryIndex = origStarts.binarySearch(origOffset)
            return if (binaryIndex >= 0) {
                binaryIndex
            } else {
                val ip = -binaryIndex - 1
                (ip - 1).coerceIn(0, origStarts.size - 1)
            }
        }

        fun compactToOrig(compactStart: Int, compactEnd: Int): Pair<Int, Int> {
            if (origStarts.isEmpty()) return Pair(0, 0)
            val safeStart = compactStart.coerceIn(0, origStarts.size - 1)
            val safeEndIdx = (compactEnd - 1).coerceIn(0, origEnds.size - 1)
            val start = origStarts[safeStart]
            val end = origEnds[safeEndIdx]
            return Pair(start, end)
        }
    }

    private fun buildCompactText(raw: String): CompactText {
        val len = raw.length
        val sb = StringBuilder(len)
        val starts = IntArray(len)
        val ends = IntArray(len)
        var count = 0
        var i = 0
        while (i < len) {
            val c = raw[i]
            if (c.isZeroWidth() || c.isFoldableWhitespace()) {
                i++
            } else {
                sb.append(c)
                starts[count] = i
                ends[count] = i + 1
                count++
                i++
            }
        }
        return CompactText(
            text = sb.toString(),
            origStarts = starts.copyOf(count),
            origEnds = ends.copyOf(count)
        )
    }

    private fun Char.isZeroWidth(): Boolean {
        val code = this.code
        return code == 0xFEFF || code in 0x200B..0x200D
    }

    private fun Char.isFoldableWhitespace(): Boolean {
        if (this.isWhitespace()) return true
        val code = this.code
        return code == 0x3000 || // 全角空格 IDEOGRAPHIC SPACE
            code == 0x00A0 || // NO-BREAK SPACE
            code in 0x2000..0x200A || // EN QUAD .. HAIR SPACE
            code == 0x202F || // NARROW NO-BREAK SPACE
            code == 0x205F // MEDIUM MATHEMATICAL SPACE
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
                while (i < s.length && (s[i].isFoldableWhitespace() || s[i].isZeroWidth())) {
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

    private fun stripAllWhitespace(s: String): String {
        if (s.isEmpty()) return ""
        val sb = StringBuilder(s.length)
        for (i in s.indices) {
            val c = s[i]
            if (!c.isZeroWidth() && !c.isFoldableWhitespace()) {
                sb.append(c)
            }
        }
        return sb.toString()
    }
}
