package com.dollchestra.aperire.domain.model

/**
 * 书架视图展示模式
 */
enum class BookshelfViewMode {
    Grid,
    List
}

/**
 * 书架网格列数
 */
enum class BookshelfGridColumns(val count: Int) {
    Adaptive(0),
    Two(2),
    Three(3)
}

/**
 * 默认排序依据
 */
enum class BookshelfSortBy {
    Title,
    Author,
    Series,
    DateAdded,
    PublishDate
}

/**
 * 排序升降序
 */
enum class BookshelfSortOrder {
    Descending,
    Ascending
}

/**
 * 书架全局配置模型
 */
data class BookshelfSettings(
    val viewMode: BookshelfViewMode = BookshelfViewMode.Grid,
    val coverOnly: Boolean = false,
    val directReading: Boolean = true,
    val skeuomorphicCover: Boolean = true,
    val showProgressIndicator: Boolean = true,
    val showCardShadow: Boolean = false,
    val gridColumns: BookshelfGridColumns = BookshelfGridColumns.Adaptive,
    val sortBy: BookshelfSortBy = BookshelfSortBy.DateAdded,
    val sortOrder: BookshelfSortOrder = BookshelfSortOrder.Descending,
    val showCategoryCount: Boolean = false,
    val customCategories: List<String> = emptyList()
)

