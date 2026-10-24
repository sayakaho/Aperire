package com.dollchestra.aperire.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import com.dollchestra.aperire.data.db.entity.BookEntity
import com.dollchestra.aperire.data.db.entity.BookManifestEntity
import com.dollchestra.aperire.data.db.entity.ChapterEntity
import com.dollchestra.aperire.data.db.entity.ReadingProgressEntity
import kotlinx.coroutines.flow.Flow

data class BookFingerprintProjection(
    val sourceUri: String?,
    val originalFileName: String,
    val title: String,
    val fileSize: Long,
    val fileHash: String?
)

@Dao
interface BookDao {

    @Insert
    suspend fun insertBook(book: BookEntity): Long

    @Update
    suspend fun updateBook(book: BookEntity): Int

    @Query("SELECT * FROM books ORDER BY lastReadAt DESC")
    fun getAllBooks(): Flow<List<BookEntity>>

    @Query("SELECT sourceUri, originalFileName, title, fileSize, fileHash FROM books")
    suspend fun getBookFingerprints(): List<BookFingerprintProjection>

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

    @Query("DELETE FROM books WHERE id IN (:ids)")
    suspend fun deleteBooks(ids: Collection<Long>): Int

    @Query("UPDATE books SET lastReadAt = :timestamp WHERE id = :id")
    suspend fun updateLastRead(id: Long, timestamp: Long): Int

    @Query("UPDATE books SET lastReadAt = :timestamp WHERE id = :id AND lastReadAt < :timestamp")
    suspend fun updateLastReadIfNewer(id: Long, timestamp: Long): Int

    @Query("UPDATE books SET coverPath = :coverPath WHERE id = :id")
    suspend fun updateCoverPath(id: Long, coverPath: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChapters(chapters: List<ChapterEntity>): List<Long>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY `index` ASC")
    suspend fun getChapters(bookId: Long): List<ChapterEntity>

    @Query("DELETE FROM chapters WHERE bookId = :bookId")
    suspend fun deleteChaptersByBookId(bookId: Long): Int

    @Query("UPDATE books SET wordCount = :wordCount WHERE id = :id")
    suspend fun updateWordCount(id: Long, wordCount: Long): Int

    @Query("SELECT * FROM chapters WHERE bookId = :bookId AND `index` = :index LIMIT 1")
    suspend fun getChapter(bookId: Long, index: Int): ChapterEntity?

    @Upsert
    suspend fun upsertProgress(progress: ReadingProgressEntity): Long

    @Query("SELECT * FROM reading_progress WHERE bookId = :bookId LIMIT 1")
    suspend fun getProgress(bookId: Long): ReadingProgressEntity?

    @Query("SELECT * FROM reading_progress WHERE bookId = :bookId LIMIT 1")
    fun observeProgress(bookId: Long): Flow<ReadingProgressEntity?>

    @Query("SELECT * FROM reading_progress")
    fun getAllProgress(): Flow<List<ReadingProgressEntity>>

    @Upsert
    suspend fun upsertManifest(manifest: BookManifestEntity): Long

    @Query("SELECT * FROM book_manifests WHERE bookId = :bookId LIMIT 1")
    suspend fun getManifest(bookId: Long): BookManifestEntity?

    @Query("SELECT bookId FROM book_manifests")
    suspend fun getManifestBookIds(): List<Long>

    @Query("UPDATE book_manifests SET illustrationsJson = :illustrationsJson WHERE bookId = :bookId")
    suspend fun updateIllustrations(bookId: Long, illustrationsJson: String?): Int
}
