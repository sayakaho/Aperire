package com.dollchestra.aperire.data.remote.sync

import android.content.Context
import android.net.Uri
import android.util.Log
import com.dollchestra.aperire.data.preferences.GoogleAccountStore
import com.dollchestra.aperire.data.preferences.OneDriveAccountStore
import com.dollchestra.aperire.data.preferences.S3ConfigStore
import com.dollchestra.aperire.data.preferences.WebDavConfigStore
import com.dollchestra.aperire.data.remote.RemoteAuthException
import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.remote.google.GoogleAuthManager
import com.dollchestra.aperire.data.remote.google.GoogleDriveClient
import com.dollchestra.aperire.data.remote.onedrive.OneDriveAuthManager
import com.dollchestra.aperire.data.remote.onedrive.OneDriveClient
import com.dollchestra.aperire.data.remote.s3.S3Client
import com.dollchestra.aperire.data.remote.webdav.WebDavClient
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.system.BackupSnapshotSummary
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.domain.system.RestoreSnapshotResult
import com.dollchestra.aperire.domain.system.S3Config
import com.dollchestra.aperire.domain.system.WebDavConfig
import java.io.ByteArrayInputStream
import java.io.File
import java.io.OutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val TAG = "CloudSyncRepository"
private const val SYNC_SNAPSHOT_FILENAME = "sync_snapshot.json"
private const val WEBDAV_COVERS_DIR = "covers"
private const val S3_COVERS_DIR = "covers"
private const val GDRIVE_COVER_PREFIX = "cover_"
private const val ONEDRIVE_COVER_PREFIX = "cover_"

/**
 * 本地 `.aperire` 备份归档与多源云端同步（Google Drive / OneDrive / WebDAV / S3）统一门面仓储。
 *
 * 所有云端同步与本地快照读写均经由 [syncMutex] 串行化，防止锁外读旧凭据及并发撕裂状态；
 * 云端元数据走 `sync_snapshot.json` 毫秒级收敛，封面按 `coverHash` 差量增量同步。
 */
open class CloudSyncRepository(
    private val googleAccountStore: GoogleAccountStore,
    private val webDavConfigStore: WebDavConfigStore,
    private val syncCoordinator: SyncCoordinator,
    private val googleAuthManager: GoogleAuthManager,
    private val googleDriveClient: GoogleDriveClient = GoogleDriveClient(),
    private val webDavClient: WebDavClient = WebDavClient(),
    private val context: Context? = null,
    private val oneDriveAccountStore: OneDriveAccountStore? = null,
    private val oneDriveAuthManager: OneDriveAuthManager? = null,
    private val oneDriveClient: OneDriveClient = OneDriveClient(),
    private val s3ConfigStore: S3ConfigStore? = null,
    private val s3Client: S3Client = S3Client()
) {
    private val syncMutex = Mutex()

    open suspend fun exportBackup(uri: Uri, scope: DataScopeOptions): Unit = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val ctx = context ?: error("Context not available for backup export")
            ctx.contentResolver.openOutputStream(uri)?.use { stream ->
                writeLocalArchiveToStreamLocked(stream, scope)
            } ?: error("Failed to open output stream")
        }
    }

    open suspend fun writeLocalArchiveToStream(
        outputStream: OutputStream,
        scope: DataScopeOptions
    ): Unit = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            writeLocalArchiveToStreamLocked(outputStream, scope)
        }
    }

    open suspend fun readBackupSummary(uri: Uri): BackupSnapshotSummary? = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val ctx = context ?: error("Context not available for backup reading")
            val manifest = ctx.contentResolver.openInputStream(uri)?.use { input ->
                AperireArchiveIO.readManifest(input)
            }
            if (manifest != null) {
                return@withContext manifest.toSummary()
            }
            val coversDir = File(ctx.filesDir, BookStorageHelper.COVERS_DIR)
            val archive = ctx.contentResolver.openInputStream(uri)?.use { input ->
                AperireArchiveIO.readArchive(input, extractCovers = false, coversDir = coversDir)
            } ?: return@withContext null
            syncCoordinator.parseSnapshotSummary(archive.snapshotJson)
        }
    }

    open suspend fun restoreLocalBackup(
        uri: Uri,
        scope: DataScopeOptions
    ): RestoreSnapshotResult = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val ctx = context ?: error("Context not available for backup restore")
            val coversDir = File(ctx.filesDir, BookStorageHelper.COVERS_DIR)
            val archive = ctx.contentResolver.openInputStream(uri)?.use { input ->
                AperireArchiveIO.readArchive(
                    inputStream = input,
                    extractCovers = scope.includeCovers,
                    coversDir = coversDir
                )
            } ?: throw IllegalArgumentException("Failed to open backup stream")
            syncCoordinator.restoreLocalSnapshotJson(
                content = archive.snapshotJson,
                scope = scope,
                extractedCoverHashes = archive.extractedCoverHashes
            )
        }
    }

    suspend fun testWebDavConnection(config: WebDavConfig): Result<Unit> =
        webDavClient.testConnection(config).onSuccess { webDavConfigStore.recordVerified() }

    suspend fun testS3Connection(config: S3Config): Result<Unit> =
        s3Client.testConnection(config).onSuccess { s3ConfigStore?.recordVerified() }

    suspend fun upload(service: CloudServiceType): Result<Unit> = syncMutex.withLock {
        when (service) {
            CloudServiceType.GoogleDrive -> uploadToGoogleLocked()
            CloudServiceType.OneDrive -> uploadToOneDriveLocked()
            CloudServiceType.WebDAV -> uploadToWebDavLocked()
            CloudServiceType.S3 -> uploadToS3Locked()
        }
    }

    suspend fun pull(service: CloudServiceType): Result<String?> = syncMutex.withLock {
        when (service) {
            CloudServiceType.GoogleDrive -> pullFromGoogleLocked()
            CloudServiceType.OneDrive -> pullFromOneDriveLocked()
            CloudServiceType.WebDAV -> pullFromWebDavLocked()
            CloudServiceType.S3 -> pullFromS3Locked()
        }
    }

    /** 按当前生效凭据解析优先云渠道；均未配置时返回 null。 */
    suspend fun resolveActiveService(): CloudServiceType? = when {
        googleAccountStore.profileFlow.first().isConfigured -> CloudServiceType.GoogleDrive
        oneDriveAccountStore?.profileFlow?.first()?.isConfigured == true -> CloudServiceType.OneDrive
        webDavConfigStore.configFlow.first().isValid -> CloudServiceType.WebDAV
        s3ConfigStore?.configFlow?.first()?.isValid == true -> CloudServiceType.S3
        else -> null
    }

    /** 按当前生效凭据选择渠道拉取；各渠道均未配置时返回 null 内容表示跳过。 */
    suspend fun pullActive(useAutoSyncScope: Boolean = false): Result<String?> = syncMutex.withLock {
        when (resolveActiveService()) {
            CloudServiceType.GoogleDrive -> pullFromGoogleLocked(useAutoSyncScope)
            CloudServiceType.OneDrive -> pullFromOneDriveLocked(useAutoSyncScope)
            CloudServiceType.WebDAV -> pullFromWebDavLocked(useAutoSyncScope)
            CloudServiceType.S3 -> pullFromS3Locked(useAutoSyncScope)
            null -> Result.success(null)
        }
    }

    /** 先拉取合并远端增量，再将当前本地最新快照推送至云端；均未配置时返回 false。 */
    suspend fun syncActiveBidirectional(useAutoSyncScope: Boolean = true): Result<Boolean> = syncMutex.withLock {
        val service = resolveActiveService() ?: return@withLock Result.success(false)
        val pullResult = when (service) {
            CloudServiceType.GoogleDrive -> pullFromGoogleLocked(useAutoSyncScope)
            CloudServiceType.OneDrive -> pullFromOneDriveLocked(useAutoSyncScope)
            CloudServiceType.WebDAV -> pullFromWebDavLocked(useAutoSyncScope)
            CloudServiceType.S3 -> pullFromS3Locked(useAutoSyncScope)
        }
        if (pullResult.isFailure) {
            return@withLock Result.failure(pullResult.exceptionOrNull() ?: Exception("Pull failed"))
        }
        val uploadResult = when (service) {
            CloudServiceType.GoogleDrive -> uploadToGoogleLocked(useAutoSyncScope)
            CloudServiceType.OneDrive -> uploadToOneDriveLocked(useAutoSyncScope)
            CloudServiceType.WebDAV -> uploadToWebDavLocked(useAutoSyncScope)
            CloudServiceType.S3 -> uploadToS3Locked(useAutoSyncScope)
        }
        uploadResult.map { true }
    }

    private suspend fun writeLocalArchiveToStreamLocked(
        outputStream: OutputStream,
        scope: DataScopeOptions
    ) {
        val payload = syncCoordinator.buildSnapshot(scope)
        val snapshotJson = syncCoordinator.encodeSnapshot(payload)
        val covers = if (scope.includeCovers) {
            syncCoordinator.collectExportableCovers(payload)
        } else {
            emptyMap()
        }
        val manifest = syncCoordinator.buildBackupManifest(payload, scope, covers.size)
        AperireArchiveIO.writeArchive(outputStream, manifest, snapshotJson, covers)
    }

    private suspend fun uploadToGoogleLocked(useAutoSyncScope: Boolean = false): Result<Unit> {
        val token = googleAccessToken().getOrElse { return Result.failure(it) }
        val scope = syncCoordinator.resolveSyncScope(useAutoSyncScope)
        val result = uploadSnapshotLocked(
            uploadMetadata = { googleDriveClient.uploadText(token, SYNC_SNAPSHOT_FILENAME, it) },
            recordUpload = googleAccountStore::recordUpload,
            scope = scope
        )
        if (result.isSuccess && scope.includeCovers) {
            uploadMissingCoversToGoogleBestEffort(token)
        }
        return result
    }

    private suspend fun pullFromGoogleLocked(useAutoSyncScope: Boolean = false): Result<String?> {
        val token = googleAccessToken().getOrElse { return Result.failure(it) }
        val scope = syncCoordinator.resolveSyncScope(useAutoSyncScope)
        val result = pullSnapshotLocked(
            downloadMetadata = { googleDriveClient.downloadText(token, SYNC_SNAPSHOT_FILENAME) },
            recordSync = googleAccountStore::recordSync,
            useAutoSyncScope = useAutoSyncScope
        )
        if (result.isSuccess && scope.includeCovers) {
            downloadMissingCoversFromGoogleBestEffort(token)
        }
        return result
    }

    private suspend fun uploadToOneDriveLocked(useAutoSyncScope: Boolean = false): Result<Unit> {
        val store = oneDriveAccountStore ?: return Result.failure(RemoteBodyException("OneDrive store unavailable"))
        val scope = syncCoordinator.resolveSyncScope(useAutoSyncScope)
        var resolvedToken: String? = null
        val result = uploadSnapshotLocked(
            uploadMetadata = { payload ->
                withOneDriveTokenRetry { token ->
                    resolvedToken = token
                    oneDriveClient.uploadText(token, SYNC_SNAPSHOT_FILENAME, payload)
                }
            },
            recordUpload = store::recordUpload,
            scope = scope
        )
        if (result.isSuccess && scope.includeCovers) {
            resolvedToken?.let { uploadMissingCoversToOneDriveBestEffort(it) }
        }
        return result
    }

    private suspend fun pullFromOneDriveLocked(useAutoSyncScope: Boolean = false): Result<String?> {
        val store = oneDriveAccountStore ?: return Result.failure(RemoteBodyException("OneDrive store unavailable"))
        val scope = syncCoordinator.resolveSyncScope(useAutoSyncScope)
        var resolvedToken: String? = null
        val result = pullSnapshotLocked(
            downloadMetadata = {
                withOneDriveTokenRetry { token ->
                    resolvedToken = token
                    oneDriveClient.downloadText(token, SYNC_SNAPSHOT_FILENAME)
                }
            },
            recordSync = store::recordSync,
            useAutoSyncScope = useAutoSyncScope
        )
        if (result.isSuccess && scope.includeCovers) {
            resolvedToken?.let { downloadMissingCoversFromOneDriveBestEffort(it) }
        }
        return result
    }

    private suspend fun uploadToWebDavLocked(useAutoSyncScope: Boolean = false): Result<Unit> {
        val config = webDavConfig().getOrElse { return Result.failure(it) }
        val scope = syncCoordinator.resolveSyncScope(useAutoSyncScope)
        val result = uploadSnapshotLocked(
            uploadMetadata = { webDavClient.uploadText(config, SYNC_SNAPSHOT_FILENAME, it) },
            recordUpload = webDavConfigStore::recordUpload,
            scope = scope
        )
        if (result.isSuccess && scope.includeCovers) {
            uploadMissingCoversToWebDavBestEffort(config)
        }
        return result
    }

    private suspend fun pullFromWebDavLocked(useAutoSyncScope: Boolean = false): Result<String?> {
        val config = webDavConfig().getOrElse { return Result.failure(it) }
        val scope = syncCoordinator.resolveSyncScope(useAutoSyncScope)
        val result = pullSnapshotLocked(
            downloadMetadata = { webDavClient.downloadText(config, SYNC_SNAPSHOT_FILENAME) },
            recordSync = webDavConfigStore::recordSync,
            useAutoSyncScope = useAutoSyncScope
        )
        if (result.isSuccess && scope.includeCovers) {
            downloadMissingCoversFromWebDavBestEffort(config)
        }
        return result
    }

    private suspend fun uploadToS3Locked(useAutoSyncScope: Boolean = false): Result<Unit> {
        val store = s3ConfigStore ?: return Result.failure(RemoteBodyException("S3 store unavailable"))
        val config = s3Config().getOrElse { return Result.failure(it) }
        val scope = syncCoordinator.resolveSyncScope(useAutoSyncScope)
        val result = uploadSnapshotLocked(
            uploadMetadata = { s3Client.uploadText(config, SYNC_SNAPSHOT_FILENAME, it) },
            recordUpload = store::recordUpload,
            scope = scope
        )
        if (result.isSuccess && scope.includeCovers) {
            uploadMissingCoversToS3BestEffort(config)
        }
        return result
    }

    private suspend fun pullFromS3Locked(useAutoSyncScope: Boolean = false): Result<String?> {
        val store = s3ConfigStore ?: return Result.failure(RemoteBodyException("S3 store unavailable"))
        val config = s3Config().getOrElse { return Result.failure(it) }
        val scope = syncCoordinator.resolveSyncScope(useAutoSyncScope)
        val result = pullSnapshotLocked(
            downloadMetadata = { s3Client.downloadText(config, SYNC_SNAPSHOT_FILENAME) },
            recordSync = store::recordSync,
            useAutoSyncScope = useAutoSyncScope
        )
        if (result.isSuccess && scope.includeCovers) {
            downloadMissingCoversFromS3BestEffort(config)
        }
        return result
    }

    private suspend fun uploadSnapshotLocked(
        uploadMetadata: suspend (String) -> Result<Unit>,
        recordUpload: suspend () -> Unit,
        scope: DataScopeOptions
    ): Result<Unit> {
        val payload = syncCoordinator.buildSnapshotPayloadJson(scope)
        return uploadMetadata(payload).onSuccess {
            recordUpload()
        }
    }

    private suspend fun pullSnapshotLocked(
        downloadMetadata: suspend () -> Result<String?>,
        recordSync: suspend () -> Unit,
        useAutoSyncScope: Boolean
    ): Result<String?> {
        val result = downloadMetadata()
        val content = result.getOrElse { return Result.failure(it) }
        if (!content.isNullOrBlank()) {
            try {
                syncCoordinator.mergeRemoteSnapshotJson(
                    content = content,
                    useAutoSyncScope = useAutoSyncScope
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return Result.failure(RemoteBodyException("Snapshot merge failed: ${e.message}", e))
            }
            recordSync()
        }
        return result
    }

    private suspend fun uploadMissingCoversToWebDavBestEffort(config: WebDavConfig) {
        val localCovers = syncCoordinator.getLocalAvailableCovers()
        if (localCovers.isEmpty()) return
        val remoteNames = webDavClient.listFiles(config, WEBDAV_COVERS_DIR).getOrElse { return }.toSet()
        for ((hash, file) in localCovers) {
            val fileName = "$hash.${BookStorageHelper.COVER_IMAGE_EXTENSION}"
            val bytes = if (fileName in remoteNames) null else BookStorageHelper.encodeBackupCoverWebp(file)
            if (bytes != null) {
                webDavClient.uploadBinary(
                    config = config,
                    relativePath = "$WEBDAV_COVERS_DIR/$fileName",
                    contentLength = bytes.size.toLong(),
                    inputStreamProvider = { ByteArrayInputStream(bytes) }
                ).onFailure { err ->
                    Log.w(TAG, "WebDAV cover upload skipped for $hash: ${err.message}")
                }
            }
        }
    }

    private suspend fun downloadMissingCoversFromWebDavBestEffort(config: WebDavConfig) {
        val ctx = context ?: return
        val missingHashes = syncCoordinator.getMissingLocalCoverHashes()
        if (missingHashes.isEmpty()) return
        val remoteNames = webDavClient.listFiles(config, WEBDAV_COVERS_DIR).getOrElse { return }.toSet()
        val coversDir = File(ctx.filesDir, BookStorageHelper.COVERS_DIR).apply { mkdirs() }
        for (hash in missingHashes) {
            val fileName = "$hash.${BookStorageHelper.COVER_IMAGE_EXTENSION}"
            if (!BookStorageHelper.isValidCoverHash(hash) || fileName !in remoteNames) continue
            val targetFile = BookStorageHelper.resolveCoverFileByHash(ctx, hash)
            val stagingFile = File.createTempFile("sync_cover_", BookStorageHelper.TEMP_FILE_SUFFIX, coversDir)
            try {
                val downloaded = webDavClient.downloadBinary(
                    config = config,
                    relativePath = "$WEBDAV_COVERS_DIR/$fileName",
                    targetFile = stagingFile
                ).getOrDefault(false)
                if (downloaded && BookStorageHelper.commitStagingFile(stagingFile, targetFile)) {
                    syncCoordinator.applyDownloadedCover(hash)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "WebDAV cover download skipped for $hash: ${e.message}")
            } finally {
                if (stagingFile.exists()) stagingFile.delete()
            }
        }
    }

    private suspend fun uploadMissingCoversToGoogleBestEffort(token: String) {
        val localCovers = syncCoordinator.getLocalAvailableCovers()
        if (localCovers.isEmpty()) return
        val remoteNames = googleDriveClient.listFileNames(token).getOrElse { return }
        for ((hash, file) in localCovers) {
            val remoteName = "$GDRIVE_COVER_PREFIX$hash.${BookStorageHelper.COVER_IMAGE_EXTENSION}"
            val bytes = if (remoteName in remoteNames) null else BookStorageHelper.encodeBackupCoverWebp(file)
            if (bytes != null) {
                googleDriveClient.uploadBinary(
                    accessToken = token,
                    fileName = remoteName,
                    contentLength = bytes.size.toLong(),
                    inputStreamProvider = { ByteArrayInputStream(bytes) }
                ).onFailure { err ->
                    Log.w(TAG, "Google Drive cover upload skipped for $hash: ${err.message}")
                }
            }
        }
    }

    private suspend fun downloadMissingCoversFromGoogleBestEffort(token: String) {
        val ctx = context ?: return
        val missingHashes = syncCoordinator.getMissingLocalCoverHashes()
        if (missingHashes.isEmpty()) return
        val remoteNames = googleDriveClient.listFileNames(token).getOrElse { return }
        val coversDir = File(ctx.filesDir, BookStorageHelper.COVERS_DIR).apply { mkdirs() }
        for (hash in missingHashes) {
            val remoteName = "$GDRIVE_COVER_PREFIX$hash.${BookStorageHelper.COVER_IMAGE_EXTENSION}"
            if (!BookStorageHelper.isValidCoverHash(hash) || remoteName !in remoteNames) continue
            val targetFile = BookStorageHelper.resolveCoverFileByHash(ctx, hash)
            val stagingFile = File.createTempFile("sync_cover_", BookStorageHelper.TEMP_FILE_SUFFIX, coversDir)
            try {
                val downloaded = googleDriveClient.downloadBinary(
                    accessToken = token,
                    fileName = remoteName,
                    targetFile = stagingFile
                ).getOrDefault(false)
                if (downloaded && BookStorageHelper.commitStagingFile(stagingFile, targetFile)) {
                    syncCoordinator.applyDownloadedCover(hash)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "Google Drive cover download skipped for $hash: ${e.message}")
            } finally {
                if (stagingFile.exists()) stagingFile.delete()
            }
        }
    }

    private suspend fun uploadMissingCoversToOneDriveBestEffort(token: String) {
        val localCovers = syncCoordinator.getLocalAvailableCovers()
        if (localCovers.isEmpty()) return
        val remoteNames = oneDriveClient.listFileNames(token).getOrElse { return }
        for ((hash, file) in localCovers) {
            val remoteName = "$ONEDRIVE_COVER_PREFIX$hash.${BookStorageHelper.COVER_IMAGE_EXTENSION}"
            val bytes = if (remoteName in remoteNames) null else BookStorageHelper.encodeBackupCoverWebp(file)
            if (bytes != null) {
                oneDriveClient.uploadBinary(
                    accessToken = token,
                    fileName = remoteName,
                    contentLength = bytes.size.toLong(),
                    inputStreamProvider = { ByteArrayInputStream(bytes) }
                ).onFailure { err ->
                    Log.w(TAG, "OneDrive cover upload skipped for $hash: ${err.message}")
                }
            }
        }
    }

    private suspend fun downloadMissingCoversFromOneDriveBestEffort(token: String) {
        val ctx = context ?: return
        val missingHashes = syncCoordinator.getMissingLocalCoverHashes()
        if (missingHashes.isEmpty()) return
        val remoteNames = oneDriveClient.listFileNames(token).getOrElse { return }
        val coversDir = File(ctx.filesDir, BookStorageHelper.COVERS_DIR).apply { mkdirs() }
        for (hash in missingHashes) {
            val remoteName = "$ONEDRIVE_COVER_PREFIX$hash.${BookStorageHelper.COVER_IMAGE_EXTENSION}"
            if (!BookStorageHelper.isValidCoverHash(hash) || remoteName !in remoteNames) continue
            val targetFile = BookStorageHelper.resolveCoverFileByHash(ctx, hash)
            val stagingFile = File.createTempFile("sync_cover_", BookStorageHelper.TEMP_FILE_SUFFIX, coversDir)
            try {
                val downloaded = oneDriveClient.downloadBinary(
                    accessToken = token,
                    fileName = remoteName,
                    targetFile = stagingFile
                ).getOrDefault(false)
                if (downloaded && BookStorageHelper.commitStagingFile(stagingFile, targetFile)) {
                    syncCoordinator.applyDownloadedCover(hash)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "OneDrive cover download skipped for $hash: ${e.message}")
            } finally {
                if (stagingFile.exists()) stagingFile.delete()
            }
        }
    }

    private suspend fun <T> withOneDriveTokenRetry(
        block: suspend (accessToken: String) -> Result<T>
    ): Result<T> {
        val auth = oneDriveAuthManager ?: return Result.failure(RemoteBodyException("OneDrive auth unavailable"))
        val token = auth.getAccessToken(forceRefresh = false).getOrElse { return Result.failure(it) }
        val firstResult = block(token)
        if (firstResult.isFailure && firstResult.exceptionOrNull() is RemoteAuthException) {
            val refreshed = auth.getAccessToken(forceRefresh = true).getOrElse { return firstResult }
            return block(refreshed)
        }
        return firstResult
    }

    private suspend fun googleAccessToken(): Result<String> {
        val profile = googleAccountStore.profileFlow.first()
        if (!profile.isConfigured) {
            return Result.failure(RemoteBodyException("Missing Google account"))
        }
        return googleAuthManager.getAccessToken(profile.email)
    }

    private suspend fun webDavConfig(): Result<WebDavConfig> {
        val config = webDavConfigStore.configFlow.first()
        return if (config.isValid) {
            Result.success(config)
        } else {
            Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }
    }

    private suspend fun s3Config(): Result<S3Config> {
        val config = s3ConfigStore?.configFlow?.first()
            ?: return Result.failure(RemoteBodyException("S3 store unavailable"))
        return if (config.isValid) {
            Result.success(config)
        } else {
            Result.failure(RemoteBodyException("Incomplete S3 configuration"))
        }
    }

    private suspend fun uploadMissingCoversToS3BestEffort(config: S3Config) {
        val localCovers = syncCoordinator.getLocalAvailableCovers()
        if (localCovers.isEmpty()) return
        val remoteNames = s3Client.listFiles(config, S3_COVERS_DIR).getOrElse { return }.toSet()
        for ((hash, file) in localCovers) {
            val fileName = "$hash.${BookStorageHelper.COVER_IMAGE_EXTENSION}"
            val bytes = if (fileName in remoteNames) null else BookStorageHelper.encodeBackupCoverWebp(file)
            if (bytes != null) {
                s3Client.uploadBinary(
                    config = config,
                    relativePath = "$S3_COVERS_DIR/$fileName",
                    bytes = bytes
                ).onFailure { err ->
                    Log.w(TAG, "S3 cover upload skipped for $hash: ${err.message}")
                }
            }
        }
    }

    private suspend fun downloadMissingCoversFromS3BestEffort(config: S3Config) {
        val ctx = context ?: return
        val missingHashes = syncCoordinator.getMissingLocalCoverHashes()
        if (missingHashes.isEmpty()) return
        val remoteNames = s3Client.listFiles(config, S3_COVERS_DIR).getOrElse { return }.toSet()
        val coversDir = File(ctx.filesDir, BookStorageHelper.COVERS_DIR).apply { mkdirs() }
        for (hash in missingHashes) {
            val fileName = "$hash.${BookStorageHelper.COVER_IMAGE_EXTENSION}"
            if (!BookStorageHelper.isValidCoverHash(hash) || fileName !in remoteNames) continue
            val targetFile = BookStorageHelper.resolveCoverFileByHash(ctx, hash)
            val stagingFile = File.createTempFile("sync_cover_", BookStorageHelper.TEMP_FILE_SUFFIX, coversDir)
            try {
                val downloaded = s3Client.downloadBinary(
                    config = config,
                    relativePath = "$S3_COVERS_DIR/$fileName",
                    targetFile = stagingFile
                ).getOrDefault(false)
                if (downloaded && BookStorageHelper.commitStagingFile(stagingFile, targetFile)) {
                    syncCoordinator.applyDownloadedCover(hash)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "S3 cover download skipped for $hash: ${e.message}")
            } finally {
                if (stagingFile.exists()) stagingFile.delete()
            }
        }
    }
}
