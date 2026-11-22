package com.dollchestra.aperire.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookCategoryCrossRef
import com.dollchestra.aperire.data.db.BookDao
import com.dollchestra.aperire.data.db.BookshelfStateEntity
import com.dollchestra.aperire.data.db.CategoryDao
import com.dollchestra.aperire.data.db.CategoryEntity
import com.dollchestra.aperire.domain.library.BookCategoryBinding
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class CategorySaveResult(
    val category: Category,
    val appliedBookCount: Int = 0
)

/**
 * 书架分类与图书多对多交叉关联的持久化数据仓储。
 */
class CategoryRepository(
    private val db: AppDatabase,
    private val categoryDao: CategoryDao = db.categoryDao(),
    private val bookDao: BookDao = db.bookDao()
) {

    constructor(context: Context) : this(
        db = AppDatabase.getInstance(context)
    )

    fun getAllCategories(): Flow<List<Category>> =
        categoryDao.getAllCategories().map { list -> list.map { it.toDomain() } }

    fun observeSelectedCategoryId(): Flow<Long?> =
        categoryDao.observeSelectedCategoryId()

    suspend fun getSelectedCategoryId(): Long? =
        categoryDao.getSelectedCategoryIdSnapshot()

    suspend fun setSelectedCategoryId(categoryId: Long?) {
        categoryDao.upsertBookshelfState(BookshelfStateEntity(selectedCategoryId = categoryId))
    }

    fun observeCategoryBookIdMap(): Flow<Map<Long, Set<Long>>> =
        categoryDao.getAllBookCategoryCrossRefs().map { refs ->
            val map = mutableMapOf<Long, MutableSet<Long>>()
            for (ref in refs) {
                map.getOrPut(ref.categoryId) { mutableSetOf() }.add(ref.bookId)
            }
            map
        }

    suspend fun getAllCategoryBindings(): List<BookCategoryBinding> =
        categoryDao.getAllBookCategoryCrossRefsSnapshot().map { BookCategoryBinding(it.bookId, it.categoryId) }

    private fun sanitizeName(name: String): String =
        name.replace("\n", "").replace("\r", "").trim()

    suspend fun getOrCreateCategory(
        name: String,
        order: Int? = null,
        autoRule: CategoryAutoRule? = null
    ): Category {
        val sanitized = sanitizeName(name)
        require(sanitized.isNotEmpty()) { "Category name must not be blank" }
        val normalizedRule = autoRule?.normalized()
        return db.withTransaction {
            val existing = categoryDao.getCategoryByName(sanitized)
            if (existing != null) {
                existing.toDomain()
            } else {
                val resolvedOrder = order
                    ?: ((categoryDao.getAllCategoriesSnapshot().maxOfOrNull { it.displayOrder } ?: -1) + 1)
                val encodedRule = CategoryEntity.encodeAutoRule(normalizedRule)
                val id = categoryDao.insertCategory(
                    CategoryEntity(
                        name = sanitized,
                        displayOrder = resolvedOrder,
                        autoRuleJson = encodedRule
                    )
                )
                categoryDao.getCategoryById(id)?.toDomain()
                    ?: Category(
                        id = id,
                        name = sanitized,
                        displayOrder = resolvedOrder,
                        autoRule = normalizedRule
                    )
            }
        }
    }

    suspend fun createCategory(
        name: String,
        autoRule: CategoryAutoRule? = null,
        applyToExistingBooks: Boolean = false,
        selectAfterCreate: Boolean = false
    ): CategorySaveResult {
        val sanitized = sanitizeName(name)
        require(sanitized.isNotEmpty()) { "Category name must not be blank" }
        val normalizedRule = autoRule?.normalized()
        val encodedRule = CategoryEntity.encodeAutoRule(normalizedRule)

        return db.withTransaction {
            val existing = categoryDao.getCategoryByName(sanitized)
            val savedCategory = if (existing != null) {
                val updated = existing.copy(autoRuleJson = encodedRule ?: existing.autoRuleJson)
                if (updated != existing) {
                    categoryDao.updateCategory(updated)
                }
                updated.toDomain()
            } else {
                val resolvedOrder = (categoryDao.getAllCategoriesSnapshot().maxOfOrNull { it.displayOrder } ?: -1) + 1
                val id = categoryDao.insertCategory(
                    CategoryEntity(
                        name = sanitized,
                        displayOrder = resolvedOrder,
                        autoRuleJson = encodedRule
                    )
                )
                categoryDao.getCategoryById(id)?.toDomain()
                    ?: Category(
                        id = id,
                        name = sanitized,
                        displayOrder = resolvedOrder,
                        autoRule = normalizedRule
                    )
            }

            if (selectAfterCreate) {
                categoryDao.upsertBookshelfState(BookshelfStateEntity(selectedCategoryId = savedCategory.id))
            }

            val appliedCount = if (applyToExistingBooks && normalizedRule?.isActive == true) {
                applyAutoRuleToExistingBooksInTransaction(savedCategory.id, normalizedRule)
            } else {
                0
            }
            CategorySaveResult(category = savedCategory, appliedBookCount = appliedCount)
        }
    }

    suspend fun updateCategory(
        categoryId: Long,
        newName: String,
        autoRule: CategoryAutoRule?,
        applyToExistingBooks: Boolean = false
    ): CategorySaveResult? {
        val sanitizedNew = sanitizeName(newName)
        if (sanitizedNew.isEmpty()) return null
        val normalizedRule = autoRule?.normalized()
        val encodedRule = CategoryEntity.encodeAutoRule(normalizedRule)

        return db.withTransaction {
            val existing = categoryDao.getCategoryById(categoryId) ?: return@withTransaction null
            val targetByName = categoryDao.getCategoryByName(sanitizedNew)
            val savedCategory = if (targetByName != null && targetByName.id != existing.id) {
                categoryDao.migrateCategoryCrossRefs(existing.id, targetByName.id)
                if (categoryDao.getSelectedCategoryIdSnapshot() == existing.id) {
                    categoryDao.upsertBookshelfState(BookshelfStateEntity(selectedCategoryId = targetByName.id))
                }
                val mergedTarget = targetByName.copy(autoRuleJson = encodedRule)
                categoryDao.updateCategory(mergedTarget)
                categoryDao.deleteCategory(existing.id)
                mergedTarget.toDomain()
            } else {
                val updated = existing.copy(
                    name = sanitizedNew,
                    autoRuleJson = encodedRule
                )
                categoryDao.updateCategory(updated)
                updated.toDomain()
            }

            val appliedCount = if (applyToExistingBooks && normalizedRule?.isActive == true) {
                applyAutoRuleToExistingBooksInTransaction(savedCategory.id, normalizedRule)
            } else {
                0
            }
            CategorySaveResult(category = savedCategory, appliedBookCount = appliedCount)
        }
    }

    suspend fun applyAutoRuleToExistingBooks(categoryId: Long, rule: CategoryAutoRule): Int {
        val normalized = rule.normalized() ?: return 0
        if (!normalized.isActive) return 0
        return db.withTransaction {
            applyAutoRuleToExistingBooksInTransaction(categoryId, normalized)
        }
    }

    private suspend fun applyAutoRuleToExistingBooksInTransaction(
        categoryId: Long,
        rule: CategoryAutoRule
    ): Int {
        val matchedRefs = bookDao.getAllBooksSnapshot()
            .asSequence()
            .map { it.toDomain() }
            .filter { rule.matches(it) }
            .map { BookCategoryCrossRef(bookId = it.id, categoryId = categoryId) }
            .toList()
        if (matchedRefs.isEmpty()) return 0
        return categoryDao.insertBookCategoryCrossRefs(matchedRefs).count { it != -1L }
    }

    suspend fun deleteCategoryByName(name: String): Int {
        val sanitized = sanitizeName(name)
        if (sanitized.isEmpty()) return 0
        return categoryDao.deleteCategoryByName(sanitized)
    }

    suspend fun renameCategory(oldName: String, newName: String) {
        val sanitizedOld = sanitizeName(oldName)
        val sanitizedNew = sanitizeName(newName)
        if (sanitizedOld.isEmpty() || sanitizedNew.isEmpty() || sanitizedOld == sanitizedNew) return

        db.withTransaction {
            val oldEntity = categoryDao.getCategoryByName(sanitizedOld) ?: return@withTransaction
            val targetEntity = categoryDao.getCategoryByName(sanitizedNew)
            if (targetEntity != null) {
                if (targetEntity.id != oldEntity.id) {
                    categoryDao.migrateCategoryCrossRefs(oldEntity.id, targetEntity.id)
                    if (categoryDao.getSelectedCategoryIdSnapshot() == oldEntity.id) {
                        categoryDao.upsertBookshelfState(BookshelfStateEntity(selectedCategoryId = targetEntity.id))
                    }
                    categoryDao.deleteCategory(oldEntity.id)
                }
            } else {
                categoryDao.updateCategory(oldEntity.copy(name = sanitizedNew))
            }
        }
    }

    suspend fun moveCategory(categoryId: Long, targetAdjacentId: Long, isAfter: Boolean) {
        if (categoryId == targetAdjacentId) return
        db.withTransaction {
            val ordered = categoryDao.getAllCategoriesSnapshot().toMutableList()
            val fromIndex = ordered.indexOfFirst { it.id == categoryId }
            if (fromIndex == -1) return@withTransaction
            val item = ordered.removeAt(fromIndex)

            val targetIndex = ordered.indexOfFirst { it.id == targetAdjacentId }
            if (targetIndex == -1) return@withTransaction

            val insertionIndex = if (isAfter) targetIndex + 1 else targetIndex
            val safeIndex = insertionIndex.coerceIn(0, ordered.size)
            ordered.add(safeIndex, item)

            ordered.forEachIndexed { index, entity ->
                if (entity.displayOrder != index) {
                    categoryDao.updateCategory(entity.copy(displayOrder = index))
                }
            }
        }
    }

    suspend fun setBookCategories(bookId: Long, categoryIds: List<Long>) {
        db.withTransaction {
            categoryDao.deleteCategoriesForBook(bookId)
            val refs = categoryIds.map { BookCategoryCrossRef(bookId = bookId, categoryId = it) }
            if (refs.isNotEmpty()) {
                categoryDao.insertBookCategoryCrossRefs(refs)
            }
        }
    }

    suspend fun setBooksCategories(bookIds: Set<Long>, categoryIds: List<Long>) {
        if (bookIds.isEmpty()) return
        db.withTransaction {
            categoryDao.deleteCategoriesForBooks(bookIds)
            if (categoryIds.isNotEmpty()) {
                val refs = bookIds.flatMap { bookId ->
                    categoryIds.map { categoryId -> BookCategoryCrossRef(bookId = bookId, categoryId = categoryId) }
                }
                categoryDao.insertBookCategoryCrossRefs(refs)
            }
        }
    }

    suspend fun addBookToCategory(bookId: Long, categoryId: Long) {
        categoryDao.insertBookCategoryCrossRef(BookCategoryCrossRef(bookId = bookId, categoryId = categoryId))
    }

    suspend fun addBookCategoryBindings(bindings: List<BookCategoryBinding>) {
        if (bindings.isEmpty()) return
        val refs = bindings.map { BookCategoryCrossRef(bookId = it.bookId, categoryId = it.categoryId) }
        categoryDao.insertBookCategoryCrossRefs(refs)
    }

    suspend fun removeBookFromCategory(bookId: Long, categoryId: Long) {
        categoryDao.deleteBookCategoryCrossRef(bookId, categoryId)
    }

    fun getCategoriesForBook(bookId: Long): Flow<List<Category>> =
        categoryDao.getCategoriesForBook(bookId).map { list -> list.map { it.toDomain() } }

    suspend fun mergeCategoriesFromSync(remoteCategoryNames: List<String>) {
        val normalizedRemote = remoteCategoryNames
            .map(::sanitizeName)
            .filter { it.isNotEmpty() }
            .distinct()
        if (normalizedRemote.isEmpty()) return

        db.withTransaction {
            val existing = categoryDao.getAllCategoriesSnapshot()
            val existingNames = existing.map { it.name }.toSet()
            var nextOrder = (existing.maxOfOrNull { it.displayOrder } ?: -1) + 1

            for (name in normalizedRemote) {
                if (name !in existingNames) {
                    categoryDao.insertCategory(CategoryEntity(name = name, displayOrder = nextOrder++))
                }
            }
        }
    }
}
