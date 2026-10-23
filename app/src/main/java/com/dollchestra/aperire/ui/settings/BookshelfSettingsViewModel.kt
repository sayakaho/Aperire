package com.dollchestra.aperire.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.preferences.BookshelfSettingsStore
import com.dollchestra.aperire.data.repository.RepositoryProvider
import com.dollchestra.aperire.domain.model.settings.BookshelfSettings
import com.dollchestra.aperire.domain.model.settings.BookshelfViewMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 书架视图与行为设置页面的 ViewModel。
 */
class BookshelfSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val categoryRepository = RepositoryProvider.categoryRepository(application)
    private val settingsStore = RepositoryProvider.bookshelfSettingsStore(application)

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
        viewModelScope.launch {
            categoryRepository.renameCategory(oldName, newName)
            settingsStore.renameCategory(oldName, newName)
        }
    }

    fun deleteCategory(categoryName: String) {
        viewModelScope.launch {
            categoryRepository.deleteCategoryByName(categoryName)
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
            categoryRepository.getOrCreateCategory(trimmed)
            settingsStore.addCategory(trimmed)
        }
    }
}
