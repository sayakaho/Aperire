package com.dollchestra.aperire.data.parser.epub

import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubMetadataParserTest {

    private fun createEpub(
        containerXml: String? = null,
        opfPath: String = "content.opf",
        opfContent: String,
        extraEntries: Map<String, ByteArray> = emptyMap()
    ): File {
        val tempZip = File.createTempFile("test_epub_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            if (containerXml != null) {
                zip.putNextEntry(ZipEntry("META-INF/container.xml"))
                zip.write(containerXml.toByteArray())
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry(opfPath))
            zip.write(opfContent.toByteArray())
            zip.closeEntry()
            for ((path, bytes) in extraEntries) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return tempZip
    }

    // =========================================================================
    // 1. 标准 EPUB 2.0 包文件解析 (opf:role, opf:file-as, meta cover, Calibre 系列)
    // =========================================================================
    @Test
    fun testStandardEpub2PackageWithCalibreSeriesAndCoverMeta() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" xmlns:opf="http://www.idpf.org/2007/opf" version="2.0" unique-identifier="BookId">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:identifier id="BookId">urn:uuid:98765432-1234-5678-1234-56789abcdef0</dc:identifier>
                    <dc:title>Spice and Wolf, Vol. 1</dc:title>
                    <dc:creator opf:role="aut" opf:file-as="Hasekura, Isuna">Isuna Hasekura</dc:creator>
                    <dc:creator opf:role="ill">Juu Ayakura</dc:creator>
                    <dc:contributor opf:role="trl">Paul Starr</dc:contributor>
                    <dc:publisher>ASCII Media Works</dc:publisher>
                    <dc:language>en</dc:language>
                    <meta name="calibre:series" content="Spice and Wolf"/>
                    <meta name="calibre:series_index" content="1.0"/>
                    <meta name="cover" content="cover-image-id"/>
                </metadata>
                <manifest>
                    <item id="cover-image-id" href="images/cover.jpg" media-type="image/jpeg"/>
                    <item id="ch1" href="text/ch1.xhtml" media-type="application/xhtml+xml"/>
                </manifest>
                <spine>
                    <itemref idref="ch1"/>
                </spine>
            </package>
        """.trimIndent()

        val epubFile = createEpub(
            opfPath = "OEBPS/content.opf",
            opfContent = opf,
            containerXml = """
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                    <rootfiles>
                        <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                    </rootfiles>
                </container>
            """.trimIndent()
        )

        EpubArchive.open(epubFile).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("Spice and Wolf, Vol. 1", pkg.title)
            assertEquals("Isuna Hasekura", pkg.author)
            assertEquals("Juu Ayakura", pkg.illustrator)
            assertEquals("Paul Starr", pkg.translator)
            assertEquals("Spice and Wolf", pkg.series)
            assertEquals(1.0f, pkg.seriesPosition)
            assertEquals("ASCII Media Works", pkg.publisher)
            assertEquals("en", pkg.language)
            assertEquals("98765432-1234-5678-1234-56789abcdef0", pkg.bookUuid)
            assertEquals("OEBPS/images/cover.jpg", pkg.coverPath)
            assertEquals("OEBPS/images/cover.jpg", EpubMetadataParser.findCoverPath(archive))
            assertEquals(listOf("OEBPS/text/ch1.xhtml"), pkg.spine)
        }
    }

    // =========================================================================
    // 2. 标准 EPUB 3.0 包文件解析 (refines 角色/标题/系列/ISBN, properties="cover-image")
    // =========================================================================
    @Test
    fun testStandardEpub3PackageWithRefinesAndCoverProperties() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="pub-id">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:identifier id="pub-id">urn:isbn:9784048660310</dc:identifier>
                    <dc:title id="title-main">Sword Art Online 1</dc:title>
                    <meta refines="#title-main" property="title-type">main</meta>
                    <dc:title id="title-sub">Aincrad</dc:title>
                    <meta refines="#title-sub" property="title-type">subtitle</meta>
                    <dc:creator id="creator-aut">Reki Kawahara</dc:creator>
                    <meta refines="#creator-aut" property="role" scheme="marc:relators">aut</meta>
                    <dc:creator id="creator-ill">abec</dc:creator>
                    <meta refines="#creator-ill" property="role">ill</meta>
                    <meta property="belongs-to-collection" id="series-c01">Sword Art Online</meta>
                    <meta refines="#series-c01" property="collection-type">series</meta>
                    <meta refines="#series-c01" property="group-position">1</meta>
                </metadata>
                <manifest>
                    <item id="cover-img" href="images/sao_cov.png" media-type="image/png" properties="cover-image"/>
                    <item id="c1" href="text/c1.xhtml" media-type="application/xhtml+xml"/>
                </manifest>
                <spine>
                    <itemref idref="c1"/>
                </spine>
            </package>
        """.trimIndent()

        val epubFile = createEpub(opfContent = opf)

        EpubArchive.open(epubFile).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("Sword Art Online 1", pkg.title)
            assertEquals("Aincrad", pkg.subtitle)
            assertEquals("Reki Kawahara", pkg.author)
            assertEquals("abec", pkg.illustrator)
            assertEquals("Sword Art Online", pkg.series)
            assertEquals(1f, pkg.seriesPosition)
            assertEquals("images/sao_cov.png", pkg.coverPath)
            assertEquals("9784048660310", pkg.isbn)
            assertEquals("images/sao_cov.png", EpubMetadataParser.findCoverPath(archive))
        }
    }

    // =========================================================================
    // 3. 复杂创作者场景: 多角色多创作者与非作者隔离 (MARC relator: edt, pbl, ill, trl)
    // =========================================================================
    @Test
    fun testComplexCreatorRolesAndNonAuthorIsolation() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" xmlns:opf="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Collaborative Anthology</dc:title>
                    <dc:creator opf:role="aut">Author One</dc:creator>
                    <dc:creator opf:role="aut">Author Two</dc:creator>
                    <dc:creator opf:role="ill">Illustrator Alpha</dc:creator>
                    <dc:contributor opf:role="ill">Illustrator Beta</dc:contributor>
                    <dc:contributor opf:role="trl">Translator Gamma</dc:contributor>
                    <dc:contributor opf:role="edt">Editor Delta</dc:contributor>
                    <dc:contributor opf:role="pbl">Publisher Epsilon</dc:contributor>
                </metadata>
                <manifest><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/></manifest>
                <spine><itemref idref="c1"/></spine>
            </package>
        """.trimIndent()

        val epubFile = createEpub(opfContent = opf)

        EpubArchive.open(epubFile).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("Author One / Author Two", pkg.author)
            assertEquals("Illustrator Alpha / Illustrator Beta", pkg.illustrator)
            assertEquals("Translator Gamma", pkg.translator)
        }
    }

    // =========================================================================
    // 4. 内嵌字符串前缀/后缀角色解析 (中日轻小说常见命名惯例)
    // =========================================================================
    @Test
    fun testInStringPrefixAndSuffixRoleParsing() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Light Novel Roles</dc:title>
                    <dc:creator>久慈マサムネ（著）</dc:creator>
                    <dc:creator>Hisasi (イラスト)</dc:creator>
                    <dc:creator>【作者】张三</dc:creator>
                    <dc:creator>[译] 李四</dc:creator>
                    <dc:creator>文: 王五</dc:creator>
                    <dc:creator>画: 赵六</dc:creator>
                    <dc:creator>插图: 钱七</dc:creator>
                    <dc:creator>翻译: 孙八</dc:creator>
                </metadata>
                <manifest><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/></manifest>
                <spine><itemref idref="c1"/></spine>
            </package>
        """.trimIndent()

        val epubFile = createEpub(opfContent = opf)

        EpubArchive.open(epubFile).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("久慈マサムネ / 张三 / 王五", pkg.author)
            assertEquals("Hisasi / 赵六 / 钱七", pkg.illustrator)
            assertEquals("李四 / 孙八", pkg.translator)
        }
    }

    // =========================================================================
    // 5. 分隔符多作者拆分与归一化 (' / ', ' & ', ', ', '、', ' and ')
    // =========================================================================
    @Test
    fun testDelimiterSeparatedCreatorNames() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Delimiter Test</dc:title>
                    <dc:creator>Author A / Author B</dc:creator>
                    <dc:creator>Author C &amp; Author D</dc:creator>
                    <dc:creator>Author E, Author F</dc:creator>
                    <dc:creator>Author G、Author H</dc:creator>
                    <dc:creator>Author I and Author J</dc:creator>
                </metadata>
                <manifest><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/></manifest>
                <spine><itemref idref="c1"/></spine>
            </package>
        """.trimIndent()

        val epubFile = createEpub(opfContent = opf)

        EpubArchive.open(epubFile).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals(
                "Author A / Author B / Author C / Author D / Author E / Author F / Author G / Author H / Author I / Author J",
                pkg.author
            )
        }
    }

    // =========================================================================
    // 6. 仅插画/仅译者/未知角色缺省处理
    // =========================================================================
    @Test
    fun testCreatorsDefaultingCleanlyWhenOnlyIllustratorOrTranslator() {
        val illustOnlyOpf = """
            <package xmlns="http://www.idpf.org/2007/opf" xmlns:opf="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Artbook</dc:title>
                    <dc:creator opf:role="ill">Solo Artist</dc:creator>
                </metadata>
                <manifest><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/></manifest>
                <spine><itemref idref="c1"/></spine>
            </package>
        """.trimIndent()

        val f1 = createEpub(opfContent = illustOnlyOpf)
        EpubArchive.open(f1).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertNull(pkg.author)
            assertEquals("Solo Artist", pkg.illustrator)
            assertNull(pkg.translator)
        }

        val translatorOnlyOpf = """
            <package xmlns="http://www.idpf.org/2007/opf" xmlns:opf="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Translated Work</dc:title>
                    <dc:creator opf:role="trl">Solo Translator</dc:creator>
                </metadata>
                <manifest><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/></manifest>
                <spine><itemref idref="c1"/></spine>
            </package>
        """.trimIndent()

        val f2 = createEpub(opfContent = translatorOnlyOpf)
        EpubArchive.open(f2).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertNull(pkg.author)
            assertNull(pkg.illustrator)
            assertEquals("Solo Translator", pkg.translator)
        }

        val unknownRoleOpf = """
            <package xmlns="http://www.idpf.org/2007/opf" xmlns:opf="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Unknown Role Work</dc:title>
                    <dc:creator opf:role="oth">Generic Person</dc:creator>
                </metadata>
                <manifest><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/></manifest>
                <spine><itemref idref="c1"/></spine>
            </package>
        """.trimIndent()

        val f3 = createEpub(opfContent = unknownRoleOpf)
        EpubArchive.open(f3).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("Generic Person", pkg.author)
            assertNull(pkg.illustrator)
            assertNull(pkg.translator)
        }
    }

    // =========================================================================
    // 7. 封面图片嗅探四层瀑布流优先级验证
    // =========================================================================
    @Test
    fun testCoverSniffingWaterfallPriorities() {
        // 7.1 Tier 1 (properties="cover-image") 压倒 Tier 2 (meta name="cover")
        val tier1OverTier2Opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Cover Test</dc:title>
                    <meta name="cover" content="meta-cov"/>
                </metadata>
                <manifest>
                    <item id="meta-cov" href="images/meta_cover.jpg" media-type="image/jpeg"/>
                    <item id="prop-cov" href="images/prop_cover.png" media-type="image/png" properties="cover-image"/>
                </manifest>
                <spine><itemref idref="meta-cov"/></spine>
            </package>
        """.trimIndent()

        val fTier1 = createEpub(
            opfContent = tier1OverTier2Opf,
            extraEntries = mapOf(
                "images/meta_cover.jpg" to byteArrayOf(0),
                "images/prop_cover.png" to byteArrayOf(0)
            )
        )
        EpubArchive.open(fTier1).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("images/prop_cover.png", pkg.coverPath)
            assertEquals("images/prop_cover.png", EpubMetadataParser.findCoverPath(archive))
        }

        // 7.2 Tier 2 (meta name="cover") 压倒 Tier 3 (guide reference)
        val tier2OverTier3Opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Cover Test Tier 2</dc:title>
                    <meta name="cover" content="meta-cov"/>
                </metadata>
                <manifest>
                    <item id="meta-cov" href="images/meta_cover.jpg" media-type="image/jpeg"/>
                    <item id="guide-page" href="cover_page.xhtml" media-type="application/xhtml+xml"/>
                </manifest>
                <spine><itemref idref="guide-page"/></spine>
                <guide>
                    <reference type="cover" title="Cover Page" href="cover_page.xhtml"/>
                </guide>
            </package>
        """.trimIndent()

        val fTier2 = createEpub(
            opfContent = tier2OverTier3Opf,
            extraEntries = mapOf(
                "images/meta_cover.jpg" to byteArrayOf(0),
                "cover_page.xhtml" to "<html><body><img src=\"images/guide_cover.jpg\"/></body></html>".toByteArray()
            )
        )
        EpubArchive.open(fTier2).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("images/meta_cover.jpg", pkg.coverPath)
        }

        // 7.3 Tier 3 (guide reference cover.xhtml with <img>)
        val tier3ImgOpf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Cover Test Tier 3 Img</dc:title>
                </metadata>
                <manifest>
                    <item id="cov-page" href="Text/cover.xhtml" media-type="application/xhtml+xml"/>
                    <item id="cov-img" href="Images/deep_cover.jpg" media-type="image/jpeg"/>
                </manifest>
                <spine><itemref idref="cov-page"/></spine>
                <guide>
                    <reference type="cover" title="Cover" href="Text/cover.xhtml"/>
                </guide>
            </package>
        """.trimIndent()

        val fTier3Img = createEpub(
            opfPath = "OEBPS/content.opf",
            opfContent = tier3ImgOpf,
            containerXml = """
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                    <rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles>
                </container>
            """.trimIndent(),
            extraEntries = mapOf(
                "OEBPS/Text/cover.xhtml" to """
                    <html xmlns="http://www.w3.org/1999/xhtml">
                    <body>
                        <img src="../Images/deep_cover.jpg" alt="Cover"/>
                    </body>
                    </html>
                """.trimIndent().toByteArray()
            )
        )
        EpubArchive.open(fTier3Img).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("OEBPS/Images/deep_cover.jpg", pkg.coverPath)
            assertEquals("OEBPS/Images/deep_cover.jpg", EpubMetadataParser.findCoverPath(archive))
        }

        // 7.4 Tier 3 (guide reference cover.xhtml with SVG <image xlink:href>)
        val tier3SvgOpf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Cover Test Tier 3 SVG</dc:title>
                </metadata>
                <manifest>
                    <item id="cov-page" href="cover.xhtml" media-type="application/xhtml+xml"/>
                    <item id="cov-img" href="images/svg_cover.png" media-type="image/png"/>
                </manifest>
                <spine><itemref idref="cov-page"/></spine>
                <guide>
                    <reference type="cover" title="Cover" href="cover.xhtml"/>
                </guide>
            </package>
        """.trimIndent()

        val fTier3Svg = createEpub(
            opfContent = tier3SvgOpf,
            extraEntries = mapOf(
                "cover.xhtml" to """
                    <html><body>
                        <svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink">
                            <image xlink:href="images/svg_cover.png"/>
                        </svg>
                    </body></html>
                """.trimIndent().toByteArray()
            )
        )
        EpubArchive.open(fTier3Svg).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("images/svg_cover.png", pkg.coverPath)
            assertEquals("images/svg_cover.png", EpubMetadataParser.findCoverPath(archive))
        }

        // 7.5 Tier 4 (Manifest fallback 深度过滤装饰图标、表情与分割线)
        val tier4ManifestFallbackOpf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Cover Test Tier 4 Fallback</dc:title>
                </metadata>
                <manifest>
                    <item id="gaiji1" href="images/gaiji_01.png" media-type="image/png"/>
                    <item id="div1" href="images/divider_line.png" media-type="image/png"/>
                    <item id="ico1" href="images/icon_star.png" media-type="image/png"/>
                    <item id="real-cov" href="images/jacket_cover.jpg" media-type="image/jpeg"/>
                </manifest>
                <spine><itemref idref="gaiji1"/></spine>
            </package>
        """.trimIndent()

        val fTier4 = createEpub(opfContent = tier4ManifestFallbackOpf)
        EpubArchive.open(fTier4).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("images/jacket_cover.jpg", pkg.coverPath)
            assertEquals("images/jacket_cover.jpg", EpubMetadataParser.findCoverPath(archive))
        }
    }

    // =========================================================================
    // 8. 标题/副标题多重提取、HTML 实体转义解码与残留标签剥除
    // =========================================================================
    @Test
    fun testTitleAndSubtitleHtmlEntityDecodingAndTagStripping() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title id="title-main">&lt;b&gt;Re:Zero&lt;/b&gt; &amp; Starting Life in &#x2014; Another World &quot;Arc 1&quot;</dc:title>
                    <meta refines="#title-main" property="title-type">main</meta>
                    <dc:title id="title-sub">The &lt;i&gt;Beast&lt;/i&gt; of &quot;Sin&quot; &amp; Despair</dc:title>
                    <meta refines="#title-sub" property="title-type">subtitle</meta>
                </metadata>
                <manifest><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/></manifest>
                <spine><itemref idref="c1"/></spine>
            </package>
        """.trimIndent()

        val epubFile = createEpub(opfContent = opf)

        EpubArchive.open(epubFile).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("Re:Zero & Starting Life in — Another World \"Arc 1\"", pkg.title)
            assertEquals("The Beast of \"Sin\" & Despair", pkg.subtitle)
        }
    }

    // =========================================================================
    // 9. 系列与卷号提取 (EPUB 3 belongs-to-collection vs Calibre vs Sigil meta)
    // =========================================================================
    @Test
    fun testSeriesBelongsToCollectionAndSigilMetaFallback() {
        // 9.1 Sigil / 通用 meta name="series" 与 "series_index"
        val sigilOpf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Sigil Series Book</dc:title>
                    <meta name="series" content="Monogatari Series"/>
                    <meta name="series_index" content="4.5"/>
                </metadata>
                <manifest><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/></manifest>
                <spine><itemref idref="c1"/></spine>
            </package>
        """.trimIndent()

        val fSigil = createEpub(opfContent = sigilOpf)
        EpubArchive.open(fSigil).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("Monogatari Series", pkg.series)
            assertEquals(4.5f, pkg.seriesPosition)
        }

        // 9.2 负数或非法 series_index 安全拦截
        val invalidIndexOpf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Invalid Index Book</dc:title>
                    <meta name="calibre:series" content="Negative Index Series"/>
                    <meta name="calibre:series_index" content="-2.0"/>
                </metadata>
                <manifest><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/></manifest>
                <spine><itemref idref="c1"/></spine>
            </package>
        """.trimIndent()

        val fInvalid = createEpub(opfContent = invalidIndexOpf)
        EpubArchive.open(fInvalid).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("Negative Index Series", pkg.series)
            assertNull(pkg.seriesPosition)
        }
    }

    // =========================================================================
    // 10. 出版日期与事件优先级 (publication 优先于 modification; dcterms:issued)
    // =========================================================================
    @Test
    fun testDateEventPrioritization() {
        val opfDates = """
            <package xmlns="http://www.idpf.org/2007/opf" xmlns:opf="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Date Book</dc:title>
                    <dc:date opf:event="modification">2024-05-01</dc:date>
                    <dc:date opf:event="publication">2021-10-15</dc:date>
                </metadata>
                <manifest><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/></manifest>
                <spine><itemref idref="c1"/></spine>
            </package>
        """.trimIndent()

        val fDates = createEpub(opfContent = opfDates)
        EpubArchive.open(fDates).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("2021-10-15", pkg.publishDate)
        }

        val opfDcterms = """
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>EPUB 3 Date Book</dc:title>
                    <meta property="dcterms:issued">2022-08-20</meta>
                </metadata>
                <manifest><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/></manifest>
                <spine><itemref idref="c1"/></spine>
            </package>
        """.trimIndent()

        val fDcterms = createEpub(opfContent = opfDcterms)
        EpubArchive.open(fDcterms).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("2022-08-20", pkg.publishDate)
        }
    }

    // =========================================================================
    // 11. Book UUID 与 ISBN 提取瀑布流 (URN 前缀剥除与随机回退)
    // =========================================================================
    @Test
    fun testBookUuidAndIsbnExtractionWaterfall() {
        val opfIsbnAndUuid = """
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uuid-id">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:identifier id="uuid-id">URN:UUID:A1B2C3D4-E5F6-7890-ABCD-EF1234567890</dc:identifier>
                    <dc:identifier id="isbn-id">urn:isbn:978-0-123456-47-2</dc:identifier>
                    <dc:title>Identifiers Book</dc:title>
                </metadata>
                <manifest><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/></manifest>
                <spine><itemref idref="c1"/></spine>
            </package>
        """.trimIndent()

        val doc = Jsoup.parse(opfIsbnAndUuid, "", Parser.xmlParser())
        val extractedUuid = EpubMetadataParser.extractBookUuid(doc)
        assertEquals("a1b2c3d4-e5f6-7890-abcd-ef1234567890", extractedUuid)

        val f = createEpub(opfContent = opfIsbnAndUuid)
        EpubArchive.open(f).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("a1b2c3d4-e5f6-7890-abcd-ef1234567890", pkg.bookUuid)
            assertEquals("978-0-123456-47-2", pkg.isbn)
        }
    }

    // =========================================================================
    // 12. HTML 简介清洗为纯文本/Markdown 并忠实保留段落换行
    // =========================================================================
    @Test
    fun testHtmlDescriptionConversionPreservingParagraphs() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Description Book</dc:title>
                    <dc:description>&lt;p&gt;First line of first paragraph.&lt;br/&gt;Second line of first paragraph.&lt;/p&gt;&lt;p&gt;Second paragraph with &amp;ldquo;quotes&amp;rdquo; and &amp;amp; symbols.&lt;/p&gt;</dc:description>
                </metadata>
                <manifest><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/></manifest>
                <spine><itemref idref="c1"/></spine>
            </package>
        """.trimIndent()

        val epubFile = createEpub(opfContent = opf)

        EpubArchive.open(epubFile).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertNotNull(pkg.description)
            val desc = pkg.description!!
            assertTrue("Should contain first line", desc.contains("First line of first paragraph."))
            assertTrue("Should contain second line", desc.contains("Second line of first paragraph."))
            assertTrue("Should contain second paragraph", desc.contains("Second paragraph with “quotes” and & symbols."))
            assertFalse("Should not contain raw <p>", desc.contains("<p>"))
            assertFalse("Should not contain raw <br>", desc.contains("<br"))
            assertFalse("Should not contain raw &amp;", desc.contains("&amp;"))
        }
    }

    // =========================================================================
    // 13. Subject 标签聚合与去重
    // =========================================================================
    @Test
    fun testSubjectTagsAggregationAndDeduplication() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Subject Book</dc:title>
                    <dc:subject>Fantasy</dc:subject>
                    <dc:subject>  Adventure  </dc:subject>
                    <dc:subject>Fantasy</dc:subject>
                    <dc:subject>Magic</dc:subject>
                    <dc:subject></dc:subject>
                </metadata>
                <manifest><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/></manifest>
                <spine><itemref idref="c1"/></spine>
            </package>
        """.trimIndent()

        val epubFile = createEpub(opfContent = opf)

        EpubArchive.open(epubFile).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("Fantasy, Adventure, Magic", pkg.subjects)
        }
    }

    // =========================================================================
    // 14. 路径与容器鲁棒性 (container.xml 命名空间、子目录、URL 编码空格与加号)
    // =========================================================================
    @Test
    fun testContainerXmlPathRobustnessAndUrlEncoding() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Robustness Book</dc:title>
                </metadata>
                <manifest>
                    <item id="ch1" href="Text/Chapter%201%2BIntro.xhtml" media-type="application/xhtml+xml"/>
                    <item id="cov" href="Images/Cover%20Art.jpg" media-type="image/jpeg" properties="cover-image"/>
                </manifest>
                <spine>
                    <itemref idref="ch1"/>
                </spine>
            </package>
        """.trimIndent()

        val containerXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                <rootfiles>
                    <rootfile full-path="/OPS/Sub/package.opf" media-type="application/oebps-package+xml"/>
                </rootfiles>
            </container>
        """.trimIndent()

        val epubFile = createEpub(
            containerXml = containerXml,
            opfPath = "OPS/Sub/package.opf",
            opfContent = opf
        )

        EpubArchive.open(epubFile).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("Robustness Book", pkg.title)
            assertEquals("OPS/Sub/Images/Cover Art.jpg", pkg.coverPath)
            assertEquals(listOf("OPS/Sub/Text/Chapter 1+Intro.xhtml"), pkg.spine)
        }
    }

    // =========================================================================
    // 15. Rendition 版面、竖排与翻页方向 (page-progression-direction, writing-mode, layout)
    // =========================================================================
    @Test
    fun testRenditionPageProgressionAndWritingMode() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Japanese Light Novel</dc:title>
                    <meta name="primary-writing-mode" content="vertical-rl"/>
                    <meta property="rendition:layout">pre-paginated</meta>
                    <meta property="rendition:orientation">portrait</meta>
                    <meta property="rendition:spread">both</meta>
                    <meta property="rendition:flow">paginated</meta>
                </metadata>
                <manifest>
                    <item id="c1" href="Text/p1.xhtml" media-type="application/xhtml+xml"/>
                </manifest>
                <spine page-progression-direction="rtl">
                    <itemref idref="c1"/>
                </spine>
            </package>
        """.trimIndent()

        val epubFile = createEpub(opfContent = opf)
        EpubArchive.open(epubFile).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("rtl", pkg.pageProgressionDirection)
            assertEquals("vertical-rl", pkg.primaryWritingMode)
            assertEquals("pre-paginated", pkg.renditionLayout)
            assertEquals("portrait", pkg.renditionOrientation)
            assertEquals("both", pkg.renditionSpread)
            assertEquals("paginated", pkg.renditionFlow)
        }
    }

    // =========================================================================
    // 16. Spine 细化条目 (linear="no", properties="page-spread-left/right" 口绘跨页彩插)
    // =========================================================================
    @Test
    fun testSpineItemsWithLinearAndSpreadProperties() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Color Spreads Book</dc:title>
                </metadata>
                <manifest>
                    <item id="c_cover" href="Text/cover.xhtml" media-type="application/xhtml+xml"/>
                    <item id="spread_l" href="Text/spread_left.xhtml" media-type="application/xhtml+xml"/>
                    <item id="spread_r" href="Text/spread_right.xhtml" media-type="application/xhtml+xml"/>
                    <item id="ch1" href="Text/ch1.xhtml" media-type="application/xhtml+xml"/>
                </manifest>
                <spine>
                    <itemref idref="c_cover" linear="no"/>
                    <itemref idref="spread_l" properties="page-spread-left"/>
                    <itemref idref="spread_r" properties="page-spread-right"/>
                    <itemref idref="ch1"/>
                </spine>
            </package>
        """.trimIndent()

        val epubFile = createEpub(opfContent = opf)
        EpubArchive.open(epubFile).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals(4, pkg.spine.size)
            assertEquals(4, pkg.spineItems.size)

            val item0 = pkg.spineItems[0]
            assertEquals("Text/cover.xhtml", item0.fullPath)
            assertEquals("c_cover", item0.idref)
            assertEquals(false, item0.linear)
            assertNull(item0.properties)

            val item1 = pkg.spineItems[1]
            assertEquals("Text/spread_left.xhtml", item1.fullPath)
            assertEquals("spread_l", item1.idref)
            assertEquals(true, item1.linear)
            assertEquals("page-spread-left", item1.properties)

            val item2 = pkg.spineItems[2]
            assertEquals("Text/spread_right.xhtml", item2.fullPath)
            assertEquals("spread_r", item2.idref)
            assertEquals(true, item2.linear)
            assertEquals("page-spread-right", item2.properties)

            val item3 = pkg.spineItems[3]
            assertEquals("Text/ch1.xhtml", item3.fullPath)
            assertEquals("ch1", item3.idref)
            assertEquals(true, item3.linear)
            assertNull(item3.properties)
        }
    }

    // =========================================================================
    // 17. Guide 导航参考表提取 (<reference type="..." title="..." href="..."/>)
    // =========================================================================
    @Test
    fun testGuideReferencesExtraction() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Guide Book</dc:title>
                </metadata>
                <manifest>
                    <item id="cov" href="Text/cover.xhtml" media-type="application/xhtml+xml"/>
                    <item id="tp" href="Text/title.xhtml" media-type="application/xhtml+xml"/>
                    <item id="toc" href="Text/toc.xhtml" media-type="application/xhtml+xml"/>
                    <item id="txt" href="Text/ch1.xhtml" media-type="application/xhtml+xml"/>
                    <item id="col" href="Text/colophon.xhtml" media-type="application/xhtml+xml"/>
                </manifest>
                <spine>
                    <itemref idref="cov"/>
                    <itemref idref="tp"/>
                    <itemref idref="toc"/>
                    <itemref idref="txt"/>
                    <itemref idref="col"/>
                </spine>
                <guide>
                    <reference type="cover" title="封面" href="Text/cover.xhtml"/>
                    <reference type="title-page" title="扉页" href="Text/title.xhtml"/>
                    <reference type="toc" title="目次" href="Text/toc.xhtml"/>
                    <reference type="text" title="正文" href="Text/ch1.xhtml"/>
                    <reference type="colophon" title="奥付" href="Text/colophon.xhtml"/>
                </guide>
            </package>
        """.trimIndent()

        val epubFile = createEpub(opfContent = opf)
        EpubArchive.open(epubFile).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals(5, pkg.guideReferences.size)

            val refMap = pkg.guideReferences.associateBy { it.type }
            assertEquals("封面", refMap["cover"]?.title)
            assertEquals("Text/cover.xhtml", refMap["cover"]?.fullPath)

            assertEquals("扉页", refMap["title-page"]?.title)
            assertEquals("Text/title.xhtml", refMap["title-page"]?.fullPath)

            assertEquals("目次", refMap["toc"]?.title)
            assertEquals("Text/toc.xhtml", refMap["toc"]?.fullPath)

            assertEquals("正文", refMap["text"]?.title)
            assertEquals("Text/ch1.xhtml", refMap["text"]?.fullPath)

            assertEquals("奥付", refMap["colophon"]?.title)
            assertEquals("Text/colophon.xhtml", refMap["colophon"]?.fullPath)
        }
    }

    // =========================================================================
    // 18. 假名排序读音与 Sort 键提取 (file-as 标题与创作者)
    // =========================================================================
    @Test
    fun testFuriganaAndSortKanaFileAsExtraction() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title id="title-main">狼と香辛料</dc:title>
                    <meta refines="#title-main" property="title-type">main</meta>
                    <meta refines="#title-main" property="file-as">オオカミトコウシンリョウ</meta>
                    <dc:creator id="creator-aut">支倉凍砂</dc:creator>
                    <meta refines="#creator-aut" property="role">aut</meta>
                    <meta refines="#creator-aut" property="file-as">ハセクラ トイスナ</meta>
                </metadata>
                <manifest><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/></manifest>
                <spine><itemref idref="c1"/></spine>
            </package>
        """.trimIndent()

        val epubFile = createEpub(opfContent = opf)
        EpubArchive.open(epubFile).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("狼と香辛料", pkg.title)
            assertEquals("オオカミトコウシンリョウ", pkg.fileAsTitle)
            assertEquals("支倉凍砂", pkg.author)
            assertEquals("ハセクラ トイスナ", pkg.fileAsAuthor)
        }
    }

    // =========================================================================
    // 19. 轻小说底本文库与来源信息 (ebpaj:imprint, dc:source)
    // =========================================================================
    @Test
    fun testLightNovelImprintAndSource() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Sword Art Online</dc:title>
                    <dc:source>2009年4月10日初版発行（電撃文庫）</dc:source>
                    <meta name="ebpaj:imprint" content="電撃文庫"/>
                </metadata>
                <manifest><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/></manifest>
                <spine><itemref idref="c1"/></spine>
            </package>
        """.trimIndent()

        val epubFile = createEpub(opfContent = opf)
        EpubArchive.open(epubFile).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("電撃文庫", pkg.imprint)
            assertEquals("2009年4月10日初版発行（電撃文庫）", pkg.source)
        }
    }

    @Test
    fun testPrefixedOpfPackageMetadataCoverAndChapters() {
        val opf = """
            <?xml version='1.0' encoding='utf-8'?>
            <ns0:package xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:ns0="http://www.idpf.org/2007/opf" unique-identifier="BookId" version="3.0">
                <ns0:metadata>
                    <dc:title id="id">102期活動記録</dc:title>
                    <dc:identifier>uuid:33350253-89a8-4056-a64d-137dc7b38399</dc:identifier>
                    <dc:identifier id="BookId">urn:uuid:4aa0ed84-b0c8-11f0-a6b9-08bfb888ec3a</dc:identifier>
                    <dc:identifier ns0:scheme="ISBN">978-4-04-915000-1</dc:identifier>
                    <dc:language>zh</dc:language>
                    <dc:description>学园偶像俱乐部活动记录。</dc:description>
                    <dc:publisher>其他文库</dc:publisher>
                    <dc:date ns0:event="publication">2025-11-15</dc:date>
                    <dc:subject>校园</dc:subject>
                    <dc:subject>青春</dc:subject>
                    <dc:creator ns0:role="aut">みかみてれん</dc:creator>
                    <dc:creator ns0:role="ill">千種みのり</dc:creator>
                    <ns0:meta refines="#id" property="title-type">main</ns0:meta>
                    <ns0:meta name="cover" content="img207497.jpg" />
                    <ns0:meta property="belongs-to-collection" id="id-collection">102期活动记录</ns0:meta>
                    <ns0:meta refines="#id-collection" property="collection-type">series</ns0:meta>
                    <ns0:meta refines="#id-collection" property="group-position">1</ns0:meta>
                </ns0:metadata>
                <ns0:manifest>
                    <ns0:item href="Text/Cover.xhtml" id="Cover.xhtml" media-type="application/xhtml+xml" properties="svg" />
                    <ns0:item href="Text/chapter0.xhtml" id="chapter0.xhtml" media-type="application/xhtml+xml" />
                    <ns0:item href="Text/chapter1.xhtml" id="chapter1.xhtml" media-type="application/xhtml+xml" />
                    <ns0:item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav" />
                    <ns0:item href="Images/207497.jpg" id="img207497.jpg" media-type="image/jpeg" />
                </ns0:manifest>
                <ns0:spine>
                    <ns0:itemref idref="Cover.xhtml" />
                    <ns0:itemref idref="chapter0.xhtml" />
                    <ns0:itemref idref="chapter1.xhtml" />
                </ns0:spine>
                <ns0:guide>
                    <ns0:reference type="cover" title="封面" href="Text/Cover.xhtml" />
                </ns0:guide>
            </ns0:package>
        """.trimIndent()

        val containerXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <ns0:container version="1.0" xmlns:ns0="urn:oasis:names:tc:opendocument:xmlns:container">
                <ns0:rootfiles>
                    <ns0:rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                </ns0:rootfiles>
            </ns0:container>
        """.trimIndent()

        val navHtml = """
            <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                <body>
                    <nav epub:type="toc">
                        <ol>
                            <li><a href="Text/Cover.xhtml">封面</a></li>
                            <li><a href="Text/chapter0.xhtml">第 1 话 a falling star</a></li>
                            <li><a href="Text/chapter1.xhtml">第 2 话 Sparkly Spot</a></li>
                        </ol>
                    </nav>
                </body>
            </html>
        """.trimIndent()

        val epubFile = createEpub(
            containerXml = containerXml,
            opfPath = "OEBPS/content.opf",
            opfContent = opf,
            extraEntries = mapOf(
                "OEBPS/nav.xhtml" to navHtml.toByteArray(),
                "OEBPS/Images/207497.jpg" to byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()),
                "OEBPS/Text/Cover.xhtml" to "<html><body><img src='../Images/207497.jpg'/></body></html>".toByteArray(),
                "OEBPS/Text/chapter0.xhtml" to "<html><body><p>第一章正文内容。</p></body></html>".toByteArray(),
                "OEBPS/Text/chapter1.xhtml" to "<html><body><p>第二章正文内容。</p></body></html>".toByteArray()
            )
        )

        val parsed = EpubParser.parseEpub(epubFile, "Fallback")
        assertEquals("102期活動記録", parsed.title)
        assertEquals("みかみてれん", parsed.author)
        assertEquals("千種みのり", parsed.illustrator)
        assertEquals("学园偶像俱乐部活动记录。", parsed.description)
        assertEquals("其他文库", parsed.publisher)
        assertEquals("2025-11-15", parsed.publishDate)
        assertEquals("978-4-04-915000-1", parsed.isbn)
        assertEquals("zh", parsed.language)
        assertEquals("校园, 青春", parsed.subjects)
        assertEquals("102期活动记录", parsed.series)
        assertEquals(1.0f, parsed.seriesPosition)
        assertEquals("4aa0ed84-b0c8-11f0-a6b9-08bfb888ec3a", parsed.bookUuid)
        assertEquals("OEBPS/Images/207497.jpg", parsed.coverPath)
        assertEquals(3, parsed.chapters.size)
        assertEquals("第 1 话 a falling star", parsed.chapters[1].title)
        assertEquals("第 2 话 Sparkly Spot", parsed.chapters[2].title)
        assertTrue(parsed.wordCount > 0L)

        EpubArchive.open(epubFile).use { archive ->
            assertEquals("OEBPS/Images/207497.jpg", EpubMetadataParser.findCoverPath(archive))
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals(1, pkg.guideReferences.size)
            assertEquals("OEBPS/Text/Cover.xhtml", pkg.guideReferences[0].fullPath)
        }
    }

    @Test
    fun testPrefixedNcxAndSvgCoverExtraction() {
        val opf = """
            <opf:package xmlns:opf="http://www.idpf.org/2007/opf" xmlns:ns1="http://purl.org/dc/elements/1.1/" version="2.0" unique-identifier="uid">
                <opf:metadata>
                    <ns1:identifier id="uid">urn:uuid:11111111-2222-3333-4444-555555555555</ns1:identifier>
                    <ns1:title>Prefixed NCX Book</ns1:title>
                    <ns1:creator opf:role="aut">Test Author</ns1:creator>
                </opf:metadata>
                <opf:manifest>
                    <opf:item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                    <opf:item id="cover-page" href="Text/cover.xhtml" media-type="application/xhtml+xml"/>
                    <opf:item id="cover-img" href="Images/front.jpg" media-type="image/jpeg"/>
                    <opf:item id="ch1" href="Text/ch1.xhtml" media-type="application/xhtml+xml"/>
                </opf:manifest>
                <opf:spine toc="ncx">
                    <opf:itemref idref="cover-page"/>
                    <opf:itemref idref="ch1"/>
                </opf:spine>
            </opf:package>
        """.trimIndent()

        val ncx = """
            <?xml version="1.0" encoding="UTF-8"?>
            <ncx:ncx xmlns:ncx="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
                <ncx:navMap>
                    <ncx:navPoint id="p1" playOrder="1">
                        <ncx:navLabel><ncx:text>序章</ncx:text></ncx:navLabel>
                        <ncx:content src="Text/ch1.xhtml"/>
                    </ncx:navPoint>
                </ncx:navMap>
            </ncx:ncx>
        """.trimIndent()

        val svgCover = """
            <xhtml:html xmlns:xhtml="http://www.w3.org/1999/xhtml">
                <xhtml:body>
                    <svg:svg xmlns:svg="http://www.w3.org/2000/svg" xmlns:ns1="http://www.w3.org/1999/xlink">
                        <svg:image width="800" height="1200" ns1:href="../Images/front.jpg"/>
                    </svg:svg>
                </xhtml:body>
            </xhtml:html>
        """.trimIndent()

        val epubFile = createEpub(
            opfPath = "OEBPS/content.opf",
            opfContent = opf,
            extraEntries = mapOf(
                "OEBPS/toc.ncx" to ncx.toByteArray(),
                "OEBPS/Text/cover.xhtml" to svgCover.toByteArray(),
                "OEBPS/Images/front.jpg" to byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()),
                "OEBPS/Text/ch1.xhtml" to "<html><body><p>正文</p></body></html>".toByteArray()
            )
        )

        val parsed = EpubParser.parseEpub(epubFile, "Fallback")
        assertEquals("Prefixed NCX Book", parsed.title)
        assertEquals("Test Author", parsed.author)
        assertEquals("OEBPS/Images/front.jpg", parsed.coverPath)
        assertEquals(2, parsed.chapters.size)
        assertEquals("序章", parsed.chapters[1].title)
    }
}
