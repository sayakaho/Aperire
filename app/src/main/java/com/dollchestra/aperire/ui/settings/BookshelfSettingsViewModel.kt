package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.library.BookshelfGridTitleDisplay
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import java.io.IOException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class BookshelfSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = AppDataRegistry.bookshelfSettingsStore(application)

    val settings: StateFlow<BookshelfSettings> = settingsStore.settingsState

    fun setViewMode(mode: BookshelfViewMode) =
        updateSetting("viewMode") { settingsStore.updateViewMode(mode) }

    fun setGridTitleDisplay(display: BookshelfGridTitleDisplay) =
        updateSetting("gridTitleDisplay") { settingsStore.updateGridTitleDisplay(display) }

    fun setDirectReading(enabled: Boolean) =
        updateSetting("directReading") { settingsStore.updateDirectReading(enabled) }

    fun setResumeReaderOnLaunch(enabled: Boolean) =
        updateSetting("resumeReaderOnLaunch") { settingsStore.updateResumeReaderOnLaunch(enabled) }

    fun setSkeuomorphicCover(enabled: Boolean) =
        updateSetting("skeuomorphicCover") { settingsStore.updateSkeuomorphicCover(enabled) }

    fun setShowProgressIndicator(enabled: Boolean) =
        updateSetting("showProgressIndicator") { settingsStore.updateShowProgressIndicator(enabled) }

    fun setShowImportOriginBadge(enabled: Boolean) =
        updateSetting("showImportOriginBadge") { settingsStore.updateShowImportOriginBadge(enabled) }

    fun setGridColumns(columns: Int) =
        updateSetting("gridColumns") { settingsStore.updateGridColumns(columns) }

    fun setShowCategoryCount(showCount: Boolean) =
        updateSetting("showCategoryCount") { settingsStore.updateShowCategoryCount(showCount) }

    private fun updateSetting(field: String, block: suspend () -> Unit) {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                block()
            } catch (e: IOException) {
                Log.w(TAG, "Failed to update bookshelf setting: $field", e)
            }
        }
    }

    private companion object {
        const val TAG = "BookshelfSettingsVM"
    }
}
