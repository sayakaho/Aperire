package com.dollchestra.aperire.data.remote.sync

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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val SYNC_METADATA_FILENAME = "sync_metadata.json"

/**
 * 多源云端同步（Google Drive 与 WebDAV）统一门面仓储。
 *
 * 负责渠道选择、凭据读取、Gateway 构建与时间戳记录；所有云端同步与本地快照读写均经由 [syncMutex] 串行化，
 * 防止锁外读旧凭据（TOCTOU）及本地备份恢复与后台同步并发撕裂状态。
 */
class CloudSyncRepository(
    private val googleAccountStore: GoogleAccountStore,
    private val webDavConfigStore: WebDavConfigStore,
    private val syncCoordinator: SyncCoordinator,
    private val assetSynchronizer: RemoteAssetSynchronizer,
    private val googleAuthManager: GoogleAuthManager,
    private val googleDriveClient: GoogleDriveClient = GoogleDriveClient(),
    private val webDavClient: WebDavClient = WebDavClient()
) {
    private val syncMutex = Mutex()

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

    /** 按当前生效凭据选择渠道拉取；两渠道均未配置时返回 null 内容表示跳过。 */
    suspend fun pullActive(): Result<String?> = syncMutex.withLock {
        when {
            googleAccountStore.profileFlow.first().isConfigured -> pullFromGoogleLocked()
            webDavConfigStore.configFlow.first().isValid -> pullFromWebDavLocked()
            else -> Result.success(null)
        }
    }

    fun parseSnapshotSummary(content: String): BackupSnapshotSummary =
        syncCoordinator.parseSnapshotSummary(content)

    suspend fun buildLocalSnapshotPayload(scope: DataScopeOptions): String = syncMutex.withLock {
        syncCoordinator.buildSnapshotPayload(scope)
    }

    suspend fun restoreLocalSnapshot(content: String, scope: DataScopeOptions) = syncMutex.withLock {
        syncCoordinator.restoreLocalSnapshot(content, scope)
    }

    private suspend fun uploadToGoogleLocked(): Result<Unit> {
        val token = googleAccessToken().getOrElse { return Result.failure(it) }
        return uploadSnapshotLocked(
            gateway = GoogleDriveGateway(googleDriveClient, token),
            downloadMetadata = { googleDriveClient.downloadText(token, SYNC_METADATA_FILENAME) },
            uploadMetadata = { googleDriveClient.uploadText(token, SYNC_METADATA_FILENAME, it) },
            recordUpload = googleAccountStore::recordUpload
        )
    }

    private suspend fun pullFromGoogleLocked(): Result<String?> {
        val token = googleAccessToken().getOrElse { return Result.failure(it) }
        return pullSnapshotLocked(
            gateway = GoogleDriveGateway(googleDriveClient, token),
            downloadMetadata = { googleDriveClient.downloadText(token, SYNC_METADATA_FILENAME) },
            recordSync = googleAccountStore::recordSync
        )
    }

    private suspend fun uploadToWebDavLocked(): Result<Unit> {
        val config = webDavConfig().getOrElse { return Result.failure(it) }
        return uploadSnapshotLocked(
            gateway = WebDavGateway(webDavClient, config),
            downloadMetadata = { webDavClient.downloadText(config, SYNC_METADATA_FILENAME) },
            uploadMetadata = { webDavClient.uploadText(config, SYNC_METADATA_FILENAME, it) },
            recordUpload = webDavConfigStore::recordUpload
        )
    }

    private suspend fun pullFromWebDavLocked(): Result<String?> {
        val config = webDavConfig().getOrElse { return Result.failure(it) }
        return pullSnapshotLocked(
            gateway = WebDavGateway(webDavClient, config),
            downloadMetadata = { webDavClient.downloadText(config, SYNC_METADATA_FILENAME) },
            recordSync = webDavConfigStore::recordSync
        )
    }

    private suspend fun uploadSnapshotLocked(
        gateway: RemoteBinaryGateway,
        downloadMetadata: suspend () -> Result<String?>,
        uploadMetadata: suspend (String) -> Result<Unit>,
        recordUpload: suspend () -> Unit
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
        val payload = syncCoordinator.buildSnapshotPayload()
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
        recordSync: suspend () -> Unit
    ): Result<String?> {
        val result = downloadMetadata()
        val content = result.getOrElse { return Result.failure(it) }
        if (!content.isNullOrBlank()) {
            try {
                syncCoordinator.mergeRemoteSnapshotToLocal(content, gateway)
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
