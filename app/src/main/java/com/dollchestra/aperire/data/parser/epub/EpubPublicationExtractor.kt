package com.dollchestra.aperire.data.parser.epub

import com.dollchestra.aperire.domain.reader.ReaderPathMath
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.util.UUID

// region 1. Models & Public Entry Contracts

internal data class ExtractedTitles(
    val mainTitle: String,
    val subtitle: String? = null,
    val originalTitle: String? = null,
    val fileAsTitle: String? = null
)

internal data class ExtractedSeries(
    val name: String?,
    val position: Float?
)

internal data class ExtractedRendition(
    val pageProgressionDirection: String? = null,
    val primaryWritingMode: String? = null,
    val renditionLayout: String? = null,
    val renditionOrientation: String? = null,
    val renditionSpread: String? = null,
    val renditionFlow: String? = null
)


/**
 * EPUB 出版元数据、标题体系、系列丛书、日期、标识符与版面呈现提取引擎。
 */
internal object EpubPublicationExtractor {

    private const val SUBJECT_JOIN_SEPARATOR = ", "

    private val UUID_REGEX = Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")
    private val IDENTIFIER_PREFIXES = listOf("urn:uuid:", "urn:isbn:", "uuid:", "isbn:", "urn:")
    private val SANITIZE_IDENTIFIER_REGEX = Regex("""[^a-zA-Z0-9_\-\.]""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val SIGNED_FLOAT_REGEX = Regex("""-?\d+(?:\.\d+)?\b""")

    // endregion

    // region 2. Title & Subtitle Extraction

    fun extractTitles(
        titles: List<Element>,
        metas: List<Element>,
        refiningMetas: Map<String, Map<String, String>>,
        fallbackTitle: String
    ): ExtractedTitles {
        var mainTitleCandidate: Pair<String, Int>? = null
        var subtitleCandidate: String? = null
        var originalTitleCandidate: String? = null
        var fileAsTitleCandidate: String? = null

        val unrefinedTitles = mutableListOf<Pair<String, Int>>()

        titles.forEachIndexed { index, el ->
            val id = el.attr("id").trim()
            val clean = cleanText(el.text()) ?: return@forEachIndexed
            val refines = if (id.isNotEmpty()) refiningMetas[id] else null
            val titleType = refines?.get("title-type")?.lowercase()
            val displaySeq = refines?.get("display-seq")?.toIntOrNull() ?: (index + 1)

            val fileAs = refines?.get("file-as") ?: el.attributes().firstOrNull { attr ->
                val k = attr.key.lowercase()
                k == "file-as" || k.endsWith(":file-as")
            }?.value?.trim()?.ifEmpty { null }

            when {
                titleType == "main" -> {
                    val currentCandidate = mainTitleCandidate
                    if (currentCandidate == null || displaySeq < currentCandidate.second) {
                        mainTitleCandidate = clean to displaySeq
                        if (fileAs != null) fileAsTitleCandidate = fileAs
                    }
                }
                titleType == "subtitle" -> {
                    if (subtitleCandidate == null) subtitleCandidate = clean
                }
                titleType in listOf("expanded", "alternative", "original", "alt", "collection", "edition", "short") -> {
                    if (originalTitleCandidate == null) originalTitleCandidate = clean
                }
                id.equals("title-main", ignoreCase = true) || id.equals("main-title", ignoreCase = true) ||
                    id.equals("title_main", ignoreCase = true) || id.equals("main_title", ignoreCase = true) -> {
                    if (mainTitleCandidate == null) {
                        mainTitleCandidate = clean to 0
                        if (fileAs != null) fileAsTitleCandidate = fileAs
                    }
                }
                id.equals("title-sub", ignoreCase = true) || id.equals("subtitle", ignoreCase = true) ||
                    id.equals("sub-title", ignoreCase = true) || id.equals("title_sub", ignoreCase = true) ||
                    id.equals("sub_title", ignoreCase = true) -> {
                    if (subtitleCandidate == null) subtitleCandidate = clean
                }
                id.equals("title-orig", ignoreCase = true) || id.equals("original-title", ignoreCase = true) ||
                    id.equals("title_orig", ignoreCase = true) || id.equals("original_title", ignoreCase = true) ||
                    id.equals("title-alt", ignoreCase = true) || id.equals("alt-title", ignoreCase = true) -> {
                    if (originalTitleCandidate == null) originalTitleCandidate = clean
                }
                else -> {
                    unrefinedTitles.add(clean to displaySeq)
                    if (fileAsTitleCandidate == null && fileAs != null) {
                        fileAsTitleCandidate = fileAs
                    }
                }
            }
        }

        if (subtitleCandidate == null) {
            subtitleCandidate = metas.firstOrNull {
                it.attr("property").equals("subtitle", ignoreCase = true) ||
                    it.attr("name").equals("subtitle", ignoreCase = true) ||
                    it.attr("property").equals("marcrel:sub", ignoreCase = true)
            }?.let { cleanText(it.text().ifEmpty { it.attr("content") }) }
        }

        if (originalTitleCandidate == null) {
            originalTitleCandidate = metas.firstOrNull {
                it.attr("property").equals("dcterms:alternative", ignoreCase = true) ||
                    it.attr("name").equals("original-title", ignoreCase = true) ||
                    it.attr("name").equals("calibre:original_title", ignoreCase = true) ||
                    it.attr("property").equals("calibre:original_title", ignoreCase = true)
            }?.let { cleanText(it.text().ifEmpty { it.attr("content") }) }
        }

        if (fileAsTitleCandidate == null) {
            fileAsTitleCandidate = metas.firstOrNull {
                it.attr("name").equals("calibre:title_sort", ignoreCase = true) ||
                    it.attr("property").equals("title-sort", ignoreCase = true) ||
                    it.attr("name").equals("title-sort", ignoreCase = true)
            }?.let { cleanText(it.attr("content").ifEmpty { it.text() }) }
        }

        val resolvedMainTitle = mainTitleCandidate?.first
            ?: unrefinedTitles.minByOrNull { it.second }?.first
            ?: titles.firstOrNull()?.text()?.let { cleanText(it) }
            ?: fallbackTitle

        return ExtractedTitles(
            mainTitle = resolvedMainTitle,
            subtitle = subtitleCandidate,
            originalTitle = originalTitleCandidate,
            fileAsTitle = fileAsTitleCandidate
        )
    }

    // endregion

    // region 3. Series & Series Index Extraction

    fun extractSeries(
        metas: List<Element>,
        refiningMetas: Map<String, Map<String, String>>
    ): ExtractedSeries {
        // 1. EPUB 3 标准 belongs-to-collection
        val collectionEls = metas.filter { it.attr("property").equals("belongs-to-collection", ignoreCase = true) }
        val seriesEl = collectionEls.firstOrNull { el ->
            val id = el.attr("id").trim()
            val type = if (id.isNotEmpty()) refiningMetas[id]?.get("collection-type")?.lowercase() else null
            type == null || type == "series"
        } ?: collectionEls.firstOrNull()

        if (seriesEl != null) {
            val seriesName = cleanText(seriesEl.text().ifEmpty { seriesEl.attr("content") })
            if (seriesName != null) {
                val id = seriesEl.attr("id").trim()
                val posStr = if (id.isNotEmpty()) refiningMetas[id]?.get("group-position") else null
                val position = parseSeriesPosition(posStr)
                return ExtractedSeries(seriesName, position)
            }
        }

        // 2. Calibre 系列与卷号
        val calSeries = metas.firstOrNull {
            it.attr("name").equals("calibre:series", ignoreCase = true) ||
                it.attr("property").equals("calibre:series", ignoreCase = true)
        }?.let { cleanText(it.attr("content").ifEmpty { it.text() }) }
        if (calSeries != null) {
            val calPosStr = metas.firstOrNull {
                it.attr("name").equals("calibre:series_index", ignoreCase = true) ||
                    it.attr("property").equals("calibre:series_index", ignoreCase = true)
            }?.let { it.attr("content").ifEmpty { it.text() } }
            val position = parseSeriesPosition(calPosStr)
            return ExtractedSeries(calSeries, position)
        }

        // 3. Sigil / 通用 series
        val sigilSeries = metas.firstOrNull {
            it.attr("name").equals("series", ignoreCase = true) ||
                it.attr("name").equals("series-name", ignoreCase = true) ||
                it.attr("name").equals("series_name", ignoreCase = true) ||
                it.attr("property").equals("series", ignoreCase = true)
        }?.let { cleanText(it.attr("content").ifEmpty { it.text() }) }
        if (sigilSeries != null) {
            val sigilPosStr = metas.firstOrNull {
                it.attr("name").equals("series_index", ignoreCase = true) ||
                    it.attr("name").equals("series-index", ignoreCase = true) ||
                    it.attr("property").equals("series_index", ignoreCase = true)
            }?.let { it.attr("content").ifEmpty { it.text() } }
            val position = parseSeriesPosition(sigilPosStr)
            return ExtractedSeries(sigilSeries, position)
        }

        return ExtractedSeries(null, null)
    }

    fun parseSeriesPosition(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        val direct = trimmed.toFloatOrNull()
        if (direct != null) {
            return if (direct >= 0f) direct else null
        }

        val match = SIGNED_FLOAT_REGEX.find(trimmed)
        return match?.value?.toFloatOrNull()?.takeIf { it >= 0f }
    }

    // endregion

    // region 4. Identifier (Book UUID & ISBN) Extraction

    fun extractBookUuid(doc: Document): String {
        val uniqueIdRef = doc.selectFirst("package")?.attr("unique-identifier")?.trim()
        val identifierEls = doc.select("metadata > dc|identifier, metadata > identifier, dc|identifier, identifier")
        return extractBookUuid(uniqueIdRef, identifierEls)
    }

    fun extractBookUuid(
        uniqueIdRef: String?,
        identifierEls: List<Element>
    ): String {
        var candidate: String? = null

        if (!uniqueIdRef.isNullOrEmpty()) {
            val primaryEl = identifierEls.firstOrNull { it.attr("id").equals(uniqueIdRef, ignoreCase = true) }
            candidate = primaryEl?.text()?.trim()?.ifEmpty { null }
        }

        if (candidate.isNullOrEmpty()) {
            val allIds = identifierEls.map { it.text().trim() }.filter { it.isNotEmpty() }
            candidate = allIds.firstOrNull { UUID_REGEX.containsMatchIn(it) }
                ?: allIds.firstOrNull { it.contains("isbn", ignoreCase = true) }
                ?: allIds.firstOrNull()
        }

        val uuidMatch = candidate?.let { UUID_REGEX.find(it)?.value }
        if (uuidMatch != null) {
            return uuidMatch.lowercase()
        }

        val sanitized = sanitizeIdentifier(candidate)
        return (sanitized ?: UUID.randomUUID().toString()).lowercase()
    }

    fun extractIsbn(identifiers: List<Element>, metas: List<Element>): String? {
        val direct = identifiers.firstOrNull {
            it.attr("id").equals("isbn", ignoreCase = true) ||
                it.attr("opf:scheme").equals("isbn", ignoreCase = true) ||
                it.attr("scheme").equals("isbn", ignoreCase = true)
        }?.text()?.let { cleanText(it) }
        if (!direct.isNullOrEmpty()) return sanitizeIdentifier(direct)

        for (idEl in identifiers) {
            val text = idEl.text().trim()
            if (text.contains("isbn", ignoreCase = true)) {
                return sanitizeIdentifier(text)
            }
        }

        val metaIsbn = metas.firstOrNull {
            it.attr("property").equals("bibo:isbn", ignoreCase = true) ||
                it.attr("property").equals("isbn", ignoreCase = true) ||
                it.attr("name").equals("isbn", ignoreCase = true)
        }?.let { cleanText(it.text().ifEmpty { it.attr("content") }) }
        if (!metaIsbn.isNullOrEmpty()) return sanitizeIdentifier(metaIsbn)

        return null
    }

    fun sanitizeIdentifier(raw: String?): String? {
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

    // endregion

    // region 5. Dates, Publisher, Imprint, Source, Subjects, Description & Language

    fun extractPublishDate(metadataEl: Element?, metas: List<Element>): String? {
        val dateEls = metadataEl?.select("dc|date, date").orEmpty()
        for (event in listOf("publication", "original-publication", "creation")) {
            val matched = dateEls.firstOrNull { el ->
                val ev = el.attr("opf:event").ifEmpty { el.attr("event") }.trim().lowercase()
                ev == event
            }?.text()?.let { cleanText(it) }
            if (matched != null) return matched
        }

        val dateWithoutEvent = dateEls.firstOrNull { el ->
            val ev = el.attr("opf:event").ifEmpty { el.attr("event") }.trim()
            ev.isEmpty() || (!ev.equals("modification", ignoreCase = true) && !ev.equals("update", ignoreCase = true))
        }?.text()?.let { cleanText(it) }
        if (dateWithoutEvent != null) return dateWithoutEvent

        val issuedMeta = metas.firstOrNull {
            it.attr("property").equals("dcterms:issued", ignoreCase = true) ||
                it.attr("property").equals("dcterms:date", ignoreCase = true) ||
                it.attr("property").equals("dcterms:created", ignoreCase = true)
        }?.let { cleanText(it.text().ifEmpty { it.attr("content") }) }
        if (issuedMeta != null) return issuedMeta

        return dateEls.firstOrNull()?.text()?.let { cleanText(it) }
    }

    fun extractPublisher(metadataEl: Element?, metas: List<Element>): String? {
        val direct = metadataEl?.selectFirst("dc|publisher, publisher")?.text()?.let { cleanText(it) }
        if (direct != null) return direct

        val metaPublisher = metas.firstOrNull {
            it.attr("property").equals("dcterms:publisher", ignoreCase = true) ||
                it.attr("name").equals("publisher", ignoreCase = true) ||
                it.attr("property").equals("publisher", ignoreCase = true)
        }?.let { cleanText(it.text().ifEmpty { it.attr("content") }) }

        return metaPublisher
    }

    fun extractImprint(metadataEl: Element?, metas: List<Element>): String? {
        val metaImprint = metas.firstOrNull {
            it.attr("property").equals("ebpaj:imprint", ignoreCase = true) ||
                it.attr("name").equals("ebpaj:imprint", ignoreCase = true) ||
                it.attr("property").equals("imprint", ignoreCase = true) ||
                it.attr("name").equals("imprint", ignoreCase = true) ||
                it.attr("name").equals("calibre:imprint", ignoreCase = true)
        }?.let { cleanText(it.text().ifEmpty { it.attr("content") }) }
        return metaImprint
    }

    fun extractSource(doc: Document, metadataEl: Element?): String? {
        val relatedLink = doc.selectFirst("link[rel=related][href]")?.attr("href")?.trim()?.ifEmpty { null }
        if (relatedLink != null) return relatedLink

        val dcSource = metadataEl?.selectFirst("dc|source, source")?.text()?.let { cleanText(it) }
        if (dcSource != null) return dcSource

        val metaSource = doc.select("meta").firstOrNull {
            it.attr("property").equals("dcterms:source", ignoreCase = true) ||
                it.attr("name").equals("source", ignoreCase = true)
        }?.let { cleanText(it.text().ifEmpty { it.attr("content") }) }
        return metaSource
    }

    fun extractLanguage(raw: String?): String? {
        val cleaned = cleanText(raw) ?: return null
        val normalized = cleaned.replace('_', '-').trim()
        val primary = normalized.split(Regex("""[,;\s]+""")).firstOrNull() ?: normalized
        return primary.ifEmpty { null }
    }

    fun extractSubjects(subjectEls: List<Element>): String? {
        val tags = mutableListOf<String>()
        for (el in subjectEls) {
            val text = cleanText(el.text()) ?: continue
            val parts = text.split(Regex("""[,;、]+""")).mapNotNull { cleanText(it) }
            tags.addAll(parts)
        }
        return tags.distinct().joinToString(SUBJECT_JOIN_SEPARATOR).ifEmpty { null }
    }

    fun extractDescription(metadataEl: Element?): String? {
        val descEl = metadataEl?.selectFirst("dc|description, description") ?: return null
        val raw = if (descEl.children().isEmpty()) {
            descEl.text()
        } else {
            descEl.html()
        }
        return cleanDescription(raw)
    }

    fun cleanDescription(rawHtml: String?): String? {
        if (rawHtml.isNullOrBlank()) return null
        var text = rawHtml.trim()
        if (text.contains("&lt;") || text.contains("&gt;")) {
            text = Parser.unescapeEntities(text, false)
        }
        if (!text.contains('<') && !text.contains('&')) {
            return text
        }

        val doc = Jsoup.parseBodyFragment(text)
        doc.outputSettings().prettyPrint(false)
        doc.select("script, style").remove()
        doc.select("br").after("\\n")
        doc.select("p, div, li, tr, h1, h2, h3, h4, h5, h6, blockquote").prepend("\\n")

        val docText = doc.text().replace("\\n", "\n")
        val fullyUnescaped = Parser.unescapeEntities(docText, false)
        val normalized = fullyUnescaped.lines()
            .map { it.trim() }
            .joinToString("\n")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()

        return normalized.ifEmpty { null }
    }

    fun cleanText(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val unescaped = Parser.unescapeEntities(raw, false)
        val stripped = if (unescaped.contains('<') && unescaped.contains('>')) {
            Jsoup.parseBodyFragment(unescaped).text()
        } else {
            unescaped
        }
        val normalized = stripped.replace(WHITESPACE_REGEX, " ").trim()
        return normalized.ifEmpty { null }
    }

    // endregion

    // region 6. Rendition & Page Progression & Guide References

    fun extractRendition(metas: List<Element>, spineEl: Element?): ExtractedRendition {
        val pageProgression = spineEl?.attr("page-progression-direction")?.trim()?.lowercase()?.ifEmpty { null }
            ?: metas.firstOrNull { it.attr("name").equals("page-progression-direction", ignoreCase = true) }
                ?.attr("content")?.trim()?.lowercase()?.ifEmpty { null }

        val primaryWritingMode = metas.firstOrNull {
            it.attr("name").equals("primary-writing-mode", ignoreCase = true) ||
                it.attr("property").equals("primary-writing-mode", ignoreCase = true)
        }?.let { (it.attr("content").ifEmpty { it.text() }).trim().lowercase().ifEmpty { null } }

        val renditionLayout = metas.firstOrNull {
            it.attr("property").equals("rendition:layout", ignoreCase = true) ||
                it.attr("name").equals("rendition:layout", ignoreCase = true)
        }?.let { (it.text().ifEmpty { it.attr("content") }).trim().lowercase().ifEmpty { null } }

        val renditionOrientation = metas.firstOrNull {
            it.attr("property").equals("rendition:orientation", ignoreCase = true) ||
                it.attr("name").equals("rendition:orientation", ignoreCase = true)
        }?.let { (it.text().ifEmpty { it.attr("content") }).trim().lowercase().ifEmpty { null } }

        val renditionSpread = metas.firstOrNull {
            it.attr("property").equals("rendition:spread", ignoreCase = true) ||
                it.attr("name").equals("rendition:spread", ignoreCase = true)
        }?.let { (it.text().ifEmpty { it.attr("content") }).trim().lowercase().ifEmpty { null } }

        val renditionFlow = metas.firstOrNull {
            it.attr("property").equals("rendition:flow", ignoreCase = true) ||
                it.attr("name").equals("rendition:flow", ignoreCase = true)
        }?.let { (it.text().ifEmpty { it.attr("content") }).trim().lowercase().ifEmpty { null } }

        return ExtractedRendition(
            pageProgressionDirection = pageProgression,
            primaryWritingMode = primaryWritingMode,
            renditionLayout = renditionLayout,
            renditionOrientation = renditionOrientation,
            renditionSpread = renditionSpread,
            renditionFlow = renditionFlow
        )
    }

    fun extractGuideReferences(guideEl: Element?, opfDir: String): Map<String, EpubGuideReference> {
        val result = mutableMapOf<String, EpubGuideReference>()
        if (guideEl == null) return result

        for (ref in guideEl.select("reference[type][href]")) {
            val type = ref.attr("type").trim().lowercase()
            val href = ref.attr("href").trim()
            val title = ref.attr("title").trim().ifEmpty { null }
            if (type.isEmpty() || href.isEmpty()) continue

            val rawHref = ReaderPathMath.safeDecodeUrl(href.replace('\\', '/').removePrefix("/"))
            val hrefWithoutAnchor = rawHref.substringBefore('#').substringBefore('?')
            val fullPath = ReaderPathMath.normalizePath(ReaderPathMath.resolveRelative(opfDir, hrefWithoutAnchor))

            val guideRef = EpubGuideReference(
                type = type,
                title = title,
                href = href,
                fullPath = fullPath
            )
            // 优先保留首个出现的同类型 reference
            result.putIfAbsent(type, guideRef)
        }
        return result
    }

    // endregion
}
