package com.dollchestra.aperire.data.repository

import android.content.Context
import android.graphics.Bitmap
import androidx.room.withTransaction
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookDao
import com.dollchestra.aperire.data.db.BookEntity
import com.dollchestra.aperire.data.db.BookManifestEntity
import com.dollchestra.aperire.data.db.ReadingHistoryDao
import com.dollchestra.aperire.data.db.ReadingHistoryEntity
import com.dollchestra.aperire.data.db.ReadingProgressEntity
import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.data.parser.epub.EpubParser
import com.dollchestra.aperire.data.parser.txt.TxtParser
import com.dollchestra.aperire.data.remote.sync.SyncBookManifestRecord
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.CoverProbeState
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.library.ReadingHistoryEntry
import com.dollchestra.aperire.domain.library.ReadingSession
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 核心图书实体、伴生清单、章节索引、双游标阅读进度、历史会话与正文/封面资源的统一持久化与一级热缓存仓储。
 */
class BookRepository internal constructor(
    private val context: Context,
    private val db: AppDatabase,
    private val bookDao: BookDao = db.bookDao(),
    private val readingHistoryDao: ReadingHistoryDao = db.readingHistoryDao(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis
) {

    constructor(context: Context) : this(
        context = context,
        db = AppDatabase.getInstance(context)
    )

    companion object {
        const val DEFAULT_INITIAL_BOOKS_LIMIT = 20
        const val DEFAULT_SNIPPET_MAX_LENGTH = 50

        private const val PROGRESS_THROTTLE_WINDOW_MS = 5000L
        private const val PROGRESS_MIN_CHAR_OFFSET_DELTA = 64
        private const val PROGRESS_MIN_CHAPTER_PROGRESS_DELTA = 0.05f
        private const val PROGRESS_LOCK_STRIPES = 64
        private const val PROGRESS_LOCK_MASK = PROGRESS_LOCK_STRIPES - 1
    }

    internal val cache = BookMemoryCache()
    private val progressMutexStripes = Array(PROGRESS_LOCK_STRIPES) { Mutex() }
    private val progressSequenceCounter = AtomicLong(0L)
    private val latestAppliedProgressSeqs = ConcurrentHashMap<Long, Long>()

    private fun progressMutexFor(bookId: Long): Mutex =
        progressMutexStripes[bookId.hashCode() and PROGRESS_LOCK_MASK]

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

    suspend fun getInitialBooks(limit: Int = DEFAULT_INITIAL_BOOKS_LIMIT): List<Book> = withContext(ioDispatcher) {
        val domainBooks = bookDao.getInitialBooks(limit).map { it.toDomain() }
        cache.putBooks(domainBooks)
        domainBooks
    }

    suspend fun getBook(bookId: Long): Book? = withContext(ioDispatcher) {
        cache.getBookIfFullyLoaded(bookId)?.let { return@withContext it }
        val entity = bookDao.getBookById(bookId) ?: return@withContext null
        val manifest = bookDao.getManifest(bookId)
        val domain = entity.toDomain(manifest)
        cache.putBook(domain, includesManifest = true)
        domain
    }

    suspend fun deleteBook(bookId: Long) = deleteBooks(listOf(bookId))

    suspend fun deleteBooks(bookIds: Collection<Long>) = withContext(ioDispatcher) {
        val distinctIds = bookIds.distinct()
        if (distinctIds.isEmpty()) return@withContext

        val booksToDelete = db.withTransaction {
            val existing = distinctIds.mapNotNull { bookDao.getBookById(it) }
            bookDao.deleteBooks(distinctIds)
            existing
        }

        // 事务已提交后必须在不可取消上下文中推进进度序号、驱逐缓存并清理沙盒资产，防止半途取消留下无库可查的残骸。
        withContext(NonCancellable) {
            for (id in distinctIds) {
                progressMutexFor(id).withLock {
                    latestAppliedProgressSeqs[id] = progressSequenceCounter.incrementAndGet()
                    cache.evictBook(id)
                }
            }
            for (book in booksToDelete) {
                deletePhysicalBookAssets(book)
            }
        }
    }

    suspend fun getChapters(bookId: Long): List<Chapter> = withContext(ioDispatcher) {
        cache.getChapters(bookId) ?: bookDao.getChapters(bookId).map { it.toDomain() }.also {
            cache.putChapters(bookId, it)
        }
    }

    fun getAllProgress(): Flow<Map<Long, ReadingProgress>> {
        return bookDao.getAllProgress().map { list ->
            list.associate {
                val domain = it.toDomain()
                cache.putProgressIfAbsent(domain)
                it.bookId to domain
            }
        }
    }

    fun observeProgress(bookId: Long): Flow<ReadingProgress?> {
        return bookDao.observeProgress(bookId).map {
            it?.toDomain()?.also { domain -> cache.putProgressIfAbsent(domain) }
        }
    }

    suspend fun getProgress(bookId: Long): ReadingProgress? = withContext(ioDispatcher) {
        cache.getProgress(bookId)?.let { return@withContext it }
        progressMutexFor(bookId).withLock {
            cache.getProgress(bookId)
                ?: bookDao.getProgress(bookId)?.toDomain()?.also { cache.putProgress(it) }
        }
    }

    /**
     * 状态驱动的阅读进度持久化策略：
     * 内存一级缓存即时更新；章内微小位移在 [PROGRESS_THROTTLE_WINDOW_MS] 窗口内跳过 SQLite 写事务；
     * 常规翻页仅写 reading_progress 表，不触碰 books.lastReadAt 以免触发全局书架列表重绘。
     */
    suspend fun saveProgress(
        progress: ReadingProgress,
        force: Boolean = false
    ) {
        // 调度切换前分配单调序号，确保后台线程池乱序调度时旧写入不会覆写新进度或重置状态。
        val seq = progressSequenceCounter.incrementAndGet()
        withContext(ioDispatcher) {
            val bookId = progress.bookId
            progressMutexFor(bookId).withLock {
                val latestSeq = latestAppliedProgressSeqs[bookId] ?: 0L
                if (seq < latestSeq) {
                    return@withLock
                }
                latestAppliedProgressSeqs[bookId] = seq

                cache.putProgress(progress)

                val now = clock()
                if (!force && shouldThrottleProgressPersist(bookId, progress, now)) {
                    return@withLock
                }

                bookDao.upsertProgress(ReadingProgressEntity.fromDomain(progress))
                cache.setLastPersistedProgress(bookId, progress, now)
            }
        }
    }

    suspend fun flushProgress(bookId: Long) {
        withContext(ioDispatcher) {
            progressMutexFor(bookId).withLock {
                val cached = cache.getProgress(bookId) ?: return@withLock
                val now = clock()
                bookDao.upsertProgress(ReadingProgressEntity.fromDomain(cached))
                cache.setLastPersistedProgress(bookId, cached, now)
            }
        }
    }

    suspend fun saveHarvestedMetadata(
        bookId: Long,
        illustrations: List<BookIllustration>,
        wordCount: Long
    ) = withContext(ioDispatcher) {
        val illustrationsJson = if (illustrations.isNotEmpty()) Json.encodeToString(illustrations) else null
        db.withTransaction {
            if (illustrationsJson != null) {
                val updatedRows = bookDao.updateIllustrations(bookId, illustrationsJson)
                if (updatedRows == 0) {
                    val cached = cache.getBook(bookId)
                    bookDao.upsertManifest(
                        BookManifestEntity(
                            bookId = bookId,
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
        cache.updateBookIfPresent(bookId) { cached ->
            cached.copy(
                illustrationsJson = illustrationsJson ?: cached.illustrationsJson,
                wordCount = if (wordCount > 0L) wordCount else cached.wordCount
            )
        }
    }

    suspend fun updateBookFromSyncManifest(
        bookId: Long,
        manifest: SyncBookManifestRecord,
        syncedCoverRelativePath: String? = null
    ) = withContext(ioDispatcher) {
        val updatedDomain = db.withTransaction {
            val existing = bookDao.getBookById(bookId) ?: return@withTransaction null
            val updated = existing.copy(
                title = manifest.title.ifBlank { existing.title },
                author = manifest.author ?: existing.author,
                description = manifest.description ?: existing.description,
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
                coverPath = syncedCoverRelativePath ?: existing.coverPath,
                coverProbeState = if (syncedCoverRelativePath != null) CoverProbeState.READY else existing.coverProbeState
            )
            bookDao.updateBook(updated)
            val currentManifest = bookDao.getManifest(bookId)
            updated.toDomain(currentManifest)
        } ?: return@withContext

        cache.putBook(updatedDomain, includesManifest = true)
    }

    suspend fun updateLastRead(
        bookId: Long,
        timestamp: Long = clock()
    ) = withContext(ioDispatcher) {
        val updatedRows = bookDao.updateLastRead(bookId, timestamp)
        if (updatedRows > 0) {
            cache.updateBookIfPresent(bookId) { cached ->
                cached.copy(lastReadAt = timestamp)
            }
        }
    }

    suspend fun resetProgress(bookId: Long) {
        val seq = progressSequenceCounter.incrementAndGet()
        withContext(ioDispatcher) {
            progressMutexFor(bookId).withLock {
                val latestSeq = latestAppliedProgressSeqs[bookId] ?: 0L
                if (seq < latestSeq) {
                    return@withLock
                }
                val now = clock()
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
                latestAppliedProgressSeqs[bookId] = seq
                cache.putAndMarkPersistedProgress(resetEntity.toDomain(), now)
            }
        }
    }

    fun observeReadingHistory(): Flow<List<ReadingHistoryEntry>> {
        return readingHistoryDao.observeHistory().map { list -> list.map { it.toDomain() } }
    }

    suspend fun getAllReadingSessions(): List<ReadingSession> = withContext(ioDispatcher) {
        readingHistoryDao.getAllHistories().map { it.toDomain() }
    }

    suspend fun insertReadingSessions(sessions: List<ReadingSession>) = withContext(ioDispatcher) {
        if (sessions.isEmpty()) return@withContext
        val updatedLastReadByBook = db.withTransaction {
            readingHistoryDao.insertHistories(sessions.map { ReadingHistoryEntity.fromDomain(it) })
            buildMap {
                sessions.groupBy { it.bookId }.forEach { (bookId, list) ->
                    val maxEnd = list.maxOf { it.endedAt }
                    if (bookDao.updateLastReadIfNewer(bookId, maxEnd) > 0) {
                        put(bookId, maxEnd)
                    }
                }
            }
        }
        updatedLastReadByBook.forEach { (bookId, maxEnd) ->
            cache.updateBookIfPresent(bookId) { cached ->
                cached.copy(lastReadAt = maxOf(cached.lastReadAt, maxEnd))
            }
        }
    }

    suspend fun recordReadingSession(session: ReadingSession) = withContext(ioDispatcher) {
        val updatedLastRead = db.withTransaction {
            readingHistoryDao.insertHistory(ReadingHistoryEntity.fromDomain(session))
            bookDao.updateLastReadIfNewer(session.bookId, session.endedAt) > 0
        }
        if (updatedLastRead) {
            cache.updateBookIfPresent(session.bookId) { cached ->
                cached.copy(lastReadAt = maxOf(cached.lastReadAt, session.endedAt))
            }
        }
    }

    /**
     * 获取或按需从 EPUB 归档提取封面图像，并回写 [CoverProbeState] 与一级缓存。
     * 处于 [CoverProbeState.MISSING] 的书籍直接短路，避免重复解压探测。
     */
    suspend fun getOrExtractCoverFile(bookId: Long): File? = withContext(ioDispatcher) {
        val book = bookDao.getBookById(bookId) ?: return@withContext null
        if (book.coverProbeState == CoverProbeState.MISSING) return@withContext null

        val recordedPath = book.coverPath
        if (recordedPath != null) {
            val recordedFile = File(context.filesDir, recordedPath)
            if (recordedFile.isFile && recordedFile.length() > 0L) {
                if (book.coverProbeState != CoverProbeState.READY) {
                    updateCoverState(book, recordedPath, CoverProbeState.READY)
                }
                return@withContext recordedFile
            }
        }

        if (book.bookUuid.isBlank()) {
            updateCoverState(book, null, CoverProbeState.MISSING)
            return@withContext null
        }

        val targetRelative = BookStorageHelper.resolveCoverRelativePath(book.bookUuid)
        val coverFile = File(context.filesDir, targetRelative)
        if (coverFile.isFile && coverFile.length() > 0L) {
            if (book.coverPath != targetRelative || book.coverProbeState != CoverProbeState.READY) {
                updateCoverState(book, targetRelative, CoverProbeState.READY)
            }
            return@withContext coverFile
        }

        if (!book.format.equals(BookFormat.EPUB.extension, ignoreCase = true)) {
            updateCoverState(book, null, CoverProbeState.MISSING)
            return@withContext null
        }

        val coversDir = coverFile.parentFile ?: return@withContext null
        coversDir.mkdirs()
        val stagingFile = File.createTempFile(
            "${coverFile.name}.",
            BookStorageHelper.TEMP_FILE_SUFFIX,
            coversDir
        )
        try {
            val extracted = EpubArchive.open(context, book.fileUri).use { archive ->
                EpubParser.extractCover(archive, stagingFile)
            }
            if (extracted && stagingFile.isFile && stagingFile.length() > 0L) {
                if (BookStorageHelper.commitStagingFile(stagingFile, coverFile)) {
                    updateCoverState(book, targetRelative, CoverProbeState.READY)
                    return@withContext coverFile
                }
                return@withContext null
            }
        } finally {
            if (stagingFile.exists()) {
                stagingFile.delete()
            }
        }

        updateCoverState(book, null, CoverProbeState.MISSING)
        null
    }

    suspend fun updateCoverState(
        bookId: Long,
        coverPath: String?,
        coverProbeState: CoverProbeState
    ) = withContext(ioDispatcher) {
        val updatedRows = bookDao.updateCoverState(bookId, coverPath, coverProbeState)
        if (updatedRows > 0) {
            cache.updateBookIfPresent(bookId) { cached ->
                cached.copy(coverPath = coverPath, coverProbeState = coverProbeState)
            }
        }
    }

    suspend fun loadCoverBitmap(bookId: Long, reqWidth: Int, reqHeight: Int): Bitmap? = withContext(ioDispatcher) {
        val file = getOrExtractCoverFile(bookId) ?: return@withContext null
        BookStorageHelper.decodeSampledBitmap(file, reqWidth, reqHeight)
    }

    suspend fun getChapterSnippet(
        bookId: Long,
        chapterIndex: Int,
        maxLength: Int = DEFAULT_SNIPPET_MAX_LENGTH,
        archive: EpubArchive? = null
    ): String = withContext(ioDispatcher) {
        val (book, chapter) = resolveBookAndChapter(bookId, chapterIndex) ?: return@withContext ""

        if (book.format.equals("epub", ignoreCase = true)) {
            val paths = chapter.resourcePaths.ifEmpty {
                listOf(chapter.primaryResourcePath)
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
            val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, book.fileUri)
            if (sandboxFile != null) {
                FileInputStream(sandboxFile).channel.use { channel ->
                    TxtParser.loadChapterSnippet(channel, book.charset, chapter, maxLength)
                }
            } else {
                BookStorageHelper.openFileDescriptor(context, book.fileUri).use { pfd ->
                    FileInputStream(pfd.fileDescriptor).channel.use { channel ->
                        TxtParser.loadChapterSnippet(channel, book.charset, chapter, maxLength)
                    }
                }
            }
        }
    }

    private fun shouldThrottleProgressPersist(
        bookId: Long,
        progress: ReadingProgress,
        now: Long
    ): Boolean {
        val lastSaved = cache.getLastPersistedProgress(bookId) ?: return false
        val lastTime = cache.getLastPersistedTime(bookId)
        if (now < lastTime || now - lastTime >= PROGRESS_THROTTLE_WINDOW_MS) {
            return false
        }

        val sameChapter = lastSaved.resumeChapterIndex == progress.resumeChapterIndex &&
            lastSaved.readChapterIndex == progress.readChapterIndex
        val offsetDiff = abs(lastSaved.resumeCharOffset - progress.resumeCharOffset)
        val progressDiff = abs(lastSaved.resumeChapterProgress - progress.resumeChapterProgress)

        return sameChapter &&
            offsetDiff < PROGRESS_MIN_CHAR_OFFSET_DELTA &&
            progressDiff < PROGRESS_MIN_CHAPTER_PROGRESS_DELTA
    }

    private fun deletePhysicalBookAssets(book: BookEntity) {
        runCatching {
            val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, book.fileUri)
            if (sandboxFile != null && sandboxFile.exists()) {
                sandboxFile.delete()
            }
        }
        book.coverPath?.let { path ->
            runCatching {
                val coverFile = File(context.filesDir, path)
                if (coverFile.isFile) {
                    coverFile.delete()
                }
            }
        }
    }

    private suspend fun updateCoverState(
        book: BookEntity,
        coverPath: String?,
        coverProbeState: CoverProbeState
    ) {
        val updatedRows = bookDao.updateCoverState(book.id, coverPath, coverProbeState)
        if (updatedRows > 0) {
            cache.updateBookIfPresent(book.id) { cached ->
                cached.copy(coverPath = coverPath, coverProbeState = coverProbeState)
            }
        }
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

internal data class PersistedProgressSnapshot(
    val progress: ReadingProgress,
    val timestamp: Long
)

internal data class BookCacheEntry(
    val book: Book? = null,
    val includesManifest: Boolean = false,
    val chapters: List<Chapter>? = null,
    val progress: ReadingProgress? = null,
    val lastPersisted: PersistedProgressSnapshot? = null
)

/**
 * 图书主表、伴生清单、章节列表与阅读进度的一级内存热缓存。
 */
internal class BookMemoryCache {

    private val entries = ConcurrentHashMap<Long, BookCacheEntry>()

    fun getEntry(bookId: Long): BookCacheEntry? = entries[bookId]

    fun getBook(bookId: Long): Book? = entries[bookId]?.book

    fun isFullyLoaded(bookId: Long): Boolean =
        entries[bookId]?.let { it.book != null && it.includesManifest } == true

    fun getBookIfFullyLoaded(bookId: Long): Book? =
        entries[bookId]?.takeIf { it.book != null && it.includesManifest }?.book

    fun putBook(book: Book, includesManifest: Boolean = true) {
        entries.compute(book.id) { _, existing ->
            if (includesManifest) {
                (existing ?: BookCacheEntry()).copy(
                    book = book,
                    includesManifest = true
                )
            } else if (existing?.book != null && existing.includesManifest) {
                existing.copy(
                    book = book.copy(
                        tocJson = existing.book.tocJson,
                        illustrationsJson = existing.book.illustrationsJson
                    ),
                    includesManifest = true
                )
            } else {
                (existing ?: BookCacheEntry()).copy(
                    book = book,
                    includesManifest = false
                )
            }
        }
    }

    fun putBooks(books: List<Book>) {
        for (book in books) {
            putBook(book, includesManifest = false)
        }
    }

    fun updateBookIfPresent(
        bookId: Long,
        forceIncludesManifest: Boolean? = null,
        transform: (Book) -> Book
    ): Book? {
        return entries.computeIfPresent(bookId) { _, existing ->
            val currentBook = existing.book ?: return@computeIfPresent existing
            existing.copy(
                book = transform(currentBook),
                includesManifest = forceIncludesManifest ?: existing.includesManifest
            )
        }?.book
    }

    fun getChapters(bookId: Long): List<Chapter>? = entries[bookId]?.chapters

    fun putChapters(bookId: Long, chapters: List<Chapter>) {
        entries.compute(bookId) { _, existing ->
            (existing ?: BookCacheEntry()).copy(chapters = chapters)
        }
    }

    fun getProgress(bookId: Long): ReadingProgress? = entries[bookId]?.progress

    fun putProgress(progress: ReadingProgress) {
        entries.compute(progress.bookId) { _, existing ->
            (existing ?: BookCacheEntry()).copy(progress = progress)
        }
    }

    fun putProgressIfAbsent(progress: ReadingProgress): ReadingProgress {
        val updated = entries.compute(progress.bookId) { _, existing ->
            if (existing?.progress != null) {
                existing
            } else {
                (existing ?: BookCacheEntry()).copy(progress = progress)
            }
        }
        return updated!!.progress!!
    }

    fun getLastPersistedProgress(bookId: Long): ReadingProgress? = entries[bookId]?.lastPersisted?.progress

    fun setLastPersistedProgress(bookId: Long, progress: ReadingProgress, timestamp: Long) {
        entries.compute(bookId) { _, existing ->
            (existing ?: BookCacheEntry()).copy(
                lastPersisted = PersistedProgressSnapshot(progress = progress, timestamp = timestamp)
            )
        }
    }

    fun putAndMarkPersistedProgress(progress: ReadingProgress, timestamp: Long) {
        entries.compute(progress.bookId) { _, existing ->
            (existing ?: BookCacheEntry()).copy(
                progress = progress,
                lastPersisted = PersistedProgressSnapshot(progress = progress, timestamp = timestamp)
            )
        }
    }

    fun getLastPersistedTime(bookId: Long): Long = entries[bookId]?.lastPersisted?.timestamp ?: 0L

    fun evictChaptersAndProgress(bookId: Long) {
        entries.computeIfPresent(bookId) { _, existing ->
            if (existing.book == null) {
                null
            } else {
                existing.copy(
                    chapters = null,
                    progress = null,
                    lastPersisted = null
                )
            }
        }
    }

    fun evictBook(bookId: Long) {
        entries.remove(bookId)
    }

    fun evictBooks(bookIds: Collection<Long>) {
        for (id in bookIds) {
            evictBook(id)
        }
    }

    fun clear() {
        entries.clear()
    }
}
