package com.dollchestra.aperire.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.dollchestra.aperire.data.db.entity.ReadingHistoryEntity
import com.dollchestra.aperire.data.db.entity.ReadingHistoryRow
import kotlinx.coroutines.flow.Flow

/**
 * 阅读历史会话记录数据访问对象（DAO）。
 *
 * 职责与业务边界：
 * - 负责 `reading_history` 会话记录表的追加写入与全量查询；
 * - 负责聚合查询各图书最近一次阅读会话的结束时间戳；
 * - 不负责阅读进度的持久化（由 [BookDao] 负责）。
 *
 * 生命周期与托管约束：
 * - 由 [AppDatabase] 单例持有其实例，随数据库生命周期存续。
 *
 * 并发与线程安全模型：
 * - Room 内部保证挂起函数与 Flow 查询的线程安全性。
 */
@Dao
interface ReadingHistoryDao {

    /**
     * 插入单条阅读会话历史记录。
     *
     * @param history 待插入的阅读历史会话实体
     * @return 插入生成的自增主键 ID
     */
    @Insert
    suspend fun insertHistory(history: ReadingHistoryEntity): Long

    /**
     * 批量追加阅读会话历史记录（用于云端增量合并同步）。
     *
     * @param histories 历史会话实体列表
     * @return 插入生成的自增主键 ID 列表
     */
    @Insert
    suspend fun insertHistories(histories: List<ReadingHistoryEntity>): List<Long>

    /**
     * 一次性全量查询数据库中的所有阅读历史记录（用于云端备份导出）。
     *
     * @return 按开始时间升序排列的全部会话列表
     */
    @Query("SELECT * FROM reading_history ORDER BY startedAt ASC")
    suspend fun getAllHistories(): List<ReadingHistoryEntity>

    /**
     * 响应式观察按最近阅读会话时间倒序排列的图书历史列表。
     *
     * @return 发射图书实体与最近会话结束时刻组合数据行的 [Flow]
     */
    @Query("""
        SELECT b.*, MAX(h.endedAt) AS lastSessionEndAt
        FROM books b
        INNER JOIN reading_history h ON h.bookId = b.id
        GROUP BY b.id
        ORDER BY lastSessionEndAt DESC, b.id DESC
    """)
    fun observeHistory(): Flow<List<ReadingHistoryRow>>
}
