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
import org.jsoup.Jsoup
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
     *
     * @param book 目标书籍领域模型
     * @return 对应的可读 [InputStream]
     */
    fun openBookInputStream(book: Book): InputStream =
        BookStorageHelper.openInputStream(context, book.fileUri)

    /**
     * 安全打开指定书籍文件的 EPUB 虚拟归档文件系统。
     *
     * @param fileUri 沙盒相对路径或 SAF content URI
     * @return 若归档有效且可解析返回 [EpubArchive]；若文件损坏或非 Zip/EPUB 则返回 null
     */
    fun openEpubArchive(fileUri: String): EpubArchive? =
        runCatching { EpubArchive.open(context, fileUri) }.getOrNull()

    /**
     * 获取或按需提取书籍封面图像物理文件。
     *
     * 若数据库已记录有效封面路径且物理文件存在，直接返回该文件；
     * 若为 EPUB 且尚未提取封面，会尝试从归档中解压封面并持久化至 `covers/` 目录，同时回写数据库。
     *
     * @param bookId 目标书籍数据库主键 ID
     * @return 封面对应的 [File] 对象；若书籍不存在、无封面或提取失败则返回 null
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

    /**
     * 加载并按目标视口尺寸下采样解码书籍封面 [Bitmap]。
     *
     * @param bookId 目标书籍数据库主键 ID
     * @param reqWidth 期望解码的目标宽度（像素）
     * @param reqHeight 期望解码的目标高度（像素）
     * @return 下采样解码后的位图；若无封面或解码失败则返回 null
     */
    suspend fun loadCoverBitmap(bookId: Long, reqWidth: Int, reqHeight: Int): Bitmap? =
        withContext(Dispatchers.IO) {
            val file = getOrExtractCoverFile(bookId) ?: return@withContext null
            CoverBitmapDecoder.decodeSampled(file, reqWidth, reqHeight)
        }

    /**
     * 读取并解析指定章节的结构化富文本内容块（供排版画布渲染使用）。
     *
     * @param bookId 目标书籍数据库主键 ID
     * @param chapterIndex 章节索引序号
     * @return 排版解析后的结构化 [ReaderBlock] 列表
     * @throws IllegalStateException 若书籍或指定章节在数据库中不存在时抛出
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
     * 极速提取指定章节的首段正文摘要预览纯文本（用于书签或目录副标题展示）。
     *
     * 针对 EPUB 直接提取对应条目 HTML 并剥离标签；针对纯文本加载前序文本块。
     *
     * @param bookId 目标书籍数据库主键 ID
     * @param chapterIndex 章节索引序号
     * @param maxLength 截断返回的最大字符数，默认为 [DEFAULT_SNIPPET_MAX_LENGTH]
     * @return 纯文本摘要字符串；无法获取时返回空字符串
     */
    suspend fun getChapterSnippet(
        bookId: Long,
        chapterIndex: Int,
        maxLength: Int = DEFAULT_SNIPPET_MAX_LENGTH
    ): String = withContext(Dispatchers.IO) {
        val book = bookDao.getBookById(bookId) ?: return@withContext ""
        val chapter = bookDao.getChapter(bookId, chapterIndex)?.toDomain() ?: return@withContext ""

        if (book.format.equals("epub", ignoreCase = true)) {
            val paths = chapter.resourcePaths.ifEmpty {
                listOfNotNull(chapter.primaryResourcePath ?: chapter.resourcePath)
            }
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
}
