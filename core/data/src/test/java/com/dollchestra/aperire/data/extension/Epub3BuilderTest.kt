package com.dollchestra.aperire.data.extension

import com.dollchestra.aperire.data.extension.builder.Epub3BuildSpec
import com.dollchestra.aperire.data.extension.builder.Epub3Builder
import com.dollchestra.aperire.data.extension.builder.Epub3ChapterInput
import com.dollchestra.aperire.domain.extension.ClickableTag
import com.dollchestra.aperire.domain.extension.RemoteChapterCacheEntry
import com.dollchestra.aperire.domain.extension.RemoteTocNode
import com.dollchestra.aperire.domain.extension.RemoteWorkDetail
import com.dollchestra.aperire.domain.extension.WorkSerialStatus
import com.dollchestra.aperire.domain.extension.WritingModeHint
import com.dollchestra.aperire.domain.extension.computeChapterSyncDiff
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class Epub3BuilderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `builds valid vertical-rl EPUB 3 with stable chapter paths and nested nav`() {
        val output = File(tempFolder.root, "sample_source.epub")
        val spec = Epub3BuildSpec(
            bookUuid = "test-uuid-1234",
            detail = RemoteWorkDetail(
                workId = "999",
                title = "星降る図書館",
                authorName = "星野アカリ",
                description = "静かな夜の物語。",
                genre = "異世界ファンタジー",
                language = "ja",
                writingMode = WritingModeHint.VerticalRl,
                status = WorkSerialStatus.Ongoing,
                tags = listOf(ClickableTag("異世界")),
                webUrl = "https://source.example/works/999",
            ),
            chapters = listOf(
                Epub3ChapterInput(
                    chapterId = "1001",
                    title = "第一話 扉",
                    groupId = "g1",
                    groupTitle = "第一章 始まり",
                    bodyHtml = "<p>彼女は<ruby><rb>書庫</rb><rt>しょこ</rt></ruby>へ<em class=\"emphasisDots\">進んだ</em>。</p>",
                ),
                Epub3ChapterInput(
                    chapterId = "1002",
                    title = "第二話 栞",
                    groupId = "g1",
                    groupTitle = "第一章 始まり",
                    bodyHtml = "<p>銀の栞が光った。</p>",
                ),
            ),
        )

        Epub3Builder.build(spec, output)
        assertTrue(output.isFile)

        ZipFile(output).use { zip ->
            val entries = zip.entries().toList()
            assertEquals("mimetype", entries.first().name)
            assertEquals(ZipEntry.STORED, entries.first().method)

            val opf = zip.getInputStream(zip.getEntry("OEBPS/content.opf")).bufferedReader().readText()
            assertTrue(opf.contains("""page-progression-direction="rtl""""))
            assertTrue(opf.contains("<dc:language>ja</dc:language>"))
            assertTrue(opf.contains("Text/ep_1001.xhtml"))
            assertTrue(opf.contains("Text/ep_1002.xhtml"))

            val nav = zip.getInputStream(zip.getEntry("OEBPS/nav.xhtml")).bufferedReader().readText()
            assertTrue(nav.contains("第一章 始まり"))
            assertTrue(nav.contains("第一話 扉"))

            val css = zip.getInputStream(zip.getEntry("OEBPS/Styles/style.css")).bufferedReader().readText()
            assertTrue(css.contains("writing-mode: vertical-rl"))
            assertTrue(css.contains("text-emphasis-style: filled dot"))
            assertFalse(css.contains("font-family"))
            assertFalse(css.contains("background-color"))

            val ch1 = zip.getInputStream(zip.getEntry("OEBPS/Text/ep_1001.xhtml")).bufferedReader().readText()
            assertTrue(ch1.contains("<ruby><rb>書庫</rb><rt>しょこ</rt></ruby>"))
            assertTrue(ch1.contains("""class="emphasisDots""""))
        }
    }

    @Test
    fun `computeChapterSyncDiff selects only new and updated episodes`() {
        val remote = listOf(
            RemoteTocNode(id = "group:1", title = "第一章", isGroup = true),
            RemoteTocNode(id = "ep1", title = "1", isGroup = false, updatedAt = "2026-01-01T00:00:00Z"),
            RemoteTocNode(id = "ep2", title = "2", isGroup = false, updatedAt = "2026-02-01T00:00:00Z"),
            RemoteTocNode(id = "ep3", title = "3", isGroup = false, updatedAt = "2026-03-01T00:00:00Z"),
        )
        val cached = mapOf(
            "ep1" to RemoteChapterCacheEntry(
                bookUuid = "u1",
                chapterId = "ep1",
                orderIndex = 0,
                title = "1",
                remoteUpdatedAt = "2026-01-01T00:00:00Z",
                localFileName = "ep1.json",
                contentHash = "h1",
            ),
            "ep2" to RemoteChapterCacheEntry(
                bookUuid = "u1",
                chapterId = "ep2",
                orderIndex = 1,
                title = "2",
                remoteUpdatedAt = "2026-01-15T00:00:00Z",
                localFileName = "ep2.json",
                contentHash = "h2",
            ),
        )

        val diff = computeChapterSyncDiff(remote, cached)
        assertEquals(listOf("ep2", "ep3"), diff.map { it.id })

        val scopedDiff = computeChapterSyncDiff(remote, cached, selectedChapterIds = setOf("ep1", "ep3"))
        assertEquals(listOf("ep3"), scopedDiff.map { it.id })
    }
}
