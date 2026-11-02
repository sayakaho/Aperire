package com.dollchestra.aperire.data.remote.sync

import android.content.Context
import android.util.Log
import com.dollchestra.aperire.data.preferences.AppearanceSettingsStore
import com.dollchestra.aperire.data.preferences.BookManagementSettingsStore
import com.dollchestra.aperire.data.preferences.BookshelfSettingsStore
import com.dollchestra.aperire.data.preferences.ReadingSettingsStore
import com.dollchestra.aperire.data.preferences.SyncSettingsStore
import com.dollchestra.aperire.data.remote.RemoteBinaryGateway
import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.repository.AnnotationRepository
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.CategoryRepository
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.Highlight
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.library.ReadingSession
import com.dollchestra.aperire.domain.system.BackupSnapshotSummary
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.domain.system.SyncSettings
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import java.io.File

class SyncCoordinator(
    private val context: Context,
    private val bookRepository: BookRepository,
    private val categoryRepository: CategoryRepository,
    private val annotationRepository: AnnotationRepository,
    private val syncSettingsStore: SyncSettingsStore,
    private val appearanceSettingsStore: AppearanceSettingsStore,
    private val readingSettingsStore: ReadingSettingsStore,
    private val bookshelfSettingsStore: BookshelfSettingsStore,
    private val bookManagementSettingsStore: BookManagementSettingsStore,
    private val assetSynchronizer: RemoteAssetSynchronizer
) {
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

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun buildSnapshotPayload(): String {
        val settings = syncSettingsStore.settingsFlow.first()
        return json.encodeToString(SyncMetadata.serializer(), buildSnapshotMetadata(settings))
    }

    suspend fun buildSnapshotPayload(scope: DataScopeOptions): String {
        val settings = SyncSettings(
            syncReadingProgress = scope.readingProgress,
            syncAnnotations = scope.annotations,
            syncCategories = scope.categories,
            syncHistory = scope.readingHistory,
            syncSettings = scope.settings,
            syncBookFiles = false,
            syncBookFilesWifiOnly = false
        )
        return json.encodeToString(SyncMetadata.serializer(), buildSnapshotMetadata(settings))
    }

    fun parseSnapshotSummary(content: String): BackupSnapshotSummary {
        val metadata = json.decodeFromString(SyncMetadata.serializer(), content)
        return BackupSnapshotSummary(
            version = metadata.version,
            deviceName = metadata.deviceName,
            exportTime = metadata.updatedAt,
            progressCount = metadata.progress?.size ?: 0,
            bookmarkCount = metadata.annotations?.bookmarks?.size ?: 0,
            highlightCount = metadata.annotations?.highlights?.size ?: 0,
            categoryCount = metadata.categories?.categories?.size ?: 0,
            historyCount = metadata.history?.size ?: 0,
            hasSettings = metadata.settings != null
        )
    }

    suspend fun restoreLocalSnapshot(content: String, scope: DataScopeOptions) {
        val metadata = try {
            json.decodeFromString(SyncMetadata.serializer(), content)
        } catch (e: Exception) {
            Log.e(TAG, "Local snapshot deserialization failed", e)
            throw IllegalArgumentException("Invalid backup format", e)
        }

        val booksByHash = bookRepository.getAllBooks().first().mapNotNull { book ->
            val hash = book.fileHash?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            hash to book
        }.toMap()

        if (scope.readingProgress && !metadata.progress.isNullOrEmpty()) {
            mergeProgress(metadata.progress, booksByHash)
        }
        if (scope.annotations && metadata.annotations != null) {
            mergeAnnotations(metadata.annotations, booksByHash)
        }
        if (scope.categories && metadata.categories != null) {
            mergeCategories(metadata.categories, booksByHash)
        }
        if (scope.readingHistory && !metadata.history.isNullOrEmpty()) {
            mergeHistory(metadata.history, booksByHash)
        }
        if (scope.settings && metadata.settings != null) {
            mergeSettings(metadata.settings)
        }
    }

    suspend fun mergeRemoteSnapshotToLocal(content: String, gateway: RemoteBinaryGateway) {
        val settings = syncSettingsStore.settingsFlow.first()
        val metadata = try {
            json.decodeFromString(SyncMetadata.serializer(), content)
        } catch (e: Exception) {
            Log.e(TAG, "Remote snapshot deserialization failed", e)
            throw RemoteBodyException("Remote snapshot deserialization failed", e)
        }

        val manifests = metadata.booksManifest
        if (settings.syncBookFiles && !manifests.isNullOrEmpty()) {
            assetSynchronizer.mergeRemoteBooks(manifests, gateway, settings)
        }

        val booksByHash = bookRepository.getAllBooks().first().mapNotNull { book ->
            val hash = book.fileHash?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            hash to book
        }.toMap()

        if (settings.syncReadingProgress && !metadata.progress.isNullOrEmpty()) {
            mergeProgress(metadata.progress, booksByHash)
        }
        if (settings.syncAnnotations && metadata.annotations != null) {
            mergeAnnotations(metadata.annotations, booksByHash)
        }
        if (settings.syncCategories && metadata.categories != null) {
            mergeCategories(metadata.categories, booksByHash)
        }
        if (settings.syncHistory && !metadata.history.isNullOrEmpty()) {
            mergeHistory(metadata.history, booksByHash)
        }
        if (settings.syncSettings) {
            mergeSettings(metadata.settings)
        }
    }

    private suspend fun buildSnapshotMetadata(settings: SyncSettings): SyncMetadata {
        val booksWithHash = bookRepository.getAllBooks().first().mapNotNull { book ->
            val hash = book.fileHash?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            book to hash
        }
        val bookIdToHash = booksWithHash.associate { (book, hash) -> book.id to hash }

        val progressRecords = if (settings.syncReadingProgress) {
            val progressMap = bookRepository.getAllProgress().first()
            booksWithHash.map { (book, hash) ->
                val progress = progressMap[book.id]
                SyncProgressRecord(
                    fileHash = hash,
                    resumeChapterIndex = progress?.resumeChapterIndex ?: 0,
                    resumeCharOffset = progress?.resumeCharOffset ?: 0,
                    resumeChapterProgress = progress?.resumeChapterProgress ?: 0f,
                    resumeProgressPercent = progress?.resumeProgressPercent ?: 0f,
                    readChapterIndex = progress?.readChapterIndex ?: 0,
                    readCharOffset = progress?.readCharOffset ?: 0,
                    readChapterProgress = progress?.readChapterProgress ?: 0f,
                    readProgressPercent = progress?.readProgressPercent ?: 0f,
                    lastReadTime = maxOf(book.lastReadAt, progress?.updatedAt ?: 0L)
                )
            }
        } else null

        val annotationsRecord = if (settings.syncAnnotations) {
            val bookmarks = annotationRepository.getAllBookmarks().mapNotNull { bookmark ->
                val hash = bookIdToHash[bookmark.bookId] ?: return@mapNotNull null
                SyncBookmarkItem(
                    fileHash = hash,
                    chapterIndex = bookmark.chapterIndex,
                    charOffset = bookmark.charOffset,
                    title = bookmark.title,
                    snippet = bookmark.snippet,
                    createdAt = bookmark.createdAt
                )
            }
            val highlights = annotationRepository.getAllHighlights().mapNotNull { highlight ->
                val hash = bookIdToHash[highlight.bookId] ?: return@mapNotNull null
                SyncHighlightItem(
                    fileHash = hash,
                    chapterIndex = highlight.chapterIndex,
                    startCharOffset = highlight.startCharOffset,
                    endCharOffset = highlight.endCharOffset,
                    selectedText = highlight.selectedText,
                    note = highlight.note,
                    colorHex = highlight.colorHex,
                    createdAt = highlight.createdAt
                )
            }
            SyncAnnotationsRecord(bookmarks = bookmarks, highlights = highlights)
        } else null

        val categoriesRecord = if (settings.syncCategories) {
            val bookshelfSettings = bookshelfSettingsStore.settingsFlow.first()
            val databaseCategories = categoryRepository.getAllCategories().first()
            val categoryNamesById = databaseCategories.associate { it.id to it.name }
            val categoryNames = (bookshelfSettings.customCategories + databaseCategories.map { it.name })
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
            val bindings = categoryRepository.getAllCategoryBindings().mapNotNull { binding ->
                val categoryName = categoryNamesById[binding.categoryId] ?: return@mapNotNull null
                val hash = bookIdToHash[binding.bookId] ?: return@mapNotNull null
                SyncCategoryBinding(categoryName = categoryName, fileHash = hash)
            }
            SyncCategoriesRecord(categories = categoryNames, bookBindings = bindings)
        } else null

        val historyRecords = if (settings.syncHistory) {
            bookRepository.getAllReadingSessions().mapNotNull { session ->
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
            SyncAppSettingsRecord(
                updatedAt = System.currentTimeMillis(),
                appearanceSettings = appearanceSettingsStore.settingsFlow.first(),
                readingSettings = readingSettingsStore.settingsFlow.first(),
                bookshelfSettings = bookshelfSettingsStore.settingsFlow.first(),
                bookManagementSettings = bookManagementSettingsStore.settingsFlow.first().copy(
                    scanDirectories = emptyList(),
                    excludedDirectories = emptyList()
                )
            )
        } else null

        val booksManifest = if (settings.syncBookFiles) {
            booksWithHash.map { (book, hash) ->
                val hasCover = !book.coverPath.isNullOrBlank() &&
                    File(context.filesDir, book.coverPath).exists()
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
                    remoteFileName = remoteBookFileName(book.title, hash, book.format),
                    remoteCoverName = if (hasCover) remoteCoverFileName(hash) else null
                )
            }
        } else null

        return SyncMetadata(
            version = CURRENT_SYNC_VERSION,
            deviceId = android.os.Build.MODEL,
            deviceName = android.os.Build.PRODUCT,
            updatedAt = System.currentTimeMillis(),
            progress = progressRecords,
            annotations = annotationsRecord,
            categories = categoriesRecord,
            history = historyRecords,
            settings = appSettingsRecord,
            booksManifest = booksManifest
        )
    }

    private suspend fun mergeProgress(
        records: List<SyncProgressRecord>,
        booksByHash: Map<String, Book>
    ) {
        val progressMap = bookRepository.getAllProgress().first()
        for (record in records) {
            val localBook = booksByHash[record.fileHash] ?: continue
            val localProgress = progressMap[localBook.id]
            val localLastRead = maxOf(localBook.lastReadAt, localProgress?.updatedAt ?: 0L)
            if (record.lastReadTime <= localLastRead && localProgress != null) continue

            val useRemoteReadPosition = record.readChapterIndex > (localProgress?.readChapterIndex ?: 0) ||
                (record.readChapterIndex == (localProgress?.readChapterIndex ?: 0) &&
                    record.readChapterProgress >= (localProgress?.readChapterProgress ?: 0f))
            bookRepository.saveProgress(
                ReadingProgress(
                    bookId = localBook.id,
                    resumeChapterIndex = record.resumeChapterIndex,
                    resumeCharOffset = record.resumeCharOffset,
                    resumeChapterProgress = record.resumeChapterProgress,
                    resumeProgressPercent = record.resumeProgressPercent,
                    readChapterIndex = if (useRemoteReadPosition) record.readChapterIndex else localProgress?.readChapterIndex ?: 0,
                    readCharOffset = if (useRemoteReadPosition) record.readCharOffset else localProgress?.readCharOffset ?: 0,
                    readChapterProgress = if (useRemoteReadPosition) record.readChapterProgress else localProgress?.readChapterProgress ?: 0f,
                    readProgressPercent = maxOf(
                        localProgress?.readProgressPercent ?: 0f,
                        record.readProgressPercent,
                        record.resumeProgressPercent
                    ),
                    updatedAt = record.lastReadTime
                ),
                force = true
            )
            if (record.lastReadTime > localBook.lastReadAt) {
                bookRepository.updateLastRead(localBook.id, record.lastReadTime)
            }
        }
    }

    private suspend fun mergeAnnotations(
        annotations: SyncAnnotationsRecord,
        booksByHash: Map<String, Book>
    ) {
        if (annotations.bookmarks.isNotEmpty()) {
            val existingKeys = annotationRepository.getAllBookmarks().map {
                BookmarkKey(it.bookId, it.chapterIndex, it.charOffset)
            }.toSet()
            val newBookmarks = annotations.bookmarks.mapNotNull { item ->
                val book = booksByHash[item.fileHash] ?: return@mapNotNull null
                if (BookmarkKey(book.id, item.chapterIndex, item.charOffset) in existingKeys) {
                    return@mapNotNull null
                }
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

        if (annotations.highlights.isNotEmpty()) {
            val existingKeys = annotationRepository.getAllHighlights().map {
                HighlightKey(it.bookId, it.chapterIndex, it.startCharOffset, it.endCharOffset)
            }.toSet()
            val newHighlights = annotations.highlights.mapNotNull { item ->
                val book = booksByHash[item.fileHash] ?: return@mapNotNull null
                val key = HighlightKey(book.id, item.chapterIndex, item.startCharOffset, item.endCharOffset)
                if (key in existingKeys) return@mapNotNull null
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

    private suspend fun mergeCategories(
        categories: SyncCategoriesRecord,
        booksByHash: Map<String, Book>
    ) {
        val localCategories = bookshelfSettingsStore.settingsFlow.first().customCategories
        val mergedCategories = (localCategories + categories.categories)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (mergedCategories != localCategories) {
            bookshelfSettingsStore.setCustomCategories(mergedCategories)
        }
        categoryRepository.syncCategoriesFromDataStore(mergedCategories)

        val categoriesByName = categoryRepository.getAllCategories().first().associateBy { it.name }
        for (binding in categories.bookBindings) {
            val book = booksByHash[binding.fileHash] ?: continue
            val category = categoriesByName[binding.categoryName] ?: continue
            categoryRepository.addBookToCategory(book.id, category.id)
        }
    }

    private suspend fun mergeHistory(
        history: List<SyncHistoryRecord>,
        booksByHash: Map<String, Book>
    ) {
        val existingKeys = bookRepository.getAllReadingSessions().map { it.bookId to it.startedAt }.toSet()
        val newSessions = history.mapNotNull { record ->
            val book = booksByHash[record.fileHash] ?: return@mapNotNull null
            if ((book.id to record.startedAt) in existingKeys) return@mapNotNull null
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

    private suspend fun mergeSettings(settings: SyncAppSettingsRecord?) {
        settings ?: return
        settings.appearanceSettings?.let { appearanceSettingsStore.updateSettings(it) }
        settings.readingSettings?.let { readingSettingsStore.updateSettings(it) }
        settings.bookshelfSettings?.let {
            bookshelfSettingsStore.updateSettings(settings = it, overwriteCustomCategories = false)
        }
        settings.bookManagementSettings?.let { bookManagementSettingsStore.updatePortableSettings(it) }
    }

    private companion object {
        const val TAG = "SyncCoordinator"
    }
}
