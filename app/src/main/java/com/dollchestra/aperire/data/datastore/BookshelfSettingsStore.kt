package com.dollchestra.aperire.data.datastore

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.model.BookshelfCategory
import com.dollchestra.aperire.domain.model.BookshelfSettings
import com.dollchestra.aperire.domain.model.BookshelfSortBy
import com.dollchestra.aperire.domain.model.BookshelfSortOrder
import com.dollchestra.aperire.domain.model.BookshelfViewMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.bookshelfDataStore by preferencesDataStore(name = "bookshelf_settings")

class BookshelfSettingsStore(private val context: Context) {

    private object Keys {
        val CUSTOM_CATEGORIES = stringSetPreferencesKey("custom_categories")
        val CATEGORIES_ORDER = stringPreferencesKey("categories_order")
        val SELECTED_CATEGORY = stringPreferencesKey("selected_category")

        val VIEW_MODE = stringPreferencesKey("view_mode")
        val COVER_ONLY = booleanPreferencesKey("cover_only")
        val DIRECT_READING = booleanPreferencesKey("direct_reading")
        val SKEUOMORPHIC_COVER = booleanPreferencesKey("skeuomorphic_cover")
        val SHOW_PROGRESS_INDICATOR = booleanPreferencesKey("show_progress_indicator")
        val SHOW_CARD_SHADOW = booleanPreferencesKey("show_card_shadow")
        val GRID_COLUMNS = intPreferencesKey("grid_columns")
        val TWO_LINE_TITLE = booleanPreferencesKey("two_line_title")
        val SORT_BY = stringPreferencesKey("sort_by")
        val SORT_ORDER = stringPreferencesKey("sort_order")
        val SHOW_CATEGORY_COUNT = booleanPreferencesKey("show_category_count")
        val REFRESH_AUTO_SCAN = booleanPreferencesKey("refresh_auto_scan")
        val REFRESH_CLOUD_SYNC = booleanPreferencesKey("refresh_cloud_sync")
    }

    val settingsFlow: Flow<BookshelfSettings> = context.bookshelfDataStore.data.map { preferences ->
        val default = BookshelfSettings.DEFAULT
        val viewModeStr = preferences[Keys.VIEW_MODE]
        val viewMode = viewModeStr?.let { runCatching { BookshelfViewMode.valueOf(it) }.getOrNull() }
            ?: default.viewMode

        val coverOnly = preferences[Keys.COVER_ONLY] ?: default.coverOnly
        val directReading = preferences[Keys.DIRECT_READING] ?: default.directReading
        val skeuomorphicCover = preferences[Keys.SKEUOMORPHIC_COVER] ?: default.skeuomorphicCover
        val showProgressIndicator = preferences[Keys.SHOW_PROGRESS_INDICATOR] ?: default.showProgressIndicator
        val showCardShadow = preferences[Keys.SHOW_CARD_SHADOW] ?: default.showCardShadow

        val gridColumns = preferences[Keys.GRID_COLUMNS] ?: default.gridColumns
        val twoLineTitle = preferences[Keys.TWO_LINE_TITLE] ?: default.twoLineTitle

        val sortByStr = preferences[Keys.SORT_BY]
        val sortBy = sortByStr?.let { runCatching { BookshelfSortBy.valueOf(it) }.getOrNull() }
            ?: default.sortBy

        val sortOrderStr = preferences[Keys.SORT_ORDER]
        val sortOrder = sortOrderStr?.let { runCatching { BookshelfSortOrder.valueOf(it) }.getOrNull() }
            ?: default.sortOrder

        val showCount = preferences[Keys.SHOW_CATEGORY_COUNT] ?: default.showCategoryCount
        val refreshAutoScan = preferences[Keys.REFRESH_AUTO_SCAN] ?: default.refreshAutoScan
        val refreshCloudSync = preferences[Keys.REFRESH_CLOUD_SYNC] ?: default.refreshCloudSync

        val categoriesOrderStr = preferences[Keys.CATEGORIES_ORDER]
        val customCategories = if (categoriesOrderStr != null) {
            if (categoriesOrderStr.isEmpty()) emptyList() else categoriesOrderStr.split("\n").filter { it.isNotBlank() }
        } else {
            preferences[Keys.CUSTOM_CATEGORIES]?.toList()?.sorted() ?: default.customCategories
        }

        BookshelfSettings(
            viewMode = viewMode,
            coverOnly = coverOnly,
            directReading = directReading,
            skeuomorphicCover = skeuomorphicCover,
            showProgressIndicator = showProgressIndicator,
            showCardShadow = showCardShadow,
            gridColumns = gridColumns,
            twoLineTitle = twoLineTitle,
            sortBy = sortBy,
            sortOrder = sortOrder,
            showCategoryCount = showCount,
            customCategories = customCategories,
            refreshAutoScan = refreshAutoScan,
            refreshCloudSync = refreshCloudSync
        )
    }

    val customCategoriesFlow: Flow<List<BookshelfCategory.Custom>> = settingsFlow.map { settings ->
        settings.customCategories.map { BookshelfCategory.Custom(it) }
    }

    val selectedCategoryFlow: Flow<BookshelfCategory> = context.bookshelfDataStore.data.map { preferences ->
        val rawKey = preferences[Keys.SELECTED_CATEGORY] ?: BookshelfCategory.All.key
        BookshelfCategory.fromKey(rawKey)
    }

    suspend fun updateViewMode(mode: BookshelfViewMode) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.VIEW_MODE] = mode.name
        }
    }

    suspend fun updateSettings(settings: BookshelfSettings, overwriteCustomCategories: Boolean = false) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.VIEW_MODE] = settings.viewMode.name
            preferences[Keys.COVER_ONLY] = settings.coverOnly
            preferences[Keys.DIRECT_READING] = settings.directReading
            preferences[Keys.SKEUOMORPHIC_COVER] = settings.skeuomorphicCover
            preferences[Keys.SHOW_PROGRESS_INDICATOR] = settings.showProgressIndicator
            preferences[Keys.SHOW_CARD_SHADOW] = settings.showCardShadow
            preferences[Keys.GRID_COLUMNS] = settings.gridColumns
            preferences[Keys.TWO_LINE_TITLE] = settings.twoLineTitle
            preferences[Keys.SORT_BY] = settings.sortBy.name
            preferences[Keys.SORT_ORDER] = settings.sortOrder.name
            preferences[Keys.SHOW_CATEGORY_COUNT] = settings.showCategoryCount
            preferences[Keys.REFRESH_AUTO_SCAN] = settings.refreshAutoScan
            preferences[Keys.REFRESH_CLOUD_SYNC] = settings.refreshCloudSync
            if (overwriteCustomCategories) {
                val cleanCats = settings.customCategories.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                preferences[Keys.CATEGORIES_ORDER] = cleanCats.joinToString("\n")
                preferences[Keys.CUSTOM_CATEGORIES] = cleanCats.toSet()
            }
        }
    }

    suspend fun setCustomCategories(categories: List<String>) {
        val cleanCats = categories.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.CATEGORIES_ORDER] = cleanCats.joinToString("\n")
            preferences[Keys.CUSTOM_CATEGORIES] = cleanCats.toSet()
        }
    }

    suspend fun updateCoverOnly(coverOnly: Boolean) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.COVER_ONLY] = coverOnly
        }
    }

    suspend fun updateDirectReading(enabled: Boolean) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.DIRECT_READING] = enabled
        }
    }

    suspend fun updateSkeuomorphicCover(enabled: Boolean) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.SKEUOMORPHIC_COVER] = enabled
        }
    }

    suspend fun updateShowProgressIndicator(enabled: Boolean) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.SHOW_PROGRESS_INDICATOR] = enabled
        }
    }

    suspend fun updateShowCardShadow(enabled: Boolean) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.SHOW_CARD_SHADOW] = enabled
        }
    }

    suspend fun updateGridColumns(columns: Int) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.GRID_COLUMNS] = columns
        }
    }

    suspend fun updateTwoLineTitle(enabled: Boolean) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.TWO_LINE_TITLE] = enabled
        }
    }

    suspend fun updateSortBy(sortBy: BookshelfSortBy) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.SORT_BY] = sortBy.name
        }
    }

    suspend fun updateSortOrder(order: BookshelfSortOrder) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.SORT_ORDER] = order.name
        }
    }

    suspend fun updateShowCategoryCount(showCount: Boolean) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.SHOW_CATEGORY_COUNT] = showCount
        }
    }

    suspend fun updateRefreshAutoScan(enabled: Boolean) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.REFRESH_AUTO_SCAN] = enabled
        }
    }

    suspend fun updateRefreshCloudSync(enabled: Boolean) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.REFRESH_CLOUD_SYNC] = enabled
        }
    }

    suspend fun selectCategory(category: BookshelfCategory) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.SELECTED_CATEGORY] = category.key
        }
    }

    suspend fun addCategory(categoryName: String) {
        val trimmed = categoryName.trim()
        if (trimmed.isEmpty()) return
        context.bookshelfDataStore.edit { preferences ->
            val orderStr = preferences[Keys.CATEGORIES_ORDER]
            val currentList = if (orderStr != null) {
                if (orderStr.isEmpty()) emptyList() else orderStr.split("\n").filter { it.isNotBlank() }
            } else {
                preferences[Keys.CUSTOM_CATEGORIES]?.toList()?.sorted() ?: emptyList()
            }

            if (!currentList.contains(trimmed)) {
                val newList = currentList + trimmed
                preferences[Keys.CATEGORIES_ORDER] = newList.joinToString("\n")
                preferences[Keys.CUSTOM_CATEGORIES] = newList.toSet()
            }
            preferences[Keys.SELECTED_CATEGORY] = BookshelfCategory.Custom(trimmed).key
        }
    }

    suspend fun renameCategory(oldName: String, newName: String) {
        val trimmedNew = newName.trim()
        if (trimmedNew.isEmpty() || oldName == trimmedNew) return
        context.bookshelfDataStore.edit { preferences ->
            val orderStr = preferences[Keys.CATEGORIES_ORDER]
            val currentList = if (orderStr != null) {
                if (orderStr.isEmpty()) emptyList() else orderStr.split("\n").filter { it.isNotBlank() }
            } else {
                preferences[Keys.CUSTOM_CATEGORIES]?.toList()?.sorted() ?: emptyList()
            }

            val updatedList = currentList.map { if (it == oldName) trimmedNew else it }.distinct()
            preferences[Keys.CATEGORIES_ORDER] = updatedList.joinToString("\n")
            preferences[Keys.CUSTOM_CATEGORIES] = updatedList.toSet()

            val oldKey = BookshelfCategory.Custom(oldName).key
            if (preferences[Keys.SELECTED_CATEGORY] == oldKey || preferences[Keys.SELECTED_CATEGORY] == oldName) {
                preferences[Keys.SELECTED_CATEGORY] = BookshelfCategory.Custom(trimmedNew).key
            }
        }
    }

    suspend fun deleteCategory(categoryName: String) {
        context.bookshelfDataStore.edit { preferences ->
            val orderStr = preferences[Keys.CATEGORIES_ORDER]
            val currentList = if (orderStr != null) {
                if (orderStr.isEmpty()) emptyList() else orderStr.split("\n").filter { it.isNotBlank() }
            } else {
                preferences[Keys.CUSTOM_CATEGORIES]?.toList()?.sorted() ?: emptyList()
            }

            val updatedList = currentList.filter { it != categoryName }
            preferences[Keys.CATEGORIES_ORDER] = updatedList.joinToString("\n")
            preferences[Keys.CUSTOM_CATEGORIES] = updatedList.toSet()

            val customKey = BookshelfCategory.Custom(categoryName).key
            if (preferences[Keys.SELECTED_CATEGORY] == customKey || preferences[Keys.SELECTED_CATEGORY] == categoryName) {
                preferences[Keys.SELECTED_CATEGORY] = BookshelfCategory.All.key
            }
        }
    }

    suspend fun moveCategory(fromIndex: Int, toIndex: Int) {
        context.bookshelfDataStore.edit { preferences ->
            val orderStr = preferences[Keys.CATEGORIES_ORDER]
            val currentList = if (orderStr != null) {
                if (orderStr.isEmpty()) emptyList() else orderStr.split("\n").filter { it.isNotBlank() }
            } else {
                preferences[Keys.CUSTOM_CATEGORIES]?.toList()?.sorted() ?: emptyList()
            }

            if (fromIndex in currentList.indices && toIndex in currentList.indices && fromIndex != toIndex) {
                val mutable = currentList.toMutableList()
                val item = mutable.removeAt(fromIndex)
                mutable.add(toIndex, item)
                preferences[Keys.CATEGORIES_ORDER] = mutable.joinToString("\n")
                preferences[Keys.CUSTOM_CATEGORIES] = mutable.toSet()
            }
        }
    }
}
