package com.dollchestra.aperire.domain.reader.math

import org.junit.Assert.assertEquals
import org.junit.Test

class FuzzyAnchoringEngineTest {

    @Test
    fun resolveAnchor_exactMatchAtOriginalOffset() {
        val chapterText = "从前有座山，山里有座庙，庙里有个老和尚在讲故事。"
        val target = "山里有座庙"
        val startOffset = chapterText.indexOf(target)
        val endOffset = startOffset + target.length

        val result = FuzzyAnchoringEngine.resolveAnchor(
            fullChapterText = chapterText,
            originalStartOffset = startOffset,
            originalEndOffset = endOffset,
            selectedText = target
        )

        assertEquals(FuzzyAnchorResult.MatchConfidence.EXACT, result.confidence)
        assertEquals(startOffset, result.startOffset)
        assertEquals(endOffset, result.endOffset)
    }

    @Test
    fun resolveAnchor_recoversWithFullContextWhenTextShifted() {
        val originalText = "旧版前言。从前有座山，山里有座庙，庙里有个老和尚在讲故事。"
        val updatedText = "新增序章内容一段。旧版前言。从前有座山，山里有座庙，庙里有个老和尚在讲故事。"

        val target = "山里有座庙"
        val oldStart = originalText.indexOf(target)
        val oldEnd = oldStart + target.length

        val result = FuzzyAnchoringEngine.resolveAnchor(
            fullChapterText = updatedText,
            originalStartOffset = oldStart,
            originalEndOffset = oldEnd,
            selectedText = target,
            prefixText = "从前有座山，",
            suffixText = "，庙里有个老和尚"
        )

        assertEquals(FuzzyAnchorResult.MatchConfidence.CONTEXT_FULL, result.confidence)
        assertEquals(updatedText.indexOf(target), result.startOffset)
    }

    @Test
    fun resolveAnchor_findsNearestMatchWhenContextMissing() {
        val text = "天地玄黄，宇宙洪荒。日月盈昃，辰宿列张。宇宙洪荒，再现人间。"
        val target = "宇宙洪荒"
        val firstIndex = text.indexOf(target)

        val result = FuzzyAnchoringEngine.resolveAnchor(
            fullChapterText = text,
            originalStartOffset = firstIndex + 2,
            originalEndOffset = firstIndex + 2 + target.length,
            selectedText = target
        )

        assertEquals(FuzzyAnchorResult.MatchConfidence.NEAREST, result.confidence)
        assertEquals(firstIndex, result.startOffset)
    }
}
