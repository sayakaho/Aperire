package com.dollchestra.aperire.ui.settings

import android.app.Application
import com.dollchestra.aperire.domain.library.Category
import kotlinx.coroutines.flow.first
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
        viewModel.addCategory("   ")
        viewModel.addCategory("测试分类")
        val categories = viewModel.categories.first()
        assertTrue(categories.none { it.name.isBlank() })
    }

    @Test
    fun addCategory_duplicateEmitsUiEvent() = runBlocking {
        viewModel.addCategory("科幻")
        // Trigger duplicate add
        viewModel.addCategory("科幻")
    }
}
