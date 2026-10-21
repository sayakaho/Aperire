package com.dollchestra.aperire.data.remote.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.dollchestra.aperire.data.datastore.AppearanceSettingsStore
import com.dollchestra.aperire.data.datastore.BookManagementSettingsStore
import com.dollchestra.aperire.data.datastore.BookshelfSettingsStore
import com.dollchestra.aperire.data.datastore.ReadingSettingsStore
import com.dollchestra.aperire.data.datastore.SyncSettingsStore
import com.dollchestra.aperire.data.repository.AnnotationRepository
import com.dollchestra.aperire.data.repository.BookContentLoader
import com.dollchestra.aperire.data.repository.BookIngestionPipeline
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.CategoryRepository
import com.dollchestra.aperire.domain.model.Bookmark
import com.dollchestra.aperire.domain.model.Highlight
import com.dollchestra.aperire.domain.model.ReadingProgress
import com.dollchestra.aperire.domain.model.ReadingSession
import com.dollchestra.aperire.domain.model.SyncSettings
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.UUID

/**
 * 远端二进制传输网关抽象，隔离 WebDAV 与 Google Drive 的协议差异
 */
interface RemoteBinaryGateway {
    suspend fun listBookFiles(): Set<String>
    suspend fun listCoverFiles(): Set<String>
    suspend fun uploadBookFile(fileName: String, contentLength: Long, streamProvider: () -> InputStream): Result<Unit>
    suspend fun uploadCoverFile(fileName: String, contentLength: Long, streamProvider: () -> InputStream): Result<Unit>
    suspend fun downloadBookFile(fileName: String, targetFile: File): Result<Boolean>
    suspend fun downloadCoverFile(fileName: String, targetFile: File): Result<Boolean>
}

/**
 * 多维度云端同步编排器
 * 负责按 [SyncSettings] 开关执行快照组装、增量二进制同步与远端数据合并。
 */
class SyncCoordinator(
    private val context: Context,
    private val bookRepository: BookRepository = BookRepository(context),
    private val categoryRepository: CategoryRepository = CategoryRepository(context),
    private val annotationRepository: AnnotationRepository = AnnotationRepository(context),
    private val bookContentLoader: BookContentLoader = BookContentLoader(context),
    private val bookIngestionPipeline: BookIngestionPipeline = BookIngestionPipeline(context, categoryRepository),
    private val syncSettingsStore: SyncSettingsStore = SyncSettingsStore(context),
    private val appearanceSettingsStore: AppearanceSettingsStore = AppearanceSettingsStore(context),
    private val readingSettingsStore: ReadingSettingsStore = ReadingSettingsStore(context),
    private val bookshelfSettingsStore: BookshelfSettingsStore = BookshelfSettingsStore(context),
    private val bookManagementSettingsStore: BookManagementSettingsStore = BookManagementSettingsStore(context)
) {
    private companion object {
        const val TAG = "SyncCoordinator"
    }

    val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /**
     * 检查当前网络是否满足大文件传输条件
     */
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

    /**
     * 根据当前用户的同步配置组装云端快照 JSON
     */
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

        // 1. 阅读进度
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

        // 2. 书签与划线笔记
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

        // 3. 书架分类与书籍关联
        val categoriesRecord = if (settings.syncCategories) {
            val bookshelfSettings = bookshelfSettingsStore.settingsFlow.first()
            val dbCategories = categoryRepository.getAllCategories().first()
            val categoryIdToName = dbCategories.associate { it.id to it.name }
            val crossRefs = categoryRepository.getAllBookCategoryCrossRefs().first()

            val orderedCategoryNames = (bookshelfSettings.customCategories + dbCategories.map { it.name })
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()

            val bindings = crossRefs.mapNotNull { ref ->
                val catName = categoryIdToName[ref.categoryId] ?: return@mapNotNull null
                val hash = bookIdToHash[ref.bookId] ?: return@mapNotNull null
                SyncCategoryBinding(categoryName = catName, fileHash = hash)
            }

            SyncCategoriesRecord(
                categories = orderedCategoryNames,
                bookBindings = bindings
            )
        } else null

        // 4. 阅读历史记录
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

        // 5. 应用设置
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

        // 6. 书籍资源与元数据清单
        val booksManifest = if (settings.syncBookFiles) {
            booksWithHash.map { (book, hash) ->
                val safeTitle = book.title.replace('/', '_').replace('\\', '_').trim().ifEmpty { "book" }
                val remoteFileName = "$safeTitle-${hash.take(8)}.${book.format.lowercase()}"
                val hasCoverFile = !book.coverPath.isNullOrBlank() && File(context.filesDir, book.coverPath).exists()
                val remoteCoverName = if (hasCoverFile) "${hash.take(16)}.jpg" else null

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
            version = 2,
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

    /**
     * 增量上传本地书籍源文件与自定义封面图片
     */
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
            val safeTitle = book.title.replace('/', '_').replace('\\', '_').trim().ifEmpty { "book" }
            val remoteFileName = "$safeTitle-${hash.take(8)}.${book.format.lowercase()}"

            if (remoteFileName !in existingRemoteBooks) {
                val result = runCatching {
                    gateway.uploadBookFile(
                        fileName = remoteFileName,
                        contentLength = book.fileSize,
                        streamProvider = { bookContentLoader.openBookInputStream(book) }
                    )
                }
                result.exceptionOrNull()?.let {
                    Log.w(TAG, "Book file upload failed: $remoteFileName", it)
                }
            }

            if (!book.coverPath.isNullOrBlank()) {
                val coverFile = File(context.filesDir, book.coverPath)
                if (coverFile.exists() && coverFile.length() > 0) {
                    val remoteCoverName = "${hash.take(16)}.jpg"
                    if (remoteCoverName !in existingRemoteCovers) {
                        val result = runCatching {
                            gateway.uploadCoverFile(
                                fileName = remoteCoverName,
                                contentLength = coverFile.length(),
                                streamProvider = { FileInputStream(coverFile) }
                            )
                        }
                        result.exceptionOrNull()?.let {
                            Log.w(TAG, "Cover upload failed: $remoteCoverName", it)
                        }
                    }
                }
            }
        }
    }

    /**
     * 将远端快照及二进制书籍资源按当前 [SyncSettings] 合并到本地
     */
    suspend fun mergeRemoteSnapshotToLocal(
        content: String,
        gateway: RemoteBinaryGateway? = null,
        overrideSettings: SyncSettings? = null
    ) {
        val settings = overrideSettings ?: syncSettingsStore.settingsFlow.first()
        val metadata = runCatching {
            json.decodeFromString(SyncMetadata.serializer(), content)
        }.onFailure {
            Log.e(TAG, "Remote snapshot deserialization failed; skipping merge", it)
        }.getOrNull() ?: return

        // 1. 优先执行书籍文件与元数据同步（使新下载入库的书籍在同一轮同步中即可立即接收进度、书签、分类与历史）
        if (settings.syncBookFiles && !metadata.booksManifest.isNullOrEmpty()) {
            mergeBooksManifest(metadata.booksManifest, gateway, canSyncBinaryFiles(settings))
        }

        val currentBooks = bookRepository.getAllBooks().first()
        val hashToBookMap = currentBooks.mapNotNull { book ->
            val hash = book.fileHash?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            hash to book
        }.toMap()

        // 2. 合并阅读进度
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
                        readAt = record.lastReadTime
                    )
                }
            }
        }

        // 3. 合并书签与划线批注（并集去重）
        if (settings.syncAnnotations && metadata.annotations != null) {
            if (metadata.annotations.bookmarks.isNotEmpty()) {
                val localBookmarks = annotationRepository.getAllBookmarks()
                val existingBookmarkKeys = localBookmarks.map {
                    Triple(it.bookId, it.chapterIndex, it.charOffset)
                }.toSet()

                val newBookmarks = metadata.annotations.bookmarks.mapNotNull { item ->
                    val book = hashToBookMap[item.fileHash] ?: return@mapNotNull null
                    val key = Triple(book.id, item.chapterIndex, item.charOffset)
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
                    "${it.bookId}_${it.chapterIndex}_${it.startCharOffset}_${it.endCharOffset}"
                }.toSet()

                val newHighlights = metadata.annotations.highlights.mapNotNull { item ->
                    val book = hashToBookMap[item.fileHash] ?: return@mapNotNull null
                    val key = "${book.id}_${item.chapterIndex}_${item.startCharOffset}_${item.endCharOffset}"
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

        // 4. 合并书架分类与书籍归属（并集互补）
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

        // 5. 合并阅读历史记录（增量追加）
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

        // 6. 合并应用设置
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
        val coversDir = File(context.filesDir, "covers").apply { if (!exists()) mkdirs() }
        val tempSyncDir = File(context.cacheDir, "sync_temp").apply { if (!exists()) mkdirs() }

        for (manifest in manifests) {
            val existingBook = hashToBookMap[manifest.fileHash]
            var syncedCoverRelativePath: String? = null

            if (allowBinaryDownload && gateway != null && !manifest.remoteCoverName.isNullOrBlank()) {
                val targetCoverFile = File(coversDir, manifest.remoteCoverName)
                if (!targetCoverFile.exists() || targetCoverFile.length() == 0L) {
                    val downloaded = gateway.downloadCoverFile(manifest.remoteCoverName, targetCoverFile).getOrDefault(false)
                    if (downloaded && targetCoverFile.exists() && targetCoverFile.length() > 0L) {
                        syncedCoverRelativePath = "covers/${manifest.remoteCoverName}"
                    }
                } else {
                    syncedCoverRelativePath = "covers/${manifest.remoteCoverName}"
                }
            }

            if (existingBook != null) {
                bookIngestionPipeline.updateBookFromSyncManifest(
                    bookId = existingBook.id,
                    manifest = manifest,
                    syncedCoverRelativePath = syncedCoverRelativePath
                )
            } else if (allowBinaryDownload && gateway != null && manifest.remoteFileName.isNotBlank()) {
                val ext = manifest.format.lowercase().ifBlank { "txt" }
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
}
