package com.dollchestra.aperire.ui.settings

import android.app.Application
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.testutil.pumpUntil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class CategoryManagementStateTest {

    private lateinit var application: Application
    private lateinit var viewModel: CategoryManagementViewModel

    @Before
    fun setUp() {
        application = RuntimeEnvironment.getApplication()
        viewModel = CategoryManagementViewModel(application)
    }

    @Test
    fun categorySanitize_cleansNewlinesAndTrims() {
        assertEquals("科幻小说", Category.sanitizeName("  \n科幻小说\r  "))
        assertEquals("", Category.sanitizeName("  \n\r  "))
    }

    @Test
    fun addCategory_handlesSanitization() = runBlocking {
        val collector = launch(Dispatchers.Unconfined) { viewModel.categories.collect {} }
        try {
            viewModel.addCategory("   ")
            viewModel.addCategory("测试分类")
            pumpUntil {
                viewModel.categories.value.any { it.name == "测试分类" }
            }
            val categories = viewModel.categories.value
            assertTrue(categories.any { it.name == "测试分类" })
            assertTrue(categories.none { it.name.isBlank() })
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun addCategory_duplicateEmitsUiEvent() = runBlocking {
        val events = mutableListOf<CategoryUiEvent>()
        val categoryCollector = launch(Dispatchers.Unconfined) { viewModel.categories.collect {} }
        val eventCollector = launch(Dispatchers.Unconfined) { viewModel.uiEvent.collect { events.add(it) } }
        try {
            viewModel.addCategory("科幻")
            pumpUntil {
                viewModel.categories.value.any { it.name == "科幻" }
            }

            viewModel.addCategory("科幻")
            pumpUntil { events.isNotEmpty() }
            assertEquals(CategoryUiEvent.ShowMessage(R.string.bookshelf_settings_category_exists), events.firstOrNull())
        } finally {
            categoryCollector.cancel()
            eventCollector.cancel()
        }
    }

    @Test
    fun deleteCategory_prunesOrphanedBookshelfSettings() = runBlocking {
        val settingsStore = AppDataRegistry.bookshelfSettingsStore(application)
        settingsStore.resetToDefaults()
        val collector = launch(Dispatchers.Unconfined) { viewModel.categories.collect {} }
        try {
            viewModel.addCategory("待删分类")
            pumpUntil { viewModel.categories.value.any { it.name == "待删分类" } }
            val created = viewModel.categories.value.first { it.name == "待删分类" }
            val key = BookshelfCategory.Custom(created.id, created.name).key

            settingsStore.updateStartupCategoryKey(key)
            settingsStore.updateCategoryViewConfig(key) { it.copy(viewMode = BookshelfViewMode.List) }
            assertEquals(key, settingsStore.settingsState.value.startupCategoryKey)
            assertTrue(key in settingsStore.settingsState.value.categoryViewConfigs)

            viewModel.deleteCategory(created)
            pumpUntil {
                viewModel.categories.value.none { it.id == created.id } &&
                    settingsStore.settingsState.value.startupCategoryKey == null
            }

            assertNull(settingsStore.settingsState.value.startupCategoryKey)
            assertFalse(key in settingsStore.settingsState.value.categoryViewConfigs)
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun mergeCategory_migratesStartupKeyAndEmitsSuccessMessage() = runBlocking {
        val settingsStore = AppDataRegistry.bookshelfSettingsStore(application)
        settingsStore.resetToDefaults()
        val events = mutableListOf<CategoryUiEvent>()
        val collector = launch(Dispatchers.Unconfined) { viewModel.categories.collect {} }
        val eventCollector = launch(Dispatchers.Unconfined) { viewModel.uiEvent.collect { events.add(it) } }
        try {
            viewModel.addCategory("旧分组")
            viewModel.addCategory("目标分组")
            pumpUntil {
                viewModel.categories.value.any { it.name == "旧分组" } &&
                    viewModel.categories.value.any { it.name == "目标分组" }
            }
            val source = viewModel.categories.value.first { it.name == "旧分组" }
            val target = viewModel.categories.value.first { it.name == "目标分组" }
            val sourceKey = BookshelfCategory.Custom(source.id, source.name).key
            val targetKey = BookshelfCategory.Custom(target.id, target.name).key
            settingsStore.updateStartupCategoryKey(sourceKey)

            viewModel.mergeCategory(source, target)
            pumpUntil {
                viewModel.categories.value.none { it.id == source.id } &&
                    settingsStore.settingsState.value.startupCategoryKey == targetKey &&
                    events.isNotEmpty()
            }

            assertEquals(targetKey, settingsStore.settingsState.value.startupCategoryKey)
            assertEquals(
                CategoryUiEvent.ShowMessage(
                    messageRes = R.string.bookshelf_category_merge_success,
                    formatArgs = listOf("旧分组", "目标分组")
                ),
                events.lastOrNull()
            )
        } finally {
            collector.cancel()
            eventCollector.cancel()
        }
    }
}
