package com.dollchestra.aperire.data.repository

import android.content.Context
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.dao.BookmarkDao
import com.dollchestra.aperire.data.db.dao.HighlightDao
import com.dollchestra.aperire.data.db.entity.BookmarkEntity
import com.dollchestra.aperire.data.db.entity.HighlightEntity
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.Highlight
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * 书签与划线笔记批注的持久化数据仓储。
 */
class AnnotationRepository(
    private val bookmarkDao: BookmarkDao,
    private val highlightDao: HighlightDao
) {

    constructor(context: Context) : this(
        bookmarkDao = AppDatabase.getInstance(context).bookmarkDao(),
        highlightDao = AppDatabase.getInstance(context).highlightDao()
    )

    suspend fun getAllBookmarks(): List<Bookmark> =
        bookmarkDao.getAllBookmarks().map { it.toDomain() }

    suspend fun insertBookmarks(bookmarks: List<Bookmark>) {
        if (bookmarks.isNotEmpty()) {
            bookmarkDao.insertBookmarks(bookmarks.map { BookmarkEntity.fromDomain(it) })
        }
    }

    fun getBookmarks(bookId: Long): Flow<List<Bookmark>> =
        bookmarkDao.getBookmarksForBook(bookId).map { list -> list.map { it.toDomain() } }

    suspend fun getBookmarkCount(bookId: Long): Int =
        bookmarkDao.getBookmarkCountForBook(bookId)

    suspend fun addBookmark(bookmark: Bookmark): Long =
        bookmarkDao.insertBookmark(BookmarkEntity.fromDomain(bookmark))

    suspend fun deleteBookmark(id: Long): Int =
        bookmarkDao.deleteBookmark(id)

    suspend fun getAllHighlights(): List<Highlight> =
        highlightDao.getAllHighlights().map { it.toDomain() }

    suspend fun insertHighlights(highlights: List<Highlight>) {
        if (highlights.isNotEmpty()) {
            highlightDao.insertHighlights(highlights.map { HighlightEntity.fromDomain(it) })
        }
    }

    fun getHighlights(bookId: Long): Flow<List<Highlight>> =
        highlightDao.getHighlightsForBook(bookId).map { list -> list.map { it.toDomain() } }

    suspend fun getHighlightCount(bookId: Long): Int =
        highlightDao.getHighlightCountForBook(bookId)

    fun getHighlightsForChapter(bookId: Long, chapterIndex: Int): Flow<List<Highlight>> =
        highlightDao.getHighlightsForChapter(bookId, chapterIndex).map { list -> list.map { it.toDomain() } }

    suspend fun addHighlight(highlight: Highlight): Long =
        highlightDao.insertHighlight(HighlightEntity.fromDomain(highlight))

    suspend fun deleteHighlight(id: Long): Int =
        highlightDao.deleteHighlight(id)
}
