package com.dollchestra.aperire.data.parser.epub

import com.dollchestra.aperire.domain.reader.math.ReaderPathMath
import org.jsoup.Jsoup
import org.jsoup.parser.Parser

/**
 * EPUB OPF 清单条目描述模型。
 */
internal data class EpubManifestItem(
    val id: String,
    val href: String,
    val fullPath: String,
    val mediaType: String,
    val properties: String
)

/**
 * EPUB OPF 包文件解析出的核心元数据与清单集合模型。
 */
internal data class EpubPackageInfo(
    val title: String,
    val author: String?,
    val description: String?,
    val series: String?,
    val seriesPosition: Float?,
    val bookUuid: String,
    val coverPath: String?,
    val opfDir: String,
    val manifest: Map<String, EpubManifestItem>,
    val spine: List<String>,
    val originalTitle: String? = null,
    val subtitle: String? = null,
    val illustrator: String? = null,
    val translator: String? = null,
    val publisher: String? = null,
    val publishDate: String? = null,
    val extent: String? = null,
    val publicationType: String? = null,
    val sourceUrl: String? = null,
    val isbn: String? = null,
    val language: String? = null,
    val subjects: String? = null,
    val rights: String? = null
)

/**
 * EPUB OPF 包文件元数据提取解析器。
 *
 * 职责与业务边界：
 * - 负责定位 `META-INF/container.xml` 并解析指向的 `.opf` 包文件；
 * - 负责提取 Dublin Core 基础元数据、EPUB 3 / Calibre 兼容的系列丛书与卷号、Manifest 资产清单与 Spine 阅读顺序；
 * - 负责生成全局确定性 `bookUuid` 标识符；
 * - 不负责具体章节正文读取与目录树解析（分别由 EpubChapterPipeline 与 EpubTocParser 负责）。
 *
 * 生命周期与托管约束：
 * - 全局静态无状态单例对象（`object`）。
 *
 * 并发与线程安全模型：
 * - 无可变共享状态，所有解析操作仅依赖传入的 [EpubArchive] 参数，具备线程安全性。
 */
internal object EpubMetadataParser {

    private val UUID_REGEX = Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")
    private val IDENTIFIER_PREFIXES = listOf("urn:uuid:", "urn:isbn:", "uuid:", "isbn:")
    private val SANITIZE_IDENTIFIER_REGEX = Regex("""[^a-zA-Z0-9_\-\.]""")
    private val DECORATIVE_IMAGE_REGEX = Regex("""(gaiji|emoji|ornament|divider|icon|line|logo|badge|bullet)""", RegexOption.IGNORE_CASE)

    /**
     * 定位 EPUB 归档内部的 OPF 包文件规范相对路径。
     */
    private fun locateOpfPath(archive: EpubArchive): String {
        val containerXml = archive.readTextOrNull("META-INF/container.xml")
        if (containerXml != null) {
            val doc = Jsoup.parse(containerXml, "", Parser.xmlParser())
            val rootfile = doc.selectFirst("rootfile[full-path]")?.attr("full-path")?.trim()
            if (!rootfile.isNullOrEmpty()) {
                val resolved = archive.resolveEntryPath(rootfile) ?: rootfile
                return ReaderPathMath.normalizePath(resolved)
            }
        }
        return archive.findFirstEntry { it.endsWith(".opf", ignoreCase = true) }
            ?: error("Invalid EPUB: package document (.opf) not found")
    }

    /**
     * 解析 OPF 包文件的全部元数据、Manifest 资产表与 Spine 阅读序。
     */
    fun parsePackage(archive: EpubArchive, fallbackTitle: String): EpubPackageInfo {
        val opfPath = locateOpfPath(archive)
        val opfDir = if (opfPath.contains('/')) opfPath.substringBeforeLast('/') + "/" else ""
        val opfContent = archive.readText(opfPath)
        val doc = Jsoup.parse(opfContent, "", Parser.xmlParser())

        val metadataEl = doc.selectFirst("package > metadata, metadata")
        val titles = metadataEl?.select("dc|title, title").orEmpty()
        val metas = metadataEl?.select("meta").orEmpty()
        val creators = metadataEl?.select("dc|creator, creator").orEmpty()
        val contributors = metadataEl?.select("dc|contributor, contributor").orEmpty()
        val identifiers = metadataEl?.select("dc|identifier, identifier").orEmpty()

        val refiningMetas = mutableMapOf<String, MutableMap<String, String>>()
        for (meta in metas) {
            val refines = meta.attr("refines").trim().removePrefix("#")
            val prop = meta.attr("property").trim().lowercase()
            if (refines.isNotEmpty() && prop.isNotEmpty()) {
                refiningMetas.getOrPut(refines) { mutableMapOf() }[prop] = meta.text().trim()
            }
        }

        // 1. 提取书名 (优先 main 标题)
        val titleMain = titles.firstOrNull { it.attr("id") == "title-main" }?.text()?.trim()
        val title = titleMain?.ifEmpty { null }
            ?: titles.firstOrNull()?.text()?.trim()?.ifEmpty { null }
            ?: fallbackTitle

        // 2. 提取作者与关联贡献者 (著者、插画、译者)
        val author = extractAuthor(creators, refiningMetas)
        val (illustrator, translator) = extractContributors(creators, contributors, metas, refiningMetas)

        // 3. 提取原版标题与分卷副标题
        val originalTitle = extractRefinedTitle(titles, metas, "title-orig", "alternative")
        val subtitle = extractRefinedTitle(titles, metas, "title-sub", "subtitle")

        // 4. 提取简介 (忠实保留纯文本，无特定偏见截断)
        val rawDescription = metadataEl?.selectFirst("dc|description, description")?.html()?.trim()
        val description = rawDescription?.let { cleanHtmlToPlainText(it) }?.ifEmpty { null }

        // 5. 提取系列与卷号 (EPUB 3 与 Calibre 兼容)
        val (series, seriesPosition) = extractSeries(metas, refiningMetas)

        // 6. 出版信息与体量形态
        val publisher = metadataEl?.selectFirst("dc|publisher, publisher")?.text()?.trim()?.ifEmpty { null }
        val publishDate = metadataEl?.selectFirst("dc|date, date")?.text()?.trim()?.ifEmpty { null }
            ?: metas.firstOrNull { it.attr("property").equals("dcterms:issued", ignoreCase = true) }?.text()?.trim()?.ifEmpty { null }
        val extent = metadataEl?.selectFirst("dc|extent, extent")?.text()?.trim()?.ifEmpty { null }
        val publicationType = metadataEl?.selectFirst("dc|type, type")?.text()?.trim()?.ifEmpty { null }
        val sourceUrl = doc.selectFirst("link[rel=related][href]")?.attr("href")?.trim()?.ifEmpty { null }
        val isbn = extractIsbn(identifiers)
        val language = metadataEl?.selectFirst("dc|language, language")?.text()?.trim()?.ifEmpty { null }
        val subjects = metadataEl?.select("dc|subject, subject")
            ?.map { it.text().trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            ?.joinToString(", ")
            ?.ifEmpty { null }
        val rights = metadataEl?.selectFirst("dc|rights, rights")?.text()?.trim()?.ifEmpty { null }

        // 7. 提取 Manifest
        val manifest = parseManifest(doc, opfDir)

        // 8. 提取 Spine 阅读顺序
        val spine = mutableListOf<String>()
        for (itemref in doc.select("spine > itemref")) {
            val idref = itemref.attr("idref")
            val item = manifest[idref]
            if (item != null) {
                spine.add(item.fullPath)
            }
        }

        // 9. 提取图书全局唯一标识 bookUuid (优先 unique-identifier，其次 UUID/ISBN 瀑布流)
        val uniqueIdRef = doc.selectFirst("package")?.attr("unique-identifier")?.trim()
        val bookUuid = extractBookUuid(uniqueIdRef, identifiers)

        // 10. 定位封面图片路径
        val coverPath = findCoverImagePath(metas, manifest)

        return EpubPackageInfo(
            title = title,
            author = author,
            description = description,
            series = series,
            seriesPosition = seriesPosition,
            bookUuid = bookUuid,
            coverPath = coverPath,
            opfDir = opfDir,
            manifest = manifest,
            spine = spine,
            originalTitle = originalTitle,
            subtitle = subtitle,
            illustrator = illustrator,
            translator = translator,
            publisher = publisher,
            publishDate = publishDate,
            extent = extent,
            publicationType = publicationType,
            sourceUrl = sourceUrl,
            isbn = isbn,
            language = language,
            subjects = subjects,
            rights = rights
        )
    }

    /**
     * 从 OPF 文档中提取确定性全局图书 UUID。
     * 优先匹配 package 节点的 unique-identifier，其次通过 UUID 正则或 ISBN 瀑布流筛选，兜底生成随机 UUID。
     */
    fun extractBookUuid(doc: org.jsoup.nodes.Document): String {
        val uniqueIdRef = doc.selectFirst("package")?.attr("unique-identifier")?.trim()
        val identifierEls = doc.select("metadata > dc|identifier, metadata > identifier")
        return extractBookUuid(uniqueIdRef, identifierEls)
    }

    private fun extractBookUuid(
        uniqueIdRef: String?,
        identifierEls: List<org.jsoup.nodes.Element>
    ): String {
        var candidate: String? = null

        if (!uniqueIdRef.isNullOrEmpty()) {
            val primaryEl = identifierEls.firstOrNull { it.attr("id") == uniqueIdRef }
            candidate = primaryEl?.text()?.trim()?.ifEmpty { null }
        }

        if (candidate.isNullOrEmpty()) {
            val allIds = identifierEls.map { it.text().trim() }.filter { it.isNotEmpty() }
            candidate = allIds.firstOrNull { UUID_REGEX.containsMatchIn(it) }
                ?: allIds.firstOrNull { it.contains("isbn", ignoreCase = true) }
                ?: allIds.firstOrNull()
        }

        return (sanitizeIdentifier(candidate) ?: java.util.UUID.randomUUID().toString()).lowercase()
    }

    private fun sanitizeIdentifier(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        var clean = raw.trim()
        for (p in IDENTIFIER_PREFIXES) {
            if (clean.startsWith(p, ignoreCase = true)) {
                clean = clean.substring(p.length).trim()
            }
        }
        val sanitized = clean.replace(SANITIZE_IDENTIFIER_REGEX, "")
        return sanitized.ifEmpty { null }
    }

    private fun extractAuthor(
        creators: List<org.jsoup.nodes.Element>,
        refiningMetas: Map<String, Map<String, String>>
    ): String? {
        if (creators.isEmpty()) return null

        for (creator in creators) {
            val id = creator.attr("id")
            if (id.isNotBlank()) {
                val role = refiningMetas[id]?.get("role")
                if (role.equals("aut", ignoreCase = true)) {
                    val name = creator.text().trim()
                    if (name.isNotEmpty()) return name
                }
            }
        }
        return creators.firstOrNull { it.text().isNotBlank() }?.text()?.trim()
    }

    private fun extractContributors(
        creators: List<org.jsoup.nodes.Element>,
        contributors: List<org.jsoup.nodes.Element>,
        metas: List<org.jsoup.nodes.Element>,
        refiningMetas: Map<String, Map<String, String>>
    ): Pair<String?, String?> {
        var illustrator: String? = null
        var translator: String? = null

        val allContribs = ArrayList<org.jsoup.nodes.Element>(contributors.size + creators.size).apply {
            addAll(contributors)
            addAll(creators)
        }

        for (contrib in allContribs) {
            val id = contrib.attr("id")
            val text = contrib.text().trim()
            if (text.isEmpty()) continue

            var role = if (id.isNotBlank()) refiningMetas[id]?.get("role")?.lowercase() else null

            if (role == null) {
                val idLower = id.lowercase()
                role = when {
                    idLower.contains("ill") || idLower.contains("art") -> "ill"
                    idLower.contains("trl") || idLower.contains("trans") -> "trl"
                    else -> null
                }
            }

            when (role) {
                "ill", "art", "插画", "插图" -> if (illustrator == null) illustrator = text
                "trl", "trans", "翻译", "译者" -> if (translator == null) translator = text
            }
        }

        if (illustrator == null) {
            illustrator = metas.firstOrNull { it.attr("name").equals("calibre:illustrator", ignoreCase = true) }
                ?.attr("content")?.trim()?.ifEmpty { null }
        }

        return Pair(illustrator, translator)
    }

    private fun extractRefinedTitle(
        titles: List<org.jsoup.nodes.Element>,
        metas: List<org.jsoup.nodes.Element>,
        directId: String,
        titleType: String
    ): String? {
        val direct = titles.firstOrNull { it.attr("id") == directId }?.text()?.trim()
        if (!direct.isNullOrEmpty()) return direct

        val altMeta = metas.firstOrNull { meta ->
            meta.attr("property").equals("title-type", ignoreCase = true) &&
                meta.text().contains(titleType, ignoreCase = true)
        }
        if (altMeta != null) {
            val refines = altMeta.attr("refines").removePrefix("#").trim()
            if (refines.isNotEmpty()) {
                return titles.firstOrNull { it.attr("id") == refines }?.text()?.trim()?.ifEmpty { null }
            }
        }
        return null
    }

    private fun extractIsbn(identifiers: List<org.jsoup.nodes.Element>): String? {
        val direct = identifiers.firstOrNull { it.attr("id").equals("isbn", ignoreCase = true) }?.text()?.trim()
        if (!direct.isNullOrEmpty()) return sanitizeIdentifier(direct)

        for (idEl in identifiers) {
            val text = idEl.text().trim()
            if (text.contains("isbn", ignoreCase = true)) {
                return sanitizeIdentifier(text)
            }
        }
        return null
    }

    private fun extractSeries(
        metas: List<org.jsoup.nodes.Element>,
        refiningMetas: Map<String, Map<String, String>>
    ): Pair<String?, Float?> {
        val seriesEl = metas.firstOrNull { it.attr("property").equals("belongs-to-collection", ignoreCase = true) }
        val seriesName = seriesEl?.text()?.trim()?.ifEmpty { null }
        if (seriesName != null) {
            val id = seriesEl.attr("id")
            val positionStr = if (id.isNotBlank()) refiningMetas[id]?.get("group-position") else null
            val position = positionStr?.toFloatOrNull()?.takeIf { it >= 0f }
            return Pair(seriesName, position)
        }

        val calSeries = metas.firstOrNull { it.attr("name").equals("calibre:series", ignoreCase = true) }
            ?.attr("content")?.trim()?.ifEmpty { null }
        if (calSeries != null) {
            val calPosStr = metas.firstOrNull { it.attr("name").equals("calibre:series_index", ignoreCase = true) }
                ?.attr("content")?.trim()?.ifEmpty { null }
            val calPos = calPosStr?.toFloatOrNull()?.takeIf { it >= 0f }
            return Pair(calSeries, calPos)
        }

        return Pair(null, null)
    }

    private fun cleanHtmlToPlainText(raw: String): String {
        if (!raw.contains('<') && !raw.contains('&')) return raw.trim()
        val doc = Jsoup.parse(raw)
        return doc.wholeText().trim()
    }

    private fun parseManifest(doc: org.jsoup.nodes.Document, opfDir: String): Map<String, EpubManifestItem> {
        val manifest = mutableMapOf<String, EpubManifestItem>()
        for (item in doc.select("manifest > item")) {
            val id = item.attr("id")
            val href = item.attr("href")
            val mediaType = item.attr("media-type")
            val properties = item.attr("properties")
            if (id.isNotBlank() && href.isNotBlank()) {
                val decodedHref = ReaderPathMath.safeDecodeUrl(href)
                manifest[id] = EpubManifestItem(
                    id = id,
                    href = href,
                    fullPath = ReaderPathMath.resolveRelative(opfDir, decodedHref),
                    mediaType = mediaType,
                    properties = properties
                )
            }
        }
        return manifest
    }

    /**
     * 极速嗅探 EPUB 归档内部的封面图片相对路径，避免解析全书元数据。
     */
    fun findCoverPath(archive: EpubArchive): String? {
        val opfPath = locateOpfPath(archive)
        val opfDir = if (opfPath.contains('/')) opfPath.substringBeforeLast('/') + "/" else ""
        val opfContent = archive.readText(opfPath)
        val doc = Jsoup.parse(opfContent, "", Parser.xmlParser())
        val manifest = parseManifest(doc, opfDir)
        val metas = doc.select("metadata > meta")
        return findCoverImagePath(metas, manifest)
    }

    private fun findCoverImagePath(
        metas: List<org.jsoup.nodes.Element>,
        manifest: Map<String, EpubManifestItem>
    ): String? {
        val epub3Item = manifest.values.firstOrNull { it.properties.contains("cover-image", ignoreCase = true) }
        if (epub3Item != null) return epub3Item.fullPath

        val coverMeta = metas.firstOrNull { it.attr("name").equals("cover", ignoreCase = true) }?.attr("content")?.trim()
        if (!coverMeta.isNullOrEmpty()) {
            val item = manifest[coverMeta]
            if (item != null) return item.fullPath
        }

        val coverCandidate = manifest.values.firstOrNull { item ->
            item.mediaType.startsWith("image/", ignoreCase = true) &&
                !item.mediaType.contains("svg", ignoreCase = true) &&
                (item.id.contains("cover", ignoreCase = true) || item.href.contains("cover", ignoreCase = true)) &&
                !DECORATIVE_IMAGE_REGEX.containsMatchIn(item.href)
        }
        if (coverCandidate != null) return coverCandidate.fullPath

        return manifest.values.firstOrNull { item ->
            item.mediaType.startsWith("image/", ignoreCase = true) &&
                !item.mediaType.contains("svg", ignoreCase = true) &&
                !DECORATIVE_IMAGE_REGEX.containsMatchIn(item.href)
        }?.fullPath
    }
}
