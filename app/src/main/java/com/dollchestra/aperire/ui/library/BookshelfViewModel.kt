package com.dollchestra.aperire.ui.library

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.AppWarmupCoordinator
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.extractOriginalDirectoryName
import com.dollchestra.aperire.domain.book.resolveImportOrigin
import com.dollchestra.aperire.domain.library.BookGroup
import com.dollchestra.aperire.domain.library.BookshelfDisplayItem
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfInspectionResult
import com.dollchestra.aperire.domain.library.BookshelfOriginFilter
import com.dollchestra.aperire.domain.library.BookshelfReadingStatusFilter
import com.dollchestra.aperire.domain.library.BookshelfRefreshSummary
import com.dollchestra.aperire.domain.library.BookshelfSearchFilter
import com.dollchestra.aperire.domain.library.BookshelfSearchSuggestion
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import com.dollchestra.aperire.domain.library.CloudSyncOutcome
import com.dollchestra.aperire.domain.library.bookshelfSearchScore
import com.dollchestra.aperire.domain.library.buildBookshelfSearchSuggestions
import com.dollchestra.aperire.domain.library.matchesSearchFilter
import com.dollchestra.aperire.domain.library.tokenizeSearchQuery
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ActiveGroupKey(
    val type: BookshelfGroupBy,
    val name: String
)

@Immutable
data class BookshelfSearchBarState(
    val query: String = "",
    val filter: BookshelfSearchFilter = BookshelfSearchFilter.EMPTY,
    val recentQueries: List<String> = emptyList(),
    val suggestions: List<BookshelfSearchSuggestion> = emptyList(),
    val availableFormats: List<BookFormat> = emptyList(),
    val hasCloudBooks: Boolean = false,
    val matchedCount: Int = 0
) {
    val isFiltering: Boolean
        get() = query.trim().isNotEmpty() || filter.isActive
}

/**
 * 书架视图状态。
 */
@Immutable
data class BookshelfUiState(
    val books: List<Book> = emptyList(),
    val displayItems: List<BookshelfDisplayItem> = emptyList(),
    val readingProgressMap: Map<Long, ReadingProgress> = emptyMap(),
    val selectedCategory: BookshelfCategory = BookshelfCategory.All,
    val allCategories: List<BookshelfCategory> = BookshelfCategory.BUILT_IN,
    val categoryBookCounts: Map<String, Int> = emptyMap(),
    val roomCategories: List<Category> = emptyList(),
    val settings: BookshelfSettings = BookshelfSettings(),
    val isInitialDataLoaded: Boolean = false,
    val isRefreshing: Boolean = false,
    val activeGroupKey: ActiveGroupKey? = null,
    val searchQuery: String = "",
    val searchFilter: BookshelfSearchFilter = BookshelfSearchFilter.EMPTY,
    val totalBookCount: Int = 0
)

/**
 * 书架 ViewModel，负责聚合图书、分类、阅读进度及三级刷新巡检。
 */
class BookshelfViewModel(application: Application) : AndroidViewModel(application) {

    private val bookRepository = AppDataRegistry.bookRepository(application)
    private val categoryRepository = AppDataRegistry.categoryRepository(application)
    private val bookLibraryService by lazy(LazyThreadSafetyMode.NONE) {
        AppDataRegistry.bookLibraryService(application)
    }
    private val settingsStore = AppDataRegistry.bookshelfSettingsStore(application)
    private val bookManagementStore = AppDataRegistry.bookManagementSettingsStore(application)
    private val cloudSyncRepository by lazy(LazyThreadSafetyMode.NONE) {
        AppDataRegistry.cloudSyncRepository(application)
    }

    private val _snapshot = MutableStateFlow(BookshelfSnapshot())

    val isInitialDataLoaded: StateFlow<Boolean> = _snapshot
        .map { it.isInitialDataLoaded }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val books: StateFlow<List<Book>> = _snapshot
        .map { it.books }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val displayItems: StateFlow<List<BookshelfDisplayItem>> = _snapshot
        .map { it.displayItems }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val categoryBookCounts: StateFlow<Map<String, Int>> = _snapshot
        .map { it.categoryBookCounts }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val totalBookCount: StateFlow<Int> = _snapshot
        .map { it.totalBookCount }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    val roomCategories: StateFlow<List<Category>> = _snapshot
        .map { it.roomCategories }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val selectedCategory: StateFlow<BookshelfCategory> = _snapshot
        .map { it.selectedCategory }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, BookshelfCategory.All)

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchFilter = MutableStateFlow(BookshelfSearchFilter.EMPTY)
    val searchFilter: StateFlow<BookshelfSearchFilter> = _searchFilter.asStateFlow()

    val recentSearchQueries: StateFlow<List<String>> = settingsStore.recentSearchQueriesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val readingProgressMap: StateFlow<Map<Long, ReadingProgress>> = bookRepository.getAllProgress()
        .map { progressMap ->
            progressMap.values
                .maxByOrNull { it.updatedAt }
                ?.let { recent ->
                    AppWarmupCoordinator.prewarmRecentBookMetadataOnce(getApplication(), recent.bookId)
                }
            progressMap
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = emptyMap()
        )

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun toggleReadingStatusFilter(status: BookshelfReadingStatusFilter) {
        _searchFilter.update { it.toggleReadingStatus(status) }
    }

    fun toggleFormatFilter(format: BookFormat) {
        _searchFilter.update { it.toggleFormat(format) }
    }

    fun toggleOriginFilter(origin: BookshelfOriginFilter) {
        _searchFilter.update { it.toggleOrigin(origin) }
    }

    fun clearSearchFilters() {
        _searchFilter.value = BookshelfSearchFilter.EMPTY
    }

    fun clearSearch() {
        _searchQuery.value = ""
        _searchFilter.value = BookshelfSearchFilter.EMPTY
    }

    fun recordSearchHistory(query: String) {
        if (query.isBlank()) return
        viewModelScope.launch {
            settingsStore.addRecentSearchQuery(query)
        }
    }

    fun removeRecentSearchQuery(query: String) {
        viewModelScope.launch {
            settingsStore.removeRecentSearchQuery(query)
        }
    }

    fun clearRecentSearchQueries() {
        viewModelScope.launch {
            settingsStore.clearRecentSearchQueries()
        }
    }

    init {
        viewModelScope.launch {
            val searchCriteriaFlow = combine(
                categoryRepository.observeSelectedCategoryId(),
                _searchQuery,
                _searchFilter,
                readingProgressMap
            ) { selectedId, query, filter, progressMap ->
                SearchCriteria(
                    selectedCategoryId = selectedId,
                    query = query.trim(),
                    filter = filter,
                    progressSnapshot = if (filter.readingStatus != null) progressMap else emptyMap()
                )
            }.distinctUntilChanged()

            // 等待 Room 书库/分类与磁盘持久化配置全部就绪后原子提交整份快照，消除多流异步汇合导致的中间撕裂帧。
            combine(
                bookRepository.getAllBooks(),
                categoryRepository.getAllCategories(),
                categoryRepository.observeCategoryBookIdMap(),
                searchCriteriaFlow,
                settingsStore.loadedSettingsFlow
            ) { allBooks, categories, categoryBookMap, criteria, currentSettings ->
                val selectedCat = if (criteria.selectedCategoryId == null) {
                    BookshelfCategory.All
                } else {
                    categories.firstOrNull { it.id == criteria.selectedCategoryId }
                        ?.let { BookshelfCategory.Custom(it.id, it.name) }
                        ?: BookshelfCategory.All
                }
                val normalizedTerms = tokenizeSearchQuery(criteria.query)
                val isSearchActive = normalizedTerms.isNotEmpty() || criteria.filter.isActive

                val scoreMap = if (normalizedTerms.isNotEmpty()) HashMap<Long, Int>() else emptyMap()
                val searchMatchedBooks = if (!isSearchActive) {
                    allBooks
                } else {
                    allBooks.filter { book ->
                        if (!book.matchesSearchFilter(criteria.filter, criteria.progressSnapshot[book.id])) {
                            return@filter false
                        }
                        if (normalizedTerms.isEmpty()) return@filter true
                        val score = book.bookshelfSearchScore(normalizedTerms)
                        if (score > 0) {
                            (scoreMap as MutableMap<Long, Int>)[book.id] = score
                            true
                        } else {
                            false
                        }
                    }
                }

                val fullList = filterAndSortBooks(
                    books = searchMatchedBooks,
                    categoryBookMap = categoryBookMap,
                    selectedCat = selectedCat,
                    currentSettings = currentSettings,
                    relevanceScores = scoreMap
                )
                val displayItems = if (isSearchActive) {
                    fullList.map { BookshelfDisplayItem.SingleBook(it) }
                } else {
                    buildDisplayItems(fullList, currentSettings)
                }
                val counts = calculateCategoryBookCounts(searchMatchedBooks, categories, categoryBookMap)
                val availableFormats = allBooks
                    .mapNotNull { BookFormat.fromExtension(it.format) }
                    .distinct()
                    .sortedBy { it.ordinal }
                val hasCloudBooks = allBooks.any { it.resolveImportOrigin().isCloud }
                val suggestions = if (normalizedTerms.isNotEmpty()) {
                    buildBookshelfSearchSuggestions(searchMatchedBooks, criteria.query)
                } else {
                    emptyList()
                }

                BookshelfSnapshot(
                    books = fullList,
                    displayItems = displayItems,
                    categoryBookCounts = counts,
                    totalBookCount = allBooks.size,
                    roomCategories = categories,
                    allCategories = BookshelfCategory.BUILT_IN + categories.map { BookshelfCategory.Custom(it.id, it.name) },
                    selectedCategory = selectedCat,
                    settings = currentSettings,
                    isInitialDataLoaded = true,
                    availableFormats = availableFormats,
                    hasCloudBooks = hasCloudBooks,
                    searchSuggestions = suggestions
                )
            }.flowOn(Dispatchers.Default).collect { snapshot ->
                _snapshot.value = snapshot
                _activeGroupKey.update { active ->
                    if (active == null) null
                    else {
                        val stillExists = snapshot.displayItems.any { item ->
                            item is BookshelfDisplayItem.Group &&
                                item.group.type == active.type &&
                                item.group.name == active.name
                        }
                        if (stillExists) active else null
                    }
                }
                if (!launchSyncTriggered) {
                    launchSyncTriggered = true
                    triggerLaunchSyncIfEnabled()
                }
            }
        }
    }

    val searchBarState: StateFlow<BookshelfSearchBarState> = combine(
        _searchQuery,
        _searchFilter,
        recentSearchQueries,
        _snapshot.map { snap ->
            SearchBarSnapshotSlice(
                suggestions = snap.searchSuggestions,
                availableFormats = snap.availableFormats,
                hasCloudBooks = snap.hasCloudBooks,
                matchedCount = snap.books.size
            )
        }.distinctUntilChanged()
    ) { query, filter, recent, slice ->
        BookshelfSearchBarState(
            query = query,
            filter = filter,
            recentQueries = recent,
            suggestions = slice.suggestions,
            availableFormats = slice.availableFormats,
            hasCloudBooks = slice.hasCloudBooks,
            matchedCount = slice.matchedCount
        )
    }.distinctUntilChanged().stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = BookshelfSearchBarState()
    )

    val settings: StateFlow<BookshelfSettings> = settingsStore.settingsState

    val customCategories: StateFlow<List<BookshelfCategory.Custom>> = roomCategories
        .map { categories -> categories.map { BookshelfCategory.Custom(it.id, it.name) } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = emptyList()
        )

    val allCategories: StateFlow<List<BookshelfCategory>> = _snapshot
        .map { it.allCategories }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = BookshelfCategory.BUILT_IN
        )

    val bookManagementSettings: StateFlow<BookManagementSettings> = bookManagementStore.settingsState

    private fun filterAndSortBooks(
        books: List<Book>,
        categoryBookMap: Map<Long, Set<Long>>,
        selectedCat: BookshelfCategory,
        currentSettings: BookshelfSettings,
        relevanceScores: Map<Long, Int> = emptyMap()
    ): List<Book> {
        val filteredBooks = when (selectedCat) {
            is BookshelfCategory.All -> books
            is BookshelfCategory.Custom -> {
                val bookIds = categoryBookMap[selectedCat.id].orEmpty()
                books.filter { it.id in bookIds }
            }
        }

        val baseComparator: Comparator<Book> = when (currentSettings.sortBy) {
            BookshelfSortBy.Title -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            BookshelfSortBy.Author -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.author.orEmpty() }
            BookshelfSortBy.Series -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.series.orEmpty() }
            BookshelfSortBy.DateAdded -> compareBy { it.createdAt }
            BookshelfSortBy.PublishDate -> compareBy(nullsLast()) { it.publishDate }
        }
        val orderedComparator = if (currentSettings.sortOrder == BookshelfSortOrder.Descending) {
            baseComparator.reversed()
        } else {
            baseComparator
        }
        if (relevanceScores.isNotEmpty()) {
            val relevanceComparator = compareByDescending<Book> { relevanceScores[it.id] ?: 0 }
                .thenComparing(orderedComparator)
            return filteredBooks.sortedWith(relevanceComparator)
        }
        return filteredBooks.sortedWith(orderedComparator)
    }

    private fun calculateCategoryBookCounts(
        books: List<Book>,
        categories: List<Category>,
        categoryBookMap: Map<Long, Set<Long>>
    ): Map<String, Int> {
        val bookIds = books.mapTo(HashSet(books.size)) { it.id }
        val counts = mutableMapOf(
            BookshelfCategory.All.key to books.size
        )
        for (category in categories) {
            val key = BookshelfCategory.Custom(category.id, category.name).key
            counts[key] = categoryBookMap[category.id]?.count { it in bookIds } ?: 0
        }
        return counts
    }

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _activeGroupKey = MutableStateFlow<ActiveGroupKey?>(null)
    val activeGroupKey: StateFlow<ActiveGroupKey?> = _activeGroupKey.asStateFlow()

    fun setActiveGroup(group: BookGroup?) {
        _activeGroupKey.value = group?.let { ActiveGroupKey(it.type, it.name) }
    }

    private fun buildDisplayItems(
        books: List<Book>,
        settings: BookshelfSettings
    ): List<BookshelfDisplayItem> {
        return when (settings.groupBy) {
            BookshelfGroupBy.None -> books.map { BookshelfDisplayItem.SingleBook(it) }
            BookshelfGroupBy.Author -> {
                val (withAuthor, noAuthor) = books.partition { !it.author.isNullOrBlank() }
                val groups = withAuthor.groupBy { it.author!!.trim() }.map { (author, groupBooks) ->
                    BookGroup(
                        type = BookshelfGroupBy.Author,
                        name = author,
                        books = groupBooks
                    )
                }
                val sortedGroups = sortBookGroups(groups, settings)
                sortedGroups.map { BookshelfDisplayItem.Group(it) } + noAuthor.map { BookshelfDisplayItem.SingleBook(it) }
            }
            BookshelfGroupBy.Series -> {
                val (withSeries, noSeries) = books.partition { !it.series.isNullOrBlank() }
                val groups = withSeries.groupBy { it.series!!.trim() }.map { (series, groupBooks) ->
                    val sortedSeriesBooks = groupBooks.sortedWith(
                        compareBy<Book, Float?>(nullsLast()) { it.seriesPosition }
                            .thenBy { it.createdAt }
                    )
                    BookGroup(
                        type = BookshelfGroupBy.Series,
                        name = series,
                        books = sortedSeriesBooks
                    )
                }
                val sortedGroups = sortBookGroups(groups, settings)
                sortedGroups.map { BookshelfDisplayItem.Group(it) } + noSeries.map { BookshelfDisplayItem.SingleBook(it) }
            }
            BookshelfGroupBy.Directory -> {
                val (withDir, noDir) = books.partition { !it.extractOriginalDirectoryName().isNullOrBlank() }
                val groups = withDir.groupBy { it.extractOriginalDirectoryName()!!.trim() }.map { (dir, groupBooks) ->
                    BookGroup(
                        type = BookshelfGroupBy.Directory,
                        name = dir,
                        books = groupBooks
                    )
                }
                val sortedGroups = sortBookGroups(groups, settings)
                sortedGroups.map { BookshelfDisplayItem.Group(it) } + noDir.map { BookshelfDisplayItem.SingleBook(it) }
            }
        }
    }

    private fun sortBookGroups(
        groups: List<BookGroup>,
        settings: BookshelfSettings
    ): List<BookGroup> {
        val comparator: Comparator<BookGroup> = when (settings.sortBy) {
            BookshelfSortBy.Title -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            BookshelfSortBy.Author -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.books.firstOrNull()?.author.orEmpty() }
            BookshelfSortBy.Series -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            BookshelfSortBy.DateAdded -> compareBy { it.books.maxOfOrNull { b -> b.createdAt } ?: 0L }
            BookshelfSortBy.PublishDate -> compareBy(nullsLast()) { it.books.maxOfOrNull { b -> b.publishDate.orEmpty() } }
        }
        return if (settings.sortOrder == BookshelfSortOrder.Descending) {
            groups.sortedWith(comparator.reversed())
        } else {
            groups.sortedWith(comparator)
        }
    }

    val uiState: StateFlow<BookshelfUiState> = combine(
        _snapshot,
        readingProgressMap,
        _isRefreshing,
        _activeGroupKey,
        combine(_searchQuery, _searchFilter) { query, filter -> query to filter }
    ) { snap, progressMap, refreshing, activeGroup, (query, filter) ->
        BookshelfUiState(
            books = snap.books,
            displayItems = snap.displayItems,
            readingProgressMap = progressMap,
            selectedCategory = snap.selectedCategory,
            allCategories = snap.allCategories,
            categoryBookCounts = snap.categoryBookCounts,
            roomCategories = snap.roomCategories,
            settings = snap.settings,
            isInitialDataLoaded = snap.isInitialDataLoaded,
            isRefreshing = refreshing,
            activeGroupKey = activeGroup,
            searchQuery = query,
            searchFilter = filter,
            totalBookCount = snap.totalBookCount
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = BookshelfUiState()
    )

    private val _refreshSummary = MutableSharedFlow<BookshelfRefreshSummary>(extraBufferCapacity = 4)
    val refreshSummary: SharedFlow<BookshelfRefreshSummary> = _refreshSummary.asSharedFlow()

    private var launchSyncTriggered = false
    private var syncJob: Job? = null
    private var activeSyncElevatedByUser = false
    private var activeUserRefreshStartedAt = 0L

    fun refreshBookshelf() {
        if (syncJob?.isActive == true) {
            if (!activeSyncElevatedByUser) {
                activeSyncElevatedByUser = true
                activeUserRefreshStartedAt = SystemClock.elapsedRealtime()
                _isRefreshing.value = true
            }
            return
        }
        startBookshelfSync(silent = false)
    }

    private fun triggerLaunchSyncIfEnabled() {
        viewModelScope.launch {
            val mgmtSettings = bookManagementStore.settingsFlow.first()
            if (mgmtSettings.autoSyncOnLaunch && syncJob?.isActive != true) {
                startBookshelfSync(silent = true)
            }
        }
    }

    /**
     * 书架状态同步总调度（手动下拉与启动后台同步共用），严格执行两阶段串行屏障：
     * 阶段一仅对存量书籍做本地物理探针巡检与原位自愈（不自动导入目录新书）；
     * 阶段二按配置决定是否拉取并合并云端快照。
     */
    private fun startBookshelfSync(silent: Boolean) {
        activeSyncElevatedByUser = !silent
        activeUserRefreshStartedAt = if (silent) 0L else SystemClock.elapsedRealtime()
        if (!silent) {
            _isRefreshing.value = true
        }

        syncJob = viewModelScope.launch {
            try {
                val currentMgmtSettings = bookManagementStore.settingsFlow.first()

                val inspection = try {
                    bookLibraryService.inspectAndHealAllBooks()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    BookshelfInspectionResult()
                }

                val cloudSyncOutcome = try {
                    if (currentMgmtSettings.syncCloudOnRefresh) {
                        val syncResult = cloudSyncRepository.pullActive()
                        syncResult.fold(
                            onSuccess = { content ->
                                if (content.isNullOrBlank()) CloudSyncOutcome.Skipped else CloudSyncOutcome.Success
                            },
                            onFailure = { error -> CloudSyncOutcome.Failed(error.message) }
                        )
                    } else {
                        CloudSyncOutcome.Skipped
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    CloudSyncOutcome.Failed(e.message)
                }

                val isSilent = !activeSyncElevatedByUser
                val summary = BookshelfRefreshSummary(
                    inspection = inspection,
                    cloudSyncOutcome = cloudSyncOutcome,
                    silent = isSilent
                )

                if (!isSilent) {
                    awaitMinimumRefreshVisible(activeUserRefreshStartedAt)
                    _refreshSummary.emit(summary)
                } else if (summary.inspection.missingCount > 0 || summary.cloudSyncOutcome is CloudSyncOutcome.Failed) {
                    _refreshSummary.emit(summary)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val isSilent = !activeSyncElevatedByUser
                if (!isSilent) {
                    awaitMinimumRefreshVisible(activeUserRefreshStartedAt)
                }
                _refreshSummary.emit(
                    BookshelfRefreshSummary(
                        cloudSyncOutcome = CloudSyncOutcome.Failed(e.message),
                        silent = isSilent
                    )
                )
            } finally {
                activeSyncElevatedByUser = false
                _isRefreshing.value = false
            }
        }
    }

    /**
     * 无变化时刷新会瞬间完成，指示器来不及展开便回弹。此处保证刷新指示器的最短可见窗口，
     * 使“已完成检查”的状态可被用户感知；实际耗时超过窗口时不做任何额外等待。
     */
    private suspend fun awaitMinimumRefreshVisible(startedAt: Long) {
        val remaining = REFRESH_MIN_VISIBLE_MS - (SystemClock.elapsedRealtime() - startedAt)
        if (remaining > 0) delay(remaining)
    }

    fun selectCategory(category: BookshelfCategory) {
        _activeGroupKey.value = null
        val targetId = (category as? BookshelfCategory.Custom)?.id
        viewModelScope.launch {
            categoryRepository.setSelectedCategoryId(targetId)
        }
    }

    /**
     * 更新书架视图分组模式。
     */
    fun setGroupBy(groupBy: BookshelfGroupBy) {
        _activeGroupKey.value = null
        viewModelScope.launch {
            settingsStore.updateGroupBy(groupBy)
        }
    }

    /**
     * 更新书架排序依据维度。
     */
    fun setSortBy(sortBy: BookshelfSortBy) {
        viewModelScope.launch {
            settingsStore.updateSortBy(sortBy)
        }
    }

    /**
     * 更新书架排序顺逆方向。
     */
    fun setSortOrder(order: BookshelfSortOrder) {
        viewModelScope.launch {
            settingsStore.updateSortOrder(order)
        }
    }

    /**
     * 更新网格模式下列数布局。
     */
    fun setGridColumns(columns: Int) {
        viewModelScope.launch {
            settingsStore.updateGridColumns(columns)
        }
    }

    fun addCategory(
        categoryName: String,
        autoRule: CategoryAutoRule? = null,
        applyToExistingBooks: Boolean = false,
        selectAfterCreate: Boolean = true
    ) {
        val sanitized = Category.sanitizeName(categoryName)
        if (sanitized.isEmpty()) return
        if (selectAfterCreate) {
            _activeGroupKey.value = null
        }
        viewModelScope.launch {
            categoryRepository.createCategory(
                name = sanitized,
                autoRule = autoRule,
                applyToExistingBooks = applyToExistingBooks,
                selectAfterCreate = selectAfterCreate
            )
        }
    }

    /**
     * 根据主键 ID 删除单本书籍实体及关联沙盒存储。
     */
    fun deleteBook(bookId: Long) {
        viewModelScope.launch {
            bookRepository.deleteBook(bookId)
        }
    }

    /**
     * 响应式获取单本书籍关联的分类列表数据流。
     */
    fun getCategoriesForBook(bookId: Long): Flow<List<Category>> {
        return categoryRepository.getCategoriesForBook(bookId)
    }

    /**
     * 设置单本书籍关联的分类列表（全量覆写）。
     */
    fun setBookCategories(bookId: Long, categoryIds: List<Long>) {
        viewModelScope.launch {
            categoryRepository.setBookCategories(bookId, categoryIds)
        }
    }

    /**
     * 批量删除书籍。
     */
    fun deleteBooks(bookIds: Set<Long>) {
        if (bookIds.isEmpty()) return
        viewModelScope.launch {
            bookRepository.deleteBooks(bookIds)
        }
    }

    /**
     * 批量设置多本书籍的分类关联（全量覆写每本书的关联分类）。
     */
    fun setBooksCategories(bookIds: Set<Long>, categoryIds: List<Long>) {
        if (bookIds.isEmpty()) return
        viewModelScope.launch {
            categoryRepository.setBooksCategories(bookIds, categoryIds)
        }
    }

    private data class SearchCriteria(
        val selectedCategoryId: Long?,
        val query: String,
        val filter: BookshelfSearchFilter,
        val progressSnapshot: Map<Long, ReadingProgress>
    )

    private data class SearchBarSnapshotSlice(
        val suggestions: List<BookshelfSearchSuggestion>,
        val availableFormats: List<BookFormat>,
        val hasCloudBooks: Boolean,
        val matchedCount: Int
    )

    private data class BookshelfSnapshot(
        val books: List<Book> = emptyList(),
        val displayItems: List<BookshelfDisplayItem> = emptyList(),
        val categoryBookCounts: Map<String, Int> = emptyMap(),
        val totalBookCount: Int = 0,
        val roomCategories: List<Category> = emptyList(),
        val allCategories: List<BookshelfCategory> = BookshelfCategory.BUILT_IN,
        val selectedCategory: BookshelfCategory = BookshelfCategory.All,
        val settings: BookshelfSettings = BookshelfSettings.DEFAULT,
        val isInitialDataLoaded: Boolean = false,
        val availableFormats: List<BookFormat> = emptyList(),
        val hasCloudBooks: Boolean = false,
        val searchSuggestions: List<BookshelfSearchSuggestion> = emptyList()
    )

    private companion object {
        const val REFRESH_MIN_VISIBLE_MS = 600L
    }
}
