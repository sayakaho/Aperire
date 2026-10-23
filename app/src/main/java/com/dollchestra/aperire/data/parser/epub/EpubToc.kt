package com.dollchestra.aperire.data.parser.epub

import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.domain.reader.math.ReaderPathMath
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

/**
 * EPUB 原始目录大纲条目数据模型。
 *
 * @property href 相对归档的超链接目标（可能携带锚点，如 "ch1.xhtml#sec1"）
 * @property children 嵌套子目录列表
 */
data class EpubTocItem(
    val title: String,
    val href: String,
    val children: List<EpubTocItem> = emptyList()
)

/**
 * EPUB 章节切片构建与结构化大纲目录映射结果。
 */
data class EpubChaptersResult(
    val chapters: List<Chapter>,
    val toc: List<EpubTocItem>,
    val wordCount: Long,
    val tocTree: List<TocNode> = emptyList()
)

/**
 * EPUB 目录树解析与逻辑章节构建器。
 * 结合 Spine 阅读序与 TOC 权威条目，将物理 XHTML 文件流划分为逻辑章节（合并多切片分卷、拆分单文件多锚点）。
 */
object EpubTocParser {

    /**
     * 从 EPUB 归档中解析出完整的原始目录大纲树。
     *
     * @param archive 已就绪的 [EpubArchive]
     * @param packageInfo OPF 包文件元数据
     * @return 包含层级关系的 [EpubTocItem] 列表
     */
    fun parseToc(archive: EpubArchive, packageInfo: EpubPackageInfo): List<EpubTocItem> {
        // 1. 优先尝试 EPUB 3 Nav
        val navItem = packageInfo.manifest.values.firstOrNull { it.properties.contains("nav", ignoreCase = true) }
        if (navItem != null && archive.hasEntry(navItem.fullPath)) {
            val navItems = extractTocFromNav(archive, navItem)
            if (navItems.isNotEmpty()) return navItems
        }

        // 2. 其次尝试 EPUB 2 NCX
        val ncxItem = packageInfo.manifest.values.firstOrNull {
            it.mediaType.equals("application/x-dtbncx+xml", ignoreCase = true) || it.id.equals("ncx", ignoreCase = true)
        }
        if (ncxItem != null && archive.hasEntry(ncxItem.fullPath)) {
            val ncxItems = extractTocFromNcx(archive, ncxItem)
            if (ncxItems.isNotEmpty()) return ncxItems
        }

        return emptyList()
    }

    private fun extractTocFromNav(archive: EpubArchive, navItem: EpubManifestItem): List<EpubTocItem> {
        val navBaseDir = if (navItem.fullPath.contains('/')) navItem.fullPath.substringBeforeLast('/') + "/" else ""
        val content = archive.readText(navItem.fullPath)
        val doc = Jsoup.parse(content)

        val tocNav = doc.select("nav").firstOrNull { nav ->
            nav.attr("epub:type").equals("toc", ignoreCase = true) ||
            nav.attr("type").equals("toc", ignoreCase = true) ||
            nav.hasClass("toc") ||
            nav.id().equals("toc", ignoreCase = true)
        } ?: doc.selectFirst("nav:has(ol)") ?: doc.selectFirst("nav") ?: return emptyList()

        val topOl = tocNav.selectFirst("> ol") ?: tocNav.selectFirst("ol") ?: return emptyList()

        fun parseOl(ol: Element): List<EpubTocItem> {
            val items = mutableListOf<EpubTocItem>()
            for (li in ol.children().filter { it.tagName().equals("li", ignoreCase = true) }) {
                val a = li.selectFirst("> a, > span > a") ?: li.selectFirst("a")
                val title = a?.text()?.trim() ?: li.selectFirst("> span, > h1, > h2, > h3")?.text()?.trim() ?: ""
                val rawHref = a?.attr("href")?.trim() ?: ""
                val subOl = li.selectFirst("> ol") ?: li.selectFirst("ol")
                val subItems = if (subOl != null) parseOl(subOl) else emptyList()

                if (title.isNotEmpty() && rawHref.isNotEmpty()) {
                    val fullHref = if (rawHref.startsWith("#")) {
                        navItem.fullPath + rawHref
                    } else {
                        ReaderPathMath.resolveRelative(navBaseDir, decodeUrl(rawHref))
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

        return parseOl(topOl)
    }

    private fun extractTocFromNcx(archive: EpubArchive, ncxItem: EpubManifestItem): List<EpubTocItem> {
        val ncxBaseDir = if (ncxItem.fullPath.contains('/')) ncxItem.fullPath.substringBeforeLast('/') + "/" else ""
        val content = archive.readText(ncxItem.fullPath)
        val doc = Jsoup.parse(content, "", Parser.xmlParser())
        val navMap = doc.selectFirst("navMap") ?: return emptyList()

        fun parseNavPoint(np: Element): EpubTocItem? {
            val label = np.selectFirst("> navLabel > text")?.text()?.trim() ?: return null
            val rawSrc = np.selectFirst("> content")?.attr("src")?.trim() ?: ""
            val resolvedHref = if (rawSrc.isNotEmpty()) {
                val fullHref = if (rawSrc.startsWith("#")) {
                    ncxItem.fullPath + rawSrc
                } else {
                    ReaderPathMath.resolveRelative(ncxBaseDir, decodeUrl(rawSrc))
                }
                val (filePath, anchor) = archive.splitHref(fullHref)
                if (!anchor.isNullOrEmpty()) "$filePath#$anchor" else filePath
            } else ""
            val subPoints = np.select("> navPoint").mapNotNull { parseNavPoint(it) }
            return EpubTocItem(title = label, href = resolvedHref, children = subPoints)
        }

        return navMap.select("> navPoint").mapNotNull { parseNavPoint(it) }
    }

    /**
     * 将树状层级目录展平为一维扁平列表，自动消除同级与父级重复锚点。
     *
     * @param items 树状目录条目列表
     * @return 展平后的一维目录条目列表
     */
    fun flattenToc(items: List<EpubTocItem>): List<EpubTocItem> {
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
    fun buildChapters(
        bookId: Long,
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

        var totalEstimatedWordCount = 0L

        val spineMetas = packageInfo.spine.mapIndexed { index, entryPath ->
            val normPath = ReaderPathMath.normalizePath(entryPath)
            val byteSize = archive.getEntrySize(normPath)
            val tocItems = tocItemsBySpine[normPath.lowercase()] ?: emptyList()

            val isCover = index == 0 && (
                normPath.contains("cover", ignoreCase = true) ||
                (packageInfo.coverPath != null && normPath.contains(packageInfo.coverPath.substringAfterLast('/'), ignoreCase = true))
            )

            val estimatedWords = (byteSize / 3).coerceAtLeast(0L)
            totalEstimatedWordCount += estimatedWords

            val heading = if (flatToc.isEmpty() && archive.hasEntry(normPath)) {
                try {
                    val html = archive.readText(normPath)
                    HEADING_REGEX.find(html)?.groupValues?.get(1)?.trim()?.takeIf {
                        it.length <= 60 && !it.equals(bookTitle, ignoreCase = true)
                    }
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
                wordCount = estimatedWords,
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

            fun toChapter(bookId: Long, index: Int): Chapter {
                val path = spinePaths.joinToString("|")
                val anchorId = path.substringAfter('#', "").takeIf { it.isNotEmpty() }
                return Chapter(
                    bookId = bookId,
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
                        bookId = bookId,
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
                        chapters.add(currentDraft.toChapter(bookId, chapters.size))
                        currentDraft = null
                    }
                    for (item in meta.tocItems) {
                        val anchorId = item.href.substringAfter('#', "").takeIf { it.isNotEmpty() }
                        chapters.add(
                            Chapter(
                                bookId = bookId,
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
                        chapters.add(currentDraft.toChapter(bookId, chapters.size))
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
                    if (currentDraft != null) {
                        // 属于当前逻辑章节的连续分卷切片（如 ch1_0001 -> ch1_0002 等）
                        currentDraft.spinePaths.add(meta.path)
                        currentDraft.byteLength += meta.byteSize
                        currentDraft.wordCount += meta.wordCount
                    } else {
                        // 处于首个 TOC 项之前或多锚点切片后的未列入目录文件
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
                chapters.add(currentDraft.toChapter(bookId, chapters.size))
            }
        }

        // 回退保障：若解析后章节依然为空且存在扁平 TOC，按 TOC 补全
        if (chapters.isEmpty() && flatToc.isNotEmpty()) {
            for (item in flatToc) {
                chapters.add(
                    Chapter(
                        bookId = bookId,
                        index = chapters.size,
                        title = item.title,
                        resourcePath = item.href
                    )
                )
            }
        }

        val normalizedTocTree = normalizeTocTree(tocTree)
        val finalTocTree = if (normalizedTocTree.isNotEmpty()) {
            buildTocTree(normalizedTocTree, chapters)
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

        val totalWordCount = if (totalEstimatedWordCount > 0L) {
            totalEstimatedWordCount
        } else {
            chapters.sumOf { it.byteLength } / 3
        }.coerceAtLeast(1L)

        return EpubChaptersResult(
            chapters = chapters,
            toc = tocTree,
            wordCount = totalWordCount,
            tocTree = finalTocTree
        )
    }

    private val HEADING_REGEX = Regex("""<h[12]\b[^>]*>([^<]+)</h[12]>""", RegexOption.IGNORE_CASE)

    private const val MIN_ILLUSTRATION_DIMENSION = 120
    private const val MIN_ILLUSTRATION_AREA = 36_000L
    private const val MAX_ILLUSTRATION_ASPECT_RATIO = 5.5f

    /**
     * 插图几何尺寸与比例过滤规则，剔除细长分割线、装饰性小图标与非标比例位图。
     */
    internal fun isQualifyingIllustration(width: Int, height: Int): Boolean {
        if (width < MIN_ILLUSTRATION_DIMENSION || height < MIN_ILLUSTRATION_DIMENSION) return false
        if (width.toLong() * height.toLong() < MIN_ILLUSTRATION_AREA) return false
        val maxDim = maxOf(width, height).toFloat()
        val minDim = minOf(width, height).toFloat()
        if (maxDim / minDim > MAX_ILLUSTRATION_ASPECT_RATIO) return false
        return true
    }

    /**
     * 将平级但语义上属于分类标题（无超链接且无直接子项）的节点，归纳为其后紧随子项的父级容器。
     */
    fun normalizeTocTree(items: List<EpubTocItem>): List<EpubTocItem> {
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

    /**
     * 将解析出的 [EpubTocItem] 树转换为与底层 [Chapter.index] 双向绑定的领域目录模型 [TocNode] 树。
     */
    fun buildTocTree(
        tocItems: List<EpubTocItem>,
        chapters: List<Chapter>,
        level: Int = 0,
        idPrefix: String = "toc"
    ): List<TocNode> {
        if (tocItems.isEmpty()) return emptyList()
        val result = mutableListOf<TocNode>()
        for ((idx, item) in tocItems.withIndex()) {
            val nodeId = "${idPrefix}_${level}_$idx"
            val targetChapter = if (item.href.isNotEmpty()) {
                ReaderPathMath.findChapterByPathOrAnchor(chapters, item.href)
            } else {
                null
            }
            val anchor = if (item.href.contains('#')) item.href.substringAfter('#') else null

            val childNodes = if (item.children.isEmpty()) {
                emptyList()
            } else {
                buildTocTree(
                    tocItems = item.children,
                    chapters = chapters,
                    level = level + 1,
                    idPrefix = nodeId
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

    private fun decodeUrl(url: String): String {
        return try {
            java.net.URLDecoder.decode(url, "UTF-8")
        } catch (_: Exception) {
            url
        }
    }
}
