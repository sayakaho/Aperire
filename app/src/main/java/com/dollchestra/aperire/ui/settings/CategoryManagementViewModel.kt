package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.database.sqlite.SQLiteException
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import com.dollchestra.aperire.domain.library.GroupAliasIndex
import com.dollchestra.aperire.domain.library.resolveEffectiveCategoryBookMap
import com.dollchestra.aperire.domain.library.resolveReadingStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface CategoryUiEvent {
    data class ShowMessage(
        val messageRes: Int,
        val formatArgs: List<Any> = emptyList(),
    ) : CategoryUiEvent
}

class CategoryManagementViewModel(application: Application) : AndroidViewModel(application) {

    private val bookRepository = AppDataRegistry.bookRepository(application)
    private val categoryRepository = AppDataRegistry.categoryRepository(application)
    private val bookshelfSettingsStore = AppDataRegistry.bookshelfSettingsStore(application)
    private val reorderMutex = Mutex()

    private val _uiEvent = MutableSharedFlow<CategoryUiEvent>(extraBufferCapacity = 1)
    val uiEvent: SharedFlow<CategoryUiEvent> = _uiEvent.asSharedFlow()

    val categories: StateFlow<List<Category>> = categoryRepository.getAllCategories()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SETTINGS_FLOW_STOP_TIMEOUT_MS),
            initialValue = emptyList()
        )

    val books: StateFlow<List<Book>> = bookRepository.getAllBooks()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SETTINGS_FLOW_STOP_TIMEOUT_MS),
            initialValue = emptyList()
        )

    val readingProgressMap: StateFlow<Map<Long, ReadingProgress>> = bookRepository.getAllProgress()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SETTINGS_FLOW_STOP_TIMEOUT_MS),
            initialValue = emptyMap()
        )

    val manualCategoryBookMap: StateFlow<Map<Long, Set<Long>>> = categoryRepository.observeCategoryBookIdMap()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SETTINGS_FLOW_STOP_TIMEOUT_MS),
            initialValue = emptyMap()
        )

    val aliasIndex: StateFlow<GroupAliasIndex> = bookshelfSettingsStore.loadedSettingsFlow
        .map { it.groupAliasRules }
        .distinctUntilChanged()
        .map { rules -> GroupAliasIndex.build(rules) }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SETTINGS_FLOW_STOP_TIMEOUT_MS),
            initialValue = GroupAliasIndex.EMPTY
        )

    val categoryBookCounts: StateFlow<Map<Long, Int>> = combine(
        books,
        categories,
        manualCategoryBookMap,
        readingProgressMap,
        aliasIndex,
    ) { allBooks, allCategories, manualMap, progressMap, index ->
        if (allCategories.isEmpty()) {
            emptyMap()
        } else {
            val statusByBookId = allBooks.associate { book ->
                book.id to book.resolveReadingStatus(progressMap[book.id])
            }
            val effectiveMap = resolveEffectiveCategoryBookMap(
                books = allBooks,
                categories = allCategories,
                manualCategoryBookMap = manualMap,
                readingStatusByBookId = statusByBookId,
                aliasIndex = index,
            )
            allCategories.associate { category ->
                category.id to (effectiveMap[category.id]?.size ?: 0)
            }
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SETTINGS_FLOW_STOP_TIMEOUT_MS),
            initialValue = emptyMap()
        )

    fun addCategory(
        name: String,
        autoRule: CategoryAutoRule? = null
    ) {
        val sanitized = Category.sanitizeName(name)
        if (sanitized.isEmpty()) return
        if (categories.value.any { it.name.equals(sanitized, ignoreCase = true) }) {
            _uiEvent.tryEmit(CategoryUiEvent.ShowMessage(R.string.bookshelf_settings_category_exists))
            return
        }
        launchCategoryMutation("addCategory") {
            categoryRepository.createCategory(
                name = sanitized,
                autoRule = autoRule
            )
        }
    }

    fun updateCategory(
        category: Category,
        newName: String,
        autoRule: CategoryAutoRule?
    ) {
        val sanitized = Category.sanitizeName(newName)
        if (sanitized.isEmpty()) return
        launchCategoryMutation("updateCategory") {
            val saved = categoryRepository.updateCategory(
                categoryId = category.id,
                newName = sanitized,
                autoRule = autoRule
            )
            if (saved != null && saved.id != category.id) {
                bookshelfSettingsStore.pruneDeletedCategoryId(category.id)
            }
        }
    }

    fun mergeCategory(source: Category, target: Category) {
        if (source.id <= 0L || target.id <= 0L || source.id == target.id) return
        launchCategoryMutation("mergeCategory") {
            val merged = categoryRepository.mergeCategory(source.id, target.id)
            if (merged != null) {
                bookshelfSettingsStore.migrateMergedCategoryId(
                    sourceCategoryId = source.id,
                    targetCategoryId = target.id,
                )
                _uiEvent.tryEmit(
                    CategoryUiEvent.ShowMessage(
                        messageRes = R.string.bookshelf_category_merge_success,
                        formatArgs = listOf(source.name, merged.name),
                    )
                )
            }
        }
    }

    fun deleteCategory(category: Category) {
        if (category.id <= 0L) return
        launchCategoryMutation("deleteCategory") {
            if (categoryRepository.deleteCategory(category.id) > 0) {
                bookshelfSettingsStore.pruneDeletedCategoryId(category.id)
            }
        }
    }

    fun reorderCategories(categoryId: Long, targetAdjacentId: Long, isAfter: Boolean) {
        if (categoryId == targetAdjacentId) return
        launchCategoryMutation("reorderCategories") {
            reorderMutex.withLock {
                categoryRepository.moveCategory(categoryId, targetAdjacentId, isAfter)
            }
        }
    }

    private fun launchCategoryMutation(action: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: SQLiteException) {
                Log.w(TAG, "Category mutation failed: $action", e)
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Category mutation failed: $action", e)
            }
        }
    }

    private companion object {
        const val TAG = "CategoryManagementVM"
    }
}
