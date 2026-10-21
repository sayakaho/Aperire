package com.dollchestra.aperire.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/**
 * 图书与自定义书架分类的多对多关联交叉引用表实体。
 *
 * 外键级联删除：当对应图书或分类被删除时，关联记录由 SQLite 引擎级联自动清理。
 */
@Entity(
    tableName = "book_category_cross_ref",
    primaryKeys = ["bookId", "categoryId"],
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["bookId"]),
        Index(value = ["categoryId"])
    ]
)
data class BookCategoryCrossRef(
    val bookId: Long,
    val categoryId: Long
)
