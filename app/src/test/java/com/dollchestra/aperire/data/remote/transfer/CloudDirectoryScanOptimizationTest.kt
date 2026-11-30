package com.dollchestra.aperire.data.remote.transfer

import com.dollchestra.aperire.data.remote.google.DriveChangeItem
import com.dollchestra.aperire.data.remote.google.DriveChildrenPageRequest
import com.dollchestra.aperire.data.remote.google.GoogleDriveClient
import com.dollchestra.aperire.domain.library.CloudImportSource
import com.dollchestra.aperire.domain.library.CloudScanDirectory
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import com.dollchestra.aperire.data.remote.RemoteNotFoundException

@RunWith(RobolectricTestRunner::class)
class CloudDirectoryScanOptimizationTest {

    private fun mockClient(handler: (Request) -> Response): GoogleDriveClient {
        val okHttp = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain -> handler(chain.request()) })
            .build()
        return GoogleDriveClient(okHttp)
    }

    private fun response(
        request: Request,
        code: Int,
        contentType: String,
        body: String,
    ): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message(if (code in 200..299) "OK" else "Error")
        .header("Content-Type", contentType)
        .body(body.toResponseBody(contentType.toMediaType()))
        .build()

    @Test
    fun listDriveChildrenBatch_parsesOutOfOrderMultipartPartsNextTokensAndPartialErrors() = runBlocking {
        val calls = AtomicInteger(0)
        val client = mockClient { req ->
            calls.incrementAndGet()
            assertEquals("https://www.googleapis.com/batch/drive/v3", req.url.toString())
            assertEquals("POST", req.method)
            val multipartResp = buildString {
                // Deliberately return item-1 before item-0 to verify Content-ID matching
                append("--batch_resp_123\r\n")
                append("Content-Type: application/http\r\n")
                append("Content-ID: <response-item-1>\r\n\r\n")
                append("HTTP/1.1 404 Not Found\r\n")
                append("Content-Type: application/json\r\n\r\n")
                append("""{"error":{"code":404,"message":"Not Found"}}""")
                append("\r\n--batch_resp_123\r\n")
                append("Content-Type: application/http\r\n")
                append("Content-ID: <response-item-0>\r\n\r\n")
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Type: application/json\r\n\r\n")
                append(
                    """
                    {
                      "nextPageToken": "page_2",
                      "files": [
                        {
                          "id": "sub_1",
                          "name": "SciFi",
                          "mimeType": "application/vnd.google-apps.folder",
                          "parents": ["canonical_root_99"]
                        },
                        {
                          "id": "book_1",
                          "name": "Dune.epub",
                          "mimeType": "application/epub+zip",
                          "size": "204800",
                          "modifiedTime": "2026-11-01T10:00:00Z",
                          "parents": ["canonical_root_99"]
                        },
                        {
                          "id": "doc_1",
                          "name": "Notes",
                          "mimeType": "application/vnd.google-apps.document",
                          "parents": ["canonical_root_99"]
                        }
                      ]
                    }
                    """.trimIndent()
                )
                append("\r\n--batch_resp_123--\r\n")
            }
            response(req, 200, "multipart/mixed; boundary=batch_resp_123", multipartResp)
        }

        val result = client.listDriveChildrenBatch(
            accessToken = "tok",
            requests = listOf(
                DriveChildrenPageRequest(parentFolderId = "root"),
                DriveChildrenPageRequest(parentFolderId = "missing_folder")
            )
        ).getOrThrow()

        assertEquals(1, calls.get())
        assertEquals(2, result.size)

        val first = result[0]
        assertNull(first.error)
        assertEquals("root", first.parentFolderId)
        assertEquals("canonical_root_99", first.canonicalParentId)
        assertEquals("page_2", first.nextPageToken)
        assertEquals(listOf("SciFi", "Dune.epub"), first.entries.map { it.name })
        assertTrue(first.entries[0].isDirectory)
        assertFalse(first.entries[1].isDirectory)
        assertEquals(204800L, first.entries[1].size)

        val second = result[1]
        assertEquals("missing_folder", second.parentFolderId)
        assertTrue(second.error is RemoteNotFoundException)
    }

    @Test
    fun getStartPageTokenAndListChanges_paginatesUntilNewStartPageToken() = runBlocking {
        val client = mockClient { req ->
            when {
                req.url.encodedPath.endsWith("/changes/startPageToken") -> {
                    response(req, 200, "application/json", """{"startPageToken":"100"}""")
                }
                req.url.queryParameter("pageToken") == "100" -> {
                    response(
                        req,
                        200,
                        "application/json",
                        """
                        {
                          "nextPageToken": "101",
                          "changes": [
                            {
                              "fileId": "f1",
                              "removed": false,
                              "file": {
                                "id": "f1",
                                "name": "NewBook.epub",
                                "mimeType": "application/epub+zip",
                                "size": "50000",
                                "parents": ["dir_a"],
                                "trashed": false
                              }
                            }
                          ]
                        }
                        """.trimIndent()
                    )
                }
                req.url.queryParameter("pageToken") == "101" -> {
                    response(
                        req,
                        200,
                        "application/json",
                        """
                        {
                          "newStartPageToken": "102",
                          "changes": [
                            {
                              "fileId": "f_old",
                              "removed": true
                            }
                          ]
                        }
                        """.trimIndent()
                    )
                }
                else -> error("Unexpected URL: ${req.url}")
            }
        }

        val startToken = client.getChangesStartPageToken("tok").getOrThrow()
        assertEquals("100", startToken)

        val page = client.listChanges("tok", startToken).getOrThrow()
        assertEquals("102", page.newStartPageToken)
        assertEquals(2, page.changes.size)
        assertEquals("NewBook.epub", page.changes[0].name)
        assertEquals(listOf("dir_a"), page.changes[0].parents)
        assertTrue(page.changes[1].removed)
    }

    @Test
    fun cloudScanCacheStore_persistsAndReloadsBucketsAcrossColdStartAndMarkAllStale() {
        val tempDir = Files.createTempDirectory("aperire_cloud_scan_cache_test").toFile()
        try {
            val store = CloudScanCacheStore(tempDir)
            val dir = CloudScanDirectory(
                id = "GoogleDrive:root_1",
                serviceType = CloudServiceType.GoogleDrive,
                remotePathOrId = "root_1",
                displayName = "Books",
                displayPath = "My Drive / Books"
            )
            val book = CloudScannedBook(
                source = CloudImportSource(
                    CloudServiceType.GoogleDrive,
                    "file_1",
                    "My Drive / Books/SciFi/Dune.epub"
                ),
                name = "Dune.epub",
                size = 120_000L,
                lastModifiedMillis = 1_700_000_000_000L,
                directoryDisplayName = "My Drive / Books/SciFi",
                boundDirectoryId = dir.id,
                parentFolderId = "folder_scifi"
            )
            val bucket = CloudCachedDirectoryBucket(
                directoryId = dir.id,
                serviceType = CloudServiceType.GoogleDrive,
                accountFingerprint = "user@example.com",
                rawFiles = listOf(book),
                scannedAtMillis = 50_000L,
                rootRemoteIdOrPath = "root_1",
                rootDisplayPath = "My Drive / Books",
                driveCanonicalRootId = "root_1",
                driveChangePageToken = "tok_42",
                trackedDriveFolders = listOf(
                    TrackedDriveFolder(id = "root_1", parentId = null, name = "My Drive / Books", depth = 0),
                    TrackedDriveFolder(id = "folder_scifi", parentId = "root_1", name = "SciFi", depth = 1)
                )
            )

            val writerCache = CloudScanMemoryCache(persistence = store)
            writerCache.put(bucket)

            // Cold start with a brand-new cache instance backed by the same disk directory
            val coldCache = CloudScanMemoryCache(persistence = store)
            val lookup = coldCache.lookup(
                directories = listOf(dir),
                accountFingerprints = mapOf(CloudServiceType.GoogleDrive to "user@example.com"),
                supportedExtensions = setOf("epub"),
                minFileSizeKb = 0,
                nowMillis = 55_000L
            )
            assertTrue(lookup.hasAllFresh)
            assertEquals(listOf("Dune.epub"), lookup.cachedBooks.map { it.name })

            val reloadedBucket = coldCache.getBucket(dir.id)
            assertNotNull(reloadedBucket)
            assertEquals("tok_42", reloadedBucket?.driveChangePageToken)
            assertEquals(2, reloadedBucket?.trackedDriveFolders?.size)

            // markAllStale keeps SWR data and Drive delta token intact while marking directory stale
            coldCache.markAllStale()
            val afterInvalidate = CloudScanMemoryCache(persistence = store)
            val staleLookup = afterInvalidate.lookup(
                directories = listOf(dir),
                accountFingerprints = mapOf(CloudServiceType.GoogleDrive to "user@example.com"),
                supportedExtensions = setOf("epub"),
                minFileSizeKb = 0,
                nowMillis = 55_000L
            )
            assertFalse(staleLookup.hasAllFresh)
            assertTrue(staleLookup.hasAnyCached)
            assertEquals(setOf(dir.id), staleLookup.staleDirectoryIds)
            assertEquals("tok_42", afterInvalidate.getBucket(dir.id)?.driveChangePageToken)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun applyDriveChangesToSubtree_handlesRenameCascadeMoveInMoveOutAndDeletes() {
        val boundId = "GoogleDrive:root_1"
        val existingFolders = listOf(
            TrackedDriveFolder(id = "root_1", parentId = null, name = "My Drive / Books", depth = 0),
            TrackedDriveFolder(id = "dir_a", parentId = "root_1", name = "OldName", depth = 1),
            TrackedDriveFolder(id = "dir_b", parentId = "dir_a", name = "Sub", depth = 2),
            TrackedDriveFolder(id = "dir_drop", parentId = "root_1", name = "ToMoveOut", depth = 1),
        )
        val existingFiles = listOf(
            CloudScannedBook(
                source = CloudImportSource(CloudServiceType.GoogleDrive, "b1", "My Drive / Books/OldName/Sub/One.epub"),
                name = "One.epub",
                size = 1000L,
                lastModifiedMillis = 10L,
                directoryDisplayName = "My Drive / Books/OldName/Sub",
                boundDirectoryId = boundId,
                parentFolderId = "dir_b"
            ),
            CloudScannedBook(
                source = CloudImportSource(CloudServiceType.GoogleDrive, "b_drop", "My Drive / Books/ToMoveOut/Bye.epub"),
                name = "Bye.epub",
                size = 1000L,
                lastModifiedMillis = 10L,
                directoryDisplayName = "My Drive / Books/ToMoveOut",
                boundDirectoryId = boundId,
                parentFolderId = "dir_drop"
            ),
            CloudScannedBook(
                source = CloudImportSource(CloudServiceType.GoogleDrive, "b_trash", "My Drive / Books/Trash.epub"),
                name = "Trash.epub",
                size = 1000L,
                lastModifiedMillis = 10L,
                directoryDisplayName = "My Drive / Books",
                boundDirectoryId = boundId,
                parentFolderId = "root_1"
            )
        )

        val changes = listOf(
            // 1. Rename dir_a -> NewName (should cascade to dir_b and b1)
            DriveChangeItem(
                fileId = "dir_a",
                removed = false,
                name = "NewName",
                isDirectory = true,
                parents = listOf("root_1")
            ),
            // 2. Move dir_drop outside tracked tree (should cascade prune b_drop)
            DriveChangeItem(
                fileId = "dir_drop",
                removed = false,
                name = "ToMoveOut",
                isDirectory = true,
                parents = listOf("some_external_folder")
            ),
            // 3. Trash b_trash
            DriveChangeItem(
                fileId = "b_trash",
                removed = false,
                trashed = true,
                name = "Trash.epub",
                parents = listOf("root_1")
            ),
            // 4. Move an existing folder dir_in into root_1 (should report in newlyEnteredFolderIds)
            DriveChangeItem(
                fileId = "dir_in",
                removed = false,
                name = "MovedIn",
                isDirectory = true,
                parents = listOf("root_1")
            ),
            // 5. Add a new book directly inside dir_in
            DriveChangeItem(
                fileId = "b_new",
                removed = false,
                name = "Fresh.epub",
                size = 50_000L,
                lastModifiedMillis = 200L,
                parents = listOf("dir_in")
            ),
        )

        val outcome = applyDriveChangesToSubtree(
            boundDirectoryId = boundId,
            canonicalRootId = "root_1",
            rootDisplayPath = "My Drive / Books",
            existingFolders = existingFolders,
            existingFiles = existingFiles,
            changes = changes,
            maxDepth = CloudDirectoryScanner.MAX_RECURSION_DEPTH
        )

        assertTrue(outcome is DriveDeltaApplyOutcome.Applied)
        val applied = outcome as DriveDeltaApplyOutcome.Applied
        assertEquals(listOf("dir_in"), applied.newlyEnteredFolderIds)
        assertEquals(setOf("root_1", "dir_a", "dir_b", "dir_in"), applied.updatedFolders.map { it.id }.toSet())

        val filesById = applied.updatedFiles.associateBy { it.source.remoteIdOrPath }
        assertEquals(setOf("b1", "b_new"), filesById.keys)
        assertEquals("My Drive / Books/NewName/Sub", filesById.getValue("b1").directoryDisplayName)
        assertEquals("My Drive / Books/NewName/Sub/One.epub", filesById.getValue("b1").source.displayPath)
        assertEquals("My Drive / Books/MovedIn", filesById.getValue("b_new").directoryDisplayName)

        // Removing the bound root itself must force a full rescan
        val rootDeleted = applyDriveChangesToSubtree(
            boundDirectoryId = boundId,
            canonicalRootId = "root_1",
            rootDisplayPath = "My Drive / Books",
            existingFolders = existingFolders,
            existingFiles = existingFiles,
            changes = listOf(DriveChangeItem(fileId = "root_1", removed = true)),
            maxDepth = CloudDirectoryScanner.MAX_RECURSION_DEPTH
        )
        assertEquals(DriveDeltaApplyOutcome.RequireFullRescan, rootDeleted)
    }
}
