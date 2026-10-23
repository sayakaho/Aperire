package com.dollchestra.aperire.domain.reader.math

import com.dollchestra.aperire.domain.model.book.Chapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ReaderPathMathTest {

    @Test
    fun normalizePath_handlesSlashesDotsAndBackslashes() {
        assertEquals("OEBPS/Text/chapter1.xhtml", ReaderPathMath.normalizePath("OEBPS/Text/chapter1.xhtml"))
        assertEquals("OEBPS/Text/chapter1.xhtml", ReaderPathMath.normalizePath("OEBPS\\Text\\chapter1.xhtml"))
        assertEquals("OEBPS/chapter1.xhtml", ReaderPathMath.normalizePath("/OEBPS/chapter1.xhtml"))
        assertEquals("OEBPS/chapter1.xhtml", ReaderPathMath.normalizePath("OEBPS/./chapter1.xhtml"))
        assertEquals("OEBPS/chapter1.xhtml", ReaderPathMath.normalizePath("OEBPS/Text/../chapter1.xhtml"))
        assertEquals("a/d", ReaderPathMath.normalizePath("a/b/c/../../d"))
        assertEquals("a", ReaderPathMath.normalizePath("../../a"))
    }

    @Test
    fun resolveRelative_resolvesBaseDirAndRelativePathCorrectly() {
        assertEquals(
            "OEBPS/Images/cover.jpg",
            ReaderPathMath.resolveRelative("OEBPS/Text", "../Images/cover.jpg")
        )
        assertEquals(
            "chapter1.xhtml",
            ReaderPathMath.resolveRelative("", "chapter1.xhtml")
        )
        assertEquals(
            "OEBPS/Text/chapter2.xhtml",
            ReaderPathMath.resolveRelative("OEBPS/Text/", "./chapter2.xhtml")
        )
    }

    @Test
    fun findChapterByPathOrAnchor_matchesExactPathWithoutAnchor() {
        val ch0 = Chapter(bookId = 1L, index = 0, title = "Chapter 1", resourcePath = "OEBPS/Text/ch01.xhtml")
        val ch1 = Chapter(bookId = 1L, index = 1, title = "Chapter 2", resourcePath = "OEBPS/Text/ch02.xhtml")
        val chapters = listOf(ch0, ch1)

        val found = ReaderPathMath.findChapterByPathOrAnchor(chapters, "OEBPS/Text/ch02.xhtml")
        assertNotNull(found)
        assertEquals(1, found?.index)

        // 大小写不敏感与多余斜杠
        val foundCase = ReaderPathMath.findChapterByPathOrAnchor(chapters, "/oebps/text/ch01.xhtml")
        assertNotNull(foundCase)
        assertEquals(0, foundCase?.index)
    }

    @Test
    fun findChapterByPathOrAnchor_matchesAnchorWithPriority() {
        val ch0 = Chapter(
            bookId = 1L,
            index = 0,
            title = "Section 1",
            resourcePath = "text/part.xhtml#sec1"
        )
        val ch1 = Chapter(
            bookId = 1L,
            index = 1,
            title = "Section 2",
            resourcePath = "text/part.xhtml#sec2"
        )
        val chapters = listOf(ch0, ch1)

        // 精准匹配 sec2
        val foundSec2 = ReaderPathMath.findChapterByPathOrAnchor(chapters, "text/part.xhtml#sec2")
        assertNotNull(foundSec2)
        assertEquals(1, foundSec2?.index)

        // 精准匹配 sec1
        val foundSec1 = ReaderPathMath.findChapterByPathOrAnchor(chapters, "text/part.xhtml#sec1")
        assertNotNull(foundSec1)
        assertEquals(0, foundSec1?.index)

        // 不存在的锚点回退到基准文件匹配首个匹配项
        val foundFallback = ReaderPathMath.findChapterByPathOrAnchor(chapters, "text/part.xhtml#unknown")
        assertNotNull(foundFallback)
        assertEquals(0, foundFallback?.index)

        // 完全不匹配的路径
        val foundNone = ReaderPathMath.findChapterByPathOrAnchor(chapters, "other.xhtml")
        assertNull(foundNone)
    }

    @Test
    fun findChapterByPathOrAnchor_handlesUrlEncodedPaths() {
        val ch0 = Chapter(
            bookId = 1L,
            index = 0,
            title = "Chapter 1",
            resourcePath = "Text/Chapter 01.xhtml"
        )
        val chapters = listOf(ch0)

        // 传入浏览器或 URL 编码后的路径 "Text/Chapter%2001.xhtml"
        val found = ReaderPathMath.findChapterByPathOrAnchor(chapters, "Text/Chapter%2001.xhtml")
        assertNotNull(found)
        assertEquals(0, found?.index)
    }
}
