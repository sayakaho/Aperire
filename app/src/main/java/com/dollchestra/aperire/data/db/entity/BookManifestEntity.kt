package com.dollchestra.aperire.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * 图书伴生清单持久化实体。
 *
 * 职责与业务边界：
 * - 专门承载单本图书的大体积结构化长文本（书籍简介、TOC 目录树 JSON、插图清单 JSON）；
 * - 与 [BookEntity] 形成 1:1 外键级联关系，由 [bookId] 作为主键；
 * - 避免此类可能达到数百 KB 的字段混入主表查询中引发 SQLite CursorWindow 溢出。
 */
@Entity(
    tableName = "book_manifests",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class BookManifestEntity(
    @PrimaryKey
    val bookId: Long,
    val description: String? = null,
    val tocJson: String? = null,
    val illustrationsJson: String? = null
)
