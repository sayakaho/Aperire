package com.dollchestra.aperire.ui.reader

import android.app.Application
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.preferences.BookshelfSettingsStore
import com.dollchestra.aperire.data.preferences.ReadingSettingsStore
import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.data.repository.AnnotationRepository
import com.dollchestra.aperire.data.repository.BookLibraryService
import com.dollchestra.aperire.data.repository.BookRepository
import android.graphics.Bitmap
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.Highlight
import com.dollchestra.aperire.domain.book.HighlightStyle
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.domain.book.buildFullTocTree
import com.dollchestra.aperire.domain.book.matchesOffset
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.reader.DoubleTapAction
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.library.ReadingSession
import com.dollchestra.aperire.domain.reader.ReadingThemePreset
import com.dollchestra.aperire.domain.reader.ReaderDockAction
import com.dollchestra.aperire.domain.reader.ReaderPathMath
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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


/**
 * 阅读器屏幕核心业务与排版生命周期控制器。
 *
 * 承担职责：
 * 1. 负责书籍元数据、章节列表与全量目录树的异步分段加载；
 * 2. 统筹单向递增代际寻址状态机（Epoch-based Seeking），配合 [NAVIGATION_WATCHDOG_TIMEOUT_MS] 看门狗定时器确保跨引擎导航自愈；
 * 3. 维护连续活跃阅读会话（[ReadingSession]）计时与单调防回退已读进度（[ContinuousReadingTracker]）的节流持久化；
 * 4. 集中管理高亮书签增删、自动翻页调度、主题轮换以及底层 [EpubArchive] 资源句柄的释放。
 * 边界声明：不参与 Compose 离线文本度量或 WebView 内部 DOM 的具体排版渲染。
 *
 * 属于 ViewModel 架构层组件，生命周期绑定于阅读器导航路由。
 * UI 状态通过 [_uiState] 在主线程发布；文件 I/O 与数据库写入统一分发至 [Dispatchers.IO] 与 [backgroundScope]；
 * 书签操作具备 [Mutex] 互斥防并发重入保证，EpubArchive 采用内部锁确保跨线程解压安全。
 */
class ReaderViewModel(
    val bookId: Long,
    val initialChapterIndex: Int? = null,
    private val repository: BookRepository,
    private val annotationRepository: AnnotationRepository,
    private val bookLibraryService: BookLibraryService,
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
        repository = AppDataRegistry.bookRepository(application),
        annotationRepository = AppDataRegistry.annotationRepository(application),
        bookLibraryService = AppDataRegistry.bookLibraryService(application),
        settingsStore = AppDataRegistry.readingSettingsStore(application),
        bookshelfSettingsStore = AppDataRegistry.bookshelfSettingsStore(application)
    )

    companion object {
        private const val TAG = "ReaderViewModel"
        const val NAVIGATION_WATCHDOG_TIMEOUT_MS = 5000L
        private const val MIN_READING_SESSION_DURATION_MS = 10_000L

        /**
         * 构建携带 [bookId] 与 [initialChapterIndex] 运行时参数的 ViewModel 工厂。
         */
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
    private val currentEpoch = java.util.concurrent.atomic.AtomicLong(1L)
    @Volatile
    private var activePendingEpoch: Long = 0L
    @Volatile
    private var pendingTargetChapter: Int = -1
    @Volatile
    private var lastConfirmedChapterIndex: Int = initialChapterIndex ?: 0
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
     * 恢复活跃阅读会话计时。
     *
     * 标记阅读界面进入活跃前台交互态，当书籍与章节初始化完毕后触发起始锚点记录，
     * 并重置连续阅读计时窗口。
     */
    fun resumeReadingSession() {
        sessionResumeRequested = true
        beginReadingSessionIfReady()
        readTracker.restartContinuousWindow(System.currentTimeMillis())
    }

    /**
     * 暂停或挂起当前活跃阅读会话。
     *
     * 停止连续有效阅读窗口判定，计算本次会话持续时长；
     * 若持续时间超过 [MIN_READING_SESSION_DURATION_MS]，则构造 [ReadingSession]
     * 异步派发至后台作用域执行持久化落库。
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

    /**
     * 获取或延迟初始化当前电子书的 EPUB 归档解压句柄。
     */
    private fun getOrCreateEpubArchive(): EpubArchive? {
        val uri = _uiState.value.book?.fileUri ?: return null
        return epubArchive ?: synchronized(archiveLock) {
            epubArchive ?: runCatching { repository.openEpubArchive(uri) }.getOrNull().also { epubArchive = it }
        }
    }

    /**
     * 按相对路径提取并读取 EPUB 归档内部资源原始字节流（供大图查看器等 UI 组件按需消费）。
     */
    fun resolveImageBytes(urlOrPath: String): ByteArray? {
        val archive = getOrCreateEpubArchive() ?: return null
        val targetPath = ReaderPathMath.normalizePath(
            if (urlOrPath.contains(".epub.local/")) {
                urlOrPath.substringAfter(".epub.local/").substringBefore('?').substringBefore('#')
            } else {
                urlOrPath.substringBefore('?').substringBefore('#')
            }
        )
        return if (targetPath.isNotEmpty() && archive.hasEntry(targetPath)) {
            runCatching { archive.readBytes(targetPath) }.getOrNull()
        } else {
            null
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

    val highlights: StateFlow<List<Highlight>> = annotationRepository.getHighlights(bookId).stateIn(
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
        viewModelScope.launch {
            var lastLayoutSignature: Int? = null
            settingsStore.settingsFlow.collect { readingSettings ->
                val currentSig = readingSettings.computeLayoutSignature()
                if (lastLayoutSignature != null && lastLayoutSignature != currentSig) {
                    _uiState.update { it.copy(chapterPageCounts = emptyMap()) }
                }
                lastLayoutSignature = currentSig
            }
        }
        loadBook()
    }

    private fun loadBook() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            var book = bookLibraryService.ensureFreshBook(bookId) ?: error("Book $bookId not found")
            if (book.format.equals("epub", ignoreCase = true) && book.coverPath == null) {
                val coverFile = repository.getOrExtractCoverFile(bookId)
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
                val ruler = ReaderSeekMath.buildSeekRuler(chapters)

                val fullTocTree = buildFullTocTree(book.tocTree, chapters)

                val parsedIllustrations = book.illustrations

                _uiState.update { current ->
                    current.copy(
                        chapterByteOffsets = ruler.chapterOffsets,
                        totalBytes = ruler.totalWeight,
                        chapterBreakpoints = ruler.breakpoints,
                        visibleDividers = ruler.staticDividers,
                        tocTree = fullTocTree,
                        illustrations = parsedIllustrations
                    )
                }
            }

            viewModelScope.launch {
                annotationRepository.getHighlights(bookId).collect { list ->
                    _uiState.update { current ->
                        current.copy(
                            allHighlights = list,
                            currentChapterHighlights = list.filter { it.chapterIndex == current.currentChapterIndex }
                        )
                    }
                }
            }
        }
    }

    /**
     * 响应渲染引擎完成寻址/翻页后的握手确认回调（ACK）。
     *
     * 验证代际 [requestId]，若匹配或超过当前挂起代数，则清理看门狗定时器并解除全局寻址互斥锁。
     * 若 [success] 为 false，则执行状态回滚，将 [ReaderUiState.currentChapterIndex] 回退到 [lastConfirmedChapterIndex]，
     * 并将 [activePendingEpoch] 复位，避免状态机假成功导致界面卡死。
     */
    fun onNavigationAck(
        requestId: Long,
        chapterIndex: Int,
        success: Boolean = true,
        error: String? = null
    ) {
        if (requestId >= activePendingEpoch && activePendingEpoch != 0L) {
            activePendingEpoch = 0L
            pendingTargetChapter = -1
            watchdogJob?.cancel()
            watchdogJob = null
            if (!success) {
                val rollbackIndex = lastConfirmedChapterIndex
                _uiState.update {
                    it.copy(
                        currentChapterIndex = rollbackIndex,
                        seekRequestId = 0L,
                        targetImagePath = null
                    )
                }
                runCatching {
                    Log.w(TAG, "Navigation failed for requestId=$requestId, chapter=$chapterIndex (rolled back to $rollbackIndex): $error")
                }
            } else {
                lastConfirmedChapterIndex = chapterIndex
                if (_uiState.value.seekRequestId == requestId) {
                    _uiState.update { it.copy(seekRequestId = 0L, targetImagePath = null) }
                }
            }
        }
    }

    /**
     * 逆向切章并直接定位至目标章节末尾（最后一页）。
     */
    fun switchChapterToLastPage(chapterIndex: Int) {
        val isCover = _uiState.value.chapters.getOrNull(chapterIndex)?.isCover == true
        if (isCover) {
            switchChapter(chapterIndex, targetCharOffset = 0, targetChapterProgress = 0f, isJump = false)
        } else {
            switchChapter(chapterIndex, targetCharOffset = Int.MAX_VALUE, targetChapterProgress = 1.0f, isJump = false)
        }
    }

    /**
     * 执行跨章切换或章内锚点精确定位。
     *
     * 递增代际 Epoch 并激活 [NAVIGATION_WATCHDOG_TIMEOUT_MS] 超时自愈看门狗，
     * 统一通过代际状态机完成状态更新与进度推进。
     */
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

        val rollbackIndex = lastConfirmedChapterIndex
        // Watchdog: 5.0 秒看门狗自动恢复（必须大于 Web 端最大耗时，含 ensureImagesLoaded 1500ms + rAF + IPC 时延）
        watchdogJob?.cancel()
        watchdogJob = viewModelScope.launch {
            delay(NAVIGATION_WATCHDOG_TIMEOUT_MS)
            if (activePendingEpoch == epoch) {
                activePendingEpoch = 0L
                pendingTargetChapter = -1
                if (_uiState.value.seekRequestId == epoch) {
                    _uiState.update {
                        it.copy(
                            seekRequestId = 0L,
                            targetImagePath = null,
                            currentChapterIndex = rollbackIndex
                        )
                    }
                }
            }
        }

        val percent = ReaderSeekMath.calculateGlobalProgress(
            chapterIndex = chapterIndex,
            chapterProgress = targetChapterProgress,
            chapterByteOffsets = _uiState.value.chapterByteOffsets,
            totalBytes = _uiState.value.totalBytes
        )

        val isToEnd = targetCharOffset == Int.MAX_VALUE
        val isCoverChapter = _uiState.value.chapters.getOrNull(chapterIndex)?.isCover == true
        val (initialPage, knownTotalPages) = resolveInitialPageForChapter(
            chapterIndex = chapterIndex,
            targetChapterProgress = if (isCoverChapter) 0f else targetChapterProgress,
            isToEnd = isToEnd,
            cachedPageCounts = _uiState.value.chapterPageCounts
        )

        if (isCoverChapter) {
            activePendingEpoch = 0L
            pendingTargetChapter = -1
            watchdogJob?.cancel()
            watchdogJob = null
        }
        _uiState.update {
            it.copy(
                currentChapterIndex = chapterIndex,
                initialCharOffset = if (isCoverChapter) 0 else targetCharOffset,
                initialChapterProgress = if (isCoverChapter) 0f else targetChapterProgress,
                targetImagePath = if (isCoverChapter) null else targetImagePath,
                currentProgressPercent = percent,
                currentChapterProgress = if (isCoverChapter) 0f else targetChapterProgress,
                currentCharOffset = if (isCoverChapter || isToEnd) 0 else targetCharOffset,
                seekRequestId = if (isCoverChapter) 0L else epoch,
                currentPage = initialPage,
                totalPages = knownTotalPages,
                currentChapterHighlights = it.allHighlights.filter { hl -> hl.chapterIndex == chapterIndex }
            )
        }
        if (!isToEnd || isCoverChapter) {
            updateProgress(
                chapterIndex = chapterIndex,
                charOffset = if (isCoverChapter) 0 else targetCharOffset,
                chapterProgress = if (isCoverChapter) 0f else targetChapterProgress,
                currentPage = initialPage,
                totalPages = knownTotalPages,
                immediate = true
            )
        } else {
            flushProgress()
        }
    }

    private fun resolveInitialPageForChapter(
        chapterIndex: Int,
        targetChapterProgress: Float,
        isToEnd: Boolean,
        cachedPageCounts: Map<Int, Int>
    ): Pair<Int, Int> {
        val cachedTotal = cachedPageCounts[chapterIndex] ?: 0
        if (cachedTotal <= 0) return Pair(1, 0)
        val initialPage = when {
            isToEnd -> cachedTotal
            targetChapterProgress > 0f -> ((targetChapterProgress.coerceIn(0f, 1f) * (cachedTotal - 1)).roundToInt() + 1).coerceIn(1, cachedTotal)
            else -> 1
        }
        return Pair(initialPage, cachedTotal)
    }

    /**
     * 根据全局绝对阅读百分比执行整书跨度寻址。
     *
     * 通过 [ReaderSeekMath] 逆向推导目标章节与章内进度后发起切章。
     */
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

    /**
     * 切换指定字符偏移量处的书签状态（存在则删除，不存在则提取周边正文摘要新增）。
     *
     * 该操作受 [bookmarkMutex] 互斥锁保护，防止快速连击导致重复写入。
     */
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
            val snippet = repository.getChapterSnippet(bookId, chapterIndex, 50, archive = getOrCreateEpubArchive())
                .ifBlank { chapterTitle }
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

    /**
     * 在当前视口所处的字符偏移量位置快捷切换书签状态。
     */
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

    /**
     * 切换阅读器自动滚屏/自动翻页功能开关。
     */
    fun toggleAutoTurn() {
        viewModelScope.launch {
            settingsStore.updateAutoTurnEnabled(!settings.value.autoTurnEnabled)
        }
    }

    fun toggleThemeMode(currentIsDark: Boolean) {
        viewModelScope.launch {
            settingsStore.updateThemeFollowSystem(false)
            settingsStore.updateThemeManualDarkMode(!currentIsDark)
        }
    }

    fun updateDockActionOrder(order: List<ReaderDockAction>) {
        viewModelScope.launch {
            settingsStore.updateDockActionOrder(order)
        }
    }

    fun handleDoubleTap(currentIsDark: Boolean) {
        when (settings.value.doubleTapAction) {
            DoubleTapAction.None -> Unit
            DoubleTapAction.ToggleBookmark -> toggleBookmarkAtCurrentOffset()
            DoubleTapAction.ToggleAutoTurn -> toggleAutoTurn()
            DoubleTapAction.ToggleTheme -> toggleThemeMode(currentIsDark)
        }
    }

    /**
     * 更新阅读进度并调度落盘持久化。
     *
     * 内部具备防抖与节流保护（非即时更新 300ms 延迟写入，最小写盘间隔 3000ms），
     * 同时触发连续阅读计时器判定推进防回退已读进度。
     */
    fun updateProgress(
        chapterIndex: Int,
        charOffset: Int,
        chapterProgress: Float = 0f,
        currentPage: Int = 1,
        totalPages: Int = 0,
        immediate: Boolean = false,
        epoch: Long = 0L
    ) {
        if (charOffset == Int.MAX_VALUE) return

        if (_uiState.value.chapters.isNotEmpty() && chapterIndex !in _uiState.value.chapters.indices) {
            return
        }

        if (!immediate && activePendingEpoch != 0L && epoch != activePendingEpoch) {
            return
        }

        if (!immediate && chapterIndex != _uiState.value.currentChapterIndex) {
            return
        }

        lastConfirmedChapterIndex = chapterIndex

        val isCurrentCover = _uiState.value.chapters.getOrNull(_uiState.value.currentChapterIndex)?.isCover == true
        if (!immediate && isCurrentCover) {
            return
        }

        val percent = ReaderSeekMath.calculateGlobalProgress(
            chapterIndex = chapterIndex,
            chapterProgress = chapterProgress,
            chapterByteOffsets = _uiState.value.chapterByteOffsets,
            totalBytes = _uiState.value.totalBytes
        )

        val targetChapter = _uiState.value.chapters.getOrNull(chapterIndex)
        val isTargetCover = targetChapter?.isCover == true
        val updatedCounts = if (totalPages > 0 && !isTargetCover && _uiState.value.chapterPageCounts[chapterIndex] != totalPages) {
            _uiState.value.chapterPageCounts + (chapterIndex to totalPages)
        } else {
            _uiState.value.chapterPageCounts
        }

        _uiState.update { current ->
            val resolvedCurrentPage = if (currentPage > 0) currentPage else current.currentPage
            val resolvedTotalPages = if (totalPages > 0) totalPages else current.totalPages
            current.copy(
                currentChapterIndex = if (chapterIndex in current.chapters.indices) chapterIndex else current.currentChapterIndex,
                currentProgressPercent = percent,
                currentChapterProgress = chapterProgress,
                currentCharOffset = charOffset,
                currentPage = resolvedCurrentPage,
                totalPages = resolvedTotalPages,
                chapterPageCounts = updatedCounts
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

    /**
     * 取消进行中的延迟持久化任务，立即强制将当前内存进度同步至数据库。
     *
     * 常用在 Activity 生命周期暂停（ON_STOP）或组件销毁交接时刻。
     */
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
                backgroundScope.cancel()
            }
        } else {
            backgroundScope.cancel()
        }
        synchronized(archiveLock) {
            epubArchive?.close()
            epubArchive = null
        }
    }

    /**
     * 异步解码并加载当前图书的封面位图。
     */
    suspend fun loadCoverBitmap(reqWidth: Int, reqHeight: Int): Bitmap? {
        return repository.loadCoverBitmap(bookId, reqWidth, reqHeight)
    }

    /**
     * 响应后台章节预热流水线收获的真实有序画廊与精确字数。
     * 立即更新 UI 状态供画廊抽屉使用，并在后台调度仓储层静默持久化。
     */
    fun onChaptersHarvested(illustrations: List<BookIllustration>, wordCount: Long) {
        if (illustrations.isNotEmpty() || wordCount > 0L) {
            _uiState.update { current ->
                current.copy(
                    illustrations = if (illustrations.isNotEmpty() && current.illustrations.isEmpty()) illustrations else current.illustrations,
                    book = if (wordCount > 0L && (current.book?.wordCount ?: 0L) <= 0L) current.book?.copy(wordCount = wordCount) else current.book
                )
            }
            backgroundScope.launch {
                repository.saveHarvestedMetadata(bookId, illustrations, wordCount)
            }
        }
    }

    /**
     * 更新阅读排版与交互偏好设置。
     */
    fun updateSettings(newSettings: ReadingSettings) {
        viewModelScope.launch {
            settingsStore.updateSettings(newSettings)
        }
    }

    /**
     * 新增用户正文划线批注。
     */
    fun addHighlight(
        colorHex: String,
        selectedText: String,
        startOffset: Int = 0,
        endOffset: Int = 0,
        note: String? = null,
        style: HighlightStyle = HighlightStyle.MARKER,
        anchor: String? = null
    ) {
        val chapterIdx = _uiState.value.currentChapterIndex
        viewModelScope.launch {
            annotationRepository.addHighlight(
                Highlight(
                    bookId = bookId,
                    chapterIndex = chapterIdx,
                    startCharOffset = startOffset,
                    endCharOffset = endOffset,
                    selectedText = selectedText,
                    note = note,
                    colorHex = colorHex,
                    style = style,
                    anchor = anchor
                )
            )
        }
    }

    /**
     * 更新指定划线的用户想法批注。
     */
    fun updateHighlightNote(highlightId: Long, note: String?) {
        viewModelScope.launch {
            annotationRepository.updateNote(highlightId, note)
        }
    }

    /**
     * 更新指定划线的颜色与展现形态。
     */
    fun updateHighlightStyle(highlightId: Long, colorHex: String, style: HighlightStyle = HighlightStyle.MARKER) {
        viewModelScope.launch {
            annotationRepository.updateHighlightStyle(highlightId, colorHex, style)
        }
    }

    /**
     * 寻址并跳转至指定划线位置。
     */
    fun jumpToHighlight(highlight: Highlight) {
        if (_uiState.value.currentChapterIndex != highlight.chapterIndex) {
            switchChapter(
                chapterIndex = highlight.chapterIndex,
                targetCharOffset = highlight.startCharOffset,
                isJump = true
            )
        }
    }

    /**
     * 删除指定划线批注。
     */
    fun deleteHighlight(highlightId: Long) {
        viewModelScope.launch {
            annotationRepository.deleteHighlight(highlightId)
        }
    }
}
