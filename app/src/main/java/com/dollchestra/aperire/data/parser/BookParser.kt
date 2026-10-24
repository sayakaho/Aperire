package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.data.parser.epub.EpubParser
import com.dollchestra.aperire.data.parser.txt.TxtParser
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.TocNode
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 书籍元数据、章节索引树解析结果快照。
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
 */
interface BookParser {
    fun canParse(extension: String): Boolean

    fun parseBook(file: File, fallbackTitle: String): ParsedBook
}

/**
 * 书籍解析策略分发中心。
 */
object BookParserRegistry {
    private val parsers = CopyOnWriteArrayList<BookParser>(listOf(TxtParser, EpubParser))

    fun register(parser: BookParser) {
        if (!parsers.contains(parser)) {
            parsers.add(0, parser)
        }
    }

    fun getParser(extension: String): BookParser {
        val cleanExt = extension.trim().removePrefix(".").lowercase()
        return parsers.firstOrNull { it.canParse(cleanExt) }
            ?: error("Unsupported file format: .$cleanExt")
    }
}
