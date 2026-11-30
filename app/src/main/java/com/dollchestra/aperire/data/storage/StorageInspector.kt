package com.dollchestra.aperire.data.storage

import android.content.Context
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.domain.system.StorageBreakdown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 物理磁盘占用测量与缓存碎片清理服务。
 */
open class StorageInspector(
    private val context: Context,
    private val bookRepository: BookRepository? = null
) {

    open suspend fun queryStorageBreakdown(): StorageBreakdown = withContext(Dispatchers.IO) {

        val booksDir = File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR)
        val coversDir = File(context.filesDir, BookStorageHelper.COVERS_DIR)

        val bookBytes = calculateDirectorySize(booksDir)
        val coverBytes = calculateDirectorySize(coversDir)

        val dbFile = context.getDatabasePath("aperire.db")
        val parentDir = dbFile.parentFile
        val dbWal = parentDir?.let { File(it, "aperire.db-wal") }
        val dbShm = parentDir?.let { File(it, "aperire.db-shm") }
        val datastoreDir = File(context.filesDir, "datastore")

        val databaseBytes = (if (dbFile.exists()) dbFile.length() else 0L) +
            (if (dbWal?.exists() == true) dbWal.length() else 0L) +
            (if (dbShm?.exists() == true) dbShm.length() else 0L) +
            calculateDirectorySize(datastoreDir)

        val cacheBytes = calculateDirectorySize(context.cacheDir) +
            calculateDirectorySize(context.codeCacheDir)

        StorageBreakdown(
            bookBytes = bookBytes,
            coverBytes = coverBytes,
            databaseBytes = databaseBytes,
            cacheBytes = cacheBytes
        )
    }

    open suspend fun clearTemporaryCache(): Long = withContext(Dispatchers.IO) {
        val before = calculateDirectorySize(context.cacheDir)
        deleteDirectoryContents(context.cacheDir)
        val after = calculateDirectorySize(context.cacheDir)
        (before - after).coerceAtLeast(0L)
    }

    open suspend fun cleanOrphanCovers(): Int {
        val repo = bookRepository ?: error("BookRepository is required for cleanOrphanCovers")
        return cleanOrphanCovers(repo)
    }

    suspend fun cleanOrphanCovers(bookRepository: BookRepository): Int {
        val books = bookRepository.getAllBooksIncludingArchivedSnapshot()
        val activeHashes = books.mapNotNull { it.coverHash?.takeIf(String::isNotBlank) }.toSet()
        val activeCovers = books.mapNotNull { it.coverPath?.takeIf(String::isNotEmpty) }.toSet()
        return cleanOrphanCovers(activeHashes, activeCovers)
    }

    suspend fun cleanOrphanCovers(
        activeCoverKeys: Set<String>,
        activeCoverFileNames: Set<String> = emptySet()
    ): Int = withContext(Dispatchers.IO) {
        val coversDir = File(context.filesDir, BookStorageHelper.COVERS_DIR)
        if (!coversDir.exists() || !coversDir.isDirectory) return@withContext 0

        val coverFiles = coversDir.listFiles() ?: return@withContext 0
        val protectedFileNames = activeCoverFileNames
            .mapNotNull { it.substringAfterLast('/').takeIf { name -> name.isNotEmpty() } }
            .toSet()
        var deletedCount = 0

        for (file in coverFiles) {
            if (!file.isFile) continue
            val fileName = file.name
            if (fileName.startsWith(".") || fileName.endsWith(BookStorageHelper.TEMP_FILE_SUFFIX, ignoreCase = true)) {
                continue
            }
            if (fileName in protectedFileNames || file.nameWithoutExtension in activeCoverKeys) {
                continue
            }
            if (file.delete()) {
                deletedCount++
            }
        }
        deletedCount
    }

    private fun calculateDirectorySize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        var size = 0L
        val children = dir.listFiles() ?: return 0L
        for (child in children) {
            size += if (child.isDirectory) calculateDirectorySize(child) else child.length()
        }
        return size
    }

    private fun deleteDirectoryContents(dir: File?) {
        if (dir == null || !dir.exists() || !dir.isDirectory) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.isDirectory) {
                deleteDirectoryContents(child)
            }
            child.delete()
        }
    }
}
