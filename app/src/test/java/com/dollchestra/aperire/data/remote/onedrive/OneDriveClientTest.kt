package com.dollchestra.aperire.data.remote.onedrive

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.data.preferences.OneDriveAccountStore
import com.dollchestra.aperire.data.remote.transfer.CloudScannedBook
import com.dollchestra.aperire.data.remote.transfer.DriveDeltaApplyOutcome
import com.dollchestra.aperire.data.remote.transfer.TrackedDriveFolder
import com.dollchestra.aperire.data.remote.transfer.applyDriveChangesToSubtree
import com.dollchestra.aperire.domain.library.CloudImportSource
import com.dollchestra.aperire.domain.system.CloudServiceType
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
class OneDriveClientTest {

    private fun mockClient(handler: (Request) -> Response): OneDriveClient {
        val okHttp = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain -> handler(chain.request()) })
            .build()
        return OneDriveClient(okHttp)
    }

    private fun jsonResponse(request: Request, code: Int, body: String): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message(if (code in 200..299) "OK" else "Error")
        .header("Content-Type", "application/json")
        .body(body.toResponseBody("application/json".toMediaType()))
        .build()

    private fun bytesResponse(
        request: Request,
        code: Int,
        bytes: ByteArray
    ): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message(if (code in 200..299) "OK" else "Error")
        .header("Content-Type", "application/octet-stream")
        .header("Content-Length", bytes.size.toString())
        .body(bytes.toResponseBody("application/octet-stream".toMediaType()))
        .build()

    @Test
    fun encodeGraphPathSegment_encodesReservedSpacesAndUnicode() {
        assertEquals(
            "My%20Book%3A%20%231%3F%25%20%E4%B8%89%E4%BD%93.epub",
            OneDriveClient.encodeGraphPathSegment("My Book: #1?% 三体.epub")
        )
    }

    @Test
    fun appFolder_uploadDownloadListAndDelete_followGraphContracts() = runBlocking {
        val uploaded = LinkedHashMap<String, String>()
        val client = mockClient { req ->
            assertEquals("Bearer tok_1", req.header("Authorization"))
            val url = req.url.toString()
            when {
                req.method == "PUT" && url.endsWith("/me/drive/special/approot:/sync_snapshot.json:/content") -> {
                    val buf = okio.Buffer()
                    req.body?.writeTo(buf)
                    uploaded["sync_snapshot.json"] = buf.readUtf8()
                    jsonResponse(req, 200, """{"id":"snap_1"}""")
                }
                req.method == "GET" && url.endsWith("/me/drive/special/approot:/sync_snapshot.json:/content") -> {
                    val content = uploaded["sync_snapshot.json"]
                    if (content != null) jsonResponse(req, 200, content) else jsonResponse(req, 404, "{}")
                }
                req.method == "GET" && url.endsWith("/me/drive/special/approot:/missing.json:/content") -> {
                    jsonResponse(req, 404, "{}")
                }
                req.method == "GET" && url.contains("/me/drive/special/approot/children") -> {
                    val page1Json = """
                        {
                          "value": [{"id": "1", "name": "sync_snapshot.json"}],
                          "@odata.nextLink": "https://graph.microsoft.com/v1.0/me/drive/special/approot/page2"
                        }
                    """.trimIndent()
                    jsonResponse(req, 200, page1Json)
                }
                req.method == "GET" && url.endsWith("/me/drive/special/approot/page2") -> {
                    jsonResponse(req, 200, """{"value":[{"id":"2","name":"cover_abc.webp"}]}""")
                }
                req.method == "DELETE" && url.endsWith("/me/drive/special/approot:/sync_snapshot.json") -> {
                    uploaded.remove("sync_snapshot.json")
                    jsonResponse(req, 204, "")
                }
                else -> error("Unexpected request: ${req.method} $url")
            }
        }

        assertTrue(client.uploadText("tok_1", "sync_snapshot.json", """{"ok":true}""").isSuccess)
        assertEquals("""{"ok":true}""", client.downloadText("tok_1", "sync_snapshot.json").getOrThrow())
        assertNull(client.downloadText("tok_1", "missing.json").getOrThrow())
        assertEquals(
            setOf("sync_snapshot.json", "cover_abc.webp"),
            client.listFileNames("tok_1").getOrThrow()
        )
        assertTrue(client.deleteFile("tok_1", "sync_snapshot.json").isSuccess)
        assertNull(client.downloadText("tok_1", "sync_snapshot.json").getOrThrow())
    }

    @Test
    fun listDriveChildren_extractsCanonicalParentAndFiltersNonFileEntries() = runBlocking {
        val client = mockClient { req ->
            jsonResponse(
                req,
                200,
                """
                {
                  "value": [
                    {
                      "id": "book_1",
                      "name": "Dune.epub",
                      "size": 2048,
                      "lastModifiedDateTime": "2026-01-01T00:00:00Z",
                      "file": {"mimeType": "application/epub+zip"},
                      "parentReference": {"id": "canonical_root_id"}
                    },
                    {
                      "id": "folder_1",
                      "name": "SciFi",
                      "folder": {"childCount": 3},
                      "parentReference": {"id": "canonical_root_id"}
                    },
                    {
                      "id": "onenote_1",
                      "name": "Notes",
                      "package": {"type": "oneNote"},
                      "parentReference": {"id": "canonical_root_id"}
                    }
                  ]
                }
                """.trimIndent()
            )
        }

        val result = client.listDriveChildren("tok_1", OneDriveClient.DRIVE_ROOT_FOLDER_ID).getOrThrow()
        assertEquals("canonical_root_id", result.canonicalParentId)
        assertEquals(2, result.entries.size)
        assertTrue(result.entries[0].isDirectory)
        assertEquals("SciFi", result.entries[0].name)
        assertEquals("Dune.epub", result.entries[1].name)
        assertEquals(2048L, result.entries[1].size)
    }

    @Test
    fun rootDeltaChanges_appliesIncrementallyWithOneDriveCanonicalUris() = runBlocking {
        val client = mockClient { req ->
            val url = req.url.toString()
            when {
                url.contains("/me/drive/root/delta") && url.contains("token=latest") -> {
                    jsonResponse(
                        req,
                        200,
                        """{"value":[],"@odata.deltaLink":"https://graph.microsoft.com/v1.0/me/drive/root/delta?token=t1"}"""
                    )
                }
                url == "https://graph.microsoft.com/v1.0/me/drive/root/delta?token=t1" -> {
                    jsonResponse(
                        req,
                        200,
                        """
                        {
                          "value": [
                            {"id": "old_file", "deleted": {"state": "deleted"}},
                            {
                              "id": "new_file",
                              "name": "Neuromancer.epub",
                              "size": 4096,
                              "lastModifiedDateTime": "2026-06-01T00:00:00Z",
                              "file": {},
                              "parentReference": {"id": "root_1"}
                            }
                          ],
                          "@odata.deltaLink": "https://graph.microsoft.com/v1.0/me/drive/root/delta?token=t2"
                        }
                        """.trimIndent()
                    )
                }
                else -> error("Unexpected request: $url")
            }
        }

        val deltaLink = client.getRootDeltaTokenLatest("tok_1").getOrThrow()
        val page = client.listRootDeltaChanges("tok_1", deltaLink).getOrThrow()
        assertEquals("https://graph.microsoft.com/v1.0/me/drive/root/delta?token=t2", page.newStartPageToken)

        val existingFolders = listOf(TrackedDriveFolder(id = "root_1", parentId = null, name = "Books", depth = 0))
        val existingFiles = listOf(
            CloudScannedBook(
                source = CloudImportSource(CloudServiceType.OneDrive, "old_file", "Books/Old.epub"),
                name = "Old.epub",
                size = 100L,
                lastModifiedMillis = 1L,
                directoryDisplayName = "Books",
                boundDirectoryId = "OneDrive:root_1",
                parentFolderId = "root_1"
            )
        )

        val outcome = applyDriveChangesToSubtree(
            boundDirectoryId = "OneDrive:root_1",
            canonicalRootId = "root_1",
            rootDisplayPath = "Books",
            existingFolders = existingFolders,
            existingFiles = existingFiles,
            changes = page.changes,
            maxDepth = 6,
            serviceType = CloudServiceType.OneDrive
        )
        assertTrue(outcome is DriveDeltaApplyOutcome.Applied)
        val applied = outcome as DriveDeltaApplyOutcome.Applied
        assertEquals(1, applied.updatedFiles.size)
        val added = applied.updatedFiles.single()
        assertEquals("onedrive://new_file", added.source.canonicalUri)
        assertEquals("Books/Neuromancer.epub", added.source.displayPath)
    }

    @Test
    fun downloadDriveFileWithProgress_usesPreAuthUrlWithRangeResumeAndNoAuthHeader() = runBlocking {
        val tempFile = Files.createTempFile("od_dl_", ".part").toFile()
        try {
            tempFile.writeBytes("HELLO".toByteArray())
            val client = mockClient { req ->
                val url = req.url.toString()
                when {
                    url.contains("/me/drive/items/item_9") -> {
                        assertEquals("Bearer tok_1", req.header("Authorization"))
                        jsonResponse(
                            req,
                            200,
                            """{"id":"item_9","size":11,"@microsoft.graph.downloadUrl":"https://my.1drv.com/file_9"}"""
                        )
                    }
                    url == "https://my.1drv.com/file_9" -> {
                        assertNull(req.header("Authorization"))
                        assertEquals("bytes=5-", req.header("Range"))
                        bytesResponse(req, 206, " WORLD".toByteArray())
                    }
                    else -> error("Unexpected request: $url")
                }
            }

            val result = client.downloadDriveFileWithProgress(
                accessToken = "tok_1",
                itemId = "item_9",
                targetFile = tempFile,
                resumeFromExisting = true
            )
            assertTrue(result.isSuccess)
            assertEquals("HELLO WORLD", tempFile.readText())
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun uploadDriveFileWithProgress_usesChunkedUploadSessionOver4MiBWithoutAuthHeader() = runBlocking {
        val totalSize = 4 * 1024 * 1024 + 1024
        val payload = ByteArray(totalSize) { (it % 251).toByte() }
        val chunkRanges = mutableListOf<String>()

        val client = mockClient { req ->
            val url = req.url.toString()
            when {
                req.method == "POST" && url.endsWith("/me/drive/items/dir_1:/Large.epub:/createUploadSession") -> {
                    assertEquals("Bearer tok_1", req.header("Authorization"))
                    jsonResponse(req, 200, """{"uploadUrl":"https://my.sharepoint.com/session_1"}""")
                }
                req.method == "PUT" && url == "https://my.sharepoint.com/session_1" -> {
                    assertNull("Upload session chunk PUT must not carry Authorization", req.header("Authorization"))
                    val range = requireNotNull(req.header("Content-Range"))
                    chunkRanges.add(range)
                    if (chunkRanges.size == 1) {
                        jsonResponse(req, 202, """{"nextExpectedRanges":["3276800-"]}""")
                    } else {
                        jsonResponse(req, 201, """{"id":"uploaded_large_id"}""")
                    }
                }
                else -> error("Unexpected request: ${req.method} $url")
            }
        }

        val result = client.uploadDriveFileWithProgress(
            accessToken = "tok_1",
            parentFolderId = "dir_1",
            fileName = "Large.epub",
            contentLength = totalSize.toLong(),
            inputStreamProvider = { ByteArrayInputStream(payload) }
        )
        assertTrue(result.isSuccess)
        assertEquals("uploaded_large_id", result.getOrThrow())
        assertEquals(
            listOf(
                "bytes 0-3276799/$totalSize",
                "bytes 3276800-${totalSize - 1}/$totalSize"
            ),
            chunkRanges
        )
    }

    @Test
    fun untrustedServerSuppliedUrls_areRejectedBeforeSendingTokensOrTransferring() = runBlocking {
        val evilNextLinkClient = mockClient { req ->
            if (req.url.host == "evil.example.com") error("Bearer token leaked to untrusted host")
            jsonResponse(
                req,
                200,
                """{"value":[],"@odata.nextLink":"https://evil.example.com/steal"}"""
            )
        }
        assertTrue(evilNextLinkClient.listFileNames("tok_secret").isFailure)

        assertTrue(evilNextLinkClient.listRootDeltaChanges("tok_secret", "http://graph.microsoft.com/v1.0/delta").isFailure)
        assertTrue(evilNextLinkClient.listRootDeltaChanges("tok_secret", "https://evil.example.com/delta").isFailure)

        val evilDownloadClient = mockClient { req ->
            if (req.url.host == "evil.example.com") error("Fetched untrusted downloadUrl")
            jsonResponse(
                req,
                200,
                """{"id":"item_x","@microsoft.graph.downloadUrl":"https://evil.example.com/evil.epub"}"""
            )
        }
        val tempFile = Files.createTempFile("od_sec_", ".part").toFile()
        try {
            assertTrue(evilDownloadClient.downloadDriveFileWithProgress("tok_secret", "item_x", tempFile).isFailure)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun authManager_buildAuthorizeUrl_includesPkceS256AndScopes() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val auth = OneDriveAuthManager(
            accountStore = OneDriveAccountStore(context),
            clientId = "test-client-id",
            redirectUri = "aperire-debug://auth/onedrive"
        )
        val url = auth.buildAuthorizeUrl(state = "state_xyz", codeVerifier = "verifier_12345")
        assertTrue(url.contains("client_id=test-client-id"))
        assertTrue(url.contains("redirect_uri=aperire-debug%3A%2F%2Fauth%2Fonedrive"))
        assertTrue(url.contains("code_challenge_method=S256"))
        assertTrue(url.contains("code_challenge=${OneDriveAuthManager.computeCodeChallenge("verifier_12345")}"))
        assertTrue(url.contains("state=state_xyz"))
        assertTrue(url.contains("Files.ReadWrite.AppFolder"))
    }
}
