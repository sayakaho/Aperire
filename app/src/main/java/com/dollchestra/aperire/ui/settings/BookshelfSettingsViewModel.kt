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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class BookshelfSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = AppDataRegistry.bookshelfSettingsStore(application)
    private val categoryRepository = AppDataRegistry.categoryRepository(application)

    private val _settings = MutableStateFlow(settingsStore.settingsState.value)
    val settings: StateFlow<BookshelfSettings> = _settings.asStateFlow()
    private var pendingWrites = 0

    val customCategoryCount: StateFlow<Int> = categoryRepository.getAllCategories()
        .map { it.size }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SETTINGS_FLOW_STOP_TIMEOUT_MS),
            initialValue = 0,
        )

    init {
        viewModelScope.launch {
            settingsStore.settingsState.collect { persisted ->
                if (pendingWrites == 0) {
                    _settings.value = persisted
                }
            }
        }
    }

    fun setViewMode(mode: BookshelfViewMode) =
        updateSetting("viewMode", { it.copy(viewMode = mode) }) {
            settingsStore.updateViewMode(mode)
        }

    fun setGridTitleDisplay(display: BookshelfGridTitleDisplay) =
        updateSetting("gridTitleDisplay", { it.copy(gridTitleDisplay = display) }) {
            settingsStore.updateGridTitleDisplay(display)
        }

    fun setDirectReading(enabled: Boolean) =
        updateSetting("directReading", { it.copy(directReading = enabled) }) {
            settingsStore.updateDirectReading(enabled)
        }

    fun setResumeReaderOnLaunch(enabled: Boolean) =
        updateSetting("resumeReaderOnLaunch", { it.copy(resumeReaderOnLaunch = enabled) }) {
            settingsStore.updateResumeReaderOnLaunch(enabled)
        }

    fun setSkeuomorphicCover(enabled: Boolean) =
        updateSetting("skeuomorphicCover", { it.copy(skeuomorphicCover = enabled) }) {
            settingsStore.updateSkeuomorphicCover(enabled)
        }

    fun setShowProgressIndicator(enabled: Boolean) =
        updateSetting("showProgressIndicator", { it.copy(showProgressIndicator = enabled) }) {
            settingsStore.updateShowProgressIndicator(enabled)
        }

    fun setShowImportOriginBadge(enabled: Boolean) =
        updateSetting("showImportOriginBadge", { it.copy(showImportOriginBadge = enabled) }) {
            settingsStore.updateShowImportOriginBadge(enabled)
        }

    fun setGridColumns(columns: Int) =
        updateSetting("gridColumns", { it.copy(gridColumns = columns.coerceAtLeast(0)) }) {
            settingsStore.updateGridColumns(columns)
        }

    fun setShowCategoryCount(showCount: Boolean) =
        updateSetting("showCategoryCount", { it.copy(showCategoryCount = showCount) }) {
            settingsStore.updateShowCategoryCount(showCount)
        }

    fun setRememberCategoryView(enabled: Boolean) =
        updateSetting("rememberCategoryView", { it.copy(rememberCategoryView = enabled) }) {
            settingsStore.updateRememberCategoryView(enabled)
        }

    fun resetToDefaults() =
        updateSetting("resetPreferencesToDefaults", { it.withDefaultPreferences() }) {
            settingsStore.resetPreferencesToDefaults()
        }

    private fun updateSetting(
        field: String,
        optimistic: (BookshelfSettings) -> BookshelfSettings,
        persist: suspend () -> Unit,
    ) {
        pendingWrites++
        _settings.update(optimistic)
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                persist()
            } catch (e: IOException) {
                Log.w(TAG, "Failed to update bookshelf setting: $field", e)
            } finally {
                pendingWrites--
                if (pendingWrites == 0) {
                    _settings.value = settingsStore.settingsState.value
                }
            }
        }
    }

    private companion object {
        const val TAG = "BookshelfSettingsVM"
    }
}
