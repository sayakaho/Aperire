package com.dollchestra.aperire.data.remote.sync

import android.content.Context
import android.content.ContextWrapper
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookEntity
import com.dollchestra.aperire.data.preferences.AppearanceSettingsStore
import com.dollchestra.aperire.data.preferences.BookManagementSettingsStore
import com.dollchestra.aperire.data.preferences.BookshelfSettingsStore
import com.dollchestra.aperire.data.preferences.FakeAndroidKeyStoreProvider
import com.dollchestra.aperire.data.preferences.GoogleAccountStore
import com.dollchestra.aperire.data.preferences.ReadingSettingsStore
import com.dollchestra.aperire.data.preferences.ShadowKeyGenParameterSpec
import com.dollchestra.aperire.data.preferences.ShadowKeyGenParameterSpecBuilder
import com.dollchestra.aperire.data.preferences.SyncSettingsStore
import com.dollchestra.aperire.data.preferences.WebDavConfigStore
import com.dollchestra.aperire.data.remote.RemoteAuthException
import com.dollchestra.aperire.data.remote.RemoteBinaryGateway
import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.remote.google.GoogleAuthManager
import com.dollchestra.aperire.data.remote.google.GoogleDriveClient
import com.dollchestra.aperire.data.remote.google.GoogleDriveGateway
import com.dollchestra.aperire.data.remote.webdav.WebDavClient
import com.dollchestra.aperire.data.repository.AnnotationRepository
import com.dollchestra.aperire.data.repository.BookLibraryService
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.CategoryRepository
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import com.dollchestra.aperire.domain.system.SyncSettings
import com.dollchestra.aperire.domain.system.WebDavConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.security.Security
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [ShadowKeyGenParameterSpec::class, ShadowKeyGenParameterSpecBuilder::class])
class RemoteSyncCoordinationTest {

    companion object {
        @BeforeClass
        @JvmStatic
        fun setUpSecurityProvider() {
            if (Security.getProvider("AndroidKeyStore") == null) {
                Security.addProvider(FakeAndroidKeyStoreProvider())
            }
        }
    }

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var bookRepository: BookRepository
    private lateinit var categoryRepository: CategoryRepository
    private lateinit var annotationRepository: AnnotationRepository
    private lateinit var bookLibraryService: BookLibraryService
    private lateinit var syncSettingsStore: SyncSettingsStore
    private lateinit var appearanceSettingsStore: AppearanceSettingsStore
    private lateinit var readingSettingsStore: ReadingSettingsStore
    private lateinit var bookshelfSettingsStore: BookshelfSettingsStore
    private lateinit var bookManagementSettingsStore: BookManagementSettingsStore
    private lateinit var googleAccountStore: GoogleAccountStore
    private lateinit var webDavConfigStore: WebDavConfigStore
    private lateinit var tempDir: File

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
        tempDir = Files.createTempDirectory("remote-sync-test").toFile()

        bookRepository = BookRepository(context)
        categoryRepository = CategoryRepository(context)
        annotationRepository = AnnotationRepository(context)
        bookLibraryService = BookLibraryService(
            context = context,
            categoryRepository = categoryRepository,
            bookRepository = bookRepository
        )
        syncSettingsStore = SyncSettingsStore(context)
        appearanceSettingsStore = AppearanceSettingsStore(context)
        readingSettingsStore = ReadingSettingsStore(context)
        bookshelfSettingsStore = BookshelfSettingsStore(context)
        bookManagementSettingsStore = BookManagementSettingsStore(context)
        googleAccountStore = GoogleAccountStore(context)
        webDavConfigStore = WebDavConfigStore(context)

        runBlocking {
            syncSettingsStore.updateSettings(SyncSettings.DEFAULT)
            googleAccountStore.clearProfile()
            webDavConfigStore.clearConfig()
        }
    }

    @After
    fun tearDown() {
        runBlocking(Dispatchers.IO) {
            syncSettingsStore.updateSettings(SyncSettings.DEFAULT)
            googleAccountStore.clearProfile()
            webDavConfigStore.clearConfig()
            database.clearAllTables()
        }
        File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).deleteRecursively()
        File(context.filesDir, BookStorageHelper.COVERS_DIR).deleteRecursively()
        tempDir.deleteRecursively()
    }

    @Test
    fun googleDriveClient_listFileNames_paginatesAcrossNextPageTokenAndHandlesJsonNull() = runBlocking {
        val observedRequests = mutableListOf<Request>()
        val client = GoogleDriveClient(okHttpClient { request ->
            observedRequests.add(request)
            val pageToken = request.url.queryParameter("pageToken")
            val payload = when (pageToken) {
                null -> JSONObject().apply {
                    put("nextPageToken", "page-2")
                    put("files", JSONArray().apply {
                        put(JSONObject().put("id", "1").put("name", "book_a.epub"))
                        put(JSONObject().put("id", "2").put("name", "book_b.epub"))
                    })
                }
                "page-2" -> JSONObject().apply {
                    put("nextPageToken", "page-3")
                    put("files", JSONArray().apply {
                        put(JSONObject().put("id", "3").put("name", "cover_a.jpg"))
                    })
                }
                "page-3" -> JSONObject().apply {
                    put("nextPageToken", JSONObject.NULL)
                    put("files", JSONArray().apply {
                        put(JSONObject().put("id", "4").put("name", "sync_metadata.json"))
                    })
                }
                else -> error("Unexpected pageToken: $pageToken")
            }
            jsonResponse(request, 200, payload.toString())
        })

        val result = client.listFileNames("token-123")

        assertTrue(result.isSuccess)
        assertEquals(
            setOf("book_a.epub", "book_b.epub", "cover_a.jpg", "sync_metadata.json"),
            result.getOrThrow()
        )
        assertEquals(3, observedRequests.size)
        observedRequests.forEach { req ->
            assertEquals("nextPageToken,files(id,name)", req.url.queryParameter("fields"))
            assertEquals("1000", req.url.queryParameter("pageSize"))
        }
        assertNull(observedRequests[0].url.queryParameter("pageToken"))
        assertEquals("page-2", observedRequests[1].url.queryParameter("pageToken"))
        assertEquals("page-3", observedRequests[2].url.queryParameter("pageToken"))
    }

    @Test
    fun googleDriveClient_listFileNames_failsOnDuplicatePaginationTokenAndDeletePropagatesLookupFailure() = runBlocking {
        val loopingClient = GoogleDriveClient(okHttpClient { request ->
            val payload = JSONObject().apply {
                put("nextPageToken", "stuck-token")
                put("files", JSONArray().put(JSONObject().put("id", "1").put("name", "book_a.epub")))
            }
            jsonResponse(request, 200, payload.toString())
        })

        val loopResult = loopingClient.listFileNames("token-123")
        assertTrue(loopResult.isFailure)
        assertTrue(loopResult.exceptionOrNull() is RemoteBodyException)

        val deleteCalls = AtomicInteger(0)
        val authFailureClient = GoogleDriveClient(okHttpClient { request ->
            if (request.method == "DELETE") deleteCalls.incrementAndGet()
            jsonResponse(request, 401, """{"error":"unauthorized"}""")
        })
        val authResult = authFailureClient.deleteFile("token-123", "book_a.epub")
        assertTrue(authResult.isFailure)
        assertTrue(authResult.exceptionOrNull() is RemoteAuthException)
        assertEquals(0, deleteCalls.get())

        val missingClient = GoogleDriveClient(okHttpClient { request ->
            if (request.method == "DELETE") deleteCalls.incrementAndGet()
            jsonResponse(request, 200, """{"files":[]}""")
        })
        val missingResult = missingClient.deleteFile("token-123", "book_missing.epub")
        assertTrue(missingResult.isSuccess)
        assertEquals(0, deleteCalls.get())
    }

    @Test
    fun googleDriveGateway_uploadAndDeleteSynchronouslyMaintainCachedFileNames() = runBlocking {
        val listCalls = AtomicInteger(0)
        val serverFiles = linkedMapOf("f1" to "book_alpha.epub", "f2" to "cover_alpha.jpg")
        val nextId = AtomicInteger(3)

        val client = GoogleDriveClient(okHttpClient { request ->
            val path = request.url.encodedPath
            when {
                request.method == "GET" && path == "/drive/v3/files" -> {
                    val query = request.url.queryParameter("q")
                    if (query == null) {
                        listCalls.incrementAndGet()
                        val files = JSONArray()
                        serverFiles.forEach { (id, name) ->
                            files.put(JSONObject().put("id", id).put("name", name))
                        }
                        jsonResponse(request, 200, JSONObject().put("files", files).toString())
                    } else {
                        val name = query.substringAfter("name='").substringBefore("' and")
                        val match = serverFiles.entries.firstOrNull { it.value == name }
                        val files = JSONArray()
                        if (match != null) {
                            files.put(JSONObject().put("id", match.key).put("name", match.value))
                        }
                        jsonResponse(request, 200, JSONObject().put("files", files).toString())
                    }
                }
                request.method == "POST" && path == "/upload/drive/v3/files" -> {
                    val bodyText = readRequestBody(request).toString(Charsets.UTF_8)
                    val fileName = Regex(""""name"\s*:\s*"([^"]+)"""").find(bodyText)?.groupValues?.get(1)
                        ?: error("Missing multipart name")
                    val id = "f${nextId.getAndIncrement()}"
                    serverFiles[id] = fileName
                    jsonResponse(request, 200, JSONObject().put("id", id).toString())
                }
                request.method == "DELETE" && path.startsWith("/drive/v3/files/") -> {
                    val id = path.substringAfterLast('/')
                    serverFiles.remove(id)
                    emptyResponse(request, 204)
                }
                else -> error("Unexpected request: ${request.method} ${request.url}")
            }
        })
        val gateway = GoogleDriveGateway(client, "valid-token")

        assertEquals(setOf("alpha.epub"), gateway.listBookFiles().getOrThrow())
        assertEquals(setOf("alpha.jpg"), gateway.listCoverFiles().getOrThrow())
        assertEquals(1, listCalls.get())

        val uploadBookRes = gateway.uploadBookFile("beta.epub", 4L) { ByteArrayInputStream("beta".toByteArray()) }
        assertTrue(uploadBookRes.isSuccess)
        val uploadCoverRes = gateway.uploadCoverFile("beta.jpg", 3L) { ByteArrayInputStream("img".toByteArray()) }
        assertTrue(uploadCoverRes.isSuccess)

        assertEquals(setOf("alpha.epub", "beta.epub"), gateway.listBookFiles().getOrThrow())
        assertEquals(setOf("alpha.jpg", "beta.jpg"), gateway.listCoverFiles().getOrThrow())

        val deleteRes = gateway.deleteBookFile("alpha.epub")
        assertTrue(deleteRes.isSuccess)
        assertEquals(setOf("beta.epub"), gateway.listBookFiles().getOrThrow())
        assertEquals(1, listCalls.get())
    }

    @Test
    fun webDavClient_invalidatesStaleDirectoryCacheOn409AndReopensBinaryStreamCleanly() = runBlocking {
        val server = FakeWebDavServer()
        val client = WebDavClient(okHttpClient(server::handle))
        val config = WebDavConfig(
            serverUrl = "https://dav.example.com",
            username = "homura",
            password = "secret",
            rootDirectory = "/Aperire"
        )

        assertTrue(client.uploadText(config, "books/first.txt", "hello").isSuccess)
        assertTrue("/Aperire/" in server.existingDirs)
        assertTrue("/Aperire/books/" in server.existingDirs)

        // Simulate external removal of root & child directories while verifiedDirectoryUrls remains cached
        server.existingDirs.clear()
        server.files.clear()

        val openedStreams = AtomicInteger(0)
        val closedStreams = AtomicInteger(0)
        val payload = "binary-epub-content".toByteArray()
        val uploadResult = client.uploadBinary(config, "books/second.epub", payload.size.toLong()) {
            openedStreams.incrementAndGet()
            object : ByteArrayInputStream(payload) {
                override fun close() {
                    closedStreams.incrementAndGet()
                    super.close()
                }
            }
        }

        assertTrue(uploadResult.isSuccess)
        assertEquals(2, openedStreams.get())
        assertEquals(2, closedStreams.get())
        assertTrue("/Aperire/" in server.existingDirs)
        assertTrue("/Aperire/books/" in server.existingDirs)
        assertEquals(payload.toList(), server.files["/Aperire/books/second.epub"]?.toList())

        // Simulate external removal before uploadText and nested MKCOL encountering 409 with cached parent
        server.existingDirs.clear()
        server.files.clear()
        assertTrue(client.uploadText(config, "books/nested/third.json", "{}").isSuccess)
        assertTrue("/Aperire/books/nested/" in server.existingDirs)
        assertEquals("{}".toByteArray().toList(), server.files["/Aperire/books/nested/third.json"]?.toList())

        // Simulate 404 on listFiles / downloadText / downloadBinary clearing stale directory cache
        server.existingDirs.clear()
        server.files.clear()
        assertEquals(emptyList<String>(), client.listFiles(config, "books").getOrThrow())
        assertNull(client.downloadText(config, "books/missing.json").getOrThrow())
        assertFalse(client.downloadBinary(config, "books/missing.epub", File(tempDir, "m.epub")).getOrThrow())

        val retryTextUpload = client.uploadText(config, "books/healed.json", "{}")
        assertTrue(retryTextUpload.isSuccess)
        assertTrue("/Aperire/" in server.existingDirs)
        assertTrue("/Aperire/books/" in server.existingDirs)
    }

    @Test
    fun remoteAssetSynchronizer_inFlightRefCountSurvivesOverlappingPullCompletion() = runBlocking {
        val synchronizer = createAssetSynchronizer()
        enableBinarySyncOnWifi()

        val book1Bytes = "第一章 命运的开端\n第一卷正文内容。".toByteArray()
        val book2Bytes = "第二章 新的征程\n第二卷独立正文内容。".toByteArray()
        val book1Hash = BookStorageHelper.calculateFastFingerprint(
            File(tempDir, "book1_seed.txt").apply { writeBytes(book1Bytes) }
        )
        val book2Hash = BookStorageHelper.calculateFastFingerprint(
            File(tempDir, "book2_seed.txt").apply { writeBytes(book2Bytes) }
        )
        val manifest1 = sampleManifest(title = "BookOne", hash = book1Hash)
        val manifest2 = sampleManifest(title = "BookTwo", hash = book2Hash)

        val call1DownloadEntered = CompletableDeferred<Unit>()
        val call1Release = CompletableDeferred<Unit>()
        val deletedFiles = mutableListOf<String>()
        val remoteFiles = mutableSetOf(
            manifest1.remoteFileName,
            manifest2.remoteFileName,
            "Orphan-99999999.txt"
        )

        val gateway = object : RemoteBinaryGateway {
            override suspend fun listBookFiles(): Result<Set<String>> =
                Result.success(remoteFiles.toSet())

            override suspend fun listCoverFiles(): Result<Set<String>> = Result.success(emptySet())

            override suspend fun uploadBookFile(
                fileName: String,
                contentLength: Long,
                streamProvider: () -> InputStream
            ): Result<Unit> = Result.success(Unit)

            override suspend fun uploadCoverFile(
                fileName: String,
                contentLength: Long,
                streamProvider: () -> InputStream
            ): Result<Unit> = Result.success(Unit)

            override suspend fun downloadBookFile(fileName: String, targetFile: File): Result<Boolean> {
                val bytes = when (fileName) {
                    manifest1.remoteFileName -> book1Bytes
                    manifest2.remoteFileName -> {
                        call1DownloadEntered.complete(Unit)
                        call1Release.await()
                        book2Bytes
                    }
                    else -> return Result.success(false)
                }
                targetFile.writeBytes(bytes)
                return Result.success(true)
            }

            override suspend fun downloadCoverFile(fileName: String, targetFile: File): Result<Boolean> =
                Result.success(false)

            override suspend fun deleteBookFile(fileName: String): Result<Unit> {
                deletedFiles.add(fileName)
                remoteFiles.remove(fileName)
                return Result.success(Unit)
            }
        }

        val call1 = async(Dispatchers.Default) {
            synchronizer.mergeRemoteBooks(listOf(manifest1, manifest2), gateway, SyncSettings(syncBookFiles = true, syncBookFilesWifiOnly = false))
        }
        withTimeout(5_000L) { call1DownloadEntered.await() }

        // Call 2 shares manifest1 (BookOne) and finishes before Call 1
        synchronizer.mergeRemoteBooks(listOf(manifest1), gateway, SyncSettings(syncBookFiles = true, syncBookFilesWifiOnly = false))

        // Delete local BookOne to verify Call 1's active refCount still protects BookOne while Call 1 is paused
        bookRepository.getAllBooks().first().forEach { bookRepository.deleteBook(it.id) }

        assertTrue(synchronizer.pruneOrphanBooks(gateway).isSuccess)
        assertEquals(listOf("Orphan-99999999.txt"), deletedFiles)

        call1Release.complete(Unit)
        call1.await()

        // Once Call 1 completes, book1Hash refCount drops to 0 and is evicted, so deleted BookOne is now prunable
        deletedFiles.clear()
        assertTrue(synchronizer.pruneOrphanBooks(gateway).isSuccess)
        assertEquals(listOf(manifest1.remoteFileName), deletedFiles)
    }

    @Test
    fun remoteAssetSynchronizer_protectsRemoteBooksWhenBinarySyncDisabledOrDeferredOrWifiBlocked() = runBlocking {
        val remoteBookName = "RemoteNovel-aaaaaaaa.txt"
        val deletedByDirectPrune = mutableListOf<String>()
        val gateway = FakeMemoryGateway(
            remoteBooks = mutableMapOf(remoteBookName to "第一章\n内容。".toByteArray()),
            onDelete = { deletedByDirectPrune.add(it) }
        )

        // 1a. syncBookFiles = false -> direct pruneOrphanBooks must never delete
        syncSettingsStore.updateSettings(SyncSettings(syncBookFiles = false))
        val synchronizer = createAssetSynchronizer()
        assertTrue(synchronizer.pruneOrphanBooks(gateway).isSuccess)
        assertTrue(deletedByDirectPrune.isEmpty())

        // 1b. syncBookFiles = true, wifiOnly = true, no ConnectivityManager -> must never delete
        syncSettingsStore.updateSettings(SyncSettings(syncBookFiles = true, syncBookFilesWifiOnly = true))
        val offlineSynchronizer = createAssetSynchronizer(customContext = OfflineConnectivityContext(context))
        assertTrue(offlineSynchronizer.pruneOrphanBooks(gateway).isSuccess)
        assertTrue(deletedByDirectPrune.isEmpty())

        // 2. Pulled remote manifest when binary download skipped -> deferred hash protects remote book once Wi-Fi enabled
        val deferredManifest = sampleManifest(title = "RemoteNovel", hash = "aaaaaaaaaaaaaaaa")
        synchronizer.mergeRemoteBooks(
            manifests = listOf(deferredManifest),
            gateway = gateway,
            settings = SyncSettings(syncBookFiles = false, syncBookFilesWifiOnly = false)
        )
        syncSettingsStore.updateSettings(SyncSettings(syncBookFiles = true, syncBookFilesWifiOnly = false))
        assertTrue(synchronizer.pruneOrphanBooks(gateway).isSuccess)
        assertTrue(deletedByDirectPrune.isEmpty())
    }

    @Test
    fun cloudSyncRepository_uploadProtectsRemoteManifestBooksWhileDeletingTrueOrphansAndSkippingWhenDisabled() = runBlocking {
        val server = FakeWebDavServer()
        val config = WebDavConfig(
            serverUrl = "https://dav.example.com",
            username = "madoka",
            password = "pwd",
            rootDirectory = "/Aperire"
        )
        webDavConfigStore.updateConfig(config)

        val localBookFile = File(tempDir, "local.txt").apply { writeText("local content") }
        val localHash = "bbbbbbbbbbbbbbbb"
        seedLocalBook(title = "LocalBook", hash = localHash, file = localBookFile)

        val remoteOnlyHash = "cccccccccccccccc"
        val remoteOnlyFile = remoteBookFileName("RemoteNewBook", remoteOnlyHash, "txt")
        val orphanFile = "StaleOrphan-dddddddd.txt"

        server.existingDirs.addAll(listOf("/Aperire/", "/Aperire/books/"))
        server.files["/Aperire/books/$remoteOnlyFile"] = "remote content".toByteArray()
        server.files["/Aperire/books/$orphanFile"] = "orphan".toByteArray()
        val remoteSnapshot = SyncMetadata(
            booksManifest = listOf(sampleManifest(title = "RemoteNewBook", hash = remoteOnlyHash))
        )
        server.files["/Aperire/sync_metadata.json"] =
            syncJson.encodeToString(SyncMetadata.serializer(), remoteSnapshot).toByteArray()

        val repo = createCloudSyncRepository(server)

        // When syncBookFiles = false, upload must not delete anything on remote
        syncSettingsStore.updateSettings(SyncSettings(syncBookFiles = false))
        assertTrue(repo.upload(CloudServiceType.WebDAV).isSuccess)
        assertTrue(server.files.containsKey("/Aperire/books/$remoteOnlyFile"))
        assertTrue(server.files.containsKey("/Aperire/books/$orphanFile"))

        // Restore remote manifest and enable binary sync -> secondary device upload preserves remoteOnlyFile, prunes orphanFile
        server.files["/Aperire/sync_metadata.json"] =
            syncJson.encodeToString(SyncMetadata.serializer(), remoteSnapshot).toByteArray()
        syncSettingsStore.updateSettings(SyncSettings(syncBookFiles = true, syncBookFilesWifiOnly = false))
        assertTrue(repo.upload(CloudServiceType.WebDAV).isSuccess)
        assertTrue(server.files.containsKey("/Aperire/books/$remoteOnlyFile"))
        assertFalse(server.files.containsKey("/Aperire/books/$orphanFile"))

        // Corrupt remote metadata must fail closed on orphan pruning
        server.files["/Aperire/books/$orphanFile"] = "orphan".toByteArray()
        server.files["/Aperire/sync_metadata.json"] = "{corrupted".toByteArray()
        assertTrue(repo.upload(CloudServiceType.WebDAV).isSuccess)
        assertTrue(server.files.containsKey("/Aperire/books/$orphanFile"))
    }

    @Test
    fun syncCoordinator_mergeProgress_usesResumePercentAnchorWithinClockDriftWindow() = runBlocking {
        val file = File(tempDir, "reread.txt").apply { writeText("content") }
        val hash = "eeeeeeeeeeeeeeee"
        val bookId = seedLocalBook(title = "ReReadBook", hash = hash, file = file, lastReadAt = 1_000_000L)
        bookRepository.saveProgress(
            ReadingProgress(
                bookId = bookId,
                resumeChapterIndex = 0,
                resumeCharOffset = 20,
                resumeChapterProgress = 0.2f,
                resumeProgressPercent = 0.02f,
                readChapterIndex = 45,
                readCharOffset = 500,
                readChapterProgress = 0.9f,
                readProgressPercent = 0.90f,
                updatedAt = 1_000_000L
            ),
            force = true
        )

        val coordinator = createSyncCoordinator()
        // Case A: Re-reading from chapter 1 (remote resume 0.05f > local resume 0.02f, delta = 10s <= 60s)
        val advanceRereadPayload = syncJson.encodeToString(
            SyncMetadata.serializer(),
            SyncMetadata(
                progress = listOf(
                    SyncProgressRecord(
                        fileHash = hash,
                        resumeChapterIndex = 1,
                        resumeCharOffset = 100,
                        resumeChapterProgress = 0.4f,
                        resumeProgressPercent = 0.05f,
                        readChapterIndex = 1,
                        readCharOffset = 100,
                        readChapterProgress = 0.4f,
                        readProgressPercent = 0.05f,
                        lastReadTime = 1_010_000L
                    )
                )
            )
        )
        coordinator.mergeRemoteSnapshotToLocal(advanceRereadPayload, FakeMemoryGateway())

        val afterReread = bookRepository.getProgress(bookId)!!
        assertEquals(1, afterReread.resumeChapterIndex)
        assertEquals(0.05f, afterReread.resumeProgressPercent, 0.0001f)
        assertEquals(0.90f, afterReread.readProgressPercent, 0.0001f)

        // Case B: Genuine stale remote progress (0.05f vs local 0.80f within 60s window) is still rejected
        bookRepository.saveProgress(
            ReadingProgress(
                bookId = bookId,
                resumeChapterIndex = 40,
                resumeCharOffset = 300,
                resumeChapterProgress = 0.5f,
                resumeProgressPercent = 0.80f,
                readChapterIndex = 45,
                readCharOffset = 500,
                readChapterProgress = 0.9f,
                readProgressPercent = 0.90f,
                updatedAt = 2_000_000L
            ),
            force = true
        )
        bookRepository.updateLastRead(bookId, 2_000_000L)
        val staleDriftPayload = syncJson.encodeToString(
            SyncMetadata.serializer(),
            SyncMetadata(
                progress = listOf(
                    SyncProgressRecord(
                        fileHash = hash,
                        resumeChapterIndex = 1,
                        resumeCharOffset = 10,
                        resumeChapterProgress = 0.1f,
                        resumeProgressPercent = 0.05f,
                        readChapterIndex = 1,
                        readCharOffset = 10,
                        readChapterProgress = 0.1f,
                        readProgressPercent = 0.05f,
                        lastReadTime = 2_015_000L
                    )
                )
            )
        )
        coordinator.mergeRemoteSnapshotToLocal(staleDriftPayload, FakeMemoryGateway())

        val afterDriftBlock = bookRepository.getProgress(bookId)!!
        assertEquals(40, afterDriftBlock.resumeChapterIndex)
        assertEquals(0.80f, afterDriftBlock.resumeProgressPercent, 0.0001f)
    }

    @Test
    fun cloudSyncRepository_readsCredentialsAndChannelInsideSyncMutexAndSerializesLocalRestore() = runBlocking {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val blockFirstGet = AtomicBoolean(true)

        val server = FakeWebDavServer { request ->
            if (request.method == "GET" && request.url.encodedPath.endsWith("/sync_metadata.json") && blockFirstGet.compareAndSet(true, false)) {
                entered.countDown()
                assertTrue(release.await(5, TimeUnit.SECONDS))
            }
        }
        val oldConfig = WebDavConfig(
            serverUrl = "https://dav.example.com",
            username = "user",
            password = "pwd",
            rootDirectory = "/OldVault"
        )
        val newConfig = oldConfig.copy(rootDirectory = "/NewVault")
        webDavConfigStore.updateConfig(oldConfig)
        googleAccountStore.saveProfile(
            GoogleAccountProfile(email = "user@example.com", displayName = "User", isConnected = true)
        )

        val repo = createCloudSyncRepository(server)

        // Holder acquires syncMutex via WebDAV pull
        val holderJob = async(Dispatchers.Default) {
            repo.pull(CloudServiceType.WebDAV)
        }
        assertTrue(entered.await(5, TimeUnit.SECONDS))

        // Enqueue competing operations BEFORE mutating credentials to detect any out-of-lock TOCTOU read
        val restoreCompleted = AtomicBoolean(false)
        val queuedUpload = async(Dispatchers.Default) {
            repo.upload(CloudServiceType.WebDAV)
        }
        val queuedPullActive = async(Dispatchers.Default) {
            repo.pullActive()
        }
        val queuedRestore = async(Dispatchers.Default) {
            val localBackup = syncJson.encodeToString(SyncMetadata.serializer(), SyncMetadata())
            repo.restoreLocalSnapshot(localBackup, DataScopeOptions.ALL)
            restoreCompleted.set(true)
        }

        delay(120L)
        assertFalse(restoreCompleted.get())
        assertFalse(queuedUpload.isCompleted)
        assertFalse(queuedPullActive.isCompleted)

        // Mutate credentials only after all waiters are blocked on syncMutex
        googleAccountStore.clearProfile()
        webDavConfigStore.updateConfig(newConfig)

        delay(60L)
        assertFalse(restoreCompleted.get())

        release.countDown()
        assertTrue(holderJob.await().isSuccess)
        assertTrue(queuedUpload.await().isSuccess)
        assertTrue(queuedPullActive.await().isSuccess)
        queuedRestore.await()
        assertTrue(restoreCompleted.get())

        // Verify upload wrote exclusively into /NewVault rather than stale /OldVault
        assertTrue(server.files.containsKey("/NewVault/sync_metadata.json"))
        assertFalse(server.files.containsKey("/OldVault/sync_metadata.json"))

        // pullActive returns null when all credentials are cleared
        webDavConfigStore.clearConfig()
        val skipped = repo.pullActive()
        assertTrue(skipped.isSuccess)
        assertNull(skipped.getOrNull())
    }

    private suspend fun enableBinarySyncOnWifi() {
        syncSettingsStore.updateSettings(
            SyncSettings(syncBookFiles = true, syncBookFilesWifiOnly = false)
        )
    }

    private suspend fun seedLocalBook(
        title: String,
        hash: String,
        file: File,
        lastReadAt: Long = 100L
    ): Long {
        return database.bookDao().insertBook(
            BookEntity(
                bookUuid = UUID.randomUUID().toString(),
                title = title,
                originalFileName = file.name,
                fileHash = hash,
                fileUri = file.absolutePath,
                fileSize = file.length(),
                format = "txt",
                charset = "UTF-8",
                totalChapters = 1,
                lastReadAt = lastReadAt
            )
        )
    }

    private fun sampleManifest(title: String, hash: String) = SyncBookManifestRecord(
        fileHash = hash,
        bookUuid = UUID.randomUUID().toString(),
        title = title,
        originalFileName = "$title.txt",
        format = "txt",
        fileSize = 128L,
        remoteFileName = remoteBookFileName(title, hash, "txt")
    )

    private fun createAssetSynchronizer(customContext: Context = context) = RemoteAssetSynchronizer(
        context = customContext,
        bookRepository = bookRepository,
        bookLibraryService = bookLibraryService,
        syncSettingsStore = syncSettingsStore
    )

    private fun createSyncCoordinator(
        assetSynchronizer: RemoteAssetSynchronizer = createAssetSynchronizer()
    ) = SyncCoordinator(
        context = context,
        bookRepository = bookRepository,
        categoryRepository = categoryRepository,
        annotationRepository = annotationRepository,
        syncSettingsStore = syncSettingsStore,
        appearanceSettingsStore = appearanceSettingsStore,
        readingSettingsStore = readingSettingsStore,
        bookshelfSettingsStore = bookshelfSettingsStore,
        bookManagementSettingsStore = bookManagementSettingsStore,
        assetSynchronizer = assetSynchronizer
    )

    private fun createCloudSyncRepository(server: FakeWebDavServer): CloudSyncRepository {
        val assetSynchronizer = createAssetSynchronizer()
        val syncCoordinator = createSyncCoordinator(assetSynchronizer)
        return CloudSyncRepository(
            googleAccountStore = googleAccountStore,
            webDavConfigStore = webDavConfigStore,
            syncCoordinator = syncCoordinator,
            assetSynchronizer = assetSynchronizer,
            googleAuthManager = GoogleAuthManager(context),
            googleDriveClient = GoogleDriveClient(okHttpClient { req -> jsonResponse(req, 500, "{}") }),
            webDavClient = WebDavClient(okHttpClient(server::handle))
        )
    }

    private fun okHttpClient(handler: (Request) -> Response): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain -> handler(chain.request()) })
            .build()

    private fun jsonResponse(request: Request, code: Int, body: String): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("HTTP $code")
            .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
            .build()

    private fun emptyResponse(request: Request, code: Int): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("HTTP $code")
            .body(ByteArray(0).toResponseBody(null))
            .build()

    private fun readRequestBody(request: Request): ByteArray {
        val body = request.body ?: return ByteArray(0)
        val buffer = Buffer()
        body.writeTo(buffer)
        return buffer.readByteArray()
    }

    private class OfflineConnectivityContext(base: Context) : ContextWrapper(base) {
        override fun getSystemService(name: String): Any? =
            if (name == Context.CONNECTIVITY_SERVICE) null else super.getSystemService(name)
    }

    private class FakeMemoryGateway(
        val remoteBooks: MutableMap<String, ByteArray> = mutableMapOf(),
        val onDelete: (String) -> Unit = {}
    ) : RemoteBinaryGateway {
        override suspend fun listBookFiles(): Result<Set<String>> = Result.success(remoteBooks.keys.toSet())
        override suspend fun listCoverFiles(): Result<Set<String>> = Result.success(emptySet())
        override suspend fun uploadBookFile(
            fileName: String,
            contentLength: Long,
            streamProvider: () -> InputStream
        ): Result<Unit> {
            remoteBooks[fileName] = streamProvider().use { it.readBytes() }
            return Result.success(Unit)
        }

        override suspend fun uploadCoverFile(
            fileName: String,
            contentLength: Long,
            streamProvider: () -> InputStream
        ): Result<Unit> = Result.success(Unit)

        override suspend fun downloadBookFile(fileName: String, targetFile: File): Result<Boolean> {
            val bytes = remoteBooks[fileName] ?: return Result.success(false)
            targetFile.writeBytes(bytes)
            return Result.success(true)
        }

        override suspend fun downloadCoverFile(fileName: String, targetFile: File): Result<Boolean> =
            Result.success(false)

        override suspend fun deleteBookFile(fileName: String): Result<Unit> {
            onDelete(fileName)
            remoteBooks.remove(fileName)
            return Result.success(Unit)
        }
    }

    private class FakeWebDavServer(
        private val onRequest: (Request) -> Unit = {}
    ) {
        val existingDirs = ConcurrentHashMap.newKeySet<String>()
        val files = ConcurrentHashMap<String, ByteArray>()

        fun handle(request: Request): Response {
            onRequest(request)
            val path = request.url.encodedPath
            return when (request.method) {
                "PROPFIND" -> {
                    val dirPath = if (path.endsWith("/")) path else "$path/"
                    val depth = request.header("Depth") ?: "0"
                    if (depth == "0") {
                        if (dirPath in existingDirs) {
                            xmlResponse(request, 207, """<D:multistatus xmlns:D="DAV:"/>""")
                        } else {
                            emptyResponse(request, 404)
                        }
                    } else {
                        if (dirPath !in existingDirs) {
                            emptyResponse(request, 404)
                        } else {
                            val children = files.keys
                                .filter { it.startsWith(dirPath) && !it.removePrefix(dirPath).contains('/') }
                                .joinToString("") { "<D:response><D:href>$it</D:href></D:response>" }
                            xmlResponse(
                                request,
                                207,
                                """<D:multistatus xmlns:D="DAV:"><D:response><D:href>$dirPath</D:href></D:response>$children</D:multistatus>"""
                            )
                        }
                    }
                }
                "MKCOL" -> {
                    val dirPath = if (path.endsWith("/")) path else "$path/"
                    val parent = dirPath.trimEnd('/').substringBeforeLast('/', "")
                    val parentDir = if (parent.isEmpty()) "/" else "$parent/"
                    if (parentDir != "/" && parentDir !in existingDirs) {
                        emptyResponse(request, 409)
                    } else {
                        existingDirs.add(dirPath)
                        emptyResponse(request, 201)
                    }
                }
                "PUT" -> {
                    val parent = path.substringBeforeLast('/', "")
                    val parentDir = if (parent.isEmpty()) "/" else "$parent/"
                    if (parentDir != "/" && parentDir !in existingDirs) {
                        val buffer = Buffer()
                        request.body?.writeTo(buffer)
                        emptyResponse(request, 409)
                    } else {
                        val buffer = Buffer()
                        request.body?.writeTo(buffer)
                        files[path] = buffer.readByteArray()
                        emptyResponse(request, 201)
                    }
                }
                "GET" -> {
                    val content = files[path] ?: return emptyResponse(request, 404)
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(content.toResponseBody("application/octet-stream".toMediaType()))
                        .build()
                }
                "DELETE" -> {
                    val removed = files.remove(path) != null
                    val dirPath = if (path.endsWith("/")) path else "$path/"
                    val removedDir = existingDirs.remove(dirPath)
                    if (removed || removedDir) emptyResponse(request, 204) else emptyResponse(request, 404)
                }
                else -> throw IOException("Unsupported method ${request.method}")
            }
        }

        private fun xmlResponse(request: Request, code: Int, xml: String): Response =
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("Multi-Status")
                .body(xml.toResponseBody("application/xml; charset=utf-8".toMediaType()))
                .build()

        private fun emptyResponse(request: Request, code: Int): Response =
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("HTTP $code")
                .body(ByteArray(0).toResponseBody(null))
                .build()
    }
}
