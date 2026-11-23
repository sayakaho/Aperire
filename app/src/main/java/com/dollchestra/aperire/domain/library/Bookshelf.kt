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
 * 执行 NFKC 归一化并转小写，消除全半角空格、全角字母数字及兼容变体差异。
 */
internal fun normalizeSearchText(text: String): String {
    if (text.isEmpty()) return ""
    return Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
}

internal fun tokenizeSearchQuery(query: String): List<String> {
    val normalized = normalizeSearchText(query).trim()
    if (normalized.isEmpty()) return emptyList()
    return normalized.split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
}

/**
 * 计算书籍对搜索词的相关性得分（0 表示未命中，分值越高越靠前）。
 *
 * 按空白分词执行多词 AND 匹配（NFKC 归一化 + 忽略大小写），覆盖书名、原名、副标题、
 * 作者、系列、译者、插画师、出版社、主题标签、ISBN、格式、目录与原始文件名。
 */
fun Book.bookshelfSearchScore(query: String): Int {
    val terms = tokenizeSearchQuery(query)
    if (terms.isEmpty()) return 1
    return bookshelfSearchScore(terms)
}

internal fun Book.bookshelfSearchScore(normalizedTerms: List<String>): Int {
    if (normalizedTerms.isEmpty()) return 1

    val normTitle = normalizeSearchText(title)
    val normOriginalTitle = originalTitle?.let(::normalizeSearchText)
    val normSubtitle = subtitle?.let(::normalizeSearchText)
    val normAuthor = author?.let(::normalizeSearchText)
    val normSeries = series?.let(::normalizeSearchText)
    val normTranslator = translator?.let(::normalizeSearchText)
    val normIllustrator = illustrator?.let(::normalizeSearchText)
    val normPublisher = publisher?.let(::normalizeSearchText)
    val normSubjects = subjects?.let(::normalizeSearchText)
    val normIsbn = isbn?.let(::normalizeSearchText)
    val normFormat = normalizeSearchText(format)
    val normFileName = normalizeSearchText(originalFileName)
    val normDirectory = extractOriginalDirectoryName()?.let(::normalizeSearchText)

    var totalScore = 0
    for (term in normalizedTerms) {
        val termScore = when {
            normTitle == term -> SCORE_TITLE_EXACT
            normTitle.startsWith(term) -> SCORE_TITLE_PREFIX
            normTitle.contains(term) -> SCORE_TITLE_CONTAINS
            normOriginalTitle?.contains(term) == true || normSubtitle?.contains(term) == true ->
                SCORE_SUBTITLE_OR_ORIGINAL
            normAuthor?.startsWith(term) == true || normSeries?.startsWith(term) == true ->
                SCORE_CREATOR_OR_SERIES_PREFIX
            normAuthor?.contains(term) == true || normSeries?.contains(term) == true ->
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

fun Book.matchesBookshelfQuery(query: String): Boolean = bookshelfSearchScore(query) > 0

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
    limit: Int = DEFAULT_SEARCH_SUGGESTION_LIMIT
): List<BookshelfSearchSuggestion> {
    val terms = tokenizeSearchQuery(query)
    if (terms.isEmpty() || matchedBooks.isEmpty() || limit <= 0) return emptyList()
    val normalizedQuery = terms.joinToString(" ")

    val suggestions = mutableListOf<BookshelfSearchSuggestion>()
    val seen = HashSet<String>()

    fun collect(kind: BookshelfSearchSuggestionKind, rawValues: Sequence<String?>) {
        val counts = LinkedHashMap<String, Int>()
        val displayByNorm = HashMap<String, String>()
        for (raw in rawValues) {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) continue
            val norm = normalizeSearchText(trimmed)
            if (norm == normalizedQuery || norm in seen) continue
            if (terms.any { norm.contains(it) }) {
                counts[norm] = (counts[norm] ?: 0) + 1
                displayByNorm.putIfAbsent(norm, trimmed)
            }
        }
        counts.entries
            .sortedByDescending { it.value }
            .forEach { (norm, _) ->
                if (suggestions.size >= limit) return
                seen.add(norm)
                suggestions.add(BookshelfSearchSuggestion(kind, displayByNorm.getValue(norm)))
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
    val showCategoryCount: Boolean = false
) {
    companion object {
        val DEFAULT = BookshelfSettings()
        const val MIN_GRID_COLUMNS = 2
        const val MAX_GRID_COLUMNS = 6
    }
}

/**
 * 书架书籍分组实体。
 */
data class BookGroup(
    val type: BookshelfGroupBy,
    val name: String,
    val books: List<Book>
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
        override val id: String = "group_${group.type.name}_${group.name}"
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
