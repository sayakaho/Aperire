package com.dollchestra.aperire.data.db.entity

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.dollchestra.aperire.domain.model.ReadingHistoryEntry
import com.dollchestra.aperire.domain.model.ReadingSession

@Entity(
    tableName = "reading_history",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["bookId"]),
        Index(value = ["endedAt"]),
        Index(value = ["bookId", "startedAt"])
    ]
)
data class ReadingHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val bookId: Long,
    val startedAt: Long,
    val endedAt: Long,
    val activeDurationMs: Long = 0L,
    val readCharCount: Long = 0L,
    val startChapterIndex: Int,
    val endChapterIndex: Int
) {
    fun toDomain(): ReadingSession = ReadingSession(
        id = id,
        bookId = bookId,
        startedAt = startedAt,
        endedAt = endedAt,
        activeDurationMs = activeDurationMs,
        readCharCount = readCharCount,
        startChapterIndex = startChapterIndex,
        endChapterIndex = endChapterIndex
    )

    companion object {
        fun fromDomain(session: ReadingSession): ReadingHistoryEntity = ReadingHistoryEntity(
            id = session.id,
            bookId = session.bookId,
            startedAt = session.startedAt,
            endedAt = session.endedAt,
            activeDurationMs = session.activeDurationMs,
            readCharCount = session.readCharCount,
            startChapterIndex = session.startChapterIndex,
            endChapterIndex = session.endChapterIndex
        )
    }
}

/**
 * 阅读历史查询结果：书籍实体与最近一次阅读结束时刻。
 */
data class ReadingHistoryRow(
    @Embedded val book: BookEntity,
    val lastSessionEndAt: Long
) {
    fun toDomain(): ReadingHistoryEntry = ReadingHistoryEntry(
        book = book.toDomain(),
        lastReadAt = lastSessionEndAt
    )
}
