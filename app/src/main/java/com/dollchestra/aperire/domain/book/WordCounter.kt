package com.dollchestra.aperire.domain.book

import java.io.InputStream

/**
 * 零分配流式词素字数统计引擎（支持纯文本、UTF-8 字节流与 HTML/XHTML 流）：
 * - 中日韩表意字（CJK）、假名、谚文：单字计 1；
 * - 连续拉丁字母/数字（含 `2.0`、`don't`、`e-mail` 等内部连接）：计 1 个词素；
 * - 空白、控制符、标点及 HTML 标签/注释/实体/`<head>`/`<script>`/`<style>`/`<rt>` 均不计入。
 */
object WordCounter {

    private const val CLS_SEP: Byte = 0
    private const val CLS_WORD: Byte = 1
    private const val CLS_JOIN: Byte = 2

    private const val NON_ASCII_SEP = 0
    private const val NON_ASCII_CJK = 1
    private const val NON_ASCII_WORD = 2
    private const val NON_ASCII_JOIN = 3

    private const val STREAM_BUFFER_SIZE = 16 * 1024

    private val ASCII_CLASS = ByteArray(128).apply {
        for (c in '0'..'9') this[c.code] = CLS_WORD
        for (c in 'A'..'Z') this[c.code] = CLS_WORD
        for (c in 'a'..'z') this[c.code] = CLS_WORD
        this['.'.code] = CLS_JOIN
        this['\''.code] = CLS_JOIN
        this['-'.code] = CLS_JOIN
    }

    fun countWords(text: CharSequence?): Long {
        if (text.isNullOrEmpty()) return 0L
        val state = CounterState()
        val len = text.length
        var i = 0
        while (i < len) {
            val ch = text[i++]
            val code = ch.code
            if (code < 128) {
                state.pushAscii(code)
            } else {
                val cp = if (Character.isHighSurrogate(ch) && i < len && Character.isLowSurrogate(text[i])) {
                    Character.toCodePoint(ch, text[i++])
                } else {
                    code
                }
                state.pushNonAscii(cp)
            }
        }
        return state.count
    }

    fun countWords(chars: CharArray, offset: Int, length: Int): Long {
        if (length <= 0) return 0L
        val state = CounterState()
        val end = offset + length
        var i = offset
        while (i < end) {
            val ch = chars[i++]
            val code = ch.code
            if (code < 128) {
                state.pushAscii(code)
            } else {
                val cp = if (Character.isHighSurrogate(ch) && i < end && Character.isLowSurrogate(chars[i])) {
                    Character.toCodePoint(ch, chars[i++])
                } else {
                    code
                }
                state.pushNonAscii(cp)
            }
        }
        return state.count
    }

    fun countUtf8Bytes(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size - offset): Long {
        if (length <= 0) return 0L
        val state = CounterState()
        val end = offset + length
        var i = offset
        while (i < end) {
            val sb = bytes[i].toInt()
            if (sb >= 0) {
                state.pushAscii(sb)
                i++
            } else {
                i = decodeAndPushUtf8(bytes, i, end, sb and 0xFF, state)
            }
        }
        return state.count
    }

    /**
     * 零分配流式扫描 UTF-8 HTML/XHTML 字节流；遇到非法 UTF-8 序列返回 `-1L`。
     */
    fun countHtmlUtf8Stream(
        input: InputStream,
        buffer: ByteArray = ByteArray(STREAM_BUFFER_SIZE)
    ): Long {
        val scanner = HtmlScanner()
        var read = input.read(buffer)
        while (read > 0) {
            if (!scanner.feedUtf8(buffer, 0, read)) return -1L
            read = input.read(buffer)
        }
        return if (scanner.finishUtf8()) scanner.count else -1L
    }

    /**
     * 零分配扫描 UTF-8 HTML/XHTML 字节数组；遇到非法 UTF-8 序列返回 `-1L`。
     */
    fun countHtmlUtf8Bytes(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size - offset): Long {
        if (length <= 0) return 0L
        val scanner = HtmlScanner()
        if (!scanner.feedUtf8(bytes, offset, offset + length)) return -1L
        return if (scanner.finishUtf8()) scanner.count else -1L
    }

    /**
     * 针对已解码字符串的单遍 HTML/XHTML 字数统计（零 DOM 分配）。
     */
    fun countHtml(html: CharSequence?): Long {
        if (html.isNullOrEmpty()) return 0L
        val scanner = HtmlScanner()
        scanner.scanChars(html)
        return scanner.count
    }

    private fun decodeAndPushUtf8(
        bytes: ByteArray,
        i: Int,
        end: Int,
        b0: Int,
        state: CounterState
    ): Int {
        return when {
            (b0 and 0xF0) == 0xE0 && i + 2 < end -> {
                val cp = ((b0 and 0x0F) shl 12) or
                    ((bytes[i + 1].toInt() and 0x3F) shl 6) or
                    (bytes[i + 2].toInt() and 0x3F)
                state.pushNonAscii(cp)
                i + 3
            }
            (b0 and 0xE0) == 0xC0 && i + 1 < end -> {
                val cp = ((b0 and 0x1F) shl 6) or (bytes[i + 1].toInt() and 0x3F)
                state.pushNonAscii(cp)
                i + 2
            }
            (b0 and 0xF8) == 0xF0 && i + 3 < end -> {
                val cp = ((b0 and 0x07) shl 18) or
                    ((bytes[i + 1].toInt() and 0x3F) shl 12) or
                    ((bytes[i + 2].toInt() and 0x3F) shl 6) or
                    (bytes[i + 3].toInt() and 0x3F)
                state.pushNonAscii(cp)
                i + 4
            }
            else -> {
                state.breakWord()
                i + 1
            }
        }
    }

    private fun isFullWidthAlnum(cp: Int): Boolean =
        cp in 0xFF10..0xFF19 || cp in 0xFF21..0xFF3A || cp in 0xFF41..0xFF5A

    private fun isExtendedCjkOrKana(cp: Int): Boolean =
        cp in 0x3040..0x30FF || cp in 0x3400..0x4DBF || cp in 0xAC00..0xD7AF

    private fun isCompatCjk(cp: Int): Boolean =
        cp in 0xF900..0xFAFF || cp in 0x20000..0x2FA1F

    private fun classifyNonAscii(cp: Int): Int = when {
        cp in 0x4E00..0x9FA5 -> NON_ASCII_CJK
        cp in 0x3000..0x303F -> if (cp == 0x3007) NON_ASCII_CJK else NON_ASCII_SEP
        cp in 0xFF00..0xFFEF -> if (isFullWidthAlnum(cp)) NON_ASCII_WORD else NON_ASCII_SEP
        cp == 0x2019 -> NON_ASCII_JOIN
        cp in 0x2000..0x206F -> NON_ASCII_SEP
        isExtendedCjkOrKana(cp) || isCompatCjk(cp) -> NON_ASCII_CJK
        Character.isLetterOrDigit(cp) -> NON_ASCII_WORD
        else -> NON_ASCII_SEP
    }

    private class CounterState {
        var count: Long = 0L
        var inWord: Boolean = false
        var pendingJoin: Boolean = false

        fun pushAscii(b: Int) {
            when (ASCII_CLASS[b]) {
                CLS_WORD -> {
                    if (!inWord) {
                        count++
                        inWord = true
                    }
                    pendingJoin = false
                }
                CLS_JOIN -> if (inWord && !pendingJoin) pendingJoin = true else breakWord()
                else -> breakWord()
            }
        }

        fun pushNonAscii(cp: Int) {
            if (cp in 0x4E00..0x9FA5) {
                count++
                inWord = false
                pendingJoin = false
                return
            }
            when (classifyNonAscii(cp)) {
                NON_ASCII_CJK -> {
                    count++
                    breakWord()
                }
                NON_ASCII_WORD -> {
                    if (!inWord) {
                        count++
                        inWord = true
                    }
                    pendingJoin = false
                }
                NON_ASCII_JOIN -> if (inWord && !pendingJoin) pendingJoin = true else breakWord()
                else -> breakWord()
            }
        }

        fun breakWord() {
            inWord = false
            pendingJoin = false
        }
    }

    private class HtmlScanner {
        private val counter = CounterState()
        val count: Long get() = counter.count

        private var utf8Expected = 0
        private var utf8Cp = 0
        private var state = ST_TEXT
        private var quoteChar = 0
        private var tagNameLen = 0
        private val tagName = ByteArray(16)
        private var isClosingTag = false
        private var tagSelfClosing = false
        private var skipDepth = 0
        private var skipTagId = SKIP_NONE
        private var commentStage = 0
        private var entityLen = 0
        private val entityBuf = ByteArray(12)

        fun feedUtf8(bytes: ByteArray, start: Int, end: Int): Boolean {
            var i = start
            while (i < end) {
                i = stepUtf8Chunk(bytes, i, end)
                if (i < 0) return false
            }
            return true
        }

        private fun stepUtf8Chunk(bytes: ByteArray, index: Int, end: Int): Int {
            if (utf8Expected > 0) {
                val b = bytes[index].toInt() and 0xFF
                if ((b and 0xC0) != 0x80) return -1
                utf8Cp = (utf8Cp shl 6) or (b and 0x3F)
                if (--utf8Expected == 0 && isActiveText()) counter.pushNonAscii(utf8Cp)
                return index + 1
            }
            if (isActiveText()) {
                return scanTextUtf8(bytes, index, end)
            }
            val sb = bytes[index].toInt()
            return if (sb >= 0) {
                stepAscii(sb)
                index + 1
            } else if (beginUtf8(sb and 0xFF)) {
                index + 1
            } else {
                -1
            }
        }

        private fun scanTextUtf8(bytes: ByteArray, start: Int, end: Int): Int {
            val ascii = ASCII_CLASS
            var cCount = counter.count
            var cInWord = counter.inWord
            var cPendingJoin = counter.pendingJoin
            var i = start
            var keepScanning = true

            while (i < end && keepScanning) {
                val sb = bytes[i].toInt()
                when {
                    sb == '<'.code -> {
                        i++
                        openTag()
                        keepScanning = false
                    }
                    sb == '&'.code -> {
                        i++
                        state = ST_ENTITY
                        entityLen = 0
                        keepScanning = false
                    }
                    sb >= 0 -> {
                        i++
                        when (ascii[sb]) {
                            CLS_WORD -> {
                                if (!cInWord) cCount++
                                cInWord = true
                                cPendingJoin = false
                            }
                            CLS_JOIN -> {
                                cPendingJoin = cInWord && !cPendingJoin
                                cInWord = cPendingJoin
                            }
                            else -> {
                                cInWord = false
                                cPendingJoin = false
                            }
                        }
                    }
                    else -> {
                        val b0 = sb and 0xFF
                        if ((b0 and 0xF0) == 0xE0 && i + 2 < end) {
                            val b1 = bytes[i + 1].toInt() and 0xFF
                            val b2 = bytes[i + 2].toInt() and 0xFF
                            if ((b1 and 0xC0) != 0x80 || (b2 and 0xC0) != 0x80) return -1
                            val cp = ((b0 and 0x0F) shl 12) or ((b1 and 0x3F) shl 6) or (b2 and 0x3F)
                            i += 3
                            if (cp in 0x4E00..0x9FA5) {
                                cCount++
                                cInWord = false
                                cPendingJoin = false
                            } else {
                                counter.count = cCount
                                counter.inWord = cInWord
                                counter.pendingJoin = cPendingJoin
                                counter.pushNonAscii(cp)
                                cCount = counter.count
                                cInWord = counter.inWord
                                cPendingJoin = counter.pendingJoin
                            }
                        } else {
                            if (!beginUtf8(b0)) return -1
                            i++
                            keepScanning = false
                        }
                    }
                }
            }

            counter.count = cCount
            counter.inWord = cInWord
            counter.pendingJoin = cPendingJoin
            return i
        }

        private fun beginUtf8(b0: Int): Boolean = when {
            (b0 and 0xE0) == 0xC0 && b0 >= 0xC2 -> {
                utf8Cp = b0 and 0x1F
                utf8Expected = 1
                true
            }
            (b0 and 0xF0) == 0xE0 -> {
                utf8Cp = b0 and 0x0F
                utf8Expected = 2
                true
            }
            (b0 and 0xF8) == 0xF0 && b0 <= 0xF4 -> {
                utf8Cp = b0 and 0x07
                utf8Expected = 3
                true
            }
            else -> false
        }

        fun finishUtf8(): Boolean = utf8Expected == 0

        fun scanChars(html: CharSequence) {
            val len = html.length
            var i = 0
            while (i < len) {
                val ch = html[i++]
                val code = ch.code
                if (code >= 128) {
                    if (isActiveText()) {
                        val cp = if (Character.isHighSurrogate(ch) && i < len && Character.isLowSurrogate(html[i])) {
                            Character.toCodePoint(ch, html[i++])
                        } else {
                            code
                        }
                        counter.pushNonAscii(cp)
                    }
                } else if (isActiveText() && code != '<'.code && code != '&'.code) {
                    counter.pushAscii(code)
                } else {
                    stepAscii(code)
                }
            }
        }

        private fun isActiveText(): Boolean = state == ST_TEXT && skipDepth == 0

        private fun openTag() {
            state = ST_TAG_OPEN
            tagNameLen = 0
            isClosingTag = false
            tagSelfClosing = false
        }

        private fun stepAscii(b: Int) {
            when (state) {
                ST_TEXT -> stepText(b)
                ST_ENTITY -> stepEntity(b)
                ST_TAG_OPEN -> stepTagOpen(b)
                ST_BANG -> stepBang(b)
                ST_COMMENT -> stepComment(b)
                ST_TAG_NAME -> stepTagName(b)
                ST_TAG_BODY -> stepTagBody(b)
                ST_TAG_QUOTE -> if (b == quoteChar) state = ST_TAG_BODY
            }
        }

        private fun stepText(b: Int) {
            when (b) {
                '<'.code -> openTag()
                '&'.code -> if (skipDepth == 0) {
                    state = ST_ENTITY
                    entityLen = 0
                }
                else -> if (skipDepth == 0) counter.pushAscii(b)
            }
        }

        private fun stepEntity(b: Int) {
            when {
                b == ';'.code -> {
                    resolveEntity()
                    state = ST_TEXT
                }
                b == '<'.code -> {
                    counter.breakWord()
                    openTag()
                }
                b <= ' '.code || entityLen >= entityBuf.size -> {
                    counter.breakWord()
                    state = ST_TEXT
                }
                else -> entityBuf[entityLen++] = b.toByte()
            }
        }

        private fun stepTagOpen(b: Int) {
            when (b) {
                '/'.code -> {
                    isClosingTag = true
                    state = ST_TAG_NAME
                }
                '!'.code -> {
                    state = ST_BANG
                    commentStage = 0
                }
                '?'.code -> state = ST_TAG_BODY
                '>'.code -> state = ST_TEXT
                else -> if (b in 'a'.code..'z'.code || b in 'A'.code..'Z'.code) {
                    tagName[0] = toLowerAscii(b)
                    tagNameLen = 1
                    state = ST_TAG_NAME
                } else {
                    state = ST_TEXT
                }
            }
        }

        private fun stepBang(b: Int) {
            when (b) {
                '-'.code -> if (++commentStage == 2) {
                    state = ST_COMMENT
                    commentStage = 0
                }
                '>'.code -> state = ST_TEXT
                else -> state = ST_TAG_BODY
            }
        }

        private fun stepComment(b: Int) {
            when {
                b == '-'.code -> if (commentStage < 2) commentStage++
                b == '>'.code && commentStage == 2 -> {
                    state = ST_TEXT
                    commentStage = 0
                }
                else -> commentStage = 0
            }
        }

        private fun stepTagName(b: Int) {
            when {
                b == '>'.code -> {
                    finishTag()
                    state = ST_TEXT
                }
                b == '/'.code -> {
                    tagSelfClosing = true
                    state = ST_TAG_BODY
                }
                b <= ' '.code -> state = ST_TAG_BODY
                tagNameLen < tagName.size -> tagName[tagNameLen++] = toLowerAscii(b)
            }
        }

        private fun stepTagBody(b: Int) {
            when (b) {
                '"'.code, '\''.code -> {
                    quoteChar = b
                    state = ST_TAG_QUOTE
                }
                '/'.code -> tagSelfClosing = true
                '>'.code -> {
                    finishTag()
                    state = ST_TEXT
                }
                else -> if (b > ' '.code) tagSelfClosing = false
            }
        }

        private fun finishTag() {
            val tagId = matchSkipTagId(tagName, tagNameLen)
            if (tagId != SKIP_NONE) {
                updateSkipDepth(tagId)
                counter.breakWord()
                return
            }
            if (!isInlineTag(tagName, tagNameLen)) counter.breakWord()
        }

        private fun updateSkipDepth(tagId: Int) {
            if (isClosingTag) {
                if (skipDepth > 0 && skipTagId == tagId && --skipDepth == 0) {
                    skipTagId = SKIP_NONE
                }
            } else if (!tagSelfClosing) {
                if (skipDepth == 0) {
                    skipTagId = tagId
                    skipDepth = 1
                } else if (skipTagId == tagId) {
                    skipDepth++
                }
            }
        }

        private fun resolveEntity() {
            val len = entityLen
            if (len <= 0) {
                counter.breakWord()
                return
            }
            if (entityBuf[0] == '#'.code.toByte()) {
                val cp = parseNumericEntity(entityBuf, len)
                when {
                    cp in 1..127 -> counter.pushAscii(cp)
                    cp >= 128 -> counter.pushNonAscii(cp)
                    else -> counter.breakWord()
                }
                return
            }
            if (isApostropheEntity(entityBuf, len)) {
                counter.pushAscii('\''.code)
            } else {
                counter.breakWord()
            }
        }
    }

    private fun isApostropheEntity(buf: ByteArray, len: Int): Boolean = when (len) {
        4 -> buf.eqAscii("apos")
        5 -> buf.eqAscii("rsquo")
        else -> false
    }

    private const val ST_TEXT = 0
    private const val ST_TAG_OPEN = 1
    private const val ST_TAG_NAME = 2
    private const val ST_TAG_BODY = 3
    private const val ST_TAG_QUOTE = 4
    private const val ST_BANG = 5
    private const val ST_COMMENT = 6
    private const val ST_ENTITY = 7

    private const val SKIP_NONE = 0
    private const val SKIP_HEAD = 1
    private const val SKIP_SCRIPT = 2
    private const val SKIP_STYLE = 3
    private const val SKIP_RT = 4

    private fun toLowerAscii(b: Int): Byte =
        (if (b in 'A'.code..'Z'.code) b + 32 else b).toByte()

    private fun matchSkipTagId(name: ByteArray, len: Int): Int = when (len) {
        2 -> if (name.eqAscii("rt")) SKIP_RT else SKIP_NONE
        4 -> if (name.eqAscii("head")) SKIP_HEAD else SKIP_NONE
        5 -> if (name.eqAscii("style")) SKIP_STYLE else SKIP_NONE
        6 -> if (name.eqAscii("script")) SKIP_SCRIPT else SKIP_NONE
        else -> SKIP_NONE
    }

    private fun isInlineTag(name: ByteArray, len: Int): Boolean = when (len) {
        1 -> name[0].toInt().toChar() in "abiusq"
        2 -> name.eqAscii("em") || name.eqAscii("rb") || name.eqAscii("rp")
        3 -> name.eqAscii("sup") || name.eqAscii("sub") || name.eqAscii("bdi")
        4 -> isFourCharInlineTag(name)
        5 -> name.eqAscii("small")
        6 -> name.eqAscii("strong")
        else -> false
    }

    private fun isFourCharInlineTag(name: ByteArray): Boolean =
        name.eqAscii("span") || name.eqAscii("ruby") || name.eqAscii("mark") || name.eqAscii("code")

    private fun ByteArray.eqAscii(target: String): Boolean {
        for (i in target.indices) {
            if (this[i].toInt() != target[i].code) return false
        }
        return true
    }

    private fun parseNumericEntity(buf: ByteArray, len: Int): Int {
        if (len < 2) return -1
        val isHex = buf[1] == 'x'.code.toByte() || buf[1] == 'X'.code.toByte()
        val start = if (isHex) 2 else 1
        if (start >= len) return -1
        var value = 0
        for (i in start until len) {
            val digit = parseEntityDigit(buf[i].toInt() and 0xFF, isHex)
            if (digit < 0) return -1
            value = value * (if (isHex) 16 else 10) + digit
            if (value > 0x10FFFF) return -1
        }
        return value
    }

    private fun parseEntityDigit(b: Int, isHex: Boolean): Int = when {
        b in '0'.code..'9'.code -> b - '0'.code
        isHex && b in 'a'.code..'f'.code -> b - 'a'.code + 10
        isHex && b in 'A'.code..'F'.code -> b - 'A'.code + 10
        else -> -1
    }
}
