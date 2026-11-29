package com.dollchestra.aperire.ui.settings

import android.app.Application
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.testutil.pumpUntil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
    fun viewModel_initialCategoriesLoaded() = runBlocking {
        val initial = viewModel.categories.first()
        assertNotNull(initial)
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
}
