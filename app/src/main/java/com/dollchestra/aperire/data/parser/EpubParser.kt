package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.data.parser.epub.EpubMetadataParser
import com.dollchestra.aperire.data.parser.epub.EpubTocItem
import com.dollchestra.aperire.data.parser.epub.EpubTocParser
import com.dollchestra.aperire.domain.model.BookFormat
import com.dollchestra.aperire.domain.model.BookIllustration
import com.dollchestra.aperire.domain.model.Chapter
import com.dollchestra.aperire.domain.model.TocNode
import java.io.File
import java.io.FileOutputStream

data class EpubBookInfo(
    val title: String,
    val author: String? = null,
    val description: String? = null,
    val series: String? = null,
    val seriesPosition: Float? = null,
    val bookUuid: String? = null,
    val wordCount: Long = 0L,
    val chapters: List<Chapter>,
    val toc: List<EpubTocItem> = emptyList(),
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

object EpubParser : BookParser {

    override fun canParse(extension: String): Boolean =
        extension.equals("epub", ignoreCase = true)

    override suspend fun parseBook(file: File, bookId: Long, fallbackTitle: String): ParsedBook {
        val epubInfo = parseEpub(file, bookId, fallbackTitle)
        return ParsedBook(
            title = epubInfo.title.ifEmpty { fallbackTitle },
            format = BookFormat.EPUB.extension,
            charset = "UTF-8",
            author = epubInfo.author,
            description = epubInfo.description,
            series = epubInfo.series,
            seriesPosition = epubInfo.seriesPosition,
            bookUuid = epubInfo.bookUuid,
            wordCount = epubInfo.wordCount,
            chapters = epubInfo.chapters,
            tocTree = epubInfo.tocTree,
            illustrations = epubInfo.illustrations,
            coverPath = epubInfo.coverPath,
            originalTitle = epubInfo.originalTitle,
            subtitle = epubInfo.subtitle,
            illustrator = epubInfo.illustrator,
            translator = epubInfo.translator,
            publisher = epubInfo.publisher,
            publishDate = epubInfo.publishDate,
            extent = epubInfo.extent,
            publicationType = epubInfo.publicationType,
            sourceUrl = epubInfo.sourceUrl,
            isbn = epubInfo.isbn,
            language = epubInfo.language,
            subjects = epubInfo.subjects,
            rights = epubInfo.rights
        )
    }

    /**
     * 解析 EPUB 文件的书籍元数据及章节列表
     */
    fun parseEpub(file: File, bookId: Long, fallbackTitle: String): EpubBookInfo {
        return EpubArchive.open(file).use { archive ->
            parseEpub(archive, bookId, fallbackTitle)
        }
    }

    fun parseEpub(archive: EpubArchive, bookId: Long, fallbackTitle: String): EpubBookInfo {
        val pkg = EpubMetadataParser.parsePackage(archive, fallbackTitle)
        val result = EpubTocParser.buildChapters(bookId, pkg, archive)

        return EpubBookInfo(
            title = pkg.title,
            author = pkg.author,
            description = pkg.description,
            series = pkg.series,
            seriesPosition = pkg.seriesPosition,
            bookUuid = pkg.bookUuid,
            wordCount = result.wordCount,
            chapters = result.chapters,
            toc = result.toc,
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
     * 从 EPUB 文件中提取封面图片并保存到目标文件
     */
    fun extractCover(epubFile: File, coverPath: String?, outputFile: File): Boolean {
        if (coverPath == null) return false
        return EpubArchive.open(epubFile).use { archive ->
            extractCover(archive, coverPath, outputFile)
        }
    }

    fun extractCover(epubFile: File, outputFile: File): Boolean {
        return EpubArchive.open(epubFile).use { archive ->
            extractCover(archive, outputFile)
        }
    }

    fun extractCover(archive: EpubArchive, coverPath: String?, outputFile: File): Boolean {
        if (coverPath == null || !archive.hasEntry(coverPath)) return false
        outputFile.parentFile?.mkdirs()
        val bytes = archive.readBytes(coverPath)
        FileOutputStream(outputFile).use { it.write(bytes) }
        return true
    }

    fun extractCover(archive: EpubArchive, outputFile: File): Boolean {
        val pkg = EpubMetadataParser.parsePackage(archive, "Unknown")
        return extractCover(archive, pkg.coverPath, outputFile)
    }
}
