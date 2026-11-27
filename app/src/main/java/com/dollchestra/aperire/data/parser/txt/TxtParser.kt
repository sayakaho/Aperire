package com.dollchestra.aperire.data.parser.txt

import com.dollchestra.aperire.data.parser.ParsedBook
import com.dollchestra.aperire.data.parser.trimIncompleteUtf8TrailingBytes
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.domain.book.WordCounter
import com.dollchestra.aperire.domain.reader.BookSearchMatch
import com.dollchestra.aperire.domain.reader.BookSearchSnippetExtractor
import com.dollchestra.aperire.domain.reader.ChapterBundlePayload
import com.dollchestra.aperire.domain.reader.ReaderJson
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.regex.Pattern

/**
 * TXT 纯文本小说分章、字符编码探测与正文 HTML 解析器。
 */
object TxtParser {

    private const val CHARSET_SAMPLE_SIZE = 8192
    private const val LINE_READER_BUFFER_SIZE = 16384
    private const val INITIAL_LINE_BYTES_CAPACITY = 256
    private const val MAX_TITLE_LENGTH = 50
    private const val UTF8_BOM = "\uFEFF"

    fun parseBook(file: File, fallbackTitle: String): ParsedBook {
        return parseBook(
            inputStreamProvider = { FileInputStream(file) },
            fileSize = file.length(),
            fallbackTitle = fallbackTitle
        )
    }

    /**
     * 流式解析纯文本输入源的章节元数据与分章索引。
     */
    fun parseBook(
        inputStreamProvider: () -> InputStream,
        fileSize: Long,
        fallbackTitle: String
    ): ParsedBook {
        val sampleSize = fileSize.coerceIn(0L, CHARSET_SAMPLE_SIZE.toLong()).toInt()
        val sampleBytes = ByteArray(sampleSize)
        var bytesRead = 0
        if (sampleSize > 0) {
            inputStreamProvider().use { stream ->
                while (bytesRead < sampleSize) {
                    val r = stream.read(sampleBytes, bytesRead, sampleSize - bytesRead)
                    if (r <= 0) break
                    bytesRead += r
                }
            }
        }
        val actualSample = if (bytesRead == sampleSize) sampleBytes else sampleBytes.copyOf(bytesRead)
        val detectedCharset = detectCharset(actualSample)

        val chaptersResult = inputStreamProvider().use { input ->
            extractChaptersWithCount(input, detectedCharset)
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

    fun loadChapterHtml(
        channel: FileChannel,
        charsetName: String,
        chapter: Chapter
    ): String {
        val charset = Charset.forName(charsetName)
        val targetSize = chapter.byteLength.toInt()
        val buffer = ByteBuffer.allocate(targetSize)
        var totalRead = 0
        var currentPos = chapter.startByteOffset
        while (totalRead < targetSize) {
            val read = channel.read(buffer, currentPos)
            if (read == -1) break
            totalRead += read
            currentPos += read
        }
        val rawText = String(buffer.array(), 0, totalRead, charset)
        return parseContentToHtml(rawText, chapter.index)
    }

    fun loadChapterBundleJson(
        channel: FileChannel,
        charsetName: String,
        chapter: Chapter
    ): String {
        val sectionHtml = loadChapterHtml(channel, charsetName, chapter)
        return encodeChapterBundleJson(chapter.index, sectionHtml)
    }

    fun encodeChapterBundleJson(chapterIndex: Int, sectionHtml: String): String {
        val payload = ChapterBundlePayload(
            chapterIndex = chapterIndex,
            sectionHtml = sectionHtml
        )
        return ReaderJson.encodeToString(ChapterBundlePayload.serializer(), payload)
    }

    fun loadChapterHtml(
        inputStreamProvider: () -> InputStream,
        charsetName: String,
        chapter: Chapter
    ): String {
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
        return parseContentToHtml(rawText, chapter.index)
    }

    fun loadChapterSnippet(
        channel: FileChannel,
        charsetName: String,
        chapter: Chapter,
        maxLength: Int = 50
    ): String {
        val targetSize = minOf(4096L, chapter.byteLength).toInt()
        if (targetSize <= 0 || maxLength <= 0) return ""
        val charset = Charset.forName(charsetName)
        val buffer = ByteBuffer.allocate(targetSize)
        var totalRead = 0
        var currentPos = chapter.startByteOffset
        while (totalRead < targetSize) {
            val read = channel.read(buffer, currentPos)
            if (read == -1) break
            totalRead += read
            currentPos += read
        }
        val rawText = String(buffer.array(), 0, totalRead, charset)
        return extractSnippet(rawText, maxLength)
    }

    fun loadChapterSnippet(
        inputStreamProvider: () -> InputStream,
        charsetName: String,
        chapter: Chapter,
        maxLength: Int = 50
    ): String {
        val targetSize = minOf(4096L, chapter.byteLength).toInt()
        if (targetSize <= 0 || maxLength <= 0) return ""
        val charset = Charset.forName(charsetName)
        val bytes = ByteArray(targetSize)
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
            if (remainingToSkip != 0L) return ""
            while (totalRead < bytes.size) {
                val read = stream.read(bytes, totalRead, bytes.size - totalRead)
                if (read == -1) break
                totalRead += read
            }
        }
        val rawText = String(bytes, 0, totalRead, charset)
        return extractSnippet(rawText, maxLength)
    }

    fun extractChapterBlocks(
        channel: FileChannel,
        charsetName: String,
        chapter: Chapter
    ): List<String> {
        if (chapter.byteLength <= 0L) return emptyList()
        val rawText = readChapterRawText(channel, charsetName, chapter)
        // Mirrors parseContentToHtml so each non-blank line maps 1:1 to a rendered DOM blockIndex.
        return rawText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
    }

    private fun readChapterRawText(
        channel: FileChannel,
        charsetName: String,
        chapter: Chapter
    ): String {
        val charset = Charset.forName(charsetName)
        val targetSize = chapter.byteLength.toInt()
        val buffer = ByteBuffer.allocate(targetSize)
        var totalRead = 0
        var currentPos = chapter.startByteOffset
        while (totalRead < targetSize) {
            val read = channel.read(buffer, currentPos)
            if (read == -1) break
            totalRead += read
            currentPos += read
        }
        return String(buffer.array(), 0, totalRead, charset).removePrefix("\uFEFF")
    }

    fun searchChapter(
        channel: FileChannel,
        charsetName: String,
        chapter: Chapter,
        query: String,
        maxMatches: Int
    ): List<BookSearchMatch> {
        if (query.isEmpty() || maxMatches <= 0 || chapter.byteLength <= 0L) return emptyList()
        val rawText = readChapterRawText(channel, charsetName, chapter)
        if (rawText.indexOf(query, ignoreCase = true) < 0) return emptyList()

        // Mirrors parseContentToHtml so each non-blank line maps 1:1 to a rendered DOM blockIndex.
        val blocks = rawText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
        return BookSearchSnippetExtractor.findMatchesInBlocks(
            chapterIndex = chapter.index,
            chapterTitle = chapter.title,
            blocks = blocks,
            query = query,
            maxMatches = maxMatches
        )
    }

    fun wrapHtmlDocument(chapterTitle: String, sectionHtml: String): String {
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"/><title>${escapeHtml(chapterTitle)}</title></head><body>$sectionHtml</body></html>"
    }

    internal fun escapeHtml(text: String): String {
        return buildString(text.length) {
            for (c in text) {
                when (c) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    '\'' -> append("&#39;")
                    else -> append(c)
                }
            }
        }
    }

    internal fun parseContentToHtml(rawContent: String, chapterIndex: Int): String {
        val content = rawContent.removePrefix(UTF8_BOM)
        val bodyContent = buildString {
            var isFirstNonBlank = true
            for (rawLine in content.lineSequence()) {
                val line = rawLine.trim()
                if (line.isEmpty()) continue

                val matchedTitle = matchChapterTitle(line)
                if (isFirstNonBlank && matchedTitle != null) {
                    append("<h2>").append(escapeHtml(matchedTitle)).append("</h2>")
                } else {
                    append("<p>").append(escapeHtml(line)).append("</p>")
                }
                isFirstNonBlank = false
            }
        }
        return "<section class=\"mr-chapter\" id=\"chapter-$chapterIndex\" data-chapter-index=\"$chapterIndex\">$bodyContent</section>"
    }

    private fun extractSnippet(rawContent: String, maxLength: Int): String {
        val content = rawContent.removePrefix(UTF8_BOM)
        var isFirstNonBlank = true
        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            val matchedTitle = matchChapterTitle(line)
            if (isFirstNonBlank && matchedTitle != null) {
                isFirstNonBlank = false
                continue
            }
            return line.take(maxLength)
        }
        return ""
    }

    private val CHAPTER_PATTERNS = listOf(
        Pattern.compile("""^\s*(第[0-9零一二两三四五六七八九十百千万]+[章节回卷折篇集幕部].{0,40})\s*$"""),
        Pattern.compile("""^\s*(Chapter\s+[0-9]+.{0,40})\s*$""", Pattern.CASE_INSENSITIVE),
        Pattern.compile("""^\s*(楔子|序章|尾声|番外|后记|前言|引子)\s*$""")
    )

    private fun isPossibleChapterStart(c: Char): Boolean = when (c) {
        '第', 'C', 'c', '楔', '序', '尾', '番', '后', '前', '引' -> true
        else -> false
    }

    /**
     * 智能探测输入字节序列的字符编码。
     * 优先匹配 BOM 签名，其次使用严格 UTF-8 解码采样，解码失败时回退为 GB18030。
     */
    internal fun detectCharset(sampleBytes: ByteArray): Charset {
        if (sampleBytes.isEmpty()) return Charsets.UTF_8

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

        val validUtf8Len = trimIncompleteUtf8TrailingBytes(sampleBytes)
        val testBytes = if (validUtf8Len == sampleBytes.size) sampleBytes else sampleBytes.copyOf(validUtf8Len)

        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)

        val byteBuffer = ByteBuffer.wrap(testBytes)
        return try {
            decoder.decode(byteBuffer)
            Charsets.UTF_8
        } catch (_: Exception) {
            Charset.forName("GB18030")
        }
    }

    /**
     * 校验指定文本行是否符合章节标题的正则特征。
     */
    internal fun matchChapterTitle(line: String): String? {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_TITLE_LENGTH) return null
        if (!isPossibleChapterStart(trimmed[0])) return null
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

    private enum class ChapterScanState {
        SeekingFirstContent,
        InPrologue,
        InChapter
    }

    /**
     * 流式扫描文本分章索引，精准计算每行的物理字节边界并统计全书字数。
     */
    internal fun extractChaptersWithCount(
        inputStream: InputStream,
        charset: Charset
    ): TxtChaptersResult {
        val chapters = mutableListOf<Chapter>()
        val lineReader = ByteLineReader(inputStream, charset)

        var state = ChapterScanState.SeekingFirstContent
        var currentTitle = "序言"
        var currentStartOffset = 0L
        var currentBytes = 0L
        var currentChapterWords = 0L
        var totalBytesRead = 0L
        var chapterIndex = 0
        var totalWordCount = 0L

        while (true) {
            val lineContent = lineReader.readNextLine() ?: break
            val lineBytes = lineReader.lastLineByteCount
            val lineWords = WordCounter.countWords(lineContent)
            totalWordCount += lineWords
            val matchedTitle = matchChapterTitle(lineContent)
            val isBlankLine = lineContent.isBlank()

            when (state) {
                ChapterScanState.SeekingFirstContent -> {
                    if (matchedTitle != null) {
                        currentTitle = matchedTitle
                        currentStartOffset = 0L
                        currentBytes = totalBytesRead + lineBytes
                        currentChapterWords = lineWords
                        state = ChapterScanState.InChapter
                    } else if (!isBlankLine) {
                        currentStartOffset = 0L
                        currentBytes = totalBytesRead + lineBytes
                        currentChapterWords = lineWords
                        state = ChapterScanState.InPrologue
                    }
                }
                ChapterScanState.InPrologue -> {
                    if (matchedTitle != null) {
                        val chIndex = chapterIndex++
                        chapters.add(
                            Chapter(
                                bookId = 0L,
                                index = chIndex,
                                title = currentTitle,
                                startByteOffset = currentStartOffset,
                                byteLength = currentBytes,
                                resourcePath = "chapter_${chIndex}.html",
                                charCount = currentChapterWords
                            )
                        )
                        currentTitle = matchedTitle
                        currentStartOffset = totalBytesRead
                        currentBytes = lineBytes
                        currentChapterWords = lineWords
                        state = ChapterScanState.InChapter
                    } else {
                        currentBytes += lineBytes
                        currentChapterWords += lineWords
                    }
                }
                ChapterScanState.InChapter -> {
                    if (matchedTitle != null) {
                        val chIndex = chapterIndex++
                        chapters.add(
                            Chapter(
                                bookId = 0L,
                                index = chIndex,
                                title = currentTitle,
                                startByteOffset = currentStartOffset,
                                byteLength = currentBytes,
                                resourcePath = "chapter_${chIndex}.html",
                                charCount = currentChapterWords
                            )
                        )
                        currentTitle = matchedTitle
                        currentStartOffset = totalBytesRead
                        currentBytes = lineBytes
                        currentChapterWords = lineWords
                    } else {
                        currentBytes += lineBytes
                        currentChapterWords += lineWords
                    }
                }
            }

            totalBytesRead += lineBytes
        }

        when (state) {
            ChapterScanState.SeekingFirstContent -> {
                chapters.add(
                    Chapter(
                        bookId = 0L,
                        index = 0,
                        title = currentTitle,
                        startByteOffset = 0L,
                        byteLength = totalBytesRead,
                        resourcePath = "chapter_0.html",
                        charCount = totalWordCount
                    )
                )
            }
            ChapterScanState.InPrologue, ChapterScanState.InChapter -> {
                chapters.add(
                    Chapter(
                        bookId = 0L,
                        index = chapterIndex,
                        title = currentTitle,
                        startByteOffset = currentStartOffset,
                        byteLength = currentBytes,
                        resourcePath = "chapter_${chapterIndex}.html",
                        charCount = currentChapterWords
                    )
                )
            }
        }

        return TxtChaptersResult(chapters, totalWordCount)
    }

    private class ByteLineReader(
        private val inputStream: InputStream,
        private val charset: Charset
    ) {
        private val buffer = ByteArray(LINE_READER_BUFFER_SIZE)
        private var bufferPos = 0
        private var bufferLimit = 0
        private var isEof = false

        private var lineBuffer = ByteArray(INITIAL_LINE_BYTES_CAPACITY)
        private var lineLen = 0

        var lastLineByteCount: Long = 0L
            private set

        private val isUtf16Le = charset == Charsets.UTF_16LE
        private val isUtf16Be = charset == Charsets.UTF_16BE

        private fun appendToLine(b: Byte) {
            if (lineLen >= lineBuffer.size) {
                lineBuffer = lineBuffer.copyOf(lineBuffer.size * 2)
            }
            lineBuffer[lineLen++] = b
        }

        private fun appendRangeToLine(src: ByteArray, offset: Int, length: Int) {
            if (length <= 0) return
            if (lineLen + length > lineBuffer.size) {
                var newCap = lineBuffer.size * 2
                while (newCap < lineLen + length) newCap *= 2
                lineBuffer = lineBuffer.copyOf(newCap)
            }
            System.arraycopy(src, offset, lineBuffer, lineLen, length)
            lineLen += length
        }

        fun readNextLine(): String? {
            if (isEof && bufferPos >= bufferLimit) return null

            lineLen = 0
            lastLineByteCount = 0L

            if (isUtf16Le || isUtf16Be) {
                readUtf16Line()
            } else {
                readSingleByteDelimitedLine()
            }

            if (lastLineByteCount == 0L && isEof) return null

            var contentLen = lineLen
            if (isUtf16Le) {
                if (contentLen >= 2 && lineBuffer[contentLen - 2] == '\r'.code.toByte() && lineBuffer[contentLen - 1] == 0.toByte()) {
                    contentLen -= 2
                }
            } else if (isUtf16Be) {
                if (contentLen >= 2 && lineBuffer[contentLen - 2] == 0.toByte() && lineBuffer[contentLen - 1] == '\r'.code.toByte()) {
                    contentLen -= 2
                }
            } else {
                if (contentLen >= 1 && lineBuffer[contentLen - 1] == '\r'.code.toByte()) {
                    contentLen -= 1
                }
            }

            var text = String(lineBuffer, 0, contentLen, charset)
            if (text.isNotEmpty() && text[0].code == 0xFEFF) {
                text = text.substring(1)
            }
            return text
        }

        private fun readSingleByteDelimitedLine() {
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
                    appendRangeToLine(buffer, bufferPos, len)
                    lastLineByteCount += (len + 1)
                    bufferPos = newlineIdx + 1
                    break
                } else {
                    val len = bufferLimit - bufferPos
                    appendRangeToLine(buffer, bufferPos, len)
                    lastLineByteCount += len
                    bufferPos = bufferLimit
                }
            }
        }

        private fun readNextByte(): Int {
            if (bufferPos >= bufferLimit) {
                if (isEof) return -1
                bufferLimit = inputStream.read(buffer)
                bufferPos = 0
                if (bufferLimit <= 0) {
                    isEof = true
                    return -1
                }
            }
            return buffer[bufferPos++].toInt() and 0xFF
        }

        private fun readUtf16Line() {
            while (true) {
                val b0 = readNextByte()
                if (b0 == -1) break
                val b1 = readNextByte()
                if (b1 == -1) {
                    appendToLine(b0.toByte())
                    lastLineByteCount += 1L
                    break
                }
                lastLineByteCount += 2L
                val isLf = if (isUtf16Le) {
                    b0 == '\n'.code && b1 == 0
                } else {
                    b0 == 0 && b1 == '\n'.code
                }
                if (isLf) break
                appendToLine(b0.toByte())
                appendToLine(b1.toByte())
            }
        }
    }
}
