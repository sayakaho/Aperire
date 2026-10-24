package com.dollchestra.aperire.data.repository

import android.content.Context
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.entity.BookmarkEntity
import com.dollchestra.aperire.data.db.entity.HighlightEntity
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.Highlight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * 书签与划线笔记批注的持久化数据仓储。
 */
class AnnotationRepository(context: Context) {

    private val db = AppDatabase.getInstance(context)
    private val bookmarkDao = db.bookmarkDao()
    private val highlightDao = db.highlightDao()

    suspend fun getAllBookmarks(): List<Bookmark> = withContext(Dispatchers.IO) {
        bookmarkDao.getAllBookmarks().map { it.toDomain() }
    }

    suspend fun insertBookmarks(bookmarks: List<Bookmark>): Unit = withContext(Dispatchers.IO) {
        if (bookmarks.isNotEmpty()) {
            bookmarkDao.insertBookmarks(bookmarks.map { BookmarkEntity.fromDomain(it) })
        }
    }

    fun getBookmarks(bookId: Long): Flow<List<Bookmark>> =
        bookmarkDao.getBookmarksForBook(bookId).map { list -> list.map { it.toDomain() } }

    suspend fun getBookmarkCount(bookId: Long): Int = withContext(Dispatchers.IO) {
        bookmarkDao.getBookmarkCountForBook(bookId)
    }

    suspend fun addBookmark(bookmark: Bookmark): Long = withContext(Dispatchers.IO) {
        bookmarkDao.insertBookmark(BookmarkEntity.fromDomain(bookmark))
    }

    suspend fun deleteBookmark(id: Long): Int = withContext(Dispatchers.IO) {
        bookmarkDao.deleteBookmark(id)
    }

    suspend fun getAllHighlights(): List<Highlight> = withContext(Dispatchers.IO) {
        highlightDao.getAllHighlights().map { it.toDomain() }
    }

    suspend fun insertHighlights(highlights: List<Highlight>): Unit = withContext(Dispatchers.IO) {
        if (highlights.isNotEmpty()) {
            highlightDao.insertHighlights(highlights.map { HighlightEntity.fromDomain(it) })
        }
    }

    fun getHighlights(bookId: Long): Flow<List<Highlight>> =
        highlightDao.getHighlightsForBook(bookId).map { list -> list.map { it.toDomain() } }

    suspend fun getHighlightCount(bookId: Long): Int = withContext(Dispatchers.IO) {
        highlightDao.getHighlightCountForBook(bookId)
    }

    fun getHighlightsForChapter(bookId: Long, chapterIndex: Int): Flow<List<Highlight>> =
        highlightDao.getHighlightsForChapter(bookId, chapterIndex).map { list -> list.map { it.toDomain() } }

    suspend fun addHighlight(highlight: Highlight): Long = withContext(Dispatchers.IO) {
        highlightDao.insertHighlight(HighlightEntity.fromDomain(highlight))
    }

    suspend fun deleteHighlight(id: Long): Int = withContext(Dispatchers.IO) {
        highlightDao.deleteHighlight(id)
    }
}
