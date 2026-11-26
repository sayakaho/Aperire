package com.dollchestra.aperire.data.remote

import android.os.SystemClock
import com.dollchestra.aperire.data.preferences.GoogleAccountStore
import com.dollchestra.aperire.data.preferences.WebDavConfigStore
import com.dollchestra.aperire.data.remote.google.GoogleAuthManager
import com.dollchestra.aperire.data.remote.google.GoogleDriveClient
import com.dollchestra.aperire.data.remote.webdav.WebDavClient
import com.dollchestra.aperire.domain.library.CloudImportSource
import com.dollchestra.aperire.domain.library.CloudScanDirectory
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.domain.system.WebDavConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class CloudScannedBook(
    val source: CloudImportSource,
    val name: String,
    val size: Long,
    val lastModifiedMillis: Long,
    val directoryDisplayName: String,
    val boundDirectoryId: String,
)

data class CloudScanReport(
    val books: List<CloudScannedBook> = emptyList(),
    val errorsByService: Map<CloudServiceType, Throwable> = emptyMap(),
)

data class CloudCacheLookupResult(
    val cachedBooks: List<CloudScannedBook> = emptyList(),
    val freshDirectoryIds: Set<String> = emptySet(),
    val staleDirectoryIds: Set<String> = emptySet(),
    val missingDirectoryIds: Set<String> = emptySet(),
) {
    val hasAllFresh: Boolean
        get() = staleDirectoryIds.isEmpty() && missingDirectoryIds.isEmpty()

    val hasAnyCached: Boolean
        get() = freshDirectoryIds.isNotEmpty() || staleDirectoryIds.isNotEmpty()
}

internal data class CloudCachedDirectoryBucket(
    val directoryId: String,
    val serviceType: CloudServiceType,
    val accountFingerprint: String,
    val rawFiles: List<CloudScannedBook>,
    val scannedAtMillis: Long,
)

/**
 * 进程会话级云端目录原始文件缓存，支持 5 分钟 Fresh 命中与超时 SWR 复用，
 * 过滤规则变更（扩展名/最小体积）纯内存重算零网络开销。
 */
internal class CloudScanMemoryCache(
    private val freshTtlMillis: Long = DEFAULT_FRESH_TTL_MILLIS,
) {
    companion object {
        const val DEFAULT_FRESH_TTL_MILLIS = 5L * 60L * 1000L
    }

    private val buckets = ConcurrentHashMap<String, CloudCachedDirectoryBucket>()

    fun put(bucket: CloudCachedDirectoryBucket) {
        buckets[bucket.directoryId] = bucket
    }

    fun lookup(
        directories: List<CloudScanDirectory>,
        accountFingerprints: Map<CloudServiceType, String>,
        supportedExtensions: Set<String>,
        minFileSizeKb: Int,
        nowMillis: Long,
    ): CloudCacheLookupResult {
        if (directories.isEmpty()) return CloudCacheLookupResult()

        val normalizedExts = supportedExtensions.map { it.trim().lowercase() }.toSet()
        val minBytes = minFileSizeKb.coerceAtLeast(0).toLong() * 1024L

        val freshIds = LinkedHashSet<String>()
        val staleIds = LinkedHashSet<String>()
        val missingIds = LinkedHashSet<String>()
        val matchedBooks = ArrayList<CloudScannedBook>()

        for (dir in directories) {
            val expectedFingerprint = accountFingerprints[dir.serviceType].orEmpty()
            val cached = buckets[dir.id]
            if (cached == null ||
                cached.serviceType != dir.serviceType ||
                cached.accountFingerprint != expectedFingerprint
            ) {
                missingIds.add(dir.id)
                continue
            }

            val ageMillis = (nowMillis - cached.scannedAtMillis).coerceAtLeast(0L)
            if (ageMillis <= freshTtlMillis) {
                freshIds.add(dir.id)
            } else {
                staleIds.add(dir.id)
            }

            for (file in cached.rawFiles) {
                if (matchesCloudBookFilter(file.name, file.size, normalizedExts, minBytes)) {
                    matchedBooks.add(file)
                }
            }
        }

        return CloudCacheLookupResult(
            cachedBooks = matchedBooks.distinctBy { it.source.canonicalUri },
            freshDirectoryIds = freshIds,
            staleDirectoryIds = staleIds,
            missingDirectoryIds = missingIds,
        )
    }

    fun clear() {
        buckets.clear()
    }
}

internal fun matchesCloudBookFilter(
    fileName: String,
    sizeBytes: Long,
    supportedExtensions: Set<String>,
    minBytes: Long,
): Boolean {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    if (ext.isEmpty() || ext !in supportedExtensions) return false
    if (minBytes > 0L && sizeBytes in 1 until minBytes) return false
    return true
}

/**
 * 统一云端目录浏览器与绑定目录递归扫描器（WebDAV / Google Drive）。
 *
 * 内置进程会话级 5 分钟 Fresh 缓存与 SWR 增量刷新：
 * - 短时间重复进入导入页直接复用缓存，修改扩展名/体积过滤或删除目录零网络开销；
 * - 新增目录仅扫描新增项，手动刷新则强制穿透缓存；
 * - 各云端来源独立容错，单个服务离线或鉴权过期不影响其它来源与既有缓存。
 */
class CloudDirectoryScanner(
    private val webDavConfigStore: WebDavConfigStore,
    private val googleAccountStore: GoogleAccountStore,
    private val googleAuthManager: GoogleAuthManager,
    private val webDavClient: WebDavClient = WebDavClient(),
    private val googleDriveClient: GoogleDriveClient = GoogleDriveClient(),
    private val clockMillis: () -> Long = { SystemClock.elapsedRealtime() },
) {
    companion object {
        private const val MAX_RECURSION_DEPTH = 6
        private const val MAX_CONCURRENT_REQUESTS_PER_SERVICE = 3
    }

    private val memoryCache = CloudScanMemoryCache()

    fun invalidateCache() {
        memoryCache.clear()
    }

    suspend fun browseDirectory(
        serviceType: CloudServiceType,
        folderIdOrPath: String = "",
    ): Result<List<RemoteFileEntry>> = when (serviceType) {
        CloudServiceType.WebDAV -> {
            val config = webDavConfigStore.configFlow.first()
            if (!config.isValid) {
                Result.failure(RemoteBodyException("WebDAV is not configured"))
            } else {
                webDavClient.listDirectoryEntries(config, folderIdOrPath)
            }
        }
        CloudServiceType.GoogleDrive -> {
            val profile = googleAccountStore.profileFlow.first()
            if (!profile.isConfigured) {
                Result.failure(RemoteBodyException("Google account is not connected"))
            } else {
                val tokenResult = googleAuthManager.getDriveReadOnlyAccessToken(profile.email)
                if (tokenResult.isFailure) {
                    Result.failure(requireNotNull(tokenResult.exceptionOrNull()))
                } else {
                    val token = tokenResult.getOrThrow()
                    val parentId = folderIdOrPath.ifBlank { GoogleDriveClient.DRIVE_ROOT_FOLDER_ID }
                    googleDriveClient.listDriveChildren(token, parentId)
                }
            }
        }
    }

    /**
     * 读取当前绑定云端目录的会话级缓存命中状态，供导入页决定 0ms 瞬开还是 SWR 静默刷新。
     */
    suspend fun readCachedScanState(
        directories: List<CloudScanDirectory>,
        supportedExtensions: Set<String>,
        minFileSizeKb: Int,
    ): CloudCacheLookupResult {
        if (directories.isEmpty()) return CloudCacheLookupResult()
        val fingerprints = resolveAccountFingerprints()
        return memoryCache.lookup(
            directories = directories,
            accountFingerprints = fingerprints,
            supportedExtensions = supportedExtensions,
            minFileSizeKb = minFileSizeKb,
            nowMillis = clockMillis(),
        )
    }

    suspend fun scanBoundDirectories(
        directories: List<CloudScanDirectory>,
        supportedExtensions: Set<String>,
        minFileSizeKb: Int,
        forceRefresh: Boolean = false,
        onProgress: ((scannedCount: Int) -> Unit)? = null,
    ): CloudScanReport = coroutineScope {
        if (directories.isEmpty()) return@coroutineScope CloudScanReport()

        val now = clockMillis()
        val fingerprints = resolveAccountFingerprints()
        val lookup = memoryCache.lookup(
            directories = directories,
            accountFingerprints = fingerprints,
            supportedExtensions = supportedExtensions,
            minFileSizeKb = minFileSizeKb,
            nowMillis = now,
        )

        val dirsToScan = if (forceRefresh) {
            directories
        } else {
            val neededIds = lookup.staleDirectoryIds + lookup.missingDirectoryIds
            directories.filter { it.id in neededIds }
        }

        if (dirsToScan.isEmpty()) {
            return@coroutineScope CloudScanReport(books = lookup.cachedBooks)
        }

        val normalizedExts = supportedExtensions.map { it.trim().lowercase() }.toSet()
        val minBytes = minFileSizeKb.coerceAtLeast(0).toLong() * 1024L
        val foundCount = AtomicInteger(0)
        val errors = ConcurrentHashMap<CloudServiceType, Throwable>()

        val grouped = dirsToScan.groupBy { it.serviceType }
        val jobs = grouped.map { (serviceType, serviceDirs) ->
            async {
                when (serviceType) {
                    CloudServiceType.WebDAV -> scanWebDavDirectories(
                        directories = serviceDirs,
                        accountFingerprint = fingerprints[CloudServiceType.WebDAV].orEmpty(),
                        supportedExtensions = normalizedExts,
                        minBytes = minBytes,
                        foundCount = foundCount,
                        errors = errors,
                        onProgress = onProgress
                    )
                    CloudServiceType.GoogleDrive -> scanGoogleDriveDirectories(
                        directories = serviceDirs,
                        accountFingerprint = fingerprints[CloudServiceType.GoogleDrive].orEmpty(),
                        supportedExtensions = normalizedExts,
                        minBytes = minBytes,
                        foundCount = foundCount,
                        errors = errors,
                        onProgress = onProgress
                    )
                }
            }
        }
        jobs.awaitAll()

        val mergedLookup = memoryCache.lookup(
            directories = directories,
            accountFingerprints = fingerprints,
            supportedExtensions = supportedExtensions,
            minFileSizeKb = minFileSizeKb,
            nowMillis = clockMillis(),
        )
        CloudScanReport(
            books = mergedLookup.cachedBooks,
            errorsByService = errors.toMap()
        )
    }

    private suspend fun resolveAccountFingerprints(): Map<CloudServiceType, String> {
        val webDavConfig = webDavConfigStore.configFlow.first()
        val googleProfile = googleAccountStore.profileFlow.first()
        return mapOf(
            CloudServiceType.WebDAV to if (webDavConfig.isValid) {
                "${webDavConfig.normalizedBaseUrl}|${webDavConfig.username.trim()}"
            } else {
                ""
            },
            CloudServiceType.GoogleDrive to if (googleProfile.isConfigured) {
                googleProfile.email.trim().lowercase()
            } else {
                ""
            }
        )
    }

    private suspend fun scanWebDavDirectories(
        directories: List<CloudScanDirectory>,
        accountFingerprint: String,
        supportedExtensions: Set<String>,
        minBytes: Long,
        foundCount: AtomicInteger,
        errors: MutableMap<CloudServiceType, Throwable>,
        onProgress: ((Int) -> Unit)?,
    ) {
        val config = webDavConfigStore.configFlow.first()
        if (!config.isValid) {
            errors[CloudServiceType.WebDAV] = RemoteBodyException("WebDAV is not configured")
            return
        }
        val semaphore = Semaphore(MAX_CONCURRENT_REQUESTS_PER_SERVICE)

        coroutineScope {
            directories.map { rootDir ->
                async {
                    val rawCollected = Collections.synchronizedList(mutableListOf<CloudScannedBook>())
                    val visited = ConcurrentHashMap.newKeySet<String>()
                    val dirHadError = AtomicBoolean(false)
                    walkWebDavRecursive(
                        config = config,
                        boundDirectory = rootDir,
                        currentPath = rootDir.remotePathOrId,
                        currentDisplayPath = rootDir.displayPath,
                        depth = 0,
                        visited = visited,
                        semaphore = semaphore,
                        supportedExtensions = supportedExtensions,
                        minBytes = minBytes,
                        foundCount = foundCount,
                        rawCollected = rawCollected,
                        dirHadError = dirHadError,
                        errors = errors,
                        onProgress = onProgress
                    )
                    if (!dirHadError.get()) {
                        memoryCache.put(
                            CloudCachedDirectoryBucket(
                                directoryId = rootDir.id,
                                serviceType = CloudServiceType.WebDAV,
                                accountFingerprint = accountFingerprint,
                                rawFiles = rawCollected.distinctBy { it.source.canonicalUri },
                                scannedAtMillis = clockMillis()
                            )
                        )
                    }
                }
            }.awaitAll()
        }
    }

    private suspend fun walkWebDavRecursive(
        config: WebDavConfig,
        boundDirectory: CloudScanDirectory,
        currentPath: String,
        currentDisplayPath: String,
        depth: Int,
        visited: MutableSet<String>,
        semaphore: Semaphore,
        supportedExtensions: Set<String>,
        minBytes: Long,
        foundCount: AtomicInteger,
        rawCollected: MutableList<CloudScannedBook>,
        dirHadError: AtomicBoolean,
        errors: MutableMap<CloudServiceType, Throwable>,
        onProgress: ((Int) -> Unit)?,
    ) {
        currentCoroutineContext().ensureActive()
        if (depth > MAX_RECURSION_DEPTH) return
        val normalizedPath = currentPath.trim().trimEnd('/').ifEmpty { "/" }
        if (!visited.add(normalizedPath)) return

        val listResult = semaphore.withPermit {
            webDavClient.listDirectoryEntries(config, currentPath)
        }
        if (listResult.isFailure) {
            val error = listResult.exceptionOrNull()
            if (error is CancellationException) throw error
            dirHadError.set(true)
            if (error != null) errors.putIfAbsent(CloudServiceType.WebDAV, error)
            return
        }

        val entries = listResult.getOrDefault(emptyList())
        val subDirs = mutableListOf<RemoteFileEntry>()
        for (entry in entries) {
            if (entry.isDirectory) {
                subDirs.add(entry)
            } else {
                val itemDisplayPath = "${currentDisplayPath.trimEnd('/')}/${entry.name}"
                val scannedBook = CloudScannedBook(
                    source = CloudImportSource(
                        serviceType = CloudServiceType.WebDAV,
                        remoteIdOrPath = entry.idOrPath,
                        displayPath = itemDisplayPath,
                    ),
                    name = entry.name,
                    size = entry.size,
                    lastModifiedMillis = entry.lastModifiedMillis,
                    directoryDisplayName = currentDisplayPath,
                    boundDirectoryId = boundDirectory.id,
                )
                rawCollected.add(scannedBook)
                if (matchesCloudBookFilter(entry.name, entry.size, supportedExtensions, minBytes)) {
                    onProgress?.invoke(foundCount.incrementAndGet())
                }
            }
        }

        if (depth < MAX_RECURSION_DEPTH && subDirs.isNotEmpty()) {
            coroutineScope {
                subDirs.map { child ->
                    async {
                        val childDisplayPath = "${currentDisplayPath.trimEnd('/')}/${child.name}"
                        walkWebDavRecursive(
                            config = config,
                            boundDirectory = boundDirectory,
                            currentPath = child.idOrPath,
                            currentDisplayPath = childDisplayPath,
                            depth = depth + 1,
                            visited = visited,
                            semaphore = semaphore,
                            supportedExtensions = supportedExtensions,
                            minBytes = minBytes,
                            foundCount = foundCount,
                            rawCollected = rawCollected,
                            dirHadError = dirHadError,
                            errors = errors,
                            onProgress = onProgress
                        )
                    }
                }.awaitAll()
            }
        }
    }

    private suspend fun scanGoogleDriveDirectories(
        directories: List<CloudScanDirectory>,
        accountFingerprint: String,
        supportedExtensions: Set<String>,
        minBytes: Long,
        foundCount: AtomicInteger,
        errors: MutableMap<CloudServiceType, Throwable>,
        onProgress: ((Int) -> Unit)?,
    ) {
        val profile = googleAccountStore.profileFlow.first()
        if (!profile.isConfigured) {
            errors[CloudServiceType.GoogleDrive] = RemoteBodyException("Google account is not connected")
            return
        }
        val tokenResult = googleAuthManager.getDriveReadOnlyAccessToken(profile.email)
        if (tokenResult.isFailure) {
            val error = tokenResult.exceptionOrNull()
            if (error is CancellationException) throw error
            if (error != null) errors[CloudServiceType.GoogleDrive] = error
            return
        }
        val accessToken = tokenResult.getOrThrow()
        val semaphore = Semaphore(MAX_CONCURRENT_REQUESTS_PER_SERVICE)

        coroutineScope {
            directories.map { rootDir ->
                async {
                    val rawCollected = Collections.synchronizedList(mutableListOf<CloudScannedBook>())
                    val visited = ConcurrentHashMap.newKeySet<String>()
                    val dirHadError = AtomicBoolean(false)
                    walkGoogleDriveRecursive(
                        accessToken = accessToken,
                        boundDirectory = rootDir,
                        folderId = rootDir.remotePathOrId.ifBlank { GoogleDriveClient.DRIVE_ROOT_FOLDER_ID },
                        currentDisplayPath = rootDir.displayPath,
                        depth = 0,
                        visited = visited,
                        semaphore = semaphore,
                        supportedExtensions = supportedExtensions,
                        minBytes = minBytes,
                        foundCount = foundCount,
                        rawCollected = rawCollected,
                        dirHadError = dirHadError,
                        errors = errors,
                        onProgress = onProgress
                    )
                    if (!dirHadError.get()) {
                        memoryCache.put(
                            CloudCachedDirectoryBucket(
                                directoryId = rootDir.id,
                                serviceType = CloudServiceType.GoogleDrive,
                                accountFingerprint = accountFingerprint,
                                rawFiles = rawCollected.distinctBy { it.source.canonicalUri },
                                scannedAtMillis = clockMillis()
                            )
                        )
                    }
                }
            }.awaitAll()
        }
    }

    private suspend fun walkGoogleDriveRecursive(
        accessToken: String,
        boundDirectory: CloudScanDirectory,
        folderId: String,
        currentDisplayPath: String,
        depth: Int,
        visited: MutableSet<String>,
        semaphore: Semaphore,
        supportedExtensions: Set<String>,
        minBytes: Long,
        foundCount: AtomicInteger,
        rawCollected: MutableList<CloudScannedBook>,
        dirHadError: AtomicBoolean,
        errors: MutableMap<CloudServiceType, Throwable>,
        onProgress: ((Int) -> Unit)?,
    ) {
        currentCoroutineContext().ensureActive()
        if (depth > MAX_RECURSION_DEPTH) return
        if (!visited.add(folderId)) return

        val listResult = semaphore.withPermit {
            googleDriveClient.listDriveChildren(accessToken, folderId)
        }
        if (listResult.isFailure) {
            val error = listResult.exceptionOrNull()
            if (error is CancellationException) throw error
            dirHadError.set(true)
            if (error != null) errors.putIfAbsent(CloudServiceType.GoogleDrive, error)
            return
        }

        val entries = listResult.getOrDefault(emptyList())
        val subDirs = mutableListOf<RemoteFileEntry>()
        for (entry in entries) {
            if (entry.isDirectory) {
                subDirs.add(entry)
            } else {
                val itemDisplayPath = "${currentDisplayPath.trimEnd('/')}/${entry.name}"
                val scannedBook = CloudScannedBook(
                    source = CloudImportSource(
                        serviceType = CloudServiceType.GoogleDrive,
                        remoteIdOrPath = entry.idOrPath,
                        displayPath = itemDisplayPath,
                    ),
                    name = entry.name,
                    size = entry.size,
                    lastModifiedMillis = entry.lastModifiedMillis,
                    directoryDisplayName = currentDisplayPath,
                    boundDirectoryId = boundDirectory.id,
                )
                rawCollected.add(scannedBook)
                if (matchesCloudBookFilter(entry.name, entry.size, supportedExtensions, minBytes)) {
                    onProgress?.invoke(foundCount.incrementAndGet())
                }
            }
        }

        if (depth < MAX_RECURSION_DEPTH && subDirs.isNotEmpty()) {
            coroutineScope {
                subDirs.map { child ->
                    async {
                        val childDisplayPath = "${currentDisplayPath.trimEnd('/')}/${child.name}"
                        walkGoogleDriveRecursive(
                            accessToken = accessToken,
                            boundDirectory = boundDirectory,
                            folderId = child.idOrPath,
                            currentDisplayPath = childDisplayPath,
                            depth = depth + 1,
                            visited = visited,
                            semaphore = semaphore,
                            supportedExtensions = supportedExtensions,
                            minBytes = minBytes,
                            foundCount = foundCount,
                            rawCollected = rawCollected,
                            dirHadError = dirHadError,
                            errors = errors,
                            onProgress = onProgress
                        )
                    }
                }.awaitAll()
            }
        }
    }
}
