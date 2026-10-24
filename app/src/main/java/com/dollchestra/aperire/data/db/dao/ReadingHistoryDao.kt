package com.dollchestra.aperire.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.dollchestra.aperire.data.db.entity.ReadingHistoryEntity
import com.dollchestra.aperire.data.db.entity.ReadingHistoryRow
import kotlinx.coroutines.flow.Flow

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
