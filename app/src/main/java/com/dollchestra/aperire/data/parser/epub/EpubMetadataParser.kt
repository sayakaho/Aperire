package com.dollchestra.aperire.data.parser.epub

import com.dollchestra.aperire.domain.book.BookDrmProtectedException
import com.dollchestra.aperire.domain.reader.ReaderPathMath
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

internal fun Element.localTagName(): String {
    val name = tagName()
    val colon = name.lastIndexOf(':')
    return if (colon >= 0) name.substring(colon + 1) else name
}

internal fun Element.attrByLocalName(localName: String): String {
    val direct = attr(localName)
    if (direct.isNotEmpty()) return direct
    val suffix = ":$localName"
    return attributes().firstOrNull { attr ->
        attr.value.isNotEmpty() && (
            attr.key.equals(localName, ignoreCase = true) ||
                attr.key.endsWith(suffix, ignoreCase = true)
            )
    }?.value.orEmpty()
}

// region 1. Models & Public Entry Contracts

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
 * EPUB Spine 阅读序细化条目模型。
 */
internal data class EpubSpineItem(
    val fullPath: String,
    val idref: String,
    val linear: Boolean = true,
    val properties: String? = null
)

/**
 * EPUB Guide 导航参考条目模型（封面、扉页、目录、版权页、正文起点等）。
 */
internal data class EpubGuideReference(
    val type: String,
    val title: String?,
    val href: String,
    val fullPath: String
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
    val rights: String? = null,
    val pageProgressionDirection: String? = null,
    val primaryWritingMode: String? = null,
    val renditionLayout: String? = null,
    val renditionOrientation: String? = null,
    val renditionSpread: String? = null,
    val renditionFlow: String? = null,
    val spineItems: List<EpubSpineItem> = emptyList(),
    val guideReferences: List<EpubGuideReference> = emptyList(),
    val fileAsTitle: String? = null,
    val fileAsAuthor: String? = null,
    val imprint: String? = null,
    val source: String? = null,
    val spineTocId: String? = null
)

/**
 * 企业级 EPUB 包文件元数据提取解析门面（Facade）。
 *
 * 编排并统一接入三大专职抽取引擎：
 * - [EpubCreatorExtractor]：负责创作者、插画师、译者提取，MARC 映射与中日轻小说内联角色消歧；
 * - [EpubCoverSniffer]：负责 4 级封面图片探测瀑布流（EPUB 3 -> OPF cover -> Guide DOM/SVG/CSS -> Manifest）；
 * - [EpubPublicationExtractor]：负责标题体系、系列卷号、UUID/ISBN、日期、版面流向与纯净简介清洗。
 */
internal object EpubMetadataParser {

    private const val DEFAULT_CONTAINER_PATH = "META-INF/container.xml"

    /**
     * 解析 OPF 包文件的全部元数据、Manifest 资产清单与 Spine 阅读序。
     */
    fun parsePackage(archive: EpubArchive, fallbackTitle: String): EpubPackageInfo {
        if (archive.hasUnsupportedDrm()) {
            throw BookDrmProtectedException(fallbackTitle)
        }
        val opfPath = locateOpfPath(archive)
        val opfDir = if (opfPath.contains('/')) opfPath.substringBeforeLast('/') + "/" else ""
        val opfContent = archive.readTextLenient(opfPath)
        val doc = Jsoup.parse(opfContent, "", Parser.xmlParser())

        val uniqueIdRef = doc.selectFirst("*|package")?.attr("unique-identifier")?.trim()
        val metadataEl = doc.selectFirst("*|package > *|metadata, *|metadata")
        val titles = metadataEl?.select("*|title").orEmpty()
        val metas = metadataEl?.select("*|meta").orEmpty()
        val creators = metadataEl?.select("*|creator").orEmpty()
        val contributors = metadataEl?.select("*|contributor").orEmpty()
        val identifiers = metadataEl?.select("*|identifier").orEmpty()

        val rawUniqueId = if (!uniqueIdRef.isNullOrEmpty()) {
            identifiers.firstOrNull { it.attr("id").equals(uniqueIdRef, ignoreCase = true) }?.text()?.trim()
        } else {
            null
        } ?: identifiers.firstOrNull()?.text()?.trim()
        archive.setPublicationUniqueIdentifier(rawUniqueId)

        val refiningMetas = EpubCreatorExtractor.extractRefiningMetas(metas)

        // 1. 标题、副标题与原版标题解析
        val titlesResult = EpubPublicationExtractor.extractTitles(titles, metas, refiningMetas, fallbackTitle)

        // 2. 创作者与多角色隔离提取 (著者/插画/译者/假名读音)
        val creatorsResult = EpubCreatorExtractor.extractCreators(creators, contributors, metas, refiningMetas)

        // 3. 简介清洗（保留段落与换行，实体反转义）
        val description = EpubPublicationExtractor.extractDescription(metadataEl)

        // 4. 系列与卷号提取
        val seriesResult = EpubPublicationExtractor.extractSeries(metas, refiningMetas)

        // 5. 出版信息与体量形态
        val publisher = EpubPublicationExtractor.extractPublisher(metadataEl, metas)
        val publishDate = EpubPublicationExtractor.extractPublishDate(metadataEl, metas)
        val extent = metadataEl?.selectFirst("*|extent")?.text()?.let { EpubPublicationExtractor.cleanText(it) }
        val publicationType = metadataEl?.selectFirst("*|type")?.text()?.let { EpubPublicationExtractor.cleanText(it) }
        val sourceUrl = doc.selectFirst("*|link[rel=related][href]")?.attr("href")?.trim()?.ifEmpty { null }
        val isbn = EpubPublicationExtractor.extractIsbn(identifiers, metas)
        val language = EpubPublicationExtractor.extractLanguage(metadataEl?.selectFirst("*|language")?.text())
        val subjects = EpubPublicationExtractor.extractSubjects(metadataEl?.select("*|subject").orEmpty())
        val rights = metadataEl?.selectFirst("*|rights")?.text()?.let { EpubPublicationExtractor.cleanText(it) }
        val imprint = EpubPublicationExtractor.extractImprint(metadataEl, metas)
        val source = EpubPublicationExtractor.extractSource(doc, metadataEl)

        // 6. Manifest 资产清单解析
        val manifest = EpubCoverSniffer.parseManifest(doc, opfDir)

        // 7. Spine 阅读顺序与细化条目
        val spineExtractResult = extractSpine(doc, manifest)

        // 8. 图书全局确定性唯一标识符 bookUuid
        val bookUuid = EpubPublicationExtractor.extractBookUuid(doc)

        // 9. 4 级封面图片探测瀑布流 (EPUB 3 -> OPF cover -> Guide XHTML/SVG/CSS -> Manifest)
        val coverPath = EpubCoverSniffer.findCoverPath(doc, manifest, archive, opfDir)

        // 10. Rendition 版面外观与流向
        val spineEl = doc.selectFirst("*|package > *|spine, *|spine")
        val rendition = EpubPublicationExtractor.extractRendition(metas, spineEl)
        val pageProgressionDirection = spineExtractResult.pageProgressionDirection ?: rendition.pageProgressionDirection

        // 11. Guide 导航参考表提取
        val guideEl = doc.selectFirst("*|package > *|guide, *|guide")
        val guideMap = EpubPublicationExtractor.extractGuideReferences(guideEl, opfDir)
        val guideReferences = guideMap.values.toList()

        return EpubPackageInfo(
            title = titlesResult.mainTitle,
            author = creatorsResult.author,
            description = description,
            series = seriesResult.name,
            seriesPosition = seriesResult.position,
            bookUuid = bookUuid,
            coverPath = coverPath,
            opfDir = opfDir,
            manifest = manifest,
            spine = spineExtractResult.spinePaths,
            originalTitle = titlesResult.originalTitle,
            subtitle = titlesResult.subtitle,
            illustrator = creatorsResult.illustrator,
            translator = creatorsResult.translator,
            publisher = publisher,
            publishDate = publishDate,
            extent = extent,
            publicationType = publicationType,
            sourceUrl = sourceUrl,
            isbn = isbn,
            language = language,
            subjects = subjects,
            rights = rights,
            pageProgressionDirection = pageProgressionDirection,
            primaryWritingMode = rendition.primaryWritingMode,
            renditionLayout = rendition.renditionLayout,
            renditionOrientation = rendition.renditionOrientation,
            renditionSpread = rendition.renditionSpread,
            renditionFlow = rendition.renditionFlow,
            spineItems = spineExtractResult.spineItems,
            guideReferences = guideReferences,
            fileAsTitle = titlesResult.fileAsTitle,
            fileAsAuthor = creatorsResult.fileAsAuthor,
            imprint = imprint,
            source = source,
            spineTocId = spineExtractResult.tocId
        )
    }

    /**
     * 从 OPF 文档中提取确定性全局图书 UUID。
     */
    fun extractBookUuid(doc: Document): String = EpubPublicationExtractor.extractBookUuid(doc)

    /**
     * 极速嗅探 EPUB 归档内部的封面图片相对路径，避免解析全书章节。
     */
    fun findCoverPath(archive: EpubArchive): String? = EpubCoverSniffer.findCoverPath(archive)

    // endregion

    // region 2. Package Orchestration & Container Resolution

    /**
     * 容错定位 EPUB 归档内部的 OPF 包文件规范相对路径。
     */
    internal fun locateOpfPathOrNull(archive: EpubArchive): String? {
        val containerXml = archive.readTextOrNull(DEFAULT_CONTAINER_PATH)
            ?: archive.findFirstEntry { it.equals(DEFAULT_CONTAINER_PATH, ignoreCase = true) }?.let { archive.readTextOrNull(it) }

        if (containerXml != null) {
            val doc = Jsoup.parse(containerXml, "", Parser.xmlParser())
            val rootfiles = doc.select("*|rootfiles > *|rootfile[full-path], *|rootfile[full-path]")
            val orderedCandidates = rootfiles.sortedByDescending {
                it.attr("media-type").equals("application/oebps-package+xml", ignoreCase = true)
            }
            for (rf in orderedCandidates) {
                val rawFullPath = rf.attr("full-path").trim()
                if (rawFullPath.isEmpty()) continue
                val cleaned = ReaderPathMath.safeDecodeUrl(rawFullPath.replace('\\', '/').removePrefix("/"))
                val normalized = ReaderPathMath.normalizePath(cleaned)
                val resolved = archive.resolveEntryPath(normalized)
                if (resolved != null) {
                    return resolved
                }
            }
        }

        return archive.findFirstEntry { it.endsWith(".opf", ignoreCase = true) }
    }

    private fun locateOpfPath(archive: EpubArchive): String =
        locateOpfPathOrNull(archive) ?: error("Invalid EPUB: package document (.opf) not found")

    private data class SpineExtractResult(
        val spinePaths: List<String>,
        val spineItems: List<EpubSpineItem>,
        val pageProgressionDirection: String?,
        val tocId: String?
    )

    private fun extractSpine(doc: Document, manifest: Map<String, EpubManifestItem>): SpineExtractResult {
        val spineEl = doc.selectFirst("*|package > *|spine, *|spine")
        val direction = spineEl?.attr("page-progression-direction")?.trim()?.lowercase()?.ifEmpty { null }
        val tocId = spineEl?.attr("toc")?.trim()?.ifEmpty { null }

        val manifestIgnoreCase by lazy(LazyThreadSafetyMode.NONE) {
            manifest.entries.associateBy({ it.key.lowercase() }, { it.value })
        }

        val spinePaths = mutableListOf<String>()
        val spineItems = mutableListOf<EpubSpineItem>()

        for (itemref in doc.select("*|spine > *|itemref, *|itemref")) {
            val idref = itemref.attr("idref").trim()
            val linearAttr = itemref.attr("linear").trim()
            val linear = !linearAttr.equals("no", ignoreCase = true)
            val properties = itemref.attr("properties").trim().ifEmpty { null }
            val item = manifest[idref] ?: manifestIgnoreCase[idref.lowercase()]
            if (item != null) {
                spinePaths.add(item.fullPath)
                spineItems.add(EpubSpineItem(item.fullPath, idref, linear, properties))
            }
        }
        return SpineExtractResult(spinePaths, spineItems, direction, tocId)
    }

    // endregion
}
