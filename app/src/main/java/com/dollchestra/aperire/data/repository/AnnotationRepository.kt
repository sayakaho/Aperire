package com.dollchestra.aperire.data.repository

import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.entity.BookmarkEntity
import com.dollchestra.aperire.data.db.entity.HighlightEntity
import com.dollchestra.aperire.domain.model.Bookmark
import com.dollchestra.aperire.domain.model.Highlight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * 书签与划线笔记的读写入口。
 */
class AnnotationRepository(context: android.content.Context) {

    private val bookmarkDao = AppDatabase.getInstance(context).bookmarkDao()
    private val highlightDao = AppDatabase.getInstance(context).highlightDao()

    suspend fun getAllBookmarks(): List<Bookmark> = withContext(Dispatchers.IO) {
        bookmarkDao.getAllBookmarks().map { it.toDomain() }
    }

    suspend fun insertBookmarks(bookmarks: List<Bookmark>) = withContext(Dispatchers.IO) {
        if (bookmarks.isEmpty()) return@withContext
        bookmarkDao.insertBookmarks(bookmarks.map { BookmarkEntity.fromDomain(it) })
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

    suspend fun insertHighlights(highlights: List<Highlight>) = withContext(Dispatchers.IO) {
        if (highlights.isEmpty()) return@withContext
        highlightDao.insertHighlights(highlights.map { HighlightEntity.fromDomain(it) })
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
