package com.dollchestra.aperire.data.repository

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.entity.BookCategoryCrossRef
import com.dollchestra.aperire.data.db.entity.BookEntity
import com.dollchestra.aperire.data.db.entity.BookManifestEntity
import com.dollchestra.aperire.data.db.entity.ChapterEntity
import com.dollchestra.aperire.data.db.entity.ReadingProgressEntity
import com.dollchestra.aperire.data.parser.BookParserRegistry
import com.dollchestra.aperire.data.parser.EpubParser
import com.dollchestra.aperire.data.parser.ParsedBook
import com.dollchestra.aperire.data.parser.TxtParser
import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.data.remote.sync.SyncBookManifestRecord
import com.dollchestra.aperire.data.storage.BookScanner
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.data.storage.ScannedFile
import com.dollchestra.aperire.domain.model.settings.BookManagementSettings
import com.dollchestra.aperire.domain.model.book.ExistingBookFingerprints
import com.dollchestra.aperire.domain.model.exception.FileDescriptorOpenFailedException
import com.dollchestra.aperire.domain.model.exception.StoragePermissionRevokedException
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
 * - 进程级单例，由 [RepositoryProvider] 延迟双检锁全局托管，生命周期贯穿 Application [Context]。
 *
 * 并发与线程安全模型：
 * - 内部维护 [importMutex] 协程互斥锁，对「查重 → 解析 → 事务落库」全链路执行排他串行化保护，彻底消除自动扫描与手动并发导入导致的重复写入竞争；
 * - 物理文件复制失败或数据库事务回滚时，自动执行物理脏文件清理，具备强容灾安全性。
 */
class BookIngestionPipeline(
    private val context: Context,
    private val categoryRepository: CategoryRepository,
    private val bookRepository: BookRepository? = null
) {
    companion object {
        const val SANDBOX_BOOKS_DIR = "books"
        const val COVERS_DIR = "covers"
        const val COVER_IMAGE_EXTENSION = "jpg"
        const val UUID_COLLISION_SUFFIX_LENGTH = 8
    }

    private val db = AppDatabase.getInstance(context)
    private val bookDao = db.bookDao()
    private val bookManifestDao = db.bookManifestDao()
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
     *
     * @param uri 待导入文件的原始 URI（支持 content:// 与 file://）
     * @param displayName 包含扩展名的文件展示名称，作为未提供元数据时的备选标题
     * @param categoryName 初始可选归属的书架分类名称，为空时不建立分类关联
     * @param sourceUri 文件的外部持久化源 URI（通常与 [uri] 一致，云同步时可能为 null）
     * @param isReference 是否为 SAF 原位零拷贝引用模式；为 false 时将物理拷贝至应用沙盒目录
     * @return 最终写入或命中复用的书籍数据库主键 ID
     * @throws IllegalArgumentException 导入文件为空（大小为 0）时抛出
     * @throws StoragePermissionRevokedException SAF 授权已失效或无法打开文件输入流时抛出
     * @throws FileDescriptorOpenFailedException 系统未能成功分配原生文件描述符时抛出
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

    /**
     * 批量导入多本图书。
     *
     * @param items 待导入的 URI 与对应展示名称键值列表
     * @param categoryName 初始可选批量归属的书架分类名称
     * @param isReference 是否采用原位零拷贝引用模式
     * @return 成功导入或命中复用的所有书籍主键 ID 列表
     * @throws StoragePermissionRevokedException 任意项权限丢失时中断并向外传播
     * @throws FileDescriptorOpenFailedException 描述符打开失败时抛出
     */
    suspend fun importBooks(
        items: List<Pair<Uri, String>>,
        categoryName: String? = null,
        isReference: Boolean = true
    ): List<Long> = withContext(Dispatchers.IO) {
        val importedIds = ArrayList<Long>(items.size)
        for ((uri, fileName) in items) {
            val bookId = importBook(uri, fileName, categoryName, uri.toString(), isReference)
            importedIds.add(bookId)
        }
        importedIds
    }

    /**
     * 批量导入图书并为所有成功项绑定多个已有分类。
     *
     * @param items 待导入的 URI 与对应展示名称键值列表
     * @param categoryIds 需关联的目标书架分类数据库 ID 列表
     * @param isReference 是否采用原位零拷贝引用模式
     * @return 成功导入或命中复用的所有书籍主键 ID 列表
     * @throws StoragePermissionRevokedException 任意项权限丢失时中断并向外传播
     * @throws FileDescriptorOpenFailedException 描述符打开失败时抛出
     */
    suspend fun importBooksWithCategories(
        items: List<Pair<Uri, String>>,
        categoryIds: List<Long>,
        isReference: Boolean = true
    ): List<Long> = withContext(Dispatchers.IO) {
        val importedIds = ArrayList<Long>(items.size)
        val crossRefs = mutableListOf<BookCategoryCrossRef>()
        for ((uri, fileName) in items) {
            val bookId = importBook(uri, fileName, null, uri.toString(), isReference)
            importedIds.add(bookId)
            for (catId in categoryIds) {
                crossRefs.add(BookCategoryCrossRef(bookId = bookId, categoryId = catId))
            }
        }
        if (crossRefs.isNotEmpty()) {
            categoryDao.insertBookCategoryCrossRefs(crossRefs)
        }
        importedIds
    }

    /**
     * 依据图书管理配置扫描指定目录下的候选书籍文件。
     *
     * @param settings 扫描路径、包含/排除目录规则与文件过滤规则
     * @param onProgress 扫描进度变更回调函数，提供当前已发现数量与当前扫描目录
     * @return 发现且符合大小与格式过滤条件的扫描候选文件列表
     * @throws SecurityException 目标目录的 SAF 持久授权被系统撤销时抛出
     */
    suspend fun scanCandidateFiles(
        settings: BookManagementSettings,
        onProgress: ((scannedCount: Int, currentDir: String) -> Unit)? = null
    ): List<ScannedFile> = withContext(Dispatchers.IO) {
        BookScanner(context).scan(settings, onProgress)
    }

    /**
     * 从当前书架数据库提取用于极速查重的全量内容指纹快照。
     *
     * 快照包含活跃的 sourceUri、originalFileName+fileSize、title+fileSize 以及 fileHash 索引。
     *
     * @return 内存中的书籍去重指纹比对集合
     */
    suspend fun getExistingBookFingerprints(): ExistingBookFingerprints = withContext(Dispatchers.IO) {
        val existingBooks = bookDao.getAllBooks().first()
        ExistingBookFingerprints(
            sourceUris = existingBooks.mapNotNull { it.sourceUri }.toSet(),
            fileNamesAndSizes = existingBooks.map { it.originalFileName to it.fileSize }.toSet(),
            titlesAndSizes = existingBooks.map { it.title.lowercase().trim() to it.fileSize }.toSet(),
            hashes = existingBooks.mapNotNull { it.fileHash }.toSet()
        )
    }

    /**
     * 执行全量目录扫描并自动将未入库的书籍原位导入书架。
     *
     * @param settings 书籍管理扫描配置
     * @return 实际新增入库的书籍数量
     * @throws SecurityException SAF 目录访问权限被撤销时抛出
     */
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

    /**
     * 将远端同步清单中的扩展元数据与封面关联写回本地已有书籍。
     *
     * @param bookId 待更新的目标书籍数据库主键 ID
     * @param manifest 远端同步快照中的结构化元数据记录
     * @param syncedCoverRelativePath 若成功下载了远端封面，传入沙盒内的相对存储路径；否则传 null 保留现有封面
     */
    suspend fun updateBookFromSyncManifest(
        bookId: Long,
        manifest: SyncBookManifestRecord,
        syncedCoverRelativePath: String? = null
    ) = withContext(Dispatchers.IO) {
        val existing = bookDao.getBookById(bookId) ?: return@withContext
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
        if (!manifest.description.isNullOrBlank()) {
            val oldManifest = bookManifestDao.getManifest(bookId)
            bookManifestDao.upsertManifest(
                BookManifestEntity(
                    bookId = bookId,
                    description = manifest.description,
                    tocJson = oldManifest?.tocJson,
                    illustrationsJson = oldManifest?.illustrationsJson
                )
            )
        }
        val currentManifest = bookManifestDao.getManifest(bookId)
        bookRepository?.putCachedBook(updated.toDomain(currentManifest))
    }

    /**
     * 将从云端下载的图书二进制文件落地为沙盒书籍并绑定同步元数据。
     *
     * @param downloadedFile 已下载至临时缓存区的二进制书籍物理文件
     * @param manifest 云端伴随的元数据快照记录
     * @param syncedCoverRelativePath 同步拉取的封面相对路径
     * @return 新入库的书籍主键 ID
     */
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
        isReference: Boolean
    ): Long {
        val effectiveSourceUri = sourceUri ?: uri.toString()

        val existingBySource = bookDao.getBookBySourceUri(effectiveSourceUri)
        if (existingBySource != null) {
            bindInitialCategoryIfPresent(existingBySource.id, categoryName)
            return existingBySource.id
        }

        val extension = displayName.substringAfterLast('.', "").lowercase()
        val cleanTitle = displayName.substringBeforeLast('.')

        return if (isReference) {
            importReferenceBook(uri, displayName, cleanTitle, extension, effectiveSourceUri, categoryName)
        } else {
            importSandboxCopyBook(uri, displayName, cleanTitle, extension, effectiveSourceUri, categoryName)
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
        categoryName: String?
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
                bookDao.updateBook(
                    existingByFile.copy(
                        sourceUri = effectiveSourceUri,
                        fileUri = uri.toString(),
                        originalFileName = displayName,
                        fileSize = fileSize,
                        fileLastModified = probe?.lastModified ?: existingByFile.fileLastModified
                    )
                )
            }
            bindInitialCategoryIfPresent(existingByFile.id, categoryName)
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
                val info = EpubParser.parseEpub(archive, 0L, cleanTitle)
                finalBookUuid = resolveUniqueBookUuid(info.bookUuid)
                if (info.coverPath != null) {
                    val coverFile = createCoverTargetFile(finalBookUuid)
                    val extracted = EpubParser.extractCover(archive, info.coverPath, coverFile)
                    if (extracted && coverFile.exists() && coverFile.length() > 0) {
                        coverRelativePath = "$COVERS_DIR/$finalBookUuid.$COVER_IMAGE_EXTENSION"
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
                bookId = 0L,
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
            categoryName = categoryName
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
        categoryName: String?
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
                bindInitialCategoryIfPresent(existingByFile.id, categoryName)
                return existingByFile.id
            }

            val parser = BookParserRegistry.getParser(extension)
            val parsed = parser.parseBook(targetFile, 0L, cleanTitle)
            val finalBookUuid = resolveUniqueBookUuid(parsed.bookUuid)

            var coverRelativePath: String? = null
            if (extension.equals("epub", ignoreCase = true) && parsed.coverPath != null) {
                val coverFile = createCoverTargetFile(finalBookUuid)
                val extracted = EpubParser.extractCover(targetFile, parsed.coverPath, coverFile)
                if (extracted && coverFile.exists() && coverFile.length() > 0) {
                    coverRelativePath = "$COVERS_DIR/$finalBookUuid.$COVER_IMAGE_EXTENSION"
                }
            }

            return persistImportedBook(
                parsed = parsed,
                finalBookUuid = finalBookUuid,
                displayName = displayName,
                effectiveSourceUri = effectiveSourceUri,
                storedFileUri = targetFile.absolutePath,
                fileHash = hash,
                fileSize = fileSize,
                fileLastModified = targetFile.lastModified(),
                coverRelativePath = coverRelativePath,
                extension = extension,
                categoryName = categoryName
            )
        } catch (e: Throwable) {
            // 发生异常时立刻清理新复制的物理文件，防止产生无主脏文件泄漏
            if (targetFile.exists()) {
                targetFile.delete()
            }
            throw e
        }
    }

    /**
     * 图书 UUID 冲突消歧：若内嵌 UUID 与库中已有记录碰撞，追加随机后缀以维护主键与业务索引唯一性。
     */
    private suspend fun resolveUniqueBookUuid(candidateUuid: String?): String {
        val rawUuid = candidateUuid?.ifBlank { null } ?: UUID.randomUUID().toString()
        val existingByUuid = bookDao.getBookByUuid(rawUuid)
        return if (existingByUuid != null) {
            "${rawUuid}_${UUID.randomUUID().toString().take(UUID_COLLISION_SUFFIX_LENGTH)}"
        } else {
            rawUuid
        }
    }

    private fun createCoverTargetFile(bookUuid: String): File {
        val coversDir = File(context.filesDir, COVERS_DIR).apply { if (!exists()) mkdirs() }
        return File(coversDir, "$bookUuid.$COVER_IMAGE_EXTENSION")
    }

    private suspend fun bindInitialCategoryIfPresent(bookId: Long, categoryName: String?) {
        if (!categoryName.isNullOrBlank()) {
            val category = categoryRepository.getOrCreateCategory(categoryName)
            categoryDao.insertBookCategoryCrossRef(
                BookCategoryCrossRef(bookId = bookId, categoryId = category.id)
            )
        }
    }

    /**
     * 在单一 Room 数据库事务内原子持久化图书主体、扩展清单、章节列表、初始阅读进度及分类映射。
     */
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
        categoryName: String?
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
            illustrationsJson = if (extension.equals("epub", ignoreCase = true)) {
                Json.encodeToString(parsed.illustrations)
            } else {
                null
            }
        )
        bookManifestDao.upsertManifest(manifestEntity)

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

        bookDao.upsertProgress(
            ReadingProgressEntity(
                bookId = bookId,
                resumeChapterIndex = 0,
                resumeCharOffset = 0,
                resumeProgressPercent = 0f
            )
        )

        bindInitialCategoryIfPresent(bookId, categoryName)
        bookId
    }
}
