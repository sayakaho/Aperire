package com.dollchestra.aperire.data.db.entity

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import com.dollchestra.aperire.domain.library.ReadingHistoryEntry
import com.dollchestra.aperire.domain.library.ReadingSession

@Entity(
    tableName = "reading_history",
    primaryKeys = ["bookId", "startedAt"],
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["bookId", "endedAt"])
    ]
)
data class ReadingHistoryEntity(
    val bookId: Long,
    val startedAt: Long,
    val endedAt: Long,
    val startChapterIndex: Int,
    val endChapterIndex: Int
) {
    fun toDomain(): ReadingSession = ReadingSession(
        bookId = bookId,
        startedAt = startedAt,
        endedAt = endedAt,
        startChapterIndex = startChapterIndex,
        endChapterIndex = endChapterIndex
    )

    companion object {
        fun fromDomain(session: ReadingSession): ReadingHistoryEntity = ReadingHistoryEntity(
            bookId = session.bookId,
            startedAt = session.startedAt,
            endedAt = session.endedAt,
            startChapterIndex = session.startChapterIndex,
            endChapterIndex = session.endChapterIndex
        )
    }
}

data class ReadingHistoryRow(
    @Embedded val book: BookEntity,
    val lastSessionEndAt: Long
) {
    fun toDomain(): ReadingHistoryEntry = ReadingHistoryEntry(
        book = book.toDomain(),
        lastReadAt = lastSessionEndAt
    )
}
