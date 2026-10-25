package com.dollchestra.aperire.data.remote.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.dollchestra.aperire.data.preferences.SyncSettingsStore
import com.dollchestra.aperire.data.remote.RemoteBinaryGateway
import com.dollchestra.aperire.data.repository.BookContentLoader
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.pipeline.BookIngestionPipeline
import com.dollchestra.aperire.domain.system.SyncSettings
import kotlinx.coroutines.flow.first
import java.io.File
import java.io.FileInputStream
import java.util.UUID

private const val COVERS_DIR = "covers"
private const val TEMP_SYNC_DIR = "sync_temp"
private const val BOOK_HASH_PREFIX_LENGTH = 8
private const val COVER_HASH_PREFIX_LENGTH = 16
private const val DEFAULT_BOOK_TITLE = "book"
private const val DEFAULT_BOOK_FORMAT = "txt"
private const val COVER_FILE_EXTENSION = "jpg"
private val ILLEGAL_FILENAME_CHARS = Regex("""[/\\:*?"<>|\r\n]""")

internal fun remoteBookFileName(title: String, hash: String, format: String): String {
    val safeTitle = title.replace(ILLEGAL_FILENAME_CHARS, "_").trim().ifEmpty { DEFAULT_BOOK_TITLE }
    val extension = format.lowercase().ifBlank { DEFAULT_BOOK_FORMAT }
    return "$safeTitle-${hash.take(BOOK_HASH_PREFIX_LENGTH)}.$extension"
}

internal fun remoteCoverFileName(hash: String): String =
    "${hash.take(COVER_HASH_PREFIX_LENGTH)}.$COVER_FILE_EXTENSION"

/**
 * 云端图书本体与封面二进制资产的增量上传、下载入库与孤儿文件回收。
 */
class RemoteAssetSynchronizer(
    private val context: Context,
    private val bookRepository: BookRepository,
    private val bookContentLoader: BookContentLoader,
    private val bookIngestionPipeline: BookIngestionPipeline,
    private val syncSettingsStore: SyncSettingsStore
) {
    suspend fun uploadLocalAssets(gateway: RemoteBinaryGateway): Result<Unit> {
        val settings = syncSettingsStore.settingsFlow.first()
        if (!canSyncBinaryFiles(settings)) return Result.success(Unit)

        val books = bookRepository.getAllBooks().first().mapNotNull { book ->
            val hash = book.fileHash?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            book to hash
        }
        if (books.isEmpty()) return Result.success(Unit)

        val remoteBooks = gateway.listBookFiles().getOrElse { return Result.failure(it) }
        val remoteCovers = gateway.listCoverFiles().getOrElse { return Result.failure(it) }

        for ((book, hash) in books) {
            val bookFileName = remoteBookFileName(book.title, hash, book.format)
            if (bookFileName !in remoteBooks) {
                gateway.uploadBookFile(
                    fileName = bookFileName,
                    contentLength = book.fileSize,
                    streamProvider = { bookContentLoader.openBookInputStream(book) }
                ).getOrElse { return Result.failure(it) }
            }

            val coverPath = book.coverPath ?: continue
            val coverFile = File(context.filesDir, coverPath)
            if (!coverFile.isFile || coverFile.length() == 0L) continue

            val coverFileName = remoteCoverFileName(hash)
            if (coverFileName !in remoteCovers) {
                gateway.uploadCoverFile(
                    fileName = coverFileName,
                    contentLength = coverFile.length(),
                    streamProvider = { FileInputStream(coverFile) }
                ).getOrElse { return Result.failure(it) }
            }
        }
        return Result.success(Unit)
    }

    suspend fun pruneOrphanBooks(gateway: RemoteBinaryGateway): Result<Unit> {
        val remoteFiles = gateway.listBookFiles().getOrElse { return Result.failure(it) }
        if (remoteFiles.isEmpty()) return Result.success(Unit)

        val activeHashes = bookRepository.getAllBooks().first().mapNotNull { it.fileHash }.toSet()
        for (fileName in remoteFiles) {
            val nameWithoutExtension = fileName.substringBeforeLast('.')
            val hashPrefix = nameWithoutExtension.substringAfterLast('-', "")
            if (hashPrefix.length < BOOK_HASH_PREFIX_LENGTH) continue
            if (activeHashes.none { it.startsWith(hashPrefix, ignoreCase = true) }) {
                gateway.deleteBookFile(fileName).getOrElse { return Result.failure(it) }
            }
        }
        return Result.success(Unit)
    }

    suspend fun mergeRemoteBooks(
        manifests: List<SyncBookManifestRecord>,
        gateway: RemoteBinaryGateway,
        settings: SyncSettings
    ) {
        val existingBooksByHash = bookRepository.getAllBooks().first().mapNotNull { book ->
            val hash = book.fileHash?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            hash to book
        }.toMap()
        val allowBinaryDownload = canSyncBinaryFiles(settings)
        val coversDir = File(context.filesDir, COVERS_DIR).apply { mkdirs() }
        val tempSyncDir = File(context.cacheDir, TEMP_SYNC_DIR).apply { mkdirs() }

        for (manifest in manifests) {
            var syncedCoverPath: String? = null
            val coverName = manifest.remoteCoverName
            if (allowBinaryDownload && !coverName.isNullOrBlank()) {
                val targetCover = File(coversDir, coverName)
                if (!targetCover.isFile || targetCover.length() == 0L) {
                    gateway.downloadCoverFile(coverName, targetCover).getOrDefault(false)
                }
                if (targetCover.isFile && targetCover.length() > 0L) {
                    syncedCoverPath = "$COVERS_DIR/$coverName"
                }
            }

            val existingBook = existingBooksByHash[manifest.fileHash]
            if (existingBook != null) {
                bookIngestionPipeline.updateBookFromSyncManifest(
                    bookId = existingBook.id,
                    manifest = manifest,
                    syncedCoverRelativePath = syncedCoverPath
                )
            } else if (allowBinaryDownload && manifest.remoteFileName.isNotBlank()) {
                val extension = manifest.format.lowercase().ifBlank { DEFAULT_BOOK_FORMAT }
                val tempBook = File(tempSyncDir, "${UUID.randomUUID()}.$extension")
                try {
                    val downloaded = gateway.downloadBookFile(manifest.remoteFileName, tempBook).getOrThrow()
                    if (downloaded && tempBook.isFile && tempBook.length() > 0L) {
                        bookIngestionPipeline.importSyncedBookFile(
                            downloadedFile = tempBook,
                            manifest = manifest,
                            syncedCoverRelativePath = syncedCoverPath
                        )
                    }
                } finally {
                    tempBook.delete()
                }
            }
        }
    }

    private fun canSyncBinaryFiles(settings: SyncSettings): Boolean {
        if (!settings.syncBookFiles) return false
        if (!settings.syncBookFilesWifiOnly) return true
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
}
