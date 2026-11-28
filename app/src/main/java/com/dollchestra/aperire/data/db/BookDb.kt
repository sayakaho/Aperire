package com.dollchestra.aperire.data.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.CoverProbeState
import com.dollchestra.aperire.domain.book.ReadingProgress
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "books",
    indices = [
        Index(value = ["originalFileName", "fileSize"]),
        Index(value = ["sourceUri"], unique = true),
        Index(value = ["fileHash"]),
        Index(value = ["lastReadAt"]),
        Index(value = ["removedAt"]),
        Index(value = ["bookUuid"], unique = true)
    ]
)
data class BookEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val bookUuid: String = "",
    val title: String,
    val originalFileName: String = "",
    val sourceUri: String? = null,
    val sourceDisplayPath: String? = null,
    val fileHash: String? = null,
    val fileUri: String,
    val fileSize: Long,
    val format: String,
    val charset: String,
    val totalChapters: Int,
    val author: String? = null,
    val description: String? = null,
    val series: String? = null,
    val seriesPosition: Float? = null,
    val coverPath: String? = null,
    val coverProbeState: CoverProbeState = CoverProbeState.UNPROBED,
    val wordCount: Long = 0L,
    val originalTitle: String? = null,
    val titleSort: String? = null,
    val authorSort: String? = null,
    val subtitle: String? = null,
    val illustrator: String? = null,
    val translator: String? = null,
    val publisher: String? = null,
    val publishDate: String? = null,
    val extent: String? = null,
    val publicationType: String? = null,
    val sourceUrl: String? = null,
    val isbn: String? = null,
    val language: String? = null,
    val subjects: String? = null,
    val rights: String? = null,
    val pageProgressionDirection: String? = null,
    val primaryWritingMode: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val lastReadAt: Long = 0L,
    val fileLastModified: Long = 0L,
    val removedAt: Long? = null
) {
    fun toDomain(manifest: BookManifestEntity? = null): Book = Book(
        id = id,
        bookUuid = bookUuid,
        title = title,
        originalFileName = originalFileName,
        sourceUri = sourceUri,
        sourceDisplayPath = sourceDisplayPath,
        fileHash = fileHash,
        fileUri = fileUri,
        fileSize = fileSize,
        format = format,
        charset = charset,
        totalChapters = totalChapters,
        author = author,
        description = description,
        series = series,
        seriesPosition = seriesPosition,
        coverPath = coverPath,
        coverProbeState = coverProbeState,
        wordCount = wordCount,
        originalTitle = originalTitle,
        titleSort = titleSort,
        authorSort = authorSort,
        subtitle = subtitle,
        illustrator = illustrator,
        translator = translator,
        publisher = publisher,
        publishDate = publishDate,
        extent = extent,
        publicationType = publicationType,
        sourceUrl = sourceUrl,
        isbn = isbn,
        language = language,
        subjects = subjects,
        rights = rights,
        pageProgressionDirection = pageProgressionDirection,
        primaryWritingMode = primaryWritingMode,
        createdAt = createdAt,
        lastReadAt = lastReadAt,
        fileLastModified = fileLastModified,
        removedAt = removedAt,
        tocJson = manifest?.tocJson,
        illustrationsJson = manifest?.illustrationsJson
    )

    companion object {
        fun fromDomain(book: Book): BookEntity = BookEntity(
            id = book.id,
            bookUuid = book.bookUuid,
            title = book.title,
            originalFileName = book.originalFileName,
            sourceUri = book.sourceUri,
            sourceDisplayPath = book.sourceDisplayPath,
            fileHash = book.fileHash,
            fileUri = book.fileUri,
            fileSize = book.fileSize,
            format = book.format,
            charset = book.charset,
            totalChapters = book.totalChapters,
            author = book.author,
            description = book.description,
            series = book.series,
            seriesPosition = book.seriesPosition,
            coverPath = book.coverPath,
            coverProbeState = book.coverProbeState,
            wordCount = book.wordCount,
            originalTitle = book.originalTitle,
            titleSort = book.titleSort,
            authorSort = book.authorSort,
            subtitle = book.subtitle,
            illustrator = book.illustrator,
            translator = book.translator,
            publisher = book.publisher,
            publishDate = book.publishDate,
            extent = book.extent,
            publicationType = book.publicationType,
            sourceUrl = book.sourceUrl,
            isbn = book.isbn,
            language = book.language,
            subjects = book.subjects,
            rights = book.rights,
            pageProgressionDirection = book.pageProgressionDirection,
            primaryWritingMode = book.primaryWritingMode,
            createdAt = book.createdAt,
            lastReadAt = book.lastReadAt,
            fileLastModified = book.fileLastModified,
            removedAt = book.removedAt
        )

        fun extractManifest(book: Book): BookManifestEntity = BookManifestEntity(
            bookId = book.id,
            tocJson = book.tocJson,
            illustrationsJson = book.illustrationsJson
        )
    }
}

/**
 * 图书伴生清单实体，独立隔离全书目录树与插图大文本字段以避免 SQLite CursorWindow 溢出。
 */
@Entity(
    tableName = "book_manifests",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class BookManifestEntity(
    @PrimaryKey
    val bookId: Long,
    val tocJson: String? = null,
    val illustrationsJson: String? = null
)

@Entity(
    tableName = "chapters",
    primaryKeys = ["bookId", "index"],
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class ChapterEntity(
    val bookId: Long,
    val index: Int,
    val title: String,
    val startByteOffset: Long = 0L,
    val byteLength: Long,
    val resourcePath: String? = null,
    val charCount: Long = 0L,
    val anchorId: String? = null
) {
    fun toDomain(): Chapter = Chapter(
        bookId = bookId,
        index = index,
        title = title,
        startByteOffset = startByteOffset,
        byteLength = byteLength,
        resourcePath = resourcePath,
        charCount = charCount,
        anchorId = anchorId
    )

    companion object {
        fun fromDomain(chapter: Chapter): ChapterEntity = ChapterEntity(
            bookId = chapter.bookId,
            index = chapter.index,
            title = chapter.title,
            startByteOffset = chapter.startByteOffset,
            byteLength = chapter.byteLength,
            resourcePath = chapter.resourcePath,
            charCount = chapter.charCount,
            anchorId = chapter.anchorId
        )
    }
}

@Entity(
    tableName = "reading_progress",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class ReadingProgressEntity(
    @PrimaryKey
    val bookId: Long,
    val resumeChapterIndex: Int,
    val resumeCharOffset: Int,
    val resumeChapterProgress: Float = 0f,
    val resumeProgressPercent: Float,
    val readChapterIndex: Int = 0,
    val readCharOffset: Int = 0,
    val readChapterProgress: Float = 0f,
    val readProgressPercent: Float = 0f,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toDomain(): ReadingProgress = ReadingProgress(
        bookId = bookId,
        resumeChapterIndex = resumeChapterIndex,
        resumeCharOffset = resumeCharOffset,
        resumeChapterProgress = resumeChapterProgress,
        resumeProgressPercent = resumeProgressPercent,
        readChapterIndex = readChapterIndex,
        readCharOffset = readCharOffset,
        readChapterProgress = readChapterProgress,
        readProgressPercent = readProgressPercent,
        updatedAt = updatedAt
    )

    companion object {
        fun fromDomain(progress: ReadingProgress): ReadingProgressEntity = ReadingProgressEntity(
            bookId = progress.bookId,
            resumeChapterIndex = progress.resumeChapterIndex,
            resumeCharOffset = progress.resumeCharOffset,
            resumeChapterProgress = progress.resumeChapterProgress,
            resumeProgressPercent = progress.resumeProgressPercent,
            readChapterIndex = progress.readChapterIndex,
            readCharOffset = progress.readCharOffset,
            readChapterProgress = progress.readChapterProgress,
            readProgressPercent = progress.readProgressPercent,
            updatedAt = progress.updatedAt
        )
    }
}

data class BookWithManifest(
    @Embedded
    val book: BookEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "bookId"
    )
    val manifest: BookManifestEntity?
) {
    fun toDomain(): Book = book.toDomain(manifest)
}

data class BookFingerprintProjection(
    val sourceUri: String?,
    val originalFileName: String,
    val title: String,
    val fileSize: Long,
    val fileHash: String?
)

data class BookChapterTitleProjection(
    val bookId: Long,
    val index: Int,
    val title: String
)

@Dao
interface BookDao {

    @Insert
    suspend fun insertBook(book: BookEntity): Long

    @Update
    suspend fun updateBook(book: BookEntity): Int

    @Query("SELECT * FROM books WHERE removedAt IS NULL ORDER BY lastReadAt DESC")
    fun getAllBooks(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE removedAt IS NULL")
    suspend fun getAllBooksSnapshot(): List<BookEntity>

    @Query("SELECT * FROM books ORDER BY lastReadAt DESC")
    fun observeAllBooksIncludingRemoved(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books")
    suspend fun getAllBooksIncludingRemovedSnapshot(): List<BookEntity>

    @Query("SELECT sourceUri, originalFileName, title, fileSize, fileHash FROM books WHERE removedAt IS NULL")
    suspend fun getBookFingerprints(): List<BookFingerprintProjection>

    @Query("SELECT * FROM books WHERE removedAt IS NULL ORDER BY lastReadAt DESC LIMIT :limit")
    suspend fun getInitialBooks(limit: Int = 20): List<BookEntity>

    @Query("SELECT * FROM books WHERE id = :id LIMIT 1")
    suspend fun getBookById(id: Long): BookEntity?

    @Transaction
    @Query("SELECT * FROM books WHERE id = :id LIMIT 1")
    fun observeBookWithManifest(id: Long): Flow<BookWithManifest?>

    @Query("SELECT * FROM books WHERE sourceUri = :sourceUri LIMIT 1")
    suspend fun getBookBySourceUri(sourceUri: String): BookEntity?

    @Query("SELECT * FROM books WHERE originalFileName = :fileName AND fileSize = :fileSize LIMIT 1")
    suspend fun getBookByOriginalFile(fileName: String, fileSize: Long): BookEntity?

    @Query("SELECT * FROM books WHERE fileHash = :hash LIMIT 1")
    suspend fun getBookByHash(hash: String): BookEntity?

    @Query("SELECT * FROM books WHERE bookUuid = :uuid LIMIT 1")
    suspend fun getBookByUuid(uuid: String): BookEntity?

    @Query(
        """
        UPDATE books
        SET removedAt = :removedAt,
            fileUri = '',
            sourceUri = NULL,
            sourceDisplayPath = NULL,
            fileLastModified = 0
        WHERE id IN (:ids)
        """
    )
    suspend fun markBooksRemoved(ids: Collection<Long>, removedAt: Long): Int

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun deleteBook(id: Long): Int

    @Query("DELETE FROM books WHERE id IN (:ids)")
    suspend fun deleteBooks(ids: Collection<Long>): Int

    @Query("UPDATE books SET lastReadAt = :timestamp WHERE id = :id")
    suspend fun updateLastRead(id: Long, timestamp: Long): Int

    @Query("UPDATE books SET lastReadAt = :timestamp WHERE id = :id AND lastReadAt < :timestamp")
    suspend fun updateLastReadIfNewer(id: Long, timestamp: Long): Int

    @Query("UPDATE books SET coverPath = :coverPath, coverProbeState = :coverProbeState WHERE id = :id")
    suspend fun updateCoverState(id: Long, coverPath: String?, coverProbeState: CoverProbeState): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChapters(chapters: List<ChapterEntity>): List<Long>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY `index` ASC")
    suspend fun getChapters(bookId: Long): List<ChapterEntity>

    @Query("DELETE FROM chapters WHERE bookId = :bookId")
    suspend fun deleteChaptersByBookId(bookId: Long): Int

    @Query("DELETE FROM chapters WHERE bookId IN (:bookIds)")
    suspend fun deleteChaptersByBookIds(bookIds: Collection<Long>): Int

    @Query("UPDATE books SET wordCount = :wordCount WHERE id = :id")
    suspend fun updateWordCount(id: Long, wordCount: Long): Int

    @Query("SELECT * FROM chapters WHERE bookId = :bookId AND `index` = :index LIMIT 1")
    suspend fun getChapter(bookId: Long, index: Int): ChapterEntity?

    @Query("SELECT bookId, `index`, title FROM chapters")
    fun observeAllChapterTitles(): Flow<List<BookChapterTitleProjection>>

    @Upsert
    suspend fun upsertProgress(progress: ReadingProgressEntity): Long

    @Upsert
    suspend fun upsertProgresses(progresses: List<ReadingProgressEntity>): List<Long>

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

    @Query("DELETE FROM book_manifests WHERE bookId IN (:bookIds)")
    suspend fun deleteManifestsByBookIds(bookIds: Collection<Long>): Int

    @Query("SELECT bookId FROM book_manifests")
    suspend fun getManifestBookIds(): List<Long>

    @Query("UPDATE book_manifests SET illustrationsJson = :illustrationsJson WHERE bookId = :bookId")
    suspend fun updateIllustrations(bookId: Long, illustrationsJson: String?): Int
}
