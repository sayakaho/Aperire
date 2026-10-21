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
