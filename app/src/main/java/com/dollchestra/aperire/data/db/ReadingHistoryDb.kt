package com.dollchestra.aperire.data.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.dollchestra.aperire.domain.library.ReadingHistoryEntry
import com.dollchestra.aperire.domain.library.ReadingSession
import kotlinx.coroutines.flow.Flow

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

@Dao
interface ReadingHistoryDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertHistory(history: ReadingHistoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertHistories(histories: List<ReadingHistoryEntity>): List<Long>

    @Query("SELECT * FROM reading_history ORDER BY startedAt ASC")
    suspend fun getAllHistories(): List<ReadingHistoryEntity>

    @Query("""
        SELECT b.*, h.lastSessionEndAt
        FROM books b
        INNER JOIN (
            SELECT bookId, MAX(endedAt) AS lastSessionEndAt
            FROM reading_history
            GROUP BY bookId
        ) h ON h.bookId = b.id
        ORDER BY h.lastSessionEndAt DESC, b.id DESC
    """)
    fun observeHistory(): Flow<List<ReadingHistoryRow>>
}
