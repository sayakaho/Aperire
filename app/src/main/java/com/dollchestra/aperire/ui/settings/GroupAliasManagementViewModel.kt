package com.dollchestra.aperire.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.GroupAliasRule
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class GroupAliasManagementViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = AppDataRegistry.bookshelfSettingsStore(application)
    private val bookRepository = AppDataRegistry.bookRepository(application)

    val settings: StateFlow<BookshelfSettings> = settingsStore.settingsState

    val books: StateFlow<List<Book>> = bookRepository.getAllBooks()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    fun saveRule(rule: GroupAliasRule) {
        viewModelScope.launch {
            settingsStore.upsertGroupAliasRule(rule)
        }
    }

    fun deleteRule(ruleId: String) {
        viewModelScope.launch {
            settingsStore.deleteGroupAliasRule(ruleId)
        }
    }
}
