package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.data.parser.epub.EpubMetadataParser
import com.dollchestra.aperire.data.parser.epub.EpubTocParser
import com.dollchestra.aperire.domain.model.BookFormat
import java.io.File
import java.io.FileOutputStream

/**
 * EPUB 电子书格式解析策略实现。
 *
 * 职责与业务边界：
 * - 专门负责遵循 IDPF EPUB 2/3 标准的归档文件解析、OPF 元数据提取、NCX/Nav 目录树构建与封面图片分离导出；
 * - 不负责章节正文 HTML 的动态清洗与舞台包装（由 EpubChapterPipeline 负责）；
 * - 不负责解压后的封面位图显示（由 CoverBitmapDecoder 与 UI 负责）。
 *
 * 生命周期与托管约束：
 * - 全局静态无状态单例对象（`object`）。
 *
 * 并发与线程安全模型：
 * - 每次调用独立创建或复用 [EpubArchive]，内部无共享可变状态，属于线程安全实现。
 */
object EpubParser : BookParser {

    override fun canParse(extension: String): Boolean =
        extension.equals("epub", ignoreCase = true)

    override suspend fun parseBook(file: File, bookId: Long, fallbackTitle: String): ParsedBook =
        parseEpub(file, bookId, fallbackTitle)

    /**
     * 解析 EPUB 文件的书籍元数据及章节列表（基于物理文件）。
     *
     * @param file 物理 EPUB 文件
     * @param bookId 预分配的数据库图书主键 ID
     * @param fallbackTitle 备用书名
     * @return 解析完成的书籍结构快照 [ParsedBook]
     */
    fun parseEpub(file: File, bookId: Long, fallbackTitle: String): ParsedBook {
        return EpubArchive.open(file).use { archive ->
            parseEpub(archive, bookId, fallbackTitle)
        }
    }

    /**
     * 解析已打开的 EPUB 归档容器元数据及章节列表。
     *
     * @param archive 已就绪的 [EpubArchive] 归档容器
     * @param bookId 预分配的数据库图书主键 ID
     * @param fallbackTitle 备用书名
     * @return 解析完成的书籍结构快照 [ParsedBook]
     */
    fun parseEpub(archive: EpubArchive, bookId: Long, fallbackTitle: String): ParsedBook {
        val pkg = EpubMetadataParser.parsePackage(archive, fallbackTitle)
        val result = EpubTocParser.buildChapters(bookId, pkg, archive)

        return ParsedBook(
            title = pkg.title.ifEmpty { fallbackTitle },
            format = BookFormat.EPUB.extension,
            charset = "UTF-8",
            author = pkg.author,
            description = pkg.description,
            series = pkg.series,
            seriesPosition = pkg.seriesPosition,
            bookUuid = pkg.bookUuid,
            wordCount = result.wordCount,
            chapters = result.chapters,
            tocTree = result.tocTree,
            illustrations = result.illustrations,
            coverPath = pkg.coverPath,
            originalTitle = pkg.originalTitle,
            subtitle = pkg.subtitle,
            illustrator = pkg.illustrator,
            translator = pkg.translator,
            publisher = pkg.publisher,
            publishDate = pkg.publishDate,
            extent = pkg.extent,
            publicationType = pkg.publicationType,
            sourceUrl = pkg.sourceUrl,
            isbn = pkg.isbn,
            language = pkg.language,
            subjects = pkg.subjects,
            rights = pkg.rights
        )
    }

    /**
     * 从 EPUB 文件中提取指定路径的封面图片并持久化至输出目标文件。
     *
     * @param epubFile 物理 EPUB 文件
     * @param coverPath 归档内的封面文件相对路径
     * @param outputFile 写入目标文件
     * @return 提取成功返回 true，若路径为空或条目不存在返回 false
     */
    fun extractCover(epubFile: File, coverPath: String?, outputFile: File): Boolean {
        if (coverPath == null) return false
        return EpubArchive.open(epubFile).use { archive ->
            extractCover(archive, coverPath, outputFile)
        }
    }

    /**
     * 自动从 EPUB 文件中嗅探封面并导出至目标文件。
     *
     * @param epubFile 物理 EPUB 文件
     * @param outputFile 写入目标文件
     * @return 提取成功返回 true，否则返回 false
     */
    fun extractCover(epubFile: File, outputFile: File): Boolean {
        return EpubArchive.open(epubFile).use { archive ->
            extractCover(archive, outputFile)
        }
    }

    /**
     * 从已就绪的归档容器中提取封面图片。
     *
     * @param archive 已就绪的 [EpubArchive]
     * @param coverPath 归档内封面相对路径
     * @param outputFile 写入目标文件
     * @return 提取成功返回 true，若不存在返回 false
     */
    fun extractCover(archive: EpubArchive, coverPath: String?, outputFile: File): Boolean {
        if (coverPath == null || !archive.hasEntry(coverPath)) return false
        outputFile.parentFile?.mkdirs()
        val bytes = archive.readBytes(coverPath)
        FileOutputStream(outputFile).use { it.write(bytes) }
        return true
    }

    /**
     * 从已就绪的归档容器中自动嗅探封面元数据并导出。
     *
     * @param archive 已就绪的 [EpubArchive]
     * @param outputFile 写入目标文件
     * @return 提取成功返回 true，否则返回 false
     */
    fun extractCover(archive: EpubArchive, outputFile: File): Boolean {
        val pkg = EpubMetadataParser.parsePackage(archive, "Unknown")
        return extractCover(archive, pkg.coverPath, outputFile)
    }
}
