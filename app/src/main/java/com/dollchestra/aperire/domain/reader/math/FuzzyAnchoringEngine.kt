package com.dollchestra.aperire.domain.reader.math

import kotlin.math.abs

/**
 * 锚点重定位结果
 */
data class FuzzyAnchorResult(
    val startOffset: Int,
    val endOffset: Int,
    val confidence: MatchConfidence
) {
    enum class MatchConfidence {
        EXACT,       // 原位精确匹配
        CONTEXT_FULL,// 前缀 + 正文 + 后缀完整上下文精确匹配
        CONTEXT_PART,// 前缀或后缀局部上下文匹配
        NEAREST,     // 目标正文距离原偏移最近匹配
        FAILED       // 未能在当前章节定位
    }
}

/**
 * 基于 W3C Web Annotation 规范的前后文模糊重锚定算法引擎 (SSOT)
 *
 * 解决 TXT 正则重新断章、连载更新、排版空白折叠导致的划线与书签错位问题。
 * 纯 Kotlin 逻辑，零 Android 平台依赖。
 */
object FuzzyAnchoringEngine {

    /**
     * 在给定章节文本中寻找划线目标的最优锚点区间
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

        // 1. 原位精准校验 (0 开销快速路径)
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

        // 2. 完整上下文锚定 (prefix + selectedText + suffix)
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

        // 3. 前缀或后缀局部上下文锚定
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

        // 4. 正文多实例出现时，选取距离原始偏移量最近的一处
        var bestIndex = -1
        var minDistance = Int.MAX_VALUE
        var searchPos = 0

        while (searchPos <= textLength - selectedLen) {
            val foundIndex = fullChapterText.indexOf(selectedText, searchPos)
            if (foundIndex == -1) break

            val distance = abs(foundIndex - originalStartOffset)
            if (distance < minDistance) {
                minDistance = distance
                bestIndex = foundIndex
            }
            searchPos = foundIndex + 1
        }

        if (bestIndex != -1) {
            return FuzzyAnchorResult(
                startOffset = bestIndex,
                endOffset = bestIndex + selectedLen,
                confidence = FuzzyAnchorResult.MatchConfidence.NEAREST
            )
        }

        return FuzzyAnchorResult(
            startOffset = originalStartOffset.coerceIn(0, textLength),
            endOffset = originalEndOffset.coerceIn(0, textLength),
            confidence = FuzzyAnchorResult.MatchConfidence.FAILED
        )
    }
}
