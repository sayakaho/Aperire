package com.dollchestra.aperire.data.parser.epub

import android.graphics.BitmapFactory
import com.dollchestra.aperire.data.parser.BookArchive
import java.io.InputStream

/**
 * 仅读取图片文件头或 SVG 尺寸属性提取固有宽高，避免完整位图解码。
 */
internal object EpubImageHeaderParser {
    private const val INITIAL_HEADER_BYTES = 4096
    private const val MAX_JPEG_SCAN_BYTES = 256 * 1024

    private val SVG_VIEWBOX_REGEX = Regex(
        """viewBox\s*=\s*["'][^"']*?\b0\s+0\s+(\d+(?:\.\d+)?)\s+(\d+(?:\.\d+)?)["']""",
        RegexOption.IGNORE_CASE
    )
    private val SVG_WIDTH_REGEX = Regex(
        """\bwidth\s*=\s*["'](\d+(?:\.\d+)?)(?:px)?["']""",
        RegexOption.IGNORE_CASE
    )
    private val SVG_HEIGHT_REGEX = Regex(
        """\bheight\s*=\s*["'](\d+(?:\.\d+)?)(?:px)?["']""",
        RegexOption.IGNORE_CASE
    )

    fun resolveArchiveImageDimensions(archive: BookArchive, normalizedPath: String): Pair<Int, Int>? {
        val ext = normalizedPath.substringAfterLast('.', "").lowercase()
        return if (ext == "svg") {
            resolveSvgDimensions(archive, normalizedPath)
        } else {
            archive.useEntryStream(normalizedPath) { stream ->
                parseDimensions(stream)
            } ?: archive.useEntryStream(normalizedPath) { stream ->
                runCatching {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeStream(stream, null, opts)
                    if (opts.outWidth > 0 && opts.outHeight > 0) {
                        Pair(opts.outWidth, opts.outHeight)
                    } else null
                }.getOrNull()
            }
        }
    }

    private fun resolveSvgDimensions(archive: BookArchive, imagePath: String): Pair<Int, Int>? {
        return archive.useEntryStream(imagePath) { stream ->
            val reader = stream.bufferedReader()
            val buffer = CharArray(2048)
            val readCount = reader.read(buffer)
            if (readCount > 0) {
                val header = String(buffer, 0, readCount)
                val viewBoxMatch = SVG_VIEWBOX_REGEX.find(header)
                if (viewBoxMatch != null) {
                    val w = viewBoxMatch.groupValues[1].toFloatOrNull()?.toInt()
                    val h = viewBoxMatch.groupValues[2].toFloatOrNull()?.toInt()
                    if (w != null && h != null && w > 0 && h > 0) {
                        return@useEntryStream Pair(w, h)
                    }
                }
                val widthMatch = SVG_WIDTH_REGEX.find(header)
                val heightMatch = SVG_HEIGHT_REGEX.find(header)
                if (widthMatch != null && heightMatch != null) {
                    val w = widthMatch.groupValues[1].toFloatOrNull()?.toInt()
                    val h = heightMatch.groupValues[1].toFloatOrNull()?.toInt()
                    if (w != null && h != null && w > 0 && h > 0) {
                        return@useEntryStream Pair(w, h)
                    }
                }
            }
            null
        }
    }

    fun parseDimensions(stream: InputStream): Pair<Int, Int>? {
        val data = ByteArray(INITIAL_HEADER_BYTES)
        var totalRead = 0
        while (totalRead < data.size) {
            val r = stream.read(data, totalRead, data.size - totalRead)
            if (r == -1) break
            totalRead += r
        }
        if (totalRead < 10) return null

        if (totalRead >= 24 &&
            data[0] == 0x89.toByte() && data[1] == 0x50.toByte() &&
            data[2] == 0x4E.toByte() && data[3] == 0x47.toByte()
        ) {
            val w = readIntBigEndian(data, 16)
            val h = readIntBigEndian(data, 20)
            if (w > 0 && h > 0) return Pair(w, h)
        }

        if (totalRead >= 10 &&
            data[0] == 'G'.code.toByte() && data[1] == 'I'.code.toByte() && data[2] == 'F'.code.toByte()
        ) {
            val w = readShortLittleEndian(data, 6)
            val h = readShortLittleEndian(data, 8)
            if (w > 0 && h > 0) return Pair(w, h)
        }

        if (totalRead >= 4 && data[0] == 0xFF.toByte() && data[1] == 0xD8.toByte()) {
            return parseJpegDimensions(data, totalRead, stream)
        }

        if (totalRead >= 30 &&
            data[0] == 'R'.code.toByte() && data[1] == 'I'.code.toByte() &&
            data[2] == 'F'.code.toByte() && data[3] == 'F'.code.toByte() &&
            data[8] == 'W'.code.toByte() && data[9] == 'E'.code.toByte() &&
            data[10] == 'B'.code.toByte() && data[11] == 'P'.code.toByte()
        ) {
            if (data[12] == 'V'.code.toByte() && data[13] == 'P'.code.toByte() &&
                data[14] == '8'.code.toByte() && data[15] == ' '.code.toByte() && totalRead >= 30
            ) {
                if ((data[23].toInt() and 0xFF) == 0x9D &&
                    (data[24].toInt() and 0xFF) == 0x01 &&
                    (data[25].toInt() and 0xFF) == 0x2A
                ) {
                    val w = readShortLittleEndian(data, 26) and 0x3FFF
                    val h = readShortLittleEndian(data, 28) and 0x3FFF
                    if (w > 0 && h > 0) return Pair(w, h)
                }
            }
            if (data[12] == 'V'.code.toByte() && data[13] == 'P'.code.toByte() &&
                data[14] == '8'.code.toByte() && data[15] == 'L'.code.toByte() && totalRead >= 25
            ) {
                if (data[20] == 0x2F.toByte()) {
                    val b1 = data[21].toInt() and 0xFF
                    val b2 = data[22].toInt() and 0xFF
                    val b3 = data[23].toInt() and 0xFF
                    val b4 = data[24].toInt() and 0xFF
                    val w = 1 + (((b2 and 0x3F) shl 8) or b1)
                    val h = 1 + (((b4 and 0x0F) shl 10) or (b3 shl 2) or (b2 ushr 6))
                    if (w > 0 && h > 0) return Pair(w, h)
                }
            }
            if (data[12] == 'V'.code.toByte() && data[13] == 'P'.code.toByte() &&
                data[14] == '8'.code.toByte() && data[15] == 'X'.code.toByte() && totalRead >= 30
            ) {
                val w = 1 + (data[24].toInt() and 0xFF) + ((data[25].toInt() and 0xFF) shl 8) + ((data[26].toInt() and 0xFF) shl 16)
                val h = 1 + (data[27].toInt() and 0xFF) + ((data[28].toInt() and 0xFF) shl 8) + ((data[29].toInt() and 0xFF) shl 16)
                if (w > 0 && h > 0) return Pair(w, h)
            }
        }

        return null
    }

    private fun parseJpegDimensions(
        initialBuf: ByteArray,
        initialLen: Int,
        stream: InputStream
    ): Pair<Int, Int>? {
        var pos = 2
        var totalConsumed = initialLen

        fun readByte(): Int {
            if (pos < initialLen) {
                return initialBuf[pos++].toInt() and 0xFF
            }
            if (totalConsumed >= MAX_JPEG_SCAN_BYTES) return -1
            val b = stream.read()
            if (b != -1) totalConsumed++
            return b
        }

        fun skipBytes(count: Int): Boolean {
            var remaining = count
            val fromBuf = minOf(remaining, (initialLen - pos).coerceAtLeast(0))
            pos += fromBuf
            remaining -= fromBuf
            while (remaining > 0) {
                if (totalConsumed >= MAX_JPEG_SCAN_BYTES) return false
                val skipped = stream.skip(remaining.toLong()).toInt()
                if (skipped > 0) {
                    remaining -= skipped
                    totalConsumed += skipped
                } else {
                    if (stream.read() == -1) return false
                    remaining--
                    totalConsumed++
                }
            }
            return true
        }

        while (totalConsumed <= MAX_JPEG_SCAN_BYTES) {
            var b = readByte()
            while (b != -1 && b != 0xFF) {
                b = readByte()
            }
            if (b == -1) return null

            var marker = readByte()
            while (marker == 0xFF) {
                marker = readByte()
            }
            if (marker == -1 || marker == 0xDA || marker == 0xD9) return null
            if (marker == 0x00 || marker == 0x01 || marker in 0xD0..0xD7) continue

            val lenHi = readByte()
            val lenLo = readByte()
            if (lenHi == -1 || lenLo == -1) return null
            val segLen = (lenHi shl 8) or lenLo
            if (segLen < 2) return null

            val isSof = (marker in 0xC0..0xC3) || (marker in 0xC5..0xC7) ||
                (marker in 0xC9..0xCB) || (marker in 0xCD..0xCF)
            if (isSof) {
                if (segLen < 7) return null
                val precision = readByte()
                val hHi = readByte()
                val hLo = readByte()
                val wHi = readByte()
                val wLo = readByte()
                if (precision == -1 || hHi == -1 || hLo == -1 || wHi == -1 || wLo == -1) return null
                val h = (hHi shl 8) or hLo
                val w = (wHi shl 8) or wLo
                return if (w > 0 && h > 0) Pair(w, h) else null
            }

            if (!skipBytes(segLen - 2)) return null
        }
        return null
    }

    private fun readIntBigEndian(data: ByteArray, offset: Int): Int {
        return ((data[offset].toInt() and 0xFF) shl 24) or
            ((data[offset + 1].toInt() and 0xFF) shl 16) or
            ((data[offset + 2].toInt() and 0xFF) shl 8) or
            (data[offset + 3].toInt() and 0xFF)
    }

    private fun readShortLittleEndian(data: ByteArray, offset: Int): Int {
        return (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)
    }
}
