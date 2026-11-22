package com.dollchestra.aperire.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface CategoryUiEvent {
    data class ShowMessage(val messageRes: Int) : CategoryUiEvent
    data class ShowAppliedBooksMessage(val count: Int) : CategoryUiEvent
}

class CategoryManagementViewModel(application: Application) : AndroidViewModel(application) {

    private val bookRepository = AppDataRegistry.bookRepository(application)
    private val categoryRepository = AppDataRegistry.categoryRepository(application)
    private val reorderMutex = Mutex()

    private val _uiEvent = MutableSharedFlow<CategoryUiEvent>()
    val uiEvent: SharedFlow<CategoryUiEvent> = _uiEvent.asSharedFlow()

    val categories: StateFlow<List<Category>> = categoryRepository.getAllCategories()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val books: StateFlow<List<Book>> = bookRepository.getAllBooks()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    fun addCategory(
        name: String,
        autoRule: CategoryAutoRule? = null,
        applyToExistingBooks: Boolean = false
    ) {
        val sanitized = Category.sanitizeName(name)
        if (sanitized.isEmpty()) return
        if (categories.value.any { it.name.equals(sanitized, ignoreCase = true) }) {
            viewModelScope.launch {
                _uiEvent.emit(CategoryUiEvent.ShowMessage(R.string.bookshelf_settings_category_exists))
            }
            return
        }
        viewModelScope.launch {
            try {
                val result = categoryRepository.createCategory(
                    name = sanitized,
                    autoRule = autoRule,
                    applyToExistingBooks = applyToExistingBooks
                )
                if (result.appliedBookCount > 0) {
                    _uiEvent.emit(CategoryUiEvent.ShowAppliedBooksMessage(result.appliedBookCount))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun updateCategory(
        category: Category,
        newName: String,
        autoRule: CategoryAutoRule?,
        applyToExistingBooks: Boolean = false
    ) {
        val sanitized = Category.sanitizeName(newName)
        if (sanitized.isEmpty()) return
        viewModelScope.launch {
            try {
                val result = categoryRepository.updateCategory(
                    categoryId = category.id,
                    newName = sanitized,
                    autoRule = autoRule,
                    applyToExistingBooks = applyToExistingBooks
                )
                if (result != null && result.appliedBookCount > 0) {
                    _uiEvent.emit(CategoryUiEvent.ShowAppliedBooksMessage(result.appliedBookCount))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun deleteCategory(category: Category) {
        if (category.name.isEmpty()) return
        viewModelScope.launch {
            try {
                categoryRepository.deleteCategoryByName(category.name)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun reorderCategories(categoryId: Long, targetAdjacentId: Long, isAfter: Boolean) {
        if (categoryId == targetAdjacentId) return
        viewModelScope.launch {
            reorderMutex.withLock {
                try {
                    categoryRepository.moveCategory(categoryId, targetAdjacentId, isAfter)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }
        }
    }
}
