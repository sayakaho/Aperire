package com.dollchestra.aperire.data.repository

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import com.dollchestra.aperire.domain.model.exception.BookFileNotFoundException
import com.dollchestra.aperire.domain.model.exception.FileDescriptorOpenFailedException
import com.dollchestra.aperire.domain.model.exception.StoragePermissionRevokedException
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.security.MessageDigest

/**
 * 本地沙盒与外部 SAF 书籍文件的底层存储访问与物理状态探针工具。
 *
 * 职责与业务边界：
 * - 负责统一分发沙盒私有存储路径与外部 SAF content URI，提供一致的输入流与文件描述符（PFD）抽象；
 * - 负责纳秒级物理文件状态探针探查（大小与最后修改时间），避免全量读盘；
 * - 负责基于首尾切片与文件尺寸的极速内容指纹 (MD5) 计算；
 * - 不负责书籍元数据解析（由 BookParser 负责）或数据库记录同步（由 BookRepository 负责）。
 *
 * 生命周期与托管约束：
 * - 全局静态无状态单例对象（`object`）。
 *
 * 并发与线程安全模型：
 * - 无可变内部状态，底层依赖操作系统文件系统调用与 Android ContentResolver，属于线程安全实现。
 */
object BookStorageHelper {

    private const val FINGERPRINT_SAMPLE_BYTES = 64 * 1024
    private const val CONTENT_URI_SCHEME_PREFIX = "content://"
    private const val FILE_SIZE_BUFFER_BYTES = 8

    /**
     * 判断指定书籍文件 URI 是否为应用内部沙盒存储副本。
     *
     * @param fileUri 存储路径或 content:// URI 字符串
     * @return 若为内部沙盒路径则返回 true；若为外部 SAF content URI 则返回 false
     */
    fun isSandboxBook(fileUri: String): Boolean = !fileUri.startsWith(CONTENT_URI_SCHEME_PREFIX)

    /**
     * 获取沙盒环境下的物理文件对象。
     *
     * @param context Android 上下文对象
     * @param fileUri 书籍文件的存储路径或 URI
     * @return 若为沙盒书籍返回对应的 [File] 对象；若为 SAF 原位引用书籍则返回 null
     */
    fun getSandboxFileOrNull(context: Context, fileUri: String): File? {
        if (!isSandboxBook(fileUri)) return null
        return if (fileUri.startsWith("/")) {
            File(fileUri)
        } else {
            File(context.filesDir, fileUri)
        }
    }

    /**
     * 打开只读输入流。
     *
     * 对沙盒文件直接构造 [FileInputStream]；对 SAF 原位引用则通过 ContentResolver 申请输入流。
     *
     * @param context Android 上下文对象
     * @param fileUri 书籍文件 URI 或沙盒相对路径
     * @return 已打开且可读的 [InputStream]
     * @throws StoragePermissionRevokedException SAF 授权被撤销或系统无法打开流时抛出
     * @throws BookFileNotFoundException 沙盒中的物理文件不存在时抛出
     */
    fun openInputStream(context: Context, fileUri: String): InputStream {
        val sandboxFile = getSandboxFileOrNull(context, fileUri)
        return if (sandboxFile != null) {
            if (!sandboxFile.exists()) throw BookFileNotFoundException(fileUri)
            FileInputStream(sandboxFile)
        } else {
            try {
                context.contentResolver.openInputStream(Uri.parse(fileUri))
                    ?: throw StoragePermissionRevokedException(fileUri)
            } catch (e: SecurityException) {
                throw StoragePermissionRevokedException(fileUri, e)
            }
        }
    }

    /**
     * 打开原生只读 ParcelFileDescriptor（供随机 Seek、Channel 或 Zip 归档访问）。
     *
     * @param context Android 上下文对象
     * @param fileUri 书籍文件 URI 或沙盒相对路径
     * @return 只读模式的原生文件描述符 [ParcelFileDescriptor]
     * @throws StoragePermissionRevokedException SAF 权限丢失或抛出 [SecurityException] 时抛出
     * @throws FileDescriptorOpenFailedException 系统未能分配可用描述符时抛出
     * @throws BookFileNotFoundException 沙盒文件不存在时抛出
     */
    fun openFileDescriptor(context: Context, fileUri: String): ParcelFileDescriptor {
        val sandboxFile = getSandboxFileOrNull(context, fileUri)
        return if (sandboxFile != null) {
            if (!sandboxFile.exists()) throw BookFileNotFoundException(fileUri)
            ParcelFileDescriptor.open(sandboxFile, ParcelFileDescriptor.MODE_READ_ONLY)
        } else {
            try {
                context.contentResolver.openFileDescriptor(Uri.parse(fileUri), "r")
                    ?: throw FileDescriptorOpenFailedException(fileUri)
            } catch (e: SecurityException) {
                throw StoragePermissionRevokedException(fileUri, e)
            }
        }
    }

    /**
     * 获取书籍文件的实际物理字节大小。
     *
     * @param context Android 上下文对象
     * @param fileUri 书籍文件存储路径或 URI
     * @return 文件的物理字节大小（Bytes）
     * @throws StoragePermissionRevokedException SAF 权限失效时抛出
     * @throws FileDescriptorOpenFailedException 描述符获取失败时抛出
     */
    fun getFileSize(context: Context, fileUri: String): Long {
        val sandboxFile = getSandboxFileOrNull(context, fileUri)
        if (sandboxFile != null) {
            return sandboxFile.length()
        }
        return openFileDescriptor(context, fileUri).use { it.statSize }
    }

    /**
     * 极速探测底层物理文件的实时状态（大小与最后修改时间戳，耗时通常 < 0.1ms）。
     *
     * 针对 SAF URI 优先通过 DocumentsContract 查询最后修改时间，避免全量读盘。
     *
     * @param context Android 上下文对象
     * @param fileUri 目标书籍路径或 SAF content URI
     * @return 包含文件大小与修改时间的 [FileProbe]；文件不存在或无法读取时返回 null
     */
    fun probeFile(context: Context, fileUri: String): FileProbe? {
        return runCatching {
            val sandboxFile = getSandboxFileOrNull(context, fileUri)
            if (sandboxFile != null) {
                if (!sandboxFile.exists()) return null
                FileProbe(
                    size = sandboxFile.length(),
                    lastModified = sandboxFile.lastModified()
                )
            } else {
                val parsedUri = Uri.parse(fileUri)
                val pfd = context.contentResolver.openFileDescriptor(parsedUri, "r") ?: return null
                val size = pfd.use { it.statSize }
                if (size <= 0) return null

                var lastModified = 0L
                runCatching {
                    context.contentResolver.query(
                        parsedUri,
                        arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED),
                        null, null, null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                            if (idx != -1) {
                                lastModified = cursor.getLong(idx)
                            }
                        }
                    }
                }
                FileProbe(size = size, lastModified = lastModified)
            }
        }.getOrNull()
    }

    /**
     * 为本地沙盒物理文件生成极速内容指纹（前 64KB + 后 64KB + 文件大小 MD5）。
     *
     * @param file 目标物理文件
     * @return 32 位十六进制 MD5 内容哈希摘要
     */
    fun calculateFastFingerprint(file: File): String {
        val md = MessageDigest.getInstance("MD5")
        val size = file.length()
        val sizeBytes = ByteBuffer.allocate(FILE_SIZE_BUFFER_BYTES).putLong(size).array()
        md.update(sizeBytes)
        val buffer = ByteArray(FINGERPRINT_SAMPLE_BYTES)
        file.inputStream().use { input ->
            val readFirst = input.read(buffer)
            if (readFirst > 0) {
                md.update(buffer, 0, readFirst)
            }
        }
        if (size > FINGERPRINT_SAMPLE_BYTES * 2) {
            file.inputStream().use { input ->
                input.skip(size - FINGERPRINT_SAMPLE_BYTES)
                val readLast = input.read(buffer)
                if (readLast > 0) {
                    md.update(buffer, 0, readLast)
                }
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * 为原生 [ParcelFileDescriptor] 生成极速内容指纹（针对 SAF 零拷贝原位引用）。
     *
     * 利用底层 FileChannel 零拷贝快速 Seek 首尾区块，无需线性遍历全文件。
     *
     * @param pfd 打开的只读文件描述符
     * @return 32 位十六进制 MD5 内容哈希摘要
     */
    fun calculateFastFingerprint(pfd: ParcelFileDescriptor): String {
        val md = MessageDigest.getInstance("MD5")
        val size = pfd.statSize
        val sizeBytes = ByteBuffer.allocate(FILE_SIZE_BUFFER_BYTES).putLong(size).array()
        md.update(sizeBytes)
        val buffer = ByteArray(FINGERPRINT_SAMPLE_BYTES)
        val channel = FileInputStream(pfd.fileDescriptor).channel
        channel.position(0)
        val byteBuffer = ByteBuffer.wrap(buffer)
        val readFirst = channel.read(byteBuffer)
        if (readFirst > 0) {
            md.update(buffer, 0, readFirst)
        }
        if (size > FINGERPRINT_SAMPLE_BYTES * 2) {
            channel.position(size - FINGERPRINT_SAMPLE_BYTES)
            byteBuffer.clear()
            val readLast = channel.read(byteBuffer)
            if (readLast > 0) {
                md.update(buffer, 0, readLast)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * 依据文件 URI 自动选择沙盒物理路径或 SAF 描述符并计算极速内容指纹。
     *
     * @param context Android 上下文对象
     * @param fileUri 目标书籍存储路径或 content:// URI
     * @return 32 位十六进制 MD5 内容哈希摘要
     * @throws StoragePermissionRevokedException 访问被拒时抛出
     * @throws FileDescriptorOpenFailedException 描述符打开失败时抛出
     */
    fun calculateFastFingerprint(context: Context, fileUri: String): String {
        val sandboxFile = getSandboxFileOrNull(context, fileUri)
        return if (sandboxFile != null) {
            calculateFastFingerprint(sandboxFile)
        } else {
            openFileDescriptor(context, fileUri).use { calculateFastFingerprint(it) }
        }
    }
}

/**
 * 极速文件物理状态探针结果。
 *
 * @property size 文件物理字节大小
 * @property lastModified 文件的最后修改毫秒时间戳（若底层系统未提供则为 0）
 */
data class FileProbe(
    val size: Long,
    val lastModified: Long
)
