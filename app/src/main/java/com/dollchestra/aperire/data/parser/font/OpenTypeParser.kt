package com.dollchestra.aperire.data.parser.font

import com.dollchestra.aperire.domain.reader.FontClassification
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets

data class ParsedFontMetadata(
    val familyName: String?,
    val fullName: String?,
    val classification: FontClassification?,
    val isVariable: Boolean = false,
    val minWeight: Int = 400,
    val maxWeight: Int = 400,
    val nativeWeight: Int = 400
)

/**
 * 依据 ISO/IEC 14496-22 (OpenType) 与 TrueType 国际规范实现的二进制字体元数据解析器。
 *
 * 专注于流式无锁读取 SFNT 标头、'OS/2' 表分类与字重指标、'fvar' 可变轴及 'name' 表字族名称，
 * 绝不使用模糊启发式猜测，确保分类与字体名称解析结果具备确定性与高判别力。
 */
object OpenTypeParser {

    private const val TAG_OS2 = 0x4F532F32 // 'OS/2'
    private const val TAG_NAME = 0x6E616D65 // 'name'
    private const val TAG_TTCF = 0x74746366 // 'ttcf' (TrueType Collection)
    private const val TAG_FVAR = 0x66766172 // 'fvar' (Font Variations)
    private const val TAG_WGHT = 0x77676874 // 'wght' (Weight Axis)

    fun parse(file: File): ParsedFontMetadata {
        if (!file.exists() || !file.isFile || file.length() < 32) {
            return ParsedFontMetadata(null, null, null)
        }
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                parseInternal(raf)
            }
        }.getOrDefault(ParsedFontMetadata(null, null, null))
    }

    private fun parseInternal(raf: RandomAccessFile): ParsedFontMetadata {
        var baseOffset = 0L
        val sfntVersion = raf.readInt()

        if (sfntVersion == TAG_TTCF) {
            // TrueType Collection 容器：跳转到首个包含字体的偏移量
            raf.seek(8L) // 跳过 version (uint32) 与 numFonts
            val numFonts = raf.readInt()
            if (numFonts <= 0) return ParsedFontMetadata(null, null, null)
            baseOffset = raf.readInt().toLong() and 0xFFFFFFFFL
            raf.seek(baseOffset)
            raf.readInt() // 读取首个字体的 sfntVersion
        }

        val numTables = raf.readUnsignedShort()
        raf.skipBytes(6) // searchRange, entrySelector, rangeShift

        var os2Offset = 0L
        var os2Length = 0L
        var nameOffset = 0L
        var nameLength = 0L
        var fvarOffset = 0L
        var fvarLength = 0L

        for (i in 0 until numTables) {
            val tag = raf.readInt()
            raf.skipBytes(4) // checkSum
            val offset = raf.readInt().toLong() and 0xFFFFFFFFL
            val length = raf.readInt().toLong() and 0xFFFFFFFFL

            when (tag) {
                TAG_OS2 -> {
                    os2Offset = offset
                    os2Length = length
                }
                TAG_NAME -> {
                    nameOffset = offset
                    nameLength = length
                }
                TAG_FVAR -> {
                    fvarOffset = offset
                    fvarLength = length
                }
            }
        }

        val classification = if (os2Offset > 0L && os2Length >= 34) {
            parseOs2Classification(raf, os2Offset)
        } else {
            null
        }

        val nativeWeight = if (os2Offset > 0L && os2Length >= 6) {
            parseOs2Weight(raf, os2Offset)
        } else {
            400
        }

        val (familyName, fullName) = if (nameOffset > 0L && nameLength > 6) {
            parseNameTable(raf, nameOffset, nameLength)
        } else {
            null to null
        }

        val variableWeightRange = if (fvarOffset > 0L && fvarLength >= 16) {
            parseFvarWeightAxis(raf, fvarOffset, fvarLength)
        } else {
            null
        }

        return ParsedFontMetadata(
            familyName = familyName,
            fullName = fullName,
            classification = classification,
            isVariable = variableWeightRange != null,
            minWeight = variableWeightRange?.first ?: nativeWeight,
            maxWeight = variableWeightRange?.second ?: nativeWeight,
            nativeWeight = nativeWeight
        )
    }

    /**
     * 依据 OpenType OS/2 表读取 usWeightClass（偏移 +4..+5，uint16）。
     */
    private fun parseOs2Weight(raf: RandomAccessFile, os2Offset: Long): Int {
        raf.seek(os2Offset + 4)
        val weight = raf.readUnsignedShort()
        return if (weight in 1..1000) weight else 400
    }

    /**
     * 依据 OpenType fvar 表结构解析 'wght' 轴取值范围 (16.16 Fixed)。
     */
    private fun parseFvarWeightAxis(
        raf: RandomAccessFile,
        fvarOffset: Long,
        fvarLength: Long
    ): Pair<Int, Int>? {
        raf.seek(fvarOffset + 4) // 跳过 majorVersion (2) + minorVersion (2)
        val axesArrayOffset = raf.readUnsignedShort()
        raf.skipBytes(2) // reserved
        val axisCount = raf.readUnsignedShort()
        val axisSize = raf.readUnsignedShort()

        if (axisCount <= 0 || axisSize < 12 || axesArrayOffset < 8) return null
        val axesStart = fvarOffset + axesArrayOffset
        if (axesStart + axisCount * axisSize > fvarOffset + fvarLength) return null

        for (i in 0 until axisCount) {
            raf.seek(axesStart + i * axisSize)
            val axisTag = raf.readInt()
            if (axisTag == TAG_WGHT) {
                val minFixed = raf.readInt()
                raf.skipBytes(4) // defaultValue
                val maxFixed = raf.readInt()
                val minWeight = Math.round(minFixed.toDouble() / 65536.0).toInt().coerceIn(1, 1000)
                val maxWeight = Math.round(maxFixed.toDouble() / 65536.0).toInt().coerceIn(minWeight, 1000)
                return minWeight to maxWeight
            }
        }
        return null
    }

    /**
     * 严格依据 OpenType OS/2 表规范提取 sFamilyClass 与 PANOSE 字体分类。
     */
    private fun parseOs2Classification(raf: RandomAccessFile, os2Offset: Long): FontClassification? {
        // OS/2 表结构：
        // 0..1: version
        // 2..29: 各类 metrics 指标
        // 30..31: sFamilyClass (int16: 高字节为 ClassID，低字节为 SubClassID)
        // 32..41: panose (10 字节)
        raf.seek(os2Offset + 30)
        val sFamilyClass = raf.readShort().toInt()
        val classId = (sFamilyClass shr 8) and 0xFF

        when (classId) {
            1, 2, 3, 4, 5, 7 -> return FontClassification.Serif
            8 -> return FontClassification.SansSerif
            10 -> return FontClassification.Script
        }

        // sFamilyClass 未分类 (0) 或非标准值时，回退校验 PANOSE 10 字节矩阵
        raf.seek(os2Offset + 32)
        val panose = ByteArray(10)
        raf.readFully(panose)

        val bFamilyType = panose[0].toInt() and 0xFF
        val bSerifStyle = panose[1].toInt() and 0xFF

        return when {
            bFamilyType == 3 -> FontClassification.Script
            bSerifStyle in 2..10 -> FontClassification.Serif
            bSerifStyle in 11..13 -> FontClassification.SansSerif
            else -> null // 未明确指定分类，坚决不主观臆测，返回 null
        }
    }

    /**
     * 解析 OpenType 'name' 表提取字族名称与完整字体名。
     */
    private fun parseNameTable(
        raf: RandomAccessFile,
        nameOffset: Long,
        nameLength: Long
    ): Pair<String?, String?> {
        raf.seek(nameOffset)
        val format = raf.readUnsignedShort()
        val count = raf.readUnsignedShort()
        val stringOffset = raf.readUnsignedShort().toLong()

        val stringStorageBase = nameOffset + stringOffset
        if (stringStorageBase >= nameOffset + nameLength) return null to null

        var bestFamilyName: String? = null
        var bestFullName: String? = null
        var bestFamilyScore = -1
        var bestFullScore = -1

        for (i in 0 until count) {
            val platformId = raf.readUnsignedShort()
            val encodingId = raf.readUnsignedShort()
            val languageId = raf.readUnsignedShort()
            val nameId = raf.readUnsignedShort()
            val length = raf.readUnsignedShort()
            val offset = raf.readUnsignedShort().toLong()

            if (nameId != 1 && nameId != 4 && nameId != 16) continue
            if (length <= 0) continue

            val currentPos = raf.filePointer
            val recordStrPos = stringStorageBase + offset
            if (recordStrPos + length <= nameOffset + nameLength) {
                raf.seek(recordStrPos)
                val bytes = ByteArray(length)
                raf.readFully(bytes)

                val str = when {
                    platformId == 3 && (encodingId == 1 || encodingId == 10) -> {
                        String(bytes, StandardCharsets.UTF_16BE)
                    }
                    platformId == 0 -> {
                        String(bytes, StandardCharsets.UTF_16BE)
                    }
                    platformId == 1 && encodingId == 0 -> {
                        String(bytes, StandardCharsets.ISO_8859_1)
                    }
                    else -> null
                }?.trim()?.takeIf { it.isNotEmpty() }

                if (str != null) {
                    val score = scoreRecord(platformId, languageId, nameId)
                    if (nameId == 1 || nameId == 16) {
                        if (score > bestFamilyScore) {
                            bestFamilyScore = score
                            bestFamilyName = str
                        }
                    }
                    if (nameId == 4) {
                        if (score > bestFullScore) {
                            bestFullScore = score
                            bestFullName = str
                        }
                    }
                }
            }
            raf.seek(currentPos)
        }

        return (bestFamilyName ?: bestFullName) to bestFullName
    }

    /**
     * 计算名字记录语言与平台特异性权重。
     * 优先匹配简体中文 (0x0804)、繁体中文 (0x0404)、日语 (0x0411) 与美式英语 (0x0409)。
     */
    private fun scoreRecord(platformId: Int, languageId: Int, nameId: Int): Int {
        var score = 0
        // 优先采用 Typographic Family Name (nameId 16)
        if (nameId == 16) score += 20
        // 优先 Windows (3) 与 Unicode (0) 平台
        if (platformId == 3) score += 10
        else if (platformId == 0) score += 8

        when (languageId) {
            0x0804 -> score += 50 // 简体中文
            0x0404 -> score += 45 // 繁体中文 (台湾)
            0x0C04 -> score += 40 // 繁体中文 (香港)
            0x0411 -> score += 35 // 日语
            0x0409 -> score += 30 // 英语 (美国)
            else -> score += 5
        }
        return score
    }
}
