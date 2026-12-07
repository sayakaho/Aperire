package com.dollchestra.aperire.ui.library

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.AppWarmupCoordinator
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.preferences.GroupAliasMergeSnapshot
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.extractOriginalDirectoryName
import com.dollchestra.aperire.domain.book.resolveImportOrigin
import com.dollchestra.aperire.domain.library.BookGroup
import com.dollchestra.aperire.domain.library.BookshelfDisplayItem
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfIndexLocale
import com.dollchestra.aperire.domain.library.BookshelfPinnedGroup
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfInspectionResult
import com.dollchestra.aperire.domain.library.BookshelfOriginFilter
import com.dollchestra.aperire.domain.library.BookshelfReadingStatusFilter
import com.dollchestra.aperire.domain.library.BookshelfRefreshSummary
import com.dollchestra.aperire.domain.library.BookshelfSearchEntityFilter
import com.dollchestra.aperire.domain.library.BookshelfSearchFilter
import com.dollchestra.aperire.domain.library.BookshelfSearchScope
import com.dollchestra.aperire.domain.library.BookshelfSearchSuggestion
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.domain.library.BookshelfSubGroupStyle
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.library.bookshelfBookComparator
import com.dollchestra.aperire.domain.library.resolveBookshelfIndexLocale
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import com.dollchestra.aperire.domain.library.CloudSyncOutcome
import com.dollchestra.aperire.domain.library.GroupAliasIndex
import com.dollchestra.aperire.domain.library.GroupAliasRule
import com.dollchestra.aperire.domain.library.GroupAliasScope
import com.dollchestra.aperire.domain.library.bookshelfSearchScore
import com.dollchestra.aperire.domain.library.buildBookshelfDisplayItems
import com.dollchestra.aperire.domain.library.buildBookshelfSearchSuggestions
import com.dollchestra.aperire.domain.library.buildSubGroupDisplayItems
import com.dollchestra.aperire.domain.library.matchesSearchFilter
import com.dollchestra.aperire.domain.library.resolveAvailableSearchScopes
import com.dollchestra.aperire.domain.library.resolveEffectiveCategoryBookMap
import com.dollchestra.aperire.domain.library.resolveReadingStatus
import com.dollchestra.aperire.domain.library.sanitizeSubGroupBy
import com.dollchestra.aperire.domain.library.tokenizeSearchQuery
import com.dollchestra.aperire.domain.library.withEntityFilter
import com.dollchestra.aperire.domain.library.withoutEntityFilter
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.IntSize
import com.dollchestra.aperire.ui.components.book.preloadBookCovers
import com.dollchestra.aperire.ui.components.book.resolveCoverFileHandle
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong

data class ActiveGroupKey(
    val type: BookshelfGroupBy,
    val key: String
)

data class BookshelfSearchLaunchRequest(
    val focusKeyboard: Boolean = false
)

@Immutable
data class BookshelfSearchBarState(
    val query: String = "",
    val filter: BookshelfSearchFilter = BookshelfSearchFilter.EMPTY,
    val recentQueries: List<String> = emptyList(),
    val suggestions: List<BookshelfSearchSuggestion> = emptyList(),
    val availableScopes: List<BookshelfSearchScope> = emptyList(),
    val availableFormats: List<BookFormat> = emptyList(),
    val availableOrigins: List<BookshelfOriginFilter> = emptyList(),
    val matchedCount: Int = 0
) {
    val isFiltering: Boolean
        get() = query.trim().isNotEmpty() || filter.hasFacetFilter
}

/**
 * 单个书架分类页面的渲染数据切片。
 */
@Immutable
data class BookshelfCategoryPageData(
    val books: List<Book> = emptyList(),
    val displayItems: List<BookshelfDisplayItem> = emptyList(),
    val settings: BookshelfSettings = BookshelfSettings.DEFAULT,
)

/**
 * 书架视图状态。
 */
@Immutable
data class BookshelfUiState(
    val books: List<Book> = emptyList(),
    val displayItems: List<BookshelfDisplayItem> = emptyList(),
    val categoryPages: Map<String, BookshelfCategoryPageData> = emptyMap(),
    val readingProgressMap: Map<Long, ReadingProgress> = emptyMap(),
    val uploadingBookProgressMap: Map<Long, Float?> = emptyMap(),
    val selectedCategory: BookshelfCategory = BookshelfCategory.All,
    val allCategories: List<BookshelfCategory> = BookshelfCategory.BUILT_IN,
    val categoryBookCounts: Map<String, Int> = emptyMap(),
    val roomCategories: List<Category> = emptyList(),
    val settings: BookshelfSettings = BookshelfSettings(),
    val isInitialDataLoaded: Boolean = false,
    val isRefreshing: Boolean = false,
    val activeGroupPath: List<ActiveGroupKey> = emptyList(),
    val searchQuery: String = "",
    val searchFilter: BookshelfSearchFilter = BookshelfSearchFilter.EMPTY,
    val totalBookCount: Int = 0
) {
    fun pageDataFor(category: BookshelfCategory): BookshelfCategoryPageData {
        categoryPages[category.key]?.let { return it }
        if (category.key == selectedCategory.key) {
            return BookshelfCategoryPageData(
                books = books,
                displayItems = displayItems,
                settings = settings,
            )
        }
        return BookshelfCategoryPageData(
            settings = settings.resolveForCategory(category),
        )
    }
}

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
    private val cloudTransferManager = AppDataRegistry.cloudTransferManager(application)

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

    private val _indexLocale = MutableStateFlow(resolveBookshelfIndexLocale())
    private val _pendingSelectedCategory = MutableStateFlow<PendingCategorySelection?>(null)
    private val categoryPersistMutex = Mutex()
    private val categorySelectionGeneration = AtomicLong(0L)

    fun updateIndexLocale(indexLocale: BookshelfIndexLocale) {
        if (_indexLocale.value != indexLocale) {
            _indexLocale.value = indexLocale
        }
    }

    private val _searchLaunchRequests = MutableSharedFlow<BookshelfSearchLaunchRequest>(extraBufferCapacity = 2)
    val searchLaunchRequests: SharedFlow<BookshelfSearchLaunchRequest> = _searchLaunchRequests.asSharedFlow()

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

    fun setSearchScope(scope: BookshelfSearchScope?) {
        _searchFilter.update { it.copy(scope = scope) }
    }

    fun addSearchEntityFilter(entity: BookshelfSearchEntityFilter) {
        val aliasIndex = GroupAliasIndex.build(rules = settings.value.groupAliasRules)
        _searchFilter.update { current ->
            current.withEntityFilter(
                entity = entity,
                aliasIndex = aliasIndex
            )
        }
        _searchQuery.value = ""
    }

    fun removeSearchEntityFilter(entity: BookshelfSearchEntityFilter) {
        val aliasIndex = GroupAliasIndex.build(rules = settings.value.groupAliasRules)
        _searchFilter.update { current ->
            current.withoutEntityFilter(
                entity = entity,
                aliasIndex = aliasIndex
            )
        }
    }

    /**
     * 从书籍详情等外部页面按具名元数据直跳书架搜索：复位钻取分组并切回全部分类，避免残留条件遮蔽关联书目。
     */
    fun openSearchWithEntity(entity: BookshelfSearchEntityFilter) {
        val cleaned = entity.value.trim()
        if (cleaned.isEmpty()) return
        val aliasIndex = GroupAliasIndex.build(rules = settings.value.groupAliasRules)
        _activeGroupPath.value = emptyList()
        _searchQuery.value = ""
        _searchFilter.value = BookshelfSearchFilter.EMPTY.withEntityFilter(
            entity = entity.copy(value = cleaned),
            aliasIndex = aliasIndex
        )
        if (_snapshot.value.selectedCategory != BookshelfCategory.All) {
            selectCategory(BookshelfCategory.All)
        }
        _searchLaunchRequests.tryEmit(BookshelfSearchLaunchRequest(focusKeyboard = false))
    }

    fun setReadingStatusFilter(status: BookshelfReadingStatusFilter?) {
        _searchFilter.update { it.copy(readingStatus = status) }
    }

    fun setFormatFilter(format: BookFormat?) {
        _searchFilter.update { it.copy(format = format) }
    }

    fun setOriginFilter(origin: BookshelfOriginFilter?) {
        _searchFilter.update { it.copy(origin = origin) }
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
            // 将高频翻页进度折叠为离散阅读状态，仅在跨状态边界（未读/在读/已读完）时触发书架重算。
            val booksWithStatusFlow = combine(
                bookRepository.getAllBooks(),
                readingProgressMap
            ) { allBooks, progressMap ->
                val statusMap = HashMap<Long, BookshelfReadingStatusFilter>(allBooks.size)
                for (book in allBooks) {
                    statusMap[book.id] = book.resolveReadingStatus(progressMap[book.id])
                }
                allBooks to statusMap
            }.distinctUntilChanged()

            val searchCriteriaFlow = combine(
                _searchQuery,
                _searchFilter,
                _indexLocale,
            ) { query, filter, indexLocale ->
                SearchCriteria(
                    query = query.trim(),
                    filter = filter,
                    indexLocale = indexLocale,
                )
            }.distinctUntilChanged()

            // 等待 Room 书库/分类与磁盘持久化配置全部就绪后按分类预构整份页面快照；
            // 选中分类切换与内容计算解耦，保证横向翻页期间相邻页立即可见且零重算。
            val contentSnapshotFlow = combine(
                booksWithStatusFlow,
                categoryRepository.getAllCategories(),
                categoryRepository.observeCategoryBookIdMap(),
                searchCriteriaFlow,
                settingsStore.loadedSettingsFlow
            ) { (allBooks, readingStatusMap), categories, manualCategoryBookMap, criteria, currentSettings ->
                val aliasIndex = GroupAliasIndex.build(rules = currentSettings.groupAliasRules)
                val normalizedTerms = tokenizeSearchQuery(criteria.query)
                val isSearchFiltering = normalizedTerms.isNotEmpty() || criteria.filter.hasFacetFilter

                val scoreMap = if (normalizedTerms.isNotEmpty()) HashMap<Long, Int>() else emptyMap()
                val searchMatchedBooks = if (!isSearchFiltering) {
                    allBooks
                } else {
                    allBooks.filter { book ->
                        if (!book.matchesSearchFilter(
                                filter = criteria.filter,
                                progress = null,
                                aliasIndex = aliasIndex,
                                resolvedReadingStatus = readingStatusMap[book.id]
                            )
                        ) {
                            return@filter false
                        }
                        if (normalizedTerms.isEmpty()) return@filter true
                        val score = book.bookshelfSearchScore(
                            normalizedTerms = normalizedTerms,
                            aliasIndex = aliasIndex,
                            scope = criteria.filter.scope
                        )
                        if (score > 0) {
                            (scoreMap as MutableMap<Long, Int>)[book.id] = score
                            true
                        } else {
                            false
                        }
                    }
                }

                val effectiveCategoryBookMap = resolveEffectiveCategoryBookMap(
                    books = allBooks,
                    categories = categories,
                    manualCategoryBookMap = manualCategoryBookMap,
                    readingStatusByBookId = readingStatusMap
                )

                val allCategories = BookshelfCategory.BUILT_IN + categories.map { BookshelfCategory.Custom(it.id, it.name) }
                val bucketResolver = androidBookshelfTextBucketResolver(criteria.indexLocale)
                val categoryPages = LinkedHashMap<String, BookshelfCategoryPageData>(allCategories.size)
                for (category in allCategories) {
                    val effectiveSettings = currentSettings.resolveForCategory(category)
                    val categoryBooks = filterAndSortBooks(
                        books = searchMatchedBooks,
                        categoryBookMap = effectiveCategoryBookMap,
                        selectedCat = category,
                        currentSettings = effectiveSettings,
                        relevanceScores = scoreMap,
                        indexLocale = criteria.indexLocale,
                    )
                    val categoryDisplayItems = buildBookshelfDisplayItems(
                        books = categoryBooks,
                        settings = effectiveSettings,
                        aliasIndex = aliasIndex,
                        unwrapSingleBookGroups = isSearchFiltering,
                        relevanceScores = scoreMap,
                        indexLocale = criteria.indexLocale,
                        textBucketResolver = bucketResolver,
                    )
                    categoryPages[category.key] = BookshelfCategoryPageData(
                        books = categoryBooks,
                        displayItems = categoryDisplayItems,
                        settings = effectiveSettings,
                    )
                }

                val counts = calculateCategoryBookCounts(searchMatchedBooks, categories, effectiveCategoryBookMap)
                val availableScopes = resolveAvailableSearchScopes(allBooks)
                val availableFormats = allBooks
                    .mapNotNull { BookFormat.fromExtension(it.format) }
                    .distinct()
                    .sortedBy { it.ordinal }
                val availableOrigins = allBooks
                    .map { BookshelfOriginFilter.fromImportOrigin(it.resolveImportOrigin()) }
                    .distinct()
                    .sortedBy { it.ordinal }
                val querySuggestions = if (normalizedTerms.isNotEmpty()) {
                    buildBookshelfSearchSuggestions(
                        matchedBooks = searchMatchedBooks,
                        query = criteria.query,
                        aliasIndex = aliasIndex,
                        scope = criteria.filter.scope,
                        excludedEntities = criteria.filter.entities
                    )
                } else {
                    emptyList()
                }

                BookshelfContentSnapshot(
                    categoryPages = categoryPages,
                    categoryBookCounts = counts,
                    totalBookCount = allBooks.size,
                    roomCategories = categories,
                    allCategories = allCategories,
                    baseSettings = currentSettings,
                    availableScopes = availableScopes,
                    availableFormats = availableFormats,
                    availableOrigins = availableOrigins,
                    querySuggestions = querySuggestions,
                    aliasIndex = aliasIndex,
                    searchFilter = criteria.filter,
                    hasNormalizedTerms = normalizedTerms.isNotEmpty(),
                )
            }.flowOn(Dispatchers.Default)

            val effectiveSelectedCategoryIdFlow = combine(
                categoryRepository.observeSelectedCategoryId(),
                _pendingSelectedCategory,
            ) { dbSelectedId, pending ->
                if (pending != null && pending.persisted && dbSelectedId == pending.targetId) {
                    _pendingSelectedCategory.compareAndSet(pending, null)
                }
                pending?.targetId ?: dbSelectedId
            }.distinctUntilChanged()

            combine(
                contentSnapshotFlow,
                effectiveSelectedCategoryIdFlow,
            ) { content, selectedCategoryId ->
                val selectedCat = if (selectedCategoryId == null) {
                    BookshelfCategory.All
                } else {
                    content.roomCategories.firstOrNull { it.id == selectedCategoryId }
                        ?.let { BookshelfCategory.Custom(it.id, it.name) }
                        ?: BookshelfCategory.All
                }
                val selectedPage = content.categoryPages[selectedCat.key]
                    ?: BookshelfCategoryPageData(
                        settings = content.baseSettings.resolveForCategory(selectedCat),
                    )
                val suggestions = when {
                    content.hasNormalizedTerms -> content.querySuggestions
                    content.searchFilter.scope != null && content.searchFilter.scope != BookshelfSearchScope.Title ->
                        buildBookshelfSearchSuggestions(
                            matchedBooks = selectedPage.books,
                            query = "",
                            aliasIndex = content.aliasIndex,
                            scope = content.searchFilter.scope,
                            excludedEntities = content.searchFilter.entities,
                        )
                    else -> emptyList()
                }
                BookshelfSnapshot(
                    books = selectedPage.books,
                    displayItems = selectedPage.displayItems,
                    categoryPages = content.categoryPages,
                    categoryBookCounts = content.categoryBookCounts,
                    totalBookCount = content.totalBookCount,
                    roomCategories = content.roomCategories,
                    allCategories = content.allCategories,
                    selectedCategory = selectedCat,
                    settings = selectedPage.settings,
                    isInitialDataLoaded = true,
                    availableScopes = content.availableScopes,
                    availableFormats = content.availableFormats,
                    availableOrigins = content.availableOrigins,
                    searchSuggestions = suggestions,
                )
            }.collect { snapshot ->
                _snapshot.value = snapshot
                _activeGroupPath.update { path ->
                    reconcileActiveGroupPath(path, snapshot)
                }
                if (!launchSyncTriggered) {
                    launchSyncTriggered = true
                    prewarmInitialCovers(snapshot.displayItems)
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
                availableScopes = snap.availableScopes,
                availableFormats = snap.availableFormats,
                availableOrigins = snap.availableOrigins,
                matchedCount = snap.books.size
            )
        }.distinctUntilChanged()
    ) { query, filter, recent, slice ->
        BookshelfSearchBarState(
            query = query,
            filter = filter,
            recentQueries = recent,
            suggestions = slice.suggestions,
            availableScopes = slice.availableScopes,
            availableFormats = slice.availableFormats,
            availableOrigins = slice.availableOrigins,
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
        relevanceScores: Map<Long, Int> = emptyMap(),
        indexLocale: BookshelfIndexLocale = resolveBookshelfIndexLocale(),
    ): List<Book> {
        val filteredBooks = when (selectedCat) {
            is BookshelfCategory.All -> books
            is BookshelfCategory.Custom -> {
                val bookIds = categoryBookMap[selectedCat.id].orEmpty()
                books.filter { it.id in bookIds }
            }
        }

        val bucketResolver = androidBookshelfTextBucketResolver(indexLocale)
        val orderedComparator = bookshelfBookComparator(
            sortBy = currentSettings.sortBy,
            sortOrder = currentSettings.sortOrder,
            indexLocale = indexLocale,
            textBucketResolver = bucketResolver,
        )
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

    private val _activeGroupPath = MutableStateFlow<List<ActiveGroupKey>>(emptyList())
    val activeGroupPath: StateFlow<List<ActiveGroupKey>> = _activeGroupPath.asStateFlow()

    fun openPrimaryGroup(group: BookGroup) {
        _activeGroupPath.value = listOf(ActiveGroupKey(group.type, group.key))
    }

    fun openSecondaryGroup(group: BookGroup) {
        _activeGroupPath.update { current ->
            val primary = current.firstOrNull() ?: return@update current
            listOf(primary, ActiveGroupKey(group.type, group.key))
        }
    }

    fun popActiveGroup() {
        _activeGroupPath.update { current ->
            if (current.isEmpty()) current else current.dropLast(1)
        }
    }

    fun clearActiveGroup() {
        _activeGroupPath.value = emptyList()
    }

    private fun reconcileActiveGroupPath(
        path: List<ActiveGroupKey>,
        snapshot: BookshelfSnapshot
    ): List<ActiveGroupKey> {
        val primaryKey = path.firstOrNull() ?: return emptyList()
        val primaryGroup = snapshot.displayItems
            .filterIsInstance<BookshelfDisplayItem.Group>()
            .firstOrNull { it.group.type == primaryKey.type && it.group.key == primaryKey.key }
            ?.group
            ?: return emptyList()

        val secondaryKey = path.getOrNull(1) ?: return listOf(primaryKey)
        if (snapshot.settings.effectiveSubGroupBy == BookshelfGroupBy.None ||
            snapshot.settings.subGroupStyle != BookshelfSubGroupStyle.Folder
        ) {
            return listOf(primaryKey)
        }

        val subItems = buildSubGroupDisplayItems(
            parentGroup = primaryGroup,
            settings = snapshot.settings,
            indexLocale = _indexLocale.value,
            textBucketResolver = androidBookshelfTextBucketResolver(_indexLocale.value),
        )
        val secondaryExists = subItems.any { item ->
            item is BookshelfDisplayItem.Group &&
                item.group.type == secondaryKey.type &&
                item.group.key == secondaryKey.key
        }
        return if (secondaryExists) listOf(primaryKey, secondaryKey) else listOf(primaryKey)
    }

    private val uploadingBookProgressMap: StateFlow<Map<Long, Float?>> = cloudTransferManager.snapshot
        .map { it.activeUploadProgressByBookId() }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = emptyMap()
        )

    val uiState: StateFlow<BookshelfUiState> = combine(
        _snapshot,
        combine(readingProgressMap, uploadingBookProgressMap) { progress, uploads -> progress to uploads },
        _isRefreshing,
        _activeGroupPath,
        combine(_searchQuery, _searchFilter) { query, filter -> query to filter }
    ) { snap, (progressMap, uploadProgressMap), refreshing, activePath, (query, filter) ->
        BookshelfUiState(
            books = snap.books,
            displayItems = snap.displayItems,
            categoryPages = snap.categoryPages,
            readingProgressMap = progressMap,
            uploadingBookProgressMap = uploadProgressMap,
            selectedCategory = snap.selectedCategory,
            allCategories = snap.allCategories,
            categoryBookCounts = snap.categoryBookCounts,
            roomCategories = snap.roomCategories,
            settings = snap.settings,
            isInitialDataLoaded = snap.isInitialDataLoaded,
            isRefreshing = refreshing,
            activeGroupPath = activePath,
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

    private fun prewarmInitialCovers(items: List<BookshelfDisplayItem>) {
        if (items.isEmpty()) return
        val appContext = getApplication<Application>()
        val singleFiles = mutableListOf<java.io.File>()
        val collageFiles = mutableListOf<java.io.File>()
        for (item in items.take(INITIAL_COVER_PREWARM_ITEM_COUNT)) {
            when (item) {
                is BookshelfDisplayItem.SingleBook -> {
                    resolveCoverFileHandle(appContext, item.book.coverPath)?.let(singleFiles::add)
                }
                is BookshelfDisplayItem.Group -> {
                    val previewBooks = item.group.books.take(4)
                    if (previewBooks.size == 1) {
                        resolveCoverFileHandle(appContext, previewBooks[0].coverPath)?.let(singleFiles::add)
                    } else {
                        previewBooks.forEach { groupBook ->
                            resolveCoverFileHandle(appContext, groupBook.coverPath)?.let(collageFiles::add)
                        }
                    }
                }
                is BookshelfDisplayItem.SectionHeader -> Unit
            }
        }
        if (singleFiles.isNotEmpty()) {
            preloadBookCovers(appContext, singleFiles, targetSizePx = null)
        }
        if (collageFiles.isNotEmpty()) {
            preloadBookCovers(appContext, collageFiles, targetSizePx = INITIAL_COLLAGE_TILE_HINT_PX)
        }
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
        _activeGroupPath.value = emptyList()
        val targetId = (category as? BookshelfCategory.Custom)?.id
        val generation = categorySelectionGeneration.incrementAndGet()
        val pending = PendingCategorySelection(targetId = targetId, generation = generation, persisted = false)
        _pendingSelectedCategory.value = pending
        viewModelScope.launch {
            categoryPersistMutex.withLock {
                // 等待锁期间已有更新的分类选择时跳过过期写入，避免旧值回写 Room 触发回弹。
                if (categorySelectionGeneration.get() != generation) return@withLock
                try {
                    categoryRepository.setSelectedCategoryId(targetId)
                    _pendingSelectedCategory.compareAndSet(pending, pending.copy(persisted = true))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _pendingSelectedCategory.compareAndSet(pending, null)
                }
            }
        }
    }

    fun setViewMode(mode: BookshelfViewMode) {
        updateActiveViewOption(
            updateGlobal = { settingsStore.updateViewMode(mode) },
            updateCategory = { it.copy(viewMode = mode) }
        )
    }

    fun setGroupBy(groupBy: BookshelfGroupBy) {
        _activeGroupPath.value = emptyList()
        updateActiveViewOption(
            updateGlobal = { settingsStore.updateGroupBy(groupBy) },
            updateCategory = {
                it.copy(
                    groupBy = groupBy,
                    subGroupBy = sanitizeSubGroupBy(groupBy, it.subGroupBy)
                )
            }
        )
    }

    fun setSubGroupBy(subGroupBy: BookshelfGroupBy) {
        _activeGroupPath.update { it.take(1) }
        updateActiveViewOption(
            updateGlobal = { settingsStore.updateSubGroupBy(subGroupBy) },
            updateCategory = {
                it.copy(subGroupBy = sanitizeSubGroupBy(it.groupBy, subGroupBy))
            }
        )
    }

    fun setSubGroupStyle(style: BookshelfSubGroupStyle) {
        if (style != BookshelfSubGroupStyle.Folder) {
            _activeGroupPath.update { it.take(1) }
        }
        updateActiveViewOption(
            updateGlobal = { settingsStore.updateSubGroupStyle(style) },
            updateCategory = { it.copy(subGroupStyle = style) }
        )
    }

    fun setSortBy(sortBy: BookshelfSortBy) {
        updateActiveViewOption(
            updateGlobal = { settingsStore.updateSortBy(sortBy) },
            updateCategory = { it.copy(sortBy = sortBy) }
        )
    }

    fun setSortOrder(order: BookshelfSortOrder) {
        updateActiveViewOption(
            updateGlobal = { settingsStore.updateSortOrder(order) },
            updateCategory = { it.copy(sortOrder = order) }
        )
    }

    fun setRememberCategoryView(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateRememberCategoryView(enabled)
        }
    }

    private fun updateActiveViewOption(
        updateGlobal: suspend () -> Unit,
        updateCategory: (com.dollchestra.aperire.domain.library.BookshelfCategoryViewConfig) -> com.dollchestra.aperire.domain.library.BookshelfCategoryViewConfig
    ) {
        val currentSnapshot = _snapshot.value
        viewModelScope.launch {
            if (currentSnapshot.settings.rememberCategoryView) {
                settingsStore.updateCategoryViewConfig(currentSnapshot.selectedCategory.key, updateCategory)
            } else {
                updateGlobal()
            }
        }
    }

    fun addCategory(
        categoryName: String,
        autoRule: CategoryAutoRule? = null,
        selectAfterCreate: Boolean = true
    ) {
        val sanitized = Category.sanitizeName(categoryName)
        if (sanitized.isEmpty()) return
        if (selectAfterCreate) {
            _activeGroupPath.value = emptyList()
            categorySelectionGeneration.incrementAndGet()
            _pendingSelectedCategory.value = null
        }
        viewModelScope.launch {
            categoryPersistMutex.withLock {
                categoryRepository.createCategory(
                    name = sanitized,
                    autoRule = autoRule,
                    selectAfterCreate = selectAfterCreate
                )
            }
        }
    }

    /**
     * 根据主键 ID 删除单本书籍实体及关联沙盒存储。
     */
    fun deleteBook(bookId: Long) {
        viewModelScope.launch {
            bookRepository.archiveBook(bookId)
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
            bookRepository.archiveBooks(bookIds)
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

    suspend fun mergeGroups(
        scope: GroupAliasScope,
        canonicalName: String,
        sourceNames: List<String>
    ): GroupAliasMergeSnapshot {
        return settingsStore.mergeGroupAliasRules(
            scope = scope,
            canonicalName = canonicalName,
            sourceNames = sourceNames
        )
    }

    fun restoreGroupAliasMergeSnapshot(snapshot: GroupAliasMergeSnapshot) {
        viewModelScope.launch {
            settingsStore.restoreGroupAliasMergeSnapshot(snapshot)
        }
    }

    fun setPinnedItems(
        bookUuids: Set<String> = emptySet(),
        groups: Set<BookshelfPinnedGroup> = emptySet(),
        pinned: Boolean
    ) {
        if (bookUuids.isEmpty() && groups.isEmpty()) return
        viewModelScope.launch {
            settingsStore.setPinnedItems(
                bookUuids = bookUuids,
                groups = groups,
                pinned = pinned
            )
        }
    }

    private data class PendingCategorySelection(
        val targetId: Long?,
        val generation: Long,
        val persisted: Boolean = false,
    )

    private data class SearchCriteria(
        val query: String,
        val filter: BookshelfSearchFilter,
        val indexLocale: BookshelfIndexLocale,
    )

    private data class BookshelfContentSnapshot(
        val categoryPages: Map<String, BookshelfCategoryPageData>,
        val categoryBookCounts: Map<String, Int>,
        val totalBookCount: Int,
        val roomCategories: List<Category>,
        val allCategories: List<BookshelfCategory>,
        val baseSettings: BookshelfSettings,
        val availableScopes: List<BookshelfSearchScope>,
        val availableFormats: List<BookFormat>,
        val availableOrigins: List<BookshelfOriginFilter>,
        val querySuggestions: List<BookshelfSearchSuggestion>,
        val aliasIndex: GroupAliasIndex,
        val searchFilter: BookshelfSearchFilter,
        val hasNormalizedTerms: Boolean,
    )

    private data class SearchBarSnapshotSlice(
        val suggestions: List<BookshelfSearchSuggestion>,
        val availableScopes: List<BookshelfSearchScope>,
        val availableFormats: List<BookFormat>,
        val availableOrigins: List<BookshelfOriginFilter>,
        val matchedCount: Int
    )

    private data class BookshelfSnapshot(
        val books: List<Book> = emptyList(),
        val displayItems: List<BookshelfDisplayItem> = emptyList(),
        val categoryPages: Map<String, BookshelfCategoryPageData> = emptyMap(),
        val categoryBookCounts: Map<String, Int> = emptyMap(),
        val totalBookCount: Int = 0,
        val roomCategories: List<Category> = emptyList(),
        val allCategories: List<BookshelfCategory> = BookshelfCategory.BUILT_IN,
        val selectedCategory: BookshelfCategory = BookshelfCategory.All,
        val settings: BookshelfSettings = BookshelfSettings.DEFAULT,
        val isInitialDataLoaded: Boolean = false,
        val availableScopes: List<BookshelfSearchScope> = emptyList(),
        val availableFormats: List<BookFormat> = emptyList(),
        val availableOrigins: List<BookshelfOriginFilter> = emptyList(),
        val searchSuggestions: List<BookshelfSearchSuggestion> = emptyList()
    )

    private companion object {
        const val REFRESH_MIN_VISIBLE_MS = 600L
        const val INITIAL_COVER_PREWARM_ITEM_COUNT = 12
        val INITIAL_COLLAGE_TILE_HINT_PX = IntSize(120, 170)
    }
}
