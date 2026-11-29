package com.dollchestra.aperire

import android.app.Activity
import android.content.Context
import android.view.Choreographer
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.preferences.AppearanceSettingsStore
import com.dollchestra.aperire.data.preferences.BookshelfSettingsStore
import com.dollchestra.aperire.data.preferences.ReadingSettingsStore
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.isOpeningAsCover
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import com.dollchestra.aperire.ui.designsystem.theme.parseOptionalHexColor
import com.dollchestra.aperire.ui.designsystem.theme.warmupSeedPresetSwatches
import com.dollchestra.aperire.ui.reader.engine.BookSessionPool
import com.dollchestra.aperire.ui.reader.engine.ReaderEngineWarmup
import com.dollchestra.aperire.ui.settings.AboutSettingsViewModel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/**
 * 进程级分层预热编排器：
 * - Stage 0 (Application): 提前异步暖 SharedPreferences、Room 实例及首屏强依赖偏好存储。
 * - Stage 1 (首帧提交后): 调度阅读器静态资源与 WebView 常驻池，延迟同步后台周期任务避免抢占首屏 I/O。
 * - Stage 2 (设置入口按需): 在进入设置页时并发预热低频设置存储、语言、版本号及色板预览。
 */
object AppWarmupCoordinator {

    private val BACKGROUND_SCHEDULE_SYNC_DELAY = 1_500.milliseconds
    private val STARTUP_REVEAL_WARMUP_FALLBACK = 1_500.milliseconds

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val defaultScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val appWarmed = AtomicBoolean(false)
    private val schedulesSynced = AtomicBoolean(false)
    private val settingsHubWarmed = AtomicBoolean(false)
    private val recentBookWarmed = AtomicBoolean(false)
    private val recentBookEngineWarmed = AtomicBoolean(false)
    private val startupRevealCompleted = AtomicBoolean(false)
    private val readerHandledStartup = AtomicBoolean(false)
    private val inFlightDetailPrewarms = ConcurrentHashMap<Long, Job>()

    @Volatile
    private var recentBookCandidateId: Long = 0L

    fun warmupApplication(context: Context) {
        if (!appWarmed.compareAndSet(false, true)) return
        val appContext = context.applicationContext

        AppearanceSettingsStore.preloadSyncMirror(appContext)
        BookshelfSettingsStore.preloadStartupMirror(appContext)
        ReadingSettingsStore.preloadSyncMirror(appContext)

        ioScope.launch { AppDatabase.getInstance(appContext) }
        ioScope.launch { AppDataRegistry.appearanceSettingsStore(appContext).warmup() }
        ioScope.launch { AppDataRegistry.bookshelfSettingsStore(appContext).warmup() }
        ioScope.launch {
            val readingStore = AppDataRegistry.readingSettingsStore(appContext)
            readingStore.warmup()
            readingStore.settingsFlow.drop(1).collect {
                ReaderEngineWarmup.syncSettingsToPooledShell(appContext)
            }
        }
        ioScope.launch { ReaderEngineWarmup.warmupStaticAssets(appContext) }

        val startupResumeBookId = BookshelfSettingsStore.getStartupResumeReaderBookIdSync(appContext)
        if (startupResumeBookId != null) {
            ReaderEngineWarmup.warmupForImmediateReader(appContext)
            prewarmStartupResumeBook(appContext, startupResumeBookId)
        }
    }

    fun schedulePostFirstFrameWarmup(activity: Activity) {
        val appContext = activity.applicationContext
        val decorView = activity.window?.decorView
        if (decorView == null) {
            onFirstFrameCommitted(appContext)
            return
        }
        decorView.post {
            Choreographer.getInstance().postFrameCallback {
                onFirstFrameCommitted(appContext)
            }
        }
    }

    fun onForeground(context: Context) {
        val appContext = context.applicationContext
        if (startupRevealCompleted.get()) {
            ReaderEngineWarmup.ensurePoolWarmedOnIdle(appContext)
        }

        ioScope.launch {
            val syncSettings = runCatching {
                AppDataRegistry.syncSettingsStore(appContext).settingsFlow.first()
            }.getOrNull() ?: return@launch
            if (!syncSettings.autoSyncEnabled || !syncSettings.autoSyncOnAppStart) return@launch
            if (!syncSettings.autoSyncScope.hasAnySelected) return@launch
            AppDataRegistry.cloudAutoSyncManager(appContext).requestPullOnForeground()
        }
    }

    /** 书架启动揭幕动画落稳后调用，释放被屏障暂缓的 WebView 池预热，避免冷创建阻塞揭幕帧率。 */
    fun onStartupRevealCompleted(context: Context) {
        val appContext = context.applicationContext
        if (!startupRevealCompleted.compareAndSet(false, true)) return
        ReaderEngineWarmup.warmupOnIdle(appContext)
        val recentId = recentBookCandidateId
        if (recentId > 0L) {
            prewarmRecentBookInEngineOnce(appContext, recentId)
        }
    }

    /** 冷启动直达阅读器时关闭书架揭幕屏障但不额外创建闲置 WebView，避免抢占首屏阅读器主线程。 */
    fun markStartupRevealHandledByReader() {
        readerHandledStartup.set(true)
        startupRevealCompleted.set(true)
    }

    private fun prewarmStartupResumeBook(appContext: Context, bookId: Long) {
        if (!recentBookWarmed.compareAndSet(false, true)) return
        recentBookEngineWarmed.set(true)
        ioScope.launch {
            runCatching {
                val repository = AppDataRegistry.bookRepository(appContext)
                val (book, chapters, progress) = coroutineScope {
                    val bookDeferred = async { repository.getBook(bookId) }
                    val chaptersDeferred = async { repository.getChapters(bookId) }
                    val progressDeferred = async { repository.getProgress(bookId) }
                    Triple(bookDeferred.await(), chaptersDeferred.await(), progressDeferred.await())
                }
                if (book == null) return@launch
                val targetIdx = if (chapters.isNotEmpty()) {
                    (progress?.resumeChapterIndex ?: 0).coerceIn(0, chapters.lastIndex)
                } else {
                    0
                }
                val isOpeningAsCover = book.isOpeningAsCover(targetIdx)
                val minContentIdx = if (chapters.isNotEmpty()) {
                    ReaderSeekMath.resolveMinChapterIndex(chapters)
                } else {
                    0
                }
                val targetIndices = if (chapters.isNotEmpty() && BookFormat.fromExtension(book.format) != null) {
                    buildList {
                        add(targetIdx)
                        if (isOpeningAsCover && targetIdx < minContentIdx && minContentIdx in chapters.indices) {
                            add(minContentIdx)
                        }
                    }
                } else {
                    emptyList()
                }
                coroutineScope {
                    if (isOpeningAsCover) {
                        launch {
                            val metrics = appContext.resources.displayMetrics
                            val reqWidth = metrics.widthPixels.coerceAtLeast(720)
                            val reqHeight = metrics.heightPixels.coerceAtLeast(1280)
                            repository.loadCoverBitmaps(bookId, reqWidth, reqHeight)
                        }
                    }
                    if (targetIndices.isNotEmpty()) {
                        launch {
                            BookSessionPool.prewarmChapters(appContext, book, chapters, targetIndices)
                            val webWarmChapterIdx =
                                if (isOpeningAsCover && targetIdx < minContentIdx && minContentIdx in chapters.indices) {
                                    minContentIdx
                                } else {
                                    targetIdx
                                }
                            ReaderEngineWarmup.prewarmChapterInPooledShell(
                                appContext = appContext,
                                book = book,
                                chapters = chapters,
                                minContentIdx = minContentIdx,
                                chapterIndex = webWarmChapterIdx
                            )
                        }
                    }
                }
            }
        }
    }

    fun warmupSettingsHub(context: Context) {
        if (!settingsHubWarmed.compareAndSet(false, true)) return
        val appContext = context.applicationContext

        ioScope.launch { AppDataRegistry.appLanguageStore(appContext).warmup() }
        ioScope.launch { AboutSettingsViewModel.warmupVersionInfo(appContext) }
        ioScope.launch { AppDataRegistry.bookManagementSettingsStore(appContext).warmup() }
        ioScope.launch { AppDataRegistry.localBackupSettingsStore(appContext).warmup() }
        defaultScope.launch {
            val appearance = AppDataRegistry.appearanceSettingsStore(appContext).settingsState.value.normalized()
            warmupSeedPresetSwatches(
                style = appearance.paletteStyle,
                specVersion = appearance.specVersion,
                contrastLevel = appearance.contrastLevel,
                tertiarySeedColor = parseOptionalHexColor(appearance.tertiarySeedColorHex),
            )
        }
    }

    fun prewarmRecentBookMetadataOnce(context: Context, bookId: Long) {
        if (bookId <= 0L) return
        recentBookCandidateId = bookId
        val appContext = context.applicationContext
        if (recentBookWarmed.compareAndSet(false, true)) {
            ioScope.launch {
                runCatching {
                    val repository = AppDataRegistry.bookRepository(appContext)
                    val book = repository.getBook(bookId)
                    repository.getChapters(bookId)
                    val progress = repository.getProgress(bookId)
                    if (book != null && startupRevealCompleted.get() && !readerHandledStartup.get()) {
                        val resumeIdx = progress?.resumeChapterIndex ?: 0
                        prewarmRecentBookInEngineOnce(appContext, bookId, book.isOpeningAsCover(resumeIdx))
                    }
                }
            }
        } else if (startupRevealCompleted.get() && !readerHandledStartup.get()) {
            prewarmRecentBookInEngineOnce(appContext, bookId)
        }
    }

    /** 书架非直达模式按压卡片时，并发预热详情页所需清单、章节与预模糊底图，消除进详情闪白与 GPU 模糊卡顿。 */
    fun prewarmBookDetail(context: Context, bookId: Long) {
        if (bookId <= 0L) return
        if (inFlightDetailPrewarms[bookId]?.isActive == true) return
        val appContext = context.applicationContext
        val job = ioScope.launch {
            runCatching {
                val repository = AppDataRegistry.bookRepository(appContext)
                val libraryService = AppDataRegistry.bookLibraryService(appContext)
                coroutineScope {
                    val metadataJob = launch { libraryService.ensureBookMetadata(bookId) }
                    val chaptersJob = launch { repository.getChapters(bookId) }
                    launch { repository.getProgress(bookId) }
                    launch {
                        val metrics = appContext.resources.displayMetrics
                        val reqWidth = metrics.widthPixels.coerceAtLeast(720)
                        val reqHeight = metrics.heightPixels.coerceAtLeast(1280)
                        repository.loadCoverBitmaps(bookId, reqWidth, reqHeight)
                    }
                    launch {
                        metadataJob.join()
                        chaptersJob.join()
                        libraryService.ensureBookIllustrations(bookId)
                    }
                }
            }
        }
        inFlightDetailPrewarms[bookId] = job
        job.invokeOnCompletion { inFlightDetailPrewarms.remove(bookId, job) }
    }

    private fun prewarmRecentBookInEngineOnce(
        appContext: Context,
        bookId: Long,
        knownOpeningAsCover: Boolean? = null
    ) {
        if (!recentBookEngineWarmed.compareAndSet(false, true)) return
        ioScope.launch {
            runCatching {
                val isCover = knownOpeningAsCover ?: run {
                    val repository = AppDataRegistry.bookRepository(appContext)
                    val book = repository.getBook(bookId) ?: return@launch
                    val progress = repository.getProgress(bookId)
                    book.isOpeningAsCover(progress?.resumeChapterIndex ?: 0)
                }
                ReaderEngineWarmup.prewarmBook(appContext, bookId, isOpeningAsCover = isCover)
            }
        }
    }

    private fun onFirstFrameCommitted(appContext: Context) {
        if (readerHandledStartup.get()) {
            // 冷启动直达阅读器时由阅读器独占首个 WebView，退出时自动回收到池中，避免额外冷建第二实例。
        } else if (startupRevealCompleted.get()) {
            ReaderEngineWarmup.warmupOnIdle(appContext)
        } else {
            ioScope.launch {
                delay(STARTUP_REVEAL_WARMUP_FALLBACK)
                onStartupRevealCompleted(appContext)
            }
        }

        if (schedulesSynced.compareAndSet(false, true)) {
            ioScope.launch {
                delay(BACKGROUND_SCHEDULE_SYNC_DELAY)
                runCatching {
                    AppDataRegistry.cloudAutoSyncManager(appContext).syncWorkSchedule()
                }
                runCatching {
                    AppDataRegistry.localAutoBackupManager(appContext).syncWorkSchedule()
                }
            }
        }
    }
}
