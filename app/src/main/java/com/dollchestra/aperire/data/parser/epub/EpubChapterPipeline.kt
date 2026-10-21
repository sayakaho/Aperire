package com.dollchestra.aperire.data.parser.epub

import android.graphics.BitmapFactory
import androidx.collection.LruCache
import com.dollchestra.aperire.domain.model.Chapter
import org.jsoup.Jsoup
import org.jsoup.nodes.DataNode
import org.jsoup.nodes.Document
import java.io.InputStream

/**
 * EPUB 章节内容富文本清洗、多分卷切片合并与舞台结构管道。
 *
 * 职责与业务边界：
 * - 负责从 [EpubArchive] 中提取指定章节的 XHTML/HTML 正文；
 * - 负责多分卷切片（如同一个章节拆分为多个 html 文件）的样式提取与正文 DOM 合并；
 * - 负责相对 URL 绝对化变基（以 "/" 绝对根路径重定向）、XML Prolog 剥离、SVG 单图容器升级为 HTML5 <img> 标签；
 * - 负责为未显式标注尺寸的图片提取真实固有像素尺寸并注入宽高属性，杜绝排版渲染累计布局偏移（CLS）；
 * - 负责将章节正文前置包装至标准舞台节点结构 (`#mr-active-stage > .mr-chapter`) 中，避免下游客户端执行二次 DOM 重排；
 * - 不负责拦截 WebView 网络资源请求（由 EpubAssetProvider 负责）。
 *
 * 生命周期与托管约束：
 * - 通常由单例提供者或仓储层持有，内部维护最大 [maxCacheEntries] 的已清洗 HTML 字符串 LRU 缓存。
 *
 * 并发与线程安全模型：
 * - 内部 LRU 缓存具备线程安全互斥保护，Jsoup DOM 变换为方法内局部实例操作，属于线程安全实现。
 */
class EpubChapterPipeline(
    maxCacheEntries: Int = 512
) {
    private val processedChapterHtmlCache = LruCache<String, String>(maxCacheEntries)
    private val imageDimensionsCache = LruCache<String, Pair<Int, Int>>(512)

    /**
     * 清空已清洗章节 HTML 与图片尺寸的内存 LRU 缓存。
     */
    fun clearCache() {
        processedChapterHtmlCache.evictAll()
        imageDimensionsCache.evictAll()
    }

    /**
     * 判断指定章节是否已完成清洗与 Stage 包装并缓存在内存中。
     *
     * @param bookId 图书主键 ID
     * @param normalizedTarget 归档内的章节文件规范路径
     * @param chapterIndex 章节序号
     * @return 若内存缓存命中返回 true，否则返回 false
     */
    fun isCached(bookId: Long, normalizedTarget: String, chapterIndex: Int): Boolean {
        val htmlCacheKey = "$bookId:$normalizedTarget:$chapterIndex"
        return processedChapterHtmlCache.get(htmlCacheKey) != null
    }

    private fun extractEntryPath(archive: EpubArchive, rawPath: String): String {
        return archive.extractEntryPath(rawPath)
    }

    /**
     * 获取指定章节处理后的完整 HTML 字符串。
     * 若已在内存 LRU 缓存中则直接返回，否则执行合并、清洗并写入缓存。
     *
     * @param archive 已就绪的 [EpubArchive] 归档容器
     * @param bookId 图书主键 ID
     * @param targetPath 目标章节的原始相对路径或复合分卷路径
     * @param chapters 全书章节元数据列表，用于解析分卷关联
     * @return 预渲染清洗完毕并包装好舞台外壳的 HTML 字符串
     */
    fun processChapterHtml(
        archive: EpubArchive,
        bookId: Long,
        targetPath: String,
        chapters: List<Chapter> = emptyList()
    ): String {
        val normalizedTarget = extractEntryPath(archive, targetPath)

        val targetChapter = if (targetPath.contains('#')) {
            chapters.find { ch ->
                val primary = ch.primaryResourcePath ?: ch.resourcePath
                primary != null && EpubArchive.normalizePath(primary).equals(EpubArchive.normalizePath(targetPath), ignoreCase = true)
            } ?: chapters.find { ch ->
                val primary = ch.primaryResourcePath?.let { extractEntryPath(archive, it) }
                primary.equals(normalizedTarget, ignoreCase = true) ||
                    ch.resourcePaths.any { path ->
                        extractEntryPath(archive, path).equals(normalizedTarget, ignoreCase = true)
                    }
            }
        } else {
            chapters.find { ch ->
                val primary = ch.primaryResourcePath?.let { extractEntryPath(archive, it) }
                primary.equals(normalizedTarget, ignoreCase = true) ||
                    ch.resourcePaths.any { path ->
                        extractEntryPath(archive, path).equals(normalizedTarget, ignoreCase = true)
                    }
            }
        }

        val chapterIndex = targetChapter?.index ?: 0
        val htmlCacheKey = "$bookId:$normalizedTarget:$chapterIndex"

        processedChapterHtmlCache.get(htmlCacheKey)?.let { return it }

        val splitPaths = targetChapter?.resourcePaths
            ?.map { extractEntryPath(archive, it) }
            ?.filter { archive.hasEntry(it) }
            ?: emptyList()

        val doc: Document = if (splitPaths.size > 1) {
            mergeSplitHtml(archive, splitPaths, chapterIndex, bookId)
        } else {
            val rawHtml = archive.readText(normalizedTarget)
            val d = Jsoup.parse(transformHtml(rawHtml))
            rebaseRelativeUrls(d, normalizedTarget, archive, bookId)
            for (styleEl in d.select("head style")) {
                styleEl.attr("data-chapter-index", chapterIndex.toString())
            }
            for (linkEl in d.select("head link[rel=stylesheet]")) {
                linkEl.attr("data-chapter-index", chapterIndex.toString())
            }
            d
        }

        val stagedHtml = wrapInStageStructure(doc, chapterIndex)
        processedChapterHtmlCache.put(htmlCacheKey, stagedHtml)
        return stagedHtml
    }

    /**
     * 将正文节点包装入预渲染舞台结构中 (`#mr-active-stage > .mr-chapter`)。
     *
     * @param doc Jsoup HTML 文档对象
     * @param chapterIndex 章节序号
     * @return 包装后的完整 HTML 字符串
     */
    fun wrapInStageStructure(doc: Document, chapterIndex: Int): String {
        val body = doc.body() ?: return doc.outerHtml()
        if (body.selectFirst("#mr-active-stage") != null) {
            return doc.outerHtml()
        }
        val activeStage = doc.createElement("div")
        activeStage.attr("id", "mr-active-stage")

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
        activeStage.appendChild(section)
        body.appendChild(activeStage)

        return doc.outerHtml()
    }

    /**
     * 将 HTML 字符串包装进舞台结构。
     *
     * @param html 原始 HTML 文本
     * @param chapterIndex 章节序号
     * @return 包装后的完整 HTML 字符串
     */
    fun wrapInStageStructure(html: String, chapterIndex: Int): String {
        return wrapInStageStructure(Jsoup.parse(html), chapterIndex)
    }

    /**
     * 合并多分卷 HTML 切片。
     * 在各自原始路径下完成 URL 绝对化变基后，将后续切片的样式和正文节点无损追加到首个分卷中。
     *
     * @param archive 已就绪的 [EpubArchive]
     * @param splitPaths 构成该章节的多个分卷文件路径列表
     * @param chapterIndex 章节序号
     * @param bookId 图书主键 ID
     * @return 合并完成的 Jsoup [Document]
     */
    fun mergeSplitHtml(
        archive: EpubArchive,
        splitPaths: List<String>,
        chapterIndex: Int = 0,
        bookId: Long = 0L
    ): Document {
        val firstPath = splitPaths.first()
        val primaryDoc = Jsoup.parse(transformHtml(archive.readText(firstPath)))
        rebaseRelativeUrls(primaryDoc, firstPath, archive, bookId)
        for (styleEl in primaryDoc.select("head style")) {
            styleEl.attr("data-chapter-index", chapterIndex.toString())
        }
        for (linkEl in primaryDoc.select("head link[rel=stylesheet]")) {
            linkEl.attr("data-chapter-index", chapterIndex.toString())
        }

        for (i in 1 until splitPaths.size) {
            val partPath = splitPaths[i]
            val partDoc = Jsoup.parse(transformHtml(archive.readText(partPath)))
            rebaseRelativeUrls(partDoc, partPath, archive, bookId)

            for (styleEl in partDoc.select("head style")) {
                styleEl.attr("data-chapter-index", chapterIndex.toString())
                primaryDoc.head()?.appendChild(styleEl)
            }
            for (linkEl in partDoc.select("head link[rel=stylesheet]")) {
                linkEl.attr("data-chapter-index", chapterIndex.toString())
                val href = linkEl.attr("href")
                if (href.isNotEmpty() && primaryDoc.select("head link").none { it.attr("href") == href }) {
                    primaryDoc.head()?.appendChild(linkEl)
                }
            }
            val prefix = "part${i}_"
            for (el in partDoc.select("[id]")) {
                el.attr("id", prefix + el.attr("id"))
            }
            for (el in partDoc.select("[href^=#]")) {
                el.attr("href", "#" + prefix + el.attr("href").substring(1))
            }
            for (el in partDoc.select("[xlink:href^=#]")) {
                el.attr("xlink:href", "#" + prefix + el.attr("xlink:href").substring(1))
            }
            for (attr in listOf("fill", "stroke", "clip-path", "filter", "marker-start", "marker-mid", "marker-end")) {
                for (el in partDoc.select("[$attr^=url(#]")) {
                    val value = el.attr(attr)
                    el.attr(attr, value.replace("url(#", "url(#$prefix"))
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
     *
     * @param archive 已就绪的 [EpubArchive]
     * @param splitPaths 构成该章节的分卷路径列表
     * @return 合并后的完整 HTML 字符串
     */
    fun mergeSplitHtml(archive: EpubArchive, splitPaths: List<String>): String {
        return mergeSplitHtml(archive, splitPaths, 0).outerHtml()
    }

    /**
     * 将 HTML 文档中所有的相对资源路径变基为以 "/" 开头的绝对规范路径，并为图片注入真实固有尺寸。
     *
     * @param doc 待处理的 Jsoup [Document]
     * @param chapterFilePath 章节文件在归档内的规范相对路径
     * @param archive 可选的归档引用，提供时将读取图片头信息计算真实宽高
     * @param bookId 图书主键 ID
     */
    fun rebaseRelativeUrls(
        doc: Document,
        chapterFilePath: String,
        archive: EpubArchive? = null,
        bookId: Long = 0L
    ) {
        val normChapterPath = EpubArchive.normalizePath(chapterFilePath)
        val baseDir = if (normChapterPath.contains('/')) {
            normChapterPath.substringBeforeLast('/') + "/"
        } else {
            ""
        }

        // 1. img[src]
        for (img in doc.select("img[src]")) {
            val src = img.attr("src").trim()
            val resolvedPath = if (isRelativeResourceUrl(src)) {
                val resolved = EpubArchive.resolveRelative(baseDir, src)
                img.attr("src", "/$resolved")
                resolved
            } else if (src.startsWith("/")) {
                src.removePrefix("/")
            } else {
                null
            }

            if (archive != null && resolvedPath != null) {
                val hasWidth = img.attr("width").toIntOrNull()?.let { it > 0 } ?: false
                val hasHeight = img.attr("height").toIntOrNull()?.let { it > 0 } ?: false
                if (!hasWidth || !hasHeight) {
                    val dims = resolveImageDimensions(archive, resolvedPath, bookId)
                    if (dims != null && dims.first > 0 && dims.second > 0) {
                        img.attr("width", dims.first.toString())
                        img.attr("height", dims.second.toString())
                    }
                }
            }
        }

        // srcset
        for (el in doc.select("img[srcset], source[srcset]")) {
            val srcset = el.attr("srcset").trim()
            if (srcset.isNotEmpty()) {
                val parts = srcset.split(",").map { part ->
                    val trimmed = part.trim()
                    val spaceIdx = trimmed.indexOfFirst { it.isWhitespace() }
                    val url = if (spaceIdx != -1) trimmed.substring(0, spaceIdx) else trimmed
                    val descriptor = if (spaceIdx != -1) trimmed.substring(spaceIdx) else ""
                    if (isRelativeResourceUrl(url)) {
                        val resolved = EpubArchive.resolveRelative(baseDir, url)
                        "/$resolved$descriptor"
                    } else {
                        part
                    }
                }
                el.attr("srcset", parts.joinToString(", "))
            }
        }

        // 2. SVG image[href] 与 image[xlink:href]
        for (img in doc.select("image")) {
            val href = img.attr("href").trim()
            if (href.isNotEmpty() && isRelativeResourceUrl(href)) {
                val resolved = EpubArchive.resolveRelative(baseDir, href)
                img.attr("href", "/$resolved")
            }
            val xlinkHref = img.attr("xlink:href").trim()
            if (xlinkHref.isNotEmpty() && isRelativeResourceUrl(xlinkHref)) {
                val resolved = EpubArchive.resolveRelative(baseDir, xlinkHref)
                img.attr("xlink:href", "/$resolved")
                if (!img.hasAttr("href")) {
                    img.attr("href", "/$resolved")
                }
            }
        }

        // 3. link[rel=stylesheet][href]
        for (link in doc.select("link[href]")) {
            val href = link.attr("href").trim()
            if (href.isNotEmpty() && isRelativeResourceUrl(href)) {
                val resolved = EpubArchive.resolveRelative(baseDir, href)
                link.attr("href", "/$resolved")
            }
        }

        // 4. SVG use[href] 与 use[xlink:href]
        for (use in doc.select("use")) {
            val href = use.attr("href").trim()
            if (href.isNotEmpty() && isRelativeResourceUrl(href)) {
                val pathWithoutSuffix = href.substringBefore('#').substringBefore('?')
                val suffix = href.removePrefix(pathWithoutSuffix)
                val resolved = EpubArchive.resolveRelative(baseDir, pathWithoutSuffix)
                use.attr("href", "/$resolved$suffix")
            }
            val xlinkHref = use.attr("xlink:href").trim()
            if (xlinkHref.isNotEmpty() && isRelativeResourceUrl(xlinkHref)) {
                val pathWithoutSuffix = xlinkHref.substringBefore('#').substringBefore('?')
                val suffix = xlinkHref.removePrefix(pathWithoutSuffix)
                val resolved = EpubArchive.resolveRelative(baseDir, pathWithoutSuffix)
                use.attr("xlink:href", "/$resolved$suffix")
                if (!use.hasAttr("href")) {
                    use.attr("href", "/$resolved$suffix")
                }
            }
        }

        // 5. style 标签内联 CSS 中的 url(...) 相对路径
        for (style in doc.select("style")) {
            val css = style.data()
            if (css.contains("url(", ignoreCase = true)) {
                val rebased = rebaseCssUrls(css, baseDir)
                style.empty().appendChild(DataNode(rebased))
            }
        }

        // 6. 标签内联 style 属性中的 url(...) 相对路径
        for (el in doc.select("[style]")) {
            val inlineStyle = el.attr("style")
            if (inlineStyle.contains("url(", ignoreCase = true)) {
                val rebased = rebaseCssUrls(inlineStyle, baseDir)
                el.attr("style", rebased)
            }
        }

        // 7. video, audio, source, track 媒体标签
        for (media in doc.select("video[src], audio[src], source[src], track[src]")) {
            val src = media.attr("src").trim()
            if (isRelativeResourceUrl(src)) {
                val resolved = EpubArchive.resolveRelative(baseDir, src)
                media.attr("src", "/$resolved")
            }
        }
        for (video in doc.select("video[poster]")) {
            val poster = video.attr("poster").trim()
            if (isRelativeResourceUrl(poster)) {
                val resolved = EpubArchive.resolveRelative(baseDir, poster)
                video.attr("poster", "/$resolved")
            }
        }
    }

    private fun rebaseCssUrls(css: String, baseDir: String): String {
        return CSS_URL_REGEX.replace(css) { match ->
            val quote = match.groupValues[1]
            val rawUrl = match.groupValues[2].trim()
            if (isRelativeResourceUrl(rawUrl)) {
                val pathWithoutSuffix = rawUrl.substringBefore('#').substringBefore('?')
                val suffix = rawUrl.removePrefix(pathWithoutSuffix)
                val resolved = EpubArchive.resolveRelative(baseDir, pathWithoutSuffix)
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
     *
     * @param html 待清洗的原始 HTML 文本
     * @return 清洗优化后的 HTML 文本
     */
    fun transformHtml(html: String): String {
        var result = html

        // 移除 XML Prolog 声明（如 <?xml version="1.0"...?>），避免触发严格 XML 解析器错误
        result = result.removePrefix("\uFEFF")
        if (result.trimStart().startsWith("<?xml", ignoreCase = true)) {
            val xmlEnd = result.indexOf("?>")
            if (xmlEnd != -1) {
                result = result.substring(xmlEnd + 2)
            }
        }

        // 将仅包裹光栅图片的 SVG 容器无损提升为现代 HTML5 <img> 标签（彻底根治 SVG 2 / 视口变形与加载断裂）
        result = result.replace(SVG_IMAGE_WRAPPER_REGEX) { match ->
            val hrefVal = match.groupValues[1]
            """<img src=$hrefVal class="viewport-img" decoding="async" loading="eager" alt="" />"""
        }

        // 兼容普通 SVG 内的 <image> 标签：补齐标准 href 属性
        result = result.replace(SVG_IMAGE_XLINK_REGEX) { match ->
            val before = match.groupValues[1]
            val fullXlink = match.groupValues[2]
            val hrefVal = match.groupValues[3]
            val after = match.groupValues[4]
            if (!before.contains("href=") && !after.contains("href=")) {
                "<image $before href=$hrefVal $fullXlink $after>"
            } else {
                match.value
            }
        }

        // 确保所有现存 <img> 标签均启用异步位图解码，杜绝 Blink 内核占用主线程进行重度 CPU 软解压
        result = result.replace(IMG_TAG_REGEX) { match ->
            val attrs = match.groupValues[1]
            if (!attrs.contains("decoding=", ignoreCase = true)) {
                val cleanAttrs = attrs.trimEnd('/', ' ')
                "<img $cleanAttrs decoding=\"async\">"
            } else {
                match.value
            }
        }

        return result
    }

    /**
     * 解析指定图片资源的真实固有像素宽高。
     * 优先通过文件头快速解码，带内存 LRU 缓存加速。
     *
     * @param archive 已就绪的 [EpubArchive]
     * @param imagePath 归档内图片相对路径
     * @param bookId 图书主键 ID，用于多书缓存分区
     * @return Pair(宽, 高) 像素尺寸，解析失败返回 null
     */
    fun resolveImageDimensions(archive: EpubArchive, imagePath: String, bookId: Long = 0L): Pair<Int, Int>? {
        val normalized = EpubArchive.normalizePath(imagePath)
        val cacheKey = if (bookId != 0L) "$bookId:$normalized" else normalized
        imageDimensionsCache.get(cacheKey)?.let { return it }

        val dims = ImageHeaderParser.resolveArchiveImageDimensions(archive, normalized)

        if (dims != null && dims.first > 0 && dims.second > 0) {
            imageDimensionsCache.put(cacheKey, dims)
        }
        return dims
    }

    companion object {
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
    }
}

/**
 * 纯 Kotlin 轻量图片文件头尺寸提取器 (PNG / JPEG / GIF / WebP / SVG)。
 *
 * 职责与业务边界：
 * - 仅读取图片流前部数千字节 Header 即可算出几何尺寸，避免将全图像素解码载入堆内存；
 * - 耗时小于 0.1ms，脱机单元测试友好。
 */
internal object ImageHeaderParser {
    /**
     * 从归档流中提取指定图片路径的像素尺寸。
     *
     * @param archive 已就绪的 [EpubArchive]
     * @param normalizedPath 归档内规范图片相对路径
     * @return Pair(宽, 高)，解析失败返回 null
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
        val data = ByteArray(4096)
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

        // 3. JPEG (SOI 0xFFD8, 遍历标记查找 SOF 段)
        if (totalRead >= 4 && data[0] == 0xFF.toByte() && data[1] == 0xD8.toByte()) {
            var offset = 2
            while (offset + 4 <= totalRead) {
                if (data[offset] != 0xFF.toByte()) {
                    offset++
                    continue
                }
                val marker = data[offset + 1].toInt() and 0xFF
                offset += 2
                if (marker == 0xFF || marker == 0x00) continue
                if (marker == 0xDA || marker == 0xD9) break // SOS 或 EOI

                if (offset + 2 > totalRead) break
                val length = readShortBigEndian(data, offset)
                if (length < 2) break

                val isSof = (marker in 0xC0..0xC3) || (marker in 0xC5..0xC7) ||
                    (marker in 0xC9..0xCB) || (marker in 0xCD..0xCF)
                if (isSof && offset + 7 <= totalRead) {
                    val h = readShortBigEndian(data, offset + 3)
                    val w = readShortBigEndian(data, offset + 5)
                    if (w > 0 && h > 0) return Pair(w, h)
                }
                offset += length
            }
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
