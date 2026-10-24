package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.bookshelfDataStore by preferencesDataStore(name = "bookshelf_settings")

/**
 * 书架视图呈现、排序与自定义分类偏好持久化数据源。
 *
 * 职责与业务边界：
 * - 负责书架浏览模式（列表、网格）、封面渲染特效（纯封面、拟物书脊、卡片阴影）、排序字段与方向的持久化；
 * - 负责自定义分类顺序列表、当前激活选中的书架分类以及刷新触发项配置的持久化；
 * - 不负责图书实体与书架分类的多对多关系持久化（由 BookDao 与 CategoryDao 负责）。
 *
 * 生命周期与托管约束：
 * - 依托 Application [Context] 构建，由仓储层或 ViewModel 依赖注入持有。
 *
 * 并发与线程安全模型：
 * - 依托 DataStore 事务保障读写线程安全，分类重命名与位置重排基于原子快照内存操作后批量写盘。
 */
class BookshelfSettingsStore(context: Context) {
    private val context: Context = context.applicationContext

    private object Keys {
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

    /** 响应式监听书架整体展示与交互设置项 */
    val settingsFlow: Flow<BookshelfSettings> = context.bookshelfDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            val default = BookshelfSettings()
            val viewMode = preferences[Keys.VIEW_MODE].toEnumOrDefault(default.viewMode)
            val coverOnly = preferences[Keys.COVER_ONLY] ?: default.coverOnly
            val directReading = preferences[Keys.DIRECT_READING] ?: default.directReading
            val skeuomorphicCover = preferences[Keys.SKEUOMORPHIC_COVER] ?: default.skeuomorphicCover
            val showProgressIndicator = preferences[Keys.SHOW_PROGRESS_INDICATOR] ?: default.showProgressIndicator
            val showCardShadow = preferences[Keys.SHOW_CARD_SHADOW] ?: default.showCardShadow
            val gridColumns = preferences[Keys.GRID_COLUMNS] ?: default.gridColumns
            val twoLineTitle = preferences[Keys.TWO_LINE_TITLE] ?: default.twoLineTitle
            val sortBy = preferences[Keys.SORT_BY].toEnumOrDefault(default.sortBy)
            val sortOrder = preferences[Keys.SORT_ORDER].toEnumOrDefault(default.sortOrder)
            val showCount = preferences[Keys.SHOW_CATEGORY_COUNT] ?: default.showCategoryCount
            val refreshAutoScan = preferences[Keys.REFRESH_AUTO_SCAN] ?: default.refreshAutoScan
            val refreshCloudSync = preferences[Keys.REFRESH_CLOUD_SYNC] ?: default.refreshCloudSync
            val customCategories = preferences[Keys.CATEGORIES_ORDER]?.let { orderStr ->
                parseCategories(orderStr)
            } ?: default.customCategories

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

    /** 响应式监听自定义分类列表流 */
    val customCategoriesFlow: Flow<List<BookshelfCategory.Custom>> = settingsFlow.map { settings ->
        settings.customCategories.map { BookshelfCategory.Custom(it) }
    }.distinctUntilChanged()

    /** 响应式监听当前选中的书架分类条目 */
    val selectedCategoryFlow: Flow<BookshelfCategory> = context.bookshelfDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            val rawKey = preferences[Keys.SELECTED_CATEGORY] ?: BookshelfCategory.All.key
            BookshelfCategory.fromKey(rawKey)
        }
        .distinctUntilChanged()

    /**
     * 更新书架展示视图模式（网格/列表）。
     *
     * @param mode 书架展示视图模式
     */
    suspend fun updateViewMode(mode: BookshelfViewMode) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.VIEW_MODE] = mode.name
        }
    }

    /**
     * 批量更新书架设置项。
     *
     * @param settings 待提交的书架配置对象
     * @param overwriteCustomCategories 是否同步覆盖自定义分类顺序列表
     */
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
                preferences[Keys.CATEGORIES_ORDER] = cleanAndSerializeCategories(settings.customCategories)
            }
        }
    }

    /**
     * 设置自定义分类的显示顺序列表。
     *
     * @param categories 自定义分类名称有序列表
     */
    suspend fun setCustomCategories(categories: List<String>) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.CATEGORIES_ORDER] = cleanAndSerializeCategories(categories)
        }
    }

    /**
     * 更新纯封面展示模式开关。
     *
     * @param coverOnly 是否仅展示封面、隐藏标题与进度文本
     */
    suspend fun updateCoverOnly(coverOnly: Boolean) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.COVER_ONLY] = coverOnly
        }
    }

    /**
     * 更新点击图书卡片是否直接进入阅读器而非打开详情页。
     *
     * @param enabled 是否开启直接阅读
     */
    suspend fun updateDirectReading(enabled: Boolean) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.DIRECT_READING] = enabled
        }
    }

    /**
     * 更新网格封面拟物书脊效果开关。
     *
     * @param enabled 是否渲染拟物书脊凹凸质感
     */
    suspend fun updateSkeuomorphicCover(enabled: Boolean) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.SKEUOMORPHIC_COVER] = enabled
        }
    }

    /**
     * 更新是否在卡片底部显示已读百分比进度指示条。
     *
     * @param enabled 是否展示阅读进度条
     */
    suspend fun updateShowProgressIndicator(enabled: Boolean) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.SHOW_PROGRESS_INDICATOR] = enabled
        }
    }

    /**
     * 更新卡片外边缘物理阴影开关。
     *
     * @param enabled 是否渲染卡片外边缘阴影
     */
    suspend fun updateShowCardShadow(enabled: Boolean) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.SHOW_CARD_SHADOW] = enabled
        }
    }

    /**
     * 更新网格视图下的列数配置。
     *
     * @param columns 每行展示的列数
     */
    suspend fun updateGridColumns(columns: Int) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.GRID_COLUMNS] = columns
        }
    }

    /**
     * 更新网格卡片标题是否允许折行展示为两行。
     *
     * @param enabled 是否允许两行标题
     */
    suspend fun updateTwoLineTitle(enabled: Boolean) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.TWO_LINE_TITLE] = enabled
        }
    }

    /**
     * 更新书架图书排序依据。
     *
     * @param sortBy 排序字段（如按阅读时间、添加时间、标题等）
     */
    suspend fun updateSortBy(sortBy: BookshelfSortBy) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.SORT_BY] = sortBy.name
        }
    }

    /**
     * 更新书架图书排序方向（升序/降序）。
     *
     * @param order 排序方向
     */
    suspend fun updateSortOrder(order: BookshelfSortOrder) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.SORT_ORDER] = order.name
        }
    }

    /**
     * 更新分类标签栏是否显示图书数量徽标。
     *
     * @param showCount 是否显示分类数量
     */
    suspend fun updateShowCategoryCount(showCount: Boolean) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.SHOW_CATEGORY_COUNT] = showCount
        }
    }

    /**
     * 更新下拉刷新时是否同时触发本地目录自动扫描。
     *
     * @param enabled 是否在下拉刷新时自扫
     */
    suspend fun updateRefreshAutoScan(enabled: Boolean) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.REFRESH_AUTO_SCAN] = enabled
        }
    }

    /**
     * 更新下拉刷新时是否同时触发云端同步。
     *
     * @param enabled 是否在下拉刷新时同步
     */
    suspend fun updateRefreshCloudSync(enabled: Boolean) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.REFRESH_CLOUD_SYNC] = enabled
        }
    }

    /**
     * 切换当前激活的书架分类标签。
     *
     * @param category 目标书架分类实体
     */
    suspend fun selectCategory(category: BookshelfCategory) {
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.SELECTED_CATEGORY] = category.key
        }
    }

    /**
     * 新增自定义分类并自动将其置为当前选中分类。
     *
     * @param categoryName 新分类名称，为空白时静默忽略
     */
    suspend fun addCategory(categoryName: String) {
        val sanitized = sanitizeCategoryName(categoryName)
        if (sanitized.isEmpty()) return
        context.bookshelfDataStore.edit { preferences ->
            val currentList = parseCategories(preferences[Keys.CATEGORIES_ORDER])
            if (!currentList.contains(sanitized)) {
                preferences[Keys.CATEGORIES_ORDER] = cleanAndSerializeCategories(currentList + sanitized)
            }
            preferences[Keys.SELECTED_CATEGORY] = BookshelfCategory.Custom(sanitized).key
        }
    }

    /**
     * 重命名指定的自定义分类，若当前正选中该分类则同步更新选中状态。
     *
     * @param oldName 原分类名称
     * @param newName 新分类名称
     */
    suspend fun renameCategory(oldName: String, newName: String) {
        val sanitizedNew = sanitizeCategoryName(newName)
        if (sanitizedNew.isEmpty() || oldName == sanitizedNew) return
        context.bookshelfDataStore.edit { preferences ->
            val currentList = parseCategories(preferences[Keys.CATEGORIES_ORDER])
            val oldKey = BookshelfCategory.Custom(oldName).key
            val isSelected = preferences[Keys.SELECTED_CATEGORY] == oldKey
            if (!currentList.contains(oldName) && !isSelected) return@edit

            if (currentList.contains(oldName)) {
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
     *
     * @param categoryName 待删除的分类名称
     */
    suspend fun deleteCategory(categoryName: String) {
        context.bookshelfDataStore.edit { preferences ->
            val currentList = parseCategories(preferences[Keys.CATEGORIES_ORDER])
            val customKey = BookshelfCategory.Custom(categoryName).key
            val isSelected = preferences[Keys.SELECTED_CATEGORY] == customKey
            if (!currentList.contains(categoryName) && !isSelected) return@edit

            if (currentList.contains(categoryName)) {
                val updatedList = currentList.filter { it != categoryName }
                preferences[Keys.CATEGORIES_ORDER] = cleanAndSerializeCategories(updatedList)
            }
            if (isSelected) {
                preferences[Keys.SELECTED_CATEGORY] = BookshelfCategory.All.key
            }
        }
    }

    /**
     * 调整自定义分类列表在 UI 中的排列顺序。
     *
     * @param fromIndex 原始索引位置
     * @param toIndex 目标索引位置
     */
    suspend fun moveCategory(fromIndex: Int, toIndex: Int) {
        if (fromIndex == toIndex || fromIndex < 0 || toIndex < 0) return
        context.bookshelfDataStore.edit { preferences ->
            val currentList = parseCategories(preferences[Keys.CATEGORIES_ORDER])
            if (fromIndex in currentList.indices && toIndex in currentList.indices) {
                val mutable = currentList.toMutableList()
                val item = mutable.removeAt(fromIndex)
                mutable.add(toIndex, item)
                preferences[Keys.CATEGORIES_ORDER] = cleanAndSerializeCategories(mutable)
            }
        }
    }

    private inline fun <reified T : Enum<T>> String?.toEnumOrDefault(default: T): T {
        if (this == null) return default
        return try {
            enumValueOf<T>(this)
        } catch (_: IllegalArgumentException) {
            default
        }
    }
}
