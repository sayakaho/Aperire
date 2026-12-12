package com.dollchestra.aperire.data.parser.mobi

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.collection.LruCache
import com.dollchestra.aperire.data.parser.BookArchive
import com.dollchestra.aperire.data.parser.trimIncompleteUtf8TrailingBytes
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.domain.book.WordCounter
import com.dollchestra.aperire.domain.reader.ReaderPathMath.normalizePath
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.charset.Charset
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.Inflater

internal data class MobiChapterDescriptor(
    val index: Int,
    val path: String,
    val title: String,
    val byteLength: Long
)

/**
 * MOBI / AZW3 (KF8) 只读虚拟文件系统容器，实现 [BookArchive] 契约。
 *
 * 将底层 PalmDB 记录映射为标准虚拟路径：
 * - `text/partNNNN.xhtml`：按需懒解压并重写的章节文档；
 * - `styles/flowNNNN.css`：KF8 独立样式流；
 * - `images/resNNNNN.<ext>` / `fonts/resNNNNN.<ext>`：内嵌图片与反混淆后的字体资源。
 */
class MobiArchive private constructor(
    private val pdb: PdbReader
) : BookArchive {

    @Volatile
    private var isClosed = false

    private val decodeLock = Any()
    private val cacheLock = Any()
    private val activeForegroundReads = AtomicInteger(0)

    private val textRecordCache = object : LruCache<Int, ByteArray>(TEXT_RECORD_CACHE_BYTES) {
        override fun sizeOf(key: Int, value: ByteArray): Int = value.size
    }
    private val resourceCache = object : LruCache<String, ByteArray>(RESOURCE_CACHE_BYTES) {
        override fun sizeOf(key: String, value: ByteArray): Int = value.size
    }

    internal val headers: MobiBookHeaders
    internal val isKf8: Boolean
    internal val chapters: List<MobiChapterDescriptor>
    internal val tocTree: List<TocNode>
    internal val coverPath: String?

    private val decompressor: MobiRecordDecompressor
    private val recordLengths: IntArray
    private val recordStartOffsets: LongArray
    private var indexedRecordCount = 0

    private val resourceEntries = LinkedHashMap<String, ResourceSlot>()
    private val resourcePathById = HashMap<Int, String>()
    private val flowSlotsByIndex = HashMap<Int, FlowSlot>()

    private val kf8Sections = ArrayList<Kf8SectionSpec>()
    private val kf8FragToSection = HashMap<Int, Int>()
    private val kf8Intervals = ArrayList<Kf8OffsetRange>()
    private val mobi6Sections = ArrayList<Mobi6SectionSpec>()
    private val chapterIndexByPath = HashMap<String, Int>()
    private val virtualPaths = HashSet<String>()

    private data class ResourceSlot(val recordIndex: Int, val path: String, val isFont: Boolean)
    private data class FlowSlot(val flowIndex: Int, val startOffset: Long, val endOffset: Long)
    private data class Kf8FragSpec(val fid: Int, val insertOffset: Long, val startOffset: Long, val length: Long)
    private data class Kf8OffsetRange(val start: Long, val end: Long, val sectionIndex: Int)

    private data class Kf8SectionSpec(
        val index: Int,
        val path: String,
        val skelStart: Long,
        val skelLength: Long,
        val fragments: List<Kf8FragSpec>
    )

    private data class Mobi6SectionSpec(
        val index: Int,
        val path: String,
        val startOffset: Long,
        val endOffset: Long
    )

    init {
        headers = MobiHeaderParser.parse(pdb)
        val active = headers.active
        isKf8 = active.isKf8

        decompressor = buildDecompressor(pdb, active)
        val count = active.textRecordCount.coerceAtLeast(0)
        recordLengths = IntArray(count) { -1 }
        recordStartOffsets = LongArray(count + 1)

        indexResources()
        coverPath = resolveCoverPath()

        val (builtChapters, builtToc) = if (isKf8) buildKf8Structure() else buildMobi6Structure()
        chapters = builtChapters
        tocTree = builtToc
    }

    override fun <T> withForegroundPriority(block: () -> T): T {
        activeForegroundReads.incrementAndGet()
        return try {
            block()
        } finally {
            activeForegroundReads.decrementAndGet()
        }
    }

    override fun hasPendingForegroundRead(): Boolean = activeForegroundReads.get() > 0

    override fun hasEntry(path: String): Boolean {
        checkNotClosed()
        val key = entryKey(path)
        return virtualPaths.contains(key) || resolveFlowEntry(key) != null
    }

    override fun readBytes(path: String): ByteArray {
        checkNotClosed()
        val key = entryKey(path)
        synchronized(cacheLock) { resourceCache.get(key) }?.let { return it }

        val data = chapterIndexByPath[key]?.let { renderChapterBytes(it) }
            ?: resolveFlowEntry(key)?.let { (flow, ext) -> renderFlowBytes(flow, ext) }
            ?: resourceEntries[key]?.let { readResourceBytes(it) }
            ?: error("Entry '$path' not found in MOBI archive")

        if (data.size <= MAX_ENTRY_CACHE_SIZE) {
            synchronized(cacheLock) { resourceCache.put(key, data) }
        }
        return data
    }

    override fun readBytesOrNull(path: String): ByteArray? {
        checkNotClosed()
        if (!hasEntry(path)) return null
        return runCatching { readBytes(path) }.getOrNull()
    }

    override fun readText(path: String, charset: Charset): String {
        val raw = readBytes(path)
        return if (raw.isEmpty()) "" else String(raw, charset)
    }

    override fun readTextOrNull(path: String, charset: Charset): String? {
        checkNotClosed()
        if (!hasEntry(path)) return null
        return runCatching { readText(path, charset) }.getOrNull()
    }

    override fun readTextPrefix(path: String, maxBytes: Int): String {
        val raw = readBytes(path)
        if (raw.isEmpty()) return ""
        val limit = trimIncompleteUtf8TrailingBytes(raw, minOf(raw.size, maxBytes))
        return String(raw, 0, limit, Charsets.UTF_8)
    }

    override fun <T> useEntryStream(path: String, block: (InputStream) -> T): T? {
        checkNotClosed()
        val bytes = readBytesOrNull(path) ?: return null
        return ByteArrayInputStream(bytes).use(block)
    }

    override fun extractEntryPath(rawPath: String): String = splitHref(rawPath).first

    override fun splitHref(href: String): Pair<String, String?> {
        checkNotClosed()
        if (href.isEmpty()) return Pair("", null)
        val pathWithoutPipe = href.substringBefore('|')
        val normBase = normalizePath(pathWithoutPipe)
        val normKey = normBase.lowercase()
        if (virtualPaths.contains(normKey) || resolveFlowEntry(normKey) != null) {
            return Pair(normBase, null)
        }
        return if (pathWithoutPipe.contains('#')) {
            Pair(
                normalizePath(pathWithoutPipe.substringBeforeLast('#')),
                pathWithoutPipe.substringAfterLast('#').takeIf { it.isNotEmpty() }
            )
        } else {
            Pair(normBase, null)
        }
    }

    /**
     * 零正则重写、零缓存污染的物理节字数统计，专供导入阶段快速计算全书与分章字数。
     */
    internal fun countSectionWords(sectionIndex: Int): Long {
        checkNotClosed()
        val charset = headers.active.charset
        val isUtf8 = charset == Charsets.UTF_8
        return if (isKf8) {
            val spec = kf8Sections.getOrNull(sectionIndex) ?: return 0L
            val raw = assembleKf8RawBytes(spec)
            countRawHtmlBytes(raw, isUtf8, charset)
        } else {
            val spec = mobi6Sections.getOrNull(sectionIndex) ?: return 0L
            val length = (spec.endOffset - spec.startOffset).coerceAtLeast(0L)
            if (length == 0L) return 0L
            val raw = readTextSlice(spec.startOffset, length)
            countRawHtmlBytes(raw, isUtf8, charset)
        }
    }

    override fun close() {
        synchronized(decodeLock) {
            if (isClosed) return
            isClosed = true
        }
        synchronized(cacheLock) {
            textRecordCache.evictAll()
            resourceCache.evictAll()
        }
        pdb.close()
    }

    private fun countRawHtmlBytes(raw: ByteArray, isUtf8: Boolean, charset: Charset): Long {
        if (raw.isEmpty()) return 0L
        if (isUtf8) {
            val utf8Count = WordCounter.countHtmlUtf8Bytes(raw)
            if (utf8Count >= 0L) return utf8Count
        }
        return WordCounter.countHtml(String(raw, charset))
    }

    // region 1. Compression & Lazy Text Stream Access

    private fun buildDecompressor(pdb: PdbReader, header: MobiSectionHeader): MobiRecordDecompressor {
        return when (header.compression) {
            MobiCompression.COMPRESSION_NONE -> MobiRecordDecompressor { data, len ->
                if (len == data.size) data else data.copyOf(len)
            }
            MobiCompression.COMPRESSION_PALMDOC -> MobiRecordDecompressor { data, len ->
                MobiCompression.decompressPalmDoc(data, len)
            }
            MobiCompression.COMPRESSION_HUFFCDIC -> {
                val huffRecIdx = header.resolveRecordIndex(header.huffRecordOffset)
                    ?: throw IOException("HUFF/CDIC compressed book missing HUFF record offset")
                val huffRecord = pdb.readRecord(huffRecIdx)
                val maxCdicRecords = (pdb.recordCount - 1 - huffRecIdx).coerceAtLeast(0)
                val cdicCount = minOf((header.huffRecordCount - 1).coerceAtLeast(0), maxCdicRecords, MAX_CDIC_RECORDS)
                val cdicRecords = ArrayList<ByteArray>(cdicCount)
                for (i in 1..cdicCount) {
                    val idx = huffRecIdx + i
                    if (idx < pdb.recordCount) cdicRecords.add(pdb.readRecord(idx))
                }
                HuffCdicDecoder(huffRecord, cdicRecords)
            }
            else -> throw IOException("Unsupported MOBI compression type: ${header.compression}")
        }
    }

    private fun readDecompressedTextRecord(relativeIndex: Int): ByteArray {
        synchronized(cacheLock) { textRecordCache.get(relativeIndex) }?.let { return it }
        return synchronized(decodeLock) {
            checkNotClosed()
            synchronized(cacheLock) { textRecordCache.get(relativeIndex) }?.let { return it }
            val raw = pdb.readRecord(headers.active.firstTextRecord + relativeIndex)
            val validLen = MobiCompression.stripTrailingBytesLength(raw, headers.active.extraDataFlags)
            val decoded = decompressor.decompress(raw, validLen)
            synchronized(cacheLock) { textRecordCache.put(relativeIndex, decoded) }
            decoded
        }
    }

    private fun ensureTextIndexedUpTo(targetByteOffset: Long): Long = synchronized(decodeLock) {
        while (indexedRecordCount < recordLengths.size && recordStartOffsets[indexedRecordCount] < targetByteOffset) {
            val decoded = readDecompressedTextRecord(indexedRecordCount)
            recordLengths[indexedRecordCount] = decoded.size
            recordStartOffsets[indexedRecordCount + 1] = recordStartOffsets[indexedRecordCount] + decoded.size
            indexedRecordCount++
        }
        recordStartOffsets[indexedRecordCount]
    }

    private fun readTextSlice(startOffset: Long, length: Long): ByteArray {
        if (length <= 0L || recordLengths.isEmpty()) return ByteArray(0)
        val safeStart = startOffset.coerceAtLeast(0L)
        val requestedEnd = safeStart + length
        val availableEnd = ensureTextIndexedUpTo(requestedEnd)
        val effectiveEnd = minOf(requestedEnd, availableEnd)
        if (effectiveEnd <= safeStart) return ByteArray(0)

        val outLen = (effectiveEnd - safeStart).coerceAtMost(MAX_ENTRY_CACHE_SIZE.toLong()).toInt()
        val out = ByteArray(outLen)

        var recIdx = findRecordContaining(safeStart)
        var written = 0
        var cursor = safeStart
        while (written < outLen && recIdx < indexedRecordCount) {
            val recStart = recordStartOffsets[recIdx]
            val recBytes = readDecompressedTextRecord(recIdx)
            val inRecStart = (cursor - recStart).toInt().coerceIn(0, recBytes.size)
            val available = recBytes.size - inRecStart
            if (available > 0) {
                val copyLen = minOf(available, outLen - written)
                System.arraycopy(recBytes, inRecStart, out, written, copyLen)
                written += copyLen
                cursor += copyLen
            }
            recIdx++
        }
        return if (written < outLen) out.copyOf(written) else out
    }

    private fun findRecordContaining(byteOffset: Long): Int {
        var lo = 0
        var hi = (indexedRecordCount - 1).coerceAtLeast(0)
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val start = recordStartOffsets[mid]
            val end = recordStartOffsets[mid + 1]
            when {
                byteOffset < start -> hi = mid - 1
                byteOffset >= end -> lo = mid + 1
                else -> return mid
            }
        }
        return lo.coerceIn(0, (indexedRecordCount - 1).coerceAtLeast(0))
    }

    // endregion

    // region 2. Embedded Images, Cover & Obfuscated Fonts

    private fun indexResources() {
        val start = headers.resourceStart
        if (start !in 1 until pdb.recordCount) return
        val endExclusive = if (headers.isCombo && start < headers.active.headerRecordIndex) {
            headers.active.headerRecordIndex.coerceIn(start, pdb.recordCount)
        } else {
            pdb.recordCount
        }

        for (recIdx in start until endExclusive) {
            val prefix = pdb.readRecordPrefix(recIdx, RESOURCE_SNIFF_BYTES)
            if (prefix.size < 4 || isSentinelRecord(prefix)) continue

            val resId = recIdx - start + 1
            if (readAscii(prefix, 0, 4) == "FONT") {
                val ext = sniffFontExtension(recIdx, prefix)
                val path = "fonts/res${resId.toString().padStart(5, '0')}.$ext"
                val key = entryKey(path)
                resourceEntries[key] = ResourceSlot(recIdx, path, isFont = true)
                resourcePathById[resId] = path
                virtualPaths.add(key)
                continue
            }

            val imageExt = sniffImageExtension(prefix)
            if (imageExt != null) {
                val path = "images/res${resId.toString().padStart(5, '0')}.$imageExt"
                val key = entryKey(path)
                resourceEntries[key] = ResourceSlot(recIdx, path, isFont = false)
                resourcePathById[resId] = path
                virtualPaths.add(key)
            }
        }
    }

    private fun resolveCoverPath(): String? {
        val meta = headers.metadata
        if (!meta.hasFakeCover) {
            meta.coverOffset?.let { offset ->
                resourcePathById[offset + 1]?.takeIf { it.startsWith("images/") }?.let { return it }
            }
        }
        meta.thumbnailOffset?.let { offset ->
            resourcePathById[offset + 1]?.takeIf { it.startsWith("images/") }?.let { return it }
        }
        return null
    }

    private fun readResourceBytes(slot: ResourceSlot): ByteArray {
        val raw = pdb.readRecord(slot.recordIndex)
        return if (slot.isFont) decodeFontRecord(raw) else raw
    }

    /**
     * 极速嗅探 FONT 记录前 4 字节魔数：仅读取头部必要字节并最多解压 4 字节，避免 open() 时全量解压数 MB 字体。
     */
    private fun sniffFontExtension(recIdx: Int, headerPrefix: ByteArray): String {
        if (headerPrefix.size < 24) return "ttf"
        val flags = readU32BE(headerPrefix, 8).toInt()
        val dataStart = readU32BE(headerPrefix, 12).toInt().coerceAtLeast(24)
        val xorKeyLen = readU32BE(headerPrefix, 16).toInt().coerceAtLeast(0)
        val xorKeyStart = readU32BE(headerPrefix, 20).toInt().coerceAtLeast(0)
        val isCompressed = (flags and 0x01) != 0
        val isXorEncrypted = (flags and 0x02) != 0

        val payloadNeed = if (isCompressed) FONT_SNIFF_ZLIB_BYTES else 4
        val prefixNeed = maxOf(
            dataStart + payloadNeed,
            if (isXorEncrypted && xorKeyLen > 0) xorKeyStart + xorKeyLen else 0
        )
        val raw = pdb.readRecordPrefix(recIdx, prefixNeed)
        if (raw.size <= dataStart) return "ttf"

        val payload = raw.copyOfRange(dataStart, dataStart + minOf(raw.size - dataStart, payloadNeed))
        if (isXorEncrypted && xorKeyLen > 0 && xorKeyStart + xorKeyLen <= raw.size) {
            applyFontXor(payload, raw, xorKeyStart, xorKeyLen)
        }
        val magicBytes = if (isCompressed) inflateFontMagic4(payload) ?: return "ttf" else payload
        return mapFontMagicToExtension(magicBytes)
    }

    private fun applyFontXor(payload: ByteArray, raw: ByteArray, xorKeyStart: Int, xorKeyLen: Int) {
        val xorLimit = minOf(payload.size, FONT_XOR_MAX_BYTES)
        for (i in 0 until xorLimit) {
            payload[i] = (payload[i].toInt() xor raw[xorKeyStart + (i % xorKeyLen)].toInt()).toByte()
        }
    }

    private fun inflateFontMagic4(payload: ByteArray): ByteArray? {
        val out = ByteArray(4)
        val inflater = Inflater()
        return try {
            inflater.setInput(payload)
            var got = 0
            while (got < 4 && !inflater.finished()) {
                val count = inflater.inflate(out, got, 4 - got)
                if (count == 0) break
                got += count
            }
            if (got >= 4) out else null
        } catch (_: Exception) {
            null
        } finally {
            inflater.end()
        }
    }

    private fun mapFontMagicToExtension(magicBytes: ByteArray): String {
        if (magicBytes.size < 4) return "ttf"
        return when (readAscii(magicBytes, 0, 4)) {
            "OTTO" -> "otf"
            "wOFF" -> "woff"
            "wOF2" -> "woff2"
            else -> "ttf"
        }
    }

    private fun decodeFontRecord(raw: ByteArray): ByteArray {
        if (raw.size < 24 || readAscii(raw, 0, 4) != "FONT") return raw
        val flags = readU32BE(raw, 8).toInt()
        val dataStart = readU32BE(raw, 12).toInt().coerceIn(24, raw.size)
        val xorKeyLen = readU32BE(raw, 16).toInt().coerceAtLeast(0)
        val xorKeyStart = readU32BE(raw, 20).toInt().coerceIn(0, raw.size)

        val payload = raw.copyOfRange(dataStart, raw.size)
        val isCompressed = (flags and 0x01) != 0
        val isXorEncrypted = (flags and 0x02) != 0

        if (isXorEncrypted && xorKeyLen > 0 && xorKeyStart + xorKeyLen <= raw.size) {
            val xorLimit = minOf(payload.size, FONT_XOR_MAX_BYTES)
            for (i in 0 until xorLimit) {
                payload[i] = (payload[i].toInt() xor raw[xorKeyStart + (i % xorKeyLen)].toInt()).toByte()
            }
        }
        if (!isCompressed) return payload

        val inflater = Inflater()
        return try {
            inflater.setInput(payload)
            val initialCap = minOf(payload.size.toLong() * 2L, 256L * 1024L).toInt().coerceAtLeast(1024)
            val out = ByteArrayOutputStream(initialCap)
            val buf = ByteArray(8192)
            while (!inflater.finished()) {
                val count = inflater.inflate(buf)
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    if (out.size().toLong() + count.toLong() > MAX_FONT_RECORD_BYTES) {
                        throw IOException("MOBI font record exceeds maximum allowed size")
                    }
                    out.write(buf, 0, count)
                }
            }
            out.toByteArray()
        } finally {
            inflater.end()
        }
    }

    // endregion

    // region 3. KF8 (AZW3) Structure, Assembly & Rewriting

    private fun buildKf8Structure(): Pair<List<MobiChapterDescriptor>, List<TocNode>> {
        val active = headers.active
        val fdstFlows = parseFdstFlows(active)
        val flow0End = fdstFlows.firstOrNull()?.second ?: active.textLength

        for (i in 1 until fdstFlows.size) {
            val (start, end) = fdstFlows[i]
            flowSlotsByIndex[i] = FlowSlot(i, start, end)
        }

        val skelTable = active.resolveRecordIndex(active.skeletonIndex)?.let { IndxParser.parse(pdb, it, active.charset) }
        val fragTable = active.resolveRecordIndex(active.fragmentIndex)?.let { IndxParser.parse(pdb, it, active.charset) }

        if (skelTable != null && skelTable.entries.isNotEmpty() && fragTable != null) {
            var fragCursor = 0
            for ((sectionIdx, skel) in skelTable.entries.withIndex()) {
                val rawChunkCount = skel.tags[1]?.firstOrNull() ?: 0
                val chunkCount = rawChunkCount.coerceIn(0, (fragTable.entries.size - fragCursor).coerceAtLeast(0))
                val skelPos = skel.tags[6]?.getOrNull(0)?.toLong() ?: 0L
                val skelLen = skel.tags[6]?.getOrNull(1)?.toLong() ?: 0L
                val skelEnd = skelPos + skelLen
                val sectionFrags = ArrayList<Kf8FragSpec>(chunkCount)

                if (skelLen > 0L) {
                    kf8Intervals.add(Kf8OffsetRange(skelPos, skelEnd, sectionIdx))
                }
                for (k in 0 until chunkCount) {
                    if (fragCursor >= fragTable.entries.size) break
                    val frag = fragTable.entries[fragCursor]
                    val insertPos = frag.name.toLongOrNull() ?: skelPos
                    // KF8 FRAG tags[6][0] 相对于所属 skeleton 末尾 (skelPos + skelLen)
                    val fragPos = skelEnd + (frag.tags[6]?.getOrNull(0)?.toLong() ?: 0L)
                    val fragLen = frag.tags[6]?.getOrNull(1)?.toLong() ?: 0L
                    sectionFrags.add(Kf8FragSpec(fragCursor, insertPos, fragPos, fragLen))
                    if (fragLen > 0L) {
                        kf8Intervals.add(Kf8OffsetRange(fragPos, fragPos + fragLen, sectionIdx))
                    }
                    kf8FragToSection[fragCursor] = sectionIdx
                    fragCursor++
                }

                val path = "text/part${sectionIdx.toString().padStart(4, '0')}.xhtml"
                val key = entryKey(path)
                kf8Sections.add(Kf8SectionSpec(sectionIdx, path, skelPos, skelLen, sectionFrags))
                chapterIndexByPath[key] = sectionIdx
                virtualPaths.add(key)
            }
        }

        if (kf8Sections.isEmpty()) {
            val path = "text/part0000.xhtml"
            val key = entryKey(path)
            kf8Sections.add(Kf8SectionSpec(0, path, 0L, flow0End, emptyList()))
            if (flow0End > 0L) kf8Intervals.add(Kf8OffsetRange(0L, flow0End, 0))
            chapterIndexByPath[key] = 0
            virtualPaths.add(key)
        }
        kf8Intervals.sortBy { it.start }

        val ncxTable = active.resolveRecordIndex(active.ncxIndex)?.let { IndxParser.parse(pdb, it, active.charset) }
        val titleBySection = HashMap<Int, String>()
        val tocTree = if (ncxTable != null && ncxTable.entries.isNotEmpty()) {
            buildTocFromNcx(ncxTable) { entry ->
                val fid = entry.tags[6]?.firstOrNull()
                if (fid != null && kf8FragToSection.containsKey(fid)) {
                    kf8FragToSection[fid]
                } else {
                    entry.tags[1]?.firstOrNull()?.toLong()?.let(::resolveKf8SectionByOffset)
                }
            }.also { collectFirstTitles(it, titleBySection) }
        } else emptyList()

        val descriptors = kf8Sections.map { sec ->
            val totalBytes = sec.skelLength + sec.fragments.sumOf { it.length }
            val fallbackTitle = if (sec.index == 0 && coverPath != null && totalBytes < 2048) "Cover" else "Section ${sec.index + 1}"
            MobiChapterDescriptor(sec.index, sec.path, titleBySection[sec.index] ?: fallbackTitle, totalBytes)
        }
        return Pair(descriptors, tocTree)
    }

    private fun parseFdstFlows(header: MobiSectionHeader): List<Pair<Long, Long>> {
        val fdstIdx = header.resolveRecordIndex(header.fdstIndex) ?: return emptyList()
        if (fdstIdx !in 0 until pdb.recordCount) return emptyList()
        val rec = pdb.readRecord(fdstIdx)
        if (rec.size < 12 || readAscii(rec, 0, 4) != "FDST") return emptyList()
        val sectionOffsetLong = readU32BE(rec, 4)
        if (sectionOffsetLong < 12L || sectionOffsetLong > rec.size.toLong()) return emptyList()
        val sectionOffset = sectionOffsetLong.toInt()
        val count = minOf(readU32BE(rec, 8), ((rec.size - sectionOffset) / 8).toLong()).toInt().coerceAtLeast(0)
        return List(count) { i ->
            val pos = sectionOffset + i * 8
            Pair(readU32BE(rec, pos), readU32BE(rec, pos + 4))
        }
    }

    private fun ensureKf8ChapterBudget(projectedBytes: Long) {
        if (projectedBytes > MAX_KF8_CHAPTER_BYTES) {
            throw IOException("KF8 chapter exceeds maximum allowed size")
        }
    }

    private fun resolveKf8SectionByOffset(bytePos: Long): Int? {
        var lo = 0
        var hi = kf8Intervals.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val interval = kf8Intervals[mid]
            when {
                bytePos < interval.start -> hi = mid - 1
                bytePos >= interval.end -> lo = mid + 1
                else -> return interval.sectionIndex
            }
        }
        return null
    }

    private fun assembleKf8RawBytes(spec: Kf8SectionSpec): ByteArray {
        val skelBytes = readTextSlice(spec.skelStart, spec.skelLength)
        if (spec.fragments.isEmpty()) {
            ensureKf8ChapterBudget(skelBytes.size.toLong())
            return skelBytes
        }
        val estimatedSize = (skelBytes.size.toLong() + spec.fragments.sumOf { it.length.coerceAtLeast(0L) })
            .coerceIn(1024L, 512L * 1024L)
            .toInt()
        val out = ByteArrayOutputStream(estimatedSize)
        var skelCursor = 0
        var insertedBytes = 0L
        for (frag in spec.fragments) {
            val skelTarget = (frag.insertOffset - spec.skelStart - insertedBytes)
                .toInt()
                .coerceIn(skelCursor, skelBytes.size)
            if (skelTarget > skelCursor) {
                val skelChunkLen = skelTarget - skelCursor
                ensureKf8ChapterBudget(out.size().toLong() + skelChunkLen.toLong())
                out.write(skelBytes, skelCursor, skelChunkLen)
                skelCursor = skelTarget
            }
            val fragBytes = readTextSlice(frag.startOffset, frag.length)
            ensureKf8ChapterBudget(out.size().toLong() + fragBytes.size.toLong())
            out.write(fragBytes)
            insertedBytes += fragBytes.size
        }
        if (skelCursor < skelBytes.size) {
            val tailLen = skelBytes.size - skelCursor
            ensureKf8ChapterBudget(out.size().toLong() + tailLen.toLong())
            out.write(skelBytes, skelCursor, tailLen)
        }
        return out.toByteArray()
    }

    private fun renderKf8Chapter(sectionIndex: Int): ByteArray {
        val rawHtml = String(assembleKf8RawBytes(kf8Sections[sectionIndex]), headers.active.charset)
        return ensureHtmlDocument(rewriteKf8HtmlLinks(rawHtml)).toByteArray(Charsets.UTF_8)
    }

    private fun resolveFlowEntry(normalizedLowerKey: String): Pair<FlowSlot, String>? {
        val match = FLOW_PATH_REGEX.matchEntire(normalizedLowerKey) ?: return null
        val flowIdx = match.groupValues[1].toIntOrNull() ?: return null
        val slot = flowSlotsByIndex[flowIdx] ?: return null
        return Pair(slot, match.groupValues[2].lowercase())
    }

    private fun renderFlowBytes(flow: FlowSlot, ext: String): ByteArray {
        val raw = readTextSlice(flow.startOffset, flow.endOffset - flow.startOffset)
        return when (ext) {
            "css" -> rewriteKf8CssLinks(String(raw, headers.active.charset)).toByteArray(Charsets.UTF_8)
            "svg" -> rewriteKf8SvgEmbedsAsDataUri(String(raw, headers.active.charset)).toByteArray(Charsets.UTF_8)
            "xhtml", "html" -> rewriteKf8HtmlLinks(String(raw, headers.active.charset)).toByteArray(Charsets.UTF_8)
            else -> raw
        }
    }

    private fun rewriteKf8HtmlLinks(html: String): String {
        if (!html.contains("kindle:", ignoreCase = true)) return html
        var result = KINDLE_FLOW_REGEX.replace(html) { match ->
            val flowId = parseKindleBase32(match.groupValues[1])
            if (flowId != null && flowSlotsByIndex.containsKey(flowId)) {
                val ext = mapFlowMimeToExtension(match.groupValues[2].lowercase())
                val dir = if (ext == "css") "styles" else "flows"
                "../$dir/flow${flowId.toString().padStart(4, '0')}.$ext"
            } else match.value
        }
        result = KINDLE_EMBED_REGEX.replace(result) { match ->
            val resPath = parseKindleBase32(match.groupValues[1])?.let { resourcePathById[it] }
            if (resPath != null) "../$resPath" else match.value
        }
        result = KINDLE_POS_REGEX.replace(result) { match ->
            val targetSec = parseKindleBase32(match.groupValues[1])?.let { kf8FragToSection[it] }
            if (targetSec != null) "part${targetSec.toString().padStart(4, '0')}.xhtml" else "#"
        }
        return result
    }

    private fun rewriteKf8CssLinks(css: String): String {
        if (!css.contains("kindle:", ignoreCase = true)) return css
        var result = KINDLE_FLOW_REGEX.replace(css) { match ->
            val flowId = parseKindleBase32(match.groupValues[1])
            if (flowId != null && flowSlotsByIndex.containsKey(flowId)) {
                val ext = mapFlowMimeToExtension(match.groupValues[2].lowercase())
                val flowName = "flow${flowId.toString().padStart(4, '0')}.$ext"
                if (ext == "css") flowName else "../flows/$flowName"
            } else match.value
        }
        return KINDLE_EMBED_REGEX.replace(result) { match ->
            val resPath = parseKindleBase32(match.groupValues[1])?.let { resourcePathById[it] }
            if (resPath != null) "../$resPath" else match.value
        }
    }

    private fun rewriteKf8SvgEmbedsAsDataUri(svg: String): String {
        if (!svg.contains("kindle:embed:", ignoreCase = true)) return svg
        return KINDLE_EMBED_REGEX.replace(svg) { match ->
            val resPath = parseKindleBase32(match.groupValues[1])?.let { resourcePathById[it] }
            val slot = resPath?.let { resourceEntries[entryKey(it)] }
            if (resPath != null && slot != null) {
                val bytes = runCatching { readResourceBytes(slot) }.getOrNull()
                if (bytes != null && bytes.isNotEmpty()) {
                    val mime = mimeForExtension(resPath.substringAfterLast('.', ""))
                    return@replace "data:$mime;base64,${Base64.getEncoder().encodeToString(bytes)}"
                }
            }
            match.value
        }
    }

    private fun mapFlowMimeToExtension(mime: String): String = when {
        mime.contains("svg") -> "svg"
        mime.contains("html") -> "xhtml"
        mime.contains("xml") -> "xml"
        else -> "css"
    }

    private fun mimeForExtension(ext: String): String = when (ext.lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "svg" -> "image/svg+xml"
        "bmp" -> "image/bmp"
        else -> "application/octet-stream"
    }

    // endregion

    // region 4. MOBI6 Structure, Single-Pass Splitting & Rewriting

    private fun buildMobi6Structure(): Pair<List<MobiChapterDescriptor>, List<TocNode>> {
        val (totalLen, pageBreaks) = indexAndFindMobi6PageBreaks()
        val ncxTable = headers.active.resolveRecordIndex(headers.active.ncxIndex)
            ?.let { IndxParser.parse(pdb, it, headers.active.charset) }

        val rawSplitPoints = if (pageBreaks.isNotEmpty()) {
            pageBreaks
        } else {
            ncxTable?.entries
                ?.mapNotNull { it.tags[1]?.firstOrNull()?.toLong() }
                ?.filter { it in 1L until totalLen }
                ?.distinct()
                ?.sorted()
                .orEmpty()
        }
        val normalizedSlices = buildSafeMobi6Intervals(rawSplitPoints, totalLen)

        for ((idx, range) in normalizedSlices.withIndex()) {
            val path = "text/part${idx.toString().padStart(4, '0')}.xhtml"
            val key = entryKey(path)
            mobi6Sections.add(Mobi6SectionSpec(idx, path, range.first, range.second))
            chapterIndexByPath[key] = idx
            virtualPaths.add(key)
        }

        val titleBySection = HashMap<Int, String>()
        val tocTree = if (ncxTable != null && ncxTable.entries.isNotEmpty()) {
            buildTocFromNcx(ncxTable) { entry ->
                entry.tags[1]?.firstOrNull()?.toLong()?.let(::findMobi6SectionForOffset)
            }.also { collectFirstTitles(it, titleBySection) }
        } else emptyList()

        val descriptors = mobi6Sections.map { sec ->
            MobiChapterDescriptor(
                index = sec.index,
                path = sec.path,
                title = titleBySection[sec.index] ?: "Section ${sec.index + 1}",
                byteLength = (sec.endOffset - sec.startOffset).coerceAtLeast(0L)
            )
        }
        return Pair(descriptors, tocTree)
    }

    /**
     * 单遍解压并索引全部 MOBI6 正文记录，同时无数组拼接地流式扫描 `<mbp:pagebreak` 分页符。
     */
    private fun indexAndFindMobi6PageBreaks(): Pair<Long, List<Long>> = synchronized(decodeLock) {
        val markerLen = MOBI6_PAGEBREAK_MARKER.length
        val pageBreaks = ArrayList<Long>()
        val bridgeBuf = ByteArray(markerLen * 2 - 2)
        var tailLen = 0
        var totalLen = 0L

        for (recIdx in 0 until recordLengths.size) {
            val recBytes = readDecompressedTextRecord(recIdx)
            val recStart = totalLen
            if (recIdx >= indexedRecordCount) {
                recordLengths[recIdx] = recBytes.size
                recordStartOffsets[recIdx + 1] = recStart + recBytes.size
                indexedRecordCount = recIdx + 1
            }
            if (recBytes.isNotEmpty()) {
                if (tailLen > 0) {
                    scanMobi6BridgePageBreaks(bridgeBuf, tailLen, recBytes, recStart, pageBreaks)
                }
                scanMobi6RecordPageBreaks(recBytes, recStart, pageBreaks)
                tailLen = refreshMobi6TailBuffer(bridgeBuf, tailLen, recBytes, markerLen - 1)
            }
            totalLen += recBytes.size
        }

        while (pageBreaks.isNotEmpty() && pageBreaks.last() >= totalLen) {
            pageBreaks.removeAt(pageBreaks.size - 1)
        }
        Pair(totalLen, pageBreaks)
    }

    private fun scanMobi6BridgePageBreaks(
        bridgeBuf: ByteArray,
        tailLen: Int,
        recBytes: ByteArray,
        recStart: Long,
        pageBreaks: MutableList<Long>
    ) {
        val marker = MOBI6_PAGEBREAK_MARKER
        val markerLen = marker.length
        val headTake = minOf(markerLen - 1, recBytes.size)
        System.arraycopy(recBytes, 0, bridgeBuf, tailLen, headTake)
        val bridgeTotal = tailLen + headTake
        val bridgeBase = recStart - tailLen
        var j = 0
        while (j < tailLen && j + markerLen <= bridgeTotal) {
            if (matchesAsciiIgnoreCase(bridgeBuf, j, marker)) {
                recordSplitOffset(bridgeBase + j, pageBreaks)
                j += markerLen
            } else {
                j++
            }
        }
    }

    private fun scanMobi6RecordPageBreaks(
        recBytes: ByteArray,
        recStart: Long,
        pageBreaks: MutableList<Long>
    ) {
        val marker = MOBI6_PAGEBREAK_MARKER
        val markerLen = marker.length
        var i = 0
        val scanEnd = recBytes.size - markerLen
        while (i <= scanEnd) {
            if (recBytes[i] == '<'.code.toByte() && matchesAsciiIgnoreCase(recBytes, i, marker)) {
                recordSplitOffset(recStart + i, pageBreaks)
                i += markerLen
            } else {
                i++
            }
        }
    }

    private fun recordSplitOffset(splitPos: Long, pageBreaks: MutableList<Long>) {
        if (splitPos > 0L && (pageBreaks.isEmpty() || splitPos > pageBreaks.last())) {
            pageBreaks.add(splitPos)
        }
    }

    private fun refreshMobi6TailBuffer(
        bridgeBuf: ByteArray,
        tailLen: Int,
        recBytes: ByteArray,
        maxTail: Int
    ): Int {
        val keep = minOf(maxTail, recBytes.size)
        return if (keep < maxTail && tailLen > 0) {
            val prevKeep = minOf(tailLen, maxTail - keep)
            System.arraycopy(bridgeBuf, tailLen - prevKeep, bridgeBuf, 0, prevKeep)
            System.arraycopy(recBytes, 0, bridgeBuf, prevKeep, keep)
            prevKeep + keep
        } else {
            System.arraycopy(recBytes, recBytes.size - keep, bridgeBuf, 0, keep)
            keep
        }
    }

    private fun buildSafeMobi6Intervals(splitPoints: List<Long>, totalLen: Long): List<Pair<Long, Long>> {
        if (totalLen <= 0L) return listOf(Pair(0L, 0L))
        val rawBoundaries = ArrayList<Long>(splitPoints.size + 2)
        rawBoundaries.add(0L)
        for (pt in splitPoints) {
            if (pt > rawBoundaries.last() && pt < totalLen) rawBoundaries.add(pt)
        }
        rawBoundaries.add(totalLen)

        val result = ArrayList<Pair<Long, Long>>()
        for (i in 0 until rawBoundaries.size - 1) {
            var start = rawBoundaries[i]
            val end = rawBoundaries[i + 1]
            while (end - start > MAX_MOBI6_SECTION_BYTES) {
                val cut = findParagraphCutNear(start + MAX_MOBI6_SECTION_BYTES, end)
                result.add(Pair(start, cut))
                start = cut
            }
            if (end > start) result.add(Pair(start, end))
        }
        return result.ifEmpty { listOf(Pair(0L, totalLen)) }
    }

    private fun findParagraphCutNear(targetOffset: Long, hardEnd: Long): Long {
        val windowLen = minOf(8192L, hardEnd - targetOffset)
        if (windowLen <= 0L) return hardEnd
        val slice = readTextSlice(targetOffset, windowLen)
        for (m in PARAGRAPH_CUT_MARKERS) {
            for (i in 0..(slice.size - m.length)) {
                if (slice[i] == '<'.code.toByte() && matchesAsciiIgnoreCase(slice, i, m)) {
                    return targetOffset + i + m.length
                }
            }
        }
        for (i in slice.indices) {
            if ((slice[i].toInt() and 0xC0) != 0x80) return targetOffset + i
        }
        return targetOffset
    }

    private fun findMobi6SectionForOffset(byteOffset: Long): Int {
        var lo = 0
        var hi = (mobi6Sections.size - 1).coerceAtLeast(0)
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val sec = mobi6Sections[mid]
            when {
                byteOffset < sec.startOffset -> hi = mid - 1
                byteOffset >= sec.endOffset -> lo = mid + 1
                else -> return sec.index
            }
        }
        return lo.coerceIn(0, (mobi6Sections.size - 1).coerceAtLeast(0))
    }

    private fun renderMobi6Chapter(sectionIndex: Int): ByteArray {
        val spec = mobi6Sections[sectionIndex]
        var html = String(readTextSlice(spec.startOffset, spec.endOffset - spec.startOffset), headers.active.charset)
        if (html.contains("<mbp:pagebreak", ignoreCase = true)) {
            html = MBP_PAGEBREAK_REGEX.replace(html, "")
        }
        if (html.contains("<head", ignoreCase = true)) {
            html = MOBI6_HEAD_REGEX.replace(html, "")
        }
        if (html.contains("<html", ignoreCase = true) ||
            html.contains("<body", ignoreCase = true) ||
            html.contains("mbp:frameset", ignoreCase = true)
        ) {
            html = MOBI6_WRAPPER_TAG_REGEX.replace(html, "")
        }
        if (html.contains("recindex", ignoreCase = true)) {
            html = MOBI6_RECINDEX_REGEX.replace(html) { match ->
                val resPath = match.groupValues[1].toIntOrNull()?.let { resourcePathById[it] }
                if (resPath != null) """src="../$resPath"""" else match.value
            }
        }
        if (html.contains("filepos", ignoreCase = true)) {
            html = MOBI6_FILEPOS_REGEX.replace(html) { match ->
                val offset = match.groupValues[1].toLongOrNull()
                if (offset != null && mobi6Sections.isNotEmpty()) {
                    """href="part${findMobi6SectionForOffset(offset).toString().padStart(4, '0')}.xhtml""""
                } else match.value
            }
        }
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"/></head><body>$html</body></html>".toByteArray(Charsets.UTF_8)
    }

    // endregion

    // region 5. Common Rendering, NCX Tree & Sniffing Helpers

    private fun renderChapterBytes(chapterIndex: Int): ByteArray =
        if (isKf8) renderKf8Chapter(chapterIndex) else renderMobi6Chapter(chapterIndex)

    private fun ensureHtmlDocument(raw: String): String {
        if (raw.contains("<html", ignoreCase = true) && raw.contains("<body", ignoreCase = true)) return raw
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"/></head><body>$raw</body></html>"
    }

    private fun buildTocFromNcx(
        ncx: IndxTable,
        resolveChapterIndex: (IndxEntry) -> Int?
    ): List<TocNode> {
        data class MutableNode(
            val id: String,
            val title: String,
            val level: Int,
            val targetChapterIndex: Int?,
            val parentIdx: Int?,
            val children: MutableList<MutableNode> = ArrayList()
        ) {
            fun toTocNode(): TocNode = TocNode(
                id = id,
                title = title,
                level = level,
                targetChapterIndex = targetChapterIndex,
                children = children.map { it.toTocNode() }
            )
        }

        val nodes = ArrayList<MutableNode>(ncx.entries.size)
        for ((idx, entry) in ncx.entries.withIndex()) {
            val title = entry.tags[3]?.firstOrNull()?.let { ncx.cncx[it] }?.trim()?.takeIf { it.isNotEmpty() }
                ?: entry.name.trim().ifEmpty { "Section ${idx + 1}" }
            val depth = (entry.tags[4]?.firstOrNull() ?: 0).coerceAtLeast(0)
            val rawParent = entry.tags[21]?.firstOrNull()
            val parentIdx = if (rawParent != null && rawParent in 0 until idx) rawParent else null
            nodes.add(MutableNode("mobi_toc_$idx", title, depth, resolveChapterIndex(entry), parentIdx))
        }

        val roots = ArrayList<MutableNode>()
        val levelStack = ArrayList<MutableNode>()
        for (node in nodes) {
            if (node.parentIdx != null && node.parentIdx in nodes.indices) {
                nodes[node.parentIdx].children.add(node)
                continue
            }
            while (levelStack.isNotEmpty() && levelStack.last().level >= node.level) {
                levelStack.removeAt(levelStack.size - 1)
            }
            if (levelStack.isEmpty()) roots.add(node) else levelStack.last().children.add(node)
            levelStack.add(node)
        }
        return roots.map { it.toTocNode() }
    }

    private fun collectFirstTitles(nodes: List<TocNode>, out: MutableMap<Int, String>) {
        for (node in nodes) {
            val ch = node.targetChapterIndex
            if (ch != null && !out.containsKey(ch) && node.title.isNotBlank()) out[ch] = node.title
            if (node.children.isNotEmpty()) collectFirstTitles(node.children, out)
        }
    }

    private fun isSentinelRecord(prefix: ByteArray): Boolean {
        if (prefix.size < 4) return false
        if (readAscii(prefix, 0, 4) in SENTINEL_TAGS) return true
        return prefix[0] == 0xE9.toByte() && prefix[1] == 0x8E.toByte() &&
            prefix[2] == 0x0D.toByte() && prefix[3] == 0x0A.toByte()
    }

    private fun hasBytesPrefix(data: ByteArray, minSize: Int, vararg expected: Int): Boolean {
        if (data.size < minSize) return false
        for (i in expected.indices) {
            if ((data[i].toInt() and 0xFF) != expected[i]) return false
        }
        return true
    }

    private fun sniffImageExtension(prefix: ByteArray): String? {
        if (hasBytesPrefix(prefix, 3, 0xFF, 0xD8, 0xFF)) return "jpg"
        if (hasBytesPrefix(prefix, 8, 0x89, 0x50, 0x4E, 0x47)) return "png"
        if (hasBytesPrefix(prefix, 6, 'G'.code, 'I'.code, 'F'.code)) return "gif"
        if (prefix.size >= 12 && readAscii(prefix, 0, 4) == "RIFF" && readAscii(prefix, 8, 4) == "WEBP") return "webp"
        if (prefix.size >= 2 && prefix[0] == 'B'.code.toByte() && prefix[1] == 'M'.code.toByte()) return "bmp"
        val head = readAscii(prefix, 0, minOf(prefix.size, 32)).trimStart()
        if ((head.startsWith("<svg", ignoreCase = true) || head.startsWith("<?xml", ignoreCase = true)) &&
            head.contains("svg", ignoreCase = true)
        ) return "svg"
        return null
    }

    private fun matchesAsciiIgnoreCase(data: ByteArray, offset: Int, needle: String): Boolean {
        if (offset + needle.length > data.size) return false
        for (i in needle.indices) {
            val b = data[offset + i].toInt() and 0xFF
            val lower = if (b in 'A'.code..'Z'.code) b + 32 else b
            if (lower != needle[i].code) return false
        }
        return true
    }

    private fun entryKey(path: String): String = normalizePath(path).lowercase()

    private fun checkNotClosed() {
        check(!isClosed) { "MobiArchive is closed" }
    }

    // endregion

    companion object {
        private const val TEXT_RECORD_CACHE_BYTES = 16 * 1024 * 1024
        private const val RESOURCE_CACHE_BYTES = 32 * 1024 * 1024
        private const val MAX_ENTRY_CACHE_SIZE = 6 * 1024 * 1024
        private const val MAX_MOBI6_SECTION_BYTES = 200 * 1024L
        private const val RESOURCE_SNIFF_BYTES = 32
        private const val FONT_SNIFF_ZLIB_BYTES = 512
        private const val FONT_XOR_MAX_BYTES = 1040
        private const val MAX_FONT_RECORD_BYTES = 16L * 1024 * 1024
        private const val MAX_KF8_CHAPTER_BYTES = 16L * 1024 * 1024
        private const val MAX_CDIC_RECORDS = 256
        private const val MOBI6_PAGEBREAK_MARKER = "<mbp:pagebreak"

        private val PARAGRAPH_CUT_MARKERS = arrayOf("</p>", "</div>", "<br>", "<br/>")
        private val SENTINEL_TAGS = hashSetOf(
            "FLIS", "FCIS", "FDST", "DATP", "SRSC", "RESC", "INDX", "HUFF", "CDIC", "BOUN", "AUDI", "VIDE"
        )

        private val FLOW_PATH_REGEX = Regex("""^(?:styles|flows)/flow(\d+)\.(css|svg|xhtml|html|xml)$""")
        private val KINDLE_FLOW_REGEX = Regex(
            """kindle:flow:([0-9A-Za-z]+)(?:\?[^"'\s)]*mime=([^&"'\s)]+)[^"'\s)]*|\?[^"'\s)]*)?""",
            RegexOption.IGNORE_CASE
        )
        private val KINDLE_EMBED_REGEX = Regex("""kindle:embed:([0-9A-Za-z]+)(?:\?[^"'\s)]*)?""", RegexOption.IGNORE_CASE)
        private val KINDLE_POS_REGEX = Regex("""kindle:pos:fid:([0-9A-Za-z]+):off:([0-9A-Za-z]+)""", RegexOption.IGNORE_CASE)

        private val MBP_PAGEBREAK_REGEX = Regex("""<mbp:pagebreak\b[^>]*/?>""", RegexOption.IGNORE_CASE)
        private val MOBI6_HEAD_REGEX = Regex("""<head\b[^>]*>[\s\S]*?</head>""", RegexOption.IGNORE_CASE)
        private val MOBI6_WRAPPER_TAG_REGEX = Regex("""</?(?:html|body|mbp:frameset)\b[^>]*>""", RegexOption.IGNORE_CASE)
        private val MOBI6_RECINDEX_REGEX = Regex("""(?:media)?recindex\s*=\s*["']?(\d+)["']?""", RegexOption.IGNORE_CASE)
        private val MOBI6_FILEPOS_REGEX = Regex("""filepos\s*=\s*["']?(\d+)["']?""", RegexOption.IGNORE_CASE)

        fun open(file: File): MobiArchive = MobiArchive(PdbReader.open(file))

        fun open(pfd: ParcelFileDescriptor, sourceUri: String = ""): MobiArchive =
            MobiArchive(PdbReader.open(pfd, sourceUri = sourceUri))

        fun open(context: Context, fileUri: String): MobiArchive =
            MobiArchive(PdbReader.open(context, fileUri))

        internal fun openBytes(bytes: ByteArray, sourceUri: String = "memory://mobi"): MobiArchive =
            MobiArchive(PdbReader.openBytes(bytes, sourceUri = sourceUri))
    }
}
