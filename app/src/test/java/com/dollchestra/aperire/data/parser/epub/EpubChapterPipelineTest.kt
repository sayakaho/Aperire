package com.dollchestra.aperire.data.parser.epub

import com.dollchestra.aperire.domain.model.book.Chapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubChapterPipelineTest {

    private val pipeline = EpubChapterPipeline()
    @Test
    fun testTransformHtmlRemovesXmlProlog() {
        val input = """
            <?xml version="1.0" encoding="utf-8"?>
            <!DOCTYPE html>
            <html xmlns="http://www.w3.org/1999/xhtml">
            <head><title>Title</title></head>
            <body><p>Hello World</p></body>
            </html>
        """.trimIndent()

        val output = pipeline.transformHtml(input)
        assertFalse("不应包含 XML Prolog 声明", output.contains("<?xml"))
        assertTrue("应包含正文内容", output.contains("Hello World"))
    }

    @Test
    fun testTransformHtmlSvgImageWrapperTransformation() {
        val input = """
            <div class="illustration">
                <svg viewBox="0 0 1000 1500" width="100%" height="100%">
                    <image width="1000" height="1500" xlink:href="../Images/ill_001.jpg" />
                </svg>
            </div>
        """.trimIndent()

        val output = pipeline.transformHtml(input)
        assertFalse("SVG 包装容器应被替换", output.contains("<svg"))
        assertTrue("应提升为现代 img 标签", output.contains("""<img src="../Images/ill_001.jpg" class="viewport-img" decoding="async" loading="eager" alt="" />"""))
    }

    @Test
    fun testTransformHtmlEnsuresDecodingAsyncOnImages() {
        val input = """
            <p><img src="chapter1.png" alt="插图" /></p>
            <p><img src="chapter2.png" decoding="async" /></p>
        """.trimIndent()

        val output = pipeline.transformHtml(input)
        assertTrue("未声明 decoding 的图片应注入 decoding=\"async\"", output.contains("""<img src="chapter1.png" alt="插图" / decoding="async">""") || output.contains("""decoding="async""""))
        // 验证每一张图片都具备 decoding="async"
        val count = Regex("""decoding="async"""").findAll(output).count()
        assertEquals(2, count)
    }

    @Test
    fun testTransformHtmlSvgImageXlinkFallback() {
        val input = """
            <svg viewBox="0 0 100 100">
                <rect width="100" height="100" fill="none" />
                <image width="100" height="100" xlink:href="graphic.png" />
            </svg>
        """.trimIndent()

        val output = pipeline.transformHtml(input)
        assertTrue("普通 SVG 内部 image 标签应补齐 href 属性", output.contains("""href="graphic.png""""))
    }

    @Test
    fun testMergeSplitHtmlScopesIdsAndFragmentsOfLaterParts() {
        val tempZip = File.createTempFile("test_split_ids_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("Text/part1.xhtml"))
            zip.write("""
                <html>
                <head><title>第一章</title></head>
                <body><p id="lead">Part 1</p><a href="#note">见注</a></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("Text/part2.xhtml"))
            zip.write("""
                <html>
                <head><title>第一章</title></head>
                <body><p id="lead">Part 2</p><p id="note">Part 2 note</p><a href="#lead">回看</a></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val merged = pipeline.mergeSplitHtml(
                archive,
                listOf("Text/part1.xhtml", "Text/part2.xhtml"),
                chapterIndex = 0
            )

            // 分卷 2 的 id 必须加前缀，否则与分卷 1 同名 id 在合并后互相覆盖
            assertEquals("Part 1", merged.select("#lead").text())
            assertEquals("Part 2", merged.select("#part1_lead").text())
            assertEquals(1, merged.select("#part1_note").size)

            // 分卷 2 内的页内锚点必须同步指向加前缀后的目标
            assertEquals(1, merged.select("""a[href="#part1_lead"]""").size)
        }
    }

    @Test
    fun testMergeSplitHtmlKeepsCrossPartAnchorsIntact() {
        val tempZip = File.createTempFile("test_split_cross_anchor_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("Text/part1.xhtml"))
            zip.write("""<html><body><p>Part 1</p></body></html>""".trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("Text/part2.xhtml"))
            zip.write("""
                <html><body><p id="note">Note</p><a href="#shared">公共锚点</a><a href="#note">本卷锚点</a></body></html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val merged = pipeline.mergeSplitHtml(
                archive,
                listOf("Text/part1.xhtml", "Text/part2.xhtml"),
                chapterIndex = 0
            )

            // 指向分卷外部的锚点不能被误加前缀，否则链接全部失效
            assertEquals(1, merged.select("""a[href="#shared"]""").size)
            assertEquals(1, merged.select("""a[href="#part1_note"]""").size)
        }
    }

    @Test
    fun testMergeSplitHtmlPreservesStylesAndCombinesBodyNodes() {
        val tempZip = File.createTempFile("test_pipeline_split_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("Text/part1.xhtml"))
            zip.write("""
                <html xmlns="http://www.w3.org/1999/xhtml">
                <head>
                    <title>第一章</title>
                    <style>.style1 { color: red; }</style>
                    <link rel="stylesheet" href="../Styles/main.css"/>
                </head>
                <body>
                    <p class="style1">Part 1 Content</p>
                </body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("Text/part2.xhtml"))
            zip.write("""
                <html xmlns="http://www.w3.org/1999/xhtml">
                <head>
                    <title>第一章</title>
                    <style>.style2 { color: blue; }</style>
                    <link rel="stylesheet" href="../Styles/main.css"/>
                </head>
                <body>
                    <p class="style2">Part 2 Content</p>
                </body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val merged = pipeline.mergeSplitHtml(archive, listOf("Text/part1.xhtml", "Text/part2.xhtml"))

            // 1. 验证合并后包含两部分的样式定义
            assertTrue("应保留 part1 的内联样式", merged.contains(".style1 { color: red; }"))
            assertTrue("应合并 part2 的内联样式", merged.contains(".style2 { color: blue; }"))

            // 2. 验证 stylesheet 链接已去重
            val linkCount = Regex("""link rel="stylesheet"""").findAll(merged).count()
            assertEquals("相同 href 的 link 标签应被去重", 1, linkCount)

            // 3. 验证正文节点合并
            assertTrue("应包含第一部分正文", merged.contains("Part 1 Content"))
            assertTrue("应包含第二部分正文", merged.contains("Part 2 Content"))
        }
    }

    @Test
    fun testProcessChapterHtmlAndLruCaching() {
        val tempZip = File.createTempFile("test_pipeline_cache_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("chapter.xhtml"))
            zip.write("""
                <?xml version="1.0" encoding="utf-8"?>
                <html>
                <body><p>Cache Content</p></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val chapters = listOf(
                Chapter(
                    bookId = 42L,
                    index = 0,
                    title = "章",
                    resourcePath = "chapter.xhtml",
                    byteLength = 100L
                )
            )

            val result1 = pipeline.processChapterHtml(archive, 42L, "chapter.xhtml", chapters)
            val result2 = pipeline.processChapterHtml(archive, 42L, "chapter.xhtml", chapters)

            // 两次调用应返回相同内容且命中缓存
            assertEquals(result1, result2)
            assertFalse(result1.contains("<?xml"))

            // 清理缓存后重新生成依然正确
            pipeline.clearCache()
            val result3 = pipeline.processChapterHtml(archive, 42L, "chapter.xhtml", chapters)
            assertEquals(result1, result3)
        }
    }

    @Test
    fun testRebaseRelativeUrlsConvertsToAbsoluteNormalizedPaths() {
        val inputHtml = """
            <html>
            <head>
                <link rel="stylesheet" href="../Styles/style.css"/>
                <style>.c { color: red; }</style>
            </head>
            <body>
                <img src="../Images/pic1.jpg" alt="pic1" />
                <svg viewBox="0 0 100 100">
                    <image href="../Images/pic2.png" />
                    <image xlink:href="./pic3.png" />
                </svg>
            </body>
            </html>
        """.trimIndent()

        val doc = org.jsoup.Jsoup.parse(inputHtml)
        pipeline.rebaseRelativeUrls(doc, "OEBPS/Text/ch1.xhtml")

        val linkHref = doc.selectFirst("link[rel=stylesheet]")?.attr("href")
        assertEquals("/OEBPS/Styles/style.css", linkHref)

        val imgSrc = doc.selectFirst("img")?.attr("src")
        assertEquals("/OEBPS/Images/pic1.jpg", imgSrc)

        val svgImages = doc.select("image")
        assertEquals("/OEBPS/Images/pic2.png", svgImages[0].attr("href"))
        assertEquals("/OEBPS/Text/pic3.png", svgImages[1].attr("href"))
    }

    @Test
    fun testRebaseRelativeUrlsInjectsImageDimensions() {
        val tempZip = File.createTempFile("test_pipeline_dims_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            // 写入一个合法的 PNG 文件头 (宽 300, 高 500)
            val pngHeader = byteArrayOf(
                0x89.toByte(), 0x50.toByte(), 0x4E.toByte(), 0x47.toByte(),
                0x0D.toByte(), 0x0A.toByte(), 0x1A.toByte(), 0x0A.toByte(),
                0x00, 0x00, 0x00, 0x0D, // IHDR chunk length = 13
                'I'.code.toByte(), 'H'.code.toByte(), 'D'.code.toByte(), 'R'.code.toByte(),
                0x00, 0x00, 0x01, 0x2C, // width = 300
                0x00, 0x00, 0x01, 0xF4.toByte(), // height = 500
                0x08, 0x06, 0x00, 0x00, 0x00,
                0x00, 0x00, 0x00, 0x00 // dummy CRC
            )
            zip.putNextEntry(ZipEntry("OEBPS/Images/cover.png"))
            zip.write(pngHeader)
            zip.closeEntry()

            // 写入一个 SVG 文件 (viewBox 0 0 400 600)
            val svgContent = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 400 600"><rect width="100%" height="100%"/></svg>"""
            zip.putNextEntry(ZipEntry("OEBPS/Images/ill.svg"))
            zip.write(svgContent.toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val inputHtml = """
                <html>
                <body>
                    <img src="../Images/cover.png" alt="Cover" />
                    <img src="../Images/ill.svg" alt="Illustration" />
                    <img src="../Images/cover.png" width="100" height="150" alt="Preserve" />
                </body>
                </html>
            """.trimIndent()

            val doc = org.jsoup.Jsoup.parse(inputHtml)
            pipeline.rebaseRelativeUrls(doc, "OEBPS/Text/ch1.xhtml", archive, bookId = 1L)

            val imgs = doc.select("img")
            assertEquals(3, imgs.size)

            // 1. 验证 PNG 注入了提取的 300x500 固有宽高
            assertEquals("300", imgs[0].attr("width"))
            assertEquals("500", imgs[0].attr("height"))

            // 2. 验证 SVG 注入了 viewBox 的 400x600 宽高
            assertEquals("400", imgs[1].attr("width"))
            assertEquals("600", imgs[1].attr("height"))

            // 3. 验证原书已有有效宽高的标签保持原样，不被暴力覆盖
            assertEquals("100", imgs[2].attr("width"))
            assertEquals("150", imgs[2].attr("height"))
        }
    }

    @Test
    fun testMergeSplitHtmlWithStyleScopingAndRebasing() {
        val tempZip = File.createTempFile("test_split_scoping_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("OEBPS/Text/part1.xhtml"))
            zip.write("""
                <html>
                <head><style>.p1 { color: red; }</style></head>
                <body><img src="../Images/part1.png"/><p>Part 1</p></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("OEBPS/Text/part2.xhtml"))
            zip.write("""
                <html>
                <head><style>.p2 { color: blue; }</style></head>
                <body><img src="../Images/part2.png"/><p>Part 2</p></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val chapters = listOf(
                Chapter(
                    bookId = 1L,
                    index = 3,
                    title = "第三章",
                    resourcePath = "OEBPS/Text/part1.xhtml|OEBPS/Text/part2.xhtml",
                    byteLength = 200L
                )
            )

            val resultHtml = pipeline.processChapterHtml(archive, 1L, "OEBPS/Text/part1.xhtml", chapters)

            // 1. 验证相对路径已全部变为绝对路径
            assertTrue(resultHtml.contains("""src="/OEBPS/Images/part1.png""""))
            assertTrue(resultHtml.contains("""src="/OEBPS/Images/part2.png""""))

            // 2. 验证 style 标签打上了 data-chapter-index="3"
            assertTrue(resultHtml.contains("""data-chapter-index="3""""))

            // 3. 验证外壳直接包装标准 section.mr-chapter，杜绝多余的 #mr-active-stage 节点
            assertFalse("不应强行包裹 #mr-active-stage", resultHtml.contains("""id="mr-active-stage""""))
            assertTrue("应输出标准 section.mr-chapter 结构", resultHtml.contains("""<section class="mr-chapter""""))
            assertTrue(resultHtml.contains("""id="chapter-3""""))
        }
    }

    @Test
    fun testCleanPathPreservesHashInFilename() {
        val tempZip = File.createTempFile("test_hash_filename_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("Text/C#_Guide.xhtml"))
            zip.write("""
                <html>
                <head><title>C# Guide</title></head>
                <body><p>Welcome to C#</p></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val chapters = listOf(
                Chapter(
                    bookId = 1L,
                    index = 0,
                    title = "C# Guide",
                    resourcePath = "Text/C#_Guide.xhtml",
                    byteLength = 100L
                )
            )

            val resultHtml = pipeline.processChapterHtml(archive, 1L, "Text/C#_Guide.xhtml", chapters)
            assertTrue("文件名包含 # 时不应被截断，正文应被成功读取", resultHtml.contains("Welcome to C#"))
            assertTrue("外壳应包含正确的章节 ID", resultHtml.contains("""id="chapter-0""""))
        }
    }

    @Test
    fun testRebaseRelativeUrlsHandlesInlineStylesAndMediaTags() {
        val inputHtml = """
            <html>
            <head>
                <style>
                    body { background: url('../Images/bg_header.png'); }
                </style>
            </head>
            <body>
                <div style="background-image: url('../Images/box_bg.png'); color: black;">
                    <video src="../Media/video.mp4" poster="../Images/poster.jpg"></video>
                    <audio src="../Media/audio.mp3">
                        <source src="../Media/audio_fallback.mp3" type="audio/mpeg"/>
                    </audio>
                </div>
            </body>
            </html>
        """.trimIndent()

        val doc = org.jsoup.Jsoup.parse(inputHtml)
        pipeline.rebaseRelativeUrls(doc, "OEBPS/Text/ch1.xhtml")

        val divStyle = doc.selectFirst("div")?.attr("style")
        assertTrue("div 标签内联 style url 应被绝对化变基", divStyle?.contains("/OEBPS/Images/box_bg.png") == true)

        val videoSrc = doc.selectFirst("video")?.attr("src")
        assertEquals("/OEBPS/Media/video.mp4", videoSrc)

        val videoPoster = doc.selectFirst("video")?.attr("poster")
        assertEquals("/OEBPS/Images/poster.jpg", videoPoster)

        val audioSrc = doc.selectFirst("audio")?.attr("src")
        assertEquals("/OEBPS/Media/audio.mp3", audioSrc)

        val sourceSrc = doc.selectFirst("source")?.attr("src")
        assertEquals("/OEBPS/Media/audio_fallback.mp3", sourceSrc)
    }

    @Test
    fun testLruCacheKeyIncludesChapterIndex() {
        val tempZip = File.createTempFile("test_multi_anchor_cache_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("content.xhtml"))
            zip.write("""
                <html>
                <body>
                    <h2 id="sec1">Section 1</h2>
                    <p>Text 1</p>
                    <h2 id="sec2">Section 2</h2>
                    <p>Text 2</p>
                </body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val chapters = listOf(
                Chapter(
                    bookId = 10L,
                    index = 0,
                    title = "Sec 1",
                    resourcePath = "content.xhtml#sec1",
                    byteLength = 50L
                ),
                Chapter(
                    bookId = 10L,
                    index = 1,
                    title = "Sec 2",
                    resourcePath = "content.xhtml#sec2",
                    byteLength = 50L
                )
            )

            // 先后请求同文件的两个不同章节
            val res0 = pipeline.processChapterHtml(archive, 10L, "content.xhtml#sec1", chapters)
            val res1 = pipeline.processChapterHtml(archive, 10L, "content.xhtml#sec2", chapters)

            assertTrue("第0章外壳应带有 chapter-0", res0.contains("""id="chapter-0""""))
            assertTrue("第1章外壳应带有 chapter-1", res1.contains("""id="chapter-1""""))
        }
    }

    @Test
    fun testCleanPathPreservesHashInFilenameWithAnchor() {
        val tempZip = File.createTempFile("test_hash_filename_anchor_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("Text/C#_Guide.xhtml"))
            zip.write("""
                <html>
                <head><title>C# Guide</title></head>
                <body><h2 id="intro">Intro to C#</h2><p>Content</p></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val chapters = listOf(
                Chapter(
                    bookId = 1L,
                    index = 0,
                    title = "C# Guide Intro",
                    resourcePath = "Text/C#_Guide.xhtml#intro",
                    byteLength = 100L
                )
            )

            val resultHtml = pipeline.processChapterHtml(archive, 1L, "Text/C#_Guide.xhtml#intro", chapters)
            assertTrue("文件名包含 # 且带有锚点时，正文应被成功读取而不被截断为 C", resultHtml.contains("Intro to C#"))
            assertTrue("外壳应包含正确的章节 ID", resultHtml.contains("""id="chapter-0""""))
        }
    }

    @Test
    fun testRebaseRelativeUrlsHandlesTrackTag() {
        val inputHtml = """
            <html>
            <body>
                <video src="../Media/video.mp4">
                    <track src="../Media/subtitles_zh.vtt" kind="subtitles" srclang="zh"/>
                </video>
            </body>
            </html>
        """.trimIndent()

        val doc = org.jsoup.Jsoup.parse(inputHtml)
        pipeline.rebaseRelativeUrls(doc, "OEBPS/Text/ch1.xhtml")

        val trackSrc = doc.selectFirst("track")?.attr("src")
        assertEquals("/OEBPS/Media/subtitles_zh.vtt", trackSrc)
    }

    @Test
    fun testProcessChapterHtmlWithResolvedChapter() {
        val tempZip = File.createTempFile("test_pipeline_resolved_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("chapter_resolved.xhtml"))
            zip.write("""
                <?xml version="1.0" encoding="utf-8"?>
                <html>
                <head><title>Resolved Test</title></head>
                <body><p>Resolved Content</p></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val chapter = Chapter(
                bookId = 99L,
                index = 5,
                title = "第五章",
                resourcePath = "chapter_resolved.xhtml",
                byteLength = 100L
            )

            // 即使 chapters 列表为空，只要传入了 resolvedChapter，就能直接解析并包装出正确的 chapter-5
            val result1 = pipeline.processChapterHtml(
                archive = archive,
                bookId = 99L,
                targetPath = "chapter_resolved.xhtml",
                chapters = emptyList(),
                resolvedChapter = chapter
            )

            assertTrue("外壳应包含正确的章节 ID", result1.contains("""id="chapter-5""""))
            assertTrue("应包含正文内容", result1.contains("Resolved Content"))
            assertFalse("不应包含多余的舞台外壳", result1.contains("""id="mr-active-stage""""))
            assertTrue("应包含标准 section.mr-chapter 结构", result1.contains("""<section class="mr-chapter""""))
            assertTrue("应已被缓存", pipeline.isCached(99L, "chapter_resolved.xhtml", 5))

            // 第二次调用直接命中缓存
            val result2 = pipeline.processChapterHtml(
                archive = archive,
                bookId = 99L,
                targetPath = "chapter_resolved.xhtml",
                resolvedChapter = chapter
            )
            assertEquals("两次调用结果应完全一致并命中缓存", result1, result2)
        }
    }

    @Test
    fun testWrapInStageStructureUnwrapsLegacyActiveStage() {
        val inputHtml = """
            <html>
            <body>
                <div id="mr-active-stage">
                    <p>Paragraph inside legacy stage</p>
                </div>
            </body>
            </html>
        """.trimIndent()

        val doc = org.jsoup.Jsoup.parse(inputHtml)
        val resultHtml = pipeline.wrapInStageStructure(doc, 2)

        assertFalse("应剥离 #mr-active-stage", resultHtml.contains("""id="mr-active-stage""""))
        assertTrue("应包含标准 section.mr-chapter 结构", resultHtml.contains("""<section class="mr-chapter""""))
        assertTrue("应包含正确的章节 ID", resultHtml.contains("""id="chapter-2""""))
        assertTrue("应保留段落内容", resultHtml.contains("Paragraph inside legacy stage"))
    }

    @Test
    fun testWrapInStageStructureUnwrapsLegacyActiveStageEvenWhenSectionExists() {
        val inputHtml = """
            <html>
            <body>
                <div id="mr-active-stage">
                    <section class="mr-chapter">
                        <p>Nested section inside legacy stage</p>
                    </section>
                </div>
            </body>
            </html>
        """.trimIndent()

        val doc = org.jsoup.Jsoup.parse(inputHtml)
        val resultHtml = pipeline.wrapInStageStructure(doc, 7)

        assertFalse("外层 #mr-active-stage 必须被解包剥离", resultHtml.contains("""id="mr-active-stage""""))
        assertTrue("应保留标准 section.mr-chapter", resultHtml.contains("""class="mr-chapter""""))
        assertTrue("应补全正确的章节 ID", resultHtml.contains("""id="chapter-7""""))
        assertTrue(resultHtml.contains("""data-chapter-index="7""""))
        assertTrue(resultHtml.contains("Nested section inside legacy stage"))
    }
}
