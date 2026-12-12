package com.dollchestra.aperire.data.parser.epub

import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.domain.book.WordCounter
import com.dollchestra.aperire.domain.reader.ReaderPathMath
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

/**
 * EPUB 原始目录大纲条目数据模型。
 */
internal data class EpubTocItem(
    val title: String,
    val href: String,
    val children: List<EpubTocItem> = emptyList()
)

/**
 * EPUB 章节切片构建与结构化大纲目录映射结果。
 */
internal data class EpubChaptersResult(
    val chapters: List<Chapter>,
    val wordCount: Long,
    val tocTree: List<TocNode> = emptyList()
)

/**
 * EPUB 目录树解析与逻辑章节构建器。
 * 结合 Spine 阅读序与 TOC 权威条目，将物理 XHTML 文件流划分为逻辑章节（合并多切片分卷、拆分单文件多锚点）。
 */
internal object EpubTocParser {

    private const val HEADING_SNIFF_MAX_BYTES = 8192
    private const val MAX_MERGED_SLICE_COUNT = 8
    private const val MAX_MERGED_CHAPTER_BYTES = 512L * 1024L
    private val HEADING_REGEX = Regex("""<h[12]\b[^>]*>(.*?)</h[12]>""", RegexOption.IGNORE_CASE)
    private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
    private val FALLBACK_CHAPTER_EXTENSIONS = setOf("xhtml", "html", "htm")

    private val WHITESPACE_REGEX = Regex("""\s+""")

    /**
     * 从 EPUB 归档中解析出完整的原始目录大纲树。
     */
    internal fun parseToc(archive: EpubArchive, packageInfo: EpubPackageInfo): List<EpubTocItem> {
        // 1. 优先尝试 EPUB 3 Nav
        val navItem = packageInfo.manifest.values.firstOrNull { it.properties.contains("nav", ignoreCase = true) }
        if (navItem != null && archive.hasEntry(navItem.fullPath)) {
            val navItems = extractTocFromNav(archive, navItem)
            if (navItems.isNotEmpty()) return navItems
        }

        // 2. 其次尝试 EPUB 2 NCX（优先 <spine toc="..."> 显式引用，再按 media-type / id / 扩展名兜底）
        val ncxItem = packageInfo.spineTocId?.let { tocId ->
            packageInfo.manifest[tocId]
                ?: packageInfo.manifest.values.firstOrNull { it.id.equals(tocId, ignoreCase = true) }
        } ?: packageInfo.manifest.values.firstOrNull {
            it.mediaType.equals("application/x-dtbncx+xml", ignoreCase = true) ||
                it.id.equals("ncx", ignoreCase = true) ||
                it.fullPath.endsWith(".ncx", ignoreCase = true)
        }
        if (ncxItem != null && archive.hasEntry(ncxItem.fullPath)) {
            val ncxItems = extractTocFromNcx(archive, ncxItem.fullPath)
            if (ncxItems.isNotEmpty()) return ncxItems
        }

        val fallbackNcxPath = archive.findFirstEntry { it.endsWith(".ncx", ignoreCase = true) }
        if (fallbackNcxPath != null) {
            val ncxItems = extractTocFromNcx(archive, fallbackNcxPath)
            if (ncxItems.isNotEmpty()) return ncxItems
        }

        return emptyList()
    }

    private fun extractTocFromNav(archive: EpubArchive, navItem: EpubManifestItem): List<EpubTocItem> {
        val navBaseDir = if (navItem.fullPath.contains('/')) navItem.fullPath.substringBeforeLast('/') + "/" else ""
        val content = archive.readTextLenient(navItem.fullPath)
        val doc = Jsoup.parse(content)

        val tocNav = doc.select("*|nav").firstOrNull { nav ->
            nav.attributes().any { attr ->
                (attr.key.equals("type", ignoreCase = true) || attr.key.endsWith(":type", ignoreCase = true)) &&
                    attr.value.trim().split(WHITESPACE_REGEX).any { it.equals("toc", ignoreCase = true) }
            } ||
            nav.hasClass("toc") ||
            nav.id().equals("toc", ignoreCase = true)
        } ?: doc.selectFirst("*|nav:has(*|ol), *|nav:has(*|ul)") ?: doc.selectFirst("*|nav") ?: return emptyList()

        val topList = tocNav.selectFirst("> *|ol, > *|ul") ?: tocNav.selectFirst("*|ol, *|ul") ?: return emptyList()

        fun parseList(listEl: Element): List<EpubTocItem> {
            val items = mutableListOf<EpubTocItem>()
            for (li in listEl.children().filter { it.localTagName().equals("li", ignoreCase = true) }) {
                val a = li.selectFirst("> *|a, > *|span > *|a") ?: li.selectFirst("*|a")
                val title = a?.text()?.trim() ?: li.selectFirst("> *|span, > *|h1, > *|h2, > *|h3")?.text()?.trim() ?: ""
                val rawHref = a?.attr("href")?.trim() ?: ""
                val subList = li.selectFirst("> *|ol, > *|ul") ?: li.selectFirst("*|ol, *|ul")
                val subItems = if (subList != null) parseList(subList) else emptyList()

                if (title.isNotEmpty() && rawHref.isNotEmpty()) {
                    val fullHref = if (rawHref.startsWith("#")) {
                        navItem.fullPath + rawHref
                    } else {
                        ReaderPathMath.resolveRelative(navBaseDir, ReaderPathMath.safeDecodeUrl(rawHref))
                    }
                    val (filePath, anchor) = archive.splitHref(fullHref)
                    val resolvedHref = if (!anchor.isNullOrEmpty()) "$filePath#$anchor" else filePath
                    items.add(EpubTocItem(title = title, href = resolvedHref, children = subItems))
                } else if (title.isNotEmpty()) {
                    items.add(EpubTocItem(title = title, href = "", children = subItems))
                }
            }
            return items
        }

        return parseList(topList)
    }

    private fun extractTocFromNcx(archive: EpubArchive, ncxPath: String): List<EpubTocItem> {
        val ncxBaseDir = if (ncxPath.contains('/')) ncxPath.substringBeforeLast('/') + "/" else ""
        val content = archive.readTextLenient(ncxPath)
        val doc = Jsoup.parse(content, "", Parser.xmlParser())
        val navMap = doc.selectFirst("*|navMap") ?: return emptyList()

        fun parseNavPoint(np: Element): EpubTocItem? {
            val label = np.selectFirst("> *|navLabel > *|text")?.text()?.trim() ?: return null
            val rawSrc = np.selectFirst("> *|content")?.attr("src")?.trim() ?: ""
            val resolvedHref = if (rawSrc.isNotEmpty()) {
                val fullHref = if (rawSrc.startsWith("#")) {
                    ncxPath + rawSrc
                } else {
                    ReaderPathMath.resolveRelative(ncxBaseDir, ReaderPathMath.safeDecodeUrl(rawSrc))
                }
                val (filePath, anchor) = archive.splitHref(fullHref)
                if (!anchor.isNullOrEmpty()) "$filePath#$anchor" else filePath
            } else ""
            val subPoints = np.select("> *|navPoint").mapNotNull { parseNavPoint(it) }
            return EpubTocItem(title = label, href = resolvedHref, children = subPoints)
        }

        return navMap.select("> *|navPoint").mapNotNull { parseNavPoint(it) }
    }

    /**
     * 将树状层级目录展平为一维扁平列表，自动消除同级与父级重复锚点。
     */
    internal fun flattenToc(items: List<EpubTocItem>): List<EpubTocItem> {
        val result = mutableListOf<EpubTocItem>()
        fun collect(item: EpubTocItem, parentHref: String?) {
            val hasHref = item.href.isNotEmpty()
            val isDuplicateOfParent = if (hasHref && !parentHref.isNullOrEmpty()) {
                if (parentHref.equals(item.href, ignoreCase = true)) {
                    true
                } else {
                    val parentFile = ReaderPathMath.normalizePath(parentHref.substringBefore('#'))
                    val itemFile = ReaderPathMath.normalizePath(item.href.substringBefore('#'))
                    val parentHasAnchor = parentHref.contains('#')
                    val itemHasAnchor = item.href.contains('#')
                    !parentHasAnchor && !itemHasAnchor && parentFile.equals(itemFile, ignoreCase = true)
                }
            } else {
                false
            }

            if (hasHref && !isDuplicateOfParent) {
                result.add(item)
            }

            for (child in item.children) {
                collect(child, if (hasHref && !isDuplicateOfParent) item.href else parentHref)
            }
        }
        for (item in items) {
            collect(item, null)
        }
        return result
    }

    private data class SpineItemMeta(
        val path: String,
        val heading: String?,
        val isCover: Boolean,
        val byteSize: Long,
        val wordCount: Long = 0L,
        val tocItems: List<EpubTocItem>
    )

    /**
     * 结合 Spine 阅读序与 TOC 条目映射构建逻辑章节。
     * 导入阶段仅基于清单与目录索引快速划分章节边界，正文 XHTML 解包与精准排版由阅读流水线延迟按需处理。
     */
    internal fun buildChapters(
        packageInfo: EpubPackageInfo,
        archive: EpubArchive
    ): EpubChaptersResult {
        val tocTree = parseToc(archive, packageInfo)
        val flatToc = flattenToc(tocTree)
        val bookTitle = packageInfo.title.trim()

        val tocItemsBySpine = mutableMapOf<String, MutableList<EpubTocItem>>()
        for (item in flatToc) {
            val filePath = archive.extractEntryPath(item.href)
            tocItemsBySpine.getOrPut(filePath.lowercase()) { mutableListOf() }.add(item)
        }

        val scratchBuffer = ByteArray(16 * 1024)
        var totalWordCount = 0L

        val validSpinePaths = packageInfo.spine.filter { archive.hasEntry(ReaderPathMath.normalizePath(it)) }
        val effectiveSpine = when {
            validSpinePaths.isNotEmpty() -> validSpinePaths
            packageInfo.spine.isNotEmpty() -> packageInfo.spine
            else -> discoverFallbackHtmlSpine(archive, packageInfo)
        }

        val spineMetas = effectiveSpine.mapIndexed { index, entryPath ->
            val normPath = ReaderPathMath.normalizePath(entryPath)
            val byteSize = archive.getEntrySize(normPath)
            val tocItems = tocItemsBySpine[normPath.lowercase()] ?: emptyList()

            val isCover = index == 0 && (
                normPath.contains("cover", ignoreCase = true) ||
                (packageInfo.coverPath != null && normPath.contains(packageInfo.coverPath.substringAfterLast('/'), ignoreCase = true))
            )

            val exactWords = if (archive.hasEntry(normPath)) {
                val streamed = archive.useEntryStream(normPath) { stream ->
                    WordCounter.countHtmlUtf8Stream(stream, scratchBuffer)
                } ?: 0L
                if (streamed >= 0L) {
                    streamed
                } else {
                    runCatching { archive.readTextLenient(normPath) }.getOrNull()?.let(WordCounter::countHtml) ?: 0L
                }
            } else {
                0L
            }
            totalWordCount += exactWords

            val heading = if ((flatToc.isEmpty() || tocItems.isEmpty()) && archive.hasEntry(normPath)) {
                try {
                    val html = archive.readTextPrefix(normPath, HEADING_SNIFF_MAX_BYTES)
                    val rawH = HEADING_REGEX.find(html)?.groupValues?.get(1)
                    if (rawH != null) {
                        HTML_TAG_REGEX.replace(rawH, "").trim().takeIf {
                            it.length <= 60 && !it.equals(bookTitle, ignoreCase = true)
                        }
                    } else null
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }

            SpineItemMeta(
                path = normPath,
                heading = heading,
                isCover = isCover,
                byteSize = byteSize,
                wordCount = exactWords,
                tocItems = tocItems
            )
        }

        val chapters = mutableListOf<Chapter>()

        class ChapterDraft(
            val title: String,
            val isCover: Boolean,
            initialPath: String,
            initialByteLength: Long,
            initialWordCount: Long = 0L
        ) {
            val spinePaths = mutableListOf(initialPath)
            var byteLength: Long = initialByteLength
            var wordCount: Long = initialWordCount

            fun toChapter(index: Int): Chapter {
                val path = spinePaths.joinToString("|")
                val firstPath = spinePaths.firstOrNull().orEmpty()
                val anchorId = if (firstPath.contains('#')) {
                    firstPath.substringAfter('#').takeIf { it.isNotEmpty() }
                } else null
                return Chapter(
                    bookId = 0L,
                    index = index,
                    title = title,
                    byteLength = byteLength,
                    resourcePath = path,
                    charCount = wordCount,
                    anchorId = anchorId
                )
            }
        }

        var currentDraft: ChapterDraft? = null

        // 2. 基于 TOC 权威区间进行章节分桶与物理切片归并
        if (flatToc.isEmpty()) {
            // 边缘兜底：整书无有效目录时，Spine 物理文件 1:1 退化为章节
            for (meta in spineMetas) {
                val title = meta.heading?.ifEmpty { null }
                    ?: if (meta.isCover) "封面"
                    else "第 ${chapters.size + 1} 节"
                chapters.add(
                    Chapter(
                        bookId = 0L,
                        index = chapters.size,
                        title = title,
                        byteLength = meta.byteSize,
                        resourcePath = meta.path,
                        charCount = meta.wordCount
                    )
                )
            }
        } else {
            for (meta in spineMetas) {
                if (meta.tocItems.size > 1) {
                    // 单文件内嵌多锚点章节（如短篇合集）
                    if (currentDraft != null) {
                        chapters.add(currentDraft.toChapter(chapters.size))
                        currentDraft = null
                    }
                    for (item in meta.tocItems) {
                        val anchorId = item.href.substringAfter('#', "").takeIf { it.isNotEmpty() }
                        chapters.add(
                            Chapter(
                                bookId = 0L,
                                index = chapters.size,
                                title = item.title,
                                byteLength = (meta.byteSize / meta.tocItems.size).coerceAtLeast(1L),
                                resourcePath = item.href,
                                charCount = (meta.wordCount / meta.tocItems.size).coerceAtLeast(0L),
                                anchorId = anchorId
                            )
                        )
                    }
                } else if (meta.tocItems.size == 1) {
                    // 命中明确的 TOC 目录项，开启新逻辑章节
                    if (currentDraft != null) {
                        chapters.add(currentDraft.toChapter(chapters.size))
                        currentDraft = null
                    }
                    val item = meta.tocItems.first()
                    val tocTitle = item.title.ifEmpty { "第 ${chapters.size + 1} 节" }
                    currentDraft = ChapterDraft(
                        title = tocTitle,
                        isCover = meta.isCover,
                        initialPath = if (item.href.isNotEmpty()) item.href else meta.path,
                        initialByteLength = meta.byteSize,
                        initialWordCount = meta.wordCount
                    )
                } else {
                    // 当前文件未在 TOC 中直接列出
                    val canMergeIntoCurrent = currentDraft != null &&
                        currentDraft.spinePaths.size < MAX_MERGED_SLICE_COUNT &&
                        (currentDraft.byteLength + meta.byteSize) <= MAX_MERGED_CHAPTER_BYTES
                    if (canMergeIntoCurrent) {
                        // 属于当前逻辑章节的连续分卷切片（如 ch1_0001 -> ch1_0002 等），受上限保护防巨型合章 OOM
                        currentDraft.spinePaths.add(meta.path)
                        currentDraft.byteLength += meta.byteSize
                        currentDraft.wordCount += meta.wordCount
                    } else {
                        if (currentDraft != null) {
                            chapters.add(currentDraft.toChapter(chapters.size))
                            currentDraft = null
                        }
                        // 处于首个 TOC 项之前、多锚点切片后，或超过合并上限的独立文件
                        val title = if (meta.isCover) {
                            "封面"
                        } else {
                            meta.heading?.ifEmpty { null }
                                ?: if (chapters.isEmpty()) "序言" else "第 ${chapters.size + 1} 节"
                        }
                        currentDraft = ChapterDraft(
                            title = title,
                            isCover = meta.isCover,
                            initialPath = meta.path,
                            initialByteLength = meta.byteSize,
                            initialWordCount = meta.wordCount
                        )
                    }
                }
            }

            if (currentDraft != null) {
                chapters.add(currentDraft.toChapter(chapters.size))
            }
        }

        // 回退保障：若解析后章节依然为空且存在扁平 TOC，按 TOC 补全
        if (chapters.isEmpty() && flatToc.isNotEmpty()) {
            for (item in flatToc) {
                val firstPath = item.href.substringBefore('|')
                val anchorId = if (firstPath.contains('#')) {
                    firstPath.substringAfter('#').takeIf { it.isNotEmpty() }
                } else null
                chapters.add(
                    Chapter(
                        bookId = 0L,
                        index = chapters.size,
                        title = item.title,
                        resourcePath = item.href,
                        anchorId = anchorId
                    )
                )
            }
        }

        val normalizedTocTree = normalizeTocTree(tocTree)
        val finalTocTree = if (normalizedTocTree.isNotEmpty()) {
            val lookup = ChapterIndexLookup(chapters)
            buildTocTree(normalizedTocTree, chapters, lookup = lookup)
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

        return EpubChaptersResult(
            chapters = chapters,
            wordCount = totalWordCount,
            tocTree = finalTocTree
        )
    }

    private fun discoverFallbackHtmlSpine(
        archive: EpubArchive,
        packageInfo: EpubPackageInfo
    ): List<String> {
        val navPaths = packageInfo.manifest.values
            .filter { it.properties.contains("nav", ignoreCase = true) }
            .mapTo(HashSet()) { it.fullPath.lowercase() }
        return archive.listEntries()
            .filter { path ->
                val ext = path.substringAfterLast('.', "").lowercase()
                ext in FALLBACK_CHAPTER_EXTENSIONS && path.lowercase() !in navPaths
            }
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
    }

    /**
     * 将平级但语义上属于分类标题（无超链接且无直接子项）的节点，归纳为其后紧随子项的父级容器。
     */
    internal fun normalizeTocTree(items: List<EpubTocItem>): List<EpubTocItem> {
        if (items.isEmpty()) return emptyList()
        val normalized = mutableListOf<EpubTocItem>()
        var currentCategory: EpubTocItem? = null
        val categoryChildren = mutableListOf<EpubTocItem>()

        fun flushCategory() {
            val cat = currentCategory ?: return
            val resolvedChildren = if (categoryChildren.isEmpty()) emptyList() else normalizeTocTree(categoryChildren)
            normalized.add(cat.copy(children = resolvedChildren))
            currentCategory = null
            categoryChildren.clear()
        }

        for (item in items) {
            val isCategoryHeading = item.href.isEmpty() && item.children.isEmpty()
            if (isCategoryHeading) {
                flushCategory()
                currentCategory = item
            } else {
                if (currentCategory != null) {
                    categoryChildren.add(item)
                } else {
                    val resolved = if (item.children.isEmpty()) item else item.copy(children = normalizeTocTree(item.children))
                    normalized.add(resolved)
                }
            }
        }
        flushCategory()
        return normalized
    }

    internal class ChapterIndexLookup(chapters: List<Chapter>) {
        private val exactMap = HashMap<String, Chapter>()
        private val baseMap = HashMap<String, Chapter>()

        init {
            for (ch in chapters) {
                for (path in ch.resourcePaths) {
                    val hashIdx = path.indexOf('#')
                    if (hashIdx != -1) {
                        val rawBase = path.substring(0, hashIdx)
                        val rawAnchor = path.substring(hashIdx + 1)
                        val normBase = ReaderPathMath.normalizePath(ReaderPathMath.safeDecodeUrl(rawBase)).lowercase()
                        val chAnchor = (if (rawAnchor.contains('%')) ReaderPathMath.safeDecodeUrl(rawAnchor) else rawAnchor).trim()
                        val exactKey = "$normBase#$chAnchor".lowercase()
                        exactMap.putIfAbsent(exactKey, ch)
                        baseMap.putIfAbsent(normBase, ch)
                    } else {
                        val normBase = ReaderPathMath.normalizePath(ReaderPathMath.safeDecodeUrl(path)).lowercase()
                        baseMap.putIfAbsent(normBase, ch)
                    }
                }
            }
        }

        fun findChapter(href: String): Chapter? {
            if (href.isEmpty()) return null
            val rawBeforeHash = href.substringBefore('#').substringBefore('?')
            val rawAnchor = href.substringAfter('#', "").substringBefore('?')
            val normBase = ReaderPathMath.normalizePath(ReaderPathMath.safeDecodeUrl(rawBeforeHash)).lowercase()
            val decodedAnchor = ReaderPathMath.safeDecodeUrl(rawAnchor).trim()

            if (decodedAnchor.isNotEmpty()) {
                val exactKey = "$normBase#$decodedAnchor".lowercase()
                exactMap[exactKey]?.let { return it }
            }
            if (normBase.isNotEmpty()) {
                baseMap[normBase]?.let { return it }
            }
            return null
        }
    }

    /**
     * 将解析出的 [EpubTocItem] 树转换为与底层 [Chapter.index] 双向绑定的领域目录模型 [TocNode] 树。
     */
    internal fun buildTocTree(
        tocItems: List<EpubTocItem>,
        chapters: List<Chapter>,
        level: Int = 0,
        idPrefix: String = "toc",
        lookup: ChapterIndexLookup = ChapterIndexLookup(chapters)
    ): List<TocNode> {
        if (tocItems.isEmpty()) return emptyList()
        val result = mutableListOf<TocNode>()
        for ((idx, item) in tocItems.withIndex()) {
            val nodeId = "${idPrefix}_${level}_$idx"
            val targetChapter = if (item.href.isNotEmpty()) {
                lookup.findChapter(item.href)
            } else {
                null
            }
            val explicitAnchor = if (item.href.contains('#')) {
                item.href.substringAfter('#').takeIf { it.isNotEmpty() }
            } else null
            val anchor = explicitAnchor
                ?: targetChapter?.anchorId
                ?: targetChapter?.primaryResourcePath?.substringAfter('#', "")?.takeIf { it.isNotEmpty() }

            val childNodes = if (item.children.isEmpty()) {
                emptyList()
            } else {
                buildTocTree(
                    tocItems = item.children,
                    chapters = chapters,
                    level = level + 1,
                    idPrefix = nodeId,
                    lookup = lookup
                )
            }

            result.add(
                TocNode(
                    id = nodeId,
                    title = item.title,
                    level = level,
                    targetChapterIndex = targetChapter?.index,
                    targetAnchor = anchor,
                    children = childNodes
                )
            )
        }
        return result
    }
}
