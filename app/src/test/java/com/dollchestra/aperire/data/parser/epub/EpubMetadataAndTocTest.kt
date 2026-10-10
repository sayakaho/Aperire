package com.dollchestra.aperire.data.parser.epub

import com.dollchestra.aperire.ui.reader.host.EpubAssetProvider
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubMetadataAndTocTest {

    @Test
    fun testExtractBookUuidReturnsLowercase() {
        val opfContent = """
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="BookID">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:identifier id="BookID">URN:UUID:A1B2C3D4-E5F6-7890-ABCD-EF1234567890</dc:identifier>
                </metadata>
            </package>
        """.trimIndent()
        val doc = Jsoup.parse(opfContent, "", Parser.xmlParser())
        val uuid = EpubMetadataParser.extractBookUuid(doc)

        assertEquals("a1b2c3d4-e5f6-7890-abcd-ef1234567890", uuid)
    }

    @Test
    fun testAssetProviderMimeTypeMapping() {
        assertEquals("image/avif", EpubAssetProvider.getMimeType("cover.avif"))
        assertEquals("image/bmp", EpubAssetProvider.getMimeType("pic.bmp"))
        assertEquals("image/x-icon", EpubAssetProvider.getMimeType("favicon.ico"))
        assertEquals("audio/mpeg", EpubAssetProvider.getMimeType("voice.mp3"))
        assertEquals("audio/mp4", EpubAssetProvider.getMimeType("audio.m4a"))
        assertEquals("video/mp4", EpubAssetProvider.getMimeType("movie.mp4"))
        assertEquals("application/vnd.ms-fontobject", EpubAssetProvider.getMimeType("font.eot"))
        assertEquals("font/sfnt", EpubAssetProvider.getMimeType("font.sfnt"))
        assertEquals("font/otf", EpubAssetProvider.getMimeType("font.otf"))
        assertEquals("font/ttf", EpubAssetProvider.getMimeType("font.ttf"))
        assertEquals("font/woff2", EpubAssetProvider.getMimeType("font.woff2"))
    }

    @Test
    fun testFlattenTocFiltersParentChildDuplicatesWithoutAnchor() {
        val tocTree = listOf(
            EpubTocItem(
                title = "第一章 序幕",
                href = "OEBPS/Text/ch1.xhtml",
                children = listOf(
                    EpubTocItem(
                        title = "第一章 序幕 (重复)",
                        href = "OEBPS/Text/ch1.xhtml",
                        children = emptyList()
                    )
                )
            ),
            EpubTocItem(
                title = "第二章 进发",
                href = "OEBPS/Text/ch2.xhtml",
                children = listOf(
                    EpubTocItem(
                        title = "第一节 启程",
                        href = "OEBPS/Text/ch2.xhtml#section1",
                        children = emptyList()
                    )
                )
            )
        )

        val flat = EpubTocParser.flattenToc(tocTree)
        // 第一章的重复子节点应被过滤，第二章带锚点的子节点应被保留
        assertEquals(3, flat.size)
        assertEquals("第一章 序幕", flat[0].title)
        assertEquals("第二章 进发", flat[1].title)
        assertEquals("第一节 启程", flat[2].title)
        assertEquals("OEBPS/Text/ch2.xhtml#section1", flat[2].href)
    }

    @Test
    fun testBuildChaptersPreservesAnchorAndDoesNotResetToPrologue() {
        val tempZip = File.createTempFile("test_toc_anchors_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("content.opf"))
            zip.write("""
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                    <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>测试书籍</dc:title></metadata>
                    <manifest>
                        <item id="c1" href="multi.xhtml" media-type="application/xhtml+xml"/>
                        <item id="c2" href="subsequent.xhtml" media-type="application/xhtml+xml"/>
                        <item id="nav" href="nav.xhtml" properties="nav" media-type="application/xhtml+xml"/>
                    </manifest>
                    <spine>
                        <itemref idref="c1"/>
                        <itemref idref="c2"/>
                    </spine>
                </package>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("multi.xhtml"))
            zip.write("<html><body><h2 id='a1'>A1</h2><h2 id='a2'>A2</h2></body></html>".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("subsequent.xhtml"))
            zip.write("<html><body><p>Subsequent Content</p></body></html>".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("nav.xhtml"))
            zip.write("""
                <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                <body>
                    <nav epub:type="toc">
                        <ol>
                            <li><a href="multi.xhtml#a1">切片 1</a></li>
                            <li><a href="multi.xhtml#a2">切片 2</a></li>
                        </ol>
                    </nav>
                </body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val packageInfo = EpubMetadataParser.parsePackage(archive, "测试书籍")
            val result = EpubTocParser.buildChapters(1L, packageInfo, archive)

            assertEquals(3, result.chapters.size)
            assertEquals("切片 1", result.chapters[0].title)
            assertEquals("multi.xhtml#a1", result.chapters[0].resourcePath)
            assertEquals("切片 2", result.chapters[1].title)
            assertEquals("multi.xhtml#a2", result.chapters[1].resourcePath)
            assertEquals("第 3 节", result.chapters[2].title)
            assertEquals("subsequent.xhtml", result.chapters[2].resourcePath)
        }
    }

    @Test
    fun testArchiveExtractEntryPathAndSplitHrefWithHash() {
        val tempZip = File.createTempFile("test_archive_hash_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("Text/C#_Guide.xhtml"))
            zip.write("<html><body>C#</body></html>".toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            assertEquals("Text/C#_Guide.xhtml", archive.extractEntryPath("Text/C#_Guide.xhtml"))
            assertEquals("Text/C#_Guide.xhtml", archive.extractEntryPath("Text/C#_Guide.xhtml#sec1"))

            val (file1, anchor1) = archive.splitHref("Text/C#_Guide.xhtml")
            assertEquals("Text/C#_Guide.xhtml", file1)
            assertEquals(null, anchor1)

            val (file2, anchor2) = archive.splitHref("Text/C#_Guide.xhtml#sec1")
            assertEquals("Text/C#_Guide.xhtml", file2)
            assertEquals("sec1", anchor2)
        }
    }

    @Test
    fun testBuildChaptersMatchesSpineWithHashInFilename() {
        val tempZip = File.createTempFile("test_spine_hash_toc_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("content.opf"))
            zip.write("""
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                    <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>C# Book</dc:title></metadata>
                    <manifest>
                        <item id="c1" href="Text/C%23_Guide.xhtml" media-type="application/xhtml+xml"/>
                        <item id="nav" href="Text/nav.xhtml" properties="nav" media-type="application/xhtml+xml"/>
                    </manifest>
                    <spine>
                        <itemref idref="c1"/>
                    </spine>
                </package>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("Text/C#_Guide.xhtml"))
            zip.write("<html><head><title>C# Chapter</title></head><body><h2 id='intro'>Intro</h2></body></html>".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("Text/nav.xhtml"))
            zip.write("""
                <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                <body>
                    <nav epub:type="toc">
                        <ol>
                            <li><a href="C%23_Guide.xhtml#intro">第一章 C# 入门</a></li>
                        </ol>
                    </nav>
                </body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "C# Book")
            val result = EpubTocParser.buildChapters(1L, pkg, archive)

            assertEquals(1, result.chapters.size)
            assertEquals("第一章 C# 入门", result.chapters[0].title)
            assertEquals("Text/C#_Guide.xhtml#intro", result.chapters[0].resourcePath)
        }
    }
}
