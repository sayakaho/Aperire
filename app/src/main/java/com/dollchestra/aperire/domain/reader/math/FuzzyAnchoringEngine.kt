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
     * 算法采用 4 级阶梯式匹配降级策略：
     * 1. 阶段一（原位精准）：比对 [originalStartOffset] 原位是否精确对应 [selectedText]；
     * 2. 阶段二（完整上下文）：比对 `prefix + selectedText + suffix` 完整上下文三元组；
     * 3. 阶段三（局部上下文）：比对 `prefix + selectedText` 或 `selectedText + suffix` 局部前/后缀二元组；
     * 4. 阶段四（最近距离）：在正文全章节遍历所有 [selectedText] 实例，选取距离 [originalStartOffset] 最近的一处；
     * 5. 失败兜底：无法匹配时标记为 [FuzzyAnchorResult.MatchConfidence.FAILED]，并将原偏移夹紧在文本长度内返回。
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

        // 2. 阶段二（完整上下文）：原始文本尝试
        if (cleanPrefix.isNotEmpty() && cleanSuffix.isNotEmpty()) {
            val fullPattern = cleanPrefix + selectedText + cleanSuffix
            val fullIndex = fullChapterText.indexOf(fullPattern)
            if (fullIndex != -1) {
                val start = fullIndex + cleanPrefix.length
                return FuzzyAnchorResult(
                    startOffset = start,
                    endOffset = start + selectedLen,
                    confidence = FuzzyAnchorResult.MatchConfidence.CONTEXT_FULL
                )
            }
        }

        // 3. 阶段三（局部上下文）：原始文本尝试
        if (cleanPrefix.isNotEmpty()) {
            val prefixPattern = cleanPrefix + selectedText
            val prefixIndex = fullChapterText.indexOf(prefixPattern)
            if (prefixIndex != -1) {
                val start = prefixIndex + cleanPrefix.length
                return FuzzyAnchorResult(
                    startOffset = start,
                    endOffset = start + selectedLen,
                    confidence = FuzzyAnchorResult.MatchConfidence.CONTEXT_PART
                )
            }
        }

        if (cleanSuffix.isNotEmpty()) {
            val suffixPattern = selectedText + cleanSuffix
            val suffixIndex = fullChapterText.indexOf(suffixPattern)
            if (suffixIndex != -1) {
                return FuzzyAnchorResult(
                    startOffset = suffixIndex,
                    endOffset = suffixIndex + selectedLen,
                    confidence = FuzzyAnchorResult.MatchConfidence.CONTEXT_PART
                )
            }
        }

        // 建立空白折叠索引映射表，在规范化空白空间中执行子串容差匹配（解决段首缩进与空行调整问题）
        val folded = buildFoldedText(fullChapterText)
        val normSelected = normalizeString(selectedText).trim()
        val normPrefix = normalizeString(prefixText).trim()
        val normSuffix = normalizeString(suffixText).trim()

        if (normSelected.isNotEmpty() && folded.text.isNotEmpty()) {
            // 规范化空间阶段二：完整上下文匹配
            if (normPrefix.isNotEmpty() && normSuffix.isNotEmpty()) {
                val fullRegex = Regex(Regex.escape(normPrefix) + "\\s*" + Regex.escape(normSelected) + "\\s*" + Regex.escape(normSuffix))
                val match = fullRegex.find(folded.text)
                if (match != null) {
                    val matchStart = match.range.first
                    val matchVal = match.value
                    val afterPrefix = matchVal.substring(normPrefix.length).trimStart()
                    val selectedStartInFolded = matchStart + (matchVal.length - afterPrefix.length)
                    val selectedEndInFolded = selectedStartInFolded + normSelected.length
                    val (start, end) = folded.mapToOrig(selectedStartInFolded, selectedEndInFolded)
                    return FuzzyAnchorResult(
                        startOffset = start,
                        endOffset = end,
                        confidence = FuzzyAnchorResult.MatchConfidence.CONTEXT_FULL
                    )
                }
            }

            // 规范化空间阶段三：局部前缀或后缀匹配
            if (normPrefix.isNotEmpty()) {
                val prefixRegex = Regex(Regex.escape(normPrefix) + "\\s*" + Regex.escape(normSelected))
                val match = prefixRegex.find(folded.text)
                if (match != null) {
                    val matchStart = match.range.first
                    val matchVal = match.value
                    val afterPrefix = matchVal.substring(normPrefix.length).trimStart()
                    val selectedStartInFolded = matchStart + (matchVal.length - afterPrefix.length)
                    val selectedEndInFolded = selectedStartInFolded + normSelected.length
                    val (start, end) = folded.mapToOrig(selectedStartInFolded, selectedEndInFolded)
                    return FuzzyAnchorResult(
                        startOffset = start,
                        endOffset = end,
                        confidence = FuzzyAnchorResult.MatchConfidence.CONTEXT_PART
                    )
                }
            }

            if (normSuffix.isNotEmpty()) {
                val suffixRegex = Regex(Regex.escape(normSelected) + "\\s*" + Regex.escape(normSuffix))
                val match = suffixRegex.find(folded.text)
                if (match != null) {
                    val selectedStartInFolded = match.range.first
                    val selectedEndInFolded = selectedStartInFolded + normSelected.length
                    val (start, end) = folded.mapToOrig(selectedStartInFolded, selectedEndInFolded)
                    return FuzzyAnchorResult(
                        startOffset = start,
                        endOffset = end,
                        confidence = FuzzyAnchorResult.MatchConfidence.CONTEXT_PART
                    )
                }
            }
        }

        // 4. 阶段四（双向辐射窗口搜索）：以原始偏移量为中心向左右两侧双向辐射扩展，选取最近实例
        val center = originalStartOffset.coerceIn(0, (textLength - selectedLen).coerceAtLeast(0))
        val rightIndex = fullChapterText.indexOf(selectedText, center)
        val leftIndex = fullChapterText.lastIndexOf(selectedText, center)

        val bestRawIndex = when {
            rightIndex != -1 && leftIndex != -1 -> {
                if (abs(rightIndex - originalStartOffset) < abs(leftIndex - originalStartOffset)) rightIndex else leftIndex
            }
            rightIndex != -1 -> rightIndex
            leftIndex != -1 -> leftIndex
            else -> -1
        }

        if (bestRawIndex != -1) {
            return FuzzyAnchorResult(
                startOffset = bestRawIndex,
                endOffset = bestRawIndex + selectedLen,
                confidence = FuzzyAnchorResult.MatchConfidence.NEAREST
            )
        }

        // 若原始文本未命中，在规范化空白空间中执行双向辐射搜索
        if (normSelected.isNotEmpty() && folded.text.isNotEmpty()) {
            val normCenter = findNormIndex(folded.origStarts, originalStartOffset)
                .coerceIn(0, (folded.text.length - normSelected.length).coerceAtLeast(0))
            val normRight = folded.text.indexOf(normSelected, normCenter)
            val normLeft = folded.text.lastIndexOf(normSelected, normCenter)

            val bestNormIndex = when {
                normRight != -1 && normLeft != -1 -> {
                    val (rStart, _) = folded.mapToOrig(normRight, normRight + normSelected.length)
                    val (lStart, _) = folded.mapToOrig(normLeft, normLeft + normSelected.length)
                    if (abs(rStart - originalStartOffset) < abs(lStart - originalStartOffset)) normRight else normLeft
                }
                normRight != -1 -> normRight
                normLeft != -1 -> normLeft
                else -> -1
            }

            if (bestNormIndex != -1) {
                val (origStart, origEnd) = folded.mapToOrig(bestNormIndex, bestNormIndex + normSelected.length)
                return FuzzyAnchorResult(
                    startOffset = origStart,
                    endOffset = origEnd,
                    confidence = FuzzyAnchorResult.MatchConfidence.NEAREST
                )
            }
        }

        // 5. 失败兜底
        return FuzzyAnchorResult(
            startOffset = originalStartOffset.coerceIn(0, textLength),
            endOffset = originalEndOffset.coerceIn(0, textLength),
            confidence = FuzzyAnchorResult.MatchConfidence.FAILED
        )
    }

    private class FoldedText(
        val text: String,
        val origStarts: IntArray,
        val origEnds: IntArray
    ) {
        fun mapToOrig(normStart: Int, normEnd: Int): Pair<Int, Int> {
            val safeStart = normStart.coerceIn(0, origStarts.size - 1)
            val safeEndIdx = (normEnd - 1).coerceIn(0, origEnds.size - 1)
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
            if (c.isFoldableWhitespace()) {
                val startOrig = i
                while (i < len && raw[i].isFoldableWhitespace()) {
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

    private fun Char.isFoldableWhitespace(): Boolean {
        return this.isWhitespace() || this == '　' || this == ' ' || this == '﻿'
    }

    private fun normalizeString(s: String): String {
        if (s.isEmpty()) return ""
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c.isFoldableWhitespace()) {
                while (i < s.length && s[i].isFoldableWhitespace()) {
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

    private fun findNormIndex(origStarts: IntArray, targetOffset: Int): Int {
        if (origStarts.isEmpty()) return 0
        val binaryIndex = origStarts.binarySearch(targetOffset)
        return if (binaryIndex >= 0) {
            binaryIndex
        } else {
            val ip = -binaryIndex - 1
            (ip - 1).coerceIn(0, origStarts.size - 1)
        }
    }
}
