package com.dollchestra.aperire.data.parser.epub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubArchiveTest {

    @Test
    fun testFiltersMacOsAndHiddenFiles() {
        val tempZip = File.createTempFile("test_hidden_files_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("content.xhtml"))
            zip.write("<html><body>Valid</body></html>".toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("__MACOSX/content.xhtml"))
            zip.write("junk".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("Text/._chapter.xhtml"))
            zip.write("resource fork".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("Text/.DS_Store"))
            zip.write("mac ds".toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            assertTrue("正常条目应被索引", archive.hasEntry("content.xhtml"))
            assertFalse("__MACOSX 条目应被过滤", archive.hasEntry("__MACOSX/content.xhtml"))
            assertFalse("._ 条目应被过滤", archive.hasEntry("Text/._chapter.xhtml"))
            assertFalse(".DS_Store 应被过滤", archive.hasEntry("Text/.DS_Store"))
        }
    }

    @Test
    fun testCharsetHealingForGb18030AndShiftJis() {
        val tempZip = File.createTempFile("test_charset_heal_", ".epub").apply { deleteOnExit() }
        val gbText = "这是简体中文轻小说正文内容"
        val gbBytes = gbText.toByteArray(Charset.forName("GB18030"))

        val sjisHtml = """<?xml version="1.0" encoding="Shift_JIS"?><html><body>これは日本語のライトノベル本文です</body></html>"""
        val sjisBytes = sjisHtml.toByteArray(Charset.forName("Shift-JIS"))

        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            // 未显式声明编码的 GB18030 文件，触发 UTF-8 REPORT 抛出异常后真实降级至 GB18030 自愈
            zip.putNextEntry(ZipEntry("Text/gbk_chapter.xhtml"))
            zip.write(gbBytes)
            zip.closeEntry()

            // 声明了 Shift_JIS 的日文轻小说章节，由 detectEncoding 智能探测并严苛解码
            zip.putNextEntry(ZipEntry("Text/sjis_chapter.xhtml"))
            zip.write(sjisBytes)
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val decodedGb = archive.readText("Text/gbk_chapter.xhtml")
            assertEquals("GB18030 文本应被成功自愈解码", gbText, decodedGb)

            val decodedSjis = archive.readText("Text/sjis_chapter.xhtml")
            assertEquals("Shift-JIS 文本应被成功探测与解码", sjisHtml, decodedSjis)
        }
    }

    @Test
    fun testLargeIllustrationCacheRetention() {
        val tempZip = File.createTempFile("test_lru_large_image_", ".epub").apply { deleteOnExit() }
        // 构造一个 2MB 的高清彩插虚拟二进制数据
        val dummyImageBytes = ByteArray(2 * 1024 * 1024) { (it % 128).toByte() }

        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("Images/color_spread.jpg"))
            zip.write(dummyImageBytes)
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val firstRead = archive.readBytes("Images/color_spread.jpg")
            assertEquals(2 * 1024 * 1024, firstRead.size)

            // 第二次读取应直接命中内存热缓存（同引用）
            val secondRead = archive.readBytes("Images/color_spread.jpg")
            assertTrue("第二次读取应命中内存缓存", firstRead === secondRead)
        }
    }

    @Test
    fun testReadTextPrefixMidUtf8CharDoesNotFallbackToGb18030() {
        val tempZip = File.createTempFile("test_prefix_utf8_cut_", ".epub").apply { deleteOnExit() }
        val html = "<html><body><p>这是一段标准的UTF-8中文正文内容</p></body></html>"
        val utf8Bytes = html.toByteArray(Charsets.UTF_8)

        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("Text/ch1.xhtml"))
            zip.write(utf8Bytes)
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            // “这”在偏移 15..17 (3 字节)，在偏移 16 和 17 处截断处于汉字内部
            val prefixCut1 = archive.readTextPrefix("Text/ch1.xhtml", maxBytes = 16)
            assertEquals("<html><body><p>", prefixCut1)

            val prefixCut2 = archive.readTextPrefix("Text/ch1.xhtml", maxBytes = 17)
            assertEquals("<html><body><p>", prefixCut2)

            val prefixFullChar = archive.readTextPrefix("Text/ch1.xhtml", maxBytes = 18)
            assertEquals("<html><body><p>这", prefixFullChar)
        }
    }
}
