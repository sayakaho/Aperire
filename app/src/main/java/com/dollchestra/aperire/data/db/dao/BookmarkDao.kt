package com.dollchestra.aperire.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.dollchestra.aperire.data.db.entity.BookmarkEntity
import kotlinx.coroutines.flow.Flow

/**
 * 书签记录数据访问对象（DAO）。
 *
 * 职责与业务边界：
 * - 负责 `bookmarks` 表的增删、批量同步插入、全量备份导出与图书维度书签数量统计；
 * - 图书维度的书签清理依托底层外键级联（CASCADE）自动处理；
 * - 不负责书签的展示渲染与跨端冲突消解（由 AnnotationRepository 与 SyncCoordinator 负责）。
 *
 * 生命周期与托管约束：
 * - 由 [AppDatabase] 单例持有其实例，随数据库生命周期存续。
 *
 * 并发与线程安全模型：
 * - Room 内部保证挂起函数与 Flow 查询的线程安全性。
 */
@Dao
interface BookmarkDao {

    /**
     * 插入单条书签记录，主键冲突时以 REPLACE 覆盖。
     *
     * @param bookmark 待插入的书签实体
     * @return 插入生成的自增主键 ID
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity): Long

    /**
     * 批量插入书签记录（用于云端同步批量入库）。
     *
     * @param bookmarks 书签实体列表
     * @return 插入生成的自增主键 ID 列表
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmarks(bookmarks: List<BookmarkEntity>): List<Long>

    /**
     * 一次性全量查询数据库中的所有书签记录（用于云端备份导出）。
     *
     * @return 按创建时间升序排列的全量书签列表
     */
    @Query("SELECT * FROM bookmarks ORDER BY createdAt ASC")
    suspend fun getAllBookmarks(): List<BookmarkEntity>

    /**
     * 根据主键 ID 删除单条书签。
     *
     * @param id 书签自增主键 ID
     * @return 删除的行数
     */
    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteBookmark(id: Long): Int

    /**
     * 响应式观察指定图书的所有书签，按章节序号及字符偏移升序排列。
     *
     * @param bookId 图书主键 ID
     * @return 发射指定图书书签列表的 [Flow]
     */
    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY chapterIndex ASC, charOffset ASC")
    fun getBookmarksForBook(bookId: Long): Flow<List<BookmarkEntity>>

    /**
     * 查询指定图书持有的书签总数。
     *
     * @param bookId 图书主键 ID
     * @return 书签数量
     */
    @Query("SELECT COUNT(*) FROM bookmarks WHERE bookId = :bookId")
    suspend fun getBookmarkCountForBook(bookId: Long): Int
}
