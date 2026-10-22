package com.dollchestra.aperire.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.entity.BookManifestEntity
import com.dollchestra.aperire.data.db.entity.ReadingHistoryEntity
import com.dollchestra.aperire.data.db.entity.ReadingProgressEntity
import com.dollchestra.aperire.domain.model.Book
import com.dollchestra.aperire.domain.model.Chapter
import com.dollchestra.aperire.domain.model.ReadingHistoryEntry
import com.dollchestra.aperire.domain.model.ReadingProgress
import com.dollchestra.aperire.domain.model.ReadingSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * 核心图书实体、章节索引、双游标阅读进度与历史会话的持久化与一级热缓存仓储。
 *
 * 职责与业务边界：
 * - 负责图书主表元数据、章节列表、双游标阅读进度与阅读历史的持久化 SSOT 与极速查询；
 * - 维护进程级 [ConcurrentHashMap] 一级热缓存，消除高频阅读与翻页时的 SQLite 穿透开销；
 * - 明确不负责书籍文件的导入解包与防重入库（独立归属于 [BookIngestionPipeline]）；
 * - 明确不负责存量文件的物理探针巡检与原位修改自愈（独立归属于 [BookIntegrityHealer]）；
 * - 明确不负责正文文本块排版读取与封面下采样解码（独立归属于 [BookContentLoader]）。
 *
 * 生命周期与托管约束：
 * - 进程级单例，由 [RepositoryProvider] 延迟双检锁全局托管，生命周期贯穿 Application [Context]。
 *
 * 并发与线程安全模型：
 * - 内部热缓存基于 [ConcurrentHashMap] 实现无锁高并发读取；所有数据库写操作均通过 Room `withTransaction` 事务并在 `Dispatchers.IO` 上调度执行，具备强线程安全性。
 */
class BookRepository(private val context: Context) {

    companion object {
        const val DEFAULT_INITIAL_BOOKS_LIMIT = 20

        private val bookMemoryCache = ConcurrentHashMap<Long, Book>()
        private val chaptersMemoryCache = ConcurrentHashMap<Long, List<Chapter>>()
        private val progressMemoryCache = ConcurrentHashMap<Long, ReadingProgress>()
        private val lastPersistedProgress = ConcurrentHashMap<Long, ReadingProgress>()
        private val lastPersistedTime = ConcurrentHashMap<Long, Long>()

        private const val PROGRESS_THROTTLE_WINDOW_MS = 5000L
        private const val PROGRESS_MIN_CHAR_OFFSET_DELTA = 64
        private const val PROGRESS_MIN_CHAPTER_PROGRESS_DELTA = 0.05f

        /**
         * 从进程级热缓存中获取书籍实体。
         *
         * @param bookId 书籍数据库主键 ID
         * @return 命中缓存返回 [Book]，未命中返回 null
         */
        fun getCachedBook(bookId: Long): Book? = bookMemoryCache[bookId]

        /**
         * 将书籍实体置入进程级热缓存。
         *
         * @param book 待缓存的书籍领域模型
         */
        fun putCachedBook(book: Book) {
            bookMemoryCache[book.id] = book
        }

        /**
         * 批量将书籍列表合并入热缓存，保留已有缓存中更完整的扩展清单信息（描述、目录树、插图）。
         *
         * @param books 待批量置入的书籍列表
         */
        fun putCachedBooks(books: List<Book>) {
            for (book in books) {
                val existing = bookMemoryCache[book.id]
                if (existing != null && (existing.description != null || existing.tocJson != null || existing.illustrationsJson != null)) {
                    bookMemoryCache[book.id] = book.copy(
                        description = existing.description,
                        tocJson = existing.tocJson,
                        illustrationsJson = existing.illustrationsJson
                    )
                } else {
                    bookMemoryCache[book.id] = book
                }
            }
        }

        /**
         * 获取指定书籍的已缓存章节列表。
         *
         * @param bookId 书籍数据库主键 ID
         * @return 缓存的章节列表；未命中返回 null
         */
        fun getCachedChapters(bookId: Long): List<Chapter>? = chaptersMemoryCache[bookId]

        /**
         * 将指定书籍的章节列表置入热缓存。
         *
         * @param bookId 书籍数据库主键 ID
         * @param chapters 章节领域模型列表
         */
        fun putCachedChapters(bookId: Long, chapters: List<Chapter>) {
            chaptersMemoryCache[bookId] = chapters
        }

        /**
         * 获取指定书籍的阅读进度热缓存。
         *
         * @param bookId 书籍数据库主键 ID
         * @return 缓存的 [ReadingProgress]，未命中返回 null
         */
        fun getCachedProgress(bookId: Long): ReadingProgress? = progressMemoryCache[bookId]

        /**
         * 更新指定书籍的阅读进度热缓存。
         *
         * @param progress 待置入的最新阅读进度
         */
        fun putCachedProgress(progress: ReadingProgress) {
            progressMemoryCache[progress.bookId] = progress
        }

        /**
         * 驱逐指定书籍的章节列表与阅读进度内存缓存（通常在原位修改自愈或重新扫章后调用）。
         *
         * @param bookId 目标书籍数据库主键 ID
         */
        fun evictChaptersAndProgressCache(bookId: Long) {
            chaptersMemoryCache.remove(bookId)
            progressMemoryCache.remove(bookId)
            lastPersistedProgress.remove(bookId)
            lastPersistedTime.remove(bookId)
        }

        /**
         * 全量驱逐指定书籍的所有内存缓存（书籍详情、章节列表与阅读进度）。
         *
         * @param bookId 目标书籍数据库主键 ID
         */
        fun evictCachedBook(bookId: Long) {
            bookMemoryCache.remove(bookId)
            chaptersMemoryCache.remove(bookId)
            progressMemoryCache.remove(bookId)
            lastPersistedProgress.remove(bookId)
            lastPersistedTime.remove(bookId)
        }
    }

    private val db = AppDatabase.getInstance(context)
    private val bookDao = db.bookDao()
    private val bookManifestDao = db.bookManifestDao()
    private val readingHistoryDao = db.readingHistoryDao()

    /**
     * 响应式监听书架上的全量图书列表。
     *
     * 每次发射时会自动同步填充进程级一级热缓存。
     *
     * @return 包含当前书架所有书籍的响应式数据流 [Flow]
     */
    fun getAllBooks(): Flow<List<Book>> {
        return bookDao.getAllBooks().map { list ->
            val domainBooks = list.map { it.toDomain() }
            putCachedBooks(domainBooks)
            domainBooks
        }
    }

    /**
     * 同步快速查询首屏有限数量的书籍列表（用于冷启动极速呈现，规避 Flow 建立时延）。
     *
     * @param limit 查询限制最大数量，默认为 [DEFAULT_INITIAL_BOOKS_LIMIT]
     * @return 初始的书籍领域模型列表
     */
    suspend fun getInitialBooks(limit: Int = DEFAULT_INITIAL_BOOKS_LIMIT): List<Book> = withContext(Dispatchers.IO) {
        val domainBooks = bookDao.getInitialBooks(limit).map { it.toDomain() }
        putCachedBooks(domainBooks)
        domainBooks
    }

    /**
     * 获取指定单本书籍详情及伴生清单（目录树、描述与插图清单）。
     *
     * 优先直接返回具备完整扩展信息的内存热缓存；未命中时穿透查询数据库并回填热缓存。
     *
     * @param bookId 目标书籍主键 ID
     * @return 组装完整的 [Book] 领域对象；若不存在则返回 null
     */
    suspend fun getBook(bookId: Long): Book? = withContext(Dispatchers.IO) {
        val cached = getCachedBook(bookId)
        if (cached != null && (cached.description != null || cached.tocJson != null || cached.illustrationsJson != null)) {
            return@withContext cached
        }
        val entity = bookDao.getBookById(bookId) ?: return@withContext null
        val manifest = bookManifestDao.getManifest(bookId)
        val domain = entity.toDomain(manifest)
        putCachedBook(domain)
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
     *
     * @param bookId 目标书籍主键 ID
     */
    suspend fun deleteBook(bookId: Long) = withContext(Dispatchers.IO) {
        val book = bookDao.getBookById(bookId)
        if (book != null) {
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
            bookDao.deleteBook(bookId)
            evictCachedBook(bookId)
        }
    }

    /**
     * 获取指定书籍的结构化章节列表。
     *
     * 优先走内存热缓存；未命中则查库并更新热缓存。
     *
     * @param bookId 目标书籍主键 ID
     * @return 顺序排列的 [Chapter] 列表
     */
    suspend fun getChapters(bookId: Long): List<Chapter> = withContext(Dispatchers.IO) {
        getCachedChapters(bookId) ?: bookDao.getChapters(bookId).map { it.toDomain() }.also {
            putCachedChapters(bookId, it)
        }
    }

    // --- 阅读进度与阅读会话历史 ---

    /**
     * 响应式监听所有书籍的阅读进度映射字典。
     *
     * @return 以书籍 ID 为键、[ReadingProgress] 为值的全量映射流
     */
    fun getAllProgress(): Flow<Map<Long, ReadingProgress>> {
        return bookDao.getAllProgress().map { list ->
            list.associate {
                val domain = it.toDomain()
                putCachedProgress(domain)
                it.bookId to domain
            }
        }
    }

    /**
     * 响应式监听单本书籍的阅读进度变化。
     *
     * @param bookId 目标书籍数据库主键 ID
     * @return 单书进度的响应式流；无进度时发射 null
     */
    fun observeProgress(bookId: Long): Flow<ReadingProgress?> {
        return bookDao.observeProgress(bookId).map {
            it?.toDomain()?.also { domain -> putCachedProgress(domain) }
        }
    }

    /**
     * 单次拉取指定书籍的最新阅读进度。
     *
     * @param bookId 目标书籍数据库主键 ID
     * @return 对应的 [ReadingProgress]；尚无阅读记录时返回 null
     */
    suspend fun getProgress(bookId: Long): ReadingProgress? = withContext(Dispatchers.IO) {
        getCachedProgress(bookId) ?: bookDao.getProgress(bookId)?.toDomain()?.also { putCachedProgress(it) }
    }

    /**
     * 状态驱动的阅读进度持久化策略。
     *
     * 架构契约与并发保证：
     * 1. 内存一级缓存无条件即时更新，确保全应用读取进度零延迟；
     * 2. 状态驱动写入防抖节流：章内微小位移且在 [PROGRESS_THROTTLE_WINDOW_MS] 时间窗口内直接跳过 SQLite 写事务；
     * 3. 跨章切换、显著位移或 [force] 为 true 时立即落盘；
     * 4. 严格解耦：常规翻页时纯粹操作 reading_progress 表，绝对不触碰 books 表的 lastReadAt 字段，
     *    杜绝引发后台回退栈书架列表订阅 Flow (getAllBooks) 全量触发查询与重绘。
     *
     * @param progress 最新阅读位置模型
     * @param force 是否强制跳过节流判定立即落盘（常用于切章或退出阅读）
     */
    suspend fun saveProgress(
        progress: ReadingProgress,
        force: Boolean = false
    ) = withContext(Dispatchers.IO) {
        putCachedProgress(progress)

        val bookId = progress.bookId
        val now = System.currentTimeMillis()

        if (!force) {
            val lastSaved = lastPersistedProgress[bookId]
            val lastTime = lastPersistedTime[bookId] ?: 0L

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

        db.withTransaction {
            bookDao.upsertProgress(ReadingProgressEntity.fromDomain(progress))
        }
        lastPersistedProgress[bookId] = progress
        lastPersistedTime[bookId] = now
    }

    /**
     * 强制将内存中的当前阅读进度立即刷入数据库。
     *
     * @param bookId 目标书籍主键 ID
     */
    suspend fun flushProgress(bookId: Long) = withContext(Dispatchers.IO) {
        val cached = getCachedProgress(bookId) ?: return@withContext
        saveProgress(cached, force = true)
    }

    /**
     * 将开书预热阶段异步收集到的完整有序画廊与精确字数回写至伴生清单与书籍主表。
     */
    suspend fun saveHarvestedMetadata(
        bookId: Long,
        illustrations: List<com.dollchestra.aperire.domain.model.BookIllustration>,
        wordCount: Long
    ) = withContext(Dispatchers.IO) {
        val illustrationsJson = if (illustrations.isNotEmpty()) Json.encodeToString(illustrations) else null
        db.withTransaction {
            if (illustrationsJson != null) {
                val updatedRows = bookManifestDao.updateIllustrations(bookId, illustrationsJson)
                if (updatedRows == 0) {
                    val cached = getCachedBook(bookId)
                    bookManifestDao.upsertManifest(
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
        val cached = getCachedBook(bookId)
        if (cached != null) {
            putCachedBook(
                cached.copy(
                    illustrationsJson = illustrationsJson ?: cached.illustrationsJson,
                    wordCount = if (wordCount > 0L) wordCount else cached.wordCount
                )
            )
        }
    }

    /**
     * 独立显式更新书籍最近阅读时间戳。
     *
     * 仅供在进入或退出阅读会话时显式更新书籍活跃时间，避免常规翻页持久化时修改 books 表。
     *
     * @param bookId 目标书籍数据库主键 ID
     * @param timestamp 记录该次活跃的绝对毫秒时间戳，默认为当前系统时间
     */
    suspend fun updateLastRead(
        bookId: Long,
        timestamp: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        bookDao.updateLastRead(bookId, timestamp)
        val cached = bookMemoryCache[bookId]
        if (cached != null) {
            bookMemoryCache[bookId] = cached.copy(lastReadAt = timestamp)
        }
    }

    /**
     * 仅重置书籍的阅读游标与已读进度至起点，保留其 `lastReadAt` 与阅读历史时长记录。
     *
     * @param bookId 目标书籍数据库主键 ID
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
        db.withTransaction {
            bookDao.upsertProgress(resetEntity)
        }
        val domain = resetEntity.toDomain()
        putCachedProgress(domain)
        lastPersistedProgress[bookId] = domain
        lastPersistedTime[bookId] = now
    }

    /**
     * 响应式监听按时间倒序排列的阅读历史记录条目流。
     *
     * @return 包含阅读会话历史记录的 [Flow]
     */
    fun observeReadingHistory(): Flow<List<ReadingHistoryEntry>> {
        return readingHistoryDao.observeHistory().map { list -> list.map { it.toDomain() } }
    }

    /**
     * 获取全量阅读会话历史记录（供云端备份与同步打包使用）。
     *
     * @return 全部历史阅读会话记录列表
     */
    suspend fun getAllReadingSessions(): List<ReadingSession> = withContext(Dispatchers.IO) {
        readingHistoryDao.getAllHistories().map { it.toDomain() }
    }

    /**
     * 批量导入阅读会话记录，并以会话中的最晚结束时间更新对应书籍的最近阅读时间。
     *
     * @param sessions 待合入的阅读会话列表
     */
    suspend fun insertReadingSessions(sessions: List<ReadingSession>) = withContext(Dispatchers.IO) {
        if (sessions.isEmpty()) return@withContext
        db.withTransaction {
            readingHistoryDao.insertHistories(sessions.map { ReadingHistoryEntity.fromDomain(it) })
            sessions.groupBy { it.bookId }.forEach { (bookId, list) ->
                val maxEnd = list.maxOf { it.endedAt }
                val currentBook = bookDao.getBookById(bookId)
                if (currentBook != null && maxEnd > currentBook.lastReadAt) {
                    bookDao.updateLastRead(bookId, maxEnd)
                }
            }
        }
    }

    /**
     * 单次记录一条有效的阅读会话并更新对应书籍的最近阅读时间。
     *
     * @param session 达到有效时长的阅读会话实体
     */
    suspend fun recordReadingSession(session: ReadingSession) = withContext(Dispatchers.IO) {
        db.withTransaction {
            readingHistoryDao.insertHistory(ReadingHistoryEntity.fromDomain(session))
            bookDao.updateLastRead(session.bookId, session.endedAt)
        }
    }
}
