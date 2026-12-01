package com.dollchestra.aperire.data.remote.transfer

import com.dollchestra.aperire.data.preferences.OneDriveAccountStore
import com.dollchestra.aperire.data.remote.RemoteAuthException
import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.remote.RemoteFileEntry
import com.dollchestra.aperire.data.remote.RemoteForbiddenException
import com.dollchestra.aperire.data.remote.RemoteHttpException
import com.dollchestra.aperire.data.remote.RemoteNotFoundException
import com.dollchestra.aperire.data.remote.google.DriveChangesPage
import com.dollchestra.aperire.data.remote.onedrive.OneDriveAuthManager
import com.dollchestra.aperire.data.remote.onedrive.OneDriveChildrenResult
import com.dollchestra.aperire.data.remote.onedrive.OneDriveClient
import com.dollchestra.aperire.domain.library.CloudImportSource
import com.dollchestra.aperire.domain.library.CloudScanDirectory
import com.dollchestra.aperire.domain.system.CloudServiceType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

internal class OneDriveSubtreeScanner(
    private val oneDriveClient: OneDriveClient,
    private val memoryCache: CloudScanMemoryCache,
    private val maxDepth: Int,
    private val clockMillis: () -> Long,
) {
    suspend fun browseDirectory(
        auth: OneDriveAuthManager?,
        folderIdOrPath: String,
    ): Result<List<RemoteFileEntry>> {
        if (auth == null) return Result.failure(RemoteBodyException("OneDrive is not configured"))
        val parentId = folderIdOrPath.ifBlank { OneDriveClient.DRIVE_ROOT_FOLDER_ID }
        val token = auth.getAccessToken(forceRefresh = false).getOrElse { return Result.failure(it) }
        val first = oneDriveClient.listDriveChildren(token, parentId)
        if (first.isFailure && first.exceptionOrNull() is RemoteAuthException) {
            val refreshed = auth.getAccessToken(forceRefresh = true).getOrNull()
            if (refreshed != null) {
                return oneDriveClient.listDriveChildren(refreshed, parentId).map { it.entries }
            }
        }
        return first.map { it.entries }
    }

    suspend fun scanDirectories(
        accountStore: OneDriveAccountStore?,
        authManager: OneDriveAuthManager?,
        directories: List<CloudScanDirectory>,
        accountFingerprint: String,
        semaphore: Semaphore,
        supportedExtensions: Set<String>,
        minBytes: Long,
        foundCount: AtomicInteger,
        errors: MutableMap<CloudServiceType, Throwable>,
        onProgress: ((Int) -> Unit)?,
        onPartialDirSnapshot: (String, List<CloudScannedBook>) -> Unit,
    ) {
        if (accountStore == null || authManager == null || !accountStore.profileFlow.first().isConfigured) {
            errors[CloudServiceType.OneDrive] = RemoteBodyException("OneDrive account is not connected")
            return
        }
        val tokenResult = authManager.getAccessToken(forceRefresh = false)
        if (tokenResult.isFailure) {
            val error = tokenResult.exceptionOrNull()
            if (error is CancellationException) throw error
            if (error != null) errors[CloudServiceType.OneDrive] = error
            return
        }
        val accessToken = tokenResult.getOrThrow()
        val sharedDeltaByLink = ConcurrentHashMap<String, Result<DriveChangesPage>>()
        coroutineScope {
            directories.map { rootDir ->
                async {
                    val existingBucket = memoryCache.getBucket(rootDir.id)
                    val deltaSynced = existingBucket != null &&
                        canUseDeltaSync(existingBucket, rootDir, accountFingerprint) &&
                        tryIncrementalSync(
                            accessToken = accessToken,
                            rootDir = rootDir,
                            existingBucket = existingBucket,
                            accountFingerprint = accountFingerprint,
                            semaphore = semaphore,
                            sharedDeltaByLink = sharedDeltaByLink,
                            supportedExtensions = supportedExtensions,
                            minBytes = minBytes,
                            foundCount = foundCount,
                            errors = errors,
                            onProgress = onProgress,
                        )
                    if (!deltaSynced && errors[CloudServiceType.OneDrive] !is RemoteAuthException) {
                        scanDirectoryCold(
                            accessToken = accessToken,
                            rootDir = rootDir,
                            accountFingerprint = accountFingerprint,
                            semaphore = semaphore,
                            supportedExtensions = supportedExtensions,
                            minBytes = minBytes,
                            foundCount = foundCount,
                            errors = errors,
                            onProgress = onProgress,
                            onPartialDirSnapshot = onPartialDirSnapshot,
                        )
                    }
                }
            }.awaitAll()
        }
    }

    private fun canUseDeltaSync(
        bucket: CloudCachedDirectoryBucket,
        rootDir: CloudScanDirectory,
        accountFingerprint: String,
    ): Boolean = bucket.serviceType == CloudServiceType.OneDrive &&
        bucket.accountFingerprint == accountFingerprint &&
        bucket.rootRemoteIdOrPath == rootDir.remotePathOrId &&
        bucket.rootDisplayPath == rootDir.displayPath &&
        !bucket.driveCanonicalRootId.isNullOrBlank() &&
        !bucket.driveChangePageToken.isNullOrBlank() &&
        bucket.trackedDriveFolders.isNotEmpty()

    private suspend fun tryIncrementalSync(
        accessToken: String,
        rootDir: CloudScanDirectory,
        existingBucket: CloudCachedDirectoryBucket,
        accountFingerprint: String,
        semaphore: Semaphore,
        sharedDeltaByLink: ConcurrentHashMap<String, Result<DriveChangesPage>>,
        supportedExtensions: Set<String>,
        minBytes: Long,
        foundCount: AtomicInteger,
        errors: MutableMap<CloudServiceType, Throwable>,
        onProgress: ((Int) -> Unit)?,
    ): Boolean {
        val deltaLink = existingBucket.driveChangePageToken ?: return false
        val canonicalRootId = existingBucket.driveCanonicalRootId ?: return false

        val changesResult = sharedDeltaByLink[deltaLink] ?: semaphore.withPermit {
            oneDriveClient.listRootDeltaChanges(accessToken, deltaLink)
        }.also { sharedDeltaByLink.putIfAbsent(deltaLink, it) }

        if (changesResult.isFailure) {
            val error = changesResult.exceptionOrNull()
            if (error is CancellationException) throw error
            if (isInvalidDeltaTokenError(error)) return false
            if (error != null) errors.putIfAbsent(CloudServiceType.OneDrive, error)
            return true
        }

        val changesPage = changesResult.getOrThrow()
        val outcome = applyDriveChangesToSubtree(
            boundDirectoryId = rootDir.id,
            canonicalRootId = canonicalRootId,
            rootDisplayPath = rootDir.displayPath,
            existingFolders = existingBucket.trackedDriveFolders,
            existingFiles = existingBucket.rawFiles,
            changes = changesPage.changes,
            maxDepth = maxDepth,
            serviceType = CloudServiceType.OneDrive,
        )
        if (outcome !is DriveDeltaApplyOutcome.Applied) return false

        val trackedFolders = LinkedHashMap<String, TrackedDriveFolder>(outcome.updatedFolders.size)
        outcome.updatedFolders.forEach { trackedFolders[it.id] = it }
        val rawFilesById = LinkedHashMap<String, CloudScannedBook>(outcome.updatedFiles.size)
        outcome.updatedFiles.forEach { rawFilesById[it.source.remoteIdOrPath] = it }

        if (outcome.newlyEnteredFolderIds.isNotEmpty()) {
            val dirHadError = AtomicBoolean(false)
            val crawler = OneDriveBfsCrawler(
                oneDriveClient = oneDriveClient,
                accessToken = accessToken,
                boundDirectory = rootDir,
                semaphore = semaphore,
                trackedFolders = trackedFolders,
                folderDisplayPaths = HashMap(outcome.folderDisplayPaths),
                folderDepths = HashMap(outcome.folderDepths),
                rawFilesById = rawFilesById,
                supportedExtensions = supportedExtensions,
                minBytes = minBytes,
                foundCount = foundCount,
                dirHadError = dirHadError,
                errors = errors,
                maxDepth = maxDepth,
                onProgress = onProgress,
                onPartialWave = null,
            )
            crawler.crawl(outcome.newlyEnteredFolderIds.map { id -> id to (outcome.folderDepths[id] ?: 1) })
            if (dirHadError.get()) return true
        }

        persistBucket(
            rootDir = rootDir,
            accountFingerprint = accountFingerprint,
            rawFiles = rawFilesById.values,
            canonicalRootId = canonicalRootId,
            deltaLink = changesPage.newStartPageToken,
            trackedFolders = trackedFolders.values.toList(),
        )
        return true
    }

    private suspend fun scanDirectoryCold(
        accessToken: String,
        rootDir: CloudScanDirectory,
        accountFingerprint: String,
        semaphore: Semaphore,
        supportedExtensions: Set<String>,
        minBytes: Long,
        foundCount: AtomicInteger,
        errors: MutableMap<CloudServiceType, Throwable>,
        onProgress: ((Int) -> Unit)?,
        onPartialDirSnapshot: (String, List<CloudScannedBook>) -> Unit,
    ) {
        val deltaTokenResult = semaphore.withPermit {
            oneDriveClient.getRootDeltaTokenLatest(accessToken)
        }
        val initialDeltaLink = if (deltaTokenResult.isSuccess) {
            deltaTokenResult.getOrNull()
        } else {
            val tokenErr = deltaTokenResult.exceptionOrNull()
            if (tokenErr is CancellationException) throw tokenErr
            if (tokenErr is RemoteAuthException || tokenErr is RemoteForbiddenException) {
                errors.putIfAbsent(CloudServiceType.OneDrive, tokenErr)
                return
            }
            null
        }

        val initialRootId = rootDir.remotePathOrId.ifBlank { OneDriveClient.DRIVE_ROOT_FOLDER_ID }
        val trackedFolders = LinkedHashMap<String, TrackedDriveFolder>().apply {
            put(
                initialRootId,
                TrackedDriveFolder(id = initialRootId, parentId = null, name = rootDir.displayPath, depth = 0)
            )
        }
        val rawFilesById = LinkedHashMap<String, CloudScannedBook>()
        val dirHadError = AtomicBoolean(false)

        val crawler = OneDriveBfsCrawler(
            oneDriveClient = oneDriveClient,
            accessToken = accessToken,
            boundDirectory = rootDir,
            semaphore = semaphore,
            trackedFolders = trackedFolders,
            folderDisplayPaths = HashMap<String, String>().apply { put(initialRootId, rootDir.displayPath) },
            folderDepths = HashMap<String, Int>().apply { put(initialRootId, 0) },
            rawFilesById = rawFilesById,
            supportedExtensions = supportedExtensions,
            minBytes = minBytes,
            foundCount = foundCount,
            dirHadError = dirHadError,
            errors = errors,
            maxDepth = maxDepth,
            onProgress = onProgress,
            onPartialWave = { snapshot -> onPartialDirSnapshot(rootDir.id, snapshot) },
        )
        val discoveredCanonicalRoot = crawler.crawl(listOf(initialRootId to 0))
        if (dirHadError.get()) return

        val canonicalRootId = when {
            initialRootId != OneDriveClient.DRIVE_ROOT_FOLDER_ID -> initialRootId
            !discoveredCanonicalRoot.isNullOrBlank() -> discoveredCanonicalRoot
            else -> semaphore.withPermit {
                oneDriveClient.resolveCanonicalFolderId(accessToken, initialRootId)
            }.getOrNull() ?: initialRootId
        }

        val finalizedFolders = remapDriveRootIdInFolders(trackedFolders.values, initialRootId, canonicalRootId)
        val finalizedFiles = remapDriveRootIdInFiles(rawFilesById.values, initialRootId, canonicalRootId)
        persistBucket(
            rootDir = rootDir,
            accountFingerprint = accountFingerprint,
            rawFiles = finalizedFiles,
            canonicalRootId = canonicalRootId,
            deltaLink = initialDeltaLink,
            trackedFolders = finalizedFolders,
        )
    }

    private suspend fun persistBucket(
        rootDir: CloudScanDirectory,
        accountFingerprint: String,
        rawFiles: Collection<CloudScannedBook>,
        canonicalRootId: String,
        deltaLink: String?,
        trackedFolders: List<TrackedDriveFolder>,
    ) {
        withContext(Dispatchers.IO) {
            memoryCache.put(
                CloudCachedDirectoryBucket(
                    directoryId = rootDir.id,
                    serviceType = CloudServiceType.OneDrive,
                    accountFingerprint = accountFingerprint,
                    rawFiles = rawFiles.distinctBy { it.source.canonicalUri },
                    scannedAtMillis = clockMillis(),
                    rootRemoteIdOrPath = rootDir.remotePathOrId,
                    rootDisplayPath = rootDir.displayPath,
                    driveCanonicalRootId = canonicalRootId,
                    driveChangePageToken = deltaLink,
                    trackedDriveFolders = trackedFolders,
                )
            )
        }
    }

    private fun isInvalidDeltaTokenError(error: Throwable?): Boolean = when (error) {
        is RemoteNotFoundException, is RemoteBodyException -> true
        is RemoteHttpException -> error.statusCode == 400 || error.statusCode == 410
        else -> false
    }
}

private class OneDriveBfsCrawler(
    private val oneDriveClient: OneDriveClient,
    private val accessToken: String,
    private val boundDirectory: CloudScanDirectory,
    private val semaphore: Semaphore,
    private val trackedFolders: MutableMap<String, TrackedDriveFolder>,
    private val folderDisplayPaths: MutableMap<String, String>,
    private val folderDepths: MutableMap<String, Int>,
    private val rawFilesById: MutableMap<String, CloudScannedBook>,
    private val supportedExtensions: Set<String>,
    private val minBytes: Long,
    private val foundCount: AtomicInteger,
    private val dirHadError: AtomicBoolean,
    private val errors: MutableMap<CloudServiceType, Throwable>,
    private val maxDepth: Int,
    private val onProgress: ((Int) -> Unit)?,
    private val onPartialWave: ((List<CloudScannedBook>) -> Unit)?,
) {
    private var canonicalRootId: String? = null

    suspend fun crawl(initialSeeds: List<Pair<String, Int>>): String? {
        val visited = HashSet<String>()
        var currentLevel = initialSeeds
        while (currentLevel.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val toQuery = currentLevel.filter { (folderId, depth) ->
                depth <= maxDepth && visited.add(folderId)
            }
            if (toQuery.isEmpty()) break
            currentLevel = processLevel(toQuery) ?: return canonicalRootId
        }
        return canonicalRootId
    }

    private suspend fun processLevel(
        levelFolders: List<Pair<String, Int>>
    ): List<Pair<String, Int>>? {
        val levelResults = coroutineScope {
            levelFolders.map { (folderId, _) ->
                async {
                    folderId to semaphore.withPermit {
                        oneDriveClient.listDriveChildren(accessToken, folderId)
                    }
                }
            }.awaitAll()
        }

        val nextLevel = ArrayList<Pair<String, Int>>()
        var addedMatchedInWave = false
        for ((parentFolderId, res) in levelResults) {
            if (res.isFailure) {
                val err = res.exceptionOrNull()
                if (err is CancellationException) throw err
                dirHadError.set(true)
                if (err != null) errors.putIfAbsent(CloudServiceType.OneDrive, err)
                return null
            }
            if (consumeChildren(parentFolderId, res.getOrThrow(), nextLevel)) {
                addedMatchedInWave = true
            }
        }
        if (addedMatchedInWave && onPartialWave != null) {
            onPartialWave.invoke(ArrayList(rawFilesById.values))
        }
        return nextLevel
    }

    private fun consumeChildren(
        parentFolderId: String,
        children: OneDriveChildrenResult,
        nextLevel: MutableList<Pair<String, Int>>
    ): Boolean {
        if (parentFolderId == OneDriveClient.DRIVE_ROOT_FOLDER_ID &&
            canonicalRootId == null &&
            !children.canonicalParentId.isNullOrBlank()
        ) {
            canonicalRootId = children.canonicalParentId
        }
        val parentDisplayPath = folderDisplayPaths[parentFolderId] ?: boundDirectory.displayPath
        val parentDepth = folderDepths[parentFolderId] ?: 0
        var addedMatched = false
        for (entry in children.entries) {
            if (recordEntry(entry, parentFolderId, parentDisplayPath, parentDepth, nextLevel)) {
                addedMatched = true
            }
        }
        return addedMatched
    }

    private fun recordEntry(
        entry: RemoteFileEntry,
        parentFolderId: String,
        parentDisplayPath: String,
        parentDepth: Int,
        nextLevel: MutableList<Pair<String, Int>>
    ): Boolean {
        if (entry.isDirectory) {
            if (parentDepth < maxDepth) {
                val nextDepth = parentDepth + 1
                trackedFolders[entry.idOrPath] = TrackedDriveFolder(
                    id = entry.idOrPath,
                    parentId = parentFolderId,
                    name = entry.name,
                    depth = nextDepth
                )
                folderDisplayPaths[entry.idOrPath] = "${parentDisplayPath.trimEnd('/')}/${entry.name}"
                folderDepths[entry.idOrPath] = nextDepth
                nextLevel.add(entry.idOrPath to nextDepth)
            }
            return false
        }
        val itemDisplayPath = "${parentDisplayPath.trimEnd('/')}/${entry.name}"
        rawFilesById[entry.idOrPath] = CloudScannedBook(
            source = CloudImportSource(
                serviceType = CloudServiceType.OneDrive,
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
}
