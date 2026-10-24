package com.dollchestra.aperire.domain.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReaderBlockTest {

    @Test
    fun extractSnippet_extractsCorrectSnippetAtOffset() {
        val blocks = listOf(
            ReaderBlock.Text("第一段内容，包含一些文字。", TextType.Paragraph),
            ReaderBlock.Divider,
            ReaderBlock.Text("第二段开始，这里是重点。", TextType.Paragraph)
        )

        // "第一段内容，包含一些文字。" 在偏移 2 处切片，取 6 个字
        val snippet1 = blocks.extractSnippet(2, maxLength = 6)
        assertEquals("段内容，包含", snippet1)

        val firstBlockLen = "第一段内容，包含一些文字。".length
        // 第二块从偏移 firstBlockLen 开始，第二块内容为 "第二段开始，这里是重点。"
        // 偏移 firstBlockLen + 6 处对应的子串是 "这里是重点。"
        val snippet2 = blocks.extractSnippet(firstBlockLen + 6, maxLength = 6)
        assertEquals("这里是重点。", snippet2)
    }

    @Test
    fun extractSnippet_whenOffsetOutOfBounds_returnsNull() {
        val blocks = listOf(
            ReaderBlock.Text("简单测试文本。", TextType.Paragraph)
        )
        assertNull(blocks.extractSnippet(100))
        assertNull(blocks.extractSnippet(-1))
    }

    @Test
    fun readerPage_instantiatesCorrectly() {
        val blocks = listOf(ReaderBlock.Text("页面内容", TextType.Paragraph))
        val page = ReaderPage(
            chapterIndex = 0,
            pageIndex = 0,
            totalPagesInChapter = 5,
            blocks = blocks,
            startCharOffset = 0,
            endCharOffset = 4
        )

        assertEquals(0, page.chapterIndex)
        assertEquals(0, page.pageIndex)
        assertEquals(5, page.totalPagesInChapter)
        assertEquals(blocks, page.blocks)
        assertEquals(0, page.startCharOffset)
        assertEquals(4, page.endCharOffset)
    }
}
