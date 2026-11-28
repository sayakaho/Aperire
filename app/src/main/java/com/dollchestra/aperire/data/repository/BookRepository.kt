package com.dollchestra.aperire.data.repository

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.collection.LruCache
import androidx.room.withTransaction
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookDao
import com.dollchestra.aperire.data.db.BookEntity
import com.dollchestra.aperire.data.db.BookManifestEntity
import com.dollchestra.aperire.data.db.ReadingHistoryDao
import com.dollchestra.aperire.data.db.ReadingHistoryEntity
import com.dollchestra.aperire.data.db.ReadingProgressEntity
import com.dollchestra.aperire.data.parser.BookArchiveOpener
import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.data.parser.epub.EpubParser
import com.dollchestra.aperire.data.parser.mobi.MobiArchive
import com.dollchestra.aperire.data.parser.mobi.MobiParser
import com.dollchestra.aperire.data.parser.txt.TxtParser
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFileNotFoundException
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.CoverProbeState
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.library.ReadingSession
import com.dollchestra.aperire.domain.reader.BookSearchMatch
import com.dollchestra.aperire.ui.reader.engine.BookSessionPool
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class PreparedShareBook(
    val file: File,
    val fileName: String,
    val mimeType: String
)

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
        const val DEFAULT_SEARCH_MAX_RESULTS = 200

        private const val PROGRESS_THROTTLE_WINDOW_MS = 5000L
        private const val PROGRESS_MIN_CHAR_OFFSET_DELTA = 64
        private const val PROGRESS_MIN_CHAPTER_PROGRESS_DELTA = 0.05f
        private const val PROGRESS_LOCK_STRIPES = 64
        private const val PROGRESS_LOCK_MASK = PROGRESS_LOCK_STRIPES - 1
        private const val COVER_MEMORY_CACHE_MAX_BYTES = 24 * 1024 * 1024
        private const val BACKDROP_MAX_DIMENSION_PX = 96
        private const val BACKDROP_STACK_BLUR_RADIUS = 10
    }

    data class CoverBitmapBundle(
        val cover: Bitmap,
        val backdrop: Bitmap,
        val requestedWidth: Int = cover.width,
        val requestedHeight: Int = cover.height,
    ) {
        fun satisfies(reqWidth: Int, reqHeight: Int): Boolean {
            val isReusable = !cover.isRecycled && !backdrop.isRecycled
            return isReusable && requestedWidth >= reqWidth && requestedHeight >= reqHeight
        }
    }

    internal val cache = BookMemoryCache()
    private val coverBitmapCache = object : LruCache<Long, CoverBitmapBundle>(COVER_MEMORY_CACHE_MAX_BYTES) {
        override fun sizeOf(key: Long, value: CoverBitmapBundle): Int {
            return (value.cover.allocationByteCount + value.backdrop.allocationByteCount).coerceAtLeast(1)
        }
    }
    private val progressMutexStripes = Array(PROGRESS_LOCK_STRIPES) { Mutex() }
    private val progressSequenceCounter = AtomicLong(0L)
    private val latestAppliedProgressSeqs = ConcurrentHashMap<Long, Long>()

    private fun progressMutexFor(bookId: Long): Mutex =
        progressMutexStripes[bookId.hashCode() and PROGRESS_LOCK_MASK]

    fun peekBook(bookId: Long): Book? = cache.getBook(bookId)

    fun peekChapters(bookId: Long): List<Chapter>? = cache.getChapters(bookId)

    fun peekProgress(bookId: Long): ReadingProgress? = cache.getProgress(bookId)

    fun trimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            coverBitmapCache.evictAll()
        } else if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            coverBitmapCache.trimToSize(COVER_MEMORY_CACHE_MAX_BYTES / 2)
        }
    }

    suspend fun readEpubEntryBytes(bookId: Long, entryPath: String): ByteArray? = withContext(ioDispatcher) {
        if (entryPath.isBlank()) return@withContext null
        val book = getBook(bookId) ?: return@withContext null
        if (!BookFormat.isArchiveFormat(book.format)) return@withContext null
        runCatching {
            BookArchiveOpener.open(context, book.fileUri, book.format).use { archive ->
                if (archive.hasEntry(entryPath)) archive.readBytes(entryPath) else null
            }
        }.getOrNull()
    }

    fun getAllBooks(): Flow<List<Book>> {
        return bookDao.getAllBooks().map { list ->
            val domainBooks = list.map { it.toDomain() }
            cache.putBooks(domainBooks)
            domainBooks
        }
    }

    fun observeAllBooksIncludingRemoved(): Flow<List<Book>> {
        return bookDao.observeAllBooksIncludingRemoved().map { list ->
            val domainBooks = list.map { it.toDomain() }
            cache.putBooks(domainBooks)
            domainBooks
        }
    }

    suspend fun getAllBooksIncludingRemovedSnapshot(): List<Book> = withContext(ioDispatcher) {
        bookDao.getAllBooksIncludingRemovedSnapshot().map { it.toDomain() }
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

    fun observeBook(bookId: Long): Flow<Book?> {
        return bookDao.observeBookWithManifest(bookId)
            .map { relation ->
                val domain = relation?.toDomain()
                if (domain != null) {
                    // 仅在清单已落盘或书籍已移出书架时标记 includesManifest，避免阻断 ensureBookMetadata 的按需回填
                    cache.putBook(
                        domain,
                        includesManifest = relation.manifest != null || domain.isRemovedFromShelf
                    )
                }
                domain
            }
            .distinctUntilChanged()
    }

    suspend fun deleteBook(bookId: Long) = deleteBooks(listOf(bookId))

    /**
     * 将书籍移出书架并释放本地正文与章节缓存，同时保留封面、阅读历史、双轨进度、书签与分类归属。
     */
    suspend fun deleteBooks(bookIds: Collection<Long>) = withContext(ioDispatcher) {
        val distinctIds = bookIds.distinct()
        if (distinctIds.isEmpty()) return@withContext

        val removedAt = System.currentTimeMillis()
        val booksToRemove = db.withTransaction {
            val existing = distinctIds.mapNotNull { bookDao.getBookById(it) }
            if (existing.isEmpty()) return@withTransaction emptyList()
            val existingIds = existing.map { it.id }
            readingHistoryDao.backfillChapterTitlesForBooks(existingIds)
            bookDao.deleteChaptersByBookIds(existingIds)
            bookDao.deleteManifestsByBookIds(existingIds)
            bookDao.markBooksRemoved(existingIds, removedAt)
            existing
        }
        if (booksToRemove.isEmpty()) return@withContext

        withContext(NonCancellable) {
            for (book in booksToRemove) {
                progressMutexFor(book.id).withLock {
                    latestAppliedProgressSeqs[book.id] = progressSequenceCounter.incrementAndGet()
                    cache.evictBook(book.id)
                    BookSessionPool.evict(book.id)
                }
                deleteSandboxBookFile(book)
            }
        }
    }

    suspend fun purgeBook(bookId: Long) = purgeBooks(listOf(bookId))

    /**
     * 物理销毁书籍主记录，经由外键级联彻底清除其阅读历史、进度、书签、分类归属及封面文件。
     */
    suspend fun purgeBooks(bookIds: Collection<Long>) = withContext(ioDispatcher) {
        val distinctIds = bookIds.distinct()
        if (distinctIds.isEmpty()) return@withContext

        val booksToPurge = db.withTransaction {
            val existing = distinctIds.mapNotNull { bookDao.getBookById(it) }
            if (existing.isEmpty()) return@withTransaction emptyList()
            bookDao.deleteBooks(existing.map { it.id })
            existing
        }
        if (booksToPurge.isEmpty()) return@withContext

        withContext(NonCancellable) {
            for (book in booksToPurge) {
                progressMutexFor(book.id).withLock {
                    latestAppliedProgressSeqs[book.id] = progressSequenceCounter.incrementAndGet()
                    cache.evictBook(book.id)
                    coverBitmapCache.remove(book.id)
                    BookSessionPool.evict(book.id)
                }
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

    suspend fun saveProgressBatch(
        progresses: List<ReadingProgress>,
        updateLastReads: Map<Long, Long> = emptyMap()
    ) {
        if (progresses.isEmpty() && updateLastReads.isEmpty()) return
        withContext(ioDispatcher) {
            db.withTransaction {
                if (progresses.isNotEmpty()) {
                    val entities = progresses.map { ReadingProgressEntity.fromDomain(it) }
                    bookDao.upsertProgresses(entities)
                    val now = clock()
                    for (p in progresses) {
                        cache.putProgress(p)
                        cache.setLastPersistedProgress(p.bookId, p, now)
                    }
                }
                for ((bookId, lastReadAt) in updateLastReads) {
                    bookDao.updateLastRead(bookId, lastReadAt)
                    cache.updateBookIfPresent(bookId) { it.copy(lastReadAt = lastReadAt) }
                }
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
        wordCount: Long,
        persistIllustrations: Boolean = true
    ) = withContext(ioDispatcher) {
        val illustrationsJson = if (persistIllustrations) Json.encodeToString(illustrations) else null
        db.withTransaction {
            if (illustrationsJson != null) {
                val updatedRows = bookDao.updateIllustrations(bookId, illustrationsJson)
                if (updatedRows == 0) {
                    val existingTocJson = bookDao.getManifest(bookId)?.tocJson
                        ?: cache.getBook(bookId)?.tocJson
                    bookDao.upsertManifest(
                        BookManifestEntity(
                            bookId = bookId,
                            tocJson = existingTocJson,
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

    /**
     * 将已上传至云盘的本地书籍关联为云端来源，与云盘书库去重互通；保留本地文件供离线阅读。
     */
    suspend fun bindCloudSource(
        bookId: Long,
        sourceUri: String,
        sourceDisplayPath: String
    ): Boolean = withContext(ioDispatcher) {
        val normalizedUri = sourceUri.trim()
        val normalizedDisplayPath = sourceDisplayPath.trim()
        if (normalizedUri.isEmpty()) return@withContext false

        val updatedDomain = db.withTransaction {
            val existing = bookDao.getBookById(bookId) ?: return@withTransaction null
            val conflict = bookDao.getBookBySourceUri(normalizedUri)
            if (conflict != null && conflict.id != bookId) {
                return@withTransaction null
            }
            val updated = existing.copy(
                sourceUri = normalizedUri,
                sourceDisplayPath = normalizedDisplayPath.ifBlank { existing.sourceDisplayPath }
            )
            bookDao.updateBook(updated)
            val currentManifest = bookDao.getManifest(bookId)
            updated.toDomain(currentManifest)
        } ?: return@withContext false

        cache.updateBookIfPresent(bookId) { cached ->
            cached.copy(
                sourceUri = updatedDomain.sourceUri,
                sourceDisplayPath = updatedDomain.sourceDisplayPath
            )
        }
        true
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

    suspend fun markAsFinished(bookId: Long) {
        val seq = progressSequenceCounter.incrementAndGet()
        withContext(ioDispatcher) {
            progressMutexFor(bookId).withLock {
                val latestSeq = latestAppliedProgressSeqs[bookId] ?: 0L
                if (seq < latestSeq) {
                    return@withLock
                }
                val book = bookDao.getBookById(bookId)
                val chapters = cache.getChapters(bookId)
                    ?: bookDao.getChapters(bookId).map { it.toDomain() }
                val totalChapters = chapters.size.takeIf { it > 0 } ?: (book?.totalChapters ?: 1)
                val lastChapterIndex = (totalChapters - 1).coerceAtLeast(0)
                val lastChapterOffset = chapters.getOrNull(lastChapterIndex)
                    ?.charCount
                    ?.toInt()
                    ?.coerceAtLeast(0)
                    ?: 0
                val now = clock()
                val finishedEntity = ReadingProgressEntity(
                    bookId = bookId,
                    resumeChapterIndex = lastChapterIndex,
                    resumeCharOffset = lastChapterOffset,
                    resumeChapterProgress = 1f,
                    resumeProgressPercent = 1f,
                    readChapterIndex = lastChapterIndex,
                    readCharOffset = lastChapterOffset,
                    readChapterProgress = 1f,
                    readProgressPercent = 1f,
                    updatedAt = now
                )
                bookDao.upsertProgress(finishedEntity)
                latestAppliedProgressSeqs[bookId] = seq
                cache.putAndMarkPersistedProgress(finishedEntity.toDomain(), now)
            }
        }
    }

    suspend fun exportBookToUri(bookId: Long, destinationUri: Uri): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            val book = getBook(bookId) ?: throw BookFileNotFoundException("book:$bookId")
            if (book.isRemovedFromShelf || book.fileUri.isBlank()) {
                throw BookFileNotFoundException(book.fileUri.ifBlank { "book:$bookId" })
            }
            BookStorageHelper.exportBookToUri(context, book.fileUri, destinationUri)
        }
    }

    suspend fun prepareShareableBookFile(bookId: Long): Result<PreparedShareBook> = withContext(ioDispatcher) {
        runCatching {
            val book = getBook(bookId) ?: throw BookFileNotFoundException("book:$bookId")
            if (book.isRemovedFromShelf || book.fileUri.isBlank()) {
                throw BookFileNotFoundException(book.fileUri.ifBlank { "book:$bookId" })
            }
            val fileName = BookStorageHelper.resolveExportFileName(
                title = book.title,
                originalFileName = book.originalFileName,
                format = book.format
            )
            val mimeType = BookStorageHelper.resolveBookMimeType(book.format)
            val stagedFile = BookStorageHelper.stageShareableBookFile(context, book.fileUri, fileName)
            PreparedShareBook(
                file = stagedFile,
                fileName = fileName,
                mimeType = mimeType
            )
        }
    }

    internal fun evictCoverBitmap(bookId: Long) {
        coverBitmapCache.remove(bookId)
    }

    fun observeReadingSessions(): Flow<List<ReadingSession>> {
        return readingHistoryDao.observeAllSessions().map { list -> list.map { it.toDomain() } }
    }

    fun observeReadingSessionsForBook(bookId: Long): Flow<List<ReadingSession>> {
        return readingHistoryDao.observeSessionsForBook(bookId).map { list -> list.map { it.toDomain() } }
    }

    fun observeChapterTitleMap(): Flow<Map<Pair<Long, Int>, String>> {
        return bookDao.observeAllChapterTitles().map { rows ->
            val result = HashMap<Pair<Long, Int>, String>(rows.size)
            for (row in rows) {
                result[row.bookId to row.index] = row.title
            }
            result
        }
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
        val enriched = if (session.startChapterTitle.isNullOrBlank() || session.endChapterTitle.isNullOrBlank()) {
            val cachedChapters = cache.getChapters(session.bookId)
            val resolvedStart = session.startChapterTitle?.takeIf { it.isNotBlank() }
                ?: cachedChapters?.getOrNull(session.startChapterIndex)?.title
                ?: bookDao.getChapter(session.bookId, session.startChapterIndex)?.title
            val resolvedEnd = session.endChapterTitle?.takeIf { it.isNotBlank() }
                ?: cachedChapters?.getOrNull(session.endChapterIndex)?.title
                ?: bookDao.getChapter(session.bookId, session.endChapterIndex)?.title
            session.copy(
                startChapterTitle = resolvedStart,
                endChapterTitle = resolvedEnd
            )
        } else {
            session
        }
        val updatedLastRead = db.withTransaction {
            readingHistoryDao.insertHistory(ReadingHistoryEntity.fromDomain(enriched))
            bookDao.updateLastReadIfNewer(enriched.bookId, enriched.endedAt) > 0
        }
        if (updatedLastRead) {
            cache.updateBookIfPresent(enriched.bookId) { cached ->
                cached.copy(lastReadAt = maxOf(cached.lastReadAt, enriched.endedAt))
            }
        }
    }

    /**
     * 获取或按需从 EPUB 归档提取封面图像，并回写 [CoverProbeState] 与一级缓存。
     * 处于 [CoverProbeState.MISSING] 的书籍直接短路，避免重复解压探测。
     */
    suspend fun getOrExtractCoverFile(bookId: Long): File? = withContext(ioDispatcher) {
        val cachedBook = cache.getBook(bookId)
        if (cachedBook?.coverProbeState == CoverProbeState.MISSING) return@withContext null
        val cachedPath = cachedBook?.coverPath
        if (cachedPath != null) {
            val cachedFile = File(context.filesDir, cachedPath)
            if (cachedFile.isFile && cachedFile.length() > 0L) {
                if (cachedBook.coverProbeState == CoverProbeState.READY) {
                    return@withContext cachedFile
                }
            }
        }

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

        // 已移出书架的书籍不再持有本地正文归档，封面文件缺失时直接短路。
        if (book.removedAt != null || book.fileUri.isBlank()) {
            return@withContext null
        }

        if (!BookFormat.isArchiveFormat(book.format)) {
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
            val rawCoverBytes = BookArchiveOpener.open(context, book.fileUri, book.format).use { archive ->
                when (archive) {
                    is EpubArchive -> EpubParser.readCoverBytes(archive)
                    is MobiArchive -> MobiParser.readCoverBytes(archive)
                    else -> null
                }
            }
            if (rawCoverBytes != null && rawCoverBytes.isNotEmpty()) {
                val encoded = runCatching {
                    BookStorageHelper.writeNormalizedCover(rawCoverBytes, stagingFile)
                    true
                }.getOrDefault(false)
                if (encoded && stagingFile.isFile && stagingFile.length() > 0L) {
                    if (BookStorageHelper.commitStagingFile(stagingFile, coverFile)) {
                        updateCoverState(book, targetRelative, CoverProbeState.READY)
                        return@withContext coverFile
                    }
                    return@withContext null
                }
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
            coverBitmapCache.remove(bookId)
        }
    }

    suspend fun readCoverBytes(bookId: Long): ByteArray? = withContext(ioDispatcher) {
        val file = getOrExtractCoverFile(bookId) ?: return@withContext null
        runCatching { file.readBytes() }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    /**
     * 使用本地图片 URI 替换书籍封面，以版本化文件名原子写入并清理旧封面文件，确保 Coil 与内存缓存即时失效。
     */
    suspend fun replaceBookCoverFromUri(bookId: Long, sourceUri: Uri): Result<Book> = withContext(ioDispatcher) {
        replaceBookCoverInternal(bookId) { stagingFile ->
            val source = ImageDecoder.createSource(context.contentResolver, sourceUri)
            BookStorageHelper.writeNormalizedCover(source, stagingFile)
        }
    }

    /**
     * 使用原始图片字节流（书内插画、网络抓取或剪贴板图像）替换书籍封面。
     */
    suspend fun replaceBookCoverFromBytes(bookId: Long, rawBytes: ByteArray): Result<Book> = withContext(ioDispatcher) {
        if (rawBytes.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Empty image bytes"))
        }
        replaceBookCoverInternal(bookId) { stagingFile ->
            BookStorageHelper.writeNormalizedCover(rawBytes, stagingFile)
        }
    }

    /**
     * 恢复书籍原始封面：归档格式（EPUB/MOBI）重新提取内嵌封面并写入新版本路径；纯文本格式清空自定义封面。
     */
    suspend fun restoreOriginalBookCover(bookId: Long): Result<Book> = withContext(ioDispatcher) {
        runCatching {
            val book = getBook(bookId)
                ?: throw IllegalStateException("Book $bookId not found")
            val uuid = book.bookUuid.ifBlank { "book_$bookId" }

            if (!BookFormat.isArchiveFormat(book.format) || book.fileUri.isBlank()) {
                BookStorageHelper.deleteStaleBookCovers(context, uuid, keepRelativePath = null)
                updateCoverState(bookId, null, CoverProbeState.MISSING)
                return@runCatching book.copy(coverPath = null, coverProbeState = CoverProbeState.MISSING)
            }

            val coversDir = File(context.filesDir, BookStorageHelper.COVERS_DIR).apply { mkdirs() }
            val nextRelativePath = BookStorageHelper.resolveVersionedCoverRelativePath(uuid, clock())
            val targetFile = File(context.filesDir, nextRelativePath)
            val stagingFile = File.createTempFile(
                "${targetFile.name}.",
                BookStorageHelper.TEMP_FILE_SUFFIX,
                coversDir
            )
            try {
                val rawCoverBytes = BookArchiveOpener.open(context, book.fileUri, book.format).use { archive ->
                    when (archive) {
                        is EpubArchive -> EpubParser.readCoverBytes(archive)
                        is MobiArchive -> MobiParser.readCoverBytes(archive)
                        else -> null
                    }
                }
                if (rawCoverBytes != null && rawCoverBytes.isNotEmpty()) {
                    BookStorageHelper.writeNormalizedCover(rawCoverBytes, stagingFile)
                    if (!BookStorageHelper.commitStagingFile(stagingFile, targetFile)) {
                        throw IOException("Failed to commit restored cover file")
                    }
                    BookStorageHelper.deleteStaleBookCovers(context, uuid, keepRelativePath = nextRelativePath)
                    updateCoverState(bookId, nextRelativePath, CoverProbeState.READY)
                    book.copy(coverPath = nextRelativePath, coverProbeState = CoverProbeState.READY)
                } else {
                    BookStorageHelper.deleteStaleBookCovers(context, uuid, keepRelativePath = null)
                    updateCoverState(bookId, null, CoverProbeState.MISSING)
                    book.copy(coverPath = null, coverProbeState = CoverProbeState.MISSING)
                }
            } finally {
                if (stagingFile.exists()) {
                    stagingFile.delete()
                }
            }
        }
    }

    private suspend fun replaceBookCoverInternal(
        bookId: Long,
        writeStaging: (File) -> Unit
    ): Result<Book> = runCatching {
        val book = getBook(bookId)
            ?: throw IllegalStateException("Book $bookId not found")
        val uuid = book.bookUuid.ifBlank { "book_$bookId" }
        val coversDir = File(context.filesDir, BookStorageHelper.COVERS_DIR).apply { mkdirs() }
        val nextRelativePath = BookStorageHelper.resolveVersionedCoverRelativePath(uuid, clock())
        val targetFile = File(context.filesDir, nextRelativePath)
        val stagingFile = File.createTempFile(
            "${targetFile.name}.",
            BookStorageHelper.TEMP_FILE_SUFFIX,
            coversDir
        )
        try {
            writeStaging(stagingFile)
            if (!BookStorageHelper.commitStagingFile(stagingFile, targetFile)) {
                throw IOException("Failed to commit custom cover file")
            }
        } finally {
            if (stagingFile.exists()) {
                stagingFile.delete()
            }
        }
        BookStorageHelper.deleteStaleBookCovers(context, uuid, keepRelativePath = nextRelativePath)
        updateCoverState(bookId, nextRelativePath, CoverProbeState.READY)
        book.copy(coverPath = nextRelativePath, coverProbeState = CoverProbeState.READY)
    }

    fun peekCoverBitmaps(bookId: Long): CoverBitmapBundle? = coverBitmapCache.get(bookId)

    suspend fun loadCoverBitmaps(bookId: Long, reqWidth: Int, reqHeight: Int): CoverBitmapBundle? = withContext(ioDispatcher) {
        coverBitmapCache.get(bookId)?.let { cached ->
            if (cached.satisfies(reqWidth, reqHeight)) {
                return@withContext cached
            }
        }
        val file = getOrExtractCoverFile(bookId) ?: return@withContext null
        val coverBytes = runCatching { file.readBytes() }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return@withContext null
        val decoded = BookStorageHelper.decodeSampledBitmap(coverBytes, reqWidth, reqHeight) ?: return@withContext null
        val backdrop = createPreblurredBackdropBitmap(coverBytes) ?: return@withContext null
        CoverBitmapBundle(
            cover = decoded,
            backdrop = backdrop,
            requestedWidth = reqWidth,
            requestedHeight = reqHeight
        ).also { bundle ->
            coverBitmapCache.put(bookId, bundle)
        }
    }

    suspend fun loadCoverBitmap(bookId: Long, reqWidth: Int, reqHeight: Int): Bitmap? {
        return loadCoverBitmaps(bookId, reqWidth, reqHeight)?.cover
    }

    private fun createPreblurredBackdropBitmap(coverBytes: ByteArray): Bitmap? {
        val decoded = BookStorageHelper.decodeSampledBitmap(
            bytes = coverBytes,
            reqWidth = BACKDROP_MAX_DIMENSION_PX,
            reqHeight = BACKDROP_MAX_DIMENSION_PX,
            allocator = ImageDecoder.ALLOCATOR_SOFTWARE,
            mutable = true
        ) ?: return null
        val working = if (decoded.config == Bitmap.Config.ARGB_8888 && decoded.isMutable) {
            decoded
        } else {
            val copy = decoded.copy(Bitmap.Config.ARGB_8888, true)
            decoded.recycle()
            copy
        }
        stackBlurInPlace(working, BACKDROP_STACK_BLUR_RADIUS)
        return working
    }

    suspend fun getChapterSnippet(
        bookId: Long,
        chapterIndex: Int,
        maxLength: Int = DEFAULT_SNIPPET_MAX_LENGTH
    ): String = withContext(ioDispatcher) {
        val (book, chapter) = resolveBookAndChapter(bookId, chapterIndex) ?: return@withContext ""

        if (BookFormat.isArchiveFormat(book.format)) {
            val paths = chapter.resourcePaths.ifEmpty {
                listOf(chapter.primaryResourcePath)
            }
            if (paths.isEmpty()) return@withContext ""
            BookArchiveOpener.open(context, book.fileUri, book.format).use { openedArchive ->
                EpubParser.extractChapterSnippet(openedArchive, paths, maxLength)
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

    suspend fun getChapterBlocks(
        bookId: Long,
        chapterIndex: Int
    ): List<String> = withContext(ioDispatcher) {
        val (book, chapter) = resolveBookAndChapter(bookId, chapterIndex) ?: return@withContext emptyList()
        if (chapter.isCover) return@withContext emptyList()

        if (BookFormat.isArchiveFormat(book.format)) {
            BookArchiveOpener.open(context, book.fileUri, book.format).use { archive ->
                EpubParser.extractChapterBlocks(archive, chapter)
            }
        } else {
            val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, book.fileUri)
            if (sandboxFile != null) {
                FileInputStream(sandboxFile).channel.use { channel ->
                    TxtParser.extractChapterBlocks(channel, book.charset, chapter)
                }
            } else {
                BookStorageHelper.openFileDescriptor(context, book.fileUri).use { pfd ->
                    FileInputStream(pfd.fileDescriptor).channel.use { channel ->
                        TxtParser.extractChapterBlocks(channel, book.charset, chapter)
                    }
                }
            }
        }
    }

    data class BookSearchBatch(
        val searchedChapters: Int,
        val totalChapters: Int,
        val matches: List<BookSearchMatch>,
        val truncated: Boolean
    )

    suspend fun searchBook(
        bookId: Long,
        query: String,
        maxResults: Int = DEFAULT_SEARCH_MAX_RESULTS,
        onProgress: ((BookSearchBatch) -> Unit)? = null
    ): BookSearchBatch = withContext(ioDispatcher) {
        val trimmed = query.trim()
        if (trimmed.isEmpty() || maxResults <= 0) {
            return@withContext BookSearchBatch(0, 0, emptyList(), false)
        }
        val book = getBook(bookId) ?: return@withContext BookSearchBatch(0, 0, emptyList(), false)
        val chapters = getChapters(bookId)
        if (chapters.isEmpty()) {
            return@withContext BookSearchBatch(0, 0, emptyList(), false)
        }

        val collected = ArrayList<BookSearchMatch>()
        var truncated = false
        val total = chapters.size
        val emitInterval = (total / 12).coerceIn(1, 20)

        fun reportIfNeeded(scanned: Int, force: Boolean = false) {
            if (onProgress == null) return
            if (force || scanned % emitInterval == 0) {
                onProgress(
                    BookSearchBatch(
                        searchedChapters = scanned,
                        totalChapters = total,
                        matches = collected.toList(),
                        truncated = truncated
                    )
                )
            }
        }

        if (BookFormat.isArchiveFormat(book.format)) {
            BookArchiveOpener.open(context, book.fileUri, book.format).use { archive ->
                for ((idx, chapter) in chapters.withIndex()) {
                    currentCoroutineContext().ensureActive()
                    val remaining = maxResults - collected.size
                    if (remaining <= 0) {
                        truncated = true
                        break
                    }
                    val chapterMatches = EpubParser.searchChapter(archive, chapter, trimmed, remaining + 1)
                    if (chapterMatches.size > remaining) {
                        collected.addAll(chapterMatches.take(remaining))
                        truncated = true
                        reportIfNeeded(idx + 1, force = true)
                        break
                    } else if (chapterMatches.isNotEmpty()) {
                        collected.addAll(chapterMatches)
                        reportIfNeeded(idx + 1, force = true)
                    } else {
                        reportIfNeeded(idx + 1)
                    }
                }
            }
        } else {
            val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, book.fileUri)
            val scanChannel: suspend (java.nio.channels.FileChannel) -> Unit = { channel ->
                for ((idx, chapter) in chapters.withIndex()) {
                    currentCoroutineContext().ensureActive()
                    val remaining = maxResults - collected.size
                    if (remaining <= 0) {
                        truncated = true
                        break
                    }
                    val chapterMatches = TxtParser.searchChapter(channel, book.charset, chapter, trimmed, remaining + 1)
                    if (chapterMatches.size > remaining) {
                        collected.addAll(chapterMatches.take(remaining))
                        truncated = true
                        reportIfNeeded(idx + 1, force = true)
                        break
                    } else if (chapterMatches.isNotEmpty()) {
                        collected.addAll(chapterMatches)
                        reportIfNeeded(idx + 1, force = true)
                    } else {
                        reportIfNeeded(idx + 1)
                    }
                }
            }
            if (sandboxFile != null) {
                FileInputStream(sandboxFile).channel.use { scanChannel(it) }
            } else {
                BookStorageHelper.openFileDescriptor(context, book.fileUri).use { pfd ->
                    FileInputStream(pfd.fileDescriptor).channel.use { scanChannel(it) }
                }
            }
        }

        BookSearchBatch(
            searchedChapters = total,
            totalChapters = total,
            matches = collected,
            truncated = truncated
        ).also { onProgress?.invoke(it) }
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

    private fun deleteSandboxBookFile(book: BookEntity) {
        if (book.fileUri.isBlank()) return
        runCatching {
            val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, book.fileUri)
            if (sandboxFile != null && sandboxFile.exists()) {
                sandboxFile.delete()
            }
        }
    }

    private fun deletePhysicalBookAssets(book: BookEntity) {
        deleteSandboxBookFile(book)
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

private fun stackBlurInPlace(bitmap: Bitmap, radius: Int) {
    if (radius < 1) return
    val w = bitmap.width
    val h = bitmap.height
    if (w < 2 || h < 2) return
    val pix = IntArray(w * h)
    bitmap.getPixels(pix, 0, w, 0, 0, w, h)

    val wm = w - 1
    val hm = h - 1
    val wh = w * h
    val div = radius + radius + 1
    val r = IntArray(wh)
    val g = IntArray(wh)
    val b = IntArray(wh)
    val vmin = IntArray(maxOf(w, h))

    var divsum = (div + 1) shr 1
    divsum *= divsum
    val dv = IntArray(256 * divsum)
    for (i in dv.indices) {
        dv[i] = i / divsum
    }

    var yw = 0
    var yi = 0
    val stack = Array(div) { IntArray(3) }
    val r1 = radius + 1

    for (y in 0 until h) {
        var rsum = 0
        var gsum = 0
        var bsum = 0
        var routsum = 0
        var goutsum = 0
        var boutsum = 0
        var rinsum = 0
        var ginsum = 0
        var binsum = 0
        for (i in -radius..radius) {
            val p = pix[yi + minOf(wm, maxOf(i, 0))]
            val sir = stack[i + radius]
            sir[0] = (p and 0xff0000) shr 16
            sir[1] = (p and 0x00ff00) shr 8
            sir[2] = p and 0x0000ff
            val rbs = r1 - abs(i)
            rsum += sir[0] * rbs
            gsum += sir[1] * rbs
            bsum += sir[2] * rbs
            if (i > 0) {
                rinsum += sir[0]
                ginsum += sir[1]
                binsum += sir[2]
            } else {
                routsum += sir[0]
                goutsum += sir[1]
                boutsum += sir[2]
            }
        }
        var stackpointer = radius
        for (x in 0 until w) {
            r[yi] = dv[rsum]
            g[yi] = dv[gsum]
            b[yi] = dv[bsum]
            rsum -= routsum
            gsum -= goutsum
            bsum -= boutsum
            var stackstart = stackpointer - radius + div
            var sir = stack[stackstart % div]
            routsum -= sir[0]
            goutsum -= sir[1]
            boutsum -= sir[2]
            if (y == 0) {
                vmin[x] = minOf(x + radius + 1, wm)
            }
            val p = pix[yw + vmin[x]]
            sir[0] = (p and 0xff0000) shr 16
            sir[1] = (p and 0x00ff00) shr 8
            sir[2] = p and 0x0000ff
            rinsum += sir[0]
            ginsum += sir[1]
            binsum += sir[2]
            rsum += rinsum
            gsum += ginsum
            bsum += binsum
            stackpointer = (stackpointer + 1) % div
            sir = stack[stackpointer % div]
            routsum += sir[0]
            goutsum += sir[1]
            boutsum += sir[2]
            rinsum -= sir[0]
            ginsum -= sir[1]
            binsum -= sir[2]
            yi++
        }
        yw += w
    }

    for (x in 0 until w) {
        var rsum = 0
        var gsum = 0
        var bsum = 0
        var routsum = 0
        var goutsum = 0
        var boutsum = 0
        var rinsum = 0
        var ginsum = 0
        var binsum = 0
        var yp = -radius * w
        for (i in -radius..radius) {
            yi = maxOf(0, yp) + x
            val sir = stack[i + radius]
            sir[0] = r[yi]
            sir[1] = g[yi]
            sir[2] = b[yi]
            val rbs = r1 - abs(i)
            rsum += r[yi] * rbs
            gsum += g[yi] * rbs
            bsum += b[yi] * rbs
            if (i > 0) {
                rinsum += sir[0]
                ginsum += sir[1]
                binsum += sir[2]
            } else {
                routsum += sir[0]
                goutsum += sir[1]
                boutsum += sir[2]
            }
            if (i < hm) {
                yp += w
            }
        }
        yi = x
        var stackpointer = radius
        for (y in 0 until h) {
            pix[yi] = (0xff shl 24) or (dv[rsum] shl 16) or (dv[gsum] shl 8) or dv[bsum]
            rsum -= routsum
            gsum -= goutsum
            bsum -= boutsum
            val stackstart = stackpointer - radius + div
            var sir = stack[stackstart % div]
            routsum -= sir[0]
            goutsum -= sir[1]
            boutsum -= sir[2]
            if (x == 0) {
                vmin[y] = minOf(y + r1, hm) * w
            }
            val p = x + vmin[y]
            sir[0] = r[p]
            sir[1] = g[p]
            sir[2] = b[p]
            rinsum += sir[0]
            ginsum += sir[1]
            binsum += sir[2]
            rsum += rinsum
            gsum += ginsum
            bsum += binsum
            stackpointer = (stackpointer + 1) % div
            sir = stack[stackpointer]
            routsum += sir[0]
            goutsum += sir[1]
            boutsum += sir[2]
            rinsum -= sir[0]
            ginsum -= sir[1]
            binsum -= sir[2]
            yi += w
        }
    }
    bitmap.setPixels(pix, 0, w, 0, 0, w, h)
}
