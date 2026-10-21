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


/**
 * 阅读器屏幕核心业务与排版生命周期控制器。
 *
 * 承担职责：
 * 1. 负责书籍元数据、章节列表、全量目录树与正文内容块（Rich Text IR）的异步分段加载；
 * 2. 统筹单向递增代际寻址状态机（Epoch-based Seeking），配合 [NAVIGATION_WATCHDOG_TIMEOUT_MS] 看门狗定时器确保跨引擎导航自愈；
 * 3. 维护连续活跃阅读会话（[ReadingSession]）计时与单调防回退已读进度（[ContinuousReadingTracker]）的节流持久化；
 * 4. 集中管理高亮书签增删、自动翻页调度、主题轮换以及底层 [EpubArchive] 资源句柄的释放。
 * 边界声明：不参与 Compose 离线文本度量或 WebView 内部 DOM 的具体排版渲染。
 *
 * 属于 ViewModel 架构层组件，生命周期绑定于阅读器导航路由。
 * UI 状态通过 [_uiState] 在主线程发布；文件 I/O 与数据库写入统一分发至 [Dispatchers.IO] 与 [backgroundScope]；
 * 书签操作具备 [Mutex] 互斥防并发重入保证，EpubArchive 采用内部锁确保跨线程解压安全。
 *
 * @param bookId 当前打开的目标图书 ID
 * @param initialChapterIndex 可选的入场初始跳转章节索引
 * @param repository 图书与阅读进度持久化仓储 [BookRepository]
 * @param annotationRepository 批注与书签持久化仓储 [AnnotationRepository]
 * @param contentLoader 图书内容流解析与加载器 [BookContentLoader]
 * @param integrityHealer 图书元数据完整性校验与自愈器 [BookIntegrityHealer]
 * @param settingsStore 阅读器排版偏好存储 [ReadingSettingsStore]
 * @param bookshelfSettingsStore 书架显示偏好存储 [BookshelfSettingsStore]
 * @param backgroundScope 独立于 ViewModel 销毁生命周期的后台写入协程作用域
 */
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

        /**
         * 构建携带 [bookId] 与 [initialChapterIndex] 运行时参数的 ViewModel 工厂。
         *
         * @param application 全局应用程序上下文
         * @param bookId 图书主键 ID
         * @param initialChapterIndex 入场指定跳转章节索引
         * @return 用于实例化的 [ViewModelProvider.Factory]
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
     *
     * @return 成功打开的 [EpubArchive] 实例；若图书未就绪或非 EPUB 格式则返回 null
     */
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

    /**
     * 响应渲染引擎完成寻址/翻页后的握手确认回调（ACK）。
     *
     * 验证代际 [requestId]，若匹配或超过当前挂起代数，则清理看门狗定时器并解除全局寻址互斥锁。
     *
     * @param requestId 渲染端回传的代际请求 ID
     * @param chapterIndex 渲染端完成定位的目标章节索引
     */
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

    /**
     * 逆向切章并直接定位至目标章节末尾（最后一页）。
     *
     * @param chapterIndex 目标章节索引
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
     * 区分 EPUB 虚拟引擎通道与 TXT 离线块加载通道完成状态更新与进度推进。
     *
     * @param chapterIndex 目标章节索引（必须在合法章节范围区间内）
     * @param targetCharOffset 目标字符偏移量（[Int.MAX_VALUE] 表示跳转至章末）
     * @param targetChapterProgress 目标章内百分比（0.0f ~ 1.0f）
     * @param targetImagePath 可选的聚焦插图路径
     * @param isJump 是否属于目录或进度条引起的主动跳读；为 true 时重置连续有效阅读窗口
     * @throws IllegalArgumentException 当 [chapterIndex] 超出章节合法索引区间时抛出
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

    /**
     * 在连续平滑滚动（如垂直滚动模式）或连续手势翻页时响应章节边界穿越更新。
     *
     * @param chapterIndex 当前视图核心可见区域所处的章节索引
     */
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

    /**
     * 更新当前章节内的分页度量状态。
     *
     * @param current 当前所在页码（1-based）
     * @param total 当前章节排版后计算的总页数
     */
    fun updatePageProgress(current: Int, total: Int) {
        _uiState.update {
            it.copy(
                currentPage = current,
                totalPages = total
            )
        }
    }

    /**
     * 根据全局绝对阅读百分比执行整书跨度寻址。
     *
     * 通过 [ReaderSeekMath] 逆向推导目标章节与章内进度后发起切章。
     *
     * @param percent 全局目标进度比例（0.0f ~ 1.0f）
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
     *
     * @param charOffset 书签所锚定的字符偏移量
     * @return 操作完成后若新增了书签返回 true，若删除了既有书签返回 false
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

    /**
     * 在当前视口所处的字符偏移量位置快捷切换书签状态。
     */
    fun toggleBookmarkAtCurrentOffset() {
        val offset = _uiState.value.currentCharOffset
        viewModelScope.launch {
            toggleBookmark(offset)
        }
    }

    /**
     * 切换阅读器自动滚屏/自动翻页功能开关。
     */
    fun toggleAutoTurn() {
        viewModelScope.launch {
            val current = settings.value
            settingsStore.updateSettings(current.copy(autoTurnEnabled = !current.autoTurnEnabled))
        }
    }

    /**
     * 循环切换预设阅读主题色系。
     */
    fun cycleTheme() {
        viewModelScope.launch {
            val current = settings.value
            val presets = ReadingThemePreset.entries
            val currentIndex = presets.indexOf(current.themePreset)
            val nextPreset = presets[(currentIndex + 1) % presets.size]
            settingsStore.updateSettings(current.copy(themePreset = nextPreset))
        }
    }

    /**
     * 更新阅读进度并调度落盘持久化。
     *
     * 内部具备防抖与节流保护（非即时更新 300ms 延迟写入，最小写盘间隔 3000ms），
     * 同时触发连续阅读计时器判定推进防回退已读进度。
     *
     * @param chapterIndex 当前章节索引
     * @param charOffset 当前字符偏移量
     * @param chapterProgress 当前章内浮点阅读进度
     * @param immediate 是否强制跳过节流立即异步写入数据库
     */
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
            }
        }
        synchronized(archiveLock) {
            epubArchive?.close()
            epubArchive = null
        }
    }

    /**
     * 异步解码并加载当前图书的封面位图。
     *
     * @param reqWidth 期望解码的目标像素宽度
     * @param reqHeight 期望解码的目标像素高度
     * @return 成功解码采样的 [Bitmap] 对象；若无封面或解码失败则返回 null
     */
    suspend fun loadCoverBitmap(reqWidth: Int, reqHeight: Int): Bitmap? {
        return contentLoader.loadCoverBitmap(bookId, reqWidth, reqHeight)
    }

    /**
     * 更新阅读排版与交互偏好设置。
     *
     * @param newSettings 待写入持久化存储的新阅读设置对象 [ReadingSettings]
     */
    fun updateSettings(newSettings: ReadingSettings) {
        viewModelScope.launch {
            settingsStore.updateSettings(newSettings)
        }
    }
}
