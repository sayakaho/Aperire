package com.dollchestra.aperire.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.dollchestra.aperire.data.db.entity.HighlightEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface HighlightDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHighlight(highlight: HighlightEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHighlights(highlights: List<HighlightEntity>): List<Long>

    @Query("SELECT * FROM highlights ORDER BY createdAt ASC")
    suspend fun getAllHighlights(): List<HighlightEntity>

    @Update
    suspend fun updateHighlight(highlight: HighlightEntity): Int

    @Query("DELETE FROM highlights WHERE id = :id")
    suspend fun deleteHighlight(id: Long): Int

    @Query("DELETE FROM highlights WHERE bookId = :bookId")
    suspend fun deleteHighlightsForBook(bookId: Long): Int

    @Query("SELECT * FROM highlights WHERE bookId = :bookId ORDER BY chapterIndex ASC, startCharOffset ASC")
    fun getHighlightsForBook(bookId: Long): Flow<List<HighlightEntity>>

    @Query("SELECT COUNT(*) FROM highlights WHERE bookId = :bookId")
    suspend fun getHighlightCountForBook(bookId: Long): Int

    @Query("SELECT * FROM highlights WHERE bookId = :bookId AND chapterIndex = :chapterIndex ORDER BY startCharOffset ASC")
    fun getHighlightsForChapter(bookId: Long, chapterIndex: Int): Flow<List<HighlightEntity>>

    @Query("SELECT * FROM highlights WHERE id = :id LIMIT 1")
    suspend fun getHighlightById(id: Long): HighlightEntity?
}
