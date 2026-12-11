package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.library.BookshelfCategoryViewConfig
import com.dollchestra.aperire.domain.library.BookshelfGridTitleDisplay
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfListDensity
import com.dollchestra.aperire.domain.library.BookshelfPinnedGroup
import com.dollchestra.aperire.domain.library.BookshelfProgressIndicatorStyle
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.domain.library.BookshelfSubGroupStyle
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.library.GroupAliasRule
import com.dollchestra.aperire.domain.library.GroupAliasScope
import com.dollchestra.aperire.domain.library.appendRecentSearchQuery
import com.dollchestra.aperire.domain.library.mergeGroupsIntoAliasRules
import com.dollchestra.aperire.domain.library.migratePinnedGroupsForAliasMerge
import com.dollchestra.aperire.domain.library.sanitizeSubGroupBy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException

private const val DATA_STORE_NAME = "bookshelf_settings"
private const val STARTUP_MIRROR_PREFS_NAME = "bookshelf_startup_mirror"
private const val MIRROR_KEY_RESUME_ON_LAUNCH = "resume_reader_on_launch"
private const val MIRROR_KEY_ACTIVE_READER_BOOK_ID = "active_reader_book_id"
private const val MIRROR_KEY_SETTINGS_JSON = "settings_json"
private const val NO_ACTIVE_READER_BOOK_ID = -1L
private val Context.bookshelfDataStore by preferencesDataStore(name = DATA_STORE_NAME)
private val recentSearchJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

data class GroupAliasMergeSnapshot(
    val rules: List<GroupAliasRule>,
    val pinnedGroups: Set<BookshelfPinnedGroup>
)

/**
 * 书架视图呈现与排序偏好持久化数据源。
 */
class BookshelfSettingsStore(context: Context) {
    private val context: Context = context.applicationContext
    private val cacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private object Keys {
        val VIEW_MODE = stringPreferencesKey("view_mode")
        val LIST_DENSITY = stringPreferencesKey("list_density")
        val GROUP_BY = stringPreferencesKey("group_by")
        val SUB_GROUP_BY = stringPreferencesKey("sub_group_by")
        val SUB_GROUP_STYLE = stringPreferencesKey("sub_group_style")
        val GRID_TITLE_DISPLAY = stringPreferencesKey("grid_title_display")
        val DIRECT_READING = booleanPreferencesKey("direct_reading")
        val RESUME_READER_ON_LAUNCH = booleanPreferencesKey("resume_reader_on_launch")
        val STARTUP_CATEGORY_KEY = stringPreferencesKey("startup_category_key")
        val SKEUOMORPHIC_COVER = booleanPreferencesKey("skeuomorphic_cover")
        val PROGRESS_INDICATOR_STYLE = stringPreferencesKey("progress_indicator_style")
        val SHOW_IMPORT_ORIGIN_BADGE = booleanPreferencesKey("show_import_origin_badge")
        val GRID_COLUMNS = intPreferencesKey("grid_columns")
        val SORT_BY = stringPreferencesKey("sort_by")
        val SORT_ORDER = stringPreferencesKey("sort_order")
        val SHOW_CATEGORY_COUNT = booleanPreferencesKey("show_category_count")
        val UNWRAP_SINGLE_BOOK_GROUPS = booleanPreferencesKey("unwrap_single_book_groups")
        val REMEMBER_CATEGORY_VIEW = booleanPreferencesKey("remember_category_view")
        val CATEGORY_VIEW_CONFIGS = stringPreferencesKey("category_view_configs")
        val GROUP_ALIAS_RULES = stringPreferencesKey("group_alias_rules")
        val PINNED_BOOK_UUIDS = stringPreferencesKey("pinned_book_uuids")
        val PINNED_GROUPS = stringPreferencesKey("pinned_groups")
        val RECENT_SEARCH_QUERIES = stringPreferencesKey("recent_search_queries")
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
            val listDensity = preferences[Keys.LIST_DENSITY].toEnumOrDefault(BookshelfSettings.DEFAULT.listDensity)
            val groupBy = preferences[Keys.GROUP_BY].toEnumOrDefault(BookshelfSettings.DEFAULT.groupBy)
            val rawSubGroupBy = preferences[Keys.SUB_GROUP_BY].toEnumOrDefault(BookshelfSettings.DEFAULT.subGroupBy)
            val subGroupBy = sanitizeSubGroupBy(groupBy, rawSubGroupBy)
            val subGroupStyle = preferences[Keys.SUB_GROUP_STYLE].toEnumOrDefault(BookshelfSettings.DEFAULT.subGroupStyle)
            val gridTitleDisplay = preferences[Keys.GRID_TITLE_DISPLAY].toEnumOrDefault(BookshelfSettings.DEFAULT.gridTitleDisplay)
            val directReading = preferences[Keys.DIRECT_READING] ?: BookshelfSettings.DEFAULT.directReading
            val resumeReaderOnLaunch = preferences[Keys.RESUME_READER_ON_LAUNCH] ?: BookshelfSettings.DEFAULT.resumeReaderOnLaunch
            val startupCategoryKey = preferences[Keys.STARTUP_CATEGORY_KEY]?.takeIf { it.isNotBlank() }
            val skeuomorphicCover = preferences[Keys.SKEUOMORPHIC_COVER] ?: BookshelfSettings.DEFAULT.skeuomorphicCover
            val progressIndicatorStyle = preferences[Keys.PROGRESS_INDICATOR_STYLE].toEnumOrDefault(
                BookshelfSettings.DEFAULT.progressIndicatorStyle
            )
            val showImportOriginBadge = preferences[Keys.SHOW_IMPORT_ORIGIN_BADGE] ?: BookshelfSettings.DEFAULT.showImportOriginBadge
            val gridColumns = preferences[Keys.GRID_COLUMNS] ?: BookshelfSettings.DEFAULT.gridColumns
            val sortBy = preferences[Keys.SORT_BY].toEnumOrDefault(BookshelfSettings.DEFAULT.sortBy)
            val sortOrder = preferences[Keys.SORT_ORDER].toEnumOrDefault(BookshelfSettings.DEFAULT.sortOrder)
            val showCount = preferences[Keys.SHOW_CATEGORY_COUNT] ?: BookshelfSettings.DEFAULT.showCategoryCount
            val unwrapSingleBookGroups = preferences[Keys.UNWRAP_SINGLE_BOOK_GROUPS] ?: BookshelfSettings.DEFAULT.unwrapSingleBookGroups
            val rememberCategoryView = preferences[Keys.REMEMBER_CATEGORY_VIEW] ?: BookshelfSettings.DEFAULT.rememberCategoryView
            val categoryViewConfigs = decodeCategoryViewConfigs(preferences[Keys.CATEGORY_VIEW_CONFIGS])
            val groupAliasRules = decodeGroupAliasRules(preferences[Keys.GROUP_ALIAS_RULES])
            val pinnedBookUuids = decodePinnedBookUuids(preferences[Keys.PINNED_BOOK_UUIDS])
            val pinnedGroups = decodePinnedGroups(preferences[Keys.PINNED_GROUPS])

            BookshelfSettings(
                viewMode = viewMode,
                listDensity = listDensity,
                groupBy = groupBy,
                subGroupBy = subGroupBy,
                subGroupStyle = subGroupStyle,
                gridTitleDisplay = gridTitleDisplay,
                directReading = directReading,
                resumeReaderOnLaunch = resumeReaderOnLaunch,
                startupCategoryKey = startupCategoryKey,
                skeuomorphicCover = skeuomorphicCover,
                progressIndicatorStyle = progressIndicatorStyle,
                showImportOriginBadge = showImportOriginBadge,
                gridColumns = gridColumns,
                sortBy = sortBy,
                sortOrder = sortOrder,
                showCategoryCount = showCount,
                unwrapSingleBookGroups = unwrapSingleBookGroups,
                rememberCategoryView = rememberCategoryView,
                categoryViewConfigs = categoryViewConfigs,
                groupAliasRules = groupAliasRules,
                pinnedBookUuids = pinnedBookUuids,
                pinnedGroups = pinnedGroups
            )
        }
        .distinctUntilChanged()

    private val initialMirroredSettings: BookshelfSettings? by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        readSettingsMirrorOrNull(context)
    }

    @Volatile
    private var lastMirroredSettings: BookshelfSettings? = null

    private val _persistedSettings: MutableStateFlow<BookshelfSettings?> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        MutableStateFlow(initialMirroredSettings)
    }

    val settingsState: StateFlow<BookshelfSettings> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        val initial = initialMirroredSettings?.also { lastMirroredSettings = it }
            ?: BookshelfSettings.DEFAULT
        settingsFlow
            .onEach { settings ->
                _persistedSettings.value = settings
                if (lastMirroredSettings != settings) {
                    lastMirroredSettings = settings
                    saveSettingsMirror(context, settings)
                }
            }
            .stateIn(
                scope = cacheScope,
                started = SharingStarted.Eagerly,
                initialValue = initial
            )
    }

    /** 仅在磁盘持久化配置首次读出后发射，用于避免首帧以默认布局抢跑导致的二次跳变。 */
    val loadedSettingsFlow: Flow<BookshelfSettings>
        get() {
            settingsState
            return _persistedSettings.filterNotNull()
        }

    fun warmup() {
        settingsState
    }

    suspend fun updateViewMode(mode: BookshelfViewMode) = updateKey(Keys.VIEW_MODE, mode.name)

    suspend fun updateListDensity(density: BookshelfListDensity) = updateKey(Keys.LIST_DENSITY, density.name)

    suspend fun updateGroupBy(groupBy: BookshelfGroupBy) {
        context.bookshelfDataStore.edit { preferences ->
            val currentSub = preferences[Keys.SUB_GROUP_BY].toEnumOrDefault(BookshelfSettings.DEFAULT.subGroupBy)
            val sanitizedSub = sanitizeSubGroupBy(groupBy, currentSub)
            if (preferences[Keys.GROUP_BY] == groupBy.name &&
                preferences[Keys.SUB_GROUP_BY] == sanitizedSub.name
            ) {
                return@edit
            }
            preferences[Keys.GROUP_BY] = groupBy.name
            preferences[Keys.SUB_GROUP_BY] = sanitizedSub.name
        }
    }

    suspend fun updateSubGroupBy(subGroupBy: BookshelfGroupBy) {
        context.bookshelfDataStore.edit { preferences ->
            val currentPrimary = preferences[Keys.GROUP_BY].toEnumOrDefault(BookshelfSettings.DEFAULT.groupBy)
            val sanitizedSub = sanitizeSubGroupBy(currentPrimary, subGroupBy)
            if (preferences[Keys.SUB_GROUP_BY] == sanitizedSub.name) return@edit
            preferences[Keys.SUB_GROUP_BY] = sanitizedSub.name
        }
    }

    suspend fun updateSubGroupStyle(style: BookshelfSubGroupStyle) =
        updateKey(Keys.SUB_GROUP_STYLE, style.name)

    suspend fun updateSettings(settings: BookshelfSettings) {
        context.bookshelfDataStore.edit { preferences ->
            val effectiveSubGroupBy = settings.effectiveSubGroupBy
            val encodedAliases = recentSearchJson.encodeToString(settings.groupAliasRules)
            val encodedCategoryViews = recentSearchJson.encodeToString(settings.categoryViewConfigs)
            val encodedPinnedBooks = recentSearchJson.encodeToString(settings.pinnedBookUuids.toList())
            val encodedPinnedGroups = recentSearchJson.encodeToString(settings.pinnedGroups.toList())
            if (preferences.matchesSettings(
                    settings = settings,
                    effectiveSubGroupBy = effectiveSubGroupBy,
                    encodedCategoryViews = encodedCategoryViews,
                    encodedAliases = encodedAliases,
                    encodedPinnedBooks = encodedPinnedBooks,
                    encodedPinnedGroups = encodedPinnedGroups
                )
            ) {
                return@edit
            }
            preferences[Keys.VIEW_MODE] = settings.viewMode.name
            preferences[Keys.LIST_DENSITY] = settings.listDensity.name
            preferences[Keys.GROUP_BY] = settings.groupBy.name
            preferences[Keys.SUB_GROUP_BY] = effectiveSubGroupBy.name
            preferences[Keys.SUB_GROUP_STYLE] = settings.subGroupStyle.name
            preferences[Keys.GRID_TITLE_DISPLAY] = settings.gridTitleDisplay.name
            preferences[Keys.DIRECT_READING] = settings.directReading
            preferences[Keys.RESUME_READER_ON_LAUNCH] = settings.resumeReaderOnLaunch
            val normalizedStartupKey = settings.startupCategoryKey?.takeIf { it.isNotBlank() }
            if (normalizedStartupKey == null) {
                preferences.remove(Keys.STARTUP_CATEGORY_KEY)
            } else {
                preferences[Keys.STARTUP_CATEGORY_KEY] = normalizedStartupKey
            }
            preferences[Keys.SKEUOMORPHIC_COVER] = settings.skeuomorphicCover
            preferences[Keys.PROGRESS_INDICATOR_STYLE] = settings.progressIndicatorStyle.name
            preferences[Keys.SHOW_IMPORT_ORIGIN_BADGE] = settings.showImportOriginBadge
            preferences[Keys.GRID_COLUMNS] = settings.gridColumns
            preferences[Keys.SORT_BY] = settings.sortBy.name
            preferences[Keys.SORT_ORDER] = settings.sortOrder.name
            preferences[Keys.SHOW_CATEGORY_COUNT] = settings.showCategoryCount
            preferences[Keys.UNWRAP_SINGLE_BOOK_GROUPS] = settings.unwrapSingleBookGroups
            preferences[Keys.REMEMBER_CATEGORY_VIEW] = settings.rememberCategoryView
            preferences[Keys.CATEGORY_VIEW_CONFIGS] = encodedCategoryViews
            preferences[Keys.GROUP_ALIAS_RULES] = encodedAliases
            preferences[Keys.PINNED_BOOK_UUIDS] = encodedPinnedBooks
            preferences[Keys.PINNED_GROUPS] = encodedPinnedGroups
        }
        saveResumeOnLaunchMirror(context, settings.resumeReaderOnLaunch)
    }

    suspend fun updateGridTitleDisplay(display: BookshelfGridTitleDisplay) =
        updateKey(Keys.GRID_TITLE_DISPLAY, display.name)

    suspend fun updateDirectReading(enabled: Boolean) = updateKey(Keys.DIRECT_READING, enabled)

    suspend fun updateResumeReaderOnLaunch(enabled: Boolean) {
        updateKey(Keys.RESUME_READER_ON_LAUNCH, enabled)
        saveResumeOnLaunchMirror(context, enabled)
    }

    suspend fun updateStartupCategoryKey(categoryKey: String?) {
        val normalized = categoryKey?.takeIf { it.isNotBlank() }
        context.bookshelfDataStore.edit { preferences ->
            if (preferences[Keys.STARTUP_CATEGORY_KEY] == normalized) return@edit
            if (normalized == null) {
                preferences.remove(Keys.STARTUP_CATEGORY_KEY)
            } else {
                preferences[Keys.STARTUP_CATEGORY_KEY] = normalized
            }
        }
    }

    suspend fun updateSkeuomorphicCover(enabled: Boolean) = updateKey(Keys.SKEUOMORPHIC_COVER, enabled)

    suspend fun updateProgressIndicatorStyle(style: BookshelfProgressIndicatorStyle) =
        updateKey(Keys.PROGRESS_INDICATOR_STYLE, style.name)

    suspend fun updateShowImportOriginBadge(enabled: Boolean) = updateKey(Keys.SHOW_IMPORT_ORIGIN_BADGE, enabled)

    private fun Preferences.matchesSettings(
        settings: BookshelfSettings,
        effectiveSubGroupBy: BookshelfGroupBy,
        encodedCategoryViews: String,
        encodedAliases: String,
        encodedPinnedBooks: String,
        encodedPinnedGroups: String
    ): Boolean {
        val normalizedStartupKey = settings.startupCategoryKey?.takeIf { it.isNotBlank() }
        val checks = listOf(
            this[Keys.VIEW_MODE] == settings.viewMode.name,
            this[Keys.LIST_DENSITY] == settings.listDensity.name,
            this[Keys.GROUP_BY] == settings.groupBy.name,
            this[Keys.SUB_GROUP_BY] == effectiveSubGroupBy.name,
            this[Keys.SUB_GROUP_STYLE] == settings.subGroupStyle.name,
            this[Keys.GRID_TITLE_DISPLAY] == settings.gridTitleDisplay.name,
            this[Keys.DIRECT_READING] == settings.directReading,
            this[Keys.RESUME_READER_ON_LAUNCH] == settings.resumeReaderOnLaunch,
            this[Keys.STARTUP_CATEGORY_KEY] == normalizedStartupKey,
            this[Keys.SKEUOMORPHIC_COVER] == settings.skeuomorphicCover,
            this[Keys.PROGRESS_INDICATOR_STYLE] == settings.progressIndicatorStyle.name,
            this[Keys.SHOW_IMPORT_ORIGIN_BADGE] == settings.showImportOriginBadge,
            this[Keys.GRID_COLUMNS] == settings.gridColumns,
            this[Keys.SORT_BY] == settings.sortBy.name,
            this[Keys.SORT_ORDER] == settings.sortOrder.name,
            this[Keys.SHOW_CATEGORY_COUNT] == settings.showCategoryCount,
            this[Keys.UNWRAP_SINGLE_BOOK_GROUPS] == settings.unwrapSingleBookGroups,
            this[Keys.REMEMBER_CATEGORY_VIEW] == settings.rememberCategoryView,
            this[Keys.CATEGORY_VIEW_CONFIGS] == encodedCategoryViews,
            this[Keys.GROUP_ALIAS_RULES] == encodedAliases,
            this[Keys.PINNED_BOOK_UUIDS] == encodedPinnedBooks,
            this[Keys.PINNED_GROUPS] == encodedPinnedGroups
        )
        return checks.all { it }
    }

    suspend fun updateGridColumns(columns: Int) = updateKey(Keys.GRID_COLUMNS, columns.coerceAtLeast(0))

    suspend fun updateSortBy(sortBy: BookshelfSortBy) = updateKey(Keys.SORT_BY, sortBy.name)

    suspend fun updateSortOrder(order: BookshelfSortOrder) = updateKey(Keys.SORT_ORDER, order.name)

    suspend fun updateShowCategoryCount(showCount: Boolean) = updateKey(Keys.SHOW_CATEGORY_COUNT, showCount)

    suspend fun updateUnwrapSingleBookGroups(enabled: Boolean) =
        updateKey(Keys.UNWRAP_SINGLE_BOOK_GROUPS, enabled)

    suspend fun updateRememberCategoryView(enabled: Boolean) = updateKey(Keys.REMEMBER_CATEGORY_VIEW, enabled)

    suspend fun clearCategoryViewConfigs() {
        context.bookshelfDataStore.edit { preferences ->
            if (preferences.contains(Keys.CATEGORY_VIEW_CONFIGS)) {
                preferences.remove(Keys.CATEGORY_VIEW_CONFIGS)
            }
        }
    }

    suspend fun updateCategoryViewConfig(
        categoryKey: String,
        transform: (BookshelfCategoryViewConfig) -> BookshelfCategoryViewConfig
    ) {
        context.bookshelfDataStore.edit { preferences ->
            val currentMap = decodeCategoryViewConfigs(preferences[Keys.CATEGORY_VIEW_CONFIGS])
            val baseGroupBy = preferences[Keys.GROUP_BY].toEnumOrDefault(BookshelfSettings.DEFAULT.groupBy)
            val baseSubGroupBy = sanitizeSubGroupBy(
                baseGroupBy,
                preferences[Keys.SUB_GROUP_BY].toEnumOrDefault(BookshelfSettings.DEFAULT.subGroupBy)
            )
            val baseConfig = currentMap[categoryKey] ?: BookshelfCategoryViewConfig(
                viewMode = preferences[Keys.VIEW_MODE].toEnumOrDefault(BookshelfSettings.DEFAULT.viewMode),
                groupBy = baseGroupBy,
                subGroupBy = baseSubGroupBy,
                subGroupStyle = preferences[Keys.SUB_GROUP_STYLE].toEnumOrDefault(BookshelfSettings.DEFAULT.subGroupStyle),
                sortBy = preferences[Keys.SORT_BY].toEnumOrDefault(BookshelfSettings.DEFAULT.sortBy),
                sortOrder = preferences[Keys.SORT_ORDER].toEnumOrDefault(BookshelfSettings.DEFAULT.sortOrder)
            )
            val rawUpdated = transform(baseConfig)
            val updatedConfig = rawUpdated.copy(subGroupBy = rawUpdated.effectiveSubGroupBy)
            if (currentMap[categoryKey] == updatedConfig) return@edit
            val updatedMap = currentMap.toMutableMap().apply {
                put(categoryKey, updatedConfig)
            }
            preferences[Keys.CATEGORY_VIEW_CONFIGS] = recentSearchJson.encodeToString(updatedMap)
        }
    }

    suspend fun updateGroupAliasRules(rules: List<GroupAliasRule>) {
        context.bookshelfDataStore.edit { preferences ->
            val encoded = recentSearchJson.encodeToString(rules)
            if (preferences[Keys.GROUP_ALIAS_RULES] != encoded) {
                preferences[Keys.GROUP_ALIAS_RULES] = encoded
            }
        }
    }

    suspend fun upsertGroupAliasRule(rule: GroupAliasRule) {
        context.bookshelfDataStore.edit { preferences ->
            val current = decodeGroupAliasRules(preferences[Keys.GROUP_ALIAS_RULES])
            val index = current.indexOfFirst { it.id == rule.id }
            val updated = if (index >= 0) {
                current.toMutableList().apply { set(index, rule) }
            } else {
                current + rule
            }
            preferences[Keys.GROUP_ALIAS_RULES] = recentSearchJson.encodeToString(updated)
        }
    }

    suspend fun deleteGroupAliasRule(ruleId: String) {
        context.bookshelfDataStore.edit { preferences ->
            val current = decodeGroupAliasRules(preferences[Keys.GROUP_ALIAS_RULES])
            val updated = current.filterNot { it.id == ruleId }
            if (updated.size != current.size) {
                preferences[Keys.GROUP_ALIAS_RULES] = recentSearchJson.encodeToString(updated)
            }
        }
    }

    suspend fun mergeGroupAliasRules(
        scope: GroupAliasScope,
        canonicalName: String,
        sourceNames: List<String>
    ): GroupAliasMergeSnapshot {
        var previousSnapshot = GroupAliasMergeSnapshot(emptyList(), emptySet())
        context.bookshelfDataStore.edit { preferences ->
            val currentRules = decodeGroupAliasRules(preferences[Keys.GROUP_ALIAS_RULES])
            val currentPinnedGroups = decodePinnedGroups(preferences[Keys.PINNED_GROUPS])
            previousSnapshot = GroupAliasMergeSnapshot(
                rules = currentRules,
                pinnedGroups = currentPinnedGroups
            )
            val updatedRules = mergeGroupsIntoAliasRules(
                existingRules = currentRules,
                scope = scope,
                canonicalName = canonicalName,
                sourceNames = sourceNames
            )
            if (updatedRules != currentRules) {
                preferences[Keys.GROUP_ALIAS_RULES] = recentSearchJson.encodeToString(updatedRules)
                val migratedPins = migratePinnedGroupsForAliasMerge(
                    pinnedGroups = currentPinnedGroups,
                    previousRules = currentRules,
                    updatedRules = updatedRules,
                    scope = scope,
                    canonicalName = canonicalName,
                    sourceNames = sourceNames
                )
                if (migratedPins != currentPinnedGroups) {
                    preferences[Keys.PINNED_GROUPS] = recentSearchJson.encodeToString(migratedPins.toList())
                }
            }
        }
        return previousSnapshot
    }

    suspend fun restoreGroupAliasMergeSnapshot(snapshot: GroupAliasMergeSnapshot) {
        context.bookshelfDataStore.edit { preferences ->
            val encodedRules = recentSearchJson.encodeToString(snapshot.rules)
            if (preferences[Keys.GROUP_ALIAS_RULES] != encodedRules) {
                preferences[Keys.GROUP_ALIAS_RULES] = encodedRules
            }
            val encodedPins = recentSearchJson.encodeToString(snapshot.pinnedGroups.toList())
            if (preferences[Keys.PINNED_GROUPS] != encodedPins) {
                preferences[Keys.PINNED_GROUPS] = encodedPins
            }
        }
    }

    suspend fun setPinnedItems(
        bookUuids: Set<String> = emptySet(),
        groups: Set<BookshelfPinnedGroup> = emptySet(),
        pinned: Boolean
    ) {
        val validBookUuids = bookUuids.filterTo(LinkedHashSet()) { it.isNotBlank() }
        val validGroups = groups.filterTo(LinkedHashSet()) {
            it.type != BookshelfGroupBy.None && it.key.isNotBlank()
        }
        if (validBookUuids.isEmpty() && validGroups.isEmpty()) return

        context.bookshelfDataStore.edit { preferences ->
            if (validBookUuids.isNotEmpty()) {
                val currentBooks = decodePinnedBookUuids(preferences[Keys.PINNED_BOOK_UUIDS])
                val updatedBooks = if (pinned) currentBooks + validBookUuids else currentBooks - validBookUuids
                if (updatedBooks != currentBooks) {
                    preferences[Keys.PINNED_BOOK_UUIDS] = recentSearchJson.encodeToString(updatedBooks.toList())
                }
            }
            if (validGroups.isNotEmpty()) {
                val currentGroups = decodePinnedGroups(preferences[Keys.PINNED_GROUPS])
                val updatedGroups = if (pinned) currentGroups + validGroups else currentGroups - validGroups
                if (updatedGroups != currentGroups) {
                    preferences[Keys.PINNED_GROUPS] = recentSearchJson.encodeToString(updatedGroups.toList())
                }
            }
        }
    }

    val recentSearchQueriesFlow: Flow<List<String>> = context.bookshelfDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences -> decodeRecentQueries(preferences[Keys.RECENT_SEARCH_QUERIES]) }
        .distinctUntilChanged()

    suspend fun addRecentSearchQuery(query: String) {
        context.bookshelfDataStore.edit { preferences ->
            val current = decodeRecentQueries(preferences[Keys.RECENT_SEARCH_QUERIES])
            val updated = appendRecentSearchQuery(current, query)
            if (updated != current) {
                preferences[Keys.RECENT_SEARCH_QUERIES] = recentSearchJson.encodeToString(updated)
            }
        }
    }

    suspend fun removeRecentSearchQuery(query: String) {
        context.bookshelfDataStore.edit { preferences ->
            val current = decodeRecentQueries(preferences[Keys.RECENT_SEARCH_QUERIES])
            val updated = current.filterNot { it == query }
            if (updated != current) {
                preferences[Keys.RECENT_SEARCH_QUERIES] = recentSearchJson.encodeToString(updated)
            }
        }
    }

    suspend fun clearRecentSearchQueries() {
        context.bookshelfDataStore.edit { preferences ->
            preferences.remove(Keys.RECENT_SEARCH_QUERIES)
        }
    }

    suspend fun resetPreferencesToDefaults() {
        val defaultSettings = BookshelfSettings.DEFAULT
        context.bookshelfDataStore.edit { preferences ->
            preferences[Keys.VIEW_MODE] = defaultSettings.viewMode.name
            preferences[Keys.LIST_DENSITY] = defaultSettings.listDensity.name
            preferences[Keys.GRID_TITLE_DISPLAY] = defaultSettings.gridTitleDisplay.name
            preferences[Keys.GRID_COLUMNS] = defaultSettings.gridColumns
            preferences[Keys.SKEUOMORPHIC_COVER] = defaultSettings.skeuomorphicCover
            preferences[Keys.PROGRESS_INDICATOR_STYLE] = defaultSettings.progressIndicatorStyle.name
            preferences[Keys.SHOW_IMPORT_ORIGIN_BADGE] = defaultSettings.showImportOriginBadge
            preferences[Keys.SHOW_CATEGORY_COUNT] = defaultSettings.showCategoryCount
            preferences[Keys.UNWRAP_SINGLE_BOOK_GROUPS] = defaultSettings.unwrapSingleBookGroups
            preferences[Keys.REMEMBER_CATEGORY_VIEW] = defaultSettings.rememberCategoryView
            preferences[Keys.DIRECT_READING] = defaultSettings.directReading
            preferences[Keys.RESUME_READER_ON_LAUNCH] = defaultSettings.resumeReaderOnLaunch
            preferences.remove(Keys.STARTUP_CATEGORY_KEY)
        }
        saveResumeOnLaunchMirror(context, defaultSettings.resumeReaderOnLaunch)
    }

    suspend fun resetToDefaults() {
        context.bookshelfDataStore.edit { it.clear() }
        saveSettingsMirror(context, BookshelfSettings.DEFAULT)
    }

    private fun decodeRecentQueries(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { recentSearchJson.decodeFromString<List<String>>(raw) }
            .getOrDefault(emptyList())
    }

    private fun decodeGroupAliasRules(raw: String?): List<GroupAliasRule> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { recentSearchJson.decodeFromString<List<GroupAliasRule>>(raw) }
            .getOrDefault(emptyList())
    }

    private fun decodeCategoryViewConfigs(raw: String?): Map<String, BookshelfCategoryViewConfig> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching { recentSearchJson.decodeFromString<Map<String, BookshelfCategoryViewConfig>>(raw) }
            .getOrDefault(emptyMap())
    }

    private fun decodePinnedBookUuids(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        return runCatching { recentSearchJson.decodeFromString<List<String>>(raw) }
            .getOrDefault(emptyList())
            .filterTo(LinkedHashSet()) { it.isNotBlank() }
    }

    private fun decodePinnedGroups(raw: String?): Set<BookshelfPinnedGroup> {
        if (raw.isNullOrBlank()) return emptySet()
        return runCatching { recentSearchJson.decodeFromString<List<BookshelfPinnedGroup>>(raw) }
            .getOrDefault(emptyList())
            .filterTo(LinkedHashSet()) { it.type != BookshelfGroupBy.None && it.key.isNotBlank() }
    }

    companion object {
        private fun startupMirrorPrefs(context: Context) =
            context.applicationContext.getSharedPreferences(STARTUP_MIRROR_PREFS_NAME, Context.MODE_PRIVATE)

        fun preloadStartupMirror(context: Context) {
            startupMirrorPrefs(context)
        }

        private fun readSettingsMirrorOrNull(context: Context): BookshelfSettings? {
            val raw = startupMirrorPrefs(context)
                .getString(MIRROR_KEY_SETTINGS_JSON, null)
                ?.takeIf { it.isNotBlank() }
                ?: return null
            return runCatching { recentSearchJson.decodeFromString<BookshelfSettings>(raw) }.getOrNull()
        }

        private fun saveSettingsMirror(context: Context, settings: BookshelfSettings) {
            val serialized = runCatching { recentSearchJson.encodeToString(settings) }.getOrNull()
            startupMirrorPrefs(context).edit().apply {
                putBoolean(MIRROR_KEY_RESUME_ON_LAUNCH, settings.resumeReaderOnLaunch)
                if (serialized != null) {
                    putString(MIRROR_KEY_SETTINGS_JSON, serialized)
                }
            }.apply()
        }

        private fun saveResumeOnLaunchMirror(context: Context, enabled: Boolean) {
            startupMirrorPrefs(context).edit()
                .putBoolean(MIRROR_KEY_RESUME_ON_LAUNCH, enabled)
                .apply()
        }

        /**
         * 记录用户当前是否正停留在阅读器及对应书籍 ID（`null` 表示已主动离开阅读器）。
         * 仅在主动导航切换时调用，不随进程回收清空，用于冷启动判断退出前停留界面。
         */
        fun recordActiveReaderBookId(context: Context, bookId: Long?) {
            startupMirrorPrefs(context).edit()
                .putLong(MIRROR_KEY_ACTIVE_READER_BOOK_ID, bookId ?: NO_ACTIVE_READER_BOOK_ID)
                .apply()
        }

        /**
         * 冷启动同步读取：当开启自动续读且上次退出时停留在阅读器，返回待恢复的 `bookId`，否则返回 `null`。
         */
        fun getStartupResumeReaderBookIdSync(context: Context): Long? {
            val prefs = startupMirrorPrefs(context)
            if (!prefs.getBoolean(MIRROR_KEY_RESUME_ON_LAUNCH, BookshelfSettings.DEFAULT.resumeReaderOnLaunch)) {
                return null
            }
            val bookId = prefs.getLong(MIRROR_KEY_ACTIVE_READER_BOOK_ID, NO_ACTIVE_READER_BOOK_ID)
            return bookId.takeIf { it > 0L }
        }
    }
}
