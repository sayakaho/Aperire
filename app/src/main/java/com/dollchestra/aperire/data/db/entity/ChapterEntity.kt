package com.dollchestra.aperire.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import com.dollchestra.aperire.domain.book.Chapter

@Entity(
    tableName = "chapters",
    primaryKeys = ["bookId", "index"],
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class ChapterEntity(
    val bookId: Long,
    val index: Int,
    val title: String,
    val startByteOffset: Long = 0L,
    val byteLength: Long,
    val resourcePath: String? = null,
    val charCount: Long = 0L,
    val anchorId: String? = null
) {
    fun toDomain(): Chapter = Chapter(
        bookId = bookId,
        index = index,
        title = title,
        startByteOffset = startByteOffset,
        byteLength = byteLength,
        resourcePath = resourcePath,
        charCount = charCount,
        anchorId = anchorId
    )

    companion object {
        fun fromDomain(chapter: Chapter): ChapterEntity = ChapterEntity(
            bookId = chapter.bookId,
            index = chapter.index,
            title = chapter.title,
            startByteOffset = chapter.startByteOffset,
            byteLength = chapter.byteLength,
            resourcePath = chapter.resourcePath,
            charCount = chapter.charCount,
            anchorId = chapter.anchorId
        )
    }
}
