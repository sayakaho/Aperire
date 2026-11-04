package com.dollchestra.aperire.data.parser.font

import com.dollchestra.aperire.domain.reader.FontClassification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

class OpenTypeParserTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun createSyntheticFont(
        sFamilyClass: Short = 0,
        bFamilyType: Byte = 0,
        bSerifStyle: Byte = 0,
        familyName: String? = "TestFont"
    ): File {
        val file = tempFolder.newFile("test_font.ttf")

        // 构建 name 表
        val nameTableBytes = if (familyName != null) {
            val nameBytes = familyName.toByteArray(StandardCharsets.UTF_16BE)
            val headerSize = 6
            val recordSize = 12
            val stringOffset = headerSize + recordSize
            val totalSize = stringOffset + nameBytes.size
            val bb = ByteBuffer.allocate(totalSize).order(ByteOrder.BIG_ENDIAN)
            bb.putShort(0) // format
            bb.putShort(1) // count = 1
            bb.putShort(stringOffset.toShort()) // stringOffset

            // NameRecord (12 bytes)
            bb.putShort(3) // platformID = 3 (Windows)
            bb.putShort(1) // encodingID = 1 (Unicode BMP)
            bb.putShort(0x0409) // languageID = US English
            bb.putShort(1) // nameID = 1 (Font Family)
            bb.putShort(nameBytes.size.toShort()) // length
            bb.putShort(0) // offset from stringOffset

            bb.put(nameBytes)
            bb.array()
        } else {
            ByteArray(0)
        }

        // 构建 OS/2 表 (至少 42 字节)
        val os2TableBytes = ByteBuffer.allocate(64).order(ByteOrder.BIG_ENDIAN).apply {
            putShort(4) // version
            put(ByteArray(28)) // 2..29: metrics
            putShort(sFamilyClass) // 30..31: sFamilyClass
            put(bFamilyType) // 32: panose[0]
            put(bSerifStyle) // 33: panose[1]
            put(ByteArray(8)) // 34..41: rest of panose
            put(ByteArray(22)) // pad to 64
        }.array()

        val numTables = 2
        val headerSize = 12
        val tableDirSize = 16 * numTables
        val os2Offset = headerSize + tableDirSize
        val nameOffset = os2Offset + os2TableBytes.size

        val fontBytes = ByteBuffer.allocate(nameOffset + nameTableBytes.size).order(ByteOrder.BIG_ENDIAN).apply {
            // Offset Table
            putInt(0x00010000) // sfntVersion (TrueType)
            putShort(numTables.toShort())
            putShort(0) // searchRange
            putShort(0) // entrySelector
            putShort(0) // rangeShift

            // Table Record 1: 'OS/2'
            putInt(0x4F532F32)
            putInt(0) // checkSum
            putInt(os2Offset)
            putInt(os2TableBytes.size)

            // Table Record 2: 'name'
            putInt(0x6E616D65)
            putInt(0) // checkSum
            putInt(nameOffset)
            putInt(nameTableBytes.size)

            // Tables data
            put(os2TableBytes)
            put(nameTableBytes)
        }.array()

        FileOutputStream(file).use { it.write(fontBytes) }
        return file
    }

    @Test
    fun parse_withSerifFamilyClass_identifiesSerif() {
        // Class 1 (Oldstyle Serifs), Subclass 2 -> 0x0102
        val font = createSyntheticFont(sFamilyClass = 0x0102.toShort(), familyName = "Garamond")
        val metadata = OpenTypeParser.parse(font)
        assertEquals("Garamond", metadata.familyName)
        assertEquals(FontClassification.Serif, metadata.classification)
    }

    @Test
    fun parse_withSansSerifFamilyClass_identifiesSansSerif() {
        // Class 8 (Sans Serif), Subclass 1 -> 0x0801
        val font = createSyntheticFont(sFamilyClass = 0x0801.toShort(), familyName = "Helvetica")
        val metadata = OpenTypeParser.parse(font)
        assertEquals("Helvetica", metadata.familyName)
        assertEquals(FontClassification.SansSerif, metadata.classification)
    }

    @Test
    fun parse_withScriptFamilyClass_identifiesScript() {
        // Class 10 (Scripts) -> 0x0A01
        val font = createSyntheticFont(sFamilyClass = 0x0A01.toShort(), familyName = "BrushScript")
        val metadata = OpenTypeParser.parse(font)
        assertEquals("BrushScript", metadata.familyName)
        assertEquals(FontClassification.Script, metadata.classification)
    }

    @Test
    fun parse_withZeroFamilyClass_andPanoseSerif_identifiesSerif() {
        // sFamilyClass = 0, PANOSE bSerifStyle = 2 (Cove)
        val font = createSyntheticFont(sFamilyClass = 0, bSerifStyle = 2, familyName = "CustomSerif")
        val metadata = OpenTypeParser.parse(font)
        assertEquals("CustomSerif", metadata.familyName)
        assertEquals(FontClassification.Serif, metadata.classification)
    }

    @Test
    fun parse_withZeroFamilyClass_andPanoseSans_identifiesSansSerif() {
        // sFamilyClass = 0, PANOSE bSerifStyle = 11 (Normal Sans)
        val font = createSyntheticFont(sFamilyClass = 0, bSerifStyle = 11, familyName = "CustomSans")
        val metadata = OpenTypeParser.parse(font)
        assertEquals("CustomSans", metadata.familyName)
        assertEquals(FontClassification.SansSerif, metadata.classification)
    }

    @Test
    fun parse_withZeroFamilyClass_andUnspecifiedPanose_returnsNullClassification() {
        // sFamilyClass = 0, PANOSE = all 0 (Any/Unspecified) -> 绝不胡乱猜测，必须返回 null
        val font = createSyntheticFont(sFamilyClass = 0, bFamilyType = 0, bSerifStyle = 0, familyName = "MysteryFont")
        val metadata = OpenTypeParser.parse(font)
        assertEquals("MysteryFont", metadata.familyName)
        assertNull(metadata.classification)
        assertEquals(false, metadata.isVariable)
        assertEquals(400, metadata.nativeWeight)
    }

    @Test
    fun parse_withCustomWeightClass_identifiesNativeWeight() {
        // OS/2 表中 usWeightClass = 700 (Bold)
        val file = tempFolder.newFile("bold_font.ttf")
        val os2Bytes = ByteBuffer.allocate(66).order(ByteOrder.BIG_ENDIAN).apply {
            putShort(4) // version
            putShort(500) // xAvgCharWidth
            putShort(700) // usWeightClass = 700
            put(ByteArray(26))
            putShort(0) // sFamilyClass
            put(ByteArray(10)) // panose
            put(ByteArray(22))
        }.array()

        val numTables = 1
        val headerSize = 12
        val tableDirSize = 16 * numTables
        val os2Offset = headerSize + tableDirSize

        val fontBytes = ByteBuffer.allocate(os2Offset + os2Bytes.size).order(ByteOrder.BIG_ENDIAN).apply {
            putInt(0x00010000)
            putShort(numTables.toShort())
            putShort(0)
            putShort(0)
            putShort(0)

            putInt(0x4F532F32) // 'OS/2'
            putInt(0)
            putInt(os2Offset)
            putInt(os2Bytes.size)

            put(os2Bytes)
        }.array()

        FileOutputStream(file).use { it.write(fontBytes) }
        val metadata = OpenTypeParser.parse(file)
        assertEquals(700, metadata.nativeWeight)
        assertEquals(false, metadata.isVariable)
    }

    @Test
    fun parse_withFvarWeightAxis_identifiesVariableFontRange() {
        val file = tempFolder.newFile("variable_font.ttf")

        // 构造 fvar 表 (含 1 个 wght 轴: 100.0 ~ 900.0)
        // 表头: major(2), minor(2), axesArrayOffset(2), reserved(2), axisCount(2), axisSize(2), instanceCount(2), instanceSize(2)
        // 紧接着 Axis record (20 字节): tag(4), min(4), default(4), max(4), flags(2), nameId(2)
        val fvarBytes = ByteBuffer.allocate(36).order(ByteOrder.BIG_ENDIAN).apply {
            putShort(1) // majorVersion = 1
            putShort(0) // minorVersion = 0
            putShort(16) // axesArrayOffset = 16 bytes
            putShort(2) // reserved = 2
            putShort(1) // axisCount = 1
            putShort(20) // axisSize = 20
            putShort(0) // instanceCount = 0
            putShort(0) // instanceSize = 0

            // Axis Record 1: 'wght' (0x77676874)
            putInt(0x77676874) // 'wght'
            putInt(100 shl 16) // min = 100.0 (16.16)
            putInt(400 shl 16) // default = 400.0
            putInt(900 shl 16) // max = 900.0
            putShort(0) // flags
            putShort(256) // nameId
        }.array()

        val numTables = 1
        val headerSize = 12
        val tableDirSize = 16 * numTables
        val fvarOffset = headerSize + tableDirSize

        val fontBytes = ByteBuffer.allocate(fvarOffset + fvarBytes.size).order(ByteOrder.BIG_ENDIAN).apply {
            putInt(0x00010000)
            putShort(numTables.toShort())
            putShort(0)
            putShort(0)
            putShort(0)

            putInt(0x66766172) // 'fvar'
            putInt(0)
            putInt(fvarOffset)
            putInt(fvarBytes.size)

            put(fvarBytes)
        }.array()

        FileOutputStream(file).use { it.write(fontBytes) }
        val metadata = OpenTypeParser.parse(file)
        assertEquals(true, metadata.isVariable)
        assertEquals(100, metadata.minWeight)
        assertEquals(900, metadata.maxWeight)
    }

    @Test
    fun parse_corruptedOrEmptyFile_returnsNullsGracefully() {
        val emptyFile = tempFolder.newFile("empty.ttf")
        val metadata = OpenTypeParser.parse(emptyFile)
        assertNull(metadata.familyName)
        assertNull(metadata.fullName)
        assertNull(metadata.classification)
    }
}
