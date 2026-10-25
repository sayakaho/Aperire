package com.dollchestra.aperire.data.parser

/** 返回排除采样末尾不完整 UTF-8 字符后的有效字节长度。 */
internal fun trimIncompleteUtf8TrailingBytes(bytes: ByteArray): Int {
    val size = bytes.size
    var i = size - 1
    var continuationCount = 0
    while (i >= 0 && continuationCount < 3 && (bytes[i].toInt() and 0xC0) == 0x80) {
        continuationCount++
        i--
    }
    if (i >= 0) {
        val lead = bytes[i].toInt() and 0xFF
        val neededContinuations = when {
            (lead and 0xE0) == 0xC0 -> 1
            (lead and 0xF0) == 0xE0 -> 2
            (lead and 0xF8) == 0xF0 -> 3
            else -> 0
        }
        if (neededContinuations > 0 && continuationCount < neededContinuations) {
            return i
        }
    }
    return size
}
