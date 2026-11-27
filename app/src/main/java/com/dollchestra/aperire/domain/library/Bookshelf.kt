package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.extractOriginalDirectoryName
import com.dollchestra.aperire.domain.book.resolveImportOrigin
import kotlinx.serialization.Serializable
import java.text.Normalizer
import java.util.Locale

private val WHITESPACE_REGEX = Regex("\\s+")
private const val SCORE_TITLE_EXACT = 120
private const val SCORE_TITLE_PREFIX = 100
private const val SCORE_TITLE_CONTAINS = 80
private const val SCORE_SUBTITLE_OR_ORIGINAL = 65
private const val SCORE_CREATOR_OR_SERIES_PREFIX = 60
private const val SCORE_CREATOR_OR_SERIES = 50
private const val SCORE_EXTENDED_METADATA = 35
private const val SCORE_FILE_OR_SYSTEM = 20
private const val DEFAULT_RECENT_SEARCH_LIMIT = 6
private const val DEFAULT_SEARCH_SUGGESTION_LIMIT = 4
private const val DEFAULT_SCOPE_BROWSE_SUGGESTION_LIMIT = 8

enum class BookshelfSearchScope {
    Title,
    Author,
    Illustrator,
    Series,
    Subject
}

enum class BookshelfReadingStatusFilter {
    Reading,
    Unread,
    Finished;

    val ruleValue: String
        get() = name.lowercase(Locale.ROOT)

    companion object {
        fun fromRuleValue(raw: String): BookshelfReadingStatusFilter? {
            val cleaned = raw.trim().lowercase(Locale.ROOT)
            return entries.firstOrNull { it.ruleValue == cleaned }
        }
    }
}

fun Book.resolveReadingStatus(progress: ReadingProgress?): BookshelfReadingStatusFilter {
    val readPercent = (progress?.readProgressPercent ?: 0f).coerceIn(0f, 1f)
    if (readPercent >= COMPLETED_PROGRESS_THRESHOLD) return BookshelfReadingStatusFilter.Finished
    val hasStarted = progress != null && (
        readPercent > 0f ||
            progress.resumeChapterIndex > 0 ||
            progress.resumeCharOffset > 0
        ) || lastReadAt > 0L
    return if (hasStarted) BookshelfReadingStatusFilter.Reading else BookshelfReadingStatusFilter.Unread
}

enum class BookshelfOriginFilter {
    Local,
    Cloud
}

enum class BookshelfSearchSuggestionKind {
    Author,
    Illustrator,
    Series,
    Subject
}

data class BookshelfSearchSuggestion(
    val kind: BookshelfSearchSuggestionKind,
    val value: String
)

data class BookshelfSearchEntityFilter(
    val kind: BookshelfSearchSuggestionKind,
    val value: String
)

data class BookshelfSearchFilter(
    val scope: BookshelfSearchScope? = null,
    val entities: List<BookshelfSearchEntityFilter> = emptyList(),
    val readingStatus: BookshelfReadingStatusFilter? = null,
    val format: BookFormat? = null,
    val origin: BookshelfOriginFilter? = null
) {
    /** 仅统计会实际缩窄书库子集的筛选维度；单独切换搜索范围（无关键词）不触发过滤态。 */
    val hasFacetFilter: Boolean
        get() = entities.isNotEmpty() || readingStatus != null || format != null || origin != null

    val isActive: Boolean
        get() = scope != null || hasFacetFilter

    companion object {
        val EMPTY = BookshelfSearchFilter()
    }
}

/**
 * 执行 NFKC 归一化并转小写，按需叠加 CJK 异体字折叠以消除简繁与日文汉字差异。
 */
internal fun normalizeSearchText(
    text: String,
    mergeCjkVariants: Boolean = true
): String {
    if (text.isEmpty()) return ""
    val normalized = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
    return if (mergeCjkVariants) foldCjkVariants(normalized) else normalized
}

internal fun normalizeSearchField(
    text: String,
    mergeCjkVariants: Boolean = true
): String = collapseCjkAdjacentWhitespace(normalizeSearchText(text, mergeCjkVariants))

internal fun tokenizeSearchQuery(
    query: String,
    mergeCjkVariants: Boolean = true
): List<String> {
    val normalized = normalizeSearchText(query, mergeCjkVariants).trim()
    if (normalized.isEmpty()) return emptyList()
    return normalized.split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
}

/**
 * 计算书籍对搜索词的相关性得分（0 表示未命中，分值越高越靠前）。
 *
 * 按空白分词执行多词 AND 匹配（NFKC 归一化 + 忽略大小写 + 可选 CJK 异体字折叠 + L3 双向别名等价），
 * 覆盖书名、原名、副标题、作者、系列、译者、插画师、出版社、主题标签、ISBN、格式、目录与原始文件名。
 */
fun Book.bookshelfSearchScore(
    query: String,
    mergeCjkVariants: Boolean = true,
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
    scope: BookshelfSearchScope? = null
): Int {
    val terms = tokenizeSearchQuery(query, mergeCjkVariants)
    if (terms.isEmpty()) return 1
    return bookshelfSearchScore(terms, mergeCjkVariants, aliasIndex, scope)
}

internal fun Book.bookshelfSearchScore(
    normalizedTerms: List<String>,
    mergeCjkVariants: Boolean = true,
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
    scope: BookshelfSearchScope? = null
): Int {
    if (normalizedTerms.isEmpty()) return 1

    if (scope != null) {
        return scopedSearchScore(normalizedTerms, scope, mergeCjkVariants, aliasIndex)
    }

    val normTitle = normalizeSearchField(title, mergeCjkVariants)
    val normOriginalTitle = originalTitle?.let { normalizeSearchField(it, mergeCjkVariants) }
    val normSubtitle = subtitle?.let { normalizeSearchField(it, mergeCjkVariants) }
    val normAuthorVariants = author?.let { aliasIndex.searchVariantsFor(GroupAliasScope.Author, it, mergeCjkVariants) }.orEmpty()
    val normSeriesVariants = series?.let { aliasIndex.searchVariantsFor(GroupAliasScope.Series, it, mergeCjkVariants) }.orEmpty()
    val normTranslator = translator?.let { normalizeSearchField(it, mergeCjkVariants) }
    val normIllustrator = illustrator?.let { normalizeSearchField(it, mergeCjkVariants) }
    val normPublisher = publisher?.let { normalizeSearchField(it, mergeCjkVariants) }
    val normSubjects = subjects?.let { normalizeSearchField(it, mergeCjkVariants) }
    val normIsbn = isbn?.let { normalizeSearchText(it, mergeCjkVariants = false) }
    val normFormat = normalizeSearchText(format, mergeCjkVariants = false)
    val normFileName = normalizeSearchField(originalFileName, mergeCjkVariants)
    val normDirectory = extractOriginalDirectoryName()?.let { normalizeSearchField(it, mergeCjkVariants) }

    var totalScore = 0
    for (term in normalizedTerms) {
        val termScore = when {
            normTitle == term -> SCORE_TITLE_EXACT
            normTitle.startsWith(term) -> SCORE_TITLE_PREFIX
            normTitle.contains(term) -> SCORE_TITLE_CONTAINS
            normOriginalTitle?.contains(term) == true || normSubtitle?.contains(term) == true ->
                SCORE_SUBTITLE_OR_ORIGINAL
            normAuthorVariants.any { it.startsWith(term) } || normSeriesVariants.any { it.startsWith(term) } ->
                SCORE_CREATOR_OR_SERIES_PREFIX
            normAuthorVariants.any { it.contains(term) } || normSeriesVariants.any { it.contains(term) } ->
                SCORE_CREATOR_OR_SERIES
            normTranslator?.contains(term) == true ||
                normIllustrator?.contains(term) == true ||
                normPublisher?.contains(term) == true ||
                normSubjects?.contains(term) == true -> SCORE_EXTENDED_METADATA
            normFileName.contains(term) ||
                normDirectory?.contains(term) == true ||
                normIsbn?.contains(term) == true ||
                normFormat == term -> SCORE_FILE_OR_SYSTEM
            else -> return 0
        }
        totalScore += termScore
    }
    return totalScore
}

private fun Book.scopedSearchScore(
    normalizedTerms: List<String>,
    scope: BookshelfSearchScope,
    mergeCjkVariants: Boolean,
    aliasIndex: GroupAliasIndex
): Int {
    return when (scope) {
        BookshelfSearchScope.Title -> {
            val normTitle = normalizeSearchField(title, mergeCjkVariants)
            val normOriginalTitle = originalTitle?.let { normalizeSearchField(it, mergeCjkVariants) }
            val normSubtitle = subtitle?.let { normalizeSearchField(it, mergeCjkVariants) }
            scoreTerms(normalizedTerms) { term ->
                when {
                    normTitle == term -> SCORE_TITLE_EXACT
                    normTitle.startsWith(term) -> SCORE_TITLE_PREFIX
                    normTitle.contains(term) -> SCORE_TITLE_CONTAINS
                    normOriginalTitle == term || normSubtitle == term -> SCORE_TITLE_PREFIX
                    normOriginalTitle?.contains(term) == true || normSubtitle?.contains(term) == true ->
                        SCORE_SUBTITLE_OR_ORIGINAL
                    else -> 0
                }
            }
        }
        BookshelfSearchScope.Author -> {
            val variants = author
                ?.let { aliasIndex.searchVariantsFor(GroupAliasScope.Author, it, mergeCjkVariants) }
                .orEmpty()
            scoreCandidateVariants(normalizedTerms, variants)
        }
        BookshelfSearchScope.Illustrator -> {
            val raw = illustrator?.trim().orEmpty()
            if (raw.isEmpty()) return 0
            val candidates = buildList {
                add(normalizeSearchField(raw, mergeCjkVariants))
                parseBookSubjects(raw).forEach { part ->
                    val normalized = normalizeSearchField(part, mergeCjkVariants)
                    if (normalized.isNotEmpty()) add(normalized)
                }
            }.distinct()
            scoreCandidateVariants(normalizedTerms, candidates)
        }
        BookshelfSearchScope.Series -> {
            val variants = series
                ?.let { aliasIndex.searchVariantsFor(GroupAliasScope.Series, it, mergeCjkVariants) }
                .orEmpty()
            scoreCandidateVariants(normalizedTerms, variants)
        }
        BookshelfSearchScope.Subject -> {
            val candidates = parseBookSubjects(subjects)
                .map { normalizeSearchField(it, mergeCjkVariants) }
                .filter { it.isNotEmpty() }
            scoreCandidateVariants(normalizedTerms, candidates)
        }
    }
}

private fun scoreCandidateVariants(
    normalizedTerms: List<String>,
    candidates: List<String>
): Int {
    if (candidates.isEmpty()) return 0
    return scoreTerms(normalizedTerms) { term ->
        when {
            candidates.any { it == term } -> SCORE_TITLE_EXACT
            candidates.any { it.startsWith(term) } -> SCORE_TITLE_PREFIX
            candidates.any { it.contains(term) } -> SCORE_TITLE_CONTAINS
            else -> 0
        }
    }
}

private inline fun scoreTerms(
    normalizedTerms: List<String>,
    scoreOf: (String) -> Int
): Int {
    var total = 0
    for (term in normalizedTerms) {
        val score = scoreOf(term)
        if (score <= 0) return 0
        total += score
    }
    return total
}

fun Book.matchesBookshelfQuery(
    query: String,
    mergeCjkVariants: Boolean = true,
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
    scope: BookshelfSearchScope? = null
): Boolean = bookshelfSearchScore(query, mergeCjkVariants, aliasIndex, scope) > 0

fun Book.matchesSearchFilter(
    filter: BookshelfSearchFilter,
    progress: ReadingProgress?,
    mergeCjkVariants: Boolean = true,
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
    resolvedReadingStatus: BookshelfReadingStatusFilter? = null
): Boolean {
    if (!filter.hasFacetFilter) return true

    for (entity in filter.entities) {
        if (!matchesEntityFilter(entity, mergeCjkVariants, aliasIndex)) return false
    }

    filter.format?.let { expectedFormat ->
        if (BookFormat.fromExtension(format) != expectedFormat) return false
    }

    filter.origin?.let { expectedOrigin ->
        val isCloud = resolveImportOrigin().isCloud
        when (expectedOrigin) {
            BookshelfOriginFilter.Local -> if (isCloud) return false
            BookshelfOriginFilter.Cloud -> if (!isCloud) return false
        }
    }

    filter.readingStatus?.let { expectedStatus ->
        val actualStatus = resolvedReadingStatus ?: resolveReadingStatus(progress)
        if (actualStatus != expectedStatus) return false
    }

    return true
}

private fun Book.matchesEntityFilter(
    entity: BookshelfSearchEntityFilter,
    mergeCjkVariants: Boolean,
    aliasIndex: GroupAliasIndex
): Boolean {
    val targetKey = resolveEntityFilterKey(entity, mergeCjkVariants, aliasIndex)
    if (targetKey.isEmpty()) return true
    return when (entity.kind) {
        BookshelfSearchSuggestionKind.Author -> {
            val raw = author?.trim().orEmpty()
            raw.isNotEmpty() && aliasIndex.resolveGroupIdentity(GroupAliasScope.Author, raw, mergeCjkVariants).key == targetKey
        }
        BookshelfSearchSuggestionKind.Series -> {
            val raw = series?.trim().orEmpty()
            raw.isNotEmpty() && aliasIndex.resolveGroupIdentity(GroupAliasScope.Series, raw, mergeCjkVariants).key == targetKey
        }
        BookshelfSearchSuggestionKind.Illustrator -> {
            val raw = illustrator?.trim().orEmpty()
            if (raw.isEmpty()) return false
            normalizeSearchField(raw, mergeCjkVariants) == targetKey ||
                parseBookSubjects(raw).any { normalizeSearchField(it, mergeCjkVariants) == targetKey }
        }
        BookshelfSearchSuggestionKind.Subject -> {
            parseBookSubjects(subjects).any { normalizeSearchField(it, mergeCjkVariants) == targetKey }
        }
    }
}

private fun resolveEntityFilterKey(
    entity: BookshelfSearchEntityFilter,
    mergeCjkVariants: Boolean,
    aliasIndex: GroupAliasIndex
): String {
    val trimmed = entity.value.trim()
    if (trimmed.isEmpty()) return ""
    return when (entity.kind) {
        BookshelfSearchSuggestionKind.Author ->
            aliasIndex.resolveGroupIdentity(GroupAliasScope.Author, trimmed, mergeCjkVariants).key
        BookshelfSearchSuggestionKind.Series ->
            aliasIndex.resolveGroupIdentity(GroupAliasScope.Series, trimmed, mergeCjkVariants).key
        BookshelfSearchSuggestionKind.Illustrator,
        BookshelfSearchSuggestionKind.Subject ->
            normalizeSearchField(trimmed, mergeCjkVariants)
    }
}

/**
 * 向筛选条件中追加或替换具名实体。
 * 单值维度（作者、系列）替换旧值以避免恒空交集；多值维度（标签、插画）支持 AND 叠加并按归一化键去重。
 */
fun BookshelfSearchFilter.withEntityFilter(
    entity: BookshelfSearchEntityFilter,
    mergeCjkVariants: Boolean = true,
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY
): BookshelfSearchFilter {
    val cleaned = entity.value.trim()
    if (cleaned.isEmpty()) return this
    val normalizedEntity = entity.copy(value = cleaned)
    val targetKey = resolveEntityFilterKey(normalizedEntity, mergeCjkVariants, aliasIndex)
    if (targetKey.isEmpty()) return this

    val isSingleValueKind = normalizedEntity.kind == BookshelfSearchSuggestionKind.Author ||
        normalizedEntity.kind == BookshelfSearchSuggestionKind.Series
    val updated = buildList {
        var replaced = false
        for (existing in entities) {
            val existingKey = resolveEntityFilterKey(existing, mergeCjkVariants, aliasIndex)
            val sameIdentity = existing.kind == normalizedEntity.kind && existingKey == targetKey
            val sameSingleKind = isSingleValueKind && existing.kind == normalizedEntity.kind
            if (sameIdentity || sameSingleKind) {
                if (!replaced) {
                    add(normalizedEntity)
                    replaced = true
                }
            } else {
                add(existing)
            }
        }
        if (!replaced) add(normalizedEntity)
    }
    return copy(entities = updated)
}

fun BookshelfSearchFilter.withoutEntityFilter(
    entity: BookshelfSearchEntityFilter,
    mergeCjkVariants: Boolean = true,
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY
): BookshelfSearchFilter {
    val targetKey = resolveEntityFilterKey(entity, mergeCjkVariants, aliasIndex)
    val updated = entities.filterNot { existing ->
        existing.kind == entity.kind &&
            resolveEntityFilterKey(existing, mergeCjkVariants, aliasIndex) == targetKey
    }
    return if (updated.size == entities.size) this else copy(entities = updated)
}

/**
 * 提取搜索候选实体：
 * - 输入非空时，从已命中书目中提取匹配的作者、系列、标签与插画师建议（受 [scope] 约束，排除与当前输入完全等价或已锁定的项）；
 * - 输入为空且 [scope] 指定了实体维度（作者/插画/系列/标签）时，返回该维度的高频浏览候选（排除已锁定项）。
 */
fun buildBookshelfSearchSuggestions(
    matchedBooks: List<Book>,
    query: String,
    limit: Int? = null,
    mergeCjkVariants: Boolean = true,
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
    preferSimplifiedDisplay: Boolean = isDefaultLocaleSimplifiedChinese(),
    scope: BookshelfSearchScope? = null,
    excludedEntities: List<BookshelfSearchEntityFilter> = emptyList()
): List<BookshelfSearchSuggestion> {
    if (matchedBooks.isEmpty()) return emptyList()
    val terms = tokenizeSearchQuery(query, mergeCjkVariants)
    val isBrowseMode = terms.isEmpty()
    val effectiveLimit = limit ?: if (isBrowseMode) {
        DEFAULT_SCOPE_BROWSE_SUGGESTION_LIMIT
    } else {
        DEFAULT_SEARCH_SUGGESTION_LIMIT
    }
    if (effectiveLimit <= 0) return emptyList()

    val targetKinds = when (scope) {
        null -> if (isBrowseMode) emptyList() else listOf(
            BookshelfSearchSuggestionKind.Author,
            BookshelfSearchSuggestionKind.Series,
            BookshelfSearchSuggestionKind.Subject,
            BookshelfSearchSuggestionKind.Illustrator
        )
        BookshelfSearchScope.Title -> emptyList()
        BookshelfSearchScope.Author -> listOf(BookshelfSearchSuggestionKind.Author)
        BookshelfSearchScope.Illustrator -> listOf(BookshelfSearchSuggestionKind.Illustrator)
        BookshelfSearchScope.Series -> listOf(BookshelfSearchSuggestionKind.Series)
        BookshelfSearchScope.Subject -> listOf(BookshelfSearchSuggestionKind.Subject)
    }
    if (targetKinds.isEmpty()) return emptyList()

    val normalizedQuery = normalizeSearchField(query, mergeCjkVariants)
    val suggestions = mutableListOf<BookshelfSearchSuggestion>()
    val seenKeys = HashSet<String>()
    val excludedByKind: Map<BookshelfSearchSuggestionKind, Set<String>> =
        if (excludedEntities.isEmpty()) {
            emptyMap()
        } else {
            excludedEntities.groupBy(
                keySelector = { it.kind },
                valueTransform = { resolveEntityFilterKey(it, mergeCjkVariants, aliasIndex) }
            ).mapValues { (_, keys) -> keys.filterTo(HashSet()) { it.isNotEmpty() } }
        }

    fun collectAliasScoped(kind: BookshelfSearchSuggestionKind, aliasScope: GroupAliasScope, rawValues: Sequence<String?>) {
        val excludedKeys = excludedByKind[kind].orEmpty()
        val bucketValues = LinkedHashMap<String, MutableList<String>>()
        val canonicalOverrideByKey = HashMap<String, String>()
        for (raw in rawValues) {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) continue
            val identity = aliasIndex.resolveGroupIdentity(aliasScope, trimmed, mergeCjkVariants)
            if (identity.key.isEmpty() || identity.key in seenKeys || identity.key in excludedKeys) continue
            val searchVariants = aliasIndex.searchVariantsFor(aliasScope, trimmed, mergeCjkVariants)
            if (!isBrowseMode) {
                if (searchVariants.any { it == normalizedQuery }) continue
                if (terms.none { term -> searchVariants.any { it.contains(term) } }) continue
            }
            bucketValues.getOrPut(identity.key) { mutableListOf() }.add(trimmed)
            identity.canonicalNameOverride?.let { canonicalOverrideByKey.putIfAbsent(identity.key, it) }
        }
        bucketValues.entries
            .sortedByDescending { it.value.size }
            .forEach { (groupKey, values) ->
                if (suggestions.size >= effectiveLimit) return
                seenKeys.add(groupKey)
                val display = canonicalOverrideByKey[groupKey]
                    ?: resolveCanonicalGroupName(values, preferSimplifiedScript = preferSimplifiedDisplay)
                suggestions.add(BookshelfSearchSuggestion(kind, display))
            }
    }

    fun collectPlainValues(kind: BookshelfSearchSuggestionKind, rawValues: Sequence<String>) {
        val excludedKeys = excludedByKind[kind].orEmpty()
        val bucketValues = LinkedHashMap<String, MutableList<String>>()
        for (raw in rawValues) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) continue
            val key = normalizeSearchField(trimmed, mergeCjkVariants)
            if (key.isEmpty() || key in seenKeys || key in excludedKeys) continue
            if (!isBrowseMode) {
                if (key == normalizedQuery) continue
                if (terms.none { term -> key.contains(term) }) continue
            }
            bucketValues.getOrPut(key) { mutableListOf() }.add(trimmed)
        }
        bucketValues.entries
            .sortedByDescending { it.value.size }
            .forEach { (key, values) ->
                if (suggestions.size >= effectiveLimit) return
                seenKeys.add(key)
                val display = resolveCanonicalGroupName(values, preferSimplifiedScript = preferSimplifiedDisplay)
                suggestions.add(BookshelfSearchSuggestion(kind, display))
            }
    }

    for (kind in targetKinds) {
        if (suggestions.size >= effectiveLimit) break
        when (kind) {
            BookshelfSearchSuggestionKind.Author -> collectAliasScoped(
                kind = kind,
                aliasScope = GroupAliasScope.Author,
                rawValues = matchedBooks.asSequence().map { it.author }
            )
            BookshelfSearchSuggestionKind.Series -> collectAliasScoped(
                kind = kind,
                aliasScope = GroupAliasScope.Series,
                rawValues = matchedBooks.asSequence().map { it.series }
            )
            BookshelfSearchSuggestionKind.Subject -> collectPlainValues(
                kind = kind,
                rawValues = matchedBooks.asSequence().flatMap { parseBookSubjects(it.subjects).asSequence() }
            )
            BookshelfSearchSuggestionKind.Illustrator -> collectPlainValues(
                kind = kind,
                rawValues = matchedBooks.asSequence().flatMap { parseBookSubjects(it.illustrator).asSequence() }
            )
        }
    }
    return suggestions
}

/**
 * 推导书库中可供筛选的搜索范围列表：书名始终可用，其余元数据维度仅在书库存在非空值时露出。
 */
fun resolveAvailableSearchScopes(books: List<Book>): List<BookshelfSearchScope> {
    var hasAuthor = false
    var hasIllustrator = false
    var hasSeries = false
    var hasSubject = false
    for (book in books) {
        if (!hasAuthor && !book.author.isNullOrBlank()) hasAuthor = true
        if (!hasIllustrator && !book.illustrator.isNullOrBlank()) hasIllustrator = true
        if (!hasSeries && !book.series.isNullOrBlank()) hasSeries = true
        if (!hasSubject && parseBookSubjects(book.subjects).isNotEmpty()) hasSubject = true
        if (hasAuthor && hasIllustrator && hasSeries && hasSubject) break
    }
    return buildList {
        add(BookshelfSearchScope.Title)
        if (hasAuthor) add(BookshelfSearchScope.Author)
        if (hasIllustrator) add(BookshelfSearchScope.Illustrator)
        if (hasSeries) add(BookshelfSearchScope.Series)
        if (hasSubject) add(BookshelfSearchScope.Subject)
    }
}

fun appendRecentSearchQuery(
    history: List<String>,
    rawQuery: String,
    maxSize: Int = DEFAULT_RECENT_SEARCH_LIMIT
): List<String> {
    val cleaned = rawQuery.trim().replace(WHITESPACE_REGEX, " ")
    if (cleaned.isEmpty() || maxSize <= 0) return history
    val targetNorm = normalizeSearchText(cleaned)
    val filtered = history.filterNot { normalizeSearchText(it) == targetNorm }
    return (listOf(cleaned) + filtered).take(maxSize)
}

/**
 * 自定义分类实体。
 */
data class Category(
    val id: Long = 0,
    val name: String,
    val displayOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val autoRule: CategoryAutoRule? = null
) {
    val hasActiveAutoRule: Boolean
        get() = autoRule?.isActive == true

    companion object {
        fun sanitizeName(raw: String): String =
            raw.replace("\n", "").replace("\r", "").trim()
    }
}

/**
 * 书籍与自定义书架分类之间的领域绑定关系。
 */
data class BookCategoryBinding(
    val bookId: Long,
    val categoryId: Long
)

/**
 * 书架顶部分类过滤胶囊密封类型体系。
 */
sealed interface BookshelfCategory {
    val key: String

    data object All : BookshelfCategory {
        override val key: String = "all"
    }

    data class Custom(
        val id: Long,
        val name: String
    ) : BookshelfCategory {
        override val key: String = "$PREFIX$id"

        companion object {
            const val PREFIX = "custom:"
        }
    }

    companion object {
        val BUILT_IN: List<BookshelfCategory> = listOf(All)
    }
}

/**
 * 书架视图分组模式。
 */
@Serializable
enum class BookshelfGroupBy {
    None,
    Author,
    Series,
    Directory;

    fun availableSubGroups(): List<BookshelfGroupBy> {
        if (this == None) return emptyList()
        return entries.filter { it != this }
    }
}

/**
 * 二级分组在一级分组内的呈现方式。
 */
@Serializable
enum class BookshelfSubGroupStyle {
    Section,
    Folder
}

fun sanitizeSubGroupBy(primary: BookshelfGroupBy, sub: BookshelfGroupBy): BookshelfGroupBy {
    return if (primary == BookshelfGroupBy.None || sub == primary) BookshelfGroupBy.None else sub
}

/**
 * 书架视图展示模式。
 */
@Serializable
enum class BookshelfViewMode {
    Grid,
    List
}

/**
 * 书架网格卡片标题区展示方式。
 */
@Serializable
enum class BookshelfGridTitleDisplay {
    CoverOnly,
    SingleLine,
    TwoLines
}

/**
 * 默认排序依据。
 */
@Serializable
enum class BookshelfSortBy {
    Title,
    Author,
    Series,
    DateAdded,
    PublishDate
}

/**
 * 排序升降序。
 */
@Serializable
enum class BookshelfSortOrder {
    Descending,
    Ascending
}

/**
 * 单个书架分类独立记忆的视图与排序配置。
 */
@Serializable
data class BookshelfCategoryViewConfig(
    val viewMode: BookshelfViewMode = BookshelfViewMode.Grid,
    val groupBy: BookshelfGroupBy = BookshelfGroupBy.None,
    val subGroupBy: BookshelfGroupBy = BookshelfGroupBy.None,
    val subGroupStyle: BookshelfSubGroupStyle = BookshelfSubGroupStyle.Section,
    val sortBy: BookshelfSortBy = BookshelfSortBy.DateAdded,
    val sortOrder: BookshelfSortOrder = BookshelfSortOrder.Descending
) {
    val effectiveSubGroupBy: BookshelfGroupBy
        get() = sanitizeSubGroupBy(groupBy, subGroupBy)
}

/**
 * 书架全局配置模型。
 */
@Serializable
data class BookshelfSettings(
    val viewMode: BookshelfViewMode = BookshelfViewMode.Grid,
    val groupBy: BookshelfGroupBy = BookshelfGroupBy.None,
    val subGroupBy: BookshelfGroupBy = BookshelfGroupBy.None,
    val subGroupStyle: BookshelfSubGroupStyle = BookshelfSubGroupStyle.Section,
    val gridTitleDisplay: BookshelfGridTitleDisplay = BookshelfGridTitleDisplay.SingleLine,
    val directReading: Boolean = true,
    val resumeReaderOnLaunch: Boolean = false,
    val skeuomorphicCover: Boolean = true,
    val showProgressIndicator: Boolean = true,
    val gridColumns: Int = 0,
    val sortBy: BookshelfSortBy = BookshelfSortBy.DateAdded,
    val sortOrder: BookshelfSortOrder = BookshelfSortOrder.Descending,
    val showCategoryCount: Boolean = false,
    val rememberCategoryView: Boolean = false,
    val categoryViewConfigs: Map<String, BookshelfCategoryViewConfig> = emptyMap(),
    val groupAliasRules: List<GroupAliasRule> = emptyList()
) {
    val effectiveSubGroupBy: BookshelfGroupBy
        get() = sanitizeSubGroupBy(groupBy, subGroupBy)

    fun currentViewConfig(): BookshelfCategoryViewConfig = BookshelfCategoryViewConfig(
        viewMode = viewMode,
        groupBy = groupBy,
        subGroupBy = effectiveSubGroupBy,
        subGroupStyle = subGroupStyle,
        sortBy = sortBy,
        sortOrder = sortOrder
    )

    /**
     * 解析指定分类当前实际生效的配置：开启按分类记忆且命中该分类记录时应用覆盖，否则沿用全局配置。
     */
    fun resolveForCategory(category: BookshelfCategory): BookshelfSettings {
        if (!rememberCategoryView) return this
        val override = categoryViewConfigs[category.key] ?: return this
        return copy(
            viewMode = override.viewMode,
            groupBy = override.groupBy,
            subGroupBy = override.effectiveSubGroupBy,
            subGroupStyle = override.subGroupStyle,
            sortBy = override.sortBy,
            sortOrder = override.sortOrder
        )
    }

    companion object {
        val DEFAULT = BookshelfSettings()
        const val MIN_GRID_COLUMNS = 2
        const val MAX_GRID_COLUMNS = 6
    }
}

/**
 * 书架书籍分组实体。
 *
 * [key] 为归一化后的稳定分组标识（用于列表项 key 与钻取状态锚定）；
 * [name] 始终取自组内书籍的真实原始写法，绝不直接暴露折叠键。
 */
data class BookGroup(
    val type: BookshelfGroupBy,
    val name: String,
    val books: List<Book>,
    val key: String = name
) {
    val bookCount: Int get() = books.size
}

/**
 * 书架界面渲染展示条目（单本书籍、聚合分组或分区标题）。
 */
sealed interface BookshelfDisplayItem {
    val id: String

    data class SingleBook(val book: Book) : BookshelfDisplayItem {
        override val id: String = "book_${book.id}"
    }

    data class Group(val group: BookGroup) : BookshelfDisplayItem {
        override val id: String = "group_${group.type.name}_${group.key}"
    }

    /** [title] 为 `null` 时表示当前二级维度下的未分组/独立作品区，由 UI 层按维度解析本地化标题。 */
    data class SectionHeader(
        val key: String,
        val subGroupType: BookshelfGroupBy,
        val title: String?,
        val bookCount: Int,
        val group: BookGroup? = null
    ) : BookshelfDisplayItem {
        override val id: String = "section_$key"
    }
}

/**
 * 根据书架分组与排序设置构建最终展示条目列表。
 *
 * [unwrapSingleBookGroups] 为 `true` 时，仅命中单本书的分组自动解包为单书卡片，避免搜索结果出现单本文件夹；
 * [relevanceScores] 非空时，按条目最高相关性得分降序重排（同分保持分组与书架原有顺序）。
 */
fun buildBookshelfDisplayItems(
    books: List<Book>,
    settings: BookshelfSettings,
    preferSimplifiedDisplay: Boolean = isDefaultLocaleSimplifiedChinese(),
    aliasIndex: GroupAliasIndex = GroupAliasIndex.build(settings.groupAliasRules),
    unwrapSingleBookGroups: Boolean = false,
    relevanceScores: Map<Long, Int> = emptyMap()
): List<BookshelfDisplayItem> {
    if (settings.groupBy == BookshelfGroupBy.None) {
        return books.map { BookshelfDisplayItem.SingleBook(it) }
    }

    val (rawGroups, ungroupedBooks) = when (settings.groupBy) {
        BookshelfGroupBy.None -> emptyList<BookGroup>() to books
        BookshelfGroupBy.Author -> {
            val (withAuthor, noAuthor) = books.partition { !it.author.isNullOrBlank() }
            val canonicalOverrides = HashMap<String, String>()
            val groups = withAuthor.groupBy { book ->
                val identity = aliasIndex.resolveGroupIdentity(GroupAliasScope.Author, book.author!!)
                identity.canonicalNameOverride?.let { canonicalOverrides.putIfAbsent(identity.key, it) }
                identity.key
            }.map { (groupKey, groupBooks) ->
                val displayName = canonicalOverrides[groupKey] ?: resolveCanonicalGroupName(
                    rawValues = groupBooks.mapNotNull { it.author },
                    preferSimplifiedScript = preferSimplifiedDisplay
                )
                BookGroup(
                    type = BookshelfGroupBy.Author,
                    name = displayName,
                    books = groupBooks,
                    key = groupKey
                )
            }
            groups to noAuthor
        }
        BookshelfGroupBy.Series -> {
            val (withSeries, noSeries) = books.partition { !it.series.isNullOrBlank() }
            val canonicalOverrides = HashMap<String, String>()
            val groups = withSeries.groupBy { book ->
                val identity = aliasIndex.resolveGroupIdentity(GroupAliasScope.Series, book.series!!)
                identity.canonicalNameOverride?.let { canonicalOverrides.putIfAbsent(identity.key, it) }
                identity.key
            }.map { (groupKey, groupBooks) ->
                val sortedSeriesBooks = groupBooks.sortedWith(
                    compareBy<Book, Float?>(nullsLast()) { it.seriesPosition }
                        .thenBy { it.createdAt }
                )
                val displayName = canonicalOverrides[groupKey] ?: resolveCanonicalGroupName(
                    rawValues = sortedSeriesBooks.mapNotNull { it.series },
                    preferSimplifiedScript = preferSimplifiedDisplay
                )
                BookGroup(
                    type = BookshelfGroupBy.Series,
                    name = displayName,
                    books = sortedSeriesBooks,
                    key = groupKey
                )
            }
            groups to noSeries
        }
        BookshelfGroupBy.Directory -> {
            val (withDir, noDir) = books.partition { !it.extractOriginalDirectoryName().isNullOrBlank() }
            val groups = withDir.groupBy { it.extractOriginalDirectoryName()!!.trim() }.map { (dir, groupBooks) ->
                BookGroup(
                    type = BookshelfGroupBy.Directory,
                    name = dir,
                    books = groupBooks,
                    key = dir
                )
            }
            groups to noDir
        }
    }

    val (keptGroups, singleBooks) = if (unwrapSingleBookGroups) {
        val (multiGroups, soloGroups) = rawGroups.partition { it.books.size >= 2 }
        if (soloGroups.isEmpty()) {
            multiGroups to ungroupedBooks
        } else {
            val orderIndex = HashMap<Long, Int>(books.size)
            books.forEachIndexed { index, book -> orderIndex[book.id] = index }
            val mergedSingles = (soloGroups.map { it.books.first() } + ungroupedBooks)
                .sortedBy { orderIndex[it.id] ?: Int.MAX_VALUE }
            multiGroups to mergedSingles
        }
    } else {
        rawGroups to ungroupedBooks
    }

    val sortedGroups = sortBookGroups(keptGroups, settings)
    val baseItems: List<BookshelfDisplayItem> =
        sortedGroups.map { BookshelfDisplayItem.Group(it) } +
            singleBooks.map { BookshelfDisplayItem.SingleBook(it) }

    if (relevanceScores.isEmpty()) return baseItems

    return baseItems.sortedByDescending { item ->
        when (item) {
            is BookshelfDisplayItem.SingleBook -> relevanceScores[item.book.id] ?: 0
            is BookshelfDisplayItem.Group -> item.group.books.maxOfOrNull { relevanceScores[it.id] ?: 0 } ?: 0
            is BookshelfDisplayItem.SectionHeader -> 0
        }
    }
}

/**
 * 在一级分组内按 [BookshelfSettings.effectiveSubGroupBy] 与 [BookshelfSettings.subGroupStyle] 构建二级展示条目。
 *
 * 仅含单本书的二级组自动解包为单书，避免文件夹套娃；分区模式下若不存在任何多书二级组则直接退化为平铺。
 */
fun buildSubGroupDisplayItems(
    parentGroup: BookGroup,
    settings: BookshelfSettings,
    preferSimplifiedDisplay: Boolean = isDefaultLocaleSimplifiedChinese(),
    aliasIndex: GroupAliasIndex = GroupAliasIndex.build(settings.groupAliasRules)
): List<BookshelfDisplayItem> {
    val effectiveSubGroupBy = sanitizeSubGroupBy(parentGroup.type, settings.subGroupBy)
    if (effectiveSubGroupBy == BookshelfGroupBy.None) {
        return parentGroup.books.map { BookshelfDisplayItem.SingleBook(it) }
    }

    val nestedItems = buildBookshelfDisplayItems(
        books = parentGroup.books,
        settings = settings.copy(
            groupBy = effectiveSubGroupBy,
            subGroupBy = BookshelfGroupBy.None
        ),
        preferSimplifiedDisplay = preferSimplifiedDisplay,
        aliasIndex = aliasIndex,
        unwrapSingleBookGroups = true
    )

    if (settings.subGroupStyle == BookshelfSubGroupStyle.Folder) {
        return nestedItems
    }

    val subGroups = nestedItems.filterIsInstance<BookshelfDisplayItem.Group>().map { it.group }
    if (subGroups.isEmpty()) {
        return parentGroup.books.map { BookshelfDisplayItem.SingleBook(it) }
    }
    val looseBooks = nestedItems.filterIsInstance<BookshelfDisplayItem.SingleBook>().map { it.book }

    return buildList(subGroups.size + parentGroup.books.size + 1) {
        for (subGroup in subGroups) {
            add(
                BookshelfDisplayItem.SectionHeader(
                    key = "${subGroup.type.name}_${subGroup.key}",
                    subGroupType = effectiveSubGroupBy,
                    title = subGroup.name,
                    bookCount = subGroup.bookCount,
                    group = subGroup
                )
            )
            subGroup.books.forEach { add(BookshelfDisplayItem.SingleBook(it)) }
        }
        if (looseBooks.isNotEmpty()) {
            add(
                BookshelfDisplayItem.SectionHeader(
                    key = "${effectiveSubGroupBy.name}_ungrouped",
                    subGroupType = effectiveSubGroupBy,
                    title = null,
                    bookCount = looseBooks.size,
                    group = null
                )
            )
            looseBooks.forEach { add(BookshelfDisplayItem.SingleBook(it)) }
        }
    }
}

private fun sortBookGroups(
    groups: List<BookGroup>,
    settings: BookshelfSettings
): List<BookGroup> {
    val comparator: Comparator<BookGroup> = when (settings.sortBy) {
        BookshelfSortBy.Title -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        BookshelfSortBy.Author -> compareBy(String.CASE_INSENSITIVE_ORDER) { group ->
            if (group.type == BookshelfGroupBy.Author) group.name else group.books.firstOrNull()?.author.orEmpty()
        }
        BookshelfSortBy.Series -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        BookshelfSortBy.DateAdded -> compareBy { it.books.maxOfOrNull { b -> b.createdAt } ?: 0L }
        BookshelfSortBy.PublishDate -> compareBy(nullsLast()) { it.books.maxOfOrNull { b -> b.publishDate.orEmpty() } }
    }
    return if (settings.sortOrder == BookshelfSortOrder.Descending) {
        groups.sortedWith(comparator.reversed())
    } else {
        groups.sortedWith(comparator)
    }
}

/**
 * 存量书籍物理探针巡检与原位自愈结果。
 */
data class BookshelfInspectionResult(
    val totalChecked: Int = 0,
    val healedCount: Int = 0,
    val missingCount: Int = 0,
    val missingBookIds: List<Long> = emptyList()
)

/**
 * 云端同步操作结果状态。
 */
sealed interface CloudSyncOutcome {
    data object Skipped : CloudSyncOutcome
    data object Success : CloudSyncOutcome
    data class Failed(val message: String?) : CloudSyncOutcome
}

/**
 * 书架同步任务聚合概要。
 */
data class BookshelfRefreshSummary(
    val inspection: BookshelfInspectionResult = BookshelfInspectionResult(),
    val cloudSyncOutcome: CloudSyncOutcome = CloudSyncOutcome.Skipped,
    val silent: Boolean = false
)
