package com.dollchestra.aperire.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.dollchestra.aperire.data.db.entity.HighlightEntity
import kotlinx.coroutines.flow.Flow

/**
 * 文本划线高亮与批注数据访问对象（DAO）。
 *
 * 职责与业务边界：
 * - 负责 `highlights` 表的增删改查、章节级过滤与单书数量统计；
 * - 不负责划线在阅读视图上的反查着色与锚点重寻（由 FuzzyAnchoringEngine 与 UI 负责）。
 *
 * 生命周期与托管约束：
 * - 由 [AppDatabase] 单例持有其实例，随数据库生命周期存续。
 *
 * 并发与线程安全模型：
 * - Room 内部保证挂起函数与 Flow 查询的线程安全性。
 */
@Dao
interface HighlightDao {

    /**
     * 插入单条划线高亮记录，冲突时以 REPLACE 策略覆盖。
     *
     * @param highlight 待插入的高亮实体
     * @return 插入生成的自增主键 ID
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHighlight(highlight: HighlightEntity): Long

    /**
     * 批量插入划线高亮实体列表。
     *
     * @param highlights 高亮实体列表
     * @return 插入生成的自增主键 ID 列表
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHighlights(highlights: List<HighlightEntity>): List<Long>

    /**
     * 一次性全量查询数据库中的所有划线高亮记录（供云端备份导出）。
     *
     * @return 按创建时间升序排列的全量高亮列表
     */
    @Query("SELECT * FROM highlights ORDER BY createdAt ASC")
    suspend fun getAllHighlights(): List<HighlightEntity>

    /**
     * 更新已有划线高亮实体。
     *
     * @param highlight 待更新的高亮实体
     * @return 受影响的行数
     */
    @Update
    suspend fun updateHighlight(highlight: HighlightEntity): Int

    /**
     * 根据主键 ID 删除单条划线高亮。
     *
     * @param id 高亮主键 ID
     * @return 删除的行数
     */
    @Query("DELETE FROM highlights WHERE id = :id")
    suspend fun deleteHighlight(id: Long): Int

    /**
     * 清空指定图书的所有划线高亮记录。
     *
     * @param bookId 图书主键 ID
     * @return 删除的行数
     */
    @Query("DELETE FROM highlights WHERE bookId = :bookId")
    suspend fun deleteHighlightsForBook(bookId: Long): Int

    /**
     * 响应式观察指定图书的所有高亮，按章节索引及字符起始偏移升序排列。
     *
     * @param bookId 图书主键 ID
     * @return 发射指定图书高亮列表的 [Flow]
     */
    @Query("SELECT * FROM highlights WHERE bookId = :bookId ORDER BY chapterIndex ASC, startCharOffset ASC")
    fun getHighlightsForBook(bookId: Long): Flow<List<HighlightEntity>>

    /**
     * 查询指定图书持有的高亮总数。
     *
     * @param bookId 图书主键 ID
     * @return 高亮记录总数
     */
    @Query("SELECT COUNT(*) FROM highlights WHERE bookId = :bookId")
    suspend fun getHighlightCountForBook(bookId: Long): Int

    /**
     * 响应式观察指定图书某章节内的划线高亮列表。
     *
     * @param bookId 图书主键 ID
     * @param chapterIndex 章节序号（0-indexed）
     * @return 发射当前章节高亮列表的 [Flow]
     */
    @Query("SELECT * FROM highlights WHERE bookId = :bookId AND chapterIndex = :chapterIndex ORDER BY startCharOffset ASC")
    fun getHighlightsForChapter(bookId: Long, chapterIndex: Int): Flow<List<HighlightEntity>>

    /**
     * 根据主键 ID 检索单条划线高亮实体。
     *
     * @param id 高亮主键 ID
     * @return 匹配的高亮实体，不存在返回 null
     */
    @Query("SELECT * FROM highlights WHERE id = :id LIMIT 1")
    suspend fun getHighlightById(id: Long): HighlightEntity?
}
