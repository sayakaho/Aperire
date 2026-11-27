package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.os.Looper
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.library.Category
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
import org.robolectric.Shadows

@RunWith(RobolectricTestRunner::class)
class CategoryManagementStateTest {

    private lateinit var application: Application
    private lateinit var viewModel: CategoryManagementViewModel

    @Before
    fun setUp() {
        application = RuntimeEnvironment.getApplication()
        viewModel = CategoryManagementViewModel(application)
    }

    private fun awaitMainCondition(timeoutMs: Long = 3_000L, predicate: () -> Boolean) {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        while (System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(10)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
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
            awaitMainCondition {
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
            awaitMainCondition {
                viewModel.categories.value.any { it.name == "科幻" }
            }

            viewModel.addCategory("科幻")
            awaitMainCondition { events.isNotEmpty() }
            assertEquals(CategoryUiEvent.ShowMessage(R.string.bookshelf_settings_category_exists), events.firstOrNull())
        } finally {
            categoryCollector.cancel()
            eventCollector.cancel()
        }
    }
}
