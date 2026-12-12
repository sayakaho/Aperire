package com.dollchestra.aperire.domain.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsModelsTest {

    @Test
    fun splitChapterBlocks_splitsCjkAndLatinSentencesWithExactOffsets() {
        val block0 = "“你好，世界！”他说。第二句？"
        val block1 = "Version 2.0 is ready. Let's read!"
        val segments = TtsSegmentSplitter.splitChapterBlocks(
            chapterIndex = 3,
            blocks = listOf(block0, "   ", "...", block1)
        )

        assertEquals(5, segments.size)

        assertEquals(0, segments[0].blockIndex)
        assertEquals("“你好，世界！”", segments[0].text)
        assertEquals(segments[0].text, block0.substring(segments[0].startOffset, segments[0].endOffset))

        assertEquals(0, segments[1].blockIndex)
        assertEquals("他说。", segments[1].text)
        assertEquals(segments[1].text, block0.substring(segments[1].startOffset, segments[1].endOffset))

        assertEquals(0, segments[2].blockIndex)
        assertEquals("第二句？", segments[2].text)
        assertEquals(segments[2].text, block0.substring(segments[2].startOffset, segments[2].endOffset))

        assertEquals(3, segments[3].blockIndex)
        assertEquals("Version 2.0 is ready.", segments[3].text)
        assertEquals(segments[3].text, block1.substring(segments[3].startOffset, segments[3].endOffset))

        assertEquals(3, segments[4].blockIndex)
        assertEquals("Let's read!", segments[4].text)
        assertEquals(segments[4].text, block1.substring(segments[4].startOffset, segments[4].endOffset))
    }

    @Test
    fun splitChapterBlocks_breaksLongUnpunctuatedSentenceWithinMaxChars() {
        val longClause = "这是一个非常长的句子，".repeat(30)
        val segments = TtsSegmentSplitter.splitChapterBlocks(0, listOf(longClause))
        assertTrue(segments.size > 1)
        assertTrue(segments.all { it.text.length <= TtsSegmentSplitter.MAX_SEGMENT_CHARS })
    }

    @Test
    fun findStartSegmentIndex_locatesMatchingBlockAndOffset() {
        val blocks = listOf("第一句。第二句。", "第三句。第四句。")
        val segments = TtsSegmentSplitter.splitChapterBlocks(1, blocks)

        assertEquals(0, TtsSegmentSplitter.findStartSegmentIndex(segments, 0, 0))
        assertEquals(1, TtsSegmentSplitter.findStartSegmentIndex(segments, 0, 5))
        assertEquals(2, TtsSegmentSplitter.findStartSegmentIndex(segments, 1, 0))
        assertEquals(3, TtsSegmentSplitter.findStartSegmentIndex(segments, 1, 5))
    }
}
