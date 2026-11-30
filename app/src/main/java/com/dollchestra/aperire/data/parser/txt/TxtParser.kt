package com.dollchestra.aperire.data.parser.txt

import android.os.ParcelFileDescriptor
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
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.SequenceInputStream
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
    private const val LINE_READER_BUFFER_SIZE = 64 * 1024
    private const val INITIAL_LINE_BYTES_CAPACITY = 512
    private const val MAX_TITLE_LENGTH = 50
    private const val MAX_TITLE_UTF8_BYTES = MAX_TITLE_LENGTH * 4 + 32
    private const val UTF8_BOM = "\uFEFF"

    fun parseBook(file: File, fallbackTitle: String): ParsedBook =
        FileInputStream(file).use { stream ->
            parseBookFromStream(stream, file.length(), fallbackTitle)
        }

    fun parseBook(
        pfd: ParcelFileDescriptor,
        fileSize: Long,
        fallbackTitle: String
    ): ParsedBook {
        val stream = FileInputStream(pfd.fileDescriptor)
        stream.channel.position(0L)
        return parseBookFromStream(stream, fileSize, fallbackTitle)
    }

    /**
     * 单次流式解析纯文本输入源的章节元数据与分章索引（前 8KB 采样测编码后无缝续读全文）。
     */
    fun parseBook(
        inputStreamProvider: () -> InputStream,
        fileSize: Long,
        fallbackTitle: String
    ): ParsedBook = inputStreamProvider().use { stream ->
        parseBookFromStream(stream, fileSize, fallbackTitle)
    }

    private fun parseBookFromStream(
        stream: InputStream,
        fileSize: Long,
        fallbackTitle: String
    ): ParsedBook {
        val sampleSize = fileSize.coerceIn(0L, CHARSET_SAMPLE_SIZE.toLong()).toInt()
        val sampleBytes = ByteArray(sampleSize)
        var bytesRead = 0
        while (bytesRead < sampleSize) {
            val r = stream.read(sampleBytes, bytesRead, sampleSize - bytesRead)
            if (r <= 0) break
            bytesRead += r
        }
        val actualSample = if (bytesRead == sampleSize) sampleBytes else sampleBytes.copyOf(bytesRead)
        val detectedCharset = detectCharset(actualSample)

        val fullStream = if (bytesRead > 0) {
            SequenceInputStream(ByteArrayInputStream(actualSample), stream)
        } else {
            stream
        }
        val chaptersResult = extractChaptersWithCount(fullStream, detectedCharset)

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
     * 流式扫描文本分章索引，精准计算每行的物理字节边界并零分配统计全书与各章字数。
     */
    internal fun extractChaptersWithCount(
        inputStream: InputStream,
        charset: Charset
    ): TxtChaptersResult {
        val chapters = mutableListOf<Chapter>()
        val lineReader = ByteLineReader(inputStream, charset)
        val isUtf8 = charset == Charsets.UTF_8

        var state = ChapterScanState.SeekingFirstContent
        var currentTitle = "序言"
        var currentStartOffset = 0L
        var currentBytes = 0L
        var currentChapterWords = 0L
        var totalBytesRead = 0L
        var chapterIndex = 0
        var totalWordCount = 0L

        while (lineReader.readNextLine()) {
            val lineBytes = lineReader.lastLineByteCount
            val lineWords: Long
            val isBlankLine: Boolean
            val matchedTitle: String?

            if (isUtf8) {
                val slice = lineReader.currentBytes
                val sliceOffset = lineReader.currentByteOffset
                val sliceLen = lineReader.currentByteLength
                lineWords = WordCounter.countUtf8Bytes(slice, sliceOffset, sliceLen)
                isBlankLine = isBlankUtf8(slice, sliceOffset, sliceLen)
                matchedTitle = if (!isBlankLine && sliceLen <= MAX_TITLE_UTF8_BYTES) {
                    matchChapterTitle(lineReader.decodeCurrentUtf8Line())
                } else {
                    null
                }
            } else {
                val charLen = lineReader.decodeCurrentToChars()
                val chars = lineReader.charBuffer
                lineWords = WordCounter.countWords(chars, 0, charLen)
                val firstNonWs = findFirstNonWhitespace(chars, charLen)
                isBlankLine = firstNonWs < 0
                matchedTitle = if (!isBlankLine) {
                    val lastNonWs = findLastNonWhitespace(chars, firstNonWs, charLen)
                    val trimmedLen = lastNonWs - firstNonWs + 1
                    if (trimmedLen <= MAX_TITLE_LENGTH && isPossibleChapterStart(chars[firstNonWs])) {
                        matchChapterTitle(String(chars, firstNonWs, trimmedLen))
                    } else {
                        null
                    }
                } else {
                    null
                }
            }

            totalWordCount += lineWords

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
                ChapterScanState.InPrologue, ChapterScanState.InChapter -> {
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
            }

            totalBytesRead += lineBytes
        }

        val finalIndex = if (state == ChapterScanState.SeekingFirstContent) 0 else chapterIndex
        chapters.add(
            Chapter(
                bookId = 0L,
                index = finalIndex,
                title = currentTitle,
                startByteOffset = if (state == ChapterScanState.SeekingFirstContent) 0L else currentStartOffset,
                byteLength = if (state == ChapterScanState.SeekingFirstContent) totalBytesRead else currentBytes,
                resourcePath = "chapter_${finalIndex}.html",
                charCount = if (state == ChapterScanState.SeekingFirstContent) totalWordCount else currentChapterWords
            )
        )

        return TxtChaptersResult(chapters, totalWordCount)
    }

    private fun isBlankUtf8(bytes: ByteArray, offset: Int, length: Int): Boolean {
        var i = offset
        val end = offset + length
        while (i < end) {
            val b0 = bytes[i].toInt() and 0xFF
            when {
                b0 <= 0x20 -> i++
                // U+3000 全角空格 (E3 80 80) 或 UTF-8 BOM (EF BB BF)
                b0 == 0xE3 && i + 2 < end &&
                    (bytes[i + 1].toInt() and 0xFF) == 0x80 &&
                    (bytes[i + 2].toInt() and 0xFF) == 0x80 -> i += 3
                b0 == 0xEF && i + 2 < end &&
                    (bytes[i + 1].toInt() and 0xFF) == 0xBB &&
                    (bytes[i + 2].toInt() and 0xFF) == 0xBF -> i += 3
                else -> return false
            }
        }
        return true
    }

    private fun findFirstNonWhitespace(chars: CharArray, length: Int): Int {
        for (i in 0 until length) {
            val c = chars[i]
            if (!c.isWhitespace() && c.code != 0xFEFF) return i
        }
        return -1
    }

    private fun findLastNonWhitespace(chars: CharArray, start: Int, length: Int): Int {
        for (i in length - 1 downTo start) {
            val c = chars[i]
            if (!c.isWhitespace() && c.code != 0xFEFF) return i
        }
        return start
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

        var currentBytes: ByteArray = buffer
            private set
        var currentByteOffset: Int = 0
            private set
        var currentByteLength: Int = 0
            private set
        var lastLineByteCount: Long = 0L
            private set

        private val isUtf16Le = charset == Charsets.UTF_16LE
        private val isUtf16Be = charset == Charsets.UTF_16BE
        private val decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE)
        var charBuffer = CharArray(INITIAL_LINE_BYTES_CAPACITY)
            private set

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

        fun readNextLine(): Boolean {
            if (isEof && bufferPos >= bufferLimit) return false

            lineLen = 0
            lastLineByteCount = 0L

            if (isUtf16Le || isUtf16Be) {
                readUtf16Line()
                if (lastLineByteCount == 0L && isEof) return false
                var contentLen = lineLen
                if (isUtf16Le) {
                    if (contentLen >= 2 && lineBuffer[contentLen - 2] == '\r'.code.toByte() && lineBuffer[contentLen - 1] == 0.toByte()) {
                        contentLen -= 2
                    }
                } else {
                    if (contentLen >= 2 && lineBuffer[contentLen - 2] == 0.toByte() && lineBuffer[contentLen - 1] == '\r'.code.toByte()) {
                        contentLen -= 2
                    }
                }
                currentBytes = lineBuffer
                currentByteOffset = 0
                currentByteLength = contentLen
                return true
            }

            if (!readSingleByteDelimitedLine()) return false
            if (currentByteLength >= 1 && currentBytes[currentByteOffset + currentByteLength - 1] == '\r'.code.toByte()) {
                currentByteLength -= 1
            }
            return true
        }

        private fun hasUtf8Bom(bytes: ByteArray, offset: Int, len: Int): Boolean {
            if (len < 3) return false
            return (bytes[offset].toInt() and 0xFF) == 0xEF &&
                (bytes[offset + 1].toInt() and 0xFF) == 0xBB &&
                (bytes[offset + 2].toInt() and 0xFF) == 0xBF
        }

        fun decodeCurrentUtf8Line(): String {
            var offset = currentByteOffset
            var len = currentByteLength
            if (hasUtf8Bom(currentBytes, offset, len)) {
                offset += 3
                len -= 3
            }
            return if (len <= 0) "" else String(currentBytes, offset, len, Charsets.UTF_8)
        }

        fun decodeCurrentToChars(): Int {
            if (currentByteLength <= 0) return 0
            val maxChars = (currentByteLength * decoder.maxCharsPerByte()).toInt() + 2
            if (charBuffer.size < maxChars) {
                var newCap = charBuffer.size * 2
                while (newCap < maxChars) newCap *= 2
                charBuffer = CharArray(newCap)
            }
            decoder.reset()
            val inBuf = ByteBuffer.wrap(currentBytes, currentByteOffset, currentByteLength)
            val outBuf = java.nio.CharBuffer.wrap(charBuffer)
            decoder.decode(inBuf, outBuf, true)
            decoder.flush(outBuf)
            val len = outBuf.position()
            if (len > 0 && charBuffer[0].code == 0xFEFF) {
                System.arraycopy(charBuffer, 1, charBuffer, 0, len - 1)
                return len - 1
            }
            return len
        }

        private fun readSingleByteDelimitedLine(): Boolean {
            var copied = false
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
                    lastLineByteCount += (len + 1)
                    if (!copied) {
                        currentBytes = buffer
                        currentByteOffset = bufferPos
                        currentByteLength = len
                    } else {
                        appendRangeToLine(buffer, bufferPos, len)
                        currentBytes = lineBuffer
                        currentByteOffset = 0
                        currentByteLength = lineLen
                    }
                    bufferPos = newlineIdx + 1
                    return true
                } else {
                    val len = bufferLimit - bufferPos
                    appendRangeToLine(buffer, bufferPos, len)
                    copied = true
                    lastLineByteCount += len
                    bufferPos = bufferLimit
                }
            }
            if (lastLineByteCount == 0L) return false
            currentBytes = lineBuffer
            currentByteOffset = 0
            currentByteLength = lineLen
            return true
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
