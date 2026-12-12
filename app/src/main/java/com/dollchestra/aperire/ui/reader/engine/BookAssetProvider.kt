package com.dollchestra.aperire.ui.reader.engine

import android.content.ComponentCallbacks2
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.webkit.WebResourceResponse
import androidx.collection.LruCache
import com.dollchestra.aperire.data.extension.builder.OnlineChapterBundleFormatter
import com.dollchestra.aperire.data.extension.repo.OnlineChapterAssetLoader
import com.dollchestra.aperire.data.extension.repo.OnlineChapterBundleResult
import com.dollchestra.aperire.data.parser.BookArchive
import com.dollchestra.aperire.data.parser.BookArchiveOpener
import com.dollchestra.aperire.data.parser.ChineseScriptConverter
import com.dollchestra.aperire.data.parser.epub.EpubChapterPipeline
import com.dollchestra.aperire.data.parser.TxtParser
import com.dollchestra.aperire.data.storage.BookReadChannel
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.ChineseConversionMode
import com.dollchestra.aperire.domain.reader.READER_CHAPTER_QUERY_PARAM
import com.dollchestra.aperire.domain.reader.READER_FONTS_PREFIX
import com.dollchestra.aperire.domain.reader.READER_INTERNAL_PREFIX
import com.dollchestra.aperire.domain.reader.READER_VIRTUAL_ORIGIN
import com.dollchestra.aperire.domain.reader.ReaderPathMath
import java.io.ByteArrayInputStream
import java.nio.channels.FileChannel
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

private const val TAG = "BookAssetProvider"
private const val DEFAULT_TXT_CACHE_BYTES = 4 * 1024 * 1024

internal class BookSession(
    private val context: Context,
    val book: Book,
    val pipeline: EpubChapterPipeline,
    private val archiveFactory: (() -> BookArchive)? = null,
    private val txtChannelFactory: (() -> FileChannel)? = null
) : AutoCloseable {
    private val isClosed = AtomicBoolean(false)
    private var internalArchive: BookArchive? = null
    private val archiveLock = Any()

    private var txtReadChannel: BookReadChannel? = null
    private val txtLock = Any()
    private val txtChapterCache = object : LruCache<Int, String>(DEFAULT_TXT_CACHE_BYTES) {
        override fun sizeOf(key: Int, value: String): Int = value.length * 2
    }

    @Volatile
    var lastUsedElapsedMs: Long = SystemClock.elapsedRealtime()
    var refCount: Int = 0
    var evictOnRelease: Boolean = false

    val closed: Boolean
        get() = isClosed.get()

    fun matchesSignature(other: Book): Boolean {
        return book.id == other.id &&
            book.bookUuid == other.bookUuid &&
            book.fileUri == other.fileUri &&
            book.fileSize == other.fileSize &&
            book.fileLastModified == other.fileLastModified &&
            book.fileHash == other.fileHash
    }

    fun hasOpenArchive(): Boolean = synchronized(archiveLock) { internalArchive != null }

    fun hasOpenTxtChannel(): Boolean = synchronized(txtLock) { txtReadChannel != null }

    fun resolveArchive(): BookArchive? {
        if (isClosed.get()) return null
        return synchronized(archiveLock) {
            if (isClosed.get()) {
                null
            } else {
                internalArchive ?: run {
                    val opened = runCatching {
                        archiveFactory?.invoke() ?: BookArchiveOpener.open(context, book.fileUri, book.format)
                    }.getOrNull()
                    if (opened == null) {
                        null
                    } else if (isClosed.get()) {
                        runCatching { opened.close() }
                        null
                    } else {
                        internalArchive = opened
                        opened
                    }
                }
            }
        }
    }

    fun resolveTxtChannel(): FileChannel? {
        if (isClosed.get()) return null
        return synchronized(txtLock) {
            if (isClosed.get()) {
                null
            } else {
                txtReadChannel?.channel ?: run {
                    var opened: BookReadChannel? = null
                    val result = runCatching {
                        opened = txtChannelFactory?.let { BookReadChannel(it.invoke()) }
                            ?: BookStorageHelper.openReadChannel(context, book.fileUri)
                        opened
                    }.onFailure { error ->
                        Log.w(TAG, "Failed to open TXT channel for bookId=${book.id}: ${error.message}")
                    }.getOrNull()

                    if (result == null || isClosed.get()) {
                        runCatching { opened?.close() }
                        null
                    } else {
                        txtReadChannel = result
                        result.channel
                    }
                }
            }
        }
    }

    fun getOrLoadTxtBundleJson(channel: FileChannel, chapter: Chapter): String? {
        val cached = synchronized(txtLock) {
            if (isClosed.get()) null else txtChapterCache.get(chapter.index)
        }
        if (cached != null) return cached
        if (isClosed.get()) return null
        val json = runCatching {
            TxtParser.loadChapterBundleJson(channel, book.charset, chapter)
        }.getOrNull() ?: return null
        synchronized(txtLock) {
            if (!isClosed.get()) {
                txtChapterCache.put(chapter.index, json)
            }
        }
        return json
    }

    fun trimCaches(targetEpubBytes: Int, targetTxtBytes: Int) {
        if (targetEpubBytes <= 0) {
            pipeline.clearCache()
        } else {
            pipeline.trimToSize(targetEpubBytes)
        }
        synchronized(txtLock) {
            if (targetTxtBytes <= 0) {
                txtChapterCache.evictAll()
            } else {
                txtChapterCache.trimToSize(targetTxtBytes)
            }
        }
    }

    override fun close() {
        isClosed.set(true)
        synchronized(archiveLock) {
            runCatching { internalArchive?.close() }
            internalArchive = null
        }
        synchronized(txtLock) {
            runCatching { txtReadChannel?.close() }
            txtReadChannel = null
            txtChapterCache.evictAll()
        }
        pipeline.clearCache()
    }
}

/**
 * 进程级图书会话缓存池：跨开关书保留最近至多 [MAX_WARM_SESSIONS] 本书的打开句柄与章节解析缓存。
 */
object BookSessionPool {
    private const val MAX_WARM_SESSIONS = 2
    private const val LOW_MEMORY_EPUB_CACHE_BYTES = 2 * 1024 * 1024
    private const val LOW_MEMORY_TXT_CACHE_BYTES = 1 * 1024 * 1024

    private val lock = Any()
    private val sessions = LinkedHashMap<Long, BookSession>()

    internal fun acquire(context: Context, book: Book, pipeline: EpubChapterPipeline): BookSession {
        val appContext = context.applicationContext
        val staleToClose = mutableListOf<BookSession>()
        val acquired = synchronized(lock) {
            val existing = sessions[book.id]
            if (existing != null && !existing.closed && existing.matchesSignature(book)) {
                existing.refCount += 1
                existing.evictOnRelease = false
                existing.lastUsedElapsedMs = SystemClock.elapsedRealtime()
                return@synchronized existing
            }
            if (existing != null) {
                if (existing.refCount <= 0) {
                    sessions.remove(book.id)
                    staleToClose.add(existing)
                } else {
                    existing.evictOnRelease = true
                }
            }
            val created = BookSession(
                context = appContext,
                book = book,
                pipeline = pipeline
            ).apply {
                refCount = 1
                lastUsedElapsedMs = SystemClock.elapsedRealtime()
            }
            sessions[book.id] = created
            collectEvictableSessionsLocked(staleToClose, preserveBookId = book.id)
            created
        }
        staleToClose.forEach { runCatching { it.close() } }
        return acquired
    }

    internal fun release(session: BookSession) {
        val toClose = mutableListOf<BookSession>()
        synchronized(lock) {
            if (session.refCount > 0) {
                session.refCount -= 1
            }
            session.lastUsedElapsedMs = SystemClock.elapsedRealtime()
            if (session.refCount <= 0 && (session.evictOnRelease || sessions[session.book.id] !== session)) {
                if (sessions[session.book.id] === session) {
                    sessions.remove(session.book.id)
                }
                toClose.add(session)
            } else {
                collectEvictableSessionsLocked(toClose, preserveBookId = null)
            }
        }
        toClose.forEach { runCatching { it.close() } }
    }

    fun prewarmChapters(
        context: Context,
        book: Book,
        chapters: List<Chapter>,
        chapterIndices: List<Int>
    ) {
        if (chapterIndices.isEmpty() || chapters.isEmpty() || !book.hasLocalSource) return
        val session = acquire(context, book, EpubChapterPipeline())
        try {
            if (BookFormat.isArchiveFormat(book.format)) {
                val archive = session.resolveArchive() ?: return
                val prefix = BookAssetProvider.getResourcePrefix(book.bookUuid)
                for (idx in chapterIndices) {
                    val ch = chapters.getOrNull(idx) ?: continue
                    runCatching {
                        session.pipeline.processChapterBundleJson(
                            archive = archive,
                            bookId = book.id,
                            targetPath = ch.primaryResourcePath,
                            chapters = chapters,
                            resourcePrefix = prefix,
                            resolvedChapter = ch
                        )
                    }
                }
            } else if (book.format.equals("txt", ignoreCase = true)) {
                val channel = session.resolveTxtChannel() ?: return
                for (idx in chapterIndices) {
                    val ch = chapters.getOrNull(idx) ?: continue
                    session.getOrLoadTxtBundleJson(channel, ch)
                }
            }
        } finally {
            release(session)
        }
    }

    fun readArchiveEntryBytes(
        context: Context,
        book: Book,
        entryPath: String
    ): ByteArray? {
        if (entryPath.isBlank() || !book.hasLocalSource || !BookFormat.isArchiveFormat(book.format)) {
            return null
        }
        val session = acquire(context, book, EpubChapterPipeline())
        return try {
            val archive = session.resolveArchive() ?: return null
            runCatching {
                if (archive.hasEntry(entryPath)) archive.readBytes(entryPath) else null
            }.getOrNull()
        } finally {
            release(session)
        }
    }

    fun evict(bookId: Long) {
        val toClose = synchronized(lock) {
            val session = sessions[bookId] ?: return
            if (session.refCount <= 0) {
                sessions.remove(bookId)
                session
            } else {
                session.evictOnRelease = true
                null
            }
        }
        toClose?.let { runCatching { it.close() } }
    }

    fun trimMemory(level: Int) {
        val toClose = mutableListOf<BookSession>()
        val toTrim = mutableListOf<BookSession>()
        synchronized(lock) {
            if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
                val iterator = sessions.entries.iterator()
                while (iterator.hasNext()) {
                    val entry = iterator.next().value
                    if (entry.refCount <= 0) {
                        iterator.remove()
                        toClose.add(entry)
                    } else {
                        toTrim.add(entry)
                    }
                }
            } else if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
                toTrim.addAll(sessions.values)
            }
        }
        toClose.forEach { runCatching { it.close() } }
        val targetBytes = if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) 0 else LOW_MEMORY_EPUB_CACHE_BYTES
        val targetTxtBytes = if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) 0 else LOW_MEMORY_TXT_CACHE_BYTES
        toTrim.forEach { it.trimCaches(targetBytes, targetTxtBytes) }
    }

    private fun collectEvictableSessionsLocked(
        out: MutableList<BookSession>,
        preserveBookId: Long?
    ) {
        while (sessions.size > MAX_WARM_SESSIONS) {
            val victim = sessions.values
                .filter { it.refCount <= 0 && it.book.id != preserveBookId }
                .minByOrNull { it.lastUsedElapsedMs }
                ?: break
            sessions.remove(victim.book.id)
            out.add(victim)
        }
    }
}

class BookAssetProvider(
    private val context: Context,
    private val book: Book,
    private val chaptersProvider: () -> List<Chapter>,
    pipeline: EpubChapterPipeline = EpubChapterPipeline(),
    archiveFactory: (() -> BookArchive)? = null,
    txtChannelFactory: (() -> FileChannel)? = null,
    private val chineseConversionProvider: () -> ChineseConversionMode = { ChineseConversionMode.None },
    private val onlineChapterLoader: OnlineChapterAssetLoader? = null,
    isEphemeralOnline: Boolean = false
) : AutoCloseable {
    private val isOnlineStreamingBook: Boolean = !book.hasLocalSource && book.isOnlineStreamable
    private val onlineExtensionKey: Pair<String, String>? = book.parseOnlineExtensionKey()
    @Volatile
    private var activeBookId: Long = book.id
    @Volatile
    private var ephemeralOnlineFlag: Boolean = isEphemeralOnline

    private val isPooledSession = !isOnlineStreamingBook && archiveFactory == null && txtChannelFactory == null
    private val session: BookSession = if (isPooledSession) {
        BookSessionPool.acquire(context.applicationContext, book, pipeline)
    } else {
        BookSession(
            context = context.applicationContext,
            book = book,
            pipeline = pipeline,
            archiveFactory = archiveFactory,
            txtChannelFactory = txtChannelFactory
        ).apply { refCount = 1 }
    }

    private val isClosed = AtomicBoolean(false)

    val closed: Boolean
        get() = isClosed.get()

    val virtualDomain: String = getVirtualDomain(book.bookUuid)
    val resourcePrefix: String = getResourcePrefix(book.bookUuid)

    fun promoteToPersistedBook(realBookId: Long) {
        activeBookId = realBookId
        ephemeralOnlineFlag = false
    }

    internal fun hasOpenArchive(): Boolean = session.hasOpenArchive()

    internal fun hasOpenTxtChannel(): Boolean = session.hasOpenTxtChannel()

    fun preloadWindowAsync(
        scope: CoroutineScope,
        centerChapterIndex: Int = 0
    ): Job {
        return scope.launch(Dispatchers.IO) {
            if (!isActive || isClosed.get()) return@launch
            val chapters = chaptersProvider()
            if (chapters.isEmpty()) return@launch

            if (isOnlineStreamingBook) {
                preloadNextOnlineChapter(chapters, centerChapterIndex)
                return@launch
            }

            val windowIndices = buildWindowIndices(centerChapterIndex, chapters.indices)
            if (BookFormat.isArchiveFormat(book.format)) {
                preloadArchiveWindow(chapters, windowIndices)
            } else if (book.format.equals("txt", ignoreCase = true)) {
                preloadTxtWindow(chapters, windowIndices)
            }
        }
    }

    private suspend fun preloadNextOnlineChapter(
        chapters: List<Chapter>,
        centerChapterIndex: Int,
    ) {
        val loader = onlineChapterLoader ?: return
        val (extensionId, workId) = onlineExtensionKey ?: return
        val nextChapter = chapters.getOrNull(centerChapterIndex + 1) ?: return
        if (!currentCoroutineContext().isActive || isClosed.get()) return
        runCatching {
            loader.loadChapterBundle(
                extensionId = extensionId,
                workId = workId,
                bookId = activeBookId,
                bookUuid = book.bookUuid,
                chapter = nextChapter,
                resourcePrefix = resourcePrefix,
                isEphemeral = ephemeralOnlineFlag,
            )
        }
    }

    private suspend fun preloadArchiveWindow(
        chapters: List<Chapter>,
        windowIndices: List<Int>,
    ) {
        val archive = session.resolveArchive() ?: return
        for (idx in windowIndices) {
            if (!currentCoroutineContext().isActive || isClosed.get()) return
            if (archive.hasPendingForegroundRead()) {
                delay(FOREGROUND_YIELD_WINDOW_MS)
            }
            val ch = chapters[idx]
            try {
                session.pipeline.processChapterBundleJson(
                    archive = archive,
                    bookId = book.id,
                    targetPath = ch.primaryResourcePath,
                    chapters = chapters,
                    resourcePrefix = resourcePrefix,
                    resolvedChapter = ch
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Preload chapter window bundle failed for idx=$idx: ${e.message}")
            }
        }
    }

    private suspend fun preloadTxtWindow(
        chapters: List<Chapter>,
        windowIndices: List<Int>,
    ) {
        val channel = session.resolveTxtChannel() ?: return
        for (idx in windowIndices) {
            if (!currentCoroutineContext().isActive || isClosed.get()) return
            session.getOrLoadTxtBundleJson(channel, chapters[idx])
        }
    }

    fun harvestBookIllustrationsAsync(
        scope: CoroutineScope,
        initialCenterChapterIndex: Int = 0,
        initialDelayMs: Long = DEFAULT_HARVEST_START_DELAY_MS,
        onHarvestComplete: ((illustrations: List<BookIllustration>) -> Unit)? = null
    ): Job {
        return scope.launch(Dispatchers.IO) {
            if (!shouldStartIllustrationHarvest(onHarvestComplete)) return@launch
            if (initialDelayMs > 0L) delay(initialDelayMs)
            if (!isActive || isClosed.get()) return@launch

            val chapters = chaptersProvider()
            if (chapters.isEmpty()) return@launch
            val archive = session.resolveArchive() ?: return@launch

            val orderedIndices = chapters.indices.sortedBy { abs(it - initialCenterChapterIndex) }
            val chapterIllustrations = Array<List<BookIllustration>>(chapters.size) { emptyList() }
            for (idx in orderedIndices) {
                if (!awaitHarvestSlot(archive)) return@launch
                chapterIllustrations[idx] = harvestChapterSafe(archive, chapters[idx], idx)
            }

            if (isActive && !isClosed.get()) {
                val allIllustrations = EpubChapterPipeline.aggregateBookIllustrations(
                    chapterIllustrations = chapterIllustrations.asList(),
                    coverPath = book.coverPath
                )
                onHarvestComplete?.invoke(allIllustrations)
            }
        }
    }

    private fun shouldStartIllustrationHarvest(
        onHarvestComplete: ((illustrations: List<BookIllustration>) -> Unit)?
    ): Boolean = !isClosed.get() &&
        onHarvestComplete != null &&
        book.hasLocalSource &&
        BookFormat.isArchiveFormat(book.format) &&
        book.illustrationsJson == null

    private suspend fun awaitHarvestSlot(archive: BookArchive): Boolean {
        while (archive.hasPendingForegroundRead() && !isClosed.get()) {
            delay(FOREGROUND_YIELD_HARVEST_MS)
        }
        return !isClosed.get()
    }

    private fun harvestChapterSafe(
        archive: BookArchive,
        chapter: Chapter,
        idx: Int
    ): List<BookIllustration> = try {
        session.pipeline.harvestChapterIllustrations(archive = archive, bookId = book.id, chapter = chapter)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Harvest chapter illustrations failed for idx=$idx: ${e.message}")
        emptyList()
    }

    private fun buildWindowIndices(centerChapterIndex: Int, validRange: IntRange): List<Int> = buildList {
        val candidates = if (expandedPreloadWindowEnabled) {
            intArrayOf(
                centerChapterIndex,
                centerChapterIndex + 1,
                centerChapterIndex - 1,
                centerChapterIndex + 2,
                centerChapterIndex + 3,
                centerChapterIndex - 2,
                centerChapterIndex + 4,
            )
        } else {
            intArrayOf(
                centerChapterIndex,
                centerChapterIndex + 1,
                centerChapterIndex - 1,
                centerChapterIndex + 2,
            )
        }
        for (c in candidates) {
            if (c in validRange && !contains(c)) add(c)
        }
    }

    override fun close() {
        if (!isClosed.compareAndSet(false, true)) return
        if (isPooledSession) {
            BookSessionPool.release(session)
        } else {
            session.close()
        }
    }

    fun provideAsset(
        url: String?,
        requestHeaders: Map<String, String>? = null
    ): WebResourceResponse? {
        val reqUrl = url ?: return null
        if (!ReaderAssetCache.isReaderVirtualOrigin(reqUrl)) return ReaderAssetCache.createForbiddenResponse()
        if (isClosed.get()) return ReaderAssetCache.createNotFoundResponse()

        val originRel = reqUrl.substring(READER_VIRTUAL_ORIGIN.length).substringBefore('?').substringBefore('#')
        if (originRel.startsWith(READER_INTERNAL_PREFIX) || originRel.startsWith(READER_FONTS_PREFIX)) {
            return ReaderAssetCache.provideGlobalAsset(context, reqUrl)
        }

        if (!reqUrl.startsWith(virtualDomain, ignoreCase = true)) {
            return ReaderAssetCache.createNotFoundResponse()
        }

        val rawRelPath = reqUrl.substring(virtualDomain.length).substringBefore('?').substringBefore('#')
        val relPath = Uri.decode(rawRelPath) ?: rawRelPath
        val chapterParam = extractChapterQueryParam(reqUrl)
        val targetPath = ReaderPathMath.normalizePath(relPath)

        if (isOnlineStreamingBook) {
            return provideOnlineAsset(targetPath, chapterParam)
        }
        if (BookFormat.isArchiveFormat(book.format)) {
            return provideArchiveAsset(targetPath, chapterParam, requestHeaders)
        }
        if (book.format.equals("txt", ignoreCase = true)) {
            return provideTxtAsset(targetPath, chapterParam)
        }
        return ReaderAssetCache.createNotFoundResponse()
    }

    private fun provideArchiveAsset(
        targetPath: String,
        chapterParam: Int?,
        requestHeaders: Map<String, String>?,
    ): WebResourceResponse {
        val archive = session.resolveArchive() ?: return ReaderAssetCache.createNotFoundResponse()
        if (isChapterRequestPath(targetPath, chapterParam, allowXhtml = true)) {
            if (!archive.hasEntry(targetPath)) return ReaderAssetCache.createNotFoundResponse()
            val chapters = chaptersProvider()
            val resolvedChapter = chapterParam?.let { chapters.getOrNull(it) }
            val bundleJson = try {
                archive.withForegroundPriority {
                    session.pipeline.processChapterBundleJson(
                        archive = archive,
                        bookId = book.id,
                        targetPath = targetPath,
                        chapters = chapters,
                        resourcePrefix = resourcePrefix,
                        resolvedChapter = resolvedChapter
                    )
                }
            } catch (e: Exception) {
                if (isClosed.get()) return ReaderAssetCache.createNotFoundResponse()
                Log.w(TAG, "Failed to process archive chapter '$targetPath': ${e.message}", e)
                return createChapterErrorResponse(500, "Internal Server Error", e.message ?: "Chapter parse failed")
            }
            if (isClosed.get()) return ReaderAssetCache.createNotFoundResponse()
            return buildJsonResponse(bundleJson)
        }

        if (!archive.hasEntry(targetPath)) return ReaderAssetCache.createNotFoundResponse()
        val ext = targetPath.substringAfterLast('.', "").lowercase()
        if (ext == "js" || ext == "mjs") return ReaderAssetCache.createNotFoundResponse()

        val mimeType = getMimeType(targetPath)
        val bytes = try {
            archive.withForegroundPriority {
                if (ext == "css") {
                    val cssText = archive.readTextLenient(targetPath)
                    val sanitized = EpubChapterPipeline.sanitizeCss(cssText)
                    val rebased = EpubChapterPipeline.rebaseRootAbsoluteCssUrls(sanitized, resourcePrefix)
                    rebased.toByteArray(Charsets.UTF_8)
                } else {
                    archive.readBytes(targetPath)
                }
            }
        } catch (e: Exception) {
            if (isClosed.get()) return ReaderAssetCache.createNotFoundResponse()
            Log.w(TAG, "Failed to read archive asset '$targetPath': ${e.message}", e)
            return ReaderAssetCache.createNotFoundResponse()
        }
        if (isClosed.get()) return ReaderAssetCache.createNotFoundResponse()
        buildRangeResponse(mimeType, bytes, requestHeaders)?.let { return it }

        val encoding = if (mimeType.startsWith("text/")) "UTF-8" else null
        val extraHeaders = if (ext == "svg") ACCEPT_RANGES_HEADER + SVG_SANDBOX_CSP_HEADER else ACCEPT_RANGES_HEADER
        return ReaderAssetCache.createBytesResponse(
            mimeType = mimeType,
            encoding = encoding,
            bytes = bytes,
            cacheControl = MEDIA_CACHE_CONTROL,
            extraHeaders = extraHeaders
        )
    }

    private fun provideTxtAsset(
        targetPath: String,
        chapterParam: Int?,
    ): WebResourceResponse {
        if (!isChapterRequestPath(targetPath, chapterParam, allowXhtml = false)) {
            return ReaderAssetCache.createNotFoundResponse()
        }
        val matchedChapter = findMatchedChapter(chaptersProvider(), chapterParam, targetPath)
            ?: return ReaderAssetCache.createNotFoundResponse()
        val channel = session.resolveTxtChannel() ?: return ReaderAssetCache.createNotFoundResponse()
        val bundleJson = session.getOrLoadTxtBundleJson(channel, matchedChapter)
            ?: return ReaderAssetCache.createNotFoundResponse()
        if (isClosed.get()) return ReaderAssetCache.createNotFoundResponse()
        return buildJsonResponse(bundleJson)
    }

    private fun buildRangeResponse(
        mimeType: String,
        bytes: ByteArray,
        requestHeaders: Map<String, String>?,
    ): WebResourceResponse? {
        val rangeHeader = requestHeaders?.entries?.firstOrNull { it.key.equals("Range", ignoreCase = true) }?.value
        if (rangeHeader == null || !rangeHeader.startsWith("bytes=") || bytes.isEmpty()) return null
        val parts = rangeHeader.removePrefix("bytes=").trim().split('-')
        val start = parts.getOrNull(0)?.toLongOrNull() ?: 0L
        val end = parts.getOrNull(1)?.toLongOrNull() ?: (bytes.size - 1L)
        val safeStart = start.coerceIn(0L, bytes.size - 1L).toInt()
        val safeEnd = end.coerceIn(safeStart.toLong(), bytes.size - 1L).toInt()
        val chunkLen = safeEnd - safeStart + 1
        return WebResourceResponse(mimeType, null, ByteArrayInputStream(bytes, safeStart, chunkLen)).apply {
            setStatusCodeAndReasonPhrase(206, "Partial Content")
            responseHeaders = mapOf(
                "Content-Range" to "bytes $safeStart-$safeEnd/${bytes.size}",
                "Content-Length" to chunkLen.toString(),
                "Accept-Ranges" to "bytes",
                "Cache-Control" to MEDIA_CACHE_CONTROL
            )
        }
    }

    private fun isChapterRequestPath(targetPath: String, chapterParam: Int?, allowXhtml: Boolean): Boolean =
        chapterParam != null ||
            (allowXhtml && (targetPath.endsWith(".xhtml", ignoreCase = true) || targetPath.endsWith(".xml", ignoreCase = true))) ||
            targetPath.endsWith(".html", ignoreCase = true) ||
            targetPath.endsWith(".htm", ignoreCase = true)

    private fun createChapterErrorResponse(statusCode: Int, reason: String, message: String): WebResourceResponse {
        val payload = """{"error":"CHAPTER_PARSE_ERROR","message":${org.json.JSONObject.quote(message)}}"""
        val bytes = payload.toByteArray(Charsets.UTF_8)
        return WebResourceResponse("application/json", "UTF-8", ByteArrayInputStream(bytes)).apply {
            setStatusCodeAndReasonPhrase(statusCode, reason)
            responseHeaders = mapOf(
                "Cache-Control" to "no-store",
                "Content-Length" to bytes.size.toString()
            )
        }
    }

    private fun findMatchedChapter(chapters: List<Chapter>, chapterParam: Int?, targetPath: String): Chapter? =
        chapterParam?.let { idx ->
            chapters.getOrNull(idx)?.takeIf { it.index == idx } ?: chapters.find { it.index == idx }
        } ?: chapters.find { it.primaryResourcePath.equals(targetPath, ignoreCase = true) }

    private fun provideOnlineAsset(
        targetPath: String,
        chapterParam: Int?
    ): WebResourceResponse {
        val loader = onlineChapterLoader ?: return ReaderAssetCache.createNotFoundResponse()
        val (extensionId, workId) = onlineExtensionKey ?: return ReaderAssetCache.createNotFoundResponse()

        if (targetPath.startsWith(OnlineChapterBundleFormatter.PROXY_IMAGE_PREFIX)) {
            val image = runCatching {
                runBlocking(Dispatchers.IO) {
                    loader.loadProxiedImage(
                        extensionId = extensionId,
                        bookUuid = book.bookUuid,
                        relativePath = targetPath,
                        isEphemeral = ephemeralOnlineFlag,
                    )
                }
            }.getOrNull() ?: return ReaderAssetCache.createNotFoundResponse()
            if (isClosed.get()) return ReaderAssetCache.createNotFoundResponse()
            return ReaderAssetCache.createBytesResponse(
                mimeType = image.mimeType,
                encoding = null,
                bytes = image.bytes,
                cacheControl = MEDIA_CACHE_CONTROL,
                extraHeaders = ACCEPT_RANGES_HEADER,
            )
        }

        if (!isChapterRequestPath(targetPath, chapterParam, allowXhtml = true)) {
            return ReaderAssetCache.createNotFoundResponse()
        }

        val matchedChapter = findMatchedChapter(chaptersProvider(), chapterParam, targetPath)
            ?: return ReaderAssetCache.createNotFoundResponse()

        val result = runBlocking(Dispatchers.IO) {
            loader.loadChapterBundle(
                extensionId = extensionId,
                workId = workId,
                bookId = activeBookId,
                bookUuid = book.bookUuid,
                chapter = matchedChapter,
                resourcePrefix = resourcePrefix,
                isEphemeral = ephemeralOnlineFlag,
            )
        }
        if (isClosed.get()) return ReaderAssetCache.createNotFoundResponse()

        return when (result) {
            is OnlineChapterBundleResult.Success -> buildJsonResponse(result.bundleJson)
            is OnlineChapterBundleResult.Failure -> {
                val payload = """{"error":"${result.kind.name}","message":${org.json.JSONObject.quote(result.message)}}"""
                val bytes = payload.toByteArray(Charsets.UTF_8)
                WebResourceResponse(
                    "application/json",
                    "UTF-8",
                    ByteArrayInputStream(bytes)
                ).apply {
                    setStatusCodeAndReasonPhrase(result.kind.httpStatus, result.kind.reasonPhrase)
                    responseHeaders = buildMap {
                        put("Cache-Control", "no-store")
                        put("Content-Length", bytes.size.toString())
                        result.retryAfterMs?.let { put("X-Retry-After-Ms", it.toString()) }
                    }
                }
            }
        }
    }

    private fun buildJsonResponse(json: String): WebResourceResponse {
        val converted = ChineseScriptConverter.convertBundleJson(json, chineseConversionProvider())
        val bytes = converted.toByteArray(Charsets.UTF_8)
        return ReaderAssetCache.createBytesResponse(
            mimeType = "application/json",
            encoding = "UTF-8",
            bytes = bytes,
            cacheControl = "no-cache"
        )
    }

    private fun extractChapterQueryParam(url: String): Int? {
        val query = url.substringAfter('?', "").substringBefore('#')
        if (query.isEmpty()) return null
        val prefix = "$READER_CHAPTER_QUERY_PARAM="
        for (part in query.split('&')) {
            if (part.startsWith(prefix)) {
                return part.substring(prefix.length).toIntOrNull()
            }
        }
        return null
    }

    companion object {
        @Volatile
        var expandedPreloadWindowEnabled: Boolean = false

        private const val MEDIA_CACHE_CONTROL = "public, max-age=86400, immutable"
        private const val DEFAULT_HARVEST_START_DELAY_MS = 1_500L
        private const val FOREGROUND_YIELD_WINDOW_MS = 16L
        private const val FOREGROUND_YIELD_HARVEST_MS = 25L
        private val ACCEPT_RANGES_HEADER = mapOf("Accept-Ranges" to "bytes")
        private val SVG_SANDBOX_CSP_HEADER = mapOf("Content-Security-Policy" to "default-src 'none'; style-src 'unsafe-inline'")

        fun getResourcePrefix(bookUuid: String): String = "/books/${bookUuid.lowercase()}/"

        fun getVirtualDomain(bookUuid: String): String = "${READER_VIRTUAL_ORIGIN}books/${bookUuid.lowercase()}/"

        fun buildChapterUrl(bookUuid: String, chapter: Chapter): String {
            val base = getVirtualDomain(bookUuid)
            val rawEntryPath = chapter.primaryResourcePath
                .let { raw ->
                    val anchor = chapter.anchorId
                    when {
                        anchor.isNullOrEmpty() -> raw
                        raw.endsWith("#$anchor") -> raw.removeSuffix("#$anchor")
                        else -> raw.substringBeforeLast('#')
                    }
                }
                .removePrefix("/")
            val encodedPath = ReaderPathMath.encodePathSegments(rawEntryPath)
            return "$base$encodedPath?$READER_CHAPTER_QUERY_PARAM=${chapter.index}"
        }

        fun resolveChapterUrls(bookUuid: String, chapters: List<Chapter>): List<String?> {
            return chapters.map { ch -> buildChapterUrl(bookUuid, ch) }
        }

        fun getMimeType(path: String): String {
            return when (path.substringAfterLast('.', "").lowercase()) {
                "css" -> "text/css"
                "js" -> "application/javascript"
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "gif" -> "image/gif"
                "webp" -> "image/webp"
                "svg" -> "image/svg+xml"
                "avif" -> "image/avif"
                "bmp" -> "image/bmp"
                "ico" -> "image/x-icon"
                "xhtml", "html", "htm" -> "text/html"
                "xml" -> "application/xml"
                "otf" -> "font/otf"
                "ttf", "ttc" -> "font/ttf"
                "woff" -> "font/woff"
                "woff2" -> "font/woff2"
                "eot" -> "application/vnd.ms-fontobject"
                "sfnt" -> "font/sfnt"
                "mp3" -> "audio/mpeg"
                "m4a", "aac" -> "audio/mp4"
                "ogg" -> "audio/ogg"
                "wav" -> "audio/wav"
                "mp4", "m4v" -> "video/mp4"
                "webm" -> "video/webm"
                else -> "application/octet-stream"
            }
        }
    }
}
