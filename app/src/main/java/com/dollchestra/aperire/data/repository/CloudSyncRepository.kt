package com.dollchestra.aperire.data.repository

import com.dollchestra.aperire.data.preferences.GoogleAccountStore
import com.dollchestra.aperire.data.remote.google.GoogleDriveClient
import com.dollchestra.aperire.data.remote.sync.RemoteBinaryGateway
import com.dollchestra.aperire.data.remote.sync.SyncCoordinator
import com.dollchestra.aperire.domain.library.UserProfile
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import com.dollchestra.aperire.domain.system.WebDavConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.io.File
import java.io.InputStream

/**
 * 依据云端凭据配置状态聚合统一用户展示身份。
 *
 * 优先判定 Google 授权账号，其次判定 WebDAV 服务配置；两者均未配置时返回访客身份。
 *
 * @param googleProfile Google 账号个人资料与授权状态
 * @param webDavConfig WebDAV 服务器配置与连接凭据
 * @return 组装后的统一用户身份模型 [UserProfile]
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
    /**
     * 响应式监听根据当前生效的凭据配置状态聚合计算得到的统一用户身份流。
     */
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

    /**
     * 将快照与关联二进制图书资源上传至指定 Google 账号的 Google Drive 应用专用私有空间。
     *
     * @param accessToken 已授权有效的 Google OAuth Access Token
     * @return 上传结果 [Result]
     */
    suspend fun uploadSnapshotToGoogle(accessToken: String): Result<Unit> {
        syncCoordinator.uploadLocalBookAssetsIfNeeded(createGoogleGateway(accessToken))
        val payload = syncCoordinator.buildSnapshotPayload()
        return googleDriveClient.uploadText(accessToken, SYNC_METADATA_FILENAME, payload)
            .onSuccess { googleAccountStore.recordUpload() }
    }

    /**
     * 从 Google Drive 拉取同步快照并增量合入本地存储与数据库。
     *
     * @param accessToken 已授权有效的 Google OAuth Access Token
     * @return 成功返回拉取的快照 JSON 文本（远端尚无快照时为 null）；失败返回包含错误信息的 [Result]
     */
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

    /**
     * 将快照上传至当前配置的 WebDAV 服务器。
     *
     * @return 上传执行结果 [Result]
     */
    suspend fun uploadSnapshotToWebDav(): Result<Unit> = webDavRepository.uploadSnapshot()

    /**
     * 从当前配置的 WebDAV 服务器拉取快照并合入本地。
     *
     * @return 拉取与合入结果 [Result]
     */
    suspend fun pullSnapshotFromWebDav(): Result<String?> = webDavRepository.syncOrPullSnapshot()

    /**
     * 构建适配 Google Drive 应用数据专用空间的二进制资源传输网关。
     */
    private fun createGoogleGateway(accessToken: String): RemoteBinaryGateway = object : RemoteBinaryGateway {
        private var cachedAllNames: Set<String>? = null

        // 避免在单次同步会话中对远端文件列表执行多次冗余查询
        private suspend fun ensureNames(): Set<String> {
            return cachedAllNames ?: googleDriveClient.listFileNames(accessToken).getOrDefault(emptySet()).also {
                cachedAllNames = it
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
    }
}
