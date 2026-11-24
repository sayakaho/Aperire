package com.dollchestra.aperire.domain.book

enum class CoverSearchSource {
    Bangumi,
    GoogleBooks,
    BingImages
}

data class RemoteCoverCandidate(
    val id: String,
    val source: CoverSearchSource,
    val title: String,
    val subtitle: String? = null,
    val thumbnailUrl: String,
    val fullImageUrl: String,
    val referer: String? = null,
    val width: Int = 0,
    val height: Int = 0
)

/**
 * 面向轻小说与出版物的搜索词清洗与快捷词生成工具。
 * 去除汉化组/压制标签、文件后缀与冗余括号，并保留系列名与日文原名以提升 Bangumi 命中率。
 */
object CoverSearchQueryBuilder {

    private val FILE_EXTENSION_REGEX = Regex("\\.(epub|txt|mobi|azw3|azw|pdf)$", RegexOption.IGNORE_CASE)
    private val RELEASE_TAG_REGEX = Regex(
        "(\\[[^\\]]*]|【[^】]*】|「[^」]*」|\\((?:插图|台版|港版|日版|轻国|轻之国度|精校|全本|完结|修正|合集|web|epub|txt)[^)]*\\)|（(?:插图|台版|港版|日版|轻国|轻之国度|精校|全本|完结|修正|合集|web|epub|txt)[^）]*）)",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_VOLUME_REGEX = Regex(
        "(?:[\\s\\-–—_:：]*(?:第\\s*[0-9一二三四五六七八九十百千万两]+\\s*[卷册部话回]|[Vv]ol\\.?\\s*\\d+|#\\d+|\\d{1,3}))+$"
    )
    private val MULTI_SPACE_REGEX = Regex("\\s+")

    fun cleanTitle(raw: String): String {
        val stripped = raw
            .replace(FILE_EXTENSION_REGEX, "")
            .replace(RELEASE_TAG_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
        return stripped.ifEmpty { raw.trim() }
    }

    fun stripTrailingVolume(title: String): String {
        val base = title.replace(TRAILING_VOLUME_REGEX, "").trim()
        return if (base.length >= 2) base else ""
    }

    fun buildInitialQuery(book: Book): String {
        val cleanedTitle = cleanTitle(book.title)
        if (cleanedTitle.isNotEmpty()) return cleanedTitle
        val cleanedSeries = book.series?.let(::cleanTitle).orEmpty()
        if (cleanedSeries.isNotEmpty()) return cleanedSeries
        return book.originalTitle?.let(::cleanTitle).orEmpty()
    }

    fun buildSuggestedQueries(book: Book): List<String> {
        val suggestions = LinkedHashSet<String>()

        fun addIfValid(candidate: String?) {
            val normalized = candidate?.trim().orEmpty()
            if (normalized.length >= 2) {
                suggestions.add(normalized)
            }
        }

        val cleanedTitle = cleanTitle(book.title)
        addIfValid(cleanedTitle)

        val seriesBase = book.series?.let(::cleanTitle)
        addIfValid(seriesBase)

        val withoutVolume = stripTrailingVolume(cleanedTitle)
        addIfValid(withoutVolume)

        val cleanedOriginal = book.originalTitle?.let(::cleanTitle)
        addIfValid(cleanedOriginal)
        if (!cleanedOriginal.isNullOrEmpty()) {
            addIfValid(stripTrailingVolume(cleanedOriginal))
        }

        val author = book.author?.trim()?.takeIf { it.isNotEmpty() }
        if (author != null) {
            val baseForAuthor = seriesBase?.takeIf { it.isNotEmpty() }
                ?: withoutVolume.takeIf { it.isNotEmpty() }
                ?: cleanedTitle
            if (baseForAuthor.isNotEmpty()) {
                addIfValid("$baseForAuthor $author")
            }
        }

        val isbn = book.isbn?.replace("-", "")?.trim()?.takeIf { it.length == 10 || it.length == 13 }
        addIfValid(isbn)

        return suggestions.toList()
    }
}
