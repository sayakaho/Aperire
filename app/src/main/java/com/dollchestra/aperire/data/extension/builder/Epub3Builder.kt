package com.dollchestra.aperire.data.extension.builder

import com.dollchestra.aperire.domain.extension.RemoteWorkDetail
import com.dollchestra.aperire.domain.extension.WritingModeHint
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.zip.CRC32
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream

data class Epub3ChapterInput(
    val chapterId: String,
    val title: String,
    val bodyHtml: String,
    val groupId: String? = null,
    val groupTitle: String? = null,
    val authorNoteBefore: String? = null,
    val authorNoteAfter: String? = null,
)

data class Epub3Asset(
    val href: String,
    val mediaType: String,
    val bytes: ByteArray,
    val isCoverImage: Boolean = false,
)

data class Epub3BuildSpec(
    val bookUuid: String,
    val detail: RemoteWorkDetail,
    val chapters: List<Epub3ChapterInput>,
    val assets: List<Epub3Asset> = emptyList(),
)

/**
 * 标准 EPUB 3.0 打包器。
 *
 * 章节文件路径固定按 `chapterId` 命名（`Text/ep_<id>.xhtml`），确保连载增量追更重打包后
 * 旧章节定位与批注锚点不漂移；样式表仅提供竖排与傍点等语义辅助，不覆盖阅读器主题配色与字号。
 */
object Epub3Builder {

    private const val MIMETYPE = "application/epub+zip"
    private const val CONTAINER_XML = """<?xml version="1.0" encoding="UTF-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
  <rootfiles>
    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
  </rootfiles>
</container>
"""
    private val MODIFIED_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'").withZone(ZoneOffset.UTC)

    fun chapterHref(chapterId: String): String {
        val safe = chapterId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return "Text/ep_$safe.xhtml"
    }

    fun build(spec: Epub3BuildSpec, outputFile: File) {
        require(spec.chapters.isNotEmpty()) { "EPUB 3 requires at least one chapter" }
        outputFile.parentFile?.mkdirs()
        val tempFile = File(outputFile.parentFile, "${outputFile.name}.tmp")

        val isVertical = spec.detail.writingMode == WritingModeHint.VerticalRl
        val lang = spec.detail.language.ifBlank { "ja" }
        val modified = MODIFIED_FORMATTER.format(Instant.now())

        var succeeded = false
        try {
            ZipArchiveOutputStream(FileOutputStream(tempFile)).use { zip ->
                writeStoredEntry(zip, "mimetype", MIMETYPE.toByteArray(Charsets.US_ASCII))
                writeDeflatedEntry(zip, "META-INF/container.xml", CONTAINER_XML.toByteArray(Charsets.UTF_8))
                writeDeflatedEntry(zip, "OEBPS/Styles/style.css", styleCss(isVertical).toByteArray(Charsets.UTF_8))
                writeDeflatedEntry(zip, "OEBPS/nav.xhtml", navXhtml(spec, lang).toByteArray(Charsets.UTF_8))
                writeDeflatedEntry(
                    zip,
                    "OEBPS/content.opf",
                    contentOpf(spec, lang, isVertical, modified).toByteArray(Charsets.UTF_8),
                )

                for (asset in spec.assets) {
                    writeDeflatedEntry(zip, "OEBPS/${asset.href.trimStart('/')}", asset.bytes)
                }

                for (chapter in spec.chapters) {
                    val xhtml = chapterXhtml(chapter, lang, isVertical)
                    writeDeflatedEntry(
                        zip,
                        "OEBPS/${chapterHref(chapter.chapterId)}",
                        xhtml.toByteArray(Charsets.UTF_8),
                    )
                }
            }

            if (outputFile.exists()) {
                outputFile.delete()
            }
            check(tempFile.renameTo(outputFile)) {
                "Failed to move built EPUB to ${outputFile.absolutePath}"
            }
            succeeded = true
        } finally {
            if (!succeeded) {
                tempFile.delete()
            }
        }
    }

    private fun writeStoredEntry(zip: ZipArchiveOutputStream, name: String, bytes: ByteArray) {
        val crc = CRC32().apply { update(bytes) }.value
        val entry = ZipArchiveEntry(name).apply {
            method = ZipArchiveEntry.STORED
            size = bytes.size.toLong()
            compressedSize = bytes.size.toLong()
            this.crc = crc
        }
        zip.putArchiveEntry(entry)
        zip.write(bytes)
        zip.closeArchiveEntry()
    }

    private fun writeDeflatedEntry(zip: ZipArchiveOutputStream, name: String, bytes: ByteArray) {
        val entry = ZipArchiveEntry(name).apply {
            method = ZipArchiveEntry.DEFLATED
        }
        zip.putArchiveEntry(entry)
        zip.write(bytes)
        zip.closeArchiveEntry()
    }

    private fun styleCss(isVertical: Boolean): String = buildString {
        if (isVertical) {
            appendLine("html.aperire-vertical {")
            appendLine("  writing-mode: vertical-rl;")
            appendLine("  -webkit-writing-mode: vertical-rl;")
            appendLine("}")
        }
        appendLine(".emphasisDots {")
        appendLine("  font-style: normal;")
        appendLine("  text-emphasis-style: filled dot;")
        appendLine("  -webkit-text-emphasis-style: filled dot;")
        appendLine("}")
        appendLine("ruby rt { font-size: 0.55em; }")
        appendLine(".chapter-group { opacity: 0.72; margin-bottom: 0.4em; }")
        appendLine(".chapter-title { margin-bottom: 1.4em; }")
        appendLine(".author-note { opacity: 0.85; margin: 1.2em 0; padding: 0.8em; }")
    }

    private fun contentOpf(
        spec: Epub3BuildSpec,
        lang: String,
        isVertical: Boolean,
        modified: String,
    ): String = buildString {
        val detail = spec.detail
        val ppd = if (isVertical) "rtl" else "ltr"
        appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        appendLine(
            """<package xmlns="http://www.idpf.org/2007/opf" version="3.0" """ +
                """unique-identifier="bookid" xml:lang="${xmlEscape(lang)}">"""
        )
        appendLine("""  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">""")
        appendLine("""    <dc:identifier id="bookid">urn:uuid:${xmlEscape(spec.bookUuid)}</dc:identifier>""")
        appendLine("""    <dc:title>${xmlEscape(detail.title)}</dc:title>""")
        if (detail.authorName.isNotBlank()) {
            appendLine("""    <dc:creator>${xmlEscape(detail.authorName)}</dc:creator>""")
        }
        appendLine("""    <dc:language>${xmlEscape(lang)}</dc:language>""")
        if (detail.description.isNotBlank()) {
            appendLine("""    <dc:description>${xmlEscape(detail.description)}</dc:description>""")
        }
        if (detail.webUrl.isNotBlank()) {
            appendLine("""    <dc:source>${xmlEscape(detail.webUrl)}</dc:source>""")
        }
        detail.genre?.takeIf { it.isNotBlank() }?.let { genre ->
            appendLine("""    <dc:subject>${xmlEscape(genre)}</dc:subject>""")
        }
        for (tag in detail.tags) {
            if (tag.label.isNotBlank()) {
                appendLine("""    <dc:subject>${xmlEscape(tag.label)}</dc:subject>""")
            }
        }
        appendLine("""    <meta property="dcterms:modified">${xmlEscape(modified)}</meta>""")
        appendLine("""  </metadata>""")

        appendLine("""  <manifest>""")
        appendLine("""    <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>""")
        appendLine("""    <item id="style" href="Styles/style.css" media-type="text/css"/>""")
        spec.assets.forEachIndexed { index, asset ->
            val props = if (asset.isCoverImage) """ properties="cover-image"""" else ""
            val href = xmlEscape(asset.href.trimStart('/'))
            val mediaType = xmlEscape(asset.mediaType)
            appendLine("""    <item id="asset_$index" href="$href" media-type="$mediaType"$props/>""")
        }
        spec.chapters.forEachIndexed { index, chapter ->
            val href = xmlEscape(chapterHref(chapter.chapterId))
            appendLine("""    <item id="ch_$index" href="$href" media-type="application/xhtml+xml"/>""")
        }
        appendLine("""  </manifest>""")

        appendLine("""  <spine page-progression-direction="$ppd">""")
        spec.chapters.forEachIndexed { index, _ ->
            appendLine("""    <itemref idref="ch_$index"/>""")
        }
        appendLine("""  </spine>""")
        appendLine("""</package>""")
    }

    private fun navXhtml(spec: Epub3BuildSpec, lang: String): String = buildString {
        appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        appendLine("""<!DOCTYPE html>""")
        val escapedLang = xmlEscape(lang)
        appendLine(
            """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" """ +
                """xml:lang="$escapedLang" lang="$escapedLang">"""
        )
        appendLine("""<head>""")
        appendLine("""  <meta charset="UTF-8"/>""")
        appendLine("""  <title>${xmlEscape(spec.detail.title)}</title>""")
        appendLine("""</head>""")
        appendLine("""<body>""")
        appendLine("""  <nav epub:type="toc" id="toc">""")
        appendLine("""    <h1>${xmlEscape(spec.detail.title)}</h1>""")
        appendLine("""    <ol>""")

        var openGroupKey: String? = null
        for (chapter in spec.chapters) {
            val href = xmlEscape(chapterHref(chapter.chapterId))
            val title = xmlEscape(chapter.title)
            val groupTitle = chapter.groupTitle?.takeIf { it.isNotBlank() }
            val groupKey = groupTitle?.let { "${chapter.groupId.orEmpty()}|$it" }

            if (groupKey != openGroupKey) {
                if (openGroupKey != null) {
                    appendLine("""        </ol>""")
                    appendLine("""      </li>""")
                }
                if (groupTitle != null) {
                    appendLine("""      <li>""")
                    appendLine("""        <a href="$href">${xmlEscape(groupTitle)}</a>""")
                    appendLine("""        <ol>""")
                }
                openGroupKey = groupKey
            }

            val indent = if (openGroupKey != null) "          " else "      "
            appendLine("""$indent<li><a href="$href">$title</a></li>""")
        }

        if (openGroupKey != null) {
            appendLine("""        </ol>""")
            appendLine("""      </li>""")
        }

        appendLine("""    </ol>""")
        appendLine("""  </nav>""")
        appendLine("""</body>""")
        appendLine("""</html>""")
    }

    private fun chapterXhtml(
        chapter: Epub3ChapterInput,
        lang: String,
        isVertical: Boolean,
    ): String = buildString {
        val htmlClass = if (isVertical) """ class="aperire-vertical"""" else ""
        appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        appendLine("""<!DOCTYPE html>""")
        appendLine("""<html xmlns="http://www.w3.org/1999/xhtml" xml:lang="${xmlEscape(lang)}" lang="${xmlEscape(lang)}"$htmlClass>""")
        appendLine("""<head>""")
        appendLine("""  <meta charset="UTF-8"/>""")
        appendLine("""  <title>${xmlEscape(chapter.title)}</title>""")
        appendLine("""  <link rel="stylesheet" type="text/css" href="../Styles/style.css"/>""")
        appendLine("""</head>""")
        appendLine("""<body>""")
        chapter.groupTitle?.takeIf { it.isNotBlank() }?.let { group ->
            appendLine("""  <p class="chapter-group">${xmlEscape(group)}</p>""")
        }
        appendLine("""  <h1 class="chapter-title">${xmlEscape(chapter.title)}</h1>""")
        chapter.authorNoteBefore?.takeIf { it.isNotBlank() }?.let { note ->
            appendLine("""  <aside class="author-note">${note}</aside>""")
        }
        appendLine("""  <div class="chapter-body">${chapter.bodyHtml}</div>""")
        chapter.authorNoteAfter?.takeIf { it.isNotBlank() }?.let { note ->
            appendLine("""  <aside class="author-note">${note}</aside>""")
        }
        appendLine("""</body>""")
        appendLine("""</html>""")
    }

    private fun xmlEscape(text: String): String = buildString(text.length) {
        for (ch in text) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(ch)
            }
        }
    }
}
