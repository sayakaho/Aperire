package com.dollchestra.aperire.ui.library

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.book.Book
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
import com.dollchestra.aperire.domain.library.ReadingHistoryEntry
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.ui.components.preloadAvatarBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 书架视图状态。
 */
data class BookshelfUiState(
    val books: List<Book> = emptyList(),
    val readingProgressMap: Map<Long, ReadingProgress> = emptyMap(),
    val isImporting: Boolean = false,
    val importConfirmState: ImportConfirmUiState? = null,
    val selectedCategory: BookshelfCategory = BookshelfCategory.All,
    val allCategories: List<BookshelfCategory> = BookshelfCategory.BUILT_IN,
    val categoryBookCounts: Map<String, Int> = emptyMap(),
    val roomCategories: List<Category> = emptyList(),
    val settings: BookshelfSettings = BookshelfSettings(),
    val isInitialDataLoaded: Boolean = false,
    val isRefreshing: Boolean = false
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

    private val _categoryBookCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val categoryBookCounts: StateFlow<Map<String, Int>> = _categoryBookCounts.asStateFlow()

    /** 点击瞬间即生效的分类选择，待 DataStore 回写并读回一致值后清除 */
    private val pendingCategory = MutableStateFlow<BookshelfCategory?>(null)

    val selectedCategory: StateFlow<BookshelfCategory> =
        combine(settingsStore.selectedCategoryFlow, pendingCategory) { stored, pending ->
            // 在同一收集器内清理，保证 pending 的移除与 stored 的观测来自同一次发射
            if (pending != null && pending == stored) pendingCategory.value = null
            pending ?: stored
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = BookshelfCategory.All
        )

    init {
        viewModelScope.launch {
            googleProfile.collect { profile ->
                preloadAvatarBitmap(getApplication(), profile.profilePictureUri)
            }
        }
        viewModelScope.launch {
            // 同步 DataStore 自定义分类到 Room 数据库
            settingsStore.customCategoriesFlow.collect { customCats ->
                categoryRepository.syncCategoriesFromDataStore(customCats.map { it.name })
            }
        }
        viewModelScope.launch {
            // 响应式监听全量书籍与分类过滤设置（统一依用户排序规则产出，避免阶段性排序冲突导致的列表锚点滚动跳跃）
            combine(
                bookRepository.getAllBooks(),
                categoryRepository.getAllCategories(),
                categoryRepository.observeCategoryBookIdMap(),
                selectedCategory,
                settingsStore.settingsFlow
            ) { allBooks, categories, categoryBookMap, selectedCat, currentSettings ->
                val fullList = filterAndSortBooks(allBooks, categories, categoryBookMap, selectedCat, currentSettings)
                val counts = calculateCategoryBookCounts(allBooks, categories, categoryBookMap, currentSettings.customCategories)
                fullList to counts
            }.collect { (fullList, counts) ->
                _books.value = fullList
                _categoryBookCounts.value = counts
                _isInitialDataLoaded.value = true
            }
        }
    }

    val settings: StateFlow<BookshelfSettings> = settingsStore.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = BookshelfSettings()
    )

    val customCategories: StateFlow<List<BookshelfCategory.Custom>> = settingsStore.customCategoriesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val allCategories: StateFlow<List<BookshelfCategory>> = settingsStore.customCategoriesFlow.map { custom ->
        BookshelfCategory.BUILT_IN + custom
    }.stateIn(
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

    val readingHistory: StateFlow<List<ReadingHistoryEntry>> = bookRepository.observeReadingHistory().stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    private fun filterAndSortBooks(
        allBooks: List<Book>,
        categories: List<Category>,
        categoryBookMap: Map<Long, Set<Long>>,
        selectedCat: BookshelfCategory,
        currentSettings: BookshelfSettings
    ): List<Book> {
        val filteredBooks = when (selectedCat) {
            is BookshelfCategory.All -> allBooks
            is BookshelfCategory.Author -> allBooks.filter { !it.author.isNullOrBlank() }
            is BookshelfCategory.Series -> allBooks.filter { !it.series.isNullOrBlank() }
            is BookshelfCategory.Custom -> {
                val category = categories.find { it.name == selectedCat.name }
                if (category == null) {
                    emptyList()
                } else {
                    val bookIds = categoryBookMap[category.id].orEmpty()
                    allBooks.filter { it.id in bookIds }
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
        allBooks: List<Book>,
        categories: List<Category>,
        categoryBookMap: Map<Long, Set<Long>>,
        customCategories: List<String>
    ): Map<String, Int> {
        val counts = mutableMapOf(
            BookshelfCategory.All.key to allBooks.size,
            BookshelfCategory.Author.key to allBooks.count { !it.author.isNullOrBlank() },
            BookshelfCategory.Series.key to allBooks.count { !it.series.isNullOrBlank() }
        )
        val categoryIdByName = categories.associate { it.name to it.id }
        for (customName in customCategories) {
            val trimmed = customName.trim()
            if (trimmed.isEmpty()) continue
            val key = BookshelfCategory.Custom(trimmed).key
            val categoryId = categoryIdByName[trimmed]
            counts[key] = if (categoryId != null) categoryBookMap[categoryId]?.size ?: 0 else 0
        }
        return counts
    }

    val readingProgressMap: StateFlow<Map<Long, ReadingProgress>> = bookRepository.getAllProgress().stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyMap()
    )

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _importConfirmState = MutableStateFlow<ImportConfirmUiState?>(null)
    val importConfirmState: StateFlow<ImportConfirmUiState?> = _importConfirmState.asStateFlow()

    val uiState: StateFlow<BookshelfUiState> = combine(
        combine(books, readingProgressMap, isImporting, importConfirmState) { b, rp, imp, conf ->
            listOf(b, rp, imp, conf)
        },
        combine(selectedCategory, allCategories, categoryBookCounts, roomCategories) { sc, ac, cbc, rc ->
            listOf(sc, ac, cbc, rc)
        },
        combine(settings, isInitialDataLoaded, isRefreshing) { st, init, ref ->
            listOf(st, init, ref)
        }
    ) { p1, p2, p3 ->
        @Suppress("UNCHECKED_CAST")
        BookshelfUiState(
            books = p1[0] as List<Book>,
            readingProgressMap = p1[1] as Map<Long, ReadingProgress>,
            isImporting = p1[2] as Boolean,
            importConfirmState = p1[3] as ImportConfirmUiState?,
            selectedCategory = p2[0] as BookshelfCategory,
            allCategories = p2[1] as List<BookshelfCategory>,
            categoryBookCounts = p2[2] as Map<String, Int>,
            roomCategories = p2[3] as List<Category>,
            settings = p3[0] as BookshelfSettings,
            isInitialDataLoaded = p3[1] as Boolean,
            isRefreshing = p3[2] as Boolean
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
     * 下拉刷新总调度入口
     *
     * 协调执行三级任务管道：
     * T1: 存量图书物理探针巡检与原位自愈（基础必选）
     * T2: 配置目录增量扫描与新书自动入库（可选项，由 refreshAutoScan 控制）
     * T3: 云端同步拉取快照并合并阅读进度（可选项，由 refreshCloudSync 控制）
     */
    fun refreshBookshelf() {
        if (_isRefreshing.value || _isImporting.value || refreshJob?.isActive == true) return

        refreshJob = viewModelScope.launch {
            _isRefreshing.value = true
            val startedAt = SystemClock.elapsedRealtime()
            try {
                val currentBookshelfSettings = settingsStore.settingsFlow.first()
                val currentMgmtSettings = bookManagementStore.settingsFlow.first()

                val summary = coroutineScope {
                    // 并发调度 T3（网络 I/O 与本地磁盘探针并发执行，大幅缩减总挂起耗时）
                    val cloudDeferred = async {
                        try {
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
                    }

                    // ===== T1: 基础必选（存量图书物理探针巡检与原位自愈） =====
                    val inspection = runCatching {
                        bookLibraryService.inspectAndHealAllBooks()
                    }.getOrDefault(BookshelfInspectionResult())

                    // ===== T2: 可选项（配置目录增量扫描与新书自动入库） =====
                    var importedCount = 0
                    if (currentBookshelfSettings.refreshAutoScan && currentMgmtSettings.scanDirectories.isNotEmpty()) {
                        runCatching {
                            importedCount = bookLibraryService.scanAndImport(currentMgmtSettings)
                            if (importedCount > 0) {
                                bookManagementStore.updateLastScanTimestamp(System.currentTimeMillis())
                            }
                        }
                    }

                    BookshelfRefreshSummary(
                        inspection = inspection,
                        importedCount = importedCount,
                        cloudSyncOutcome = cloudDeferred.await()
                    )
                }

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

    private var scanJob: Job? = null

    /**
     * 关闭或取消图书导入确认面板，终止正在进行的后台目录扫描。
     */
    fun dismissImportConfirm() {
        scanJob?.cancel()
        scanJob = null
        _importConfirmState.value = null
    }

    /**
     * 切换当前选中的书架分类视图。
     */
    fun selectCategory(category: BookshelfCategory) {
        pendingCategory.value = category
        viewModelScope.launch {
            settingsStore.selectCategory(category)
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
    fun addCategory(categoryName: String) {
        val trimmed = categoryName.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            categoryRepository.getOrCreateCategory(trimmed)
            settingsStore.addCategory(trimmed)
        }
    }

    /**
     * 为待导入弹窗快捷添加新分类并异步回传其主键 ID。
     */
    fun createCategoryForImport(name: String, onCreated: (Long) -> Unit) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val category = categoryRepository.getOrCreateCategory(trimmed)
            settingsStore.addCategory(trimmed)
            onCreated(category.id)
        }
    }

    /**
     * 导入单本图书文件并持久化入库。
     */
    fun importBook(uri: Uri, fileName: String, category: BookshelfCategory? = null, onSuccess: (Long) -> Unit) {
        viewModelScope.launch {
            _isImporting.value = true
            try {
                if (uri.scheme == "content") {
                    try {
                        getApplication<Application>().contentResolver.takePersistableUriPermission(
                            uri,
                            android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    } catch (_: SecurityException) {}
                }
                val activeCategory = category ?: selectedCategory.value
                val categoryName = if (activeCategory is BookshelfCategory.Custom) activeCategory.name else null
                val bookId = bookLibraryService.importBook(uri, fileName, categoryName, sourceUri = uri.toString(), isReference = true)
                onSuccess(bookId)
            } finally {
                _isImporting.value = false
            }
        }
    }

    /**
     * 准备从系统文件选择器导入所选文件列表，弹出确认面板或执行单文件极速直入。
     */
    fun prepareImportFromFiles(
        items: List<Triple<Uri, String, Long>>,
        defaultGroupTitle: String,
        onSingleFileFastTrack: (Long) -> Unit
    ) {
        if (items.isEmpty()) return
        items.forEach { (uri, _, _) ->
            if (uri.scheme == "content") {
                try {
                    getApplication<Application>().contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: SecurityException) {}
            }
        }
        viewModelScope.launch {
            val mgmtSettings = bookManagementStore.settingsFlow.first()
            val currentSheetState = _importConfirmState.value
            val isSingle = items.size == 1
            if (currentSheetState == null && isSingle && mgmtSettings.singleFileDirectImport) {
                val (uri, fileName, _) = items.first()
                importBook(uri, fileName) { newBookId ->
                    onSingleFileFastTrack(newBookId)
                }
                return@launch
            }

            _isImporting.value = true
            try {
                val existing = bookLibraryService.getExistingBookFingerprints()
                val candidateBooks = items.map { (uri, name, size) ->
                    val isExisting = existing.matches(uri.toString(), name, size)
                    ImportCandidateBook(
                        uriString = uri.toString(),
                        name = name,
                        size = size,
                        isAlreadyInBookshelf = isExisting
                    )
                }

                if (currentSheetState != null) {
                    val existingUris = currentSheetState.manualPickedBooks.map { it.uriString }.toSet()
                    val newCandidates = candidateBooks.filter { it.uriString !in existingUris }
                    _importConfirmState.value = currentSheetState.copy(
                        manualPickedBooks = newCandidates + currentSheetState.manualPickedBooks,
                        isScanning = false
                    )
                } else {
                    val currentActiveCat = selectedCategory.value
                    val initialCatIds = mutableSetOf<Long>()
                    if (currentActiveCat is BookshelfCategory.Custom) {
                        val matchingCat = roomCategories.value.firstOrNull { it.name == currentActiveCat.name }
                        if (matchingCat != null) {
                            initialCatIds.add(matchingCat.id)
                        }
                    }

                    _importConfirmState.value = ImportConfirmUiState(
                        manualPickedBooks = candidateBooks,
                        standaloneBooks = emptyList(),
                        groups = emptyList(),
                        initialSelectedCategoryIds = initialCatIds,
                        isSingleFileSource = isSingle
                    )
                }
            } finally {
                _isImporting.value = false
            }
        }
    }

    /**
     * 准备从配置目录扫描并构建候选书籍列表，随后弹出确认底栏。
     */
    fun prepareImportFromDirectory(
        onNoDirectories: () -> Unit = {},
        onPermissionRevoked: () -> Unit = {},
        onNoFilesFound: () -> Unit = {}
    ) {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val currentActiveCat = selectedCategory.value
            val initialCatIds = mutableSetOf<Long>()
            if (currentActiveCat is BookshelfCategory.Custom) {
                val matchingCat = roomCategories.value.firstOrNull { it.name == currentActiveCat.name }
                if (matchingCat != null) {
                    initialCatIds.add(matchingCat.id)
                }
            }

            val currentManualPicked = _importConfirmState.value?.manualPickedBooks ?: emptyList()
            val mgmtSettings = bookManagementStore.settingsFlow.first()
            if (mgmtSettings.scanDirectories.isEmpty()) {
                _importConfirmState.value = ImportConfirmUiState(
                    isScanning = false,
                    hasNoDirectories = true,
                    manualPickedBooks = currentManualPicked,
                    initialSelectedCategoryIds = initialCatIds
                )
                return@launch
            }

            // 立即弹出底栏并进入扫描状态（不设置 _isImporting，避免触发外层全屏遮罩）
            _importConfirmState.value = ImportConfirmUiState(
                isScanning = true,
                manualPickedBooks = currentManualPicked,
                initialSelectedCategoryIds = initialCatIds
            )

            try {
                val scanned = try {
                    bookLibraryService.scanCandidateFiles(mgmtSettings) { count, _ ->
                        _importConfirmState.update { current ->
                            current?.copy(scannedCount = count)
                        }
                    }
                } catch (e: SecurityException) {
                    _importConfirmState.value = null
                    onPermissionRevoked()
                    return@launch
                }

                if (scanned.isEmpty()) {
                    val currentManualPicked = _importConfirmState.value?.manualPickedBooks ?: emptyList()
                    _importConfirmState.value = ImportConfirmUiState(
                        isScanning = false,
                        manualPickedBooks = currentManualPicked,
                        standaloneBooks = emptyList(),
                        groups = emptyList(),
                        initialSelectedCategoryIds = initialCatIds
                    )
                    return@launch
                }

                val existing = bookLibraryService.getExistingBookFingerprints()
                val standaloneFiles = scanned.filter { it.directoryName.isEmpty() }
                val subfolderFiles = scanned.filter { it.directoryName.isNotEmpty() }

                val standaloneBooks = standaloneFiles.map { file ->
                    val isExisting = existing.matches(file.uri.toString(), file.name, file.size)
                    ImportCandidateBook(
                        uriString = file.uri.toString(),
                        name = file.name,
                        size = file.size,
                        isAlreadyInBookshelf = isExisting
                    )
                }

                val groupsMap = subfolderFiles.groupBy { it.directoryName }
                val groups = groupsMap.map { (dirName, files) ->
                    val books = files.map { file ->
                        val isExisting = existing.matches(file.uri.toString(), file.name, file.size)
                        ImportCandidateBook(
                            uriString = file.uri.toString(),
                            name = file.name,
                            size = file.size,
                            isAlreadyInBookshelf = isExisting
                        )
                    }
                    ImportCandidateGroup(directoryName = dirName, books = books)
                }

                val currentActiveCat = selectedCategory.value
                val initialCatIds = mutableSetOf<Long>()
                if (currentActiveCat is BookshelfCategory.Custom) {
                    val matchingCat = roomCategories.value.firstOrNull { it.name == currentActiveCat.name }
                    if (matchingCat != null) {
                        initialCatIds.add(matchingCat.id)
                    }
                }

                val currentManualPicked = _importConfirmState.value?.manualPickedBooks ?: emptyList()
                _importConfirmState.value = ImportConfirmUiState(
                    isScanning = false,
                    manualPickedBooks = currentManualPicked,
                    standaloneBooks = standaloneBooks,
                    groups = groups,
                    initialSelectedCategoryIds = initialCatIds,
                    isSingleFileSource = false
                )
                bookManagementStore.updateLastScanTimestamp(System.currentTimeMillis())
            } catch (e: CancellationException) {
                // 扫描被用户主动取消
                throw e
            }
        }
    }

    /**
     * 确认导入选中的书籍与分类。
     */
    fun executeConfirmedImport(
        selectedBooks: List<Pair<Uri, String>>,
        categoryIds: List<Long>,
        onCompleted: (Int) -> Unit
    ) {
        if (selectedBooks.isEmpty()) {
            _importConfirmState.value = null
            return
        }
        selectedBooks.forEach { (uri, _) ->
            if (uri.scheme == "content") {
                try {
                    getApplication<Application>().contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: SecurityException) {}
            }
        }
        viewModelScope.launch {
            _isImporting.value = true
            try {
                val importedIds = bookLibraryService.importBooksWithCategories(selectedBooks, categoryIds, isReference = true)
                _importConfirmState.value = null
                onCompleted(importedIds.size)
            } finally {
                _isImporting.value = false
            }
        }
    }

    /**
     * 批量导入图书文件并直接入库。
     */
    fun importMultipleBooks(
        items: List<Pair<Uri, String>>,
        category: BookshelfCategory? = null,
        onCompleted: (Int) -> Unit = {}
    ) {
        if (items.isEmpty()) return
        items.forEach { (uri, _) ->
            if (uri.scheme == "content") {
                try {
                    getApplication<Application>().contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: SecurityException) {}
            }
        }
        viewModelScope.launch {
            _isImporting.value = true
            try {
                val activeCategory = category ?: selectedCategory.value
                val categoryName = if (activeCategory is BookshelfCategory.Custom) activeCategory.name else null
                val importedIds = bookLibraryService.importBooks(items, categoryName, isReference = true)
                onCompleted(importedIds.size)
            } finally {
                _isImporting.value = false
            }
        }
    }

    /**
     * 根据书籍管理设置中的目录与规则执行全量扫描与入库。
     */
    fun scanAndImportFromConfiguredDirectories(
        onResult: (hasDirectories: Boolean, importedCount: Int) -> Unit
    ) {
        viewModelScope.launch {
            val mgmtSettings = bookManagementStore.settingsFlow.first()
            if (mgmtSettings.scanDirectories.isEmpty()) {
                onResult(false, 0)
                return@launch
            }
            _isImporting.value = true
            try {
                val count = try {
                    bookLibraryService.scanAndImport(mgmtSettings)
                } catch (e: SecurityException) {
                    onResult(false, 0)
                    return@launch
                }
                bookManagementStore.updateLastScanTimestamp(System.currentTimeMillis())
                onResult(true, count)
            } finally {
                _isImporting.value = false
            }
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

    private companion object {
        const val REFRESH_MIN_VISIBLE_MS = 600L
    }
}
