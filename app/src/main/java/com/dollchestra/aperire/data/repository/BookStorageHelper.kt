package com.dollchestra.aperire.data.repository

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.dollchestra.aperire.domain.model.BookFileNotFoundException
import com.dollchestra.aperire.domain.model.FileDescriptorOpenFailedException
import com.dollchestra.aperire.domain.model.StoragePermissionRevokedException
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

/**
 * 统一管理书籍文件的存储定位与原生 I/O 访问
 * 自动识别沙盒私有路径（相对/存量绝对路径）与外部 SAF URI（原位引用）
 */
object BookStorageHelper {

    /**
     * 判断当前书籍是否为应用内部沙盒存储副本
     */
    fun isSandboxBook(fileUri: String): Boolean = !fileUri.startsWith("content://")

    /**
     * 获取沙盒物理文件（若为原位引用 SAF 书籍则返回 null）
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
     * 打开只读输入流
     *
     * @throws StoragePermissionRevokedException SAF 授权失效或不可用
     * @throws BookFileNotFoundException 沙盒文件已被删除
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
     * 打开原生只读 ParcelFileDescriptor（供随机 Seek / Channel 访问）
     *
     * @throws StoragePermissionRevokedException SAF 授权失效或不可用
     * @throws FileDescriptorOpenFailedException 系统未返回可用描述符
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
     * 获取文件大小（字节数）
     */
    fun getFileSize(context: Context, fileUri: String): Long {
        val sandboxFile = getSandboxFileOrNull(context, fileUri)
        if (sandboxFile != null) {
            return sandboxFile.length()
        }
        return openFileDescriptor(context, fileUri).use { it.statSize }
    }

    /**
     * 极速探测底层物理文件状态（大小与最后修改时间，耗时 < 0.1ms）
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
                        arrayOf(android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED),
                        null, null, null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val idx = cursor.getColumnIndex(android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED)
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
}

/**
 * 极速文件状态探针结果
 */
data class FileProbe(
    val size: Long,
    val lastModified: Long
)

