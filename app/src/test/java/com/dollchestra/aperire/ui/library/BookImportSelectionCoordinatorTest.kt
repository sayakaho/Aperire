package com.dollchestra.aperire.ui.library

import com.dollchestra.aperire.domain.library.CloudImportSource
import com.dollchestra.aperire.domain.library.CloudTransferDirection
import com.dollchestra.aperire.domain.library.CloudTransferSnapshot
import com.dollchestra.aperire.domain.library.CloudTransferStatus
import com.dollchestra.aperire.domain.library.CloudTransferTask
import com.dollchestra.aperire.domain.library.ImportSourceFilter
import com.dollchestra.aperire.domain.system.CloudServiceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookImportSelectionCoordinatorTest {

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

        coordinator.toggleBook(activeSrc.canonicalUri, true)
        assertFalse(activeSrc.canonicalUri in coordinator.snapshot.value.selectedUris)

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
    fun localImportTasks_applyTransferOverlayToScannedAndManualCandidates() {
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
        val halfDoneLocalBatch = CloudTransferSnapshot(
            tasks = listOf(
                localQueued.copy(status = CloudTransferStatus.Completed, transferredBytes = 1000L, bookId = 7L),
                localSecond.copy(status = CloudTransferStatus.Importing)
            ),
            activeBatchTaskIds = setOf("local_1", "local_2")
        )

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
