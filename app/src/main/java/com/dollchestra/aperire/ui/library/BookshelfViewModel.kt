package com.dollchestra.aperire.ui.library

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.library.BookGroup
import com.dollchestra.aperire.domain.library.BookshelfDisplayItem
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import com.dollchestra.aperire.domain.system.WebDavConfig
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfInspectionResult
import com.dollchestra.aperire.domain.library.BookshelfRefreshSummary
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CloudSyncOutcome
import com.dollchestra.aperire.domain.library.matchesBookshelfQuery
import com.dollchestra.aperire.domain.book.extractOriginalDirectoryName
import androidx.compose.runtime.Immutable
import com.dollchestra.aperire.ui.designsystem.kit.preloadAvatarBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class ActiveGroupKey(
    val type: BookshelfGroupBy,
    val name: String
)

internal data class PendingCategorySelection(
    val category: BookshelfCategory,
    val epoch: Long
)

/**
 * 以单调代际与超时屏障协调分类切换的乐观覆盖态，防止存储层延迟或规范化差异导致状态永久劫持。
 */
internal class CategorySelectionCoordinator(
    private val scope: CoroutineScope,
    private val storedCategoryFlow: Flow<BookshelfCategory>,
    private val persistCategory: suspend (BookshelfCategory) -> Unit,
    private val confirmTimeoutMs: Long
) {
    private var epoch = 0L
    private var activeJob: Job? = null
    private val _pendingSelection = MutableStateFlow<PendingCategorySelection?>(null)
    val pendingSelection: StateFlow<PendingCategorySelection?> = _pendingSelection.asStateFlow()

    val selectedCategory: Flow<BookshelfCategory> =
        combine(storedCategoryFlow, _pendingSelection) { stored, pending ->
            pending?.category ?: stored
        }

    fun select(category: BookshelfCategory): Job {
        val nextEpoch = ++epoch
        _pendingSelection.value = PendingCategorySelection(category, nextEpoch)
        activeJob?.cancel()
        val job = scope.launch {
            try {
                persistCategory(category)
                withTimeoutOrNull(confirmTimeoutMs) {
                    storedCategoryFlow.first { it == category }
                }
            } finally {
                clearIfCurrentEpoch(nextEpoch)
            }
        }
        activeJob = job
        return job
    }

    fun addAndSelect(
        initialCategory: BookshelfCategory,
        createOrGet: suspend () -> BookshelfCategory
    ): Job {
        val nextEpoch = ++epoch
        _pendingSelection.value = PendingCategorySelection(initialCategory, nextEpoch)
        activeJob?.cancel()
        val job = scope.launch {
            try {
                val createdCategory = createOrGet()
                ensureActive()
                _pendingSelection.update { current ->
                    if (current?.epoch == nextEpoch) {
                        PendingCategorySelection(createdCategory, nextEpoch)
                    } else {
                        current
                    }
                }
                persistCategory(createdCategory)
                withTimeoutOrNull(confirmTimeoutMs) {
                    storedCategoryFlow.first { it == createdCategory }
                }
            } finally {
                clearIfCurrentEpoch(nextEpoch)
            }
        }
        activeJob = job
        return job
    }

    private fun clearIfCurrentEpoch(targetEpoch: Long) {
        _pendingSelection.update { current ->
            if (current?.epoch == targetEpoch) null else current
        }
    }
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
    val totalBookCount: Int = 0
)

/**
 * 书架 ViewModel，负责聚合图书、分类、阅读进度及三级刷新巡检。
 */
class BookshelfViewModel(application: Application) : AndroidViewModel(application) {

    private val bookRepository = AppDataRegistry.bookRepository(application)
    private val categoryRepository = AppDataRegistry.categoryRepository(application)
    private val bookLibraryService = AppDataRegistry.bookLibraryService(application)
    private val settingsStore = AppDataRegistry.bookshelfSettingsStore(application)
    private val bookManagementStore = AppDataRegistry.bookManagementSettingsStore(application)
    private val webDavConfigStore = AppDataRegistry.webDavConfigStore(application)
    private val googleAccountStore = AppDataRegistry.googleAccountStore(application)
    private val cloudSyncRepository = AppDataRegistry.cloudSyncRepository(application)

    val webDavConfig: StateFlow<WebDavConfig> = webDavConfigStore.configFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = WebDavConfig()
    )

    val googleProfile: StateFlow<GoogleAccountProfile> = googleAccountStore.profileFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = GoogleAccountProfile()
    )

    private val _isInitialDataLoaded = MutableStateFlow(false)
    val isInitialDataLoaded: StateFlow<Boolean> = _isInitialDataLoaded.asStateFlow()

    private val _books = MutableStateFlow<List<Book>>(emptyList())
    val books: StateFlow<List<Book>> = _books.asStateFlow()

    private val _displayItems = MutableStateFlow<List<BookshelfDisplayItem>>(emptyList())
    val displayItems: StateFlow<List<BookshelfDisplayItem>> = _displayItems.asStateFlow()

    private val _categoryBookCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val categoryBookCounts: StateFlow<Map<String, Int>> = _categoryBookCounts.asStateFlow()

    private val _totalBookCount = MutableStateFlow(0)
    val totalBookCount: StateFlow<Int> = _totalBookCount.asStateFlow()

    private val categorySelectionCoordinator = CategorySelectionCoordinator(
        scope = viewModelScope,
        storedCategoryFlow = settingsStore.selectedCategoryFlow,
        persistCategory = { settingsStore.selectCategory(it) },
        confirmTimeoutMs = CATEGORY_CONFIRM_TIMEOUT_MS
    )

    val selectedCategory: StateFlow<BookshelfCategory> =
        categorySelectionCoordinator.selectedCategory.stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = BookshelfCategory.All
        )

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    init {
        viewModelScope.launch {
            googleProfile.collect { profile ->
                preloadAvatarBitmap(getApplication(), profile.profilePictureUri)
            }
        }
        viewModelScope.launch {
            // 响应式监听全量书籍与分类过滤设置（统一依用户排序规则产出，避免阶段性排序冲突导致的列表锚点滚动跳跃）
            combine(
                bookRepository.getAllBooks(),
                categoryRepository.getAllCategories(),
                categoryRepository.observeCategoryBookIdMap(),
                combine(selectedCategory, _searchQuery) { cat, query -> cat to query.trim() },
                settingsStore.settingsState
            ) { allBooks, categories, categoryBookMap, (selectedCat, query), currentSettings ->
                val searchMatchedBooks = if (query.isEmpty()) {
                    allBooks
                } else {
                    allBooks.filter { it.matchesBookshelfQuery(query) }
                }
                val fullList = filterAndSortBooks(searchMatchedBooks, categories, categoryBookMap, selectedCat, currentSettings)
                val displayItems = buildDisplayItems(fullList, currentSettings)
                val counts = calculateCategoryBookCounts(searchMatchedBooks, categories, categoryBookMap)
                BookshelfProjection(
                    books = fullList,
                    displayItems = displayItems,
                    categoryBookCounts = counts,
                    totalBookCount = allBooks.size
                )
            }.flowOn(Dispatchers.Default).collect { projection ->
                _books.value = projection.books
                _displayItems.value = projection.displayItems
                _categoryBookCounts.value = projection.categoryBookCounts
                _totalBookCount.value = projection.totalBookCount
                _activeGroupKey.update { active ->
                    if (active == null) null
                    else {
                        val stillExists = projection.displayItems.any { item ->
                            item is BookshelfDisplayItem.Group &&
                                item.group.type == active.type &&
                                item.group.name == active.name
                        }
                        if (stillExists) active else null
                    }
                }
                _isInitialDataLoaded.value = true
            }
        }
    }

    val settings: StateFlow<BookshelfSettings> = settingsStore.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = BookshelfSettings()
    )

    val customCategories: StateFlow<List<BookshelfCategory.Custom>> = categoryRepository.getAllCategories()
        .map { categories -> categories.map { BookshelfCategory.Custom(it.name) } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = emptyList()
        )

    val allCategories: StateFlow<List<BookshelfCategory>> = categoryRepository.getAllCategories()
        .map { categories -> BookshelfCategory.BUILT_IN + categories.map { BookshelfCategory.Custom(it.name) } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = BookshelfCategory.BUILT_IN
        )

    val roomCategories: StateFlow<List<Category>> = categoryRepository.getAllCategories().stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val bookManagementSettings: StateFlow<BookManagementSettings> = bookManagementStore.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = BookManagementSettings.DEFAULT
    )

    val readingProgressMap: StateFlow<Map<Long, ReadingProgress>> = bookRepository.getAllProgress().stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyMap()
    )

    private fun filterAndSortBooks(
        books: List<Book>,
        categories: List<Category>,
        categoryBookMap: Map<Long, Set<Long>>,
        selectedCat: BookshelfCategory,
        currentSettings: BookshelfSettings
    ): List<Book> {
        val filteredBooks = when (selectedCat) {
            is BookshelfCategory.All -> books
            is BookshelfCategory.Custom -> {
                val category = categories.find { it.name == selectedCat.name }
                if (category == null) {
                    emptyList()
                } else {
                    val bookIds = categoryBookMap[category.id].orEmpty()
                    books.filter { it.id in bookIds }
                }
            }
        }

        val comparator: Comparator<Book> = when (currentSettings.sortBy) {
            BookshelfSortBy.Title -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            BookshelfSortBy.Author -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.author.orEmpty() }
            BookshelfSortBy.Series -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.series.orEmpty() }
            BookshelfSortBy.DateAdded -> compareBy { it.createdAt }
            BookshelfSortBy.PublishDate -> compareBy(nullsLast()) { it.publishDate }
        }
        return if (currentSettings.sortOrder == BookshelfSortOrder.Descending) {
            filteredBooks.sortedWith(comparator.reversed())
        } else {
            filteredBooks.sortedWith(comparator)
        }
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
            val key = BookshelfCategory.Custom(category.name).key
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
        combine(books, displayItems, readingProgressMap, totalBookCount) { b, di, rp, tbc ->
            listOf(b, di, rp, tbc)
        },
        combine(selectedCategory, allCategories, categoryBookCounts, roomCategories) { sc, ac, cbc, rc ->
            listOf(sc, ac, cbc, rc)
        },
        combine(settings, isInitialDataLoaded, isRefreshing, _activeGroupKey, _searchQuery) { st, init, ref, agk, q ->
            listOf(st, init, ref, agk, q)
        }
    ) { p1, p2, p3 ->
        @Suppress("UNCHECKED_CAST")
        BookshelfUiState(
            books = p1[0] as List<Book>,
            displayItems = p1[1] as List<BookshelfDisplayItem>,
            readingProgressMap = p1[2] as Map<Long, ReadingProgress>,
            selectedCategory = p2[0] as BookshelfCategory,
            allCategories = p2[1] as List<BookshelfCategory>,
            categoryBookCounts = p2[2] as Map<String, Int>,
            roomCategories = p2[3] as List<Category>,
            settings = p3[0] as BookshelfSettings,
            isInitialDataLoaded = p3[1] as Boolean,
            isRefreshing = p3[2] as Boolean,
            activeGroupKey = p3[3] as ActiveGroupKey?,
            searchQuery = p3[4] as String,
            totalBookCount = p1[3] as Int
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = BookshelfUiState()
    )

    private val _refreshSummary = MutableSharedFlow<BookshelfRefreshSummary>()
    val refreshSummary: SharedFlow<BookshelfRefreshSummary> = _refreshSummary.asSharedFlow()

    private var refreshJob: Job? = null

    /**
     * 下拉刷新总调度入口，严格执行两阶段串行屏障：
     * 阶段一顺序完成本地存量巡检与增量扫描入库，确保本地 fileHash 与书籍集合处于权威一致态；
     * 阶段二再拉取并合并云端快照，消除 SQLite 写锁竞争与脏基线合并风险。
     */
    fun refreshBookshelf() {
        if (_isRefreshing.value || refreshJob?.isActive == true) return

        refreshJob = viewModelScope.launch {
            _isRefreshing.value = true
            val startedAt = SystemClock.elapsedRealtime()
            try {
                val currentBookshelfSettings = settingsStore.settingsFlow.first()
                val currentMgmtSettings = bookManagementStore.settingsFlow.first()

                // 阶段一：本地存量巡检与增量扫描入库
                val inspection = try {
                    bookLibraryService.inspectAndHealAllBooks()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    BookshelfInspectionResult()
                }

                var importedCount = 0
                if (currentBookshelfSettings.refreshAutoScan && currentMgmtSettings.scanDirectories.isNotEmpty()) {
                    try {
                        importedCount = bookLibraryService.scanAndImport(currentMgmtSettings)
                        if (importedCount > 0) {
                            bookManagementStore.updateLastScanTimestamp(System.currentTimeMillis())
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    }
                }

                // 阶段二：基于一致的本地书籍基线执行云端拉取与合并
                val cloudSyncOutcome = try {
                    if (currentBookshelfSettings.refreshCloudSync) {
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

                val summary = BookshelfRefreshSummary(
                    inspection = inspection,
                    importedCount = importedCount,
                    cloudSyncOutcome = cloudSyncOutcome
                )

                awaitMinimumRefreshVisible(startedAt)
                _refreshSummary.emit(summary)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                awaitMinimumRefreshVisible(startedAt)
                _refreshSummary.emit(
                    BookshelfRefreshSummary(
                        cloudSyncOutcome = CloudSyncOutcome.Failed(e.message)
                    )
                )
            } finally {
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

    /**
     * 切换当前选中的书架分类视图。
     */
    fun selectCategory(category: BookshelfCategory) {
        _activeGroupKey.value = null
        categorySelectionCoordinator.select(category)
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

    /**
     * 新增自定义书架分类。
     */
    fun addCategory(categoryName: String, selectAfterCreate: Boolean = true) {
        val sanitized = categoryName.replace("\n", "").replace("\r", "").trim()
        if (sanitized.isEmpty()) return
        if (!selectAfterCreate) {
            viewModelScope.launch {
                categoryRepository.getOrCreateCategory(sanitized)
            }
            return
        }
        _activeGroupKey.value = null
        val newCategory = BookshelfCategory.Custom(sanitized)
        categorySelectionCoordinator.addAndSelect(initialCategory = newCategory) {
            val created = categoryRepository.getOrCreateCategory(sanitized)
            BookshelfCategory.Custom(created.name)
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

    private data class BookshelfProjection(
        val books: List<Book>,
        val displayItems: List<BookshelfDisplayItem>,
        val categoryBookCounts: Map<String, Int>,
        val totalBookCount: Int
    )

    private companion object {
        const val REFRESH_MIN_VISIBLE_MS = 600L
        const val CATEGORY_CONFIRM_TIMEOUT_MS = 1500L
    }
}
