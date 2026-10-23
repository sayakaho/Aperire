package com.dollchestra.aperire.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.dollchestra.aperire.data.db.entity.BookEntity
import com.dollchestra.aperire.data.db.entity.BookManifestEntity
import com.dollchestra.aperire.data.db.entity.ChapterEntity
import com.dollchestra.aperire.data.db.entity.ReadingProgressEntity
import kotlinx.coroutines.flow.Flow

/**
 * 图书核心聚合根持久化数据访问对象（DAO）。
 *
 * 职责与业务边界：
 * - 全权托管图书聚合根旗下所有物理拆分表（`books` 主表、`book_manifests` 伴生清单表、`chapters` 章节表以及 `reading_progress` 进度表）的增删改查；
 * - 兼顾轻量元数据快速检索与大文本清单（简介、TOC 树与插图 JSON）的隔离读写；
 * - 不负责书架自定义分类多对多映射（由 [CategoryDao] 负责）。
 *
 * 生命周期与托管约束：
 * - 由 [AppDatabase] 单例构建并持有其实例，随数据库生命周期存续。
 *
 * 并发与线程安全模型：
 * - Room 内部保障 SQLite 挂起函数与 Flow 查询的线程安全性，写入操作自动受事务锁保护。
 */
@Dao
interface BookDao {

    /**
     * 插入单本图书记录。遇到唯一键或主键约束冲突时中断并抛出异常。
     *
     * @param book 待插入的图书实体
     * @return 插入生成的自增主键 ID
     */
    @Insert
    suspend fun insertBook(book: BookEntity): Long

    /**
     * 更新图书记录。
     *
     * @param book 待更新的图书实体
     * @return 受影响的行数
     */
    @Update
    suspend fun updateBook(book: BookEntity): Int

    /**
     * 响应式观察全部图书列表，按最后阅读时间倒序排列。
     *
     * @return 发射图书实体列表的 [Flow]
     */
    @Query("SELECT * FROM books ORDER BY lastReadAt DESC")
    fun getAllBooks(): Flow<List<BookEntity>>

    /**
     * 分页快速获取冷启动初始图书列表，按最后阅读时间倒序排列。
     *
     * @param limit 返回的最大图书条目数，默认为 20
     * @return 初始图书实体列表
     */
    @Query("SELECT * FROM books ORDER BY lastReadAt DESC LIMIT :limit")
    suspend fun getInitialBooks(limit: Int = 20): List<BookEntity>

    /**
     * 根据本地自增主键 ID 检索图书。
     *
     * @param id 图书主键 ID
     * @return 匹配的图书实体，若不存在返回 null
     */
    @Query("SELECT * FROM books WHERE id = :id LIMIT 1")
    suspend fun getBookById(id: Long): BookEntity?

    /**
     * 根据原始 SAF sourceUri 检索图书（用于目录去重与快速匹配）。
     *
     * @param sourceUri 原始 SAF 统一资源标识符字符串
     * @return 匹配的图书实体，若不存在返回 null
     */
    @Query("SELECT * FROM books WHERE sourceUri = :sourceUri LIMIT 1")
    suspend fun getBookBySourceUri(sourceUri: String): BookEntity?

    /**
     * 根据原始文件名和文件尺寸进行轻量去重匹配。
     *
     * @param fileName 原始文件名
     * @param fileSize 文件物理字节大小
     * @return 匹配的图书实体，若不存在返回 null
     */
    @Query("SELECT * FROM books WHERE originalFileName = :fileName AND fileSize = :fileSize LIMIT 1")
    suspend fun getBookByOriginalFile(fileName: String, fileSize: Long): BookEntity?

    /**
     * 根据文件内容 SHA-256 哈希值精确检索图书。
     *
     * @param hash 文件的 SHA-256 字符串
     * @return 匹配的图书实体，若不存在返回 null
     */
    @Query("SELECT * FROM books WHERE fileHash = :hash LIMIT 1")
    suspend fun getBookByHash(hash: String): BookEntity?

    /**
     * 根据全局跨设备唯一标识符 (UUID) 检索图书。
     *
     * @param uuid 图书全局 UUID 字符串
     * @return 匹配的图书实体，若不存在返回 null
     */
    @Query("SELECT * FROM books WHERE bookUuid = :uuid LIMIT 1")
    suspend fun getBookByUuid(uuid: String): BookEntity?

    /**
     * 根据主键 ID 删除指定图书（外键级联清理相关章节、进度与批注）。
     *
     * @param id 图书主键 ID
     * @return 删除的行数
     */
    @Query("DELETE FROM books WHERE id = :id")
    suspend fun deleteBook(id: Long): Int

    /**
     * 更新图书的最后阅读时间戳。
     *
     * @param id 图书主键 ID
     * @param timestamp 物理毫秒时间戳
     * @return 受影响的行数
     */
    @Query("UPDATE books SET lastReadAt = :timestamp WHERE id = :id")
    suspend fun updateLastRead(id: Long, timestamp: Long): Int

    /**
     * 更新图书封面沙盒相对路径。
     *
     * @param id 图书主键 ID
     * @param coverPath 封面图片相对沙盒存储的路径
     * @return 受影响的行数
     */
    @Query("UPDATE books SET coverPath = :coverPath WHERE id = :id")
    suspend fun updateCoverPath(id: Long, coverPath: String): Int

    /**
     * 批量插入章节实体列表。
     *
     * @param chapters 章节实体列表
     * @return 插入生成的自增主键 ID 列表
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChapters(chapters: List<ChapterEntity>): List<Long>

    /**
     * 查询指定图书的所有章节，按章节索引升序排列。
     *
     * @param bookId 图书主键 ID
     * @return 有序章节实体列表
     */
    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY `index` ASC")
    suspend fun getChapters(bookId: Long): List<ChapterEntity>

    /**
     * 清理指定图书的所有章节记录。
     *
     * @param bookId 图书主键 ID
     * @return 删除的行数
     */
    @Query("DELETE FROM chapters WHERE bookId = :bookId")
    suspend fun deleteChaptersByBookId(bookId: Long): Int

    /**
     * 更新图书的正文字数统计（供开书后台预热精准回填）。
     *
     * @param id 图书主键 ID
     * @param wordCount 精确文本字符数
     * @return 受影响的行数
     */
    @Query("UPDATE books SET wordCount = :wordCount WHERE id = :id")
    suspend fun updateWordCount(id: Long, wordCount: Long): Int

    /**
     * 获取指定图书特定序号的单条章节记录。
     *
     * @param bookId 图书主键 ID
     * @param index 章节序号（0-indexed）
     * @return 章节实体，不存在返回 null
     */
    @Query("SELECT * FROM chapters WHERE bookId = :bookId AND `index` = :index LIMIT 1")
    suspend fun getChapter(bookId: Long, index: Int): ChapterEntity?

    /**
     * 插入或覆盖更新阅读进度快照。
     *
     * @param progress 待持久化的双游标阅读进度实体
     * @return 插入或替换生成的记录 ID
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProgress(progress: ReadingProgressEntity): Long

    /**
     * 单次查询指定图书的阅读进度。
     *
     * @param bookId 图书主键 ID
     * @return 阅读进度实体，若尚未开始阅读则返回 null
     */
    @Query("SELECT * FROM reading_progress WHERE bookId = :bookId LIMIT 1")
    suspend fun getProgress(bookId: Long): ReadingProgressEntity?

    /**
     * 响应式观察指定图书的阅读进度变化。
     *
     * @param bookId 图书主键 ID
     * @return 发射阅读进度快照的 [Flow]
     */
    @Query("SELECT * FROM reading_progress WHERE bookId = :bookId LIMIT 1")
    fun observeProgress(bookId: Long): Flow<ReadingProgressEntity?>

    /**
     * 响应式观察全部图书的阅读进度列表。
     *
     * @return 发射全部阅读进度实体的 [Flow]
     */
    @Query("SELECT * FROM reading_progress")
    fun getAllProgress(): Flow<List<ReadingProgressEntity>>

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
     * 单独更新指定图书的插画画廊 JSON 缓存。
     *
     * @param bookId 图书主键 ID
     * @param illustrationsJson 序列化后的插图列表 JSON 字符串
     * @return 受影响的行数
     */
    @Query("UPDATE book_manifests SET illustrationsJson = :illustrationsJson WHERE bookId = :bookId")
    suspend fun updateIllustrations(bookId: Long, illustrationsJson: String?): Int
}
