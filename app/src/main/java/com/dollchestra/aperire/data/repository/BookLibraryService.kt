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
import com.dollchestra.aperire.data.db.BookFingerprintEntity
import com.dollchestra.aperire.data.db.BookManifestEntity
import com.dollchestra.aperire.data.db.BookSourceEntity
import com.dollchestra.aperire.data.db.BookWithSource
import com.dollchestra.aperire.data.db.ChapterEntity
import com.dollchestra.aperire.data.db.ReadingProgressEntity
import com.dollchestra.aperire.data.parser.BookArchive
import com.dollchestra.aperire.data.parser.BookArchiveOpener
import com.dollchestra.aperire.data.parser.ParsedBook
import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.data.parser.epub.EpubChapterPipeline
import com.dollchestra.aperire.data.parser.epub.EpubParser
import com.dollchestra.aperire.data.parser.mobi.MobiArchive
import com.dollchestra.aperire.data.parser.mobi.MobiParser
import com.dollchestra.aperire.data.parser.txt.TxtParser
import com.dollchestra.aperire.data.storage.BookScanner
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.data.storage.FileProbe
import com.dollchestra.aperire.data.storage.ScannedFile
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFileNotFoundException
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookSourceOrigin
import com.dollchestra.aperire.domain.book.BookStorageException
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.CoverProbeState
import com.dollchestra.aperire.domain.book.FileDescriptorOpenFailedException
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.ShelfState
import com.dollchestra.aperire.domain.book.StoragePermissionRevokedException
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.BookshelfInspectionResult
import com.dollchestra.aperire.domain.library.CloudImportSource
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
 * 图书库入库管线、多形态阅读源挂接、指纹自动复活、目录扫描与物理文件原位自愈服务。
 *
 * 维护 [importMutex] 串行化入库与挂接临界区，并通过按 `bookId` 分片的 [bookLocks] 串行化单本图书的元数据回填与原位自愈；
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
        val coverHash: String?,
        val coverProbeState: CoverProbeState,
        val pendingCoverFile: File? = null
    )

    private sealed interface PreparedBatchItem {
        data class Existing(
            val row: BookWithSource,
            val updatedSource: BookSourceEntity? = null
        ) : PreparedBatchItem

        data class ReadyToInsert(
            val payload: ParsedBookPayload,
            val displayName: String,
            val effectiveSourceUri: String,
            val storedFileUri: String,
            val originType: BookSourceOrigin,
            val fileHash: String,
            val fileSize: Long,
            val fileLastModified: Long,
            val sandboxFile: File? = null,
            val reviveTarget: BookWithSource? = null
        ) : PreparedBatchItem
    }

    private data class CommittedBookRecord(
        val book: Book,
        val chapters: List<Chapter>? = null,
        val progress: ReadingProgress? = null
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

    /**
     * 为任意指定书目手动关联新的本地源文件（用于备份恢复补全、换版/转格式或外置 SAF 失效修复）。
     * 完整保留原书目 ID、UUID、阅读历史、双轨进度、书签、分类及已整理元数据，并将新指纹追加至 `book_fingerprints`。
     */
    suspend fun attachLocalSourceToBook(
        bookId: Long,
        uri: Uri,
        displayName: String,
        isReference: Boolean = false
    ): Book = withContext(Dispatchers.IO) {
        importMutex.withLock {
            bookLockFor(bookId).withLock {
                attachLocalSourceLocked(bookId, uri, displayName, isReference)
            }
        }
    }

    /**
     * 仅将云端书库中的书籍作为书目档案加入书架（不立即下载正文文件），后续点击阅读时按需下载。
     */
    suspend fun addCloudBookToShelf(
        source: CloudImportSource,
        fileName: String,
        fileSize: Long = 0L,
        title: String? = null,
        categoryIds: List<Long> = emptyList()
    ): Long = withContext(Dispatchers.IO) {
        importMutex.withLock {
            val canonicalUri = source.canonicalUri
            val existing = bookDao.getBookByOriginUri(canonicalUri)
            val now = System.currentTimeMillis()
            if (existing != null) {
                if (existing.book.shelfState != ShelfState.ON_SHELF) {
                    bookDao.updateShelfState(listOf(existing.book.id), ShelfState.ON_SHELF, now)
                }
                if (categoryIds.isNotEmpty()) {
                    categoryDao.insertBookCategoryCrossRefs(
                        categoryIds.map { BookCategoryCrossRef(existing.book.id, it) }
                    )
                }
                val refreshed = bookDao.getBookById(existing.book.id)?.toDomain()
                if (refreshed != null) {
                    bookRepository.cache.putBook(refreshed, includesManifest = false)
                }
                return@withLock existing.book.id
            }

            val cleanTitle = title?.trim()?.takeIf(String::isNotEmpty)
                ?: fileName.substringBeforeLast('.').ifBlank { fileName }
            val ext = fileName.substringAfterLast('.', "").lowercase().takeIf(String::isNotBlank)
            val uuid = resolveUniqueBookUuid(null)
            val originType = BookSourceOrigin.inferFromUri(canonicalUri, isSandbox = false)

            val savedBook = db.withTransaction {
                val bookEntity = BookEntity(
                    bookUuid = uuid,
                    shelfState = ShelfState.ON_SHELF,
                    shelfStateUpdatedAt = now,
                    title = cleanTitle,
                    coverProbeState = CoverProbeState.UNPROBED,
                    metadataUpdatedAt = now,
                    createdAt = now
                )
                val newId = bookDao.insertBook(bookEntity)
                val sourceEntity = BookSourceEntity(
                    bookId = newId,
                    originType = originType,
                    originUri = canonicalUri,
                    originDisplayPath = source.displayPath.takeIf(String::isNotBlank),
                    localFileUri = null,
                    originalFileName = fileName,
                    fileSize = fileSize.coerceAtLeast(0L),
                    format = ext,
                    attachedAt = now
                )
                bookDao.upsertSource(sourceEntity)
                if (categoryIds.isNotEmpty()) {
                    categoryDao.insertBookCategoryCrossRefs(
                        categoryIds.map { BookCategoryCrossRef(newId, it) }
                    )
                }
                bookEntity.copy(id = newId).toDomain(source = sourceEntity)
            }
            bookRepository.cache.putBook(savedBook, includesManifest = true)
            savedBook.id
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
        val projections = bookDao.getActiveLocalFingerprints()
        ExistingBookFingerprints(
            sourceUris = projections.mapNotNull { it.sourceUri }.toSet(),
            fileNamesAndSizes = projections.map { it.originalFileName to it.fileSize }.toSet(),
            titlesAndSizes = projections.map { ExistingBookFingerprints.normalizeTitle(it.title) to it.fileSize }.toSet(),
            fileHashes = projections.mapNotNull { it.fileHash }.toSet()
        )
    }

    suspend fun ensureBookMetadata(bookId: Long): Book? = withContext(Dispatchers.IO) {
        bookLockFor(bookId).withLock {
            ensureBookMetadataUnlocked(bookId)
        }
    }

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
                val illustrations = BookArchiveOpener.open(
                    context = context,
                    fileUri = book.fileUri,
                    format = book.format
                ).use { archive ->
                    EpubChapterPipeline().harvestBookIllustrations(
                        archive = archive,
                        bookId = bookId,
                        chapters = chapters,
                        coverPath = book.coverPath,
                        onBeforeChapter = { coroutineContext.ensureActive() }
                    )
                }

                bookRepository.saveIllustrations(bookId = bookId, illustrations = illustrations)
                bookRepository.cache.getBook(bookId) ?: book.copy(
                    illustrationsJson = Json.encodeToString(illustrations)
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
        if (illustrationsJson != null || !hasLocalSource) return false
        return BookFormat.isArchiveFormat(format)
    }

    private suspend fun ensureBookMetadataUnlocked(bookId: Long): Book? {
        currentCoroutineContext().ensureActive()
        if (bookRepository.cache.isFullyLoaded(bookId)) {
            bookRepository.cache.getBook(bookId)?.let { return it }
        }

        val row = bookDao.getBookById(bookId) ?: return null
        val manifest = bookDao.getManifest(bookId)
        val source = row.source
        val localFileUri = source?.localFileUri?.takeIf(String::isNotBlank)
        val format = source?.format.orEmpty()

        if (localFileUri == null || !BookFormat.isArchiveFormat(format) || manifest != null) {
            val domain = row.toDomain(manifest)
            bookRepository.cache.putBook(domain, includesManifest = manifest != null || localFileUri == null)
            return domain
        }

        return try {
            BookArchiveOpener.open(context, localFileUri, format).use { archive ->
                val parsedInfo = when (archive) {
                    is EpubArchive -> EpubParser.parseEpub(archive, row.book.title)
                    is MobiArchive -> MobiParser.parseMobi(archive, row.book.title, format)
                    else -> error("Unsupported archive type for metadata backfill: $format")
                }
                val updated = row.book.mergeParsedMetadataArchiveFirst(parsedInfo)
                val updatedManifest = BookManifestEntity(
                    bookId = bookId,
                    tocJson = if (parsedInfo.tocTree.isNotEmpty()) Json.encodeToString(parsedInfo.tocTree) else null,
                    illustrationsJson = null
                )

                db.withTransaction {
                    bookDao.updateBook(updated)
                    bookDao.upsertManifest(updatedManifest)
                }

                val domain = updated.toDomain(source = source, manifest = updatedManifest)
                bookRepository.cache.putBook(domain, includesManifest = true)
                domain
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "EPUB metadata backfill failed for book $bookId ($localFileUri); will retry on next open", e)
            val domain = row.toDomain(manifest)
            bookRepository.cache.putBook(domain, includesManifest = false)
            domain
        }
    }

    suspend fun ensureFreshBook(
        bookId: Long,
        knownProbe: FileProbe? = null
    ): Book? = withContext(Dispatchers.IO) {
        bookLockFor(bookId).withLock {
            ensureFreshBookUnlocked(bookId, knownProbe, forceReparse = false)
        }
    }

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
        val row = bookDao.getBookById(bookId) ?: return null
        val source = row.source
        val localFileUri = source?.localFileUri?.takeIf(String::isNotBlank)
        if (localFileUri == null) {
            return if (forceReparse) throw BookFileNotFoundException("book:$bookId") else ensureBookMetadataUnlocked(bookId)
        }

        val probe = knownProbe ?: BookStorageHelper.probeFile(context, localFileUri)
        if (probe == null) {
            if (forceReparse) {
                throw BookFileNotFoundException(localFileUri)
            }
            return ensureBookMetadataUnlocked(bookId)
        }

        val isSizeChanged = probe.size != source.fileSize
        val isMtimeChanged = probe.lastModified > 0L &&
            source.fileLastModified > 0L &&
            probe.lastModified != source.fileLastModified

        if (!forceReparse && !isSizeChanged && !isMtimeChanged) {
            return ensureBookMetadataUnlocked(bookId)
        }

        val probeSignature = probe.size to probe.lastModified
        if (forceReparse) {
            failedProbeSignatures.remove(bookId)
        } else if (failedProbeSignatures[bookId] == probeSignature) {
            throw IllegalStateException(
                "Content re-parse previously failed for changed book $bookId ($localFileUri) " +
                    "with probe signature $probeSignature"
            )
        }

        val extension = source.format.orEmpty().lowercase()
        val cleanTitle = source.originalFileName.substringBeforeLast('.', row.book.title)

        val newHash = try {
            BookStorageHelper.calculateFastFingerprint(context, localFileUri)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Fingerprint recompute failed for book $bookId ($localFileUri)", e)
            source.fileHash
        }

        val verifiedFallbackCover = row.book.coverPath?.takeIf { path ->
            val file = File(context.filesDir, path)
            file.isFile && file.length() > 0L
        }
        val preserveExistingCover = verifiedFallbackCover != null
        val fallbackCoverProbeState = when {
            preserveExistingCover -> CoverProbeState.READY
            row.book.coverProbeState == CoverProbeState.MISSING -> CoverProbeState.MISSING
            else -> CoverProbeState.UNPROBED
        }

        var payload: ParsedBookPayload? = null
        try {
            payload = parseUriContent(
                fileUri = localFileUri,
                extension = extension,
                cleanTitle = cleanTitle,
                fileSize = probe.size,
                fixedBookUuid = row.book.bookUuid.ifBlank { null },
                fallbackCoverPath = verifiedFallbackCover,
                fallbackCoverHash = row.book.coverHash,
                fallbackCoverProbeState = fallbackCoverProbeState,
                skipCoverExtraction = preserveExistingCover
            )
        } catch (ce: CancellationException) {
            cleanupPendingCover(payload)
            throw ce
        } catch (t: Throwable) {
            cleanupPendingCover(payload)
            if (shouldBlacklistProbeFailure(t)) {
                failedProbeSignatures[bookId] = probeSignature
                Log.e(TAG, "Content re-parse failed for changed book $bookId ($localFileUri)", t)
            } else {
                Log.w(TAG, "Transient failure re-parsing changed book $bookId ($localFileUri); probe not blacklisted", t)
            }
            throw t
        }

        val committedPayload = if (preserveExistingCover) {
            cleanupPendingCover(payload)
            payload.copy(
                coverRelativePath = verifiedFallbackCover,
                coverHash = row.book.coverHash,
                coverProbeState = CoverProbeState.READY,
                pendingCoverFile = null
            )
        } else {
            commitPendingCover(payload)
        }

        val parsed = committedPayload.parsed
        val now = System.currentTimeMillis()
        val (finalBook, finalSource, finalManifest) = try {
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

                val mergedBook = if (forceReparse) {
                    row.book.mergeParsedMetadataArchiveFirst(parsed)
                } else {
                    row.book.mergeParsedMetadataArchiveFirst(parsed)
                }.copy(
                    bookUuid = row.book.bookUuid.ifBlank { committedPayload.bookUuid },
                    totalChapters = parsed.chapters.size,
                    wordCount = parsed.wordCount,
                    coverPath = committedPayload.coverRelativePath,
                    coverHash = committedPayload.coverHash,
                    coverUpdatedAt = if (committedPayload.coverHash != row.book.coverHash) now else row.book.coverUpdatedAt,
                    coverProbeState = committedPayload.coverProbeState
                )
                bookDao.updateBook(mergedBook)

                val updatedSource = source.copy(
                    fileHash = newHash,
                    fileSize = probe.size,
                    fileLastModified = probe.lastModified,
                    charset = parsed.charset.ifBlank { source.charset }
                )
                bookDao.upsertSource(updatedSource)
                if (!newHash.isNullOrBlank()) {
                    bookDao.upsertFingerprint(
                        BookFingerprintEntity(
                            bookId = bookId,
                            fileHash = newHash,
                            fileSize = probe.size,
                            format = updatedSource.format,
                            recordedAt = now
                        )
                    )
                }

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
                Triple(mergedBook, updatedSource, updatedManifest)
            }
        } catch (t: Throwable) {
            cleanupPendingCover(payload)
            throw t
        }

        failedProbeSignatures.remove(bookId)

        bookRepository.cache.evictChaptersAndProgress(bookId)
        if (!preserveExistingCover) {
            bookRepository.evictCoverBitmap(bookId)
        }
        BookSessionPool.evict(bookId)
        val domain = finalBook.toDomain(source = finalSource, manifest = finalManifest)
        bookRepository.cache.putBook(domain, includesManifest = true)
        return domain
    }

    /**
     * 存量图书批量物理探针巡检与原位自愈 (T1 刷新管线)。
     * 仅巡检持有本地文件的书籍；远端未下载或纯档案书目不误报缺失。
     */
    suspend fun inspectAndHealAllBooks(): BookshelfInspectionResult = withContext(Dispatchers.IO) {
        val books = bookRepository.getAllBooks().first().filter { it.hasLocalSource }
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

    private data class StagedAttachFile(
        val storedFileUri: String,
        val fileSize: Long,
        val fileHash: String,
        val fileLastModified: Long,
        val originType: BookSourceOrigin,
        val copiedSandboxFile: File? = null
    )

    private fun stageLocalFileForAttach(
        uri: Uri,
        extension: String,
        effectiveOriginUri: String,
        isReference: Boolean
    ): StagedAttachFile = if (isReference) {
        stageReferenceFileForAttach(uri, effectiveOriginUri)
    } else {
        stageSandboxFileForAttach(uri, extension, effectiveOriginUri)
    }

    private fun stageReferenceFileForAttach(
        uri: Uri,
        effectiveOriginUri: String
    ): StagedAttachFile {
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
        val (size, fp) = (
            context.contentResolver.openFileDescriptor(uri, "r")
                ?: throw FileDescriptorOpenFailedException(effectiveOriginUri)
        ).use { pfd ->
            val s = pfd.statSize
            require(s > 0) { "Imported file is empty" }
            s to BookStorageHelper.calculateFastFingerprint(pfd)
        }
        return StagedAttachFile(
            storedFileUri = effectiveOriginUri,
            fileSize = size,
            fileHash = fp,
            fileLastModified = BookStorageHelper.probeFile(context, effectiveOriginUri)?.lastModified ?: 0L,
            originType = BookSourceOrigin.LOCAL_SAF
        )
    }

    private fun stageSandboxFileForAttach(
        uri: Uri,
        extension: String,
        effectiveOriginUri: String
    ): StagedAttachFile {
        val booksDir = File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).apply { if (!exists()) mkdirs() }
        val targetFile = File(booksDir, "${UUID.randomUUID()}.$extension")
        return try {
            val rawInput = if (uri.scheme == "file") {
                FileInputStream(File(requireNotNull(uri.path)))
            } else {
                context.contentResolver.openInputStream(uri)
                    ?: throw StoragePermissionRevokedException(effectiveOriginUri)
            }
            rawInput.use { input ->
                FileOutputStream(targetFile).use { output -> input.copyTo(output) }
            }
            val size = targetFile.length()
            require(size > 0) { "Imported file is empty" }
            StagedAttachFile(
                storedFileUri = targetFile.absolutePath,
                fileSize = size,
                fileHash = BookStorageHelper.calculateFastFingerprint(targetFile),
                fileLastModified = targetFile.lastModified(),
                originType = BookSourceOrigin.LOCAL_SANDBOX,
                copiedSandboxFile = targetFile
            )
        } catch (t: Throwable) {
            if (targetFile.exists()) targetFile.delete()
            throw t
        }
    }

    private suspend fun attachLocalSourceLocked(
        bookId: Long,
        uri: Uri,
        displayName: String,
        isReference: Boolean
    ): Book {
        val targetRow = bookDao.getBookById(bookId)
            ?: error("Book $bookId not found")
        val extension = displayName.substringAfterLast('.', "").lowercase()
        val cleanTitle = displayName.substringBeforeLast('.')
        val effectiveOriginUri = uri.toString()

        val previousSandboxFile = targetRow.source?.localFileUri
            ?.takeIf(String::isNotBlank)
            ?.let { BookStorageHelper.getSandboxFileOrNull(context, it) }

        val staged = stageLocalFileForAttach(uri, extension, effectiveOriginUri, isReference)
        var payload: ParsedBookPayload? = null
        var createdCoverFile: File? = null

        try {
            val existingValidCover = targetRow.book.coverPath?.takeIf { File(context.filesDir, it).isFile }
            val fallbackProbe = if (existingValidCover != null) {
                CoverProbeState.READY
            } else {
                targetRow.book.coverProbeState
            }
            payload = parseUriContent(
                fileUri = staged.storedFileUri,
                extension = extension,
                cleanTitle = cleanTitle,
                fileSize = staged.fileSize,
                fixedBookUuid = targetRow.book.bookUuid.ifBlank { null },
                fallbackCoverPath = existingValidCover,
                fallbackCoverHash = targetRow.book.coverHash,
                fallbackCoverProbeState = fallbackProbe,
                skipCoverExtraction = existingValidCover != null
            )
            val committedPayload = if (existingValidCover != null) {
                cleanupPendingCover(payload)
                payload.copy(
                    coverRelativePath = existingValidCover,
                    coverHash = targetRow.book.coverHash,
                    coverProbeState = CoverProbeState.READY,
                    pendingCoverFile = null
                )
            } else {
                val tracked = commitPendingCoverWithTracking(payload)
                createdCoverFile = tracked.newlyCreatedCoverFile
                tracked.payload
            }

            val remoteSource = targetRow.source?.takeIf { it.originType.isRemote }
            val record = db.withTransaction {
                commitBookInTransaction(
                    payload = committedPayload,
                    displayName = displayName,
                    effectiveSourceUri = remoteSource?.originUri ?: effectiveOriginUri,
                    sourceDisplayPath = remoteSource?.originDisplayPath,
                    storedFileUri = staged.storedFileUri,
                    originType = remoteSource?.originType ?: staged.originType,
                    fileHash = staged.fileHash,
                    fileSize = staged.fileSize,
                    fileLastModified = staged.fileLastModified,
                    reviveTarget = targetRow
                )
            }

            if (previousSandboxFile != null &&
                previousSandboxFile.absolutePath != staged.storedFileUri &&
                previousSandboxFile.exists()
            ) {
                runCatching { previousSandboxFile.delete() }
            }
            BookSessionPool.evict(bookId)
            bookRepository.cache.putBook(record.book, includesManifest = true)
            record.chapters?.let { bookRepository.cache.putChapters(bookId, it) }
            record.progress?.let { bookRepository.cache.putProgress(it) }
            return record.book
        } catch (t: Throwable) {
            cleanupPendingCover(payload)
            createdCoverFile?.let { if (it.exists()) it.delete() }
            staged.copiedSandboxFile?.let { if (it.exists()) it.delete() }
            throw t
        }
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

    private data class CommittedCoverPayload(
        val payload: ParsedBookPayload,
        val newlyCreatedCoverFile: File? = null
    )

    private fun commitPendingCoverWithTracking(payload: ParsedBookPayload): CommittedCoverPayload {
        val tempFile = payload.pendingCoverFile ?: return CommittedCoverPayload(payload)
        val targetHash = runCatching { BookStorageHelper.computeCoverHash(tempFile) }.getOrNull()
        val existedBefore = targetHash != null &&
            BookStorageHelper.resolveCoverFileByHash(context, targetHash).let { it.isFile && it.length() > 0L }
        val committed = try {
            BookStorageHelper.commitContentAddressedCover(context, tempFile)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to commit pending cover for book ${payload.bookUuid}", e)
            if (tempFile.exists()) tempFile.delete()
            null
        }
        return if (committed != null) {
            val (coverHash, relativePath) = committed
            val createdFile = if (!existedBefore) File(context.filesDir, relativePath) else null
            CommittedCoverPayload(
                payload = payload.copy(
                    coverRelativePath = relativePath,
                    coverHash = coverHash,
                    coverProbeState = CoverProbeState.READY,
                    pendingCoverFile = null
                ),
                newlyCreatedCoverFile = createdFile
            )
        } else {
            CommittedCoverPayload(
                payload = payload.copy(
                    coverRelativePath = null,
                    coverHash = null,
                    coverProbeState = CoverProbeState.UNPROBED,
                    pendingCoverFile = null
                )
            )
        }
    }

    private fun commitPendingCover(payload: ParsedBookPayload): ParsedBookPayload =
        commitPendingCoverWithTracking(payload).payload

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

        val existingBySource = bookDao.getBookByOriginUri(effectiveSourceUri)
        if (existingBySource != null && existingBySource.toDomain().hasLocalSource && existingBySource.book.shelfState == ShelfState.ON_SHELF) {
            val currentSource = existingBySource.source
            if (normalizedDisplayPath != null && currentSource != null && currentSource.originDisplayPath != normalizedDisplayPath) {
                val updatedSource = currentSource.copy(originDisplayPath = normalizedDisplayPath)
                bookDao.upsertSource(updatedSource)
                val manifest = bookDao.getManifest(existingBySource.book.id)
                bookRepository.cache.putBook(existingBySource.book.toDomain(updatedSource, manifest), includesManifest = true)
            }
            bindCategoriesIfPresent(existingBySource.book.id, categoryName, initialCategoryIds)
            return existingBySource.book.id
        }

        val extension = displayName.substringAfterLast('.', "").lowercase()
        val cleanTitle = displayName.substringBeforeLast('.')

        return if (isReference) {
            importReferenceBook(
                uri = uri,
                displayName = displayName,
                cleanTitle = cleanTitle,
                extension = extension,
                effectiveSourceUri = effectiveSourceUri,
                sourceDisplayPath = normalizedDisplayPath,
                categoryName = categoryName,
                initialCategoryIds = initialCategoryIds,
                preMatchedOriginTarget = existingBySource
            )
        } else {
            importSandboxCopyBook(
                uri = uri,
                displayName = displayName,
                cleanTitle = cleanTitle,
                extension = extension,
                effectiveSourceUri = effectiveSourceUri,
                sourceDisplayPath = normalizedDisplayPath,
                categoryName = categoryName,
                initialCategoryIds = initialCategoryIds,
                preMatchedOriginTarget = existingBySource
            )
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
        initialCategoryIds: List<Long>? = null,
        preMatchedOriginTarget: BookWithSource? = null
    ): Long {
        val (fileSize, hash) = (
            context.contentResolver.openFileDescriptor(uri, "r")
                ?: throw FileDescriptorOpenFailedException(uri.toString())
        ).use { pfd ->
            val size = pfd.statSize
            require(size > 0) { "Imported file is empty" }
            size to BookStorageHelper.calculateFastFingerprint(pfd)
        }

        val existingByFile = preMatchedOriginTarget
            ?: bookDao.getBookByHash(hash)
            ?: bookDao.getBookByOriginalFile(displayName, fileSize)
        if (existingByFile != null && existingByFile.toDomain().hasLocalSource && existingByFile.book.shelfState == ShelfState.ON_SHELF) {
            val currentSource = existingByFile.source!!
            val resolvedDisplayPath = sourceDisplayPath ?: currentSource.originDisplayPath
            if (currentSource.originUri != effectiveSourceUri ||
                currentSource.localFileUri != uri.toString() ||
                currentSource.originDisplayPath != resolvedDisplayPath
            ) {
                val probe = BookStorageHelper.probeFile(context, uri.toString())
                val updatedSource = currentSource.copy(
                    originType = BookSourceOrigin.inferFromUri(effectiveSourceUri, isSandbox = false),
                    originUri = effectiveSourceUri,
                    originDisplayPath = resolvedDisplayPath,
                    localFileUri = uri.toString(),
                    originalFileName = displayName,
                    fileSize = fileSize,
                    fileLastModified = probe?.lastModified ?: currentSource.fileLastModified
                )
                bookDao.upsertSource(updatedSource)
                val manifest = bookDao.getManifest(existingByFile.book.id)
                bookRepository.cache.putBook(existingByFile.book.toDomain(updatedSource, manifest), includesManifest = true)
            }
            bindCategoriesIfPresent(existingByFile.book.id, categoryName, initialCategoryIds)
            return existingByFile.book.id
        }

        val reviveTarget = existingByFile
        val existingValidCoverPath = reviveTarget?.book?.coverPath?.takeIf { File(context.filesDir, it).isFile }
        var payload: ParsedBookPayload? = null
        try {
            payload = parseUriContent(
                fileUri = uri.toString(),
                extension = extension,
                cleanTitle = cleanTitle,
                fileSize = fileSize,
                fixedBookUuid = reviveTarget?.book?.bookUuid?.takeIf { it.isNotBlank() },
                fallbackCoverPath = existingValidCoverPath,
                fallbackCoverHash = reviveTarget?.book?.coverHash,
                fallbackCoverProbeState = resolveFallbackCoverProbeState(existingValidCoverPath, reviveTarget),
                skipCoverExtraction = existingValidCoverPath != null
            )
            val lastModified = BookStorageHelper.probeFile(context, effectiveSourceUri)?.lastModified ?: 0L
            val committedPayload = if (existingValidCoverPath != null) {
                cleanupPendingCover(payload)
                payload.copy(
                    coverRelativePath = existingValidCoverPath,
                    coverHash = reviveTarget.book.coverHash,
                    coverProbeState = CoverProbeState.READY,
                    pendingCoverFile = null
                )
            } else {
                commitPendingCover(payload)
            }
            return persistImportedBook(
                payload = committedPayload,
                displayName = displayName,
                effectiveSourceUri = effectiveSourceUri,
                sourceDisplayPath = sourceDisplayPath,
                storedFileUri = effectiveSourceUri,
                originType = BookSourceOrigin.inferFromUri(effectiveSourceUri, isSandbox = false),
                fileHash = hash,
                fileSize = fileSize,
                fileLastModified = lastModified,
                categoryName = categoryName,
                initialCategoryIds = initialCategoryIds,
                reviveTarget = reviveTarget
            )
        } catch (t: Throwable) {
            cleanupPendingCover(payload)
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
        initialCategoryIds: List<Long>? = null,
        preMatchedOriginTarget: BookWithSource? = null
    ): Long {
        val booksDir = File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).apply { if (!exists()) mkdirs() }
        val targetFile = File(booksDir, "${UUID.randomUUID()}.$extension")
        var payload: ParsedBookPayload? = null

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

            val existingByFile = preMatchedOriginTarget
                ?: bookDao.getBookByHash(hash)
                ?: bookDao.getBookByOriginalFile(displayName, fileSize)
            if (existingByFile != null && existingByFile.toDomain().hasLocalSource && existingByFile.book.shelfState == ShelfState.ON_SHELF) {
                targetFile.delete()
                val currentSource = existingByFile.source
                val needsDisplayPathUpdate = currentSource != null &&
                    sourceDisplayPath != null &&
                    currentSource.originDisplayPath != sourceDisplayPath
                val matchesOrigin = currentSource?.originUri == effectiveSourceUri ||
                    currentSource?.originDisplayPath.isNullOrBlank()
                if (needsDisplayPathUpdate && matchesOrigin) {
                    val updatedSource = currentSource.copy(originDisplayPath = sourceDisplayPath)
                    bookDao.upsertSource(updatedSource)
                    val manifest = bookDao.getManifest(existingByFile.book.id)
                    bookRepository.cache.putBook(existingByFile.book.toDomain(updatedSource, manifest), includesManifest = true)
                }
                bindCategoriesIfPresent(existingByFile.book.id, categoryName, initialCategoryIds)
                return existingByFile.book.id
            }

            val reviveTarget = existingByFile
            val existingValidCoverPath = reviveTarget?.book?.coverPath?.takeIf { File(context.filesDir, it).isFile }
            val fixedUuid = reviveTarget?.book?.bookUuid?.takeIf { it.isNotBlank() }

            payload = when {
                BookFormat.isArchiveFormat(extension) -> {
                    BookArchiveOpener.open(targetFile, extension).use { archive ->
                        parseArchivePayload(
                            archive = archive,
                            extension = extension,
                            cleanTitle = cleanTitle,
                            fixedBookUuid = fixedUuid,
                            fallbackCoverPath = existingValidCoverPath,
                            fallbackCoverHash = reviveTarget?.book?.coverHash,
                            fallbackCoverProbeState = resolveFallbackCoverProbeState(existingValidCoverPath, reviveTarget),
                            skipCoverExtraction = existingValidCoverPath != null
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
                        coverHash = reviveTarget?.book?.coverHash,
                        coverProbeState = if (existingValidCoverPath != null) CoverProbeState.READY else CoverProbeState.MISSING
                    )
                }
                else -> error("Unsupported file format: .$extension")
            }

            val committedPayload = if (existingValidCoverPath != null) {
                cleanupPendingCover(payload)
                payload.copy(
                    coverRelativePath = existingValidCoverPath,
                    coverHash = reviveTarget.book.coverHash,
                    coverProbeState = CoverProbeState.READY,
                    pendingCoverFile = null
                )
            } else {
                commitPendingCover(payload)
            }

            return persistImportedBook(
                payload = committedPayload,
                displayName = displayName,
                effectiveSourceUri = effectiveSourceUri,
                sourceDisplayPath = sourceDisplayPath,
                storedFileUri = targetFile.absolutePath,
                originType = BookSourceOrigin.inferFromUri(effectiveSourceUri, isSandbox = true),
                fileHash = hash,
                fileSize = fileSize,
                fileLastModified = targetFile.lastModified(),
                categoryName = categoryName,
                initialCategoryIds = initialCategoryIds,
                reviveTarget = reviveTarget
            )
        } catch (e: Throwable) {
            cleanupPendingCover(payload)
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
        val existingBooks = bookDao.getAllBooksIncludingArchivedSnapshot()
        val existingFingerprints = bookDao.getAllFingerprints()
        val existingById = existingBooks.associateBy { it.book.id }
        val existingBySource = HashMap<String, BookWithSource>(existingBooks.size)
        val existingByFile = HashMap<Pair<String, Long>, BookWithSource>(existingBooks.size)
        val existingByHash = HashMap<String, BookWithSource>(existingBooks.size + existingFingerprints.size)
        val reservedUuids = ConcurrentHashMap.newKeySet<String>(existingBooks.size + total)

        fun isBetterCandidate(candidate: BookWithSource, current: BookWithSource?): Boolean {
            if (current == null) return true
            val candidateActive = candidate.book.shelfState == ShelfState.ON_SHELF && candidate.toDomain().hasLocalSource
            val currentActive = current.book.shelfState == ShelfState.ON_SHELF && current.toDomain().hasLocalSource
            return candidateActive && !currentActive
        }

        for (row in existingBooks) {
            val source = row.source
            if (source?.originUri != null && isBetterCandidate(row, existingBySource[source.originUri])) {
                existingBySource[source.originUri] = row
            }
            if (source != null && source.originalFileName.isNotBlank() && source.fileSize > 0L) {
                val fileKey = source.originalFileName to source.fileSize
                if (isBetterCandidate(row, existingByFile[fileKey])) {
                    existingByFile[fileKey] = row
                }
            }
            source?.fileHash?.takeIf(String::isNotBlank)?.let { hash ->
                if (isBetterCandidate(row, existingByHash[hash])) {
                    existingByHash[hash] = row
                }
            }
            if (row.book.bookUuid.isNotBlank()) {
                reservedUuids.add(row.book.bookUuid)
            }
        }
        for (fp in existingFingerprints) {
            val owner = existingById[fp.bookId] ?: continue
            if (isBetterCandidate(owner, existingByHash[fp.fileHash])) {
                existingByHash[fp.fileHash] = owner
            }
        }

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
                val previousCoverPath = item.reviveTarget?.book?.coverPath?.takeIf { File(context.filesDir, it).isFile }
                val committedPayload = if (previousCoverPath != null) {
                    cleanupPendingCover(item.payload)
                    item.payload.copy(
                        coverRelativePath = previousCoverPath,
                        coverHash = item.reviveTarget.book.coverHash,
                        coverProbeState = CoverProbeState.READY,
                        pendingCoverFile = null
                    )
                } else {
                    val tracked = commitPendingCoverWithTracking(item.payload)
                    tracked.newlyCreatedCoverFile?.let { committedCoverFiles.add(it) }
                    tracked.payload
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
                            val bookId = item.row.book.id
                            item.updatedSource?.let { updatedSource ->
                                bookDao.upsertSource(updatedSource)
                                val manifest = bookDao.getManifest(bookId)
                                committedRecords.add(CommittedBookRecord(item.row.book.toDomain(updatedSource, manifest)))
                            }
                            if (effectiveCategoryIds.isNotEmpty()) {
                                categoryDao.insertBookCategoryCrossRefs(
                                    effectiveCategoryIds.map { BookCategoryCrossRef(bookId = bookId, categoryId = it) }
                                )
                            }
                            resultIds[index] = bookId
                        }
                        is PreparedBatchItem.ReadyToInsert -> {
                            val dupOwner = duplicateOfIndex[index]
                            if (dupOwner >= 0) {
                                resultIds[index] = resultIds[dupOwner]
                            } else {
                                val ready = committedInserts.getValue(index)
                                val record = insertPreparedBookInTransaction(
                                    item = ready,
                                    explicitCategoryIds = effectiveCategoryIds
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
        existingBySource: Map<String, BookWithSource>,
        existingByFile: Map<Pair<String, Long>, BookWithSource>,
        existingByHash: Map<String, BookWithSource>,
        reservedUuids: MutableSet<String>
    ): PreparedBatchItem {
        val uri = request.uri
        val displayName = request.displayName
        val effectiveSourceUri = uri.toString()

        existingBySource[effectiveSourceUri]?.let { existing ->
            if (existing.book.shelfState == ShelfState.ON_SHELF && existing.toDomain().hasLocalSource) {
                return PreparedBatchItem.Existing(row = existing)
            }
        }

        val extension = displayName.substringAfterLast('.', "").lowercase()
        val cleanTitle = displayName.substringBeforeLast('.')

        if (isReference) {
            if (uri.scheme == "content") {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }

            val (fileSize, hash) = (
                context.contentResolver.openFileDescriptor(uri, "r")
                    ?: throw FileDescriptorOpenFailedException(effectiveSourceUri)
            ).use { pfd ->
                val size = pfd.statSize
                require(size > 0) { "Imported file is empty" }
                size to BookStorageHelper.calculateFastFingerprint(pfd)
            }

            val existing = existingBySource[effectiveSourceUri]
                ?: existingByHash[hash]
                ?: existingByFile[displayName to fileSize]
            if (existing != null && existing.book.shelfState == ShelfState.ON_SHELF && existing.toDomain().hasLocalSource) {
                val currentSource = existing.source!!
                val updatedSource = if (currentSource.originUri != effectiveSourceUri || currentSource.localFileUri != effectiveSourceUri) {
                    val lastModified = request.knownLastModified.takeIf { it > 0L }
                        ?: BookStorageHelper.probeFile(context, effectiveSourceUri)?.lastModified
                        ?: currentSource.fileLastModified
                    currentSource.copy(
                        originType = BookSourceOrigin.inferFromUri(effectiveSourceUri, isSandbox = false),
                        originUri = effectiveSourceUri,
                        localFileUri = effectiveSourceUri,
                        originalFileName = displayName,
                        fileSize = fileSize,
                        fileLastModified = lastModified
                    )
                } else {
                    null
                }
                return PreparedBatchItem.Existing(row = existing, updatedSource = updatedSource)
            }

            val reviveTarget = existing
            val existingValidCoverPath = reviveTarget?.book?.coverPath?.takeIf { File(context.filesDir, it).isFile }
            var payload: ParsedBookPayload? = null
            try {
                payload = parseUriContent(
                    fileUri = effectiveSourceUri,
                    extension = extension,
                    cleanTitle = cleanTitle,
                    fileSize = fileSize,
                    fixedBookUuid = reviveTarget?.book?.bookUuid?.takeIf { it.isNotBlank() },
                    fallbackCoverPath = existingValidCoverPath,
                    fallbackCoverHash = reviveTarget?.book?.coverHash,
                    fallbackCoverProbeState = resolveFallbackCoverProbeState(existingValidCoverPath, reviveTarget),
                    reservedUuids = reservedUuids,
                    skipCoverExtraction = existingValidCoverPath != null
                )
                val lastModified = request.knownLastModified.takeIf { it > 0L }
                    ?: BookStorageHelper.probeFile(context, effectiveSourceUri)?.lastModified
                    ?: 0L
                return PreparedBatchItem.ReadyToInsert(
                    payload = payload,
                    displayName = displayName,
                    effectiveSourceUri = effectiveSourceUri,
                    storedFileUri = effectiveSourceUri,
                    originType = BookSourceOrigin.inferFromUri(effectiveSourceUri, isSandbox = false),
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

                val existing = existingBySource[effectiveSourceUri]
                    ?: existingByHash[hash]
                    ?: existingByFile[displayName to fileSize]
                if (existing != null && existing.book.shelfState == ShelfState.ON_SHELF && existing.toDomain().hasLocalSource) {
                    targetFile.delete()
                    return PreparedBatchItem.Existing(row = existing)
                }

                val reviveTarget = existing
                val existingValidCoverPath = reviveTarget?.book?.coverPath?.takeIf { File(context.filesDir, it).isFile }
                val fixedUuid = reviveTarget?.book?.bookUuid?.takeIf { it.isNotBlank() }

                payload = when {
                    BookFormat.isArchiveFormat(extension) -> {
                        BookArchiveOpener.open(targetFile, extension).use { archive ->
                            parseArchivePayload(
                                archive = archive,
                                extension = extension,
                                cleanTitle = cleanTitle,
                                fixedBookUuid = fixedUuid,
                                fallbackCoverPath = existingValidCoverPath,
                                fallbackCoverHash = reviveTarget?.book?.coverHash,
                                fallbackCoverProbeState = resolveFallbackCoverProbeState(existingValidCoverPath, reviveTarget),
                                reservedUuids = reservedUuids,
                                skipCoverExtraction = existingValidCoverPath != null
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
                            coverHash = reviveTarget?.book?.coverHash,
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
                    originType = BookSourceOrigin.inferFromUri(effectiveSourceUri, isSandbox = true),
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
        explicitCategoryIds: List<Long>
    ): CommittedBookRecord {
        val record = commitBookInTransaction(
            payload = item.payload,
            displayName = item.displayName,
            effectiveSourceUri = item.effectiveSourceUri,
            sourceDisplayPath = null,
            storedFileUri = item.storedFileUri,
            originType = item.originType,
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
        fallbackCoverHash: String? = null,
        fallbackCoverProbeState: CoverProbeState = CoverProbeState.UNPROBED,
        reservedUuids: MutableSet<String>? = null,
        skipCoverExtraction: Boolean = false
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
                        fallbackCoverHash = fallbackCoverHash,
                        fallbackCoverProbeState = fallbackCoverProbeState,
                        reservedUuids = reservedUuids,
                        skipCoverExtraction = skipCoverExtraction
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
                        fallbackCoverHash = fallbackCoverHash,
                        fallbackCoverProbeState = fallbackCoverProbeState,
                        reservedUuids = reservedUuids,
                        skipCoverExtraction = skipCoverExtraction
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
                coverHash = fallbackCoverHash,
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
        fallbackCoverHash: String?,
        fallbackCoverProbeState: CoverProbeState = CoverProbeState.UNPROBED,
        reservedUuids: MutableSet<String>? = null,
        skipCoverExtraction: Boolean = false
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
        var coverHash = fallbackCoverHash
        var coverProbeState = if (fallbackCoverPath != null) CoverProbeState.READY else fallbackCoverProbeState
        var pendingCoverFile: File? = null

        if (!skipCoverExtraction && info.coverPath != null) {
            pendingCoverFile = extractNormalizedStagingCover(archive, info.coverPath)
            if (pendingCoverFile != null) {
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
            coverHash = coverHash,
            coverProbeState = coverProbeState,
            pendingCoverFile = pendingCoverFile
        )
    }

    private fun extractNormalizedStagingCover(
        archive: BookArchive,
        coverPath: String
    ): File? {
        val coversDir = File(context.filesDir, BookStorageHelper.COVERS_DIR).apply { mkdirs() }
        val stagingFile = File(
            coversDir,
            "parse_${UUID.randomUUID()}${BookStorageHelper.TEMP_FILE_SUFFIX}"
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
            Log.w(TAG, "Failed to extract cover '$coverPath' during archive parse", e)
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

    private suspend fun persistImportedBook(
        payload: ParsedBookPayload,
        displayName: String,
        effectiveSourceUri: String,
        sourceDisplayPath: String? = null,
        storedFileUri: String,
        originType: BookSourceOrigin,
        fileHash: String,
        fileSize: Long,
        fileLastModified: Long,
        categoryName: String?,
        initialCategoryIds: List<Long>? = null,
        reviveTarget: BookWithSource? = null
    ): Long {
        val record = db.withTransaction {
            val committed = commitBookInTransaction(
                payload = payload,
                displayName = displayName,
                effectiveSourceUri = effectiveSourceUri,
                sourceDisplayPath = sourceDisplayPath,
                storedFileUri = storedFileUri,
                originType = originType,
                fileHash = fileHash,
                fileSize = fileSize,
                fileLastModified = fileLastModified,
                reviveTarget = reviveTarget
            )
            bindCategoriesIfPresent(
                bookId = committed.book.id,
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
     * 在 Room 事务内落库新导入书目，或原地复活/挂接已有书目档案（档案元数据与封面优先，仅回填缺失项）。
     */
    private suspend fun commitBookInTransaction(
        payload: ParsedBookPayload,
        displayName: String,
        effectiveSourceUri: String,
        sourceDisplayPath: String?,
        storedFileUri: String,
        originType: BookSourceOrigin,
        fileHash: String,
        fileSize: Long,
        fileLastModified: Long,
        reviveTarget: BookWithSource?
    ): CommittedBookRecord {
        val parsed = payload.parsed
        val now = System.currentTimeMillis()
        val bookId: Long
        val persistedBook: BookEntity

        if (reviveTarget != null) {
            val existingBook = reviveTarget.book
            bookId = existingBook.id
            val resolvedUuid = existingBook.bookUuid.ifBlank { payload.bookUuid }
            val nextCoverPath = existingBook.coverPath?.takeIf { File(context.filesDir, it).isFile }
                ?: payload.coverRelativePath
            val nextCoverHash = if (nextCoverPath == existingBook.coverPath) {
                existingBook.coverHash
            } else {
                payload.coverHash
            }
            val nextCoverState = if (nextCoverPath != null) {
                CoverProbeState.READY
            } else {
                payload.coverProbeState
            }
            persistedBook = existingBook.mergeParsedMetadataArchiveFirst(parsed).copy(
                bookUuid = resolvedUuid,
                shelfState = ShelfState.ON_SHELF,
                shelfStateUpdatedAt = if (existingBook.shelfState != ShelfState.ON_SHELF) now else existingBook.shelfStateUpdatedAt,
                totalChapters = parsed.chapters.size,
                wordCount = parsed.wordCount,
                coverPath = nextCoverPath,
                coverHash = nextCoverHash,
                coverUpdatedAt = if (nextCoverHash != existingBook.coverHash) now else existingBook.coverUpdatedAt,
                coverProbeState = nextCoverState
            )
            bookDao.updateBook(persistedBook)
            bookDao.deleteTombstones(listOf(resolvedUuid))
            bookDao.deleteChaptersByBookId(bookId)
        } else {
            val newEntity = BookEntity(
                bookUuid = payload.bookUuid,
                shelfState = ShelfState.ON_SHELF,
                shelfStateUpdatedAt = now,
                title = parsed.title,
                author = parsed.author,
                description = parsed.description,
                series = parsed.series,
                seriesPosition = parsed.seriesPosition,
                coverPath = payload.coverRelativePath,
                coverHash = payload.coverHash,
                coverUpdatedAt = if (payload.coverHash != null) now else 0L,
                coverProbeState = payload.coverProbeState,
                wordCount = parsed.wordCount,
                totalChapters = parsed.chapters.size,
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
                metadataUpdatedAt = now,
                createdAt = now
            )
            bookId = bookDao.insertBook(newEntity)
            persistedBook = newEntity.copy(id = bookId)
            bookDao.deleteTombstones(listOf(payload.bookUuid))
        }

        val existingSource = reviveTarget?.source
        val resolvedOriginType = if (existingSource?.originType?.isRemote == true && !originType.isRemote) {
            existingSource.originType
        } else {
            originType
        }
        val resolvedOriginUri = if (existingSource?.originType?.isRemote == true && !originType.isRemote) {
            existingSource.originUri
        } else {
            effectiveSourceUri
        }
        val resolvedDisplayPath = sourceDisplayPath ?: existingSource?.originDisplayPath

        val sourceEntity = BookSourceEntity(
            bookId = bookId,
            originType = resolvedOriginType,
            originUri = resolvedOriginUri,
            originDisplayPath = resolvedDisplayPath,
            originMetaJson = existingSource?.originMetaJson,
            localFileUri = storedFileUri,
            originalFileName = displayName,
            fileHash = fileHash,
            fileSize = fileSize,
            format = parsed.format,
            charset = parsed.charset.ifBlank { com.dollchestra.aperire.domain.book.BookSource.DEFAULT_CHARSET },
            fileLastModified = fileLastModified,
            attachedAt = now
        )
        bookDao.upsertSource(sourceEntity)

        if (fileHash.isNotBlank()) {
            bookDao.upsertFingerprint(
                BookFingerprintEntity(
                    bookId = bookId,
                    fileHash = fileHash,
                    fileSize = fileSize,
                    format = parsed.format,
                    recordedAt = now
                )
            )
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
            book = persistedBook.toDomain(source = sourceEntity, manifest = manifestEntity),
            chapters = chaptersToInsert.map { it.toDomain() },
            progress = progressEntity.toDomain()
        )
    }

    private fun resolveFallbackCoverProbeState(
        existingValidCoverPath: String?,
        reviveTarget: BookWithSource?
    ): CoverProbeState = if (existingValidCoverPath != null) {
        CoverProbeState.READY
    } else {
        reviveTarget?.book?.coverProbeState ?: CoverProbeState.UNPROBED
    }

    /**
     * 档案元数据优先合并：已有非空字段绝不被重新解析的源文件覆盖，仅补全空缺项。
     */
    private fun BookEntity.mergeParsedMetadataArchiveFirst(parsed: ParsedBook): BookEntity =
        mergeCoreMetadataArchiveFirst(parsed).mergePublicationMetadataArchiveFirst(parsed)

    private fun BookEntity.mergeCoreMetadataArchiveFirst(parsed: ParsedBook): BookEntity = copy(
        title = title.ifBlank { parsed.title },
        author = author?.takeIf(String::isNotBlank) ?: parsed.author,
        description = description?.takeIf(String::isNotBlank) ?: parsed.description,
        series = series?.takeIf(String::isNotBlank) ?: parsed.series,
        seriesPosition = seriesPosition ?: parsed.seriesPosition,
        originalTitle = originalTitle?.takeIf(String::isNotBlank) ?: parsed.originalTitle,
        titleSort = titleSort?.takeIf(String::isNotBlank) ?: parsed.titleSort,
        authorSort = authorSort?.takeIf(String::isNotBlank) ?: parsed.authorSort,
        subtitle = subtitle?.takeIf(String::isNotBlank) ?: parsed.subtitle,
        illustrator = illustrator?.takeIf(String::isNotBlank) ?: parsed.illustrator,
        translator = translator?.takeIf(String::isNotBlank) ?: parsed.translator
    )

    private fun BookEntity.mergePublicationMetadataArchiveFirst(parsed: ParsedBook): BookEntity = copy(
        publisher = publisher?.takeIf(String::isNotBlank) ?: parsed.publisher,
        publishDate = publishDate?.takeIf(String::isNotBlank) ?: parsed.publishDate,
        extent = extent?.takeIf(String::isNotBlank) ?: parsed.extent,
        publicationType = publicationType?.takeIf(String::isNotBlank) ?: parsed.publicationType,
        sourceUrl = sourceUrl?.takeIf(String::isNotBlank) ?: parsed.sourceUrl,
        isbn = isbn?.takeIf(String::isNotBlank) ?: parsed.isbn,
        language = language?.takeIf(String::isNotBlank) ?: parsed.language,
        subjects = subjects?.takeIf(String::isNotBlank) ?: parsed.subjects,
        rights = rights?.takeIf(String::isNotBlank) ?: parsed.rights,
        pageProgressionDirection = pageProgressionDirection?.takeIf(String::isNotBlank)
            ?: parsed.pageProgressionDirection,
        primaryWritingMode = primaryWritingMode?.takeIf(String::isNotBlank) ?: parsed.primaryWritingMode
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
