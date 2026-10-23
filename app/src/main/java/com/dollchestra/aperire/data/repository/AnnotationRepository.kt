package com.dollchestra.aperire.data.repository

import android.content.Context
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.entity.BookmarkEntity
import com.dollchestra.aperire.data.db.entity.HighlightEntity
import com.dollchestra.aperire.domain.model.book.Bookmark
import com.dollchestra.aperire.domain.model.book.Highlight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * 书签（Bookmark）与划线笔记批注（Highlight）的持久化数据仓储。
 *
 * 职责与业务边界：
 * - 负责读者创建的书签与划线笔记的增删改查、章节级过滤、单书批注数量统计与全量快照导出；
 * - 不负责阅读视图上的划线模糊锚点重寻与反查定位（由 FuzzyAnchoringEngine 负责）；
 * - 不负责图书阅读进度的持久化（由 [BookRepository] 负责）。
 *
 * 生命周期与托管约束：
 * - 进程级单例，由 [RepositoryProvider] 延迟双检锁提供者全局托管，生命周期跟随 Application [Context]。
 *
 * 并发与线程安全模型：
 * - 依托底层 Room 数据库的事务机制，所有挂起函数均显式调度在 `Dispatchers.IO` 上执行，具备完整的线程安全性。
 */
class AnnotationRepository(context: Context) {

    private val bookmarkDao = AppDatabase.getInstance(context).bookmarkDao()
    private val highlightDao = AppDatabase.getInstance(context).highlightDao()

    /**
     * 获取全量书签记录列表（供云端备份与快照打包使用）。
     *
     * @return 当前数据库中的所有书签领域模型
     */
    suspend fun getAllBookmarks(): List<Bookmark> = withContext(Dispatchers.IO) {
        bookmarkDao.getAllBookmarks().map { it.toDomain() }
    }

    /**
     * 批量导入插入书签记录（通常用于云端同步快照合入）。
     *
     * @param bookmarks 待批量持久化的书签领域对象列表
     */
    suspend fun insertBookmarks(bookmarks: List<Bookmark>) = withContext(Dispatchers.IO) {
        if (bookmarks.isEmpty()) return@withContext
        bookmarkDao.insertBookmarks(bookmarks.map { BookmarkEntity.fromDomain(it) })
    }

    /**
     * 响应式监听单本书籍的所有书签记录。
     *
     * @param bookId 目标书籍主键 ID
     * @return 按创建时间降序排列的书签流 [Flow]
     */
    fun getBookmarks(bookId: Long): Flow<List<Bookmark>> =
        bookmarkDao.getBookmarksForBook(bookId).map { list -> list.map { it.toDomain() } }

    /**
     * 查询指定书籍当前已保存的书签总数。
     *
     * @param bookId 目标书籍主键 ID
     * @return 书签数量
     */
    suspend fun getBookmarkCount(bookId: Long): Int = withContext(Dispatchers.IO) {
        bookmarkDao.getBookmarkCountForBook(bookId)
    }

    /**
     * 新增一条书签记录。
     *
     * @param bookmark 待保存的书签数据
     * @return 插入成功的书签主键 ID
     */
    suspend fun addBookmark(bookmark: Bookmark): Long = withContext(Dispatchers.IO) {
        bookmarkDao.insertBookmark(BookmarkEntity.fromDomain(bookmark))
    }

    /**
     * 根据主键 ID 删除书签。
     *
     * @param id 书签记录主键 ID
     * @return 数据库受影响的行数
     */
    suspend fun deleteBookmark(id: Long): Int = withContext(Dispatchers.IO) {
        bookmarkDao.deleteBookmark(id)
    }

    /**
     * 获取全量划线笔记记录列表（供云端备份与快照打包使用）。
     *
     * @return 数据库中的所有划线笔记模型
     */
    suspend fun getAllHighlights(): List<Highlight> = withContext(Dispatchers.IO) {
        highlightDao.getAllHighlights().map { it.toDomain() }
    }

    /**
     * 批量导入插入划线笔记记录。
     *
     * @param highlights 待批量持久化的划线笔记列表
     */
    suspend fun insertHighlights(highlights: List<Highlight>) = withContext(Dispatchers.IO) {
        if (highlights.isEmpty()) return@withContext
        highlightDao.insertHighlights(highlights.map { HighlightEntity.fromDomain(it) })
    }

    /**
     * 响应式监听单本书籍的所有划线笔记。
     *
     * @param bookId 目标书籍主键 ID
     * @return 该书籍关联的所有划线笔记列表流 [Flow]
     */
    fun getHighlights(bookId: Long): Flow<List<Highlight>> =
        highlightDao.getHighlightsForBook(bookId).map { list -> list.map { it.toDomain() } }

    /**
     * 查询指定书籍当前已保存的划线笔记总数。
     *
     * @param bookId 目标书籍主键 ID
     * @return 划线笔记数量
     */
    suspend fun getHighlightCount(bookId: Long): Int = withContext(Dispatchers.IO) {
        highlightDao.getHighlightCountForBook(bookId)
    }

    /**
     * 响应式监听单本书籍在特定章节下的所有划线笔记。
     *
     * @param bookId 目标书籍主键 ID
     * @param chapterIndex 章节序号索引
     * @return 属于该章节的划线笔记列表流 [Flow]
     */
    fun getHighlightsForChapter(bookId: Long, chapterIndex: Int): Flow<List<Highlight>> =
        highlightDao.getHighlightsForChapter(bookId, chapterIndex).map { list -> list.map { it.toDomain() } }

    /**
     * 新增一条划线或笔记记录。
     *
     * @param highlight 待保存的划线模型
     * @return 插入成功的主键 ID
     */
    suspend fun addHighlight(highlight: Highlight): Long = withContext(Dispatchers.IO) {
        highlightDao.insertHighlight(HighlightEntity.fromDomain(highlight))
    }

    /**
     * 根据主键 ID 删除指定划线笔记。
     *
     * @param id 划线记录主键 ID
     * @return 数据库受影响的行数
     */
    suspend fun deleteHighlight(id: Long): Int = withContext(Dispatchers.IO) {
        highlightDao.deleteHighlight(id)
    }
}
