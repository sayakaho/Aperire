package com.dollchestra.aperire.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.dollchestra.aperire.data.db.entity.ReadingHistoryEntity
import com.dollchestra.aperire.data.db.entity.ReadingHistoryRow
import kotlinx.coroutines.flow.Flow

@Dao
interface ReadingHistoryDao {

    @Insert
    suspend fun insertHistory(history: ReadingHistoryEntity): Long

    @Insert
    suspend fun insertHistories(histories: List<ReadingHistoryEntity>): List<Long>

    @Query("SELECT * FROM reading_history ORDER BY startedAt ASC")
    suspend fun getAllHistories(): List<ReadingHistoryEntity>

    @Query("""
        SELECT b.*, MAX(h.endedAt) AS lastSessionEndAt
        FROM books b
        INNER JOIN reading_history h ON h.bookId = b.id
        GROUP BY b.id
        ORDER BY lastSessionEndAt DESC, b.id DESC
    """)
    fun observeHistory(): Flow<List<ReadingHistoryRow>>
}
