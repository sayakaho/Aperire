package com.dollchestra.aperire.data.parser.epub

import com.dollchestra.aperire.domain.model.BookIllustration
import com.dollchestra.aperire.domain.model.Chapter
import com.dollchestra.aperire.domain.model.TocNode
import com.dollchestra.aperire.domain.reader.math.ReaderPathMath
import com.dollchestra.aperire.domain.text.WordCounter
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
 * EPUB 章节构建与大纲目录抽取聚合结果。
 *
 * @property wordCount 全书正文净字符估算总数
 * @property tocTree 绑定了具体 targetChapterIndex 的标准化目录节点树
 * @property illustrations 提取出的有效正文插图清单
 */
data class EpubChaptersResult(
    val chapters: List<Chapter>,
    val toc: List<EpubTocItem>,
    val wordCount: Long,
    val tocTree: List<TocNode> = emptyList(),
    val illustrations: List<BookIllustration> = emptyList()
)

/**
 * EPUB 目录树解析与逻辑章节构建器。
 *
 * 职责与业务边界：
 * - 优先解析 EPUB 3 标准的 Nav XHTML，其次回退至 EPUB 2 的 NCX XML；
 * - 结合 Spine 顺序与 TOC 权威条目，将物理 XHTML 文件流划分为逻辑章节（合并多切片分卷、拆分单文件多锚点）；
 * - 提取整书中的有效插图画廊，剔除装饰性图标与 Emoji；
 * - 不负责具体的 DOM 清洗与渲染（由 EpubChapterPipeline 负责）。
 *
 * 生命周期与托管约束：
 * - 全局静态无状态单例对象（`object`）。
 *
 * 并发与线程安全模型：
 * - 无可变内部状态，方法完全基于参数计算产出，属于线程安全实现。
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
                        EpubArchive.resolveRelative(navBaseDir, decodeUrl(rawHref))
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
                    EpubArchive.resolveRelative(ncxBaseDir, decodeUrl(rawSrc))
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
                    val parentFile = EpubArchive.normalizePath(parentHref.substringBefore('#'))
                    val itemFile = EpubArchive.normalizePath(item.href.substringBefore('#'))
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

    private data class RawSpineImage(
        val resolvedPath: String,
        val alt: String?,
        val localBlockIndex: Int = 0
    )

    private data class SpineItemMeta(
        val path: String,
        val htmlTitle: String?,
        val heading: String?,
        val isCover: Boolean,
        val byteSize: Long,
        val wordCount: Long = 0L,
        val tocItems: List<EpubTocItem>,
        val rawImages: List<RawSpineImage> = emptyList(),
        val blockCount: Int = 0
    )

    /**
     * 结合 Spine 阅读序、XHTML 文档结构与 TOC 目录项，构建全书逻辑章节、字数统计与插图画廊。
     *
     * @param bookId 预分配的数据库图书主键 ID
     * @param packageInfo OPF 元数据与 Spine 文件列表
     * @param archive 已就绪的 [EpubArchive]
     * @return 包含逻辑章节、结构化目录树与插图画廊的构建结果 [EpubChaptersResult]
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

        var totalWordCount = 0L

        // 1. 全局预先扫描全部 Spine 文件的 Header / Title / 尺寸与候选图片信息
        val spineMetas = packageInfo.spine.mapIndexed { index, entryPath ->
            val normPath = EpubArchive.normalizePath(entryPath)
            val byteSize = archive.getEntrySize(normPath)
            val tocItems = tocItemsBySpine[normPath.lowercase()] ?: emptyList()

            if (!archive.hasEntry(normPath)) {
                SpineItemMeta(normPath, null, null, false, byteSize, 0L, tocItems)
            } else {
                try {
                    val html = archive.readText(normPath)
                    val doc = Jsoup.parse(html)
                    val bodyText = doc.body()?.text()
                    val wordCount = if (!bodyText.isNullOrEmpty()) {
                        val c = WordCounter.countWords(bodyText).toLong()
                        totalWordCount += c
                        c
                    } else 0L

                    val rawTitle = doc.title().trim()
                    val isBookTitle = rawTitle.equals(bookTitle, ignoreCase = true)
                    val htmlTitle = if (rawTitle.isNotEmpty() && rawTitle.length <= 60 && !isBookTitle) rawTitle else null

                    val h = doc.selectFirst("h1, h2")?.text()?.trim()
                    val heading = if (!h.isNullOrEmpty() && h.length <= 60 && !h.equals(bookTitle, ignoreCase = true)) h else null

                    val isCover = index == 0 && (
                        normPath.contains("cover", ignoreCase = true) ||
                        (packageInfo.coverPath != null && doc.select("img, image").any { el ->
                            val src = el.attr("src").ifEmpty { el.attr("href") }.ifEmpty { el.attr("xlink:href") }
                            src.isNotEmpty() && packageInfo.coverPath.contains(src.substringAfterLast('/'), ignoreCase = true)
                        }) ||
                        (doc.selectFirst("img, image") != null && (doc.body()?.text()?.trim()?.length ?: 0) < 20)
                    )

                    val (rawImages, blockCount) = extractRawImagesFromDoc(doc, normPath)

                    SpineItemMeta(normPath, htmlTitle, heading, isCover, byteSize, wordCount, tocItems, rawImages, blockCount)
                } catch (_: Exception) {
                    SpineItemMeta(normPath, null, null, false, byteSize, 0L, tocItems)
                }
            }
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
                val title = meta.htmlTitle?.ifEmpty { null }
                    ?: meta.heading?.ifEmpty { null }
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
                            meta.htmlTitle?.ifEmpty { null }
                                ?: meta.heading?.ifEmpty { null }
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

        val illustrations = buildIllustrations(
            archive = archive,
            packageInfo = packageInfo,
            chapters = chapters,
            spineMetas = spineMetas
        )

        return EpubChaptersResult(
            chapters = chapters,
            toc = tocTree,
            wordCount = totalWordCount,
            tocTree = finalTocTree,
            illustrations = illustrations
        )
    }

    private val DECORATIVE_TOKEN_REGEX = Regex(
        """\b(gaiji|emoji|ornament|divider|icon|line|logo|badge|bullet)\b""",
        RegexOption.IGNORE_CASE
    )

    private val SUPPORTED_BITMAP_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif")

    private const val MIN_ILLUSTRATION_DIMENSION = 120
    private const val MIN_ILLUSTRATION_AREA = 36_000L
    private const val MAX_ILLUSTRATION_ASPECT_RATIO = 5.5f
    private const val MAX_REPEATED_SPINE_OCCURRENCES = 3

    internal fun isQualifyingIllustration(width: Int, height: Int): Boolean {
        if (width < MIN_ILLUSTRATION_DIMENSION || height < MIN_ILLUSTRATION_DIMENSION) return false
        if (width.toLong() * height.toLong() < MIN_ILLUSTRATION_AREA) return false
        val maxDim = maxOf(width, height).toFloat()
        val minDim = minOf(width, height).toFloat()
        if (maxDim / minDim > MAX_ILLUSTRATION_ASPECT_RATIO) return false
        return true
    }

    private fun isDecorativeImageElement(el: Element): Boolean {
        if (el.attr("role").equals("presentation", ignoreCase = true) ||
            el.attr("aria-hidden").equals("true", ignoreCase = true)
        ) {
            return true
        }
        val declaredW = el.attr("width").removeSuffix("px").trim().toIntOrNull()
        val declaredH = el.attr("height").removeSuffix("px").trim().toIntOrNull()
        if ((declaredW != null && declaredW in 1 until MIN_ILLUSTRATION_DIMENSION) ||
            (declaredH != null && declaredH in 1 until MIN_ILLUSTRATION_DIMENSION)
        ) {
            return true
        }
        val combinedClass = "${el.className()} ${el.parent()?.className().orEmpty()}"
        if (DECORATIVE_TOKEN_REGEX.containsMatchIn(combinedClass)) {
            return true
        }
        return false
    }

    private const val READER_BLOCK_SELECTOR =
        "p, h1, h2, h3, h4, h5, h6, blockquote, pre, div.paragraph, div.image-wrapper, div.center, div.illust, figure, img, svg:has(image)"

    private fun extractRawImagesFromDoc(doc: Document, spineNormPath: String): Pair<List<RawSpineImage>, Int> {
        val baseDir = if (spineNormPath.contains('/')) {
            spineNormPath.substringBeforeLast('/') + "/"
        } else {
            ""
        }
        val blocks = doc.body()?.select(READER_BLOCK_SELECTOR).orEmpty()
        val result = mutableListOf<RawSpineImage>()
        for (el in doc.select("img[src], image[href], image[xlink:href]")) {
            if (isDecorativeImageElement(el)) continue
            val rawSrc = el.attr("src")
                .ifEmpty { el.attr("href") }
                .ifEmpty { el.attr("xlink:href") }
                .trim()
            if (rawSrc.isEmpty() ||
                rawSrc.startsWith("data:", ignoreCase = true) ||
                rawSrc.startsWith("http://", ignoreCase = true) ||
                rawSrc.startsWith("https://", ignoreCase = true)
            ) {
                continue
            }
            val cleanSrc = decodeUrl(rawSrc.substringBefore('#').substringBefore('?')).trim()
            if (cleanSrc.isEmpty()) continue
            val resolvedPath = if (cleanSrc.startsWith("/")) {
                EpubArchive.normalizePath(cleanSrc)
            } else {
                EpubArchive.resolveRelative(baseDir, cleanSrc)
            }
            val altText = el.attr("alt").trim().ifEmpty {
                el.parents().firstOrNull { it.tagName().equals("figure", ignoreCase = true) }
                    ?.selectFirst("figcaption")?.text()?.trim()
            }?.ifEmpty { null }
            val blockIdx = blocks.indexOf(el).takeIf { it >= 0 }
                ?: el.parents().firstNotNullOfOrNull { parent -> blocks.indexOf(parent).takeIf { it >= 0 } }
                ?: 0
            result.add(RawSpineImage(resolvedPath = resolvedPath, alt = altText, localBlockIndex = blockIdx))
        }
        return result to blocks.size
    }

    private fun buildIllustrations(
        archive: EpubArchive,
        packageInfo: EpubPackageInfo,
        chapters: List<Chapter>,
        spineMetas: List<SpineItemMeta>
    ): List<BookIllustration> {
        val spineMetaByPath = spineMetas.associateBy { it.path.lowercase() }
        val spineFrequency = mutableMapOf<String, Int>()
        for (meta in spineMetas) {
            val uniquePaths = meta.rawImages.map { it.resolvedPath.lowercase() }.toSet()
            for (p in uniquePaths) {
                spineFrequency[p] = (spineFrequency[p] ?: 0) + 1
            }
        }

        val normCoverPath = packageInfo.coverPath?.let { EpubArchive.normalizePath(it) }
        val dimsCache = mutableMapOf<String, Pair<Int, Int>?>()
        val addedPaths = mutableSetOf<String>()
        val illustrations = mutableListOf<BookIllustration>()

        for (chapter in chapters) {
            val spinePaths = chapter.resourcePaths
                .map { archive.extractEntryPath(it) }
                .distinctBy { it.lowercase() }

            var chapterBlockOffset = 0
            for (spinePath in spinePaths) {
                val meta = spineMetaByPath[spinePath.lowercase()] ?: continue
                for (rawImg in meta.rawImages) {
                    val pathKey = rawImg.resolvedPath.lowercase()
                    if (pathKey in addedPaths) continue

                    val isCoverImage = normCoverPath != null && pathKey == normCoverPath.lowercase()
                    val occurrences = spineFrequency[pathKey] ?: 0
                    if (!isCoverImage && occurrences >= MAX_REPEATED_SPINE_OCCURRENCES) {
                        continue
                    }

                    val ext = rawImg.resolvedPath.substringAfterLast('.', "").lowercase()
                    if (ext !in SUPPORTED_BITMAP_EXTENSIONS) continue

                    if (!archive.hasEntry(rawImg.resolvedPath)) continue

                    val dims = dimsCache.getOrPut(pathKey) {
                        ImageHeaderParser.resolveArchiveImageDimensions(archive, rawImg.resolvedPath)
                    } ?: continue

                    if (!isQualifyingIllustration(dims.first, dims.second)) continue

                    addedPaths.add(pathKey)
                    illustrations.add(
                        BookIllustration(
                            path = rawImg.resolvedPath,
                            chapterIndex = chapter.index,
                            chapterTitle = chapter.title,
                            alt = rawImg.alt,
                            width = dims.first,
                            height = dims.second,
                            blockIndex = chapterBlockOffset + rawImg.localBlockIndex
                        )
                    )
                }
                chapterBlockOffset += meta.blockCount
            }
        }

        // 若 OPF 声明了独立封面图但未被任何正文章节引用，将其补入画廊首位
        if (normCoverPath != null && normCoverPath.lowercase() !in addedPaths && archive.hasEntry(normCoverPath)) {
            val coverExt = normCoverPath.substringAfterLast('.', "").lowercase()
            if (coverExt in SUPPORTED_BITMAP_EXTENSIONS) {
                val dims = ImageHeaderParser.resolveArchiveImageDimensions(archive, normCoverPath)
                if (dims != null && isQualifyingIllustration(dims.first, dims.second)) {
                    val firstChapterTitle = chapters.firstOrNull()?.title.orEmpty()
                    illustrations.add(
                        0,
                        BookIllustration(
                            path = normCoverPath,
                            chapterIndex = 0,
                            chapterTitle = firstChapterTitle,
                            alt = null,
                            width = dims.first,
                            height = dims.second
                        )
                    )
                }
            }
        }

        return illustrations
    }

    /**
     * 将平级但语义上属于分类标题（无超链接且无直接子项）的节点，归纳为其后紧随子项的父级容器。
     *
     * @param items 待规范化的原始目录列表
     * @return 归纳嵌套后的目录列表
     */
    fun normalizeTocTree(items: List<EpubTocItem>): List<EpubTocItem> {
        val normalized = mutableListOf<EpubTocItem>()
        var currentCategory: EpubTocItem? = null
        val categoryChildren = mutableListOf<EpubTocItem>()

        fun flushCategory() {
            val cat = currentCategory ?: return
            normalized.add(cat.copy(children = normalizeTocTree(categoryChildren)))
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
                    normalized.add(item.copy(children = normalizeTocTree(item.children)))
                }
            }
        }
        flushCategory()
        return normalized
    }

    /**
     * 将解析出的 [EpubTocItem] 树转换为与底层 [Chapter.index] 双向绑定的领域目录模型 [TocNode] 树。
     *
     * @param tocItems 原始层级目录列表
     * @param chapters 已构建完成的章节实体列表
     * @param level 当前树层级深度（0-indexed）
     * @param idPrefix 节点唯一 ID 前缀
     * @return 转换后的 [TocNode] 树
     */
    fun buildTocTree(
        tocItems: List<EpubTocItem>,
        chapters: List<Chapter>,
        level: Int = 0,
        idPrefix: String = "toc"
    ): List<TocNode> {
        val result = mutableListOf<TocNode>()
        for ((idx, item) in tocItems.withIndex()) {
            val nodeId = "${idPrefix}_${level}_$idx"
            val targetChapter = if (item.href.isNotEmpty()) {
                ReaderPathMath.findChapterByPathOrAnchor(chapters, item.href)
            } else {
                null
            }
            val anchor = if (item.href.contains('#')) item.href.substringAfter('#') else null

            val childNodes = buildTocTree(
                tocItems = item.children,
                chapters = chapters,
                level = level + 1,
                idPrefix = nodeId
            )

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
