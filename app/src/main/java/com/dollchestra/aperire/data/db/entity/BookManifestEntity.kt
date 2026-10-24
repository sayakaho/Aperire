package com.dollchestra.aperire.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * 图书伴生清单实体，独立隔离大文本字段以避免 SQLite CursorWindow 溢出。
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
