package com.dollchestra.aperire.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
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
    val endChapterIndex: Int,
    val startChapterTitle: String? = null,
    val endChapterTitle: String? = null
) {
    fun toDomain(): ReadingSession = ReadingSession(
        bookId = bookId,
        startedAt = startedAt,
        endedAt = endedAt,
        startChapterIndex = startChapterIndex,
        endChapterIndex = endChapterIndex,
        startChapterTitle = startChapterTitle,
        endChapterTitle = endChapterTitle
    )

    companion object {
        fun fromDomain(session: ReadingSession): ReadingHistoryEntity = ReadingHistoryEntity(
            bookId = session.bookId,
            startedAt = session.startedAt,
            endedAt = session.endedAt,
            startChapterIndex = session.startChapterIndex,
            endChapterIndex = session.endChapterIndex,
            startChapterTitle = session.startChapterTitle,
            endChapterTitle = session.endChapterTitle
        )
    }
}

@Dao
interface ReadingHistoryDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertHistory(history: ReadingHistoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertHistories(histories: List<ReadingHistoryEntity>): List<Long>

    @Query(
        """
        UPDATE reading_history
        SET endedAt = MAX(endedAt, :endedAt),
            endChapterIndex = CASE WHEN :endedAt > endedAt THEN :endChapterIndex ELSE endChapterIndex END,
            startChapterTitle = COALESCE(NULLIF(startChapterTitle, ''), :startChapterTitle),
            endChapterTitle = CASE
                WHEN :endedAt > endedAt THEN COALESCE(NULLIF(:endChapterTitle, ''), endChapterTitle)
                ELSE COALESCE(NULLIF(endChapterTitle, ''), :endChapterTitle)
            END
        WHERE bookId = :bookId AND startedAt = :startedAt
        """
    )
    suspend fun mergeExistingHistory(
        bookId: Long,
        startedAt: Long,
        endedAt: Long,
        endChapterIndex: Int,
        startChapterTitle: String?,
        endChapterTitle: String?
    ): Int

    @Query("SELECT * FROM reading_history ORDER BY startedAt ASC")
    suspend fun getAllHistories(): List<ReadingHistoryEntity>

    @Query("SELECT * FROM reading_history ORDER BY endedAt DESC, startedAt DESC")
    fun observeAllSessions(): Flow<List<ReadingHistoryEntity>>

    @Query("SELECT * FROM reading_history WHERE bookId = :bookId ORDER BY endedAt DESC, startedAt DESC")
    fun observeSessionsForBook(bookId: Long): Flow<List<ReadingHistoryEntity>>

    @Query(
        """
        UPDATE reading_history
        SET startChapterTitle = COALESCE(
                NULLIF(startChapterTitle, ''),
                (SELECT c.title FROM chapters c WHERE c.bookId = reading_history.bookId AND c.`index` = reading_history.startChapterIndex LIMIT 1)
            ),
            endChapterTitle = COALESCE(
                NULLIF(endChapterTitle, ''),
                (SELECT c.title FROM chapters c WHERE c.bookId = reading_history.bookId AND c.`index` = reading_history.endChapterIndex LIMIT 1)
            )
        WHERE bookId IN (:bookIds)
        """
    )
    suspend fun backfillChapterTitlesForBooks(bookIds: Collection<Long>): Int
}
