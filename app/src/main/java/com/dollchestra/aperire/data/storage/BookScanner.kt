package com.dollchestra.aperire.data.storage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import com.dollchestra.aperire.domain.model.settings.BookManagementSettings
import java.util.ArrayDeque

/**
 * SAF 目录扫描发现的文件条目。
 *
 * @property uri 树状结构下指向具体文档的 content URI
 * @property directoryName 相对扫描根目录的子目录路径层级，根目录下文件为空字符串
 */
data class ScannedFile(
    val uri: Uri,
    val name: String,
    val size: Long,
    val directoryName: String = ""
)

/**
 * 当设定的扫描目录 SAF 访问权限已被系统吊销、失效或重置时抛出的领域安全异常。
 *
 * @property directoryUriString 失去持久化授权的树根 URI 字符串
 */
class DirectoryPermissionRevokedException(
    val directoryUriString: String,
    cause: Throwable? = null
) : SecurityException("SAF directory permission has expired or was revoked for: $directoryUriString", cause)

/**
 * 本地书籍文件 SAF 树状目录遍历扫描器。
 *
 * 职责与业务边界：
 * - 专注于解析 SAF 授权树、递归广度优先遍历目录树并根据大小和扩展名规则过滤候选书籍文件；
 * - 不负责将外部文件复制至应用内部沙盒（由 BookStorageHelper 负责）；
 * - 不负责数据库持久化或章节解析事务（由 BookIngestionPipeline 负责）。
 *
 * 生命周期与托管约束：
 * - 轻量级瞬态工具类，按需构建，生命周期仅绑定单次扫描调用。
 *
 * 并发与线程安全模型：
 * - 无可变内部共享状态，依赖传入的 [Context] 进行内容提供者（ContentResolver）查询；
 * - 扫描过程执行同步阻塞式 I/O，调用方应调度在 `Dispatchers.IO` 上执行。
 */
class BookScanner(private val context: Context) {

    companion object {
        private const val TAG = "BookScanner"

        /**
         * 检查指定 URI 是否持有有效的持久化读取权限。
         *
         * @param context Android 上下文环境
         * @param uriString 待检测的 URI 字符串
         * @return 若持有生效的持久化读权限返回 true，否则返回 false
         */
        fun hasPersistedReadPermission(context: Context, uriString: String): Boolean {
            val persisted = runCatching {
                context.contentResolver.persistedUriPermissions
            }.getOrNull() ?: return false
            return persisted.any { it.uri.toString() == uriString && it.isReadPermission }
        }

        /**
         * 从 SAF URI 中提取规范化的 documentId。
         *
         * 支持树状文档 URI、树状根 URI、普通文档 URI 以及纯文本路径的容错解析。
         *
         * @param uriString 待解析的 URI 或路径字符串
         * @return 解码后的 documentId 标识符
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
         * 判断当前 documentId 是否属于黑名单排除集合或为其子孙路径。
         *
         * @param docId 待检测的文档 ID
         * @param excludedDocIds 排除的黑名单文档 ID 集合
         * @return 若命中排除条件返回 true，否则返回 false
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
         * 针对百分号编码的安全解码实现（保留 '+' 号，避免破坏带有加号字符的文件名）。
         *
         * @param input 含有百分号编码的原始字符串
         * @return 解码后的 UTF-8 字符串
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
     * 按照书籍管理配置遍历扫描所有设定的 SAF 树形目录。
     *
     * @param settings 包含扫描目录、排除目录、支持后缀与最小文件尺寸的书籍管理配置
     * @param onProgress 扫描进度回调闭包，回传已发现合格文件数量与当前遍历目录名
     * @return 过滤后符合入库条件的文件条目列表
     * @throws DirectoryPermissionRevokedException 当访问特定 SAF 目录抛出 [SecurityException] 权限被吊销时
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

