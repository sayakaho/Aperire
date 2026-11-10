package com.dollchestra.aperire.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 书架视图与行为设置页面的 ViewModel。
 */
class BookshelfSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val categoryRepository = AppDataRegistry.categoryRepository(application)
    private val settingsStore = AppDataRegistry.bookshelfSettingsStore(application)

    val settings: StateFlow<BookshelfSettings> = settingsStore.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = BookshelfSettings()
    )

    val categories: StateFlow<List<String>> = categoryRepository.getAllCategories()
        .map { list -> list.map { it.name } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    fun setViewMode(mode: BookshelfViewMode) {
        viewModelScope.launch {
            settingsStore.updateViewMode(mode)
        }
    }

    fun setCoverOnly(coverOnly: Boolean) {
        viewModelScope.launch {
            settingsStore.updateCoverOnly(coverOnly)
        }
    }

    fun setDirectReading(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateDirectReading(enabled)
        }
    }

    fun setSkeuomorphicCover(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateSkeuomorphicCover(enabled)
        }
    }

    fun setShowProgressIndicator(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateShowProgressIndicator(enabled)
        }
    }

    fun setShowCardShadow(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateShowCardShadow(enabled)
        }
    }

    fun setGridColumns(columns: Int) {
        viewModelScope.launch {
            settingsStore.updateGridColumns(columns)
        }
    }

    fun setTwoLineTitle(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateTwoLineTitle(enabled)
        }
    }

    fun setShowCategoryCount(showCount: Boolean) {
        viewModelScope.launch {
            settingsStore.updateShowCategoryCount(showCount)
        }
    }

    fun setRefreshAutoScan(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateRefreshAutoScan(enabled)
        }
    }

    fun setRefreshCloudSync(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateRefreshCloudSync(enabled)
        }
    }

    fun renameCategory(oldName: String, newName: String) {
        val sanitizedOld = oldName.replace("\n", "").replace("\r", "").trim()
        val sanitizedNew = newName.replace("\n", "").replace("\r", "").trim()
        if (sanitizedOld.isEmpty() || sanitizedNew.isEmpty() || sanitizedOld == sanitizedNew) return
        viewModelScope.launch {
            categoryRepository.renameCategory(sanitizedOld, sanitizedNew)
            settingsStore.syncSelectedCategoryOnRename(sanitizedOld, sanitizedNew)
        }
    }

    fun deleteCategory(categoryName: String) {
        val sanitized = categoryName.replace("\n", "").replace("\r", "").trim()
        if (sanitized.isEmpty()) return
        viewModelScope.launch {
            categoryRepository.deleteCategoryByName(sanitized)
            settingsStore.clearSelectedCategoryIfDeleted(sanitized)
        }
    }

    fun moveCategory(fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            categoryRepository.moveCategory(fromIndex, toIndex)
        }
    }

    fun addCategory(categoryName: String) {
        val sanitized = categoryName.replace("\n", "").replace("\r", "").trim()
        if (sanitized.isEmpty()) return
        viewModelScope.launch {
            categoryRepository.getOrCreateCategory(sanitized)
        }
    }
}
