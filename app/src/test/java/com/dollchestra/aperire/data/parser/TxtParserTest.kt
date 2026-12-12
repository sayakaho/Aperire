package com.dollchestra.aperire.data.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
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
    fun testParseContentToHtml() {
        val raw = """
            第一章 <风起 & 云涌>
            江畔"春草"青青。
            '剑客'独行 & 远望。
        """.trimIndent()

        val html = TxtParser.parseContentToHtml(raw, 1)
        val expected = "<section class=\"mr-chapter\" id=\"chapter-1\" data-chapter-index=\"1\">" +
            "<h2>第一章 &lt;风起 &amp; 云涌&gt;</h2>" +
            "<p>江畔&quot;春草&quot;青青。</p>" +
            "<p>&#39;剑客&#39;独行 &amp; 远望。</p>" +
            "</section>"
        assertEquals(expected, html)
    }

    @Test
    fun testExtractChaptersWithResourcePath() {
        val text = """
            序言内容
            第一章 风起云涌
            江畔春草青青。
            第二章 刀光剑影
            决战紫禁之巅。
        """.trimIndent()

        val inputStream = ByteArrayInputStream(text.toByteArray(Charsets.UTF_8))
        val chapters = TxtParser.extractChaptersWithCount(inputStream, Charsets.UTF_8).chapters

        assertEquals(3, chapters.size)
        assertEquals("chapter_0.html", chapters[0].resourcePath)
        assertEquals("chapter_1.html", chapters[1].resourcePath)
        assertEquals("chapter_2.html", chapters[2].resourcePath)
        assertEquals("chapter_0.html", chapters[0].primaryResourcePath)
        assertEquals("chapter_1.html", chapters[1].primaryResourcePath)
        assertEquals("chapter_2.html", chapters[2].primaryResourcePath)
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

            val tmp = File.createTempFile("txt_utf16_", ".txt").apply {
                writeBytes(fullBytes)
                deleteOnExit()
            }
            val ch1Html = FileInputStream(tmp).channel.use { ch ->
                TxtParser.loadChapterHtml(ch, charset.name(), chapters[1])
            }
            assertTrue(ch1Html.contains("<section class=\"mr-chapter\" id=\"chapter-1\" data-chapter-index=\"1\">"))
            assertTrue(ch1Html.contains("<h2>第一章 迎难而上</h2>"))
            assertTrue(ch1Html.contains("<p>她是最强剑客，凌驾于九天之上。</p>"))
        }
    }

    @Test
    fun testLoadChapterSnippet() {
        val text = """
            第一章 标题测试
            这是第一段内容，用来作为摘要提取测试。
            这是第二段内容。
        """.trimIndent()
        val bytes = text.toByteArray(Charsets.UTF_8)
        val chapters = TxtParser.extractChaptersWithCount(ByteArrayInputStream(bytes), Charsets.UTF_8).chapters
        assertEquals(1, chapters.size)

        val tmp = File.createTempFile("txt_snippet_", ".txt").apply {
            writeBytes(bytes)
            deleteOnExit()
        }
        val snippet = FileInputStream(tmp).channel.use { ch ->
            TxtParser.loadChapterSnippet(ch, "UTF-8", chapters[0], maxLength = 10)
        }
        assertEquals("这是第一段内容，用来", snippet)

        val textNoTitle = "没有标题的第一段内容\n第二段内容"
        val bytesNoTitle = textNoTitle.toByteArray(Charsets.UTF_8)
        val chaptersNoTitle = TxtParser.extractChaptersWithCount(ByteArrayInputStream(bytesNoTitle), Charsets.UTF_8).chapters
        val tmpNoTitle = File.createTempFile("txt_snippet_notitle_", ".txt").apply {
            writeBytes(bytesNoTitle)
            deleteOnExit()
        }
        val snippetNoTitle = FileInputStream(tmpNoTitle).channel.use { ch ->
            TxtParser.loadChapterSnippet(ch, "UTF-8", chaptersNoTitle[0], maxLength = 6)
        }
        assertEquals("没有标题的第", snippetNoTitle)
    }

    @Test
    fun testDetectCharsetWithTruncatedUtf8TrailingByteDoesNotFallbackToGbk() {
        val full = "这是标准UTF-8中文文本，用来测试在采样边界恰好切断多字节汉字时能否正确探测UTF-8而不误判为GB18030"
        val bytes = full.toByteArray(Charsets.UTF_8)
        // 切断最后 1 或 2 字节（处于末尾多字节汉字内部）
        val truncated = bytes.copyOf(bytes.size - 1)
        assertEquals(Charsets.UTF_8, TxtParser.detectCharset(truncated))
    }

    @Test
    fun testUtf8FastValidatorRejectsOverlongAndSurrogateSequences() {
        assertTrue(isValidUtf8("Hello 世界 🌍".toByteArray(Charsets.UTF_8)))
        // Overlong 2-byte encoding of ASCII '/' (0xC0 0xAF)
        assertTrue(!isValidUtf8(byteArrayOf(0xC0.toByte(), 0xAF.toByte())))
        // UTF-16 surrogate U+D800 encoded in UTF-8 (0xED 0xA0 0x80)
        assertTrue(!isValidUtf8(byteArrayOf(0xED.toByte(), 0xA0.toByte(), 0x80.toByte())))
    }
}
