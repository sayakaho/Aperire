package com.dollchestra.aperire.data.repository

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.entity.BookManifestEntity
import com.dollchestra.aperire.data.db.entity.ChapterEntity
import com.dollchestra.aperire.data.parser.ParsedBook
import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.data.parser.epub.EpubParser
import com.dollchestra.aperire.data.parser.txt.TxtParser
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.data.storage.FileProbe
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.BookshelfInspectionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 存量图书物理探针巡检、外部原位修改自愈与扩展元数据回填器。
 *
 * 职责与业务边界：
 * - 负责纳秒级探针巡检已入库图书的物理文件实时状态，识别外部物理文件缺失（严格禁止静默删书以保护读者记录）；
 * - 负责当外部文件大小或修改时间变动时执行原位自愈重构（重新分章、重算指纹并根据旧章节名智能重锚定阅读进度）；
 * - 负责对缺少插图清单或出版元信息的存量 EPUB 书籍执行按需轻量回填；
 * - 明确不负责新书导入与目录自动扫描（独立归属于 [BookIngestionPipeline]）；
 * - 明确不负责阅读器的日常阅读进度持久化（独立归属于 [BookRepository]）。
 *
 * 生命周期与托管约束：
 * - 进程级单例，由 [RepositoryProvider] 延迟双检锁全局托管，生命周期贯穿 Application [Context]。
 *
 * 并发与线程安全模型：
 * - 内部自愈重写全链路使用 Room `db.withTransaction` 保证跨表原子一致性，全量流程调度在 `Dispatchers.IO` 上执行，具备强线程安全性。
 */
class BookIntegrityHealer(
    private val context: Context,
    private val bookRepository: BookRepository
) {
    private companion object {
        const val TAG = "BookIntegrityHealer"
    }

    private val db = AppDatabase.getInstance(context)
    private val bookDao = db.bookDao()

    /**
     * 获取指定图书，并在其缺少扩展元信息时自动从物理文件中按需补齐并写回数据库。
     * 仅当图书为 EPUB 格式且清单中的插图或扩展描述未持久化时触发文件重读。
     */
    suspend fun ensureBookMetadata(bookId: Long): Book? = withContext(Dispatchers.IO) {
        if (bookRepository.isFullyLoaded(bookId)) {
            val cached = bookRepository.getCachedBook(bookId)
            if (cached != null) {
                return@withContext cached
            }
        }

        val entity = bookDao.getBookById(bookId) ?: return@withContext null
        val manifest = bookDao.getManifest(bookId)

        if (!entity.format.equals("epub", ignoreCase = true) || manifest != null) {
            val domain = entity.toDomain(manifest)
            bookRepository.putCachedBook(domain)
            if (manifest != null) {
                bookRepository.markFullyLoaded(bookId)
            }
            return@withContext domain
        }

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
                    rights = epubInfo.rights ?: entity.rights
                )
                bookDao.updateBook(updated)

                val updatedManifest = BookManifestEntity(
                    bookId = bookId,
                    description = epubInfo.description,
                    tocJson = if (epubInfo.tocTree.isNotEmpty()) Json.encodeToString(epubInfo.tocTree) else null,
                    illustrationsJson = if (epubInfo.illustrations.isNotEmpty()) Json.encodeToString(epubInfo.illustrations) else null
                )
                bookDao.upsertManifest(updatedManifest)

                val domain = updated.toDomain(updatedManifest)
                bookRepository.putCachedBook(domain)
                bookRepository.markFullyLoaded(bookId)
                return@withContext domain
            }
        } catch (e: Exception) {
            Log.w(TAG, "EPUB metadata backfill failed for book $bookId (${entity.fileUri}); will retry on next open", e)
            val domain = entity.toDomain(manifest)
            bookRepository.putCachedBook(domain)
            domain
        }
    }

    /**
     * 确保图书内容与元数据最新（原位修改自愈握手协议）。
     *
     * 执行流程：
     * 1. 探针比对：对比物理文件当前大小与修改时间戳；若均未改变，直接委托 [ensureBookMetadata] 返回。
     * 2. 原位重算：文件变更时重新计算文件极速内容指纹，全量重新解析章节目录结构与字节偏移。
     * 3. 智能进度重锚定：提取旧阅读进度的章节标题，在新目录中按标题检索重映射，尽可能无缝保留阅读位置。
     * 4. 事务回写：在单一数据库事务内原子替换旧章节、刷新阅读进度、重置封面（若有）并更新书籍主表。
     * 5. 缓存驱逐：同步淘汰进程内过期的章节与进度热缓存，换入自愈后的最新领域实体。
     */
    suspend fun ensureFreshBook(
        bookId: Long,
        knownProbe: FileProbe? = null
    ): Book? = withContext(Dispatchers.IO) {
        val entity = bookDao.getBookById(bookId) ?: return@withContext null
        val probe = knownProbe ?: BookStorageHelper.probeFile(context, entity.fileUri)
            ?: return@withContext ensureBookMetadata(bookId)

        val isSizeChanged = probe.size != entity.fileSize
        val isMtimeChanged = probe.lastModified > 0L &&
            entity.fileLastModified > 0L &&
            probe.lastModified != entity.fileLastModified

        if (!isSizeChanged && !isMtimeChanged) {
            return@withContext ensureBookMetadata(bookId)
        }

        val extension = entity.format.lowercase()
        val cleanTitle = entity.originalFileName.substringBeforeLast('.', entity.title)

        val newHash = runCatching {
            BookStorageHelper.calculateFastFingerprint(context, entity.fileUri)
        }.onFailure {
            Log.w(TAG, "Fingerprint recompute failed for book $bookId (${entity.fileUri})", it)
        }.getOrNull() ?: entity.fileHash

        var extractedCoverRelativePath: String? = entity.coverPath
        val parsed: ParsedBook? = runCatching {
            if (extension == "epub") {
                val pfd = BookStorageHelper.openFileDescriptor(context, entity.fileUri)
                EpubArchive.open(pfd).use { archive ->
                    val epubParsed = EpubParser.parseEpub(archive, bookId, cleanTitle).copy(bookUuid = entity.bookUuid)
                    if (epubParsed.coverPath != null) {
                        runCatching {
                            val coversDir = File(context.filesDir, BookIngestionPipeline.COVERS_DIR).apply { if (!exists()) mkdirs() }
                            val coverFile = File(coversDir, "${entity.bookUuid}.${BookIngestionPipeline.COVER_IMAGE_EXTENSION}")
                            val extracted = EpubParser.extractCover(archive, epubParsed.coverPath, coverFile)
                            if (extracted && coverFile.exists() && coverFile.length() > 0) {
                                extractedCoverRelativePath = "${BookIngestionPipeline.COVERS_DIR}/${entity.bookUuid}.${BookIngestionPipeline.COVER_IMAGE_EXTENSION}"
                            }
                        }
                    }
                    epubParsed
                }
            } else {
                TxtParser.parseBook(
                    inputStreamProvider = { BookStorageHelper.openInputStream(context, entity.fileUri) },
                    fileSize = probe.size,
                    bookId = bookId,
                    fallbackTitle = cleanTitle
                )
            }
        }.onFailure {
            Log.e(TAG, "Content re-parse failed for changed book $bookId (${entity.fileUri})", it)
        }.getOrNull()

        if (parsed == null) {
            return@withContext ensureBookMetadata(bookId)
        }

        val oldProgress = bookDao.getProgress(bookId)
        val oldChapters = bookDao.getChapters(bookId)
        val currentChapterTitle = oldProgress?.let { prog ->
            oldChapters.getOrNull(prog.resumeChapterIndex)?.title
        }

        val newChapterIndex = if (!currentChapterTitle.isNullOrBlank()) {
            val matchedIndex = parsed.chapters.indexOfFirst { it.title == currentChapterTitle }
            if (matchedIndex != -1) {
                matchedIndex
            } else {
                oldProgress.resumeChapterIndex.coerceIn(0, (parsed.chapters.size - 1).coerceAtLeast(0))
            }
        } else {
            oldProgress?.resumeChapterIndex?.coerceIn(0, (parsed.chapters.size - 1).coerceAtLeast(0)) ?: 0
        }

        val (finalEntity, finalManifest) = db.withTransaction {
            bookDao.deleteChaptersByBookId(bookId)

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

            val updatedEntity = entity.copy(
                fileHash = newHash,
                fileSize = probe.size,
                fileLastModified = probe.lastModified,
                totalChapters = parsed.chapters.size,
                wordCount = parsed.wordCount,
                coverPath = extractedCoverRelativePath,
                title = parsed.title.ifEmpty { entity.title },
                author = parsed.author ?: entity.author,
                series = parsed.series ?: entity.series,
                seriesPosition = parsed.seriesPosition ?: entity.seriesPosition,
                originalTitle = parsed.originalTitle ?: entity.originalTitle,
                subtitle = parsed.subtitle ?: entity.subtitle,
                illustrator = parsed.illustrator ?: entity.illustrator,
                translator = parsed.translator ?: entity.translator,
                publisher = parsed.publisher ?: entity.publisher,
                publishDate = parsed.publishDate ?: entity.publishDate,
                extent = parsed.extent ?: entity.extent,
                publicationType = parsed.publicationType ?: entity.publicationType,
                sourceUrl = parsed.sourceUrl ?: entity.sourceUrl,
                isbn = parsed.isbn ?: entity.isbn,
                language = parsed.language ?: entity.language,
                subjects = parsed.subjects ?: entity.subjects,
                rights = parsed.rights ?: entity.rights
            )
            bookDao.updateBook(updatedEntity)

            val existingManifest = bookDao.getManifest(bookId)
            val updatedManifest = BookManifestEntity(
                bookId = bookId,
                description = parsed.description ?: existingManifest?.description,
                tocJson = if (parsed.tocTree.isNotEmpty()) Json.encodeToString(parsed.tocTree) else existingManifest?.tocJson,
                illustrationsJson = if (extension.equals("epub", ignoreCase = true)) {
                    Json.encodeToString(parsed.illustrations)
                } else {
                    existingManifest?.illustrationsJson
                }
            )
            bookDao.upsertManifest(updatedManifest)
            updatedEntity to updatedManifest
        }

        bookRepository.evictChaptersAndProgressCache(bookId)
        val domain = finalEntity.toDomain(finalManifest)
        bookRepository.putCachedBook(domain)
        bookRepository.markFullyLoaded(bookId)
        domain
    }

    /**
     * 存量图书批量物理探针巡检与原位自愈 (T1 刷新管线)。
     *
     * 遍历全量书籍以极速读取物理文件状态（耗时 < 0.1ms/书）：
     * - 若文件不存在，记录为 missing（严禁静默删除书籍记录以保护用户阅读数据）；
     * - 若检测到变动，直接将已有探针传入 [ensureFreshBook] 执行原子重构与自愈；
     * - 若未变动且为缺少扩展元信息的 EPUB，按需触发单书回填。
     */
    suspend fun inspectAndHealAllBooks(): BookshelfInspectionResult = withContext(Dispatchers.IO) {
        val books = bookRepository.getAllBooks().first()
        var healedCount = 0
        val missingBookIds = mutableListOf<Long>()

        for (book in books) {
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
}
