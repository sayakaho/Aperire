package com.dollchestra.aperire.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.datastore.BookshelfSettingsStore
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.domain.model.BookshelfGridColumns
import com.dollchestra.aperire.domain.model.BookshelfSettings
import com.dollchestra.aperire.domain.model.BookshelfSortBy
import com.dollchestra.aperire.domain.model.BookshelfSortOrder
import com.dollchestra.aperire.domain.model.BookshelfViewMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class BookshelfSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = BookRepository(application)
    private val settingsStore = BookshelfSettingsStore(application)

    val settings: StateFlow<BookshelfSettings> = settingsStore.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = BookshelfSettings()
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

    fun setGridColumns(columns: BookshelfGridColumns) {
        viewModelScope.launch {
            settingsStore.updateGridColumns(columns)
        }
    }

    fun setSortBy(sortBy: BookshelfSortBy) {
        viewModelScope.launch {
            settingsStore.updateSortBy(sortBy)
        }
    }

    fun setSortOrder(order: BookshelfSortOrder) {
        viewModelScope.launch {
            settingsStore.updateSortOrder(order)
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
        viewModelScope.launch {
            repository.renameCategory(oldName, newName)
            settingsStore.renameCategory(oldName, newName)
        }
    }

    fun deleteCategory(categoryName: String) {
        viewModelScope.launch {
            repository.deleteCategoryByName(categoryName)
            settingsStore.deleteCategory(categoryName)
        }
    }

    fun moveCategory(fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            settingsStore.moveCategory(fromIndex, toIndex)
        }
    }

    fun addCategory(categoryName: String) {
        val trimmed = categoryName.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            repository.getOrCreateCategory(trimmed)
            settingsStore.addCategory(trimmed)
        }
    }
}
