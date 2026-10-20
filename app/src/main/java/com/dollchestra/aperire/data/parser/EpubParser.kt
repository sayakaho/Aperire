package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.data.parser.epub.EpubMetadataParser
import com.dollchestra.aperire.data.parser.epub.EpubTocParser
import com.dollchestra.aperire.domain.model.BookFormat
import java.io.File
import java.io.FileOutputStream

object EpubParser : BookParser {

    override fun canParse(extension: String): Boolean =
        extension.equals("epub", ignoreCase = true)

    override suspend fun parseBook(file: File, bookId: Long, fallbackTitle: String): ParsedBook =
        parseEpub(file, bookId, fallbackTitle)

    /**
     * 解析 EPUB 文件的书籍元数据及章节列表
     */
    fun parseEpub(file: File, bookId: Long, fallbackTitle: String): ParsedBook {
        return EpubArchive.open(file).use { archive ->
            parseEpub(archive, bookId, fallbackTitle)
        }
    }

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
