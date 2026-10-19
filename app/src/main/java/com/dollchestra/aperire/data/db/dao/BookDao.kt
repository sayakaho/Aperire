package com.dollchestra.aperire.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.dollchestra.aperire.data.db.entity.BookEntity
import com.dollchestra.aperire.data.db.entity.BookshelfBuiltInCounts
import com.dollchestra.aperire.data.db.entity.ChapterEntity
import com.dollchestra.aperire.data.db.entity.ReadingProgressEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBook(book: BookEntity): Long

    @Update
    suspend fun updateBook(book: BookEntity): Int

    @Query("SELECT * FROM books ORDER BY lastReadAt DESC")
    fun getAllBooks(): Flow<List<BookEntity>>

    @Query(
        """
        SELECT COUNT(*) AS totalBooks,
               COALESCE(SUM(CASE WHEN TRIM(IFNULL(author, '')) <> '' THEN 1 ELSE 0 END), 0) AS booksWithAuthor,
               COALESCE(SUM(CASE WHEN TRIM(IFNULL(series, '')) <> '' THEN 1 ELSE 0 END), 0) AS booksWithSeries
        FROM books
        """
    )
    fun observeBookshelfBuiltInCounts(): Flow<BookshelfBuiltInCounts>

    @Query("SELECT * FROM books ORDER BY lastReadAt DESC LIMIT :limit")
    suspend fun getInitialBooks(limit: Int = 20): List<BookEntity>

    @Query("SELECT * FROM books WHERE id = :id LIMIT 1")
    suspend fun getBookById(id: Long): BookEntity?

    @Query("SELECT * FROM books WHERE sourceUri = :sourceUri LIMIT 1")
    suspend fun getBookBySourceUri(sourceUri: String): BookEntity?

    @Query("SELECT * FROM books WHERE originalFileName = :fileName AND fileSize = :fileSize LIMIT 1")
    suspend fun getBookByOriginalFile(fileName: String, fileSize: Long): BookEntity?

    @Query("SELECT * FROM books WHERE fileHash = :hash LIMIT 1")
    suspend fun getBookByHash(hash: String): BookEntity?

    @Query("SELECT * FROM books WHERE bookUuid = :uuid LIMIT 1")
    suspend fun getBookByUuid(uuid: String): BookEntity?

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun deleteBook(id: Long): Int

    @Query("UPDATE books SET lastReadAt = :timestamp WHERE id = :id")
    suspend fun updateLastRead(id: Long, timestamp: Long): Int

    @Query("UPDATE books SET coverPath = :coverPath WHERE id = :id")
    suspend fun updateCoverPath(id: Long, coverPath: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChapters(chapters: List<ChapterEntity>): List<Long>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY `index` ASC")
    suspend fun getChapters(bookId: Long): List<ChapterEntity>

    @Query("DELETE FROM chapters WHERE bookId = :bookId")
    suspend fun deleteChaptersByBookId(bookId: Long): Int

    @Query("UPDATE books SET totalChapters = :totalChapters WHERE id = :bookId")
    suspend fun updateTotalChapters(bookId: Long, totalChapters: Int): Int

    @Query("SELECT * FROM chapters WHERE bookId = :bookId AND `index` = :index LIMIT 1")
    suspend fun getChapter(bookId: Long, index: Int): ChapterEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProgress(progress: ReadingProgressEntity): Long

    @Query("SELECT * FROM reading_progress WHERE bookId = :bookId LIMIT 1")
    suspend fun getProgress(bookId: Long): ReadingProgressEntity?

    @Query("SELECT * FROM reading_progress WHERE bookId = :bookId LIMIT 1")
    fun observeProgress(bookId: Long): Flow<ReadingProgressEntity?>

    @Query("SELECT * FROM reading_progress")
    fun getAllProgress(): Flow<List<ReadingProgressEntity>>
}
