package com.dollchestra.aperire.data.remote.sync

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import com.dollchestra.aperire.data.db.AppDatabase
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
import com.dollchestra.aperire.domain.book.CoverProbeState
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.library.ReadingSession
import com.dollchestra.aperire.domain.system.BackupSnapshotSummary
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.domain.system.SyncSettings
import kotlinx.coroutines.CancellationException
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

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun buildSnapshotPayload(useAutoSyncScope: Boolean = false): String {
        val rawSettings = syncSettingsStore.settingsFlow.first()
        val settings = if (useAutoSyncScope) rawSettings.withAutoSyncScope() else rawSettings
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

        val booksByHash = bookRepository.getAllBooksIncludingRemovedSnapshot().mapNotNull { book ->
            val hash = book.fileHash?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            hash to book
        }.toMap()

        val db = AppDatabase.getInstance(context)
        db.withTransaction {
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
        }
        if (scope.settings && metadata.settings != null) {
            mergeSettings(metadata.settings)
        }
    }

    fun extractManifestBookHashes(content: String): Set<String>? {
        val metadata = try {
            json.decodeFromString(SyncMetadata.serializer(), content)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "Remote snapshot deserialization failed during manifest extraction", e)
            return null
        }
        return metadata.booksManifest
            ?.mapNotNull { it.fileHash.takeIf(String::isNotBlank) }
            ?.toSet()
            .orEmpty()
    }

    suspend fun mergeRemoteSnapshotToLocal(
        content: String,
        gateway: RemoteBinaryGateway,
        useAutoSyncScope: Boolean = false
    ) {
        val rawSettings = syncSettingsStore.settingsFlow.first()
        val settings = if (useAutoSyncScope) rawSettings.withAutoSyncScope() else rawSettings
        val metadata = try {
            json.decodeFromString(SyncMetadata.serializer(), content)
        } catch (e: Exception) {
            Log.e(TAG, "Remote snapshot deserialization failed", e)
            throw RemoteBodyException("Remote snapshot deserialization failed", e)
        }

        val manifests = metadata.booksManifest
        if (manifests != null) {
            if (settings.syncBookFiles) {
                assetSynchronizer.mergeRemoteBooks(manifests, gateway, settings)
            } else {
                assetSynchronizer.recordDeferredRemoteBooks(manifests)
            }
        }

        val booksByHash = bookRepository.getAllBooksIncludingRemovedSnapshot().mapNotNull { book ->
            val hash = book.fileHash?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            hash to book
        }.toMap()

        val db = AppDatabase.getInstance(context)
        db.withTransaction {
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
        }
        if (settings.syncSettings) {
            mergeSettings(metadata.settings)
        }
    }

    private suspend fun buildSnapshotMetadata(settings: SyncSettings): SyncMetadata {
        val booksWithHash = bookRepository.getAllBooksIncludingRemovedSnapshot().mapNotNull { book ->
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
            SyncAnnotationsRecord(bookmarks = bookmarks)
        } else null

        val categoriesRecord = if (settings.syncCategories) {
            val databaseCategories = categoryRepository.getAllCategories().first()
            val categoryNamesById = databaseCategories.associate { it.id to it.name }
            val categoryNames = databaseCategories.map { it.name }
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
                val hasCover = book.coverProbeState != CoverProbeState.MISSING &&
                    book.coverPath != null &&
                    File(context.filesDir, book.coverPath).let { it.isFile && it.length() > 0L }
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
        val progressesToSave = mutableListOf<ReadingProgress>()
        val lastReadsToUpdate = mutableMapOf<Long, Long>()

        for (record in records) {
            val localBook = booksByHash[record.fileHash] ?: continue
            val localProgress = progressMap[localBook.id]
            val localLastRead = maxOf(localBook.lastReadAt, localProgress?.updatedAt ?: 0L)

            // 跨设备壁钟可能存在数秒至数十秒漂移：若远端时间戳仅略超前（<= 60s）但进度明显落后，拒绝覆写本地最新续读位置
            val timeDelta = record.lastReadTime - localLastRead
            val localAnchorPercent = localProgress?.resumeProgressPercent ?: 0f
            val isWithinClockDriftWindow = localProgress != null &&
                timeDelta in 1L..CLOCK_DRIFT_WINDOW_MS
            val isRemoteSignificantlyBehind = localProgress != null &&
                (localAnchorPercent - record.resumeProgressPercent) >= SIGNIFICANT_PROGRESS_LAG_THRESHOLD
            val shouldOverwriteResume = localProgress == null ||
                (record.lastReadTime > localLastRead && !(isWithinClockDriftWindow && isRemoteSignificantlyBehind))

            val useRemoteReadPosition = localProgress == null ||
                record.readChapterIndex > localProgress.readChapterIndex ||
                (record.readChapterIndex == localProgress.readChapterIndex &&
                    (record.readChapterProgress > localProgress.readChapterProgress ||
                        (record.readChapterProgress == localProgress.readChapterProgress &&
                            record.readCharOffset > localProgress.readCharOffset)))
            val localReadPercent = localProgress?.readProgressPercent ?: 0f
            val mergedReadPercent = if (shouldOverwriteResume) {
                maxOf(localReadPercent, record.readProgressPercent, record.resumeProgressPercent)
            } else {
                maxOf(localReadPercent, record.readProgressPercent)
            }
            val shouldAdvanceReadOnly = localProgress != null &&
                (useRemoteReadPosition || mergedReadPercent > localReadPercent)

            if (!shouldOverwriteResume && !shouldAdvanceReadOnly) continue

            progressesToSave.add(
                ReadingProgress(
                    bookId = localBook.id,
                    resumeChapterIndex = if (shouldOverwriteResume) record.resumeChapterIndex else localProgress.resumeChapterIndex,
                    resumeCharOffset = if (shouldOverwriteResume) record.resumeCharOffset else localProgress.resumeCharOffset,
                    resumeChapterProgress = if (shouldOverwriteResume) record.resumeChapterProgress else localProgress.resumeChapterProgress,
                    resumeProgressPercent = if (shouldOverwriteResume) record.resumeProgressPercent else localProgress.resumeProgressPercent,
                    readChapterIndex = if (useRemoteReadPosition) record.readChapterIndex else localProgress.readChapterIndex,
                    readCharOffset = if (useRemoteReadPosition) record.readCharOffset else localProgress.readCharOffset,
                    readChapterProgress = if (useRemoteReadPosition) record.readChapterProgress else localProgress.readChapterProgress,
                    readProgressPercent = mergedReadPercent,
                    updatedAt = if (shouldOverwriteResume) record.lastReadTime else localProgress.updatedAt
                )
            )
            if (shouldOverwriteResume && record.lastReadTime > localBook.lastReadAt) {
                lastReadsToUpdate[localBook.id] = record.lastReadTime
            }
        }
        bookRepository.saveProgressBatch(progressesToSave, lastReadsToUpdate)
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
    }

    private suspend fun mergeCategories(
        categories: SyncCategoriesRecord,
        booksByHash: Map<String, Book>
    ) {
        categoryRepository.mergeCategoriesFromSync(categories.categories)

        val categoriesByName = categoryRepository.getAllCategories().first().associateBy { it.name }
        val bindings = mutableListOf<com.dollchestra.aperire.domain.library.BookCategoryBinding>()
        for (binding in categories.bookBindings) {
            val book = booksByHash[binding.fileHash] ?: continue
            val sanitizedName = binding.categoryName.replace("\n", "").replace("\r", "").trim()
            val category = categoriesByName[sanitizedName] ?: continue
            bindings.add(com.dollchestra.aperire.domain.library.BookCategoryBinding(book.id, category.id))
        }
        categoryRepository.addBookCategoryBindings(bindings)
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
        settings.bookshelfSettings?.let { bookshelfSettingsStore.updateSettings(it) }
        settings.bookManagementSettings?.let { bookManagementSettingsStore.updatePortableSettings(it) }
    }

    private companion object {
        const val TAG = "SyncCoordinator"
        const val CLOCK_DRIFT_WINDOW_MS = 60_000L
        const val SIGNIFICANT_PROGRESS_LAG_THRESHOLD = 0.05f
    }
}
