package com.dollchestra.aperire.data.parser.epub

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

// region 1. Models & Public Entry Contracts

internal enum class CreatorRole {
    AUTHOR,
    ILLUSTRATOR,
    TRANSLATOR,
    EDITOR,
    OTHER_NON_AUTHOR
}

internal data class ExtractedCreators(
    val author: String?,
    val illustrator: String?,
    val translator: String?,
    val fileAsAuthor: String? = null
)

/**
 * 企业级 EPUB 创作者与贡献者隔离提取引擎。
 *
 * 核心规范与场景覆盖：
 * - 标准 MARC Relator 规范全映射 (aut, ill, trl, edt, aft, aui, clr, cov, com, pbl, bkp 等)；
 * - OPF 2.0 属性 (opf:role, role, opf:file-as) 与 EPUB 3.0 refines (role, file-as, display-seq)；
 * - 假名 / 排序键 / 汉字读音注音 (Kana / Furigana / Sort: fileAsAuthor)；
 * - EPUB 3 dcterms:creator / dcterms:contributor 与 Calibre author_link_map / author_sort / illustrator；
 * - 轻小说与出版特化角色全解析 (原作, 原案/キャラクター原案, 作画/漫画, 插画/イラスト/絵/挿絵, 著/著者, 訳/翻訳, 編集/编者, 装丁/装幀/ブックデザイン)；
 * - 中日轻小说行内/前缀/后缀角色修饰符解析 (（著）、(イラスト)、【作者】、[译]、文:、作画: 等)；
 * - 国籍与朝代前缀修饰符剥离 ([日]、(美)、[清] 等)；
 * - 复合创作者分隔符拆分 (' / ', ' & ', '、', ' and ', ', ') 与姓名去重、空白归一化；
 * - 非作者角色绝对隔离 (插画师/译者/编者绝不污染作者字段，画集无作者时不强行兜底)。
 */
internal object EpubCreatorExtractor {

    private const val CREATOR_JOIN_SEPARATOR = " / "

    private val CREATOR_GROUP_DELIMITER_REGEX = Regex("""\s*(?:/|／|;|；)\s*""")
    private val CREATOR_ITEM_DELIMITER_REGEX = Regex("""\s*(?:、|\s+&\s+|\s+＆\s+|\s+and\s+|\s+with\s+)\s*""")
    private val COMMA_DELIMITER_REGEX = Regex("""\s*,\s*""")

    private val BRACKETED_ROLE_PREFIX_REGEX = Regex(
        """^(?:\[|\(|【|（|〔|〈|《)\s*([^\]\)】）〕〉》]+?)\s*(?:\]|\)|】|）|〕|〉|》)\s*[:：\-—/]?\s*(.+)$"""
    )
    private val UNBRACKETED_ROLE_PREFIX_REGEX = Regex(
        """^([^:：\-—]+?)\s*[:：]\s*(.+)$"""
    )
    private val SPACE_ROLE_PREFIX_REGEX = Regex(
        """^([^\s:：]+)\s+([^\s].+)$"""
    )

    private val BRACKETED_ROLE_SUFFIX_REGEX = Regex(
        """^(.+?)\s*(?:\[|\(|【|（|〔|〈|《)\s*([^\]\)】）〕〉》]+?)\s*(?:\]|\)|】|）|〕|〉|》)\s*$"""
    )
    private val UNBRACKETED_ROLE_SUFFIX_REGEX = Regex(
        """^(.+?)\s+([^\s]+)\s*$"""
    )

    private val NATIONALITY_PREFIX_REGEX = Regex(
        """^(?:\[|\(|【|（|〔|〈|《)\s*([日美日英法中德俄意瑞韩台港澳清明宋唐汉晋魏朝]|[A-Za-z]{2,3}|日本|美国|英国|法国|德国|俄罗斯|韩国|苏联|中国|古希腊|古罗马)\s*(?:\]|\)|】|）|〕|〉|》)\s*[:：\-—]?\s*(.+)$"""
    )
    private val NATIONALITY_SUFFIX_REGEX = Regex(
        """^(.+?)\s*(?:\[|\(|【|（|〔|〈|《)\s*([日美日英法中德俄意瑞韩台港澳清明宋唐汉晋魏朝]|[A-Za-z]{2,3}|日本|美国|英国|法国|德国|俄罗斯|韩国|苏联|中国|古希腊|古罗马)\s*(?:\]|\)|】|）|〕|〉|》)$"""
    )

    private val CALIBRE_LINK_MAP_KEY_REGEX = Regex(""""([^"\\]*(?:\\.[^"\\]*)*)"\s*:""")
    private val CJK_CHARACTER_REGEX = Regex("""[\u4e00-\u9fa5\u3040-\u30ff]""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val LEADING_TRAILING_PUNCTUATION_REGEX = Regex("""^[\s,，、/／;；:：\-—_]+|[\s,，、/／;；:：\-—_]+$""")

    private data class CreatorCandidate(
        val name: String,
        val role: CreatorRole,
        val displaySeq: Int,
        val fileAs: String? = null
    )

    fun extractCreators(
        creators: List<Element>,
        contributors: List<Element>,
        metas: List<Element> = emptyList(),
        refiningMetas: Map<String, Map<String, String>> = emptyMap()
    ): ExtractedCreators {
        val candidates = mutableListOf<CreatorCandidate>()
        val effectiveRefining = if (refiningMetas.isNotEmpty()) refiningMetas else extractRefiningMetas(metas)

        // 1. 解析 <dc:creator> 与 <meta property="dcterms:creator">
        creators.forEachIndexed { index, el ->
            candidates.addAll(parseCreatorElement(el, defaultRole = CreatorRole.AUTHOR, elementIndex = index, refiningMetas = effectiveRefining))
        }

        // 2. 解析 <dc:contributor> 与 <meta property="dcterms:contributor">
        contributors.forEachIndexed { index, el ->
            candidates.addAll(parseCreatorElement(el, defaultRole = CreatorRole.OTHER_NON_AUTHOR, elementIndex = 1000 + index, refiningMetas = effectiveRefining))
        }

        // 3. Calibre 元数据附加插画师提取
        if (candidates.none { it.role == CreatorRole.ILLUSTRATOR }) {
            metas.firstOrNull { it.attr("name").equals("calibre:illustrator", ignoreCase = true) }
                ?.attr("content")?.let { cleanText(it) }
                ?.let { candidates.add(CreatorCandidate(it, CreatorRole.ILLUSTRATOR, 2000)) }
        }

        // 4. Calibre author_link_map 兜底解析（若主创作者未解析出 author，但存在 calibre:author_link_map）
        if (candidates.none { it.role == CreatorRole.AUTHOR }) {
            metas.firstOrNull { it.attr("name").equals("calibre:author_link_map", ignoreCase = true) }
                ?.attr("content")?.let { extractCalibreAuthors(it) }
                ?.forEachIndexed { index, authorName ->
                    candidates.add(CreatorCandidate(authorName, CreatorRole.AUTHOR, 3000 + index))
                }
        }

        val authors = candidates.filter { it.role == CreatorRole.AUTHOR }
            .sortedBy { it.displaySeq }
            .map { it.name }
            .distinct()
            .joinToString(CREATOR_JOIN_SEPARATOR)
            .ifEmpty { null }

        val illustrators = candidates.filter { it.role == CreatorRole.ILLUSTRATOR }
            .sortedBy { it.displaySeq }
            .map { it.name }
            .distinct()
            .joinToString(CREATOR_JOIN_SEPARATOR)
            .ifEmpty { null }

        val translators = candidates.filter { it.role == CreatorRole.TRANSLATOR }
            .sortedBy { it.displaySeq }
            .map { it.name }
            .distinct()
            .joinToString(CREATOR_JOIN_SEPARATOR)
            .ifEmpty { null }

        val fileAsAuthor = candidates.filter { it.role == CreatorRole.AUTHOR }
            .sortedBy { it.displaySeq }
            .mapNotNull { it.fileAs?.let { f -> cleanText(f) } }
            .distinct()
            .joinToString(CREATOR_JOIN_SEPARATOR)
            .ifEmpty { null }
            ?: metas.firstOrNull { it.attr("name").equals("calibre:author_sort", ignoreCase = true) }
                ?.attr("content")?.let { cleanText(it) }

        return ExtractedCreators(
            author = authors,
            illustrator = illustrators,
            translator = translators,
            fileAsAuthor = fileAsAuthor
        )
    }

    fun extractCreators(
        metadataEl: Element?,
        metas: List<Element> = emptyList(),
        refiningMetas: Map<String, Map<String, String>> = emptyMap()
    ): ExtractedCreators {
        val actualMetas = if (metas.isNotEmpty()) metas else metadataEl?.select("meta").orEmpty()
        val actualRefiningMetas = if (refiningMetas.isNotEmpty()) refiningMetas else extractRefiningMetas(actualMetas)

        val creatorEls = mutableListOf<Element>()
        metadataEl?.select("dc|creator, creator")?.let { creatorEls.addAll(it) }
        actualMetas.filter { it.attr("property").equals("dcterms:creator", ignoreCase = true) }.forEach {
            if (!creatorEls.contains(it)) creatorEls.add(it)
        }

        val contributorEls = mutableListOf<Element>()
        metadataEl?.select("dc|contributor, contributor")?.let { contributorEls.addAll(it) }
        actualMetas.filter { it.attr("property").equals("dcterms:contributor", ignoreCase = true) }.forEach {
            if (!contributorEls.contains(it)) contributorEls.add(it)
        }

        return extractCreators(creatorEls, contributorEls, actualMetas, actualRefiningMetas)
    }

    fun extractCreators(doc: Document): ExtractedCreators {
        val metadataEl = doc.selectFirst("package > metadata, metadata")
        val metas = metadataEl?.select("meta").orEmpty()
        val refiningMetas = extractRefiningMetas(metas)
        return extractCreators(metadataEl, metas, refiningMetas)
    }

    fun extractRefiningMetas(metas: List<Element>): Map<String, Map<String, String>> {
        val refiningMetas = mutableMapOf<String, MutableMap<String, String>>()
        for (meta in metas) {
            val refines = meta.attr("refines").trim().removePrefix("#")
            val prop = meta.attr("property").trim().lowercase()
            if (refines.isNotEmpty() && prop.isNotEmpty()) {
                refiningMetas.getOrPut(refines) { mutableMapOf() }[prop] = meta.text().trim()
            }
        }
        return refiningMetas
    }

    // endregion

    // region 2. Candidate Parsing & Orchestration

    private fun parseCreatorElement(
        element: Element,
        defaultRole: CreatorRole,
        elementIndex: Int,
        refiningMetas: Map<String, Map<String, String>>
    ): List<CreatorCandidate> {
        val rawText = cleanText(element.text()) ?: return emptyList()
        val id = element.attr("id").trim()
        val refines = if (id.isNotEmpty()) refiningMetas[id] else null

        val baseDisplaySeq = refines?.get("display-seq")?.toIntOrNull() ?: (elementIndex * 10)

        // 显式属性与 Refines 角色解析 (OPF 2.0 opf:role / role & EPUB 3.0 meta refines role)
        val refinedRoleStr = refines?.get("role")
        val attrRoleStr = element.attributes().firstOrNull { attr ->
            val key = attr.key.lowercase()
            key == "role" || key.endsWith(":role")
        }?.value
        val idHintRoleStr = if (id.isNotEmpty()) {
            val idLower = id.lowercase()
            when {
                idLower.contains("ill") || idLower.contains("art") -> "ill"
                idLower.contains("trl") || idLower.contains("trans") -> "trl"
                idLower.contains("edt") -> "edt"
                idLower.contains("aut") -> "aut"
                else -> null
            }
        } else null

        val elementResolvedRole = (refinedRoleStr ?: attrRoleStr ?: idHintRoleStr)?.let { mapRoleKeyword(it) }

        // 获取 file-as (假名 / 排序读音 / 倒排键)
        val fileAs = refines?.get("file-as") ?: element.attributes().firstOrNull { attr ->
            val key = attr.key.lowercase()
            key == "file-as" || key.endsWith(":file-as")
        }?.value

        val results = mutableListOf<CreatorCandidate>()
        val groups = rawText.split(CREATOR_GROUP_DELIMITER_REGEX).filter { it.isNotBlank() }

        for ((groupIndex, groupText) in groups.withIndex()) {
            val (groupTextWithoutPrefix, groupPrefixRole) = stripPrefixRole(groupText)
            val subItems = splitSubItems(groupTextWithoutPrefix, fileAs)

            for ((itemIndex, itemText) in subItems.withIndex()) {
                val (cleanName, inStringRole) = stripRoles(itemText)
                val sanitizedName = stripNationalityQualifier(cleanName)
                if (sanitizedName.isBlank()) continue

                val finalRole = inStringRole ?: groupPrefixRole ?: elementResolvedRole ?: defaultRole
                val finalSeq = baseDisplaySeq + (groupIndex * 2) + itemIndex
                results.add(CreatorCandidate(sanitizedName, finalRole, finalSeq, fileAs))
            }
        }

        return results
    }

    private fun splitSubItems(text: String, fileAs: String?): List<String> {
        val primaryItems = text.split(CREATOR_ITEM_DELIMITER_REGEX).filter { it.isNotBlank() }
        val finalItems = mutableListOf<String>()

        for (item in primaryItems) {
            val commaParts = splitCommaDelimitedNames(item, fileAs)
            finalItems.addAll(commaParts)
        }

        return finalItems
    }

    private fun splitCommaDelimitedNames(text: String, fileAs: String?): List<String> {
        if (!text.contains(',')) return listOf(text)

        val parts = text.split(COMMA_DELIMITER_REGEX).filter { it.isNotBlank() }
        if (parts.size <= 1) return listOf(text)

        // 3 个及以上逗号分隔项：必然是多创作者列表 (Author A, Author B, Author C)
        if (parts.size > 2) return parts

        // 恰好 2 个部分 (p0, p1) 时，甄别西文单人倒排 'Last, First' 与双人并列 'Author A, Author B'
        val p0 = parts[0].trim()
        val p1 = parts[1].trim()

        // 若任一部分带有显式角色修饰符，则为并列创作者
        if (hasRoleDecoration(p0) || hasRoleDecoration(p1)) {
            return parts
        }

        // 若包含 CJK 字符，中文/日文逗号分隔均为并列作者 (如 "鲁迅, 茅盾")
        if (CJK_CHARACTER_REGEX.containsMatchIn(p0) || CJK_CHARACTER_REGEX.containsMatchIn(p1)) {
            return parts
        }

        // 若 file-as 与原文本匹配，或明确指明为该条目的倒排键，则判定为单人
        if (fileAs != null && fileAs.equals(text, ignoreCase = true)) {
            return listOf(text)
        }

        // 西文判定：若前后两部分均包含内部空格 (如 "Author E, Author F" 或 "Stephen King, Peter Straub")，必然是双人并列
        if (p0.contains(' ') && p1.contains(' ')) {
            return parts
        }

        // 若前部为单字/姓氏且后部为名/缩写 (如 "Hasekura, Isuna" 或 "Tolkien, J. R. R.")，判定为单人 'Last, First'
        return listOf(text)
    }

    private fun hasRoleDecoration(text: String): Boolean {
        val (afterPrefix, prefixRole) = stripPrefixRole(text)
        if (prefixRole != null) return true
        val (_, suffixRole) = stripSuffixRole(afterPrefix)
        return suffixRole != null
    }

    // endregion

    // region 3. Role Parsing & Name Sanitation

    private fun stripRoles(text: String): Pair<String, CreatorRole?> {
        val (afterPrefix, prefixRole) = stripPrefixRole(text)
        val (cleanName, suffixRole) = stripSuffixRole(afterPrefix)
        val trimmed = cleanText(cleanName) ?: ""
        return trimmed to (suffixRole ?: prefixRole)
    }

    private fun stripPrefixRole(text: String): Pair<String, CreatorRole?> {
        val trimmed = text.trim()

        // 1. 括号修饰前缀: 【作者】张三, [著] 李四, (译) 王五
        val bracketMatch = BRACKETED_ROLE_PREFIX_REGEX.find(trimmed)
        if (bracketMatch != null) {
            val roleWord = bracketMatch.groupValues[1].trim()
            val remainder = bracketMatch.groupValues[2].trim()
            val role = mapRoleKeyword(roleWord)
            if (role != null && remainder.isNotEmpty()) {
                return remainder to role
            }
        }

        // 2. 冒号前缀: 著: 张三, 文: 李四, 作画: 王五, 翻译: 赵六, キャラクター原案: abec
        val unbracketMatch = UNBRACKETED_ROLE_PREFIX_REGEX.find(trimmed)
        if (unbracketMatch != null) {
            val roleWord = unbracketMatch.groupValues[1].trim()
            val remainder = unbracketMatch.groupValues[2].trim()
            val role = mapRoleKeyword(roleWord)
            if (role != null && remainder.isNotEmpty()) {
                return remainder to role
            }
        }

        // 3. 空格分隔的前缀词 (仅针对确凿无歧义的 CJK 关键词，防止误伤西文姓名如 Art Smith)
        val spaceMatch = SPACE_ROLE_PREFIX_REGEX.find(trimmed)
        if (spaceMatch != null) {
            val firstWord = spaceMatch.groupValues[1].trim()
            val remainder = spaceMatch.groupValues[2].trim()
            if (isUnambiguousCjkRolePrefix(firstWord)) {
                val role = mapRoleKeyword(firstWord)
                if (role != null && remainder.isNotEmpty()) {
                    return remainder to role
                }
            }
        }

        return trimmed to null
    }

    private fun stripSuffixRole(text: String): Pair<String, CreatorRole?> {
        val trimmed = text.trim()

        // 1. 括号修饰后缀: 久慈マサムネ（著）, Hisasi (イラスト), 某某 (译)
        val bracketMatch = BRACKETED_ROLE_SUFFIX_REGEX.find(trimmed)
        if (bracketMatch != null) {
            val candidateName = bracketMatch.groupValues[1].trim()
            val roleWord = bracketMatch.groupValues[2].trim()
            val role = mapRoleKeyword(roleWord)
            if (role != null && candidateName.isNotEmpty()) {
                return candidateName to role
            }
        }

        // 2. 空格修饰后缀: 久慈マサムネ 著, Hisasi イラスト, 张三 著, 李四 译
        val unbracketMatch = UNBRACKETED_ROLE_SUFFIX_REGEX.find(trimmed)
        if (unbracketMatch != null) {
            val candidateName = unbracketMatch.groupValues[1].trim()
            val roleWord = unbracketMatch.groupValues[2].trim()
            if (isUnambiguousRoleSuffix(roleWord)) {
                val role = mapRoleKeyword(roleWord)
                if (role != null && candidateName.isNotEmpty()) {
                    return candidateName to role
                }
            }
        }

        return trimmed to null
    }

    private fun stripNationalityQualifier(text: String): String {
        var current = text.trim()

        val prefixMatch = NATIONALITY_PREFIX_REGEX.find(current)
        if (prefixMatch != null) {
            current = prefixMatch.groupValues[2].trim()
        }

        val suffixMatch = NATIONALITY_SUFFIX_REGEX.find(current)
        if (suffixMatch != null) {
            current = suffixMatch.groupValues[1].trim()
        }

        return cleanText(current) ?: ""
    }

    private fun isUnambiguousCjkRolePrefix(word: String): Boolean {
        return when (word) {
            "著", "著者", "作者", "原作", "原案", "企画原案", "原著", "作画", "漫画", "插画", "插图",
            "绘", "画", "絵", "挿絵", "イラスト", "装丁", "装幀", "ブックデザイン",
            "角色原案", "人物原案", "キャラクター原案", "キャラ原案", "キャラクターデザイン",
            "翻译", "译者", "译", "訳", "翻訳", "訳者",
            "编者", "主编", "校对", "录入", "整理", "监修", "編集", "編者", "校正", "監修" -> true
            else -> false
        }
    }

    private fun isUnambiguousRoleSuffix(word: String): Boolean {
        val clean = word.lowercase()
        return when (clean) {
            "著", "著者", "作者", "文", "原作", "原著", "原案", "企画原案", "作画", "漫画", "插画", "插图", "挿絵",
            "绘", "画", "絵", "イラスト", "装帧", "装画", "装丁", "装幀", "ブックデザイン",
            "角色原案", "人物原案", "キャラクター原案", "キャラ原案", "キャラクターデザイン",
            "翻译", "译者", "译", "訳", "翻訳", "訳者",
            "编者", "主编", "编", "编辑", "校对", "整理", "录入", "监修", "編集", "編者", "校正" -> true
            else -> false
        }
    }

    fun mapRoleKeyword(raw: String): CreatorRole? {
        val clean = raw.trim().lowercase()
        return when (clean) {
            // 作者 / 著作者 / 原作者 (MARC: aut, cre, cmp, lyr)
            "aut", "author", "writer", "cre", "cmp", "lyr", "wat", "wpr",
            "著", "著者", "作者", "文", "原作", "原著", "原案", "企画原案", "作", "脚本", "シナリオ", "撰", "撰者", "著述",
            "story", "text", "novel", "novel by", "written by", "words by", "original story" -> CreatorRole.AUTHOR

            // 插画 / 画师 / 美术 (MARC: ill, art, clr, cov)
            "ill", "art", "artist", "illustrator", "illustration", "illustrations", "illustrated by",
            "clr", "colorist", "cov", "cover", "cover art", "cover artist", "cover designer",
            "插画", "插图", "绘", "画", "絵", "作画", "漫画", "イラスト", "イラストレーター", "挿絵",
            "装帧", "装画", "装丁", "装幀", "ブックデザイン", "book design",
            "角色原案", "人物原案", "キャラクター原案", "キャラ原案", "キャラクターデザイン",
            "图", "绘图", "插绘", "美工", "drawings", "art by" -> CreatorRole.ILLUSTRATOR

            // 翻译 / 译者 (MARC: trl, trans)
            "trl", "trans", "translator", "translation", "translated by",
            "翻译", "译者", "译", "訳", "翻訳", "訳者", "译作", "翻" -> CreatorRole.TRANSLATOR

            // 编者 / 主编 / 校对 / 整理 (MARC: edt, com)
            "edt", "editor", "edc", "pbd", "edited by", "com", "compiler",
            "编者", "主编", "编", "编辑", "校对", "整理", "录入", "监修", "总编", "选编", "编撰", "编集", "校订", "校勘",
            "編集", "編者", "校正", "監修" -> CreatorRole.EDITOR

            // 其他非作者条目（出版、后记、序言、制作等，MARC: aft, aui, pbl, pub, bkp, ctg, dsr, mrk, prt, ann, cmm, pfr）
            "aft", "aui", "pbl", "pub", "publisher", "bkp", "ctg", "dsr", "mrk", "prt", "ann", "cmm", "pfr", "prg",
            "出版社", "出版", "后记", "解说", "序言", "序", "跋", "制作", "排版", "出品", "策划", "发行" -> CreatorRole.OTHER_NON_AUTHOR

            else -> null
        }
    }

    private fun extractCalibreAuthors(jsonContent: String): List<String> {
        val results = mutableListOf<String>()
        val matches = CALIBRE_LINK_MAP_KEY_REGEX.findAll(jsonContent)
        for (match in matches) {
            val key = match.groupValues[1]
                .replace("""\"""", """"""")
                .replace("""\\""", """\""")
                .trim()
            val cleaned = cleanText(key)
            if (!cleaned.isNullOrBlank()) {
                results.add(cleaned)
            }
        }
        return results
    }

    // endregion

    // region 4. Pure Utilities

    private fun cleanText(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val unescaped = Parser.unescapeEntities(text, false)
        val withoutTags = unescaped.replace(Regex("<[^>]+>"), "")
        val singleSpaced = WHITESPACE_REGEX.replace(withoutTags, " ").trim()
        val stripped = LEADING_TRAILING_PUNCTUATION_REGEX.replace(singleSpaced, "").trim()
        return stripped.ifEmpty { null }
    }

    // endregion
}
