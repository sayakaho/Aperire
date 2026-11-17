package com.dollchestra.aperire.data.parser.epub

import com.dollchestra.aperire.domain.reader.ReaderPathMath
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.parser.Parser

/**
 * 企业级 EPUB 封面图片嗅探与探测引擎。
 * 覆盖 EPUB 2.0、EPUB 3.0、Calibre、Sigil、中日轻小说（EBPAJ / 角川）及野生非标排版。
 */
internal object EpubCoverSniffer {

    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val DECORATIVE_IMAGE_REGEX = Regex(
        """(gaiji|emoji|ornament|divider|icon|line|logo|badge|bullet|decoration|spacer)""",
        RegexOption.IGNORE_CASE
    )
    private val CSS_URL_REGEX = Regex("""url\(['"]?([^'"\)]+)['"]?\)""", RegexOption.IGNORE_CASE)

    private val RASTER_IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "avif")
    private val HTML_EXTENSIONS = setOf("xhtml", "html", "htm", "xml")

    /**
     * 执行 4 级封面图片探测瀑布流定位全书封面图片相对路径。
     */
    fun findCoverPath(
        doc: Document,
        manifest: Map<String, EpubManifestItem>,
        archive: EpubArchive,
        opfDir: String = ""
    ): String? {
        val effectiveOpfDir = if (opfDir.isNotEmpty()) {
            if (opfDir.endsWith('/')) opfDir else "$opfDir/"
        } else {
            deduceOpfDir(manifest)
        }

        // Tier 1: EPUB 3 标准 properties="cover-image"
        val epub3Item = manifest.values.firstOrNull { item ->
            item.properties.split(WHITESPACE_REGEX).any { it.equals("cover-image", ignoreCase = true) }
        }
        if (epub3Item != null) {
            if (isRasterImage(epub3Item.mediaType, epub3Item.fullPath)) {
                return archive.resolveEntryPath(epub3Item.fullPath) ?: epub3Item.fullPath
            } else if (isHtmlResource(epub3Item.mediaType, epub3Item.href)) {
                val extracted = extractImageFromCoverHtml(archive, epub3Item.fullPath, manifest)
                if (extracted != null) return extracted
            }
        }

        // Tier 2: OPF 2.0 / Kindle / Calibre <meta name="cover" content="item-id">
        val metas = doc.select("metadata > meta, meta")
        val coverMetaId = metas.firstOrNull { meta ->
            val name = meta.attr("name").trim()
            val prop = meta.attr("property").trim()
            name.equals("cover", ignoreCase = true) || prop.equals("cover", ignoreCase = true)
        }?.let { meta ->
            meta.attr("content").trim().ifEmpty { meta.text().trim() }
        }

        if (!coverMetaId.isNullOrEmpty()) {
            val item = manifest[coverMetaId]
                ?: manifest.values.firstOrNull { it.id.equals(coverMetaId, ignoreCase = true) }
            if (item != null) {
                if (isRasterImage(item.mediaType, item.fullPath)) {
                    return archive.resolveEntryPath(item.fullPath) ?: item.fullPath
                } else if (isHtmlResource(item.mediaType, item.href)) {
                    val extracted = extractImageFromCoverHtml(archive, item.fullPath, manifest)
                    if (extracted != null) return extracted
                }
            }
        }

        // Tier 3: <guide><reference type="cover" href="..."> 深度探测与封面 XHTML 解析
        val guideCoverRef = doc.select("guide > reference, reference").firstOrNull { ref ->
            val type = ref.attr("type").trim().lowercase()
            val title = ref.attr("title").trim()
            type == "cover" ||
                type == "other.reader-start-page" ||
                type == "other.ms-coverimage-standard" ||
                type.contains("cover") ||
                title.equals("cover", ignoreCase = true) ||
                title == "表紙" ||
                title == "封面"
        }?.attr("href")?.trim()

        if (!guideCoverRef.isNullOrEmpty()) {
            val cleanHref = ReaderPathMath.safeDecodeUrl(guideCoverRef.replace('\\', '/').removePrefix("/"))
            val hrefWithoutAnchor = cleanHref.substringBefore('#').substringBefore('?')
            val resolvedRef = ReaderPathMath.normalizePath(ReaderPathMath.resolveRelative(effectiveOpfDir, hrefWithoutAnchor))
            val manifestItem = manifest.values.firstOrNull { it.fullPath.equals(resolvedRef, ignoreCase = true) }

            val isImage = manifestItem?.let { isRasterImage(it.mediaType, it.fullPath) }
                ?: isRasterImageExtension(resolvedRef)

            if (isImage) {
                return archive.resolveEntryPath(resolvedRef) ?: resolvedRef
            } else {
                val extracted = extractImageFromCoverHtml(archive, resolvedRef, manifest)
                if (extracted != null) return extracted
            }
        }

        // Tier 4: 清单与脊线启发式探测
        return findCoverByHeuristics(doc, manifest, archive)
    }

    /**
     * 极速嗅探 EPUB 归档内部的封面图片相对路径，避免解析全书章节。
     */
    fun findCoverPath(archive: EpubArchive): String? {
        val opfPath = locateOpfPath(archive) ?: return null
        val opfDir = if (opfPath.contains('/')) opfPath.substringBeforeLast('/') + "/" else ""
        val opfContent = archive.readTextOrNull(opfPath) ?: return null
        val doc = Jsoup.parse(opfContent, "", Parser.xmlParser())
        val manifest = parseManifest(doc, opfDir)
        return findCoverPath(doc, manifest, archive, opfDir)
    }

    /**
     * 从 OPF 文档中提取 Manifest 清单字典。
     */
    internal fun parseManifest(doc: Document, opfDir: String): Map<String, EpubManifestItem> {
        val manifest = mutableMapOf<String, EpubManifestItem>()
        for (item in doc.select("manifest > item, item")) {
            val id = item.attr("id").trim()
            val href = item.attr("href").trim()
            val mediaType = item.attr("media-type").trim()
            val properties = item.attr("properties").trim()
            if (id.isNotEmpty() && href.isNotEmpty()) {
                val decodedHref = ReaderPathMath.safeDecodeUrl(href.replace('\\', '/').removePrefix("/"))
                val fullPath = ReaderPathMath.resolveRelative(opfDir, decodedHref)
                manifest[id] = EpubManifestItem(
                    id = id,
                    href = href,
                    fullPath = ReaderPathMath.normalizePath(fullPath),
                    mediaType = mediaType,
                    properties = properties
                )
            }
        }
        return manifest
    }

    private fun findCoverByHeuristics(
        doc: Document,
        manifest: Map<String, EpubManifestItem>,
        archive: EpubArchive
    ): String? {
        val imageItems = manifest.values.filter { item ->
            val isImg = isRasterImage(item.mediaType, item.fullPath)
            val isNotSvg = !item.mediaType.contains("svg", ignoreCase = true) && !item.href.endsWith(".svg", ignoreCase = true)
            isImg && isNotSvg
        }

        val nonDecorativeImages = imageItems.filter { item ->
            !isDecorative(item.id) && !isDecorative(item.href) && !isDecorative(item.fullPath)
        }

        // 4a. id 或 href 包含 cover 且非装饰图
        val coverMatch = nonDecorativeImages.firstOrNull { item ->
            item.id.contains("cover", ignoreCase = true) || item.href.contains("cover", ignoreCase = true)
        }
        if (coverMatch != null) {
            return archive.resolveEntryPath(coverMatch.fullPath) ?: coverMatch.fullPath
        }

        // 4b. id 或 href 包含 jacket / titlepage / 表纸
        val jacketMatch = nonDecorativeImages.firstOrNull { item ->
            item.id.contains("jacket", ignoreCase = true) || item.href.contains("jacket", ignoreCase = true) ||
                item.id.contains("titlepage", ignoreCase = true) || item.href.contains("titlepage", ignoreCase = true) ||
                item.id.contains("title-page", ignoreCase = true) || item.href.contains("title-page", ignoreCase = true) ||
                item.id.contains("表紙") || item.href.contains("表紙")
        }
        if (jacketMatch != null) {
            return archive.resolveEntryPath(jacketMatch.fullPath) ?: jacketMatch.fullPath
        }

        // 4c. 文件名以 000 / 001 / front / p001 起首
        val frontMatch = nonDecorativeImages.firstOrNull { item ->
            val fileName = item.href.substringAfterLast('/')
            fileName.contains("front", ignoreCase = true) ||
                fileName.contains("000") ||
                fileName.contains("001") ||
                fileName.startsWith("01.", ignoreCase = true) ||
                fileName.startsWith("p001", ignoreCase = true) ||
                fileName.startsWith("p-001", ignoreCase = true)
        }
        if (frontMatch != null) {
            return archive.resolveEntryPath(frontMatch.fullPath) ?: frontMatch.fullPath
        }

        // 4d. 脊线首项探测（固定版式/日轻口絵/封面独立页）
        val firstSpineRef = doc.selectFirst("spine > itemref, itemref")?.attr("idref")?.trim()
        if (!firstSpineRef.isNullOrEmpty()) {
            val firstSpineItem = manifest[firstSpineRef]
                ?: manifest.values.firstOrNull { it.id.equals(firstSpineRef, ignoreCase = true) }
            if (firstSpineItem != null) {
                if (firstSpineItem in nonDecorativeImages) {
                    return archive.resolveEntryPath(firstSpineItem.fullPath) ?: firstSpineItem.fullPath
                } else if (isHtmlResource(firstSpineItem.mediaType, firstSpineItem.href)) {
                    val extracted = extractImageFromCoverHtml(archive, firstSpineItem.fullPath, manifest)
                    if (extracted != null) return extracted
                }
            }
        }

        // 4e. 首个非装饰图
        val firstNonDecorative = nonDecorativeImages.firstOrNull()
        if (firstNonDecorative != null) {
            return archive.resolveEntryPath(firstNonDecorative.fullPath) ?: firstNonDecorative.fullPath
        }

        // 4f. 清单任意首张光栅图兜底
        return imageItems.firstOrNull()?.let { archive.resolveEntryPath(it.fullPath) ?: it.fullPath }
    }

    private fun extractImageFromCoverHtml(
        archive: EpubArchive,
        htmlPath: String,
        manifest: Map<String, EpubManifestItem>
    ): String? {
        val resolvedHtmlPath = archive.resolveEntryPath(htmlPath) ?: htmlPath
        val htmlContent = archive.readTextOrNull(resolvedHtmlPath) ?: return null
        if (htmlContent.isBlank()) return null

        val doc = runCatching { Jsoup.parse(htmlContent, "", Parser.xmlParser()) }
            .getOrNull()?.takeIf { it.children().isNotEmpty() }
            ?: Jsoup.parse(htmlContent, "", Parser.htmlParser())

        val htmlDir = if (htmlPath.contains('/')) htmlPath.substringBeforeLast('/') + "/" else ""
        val candidateUrls = mutableListOf<String>()

        // 1. 查找 <img> 标签
        for (img in doc.select("img[src]")) {
            val src = img.attr("src").trim()
            if (src.isNotEmpty() && !isDecorative(src)) {
                candidateUrls.add(src)
            }
        }

        // 2. 查找 SVG <image> 标签 (xlink:href 或 href)
        for (svgImg in doc.select("image")) {
            val href = svgImg.attr("xlink:href").ifEmpty { svgImg.attr("href") }.trim()
            if (href.isNotEmpty() && !isDecorative(href) && !candidateUrls.contains(href)) {
                candidateUrls.add(href)
            }
        }

        // 3. 查找所有带命名空间或标准 href 的图形标签
        for (el in doc.select("[*|href]")) {
            if (el.tagName().equals("image", ignoreCase = true)) {
                val href = el.attr("xlink:href").ifEmpty { el.attr("href") }.trim()
                if (href.isNotEmpty() && !isDecorative(href) && !candidateUrls.contains(href)) {
                    candidateUrls.add(href)
                }
            }
        }

        // 4. 行内 CSS background-image 兜底
        if (candidateUrls.isEmpty()) {
            for (el in doc.select("[style*='url('], [style*='url (']")) {
                val style = el.attr("style")
                CSS_URL_REGEX.find(style)?.groupValues?.get(1)?.trim()?.let { url ->
                    if (url.isNotEmpty() && !isDecorative(url)) {
                        candidateUrls.add(url)
                    }
                }
            }
        }

        for (rawUrl in candidateUrls) {
            val cleanUrl = ReaderPathMath.safeDecodeUrl(rawUrl.replace('\\', '/').removePrefix("/"))
            val cleanWithoutAnchor = cleanUrl.substringBefore('#').substringBefore('?')
            val resolvedPath = ReaderPathMath.normalizePath(ReaderPathMath.resolveRelative(htmlDir, cleanWithoutAnchor))

            val matchedManifestItem = manifest.values.firstOrNull { it.fullPath.equals(resolvedPath, ignoreCase = true) }
            if (matchedManifestItem != null) {
                return archive.resolveEntryPath(matchedManifestItem.fullPath) ?: matchedManifestItem.fullPath
            }

            val resolvedInArchive = archive.resolveEntryPath(resolvedPath)
            if (resolvedInArchive != null) {
                return resolvedInArchive
            }

            if (isRasterImageExtension(resolvedPath)) {
                return resolvedPath
            }
        }

        return null
    }

    private fun locateOpfPath(archive: EpubArchive): String? {
        val containerXml = archive.readTextOrNull("META-INF/container.xml")
            ?: archive.findFirstEntry { it.equals("META-INF/container.xml", ignoreCase = true) }?.let { archive.readTextOrNull(it) }

        if (containerXml != null) {
            val doc = Jsoup.parse(containerXml, "", Parser.xmlParser())
            val rootfiles = doc.select("rootfiles > rootfile[full-path], rootfile[full-path]")
            val primaryRootfile = rootfiles.firstOrNull {
                it.attr("media-type").equals("application/oebps-package+xml", ignoreCase = true)
            }?.attr("full-path") ?: rootfiles.firstOrNull()?.attr("full-path")

            if (!primaryRootfile.isNullOrBlank()) {
                val cleaned = ReaderPathMath.safeDecodeUrl(primaryRootfile.trim().replace('\\', '/').removePrefix("/"))
                val normalized = ReaderPathMath.normalizePath(cleaned)
                return archive.resolveEntryPath(normalized) ?: normalized
            }
        }

        return archive.findFirstEntry { it.endsWith(".opf", ignoreCase = true) }
    }

    private fun deduceOpfDir(manifest: Map<String, EpubManifestItem>): String {
        for (item in manifest.values) {
            val normFull = ReaderPathMath.normalizePath(item.fullPath)
            val normHref = ReaderPathMath.normalizePath(ReaderPathMath.safeDecodeUrl(item.href))
            if (normFull.endsWith(normHref) && normFull.length > normHref.length) {
                val prefix = normFull.substring(0, normFull.length - normHref.length)
                if (prefix.endsWith('/')) return prefix
            }
        }
        return ""
    }

    private fun isRasterImage(mediaType: String, path: String): Boolean {
        if (mediaType.startsWith("image/", ignoreCase = true)) {
            return !mediaType.contains("svg", ignoreCase = true)
        }
        return isRasterImageExtension(path)
    }

    private fun isRasterImageExtension(path: String): Boolean {
        val ext = path.substringAfterLast('.', "").lowercase()
        return ext in RASTER_IMAGE_EXTENSIONS
    }

    private fun isHtmlResource(mediaType: String, path: String): Boolean {
        if (mediaType.contains("xhtml", ignoreCase = true) ||
            mediaType.contains("html", ignoreCase = true) ||
            mediaType.contains("xml", ignoreCase = true)
        ) {
            return true
        }
        val ext = path.substringAfterLast('.', "").lowercase()
        return ext in HTML_EXTENSIONS
    }

    private fun isDecorative(text: String): Boolean = DECORATIVE_IMAGE_REGEX.containsMatchIn(text)
}
