package com.dollchestra.aperire.data.repository

import com.dollchestra.aperire.data.preferences.GoogleAccountStore
import com.dollchestra.aperire.data.remote.google.GoogleDriveClient
import com.dollchestra.aperire.data.remote.sync.RemoteBinaryGateway
import com.dollchestra.aperire.data.remote.sync.SyncCoordinator
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import com.dollchestra.aperire.domain.system.UserProfile
import com.dollchestra.aperire.domain.system.WebDavConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.io.File
import java.io.InputStream

/**
 * 依据云端凭据配置状态聚合统一用户展示身份。
 *
 * 优先判定 Google 授权账号，其次判定 WebDAV 服务配置；两者均未配置时返回访客身份。
 */
fun resolveUserProfile(
    googleProfile: GoogleAccountProfile,
    webDavConfig: WebDavConfig
): UserProfile = when {
    googleProfile.isConfigured -> UserProfile(
        displayName = googleProfile.displayName.ifBlank { googleProfile.email },
        avatarUri = googleProfile.profilePictureUri,
        serviceType = CloudServiceType.GoogleDrive
    )
    webDavConfig.isValid -> UserProfile(
        displayName = webDavConfig.username,
        serviceType = CloudServiceType.WebDAV
    )
    else -> UserProfile()
}

/**
 * 多源云端同步（Google Drive 与 WebDAV）统一门面仓储。
 *
 * 职责与业务边界：
 * - 统一聚合 Google Drive 与 WebDAV 两种远端渠道的快照上传与双向合并拉取能力；
 * - 根据当前生效的凭据配置状态聚合计算统一用户展示身份 [UserProfile]；
 * - 不负责底层 HTTP 网络报文处理（由各 Client 负责）或数据冲突合并（由 SyncCoordinator 负责）。
 *
 * 生命周期与托管约束：
 * - 进程级单例，由 [RepositoryProvider] 延迟双检锁全局托管。
 *
 * 并发与线程安全模型：
 * - 无可变内部状态，方法调度在协程中安全执行，具备线程安全性。
 */
class CloudSyncRepository(
    private val googleAccountStore: GoogleAccountStore,
    private val syncCoordinator: SyncCoordinator,
    private val webDavRepository: WebDavRepository,
    private val googleDriveClient: GoogleDriveClient = GoogleDriveClient()
) {
    val userProfileFlow: Flow<UserProfile> = combine(
        googleAccountStore.profileFlow,
        webDavRepository.configFlow
    ) { google, webDav ->
        resolveUserProfile(google, webDav)
    }

    companion object {
        const val SYNC_METADATA_FILENAME = "sync_metadata.json"
        const val REMOTE_BOOK_PREFIX = "book_"
        const val REMOTE_COVER_PREFIX = "cover_"
    }

    suspend fun uploadSnapshotToGoogle(accessToken: String): Result<Unit> {
        val gateway = createGoogleGateway(accessToken)
        syncCoordinator.uploadLocalBookAssetsIfNeeded(gateway)
        val payload = syncCoordinator.buildSnapshotPayload()
        return googleDriveClient.uploadText(accessToken, SYNC_METADATA_FILENAME, payload)
            .onSuccess {
                googleAccountStore.recordUpload()
                syncCoordinator.pruneOrphanRemoteBooks(gateway)
            }
    }

    suspend fun pullSnapshotFromGoogle(accessToken: String): Result<String?> {
        val result = googleDriveClient.downloadText(accessToken, SYNC_METADATA_FILENAME)
        val content = result.getOrNull()
        if (result.isSuccess && !content.isNullOrBlank()) {
            syncCoordinator.mergeRemoteSnapshotToLocal(
                content = content,
                gateway = createGoogleGateway(accessToken)
            )
            googleAccountStore.recordSync()
        }
        return result
    }

    suspend fun uploadSnapshotToWebDav(): Result<Unit> = webDavRepository.uploadSnapshot()

    suspend fun pullSnapshotFromWebDav(): Result<String?> = webDavRepository.syncOrPullSnapshot()

    private fun createGoogleGateway(accessToken: String): RemoteBinaryGateway = object : RemoteBinaryGateway {
        private var cachedAllNames: Set<String>? = null

        private suspend fun ensureNames(): Set<String> {
            cachedAllNames?.let { return it }
            val result = googleDriveClient.listFileNames(accessToken)
            val names = result.getOrNull()
            return if (names != null) {
                cachedAllNames = names
                names
            } else {
                emptySet()
            }
        }

        override suspend fun listBookFiles(): Set<String> =
            ensureNames().filter { it.startsWith(REMOTE_BOOK_PREFIX) }.map { it.removePrefix(REMOTE_BOOK_PREFIX) }.toSet()

        override suspend fun listCoverFiles(): Set<String> =
            ensureNames().filter { it.startsWith(REMOTE_COVER_PREFIX) }.map { it.removePrefix(REMOTE_COVER_PREFIX) }.toSet()

        override suspend fun uploadBookFile(
            fileName: String,
            contentLength: Long,
            streamProvider: () -> InputStream
        ): Result<Unit> = googleDriveClient.uploadBinary(accessToken, "$REMOTE_BOOK_PREFIX$fileName", contentLength, streamProvider)

        override suspend fun uploadCoverFile(
            fileName: String,
            contentLength: Long,
            streamProvider: () -> InputStream
        ): Result<Unit> = googleDriveClient.uploadBinary(accessToken, "$REMOTE_COVER_PREFIX$fileName", contentLength, streamProvider)

        override suspend fun downloadBookFile(fileName: String, targetFile: File): Result<Boolean> =
            googleDriveClient.downloadBinary(accessToken, "$REMOTE_BOOK_PREFIX$fileName", targetFile)

        override suspend fun downloadCoverFile(fileName: String, targetFile: File): Result<Boolean> =
            googleDriveClient.downloadBinary(accessToken, "$REMOTE_COVER_PREFIX$fileName", targetFile)

        override suspend fun deleteBookFile(fileName: String): Result<Unit> =
            googleDriveClient.deleteFile(accessToken, "$REMOTE_BOOK_PREFIX$fileName")
    }
}
