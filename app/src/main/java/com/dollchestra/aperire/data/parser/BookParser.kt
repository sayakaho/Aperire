package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.domain.model.Book
import com.dollchestra.aperire.domain.model.BookIllustration
import com.dollchestra.aperire.domain.model.Chapter
import com.dollchestra.aperire.domain.model.ReaderBlock
import com.dollchestra.aperire.domain.model.TocNode
import java.io.File

/**
 * 书籍元数据与章节列表解析结果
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
 * 书籍文件解析策略接口
 */
interface BookParser {
    /**
     * 判断当前策略是否支持指定的文件扩展名（不含点，大小写不敏感）
     */
    fun canParse(extension: String): Boolean

    /**
     * 解析书籍元数据及目录章节列表
     */
    suspend fun parseBook(file: File, bookId: Long, fallbackTitle: String): ParsedBook

    suspend fun loadChapterBlocks(file: File, book: Book, chapter: Chapter): List<ReaderBlock> =
        error("Format ${book.format} does not support ReaderBlock parsing")

    /**
     * 读取并解析指定章节的富文本正文内容块（支持沙盒文件与 SAF 原位引用）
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
 * 解析策略注册与分发中心
 */
object BookParserRegistry {
    private val parsers = mutableListOf<BookParser>(
        TxtParser,
        EpubParser
    )

    fun register(parser: BookParser) {
        if (!parsers.contains(parser)) {
            parsers.add(0, parser)
        }
    }

    fun getParser(extension: String): BookParser {
        val cleanExt = extension.lowercase().removePrefix(".")
        return parsers.firstOrNull { it.canParse(cleanExt) }
            ?: error("Unsupported file format: .$cleanExt")
    }

    fun isSupported(extension: String): Boolean {
        val cleanExt = extension.lowercase().removePrefix(".")
        return parsers.any { it.canParse(cleanExt) }
    }
}
