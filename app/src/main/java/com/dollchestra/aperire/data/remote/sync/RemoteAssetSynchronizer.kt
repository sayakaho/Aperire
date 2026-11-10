package com.dollchestra.aperire.data.remote.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.dollchestra.aperire.data.preferences.SyncSettingsStore
import com.dollchestra.aperire.data.remote.RemoteBinaryGateway
import com.dollchestra.aperire.data.repository.BookLibraryService
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.CoverProbeState
import com.dollchestra.aperire.domain.system.SyncSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.io.File
import java.io.FileInputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private const val TEMP_SYNC_DIR = "sync_temp"
private const val BOOK_HASH_PREFIX_LENGTH = 8
private const val COVER_HASH_PREFIX_LENGTH = 16
private const val DEFAULT_BOOK_TITLE = "book"
private const val DEFAULT_BOOK_FORMAT = "txt"
private val ILLEGAL_FILENAME_CHARS = Regex("""[/\\:*?"<>|\r\n]""")

internal fun remoteBookFileName(title: String, hash: String, format: String): String {
    val safeTitle = title.replace(ILLEGAL_FILENAME_CHARS, "_").trim().ifEmpty { DEFAULT_BOOK_TITLE }
    val extension = format.lowercase().ifBlank { DEFAULT_BOOK_FORMAT }
    return "$safeTitle-${hash.take(BOOK_HASH_PREFIX_LENGTH)}.$extension"
}

internal fun remoteCoverFileName(hash: String): String =
    "${hash.take(COVER_HASH_PREFIX_LENGTH)}.${BookStorageHelper.COVER_IMAGE_EXTENSION}"

/**
 * 云端图书本体与封面二进制资产的增量上传、下载入库与孤儿文件回收。
 */
class RemoteAssetSynchronizer(
    private val context: Context,
    private val bookRepository: BookRepository,
    private val bookLibraryService: BookLibraryService,
    private val syncSettingsStore: SyncSettingsStore
) {
    private val inFlightPullHashCounts = ConcurrentHashMap<String, Int>()
    private val deferredRemoteHashes = ConcurrentHashMap.newKeySet<String>()

    suspend fun canSyncBinaryFiles(): Boolean =
        canSyncBinaryFiles(syncSettingsStore.settingsFlow.first())

    suspend fun recordDeferredRemoteBooks(manifests: List<SyncBookManifestRecord>) {
        if (manifests.isEmpty()) {
            if (inFlightPullHashCounts.isEmpty()) {
                deferredRemoteHashes.clear()
            }
            return
        }
        val localHashes = bookRepository.getAllBooks().first()
            .mapNotNull { it.fileHash?.takeIf(String::isNotBlank) }
            .toSet()
        val incomingHashes = manifests.mapNotNull { it.fileHash.takeIf(String::isNotBlank) }.toSet()
        deferredRemoteHashes.retainAll(incomingHashes + inFlightPullHashCounts.keys)
        for (hash in incomingHashes) {
            if (hash in localHashes) {
                deferredRemoteHashes.remove(hash)
            } else {
                deferredRemoteHashes.add(hash)
            }
        }
    }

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
            deferredRemoteHashes.remove(hash)
            val bookFileName = remoteBookFileName(book.title, hash, book.format)
            if (bookFileName !in remoteBooks) {
                gateway.uploadBookFile(
                    fileName = bookFileName,
                    contentLength = book.fileSize,
                    streamProvider = { BookStorageHelper.openInputStream(context, book.fileUri) }
                ).getOrElse { return Result.failure(it) }
            }

            if (book.coverProbeState == CoverProbeState.MISSING) continue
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

    internal suspend fun downloadRemoteBookCover(
        gateway: RemoteBinaryGateway,
        remoteCoverName: String,
        bookUuid: String
    ): String? {
        if (remoteCoverName.isBlank() || bookUuid.isBlank()) return null
        val relativePath = BookStorageHelper.resolveCoverRelativePath(bookUuid)
        val targetCover = BookStorageHelper.resolveCoverFile(context, bookUuid)
        if (targetCover.isFile && targetCover.length() > 0L) {
            return relativePath
        }

        val coversDir = targetCover.parentFile ?: return null
        var stagingCover: File? = null
        return try {
            coversDir.mkdirs()
            val tempFile = File.createTempFile(
                "${targetCover.name}.",
                BookStorageHelper.TEMP_FILE_SUFFIX,
                coversDir
            )
            stagingCover = tempFile
            val downloaded = gateway.downloadCoverFile(remoteCoverName, tempFile).getOrDefault(false)
            if (!downloaded || !tempFile.isFile || tempFile.length() <= 0L) {
                return null
            }
            if (BookStorageHelper.commitStagingFile(tempFile, targetCover)) {
                relativePath
            } else {
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        } finally {
            stagingCover?.let { file ->
                if (file.exists()) {
                    file.delete()
                }
            }
        }
    }

    suspend fun pruneOrphanBooks(
        gateway: RemoteBinaryGateway,
        remoteManifestHashes: Set<String> = emptySet()
    ): Result<Unit> {
        val settings = syncSettingsStore.settingsFlow.first()
        if (!canSyncBinaryFiles(settings)) return Result.success(Unit)

        val remoteFiles = gateway.listBookFiles().getOrElse { return Result.failure(it) }
        if (remoteFiles.isEmpty()) return Result.success(Unit)

        // 先读取内存态拉取/待下载集合，再读本地数据库：因 mergeRemoteBooks 先入库后释放计数，此顺序可避免衔接窗口漏判
        val inFlightSnapshot = inFlightPullHashCounts.keys.toSet()
        val deferredSnapshot = deferredRemoteHashes.toSet()
        val localHashes = bookRepository.getAllBooks().first().mapNotNull { it.fileHash }.toSet()
        val activeHashes = localHashes + inFlightSnapshot + deferredSnapshot + remoteManifestHashes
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
        val distinctIncomingHashes = manifests.mapNotNull { it.fileHash.takeIf { h -> h.isNotBlank() } }.distinct()
        val acquiredHashes = acquireInFlightPullHashes(distinctIncomingHashes)
        val resolvedLocalHashes = mutableSetOf<String>()
        try {
            val existingBooksByHash = bookRepository.getAllBooks().first().mapNotNull { book ->
                val hash = book.fileHash?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                hash to book
            }.toMap()
            val allowBinaryDownload = canSyncBinaryFiles(settings)
            val tempSyncDir = File(context.cacheDir, TEMP_SYNC_DIR).apply { mkdirs() }

            for (manifest in manifests) {
                val coverName = manifest.remoteCoverName
                val existingBook = existingBooksByHash[manifest.fileHash]
                if (existingBook != null) {
                    if (manifest.fileHash.isNotBlank()) {
                        resolvedLocalHashes.add(manifest.fileHash)
                        deferredRemoteHashes.remove(manifest.fileHash)
                    }
                    val syncedCoverPath = if (
                        allowBinaryDownload &&
                        !coverName.isNullOrBlank() &&
                        existingBook.bookUuid.isNotBlank()
                    ) {
                        downloadRemoteBookCover(gateway, coverName, existingBook.bookUuid)
                    } else {
                        null
                    }
                    bookRepository.updateBookFromSyncManifest(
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
                            val bookId = bookLibraryService.importSyncedBookFile(
                                downloadedFile = tempBook,
                                manifest = manifest
                            )
                            if (manifest.fileHash.isNotBlank()) {
                                resolvedLocalHashes.add(manifest.fileHash)
                                deferredRemoteHashes.remove(manifest.fileHash)
                            }
                            if (!coverName.isNullOrBlank()) {
                                val importedBook = bookRepository.getBook(bookId)
                                if (importedBook != null && importedBook.bookUuid.isNotBlank()) {
                                    val syncedCoverPath = downloadRemoteBookCover(
                                        gateway = gateway,
                                        remoteCoverName = coverName,
                                        bookUuid = importedBook.bookUuid
                                    )
                                    if (syncedCoverPath != null &&
                                        (importedBook.coverPath != syncedCoverPath || importedBook.coverProbeState != CoverProbeState.READY)
                                    ) {
                                        bookRepository.updateCoverState(
                                            bookId = bookId,
                                            coverPath = syncedCoverPath,
                                            coverProbeState = CoverProbeState.READY
                                        )
                                    }
                                }
                            }
                        }
                    } finally {
                        tempBook.delete()
                    }
                }
            }
        } finally {
            val incomingSet = distinctIncomingHashes.toSet()
            deferredRemoteHashes.retainAll(incomingSet + inFlightPullHashCounts.keys)
            for (hash in distinctIncomingHashes) {
                if (hash !in resolvedLocalHashes) {
                    deferredRemoteHashes.add(hash)
                }
            }
            releaseInFlightPullHashes(acquiredHashes)
        }
    }

    private fun acquireInFlightPullHashes(hashes: List<String>): List<String> {
        val acquired = mutableListOf<String>()
        for (hash in hashes) {
            inFlightPullHashCounts.compute(hash) { _, count -> (count ?: 0) + 1 }
            acquired.add(hash)
        }
        return acquired
    }

    private fun releaseInFlightPullHashes(hashes: List<String>) {
        for (hash in hashes) {
            inFlightPullHashCounts.computeIfPresent(hash) { _, count ->
                if (count <= 1) null else count - 1
            }
        }
    }

    private fun canSyncBinaryFiles(settings: SyncSettings): Boolean {
        if (!settings.syncBookFiles) return false
        if (!settings.syncBookFilesWifiOnly) return true
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
}
