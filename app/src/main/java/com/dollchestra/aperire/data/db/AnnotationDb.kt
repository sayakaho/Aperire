package com.dollchestra.aperire.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.Highlight
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["bookId", "chapterIndex", "charOffset"], unique = true)
    ]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val bookId: Long,
    val chapterIndex: Int,
    val charOffset: Int,
    val title: String,
    val snippet: String = "",
    val createdAt: Long = System.currentTimeMillis()
) {
    fun toDomain(): Bookmark = Bookmark(
        id = id,
        bookId = bookId,
        chapterIndex = chapterIndex,
        charOffset = charOffset,
        title = title,
        snippet = snippet,
        createdAt = createdAt
    )

    companion object {
        fun fromDomain(bookmark: Bookmark): BookmarkEntity = BookmarkEntity(
            id = bookmark.id,
            bookId = bookmark.bookId,
            chapterIndex = bookmark.chapterIndex,
            charOffset = bookmark.charOffset,
            title = bookmark.title,
            snippet = bookmark.snippet,
            createdAt = bookmark.createdAt
        )
    }
}

@Dao
interface BookmarkDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBookmark(bookmark: BookmarkEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBookmarks(bookmarks: List<BookmarkEntity>): List<Long>

    @Query("SELECT * FROM bookmarks ORDER BY createdAt ASC")
    suspend fun getAllBookmarks(): List<BookmarkEntity>

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteBookmark(id: Long): Int

    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY chapterIndex ASC, charOffset ASC")
    fun getBookmarksForBook(bookId: Long): Flow<List<BookmarkEntity>>

    @Query("SELECT COUNT(*) FROM bookmarks WHERE bookId = :bookId")
    suspend fun getBookmarkCountForBook(bookId: Long): Int
}

@Entity(
    tableName = "highlights",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["bookId", "chapterIndex", "startCharOffset", "endCharOffset"], unique = true)
    ]
)
data class HighlightEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val bookId: Long,
    val chapterIndex: Int,
    val startCharOffset: Int,
    val endCharOffset: Int,
    val selectedText: String,
    val note: String? = null,
    val colorHex: String = "#FFEB3B",
    val createdAt: Long = System.currentTimeMillis()
) {
    fun toDomain(): Highlight = Highlight(
        id = id,
        bookId = bookId,
        chapterIndex = chapterIndex,
        startCharOffset = startCharOffset,
        endCharOffset = endCharOffset,
        selectedText = selectedText,
        note = note,
        colorHex = colorHex,
        createdAt = createdAt
    )

    companion object {
        fun fromDomain(highlight: Highlight): HighlightEntity = HighlightEntity(
            id = highlight.id,
            bookId = highlight.bookId,
            chapterIndex = highlight.chapterIndex,
            startCharOffset = highlight.startCharOffset,
            endCharOffset = highlight.endCharOffset,
            selectedText = highlight.selectedText,
            note = highlight.note,
            colorHex = highlight.colorHex,
            createdAt = highlight.createdAt
        )
    }
}

@Dao
interface HighlightDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertHighlight(highlight: HighlightEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertHighlights(highlights: List<HighlightEntity>): List<Long>

    @Query("SELECT * FROM highlights ORDER BY createdAt ASC")
    suspend fun getAllHighlights(): List<HighlightEntity>

    @Query("DELETE FROM highlights WHERE id = :id")
    suspend fun deleteHighlight(id: Long): Int

    @Query("SELECT * FROM highlights WHERE bookId = :bookId ORDER BY chapterIndex ASC, startCharOffset ASC")
    fun getHighlightsForBook(bookId: Long): Flow<List<HighlightEntity>>

    @Query("SELECT COUNT(*) FROM highlights WHERE bookId = :bookId")
    suspend fun getHighlightCountForBook(bookId: Long): Int

    @Query("SELECT * FROM highlights WHERE bookId = :bookId AND chapterIndex = :chapterIndex ORDER BY startCharOffset ASC")
    fun getHighlightsForChapter(bookId: Long, chapterIndex: Int): Flow<List<HighlightEntity>>
}
