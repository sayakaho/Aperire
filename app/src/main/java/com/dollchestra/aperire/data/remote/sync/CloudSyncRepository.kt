package com.dollchestra.aperire.data.remote.sync

import android.content.Context
import android.net.Uri
import android.util.Log
import com.dollchestra.aperire.data.preferences.GoogleAccountStore
import com.dollchestra.aperire.data.preferences.WebDavConfigStore
import com.dollchestra.aperire.data.remote.RemoteBinaryGateway
import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.remote.google.GoogleAuthManager
import com.dollchestra.aperire.data.remote.google.GoogleDriveClient
import com.dollchestra.aperire.data.remote.google.GoogleDriveGateway
import com.dollchestra.aperire.data.remote.webdav.WebDavClient
import com.dollchestra.aperire.data.remote.webdav.WebDavGateway
import com.dollchestra.aperire.domain.system.BackupSnapshotSummary
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.domain.system.WebDavConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val SYNC_METADATA_FILENAME = "sync_metadata.json"

/**
 * 多源云端同步（Google Drive 与 WebDAV）统一门面仓储。
 *
 * 负责渠道选择、凭据读取、Gateway 构建与时间戳记录；所有云端同步与本地快照读写均经由 [syncMutex] 串行化，
 * 防止锁外读旧凭据（TOCTOU）及本地备份恢复与后台同步并发撕裂状态。
 */
open class CloudSyncRepository(
    private val googleAccountStore: GoogleAccountStore,
    private val webDavConfigStore: WebDavConfigStore,
    private val syncCoordinator: SyncCoordinator,
    private val assetSynchronizer: RemoteAssetSynchronizer,
    private val googleAuthManager: GoogleAuthManager,
    private val googleDriveClient: GoogleDriveClient = GoogleDriveClient(),
    private val webDavClient: WebDavClient = WebDavClient(),
    private val context: Context? = null
) {
    private val syncMutex = Mutex()

    open suspend fun exportBackup(uri: Uri, scope: DataScopeOptions): Unit = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val ctx = context ?: error("Context not available for backup export")
            val payload = syncCoordinator.buildSnapshotPayload(scope)
            ctx.contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(payload.toByteArray(Charsets.UTF_8))
            } ?: error("Failed to open output stream")
        }
    }

    open suspend fun readSnapshot(uri: Uri): Pair<String, BackupSnapshotSummary>? = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val ctx = context ?: error("Context not available for snapshot reading")
            val jsonContent = ctx.contentResolver.openInputStream(uri)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
            if (jsonContent.isNullOrBlank()) {
                null
            } else {
                val summary = parseSnapshotSummary(jsonContent)
                jsonContent to summary
            }
        }
    }

    suspend fun testWebDavConnection(config: WebDavConfig): Result<Unit> =
        webDavClient.testConnection(config).onSuccess { webDavConfigStore.recordVerified() }

    suspend fun upload(service: CloudServiceType): Result<Unit> = syncMutex.withLock {
        when (service) {
            CloudServiceType.GoogleDrive -> uploadToGoogleLocked()
            CloudServiceType.WebDAV -> uploadToWebDavLocked()
        }
    }

    suspend fun pull(service: CloudServiceType): Result<String?> = syncMutex.withLock {
        when (service) {
            CloudServiceType.GoogleDrive -> pullFromGoogleLocked()
            CloudServiceType.WebDAV -> pullFromWebDavLocked()
        }
    }

    /** 按当前生效凭据解析优先云渠道；均未配置时返回 null。 */
    suspend fun resolveActiveService(): CloudServiceType? = when {
        googleAccountStore.profileFlow.first().isConfigured -> CloudServiceType.GoogleDrive
        webDavConfigStore.configFlow.first().isValid -> CloudServiceType.WebDAV
        else -> null
    }

    /** 按当前生效凭据选择渠道拉取；两渠道均未配置时返回 null 内容表示跳过。 */
    suspend fun pullActive(useAutoSyncScope: Boolean = false): Result<String?> = syncMutex.withLock {
        when (resolveActiveService()) {
            CloudServiceType.GoogleDrive -> pullFromGoogleLocked(useAutoSyncScope)
            CloudServiceType.WebDAV -> pullFromWebDavLocked(useAutoSyncScope)
            null -> Result.success(null)
        }
    }

    /** 先拉取合并远端增量，再将当前本地最新快照推送至云端；均未配置时返回 false。 */
    suspend fun syncActiveBidirectional(useAutoSyncScope: Boolean = true): Result<Boolean> = syncMutex.withLock {
        val service = resolveActiveService() ?: return@withLock Result.success(false)
        val pullResult = when (service) {
            CloudServiceType.GoogleDrive -> pullFromGoogleLocked(useAutoSyncScope)
            CloudServiceType.WebDAV -> pullFromWebDavLocked(useAutoSyncScope)
        }
        if (pullResult.isFailure) {
            return@withLock Result.failure(pullResult.exceptionOrNull() ?: Exception("Pull failed"))
        }
        val uploadResult = when (service) {
            CloudServiceType.GoogleDrive -> uploadToGoogleLocked(useAutoSyncScope)
            CloudServiceType.WebDAV -> uploadToWebDavLocked(useAutoSyncScope)
        }
        uploadResult.map { true }
    }

    fun parseSnapshotSummary(content: String): BackupSnapshotSummary =
        syncCoordinator.parseSnapshotSummary(content)

    suspend fun buildLocalSnapshotPayload(scope: DataScopeOptions): String = syncMutex.withLock {
        syncCoordinator.buildSnapshotPayload(scope)
    }

    open suspend fun restoreLocalSnapshot(content: String, scope: DataScopeOptions) = syncMutex.withLock {
        syncCoordinator.restoreLocalSnapshot(content, scope)
    }

    private suspend fun uploadToGoogleLocked(useAutoSyncScope: Boolean = false): Result<Unit> {
        val token = googleAccessToken().getOrElse { return Result.failure(it) }
        return uploadSnapshotLocked(
            gateway = GoogleDriveGateway(googleDriveClient, token),
            downloadMetadata = { googleDriveClient.downloadText(token, SYNC_METADATA_FILENAME) },
            uploadMetadata = { googleDriveClient.uploadText(token, SYNC_METADATA_FILENAME, it) },
            recordUpload = googleAccountStore::recordUpload,
            useAutoSyncScope = useAutoSyncScope
        )
    }

    private suspend fun pullFromGoogleLocked(useAutoSyncScope: Boolean = false): Result<String?> {
        val token = googleAccessToken().getOrElse { return Result.failure(it) }
        return pullSnapshotLocked(
            gateway = GoogleDriveGateway(googleDriveClient, token),
            downloadMetadata = { googleDriveClient.downloadText(token, SYNC_METADATA_FILENAME) },
            recordSync = googleAccountStore::recordSync,
            useAutoSyncScope = useAutoSyncScope
        )
    }

    private suspend fun uploadToWebDavLocked(useAutoSyncScope: Boolean = false): Result<Unit> {
        val config = webDavConfig().getOrElse { return Result.failure(it) }
        return uploadSnapshotLocked(
            gateway = WebDavGateway(webDavClient, config),
            downloadMetadata = { webDavClient.downloadText(config, SYNC_METADATA_FILENAME) },
            uploadMetadata = { webDavClient.uploadText(config, SYNC_METADATA_FILENAME, it) },
            recordUpload = webDavConfigStore::recordUpload,
            useAutoSyncScope = useAutoSyncScope
        )
    }

    private suspend fun pullFromWebDavLocked(useAutoSyncScope: Boolean = false): Result<String?> {
        val config = webDavConfig().getOrElse { return Result.failure(it) }
        return pullSnapshotLocked(
            gateway = WebDavGateway(webDavClient, config),
            downloadMetadata = { webDavClient.downloadText(config, SYNC_METADATA_FILENAME) },
            recordSync = webDavConfigStore::recordSync,
            useAutoSyncScope = useAutoSyncScope
        )
    }

    private suspend fun uploadSnapshotLocked(
        gateway: RemoteBinaryGateway,
        downloadMetadata: suspend () -> Result<String?>,
        uploadMetadata: suspend (String) -> Result<Unit>,
        recordUpload: suspend () -> Unit,
        useAutoSyncScope: Boolean
    ): Result<Unit> {
        val assetUploadResult = assetSynchronizer.uploadLocalAssets(gateway)
        if (assetUploadResult.isFailure) {
            return Result.failure(assetUploadResult.exceptionOrNull() ?: Exception("Upload assets failed"))
        }
        val canSyncBinaries = assetSynchronizer.canSyncBinaryFiles()
        val remoteManifestHashes = if (canSyncBinaries) {
            fetchProtectedRemoteManifestHashes(downloadMetadata)
        } else {
            null
        }
        val payload = syncCoordinator.buildSnapshotPayload(useAutoSyncScope = useAutoSyncScope)
        return uploadMetadata(payload).onSuccess {
            recordUpload()
            if (canSyncBinaries && remoteManifestHashes != null) {
                // 孤儿清理为尽力而为：清理失败不回滚已完成的快照上传，下次同步自动重试
                assetSynchronizer.pruneOrphanBooks(gateway, remoteManifestHashes).onFailure {
                    Log.w(TAG, "Remote orphan pruning failed", it)
                }
            }
        }
    }

    private suspend fun pullSnapshotLocked(
        gateway: RemoteBinaryGateway,
        downloadMetadata: suspend () -> Result<String?>,
        recordSync: suspend () -> Unit,
        useAutoSyncScope: Boolean
    ): Result<String?> {
        val result = downloadMetadata()
        val content = result.getOrElse { return Result.failure(it) }
        if (!content.isNullOrBlank()) {
            try {
                syncCoordinator.mergeRemoteSnapshotToLocal(
                    content = content,
                    gateway = gateway,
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

    private suspend fun fetchProtectedRemoteManifestHashes(
        downloadMetadata: suspend () -> Result<String?>
    ): Set<String>? {
        val remoteMetadataResult = downloadMetadata()
        if (remoteMetadataResult.isFailure) {
            Log.w(
                TAG,
                "Skipping orphan pruning because remote metadata fetch failed",
                remoteMetadataResult.exceptionOrNull()
            )
            return null
        }
        val remoteContent = remoteMetadataResult.getOrNull()
        if (remoteContent.isNullOrBlank()) return emptySet()
        return syncCoordinator.extractManifestBookHashes(remoteContent).also { hashes ->
            if (hashes == null) {
                Log.w(TAG, "Skipping orphan pruning because remote metadata is unparseable")
            }
        }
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

    private companion object {
        const val TAG = "CloudSyncRepository"
    }
}
