package com.dollchestra.aperire.data.repository

import android.content.Context
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookmarkDao
import com.dollchestra.aperire.data.db.BookmarkEntity
import com.dollchestra.aperire.domain.book.Bookmark
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * 书签持久化数据仓储。
 */
class AnnotationRepository(
    private val bookmarkDao: BookmarkDao
) {

    constructor(context: Context) : this(
        bookmarkDao = AppDatabase.getInstance(context).bookmarkDao()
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
}
