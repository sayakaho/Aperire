package com.dollchestra.aperire.data.remote.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.dollchestra.aperire.data.preferences.AppearanceSettingsStore
import com.dollchestra.aperire.data.preferences.BookManagementSettingsStore
import com.dollchestra.aperire.data.preferences.BookshelfSettingsStore
import com.dollchestra.aperire.data.preferences.ReadingSettingsStore
import com.dollchestra.aperire.data.preferences.SyncSettingsStore
import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.repository.AnnotationRepository
import com.dollchestra.aperire.data.repository.BookContentAccessor
import com.dollchestra.aperire.data.repository.BookIngestionPipeline
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.CategoryRepository
import com.dollchestra.aperire.data.repository.RepositoryProvider
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.Highlight
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.library.ReadingSession
import com.dollchestra.aperire.domain.system.SyncSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.UUID

/**
 * 远端二进制文件传输网关抽象接口。
 * 抹平 WebDAV 目录与 Google Drive AppData 空间的文件检索、流式上传与下载的协议差异。
 */
interface RemoteBinaryGateway {
    suspend fun listBookFiles(): Set<String>
    suspend fun listCoverFiles(): Set<String>
    suspend fun uploadBookFile(fileName: String, contentLength: Long, streamProvider: () -> InputStream): Result<Unit>
    suspend fun uploadCoverFile(fileName: String, contentLength: Long, streamProvider: () -> InputStream): Result<Unit>
    suspend fun downloadBookFile(fileName: String, targetFile: File): Result<Boolean>
    suspend fun downloadCoverFile(fileName: String, targetFile: File): Result<Boolean>
    suspend fun deleteBookFile(fileName: String): Result<Unit>
}

/**
 * 多领域跨设备云端与局域网数据同步协调器。
 * 编排组装 [SyncMetadata] 快照、增量二进制文件上传以及双向互补合并。
 */
class SyncCoordinator(
    private val context: Context,
    private val bookRepository: BookRepository = RepositoryProvider.bookRepository(context),
    private val categoryRepository: CategoryRepository = RepositoryProvider.categoryRepository(context),
    private val annotationRepository: AnnotationRepository = RepositoryProvider.annotationRepository(context),
    private val bookContentAccessor: BookContentAccessor = RepositoryProvider.bookContentAccessor(context),
    private val bookIngestionPipeline: BookIngestionPipeline = RepositoryProvider.bookIngestionPipeline(context),
    private val syncSettingsStore: SyncSettingsStore = RepositoryProvider.syncSettingsStore(context),
    private val appearanceSettingsStore: AppearanceSettingsStore = RepositoryProvider.appearanceSettingsStore(context),
    private val readingSettingsStore: ReadingSettingsStore = RepositoryProvider.readingSettingsStore(context),
    private val bookshelfSettingsStore: BookshelfSettingsStore = RepositoryProvider.bookshelfSettingsStore(context),
    private val bookManagementSettingsStore: BookManagementSettingsStore = RepositoryProvider.bookManagementSettingsStore(context)
) {
    private companion object {
        const val TAG = "SyncCoordinator"
        const val COVERS_DIR = "covers"
        const val TEMP_SYNC_DIR = "sync_temp"
        const val BOOK_HASH_PREFIX_LENGTH = 8
        const val COVER_HASH_PREFIX_LENGTH = 16
        const val DEFAULT_BOOK_TITLE = "book"
        const val DEFAULT_BOOK_FORMAT = "txt"
        const val COVER_FILE_EXTENSION = "jpg"
        val ILLEGAL_FILENAME_CHARS = Regex("""[/\\:*?"<>|\r\n]""")
    }

    private data class BookmarkKey(
        val bookId: Long,
        val chapterIndex: Int,
        val charOffset: Int
    )

    private data class HighlightKey(
        val bookId: Long,
        val chapterIndex: Int,
        val startCharOffset: Int,
        val endCharOffset: Int
    )

    val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun canSyncBinaryFiles(settings: SyncSettings): Boolean {
        if (!settings.syncBookFiles) return false
        if (!settings.syncBookFilesWifiOnly) return true
        return isUnmeteredNetworkConnected()
    }

    private fun isUnmeteredNetworkConnected(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    suspend fun buildSnapshotPayload(overrideSettings: SyncSettings? = null): String {
        val settings = overrideSettings ?: syncSettingsStore.settingsFlow.first()
        val metadata = buildSnapshotMetadata(settings)
        return json.encodeToString(SyncMetadata.serializer(), metadata)
    }

    suspend fun buildSnapshotMetadata(settings: SyncSettings): SyncMetadata {
        val books = bookRepository.getAllBooks().first()
        val booksWithHash = books.mapNotNull { book ->
            val hash = book.fileHash?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            book to hash
        }
        val bookIdToHash = booksWithHash.associate { (book, hash) -> book.id to hash }

        val progressRecords = if (settings.syncReadingProgress) {
            val progressMap = bookRepository.getAllProgress().first()
            booksWithHash.map { (book, hash) ->
                val prog = progressMap[book.id]
                SyncProgressRecord(
                    fileHash = hash,
                    resumeChapterIndex = prog?.resumeChapterIndex ?: 0,
                    resumeCharOffset = prog?.resumeCharOffset ?: 0,
                    resumeChapterProgress = prog?.resumeChapterProgress ?: 0f,
                    resumeProgressPercent = prog?.resumeProgressPercent ?: 0f,
                    readChapterIndex = prog?.readChapterIndex ?: 0,
                    readCharOffset = prog?.readCharOffset ?: 0,
                    readChapterProgress = prog?.readChapterProgress ?: 0f,
                    readProgressPercent = prog?.readProgressPercent ?: 0f,
                    lastReadTime = maxOf(book.lastReadAt, prog?.updatedAt ?: 0L)
                )
            }
        } else null

        val annotationsRecord = if (settings.syncAnnotations) {
            val allBookmarks = annotationRepository.getAllBookmarks()
            val allHighlights = annotationRepository.getAllHighlights()

            val syncBookmarks = allBookmarks.mapNotNull { bm ->
                val hash = bookIdToHash[bm.bookId] ?: return@mapNotNull null
                SyncBookmarkItem(
                    fileHash = hash,
                    chapterIndex = bm.chapterIndex,
                    charOffset = bm.charOffset,
                    title = bm.title,
                    snippet = bm.snippet,
                    createdAt = bm.createdAt
                )
            }

            val syncHighlights = allHighlights.mapNotNull { hl ->
                val hash = bookIdToHash[hl.bookId] ?: return@mapNotNull null
                SyncHighlightItem(
                    fileHash = hash,
                    chapterIndex = hl.chapterIndex,
                    startCharOffset = hl.startCharOffset,
                    endCharOffset = hl.endCharOffset,
                    selectedText = hl.selectedText,
                    note = hl.note,
                    colorHex = hl.colorHex,
                    createdAt = hl.createdAt
                )
            }

            SyncAnnotationsRecord(
                bookmarks = syncBookmarks,
                highlights = syncHighlights
            )
        } else null

        val categoriesRecord = if (settings.syncCategories) {
            val bookshelfSettings = bookshelfSettingsStore.settingsFlow.first()
            val dbCategories = categoryRepository.getAllCategories().first()
            val categoryIdToName = dbCategories.associate { it.id to it.name }
            val categoryBindings = categoryRepository.getAllCategoryBindings()

            val orderedCategoryNames = (bookshelfSettings.customCategories + dbCategories.map { it.name })
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()

            val bindings = categoryBindings.mapNotNull { binding ->
                val catName = categoryIdToName[binding.categoryId] ?: return@mapNotNull null
                val hash = bookIdToHash[binding.bookId] ?: return@mapNotNull null
                SyncCategoryBinding(categoryName = catName, fileHash = hash)
            }

            SyncCategoriesRecord(
                categories = orderedCategoryNames,
                bookBindings = bindings
            )
        } else null

        val historyRecords = if (settings.syncHistory) {
            val sessions = bookRepository.getAllReadingSessions()
            sessions.mapNotNull { session ->
                val hash = bookIdToHash[session.bookId] ?: return@mapNotNull null
                SyncHistoryRecord(
                    fileHash = hash,
                    startedAt = session.startedAt,
                    endedAt = session.endedAt,
                    startChapterIndex = session.startChapterIndex,
                    endChapterIndex = session.endChapterIndex
                )
            }
        } else null

        val appSettingsRecord = if (settings.syncSettings) {
            val appearance = appearanceSettingsStore.settingsFlow.first()
            val reading = readingSettingsStore.settingsFlow.first()
            val bookshelf = bookshelfSettingsStore.settingsFlow.first()
            val bookMgmt = bookManagementSettingsStore.settingsFlow.first().copy(
                scanDirectories = emptyList(),
                excludedDirectories = emptyList()
            )
            SyncAppSettingsRecord(
                updatedAt = System.currentTimeMillis(),
                appearanceSettings = appearance,
                readingSettings = reading,
                bookshelfSettings = bookshelf,
                bookManagementSettings = bookMgmt
            )
        } else null

        val booksManifest = if (settings.syncBookFiles) {
            booksWithHash.map { (book, hash) ->
                val remoteFileName = formatRemoteBookFileName(book.title, hash, book.format)
                val hasCoverFile = !book.coverPath.isNullOrBlank() && File(context.filesDir, book.coverPath).exists()
                val remoteCoverName = if (hasCoverFile) formatRemoteCoverFileName(hash) else null

                SyncBookManifestRecord(
                    fileHash = hash,
                    bookUuid = book.bookUuid,
                    title = book.title,
                    originalFileName = book.originalFileName,
                    format = book.format,
                    fileSize = book.fileSize,
                    charset = book.charset,
                    author = book.author,
                    description = book.description,
                    series = book.series,
                    seriesPosition = book.seriesPosition,
                    originalTitle = book.originalTitle,
                    subtitle = book.subtitle,
                    illustrator = book.illustrator,
                    translator = book.translator,
                    publisher = book.publisher,
                    publishDate = book.publishDate,
                    extent = book.extent,
                    publicationType = book.publicationType,
                    sourceUrl = book.sourceUrl,
                    isbn = book.isbn,
                    language = book.language,
                    subjects = book.subjects,
                    rights = book.rights,
                    remoteFileName = remoteFileName,
                    remoteCoverName = remoteCoverName
                )
            }
        } else null

        return SyncMetadata(
            version = CURRENT_SYNC_VERSION,
            deviceId = android.os.Build.MODEL ?: "Android",
            deviceName = android.os.Build.PRODUCT ?: "Android Device",
            updatedAt = System.currentTimeMillis(),
            progress = progressRecords,
            annotations = annotationsRecord,
            categories = categoriesRecord,
            history = historyRecords,
            settings = appSettingsRecord,
            booksManifest = booksManifest
        )
    }

    suspend fun uploadLocalBookAssetsIfNeeded(
        gateway: RemoteBinaryGateway,
        overrideSettings: SyncSettings? = null
    ) {
        val settings = overrideSettings ?: syncSettingsStore.settingsFlow.first()
        if (!canSyncBinaryFiles(settings)) return

        val books = bookRepository.getAllBooks().first().mapNotNull { book ->
            val hash = book.fileHash?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            book to hash
        }
        if (books.isEmpty()) return

        val existingRemoteBooks = gateway.listBookFiles()
        val existingRemoteCovers = gateway.listCoverFiles()

        for ((book, hash) in books) {
            val remoteFileName = formatRemoteBookFileName(book.title, hash, book.format)

            if (remoteFileName !in existingRemoteBooks) {
                try {
                    gateway.uploadBookFile(
                        fileName = remoteFileName,
                        contentLength = book.fileSize,
                        streamProvider = { bookContentAccessor.openBookInputStream(book) }
                    ).onFailure { error ->
                        Log.w(TAG, "Book file upload failed: $remoteFileName", error)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Book file upload failed: $remoteFileName", e)
                }
            }

            if (!book.coverPath.isNullOrBlank()) {
                val coverFile = File(context.filesDir, book.coverPath)
                if (coverFile.exists() && coverFile.length() > 0) {
                    val remoteCoverName = formatRemoteCoverFileName(hash)
                    if (remoteCoverName !in existingRemoteCovers) {
                        try {
                            gateway.uploadCoverFile(
                                fileName = remoteCoverName,
                                contentLength = coverFile.length(),
                                streamProvider = { FileInputStream(coverFile) }
                            ).onFailure { error ->
                                Log.w(TAG, "Cover upload failed: $remoteCoverName", error)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(TAG, "Cover upload failed: $remoteCoverName", e)
                        }
                    }
                }
            }
        }
    }

    /**
     * 自动比对云端书籍文件与本地活跃 fileHash 列表，
     * 删除已被新版本更替或已被删除的孤儿旧版本文件（GC 垃圾回收）。
     */
    suspend fun pruneOrphanRemoteBooks(gateway: RemoteBinaryGateway) {
        try {
            val remoteFiles = gateway.listBookFiles()
            if (remoteFiles.isEmpty()) return

            val localBooks = bookRepository.getAllBooks().first()
            val activeHashes = localBooks.mapNotNull { it.fileHash }.toSet()

            for (fileName in remoteFiles) {
                val dotIndex = fileName.lastIndexOf('.')
                val nameWithoutExt = if (dotIndex != -1) fileName.substring(0, dotIndex) else fileName
                val hashSnippet = nameWithoutExt.substringAfterLast('-', "")
                if (hashSnippet.isNotEmpty() && hashSnippet.length >= BOOK_HASH_PREFIX_LENGTH) {
                    val isActive = activeHashes.any { it.startsWith(hashSnippet, ignoreCase = true) }
                    if (!isActive) {
                        gateway.deleteBookFile(fileName)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Remote orphan pruning failed", e)
        }
    }

    suspend fun mergeRemoteSnapshotToLocal(
        content: String,
        gateway: RemoteBinaryGateway? = null,
        overrideSettings: SyncSettings? = null
    ) {
        val settings = overrideSettings ?: syncSettingsStore.settingsFlow.first()
        val metadata = runCatching {
            json.decodeFromString(SyncMetadata.serializer(), content)
        }.getOrElse { e ->
            Log.e(TAG, "Remote snapshot deserialization failed", e)
            throw RemoteBodyException("Remote snapshot deserialization failed", e)
        }

        if (settings.syncBookFiles && !metadata.booksManifest.isNullOrEmpty()) {
            mergeBooksManifest(metadata.booksManifest, gateway, canSyncBinaryFiles(settings))
        }

        val currentBooks = bookRepository.getAllBooks().first()
        val hashToBookMap = currentBooks.mapNotNull { book ->
            val hash = book.fileHash?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            hash to book
        }.toMap()

        if (settings.syncReadingProgress && !metadata.progress.isNullOrEmpty()) {
            val progressMap = bookRepository.getAllProgress().first()
            for (record in metadata.progress) {
                val localBook = hashToBookMap[record.fileHash] ?: continue
                val localProgress = progressMap[localBook.id]
                val localLastRead = maxOf(localBook.lastReadAt, localProgress?.updatedAt ?: 0L)

                if (record.lastReadTime > localLastRead || localProgress == null) {
                    val mergedReadChapterIndex: Int
                    val mergedReadCharOffset: Int
                    val mergedReadChapterProgress: Float
                    val localReadIndex = localProgress?.readChapterIndex ?: 0
                    val localReadOffset = localProgress?.readCharOffset ?: 0
                    val localReadChapProg = localProgress?.readChapterProgress ?: 0f

                    if (record.readChapterIndex > localReadIndex ||
                        (record.readChapterIndex == localReadIndex && record.readChapterProgress >= localReadChapProg)
                    ) {
                        mergedReadChapterIndex = record.readChapterIndex
                        mergedReadCharOffset = record.readCharOffset
                        mergedReadChapterProgress = record.readChapterProgress
                    } else {
                        mergedReadChapterIndex = localReadIndex
                        mergedReadCharOffset = localReadOffset
                        mergedReadChapterProgress = localReadChapProg
                    }

                    val mergedReadPercent = maxOf(
                        localProgress?.readProgressPercent ?: 0f,
                        record.readProgressPercent,
                        record.resumeProgressPercent
                    )

                    bookRepository.saveProgress(
                        ReadingProgress(
                            bookId = localBook.id,
                            resumeChapterIndex = record.resumeChapterIndex,
                            resumeCharOffset = record.resumeCharOffset,
                            resumeChapterProgress = record.resumeChapterProgress,
                            resumeProgressPercent = record.resumeProgressPercent,
                            readChapterIndex = mergedReadChapterIndex,
                            readCharOffset = mergedReadCharOffset,
                            readChapterProgress = mergedReadChapterProgress,
                            readProgressPercent = mergedReadPercent,
                            updatedAt = record.lastReadTime
                        ),
                        force = true
                    )
                    if (record.lastReadTime > localBook.lastReadAt) {
                        bookRepository.updateLastRead(localBook.id, record.lastReadTime)
                    }
                }
            }
        }

        if (settings.syncAnnotations && metadata.annotations != null) {
            if (metadata.annotations.bookmarks.isNotEmpty()) {
                val localBookmarks = annotationRepository.getAllBookmarks()
                val existingBookmarkKeys = localBookmarks.map {
                    BookmarkKey(it.bookId, it.chapterIndex, it.charOffset)
                }.toSet()

                val newBookmarks = metadata.annotations.bookmarks.mapNotNull { item ->
                    val book = hashToBookMap[item.fileHash] ?: return@mapNotNull null
                    val key = BookmarkKey(book.id, item.chapterIndex, item.charOffset)
                    if (key in existingBookmarkKeys) return@mapNotNull null
                    Bookmark(
                        bookId = book.id,
                        chapterIndex = item.chapterIndex,
                        charOffset = item.charOffset,
                        title = item.title,
                        snippet = item.snippet,
                        createdAt = item.createdAt
                    )
                }
                annotationRepository.insertBookmarks(newBookmarks)
            }

            if (metadata.annotations.highlights.isNotEmpty()) {
                val localHighlights = annotationRepository.getAllHighlights()
                val existingHighlightKeys = localHighlights.map {
                    HighlightKey(it.bookId, it.chapterIndex, it.startCharOffset, it.endCharOffset)
                }.toSet()

                val newHighlights = metadata.annotations.highlights.mapNotNull { item ->
                    val book = hashToBookMap[item.fileHash] ?: return@mapNotNull null
                    val key = HighlightKey(book.id, item.chapterIndex, item.startCharOffset, item.endCharOffset)
                    if (key in existingHighlightKeys) return@mapNotNull null
                    Highlight(
                        bookId = book.id,
                        chapterIndex = item.chapterIndex,
                        startCharOffset = item.startCharOffset,
                        endCharOffset = item.endCharOffset,
                        selectedText = item.selectedText,
                        note = item.note,
                        colorHex = item.colorHex,
                        createdAt = item.createdAt
                    )
                }
                annotationRepository.insertHighlights(newHighlights)
            }
        }

        if (settings.syncCategories && metadata.categories != null) {
            val localCustomCats = bookshelfSettingsStore.settingsFlow.first().customCategories
            val mergedCats = (localCustomCats + metadata.categories.categories)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()

            if (mergedCats != localCustomCats) {
                bookshelfSettingsStore.setCustomCategories(mergedCats)
            }
            categoryRepository.syncCategoriesFromDataStore(mergedCats)

            if (metadata.categories.bookBindings.isNotEmpty()) {
                val dbCategories = categoryRepository.getAllCategories().first().associateBy { it.name }
                for (binding in metadata.categories.bookBindings) {
                    val book = hashToBookMap[binding.fileHash] ?: continue
                    val category = dbCategories[binding.categoryName] ?: continue
                    categoryRepository.addBookToCategory(book.id, category.id)
                }
            }
        }

        if (settings.syncHistory && !metadata.history.isNullOrEmpty()) {
            val localSessions = bookRepository.getAllReadingSessions()
            val existingSessionKeys = localSessions.map { it.bookId to it.startedAt }.toSet()

            val newSessions = metadata.history.mapNotNull { record ->
                val book = hashToBookMap[record.fileHash] ?: return@mapNotNull null
                if ((book.id to record.startedAt) in existingSessionKeys) return@mapNotNull null
                ReadingSession(
                    bookId = book.id,
                    startedAt = record.startedAt,
                    endedAt = record.endedAt,
                    startChapterIndex = record.startChapterIndex,
                    endChapterIndex = record.endChapterIndex
                )
            }
            bookRepository.insertReadingSessions(newSessions)
        }

        if (settings.syncSettings && metadata.settings != null) {
            metadata.settings.appearanceSettings?.let {
                appearanceSettingsStore.updateSettings(it)
            }
            metadata.settings.readingSettings?.let {
                readingSettingsStore.updateSettings(it)
            }
            metadata.settings.bookshelfSettings?.let {
                bookshelfSettingsStore.updateSettings(
                    settings = it,
                    overwriteCustomCategories = false
                )
            }
            metadata.settings.bookManagementSettings?.let {
                bookManagementSettingsStore.updatePortableSettings(it)
            }
        }
    }

    private suspend fun mergeBooksManifest(
        manifests: List<SyncBookManifestRecord>,
        gateway: RemoteBinaryGateway?,
        allowBinaryDownload: Boolean
    ) {
        val existingBooks = bookRepository.getAllBooks().first()
        val hashToBookMap = existingBooks.mapNotNull { book ->
            val hash = book.fileHash?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            hash to book
        }.toMap()
        val coversDir = File(context.filesDir, COVERS_DIR).apply { if (!exists()) mkdirs() }
        val tempSyncDir = File(context.cacheDir, TEMP_SYNC_DIR).apply { if (!exists()) mkdirs() }

        for (manifest in manifests) {
            val existingBook = hashToBookMap[manifest.fileHash]
            var syncedCoverRelativePath: String? = null

            if (allowBinaryDownload && gateway != null && !manifest.remoteCoverName.isNullOrBlank()) {
                val targetCoverFile = File(coversDir, manifest.remoteCoverName)
                if (!targetCoverFile.exists() || targetCoverFile.length() == 0L) {
                    val downloaded = gateway.downloadCoverFile(manifest.remoteCoverName, targetCoverFile).getOrDefault(false)
                    if (downloaded && targetCoverFile.exists() && targetCoverFile.length() > 0L) {
                        syncedCoverRelativePath = "$COVERS_DIR/${manifest.remoteCoverName}"
                    }
                } else {
                    syncedCoverRelativePath = "$COVERS_DIR/${manifest.remoteCoverName}"
                }
            }

            if (existingBook != null) {
                bookIngestionPipeline.updateBookFromSyncManifest(
                    bookId = existingBook.id,
                    manifest = manifest,
                    syncedCoverRelativePath = syncedCoverRelativePath
                )
            } else if (allowBinaryDownload && gateway != null && manifest.remoteFileName.isNotBlank()) {
                val ext = manifest.format.lowercase().ifBlank { DEFAULT_BOOK_FORMAT }
                val tempBookFile = File(tempSyncDir, "${UUID.randomUUID()}.$ext")
                try {
                    val downloaded = gateway.downloadBookFile(manifest.remoteFileName, tempBookFile).getOrDefault(false)
                    if (downloaded && tempBookFile.exists() && tempBookFile.length() > 0L) {
                        bookIngestionPipeline.importSyncedBookFile(
                            downloadedFile = tempBookFile,
                            manifest = manifest,
                            syncedCoverRelativePath = syncedCoverRelativePath
                        )
                    }
                } finally {
                    if (tempBookFile.exists()) {
                        tempBookFile.delete()
                    }
                }
            }
        }
    }

    private fun formatRemoteBookFileName(title: String, hash: String, format: String): String {
        val safeTitle = title.replace(ILLEGAL_FILENAME_CHARS, "_").trim().ifEmpty { DEFAULT_BOOK_TITLE }
        val ext = format.lowercase().ifBlank { DEFAULT_BOOK_FORMAT }
        return "$safeTitle-${hash.take(BOOK_HASH_PREFIX_LENGTH)}.$ext"
    }

    private fun formatRemoteCoverFileName(hash: String): String =
        "${hash.take(COVER_HASH_PREFIX_LENGTH)}.$COVER_FILE_EXTENSION"
}
