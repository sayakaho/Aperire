package com.dollchestra.aperire.data.db.entity

/** 书架内建分类（全部 / 作者 / 系列）的书籍数量聚合结果 */
data class BookshelfBuiltInCounts(
    val totalBooks: Int,
    val booksWithAuthor: Int,
    val booksWithSeries: Int
)

/** 单个自定义分类下的书籍数量聚合结果 */
data class CategoryBookCount(
    val categoryId: Long,
    val bookCount: Int
)
