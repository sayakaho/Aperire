package com.dollchestra.aperire.data.scanner

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import com.dollchestra.aperire.domain.model.BookManagementSettings
import java.util.ArrayDeque

data class ScannedFile(
    val uri: Uri,
    val name: String,
    val size: Long,
    val directoryName: String = ""
)

/**
 * 当设定的扫描目录访问权限被系统吊销或重置时抛出
 */
class DirectoryPermissionRevokedException(
    val directoryUriString: String,
    cause: Throwable? = null
) : SecurityException("SAF directory permission has expired or was revoked for: $directoryUriString", cause)

class BookScanner(private val context: Context) {

    companion object {
        private const val TAG = "BookScanner"

        /**
         * 检查指定 URI 是否持有有效的持久化读取权限
         */
        fun hasPersistedReadPermission(context: Context, uriString: String): Boolean {
            val persisted = runCatching {
                context.contentResolver.persistedUriPermissions
            }.getOrNull() ?: return false
            return persisted.any { it.uri.toString() == uriString && it.isReadPermission }
        }

        /**
         * 从 SAF URI 提取 documentId。
         * 支持：
         * 1. 树状文档 URI: content://.../tree/{treeId}/document/{docId} -> docId
         * 2. 树状根 URI: content://.../tree/{treeId} -> treeId
         * 3. 普通文档 URI: content://.../document/{docId} -> docId
         * 4. 容错解析非 URI 纯路径/纯 docId
         */
        fun extractDocumentId(uriString: String): String {
            val trimmed = uriString.trim()
            if (!trimmed.startsWith("content://", ignoreCase = true)) {
                return decodePercent(trimmed).trimEnd('/')
            }

            val afterScheme = trimmed.substringAfter("://")
            val pathString = afterScheme.substringAfter('/', "")
            if (pathString.isEmpty()) return trimmed

            val segments = pathString.split('/').filter { it.isNotEmpty() }
            val rawDocId = when {
                segments.size >= 4 && segments[0].equals("tree", ignoreCase = true) && segments[2].equals("document", ignoreCase = true) -> segments[3]
                segments.size >= 2 && segments[0].equals("tree", ignoreCase = true) -> segments[1]
                segments.size >= 2 && segments[0].equals("document", ignoreCase = true) -> segments[1]
                else -> segments.last()
            }

            return decodePercent(rawDocId).trimEnd('/')
        }

        /**
         * 判断当前 documentId 是否属于排除集合或为其子孙路径
         */
        fun isExcluded(docId: String, excludedDocIds: Set<String>): Boolean {
            if (excludedDocIds.isEmpty()) return false
            val cleanDocId = decodePercent(docId).trimEnd('/')
            return excludedDocIds.any { excluded ->
                cleanDocId.equals(excluded, ignoreCase = true) ||
                    cleanDocId.startsWith("$excluded/", ignoreCase = true)
            }
        }

        /**
         * 针对百分号编码的安全解码（保留 '+'，避免破坏带 '+' 字符的文件路径）
         */
        fun decodePercent(input: String): String {
            if (!input.contains('%')) return input
            val bytes = java.io.ByteArrayOutputStream(input.length)
            var i = 0
            while (i < input.length) {
                val c = input[i]
                if (c == '%' && i + 2 < input.length) {
                    val hex = input.substring(i + 1, i + 3)
                    val byteVal = hex.toIntOrNull(16)
                    if (byteVal != null) {
                        bytes.write(byteVal)
                        i += 3
                        continue
                    }
                }
                bytes.write(c.code)
                i++
            }
            return bytes.toString(Charsets.UTF_8.name())
        }
    }

    /**
     * 按照书籍管理配置遍历扫描所有设定的 SAF 树形目录
     */
    fun scan(
        settings: BookManagementSettings,
        onProgress: ((scannedCount: Int, currentDir: String) -> Unit)? = null
    ): List<ScannedFile> {
        val results = mutableListOf<ScannedFile>()
        val minSizeBytes = settings.minFileSizeKb * 1024L
        val extensions = settings.supportedExtensions.map { it.lowercase() }.toSet()
        val excludedUris = settings.excludedDirectories.toSet()
        val excludedDocIds = settings.excludedDirectories
            .map { extractDocumentId(it) }
            .filter { it.isNotEmpty() }
            .toSet()

        Log.d(TAG, "Starting scan with ${settings.scanDirectories.size} directories, minSize: ${settings.minFileSizeKb}KB, extensions: $extensions")

        for (dirUriString in settings.scanDirectories) {
            if (dirUriString in excludedUris) continue
            val treeUri = Uri.parse(dirUriString)
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }
                .getOrNull() ?: extractDocumentId(dirUriString)
            if (rootDocId.isEmpty() || isExcluded(rootDocId, excludedDocIds)) continue

            val queue = ArrayDeque<Pair<String, String>>()
            queue.add(rootDocId to "")

            while (queue.isNotEmpty()) {
                val (currentDocId, currentDirName) = queue.poll() ?: break
                if (isExcluded(currentDocId, excludedDocIds)) continue
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentDocId)

                try {
                    context.contentResolver.query(
                        childrenUri,
                        arrayOf(
                            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                            DocumentsContract.Document.COLUMN_MIME_TYPE,
                            DocumentsContract.Document.COLUMN_SIZE
                        ),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        val idIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                        val nameIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                        val mimeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                        val sizeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

                        while (cursor.moveToNext()) {
                            val docId = cursor.getString(idIndex) ?: continue
                            val name = cursor.getString(nameIndex) ?: continue
                            val mime = cursor.getString(mimeIndex)
                            val size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else 0L

                            if (isExcluded(docId, excludedDocIds)) continue

                            if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                                val subDirName = if (currentDirName.isEmpty()) name else "$currentDirName/$name"
                                queue.add(docId to subDirName)
                            } else {
                                val ext = name.substringAfterLast('.', "").lowercase()
                                if (ext in extensions && size >= minSizeBytes) {
                                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                                    results.add(ScannedFile(uri = docUri, name = name, size = size, directoryName = currentDirName))
                                    onProgress?.invoke(results.size, currentDirName)
                                }
                            }
                        }
                    }
                } catch (e: SecurityException) {
                    Log.e(TAG, "SAF permission denied for directory: $dirUriString (currentDocId: $currentDocId)", e)
                    throw DirectoryPermissionRevokedException(dirUriString, e)
                } catch (e: Exception) {
                    Log.e(TAG, "Unexpected error querying children for: $dirUriString", e)
                    throw e
                }
            }
        }
        Log.d(TAG, "Scan finished. Found ${results.size} files matching criteria.")
        return results
    }
}

