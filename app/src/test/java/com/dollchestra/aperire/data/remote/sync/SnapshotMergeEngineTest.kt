package com.dollchestra.aperire.data.remote.sync

import android.content.Context
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookEntity
import com.dollchestra.aperire.data.db.BookFingerprintEntity
import com.dollchestra.aperire.data.db.BookSourceEntity
import com.dollchestra.aperire.data.preferences.AppearanceSettingsStore
import com.dollchestra.aperire.data.preferences.BookManagementSettingsStore
import com.dollchestra.aperire.data.preferences.BookshelfSettingsStore
import com.dollchestra.aperire.data.preferences.ReadingSettingsStore
import com.dollchestra.aperire.data.preferences.SyncSettingsStore
import com.dollchestra.aperire.data.repository.AnnotationRepository
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.CategoryRepository
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.BookSourceOrigin
import com.dollchestra.aperire.domain.book.ShelfState
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SnapshotMergeEngineTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var bookRepository: BookRepository
    private lateinit var categoryRepository: CategoryRepository
    private lateinit var annotationRepository: AnnotationRepository

    private val syncJson = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        database = AppDatabase.getInstance(context)
        runBlocking(Dispatchers.IO) {
            database.clearAllTables()
        }
        File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).deleteRecursively()
        File(context.filesDir, BookStorageHelper.COVERS_DIR).deleteRecursively()

        bookRepository = BookRepository(context)
        categoryRepository = CategoryRepository(context)
        annotationRepository = AnnotationRepository(context)
    }

    @After
    fun tearDown() {
        runBlocking(Dispatchers.IO) {
            database.clearAllTables()
        }
        File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).deleteRecursively()
        File(context.filesDir, BookStorageHelper.COVERS_DIR).deleteRecursively()
    }

    @Test
    fun mergeRemoteSnapshotJson_crossDeviceTwinMergeConvergesToCanonicalBookUuid() = runBlocking {
        val sharedHash = "twin1234567890abcdef1234567890ab"
        val dao = database.bookDao()
        val localBookId = dao.insertBook(
            BookEntity(
                bookUuid = "uuid-device-b",
                shelfState = ShelfState.ON_SHELF,
                shelfStateUpdatedAt = 5_000L,
                title = "银河系漫游指南",
                createdAt = 5_000L,
                lastReadAt = 6_000L
            )
        )
        dao.upsertSource(
            BookSourceEntity(
                bookId = localBookId,
                originType = BookSourceOrigin.LOCAL_SANDBOX,
                localFileUri = "/sandbox/hitchhiker.epub",
                originalFileName = "hitchhiker.epub",
                fileHash = sharedHash,
                fileSize = 102_400L,
                format = "epub"
            )
        )
        dao.upsertFingerprint(
            BookFingerprintEntity(
                bookId = localBookId,
                fileHash = sharedHash,
                fileSize = 102_400L,
                format = "epub",
                recordedAt = 5_000L
            )
        )

        val remotePayload = SnapshotPayload(
            schemaVersion = SNAPSHOT_SCHEMA_VERSION,
            updatedAt = 9_000L,
            books = listOf(
                SnapshotBookRecord(
                    bookUuid = "uuid-device-a",
                    shelfState = ShelfState.ON_SHELF,
                    shelfStateUpdatedAt = 2_000L,
                    title = "银河系漫游指南",
                    author = "道格拉斯·亚当斯",
                    metadataUpdatedAt = 8_000L,
                    createdAt = 2_000L,
                    lastReadAt = 9_000L,
                    fingerprints = listOf(
                        SnapshotFingerprint(
                            fileHash = sharedHash,
                            fileSize = 102_400L,
                            format = "epub",
                            recordedAt = 2_000L
                        )
                    )
                )
            ),
            bookmarks = listOf(
                SnapshotBookmarkRecord(
                    bookmarkUuid = "bm-twin-1",
                    bookUuid = "uuid-device-a",
                    chapterIndex = 4,
                    charOffset = 42,
                    chapterTitle = "第四章",
                    title = "生命宇宙以及任何事情的终极答案",
                    createdAt = 8_500L
                )
            ),
            history = listOf(
                SnapshotHistoryRecord(
                    bookUuid = "uuid-device-a",
                    startedAt = 8_000L,
                    endedAt = 9_000L,
                    startChapterIndex = 2,
                    endChapterIndex = 4,
                    startChapterTitle = "第二章",
                    endChapterTitle = "第四章"
                )
            )
        )

        createCoordinator().mergeRemoteSnapshotJson(
            syncJson.encodeToString(SnapshotPayload.serializer(), remotePayload)
        )

        val allBooks = bookRepository.getAllBooksIncludingArchivedSnapshot()
        assertEquals(1, allBooks.size)
        val converged = allBooks.single()
        assertEquals(localBookId, converged.id)
        assertEquals("uuid-device-a", converged.bookUuid)
        assertEquals("道格拉斯·亚当斯", converged.author)
        assertEquals(9_000L, converged.lastReadAt)

        val bookmarks = annotationRepository.getAllBookmarks()
        assertEquals(1, bookmarks.size)
        assertEquals(localBookId, bookmarks.single().bookId)
        assertEquals("第四章", bookmarks.single().chapterTitle)

        val sessions = bookRepository.getAllReadingSessions()
        assertEquals(1, sessions.size)
        assertEquals(localBookId, sessions.single().bookId)
    }

    @Test
    fun mergeRemoteSnapshotJson_tombstonePreventsPurgedBookResurrectionAndDeletesStaleLocalBook() = runBlocking {
        val now = System.currentTimeMillis()
        val olderActivity = now - 60_000L
        val dao = database.bookDao()

        val localPurgedId = dao.insertBook(
            BookEntity(
                bookUuid = "purged-local-uuid",
                title = "已彻底销毁的书",
                createdAt = olderActivity,
                metadataUpdatedAt = olderActivity,
                shelfStateUpdatedAt = olderActivity,
                lastReadAt = olderActivity
            )
        )
        bookRepository.purgeBook(localPurgedId)
        assertTrue(bookRepository.getAllBooksIncludingArchivedSnapshot().isEmpty())

        val resurrectionAttempt = SnapshotPayload(
            schemaVersion = SNAPSHOT_SCHEMA_VERSION,
            updatedAt = olderActivity,
            books = listOf(
                SnapshotBookRecord(
                    bookUuid = "purged-local-uuid",
                    title = "试图复活的书",
                    createdAt = olderActivity,
                    metadataUpdatedAt = olderActivity,
                    shelfStateUpdatedAt = olderActivity,
                    lastReadAt = olderActivity
                )
            ),
            history = listOf(
                SnapshotHistoryRecord(
                    bookUuid = "purged-local-uuid",
                    startedAt = olderActivity - 1_000L,
                    endedAt = olderActivity,
                    startChapterIndex = 0,
                    endChapterIndex = 1
                )
            ),
            bookmarks = listOf(
                SnapshotBookmarkRecord(
                    bookmarkUuid = "bm-ghost-1",
                    bookUuid = "purged-local-uuid",
                    chapterIndex = 0,
                    charOffset = 1,
                    title = "幽灵书签"
                )
            )
        )
        val mergeResurrection = createCoordinator().mergeRemoteSnapshotJson(
            syncJson.encodeToString(SnapshotPayload.serializer(), resurrectionAttempt)
        )
        assertEquals(0, mergeResurrection.restoredBookCount)
        assertEquals(0, mergeResurrection.restoredHistoryCount)
        assertEquals(0, mergeResurrection.restoredBookmarkCount)
        assertTrue(bookRepository.getAllBooksIncludingArchivedSnapshot().isEmpty())

        dao.insertBook(
            BookEntity(
                bookUuid = "purged-remote-uuid",
                title = "远端已清除的书",
                createdAt = olderActivity,
                metadataUpdatedAt = olderActivity,
                shelfStateUpdatedAt = olderActivity,
                lastReadAt = olderActivity
            )
        )
        val remoteTombstonePayload = SnapshotPayload(
            schemaVersion = SNAPSHOT_SCHEMA_VERSION,
            updatedAt = now,
            tombstones = listOf(
                SnapshotTombstone(
                    bookUuid = "purged-remote-uuid",
                    purgedAt = now - 1_000L
                )
            )
        )
        val mergeRemotePurge = createCoordinator().mergeRemoteSnapshotJson(
            syncJson.encodeToString(SnapshotPayload.serializer(), remoteTombstonePayload)
        )
        assertEquals(1, mergeRemotePurge.purgedBookCount)
        assertTrue(bookRepository.getAllBooksIncludingArchivedSnapshot().isEmpty())
        assertTrue(
            bookRepository.getAllTombstones().any { it.bookUuid == "purged-remote-uuid" }
        )
    }

    private fun createCoordinator() = SyncCoordinator(
        context = context,
        bookRepository = bookRepository,
        categoryRepository = categoryRepository,
        annotationRepository = annotationRepository,
        syncSettingsStore = SyncSettingsStore(context),
        appearanceSettingsStore = AppearanceSettingsStore(context),
        readingSettingsStore = ReadingSettingsStore(context),
        bookshelfSettingsStore = BookshelfSettingsStore(context),
        bookManagementSettingsStore = BookManagementSettingsStore(context)
    )
}
