package com.dollchestra.aperire.data.parser.mobi

import java.io.IOException

internal fun readU16BE(data: ByteArray, offset: Int): Int {
    if (offset < 0 || offset + 2 > data.size) return 0
    return ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
}

internal fun readU32BE(data: ByteArray, offset: Int): Long {
    if (offset < 0 || offset + 4 > data.size) return 0L
    return ((data[offset].toLong() and 0xFF) shl 24) or
        ((data[offset + 1].toLong() and 0xFF) shl 16) or
        ((data[offset + 2].toLong() and 0xFF) shl 8) or
        (data[offset + 3].toLong() and 0xFF)
}

internal fun readU64BE(data: ByteArray, offset: Int): Long {
    if (offset >= 0 && offset + 8 <= data.size) {
        return ((data[offset].toLong() and 0xFFL) shl 56) or
            ((data[offset + 1].toLong() and 0xFFL) shl 48) or
            ((data[offset + 2].toLong() and 0xFFL) shl 40) or
            ((data[offset + 3].toLong() and 0xFFL) shl 32) or
            ((data[offset + 4].toLong() and 0xFFL) shl 24) or
            ((data[offset + 5].toLong() and 0xFFL) shl 16) or
            ((data[offset + 6].toLong() and 0xFFL) shl 8) or
            (data[offset + 7].toLong() and 0xFFL)
    }
    var result = 0L
    val limit = minOf(offset + 8, data.size)
    var i = offset
    var shift = 56
    while (i < limit) {
        result = result or ((data[i].toLong() and 0xFFL) shl shift)
        i++
        shift -= 8
    }
    return result
}

internal fun readAscii(data: ByteArray, offset: Int, length: Int): String {
    if (offset < 0 || offset >= data.size || length <= 0) return ""
    return String(data, offset, minOf(length, data.size - offset), Charsets.ISO_8859_1)
}

internal fun readNullTerminatedAscii(data: ByteArray, offset: Int, maxLength: Int): String {
    if (offset < 0 || offset >= data.size || maxLength <= 0) return ""
    val end = minOf(offset + maxLength, data.size)
    var nul = offset
    while (nul < end && data[nul].toInt() != 0) nul++
    return String(data, offset, nul - offset, Charsets.ISO_8859_1)
}

/** 读取大端 7-bit 前向变长整数（VWI），最高位 `0x80` 标记终结字节；返回 `(解码值, 消耗字节数)`。 */
internal fun readForwardVwi(data: ByteArray, startOffset: Int, limit: Int = data.size): Pair<Int, Int> {
    var pos = startOffset
    var value = 0
    var consumed = 0
    while (pos < limit && consumed < 5) {
        val b = data[pos++].toInt() and 0xFF
        consumed++
        value = (value shl 7) or (b and 0x7F)
        if ((b and 0x80) != 0) break
    }
    return Pair(value, consumed)
}

internal fun parseKindleBase32(raw: String): Int? = raw.trim().toIntOrNull(32)

internal fun interface MobiRecordDecompressor {
    fun decompress(data: ByteArray, validLength: Int): ByteArray
}

internal object MobiCompression {

    const val COMPRESSION_NONE = 1
    const val COMPRESSION_PALMDOC = 2
    const val COMPRESSION_HUFFCDIC = 17480

    private const val MAX_PALMDOC_OUTPUT_BYTES = 1 * 1024 * 1024

    /**
     * 按 MOBI `extraDataFlags` 规范剥离正文记录尾部的附加数据与多字节重叠标记，返回有效负载长度。
     * 必须先剥离 bit 1..15 的后向变长尾部条目，最后剥离 bit 0 的多字节重叠字节。
     */
    fun stripTrailingBytesLength(data: ByteArray, extraDataFlags: Int): Int {
        var end = data.size
        if (end <= 0 || extraDataFlags == 0) return end

        var flags = extraDataFlags ushr 1
        while (flags != 0 && end > 0) {
            if ((flags and 1) != 0) {
                val trailingSize = readTrailingVarLen(data, end)
                if (trailingSize <= 0 || trailingSize > end) break
                end -= trailingSize
            }
            flags = flags ushr 1
        }

        if ((extraDataFlags and 1) != 0 && end > 0) {
            val multibyteSize = (data[end - 1].toInt() and 0x03) + 1
            end = (end - multibyteSize).coerceAtLeast(0)
        }
        return end
    }

    private fun readTrailingVarLen(data: ByteArray, end: Int): Int {
        val start = (end - 4).coerceAtLeast(0)
        var value = 0
        for (i in start until end) {
            val b = data[i].toInt() and 0xFF
            if ((b and 0x80) != 0) value = 0
            value = (value shl 7) or (b and 0x7F)
        }
        return value
    }

    fun decompressPalmDoc(data: ByteArray, validLength: Int = data.size): ByteArray {
        val limit = validLength.coerceIn(0, data.size)
        if (limit == 0) return ByteArray(0)
        var outBuf = ByteArray(minOf(limit * 2, MAX_PALMDOC_OUTPUT_BYTES).coerceAtLeast(64))
        var outSize = 0

        fun ensureCapacity(additional: Int) {
            val required = outSize.toLong() + additional.toLong()
            if (required > MAX_PALMDOC_OUTPUT_BYTES.toLong()) {
                throw IOException("PalmDOC record exceeds maximum allowed decompressed size")
            }
            val reqInt = required.toInt()
            if (reqInt > outBuf.size) {
                outBuf = outBuf.copyOf(minOf(maxOf(outBuf.size * 2, reqInt), MAX_PALMDOC_OUTPUT_BYTES))
            }
        }

        var i = 0
        while (i < limit) {
            val b = data[i++].toInt() and 0xFF
            when {
                b == 0x00 || b in 0x09..0x7F -> {
                    ensureCapacity(1)
                    outBuf[outSize++] = b.toByte()
                }
                b in 0x01..0x08 -> {
                    val count = minOf(b, limit - i)
                    ensureCapacity(count)
                    System.arraycopy(data, i, outBuf, outSize, count)
                    outSize += count
                    i += count
                }
                b in 0x80..0xBF -> {
                    if (i >= limit) break
                    val next = data[i++].toInt() and 0xFF
                    val pair = ((b shl 8) or next) and 0x3FFF
                    val distance = pair ushr 3
                    val length = (pair and 0x07) + 3
                    if (distance > 0) {
                        val base = outSize - distance
                        if (base >= 0) {
                            ensureCapacity(length)
                            for (k in 0 until length) {
                                outBuf[outSize++] = outBuf[base + k]
                            }
                        }
                    }
                }
                else -> {
                    ensureCapacity(2)
                    outBuf[outSize++] = 0x20
                    outBuf[outSize++] = (b xor 0x80).toByte()
                }
            }
        }
        return if (outSize == outBuf.size) outBuf else outBuf.copyOf(outSize)
    }
}

/**
 * MOBI / AZW3 HUFF/CDIC 赫夫曼字典解压器（压缩类型 17480）。
 *
 * 使用无锁局部字节缓冲与展开 64-bit 位窗避免同步开销，对非叶短语做记忆化缓存并设递归深度护栏。
 */
internal class HuffCdicDecoder(
    huffRecord: ByteArray,
    cdicRecords: List<ByteArray>
) : MobiRecordDecompressor {

    private val dict1Codelen = IntArray(256)
    private val dict1Term = BooleanArray(256)
    private val dict1Maxcode = LongArray(256)

    private val mincode = LongArray(33)
    private val maxcode = LongArray(33)

    private val rawEntries: Array<ByteArray?>
    private val isLeafEntry: BooleanArray
    private val expandedCache: Array<ByteArray?>

    private class GrowableByteBuffer(initialCapacity: Int, private val maxCapacity: Int) {
        var buf = ByteArray(initialCapacity.coerceIn(64, maxCapacity))
        var size = 0

        fun write(src: ByteArray) {
            val len = src.size
            if (len == 0) return
            val required = size.toLong() + len.toLong()
            if (required > maxCapacity.toLong()) {
                throw IOException("HUFF/CDIC decompressed output exceeds maximum allowed size")
            }
            val reqInt = required.toInt()
            if (reqInt > buf.size) {
                buf = buf.copyOf(minOf(maxOf(buf.size * 2, reqInt), maxCapacity))
            }
            System.arraycopy(src, 0, buf, size, len)
            size = reqInt
        }

        fun toByteArray(): ByteArray = if (size == buf.size) buf else buf.copyOf(size)
    }

    init {
        if (huffRecord.size < 24 || readAscii(huffRecord, 0, 4) != "HUFF") {
            throw IOException("Invalid HUFF record header")
        }
        val offset1 = readU32BE(huffRecord, 8).toInt()
        val offset2 = readU32BE(huffRecord, 12).toInt()
        if (offset1 + 256 * 4 > huffRecord.size || offset2 + 64 * 4 > huffRecord.size) {
            throw IOException("HUFF lookup tables truncated")
        }

        for (i in 0 until 256) {
            val v = readU32BE(huffRecord, offset1 + i * 4)
            dict1Codelen[i] = (v and 0x1FL).toInt()
            dict1Term[i] = (v and 0x80L) != 0L
            dict1Maxcode[i] = v ushr 8
        }

        for (len in 1..32) {
            val base = offset2 + (len - 1) * 8
            mincode[len] = (readU32BE(huffRecord, base) shl (32 - len)) and 0xFFFF_FFFFL
            maxcode[len] = readU32BE(huffRecord, base + 4)
        }

        if (cdicRecords.isEmpty()) {
            throw IOException("HUFF/CDIC book missing CDIC dictionary records")
        }
        val firstCdic = cdicRecords[0]
        if (firstCdic.size < 16 || readAscii(firstCdic, 0, 4) != "CDIC") {
            throw IOException("Invalid CDIC record header")
        }
        val totalPhrasesLong = readU32BE(firstCdic, 8)
        val codeBits = readU32BE(firstCdic, 12).toInt().coerceIn(1, 20)
        val entriesPerCdic = 1 shl codeBits

        val recordCapacityLong = cdicRecords.size.toLong() * entriesPerCdic.toLong()
        if (totalPhrasesLong > MAX_HUFF_PHRASES.toLong() || recordCapacityLong > MAX_HUFF_PHRASES.toLong()) {
            throw IOException("HUFF/CDIC dictionary exceeds maximum allowed phrase capacity")
        }
        val totalPhrases = totalPhrasesLong.toInt()
        val capacity = maxOf(totalPhrases, recordCapacityLong.toInt())
        rawEntries = arrayOfNulls(capacity)
        isLeafEntry = BooleanArray(capacity)
        expandedCache = arrayOfNulls(capacity)

        var globalIndex = 0
        for (cdic in cdicRecords) {
            if (cdic.size < 16 || readAscii(cdic, 0, 4) != "CDIC") break
            val headerLen = readU32BE(cdic, 4).toInt().coerceAtLeast(16)
            val count = minOf(entriesPerCdic, totalPhrases - globalIndex).coerceAtLeast(0)
            for (localIdx in 0 until count) {
                val ptrPos = headerLen + localIdx * 2
                if (ptrPos + 2 > cdic.size) break
                val entryOffset = headerLen + readU16BE(cdic, ptrPos)
                if (entryOffset + 2 > cdic.size) {
                    globalIndex++
                    continue
                }
                val entryHeader = readU16BE(cdic, entryOffset)
                val payloadLen = entryHeader and 0x7FFF
                val leaf = (entryHeader and 0x8000) != 0
                val payloadStart = entryOffset + 2
                val safeEnd = minOf(payloadStart + payloadLen, cdic.size)
                val slice = cdic.copyOfRange(payloadStart, safeEnd)
                rawEntries[globalIndex] = slice
                isLeafEntry[globalIndex] = leaf
                if (leaf) expandedCache[globalIndex] = slice
                globalIndex++
            }
        }
    }

    override fun decompress(data: ByteArray, validLength: Int): ByteArray {
        val limit = validLength.coerceIn(0, data.size)
        if (limit == 0) return ByteArray(0)
        val out = GrowableByteBuffer(minOf(limit * 2, MAX_DECOMPRESSED_RECORD_BYTES), MAX_DECOMPRESSED_RECORD_BYTES)
        unpackInto(data, limit, out, depth = 0)
        return out.toByteArray()
    }

    private fun unpackInto(src: ByteArray, length: Int, out: GrowableByteBuffer, depth: Int) {
        if (depth > MAX_RECURSION_DEPTH) {
            throw IOException("HUFF/CDIC dictionary recursion depth exceeded")
        }
        val totalBits = length * 8
        var bitPos = 0

        while (bitPos < totalBits) {
            val byteIdx = bitPos ushr 3
            val bitShift = bitPos and 7
            val window = readU64BE(src, byteIdx)
            val x = ((window shl bitShift) ushr 32) and 0xFFFF_FFFFL

            val topByte = (x ushr 24).toInt() and 0xFF
            var codelen = dict1Codelen[topByte]
            val dictIndex: Int
            if (dict1Term[topByte]) {
                if (codelen <= 0) break
                dictIndex = (dict1Maxcode[topByte] - (x ushr (32 - codelen))).toInt()
            } else {
                if (codelen < 9) codelen = 9
                while (codelen < 32 && x < mincode[codelen]) codelen++
                dictIndex = (maxcode[codelen] - (x ushr (32 - codelen))).toInt()
            }

            if (bitPos + codelen > totalBits) break
            bitPos += codelen

            val resolved = resolvePhrase(dictIndex, depth) ?: continue
            out.write(resolved)
        }
    }

    private fun resolvePhrase(index: Int, depth: Int): ByteArray? {
        if (index !in rawEntries.indices) return null
        expandedCache[index]?.let { return it }
        val raw = rawEntries[index] ?: return null
        if (isLeafEntry[index]) {
            expandedCache[index] = raw
            return raw
        }
        val expanded = GrowableByteBuffer(minOf(raw.size * 2, MAX_PHRASE_BYTES), MAX_PHRASE_BYTES)
        unpackInto(raw, raw.size, expanded, depth + 1)
        val result = expanded.toByteArray()
        expandedCache[index] = result
        return result
    }

    companion object {
        private const val MAX_RECURSION_DEPTH = 64
        private const val MAX_HUFF_PHRASES = 1_048_576
        private const val MAX_DECOMPRESSED_RECORD_BYTES = 1 * 1024 * 1024
        private const val MAX_PHRASE_BYTES = 256 * 1024
    }
}
