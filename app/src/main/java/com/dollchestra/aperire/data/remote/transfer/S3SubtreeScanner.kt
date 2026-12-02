package com.dollchestra.aperire.data.remote.transfer

import com.dollchestra.aperire.data.preferences.S3ConfigStore
import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.remote.RemoteFileEntry
import com.dollchestra.aperire.data.remote.s3.S3Client
import com.dollchestra.aperire.domain.library.CloudImportSource
import com.dollchestra.aperire.domain.library.CloudScanDirectory
import com.dollchestra.aperire.domain.system.CloudServiceType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

/**
 * S3 兼容对象存储目录浏览与单前缀分页递归扫描执行器。
 */
internal class S3SubtreeScanner(
    private val s3Client: S3Client,
    private val memoryCache: CloudScanMemoryCache,
    private val maxDepth: Int,
    private val clockMillis: () -> Long,
) {
    suspend fun browseDirectory(
        configStore: S3ConfigStore?,
        pathFromBase: String,
    ): Result<List<RemoteFileEntry>> {
        val config = configStore?.configFlow?.first()
        return if (config == null || !config.isValid) {
            Result.failure(RemoteBodyException("S3 is not configured"))
        } else {
            s3Client.listDirectoryEntries(config, pathFromBase)
        }
    }

    suspend fun scanDirectories(
        configStore: S3ConfigStore?,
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
        val config = configStore?.configFlow?.first()
        if (config == null || !config.isValid) {
            errors[CloudServiceType.S3] = RemoteBodyException("S3 is not configured")
            return
        }

        coroutineScope {
            directories.map { rootDir ->
                async {
                    val rawCollected = ArrayList<CloudScannedBook>()
                    val result = semaphore.withPermit {
                        s3Client.listAllFilesRecursive(
                            config = config,
                            prefixPath = rootDir.remotePathOrId,
                            maxDepth = maxDepth,
                            onPage = { pageEntries ->
                                var addedAnyBook = false
                                for (entry in pageEntries) {
                                    val parentDisplay = entry.displayPath.substringBeforeLast('/', "").ifEmpty { "/" }
                                    rawCollected.add(
                                        CloudScannedBook(
                                            source = CloudImportSource(
                                                serviceType = CloudServiceType.S3,
                                                remoteIdOrPath = entry.idOrPath,
                                                displayPath = entry.displayPath,
                                            ),
                                            name = entry.name,
                                            size = entry.size,
                                            lastModifiedMillis = entry.lastModifiedMillis,
                                            directoryDisplayName = parentDisplay,
                                            boundDirectoryId = rootDir.id,
                                        )
                                    )
                                    if (matchesCloudBookFilter(entry.name, entry.size, supportedExtensions, minBytes)) {
                                        addedAnyBook = true
                                        onProgress?.invoke(foundCount.incrementAndGet())
                                    }
                                }
                                if (addedAnyBook) {
                                    onPartialDirSnapshot(rootDir.id, ArrayList(rawCollected))
                                }
                            }
                        )
                    }
                    if (result.isFailure) {
                        val error = result.exceptionOrNull()
                        if (error is CancellationException) throw error
                        if (error != null) errors.putIfAbsent(CloudServiceType.S3, error)
                    } else {
                        val snapshot = rawCollected.distinctBy { it.source.canonicalUri }
                        withContext(Dispatchers.IO) {
                            memoryCache.put(
                                CloudCachedDirectoryBucket(
                                    directoryId = rootDir.id,
                                    serviceType = CloudServiceType.S3,
                                    accountFingerprint = accountFingerprint,
                                    rawFiles = snapshot,
                                    scannedAtMillis = clockMillis(),
                                    rootRemoteIdOrPath = rootDir.remotePathOrId,
                                    rootDisplayPath = rootDir.displayPath,
                                )
                            )
                        }
                    }
                }
            }.awaitAll()
        }
    }
}
