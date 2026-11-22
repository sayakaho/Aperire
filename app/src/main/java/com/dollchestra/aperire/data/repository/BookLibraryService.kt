package com.dollchestra.aperire.data.repository

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.room.withTransaction
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookCategoryCrossRef
import com.dollchestra.aperire.data.db.BookEntity
import com.dollchestra.aperire.data.db.BookManifestEntity
import com.dollchestra.aperire.data.db.ChapterEntity
import com.dollchestra.aperire.data.db.ReadingProgressEntity
import com.dollchestra.aperire.data.parser.ParsedBook
import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.data.parser.epub.EpubParser
import com.dollchestra.aperire.data.parser.txt.TxtParser
import com.dollchestra.aperire.data.remote.sync.SyncBookManifestRecord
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
import java.util.zip.ZipException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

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
    }

    private data class ParsedBookPayload(
        val parsed: ParsedBook,
        val bookUuid: String,
        val coverRelativePath: String?,
        val coverProbeState: CoverProbeState,
        val pendingCoverFile: File? = null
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
        isReference: Boolean = true
    ): Long = withContext(Dispatchers.IO) {
        importMutex.withLock {
            importBookLocked(uri, displayName, categoryName, sourceUri, isReference)
        }
    }

    suspend fun importBooks(
        items: List<Pair<Uri, String>>,
        categoryName: String? = null,
        isReference: Boolean = true
    ): List<Long> = withContext(Dispatchers.IO) {
        importMutex.withLock {
            items.map { (uri, fileName) ->
                importBookLocked(uri, fileName, categoryName, uri.toString(), isReference)
            }
        }
    }

    suspend fun importBooksWithCategories(
        items: List<Pair<Uri, String>>,
        categoryIds: List<Long>,
        isReference: Boolean = true
    ): List<Long> = withContext(Dispatchers.IO) {
        importMutex.withLock {
            items.map { (uri, fileName) ->
                importBookLocked(
                    uri = uri,
                    displayName = fileName,
                    categoryName = null,
                    sourceUri = uri.toString(),
                    isReference = isReference,
                    initialCategoryIds = categoryIds
                )
            }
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

    suspend fun scanAndImport(settings: BookManagementSettings): Int = withContext(Dispatchers.IO) {
        val scannedFiles = BookScanner(context).scan(settings)
        if (scannedFiles.isEmpty()) return@withContext 0

        val fingerprints = getExistingBookFingerprints()
        var importedCount = 0
        for (scanned in scannedFiles) {
            if (fingerprints.matches(scanned.uri.toString(), scanned.name, scanned.size)) {
                continue
            }
            importBook(
                uri = scanned.uri,
                displayName = scanned.name,
                sourceUri = scanned.uri.toString(),
                isReference = true
            )
            importedCount++
        }
        importedCount
    }

    suspend fun importSyncedBookFile(
        downloadedFile: File,
        manifest: SyncBookManifestRecord
    ): Long = withContext(Dispatchers.IO) {
        val displayName = manifest.originalFileName.ifBlank { "${manifest.title}.${manifest.format}" }
        val bookId = importBook(
            uri = Uri.fromFile(downloadedFile),
            displayName = displayName,
            sourceUri = null,
            isReference = false
        )
        bookRepository.updateBookFromSyncManifest(bookId, manifest)
        bookId
    }

    /**
     * 获取指定图书，并在其为缺少伴生清单的存量 EPUB 时按需从物理文件回填扩展元信息。
     */
    suspend fun ensureBookMetadata(bookId: Long): Book? = withContext(Dispatchers.IO) {
        bookLockFor(bookId).withLock {
            ensureBookMetadataUnlocked(bookId)
        }
    }

    private suspend fun ensureBookMetadataUnlocked(bookId: Long): Book? {
        currentCoroutineContext().ensureActive()
        if (bookRepository.cache.isFullyLoaded(bookId)) {
            bookRepository.cache.getBook(bookId)?.let { return it }
        }

        val entity = bookDao.getBookById(bookId) ?: return null
        val manifest = bookDao.getManifest(bookId)

        if (!entity.format.equals("epub", ignoreCase = true) || manifest != null) {
            val domain = entity.toDomain(manifest)
            bookRepository.cache.putBook(domain, includesManifest = manifest != null)
            return domain
        }

        return try {
            EpubArchive.open(context, entity.fileUri).use { archive ->
                val epubInfo = EpubParser.parseEpub(archive, entity.title)
                val updated = entity.mergeParsedMetadata(epubInfo)
                val updatedManifest = BookManifestEntity(
                    bookId = bookId,
                    tocJson = if (epubInfo.tocTree.isNotEmpty()) Json.encodeToString(epubInfo.tocTree) else null,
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
            ensureFreshBookUnlocked(bookId, knownProbe)
        }
    }

    private suspend fun ensureFreshBookUnlocked(
        bookId: Long,
        knownProbe: FileProbe?
    ): Book? {
        currentCoroutineContext().ensureActive()
        val entity = bookDao.getBookById(bookId) ?: return null
        val probe = knownProbe ?: BookStorageHelper.probeFile(context, entity.fileUri)
            ?: return ensureBookMetadataUnlocked(bookId)

        val isSizeChanged = probe.size != entity.fileSize
        val isMtimeChanged = probe.lastModified > 0L &&
            entity.fileLastModified > 0L &&
            probe.lastModified != entity.fileLastModified

        if (!isSizeChanged && !isMtimeChanged) {
            return ensureBookMetadataUnlocked(bookId)
        }

        val probeSignature = probe.size to probe.lastModified
        if (failedProbeSignatures[bookId] == probeSignature) {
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

        val committedPayload = commitPendingCover(payload)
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
                            }
                        )
                    )
                }

                val updatedEntity = entity.mergeParsedMetadata(parsed).copy(
                    bookUuid = entity.bookUuid.ifBlank { committedPayload.bookUuid },
                    fileHash = newHash,
                    fileSize = probe.size,
                    fileLastModified = probe.lastModified,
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
                    tocJson = if (parsed.tocTree.isNotEmpty()) Json.encodeToString(parsed.tocTree) else existingManifest?.tocJson,
                    illustrationsJson = existingManifest?.illustrationsJson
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
            } else if (book.format.equals("epub", ignoreCase = true) && book.id !in existingManifestBookIds) {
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
        isReference: Boolean,
        initialCategoryIds: List<Long>? = null
    ): Long {
        val effectiveSourceUri = sourceUri ?: uri.toString()

        val existingBySource = bookDao.getBookBySourceUri(effectiveSourceUri)
        if (existingBySource != null) {
            bindCategoriesIfPresent(existingBySource.id, categoryName, initialCategoryIds)
            return existingBySource.id
        }

        val extension = displayName.substringAfterLast('.', "").lowercase()
        val cleanTitle = displayName.substringBeforeLast('.')

        return if (isReference) {
            importReferenceBook(uri, displayName, cleanTitle, extension, effectiveSourceUri, categoryName, initialCategoryIds)
        } else {
            importSandboxCopyBook(uri, displayName, cleanTitle, extension, effectiveSourceUri, categoryName, initialCategoryIds)
        }
    }

    private suspend fun importReferenceBook(
        uri: Uri,
        displayName: String,
        cleanTitle: String,
        extension: String,
        effectiveSourceUri: String,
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

        val existingByFile = bookDao.getBookByOriginalFile(displayName, fileSize)
            ?: bookDao.getBookByHash(hash)
        if (existingByFile != null) {
            if (existingByFile.sourceUri != effectiveSourceUri || existingByFile.fileUri != uri.toString()) {
                val probe = BookStorageHelper.probeFile(context, uri.toString())
                val updated = existingByFile.copy(
                    sourceUri = effectiveSourceUri,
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

        var payload: ParsedBookPayload? = null
        var committedCoverFile: File? = null
        try {
            payload = parseUriContent(
                fileUri = uri.toString(),
                extension = extension,
                cleanTitle = cleanTitle,
                fileSize = fileSize
            )
            val lastModified = BookStorageHelper.probeFile(context, effectiveSourceUri)?.lastModified ?: 0L
            val committedPayload = commitPendingCover(payload)
            if (committedPayload.coverProbeState == CoverProbeState.READY && committedPayload.coverRelativePath != null) {
                committedCoverFile = File(context.filesDir, committedPayload.coverRelativePath)
            }
            return persistImportedBook(
                payload = committedPayload,
                displayName = displayName,
                effectiveSourceUri = effectiveSourceUri,
                storedFileUri = effectiveSourceUri,
                fileHash = hash,
                fileSize = fileSize,
                fileLastModified = lastModified,
                categoryName = categoryName,
                initialCategoryIds = initialCategoryIds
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

            val existingByFile = bookDao.getBookByOriginalFile(displayName, fileSize)
                ?: bookDao.getBookByHash(hash)
            if (existingByFile != null) {
                targetFile.delete()
                bindCategoriesIfPresent(existingByFile.id, categoryName, initialCategoryIds)
                return existingByFile.id
            }

            payload = when {
                extension.equals("epub", ignoreCase = true) -> {
                    EpubArchive.open(targetFile).use { archive ->
                        parseEpubFromArchive(archive, cleanTitle, fixedBookUuid = null, fallbackCoverPath = null)
                    }
                }
                extension.equals("txt", ignoreCase = true) -> {
                    val txtParsed = TxtParser.parseBook(targetFile, cleanTitle)
                    val finalUuid = resolveUniqueBookUuid(txtParsed.bookUuid)
                    ParsedBookPayload(
                        parsed = txtParsed.copy(bookUuid = finalUuid),
                        bookUuid = finalUuid,
                        coverRelativePath = null,
                        coverProbeState = CoverProbeState.MISSING
                    )
                }
                else -> error("Unsupported file format: .$extension")
            }

            val committedPayload = commitPendingCover(payload)
            if (committedPayload.coverProbeState == CoverProbeState.READY && committedPayload.coverRelativePath != null) {
                committedCoverFile = File(context.filesDir, committedPayload.coverRelativePath)
            }

            return persistImportedBook(
                payload = committedPayload,
                displayName = displayName,
                effectiveSourceUri = effectiveSourceUri,
                storedFileUri = targetFile.absolutePath,
                fileHash = hash,
                fileSize = fileSize,
                fileLastModified = targetFile.lastModified(),
                categoryName = categoryName,
                initialCategoryIds = initialCategoryIds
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

    private suspend fun parseUriContent(
        fileUri: String,
        extension: String,
        cleanTitle: String,
        fileSize: Long,
        fixedBookUuid: String? = null,
        fallbackCoverPath: String? = null,
        fallbackCoverProbeState: CoverProbeState = CoverProbeState.UNPROBED
    ): ParsedBookPayload {
        return if (extension.equals("epub", ignoreCase = true)) {
            val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, fileUri)
            if (sandboxFile != null) {
                if (!sandboxFile.exists()) throw BookFileNotFoundException(fileUri)
                EpubArchive.open(sandboxFile).use { archive ->
                    parseEpubFromArchive(archive, cleanTitle, fixedBookUuid, fallbackCoverPath, fallbackCoverProbeState)
                }
            } else {
                val pfd = BookStorageHelper.openFileDescriptor(context, fileUri)
                var archive: EpubArchive? = null
                try {
                    archive = EpubArchive.open(pfd)
                    parseEpubFromArchive(archive, cleanTitle, fixedBookUuid, fallbackCoverPath, fallbackCoverProbeState)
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
            val finalUuid = fixedBookUuid ?: resolveUniqueBookUuid(info.bookUuid)
            val probeState = if (fallbackCoverPath != null) CoverProbeState.READY else CoverProbeState.MISSING
            ParsedBookPayload(
                parsed = info.copy(bookUuid = finalUuid),
                bookUuid = finalUuid,
                coverRelativePath = fallbackCoverPath,
                coverProbeState = probeState
            )
        }
    }

    private suspend fun parseEpubFromArchive(
        archive: EpubArchive,
        cleanTitle: String,
        fixedBookUuid: String?,
        fallbackCoverPath: String?,
        fallbackCoverProbeState: CoverProbeState = CoverProbeState.UNPROBED
    ): ParsedBookPayload {
        val info = EpubParser.parseEpub(archive, cleanTitle)
        val finalUuid = fixedBookUuid ?: resolveUniqueBookUuid(info.bookUuid)
        var coverRelativePath = fallbackCoverPath
        var coverProbeState = if (fallbackCoverPath != null) CoverProbeState.READY else fallbackCoverProbeState
        var pendingCoverFile: File? = null
        if (info.coverPath != null) {
            val finalCoverFile = BookStorageHelper.resolveCoverFile(context, finalUuid)
            val coversDir = finalCoverFile.parentFile!!
            val stagingFile = File(
                coversDir,
                "${finalCoverFile.name}.${UUID.randomUUID()}${BookStorageHelper.TEMP_FILE_SUFFIX}"
            )
            try {
                val extracted = EpubParser.extractCover(archive, info.coverPath, stagingFile)
                if (extracted && stagingFile.exists() && stagingFile.length() > 0L) {
                    pendingCoverFile = stagingFile
                    coverRelativePath = BookStorageHelper.resolveCoverRelativePath(finalUuid)
                    coverProbeState = CoverProbeState.READY
                } else {
                    if (stagingFile.exists()) {
                        stagingFile.delete()
                    }
                    if (coverRelativePath == null) {
                        coverProbeState = CoverProbeState.MISSING
                    }
                }
            } catch (ce: CancellationException) {
                if (stagingFile.exists()) {
                    stagingFile.delete()
                }
                throw ce
            } catch (e: Exception) {
                if (stagingFile.exists()) {
                    stagingFile.delete()
                }
                Log.w(TAG, "Failed to extract cover '${info.coverPath}' during EPUB parse", e)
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

        // 叠加所有命中的自动分类规则，与手动指定分类共存
        for (entity in categoryDao.getAllCategoriesSnapshot()) {
            val category = entity.toDomain()
            if (category.autoRule?.matches(book) == true) {
                resolvedCategoryIds.add(category.id)
            }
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
        storedFileUri: String,
        fileHash: String,
        fileSize: Long,
        fileLastModified: Long,
        categoryName: String?,
        initialCategoryIds: List<Long>? = null
    ): Long {
        val parsed = payload.parsed
        val bookEntity = BookEntity(
            bookUuid = payload.bookUuid,
            title = parsed.title,
            originalFileName = displayName,
            sourceUri = effectiveSourceUri,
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
            fileLastModified = fileLastModified
        )

        val (domainBook, domainChapters, domainProgress) = db.withTransaction {
            val bookId = bookDao.insertBook(bookEntity)

            val manifestEntity = BookManifestEntity(
                bookId = bookId,
                tocJson = if (parsed.tocTree.isNotEmpty()) Json.encodeToString(parsed.tocTree) else null,
                illustrationsJson = null
            )
            bookDao.upsertManifest(manifestEntity)

            val chaptersToInsert = parsed.toChapterEntities(bookId)
            bookDao.insertChapters(chaptersToInsert)

            val progressEntity = ReadingProgressEntity(
                bookId = bookId,
                resumeChapterIndex = 0,
                resumeCharOffset = 0,
                resumeProgressPercent = 0f
            )
            bookDao.upsertProgress(progressEntity)

            val importedBook = bookEntity.copy(id = bookId).toDomain(manifestEntity)
            bindCategoriesForImportedBook(
                bookId = bookId,
                book = importedBook,
                categoryName = categoryName,
                categoryIds = initialCategoryIds
            )

            Triple(
                importedBook,
                chaptersToInsert.map { it.toDomain() },
                progressEntity.toDomain()
            )
        }

        bookRepository.cache.putBook(domainBook, includesManifest = true)
        bookRepository.cache.putChapters(domainBook.id, domainChapters)
        bookRepository.cache.putProgress(domainProgress)

        return domainBook.id
    }

    private fun BookEntity.mergeParsedMetadata(parsed: ParsedBook): BookEntity = copy(
        author = parsed.author ?: author,
        description = parsed.description ?: description,
        series = parsed.series ?: series,
        seriesPosition = parsed.seriesPosition ?: seriesPosition,
        originalTitle = parsed.originalTitle ?: originalTitle,
        subtitle = parsed.subtitle ?: subtitle,
        illustrator = parsed.illustrator ?: illustrator,
        translator = parsed.translator ?: translator,
        publisher = parsed.publisher ?: publisher,
        publishDate = parsed.publishDate ?: publishDate,
        extent = parsed.extent ?: extent,
        publicationType = parsed.publicationType ?: publicationType,
        sourceUrl = parsed.sourceUrl ?: sourceUrl,
        isbn = parsed.isbn ?: isbn,
        language = parsed.language ?: language,
        subjects = parsed.subjects ?: subjects,
        rights = parsed.rights ?: rights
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
