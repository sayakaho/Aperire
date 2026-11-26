package com.dollchestra.aperire.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class BookshelfSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = AppDataRegistry.bookshelfSettingsStore(application)

    private val _settings = MutableStateFlow(settingsStore.settingsState.value)
    val settings: StateFlow<BookshelfSettings> = _settings.asStateFlow()

    // 记录在途持久化计数，避免快速连点时较早完成的磁盘回写覆盖最新的乐观 UI 状态
    private var pendingWrites = 0

    init {
        viewModelScope.launch {
            settingsStore.settingsState.collect { persisted ->
                if (pendingWrites == 0) {
                    _settings.value = persisted
                }
            }
        }
    }

    private fun updateOptimistic(
        transform: BookshelfSettings.() -> BookshelfSettings,
        persist: suspend () -> Unit,
    ) {
        _settings.update(transform)
        pendingWrites++
        viewModelScope.launch {
            try {
                persist()
            } finally {
                pendingWrites--
            }
        }
    }

    fun setViewMode(mode: BookshelfViewMode) = updateOptimistic(
        transform = { copy(viewMode = mode) },
        persist = { settingsStore.updateViewMode(mode) },
    )

    fun setCoverOnly(coverOnly: Boolean) = updateOptimistic(
        transform = { copy(coverOnly = coverOnly) },
        persist = { settingsStore.updateCoverOnly(coverOnly) },
    )

    fun setDirectReading(enabled: Boolean) = updateOptimistic(
        transform = { copy(directReading = enabled) },
        persist = { settingsStore.updateDirectReading(enabled) },
    )

    fun setResumeReaderOnLaunch(enabled: Boolean) = updateOptimistic(
        transform = { copy(resumeReaderOnLaunch = enabled) },
        persist = { settingsStore.updateResumeReaderOnLaunch(enabled) },
    )

    fun setSkeuomorphicCover(enabled: Boolean) = updateOptimistic(
        transform = { copy(skeuomorphicCover = enabled) },
        persist = { settingsStore.updateSkeuomorphicCover(enabled) },
    )

    fun setShowProgressIndicator(enabled: Boolean) = updateOptimistic(
        transform = { copy(showProgressIndicator = enabled) },
        persist = { settingsStore.updateShowProgressIndicator(enabled) },
    )

    fun setShowCardShadow(enabled: Boolean) = updateOptimistic(
        transform = { copy(showCardShadow = enabled) },
        persist = { settingsStore.updateShowCardShadow(enabled) },
    )

    fun setGridColumns(columns: Int) = updateOptimistic(
        transform = { copy(gridColumns = columns) },
        persist = { settingsStore.updateGridColumns(columns) },
    )

    fun setTwoLineTitle(enabled: Boolean) = updateOptimistic(
        transform = { copy(twoLineTitle = enabled) },
        persist = { settingsStore.updateTwoLineTitle(enabled) },
    )

    fun setShowCategoryCount(showCount: Boolean) = updateOptimistic(
        transform = { copy(showCategoryCount = showCount) },
        persist = { settingsStore.updateShowCategoryCount(showCount) },
    )

    fun setMergeCjkVariants(enabled: Boolean) = updateOptimistic(
        transform = { copy(mergeCjkVariants = enabled) },
        persist = { settingsStore.updateMergeCjkVariants(enabled) },
    )
}
