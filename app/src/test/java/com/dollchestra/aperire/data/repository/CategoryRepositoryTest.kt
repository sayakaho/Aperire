package com.dollchestra.aperire.data.repository

import android.content.Context
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookEntity
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class CategoryRepositoryTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: CategoryRepository

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        database = AppDatabase.getInstance(context)
        runBlocking(Dispatchers.IO) {
            database.clearAllTables()
        }
        repository = CategoryRepository(context)
    }

    @Test
    fun getOrCreateCategory_sanitizesAppendsAndRejectsBlank() = runBlocking {
        val first = repository.getOrCreateCategory("  科幻\n ")
        val second = repository.getOrCreateCategory("\r 悬疑 ")
        val duplicate = repository.getOrCreateCategory("科幻")

        assertEquals("科幻", first.name)
        assertEquals(0, first.displayOrder)
        assertEquals("悬疑", second.name)
        assertEquals(1, second.displayOrder)
        assertEquals(first.id, duplicate.id)

        repository.deleteCategoryByName("科幻")
        val third = repository.getOrCreateCategory("轻小说")
        assertEquals(2, third.displayOrder)
        assertEquals(listOf("悬疑", "轻小说"), repository.getAllCategories().first().map { it.name })

        try {
            repository.getOrCreateCategory(" \n\r ")
            fail("Expected IllegalArgumentException for blank category name")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun renameCategory_updatesNameAndMergesCrossRefsWithoutLosingBooks() = runBlocking {
        val book1 = seedBook("Book 1")
        val book2 = seedBook("Book 2")
        val book3 = seedBook("Book 3")

        val sciFi = repository.getOrCreateCategory("科幻")
        val hardSciFi = repository.getOrCreateCategory("硬核科幻")
        val temporary = repository.getOrCreateCategory("旧名")

        repository.addBookToCategory(book1, sciFi.id)
        repository.addBookToCategory(book2, sciFi.id)
        repository.addBookToCategory(book2, hardSciFi.id)
        repository.addBookToCategory(book3, hardSciFi.id)
        repository.addBookToCategory(book1, temporary.id)

        repository.renameCategory("旧名", " 新名\n ")
        val renamed = repository.getAllCategories().first().first { it.id == temporary.id }
        assertEquals("新名", renamed.name)
        assertEquals(temporary.displayOrder, renamed.displayOrder)
        assertEquals(setOf(book1), repository.observeCategoryBookIdMap().first()[renamed.id])

        repository.renameCategory("科幻", "硬核科幻")
        val categories = repository.getAllCategories().first()
        assertEquals(listOf("硬核科幻", "新名"), categories.map { it.name })
        assertEquals(
            setOf(book1, book2, book3),
            repository.observeCategoryBookIdMap().first()[hardSciFi.id]
        )
    }

    @Test
    fun moveCategory_reordersAndPersistsDisplayOrder() = runBlocking {
        val c1 = repository.getOrCreateCategory("第一")
        val c2 = repository.getOrCreateCategory("第二")
        val c3 = repository.getOrCreateCategory("第三")

        repository.moveCategory(categoryId = c3.id, targetAdjacentId = c1.id, isAfter = false)
        val afterMove = repository.getAllCategories().first()
        assertEquals(listOf("第三", "第一", "第二"), afterMove.map { it.name })
        assertEquals(listOf(0, 1, 2), afterMove.map { it.displayOrder })

        repository.moveCategory(categoryId = -1L, targetAdjacentId = c1.id, isAfter = false)
        repository.moveCategory(categoryId = c1.id, targetAdjacentId = c1.id, isAfter = true)
        assertEquals(listOf("第三", "第一", "第二"), repository.getAllCategories().first().map { it.name })
    }

    @Test
    fun deleteCategoryByName_sanitizesAndDeletesBindings() = runBlocking {
        val bookId = seedBook("Target Book")
        val toDelete = repository.getOrCreateCategory("待删")
        repository.getOrCreateCategory("保留")
        repository.addBookToCategory(bookId, toDelete.id)

        assertEquals(0, repository.deleteCategoryByName(" \n "))
        assertEquals(1, repository.deleteCategoryByName("  待删\r "))
        assertEquals(listOf("保留"), repository.getAllCategories().first().map { it.name })
        assertTrue(repository.getAllCategoryBindings().isEmpty())
    }

    @Test
    fun mergeCategoriesFromSnapshot_preservesLocalOrderAndAppendsMissingRemote() = runBlocking {
        val bookId = seedBook("Synced Book")
        val localOne = repository.getOrCreateCategory("本地一")
        repository.getOrCreateCategory("本地二")
        repository.addBookToCategory(bookId, localOne.id)

        repository.mergeCategoriesFromSnapshot(
            listOf(
                CategoryRepository.SyncedCategoryRecord(name = "  ", displayOrder = -1),
                CategoryRepository.SyncedCategoryRecord(name = "本地二\n", displayOrder = 0, updatedAt = 1L),
                CategoryRepository.SyncedCategoryRecord(name = "远端三", displayOrder = -1),
                CategoryRepository.SyncedCategoryRecord(name = "本地一", displayOrder = 9, updatedAt = 1L),
                CategoryRepository.SyncedCategoryRecord(name = "远端四\r", displayOrder = -1),
                CategoryRepository.SyncedCategoryRecord(name = "远端三", displayOrder = -1)
            )
        )

        val merged = repository.getAllCategories().first()
        assertEquals(listOf("本地一", "本地二", "远端三", "远端四"), merged.map { it.name })
        assertEquals(listOf("本地一"), repository.getCategoriesForBook(bookId).first().map { it.name })
    }

    @Test
    fun selectedCategoryId_usesRoomSingleSourceOfTruthWithForeignKeyCascade() = runBlocking {
        assertNull(repository.observeSelectedCategoryId().first())

        val created = repository.createCategory(name = "科幻", selectAfterCreate = true)
        assertEquals(created.id, repository.observeSelectedCategoryId().first())
        assertEquals(created.id, repository.getSelectedCategoryId())

        // 重命名不影响外键指向的 ID
        repository.updateCategory(categoryId = created.id, newName = "硬科幻", autoRule = null)
        assertEquals(created.id, repository.observeSelectedCategoryId().first())

        // 同名合并时选中指针平滑迁移到目标分类
        val target = repository.getOrCreateCategory("星际")
        repository.updateCategory(categoryId = created.id, newName = "星际", autoRule = null)
        assertEquals(target.id, repository.observeSelectedCategoryId().first())

        // 删除当前选中分类时，SQLite 外键 ON DELETE SET NULL 自动回退为 null (ALL)
        repository.deleteCategoryByName("星际")
        assertNull(repository.observeSelectedCategoryId().first())
        assertNull(repository.getSelectedCategoryId())
    }

    @Test
    fun updateBooksCategoriesDelta_addsAndRemovesWithoutOverwritingUnchangedCategories() = runBlocking {
        val bookA = seedBook("Book A")
        val bookB = seedBook("Book B")
        val sciFi = repository.getOrCreateCategory("科幻")
        val mystery = repository.getOrCreateCategory("悬疑")
        val backlog = repository.getOrCreateCategory("待读")

        repository.addBookToCategory(bookA, sciFi.id)
        repository.addBookToCategory(bookA, mystery.id)
        repository.addBookToCategory(bookB, mystery.id)

        // 批量给 A+B 追加「待读」，同时移除「悬疑」，但保留 A 的「科幻」（模拟三态 Indeterminate 不改动）
        repository.updateBooksCategoriesDelta(
            bookIds = setOf(bookA, bookB),
            addCategoryIds = setOf(backlog.id),
            removeCategoryIds = setOf(mystery.id)
        )

        assertEquals(setOf(sciFi.id, backlog.id), repository.getCategoriesForBook(bookA).first().map { it.id }.toSet())
        assertEquals(setOf(backlog.id), repository.getCategoriesForBook(bookB).first().map { it.id }.toSet())
    }

    @Test
    fun mergeCategory_migratesBooksSelectionAndRemovesSource() = runBlocking {
        val book1 = seedBook("Book 1")
        val book2 = seedBook("Book 2")
        val source = repository.createCategory(name = "日轻", selectAfterCreate = true)
        val target = repository.createCategory(name = "轻小说", selectAfterCreate = false)
        repository.addBookToCategory(book1, source.id)
        repository.addBookToCategory(book2, target.id)

        val merged = repository.mergeCategory(source.id, target.id)
        assertEquals(target.id, merged?.id)
        assertEquals(target.id, repository.getSelectedCategoryId())
        assertEquals(listOf("轻小说"), repository.getAllCategories().first().map { it.name })
        assertEquals(setOf(book1, book2), repository.observeCategoryBookIdMap().first()[target.id])
    }

    private suspend fun seedBook(title: String): Long = database.bookDao().insertBook(
        BookEntity(
            bookUuid = UUID.randomUUID().toString(),
            title = title,
            totalChapters = 1
        )
    )
}
