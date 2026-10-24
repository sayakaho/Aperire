package com.dollchestra.aperire.data.parser.epub

import com.dollchestra.aperire.domain.reader.math.ReaderPathMath
import org.jsoup.Jsoup
import org.jsoup.parser.Parser

/**
 * EPUB OPF 清单条目描述模型。
 *
 * @property fullPath 解析后在归档内的规范相对路径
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
 *
 * @property opfDir OPF 包文件所在目录前缀（带末尾斜杠）
 * @property manifest 映射表，key 为 item id，value 为清单项条目
 * @property spine 阅读物理顺序对应的文件规范路径列表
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

    /**
     * 定位 EPUB 归档内部的 OPF 包文件规范相对路径。
     *
     * @param archive 已就绪的 [EpubArchive]
     * @return 归档内 OPF 文件的规范路径
     * @throws IllegalStateException 当归档内未发现有效的 OPF 包文件时抛出
     */
    private fun locateOpfPath(archive: EpubArchive): String {
        if (archive.hasEntry("META-INF/container.xml")) {
            val xml = archive.readText("META-INF/container.xml")
            val doc = Jsoup.parse(xml, "", Parser.xmlParser())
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
     *
     * @param archive 已就绪的 [EpubArchive]
     * @param fallbackTitle 备用书名
     * @return 解析完成的 [EpubPackageInfo] 快照
     */
    fun parsePackage(archive: EpubArchive, fallbackTitle: String): EpubPackageInfo {
        val opfPath = locateOpfPath(archive)
        val opfDir = if (opfPath.contains('/')) opfPath.substringBeforeLast('/') + "/" else ""
        val opfContent = archive.readText(opfPath)
        val doc = Jsoup.parse(opfContent, "", Parser.xmlParser())

        // 1. 提取书名 (优先 main 标题)
        val titleMain = doc.selectFirst("metadata > dc|title#title-main, metadata > title#title-main")?.text()?.trim()
        val title = titleMain?.ifEmpty { null }
            ?: doc.selectFirst("metadata > dc|title, metadata > title")?.text()?.trim()?.ifEmpty { null }
            ?: fallbackTitle

        // 2. 提取作者与关联贡献者 (著者、插画、译者)
        val author = extractAuthor(doc)
        val (illustrator, translator) = extractContributors(doc)

        // 3. 提取原版标题与分卷副标题
        val originalTitle = extractOriginalTitle(doc)
        val subtitle = extractSubtitle(doc)

        // 4. 提取简介 (忠实保留纯文本，无特定偏见截断)
        val rawDescription = doc.selectFirst("metadata > dc|description, metadata > description")?.html()?.trim()
        val description = rawDescription?.let { cleanHtmlToPlainText(it) }?.ifEmpty { null }

        // 5. 提取系列与卷号 (EPUB 3 与 Calibre 兼容)
        val (series, seriesPosition) = extractSeries(doc)

        // 6. 出版信息与体量形态
        val publisher = doc.selectFirst("metadata > dc|publisher, metadata > publisher")?.text()?.trim()?.ifEmpty { null }
        val publishDate = doc.selectFirst("metadata > dc|date, metadata > date")?.text()?.trim()?.ifEmpty { null }
            ?: doc.selectFirst("metadata > meta[property='dcterms:issued']")?.text()?.trim()?.ifEmpty { null }
        val extent = doc.selectFirst("metadata > dc|extent, metadata > extent")?.text()?.trim()?.ifEmpty { null }
        val publicationType = doc.selectFirst("metadata > dc|type, metadata > type")?.text()?.trim()?.ifEmpty { null }
        val sourceUrl = doc.selectFirst("link[rel=related][href]")?.attr("href")?.trim()?.ifEmpty { null }
        val isbn = extractIsbn(doc)
        val language = doc.selectFirst("metadata > dc|language, metadata > language")?.text()?.trim()?.ifEmpty { null }
        val subjects = doc.select("metadata > dc|subject, metadata > subject")
            .map { it.text().trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(", ")
            .ifEmpty { null }
        val rights = doc.selectFirst("metadata > dc|rights, metadata > rights")?.text()?.trim()?.ifEmpty { null }

        // 7. 提取 Manifest
        val manifest = mutableMapOf<String, EpubManifestItem>()
        for (item in doc.select("manifest > item")) {
            val id = item.attr("id")
            val href = item.attr("href")
            val mediaType = item.attr("media-type")
            val properties = item.attr("properties")
            if (id.isNotBlank() && href.isNotBlank()) {
                val decodedHref = decodeUrl(href)
                val resolvedPath = ReaderPathMath.resolveRelative(opfDir, decodedHref)
                manifest[id] = EpubManifestItem(
                    id = id,
                    href = href,
                    fullPath = resolvedPath,
                    mediaType = mediaType,
                    properties = properties
                )
            }
        }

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
        val bookUuid = extractBookUuid(doc)

        // 10. 定位封面图片路径
        val coverPath = findCoverImagePath(doc, manifest, opfDir)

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
     *
     * @param doc 已解析的 OPF Jsoup [Document]
     * @return 经过净化的小写 UUID 标识符字符串
     */
    fun extractBookUuid(doc: org.jsoup.nodes.Document): String {
        val uniqueIdRef = doc.selectFirst("package")?.attr("unique-identifier")?.trim()
        var candidate: String? = null

        if (!uniqueIdRef.isNullOrEmpty()) {
            val primaryEl = doc.selectFirst("metadata > dc|identifier#$uniqueIdRef, metadata > identifier#$uniqueIdRef")
                ?: doc.selectFirst("metadata > dc|identifier[id='$uniqueIdRef'], metadata > identifier[id='$uniqueIdRef']")
            candidate = primaryEl?.text()?.trim()?.ifEmpty { null }
        }

        if (candidate.isNullOrEmpty()) {
            val allIds = doc.select("metadata > dc|identifier, metadata > identifier").map { it.text().trim() }.filter { it.isNotEmpty() }
            val uuidRegex = Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")
            candidate = allIds.firstOrNull { uuidRegex.containsMatchIn(it) }
                ?: allIds.firstOrNull { it.contains("isbn", ignoreCase = true) }
                ?: allIds.firstOrNull()
        }

        return (sanitizeIdentifier(candidate) ?: java.util.UUID.randomUUID().toString()).lowercase()
    }

    private fun sanitizeIdentifier(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        var clean = raw.trim()
        val prefixes = listOf("urn:uuid:", "urn:isbn:", "uuid:", "isbn:")
        for (p in prefixes) {
            if (clean.startsWith(p, ignoreCase = true)) {
                clean = clean.substring(p.length).trim()
            }
        }
        val sanitized = clean.replace(Regex("""[^a-zA-Z0-9_\-\.]"""), "")
        return sanitized.ifEmpty { null }
    }

    private fun extractAuthor(doc: org.jsoup.nodes.Document): String? {
        val creators = doc.select("metadata > dc|creator, metadata > creator")
        if (creators.isEmpty()) return null

        for (creator in creators) {
            val id = creator.attr("id")
            if (id.isNotBlank()) {
                val role = doc.selectFirst("metadata > meta[refines='#$id'][property='role']")?.text()?.trim()
                if (role.equals("aut", ignoreCase = true)) {
                    val name = creator.text().trim()
                    if (name.isNotEmpty()) return name
                }
            }
        }
        return creators.firstOrNull { it.text().isNotBlank() }?.text()?.trim()
    }

    private fun extractContributors(doc: org.jsoup.nodes.Document): Pair<String?, String?> {
        var illustrator: String? = null
        var translator: String? = null

        val contributors = doc.select("metadata > dc|contributor, metadata > contributor, metadata > dc|creator, metadata > creator")
        for (contrib in contributors) {
            val id = contrib.attr("id")
            val text = contrib.text().trim()
            if (text.isEmpty()) continue

            var role = if (id.isNotBlank()) {
                doc.selectFirst("metadata > meta[refines='#$id'][property='role']")?.text()?.trim()?.lowercase()
            } else null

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
            illustrator = doc.selectFirst("metadata > meta[name='calibre:illustrator']")?.attr("content")?.trim()?.ifEmpty { null }
        }

        return Pair(illustrator, translator)
    }

    private fun extractOriginalTitle(doc: org.jsoup.nodes.Document): String? {
        val direct = doc.selectFirst("metadata > dc|title#title-orig, metadata > title#title-orig")?.text()?.trim()
        if (!direct.isNullOrEmpty()) return direct

        val altMeta = doc.selectFirst("metadata > meta[property='title-type']:contains(alternative)")
        if (altMeta != null) {
            val refines = altMeta.attr("refines").removePrefix("#").trim()
            if (refines.isNotEmpty()) {
                return doc.selectFirst("metadata > dc|title#$refines, metadata > title#$refines")?.text()?.trim()?.ifEmpty { null }
            }
        }
        return null
    }

    private fun extractSubtitle(doc: org.jsoup.nodes.Document): String? {
        val direct = doc.selectFirst("metadata > dc|title#title-sub, metadata > title#title-sub")?.text()?.trim()
        if (!direct.isNullOrEmpty()) return direct

        val subMeta = doc.selectFirst("metadata > meta[property='title-type']:contains(subtitle)")
        if (subMeta != null) {
            val refines = subMeta.attr("refines").removePrefix("#").trim()
            if (refines.isNotEmpty()) {
                return doc.selectFirst("metadata > dc|title#$refines, metadata > title#$refines")?.text()?.trim()?.ifEmpty { null }
            }
        }
        return null
    }

    private fun extractIsbn(doc: org.jsoup.nodes.Document): String? {
        val direct = doc.selectFirst("metadata > dc|identifier#isbn, metadata > identifier#isbn")?.text()?.trim()
        if (!direct.isNullOrEmpty()) return sanitizeIdentifier(direct)

        val allIds = doc.select("metadata > dc|identifier, metadata > identifier")
        for (idEl in allIds) {
            val text = idEl.text().trim()
            if (text.contains("isbn", ignoreCase = true)) {
                return sanitizeIdentifier(text)
            }
        }
        return null
    }

    private fun extractSeries(doc: org.jsoup.nodes.Document): Pair<String?, Float?> {
        // EPUB 3 标准: belongs-to-collection + group-position
        val seriesEl = doc.selectFirst("metadata > meta[property=belongs-to-collection]")
        val seriesName = seriesEl?.text()?.trim()?.ifEmpty { null }
        if (seriesName != null) {
            val id = seriesEl.attr("id")
            val positionStr = if (id.isNotBlank()) {
                doc.selectFirst("metadata > meta[refines='#$id'][property=group-position]")?.text()?.trim()?.ifEmpty { null }
            } else null
            val position = positionStr?.toFloatOrNull()?.takeIf { it >= 0f }
            return Pair(seriesName, position)
        }

        // Calibre 兼容扩展
        val calSeries = doc.selectFirst("metadata > meta[name=calibre:series]")?.attr("content")?.trim()?.ifEmpty { null }
        if (calSeries != null) {
            val calPosStr = doc.selectFirst("metadata > meta[name=calibre:series_index]")?.attr("content")?.trim()?.ifEmpty { null }
            val calPos = calPosStr?.toFloatOrNull()?.takeIf { it >= 0f }
            return Pair(calSeries, calPos)
        }

        return Pair(null, null)
    }

    private fun cleanHtmlToPlainText(raw: String): String {
        // 遵循标准：仅剥离 HTML 标签，保留自然段落与换行，不添加或裁切任何内容
        val doc = Jsoup.parse(raw)
        return doc.wholeText().trim()
    }

    /**
     * 极速嗅探 EPUB 归档内部的封面图片相对路径，避免解析全书元数据。
     */
    fun findCoverPath(archive: EpubArchive): String? {
        val opfPath = locateOpfPath(archive)
        val opfDir = if (opfPath.contains('/')) opfPath.substringBeforeLast('/') + "/" else ""
        val opfContent = archive.readText(opfPath)
        val doc = Jsoup.parse(opfContent, "", Parser.xmlParser())
        val manifest = mutableMapOf<String, EpubManifestItem>()
        for (item in doc.select("manifest > item")) {
            val id = item.attr("id")
            val href = item.attr("href")
            val mediaType = item.attr("media-type")
            val properties = item.attr("properties")
            if (id.isNotBlank() && href.isNotBlank()) {
                val decodedHref = decodeUrl(href)
                manifest[id] = EpubManifestItem(
                    id = id,
                    href = href,
                    fullPath = ReaderPathMath.resolveRelative(opfDir, decodedHref),
                    mediaType = mediaType,
                    properties = properties
                )
            }
        }
        return findCoverImagePath(doc, manifest, opfDir)
    }

    private fun findCoverImagePath(
        doc: org.jsoup.nodes.Document,
        manifest: Map<String, EpubManifestItem>,
        opfDir: String
    ): String? {
        // 1. EPUB 3 标准：manifest item 带有 properties="cover-image"
        val epub3Item = manifest.values.firstOrNull { it.properties.contains("cover-image", ignoreCase = true) }
        if (epub3Item != null) return epub3Item.fullPath

        // 2. EPUB 2 标准：metadata meta[name=cover] -> manifest item
        val coverMeta = doc.selectFirst("metadata > meta[name=cover]")?.attr("content")?.trim()
        if (!coverMeta.isNullOrEmpty()) {
            val item = manifest[coverMeta]
            if (item != null) return item.fullPath
        }

        // 3. 启发式回退：manifest 中 id 或 href 包含 "cover" 的图片
        val coverCandidate = manifest.values.firstOrNull { item ->
            item.mediaType.startsWith("image/", ignoreCase = true) &&
                    (item.id.contains("cover", ignoreCase = true) || item.href.contains("cover", ignoreCase = true))
        }
        if (coverCandidate != null) return coverCandidate.fullPath

        // 4. 回退：首张图片
        return manifest.values.firstOrNull { it.mediaType.startsWith("image/", ignoreCase = true) }?.fullPath
    }

    internal fun decodeUrl(url: String): String {
        return try {
            java.net.URLDecoder.decode(url, "UTF-8")
        } catch (_: Exception) {
            url
        }
    }
}
