package com.dollchestra.aperire.data.storage

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import android.util.Log
import com.dollchestra.aperire.domain.book.StoragePermissionRevokedException
import com.dollchestra.aperire.domain.library.BookManagementSettings
import java.io.ByteArrayOutputStream
import java.util.ArrayDeque
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

data class ScannedFile(
    val uri: Uri,
    val name: String,
    val size: Long,
    val directoryName: String = "",
    val lastModified: Long = 0L
)

class BookScanner(private val context: Context) {

    companion object {
        private const val TAG = "BookScanner"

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

        fun isExcluded(docId: String, excludedDocIds: Set<String>): Boolean {
            if (excludedDocIds.isEmpty()) return false
            val cleanDocId = decodePercent(docId).trimEnd('/')
            return excludedDocIds.any { excluded ->
                val cleanExcluded = decodePercent(excluded).trimEnd('/')
                cleanExcluded.isNotEmpty() && (
                    cleanDocId.equals(cleanExcluded, ignoreCase = true) ||
                        cleanDocId.startsWith("$cleanExcluded/", ignoreCase = true)
                )
            }
        }

        /**
         * 解码百分号编码并保留 '+' 原字符，避免被替换为空格。
         */
        fun decodePercent(input: String): String {
            if (!input.contains('%')) return input
            val bytes = ByteArrayOutputStream(input.length)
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
                if (c.code < 0x80) {
                    bytes.write(c.code)
                    i++
                } else {
                    val codePoint = input.codePointAt(i)
                    val charCount = Character.charCount(codePoint)
                    val charBytes = input.substring(i, i + charCount).toByteArray(Charsets.UTF_8)
                    bytes.write(charBytes, 0, charBytes.size)
                    i += charCount
                }
            }
            return bytes.toString(Charsets.UTF_8.name())
        }

        fun extractDirectoryDisplayName(dirUriString: String): String {
            val docId = extractDocumentId(dirUriString)
            val decoded = decodePercent(docId)
            val lastSegment = when {
                decoded.contains('/') -> decoded.substringAfterLast('/')
                decoded.contains(':') -> decoded.substringAfterLast(':')
                else -> decoded
            }
            return lastSegment.ifBlank { "目录" }
        }
    }

    suspend fun scan(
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

        var lastProgressEmitTime = 0L
        var lastEmittedCount = 0

        Log.d(TAG, "Starting scan with ${settings.scanDirectories.size} directories, minSize: ${settings.minFileSizeKb}KB, extensions: $extensions")

        val isMultiDir = settings.scanDirectories.size > 1
        for (dirUriString in settings.scanDirectories) {
            if (dirUriString in excludedUris) continue
            val treeUri = Uri.parse(dirUriString)
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }
                .getOrNull() ?: extractDocumentId(dirUriString)
            if (rootDocId.isEmpty() || isExcluded(rootDocId, excludedDocIds)) continue

            val baseDirName = if (isMultiDir) extractDirectoryDisplayName(dirUriString) else ""
            val queue = ArrayDeque<Pair<String, String>>()
            queue.add(rootDocId to baseDirName)

            while (queue.isNotEmpty()) {
                currentCoroutineContext().ensureActive()
                val (currentDocId, currentDirName) = queue.poll() ?: break
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentDocId)

                try {
                    context.contentResolver.query(
                        childrenUri,
                        arrayOf(
                            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                            DocumentsContract.Document.COLUMN_MIME_TYPE,
                            DocumentsContract.Document.COLUMN_SIZE,
                            DocumentsContract.Document.COLUMN_LAST_MODIFIED
                        ),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        val idIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                        val nameIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                        val mimeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                        val sizeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                        val lastModifiedIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                        while (cursor.moveToNext()) {
                            val docId = cursor.getString(idIndex) ?: continue
                            val name = cursor.getString(nameIndex) ?: continue
                            val mime = cursor.getString(mimeIndex)
                            val size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else 0L
                            val lastModified = if (lastModifiedIndex >= 0 && !cursor.isNull(lastModifiedIndex)) cursor.getLong(lastModifiedIndex) else 0L

                            if (isExcluded(docId, excludedDocIds)) continue

                            if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                                val subDirName = if (currentDirName.isEmpty()) name else "$currentDirName/$name"
                                queue.add(docId to subDirName)
                            } else {
                                val ext = name.substringAfterLast('.', "").lowercase()
                                if (ext in extensions && size >= minSizeBytes) {
                                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                                    results.add(
                                        ScannedFile(
                                            uri = docUri,
                                            name = name,
                                            size = size,
                                            directoryName = currentDirName,
                                            lastModified = lastModified
                                        )
                                    )
                                    val now = SystemClock.uptimeMillis()
                                    if (now - lastProgressEmitTime >= 60L) {
                                        lastProgressEmitTime = now
                                        lastEmittedCount = results.size
                                        onProgress?.invoke(results.size, currentDirName)
                                    }
                                }
                            }
                        }
                    }
                } catch (e: SecurityException) {
                    Log.e(TAG, "SAF permission denied for directory: $dirUriString (currentDocId: $currentDocId)", e)
                    throw StoragePermissionRevokedException(dirUriString, e)
                } catch (e: Exception) {
                    Log.e(TAG, "Unexpected error querying children for: $dirUriString", e)
                    throw e
                }
            }
        }
        if (lastEmittedCount != results.size) {
            onProgress?.invoke(results.size, "")
        }
        Log.d(TAG, "Scan finished. Found ${results.size} files matching criteria.")
        return results
    }
}

