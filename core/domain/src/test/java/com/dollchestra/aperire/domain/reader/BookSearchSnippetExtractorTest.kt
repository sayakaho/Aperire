package com.dollchestra.aperire.domain.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BookSearchSnippetExtractorTest {

    @Test
    fun extractWindowNormalizesWhitespaceAndKeepsHighlightBoundsAligned() {
        val source = "Prefix text before   the\n\tMagic   Lantern appears inside a very long paragraph for testing context trimming."
        val start = source.indexOf("Magic")
        val window = BookSearchSnippetExtractor.extractWindow(source, start, "Magic".length, leadingChars = 10, trailingChars = 12)

        assertTrue(window.text.startsWith("\u2026"))
        assertTrue(window.text.endsWith("\u2026"))
        assertEquals("Magic", window.text.substring(window.matchStart, window.matchEnd))
    }

    @Test
    fun findMatchesInBlocksComputesBlockIndexAndRespectsLimit() {
        val blocks = listOf(
            "第一章 初遇",
            "星光洒在古老的石桥上，星光微弱却温暖。",
            "无关的过渡段落。",
            "远处的星光再次闪烁。"
        )

        val allMatches = BookSearchSnippetExtractor.findMatchesInBlocks(
            chapterIndex = 3,
            chapterTitle = "第一章 初遇",
            blocks = blocks,
            query = "星光",
            maxMatches = 10
        )

        assertEquals(3, allMatches.size)
        assertEquals(1, allMatches[0].blockIndex)
        assertEquals(0, allMatches[0].occurrenceIndexInBlock)
        assertEquals(0, allMatches[0].occurrenceIndexInChapter)
        assertEquals(1, allMatches[1].blockIndex)
        assertEquals(1, allMatches[1].occurrenceIndexInBlock)
        assertEquals(1, allMatches[1].occurrenceIndexInChapter)
        assertEquals(3, allMatches[2].blockIndex)
        assertEquals(0, allMatches[2].occurrenceIndexInBlock)
        assertEquals(2, allMatches[2].occurrenceIndexInChapter)
        allMatches.forEach { match ->
            assertEquals("星光", match.snippet.substring(match.matchStartInSnippet, match.matchEndInSnippet))
        }

        val limited = BookSearchSnippetExtractor.findMatchesInBlocks(
            chapterIndex = 3,
            chapterTitle = "第一章 初遇",
            blocks = blocks,
            query = "星光",
            maxMatches = 2
        )
        assertEquals(2, limited.size)
    }
}
