package com.dollchestra.aperire.data.repository.pipeline

import android.content.Context
import android.net.Uri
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
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.CategoryRepository
import com.dollchestra.aperire.data.storage.BookScanner
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.data.storage.ScannedFile
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.book.FileDescriptorOpenFailedException
import com.dollchestra.aperire.domain.book.StoragePermissionRevokedException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

/**
 * 本地图书导入、目录扫描、多级查重与原子落库管线。
 *
 * 职责与业务边界：
 * - 统一收敛外部单文件 SAF 授权原位导入与物理拷贝沙盒副本两种入库形态；
 * - 负责基于 `sourceUri`、`originalFileName + fileSize` 及极速指纹 (`fastFingerprint`) 的三级幂等查重；
 * - 负责调度格式解析器解包元数据、分章索引、大纲目录树与封面图片提取；
 * - 负责在单一 Room 数据库事务内原子提交图书主表、伴生清单、章节列表、初始进度并绑定初始分类；
 * - 明确不负责存量已入库图书的文件变更巡检与自愈重构（独立归属于 [BookIntegrityHealer]）；
 * - 明确不负责图书日常元数据与阅读进度的读写更新（独立归属于 [BookRepository]）。
 *
 * 生命周期与托管约束：
 * - 进程级单例，由 [AppDataRegistry] 延迟双检锁全局托管，生命周期贯穿 Application [Context]。
 *
 * 并发与线程安全模型：
 * - 内部维护 [importMutex] 协程互斥锁，对「查重 → 解析 → 事务落库」全链路执行排他串行化保护，彻底消除自动扫描与手动并发导入导致的重复写入竞争；
 * - 物理文件复制失败或数据库事务回滚时，自动执行物理脏文件清理，具备强容灾安全性。
 */
class BookIngestionPipeline(
    private val context: Context,
    private val categoryRepository: CategoryRepository,
    private val bookRepository: BookRepository
) {
    companion object {
        const val SANDBOX_BOOKS_DIR = "books"
        const val COVERS_DIR = "covers"
        const val COVER_IMAGE_EXTENSION = "jpg"
        const val UUID_COLLISION_SUFFIX_LENGTH = 8
    }

    private val db = AppDatabase.getInstance(context)
    private val bookDao = db.bookDao()
    private val categoryDao = db.categoryDao()

    /**
     * 串行化「查重 → 文件解析 → 落库」临界区，防止自动扫描与手动导入并发写入重复记录。
     */
    private val importMutex = Mutex()

    /**
     * 将单本图书导入书架。
     *
     * 导入流程遵循多重幂等查重与原子事务保证：
     * 1. 优先以 [sourceUri] 检索数据库，若精准命中则直接复用；若传入 [categoryName] 则绑定该分类。
     * 2. 计算物理文件极速内容指纹（前 64KB + 后 64KB + 文件大小 MD5），以文件名+文件大小或文件哈希进行二次防重。
     * 3. 二次查重命中已有书籍且文件路径或 URI 发生变更时，自动原位更新底层指针并刷新时间戳，保留现有阅读进度。
     * 4. 新书解析并生成全局唯一标识符，若内嵌 UUID 冲突则追加 [UUID_COLLISION_SUFFIX_LENGTH] 位随机后缀消歧。
     * 5. 在数据库事务内原子写入图书主体、扩展清单、章节列表、初始阅读进度并关联初始分类。
     */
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
            val importedIds = ArrayList<Long>(items.size)
            for ((uri, fileName) in items) {
                val bookId = importBookLocked(uri, fileName, categoryName, uri.toString(), isReference)
                importedIds.add(bookId)
            }
            importedIds
        }
    }

    suspend fun importBooksWithCategories(
        items: List<Pair<Uri, String>>,
        categoryIds: List<Long>,
        isReference: Boolean = true
    ): List<Long> = withContext(Dispatchers.IO) {
        importMutex.withLock {
            val importedIds = ArrayList<Long>(items.size)
            for ((uri, fileName) in items) {
                val bookId = importBookLocked(
                    uri = uri,
                    displayName = fileName,
                    categoryName = null,
                    sourceUri = uri.toString(),
                    isReference = isReference,
                    initialCategoryIds = categoryIds
                )
                importedIds.add(bookId)
            }
            importedIds
        }
    }

    suspend fun scanCandidateFiles(
        settings: BookManagementSettings,
        onProgress: ((scannedCount: Int, currentDir: String) -> Unit)? = null
    ): List<ScannedFile> = withContext(Dispatchers.IO) {
        BookScanner(context).scan(settings, onProgress)
    }

    /**
     * 从当前书架数据库提取用于极速查重的全量内容指纹快照。
     * 快照包含活跃的 sourceUri、originalFileName+fileSize、title+fileSize 以及 fileHash 索引。
     */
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

    suspend fun updateBookFromSyncManifest(
        bookId: Long,
        manifest: SyncBookManifestRecord,
        syncedCoverRelativePath: String? = null
    ) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val existing = bookDao.getBookById(bookId) ?: return@withTransaction
            val updated = existing.copy(
                title = manifest.title.ifBlank { existing.title },
                author = manifest.author ?: existing.author,
                series = manifest.series ?: existing.series,
                seriesPosition = manifest.seriesPosition ?: existing.seriesPosition,
                originalTitle = manifest.originalTitle ?: existing.originalTitle,
                subtitle = manifest.subtitle ?: existing.subtitle,
                illustrator = manifest.illustrator ?: existing.illustrator,
                translator = manifest.translator ?: existing.translator,
                publisher = manifest.publisher ?: existing.publisher,
                publishDate = manifest.publishDate ?: existing.publishDate,
                extent = manifest.extent ?: existing.extent,
                publicationType = manifest.publicationType ?: existing.publicationType,
                sourceUrl = manifest.sourceUrl ?: existing.sourceUrl,
                isbn = manifest.isbn ?: existing.isbn,
                language = manifest.language ?: existing.language,
                subjects = manifest.subjects ?: existing.subjects,
                rights = manifest.rights ?: existing.rights,
                coverPath = syncedCoverRelativePath ?: existing.coverPath
            )
            bookDao.updateBook(updated)
            val currentManifest = bookDao.getManifest(bookId)
            val finalManifest = if (!manifest.description.isNullOrBlank()) {
                val newManifest = BookManifestEntity(
                    bookId = bookId,
                    description = manifest.description,
                    tocJson = currentManifest?.tocJson,
                    illustrationsJson = currentManifest?.illustrationsJson
                )
                bookDao.upsertManifest(newManifest)
                newManifest
            } else {
                currentManifest
            }
            bookRepository.cache.putBook(updated.toDomain(finalManifest), includesManifest = true)
        }
    }

    suspend fun importSyncedBookFile(
        downloadedFile: File,
        manifest: SyncBookManifestRecord,
        syncedCoverRelativePath: String? = null
    ): Long = withContext(Dispatchers.IO) {
        val displayName = manifest.originalFileName.ifBlank { "${manifest.title}.${manifest.format}" }
        val bookId = importBook(
            uri = Uri.fromFile(downloadedFile),
            displayName = displayName,
            sourceUri = null,
            isReference = false
        )
        updateBookFromSyncManifest(bookId, manifest, syncedCoverRelativePath)
        bookId
    }

    /**
     * 处于 [importMutex] 临界区内的串行导入调度器。
     * 优先通过 sourceUri 判断精准命中并绑定分类，未命中则分流至引用模式或沙盒模式。
     */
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

    /**
     * SAF 零拷贝原位引用导入。
     * 二次指纹查重命中时若路径变动则自动就地更新指针实现路径自愈；
     * 解析 EPUB 与 TXT 时采用独立生命周期的流或描述符。
     */
    private suspend fun importReferenceBook(
        uri: Uri,
        displayName: String,
        cleanTitle: String,
        extension: String,
        effectiveSourceUri: String,
        categoryName: String?,
        initialCategoryIds: List<Long>? = null
    ): Long {
        val pfd = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw FileDescriptorOpenFailedException(uri.toString())
        val fileSize = pfd.statSize
        require(fileSize > 0) { "Imported file is empty" }
        // 初始探针描述符专用于极速内容指纹计算与文件大小校验，在 use 块中消费完毕即刻关闭释放
        val hash = pfd.use { BookStorageHelper.calculateFastFingerprint(it) }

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

        var coverRelativePath: String? = null
        val parsed: ParsedBook
        val finalBookUuid: String

        if (extension.equals("epub", ignoreCase = true)) {
            // 解析 EPUB 需要完整的随机访问归档容器，开启独立生命周期的描述符并在 use 块安全析构
            val pfdForParse = context.contentResolver.openFileDescriptor(uri, "r")
                ?: throw FileDescriptorOpenFailedException(uri.toString())
            EpubArchive.open(pfdForParse).use { archive ->
                val info = EpubParser.parseEpub(archive, cleanTitle)
                finalBookUuid = resolveUniqueBookUuid(info.bookUuid)
                if (info.coverPath != null) {
                    val coverFile = BookStorageHelper.resolveCoverFile(context, finalBookUuid)
                    val extracted = EpubParser.extractCover(archive, info.coverPath, coverFile)
                    if (extracted && coverFile.exists() && coverFile.length() > 0) {
                        coverRelativePath = BookStorageHelper.resolveCoverRelativePath(finalBookUuid)
                    }
                }
                parsed = info.copy(bookUuid = finalBookUuid)
            }
        } else {
            val info = TxtParser.parseBook(
                inputStreamProvider = {
                    context.contentResolver.openInputStream(uri)
                        ?: throw StoragePermissionRevokedException(uri.toString())
                },
                fileSize = fileSize,
                fallbackTitle = cleanTitle
            )
            finalBookUuid = resolveUniqueBookUuid(info.bookUuid)
            parsed = info.copy(bookUuid = finalBookUuid)
        }

        val lastModified = BookStorageHelper.probeFile(context, effectiveSourceUri)?.lastModified ?: 0L
        return persistImportedBook(
            parsed = parsed,
            finalBookUuid = finalBookUuid,
            displayName = displayName,
            effectiveSourceUri = effectiveSourceUri,
            storedFileUri = effectiveSourceUri,
            fileHash = hash,
            fileSize = fileSize,
            fileLastModified = lastModified,
            coverRelativePath = coverRelativePath,
            extension = extension,
            categoryName = categoryName,
            initialCategoryIds = initialCategoryIds
        )
    }

    /**
     * 沙盒副本物理拷贝导入。
     * 将外部流写入应用私有 books 目录；二次查重命中时立刻销毁物理副本以防残留；
     * 发生任何解析或 I/O 异常时保证立刻物理删除未落库的脏文件并重新抛出异常。
     */
    private suspend fun importSandboxCopyBook(
        uri: Uri,
        displayName: String,
        cleanTitle: String,
        extension: String,
        effectiveSourceUri: String,
        categoryName: String?,
        initialCategoryIds: List<Long>? = null
    ): Long {
        val booksDir = File(context.filesDir, SANDBOX_BOOKS_DIR).apply { if (!exists()) mkdirs() }
        val targetFile = File(booksDir, "${UUID.randomUUID()}.$extension")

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

            val parsed: ParsedBook
            var coverRelativePath: String? = null

            if (extension.equals("epub", ignoreCase = true)) {
                EpubArchive.open(targetFile).use { archive ->
                    val epubParsed = EpubParser.parseEpub(archive, cleanTitle)
                    val finalBookUuid = resolveUniqueBookUuid(epubParsed.bookUuid)
                    if (epubParsed.coverPath != null) {
                        val coverFile = BookStorageHelper.resolveCoverFile(context, finalBookUuid)
                        val extracted = EpubParser.extractCover(archive, epubParsed.coverPath, coverFile)
                        if (extracted && coverFile.exists() && coverFile.length() > 0) {
                            coverRelativePath = BookStorageHelper.resolveCoverRelativePath(finalBookUuid)
                        }
                    }
                    parsed = epubParsed.copy(bookUuid = finalBookUuid)
                }
            } else if (extension.equals("txt", ignoreCase = true)) {
                val txtParsed = TxtParser.parseBook(targetFile, cleanTitle)
                parsed = txtParsed.copy(bookUuid = resolveUniqueBookUuid(txtParsed.bookUuid))
            } else {
                error("Unsupported file format: .$extension")
            }

            return persistImportedBook(
                parsed = parsed,
                finalBookUuid = parsed.bookUuid ?: error("Parsed book UUID is missing"),
                displayName = displayName,
                effectiveSourceUri = effectiveSourceUri,
                storedFileUri = targetFile.absolutePath,
                fileHash = hash,
                fileSize = fileSize,
                fileLastModified = targetFile.lastModified(),
                coverRelativePath = coverRelativePath,
                extension = extension,
                categoryName = categoryName,
                initialCategoryIds = initialCategoryIds
            )
        } catch (e: Throwable) {
            // 发生异常时立刻清理新复制的物理文件，防止产生无主脏文件泄漏
            if (targetFile.exists()) {
                targetFile.delete()
            }
            throw e
        }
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

    private suspend fun bindInitialCategoryIfPresent(bookId: Long, categoryName: String?) {
        bindCategoriesIfPresent(bookId, categoryName, null)
    }

    private suspend fun persistImportedBook(
        parsed: ParsedBook,
        finalBookUuid: String,
        displayName: String,
        effectiveSourceUri: String,
        storedFileUri: String,
        fileHash: String,
        fileSize: Long,
        fileLastModified: Long,
        coverRelativePath: String?,
        extension: String,
        categoryName: String?,
        initialCategoryIds: List<Long>? = null
    ): Long = db.withTransaction {
        val bookEntity = BookEntity(
            bookUuid = finalBookUuid,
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
            series = parsed.series,
            seriesPosition = parsed.seriesPosition,
            coverPath = coverRelativePath,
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
        val bookId = bookDao.insertBook(bookEntity)

        val manifestEntity = BookManifestEntity(
            bookId = bookId,
            description = parsed.description,
            tocJson = if (parsed.tocTree.isNotEmpty()) Json.encodeToString(parsed.tocTree) else null,
            illustrationsJson = null
        )
        bookDao.upsertManifest(manifestEntity)

        val chaptersToInsert = parsed.chapters.mapIndexed { idx, ch ->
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
        bookDao.insertChapters(chaptersToInsert)

        val progressEntity = ReadingProgressEntity(
            bookId = bookId,
            resumeChapterIndex = 0,
            resumeCharOffset = 0,
            resumeProgressPercent = 0f
        )
        bookDao.upsertProgress(progressEntity)

        if (!initialCategoryIds.isNullOrEmpty()) {
            categoryDao.insertBookCategoryCrossRefs(initialCategoryIds.map { BookCategoryCrossRef(bookId, it) })
        } else {
            bindInitialCategoryIfPresent(bookId, categoryName)
        }

        val domainBook = bookEntity.copy(id = bookId).toDomain(manifestEntity)
        bookRepository.cache.putBook(domainBook, includesManifest = true)
        val domainChapters = chaptersToInsert.map { it.toDomain() }
        bookRepository.cache.putChapters(bookId, domainChapters)
        bookRepository.cache.putProgress(progressEntity.toDomain())

        bookId
    }
}
