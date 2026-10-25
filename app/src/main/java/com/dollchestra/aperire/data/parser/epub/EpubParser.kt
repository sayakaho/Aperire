package com.dollchestra.aperire.data.parser.epub

import com.dollchestra.aperire.data.parser.ParsedBook
import com.dollchestra.aperire.domain.book.BookFormat
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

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
object EpubParser {

    private const val TEMP_FILE_SUFFIX = ".tmp"

    /**
     * 基于物理文件解析 EPUB 归档容器元数据及章节列表。
     */
    fun parseEpub(file: File, fallbackTitle: String): ParsedBook {
        return EpubArchive.open(file).use { archive ->
            parseEpub(archive, fallbackTitle)
        }
    }

    /**
     * 基于就绪的归档容器解析 EPUB 包元数据及章节目录树。
     */
    fun parseEpub(
        archive: EpubArchive,
        fallbackTitle: String
    ): ParsedBook {
        val pkg = EpubMetadataParser.parsePackage(archive, fallbackTitle)
        val result = EpubTocParser.buildChapters(pkg, archive)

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
     */
    fun extractCover(epubFile: File, coverPath: String?, outputFile: File): Boolean {
        if (coverPath == null) return false
        return EpubArchive.open(epubFile).use { archive ->
            extractCover(archive, coverPath, outputFile)
        }
    }

    /**
     * 从已就绪的归档容器中以零内存拷贝流式管道提取封面图片至文件。
     *
     * 先写入同目录临时文件再原子改名为终态路径：解压异常或进程中被并发读取时，
     * 终态封面文件要么完整存在，要么完全不存在，杜绝库预检 (`length() > 0`) 命中半截文件后永不重试。
     */
    fun extractCover(archive: EpubArchive, coverPath: String?, outputFile: File): Boolean {
        if (coverPath == null || coverPath.endsWith(".svg", ignoreCase = true) || !archive.hasEntry(coverPath)) return false
        val parent = outputFile.parentFile ?: return false
        parent.mkdirs()
        // 唯一临时名：同一本书的封面可能被多个调用方并发请求，共享临时名会写入互相覆盖
        val tempFile = File.createTempFile("${outputFile.name}.", TEMP_FILE_SUFFIX, parent)
        return try {
            val written = archive.useEntryStream(coverPath) { input ->
                FileOutputStream(tempFile).use { out ->
                    input.copyTo(out)
                    out.fd.sync()
                }
                true
            } ?: false
            if (!written || tempFile.length() == 0L) {
                tempFile.delete()
                return false
            }
            try {
                Files.move(
                    tempFile.toPath(),
                    outputFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
                true
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    tempFile.toPath(),
                    outputFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
                true
            }
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }
    }

    /**
     * 从已就绪的归档容器中极速嗅探封面并导出，规避全量元数据解析开销。
     */
    fun extractCover(archive: EpubArchive, outputFile: File): Boolean {
        val coverPath = EpubMetadataParser.findCoverPath(archive)
        return extractCover(archive, coverPath, outputFile)
    }

    /**
     * 极速提取章节资源路径列表中的首段可见纯文本摘要。
     * 采用流式标签跳过扫描，提取满足目标长度即刻短路返回，消除 DOM 树构建开销。
     */
    fun extractChapterSnippet(
        archive: EpubArchive,
        resourcePaths: List<String>,
        maxLength: Int
    ): String {
        for (path in resourcePaths) {
            val entryName = archive.extractEntryPath(path)
            if (!archive.hasEntry(entryName)) continue
            val text = extractFirstVisibleText(archive.readTextPrefix(entryName), maxLength)
            if (text.isNotEmpty()) return text
        }
        return ""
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
