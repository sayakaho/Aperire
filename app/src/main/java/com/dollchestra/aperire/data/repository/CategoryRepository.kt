package com.dollchestra.aperire.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.entity.BookCategoryCrossRef
import com.dollchestra.aperire.data.db.entity.CategoryEntity
import com.dollchestra.aperire.domain.library.BookCategoryBinding
import com.dollchestra.aperire.domain.library.Category
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * 书架分类与图书多对多交叉关联的持久化数据仓储。
 */
class CategoryRepository(context: Context) {

    private val db = AppDatabase.getInstance(context)
    private val categoryDao = db.categoryDao()

    fun getAllCategories(): Flow<List<Category>> =
        categoryDao.getAllCategories().map { list -> list.map { it.toDomain() } }

    fun observeCategoryBookIdMap(): Flow<Map<Long, Set<Long>>> =
        categoryDao.getAllBookCategoryCrossRefs().map { refs ->
            val map = mutableMapOf<Long, MutableSet<Long>>()
            for (ref in refs) {
                map.getOrPut(ref.categoryId) { mutableSetOf() }.add(ref.bookId)
            }
            map
        }

    suspend fun getAllCategoryBindings(): List<BookCategoryBinding> = withContext(Dispatchers.IO) {
        categoryDao.getAllBookCategoryCrossRefsSnapshot().map { BookCategoryBinding(it.bookId, it.categoryId) }
    }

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

    suspend fun deleteCategoryByName(name: String): Int = withContext(Dispatchers.IO) {
        categoryDao.deleteCategoryByName(name.trim())
    }

    suspend fun renameCategory(oldName: String, newName: String) = withContext(Dispatchers.IO) {
        val trimmedOld = oldName.trim()
        val trimmedNew = newName.trim()
        if (trimmedOld.isEmpty() || trimmedNew.isEmpty() || trimmedOld == trimmedNew) return@withContext

        db.withTransaction {
            val oldEntity = categoryDao.getCategoryByName(trimmedOld) ?: return@withTransaction
            val targetEntity = categoryDao.getCategoryByName(trimmedNew)
            if (targetEntity != null) {
                if (targetEntity.id != oldEntity.id) {
                    val refsToMigrate = categoryDao.getAllBookCategoryCrossRefsSnapshot()
                        .filter { it.categoryId == oldEntity.id }
                        .map { BookCategoryCrossRef(bookId = it.bookId, categoryId = targetEntity.id) }
                    if (refsToMigrate.isNotEmpty()) {
                        categoryDao.insertBookCategoryCrossRefs(refsToMigrate)
                    }
                    categoryDao.deleteCategory(oldEntity.id)
                }
            } else {
                categoryDao.updateCategory(oldEntity.copy(name = trimmedNew))
            }
        }
    }

    suspend fun setBookCategories(bookId: Long, categoryIds: List<Long>) = withContext(Dispatchers.IO) {
        db.withTransaction {
            categoryDao.deleteCategoriesForBook(bookId)
            val refs = categoryIds.map { BookCategoryCrossRef(bookId = bookId, categoryId = it) }
            if (refs.isNotEmpty()) {
                categoryDao.insertBookCategoryCrossRefs(refs)
            }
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

    suspend fun syncCategoriesFromDataStore(categoryNames: List<String>) = withContext(Dispatchers.IO) {
        val orderedNames = categoryNames.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val nameSet = orderedNames.toSet()

        db.withTransaction {
            val existingByName = categoryDao.getAllCategories().first().associateBy { it.name }

            for (entity in existingByName.values) {
                if (entity.name !in nameSet) {
                    categoryDao.deleteCategory(entity.id)
                }
            }

            orderedNames.forEachIndexed { index, name ->
                val existing = existingByName[name]
                if (existing == null) {
                    categoryDao.insertCategory(CategoryEntity(name = name, displayOrder = index))
                } else if (existing.displayOrder != index) {
                    categoryDao.updateCategory(existing.copy(displayOrder = index))
                }
            }
        }
    }
}
