package com.dollchestra.aperire.data.repository

import android.content.Context
import android.graphics.Bitmap
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.parser.BookParserRegistry
import com.dollchestra.aperire.data.parser.EpubParser
import com.dollchestra.aperire.data.parser.epub.CoverBitmapDecoder
import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.domain.model.Book
import com.dollchestra.aperire.domain.model.ReaderBlock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream

/**
 * 图书多媒体正文与封面资源内容加载服务。
 *
 * 职责与业务边界：
 * - 负责读取并解析排版引擎所需的章节结构化富文本块 [ReaderBlock]；
 * - 负责提取用于书签副标题展示的章节首段纯文本摘要；
 * - 负责封面图像物理文件的按需解压、数据库路径回写与硬件加速下采样 [Bitmap] 解码；
 * - 不负责图书的初次导入解析（由 BookIngestionPipeline 负责）或阅读进度维护（由 BookRepository 负责）。
 *
 * 生命周期与托管约束：
 * - 进程级单例，由 [RepositoryProvider] 延迟双检锁全局托管，生命周期跟随 Application [Context]。
 *
 * 并发与线程安全模型：
 * - 依赖的 DAO 与解析工具具备线程安全性，所有耗时 I/O 与解码操作均显式调度在 `Dispatchers.IO` 上执行。
 */
class BookContentLoader(private val context: Context) {

    companion object {
        const val DEFAULT_SNIPPET_MAX_LENGTH = 50
    }

    private val bookDao = AppDatabase.getInstance(context).bookDao()

    /**
     * 打开指定书籍的只读二进制数据流。
     */
    fun openBookInputStream(book: Book): InputStream =
        BookStorageHelper.openInputStream(context, book.fileUri)

    /**
     * 安全打开指定书籍文件的 EPUB 虚拟归档文件系统。
     */
    fun openEpubArchive(fileUri: String): EpubArchive? =
        runCatching { EpubArchive.open(context, fileUri) }.getOrNull()

    /**
     * 获取或按需提取书籍封面图像物理文件。
     *
     * 若数据库已记录有效封面路径且物理文件存在，直接返回该文件；
     * 若为 EPUB 且尚未提取封面，会尝试从归档中解压封面并持久化至 `covers/` 目录，同时回写数据库。
     */
    suspend fun getOrExtractCoverFile(bookId: Long): File? = withContext(Dispatchers.IO) {
        val book = bookDao.getBookById(bookId) ?: return@withContext null
        if (book.coverPath == "") return@withContext null

        val targetRelative = if (!book.coverPath.isNullOrEmpty()) {
            book.coverPath
        } else {
            "${BookIngestionPipeline.COVERS_DIR}/${book.bookUuid}.${BookIngestionPipeline.COVER_IMAGE_EXTENSION}"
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
                        BookRepository.getCachedBook(book.id)?.let {
                            BookRepository.putCachedBook(it.copy(coverPath = targetRelative))
                        }
                    }
                    return@withContext coverFile
                } else {
                    if (book.coverPath == null) {
                        bookDao.updateCoverPath(book.id, "")
                        BookRepository.getCachedBook(book.id)?.let {
                            BookRepository.putCachedBook(it.copy(coverPath = ""))
                        }
                    }
                }
            }
        }
        null
    }

    /**
     * 加载并按目标视口尺寸下采样解码书籍封面 [Bitmap]。
     */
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
            val book = bookDao.getBookById(bookId) ?: error("Book $bookId not found")
            val chapter = bookDao.getChapter(bookId, chapterIndex)
                ?: error("Chapter $chapterIndex for book $bookId not found")

            val parser = BookParserRegistry.getParser(book.format)
            parser.loadChapterBlocks(context, book.toDomain(), chapter.toDomain())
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
        val book = bookDao.getBookById(bookId) ?: return@withContext ""
        val chapter = bookDao.getChapter(bookId, chapterIndex)?.toDomain() ?: return@withContext ""

        if (book.format.equals("epub", ignoreCase = true)) {
            val paths = chapter.resourcePaths.ifEmpty {
                listOfNotNull(chapter.primaryResourcePath ?: chapter.resourcePath)
            }
            if (paths.isEmpty()) return@withContext ""

            fun extractSnippet(targetArchive: EpubArchive): String {
                for (path in paths) {
                    val entryName = targetArchive.extractEntryPath(path)
                    if (!targetArchive.hasEntry(entryName)) continue
                    val text = targetArchive.useEntryStream(entryName) { stream ->
                        extractFirstVisibleTextFromStream(stream, maxLength)
                    }.orEmpty()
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

    private fun extractFirstVisibleTextFromStream(stream: InputStream, maxLength: Int): String {
        val reader = java.io.InputStreamReader(stream, Charsets.UTF_8)
        val buffer = CharArray(8192)
        val sb = StringBuilder(maxLength)
        var totalCharsRead = 0
        var inTag = false
        var inScriptOrStyle = false
        val tagBuffer = StringBuilder()

        var charsRead: Int
        while (reader.read(buffer).also { charsRead = it } != -1 && totalCharsRead < 65536) {
            totalCharsRead += charsRead
            var i = 0
            while (i < charsRead && sb.length < maxLength) {
                val c = buffer[i]
                if (c == '<') {
                    inTag = true
                    tagBuffer.setLength(0)
                } else if (c == '>') {
                    inTag = false
                    val tag = tagBuffer.toString().trim()
                    if (tag.startsWith("script", ignoreCase = true) || tag.startsWith("style", ignoreCase = true)) {
                        inScriptOrStyle = true
                    } else if (tag.startsWith("/script", ignoreCase = true) || tag.startsWith("/style", ignoreCase = true)) {
                        inScriptOrStyle = false
                    }
                } else if (inTag) {
                    if (tagBuffer.length < 15) {
                        tagBuffer.append(c)
                    }
                } else if (!inScriptOrStyle) {
                    if (c == '&') {
                        var entityEnd = -1
                        for (j in (i + 1)..minOf(i + 10, charsRead - 1)) {
                            if (buffer[j] == ';') {
                                entityEnd = j
                                break
                            }
                        }
                        if (entityEnd != -1) {
                            val entity = String(buffer, i, entityEnd - i + 1).lowercase()
                            val resolved = when (entity) {
                                "&nbsp;" -> ' '
                                "&amp;" -> '&'
                                "&lt;" -> '<'
                                "&gt;" -> '>'
                                "&quot;" -> '"'
                                else -> null
                            }
                            if (resolved != null) {
                                sb.append(resolved)
                            }
                            i = entityEnd
                        }
                    } else if (!c.isWhitespace() || (sb.isNotEmpty() && !sb.last().isWhitespace())) {
                        sb.append(if (c.isWhitespace()) ' ' else c)
                    }
                }
                i++
            }
            if (sb.length >= maxLength) break
        }
        return sb.toString().trim()
    }

    private fun extractFirstVisibleText(html: CharSequence, maxLength: Int): String {
        val len = html.length
        val bodyStartIdx = html.indexOf("<body", ignoreCase = true).let {
            if (it != -1) html.indexOf('>', it).let { gt -> if (gt != -1) gt + 1 else 0 } else 0
        }
        val sb = StringBuilder(maxLength)
        var i = bodyStartIdx
        var inTag = false
        var inScriptOrStyle = false

        while (i < len && sb.length < maxLength) {
            val c = html[i]
            if (c == '<') {
                inTag = true
                if (html.startsWith("<script", i, ignoreCase = true)) {
                    inScriptOrStyle = true
                } else if (html.startsWith("<style", i, ignoreCase = true)) {
                    inScriptOrStyle = true
                } else if (html.startsWith("</script>", i, ignoreCase = true)) {
                    inScriptOrStyle = false
                    i += 8
                    inTag = false
                } else if (html.startsWith("</style>", i, ignoreCase = true)) {
                    inScriptOrStyle = false
                    i += 7
                    inTag = false
                }
            } else if (c == '>') {
                inTag = false
            } else if (!inTag && !inScriptOrStyle) {
                if (c == '&') {
                    val semi = html.indexOf(';', i).takeIf { it in (i + 1)..(i + 10) }
                    if (semi != null) {
                        val resolved = when {
                            html.startsWith("&nbsp;", i, ignoreCase = true) -> ' '
                            html.startsWith("&amp;", i, ignoreCase = true) -> '&'
                            html.startsWith("&lt;", i, ignoreCase = true) -> '<'
                            html.startsWith("&gt;", i, ignoreCase = true) -> '>'
                            html.startsWith("&quot;", i, ignoreCase = true) -> '"'
                            else -> null
                        }
                        if (resolved != null) {
                            sb.append(resolved)
                        }
                        i = semi
                    }
                } else if (!c.isWhitespace() || (sb.isNotEmpty() && !sb.last().isWhitespace())) {
                    sb.append(if (c.isWhitespace()) ' ' else c)
                }
            }
            i++
        }
        return sb.toString().trim()
    }
}
