package com.dollchestra.aperire.data.parser.epub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubParserTest {

    @Test
    fun testExtractCoverWritesAtomicallyWithoutTempResidue() {
        val tempZip = File.createTempFile("test_cover_atomic_", ".epub").apply { deleteOnExit() }
        val coverBytes = ByteArray(64 * 1024) { (it % 251).toByte() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("Images/cover.png"))
            zip.write(coverBytes)
            zip.closeEntry()
        }

        val targetDir = File.createTempFile("cover_dir_", "").apply {
            delete()
            mkdirs()
            deleteOnExit()
        }
        val target = File(targetDir, "book_uuid.jpg")

        EpubArchive.open(tempZip).use { archive ->
            assertTrue(EpubParser.extractCover(archive, "Images/cover.png", target))
        }

        assertEquals(coverBytes.size.toLong(), target.length())
        // 临时文件不得遗留：失败半成品会被封面预检 (`length() > 0`) 误判为有效封面并永不重试
        val residue = targetDir.listFiles()?.filter { it.name != target.name }.orEmpty()
        assertTrue("封面目录不得残留临时文件：$residue", residue.isEmpty())
    }

    @Test
    fun testSplitChaptersWithIdenticalTitleMerged() {
        val tempZip = File.createTempFile("test_split_merge_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("META-INF/container.xml"))
            zip.write("""
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                    <rootfiles><rootfile full-path="content.opf" media-type="application/oebps-package+xml"/></rootfiles>
                </container>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("content.opf"))
            zip.write("""
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                    <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>测试分片合并</dc:title></metadata>
                    <manifest>
                        <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                        <item id="c1" href="chn_001.xhtml" media-type="application/xhtml+xml"/>
                        <item id="c2" href="chn_002.xhtml" media-type="application/xhtml+xml"/>
                        <item id="c3" href="chn_003.xhtml" media-type="application/xhtml+xml"/>
                    </manifest>
                    <spine toc="ncx">
                        <itemref idref="c1"/>
                        <itemref idref="c2"/>
                        <itemref idref="c3"/>
                    </spine>
                </package>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("toc.ncx"))
            zip.write("""
                <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
                    <navMap>
                        <navPoint id="p1" playOrder="1">
                            <navLabel><text>第一章 初始之地</text></navLabel>
                            <content src="chn_001.xhtml"/>
                        </navPoint>
                        <navPoint id="p2" playOrder="2">
                            <navLabel><text>第二章 远行</text></navLabel>
                            <content src="chn_003.xhtml"/>
                        </navPoint>
                    </navMap>
                </ncx>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("chn_001.xhtml"))
            zip.write("""
                <html xmlns="http://www.w3.org/1999/xhtml">
                <head><title>第一章 初始之地</title></head>
                <body><p>这是第一章前半部分</p></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("chn_002.xhtml"))
            zip.write("""
                <html xmlns="http://www.w3.org/1999/xhtml">
                <head><title>第一章 初始之地</title></head>
                <body><p>这是第一章后半部分</p></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("chn_003.xhtml"))
            zip.write("""
                <html xmlns="http://www.w3.org/1999/xhtml">
                <head><title>第二章 远行</title></head>
                <body><p>这是第二章内容</p></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        val bookInfo = EpubParser.parseEpub(tempZip, fallbackTitle = "测试分片合并")
        // chn_001 和 chn_002 title 相同且属于连续切片，应合并为 1 章；总章节数应为 2
        assertEquals(2, bookInfo.chapters.size)

        val ch1 = bookInfo.chapters[0]
        assertEquals("第一章 初始之地", ch1.title)
        assertEquals("chn_001.xhtml|chn_002.xhtml", ch1.resourcePath)
        assertEquals(listOf("chn_001.xhtml", "chn_002.xhtml"), ch1.resourcePaths)
        assertEquals("chn_001.xhtml", ch1.primaryResourcePath)

        val ch2 = bookInfo.chapters[1]
        assertEquals("第二章 远行", ch2.title)
        assertEquals("chn_003.xhtml", ch2.resourcePath)

        // 验证多切片通过 EpubChapterPipeline 合并后包含全部切片的内容
        EpubArchive.open(tempZip).use { archive ->
            val pipeline = EpubChapterPipeline()
            val mergedHtml = pipeline.processChapterHtml(archive, 1L, ch1.resourcePath!!, bookInfo.chapters)
            assertTrue("应包含第一章前半部分内容", mergedHtml.contains("这是第一章前半部分"))
            assertTrue("应包含第一章后半部分内容", mergedHtml.contains("这是第一章后半部分"))
        }
    }

    @Test
    fun testBookTitleNotMergedAcrossChapters() {
        val tempZip = File.createTempFile("test_book_title_protect_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("META-INF/container.xml"))
            zip.write("""
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                    <rootfiles><rootfile full-path="content.opf" media-type="application/oebps-package+xml"/></rootfiles>
                </container>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("content.opf"))
            zip.write("""
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                    <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>神秘复苏</dc:title></metadata>
                    <manifest>
                        <item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/>
                        <item id="c2" href="c2.xhtml" media-type="application/xhtml+xml"/>
                    </manifest>
                    <spine>
                        <itemref idref="c1"/>
                        <itemref idref="c2"/>
                    </spine>
                </package>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("c1.xhtml"))
            zip.write("""
                <html xmlns="http://www.w3.org/1999/xhtml">
                <head><title>神秘复苏</title></head>
                <body><h1>第一章 敲门声</h1><p>正文一</p></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("c2.xhtml"))
            zip.write("""
                <html xmlns="http://www.w3.org/1999/xhtml">
                <head><title>神秘复苏</title></head>
                <body><h1>第二章 绝境</h1><p>正文二</p></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        val bookInfo = EpubParser.parseEpub(tempZip, fallbackTitle = "神秘复苏")
        // 尽管两个文件的 <title> 都是书名，但它们拥有不同的 h1 章节标题且非书名，绝不能合并为同一章
        assertEquals(2, bookInfo.chapters.size)
        assertEquals("第一章 敲门声", bookInfo.chapters[0].title)
        assertEquals("第二章 绝境", bookInfo.chapters[1].title)
    }

    @Test
    fun testSeriesPositionZeroSupported() {
        val tempZip = File.createTempFile("test_series_zero_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("META-INF/container.xml"))
            zip.write("""
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                    <rootfiles><rootfile full-path="content.opf" media-type="application/oebps-package+xml"/></rootfiles>
                </container>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("content.opf"))
            zip.write("""
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                    <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>测试第0卷书籍</dc:title>
                        <meta property="belongs-to-collection" id="series">测试系列</meta>
                        <meta refines="#series" property="group-position">0</meta>
                    </metadata>
                    <manifest>
                        <item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/>
                    </manifest>
                    <spine>
                        <itemref idref="c1"/>
                    </spine>
                </package>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("c1.xhtml"))
            zip.write("""
                <html xmlns="http://www.w3.org/1999/xhtml">
                <head><title>第0章</title></head>
                <body><h1>序章</h1><p>正文</p></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        val bookInfo = EpubParser.parseEpub(tempZip, fallbackTitle = "测试第0卷书籍")
        assertEquals("测试系列", bookInfo.series)
        assertEquals(0.0f, bookInfo.seriesPosition)
    }
}



