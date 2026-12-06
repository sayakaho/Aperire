package com.dollchestra.aperire.data.parser.mobi

import java.io.ByteArrayOutputStream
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
    val safeLen = minOf(length, data.size - offset)
    return String(data, offset, safeLen, Charsets.ISO_8859_1)
}

internal fun readNullTerminatedAscii(data: ByteArray, offset: Int, maxLength: Int): String {
    if (offset < 0 || offset >= data.size || maxLength <= 0) return ""
    val end = minOf(offset + maxLength, data.size)
    var nul = offset
    while (nul < end && data[nul].toInt() != 0) {
        nul++
    }
    return String(data, offset, nul - offset, Charsets.ISO_8859_1)
}

/**
 * 读取大端 7-bit 前向变长整数（VWI），最高位 `0x80` 标记终结字节。
 * 返回 `(解码值, 消耗字节数)`。
 */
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

    /**
     * 按 MOBI `extraDataFlags` 规范剥离正文记录尾部的附加数据与多字节重叠标记，返回有效负载长度。
     *
     * 必须先逆序剥离 bit 1..15 的后向变长尾部条目，最后再剥离 bit 0 的多字节重叠字节。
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
            if ((b and 0x80) != 0) {
                value = 0
            }
            value = (value shl 7) or (b and 0x7F)
        }
        return value
    }

    private const val MAX_PALMDOC_OUTPUT_BYTES = 1 * 1024 * 1024

    /**
     * PalmDOC LZ77 解压实现（压缩类型 2）。
     */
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
                val nextSize = minOf(maxOf(outBuf.size * 2, reqInt), MAX_PALMDOC_OUTPUT_BYTES)
                outBuf = outBuf.copyOf(nextSize)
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
                                outBuf[outSize] = outBuf[base + k]
                                outSize++
                            }
                        }
                    }
                }
                else -> {
                    // 0xC0..0xFF: 空格 + 去掉最高位后的 ASCII 字节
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
 * `HUFF` 记录提供 8-bit 一级直查表与 32-bit 二级区间表，`CDIC` 记录保存可递归引用的短语字典；
 * 展开后的非叶短语做不可变记忆化缓存，并施加递归深度护栏防止畸形文件栈溢出。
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

    private val codeBits: Int
    private val entryMask: Int
    private val rawEntries: Array<ByteArray?>
    private val isLeafEntry: BooleanArray
    private val expandedCache: Array<ByteArray?>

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
            val minRaw = readU32BE(huffRecord, base)
            val maxRaw = readU32BE(huffRecord, base + 4)
            val shift = 32 - len
            mincode[len] = (minRaw shl shift) and 0xFFFF_FFFFL
            maxcode[len] = maxRaw
        }

        if (cdicRecords.isEmpty()) {
            throw IOException("HUFF/CDIC book missing CDIC dictionary records")
        }
        val firstCdic = cdicRecords[0]
        if (firstCdic.size < 16 || readAscii(firstCdic, 0, 4) != "CDIC") {
            throw IOException("Invalid CDIC record header")
        }
        val totalPhrasesLong = readU32BE(firstCdic, 8)
        codeBits = readU32BE(firstCdic, 12).toInt().coerceIn(1, 20)
        val entriesPerCdic = 1 shl codeBits
        entryMask = entriesPerCdic - 1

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
                rawEntries[globalIndex] = cdic.copyOfRange(payloadStart, safeEnd)
                isLeafEntry[globalIndex] = leaf
                if (leaf) {
                    expandedCache[globalIndex] = rawEntries[globalIndex]
                }
                globalIndex++
            }
        }
    }

    override fun decompress(data: ByteArray, validLength: Int): ByteArray {
        val limit = validLength.coerceIn(0, data.size)
        if (limit == 0) return ByteArray(0)
        val out = ByteArrayOutputStream(minOf(limit * 2, MAX_DECOMPRESSED_RECORD_BYTES))
        unpackInto(data, 0, limit, out, depth = 0, maxOutputBytes = MAX_DECOMPRESSED_RECORD_BYTES)
        return out.toByteArray()
    }

    private fun unpackInto(
        src: ByteArray,
        offset: Int,
        length: Int,
        out: ByteArrayOutputStream,
        depth: Int,
        maxOutputBytes: Int,
    ) {
        if (depth > MAX_RECURSION_DEPTH) {
            throw IOException("HUFF/CDIC dictionary recursion depth exceeded")
        }
        val totalBits = length * 8
        var bitPos = 0

        while (bitPos < totalBits) {
            val byteIdx = offset + (bitPos ushr 3)
            val bitShift = bitPos and 7
            val window = readU64BE(src, byteIdx)
            val x = ((window shl bitShift) ushr 32) and 0xFFFF_FFFFL

            val topByte = (x ushr 24).toInt() and 0xFF
            var codelen = dict1Codelen[topByte]
            val dictIndex: Int
            if (dict1Term[topByte]) {
                if (codelen <= 0) break
                val code = x ushr (32 - codelen)
                dictIndex = (dict1Maxcode[topByte] - code).toInt()
            } else {
                if (codelen < 9) codelen = 9
                while (codelen < 32 && x < mincode[codelen]) {
                    codelen++
                }
                val code = x ushr (32 - codelen)
                dictIndex = (maxcode[codelen] - code).toInt()
            }

            if (bitPos + codelen > totalBits) break
            bitPos += codelen

            val resolved = resolvePhrase(dictIndex, depth) ?: continue
            if (out.size().toLong() + resolved.size.toLong() > maxOutputBytes.toLong()) {
                throw IOException("HUFF/CDIC decompressed output exceeds maximum allowed size")
            }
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
        val expanded = ByteArrayOutputStream(minOf(raw.size * 2, MAX_PHRASE_BYTES))
        unpackInto(raw, 0, raw.size, expanded, depth + 1, maxOutputBytes = MAX_PHRASE_BYTES)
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
