package com.dollchestra.aperire.data.parser.mobi

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class MobiCompressionTest {

    @Test
    fun `decompressPalmDoc handles literals raw runs space-char and overlapping back-references`() {
        val encoded = ByteArrayOutputStream().apply {
            // Literal "Hi"
            write('H'.code)
            write('i'.code)
            // Space + 'A' (0xC0 | 'A')
            write(0xC0 or 'A'.code)
            // Raw run of 2 high bytes: 0x02, 0xE4, 0xB8
            write(0x02)
            write(0xE4)
            write(0xB8)
            // Back-reference to 'A' (distance=3? current="Hi A\xE4\xB8" len=6 -> distance 1 copies 0xB8 4 times)
            // Better: literal 'X', then distance=1 length=5 -> "XXXXXX"
            write('X'.code)
            val pair = 0x8000 or (1 shl 3) or (5 - 3)
            write((pair ushr 8) and 0xFF)
            write(pair and 0xFF)
        }.toByteArray()

        val decoded = MobiCompression.decompressPalmDoc(encoded)
        val expected = byteArrayOf(
            'H'.code.toByte(),
            'i'.code.toByte(),
            ' '.code.toByte(),
            'A'.code.toByte(),
            0xE4.toByte(),
            0xB8.toByte(),
            'X'.code.toByte(),
            'X'.code.toByte(),
            'X'.code.toByte(),
            'X'.code.toByte(),
            'X'.code.toByte(),
            'X'.code.toByte()
        )
        assertArrayEquals(expected, decoded)
    }

    @Test
    fun `stripTrailingBytesLength removes higher varlen flags before multibyte overlap`() {
        val payload = "Hello".toByteArray(Charsets.UTF_8)
        // Multibyte trailing (bit 0): 2 overlap bytes + marker 0x02 ((0x02 & 3) + 1 = 3 bytes total)
        val multibyteTrailer = byteArrayOf(0xE4.toByte(), 0xB8.toByte(), 0x02)
        // Extra flag (bit 1): 4 bytes total including backward VWI 0x84 (= 4)
        val extraTrailer = byteArrayOf(0x11, 0x22, 0x33, 0x84.toByte())

        val combined = payload + multibyteTrailer + extraTrailer
        val validLen = MobiCompression.stripTrailingBytesLength(combined, extraDataFlags = 0x03)
        assertEquals(payload.size, validLen)
        assertEquals("Hello", String(combined, 0, validLen, Charsets.UTF_8))
    }

    @Test
    fun `HuffCdicDecoder expands both direct leaf entries and recursive dictionary phrases`() {
        // Construct a minimal HUFF table:
        // 1-bit code `1` -> dictIndex 0 (leaf "Hello ")
        // 9-bit code `000000001` (1) -> dictIndex 1 (non-leaf referencing 0 + 2)
        // 9-bit code `000000000` (0) -> dictIndex 2 (leaf "World!")
        // In HUFF/CDIC: dictIndex = maxcode - code.
        // For len=1: code=1 -> maxcode=1 -> index = 1 - 1 = 0.
        // For len=9: mincode=0, maxcode=2 -> code=1 gives index 1; code=0 gives index 2.
        val huff = ByteArray(24 + 256 * 4 + 64 * 4)
        writeAscii(huff, 0, "HUFF")
        writeU32BE(huff, 4, 24)
        writeU32BE(huff, 8, 24)
        writeU32BE(huff, 12, 24 + 256 * 4)
        writeU32BE(huff, 16, 24)
        writeU32BE(huff, 20, 24 + 256 * 4)

        val off1 = 24
        val off2 = 24 + 256 * 4
        for (b in 0 until 256) {
            val entry = if ((b and 0x80) != 0) {
                // term=true (0x80), codelen=1, maxcode=1
                (1 shl 8) or 0x80 or 1
            } else {
                // term=false, codelen=0 -> falls back to dict2 (len >= 9)
                0
            }
            writeU32BE(huff, off1 + b * 4, entry.toLong())
        }
        // dict2[len=9]: mincode=0, maxcode=2
        val len9Base = off2 + (9 - 1) * 8
        writeU32BE(huff, len9Base, 0L)
        writeU32BE(huff, len9Base + 4, 2L)

        // Build CDIC with 3 entries:
        // 0: leaf "Hello "
        // 1: non-leaf -> bitstream for [code=1 (1 bit), code=000000000 (9 bits)] = 10 bits -> 2 bytes: 0b1000_0000, 0b0000_0000
        //    Wait: 10 bits leaves 6 trailing 0 bits which would decode another symbol if 000000 is valid, so use exact 16-bit alignment!
        //    Wait: 1-bit code `1` (idx 0) repeated 7 times + 9-bit code `000000000` (idx 2) = 16 bits exact!
        //    Or even simpler: 2-bit codes for leaf 0 (`11`), leaf 1 (`10`), non-leaf 2 (`01` -> `[11, 10]` = 4 bits, or 8 bits `[11, 10, 11, 10]`)!
        val huffExact = buildExactTestHuff()
        val cdic = buildTestCdic(
            listOf(
                Pair(true, "Hello".toByteArray(Charsets.UTF_8)),
                Pair(true, "!".toByteArray(Charsets.UTF_8)),
                // Non-leaf index 2 -> 8 bits: 11 (idx 0: "Hello"), 10 (idx 1: "!"), 11 ("Hello"), 10 ("!") -> wait use 4-bit exact?
                // 1 byte = 8 bits: 11 (idx 0), 10 (idx 1), 10 (idx 1), 10 (idx 1) = "Hello!!!"
                Pair(false, byteArrayOf(0b11_10_10_10.toByte())),
                Pair(true, "KF8".toByteArray(Charsets.UTF_8))
            )
        )

        val decoder = HuffCdicDecoder(huffExact, listOf(cdic))
        // Encode: idx 2 (2 bits `01`) + idx 3 (9 bits `000000000`) + idx 0 (2 bits `11`) + idx 1 (2 bits `10`) + idx 1 (1 bit leftover ignored)
        // Better: exact 16-bit sequence:
        // idx 2 (`01`, 2b) + idx 3 (`000000000`, 9b) + idx 1 (`10`, 2b) + idx 1 (`10`, 2b) = 15 bits + 1 padding bit `0` (not enough for any 2-bit code)
        // Bits: 01 000000000 10 10 0 -> 0100_0000 0001_0100 = 0x40, 0x14
        val compressed = byteArrayOf(0x40, 0x14)
        val result = String(decoder.decompress(compressed, compressed.size), Charsets.UTF_8)
        assertEquals("Hello!!!KF8!!", result)
    }

    private fun buildExactTestHuff(): ByteArray {
        // 2-bit terminal codes:
        // `11` (3) -> idx 0 (maxcode=3 -> 3-3=0)
        // `10` (2) -> idx 1 (maxcode=3 -> 3-2=1)
        // `01` (1) -> idx 2 (maxcode=3 -> 3-1=2)
        // 9-bit non-terminal code (prefix `00`):
        // `000000000` (0) -> idx 3 (mincode=0, maxcode=3 -> 3-0=3)
        // Mirrors real Kindle HUFF records: big-endian tables at off1/off2 (8/12) and little-endian copies at off3/off4 (16/20).
        val off1 = 24
        val off2 = off1 + 256 * 4
        val off3 = off2 + 64 * 4
        val off4 = off3 + 256 * 4
        val huff = ByteArray(off4 + 64 * 4)
        writeAscii(huff, 0, "HUFF")
        writeU32BE(huff, 4, 24)
        writeU32BE(huff, 8, off1.toLong())
        writeU32BE(huff, 12, off2.toLong())
        writeU32BE(huff, 16, off3.toLong())
        writeU32BE(huff, 20, off4.toLong())

        for (b in 0 until 256) {
            val top2 = b ushr 6
            val entry = if (top2 != 0) {
                (3 shl 8) or 0x80 or 2
            } else {
                0
            }
            writeU32BE(huff, off1 + b * 4, entry.toLong())
            writeU32LE(huff, off3 + b * 4, entry.toLong())
        }
        val len9Base = (9 - 1) * 8
        writeU32BE(huff, off2 + len9Base, 0L)
        writeU32BE(huff, off2 + len9Base + 4, 3L)
        writeU32LE(huff, off4 + len9Base, 0L)
        writeU32LE(huff, off4 + len9Base + 4, 3L)
        return huff
    }

    private fun buildTestCdic(entries: List<Pair<Boolean, ByteArray>>): ByteArray {
        val headerLen = 16
        val ptrTableSize = entries.size * 2
        val payloadBuf = ByteArrayOutputStream()
        val offsets = IntArray(entries.size)
        for ((idx, item) in entries.withIndex()) {
            offsets[idx] = ptrTableSize + payloadBuf.size()
            val (isLeaf, data) = item
            val hdr = (if (isLeaf) 0x8000 else 0) or (data.size and 0x7FFF)
            payloadBuf.write((hdr ushr 8) and 0xFF)
            payloadBuf.write(hdr and 0xFF)
            payloadBuf.write(data)
        }
        val payloads = payloadBuf.toByteArray()
        val cdic = ByteArray(headerLen + ptrTableSize + payloads.size)
        writeAscii(cdic, 0, "CDIC")
        writeU32BE(cdic, 4, headerLen.toLong())
        writeU32BE(cdic, 8, entries.size.toLong())
        writeU32BE(cdic, 12, 6L)
        for (i in offsets.indices) {
            writeU16BE(cdic, headerLen + i * 2, offsets[i])
        }
        System.arraycopy(payloads, 0, cdic, headerLen + ptrTableSize, payloads.size)
        return cdic
    }

    private fun writeAscii(dst: ByteArray, offset: Int, text: String) {
        val bytes = text.toByteArray(Charsets.ISO_8859_1)
        System.arraycopy(bytes, 0, dst, offset, bytes.size)
    }

    private fun writeU16BE(dst: ByteArray, offset: Int, value: Int) {
        dst[offset] = ((value ushr 8) and 0xFF).toByte()
        dst[offset + 1] = (value and 0xFF).toByte()
    }

    private fun writeU32BE(dst: ByteArray, offset: Int, value: Long) {
        dst[offset] = ((value ushr 24) and 0xFF).toByte()
        dst[offset + 1] = ((value ushr 16) and 0xFF).toByte()
        dst[offset + 2] = ((value ushr 8) and 0xFF).toByte()
        dst[offset + 3] = (value and 0xFF).toByte()
    }

    private fun writeU32LE(dst: ByteArray, offset: Int, value: Long) {
        dst[offset] = (value and 0xFF).toByte()
        dst[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        dst[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        dst[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }
}
