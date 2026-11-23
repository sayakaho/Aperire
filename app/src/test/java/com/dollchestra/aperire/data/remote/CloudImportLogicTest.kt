package com.dollchestra.aperire.data.remote

import com.dollchestra.aperire.data.remote.webdav.parseWebDavPropfindXml
import com.dollchestra.aperire.domain.library.CloudDownloadStatus
import com.dollchestra.aperire.domain.library.CloudDownloadTask
import com.dollchestra.aperire.domain.library.CloudImportSource
import com.dollchestra.aperire.domain.library.CloudScanDirectory
import com.dollchestra.aperire.domain.library.CloudTopBarIndicatorState
import com.dollchestra.aperire.domain.library.CloudTransferSnapshot
import com.dollchestra.aperire.domain.library.ImportSourceFilter
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.ui.library.BookImportSelectionCoordinator
import com.dollchestra.aperire.ui.library.CloudTransferOverlay
import com.dollchestra.aperire.ui.library.DirectoryScanInternalStage
import com.dollchestra.aperire.ui.library.ImportCandidateBook
import com.dollchestra.aperire.ui.library.ImportCandidateGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class CloudImportLogicTest {

    @Test
    fun parseWebDavPropfindXml_extractsDirectoriesFilesSizesAndDecodesUtf8() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <d:multistatus xmlns:d="DAV:">
              <d:response>
                <d:href>/remote.php/dav/files/alice/Books/</d:href>
                <d:propstat>
                  <d:prop>
                    <d:resourcetype><d:collection/></d:resourcetype>
                  </d:prop>
                </d:propstat>
              </d:response>
              <d:response>
                <d:href>/remote.php/dav/files/alice/Books/%E8%BD%BB%E5%B0%8F%E8%AF%B4/</d:href>
                <d:propstat>
                  <d:prop>
                    <d:resourcetype><d:collection/></d:resourcetype>
                  </d:prop>
                </d:propstat>
              </d:response>
              <d:response>
                <d:href>/remote.php/dav/files/alice/Books/Three%20Body%20(1).epub</d:href>
                <d:propstat>
                  <d:prop>
                    <d:resourcetype/>
                    <d:getcontentlength>1048576</d:getcontentlength>
                    <d:getlastmodified>Mon, 23 Nov 2026 12:00:00 GMT</d:getlastmodified>
                  </d:prop>
                </d:propstat>
              </d:response>
            </d:multistatus>
        """.trimIndent()

        val entries = parseWebDavPropfindXml(
            xmlBody = xml,
            baseUrlEncodedPath = "/remote.php/dav/files/alice/",
            requestedPathFromBase = "/Books"
        )

        assertEquals(2, entries.size)

        val folder = entries[0]
        assertTrue(folder.isDirectory)
        assertEquals("轻小说", folder.name)
        assertEquals("/Books/轻小说", folder.idOrPath)

        val file = entries[1]
        assertFalse(file.isDirectory)
        assertEquals("Three Body (1).epub", file.name)
        assertEquals("/Books/Three Body (1).epub", file.idOrPath)
        assertEquals(1048576L, file.size)
        assertTrue(file.lastModifiedMillis > 0L)
    }

    @Test
    fun transferSnapshot_resolvesFourTopBarIndicatorStatesAndProgress() {
        val src = CloudImportSource(CloudServiceType.WebDAV, "/Books/a.epub", "/Books/a.epub")

        val hidden = CloudTransferSnapshot()
        assertEquals(CloudTopBarIndicatorState.Hidden, hidden.indicatorState)
        assertNull(hidden.overallProgress)

        val downloading = CloudTransferSnapshot(
            tasks = listOf(
                CloudDownloadTask(
                    taskId = "1",
                    fileName = "a.epub",
                    displayTitle = "a",
                    source = src,
                    totalBytes = 1000L,
                    downloadedBytes = 500L,
                    status = CloudDownloadStatus.Downloading
                ),
                CloudDownloadTask(
                    taskId = "2",
                    fileName = "b.epub",
                    displayTitle = "b",
                    source = src.copy(remoteIdOrPath = "/Books/b.epub"),
                    totalBytes = 1000L,
                    downloadedBytes = 1000L,
                    status = CloudDownloadStatus.Completed
                )
            ),
            activeBatchTaskIds = setOf("1", "2")
        )
        assertEquals(CloudTopBarIndicatorState.Downloading, downloading.indicatorState)
        assertEquals(0.75f, downloading.overallProgress!!, 0.001f)
        assertTrue(downloading.isForegroundServiceActive)

        val paused = downloading.copy(
            tasks = downloading.tasks.map {
                if (it.taskId == "1") it.copy(status = CloudDownloadStatus.Paused) else it
            }
        )
        assertEquals(CloudTopBarIndicatorState.Paused, paused.indicatorState)
        assertFalse(paused.isForegroundServiceActive)

        val completed = CloudTransferSnapshot(
            tasks = listOf(
                downloading.tasks[1]
            ),
            activeBatchTaskIds = setOf("2"),
            batchCompletionToken = 1L,
            hasUnacknowledgedErrors = false
        )
        assertEquals(CloudTopBarIndicatorState.Completed, completed.indicatorState)

        val acknowledgedCompleted = completed.copy(acknowledgedCompletionToken = 1L)
        assertEquals(CloudTopBarIndicatorState.Hidden, acknowledgedCompleted.indicatorState)
        assertEquals(
            CloudTopBarIndicatorState.Completed,
            acknowledgedCompleted.copy(batchCompletionToken = 2L).indicatorState
        )

        val completedWithErrors = CloudTransferSnapshot(
            tasks = listOf(
                downloading.tasks[1],
                downloading.tasks[0].copy(
                    status = CloudDownloadStatus.Failed,
                    downloadedBytes = 200L,
                    errorMessage = "401"
                )
            ),
            activeBatchTaskIds = setOf("1", "2"),
            batchCompletionToken = 1L,
            hasUnacknowledgedErrors = true
        )
        assertEquals(CloudTopBarIndicatorState.CompletedWithErrors, completedWithErrors.indicatorState)
        assertEquals(0.6f, completedWithErrors.overallProgress!!, 0.001f)
        assertEquals(1200L, completedWithErrors.batchDownloadedBytes)
        assertEquals(2000L, completedWithErrors.batchTotalBytes)
    }

    @Test
    fun queueStore_persistsAndReconcilesColdStartToPausedWithDiskBytesAndOrphanCleanup() {
        val tempDir = Files.createTempDirectory("aperire_cloud_queue_test").toFile()
        try {
            val store = CloudImportQueueStore(tempDir)
            store.partsDir.mkdirs()

            val downloadingPart = store.partFileFor("task_dl").apply { writeBytes(ByteArray(320)) }
            val completedStrayPart = store.partFileFor("task_done").apply { writeBytes(ByteArray(64)) }
            val orphanPart = store.partFileFor("task_orphan").apply { writeBytes(ByteArray(128)) }

            val src = CloudImportSource(CloudServiceType.WebDAV, "/Books/book.epub", "/Books/book.epub")
            val initialState = PersistedCloudQueueState(
                tasks = listOf(
                    CloudDownloadTask(
                        taskId = "task_dl",
                        fileName = "book.epub",
                        displayTitle = "book",
                        source = src,
                        totalBytes = 1000L,
                        downloadedBytes = 100L,
                        status = CloudDownloadStatus.Downloading,
                        targetCategoryIds = listOf(3L, 7L)
                    ),
                    CloudDownloadTask(
                        taskId = "task_fail",
                        fileName = "fail.epub",
                        displayTitle = "fail",
                        source = src.copy(remoteIdOrPath = "/Books/fail.epub"),
                        totalBytes = 500L,
                        downloadedBytes = 0L,
                        status = CloudDownloadStatus.Failed,
                        errorMessage = "HTTP 503"
                    ),
                    CloudDownloadTask(
                        taskId = "task_done",
                        fileName = "done.epub",
                        displayTitle = "done",
                        source = src.copy(remoteIdOrPath = "/Books/done.epub"),
                        totalBytes = 800L,
                        downloadedBytes = 800L,
                        status = CloudDownloadStatus.Completed,
                        importedBookId = 42L
                    )
                ),
                activeBatchTaskIds = listOf("task_dl", "task_fail", "task_done"),
                hasUnacknowledgedErrors = true
            )

            store.save(initialState)
            val loaded = store.load()
            assertEquals(3, loaded.tasks.size)
            assertEquals(listOf(3L, 7L), loaded.tasks[0].targetCategoryIds)

            val reconciled = store.reconcileForColdStart(loaded)
            val restoredDl = reconciled.tasks.first { it.taskId == "task_dl" }
            val restoredFail = reconciled.tasks.first { it.taskId == "task_fail" }
            val restoredDone = reconciled.tasks.first { it.taskId == "task_done" }

            assertEquals(CloudDownloadStatus.Paused, restoredDl.status)
            assertEquals(320L, restoredDl.downloadedBytes)
            assertEquals(CloudDownloadStatus.Failed, restoredFail.status)
            assertEquals("HTTP 503", restoredFail.errorMessage)
            assertEquals(CloudDownloadStatus.Completed, restoredDone.status)
            assertEquals(42L, restoredDone.importedBookId)
            assertTrue(reconciled.hasUnacknowledgedErrors)

            assertTrue(downloadingPart.exists())
            assertFalse(completedStrayPart.exists())
            assertFalse(orphanPart.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun cloudScanMemoryCache_supports5MinFreshSwrLocalRefilterAndAccountInvalidation() {
        val cache = CloudScanMemoryCache(freshTtlMillis = 5L * 60L * 1000L)
        val dir = CloudScanDirectory(
            id = "WebDAV:/Books",
            serviceType = CloudServiceType.WebDAV,
            remotePathOrId = "/Books",
            displayName = "Books",
            displayPath = "/Books"
        )
        val epubBook = CloudScannedBook(
            source = CloudImportSource(CloudServiceType.WebDAV, "/Books/a.epub", "/Books/a.epub"),
            name = "a.epub",
            size = 200_000L,
            lastModifiedMillis = 1000L,
            directoryDisplayName = "/Books",
            boundDirectoryId = dir.id
        )
        val tinyTxtBook = CloudScannedBook(
            source = CloudImportSource(CloudServiceType.WebDAV, "/Books/note.txt", "/Books/note.txt"),
            name = "note.txt",
            size = 10_000L,
            lastModifiedMillis = 1000L,
            directoryDisplayName = "/Books",
            boundDirectoryId = dir.id
        )

        cache.put(
            CloudCachedDirectoryBucket(
                directoryId = dir.id,
                serviceType = CloudServiceType.WebDAV,
                accountFingerprint = "https://dav.example/|alice",
                rawFiles = listOf(epubBook, tinyTxtBook),
                scannedAtMillis = 10_000L
            )
        )

        val fingerprints = mapOf(CloudServiceType.WebDAV to "https://dav.example/|alice")

        // 1. 5 分钟内直接 Fresh 命中，且本地改最小大小/扩展名过滤立即生效
        val freshLookup = cache.lookup(
            directories = listOf(dir),
            accountFingerprints = fingerprints,
            supportedExtensions = setOf("epub", "txt"),
            minFileSizeKb = 50,
            nowMillis = 10_000L + 4L * 60L * 1000L
        )
        assertTrue(freshLookup.hasAllFresh)
        assertEquals(listOf("a.epub"), freshLookup.cachedBooks.map { it.name })

        val refilteredLookup = cache.lookup(
            directories = listOf(dir),
            accountFingerprints = fingerprints,
            supportedExtensions = setOf("epub", "txt"),
            minFileSizeKb = 0,
            nowMillis = 10_000L + 4L * 60L * 1000L
        )
        assertTrue(refilteredLookup.hasAllFresh)
        assertEquals(listOf("a.epub", "note.txt"), refilteredLookup.cachedBooks.map { it.name })

        // 2. 超过 5 分钟进入 SWR：仍立刻返回 cachedBooks，同时标记为 stale 需要后台刷新
        val staleLookup = cache.lookup(
            directories = listOf(dir),
            accountFingerprints = fingerprints,
            supportedExtensions = setOf("epub"),
            minFileSizeKb = 0,
            nowMillis = 10_000L + 6L * 60L * 1000L
        )
        assertFalse(staleLookup.hasAllFresh)
        assertTrue(staleLookup.hasAnyCached)
        assertEquals(setOf(dir.id), staleLookup.staleDirectoryIds)
        assertEquals(listOf("a.epub"), staleLookup.cachedBooks.map { it.name })

        // 3. 切换账号指纹立即失效为 missing
        val changedAccount = cache.lookup(
            directories = listOf(dir),
            accountFingerprints = mapOf(CloudServiceType.WebDAV to "https://dav.example/|bob"),
            supportedExtensions = setOf("epub"),
            minFileSizeKb = 0,
            nowMillis = 10_000L + 1_000L
        )
        assertFalse(changedAccount.hasAnyCached)
        assertEquals(setOf(dir.id), changedAccount.missingDirectoryIds)
    }

    @Test
    fun selectionCoordinator_blocksDuplicateSelectionForActiveCloudTransfers() {
        val coordinator = BookImportSelectionCoordinator()
        val activeSrc = CloudImportSource(CloudServiceType.WebDAV, "/Books/downloading.epub", "/Books/downloading.epub")
        val failedSrc = CloudImportSource(CloudServiceType.WebDAV, "/Books/failed.epub", "/Books/failed.epub")
        val normalSrc = CloudImportSource(CloudServiceType.WebDAV, "/Books/new.epub", "/Books/new.epub")

        coordinator.applyTransferOverlays(
            mapOf(
                activeSrc.canonicalUri to CloudTransferOverlay(CloudDownloadStatus.Downloading, 0.4f),
                failedSrc.canonicalUri to CloudTransferOverlay(CloudDownloadStatus.Failed, 0f)
            )
        )

        val candidates = listOf(
            ImportCandidateBook(
                uriString = activeSrc.canonicalUri,
                name = "downloading.epub",
                size = 1000L,
                sourceType = ImportSourceFilter.WebDAV,
                cloudSource = activeSrc
            ),
            ImportCandidateBook(
                uriString = failedSrc.canonicalUri,
                name = "failed.epub",
                size = 1000L,
                sourceType = ImportSourceFilter.WebDAV,
                cloudSource = failedSrc
            ),
            ImportCandidateBook(
                uriString = normalSrc.canonicalUri,
                name = "new.epub",
                size = 1000L,
                sourceType = ImportSourceFilter.WebDAV,
                cloudSource = normalSrc
            )
        )

        coordinator.applyDirectoryScanResult(
            DirectoryScanInternalStage.Ready(
                standaloneBooks = emptyList(),
                groups = listOf(ImportCandidateGroup("/Books", candidates, CloudServiceType.WebDAV))
            )
        )

        val snap = coordinator.snapshot.value
        assertFalse(activeSrc.canonicalUri in snap.selectedUris)
        assertTrue(failedSrc.canonicalUri in snap.selectedUris)
        assertTrue(normalSrc.canonicalUri in snap.selectedUris)

        // 尝试手动勾选正在下载中的书会被忽略
        coordinator.toggleBook(activeSrc.canonicalUri, true)
        assertFalse(activeSrc.canonicalUri in coordinator.snapshot.value.selectedUris)

        // 当下载完成时，对应条目自动变为已在书架并保持不可选
        coordinator.applyTransferOverlays(
            mapOf(
                activeSrc.canonicalUri to CloudTransferOverlay(CloudDownloadStatus.Completed, 1f),
                normalSrc.canonicalUri to CloudTransferOverlay(CloudDownloadStatus.Downloading, 0.1f)
            )
        )
        val afterUpdate = coordinator.snapshot.value
        assertFalse(normalSrc.canonicalUri in afterUpdate.selectedUris)
        val updatedBooks = (afterUpdate.directoryStage as DirectoryScanInternalStage.Ready).groups.first().books
        assertTrue(updatedBooks.first { it.uriString == activeSrc.canonicalUri }.isAlreadyInBookshelf)
    }
}
