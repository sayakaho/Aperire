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

    @Test
    fun resolveAnchor_toleratesFullWidthIndentAndWhitespaceFolding() {
        // 原始划线保存时段首带有两个全角空格缩进与换行
        val originalChapter = "　　第一章 归乡\n　　少年站在村口，凝视着熟悉的老屋。"
        val selected = "少年站在村口"
        val prefix = "第一章 归乡\n"
        val suffix = "，凝视着熟悉的老屋"
        val origStart = originalChapter.indexOf(selected)

        // 新版文本中去掉了全角缩进，改用了单空格缩进与普通换行
        val updatedChapter = " 第一章 归乡\n 少年站在村口，凝视着熟悉的老屋。"
        val expectedStart = updatedChapter.indexOf(selected)
        val expectedEnd = expectedStart + selected.length

        val result = FuzzyAnchoringEngine.resolveAnchor(
            fullChapterText = updatedChapter,
            originalStartOffset = origStart,
            originalEndOffset = origStart + selected.length,
            selectedText = selected,
            prefixText = prefix,
            suffixText = suffix
        )

        assertEquals(FuzzyAnchorResult.MatchConfidence.CONTEXT_FULL, result.confidence)
        assertEquals(expectedStart, result.startOffset)
        assertEquals(expectedEnd, result.endOffset)
    }

    @Test
    fun resolveAnchor_preventsZeroOffsetDriftWhenLeadingDuplicateExists() {
        // 章节开头有重复词汇（如副标题或卷名），而划线在章节深处
        val text = "天地玄黄，宇宙洪荒。\n" + "一段漫长的铺垫描述文本...".repeat(50) + "\n在此刻，天地玄黄，宇宙洪荒重现！"
        val target = "宇宙洪荒"
        val secondOccurrence = text.lastIndexOf(target)

        // 原始划线在深处
        val result = FuzzyAnchoringEngine.resolveAnchor(
            fullChapterText = text,
            originalStartOffset = secondOccurrence + 3, // 微小漂移
            originalEndOffset = secondOccurrence + 3 + target.length,
            selectedText = target,
            prefixText = "在此刻，天地玄黄，",
            suffixText = "重现！"
        )

        // 必须命中深处的第二处实例，严禁被开头的实例误导归零
        assertEquals(FuzzyAnchorResult.MatchConfidence.CONTEXT_FULL, result.confidence)
        assertEquals(secondOccurrence, result.startOffset)
    }

    @Test
    fun resolveAnchor_handlesZeroWidthSpacesAndNonBreakingSpaces() {
        // 包含不换行空格   与零宽空格 ​ 的排版文本
        val textWithSpecialSpaces = "命运的转折点 ​悄然降临。"
        val selected = "转折点悄然降临"

        val result = FuzzyAnchoringEngine.resolveAnchor(
            fullChapterText = textWithSpecialSpaces,
            originalStartOffset = 2,
            originalEndOffset = 2 + selected.length,
            selectedText = selected,
            prefixText = "命运的",
            suffixText = "。"
        )

        assertEquals(FuzzyAnchorResult.MatchConfidence.CONTEXT_FULL, result.confidence)
        assertEquals(textWithSpecialSpaces.indexOf("转折点"), result.startOffset)
    }
}
