package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.data.parser.epub.EpubChapterPipeline
import com.dollchestra.aperire.data.parser.epub.EpubParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubParserTest {

    private val sampleEpubPath = "/Users/oren/Downloads/人妻教师与班上女高中生陷入爱恋 - 02.epub"

    @Test
    fun testRealSampleMetadataAndChapters() {
        val sampleFile = File(sampleEpubPath)
        if (!sampleFile.exists()) return

        val bookInfo = EpubParser.parseEpub(sampleFile, bookId = 100L, fallbackTitle = "未命名书籍")

        // 1. 书名应准确匹配 title-main
        assertEquals("人妻教师与班上女高中生陷入爱恋 2", bookInfo.title)

        // 2. 作者匹配 role=aut
        assertEquals("入間人間", bookInfo.author)

        // 3. 系列与卷号匹配 EPUB 3 标准 (注意：原书为日文汉字「話」)
        assertEquals("人妻教師が教え子の女子高生にドはまりする話", bookInfo.series)
        assertEquals(2.0f, bookInfo.seriesPosition)
        assertNotNull(bookInfo.bookUuid)
        assertTrue("全书字数应大于0", bookInfo.wordCount > 0L)

        // 4. 章节列表解析
        assertTrue("章节数应大于等于 14", bookInfo.chapters.size >= 14)
        assertEquals("封面", bookInfo.chapters[0].title)
        assertEquals("OEBPS/Text/Cover.xhtml", bookInfo.chapters[0].resourcePath)

        // 5. 验证封面提取
        assertNotNull("解析出的 coverPath 不应为空", bookInfo.coverPath)
        val tempCoverFile = File.createTempFile("cover_test_", ".jpg").apply { deleteOnExit() }
        val extracted = EpubArchive.open(sampleFile).use { archive ->
            EpubParser.extractCover(archive, tempCoverFile)
        }
        assertTrue("封面提取必须成功", extracted)
        assertTrue("封面文件大小应大于 0", tempCoverFile.length() > 0)

        // 验证基于已解析 coverPath 的提取重载
        val tempCoverFileWithCoverPath = File.createTempFile("cover_test_path_", ".jpg").apply { deleteOnExit() }
        val extractedWithCoverPath = EpubParser.extractCover(sampleFile, bookInfo.coverPath, tempCoverFileWithCoverPath)
        assertTrue("基于 coverPath 提取必须成功", extractedWithCoverPath)
        assertEquals("两次提取文件大小必须一致", tempCoverFile.length(), tempCoverFileWithCoverPath.length())
    }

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

        val bookInfo = EpubParser.parseEpub(tempZip, bookId = 1L, fallbackTitle = "测试分片合并")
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

        val bookInfo = EpubParser.parseEpub(tempZip, bookId = 1L, fallbackTitle = "神秘复苏")
        // 尽管两个文件的 <title> 都是书名，但它们拥有不同的 h1 章节标题且非书名，绝不能合并为同一章
        assertEquals(2, bookInfo.chapters.size)
        assertEquals("第一章 敲门声", bookInfo.chapters[0].title)
        assertEquals("第二章 绝境", bookInfo.chapters[1].title)
    }

    @Test
    fun testMeimeiLifeSplitAggregation() {
        val file = File("/tmp/meimei.epub")
        if (!file.exists()) return

        val bookInfo = EpubParser.parseEpub(file, bookId = 8L, fallbackTitle = "妹妹人生 上")
        // 验证 0～15 章节合并了其全部 8 个切片文件 (chapter1.xhtml, ch1.xhtml, ch1_0001..ch1_0006)
        val ch0To15 = bookInfo.chapters.find { it.title == "0～15" }
        org.junit.Assert.assertNotNull("必须存在 0～15 章节", ch0To15)
        assertEquals(8, ch0To15!!.resourcePaths.size)
        assertTrue(ch0To15.resourcePaths.contains("OEBPS/Text/chapter1.xhtml"))
        assertTrue(ch0To15.resourcePaths.contains("OEBPS/Text/ch1.xhtml"))
        assertTrue(ch0To15.resourcePaths.contains("OEBPS/Text/ch1_0006.xhtml"))

        // 验证 16～18 章节合并了全部 6 个切片文件
        val ch16To18 = bookInfo.chapters.find { it.title == "16～18" }
        org.junit.Assert.assertNotNull(ch16To18)
        assertEquals(6, ch16To18!!.resourcePaths.size)

        // 验证整本书章节总数被聚合为 18 章（原 43 碎片）
        assertEquals(18, bookInfo.chapters.size)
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

        val bookInfo = EpubParser.parseEpub(tempZip, bookId = 999L, fallbackTitle = "测试第0卷书籍")
        assertEquals("测试系列", bookInfo.series)
        assertEquals(0.0f, bookInfo.seriesPosition)
    }
}



