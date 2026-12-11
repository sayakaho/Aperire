package com.dollchestra.aperire.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookCategoryCrossRef
import com.dollchestra.aperire.data.db.BookshelfStateEntity
import com.dollchestra.aperire.data.db.CategoryDao
import com.dollchestra.aperire.data.db.CategoryEntity
import com.dollchestra.aperire.domain.library.BookCategoryBinding
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * 书架分类与图书多对多交叉关联的持久化数据仓储。
 */
class CategoryRepository(
    private val db: AppDatabase,
    private val categoryDao: CategoryDao = db.categoryDao()
) {

    constructor(context: Context) : this(
        db = AppDatabase.getInstance(context)
    )

    fun getAllCategories(): Flow<List<Category>> =
        categoryDao.getAllCategories().map { list -> list.map { it.toDomain() } }

    suspend fun getAllCategoriesSnapshot(): List<Category> =
        categoryDao.getAllCategoriesSnapshot().map { it.toDomain() }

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
        val now = System.currentTimeMillis()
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
                        createdAt = now,
                        autoRuleJson = encodedRule,
                        updatedAt = now
                    )
                )
                categoryDao.getCategoryById(id)?.toDomain()
                    ?: Category(
                        id = id,
                        name = sanitized,
                        displayOrder = resolvedOrder,
                        createdAt = now,
                        autoRule = normalizedRule,
                        updatedAt = now
                    )
            }
        }
    }

    suspend fun createCategory(
        name: String,
        autoRule: CategoryAutoRule? = null,
        selectAfterCreate: Boolean = false
    ): Category {
        val sanitized = sanitizeName(name)
        require(sanitized.isNotEmpty()) { "Category name must not be blank" }
        val normalizedRule = autoRule?.normalized()
        val encodedRule = CategoryEntity.encodeAutoRule(normalizedRule)

        val now = System.currentTimeMillis()
        return db.withTransaction {
            val existing = categoryDao.getCategoryByName(sanitized)
            val savedCategory = if (existing != null) {
                val nextRule = encodedRule ?: existing.autoRuleJson
                val updated = if (nextRule != existing.autoRuleJson) {
                    existing.copy(autoRuleJson = nextRule, updatedAt = now)
                } else {
                    existing
                }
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
                        createdAt = now,
                        autoRuleJson = encodedRule,
                        updatedAt = now
                    )
                )
                categoryDao.getCategoryById(id)?.toDomain()
                    ?: Category(
                        id = id,
                        name = sanitized,
                        displayOrder = resolvedOrder,
                        createdAt = now,
                        autoRule = normalizedRule,
                        updatedAt = now
                    )
            }

            if (selectAfterCreate) {
                categoryDao.upsertBookshelfState(BookshelfStateEntity(selectedCategoryId = savedCategory.id))
            }

            savedCategory
        }
    }

    suspend fun updateCategory(
        categoryId: Long,
        newName: String,
        autoRule: CategoryAutoRule?
    ): Category? {
        val sanitizedNew = sanitizeName(newName)
        if (sanitizedNew.isEmpty()) return null
        val normalizedRule = autoRule?.normalized()
        val encodedRule = CategoryEntity.encodeAutoRule(normalizedRule)

        val now = System.currentTimeMillis()
        return db.withTransaction {
            val existing = categoryDao.getCategoryById(categoryId) ?: return@withTransaction null
            val targetByName = categoryDao.getCategoryByName(sanitizedNew)
            if (targetByName != null && targetByName.id != existing.id) {
                categoryDao.migrateCategoryCrossRefs(existing.id, targetByName.id)
                if (categoryDao.getSelectedCategoryIdSnapshot() == existing.id) {
                    categoryDao.upsertBookshelfState(BookshelfStateEntity(selectedCategoryId = targetByName.id))
                }
                val mergedTarget = targetByName.copy(autoRuleJson = encodedRule, updatedAt = now)
                categoryDao.updateCategory(mergedTarget)
                categoryDao.deleteCategory(existing.id)
                mergedTarget.toDomain()
            } else {
                val updated = existing.copy(
                    name = sanitizedNew,
                    autoRuleJson = encodedRule,
                    updatedAt = now
                )
                categoryDao.updateCategory(updated)
                updated.toDomain()
            }
        }
    }

    suspend fun deleteCategory(categoryId: Long): Int =
        categoryDao.deleteCategory(categoryId)

    suspend fun mergeCategory(sourceCategoryId: Long, targetCategoryId: Long): Category? {
        if (sourceCategoryId == targetCategoryId) return null
        val now = System.currentTimeMillis()
        return db.withTransaction {
            val source = categoryDao.getCategoryById(sourceCategoryId) ?: return@withTransaction null
            val target = categoryDao.getCategoryById(targetCategoryId) ?: return@withTransaction null
            categoryDao.migrateCategoryCrossRefs(source.id, target.id)
            if (categoryDao.getSelectedCategoryIdSnapshot() == source.id) {
                categoryDao.upsertBookshelfState(BookshelfStateEntity(selectedCategoryId = target.id))
            }
            val updatedTarget = target.copy(updatedAt = now)
            categoryDao.updateCategory(updatedTarget)
            categoryDao.deleteCategory(source.id)
            updatedTarget.toDomain()
        }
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
                categoryDao.updateCategory(oldEntity.copy(name = sanitizedNew, updatedAt = System.currentTimeMillis()))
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

            val now = System.currentTimeMillis()
            ordered.forEachIndexed { index, entity ->
                if (entity.displayOrder != index) {
                    categoryDao.updateCategory(entity.copy(displayOrder = index, updatedAt = now))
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

    suspend fun updateBooksCategoriesDelta(
        bookIds: Set<Long>,
        addCategoryIds: Set<Long>,
        removeCategoryIds: Set<Long>
    ) {
        if (bookIds.isEmpty()) return
        val effectiveRemove = removeCategoryIds - addCategoryIds
        if (addCategoryIds.isEmpty() && effectiveRemove.isEmpty()) return
        db.withTransaction {
            if (effectiveRemove.isNotEmpty()) {
                categoryDao.deleteBooksFromCategories(bookIds, effectiveRemove)
            }
            if (addCategoryIds.isNotEmpty()) {
                val refs = bookIds.flatMap { bookId ->
                    addCategoryIds.map { categoryId -> BookCategoryCrossRef(bookId = bookId, categoryId = categoryId) }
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

    data class SyncedCategoryRecord(
        val name: String,
        val displayOrder: Int = 0,
        val createdAt: Long = 0L,
        val autoRuleJson: String? = null,
        val updatedAt: Long = 0L
    )

    suspend fun mergeCategoriesFromSnapshot(remoteCategories: List<SyncedCategoryRecord>) {
        val sanitized = remoteCategories.mapNotNull { record ->
            val cleanName = sanitizeName(record.name)
            if (cleanName.isEmpty()) null else record.copy(name = cleanName)
        }.distinctBy { it.name }
        if (sanitized.isEmpty()) return

        db.withTransaction {
            val existingByName = categoryDao.getAllCategoriesSnapshot().associateBy { it.name }
            var nextOrder = (existingByName.values.maxOfOrNull { it.displayOrder } ?: -1) + 1

            for (remote in sanitized) {
                val local = existingByName[remote.name]
                if (local == null) {
                    val resolvedOrder = if (remote.displayOrder >= 0) remote.displayOrder else nextOrder++
                    val now = System.currentTimeMillis()
                    categoryDao.insertCategory(
                        CategoryEntity(
                            name = remote.name,
                            displayOrder = resolvedOrder,
                            createdAt = remote.createdAt.takeIf { it > 0L } ?: now,
                            autoRuleJson = remote.autoRuleJson,
                            updatedAt = remote.updatedAt.takeIf { it > 0L } ?: now
                        )
                    )
                } else {
                    val localUpdated = maxOf(local.updatedAt, local.createdAt)
                    val remoteUpdated = maxOf(remote.updatedAt, remote.createdAt)
                    if (remoteUpdated > localUpdated) {
                        categoryDao.updateCategory(
                            local.copy(
                                displayOrder = remote.displayOrder,
                                autoRuleJson = remote.autoRuleJson ?: local.autoRuleJson,
                                updatedAt = remoteUpdated
                            )
                        )
                    } else if (local.autoRuleJson.isNullOrBlank() && !remote.autoRuleJson.isNullOrBlank()) {
                        categoryDao.updateCategory(local.copy(autoRuleJson = remote.autoRuleJson))
                    }
                }
            }
        }
    }
}
