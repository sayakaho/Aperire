package com.dollchestra.aperire.data.parser.epub

import com.dollchestra.aperire.domain.reader.ReaderPathMath
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

internal object EpubCoverSniffer {

    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val DECORATIVE_IMAGE_REGEX = Regex(
        """(gaiji|emoji|ornament|divider|icon|line|logo|badge|bullet|decoration|spacer)""",
        RegexOption.IGNORE_CASE
    )
    private val CSS_URL_REGEX = Regex("""url\(['"]?([^'")]+)['"]?\)""", RegexOption.IGNORE_CASE)

    private val RASTER_IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "avif")
    private val HTML_EXTENSIONS = setOf("xhtml", "html", "htm", "xml")

    fun findCoverPath(
        doc: Document,
        manifest: Map<String, EpubManifestItem>,
        archive: EpubArchive,
        opfDir: String = "",
        metas: List<Element>? = null
    ): String? {
        val effectiveOpfDir = if (opfDir.isNotEmpty()) {
            if (opfDir.endsWith('/')) opfDir else "$opfDir/"
        } else {
            deduceOpfDir(manifest)
        }

        // Tier 1: EPUB 3 properties="cover-image"
        manifest.values.firstOrNull { item ->
            item.properties.isNotEmpty() &&
                item.properties.split(WHITESPACE_REGEX).any { it.equals("cover-image", ignoreCase = true) }
        }?.let { resolveCoverManifestItem(it, archive, manifest)?.let { path -> return path } }

        // Tier 2: OPF 2.0 / Kindle / Calibre <meta name="cover" content="item-id">
        val metaList = metas ?: doc.select("*|metadata > *|meta, *|meta")
        val coverMetaId = metaList.firstOrNull { meta ->
            meta.attr("name").trim().equals("cover", ignoreCase = true) ||
                meta.attr("property").trim().equals("cover", ignoreCase = true)
        }?.let { meta -> meta.attr("content").trim().ifEmpty { meta.text().trim() } }

        if (!coverMetaId.isNullOrEmpty()) {
            val item = manifest[coverMetaId]
                ?: manifest.values.firstOrNull { it.id.equals(coverMetaId, ignoreCase = true) }
            item?.let { resolveCoverManifestItem(it, archive, manifest)?.let { path -> return path } }
        }

        // Tier 3: <guide><reference type="cover" href="...">
        val guideCoverRef = doc.select("*|guide > *|reference, *|reference").firstOrNull { ref ->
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
            val resolvedRef = ReaderPathMath.normalizePath(
                ReaderPathMath.resolveRelative(effectiveOpfDir, cleanHref.substringBefore('#').substringBefore('?'))
            )
            val manifestItem = manifest.values.firstOrNull { it.fullPath.equals(resolvedRef, ignoreCase = true) }
            val isImage = manifestItem?.let { isRasterImage(it.mediaType, it.fullPath) } ?: isRasterImageExtension(resolvedRef)
            if (isImage) {
                return archive.resolveEntryPath(resolvedRef) ?: resolvedRef
            }
            extractImageFromCoverHtml(archive, resolvedRef, manifest)?.let { return it }
        }

        // Tier 4: Manifest & spine heuristics
        return findCoverByHeuristics(doc, manifest, archive)
    }

    fun findCoverPath(archive: EpubArchive): String? {
        val opfPath = EpubMetadataParser.locateOpfPathOrNull(archive) ?: return null
        val opfDir = if (opfPath.contains('/')) opfPath.substringBeforeLast('/') + "/" else ""
        val opfContent = archive.readTextOrNull(opfPath) ?: return null
        val doc = Jsoup.parse(opfContent, "", Parser.xmlParser())
        val manifest = parseManifest(doc, opfDir)
        return findCoverPath(doc, manifest, archive, opfDir)
    }

    internal fun parseManifest(doc: Document, opfDir: String): Map<String, EpubManifestItem> {
        val manifest = LinkedHashMap<String, EpubManifestItem>()
        for (item in doc.select("*|manifest > *|item, *|item")) {
            val id = item.attr("id").trim()
            val href = item.attr("href").trim()
            if (id.isEmpty() || href.isEmpty()) continue
            val decodedHref = ReaderPathMath.safeDecodeUrl(href.replace('\\', '/').removePrefix("/"))
            val fullPath = ReaderPathMath.normalizePath(ReaderPathMath.resolveRelative(opfDir, decodedHref))
            manifest[id] = EpubManifestItem(
                id = id,
                href = href,
                fullPath = fullPath,
                mediaType = item.attr("media-type").trim(),
                properties = item.attr("properties").trim()
            )
        }
        return manifest
    }

    private fun resolveCoverManifestItem(
        item: EpubManifestItem,
        archive: EpubArchive,
        manifest: Map<String, EpubManifestItem>
    ): String? = when {
        isRasterImage(item.mediaType, item.fullPath) || isSvgImage(item.mediaType, item.fullPath) ->
            archive.resolveEntryPath(item.fullPath) ?: item.fullPath
        isHtmlResource(item.mediaType, item.href) ->
            extractImageFromCoverHtml(archive, item.fullPath, manifest)
        else -> null
    }

    private fun findCoverByHeuristics(
        doc: Document,
        manifest: Map<String, EpubManifestItem>,
        archive: EpubArchive
    ): String? {
        val imageItems = manifest.values.filter { isRasterImage(it.mediaType, it.fullPath) }
        val nonDecorative = imageItems.filter {
            !isDecorative(it.id) && !isDecorative(it.href) && !isDecorative(it.fullPath)
        }

        val namedCandidate = nonDecorative.firstOrNull {
            it.id.contains("cover", ignoreCase = true) || it.href.contains("cover", ignoreCase = true)
        } ?: nonDecorative.firstOrNull {
            it.id.contains("jacket", ignoreCase = true) || it.href.contains("jacket", ignoreCase = true) ||
                it.id.contains("titlepage", ignoreCase = true) || it.href.contains("titlepage", ignoreCase = true) ||
                it.id.contains("title-page", ignoreCase = true) || it.href.contains("title-page", ignoreCase = true) ||
                it.id.contains("表紙") || it.href.contains("表紙")
        } ?: nonDecorative.firstOrNull { item ->
            val fileName = item.href.substringAfterLast('/')
            fileName.contains("front", ignoreCase = true) ||
                fileName.contains("000") ||
                fileName.contains("001") ||
                fileName.startsWith("01.", ignoreCase = true) ||
                fileName.startsWith("p001", ignoreCase = true) ||
                fileName.startsWith("p-001", ignoreCase = true)
        }
        if (namedCandidate != null) {
            return archive.resolveEntryPath(namedCandidate.fullPath) ?: namedCandidate.fullPath
        }

        val firstSpineRef = doc.selectFirst("*|spine > *|itemref, *|itemref")?.attr("idref")?.trim()
        if (!firstSpineRef.isNullOrEmpty()) {
            val firstSpineItem = manifest[firstSpineRef]
                ?: manifest.values.firstOrNull { it.id.equals(firstSpineRef, ignoreCase = true) }
            if (firstSpineItem != null) {
                if (firstSpineItem in nonDecorative) {
                    return archive.resolveEntryPath(firstSpineItem.fullPath) ?: firstSpineItem.fullPath
                } else if (isHtmlResource(firstSpineItem.mediaType, firstSpineItem.href)) {
                    extractImageFromCoverHtml(archive, firstSpineItem.fullPath, manifest)?.let { return it }
                }
            }
        }

        val fallback = nonDecorative.firstOrNull()
            ?: imageItems.firstOrNull()
            ?: manifest.values.firstOrNull {
                isSvgImage(it.mediaType, it.fullPath) && !isDecorative(it.id) && !isDecorative(it.href)
            }
        return fallback?.let { archive.resolveEntryPath(it.fullPath) ?: it.fullPath }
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
        val candidateUrls = LinkedHashSet<String>()

        for (img in doc.select("*|img[src]")) {
            val src = img.attr("src").trim()
            if (src.isNotEmpty() && !isDecorative(src)) candidateUrls.add(src)
        }
        for (svgImg in doc.select("*|image")) {
            val href = svgImg.attrByLocalName("href").trim()
            if (href.isNotEmpty() && !isDecorative(href)) candidateUrls.add(href)
        }
        if (candidateUrls.isEmpty()) {
            for (el in doc.select("[style*='url('], [style*='url (']")) {
                CSS_URL_REGEX.find(el.attr("style"))?.groupValues?.get(1)?.trim()?.let { url ->
                    if (url.isNotEmpty() && !isDecorative(url)) candidateUrls.add(url)
                }
            }
        }

        for (rawUrl in candidateUrls) {
            val cleanUrl = ReaderPathMath.safeDecodeUrl(rawUrl.replace('\\', '/').removePrefix("/"))
            val resolvedPath = ReaderPathMath.normalizePath(
                ReaderPathMath.resolveRelative(htmlDir, cleanUrl.substringBefore('#').substringBefore('?'))
            )
            manifest.values.firstOrNull { it.fullPath.equals(resolvedPath, ignoreCase = true) }?.let {
                return archive.resolveEntryPath(it.fullPath) ?: it.fullPath
            }
            archive.resolveEntryPath(resolvedPath)?.let { return it }
            if (isRasterImageExtension(resolvedPath)) return resolvedPath
        }
        return null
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

    private fun isRasterImage(mediaType: String, path: String): Boolean =
        if (mediaType.startsWith("image/", ignoreCase = true)) {
            !mediaType.contains("svg", ignoreCase = true)
        } else {
            isRasterImageExtension(path)
        }

    private fun isRasterImageExtension(path: String): Boolean =
        path.substringAfterLast('.', "").lowercase() in RASTER_IMAGE_EXTENSIONS

    private fun isSvgImage(mediaType: String, path: String): Boolean =
        mediaType.contains("svg", ignoreCase = true) || path.endsWith(".svg", ignoreCase = true)

    private fun isHtmlResource(mediaType: String, path: String): Boolean =
        mediaType.contains("xhtml", ignoreCase = true) ||
            mediaType.contains("html", ignoreCase = true) ||
            mediaType.contains("xml", ignoreCase = true) ||
            path.substringAfterLast('.', "").lowercase() in HTML_EXTENSIONS

    private fun isDecorative(text: String): Boolean = DECORATIVE_IMAGE_REGEX.containsMatchIn(text)
}
