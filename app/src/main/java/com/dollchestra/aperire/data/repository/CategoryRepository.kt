package com.dollchestra.aperire.data.repository

import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.entity.BookCategoryCrossRef
import com.dollchestra.aperire.data.db.entity.BookshelfBuiltInCounts
import com.dollchestra.aperire.data.db.entity.CategoryBookCount
import com.dollchestra.aperire.data.db.entity.CategoryEntity
import com.dollchestra.aperire.domain.model.Book
import com.dollchestra.aperire.domain.model.Category
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * 书架分类、书籍-分类交叉引用与书架聚合计数的读写入口。
 */
class CategoryRepository(context: android.content.Context) {

    private val db = AppDatabase.getInstance(context)
    private val categoryDao = db.categoryDao()
    private val bookDao = db.bookDao()

    fun getBookshelfBuiltInCounts(): Flow<BookshelfBuiltInCounts> =
        bookDao.observeBookshelfBuiltInCounts()

    fun getCategoryBookCounts(): Flow<List<CategoryBookCount>> =
        categoryDao.observeCategoryBookCounts()

    fun getAllCategories(): Flow<List<Category>> =
        categoryDao.getAllCategories().map { list -> list.map { it.toDomain() } }

    fun getAllBookCategoryCrossRefs(): Flow<List<BookCategoryCrossRef>> =
        categoryDao.getAllBookCategoryCrossRefs()

    suspend fun getOrCreateCategory(name: String, order: Int = 0): CategoryEntity = withContext(Dispatchers.IO) {
        val trimmed = name.trim()
        val existing = categoryDao.getCategoryByName(trimmed)
        if (existing != null) {
            existing
        } else {
            val id = categoryDao.insertCategory(CategoryEntity(name = trimmed, displayOrder = order))
            categoryDao.getCategoryById(id) ?: CategoryEntity(id = id, name = trimmed, displayOrder = order)
        }
    }

    suspend fun addCategory(name: String, order: Int = 0): Long = withContext(Dispatchers.IO) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Category name must not be empty" }
        categoryDao.insertCategory(CategoryEntity(name = trimmed, displayOrder = order))
    }

    suspend fun updateCategory(category: Category): Int = withContext(Dispatchers.IO) {
        categoryDao.updateCategory(CategoryEntity.fromDomain(category))
    }

    suspend fun deleteCategory(categoryId: Long): Int = withContext(Dispatchers.IO) {
        categoryDao.deleteCategory(categoryId)
    }

    suspend fun deleteCategoryByName(name: String): Int = withContext(Dispatchers.IO) {
        categoryDao.deleteCategoryByName(name.trim())
    }

    suspend fun renameCategory(oldName: String, newName: String) = withContext(Dispatchers.IO) {
        val trimmedOld = oldName.trim()
        val trimmedNew = newName.trim()
        if (trimmedOld.isEmpty() || trimmedNew.isEmpty() || trimmedOld == trimmedNew) return@withContext
        val existing = categoryDao.getCategoryByName(trimmedOld)
        if (existing != null) {
            categoryDao.updateCategory(existing.copy(name = trimmedNew))
        }
    }

    suspend fun setBookCategories(bookId: Long, categoryIds: List<Long>) = withContext(Dispatchers.IO) {
        categoryDao.deleteCategoriesForBook(bookId)
        val refs = categoryIds.map { BookCategoryCrossRef(bookId = bookId, categoryId = it) }
        if (refs.isNotEmpty()) {
            categoryDao.insertBookCategoryCrossRefs(refs)
        }
    }

    suspend fun addBookToCategory(bookId: Long, categoryId: Long) = withContext(Dispatchers.IO) {
        categoryDao.insertBookCategoryCrossRef(BookCategoryCrossRef(bookId = bookId, categoryId = categoryId))
    }

    suspend fun removeBookFromCategory(bookId: Long, categoryId: Long) = withContext(Dispatchers.IO) {
        categoryDao.deleteBookCategoryCrossRef(bookId, categoryId)
    }

    fun getCategoriesForBook(bookId: Long): Flow<List<Category>> =
        categoryDao.getCategoriesForBook(bookId).map { list -> list.map { it.toDomain() } }

    fun getBooksForCategory(categoryId: Long): Flow<List<Book>> =
        categoryDao.getBooksForCategory(categoryId).map { list -> list.map { it.toDomain() } }

    suspend fun syncCategoriesFromDataStore(categoryNames: List<String>) = withContext(Dispatchers.IO) {
        val existingCategories = categoryDao.getAllCategories().first()
        val nameSet = categoryNames.map { it.trim() }.filter { it.isNotEmpty() }.toSet()

        // 清理数据库中已被移除的分类（外键自动级联删除 cross refs）
        existingCategories.forEach { entity ->
            if (entity.name !in nameSet) {
                categoryDao.deleteCategory(entity.id)
            }
        }

        // 新增未存在的分类或更新排序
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
