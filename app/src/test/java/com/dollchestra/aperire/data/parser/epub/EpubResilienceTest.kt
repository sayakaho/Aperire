package com.dollchestra.aperire.data.parser.epub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubResilienceTest {

    @Test
    fun testBrokenContainerFallbackCaseInsensitiveSpineAndSpineTocId() {
        val tempZip = File.createTempFile("test_opf_toc_resilience_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("META-INF/container.xml"))
            zip.write(
                """
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                    <rootfiles>
                        <rootfile full-path="OEBPS/missing.opf" media-type="application/oebps-package+xml"/>
                    </rootfiles>
                </container>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("OEBPS/actual.opf"))
            zip.write(
                """
                <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                    <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>Resilient Book</dc:title>
                    </metadata>
                    <manifest>
                        <item id="custom_toc" href="toc.ncx" media-type="text/xml"/>
                        <item id="Ch1" href="Text/ch1.xhtml" media-type="application/xhtml+xml"/>
                        <item id="ghost" href="Text/missing.xhtml" media-type="application/xhtml+xml"/>
                    </manifest>
                    <spine toc="custom_toc">
                        <itemref idref="ghost"/>
                        <itemref idref="ch1"/>
                    </spine>
                </package>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("OEBPS/toc.ncx"))
            zip.write(
                """
                <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
                    <navMap>
                        <navPoint id="np1" playOrder="1">
                            <navLabel><text>真实第一章</text></navLabel>
                            <content src="Text/ch1.xhtml"/>
                        </navPoint>
                    </navMap>
                </ncx>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("OEBPS/Text/ch1.xhtml"))
            zip.write("<html><body><p>正文内容</p></body></html>".toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("Resilient Book", pkg.title)
            assertEquals("custom_toc", pkg.spineTocId)

            val result = EpubTocParser.buildChapters(pkg, archive)
            assertEquals(1, result.chapters.size)
            assertEquals("真实第一章", result.chapters[0].title)
            assertEquals("OEBPS/Text/ch1.xhtml", result.chapters[0].resourcePath)
        }
    }

    @Test
    fun testEmptySpineFallbackAndCoarseTocSliceMergeCap() {
        val emptySpineZip = File.createTempFile("test_empty_spine_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(emptySpineZip)).use { zip ->
            zip.putNextEntry(ZipEntry("content.opf"))
            zip.write(
                """
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                    <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>No Spine</dc:title>
                    </metadata>
                    <manifest>
                        <item id="nav" href="nav.xhtml" properties="nav" media-type="application/xhtml+xml"/>
                    </manifest>
                    <spine/>
                </package>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("nav.xhtml"))
            val ulNav = "<html><body><nav epub:type='toc'><ul>" +
                "<li><a href='Text/a.xhtml'>A</a></li></ul></nav></body></html>"
            zip.write(ulNav.toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("Text/a.xhtml"))
            zip.write("<html><body><p>Alpha</p></body></html>".toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(emptySpineZip).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            val result = EpubTocParser.buildChapters(pkg, archive)
            assertEquals(1, result.chapters.size)
            assertEquals("A", result.chapters[0].title)
            assertEquals("Text/a.xhtml", result.chapters[0].resourcePath)
        }

        val coarseZip = File.createTempFile("test_coarse_toc_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(coarseZip)).use { zip ->
            val manifestItems = (1..12).joinToString("\n") {
                """<item id="s$it" href="s$it.xhtml" media-type="application/xhtml+xml"/>"""
            }
            val spineRefs = (1..12).joinToString("\n") { """<itemref idref="s$it"/>""" }
            zip.putNextEntry(ZipEntry("content.opf"))
            zip.write(
                """
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                    <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>Coarse</dc:title>
                    </metadata>
                    <manifest>
                        $manifestItems
                        <item id="nav" href="nav.xhtml" properties="nav" media-type="application/xhtml+xml"/>
                    </manifest>
                    <spine>$spineRefs</spine>
                </package>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("nav.xhtml"))
            val olNav = "<html><body><nav epub:type='toc'><ol>" +
                "<li><a href='s1.xhtml'>Volume 1</a></li></ol></nav></body></html>"
            zip.write(olNav.toByteArray())
            zip.closeEntry()
            for (i in 1..12) {
                zip.putNextEntry(ZipEntry("s$i.xhtml"))
                zip.write("<html><body><p>Slice $i</p></body></html>".toByteArray())
                zip.closeEntry()
            }
        }

        EpubArchive.open(coarseZip).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            val result = EpubTocParser.buildChapters(pkg, archive)
            assertTrue(result.chapters.size >= 2)
            assertTrue(result.chapters.all { it.resourcePaths.size <= 8 })
        }
    }
}
