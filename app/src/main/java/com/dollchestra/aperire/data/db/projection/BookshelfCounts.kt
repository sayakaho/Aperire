package com.dollchestra.aperire.data.db.projection

/**
 * 书架内建分类（全部 / 作者 / 系列）的书籍数量轻量聚合查询模型。
 */
data class BookshelfBuiltInCounts(
    val totalBooks: Int,
    val booksWithAuthor: Int,
    val booksWithSeries: Int
)

/**
 * 单个自定义分类下的书籍关联总数聚合模型。
 */
data class CategoryBookCount(
    val categoryId: Long,
    val bookCount: Int
)
