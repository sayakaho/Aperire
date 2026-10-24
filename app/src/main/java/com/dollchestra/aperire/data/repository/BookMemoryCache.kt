package com.dollchestra.aperire.data.repository

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.ReadingProgress
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * 图书主表、伴生清单、章节列表与阅读进度的一级内存热缓存。
 */
class BookMemoryCache {

    private data class PersistedProgressSnapshot(
        val progress: ReadingProgress,
        val timestamp: Long
    )

    private val bookCache = ConcurrentHashMap<Long, Book>()
    private val fullyLoadedBookIds = Collections.newSetFromMap(ConcurrentHashMap<Long, Boolean>())
    private val chaptersCache = ConcurrentHashMap<Long, List<Chapter>>()
    private val progressCache = ConcurrentHashMap<Long, ReadingProgress>()
    private val persistedProgressSnapshots = ConcurrentHashMap<Long, PersistedProgressSnapshot>()

    fun getBook(bookId: Long): Book? = bookCache[bookId]

    fun isFullyLoaded(bookId: Long): Boolean = fullyLoadedBookIds.contains(bookId)

    fun markFullyLoaded(bookId: Long) {
        fullyLoadedBookIds.add(bookId)
    }

    fun putBook(book: Book, includesManifest: Boolean = true) {
        if (includesManifest) {
            fullyLoadedBookIds.add(book.id)
            bookCache[book.id] = book
        } else {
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

    fun putBooks(books: List<Book>) {
        for (book in books) {
            putBook(book, includesManifest = false)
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

    fun getLastPersistedProgress(bookId: Long): ReadingProgress? = persistedProgressSnapshots[bookId]?.progress

    fun setLastPersistedProgress(bookId: Long, progress: ReadingProgress, timestamp: Long) {
        persistedProgressSnapshots[bookId] = PersistedProgressSnapshot(progress, timestamp)
    }

    fun getLastPersistedTime(bookId: Long): Long = persistedProgressSnapshots[bookId]?.timestamp ?: 0L

    fun evictChaptersAndProgress(bookId: Long) {
        chaptersCache.remove(bookId)
        progressCache.remove(bookId)
        persistedProgressSnapshots.remove(bookId)
    }

    fun evictBook(bookId: Long) {
        fullyLoadedBookIds.remove(bookId)
        bookCache.remove(bookId)
        evictChaptersAndProgress(bookId)
    }

    fun evictBooks(bookIds: Collection<Long>) {
        for (id in bookIds) {
            evictBook(id)
        }
    }

    fun clear() {
        fullyLoadedBookIds.clear()
        bookCache.clear()
        chaptersCache.clear()
        progressCache.clear()
        persistedProgressSnapshots.clear()
    }
}
