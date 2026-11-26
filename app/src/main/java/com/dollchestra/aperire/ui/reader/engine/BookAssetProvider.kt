package com.dollchestra.aperire.ui.reader.engine

import android.content.ComponentCallbacks2
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.webkit.WebResourceResponse
import androidx.collection.LruCache
import com.dollchestra.aperire.data.parser.BookArchive
import com.dollchestra.aperire.data.parser.BookArchiveOpener
import com.dollchestra.aperire.data.parser.ChineseScriptConverter
import com.dollchestra.aperire.data.parser.epub.EpubChapterPipeline
import com.dollchestra.aperire.data.parser.txt.TxtParser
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
import java.io.FileInputStream
import java.nio.channels.FileChannel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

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

    private var txtChannel: FileChannel? = null
    private val txtLock = Any()
    private val txtChapterCache = LruCache<Int, String>(64)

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

    fun hasOpenTxtChannel(): Boolean = synchronized(txtLock) { txtChannel != null }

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
                txtChannel ?: run {
                    var openedChannel: FileChannel? = null
                    val result = runCatching {
                        if (txtChannelFactory != null) {
                            openedChannel = txtChannelFactory.invoke()
                        } else {
                            val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, book.fileUri)
                            if (sandboxFile != null && sandboxFile.exists()) {
                                openedChannel = FileInputStream(sandboxFile).channel
                            }
                        }
                        openedChannel
                    }.getOrNull()

                    if (result == null || isClosed.get()) {
                        runCatching { openedChannel?.close() }
                        null
                    } else {
                        txtChannel = result
                        result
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

    fun trimCaches(targetEpubBytes: Int, targetTxtChapters: Int) {
        if (targetEpubBytes <= 0) {
            pipeline.clearCache()
        } else {
            pipeline.trimToSize(targetEpubBytes)
        }
        synchronized(txtLock) {
            if (targetTxtChapters <= 0) {
                txtChapterCache.evictAll()
            } else {
                txtChapterCache.trimToSize(targetTxtChapters)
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
            runCatching { txtChannel?.close() }
            txtChannel = null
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
    private const val LOW_MEMORY_EPUB_CACHE_BYTES = 4 * 1024 * 1024
    private const val LOW_MEMORY_TXT_CHAPTERS = 16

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
        if (chapterIndices.isEmpty() || chapters.isEmpty()) return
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
        if (entryPath.isBlank() || book.isRemovedFromShelf || !BookFormat.isArchiveFormat(book.format)) {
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
        val targetTxt = if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) 0 else LOW_MEMORY_TXT_CHAPTERS
        toTrim.forEach { it.trimCaches(targetBytes, targetTxt) }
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
    private val chineseConversionProvider: () -> ChineseConversionMode = { ChineseConversionMode.None }
) : AutoCloseable {
    private val isPooledSession = archiveFactory == null && txtChannelFactory == null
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

    private var cachedChapterUrls: List<String?>? = null
    private var cachedChapterUrlsSource: List<Chapter>? = null

    internal fun hasOpenArchive(): Boolean = session.hasOpenArchive()

    internal fun hasOpenTxtChannel(): Boolean = session.hasOpenTxtChannel()

    fun resolveChapterUrls(): List<String?> {
        val chapters = chaptersProvider()
        if (cachedChapterUrls != null && cachedChapterUrlsSource === chapters) {
            return cachedChapterUrls!!
        }
        val urls = resolveChapterUrls(book, chapters)
        cachedChapterUrls = urls
        cachedChapterUrlsSource = chapters
        return urls
    }

    fun clearCache() {
        session.trimCaches(targetEpubBytes = 0, targetTxtChapters = 0)
    }

    fun preloadWindowAsync(
        scope: CoroutineScope,
        centerChapterIndex: Int = 0
    ): Job {
        return scope.launch(Dispatchers.IO) {
            if (!isActive || isClosed.get()) return@launch
            val chapters = chaptersProvider()
            if (chapters.isEmpty()) return@launch

            val windowIndices = buildWindowIndices(centerChapterIndex, chapters.indices)
            if (BookFormat.isArchiveFormat(book.format)) {
                val archive = session.resolveArchive() ?: return@launch
                for (idx in windowIndices) {
                    if (!isActive || isClosed.get()) return@launch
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
                        android.util.Log.w("BookAssetProvider", "Preload chapter window bundle failed for idx=$idx: ${e.message}")
                    }
                }
            } else if (book.format.equals("txt", ignoreCase = true)) {
                val channel = session.resolveTxtChannel() ?: return@launch
                for (idx in windowIndices) {
                    if (!isActive || isClosed.get()) return@launch
                    session.getOrLoadTxtBundleJson(channel, chapters[idx])
                }
            }
        }
    }

    fun harvestBookMetadataAsync(
        scope: CoroutineScope,
        initialCenterChapterIndex: Int = 0,
        initialDelayMs: Long = DEFAULT_HARVEST_START_DELAY_MS,
        onHarvestComplete: ((illustrations: List<BookIllustration>, totalWordCount: Long) -> Unit)? = null
    ): Job {
        return scope.launch(Dispatchers.IO) {
            if (!isActive || isClosed.get() || onHarvestComplete == null) return@launch
            val needsHarvest = book.wordCount <= 0L ||
                (BookFormat.isArchiveFormat(book.format) && book.illustrationsJson == null)
            if (!needsHarvest) return@launch

            if (initialDelayMs > 0L) {
                delay(initialDelayMs)
            }
            if (!isActive || isClosed.get()) return@launch

            val chapters = chaptersProvider()
            if (chapters.isEmpty()) return@launch

            val orderedIndices = chapters.indices.sortedBy { abs(it - initialCenterChapterIndex) }
            if (BookFormat.isArchiveFormat(book.format)) {
                val archive = session.resolveArchive() ?: return@launch
                val chapterIllustrations = ConcurrentHashMap<Int, List<BookIllustration>>()
                val chapterWordCounts = ConcurrentHashMap<Int, Long>()

                for (idx in orderedIndices) {
                    if (!isActive || isClosed.get()) return@launch
                    while (archive.hasPendingForegroundRead() && isActive && !isClosed.get()) {
                        delay(FOREGROUND_YIELD_HARVEST_MS)
                    }
                    if (!isActive || isClosed.get()) return@launch
                    val ch = chapters[idx]
                    try {
                        val (_, harvest) = session.pipeline.processAndHarvestBundle(
                            archive = archive,
                            bookId = book.id,
                            targetPath = ch.primaryResourcePath,
                            chapters = chapters,
                            resourcePrefix = resourcePrefix,
                            resolvedChapter = ch
                        )
                        chapterIllustrations[idx] = harvest.illustrations
                        chapterWordCounts[idx] = harvest.wordCount
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        android.util.Log.w("BookAssetProvider", "Harvest chapter bundle failed for idx=$idx: ${e.message}")
                    }
                }

                if (isActive && !isClosed.get()) {
                    val orderedChapterIllustrations = chapters.indices.map { chapterIllustrations[it].orEmpty() }
                    val allIllustrations = EpubChapterPipeline.aggregateBookIllustrations(
                        chapterIllustrations = orderedChapterIllustrations,
                        coverPath = book.coverPath
                    )
                    val totalWords = chapterWordCounts.values.sum()
                    onHarvestComplete(allIllustrations, totalWords)
                }
            } else if (book.format.equals("txt", ignoreCase = true)) {
                val channel = session.resolveTxtChannel() ?: return@launch
                for (idx in orderedIndices) {
                    if (!isActive || isClosed.get()) return@launch
                    session.getOrLoadTxtBundleJson(channel, chapters[idx])
                }
                if (isActive && !isClosed.get()) {
                    onHarvestComplete(emptyList(), book.wordCount)
                }
            }
        }
    }

    private fun buildWindowIndices(centerChapterIndex: Int, validRange: IntRange): List<Int> = buildList {
        val candidates = intArrayOf(
            centerChapterIndex,
            centerChapterIndex + 1,
            centerChapterIndex - 1,
            centerChapterIndex + 2
        )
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
        isForMainFrame: Boolean = true,
        requestHeaders: Map<String, String>? = null
    ): WebResourceResponse? {
        val reqUrl = url ?: return null
        if (!reqUrl.startsWith(READER_VIRTUAL_ORIGIN, ignoreCase = true)) return null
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

        if (BookFormat.isArchiveFormat(book.format)) {
            val archive = session.resolveArchive() ?: return ReaderAssetCache.createNotFoundResponse()
            val isChapterDocument = chapterParam != null ||
                targetPath.endsWith(".xhtml", ignoreCase = true) ||
                targetPath.endsWith(".html", ignoreCase = true) ||
                targetPath.endsWith(".htm", ignoreCase = true)

            if (isChapterDocument) {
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
                    throw e
                }
                if (isClosed.get()) return ReaderAssetCache.createNotFoundResponse()
                return buildJsonResponse(bundleJson)
            }

            if (archive.hasEntry(targetPath)) {
                val mimeType = getMimeType(targetPath)
                val bytes = try {
                    archive.withForegroundPriority { archive.readBytes(targetPath) }
                } catch (e: Exception) {
                    if (isClosed.get()) return ReaderAssetCache.createNotFoundResponse()
                    throw e
                }
                if (isClosed.get()) return ReaderAssetCache.createNotFoundResponse()
                val rangeHeader = requestHeaders?.entries?.firstOrNull { it.key.equals("Range", ignoreCase = true) }?.value
                if (rangeHeader != null && rangeHeader.startsWith("bytes=") && bytes.isNotEmpty()) {
                    val rangeValue = rangeHeader.removePrefix("bytes=").trim()
                    val parts = rangeValue.split('-')
                    val start = parts.getOrNull(0)?.toLongOrNull() ?: 0L
                    val end = parts.getOrNull(1)?.toLongOrNull() ?: (bytes.size - 1L)
                    val safeStart = start.coerceIn(0L, bytes.size - 1L).toInt()
                    val safeEnd = end.coerceIn(safeStart.toLong(), bytes.size - 1L).toInt()
                    val chunkLen = safeEnd - safeStart + 1
                    val chunk = ByteArrayInputStream(bytes, safeStart, chunkLen)
                    return WebResourceResponse(mimeType, null, chunk).apply {
                        setStatusCodeAndReasonPhrase(206, "Partial Content")
                        responseHeaders = mapOf(
                            "Content-Range" to "bytes $safeStart-$safeEnd/${bytes.size}",
                            "Content-Length" to chunkLen.toString(),
                            "Accept-Ranges" to "bytes",
                            "Access-Control-Allow-Origin" to "*",
                            "Cache-Control" to MEDIA_CACHE_CONTROL
                        )
                    }
                }
                val encoding = if (mimeType.startsWith("text/")) "UTF-8" else null
                return WebResourceResponse(mimeType, encoding, ByteArrayInputStream(bytes)).apply {
                    setStatusCodeAndReasonPhrase(200, "OK")
                    responseHeaders = mapOf(
                        "Content-Length" to bytes.size.toString(),
                        "Accept-Ranges" to "bytes",
                        "Access-Control-Allow-Origin" to "*",
                        "Cache-Control" to MEDIA_CACHE_CONTROL
                    )
                }
            }

            return ReaderAssetCache.createNotFoundResponse()
        }

        if (book.format.equals("txt", ignoreCase = true)) {
            val isChapterRequest = chapterParam != null ||
                targetPath.endsWith(".html", ignoreCase = true) ||
                targetPath.endsWith(".htm", ignoreCase = true)
            if (!isChapterRequest) {
                return ReaderAssetCache.createNotFoundResponse()
            }
            val chapters = chaptersProvider()
            val matchedChapter = chapterParam?.let { idx -> chapters.find { it.index == idx } }
                ?: chapters.find { it.primaryResourcePath.equals(targetPath, ignoreCase = true) }
                ?: return ReaderAssetCache.createNotFoundResponse()

            val channel = session.resolveTxtChannel() ?: return ReaderAssetCache.createNotFoundResponse()
            val bundleJson = session.getOrLoadTxtBundleJson(channel, matchedChapter)
                ?: return ReaderAssetCache.createNotFoundResponse()
            if (isClosed.get()) return ReaderAssetCache.createNotFoundResponse()
            return buildJsonResponse(bundleJson)
        }

        return ReaderAssetCache.createNotFoundResponse()
    }

    private fun buildJsonResponse(json: String): WebResourceResponse {
        val converted = ChineseScriptConverter.convertBundleJson(json, chineseConversionProvider())
        val bytes = converted.toByteArray(Charsets.UTF_8)
        return WebResourceResponse("application/json", "UTF-8", ByteArrayInputStream(bytes)).apply {
            setStatusCodeAndReasonPhrase(200, "OK")
            responseHeaders = mapOf(
                "Content-Length" to bytes.size.toString(),
                "Access-Control-Allow-Origin" to "*",
                "Cache-Control" to "no-cache"
            )
        }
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
        private const val MEDIA_CACHE_CONTROL = "public, max-age=86400, immutable"
        private const val DEFAULT_HARVEST_START_DELAY_MS = 1_500L
        private const val FOREGROUND_YIELD_WINDOW_MS = 16L
        private const val FOREGROUND_YIELD_HARVEST_MS = 25L

        fun getResourcePrefix(bookUuid: String): String = "/books/${bookUuid.lowercase()}/"

        fun getVirtualDomain(bookUuid: String): String = "${READER_VIRTUAL_ORIGIN}books/${bookUuid.lowercase()}/"

        fun buildChapterUrl(bookUuid: String, chapter: Chapter): String {
            val base = getVirtualDomain(bookUuid)
            val entryPath = chapter.primaryResourcePath
                .substringBefore('#')
                .removePrefix("/")
            return "$base$entryPath?$READER_CHAPTER_QUERY_PARAM=${chapter.index}"
        }

        fun resolveChapterUrls(book: Book, chapters: List<Chapter>): List<String?> {
            return resolveChapterUrls(book.bookUuid, chapters)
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
                "otf" -> "font/otf"
                "ttf" -> "font/ttf"
                "woff" -> "font/woff"
                "woff2" -> "font/woff2"
                "eot" -> "application/vnd.ms-fontobject"
                "sfnt" -> "font/sfnt"
                "mp3" -> "audio/mpeg"
                "m4a" -> "audio/mp4"
                "mp4" -> "video/mp4"
                else -> "application/octet-stream"
            }
        }
    }
}
