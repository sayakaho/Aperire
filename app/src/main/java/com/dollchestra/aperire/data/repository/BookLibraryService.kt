package com.dollchestra.aperire.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.room.withTransaction
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookCategoryCrossRef
import com.dollchestra.aperire.data.db.BookEntity
import com.dollchestra.aperire.data.db.BookManifestEntity
import com.dollchestra.aperire.data.db.ChapterEntity
import com.dollchestra.aperire.data.db.ReadingProgressEntity
import com.dollchestra.aperire.data.parser.ParsedBook
import com.dollchestra.aperire.data.parser.BookArchive
import com.dollchestra.aperire.data.parser.BookArchiveOpener
import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.data.parser.epub.EpubChapterPipeline
import com.dollchestra.aperire.data.parser.epub.EpubParser
import com.dollchestra.aperire.data.parser.mobi.MobiArchive
import com.dollchestra.aperire.data.parser.mobi.MobiParser
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.data.parser.txt.TxtParser
import com.dollchestra.aperire.data.storage.BookScanner
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.data.storage.FileProbe
import com.dollchestra.aperire.data.storage.ScannedFile
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFileNotFoundException
import com.dollchestra.aperire.domain.book.BookStorageException
import com.dollchestra.aperire.domain.book.CoverProbeState
import com.dollchestra.aperire.domain.book.FileDescriptorOpenFailedException
import com.dollchestra.aperire.domain.book.StoragePermissionRevokedException
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.BookshelfInspectionResult
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.ui.reader.engine.BookSessionPool
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.UncheckedIOException
import java.util.Collections
import java.util.IdentityHashMap
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.ZipException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class ImportBookRequest(
    val uri: Uri,
    val displayName: String,
    val knownLastModified: Long = 0L
)

/**
 * 图书库入库管线、目录扫描、多维防重与物理文件原位自愈服务。
 *
 * 维护 [importMutex] 串行化入库临界区，并通过按 `bookId` 分片的 [bookLocks] 串行化单本图书的元数据回填与原位自愈；
 * 物理副本复制失败或数据库事务回滚时自动清理未落库的残留文件。
 */
class BookLibraryService(
    private val context: Context,
    private val categoryRepository: CategoryRepository,
    private val bookRepository: BookRepository
) {
    companion object {
        private const val TAG = "BookLibraryService"
        const val UUID_COLLISION_SUFFIX_LENGTH = 8
        private const val BOOK_LOCK_STRIPE_COUNT = 64
        private const val BATCH_PARSE_CONCURRENCY_MAX = 4
        private const val PROGRESS_EMIT_INTERVAL_MS = 80L
    }

    private data class ParsedBookPayload(
        val parsed: ParsedBook,
        val bookUuid: String,
        val coverRelativePath: String?,
        val coverProbeState: CoverProbeState,
        val pendingCoverFile: File? = null
    )

    private sealed interface PreparedBatchItem {
        data class Existing(
            val entity: BookEntity,
            val updatedEntity: BookEntity? = null
        ) : PreparedBatchItem

        data class ReadyToInsert(
            val payload: ParsedBookPayload,
            val displayName: String,
            val effectiveSourceUri: String,
            val storedFileUri: String,
            val fileHash: String,
            val fileSize: Long,
            val fileLastModified: Long,
            val sandboxFile: File? = null,
            val reviveTarget: BookEntity? = null
        ) : PreparedBatchItem
    }

    private data class CommittedBookRecord(
        val book: Book,
        val chapters: List<com.dollchestra.aperire.domain.book.Chapter>? = null,
        val progress: com.dollchestra.aperire.domain.book.ReadingProgress? = null
    )

    private val db = AppDatabase.getInstance(context)
    private val bookDao = db.bookDao()
    private val categoryDao = db.categoryDao()
    private val importMutex = Mutex()
    private val bookLocks = Array(BOOK_LOCK_STRIPE_COUNT) { Mutex() }
    private val failedProbeSignatures = ConcurrentHashMap<Long, Pair<Long, Long>>()

    private fun bookLockFor(bookId: Long): Mutex {
        val index = ((bookId xor (bookId ushr 32)).toInt()) and (BOOK_LOCK_STRIPE_COUNT - 1)
        return bookLocks[index]
    }

    suspend fun importBook(
        uri: Uri,
        displayName: String,
        categoryName: String? = null,
        sourceUri: String? = null,
        sourceDisplayPath: String? = null,
        isReference: Boolean = true
    ): Long = withContext(Dispatchers.IO) {
        importMutex.withLock {
            importBookLocked(uri, displayName, categoryName, sourceUri, sourceDisplayPath, isReference)
        }
    }

    suspend fun importBooks(
        items: List<Pair<Uri, String>>,
        categoryName: String? = null,
        isReference: Boolean = true
    ): List<Long> = importBooksBatch(
        requests = items.map { (uri, name) -> ImportBookRequest(uri = uri, displayName = name) },
        categoryName = categoryName,
        categoryIds = emptyList(),
        isReference = isReference
    )

    suspend fun importBooksWithCategories(
        items: List<Pair<Uri, String>>,
        categoryIds: List<Long>,
        isReference: Boolean = true
    ): List<Long> = importBooksBatch(
        requests = items.map { (uri, name) -> ImportBookRequest(uri = uri, displayName = name) },
        categoryName = null,
        categoryIds = categoryIds,
        isReference = isReference
    )

    /**
     * 批量导入管线：受控并发解析物理文件与封面，随后通过单次 Room 事务原子落库，
     * 避免逐本提交触发 N 次全书库响应式重算与界面重绘风暴。
     */
    suspend fun importBooksBatch(
        requests: List<ImportBookRequest>,
        categoryIds: List<Long> = emptyList(),
        categoryName: String? = null,
        isReference: Boolean = true,
        onProgress: ((processed: Int, total: Int) -> Unit)? = null
    ): List<Long> = withContext(Dispatchers.IO) {
        if (requests.isEmpty()) return@withContext emptyList()
        importMutex.withLock {
            importBooksBatchLocked(
                requests = requests,
                categoryIds = categoryIds,
                categoryName = categoryName,
                isReference = isReference,
                onProgress = onProgress
            )
        }
    }

    suspend fun scanCandidateFiles(
        settings: BookManagementSettings,
        onProgress: ((scannedCount: Int, currentDir: String) -> Unit)? = null
    ): List<ScannedFile> = withContext(Dispatchers.IO) {
        BookScanner(context).scan(settings, onProgress)
    }

    suspend fun getExistingBookFingerprints(): ExistingBookFingerprints = withContext(Dispatchers.IO) {
        val projections = bookDao.getBookFingerprints()
        ExistingBookFingerprints(
            sourceUris = projections.mapNotNull { it.sourceUri }.toSet(),
            fileNamesAndSizes = projections.map { it.originalFileName to it.fileSize }.toSet(),
            titlesAndSizes = projections.map { ExistingBookFingerprints.normalizeTitle(it.title) to it.fileSize }.toSet(),
            fileHashes = projections.mapNotNull { it.fileHash }.toSet()
        )
    }

    /**
     * 获取指定图书，并在其为缺少伴生清单的存量 EPUB 时按需从物理文件回填扩展元信息。
     */
    suspend fun ensureBookMetadata(bookId: Long): Book? = withContext(Dispatchers.IO) {
        bookLockFor(bookId).withLock {
            ensureBookMetadataUnlocked(bookId)
        }
    }

    /**
     * 为尚未扫描插图清单的归档书籍执行按需轻量收割并落盘（空结果写入 `"[]"` 以区分未扫描 `null`）。
     */
    suspend fun ensureBookIllustrations(bookId: Long): Book? = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        bookRepository.cache.getBookIfFullyLoaded(bookId)?.let { cached ->
            if (!cached.needsIllustrationHarvest()) {
                return@withContext cached
            }
        }

        bookLockFor(bookId).withLock {
            currentCoroutineContext().ensureActive()
            val book = ensureBookMetadataUnlocked(bookId) ?: return@withLock null
            if (!book.needsIllustrationHarvest()) {
                return@withLock book
            }

            val chapters = bookRepository.getChapters(bookId)
            if (chapters.isEmpty()) return@withLock book

            val coroutineContext = currentCoroutineContext()
            try {
                val (illustrations, totalWords) = BookArchiveOpener.open(
                    context = context,
                    fileUri = book.fileUri,
                    format = book.format
                ).use { archive ->
                    EpubChapterPipeline().harvestBook(
                        archive = archive,
                        bookId = bookId,
                        chapters = chapters,
                        coverPath = book.coverPath,
                        onBeforeChapter = { coroutineContext.ensureActive() }
                    )
                }

                val wordCountToPersist = if (book.wordCount <= 0L) totalWords else 0L
                bookRepository.saveHarvestedMetadata(
                    bookId = bookId,
                    illustrations = illustrations,
                    wordCount = wordCountToPersist,
                    persistIllustrations = true
                )
                bookRepository.cache.getBook(bookId) ?: book.copy(
                    illustrationsJson = Json.encodeToString(illustrations),
                    wordCount = if (wordCountToPersist > 0L) wordCountToPersist else book.wordCount
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "On-demand illustration harvest failed for book $bookId (${book.fileUri})", e)
                book
            }
        }
    }

    private fun Book.needsIllustrationHarvest(): Boolean {
        if (illustrationsJson != null || isRemovedFromShelf) return false
        return fileUri.isNotBlank() && BookFormat.isArchiveFormat(format)
    }

    private suspend fun ensureBookMetadataUnlocked(bookId: Long): Book? {
        currentCoroutineContext().ensureActive()
        if (bookRepository.cache.isFullyLoaded(bookId)) {
            bookRepository.cache.getBook(bookId)?.let { return it }
        }

        val entity = bookDao.getBookById(bookId) ?: return null
        val manifest = bookDao.getManifest(bookId)

        if (entity.removedAt != null || entity.fileUri.isBlank() || !BookFormat.isArchiveFormat(entity.format) || manifest != null) {
            val domain = entity.toDomain(manifest)
            bookRepository.cache.putBook(domain, includesManifest = manifest != null || entity.removedAt != null)
            return domain
        }

        return try {
            BookArchiveOpener.open(context, entity.fileUri, entity.format).use { archive ->
                val parsedInfo = when (archive) {
                    is EpubArchive -> EpubParser.parseEpub(archive, entity.title)
                    is MobiArchive -> MobiParser.parseMobi(archive, entity.title, entity.format)
                    else -> error("Unsupported archive type for metadata backfill: ${entity.format}")
                }
                val updated = entity.mergeParsedMetadata(parsedInfo)
                val updatedManifest = BookManifestEntity(
                    bookId = bookId,
                    tocJson = if (parsedInfo.tocTree.isNotEmpty()) Json.encodeToString(parsedInfo.tocTree) else null,
                    illustrationsJson = null
                )

                db.withTransaction {
                    bookDao.updateBook(updated)
                    bookDao.upsertManifest(updatedManifest)
                }

                val domain = updated.toDomain(updatedManifest)
                bookRepository.cache.putBook(domain, includesManifest = true)
                domain
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "EPUB metadata backfill failed for book $bookId (${entity.fileUri}); will retry on next open", e)
            val domain = entity.toDomain(manifest)
            bookRepository.cache.putBook(domain, includesManifest = false)
            domain
        }
    }

    /**
     * 原位修改自愈握手协议：
     * 探测物理文件大小或修改时间戳变动时，重新计算指纹、解析章节并按旧章节标题智能重锚定阅读进度。
     */
    suspend fun ensureFreshBook(
        bookId: Long,
        knownProbe: FileProbe? = null
    ): Book? = withContext(Dispatchers.IO) {
        bookLockFor(bookId).withLock {
            ensureFreshBookUnlocked(bookId, knownProbe, forceReparse = false)
        }
    }

    /**
     * 强制重新解析指定书籍的章节结构、元数据与目录，并按原章节标题重锚定阅读进度。
     */
    suspend fun reparseBook(bookId: Long): Book? = withContext(Dispatchers.IO) {
        bookLockFor(bookId).withLock {
            ensureFreshBookUnlocked(bookId, knownProbe = null, forceReparse = true)
        }
    }

    private suspend fun ensureFreshBookUnlocked(
        bookId: Long,
        knownProbe: FileProbe?,
        forceReparse: Boolean
    ): Book? {
        currentCoroutineContext().ensureActive()
        val entity = bookDao.getBookById(bookId) ?: return null
        if (entity.removedAt != null) {
            return if (forceReparse) null else ensureBookMetadataUnlocked(bookId)
        }
        val probe = knownProbe ?: BookStorageHelper.probeFile(context, entity.fileUri)
        if (probe == null) {
            if (forceReparse) {
                throw BookFileNotFoundException(entity.fileUri)
            }
            return ensureBookMetadataUnlocked(bookId)
        }

        val isSizeChanged = probe.size != entity.fileSize
        val isMtimeChanged = probe.lastModified > 0L &&
            entity.fileLastModified > 0L &&
            probe.lastModified != entity.fileLastModified

        if (!forceReparse && !isSizeChanged && !isMtimeChanged) {
            return ensureBookMetadataUnlocked(bookId)
        }

        val probeSignature = probe.size to probe.lastModified
        if (forceReparse) {
            failedProbeSignatures.remove(bookId)
        } else if (failedProbeSignatures[bookId] == probeSignature) {
            throw IllegalStateException("Content re-parse previously failed for changed book $bookId (${entity.fileUri}) with probe signature $probeSignature")
        }

        val extension = entity.format.lowercase()
        val cleanTitle = entity.originalFileName.substringBeforeLast('.', entity.title)

        val newHash = try {
            BookStorageHelper.calculateFastFingerprint(context, entity.fileUri)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Fingerprint recompute failed for book $bookId (${entity.fileUri})", e)
            entity.fileHash
        }

        val verifiedFallbackCoverPath = entity.coverPath?.takeIf { path ->
            val file = File(context.filesDir, path)
            file.isFile && file.length() > 0L
        }
        val preserveCustomCoverPath = verifiedFallbackCoverPath?.takeIf { path ->
            entity.bookUuid.isNotBlank() &&
                path != BookStorageHelper.resolveCoverRelativePath(entity.bookUuid)
        }
        val fallbackCoverProbeState = when {
            verifiedFallbackCoverPath != null -> CoverProbeState.READY
            entity.coverProbeState == CoverProbeState.MISSING -> CoverProbeState.MISSING
            else -> CoverProbeState.UNPROBED
        }

        var payload: ParsedBookPayload? = null
        try {
            payload = parseUriContent(
                fileUri = entity.fileUri,
                extension = extension,
                cleanTitle = cleanTitle,
                fileSize = probe.size,
                fixedBookUuid = entity.bookUuid.ifBlank { null },
                fallbackCoverPath = verifiedFallbackCoverPath,
                fallbackCoverProbeState = fallbackCoverProbeState
            )
        } catch (ce: CancellationException) {
            cleanupPendingCover(payload)
            throw ce
        } catch (t: Throwable) {
            cleanupPendingCover(payload)
            if (shouldBlacklistProbeFailure(t)) {
                failedProbeSignatures[bookId] = probeSignature
                Log.e(TAG, "Content re-parse failed for changed book $bookId (${entity.fileUri})", t)
            } else {
                Log.w(TAG, "Transient failure re-parsing changed book $bookId (${entity.fileUri}); probe not blacklisted", t)
            }
            throw t
        }

        val committedPayload = if (preserveCustomCoverPath != null) {
            cleanupPendingCover(payload)
            payload.copy(
                coverRelativePath = preserveCustomCoverPath,
                coverProbeState = CoverProbeState.READY,
                pendingCoverFile = null
            )
        } else {
            commitPendingCover(payload)
        }
        val newlyCreatedCoverFile = if (
            verifiedFallbackCoverPath == null &&
            committedPayload.coverProbeState == CoverProbeState.READY &&
            committedPayload.coverRelativePath != null
        ) {
            File(context.filesDir, committedPayload.coverRelativePath)
        } else {
            null
        }

        val parsed = committedPayload.parsed
        val (finalEntity, finalManifest) = try {
            db.withTransaction {
                val oldProgress = bookDao.getProgress(bookId)
                val oldChapters = bookDao.getChapters(bookId)
                val currentChapterTitle = oldProgress?.let { prog ->
                    oldChapters.getOrNull(prog.resumeChapterIndex)?.title
                }

                val maxChapterIdx = (parsed.chapters.size - 1).coerceAtLeast(0)
                val newChapterIndex = if (!currentChapterTitle.isNullOrBlank()) {
                    val matchedIndex = parsed.chapters.indexOfFirst { it.title == currentChapterTitle }
                    if (matchedIndex != -1) matchedIndex else oldProgress.resumeChapterIndex.coerceIn(0, maxChapterIdx)
                } else {
                    oldProgress?.resumeChapterIndex?.coerceIn(0, maxChapterIdx) ?: 0
                }

                bookDao.deleteChaptersByBookId(bookId)
                bookDao.insertChapters(parsed.toChapterEntities(bookId))

                if (oldProgress != null) {
                    val isChapterChanged = newChapterIndex != oldProgress.resumeChapterIndex
                    bookDao.upsertProgress(
                        oldProgress.copy(
                            resumeChapterIndex = newChapterIndex,
                            resumeCharOffset = if (isChapterChanged) 0 else oldProgress.resumeCharOffset,
                            resumeChapterProgress = if (isChapterChanged) 0f else oldProgress.resumeChapterProgress,
                            resumeProgressPercent = if (isChapterChanged) {
                                if (parsed.chapters.isNotEmpty()) newChapterIndex.toFloat() / parsed.chapters.size else 0f
                            } else {
                                oldProgress.resumeProgressPercent
                            },
                            readChapterIndex = oldProgress.readChapterIndex.coerceIn(0, maxChapterIdx)
                        )
                    )
                }

                val updatedEntity = entity.mergeParsedMetadata(parsed).copy(
                    bookUuid = entity.bookUuid.ifBlank { committedPayload.bookUuid },
                    fileHash = newHash,
                    fileSize = probe.size,
                    fileLastModified = probe.lastModified,
                    charset = parsed.charset.ifBlank { entity.charset },
                    totalChapters = parsed.chapters.size,
                    wordCount = parsed.wordCount,
                    coverPath = committedPayload.coverRelativePath,
                    coverProbeState = committedPayload.coverProbeState,
                    title = parsed.title.ifEmpty { entity.title }
                )
                bookDao.updateBook(updatedEntity)

                val existingManifest = bookDao.getManifest(bookId)
                val updatedManifest = BookManifestEntity(
                    bookId = bookId,
                    tocJson = if (parsed.tocTree.isNotEmpty()) {
                        Json.encodeToString(parsed.tocTree)
                    } else if (forceReparse) {
                        null
                    } else {
                        existingManifest?.tocJson
                    },
                    illustrationsJson = if (forceReparse) null else existingManifest?.illustrationsJson
                )
                bookDao.upsertManifest(updatedManifest)
                updatedEntity to updatedManifest
            }
        } catch (t: Throwable) {
            cleanupPendingCover(payload)
            newlyCreatedCoverFile?.let { file ->
                if (file.exists()) file.delete()
            }
            throw t
        }

        failedProbeSignatures.remove(bookId)

        bookRepository.cache.evictChaptersAndProgress(bookId)
        if (preserveCustomCoverPath == null) {
            bookRepository.evictCoverBitmap(bookId)
        }
        BookSessionPool.evict(bookId)
        val domain = finalEntity.toDomain(finalManifest)
        bookRepository.cache.putBook(domain, includesManifest = true)
        return domain
    }

    /**
     * 存量图书批量物理探针巡检与原位自愈 (T1 刷新管线)。
     * 物理文件缺失时仅记录 missing 列表，严禁静默删书以保护用户阅读记录与批注。
     */
    suspend fun inspectAndHealAllBooks(): BookshelfInspectionResult = withContext(Dispatchers.IO) {
        val books = bookRepository.getAllBooks().first()
        val existingManifestBookIds = bookDao.getManifestBookIds().toSet()
        var healedCount = 0
        val missingBookIds = mutableListOf<Long>()

        for (book in books) {
            currentCoroutineContext().ensureActive()
            val probe = BookStorageHelper.probeFile(context, book.fileUri)
            if (probe == null) {
                missingBookIds.add(book.id)
                continue
            }

            val isSizeChanged = probe.size != book.fileSize
            val isMtimeChanged = probe.lastModified > 0L &&
                book.fileLastModified > 0L &&
                probe.lastModified != book.fileLastModified

            if (isSizeChanged || isMtimeChanged) {
                val healedBook = try {
                    ensureFreshBook(book.id, knownProbe = probe)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    Log.w(TAG, "Healing skipped for unparseable book ${book.id}", e)
                    null
                }
                if (healedBook != null && healedBook.fileSize == probe.size) {
                    healedCount++
                }
            } else if (BookFormat.isArchiveFormat(book.format) && book.id !in existingManifestBookIds) {
                ensureBookMetadata(book.id)
            }
        }

        BookshelfInspectionResult(
            totalChecked = books.size,
            healedCount = healedCount,
            missingCount = missingBookIds.size,
            missingBookIds = missingBookIds
        )
    }

    private fun shouldBlacklistProbeFailure(t: Throwable): Boolean {
        val visited = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
        var current: Throwable? = t
        var hasZipException = false
        var hasIoException = false

        while (current != null && visited.add(current)) {
            when (current) {
                is CancellationException,
                is Error,
                is BookStorageException,
                is SecurityException -> return false
                is ZipException -> hasZipException = true
                is IOException, is UncheckedIOException -> hasIoException = true
            }
            current = current.cause
        }

        return hasZipException || !hasIoException
    }

    private fun commitPendingCover(payload: ParsedBookPayload): ParsedBookPayload {
        val tempFile = payload.pendingCoverFile ?: return payload
        val finalCoverFile = BookStorageHelper.resolveCoverFile(context, payload.bookUuid)
        val committed = try {
            BookStorageHelper.commitStagingFile(tempFile, finalCoverFile)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to commit pending cover for book ${payload.bookUuid}", e)
            if (tempFile.exists()) {
                tempFile.delete()
            }
            false
        }
        return if (committed && finalCoverFile.isFile && finalCoverFile.length() > 0L) {
            payload.copy(pendingCoverFile = null)
        } else if (finalCoverFile.isFile && finalCoverFile.length() > 0L) {
            payload.copy(
                coverRelativePath = BookStorageHelper.resolveCoverRelativePath(payload.bookUuid),
                coverProbeState = CoverProbeState.READY,
                pendingCoverFile = null
            )
        } else {
            payload.copy(
                coverRelativePath = null,
                coverProbeState = CoverProbeState.UNPROBED,
                pendingCoverFile = null
            )
        }
    }

    private fun cleanupPendingCover(payload: ParsedBookPayload?) {
        payload?.pendingCoverFile?.let { tempFile ->
            if (tempFile.exists()) {
                tempFile.delete()
            }
        }
    }

    private suspend fun importBookLocked(
        uri: Uri,
        displayName: String,
        categoryName: String?,
        sourceUri: String?,
        sourceDisplayPath: String?,
        isReference: Boolean,
        initialCategoryIds: List<Long>? = null
    ): Long {
        val effectiveSourceUri = sourceUri ?: uri.toString()
        val normalizedDisplayPath = sourceDisplayPath?.trim()?.takeIf { it.isNotEmpty() }

        val existingBySource = bookDao.getBookBySourceUri(effectiveSourceUri)
        if (existingBySource != null) {
            if (normalizedDisplayPath != null && existingBySource.sourceDisplayPath != normalizedDisplayPath) {
                val updated = existingBySource.copy(sourceDisplayPath = normalizedDisplayPath)
                bookDao.updateBook(updated)
                val manifest = bookDao.getManifest(existingBySource.id)
                bookRepository.cache.putBook(updated.toDomain(manifest), includesManifest = true)
            }
            bindCategoriesIfPresent(existingBySource.id, categoryName, initialCategoryIds)
            return existingBySource.id
        }

        val extension = displayName.substringAfterLast('.', "").lowercase()
        val cleanTitle = displayName.substringBeforeLast('.')

        return if (isReference) {
            importReferenceBook(uri, displayName, cleanTitle, extension, effectiveSourceUri, normalizedDisplayPath, categoryName, initialCategoryIds)
        } else {
            importSandboxCopyBook(uri, displayName, cleanTitle, extension, effectiveSourceUri, normalizedDisplayPath, categoryName, initialCategoryIds)
        }
    }

    private suspend fun importReferenceBook(
        uri: Uri,
        displayName: String,
        cleanTitle: String,
        extension: String,
        effectiveSourceUri: String,
        sourceDisplayPath: String?,
        categoryName: String?,
        initialCategoryIds: List<Long>? = null
    ): Long {
        val (fileSize, hash) = (
            context.contentResolver.openFileDescriptor(uri, "r")
                ?: throw FileDescriptorOpenFailedException(uri.toString())
        ).use { pfd ->
            val size = pfd.statSize
            require(size > 0) { "Imported file is empty" }
            size to BookStorageHelper.calculateFastFingerprint(pfd)
        }

        val existingByFile = bookDao.getBookByHash(hash)
            ?: bookDao.getBookByOriginalFile(displayName, fileSize)
        if (existingByFile != null && existingByFile.removedAt == null) {
            val resolvedDisplayPath = sourceDisplayPath ?: existingByFile.sourceDisplayPath
            if (existingByFile.sourceUri != effectiveSourceUri ||
                existingByFile.fileUri != uri.toString() ||
                existingByFile.sourceDisplayPath != resolvedDisplayPath
            ) {
                val probe = BookStorageHelper.probeFile(context, uri.toString())
                val updated = existingByFile.copy(
                    sourceUri = effectiveSourceUri,
                    sourceDisplayPath = resolvedDisplayPath,
                    fileUri = uri.toString(),
                    originalFileName = displayName,
                    fileSize = fileSize,
                    fileLastModified = probe?.lastModified ?: existingByFile.fileLastModified
                )
                bookDao.updateBook(updated)
                val manifest = bookDao.getManifest(existingByFile.id)
                bookRepository.cache.putBook(updated.toDomain(manifest), includesManifest = true)
            }
            bindCategoriesIfPresent(existingByFile.id, categoryName, initialCategoryIds)
            return existingByFile.id
        }

        val reviveTarget = existingByFile?.takeIf { it.removedAt != null }
        val existingValidCoverPath = reviveTarget?.coverPath?.takeIf { File(context.filesDir, it).isFile }
        var payload: ParsedBookPayload? = null
        var committedCoverFile: File? = null
        try {
            payload = parseUriContent(
                fileUri = uri.toString(),
                extension = extension,
                cleanTitle = cleanTitle,
                fileSize = fileSize,
                fixedBookUuid = reviveTarget?.bookUuid?.takeIf { it.isNotBlank() },
                fallbackCoverPath = existingValidCoverPath,
                fallbackCoverProbeState = reviveTarget?.coverProbeState ?: CoverProbeState.UNPROBED
            )
            val lastModified = BookStorageHelper.probeFile(context, effectiveSourceUri)?.lastModified ?: 0L
            val committedPayload = commitPendingCover(payload)
            if (committedPayload.coverProbeState == CoverProbeState.READY &&
                committedPayload.coverRelativePath != null &&
                committedPayload.coverRelativePath != existingValidCoverPath
            ) {
                committedCoverFile = File(context.filesDir, committedPayload.coverRelativePath)
            }
            return persistImportedBook(
                payload = committedPayload,
                displayName = displayName,
                effectiveSourceUri = effectiveSourceUri,
                sourceDisplayPath = sourceDisplayPath,
                storedFileUri = effectiveSourceUri,
                fileHash = hash,
                fileSize = fileSize,
                fileLastModified = lastModified,
                categoryName = categoryName,
                initialCategoryIds = initialCategoryIds,
                reviveTarget = reviveTarget
            )
        } catch (t: Throwable) {
            cleanupPendingCover(payload)
            committedCoverFile?.let { file ->
                if (file.exists()) {
                    file.delete()
                }
            }
            throw t
        }
    }

    private suspend fun importSandboxCopyBook(
        uri: Uri,
        displayName: String,
        cleanTitle: String,
        extension: String,
        effectiveSourceUri: String,
        sourceDisplayPath: String?,
        categoryName: String?,
        initialCategoryIds: List<Long>? = null
    ): Long {
        val booksDir = File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).apply { if (!exists()) mkdirs() }
        val targetFile = File(booksDir, "${UUID.randomUUID()}.$extension")
        var payload: ParsedBookPayload? = null
        var committedCoverFile: File? = null

        try {
            val rawInput = if (uri.scheme == "file") {
                FileInputStream(File(requireNotNull(uri.path)))
            } else {
                context.contentResolver.openInputStream(uri)
                    ?: throw StoragePermissionRevokedException(uri.toString())
            }
            rawInput.use { input ->
                FileOutputStream(targetFile).use { output ->
                    input.copyTo(output)
                }
            }

            val fileSize = targetFile.length()
            require(fileSize > 0) { "Imported file is empty" }
            val hash = BookStorageHelper.calculateFastFingerprint(targetFile)

            val existingByFile = bookDao.getBookByHash(hash)
                ?: bookDao.getBookByOriginalFile(displayName, fileSize)
            if (existingByFile != null && existingByFile.removedAt == null) {
                targetFile.delete()
                if (sourceDisplayPath != null &&
                    existingByFile.sourceDisplayPath != sourceDisplayPath &&
                    (existingByFile.sourceUri == effectiveSourceUri || existingByFile.sourceDisplayPath.isNullOrBlank())
                ) {
                    val updated = existingByFile.copy(sourceDisplayPath = sourceDisplayPath)
                    bookDao.updateBook(updated)
                    val manifest = bookDao.getManifest(existingByFile.id)
                    bookRepository.cache.putBook(updated.toDomain(manifest), includesManifest = true)
                }
                bindCategoriesIfPresent(existingByFile.id, categoryName, initialCategoryIds)
                return existingByFile.id
            }

            val reviveTarget = existingByFile?.takeIf { it.removedAt != null }
            val existingValidCoverPath = reviveTarget?.coverPath?.takeIf { File(context.filesDir, it).isFile }
            val fixedUuid = reviveTarget?.bookUuid?.takeIf { it.isNotBlank() }

            payload = when {
                BookFormat.isArchiveFormat(extension) -> {
                    BookArchiveOpener.open(targetFile, extension).use { archive ->
                        parseArchivePayload(
                            archive = archive,
                            extension = extension,
                            cleanTitle = cleanTitle,
                            fixedBookUuid = fixedUuid,
                            fallbackCoverPath = existingValidCoverPath,
                            fallbackCoverProbeState = reviveTarget?.coverProbeState ?: CoverProbeState.UNPROBED
                        )
                    }
                }
                extension.equals("txt", ignoreCase = true) -> {
                    val txtParsed = TxtParser.parseBook(targetFile, cleanTitle)
                    val finalUuid = fixedUuid ?: resolveUniqueBookUuid(txtParsed.bookUuid)
                    ParsedBookPayload(
                        parsed = txtParsed.copy(bookUuid = finalUuid),
                        bookUuid = finalUuid,
                        coverRelativePath = existingValidCoverPath,
                        coverProbeState = if (existingValidCoverPath != null) CoverProbeState.READY else CoverProbeState.MISSING
                    )
                }
                else -> error("Unsupported file format: .$extension")
            }

            val committedPayload = commitPendingCover(payload)
            if (committedPayload.coverProbeState == CoverProbeState.READY &&
                committedPayload.coverRelativePath != null &&
                committedPayload.coverRelativePath != existingValidCoverPath
            ) {
                committedCoverFile = File(context.filesDir, committedPayload.coverRelativePath)
            }

            return persistImportedBook(
                payload = committedPayload,
                displayName = displayName,
                effectiveSourceUri = effectiveSourceUri,
                sourceDisplayPath = sourceDisplayPath,
                storedFileUri = targetFile.absolutePath,
                fileHash = hash,
                fileSize = fileSize,
                fileLastModified = targetFile.lastModified(),
                categoryName = categoryName,
                initialCategoryIds = initialCategoryIds,
                reviveTarget = reviveTarget
            )
        } catch (e: Throwable) {
            cleanupPendingCover(payload)
            committedCoverFile?.let { file ->
                if (file.exists()) {
                    file.delete()
                }
            }
            if (targetFile.exists()) {
                targetFile.delete()
            }
            throw e
        }
    }

    private suspend fun importBooksBatchLocked(
        requests: List<ImportBookRequest>,
        categoryIds: List<Long>,
        categoryName: String?,
        isReference: Boolean,
        onProgress: ((processed: Int, total: Int) -> Unit)?
    ): List<Long> {
        val total = requests.size
        val existingBooks = bookDao.getAllBooksIncludingRemovedSnapshot()
        val existingBySource = HashMap<String, BookEntity>(existingBooks.size)
        val existingByFile = HashMap<Pair<String, Long>, BookEntity>(existingBooks.size)
        val existingByHash = HashMap<String, BookEntity>(existingBooks.size)
        val reservedUuids = ConcurrentHashMap.newKeySet<String>(existingBooks.size + total)
        for (book in existingBooks) {
            if (book.removedAt == null) {
                book.sourceUri?.let { existingBySource[it] = book }
            }
            val fileKey = book.originalFileName to book.fileSize
            val prevByFile = existingByFile[fileKey]
            if (prevByFile == null || (prevByFile.removedAt != null && book.removedAt == null)) {
                existingByFile[fileKey] = book
            }
            book.fileHash?.let { hash ->
                val prevByHash = existingByHash[hash]
                if (prevByHash == null || (prevByHash.removedAt != null && book.removedAt == null)) {
                    existingByHash[hash] = book
                }
            }
            if (book.bookUuid.isNotBlank()) {
                reservedUuids.add(book.bookUuid)
            }
        }

        val allCategoriesSnapshot = categoryDao.getAllCategoriesSnapshot().map { it.toDomain() }
        File(context.filesDir, BookStorageHelper.COVERS_DIR).mkdirs()
        val sandboxBooksDir = if (!isReference) {
            File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).apply { if (!exists()) mkdirs() }
        } else {
            null
        }

        val concurrency = minOf(
            BATCH_PARSE_CONCURRENCY_MAX,
            Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        )
        val parseSemaphore = Semaphore(concurrency)
        val completedCounter = AtomicInteger(0)
        val lastProgressEmitAt = AtomicLong(0L)
        val preparedToClean = Collections.synchronizedList(mutableListOf<PreparedBatchItem.ReadyToInsert>())

        val preparedItems: List<PreparedBatchItem> = try {
            coroutineScope {
                requests.map { request ->
                    async(Dispatchers.IO) {
                        parseSemaphore.withPermit {
                            currentCoroutineContext().ensureActive()
                            val item = prepareBatchItem(
                                request = request,
                                isReference = isReference,
                                sandboxBooksDir = sandboxBooksDir,
                                existingBySource = existingBySource,
                                existingByFile = existingByFile,
                                existingByHash = existingByHash,
                                reservedUuids = reservedUuids
                            )
                            if (item is PreparedBatchItem.ReadyToInsert) {
                                preparedToClean.add(item)
                            }
                            val done = completedCounter.incrementAndGet()
                            if (onProgress != null) {
                                val now = SystemClock.uptimeMillis()
                                val prev = lastProgressEmitAt.get()
                                if (done == total || (now - prev >= PROGRESS_EMIT_INTERVAL_MS && lastProgressEmitAt.compareAndSet(prev, now))) {
                                    onProgress(done, total)
                                }
                            }
                            item
                        }
                    }
                }.awaitAll()
            }
        } catch (t: Throwable) {
            cleanupPreparedBatchItems(preparedToClean)
            throw t
        }

        // 批次内防重，并将同批次重复项指向首个待插入项索引，避免并发解析产生重复入库
        val batchSourceOwner = HashMap<String, Int>()
        val batchFileOwner = HashMap<Pair<String, Long>, Int>()
        val batchHashOwner = HashMap<String, Int>()
        val duplicateOfIndex = IntArray(preparedItems.size) { -1 }
        val uniqueInserts = mutableListOf<Pair<Int, PreparedBatchItem.ReadyToInsert>>()

        preparedItems.forEachIndexed { index, item ->
            if (item is PreparedBatchItem.ReadyToInsert) {
                val existingIdx = batchSourceOwner[item.effectiveSourceUri]
                    ?: batchFileOwner[item.displayName to item.fileSize]
                    ?: batchHashOwner[item.fileHash]
                if (existingIdx != null) {
                    duplicateOfIndex[index] = existingIdx
                    cleanupPendingCover(item.payload)
                    item.sandboxFile?.let { if (it.exists()) it.delete() }
                } else {
                    batchSourceOwner[item.effectiveSourceUri] = index
                    batchFileOwner[item.displayName to item.fileSize] = index
                    batchHashOwner[item.fileHash] = index
                    uniqueInserts.add(index to item)
                }
            }
        }

        val committedCoverFiles = mutableListOf<File>()
        val committedInserts = LinkedHashMap<Int, PreparedBatchItem.ReadyToInsert>(uniqueInserts.size)
        val committedRecords = mutableListOf<CommittedBookRecord>()
        val resultIds = LongArray(preparedItems.size)

        try {
            for ((index, item) in uniqueInserts) {
                val previousCoverPath = item.reviveTarget?.coverPath?.takeIf { File(context.filesDir, it).isFile }
                val committedPayload = commitPendingCover(item.payload)
                if (committedPayload.coverProbeState == CoverProbeState.READY &&
                    committedPayload.coverRelativePath != null &&
                    committedPayload.coverRelativePath != previousCoverPath
                ) {
                    committedCoverFiles.add(File(context.filesDir, committedPayload.coverRelativePath))
                }
                committedInserts[index] = item.copy(payload = committedPayload)
            }

            val resolvedCategoryNameId = if (categoryIds.isEmpty() && !categoryName.isNullOrBlank()) {
                categoryRepository.getOrCreateCategory(categoryName).id
            } else {
                null
            }
            val effectiveCategoryIds = when {
                categoryIds.isNotEmpty() -> categoryIds
                resolvedCategoryNameId != null -> listOf(resolvedCategoryNameId)
                else -> emptyList()
            }

            db.withTransaction {
                preparedItems.forEachIndexed { index, item ->
                    when (item) {
                        is PreparedBatchItem.Existing -> {
                            val entityToUse = item.updatedEntity?.also { updated ->
                                bookDao.updateBook(updated)
                                val manifest = bookDao.getManifest(updated.id)
                                committedRecords.add(CommittedBookRecord(updated.toDomain(manifest)))
                            } ?: item.entity
                            if (effectiveCategoryIds.isNotEmpty()) {
                                categoryDao.insertBookCategoryCrossRefs(
                                    effectiveCategoryIds.map { BookCategoryCrossRef(entityToUse.id, it) }
                                )
                            }
                            resultIds[index] = entityToUse.id
                        }
                        is PreparedBatchItem.ReadyToInsert -> {
                            val dupOwner = duplicateOfIndex[index]
                            if (dupOwner >= 0) {
                                resultIds[index] = resultIds[dupOwner]
                            } else {
                                val ready = committedInserts.getValue(index)
                                val record = insertPreparedBookInTransaction(
                                    item = ready,
                                    explicitCategoryIds = effectiveCategoryIds,
                                    allCategoriesSnapshot = allCategoriesSnapshot
                                )
                                committedRecords.add(record)
                                resultIds[index] = record.book.id
                            }
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            cleanupPreparedBatchItems(uniqueInserts.map { it.second })
            committedCoverFiles.forEach { file ->
                if (file.exists()) file.delete()
            }
            throw t
        }

        for (record in committedRecords) {
            bookRepository.cache.putBook(record.book, includesManifest = true)
            record.chapters?.let { bookRepository.cache.putChapters(record.book.id, it) }
            record.progress?.let { bookRepository.cache.putProgress(it) }
        }

        return resultIds.toList()
    }

    private suspend fun prepareBatchItem(
        request: ImportBookRequest,
        isReference: Boolean,
        sandboxBooksDir: File?,
        existingBySource: Map<String, BookEntity>,
        existingByFile: Map<Pair<String, Long>, BookEntity>,
        existingByHash: Map<String, BookEntity>,
        reservedUuids: MutableSet<String>
    ): PreparedBatchItem {
        val uri = request.uri
        val displayName = request.displayName
        val effectiveSourceUri = uri.toString()

        existingBySource[effectiveSourceUri]?.let { existing ->
            return PreparedBatchItem.Existing(entity = existing)
        }

        val extension = displayName.substringAfterLast('.', "").lowercase()
        val cleanTitle = displayName.substringBeforeLast('.')

        if (isReference) {
            if (uri.scheme == "content") {
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: SecurityException) {}
            }

            val (fileSize, hash) = (
                context.contentResolver.openFileDescriptor(uri, "r")
                    ?: throw FileDescriptorOpenFailedException(effectiveSourceUri)
            ).use { pfd ->
                val size = pfd.statSize
                require(size > 0) { "Imported file is empty" }
                size to BookStorageHelper.calculateFastFingerprint(pfd)
            }

            val existing = existingByHash[hash] ?: existingByFile[displayName to fileSize]
            if (existing != null && existing.removedAt == null) {
                val updated = if (existing.sourceUri != effectiveSourceUri || existing.fileUri != effectiveSourceUri) {
                    val lastModified = request.knownLastModified.takeIf { it > 0L }
                        ?: BookStorageHelper.probeFile(context, effectiveSourceUri)?.lastModified
                        ?: existing.fileLastModified
                    existing.copy(
                        sourceUri = effectiveSourceUri,
                        fileUri = effectiveSourceUri,
                        originalFileName = displayName,
                        fileSize = fileSize,
                        fileLastModified = lastModified
                    )
                } else {
                    null
                }
                return PreparedBatchItem.Existing(entity = existing, updatedEntity = updated)
            }

            val reviveTarget = existing?.takeIf { it.removedAt != null }
            val existingValidCoverPath = reviveTarget?.coverPath?.takeIf { File(context.filesDir, it).isFile }
            var payload: ParsedBookPayload? = null
            try {
                payload = parseUriContent(
                    fileUri = effectiveSourceUri,
                    extension = extension,
                    cleanTitle = cleanTitle,
                    fileSize = fileSize,
                    fixedBookUuid = reviveTarget?.bookUuid?.takeIf { it.isNotBlank() },
                    fallbackCoverPath = existingValidCoverPath,
                    fallbackCoverProbeState = reviveTarget?.coverProbeState ?: CoverProbeState.UNPROBED,
                    reservedUuids = reservedUuids
                )
                val lastModified = request.knownLastModified.takeIf { it > 0L }
                    ?: BookStorageHelper.probeFile(context, effectiveSourceUri)?.lastModified
                    ?: 0L
                return PreparedBatchItem.ReadyToInsert(
                    payload = payload,
                    displayName = displayName,
                    effectiveSourceUri = effectiveSourceUri,
                    storedFileUri = effectiveSourceUri,
                    fileHash = hash,
                    fileSize = fileSize,
                    fileLastModified = lastModified,
                    reviveTarget = reviveTarget
                )
            } catch (t: Throwable) {
                cleanupPendingCover(payload)
                throw t
            }
        } else {
            val booksDir = requireNotNull(sandboxBooksDir)
            val targetFile = File(booksDir, "${UUID.randomUUID()}.$extension")
            var payload: ParsedBookPayload? = null
            try {
                val rawInput = if (uri.scheme == "file") {
                    FileInputStream(File(requireNotNull(uri.path)))
                } else {
                    context.contentResolver.openInputStream(uri)
                        ?: throw StoragePermissionRevokedException(effectiveSourceUri)
                }
                rawInput.use { input ->
                    FileOutputStream(targetFile).use { output ->
                        input.copyTo(output)
                    }
                }

                val fileSize = targetFile.length()
                require(fileSize > 0) { "Imported file is empty" }
                val hash = BookStorageHelper.calculateFastFingerprint(targetFile)

                val existing = existingByHash[hash] ?: existingByFile[displayName to fileSize]
                if (existing != null && existing.removedAt == null) {
                    targetFile.delete()
                    return PreparedBatchItem.Existing(entity = existing)
                }

                val reviveTarget = existing?.takeIf { it.removedAt != null }
                val existingValidCoverPath = reviveTarget?.coverPath?.takeIf { File(context.filesDir, it).isFile }
                val fixedUuid = reviveTarget?.bookUuid?.takeIf { it.isNotBlank() }

                payload = when {
                    BookFormat.isArchiveFormat(extension) -> {
                        BookArchiveOpener.open(targetFile, extension).use { archive ->
                            parseArchivePayload(
                                archive = archive,
                                extension = extension,
                                cleanTitle = cleanTitle,
                                fixedBookUuid = fixedUuid,
                                fallbackCoverPath = existingValidCoverPath,
                                fallbackCoverProbeState = reviveTarget?.coverProbeState ?: CoverProbeState.UNPROBED,
                                reservedUuids = reservedUuids
                            )
                        }
                    }
                    extension.equals("txt", ignoreCase = true) -> {
                        val txtParsed = TxtParser.parseBook(targetFile, cleanTitle)
                        val finalUuid = fixedUuid ?: reserveUniqueBookUuid(txtParsed.bookUuid, reservedUuids)
                        ParsedBookPayload(
                            parsed = txtParsed.copy(bookUuid = finalUuid),
                            bookUuid = finalUuid,
                            coverRelativePath = existingValidCoverPath,
                            coverProbeState = if (existingValidCoverPath != null) CoverProbeState.READY else CoverProbeState.MISSING
                        )
                    }
                    else -> error("Unsupported file format: .$extension")
                }

                return PreparedBatchItem.ReadyToInsert(
                    payload = payload,
                    displayName = displayName,
                    effectiveSourceUri = effectiveSourceUri,
                    storedFileUri = targetFile.absolutePath,
                    fileHash = hash,
                    fileSize = fileSize,
                    fileLastModified = targetFile.lastModified(),
                    sandboxFile = targetFile,
                    reviveTarget = reviveTarget
                )
            } catch (t: Throwable) {
                cleanupPendingCover(payload)
                if (targetFile.exists()) {
                    targetFile.delete()
                }
                throw t
            }
        }
    }

    private suspend fun insertPreparedBookInTransaction(
        item: PreparedBatchItem.ReadyToInsert,
        explicitCategoryIds: List<Long>,
        allCategoriesSnapshot: List<Category>
    ): CommittedBookRecord {
        val record = commitBookInTransaction(
            payload = item.payload,
            displayName = item.displayName,
            effectiveSourceUri = item.effectiveSourceUri,
            sourceDisplayPath = null,
            storedFileUri = item.storedFileUri,
            fileHash = item.fileHash,
            fileSize = item.fileSize,
            fileLastModified = item.fileLastModified,
            reviveTarget = item.reviveTarget
        )

        if (explicitCategoryIds.isNotEmpty()) {
            categoryDao.insertBookCategoryCrossRefs(
                explicitCategoryIds.map { BookCategoryCrossRef(bookId = record.book.id, categoryId = it) }
            )
        }

        return record
    }

    private fun cleanupPreparedBatchItems(items: List<PreparedBatchItem.ReadyToInsert>) {
        synchronized(items) {
            for (item in items) {
                cleanupPendingCover(item.payload)
                item.sandboxFile?.let { file ->
                    if (file.exists()) file.delete()
                }
            }
        }
    }

    private suspend fun parseUriContent(
        fileUri: String,
        extension: String,
        cleanTitle: String,
        fileSize: Long,
        fixedBookUuid: String? = null,
        fallbackCoverPath: String? = null,
        fallbackCoverProbeState: CoverProbeState = CoverProbeState.UNPROBED,
        reservedUuids: MutableSet<String>? = null
    ): ParsedBookPayload {
        return if (BookFormat.isArchiveFormat(extension)) {
            val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, fileUri)
            if (sandboxFile != null) {
                if (!sandboxFile.exists()) throw BookFileNotFoundException(fileUri)
                BookArchiveOpener.open(sandboxFile, extension).use { archive ->
                    parseArchivePayload(
                        archive = archive,
                        extension = extension,
                        cleanTitle = cleanTitle,
                        fixedBookUuid = fixedBookUuid,
                        fallbackCoverPath = fallbackCoverPath,
                        fallbackCoverProbeState = fallbackCoverProbeState,
                        reservedUuids = reservedUuids
                    )
                }
            } else {
                val pfd = BookStorageHelper.openFileDescriptor(context, fileUri)
                var archive: BookArchive? = null
                try {
                    archive = BookArchiveOpener.open(pfd, extension)
                    parseArchivePayload(
                        archive = archive,
                        extension = extension,
                        cleanTitle = cleanTitle,
                        fixedBookUuid = fixedBookUuid,
                        fallbackCoverPath = fallbackCoverPath,
                        fallbackCoverProbeState = fallbackCoverProbeState,
                        reservedUuids = reservedUuids
                    )
                } finally {
                    if (archive != null) {
                        archive.close()
                    } else {
                        runCatching { pfd.close() }
                    }
                }
            }
        } else {
            val info = TxtParser.parseBook(
                inputStreamProvider = { BookStorageHelper.openInputStream(context, fileUri) },
                fileSize = fileSize,
                fallbackTitle = cleanTitle
            )
            val finalUuid = fixedBookUuid ?: if (reservedUuids != null) {
                reserveUniqueBookUuid(info.bookUuid, reservedUuids)
            } else {
                resolveUniqueBookUuid(info.bookUuid)
            }
            val probeState = if (fallbackCoverPath != null) CoverProbeState.READY else CoverProbeState.MISSING
            ParsedBookPayload(
                parsed = info.copy(bookUuid = finalUuid),
                bookUuid = finalUuid,
                coverRelativePath = fallbackCoverPath,
                coverProbeState = probeState
            )
        }
    }

    private suspend fun parseArchivePayload(
        archive: BookArchive,
        extension: String,
        cleanTitle: String,
        fixedBookUuid: String?,
        fallbackCoverPath: String?,
        fallbackCoverProbeState: CoverProbeState = CoverProbeState.UNPROBED,
        reservedUuids: MutableSet<String>? = null
    ): ParsedBookPayload {
        val info = when (archive) {
            is EpubArchive -> EpubParser.parseEpub(archive, cleanTitle)
            is MobiArchive -> MobiParser.parseMobi(archive, cleanTitle, extension)
            else -> error("Unsupported archive type: $extension")
        }
        val finalUuid = fixedBookUuid ?: if (reservedUuids != null) {
            reserveUniqueBookUuid(info.bookUuid, reservedUuids)
        } else {
            resolveUniqueBookUuid(info.bookUuid)
        }
        var coverRelativePath = fallbackCoverPath
        var coverProbeState = if (fallbackCoverPath != null) CoverProbeState.READY else fallbackCoverProbeState
        var pendingCoverFile: File? = null
        if (info.coverPath != null) {
            pendingCoverFile = extractNormalizedStagingCover(archive, info.coverPath, finalUuid)
            if (pendingCoverFile != null) {
                coverRelativePath = BookStorageHelper.resolveCoverRelativePath(finalUuid)
                coverProbeState = CoverProbeState.READY
            } else if (coverRelativePath == null) {
                coverProbeState = CoverProbeState.MISSING
            }
        } else if (coverRelativePath == null) {
            coverProbeState = CoverProbeState.MISSING
        }
        return ParsedBookPayload(
            parsed = info.copy(bookUuid = finalUuid),
            bookUuid = finalUuid,
            coverRelativePath = coverRelativePath,
            coverProbeState = coverProbeState,
            pendingCoverFile = pendingCoverFile
        )
    }

    private fun extractNormalizedStagingCover(
        archive: BookArchive,
        coverPath: String,
        bookUuid: String
    ): File? {
        val finalCoverFile = BookStorageHelper.resolveCoverFile(context, bookUuid)
        val coversDir = finalCoverFile.parentFile ?: return null
        val stagingFile = File(
            coversDir,
            "${finalCoverFile.name}.${UUID.randomUUID()}${BookStorageHelper.TEMP_FILE_SUFFIX}"
        )
        return try {
            val rawCoverBytes = EpubParser.readCoverBytes(archive, coverPath)
            if (rawCoverBytes == null || rawCoverBytes.isEmpty()) {
                return null
            }
            BookStorageHelper.writeNormalizedCover(rawCoverBytes, stagingFile)
            if (stagingFile.exists() && stagingFile.length() > 0L) {
                stagingFile
            } else {
                stagingFile.delete()
                null
            }
        } catch (ce: CancellationException) {
            stagingFile.delete()
            throw ce
        } catch (e: Exception) {
            stagingFile.delete()
            Log.w(TAG, "Failed to extract cover '$coverPath' during EPUB parse", e)
            null
        }
    }

    private fun reserveUniqueBookUuid(
        candidateUuid: String?,
        reservedUuids: MutableSet<String>
    ): String {
        val rawUuid = candidateUuid?.ifBlank { null } ?: UUID.randomUUID().toString()
        var currentUuid = rawUuid
        while (!reservedUuids.add(currentUuid)) {
            currentUuid = "${rawUuid}_${UUID.randomUUID().toString().take(UUID_COLLISION_SUFFIX_LENGTH)}"
        }
        return currentUuid
    }

    private suspend fun resolveUniqueBookUuid(candidateUuid: String?): String {
        val rawUuid = candidateUuid?.ifBlank { null } ?: UUID.randomUUID().toString()
        var currentUuid = rawUuid
        while (bookDao.getBookByUuid(currentUuid) != null) {
            currentUuid = "${rawUuid}_${UUID.randomUUID().toString().take(UUID_COLLISION_SUFFIX_LENGTH)}"
        }
        return currentUuid
    }

    private suspend fun bindCategoriesIfPresent(
        bookId: Long,
        categoryName: String?,
        categoryIds: List<Long>?
    ) {
        if (!categoryIds.isNullOrEmpty()) {
            categoryDao.insertBookCategoryCrossRefs(categoryIds.map { BookCategoryCrossRef(bookId, it) })
        } else if (!categoryName.isNullOrBlank()) {
            val category = categoryRepository.getOrCreateCategory(categoryName)
            categoryRepository.addBookToCategory(bookId = bookId, categoryId = category.id)
        }
    }

    private suspend fun bindCategoriesForImportedBook(
        bookId: Long,
        book: Book,
        categoryName: String?,
        categoryIds: List<Long>?
    ) {
        val resolvedCategoryIds = LinkedHashSet<Long>()
        if (!categoryIds.isNullOrEmpty()) {
            resolvedCategoryIds.addAll(categoryIds)
        } else if (!categoryName.isNullOrBlank()) {
            val category = categoryRepository.getOrCreateCategory(categoryName)
            resolvedCategoryIds.add(category.id)
        }

        if (resolvedCategoryIds.isNotEmpty()) {
            categoryDao.insertBookCategoryCrossRefs(
                resolvedCategoryIds.map { BookCategoryCrossRef(bookId = bookId, categoryId = it) }
            )
        }
    }

    private suspend fun persistImportedBook(
        payload: ParsedBookPayload,
        displayName: String,
        effectiveSourceUri: String,
        sourceDisplayPath: String? = null,
        storedFileUri: String,
        fileHash: String,
        fileSize: Long,
        fileLastModified: Long,
        categoryName: String?,
        initialCategoryIds: List<Long>? = null,
        reviveTarget: BookEntity? = null
    ): Long {
        val record = db.withTransaction {
            val committed = commitBookInTransaction(
                payload = payload,
                displayName = displayName,
                effectiveSourceUri = effectiveSourceUri,
                sourceDisplayPath = sourceDisplayPath,
                storedFileUri = storedFileUri,
                fileHash = fileHash,
                fileSize = fileSize,
                fileLastModified = fileLastModified,
                reviveTarget = reviveTarget
            )
            bindCategoriesForImportedBook(
                bookId = committed.book.id,
                book = committed.book,
                categoryName = categoryName,
                categoryIds = initialCategoryIds
            )
            committed
        }

        bookRepository.cache.putBook(record.book, includesManifest = true)
        record.chapters?.let { bookRepository.cache.putChapters(record.book.id, it) }
        record.progress?.let { bookRepository.cache.putProgress(it) }

        return record.book.id
    }

    /**
     * 在当前 Room 事务内落库新导入书籍，或在命中同指纹已移出书籍时原地复活并无缝承接其历史、进度与书签。
     */
    private suspend fun commitBookInTransaction(
        payload: ParsedBookPayload,
        displayName: String,
        effectiveSourceUri: String,
        sourceDisplayPath: String?,
        storedFileUri: String,
        fileHash: String,
        fileSize: Long,
        fileLastModified: Long,
        reviveTarget: BookEntity?
    ): CommittedBookRecord {
        val parsed = payload.parsed
        val bookId: Long
        val persistedEntity: BookEntity

        if (reviveTarget != null) {
            bookId = reviveTarget.id
            persistedEntity = reviveTarget.copy(
                bookUuid = reviveTarget.bookUuid.ifBlank { payload.bookUuid },
                originalFileName = displayName,
                sourceUri = effectiveSourceUri,
                sourceDisplayPath = sourceDisplayPath ?: reviveTarget.sourceDisplayPath,
                fileHash = fileHash,
                fileUri = storedFileUri,
                fileSize = fileSize,
                format = parsed.format,
                charset = parsed.charset,
                totalChapters = parsed.chapters.size,
                coverPath = payload.coverRelativePath ?: reviveTarget.coverPath,
                coverProbeState = if (payload.coverRelativePath != null) {
                    payload.coverProbeState
                } else {
                    reviveTarget.coverProbeState
                },
                wordCount = parsed.wordCount,
                fileLastModified = fileLastModified,
                removedAt = null
            ).mergeParsedMetadata(parsed)
            bookDao.updateBook(persistedEntity)
            bookDao.deleteChaptersByBookId(bookId)
        } else {
            val newEntity = BookEntity(
                bookUuid = payload.bookUuid,
                title = parsed.title,
                originalFileName = displayName,
                sourceUri = effectiveSourceUri,
                sourceDisplayPath = sourceDisplayPath,
                fileHash = fileHash,
                fileUri = storedFileUri,
                fileSize = fileSize,
                format = parsed.format,
                charset = parsed.charset,
                totalChapters = parsed.chapters.size,
                author = parsed.author,
                description = parsed.description,
                series = parsed.series,
                seriesPosition = parsed.seriesPosition,
                coverPath = payload.coverRelativePath,
                coverProbeState = payload.coverProbeState,
                wordCount = parsed.wordCount,
                originalTitle = parsed.originalTitle,
                titleSort = parsed.titleSort,
                authorSort = parsed.authorSort,
                subtitle = parsed.subtitle,
                illustrator = parsed.illustrator,
                translator = parsed.translator,
                publisher = parsed.publisher,
                publishDate = parsed.publishDate,
                extent = parsed.extent,
                publicationType = parsed.publicationType,
                sourceUrl = parsed.sourceUrl,
                isbn = parsed.isbn,
                language = parsed.language,
                subjects = parsed.subjects,
                rights = parsed.rights,
                pageProgressionDirection = parsed.pageProgressionDirection,
                primaryWritingMode = parsed.primaryWritingMode,
                fileLastModified = fileLastModified
            )
            bookId = bookDao.insertBook(newEntity)
            persistedEntity = newEntity.copy(id = bookId)
        }

        val manifestEntity = BookManifestEntity(
            bookId = bookId,
            tocJson = if (parsed.tocTree.isNotEmpty()) Json.encodeToString(parsed.tocTree) else null,
            illustrationsJson = null
        )
        bookDao.upsertManifest(manifestEntity)

        val chaptersToInsert = parsed.toChapterEntities(bookId)
        bookDao.insertChapters(chaptersToInsert)

        val maxChapterIndex = (chaptersToInsert.size - 1).coerceAtLeast(0)
        val existingProgress = if (reviveTarget != null) bookDao.getProgress(bookId) else null
        val progressEntity = if (existingProgress != null) {
            val clamped = existingProgress.copy(
                resumeChapterIndex = existingProgress.resumeChapterIndex.coerceIn(0, maxChapterIndex),
                readChapterIndex = existingProgress.readChapterIndex.coerceIn(0, maxChapterIndex)
            )
            if (clamped != existingProgress) {
                bookDao.upsertProgress(clamped)
            }
            clamped
        } else {
            ReadingProgressEntity(
                bookId = bookId,
                resumeChapterIndex = 0,
                resumeCharOffset = 0,
                resumeProgressPercent = 0f
            ).also { bookDao.upsertProgress(it) }
        }

        return CommittedBookRecord(
            book = persistedEntity.toDomain(manifestEntity),
            chapters = chaptersToInsert.map { it.toDomain() },
            progress = progressEntity.toDomain()
        )
    }

    private fun BookEntity.mergeParsedMetadata(parsed: ParsedBook): BookEntity =
        mergeCoreMetadata(parsed).mergePublicationMetadata(parsed)

    private fun BookEntity.mergeCoreMetadata(parsed: ParsedBook): BookEntity = copy(
        author = parsed.author ?: author,
        description = parsed.description ?: description,
        series = parsed.series ?: series,
        seriesPosition = parsed.seriesPosition ?: seriesPosition,
        originalTitle = parsed.originalTitle ?: originalTitle,
        titleSort = parsed.titleSort ?: titleSort,
        authorSort = parsed.authorSort ?: authorSort,
        subtitle = parsed.subtitle ?: subtitle,
        illustrator = parsed.illustrator ?: illustrator,
        translator = parsed.translator ?: translator,
    )

    private fun BookEntity.mergePublicationMetadata(parsed: ParsedBook): BookEntity = copy(
        publisher = parsed.publisher ?: publisher,
        publishDate = parsed.publishDate ?: publishDate,
        extent = parsed.extent ?: extent,
        publicationType = parsed.publicationType ?: publicationType,
        sourceUrl = parsed.sourceUrl ?: sourceUrl,
        isbn = parsed.isbn ?: isbn,
        language = parsed.language ?: language,
        subjects = parsed.subjects ?: subjects,
        rights = parsed.rights ?: rights,
        pageProgressionDirection = parsed.pageProgressionDirection ?: pageProgressionDirection,
        primaryWritingMode = parsed.primaryWritingMode ?: primaryWritingMode,
    )

    private fun ParsedBook.toChapterEntities(bookId: Long): List<ChapterEntity> =
        chapters.mapIndexed { idx, ch ->
            ChapterEntity(
                bookId = bookId,
                index = idx,
                title = ch.title,
                startByteOffset = ch.startByteOffset,
                byteLength = ch.byteLength,
                resourcePath = ch.resourcePath,
                charCount = ch.charCount,
                anchorId = ch.anchorId
            )
        }
}

/**
 * 现有书库的多维防重特征索引集合，供扫描与导入管道进行极速去重。
 */
data class ExistingBookFingerprints(
    val sourceUris: Set<String> = emptySet(),
    val fileNamesAndSizes: Set<Pair<String, Long>> = emptySet(),
    val titlesAndSizes: Set<Pair<String, Long>> = emptySet(),
    val fileHashes: Set<String> = emptySet()
) {
    companion object {
        fun normalizeTitle(rawTitle: String): String =
            rawTitle.trim().substringBeforeLast('.').lowercase().trim()
    }

    fun matches(uriString: String?, name: String, size: Long, fileHash: String? = null): Boolean {
        if (fileHash != null && fileHash in fileHashes) return true
        if (uriString != null && uriString in sourceUris) return true
        if (name to size in fileNamesAndSizes) return true
        val trimmedName = name.trim()
        if (trimmedName != name && trimmedName to size in fileNamesAndSizes) return true
        val cleanName = normalizeTitle(trimmedName)
        return cleanName to size in titlesAndSizes
    }
}
