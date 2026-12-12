package com.dollchestra.aperire.data.storage

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import android.util.Log
import androidx.core.net.toUri
import com.dollchestra.aperire.domain.book.StoragePermissionRevokedException
import com.dollchestra.aperire.domain.book.decodePercentUtf8
import com.dollchestra.aperire.domain.library.BookManagementSettings
import java.util.ArrayDeque
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private data class NormalizedExclusion(
    val exact: String,
    val prefix: String
)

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
        private const val PROGRESS_EMIT_INTERVAL_MS = 100L
        private val SCAN_PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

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

        private fun compileExclusions(excludedDocIds: Set<String>): List<NormalizedExclusion> =
            excludedDocIds.mapNotNull { excluded ->
                val clean = decodePercent(excluded).trimEnd('/')
                if (clean.isEmpty()) null else NormalizedExclusion(exact = clean, prefix = "$clean/")
            }

        private fun isExcludedCompiled(docId: String, compiled: List<NormalizedExclusion>): Boolean {
            if (compiled.isEmpty()) return false
            val decoded = if ('%' in docId) decodePercent(docId) else docId
            val cleanDocId = decoded.trimEnd('/')
            return compiled.any { rule ->
                cleanDocId.equals(rule.exact, ignoreCase = true) ||
                    cleanDocId.startsWith(rule.prefix, ignoreCase = true)
            }
        }

        fun isExcluded(docId: String, excludedDocIds: Set<String>): Boolean {
            if (excludedDocIds.isEmpty()) return false
            return isExcludedCompiled(docId, compileExclusions(excludedDocIds))
        }

        /**
         * 解码百分号编码并保留 '+' 原字符（RFC 3986 语义）。
         */
        fun decodePercent(input: String): String {
            return decodePercentUtf8(input)
        }

        fun extractDirectoryDisplayName(dirUriString: String): String {
            val docId = extractDocumentId(dirUriString)
            val decoded = decodePercent(docId)
            val lastSegment = when {
                decoded.contains('/') -> decoded.substringAfterLast('/')
                decoded.contains(':') -> decoded.substringAfterLast(':')
                else -> decoded
            }
            return lastSegment.ifBlank { docId.ifBlank { dirUriString } }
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
        val excludedExclusions = compileExclusions(
            settings.excludedDirectories
                .map { extractDocumentId(it) }
                .filter { it.isNotEmpty() }
                .toSet()
        )

        var lastProgressEmitTime = 0L
        var lastEmittedCount = 0

        Log.d(TAG, "Starting scan with ${settings.scanDirectories.size} directories, minSize: ${settings.minFileSizeKb}KB, extensions: $extensions")

        val isMultiDir = settings.scanDirectories.size > 1
        for (dirUriString in settings.scanDirectories) {
            if (dirUriString in excludedUris) continue
            val treeUri = dirUriString.toUri()
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }
                .getOrNull() ?: extractDocumentId(dirUriString)
            if (rootDocId.isEmpty() || isExcludedCompiled(rootDocId, excludedExclusions)) continue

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
                        SCAN_PROJECTION,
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

                            if (isExcludedCompiled(docId, excludedExclusions)) continue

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
                                    if (now - lastProgressEmitTime >= PROGRESS_EMIT_INTERVAL_MS) {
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

