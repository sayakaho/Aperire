package com.dollchestra.aperire.ui.reader

import android.app.Application
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.datastore.BookshelfSettingsStore
import com.dollchestra.aperire.data.datastore.ReadingSettingsStore
import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.data.repository.AnnotationRepository
import com.dollchestra.aperire.data.repository.BookContentLoader
import com.dollchestra.aperire.data.repository.BookIntegrityHealer
import com.dollchestra.aperire.data.repository.BookRepository
import android.graphics.Bitmap
import com.dollchestra.aperire.data.repository.RepositoryProvider
import com.dollchestra.aperire.domain.model.Bookmark
import com.dollchestra.aperire.domain.model.TocNode
import com.dollchestra.aperire.domain.model.buildFullTocTree
import com.dollchestra.aperire.domain.model.matchesOffset
import com.dollchestra.aperire.domain.model.extractSnippet
import com.dollchestra.aperire.domain.model.ReadingProgress
import com.dollchestra.aperire.domain.model.ReadingSettings
import com.dollchestra.aperire.domain.model.ReadingSession
import com.dollchestra.aperire.domain.model.ReadingThemePreset
import com.dollchestra.aperire.domain.model.reader.ReaderSeekMath
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.abs


class ReaderViewModel(
    val bookId: Long,
    val initialChapterIndex: Int? = null,
    private val repository: BookRepository,
    private val annotationRepository: AnnotationRepository,
    private val contentLoader: BookContentLoader,
    private val integrityHealer: BookIntegrityHealer,
    private val settingsStore: ReadingSettingsStore,
    private val bookshelfSettingsStore: BookshelfSettingsStore,
    private val backgroundScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) : ViewModel() {

    constructor(
        application: Application,
        bookId: Long,
        initialChapterIndex: Int? = null
    ) : this(
        bookId = bookId,
        initialChapterIndex = initialChapterIndex,
        repository = RepositoryProvider.bookRepository(application),
        annotationRepository = RepositoryProvider.annotationRepository(application),
        contentLoader = RepositoryProvider.bookContentLoader(application),
        integrityHealer = RepositoryProvider.bookIntegrityHealer(application),
        settingsStore = RepositoryProvider.readingSettingsStore(application),
        bookshelfSettingsStore = RepositoryProvider.bookshelfSettingsStore(application)
    )

    companion object {
        private const val TAG = "ReaderViewModel"
        const val NAVIGATION_WATCHDOG_TIMEOUT_MS = 5000L
        private const val MIN_READING_SESSION_DURATION_MS = 10_000L

        fun provideFactory(
            application: Application,
            bookId: Long,
            initialChapterIndex: Int? = null
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ReaderViewModel(application, bookId, initialChapterIndex) as T
            }
        }
    }
    private var saveProgressJob: Job? = null
    private var lastPersistTime: Long = 0L
    private var watchdogJob: Job? = null
    private val currentEpoch = java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis())
    @Volatile
    private var activePendingEpoch: Long = 0L
    @Volatile
    private var pendingTargetChapter: Int = -1
    private val bookmarkMutex = Mutex()
    private var epubArchive: EpubArchive? = null
    private val archiveLock = Any()

    @Volatile
    private var sessionResumeRequested = false

    @Volatile
    private var sessionStartedAt: Long? = null

    @Volatile
    private var sessionStartChapterIndex: Int = 0

    @Volatile
    private var sessionEndChapterIndex: Int = 0

    private val readTracker = ContinuousReadingTracker()

    /**
     * 标记阅读界面处于前台，书籍就绪后开始计时。
     */
    fun resumeReadingSession() {
        sessionResumeRequested = true
        beginReadingSessionIfReady()
        readTracker.restartContinuousWindow(System.currentTimeMillis())
    }

    /**
     * 结束当前阅读会话并落库，仅保留达到最小时长的有效会话。
     */
    fun pauseReadingSession() {
        sessionResumeRequested = false
        readTracker.restartContinuousWindow(System.currentTimeMillis(), active = false)
        val startedAt = sessionStartedAt ?: return
        sessionStartedAt = null
        val endedAt = System.currentTimeMillis()
        if (endedAt - startedAt < MIN_READING_SESSION_DURATION_MS) return

        val session = ReadingSession(
            bookId = bookId,
            startedAt = startedAt,
            endedAt = endedAt,
            startChapterIndex = sessionStartChapterIndex,
            endChapterIndex = sessionEndChapterIndex
        )
        backgroundScope.launch {
            runCatching { repository.recordReadingSession(session) }
        }
    }

    private fun beginReadingSessionIfReady() {
        if (!sessionResumeRequested || sessionStartedAt != null) return
        val state = _uiState.value
        if (state.isLoading || state.chapters.isEmpty()) return
        sessionStartedAt = System.currentTimeMillis()
        sessionStartChapterIndex = state.currentChapterIndex
        sessionEndChapterIndex = state.currentChapterIndex
    }

    private fun updateSessionChapter(chapterIndex: Int) {
        if (sessionStartedAt != null) {
            sessionEndChapterIndex = chapterIndex
        }
    }

    fun getOrCreateEpubArchive(): EpubArchive? {
        val uri = _uiState.value.book?.fileUri ?: return null
        return epubArchive ?: synchronized(archiveLock) {
            epubArchive ?: contentLoader.openEpubArchive(uri).also { epubArchive = it }
        }
    }

    private fun currentReadingProgress(): ReadingProgress? {
        val state = _uiState.value
        if (state.isLoading || state.chapters.isEmpty()) return null
        return ReadingProgress(
            bookId = bookId,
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

    private fun resetContinuousReading() {
        readTracker.restartContinuousWindow(
            now = System.currentTimeMillis(),
            active = sessionResumeRequested
        )
    }

    private fun commitReadProgressIfEligible(
        chapterIndex: Int,
        charOffset: Int,
        chapterProgress: Float,
        percent: Float
    ) {
        readTracker.tryCommit(
            now = System.currentTimeMillis(),
            chapterIndex = chapterIndex,
            charOffset = charOffset,
            chapterProgress = chapterProgress,
            progressPercent = percent
        )
    }

    val settings: StateFlow<ReadingSettings> = settingsStore.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ReadingSettings()
    )

    val bookmarks: StateFlow<List<Bookmark>> = annotationRepository.getBookmarks(bookId).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            bookshelfSettingsStore.settingsFlow.collect { bookshelfSettings ->
                _uiState.update { it.copy(isSkeuomorphicCover = bookshelfSettings.skeuomorphicCover) }
            }
        }
        loadBook()
    }

    private fun loadBook() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            var book = integrityHealer.ensureFreshBook(bookId) ?: error("Book $bookId not found")
            if (book.format.equals("epub", ignoreCase = true) && book.coverPath == null) {
                val coverFile = contentLoader.getOrExtractCoverFile(bookId)
                if (coverFile != null) {
                    book = repository.getBook(bookId) ?: book
                }
            }
            val chapters = repository.getChapters(bookId)
            val progress = repository.getProgress(bookId)

            readTracker.restore(
                chapterIndex = progress?.readChapterIndex ?: 0,
                charOffset = progress?.readCharOffset ?: 0,
                chapterProgress = progress?.readChapterProgress ?: 0f,
                progressPercent = progress?.readProgressPercent ?: 0f
            )

            val (offsets, totalBytes) = ReaderSeekMath.calculateOffsets(chapters)

            val targetChapter = initialChapterIndex ?: progress?.resumeChapterIndex
            val chapterIndex = targetChapter?.coerceIn(0, (chapters.size - 1).coerceAtLeast(0)) ?: 0
            val isCustomChapter = initialChapterIndex != null && initialChapterIndex != progress?.resumeChapterIndex
            val charOffset = if (isCustomChapter) 0 else (progress?.resumeCharOffset ?: 0)
            val chapterProgress = if (isCustomChapter) 0f else (progress?.resumeChapterProgress ?: 0f)

            val isEpub = book.format.equals("epub", ignoreCase = true)
            val blocks = if (!isEpub && chapters.isNotEmpty()) {
                runCatching { contentLoader.loadChapterBlocks(bookId, chapterIndex) }.getOrDefault(emptyList())
            } else {
                emptyList()
            }

            val progressPercent = if (isCustomChapter) {
                ReaderSeekMath.calculateGlobalProgress(chapterIndex, chapterProgress, offsets, totalBytes)
            } else {
                progress?.resumeProgressPercent ?: 0f
            }

            val bookshelfSettings = runCatching { bookshelfSettingsStore.settingsFlow.first() }.getOrNull()
            val isSkeuomorphic = bookshelfSettings?.skeuomorphicCover ?: true

            // 阶段一：首屏极速发射核心正文数据，使排版画布与转场第一优先级就绪
            _uiState.value = ReaderUiState(
                book = book,
                chapters = chapters,
                tocTree = if (book.tocTree.isNotEmpty()) book.tocTree else emptyList(),
                chapterByteOffsets = offsets,
                totalBytes = totalBytes,
                currentChapterIndex = chapterIndex,
                currentBlocks = blocks,
                initialCharOffset = charOffset,
                initialChapterProgress = chapterProgress,
                currentProgressPercent = progressPercent,
                currentChapterProgress = chapterProgress,
                currentCharOffset = charOffset,
                isLoading = false,
                isSkeuomorphicCover = isSkeuomorphic,
                chapterBreakpoints = FloatArray(0),
                visibleDividers = emptyList()
            )

            beginReadingSessionIfReady()

            // 阶段二：后台异步预热控制坞分卷标尺与全量目录树，完全不阻塞首屏排版与动画
            viewModelScope.launch(Dispatchers.Default) {
                val effectiveTotalBytes = totalBytes.coerceAtLeast(1L)
                val breakpoints = ReaderSeekMath.calculateBreakpoints(chapters, effectiveTotalBytes)
                val dividers = ReaderSeekMath.filterVisibleDividers(breakpoints, chapters.size)

                val fullTocTree = buildFullTocTree(book.tocTree, chapters)

                val parsedIllustrations = book.illustrations

                _uiState.update { current ->
                    current.copy(
                        chapterBreakpoints = breakpoints,
                        visibleDividers = dividers,
                        tocTree = fullTocTree,
                        illustrations = parsedIllustrations
                    )
                }
            }
        }
    }

    fun onNavigationAck(requestId: Long, chapterIndex: Int) {
        if (requestId >= activePendingEpoch && activePendingEpoch != 0L) {
            activePendingEpoch = 0L
            pendingTargetChapter = -1
            watchdogJob?.cancel()
            watchdogJob = null
            if (_uiState.value.seekRequestId == requestId) {
                _uiState.update { it.copy(seekRequestId = 0L, targetImagePath = null) }
            }
        }
    }

    fun switchChapterToLastPage(chapterIndex: Int) {
        val isCover = _uiState.value.chapters.getOrNull(chapterIndex)?.isCover == true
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
        isJump: Boolean = true
    ) {
        val total = _uiState.value.chapters.size
        require(chapterIndex in 0 until total) { "Chapter index $chapterIndex out of bounds [0, $total)" }

        if (isJump) {
            resetContinuousReading()
        }

        val epoch = currentEpoch.incrementAndGet()
        activePendingEpoch = epoch
        pendingTargetChapter = chapterIndex

        // Watchdog: 5.0 秒看门狗自动恢复（必须大于 Web 端最大耗时，含 ensureImagesLoaded 1500ms + rAF + IPC 时延）
        watchdogJob?.cancel()
        watchdogJob = viewModelScope.launch {
            delay(NAVIGATION_WATCHDOG_TIMEOUT_MS)
            if (activePendingEpoch == epoch) {
                activePendingEpoch = 0L
                pendingTargetChapter = -1
                if (_uiState.value.seekRequestId == epoch) {
                    _uiState.update { it.copy(seekRequestId = 0L, targetImagePath = null) }
                }
            }
        }

        val percent = ReaderSeekMath.calculateGlobalProgress(
            chapterIndex = chapterIndex,
            chapterProgress = targetChapterProgress,
            chapterByteOffsets = _uiState.value.chapterByteOffsets,
            totalBytes = _uiState.value.totalBytes
        )

        val isEpub = _uiState.value.book?.format.equals("epub", ignoreCase = true)
        if (isEpub) {
            val isCover = _uiState.value.chapters.getOrNull(chapterIndex)?.isCover == true
            if (isCover) {
                activePendingEpoch = 0L
                pendingTargetChapter = -1
                watchdogJob?.cancel()
                watchdogJob = null
            }
            _uiState.update {
                it.copy(
                    currentChapterIndex = chapterIndex,
                    initialCharOffset = if (isCover) 0 else targetCharOffset,
                    initialChapterProgress = if (isCover) 0f else targetChapterProgress,
                    targetImagePath = if (isCover) null else targetImagePath,
                    currentProgressPercent = percent,
                    currentChapterProgress = if (isCover) 0f else targetChapterProgress,
                    currentCharOffset = if (isCover || targetCharOffset == Int.MAX_VALUE) 0 else targetCharOffset,
                    seekRequestId = if (isCover) 0L else epoch,
                    currentPage = 1,
                    totalPages = 0
                )
            }
            if (targetCharOffset != Int.MAX_VALUE || isCover) {
                updateProgress(
                    chapterIndex,
                    if (isCover) 0 else targetCharOffset,
                    if (isCover) 0f else targetChapterProgress,
                    immediate = true
                )
            } else {
                flushProgress()
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val blocksResult = runCatching { contentLoader.loadChapterBlocks(bookId, chapterIndex) }
            val blocks = blocksResult.getOrDefault(emptyList())
            // 代际拦截：若在此期间发起了更新的切章操作，丢弃过期的历史块加载
            if (epoch < currentEpoch.get()) return@launch
            _uiState.update {
                it.copy(
                    currentChapterIndex = chapterIndex,
                    currentBlocks = blocks,
                    initialCharOffset = targetCharOffset,
                    initialChapterProgress = targetChapterProgress,
                    currentProgressPercent = percent,
                    currentChapterProgress = targetChapterProgress,
                    currentCharOffset = if (targetCharOffset == Int.MAX_VALUE) 0 else targetCharOffset,
                    seekRequestId = epoch,
                    currentPage = 1,
                    totalPages = 0,
                    isLoading = false
                )
            }
            if (targetCharOffset != Int.MAX_VALUE) {
                updateProgress(chapterIndex, targetCharOffset, targetChapterProgress, immediate = true)
            } else {
                flushProgress()
            }
            // 状态与进度全部提交完毕后才释放锁，防止旧回调在窗口期内覆盖新进度
            activePendingEpoch = 0L
            pendingTargetChapter = -1
            watchdogJob?.cancel()
            watchdogJob = null
        }
    }

    fun updateChapterIndex(chapterIndex: Int) {
        val oldIndex = _uiState.value.currentChapterIndex
        if (oldIndex == chapterIndex) return
        val isCurrentCover = _uiState.value.chapters.getOrNull(oldIndex)?.isCover == true
        if (isCurrentCover) return
        val total = _uiState.value.chapters.size
        if (total <= 0 || chapterIndex !in 0 until total) {
            runCatching {
                Log.w(TAG, "Ignored out-of-bounds chapter index $chapterIndex (total: $total)")
            }
            return
        }
        val isScrollingBackward = chapterIndex < oldIndex
        val estimatedChapterProgress = if (isScrollingBackward) 1.0f else 0.0f
        val percent = ReaderSeekMath.calculateGlobalProgress(
            chapterIndex = chapterIndex,
            chapterProgress = estimatedChapterProgress,
            chapterByteOffsets = _uiState.value.chapterByteOffsets,
            totalBytes = _uiState.value.totalBytes
        )
        _uiState.update {
            it.copy(
                currentChapterIndex = chapterIndex,
                currentProgressPercent = percent,
                currentChapterProgress = estimatedChapterProgress,
                currentCharOffset = if (isScrollingBackward) it.currentCharOffset else 0,
                currentPage = if (isScrollingBackward && it.totalPages > 0) it.totalPages else 1,
                totalPages = it.totalPages
            )
        }
    }

    fun updatePageProgress(current: Int, total: Int) {
        _uiState.update {
            it.copy(
                currentPage = current,
                totalPages = total
            )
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
        val chapterIndex = _uiState.value.currentChapterIndex
        val existingBookmarks = annotationRepository.getBookmarks(bookId).first()
        val found = existingBookmarks.find {
            it.matchesOffset(chapterIndex, charOffset)
        }
        if (found != null) {
            annotationRepository.deleteBookmark(found.id)
            false
        } else {
            val chapterTitle = _uiState.value.chapters.getOrNull(chapterIndex)?.title ?: "Chapter ${chapterIndex + 1}"
            val foundSnippet = _uiState.value.currentBlocks.extractSnippet(charOffset, 50)
            val snippet = foundSnippet?.ifBlank { null }
                ?: contentLoader.getChapterSnippet(bookId, chapterIndex, 50).ifBlank { chapterTitle }
            annotationRepository.addBookmark(
                Bookmark(
                    bookId = bookId,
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

    fun toggleAutoTurn() {
        viewModelScope.launch {
            val current = settings.value
            settingsStore.updateSettings(current.copy(autoTurnEnabled = !current.autoTurnEnabled))
        }
    }

    fun cycleTheme() {
        viewModelScope.launch {
            val current = settings.value
            val presets = ReadingThemePreset.entries
            val currentIndex = presets.indexOf(current.themePreset)
            val nextPreset = presets[(currentIndex + 1) % presets.size]
            settingsStore.updateSettings(current.copy(themePreset = nextPreset))
        }
    }

    fun updateProgress(
        chapterIndex: Int,
        charOffset: Int,
        chapterProgress: Float = 0f,
        immediate: Boolean = false
    ) {
        if (charOffset == Int.MAX_VALUE) return

        if (_uiState.value.chapters.isNotEmpty() && chapterIndex !in _uiState.value.chapters.indices) {
            return
        }

        if (!immediate && activePendingEpoch != 0L) {
            return
        }

        val isCurrentCover = _uiState.value.chapters.getOrNull(_uiState.value.currentChapterIndex)?.isCover == true
        if (!immediate && isCurrentCover) {
            return
        }

        if (!immediate && abs(chapterIndex - _uiState.value.currentChapterIndex) > 1) {
            _uiState.update { it.copy(currentChapterIndex = chapterIndex) }
        }

        val percent = ReaderSeekMath.calculateGlobalProgress(
            chapterIndex = chapterIndex,
            chapterProgress = chapterProgress,
            chapterByteOffsets = _uiState.value.chapterByteOffsets,
            totalBytes = _uiState.value.totalBytes
        )

        _uiState.update {
            it.copy(
                currentChapterIndex = if (chapterIndex in it.chapters.indices) chapterIndex else it.currentChapterIndex,
                currentProgressPercent = percent,
                currentChapterProgress = chapterProgress,
                currentCharOffset = charOffset
            )
        }
        updateSessionChapter(chapterIndex)
        commitReadProgressIfEligible(chapterIndex, charOffset, chapterProgress, percent)

        val progress = ReadingProgress(
            bookId = bookId,
            resumeChapterIndex = chapterIndex,
            resumeCharOffset = charOffset,
            resumeChapterProgress = chapterProgress,
            resumeProgressPercent = percent,
            readChapterIndex = readTracker.readChapterIndex,
            readCharOffset = readTracker.readCharOffset,
            readChapterProgress = readTracker.readChapterProgress,
            readProgressPercent = readTracker.readProgressPercent
        )

        val now = System.currentTimeMillis()
        if (immediate || now - lastPersistTime >= 3000L) {
            saveProgressJob?.cancel()
            saveProgressJob = null
            lastPersistTime = now
            backgroundScope.launch {
                runCatching { repository.saveProgress(progress) }
            }
        } else {
            saveProgressJob?.cancel()
            saveProgressJob = backgroundScope.launch {
                delay(300L)
                lastPersistTime = System.currentTimeMillis()
                runCatching { repository.saveProgress(progress) }
            }
        }
    }

    fun flushProgress() {
        val pending = currentReadingProgress() ?: return
        saveProgressJob?.cancel()
        saveProgressJob = null
        backgroundScope.launch {
            runCatching { repository.saveProgress(pending) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        pauseReadingSession()
        watchdogJob?.cancel()
        watchdogJob = null
        val pending = currentReadingProgress()
        if (pending != null) {
            saveProgressJob?.cancel()
            saveProgressJob = null
            backgroundScope.launch {
                runCatching { repository.saveProgress(pending) }
            }
        }
        synchronized(archiveLock) {
            epubArchive?.close()
            epubArchive = null
        }
    }

    suspend fun loadCoverBitmap(reqWidth: Int, reqHeight: Int): Bitmap? {
        return contentLoader.loadCoverBitmap(bookId, reqWidth, reqHeight)
    }

    fun updateSettings(newSettings: ReadingSettings) {
        viewModelScope.launch {
            settingsStore.updateSettings(newSettings)
        }
    }
}
