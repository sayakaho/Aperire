package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.io.IOException

private const val DATA_STORE_NAME = "bookshelf_settings"
private val Context.bookshelfDataStore by preferencesDataStore(name = DATA_STORE_NAME)

/**
 * 书架视图呈现、排序与当前选中分类偏好持久化数据源。
 */
class BookshelfSettingsStore(context: Context) {
    private val context: Context = context.applicationContext
    private val cacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private object Keys {
        val SELECTED_CATEGORY = stringPreferencesKey("selected_category")

        val VIEW_MODE = stringPreferencesKey("view_mode")
        val GROUP_BY = stringPreferencesKey("group_by")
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

    private fun sanitizeCategoryName(name: String): String {
        return name.replace("\n", "").replace("\r", "").trim()
    }

    private suspend fun <T> updateKey(key: Preferences.Key<T>, value: T) {
        context.bookshelfDataStore.edit { preferences ->
            if (preferences[key] == value) return@edit
            preferences[key] = value
        }
    }

    val settingsFlow: Flow<BookshelfSettings> = context.bookshelfDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            val viewMode = preferences[Keys.VIEW_MODE].toEnumOrDefault(BookshelfSettings.DEFAULT.viewMode)
            val groupBy = preferences[Keys.GROUP_BY].toEnumOrDefault(BookshelfSettings.DEFAULT.groupBy)
            val coverOnly = preferences[Keys.COVER_ONLY] ?: BookshelfSettings.DEFAULT.coverOnly
            val directReading = preferences[Keys.DIRECT_READING] ?: BookshelfSettings.DEFAULT.directReading
            val skeuomorphicCover = preferences[Keys.SKEUOMORPHIC_COVER] ?: BookshelfSettings.DEFAULT.skeuomorphicCover
            val showProgressIndicator = preferences[Keys.SHOW_PROGRESS_INDICATOR] ?: BookshelfSettings.DEFAULT.showProgressIndicator
            val showCardShadow = preferences[Keys.SHOW_CARD_SHADOW] ?: BookshelfSettings.DEFAULT.showCardShadow
            val gridColumns = preferences[Keys.GRID_COLUMNS] ?: BookshelfSettings.DEFAULT.gridColumns
            val twoLineTitle = preferences[Keys.TWO_LINE_TITLE] ?: BookshelfSettings.DEFAULT.twoLineTitle
            val sortBy = preferences[Keys.SORT_BY].toEnumOrDefault(BookshelfSettings.DEFAULT.sortBy)
            val sortOrder = preferences[Keys.SORT_ORDER].toEnumOrDefault(BookshelfSettings.DEFAULT.sortOrder)
            val showCount = preferences[Keys.SHOW_CATEGORY_COUNT] ?: BookshelfSettings.DEFAULT.showCategoryCount
            val refreshAutoScan = preferences[Keys.REFRESH_AUTO_SCAN] ?: BookshelfSettings.DEFAULT.refreshAutoScan
            val refreshCloudSync = preferences[Keys.REFRESH_CLOUD_SYNC] ?: BookshelfSettings.DEFAULT.refreshCloudSync

            BookshelfSettings(
                viewMode = viewMode,
                groupBy = groupBy,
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
                refreshAutoScan = refreshAutoScan,
                refreshCloudSync = refreshCloudSync
            )
        }
        .distinctUntilChanged()

    val settingsState: StateFlow<BookshelfSettings> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        settingsFlow.stateIn(
            scope = cacheScope,
            started = SharingStarted.Eagerly,
            initialValue = BookshelfSettings.DEFAULT
        )
    }

    fun warmup() {
        settingsState
    }

    val selectedCategoryFlow: Flow<BookshelfCategory> = context.bookshelfDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            val rawKey = preferences[Keys.SELECTED_CATEGORY] ?: BookshelfCategory.All.key
            BookshelfCategory.fromKey(rawKey)
        }
        .distinctUntilChanged()

    suspend fun updateViewMode(mode: BookshelfViewMode) = updateKey(Keys.VIEW_MODE, mode.name)

    suspend fun updateGroupBy(groupBy: BookshelfGroupBy) = updateKey(Keys.GROUP_BY, groupBy.name)

    suspend fun updateSettings(settings: BookshelfSettings) {
        context.bookshelfDataStore.edit { preferences ->
            if (preferences[Keys.VIEW_MODE] == settings.viewMode.name &&
                preferences[Keys.GROUP_BY] == settings.groupBy.name &&
                preferences[Keys.COVER_ONLY] == settings.coverOnly &&
                preferences[Keys.DIRECT_READING] == settings.directReading &&
                preferences[Keys.SKEUOMORPHIC_COVER] == settings.skeuomorphicCover &&
                preferences[Keys.SHOW_PROGRESS_INDICATOR] == settings.showProgressIndicator &&
                preferences[Keys.SHOW_CARD_SHADOW] == settings.showCardShadow &&
                preferences[Keys.GRID_COLUMNS] == settings.gridColumns &&
                preferences[Keys.TWO_LINE_TITLE] == settings.twoLineTitle &&
                preferences[Keys.SORT_BY] == settings.sortBy.name &&
                preferences[Keys.SORT_ORDER] == settings.sortOrder.name &&
                preferences[Keys.SHOW_CATEGORY_COUNT] == settings.showCategoryCount &&
                preferences[Keys.REFRESH_AUTO_SCAN] == settings.refreshAutoScan &&
                preferences[Keys.REFRESH_CLOUD_SYNC] == settings.refreshCloudSync
            ) {
                return@edit
            }
            preferences[Keys.VIEW_MODE] = settings.viewMode.name
            preferences[Keys.GROUP_BY] = settings.groupBy.name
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
        }
    }

    suspend fun updateCoverOnly(coverOnly: Boolean) = updateKey(Keys.COVER_ONLY, coverOnly)

    suspend fun updateDirectReading(enabled: Boolean) = updateKey(Keys.DIRECT_READING, enabled)

    suspend fun updateSkeuomorphicCover(enabled: Boolean) = updateKey(Keys.SKEUOMORPHIC_COVER, enabled)

    suspend fun updateShowProgressIndicator(enabled: Boolean) = updateKey(Keys.SHOW_PROGRESS_INDICATOR, enabled)

    suspend fun updateShowCardShadow(enabled: Boolean) = updateKey(Keys.SHOW_CARD_SHADOW, enabled)

    suspend fun updateGridColumns(columns: Int) = updateKey(Keys.GRID_COLUMNS, columns.coerceAtLeast(0))

    suspend fun updateTwoLineTitle(enabled: Boolean) = updateKey(Keys.TWO_LINE_TITLE, enabled)

    suspend fun updateSortBy(sortBy: BookshelfSortBy) = updateKey(Keys.SORT_BY, sortBy.name)

    suspend fun updateSortOrder(order: BookshelfSortOrder) = updateKey(Keys.SORT_ORDER, order.name)

    suspend fun updateShowCategoryCount(showCount: Boolean) = updateKey(Keys.SHOW_CATEGORY_COUNT, showCount)

    suspend fun updateRefreshAutoScan(enabled: Boolean) = updateKey(Keys.REFRESH_AUTO_SCAN, enabled)

    suspend fun updateRefreshCloudSync(enabled: Boolean) = updateKey(Keys.REFRESH_CLOUD_SYNC, enabled)

    suspend fun selectCategory(category: BookshelfCategory) = updateKey(Keys.SELECTED_CATEGORY, category.key)

    suspend fun syncSelectedCategoryOnRename(oldName: String, newName: String) {
        val sanitizedOld = sanitizeCategoryName(oldName)
        val sanitizedNew = sanitizeCategoryName(newName)
        if (sanitizedOld.isEmpty() || sanitizedNew.isEmpty() || sanitizedOld == sanitizedNew) return
        val oldKey = BookshelfCategory.Custom(sanitizedOld).key
        val rawOldKey = BookshelfCategory.Custom(oldName).key
        val newKey = BookshelfCategory.Custom(sanitizedNew).key
        context.bookshelfDataStore.edit { preferences ->
            val current = preferences[Keys.SELECTED_CATEGORY]
            if (current == oldKey || current == rawOldKey) {
                preferences[Keys.SELECTED_CATEGORY] = newKey
            }
        }
    }

    suspend fun clearSelectedCategoryIfDeleted(categoryName: String) {
        val sanitized = sanitizeCategoryName(categoryName)
        if (sanitized.isEmpty()) return
        val targetKey = BookshelfCategory.Custom(sanitized).key
        val rawTargetKey = BookshelfCategory.Custom(categoryName).key
        context.bookshelfDataStore.edit { preferences ->
            val current = preferences[Keys.SELECTED_CATEGORY]
            if (current == targetKey || current == rawTargetKey) {
                preferences[Keys.SELECTED_CATEGORY] = BookshelfCategory.All.key
            }
        }
    }
}
