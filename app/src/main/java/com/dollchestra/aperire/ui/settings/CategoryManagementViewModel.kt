package com.dollchestra.aperire.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.library.Category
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
}

class CategoryManagementViewModel(application: Application) : AndroidViewModel(application) {

    private val categoryRepository = AppDataRegistry.categoryRepository(application)
    private val settingsStore = AppDataRegistry.bookshelfSettingsStore(application)
    private val reorderMutex = Mutex()

    private val _uiEvent = MutableSharedFlow<CategoryUiEvent>()
    val uiEvent: SharedFlow<CategoryUiEvent> = _uiEvent.asSharedFlow()

    val categories: StateFlow<List<Category>> = categoryRepository.getAllCategories()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    fun addCategory(name: String) {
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
                categoryRepository.getOrCreateCategory(sanitized)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun renameCategory(category: Category, newName: String) {
        val sanitized = Category.sanitizeName(newName)
        if (sanitized.isEmpty() || sanitized == category.name) return
        viewModelScope.launch {
            try {
                categoryRepository.renameCategory(category.name, sanitized)
                settingsStore.syncSelectedCategoryOnRename(category.name, sanitized)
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
                settingsStore.clearSelectedCategoryIfDeleted(category.name)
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
