package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.data.parser.txt.TxtParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.charset.Charset

class TxtParserTest {

    @Test
    fun testDetectCharsetUtf8() {
        val sampleUtf8 = "这是一段标准的中文UTF-8编码文本".toByteArray(Charsets.UTF_8)
        val charset = TxtParser.detectCharset(sampleUtf8)
        assertEquals(Charsets.UTF_8, charset)
    }

    @Test
    fun testDetectCharsetGbk() {
        val gbkCharset = Charset.forName("GBK")
        val sampleGbk = "这是一段GBK编码的中文小说内容".toByteArray(gbkCharset)
        val detected = TxtParser.detectCharset(sampleGbk)
        assertEquals(Charset.forName("GB18030"), detected)
    }

    @Test
    fun testMatchChapterTitle() {
        assertEquals("第一章 初始之旅", TxtParser.matchChapterTitle("第一章 初始之旅"))
        assertEquals("第105回 英雄相聚", TxtParser.matchChapterTitle("  第105回 英雄相聚  "))
        assertEquals("Chapter 1 Beginning", TxtParser.matchChapterTitle("Chapter 1 Beginning"))
        assertEquals("楔子", TxtParser.matchChapterTitle("楔子"))
        assertNull(TxtParser.matchChapterTitle("今天天气不错，我和朋友去散步。"))
    }

    @Test
    fun testExtractChapters() {
        val text = """
            序言内容，这里是前言部分。
            第一章 风起云涌
            江畔春草青青，剑客独行。
            第二章 刀光剑影
            决战紫禁之巅。
        """.trimIndent()

        val inputStream = ByteArrayInputStream(text.toByteArray(Charsets.UTF_8))
        val chapters = TxtParser.extractChaptersWithCount(inputStream, Charsets.UTF_8).chapters

        assertEquals(3, chapters.size)
        assertEquals("序言", chapters[0].title)
        assertEquals("第一章 风起云涌", chapters[1].title)
        assertEquals("第二章 刀光剑影", chapters[2].title)
    }

    @Test
    fun testParseContentToBlocks() {
        val raw = """
            第一章 风起云涌
            江畔春草青青。
            剑客独行。
        """.trimIndent()

        val blocks = TxtParser.parseContentToBlocks(raw)
        assertEquals(3, blocks.size)
        assertTrue(blocks[0] is com.dollchestra.aperire.domain.reader.ReaderBlock.Text)
    }

    @Test
    fun testParseContentToBlocksWithLeadingBlankLines() {
        val raw = "\r\n\r\n  第一章 风起云涌  \r\n江畔春草青青。\r\n"
        val blocks = TxtParser.parseContentToBlocks(raw)
        assertEquals(2, blocks.size)
        val titleBlock = blocks[0] as com.dollchestra.aperire.domain.reader.ReaderBlock.Text
        assertEquals("第一章 风起云涌", titleBlock.content)
        assertEquals(com.dollchestra.aperire.domain.reader.TextType.Title, titleBlock.type)

        val paragraphBlock = blocks[1] as com.dollchestra.aperire.domain.reader.ReaderBlock.Text
        assertEquals("　　江畔春草青青。", paragraphBlock.content)
        assertEquals(com.dollchestra.aperire.domain.reader.TextType.Paragraph, paragraphBlock.type)
    }

    @Test
    fun testExtractChaptersWithWindowsCrlf() {
        // Windows \r\n 换行符测试
        val text = "序言内容\r\n第一章 真实开篇\r\n正文内容第一行\r\n第二章 风暴来临\r\n正文第二行\r\n"
        val bytes = text.toByteArray(Charsets.UTF_8)
        val inputStream = ByteArrayInputStream(bytes)
        val chapters = TxtParser.extractChaptersWithCount(inputStream, Charsets.UTF_8).chapters

        assertEquals(3, chapters.size)
        assertEquals("序言", chapters[0].title)
        assertEquals("第一章 真实开篇", chapters[1].title)
        assertEquals("第二章 风暴来临", chapters[2].title)

        // 验证物理切片能否精准还原内容
        val ch1Bytes = bytes.sliceArray(chapters[1].startByteOffset.toInt() until (chapters[1].startByteOffset + chapters[1].byteLength).toInt())
        val ch1Text = String(ch1Bytes, Charsets.UTF_8)
        assertTrue(ch1Text.startsWith("第一章 真实开篇\r\n"))
        assertTrue(ch1Text.contains("正文内容第一行\r\n"))

        val ch2Bytes = bytes.sliceArray(chapters[2].startByteOffset.toInt() until (chapters[2].startByteOffset + chapters[2].byteLength).toInt())
        val ch2Text = String(ch2Bytes, Charsets.UTF_8)
        assertTrue(ch2Text.startsWith("第二章 风暴来临\r\n"))
        assertTrue(ch2Text.contains("正文第二行\r\n"))
    }

    @Test
    fun testDetectCharsetEmptyBytesReturnsUtf8() {
        assertEquals(Charsets.UTF_8, TxtParser.detectCharset(ByteArray(0)))
    }

    @Test
    fun testExtractChaptersUtf16LeAndBeWith0x0ALowByteCharacters() {
        // “上”(U+4E0A) 与 “强”(U+5F3A) 低字节均为 0x0A ('\n')，验证 UTF-16LE/BE 不会将汉字腰斩或错位
        val text = "序言 强者至上\r\n第一章 迎难而上\r\n她是最强剑客，凌驾于九天之上。\r\n第二章 至高无上\r\n终局之战。\r\n"

        for (charset in listOf(Charsets.UTF_16LE, Charsets.UTF_16BE)) {
            val bom = if (charset == Charsets.UTF_16LE) {
                byteArrayOf(0xFF.toByte(), 0xFE.toByte())
            } else {
                byteArrayOf(0xFE.toByte(), 0xFF.toByte())
            }
            val fullBytes = bom + text.toByteArray(charset)
            assertEquals(charset, TxtParser.detectCharset(fullBytes))

            val result = TxtParser.extractChaptersWithCount(ByteArrayInputStream(fullBytes), charset)
            val chapters = result.chapters
            assertEquals(3, chapters.size)
            assertEquals("序言", chapters[0].title)
            assertEquals("第一章 迎难而上", chapters[1].title)
            assertEquals("第二章 至高无上", chapters[2].title)

            val ch1Blocks = TxtParser.loadChapterBlocks(
                inputStreamProvider = { ByteArrayInputStream(fullBytes) },
                charsetName = charset.name(),
                chapter = chapters[1]
            )
            assertEquals(2, ch1Blocks.size)
            assertEquals("第一章 迎难而上", (ch1Blocks[0] as com.dollchestra.aperire.domain.reader.ReaderBlock.Text).content)
            assertEquals("　　她是最强剑客，凌驾于九天之上。", (ch1Blocks[1] as com.dollchestra.aperire.domain.reader.ReaderBlock.Text).content)
        }
    }

    @Test
    fun testDetectCharsetWithTruncatedUtf8TrailingByteDoesNotFallbackToGbk() {
        val full = "这是标准UTF-8中文文本，用来测试在采样边界恰好切断多字节汉字时能否正确探测UTF-8而不误判为GB18030"
        val bytes = full.toByteArray(Charsets.UTF_8)
        // 切断最后 1 或 2 字节（处于末尾多字节汉字内部）
        val truncated = bytes.copyOf(bytes.size - 1)
        assertEquals(Charsets.UTF_8, TxtParser.detectCharset(truncated))
    }
}
