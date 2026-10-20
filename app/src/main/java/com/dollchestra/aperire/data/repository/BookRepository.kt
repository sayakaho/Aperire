package com.dollchestra.aperire.data.repository

import com.dollchestra.aperire.data.parser.BookParserRegistry
import com.dollchestra.aperire.data.parser.EpubParser
import com.dollchestra.aperire.data.scanner.ScannedFile
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.dollchestra.aperire.data.parser.epub.CoverBitmapDecoder
import com.dollchestra.aperire.data.parser.ParsedBook
import com.dollchestra.aperire.data.parser.TxtParser
import com.dollchestra.aperire.data.parser.epub.EpubArchive
import org.jsoup.Jsoup
import androidx.room.withTransaction
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.entity.BookEntity
import com.dollchestra.aperire.data.db.entity.BookshelfBuiltInCounts
import com.dollchestra.aperire.data.db.entity.CategoryBookCount
import com.dollchestra.aperire.data.db.entity.ChapterEntity
import com.dollchestra.aperire.data.db.entity.ReadingProgressEntity
import com.dollchestra.aperire.data.db.entity.ReadingSessionEntity
import com.dollchestra.aperire.domain.model.Book
import com.dollchestra.aperire.domain.model.BookshelfInspectionResult
import com.dollchestra.aperire.domain.model.Chapter
import com.dollchestra.aperire.domain.model.ReaderBlock
import com.dollchestra.aperire.domain.model.ReadingHistoryEntry
import com.dollchestra.aperire.domain.model.ReadingProgress
import com.dollchestra.aperire.domain.model.ReadingSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.UUID

import com.dollchestra.aperire.domain.model.ExistingBookFingerprints
import com.dollchestra.aperire.data.db.entity.BookCategoryCrossRef
import com.dollchestra.aperire.data.db.entity.BookmarkEntity
import com.dollchestra.aperire.data.db.entity.CategoryEntity
import com.dollchestra.aperire.data.db.entity.HighlightEntity
import com.dollchestra.aperire.data.remote.sync.SyncBookManifestRecord
import com.dollchestra.aperire.domain.model.Bookmark
import com.dollchestra.aperire.domain.model.Category
import com.dollchestra.aperire.domain.model.Highlight
import com.dollchestra.aperire.data.scanner.BookScanner
import com.dollchestra.aperire.domain.model.BookManagementSettings


class BookRepository(private val context: Context) {

    companion object {
        private val bookMemoryCache = java.util.concurrent.ConcurrentHashMap<Long, Book>()
        private val chaptersMemoryCache = java.util.concurrent.ConcurrentHashMap<Long, List<Chapter>>()
        private val progressMemoryCache = java.util.concurrent.ConcurrentHashMap<Long, ReadingProgress>()

        fun getCachedBook(bookId: Long): Book? = bookMemoryCache[bookId]

        fun putCachedBook(book: Book) {
            bookMemoryCache[book.id] = book
        }

        fun putCachedBooks(books: List<Book>) {
            for (book in books) {
                bookMemoryCache[book.id] = book
            }
        }

        fun getCachedChapters(bookId: Long): List<Chapter>? = chaptersMemoryCache[bookId]

        fun putCachedChapters(bookId: Long, chapters: List<Chapter>) {
            chaptersMemoryCache[bookId] = chapters
        }

        fun getCachedProgress(bookId: Long): ReadingProgress? = progressMemoryCache[bookId]

        fun putCachedProgress(progress: ReadingProgress) {
            progressMemoryCache[progress.bookId] = progress
        }

        fun evictCachedBook(bookId: Long) {
            bookMemoryCache.remove(bookId)
            chaptersMemoryCache.remove(bookId)
            progressMemoryCache.remove(bookId)
        }
    }

    private val db = AppDatabase.getInstance(context)
    private val bookDao = db.bookDao()
    private val categoryDao = db.categoryDao()
    private val bookmarkDao = db.bookmarkDao()
    private val highlightDao = db.highlightDao()
    private val readingSessionDao = db.readingSessionDao()

    fun getAllBooks(): Flow<List<Book>> {
        return bookDao.getAllBooks().map { list ->
            val domainBooks = list.map { it.toDomain() }
            putCachedBooks(domainBooks)
            domainBooks
        }
    }

    suspend fun getInitialBooks(limit: Int = 20): List<Book> = withContext(Dispatchers.IO) {
        val domainBooks = bookDao.getInitialBooks(limit).map { it.toDomain() }
        putCachedBooks(domainBooks)
        domainBooks
    }

    fun getAllProgress(): Flow<Map<Long, ReadingProgress>> {
        return bookDao.getAllProgress().map { list ->
            list.associate {
                val domain = it.toDomain()
                putCachedProgress(domain)
                it.bookId to domain
            }
        }
    }

    suspend fun getBook(bookId: Long): Book? = withContext(Dispatchers.IO) {
        getCachedBook(bookId) ?: bookDao.getBookById(bookId)?.toDomain()?.also { putCachedBook(it) }
    }

    /**
     * 获取书籍并在缺失扩展元信息时自动从沙箱 EPUB 文件补齐并持久化保存
     */
    suspend fun ensureBookMetadata(bookId: Long): Book? = withContext(Dispatchers.IO) {
        val cached = getCachedBook(bookId)
        if (cached != null && (!cached.format.equals("epub", ignoreCase = true) || cached.illustrationsJson != null)) {
            return@withContext cached
        }

        val entity = bookDao.getBookById(bookId) ?: return@withContext null
        if (!entity.format.equals("epub", ignoreCase = true)) {
            val domain = entity.toDomain()
            putCachedBook(domain)
            return@withContext domain
        }

        // 仅在未执行过新版元数据与插图探针（illustrationsJson 为 null）时触发一次性回填
        val needsBackfill = entity.illustrationsJson == null

        if (needsBackfill) {
            try {
                EpubArchive.open(context, entity.fileUri).use { archive ->
                    val epubInfo = EpubParser.parseEpub(archive, bookId, entity.title)
                    val updated = entity.copy(
                        originalTitle = epubInfo.originalTitle ?: entity.originalTitle,
                        subtitle = epubInfo.subtitle ?: entity.subtitle,
                        illustrator = epubInfo.illustrator ?: entity.illustrator,
                        translator = epubInfo.translator ?: entity.translator,
                        publisher = epubInfo.publisher ?: entity.publisher,
                        publishDate = epubInfo.publishDate ?: entity.publishDate,
                        extent = epubInfo.extent ?: entity.extent,
                        publicationType = epubInfo.publicationType ?: entity.publicationType,
                        sourceUrl = epubInfo.sourceUrl ?: entity.sourceUrl,
                        isbn = epubInfo.isbn ?: entity.isbn,
                        language = epubInfo.language ?: entity.language,
                        subjects = epubInfo.subjects ?: entity.subjects,
                        rights = epubInfo.rights ?: entity.rights,
                        tocJson = if (epubInfo.tocTree.isNotEmpty()) Json.encodeToString(epubInfo.tocTree) else entity.tocJson,
                        illustrationsJson = Json.encodeToString(epubInfo.illustrations)
                    )
                    bookDao.updateBook(updated)
                    val domain = updated.toDomain()
                    putCachedBook(domain)
                    return@withContext domain
                }
            } catch (_: Exception) {
                // 标记已尝试过补齐，避免后续进入重复解压解析
                val fallback = entity.copy(illustrationsJson = "[]")
                bookDao.updateBook(fallback)
                val domain = fallback.toDomain()
                putCachedBook(domain)
                return@withContext domain
            }
        }
        val domain = entity.toDomain()
        putCachedBook(domain)
        domain
    }

    /**
     * 确保图书内容与元数据最新（原位修改自愈握手）
     * 1. 探针比对：若底层物理文件未被修改，直接返回当前 Book（结合 ensureBookMetadata 补齐）
     * 2. 若检测到原位修改：
     *    - 重新计算 fileHash 与 fileSize
     *    - 重新解析章节目录（TXT 重新扫章并更新 byteOffset，EPUB 重新解析 TOC/元数据）
     *    - 原子事务更新 chapters 表与 book 记录
     *    - 智能继承原有阅读进度（根据当前阅读的章节标题重定位）
     *    - 返回最新更新后的 Book 实体
     *
     * @param knownProbe 若调用方已预先探测物理文件，可直接传入以避免重复的文件 I/O 查询
     */
    suspend fun ensureFreshBook(
        bookId: Long,
        knownProbe: FileProbe? = null
    ): Book? = withContext(Dispatchers.IO) {
        val entity = bookDao.getBookById(bookId) ?: return@withContext null
        val probe = knownProbe ?: BookStorageHelper.probeFile(context, entity.fileUri)
            ?: return@withContext ensureBookMetadata(bookId)

        val isSizeChanged = probe.size != entity.fileSize
        val isMtimeChanged = probe.lastModified > 0L && entity.fileLastModified > 0L && probe.lastModified != entity.fileLastModified

        // 如果初次未记录 fileLastModified，但大小一致，且 lastModified 存在，则静默补齐时间戳
        if (!isSizeChanged && !isMtimeChanged && entity.fileLastModified == 0L && probe.lastModified > 0L) {
            bookDao.updateBook(entity.copy(fileLastModified = probe.lastModified))
            return@withContext ensureBookMetadata(bookId)
        }

        // 文件未发生变动，直接返回
        if (!isSizeChanged && !isMtimeChanged) {
            return@withContext ensureBookMetadata(bookId)
        }

        // ===== 探测到原位修改，触发自愈更新流程 =====
        val extension = entity.format.lowercase()
        val cleanTitle = entity.originalFileName.substringBeforeLast('.', entity.title)

        // 1. 重新计算内容指纹
        val newHash = runCatching {
            val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, entity.fileUri)
            if (sandboxFile != null) {
                calculateFastFingerprint(sandboxFile)
            } else {
                BookStorageHelper.openFileDescriptor(context, entity.fileUri).use {
                    calculateFastFingerprint(it)
                }
            }
        }.getOrNull() ?: entity.fileHash

        // 2. 重新解析图书内容与章节
        val parsed: ParsedBook? = runCatching {
            if (extension == "epub") {
                val pfd = BookStorageHelper.openFileDescriptor(context, entity.fileUri)
                EpubArchive.open(pfd).use { archive ->
                    val info = EpubParser.parseEpub(archive, bookId, cleanTitle)
                    ParsedBook(
                        title = info.title.ifEmpty { cleanTitle },
                        format = "epub",
                        charset = "UTF-8",
                        author = info.author,
                        description = info.description,
                        series = info.series,
                        seriesPosition = info.seriesPosition,
                        bookUuid = entity.bookUuid,
                        wordCount = info.wordCount,
                        chapters = info.chapters,
                        tocTree = info.tocTree,
                        illustrations = info.illustrations,
                        coverPath = info.coverPath,
                        originalTitle = info.originalTitle,
                        subtitle = info.subtitle,
                        illustrator = info.illustrator,
                        translator = info.translator,
                        publisher = info.publisher,
                        publishDate = info.publishDate,
                        extent = info.extent,
                        publicationType = info.publicationType,
                        sourceUrl = info.sourceUrl,
                        isbn = info.isbn,
                        language = info.language,
                        subjects = info.subjects,
                        rights = info.rights
                    )
                }
            } else {
                TxtParser.parseBook(
                    inputStreamProvider = { BookStorageHelper.openInputStream(context, entity.fileUri) },
                    fileSize = probe.size,
                    bookId = bookId,
                    fallbackTitle = cleanTitle
                )
            }
        }.getOrNull()

        if (parsed == null) {
            return@withContext ensureBookMetadata(bookId)
        }

        // 3. 读取旧阅读进度并尝试根据章节标题重映射
        val oldProgress = bookDao.getProgress(bookId)
        val oldChapters = bookDao.getChapters(bookId)
        val currentChapterTitle = oldProgress?.let { prog ->
            oldChapters.getOrNull(prog.resumeChapterIndex)?.title
        }

        val newChapterIndex = if (!currentChapterTitle.isNullOrBlank()) {
            val matchedIndex = parsed.chapters.indexOfFirst { it.title == currentChapterTitle }
            if (matchedIndex != -1) matchedIndex else oldProgress.resumeChapterIndex.coerceIn(0, (parsed.chapters.size - 1).coerceAtLeast(0))
        } else {
            oldProgress?.resumeChapterIndex?.coerceIn(0, (parsed.chapters.size - 1).coerceAtLeast(0)) ?: 0
        }

        // 4. 原子事务写回数据库
        db.withTransaction {
            // 清理旧章节
            bookDao.deleteChaptersByBookId(bookId)

            // 写入新章节
            val chaptersToInsert = parsed.chapters.mapIndexed { idx, ch ->
                ChapterEntity(
                    bookId = bookId,
                    index = idx,
                    title = ch.title,
                    startByteOffset = ch.startByteOffset,
                    byteLength = ch.byteLength,
                    resourcePath = ch.resourcePath
                )
            }
            bookDao.insertChapters(chaptersToInsert)

            // 更新阅读进度映射
            if (oldProgress != null) {
                bookDao.upsertProgress(
                    oldProgress.copy(
                        resumeChapterIndex = newChapterIndex,
                        resumeChapterProgress = if (newChapterIndex == oldProgress.resumeChapterIndex) oldProgress.resumeChapterProgress else 0f
                    )
                )
            }

            // 更新封面图片（若 EPUB 重新提取封面）
            var coverRelativePath = entity.coverPath
            if (extension == "epub" && parsed.coverPath != null) {
                runCatching {
                    val pfd = BookStorageHelper.openFileDescriptor(context, entity.fileUri)
                    EpubArchive.open(pfd).use { archive ->
                        val coversDir = File(context.filesDir, "covers").apply { if (!exists()) mkdirs() }
                        val coverFile = File(coversDir, "${entity.bookUuid}.jpg")
                        val extracted = EpubParser.extractCover(archive, parsed.coverPath, coverFile)
                        if (extracted && coverFile.exists() && coverFile.length() > 0) {
                            coverRelativePath = "covers/${entity.bookUuid}.jpg"
                        }
                    }
                }
            }

            // 更新图书实体
            val updatedEntity = entity.copy(
                fileHash = newHash,
                fileSize = probe.size,
                fileLastModified = probe.lastModified,
                totalChapters = parsed.chapters.size,
                wordCount = parsed.wordCount,
                coverPath = coverRelativePath,
                title = parsed.title.ifEmpty { entity.title },
                author = parsed.author ?: entity.author,
                description = parsed.description ?: entity.description,
                originalTitle = parsed.originalTitle ?: entity.originalTitle,
                subtitle = parsed.subtitle ?: entity.subtitle,
                illustrator = parsed.illustrator ?: entity.illustrator,
                translator = parsed.translator ?: entity.translator,
                publisher = parsed.publisher ?: entity.publisher,
                publishDate = parsed.publishDate ?: entity.publishDate,
                isbn = parsed.isbn ?: entity.isbn,
                language = parsed.language ?: entity.language,
                tocJson = if (parsed.tocTree.isNotEmpty()) Json.encodeToString(parsed.tocTree) else entity.tocJson,
                illustrationsJson = if (extension.equals("epub", ignoreCase = true)) Json.encodeToString(parsed.illustrations) else entity.illustrationsJson
            )
            bookDao.updateBook(updatedEntity)
        }

        chaptersMemoryCache.remove(bookId)
        progressMemoryCache.remove(bookId)
        bookDao.getBookById(bookId)?.toDomain()?.also { putCachedBook(it) }
    }

    /**
     * 存量图书批量物理探针巡检与原位自愈 (T1)
     *
     * 遍历全量书籍：
     * 1. 调用 BookStorageHelper.probeFile 极速读取物理文件大小与修改时间戳（耗时 < 0.1ms/书）。
     * 2. 若 probe == null，判定为底层物理文件缺失（记录为 missing，严禁静默删除书籍记录以保护用户阅读数据）。
     * 3. 若检测到大小或修改时间变动，将已知探针传入 ensureFreshBook 避免二次探针 I/O，原子重算指纹、重新扫章更新 chapters 表并重锚定阅读进度。
     * 4. 若物理文件未变动：
     *    - 初次未记录时间戳时，静默补齐 fileLastModified；
     *    - 仅在内存判断该书籍确系缺少扩展元信息时才触发按需补齐，消除无变动书籍的 N+1 次冗余 DB 查询。
     */
    suspend fun inspectAndHealAllBooks(): BookshelfInspectionResult = withContext(Dispatchers.IO) {
        val books = getAllBooks().first()
        var healedCount = 0
        val missingBookIds = mutableListOf<Long>()

        for (book in books) {
            val probe = BookStorageHelper.probeFile(context, book.fileUri)
            if (probe == null) {
                missingBookIds.add(book.id)
                continue
            }

            val isSizeChanged = probe.size != book.fileSize
            val isMtimeChanged = probe.lastModified > 0L && book.fileLastModified > 0L && probe.lastModified != book.fileLastModified

            if (isSizeChanged || isMtimeChanged) {
                val healedBook = ensureFreshBook(book.id, knownProbe = probe)
                if (healedBook != null && healedBook.fileSize == probe.size) {
                    healedCount++
                }
            } else {
                val isEpub = book.format.equals("epub", ignoreCase = true)
                val needsMetadataBackfill = isEpub && (
                    (book.publisher == null &&
                        book.originalTitle == null &&
                        book.illustrator == null &&
                        book.translator == null &&
                        book.isbn == null &&
                        book.sourceUrl == null &&
                        book.extent == null &&
                        book.subjects == null) ||
                        book.illustrationsJson == null
                )

                if (book.fileLastModified == 0L && probe.lastModified > 0L) {
                    bookDao.updateBook(BookEntity.fromDomain(book).copy(fileLastModified = probe.lastModified))
                }

                if (needsMetadataBackfill) {
                    ensureBookMetadata(book.id)
                }
            }
        }

        BookshelfInspectionResult(
            totalChecked = books.size,
            healedCount = healedCount,
            missingCount = missingBookIds.size,
            missingBookIds = missingBookIds
        )
    }

    suspend fun deleteBook(bookId: Long) = withContext(Dispatchers.IO) {
        val book = bookDao.getBookById(bookId)
        if (book != null) {
            val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, book.fileUri)
            if (sandboxFile != null && sandboxFile.exists()) {
                sandboxFile.delete()
            }
            if (book.coverPath != null) {
                val coverFile = File(context.filesDir, book.coverPath)
                if (coverFile.exists()) {
                    coverFile.delete()
                }
            }
            bookDao.deleteBook(bookId)
            evictCachedBook(bookId)
        }
    }

    suspend fun getChapters(bookId: Long): List<Chapter> = withContext(Dispatchers.IO) {
        getCachedChapters(bookId) ?: bookDao.getChapters(bookId).map { it.toDomain() }.also {
            putCachedChapters(bookId, it)
        }
    }


    /**
     * 为文件生成极速内容指纹（前64KB + 后64KB + 文件大小 MD5）
     * 耗时通常 < 1ms，保证重命名后依然能准确防重
     */
    fun calculateFastFingerprint(file: File): String {
        val md = MessageDigest.getInstance("MD5")
        val size = file.length()
        val sizeBytes = ByteBuffer.allocate(8).putLong(size).array()
        md.update(sizeBytes)
        val buffer = ByteArray(64 * 1024)
        file.inputStream().use { input ->
            val readFirst = input.read(buffer)
            if (readFirst > 0) {
                md.update(buffer, 0, readFirst)
            }
        }
        if (size > 128 * 1024) {
            file.inputStream().use { input ->
                input.skip(size - 64 * 1024)
                val readLast = input.read(buffer)
                if (readLast > 0) {
                    md.update(buffer, 0, readLast)
                }
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * 为原生 FileDescriptor 生成极速内容指纹（针对 SAF 零拷贝原位引用）
     */
    fun calculateFastFingerprint(pfd: ParcelFileDescriptor): String {
        val md = MessageDigest.getInstance("MD5")
        val size = pfd.statSize
        val sizeBytes = ByteBuffer.allocate(8).putLong(size).array()
        md.update(sizeBytes)
        val buffer = ByteArray(64 * 1024)
        val channel = FileInputStream(pfd.fileDescriptor).channel
        channel.position(0)
        val byteBuffer = ByteBuffer.wrap(buffer)
        val readFirst = channel.read(byteBuffer)
        if (readFirst > 0) {
            md.update(buffer, 0, readFirst)
        }
        if (size > 128 * 1024) {
            channel.position(size - 64 * 1024)
            byteBuffer.clear()
            val readLast = channel.read(byteBuffer)
            if (readLast > 0) {
                md.update(buffer, 0, readLast)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    suspend fun importBook(
        uri: Uri,
        displayName: String,
        categoryName: String? = null,
        sourceUri: String? = null,
        isReference: Boolean = true
    ): Long = withContext(Dispatchers.IO) {
        val effectiveSourceUri = sourceUri ?: uri.toString()

        // 1. 优先通过 sourceUri 进行精准命中
        val existingBySource = bookDao.getBookBySourceUri(effectiveSourceUri)
        if (existingBySource != null) {
            if (!categoryName.isNullOrBlank()) {
                val category = getOrCreateCategory(categoryName)
                categoryDao.insertBookCategoryCrossRef(BookCategoryCrossRef(bookId = existingBySource.id, categoryId = category.id))
            }
            return@withContext existingBySource.id
        }

        val extension = displayName.substringAfterLast('.', "").lowercase()
        val cleanTitle = displayName.substringBeforeLast('.')

        if (isReference) {
            // ===== 原位引用模式（零拷贝：不复制源文件） =====
            val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                ?: error("Failed to open FileDescriptor for $uri")
            val fileSize = pfd.statSize
            require(fileSize > 0) { "Imported file is empty" }

            val hash = pfd.use { calculateFastFingerprint(it) }

            // 落库前二次幂等防重：按 (originalFileName, fileSize) 或 fileHash 查找
            val existingByFile = bookDao.getBookByOriginalFile(displayName, fileSize)
                ?: bookDao.getBookByHash(hash)
            if (existingByFile != null) {
                // 路径变动自愈：若内容 Hash 相同但路径不同，就地更新指针，保留所有进度与关联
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
                }
                if (!categoryName.isNullOrBlank()) {
                    val category = getOrCreateCategory(categoryName)
                    categoryDao.insertBookCategoryCrossRef(BookCategoryCrossRef(bookId = existingByFile.id, categoryId = category.id))
                }
                return@withContext existingByFile.id
            }

            val tempUuid = java.util.UUID.randomUUID().toString()
            var coverRelativePath: String? = null
            val parsed: ParsedBook
            val finalBookUuid: String

            if (extension.equals("epub", ignoreCase = true)) {
                val pfdForParse = context.contentResolver.openFileDescriptor(uri, "r")!!
                EpubArchive.open(pfdForParse).use { archive ->
                    val info = EpubParser.parseEpub(archive, 0L, cleanTitle)
                    val rawUuid = info.bookUuid?.ifBlank { null } ?: tempUuid
                    val existingByUuid = bookDao.getBookByUuid(rawUuid)
                    finalBookUuid = if (existingByUuid != null) {
                        "${rawUuid}_${java.util.UUID.randomUUID().toString().take(8)}"
                    } else {
                        rawUuid
                    }

                    if (info.coverPath != null) {
                        val coversDir = File(context.filesDir, "covers").apply { if (!exists()) mkdirs() }
                        val coverFile = File(coversDir, "$finalBookUuid.jpg")
                        val extracted = EpubParser.extractCover(archive, info.coverPath, coverFile)
                        if (extracted && coverFile.exists() && coverFile.length() > 0) {
                            coverRelativePath = "covers/$finalBookUuid.jpg"
                        }
                    }

                    parsed = ParsedBook(
                        title = info.title.ifEmpty { cleanTitle },
                        format = "epub",
                        charset = "UTF-8",
                        author = info.author,
                        description = info.description,
                        series = info.series,
                        seriesPosition = info.seriesPosition,
                        bookUuid = finalBookUuid,
                        wordCount = info.wordCount,
                        chapters = info.chapters,
                        tocTree = info.tocTree,
                        illustrations = info.illustrations,
                        coverPath = info.coverPath,
                        originalTitle = info.originalTitle,
                        subtitle = info.subtitle,
                        illustrator = info.illustrator,
                        translator = info.translator,
                        publisher = info.publisher,
                        publishDate = info.publishDate,
                        extent = info.extent,
                        publicationType = info.publicationType,
                        sourceUrl = info.sourceUrl,
                        isbn = info.isbn,
                        language = info.language,
                        subjects = info.subjects,
                        rights = info.rights
                    )
                }
            } else {
                parsed = TxtParser.parseBook(
                    inputStreamProvider = { context.contentResolver.openInputStream(uri)!! },
                    fileSize = fileSize,
                    bookId = 0L,
                    fallbackTitle = cleanTitle
                )
                val rawUuid = parsed.bookUuid?.ifBlank { null } ?: tempUuid
                val existingByUuid = bookDao.getBookByUuid(rawUuid)
                finalBookUuid = if (existingByUuid != null) {
                    "${rawUuid}_${java.util.UUID.randomUUID().toString().take(8)}"
                } else {
                    rawUuid
                }
            }

            return@withContext db.withTransaction {
                val bookEntity = BookEntity(
                    bookUuid = finalBookUuid,
                    title = parsed.title,
                    originalFileName = displayName,
                    sourceUri = effectiveSourceUri,
                    fileHash = hash,
                    fileUri = effectiveSourceUri, // 存入外部 SAF URI，原地读取
                    fileSize = fileSize,
                    format = parsed.format,
                    charset = parsed.charset,
                    totalChapters = parsed.chapters.size,
                    author = parsed.author,
                    description = parsed.description,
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
                    fileLastModified = BookStorageHelper.probeFile(context, effectiveSourceUri)?.lastModified ?: 0L,
                    tocJson = if (parsed.tocTree.isNotEmpty()) Json.encodeToString(parsed.tocTree) else null,
                    illustrationsJson = if (extension.equals("epub", ignoreCase = true)) Json.encodeToString(parsed.illustrations) else null
                )
                val bookId = bookDao.insertBook(bookEntity)

                val chaptersToInsert = parsed.chapters.mapIndexed { idx, ch ->
                    ChapterEntity(
                        bookId = bookId,
                        index = idx,
                        title = ch.title,
                        startByteOffset = ch.startByteOffset,
                        byteLength = ch.byteLength,
                        resourcePath = ch.resourcePath
                    )
                }
                bookDao.insertChapters(chaptersToInsert)

                // 初始阅读进度
                bookDao.upsertProgress(
                    ReadingProgressEntity(
                        bookId = bookId,
                        resumeChapterIndex = 0,
                        resumeCharOffset = 0,
                        resumeProgressPercent = 0f
                    )
                )

                if (!categoryName.isNullOrBlank()) {
                    val category = getOrCreateCategory(categoryName)
                    categoryDao.insertBookCategoryCrossRef(BookCategoryCrossRef(bookId = bookId, categoryId = category.id))
                }

                bookId
            }
        }

        // ===== 沙盒副本模式（复制源文件至 App 私有存储） =====
        val booksDir = File(context.filesDir, "books").apply { if (!exists()) mkdirs() }
        val targetFile = File(booksDir, "${UUID.randomUUID()}.$extension")

        try {
            // 复制到内部受控私有目录，确保持久可访问
            val rawInput = if (uri.scheme == "file") {
                FileInputStream(File(requireNotNull(uri.path)))
            } else {
                context.contentResolver.openInputStream(uri)!!
            }
            rawInput.use { input ->
                FileOutputStream(targetFile).use { output ->
                    input.copyTo(output)
                }
            }

            val fileSize = targetFile.length()
            require(fileSize > 0) { "Imported file is empty" }

            val hash = calculateFastFingerprint(targetFile)

            // 2. 落库前二次幂等防重：按 (originalFileName, fileSize) 或 fileHash 查找
            val existingByFile = bookDao.getBookByOriginalFile(displayName, fileSize)
                ?: bookDao.getBookByHash(hash)
            if (existingByFile != null) {
                targetFile.delete()
                if (!categoryName.isNullOrBlank()) {
                    val category = getOrCreateCategory(categoryName)
                    categoryDao.insertBookCategoryCrossRef(BookCategoryCrossRef(bookId = existingByFile.id, categoryId = category.id))
                }
                return@withContext existingByFile.id
            }

            val tempUuid = java.util.UUID.randomUUID().toString()
            val parser = BookParserRegistry.getParser(extension)

            val parsed = parser.parseBook(targetFile, 0L, cleanTitle)
            val rawUuid = parsed.bookUuid?.ifBlank { null } ?: tempUuid
            val existingByUuid = bookDao.getBookByUuid(rawUuid)
            val finalBookUuid = if (existingByUuid != null) {
                "${rawUuid}_${java.util.UUID.randomUUID().toString().take(8)}"
            } else {
                rawUuid
            }

            var coverRelativePath: String? = null
            // 若为 EPUB 格式，提取封面到应用私有目录 covers/{finalBookUuid}.jpg
            if (extension.equals("epub", ignoreCase = true)) {
                val coversDir = File(context.filesDir, "covers").apply { if (!exists()) mkdirs() }
                val coverFile = File(coversDir, "$finalBookUuid.jpg")
                val extracted = EpubParser.extractCover(targetFile, parsed.coverPath, coverFile)
                if (extracted && coverFile.exists() && coverFile.length() > 0) {
                    coverRelativePath = "covers/$finalBookUuid.jpg"
                }
            }

            return@withContext db.withTransaction {
            val bookEntity = BookEntity(
                bookUuid = finalBookUuid,
                title = parsed.title,
                originalFileName = displayName,
                sourceUri = effectiveSourceUri,
                fileHash = hash,
                fileUri = targetFile.absolutePath,
                fileSize = fileSize,
                format = parsed.format,
                charset = parsed.charset,
                totalChapters = parsed.chapters.size,
                author = parsed.author,
                description = parsed.description,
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
                fileLastModified = targetFile.lastModified(),
                tocJson = if (parsed.tocTree.isNotEmpty()) Json.encodeToString(parsed.tocTree) else null,
                illustrationsJson = if (extension.equals("epub", ignoreCase = true)) Json.encodeToString(parsed.illustrations) else null
            )
            val bookId = bookDao.insertBook(bookEntity)

            val chaptersToInsert = parsed.chapters.mapIndexed { idx, ch ->
                ChapterEntity(
                    bookId = bookId,
                    index = idx,
                    title = ch.title,
                    startByteOffset = ch.startByteOffset,
                    byteLength = ch.byteLength,
                    resourcePath = ch.resourcePath
                )
            }
            bookDao.insertChapters(chaptersToInsert)

            // 初始阅读进度
            bookDao.upsertProgress(
                ReadingProgressEntity(
                    bookId = bookId,
                    resumeChapterIndex = 0,
                    resumeCharOffset = 0,
                    resumeProgressPercent = 0f
                )
            )

            // 若指定了初始分类，自动建立关联
            if (!categoryName.isNullOrBlank()) {
                val category = getOrCreateCategory(categoryName)
                categoryDao.insertBookCategoryCrossRef(BookCategoryCrossRef(bookId = bookId, categoryId = category.id))
            }

            bookId
        }
        } catch (e: Throwable) {
            if (targetFile.exists()) {
                targetFile.delete()
            }
            throw e
        }
    }

    suspend fun importBooks(
        items: List<Pair<Uri, String>>,
        categoryName: String? = null,
        isReference: Boolean = true
    ): List<Long> = withContext(Dispatchers.IO) {
        val importedIds = mutableListOf<Long>()
        for ((uri, fileName) in items) {
            val bookId = importBook(uri, fileName, categoryName, uri.toString(), isReference)
            importedIds.add(bookId)
        }
        importedIds
    }

    suspend fun importBooksWithCategories(
        items: List<Pair<Uri, String>>,
        categoryIds: List<Long>,
        isReference: Boolean = true
    ): List<Long> = withContext(Dispatchers.IO) {
        val importedIds = mutableListOf<Long>()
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

    suspend fun scanCandidateFiles(
        settings: BookManagementSettings,
        onProgress: ((scannedCount: Int, currentDir: String) -> Unit)? = null
    ): List<ScannedFile> = withContext(Dispatchers.IO) {
        val scanner = BookScanner(context)
        scanner.scan(settings, onProgress)
    }

    suspend fun getExistingBookFingerprints(): ExistingBookFingerprints = withContext(Dispatchers.IO) {
        val existingBooks = bookDao.getAllBooks().first()
        val sourceUris = existingBooks.mapNotNull { it.sourceUri }.toSet()
        val fileNamesAndSizes = existingBooks.map { it.originalFileName to it.fileSize }.toSet()
        val titlesAndSizes = existingBooks.map { it.title.lowercase().trim() to it.fileSize }.toSet()
        val hashes = existingBooks.mapNotNull { it.fileHash }.toSet()
        ExistingBookFingerprints(
            sourceUris = sourceUris,
            fileNamesAndSizes = fileNamesAndSizes,
            titlesAndSizes = titlesAndSizes,
            hashes = hashes
        )
    }

    suspend fun scanAndImport(settings: BookManagementSettings): Int = withContext(Dispatchers.IO) {
        val scanner = BookScanner(context)
        val scannedFiles = scanner.scan(settings)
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

    suspend fun getOrExtractCoverFile(bookId: Long): File? = withContext(Dispatchers.IO) {
        val book = bookDao.getBookById(bookId) ?: return@withContext null
        if (book.coverPath == "") return@withContext null

        val targetRelative = if (!book.coverPath.isNullOrEmpty()) {
            book.coverPath
        } else {
            "covers/${book.bookUuid}.jpg"
        }
        val coverFile = File(context.filesDir, targetRelative)
        if (coverFile.exists() && coverFile.length() > 0) return@withContext coverFile

        if (book.format.equals("epub", ignoreCase = true)) {
            coverFile.parentFile?.mkdirs()
            EpubArchive.open(context, book.fileUri).use { archive ->
                val success = EpubParser.extractCover(archive, coverFile)
                if (success && coverFile.exists() && coverFile.length() > 0) {
                    if (book.coverPath != targetRelative) {
                        bookDao.updateCoverPath(book.id, targetRelative)
                    }
                    return@withContext coverFile
                } else {
                    if (book.coverPath == null) {
                        bookDao.updateCoverPath(book.id, "")
                    }
                }
            }
        }
        null
    }

    suspend fun loadCoverBitmap(bookId: Long, reqWidth: Int, reqHeight: Int): Bitmap? = withContext(Dispatchers.IO) {
        val file = getOrExtractCoverFile(bookId) ?: return@withContext null
        CoverBitmapDecoder.decodeSampled(file, reqWidth, reqHeight)
    }

    suspend fun loadChapterBlocks(bookId: Long, chapterIndex: Int): List<ReaderBlock> = withContext(Dispatchers.IO) {
        val book = bookDao.getBookById(bookId) ?: error("Book $bookId not found")
        val chapter = bookDao.getChapter(bookId, chapterIndex) ?: error("Chapter $chapterIndex for book $bookId not found")

        val parser = BookParserRegistry.getParser(book.format)
        parser.loadChapterBlocks(context, book.toDomain(), chapter.toDomain())
    }

    suspend fun getChapterSnippet(bookId: Long, chapterIndex: Int, maxLength: Int = 50): String = withContext(Dispatchers.IO) {
        val book = bookDao.getBookById(bookId) ?: return@withContext ""
        val chapter = bookDao.getChapter(bookId, chapterIndex)?.toDomain() ?: return@withContext ""

        if (book.format.equals("epub", ignoreCase = true)) {
            val paths = chapter.resourcePaths.ifEmpty { listOfNotNull(chapter.primaryResourcePath ?: chapter.resourcePath) }
            if (paths.isEmpty()) return@withContext ""
            EpubArchive.open(context, book.fileUri).use { archive ->
                for (path in paths) {
                    val entryName = path.substringBefore('#')
                    if (!archive.hasEntry(entryName)) continue
                    val html = archive.readText(entryName)
                    val text = Jsoup.parse(html).body()?.text() ?: ""
                    val cleanText = text.trim()
                    if (cleanText.isNotEmpty()) {
                        return@withContext cleanText.take(maxLength)
                    }
                }
            }
            ""
        } else {
            val blocks = loadChapterBlocks(bookId, chapterIndex)
            blocks.filterIsInstance<ReaderBlock.Text>().firstOrNull()?.content?.take(maxLength)?.toString() ?: ""
        }
    }

    fun observeProgress(bookId: Long): Flow<ReadingProgress?> {
        return bookDao.observeProgress(bookId).map {
            it?.toDomain()?.also { domain -> putCachedProgress(domain) }
        }
    }

    suspend fun getProgress(bookId: Long): ReadingProgress? = withContext(Dispatchers.IO) {
        getCachedProgress(bookId) ?: bookDao.getProgress(bookId)?.toDomain()?.also { putCachedProgress(it) }
    }

    fun observeReadingHistory(): Flow<List<ReadingHistoryEntry>> {
        return readingSessionDao.observeHistory().map { list -> list.map { it.toDomain() } }
    }

    suspend fun getAllReadingSessions(): List<ReadingSession> = withContext(Dispatchers.IO) {
        readingSessionDao.getAllSessions().map { it.toDomain() }
    }

    suspend fun insertReadingSessions(sessions: List<ReadingSession>) = withContext(Dispatchers.IO) {
        if (sessions.isEmpty()) return@withContext
        db.withTransaction {
            readingSessionDao.insertSessions(sessions.map { ReadingSessionEntity.fromDomain(it) })
            sessions.groupBy { it.bookId }.forEach { (bookId, list) ->
                val maxEnd = list.maxOf { it.endedAt }
                val currentBook = bookDao.getBookById(bookId)
                if (currentBook != null && maxEnd > currentBook.lastReadAt) {
                    bookDao.updateLastRead(bookId, maxEnd)
                }
            }
        }
    }

    suspend fun recordReadingSession(session: ReadingSession) = withContext(Dispatchers.IO) {
        db.withTransaction {
            readingSessionDao.insertSession(ReadingSessionEntity.fromDomain(session))
            bookDao.updateLastRead(session.bookId, session.endedAt)
        }
    }

    suspend fun saveProgress(
        progress: ReadingProgress,
        readAt: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        putCachedProgress(progress)
        db.withTransaction {
            bookDao.upsertProgress(ReadingProgressEntity.fromDomain(progress))
            bookDao.updateLastRead(progress.bookId, readAt)
        }
    }

    /**
     * 仅重置阅读位置与已读位置，不触碰 `lastReadAt` 与阅读历史。
     */
    suspend fun resetProgress(bookId: Long) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val resetEntity = ReadingProgressEntity(
            bookId = bookId,
            resumeChapterIndex = 0,
            resumeCharOffset = 0,
            resumeChapterProgress = 0f,
            resumeProgressPercent = 0f,
            readChapterIndex = 0,
            readCharOffset = 0,
            readChapterProgress = 0f,
            readProgressPercent = 0f,
            updatedAt = now
        )
        putCachedProgress(resetEntity.toDomain())
        bookDao.upsertProgress(resetEntity)
    }

    // --- 分类相关 ---

    fun getBookshelfBuiltInCounts(): Flow<BookshelfBuiltInCounts> {
        return bookDao.observeBookshelfBuiltInCounts()
    }

    fun getCategoryBookCounts(): Flow<List<CategoryBookCount>> {
        return categoryDao.observeCategoryBookCounts()
    }

    fun getAllCategories(): Flow<List<Category>> {
        return categoryDao.getAllCategories().map { list -> list.map { it.toDomain() } }
    }

    fun getAllBookCategoryCrossRefs(): Flow<List<BookCategoryCrossRef>> {
        return categoryDao.getAllBookCategoryCrossRefs()
    }

    suspend fun getOrCreateCategory(name: String, order: Int = 0): CategoryEntity = withContext(Dispatchers.IO) {
        val trimmed = name.trim()
        val existing = categoryDao.getCategoryByName(trimmed)
        if (existing != null) {
            existing
        } else {
            val id = categoryDao.insertCategory(CategoryEntity(name = trimmed, displayOrder = order))
            categoryDao.getCategoryById(id) ?: CategoryEntity(id = id, name = trimmed, displayOrder = order)
        }
    }

    suspend fun addCategory(name: String, order: Int = 0): Long = withContext(Dispatchers.IO) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Category name must not be empty" }
        categoryDao.insertCategory(CategoryEntity(name = trimmed, displayOrder = order))
    }

    suspend fun updateCategory(category: Category): Int = withContext(Dispatchers.IO) {
        categoryDao.updateCategory(CategoryEntity.fromDomain(category))
    }

    suspend fun deleteCategory(categoryId: Long): Int = withContext(Dispatchers.IO) {
        categoryDao.deleteCategory(categoryId)
    }

    suspend fun deleteCategoryByName(name: String): Int = withContext(Dispatchers.IO) {
        categoryDao.deleteCategoryByName(name.trim())
    }

    suspend fun renameCategory(oldName: String, newName: String) = withContext(Dispatchers.IO) {
        val trimmedOld = oldName.trim()
        val trimmedNew = newName.trim()
        if (trimmedOld.isEmpty() || trimmedNew.isEmpty() || trimmedOld == trimmedNew) return@withContext
        val existing = categoryDao.getCategoryByName(trimmedOld)
        if (existing != null) {
            categoryDao.updateCategory(existing.copy(name = trimmedNew))
        }
    }

    suspend fun setBookCategories(bookId: Long, categoryIds: List<Long>) = withContext(Dispatchers.IO) {
        categoryDao.deleteCategoriesForBook(bookId)
        val refs = categoryIds.map { BookCategoryCrossRef(bookId = bookId, categoryId = it) }
        if (refs.isNotEmpty()) {
            categoryDao.insertBookCategoryCrossRefs(refs)
        }
    }

    suspend fun addBookToCategory(bookId: Long, categoryId: Long) = withContext(Dispatchers.IO) {
        categoryDao.insertBookCategoryCrossRef(BookCategoryCrossRef(bookId = bookId, categoryId = categoryId))
    }

    suspend fun removeBookFromCategory(bookId: Long, categoryId: Long) = withContext(Dispatchers.IO) {
        categoryDao.deleteBookCategoryCrossRef(bookId, categoryId)
    }

    fun getCategoriesForBook(bookId: Long): Flow<List<Category>> {
        return categoryDao.getCategoriesForBook(bookId).map { list -> list.map { it.toDomain() } }
    }

    fun getBooksForCategory(categoryId: Long): Flow<List<Book>> {
        return categoryDao.getBooksForCategory(categoryId).map { list -> list.map { it.toDomain() } }
    }

    suspend fun syncCategoriesFromDataStore(categoryNames: List<String>) = withContext(Dispatchers.IO) {
        val existingCategories = categoryDao.getAllCategories().first()
        val nameSet = categoryNames.map { it.trim() }.filter { it.isNotEmpty() }.toSet()

        // 清理数据库中已被移除的分类（外键自动级联删除 cross refs）
        existingCategories.forEach { entity ->
            if (entity.name !in nameSet) {
                categoryDao.deleteCategory(entity.id)
            }
        }

        // 新增未存在的分类或更新排序
        categoryNames.forEachIndexed { index, name ->
            val trimmed = name.trim()
            if (trimmed.isNotEmpty()) {
                val existing = categoryDao.getCategoryByName(trimmed)
                if (existing == null) {
                    categoryDao.insertCategory(CategoryEntity(name = trimmed, displayOrder = index))
                } else if (existing.displayOrder != index) {
                    categoryDao.updateCategory(existing.copy(displayOrder = index))
                }
            }
        }
    }

    // --- 书签相关 ---

    suspend fun getAllBookmarks(): List<Bookmark> = withContext(Dispatchers.IO) {
        bookmarkDao.getAllBookmarks().map { it.toDomain() }
    }

    suspend fun insertBookmarks(bookmarks: List<Bookmark>) = withContext(Dispatchers.IO) {
        if (bookmarks.isEmpty()) return@withContext
        bookmarkDao.insertBookmarks(bookmarks.map { BookmarkEntity.fromDomain(it) })
    }

    fun getBookmarks(bookId: Long): Flow<List<Bookmark>> {
        return bookmarkDao.getBookmarksForBook(bookId).map { list -> list.map { it.toDomain() } }
    }

    suspend fun getBookmarkCount(bookId: Long): Int = withContext(Dispatchers.IO) {
        bookmarkDao.getBookmarkCountForBook(bookId)
    }

    suspend fun addBookmark(bookmark: Bookmark): Long = withContext(Dispatchers.IO) {
        bookmarkDao.insertBookmark(BookmarkEntity.fromDomain(bookmark))
    }

    suspend fun deleteBookmark(id: Long): Int = withContext(Dispatchers.IO) {
        bookmarkDao.deleteBookmark(id)
    }

    // --- 高亮划线与笔记相关 ---

    suspend fun getAllHighlights(): List<Highlight> = withContext(Dispatchers.IO) {
        highlightDao.getAllHighlights().map { it.toDomain() }
    }

    suspend fun insertHighlights(highlights: List<Highlight>) = withContext(Dispatchers.IO) {
        if (highlights.isEmpty()) return@withContext
        highlightDao.insertHighlights(highlights.map { HighlightEntity.fromDomain(it) })
    }

    fun getHighlights(bookId: Long): Flow<List<Highlight>> {
        return highlightDao.getHighlightsForBook(bookId).map { list -> list.map { it.toDomain() } }
    }

    suspend fun getHighlightCount(bookId: Long): Int = withContext(Dispatchers.IO) {
        highlightDao.getHighlightCountForBook(bookId)
    }

    fun getHighlightsForChapter(bookId: Long, chapterIndex: Int): Flow<List<Highlight>> {
        return highlightDao.getHighlightsForChapter(bookId, chapterIndex).map { list -> list.map { it.toDomain() } }
    }

    suspend fun addHighlight(highlight: Highlight): Long = withContext(Dispatchers.IO) {
        highlightDao.insertHighlight(HighlightEntity.fromDomain(highlight))
    }

    suspend fun deleteHighlight(id: Long): Int = withContext(Dispatchers.IO) {
        highlightDao.deleteHighlight(id)
    }

    // --- 云同步书籍文件与元数据入库 ---

    fun openBookInputStream(book: Book) = BookStorageHelper.openInputStream(context, book.fileUri)

    suspend fun updateBookFromSyncManifest(
        bookId: Long,
        manifest: SyncBookManifestRecord,
        syncedCoverRelativePath: String? = null
    ) = withContext(Dispatchers.IO) {
        val existing = bookDao.getBookById(bookId) ?: return@withContext
        val updated = existing.copy(
            title = manifest.title.ifBlank { existing.title },
            author = manifest.author ?: existing.author,
            description = manifest.description ?: existing.description,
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
        putCachedBook(updated.toDomain())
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

    // --- EPUB 归档管理 ---

    fun openEpubArchive(fileUri: String): EpubArchive? {
        return runCatching { EpubArchive.open(context, fileUri) }.getOrNull()
    }
}

