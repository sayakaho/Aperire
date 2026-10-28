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
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.domain.system.WebDavConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

private const val SYNC_METADATA_FILENAME = "sync_metadata.json"

/**
 * 多源云端同步（Google Drive 与 WebDAV）统一门面仓储。
 *
 * 负责渠道选择、凭据读取、Gateway 构建与时间戳记录；不负责协议报文编解码（由 Client 负责）
 * 或跨设备冲突合并（由 [SyncCoordinator] 负责）。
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
    suspend fun testWebDavConnection(config: WebDavConfig): Result<Unit> =
        webDavClient.testConnection(config).onSuccess { webDavConfigStore.recordVerified() }

    suspend fun upload(service: CloudServiceType): Result<Unit> = when (service) {
        CloudServiceType.GoogleDrive -> uploadToGoogle()
        CloudServiceType.WebDAV -> uploadToWebDav()
    }

    suspend fun pull(service: CloudServiceType): Result<String?> = when (service) {
        CloudServiceType.GoogleDrive -> pullFromGoogle()
        CloudServiceType.WebDAV -> pullFromWebDav()
    }

    /** 按当前生效凭据选择渠道拉取；两渠道均未配置时返回 null 内容表示跳过。 */
    suspend fun pullActive(): Result<String?> {
        return when {
            googleAccountStore.profileFlow.first().isConfigured -> pullFromGoogle()
            webDavConfigStore.configFlow.first().isValid -> pullFromWebDav()
            else -> Result.success(null)
        }
    }

    private suspend fun uploadToGoogle(): Result<Unit> {
        val token = googleAccessToken().getOrElse { return Result.failure(it) }
        return uploadSnapshot(
            gateway = GoogleDriveGateway(googleDriveClient, token),
            uploadMetadata = { googleDriveClient.uploadText(token, SYNC_METADATA_FILENAME, it) },
            recordUpload = googleAccountStore::recordUpload
        )
    }

    private suspend fun pullFromGoogle(): Result<String?> {
        val token = googleAccessToken().getOrElse { return Result.failure(it) }
        return pullSnapshot(
            gateway = GoogleDriveGateway(googleDriveClient, token),
            downloadMetadata = { googleDriveClient.downloadText(token, SYNC_METADATA_FILENAME) },
            recordSync = googleAccountStore::recordSync
        )
    }

    private suspend fun uploadToWebDav(): Result<Unit> {
        val config = webDavConfig().getOrElse { return Result.failure(it) }
        return uploadSnapshot(
            gateway = WebDavGateway(webDavClient, config),
            uploadMetadata = { webDavClient.uploadText(config, SYNC_METADATA_FILENAME, it) },
            recordUpload = webDavConfigStore::recordUpload
        )
    }

    private suspend fun pullFromWebDav(): Result<String?> {
        val config = webDavConfig().getOrElse { return Result.failure(it) }
        return pullSnapshot(
            gateway = WebDavGateway(webDavClient, config),
            downloadMetadata = { webDavClient.downloadText(config, SYNC_METADATA_FILENAME) },
            recordSync = webDavConfigStore::recordSync
        )
    }

    private suspend fun uploadSnapshot(
        gateway: RemoteBinaryGateway,
        uploadMetadata: suspend (String) -> Result<Unit>,
        recordUpload: suspend () -> Unit
    ): Result<Unit> {
        assetSynchronizer.uploadLocalAssets(gateway).getOrElse { return Result.failure(it) }
        val payload = syncCoordinator.buildSnapshotPayload()
        return uploadMetadata(payload).onSuccess {
            recordUpload()
            // 孤儿清理为尽力而为：清理失败不回滚已完成的快照上传，下次同步自动重试
            assetSynchronizer.pruneOrphanBooks(gateway).onFailure {
                Log.w(TAG, "Remote orphan pruning failed", it)
            }
        }
    }

    private suspend fun pullSnapshot(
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
