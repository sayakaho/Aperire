package com.dollchestra.aperire.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import com.dollchestra.aperire.domain.library.Category
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "categories",
    indices = [Index(value = ["name"], unique = true)]
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val displayOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun toDomain(): Category = Category(
        id = id,
        name = name,
        displayOrder = displayOrder,
        createdAt = createdAt
    )

    companion object {
        fun fromDomain(category: Category): CategoryEntity = CategoryEntity(
            id = category.id,
            name = category.name,
            displayOrder = category.displayOrder,
            createdAt = category.createdAt
        )
    }
}

@Entity(
    tableName = "book_category_cross_ref",
    primaryKeys = ["bookId", "categoryId"],
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["categoryId"])
    ]
)
data class BookCategoryCrossRef(
    val bookId: Long,
    val categoryId: Long
)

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

    @Query("SELECT * FROM categories ORDER BY displayOrder ASC, id ASC")
    suspend fun getAllCategoriesSnapshot(): List<CategoryEntity>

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
