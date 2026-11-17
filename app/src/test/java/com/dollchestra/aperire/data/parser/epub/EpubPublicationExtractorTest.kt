package com.dollchestra.aperire.data.parser.epub

import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpubPublicationExtractorTest {

    // region 1. Title, Subtitle, Original Title & File-As

    @Test
    fun testTitlesWithEpub3RefinesAndHtmlEntities() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title id="t-main">&lt;i&gt;Spice&lt;/i&gt; &amp; Wolf &quot;Vol. 1&quot;</dc:title>
                    <meta refines="#t-main" property="title-type">main</meta>
                    <meta refines="#t-main" property="file-as">オオカミトコウシンリョウ</meta>
                    <meta refines="#t-main" property="display-seq">1</meta>
                    <dc:title id="t-sub">The &lt;b&gt;Harvest&lt;/b&gt; of Holo</dc:title>
                    <meta refines="#t-sub" property="title-type">subtitle</meta>
                    <dc:title id="t-orig">&#x72fc;&#x3068;&#x9999;&#x8f9b;&#x6599;</dc:title>
                    <meta refines="#t-orig" property="title-type">original</meta>
                </metadata>
            </package>
        """.trimIndent()

        val doc = Jsoup.parse(opf, "", Parser.xmlParser())
        val titles = doc.select("dc|title, title")
        val metas = doc.select("meta")
        val refiningMetas = mutableMapOf<String, MutableMap<String, String>>()
        for (m in metas) {
            val ref = m.attr("refines").removePrefix("#").trim()
            val prop = m.attr("property").trim().lowercase()
            if (ref.isNotEmpty() && prop.isNotEmpty()) {
                refiningMetas.getOrPut(ref) { mutableMapOf() }[prop] = m.text().trim()
            }
        }

        val result = EpubPublicationExtractor.extractTitles(titles, metas, refiningMetas, "Fallback")
        assertEquals("Spice & Wolf \"Vol. 1\"", result.mainTitle)
        assertEquals("The Harvest of Holo", result.subtitle)
        assertEquals("狼と香辛料", result.originalTitle)
        assertEquals("オオカミトコウシンリョウ", result.fileAsTitle)
    }

    @Test
    fun testTitlesUnrefinedFallbackAndIdHints() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title id="main_title" opf:file-as="オーバーロード">Overlord</dc:title>
                    <dc:title id="sub_title">The Undead King</dc:title>
                    <meta name="original-title" content="オーバーロード"/>
                </metadata>
            </package>
        """.trimIndent()

        val doc = Jsoup.parse(opf, "", Parser.xmlParser())
        val titles = doc.select("dc|title, title")
        val metas = doc.select("meta")

        val result = EpubPublicationExtractor.extractTitles(titles, metas, emptyMap(), "Fallback")
        assertEquals("Overlord", result.mainTitle)
        assertEquals("The Undead King", result.subtitle)
        assertEquals("オーバーロード", result.originalTitle)
        assertEquals("オーバーロード", result.fileAsTitle)
    }

    // endregion

    // region 2. Series & Series Index

    @Test
    fun testSeriesBelongsToCollectionEpub3() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                <metadata>
                    <meta property="belongs-to-collection" id="c01">Sword Art Online</meta>
                    <meta refines="#c01" property="collection-type">series</meta>
                    <meta refines="#c01" property="group-position">14.5</meta>
                </metadata>
            </package>
        """.trimIndent()

        val doc = Jsoup.parse(opf, "", Parser.xmlParser())
        val metas = doc.select("meta")
        val refiningMetas = mapOf(
            "c01" to mapOf("collection-type" to "series", "group-position" to "14.5")
        )

        val series = EpubPublicationExtractor.extractSeries(metas, refiningMetas)
        assertEquals("Sword Art Online", series.name)
        assertEquals(14.5f, series.position)
    }

    @Test
    fun testSeriesCalibreAndSigilFallback() {
        val calibreOpf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                <metadata>
                    <meta name="calibre:series" content="Monogatari Series"/>
                    <meta name="calibre:series_index" content="3"/>
                </metadata>
            </package>
        """.trimIndent()

        val doc1 = Jsoup.parse(calibreOpf, "", Parser.xmlParser())
        val s1 = EpubPublicationExtractor.extractSeries(doc1.select("meta"), emptyMap())
        assertEquals("Monogatari Series", s1.name)
        assertEquals(3f, s1.position)

        val sigilOpf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                <metadata>
                    <meta name="series" content="Bakemonogatari"/>
                    <meta name="series_index" content="-1.0"/>
                </metadata>
            </package>
        """.trimIndent()

        val doc2 = Jsoup.parse(sigilOpf, "", Parser.xmlParser())
        val s2 = EpubPublicationExtractor.extractSeries(doc2.select("meta"), emptyMap())
        assertEquals("Bakemonogatari", s2.name)
        assertNull("Negative position should be rejected", s2.position)
    }

    // endregion

    // region 3. Book UUID & ISBN Extraction

    @Test
    fun testBookUuidMatchingUniqueIdentifierAndPrefixStripping() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="BookId">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:identifier id="BookId">URN:UUID:A1B2C3D4-E5F6-7890-ABCD-EF1234567890</dc:identifier>
                    <dc:identifier id="isbn-id">urn:isbn:978-4-04-100000-0</dc:identifier>
                </metadata>
            </package>
        """.trimIndent()

        val doc = Jsoup.parse(opf, "", Parser.xmlParser())
        val uuid = EpubPublicationExtractor.extractBookUuid(doc)
        assertEquals("a1b2c3d4-e5f6-7890-abcd-ef1234567890", uuid)

        val isbn = EpubPublicationExtractor.extractIsbn(doc.select("dc|identifier, identifier"), doc.select("meta"))
        assertEquals("978-4-04-100000-0", isbn)
    }

    // endregion

    // region 4. Dates, Publisher, Imprint, Source, Subjects, Description & Language

    @Test
    fun testPublishDatePrioritization() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" xmlns:opf="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:date opf:event="modification">2026-01-01</dc:date>
                    <dc:date opf:event="publication">2020-05-15</dc:date>
                </metadata>
            </package>
        """.trimIndent()

        val doc = Jsoup.parse(opf, "", Parser.xmlParser())
        val date = EpubPublicationExtractor.extractPublishDate(doc.selectFirst("metadata"), doc.select("meta"))
        assertEquals("2020-05-15", date)
    }

    @Test
    fun testPublisherImprintAndSource() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:publisher>KADOKAWA / ASCII Media Works</dc:publisher>
                    <meta property="ebpaj:imprint">電撃文庫</meta>
                    <dc:source>ISBN 978-4-04-866031-0 (First Print Edition)</dc:source>
                </metadata>
            </package>
        """.trimIndent()

        val doc = Jsoup.parse(opf, "", Parser.xmlParser())
        val metadataEl = doc.selectFirst("metadata")
        val metas = doc.select("meta")

        val publisher = EpubPublicationExtractor.extractPublisher(metadataEl, metas)
        val imprint = EpubPublicationExtractor.extractImprint(metadataEl, metas)
        val source = EpubPublicationExtractor.extractSource(doc, metadataEl)

        assertEquals("KADOKAWA / ASCII Media Works", publisher)
        assertEquals("電撃文庫", imprint)
        assertEquals("ISBN 978-4-04-866031-0 (First Print Edition)", source)
    }

    @Test
    fun testSubjectsAggregationAndDeduplication() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:subject>Fantasy, Adventure</dc:subject>
                    <dc:subject>Adventure、Isekai</dc:subject>
                    <dc:subject>Fantasy</dc:subject>
                </metadata>
            </package>
        """.trimIndent()

        val doc = Jsoup.parse(opf, "", Parser.xmlParser())
        val subjects = EpubPublicationExtractor.extractSubjects(doc.select("dc|subject, subject"))
        assertEquals("Fantasy, Adventure, Isekai", subjects)
    }

    @Test
    fun testCleanDescriptionPreservingParagraphsAndStrippingTags() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:description>&lt;script&gt;alert(1);&lt;/script&gt;&lt;style&gt;body { color: red; }&lt;/style&gt;&lt;p&gt;First line of first paragraph.&lt;br/&gt;Second line of first paragraph.&lt;/p&gt;&lt;p&gt;Second paragraph with &amp;ldquo;quotes&amp;rdquo; and &amp;amp; symbols.&lt;/p&gt;</dc:description>
                </metadata>
            </package>
        """.trimIndent()

        val doc = Jsoup.parse(opf, "", Parser.xmlParser())
        val clean = EpubPublicationExtractor.extractDescription(doc.selectFirst("metadata"))
        assertNotNull(clean)
        assertFalse(clean!!.contains("alert(1)"))
        assertFalse(clean.contains("body {"))
        assertTrue(clean.contains("First line of first paragraph.\nSecond line of first paragraph."))
        assertTrue(clean.contains("Second paragraph with “quotes” and & symbols."))
        assertFalse(clean.contains("<p>"))
        assertFalse(clean.contains("<br"))
    }

    @Test
    fun testLanguageNormalization() {
        assertEquals("zh-CN", EpubPublicationExtractor.extractLanguage("zh_CN, en"))
        assertEquals("ja", EpubPublicationExtractor.extractLanguage("ja; jp"))
        assertEquals("en-US", EpubPublicationExtractor.extractLanguage("en_US"))
    }

    // endregion

    // region 5. Rendition & Guide References

    @Test
    fun testRenditionAndPageProgressionRtl() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                <metadata>
                    <meta name="primary-writing-mode" content="vertical-rl"/>
                    <meta property="rendition:layout">reflowable</meta>
                    <meta property="rendition:orientation">portrait</meta>
                </metadata>
                <spine page-progression-direction="rtl">
                    <itemref idref="c1"/>
                </spine>
            </package>
        """.trimIndent()

        val doc = Jsoup.parse(opf, "", Parser.xmlParser())
        val rendition = EpubPublicationExtractor.extractRendition(doc.select("meta"), doc.selectFirst("spine"))

        assertEquals("rtl", rendition.pageProgressionDirection)
        assertEquals("vertical-rl", rendition.primaryWritingMode)
        assertEquals("reflowable", rendition.renditionLayout)
        assertEquals("portrait", rendition.renditionOrientation)
    }

    @Test
    fun testGuideReferences() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                <guide>
                    <reference type="cover" title="Cover" href="text/cover.xhtml"/>
                    <reference type="title-page" title="Title Page" href="text/title.xhtml#sec1"/>
                    <reference type="toc" title="Table of Contents" href="text/toc.xhtml"/>
                    <reference type="text" title="Beginning" href="text/start.xhtml?query=1"/>
                    <reference type="colophon" title="Colophon" href="text/colophon.xhtml"/>
                </guide>
            </package>
        """.trimIndent()

        val doc = Jsoup.parse(opf, "", Parser.xmlParser())
        val guide = EpubPublicationExtractor.extractGuideReferences(doc.selectFirst("guide"), opfDir = "OPS/")

        assertEquals("OPS/text/cover.xhtml", guide["cover"]?.fullPath)
        assertEquals("OPS/text/title.xhtml", guide["title-page"]?.fullPath)
        assertEquals("OPS/text/toc.xhtml", guide["toc"]?.fullPath)
        assertEquals("OPS/text/start.xhtml", guide["text"]?.fullPath)
        assertEquals("OPS/text/colophon.xhtml", guide["colophon"]?.fullPath)
    }

    // endregion
}
