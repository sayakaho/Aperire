package com.dollchestra.aperire.domain.library

import java.text.Collator

private const val MAX_EXTENSION_LENGTH = 6
private const val MAX_ROMAN_NUMERAL_VALUE = 39
private const val SMALL_DIGIT_UNIT_TEN = 10L
private const val SMALL_DIGIT_UNIT_HUNDRED = 100L
private const val SMALL_DIGIT_UNIT_THOUSAND = 1_000L
private const val LARGE_UNIT_TEN_THOUSAND = 10_000L

private const val VOLUME_PREFIX_QUANTIFIERS = "卷册冊部篇集话話回章辑輯季"
private const val VOLUME_SUFFIX_QUANTIFIERS = "卷册冊部篇集话話回章辑輯季"
private const val ORDER_WORD_QUANTIFIERS = "卷册冊部篇集编編"
private const val OPENING_BRACKETS = "([【〔〈《「『"
private const val CLOSING_BRACKETS = ")]】〕〉》」』"
private const val SEPARATOR_CHARS = " \t\n\r-_·•:：/\\|.,，。、"
private const val ROMAN_FOLLOW_DELIMITERS = ":：-_—–/卷册冊部篇集话話回章辑輯季"

private val ROMAN_PREFIX_KEYWORDS = setOf("vol", "volume", "part", "book", "act", "no", "chapter", "ch", "ep")

/**
 * 剥离文件名末尾常见扩展名（要求扩展名含 ASCII 字母，避免误截 `Vol.2` 或 `v1.5` 中的数字后缀）。
 */
internal fun stripFileNameExtension(fileName: String): String {
    val trimmed = fileName.trim()
    if (trimmed.isEmpty()) return ""
    val dotIndex = trimmed.lastIndexOf('.')
    if (dotIndex <= 0 || dotIndex == trimmed.lastIndex) return trimmed
    val ext = trimmed.substring(dotIndex + 1)
    val looksLikeExtension = ext.length in 1..MAX_EXTENSION_LENGTH &&
        ext.any { it in 'a'..'z' || it in 'A'..'Z' } &&
        ext.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }
    return if (looksLikeExtension) trimmed.substring(0, dotIndex).trimEnd() else trimmed
}

/**
 * 书架自然排序文本比较：将 NFKC 归一化后的字符串拆分为文本段与数值段逐段比较。
 *
 * 数值段覆盖阿拉伯数字（含单段小数）、语境限定的中文数字（`第X卷`、`卷X`、括号数字）、
 * 语境限定的序位词（`上/中/下`、`前/中/后`）及独立罗马数字，避免误伤普通汉字词素与英文单词。
 */
internal fun compareNaturalBookshelfText(
    keyA: String,
    keyB: String,
    collator: Collator?,
): Int {
    val tokensA = tokenizeNaturalSortKey(keyA)
    val tokensB = tokenizeNaturalSortKey(keyB)
    val minSize = minOf(tokensA.size, tokensB.size)
    for (i in 0 until minSize) {
        val cmp = compareNaturalSortTokens(tokensA[i], tokensB[i], collator)
        if (cmp != 0) return cmp
    }
    if (tokensA.size != tokensB.size) {
        return tokensA.size.compareTo(tokensB.size)
    }
    val collatorTie = collator?.compare(keyA, keyB) ?: 0
    return if (collatorTie != 0) collatorTie else String.CASE_INSENSITIVE_ORDER.compare(keyA, keyB)
}

internal sealed interface NaturalSortToken {
    data class Text(val value: String) : NaturalSortToken
    data class Number(val wholeDigits: String, val fractionDigits: String = "") : NaturalSortToken
}

private fun compareNaturalSortTokens(
    a: NaturalSortToken,
    b: NaturalSortToken,
    collator: Collator?,
): Int = when {
    a is NaturalSortToken.Number && b is NaturalSortToken.Number -> compareNumericTokens(a, b)
    a is NaturalSortToken.Number -> -1
    b is NaturalSortToken.Number -> 1
    else -> {
        val textA = (a as NaturalSortToken.Text).value
        val textB = (b as NaturalSortToken.Text).value
        collator?.compare(textA, textB) ?: String.CASE_INSENSITIVE_ORDER.compare(textA, textB)
    }
}

private fun compareNumericTokens(a: NaturalSortToken.Number, b: NaturalSortToken.Number): Int {
    if (a.wholeDigits.length != b.wholeDigits.length) {
        return a.wholeDigits.length.compareTo(b.wholeDigits.length)
    }
    val wholeCmp = a.wholeDigits.compareTo(b.wholeDigits)
    if (wholeCmp != 0) return wholeCmp
    return a.fractionDigits.compareTo(b.fractionDigits)
}

internal fun tokenizeNaturalSortKey(input: String): List<NaturalSortToken> {
    if (input.isEmpty()) return emptyList()
    val tokens = ArrayList<NaturalSortToken>(8)
    val textBuf = StringBuilder()
    var index = 0

    fun flushText() {
        if (textBuf.isNotEmpty()) {
            tokens.add(NaturalSortToken.Text(textBuf.toString()))
            textBuf.setLength(0)
        }
    }

    while (index < input.length) {
        val match = tryReadNumericToken(input, index)
        if (match != null) {
            flushText()
            tokens.add(match.token)
            index = match.nextIndex
        } else {
            textBuf.append(input[index])
            index++
        }
    }
    flushText()
    return tokens
}

private fun tryReadNumericToken(input: String, index: Int): TokenMatch? {
    val ch = input[index]
    return when {
        ch in '0'..'9' -> readAsciiNumberToken(input, index)
        isChineseNumeralChar(ch) -> tryReadContextualChineseNumber(input, index)
        isOrderPositionWord(ch) -> tryReadContextualOrderWord(input, index)
        isRomanDigitChar(ch) -> tryReadContextualRomanNumeral(input, index)
        else -> null
    }
}

private data class TokenMatch(
    val token: NaturalSortToken.Number,
    val nextIndex: Int,
)

private fun readAsciiNumberToken(input: String, start: Int): TokenMatch {
    var end = start
    while (end < input.length && input[end] in '0'..'9') {
        end++
    }
    val wholeRaw = input.substring(start, end)
    var nextIndex = end
    var fractionRaw = ""

    // 仅将独立单段 `<int>.<frac>`（前后均无多余 `.digits`）解析为小数，确保 `第1卷 < 第1.5卷 < 第2卷` 且不破坏 `1.2.10`。
    val precededByDotSegment = start >= 2 && input[start - 1] == '.' && input[start - 2] in '0'..'9'
    if (!precededByDotSegment && hasDotDigitsAt(input, end)) {
        var fracEnd = end + 1
        while (fracEnd < input.length && input[fracEnd] in '0'..'9') {
            fracEnd++
        }
        if (!hasDotDigitsAt(input, fracEnd)) {
            fractionRaw = input.substring(end + 1, fracEnd)
            nextIndex = fracEnd
        }
    }

    val normalizedWhole = wholeRaw.trimStart('0').ifEmpty { "0" }
    val normalizedFraction = fractionRaw.trimEnd('0')
    return TokenMatch(NaturalSortToken.Number(normalizedWhole, normalizedFraction), nextIndex)
}

private fun tryReadContextualChineseNumber(input: String, start: Int): TokenMatch? {
    var end = start
    while (end < input.length && isChineseNumeralChar(input[end])) {
        end++
    }
    val raw = input.substring(start, end)
    if (!hasChineseOrdinalContext(input, start, end)) return null
    val value = parseChineseNumber(raw) ?: return null
    return TokenMatch(NaturalSortToken.Number(value.toString()), end)
}

private fun hasChineseOrdinalContext(input: String, start: Int, end: Int): Boolean {
    val prevNonSpace = findPrevNonSpaceIndex(input, start)
    val prevChar = prevNonSpace?.let { input[it] }
    val nextNonSpace = findNextNonSpaceIndex(input, end)
    val nextChar = nextNonSpace?.let { input[it] }

    // 1. 紧跟「第」：第一卷、第十二册、第 三 部、第十一
    if (prevChar == '第' && start - prevNonSpace <= 2) {
        return true
    }

    // 2. 括号包裹：三体（一）、某某[十二]
    if (start > 0 && end < input.length &&
        isMatchingBracketPair(input[start - 1], input[end])
    ) {
        return true
    }

    // 3. 前缀卷次量词：卷一、卷十二、册三（后方须到边界，避免误伤「卷入一件事」）
    if (prevChar != null && prevChar in VOLUME_PREFIX_QUANTIFIERS && start - prevNonSpace <= 2) {
        val afterEndsCleanly = end == input.length || isRightBoundary(input[end])
        if (afterEndsCleanly) return true
    }

    // 4. 后缀卷次量词：三体 一卷、某某 三册（前方须有边界，且量词后到边界）
    if (nextChar != null && nextChar in VOLUME_SUFFIX_QUANTIFIERS && nextNonSpace - end <= 1) {
        val beforeBoundary = start == 0 || isLeftBoundary(input[start - 1])
        val afterQuantifierEnds = nextNonSpace + 1 == input.length || isRightBoundary(input[nextNonSpace + 1])
        if (beforeBoundary && afterQuantifierEnds) return true
    }

    return false
}

private fun tryReadContextualOrderWord(input: String, start: Int): TokenMatch? {
    val ch = input[start]
    val rank = orderPositionRank(ch) ?: return null
    val end = start + 1

    // 1. 括号包裹：（上）、（中）、（下）、（前）、（后）
    val inBrackets = start > 0 && end < input.length && isMatchingBracketPair(input[start - 1], input[end])
    if (inBrackets) {
        return TokenMatch(NaturalSortToken.Number(rank.toString()), end)
    }

    // 2. 紧跟卷次量词：上卷、中册、下篇、前编、后编（前方须边界，量词后须边界）
    val beforeBoundary = start == 0 || isLeftBoundary(input[start - 1])
    val nextChar = input.getOrNull(end)
    if (beforeBoundary && nextChar != null && nextChar in ORDER_WORD_QUANTIFIERS) {
        val afterQuantifierEnds = end + 1 == input.length || isRightBoundary(input[end + 1])
        if (afterQuantifierEnds) {
            return TokenMatch(NaturalSortToken.Number(rank.toString()), end)
        }
    }

    return null
}

private fun tryReadContextualRomanNumeral(input: String, start: Int): TokenMatch? {
    // 跳过字符串首字，避免把英文句首 `I, Robot` 等误判为卷号。
    if (start == 0) return null
    val prevChar = input[start - 1]
    if (prevChar.isAsciiLetterOrDigit()) return null

    var end = start
    while (end < input.length && isRomanDigitChar(input[end])) {
        end++
    }
    if (end < input.length && input[end].isAsciiLetterOrDigit()) return null

    val raw = input.substring(start, end)
    val value = parseRomanNumeral(raw) ?: return null

    // 单字母 `I`/`V`/`X` 易与英文代词/缩写冲突，要求更严格的上下文边界。
    if (raw.length == 1 && !hasStrictSingleRomanContext(input, start, end)) {
        return null
    }

    return TokenMatch(NaturalSortToken.Number(value.toString()), end)
}

private fun hasStrictSingleRomanContext(input: String, start: Int, end: Int): Boolean {
    if (end == input.length) return true
    if (start > 0 && isMatchingBracketPair(input[start - 1], input[end])) return true
    val nextChar = input[end]
    if (nextChar in ROMAN_FOLLOW_DELIMITERS) return true
    if (hasPrecedingRomanKeyword(input, start)) return true
    return false
}

private fun hasPrecedingRomanKeyword(input: String, start: Int): Boolean {
    var cursor = start - 1
    while (cursor >= 0 && isRomanKeywordSeparator(input[cursor])) {
        cursor--
    }
    if (cursor < 0) return false
    val wordEnd = cursor + 1
    while (cursor >= 0 && input[cursor].isAsciiLetter()) {
        cursor--
    }
    val word = input.substring(cursor + 1, wordEnd).lowercase()
    return word in ROMAN_PREFIX_KEYWORDS
}

internal fun parseChineseNumber(raw: String): Long? {
    if (raw.isEmpty()) return null
    return if (raw.none { chineseUnitValue(it) != null }) {
        parseDigitOnlyChineseNumber(raw)
    } else {
        parsePositionalChineseNumber(raw)
    }
}

private fun parseDigitOnlyChineseNumber(raw: String): Long? {
    var acc = 0L
    for (ch in raw) {
        val digit = chineseDigitValue(ch) ?: return null
        acc = acc * SMALL_DIGIT_UNIT_TEN + digit
    }
    return acc
}

private class ChineseNumberParserState {
    var total: Long = 0L
    var section: Long = 0L
    var currentDigit: Long = -1L
    var lastUnit: Long = Long.MAX_VALUE
    var sawZero: Boolean = false

    fun acceptDigit(digit: Long): Boolean {
        if (digit == 0L) {
            if (currentDigit != -1L || sawZero) return false
            sawZero = true
            return true
        }
        if (currentDigit != -1L) return false
        currentDigit = digit
        sawZero = false
        return true
    }

    fun acceptUnit(unit: Long): Boolean {
        if (unit == LARGE_UNIT_TEN_THOUSAND) {
            if (sawZero) return false
            if (currentDigit != -1L) {
                section += currentDigit
                currentDigit = -1L
            }
            total += section.coerceAtLeast(1L) * LARGE_UNIT_TEN_THOUSAND
            section = 0L
            lastUnit = Long.MAX_VALUE
            return true
        }
        if (unit >= lastUnit) return false
        val multiplier = resolveUnitMultiplier(unit) ?: return false
        section += multiplier * unit
        currentDigit = -1L
        lastUnit = unit
        sawZero = false
        return true
    }

    private fun resolveUnitMultiplier(unit: Long): Long? = when {
        currentDigit != -1L -> currentDigit
        unit == SMALL_DIGIT_UNIT_TEN && (section == 0L || sawZero) -> 1L
        else -> null
    }

    fun finish(): Long? {
        if (sawZero) return null
        val tail = if (currentDigit != -1L) currentDigit else 0L
        return total + section + tail
    }
}

private fun parsePositionalChineseNumber(raw: String): Long? {
    val state = ChineseNumberParserState()
    for (ch in raw) {
        val digit = chineseDigitValue(ch)
        if (digit != null) {
            if (!state.acceptDigit(digit)) return null
        } else {
            val unit = chineseUnitValue(ch) ?: return null
            if (!state.acceptUnit(unit)) return null
        }
    }
    return state.finish()
}

internal fun parseRomanNumeral(raw: String): Int? {
    if (raw.isEmpty()) return null
    var total = 0
    var index = 0
    while (index < raw.length) {
        val curr = romanDigitValue(raw[index]) ?: return null
        val next = raw.getOrNull(index + 1)?.let(::romanDigitValue)
        if (next != null && curr < next) {
            total += next - curr
            index += 2
        } else {
            total += curr
            index++
        }
    }
    if (total !in 1..MAX_ROMAN_NUMERAL_VALUE) return null
    // 反向回写校验规范性，拒绝 `IIII`、`VX`、`IIX` 等非法串。
    return if (toCanonicalRoman(total) == raw) total else null
}

private fun toCanonicalRoman(value: Int): String = buildString {
    var rem = value
    while (rem >= 10) {
        append('X')
        rem -= 10
    }
    when (rem) {
        9 -> append("IX")
        in 5..8 -> {
            append('V')
            repeat(rem - 5) { append('I') }
        }
        4 -> append("IV")
        else -> repeat(rem) { append('I') }
    }
}

private fun romanDigitValue(ch: Char): Int? = when (ch) {
    'I' -> 1
    'V' -> 5
    'X' -> 10
    else -> null
}

private fun isChineseNumeralChar(ch: Char): Boolean =
    chineseDigitValue(ch) != null || chineseUnitValue(ch) != null

private fun chineseDigitValue(ch: Char): Long? = when (ch) {
    '零', '〇' -> 0L
    '一' -> 1L
    '二', '两', '兩' -> 2L
    '三' -> 3L
    '四' -> 4L
    '五' -> 5L
    '六' -> 6L
    '七' -> 7L
    '八' -> 8L
    '九' -> 9L
    else -> null
}

private fun chineseUnitValue(ch: Char): Long? = when (ch) {
    '十' -> SMALL_DIGIT_UNIT_TEN
    '百' -> SMALL_DIGIT_UNIT_HUNDRED
    '千' -> SMALL_DIGIT_UNIT_THOUSAND
    '万', '萬' -> LARGE_UNIT_TEN_THOUSAND
    else -> null
}

private fun isOrderPositionWord(ch: Char): Boolean = orderPositionRank(ch) != null

private fun orderPositionRank(ch: Char): Int? = when (ch) {
    '上', '前' -> 1
    '中' -> 2
    '下', '后', '後' -> 3
    else -> null
}

private fun isMatchingBracketPair(open: Char, close: Char): Boolean {
    val idx = OPENING_BRACKETS.indexOf(open)
    return idx >= 0 && CLOSING_BRACKETS.getOrNull(idx) == close
}

private fun isLeftBoundary(ch: Char): Boolean =
    ch in SEPARATOR_CHARS || ch in OPENING_BRACKETS

private fun isRightBoundary(ch: Char): Boolean =
    ch in SEPARATOR_CHARS || ch in CLOSING_BRACKETS

private fun hasDotDigitsAt(input: String, index: Int): Boolean =
    index + 1 < input.length && input[index] == '.' && input[index + 1] in '0'..'9'

private fun isRomanDigitChar(ch: Char): Boolean = ch == 'I' || ch == 'V' || ch == 'X'

private fun isRomanKeywordSeparator(ch: Char): Boolean =
    ch.isWhitespace() || ch == '.' || ch == '-' || ch == '_'

private fun Char.isAsciiLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'

private fun Char.isAsciiLetterOrDigit(): Boolean = isAsciiLetter() || this in '0'..'9'

private fun findPrevNonSpaceIndex(input: String, before: Int): Int? {
    var cursor = before - 1
    while (cursor >= 0 && input[cursor].isWhitespace()) {
        cursor--
    }
    return cursor.takeIf { it >= 0 }
}

private fun findNextNonSpaceIndex(input: String, from: Int): Int? {
    var cursor = from
    while (cursor < input.length && input[cursor].isWhitespace()) {
        cursor++
    }
    return cursor.takeIf { it < input.length }
}
