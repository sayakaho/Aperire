package com.dollchestra.aperire.data.repository

import com.dollchestra.aperire.domain.model.book.Book
import com.dollchestra.aperire.domain.model.book.Chapter
import com.dollchestra.aperire.domain.model.book.ReadingProgress
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * 图书主表、伴生清单、章节列表与阅读进度的一级内存热缓存。
 *
 * 属于实例级托管组件，由 [BookRepository] 持有，随 Repository 容器生命周期流转，
 * 消除静态伴生对象导致的无法隔离与测试间内存残留问题。
 */
class BookMemoryCache {

    private val bookCache = ConcurrentHashMap<Long, Book>()
    private val fullyLoadedBookIds = Collections.newSetFromMap(ConcurrentHashMap<Long, Boolean>())
    private val chaptersCache = ConcurrentHashMap<Long, List<Chapter>>()
    private val progressCache = ConcurrentHashMap<Long, ReadingProgress>()
    private val lastPersistedProgress = ConcurrentHashMap<Long, ReadingProgress>()
    private val lastPersistedTime = ConcurrentHashMap<Long, Long>()

    fun getBook(bookId: Long): Book? = bookCache[bookId]

    fun isFullyLoaded(bookId: Long): Boolean = fullyLoadedBookIds.contains(bookId)

    fun markFullyLoaded(bookId: Long) {
        fullyLoadedBookIds.add(bookId)
    }

    fun putBook(book: Book) {
        bookCache[book.id] = book
        if (book.description != null || book.tocJson != null || book.illustrationsJson != null) {
            fullyLoadedBookIds.add(book.id)
        }
    }

    fun putBooks(books: List<Book>) {
        for (book in books) {
            bookCache.compute(book.id) { _, existing ->
                if (existing != null && fullyLoadedBookIds.contains(book.id)) {
                    book.copy(
                        description = existing.description,
                        tocJson = existing.tocJson,
                        illustrationsJson = existing.illustrationsJson
                    )
                } else {
                    book
                }
            }
        }
    }

    fun getChapters(bookId: Long): List<Chapter>? = chaptersCache[bookId]

    fun putChapters(bookId: Long, chapters: List<Chapter>) {
        chaptersCache[bookId] = chapters
    }

    fun getProgress(bookId: Long): ReadingProgress? = progressCache[bookId]

    fun putProgress(progress: ReadingProgress) {
        progressCache[progress.bookId] = progress
    }

    fun getLastPersistedProgress(bookId: Long): ReadingProgress? = lastPersistedProgress[bookId]

    fun setLastPersistedProgress(bookId: Long, progress: ReadingProgress, timestamp: Long) {
        lastPersistedProgress[bookId] = progress
        lastPersistedTime[bookId] = timestamp
    }

    fun getLastPersistedTime(bookId: Long): Long = lastPersistedTime[bookId] ?: 0L

    fun evictChaptersAndProgress(bookId: Long) {
        chaptersCache.remove(bookId)
        progressCache.remove(bookId)
        lastPersistedProgress.remove(bookId)
        lastPersistedTime.remove(bookId)
    }

    fun evictBook(bookId: Long) {
        fullyLoadedBookIds.remove(bookId)
        bookCache.remove(bookId)
        evictChaptersAndProgress(bookId)
    }

    fun clear() {
        fullyLoadedBookIds.clear()
        bookCache.clear()
        chaptersCache.clear()
        progressCache.clear()
        lastPersistedProgress.clear()
        lastPersistedTime.clear()
    }
}
