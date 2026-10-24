package com.dollchestra.aperire.data.parser.epub

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.collection.LruCache
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.reader.math.ReaderPathMath.normalizePath
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile as CommonsZipFile
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * EPUB 压缩包虚拟文件系统容器。
 *
 * 职责与业务边界：
 * - 封装 Apache Commons Compress ZipFile，统一支持沙盒文件与 SAF ParcelFileDescriptor 原位零拷贝读取；
 * - 启动时全量扫描条目构建规范化路径的 O(1) 快速哈希索引，深度过滤 __MACOSX/、._ 隐藏文件与系统缓存；
 * - 维护最大 48MB 的有界 LRU 内存缓存，单条上限放宽至 6MB，保证轻小说 1MB~3MB+ 高清跨页彩插全量常驻内存，消除重复 Deflate 软解压开销；
 * - 具备 XML Prolog 与 HTML Meta 字符集探测能力，采用 REPORT 模式严苛解码配合 GB18030 与 Shift-JIS 真实降级自愈；
 * - 不负责章节 DOM 解析与 HTML 清洗（由 [EpubChapterPipeline] 负责）。
 *
 * 生命周期与托管约束：
 * - 实现 [AutoCloseable]，生命周期为按需打开的瞬态资源容器，必须使用 `use` 闭包或在销毁时显式调用 [close] 释放底层的 Zip 描述符与 PFD。
 *
 * 并发与线程安全模型：
 * - [zipLock] 同时串行化 ZipFile 解压与 LRU 缓存读写，[org.apache.commons.compress.archivers.zip.ZipFile] 与
 *   [androidx.collection.LruCache] 均非线程安全，容器被 Chromium 并发网络线程直接调用，禁止在锁外触碰二者；
 *   条目索引表在构造后不可变，可无锁并发查询。
 */
class EpubArchive private constructor(
    private val zipFile: CommonsZipFile,
    private val pfdToClose: ParcelFileDescriptor? = null
) : AutoCloseable {

    private val zipLock = Any()
    private val cacheLock = Any()
    private val smallResourceCache = object : LruCache<String, ByteArray>(DEFAULT_ARCHIVE_CACHE_BYTES) {
        override fun sizeOf(key: String, value: ByteArray): Int = value.size
    }

    private class ArchiveEntry(val path: String, val entry: ZipArchiveEntry)

    private val entryIndex: Map<String, ArchiveEntry>

    init {
        val map = mutableMapOf<String, ArchiveEntry>()
        val enumeration = zipFile.entries
        while (enumeration.hasMoreElements()) {
            val ze = enumeration.nextElement()
            if (!ze.isDirectory) {
                val normalized = normalizePath(ze.name)
                val fileName = normalized.substringAfterLast('/')
                if (normalized.contains("__MACOSX", ignoreCase = true) ||
                    fileName.startsWith("._") ||
                    fileName.startsWith(".DS_Store", ignoreCase = true) ||
                    fileName.equals("Thumbs.db", ignoreCase = true) ||
                    fileName.equals("desktop.ini", ignoreCase = true)
                ) {
                    continue
                }
                map[normalized.lowercase()] = ArchiveEntry(normalized, ze)
            }
        }
        entryIndex = map
    }

    companion object {
        private const val MAX_ENTRY_CACHE_SIZE = 6 * 1024 * 1024
        private const val DEFAULT_ARCHIVE_CACHE_BYTES = 48 * 1024 * 1024
        private const val MAX_READABLE_ENTRY_SIZE = 50L * 1024 * 1024
        private const val DECOMPRESS_BUFFER_SIZE = 32 * 1024
        private const val PREFIX_READ_BYTES = 64 * 1024
        private val XML_ENCODING_REGEX = Regex("""<\?xml[^>]+encoding=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        private val HTML_META_CHARSET_REGEX = Regex("""<meta[^>]+charset=["']?([^"'>\s/]+)""", RegexOption.IGNORE_CASE)
        private val HTML_META_CONTENT_TYPE_REGEX = Regex("""<meta[^>]+content=["'][^"']*charset=([^"';\s]+)""", RegexOption.IGNORE_CASE)

        private val CHARSET_GB18030: Charset by lazy {
            runCatching { Charset.forName("GB18030") }.getOrElse { Charset.forName("GBK") }
        }
        private val CHARSET_SHIFT_JIS: Charset by lazy {
            runCatching { Charset.forName("Shift-JIS") }.getOrElse { Charset.forName("Windows-31J") }
        }

        /**
         * 基于沙盒物理文件打开 EPUB 归档。
         */
        fun open(file: File): EpubArchive {
            val zipFile = CommonsZipFile.builder().setFile(file).get()
            return try {
                EpubArchive(zipFile = zipFile)
            } catch (t: Throwable) {
                runCatching { zipFile.close() }
                throw t
            }
        }

        /**
         * 基于 SAF [ParcelFileDescriptor] 打开外部原位 EPUB 归档（零拷贝）。
         * 容器关闭时自动释放传入的 PFD；打开失败时安全回滚关闭。
         */
        fun open(pfd: ParcelFileDescriptor): EpubArchive {
            var zipFile: CommonsZipFile? = null
            return try {
                val channel = FileInputStream(pfd.fileDescriptor).channel
                zipFile = CommonsZipFile.builder().setSeekableByteChannel(channel).get()
                EpubArchive(zipFile = zipFile, pfdToClose = pfd)
            } catch (t: Throwable) {
                runCatching { zipFile?.close() }
                runCatching { pfd.close() }
                throw t
            }
        }

        /**
         * 自动根据 URI 路由选择沙盒或 SAF 打开 EPUB 归档。
         */
        fun open(context: Context, fileUri: String): EpubArchive {
            val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, fileUri)
            return if (sandboxFile != null) {
                open(sandboxFile)
            } else {
                val pfd = BookStorageHelper.openFileDescriptor(context, fileUri)
                open(pfd)
            }
        }
    }

    private fun entryKey(path: String): String = normalizePath(path).lowercase()

    /**
     * 检查归档内是否存在指定路径的文件条目（大小写不敏感匹配）。
     */
    fun hasEntry(path: String): Boolean = entryIndex.containsKey(entryKey(path))

    /**
     * 根据输入路径查找归档内实际存储的准确大小写路径。
     */
    fun resolveEntryPath(path: String): String? = entryIndex[entryKey(path)]?.path

    /**
     * 安全地打开并消费条目输入流，流在代码块执行完毕后自动关闭。
     * 优先检查内存 LRU 热缓存，命中则零锁零 I/O 直出。
     */
    fun <T> useEntryStream(path: String, block: (InputStream) -> T): T? {
        val key = entryKey(path)
        val cached = synchronized(cacheLock) { smallResourceCache.get(key) }
        if (cached != null) {
            return java.io.ByteArrayInputStream(cached).use(block)
        }
        return synchronized(zipLock) {
            val doubleCheck = synchronized(cacheLock) { smallResourceCache.get(key) }
            if (doubleCheck != null) {
                return java.io.ByteArrayInputStream(doubleCheck).use(block)
            }
            val entry = entryIndex[key] ?: return null
            zipFile.getInputStream(entry.entry).use(block)
        }
    }

    /**
     * 读取指定条目的完整原始字节数组，具备 LRU 热缓存加速与零多余内存拷贝。
     */
    fun readBytes(path: String): ByteArray {
        val key = entryKey(path)
        val cached = synchronized(cacheLock) { smallResourceCache.get(key) }
        if (cached != null) return cached

        val entry = entryIndex[key] ?: error("Entry '$path' not found in EPUB archive")
        val uncompressedSize = entry.entry.size
        if (uncompressedSize != -1L && uncompressedSize > MAX_READABLE_ENTRY_SIZE) {
            error("Entry '$path' is too large to read into memory (${uncompressedSize} bytes, limit ${MAX_READABLE_ENTRY_SIZE})")
        }

        return synchronized(zipLock) {
            val doubleCheck = synchronized(cacheLock) { smallResourceCache.get(key) }
            if (doubleCheck != null) return doubleCheck

            val decompressed = if (uncompressedSize in 1L..MAX_READABLE_ENTRY_SIZE) {
                val targetSize = uncompressedSize.toInt()
                val targetBuffer = ByteArray(targetSize)
                zipFile.getInputStream(entry.entry).use { inputStream ->
                    var offset = 0
                    while (offset < targetSize) {
                        val read = inputStream.read(targetBuffer, offset, targetSize - offset)
                        if (read == -1) break
                        offset += read
                    }
                    if (offset < targetSize) {
                        targetBuffer.copyOf(offset)
                    } else {
                        targetBuffer
                    }
                }
            } else {
                zipFile.getInputStream(entry.entry).use { inputStream ->
                    val out = java.io.ByteArrayOutputStream(DECOMPRESS_BUFFER_SIZE)
                    val buffer = ByteArray(DECOMPRESS_BUFFER_SIZE)
                    var totalRead = 0L
                    var bytesRead: Int
                    while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                        out.write(buffer, 0, bytesRead)
                        totalRead += bytesRead
                        if (totalRead > MAX_READABLE_ENTRY_SIZE) {
                            error("Entry '$path' is too large to read into memory (limit ${MAX_READABLE_ENTRY_SIZE})")
                        }
                    }
                    out.toByteArray()
                }
            }
            if (decompressed.size <= MAX_ENTRY_CACHE_SIZE) {
                synchronized(cacheLock) { smallResourceCache.put(key, decompressed) }
            }
            decompressed
        }
    }

    fun readBytesOrNull(path: String): ByteArray? {
        val key = entryKey(path)
        if (!entryIndex.containsKey(key)) return null
        return readBytes(path)
    }

    /**
     * 读取指定条目并转换为指定编码的文本字符串。
     * 具备 UTF-8 极速零正则快车道，并在异常时自动降级至探测字符集及 GB18030 / Shift-JIS 自愈解码。
     */
    fun readText(path: String, charset: Charset = Charsets.UTF_8): String {
        val raw = readBytes(path)
        if (charset != Charsets.UTF_8) {
            return runCatching { decodeStrict(raw, charset) }.getOrElse { decodeLenient(raw, charset) }
        }
        return try {
            decodeStrict(raw, Charsets.UTF_8)
        } catch (_: CharacterCodingException) {
            val detectedCharset = detectEncoding(raw)
            if (detectedCharset != null && detectedCharset != Charsets.UTF_8) {
                runCatching { decodeStrict(raw, detectedCharset) }.getOrNull()
            } else {
                null
            } ?: try {
                decodeStrict(raw, CHARSET_GB18030)
            } catch (_: CharacterCodingException) {
                try {
                    decodeStrict(raw, CHARSET_SHIFT_JIS)
                } catch (_: CharacterCodingException) {
                    decodeLenient(raw, Charsets.UTF_8)
                }
            }
        }
    }

    fun readTextOrNull(path: String, charset: Charset = Charsets.UTF_8): String? {
        val key = entryKey(path)
        if (!entryIndex.containsKey(key)) return null
        return readText(path, charset)
    }

    /**
     * 读取条目前部有限字节并解码为文本前缀，用于无需全量解压的摘要提取。
     * 字符集判定与 [readText] 一致：优先 UTF-8，失败后退至探测字符集、GB18030 与 Shift-JIS。
     */
    fun readTextPrefix(path: String, maxBytes: Int = PREFIX_READ_BYTES): String {
        val key = entryKey(path)
        val cached = synchronized(cacheLock) { smallResourceCache.get(key) }
        val raw = if (cached != null) {
            val limit = minOf(maxBytes, cached.size)
            if (limit == cached.size) cached else cached.copyOf(limit)
        } else {
            val entry = entryIndex[key] ?: error("Entry '$path' not found in EPUB archive")
            val limit = minOf(maxBytes.toLong(), entry.entry.size.takeIf { it > 0 } ?: maxBytes.toLong()).toInt()
            synchronized(zipLock) {
                val doubleCheck = synchronized(cacheLock) { smallResourceCache.get(key) }
                if (doubleCheck != null) {
                    val doubleLimit = minOf(maxBytes, doubleCheck.size)
                    if (doubleLimit == doubleCheck.size) doubleCheck else doubleCheck.copyOf(doubleLimit)
                } else {
                    zipFile.getInputStream(entry.entry).use { input ->
                        val buffer = ByteArray(limit)
                        var offset = 0
                        while (offset < limit) {
                            val read = input.read(buffer, offset, limit - offset)
                            if (read == -1) break
                            offset += read
                        }
                        if (offset < limit) buffer.copyOf(offset) else buffer
                    }
                }
            }
        }
        if (raw.isEmpty()) return ""
        val validUtf8Len = trimIncompleteUtf8TrailingBytes(raw)
        val utf8Bytes = if (validUtf8Len == raw.size) raw else raw.copyOf(validUtf8Len)
        val utf8 = runCatching { decodeStrict(utf8Bytes, Charsets.UTF_8) }.getOrNull()
        if (utf8 != null) return utf8
        val detected = detectEncoding(raw)
        if (detected != null && detected != Charsets.UTF_8) {
            runCatching { decodeLenient(raw, detected) }.getOrNull()?.let { return it }
        }
        runCatching { decodeLenient(raw, CHARSET_GB18030) }.getOrNull()?.let { return it }
        return decodeLenient(raw, CHARSET_SHIFT_JIS)
    }

    private fun trimIncompleteUtf8TrailingBytes(bytes: ByteArray): Int {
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

    private fun decodeStrict(raw: ByteArray, charset: Charset): String {
        val decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return decoder.decode(ByteBuffer.wrap(raw)).toString()
    }

    private fun decodeLenient(raw: ByteArray, charset: Charset): String {
        val decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE)
        return decoder.decode(ByteBuffer.wrap(raw)).toString()
    }

    private fun detectEncoding(bytes: ByteArray): Charset? {
        val sampleLen = minOf(bytes.size, 1024)
        if (sampleLen < 10) return null
        val header = String(bytes, 0, sampleLen, Charsets.ISO_8859_1)
        val xmlMatch = XML_ENCODING_REGEX.find(header)
        if (xmlMatch != null) {
            val name = xmlMatch.groupValues[1].trim()
            runCatching { Charset.forName(name) }.getOrNull()?.let { return it }
        }
        val metaCharsetMatch = HTML_META_CHARSET_REGEX.find(header)
        if (metaCharsetMatch != null) {
            val name = metaCharsetMatch.groupValues[1].trim()
            runCatching { Charset.forName(name) }.getOrNull()?.let { return it }
        }
        val httpEquivMatch = HTML_META_CONTENT_TYPE_REGEX.find(header)
        if (httpEquivMatch != null) {
            val name = httpEquivMatch.groupValues[1].trim()
            runCatching { Charset.forName(name) }.getOrNull()?.let { return it }
        }
        return null
    }

    /**
     * 根据断言条件查找首个匹配的文件条目规范路径。
     */
    fun findFirstEntry(predicate: (String) -> Boolean): String? {
        return entryIndex.values.firstOrNull { predicate(it.path) }?.path
    }

    /**
     * 获取指定条目的未压缩物理字节大小。
     */
    fun getEntrySize(path: String): Long {
        val key = normalizePath(path).lowercase()
        val entry = entryIndex[key] ?: return 0L
        return entry.entry.size.coerceAtLeast(0L)
    }

    /**
     * 从可能带有分卷管道符 '|' 或锚点 '#' 的复合路径中精确析出归档内真实存在的规范条目路径。
     */
    fun extractEntryPath(rawPath: String): String = splitHref(rawPath).first

    /**
     * 将带有锚点的 href 拆解为归档内真实文件路径与锚点名称的二元组。
     */
    fun splitHref(href: String): Pair<String, String?> {
        if (href.isEmpty()) return Pair("", null)
        val pathWithoutPipe = href.substringBefore('|')
        val normBase = normalizePath(pathWithoutPipe)
        if (entryIndex.containsKey(normBase.lowercase())) {
            return Pair(normBase, null)
        }
        var candidate = pathWithoutPipe
        while (candidate.contains('#')) {
            val filePart = candidate.substringBeforeLast('#')
            val anchorPart = pathWithoutPipe.substring(filePart.length + 1)
            val normFile = normalizePath(filePart)
            if (entryIndex.containsKey(normFile.lowercase())) {
                return Pair(normFile, anchorPart)
            }
            candidate = filePart
        }
        return if (pathWithoutPipe.contains('#')) {
            Pair(normalizePath(pathWithoutPipe.substringBeforeLast('#')), pathWithoutPipe.substringAfterLast('#'))
        } else {
            Pair(normBase, null)
        }
    }

    /**
     * 释放归档容器持有的资源，清理内存解压缓存并关闭底层 ZipFile 及 ParcelFileDescriptor。
     */
    override fun close() {
        synchronized(cacheLock) {
            smallResourceCache.evictAll()
        }
        synchronized(zipLock) {
            zipFile.close()
        }
        pfdToClose?.close()
    }
}
