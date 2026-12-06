package com.dollchestra.aperire.ui.library

import android.app.Application
import android.net.Uri
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.preferences.BookshelfSettingsStore
import com.dollchestra.aperire.data.remote.transfer.CloudTransferManager
import com.dollchestra.aperire.data.remote.CoverSearchService
import com.dollchestra.aperire.data.repository.AnnotationRepository
import com.dollchestra.aperire.data.repository.BookLibraryService
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.CategoryRepository
import com.dollchestra.aperire.data.repository.PreparedShareBook
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.CoverSearchSource
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.RemoteCoverCandidate
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.domain.book.buildFullTocTree
import com.dollchestra.aperire.domain.book.extractCloudDirectoryPath
import com.dollchestra.aperire.domain.book.extractOriginalDirectoryName
import com.dollchestra.aperire.domain.book.formatFileSize
import com.dollchestra.aperire.domain.book.resolveImportOrigin
import com.dollchestra.aperire.domain.library.BookReadingHistorySummary
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import com.dollchestra.aperire.domain.library.buildBookReadingHistorySummary
import com.dollchestra.aperire.domain.library.resolveBookDetailCarouselBooks
import com.dollchestra.aperire.domain.library.resolveBookshelfIndexLocale
import com.dollchestra.aperire.domain.reader.ReaderPathMath
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.components.book.BOOK_COVER_VIRTUAL_URL
import com.dollchestra.aperire.ui.components.book.FlatTocItem
import com.dollchestra.aperire.ui.components.book.filterBookGalleryIllustrations
import com.dollchestra.aperire.ui.components.book.flattenAllNodes
import com.dollchestra.aperire.ui.reader.engine.BookSessionPool
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

sealed interface BookDetailMetadataItem {
    val labelRes: Int

    data class Text(
        override val labelRes: Int,
        val value: String,
        val isSecondary: Boolean = false
    ) : BookDetailMetadataItem

    data class Tags(
        override val labelRes: Int,
        val tags: List<String>
    ) : BookDetailMetadataItem
}

data class BookDetailFileItem(
    @get:StringRes val labelRes: Int,
    val value: String,
    val displayValue: String = value,
    @get:StringRes val valueRes: Int? = null,
    @get:PluralsRes val valuePluralRes: Int? = null,
    val pluralQuantity: Int = 0,
    val valueArgs: List<Any> = emptyList()
)

sealed interface BookDetailLoadState {
    data object Loading : BookDetailLoadState

    data class Ready(
        val book: Book,
        val metadataItems: List<BookDetailMetadataItem> = emptyList(),
        val fileItems: List<BookDetailFileItem> = emptyList(),
        val chapters: List<Chapter> = emptyList(),
        val tocTree: List<TocNode> = emptyList(),
        val flatItems: List<FlatTocItem> = emptyList(),
        val totalChapters: Int = 0,
        val progress: ReadingProgress? = null,
        val bookmarks: List<Bookmark> = emptyList(),
        val historySummary: BookReadingHistorySummary = BookReadingHistorySummary(),
        val bookCategories: List<Category> = emptyList(),
        val allCategories: List<Category> = emptyList(),
        val isUploadingToCloud: Boolean = false,
        val uploadProgress: Float? = null
    ) : BookDetailLoadState {
        val bookmarkCount: Int
            get() = bookmarks.size

        val totalReadingDurationMs: Long
            get() = historySummary.totalDurationMs

        val readingSessionCount: Int
            get() = historySummary.sessionCount

        val illustrations: List<BookIllustration>
            get() = book.illustrations

        val isFirstChapterCover: Boolean
            get() {
                val firstChapter = chapters.firstOrNull() ?: return false
                return firstChapter.isCover || book.coverPath != null
            }

        val galleryIllustrations: List<BookIllustration>
            get() = filterBookGalleryIllustrations(
                illustrations = illustrations,
                hasCover = !book.coverPath.isNullOrBlank(),
                isFirstChapterCover = isFirstChapterCover
            )
    }

    data class Error(val message: String) : BookDetailLoadState
}

data class BookExportSpec(
    val bookId: Long,
    val fileName: String,
    val mimeType: String
)

data class BookDetailUiState(
    val loadState: BookDetailLoadState = BookDetailLoadState.Loading,
    val isDescriptionExpanded: Boolean = false,
    val isBookmarksExpanded: Boolean = false,
    val isReparsing: Boolean = false
)

private data class LiveDetailSnapshot(
    val progress: ReadingProgress?,
    val bookmarks: List<Bookmark>,
    val historySummary: BookReadingHistorySummary,
    val bookCategories: List<Category>,
    val allCategories: List<Category>
)

private data class BookLiveSnapshot(
    val bookId: Long,
    val snapshot: LiveDetailSnapshot
)

private data class TocSnapshot(
    val tocTree: List<TocNode>,
    val flatItems: List<FlatTocItem>,
    val totalChapters: Int
)

private data class IoLoadedDetailData(
    val book: Book?,
    val chapters: List<Chapter>,
    val snapshot: LiveDetailSnapshot
)

private data class ProcessedDetailData(
    val metadataItems: List<BookDetailMetadataItem>,
    val fileItems: List<BookDetailFileItem>,
    val tocTree: List<TocNode>,
    val flatItems: List<FlatTocItem>,
    val totalChapters: Int
)

private val IMPORT_DATE_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern(
    "yyyy-MM-dd HH:mm:ss",
    Locale.ROOT
)

@OptIn(ExperimentalCoroutinesApi::class)
class BookDetailViewModel(
    application: Application,
    val bookId: Long,
    val bookshelfCategoryKey: String? = null,
    initialBook: Book? = null,
    initialProgress: ReadingProgress? = null,
    initialAllBooks: List<Book>? = null,
    initialReadingProgressMap: Map<Long, ReadingProgress>? = null,
    initialCategoryBookIds: Set<Long>? = null,
    private val bookRepository: BookRepository = AppDataRegistry.bookRepository(application),
    private val annotationRepository: AnnotationRepository = AppDataRegistry.annotationRepository(application),
    private val bookLibraryService: BookLibraryService = AppDataRegistry.bookLibraryService(application),
    private val categoryRepository: CategoryRepository = AppDataRegistry.categoryRepository(application),
    private val bookshelfSettingsStore: BookshelfSettingsStore = AppDataRegistry.bookshelfSettingsStore(application),
    private val coverSearchService: CoverSearchService? = AppDataRegistry.coverSearchService(application),
    private val cloudTransferManager: CloudTransferManager = AppDataRegistry.cloudTransferManager(application),
    private val ensureMetadata: suspend (Long) -> Book? = bookLibraryService::ensureBookMetadata,
    private val ensureIllustrations: suspend (Long) -> Book? = bookLibraryService::ensureBookIllustrations,
    private val reparseBookAction: suspend (Long) -> Book? = bookLibraryService::reparseBook,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : AndroidViewModel(application) {

    companion object {
        fun provideFactory(
            application: Application,
            bookId: Long,
            bookshelfCategoryKey: String? = null,
            initialBook: Book? = null,
            initialProgress: ReadingProgress? = null,
            initialAllBooks: List<Book>? = null,
            initialReadingProgressMap: Map<Long, ReadingProgress>? = null,
            initialCategoryBookIds: Set<Long>? = null,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    BookDetailViewModel(
                        application = application,
                        bookId = bookId,
                        bookshelfCategoryKey = bookshelfCategoryKey,
                        initialBook = initialBook,
                        initialProgress = initialProgress,
                        initialAllBooks = initialAllBooks,
                        initialReadingProgressMap = initialReadingProgressMap,
                        initialCategoryBookIds = initialCategoryBookIds,
                    ) as T
            }
    }

    private val _activeBookId = MutableStateFlow(bookId)
    val activeBookId: Long
        get() = _activeBookId.value

    private val loadEpoch = AtomicLong(0L)
    private var loadJob: Job? = null
    private var harvestJob: Job? = null

    private fun buildOptimisticReadyState(
        targetBookId: Long,
        book: Book,
        progressOverride: ReadingProgress? = null,
        categoriesOverride: List<Category>? = null
    ): BookDetailLoadState.Ready {
        val cachedChapters = bookRepository.peekChapters(targetBookId).orEmpty()
        val progress = progressOverride ?: bookRepository.peekProgress(targetBookId)
        val toc = buildTocSnapshot(book.tocTree, cachedChapters, book.totalChapters)
        val activeUploads = cloudTransferManager.snapshot.value.activeUploadProgressByBookId()
        return BookDetailLoadState.Ready(
            book = book,
            metadataItems = buildMetadataItems(book),
            fileItems = buildFileItems(book, cachedChapters),
            chapters = cachedChapters,
            tocTree = toc.tocTree,
            flatItems = toc.flatItems,
            totalChapters = toc.totalChapters,
            progress = progress,
            bookCategories = categoriesOverride.orEmpty(),
            isUploadingToCloud = activeUploads.containsKey(targetBookId),
            uploadProgress = activeUploads[targetBookId]
        )
    }

    private val initialSeedBook: Book? = initialBook ?: bookRepository.peekBook(bookId)
    private val initialSeedAllBooks: List<Book> = initialAllBooks ?: bookRepository.peekAllBooks()
    private val initialEffectiveSettings: BookshelfSettings =
        bookshelfSettingsStore.settingsState.value.resolveForCategoryKey(bookshelfCategoryKey)
    private val customCategoryId: Long? = BookshelfCategory.Custom.parseIdOrNull(bookshelfCategoryKey)

    private val _uiState = MutableStateFlow(
        run {
            val initialLoadState = if (initialSeedBook != null) {
                buildOptimisticReadyState(bookId, initialSeedBook, initialProgress)
            } else {
                BookDetailLoadState.Loading
            }
            BookDetailUiState(
                loadState = initialLoadState,
                isDescriptionExpanded = false,
                isBookmarksExpanded = false
            )
        }
    )
    val uiState: StateFlow<BookDetailUiState> = _uiState.asStateFlow()

    val allBooks: StateFlow<List<Book>> = bookRepository.getAllBooks()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = initialSeedAllBooks
        )

    val allReadingProgressMap: StateFlow<Map<Long, ReadingProgress>> = bookRepository.getAllProgress()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = initialReadingProgressMap.orEmpty()
        )

    private val categoryBookIdMap: StateFlow<Map<Long, Set<Long>>> = categoryRepository
        .observeCategoryBookIdMap()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyMap()
        )

    val allBookCategoriesMap: StateFlow<Map<Long, List<Category>>> = combine(
        categoryRepository.getAllCategories(),
        categoryBookIdMap,
        ::buildBookCategoriesByBookMap
    )
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyMap()
        )

    private val effectiveBookshelfSettings: StateFlow<BookshelfSettings> = bookshelfSettingsStore.settingsState
        .map { it.resolveForCategoryKey(bookshelfCategoryKey) }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = initialEffectiveSettings
        )

    private val activeCategoryBookIdsFlow = customCategoryId
        ?.let { targetCategoryId ->
            categoryBookIdMap
                .map<Map<Long, Set<Long>>, Set<Long>?> { it[targetCategoryId].orEmpty() }
                .distinctUntilChanged()
        }
        ?: flowOf(null)

    private val initialSeriesBooks: List<Book> = resolveInitialBookDetailSeriesBooks(
        anchorBook = initialSeedBook,
        allBooks = initialSeedAllBooks,
        settings = initialEffectiveSettings,
        activeBookId = bookId,
        customCategoryId = customCategoryId,
        categoryBookIds = initialCategoryBookIds,
    )

    // 锚定进入详情页时的初始 bookId 作为轮播作用域基准，避免滑动到同组中带 series 的书籍时列表突变重建 PagerState
    val seriesBooks: StateFlow<List<Book>> = combine(
        _activeBookId,
        allBooks,
        effectiveBookshelfSettings,
        activeCategoryBookIdsFlow
    ) { activeId, books, settings, categoryBookIds ->
        val anchorBook = books.firstOrNull { it.id == bookId }
            ?: (_uiState.value.loadState as? BookDetailLoadState.Ready)?.book?.takeIf { it.id == bookId }
        resolveCarouselBooksForAnchor(
            anchorBook = anchorBook,
            allBooks = books,
            settings = settings,
            activeBookId = activeId,
            categoryBookIds = categoryBookIds,
        )
    }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = initialSeriesBooks
        )

    @Volatile
    private var latestSnapshot: BookLiveSnapshot? = null

    init {
        if (bookRepository.peekBackdropBitmap(bookId) == null) {
            viewModelScope.launch {
                bookRepository.loadBackdropBitmap(bookId)
            }
        }
        loadData()
        observeLiveDetails()
        observeActiveBook()
        observeUploadState()
    }

    fun selectBook(targetBookId: Long) {
        if (targetBookId == _activeBookId.value) return
        val nextEpoch = loadEpoch.incrementAndGet()
        loadJob?.cancel()
        harvestJob?.cancel()
        latestSnapshot = null
        _activeBookId.value = targetBookId

        val optimisticBook = bookRepository.peekBook(targetBookId)
            ?: seriesBooks.value.firstOrNull { it.id == targetBookId }
            ?: allBooks.value.firstOrNull { it.id == targetBookId }
        if (optimisticBook != null) {
            _uiState.value = BookDetailUiState(
                loadState = buildOptimisticReadyState(
                    targetBookId = targetBookId,
                    book = optimisticBook,
                    categoriesOverride = allBookCategoriesMap.value[targetBookId]
                ),
                isDescriptionExpanded = false,
                isBookmarksExpanded = false
            )
        } else {
            _uiState.value = BookDetailUiState(
                loadState = BookDetailLoadState.Loading,
                isDescriptionExpanded = false,
                isBookmarksExpanded = false
            )
        }

        loadData(targetBookId = targetBookId, epoch = nextEpoch)
    }

    private fun observeActiveBook() {
        viewModelScope.launch {
            _activeBookId.flatMapLatest { targetId ->
                bookRepository.observeBook(targetId)
                    .map { book -> targetId to book }
                    .distinctUntilChanged()
            }.collect { (targetId, updatedBook) ->
                if (updatedBook != null) {
                    applyObservedBook(targetId, updatedBook)
                }
            }
        }
    }

    private suspend fun applyObservedBook(targetId: Long, updatedBook: Book) {
        if (targetId != _activeBookId.value) return
        val currentReady = _uiState.value.loadState as? BookDetailLoadState.Ready ?: return
        if (currentReady.book.id != targetId || currentReady.book == updatedBook) return

        val tocChanged = currentReady.book.tocJson != updatedBook.tocJson
        val illustrationsChanged = currentReady.book.illustrationsJson != updatedBook.illustrationsJson
        val updatedToc = if (tocChanged || illustrationsChanged) {
            withContext(Dispatchers.Default) {
                if (illustrationsChanged) {
                    updatedBook.illustrations
                }
                if (tocChanged) {
                    buildTocSnapshot(updatedBook.tocTree, currentReady.chapters, updatedBook.totalChapters)
                } else {
                    null
                }
            }
        } else {
            null
        }
        if (targetId != _activeBookId.value) return
        val latestReady = _uiState.value.loadState as? BookDetailLoadState.Ready ?: return
        if (latestReady.book.id != targetId) return

        _uiState.value = _uiState.value.copy(
            loadState = latestReady.copy(
                book = updatedBook,
                metadataItems = buildMetadataItems(updatedBook),
                fileItems = buildFileItems(updatedBook, latestReady.chapters),
                tocTree = updatedToc?.tocTree ?: latestReady.tocTree,
                flatItems = updatedToc?.flatItems ?: latestReady.flatItems,
                totalChapters = updatedToc?.totalChapters ?: latestReady.totalChapters
            )
        )
    }

    private fun observeUploadState() {
        viewModelScope.launch {
            _activeBookId.flatMapLatest { targetId ->
                cloudTransferManager.snapshot
                    .map { snapshot ->
                        val uploads = snapshot.activeUploadProgressByBookId()
                        Triple(targetId, uploads.containsKey(targetId), uploads[targetId])
                    }
                    .distinctUntilChanged()
            }.collect { (targetId, isUploading, progress) ->
                if (targetId != _activeBookId.value) return@collect
                val currentReady = _uiState.value.loadState as? BookDetailLoadState.Ready ?: return@collect
                if (currentReady.book.id != targetId) return@collect
                if (currentReady.isUploadingToCloud == isUploading && currentReady.uploadProgress == progress) {
                    return@collect
                }
                _uiState.value = _uiState.value.copy(
                    loadState = currentReady.copy(
                        isUploadingToCloud = isUploading,
                        uploadProgress = progress
                    )
                )
            }
        }
    }

    private fun observeLiveDetails() {
        viewModelScope.launch {
            _activeBookId.flatMapLatest { targetId ->
                combine(
                    bookRepository.observeProgress(targetId),
                    annotationRepository.getBookmarks(targetId),
                    bookRepository.observeReadingSessionsForBook(targetId),
                    categoryRepository.getCategoriesForBook(targetId),
                    categoryRepository.getAllCategories()
                ) { progress, bookmarks, sessions, bookCategories, allCategories ->
                    targetId to LiveDetailSnapshot(
                        progress = progress,
                        bookmarks = bookmarks,
                        historySummary = buildBookReadingHistorySummary(sessions, ZoneId.systemDefault()),
                        bookCategories = bookCategories,
                        allCategories = allCategories
                    )
                }
            }
                .flowOn(Dispatchers.Default)
                .distinctUntilChanged()
                .collect { (targetId, snapshot) ->
                    if (targetId != _activeBookId.value) return@collect
                    latestSnapshot = BookLiveSnapshot(targetId, snapshot)
                    val currentReady = _uiState.value.loadState as? BookDetailLoadState.Ready ?: return@collect
                    if (currentReady.book.id != targetId) return@collect
                    val nextReady = currentReady.withSnapshot(snapshot)
                    if (nextReady != currentReady) {
                        _uiState.value = _uiState.value.copy(loadState = nextReady)
                    }
                }
        }
    }

    fun loadData(
        targetBookId: Long = _activeBookId.value,
        epoch: Long = loadEpoch.incrementAndGet()
    ) {
        loadJob?.cancel()
        harvestJob?.cancel()
        loadJob = viewModelScope.launch {
            val currentLoadState = _uiState.value.loadState
            val isSameBookReady = currentLoadState is BookDetailLoadState.Ready &&
                currentLoadState.book.id == targetBookId
            if (!isSameBookReady) {
                _uiState.value = _uiState.value.copy(loadState = BookDetailLoadState.Loading)
            }

            try {
                val loaded = withContext(ioDispatcher) { loadIoDetailData(targetBookId) }
                if (!isEpochActive(targetBookId, epoch)) return@launch

                val book = loaded.book
                if (book == null) {
                    _uiState.value = _uiState.value.copy(
                        loadState = BookDetailLoadState.Error("Book not found")
                    )
                    return@launch
                }

                val chapters = loaded.chapters
                val processed = withContext(Dispatchers.Default) {
                    processLoadedDetailData(book, chapters)
                }
                if (!isEpochActive(targetBookId, epoch)) return@launch

                val effectiveSnapshot = latestSnapshot
                    ?.takeIf { it.bookId == targetBookId }
                    ?.snapshot
                    ?: loaded.snapshot
                val activeUploads = cloudTransferManager.snapshot.value.activeUploadProgressByBookId()
                val nextReady = BookDetailLoadState.Ready(
                    book = book,
                    metadataItems = processed.metadataItems,
                    fileItems = processed.fileItems,
                    chapters = chapters,
                    tocTree = processed.tocTree,
                    flatItems = processed.flatItems,
                    totalChapters = processed.totalChapters,
                    isUploadingToCloud = activeUploads.containsKey(targetBookId),
                    uploadProgress = activeUploads[targetBookId]
                ).withSnapshot(effectiveSnapshot)
                if (_uiState.value.loadState != nextReady) {
                    _uiState.value = _uiState.value.copy(loadState = nextReady)
                }

                if (shouldHarvestIllustrations(book, chapters)) {
                    scheduleIllustrationHarvest(targetBookId, epoch)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                if (!isEpochActive(targetBookId, epoch)) return@launch
                _uiState.value = _uiState.value.copy(
                    loadState = BookDetailLoadState.Error(e.message ?: "Failed to load book")
                )
            }
        }
    }

    private fun shouldHarvestIllustrations(book: Book, chapters: List<Chapter>): Boolean {
        if (!book.hasLocalSource || book.illustrationsJson != null) return false
        return chapters.isNotEmpty() && BookFormat.isArchiveFormat(book.format)
    }

    private fun scheduleIllustrationHarvest(targetBookId: Long, epoch: Long) {
        harvestJob?.cancel()
        harvestJob = viewModelScope.launch {
            try {
                val harvestedBook = ensureIllustrations(targetBookId) ?: return@launch
                if (!isEpochActive(targetBookId, epoch)) return@launch
                applyObservedBook(targetBookId, harvestedBook)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // 收割失败时保持当前 Ready 状态，不阻断核心详情内容展示
            }
        }
    }

    private fun isEpochActive(targetBookId: Long, epoch: Long): Boolean =
        epoch == loadEpoch.get() && targetBookId == _activeBookId.value

    private suspend fun loadIoDetailData(targetBookId: Long): IoLoadedDetailData = coroutineScope {
        val bookDeferred = async { ensureMetadata(targetBookId) }
        val chaptersDeferred = async { bookRepository.getChapters(targetBookId) }
        val progressDeferred = async { bookRepository.getProgress(targetBookId) }
        val bookmarksDeferred = async { annotationRepository.getBookmarks(targetBookId).first() }
        val sessionsDeferred = async { bookRepository.observeReadingSessionsForBook(targetBookId).first() }
        val bookCategoriesDeferred = async { categoryRepository.getCategoriesForBook(targetBookId).first() }
        val allCategoriesDeferred = async { categoryRepository.getAllCategories().first() }

        IoLoadedDetailData(
            book = bookDeferred.await(),
            chapters = chaptersDeferred.await(),
            snapshot = LiveDetailSnapshot(
                progress = progressDeferred.await(),
                bookmarks = bookmarksDeferred.await(),
                historySummary = buildBookReadingHistorySummary(sessionsDeferred.await(), ZoneId.systemDefault()),
                bookCategories = bookCategoriesDeferred.await(),
                allCategories = allCategoriesDeferred.await()
            )
        )
    }

    private fun processLoadedDetailData(
        book: Book,
        chapters: List<Chapter>
    ): ProcessedDetailData {
        val meta = buildMetadataItems(book)
        val files = buildFileItems(book, chapters)
        val toc = buildTocSnapshot(book.tocTree, chapters, book.totalChapters)
        // 在后台线程预热 lazy 解析，避免首帧 Compose 读取时在主线程反序列化
        book.illustrations
        return ProcessedDetailData(meta, files, toc.tocTree, toc.flatItems, toc.totalChapters)
    }

    fun toggleDescriptionExpanded() {
        _uiState.value = _uiState.value.copy(isDescriptionExpanded = !_uiState.value.isDescriptionExpanded)
    }

    fun toggleBookmarksExpanded() {
        _uiState.value = _uiState.value.copy(isBookmarksExpanded = !_uiState.value.isBookmarksExpanded)
    }

    fun setBookCategories(categoryIds: List<Long>) {
        val targetId = _activeBookId.value
        viewModelScope.launch {
            categoryRepository.setBookCategories(targetId, categoryIds)
        }
    }

    fun createAndAssignCategory(
        name: String,
        autoRule: CategoryAutoRule? = null
    ) {
        val sanitized = Category.sanitizeName(name)
        if (sanitized.isEmpty()) return
        val targetId = _activeBookId.value
        viewModelScope.launch {
            val saved = categoryRepository.createCategory(
                name = sanitized,
                autoRule = autoRule
            )
            categoryRepository.addBookToCategory(targetId, saved.id)
        }
    }

    fun deleteBookmark(bookmarkId: Long) {
        viewModelScope.launch {
            annotationRepository.deleteBookmark(bookmarkId)
        }
    }

    fun resetProgress() {
        val targetId = _activeBookId.value
        viewModelScope.launch {
            bookRepository.resetProgress(targetId)
            val progress = bookRepository.getProgress(targetId)
            val currentReady = _uiState.value.loadState as? BookDetailLoadState.Ready ?: return@launch
            if (currentReady.book.id != targetId) return@launch
            _uiState.value = _uiState.value.copy(
                loadState = currentReady.copy(progress = progress)
            )
        }
    }

    fun markAsFinished() {
        val targetId = _activeBookId.value
        viewModelScope.launch {
            bookRepository.markAsFinished(targetId)
            val progress = bookRepository.getProgress(targetId)
            val currentReady = _uiState.value.loadState as? BookDetailLoadState.Ready ?: return@launch
            if (currentReady.book.id != targetId) return@launch
            _uiState.value = _uiState.value.copy(
                loadState = currentReady.copy(progress = progress)
            )
        }
    }

    fun removeFromShelf(onRemoved: () -> Unit) {
        val targetId = _activeBookId.value
        viewModelScope.launch {
            bookRepository.archiveBook(targetId)
            onRemoved()
        }
    }

    suspend fun releaseLocalFile(): Result<Unit> {
        val targetId = _activeBookId.value
        return runCatching {
            bookRepository.releaseLocalFile(targetId)
            if (targetId == _activeBookId.value) {
                loadData(targetBookId = targetId)
                loadJob?.join()
            }
        }
    }

    suspend fun attachLocalSource(uri: Uri, displayName: String): Result<Book> {
        val targetId = _activeBookId.value
        return try {
            val updated = bookLibraryService.attachLocalSourceToBook(
                bookId = targetId,
                uri = uri,
                displayName = displayName,
                isReference = false
            )
            if (targetId == _activeBookId.value) {
                loadData(targetBookId = targetId)
                loadJob?.join()
            }
            Result.success(updated)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun reparseBook(): Result<Unit> {
        val targetId = _activeBookId.value
        if (_uiState.value.isReparsing) {
            return Result.failure(IllegalStateException("Already reparsing"))
        }
        _uiState.value = _uiState.value.copy(isReparsing = true)
        return try {
            reparseBookAction(targetId)
                ?: return Result.failure(IllegalStateException("Book not found"))
            if (targetId == _activeBookId.value) {
                loadData(targetBookId = targetId)
                loadJob?.join()
            }
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            if (_uiState.value.isReparsing) {
                _uiState.value = _uiState.value.copy(isReparsing = false)
            }
        }
    }

    fun resolveExportSpec(book: Book): BookExportSpec = BookExportSpec(
        bookId = book.id,
        fileName = BookStorageHelper.resolveExportFileName(
            title = book.title,
            originalFileName = book.originalFileName,
            format = book.format
        ),
        mimeType = BookStorageHelper.resolveBookMimeType(book.format)
    )

    suspend fun exportBookToUri(bookId: Long, destinationUri: Uri): Result<Unit> =
        bookRepository.exportBookToUri(bookId, destinationUri)

    suspend fun prepareShareBook(bookId: Long): Result<PreparedShareBook> =
        bookRepository.prepareShareableBookFile(bookId)

    fun purgeBook(onPurged: () -> Unit) {
        val targetId = _activeBookId.value
        viewModelScope.launch {
            bookRepository.purgeBook(targetId)
            onPurged()
        }
    }

    suspend fun resolveImageBytes(
        urlOrPath: String,
        targetBookId: Long = _activeBookId.value
    ): ByteArray? {
        if (urlOrPath == BOOK_COVER_VIRTUAL_URL) {
            return bookRepository.readCoverBytes(targetBookId)
        }
        val targetPath = ReaderPathMath.normalizePath(
            if (urlOrPath.contains(".epub.local/")) {
                urlOrPath.substringAfter(".epub.local/").substringBefore('?').substringBefore('#')
            } else {
                urlOrPath.substringBefore('?').substringBefore('#')
            }
        )
        if (targetPath.isEmpty()) return null
        return withContext(ioDispatcher) {
            readPooledArchiveEntryBytes(targetBookId, targetPath)
                ?: bookRepository.readEpubEntryBytes(targetBookId, targetPath)
        }
    }

    suspend fun searchRemoteCovers(
        query: String,
        source: CoverSearchSource
    ): Result<List<RemoteCoverCandidate>> {
        val service = coverSearchService
            ?: return Result.failure(IllegalStateException("Cover search service unavailable"))
        return service.search(query, source)
    }

    suspend fun fetchRemoteCoverPreviewBytes(url: String, referer: String? = null): ByteArray? {
        val service = coverSearchService ?: return null
        return service.fetchImageBytes(url, referer).getOrNull()
    }

    suspend fun applyCoverFromUri(sourceUri: Uri): Result<Book> {
        return bookRepository.replaceBookCoverFromUri(_activeBookId.value, sourceUri).onSuccess(::applyUpdatedBook)
    }

    suspend fun applyCoverFromBytes(rawBytes: ByteArray): Result<Book> {
        return bookRepository.replaceBookCoverFromBytes(_activeBookId.value, rawBytes).onSuccess(::applyUpdatedBook)
    }

    suspend fun applyCoverFromRemoteCandidate(candidate: RemoteCoverCandidate): Result<Book> {
        val service = coverSearchService
            ?: return Result.failure(IllegalStateException("Cover search service unavailable"))
        val bytes = service.fetchCandidateImageBytes(candidate).getOrElse { return Result.failure(it) }
        return applyCoverFromBytes(bytes)
    }

    suspend fun restoreOriginalCover(): Result<Book> {
        return bookRepository.restoreOriginalBookCover(_activeBookId.value).onSuccess(::applyUpdatedBook)
    }

    fun peekCoverBitmap(targetBookId: Long = _activeBookId.value): ImageBitmap? =
        bookRepository.peekCoverBitmaps(targetBookId)?.cover?.asImageBitmap()

    fun peekBackdropBitmap(targetBookId: Long = _activeBookId.value): ImageBitmap? =
        bookRepository.peekBackdropBitmap(targetBookId)?.asImageBitmap()

    suspend fun loadBackdropBitmap(targetBookId: Long = _activeBookId.value): ImageBitmap? =
        bookRepository.loadBackdropBitmap(targetBookId)?.asImageBitmap()

    private fun applyUpdatedBook(updatedBook: Book) {
        val currentReady = _uiState.value.loadState as? BookDetailLoadState.Ready ?: return
        if (currentReady.book.id != updatedBook.id) return
        _uiState.value = _uiState.value.copy(
            loadState = currentReady.copy(book = updatedBook)
        )
    }

    private fun readPooledArchiveEntryBytes(targetBookId: Long, entryPath: String): ByteArray? {
        val readyBook = (_uiState.value.loadState as? BookDetailLoadState.Ready)
            ?.book
            ?.takeIf { it.id == targetBookId }
            ?: bookRepository.peekBook(targetBookId)
            ?: return null
        return BookSessionPool.readArchiveEntryBytes(getApplication(), readyBook, entryPath)
    }
}

private fun buildBookCategoriesByBookMap(
    categories: List<Category>,
    categoryBookIds: Map<Long, Set<Long>>
): Map<Long, List<Category>> {
    val byBook = HashMap<Long, MutableList<Category>>()
    for (category in categories) {
        val bookIds = categoryBookIds[category.id].orEmpty()
        for (id in bookIds) {
            byBook.getOrPut(id) { ArrayList() }.add(category)
        }
    }
    return byBook
}

private fun resolveInitialBookDetailSeriesBooks(
    anchorBook: Book?,
    allBooks: List<Book>,
    settings: BookshelfSettings,
    activeBookId: Long,
    customCategoryId: Long?,
    categoryBookIds: Set<Long>?,
): List<Book> {
    if (anchorBook == null || allBooks.isEmpty()) return emptyList()
    if (customCategoryId != null && categoryBookIds == null) return emptyList()
    return resolveCarouselBooksForAnchor(
        anchorBook = anchorBook,
        allBooks = allBooks,
        settings = settings,
        activeBookId = activeBookId,
        categoryBookIds = categoryBookIds,
    )
}

private fun resolveCarouselBooksForAnchor(
    anchorBook: Book?,
    allBooks: List<Book>,
    settings: BookshelfSettings,
    activeBookId: Long,
    categoryBookIds: Set<Long>?,
): List<Book> {
    if (anchorBook == null) return emptyList()
    val indexLocale = resolveBookshelfIndexLocale()
    return resolveBookDetailCarouselBooks(
        anchorBook = anchorBook,
        allBooks = allBooks,
        settings = settings,
        activeBookId = activeBookId,
        categoryBookIds = categoryBookIds,
        indexLocale = indexLocale,
        textBucketResolver = androidBookshelfTextBucketResolver(indexLocale),
    )
}

private fun BookDetailLoadState.Ready.withSnapshot(snapshot: LiveDetailSnapshot): BookDetailLoadState.Ready = copy(
    progress = snapshot.progress,
    bookmarks = snapshot.bookmarks,
    historySummary = snapshot.historySummary,
    bookCategories = snapshot.bookCategories,
    allCategories = snapshot.allCategories
)

internal fun buildMetadataItems(book: Book): List<BookDetailMetadataItem> {
    return buildList {
        if (!book.publisher.isNullOrBlank()) {
            add(BookDetailMetadataItem.Text(R.string.book_detail_publisher, book.publisher))
        }
        if (!book.publicationType.isNullOrBlank()) {
            add(BookDetailMetadataItem.Text(R.string.book_detail_publication_type, book.publicationType))
        }
        if (!book.publishDate.isNullOrBlank()) {
            add(BookDetailMetadataItem.Text(R.string.book_detail_publish_date, book.publishDate))
        }
        if (!book.extent.isNullOrBlank()) {
            add(BookDetailMetadataItem.Text(R.string.book_detail_extent, book.extent))
        }
        if (!book.language.isNullOrBlank()) {
            add(BookDetailMetadataItem.Text(R.string.book_detail_language, formatLanguageDisplayName(book.language)))
        }
        if (!book.isbn.isNullOrBlank()) {
            add(BookDetailMetadataItem.Text(R.string.book_detail_isbn, book.isbn))
        }
        if (!book.sourceUrl.isNullOrBlank()) {
            add(BookDetailMetadataItem.Text(R.string.book_detail_source_url, book.sourceUrl))
        }
        if (!book.subjects.isNullOrBlank()) {
            val tags = book.subjects.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            if (tags.isNotEmpty()) {
                add(BookDetailMetadataItem.Tags(R.string.book_detail_subjects, tags))
            }
        }
        if (!book.rights.isNullOrBlank()) {
            add(BookDetailMetadataItem.Text(R.string.book_detail_rights, book.rights, isSecondary = true))
        }
    }
}

private fun formatLanguageDisplayName(languageCode: String): String {
    val cleanCode = languageCode.trim().replace('_', '-')
    val normalizedTag = when (cleanCode.lowercase()) {
        "zh-cn" -> "zh-Hans-CN"
        "zh-tw" -> "zh-Hant-TW"
        "zh-hk" -> "zh-Hant-HK"
        "zh" -> "zh-Hans"
        else -> cleanCode
    }
    return try {
        val locale = Locale.forLanguageTag(normalizedTag)
        val displayName = locale.getDisplayName(Locale.getDefault())
        if (displayName.isNotBlank() && !displayName.equals(cleanCode, ignoreCase = true)) {
            displayName.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
        } else {
            languageCode
        }
    } catch (_: Exception) {
        languageCode
    }
}

private fun buildWordCountFileItem(count: Long): BookDetailFileItem {
    return when {
        count >= 1000L -> BookDetailFileItem(
            labelRes = R.string.book_detail_word_count,
            value = count.toString(),
            valueRes = R.string.book_detail_word_count_unit_k,
            valueArgs = listOf(count / 1000.0)
        )
        count > 0L -> BookDetailFileItem(
            labelRes = R.string.book_detail_word_count,
            value = count.toString(),
            valuePluralRes = R.plurals.book_detail_word_count_unit,
            pluralQuantity = count.toInt(),
            valueArgs = listOf(count)
        )
        else -> BookDetailFileItem(R.string.book_detail_word_count, "-")
    }
}

private fun buildTocSnapshot(
    bookTocTree: List<TocNode>,
    chapters: List<Chapter>,
    fallbackTotalChapters: Int
): TocSnapshot {
    val tree = if (chapters.isNotEmpty() || bookTocTree.isNotEmpty()) {
        buildFullTocTree(bookTocTree, chapters)
    } else {
        emptyList()
    }
    val flats = if (tree.isNotEmpty()) flattenAllNodes(tree) else emptyList()
    val total = if (flats.isNotEmpty()) {
        val navigableCount = flats.count { it.node.targetChapterIndex != null }
        if (navigableCount > 0) navigableCount else flats.size
    } else {
        fallbackTotalChapters
    }
    return TocSnapshot(tree, flats, total)
}

private fun formatImportDateTime(timestampMs: Long): String = IMPORT_DATE_TIME_FORMATTER
    .format(Instant.ofEpochMilli(timestampMs).atZone(ZoneId.systemDefault()))

private fun buildFileItems(
    book: Book,
    chapters: List<Chapter>
): List<BookDetailFileItem> {
    val resolvedWordCount = if (book.wordCount > 0L) {
        book.wordCount
    } else {
        chapters.sumOf { it.charCount }
    }
    val formattedSize = book.fileSize.formatFileSize()
    val formattedImportTime = formatImportDateTime(book.createdAt)
    val importOrigin = book.resolveImportOrigin()
    return buildList {
        add(BookDetailFileItem(R.string.book_detail_file_name, book.originalFileName.ifEmpty { book.title }))
        add(BookDetailFileItem(R.string.book_detail_file_format, book.format.uppercase()))
        add(BookDetailFileItem(R.string.book_detail_file_size, formattedSize))
        add(buildWordCountFileItem(resolvedWordCount))
        add(BookDetailFileItem(R.string.book_detail_charset, book.charset))
        add(
            BookDetailFileItem(
                labelRes = R.string.book_detail_import_source,
                value = "",
                valueRes = importOrigin.labelRes
            )
        )
        if (importOrigin.isCloud) {
            val remotePath = book.extractCloudDirectoryPath()
            if (!remotePath.isNullOrBlank()) {
                add(BookDetailFileItem(R.string.book_detail_remote_path, remotePath))
            }
        } else {
            val sourceFolder = book.extractOriginalDirectoryName()
            if (!sourceFolder.isNullOrBlank()) {
                add(BookDetailFileItem(R.string.book_detail_source_folder, sourceFolder))
            }
        }
        add(BookDetailFileItem(R.string.book_detail_import_date, formattedImportTime))
    }
}
