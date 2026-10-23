package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.domain.model.book.Book
import com.dollchestra.aperire.domain.model.book.Chapter
import com.dollchestra.aperire.domain.model.reader.ReaderBlock
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BookParserRegistryTest {

    @Test
    fun testTxtParserResolution() {
        val parser = BookParserRegistry.getParser("txt")
        assertTrue(parser is TxtParser)

        val parserUpper = BookParserRegistry.getParser("TXT")
        assertTrue(parserUpper is TxtParser)

        val parserWithDot = BookParserRegistry.getParser(".txt")
        assertTrue(parserWithDot is TxtParser)
    }

    @Test
    fun testEpubParserResolution() {
        val parser = BookParserRegistry.getParser("epub")
        assertTrue(parser is EpubParser)

        val parserUpper = BookParserRegistry.getParser("EPUB")
        assertTrue(parserUpper is EpubParser)

        val parserWithDot = BookParserRegistry.getParser(".epub")
        assertTrue(parserWithDot is EpubParser)
    }

    @Test
    fun testIsSupported() {
        assertTrue(BookParserRegistry.isSupported("txt"))
        assertTrue(BookParserRegistry.isSupported("epub"))
        assertTrue(BookParserRegistry.isSupported(".TXT"))
        assertTrue(BookParserRegistry.isSupported(".EPUB"))
        assertFalse(BookParserRegistry.isSupported("pdf"))
        assertFalse(BookParserRegistry.isSupported("mobi"))
    }

    @Test(expected = IllegalStateException::class)
    fun testUnsupportedFormatThrows() {
        BookParserRegistry.getParser("docx")
    }

    @Test
    fun testCustomParserRegistration() {
        val dummyParser = object : BookParser {
            override fun canParse(extension: String): Boolean = extension == "dummy"
            override suspend fun parseBook(file: File, bookId: Long, fallbackTitle: String): ParsedBook =
                ParsedBook(title = "Dummy", format = "dummy", charset = "UTF-8", chapters = emptyList())
            override suspend fun loadChapterBlocks(file: File, book: Book, chapter: Chapter): List<ReaderBlock> =
                emptyList()
        }

        BookParserRegistry.register(dummyParser)
        assertTrue(BookParserRegistry.isSupported("dummy"))
        val resolved = BookParserRegistry.getParser("dummy")
        assertEquals(dummyParser, resolved)
    }

    @Test
    fun testTxtParserThroughInterface() = runBlocking {
        val tempFile = File.createTempFile("test_txt", ".txt")
        tempFile.deleteOnExit()
        tempFile.writeText("第一章 启程\n这是第一行正文。\n第二章 征途\n这是第二行正文。", Charsets.UTF_8)

        val parser: BookParser = BookParserRegistry.getParser("txt")
        val parsed = parser.parseBook(tempFile, bookId = 1L, fallbackTitle = "测试书")

        assertEquals("测试书", parsed.title)
        assertEquals("txt", parsed.format)
        assertEquals(2, parsed.chapters.size)

        val book = Book(
            id = 1L,
            title = parsed.title,
            fileUri = tempFile.absolutePath,
            fileSize = tempFile.length(),
            format = parsed.format,
            charset = parsed.charset,
            totalChapters = parsed.chapters.size
        )

        val blocksCh1 = parser.loadChapterBlocks(tempFile, book, parsed.chapters[0])
        assertTrue(blocksCh1.isNotEmpty())
    }
}
