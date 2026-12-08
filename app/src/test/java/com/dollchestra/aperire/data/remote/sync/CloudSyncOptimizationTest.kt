package com.dollchestra.aperire.data.remote.sync

import android.content.Context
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
import com.dollchestra.aperire.data.remote.google.GoogleAuthManager
import com.dollchestra.aperire.data.remote.google.GoogleDriveClient
import com.dollchestra.aperire.data.remote.webdav.WebDavClient
import com.dollchestra.aperire.data.repository.AnnotationRepository
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.CategoryRepository
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.CoverProbeState
import com.dollchestra.aperire.domain.system.SyncSettings
import com.dollchestra.aperire.domain.system.WebDavConfig
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.Security
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [ShadowKeyGenParameterSpec::class, ShadowKeyGenParameterSpecBuilder::class])
class CloudSyncOptimizationTest {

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
    private lateinit var syncSettingsStore: SyncSettingsStore
    private lateinit var googleAccountStore: GoogleAccountStore
    private lateinit var webDavConfigStore: WebDavConfigStore
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        database = AppDatabase.getInstance(context)
        runBlocking(Dispatchers.IO) { database.clearAllTables() }
        File(context.filesDir, BookStorageHelper.COVERS_DIR).deleteRecursively()
        tempDir = Files.createTempDirectory("cloud-sync-opt-test").toFile()

        bookRepository = BookRepository(context)
        categoryRepository = CategoryRepository(context)
        annotationRepository = AnnotationRepository(context)
        syncSettingsStore = SyncSettingsStore(context)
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
        File(context.filesDir, BookStorageHelper.COVERS_DIR).deleteRecursively()
        tempDir.deleteRecursively()
    }

    @Test
    fun googleDriveClient_listFileIdsByName_andDirectCoverTransfer_avoidPerFileLookup() = runBlocking {
        val queryRequests = AtomicInteger(0)
        val client = GoogleDriveClient(okHttpClient { request ->
            when {
                request.method == "GET" && request.url.encodedPath == "/drive/v3/files" -> {
                    if (request.url.queryParameter("q") != null) {
                        queryRequests.incrementAndGet()
                    }
                    val payload = JSONObject().put(
                        "files",
                        JSONArray().put(JSONObject().put("id", "cover-id-1").put("name", "cover_aaaa1111bbbb2222.webp"))
                    )
                    jsonResponse(request, 200, payload.toString())
                }
                request.method == "GET" && request.url.encodedPath == "/drive/v3/files/cover-id-1" -> {
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("webp-bytes".toByteArray().toResponseBody("application/octet-stream".toMediaType()))
                        .build()
                }
                request.method == "POST" && request.url.encodedPath == "/upload/drive/v3/files" -> {
                    jsonResponse(request, 200, JSONObject().put("id", "cover-id-new").toString())
                }
                else -> error("Unexpected request: ${request.method} ${request.url}")
            }
        })

        val ids = client.listFileIdsByName("token-123").getOrThrow()
        assertEquals(mapOf("cover_aaaa1111bbbb2222.webp" to "cover-id-1"), ids)

        val target = File(tempDir, "direct.webp")
        val downloaded = client.downloadBinaryById("token-123", "cover-id-1", target).getOrThrow()
        assertTrue(downloaded)
        assertEquals("webp-bytes", target.readText())

        val uploaded = client.uploadBinary(
            accessToken = "token-123",
            fileName = "cover_cccc3333dddd4444.webp",
            contentLength = 4L,
            knownMissing = true,
            inputStreamProvider = { ByteArrayInputStream("data".toByteArray()) }
        )
        assertTrue(uploaded.isSuccess)
        assertEquals(0, queryRequests.get())
    }

    @Test
    fun cloudSyncRepository_syncActiveBidirectional_reusesCoverListingAndAppliesDownloadedCoversInBatch() = runBlocking {
        val coverListRequests = AtomicInteger(0)
        val server = FakeWebDavServer { request ->
            if (request.method == "PROPFIND" &&
                request.header("Depth") == "1" &&
                request.url.encodedPath.endsWith("/covers/")
            ) {
                coverListRequests.incrementAndGet()
            }
        }
        webDavConfigStore.updateConfig(
            WebDavConfig(
                serverUrl = "https://dav.example.com",
                username = "user",
                password = "pwd",
                rootDirectory = "/Vault"
            )
        )

        val remoteCoverHash = "1111222233334444"
        val localCoverHash = "5555666677778888"
        BookStorageHelper.resolveCoverFileByHash(context, localCoverHash)
            .writeBytes("local-cover-webp".toByteArray())

        database.bookDao().insertBook(
            BookEntity(
                bookUuid = "local-book-1",
                title = "Local Book",
                coverHash = localCoverHash,
                coverPath = BookStorageHelper.resolveCoverRelativePathByHash(localCoverHash),
                coverProbeState = CoverProbeState.READY,
                coverUpdatedAt = 1_000L,
                createdAt = 1_000L
            )
        )

        server.existingDirs.add("/Vault/")
        server.existingDirs.add("/Vault/covers/")
        server.files["/Vault/covers/$remoteCoverHash.webp"] = "remote-cover-webp".toByteArray()
        val remoteSnapshot = SnapshotPayload(
            schemaVersion = SNAPSHOT_SCHEMA_VERSION,
            updatedAt = 2_000L,
            books = listOf(
                SnapshotBookRecord(
                    bookUuid = "remote-book-1",
                    title = "Remote Book",
                    coverHash = remoteCoverHash,
                    coverUpdatedAt = 2_000L,
                    createdAt = 2_000L
                )
            )
        )
        server.files["/Vault/sync_snapshot.json"] =
            SyncJson.encodeToString(SnapshotPayload.serializer(), remoteSnapshot).toByteArray(Charsets.UTF_8)

        val repo = createCloudSyncRepository(server)
        assertTrue(repo.syncActiveBidirectional(useAutoSyncScope = true).getOrThrow())

        assertEquals(1, coverListRequests.get())
        assertTrue(BookStorageHelper.resolveCoverFileByHash(context, remoteCoverHash).isFile)
        assertTrue(server.files.containsKey("/Vault/covers/$localCoverHash.webp"))

        val mergedRemoteBook = bookRepository.getAllBooksIncludingArchivedSnapshot()
            .first { it.bookUuid == "remote-book-1" }
        assertEquals(CoverProbeState.READY, mergedRemoteBook.coverProbeState)
        assertEquals(BookStorageHelper.resolveCoverRelativePathByHash(remoteCoverHash), mergedRemoteBook.coverPath)

        val uploadedJson = server.files.getValue("/Vault/sync_snapshot.json").toString(Charsets.UTF_8)
        assertFalse(uploadedJson.contains('\n'))
        assertFalse(uploadedJson.contains("\"author\":null"))
    }

    private fun createCloudSyncRepository(server: FakeWebDavServer): CloudSyncRepository {
        val syncCoordinator = SyncCoordinator(
            context = context,
            bookRepository = bookRepository,
            categoryRepository = categoryRepository,
            annotationRepository = annotationRepository,
            syncSettingsStore = syncSettingsStore,
            appearanceSettingsStore = AppearanceSettingsStore(context),
            readingSettingsStore = ReadingSettingsStore(context),
            bookshelfSettingsStore = BookshelfSettingsStore(context),
            bookManagementSettingsStore = BookManagementSettingsStore(context)
        )
        return CloudSyncRepository(
            googleAccountStore = googleAccountStore,
            webDavConfigStore = webDavConfigStore,
            syncCoordinator = syncCoordinator,
            googleAuthManager = GoogleAuthManager(accountStore = googleAccountStore),
            googleDriveClient = GoogleDriveClient(okHttpClient { req -> jsonResponse(req, 500, "{}") }),
            webDavClient = WebDavClient(okHttpClient(server::handle)),
            context = context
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

    private class FakeWebDavServer(
        private val onRequest: (Request) -> Unit = {}
    ) {
        val existingDirs = ConcurrentHashMap.newKeySet<String>()
        val files = ConcurrentHashMap<String, ByteArray>()

        fun handle(request: Request): Response {
            onRequest(request)
            val path = request.url.encodedPath
            return when (request.method) {
                "PROPFIND" -> handlePropfind(request, path)
                "MKCOL" -> handleMkcol(request, path)
                "PUT" -> handlePut(request, path)
                "GET" -> handleGet(request, path)
                else -> throw IOException("Unsupported method ${request.method}")
            }
        }

        private fun handlePropfind(request: Request, path: String): Response {
            val dirPath = if (path.endsWith("/")) path else "$path/"
            if (dirPath !in existingDirs) return emptyResponse(request, 404)
            val depth = request.header("Depth") ?: "0"
            if (depth == "0") {
                return xmlResponse(request, 207, """<D:multistatus xmlns:D="DAV:"/>""")
            }
            val children = files.keys
                .filter { it.startsWith(dirPath) && !it.removePrefix(dirPath).contains('/') }
                .joinToString("") { "<D:response><D:href>$it</D:href></D:response>" }
            return xmlResponse(
                request,
                207,
                """<D:multistatus xmlns:D="DAV:"><D:response><D:href>$dirPath</D:href></D:response>$children</D:multistatus>"""
            )
        }

        private fun handleMkcol(request: Request, path: String): Response {
            val dirPath = if (path.endsWith("/")) path else "$path/"
            existingDirs.add(dirPath)
            return emptyResponse(request, 201)
        }

        private fun handlePut(request: Request, path: String): Response {
            val buffer = Buffer()
            request.body?.writeTo(buffer)
            files[path] = buffer.readByteArray()
            return emptyResponse(request, 201)
        }

        private fun handleGet(request: Request, path: String): Response {
            val content = files[path] ?: return emptyResponse(request, 404)
            return Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(content.toResponseBody("application/octet-stream".toMediaType()))
                .build()
        }

        private fun emptyResponse(request: Request, code: Int): Response =
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("HTTP $code")
                .body(ByteArray(0).toResponseBody(null))
                .build()

        private fun xmlResponse(request: Request, code: Int, xml: String): Response =
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("Multi-Status")
                .body(xml.toResponseBody("application/xml; charset=utf-8".toMediaType()))
                .build()
    }
}
