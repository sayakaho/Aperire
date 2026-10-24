package com.dollchestra.aperire.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.dollchestra.aperire.data.db.entity.BookCategoryCrossRef
import com.dollchestra.aperire.data.db.entity.CategoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {

    @Insert
    suspend fun insertCategory(category: CategoryEntity): Long

    @Update
    suspend fun updateCategory(category: CategoryEntity): Int

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteCategory(id: Long): Int

    @Query("DELETE FROM categories WHERE name = :name")
    suspend fun deleteCategoryByName(name: String): Int

    @Query("SELECT * FROM categories ORDER BY displayOrder ASC, id ASC")
    fun getAllCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE id = :id LIMIT 1")
    suspend fun getCategoryById(id: Long): CategoryEntity?

    @Query("SELECT * FROM categories WHERE name = :name LIMIT 1")
    suspend fun getCategoryByName(name: String): CategoryEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBookCategoryCrossRef(crossRef: BookCategoryCrossRef): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBookCategoryCrossRefs(crossRefs: List<BookCategoryCrossRef>): List<Long>

    @Query("UPDATE OR IGNORE book_category_cross_ref SET categoryId = :targetCategoryId WHERE categoryId = :oldCategoryId")
    suspend fun migrateCategoryCrossRefs(oldCategoryId: Long, targetCategoryId: Long): Int

    @Query("DELETE FROM book_category_cross_ref WHERE bookId = :bookId AND categoryId = :categoryId")
    suspend fun deleteBookCategoryCrossRef(bookId: Long, categoryId: Long): Int

    @Query("DELETE FROM book_category_cross_ref WHERE bookId = :bookId")
    suspend fun deleteCategoriesForBook(bookId: Long): Int

    @Query("DELETE FROM book_category_cross_ref WHERE bookId IN (:bookIds)")
    suspend fun deleteCategoriesForBooks(bookIds: Collection<Long>): Int

    @Query("""
        SELECT c.* FROM categories c
        INNER JOIN book_category_cross_ref ref ON c.id = ref.categoryId
        WHERE ref.bookId = :bookId
        ORDER BY c.displayOrder ASC
    """)
    fun getCategoriesForBook(bookId: Long): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM book_category_cross_ref")
    fun getAllBookCategoryCrossRefs(): Flow<List<BookCategoryCrossRef>>

    @Query("SELECT * FROM book_category_cross_ref")
    suspend fun getAllBookCategoryCrossRefsSnapshot(): List<BookCategoryCrossRef>
}
