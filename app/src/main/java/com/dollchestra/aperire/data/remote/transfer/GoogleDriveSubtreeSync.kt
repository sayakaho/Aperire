package com.dollchestra.aperire.data.remote.transfer

import com.dollchestra.aperire.data.remote.google.DriveChangeItem
import com.dollchestra.aperire.data.remote.google.DriveChildrenPageRequest
import com.dollchestra.aperire.data.remote.google.DriveChildrenPageResult
import com.dollchestra.aperire.data.remote.google.GoogleDriveClient
import com.dollchestra.aperire.domain.library.CloudImportSource
import com.dollchestra.aperire.domain.library.CloudScanDirectory
import com.dollchestra.aperire.domain.system.CloudServiceType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import com.dollchestra.aperire.data.remote.RemoteFileEntry

internal sealed interface DriveDeltaApplyOutcome {
    data object RequireFullRescan : DriveDeltaApplyOutcome
    data class Applied(
        val updatedFolders: List<TrackedDriveFolder>,
        val updatedFiles: List<CloudScannedBook>,
        val newlyEnteredFolderIds: List<String>,
        val folderDisplayPaths: Map<String, String>,
        val folderDepths: Map<String, Int>,
    ) : DriveDeltaApplyOutcome
}

internal fun applyDriveChangesToSubtree(
    boundDirectoryId: String,
    canonicalRootId: String,
    rootDisplayPath: String,
    existingFolders: List<TrackedDriveFolder>,
    existingFiles: List<CloudScannedBook>,
    changes: List<DriveChangeItem>,
    maxDepth: Int,
    serviceType: CloudServiceType = CloudServiceType.GoogleDrive,
): DriveDeltaApplyOutcome {
    val foldersById = LinkedHashMap<String, TrackedDriveFolder>(existingFolders.size)
    existingFolders.forEach { foldersById[it.id] = it }
    if (canonicalRootId !in foldersById) return DriveDeltaApplyOutcome.RequireFullRescan

    val filesById = LinkedHashMap<String, CloudScannedBook>(existingFiles.size)
    existingFiles.forEach { filesById[it.source.remoteIdOrPath] = it }
    val originallyTrackedIds = HashSet(foldersById.keys)

    if (!applyDriveRemovals(canonicalRootId, changes, foldersById, filesById)) {
        return DriveDeltaApplyOutcome.RequireFullRescan
    }

    val newlyEntered = applyDriveFolderChanges(
        canonicalRootId = canonicalRootId,
        changes = changes,
        foldersById = foldersById,
        originallyTrackedIds = originallyTrackedIds,
        maxDepth = maxDepth,
    )

    val rebuilt = rebuildReachableDriveTree(
        canonicalRootId = canonicalRootId,
        rootDisplayPath = rootDisplayPath,
        foldersById = foldersById,
        maxDepth = maxDepth,
    )

    val prunedFiles = pruneAndRefreshExistingFiles(filesById, rebuilt.displayPaths)
    applyDriveFileChanges(
        boundDirectoryId = boundDirectoryId,
        changes = changes,
        displayPaths = rebuilt.displayPaths,
        filesById = prunedFiles,
        serviceType = serviceType,
    )

    val validNewlyEntered = newlyEntered.filter { id ->
        val depth = rebuilt.depths[id]
        depth != null && depth < maxDepth
    }
    return DriveDeltaApplyOutcome.Applied(
        updatedFolders = rebuilt.folders,
        updatedFiles = prunedFiles.values.toList(),
        newlyEnteredFolderIds = validNewlyEntered,
        folderDisplayPaths = rebuilt.displayPaths,
        folderDepths = rebuilt.depths,
    )
}

private fun applyDriveRemovals(
    canonicalRootId: String,
    changes: List<DriveChangeItem>,
    foldersById: MutableMap<String, TrackedDriveFolder>,
    filesById: MutableMap<String, CloudScannedBook>,
): Boolean {
    for (change in changes) {
        if (change.removed || change.trashed) {
            if (change.fileId == canonicalRootId) return false
            foldersById.remove(change.fileId)
            filesById.remove(change.fileId)
        }
    }
    return true
}

private fun applyDriveFolderChanges(
    canonicalRootId: String,
    changes: List<DriveChangeItem>,
    foldersById: MutableMap<String, TrackedDriveFolder>,
    originallyTrackedIds: Set<String>,
    maxDepth: Int,
): Set<String> {
    val activeFolderChanges = changes.filter {
        !it.removed && !it.trashed && it.isDirectory && it.fileId != canonicalRootId
    }
    val newlyEntered = LinkedHashSet<String>()
    repeat(maxDepth + 1) {
        var attachedAny = false
        for (change in activeFolderChanges) {
            if (applySingleFolderChange(change, foldersById, originallyTrackedIds, newlyEntered)) {
                attachedAny = true
            }
        }
        if (!attachedAny) return newlyEntered
    }
    return newlyEntered
}

private fun applySingleFolderChange(
    change: DriveChangeItem,
    foldersById: MutableMap<String, TrackedDriveFolder>,
    originallyTrackedIds: Set<String>,
    newlyEntered: MutableSet<String>,
): Boolean {
    val existing = foldersById[change.fileId]
    val matchingParent = change.parents.firstOrNull { pid ->
        pid != change.fileId && pid in foldersById
    }
    if (matchingParent == null) {
        if (existing != null) foldersById.remove(change.fileId)
        return false
    }
    val newName = change.name ?: existing?.name ?: return false
    val parentDepth = foldersById[matchingParent]?.depth ?: 0
    val updated = TrackedDriveFolder(
        id = change.fileId,
        parentId = matchingParent,
        name = newName,
        depth = parentDepth + 1
    )
    if (existing == null) {
        foldersById[change.fileId] = updated
        if (change.fileId !in originallyTrackedIds) {
            newlyEntered.add(change.fileId)
        }
        return true
    }
    if (existing != updated) {
        foldersById[change.fileId] = updated
        return true
    }
    return false
}

private fun pruneAndRefreshExistingFiles(
    filesById: Map<String, CloudScannedBook>,
    displayPaths: Map<String, String>,
): MutableMap<String, CloudScannedBook> {
    val pruned = LinkedHashMap<String, CloudScannedBook>(filesById.size)
    for ((fileId, book) in filesById) {
        val parentDisplayPath = book.parentFolderId?.let(displayPaths::get) ?: continue
        pruned[fileId] = if (book.directoryDisplayName == parentDisplayPath) {
            book
        } else {
            val updatedDisplayPath = "${parentDisplayPath.trimEnd('/')}/${book.name}"
            book.copy(
                directoryDisplayName = parentDisplayPath,
                source = book.source.copy(displayPath = updatedDisplayPath)
            )
        }
    }
    return pruned
}

private fun applyDriveFileChanges(
    boundDirectoryId: String,
    changes: List<DriveChangeItem>,
    displayPaths: Map<String, String>,
    filesById: MutableMap<String, CloudScannedBook>,
    serviceType: CloudServiceType,
) {
    val activeFileChanges = changes.filter { !it.removed && !it.trashed && !it.isDirectory }
    for (change in activeFileChanges) {
        applySingleFileChange(boundDirectoryId, change, displayPaths, filesById, serviceType)
    }
}

private fun applySingleFileChange(
    boundDirectoryId: String,
    change: DriveChangeItem,
    displayPaths: Map<String, String>,
    filesById: MutableMap<String, CloudScannedBook>,
    serviceType: CloudServiceType,
) {
    if (change.isGoogleWorkspaceDoc) {
        filesById.remove(change.fileId)
        return
    }
    val parentId = change.parents.firstOrNull { it in displayPaths }
    if (parentId == null) {
        filesById.remove(change.fileId)
        return
    }
    val name = change.name ?: filesById[change.fileId]?.name ?: return
    val parentDisplayPath = displayPaths.getValue(parentId)
    val itemDisplayPath = "${parentDisplayPath.trimEnd('/')}/$name"
    filesById[change.fileId] = CloudScannedBook(
        source = CloudImportSource(
            serviceType = serviceType,
            remoteIdOrPath = change.fileId,
            displayPath = itemDisplayPath,
        ),
        name = name,
        size = change.size,
        lastModifiedMillis = change.lastModifiedMillis,
        directoryDisplayName = parentDisplayPath,
        boundDirectoryId = boundDirectoryId,
        parentFolderId = parentId,
    )
}

private data class RebuiltDriveTree(
    val folders: List<TrackedDriveFolder>,
    val displayPaths: Map<String, String>,
    val depths: Map<String, Int>,
)

private fun rebuildReachableDriveTree(
    canonicalRootId: String,
    rootDisplayPath: String,
    foldersById: Map<String, TrackedDriveFolder>,
    maxDepth: Int,
): RebuiltDriveTree {
    val childrenByParent = HashMap<String, MutableList<TrackedDriveFolder>>()
    for (folder in foldersById.values) {
        val pid = folder.parentId ?: continue
        childrenByParent.getOrPut(pid) { ArrayList() }.add(folder)
    }

    val reachable = ArrayList<TrackedDriveFolder>()
    val displayPaths = HashMap<String, String>()
    val depths = HashMap<String, Int>()
    val visited = HashSet<String>()
    val queue = ArrayDeque<TrackedDriveFolder>()

    val rootNode = TrackedDriveFolder(
        id = canonicalRootId,
        parentId = null,
        name = rootDisplayPath,
        depth = 0
    )
    visited.add(canonicalRootId)
    displayPaths[canonicalRootId] = rootDisplayPath
    depths[canonicalRootId] = 0
    reachable.add(rootNode)
    queue.add(rootNode)

    while (queue.isNotEmpty()) {
        val current = queue.removeFirst()
        if (current.depth >= maxDepth) continue
        val parentPath = displayPaths.getValue(current.id)
        for (child in childrenByParent[current.id].orEmpty()) {
            if (!visited.add(child.id)) continue
            val nextDepth = current.depth + 1
            val calibrated = child.copy(depth = nextDepth)
            displayPaths[child.id] = "${parentPath.trimEnd('/')}/${child.name}"
            depths[child.id] = nextDepth
            reachable.add(calibrated)
            queue.add(calibrated)
        }
    }

    return RebuiltDriveTree(
        folders = reachable,
        displayPaths = displayPaths,
        depths = depths,
    )
}

internal class DriveBatchCrawlContext(
    val googleDriveClient: GoogleDriveClient,
    val accessToken: String,
    val boundDirectory: CloudScanDirectory,
    val semaphore: Semaphore,
    val trackedFolders: MutableMap<String, TrackedDriveFolder>,
    val folderDisplayPaths: MutableMap<String, String>,
    val folderDepths: MutableMap<String, Int>,
    val rawFilesById: MutableMap<String, CloudScannedBook>,
    val supportedExtensions: Set<String>,
    val minBytes: Long,
    val foundCount: AtomicInteger,
    val dirHadError: AtomicBoolean,
    val errors: MutableMap<CloudServiceType, Throwable>,
    val maxDepth: Int,
    val onProgress: ((Int) -> Unit)?,
    val onPartialWave: ((List<CloudScannedBook>) -> Unit)?,
) {
    private val seenTokensByFolder = HashMap<String, MutableSet<String>>()
    var canonicalRootId: String? = null
        private set

    suspend fun crawl(initialSeeds: List<Pair<String, Int>>): String? {
        val visited = HashSet<String>()
        var currentLevel = initialSeeds
        while (currentLevel.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val pendingPages = currentLevel
                .filter { (folderId, depth) -> depth <= maxDepth && visited.add(folderId) }
                .map { (folderId, _) -> DriveChildrenPageRequest(parentFolderId = folderId) }
            currentLevel = drainLevelPages(pendingPages) ?: return canonicalRootId
        }
        return canonicalRootId
    }

    private suspend fun drainLevelPages(
        initialPages: List<DriveChildrenPageRequest>,
    ): List<Pair<String, Int>>? {
        var pendingPages = initialPages
        val nextLevel = ArrayList<Pair<String, Int>>()
        while (pendingPages.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val batchResults = executeDriveBatchWave(pendingPages)
            if (batchResults.isFailure) {
                val error = batchResults.exceptionOrNull()
                if (error is CancellationException) throw error
                dirHadError.set(true)
                if (error != null) errors.putIfAbsent(CloudServiceType.GoogleDrive, error)
                return null
            }

            val nextPendingPages = ArrayList<DriveChildrenPageRequest>()
            var addedMatchedInWave = false
            for (page in batchResults.getOrThrow()) {
                if (processPageResult(page, nextLevel, nextPendingPages)) {
                    addedMatchedInWave = true
                }
            }
            if (addedMatchedInWave && onPartialWave != null) {
                onPartialWave.invoke(ArrayList(rawFilesById.values))
            }
            pendingPages = nextPendingPages
        }
        return nextLevel
    }

    private fun processPageResult(
        page: DriveChildrenPageResult,
        nextLevel: MutableList<Pair<String, Int>>,
        nextPendingPages: MutableList<DriveChildrenPageRequest>,
    ): Boolean {
        if (page.error != null) {
            dirHadError.set(true)
            errors.putIfAbsent(CloudServiceType.GoogleDrive, page.error)
            return false
        }
        if (page.parentFolderId == GoogleDriveClient.DRIVE_ROOT_FOLDER_ID &&
            canonicalRootId == null &&
            !page.canonicalParentId.isNullOrBlank()
        ) {
            canonicalRootId = page.canonicalParentId
        }

        val parentDisplayPath = folderDisplayPaths[page.parentFolderId] ?: boundDirectory.displayPath
        val parentDepth = folderDepths[page.parentFolderId] ?: 0
        var addedMatched = false
        for (entry in page.entries) {
            if (recordEntry(entry, page.parentFolderId, parentDisplayPath, parentDepth, nextLevel)) {
                addedMatched = true
            }
        }

        val nextToken = page.nextPageToken
        if (!nextToken.isNullOrBlank()) {
            val folderSeen = seenTokensByFolder.getOrPut(page.parentFolderId) { HashSet() }
            if (folderSeen.add(nextToken)) {
                nextPendingPages.add(
                    DriveChildrenPageRequest(
                        parentFolderId = page.parentFolderId,
                        pageToken = nextToken
                    )
                )
            }
        }
        return addedMatched
    }

    private fun recordEntry(
        entry: RemoteFileEntry,
        parentFolderId: String,
        parentDisplayPath: String,
        parentDepth: Int,
        nextLevel: MutableList<Pair<String, Int>>,
    ): Boolean {
        if (entry.isDirectory) {
            if (parentDepth < maxDepth) {
                val nextDepth = parentDepth + 1
                val childDisplayPath = "${parentDisplayPath.trimEnd('/')}/${entry.name}"
                trackedFolders[entry.idOrPath] = TrackedDriveFolder(
                    id = entry.idOrPath,
                    parentId = parentFolderId,
                    name = entry.name,
                    depth = nextDepth
                )
                folderDisplayPaths[entry.idOrPath] = childDisplayPath
                folderDepths[entry.idOrPath] = nextDepth
                nextLevel.add(entry.idOrPath to nextDepth)
            }
            return false
        }
        val itemDisplayPath = "${parentDisplayPath.trimEnd('/')}/${entry.name}"
        rawFilesById[entry.idOrPath] = CloudScannedBook(
            source = CloudImportSource(
                serviceType = CloudServiceType.GoogleDrive,
                remoteIdOrPath = entry.idOrPath,
                displayPath = itemDisplayPath,
            ),
            name = entry.name,
            size = entry.size,
            lastModifiedMillis = entry.lastModifiedMillis,
            directoryDisplayName = parentDisplayPath,
            boundDirectoryId = boundDirectory.id,
            parentFolderId = parentFolderId,
        )
        if (matchesCloudBookFilter(entry.name, entry.size, supportedExtensions, minBytes)) {
            onProgress?.invoke(foundCount.incrementAndGet())
            return true
        }
        return false
    }

    private suspend fun executeDriveBatchWave(
        requests: List<DriveChildrenPageRequest>,
    ): Result<List<DriveChildrenPageResult>> = coroutineScope {
        val chunks = requests.chunked(GoogleDriveClient.MAX_BATCH_SIZE)
        val chunkResults = chunks.map { chunk ->
            async {
                semaphore.withPermit {
                    googleDriveClient.listDriveChildrenBatch(accessToken, chunk)
                }
            }
        }.awaitAll()

        val merged = ArrayList<DriveChildrenPageResult>(requests.size)
        for (res in chunkResults) {
            if (res.isFailure) return@coroutineScope Result.failure(requireNotNull(res.exceptionOrNull()))
            merged.addAll(res.getOrThrow())
        }
        Result.success(merged)
    }
}

internal fun remapDriveRootIdInFolders(
    folders: Collection<TrackedDriveFolder>,
    initialRootId: String,
    canonicalRootId: String,
): List<TrackedDriveFolder> {
    if (initialRootId == canonicalRootId) return folders.toList()
    return folders.map { folder ->
        folder.copy(
            id = if (folder.id == initialRootId) canonicalRootId else folder.id,
            parentId = if (folder.parentId == initialRootId) canonicalRootId else folder.parentId
        )
    }
}

internal fun remapDriveRootIdInFiles(
    files: Collection<CloudScannedBook>,
    initialRootId: String,
    canonicalRootId: String,
): List<CloudScannedBook> {
    if (initialRootId == canonicalRootId) return files.toList()
    return files.map { book ->
        if (book.parentFolderId == initialRootId) {
            book.copy(parentFolderId = canonicalRootId)
        } else {
            book
        }
    }
}
