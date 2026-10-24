package com.dollchestra.aperire.data.repository

import android.content.Context
import android.graphics.Bitmap
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.entity.BookEntity
import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.data.parser.epub.EpubParser
import com.dollchestra.aperire.data.parser.txt.TxtParser
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.data.storage.CoverBitmapDecoder
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.reader.ReaderBlock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

/**
 * 图书多媒体正文与封面资源内容访问器。
 *
 * 职责与业务边界：
 * - 负责读取并解析排版引擎所需的章节结构化富文本块 [ReaderBlock]；
 * - 负责提取用于书签副标题展示的章节首段纯文本摘要；
 * - 负责封面图像物理文件的按需解压、数据库路径回写与硬件加速下采样 [Bitmap] 解码；
 * - 明确不负责图书的初次导入解析（由 [BookIngestionPipeline] 负责）或阅读进度维护（由 [BookRepository] 负责）。
 */
class BookContentAccessor(
    private val context: Context,
    private val bookRepository: BookRepository
) {

    companion object {
        const val DEFAULT_SNIPPET_MAX_LENGTH = 50
    }

    private val bookDao = AppDatabase.getInstance(context).bookDao()

    fun openBookInputStream(book: Book): InputStream =
        BookStorageHelper.openInputStream(context, book.fileUri)

    /**
     * 打开指定书籍文件的 EPUB 虚拟归档文件系统。
     *
     * 保持原始异常抛出语义，严禁在此处静默 swallow 异常，以便上层区分权限缺失与文件损坏。
     */
    fun openEpubArchive(fileUri: String): EpubArchive =
        EpubArchive.open(context, fileUri)

    /**
     * 获取或按需提取书籍封面图像物理文件。
     *
     * 若数据库已记录有效封面路径且物理文件存在，直接返回该文件；
     * 若为 EPUB 且尚未提取封面，会尝试从归档中解压封面并持久化至 `covers/` 目录，同时回写数据库与一级缓存。
     */
    suspend fun getOrExtractCoverFile(bookId: Long): File? = withContext(Dispatchers.IO) {
        val book = bookDao.getBookById(bookId) ?: return@withContext null
        if (book.coverPath == "") return@withContext null

        val targetRelative = if (!book.coverPath.isNullOrEmpty()) {
            book.coverPath
        } else {
            BookStorageHelper.resolveCoverRelativePath(book.bookUuid)
        }
        val coverFile = File(context.filesDir, targetRelative)
        if (coverFile.exists() && coverFile.length() > 0) return@withContext coverFile

        if (book.format.equals("epub", ignoreCase = true)) {
            coverFile.parentFile?.mkdirs()
            EpubArchive.open(context, book.fileUri).use { archive ->
                val success = EpubParser.extractCover(archive, coverFile)
                if (success && coverFile.exists() && coverFile.length() > 0) {
                    if (book.coverPath != targetRelative) {
                        updateCoverPath(book, targetRelative)
                    }
                    return@withContext coverFile
                } else if (book.coverPath == null) {
                    updateCoverPath(book, "")
                }
            }
        }
        null
    }

    private suspend fun updateCoverPath(book: BookEntity, newPath: String) {
        bookDao.updateCoverPath(book.id, newPath)
        val cached = bookRepository.cache.getBook(book.id)
        val updated = cached?.copy(coverPath = newPath) ?: book.toDomain().copy(coverPath = newPath)
        bookRepository.cache.putBook(updated, includesManifest = bookRepository.cache.isFullyLoaded(book.id))
    }

    private suspend fun resolveBookAndChapter(bookId: Long, chapterIndex: Int): Pair<Book, com.dollchestra.aperire.domain.book.Chapter>? {
        val book = bookRepository.cache.getBook(bookId)
            ?: bookDao.getBookById(bookId)?.toDomain()?.also { bookRepository.cache.putBook(it, includesManifest = false) }
            ?: return null
        val chapter = bookRepository.cache.getChapters(bookId)?.getOrNull(chapterIndex)
            ?: bookDao.getChapter(bookId, chapterIndex)?.toDomain()
            ?: return null
        return book to chapter
    }

    suspend fun loadCoverBitmap(bookId: Long, reqWidth: Int, reqHeight: Int): Bitmap? =
        withContext(Dispatchers.IO) {
            val file = getOrExtractCoverFile(bookId) ?: return@withContext null
            CoverBitmapDecoder.decodeSampled(file, reqWidth, reqHeight)
        }

    /**
     * 读取并解析指定章节的结构化富文本内容块（供排版画布渲染使用）。
     */
    suspend fun loadChapterBlocks(bookId: Long, chapterIndex: Int): List<ReaderBlock> =
        withContext(Dispatchers.IO) {
            val (book, chapter) = resolveBookAndChapter(bookId, chapterIndex)
                ?: error("Book $bookId or chapter $chapterIndex not found")

            if (book.format.equals("txt", ignoreCase = true)) {
                val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, book.fileUri)
                if (sandboxFile != null) {
                    TxtParser.loadChapterBlocks(sandboxFile, book, chapter)
                } else {
                    BookStorageHelper.openFileDescriptor(context, book.fileUri).use { pfd ->
                        FileInputStream(pfd.fileDescriptor).channel.use { channel ->
                            TxtParser.loadChapterBlocks(channel, book.charset, chapter)
                        }
                    }
                }
            } else {
                emptyList()
            }
        }

    /**
     * 极速提取指定章节的首段正文摘要预览纯文本。
     * 采用流式标签跳过扫描，提取满足目标长度即刻短路返回，消除 Jsoup DOM 树构建开销。
     */
    suspend fun getChapterSnippet(
        bookId: Long,
        chapterIndex: Int,
        maxLength: Int = DEFAULT_SNIPPET_MAX_LENGTH,
        archive: EpubArchive? = null
    ): String = withContext(Dispatchers.IO) {
        val (book, chapter) = resolveBookAndChapter(bookId, chapterIndex) ?: return@withContext ""

        if (book.format.equals("epub", ignoreCase = true)) {
            val paths = chapter.resourcePaths.ifEmpty {
                listOfNotNull(chapter.primaryResourcePath ?: chapter.resourcePath)
            }
            if (paths.isEmpty()) return@withContext ""

            fun extractSnippet(targetArchive: EpubArchive): String {
                for (path in paths) {
                    val entryName = targetArchive.extractEntryPath(path)
                    if (!targetArchive.hasEntry(entryName)) continue
                    val text = targetArchive.readTextPrefix(entryName).let { prefix ->
                        extractFirstVisibleText(prefix, maxLength)
                    }
                    if (text.isNotEmpty()) {
                        return text
                    }
                }
                return ""
            }

            if (archive != null) {
                extractSnippet(archive)
            } else {
                EpubArchive.open(context, book.fileUri).use { openedArchive ->
                    extractSnippet(openedArchive)
                }
            }
        } else {
            val blocks = loadChapterBlocks(bookId, chapterIndex)
            blocks.filterIsInstance<ReaderBlock.Text>().firstOrNull()?.content?.take(maxLength)?.toString() ?: ""
        }
    }

    private fun extractFirstVisibleText(prefix: String, maxLength: Int): String {
        val len = prefix.length
        val bodyStartIdx = prefix.indexOf("<body", ignoreCase = true).let {
            if (it != -1) prefix.indexOf('>', it).let { gt -> if (gt != -1) gt + 1 else 0 } else 0
        }
        val sb = StringBuilder(maxLength)
        var i = bodyStartIdx
        var inTag = false
        var inScriptOrStyle = false

        while (i < len && sb.length < maxLength) {
            val c = prefix[i]
            if (c == '<') {
                inTag = true
                if (prefix.startsWith("<script", i, ignoreCase = true) ||
                    prefix.startsWith("<style", i, ignoreCase = true)
                ) {
                    inScriptOrStyle = true
                } else if (prefix.startsWith("</script>", i, ignoreCase = true)) {
                    inScriptOrStyle = false
                    i += 8
                    inTag = false
                } else if (prefix.startsWith("</style>", i, ignoreCase = true)) {
                    inScriptOrStyle = false
                    i += 7
                    inTag = false
                }
            } else if (c == '>') {
                inTag = false
            } else if (!inTag && !inScriptOrStyle) {
                if (c == '&') {
                    when {
                        prefix.startsWith("&nbsp;", i, ignoreCase = true) -> { sb.append(' '); i += 6; continue }
                        prefix.startsWith("&quot;", i, ignoreCase = true) -> { sb.append('"'); i += 6; continue }
                        prefix.startsWith("&apos;", i, ignoreCase = true) -> { sb.append('\''); i += 6; continue }
                        prefix.startsWith("&#39;", i, ignoreCase = true) -> { sb.append('\''); i += 5; continue }
                        prefix.startsWith("&amp;", i, ignoreCase = true) -> { sb.append('&'); i += 5; continue }
                        prefix.startsWith("&lt;", i, ignoreCase = true) -> { sb.append('<'); i += 4; continue }
                        prefix.startsWith("&gt;", i, ignoreCase = true) -> { sb.append('>'); i += 4; continue }
                    }
                }
                if (!c.isWhitespace() || (sb.isNotEmpty() && !sb.last().isWhitespace())) {
                    sb.append(if (c.isWhitespace()) ' ' else c)
                }
            }
            i++
        }
        return sb.toString().trim()
    }
}
