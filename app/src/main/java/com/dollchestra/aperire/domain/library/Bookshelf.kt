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

enum class BookshelfReadingStatusFilter {
    Reading,
    Unread,
    Finished
}

enum class BookshelfOriginFilter {
    Local,
    Cloud
}

data class BookshelfSearchFilter(
    val readingStatus: BookshelfReadingStatusFilter? = null,
    val format: BookFormat? = null,
    val origin: BookshelfOriginFilter? = null
) {
    val isActive: Boolean
        get() = readingStatus != null || format != null || origin != null

    fun toggleReadingStatus(status: BookshelfReadingStatusFilter): BookshelfSearchFilter =
        copy(readingStatus = if (readingStatus == status) null else status)

    fun toggleFormat(target: BookFormat): BookshelfSearchFilter =
        copy(format = if (format == target) null else target)

    fun toggleOrigin(target: BookshelfOriginFilter): BookshelfSearchFilter =
        copy(origin = if (origin == target) null else target)

    companion object {
        val EMPTY = BookshelfSearchFilter()
    }
}

enum class BookshelfSearchSuggestionKind {
    Author,
    Series
}

data class BookshelfSearchSuggestion(
    val kind: BookshelfSearchSuggestionKind,
    val value: String
)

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
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY
): Int {
    val terms = tokenizeSearchQuery(query, mergeCjkVariants)
    if (terms.isEmpty()) return 1
    return bookshelfSearchScore(terms, mergeCjkVariants, aliasIndex)
}

internal fun Book.bookshelfSearchScore(
    normalizedTerms: List<String>,
    mergeCjkVariants: Boolean = true,
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY
): Int {
    if (normalizedTerms.isEmpty()) return 1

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

fun Book.matchesBookshelfQuery(
    query: String,
    mergeCjkVariants: Boolean = true,
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY
): Boolean = bookshelfSearchScore(query, mergeCjkVariants, aliasIndex) > 0

fun Book.matchesSearchFilter(
    filter: BookshelfSearchFilter,
    progress: ReadingProgress?
): Boolean {
    if (!filter.isActive) return true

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
        val readPercent = (progress?.readProgressPercent ?: 0f).coerceIn(0f, 1f)
        val isFinished = readPercent >= COMPLETED_PROGRESS_THRESHOLD
        val hasStarted = progress != null && (
            readPercent > 0f ||
                progress.resumeChapterIndex > 0 ||
                progress.resumeCharOffset > 0
            ) || lastReadAt > 0L

        when (expectedStatus) {
            BookshelfReadingStatusFilter.Finished -> if (!isFinished) return false
            BookshelfReadingStatusFilter.Unread -> if (isFinished || hasStarted) return false
            BookshelfReadingStatusFilter.Reading -> if (isFinished || !hasStarted) return false
        }
    }

    return true
}

/**
 * 从当前已命中书目中提取高频匹配的作者与系列建议（排除已与当前输入完全等价的项）。
 */
fun buildBookshelfSearchSuggestions(
    matchedBooks: List<Book>,
    query: String,
    limit: Int = DEFAULT_SEARCH_SUGGESTION_LIMIT,
    mergeCjkVariants: Boolean = true,
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
    preferSimplifiedDisplay: Boolean = isDefaultLocaleSimplifiedChinese()
): List<BookshelfSearchSuggestion> {
    val terms = tokenizeSearchQuery(query, mergeCjkVariants)
    if (terms.isEmpty() || matchedBooks.isEmpty() || limit <= 0) return emptyList()
    val normalizedQuery = normalizeSearchField(query, mergeCjkVariants)

    val suggestions = mutableListOf<BookshelfSearchSuggestion>()
    val seen = HashSet<String>()

    fun collect(kind: BookshelfSearchSuggestionKind, rawValues: Sequence<String?>) {
        val scope = when (kind) {
            BookshelfSearchSuggestionKind.Author -> GroupAliasScope.Author
            BookshelfSearchSuggestionKind.Series -> GroupAliasScope.Series
        }
        val bucketValues = LinkedHashMap<String, MutableList<String>>()
        val canonicalOverrideByKey = HashMap<String, String>()
        for (raw in rawValues) {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) continue
            val identity = aliasIndex.resolveGroupIdentity(scope, trimmed, mergeCjkVariants)
            if (identity.key.isEmpty() || identity.key in seen) continue
            val searchVariants = aliasIndex.searchVariantsFor(scope, trimmed, mergeCjkVariants)
            if (searchVariants.any { it == normalizedQuery }) continue
            if (terms.any { term -> searchVariants.any { it.contains(term) } }) {
                bucketValues.getOrPut(identity.key) { mutableListOf() }.add(trimmed)
                identity.canonicalNameOverride?.let { canonicalOverrideByKey.putIfAbsent(identity.key, it) }
            }
        }
        bucketValues.entries
            .sortedByDescending { it.value.size }
            .forEach { (groupKey, values) ->
                if (suggestions.size >= limit) return
                seen.add(groupKey)
                val display = canonicalOverrideByKey[groupKey]
                    ?: resolveCanonicalGroupName(values, preferSimplifiedScript = preferSimplifiedDisplay)
                suggestions.add(BookshelfSearchSuggestion(kind, display))
            }
    }

    collect(BookshelfSearchSuggestionKind.Author, matchedBooks.asSequence().map { it.author })
    if (suggestions.size < limit) {
        collect(BookshelfSearchSuggestionKind.Series, matchedBooks.asSequence().map { it.series })
    }
    return suggestions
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
    Directory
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
 * 书架全局配置模型。
 */
@Serializable
data class BookshelfSettings(
    val viewMode: BookshelfViewMode = BookshelfViewMode.Grid,
    val groupBy: BookshelfGroupBy = BookshelfGroupBy.None,
    val coverOnly: Boolean = false,
    val directReading: Boolean = true,
    val skeuomorphicCover: Boolean = true,
    val showProgressIndicator: Boolean = true,
    val showCardShadow: Boolean = false,
    val gridColumns: Int = 0,
    val twoLineTitle: Boolean = false,
    val sortBy: BookshelfSortBy = BookshelfSortBy.DateAdded,
    val sortOrder: BookshelfSortOrder = BookshelfSortOrder.Descending,
    val showCategoryCount: Boolean = false,
    val mergeCjkVariants: Boolean = true,
    val groupAliasRules: List<GroupAliasRule> = emptyList()
) {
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
 * 书架界面渲染展示条目（单本书籍或聚合分组）。
 */
sealed interface BookshelfDisplayItem {
    val id: String

    data class SingleBook(val book: Book) : BookshelfDisplayItem {
        override val id: String = "book_${book.id}"
    }

    data class Group(val group: BookGroup) : BookshelfDisplayItem {
        override val id: String = "group_${group.type.name}_${group.key}"
    }
}

/**
 * 根据书架分组与排序设置构建最终展示条目列表。
 */
fun buildBookshelfDisplayItems(
    books: List<Book>,
    settings: BookshelfSettings,
    preferSimplifiedDisplay: Boolean = isDefaultLocaleSimplifiedChinese(),
    aliasIndex: GroupAliasIndex = GroupAliasIndex.build(settings.groupAliasRules, settings.mergeCjkVariants)
): List<BookshelfDisplayItem> {
    return when (settings.groupBy) {
        BookshelfGroupBy.None -> books.map { BookshelfDisplayItem.SingleBook(it) }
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
            val sortedGroups = sortBookGroups(groups, settings)
            sortedGroups.map { BookshelfDisplayItem.Group(it) } + noAuthor.map { BookshelfDisplayItem.SingleBook(it) }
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
            val sortedGroups = sortBookGroups(groups, settings)
            sortedGroups.map { BookshelfDisplayItem.Group(it) } + noSeries.map { BookshelfDisplayItem.SingleBook(it) }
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
            val sortedGroups = sortBookGroups(groups, settings)
            sortedGroups.map { BookshelfDisplayItem.Group(it) } + noDir.map { BookshelfDisplayItem.SingleBook(it) }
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
