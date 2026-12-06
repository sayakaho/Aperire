package com.dollchestra.aperire.data.parser.epub

import androidx.collection.LruCache
import com.dollchestra.aperire.data.parser.BookArchive
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.ChapterBundlePayload
import com.dollchestra.aperire.domain.reader.ReaderJson
import com.dollchestra.aperire.domain.reader.ReaderPathMath
import org.jsoup.Jsoup
import org.jsoup.nodes.DataNode
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException

/**
 * EPUB 章节内容富文本清洗、多分卷切片合并与舞台结构管道。
 *
 * 并发与线程安全模型：内部 LRU 缓存与 in-flight 去重表线程安全；Jsoup DOM 变换仅在方法内局部执行。
 */
class EpubChapterPipeline(
    maxCacheBytes: Int = DEFAULT_CACHE_BYTES
) {
    private data class CachedChapter(
        val bundleJson: String,
        val fullHtml: String?
    )

    private val processedChapterCache = object : LruCache<String, CachedChapter>(maxCacheBytes) {
        override fun sizeOf(key: String, value: CachedChapter): Int =
            (value.bundleJson.length + (value.fullHtml?.length ?: 0)) * 2
    }
    private val imageDimensionsCache = LruCache<String, Pair<Int, Int>>(512)
    private val inFlightParses = ConcurrentHashMap<String, CompletableFuture<CachedChapter>>()

    fun clearCache() {
        processedChapterCache.evictAll()
        imageDimensionsCache.evictAll()
    }

    fun trimToSize(maxBytes: Int) {
        processedChapterCache.trimToSize(maxBytes.coerceAtLeast(0))
    }

    private fun findMatchingChapter(
        targetPath: String,
        normalizedTarget: String,
        chapters: List<Chapter>
    ): Chapter? {
        if (chapters.isEmpty()) return null
        val normTarget = ReaderPathMath.normalizePath(targetPath)
        chapters.find { ch ->
            val primary = ch.primaryResourcePath ?: ch.resourcePath
            primary != null && ReaderPathMath.normalizePath(primary).equals(normTarget, ignoreCase = true)
        }?.let { return it }

        return chapters.find { ch ->
            val primary = ch.primaryResourcePath?.substringBefore('#')
            (primary != null && ReaderPathMath.normalizePath(primary).equals(normalizedTarget, ignoreCase = true)) ||
                ch.resourcePaths.any { path ->
                    ReaderPathMath.normalizePath(path.substringBefore('#')).equals(normalizedTarget, ignoreCase = true)
                }
        }
    }

    fun processChapterBundleJson(
        archive: BookArchive,
        bookId: Long,
        targetPath: String,
        chapters: List<Chapter> = emptyList(),
        resolvedChapter: Chapter? = null,
        resourcePrefix: String = "/"
    ): String {
        return processInternal(
            archive = archive,
            bookId = bookId,
            targetPath = targetPath,
            chapters = chapters,
            resolvedChapter = resolvedChapter,
            resourcePrefix = normalizeResourcePrefix(resourcePrefix),
            includeFullHtml = false
        ).bundleJson
    }

    /**
     * 轻量提取单章合格插图列表：无图章节零 DOM 分配秒过，且不污染渲染 LRU 缓存。
     */
    fun harvestChapterIllustrations(
        archive: BookArchive,
        bookId: Long,
        chapter: Chapter
    ): List<BookIllustration> {
        val splitPaths = chapter.resourcePaths
            .map { archive.extractEntryPath(it) }
            .filter { archive.hasEntry(it) }
        val targetPaths = if (splitPaths.isNotEmpty()) {
            splitPaths
        } else {
            val primary = archive.extractEntryPath(chapter.primaryResourcePath)
            if (primary.isNotEmpty() && archive.hasEntry(primary)) listOf(primary) else emptyList()
        }
        if (targetPaths.isEmpty()) return emptyList()

        val allIllustrations = mutableListOf<BookIllustration>()
        var nextBlockIndex = 0
        for (path in targetPaths) {
            val rawHtml = archive.readText(path)
            if (!rawHtml.contains("<img", ignoreCase = true) && !rawHtml.contains("<image", ignoreCase = true)) {
                continue
            }
            val doc = Jsoup.parse(transformHtml(rawHtml))
            val (_, illusts) = rebaseAndCollect(
                doc = doc,
                chapterFilePath = path,
                archive = archive,
                bookId = bookId,
                chapterIndex = chapter.index,
                chapterTitle = chapter.title,
                rebaseUrls = true,
                collectIllustrations = true,
                resourcePrefix = "/",
                initialBlockIndex = nextBlockIndex
            )
            allIllustrations.addAll(illusts)
            nextBlockIndex += illusts.size
        }
        return allIllustrations
    }

    /**
     * 顺序扫描归档全部章节并聚合去重后的全书插图清单。
     */
    fun harvestBookIllustrations(
        archive: BookArchive,
        bookId: Long,
        chapters: List<Chapter>,
        coverPath: String? = null,
        onBeforeChapter: () -> Unit = {}
    ): List<BookIllustration> {
        val perChapterIllustrations = ArrayList<List<BookIllustration>>(chapters.size)
        for (chapter in chapters) {
            onBeforeChapter()
            perChapterIllustrations.add(harvestChapterIllustrations(archive, bookId, chapter))
        }
        return aggregateBookIllustrations(
            chapterIllustrations = perChapterIllustrations,
            coverPath = coverPath
        )
    }

    fun processChapterHtml(
        archive: BookArchive,
        bookId: Long,
        targetPath: String,
        chapters: List<Chapter> = emptyList(),
        resolvedChapter: Chapter? = null,
        resourcePrefix: String = "/"
    ): String {
        val entry = processInternal(
            archive = archive,
            bookId = bookId,
            targetPath = targetPath,
            chapters = chapters,
            resolvedChapter = resolvedChapter,
            resourcePrefix = normalizeResourcePrefix(resourcePrefix),
            includeFullHtml = true
        )
        return requireNotNull(entry.fullHtml)
    }

    private fun processInternal(
        archive: BookArchive,
        bookId: Long,
        targetPath: String,
        chapters: List<Chapter>,
        resolvedChapter: Chapter?,
        resourcePrefix: String,
        includeFullHtml: Boolean
    ): CachedChapter {
        val normalizedTarget = archive.extractEntryPath(targetPath)
        val targetChapter = resolvedChapter ?: findMatchingChapter(targetPath, normalizedTarget, chapters)
        val chapterIndex = targetChapter?.index ?: 0
        val htmlCacheKey = "$bookId:$normalizedTarget:$chapterIndex:$resourcePrefix"

        processedChapterCache.get(htmlCacheKey)?.let { cached ->
            if (!includeFullHtml || cached.fullHtml != null) {
                return cached
            }
        }

        val inFlightKey = "$htmlCacheKey:${if (includeFullHtml) 1 else 0}"
        val newFuture = CompletableFuture<CachedChapter>()
        val existingFuture = inFlightParses.putIfAbsent(inFlightKey, newFuture)
        if (existingFuture != null) {
            return try {
                existingFuture.get()
            } catch (e: ExecutionException) {
                throw (e.cause ?: e)
            }
        }

        return try {
            processedChapterCache.get(htmlCacheKey)?.let { cached ->
                if (!includeFullHtml || cached.fullHtml != null) {
                    newFuture.complete(cached)
                    return cached
                }
            }
            val parsed = parseAndCacheChapter(
                archive = archive,
                bookId = bookId,
                normalizedTarget = normalizedTarget,
                targetChapter = targetChapter,
                chapterIndex = chapterIndex,
                htmlCacheKey = htmlCacheKey,
                resourcePrefix = resourcePrefix,
                includeFullHtml = includeFullHtml
            )
            newFuture.complete(parsed)
            parsed
        } catch (t: Throwable) {
            newFuture.completeExceptionally(t)
            throw t
        } finally {
            inFlightParses.remove(inFlightKey, newFuture)
        }
    }

    private fun parseAndCacheChapter(
        archive: BookArchive,
        bookId: Long,
        normalizedTarget: String,
        targetChapter: Chapter?,
        chapterIndex: Int,
        htmlCacheKey: String,
        resourcePrefix: String,
        includeFullHtml: Boolean
    ): CachedChapter {
        val splitPaths = targetChapter?.resourcePaths
            ?.map { archive.extractEntryPath(it) }
            ?.filter { archive.hasEntry(it) }
            ?: emptyList()

        val chapterTitle = targetChapter?.title.orEmpty()

        val doc: Document
        val hasVisibleText: Boolean
        val chapterIllustrations: List<BookIllustration>

        if (splitPaths.size > 1) {
            doc = mergeSplitHtml(archive, splitPaths, chapterIndex, bookId, resourcePrefix)
            val (hasText, illusts) = rebaseAndCollect(
                doc = doc,
                chapterFilePath = splitPaths.first(),
                archive = archive,
                bookId = bookId,
                chapterIndex = chapterIndex,
                chapterTitle = chapterTitle,
                rebaseUrls = false,
                collectIllustrations = true,
                resourcePrefix = resourcePrefix
            )
            hasVisibleText = hasText
            chapterIllustrations = illusts
        } else {
            val rawHtml = archive.readText(normalizedTarget)
            doc = Jsoup.parse(transformHtml(rawHtml))
            sanitizeDocument(doc)
            val (hasText, illusts) = rebaseAndCollect(
                doc = doc,
                chapterFilePath = normalizedTarget,
                archive = archive,
                bookId = bookId,
                chapterIndex = chapterIndex,
                chapterTitle = chapterTitle,
                rebaseUrls = true,
                collectIllustrations = true,
                resourcePrefix = resourcePrefix
            )
            hasVisibleText = hasText
            chapterIllustrations = illusts
            for (styleEl in doc.select("head style")) {
                styleEl.attr("data-chapter-index", chapterIndex.toString())
            }
            for (linkEl in doc.select("head link[rel=stylesheet]")) {
                linkEl.attr("data-chapter-index", chapterIndex.toString())
            }
        }

        val isSingleIllustration = chapterIllustrations.size == 1 && !hasVisibleText
        val section = ensureStageSection(doc, chapterIndex, isSingleIllustration)
        val bundlePayload = buildBundlePayload(doc, section, chapterIndex)
        val bundleJson = ReaderJson.encodeToString(ChapterBundlePayload.serializer(), bundlePayload)
        val fullHtml = if (includeFullHtml) doc.outerHtml() else null
        val cached = CachedChapter(bundleJson = bundleJson, fullHtml = fullHtml)
        processedChapterCache.put(htmlCacheKey, cached)
        return cached
    }

    private fun buildBundlePayload(
        doc: Document,
        section: Element?,
        chapterIndex: Int
    ): ChapterBundlePayload {
        val externalCssUrls = doc.head()?.select("link[rel=stylesheet]")
            ?.mapNotNull { it.attr("href").trim().takeIf(::isSafeLocalStylesheetUrl) }
            ?.distinct()
            .orEmpty()
        val inlineCss = doc.head()?.select("style")
            ?.mapNotNull {
                sanitizeCss(it.data().replace(CHARSET_DIRECTIVE_REGEX, "")).trim().takeIf(String::isNotEmpty)
            }
            ?.joinToString("\n")
            .orEmpty()
        val bodyClasses = doc.body()?.classNames()
            ?.filter { cls ->
                !cls.startsWith("mr-") &&
                    cls != "paged-mode" &&
                    cls != "scroll-mode" &&
                    cls != "writing-horizontal" &&
                    cls != "writing-vertical-rl" &&
                    cls != "progression-ltr" &&
                    cls != "progression-rtl" &&
                    cls != "dark-mode" &&
                    cls != "hide-scrollbar"
            }
            .orEmpty()
        val sectionHtml = section?.outerHtml() ?: doc.body()?.html().orEmpty()
        return ChapterBundlePayload(
            chapterIndex = chapterIndex,
            externalCssUrls = externalCssUrls,
            inlineCss = inlineCss,
            bodyClasses = bodyClasses,
            sectionHtml = sectionHtml
        )
    }

    private fun normalizeResourcePrefix(prefix: String): String {
        val trimmed = prefix.trim()
        if (trimmed.isEmpty() || trimmed == "/") return "/"
        val withLeading = if (trimmed.startsWith("/")) trimmed else "/$trimmed"
        return if (withLeading.endsWith("/")) withLeading else "$withLeading/"
    }


    /**
     * 将正文节点包装入规范的标准章节节点结构 (`<section class="mr-chapter">`)。
     * 直接输出标准语义化 section 外壳，坚决不嵌套任何多余的 `#mr-active-stage` 容器节点。
     */
    internal fun wrapInStageStructure(
        doc: Document,
        chapterIndex: Int,
        isSingleIllustration: Boolean = false
    ): String {
        ensureStageSection(doc, chapterIndex, isSingleIllustration)
        return doc.outerHtml()
    }

    private fun ensureStageSection(
        doc: Document,
        chapterIndex: Int,
        isSingleIllustration: Boolean = false
    ): Element? {
        val body = doc.body() ?: return null

        val singleIllustClass = if (isSingleIllustration) " mr-single-illustration-chapter" else ""

        // 若正文已具备标准 section.mr-chapter，补齐属性后返回，杜绝重复嵌套
        val existingSection = body.selectFirst("section.mr-chapter")
        if (existingSection != null) {
            existingSection.attr("id", "chapter-$chapterIndex")
            existingSection.attr("data-chapter-index", chapterIndex.toString())
            if (isSingleIllustration && !existingSection.hasClass("mr-single-illustration-chapter")) {
                existingSection.addClass("mr-single-illustration-chapter")
            }
            return existingSection
        }

        val section = doc.createElement("section")
        val bodyClass = body.className().trim()
        val baseClass = if (bodyClass.isNotEmpty()) "mr-chapter $bodyClass" else "mr-chapter"
        val sectionClass = "$baseClass$singleIllustClass"
        section.attr("class", sectionClass)
        section.attr("id", "chapter-$chapterIndex")
        section.attr("data-chapter-index", chapterIndex.toString())

        val childNodes = body.childNodes().toList()
        for (node in childNodes) {
            section.appendChild(node)
        }
        body.appendChild(section)

        return section
    }

    /**
     * 合并多分卷 HTML 切片。
     * 在各自原始路径下完成 URL 绝对化变基后，将后续切片的样式和正文节点无损追加到首个分卷中。
     */
    internal fun mergeSplitHtml(
        archive: BookArchive,
        splitPaths: List<String>,
        chapterIndex: Int = 0,
        bookId: Long = 0L,
        resourcePrefix: String = "/"
    ): Document {
        val firstPath = splitPaths.first()
        val primaryDoc = Jsoup.parse(transformHtml(archive.readText(firstPath)))
        sanitizeDocument(primaryDoc)
        rebaseRelativeUrls(primaryDoc, firstPath, archive, bookId, resourcePrefix)
        for (styleEl in primaryDoc.select("head style")) {
            styleEl.attr("data-chapter-index", chapterIndex.toString())
        }
        for (linkEl in primaryDoc.select("head link[rel=stylesheet]")) {
            linkEl.attr("data-chapter-index", chapterIndex.toString())
        }
        val appendedStylesheetHrefs = primaryDoc.select("head link[rel=stylesheet]")
            .mapNotNullTo(HashSet()) { it.attr("href").takeIf(String::isNotEmpty) }

        for (i in 1 until splitPaths.size) {
            val partPath = splitPaths[i]
            val partDoc = Jsoup.parse(transformHtml(archive.readText(partPath)))
            sanitizeDocument(partDoc)
            rebaseRelativeUrls(partDoc, partPath, archive, bookId, resourcePrefix)

            val prefix = "part${i}_"
            val fragmentAttrs = listOf("href", "xlink:href")
            val urlRefAttrs = listOf("fill", "stroke", "clip-path", "filter", "marker-start", "marker-mid", "marker-end")
            // 仅重写指向本分卷内部 id 的引用；指向其他分卷或全书公共锚点的引用必须原样保留
            val localIds = partDoc.select("[id]").mapNotNullTo(HashSet()) { it.id().takeIf(String::isNotEmpty) }

            // 必须先于节点搬移执行：appendChild 会把节点从 partDoc 摘除，之后遍历将无法再访问分卷正文
            partDoc.traverse(object : org.jsoup.select.NodeVisitor {
                override fun head(node: org.jsoup.nodes.Node, depth: Int) {
                    if (node !is org.jsoup.nodes.Element) return
                    if (node.hasAttr("id")) {
                        node.attr("id", prefix + node.attr("id"))
                    }
                    for (attr in fragmentAttrs) {
                        val value = node.attr(attr)
                        if (value.startsWith("#") && localIds.contains(value.substring(1))) {
                            node.attr(attr, "#" + prefix + value.substring(1))
                        }
                    }
                    for (attr in urlRefAttrs) {
                        val value = node.attr(attr)
                        if (value.startsWith("url(#")) {
                            val targetId = value.removePrefix("url(#").substringBefore(')')
                            if (localIds.contains(targetId)) {
                                node.attr(attr, value.replaceFirst("url(#", "url(#$prefix"))
                            }
                        }
                    }
                }

                override fun tail(node: org.jsoup.nodes.Node, depth: Int) = Unit
            })

            for (styleEl in partDoc.select("head style")) {
                styleEl.attr("data-chapter-index", chapterIndex.toString())
                primaryDoc.head()?.appendChild(styleEl)
            }
            for (linkEl in partDoc.select("head link[rel=stylesheet]")) {
                linkEl.attr("data-chapter-index", chapterIndex.toString())
                val href = linkEl.attr("href")
                if (href.isEmpty() || appendedStylesheetHrefs.add(href)) {
                    primaryDoc.head()?.appendChild(linkEl)
                }
            }

            val bodyNodes = partDoc.body()?.childNodes()?.toList().orEmpty()
            for (node in bodyNodes) {
                primaryDoc.body()?.appendChild(node)
            }
        }
        return primaryDoc
    }

    /**
     * 合并多分卷 HTML 并输出字符串。
     */
    internal fun mergeSplitHtml(archive: BookArchive, splitPaths: List<String>): String {
        return mergeSplitHtml(archive, splitPaths, 0).outerHtml()
    }

    internal fun rebaseRelativeUrls(
        doc: Document,
        chapterFilePath: String,
        archive: BookArchive? = null,
        bookId: Long = 0L,
        resourcePrefix: String = "/"
    ) {
        rebaseAndCollect(
            doc = doc,
            chapterFilePath = chapterFilePath,
            archive = archive,
            bookId = bookId,
            chapterIndex = 0,
            chapterTitle = "",
            rebaseUrls = true,
            collectIllustrations = false,
            resourcePrefix = resourcePrefix
        )
    }

    /**
     * 单遍深度优先遍历：执行 URL 变基、图片固有尺寸注入、可见正文存在性短路探测与合格插图收集。
     */
    internal fun rebaseAndCollect(
        doc: Document,
        chapterFilePath: String,
        archive: BookArchive? = null,
        bookId: Long = 0L,
        chapterIndex: Int = 0,
        chapterTitle: String = "",
        rebaseUrls: Boolean = true,
        collectIllustrations: Boolean = true,
        resourcePrefix: String = "/",
        initialBlockIndex: Int = 0
    ): Pair<Boolean, List<BookIllustration>> {
        val normPrefix = normalizeResourcePrefix(resourcePrefix)
        val normChapterPath = ReaderPathMath.normalizePath(chapterFilePath)
        val baseDir = if (normChapterPath.contains('/')) {
            normChapterPath.substringBeforeLast('/') + "/"
        } else {
            ""
        }

        var hasVisibleText = false
        val illustrations = mutableListOf<BookIllustration>()
        var blockIdx = initialBlockIndex
        var bodyDepth = -1

        doc.traverse(object : org.jsoup.select.NodeVisitor {
            override fun head(node: org.jsoup.nodes.Node, depth: Int) {
                if (node is org.jsoup.nodes.TextNode) {
                    val needsTextCheck = collectIllustrations && !hasVisibleText && bodyDepth >= 0
                    if (needsTextCheck && node.getWholeText().isNotBlank()) {
                        hasVisibleText = true
                    }
                    return
                }
                if (node !is org.jsoup.nodes.Element) return
                val tag = node.normalName()
                if (bodyDepth < 0 && tag == "body") {
                    bodyDepth = depth
                }

                if (rebaseUrls && node.hasAttr("style")) {
                    val inlineStyle = node.attr("style")
                    if (inlineStyle.contains("url(", ignoreCase = true)) {
                        node.attr("style", rebaseCssUrls(inlineStyle, baseDir, normPrefix))
                    }
                }

                if (tag == "img") {
                    if (!node.hasAttr("decoding")) {
                        node.attr("decoding", "async")
                    }
                    val src = node.attr("src").trim()
                    val resolvedPath = when {
                        src.startsWith(normPrefix) -> src.removePrefix(normPrefix)
                        src.startsWith("/") -> {
                            val stripped = src.removePrefix("/")
                            if (rebaseUrls && normPrefix != "/") {
                                node.attr("src", "$normPrefix$stripped")
                            }
                            stripped
                        }
                        rebaseUrls && isRelativeResourceUrl(src) -> {
                            val resolved = ReaderPathMath.resolveRelative(baseDir, src)
                            node.attr("src", "$normPrefix$resolved")
                            resolved
                        }
                        rebaseUrls -> null
                        else -> src
                    }
                    var w = node.attr("width").toIntOrNull() ?: 0
                    var h = node.attr("height").toIntOrNull() ?: 0

                    if (rebaseUrls) {
                        rebaseSrcset(node, baseDir, normPrefix)
                    }

                    if (archive != null && !resolvedPath.isNullOrEmpty()) {
                        if (w <= 0 || h <= 0) {
                            val dims = resolveImageDimensions(archive, resolvedPath, bookId)
                            if (dims != null && dims.first > 0 && dims.second > 0) {
                                w = dims.first
                                h = dims.second
                                node.attr("width", w.toString())
                                node.attr("height", h.toString())
                            }
                        }
                        if (collectIllustrations) {
                            val combinedClass = "${node.className()} ${node.parent()?.className().orEmpty()}"
                            if (!DECORATIVE_TOKEN_REGEX.containsMatchIn(combinedClass) &&
                                w > 0 && h > 0 && isQualifyingIllustration(w, h)
                            ) {
                                val rawAlt = node.attr("alt").trim().ifEmpty { null }
                                val figcaptionAlt = if (rawAlt == null) {
                                    node.parents().firstOrNull { it.normalName().equals("figure", ignoreCase = true) }
                                        ?.selectFirst("figcaption")?.text()?.trim()?.ifEmpty { null }
                                } else null
                                illustrations.add(
                                    BookIllustration(
                                        path = resolvedPath,
                                        chapterIndex = chapterIndex,
                                        chapterTitle = chapterTitle,
                                        alt = rawAlt ?: figcaptionAlt,
                                        width = w,
                                        height = h,
                                        blockIndex = blockIdx++
                                    )
                                )
                            }
                        }
                    }

                    val parent = node.parent()
                    val parentTag = parent?.normalName()
                    val isDirectSingleChild = parent != null && parent.children().size == 1 && parent.ownText().isBlank()

                    if (parentTag == "figure") {
                        node.addClass("mr-block-img")
                        parent.addClass("mr-image-container")
                    } else if (isDirectSingleChild && parentTag in listOf("p", "div")) {
                        parent.addClass("mr-image-container")
                        node.addClass("mr-block-img")
                    } else if (parentTag == "a" && isDirectSingleChild) {
                        val grandParent = parent.parent()
                        if (grandParent != null && grandParent.children().size == 1 && grandParent.ownText().isBlank() &&
                            grandParent.normalName() in listOf("p", "div", "figure")
                        ) {
                            grandParent.addClass("mr-image-container")
                            node.addClass("mr-block-img")
                        }
                    } else if (parentTag in listOf("p", "span", "h1", "h2", "h3", "h4", "h5", "h6", "li", "td", "th")) {
                        if (w in 1..120 || h in 1..120 || (w <= 0 && h <= 0)) {
                            node.addClass("mr-inline-img")
                        }
                    }
                    return
                }

                if (!rebaseUrls) return

                when (tag) {
                    "source" -> {
                        rebaseAttr(node, "src", baseDir, normPrefix)
                        rebaseSrcset(node, baseDir, normPrefix)
                    }
                    "image" -> {
                        val href = node.attr("href").trim()
                        if (href.isNotEmpty() && isRelativeResourceUrl(href)) {
                            node.attr("href", "$normPrefix${ReaderPathMath.resolveRelative(baseDir, href)}")
                        }
                        val xlinkHref = node.attr("xlink:href").trim()
                        if (xlinkHref.isNotEmpty()) {
                            if (isRelativeResourceUrl(xlinkHref)) {
                                val resolved = ReaderPathMath.resolveRelative(baseDir, xlinkHref)
                                node.attr("xlink:href", "$normPrefix$resolved")
                                if (!node.hasAttr("href")) {
                                    node.attr("href", "$normPrefix$resolved")
                                }
                            } else if (!node.hasAttr("href")) {
                                node.attr("href", xlinkHref)
                            }
                        }
                    }
                    "link" -> {
                        if (node.attr("rel").equals("stylesheet", ignoreCase = true) || node.hasAttr("href")) {
                            rebaseAttr(node, "href", baseDir, normPrefix)
                        }
                    }
                    "use" -> {
                        rebaseFragmentAttr(node, "href", baseDir, normPrefix)
                        rebaseFragmentAttr(node, "xlink:href", baseDir, normPrefix)
                        if (node.hasAttr("xlink:href") && !node.hasAttr("href")) {
                            node.attr("href", node.attr("xlink:href"))
                        }
                    }
                    "style" -> {
                        val css = node.data()
                        if (css.contains("url(", ignoreCase = true)) {
                            val rebased = rebaseCssUrls(css, baseDir, normPrefix)
                            node.empty().appendChild(DataNode(rebased))
                        }
                    }
                    "video" -> {
                        rebaseAttr(node, "src", baseDir, normPrefix)
                        rebaseAttr(node, "poster", baseDir, normPrefix)
                    }
                    "audio", "track" -> {
                        rebaseAttr(node, "src", baseDir, normPrefix)
                    }
                }
            }

            override fun tail(node: org.jsoup.nodes.Node, depth: Int) = Unit
        })

        return Pair(hasVisibleText, illustrations)
    }

    private fun rebaseAttr(el: org.jsoup.nodes.Element, attr: String, baseDir: String, normPrefix: String) {
        val value = el.attr(attr).trim()
        if (value.isNotEmpty() && isRelativeResourceUrl(value)) {
            el.attr(attr, "$normPrefix${ReaderPathMath.resolveRelative(baseDir, value)}")
        }
    }

    private fun rebaseFragmentAttr(el: org.jsoup.nodes.Element, attr: String, baseDir: String, normPrefix: String) {
        val value = el.attr(attr).trim()
        if (value.isNotEmpty() && isRelativeResourceUrl(value)) {
            val pathWithoutSuffix = value.substringBefore('#').substringBefore('?')
            val suffix = value.removePrefix(pathWithoutSuffix)
            val resolved = ReaderPathMath.resolveRelative(baseDir, pathWithoutSuffix)
            el.attr(attr, "$normPrefix$resolved$suffix")
        }
    }

    private fun rebaseSrcset(el: org.jsoup.nodes.Element, baseDir: String, normPrefix: String) {
        val srcset = el.attr("srcset").trim()
        if (srcset.isNotEmpty()) {
            val parts = srcset.split(",").map { part ->
                val trimmed = part.trim()
                val spaceIdx = trimmed.indexOfFirst { it.isWhitespace() }
                val url = if (spaceIdx != -1) trimmed.substring(0, spaceIdx) else trimmed
                val descriptor = if (spaceIdx != -1) trimmed.substring(spaceIdx) else ""
                if (isRelativeResourceUrl(url)) {
                    val resolved = ReaderPathMath.resolveRelative(baseDir, url)
                    "$normPrefix$resolved$descriptor"
                } else {
                    part
                }
            }
            el.attr("srcset", parts.joinToString(", "))
        }
    }

    private fun rebaseCssUrls(css: String, baseDir: String, normPrefix: String): String {
        return CSS_URL_REGEX.replace(css) { match ->
            val quote = match.groupValues[1]
            val rawUrl = match.groupValues[2].trim()
            if (isRelativeResourceUrl(rawUrl)) {
                val pathWithoutSuffix = rawUrl.substringBefore('#').substringBefore('?')
                val suffix = rawUrl.removePrefix(pathWithoutSuffix)
                val resolved = ReaderPathMath.resolveRelative(baseDir, pathWithoutSuffix)
                "url($quote$normPrefix$resolved$suffix$quote)"
            } else {
                match.value
            }
        }
    }

    private fun isRelativeResourceUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("data:", ignoreCase = true) ||
            trimmed.startsWith("blob:", ignoreCase = true) ||
            trimmed.startsWith("javascript:", ignoreCase = true) ||
            trimmed.startsWith("/") ||
            trimmed.startsWith("#")
        ) {
            return false
        }
        return true
    }

    /**
     * 对 HTML 执行纯文本正则清洗与标签结构规范化。
     */
    internal fun transformHtml(html: String): String {
        var result = html

        // 移除 XML Prolog 声明（如 <?xml version="1.0"...?>），避免触发严格 XML 解析器错误
        result = result.removePrefix("\uFEFF")
        val firstNonWs = result.indexOfFirst { !it.isWhitespace() }
        if (firstNonWs != -1 && result.startsWith("<?xml", firstNonWs, ignoreCase = true)) {
            val xmlEnd = result.indexOf("?>", firstNonWs)
            if (xmlEnd != -1) {
                result = result.substring(xmlEnd + 2)
            }
        }

        if (result.contains("<svg", ignoreCase = true)) {
            result = result.replace(SVG_IMAGE_WRAPPER_REGEX) { match ->
                val hrefVal = match.groupValues[1]
                """<img src=$hrefVal class="viewport-img" decoding="async" loading="eager" alt="" />"""
            }
        }

        return result
    }

    internal fun sanitizeDocument(doc: Document) {
        doc.select(DISALLOWED_ELEMENTS_SELECTOR).remove()
        for (el in doc.allElements.toList()) {
            if (el !== doc) {
                sanitizeElement(el)
            }
        }
    }

    private fun sanitizeElement(el: Element) {
        val tag = el.normalName()
        if (tag == "link" && el.attr("rel").trim().lowercase() != "stylesheet") {
            el.remove()
            return
        }
        sanitizeElementAttributes(el, tag)
        if (tag == "style") {
            val cleanedCss = sanitizeCss(el.data())
            el.empty().appendChild(DataNode(cleanedCss))
        }
    }

    private fun sanitizeElementAttributes(el: Element, tag: String) {
        val attrsToRemove = mutableListOf<String>()
        val isAnchor = tag == "a" || tag == "area"
        for (attr in el.attributes().asList()) {
            val key = attr.key
            val lowerKey = key.lowercase()
            if (shouldRemoveAttribute(lowerKey, attr.value, isAnchor)) {
                attrsToRemove.add(key)
            } else if (lowerKey == "srcset") {
                val cleaned = sanitizeSrcset(attr.value)
                if (cleaned.isEmpty()) attrsToRemove.add(key) else el.attr(key, cleaned)
            } else if (lowerKey == "style") {
                val cleaned = sanitizeCss(attr.value)
                if (cleaned.isBlank()) attrsToRemove.add(key) else el.attr(key, cleaned)
            }
        }
        for (key in attrsToRemove) {
            el.removeAttr(key)
        }
    }

    private fun shouldRemoveAttribute(lowerKey: String, value: String, isAnchor: Boolean): Boolean {
        if (lowerKey.startsWith("on") || lowerKey == "srcdoc" || lowerKey == "formaction") {
            return true
        }
        return when (lowerKey) {
            "src", "poster", "data", "background" -> !isSafeResourceUrl(value)
            "href", "xlink:href" -> !(if (isAnchor) isSafeNavigationHref(value) else isSafeResourceUrl(value))
            else -> false
        }
    }

    private fun isSafeLocalStylesheetUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.startsWith("//") || trimmed.contains("..")) return false
        return trimmed.startsWith("/") && !hasDisallowedScheme(trimmed)
    }

    private fun sanitizeSrcset(srcset: String): String {
        return srcset.split(",")
            .mapNotNull { part ->
                val trimmed = part.trim()
                if (trimmed.isEmpty()) return@mapNotNull null
                val spaceIdx = trimmed.indexOfFirst { it.isWhitespace() }
                val url = if (spaceIdx != -1) trimmed.substring(0, spaceIdx) else trimmed
                if (isSafeResourceUrl(url)) trimmed else null
            }
            .joinToString(", ")
    }

    /**
     * 解析指定图片资源的真实固有像素宽高。
     * 优先通过文件头快速解码，带内存 LRU 缓存加速。
     */
    private fun resolveImageDimensions(archive: BookArchive, imagePath: String, bookId: Long = 0L): Pair<Int, Int>? {
        val normalized = ReaderPathMath.normalizePath(imagePath)
        val cacheKey = if (bookId != 0L) "$bookId:$normalized" else normalized
        imageDimensionsCache.get(cacheKey)?.let { return it }

        val dims = EpubImageHeaderParser.resolveArchiveImageDimensions(archive, normalized)

        if (dims != null && dims.first > 0 && dims.second > 0) {
            imageDimensionsCache.put(cacheKey, dims)
        }
        return dims
    }

    companion object {
        const val DEFAULT_CACHE_BYTES = 32 * 1024 * 1024

        private const val MIN_ILLUSTRATION_DIMENSION = 120
        private const val MIN_ILLUSTRATION_AREA = 36_000L
        private const val MAX_ILLUSTRATION_ASPECT_RATIO = 5.5f

        private const val DISALLOWED_ELEMENTS_SELECTOR =
            "script, iframe, frame, frameset, object, embed, applet, base, meta, " +
                "form, input, button, textarea, select, foreignObject, animate, animateMotion, animateTransform, set"

        private val SAFE_DATA_IMAGE_REGEX = Regex(
            """^data:image/(png|jpeg|jpg|gif|webp|avif|bmp);base64,[A-Za-z0-9+/=\s]+$""",
            RegexOption.IGNORE_CASE
        )

        private val SAFE_DATA_FONT_REGEX = Regex(
            """^data:(font/(woff2?|ttf|otf)|application/(font-woff2?|x-font-ttf|vnd\.ms-opentype));base64,[A-Za-z0-9+/=\s]+$""",
            RegexOption.IGNORE_CASE
        )

        private val SCHEME_PREFIX_REGEX = Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*:""")

        private val CSS_IMPORT_REGEX = Regex(
            """@import\s+(?:url\(\s*['"]?([^'")]+)['"]?\s*\)|['"]([^'"]+)['"])[^;]*;?""",
            RegexOption.IGNORE_CASE
        )

        private fun normalizeUrlForSchemeCheck(rawUrl: String): String =
            rawUrl.filterNot { it.isWhitespace() || it.code < 0x20 }.trim()

        private fun hasDisallowedScheme(rawUrl: String): Boolean {
            val normalized = normalizeUrlForSchemeCheck(rawUrl)
            if (normalized.startsWith("//")) return true
            return SCHEME_PREFIX_REGEX.containsMatchIn(normalized)
        }

        internal fun isSafeResourceUrl(rawUrl: String): Boolean {
            val normalized = normalizeUrlForSchemeCheck(rawUrl)
            if (normalized.isEmpty()) return false
            if (normalized.startsWith("#")) return true
            if (SAFE_DATA_IMAGE_REGEX.matches(normalized) || SAFE_DATA_FONT_REGEX.matches(normalized)) return true
            if (hasDisallowedScheme(normalized)) return false
            return true
        }

        internal fun isSafeNavigationHref(rawUrl: String): Boolean {
            val normalized = normalizeUrlForSchemeCheck(rawUrl)
            if (normalized.isEmpty()) return false
            if (normalized.startsWith("#")) return true
            val match = SCHEME_PREFIX_REGEX.find(normalized) ?: return !normalized.startsWith("//")
            val scheme = match.value.removeSuffix(":").lowercase()
            return scheme == "http" || scheme == "https" || scheme == "mailto"
        }

        internal fun sanitizeCss(css: String): String {
            if (css.isEmpty()) return css
            var result = CSS_IMPORT_REGEX.replace(css) { match ->
                val target = (match.groupValues[1].ifEmpty { match.groupValues[2] }).trim()
                if (isSafeResourceUrl(target)) match.value else ""
            }
            if (result.contains("url(", ignoreCase = true)) {
                result = CSS_URL_REGEX.replace(result) { match ->
                    val rawUrl = match.groupValues[2].trim()
                    if (isSafeResourceUrl(rawUrl)) match.value else "url(\"\")"
                }
            }
            return result
        }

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

        private val SVG_IMAGE_WRAPPER_REGEX = Regex(
            """<svg\b[^>]*>\s*<image\b[^>]*?(?:xlink:href|href)=(["'][^"']+?["'])[^>]*?\/?>\s*(?:<\/image>\s*)?<\/svg>""",
            RegexOption.IGNORE_CASE
        )

        private val CSS_URL_REGEX = Regex(
            """url\(\s*(['"]?)(.*?)\1\s*\)""",
            RegexOption.IGNORE_CASE
        )

        private val CHARSET_DIRECTIVE_REGEX = Regex(
            """@charset\s+["'][^"']*["'];?""",
            RegexOption.IGNORE_CASE
        )

        private val DECORATIVE_TOKEN_REGEX = Regex(
            """\b(gaiji|emoji|ornament|divider|icon|line|logo|badge|bullet)\b""",
            RegexOption.IGNORE_CASE
        )

        private const val MAX_REPEATED_CHAPTER_OCCURRENCES = 3

        /**
         * 聚合全书各章节插图，按物理阅读顺序去重并剔除跨章节重复出现的章头装饰徽标。
         */
        fun aggregateBookIllustrations(
            chapterIllustrations: List<List<BookIllustration>>,
            coverPath: String? = null
        ): List<BookIllustration> {
            val normCover = coverPath?.let { ReaderPathMath.normalizePath(it).lowercase() }
            val chapterOccurrences = mutableMapOf<String, Int>()
            for (chList in chapterIllustrations) {
                val uniqueInChapter = chList.map { it.path.lowercase() }.toSet()
                for (p in uniqueInChapter) {
                    chapterOccurrences[p] = (chapterOccurrences[p] ?: 0) + 1
                }
            }

            val added = mutableSetOf<String>()
            val result = mutableListOf<BookIllustration>()
            for (chList in chapterIllustrations) {
                for (illust in chList) {
                    val key = illust.path.lowercase()
                    if (key in added) continue
                    val isCover = normCover != null && key == normCover
                    if (!isCover && (chapterOccurrences[key] ?: 0) >= MAX_REPEATED_CHAPTER_OCCURRENCES) {
                        continue
                    }
                    added.add(key)
                    result.add(illust)
                }
            }
            return result
        }
    }
}
