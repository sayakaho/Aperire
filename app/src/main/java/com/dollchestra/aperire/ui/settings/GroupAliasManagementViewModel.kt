package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.GroupAliasIndex
import com.dollchestra.aperire.domain.library.GroupAliasRule
import com.dollchestra.aperire.domain.library.GroupAliasScope
import com.dollchestra.aperire.domain.library.normalizeBookshelfGroupKey
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class GroupAliasManagementViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = AppDataRegistry.bookshelfSettingsStore(application)
    private val bookRepository = AppDataRegistry.bookRepository(application)

    val rules: StateFlow<List<GroupAliasRule>> = settingsStore.settingsState
        .map { it.groupAliasRules }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SETTINGS_FLOW_STOP_TIMEOUT_MS),
            initialValue = settingsStore.settingsState.value.groupAliasRules,
        )

    val books: StateFlow<List<Book>> = bookRepository.getAllBooks()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SETTINGS_FLOW_STOP_TIMEOUT_MS),
            initialValue = emptyList()
        )

    val ruleMatchCounts: StateFlow<Map<String, Int>> = combine(
        rules,
        bookRepository.getAllBooks(),
        ::computeRuleMatchCounts
    )
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SETTINGS_FLOW_STOP_TIMEOUT_MS),
            initialValue = emptyMap()
        )

    fun saveRule(rule: GroupAliasRule) {
        viewModelScope.launch {
            try {
                settingsStore.upsertGroupAliasRule(rule)
            } catch (e: IOException) {
                Log.w(TAG, "Failed to save group alias rule", e)
            }
        }
    }

    fun deleteRule(ruleId: String) {
        viewModelScope.launch {
            try {
                settingsStore.deleteGroupAliasRule(ruleId)
            } catch (e: IOException) {
                Log.w(TAG, "Failed to delete group alias rule", e)
            }
        }
    }

    private companion object {
        const val TAG = "GroupAliasVM"

        fun computeRuleMatchCounts(
            rules: List<GroupAliasRule>,
            books: List<Book>,
        ): Map<String, Int> {
            if (rules.isEmpty() || books.isEmpty()) return emptyMap()
            val index = GroupAliasIndex.build(rules)
            val counts = HashMap<String, Int>(rules.size)
            for (book in books) {
                incrementMatchedRule(
                    rawValue = book.author,
                    scope = GroupAliasScope.Author,
                    index = index,
                    counts = counts,
                )
                incrementMatchedRule(
                    rawValue = book.series,
                    scope = GroupAliasScope.Series,
                    index = index,
                    counts = counts,
                )
            }
            return counts
        }

        fun incrementMatchedRule(
            rawValue: String?,
            scope: GroupAliasScope,
            index: GroupAliasIndex,
            counts: MutableMap<String, Int>,
        ) {
            val trimmed = rawValue?.trim().orEmpty()
            if (trimmed.isEmpty()) return
            val key = normalizeBookshelfGroupKey(
                raw = trimmed,
                mergeCjkVariants = true,
                stripCreatorRoles = scope.stripCreatorRoles,
            )
            index.resolveRule(scope, key)?.let { rule ->
                counts[rule.id] = (counts[rule.id] ?: 0) + 1
            }
        }
    }
}
