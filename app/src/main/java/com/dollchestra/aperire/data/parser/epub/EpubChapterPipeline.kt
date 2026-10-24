package com.dollchestra.aperire.data.parser.epub

import android.graphics.BitmapFactory
import androidx.collection.LruCache
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.math.ReaderPathMath
import com.dollchestra.aperire.domain.reader.service.WordCounter
import org.jsoup.Jsoup
import org.jsoup.nodes.DataNode
import org.jsoup.nodes.Document
import java.io.InputStream

/**
 * 单个章节在清洗处理过程中伴随收获的字数与真实有序插画快照。
 */
data class ChapterHarvest(
    val chapterIndex: Int,
    val wordCount: Long,
    val illustrations: List<BookIllustration>
)

/**
 * EPUB 章节内容富文本清洗、多分卷切片合并与舞台结构管道。
 *
 * 职责与业务边界：
 * - 负责从 [EpubArchive] 中提取指定章节的 XHTML/HTML 正文；
 * - 负责多分卷切片（如同一个章节拆分为多个 html 文件）的样式提取与正文 DOM 合并；
 * - 负责相对 URL 绝对化变基（以 "/" 绝对根路径重定向）、XML Prolog 剥离、SVG 单图容器升级为 HTML5 <img> 标签；
 * - 负责为未显式标注尺寸的图片提取真实固有像素尺寸并注入宽高属性，杜绝排版渲染累计布局偏移（CLS）；
 * - 负责将章节正文前置包装至规范的标准章节节点结构 (`<section class="mr-chapter">`) 中，避免下游客户端执行二次 DOM 重排；
 * - 不负责拦截 WebView 网络资源请求（由 EpubAssetProvider 负责）。
 *
 * 生命周期与托管约束：
 * - 通常由单例提供者或仓储层持有，内部维护最大 [maxCacheEntries] 的已清洗 HTML 字符串 LRU 缓存。
 *
 * 并发与线程安全模型：
 * - 内部 LRU 缓存具备线程安全互斥保护，Jsoup DOM 变换为方法内局部实例操作，属于线程安全实现。
 */
class EpubChapterPipeline(
    maxCacheBytes: Int = DEFAULT_CACHE_BYTES
) {
    private data class CachedChapter(
        val html: String,
        val harvest: ChapterHarvest
    )

    private val processedChapterCache = object : LruCache<String, CachedChapter>(maxCacheBytes) {
        override fun sizeOf(key: String, value: CachedChapter): Int = value.html.length * 2
    }
    private val imageDimensionsCache = LruCache<String, Pair<Int, Int>>(512)

    /**
     * 清空已清洗章节 HTML 与图片尺寸的内存 LRU 缓存。
     */
    fun clearCache() {
        processedChapterCache.evictAll()
        imageDimensionsCache.evictAll()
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

    /**
     * 获取指定章节处理后的完整 HTML 字符串。
     * 若已在内存 LRU 缓存中则直接零 I/O 命中返回，未命中时执行清洗、变基与包装。
     */
    fun processChapterHtml(
        archive: EpubArchive,
        bookId: Long,
        targetPath: String,
        chapters: List<Chapter> = emptyList(),
        resolvedChapter: Chapter? = null
    ): String {
        return processAndHarvestChapter(archive, bookId, targetPath, chapters, resolvedChapter).first
    }

    /**
     * 处理章节 HTML，并伴随收获当前章节的精准字数统计与按阅读顺序排列的真实插图列表。
     */
    fun processAndHarvestChapter(
        archive: EpubArchive,
        bookId: Long,
        targetPath: String,
        chapters: List<Chapter> = emptyList(),
        resolvedChapter: Chapter? = null
    ): Pair<String, ChapterHarvest> {
        val normalizedTarget = archive.extractEntryPath(targetPath)
        val targetChapter = resolvedChapter ?: findMatchingChapter(targetPath, normalizedTarget, chapters)
        val chapterIndex = targetChapter?.index ?: 0
        val htmlCacheKey = "$bookId:$normalizedTarget:$chapterIndex"

        processedChapterCache.get(htmlCacheKey)?.let { return it.html to it.harvest }

        val splitPaths = targetChapter?.resourcePaths
            ?.map { archive.extractEntryPath(it) }
            ?.filter { archive.hasEntry(it) }
            ?: emptyList()

        val chapterTitle = targetChapter?.title.orEmpty()

        val doc: Document
        val wordCount: Long
        val chapterIllustrations: List<BookIllustration>

        if (splitPaths.size > 1) {
            doc = mergeSplitHtml(archive, splitPaths, chapterIndex, bookId)
            val (words, illusts) = rebaseAndHarvest(
                doc = doc,
                chapterFilePath = splitPaths.first(),
                archive = archive,
                bookId = bookId,
                chapterIndex = chapterIndex,
                chapterTitle = chapterTitle,
                rebaseUrls = false
            )
            wordCount = words
            chapterIllustrations = illusts
        } else {
            val rawHtml = archive.readText(normalizedTarget)
            doc = Jsoup.parse(transformHtml(rawHtml))
            doc.select("script").remove()
            val (words, illusts) = rebaseAndHarvest(
                doc = doc,
                chapterFilePath = normalizedTarget,
                archive = archive,
                bookId = bookId,
                chapterIndex = chapterIndex,
                chapterTitle = chapterTitle
            )
            wordCount = words
            chapterIllustrations = illusts
            for (styleEl in doc.select("head style")) {
                styleEl.attr("data-chapter-index", chapterIndex.toString())
            }
            for (linkEl in doc.select("head link[rel=stylesheet]")) {
                linkEl.attr("data-chapter-index", chapterIndex.toString())
            }
        }

        val harvest = ChapterHarvest(chapterIndex, wordCount, chapterIllustrations)
        val html = wrapInStageStructure(doc, chapterIndex)
        processedChapterCache.put(htmlCacheKey, CachedChapter(html, harvest))
        return html to harvest
    }

    /**
     * 将正文节点包装入规范的标准章节节点结构 (`<section class="mr-chapter">`)。
     * 直接输出标准语义化 section 外壳，坚决不嵌套任何多余的 `#mr-active-stage` 容器节点。
     */
    internal fun wrapInStageStructure(doc: Document, chapterIndex: Int): String {
        val body = doc.body() ?: return doc.outerHtml()

        // 若正文已具备标准 section.mr-chapter，补齐属性后返回，杜绝重复嵌套
        val existingSection = body.selectFirst("section.mr-chapter")
        if (existingSection != null) {
            existingSection.attr("id", "chapter-$chapterIndex")
            existingSection.attr("data-chapter-index", chapterIndex.toString())
            return doc.outerHtml()
        }

        val section = doc.createElement("section")
        val bodyClass = body.className().trim()
        val sectionClass = if (bodyClass.isNotEmpty()) "mr-chapter $bodyClass" else "mr-chapter"
        section.attr("class", sectionClass)
        section.attr("id", "chapter-$chapterIndex")
        section.attr("data-chapter-index", chapterIndex.toString())

        val childNodes = body.childNodes().toList()
        for (node in childNodes) {
            section.appendChild(node)
        }
        body.appendChild(section)

        return doc.outerHtml()
    }

    /**
     * 合并多分卷 HTML 切片。
     * 在各自原始路径下完成 URL 绝对化变基后，将后续切片的样式和正文节点无损追加到首个分卷中。
     */
    internal fun mergeSplitHtml(
        archive: EpubArchive,
        splitPaths: List<String>,
        chapterIndex: Int = 0,
        bookId: Long = 0L
    ): Document {
        val firstPath = splitPaths.first()
        val primaryDoc = Jsoup.parse(transformHtml(archive.readText(firstPath)))
        primaryDoc.select("script").remove()
        rebaseRelativeUrls(primaryDoc, firstPath, archive, bookId)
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
            partDoc.select("script").remove()
            rebaseRelativeUrls(partDoc, partPath, archive, bookId)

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
    internal fun mergeSplitHtml(archive: EpubArchive, splitPaths: List<String>): String {
        return mergeSplitHtml(archive, splitPaths, 0).outerHtml()
    }

    internal fun rebaseRelativeUrls(
        doc: Document,
        chapterFilePath: String,
        archive: EpubArchive? = null,
        bookId: Long = 0L
    ) {
        rebaseAndHarvest(doc, chapterFilePath, archive, bookId, 0, "", harvest = false)
    }

    /**
     * 单遍深度优先遍历（One-Pass DFS Traversal）：
     * 1. 相对 URL 绝对化变基与图片固有宽高注入；
     * 2. 遍历 TextNode 流式累计有效词素字数，消除全章 bodyText 临时字符串拼接分配；
     * 3. 伴随收集合格插画与说明文本，消除二次 CSS 选择器遍历。
     * 分卷逐片变基时传入 [harvest] = false 跳过统计与画廊收集；合并后再对整体做 harvest 收集。
     */
    internal fun rebaseAndHarvest(
        doc: Document,
        chapterFilePath: String,
        archive: EpubArchive? = null,
        bookId: Long = 0L,
        chapterIndex: Int = 0,
        chapterTitle: String = "",
        rebaseUrls: Boolean = true,
        harvest: Boolean = true
    ): Pair<Long, List<BookIllustration>> {
        val normChapterPath = ReaderPathMath.normalizePath(chapterFilePath)
        val baseDir = if (normChapterPath.contains('/')) {
            normChapterPath.substringBeforeLast('/') + "/"
        } else {
            ""
        }

        var totalWords = 0L
        val illustrations = mutableListOf<BookIllustration>()
        var blockIdx = 0
        var bodyDepth = -1

        doc.traverse(object : org.jsoup.select.NodeVisitor {
            override fun head(node: org.jsoup.nodes.Node, depth: Int) {
                if (node is org.jsoup.nodes.TextNode) {
                    if (harvest && bodyDepth >= 0) {
                        val text = node.getWholeText()
                        if (text.isNotBlank()) {
                            totalWords += WordCounter.countWords(text)
                        }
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
                        node.attr("style", rebaseCssUrls(inlineStyle, baseDir))
                    }
                }

                if (tag == "img") {
                    if (!node.hasAttr("decoding")) {
                        node.attr("decoding", "async")
                    }
                    val src = node.attr("src").trim()
                    val resolvedPath = when {
                        src.startsWith("/") -> src.removePrefix("/")
                        rebaseUrls && isRelativeResourceUrl(src) -> {
                            val resolved = ReaderPathMath.resolveRelative(baseDir, src)
                            node.attr("src", "/$resolved")
                            resolved
                        }
                        rebaseUrls -> null
                        else -> src
                    }
                    var w = node.attr("width").toIntOrNull() ?: 0
                    var h = node.attr("height").toIntOrNull() ?: 0

                    if (rebaseUrls) {
                        rebaseSrcset(node, baseDir)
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
                        if (harvest) {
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
                    return
                }

                if (!rebaseUrls) return

                when (tag) {
                    "source" -> {
                        rebaseAttr(node, "src", baseDir)
                        rebaseSrcset(node, baseDir)
                    }
                    "image" -> {
                        val href = node.attr("href").trim()
                        if (href.isNotEmpty() && isRelativeResourceUrl(href)) {
                            node.attr("href", "/${ReaderPathMath.resolveRelative(baseDir, href)}")
                        }
                        val xlinkHref = node.attr("xlink:href").trim()
                        if (xlinkHref.isNotEmpty()) {
                            if (isRelativeResourceUrl(xlinkHref)) {
                                val resolved = ReaderPathMath.resolveRelative(baseDir, xlinkHref)
                                node.attr("xlink:href", "/$resolved")
                                if (!node.hasAttr("href")) {
                                    node.attr("href", "/$resolved")
                                }
                            } else if (!node.hasAttr("href")) {
                                node.attr("href", xlinkHref)
                            }
                        }
                    }
                    "link" -> {
                        if (node.attr("rel").equals("stylesheet", ignoreCase = true) || node.hasAttr("href")) {
                            rebaseAttr(node, "href", baseDir)
                        }
                    }
                    "use" -> {
                        rebaseFragmentAttr(node, "href", baseDir)
                        rebaseFragmentAttr(node, "xlink:href", baseDir)
                        if (node.hasAttr("xlink:href") && !node.hasAttr("href")) {
                            node.attr("href", node.attr("xlink:href"))
                        }
                    }
                    "style" -> {
                        val css = node.data()
                        if (css.contains("url(", ignoreCase = true)) {
                            val rebased = rebaseCssUrls(css, baseDir)
                            node.empty().appendChild(DataNode(rebased))
                        }
                    }
                    "video" -> {
                        rebaseAttr(node, "src", baseDir)
                        rebaseAttr(node, "poster", baseDir)
                    }
                    "audio", "track" -> {
                        rebaseAttr(node, "src", baseDir)
                    }
                }
            }

            override fun tail(node: org.jsoup.nodes.Node, depth: Int) = Unit
        })

        return Pair(totalWords, illustrations)
    }

    private fun rebaseAttr(el: org.jsoup.nodes.Element, attr: String, baseDir: String) {
        val value = el.attr(attr).trim()
        if (value.isNotEmpty() && isRelativeResourceUrl(value)) {
            el.attr(attr, "/${ReaderPathMath.resolveRelative(baseDir, value)}")
        }
    }

    private fun rebaseFragmentAttr(el: org.jsoup.nodes.Element, attr: String, baseDir: String) {
        val value = el.attr(attr).trim()
        if (value.isNotEmpty() && isRelativeResourceUrl(value)) {
            val pathWithoutSuffix = value.substringBefore('#').substringBefore('?')
            val suffix = value.removePrefix(pathWithoutSuffix)
            val resolved = ReaderPathMath.resolveRelative(baseDir, pathWithoutSuffix)
            el.attr(attr, "/$resolved$suffix")
        }
    }

    private fun rebaseSrcset(el: org.jsoup.nodes.Element, baseDir: String) {
        val srcset = el.attr("srcset").trim()
        if (srcset.isNotEmpty()) {
            val parts = srcset.split(",").map { part ->
                val trimmed = part.trim()
                val spaceIdx = trimmed.indexOfFirst { it.isWhitespace() }
                val url = if (spaceIdx != -1) trimmed.substring(0, spaceIdx) else trimmed
                val descriptor = if (spaceIdx != -1) trimmed.substring(spaceIdx) else ""
                if (isRelativeResourceUrl(url)) {
                    val resolved = ReaderPathMath.resolveRelative(baseDir, url)
                    "/$resolved$descriptor"
                } else {
                    part
                }
            }
            el.attr("srcset", parts.joinToString(", "))
        }
    }

    private fun rebaseCssUrls(css: String, baseDir: String): String {
        return CSS_URL_REGEX.replace(css) { match ->
            val quote = match.groupValues[1]
            val rawUrl = match.groupValues[2].trim()
            if (isRelativeResourceUrl(rawUrl)) {
                val pathWithoutSuffix = rawUrl.substringBefore('#').substringBefore('?')
                val suffix = rawUrl.removePrefix(pathWithoutSuffix)
                val resolved = ReaderPathMath.resolveRelative(baseDir, pathWithoutSuffix)
                "url($quote/$resolved$suffix$quote)"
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

    /**
     * 解析指定图片资源的真实固有像素宽高。
     * 优先通过文件头快速解码，带内存 LRU 缓存加速。
     */
    private fun resolveImageDimensions(archive: EpubArchive, imagePath: String, bookId: Long = 0L): Pair<Int, Int>? {
        val normalized = ReaderPathMath.normalizePath(imagePath)
        val cacheKey = if (bookId != 0L) "$bookId:$normalized" else normalized
        imageDimensionsCache.get(cacheKey)?.let { return it }

        val dims = ImageHeaderParser.resolveArchiveImageDimensions(archive, normalized)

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

        val SVG_VIEWBOX_REGEX = Regex(
            """viewBox\s*=\s*["'][^"']*?\b0\s+0\s+(\d+(?:\.\d+)?)\s+(\d+(?:\.\d+)?)["']""",
            RegexOption.IGNORE_CASE
        )

        val SVG_WIDTH_REGEX = Regex(
            """\bwidth\s*=\s*["'](\d+(?:\.\d+)?)(?:px)?["']""",
            RegexOption.IGNORE_CASE
        )

        val SVG_HEIGHT_REGEX = Regex(
            """\bheight\s*=\s*["'](\d+(?:\.\d+)?)(?:px)?["']""",
            RegexOption.IGNORE_CASE
        )

        val SVG_IMAGE_WRAPPER_REGEX = Regex(
            """<svg\b[^>]*>\s*<image\b[^>]*?(?:xlink:href|href)=(["'][^"']+?["'])[^>]*?\/?>\s*(?:<\/image>\s*)?<\/svg>""",
            RegexOption.IGNORE_CASE
        )

        val SVG_IMAGE_XLINK_REGEX = Regex(
            """<image\b([^>]*?)(\bxlink:href=(["'][^"']+["']))([^>]*?)>"""
        )

        val IMG_TAG_REGEX = Regex(
            """<img\b([^>]*?)>""",
            RegexOption.IGNORE_CASE
        )

        val CSS_URL_REGEX = Regex(
            """url\(\s*(['"]?)(.*?)\1\s*\)""",
            RegexOption.IGNORE_CASE
        )

        val DECORATIVE_TOKEN_REGEX = Regex(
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

/**
 * 纯 Kotlin 轻量图片文件头尺寸提取器 (PNG / JPEG / GIF / WebP / SVG)。
 *
 * 职责与业务边界：
 * - 仅读取图片流前部 Header 或流式跳过 JPEG 元数据段即可算出几何尺寸，避免将全图像素解码载入堆内存；
 * - 耗时小于 0.1ms，脱机单元测试友好。
 */
private object ImageHeaderParser {
    private const val INITIAL_HEADER_BYTES = 4096
    private const val MAX_JPEG_SCAN_BYTES = 256 * 1024

    /**
     * 从归档流中提取指定图片路径的像素尺寸。
     */
    fun resolveArchiveImageDimensions(archive: EpubArchive, normalizedPath: String): Pair<Int, Int>? {
        val ext = normalizedPath.substringAfterLast('.', "").lowercase()
        return if (ext == "svg") {
            resolveSvgDimensions(archive, normalizedPath)
        } else {
            archive.useEntryStream(normalizedPath) { stream ->
                parseDimensions(stream)
            } ?: archive.useEntryStream(normalizedPath) { stream ->
                runCatching {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeStream(stream, null, opts)
                    if (opts.outWidth > 0 && opts.outHeight > 0) {
                        Pair(opts.outWidth, opts.outHeight)
                    } else null
                }.getOrNull()
            }
        }
    }

    private fun resolveSvgDimensions(archive: EpubArchive, imagePath: String): Pair<Int, Int>? {
        return archive.useEntryStream(imagePath) { stream ->
            val reader = stream.bufferedReader()
            val buffer = CharArray(2048)
            val readCount = reader.read(buffer)
            if (readCount > 0) {
                val header = String(buffer, 0, readCount)
                val viewBoxMatch = EpubChapterPipeline.SVG_VIEWBOX_REGEX.find(header)
                if (viewBoxMatch != null) {
                    val w = viewBoxMatch.groupValues[1].toFloatOrNull()?.toInt()
                    val h = viewBoxMatch.groupValues[2].toFloatOrNull()?.toInt()
                    if (w != null && h != null && w > 0 && h > 0) {
                        return@useEntryStream Pair(w, h)
                    }
                }
                val widthMatch = EpubChapterPipeline.SVG_WIDTH_REGEX.find(header)
                val heightMatch = EpubChapterPipeline.SVG_HEIGHT_REGEX.find(header)
                if (widthMatch != null && heightMatch != null) {
                    val w = widthMatch.groupValues[1].toFloatOrNull()?.toInt()
                    val h = heightMatch.groupValues[2].toFloatOrNull()?.toInt()
                    if (w != null && h != null && w > 0 && h > 0) {
                        return@useEntryStream Pair(w, h)
                    }
                }
            }
            null
        }
    }

    fun parseDimensions(stream: InputStream): Pair<Int, Int>? {
        val data = ByteArray(INITIAL_HEADER_BYTES)
        var totalRead = 0
        while (totalRead < data.size) {
            val r = stream.read(data, totalRead, data.size - totalRead)
            if (r == -1) break
            totalRead += r
        }
        if (totalRead < 10) return null

        // 1. PNG (魔数 89 50 4E 47 0D 0A 1A 0A, IHDR 在偏移 16 字节开始)
        if (totalRead >= 24 &&
            data[0] == 0x89.toByte() && data[1] == 0x50.toByte() &&
            data[2] == 0x4E.toByte() && data[3] == 0x47.toByte()
        ) {
            val w = readIntBigEndian(data, 16)
            val h = readIntBigEndian(data, 20)
            if (w > 0 && h > 0) return Pair(w, h)
        }

        // 2. GIF ("GIF87a" 或 "GIF89a", 尺寸在偏移 6 字节开始)
        if (totalRead >= 10 &&
            data[0] == 'G'.code.toByte() && data[1] == 'I'.code.toByte() && data[2] == 'F'.code.toByte()
        ) {
            val w = readShortLittleEndian(data, 6)
            val h = readShortLittleEndian(data, 8)
            if (w > 0 && h > 0) return Pair(w, h)
        }

        // 3. JPEG (SOI 0xFFD8, 支持穿透 >4KB 的 EXIF / ICC Profile 段流式寻找 SOF)
        if (totalRead >= 4 && data[0] == 0xFF.toByte() && data[1] == 0xD8.toByte()) {
            return parseJpegDimensions(data, totalRead, stream)
        }

        // 4. WebP ("RIFF" ... "WEBP")
        if (totalRead >= 30 &&
            data[0] == 'R'.code.toByte() && data[1] == 'I'.code.toByte() &&
            data[2] == 'F'.code.toByte() && data[3] == 'F'.code.toByte() &&
            data[8] == 'W'.code.toByte() && data[9] == 'E'.code.toByte() &&
            data[10] == 'B'.code.toByte() && data[11] == 'P'.code.toByte()
        ) {
            // VP8 (lossy)
            if (data[12] == 'V'.code.toByte() && data[13] == 'P'.code.toByte() &&
                data[14] == '8'.code.toByte() && data[15] == ' '.code.toByte() && totalRead >= 30
            ) {
                if ((data[23].toInt() and 0xFF) == 0x9D &&
                    (data[24].toInt() and 0xFF) == 0x01 &&
                    (data[25].toInt() and 0xFF) == 0x2A
                ) {
                    val w = readShortLittleEndian(data, 26) and 0x3FFF
                    val h = readShortLittleEndian(data, 28) and 0x3FFF
                    if (w > 0 && h > 0) return Pair(w, h)
                }
            }
            // VP8L (lossless)
            if (data[12] == 'V'.code.toByte() && data[13] == 'P'.code.toByte() &&
                data[14] == '8'.code.toByte() && data[15] == 'L'.code.toByte() && totalRead >= 25
            ) {
                if (data[20] == 0x2F.toByte()) {
                    val b1 = data[21].toInt() and 0xFF
                    val b2 = data[22].toInt() and 0xFF
                    val b3 = data[23].toInt() and 0xFF
                    val b4 = data[24].toInt() and 0xFF
                    val w = 1 + (((b2 and 0x3F) shl 8) or b1)
                    val h = 1 + (((b4 and 0x0F) shl 10) or (b3 shl 2) or (b2 ushr 6))
                    if (w > 0 && h > 0) return Pair(w, h)
                }
            }
            // VP8X (extended)
            if (data[12] == 'V'.code.toByte() && data[13] == 'P'.code.toByte() &&
                data[14] == '8'.code.toByte() && data[15] == 'X'.code.toByte() && totalRead >= 30
            ) {
                val w = 1 + (data[24].toInt() and 0xFF) + ((data[25].toInt() and 0xFF) shl 8) + ((data[26].toInt() and 0xFF) shl 16)
                val h = 1 + (data[27].toInt() and 0xFF) + ((data[28].toInt() and 0xFF) shl 8) + ((data[29].toInt() and 0xFF) shl 16)
                if (w > 0 && h > 0) return Pair(w, h)
            }
        }

        return null
    }

    private fun parseJpegDimensions(
        initialBuf: ByteArray,
        initialLen: Int,
        stream: InputStream
    ): Pair<Int, Int>? {
        var pos = 2
        var totalConsumed = initialLen

        fun readByte(): Int {
            if (pos < initialLen) {
                return initialBuf[pos++].toInt() and 0xFF
            }
            if (totalConsumed >= MAX_JPEG_SCAN_BYTES) return -1
            val b = stream.read()
            if (b != -1) totalConsumed++
            return b
        }

        fun skipBytes(count: Int): Boolean {
            var remaining = count
            val fromBuf = minOf(remaining, (initialLen - pos).coerceAtLeast(0))
            pos += fromBuf
            remaining -= fromBuf
            while (remaining > 0) {
                if (totalConsumed >= MAX_JPEG_SCAN_BYTES) return false
                val skipped = stream.skip(remaining.toLong()).toInt()
                if (skipped > 0) {
                    remaining -= skipped
                    totalConsumed += skipped
                } else {
                    if (stream.read() == -1) return false
                    remaining--
                    totalConsumed++
                }
            }
            return true
        }

        while (totalConsumed <= MAX_JPEG_SCAN_BYTES) {
            var b = readByte()
            while (b != -1 && b != 0xFF) {
                b = readByte()
            }
            if (b == -1) return null

            var marker = readByte()
            while (marker == 0xFF) {
                marker = readByte()
            }
            if (marker == -1 || marker == 0xDA || marker == 0xD9) return null
            if (marker == 0x00 || marker == 0x01 || marker in 0xD0..0xD7) continue

            val lenHi = readByte()
            val lenLo = readByte()
            if (lenHi == -1 || lenLo == -1) return null
            val segLen = (lenHi shl 8) or lenLo
            if (segLen < 2) return null

            val isSof = (marker in 0xC0..0xC3) || (marker in 0xC5..0xC7) ||
                (marker in 0xC9..0xCB) || (marker in 0xCD..0xCF)
            if (isSof) {
                if (segLen < 7) return null
                val precision = readByte()
                val hHi = readByte()
                val hLo = readByte()
                val wHi = readByte()
                val wLo = readByte()
                if (precision == -1 || hHi == -1 || hLo == -1 || wHi == -1 || wLo == -1) return null
                val h = (hHi shl 8) or hLo
                val w = (wHi shl 8) or wLo
                return if (w > 0 && h > 0) Pair(w, h) else null
            }

            if (!skipBytes(segLen - 2)) return null
        }
        return null
    }

    private fun readIntBigEndian(data: ByteArray, offset: Int): Int {
        return ((data[offset].toInt() and 0xFF) shl 24) or
            ((data[offset + 1].toInt() and 0xFF) shl 16) or
            ((data[offset + 2].toInt() and 0xFF) shl 8) or
            (data[offset + 3].toInt() and 0xFF)
    }

    private fun readShortBigEndian(data: ByteArray, offset: Int): Int {
        return ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
    }

    private fun readShortLittleEndian(data: ByteArray, offset: Int): Int {
        return (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)
    }
}
