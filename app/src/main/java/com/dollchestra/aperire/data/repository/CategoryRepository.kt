package com.dollchestra.aperire.data.repository

import android.content.Context
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.entity.BookCategoryCrossRef
import com.dollchestra.aperire.data.db.entity.CategoryEntity
import com.dollchestra.aperire.data.db.projection.BookshelfBuiltInCounts
import com.dollchestra.aperire.data.db.projection.CategoryBookCount
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.BookCategoryBinding
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.Category
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * 书架分类、书籍-分类多对多交叉关联及书架统计计数的持久化数据仓储。
 *
 * 职责与业务边界：
 * - 负责自定义分类实体的增删改查、排序同步与跨表去重；
 * - 负责图书与分类之间的多对多绑定（交叉引用表）维护；
 * - 负责提供书架内置维度（全部/作者/系列）与自定义分类书籍数量聚合流；
 * - 不负责书架界面的分类 UI 选中态与视图配置存储（由 BookshelfSettingsStore 负责）。
 *
 * 生命周期与托管约束：
 * - 进程级单例，由 [RepositoryProvider] 延迟双检锁全局托管，生命周期贯穿 Application [Context]。
 *
 * 并发与线程安全模型：
 * - 底层由 Room 事务保障数据库并发一致性，所有公共操作调度在 `Dispatchers.IO` 上执行，具备线程安全性。
 */
class CategoryRepository(context: Context) {

    private val db = AppDatabase.getInstance(context)
    private val categoryDao = db.categoryDao()
    private val bookDao = db.bookDao()

    /**
     * 响应式监听书架所有分类（内建与自定义）的书籍数量统计映射。
     *
     * 自动聚合内置维度（全部/作者/系列）与动态自定义分类的数量字典。
     *
     * @param customCategoriesFlow 来自偏好存储的有序自定义分类列表流
     * @return 分类 Key 对应图书数量的统计字典流 [Flow]
     */
    fun observeCategoryItemCounts(customCategoriesFlow: Flow<List<BookshelfCategory.Custom>>): Flow<Map<String, Int>> =
        combine(
            bookDao.observeBookshelfBuiltInCounts(),
            categoryDao.observeCategoryBookCounts(),
            categoryDao.getAllCategories(),
            customCategoriesFlow
        ) { builtIn, customCounts, categories, customCats ->
            val counts = mutableMapOf(
                BookshelfCategory.All.key to builtIn.totalBooks,
                BookshelfCategory.Author.key to builtIn.booksWithAuthor,
                BookshelfCategory.Series.key to builtIn.booksWithSeries
            )
            val countByCategoryId = customCounts.associate { it.categoryId to it.bookCount }
            val categoryIdByName = categories.associate { it.name to it.id }
            customCats.forEach { customCat ->
                val categoryId = categoryIdByName[customCat.name]
                counts[customCat.key] = if (categoryId != null) countByCategoryId[categoryId] ?: 0 else 0
            }
            counts
        }

    /**
     * 响应式监听全部自定义分类列表（按 displayOrder 升序排列）。
     *
     * @return 全量自定义分类列表流 [Flow]
     */
    fun getAllCategories(): Flow<List<Category>> =
        categoryDao.getAllCategories().map { list -> list.map { it.toDomain() } }

    /**
     * 响应式监听各自定义分类包含的书籍 ID 集合映射。
     *
     * @return 分类 ID 到书籍 ID 集合的映射流 [Flow]
     */
    fun observeCategoryBookIdMap(): Flow<Map<Long, Set<Long>>> =
        categoryDao.getAllBookCategoryCrossRefs().map { refs ->
            val map = mutableMapOf<Long, MutableSet<Long>>()
            for (ref in refs) {
                map.getOrPut(ref.categoryId) { mutableSetOf() }.add(ref.bookId)
            }
            map
        }

    /**
     * 一次性获取全量书籍-分类关联绑定快照（供云端备份与同步导出）。
     *
     * @return 关联绑定领域模型列表
     */
    suspend fun getAllCategoryBindings(): List<BookCategoryBinding> = withContext(Dispatchers.IO) {
        categoryDao.getAllBookCategoryCrossRefsSnapshot().map { BookCategoryBinding(it.bookId, it.categoryId) }
    }

    /**
     * 按分类名称查询已有分类，不存在时原子创建并返回。
     *
     * @param name 分类名称（自动去除首尾空白）
     * @param order 初始排序显示权重
     * @return 对应的 [Category] 领域模型
     */
    suspend fun getOrCreateCategory(name: String, order: Int = 0): Category = withContext(Dispatchers.IO) {
        val trimmed = name.trim()
        val existing = categoryDao.getCategoryByName(trimmed)
        if (existing != null) {
            existing.toDomain()
        } else {
            val id = categoryDao.insertCategory(CategoryEntity(name = trimmed, displayOrder = order))
            categoryDao.getCategoryById(id)?.toDomain() ?: Category(id = id, name = trimmed, displayOrder = order)
        }
    }

    /**
     * 新增一个自定义书架分类。
     *
     * @param name 分类名称
     * @param order 排序显示权重
     * @return 插入成功的分类主键 ID
     * @throws IllegalArgumentException 分类名称为空白字符串时抛出
     */
    suspend fun addCategory(name: String, order: Int = 0): Long = withContext(Dispatchers.IO) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Category name must not be empty" }
        categoryDao.insertCategory(CategoryEntity(name = trimmed, displayOrder = order))
    }

    /**
     * 更新已有分类的名称或排序权重。
     *
     * @param category 包含最新属性的分类领域对象
     * @return 数据库受影响的记录行数
     */
    suspend fun updateCategory(category: Category): Int = withContext(Dispatchers.IO) {
        categoryDao.updateCategory(CategoryEntity.fromDomain(category))
    }

    /**
     * 根据主键 ID 删除分类。
     *
     * 数据库外键将自动级联清理与该分类关联的 [BookCategoryCrossRef] 交叉引用。
     *
     * @param categoryId 目标分类主键 ID
     * @return 受影响的行数
     */
    suspend fun deleteCategory(categoryId: Long): Int = withContext(Dispatchers.IO) {
        categoryDao.deleteCategory(categoryId)
    }

    /**
     * 根据分类名称删除分类。
     *
     * @param name 待删除的分类名称
     * @return 受影响的行数
     */
    suspend fun deleteCategoryByName(name: String): Int = withContext(Dispatchers.IO) {
        categoryDao.deleteCategoryByName(name.trim())
    }

    /**
     * 重命名已有分类。
     *
     * 若新旧名称一致或新名称为空则直接忽略。
     *
     * @param oldName 当前分类旧名称
     * @param newName 期望更新的新名称
     */
    suspend fun renameCategory(oldName: String, newName: String) = withContext(Dispatchers.IO) {
        val trimmedOld = oldName.trim()
        val trimmedNew = newName.trim()
        if (trimmedOld.isEmpty() || trimmedNew.isEmpty() || trimmedOld == trimmedNew) return@withContext
        val existing = categoryDao.getCategoryByName(trimmedOld)
        if (existing != null) {
            categoryDao.updateCategory(existing.copy(name = trimmedNew))
        }
    }

    /**
     * 全量覆写设置单本书籍所属的分类列表。
     *
     * 先清空该书现存的全部关联关系，随后重新写入传入的分类集合。
     *
     * @param bookId 目标书籍主键 ID
     * @param categoryIds 需关联绑定的目标分类 ID 列表
     */
    suspend fun setBookCategories(bookId: Long, categoryIds: List<Long>) = withContext(Dispatchers.IO) {
        categoryDao.deleteCategoriesForBook(bookId)
        val refs = categoryIds.map { BookCategoryCrossRef(bookId = bookId, categoryId = it) }
        if (refs.isNotEmpty()) {
            categoryDao.insertBookCategoryCrossRefs(refs)
        }
    }

    /**
     * 为单本书籍添加一个分类关联（幂等操作）。
     *
     * @param bookId 目标书籍主键 ID
     * @param categoryId 目标分类主键 ID
     */
    suspend fun addBookToCategory(bookId: Long, categoryId: Long) = withContext(Dispatchers.IO) {
        categoryDao.insertBookCategoryCrossRef(BookCategoryCrossRef(bookId = bookId, categoryId = categoryId))
    }

    /**
     * 从书籍中移除指定分类关联。
     *
     * @param bookId 目标书籍主键 ID
     * @param categoryId 目标分类主键 ID
     */
    suspend fun removeBookFromCategory(bookId: Long, categoryId: Long) = withContext(Dispatchers.IO) {
        categoryDao.deleteBookCategoryCrossRef(bookId, categoryId)
    }

    /**
     * 响应式获取单本书籍当前所属的所有分类。
     *
     * @param bookId 目标书籍主键 ID
     * @return 分类列表流 [Flow]
     */
    fun getCategoriesForBook(bookId: Long): Flow<List<Category>> =
        categoryDao.getCategoriesForBook(bookId).map { list -> list.map { it.toDomain() } }

    /**
     * 响应式获取指定分类下的所有书籍。
     *
     * @param categoryId 目标分类主键 ID
     * @return 书籍列表流 [Flow]
     */
    fun getBooksForCategory(categoryId: Long): Flow<List<Book>> =
        categoryDao.getBooksForCategory(categoryId).map { list -> list.map { it.toDomain() } }

    /**
     * 将 DataStore 中的自定义分类名称列表单向同步至 Room 数据库。
     *
     * 删除数据库中已在 DataStore 移除的分类，新增缺失的分类，并同步更新其排序权重。
     *
     * @param categoryNames 期望与 DataStore 保持一致的有序分类名称列表
     */
    suspend fun syncCategoriesFromDataStore(categoryNames: List<String>) = withContext(Dispatchers.IO) {
        val existingCategories = categoryDao.getAllCategories().first()
        val nameSet = categoryNames.map { it.trim() }.filter { it.isNotEmpty() }.toSet()

        existingCategories.forEach { entity ->
            if (entity.name !in nameSet) {
                categoryDao.deleteCategory(entity.id)
            }
        }

        categoryNames.forEachIndexed { index, name ->
            val trimmed = name.trim()
            if (trimmed.isNotEmpty()) {
                val existing = categoryDao.getCategoryByName(trimmed)
                if (existing == null) {
                    categoryDao.insertCategory(CategoryEntity(name = trimmed, displayOrder = index))
                } else if (existing.displayOrder != index) {
                    categoryDao.updateCategory(existing.copy(displayOrder = index))
                }
            }
        }
    }
}
