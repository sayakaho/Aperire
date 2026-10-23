package com.dollchestra.aperire.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.dollchestra.aperire.data.db.entity.BookCategoryCrossRef
import com.dollchestra.aperire.data.db.entity.CategoryEntity
import kotlinx.coroutines.flow.Flow

/**
 * 书架分类实体及图书-分类交叉引用关系数据访问对象（DAO）。
 *
 * 职责与业务边界：
 * - 负责 `categories` 自定义分类主表及 `book_category_cross_ref` 关联多对多映射表的持久化维护；
 * - 负责提供分类列表观察及图书所属分类关系查询；
 * - 不负责书架界面的分类显示顺序与交互偏好（由 BookshelfSettingsStore 负责）。
 *
 * 生命周期与托管约束：
 * - 由 [AppDatabase] 单例持有其实例，随数据库生命周期存续。
 *
 * 并发与线程安全模型：
 * - Room 内部保证挂起函数与 Flow 查询的线程安全性。
 */
@Dao
interface CategoryDao {

    /**
     * 插入单个分类。遇到名称冲突时中断并抛出异常。
     *
     * @param category 待插入的分类实体
     * @return 插入生成的自增主键 ID
     */
    @Insert
    suspend fun insertCategory(category: CategoryEntity): Long

    /**
     * 更新已有分类实体。
     *
     * @param category 待更新的分类实体
     * @return 受影响的行数
     */
    @Update
    suspend fun updateCategory(category: CategoryEntity): Int

    /**
     * 根据主键 ID 删除分类（外键级联清理交叉引用）。
     *
     * @param id 分类主键 ID
     * @return 删除的行数
     */
    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteCategory(id: Long): Int

    /**
     * 根据分类唯一名称删除分类。
     *
     * @param name 分类名称
     * @return 删除的行数
     */
    @Query("DELETE FROM categories WHERE name = :name")
    suspend fun deleteCategoryByName(name: String): Int

    /**
     * 响应式观察所有分类列表，按排序顺序和 ID 升序排列。
     *
     * @return 发射分类实体列表的 [Flow]
     */
    @Query("SELECT * FROM categories ORDER BY displayOrder ASC, id ASC")
    fun getAllCategories(): Flow<List<CategoryEntity>>

    /**
     * 根据主键 ID 检索分类实体。
     *
     * @param id 分类主键 ID
     * @return 分类实体，不存在返回 null
     */
    @Query("SELECT * FROM categories WHERE id = :id LIMIT 1")
    suspend fun getCategoryById(id: Long): CategoryEntity?

    /**
     * 根据分类唯一名称精确检索分类实体。
     *
     * @param name 分类名称
     * @return 分类实体，不存在返回 null
     */
    @Query("SELECT * FROM categories WHERE name = :name LIMIT 1")
    suspend fun getCategoryByName(name: String): CategoryEntity?

    /**
     * 插入单条图书与分类的关联交叉引用。
     *
     * @param crossRef 交叉引用实体
     * @return 插入记录行标识
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookCategoryCrossRef(crossRef: BookCategoryCrossRef): Long

    /**
     * 批量插入图书与分类关联交叉引用列表。
     *
     * @param crossRefs 交叉引用实体列表
     * @return 插入记录行标识列表
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookCategoryCrossRefs(crossRefs: List<BookCategoryCrossRef>): List<Long>

    /**
     * 解除指定图书与特定分类的绑定关联。
     *
     * @param bookId 图书主键 ID
     * @param categoryId 分类主键 ID
     * @return 删除的行数
     */
    @Query("DELETE FROM book_category_cross_ref WHERE bookId = :bookId AND categoryId = :categoryId")
    suspend fun deleteBookCategoryCrossRef(bookId: Long, categoryId: Long): Int

    /**
     * 解除指定图书绑定的所有自定义分类。
     *
     * @param bookId 图书主键 ID
     * @return 删除的行数
     */
    @Query("DELETE FROM book_category_cross_ref WHERE bookId = :bookId")
    suspend fun deleteCategoriesForBook(bookId: Long): Int

    /**
     * 响应式观察指定图书所属的全部自定义分类列表。
     *
     * @param bookId 图书主键 ID
     * @return 发射图书关联分类列表的 [Flow]
     */
    @Query("""
        SELECT c.* FROM categories c
        INNER JOIN book_category_cross_ref ref ON c.id = ref.categoryId
        WHERE ref.bookId = :bookId
        ORDER BY c.displayOrder ASC
    """)
    fun getCategoriesForBook(bookId: Long): Flow<List<CategoryEntity>>

    /**
     * 响应式观察系统内所有图书-分类交叉引用的全量快照。
     *
     * @return 发射全量交叉引用实体的 [Flow]
     */
    @Query("SELECT * FROM book_category_cross_ref")
    fun getAllBookCategoryCrossRefs(): Flow<List<BookCategoryCrossRef>>

    /**
     * 一次性全量查询系统内所有图书-分类交叉引用实体列表。
     *
     * @return 全量交叉引用实体列表
     */
    @Query("SELECT * FROM book_category_cross_ref")
    suspend fun getAllBookCategoryCrossRefsSnapshot(): List<BookCategoryCrossRef>
}
