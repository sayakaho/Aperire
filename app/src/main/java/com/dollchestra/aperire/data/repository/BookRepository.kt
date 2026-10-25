package com.dollchestra.aperire.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookManifestEntity
import com.dollchestra.aperire.data.db.ReadingHistoryEntity
import com.dollchestra.aperire.data.db.ReadingProgressEntity
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.library.ReadingHistoryEntry
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.library.ReadingSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 核心图书实体、章节索引、双游标阅读进度与历史会话的持久化与一级热缓存仓储。
 *
 * 职责与业务边界：
 * - 负责图书主表元数据、章节列表、双游标阅读进度与阅读历史的持久化 SSOT 与极速查询；
 * - 维护一级热缓存，消除高频阅读与翻页时的 SQLite 穿透开销；
 * - 明确不负责书籍文件的导入解包与防重入库（归属于 [BookIngestionPipeline]）；
 * - 明确不负责存量文件的物理探针巡检与原位修改自愈（归属于 [BookIntegrityHealer]）；
 * - 明确不负责正文文本块排版读取与封面下采样解码（归属于 [BookContentLoader]）。
 */
class BookRepository(
    private val context: Context,
    internal val cache: BookMemoryCache = BookMemoryCache()
) {

    companion object {
        const val DEFAULT_INITIAL_BOOKS_LIMIT = 20

        private const val PROGRESS_THROTTLE_WINDOW_MS = 5000L
        private const val PROGRESS_MIN_CHAR_OFFSET_DELTA = 64
        private const val PROGRESS_MIN_CHAPTER_PROGRESS_DELTA = 0.05f
    }

    private val db = AppDatabase.getInstance(context)
    private val bookDao = db.bookDao()
    private val readingHistoryDao = db.readingHistoryDao()

    /**
     * 同步探查当前进程级热缓存中的图书快照，不触发挂起 I/O 或数据库回退。
     */
    fun peekBook(bookId: Long): Book? = cache.getBook(bookId)

    /**
     * 同步探查当前进程级热缓存中的章节列表快照。
     */
    fun peekChapters(bookId: Long): List<Chapter>? = cache.getChapters(bookId)

    /**
     * 同步探查当前进程级热缓存中的阅读进度快照。
     */
    fun peekProgress(bookId: Long): ReadingProgress? = cache.getProgress(bookId)

    /**
     * 响应式监听书架上的全量图书列表。
     *
     * 每次发射时会自动同步填充进程级一级热缓存。
     */
    fun getAllBooks(): Flow<List<Book>> {
        return bookDao.getAllBooks().map { list ->
            val domainBooks = list.map { it.toDomain() }
            cache.putBooks(domainBooks)
            domainBooks
        }
    }

    /**
     * 同步快速查询首屏有限数量的书籍列表（用于冷启动极速呈现，规避 Flow 建立时延）。
     */
    suspend fun getInitialBooks(limit: Int = DEFAULT_INITIAL_BOOKS_LIMIT): List<Book> = withContext(Dispatchers.IO) {
        val domainBooks = bookDao.getInitialBooks(limit).map { it.toDomain() }
        cache.putBooks(domainBooks)
        domainBooks
    }

    /**
     * 获取指定单本书籍详情及伴生清单（目录树、描述与插图清单）。
     * 优先直接返回完整加载的内存热缓存；未命中时穿透查询数据库并回填热缓存。
     */
    suspend fun getBook(bookId: Long): Book? = withContext(Dispatchers.IO) {
        if (cache.isFullyLoaded(bookId)) {
            val cached = cache.getBook(bookId)
            if (cached != null) {
                return@withContext cached
            }
        }
        val entity = bookDao.getBookById(bookId) ?: return@withContext null
        val manifest = bookDao.getManifest(bookId)
        val domain = entity.toDomain(manifest)
        cache.putBook(domain, includesManifest = true)
        domain
    }

    /**
     * 彻底删除指定书籍及其关联资源。
     *
     * 副作用：
     * 1. 若为沙盒副本书籍，物理删除沙盒中的源文件；
     * 2. 若存在已提取的封面文件，物理删除 `covers/` 下的封面文件；
     * 3. 级联删除 Room 数据库中的书籍表、章节表与阅读进度记录；
     * 4. 驱逐该书籍的全部内存热缓存。
     */
    suspend fun deleteBook(bookId: Long) = deleteBooks(listOf(bookId))

    suspend fun deleteBooks(bookIds: Collection<Long>) = withContext(Dispatchers.IO) {
        if (bookIds.isEmpty()) return@withContext
        val books = bookIds.mapNotNull { bookDao.getBookById(it) }
        for (book in books) {
            val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, book.fileUri)
            if (sandboxFile != null && sandboxFile.exists()) {
                sandboxFile.delete()
            }
            if (book.coverPath != null) {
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

    /**
     * 获取指定书籍的结构化章节列表。
     *
     * 优先走内存热缓存；未命中则查库并更新热缓存。
     */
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
     * 状态驱动的阅读进度持久化策略。
     *
     * 契约与并发保证：
     * 1. 内存一级缓存无条件即时更新，确保全应用读取进度零延迟；
     * 2. 状态驱动写入防抖节流：章内微小位移且在 [PROGRESS_THROTTLE_WINDOW_MS] 时间窗口内直接跳过 SQLite 写事务；
     * 3. 跨章切换、显著位移或 [force] 为 true 时立即落盘；
     * 4. 严格解耦：常规翻页时纯粹操作 reading_progress 表，绝对不触碰 books 表的 lastReadAt 字段，
     *    杜绝引发后台回退栈书架列表订阅 Flow (getAllBooks) 全量触发查询与重绘。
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
                val offsetDiff = kotlin.math.abs(lastSaved.resumeCharOffset - progress.resumeCharOffset)
                val progressDiff = kotlin.math.abs(lastSaved.resumeChapterProgress - progress.resumeChapterProgress)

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

    /**
     * 将开书预热阶段异步收集到的完整有序画廊与精确字数回写至伴生清单与书籍主表。
     */
    suspend fun saveHarvestedMetadata(
        bookId: Long,
        illustrations: List<com.dollchestra.aperire.domain.book.BookIllustration>,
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
        val cached = cache.getBook(bookId)
        if (cached != null) {
            cache.putBook(
                cached.copy(
                    illustrationsJson = illustrationsJson ?: cached.illustrationsJson,
                    wordCount = if (wordCount > 0L) wordCount else cached.wordCount
                ),
                includesManifest = true
            )
        }
    }

    /**
     * 独立显式更新书籍最近阅读时间戳。
     *
     * 仅供在进入或退出阅读会话时显式更新书籍活跃时间，避免常规翻页持久化时修改 books 表。
     */
    suspend fun updateLastRead(
        bookId: Long,
        timestamp: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        bookDao.updateLastRead(bookId, timestamp)
        val cached = cache.getBook(bookId)
        if (cached != null) {
            cache.putBook(cached.copy(lastReadAt = timestamp))
        }
    }

    /**
     * 仅重置书籍的阅读游标与已读进度至起点，保留其 `lastReadAt` 与阅读历史时长记录。
     */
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

    /**
     * 批量导入阅读会话记录，并以会话中的最晚结束时间更新对应书籍的最近阅读时间。
     */
    suspend fun insertReadingSessions(sessions: List<ReadingSession>) = withContext(Dispatchers.IO) {
        if (sessions.isEmpty()) return@withContext
        db.withTransaction {
            readingHistoryDao.insertHistories(sessions.map { ReadingHistoryEntity.fromDomain(it) })
            sessions.groupBy { it.bookId }.forEach { (bookId, list) ->
                val maxEnd = list.maxOf { it.endedAt }
                val updated = bookDao.updateLastReadIfNewer(bookId, maxEnd)
                if (updated > 0) {
                    cache.getBook(bookId)?.let { cached ->
                        cache.putBook(cached.copy(lastReadAt = maxEnd))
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
                    cache.putBook(cached.copy(lastReadAt = session.endedAt))
                }
            }
        }
    }
}
