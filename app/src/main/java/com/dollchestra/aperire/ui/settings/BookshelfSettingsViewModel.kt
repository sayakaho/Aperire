package com.dollchestra.aperire.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class BookshelfSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = AppDataRegistry.bookshelfSettingsStore(application)

    val settings: StateFlow<BookshelfSettings> = settingsStore.settingsState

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
}
