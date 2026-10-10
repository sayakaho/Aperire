package com.dollchestra.aperire.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import com.dollchestra.aperire.domain.model.ReadingProgress

@Entity(
    tableName = "reading_progress",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class ReadingProgressEntity(
    @PrimaryKey
    val bookId: Long,
    val chapterIndex: Int,
    val charOffset: Int,
    val chapterProgress: Float = 0f,
    val progressPercent: Float,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toDomain(): ReadingProgress = ReadingProgress(
        bookId = bookId,
        chapterIndex = chapterIndex,
        charOffset = charOffset,
        chapterProgress = chapterProgress,
        progressPercent = progressPercent,
        updatedAt = updatedAt
    )

    companion object {
        fun fromDomain(progress: ReadingProgress): ReadingProgressEntity = ReadingProgressEntity(
            bookId = progress.bookId,
            chapterIndex = progress.chapterIndex,
            charOffset = progress.charOffset,
            chapterProgress = progress.chapterProgress,
            progressPercent = progress.progressPercent,
            updatedAt = progress.updatedAt
        )
    }
}
