package com.dollchestra.aperire.data.extension.builder

import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.extension.RemoteChapterContent
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineChapterBundleFormatterTest {

    @Test
    fun format_emitsTerminalSectionPreservesRubyAndStripsDangerousMarkup() {
        val content = RemoteChapterContent(
            chapterId = "ep-1",
            title = "第一話　旅立ち",
            groupTitle = "第一章",
            authorNoteBefore = """<p onclick="alert(1)">前書き<script>evil()</script></p>""",
            bodyHtml = """
                <p>これは<ruby>漢字<rt>かんじ</rt></ruby>と<em class="emphasisDots">強調</em>の本文です。</p>
                <p><a href="javascript:alert(1)" style="background:url(http://bad.example/x)">危険リンク</a></p>
                <iframe src="https://evil.example/embed"></iframe>
            """.trimIndent(),
            authorNoteAfter = "<p>後書き</p>",
        )

        val formatted = OnlineChapterBundleFormatter.format(
            content = content,
            chapterIndex = 3,
            resourcePrefix = "/book-uuid/",
        )
        val html = formatted.payload.sectionHtml
        val doc = Jsoup.parseBodyFragment(html)
        val section = doc.selectFirst("section.mr-chapter")!!

        assertEquals(3, formatted.payload.chapterIndex)
        assertEquals("chapter-3", section.id())
        assertEquals("3", section.attr("data-chapter-index"))
        assertEquals("第一章", section.selectFirst("p.chapter-group")?.text())
        assertEquals("第一話　旅立ち", section.selectFirst("h1.chapter-title")?.text())
        assertTrue(section.select("ruby rt").isNotEmpty())
        assertTrue(section.select("em.emphasisDots").isNotEmpty())
        assertTrue(section.select("script, iframe").isEmpty())
        assertFalse(html.contains("onclick"))
        assertFalse(html.contains("javascript:"))
        assertFalse(html.contains("url("))
    }

    @Test
    fun format_rewritesRemoteImagesToProxyPathsAndTracksImageUrlMap() {
        val imgUrl = "https://cdn.example.com/illust/hero.png?v=2"
        val protocolRelative = "//cdn.example.com/illust/sub.webp"
        val content = RemoteChapterContent(
            chapterId = "ep-2",
            title = "挿絵回",
            bodyHtml = """
                <p>本文</p>
                <img data-src="$imgUrl" srcset="ignored 2x" />
                <img src="$protocolRelative" />
                <img src="javascript:alert(1)" />
            """.trimIndent(),
        )

        val formatted = OnlineChapterBundleFormatter.format(
            content = content,
            chapterIndex = 0,
            resourcePrefix = "/uuid-a/",
        )

        val expectedRel1 = OnlineChapterBundleFormatter.buildProxyRelativePath(imgUrl)
        val expectedRel2 = OnlineChapterBundleFormatter.buildProxyRelativePath("https:$protocolRelative")
        assertTrue(expectedRel1.startsWith("ext-img/") && expectedRel1.endsWith(".png"))
        assertTrue(expectedRel2.startsWith("ext-img/") && expectedRel2.endsWith(".webp"))
        assertEquals(imgUrl, formatted.imageUrlMap[expectedRel1])
        assertEquals("https:$protocolRelative", formatted.imageUrlMap[expectedRel2])

        val doc = Jsoup.parseBodyFragment(formatted.payload.sectionHtml)
        val imgs = doc.select("img")
        assertEquals(2, imgs.size)
        assertEquals("/uuid-a/$expectedRel1", imgs[0].attr("src"))
        assertEquals("/uuid-a/$expectedRel2", imgs[1].attr("src"))
        assertFalse(imgs[0].hasAttr("srcset"))
    }

    @Test
    fun extractBlocksSearchAndCharCount_ignoreRubyAnnotations() {
        val content = RemoteChapterContent(
            chapterId = "ep-3",
            title = "星屑の夜",
            bodyHtml = """
                <p><ruby>星屑<rt>ほしくず</rt></ruby>が降る夜に歩いた。</p>
                <p>次の段落にも星屑が現れる。</p>
            """.trimIndent(),
        )

        val blocks = OnlineChapterBundleFormatter.extractBlocks(content)
        assertEquals(listOf("星屑の夜", "星屑が降る夜に歩いた。", "次の段落にも星屑が現れる。"), blocks)

        val charCount = OnlineChapterBundleFormatter.countReadableChars(content)
        assertEquals(("星屑の夜" + "星屑が降る夜に歩いた。" + "次の段落にも星屑が現れる。").length.toLong(), charCount)

        val chapter = Chapter(
            bookId = 1L,
            index = 2,
            title = content.title,
            startByteOffset = 0L,
            byteLength = 0L,
            remoteChapterId = "ep-3",
        )
        val matches = OnlineChapterBundleFormatter.searchChapter(
            chapter = chapter,
            content = content,
            query = "星屑",
            maxMatches = 10,
        )
        assertEquals(3, matches.size)
        assertEquals(listOf(0, 1, 2), matches.map { it.blockIndex })
    }
}
