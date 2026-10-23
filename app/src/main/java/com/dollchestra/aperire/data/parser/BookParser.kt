package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.domain.model.book.Book
import com.dollchestra.aperire.domain.model.book.BookIllustration
import com.dollchestra.aperire.domain.model.book.Chapter
import com.dollchestra.aperire.domain.model.reader.ReaderBlock
import com.dollchestra.aperire.domain.model.book.TocNode
import java.io.File

/**
 * 书籍元数据、章节索引树与插图资源解析结果快照。
 *
 * @property bookUuid 跨设备与多端同步的唯一业务标识符，由文件解析器生成或提取
 * @property wordCount 全书净正文字符总数估算值
 * @property tocTree 保持层级嵌套结构的目录大纲节点树
 * @property illustrations 解析提取的内嵌合格插图画廊清单
 * @property coverPath 封面图片相对于沙盒存储目录的相对路径
 */
data class ParsedBook(
    val title: String,
    val format: String,
    val charset: String,
    val author: String? = null,
    val description: String? = null,
    val series: String? = null,
    val seriesPosition: Float? = null,
    val bookUuid: String? = null,
    val wordCount: Long = 0L,
    val chapters: List<Chapter>,
    val tocTree: List<TocNode> = emptyList(),
    val illustrations: List<BookIllustration> = emptyList(),
    val coverPath: String? = null,
    val originalTitle: String? = null,
    val subtitle: String? = null,
    val illustrator: String? = null,
    val translator: String? = null,
    val publisher: String? = null,
    val publishDate: String? = null,
    val extent: String? = null,
    val publicationType: String? = null,
    val sourceUrl: String? = null,
    val isbn: String? = null,
    val language: String? = null,
    val subjects: String? = null,
    val rights: String? = null
)

/**
 * 书籍文件格式解析策略接口。
 *
 * 职责与业务边界：
 * - 规范不同书籍格式（如 TXT、EPUB）的元数据解包、章节边界切分以及富文本内容块提取行为；
 * - 不负责物理文件的 SAF 导入复制或沙盒管理（由 BookStorageHelper 负责）；
 * - 不负责解析产物的数据库持久化（由 BookIngestionPipeline 负责）。
 *
 * 生命周期与托管约束：
 * - 解析器实现通常为无状态单例对象（`object`），注册于 [BookParserRegistry] 中供全局调用。
 *
 * 并发与线程安全模型：
 * - 实现类必须保证挂起函数与内部状态的线程安全性，调用方应调度在 `Dispatchers.IO` 上执行。
 */
interface BookParser {
    /**
     * 判断当前策略是否支持指定的文件扩展名。
     *
     * @param extension 不含点号的文件后缀（如 "epub"、"txt"），大小写不敏感
     * @return 若当前解析器支持该扩展名返回 true，否则返回 false
     */
    fun canParse(extension: String): Boolean

    /**
     * 解析书籍文件的全量元数据、章节切片索引与大纲目录。
     *
     * @param file 沙盒内的物理书籍文件
     * @param bookId 预分配的数据库主键 ID
     * @param fallbackTitle 文件名等备用书名
     * @return 包含全量元数据与章节列表的解析结果 [ParsedBook]
     */
    suspend fun parseBook(file: File, bookId: Long, fallbackTitle: String): ParsedBook

    /**
     * 读取并解析指定章节的富文本正文内容块（基于沙盒文件）。
     *
     * @param file 物理书籍文件
     * @param book 图书领域实体
     * @param chapter 目标章节实体
     * @return 供阅读器排版消费的富文本内容块列表 [ReaderBlock]
     * @throws IllegalStateException 当该格式不支持 ReaderBlock 结构提取时抛出
     */
    suspend fun loadChapterBlocks(file: File, book: Book, chapter: Chapter): List<ReaderBlock> =
        error("Format ${book.format} does not support ReaderBlock parsing")

    /**
     * 读取并解析指定章节的富文本正文内容块（支持沙盒文件与外部 SAF URI 自动路由）。
     *
     * @param context Android 上下文环境
     * @param book 图书领域实体
     * @param chapter 目标章节实体
     * @return 供阅读器排版消费的富文本内容块列表 [ReaderBlock]
     */
    suspend fun loadChapterBlocks(context: android.content.Context, book: Book, chapter: Chapter): List<ReaderBlock> {
        val sandboxFile = com.dollchestra.aperire.data.repository.BookStorageHelper.getSandboxFileOrNull(context, book.fileUri)
        return if (sandboxFile != null) {
            loadChapterBlocks(sandboxFile, book, chapter)
        } else {
            error("Format ${book.format} does not support SAF in-place reading yet")
        }
    }
}

/**
 * 书籍解析策略注册与分发中心。
 *
 * 职责与业务边界：
 * - 维护已注册的解析器优先级列表，根据文件扩展名分发对应的 [BookParser] 实例；
 * - 属于进程全局静态注册表。
 *
 * 并发与线程安全模型：
 * - 启动时静态预注册内建解析器，查询操作只读，具备跨协程并发安全性。
 */
object BookParserRegistry {
    private val parsers = mutableListOf<BookParser>(
        TxtParser,
        EpubParser
    )

    /**
     * 注册新的解析策略，新注册项具备最高匹配优先级。
     *
     * @param parser 待注册的解析器实例
     */
    fun register(parser: BookParser) {
        if (!parsers.contains(parser)) {
            parsers.add(0, parser)
        }
    }

    /**
     * 根据文件扩展名查找匹配的解析策略。
     *
     * @param extension 文件扩展名字符串（可带或不带点号）
     * @return 能够处理该扩展名的 [BookParser] 实例
     * @throws IllegalStateException 当没有策略支持该格式时抛出
     */
    fun getParser(extension: String): BookParser {
        val cleanExt = extension.lowercase().removePrefix(".")
        return parsers.firstOrNull { it.canParse(cleanExt) }
            ?: error("Unsupported file format: .$cleanExt")
    }

    /**
     * 检查给定的文件扩展名是否受系统支持。
     *
     * @param extension 文件扩展名（可带或不带点号）
     * @return 若存在支持的解析器返回 true，否则返回 false
     */
    fun isSupported(extension: String): Boolean {
        val cleanExt = extension.lowercase().removePrefix(".")
        return parsers.any { it.canParse(cleanExt) }
    }
}
