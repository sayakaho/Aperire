package com.dollchestra.aperire.ui.reader

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.preferences.BookshelfSettingsStore
import com.dollchestra.aperire.data.preferences.ReadingSettingsStore
import com.dollchestra.aperire.data.remote.CoverSearchService
import com.dollchestra.aperire.data.repository.AnnotationRepository
import com.dollchestra.aperire.data.repository.BookLibraryService
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.CategoryRepository
import com.dollchestra.aperire.data.tts.TtsPlaybackController
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.CoverSearchSource
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.RemoteCoverCandidate
import com.dollchestra.aperire.domain.book.buildFullTocTree
import com.dollchestra.aperire.domain.book.matchesOffset
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfIndexLocale
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfTextBucketResolver
import com.dollchestra.aperire.domain.library.ReadingSession
import com.dollchestra.aperire.domain.library.bookshelfTextBucketResolver
import com.dollchestra.aperire.domain.library.resolveBookDetailCarouselBooks
import com.dollchestra.aperire.domain.library.resolveBookshelfIndexLocale
import com.dollchestra.aperire.domain.reader.BookSearchMatch
import com.dollchestra.aperire.domain.reader.BookSearchState
import com.dollchestra.aperire.domain.reader.DoubleTapAction
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.reader.ReaderDockAction
import com.dollchestra.aperire.domain.reader.ReaderPathMath
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import com.dollchestra.aperire.domain.reader.ReaderStatusBarMath
import com.dollchestra.aperire.domain.reader.ReaderTapAction
import com.dollchestra.aperire.domain.reader.ReadingAnchor
import com.dollchestra.aperire.domain.reader.ReadingJumpHistory
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.ReadingTimerSnapshot
import com.dollchestra.aperire.domain.reader.TtsPlaybackState
import java.time.Instant
import java.time.ZoneId
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.components.book.BOOK_COVER_VIRTUAL_URL
import com.dollchestra.aperire.ui.library.androidBookshelfTextBucketResolver
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableJob
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModel(
    val bookId: Long,
    val initialChapterIndex: Int? = null,
    private val repository: BookRepository,
    private val annotationRepository: AnnotationRepository,
    private val bookLibraryService: BookLibraryService,
    private val settingsStore: ReadingSettingsStore,
    private val bookshelfSettingsStore: BookshelfSettingsStore,
    private val backgroundJob: CompletableJob = SupervisorJob(),
    private val backgroundScope: CoroutineScope = CoroutineScope(backgroundJob + Dispatchers.IO),
    private val navigationWatchdogTimeoutMs: Long = NAVIGATION_WATCHDOG_TIMEOUT_MS,
    private val sessionPauseGraceMs: Long = SESSION_PAUSE_GRACE_MS,
    private val minSessionDurationMs: Long = MIN_READING_SESSION_DURATION_MS,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val ensureBook: suspend (Long) -> Book? = bookLibraryService::ensureFreshBook,
    private val onReadingSessionFinished: (() -> Unit)? = null,
    private val ttsController: TtsPlaybackController? = null,
    private val coverSearchService: CoverSearchService? = null,
    val bookshelfCategoryKey: String? = null,
    private val categoryRepository: CategoryRepository? = null,
    private val textBucketResolverFactory: (BookshelfIndexLocale) -> BookshelfTextBucketResolver = ::bookshelfTextBucketResolver
) : ViewModel() {

    constructor(
        application: Application,
        bookId: Long,
        initialChapterIndex: Int? = null,
        bookshelfCategoryKey: String? = null
    ) : this(
        bookId = bookId,
        initialChapterIndex = initialChapterIndex,
        repository = AppDataRegistry.bookRepository(application),
        annotationRepository = AppDataRegistry.annotationRepository(application),
        bookLibraryService = AppDataRegistry.bookLibraryService(application),
        settingsStore = AppDataRegistry.readingSettingsStore(application),
        bookshelfSettingsStore = AppDataRegistry.bookshelfSettingsStore(application),
        onReadingSessionFinished = {
            AppDataRegistry.cloudAutoSyncManager(application).requestSyncAfterReading()
        },
        ttsController = AppDataRegistry.ttsPlaybackController(application),
        coverSearchService = AppDataRegistry.coverSearchService(application),
        bookshelfCategoryKey = bookshelfCategoryKey,
        categoryRepository = AppDataRegistry.categoryRepository(application),
        textBucketResolverFactory = ::androidBookshelfTextBucketResolver
    )

    companion object {
        private const val TAG = "ReaderViewModel"
        const val NAVIGATION_WATCHDOG_TIMEOUT_MS = 5000L
        const val SESSION_PAUSE_GRACE_MS = 500L
        const val MIN_READING_SESSION_DURATION_MS = 10_000L
        const val PROGRESS_PERSIST_INTERVAL_MS = 3000L
        const val PROGRESS_PERSIST_DEBOUNCE_MS = 300L
        const val FLOW_SUBSCRIPTION_TIMEOUT_MS = 5000L
        const val BOOKMARK_SNIPPET_LENGTH = 50
        const val SEARCH_DEBOUNCE_MS = 250L

        fun provideFactory(
            application: Application,
            bookId: Long,
            initialChapterIndex: Int? = null,
            bookshelfCategoryKey: String? = null
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ReaderViewModel(application, bookId, initialChapterIndex, bookshelfCategoryKey) as T
            }
        }
    }

    // region 1. Entry & State Contracts
    private val _activeBookId = MutableStateFlow(bookId)
    val activeBookIdFlow: StateFlow<Long> = _activeBookId.asStateFlow()
    val activeBookId: Long
        get() = _activeBookId.value

    val settings: StateFlow<ReadingSettings> = settingsStore.settingsState

    val bookmarks: StateFlow<List<Bookmark>> = _activeBookId
        .flatMapLatest { id -> annotationRepository.getBookmarks(id) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(FLOW_SUBSCRIPTION_TIMEOUT_MS),
            initialValue = emptyList()
        )

    private val effectiveBookshelfSettings: StateFlow<BookshelfSettings> = bookshelfSettingsStore.settingsState
        .map { it.resolveForCategoryKey(bookshelfCategoryKey) }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(FLOW_SUBSCRIPTION_TIMEOUT_MS),
            initialValue = BookshelfSettings.DEFAULT
        )

    private val activeCategoryBookIdsFlow = BookshelfCategory.Custom.parseIdOrNull(bookshelfCategoryKey)
        ?.let { customCategoryId ->
            categoryRepository?.observeCategoryBookIdMap()
                ?.map<Map<Long, Set<Long>>, Set<Long>?> { it[customCategoryId].orEmpty() }
                ?.distinctUntilChanged()
        }
        ?: flowOf(null)

    private val _uiState: MutableStateFlow<ReaderUiState>
    val uiState: StateFlow<ReaderUiState>

    // 锚定进入阅读器时的初始 bookId 作为队列作用域基准，与书籍详情页封面轮播保持一致，避免跨书时队列突变。
    val adjacentBooksState: StateFlow<ReaderAdjacentBooksState> = combine(
        _activeBookId,
        repository.getAllBooks(),
        effectiveBookshelfSettings,
        activeCategoryBookIdsFlow,
        repository.getAllProgress()
    ) { currentId, books, shelfSettings, categoryBookIds, progressMap ->
        val anchorBook = books.firstOrNull { it.id == bookId }
            ?: _uiState.value.book?.takeIf { it.id == bookId }
        if (anchorBook == null) {
            ReaderAdjacentBooksState(progressByBookId = progressMap)
        } else {
            val indexLocale = resolveBookshelfIndexLocale()
            val resolved = resolveBookDetailCarouselBooks(
                anchorBook = anchorBook,
                allBooks = books,
                settings = shelfSettings,
                activeBookId = currentId,
                categoryBookIds = categoryBookIds,
                indexLocale = indexLocale,
                textBucketResolver = textBucketResolverFactory(indexLocale)
            )
            val currentIdx = resolved.indexOfFirst { it.id == currentId }
            ReaderAdjacentBooksState(
                books = resolved,
                currentIndex = currentIdx,
                prevBook = if (currentIdx > 0) resolved[currentIdx - 1] else null,
                nextBook = if (currentIdx in 0 until resolved.lastIndex) resolved[currentIdx + 1] else null,
                progressByBookId = progressMap
            )
        }
    }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(FLOW_SUBSCRIPTION_TIMEOUT_MS),
            initialValue = ReaderAdjacentBooksState()
        )

    private val _searchState = MutableStateFlow(BookSearchState())
    val searchState: StateFlow<BookSearchState> = _searchState.asStateFlow()

    val ttsState: StateFlow<TtsPlaybackState> =
        ttsController?.state ?: MutableStateFlow(TtsPlaybackState.IDLE)

    private var saveProgressJob: Job? = null
    private var searchJob: Job? = null
    private var loadBookJob: Job? = null
    private var stageTwoJob: Job? = null
    private var lastPersistTime: Long = 0L
    private var watchdogJob: Job? = null
    private var jumpHistoryExpiryJob: Job? = null
    private var isJumpTrailMenuExpanded: Boolean = false
    private val currentEpoch = java.util.concurrent.atomic.AtomicLong(1L)
    private val bookLoadEpoch = java.util.concurrent.atomic.AtomicLong(0L)
    private val bookmarkMutex = Mutex()
    private var sessionState: ReadingSessionState = ReadingSessionState.Inactive
    private val readTracker = ContinuousReadingTracker()
    private val chapterPageCounts = HashMap<Int, Int>()
    private val paceTracker = ReaderStatusBarMath.ReadingPaceTracker()
    private var paceBookId: Long = -1L

    private val _readingWordsPerMinute = MutableStateFlow(ReaderStatusBarMath.DEFAULT_MIXED_WORDS_PER_MINUTE)
    val readingWordsPerMinute: StateFlow<Float> = _readingWordsPerMinute.asStateFlow()

    private val _sessionTimerState = MutableStateFlow(SessionTimerState())
    val readingTimerSnapshot: StateFlow<ReadingTimerSnapshot> = combine(
        _sessionTimerState,
        repository.observeReadingSessions()
    ) { sessionTimer, sessions ->
        val now = clockMillis()
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        ReadingTimerSnapshot(
            activeSessionStartedAtMs = sessionTimer.activeSessionStartedAtMs,
            pausedSessionDurationMs = sessionTimer.pausedSessionDurationMs,
            todayCompletedDurationMs = ReaderStatusBarMath.calculateTodayCompletedDurationMs(
                sessions = sessions,
                today = today,
                zone = zone
            ),
            todayEpochDay = today.toEpochDay()
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(FLOW_SUBSCRIPTION_TIMEOUT_MS),
        initialValue = ReadingTimerSnapshot()
    )

    init {
        val peekedBook = repository.peekBook(bookId)
        val peekedChapters = repository.peekChapters(bookId)
        val peekedProgress = repository.peekProgress(bookId)
        val initialSkeuomorphic = bookshelfSettingsStore.settingsState.value.skeuomorphicCover
        val initialLoadGen = bookLoadEpoch.incrementAndGet()

        val initialSeeded: SeededReadySnapshot?
        val initialState = if (peekedBook != null && !peekedChapters.isNullOrEmpty()) {
            val state = buildStageOneReadyState(
                book = peekedBook,
                chapters = peekedChapters,
                progress = peekedProgress,
                isSkeuomorphic = initialSkeuomorphic,
                landing = BookSwitchLanding.Resume,
                explicitInitialChapterIndex = initialChapterIndex
            )
            initialSeeded = SeededReadySnapshot(
                book = peekedBook,
                chapterCount = peekedChapters.size,
                progress = peekedProgress
            )
            state
        } else {
            initialSeeded = null
            ReaderUiState(
                book = peekedBook,
                navigationPhase = ReaderNavigationPhase.Idle(initialChapterIndex ?: 0),
                isSkeuomorphicCover = initialSkeuomorphic
            )
        }
        _uiState = MutableStateFlow(initialState)
        uiState = _uiState.asStateFlow()

        if (initialSeeded != null) {
            syncPaceBaselineIfNeeded(peekedBook, initialState.currentProgressPercent)
            beginReadingSessionIfReady()
            launchStageTwoMetadataEnrichment(peekedBook!!, peekedChapters!!, initialLoadGen)
        }

        viewModelScope.launch {
            bookshelfSettingsStore.settingsFlow.collect { bookshelfSettings ->
                _uiState.update { it.copy(isSkeuomorphicCover = bookshelfSettings.skeuomorphicCover) }
            }
        }
        viewModelScope.launch {
            var lastLayoutSignature: Int? = null
            settingsStore.settingsFlow.collect { readingSettings ->
                val currentSig = readingSettings.computeLayoutSignature()
                if (lastLayoutSignature != null && lastLayoutSignature != currentSig) {
                    chapterPageCounts.clear()
                }
                lastLayoutSignature = currentSig
            }
        }
        loadBook(
            targetBookId = bookId,
            landing = BookSwitchLanding.Resume,
            explicitInitialChapterIndex = initialChapterIndex,
            initialSeededSnapshot = initialSeeded,
            loadGen = initialLoadGen
        )
    }
    // endregion

    // region 2. Public Actions & Interactions
    fun resumeReadingSession() {
        val now = clockMillis()
        when (val current = sessionState) {
            ReadingSessionState.Inactive -> {
                val state = _uiState.value
                if (state.contentState == BookContentState.Ready && state.chapters.isNotEmpty()) {
                    sessionState = createActiveSession(now = now, chapterIndex = state.currentChapterIndex)
                    syncSessionTimerState(now)
                    paceTracker.resetAnchor(now, state.currentProgressPercent)
                } else if (state.contentState is BookContentState.Loading) {
                    sessionState = ReadingSessionState.PendingStart
                    syncSessionTimerState(now)
                }
            }
            ReadingSessionState.PendingStart,
            is ReadingSessionState.Active -> Unit
            is ReadingSessionState.GracePaused -> {
                current.commitJob.cancel()
                sessionState = ReadingSessionState.Active(
                    snapshot = current.snapshot,
                    continuousWindowStartedAt = current.continuousWindowStartedAt ?: now
                )
                syncSessionTimerState(now)
                paceTracker.resetAnchor(now, _uiState.value.currentProgressPercent)
            }
        }
    }

    fun pauseReadingSession() {
        val pauseNow = clockMillis()
        when (val current = sessionState) {
            ReadingSessionState.Inactive,
            is ReadingSessionState.GracePaused -> Unit
            ReadingSessionState.PendingStart -> {
                sessionState = ReadingSessionState.Inactive
                syncSessionTimerState(pauseNow)
            }
            is ReadingSessionState.Active -> {
                lateinit var commitJob: Job
                commitJob = viewModelScope.launch(start = CoroutineStart.LAZY) {
                    delay(sessionPauseGraceMs)
                    val paused = sessionState as? ReadingSessionState.GracePaused ?: return@launch
                    if (paused.commitJob !== commitJob) return@launch
                    val now = clockMillis()
                    sessionState = ReadingSessionState.Inactive
                    syncSessionTimerState(now)
                    val session = buildReadingSessionOrNull(paused.snapshot, endedAt = now) ?: return@launch
                    backgroundScope.launch {
                        try {
                            repository.recordReadingSession(session)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            Log.e(TAG, "Failed to record reading session", t)
                        }
                    }
                }
                sessionState = ReadingSessionState.GracePaused(
                    snapshot = current.snapshot,
                    continuousWindowStartedAt = current.continuousWindowStartedAt,
                    commitJob = commitJob
                )
                syncSessionTimerState(pauseNow)
                paceTracker.resetAnchor()
                commitJob.start()
            }
        }
    }

    fun switchToPrevBook(): Boolean {
        val target = adjacentBooksState.value.prevBook ?: return false
        switchToBook(target.id, BookSwitchLanding.End)
        return true
    }

    fun switchToNextBook(): Boolean {
        val target = adjacentBooksState.value.nextBook ?: return false
        switchToBook(target.id, BookSwitchLanding.Start)
        return true
    }

    fun selectRelatedBook(targetBookId: Long) {
        switchToBook(targetBookId, BookSwitchLanding.Resume)
    }

    fun switchToBook(
        targetBookId: Long,
        landing: BookSwitchLanding = BookSwitchLanding.Resume
    ) {
        val previousBookId = activeBookId
        if (targetBookId == previousBookId) return

        val wasSessionTracking = sessionState !is ReadingSessionState.Inactive
        val settledSession = settleReadingSessionOnClear(previousBookId)
        val pendingProgress = currentReadingProgress(previousBookId)

        loadBookJob?.cancel()
        loadBookJob = null
        stageTwoJob?.cancel()
        stageTwoJob = null
        watchdogJob?.cancel()
        watchdogJob = null
        searchJob?.cancel()
        searchJob = null
        saveProgressJob?.cancel()
        saveProgressJob = null
        _searchState.value = BookSearchState()

        if (pendingProgress != null || settledSession != null) {
            backgroundScope.launch {
                if (pendingProgress != null) {
                    try {
                        repository.saveProgress(pendingProgress)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e(TAG, "Failed to save outgoing book progress", t)
                    }
                }
                if (settledSession != null) {
                    try {
                        repository.recordReadingSession(settledSession)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e(TAG, "Failed to record outgoing reading session", t)
                    }
                }
            }
        }

        chapterPageCounts.clear()
        jumpHistoryExpiryJob?.cancel()
        jumpHistoryExpiryJob = null
        isJumpTrailMenuExpanded = false
        lastPersistTime = 0L
        currentEpoch.incrementAndGet()
        val loadGen = bookLoadEpoch.incrementAndGet()

        _activeBookId.value = targetBookId
        if (wasSessionTracking) {
            sessionState = ReadingSessionState.PendingStart
            syncSessionTimerState()
        }

        val peekedBook = repository.peekBook(targetBookId)
            ?: adjacentBooksState.value.books.firstOrNull { it.id == targetBookId }
        val peekedChapters = repository.peekChapters(targetBookId)
        val peekedProgress = repository.peekProgress(targetBookId)
            ?: adjacentBooksState.value.progressByBookId[targetBookId]
        val isSkeuomorphic = bookshelfSettingsStore.settingsState.value.skeuomorphicCover

        val seededSnapshot = if (peekedBook != null && !peekedChapters.isNullOrEmpty()) {
            applyStageOneReady(
                book = peekedBook,
                chapters = peekedChapters,
                progress = peekedProgress,
                landing = landing,
                explicitInitialChapterIndex = null,
                loadGen = loadGen
            )
            SeededReadySnapshot(
                book = peekedBook,
                chapterCount = peekedChapters.size,
                progress = peekedProgress
            )
        } else {
            _uiState.value = ReaderUiState(
                book = peekedBook,
                contentState = BookContentState.Loading,
                isSkeuomorphicCover = isSkeuomorphic
            )
            null
        }

        loadBook(
            targetBookId = targetBookId,
            landing = landing,
            explicitInitialChapterIndex = null,
            initialSeededSnapshot = seededSnapshot,
            loadGen = loadGen
        )
    }

    fun switchChapterToLastPage(chapterIndex: Int) {
        val isCover = _uiState.value.isChapterCover(chapterIndex)
        if (isCover) {
            switchChapter(chapterIndex, targetCharOffset = 0, targetChapterProgress = 0f, isJump = false)
        } else {
            switchChapter(chapterIndex, targetCharOffset = Int.MAX_VALUE, targetChapterProgress = 1.0f, isJump = false)
        }
    }

    fun switchChapter(
        chapterIndex: Int,
        targetCharOffset: Int = 0,
        targetChapterProgress: Float = 0f,
        targetImagePath: String? = null,
        isJump: Boolean = true,
        recordHistory: Boolean = isJump
    ) {
        val state = _uiState.value
        val total = state.chapters.size
        require(chapterIndex in 0 until total) { "Chapter index $chapterIndex out of bounds [0, $total)" }

        val now = clockMillis()
        val updatedJumpHistory = if (isJump && recordHistory && state.contentState == BookContentState.Ready) {
            val currentAnchor = buildCurrentAnchor(state, now)
            val destinationAnchor = ReadingAnchor(
                chapterIndex = chapterIndex,
                chapterTitle = state.chapters.getOrNull(chapterIndex)?.title.orEmpty(),
                charOffset = if (targetCharOffset == Int.MAX_VALUE) 0 else targetCharOffset,
                chapterProgress = targetChapterProgress,
                progressPercent = state.currentProgressPercent
            )
            if (ReadingJumpHistory.isEquivalentLocation(currentAnchor, destinationAnchor)) {
                ReadingJumpHistory.pruneExpired(state.jumpHistory, now)
            } else {
                ReadingJumpHistory.record(state.jumpHistory, currentAnchor, now)
            }
        } else {
            ReadingJumpHistory.pruneExpired(state.jumpHistory, now)
        }

        if (isJump) {
            resetContinuousReading()
            paceTracker.resetAnchor(now, progressPercent = null)
        }

        watchdogJob?.cancel()
        watchdogJob = null

        val percent = ReaderSeekMath.calculateGlobalProgress(
            chapterIndex = chapterIndex,
            chapterProgress = targetChapterProgress,
            chapterByteOffsets = state.chapterByteOffsets,
            totalBytes = state.totalBytes
        )

        val isToEnd = targetCharOffset == Int.MAX_VALUE
        val isCoverChapter = state.isChapterCover(chapterIndex)
        val (initialPage, knownTotalPages) = resolveInitialPageForChapter(
            chapterIndex = chapterIndex,
            targetChapterProgress = if (isCoverChapter) 0f else targetChapterProgress,
            isToEnd = isToEnd
        )

        if (isCoverChapter) {
            _uiState.update {
                it.copy(
                    currentChapterIndex = chapterIndex,
                    initialCharOffset = 0,
                    initialChapterProgress = 0f,
                    targetImagePath = null,
                    currentProgressPercent = percent,
                    currentChapterProgress = 0f,
                    currentCharOffset = 0,
                    currentSnippet = "",
                    navigationPhase = ReaderNavigationPhase.Idle(confirmedChapterIndex = chapterIndex),
                    currentPage = initialPage,
                    totalPages = knownTotalPages,
                    jumpHistory = updatedJumpHistory
                )
            }
            scheduleJumpHistoryExpiration()
            updateProgress(
                chapterIndex = chapterIndex,
                charOffset = 0,
                chapterProgress = 0f,
                currentPage = initialPage,
                totalPages = knownTotalPages,
                immediate = true
            )
            return
        }

        val epoch = currentEpoch.incrementAndGet()
        val confirmedChapter = state.navigationPhase.confirmedChapterIndex
        _uiState.update {
            it.copy(
                initialCharOffset = targetCharOffset,
                initialChapterProgress = targetChapterProgress,
                targetImagePath = targetImagePath,
                currentProgressPercent = percent,
                currentChapterProgress = targetChapterProgress,
                currentCharOffset = if (isToEnd) 0 else targetCharOffset,
                currentSnippet = if (chapterIndex != state.currentChapterIndex) "" else state.currentSnippet,
                navigationPhase = ReaderNavigationPhase.Seeking(
                    confirmedChapterIndex = confirmedChapter,
                    targetChapterIndex = chapterIndex,
                    epoch = epoch,
                    isResync = false
                ),
                currentPage = initialPage,
                totalPages = knownTotalPages,
                jumpHistory = updatedJumpHistory
            )
        }
        scheduleJumpHistoryExpiration()
        startNavigationWatchdog(epoch)

        if (!isToEnd) {
            updateProgress(
                chapterIndex = chapterIndex,
                charOffset = targetCharOffset,
                chapterProgress = targetChapterProgress,
                currentPage = initialPage,
                totalPages = knownTotalPages,
                immediate = true,
                epoch = epoch
            )
        }
    }

    fun jumpToTrailAnchor(index: Int): ReadingAnchor? {
        val state = _uiState.value
        val now = clockMillis()
        val currentAnchor = if (state.contentState == BookContentState.Ready) {
            buildCurrentAnchor(state, now)
        } else {
            null
        }
        val (anchor, remaining) = ReadingJumpHistory.select(
            history = state.jumpHistory,
            targetIndex = index,
            currentAnchor = currentAnchor,
            nowMs = now
        )
        if (anchor == null || anchor.chapterIndex !in state.chapters.indices) {
            if (remaining != state.jumpHistory) {
                _uiState.update { it.copy(jumpHistory = remaining) }
                scheduleJumpHistoryExpiration()
            }
            return null
        }
        _uiState.update { it.copy(jumpHistory = remaining) }
        switchChapter(
            chapterIndex = anchor.chapterIndex,
            targetCharOffset = anchor.charOffset,
            targetChapterProgress = anchor.chapterProgress,
            isJump = true,
            recordHistory = false
        )
        return anchor
    }

    fun jumpBack(): ReadingAnchor? = jumpToTrailAnchor(0)

    fun setJumpTrailMenuExpanded(expanded: Boolean) {
        if (isJumpTrailMenuExpanded == expanded) return
        isJumpTrailMenuExpanded = expanded
        if (expanded) {
            jumpHistoryExpiryJob?.cancel()
            jumpHistoryExpiryJob = null
        } else {
            pruneExpiredJumpHistory()
        }
    }

    fun pruneExpiredJumpHistory() {
        val now = clockMillis()
        val current = _uiState.value.jumpHistory
        val pruned = ReadingJumpHistory.pruneExpired(current, now)
        if (pruned != current) {
            _uiState.update { it.copy(jumpHistory = pruned) }
        }
        scheduleJumpHistoryExpiration()
    }

    private fun buildCurrentAnchor(state: ReaderUiState, nowMs: Long): ReadingAnchor = ReadingAnchor(
        chapterIndex = state.currentChapterIndex,
        chapterTitle = state.chapters.getOrNull(state.currentChapterIndex)?.title.orEmpty(),
        charOffset = state.currentCharOffset,
        chapterProgress = state.currentChapterProgress,
        progressPercent = state.currentProgressPercent,
        snippet = state.currentSnippet,
        lastVisitedAtMs = nowMs
    )

    private fun scheduleJumpHistoryExpiration() {
        jumpHistoryExpiryJob?.cancel()
        jumpHistoryExpiryJob = null
        if (isJumpTrailMenuExpanded) return
        val delayMs = ReadingJumpHistory.nextExpirationDelayMs(_uiState.value.jumpHistory, clockMillis())
            ?: return
        jumpHistoryExpiryJob = viewModelScope.launch {
            if (delayMs > 0L) {
                delay(delayMs)
            }
            if (!isJumpTrailMenuExpanded) {
                pruneExpiredJumpHistory()
            }
        }
    }

    fun seekToGlobalProgress(percent: Float) {
        val state = _uiState.value
        val target = ReaderSeekMath.seekToGlobalProgress(
            percent = percent,
            totalBytes = state.totalBytes,
            chapterByteOffsets = state.chapterByteOffsets,
            chaptersCount = state.chapters.size
        ) ?: return
        switchChapter(target.chapterIndex, targetChapterProgress = target.chapterProgress)
    }

    suspend fun toggleBookmark(charOffset: Int): Boolean = bookmarkMutex.withLock {
        val currentBookId = activeBookId
        val chapterIndex = _uiState.value.currentChapterIndex
        val existingBookmarks = annotationRepository.getBookmarks(currentBookId).first()
        val found = existingBookmarks.find {
            it.matchesOffset(chapterIndex, charOffset)
        }
        if (found != null) {
            annotationRepository.deleteBookmark(found.id)
            false
        } else {
            val chapterTitle = _uiState.value.chapters.getOrNull(chapterIndex)?.title ?: "Chapter ${chapterIndex + 1}"
            val snippet = repository.getChapterSnippet(currentBookId, chapterIndex, BOOKMARK_SNIPPET_LENGTH)
                .ifBlank { chapterTitle }
            annotationRepository.addBookmark(
                Bookmark(
                    bookId = currentBookId,
                    chapterIndex = chapterIndex,
                    charOffset = charOffset,
                    title = chapterTitle,
                    snippet = snippet
                )
            )
            true
        }
    }

    fun toggleBookmarkAtCurrentOffset() {
        val offset = _uiState.value.currentCharOffset
        viewModelScope.launch {
            toggleBookmark(offset)
        }
    }

    fun deleteBookmark(bookmarkId: Long) {
        viewModelScope.launch {
            annotationRepository.deleteBookmark(bookmarkId)
        }
    }

    fun jumpToBookmark(bookmark: Bookmark) {
        switchChapter(
            chapterIndex = bookmark.chapterIndex,
            targetCharOffset = bookmark.charOffset,
            isJump = true
        )
    }

    fun setAutoTurnEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateAutoTurnEnabled(enabled)
        }
    }

    fun toggleAutoTurn() {
        setAutoTurnEnabled(!settings.value.autoTurnEnabled)
    }

    fun updateAutoTurnIntervalSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(
            ReadingSettings.MIN_AUTO_TURN_INTERVAL_SECONDS,
            ReadingSettings.MAX_AUTO_TURN_INTERVAL_SECONDS
        )
        viewModelScope.launch {
            settingsStore.updateAutoTurnIntervalSeconds(clamped)
        }
    }

    fun cycleThemeMode() {
        viewModelScope.launch {
            val nextMode = settings.value.themeMode.next()
            settingsStore.updateThemeMode(nextMode)
        }
    }

    fun setThemeMode(mode: DarkModePreference) {
        viewModelScope.launch {
            settingsStore.updateThemeMode(mode)
        }
    }

    fun updateDockActionOrder(order: List<ReaderDockAction>) {
        viewModelScope.launch {
            settingsStore.updateDockActionOrder(order)
        }
    }

    fun updateBrightness(followSystem: Boolean, brightness: Float) {
        viewModelScope.launch {
            settingsStore.updateBrightness(followSystem, brightness)
        }
    }

    fun togglePageMode() {
        viewModelScope.launch {
            val nextMode = when (settings.value.pageMode) {
                PageMode.Paged -> PageMode.Scroll
                PageMode.Scroll -> PageMode.Paged
            }
            settingsStore.updatePageMode(nextMode)
        }
    }

    fun toggleBookStyle() {
        viewModelScope.launch {
            val current = settings.value
            val isPublisherStyleActive = !current.overrideBookFont && !current.overrideBookLayout
            val nextOverride = isPublisherStyleActive
            settingsStore.updateBookStyleOverride(
                overrideFont = nextOverride,
                overrideLayout = nextOverride
            )
        }
    }

    fun toggleKeepScreenOn() {
        viewModelScope.launch {
            settingsStore.updateKeepScreenOn(!settings.value.keepScreenOn)
        }
    }

    fun toggleOneHandedMode() {
        viewModelScope.launch {
            settingsStore.updateOneHandedMode(!settings.value.oneHandedMode)
        }
    }

    fun ensureTtsCatalogLoaded() {
        ttsController?.ensureCatalogLoaded()
    }

    fun toggleTtsPlayPause() {
        val state = _uiState.value
        ttsController?.togglePlayPause(
            fallbackBookId = activeBookId,
            fallbackChapterIndex = state.currentChapterIndex,
            fallbackBlockIndex = state.currentCharOffset
        )
    }

    fun startTtsFromAnchor(blockIndex: Int, charOffset: Int = 0) {
        val state = _uiState.value
        ttsController?.startReading(
            bookId = activeBookId,
            chapterIndex = state.currentChapterIndex,
            startBlockIndex = blockIndex.coerceAtLeast(0),
            startCharOffset = charOffset.coerceAtLeast(0)
        )
    }

    fun stopTts() {
        ttsController?.stop()
    }

    fun skipTtsNextSentence() {
        ttsController?.skipNextSentence()
    }

    fun skipTtsPreviousSentence() {
        ttsController?.skipPreviousSentence()
    }

    fun updateTtsSpeechRate(rate: Float) {
        ttsController?.updateSpeechRate(rate)
    }

    fun setTtsAutoFollow(enabled: Boolean) {
        ttsController?.setAutoFollow(enabled)
    }

    fun selectTtsEngine(enginePackage: String) {
        ttsController?.selectEngine(enginePackage)
    }

    fun selectTtsVoice(voiceId: String) {
        ttsController?.selectVoice(voiceId)
    }

    fun setTtsSleepTimer(minutes: Int) {
        ttsController?.setSleepTimer(minutes)
    }

    fun updateSearchQuery(query: String, immediate: Boolean = false) {
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _searchState.value = BookSearchState(query = query)
            return
        }
        val totalChapters = _uiState.value.chapters.size
        _searchState.value = BookSearchState(
            query = query,
            isSearching = true,
            searchedChapters = 0,
            totalChapters = totalChapters
        )
        searchJob = viewModelScope.launch {
            val searchBookId = activeBookId
            if (!immediate) {
                delay(SEARCH_DEBOUNCE_MS)
            }
            try {
                val finalBatch = repository.searchBook(
                    bookId = searchBookId,
                    query = trimmed,
                    onProgress = { batch ->
                        _searchState.update { current ->
                            if (current.query != query || activeBookId != searchBookId) current else current.copy(
                                searchedChapters = batch.searchedChapters,
                                totalChapters = batch.totalChapters,
                                results = batch.matches,
                                hasMoreTruncated = batch.truncated
                            )
                        }
                    }
                )
                _searchState.update { current ->
                    if (current.query != query || activeBookId != searchBookId) current else current.copy(
                        isSearching = false,
                        searchedChapters = finalBatch.searchedChapters,
                        totalChapters = finalBatch.totalChapters,
                        results = finalBatch.matches,
                        hasMoreTruncated = finalBatch.truncated
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Book search failed for query: $trimmed", t)
                _searchState.update { current ->
                    if (current.query != query) current else current.copy(isSearching = false)
                }
            }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        searchJob = null
        _searchState.value = BookSearchState()
    }

    fun jumpToSearchMatch(match: BookSearchMatch) {
        if (match.chapterIndex !in _uiState.value.chapters.indices) return
        _searchState.update { current ->
            current.copy(activeMatch = match)
        }
        switchChapter(
            chapterIndex = match.chapterIndex,
            targetCharOffset = match.blockIndex,
            targetChapterProgress = match.chapterProgress,
            isJump = true
        )
    }

    fun handleDoubleTap() {
        when (settings.value.doubleTapAction) {
            DoubleTapAction.None -> Unit
            DoubleTapAction.ToggleBookmark -> toggleBookmarkAtCurrentOffset()
            DoubleTapAction.ToggleAutoTurn -> toggleAutoTurn()
            DoubleTapAction.ToggleTheme -> cycleThemeMode()
        }
    }

    fun handleTapAction(action: ReaderTapAction) {
        when (action) {
            ReaderTapAction.ToggleBookmark -> toggleBookmarkAtCurrentOffset()
            ReaderTapAction.ToggleAutoTurn -> toggleAutoTurn()
            ReaderTapAction.ToggleTheme -> cycleThemeMode()
            ReaderTapAction.ToggleTts -> toggleTtsPlayPause()
            else -> Unit
        }
    }

    fun updateProgress(
        chapterIndex: Int,
        charOffset: Int,
        chapterProgress: Float = 0f,
        currentPage: Int = 1,
        totalPages: Int = 0,
        immediate: Boolean = false,
        epoch: Long = 0L,
        snippet: String = ""
    ) {
        if (charOffset == Int.MAX_VALUE) return

        val state = _uiState.value
        if (state.chapters.isNotEmpty() && chapterIndex !in state.chapters.indices) {
            return
        }

        when (val phase = state.navigationPhase) {
            is ReaderNavigationPhase.Seeking -> {
                if (epoch != phase.epoch || chapterIndex != phase.targetChapterIndex) {
                    return
                }
            }
            is ReaderNavigationPhase.Idle -> {
                if (chapterIndex != state.currentChapterIndex) {
                    return
                }
                if (!immediate && state.isCurrentChapterCover) {
                    return
                }
            }
        }

        val percent = ReaderSeekMath.calculateGlobalProgress(
            chapterIndex = chapterIndex,
            chapterProgress = chapterProgress,
            chapterByteOffsets = state.chapterByteOffsets,
            totalBytes = state.totalBytes
        )

        if (totalPages > 0 && !state.isChapterCover(chapterIndex)) {
            chapterPageCounts[chapterIndex] = totalPages
        }

        _uiState.update { current ->
            val resolvedCurrentPage = if (currentPage > 0) currentPage else current.currentPage
            val resolvedTotalPages = if (totalPages > 0) totalPages else current.totalPages
            val validChapter = current.chapters.isEmpty() || chapterIndex in current.chapters.indices
            val updatedPhase = when (val currentPhase = current.navigationPhase) {
                is ReaderNavigationPhase.Idle -> ReaderNavigationPhase.Idle(
                    confirmedChapterIndex = if (validChapter) chapterIndex else currentPhase.confirmedChapterIndex
                )
                is ReaderNavigationPhase.Seeking -> currentPhase
            }
            current.copy(
                currentChapterIndex = if (current.navigationPhase is ReaderNavigationPhase.Idle && chapterIndex in current.chapters.indices) {
                    chapterIndex
                } else {
                    current.currentChapterIndex
                },
                navigationPhase = updatedPhase,
                currentProgressPercent = percent,
                currentChapterProgress = chapterProgress,
                currentCharOffset = charOffset,
                currentSnippet = snippet.ifBlank {
                    if (chapterIndex == current.currentChapterIndex) current.currentSnippet else ""
                },
                currentPage = resolvedCurrentPage,
                totalPages = resolvedTotalPages
            )
        }
        updateSessionChapter(chapterIndex)
        val now = clockMillis()
        commitReadProgressIfEligible(now, chapterIndex, charOffset, chapterProgress, percent)
        if (!state.isChapterCover(chapterIndex)) {
            if (immediate || state.navigationPhase is ReaderNavigationPhase.Seeking) {
                paceTracker.resetAnchor(now, percent)
            } else {
                val effectiveTotalWords = ReaderStatusBarMath.resolveEffectiveTotalWords(
                    bookWordCount = state.book?.wordCount ?: 0L,
                    totalBytes = state.totalBytes
                )
                val updatedWpm = paceTracker.recordProgress(
                    nowMs = now,
                    totalWords = effectiveTotalWords,
                    progressPercent = percent
                )
                if (updatedWpm != _readingWordsPerMinute.value) {
                    _readingWordsPerMinute.value = updatedWpm
                }
            }
        }

        val progress = ReadingProgress(
            bookId = activeBookId,
            resumeChapterIndex = chapterIndex,
            resumeCharOffset = charOffset,
            resumeChapterProgress = chapterProgress,
            resumeProgressPercent = percent,
            readChapterIndex = readTracker.readChapterIndex,
            readCharOffset = readTracker.readCharOffset,
            readChapterProgress = readTracker.readChapterProgress,
            readProgressPercent = readTracker.readProgressPercent
        )

        if (immediate || now - lastPersistTime >= PROGRESS_PERSIST_INTERVAL_MS) {
            saveProgressJob?.cancel()
            saveProgressJob = null
            lastPersistTime = now
            backgroundScope.launch {
                try {
                    repository.saveProgress(progress)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to save reading progress", t)
                }
            }
        } else {
            saveProgressJob?.cancel()
            saveProgressJob = backgroundScope.launch {
                delay(PROGRESS_PERSIST_DEBOUNCE_MS)
                lastPersistTime = clockMillis()
                try {
                    repository.saveProgress(progress)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to save debounced progress", t)
                }
            }
        }
    }

    fun flushProgress() {
        val pending = currentReadingProgress() ?: return
        saveProgressJob?.cancel()
        saveProgressJob = null
        backgroundScope.launch {
            try {
                repository.saveProgress(pending)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to flush reading progress", t)
            }
        }
    }

    suspend fun resolveImageBytes(urlOrPath: String): ByteArray? {
        val currentBookId = activeBookId
        if (urlOrPath == BOOK_COVER_VIRTUAL_URL) {
            return repository.readCoverBytes(currentBookId)
        }
        val targetPath = ReaderPathMath.normalizePath(
            if (urlOrPath.contains(".epub.local/")) {
                urlOrPath.substringAfter(".epub.local/").substringBefore('?').substringBefore('#')
            } else {
                urlOrPath.substringBefore('?').substringBefore('#')
            }
        )
        if (targetPath.isEmpty()) return null
        return repository.readEpubEntryBytes(currentBookId, targetPath)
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
        val targetId = activeBookId
        return repository.replaceBookCoverFromUri(targetId, sourceUri).onSuccess { updatedBook ->
            if (activeBookId == targetId) {
                _uiState.update { it.copy(book = updatedBook) }
            }
        }
    }

    suspend fun applyCoverFromBytes(rawBytes: ByteArray): Result<Book> {
        val targetId = activeBookId
        return repository.replaceBookCoverFromBytes(targetId, rawBytes).onSuccess { updatedBook ->
            if (activeBookId == targetId) {
                _uiState.update { it.copy(book = updatedBook) }
            }
        }
    }

    suspend fun applyCoverFromRemoteCandidate(candidate: RemoteCoverCandidate): Result<Book> {
        val service = coverSearchService
            ?: return Result.failure(IllegalStateException("Cover search service unavailable"))
        val bytesResult = service.fetchCandidateImageBytes(candidate)
        val bytes = bytesResult.getOrElse { return Result.failure(it) }
        return applyCoverFromBytes(bytes)
    }

    suspend fun restoreOriginalCover(): Result<Book> {
        val targetId = activeBookId
        return repository.restoreOriginalBookCover(targetId).onSuccess { updatedBook ->
            if (activeBookId == targetId) {
                _uiState.update { it.copy(book = updatedBook) }
            }
        }
    }

    fun peekCachedCoverBitmaps(): BookRepository.CoverBitmapBundle? =
        repository.peekCoverBitmaps(activeBookId)

    suspend fun loadCoverBitmaps(reqWidth: Int, reqHeight: Int): BookRepository.CoverBitmapBundle? =
        repository.loadCoverBitmaps(activeBookId, reqWidth, reqHeight)

    fun onChaptersHarvested(illustrations: List<BookIllustration>) {
        val targetId = activeBookId
        val isArchiveBook = _uiState.value.book?.let { BookFormat.isArchiveFormat(it.format) } == true
        if (!isArchiveBook && illustrations.isEmpty()) return
        if (illustrations.isNotEmpty()) {
            _uiState.update { current ->
                if (current.book?.id == targetId && current.illustrations.isEmpty()) {
                    current.copy(illustrations = illustrations)
                } else {
                    current
                }
            }
        }
        backgroundScope.launch {
            repository.saveIllustrations(bookId = targetId, illustrations = illustrations)
        }
    }

    fun updateSettings(newSettings: ReadingSettings) {
        viewModelScope.launch {
            settingsStore.updateSettings(newSettings)
        }
    }
    // endregion

    // region 3. Initialization & Navigation Lifecycle
    private fun loadBook(
        targetBookId: Long,
        landing: BookSwitchLanding,
        explicitInitialChapterIndex: Int?,
        initialSeededSnapshot: SeededReadySnapshot?,
        loadGen: Long
    ) {
        loadBookJob?.cancel()
        loadBookJob = viewModelScope.launch {
            var readySnapshot: SeededReadySnapshot? = initialSeededSnapshot
            if (readySnapshot == null) {
                _uiState.update { it.copy(contentState = BookContentState.Loading) }
            }
            try {
                if (readySnapshot == null) {
                    val (fastBook, fastChapters, fastProgress) = coroutineScope {
                        val bookDef = async { repository.getBook(targetBookId) }
                        val chaptersDef = async { repository.getChapters(targetBookId) }
                        val progressDef = async { repository.getProgress(targetBookId) }
                        Triple(bookDef.await(), chaptersDef.await(), progressDef.await())
                    }
                    if (bookLoadEpoch.get() != loadGen || activeBookId != targetBookId) return@launch
                    if (fastBook != null && fastChapters.isNotEmpty()) {
                        applyStageOneReady(
                            book = fastBook,
                            chapters = fastChapters,
                            progress = fastProgress,
                            landing = landing,
                            explicitInitialChapterIndex = explicitInitialChapterIndex,
                            loadGen = loadGen
                        )
                        readySnapshot = SeededReadySnapshot(fastBook, fastChapters.size, fastProgress)
                    }
                }

                val freshBook = ensureBook(targetBookId)
                if (bookLoadEpoch.get() != loadGen || activeBookId != targetBookId) return@launch
                if (freshBook == null) {
                    applyBookNotFoundState()
                    return@launch
                }
                if (readySnapshot != null && readySnapshot.matchesBook(freshBook)) {
                    beginReadingSessionIfReady()
                    return@launch
                }

                val (chapters, progress) = coroutineScope {
                    val chaptersDef = async { repository.getChapters(targetBookId) }
                    val progressDef = async { repository.getProgress(targetBookId) }
                    chaptersDef.await() to progressDef.await()
                }
                if (bookLoadEpoch.get() != loadGen || activeBookId != targetBookId) return@launch
                if (chapters.isEmpty()) {
                    applyEmptyChaptersState(freshBook)
                    return@launch
                }
                applyStageOneReady(
                    book = freshBook,
                    chapters = chapters,
                    progress = progress,
                    landing = landing,
                    explicitInitialChapterIndex = explicitInitialChapterIndex,
                    loadGen = loadGen
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (bookLoadEpoch.get() != loadGen || activeBookId != targetBookId) return@launch
                Log.e(TAG, "Failed to load book $targetBookId", t)
                if (readySnapshot == null) {
                    _uiState.update { current ->
                        current.copy(
                            contentState = BookContentState.Error(BookContentErrorReason.LoadFailed(t.message))
                        )
                    }
                    resetPendingSessionOnLoadAbort()
                }
            }
        }
    }

    private fun applyStageOneReady(
        book: Book,
        chapters: List<Chapter>,
        progress: ReadingProgress?,
        landing: BookSwitchLanding,
        explicitInitialChapterIndex: Int?,
        loadGen: Long
    ) {
        val isSkeuomorphic = bookshelfSettingsStore.settingsState.value.skeuomorphicCover
        val readyState = buildStageOneReadyState(
            book = book,
            chapters = chapters,
            progress = progress,
            isSkeuomorphic = isSkeuomorphic,
            landing = landing,
            explicitInitialChapterIndex = explicitInitialChapterIndex
        )
        _uiState.value = readyState
        syncPaceBaselineIfNeeded(book, readyState.currentProgressPercent)
        val seekingPhase = readyState.navigationPhase as? ReaderNavigationPhase.Seeking
        if (seekingPhase != null) {
            startNavigationWatchdog(seekingPhase.epoch)
        } else if (landing == BookSwitchLanding.Start) {
            updateProgress(
                chapterIndex = readyState.currentChapterIndex,
                charOffset = 0,
                chapterProgress = 0f,
                currentPage = 1,
                totalPages = readyState.totalPages,
                immediate = true
            )
        }
        beginReadingSessionIfReady()
        launchStageTwoMetadataEnrichment(book, chapters, loadGen)
    }

    private fun applyBookNotFoundState() {
        _uiState.update { current ->
            current.copy(
                book = null,
                chapters = emptyList(),
                tocTree = emptyList(),
                illustrations = emptyList(),
                contentState = BookContentState.Error(BookContentErrorReason.NotFound)
            )
        }
        resetPendingSessionOnLoadAbort()
    }

    private fun applyEmptyChaptersState(book: Book) {
        chapterPageCounts.clear()
        _uiState.update { current ->
            current.copy(
                book = book,
                chapters = emptyList(),
                tocTree = emptyList(),
                illustrations = emptyList(),
                chapterByteOffsets = LongArray(0),
                totalBytes = 1L,
                currentChapterIndex = 0,
                initialCharOffset = 0,
                initialChapterProgress = 0f,
                targetImagePath = null,
                navigationPhase = ReaderNavigationPhase.Idle(0),
                currentPage = 1,
                totalPages = 0,
                currentProgressPercent = 0f,
                currentChapterProgress = 0f,
                currentCharOffset = 0,
                contentState = BookContentState.Empty,
                chapterBreakpoints = FloatArray(0),
                visibleDividers = emptyList()
            )
        }
        resetPendingSessionOnLoadAbort()
    }

    private fun buildStageOneReadyState(
        book: Book,
        chapters: List<Chapter>,
        progress: ReadingProgress?,
        isSkeuomorphic: Boolean,
        landing: BookSwitchLanding,
        explicitInitialChapterIndex: Int?
    ): ReaderUiState {
        readTracker.restore(
            chapterIndex = progress?.readChapterIndex ?: 0,
            charOffset = progress?.readCharOffset ?: 0,
            chapterProgress = progress?.readChapterProgress ?: 0f,
            progressPercent = progress?.readProgressPercent ?: 0f
        )

        val (offsets, totalBytes) = ReaderSeekMath.calculateOffsets(chapters)
        return when (landing) {
            BookSwitchLanding.Start -> buildStartReadyState(book, chapters, offsets, totalBytes, isSkeuomorphic)
            BookSwitchLanding.End -> buildEndReadyState(book, chapters, offsets, totalBytes, isSkeuomorphic)
            BookSwitchLanding.Resume -> buildResumeReadyState(
                book = book,
                chapters = chapters,
                progress = progress,
                offsets = offsets,
                totalBytes = totalBytes,
                isSkeuomorphic = isSkeuomorphic,
                explicitInitialChapterIndex = explicitInitialChapterIndex
            )
        }
    }

    private fun buildStartReadyState(
        book: Book,
        chapters: List<Chapter>,
        offsets: LongArray,
        totalBytes: Long,
        isSkeuomorphic: Boolean
    ): ReaderUiState = ReaderUiState(
        book = book,
        chapters = chapters,
        tocTree = book.tocTree,
        chapterByteOffsets = offsets,
        totalBytes = totalBytes,
        currentChapterIndex = 0,
        initialCharOffset = 0,
        initialChapterProgress = 0f,
        navigationPhase = ReaderNavigationPhase.Idle(confirmedChapterIndex = 0),
        currentProgressPercent = 0f,
        currentChapterProgress = 0f,
        currentCharOffset = 0,
        contentState = BookContentState.Ready,
        isSkeuomorphicCover = isSkeuomorphic
    )

    private fun buildEndReadyState(
        book: Book,
        chapters: List<Chapter>,
        offsets: LongArray,
        totalBytes: Long,
        isSkeuomorphic: Boolean
    ): ReaderUiState {
        val lastIdx = chapters.lastIndex
        val isLastCover = chapters[lastIdx].isCover || (lastIdx == 0 && book.coverPath != null)
        val targetProgress = if (isLastCover) 0f else 1.0f
        val percent = ReaderSeekMath.calculateGlobalProgress(
            chapterIndex = lastIdx,
            chapterProgress = targetProgress,
            chapterByteOffsets = offsets,
            totalBytes = totalBytes
        )
        val navPhase = if (isLastCover) {
            ReaderNavigationPhase.Idle(confirmedChapterIndex = lastIdx)
        } else {
            ReaderNavigationPhase.Seeking(
                confirmedChapterIndex = lastIdx,
                targetChapterIndex = lastIdx,
                epoch = currentEpoch.incrementAndGet(),
                isResync = false
            )
        }
        return ReaderUiState(
            book = book,
            chapters = chapters,
            tocTree = book.tocTree,
            chapterByteOffsets = offsets,
            totalBytes = totalBytes,
            currentChapterIndex = lastIdx,
            initialCharOffset = if (isLastCover) 0 else Int.MAX_VALUE,
            initialChapterProgress = targetProgress,
            navigationPhase = navPhase,
            currentProgressPercent = percent,
            currentChapterProgress = targetProgress,
            currentCharOffset = 0,
            contentState = BookContentState.Ready,
            isSkeuomorphicCover = isSkeuomorphic
        )
    }

    private fun buildResumeReadyState(
        book: Book,
        chapters: List<Chapter>,
        progress: ReadingProgress?,
        offsets: LongArray,
        totalBytes: Long,
        isSkeuomorphic: Boolean,
        explicitInitialChapterIndex: Int?
    ): ReaderUiState {
        val targetChapter = explicitInitialChapterIndex ?: progress?.resumeChapterIndex
        val chapterIndex = targetChapter?.coerceIn(0, chapters.size - 1) ?: 0
        val isCustomChapter = explicitInitialChapterIndex != null && explicitInitialChapterIndex != progress?.resumeChapterIndex
        val charOffset = if (isCustomChapter) 0 else (progress?.resumeCharOffset ?: 0)
        val chapterProgress = if (isCustomChapter) 0f else (progress?.resumeChapterProgress ?: 0f)
        val progressPercent = if (isCustomChapter) {
            ReaderSeekMath.calculateGlobalProgress(chapterIndex, chapterProgress, offsets, totalBytes)
        } else {
            progress?.resumeProgressPercent ?: 0f
        }
        return ReaderUiState(
            book = book,
            chapters = chapters,
            tocTree = book.tocTree,
            chapterByteOffsets = offsets,
            totalBytes = totalBytes,
            currentChapterIndex = chapterIndex,
            initialCharOffset = charOffset,
            initialChapterProgress = chapterProgress,
            navigationPhase = ReaderNavigationPhase.Idle(confirmedChapterIndex = chapterIndex),
            currentProgressPercent = progressPercent,
            currentChapterProgress = chapterProgress,
            currentCharOffset = charOffset,
            contentState = BookContentState.Ready,
            isSkeuomorphicCover = isSkeuomorphic
        )
    }

    private fun launchStageTwoMetadataEnrichment(
        book: Book,
        chapters: List<Chapter>,
        loadGen: Long
    ) {
        stageTwoJob?.cancel()
        stageTwoJob = viewModelScope.launch(Dispatchers.Default) {
            val ruler = ReaderSeekMath.buildSeekRuler(chapters)
            val fullTocTree = buildFullTocTree(book.tocTree, chapters)
            val parsedIllustrations = book.illustrations

            _uiState.update { current ->
                if (bookLoadEpoch.get() != loadGen || current.book?.id != book.id || current.contentState != BookContentState.Ready) {
                    return@update current
                }
                val recalculatedPercent = ReaderSeekMath.calculateGlobalProgress(
                    chapterIndex = current.currentChapterIndex,
                    chapterProgress = current.currentChapterProgress,
                    chapterByteOffsets = ruler.chapterOffsets,
                    totalBytes = ruler.totalWeight
                )
                current.copy(
                    chapterByteOffsets = ruler.chapterOffsets,
                    totalBytes = ruler.totalWeight,
                    currentProgressPercent = recalculatedPercent,
                    chapterBreakpoints = ruler.breakpoints,
                    visibleDividers = ruler.staticDividers,
                    tocTree = fullTocTree,
                    illustrations = parsedIllustrations
                )
            }
        }
    }

    fun onNavigationAck(
        requestId: Long,
        chapterIndex: Int,
        success: Boolean = true,
        error: String? = null
    ) {
        val current = _uiState.value
        val phase = current.navigationPhase as? ReaderNavigationPhase.Seeking ?: return
        if (requestId != phase.epoch) return
        if (success && chapterIndex != phase.targetChapterIndex) return

        watchdogJob?.cancel()
        watchdogJob = null

        if (success) {
            _uiState.update { state ->
                val latestPhase = state.navigationPhase as? ReaderNavigationPhase.Seeking ?: return@update state
                if (latestPhase.epoch != requestId) return@update state
                state.copy(
                    currentChapterIndex = chapterIndex,
                    targetImagePath = null,
                    navigationPhase = ReaderNavigationPhase.Idle(confirmedChapterIndex = chapterIndex)
                )
            }
        } else {
            val confirmedChapter = if (current.chapters.isEmpty()) {
                phase.confirmedChapterIndex
            } else {
                phase.confirmedChapterIndex.coerceIn(0, current.chapters.size - 1)
            }
            val (fallbackPage, fallbackTotalPages) = if (current.chapters.isEmpty()) {
                1 to 0
            } else {
                resolveInitialPageForChapter(
                    chapterIndex = confirmedChapter,
                    targetChapterProgress = 0f,
                    isToEnd = false
                )
            }
            val fallbackPercent = ReaderSeekMath.calculateGlobalProgress(
                chapterIndex = confirmedChapter,
                chapterProgress = 0f,
                chapterByteOffsets = current.chapterByteOffsets,
                totalBytes = current.totalBytes
            )
            _uiState.update { state ->
                val latestPhase = state.navigationPhase as? ReaderNavigationPhase.Seeking ?: return@update state
                if (latestPhase.epoch != requestId) return@update state
                state.copy(
                    currentChapterIndex = confirmedChapter,
                    initialCharOffset = 0,
                    initialChapterProgress = 0f,
                    targetImagePath = null,
                    currentProgressPercent = fallbackPercent,
                    currentChapterProgress = 0f,
                    currentCharOffset = 0,
                    currentPage = fallbackPage,
                    totalPages = fallbackTotalPages,
                    navigationPhase = ReaderNavigationPhase.Idle(confirmedChapterIndex = confirmedChapter)
                )
            }
            updateSessionChapter(confirmedChapter)
            flushProgress()
            Log.w(TAG, "Navigation failed for requestId=$requestId, chapter=$chapterIndex (rolled back to $confirmedChapter): $error")
        }
    }

    private fun startNavigationWatchdog(epoch: Long) {
        watchdogJob?.cancel()
        watchdogJob = viewModelScope.launch {
            delay(navigationWatchdogTimeoutMs)
            val current = _uiState.value
            val phase = current.navigationPhase as? ReaderNavigationPhase.Seeking ?: return@launch
            if (phase.epoch != epoch) return@launch

            watchdogJob = null
            val confirmedChapter = if (current.chapters.isEmpty()) {
                phase.confirmedChapterIndex
            } else {
                phase.confirmedChapterIndex.coerceIn(0, current.chapters.size - 1)
            }
            val isTargetCover = current.isChapterCover(phase.targetChapterIndex)
            val (fallbackPage, fallbackTotalPages) = if (current.chapters.isEmpty()) {
                1 to 0
            } else {
                resolveInitialPageForChapter(
                    chapterIndex = confirmedChapter,
                    targetChapterProgress = 0f,
                    isToEnd = false
                )
            }
            val fallbackPercent = ReaderSeekMath.calculateGlobalProgress(
                chapterIndex = confirmedChapter,
                chapterProgress = 0f,
                chapterByteOffsets = current.chapterByteOffsets,
                totalBytes = current.totalBytes
            )

            if (!phase.isResync && !isTargetCover) {
                val resyncEpoch = currentEpoch.incrementAndGet()
                _uiState.update { state ->
                    val latestPhase = state.navigationPhase as? ReaderNavigationPhase.Seeking ?: return@update state
                    if (latestPhase.epoch != epoch) return@update state
                    state.copy(
                        currentChapterIndex = confirmedChapter,
                        initialCharOffset = 0,
                        initialChapterProgress = 0f,
                        targetImagePath = null,
                        currentProgressPercent = fallbackPercent,
                        currentChapterProgress = 0f,
                        currentCharOffset = 0,
                        currentPage = fallbackPage,
                        totalPages = fallbackTotalPages,
                        navigationPhase = ReaderNavigationPhase.Seeking(
                            confirmedChapterIndex = confirmedChapter,
                            targetChapterIndex = confirmedChapter,
                            epoch = resyncEpoch,
                            isResync = true
                        )
                    )
                }
                if ((_uiState.value.navigationPhase as? ReaderNavigationPhase.Seeking)?.epoch == resyncEpoch) {
                    flushProgress()
                    startNavigationWatchdog(resyncEpoch)
                }
            } else {
                _uiState.update { state ->
                    val latestPhase = state.navigationPhase as? ReaderNavigationPhase.Seeking ?: return@update state
                    if (latestPhase.epoch != epoch) return@update state
                    state.copy(
                        currentChapterIndex = confirmedChapter,
                        initialCharOffset = 0,
                        initialChapterProgress = 0f,
                        targetImagePath = null,
                        currentProgressPercent = fallbackPercent,
                        currentChapterProgress = 0f,
                        currentCharOffset = 0,
                        currentPage = fallbackPage,
                        totalPages = fallbackTotalPages,
                        navigationPhase = ReaderNavigationPhase.Idle(confirmedChapterIndex = confirmedChapter)
                    )
                }
                updateSessionChapter(confirmedChapter)
                flushProgress()
            }
        }
    }

    override fun onCleared() {
        val settledSession = settleReadingSessionOnClear()
        watchdogJob?.cancel()
        watchdogJob = null
        jumpHistoryExpiryJob?.cancel()
        jumpHistoryExpiryJob = null
        val pending = currentReadingProgress()
        saveProgressJob?.cancel()
        saveProgressJob = null
        if (pending != null || settledSession != null) {
            backgroundScope.launch {
                try {
                    if (pending != null) {
                        try {
                            repository.saveProgress(pending)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            Log.e(TAG, "Failed to save progress on cleared", t)
                        }
                    }
                    if (settledSession != null) {
                        try {
                            repository.recordReadingSession(settledSession)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            Log.e(TAG, "Failed to record session on cleared", t)
                        }
                    }
                } finally {
                    try {
                        onReadingSessionFinished?.invoke()
                    } finally {
                        backgroundJob.complete()
                    }
                }
            }
        } else {
            try {
                onReadingSessionFinished?.invoke()
            } finally {
                backgroundJob.complete()
            }
        }
    }
    // endregion

    // region 4. Session State Machine & Helpers
    private fun createActiveSession(now: Long, chapterIndex: Int): ReadingSessionState.Active {
        return ReadingSessionState.Active(
            snapshot = ReadingSessionSnapshot(
                startedAt = now,
                startChapterIndex = chapterIndex,
                endChapterIndex = chapterIndex
            ),
            continuousWindowStartedAt = now
        )
    }

    private fun beginReadingSessionIfReady() {
        if (sessionState !== ReadingSessionState.PendingStart) return
        val state = _uiState.value
        if (state.contentState != BookContentState.Ready || state.chapters.isEmpty()) return
        val now = clockMillis()
        sessionState = createActiveSession(now = now, chapterIndex = state.currentChapterIndex)
        syncSessionTimerState(now)
        paceTracker.resetAnchor(now, state.currentProgressPercent)
    }

    private fun resetPendingSessionOnLoadAbort() {
        when (val current = sessionState) {
            ReadingSessionState.Inactive -> Unit
            ReadingSessionState.PendingStart,
            is ReadingSessionState.Active -> {
                sessionState = ReadingSessionState.Inactive
                syncSessionTimerState()
            }
            is ReadingSessionState.GracePaused -> {
                current.commitJob.cancel()
                sessionState = ReadingSessionState.Inactive
                syncSessionTimerState()
            }
        }
    }

    private fun updateSessionChapter(chapterIndex: Int) {
        when (val current = sessionState) {
            is ReadingSessionState.Active -> {
                sessionState = current.copy(snapshot = current.snapshot.copy(endChapterIndex = chapterIndex))
            }
            is ReadingSessionState.GracePaused -> {
                sessionState = current.copy(snapshot = current.snapshot.copy(endChapterIndex = chapterIndex))
            }
            ReadingSessionState.Inactive,
            ReadingSessionState.PendingStart -> Unit
        }
    }

    private fun buildReadingSessionOrNull(
        snapshot: ReadingSessionSnapshot,
        endedAt: Long,
        targetBookId: Long = activeBookId
    ): ReadingSession? {
        if (endedAt - snapshot.startedAt < minSessionDurationMs) return null
        return ReadingSession(
            bookId = targetBookId,
            startedAt = snapshot.startedAt,
            endedAt = endedAt,
            startChapterIndex = snapshot.startChapterIndex,
            endChapterIndex = snapshot.endChapterIndex
        )
    }

    private fun settleReadingSessionOnClear(targetBookId: Long = activeBookId): ReadingSession? {
        val now = clockMillis()
        val snapshotToSettle = when (val current = sessionState) {
            ReadingSessionState.Inactive,
            ReadingSessionState.PendingStart -> {
                sessionState = ReadingSessionState.Inactive
                syncSessionTimerState(now)
                return null
            }
            is ReadingSessionState.Active -> {
                sessionState = ReadingSessionState.Inactive
                syncSessionTimerState(now)
                current.snapshot
            }
            is ReadingSessionState.GracePaused -> {
                current.commitJob.cancel()
                sessionState = ReadingSessionState.Inactive
                syncSessionTimerState(now)
                current.snapshot
            }
        }
        return buildReadingSessionOrNull(snapshotToSettle, endedAt = now, targetBookId = targetBookId)
    }

    private fun syncSessionTimerState(nowMs: Long = clockMillis()) {
        _sessionTimerState.value = when (val current = sessionState) {
            is ReadingSessionState.Active -> SessionTimerState(
                activeSessionStartedAtMs = current.snapshot.startedAt,
                pausedSessionDurationMs = 0L
            )
            is ReadingSessionState.GracePaused -> SessionTimerState(
                activeSessionStartedAtMs = null,
                pausedSessionDurationMs = (nowMs - current.snapshot.startedAt).coerceAtLeast(0L)
            )
            ReadingSessionState.Inactive,
            ReadingSessionState.PendingStart -> SessionTimerState()
        }
    }

    private fun syncPaceBaselineIfNeeded(book: Book?, initialProgress: Float) {
        if (book == null || book.id == paceBookId) return
        paceBookId = book.id
        val isVertical = book.resolveWritingLayout(settings.value.writingMode).isVertical
        val baseline = ReaderStatusBarMath.resolveBaselineWordsPerMinute(
            language = book.language,
            bookTitle = book.title,
            isVertical = isVertical
        )
        paceTracker.reset(baseline)
        paceTracker.resetAnchor(clockMillis(), initialProgress)
        _readingWordsPerMinute.value = paceTracker.wordsPerMinute
    }

    private fun currentReadingProgress(targetBookId: Long = activeBookId): ReadingProgress? {
        val state = _uiState.value
        if (state.contentState != BookContentState.Ready || state.chapters.isEmpty()) return null
        return ReadingProgress(
            bookId = targetBookId,
            resumeChapterIndex = state.currentChapterIndex,
            resumeCharOffset = state.currentCharOffset,
            resumeChapterProgress = state.currentChapterProgress,
            resumeProgressPercent = state.currentProgressPercent,
            readChapterIndex = readTracker.readChapterIndex,
            readCharOffset = readTracker.readCharOffset,
            readChapterProgress = readTracker.readChapterProgress,
            readProgressPercent = readTracker.readProgressPercent
        )
    }

    private fun activeContinuousWindowStartedAt(): Long? {
        return (sessionState as? ReadingSessionState.Active)?.continuousWindowStartedAt
    }

    private fun resetContinuousReading() {
        val now = clockMillis()
        when (val current = sessionState) {
            ReadingSessionState.Inactive,
            ReadingSessionState.PendingStart -> Unit
            is ReadingSessionState.Active -> {
                sessionState = current.copy(continuousWindowStartedAt = now)
            }
            is ReadingSessionState.GracePaused -> {
                sessionState = current.copy(continuousWindowStartedAt = null)
            }
        }
    }

    private fun commitReadProgressIfEligible(
        now: Long,
        chapterIndex: Int,
        charOffset: Int,
        chapterProgress: Float,
        percent: Float
    ) {
        readTracker.tryCommit(
            continuousWindowStartedAt = activeContinuousWindowStartedAt(),
            now = now,
            chapterIndex = chapterIndex,
            charOffset = charOffset,
            chapterProgress = chapterProgress,
            progressPercent = percent
        )
    }

    private fun resolveInitialPageForChapter(
        chapterIndex: Int,
        targetChapterProgress: Float,
        isToEnd: Boolean
    ): Pair<Int, Int> {
        val cachedTotal = chapterPageCounts[chapterIndex] ?: 0
        if (cachedTotal <= 0) return Pair(1, 0)
        val initialPage = when {
            isToEnd -> cachedTotal
            targetChapterProgress > 0f -> ((targetChapterProgress.coerceIn(0f, 1f) * (cachedTotal - 1)).roundToInt() + 1).coerceIn(1, cachedTotal)
            else -> 1
        }
        return Pair(initialPage, cachedTotal)
    }

    internal fun cachedChapterPageCount(chapterIndex: Int): Int? = chapterPageCounts[chapterIndex]

    private data class SeededReadySnapshot(
        val book: Book,
        val chapterCount: Int,
        val progress: ReadingProgress?,
    ) {
        fun matchesBook(candidate: Book): Boolean =
            book.fileHash == candidate.fileHash &&
                book.fileSize == candidate.fileSize &&
                book.fileLastModified == candidate.fileLastModified &&
                book.coverPath == candidate.coverPath &&
                book.title == candidate.title &&
                book.totalChapters == candidate.totalChapters
    }

    private data class SessionTimerState(
        val activeSessionStartedAtMs: Long? = null,
        val pausedSessionDurationMs: Long = 0L
    )

    private data class ReadingSessionSnapshot(
        val startedAt: Long,
        val startChapterIndex: Int,
        val endChapterIndex: Int
    )

    private sealed interface ReadingSessionState {
        data object Inactive : ReadingSessionState
        data object PendingStart : ReadingSessionState
        data class Active(
            val snapshot: ReadingSessionSnapshot,
            val continuousWindowStartedAt: Long
        ) : ReadingSessionState
        data class GracePaused(
            val snapshot: ReadingSessionSnapshot,
            val continuousWindowStartedAt: Long?,
            val commitJob: Job
        ) : ReadingSessionState
    }
    // endregion
}

class ContinuousReadingTracker(
    private val minContinuousMs: Long = DEFAULT_MIN_CONTINUOUS_MS
) {
    companion object {
        const val DEFAULT_MIN_CONTINUOUS_MS = 30_000L
    }

    private var chapterIndex: Int = 0
    private var charOffset: Int = 0
    private var chapterProgress: Float = 0f
    private var progressPercent: Float = 0f

    val readChapterIndex: Int get() = chapterIndex
    val readCharOffset: Int get() = charOffset
    val readChapterProgress: Float get() = chapterProgress
    val readProgressPercent: Float get() = progressPercent

    fun restore(
        chapterIndex: Int,
        charOffset: Int,
        chapterProgress: Float,
        progressPercent: Float
    ) {
        this.chapterIndex = chapterIndex
        this.charOffset = charOffset
        this.chapterProgress = chapterProgress
        this.progressPercent = progressPercent
    }

    fun isContinuousReadingQualified(
        continuousWindowStartedAt: Long?,
        now: Long
    ): Boolean {
        val startedAt = continuousWindowStartedAt ?: return false
        return now - startedAt >= minContinuousMs
    }

    fun tryCommit(
        continuousWindowStartedAt: Long?,
        now: Long,
        chapterIndex: Int,
        charOffset: Int,
        chapterProgress: Float,
        progressPercent: Float
    ): Boolean {
        if (!isContinuousReadingQualified(continuousWindowStartedAt, now)) return false
        if (!(progressPercent > this.progressPercent)) return false

        this.chapterIndex = chapterIndex
        this.charOffset = charOffset
        this.chapterProgress = chapterProgress
        this.progressPercent = progressPercent
        return true
    }
}
