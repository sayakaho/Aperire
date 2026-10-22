package com.dollchestra.aperire.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.dollchestra.aperire.data.db.entity.BookManifestEntity

/**
 * 图书伴生清单（长简介、TOC 目录树与插图 JSON）数据访问对象（DAO）。
 *
 * 职责与业务边界：
 * - 专门负责 `book_manifests` 伴生表的读写与淘汰，实现大字段与 `books` 主表物理隔离，防止主表查询爆 CursorWindow；
 * - 不负责主表基础元数据管理（由 [BookDao] 负责）。
 *
 * 生命周期与托管约束：
 * - 由 [AppDatabase] 单例持有其实例，随数据库生命周期存续。
 *
 * 并发与线程安全模型：
 * - Room 内部保证挂起函数的线程安全性。
 */
@Dao
interface BookManifestDao {

    /**
     * 插入或覆盖更新图书伴生清单实体。
     *
     * @param manifest 包含简介、目录树 JSON 与插图清单的伴生实体
     * @return 插入或替换记录的主键 ID
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertManifest(manifest: BookManifestEntity): Long

    /**
     * 根据图书主表 ID 获取对应的伴生清单。
     *
     * @param bookId 图书主键 ID
     * @return 伴生清单实体，不存在时返回 null
     */
    @Query("SELECT * FROM book_manifests WHERE bookId = :bookId LIMIT 1")
    suspend fun getManifest(bookId: Long): BookManifestEntity?

    /**
     * 单独更新指定图书的插画画廊 JSON 缓存（供开书后台预热静默回填）。
     *
     * @param bookId 图书主键 ID
     * @param illustrationsJson 序列化后的插图列表 JSON 字符串
     * @return 受影响的行数
     */
    @Query("UPDATE book_manifests SET illustrationsJson = :illustrationsJson WHERE bookId = :bookId")
    suspend fun updateIllustrations(bookId: Long, illustrationsJson: String?): Int

    /**
     * 删除指定图书的伴生清单（通常随图书主表删除级联自动触发）。
     *
     * @param bookId 图书主键 ID
     * @return 删除的行数
     */
    @Query("DELETE FROM book_manifests WHERE bookId = :bookId")
    suspend fun deleteManifest(bookId: Long): Int
}
