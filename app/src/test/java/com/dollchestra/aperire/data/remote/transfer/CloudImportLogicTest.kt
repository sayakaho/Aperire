package com.dollchestra.aperire.data.remote.transfer

import com.dollchestra.aperire.data.remote.webdav.parseWebDavPropfindXml
import com.dollchestra.aperire.domain.book.extractLocalRelativeSubdirectories
import com.dollchestra.aperire.domain.library.CloudImportSource
import com.dollchestra.aperire.domain.library.CloudScanDirectory
import com.dollchestra.aperire.domain.library.CloudTopBarIndicatorState
import com.dollchestra.aperire.domain.library.CloudTransferDirection
import com.dollchestra.aperire.domain.library.CloudTransferSnapshot
import com.dollchestra.aperire.domain.library.CloudTransferStatus
import com.dollchestra.aperire.domain.library.CloudTransferTask
import com.dollchestra.aperire.domain.library.CloudUploadDestination
import com.dollchestra.aperire.domain.library.ImportSourceFilter
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.ui.library.BookImportSelectionCoordinator
import com.dollchestra.aperire.ui.library.CloudTransferOverlay
import com.dollchestra.aperire.ui.library.DirectoryScanInternalStage
import com.dollchestra.aperire.ui.library.ImportCandidateBook
import com.dollchestra.aperire.ui.library.ImportCandidateGroup
import com.dollchestra.aperire.ui.library.buildCloudTransferOverlayMap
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
    fun transferSnapshot_resolvesBidirectionalTopBarIndicatorStatesAndProgress() {
        val src = CloudImportSource(CloudServiceType.WebDAV, "/Books/a.epub", "/Books/a.epub")
        val uploadDest = CloudUploadDestination(CloudServiceType.WebDAV, "/Books", "/Books")

        val hidden = CloudTransferSnapshot()
        assertEquals(CloudTopBarIndicatorState.Hidden, hidden.indicatorState)
        assertNull(hidden.overallProgress)

        val downloading = CloudTransferSnapshot(
            tasks = listOf(
                CloudTransferTask(
                    taskId = "1",
                    direction = CloudTransferDirection.Download,
                    fileName = "a.epub",
                    displayTitle = "a",
                    serviceType = CloudServiceType.WebDAV,
                    source = src,
                    totalBytes = 1000L,
                    transferredBytes = 500L,
                    status = CloudTransferStatus.Downloading
                ),
                CloudTransferTask(
                    taskId = "2",
                    direction = CloudTransferDirection.Download,
                    fileName = "b.epub",
                    displayTitle = "b",
                    serviceType = CloudServiceType.WebDAV,
                    source = src.copy(remoteIdOrPath = "/Books/b.epub"),
                    totalBytes = 1000L,
                    transferredBytes = 1000L,
                    status = CloudTransferStatus.Completed
                )
            ),
            activeBatchTaskIds = setOf("1", "2")
        )
        assertEquals(CloudTopBarIndicatorState.Downloading, downloading.indicatorState)
        assertEquals(0.75f, downloading.overallProgress!!, 0.001f)
        assertTrue(downloading.isForegroundServiceActive)

        val uploadingTask = CloudTransferTask(
            taskId = "3",
            direction = CloudTransferDirection.Upload,
            fileName = "c.epub",
            displayTitle = "c",
            serviceType = CloudServiceType.WebDAV,
            uploadDestination = uploadDest,
            bookId = 10L,
            localFileUri = "/sandbox/c.epub",
            totalBytes = 1000L,
            transferredBytes = 250L,
            status = CloudTransferStatus.Uploading
        )
        val uploadingOnly = CloudTransferSnapshot(
            tasks = listOf(uploadingTask),
            activeBatchTaskIds = setOf("3")
        )
        assertEquals(CloudTopBarIndicatorState.Uploading, uploadingOnly.indicatorState)
        assertEquals(0.25f, uploadingOnly.overallProgress!!, 0.001f)

        val bidirectional = CloudTransferSnapshot(
            tasks = listOf(downloading.tasks[0], uploadingTask),
            activeBatchTaskIds = setOf("1", "3")
        )
        assertEquals(CloudTopBarIndicatorState.Bidirectional, bidirectional.indicatorState)

        val paused = downloading.copy(
            tasks = downloading.tasks.map {
                if (it.taskId == "1") it.copy(status = CloudTransferStatus.Paused) else it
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
                    status = CloudTransferStatus.Failed,
                    transferredBytes = 200L,
                    errorMessage = "401"
                )
            ),
            activeBatchTaskIds = setOf("1", "2"),
            batchCompletionToken = 1L,
            hasUnacknowledgedErrors = true
        )
        assertEquals(CloudTopBarIndicatorState.CompletedWithErrors, completedWithErrors.indicatorState)
        assertEquals(0.6f, completedWithErrors.overallProgress!!, 0.001f)
        assertEquals(1200L, completedWithErrors.batchTransferredBytes)
        assertEquals(2000L, completedWithErrors.batchTotalBytes)
    }

    @Test
    fun queueStore_persistsAndReconcilesColdStartForDownloadAndUploadTasks() {
        val tempDir = Files.createTempDirectory("aperire_cloud_queue_test").toFile()
        try {
            val store = CloudTransferQueueStore(tempDir)
            store.partsDir.mkdirs()

            val downloadingPart = store.partFileFor("task_dl").apply { writeBytes(ByteArray(320)) }
            val completedStrayPart = store.partFileFor("task_done").apply { writeBytes(ByteArray(64)) }
            val orphanPart = store.partFileFor("task_orphan").apply { writeBytes(ByteArray(128)) }

            val src = CloudImportSource(CloudServiceType.WebDAV, "/Books/book.epub", "/Books/book.epub")
            val dest = CloudUploadDestination(CloudServiceType.WebDAV, "/Uploads", "/Uploads")
            val initialState = PersistedCloudQueueState(
                tasks = listOf(
                    CloudTransferTask(
                        taskId = "task_dl",
                        direction = CloudTransferDirection.Download,
                        fileName = "book.epub",
                        displayTitle = "book",
                        serviceType = CloudServiceType.WebDAV,
                        source = src,
                        totalBytes = 1000L,
                        transferredBytes = 100L,
                        status = CloudTransferStatus.Downloading,
                        targetCategoryIds = listOf(3L, 7L)
                    ),
                    CloudTransferTask(
                        taskId = "task_ul",
                        direction = CloudTransferDirection.Upload,
                        fileName = "local.epub",
                        displayTitle = "local",
                        serviceType = CloudServiceType.WebDAV,
                        uploadDestination = dest,
                        bookId = 99L,
                        localFileUri = "/sandbox/local.epub",
                        totalBytes = 2048L,
                        transferredBytes = 1024L,
                        status = CloudTransferStatus.Uploading
                    ),
                    CloudTransferTask(
                        taskId = "task_fail",
                        direction = CloudTransferDirection.Download,
                        fileName = "fail.epub",
                        displayTitle = "fail",
                        serviceType = CloudServiceType.WebDAV,
                        source = src.copy(remoteIdOrPath = "/Books/fail.epub"),
                        totalBytes = 500L,
                        transferredBytes = 0L,
                        status = CloudTransferStatus.Failed,
                        errorMessage = "HTTP 503"
                    ),
                    CloudTransferTask(
                        taskId = "task_done",
                        direction = CloudTransferDirection.Download,
                        fileName = "done.epub",
                        displayTitle = "done",
                        serviceType = CloudServiceType.WebDAV,
                        source = src.copy(remoteIdOrPath = "/Books/done.epub"),
                        totalBytes = 800L,
                        transferredBytes = 800L,
                        status = CloudTransferStatus.Completed,
                        bookId = 42L
                    )
                ),
                activeBatchTaskIds = listOf("task_dl", "task_ul", "task_fail", "task_done"),
                hasUnacknowledgedErrors = true
            )

            store.save(initialState)
            val loaded = store.load()
            assertEquals(4, loaded.tasks.size)
            assertEquals(listOf(3L, 7L), loaded.tasks[0].targetCategoryIds)

            val reconciled = store.reconcileForColdStart(loaded)
            val restoredDl = reconciled.tasks.first { it.taskId == "task_dl" }
            val restoredUl = reconciled.tasks.first { it.taskId == "task_ul" }
            val restoredFail = reconciled.tasks.first { it.taskId == "task_fail" }
            val restoredDone = reconciled.tasks.first { it.taskId == "task_done" }

            assertEquals(CloudTransferStatus.Paused, restoredDl.status)
            assertEquals(320L, restoredDl.transferredBytes)
            assertEquals(CloudTransferStatus.Paused, restoredUl.status)
            assertEquals(0L, restoredUl.transferredBytes)
            assertEquals(CloudTransferStatus.Failed, restoredFail.status)
            assertEquals("HTTP 503", restoredFail.errorMessage)
            assertEquals(CloudTransferStatus.Completed, restoredDone.status)
            assertEquals(42L, restoredDone.bookId)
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
                activeSrc.canonicalUri to CloudTransferOverlay(CloudTransferStatus.Downloading, 0.4f),
                failedSrc.canonicalUri to CloudTransferOverlay(CloudTransferStatus.Failed, 0f)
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
                activeSrc.canonicalUri to CloudTransferOverlay(CloudTransferStatus.Completed, 1f),
                normalSrc.canonicalUri to CloudTransferOverlay(CloudTransferStatus.Downloading, 0.1f)
            )
        )
        val afterUpdate = coordinator.snapshot.value
        assertFalse(normalSrc.canonicalUri in afterUpdate.selectedUris)
        val updatedBooks = (afterUpdate.directoryStage as DirectoryScanInternalStage.Ready).groups.first().books
        assertTrue(updatedBooks.first { it.uriString == activeSrc.canonicalUri }.isAlreadyInBookshelf)
    }

    @Test
    fun extractLocalRelativeSubdirectories_handlesSafTreeScanRootFallbackAndSanitization() {
        // 1. SAF tree + document：直接剥离 tree 根前缀还原多级相对子目录
        val treeNestedUri =
            "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2F%E8%BD%BB%E5%B0%8F%E8%AF%B4%2F%E6%9D%B1%E9%87%8E%2Fnovel.epub"
        assertEquals(
            listOf("轻小说", "東野"),
            extractLocalRelativeSubdirectories(treeNestedUri)
        )

        // 2. 位于 SAF tree 根目录本身的文件 -> 空列表（不重复嵌套根目录）
        val treeRootFileUri =
            "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2Froot.epub"
        assertEquals(emptyList<String>(), extractLocalRelativeSubdirectories(treeRootFileUri))

        // 3. 单文件 SAF URI 命中扫描根 -> 还原相对于最深扫描根的多级子目录
        val scanDirs = listOf(
            "content://com.android.externalstorage.documents/tree/primary%3ABooks",
            "content://com.android.externalstorage.documents/tree/primary%3ABooks%2FArchive"
        )
        val singleMatchedUri =
            "content://com.android.externalstorage.documents/document/primary%3ABooks%2FArchive%2F2026%2FSciFi%2Fa.epub"
        assertEquals(
            listOf("2026", "SciFi"),
            extractLocalRelativeSubdirectories(singleMatchedUri, scanDirs)
        )

        // 4. 单文件 SAF URI 未命中扫描根 -> 仅回退保留 1 级直接父目录
        val singleUnmatchedUri =
            "content://com.android.externalstorage.documents/document/primary%3ADownload%2F%E7%A7%91%E5%B9%BB%2Fa.epub"
        assertEquals(
            listOf("科幻"),
            extractLocalRelativeSubdirectories(singleUnmatchedUri, scanDirs)
        )

        // 5. media / 云端来源 -> 空列表
        assertEquals(
            emptyList<String>(),
            extractLocalRelativeSubdirectories("content://media/external/file/1234")
        )
        assertEquals(
            emptyList<String>(),
            extractLocalRelativeSubdirectories("webdav://Books/a.epub")
        )

        // 6. CloudUploadDestination 展示路径正确拼接多级目录
        val webDavDest = CloudUploadDestination(
            serviceType = CloudServiceType.WebDAV,
            parentRemoteIdOrPath = "/Books",
            directoryDisplayPath = "/Books",
            relativeSubdirectories = listOf("轻小说", "東野")
        )
        assertEquals("/Books/轻小说/東野", webDavDest.resolveDisplayDirectory())
        assertEquals("/Books/轻小说/東野/novel.epub", webDavDest.resolveDisplayPath("novel.epub"))

        val driveDest = CloudUploadDestination(
            serviceType = CloudServiceType.GoogleDrive,
            parentRemoteIdOrPath = "root",
            directoryDisplayPath = "My Drive",
            relativeSubdirectories = listOf("轻小说", "東野")
        )
        assertEquals("My Drive / 轻小说 / 東野", driveDest.resolveDisplayDirectory())
        assertEquals("My Drive / 轻小说 / 東野 / novel.epub", driveDest.resolveDisplayPath("novel.epub"))
    }

    @Test
    fun localImportTasks_resolveIndicatorProgressColdStartAndSelectionOverlay() {
        val localQueued = CloudTransferTask(
            taskId = "local_1",
            direction = CloudTransferDirection.LocalImport,
            fileName = "first.epub",
            displayTitle = "first",
            serviceType = null,
            localFileUri = "content://tree/books/first.epub",
            knownLastModified = 12345L,
            isReference = true,
            totalBytes = 1000L,
            transferredBytes = 0L,
            status = CloudTransferStatus.Importing,
            targetCategoryIds = listOf(5L)
        )
        val localSecond = CloudTransferTask(
            taskId = "local_2",
            direction = CloudTransferDirection.LocalImport,
            fileName = "second.epub",
            displayTitle = "second",
            serviceType = null,
            localFileUri = "content://tree/books/second.epub",
            totalBytes = 1000L,
            transferredBytes = 0L,
            status = CloudTransferStatus.Queued
        )

        val initialLocalBatch = CloudTransferSnapshot(
            tasks = listOf(localQueued, localSecond),
            activeBatchTaskIds = setOf("local_1", "local_2")
        )
        assertEquals(CloudTopBarIndicatorState.Importing, initialLocalBatch.indicatorState)
        assertNull(localQueued.progress)
        assertNull(initialLocalBatch.overallProgress)
        assertEquals(0L, initialLocalBatch.batchTransferredBytes)
        assertEquals(2000L, initialLocalBatch.batchTotalBytes)

        val halfDoneLocalBatch = CloudTransferSnapshot(
            tasks = listOf(
                localQueued.copy(status = CloudTransferStatus.Completed, transferredBytes = 1000L, bookId = 7L),
                localSecond.copy(status = CloudTransferStatus.Importing)
            ),
            activeBatchTaskIds = setOf("local_1", "local_2")
        )
        assertEquals(CloudTopBarIndicatorState.Importing, halfDoneLocalBatch.indicatorState)
        assertEquals(0.5f, halfDoneLocalBatch.overallProgress!!, 0.001f)
        assertEquals(1000L, halfDoneLocalBatch.batchTransferredBytes)

        val uploadTask = CloudTransferTask(
            taskId = "ul_1",
            direction = CloudTransferDirection.Upload,
            fileName = "c.epub",
            displayTitle = "c",
            serviceType = CloudServiceType.WebDAV,
            uploadDestination = CloudUploadDestination(CloudServiceType.WebDAV, "/Books", "/Books"),
            bookId = 10L,
            localFileUri = "/sandbox/c.epub",
            totalBytes = 1000L,
            transferredBytes = 200L,
            status = CloudTransferStatus.Uploading
        )
        val mixedWithUpload = CloudTransferSnapshot(
            tasks = listOf(localQueued, uploadTask),
            activeBatchTaskIds = setOf("local_1", "ul_1")
        )
        assertEquals(CloudTopBarIndicatorState.Bidirectional, mixedWithUpload.indicatorState)

        // Cold-start reconciliation turns running local imports into Paused with zeroed transferredBytes
        val tempDir = Files.createTempDirectory("aperire_local_queue_test").toFile()
        try {
            val store = CloudTransferQueueStore(tempDir)
            store.save(
                PersistedCloudQueueState(
                    tasks = listOf(localQueued, localSecond),
                    activeBatchTaskIds = listOf("local_1", "local_2")
                )
            )
            val reconciled = store.reconcileForColdStart(store.load())
            assertEquals(2, reconciled.tasks.size)
            val restored = reconciled.tasks.first { it.taskId == "local_1" }
            assertEquals(CloudTransferDirection.LocalImport, restored.direction)
            assertNull(restored.serviceType)
            assertEquals(CloudTransferStatus.Paused, restored.status)
            assertEquals(0L, restored.transferredBytes)
            assertEquals(12345L, restored.knownLastModified)
            assertTrue(restored.isReference)
            assertEquals(listOf(5L), restored.targetCategoryIds)
        } finally {
            tempDir.deleteRecursively()
        }

        // Overlay map & selection coordinator cover both scanned and manually picked local candidates
        val overlays = buildCloudTransferOverlayMap(halfDoneLocalBatch)
        val coordinator = BookImportSelectionCoordinator()
        coordinator.applyTransferOverlays(overlays)
        coordinator.appendManualBooks(
            listOf(
                ImportCandidateBook(
                    uriString = "content://tree/books/second.epub",
                    name = "second.epub",
                    size = 1000L,
                    sourceType = ImportSourceFilter.Local
                )
            )
        )
        coordinator.applyDirectoryScanResult(
            DirectoryScanInternalStage.Ready(
                standaloneBooks = listOf(
                    ImportCandidateBook(
                        uriString = "content://tree/books/first.epub",
                        name = "first.epub",
                        size = 1000L,
                        sourceType = ImportSourceFilter.Local
                    ),
                    ImportCandidateBook(
                        uriString = "content://tree/books/third.epub",
                        name = "third.epub",
                        size = 1000L,
                        sourceType = ImportSourceFilter.Local
                    )
                ),
                groups = emptyList()
            )
        )

        val snap = coordinator.snapshot.value
        assertEquals(setOf("content://tree/books/third.epub"), snap.selectedUris)
        assertTrue(snap.manualBooks.first().isInActiveTransfer)
        val scannedFirst = (snap.directoryStage as DirectoryScanInternalStage.Ready).standaloneBooks
            .first { it.uriString == "content://tree/books/first.epub" }
        assertTrue(scannedFirst.isAlreadyInBookshelf)
    }
}
