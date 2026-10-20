package com.dollchestra.aperire.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.dollchestra.aperire.data.db.entity.ReadingHistoryRow
import com.dollchestra.aperire.data.db.entity.ReadingSessionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ReadingSessionDao {

    @Insert
    suspend fun insertSession(session: ReadingSessionEntity): Long

    @Insert
    suspend fun insertSessions(sessions: List<ReadingSessionEntity>): List<Long>

    @Query("SELECT * FROM reading_sessions ORDER BY startedAt ASC")
    suspend fun getAllSessions(): List<ReadingSessionEntity>

    @Query("""
        SELECT b.*, MAX(s.endedAt) AS lastSessionEndAt
        FROM books b
        INNER JOIN reading_sessions s ON s.bookId = b.id
        GROUP BY b.id
        ORDER BY lastSessionEndAt DESC, b.id DESC
    """)
    fun observeHistory(): Flow<List<ReadingHistoryRow>>
}
