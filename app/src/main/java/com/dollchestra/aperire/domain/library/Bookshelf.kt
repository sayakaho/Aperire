package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.extractOriginalDirectoryName
import kotlinx.serialization.Serializable

private val WHITESPACE_REGEX = Regex("\\s+")

/**
 * 按空白分词执行多关键词 AND 匹配（忽略大小写），覆盖书架的书名、作者、系列、目录与文件名维度。
 */
fun Book.matchesBookshelfQuery(query: String): Boolean {
    val terms = query.trim().split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
    if (terms.isEmpty()) return true
    val directory = extractOriginalDirectoryName()
    return terms.all { term ->
        title.contains(term, ignoreCase = true) ||
            author?.contains(term, ignoreCase = true) == true ||
            series?.contains(term, ignoreCase = true) == true ||
            originalTitle?.contains(term, ignoreCase = true) == true ||
            subtitle?.contains(term, ignoreCase = true) == true ||
            originalFileName.contains(term, ignoreCase = true) ||
            directory?.contains(term, ignoreCase = true) == true
    }
}

/**
 * 自定义分类实体。
 */
data class Category(
    val id: Long = 0,
    val name: String,
    val displayOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
) {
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

    sealed class BuiltIn(
        override val key: String
    ) : BookshelfCategory

    data object All : BuiltIn(key = "all")

    data class Custom(val name: String) : BookshelfCategory {
        override val key: String = "$PREFIX$name"

        companion object {
            const val PREFIX = "custom:"
        }
    }

    companion object {
        val BUILT_IN: List<BookshelfCategory> = listOf(All)

        fun fromKey(rawKey: String): BookshelfCategory = when (rawKey) {
            All.key, "author", "series" -> All
            else -> {
                val name = rawKey.removePrefix(Custom.PREFIX)
                Custom(name)
            }
        }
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
    val refreshAutoScan: Boolean = false,
    val refreshCloudSync: Boolean = false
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
 * 下拉刷新三级任务聚合概要。
 */
data class BookshelfRefreshSummary(
    val inspection: BookshelfInspectionResult = BookshelfInspectionResult(),
    val importedCount: Int = 0,
    val cloudSyncOutcome: CloudSyncOutcome = CloudSyncOutcome.Skipped
)
