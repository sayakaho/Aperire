package com.dollchestra.aperire.data.parser.epub

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.collection.LruCache
import com.dollchestra.aperire.data.repository.BookStorageHelper
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile as CommonsZipFile
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.charset.Charset

/**
 * EPUB 归档虚拟文件系统容器
 * 支持读取标准 .epub (Zip) 文件与 ParcelFileDescriptor (SAF 原位零拷贝)，构建 O(1) 路径规范化索引
 */
class EpubArchive private constructor(
    private val zipFile: CommonsZipFile,
    private val pfdToClose: ParcelFileDescriptor? = null
) : AutoCloseable {

    private val zipLock = Any()
    // 有界 LRU 缓存：限制最大 16MB，重写 sizeOf 按实际字节计算，杜绝无界增长与 OOM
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
                map[normalized.lowercase()] = ArchiveEntry(normalized, ze)
            }
        }
        entryIndex = map
    }

    companion object {
        private const val MAX_ENTRY_CACHE_SIZE = 512 * 1024 // 512KB
        private const val DEFAULT_ARCHIVE_CACHE_BYTES = 16 * 1024 * 1024 // 16MB
        private const val MAX_READABLE_ENTRY_SIZE = 50L * 1024 * 1024 // 50MB

        fun open(file: File): EpubArchive {
            val zipFile = CommonsZipFile.builder().setFile(file).get()
            return EpubArchive(zipFile = zipFile)
        }

        fun open(pfd: ParcelFileDescriptor): EpubArchive {
            val channel = FileInputStream(pfd.fileDescriptor).channel
            val zipFile = CommonsZipFile.builder().setSeekableByteChannel(channel).get()
            return EpubArchive(zipFile = zipFile, pfdToClose = pfd)
        }

        fun open(context: Context, fileUri: String): EpubArchive {
            val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, fileUri)
            return if (sandboxFile != null) {
                open(sandboxFile)
            } else {
                val pfd = BookStorageHelper.openFileDescriptor(context, fileUri)
                open(pfd)
            }
        }

        /**
         * 规范化路径：委托至领域层统一工具 ReaderPathMath
         */
        fun normalizePath(path: String): String =
            com.dollchestra.aperire.domain.reader.math.ReaderPathMath.normalizePath(path)

        /**
         * 解析相对于基准目录的相对路径：委托至领域层统一工具 ReaderPathMath
         */
        fun resolveRelative(baseDir: String, relativePath: String): String =
            com.dollchestra.aperire.domain.reader.math.ReaderPathMath.resolveRelative(baseDir, relativePath)
    }

    fun hasEntry(path: String): Boolean {
        val key = normalizePath(path).lowercase()
        return entryIndex.containsKey(key)
    }

    fun resolveEntryPath(path: String): String? {
        val key = normalizePath(path).lowercase()
        return entryIndex[key]?.path
    }

    /**
     * 安全地打开并消费条目输入流，执行完毕后自动关闭，避免多线程并发读取底层 Zip 描述符冲突与流泄漏
     */
    fun <T> useEntryStream(path: String, block: (InputStream) -> T): T? {
        val key = normalizePath(path).lowercase()
        val entry = entryIndex[key] ?: return null
        return synchronized(zipLock) {
            zipFile.getInputStream(entry.entry).use(block)
        }
    }

    fun readBytes(path: String): ByteArray {
        val key = normalizePath(path).lowercase()
        // 快速无锁通道：已缓存的小资源/静态文本直接返回，0 锁争抢
        smallResourceCache.get(key)?.let { return it }

        val entry = entryIndex[key] ?: error("Entry '$path' not found in EPUB archive")
        val uncompressedSize = entry.entry.size
        if (uncompressedSize != -1L && uncompressedSize > MAX_READABLE_ENTRY_SIZE) {
            error("Entry '$path' is too large to read into memory (${uncompressedSize} bytes, limit ${MAX_READABLE_ENTRY_SIZE})")
        }
        val bytes = synchronized(zipLock) {
            // 双重检查锁定，避免多线程排队时重复解压
            smallResourceCache.get(key)?.let { return it }
            val decompressed = zipFile.getInputStream(entry.entry).use { inputStream ->
                val out = java.io.ByteArrayOutputStream(if (uncompressedSize > 0) uncompressedSize.toInt() else 8192)
                val buffer = ByteArray(8192)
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
            if (decompressed.size <= MAX_ENTRY_CACHE_SIZE) {
                smallResourceCache.put(key, decompressed)
            }
            decompressed
        }
        return bytes
    }

    fun readText(path: String, charset: Charset = Charsets.UTF_8): String {
        return String(readBytes(path), charset)
    }

    fun findFirstEntry(predicate: (String) -> Boolean): String? {
        return entryIndex.values.firstOrNull { predicate(it.path) }?.path
    }

    fun getEntrySize(path: String): Long {
        val key = normalizePath(path).lowercase()
        val entry = entryIndex[key] ?: return 0L
        return entry.entry.size.coerceAtLeast(0L)
    }

    /**
     * 从原始路径（可能包含分卷 '|' 或锚点 '#'）中精准析出在归档中真实存在的 entry 路径。
     * 解决文件名本身包含 '#'（如 'C#_Guide.xhtml#sec1'）被错误截断为 'C' 的缺陷。
     */
    fun extractEntryPath(rawPath: String): String {
        val pathWithoutPipe = rawPath.substringBefore('|')
        if (hasEntry(pathWithoutPipe)) {
            return normalizePath(pathWithoutPipe)
        }
        var candidate = pathWithoutPipe
        while (candidate.contains('#')) {
            candidate = candidate.substringBeforeLast('#')
            if (hasEntry(candidate)) {
                return normalizePath(candidate)
            }
        }
        val fallback = pathWithoutPipe.substringBeforeLast('#')
        return normalizePath(if (fallback.isNotEmpty()) fallback else pathWithoutPipe)
    }

    /**
     * 将 href 拆分为 (归档内文件路径, 锚点)。
     */
    fun splitHref(href: String): Pair<String, String?> {
        if (href.isEmpty()) return Pair("", null)
        val pathWithoutPipe = href.substringBefore('|')
        if (hasEntry(pathWithoutPipe)) {
            return Pair(normalizePath(pathWithoutPipe), null)
        }
        var candidate = pathWithoutPipe
        while (candidate.contains('#')) {
            val filePart = candidate.substringBeforeLast('#')
            val anchorPart = pathWithoutPipe.substring(filePart.length + 1)
            if (hasEntry(filePart)) {
                return Pair(normalizePath(filePart), anchorPart)
            }
            candidate = filePart
        }
        return if (pathWithoutPipe.contains('#')) {
            Pair(normalizePath(pathWithoutPipe.substringBeforeLast('#')), pathWithoutPipe.substringAfterLast('#'))
        } else {
            Pair(normalizePath(pathWithoutPipe), null)
        }
    }

    override fun close() {
        smallResourceCache.evictAll()
        synchronized(zipLock) {
            zipFile.close()
        }
        pfdToClose?.close()
    }
}
