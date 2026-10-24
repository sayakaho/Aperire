package com.dollchestra.aperire.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import com.dollchestra.aperire.domain.book.ReadingProgress

/**
 * 维持双游标进度不变量：resume* 为瞬态续读视口，read* 严格单调递增代表已读推进水位线。
 */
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
    val resumeChapterIndex: Int,
    val resumeCharOffset: Int,
    val resumeChapterProgress: Float = 0f,
    val resumeProgressPercent: Float,
    val readChapterIndex: Int = 0,
    val readCharOffset: Int = 0,
    val readChapterProgress: Float = 0f,
    val readProgressPercent: Float = 0f,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toDomain(): ReadingProgress = ReadingProgress(
        bookId = bookId,
        resumeChapterIndex = resumeChapterIndex,
        resumeCharOffset = resumeCharOffset,
        resumeChapterProgress = resumeChapterProgress,
        resumeProgressPercent = resumeProgressPercent,
        readChapterIndex = readChapterIndex,
        readCharOffset = readCharOffset,
        readChapterProgress = readChapterProgress,
        readProgressPercent = readProgressPercent,
        updatedAt = updatedAt
    )

    companion object {
        fun fromDomain(progress: ReadingProgress): ReadingProgressEntity = ReadingProgressEntity(
            bookId = progress.bookId,
            resumeChapterIndex = progress.resumeChapterIndex,
            resumeCharOffset = progress.resumeCharOffset,
            resumeChapterProgress = progress.resumeChapterProgress,
            resumeProgressPercent = progress.resumeProgressPercent,
            readChapterIndex = progress.readChapterIndex,
            readCharOffset = progress.readCharOffset,
            readChapterProgress = progress.readChapterProgress,
            readProgressPercent = progress.readProgressPercent,
            updatedAt = progress.updatedAt
        )
    }
}
