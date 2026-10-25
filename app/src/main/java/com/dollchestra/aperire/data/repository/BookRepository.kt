package com.dollchestra.aperire.data.repository

import android.content.Context
import android.graphics.Bitmap
import androidx.room.withTransaction
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookEntity
import com.dollchestra.aperire.data.db.BookManifestEntity
import com.dollchestra.aperire.data.db.ReadingHistoryEntity
import com.dollchestra.aperire.data.db.ReadingProgressEntity
import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.data.parser.epub.EpubParser
import com.dollchestra.aperire.data.parser.txt.TxtParser
import com.dollchestra.aperire.data.remote.sync.SyncBookManifestRecord
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.data.storage.CoverBitmapDecoder
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.library.ReadingHistoryEntry
import com.dollchestra.aperire.domain.library.ReadingSession
import com.dollchestra.aperire.domain.reader.ReaderBlock
import java.io.File
import java.io.FileInputStream
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 核心图书实体、伴生清单、章节索引、双游标阅读进度、历史会话与正文/封面资源的统一持久化与一级热缓存仓储。
 */
class BookRepository(
    private val context: Context
) {

    companion object {
        const val DEFAULT_INITIAL_BOOKS_LIMIT = 20
        const val DEFAULT_SNIPPET_MAX_LENGTH = 50

        private const val PROGRESS_THROTTLE_WINDOW_MS = 5000L
        private const val PROGRESS_MIN_CHAR_OFFSET_DELTA = 64
        private const val PROGRESS_MIN_CHAPTER_PROGRESS_DELTA = 0.05f
    }

    internal val cache = BookMemoryCache()
    private val db = AppDatabase.getInstance(context)
    private val bookDao = db.bookDao()
    private val readingHistoryDao = db.readingHistoryDao()

    fun peekBook(bookId: Long): Book? = cache.getBook(bookId)

    fun peekChapters(bookId: Long): List<Chapter>? = cache.getChapters(bookId)

    fun peekProgress(bookId: Long): ReadingProgress? = cache.getProgress(bookId)

    fun openEpubArchive(fileUri: String): EpubArchive = EpubArchive.open(context, fileUri)

    fun getAllBooks(): Flow<List<Book>> {
        return bookDao.getAllBooks().map { list ->
            val domainBooks = list.map { it.toDomain() }
            cache.putBooks(domainBooks)
            domainBooks
        }
    }

    suspend fun getInitialBooks(limit: Int = DEFAULT_INITIAL_BOOKS_LIMIT): List<Book> = withContext(Dispatchers.IO) {
        val domainBooks = bookDao.getInitialBooks(limit).map { it.toDomain() }
        cache.putBooks(domainBooks)
        domainBooks
    }

    suspend fun getBook(bookId: Long): Book? = withContext(Dispatchers.IO) {
        if (cache.isFullyLoaded(bookId)) {
            cache.getBook(bookId)?.let { return@withContext it }
        }
        val entity = bookDao.getBookById(bookId) ?: return@withContext null
        val manifest = bookDao.getManifest(bookId)
        val domain = entity.toDomain(manifest)
        cache.putBook(domain, includesManifest = true)
        domain
    }

    suspend fun deleteBook(bookId: Long) = deleteBooks(listOf(bookId))

    suspend fun deleteBooks(bookIds: Collection<Long>) = withContext(Dispatchers.IO) {
        if (bookIds.isEmpty()) return@withContext
        val books = bookIds.mapNotNull { bookDao.getBookById(it) }
        for (book in books) {
            val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, book.fileUri)
            if (sandboxFile != null && sandboxFile.exists()) {
                sandboxFile.delete()
            }
            if (!book.coverPath.isNullOrEmpty()) {
                val coverFile = File(context.filesDir, book.coverPath)
                if (coverFile.exists()) {
                    coverFile.delete()
                }
            }
        }
        db.withTransaction {
            bookDao.deleteBooks(bookIds)
        }
        cache.evictBooks(bookIds)
    }

    suspend fun getChapters(bookId: Long): List<Chapter> = withContext(Dispatchers.IO) {
        cache.getChapters(bookId) ?: bookDao.getChapters(bookId).map { it.toDomain() }.also {
            cache.putChapters(bookId, it)
        }
    }

    fun getAllProgress(): Flow<Map<Long, ReadingProgress>> {
        return bookDao.getAllProgress().map { list ->
            list.associate {
                val domain = it.toDomain()
                cache.putProgress(domain)
                it.bookId to domain
            }
        }
    }

    fun observeProgress(bookId: Long): Flow<ReadingProgress?> {
        return bookDao.observeProgress(bookId).map {
            it?.toDomain()?.also { domain -> cache.putProgress(domain) }
        }
    }

    suspend fun getProgress(bookId: Long): ReadingProgress? = withContext(Dispatchers.IO) {
        cache.getProgress(bookId) ?: bookDao.getProgress(bookId)?.toDomain()?.also { cache.putProgress(it) }
    }

    /**
     * 状态驱动的阅读进度持久化策略：
     * 内存一级缓存即时更新；章内微小位移在 [PROGRESS_THROTTLE_WINDOW_MS] 窗口内跳过 SQLite 写事务；
     * 常规翻页仅写 reading_progress 表，不触碰 books.lastReadAt 以免触发全局书架列表重绘。
     */
    suspend fun saveProgress(
        progress: ReadingProgress,
        force: Boolean = false
    ) = withContext(Dispatchers.IO) {
        cache.putProgress(progress)

        val bookId = progress.bookId
        val now = System.currentTimeMillis()

        if (!force) {
            val lastSaved = cache.getLastPersistedProgress(bookId)
            val lastTime = cache.getLastPersistedTime(bookId)

            if (lastSaved != null && (now - lastTime < PROGRESS_THROTTLE_WINDOW_MS)) {
                val sameChapter = lastSaved.resumeChapterIndex == progress.resumeChapterIndex &&
                    lastSaved.readChapterIndex == progress.readChapterIndex
                val offsetDiff = abs(lastSaved.resumeCharOffset - progress.resumeCharOffset)
                val progressDiff = abs(lastSaved.resumeChapterProgress - progress.resumeChapterProgress)

                if (sameChapter && offsetDiff < PROGRESS_MIN_CHAR_OFFSET_DELTA && progressDiff < PROGRESS_MIN_CHAPTER_PROGRESS_DELTA) {
                    return@withContext
                }
            }
        }

        bookDao.upsertProgress(ReadingProgressEntity.fromDomain(progress))
        cache.setLastPersistedProgress(bookId, progress, now)
    }

    suspend fun flushProgress(bookId: Long) {
        val cached = cache.getProgress(bookId) ?: return
        saveProgress(cached, force = true)
    }

    suspend fun saveHarvestedMetadata(
        bookId: Long,
        illustrations: List<BookIllustration>,
        wordCount: Long
    ) = withContext(Dispatchers.IO) {
        val illustrationsJson = if (illustrations.isNotEmpty()) Json.encodeToString(illustrations) else null
        db.withTransaction {
            if (illustrationsJson != null) {
                val updatedRows = bookDao.updateIllustrations(bookId, illustrationsJson)
                if (updatedRows == 0) {
                    val cached = cache.getBook(bookId)
                    bookDao.upsertManifest(
                        BookManifestEntity(
                            bookId = bookId,
                            description = cached?.description,
                            tocJson = cached?.tocJson,
                            illustrationsJson = illustrationsJson
                        )
                    )
                }
            }
            if (wordCount > 0L) {
                bookDao.updateWordCount(bookId, wordCount)
            }
        }
        cache.getBook(bookId)?.let { cached ->
            cache.putBook(
                cached.copy(
                    illustrationsJson = illustrationsJson ?: cached.illustrationsJson,
                    wordCount = if (wordCount > 0L) wordCount else cached.wordCount
                ),
                includesManifest = true
            )
        }
    }

    suspend fun updateBookFromSyncManifest(
        bookId: Long,
        manifest: SyncBookManifestRecord,
        syncedCoverRelativePath: String? = null
    ) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val existing = bookDao.getBookById(bookId) ?: return@withTransaction
            val updated = existing.copy(
                title = manifest.title.ifBlank { existing.title },
                author = manifest.author ?: existing.author,
                series = manifest.series ?: existing.series,
                seriesPosition = manifest.seriesPosition ?: existing.seriesPosition,
                originalTitle = manifest.originalTitle ?: existing.originalTitle,
                subtitle = manifest.subtitle ?: existing.subtitle,
                illustrator = manifest.illustrator ?: existing.illustrator,
                translator = manifest.translator ?: existing.translator,
                publisher = manifest.publisher ?: existing.publisher,
                publishDate = manifest.publishDate ?: existing.publishDate,
                extent = manifest.extent ?: existing.extent,
                publicationType = manifest.publicationType ?: existing.publicationType,
                sourceUrl = manifest.sourceUrl ?: existing.sourceUrl,
                isbn = manifest.isbn ?: existing.isbn,
                language = manifest.language ?: existing.language,
                subjects = manifest.subjects ?: existing.subjects,
                rights = manifest.rights ?: existing.rights,
                coverPath = syncedCoverRelativePath ?: existing.coverPath
            )
            bookDao.updateBook(updated)
            val currentManifest = bookDao.getManifest(bookId)
            val finalManifest = if (!manifest.description.isNullOrBlank()) {
                val newManifest = BookManifestEntity(
                    bookId = bookId,
                    description = manifest.description,
                    tocJson = currentManifest?.tocJson,
                    illustrationsJson = currentManifest?.illustrationsJson
                )
                bookDao.upsertManifest(newManifest)
                newManifest
            } else {
                currentManifest
            }
            cache.putBook(updated.toDomain(finalManifest), includesManifest = true)
        }
    }

    suspend fun updateLastRead(
        bookId: Long,
        timestamp: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        bookDao.updateLastRead(bookId, timestamp)
        cache.getBook(bookId)?.let { cached ->
            cache.putBook(cached.copy(lastReadAt = timestamp), includesManifest = cache.isFullyLoaded(bookId))
        }
    }

    suspend fun resetProgress(bookId: Long) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val resetEntity = ReadingProgressEntity(
            bookId = bookId,
            resumeChapterIndex = 0,
            resumeCharOffset = 0,
            resumeChapterProgress = 0f,
            resumeProgressPercent = 0f,
            readChapterIndex = 0,
            readCharOffset = 0,
            readChapterProgress = 0f,
            readProgressPercent = 0f,
            updatedAt = now
        )
        bookDao.upsertProgress(resetEntity)
        val domain = resetEntity.toDomain()
        cache.putProgress(domain)
        cache.setLastPersistedProgress(bookId, domain, now)
    }

    fun observeReadingHistory(): Flow<List<ReadingHistoryEntry>> {
        return readingHistoryDao.observeHistory().map { list -> list.map { it.toDomain() } }
    }

    suspend fun getAllReadingSessions(): List<ReadingSession> = withContext(Dispatchers.IO) {
        readingHistoryDao.getAllHistories().map { it.toDomain() }
    }

    suspend fun insertReadingSessions(sessions: List<ReadingSession>) = withContext(Dispatchers.IO) {
        if (sessions.isEmpty()) return@withContext
        db.withTransaction {
            readingHistoryDao.insertHistories(sessions.map { ReadingHistoryEntity.fromDomain(it) })
            sessions.groupBy { it.bookId }.forEach { (bookId, list) ->
                val maxEnd = list.maxOf { it.endedAt }
                val updated = bookDao.updateLastReadIfNewer(bookId, maxEnd)
                if (updated > 0) {
                    cache.getBook(bookId)?.let { cached ->
                        cache.putBook(cached.copy(lastReadAt = maxEnd), includesManifest = cache.isFullyLoaded(bookId))
                    }
                }
            }
        }
    }

    suspend fun recordReadingSession(session: ReadingSession) = withContext(Dispatchers.IO) {
        db.withTransaction {
            readingHistoryDao.insertHistory(ReadingHistoryEntity.fromDomain(session))
            val updated = bookDao.updateLastReadIfNewer(session.bookId, session.endedAt)
            if (updated > 0) {
                cache.getBook(session.bookId)?.let { cached ->
                    cache.putBook(cached.copy(lastReadAt = session.endedAt), includesManifest = cache.isFullyLoaded(session.bookId))
                }
            }
        }
    }

    /**
     * 获取或按需从 EPUB 归档中提取封面图像物理文件，并同步回写数据库与一级缓存。
     * 空字符串 `""` 标记该书籍已确认无有效封面，短路后续重复解压。
     */
    suspend fun getOrExtractCoverFile(bookId: Long): File? = withContext(Dispatchers.IO) {
        val book = bookDao.getBookById(bookId) ?: return@withContext null
        if (book.coverPath == "") return@withContext null

        val targetRelative = if (!book.coverPath.isNullOrEmpty()) {
            book.coverPath
        } else {
            BookStorageHelper.resolveCoverRelativePath(book.bookUuid)
        }
        val coverFile = File(context.filesDir, targetRelative)
        if (coverFile.exists() && coverFile.length() > 0) return@withContext coverFile

        if (book.format.equals("epub", ignoreCase = true)) {
            coverFile.parentFile?.mkdirs()
            EpubArchive.open(context, book.fileUri).use { archive ->
                val success = EpubParser.extractCover(archive, coverFile)
                if (success && coverFile.exists() && coverFile.length() > 0) {
                    if (book.coverPath != targetRelative) {
                        updateCoverPath(book, targetRelative)
                    }
                    return@withContext coverFile
                } else if (book.coverPath == null) {
                    updateCoverPath(book, "")
                }
            }
        }
        null
    }

    suspend fun loadCoverBitmap(bookId: Long, reqWidth: Int, reqHeight: Int): Bitmap? = withContext(Dispatchers.IO) {
        val file = getOrExtractCoverFile(bookId) ?: return@withContext null
        CoverBitmapDecoder.decodeSampled(file, reqWidth, reqHeight)
    }

    suspend fun loadChapterBlocks(bookId: Long, chapterIndex: Int): List<ReaderBlock> = withContext(Dispatchers.IO) {
        val (book, chapter) = resolveBookAndChapter(bookId, chapterIndex)
            ?: error("Book $bookId or chapter $chapterIndex not found")

        if (book.format.equals("txt", ignoreCase = true)) {
            val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, book.fileUri)
            if (sandboxFile != null) {
                TxtParser.loadChapterBlocks(sandboxFile, book, chapter)
            } else {
                BookStorageHelper.openFileDescriptor(context, book.fileUri).use { pfd ->
                    FileInputStream(pfd.fileDescriptor).channel.use { channel ->
                        TxtParser.loadChapterBlocks(channel, book.charset, chapter)
                    }
                }
            }
        } else {
            emptyList()
        }
    }

    suspend fun getChapterSnippet(
        bookId: Long,
        chapterIndex: Int,
        maxLength: Int = DEFAULT_SNIPPET_MAX_LENGTH,
        archive: EpubArchive? = null
    ): String = withContext(Dispatchers.IO) {
        val (book, chapter) = resolveBookAndChapter(bookId, chapterIndex) ?: return@withContext ""

        if (book.format.equals("epub", ignoreCase = true)) {
            val paths = chapter.resourcePaths.ifEmpty {
                listOfNotNull(chapter.primaryResourcePath ?: chapter.resourcePath)
            }
            if (paths.isEmpty()) return@withContext ""
            if (archive != null) {
                EpubParser.extractChapterSnippet(archive, paths, maxLength)
            } else {
                EpubArchive.open(context, book.fileUri).use { openedArchive ->
                    EpubParser.extractChapterSnippet(openedArchive, paths, maxLength)
                }
            }
        } else {
            val blocks = loadChapterBlocks(bookId, chapterIndex)
            blocks.filterIsInstance<ReaderBlock.Text>().firstOrNull()?.content?.take(maxLength)?.toString() ?: ""
        }
    }

    private suspend fun updateCoverPath(book: BookEntity, newPath: String) {
        bookDao.updateCoverPath(book.id, newPath)
        val cached = cache.getBook(book.id)
        val updated = cached?.copy(coverPath = newPath) ?: book.toDomain().copy(coverPath = newPath)
        cache.putBook(updated, includesManifest = cache.isFullyLoaded(book.id))
    }

    private suspend fun resolveBookAndChapter(bookId: Long, chapterIndex: Int): Pair<Book, Chapter>? {
        val book = cache.getBook(bookId)
            ?: bookDao.getBookById(bookId)?.toDomain()?.also { cache.putBook(it, includesManifest = false) }
            ?: return null
        val chapter = cache.getChapters(bookId)?.getOrNull(chapterIndex)
            ?: bookDao.getChapter(bookId, chapterIndex)?.toDomain()
            ?: return null
        return book to chapter
    }
}

/**
 * 图书主表、伴生清单、章节列表与阅读进度的一级内存热缓存。
 */
internal class BookMemoryCache {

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
