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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

private const val DATA_STORE_NAME = "bookshelf_settings"
private val Context.bookshelfDataStore by preferencesDataStore(name = DATA_STORE_NAME)

/**
 * 书架视图呈现、排序与自定义分类偏好持久化数据源，管理浏览模式、分类列表与排序字段。
 */
class BookshelfSettingsStore(context: Context) {
    private val context: Context = context.applicationContext

    private object Keys {
        val CATEGORIES_ORDER = stringPreferencesKey("categories_order")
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

    private fun parseCategories(raw: String?): List<String> {
        if (raw.isNullOrEmpty()) return emptyList()
        return raw.split("\n").filter { it.isNotBlank() }
    }

    private fun sanitizeCategoryName(name: String): String {
        return name.replace("\n", "").replace("\r", "").trim()
    }

    private fun cleanAndSerializeCategories(categories: List<String>): String {
        return categories.map { sanitizeCategoryName(it) }.filter { it.isNotEmpty() }.distinct().joinToString("\n")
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
            val customCategories = preferences[Keys.CATEGORIES_ORDER]?.let { orderStr ->
                parseCategories(orderStr)
            } ?: BookshelfSettings.DEFAULT.customCategories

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
                customCategories = customCategories,
                refreshAutoScan = refreshAutoScan,
                refreshCloudSync = refreshCloudSync
            )
        }
        .distinctUntilChanged()

    val customCategoriesFlow: Flow<List<BookshelfCategory.Custom>> = context.bookshelfDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            parseCategories(preferences[Keys.CATEGORIES_ORDER]).map { BookshelfCategory.Custom(it) }
        }
        .distinctUntilChanged()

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

    suspend fun updateSettings(settings: BookshelfSettings, overwriteCustomCategories: Boolean = false) {
        val targetCategoriesOrder = if (overwriteCustomCategories) cleanAndSerializeCategories(settings.customCategories) else null
        context.bookshelfDataStore.edit { preferences ->
            val sameCategories = !overwriteCustomCategories || preferences[Keys.CATEGORIES_ORDER] == targetCategoriesOrder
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
                preferences[Keys.REFRESH_CLOUD_SYNC] == settings.refreshCloudSync &&
                sameCategories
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
            if (overwriteCustomCategories && targetCategoriesOrder != null) {
                preferences[Keys.CATEGORIES_ORDER] = targetCategoriesOrder
            }
        }
    }

    suspend fun setCustomCategories(categories: List<String>) = updateKey(Keys.CATEGORIES_ORDER, cleanAndSerializeCategories(categories))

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

    /**
     * 新增自定义分类并自动将其置为当前选中分类，空白时静默忽略。
     */
    suspend fun addCategory(categoryName: String) {
        val sanitized = sanitizeCategoryName(categoryName)
        if (sanitized.isEmpty()) return
        val targetKey = BookshelfCategory.Custom(sanitized).key
        context.bookshelfDataStore.edit { preferences ->
            val currentList = parseCategories(preferences[Keys.CATEGORIES_ORDER])
            val contains = currentList.contains(sanitized)
            if (contains && preferences[Keys.SELECTED_CATEGORY] == targetKey) return@edit
            if (!contains) {
                preferences[Keys.CATEGORIES_ORDER] = (currentList + sanitized).joinToString("\n")
            }
            preferences[Keys.SELECTED_CATEGORY] = targetKey
        }
    }

    /**
     * 重命名指定的自定义分类，若当前正选中该分类则同步更新选中状态。
     */
    suspend fun renameCategory(oldName: String, newName: String) {
        val sanitizedNew = sanitizeCategoryName(newName)
        if (sanitizedNew.isEmpty() || oldName == sanitizedNew) return
        context.bookshelfDataStore.edit { preferences ->
            val currentList = parseCategories(preferences[Keys.CATEGORIES_ORDER])
            val oldKey = BookshelfCategory.Custom(oldName).key
            val isSelected = preferences[Keys.SELECTED_CATEGORY] == oldKey
            val hasOld = currentList.contains(oldName)
            if (!hasOld && !isSelected) return@edit

            if (hasOld) {
                val updatedList = currentList.map { if (it == oldName) sanitizedNew else it }
                preferences[Keys.CATEGORIES_ORDER] = cleanAndSerializeCategories(updatedList)
            }
            if (isSelected) {
                preferences[Keys.SELECTED_CATEGORY] = BookshelfCategory.Custom(sanitizedNew).key
            }
        }
    }

    /**
     * 删除指定的自定义分类，若当前正选中该分类则自动回退至全部分类。
     */
    suspend fun deleteCategory(categoryName: String) {
        context.bookshelfDataStore.edit { preferences ->
            val currentList = parseCategories(preferences[Keys.CATEGORIES_ORDER])
            val customKey = BookshelfCategory.Custom(categoryName).key
            val isSelected = preferences[Keys.SELECTED_CATEGORY] == customKey
            val hasCategory = currentList.contains(categoryName)
            if (!hasCategory && !isSelected) return@edit

            if (hasCategory) {
                val updatedList = currentList.filter { it != categoryName }
                preferences[Keys.CATEGORIES_ORDER] = cleanAndSerializeCategories(updatedList)
            }
            if (isSelected) {
                preferences[Keys.SELECTED_CATEGORY] = BookshelfCategory.All.key
            }
        }
    }

    suspend fun moveCategory(fromIndex: Int, toIndex: Int) {
        if (fromIndex == toIndex || fromIndex < 0 || toIndex < 0) return
        context.bookshelfDataStore.edit { preferences ->
            val currentList = parseCategories(preferences[Keys.CATEGORIES_ORDER])
            if (fromIndex !in currentList.indices || toIndex !in currentList.indices) return@edit
            val mutable = currentList.toMutableList()
            val item = mutable.removeAt(fromIndex)
            mutable.add(toIndex, item)
            preferences[Keys.CATEGORIES_ORDER] = cleanAndSerializeCategories(mutable)
        }
    }
}
