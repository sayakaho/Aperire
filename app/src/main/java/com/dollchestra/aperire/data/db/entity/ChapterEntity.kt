package com.dollchestra.aperire.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.dollchestra.aperire.domain.model.Chapter

@Entity(
    tableName = "chapters",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["bookId", "index"])]
)
data class ChapterEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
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
        id = id,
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
            id = chapter.id,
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
