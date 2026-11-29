package com.dollchestra.aperire.data.parser.mobi

import com.dollchestra.aperire.data.parser.ParsedBook
import com.dollchestra.aperire.data.parser.epub.EpubParser
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.domain.book.WordCounter
import java.io.File
import java.util.UUID

/**
 * MOBI / AZW3 (KF8) 电子书元数据与逻辑章节解析入口。
 *
 * 参照 EPUB 逻辑章节归并策略：结合 NCX 目录区间将物理切片（章内插图页、标题页与正文续页）
 * 以 `|` 拼接合并为连续逻辑章节，同时保持封面节独立以免卷首彩插被吞入原生封面画布。
 */
object MobiParser {

    private const val COVER_SLICE_MAX_BYTES = 2048L
    private const val IMAGE_SLICE_MAX_BYTES = 1024L
    private const val COVER_VISIBLE_TEXT_LIMIT = 80
    private const val IMAGE_SLICE_VISIBLE_TEXT_LIMIT = 40
    private const val HEADING_SNIFF_MAX_BYTES = 8192
    private const val DEFAULT_COVER_TITLE = "封面"
    private const val DEFAULT_FRONT_MATTER_TITLE = "序言"

    private val HEADING_REGEX = Regex("""<h[12]\b[^>]*>(.*?)</h[12]>""", RegexOption.IGNORE_CASE)
    private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
    private val COVER_MARKER_CJK = arrayOf("封面", "表紙", "表纸")

    fun parseMobi(file: File, fallbackTitle: String, formatExtension: String): ParsedBook {
        return MobiArchive.open(file).use { archive ->
            parseMobi(archive, fallbackTitle, formatExtension)
        }
    }

    fun parseMobi(
        archive: MobiArchive,
        fallbackTitle: String,
        formatExtension: String = if (archive.isKf8) BookFormat.AZW3.extension else BookFormat.MOBI.extension
    ): ParsedBook {
        val meta = archive.headers.metadata
        val resolvedFormat = BookFormat.fromExtension(formatExtension)?.extension
            ?: if (archive.isKf8) BookFormat.AZW3.extension else BookFormat.MOBI.extension
        val bookTitle = meta.title.ifBlank { fallbackTitle }

        val (chapters, tocTree, totalWordCount) = buildLogicalChapters(archive, bookTitle)

        val stableUuid = archive.headers.active.uniqueId
            .takeIf { it != 0L }
            ?.let { UUID.nameUUIDFromBytes("mobi:$it:${meta.title}".toByteArray(Charsets.UTF_8)).toString() }

        return ParsedBook(
            title = bookTitle,
            format = resolvedFormat,
            charset = "UTF-8",
            author = meta.author,
            description = meta.description,
            bookUuid = stableUuid,
            wordCount = totalWordCount,
            chapters = chapters,
            tocTree = tocTree,
            coverPath = archive.coverPath,
            titleSort = meta.titleSort,
            authorSort = meta.authorSort,
            publisher = meta.publisher,
            publishDate = meta.publishDate,
            sourceUrl = meta.sourceUrl,
            isbn = meta.isbn,
            language = meta.language,
            subjects = meta.subjects,
            rights = meta.rights
        )
    }

    fun extractCover(archive: MobiArchive, outputFile: File): Boolean {
        return EpubParser.extractCover(archive, archive.coverPath, outputFile)
    }

    fun readCoverBytes(archive: MobiArchive): ByteArray? {
        return EpubParser.readCoverBytes(archive, archive.coverPath)
    }

    private data class LogicalChaptersResult(
        val chapters: List<Chapter>,
        val tocTree: List<TocNode>,
        val wordCount: Long
    )

    private class ChapterDraft(
        val title: String,
        initialPath: String,
        initialByteLength: Long,
        initialWordCount: Long,
        initialPhysicalIndex: Int
    ) {
        val paths = ArrayList<String>(4).apply { add(initialPath) }
        val physicalIndices = ArrayList<Int>(4).apply { add(initialPhysicalIndex) }
        var byteLength: Long = initialByteLength
        var wordCount: Long = initialWordCount

        fun append(sec: MobiChapterDescriptor, sectionWords: Long) {
            paths.add(sec.path)
            physicalIndices.add(sec.index)
            byteLength += sec.byteLength
            wordCount += sectionWords
        }

        fun toChapter(logicalIndex: Int): Chapter = Chapter(
            bookId = 0L,
            index = logicalIndex,
            title = title,
            byteLength = byteLength,
            resourcePath = paths.joinToString("|"),
            charCount = wordCount
        )
    }

    private fun countSectionWords(archive: MobiArchive, path: String): Long {
        val raw = archive.readBytesOrNull(path) ?: return 0L
        val utf8Count = WordCounter.countHtmlUtf8Bytes(raw)
        return if (utf8Count >= 0L) utf8Count else WordCounter.countHtml(String(raw, Charsets.UTF_8))
    }

    private fun buildLogicalChapters(
        archive: MobiArchive,
        bookTitle: String
    ): LogicalChaptersResult {
        val physicalSections = archive.chapters
        if (physicalSections.isEmpty()) {
            return LogicalChaptersResult(emptyList(), emptyList(), 0L)
        }

        val tocTitleByPhysical = LinkedHashMap<Int, String>()
        collectFirstTocTitles(archive.tocTree, tocTitleByPhysical)

        val chapters = ArrayList<Chapter>()
        val physicalToLogical = HashMap<Int, Int>(physicalSections.size)
        var currentDraft: ChapterDraft? = null

        fun flushDraft() {
            val draft = currentDraft ?: return
            val logicalIdx = chapters.size
            chapters.add(draft.toChapter(logicalIdx))
            for (physIdx in draft.physicalIndices) {
                physicalToLogical[physIdx] = logicalIdx
            }
            currentDraft = null
        }

        var startIndex = 0
        val firstSection = physicalSections[0]
        val firstTocTitle = tocTitleByPhysical[firstSection.index]
        if (isCoverSection(archive, firstSection, firstTocTitle)) {
            val coverTitle = firstTocTitle?.takeIf { it.isNotBlank() } ?: DEFAULT_COVER_TITLE
            chapters.add(
                Chapter(
                    bookId = 0L,
                    index = 0,
                    title = coverTitle,
                    byteLength = firstSection.byteLength,
                    resourcePath = firstSection.path,
                    charCount = countSectionWords(archive, firstSection.path)
                )
            )
            physicalToLogical[firstSection.index] = 0
            startIndex = 1
        }

        val hasNonCoverToc = tocTitleByPhysical.keys.any { it >= startIndex }
        if (hasNonCoverToc) {
            for (i in startIndex until physicalSections.size) {
                val sec = physicalSections[i]
                val secWords = countSectionWords(archive, sec.path)
                val tocTitle = tocTitleByPhysical[sec.index]
                if (tocTitle != null) {
                    flushDraft()
                    currentDraft = ChapterDraft(
                        title = tocTitle.ifBlank { "第 ${chapters.size + 1} 节" },
                        initialPath = sec.path,
                        initialByteLength = sec.byteLength,
                        initialWordCount = secWords,
                        initialPhysicalIndex = sec.index
                    )
                } else {
                    val activeDraft = currentDraft
                    if (activeDraft != null) {
                        activeDraft.append(sec, secWords)
                    } else {
                        val heading = sniffHeading(archive, sec, bookTitle)
                        val fallbackTitle = heading ?: DEFAULT_FRONT_MATTER_TITLE
                        currentDraft = ChapterDraft(
                            title = fallbackTitle,
                            initialPath = sec.path,
                            initialByteLength = sec.byteLength,
                            initialWordCount = secWords,
                            initialPhysicalIndex = sec.index
                        )
                    }
                }
            }
            flushDraft()
        } else {
            for (i in startIndex until physicalSections.size) {
                val sec = physicalSections[i]
                val secWords = countSectionWords(archive, sec.path)
                val activeDraft = currentDraft
                if (activeDraft != null && isStandaloneImageSlice(archive, sec)) {
                    activeDraft.append(sec, secWords)
                } else {
                    flushDraft()
                    val heading = sniffHeading(archive, sec, bookTitle)
                    val title = heading ?: "第 ${chapters.size + 1} 节"
                    currentDraft = ChapterDraft(
                        title = title,
                        initialPath = sec.path,
                        initialByteLength = sec.byteLength,
                        initialWordCount = secWords,
                        initialPhysicalIndex = sec.index
                    )
                }
            }
            flushDraft()
        }

        val remappedToc = if (archive.tocTree.isNotEmpty()) {
            remapTocTree(archive.tocTree, physicalToLogical)
        } else {
            chapters.map { ch ->
                TocNode(
                    id = "ch_${ch.index}",
                    title = ch.title,
                    level = 0,
                    targetChapterIndex = ch.index
                )
            }
        }

        return LogicalChaptersResult(
            chapters = chapters,
            tocTree = remappedToc,
            wordCount = chapters.sumOf { it.charCount }
        )
    }

    private fun isCoverSection(
        archive: MobiArchive,
        sec: MobiChapterDescriptor,
        tocTitle: String?
    ): Boolean {
        if (sec.index != 0) return false
        if (!tocTitle.isNullOrBlank() && hasCoverMarker(tocTitle)) return true
        if (archive.coverPath == null) return false
        if (tocTitle != null) return false
        if (sec.byteLength > COVER_SLICE_MAX_BYTES) return false

        val prefix = runCatching { archive.readTextPrefix(sec.path, COVER_SLICE_MAX_BYTES.toInt()) }.getOrNull()
            ?: return false
        val coverFileName = archive.coverPath.substringAfterLast('/')
        if (coverFileName.isNotEmpty() && prefix.contains(coverFileName, ignoreCase = true)) {
            return true
        }
        val hasImageTag = prefix.contains("<img", ignoreCase = true) || prefix.contains("<svg", ignoreCase = true)
        return hasImageTag && visibleTextLength(prefix) < COVER_VISIBLE_TEXT_LIMIT
    }

    private fun isStandaloneImageSlice(archive: MobiArchive, sec: MobiChapterDescriptor): Boolean {
        if (sec.byteLength > IMAGE_SLICE_MAX_BYTES) return false
        val prefix = runCatching { archive.readTextPrefix(sec.path, IMAGE_SLICE_MAX_BYTES.toInt()) }.getOrNull()
            ?: return false
        val hasImageTag = prefix.contains("<img", ignoreCase = true) || prefix.contains("<svg", ignoreCase = true)
        return hasImageTag && visibleTextLength(prefix) < IMAGE_SLICE_VISIBLE_TEXT_LIMIT
    }

    private fun sniffHeading(archive: MobiArchive, sec: MobiChapterDescriptor, bookTitle: String): String? {
        val html = runCatching { archive.readTextPrefix(sec.path, HEADING_SNIFF_MAX_BYTES) }.getOrNull() ?: return null
        val raw = HEADING_REGEX.find(html)?.groupValues?.get(1) ?: return null
        return HTML_TAG_REGEX.replace(raw, "").trim().takeIf {
            it.isNotEmpty() && it.length <= 60 && !it.equals(bookTitle, ignoreCase = true)
        }
    }

    private fun visibleTextLength(html: String): Int {
        val bodyStart = html.indexOf("<body", ignoreCase = true).let { idx ->
            if (idx >= 0) html.indexOf('>', idx).let { gt -> if (gt >= 0) gt + 1 else 0 } else 0
        }
        val stripped = HTML_TAG_REGEX.replace(html.substring(bodyStart), "")
        var count = 0
        for (c in stripped) {
            if (!c.isWhitespace()) count++
        }
        return count
    }

    private fun hasCoverMarker(text: String): Boolean {
        for (marker in COVER_MARKER_CJK) {
            if (text.contains(marker)) return true
        }
        return text.contains("cover", ignoreCase = true)
    }

    private fun collectFirstTocTitles(nodes: List<TocNode>, out: MutableMap<Int, String>) {
        for (node in nodes) {
            val target = node.targetChapterIndex
            if (target != null && !out.containsKey(target)) {
                out[target] = node.title.trim()
            }
            if (node.children.isNotEmpty()) {
                collectFirstTocTitles(node.children, out)
            }
        }
    }

    private fun remapTocTree(nodes: List<TocNode>, physicalToLogical: Map<Int, Int>): List<TocNode> {
        return nodes.map { node ->
            node.copy(
                targetChapterIndex = node.targetChapterIndex?.let { physicalToLogical[it] ?: it },
                children = if (node.children.isEmpty()) emptyList() else remapTocTree(node.children, physicalToLogical)
            )
        }
    }
}
