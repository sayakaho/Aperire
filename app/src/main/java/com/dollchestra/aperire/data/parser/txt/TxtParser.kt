package com.dollchestra.aperire.data.parser.txt

import android.content.Context
import com.dollchestra.aperire.data.parser.BookParser
import com.dollchestra.aperire.data.parser.ParsedBook
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.domain.reader.ReaderBlock
import com.dollchestra.aperire.domain.reader.TextType
import com.dollchestra.aperire.domain.reader.service.WordCounter
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.regex.Pattern

/**
 * TXT 纯文本小说分章、字符编码探测与正文块切片解析器。
 *
 * 职责与业务边界：
 * - 负责纯文本字符集（BOM / UTF-8 / GB18030 / UTF-16）智能嗅探；
 * - 负责基于正则特征的流式轻量分章、全书字数统计与物理字节偏移计算；
 * - 负责将章节纯文本切片包装为阅读器消费的 [ReaderBlock] 富文本块；
 * - 不负责纯文本离线排版测量与翻页切片（由 TextPaginator 负责）。
 *
 * 生命周期与托管约束：
 * - 全局静态无状态单例对象（`object`）。
 *
 * 并发与线程安全模型：
 * - 内部正则与常量不可变，所有解析函数均为线程安全实现，调用方应调度在 `Dispatchers.IO` 上执行。
 */
object TxtParser : BookParser {

    private const val CHARSET_SAMPLE_SIZE = 8192
    private const val LINE_READER_BUFFER_SIZE = 16384
    private const val MAX_TITLE_LENGTH = 50

    override fun canParse(extension: String): Boolean =
        extension.equals("txt", ignoreCase = true)

    override suspend fun parseBook(file: File, bookId: Long, fallbackTitle: String): ParsedBook {
        return parseBook(
            inputStreamProvider = { FileInputStream(file) },
            fileSize = file.length(),
            bookId = bookId,
            fallbackTitle = fallbackTitle
        )
    }

    /**
     * 流式解析纯文本输入源的章节元数据与分章索引。
     *
     * @param inputStreamProvider 提供原始字节流的供应器闭包
     * @param fileSize 文本文件物理字节总大小
     * @param bookId 预分配的数据库图书主键 ID
     * @param fallbackTitle 备用书名
     * @return 解析完成的书籍结构快照 [ParsedBook]
     */
    suspend fun parseBook(
        inputStreamProvider: () -> InputStream,
        fileSize: Long,
        bookId: Long,
        fallbackTitle: String
    ): ParsedBook {
        val sampleSize = fileSize.coerceAtMost(CHARSET_SAMPLE_SIZE.toLong()).toInt()
        val sampleBytes = ByteArray(sampleSize)
        inputStreamProvider().use { it.read(sampleBytes) }
        val detectedCharset = detectCharset(sampleBytes)

        val chaptersResult = inputStreamProvider().use { input ->
            extractChaptersWithCount(input, bookId, detectedCharset)
        }

        return ParsedBook(
            title = fallbackTitle,
            format = BookFormat.TXT.extension,
            charset = detectedCharset.name(),
            bookUuid = java.util.UUID.randomUUID().toString(),
            wordCount = chaptersResult.wordCount,
            chapters = chaptersResult.chapters,
            tocTree = chaptersResult.chapters.map { ch ->
                TocNode(
                    id = "ch_${ch.index}",
                    title = ch.title,
                    level = 0,
                    targetChapterIndex = ch.index
                )
            }
        )
    }

    suspend fun loadChapterBlocks(file: File, book: Book, chapter: Chapter): List<ReaderBlock> {
        return loadChapterBlocks(
            inputStreamProvider = { FileInputStream(file) },
            charsetName = book.charset,
            chapter = chapter
        )
    }

    suspend fun loadChapterBlocks(context: Context, book: Book, chapter: Chapter): List<ReaderBlock> {
        val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, book.fileUri)
        return if (sandboxFile != null) {
            loadChapterBlocks(sandboxFile, book, chapter)
        } else {
            loadChapterBlocks(
                inputStreamProvider = { BookStorageHelper.openInputStream(context, book.fileUri) },
                charsetName = book.charset,
                chapter = chapter
            )
        }
    }

    /**
     * 根据章节物理字节偏移精准定位并读取该章节的正文内容块。
     *
     * @param inputStreamProvider 原始流提供闭包
     * @param charsetName 文本编码名称（如 "UTF-8"、"GB18030"）
     * @param chapter 目标章节实体（包含字节起止偏移与长度）
     * @return 切分后的段落块列表 [ReaderBlock]
     */
    fun loadChapterBlocks(
        inputStreamProvider: () -> InputStream,
        charsetName: String,
        chapter: Chapter
    ): List<ReaderBlock> {
        val charset = Charset.forName(charsetName)
        val bytes = ByteArray(chapter.byteLength.toInt())
        var totalRead = 0
        inputStreamProvider().use { stream ->
            var remainingToSkip = chapter.startByteOffset
            while (remainingToSkip > 0) {
                val skipped = stream.skip(remainingToSkip)
                if (skipped <= 0) {
                    if (stream.read() == -1) break
                    remainingToSkip -= 1
                } else {
                    remainingToSkip -= skipped
                }
            }
            require(remainingToSkip == 0L) { "Failed to seek to chapter start offset: remaining $remainingToSkip bytes" }
            while (totalRead < bytes.size) {
                val read = stream.read(bytes, totalRead, bytes.size - totalRead)
                if (read == -1) break
                totalRead += read
            }
        }
        val rawText = String(bytes, 0, totalRead, charset)
        return parseContentToBlocks(rawText)
    }

    private val CHAPTER_PATTERNS = listOf(
        Pattern.compile("""^\s*(第[0-9零一二两三四五六七八九十百千万]+[章节回卷折篇集幕部节].{0,40})\s*$"""),
        Pattern.compile("""^\s*(Chapter\s+[0-9]+.{0,40})\s*$""", Pattern.CASE_INSENSITIVE),
        Pattern.compile("""^\s*(楔子|序章|尾声|番外|后记|前言|引子)\s*$""")
    )

    /**
     * 智能探测输入字节序列的字符编码。
     * 优先匹配 BOM 签名，其次使用严格 UTF-8 解码采样，解码失败时回退为 GB18030。
     *
     * @param sampleBytes 采样字节数组
     * @return 探测到的 [Charset]
     */
    internal fun detectCharset(sampleBytes: ByteArray): Charset {
        require(sampleBytes.isNotEmpty()) { "Sample bytes must not be empty" }

        // 1. 检查常见 BOM
        if (sampleBytes.size >= 3 &&
            sampleBytes[0] == 0xEF.toByte() &&
            sampleBytes[1] == 0xBB.toByte() &&
            sampleBytes[2] == 0xBF.toByte()
        ) {
            return Charsets.UTF_8
        }
        if (sampleBytes.size >= 2) {
            if (sampleBytes[0] == 0xFF.toByte() && sampleBytes[1] == 0xFE.toByte()) {
                return Charsets.UTF_16LE
            }
            if (sampleBytes[0] == 0xFE.toByte() && sampleBytes[1] == 0xFF.toByte()) {
                return Charsets.UTF_16BE
            }
        }

        // 2. 尝试将采样字节使用严格 UTF-8 解码
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)

        val byteBuffer = ByteBuffer.wrap(sampleBytes)
        return try {
            decoder.decode(byteBuffer)
            Charsets.UTF_8
        } catch (_: Exception) {
            Charset.forName("GB18030")
        }
    }

    /**
     * 校验指定文本行是否符合章节标题的正则特征。
     *
     * @param line 待检测的文本行
     * @return 提取出的纯净章节标题字符串，未匹配返回 null
     */
    internal fun matchChapterTitle(line: String): String? {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_TITLE_LENGTH) return null
        for (pattern in CHAPTER_PATTERNS) {
            val matcher = pattern.matcher(trimmed)
            if (matcher.matches()) {
                return matcher.group(1)?.trim()
            }
        }
        return null
    }

    /**
     * TXT 分章扫描与字数统计聚合数据模型。
     */
    data class TxtChaptersResult(
        val chapters: List<Chapter>,
        val wordCount: Long
    )

    /**
     * 流式扫描文本分章索引，精准计算每行的物理字节边界并统计全书字数。
     *
     * @param inputStream 原始输入字节流
     * @param bookId 预分配的图书主键 ID
     * @param charset 文本采用的字符编码
     * @return 包含分章列表与字数统计的聚合结果 [TxtChaptersResult]
     */
    internal fun extractChaptersWithCount(
        inputStream: InputStream,
        bookId: Long,
        charset: Charset
    ): TxtChaptersResult {
        val chapters = mutableListOf<Chapter>()
        val lineReader = ByteLineReader(inputStream)

        var currentTitle = "序言"
        var currentStartOffset = 0L
        var currentBytes = 0L
        var currentChapterWords = 0L
        var totalBytesRead = 0L
        var chapterIndex = 0
        var totalWordCount = 0L

        while (true) {
            val lineResult = lineReader.readLine(charset) ?: break
            val lineContent = lineResult.first
            val lineBytes = lineResult.second
            val lineWords = WordCounter.countWords(lineContent).toLong()
            totalWordCount += lineWords
            val matchedTitle = matchChapterTitle(lineContent)

            if (matchedTitle != null) {
                // 如果之前已经有累积内容，封装为一个章节
                if (currentBytes > 0) {
                    chapters.add(
                        Chapter(
                            bookId = bookId,
                            index = chapterIndex++,
                            title = currentTitle,
                            startByteOffset = currentStartOffset,
                            byteLength = currentBytes,
                            resourcePath = null,
                            charCount = currentChapterWords
                        )
                    )
                    currentStartOffset = totalBytesRead
                    currentBytes = 0L
                    currentChapterWords = 0L
                }
                currentTitle = matchedTitle
            }

            currentBytes += lineBytes
            currentChapterWords += lineWords
            totalBytesRead += lineBytes
        }

        // 最后一章
        if (currentBytes > 0 || chapters.isEmpty()) {
            chapters.add(
                Chapter(
                    bookId = bookId,
                    index = chapterIndex,
                    title = currentTitle,
                    startByteOffset = currentStartOffset,
                    byteLength = currentBytes,
                    resourcePath = null,
                    charCount = currentChapterWords
                )
            )
        }

        return TxtChaptersResult(chapters, totalWordCount)
    }

    private class ByteLineReader(private val inputStream: InputStream) {
        private val buffer = ByteArray(LINE_READER_BUFFER_SIZE)
        private var bufferPos = 0
        private var bufferLimit = 0
        private var isEof = false
        private val lineBytesStream = java.io.ByteArrayOutputStream(256)

        fun readLine(charset: Charset): Pair<String, Long>? {
            if (isEof && bufferPos >= bufferLimit) return null

            lineBytesStream.reset()
            var totalBytesCount = 0L

            while (true) {
                if (bufferPos >= bufferLimit) {
                    if (isEof) break
                    bufferLimit = inputStream.read(buffer)
                    bufferPos = 0
                    if (bufferLimit <= 0) {
                        isEof = true
                        break
                    }
                }

                var newlineIdx = -1
                for (i in bufferPos until bufferLimit) {
                    if (buffer[i] == '\n'.code.toByte()) {
                        newlineIdx = i
                        break
                    }
                }

                if (newlineIdx != -1) {
                    val len = newlineIdx - bufferPos
                    if (len > 0) {
                        lineBytesStream.write(buffer, bufferPos, len)
                    }
                    totalBytesCount += (len + 1)
                    bufferPos = newlineIdx + 1
                    break
                } else {
                    val len = bufferLimit - bufferPos
                    if (len > 0) {
                        lineBytesStream.write(buffer, bufferPos, len)
                        totalBytesCount += len
                    }
                    bufferPos = bufferLimit
                }
            }

            if (totalBytesCount == 0L && isEof) return null

            val rawLine = lineBytesStream.toByteArray()
            val lineLength = if (rawLine.isNotEmpty() && rawLine.last() == '\r'.code.toByte()) {
                rawLine.size - 1
            } else {
                rawLine.size
            }
            var text = String(rawLine, 0, lineLength, charset)
            if (text.startsWith("\uFEFF")) {
                text = text.substring(1)
            }
            return Pair(text, totalBytesCount)
        }
    }

    /**
     * 将章节纯文本切分为结构化富文本内容块 [ReaderBlock]。
     *
     * @param rawContent 章节全部纯文本内容
     * @return 包含标题和段落的富文本块列表
     */
    internal fun parseContentToBlocks(rawContent: String): List<ReaderBlock> {
        val lines = rawContent.lines()
        val blocks = mutableListOf<ReaderBlock>()
        var isFirstNonBlank = true

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            // 首个非空行如果与章节标题特征相符，渲染为 Title
            val titleMatch = matchChapterTitle(line)
            if (isFirstNonBlank && titleMatch != null) {
                blocks.add(
                    ReaderBlock.Text(
                        content = titleMatch,
                        type = TextType.Title
                    )
                )
            } else {
                // 正文段落默认缩进两全角空格
                val formattedParagraph = "　　$line"
                blocks.add(
                    ReaderBlock.Text(
                        content = formattedParagraph,
                        type = TextType.Paragraph
                    )
                )
            }
            isFirstNonBlank = false
        }

        return blocks
    }
}
