package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.domain.model.Chapter
import com.dollchestra.aperire.domain.model.Book
import com.dollchestra.aperire.domain.model.BookFormat
import com.dollchestra.aperire.domain.model.TocNode
import com.dollchestra.aperire.domain.text.WordCounter
import java.io.FileInputStream

import com.dollchestra.aperire.domain.model.ReaderBlock
import com.dollchestra.aperire.domain.model.TextType
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.regex.Pattern

object TxtParser : BookParser {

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

    suspend fun parseBook(
        inputStreamProvider: () -> InputStream,
        fileSize: Long,
        bookId: Long,
        fallbackTitle: String
    ): ParsedBook {
        val sampleSize = fileSize.coerceAtMost(8192).toInt()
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

    override suspend fun loadChapterBlocks(file: File, book: Book, chapter: Chapter): List<ReaderBlock> {
        return loadChapterBlocks(
            inputStreamProvider = { FileInputStream(file) },
            charsetName = book.charset,
            chapter = chapter
        )
    }

    override suspend fun loadChapterBlocks(context: android.content.Context, book: Book, chapter: Chapter): List<ReaderBlock> {
        val sandboxFile = com.dollchestra.aperire.data.repository.BookStorageHelper.getSandboxFileOrNull(context, book.fileUri)
        return if (sandboxFile != null) {
            loadChapterBlocks(sandboxFile, book, chapter)
        } else {
            loadChapterBlocks(
                inputStreamProvider = { com.dollchestra.aperire.data.repository.BookStorageHelper.openInputStream(context, book.fileUri) },
                charsetName = book.charset,
                chapter = chapter
            )
        }
    }

    fun loadChapterBlocks(
        inputStreamProvider: () -> InputStream,
        charsetName: String,
        chapter: Chapter
    ): List<ReaderBlock> {
        val charset = Charset.forName(charsetName)
        val bytes = ByteArray(chapter.byteLength.toInt())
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
            var totalRead = 0
            while (totalRead < bytes.size) {
                val read = stream.read(bytes, totalRead, bytes.size - totalRead)
                if (read == -1) break
                totalRead += read
            }
        }
        val rawText = String(bytes, charset)
        return parseContentToBlocks(rawText)
    }


    private val CHAPTER_PATTERNS = listOf(
        Pattern.compile("""^\s*(第[0-9零一二两三四五六七八九十百千万]+[章节回卷折篇集幕部节].{0,40})\s*$"""),
        Pattern.compile("""^\s*(Chapter\s+[0-9]+.{0,40})\s*$""", Pattern.CASE_INSENSITIVE),
        Pattern.compile("""^\s*(楔子|序章|尾声|番外|后记|前言|引子)\s*$""")
    )

    /**
     * 智能探测输入流的字符编码，优先通过 BOM，其次通过 UTF-8 严格解码采样
     */
    fun detectCharset(sampleBytes: ByteArray): Charset {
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
            // 绝大多数非 UTF-8 中文小说均为 GB18030 / GBK
            Charset.forName("GB18030")
        }
    }

    /**
     * 判断某一行是否为章节标题
     */
    fun matchChapterTitle(line: String): String? {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.length > 50) return null
        for (pattern in CHAPTER_PATTERNS) {
            val matcher = pattern.matcher(trimmed)
            if (matcher.matches()) {
                return matcher.group(1)?.trim()
            }
        }
        return null
    }

data class TxtChaptersResult(
    val chapters: List<Chapter>,
    val wordCount: Long
)

    /**
     * 流式扫描文本分章索引，精准计算每行的物理字节边界并统计全书字数
     */
    fun extractChaptersWithCount(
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
        private val buffer = ByteArray(16384)
        private var bufferPos = 0
        private var bufferLimit = 0
        private var isEof = false

        fun readLine(charset: Charset): Pair<String, Long>? {
            if (isEof && bufferPos >= bufferLimit) return null

            val lineBytesStream = java.io.ByteArrayOutputStream()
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

                val b = buffer[bufferPos++]
                totalBytesCount++
                if (b == '\n'.code.toByte()) {
                    break
                } else {
                    lineBytesStream.write(b.toInt())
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
     * 将章节纯文本切分为富文本块集合
     */
    fun parseContentToBlocks(rawContent: String): List<ReaderBlock> {
        val lines = rawContent.lines()
        val blocks = mutableListOf<ReaderBlock>()

        for ((index, rawLine) in lines.withIndex()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            // 首行如果与章节标题特征相符，渲染为 Title
            val titleMatch = matchChapterTitle(line)
            if (index == 0 && titleMatch != null) {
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
        }

        return blocks
    }
}
